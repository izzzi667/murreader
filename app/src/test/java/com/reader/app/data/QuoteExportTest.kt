package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteExportTest {

    private val books = listOf(
        Book(
            id = "b1",
            title = "Война и мир",
            author = "Толстой Л.Н.",
            fileName = "b1_voina.epub",
            format = BookFormat.EPUB,
        ),
        Book(
            id = "b2",
            title = "Герой нашего времени",
            author = "Лермонтов М.Ю.",
            fileName = "b2_geroi.epub",
            format = BookFormat.EPUB,
        ),
    )

    private val quotes = mapOf(
        "b1" to listOf(
            Quote(
                id = "q1",
                position = BookPosition(7, 14),
                text = "Война — это «неприятность», как сказал князь Андрей.",
                createdAt = 1_797_746_854_000L,
                colors = listOf(QuoteColor.Blue, QuoteColor.Yellow),
                bookTitle = "Война и мир",
                comment = "Важная мысль о войне",
            ),
        ),
        "b2" to listOf(
            Quote(
                id = "q2",
                position = BookPosition(0, 2),
                text = "Первая строка,\nвторая строка",
                createdAt = 1_797_747_975_000L,
                colors = listOf(QuoteColor.Pink),
                bookTitle = "Герой нашего времени",
            ),
        ),
        "deleted" to listOf(
            Quote(
                id = "q3",
                position = BookPosition(1, 0),
                text = "Цитата из удалённой книги",
                createdAt = 0L,
                colors = listOf(QuoteColor.Default),
                bookTitle = "Старая книга",
            ),
        ),
    )

    private val colorNames = mapOf(
        QuoteColor.Default to "Основной",
        QuoteColor.Yellow to "Жёлтый",
        QuoteColor.Green to "Зелёный",
        QuoteColor.Blue to "Голубой",
        QuoteColor.Pink to "Розовый",
    )

    @Test
    fun `txt export includes quotes from all books`() {
        val text = QuoteExport.render(
            NotesExportFormat.Txt,
            quotes,
            books,
            colorNames,
            deletedBookLabel = "Удалённая книга",
        )
        assertTrue(text.contains("Цитаты Мурридера"))
        assertTrue(text.contains("Всего цитат: 3"))
        assertTrue(text.contains("=== Война и мир — Толстой Л.Н. ==="))
        assertTrue(text.contains("=== Герой нашего времени — Лермонтов М.Ю. ==="))
        assertTrue(text.contains("=== Старая книга ==="))
        assertTrue(text.contains("Война — это «неприятность»"))
        assertTrue(text.contains("Глава 8, абзац 15"))
        assertTrue(text.contains("Голубой, Жёлтый"))
        assertTrue(text.contains("Первая строка,\nвторая строка"))
        assertTrue(text.contains("Комментарий: Важная мысль о войне"))
    }

    @Test
    fun `csv export escapes fields and starts with BOM`() {
        val csv = QuoteExport.render(
            NotesExportFormat.Csv,
            quotes,
            books,
            colorNames,
            deletedBookLabel = "Удалённая книга",
        )
        assertTrue(csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").trimEnd().lines()
        assertEquals(
            "\"Книга\",\"Автор\",\"Цитата\",\"Комментарий\",\"Цвета\",\"Глава\",\"Абзац\",\"Дата\"",
            lines.first(),
        )
        val warLine = lines.first { it.contains("Война и мир") }
        assertTrue(warLine.contains("\"Толстой Л.Н.\""))
        assertTrue(warLine.contains("\"Война — это «неприятность», как сказал князь Андрей.\""))
        assertTrue(warLine.contains("\"Важная мысль о войне\""))
        assertTrue(warLine.contains("\"Голубой, Жёлтый\""))
        val multiLineIndex = lines.indexOfFirst { it.contains("\"Первая строка,") }
        assertTrue(multiLineIndex >= 0)
        // Многострочный текст в кавычках: следующая строка — его продолжение, затем закрывающая кавычка.
        assertTrue(lines[multiLineIndex + 1].contains("вторая строка"))
        assertFalse(lines.any { it.contains("Удалённая книга") && !it.contains("Старая книга") })
    }

    @Test
    fun `fallback book title uses deleted label when stored title is blank`() {
        val items = QuoteExport.collect(
            quotes = mapOf(
                "gone" to listOf(
                    Quote(id = "q", position = BookPosition(0, 0), text = "Текст"),
                ),
            ),
            books = emptyList(),
            colorNames = colorNames,
            deletedBookLabel = "Книга удалена",
        )
        assertEquals("Книга удалена", items.single().bookTitle)
        assertEquals(listOf("Основной"), items.single().colors)
    }
}
