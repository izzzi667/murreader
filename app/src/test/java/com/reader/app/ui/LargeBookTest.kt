package com.reader.app.ui

import com.reader.app.parser.EpubParser
import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * Проверки на большой книге — целиком «Война и мир» (EPUB, ~4,4 МБ).
 * Ловят проблемы, которые не видны на маленьких отрывках: парсинг,
 * скорость поиска и согласованность разметки глав.
 */
class LargeBookTest {

    companion object {
        private lateinit var book: ParsedBook

        @JvmStatic
        @BeforeClass
        fun parseOnce() {
            val file = sampleFile("voina-i-mir.epub")
            assumeTrue("Нет файла samples/voina-i-mir.epub", file.exists())
            book = EpubParser.parse(file)
        }
    }

    @Test
    fun `книга разбирается целиком`() {
        assertTrue(book.title.contains("Война и мир", ignoreCase = true))
        assertTrue("глав: ${book.chapters.size}", book.chapters.size > 10)
        val paragraphs = book.chapters.sumOf { it.paragraphs.size }
        assertTrue("абзацев: $paragraphs", paragraphs > 5000)
        val chars = book.chapters.sumOf { chapter -> chapter.paragraphs.sumOf { it.length } }
        assertTrue("символов: $chars", chars > 2_000_000)
    }

    @Test
    fun `поиск находит слова по всей книге`() {
        val князья = searchBook(book, "князь", limit = 10_000)
        assertTrue("найдено «князь»: ${князья.size}", князья.size > 500)
        // Регистр не важен.
        assertEquals(князья.size, searchBook(book, "КНЯЗЬ", limit = 10_000).size)
    }

    @Test
    fun `каждое совпадение действительно указывает на текст`() {
        for (match in searchBook(book, "Андрей", limit = 200)) {
            val paragraph = book.chapters[match.chapterIndex].paragraphs[match.paragraphIndex]
            val found = paragraph.substring(match.matchStart, match.matchStart + match.matchLength)
            assertEquals("Андрей", found)
        }
    }

    @Test
    fun `по умолчанию поиск ограничен`() {
        assertEquals(DEFAULT_SEARCH_LIMIT, searchBook(book, "и").size)
    }

    @Test
    fun `разметка каждой главы согласована с абзацами`() {
        book.chapters.forEachIndexed { index, chapter ->
            val layout = layoutChapter(chapter)
            assertEquals(chapter.paragraphs.size, layout.paragraphStarts.size)
            chapter.paragraphs.forEachIndexed { paragraphIndex, paragraph ->
                val start = layout.paragraphStarts[paragraphIndex]
                assertTrue("глава $index, абзац $paragraphIndex", start in 0..layout.text.length)
                if (paragraph.isNotBlank()) {
                    assertTrue(
                        "глава $index, абзац $paragraphIndex",
                        layout.text.startsWith(paragraph.take(20), start),
                    )
                }
                assertEquals(paragraphIndex, layout.paragraphAt(start))
            }
        }
    }

    @Test
    fun `ссылки на примечания попадают в текст абзацев`() {
        var checked = 0
        book.chapters.forEach { chapter ->
            chapter.noteLinks.forEach { link ->
                val paragraph = chapter.paragraphs.getOrNull(link.paragraphIndex)
                assertTrue("абзац ${link.paragraphIndex} существует", paragraph != null)
                assertTrue("диапазон ${link.start}..${link.end} в абзаце", link.end <= paragraph!!.length)
                assertTrue("цель ссылки не пуста", link.target.isNotBlank())
                checked++
            }
        }
        assertTrue("ссылок: $checked", checked > 0)
    }

    @Test
    fun `большой txt не создаёт гигантскую главу и укладывается в порог памяти`() {
        val file = java.io.File.createTempFile("large-book", ".txt")
        try {
            val paragraph = "Длинный абзац большого текста для проверки памяти. ".repeat(12)
            file.bufferedWriter().use { out ->
                repeat(2000) { out.write(paragraph); out.write("\n\n") }
            }
            val runtime = Runtime.getRuntime()
            runtime.gc()
            fun usedMemory() = runtime.totalMemory() - runtime.freeMemory()
            val before = usedMemory()
            val parsed = com.reader.app.parser.TxtParser.parse(file)
            val after = usedMemory()
            assertTrue("глав: ${parsed.chapters.size}", parsed.chapters.size > 10)
            val maxChapterChars = parsed.chapters.maxOf { chapter ->
                chapter.paragraphs.sumOf { it.length }
            }
            assertTrue(
                "самая большая глава: $maxChapterChars символов",
                maxChapterChars <= com.reader.app.parser.TxtParser.CHAPTER_TARGET_CHARS + 1000,
            )
            // Порог с запасом: регрессия до одной главы и лишних копий текста его превысит.
            assertTrue(
                "прирост памяти: ${(after - before) / 1024 / 1024} МБ",
                after - before < 256L * 1024 * 1024,
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun `иллюстрации из epub извлекаются с размерами`() {
        val images = book.chapters.flatMap { it.images }
        assertTrue("картинок: ${images.size}", images.isNotEmpty())
        images.forEach { image ->
            assertTrue(image.sourceRef.isNotBlank())
            assertTrue("${image.width}x${image.height}", image.width > 0 && image.height > 0)
            assertTrue(image.afterParagraph >= 0)
        }
    }
}

/** Ищет файл образца вверх от рабочей директории теста (app/ или корень проекта). */
internal fun sampleFile(name: String): File {
    var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
    while (dir != null) {
        val candidate = File(dir, "samples/$name")
        if (candidate.exists()) return candidate
        dir = dir.parentFile
    }
    return File("samples/$name")
}
