package com.reader.app.desktop

import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.Quote
import com.reader.app.parser.BookParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Сквозная проверка десктопного ядра: импорт, разбор, прогресс и заметки. */
class DesktopCoreTest {

    private fun tempDir(): File = Files.createTempDirectory("murreader-test").toFile()

    /** Каталог samples лежит в корне репозитория, а тесты запускаются из каталога модуля. */
    private fun sample(name: String): File {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .first { File(it, "samples").isDirectory }
        return File(root, "samples/$name")
    }

    @Test
    fun importsParsesAndPersistsProgressAndNotes() = runBlocking {
        val root = tempDir()
        val booksDir = File(root, "books")
        val library = DesktopLibrary(
            booksDir = booksDir,
            coversDir = File(root, "covers"),
            indexFile = File(root, "library.json"),
            backupFile = File(root, "library.json.bak"),
        )
        val sample = sample("pushkin.fb2")
        assertTrue("нет тестовой книги $sample", sample.exists())

        val import = sample.inputStream().use { library.importBook("pushkin.fb2", it) }
        assertTrue(import is DesktopLibrary.ImportResult.Imported)
        val book = (import as DesktopLibrary.ImportResult.Imported).book
        assertEquals(1, library.books.value.size)
        assertTrue(library.booksFile(book).exists())

        // Повторный импорт того же файла отсеивается как дубликат.
        val duplicate = sample.inputStream().use { library.importBook("pushkin.fb2", it) }
        assertEquals(DesktopLibrary.ImportResult.Duplicate, duplicate)

        val parsed = BookParser.parse(library.booksFile(book), book.format, book.defaultTitle)
        assertTrue(parsed.chapters.isNotEmpty())
        assertTrue(parsed.chapters.sumOf { it.paragraphs.size } > 0)

        val progressFile = File(root, "progress.json")
        val progress = DesktopProgressStore(progressFile)
        progress.save(book.id, BookPosition(0, 1), isPageMode = false, percent = 0.25f)
        val reopened = DesktopProgressStore(progressFile)
        assertEquals(0.25f, reopened.get(book.id)?.percent ?: 0f, 0.001f)
        assertEquals(1, reopened.get(book.id)?.scroll?.paragraphIndex)
        assertEquals(1, reopened.get(book.id)?.page?.paragraphIndex)

        val notesFile = File(root, "notes.json")
        val notes = DesktopNotesStore(notesFile)
        notes.addBookmark(book.id, Bookmark(id = "b1", position = BookPosition(0, 2), preview = "фрагмент"))
        notes.addQuote(book.id, Quote(id = "q1", position = BookPosition(0, 3), text = "цитата"))
        val reopenedNotes = DesktopNotesStore(notesFile)
        assertNotNull(reopenedNotes.data.value.bookmarks[book.id]?.firstOrNull { it.id == "b1" })
        assertNotNull(reopenedNotes.data.value.quotes[book.id]?.firstOrNull { it.id == "q1" })
    }

    @Test
    fun importsBookFromGenericZip() = runBlocking {
        val root = tempDir()
        val library = DesktopLibrary(
            booksDir = File(root, "books"),
            coversDir = File(root, "covers"),
            indexFile = File(root, "library.json"),
            backupFile = File(root, "library.json.bak"),
        )
        val zipFile = File(root, "book.zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("readme.txt"))
            zip.write("описание".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("pushkin.fb2"))
            zip.write(sample("pushkin.fb2").readBytes())
            zip.closeEntry()
        }

        val results = library.importFiles(listOf(zipFile))
        val imported = results.single() as DesktopLibrary.ImportResult.Imported
        val book = imported.book
        assertEquals(com.reader.app.data.BookFormat.FB2_ZIP, book.format)
        val parsed = BookParser.parse(library.booksFile(book), book.format, book.defaultTitle)
        assertTrue(parsed.chapters.isNotEmpty())
    }

    @Test
    fun externalBookFilesAcceptsPathsAndFileUris() {
        val root = tempDir().apply { mkdirs() }
        val spaced = File(root, "книга с пробелом.fb2").apply { writeText("fb2") }
        val plain = File(root, "book.zip").apply { writeText("zip") }
        val files = externalBookFiles(
            listOf(
                spaced.absolutePath,
                plain.toURI().toString(),
                plain.absolutePath,
                "--ignored",
                File(root, "missing.fb2").absolutePath,
                root.absolutePath,
            ),
        )
        assertEquals(listOf(spaced, plain), files)
    }

    @Test
    fun libraryIndexIsRecoveredFromBookFiles() {
        val root = tempDir()
        val booksDir = File(root, "books").apply { mkdirs() }
        sample("pushkin.txt").copyTo(File(booksDir, "12345678-1234-1234-1234-123456789012_pushkin.txt"))
        val library = DesktopLibrary(
            booksDir = booksDir,
            coversDir = File(root, "covers"),
            indexFile = File(root, "library.json"),
            backupFile = File(root, "library.json.bak"),
        )
        val recovered = library.books.value
        assertEquals(1, recovered.size)
        assertEquals("12345678-1234-1234-1234-123456789012", recovered.first().id)
        assertEquals("pushkin", recovered.first().title)
    }

