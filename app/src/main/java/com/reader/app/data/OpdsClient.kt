package com.reader.app.data

import com.reader.app.parser.OpdsParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.UUID
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** Ответ сервера с ошибкой: код нужен, чтобы UI подсказал про логин или адрес. */
class OpdsHttpException(val code: Int, val detail: String? = null) : IOException("HTTP $code")

/** OPDS-клиент без зависимостей от Android: HTTP, Basic Auth и разбор фидов. */
class OpdsClient(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) {

    data class Page(val url: String, val feed: OpdsFeed)

    data class Download(val file: File, val fileName: String, val mimeType: String?)

    /** Загружает страницу каталога; возвращает и итоговый адрес после перенаправлений. */
    fun fetchPage(url: String, catalog: OpdsCatalog): Page {
        val connection = open(url, catalog, ACCEPT_FEED)
        try {
            val finalUrl = connection.url.toString()
            val feed = connection.inputStream.use { OpdsParser.parse(it, finalUrl) }
            return Page(finalUrl, feed)
        } finally {
            connection.disconnect()
        }
    }

    /** Шаблон поиска из OpenSearch-описания каталога. */
    fun fetchSearchTemplate(url: String, catalog: OpdsCatalog): String? {
        val connection = open(url, catalog, ACCEPT_FEED)
        try {
            return connection.inputStream.use { OpdsParser.parseSearchTemplate(it) }
        } finally {
            connection.disconnect()
        }
    }

