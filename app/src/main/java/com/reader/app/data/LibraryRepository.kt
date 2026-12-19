package com.reader.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class LibraryRepository(private val context: Context) {

    private val booksDir: File = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir: File = File(context.filesDir, "covers").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "library.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val mutex = Mutex()

    fun booksFile(book: Book): File = File(booksDir, book.fileName)

    /** Файл обложки, если она уже извлечена. */
    fun coverFile(book: Book): File? =
        book.coverFileName?.let { File(coversDir, it) }?.takeIf { it.exists() }

    /** Сохраняет обложку и записывает её имя в индекс библиотеки. */
    suspend fun saveCover(book: Book, bytes: ByteArray): Book = withContext(Dispatchers.IO) {
        mutex.withLock {
            val name = "${book.id}.img"
            File(coversDir, name).writeBytes(bytes)
            val updated = book.copy(coverFileName = name)
            writeIndex(readIndex().map { if (it.id == book.id) updated else it })
            updated
        }
    }

    suspend fun listBooks(): List<Book> = withContext(Dispatchers.IO) {
        mutex.withLock { readIndex() }
    }

    suspend fun importBooks(uris: List<Uri>): List<Book> = withContext(Dispatchers.IO) {
        val added = mutableListOf<Book>()
        mutex.withLock {
            val books = readIndex().toMutableList()
            for (uri in uris) {
                val book = importOne(uri, books) ?: continue
                books += book
                added += book
            }
            if (added.isNotEmpty()) writeIndex(books)
        }
        added
    }

    private fun importOne(uri: Uri, existing: List<Book>): Book? {
        val resolver = context.contentResolver
        var displayName: String? = null
        var size = 0L
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val name = displayName ?: uri.lastPathSegment ?: return null
        val format = BookFormat.fromFileName(name) ?: return null
        if (existing.any { it.fileName.endsWith("_$name") && it.sizeBytes == size }) return null

        val target = File(booksDir, "${UUID.randomUUID()}_$name")
        resolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null

        return Book(
            id = UUID.randomUUID().toString(),
            title = name.substringBeforeLast('.'),
            fileName = target.name,
            format = format,
            sizeBytes = target.length(),
            addedAt = System.currentTimeMillis(),
        )
    }

    suspend fun deleteBook(book: Book) = withContext(Dispatchers.IO) {
        mutex.withLock {
            booksFile(book).delete()
            coverFile(book)?.delete()
            writeIndex(readIndex().filterNot { it.id == book.id })
        }
    }

    suspend fun updateBook(book: Book) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeIndex(readIndex().map { if (it.id == book.id) book else it })
        }
    }

    private fun readIndex(): List<Book> = runCatching {
        if (indexFile.exists()) json.decodeFromString<List<Book>>(indexFile.readText()) else emptyList()
    }.getOrDefault(emptyList())

    private fun writeIndex(books: List<Book>) {
        indexFile.writeText(json.encodeToString(books))
    }
}
