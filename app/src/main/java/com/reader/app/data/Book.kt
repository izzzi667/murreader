package com.reader.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class BookFormat {
    TXT, EPUB, FB2, FB2_ZIP, HTML, MOBI, AZW3;

    companion object {
        fun fromFileName(name: String): BookFormat? {
            val lower = name.lowercase()
            if (lower.endsWith(".fb2.zip")) return FB2_ZIP
            return when (lower.substringAfterLast('.', "")) {
                "txt", "text" -> TXT
                "epub" -> EPUB
                "fb2" -> FB2
                "html", "htm", "xhtml" -> HTML
                "mobi" -> MOBI
                "azw3" -> AZW3
                else -> null
            }
        }
    }
}

@Serializable
data class Book(
    val id: String,
    val title: String,
    val author: String? = null,
    val fileName: String,
    val format: BookFormat,
    val sizeBytes: Long = 0L,
    val addedAt: Long = 0L,
    /** Имя файла обложки в files/covers, если она уже извлечена. */
    val coverFileName: String? = null,
)
