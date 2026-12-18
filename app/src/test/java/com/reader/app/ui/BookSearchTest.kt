package com.reader.app.ui

import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSearchTest {

    private val book = ParsedBook(
        title = "Тест",
        author = null,
        chapters = listOf(
            ParsedBook.Chapter("Глава 1", listOf("Кот сидит на окне. Кот спит.", "Собака бежит")),
            ParsedBook.Chapter(null, listOf("", "Ещё один кот")),
        ),
    )

    @Test
    fun `находит все вхождения без учёта регистра`() {
        val matches = searchBook(book, "кот")
        assertEquals(3, matches.size)
        assertEquals(listOf(0, 0, 1), matches.map { it.chapterIndex })
        assertEquals(listOf(0, 0, 1), matches.map { it.paragraphIndex })
    }

    @Test
    fun `совпадение указывает на верное место в абзаце`() {
        val matches = searchBook(book, "кот")
        for (match in matches) {
            val paragraph = book.chapters[match.chapterIndex].paragraphs[match.paragraphIndex]
            val found = paragraph.substring(match.matchStart, match.matchStart + match.matchLength)
            assertTrue(found.equals("кот", ignoreCase = true))
        }
    }

    @Test
    fun `фрагмент результата содержит найденный текст`() {
        val match = searchBook(book, "Собака").single()
        assertTrue(match.snippet.contains("Собака"))
    }

    @Test
    fun `пустой запрос не даёт результатов`() {
        assertTrue(searchBook(book, "").isEmpty())
        assertTrue(searchBook(book, "   ").isEmpty())
    }

    @Test
    fun `лимит ограничивает число результатов`() {
        assertEquals(2, searchBook(book, "кот", limit = 2).size)
        assertTrue(searchBook(book, "кот", limit = 0).isEmpty())
    }

    @Test
    fun `несуществующий текст не находится`() {
        assertTrue(searchBook(book, "пингвин").isEmpty())
    }

    @Test
    fun `подсветка находит диапазоны без учёта регистра`() {
        val ranges = highlightRanges("Кот и кот", "кот")
        assertEquals(listOf(0 until 3, 6 until 9), ranges)
        assertTrue(highlightRanges("Кот", "").isEmpty())
    }
}
