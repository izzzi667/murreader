package com.reader.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TxtParserTest {

    @Test
    fun `parses utf8 text into paragraphs`() {
        val file = File.createTempFile("book", ".txt")
        file.writeText("Первая строка\nпродолжение абзаца\n\nВторой абзац")
        val book = TxtParser.parse(file)
        assertEquals(listOf("Первая строка продолжение абзаца", "Второй абзац"), book.chapters.single().paragraphs)
        file.delete()
    }

    @Test
    fun `falls back to windows-1251 when not utf8`() {
        val file = File.createTempFile("book", ".txt")
        file.writeBytes("Привет, мир".toByteArray(Charset.forName("windows-1251")))
        val book = TxtParser.parse(file)
        assertEquals("Привет, мир", book.chapters.single().paragraphs.single())
        file.delete()
    }

    @Test
    fun `strips utf8 bom`() {
        val file = File.createTempFile("book", ".txt")
        file.writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Текст".toByteArray())
        val book = TxtParser.parse(file)
        assertEquals("Текст", book.chapters.single().paragraphs.single())
        file.delete()
    }

    @Test
    fun `empty file gives empty chapter`() {
        val file = File.createTempFile("book", ".txt")
        file.writeText("")
        val book = TxtParser.parse(file)
        assertTrue(book.chapters.single().paragraphs.isEmpty())
        file.delete()
    }

    @Test
    fun `large txt is split into chapters by paragraph boundaries`() {
        val file = File.createTempFile("large", ".txt")
        val paragraphs = (1..500).map { "Абзац номер $it. " + "слово ".repeat(30) }
        file.writeText(paragraphs.joinToString("\n\n"))
        val book = TxtParser.parse(file)
        assertTrue("глав: ${book.chapters.size}", book.chapters.size > 1)
        assertTrue(book.chapters.all { chapter ->
            chapter.paragraphs.sumOf { it.length } <= TxtParser.CHAPTER_TARGET_CHARS + 400
        })
        assertEquals(paragraphs.sumOf { it.trim().length }, book.chapters.sumOf { ch ->
            ch.paragraphs.sumOf { it.length }
        })
        file.delete()
    }

    @Test
    fun `uses fallback title instead of technical file name`() {
        val file = File.createTempFile("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6b_", "_pushkin.txt")
        file.writeText("Текст")
        val book = TxtParser.parse(file, "Евгений Онегин")
        assertEquals("Евгений Онегин", book.title)
        file.delete()
    }
}
