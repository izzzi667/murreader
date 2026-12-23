package com.reader.app.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reader.app.data.BookPosition
import com.reader.app.data.NoteDisplay
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingMode
import com.reader.app.desktop.ui.bookPageIndexAt
import com.reader.app.desktop.ui.bookSpreadCount
import com.reader.app.desktop.ui.bookSpreadIndexForPage
import com.reader.app.desktop.ui.buildBookSpreads
import com.reader.app.desktop.ui.flipFaceShowsFront
import com.reader.app.desktop.ui.withNoteLinkStyles
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import com.reader.app.ui.ChapterLayout
import com.reader.app.ui.ReaderPage
import com.reader.app.ui.displaySizeDp
import com.reader.app.ui.layoutChapter
import com.reader.app.ui.toAnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopBookModeTest {

    @Test
    fun `book spreads start on the right page and finish on the left`() {
        val pages = List(4) { index -> ReaderPage(0, index * 10, AnnotatedString("page $index")) }
        val spreads = buildBookSpreads(pages)

        assertEquals(3, spreads.size)
        assertNull(spreads[0].left)
        assertSame(pages[0], spreads[0].right)
        assertEquals(0, spreads[0].rightIndex)

        assertSame(pages[1], spreads[1].left)
        assertSame(pages[2], spreads[1].right)
        assertEquals(1, spreads[1].leftIndex)
        assertEquals(2, spreads[1].rightIndex)

        assertSame(pages[3], spreads[2].left)
        assertNull(spreads[2].right)
    }

    @Test
    fun `page to spread mapping matches recto-first spreads`() {
        assertEquals(0, bookSpreadCount(0))
        assertEquals(1, bookSpreadCount(1))
        assertEquals(2, bookSpreadCount(2))
        assertEquals(2, bookSpreadCount(3))
        assertEquals(3, bookSpreadCount(4))

        assertEquals(0, bookSpreadIndexForPage(0))
        assertEquals(1, bookSpreadIndexForPage(1))
        assertEquals(1, bookSpreadIndexForPage(2))
        assertEquals(2, bookSpreadIndexForPage(3))
        assertEquals(2, bookSpreadIndexForPage(4))
    }

    @Test
    fun `position maps to the page where it is located`() {
        val layout = ChapterLayout(
            text = "aaa\n\nbbb\n\nccc",
            titleLength = 0,
            paragraphStarts = intArrayOf(0, 5, 10),
        )
        val pages = listOf(
            ReaderPage(0, 0, AnnotatedString("aaa")),
            ReaderPage(0, 5, AnnotatedString("bbb")),
            ReaderPage(0, 10, AnnotatedString("ccc")),
        )

        assertEquals(0, bookPageIndexAt(listOf(layout), pages, BookPosition(0, 0, 2)))
        assertEquals(1, bookPageIndexAt(listOf(layout), pages, BookPosition(0, 1, 1)))
        assertEquals(2, bookPageIndexAt(listOf(layout), pages, BookPosition(0, 2, 1)))
        // Позиция из середины страницы (например, результат поиска) остаётся на ней.
        assertEquals(1, bookPageIndexAt(listOf(layout), pages, BookPosition(0, 1, 0)))
    }

    @Test
    fun `leaf face follows turn direction so backward page is not mirrored`() {
        assertTrue(flipFaceShowsFront(progress = 0.25f, forward = true))
        assertFalse(flipFaceShowsFront(progress = 0.75f, forward = true))
        assertFalse(flipFaceShowsFront(progress = 0.25f, forward = false))
        assertTrue(flipFaceShowsFront(progress = 0.75f, forward = false))
    }

    @Test
    fun `note markers get the same superscript style that page rendering adds`() {
        val paragraph = "Перед сноской 12 и после."
        val chapter = ParsedBook.Chapter(
            title = "Глава",
            paragraphs = listOf(paragraph),
            noteLinks = listOf(NoteLink(0, paragraph.indexOf("12"), paragraph.indexOf("12") + 2, "n1")),
        )
        val layout = layoutChapter(chapter)
        val styled = layout.toAnnotatedString(18.sp, Color.Black)
            .withNoteLinkStyles(chapter, layout, NoteDisplay.Superscript)
        val start = layout.paragraphStarts[0] + paragraph.indexOf("12")
        val noteStyle = styled.spanStyles.firstOrNull { it.start == start && it.end == start + 2 }
        assertTrue(noteStyle?.item?.baselineShift == BaselineShift.Superscript)
        assertTrue(noteStyle?.item?.fontWeight == FontWeight.Medium)
    }

    @Test
    fun `desktop front matter and headings are centered and front matter is slightly larger`() {
        val chapter = ParsedBook.Chapter(
            title = "Глава 1",
            paragraphs = listOf("Ангелина Шэн", "Текст"),
            frontMatterParagraphs = listOf(0),
        )
        val layout = layoutChapter(chapter)
        val styled = layout.toAnnotatedString(18.sp, Color.Black, frontMatterSize = 14.sp)
        val titleStyles = styled.paragraphStyles.filter { it.start == 0 && it.end == layout.titleLength }
        assertTrue(titleStyles.any { it.item.textAlign == TextAlign.Center })
        val frontStart = layout.paragraphStarts[0]
        assertTrue(
            styled.spanStyles.any {
                it.start == frontStart && it.item.fontSize == 14.sp
            },
        )
        assertTrue(
            styled.paragraphStyles.any {
                it.start == frontStart && it.item.textAlign == TextAlign.Center
            },
        )
    }

    @Test
    fun `desktop small illustration keeps natural size instead of stretching to page`() {
        val image = ChapterImage(
            sourceRef = "i_001.png",
            afterParagraph = 0,
            width = 42,
            height = 42,
            mediaType = "image/png",
        )
        val size = image.displaySizeDp(maxWidth = 600.dp, maxHeight = 400.dp)
        assertEquals(42F, size.width.value, 0.01f)
        assertEquals(42F, size.height.value, 0.01f)
    }

    @Test
    fun `book mode is a desktop-only overlay over the base reading mode`() {
        assertEquals(DesktopReaderMode.Scroll, DesktopSettings().readerMode)

        val pages = DesktopSettings(
            reader = ReaderSettings(mode = ReadingMode.Pages),
        )
        assertEquals(DesktopReaderMode.Pages, pages.readerMode)
        assertEquals(DesktopReaderMode.Pages, pages.copy(bookMode = true).copy(bookMode = false).readerMode)
        assertEquals(DesktopReaderMode.Book, pages.copy(bookMode = true).readerMode)
    }
}
