package com.reader.app.ui

import com.reader.app.data.BookPosition
import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Выделение на несколько абзацев и страниц. */
class ReaderSelectionTest {

    private fun book() = ParsedBook(
        title = "Тест",
        author = null,
        chapters = listOf(
            ParsedBook.Chapter(
                title = null,
                paragraphs = listOf("  Первый абзац", "Второй абзац  ", "Третий"),
            ),
        ),
    )

    @Test
    fun `текст выделения собирается из всех пересечённых абзацев`() {
        val selection = ReaderSelection(
            BookPosition(0, 0, 2),
            BookPosition(0, 1, 12),
        )
        assertEquals("Первый абзац\n\nВторой абзац", book().selectionText(selection))
    }

    @Test
    fun `цитата обрезает пробелы по краям и сохраняет конец последнего абзаца`() {
        val selection = ReaderSelection(
            BookPosition(0, 0, 0),
            BookPosition(0, 1, 14),
        )
        val (range, text) = book().trimmedQuote(selection)!!
        assertEquals("Первый абзац\n\nВторой абзац", text)
        assertEquals(BookPosition(0, 0, 2), range.start)
        assertEquals(BookPosition(0, 1, 12), range.end)
    }

    @Test
    fun `выделение через две страницы даёт локальные диапазоны на каждой`() {
        val chapter = ParsedBook.Chapter(null, listOf("AAAA", "BBBB"))
        val layout = layoutChapter(chapter)
        val selection = ReaderSelection(
            BookPosition(0, 0, 2),
            BookPosition(0, 1, 2),
        )

        assertEquals(
            2 until 4,
            selection.localRangeOnPage(0, 0, 4, layout, chapter.paragraphs),
        )
        assertEquals(
            0 until 2,
            selection.localRangeOnPage(0, 6, 4, layout, chapter.paragraphs),
        )
    }

    @Test
    fun `позиция страницы переводится в книжную и обратно`() {
        val chapter = ParsedBook.Chapter(null, listOf("AAAA", "BBBB"))
        val layout = layoutChapter(chapter)
        val position = chapterOffsetToPosition(0, layout, chapter.paragraphs, 7)
        assertEquals(BookPosition(0, 1, 1), position)
        assertEquals(7, chapterTextOffset(position, layout))
        assertNotNull(chapterOffsetToPosition(0, layout, chapter.paragraphs, 6))
        assertNull(
            ReaderSelection(BookPosition(0, 1, 0), BookPosition(0, 1, 2))
                .localRangeOnPage(0, 0, 4, layout, chapter.paragraphs),
        )
    }

    @Test
    fun `выделение через несколько глав попадает на страницы обеих глав`() {
        val book = ParsedBook(
            title = "Тест",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(null, listOf("AAAA", "BBBB")),
                ParsedBook.Chapter(null, listOf("CCCC", "DDDD")),
            ),
        )
        val layouts = layoutBook(book)
        val selection = ReaderSelection(
            BookPosition(0, 1, 1),
            BookPosition(1, 0, 2),
        )

        assertEquals(
            1 until 4,
            selection.localRangeOnPage(0, 6, 4, layouts[0], book.chapters[0].paragraphs),
        )
        assertEquals(
            0 until 2,
            selection.localRangeOnPage(1, 0, 4, layouts[1], book.chapters[1].paragraphs),
        )
        assertNull(
            selection.localRangeOnPage(0, 0, 4, layouts[0], book.chapters[0].paragraphs),
        )
        assertEquals("BBB\n\nCC", book.selectionText(selection))
    }

    @Test
    fun `название главы выделяется и переводится как отдельный абзац`() {
        val chapter = ParsedBook.Chapter("Глава 1\nПодзаголовок", listOf("Текст"))
        val book = ParsedBook("Тест", null, listOf(chapter))
        val layout = layoutChapter(chapter)

        val position = chapterOffsetToPosition(0, layout, chapter.paragraphs, 2)
        assertEquals(BookPosition(0, TITLE_PARAGRAPH_INDEX, 2), position)
        assertEquals(2, chapterTextOffset(position, layout))

        val selection = ReaderSelection(
            BookPosition(0, TITLE_PARAGRAPH_INDEX, 0),
            BookPosition(0, TITLE_PARAGRAPH_INDEX, 7),
        )
        assertEquals("Глава 1", book.selectionText(selection))
        assertEquals("Глава 1", book.trimmedQuote(selection)?.second)
        assertEquals(
            0 until 7,
            selection.localRangeOnPage(0, 0, layout.titleLength, layout, chapter.paragraphs),
        )
    }

    @Test
    fun `средняя страница длинного выделения выделяется целиком`() {
        val chapter = ParsedBook.Chapter(null, listOf("AAAA", "BBBB", "CCCC", "DDDD"))
        val layout = layoutChapter(chapter)
        val selection = ReaderSelection(
            BookPosition(0, 0, 1),
            BookPosition(0, 3, 2),
        )
        // Средняя страница начинается в середине главы и не содержит границ выделения.
        val pageStart = layout.paragraphStarts[1] + 2
        assertEquals(
            0 until 4,
            selection.localRangeOnPage(0, pageStart, 4, layout, chapter.paragraphs),
        )
    }
}