    /** Картинка (обложка) из каталога: используется в списке книг OPDS. */
    fun fetchBytes(url: String, catalog: OpdsCatalog, maxBytes: Long = MAX_IMAGE_BYTES): ByteArray {
        val connection = open(url, catalog, "image/*,*/*;q=0.5")
        try {
            val length = connection.contentLengthLong
            if (length > maxBytes) throw IOException("Картинка слишком большая")
            return connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    // Проверяем лимит по факту чтения: Content-Length сервер может не прислать.
                    if (total > maxBytes) throw IOException("Картинка слишком большая")
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Скачивает файл книги во временный каталог. */
    fun download(
        url: String,
        catalog: OpdsCatalog,
        directory: File,
        suggestedName: String,
        mimeType: String?,
    ): Download {
        val connection = open(url, catalog, "*/*")
        try {
            val contentType = connection.contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
            val fileName = downloadFileName(
                disposition = connection.getHeaderField("Content-Disposition"),
                suggested = suggestedName,
                mimeType = contentType ?: mimeType,
                url = connection.url.toString(),
            )
            directory.mkdirs()
            val target = File(directory, "${UUID.randomUUID()}_$fileName")
            try {
                connection.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (e: Exception) {
                target.delete()
                throw e
            }
            if (target.length() == 0L) {
                target.delete()
                throw IOException("Сервер отдал пустой файл")
            }
            return Download(target, fileName, contentType)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String, catalog: OpdsCatalog, accept: String): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (!isHttpUrl(current)) throw IOException("Неподдерживаемая схема адреса")
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", accept)
            applyAuthorization(connection, catalog, current)
            applySelfSignedCertificate(connection, catalog, current)

            val code = try {
                connection.responseCode
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) throw OpdsHttpException(code)
                val next = resolveUrl(current, location)
                if (current.startsWith("https://", ignoreCase = true) &&
                    next.startsWith("http://", ignoreCase = true)
                ) {
                    throw IOException("Сервер перенаправил запрос с HTTPS на HTTP")
                }
                if (!isHttpUrl(next)) throw IOException("Неподдерживаемая схема адреса")
                current = next
                return@repeat
            }
            if (code !in 200..299) {
                val detail = runCatching {
                    connection.errorStream?.bufferedReader()?.use { it.readText().take(300) }
                }.getOrNull()
                connection.disconnect()
                throw OpdsHttpException(code, detail)
            }
            return connection
        }
        throw OpdsHttpException(310, "Слишком много перенаправлений")
    }

    /** Basic Auth отправляется только на тот же origin (схема, хост и порт), что и каталог. */
    private fun applyAuthorization(connection: HttpURLConnection, catalog: OpdsCatalog, url: String) {
        if (catalog.username.isBlank() && catalog.password.isBlank()) return
        if (originOf(catalog.url) != originOf(url)) return
        val token = Base64.getEncoder()
            .encodeToString("${catalog.username}:${catalog.password}".toByteArray(Charsets.UTF_8))
        connection.setRequestProperty("Authorization", "Basic $token")
    }

    private fun originOf(url: String): String? = runCatching {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase() ?: return@runCatching null
        val host = uri.host?.lowercase() ?: return@runCatching null
        val port = if (uri.port > 0) uri.port else when (scheme) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
        "$scheme://$host:$port"
    }.getOrNull()

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    /**
     * Самоподписанный сертификат: доверяем ему только для origin этого каталога.
     * Проверка имени хоста тоже отключается — у самоподписанных сертификатов
     * часто не совпадает CN/SAN.
     */
    private fun applySelfSignedCertificate(connection: HttpURLConnection, catalog: OpdsCatalog, url: String) {
        if (!catalog.allowSelfSignedCertificate) return
        if (originOf(catalog.url) != originOf(url)) return
        val https = connection as? HttpsURLConnection ?: return
        https.sslSocketFactory = trustAllContext.socketFactory
        https.hostnameVerifier = HostnameVerifier { _, _ -> true }
    }

    companion object {
        private const val USER_AGENT = "MurReader/0.1 (Android)"
        private const val ACCEPT_FEED =
            "application/atom+xml,application/xml,text/xml;q=0.9,*/*;q=0.5"
        private const val MAX_REDIRECTS = 5
        private const val MAX_IMAGE_BYTES = 8L * 1024 * 1024

        /** Контекст, доверяющий любому сертификату: используется только при явном согласии пользователя. */
        private val trustAllContext: SSLContext by lazy {
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), SecureRandom()) }
        }

        /**
         * Имя скачанного файла: из Content-Disposition, иначе предложенное.
         * Если расширение неизвестно, подставляем его по MIME-типу или адресу.
         */
        fun downloadFileName(
            disposition: String?,
            suggested: String,
            mimeType: String?,
            url: String?,
        ): String {
            val raw = disposition?.let(::dispositionFileName) ?: suggested
            val name = sanitizeFileName(raw)
            if (BookFormat.fromFileName(name) != null) return name
            val extension = extensionForMime(mimeType)
                ?: url?.let { BookFormat.fromFileName(it.substringBefore('?'))?.fileExtension }
            return if (extension != null) "$name.$extension" else name
        }

        /** `filename*=UTF-8''...` (RFC 5987) важнее обычного `filename=`. */
        private fun dispositionFileName(header: String): String? {
            val encoded = Regex("filename\\*\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE)
                .find(header)?.groupValues?.get(1)?.trim()?.trim('"')
            if (encoded != null) {
                val value = encoded.substringAfter("''", encoded)
                // URLDecoder трактует «+» как пробел, а в RFC 5987 это обычный символ.
                return runCatching { URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrNull()
            }
            val plain = Regex("filename\\s*=\\s*(\"([^\"]*)\"|([^;]+))", RegexOption.IGNORE_CASE)
                .find(header) ?: return null
            return plain.groupValues[2].ifEmpty { plain.groupValues[3] }.trim()
        }

        fun sanitizeFileName(name: String): String {
            val cleaned = name
                .replace(Regex("[/\\\\\\u0000-\\u001f\\u007f]"), "_")
                .replace(Regex("[<>:\"|?*]"), "_")
                .trim()
                .trimEnd('.')
                .ifBlank { "book" }
            if (cleaned.length <= MAX_FILE_NAME) return cleaned
            val dot = cleaned.lastIndexOf('.')
            val extension = if (dot > 0 && cleaned.length - dot <= 10) cleaned.substring(dot) else ""
            return cleaned.take(MAX_FILE_NAME - extension.length) + extension
        }

        private fun extensionForMime(mimeType: String?): String? =
            when (mimeType?.substringBefore(';')?.trim()?.lowercase()) {
                "application/epub+zip", "application/epub" -> "epub"
                "application/fb2", "application/x-fictionbook+xml", "text/fb2+xml" -> "fb2"
                "application/fb2+zip" -> "fb2.zip"
                "text/plain" -> "txt"
                "text/html", "application/xhtml+xml" -> "html"
                "application/x-mobipocket-ebook" -> "mobi"
                "application/vnd.amazon.ebook", "application/vnd.amazon.mobi8-ebook" -> "azw3"
                else -> null
            }

        private const val MAX_FILE_NAME = 150
    }
}
