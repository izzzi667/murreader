package com.reader.app.parser

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.charset.Charset

class HtmlParserTest {

    @Test
    fun `parses html with meta charset windows-1251`() {
        val html = """<html><head><meta charset="windows-1251"><title>Проверка</title></head>
            <body><h1>Заголовок</h1><p>Привет, мир.</p><p>Второй абзац.</p></body></html>"""
        val file = File.createTempFile("book", ".html")
        file.writeBytes(html.toByteArray(Charset.forName("windows-1251")))

        val book = HtmlParser.parse(file)

        assertEquals("Проверка", book.title)
        assertEquals("Заголовок", book.chapters.single().title)
        assertEquals(listOf("Привет, мир.", "Второй абзац."), book.chapters.single().paragraphs)
        file.delete()
    }

    @Test
    fun `marks headings from title classes as subheadings`() {
        val html = """<html><body>
            <p>Первый абзац.</p>
            <div class="title3"><p class="p">За железный занавес</p></div>
            <p>Второй абзац.</p>
            <p class="subtitle">Подзаголовок</p>
            </body></html>"""
        val file = File.createTempFile("book", ".html")
        file.writeText(html)

        val chapter = HtmlParser.parse(file).chapters.single()

        assertEquals(listOf("Первый абзац.", "За железный занавес", "Второй абзац.", "Подзаголовок"), chapter.paragraphs)
        assertEquals(listOf(1, 3), chapter.headingParagraphs)
        file.delete()
    }
}
