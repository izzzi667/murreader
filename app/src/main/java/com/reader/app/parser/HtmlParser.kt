package com.reader.app.parser

import org.jsoup.Jsoup
import java.io.File

object HtmlParser {

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook {
        val doc = file.inputStream().use { Jsoup.parse(it, null, "") }
        val title = doc.title().trim().ifBlank { fallbackTitle ?: file.nameWithoutExtension }
        val body = doc.body()
            ?: return ParsedBook(title, null, emptyList())

        val headings = mutableListOf<Int>()
        val paragraphs = HtmlTextExtractor.extract(body, headings = headings)
        val heading = doc.selectFirst("h1, h2, h3")?.text()?.trim()?.ifBlank { null }
        if (HtmlTextExtractor.dropDuplicateHeading(paragraphs, heading)) {
            val shifted = headings.map { it - 1 }.filter { it >= 0 }
            headings.clear()
            headings.addAll(shifted)
        }

        return ParsedBook(
            title = title,
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(
                    title = heading,
                    paragraphs = paragraphs,
                    headingParagraphs = headings.toList(),
                ),
            ),
        )
    }
}
