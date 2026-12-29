package com.reader.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.net.URI
import java.net.URLEncoder

/** Каталог OPDS, сохранённый пользователем. */
@Serializable
data class OpdsCatalog(
    val id: String,
    val name: String,
    val url: String,
    val username: String = "",
    val password: String = "",
    /** Режим проверки TLS-сертификата сервера. */
    val certificateTrust: CertificateTrustMode = CertificateTrustMode.System,
    /** SHA-256 отпечаток сертификата или PEM своего CA для режима Custom. */
    val customCertificate: String = "",
    /** Пользователь осознанно подтвердил использование незашифрованного HTTP для каталога. */
    val allowInsecureHttp: Boolean = false,
    /** Шифротекст сохранён, но ключ недоступен: пароль нужно ввести заново. */
    @Transient
    val passwordUnavailable: Boolean = false,
)

/** Одна страница OPDS-каталога (Atom-фид). */
data class OpdsFeed(
    val title: String,
    val entries: List<OpdsEntry> = emptyList(),
    /** Ссылка на следующую страницу, если сервер отдаёт каталог постранично. */
    val nextUrl: String? = null,
    /** OpenSearch-описание поиска по каталогу. */
    val searchUrl: String? = null,
)

/** Запись каталога: либо раздел навигации, либо книга со ссылками на скачивание. */
data class OpdsEntry(
    val id: String,
    val title: String,
    val author: String? = null,
    val summary: String? = null,
    val coverUrl: String? = null,
    /** Ссылка на вложенный каталог (раздел навигации). */
    val navigationUrl: String? = null,
    /** Файлы книги, которые можно скачать. */
    val acquisitions: List<OpdsAcquisition> = emptyList(),
)

/** Ссылка на файл книги в OPDS-каталоге. */
data class OpdsAcquisition(
    val url: String,
    val mimeType: String = "",
    /** Подпись формата от сервера, например «EPUB». */
    val title: String? = null,
)

/** Формат книги по MIME-типу ссылки (или по расширению её адреса). */
fun OpdsAcquisition.bookFormat(): BookFormat? {
    val byMime = when (mimeType.substringBefore(';').trim().lowercase()) {
        "application/epub+zip", "application/epub" -> BookFormat.EPUB
        "application/fb2", "application/x-fictionbook+xml", "application/x-fictionbook", "text/fb2+xml" -> BookFormat.FB2
        "application/fb2+zip", "application/zip", "application/x-zip-compressed" -> BookFormat.FB2_ZIP
        "text/plain" -> BookFormat.TXT
        "text/html", "application/xhtml+xml" -> BookFormat.HTML
        "application/x-mobipocket-ebook", "application/x-mobipocket" -> BookFormat.MOBI
        "application/vnd.amazon.ebook", "application/vnd.amazon.mobi8-ebook" -> BookFormat.AZW3
        else -> null
    }
    if (byMime != null) return byMime
    val fileName = url.substringBefore('?').substringAfterLast('/')
    if (fileName.lowercase().endsWith(".zip")) return BookFormat.FB2_ZIP
    return BookFormat.fromFileName(fileName) ?: title?.let { name ->
        if (name.lowercase().endsWith(".zip")) BookFormat.FB2_ZIP else BookFormat.fromFileName(name)
    }
}

/** Подпись кнопки скачивания: формат от сервера или MIME-тип. */
fun OpdsAcquisition.formatLabel(): String =
    title?.takeIf { it.isNotBlank() }
        ?: bookFormat()?.name
        ?: mimeType.substringAfterLast('/').uppercase().ifBlank { "FILE" }

/** Расширение файла для имени книги, скачанной из каталога. */
val BookFormat.fileExtension: String
    get() = when (this) {
        BookFormat.TXT -> "txt"
        BookFormat.EPUB -> "epub"
        BookFormat.FB2 -> "fb2"
        BookFormat.FB2_ZIP -> "fb2.zip"
        BookFormat.HTML -> "html"
        BookFormat.MOBI -> "mobi"
        BookFormat.AZW3 -> "azw3"
    }

/**
 * Абсолютный адрес из ссылки OPDS. Серверы часто отдают относительные пути
 * (`/api/v1/opds/...`), поэтому все ссылки разрешаются относительно адреса фида.
 */
fun resolveUrl(base: String, href: String): String {
    val trimmed = href.trim()
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
    // java.net.URI.resolve для ссылки из одного query отбрасывает последний сегмент пути.
    if (trimmed.startsWith("?")) return base.substringBefore('?').substringBefore('#') + trimmed
    return try {
        URI(base).resolve(trimmed).toString()
    } catch (_: Exception) {
        trimmed
    }
}

/** Адрес поиска из OpenSearch-шаблона (`...?q={searchTerms}`). */
fun buildSearchUrl(template: String, baseUrl: String, query: String): String? {
    if (!template.contains("{searchTerms}")) return null
    val encoded = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
    return resolveUrl(baseUrl, template.replace("{searchTerms}", encoded))
}
