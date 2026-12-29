package com.reader.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

class LibraryIndexStoreTest {

    private lateinit var root: File
    private lateinit var booksDir: File
    private lateinit var indexFile: File
    private lateinit var backupFile: File
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    @Before
    fun setUp() {
        root = File(
            System.getProperty("java.io.tmpdir") ?: "/tmp",
            "murreader-index-test-${UUID.randomUUID()}",
        ).apply { mkdirs() }
        booksDir = File(root, "books").apply { mkdirs() }
        indexFile = File(root, "library.json")
        backupFile = File(root, "library.json.bak")
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun store() = LibraryIndexStore(booksDir, indexFile, backupFile)

    private fun sample(id: String, fileName: String, format: BookFormat) = Book(
        id = id,
        title = "Книга $id",
        author = "Автор",
        fileName = fileName,
        format = format,
        sizeBytes = 123,
        addedAt = 777L,
        liked = true,
        pageCount = 42,
        updatedAt = 888L,
    )

    @Test
    fun `main index is read when valid`() {
        val book = sample("id-1", "id-1_book.epub", BookFormat.EPUB)
        indexFile.writeText(json.encodeToString(listOf(book)))
        assertEquals(listOf(book), store().read())
    }

    @Test
    fun `damaged main index falls back to backup with statuses and likes`() {
        val book = sample("id-1", "id-1_book.epub", BookFormat.EPUB)
        indexFile.writeText("{повреждённый индекс")
        backupFile.writeText(json.encodeToString(listOf(book)))
        assertEquals(listOf(book), store().read())
    }

    @Test
    fun `both files damaged rebuilds index from book files and skips unknown formats`() {
        val id = "11111111-2222-3333-4444-555555555555"
        File(booksDir, "${id}_Война и мир.epub").writeBytes(ByteArray(10))
        File(booksDir, "старая_книга.fb2").writeBytes(ByteArray(5))
        File(booksDir, "заметка.unknown").writeText("не книга")
        indexFile.writeText("не json")
        backupFile.writeText("тоже не json")

        val recovered = store().read()
        assertEquals(2, recovered.size)
        val recoveredUuid = recovered.first { it.fileName.endsWith(".epub") }
        assertEquals(id, recoveredUuid.id)
        assertEquals("Война и мир", recoveredUuid.title)
        assertEquals(BookFormat.EPUB, recoveredUuid.format)
        // При восстановлении по файлам статусы и лайки неизвестны, addedAt берётся у файла.
        assertFalse(recoveredUuid.liked)
        assertTrue(recoveredUuid.addedAt > 0L)
        assertTrue(recovered.any { it.format == BookFormat.FB2 })
        // Восстановленный индекс сразу сохранён, поэтому следующий запрос читает его.
        assertTrue(indexFile.readText().contains(id))
    }
}
