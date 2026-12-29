package com.reader.app.data

import com.reader.app.parser.ParsedBook
import com.reader.app.ui.migrateLegacyReadPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class PositionMigrationTest {

    private val parsed = ParsedBook(
        title = "Большой TXT",
        author = null,
        chapters = listOf(
            chapter("0", "1", "2", "3"),
            chapter("4", "5", "6", "7"),
            chapter("8", "9"),
        ),
    )

    private fun chapter(vararg paragraphs: String) = ParsedBook.Chapter(
        title = null,
        paragraphs = paragraphs.toList(),
    )

    @Test
    fun `legacy global paragraph index maps to new chapter and local paragraph`() {
        val migrated = parsed.migrateLegacyReadPosition(BookPosition(0, 5), BookFormat.TXT)
        assertEquals(BookPosition(1, 1, 0), migrated)
        assertEquals(
            BookPosition(2, 1, 0),
            parsed.migrateLegacyReadPosition(BookPosition(0, 9), BookFormat.TXT),
        )
    }

    @Test
    fun `position inside first chapter stays untouched`() {
        val position = BookPosition(0, 2, 17)
        assertEquals(position, parsed.migrateLegacyReadPosition(position, BookFormat.TXT))
        // Уже мигрированная позиция другой главы тоже не меняется.
        val newPosition = BookPosition(1, 1, 0)
        assertEquals(newPosition, parsed.migrateLegacyReadPosition(newPosition, BookFormat.TXT))
    }

    @Test
    fun `page offset is recalculated relative to new chapter layout`() {
        // Старый offset: начало абзаца 5 в одной главе (4 абзаца перед ним + разделители "nn").
        // С абзацами длиной 1 и paragraphGap=1: starts = 0,3,6,9,12,15...
        val oldOffset = 15
        val migrated = parsed.migrateLegacyReadPosition(BookPosition(0, 5, oldOffset), BookFormat.TXT)
        // Абзац 5 — второй в главе 1, его начало там = len("4")+2 = 3.
        assertEquals(BookPosition(1, 1, 3), migrated)
    }

    @Test
    fun `out of range position is clamped to last paragraph`() {
        assertEquals(
            BookPosition(2, 1, 0),
            parsed.migrateLegacyReadPosition(BookPosition(0, 100), BookFormat.TXT),
        )
    }

    @Test
    fun `other formats are not migrated`() {
        val position = BookPosition(0, 5, 0)
        assertEquals(position, parsed.migrateLegacyReadPosition(position, BookFormat.EPUB))
    }
}
