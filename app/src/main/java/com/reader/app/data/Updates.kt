package com.reader.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Тип ошибки проверки или установки обновления: UI подбирает по нему сообщение. */
enum class UpdateErrorKind {
    Network,
    NoApk,
    BadResponse,
    Download,
    Checksum,
    Signature,
    Install,
    Unknown,
}

/** Ошибка обновления с понятной причиной; [detail] — техническая подробность для отладки. */
class UpdateException(
    val kind: UpdateErrorKind,
    val detail: String? = null,
    cause: Throwable? = null,
) : IOException(detail ?: kind.name, cause)

/** Сведения о последнем опубликованном релизе на GitHub. */
data class ReleaseInfo(
    val tag: String,
    val version: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String,
    val apkName: String,
    /** SHA-256 APK из поля digest ассета; null — сервер не прислал хэш. */
    val sha256: String?,
)

@Serializable
private data class GitHubAsset(
    val name: String = "",
    val browser_download_url: String = "",
    val digest: String? = null,
)

@Serializable
private data class GitHubRelease(
    val tag_name: String = "",
    val html_url: String = "",
    // GitHub присылает body: null, если у релиза нет описания.
    val body: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
)

/**
 * Клиент GitHub Releases без зависимостей от Android: запрашивает последний
 * релиз репозитория и скачивает APK с прогрессом и проверкой SHA-256.
 */
class UpdateClient(
    private val apiBase: String = DEFAULT_API_BASE,
    private val connectTimeoutMs: Int = 7_000,
    private val readTimeoutMs: Int = 15_000,
) {

    private val json = Json { ignoreUnknownKeys = true }

    /** Загружает сведения о последнем стабильном релизе с APK-ассетом. */
    fun fetchLatestRelease(): ReleaseInfo {
        val url = "${apiBase.trimEnd('/')}/repos/$REPO/releases/latest"
        val connection = try {
            openConnection(url)
        } catch (e: IOException) {
            throw UpdateException(UpdateErrorKind.Network, e.message, e)
        }
        try {
            val code = try {
                connection.responseCode
            } catch (e: IOException) {
                throw UpdateException(UpdateErrorKind.Network, e.message, e)
            }
            if (code !in 200..299) {
                throw UpdateException(UpdateErrorKind.Network, "HTTP $code")
            }
            val text = try {
                connection.inputStream.bufferedReader().use { it.readText() }
            } catch (e: IOException) {
                throw UpdateException(UpdateErrorKind.Network, e.message, e)
            }
            val release = try {
                json.decodeFromString<GitHubRelease>(text)
            } catch (e: Exception) {
                throw UpdateException(UpdateErrorKind.BadResponse, e.message, e)
            }
            val version = versionFromTag(release.tag_name)
                ?: throw UpdateException(UpdateErrorKind.BadResponse, "Некорректный тег ${release.tag_name}")
            val asset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.browser_download_url.isNotBlank()
            } ?: throw UpdateException(UpdateErrorKind.NoApk)
            val sha256 = asset.digest
                ?.trim()
                ?.removePrefix("sha256:")
                ?.lowercase()
                ?.takeIf { SHA256_REGEX.matches(it) }
            return ReleaseInfo(
                tag = release.tag_name.trim(),
                version = version,
                notes = release.body?.trim().orEmpty(),
                pageUrl = release.html_url.trim().ifBlank { "https://github.com/$REPO/releases" },
                apkUrl = asset.browser_download_url.trim(),
                apkName = asset.name.trim(),
                sha256 = sha256,
            )
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Скачивает APK во временный файл и после проверки контрольной суммы
     * переименовывает его в [target]. Прогресс сообщается колбэком из IO-потока.
     */
    suspend fun downloadApk(
        url: String,
        target: File,
        expectedSha256: String?,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://", ignoreCase = true) &&
            !url.startsWith("http://", ignoreCase = true)
        ) {
            throw UpdateException(UpdateErrorKind.Download, "Неподдерживаемая схема адреса")
        }
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".part")
        temp.delete()
        var connection: HttpURLConnection? = null
        try {
            connection = openConnection(url).apply { instanceFollowRedirects = true }
            val code = resolveResponseCode(connection)
            if (code !in 200..299) {
                throw UpdateException(UpdateErrorKind.Download, "HTTP $code")
            }
            val total = connection.contentLengthLong.coerceAtLeast(0L)
            var downloaded = 0L
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReport = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.nanoTime()
                        if (now - lastReport >= PROGRESS_INTERVAL_NS) {
                            lastReport = now
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
            if (downloaded == 0L) {
                throw UpdateException(UpdateErrorKind.Download, "Сервер отдал пустой файл")
            }
            onProgress(downloaded, total)
            if (!expectedSha256.isNullOrBlank()) {
                val actual = sha256Hex(temp)
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    throw UpdateException(
                        UpdateErrorKind.Checksum,
                        "Ожидалось $expectedSha256, получено $actual",
                    )
                }
            }
            target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target
        } catch (e: UpdateException) {
            temp.delete()
            throw e
        } catch (e: IOException) {
            temp.delete()
            throw UpdateException(UpdateErrorKind.Download, e.message, e)
        } catch (e: Throwable) {
            temp.delete()
            throw e
        } finally {
            connection?.disconnect()
        }
    }

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", USER_AGENT)
        }

    private fun resolveResponseCode(connection: HttpURLConnection): Int = try {
        connection.responseCode
    } catch (e: IOException) {
        throw UpdateException(UpdateErrorKind.Download, e.message, e)
    }

    companion object {
        const val DEFAULT_API_BASE = "https://api.github.com"
        const val REPO = "izzzi667/murreader"
        const val RELEASES_PAGE = "https://github.com/$REPO/releases"
        private const val USER_AGENT = "MurReader-Android"
        private const val PROGRESS_INTERVAL_NS = 120_000_000L
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

        /** Версия из тега релиза: «v0.5.2» → «0.5.2»; null — если цифр нет. */
        fun versionFromTag(tag: String): String? {
            val cleaned = tag.trim().removePrefix("v").removePrefix("V")
            return cleaned.takeIf { value -> value.isNotEmpty() && value.any { it.isDigit() } }
        }

        /** Сравнение версий по числовым частям: 0.10.0 новее 0.9.9, 0.6.0 новее 0.6.0-beta. */
        fun isNewerVersion(latest: String, current: String): Boolean {
            val a = latest.trim().removePrefix("v").removePrefix("V")
            val b = current.trim().removePrefix("v").removePrefix("V")
            val coreA = parseVersionCore(a) ?: return false
            val coreB = parseVersionCore(b) ?: return false
            val size = maxOf(coreA.size, coreB.size)
            for (i in 0 until size) {
                val x = coreA.getOrElse(i) { 0 }
                val y = coreB.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            val latestPre = a.contains('-')
            val currentPre = b.contains('-')
            return !latestPre && currentPre
        }

        private fun parseVersionCore(value: String): List<Int>? {
            val core = value.substringBefore('-').substringBefore('+').trim()
            if (core.isEmpty()) return null
            val parts = core.split('.')
            val numbers = ArrayList<Int>(parts.size)
            for (part in parts) {
                numbers += part.toIntOrNull() ?: return null
            }
            return numbers
        }

        /** SHA-256 файла в виде шестнадцатеричной строки в нижнем регистре. */
        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