    @Test
    fun settingsRoundTripKeepsNestedModels() {
        val file = File(tempDir(), "settings.json")
        val store = DesktopSettingsStore(file)
        store.update {
            it.copy(
                reader = it.reader.copy(
                    theme = com.reader.app.data.ReaderTheme.Cocoa,
                    quoteColorNames = mapOf(com.reader.app.data.QuoteColor.Yellow to "Солнце"),
                ),
                kosync = com.reader.app.data.KosyncSettings(username = "reader"),
                drive = DriveSettings(clientId = "client"),
                opdsCatalogs = listOf(
                    com.reader.app.data.OpdsCatalog(id = "c1", name = "Каталог", url = "http://example.org/opds"),
                ),
            )
        }
        val reopened = DesktopSettingsStore(file)
        assertEquals(com.reader.app.data.ReaderTheme.Cocoa, reopened.current.reader.theme)
        assertEquals("Солнце", reopened.current.reader.quoteColorNames[com.reader.app.data.QuoteColor.Yellow])
        assertEquals("reader", reopened.current.kosync.username)
        assertEquals("client", reopened.current.drive.clientId)
        assertEquals(1, reopened.current.opdsCatalogs.size)
    }

    @Test
    fun remoteProgressDoesNotOverwriteNewerLocalPositionAndUnreadSyncs() {
        val store = DesktopProgressStore(File(tempDir(), "progress.json"))
        store.save("book", BookPosition(1, 5), false, 0.4f)
        store.applyRemote("book", BookPosition(0, 1), BookPosition(0, 1), 0.1f, 1L)
        assertEquals(BookPosition(1, 5), store.get("book")?.scroll)
        assertEquals(0.4f, store.get("book")?.percent ?: 0f, 0.001f)

        store.clear("book")
        val unread = store.get("book")
        assertEquals(0f, unread?.percent ?: 1f, 0.001f)
        assertTrue((unread?.updatedAt ?: 0L) > 0L)
        assertEquals(BookPosition(1, 5), unread?.scroll)
    }

    @Test
    fun librarySyncKeepsImportDuringSyncAndDeletesRemoteRemovedBook() = runBlocking {
        val root = tempDir()
        val library = DesktopLibrary(
            booksDir = File(root, "books"),
            coversDir = File(root, "covers"),
            indexFile = File(root, "library.json"),
            backupFile = File(root, "library.json.bak"),
        )
        val first = sample("pushkin.fb2").inputStream().use { library.importBook("pushkin.fb2", it) }
        val bookA = (first as DesktopLibrary.ImportResult.Imported).book
        val snapshot = library.books.value

        // Книга импортирована во время сетевой синхронизации и отсутствует в снимке.
        val second = sample("pushkin.txt").inputStream().use { library.importBook("pushkin.txt", it) }
        val bookB = (second as DesktopLibrary.ImportResult.Imported).book

        // Книга A удалена на другом устройстве (пришла с надгробием и без записи в books).
        library.replaceBooksForSync(
            books = emptyList(),
            removedIds = setOf(bookA.id),
            localSnapshot = snapshot,
        )
        val ids = library.books.value.map { it.id }
        assertEquals(listOf(bookB.id), ids)
        assertTrue(library.booksFile(bookB).exists())
        assertTrue(!library.booksFile(bookA).exists())
    }

    @Test
    fun deleteWritesPersistentTombstoneAndRemovesBook() = runBlocking {
        val root = tempDir()
        val library = DesktopLibrary(
            booksDir = File(root, "books"),
            coversDir = File(root, "covers"),
            indexFile = File(root, "library.json"),
            backupFile = File(root, "library.json.bak"),
        )
        val imported = sample("pushkin.fb2").inputStream().use { library.importBook("pushkin.fb2", it) }
        val book = (imported as DesktopLibrary.ImportResult.Imported).book
        library.delete(book)
        assertTrue(library.books.value.isEmpty())
        assertTrue(!library.booksFile(book).exists())
        val reopened = DesktopLibrary(
            booksDir = File(root, "books"),
            coversDir = File(root, "covers"),
            indexFile = File(root, "library.json"),
            backupFile = File(root, "library.json.bak"),
        )
        assertTrue(reopened.tombstones().any { it.type == com.reader.app.data.SyncTombstoneType.BOOK && it.id == book.id })
    }

    @Test
    fun progressRecordsMergeBySharedDocumentHash() {
        val root = tempDir()
        val settings = DesktopSettingsStore(File(root, "settings.json"))
        val library = DesktopLibrary(
            booksDir = File(root, "books"),
            coversDir = File(root, "covers"),
            indexFile = File(root, "library.json"),
            backupFile = File(root, "library.json.bak"),
        )
        val sync = DriveSync(
            settings,
            library,
            DesktopProgressStore(File(root, "progress.json")),
            DesktopNotesStore(File(root, "notes.json")),
            DesktopStatsStore(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), File(root, "stats.json")),
            DesktopQuoteCardsStore(File(root, "quote_cards"), File(root, "quote_cards.json")),
            DriveAuth(settings),
        )
        val local = com.reader.app.data.SyncProgressRecord(
            bookId = "local-id",
            documents = listOf("doc-1"),
            scrollPosition = BookPosition(0, 1),
            percent = 0.1f,
            updatedAt = 100,
        )
        val remote = com.reader.app.data.SyncProgressRecord(
            bookId = "remote-id",
            documents = listOf("doc-1"),
            pagePosition = BookPosition(3, 5),
            percent = 0.6f,
            updatedAt = 200,
        )
        val merged = sync.mergeProgressRecords(listOf(local), listOf(listOf(remote)))
        assertEquals(1, merged.size)
        assertEquals("remote-id", merged.first().bookId)
        assertEquals(listOf("doc-1"), merged.first().documents)
        assertEquals(BookPosition(3, 5), merged.first().preferredPosition)
        assertEquals(200, merged.first().updatedAt)
    }
}
