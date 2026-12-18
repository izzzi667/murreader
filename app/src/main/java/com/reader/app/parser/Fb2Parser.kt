package com.reader.app.parser

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream

object Fb2Parser {

    fun parse(file: File): ParsedBook =
        file.inputStream().use { parseStream(it, file.nameWithoutExtension) }

    fun parseStream(stream: InputStream, fallbackTitle: String): ParsedBook {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)
        return parseDocument(parser, fallbackTitle)
    }

    private fun parseDocument(parser: XmlPullParser, fallbackTitle: String): ParsedBook {
        val chapters = mutableListOf<ParsedBook.Chapter>()
        var chapterTitle: String? = null
        var chapterParagraphs = mutableListOf<String>()

        val titleBuf = StringBuilder()
        var inTitle = false
        val paraBuf = StringBuilder()
        var inParagraph = false
        var sectionDepth = 0
        var inBody = false

        val bookTitleBuf = StringBuilder()
        var inBookTitle = false
        val authors = mutableListOf<String>()
        var currentAuthor = StringBuilder()
        var inAuthor = false

        fun flushChapter() {
            if (chapterParagraphs.isNotEmpty() || chapterTitle != null) {
                chapters += ParsedBook.Chapter(chapterTitle, chapterParagraphs.toList())
            }
            chapterTitle = null
            chapterParagraphs = mutableListOf()
        }

        fun flushParagraph() {
            val text = paraBuf.toString().trim().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) chapterParagraphs += text
            paraBuf.setLength(0)
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "body" -> inBody = true
                    "section" -> {
                        sectionDepth++
                        if (sectionDepth == 1) flushChapter()
                    }
                    "book-title" -> inBookTitle = true
                    "author" -> if (authors.isEmpty()) {
                        inAuthor = true
                        currentAuthor = StringBuilder()
                    }
                    "title" -> if (inBody && sectionDepth >= 1) {
                        inTitle = true
                        titleBuf.setLength(0)
                    }
                    "p", "v", "subtitle", "text-author" -> {
                        inParagraph = true
                        paraBuf.setLength(0)
                    }
                    "empty-line" -> if (inBody) chapterParagraphs += ""
                }

                XmlPullParser.TEXT -> {
                    val text = parser.text
                    when {
                        inBookTitle -> bookTitleBuf.append(text)
                        inAuthor -> currentAuthor.append(text).append(' ')
                        inTitle -> titleBuf.append(text)
                        inParagraph -> paraBuf.append(text)
                    }
                }

                XmlPullParser.END_TAG -> when (parser.name) {
                    "body" -> {
                        inBody = false
                        flushChapter()
                    }
                    "section" -> {
                        sectionDepth--
                        if (sectionDepth == 0) flushChapter()
                    }
                    "book-title" -> inBookTitle = false
                    "author" -> if (inAuthor) {
                        inAuthor = false
                        val a = currentAuthor.toString().trim().replace(Regex("\\s+"), " ")
                        if (a.isNotEmpty()) authors += a
                    }
                    "title" -> if (inTitle) {
                        inTitle = false
                        val t = titleBuf.toString().trim().replace(Regex("\\s+"), " ")
                        if (t.isNotEmpty()) {
                            if (chapterParagraphs.isEmpty() && chapterTitle == null) {
                                chapterTitle = t
                            } else {
                                chapterParagraphs += t
                            }
                        }
                    }
                    "p", "v", "subtitle", "text-author" -> if (inParagraph) {
                        inParagraph = false
                        flushParagraph()
                    }
                }
            }
            event = parser.next()
        }

        return ParsedBook(
            title = bookTitleBuf.toString().trim().ifBlank { fallbackTitle },
            author = authors.firstOrNull(),
            chapters = chapters,
        )
    }
}
