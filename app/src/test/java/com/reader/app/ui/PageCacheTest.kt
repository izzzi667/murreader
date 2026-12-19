package com.reader.app.ui

import com.reader.app.data.ReaderSettings
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import androidx.compose.ui.unit.sp

class PageCacheTest {

    private fun tempDir(): File = File.createTempFile("pages", "").let {
        it.delete()
        it.mkdirs()
        it
    }

    @Test
    fun `записанная разбивка читается обратно`() {
        val dir = tempDir()
        val cache = PageCache(dir)
        val pages = listOf(
            CachedPage(0, 0, 100),
            CachedPage(0, 100, 180, imageRef = "pic.png"),
            CachedPage(1, 0, 50),
        )
        cache.write("book", "fp1", pages)
        assertEquals(pages, cache.read("book", "fp1"))
        dir.deleteRecursively()
    }

    @Test
    fun `чужой отпечаток не подходит`() {
        val dir = tempDir()
        val cache = PageCache(dir)
        cache.write("book", "fp1", listOf(CachedPage(0, 0, 10)))
        assertNull(cache.read("book", "fp2"))
        assertNull(cache.read("other", "fp1"))
        dir.deleteRecursively()
    }

    @Test
    fun `старые варианты чистятся`() {
        val dir = tempDir()
        val cache = PageCache(dir)
        repeat(5) { index ->
            cache.write("book", "fp$index", listOf(CachedPage(0, 0, 10 + index)))
            Thread.sleep(5)
        }
        val files = dir.listFiles()!!.filter { it.name.startsWith("pages_book_") }
        assertEquals(3, files.size)
        // Свежие варианты остались.
        assertTrue(cache.read("book", "fp4") != null)
        assertTrue(cache.read("book", "fp0") == null)
        dir.deleteRecursively()
    }

    @Test
    fun `удаление книги чистит кэш`() {
        val dir = tempDir()
        val cache = PageCache(dir)
        cache.write("book", "fp1", listOf(CachedPage(0, 0, 10)))
        cache.write("other", "fp2", listOf(CachedPage(0, 0, 10)))
        cache.delete("book")
        assertNull(cache.read("book", "fp1"))
        assertTrue(cache.read("other", "fp2") != null)
        dir.deleteRecursively()
    }

    @Test
    fun `отпечаток зависит от настроек и размеров`() {
        val base = pageFingerprint("book", 10, 20, ReaderSettings(), 400, 800)
        assertEquals(base, pageFingerprint("book", 10, 20, ReaderSettings(), 400, 800))
        assertNotEquals(base, pageFingerprint("book", 11, 20, ReaderSettings(), 400, 800))
        assertNotEquals(base, pageFingerprint("book", 10, 20, ReaderSettings(fontSizeSp = 20f), 400, 800))
        assertNotEquals(base, pageFingerprint("book", 10, 20, ReaderSettings(), 401, 800))
        assertNotEquals(base, pageFingerprint("book", 10, 20, ReaderSettings(hyphenation = false), 400, 800))
        assertNotEquals(base, pageFingerprint("book", 10, 20, ReaderSettings(paragraphGap = 2), 400, 800))
        assertNotEquals(base, pageFingerprint("book", 10, 20, ReaderSettings(firstLineIndent = true), 400, 800))
    }

    @Test
    fun `страница превращается в кэш и обратно без потерь`() {
        val parsed = ParsedBook(
            title = "t",
            author = null,
            chapters = listOf(ParsedBook.Chapter(null, listOf("Первый абзац.", "Второй абзац."))),
        )
        val texts = parsed.chapters.map { layoutChapter(it).toAnnotatedString(10.sp) }
        val page = ReaderPage(0, 0, texts[0])
        val restored = page.toCachedPage().toReaderPage(parsed, texts)
        assertEquals(page.chapterIndex, restored.chapterIndex)
        assertEquals(page.chapterOffset, restored.chapterOffset)
        assertEquals(page.content.text, restored.content.text)
    }

    @Test
    fun `страница с картинкой восстанавливает ссылку`() {
        val image = ChapterImage("pic.png", 0, 10, 20, "image/png")
        val parsed = ParsedBook(
            title = "t",
            author = null,
            chapters = listOf(ParsedBook.Chapter(null, listOf("Текст"), listOf(image))),
        )
        val texts = parsed.chapters.map { layoutChapter(it).toAnnotatedString(10.sp) }
        val page = ReaderPage(0, 5, texts[0].subSequence(0, 4), image)
        val restored = page.toCachedPage().toReaderPage(parsed, texts)
        assertEquals(image, restored.image)
        assertEquals(5, restored.chapterOffset)
    }
}
