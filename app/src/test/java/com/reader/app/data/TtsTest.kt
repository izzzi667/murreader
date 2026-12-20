package com.reader.app.data

import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsTest {

    @Test
    fun `абзац режется по предложениям и длинным фрагментам`() {
        val text = "Первое длинное предложение книги. Второе длинное предложение книги! И третье?"
        val chunks = splitSpeechChunks(text, maxChars = 40)

        assertEquals(
            listOf("Первое длинное предложение книги.", "Второе длинное предложение книги!", "И третье?"),
            chunks.map { it.text },
        )
        assertEquals(
            "Первое длинное предложение книги.",
            text.substring(chunks[0].start, chunks[0].start + chunks[0].text.length),
        )
    }

    @Test
    fun `длинное предложение делится на части`() {
        val words = List(100) { "слово" }
        val text = words.joinToString(" ") + "."
        val chunks = splitSpeechChunks(text, maxChars = 60)

        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.text.length <= 60 })
        assertTrue(chunks.all { chunk ->
            text.substring(chunk.start, chunk.start + chunk.text.length) == chunk.text
        })
        assertEquals(text, chunks.joinToString(" ") { it.text })
    }

    @Test
    fun `пустой и пунктуационный текст пропускается`() {
        assertTrue(splitSpeechChunks("   \n\n").isEmpty())
        assertTrue(splitSpeechChunks(" * * * ").isEmpty())
    }

    @Test
    fun `навигатор озвучки идёт по главам лениво и умеет назад`() {
        val book = ParsedBook(
            title = "Книга",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(title = null, paragraphs = listOf("", "Первая глава.")),
                ParsedBook.Chapter(title = null, paragraphs = emptyList()),
                ParsedBook.Chapter(title = null, paragraphs = listOf("Вторая глава.", "Продолжение.")),
            ),
        )
        val nav = TtsNavigator(book)
        val first = nav.startAt(BookPosition(0, 0))
        assertNotNull(first)
        assertEquals(0, first!!.chapterIndex)
        assertEquals(1, first.paragraphIndex)
        assertEquals("Первая глава.", first.text)

        val next = nav.next()
        assertNotNull(next)
        assertEquals(2, next!!.chapterIndex)
        assertEquals("Вторая глава.", next.text)
        assertEquals("Продолжение.", nav.next()?.text)
        assertNull(nav.next())
        assertEquals("Вторая глава.", nav.previous()?.text)
        assertEquals("Первая глава.", nav.previous()?.text)
        assertNull(nav.previous())
    }

    @Test
    fun `кнопки вперед и назад переходят между главами`() {
        val book = ParsedBook(
            title = "Книга",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(title = "Глава 1", paragraphs = listOf("Первый абзац.", "Второй абзац.")),
                ParsedBook.Chapter(title = "Глава 2", paragraphs = emptyList()),
                ParsedBook.Chapter(title = "Глава 3", paragraphs = listOf("Третий абзац.")),
            ),
        )
        val nav = TtsNavigator(book)
        val first = nav.startAt(BookPosition(0, 0))!!
        assertEquals("Первый абзац.", first.text)

        // Из середины главы «Вперёд» ведёт на начало следующей непустой главы.
        assertEquals("Второй абзац.", nav.next()?.text)
        val nextChapter = nav.nextChapter()
        assertEquals(2, nextChapter?.chapterIndex)
        assertEquals("Третий абзац.", nextChapter?.text)
        assertNull(nav.nextChapter())

        // «Назад» — на начало предыдущей непустой главы.
        val previousChapter = nav.previousChapter()
        assertEquals(0, previousChapter?.chapterIndex)
        assertEquals("Первый абзац.", previousChapter?.text)
        assertNull(nav.previousChapter())
    }

    @Test
    fun `старт с середины абзаца выбирает его фрагмент`() {
        val book = ParsedBook(
            title = "Книга",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(title = null, paragraphs = listOf("Первый абзац.", "Второй абзац.")),
            ),
        )
        val nav = TtsNavigator(book)
        val seg = nav.startAt(BookPosition(0, 1, 0))
        assertEquals(1, seg?.paragraphIndex)
        assertEquals("Второй абзац.", seg?.text)
    }
}
