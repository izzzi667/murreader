package com.reader.app.data

import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.TocEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class BookTextCacheTest {

    private fun tempDir(): File = File.createTempFile("text", "").let {
        it.delete()
        it.mkdirs()
        it
    }

    private val book = ParsedBook(
        title = "Название",
        author = "Автор",
        chapters = listOf(
            ParsedBook.Chapter(
                title = "Глава",
                paragraphs = listOf("Первый абзац.", "", "Третий абзац."),
                images = listOf(ChapterImage("pic.png", 1, 10, 20, "image/png", "Кот")),
                noteLinks = listOf(NoteLink(0, 1, 2, "n1", "Текст примечания")),
            ),
            ParsedBook.Chapter(title = null, paragraphs = emptyList()),
        ),
        toc = listOf(
            TocEntry("Глава", chapterIndex = 0, paragraphIndex = 0, depth = 0),
            TocEntry("Часть", chapterIndex = 0, paragraphIndex = 2, depth = 1),
        ),
    )

    @Test
    fun `книга сохраняется и читается без потерь`() {
        val dir = tempDir()
        val cache = BookTextCache(dir)
        val fingerprint = textCacheFingerprint("book", 10, 20)
        cache.write("book", fingerprint, book)
        assertEquals(book, cache.read("book", fingerprint))
        dir.deleteRecursively()
    }

    @Test
    fun `чужой отпечаток не подходит`() {
        val dir = tempDir()
        val cache = BookTextCache(dir)
        val fingerprint = textCacheFingerprint("book", 10, 20)
        cache.write("book", fingerprint, book)
        assertNull(cache.read("book", textCacheFingerprint("book", 10, 21)))
        assertNull(cache.read("other", fingerprint))
        dir.deleteRecursively()
    }

    @Test
    fun `для книги остаётся один кэш`() {
        val dir = tempDir()
        val cache = BookTextCache(dir)
        cache.write("book", textCacheFingerprint("book", 10, 20), book)
        Thread.sleep(5)
        cache.write("book", textCacheFingerprint("book", 10, 21), book)
        assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("text_book_") })
        dir.deleteRecursively()
    }

    @Test
    fun `удаление книги чистит кэш`() {
        val dir = tempDir()
        val cache = BookTextCache(dir)
        cache.write("book", textCacheFingerprint("book", 10, 20), book)
        cache.delete("book")
        assertEquals(0, dir.listFiles()!!.size)
        dir.deleteRecursively()
    }

    @Test
    fun `отпечаток зависит от файла`() {
        assertNotEquals(
            textCacheFingerprint("book", 10, 20),
            textCacheFingerprint("book", 11, 20),
        )
        assertEquals(
            textCacheFingerprint("book", 10, 20),
            textCacheFingerprint("book", 10, 20),
        )
    }
}
