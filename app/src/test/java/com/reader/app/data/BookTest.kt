package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BookTest {

    private fun book(fileName: String) = Book(
        id = "id",
        title = "t",
        fileName = fileName,
        format = BookFormat.TXT,
    )

    @Test
    fun `исходное имя восстанавливается без uuid-префикса`() {
        val b = book("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6b_pushkin.txt")
        assertEquals("pushkin.txt", b.sourceFileName)
        assertEquals("pushkin", b.defaultTitle)
    }

    @Test
    fun `подчёркивания в имени книги сохраняются`() {
        val b = book("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6b_моя_книга_2.fb2")
        assertEquals("моя_книга_2.fb2", b.sourceFileName)
        assertEquals("моя_книга_2", b.defaultTitle)
    }

    @Test
    fun `fb2 zip не оставляет лишнее расширение в заголовке`() {
        val b = book("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6b_rom.FB2.ZIP")
        assertEquals("rom.FB2.ZIP", b.sourceFileName)
        assertEquals("rom", b.defaultTitle)
    }

    @Test
    fun `имя без uuid-префикса остаётся как есть`() {
        val b = book("pushkin.txt")
        assertEquals("pushkin.txt", b.sourceFileName)
        assertEquals("pushkin", b.defaultTitle)
    }

    @Test
    fun `похожий но не uuid префикс не отрезается`() {
        val b = book("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6g_book.txt")
        assertEquals("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6g_book.txt", b.sourceFileName)
    }

    @Test
    fun `uuid-префикс имени файла извлекается для восстановления id`() {
        assertEquals(
            "3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6b",
            Book.uuidPrefixOf("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6b_pushkin.txt"),
        )
        assertEquals(null, Book.uuidPrefixOf("pushkin.txt"))
        assertEquals(
            null,
            Book.uuidPrefixOf("3f2a1b4c-5d6e-7f80-9a0b-1c2d3e4f5a6bpushkin.txt"),
        )
    }
}
