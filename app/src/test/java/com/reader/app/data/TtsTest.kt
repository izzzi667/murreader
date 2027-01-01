package com.reader.app.data

import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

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
    fun `возобновление с середины фразы начинает её с начала`() {
        val text = "Первое предложение здесь. Второе предложение здесь. Третье предложение здесь."
        val chunks = splitSpeechChunks(text, maxChars = 40)
        assertEquals(3, chunks.size)

        val insideSecond = chunks[1].start + 5
        val resumed = speechChunkAt(text, insideSecond, maxChars = 40)
        assertEquals(chunks[1], resumed)

        val atBoundary = chunks[1].start + chunks[1].text.length
        assertEquals(chunks[2], speechChunkAt(text, atBoundary, maxChars = 40))
        assertNull(speechChunkAt(text, text.length, maxChars = 40))
    }

    @Test
    fun `ошибки синтеза делятся на повторяемые и окончательные`() {
        assertTrue(isRetryableTtsError(IOException("сеть")))
        assertTrue(isRetryableTtsError(SocketTimeoutException("таймаут")))
        assertTrue(isRetryableTtsError(SileroTtsException(503, "недоступен")))
        assertTrue(isRetryableTtsError(SileroTtsException(429, "лимит")))
        assertFalse(isRetryableTtsError(SileroTtsException(400, "плохой запрос")))
        assertFalse(isRetryableTtsError(SileroTtsException(401, "ключ")))
        assertFalse(isRetryableTtsError(SSLHandshakeException("сертификат")))
        assertFalse(isRetryableTtsError(UnknownHostException("хост")))
        assertFalse(isRetryableTtsError(TlsConfigurationException("неверный PEM")))
        assertFalse(isRetryableTtsError(InsecureHttpException("HTTP не разрешён")))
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
    fun `перемотка ограничена текущей главой и меняет следующий фрагмент`() {
        val book = ParsedBook(
            title = "Книга",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(title = "Первая", paragraphs = listOf("Один.", "Два.", "Три.")),
                ParsedBook.Chapter(title = "Вторая", paragraphs = listOf("Четыре.")),
            ),
        )
        val nav = TtsNavigator(book)
        nav.startAt(null)
        assertEquals(3, nav.fragmentCount)
        assertEquals("Три.", nav.seekInChapter(20)?.text)
        assertEquals(2, nav.fragmentIndex)
        assertEquals("Один.", nav.seekInChapter(-1)?.text)
        assertEquals("Два.", nav.next()?.text)
        assertEquals("Первая", nav.chapterTitle)
        assertEquals("Четыре.", nav.nextChapter()?.text)
        assertEquals(0, nav.fragmentIndex)
        assertEquals(1, nav.fragmentCount)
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
    fun `пауза и смена фрагмента атомарно сбрасывают состояние системного tts`() {
        val spoken = SystemTtsPlaybackState().onSpoken("u1", chunkEnd = 120, chunkStart = 40)
        assertEquals("u1", spoken.utteranceId)
        assertEquals(40, spoken.resumeOffset)

        val paused = spoken.onPaused()
        assertEquals("", paused.utteranceId)
        assertEquals(40, paused.resumeOffset)

        val moved = paused.onSegmentChanged()
        assertEquals("", moved.utteranceId)
        assertEquals(0, moved.chunkEnd)
        assertEquals(0, moved.resumeOffset)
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
