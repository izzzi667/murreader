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
    private val backupFile = File(context.filesDir, "library.json.bak")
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
                // Повреждённый или отозванный URI не должен срывать импорт остальных книг.
                val book = runCatching { importOne(uri, books) }.getOrNull() ?: continue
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
        val rawName = displayName ?: uri.lastPathSegment ?: return null
        val name = rawName.replace(Regex("[/\\\\\\u0000]"), "_").trim()
        if (name.isBlank()) return null
        val format = BookFormat.fromFileName(name) ?: return null
        // Если провайдер сообщил размер, дубликат отсеиваем до копирования файла.
        if (size > 0L && existing.any { it.sourceFileName == name && it.sizeBytes == size }) return null

        // id книги и UUID-префикс файла совпадают: по нему индекс восстанавливается
        // после повреждения, и заметки/прогресс в DataStore остаются привязаны к книге.
        val id = UUID.randomUUID().toString()
        val target = File(booksDir, "${id}_$name")
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } != null
        }.getOrDefault(false)
        if (!copied) {
            target.delete()
            return null
        }
        // Провайдер мог не сообщить размер — тогда проверяем дубликат по фактическому.
        val actualSize = target.length()
        if (existing.any { it.sourceFileName == name && it.sizeBytes == actualSize }) {
            target.delete()
            return null
        }

        return Book(
            id = id,
            title = Book.defaultTitleOf(name),
            fileName = target.name,
            format = format,
            sizeBytes = actualSize,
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

    /**
     * Читает индекс. Если основной файл повреждён, берёт резервную копию, а если
     * и её нет — восстанавливает список по файлам в books/, чтобы книги не «исчезли».
     */
    private fun readIndex(): List<Book> {
        readIndexFile(indexFile)?.let { return it }
        readIndexFile(backupFile)?.let { return it }
        val recovered = rebuildIndex()
        // Восстановленный индекс сразу сохраняем, чтобы не сканировать books/ на каждый запрос.
        if (recovered.isNotEmpty()) runCatching { writeIndex(recovered) }
        return recovered
    }

    private fun readIndexFile(file: File): List<Book>? {
        if (!file.exists()) return null
        return runCatching { json.decodeFromString<List<Book>>(file.readText()) }.getOrNull()
    }

    /** Восстанавливает индекс по реально лежащим книгам (имя, формат, размер). */
    private fun rebuildIndex(): List<Book> {
        val files = booksDir.listFiles()?.filter { it.isFile } ?: emptyList()
        val recovered = files.mapNotNull { file ->
            val format = BookFormat.fromFileName(file.name) ?: return@mapNotNull null
            // Новые файлы несут id книги в UUID-префиксе; старые получают синтетический id.
            val id = Book.uuidPrefixOf(file.name)
                ?: UUID.nameUUIDFromBytes(file.name.toByteArray()).toString()
            Book(
                id = id,
                title = Book.defaultTitleOf(Book.sourceFileNameOf(file.name)),
                fileName = file.name,
                format = format,
                sizeBytes = file.length(),
                addedAt = file.lastModified(),
            )
        }
        return recovered
    }

    /** Атомарная запись: сначала во временный файл, затем переименование поверх индекса. */
    private fun writeIndex(books: List<Book>) {
        val text = json.encodeToString(books)
        val tmp = File(indexFile.parentFile, "${indexFile.name}.tmp")
        tmp.writeText(text)
        // Предыдущая версия остаётся запасной на случай повреждения основной,
        // но копируем только заведомо читаемый индекс — битый не затирает хорошую копию.
        if (indexFile.exists() && readIndexFile(indexFile) != null) {
            runCatching { indexFile.copyTo(backupFile, overwrite = true) }
        }
        if (tmp.renameTo(indexFile)) return
        // На некоторых ФС rename поверх существующего файла не работает.
        indexFile.delete()
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(text)
            tmp.delete()
        }
    }

    companion object {
        @Volatile
        private var shared: LibraryRepository? = null

        /** Один экземпляр на процесс: общий Mutex защищает индекс от гонок ViewModel. */
        fun get(context: Context): LibraryRepository =
            shared ?: synchronized(this) {
                shared ?: LibraryRepository(context.applicationContext).also { shared = it }
            }
    }
}
