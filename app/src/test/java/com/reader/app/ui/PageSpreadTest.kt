package com.reader.app.ui

import androidx.compose.ui.text.AnnotatedString
import com.reader.app.parser.ChapterImage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PageSpreadTest {

    private fun textPage(chapter: Int, offset: Int) = ReaderPage(
        chapterIndex = chapter,
        chapterOffset = offset,
        content = AnnotatedString("text-$chapter-$offset"),
    )

    private fun imagePage(chapter: Int, offset: Int) = ReaderPage(
        chapterIndex = chapter,
        chapterOffset = offset,
        content = AnnotatedString(""),
        image = ChapterImage(
            sourceRef = "img-$offset",
            afterParagraph = 0,
            width = 100,
            height = 100,
            mediaType = "image/png",
        ),
    )

    @Test
    fun `single column keeps one page per spread`() {
        val pages = listOf(textPage(0, 0), textPage(0, 10), textPage(0, 20))
        val spreads = buildPageSpreads(pages, columns = 1)
        assertEquals(3, spreads.size)
        assertEquals(listOf(0, 1, 2), spreads.map { it.startIndex })
        assertArrayEquals(intArrayOf(0, 1, 2), pageToSpreadIndex(pages, spreads))
    }

    @Test
    fun `two columns pair text pages and keep images full spread`() {
        val pages = listOf(
            textPage(0, 0),
            textPage(0, 10),
            imagePage(0, 30),
            textPage(0, 40),
            textPage(0, 50),
            imagePage(0, 60),
            textPage(0, 70),
        )
        val spreads = buildPageSpreads(pages, columns = 2)
        assertEquals(
            listOf(
                listOf(0, 10),
                listOf(30),
                listOf(40, 50),
                listOf(60),
                listOf(70),
            ),
            spreads.map { spread -> spread.pages.map { it.chapterOffset } },
        )
        assertEquals(listOf(0, 2, 3, 5, 6), spreads.map { it.startIndex })
        assertArrayEquals(intArrayOf(0, 0, 1, 2, 2, 3, 4), pageToSpreadIndex(pages, spreads))
    }

    @Test
    fun `page index is converted to spread index for two columns`() {
        val pages = listOf(
            textPage(0, 0),
            textPage(0, 10),
            imagePage(0, 30),
            textPage(0, 40),
            textPage(0, 50),
            imagePage(0, 60),
            textPage(0, 70),
        )
        // Страница 4 лежит в развороте 2 ([40, 50]), а не в развороте 4.
        assertEquals(2, spreadIndexForPage(pages, 4, columns = 2))
        assertEquals(3, spreadIndexForPage(pages, 5, columns = 2))
        assertEquals(4, spreadIndexForPage(pages, 4, columns = 1))
        assertEquals(0, spreadIndexForPage(emptyList(), 5, columns = 2))
    }
}
