package com.reader.app.parser

import com.reader.app.data.BookFormat
import java.io.File
import java.util.Base64
import java.util.zip.ZipFile

/** Доступ к байтам иллюстраций внутри файла книги. */
object BookImages {

    fun load(file: File, format: BookFormat, image: ChapterImage): ByteArray? = when (format) {
        BookFormat.EPUB -> loadFromZip(file, image.sourceRef)
        BookFormat.FB2 -> file.inputStream().use { Fb2Parser.readBinary(it, image.sourceRef) }
        BookFormat.FB2_ZIP -> ZipFile(file).use { zip ->
            val (entry, inner) = Fb2ZipParser.findBookEntry(zip) ?: return@use null
            when (inner) {
                BookFormat.FB2 -> zip.getInputStream(entry).use {
                    Fb2Parser.readBinary(it, image.sourceRef)
                }
                BookFormat.HTML -> loadDataUri(image.sourceRef)
                else -> null
            }
        }
        BookFormat.HTML -> loadDataUri(image.sourceRef)
        BookFormat.MOBI, BookFormat.AZW3, BookFormat.TXT -> null
    }

    private fun loadFromZip(file: File, path: String): ByteArray? = ZipFile(file).use { zip ->
        val entry = zip.getEntry(path) ?: return@use null
        zip.getInputStream(entry).use { it.readBytes() }
    }

    private fun loadDataUri(ref: String): ByteArray? {
        if (!ref.startsWith("data:")) return null
        val comma = ref.indexOf(',')
        if (comma < 0) return null
        val meta = ref.substring(5, comma)
        if (!meta.endsWith(";base64")) return null
        return runCatching { Base64.getMimeDecoder().decode(ref.substring(comma + 1)) }.getOrNull()
    }
}
