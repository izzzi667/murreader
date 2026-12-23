package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BookFormatTest {

    @Test
    fun `detects supported extensions`() {
        assertEquals(BookFormat.TXT, BookFormat.fromFileName("book.txt"))
        assertEquals(BookFormat.EPUB, BookFormat.fromFileName("book.EPUB"))
        assertEquals(BookFormat.FB2, BookFormat.fromFileName("book.fb2"))
        assertEquals(BookFormat.HTML, BookFormat.fromFileName("book.html"))
        assertEquals(BookFormat.HTML, BookFormat.fromFileName("book.htm"))
        assertEquals(BookFormat.MOBI, BookFormat.fromFileName("book.mobi"))
        assertEquals(BookFormat.AZW3, BookFormat.fromFileName("book.azw3"))
    }

    @Test
    fun `fb2 zip is detected before plain zip`() {
        assertEquals(BookFormat.FB2_ZIP, BookFormat.fromFileName("book.fb2.zip"))
        assertEquals(BookFormat.FB2_ZIP, BookFormat.fromFileName("book.FB2.ZIP"))
    }

    @Test
    fun `unknown extensions are rejected`() {
        assertNull(BookFormat.fromFileName("book.pdf"))
        assertNull(BookFormat.fromFileName("book.zip"))
        assertNull(BookFormat.fromFileName("book"))
    }

    @Test
    fun `generic zip with fb2 is detected by content`() {
        val file = writeZip("book.zip") {
            putNextEntry(ZipEntry("__MACOSX/._book.fb2"))
            write(byteArrayOf(1, 2, 3))
            closeEntry()
            putNextEntry(ZipEntry("text/readme.txt"))
            write("не книга".toByteArray())
            closeEntry()
            putNextEntry(ZipEntry("book.fb2"))
            write("<FictionBook/>".toByteArray())
            closeEntry()
        }
        try {
            assertEquals(BookFormat.FB2_ZIP, BookFormat.detect(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `generic zip with txt is detected as archive book`() {
        val file = writeZip("book.zip") {
            putNextEntry(ZipEntry("notes.txt"))
            write("Текст книги".toByteArray())
            closeEntry()
        }
        try {
            assertEquals(BookFormat.FB2_ZIP, BookFormat.detect(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `zip without supported files is rejected`() {
        val file = writeZip("archive.zip") {
            putNextEntry(ZipEntry("cover.png"))
            write(byteArrayOf(1, 2, 3))
            closeEntry()
        }
        try {
            assertNull(BookFormat.detect(file))
        } finally {
            file.delete()
        }
    }

    private fun writeZip(name: String, block: ZipOutputStream.() -> Unit): File {
        val file = File.createTempFile(name.substringBeforeLast('.'), ".zip")
        ZipOutputStream(file.outputStream()).use { zip -> zip.block() }
        return file
    }
}
