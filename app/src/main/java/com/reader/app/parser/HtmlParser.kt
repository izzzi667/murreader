package com.reader.app.parser

import org.jsoup.Jsoup
import java.io.File

object HtmlParser {

    fun parse(file: File): ParsedBook {
        val doc = file.inputStream().use { Jsoup.parse(it, null, "") }
        val title = doc.title().trim().ifBlank { file.nameWithoutExtension }
        val body = doc.body()
            ?: return ParsedBook(title, null, emptyList())

        val paragraphs = HtmlTextExtractor.extract(body)
        val heading = doc.selectFirst("h1, h2, h3")?.text()?.trim()?.ifBlank { null }
        HtmlTextExtractor.dropDuplicateHeading(paragraphs, heading)

        return ParsedBook(
            title = title,
            author = null,
            chapters = listOf(ParsedBook.Chapter(heading, paragraphs)),
        )
    }
}
