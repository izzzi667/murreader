package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
}
