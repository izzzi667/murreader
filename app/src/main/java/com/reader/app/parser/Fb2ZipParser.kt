package com.reader.app.parser

import java.io.File
import java.util.zip.ZipFile

/** FB2, упакованный в zip-архив (расширение .fb2.zip). */
object Fb2ZipParser {

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook {
        ZipFile(file).use { zip ->
            val entry = zip.entries().asSequence()
                .firstOrNull { it.name.lowercase().endsWith(".fb2") }
                ?: error("В архиве нет FB2-файла")
            val fallback = fallbackTitle
                ?: entry.name.substringAfterLast('/').substringBeforeLast('.')
            return zip.getInputStream(entry).use { input ->
                Fb2Parser.parseStream(input, fallback)
            }
        }
    }
}
