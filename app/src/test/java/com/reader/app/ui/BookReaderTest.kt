package com.reader.app.ui

import androidx.compose.ui.text.AnnotatedString
import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BookReaderTest {

    private fun pages(count: Int) = List(count) { index ->
        ReaderPage(0, index * 10, AnnotatedString("page $index"))
    }

    @Test
    fun `landscape spreads start on the right page`() {
        val pages = pages(4)
        val spreads = buildBookSpreads(pages, columns = 2)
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
    fun `portrait shows every page as a single vertical leaf`() {
        val pages = pages(4)
        val spreads = buildBookSpreads(pages, columns = 1)
        assertEquals(4, spreads.size)
        spreads.forEachIndexed { index, spread ->
            assertNull(spread.left)
            assertNull(spread.leftIndex)
            assertSame(pages[index], spread.right)
            assertEquals(index, spread.rightIndex)
            assertEquals(1, spread.pageCount)
            assertEquals(index, spread.startIndex)
        }
    }

    @Test
    fun `page to spread mapping handles both orientations`() {
        assertEquals(0, bookSpreadCount(0, columns = 2))
        assertEquals(1, bookSpreadCount(1, columns = 2))
        assertEquals(2, bookSpreadCount(2, columns = 2))
        assertEquals(3, bookSpreadCount(4, columns = 2))
        assertEquals(0, bookSpreadIndexForPage(0, columns = 2))
        assertEquals(1, bookSpreadIndexForPage(1, columns = 2))
        assertEquals(1, bookSpreadIndexForPage(2, columns = 2))
        assertEquals(2, bookSpreadIndexForPage(3, columns = 2))

        assertEquals(4, bookSpreadCount(4, columns = 1))
        assertEquals(3, bookSpreadIndexForPage(3, columns = 1))
    }

    @Test
    fun `leaf face follows turn direction`() {
        assertTrue(flipFaceShowsFront(progress = 0.25f, forward = true))
        assertFalse(flipFaceShowsFront(progress = 0.75f, forward = true))
        assertFalse(flipFaceShowsFront(progress = 0.25f, forward = false))
        assertTrue(flipFaceShowsFront(progress = 0.75f, forward = false))
    }

    @Test
    fun `book spread keeps contiguous page range`() {
        val pages = pages(5)
        val landscape = buildBookSpreads(pages, columns = 2)
        assertEquals(listOf(0), landscape[0].indices)
        assertEquals(listOf(1, 2), landscape[1].indices)
        assertEquals(listOf(3, 4), landscape[2].indices)
        assertEquals(1, landscape[1].startIndex)
        assertEquals(2, landscape[1].pageCount)
    }
}
