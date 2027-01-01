package com.reader.app.ui

import androidx.compose.ui.text.AnnotatedString
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PaginationTest {

    private fun lineMetrics(text: String): ChapterLineMetrics {
        val starts = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
        var offset = 0
        for (line in text.split('\n')) {
            starts += offset
            ends += offset + line.length
            offset += line.length + 1
        }
        val count = starts.size
        return ChapterLineMetrics(
            lineStarts = starts.toIntArray(),
            lineEnds = ends.toIntArray(),
            lineTops = FloatArray(count) { it * 10f },
            lineBottoms = FloatArray(count) { (it + 1) * 10f },
        )
    }

    @Test
    fun `при лишней строке после перевёрстки переносим текст на следующую страницу`() {
        val text = AnnotatedString("line0\nline1\nline2")
        val pages = sliceChapterPages(
            chapterIndex = 0,
            text = text,
            metrics = lineMetrics(text.text),
            height = 20,
            measurePageHeight = { page ->
                if (page.content.text == "line0\nline1") 30 else 20
            },
        )
        assertEquals(listOf("line0", "line1\nline2"), pages.map { it.content.text })
        assertEquals(listOf(0, 6), pages.map { it.chapterOffset })
    }

    @Test
    fun `перевод строки на границе страницы не создаёт пустую строку при показе`() {
        val page = ReaderPage(0, 0, AnnotatedString("line0\n"))
        assertEquals("line0", page.displayContent.text)
        assertEquals("line0\n", page.content.text)
    }

    @Test
    fun `иллюстрация-оформление остаётся на странице абзаца и отнимает высоту`() {
        val text = AnnotatedString("line0\nline1\nline2\nline3")
        val metrics = lineMetrics(text.text)
        val chapter = ParsedBook.Chapter(
            title = null,
            paragraphs = listOf("line0", "line1", "line2", "line3"),
            images = listOf(
                ChapterImage(
                    sourceRef = "i1",
                    afterParagraph = 2,
                    width = 100,
                    height = 50,
                    mediaType = "image/png",
                ),
            ),
        )
        val image = chapter.images.single()
        val pages = sliceChapterPages(
            chapterIndex = 0,
            text = text,
            metrics = metrics,
            height = 25,
            attachments = listOf(
                PageAttachment(offset = 11, image = image, heightPx = 8, header = false),
            ),
        )
        // Страница с концом абзаца line1 получает картинку и не вмещает line2.
        assertEquals(listOf("line0", "line1", "line2\nline3"), pages.map { it.content.text })
        assertTrue(pages[0].footerImages.isEmpty())
        assertEquals(listOf(image), pages[1].footerImages)
        assertTrue(pages[2].footerImages.isEmpty())
    }

    @Test
    fun `строки режутся на страницы по высоте`() {
        val text = AnnotatedString("line0\nline1\nline2\nline3\nline4")
        val metrics = lineMetrics(text.text)
        val pages = sliceChapterPages(0, text, metrics, height = 25)

        assertEquals(listOf(0, 12, 24), pages.map { it.chapterOffset })
        assertEquals(listOf("line0\nline1", "line2\nline3", "line4"), pages.map { it.content.text })
        assertTrue(pages.all { it.chapterIndex == 0 })
    }

    @Test
    fun `якорь начинает страницу с нужной строки`() {
        val text = AnnotatedString("line0\nline1\nline2\nline3\nline4")
        val metrics = lineMetrics(text.text)
        // Строка line3 обычно попадает серединой на вторую страницу (12..23).
        val pages = sliceChapterPages(0, text, metrics, height = 25, anchorOffset = 18)

        // Страница до якоря стала короче, а страница с якорем начинается ровно с него.
        assertEquals(listOf(0, 12, 18), pages.map { it.chapterOffset })
        assertEquals(listOf("line0\nline1", "line2", "line3\nline4"), pages.map { it.content.text })
    }

    @Test
    fun `якорь на границе страницы не меняет разбивку`() {
        val text = AnnotatedString("line0\nline1\nline2\nline3\nline4")
        val metrics = lineMetrics(text.text)
        val pages = sliceChapterPages(0, text, metrics, height = 25, anchorOffset = 12)
        assertEquals(listOf(0, 12, 24), pages.map { it.chapterOffset })
    }

    @Test
    fun `пустая строка не начинает страницу`() {
        val text = AnnotatedString("line0\n\nline2")
        val metrics = lineMetrics(text.text)
        val pages = sliceChapterPages(0, text, metrics, height = 15)

        assertEquals(listOf(0, 7), pages.map { it.chapterOffset })
        assertEquals(listOf("line0", "line2"), pages.map { it.content.text })
    }


    private fun wrappedLines(text: String, ends: List<Int>): ChapterLineMetrics {
        // Строки заданы вручную: нужен перенос внутри слова без пробелов.
        val starts = mutableListOf(0)
        val lineEnds = mutableListOf<Int>()
        for (end in ends) {
            lineEnds += end
            if (end < text.length) starts += end
        }
        val count = lineEnds.size
        return ChapterLineMetrics(
            lineStarts = starts.toIntArray(),
            lineEnds = lineEnds.toIntArray(),
            lineTops = FloatArray(count) { it * 10f },
            lineBottoms = FloatArray(count) { (it + 1) * 10f },
        )
    }

    @Test
    fun `перенос в конце страницы получает дефис`() {
        val text = AnnotatedString("слово")
        val metrics = wrappedLines(text.text, listOf(3, 5))
        val pages = sliceChapterPages(0, text, metrics, height = 10, hyphenate = true)

        assertEquals(listOf("сло", "во"), pages.map { it.content.text })
        assertTrue(pages[0].hyphenatedEnd)
        assertEquals("сло-", pages[0].displayContent.text)
        assertFalse(pages[1].hyphenatedEnd)
        assertEquals("во", pages[1].displayContent.text)
    }

    @Test
    fun `без переносов и на пробеле дефис не добавляется`() {
        val word = AnnotatedString("слово")
        val wordPages = sliceChapterPages(
            chapterIndex = 0,
            text = word,
            metrics = wrappedLines(word.text, listOf(3, 5)),
            height = 10,
            hyphenate = false,
        )
        assertFalse(wordPages[0].hyphenatedEnd)
        assertEquals("сло", wordPages[0].displayContent.text)

        val spaced = AnnotatedString("сло во")
        val spacedPages = sliceChapterPages(
            chapterIndex = 0,
            text = spaced,
            metrics = wrappedLines(spaced.text, listOf(3, 6)),
            height = 10,
            hyphenate = true,
        )
        assertFalse(spacedPages[0].hyphenatedEnd)
    }

    @Test
    fun `после явного дефиса второй дефис не добавляется`() {
        val text = AnnotatedString("кто-то")
        val pages = sliceChapterPages(
            chapterIndex = 0,
            text = text,
            metrics = wrappedLines(text.text, listOf(4, 6)),
            height = 10,
            hyphenate = true,
        )
        assertEquals("кто-", pages[0].content.text)
        assertFalse(pages[0].hyphenatedEnd)
        assertEquals("кто-", pages[0].displayContent.text)
    }

    @Test
    fun `кэш строк измеряет главу один раз`() = runBlocking {
        val text = AnnotatedString("line0\nline1")
        val metrics = lineMetrics(text.text)
        val cache = ChapterLineCache(2)
        var calls = 0

        assertFalse(cache.isComplete(listOf(text, AnnotatedString("вторая"))))
        val first = cache.getOrMeasure(0) {
            calls++
            metrics
        }
        val second = cache.getOrMeasure(0) {
            calls++
            metrics
        }

        assertSame(metrics, first)
        assertSame(metrics, second)
        assertEquals(1, calls)
        assertSame(metrics, cache.peek(0))
        assertFalse(cache.isComplete(listOf(text, AnnotatedString("вторая"))))
        assertTrue(cache.isComplete(listOf(text, AnnotatedString(""))))
    }
}
