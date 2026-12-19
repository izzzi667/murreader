package com.reader.app.data

import com.reader.app.parser.ParsedBook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class KosyncTest {

    private lateinit var dir: File

    /** Детерминированные байты: тот же рисунок используется для эталонных MD5. */
    private fun sample(size: Int) = ByteArray(size) { ((it * 37 + it / 7 + 11) % 256).toByte() }

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("kosync-test").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `partial md5 samples the file like koreader`() {
        val file = File(dir, "sample.bin").apply { writeBytes(sample(10_000)) }
        assertEquals("35aac8eb78d31a7243fe805abd97f948", KosyncDocument.partialMd5(file))
    }

    @Test
    fun `booklore variant starts at the beginning of the file`() {
        val file = File(dir, "sample.bin").apply { writeBytes(sample(10_000)) }
        assertEquals("f5d7f0584ac5b23a2dab6328afe74d9a", KosyncDocument.bookloreMd5(file))
    }

    @Test
    fun `partial md5 of a short file hashes only the first sample`() {
        val file = File(dir, "k1000.bin").apply { writeBytes(sample(1_000)) }
        assertEquals("e4506c78075d48ce1df6988f65fa419b", KosyncDocument.partialMd5(file))
        assertEquals("1824c89bff4fbb0d3672b12dcb4d9a11", KosyncDocument.bookloreMd5(file))
    }

    @Test
    fun `file shorter than the first offset hashes nothing`() {
        val file = File(dir, "tiny.bin").apply { writeText("hello world") }
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", KosyncDocument.partialMd5(file))
        // Grimmory читает с нуля, поэтому у него хэш обычного MD5 файла.
        assertEquals("5eb63bbbe01eeed093cb22bb8f5acdc3", KosyncDocument.bookloreMd5(file))
    }

    @Test
    fun `filename digest matches koreader md5`() {
        assertEquals("1effe974b06333bf318379168348942a", KosyncDocument.md5("pushkin.fb2"))
    }

    @Test
    fun `document ids use both content variants or the source filename`() {
        val book = Book(
            id = "book-1",
            title = "Книга",
            fileName = "0c7a2b6e-1111-2222-3333-444455556666_pushkin.fb2",
            format = BookFormat.FB2,
        )
        val file = File(dir, book.fileName).apply { writeBytes(sample(10_000)) }
        assertEquals(
            listOf("35aac8eb78d31a7243fe805abd97f948", "f5d7f0584ac5b23a2dab6328afe74d9a"),
            KosyncDocument.documentIds(book, file, KosyncChecksum.Content),
        )
        assertEquals(
            listOf("1effe974b06333bf318379168348942a"),
            KosyncDocument.documentIds(book, file, KosyncChecksum.FileName),
        )
    }

    @Test
    fun `progress round trip`() {
        val position = BookPosition(chapterIndex = 3, paragraphIndex = 12, offset = 345)
        assertEquals(position, KosyncDocument.decodeProgress(KosyncDocument.encodeProgress(position)))
    }

    @Test
    fun `foreign progress strings are ignored`() {
        assertNull(KosyncDocument.decodeProgress("/body/DocFragment[12]/body/div/p[5]/text.0"))
        assertNull(KosyncDocument.decodeProgress("mr1:1:x"))
        assertNull(KosyncDocument.decodeProgress("mr1:-1:2"))
        assertNull(KosyncDocument.decodeProgress(""))
    }

    @Test
    fun `position at percent walks chapters by paragraphs`() {
        val book = ParsedBook(
            title = "Книга",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(title = "Глава 1", paragraphs = List(10) { "а" }),
                ParsedBook.Chapter(title = "Глава 2", paragraphs = List(30) { "б" }),
            ),
        )
        assertEquals(BookPosition(0, 0), book.positionAtPercent(0f))
        assertEquals(BookPosition(0, 5), book.positionAtPercent(0.125f))
        assertEquals(BookPosition(1, 0), book.positionAtPercent(0.25f))
        assertEquals(BookPosition(1, 29), book.positionAtPercent(1f))
        assertNull(ParsedBook("Пусто", null, emptyList()).positionAtPercent(0.5f))
    }

    @Test
    fun `server url is normalized`() {
        assertEquals("https://books.example/api/koreader", normalizeServerUrl(" books.example/api/koreader/ "))
        assertEquals("http://127.0.0.1:8080", normalizeServerUrl("http://127.0.0.1:8080/"))
        assertEquals("https://books.example/api", normalizeServerUrl("HTTPS://books.example/api/"))
        assertEquals("", normalizeServerUrl("  "))
        assertEquals("", normalizeServerUrl("https://"))
        assertThrows(IllegalArgumentException::class.java) { normalizeServerUrl("ftp://example.org") }
    }

    @Test
    fun `password is sent as md5`() {
        val settings = KosyncSettings(serverUrl = "https://x", username = "u", password = "999000!")
        assertEquals(KosyncDocument.md5("999000!"), settings.userKey)
        assertEquals(true, settings.configured)
        assertEquals(false, settings.copy(password = "").configured)
    }

    @Test
    fun `progress differs only when position and percent differ`() {
        val position = BookPosition(1, 5)
        // То же место, другой процент округления: не конфликт.
        assertEquals(false, kosyncProgressDiffers(position, 0.50f, position, 0.501f))
        // Разный абзац при том же проценте: не конфликт, процент важнее шума вёрстки.
        assertEquals(false, kosyncProgressDiffers(BookPosition(1, 6), 0.50f, position, 0.50f))
        // Совсем разные позиции: конфликт.
        assertEquals(true, kosyncProgressDiffers(BookPosition(3, 10), 0.80f, position, 0.50f))
        // Локальной позиции нет: сравниваем только процент.
        assertEquals(false, kosyncProgressDiffers(position, 0.25f, null, 0.25f))
        assertEquals(true, kosyncProgressDiffers(position, 0.25f, null, 0.30f))
    }

    @Test
    fun `remote is newer by timestamp or by percent without one`() {
        val stamped = KosyncProgress(document = "d", progress = "p", percentage = 0.2f, timestamp = 1000)
        assertEquals(true, kosyncRemoteIsNewer(stamped, localTimeMs = 500_000, localPercent = 0.9f))
        assertEquals(false, kosyncRemoteIsNewer(stamped, localTimeMs = 2_000_000, localPercent = 0.1f))

        val unstamped = KosyncProgress(document = "d", progress = "p", percentage = 0.4f)
        assertEquals(true, kosyncRemoteIsNewer(unstamped, localTimeMs = 0, localPercent = 0.3f))
        assertEquals(false, kosyncRemoteIsNewer(unstamped, localTimeMs = 0, localPercent = 0.5f))

        // Старая локальная запись без progress_time: сравниваем по проценту, а не по времени сервера.
        assertEquals(false, kosyncRemoteIsNewer(stamped, localTimeMs = 0, localPercent = 0.9f))
        assertEquals(true, kosyncRemoteIsNewer(stamped, localTimeMs = 0, localPercent = 0.1f))
    }
}
