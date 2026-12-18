package com.reader.app.ui

import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterLayoutTest {

    @Test
    fun `глава с заголовком и пустым абзацем собирается как при отрисовке`() {
        val layout = layoutChapter(
            ParsedBook.Chapter("Заголовок", listOf("Первый", "", "Третий")),
        )
        assertEquals("Заголовок\n\nПервый\n\n\nТретий", layout.text)
        assertEquals(9, layout.titleLength)
        assertEquals(11, layout.paragraphStarts[0])
        assertEquals("Первый", layout.text.substring(layout.paragraphStarts[0]).take(6))
        assertEquals("Третий", layout.text.substring(layout.paragraphStarts[2]))
    }

    @Test
    fun `глава без заголовка начинается с первого абзаца`() {
        val layout = layoutChapter(ParsedBook.Chapter(null, listOf("Раз", "Два")))
        assertEquals("Раз\n\nДва", layout.text)
        assertEquals(0, layout.titleLength)
        assertEquals(0, layout.paragraphStarts[0])
        assertEquals(5, layout.paragraphStarts[1])
    }

    @Test
    fun `смещение переводится в номер абзаца`() {
        val layout = layoutChapter(ParsedBook.Chapter("T", listOf("aaa", "bbb", "ccc")))
        // "T\n\n" = 3, "aaa\n\n" = 8, "bbb\n\n" = 13
        assertEquals(0, layout.paragraphAt(3))
        assertEquals(0, layout.paragraphAt(7))
        assertEquals(1, layout.paragraphAt(8))
        assertEquals(1, layout.paragraphAt(12))
        assertEquals(2, layout.paragraphAt(13))
        assertEquals(2, layout.paragraphAt(1000))
    }

    @Test
    fun `пустая глава даёт пустой текст`() {
        val layout = layoutChapter(ParsedBook.Chapter(null, emptyList()))
        assertEquals("", layout.text)
        assertEquals(0, layout.paragraphAt(5))
    }
}
