package com.reader.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** Ошибка Google Drive REST API с HTTP-кодом и кратким телом ответа. */
class DriveHttpException(val code: Int, val detail: String? = null) : IOException("Google Drive HTTP $code")

private fun java.io.Reader.readLimited(limit: Int): String {
    val buffer = CharArray(8192)
    val result = StringBuilder()
    while (true) {
        val read = read(buffer, 0, minOf(buffer.size, limit - result.length + 1))
        if (read < 0) return result.toString()
        result.append(buffer, 0, read)
        if (result.length > limit) throw IOException("Слишком большой ответ Google Drive")
    }
}

private const val MAX_TEXT_RESPONSE_CHARS = 16 * 1024 * 1024

/** Ответ транспорта на PATCH-запрос. */
class DriveHttpResponse(
    val code: Int,
    val headers: Map<String, List<String>> = emptyMap(),
    val body: String = "",
) {
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

/**
 * PATCH-отправитель для платформ, где HttpURLConnection не поддерживает этот метод
 * (десктопный JDK бросает «Invalid HTTP method: PATCH»).
 */
typealias DrivePatchSender = (url: String, headers: Map<String, String>, body: ByteArray) -> DriveHttpResponse

/** Файл в скрытой папке приложения на Google Диске. */
data class DriveSyncFile(
    val id: String,
    val name: String,
    val modifiedTime: String? = null,
    val size: Long = 0L,
)

/**
 * Клиент Google Drive REST v3 для папки appDataFolder.
 * Умеет перечислять файлы, скачивать потоком и загружать потоково (resumable),
 * чтобы большие книги не держались в памяти целиком.
 */
class DriveClient(
    private val cacheDir: File,
    private val tokenProvider: () -> String? = { DriveAuthManager.peekToken() },
    private val patchSender: DrivePatchSender? = null,
) {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Файлы скрытой папки приложения (с постраничной выборкой).
     * [namePrefix] позволяет запросить только нужное семейство файлов (например,
     * `murreader.progress.`), чтобы не перечислять книги и обложки при каждом опросе.
     */
    fun listFiles(namePrefix: String? = null): List<DriveSyncFile> {
        val result = mutableListOf<DriveSyncFile>()
        var pageToken: String? = null
        do {
            val query = buildString {
                append("spaces=appDataFolder&pageSize=1000")
                append("&fields=nextPageToken,files(id,name,size,modifiedTime)")
                if (!namePrefix.isNullOrBlank()) {
                    append("&q=").append(enc("name contains '$namePrefix'"))
                }
                if (!pageToken.isNullOrBlank()) append("&pageToken=").append(enc(pageToken))
            }
            val text = requestText("GET", "$API_BASE/files?$query")
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            val files = root?.get("files") as? JsonArray
            files?.forEach { element ->
                val obj = element as? JsonObject ?: return@forEach
                val id = obj.text("id") ?: return@forEach
                val name = obj.text("name") ?: return@forEach
                if (!namePrefix.isNullOrBlank() && !name.startsWith(namePrefix)) return@forEach
                result += DriveSyncFile(
                    id = id,
                    name = name,
                    modifiedTime = obj.text("modifiedTime"),
                    size = obj.text("size")?.toLongOrNull() ?: 0L,
                )
            }
            pageToken = root?.text("nextPageToken")
        } while (!pageToken.isNullOrBlank())
        return result
    }

    fun downloadText(fileId: String): String =
        requestText("GET", "$API_BASE/files/${enc(fileId)}?alt=media")

    /** Скачивает файл на диск потоком. */
    fun downloadToFile(fileId: String, target: File) {
        target.parentFile?.mkdirs()
        val connection = open("GET", "$API_BASE/files/${enc(fileId)}?alt=media")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw errorOf(connection, code)
            connection.inputStream.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        } catch (e: Throwable) {
            target.delete()
            throw e
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Загружает файл в appDataFolder. [existingId] — id обновляемого файла;
     * если его уже нет (404), создаёт новый с тем же именем.
     */
    fun uploadFile(
        name: String,
        file: File,
        mimeType: String = "application/octet-stream",
        existingId: String? = null,
    ): DriveSyncFile {
        if (existingId != null) {
            try {
                return uploadFileInternal(name, file, mimeType, existingId)
            } catch (e: DriveHttpException) {
                if (e.code != 404) throw e
            }
        }
        return uploadFileInternal(name, file, mimeType, null)
    }

    private fun uploadFileInternal(
        name: String,
        file: File,
        mimeType: String,
        updateId: String?,
    ): DriveSyncFile {
        val token = token()
        val metadata = buildString {
            append('{')
            append("\"name\":\"").append(escape(name)).append('"')
            if (updateId == null) append(",\"parents\":[\"appDataFolder\"]")
            append('}')
        }
        val initiateUrl = if (updateId == null) {
            "$UPLOAD_BASE/files?uploadType=resumable&fields=id,name"
        } else {
            "$UPLOAD_BASE/files/${enc(updateId)}?uploadType=resumable&fields=id,name"
        }
        val bytes = metadata.toByteArray(Charsets.UTF_8)
        var location: String?
        if (updateId != null && patchSender != null) {
            val headers = mutableMapOf(
                "Accept" to "application/json",
                "User-Agent" to USER_AGENT,
                "Authorization" to "Bearer $token",
                "Content-Type" to "application/json; charset=utf-8",
                "X-Upload-Content-Type" to mimeType,
                "X-Upload-Content-Length" to file.length().toString(),
            )
            val reply = patchSender(initiateUrl, headers, bytes)
            if (reply.code == 401) {
                DriveAuthManager.clearToken()
                throw DriveAuthRequiredException("Google Drive отклонил токен")
            }
            if (reply.code !in 200..299) {
                throw DriveHttpException(reply.code, reply.body.take(500).ifBlank { null })
            }
            location = reply.header("Location")
        } else {
            val connection = open(
                if (updateId == null) "POST" else "PATCH",
                initiateUrl,
                token = token,
                contentType = "application/json; charset=utf-8",
            )
            try {
                connection.doOutput = true
                connection.setRequestProperty("X-Upload-Content-Type", mimeType)
                connection.setRequestProperty("X-Upload-Content-Length", file.length().toString())
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
                val code = connection.responseCode
                if (code !in 200..299) throw errorOf(connection, code)
                location = connection.getHeaderField("Location")
            } finally {
                connection.disconnect()
            }
        }
        if (location.isNullOrBlank()) throw IOException("Google Drive не выдал адрес загрузки")

        val length = file.length()
        val put = open("PUT", location, token = token, contentType = mimeType)
        try {
            put.doOutput = true
            put.setRequestProperty("Content-Length", length.toString())
            if (length > 0L) {
                put.setRequestProperty("Content-Range", "bytes 0-${length - 1}/$length")
            }
            if (length > 0L) put.setFixedLengthStreamingMode(length) else put.setFixedLengthStreamingMode(0)
            if (length > 0L) {
                file.inputStream().use { input ->
                    put.outputStream.use { output -> input.copyTo(output) }
                }
            } else {
                put.outputStream.use { }
            }
            val code = put.responseCode
            if (code !in 200..299) throw errorOf(put, code)
            val text = put.inputStream.use { it.bufferedReader().readText() }
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            val id = root?.text("id") ?: throw IOException("Google Drive не вернул id файла")
            return DriveSyncFile(
                id = id,
                name = root.text("name") ?: name,
                modifiedTime = root.text("modifiedTime"),
                size = length,
            )
        } finally {
            put.disconnect()
        }
    }

    fun deleteFile(fileId: String) {
        try {
            requestText("DELETE", "$API_BASE/files/${enc(fileId)}")
        } catch (e: DriveHttpException) {
            if (e.code != 404) throw e
        }
    }

    /** Временный файл в кэше приложения для текстовых загрузок. */
    fun newTempFile(prefix: String = "drive"): File {
        cacheDir.mkdirs()
        return File.createTempFile(prefix, ".tmp", cacheDir)
    }

    private fun requestText(
        method: String,
        url: String,
        body: String? = null,
        contentType: String? = null,
        token: String = token(),
    ): String {
        val connection = open(method, url, token, contentType)
        try {
            if (body != null) {
                connection.doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            if (code !in 200..299) throw errorOf(connection, code)
            return connection.inputStream.use { input ->
                input.bufferedReader(Charsets.UTF_8).readLimited(MAX_TEXT_RESPONSE_CHARS)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(
        method: String,
        url: String,
        token: String = token(),
        contentType: String? = null,
    ): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.requestMethod = method
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Authorization", "Bearer $token")
        if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
        return connection
    }

    private fun errorOf(connection: HttpURLConnection, code: Int): IOException {
        val detail = runCatching {
            connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(500) }
        }.getOrNull()
        if (code == 401) {
            DriveAuthManager.clearToken()
            return DriveAuthRequiredException("Google Drive отклонил токен")
        }
        return DriveHttpException(code, detail)
    }

    private fun token(): String =
        tokenProvider() ?: throw DriveAuthRequiredException("Нет токена Google Диска")

    private fun JsonObject.text(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content

    private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.toString())

    private fun escape(value: String): String = buildString {
        value.forEach { c ->
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
    }

    private companion object {
        const val API_BASE = "https://www.googleapis.com/drive/v3"
        const val UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 60_000
        const val USER_AGENT = "MurReader/0.1 (Android)"
    }
}
