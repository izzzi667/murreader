package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkExportTest {

    private val books = listOf(
        Book(
            id = "b1",
            title = "Война и мир",
            author = "Толстой Л.Н.",
            fileName = "b1_voina.epub",
            format = BookFormat.EPUB,
        ),
    )

    private val bookmarks = mapOf(
        "b1" to listOf(
            Bookmark(
                id = "m1",
                position = BookPosition(7, 14),
                preview = "ЧАСТЬ ПЕРВАЯ. I.",
                createdAt = 1_797_746_854_000L,
                bookTitle = "Война и мир",
                comment = "Вернуться к описанию салона",
            ),
        ),
        "gone" to listOf(
            Bookmark(
                id = "m2",
                position = BookPosition(0, 0),
                preview = "Начало",
                bookTitle = "Старая книга",
                comment = "Проверить позже",
            ),
        ),
    )

    @Test
    fun `txt export includes bookmark names and comments`() {
        val text = BookmarkExport.render(
            format = NotesExportFormat.Txt,
            bookmarks = bookmarks,
            books = books,
            deletedBookLabel = "Удалённая книга",
        )
        assertTrue(text.contains("Закладки Мурридера"))
        assertTrue(text.contains("Всего закладок: 2"))
        assertTrue(text.contains("=== Война и мир — Толстой Л.Н. ==="))
        assertTrue(text.contains("ЧАСТЬ ПЕРВАЯ. I."))
        assertTrue(text.contains("Комментарий: Вернуться к описанию салона"))
        assertTrue(text.contains("=== Старая книга ==="))
        assertTrue(text.contains("Комментарий: Проверить позже"))
        assertTrue(text.contains("Глава 8, абзац 15"))
    }

    @Test
    fun `csv export includes comment column and BOM`() {
        val csv = BookmarkExport.render(
            format = NotesExportFormat.Csv,
            bookmarks = bookmarks,
            books = books,
            deletedBookLabel = "Удалённая книга",
        )
        assertTrue(csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").trimEnd().lines()
        assertEquals(
            "\"Книга\",\"Автор\",\"Закладка\",\"Комментарий\",\"Глава\",\"Абзац\",\"Дата\"",
            lines.first(),
        )
        val warLine = lines.first { it.contains("Война и мир") }
        assertTrue(warLine.contains("\"ЧАСТЬ ПЕРВАЯ. I.\""))
        assertTrue(warLine.contains("\"Вернуться к описанию салона\""))
        assertTrue(lines.any { it.contains("Проверить позже") })
    }
}
