package com.reader.app.parser

import com.reader.app.data.BookFormat
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Книга, упакованная в zip-архив (любое поддерживаемое расширение внутри). */
object Fb2ZipParser {

    /** Первая подходящая запись книги в архиве (без служебных файлов macOS). */
    internal fun findBookEntry(zip: ZipFile): Pair<ZipEntry, BookFormat>? {
        // Если в архиве есть и книга, и readme.txt, выбираем книгу по формату,
        // а внутри одного формата — самый крупный файл.
        val priority = mapOf(
            BookFormat.FB2 to 0,
            BookFormat.MOBI to 1,
            BookFormat.AZW3 to 2,
            BookFormat.HTML to 3,
            BookFormat.TXT to 4,
        )
        return zip.entries().asSequence()
            .filter { !it.isDirectory && BookFormat.isZipBookEntryName(it.name) }
            .mapNotNull { entry ->
                val format = BookFormat.fromFileName(entry.name) ?: return@mapNotNull null
                entry to format
            }
            .sortedWith(
                compareBy<Pair<ZipEntry, BookFormat>> { priority[it.second] ?: Int.MAX_VALUE }
                    .thenByDescending { it.first.size },
            )
            .firstOrNull()
    }

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook {
        ZipFile(file).use { zip ->
            val (entry, format) = findBookEntry(zip)
                ?: error("В архиве нет поддерживаемой книги")
            val fallback = fallbackTitle
                ?: entry.name.substringAfterLast('/').substringBeforeLast('.')
            return zip.getInputStream(entry).use { input ->
                when (format) {
                    BookFormat.FB2 -> Fb2Parser.parseStream(input, fallback)
                    BookFormat.TXT -> TxtParser.parseBytes(input.readBytes(), fallback)
                    BookFormat.HTML -> HtmlParser.parseStream(input, fallback)
                    BookFormat.MOBI, BookFormat.AZW3 -> MobiParser.parse(input.readBytes(), fallback)
                    else -> error("Формат внутри архива не поддерживается")
                }
            }
        }
    }
}
