package com.reader.app.data

import kotlinx.serialization.Serializable
import java.io.File
import java.util.zip.ZipFile

@Serializable
enum class BookFormat {
    TXT, EPUB, FB2, FB2_ZIP, HTML, MOBI, AZW3;

    companion object {
        /** Форматы, которые можно хранить внутри zip-архива книги. */
        private val ZIP_BOOK_FORMATS = setOf(TXT, FB2, HTML, MOBI, AZW3)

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

        /**
         * Формат книги по файлу: сначала по расширению, а для zip — по содержимому
         * (архив считается книгой, только если внутри есть поддерживаемый файл книги).
         */
        fun detect(file: File): BookFormat? {
            fromFileName(file.name)?.let { return it }
            if (!file.isFile) return null
            return runCatching {
                ZipFile(file).use { zip ->
                    val hasBook = zip.entries().asSequence().any { entry ->
                        !entry.isDirectory && isZipBookEntryName(entry.name)
                    }
                    if (hasBook) FB2_ZIP else null
                }
            }.getOrNull()
        }

        /** Подходит ли запись zip-архива как файл книги внутри архива. */
        fun isZipBookEntryName(name: String): Boolean {
            val normalized = name.replace('\\', '/')
            if (normalized.startsWith("__MACOSX/")) return false
            val leaf = normalized.substringAfterLast('/')
            if (leaf.isBlank() || leaf.startsWith("._")) return false
            val format = fromFileName(leaf) ?: return false
            return format in ZIP_BOOK_FORMATS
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
    /** Оценка числа страниц, сохраняется после первого разбора книги. */
    val pageCount: Int = 0,
    /** Понравилась: пользователь отмечает сердечком и может фильтровать такие книги. */
    val liked: Boolean = false,
    /** SHA-256 файла книги: по нему файлы синхронизируются между устройствами. */
    val contentHash: String = "",
    /** Когда запись книги последний раз менялась: для слияния при синхронизации. */
    val updatedAt: Long = 0L,
) {
    /** Запасная оценка страниц по размеру файла, пока книга не разобрана. */
    fun approximatePageCount(): Int =
        ((sizeBytes.coerceAtLeast(1L) / 3000L).toInt()).coerceIn(1, 2000)

    /** Исходное имя файла книги без префикса `<uuid>_`, под которым он лежит в files/books. */
    val sourceFileName: String
        get() = sourceFileNameOf(fileName)

    /** Заголовок по исходному имени файла — запасной вариант, если в книге нет метаданных. */
    val defaultTitle: String
        get() = defaultTitleOf(sourceFileName)

    companion object {
        private val UUID_PREFIX =
            Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        /** UUID из префикса имени файла (`<uuid>_<имя>`), если он там есть. */
        fun uuidPrefixOf(fileName: String): String? {
            if (fileName.length < 37 || fileName[36] != '_') return null
            val prefix = fileName.take(36)
            return if (UUID_PREFIX.matches(prefix)) prefix else null
        }

        fun sourceFileNameOf(fileName: String): String {
            uuidPrefixOf(fileName) ?: return fileName
            return fileName.substring(37)
        }

        fun defaultTitleOf(name: String): String {
            val lower = name.lowercase()
            return if (lower.endsWith(".fb2.zip")) {
                name.dropLast(".fb2.zip".length)
            } else {
                name.substringBeforeLast('.')
            }
        }
    }
}
