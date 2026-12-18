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
}
