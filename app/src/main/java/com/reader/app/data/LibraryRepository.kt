package com.reader.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.UUID

class LibraryRepository(private val context: Context) {

    private val booksDir: File = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir: File = File(context.filesDir, "covers").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "library.json")
    private val backupFile = File(context.filesDir, "library.json.bak")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val mutex = Mutex()

    /** Сигнал об изменении индекса: по нему обновляются открытые экраны библиотеки. */
    private val _changes = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    /** Итог импорта книги из потока: дубликат и настоящая ошибка различаются для UI. */
    sealed interface ImportBookResult {
        data class Imported(val book: Book) : ImportBookResult
        data object Duplicate : ImportBookResult
        data class Failed(val error: Throwable) : ImportBookResult
    }

    /** Итог импорта файла из SAF: существующая книга тоже возвращается, чтобы её открыть. */
    sealed interface ImportUriResult {
        data class Imported(val book: Book) : ImportUriResult
        data class Existing(val book: Book) : ImportUriResult
        data class Failed(val reason: String) : ImportUriResult
    }

    // Имена файлов приходят в том числе из синхронизации, поэтому всегда
    // сводятся к простому имени внутри каталога (без `../` и разделителей).
    fun booksFile(book: Book): File =
        File(booksDir, safeSyncFileName(book.fileName, "book_${book.id.hashCode()}.bin"))

    /** Файл обложки, если она уже извлечена. */
    fun coverFile(book: Book): File? =
        book.coverFileName?.let(::coverFileByName)?.takeIf { it.exists() }

    /** Сохраняет обложку и записывает её имя в индекс библиотеки. */
    suspend fun saveCover(book: Book, bytes: ByteArray): Book = withContext(Dispatchers.IO) {
        mutex.withLock {
            val name = "${book.id}.img"
            coverFileByName(name).writeBytes(bytes)
            val updated = book.copy(coverFileName = name, updatedAt = System.currentTimeMillis())
            writeIndex(readIndex().map { if (it.id == book.id) updated else it })
            updated
        }
    }

    suspend fun listBooks(): List<Book> = withContext(Dispatchers.IO) {
        mutex.withLock { readIndex() }
    }

    suspend fun importUris(uris: List<Uri>): List<ImportUriResult> = withContext(Dispatchers.IO) {
        val results = mutableListOf<ImportUriResult>()
        mutex.withLock {
            val books = readIndex().toMutableList()
            var changed = false
            for (uri in uris) {
                // Повреждённый или отозванный URI не должен срывать импорт остальных книг.
                val result = try {
                    importOne(uri, books)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ImportUriResult.Failed(e.message ?: "Ошибка импорта")
                }
                if (result is ImportUriResult.Imported) {
                    books += result.book
                    changed = true
                }
                results += result
            }
            if (changed) writeIndex(books)
        }
        results
    }

    suspend fun importBooks(uris: List<Uri>): List<Book> =
        importUris(uris).mapNotNull { (it as? ImportUriResult.Imported)?.book }

    private fun importOne(uri: Uri, existing: List<Book>): ImportUriResult {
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
        val rawName = displayName ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: return ImportUriResult.Failed("Не удалось определить имя файла")
        val name = rawName.replace(Regex("[/\\\\\\u0000]"), "_").trim()
        if (name.isBlank()) return ImportUriResult.Failed("Пустое имя файла")
        // Если провайдер сообщил размер, дубликат отсеиваем до копирования файла.
        if (size > 0L) {
            existing.firstOrNull { it.sourceFileName == name && it.sizeBytes == size }
                ?.let { return ImportUriResult.Existing(it) }
        }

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
            return ImportUriResult.Failed("Не удалось прочитать файл")
        }
        // Провайдер мог не сообщить размер — тогда проверяем дубликат по фактическому.
        val actualSize = target.length()
        existing.firstOrNull { it.sourceFileName == name && it.sizeBytes == actualSize }
            ?.let {
                target.delete()
                return ImportUriResult.Existing(it)
            }
        // Формат zip определяется после копирования по содержимому архива.
        val format = BookFormat.detect(target)
        if (format == null) {
            target.delete()
            return ImportUriResult.Failed("Формат не поддерживается")
        }

        val now = System.currentTimeMillis()
        return ImportUriResult.Imported(
            Book(
                id = id,
                title = Book.defaultTitleOf(name),
                fileName = target.name,
                format = format,
                sizeBytes = actualSize,
                addedAt = now,
                updatedAt = now,
            )
        )
    }

    /**
     * Добавляет книгу из потока (например, скачанной из OPDS).
     * Дубликат и ошибка сохранения различаются через [ImportBookResult].
     */
    suspend fun importBook(name: String, input: InputStream): ImportBookResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val books = readIndex().toMutableList()
            val result = try {
                input.use { stream -> importStream(name, stream, books) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportBookResult.Failed(e)
            }
            if (result is ImportBookResult.Imported) {
                books += result.book
                try {
                    writeIndex(books)
                } catch (e: CancellationException) {
                    booksFile(result.book).delete()
                    throw e
                } catch (e: Exception) {
                    booksFile(result.book).delete()
                    return@withLock ImportBookResult.Failed(e)
                }
            }
            result
        }
    }

    private fun importStream(rawName: String, input: InputStream, existing: List<Book>): ImportBookResult {
        val name = rawName.replace(Regex("[/\\\\\\u0000]"), "_").trim()
        if (name.isBlank()) return ImportBookResult.Failed(IllegalArgumentException("Пустое имя файла"))
        val id = UUID.randomUUID().toString()
        val target = File(booksDir, "${id}_$name")
        try {
            target.outputStream().use { output -> input.copyTo(output) }
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        val actualSize = target.length()
        if (existing.any { it.sourceFileName == name && it.sizeBytes == actualSize }) {
            target.delete()
            return ImportBookResult.Duplicate
        }
        // Формат zip определяется после сохранения по содержимому архива.
        val format = BookFormat.detect(target)
        if (format == null) {
            target.delete()
            return ImportBookResult.Failed(IllegalArgumentException("Формат не поддерживается"))
        }
        return ImportBookResult.Imported(
            Book(
                id = id,
                title = Book.defaultTitleOf(name),
                fileName = target.name,
                format = format,
                sizeBytes = actualSize,
                addedAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteBook(book: Book) {
        // Сначала надгробие: если удаление прервётся, книга не воскреснет из
        // снапшота другого устройства, а файлы уже можно безопасно удалить.
        SyncTombstoneStore(context).add(SyncTombstoneType.BOOK, book.id)
        withContext(Dispatchers.IO) {
            mutex.withLock {
                booksFile(book).delete()
                coverFile(book)?.delete()
                writeIndex(readIndex().filterNot { it.id == book.id })
            }
        }
    }

    suspend fun updateBook(book: Book) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val updated = book.copy(updatedAt = System.currentTimeMillis())
            writeIndex(readIndex().map { if (it.id == book.id) updated else it })
        }
    }

    /**
     * Обновляет только поля, полученные парсером при первом разборе (название,
     * автор, число страниц), и только если их не успела изменить синхронизация.
     * Не поднимает updatedAt: служебные метаданные одного устройства не должны
     * перебивать пользовательские правки библиотеки с другого.
     */
    suspend fun updateParsedMetadata(
        bookId: String,
        expectedTitle: String,
        expectedAuthor: String?,
        expectedPageCount: Int,
        title: String,
        author: String?,
        pageCount: Int,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val books = readIndex()
            val current = books.firstOrNull { it.id == bookId } ?: return@withLock
            val merged = current.copy(
                title = if (current.title == expectedTitle) title else current.title,
                author = if (current.author == expectedAuthor) author else current.author,
                pageCount = if (current.pageCount == expectedPageCount) pageCount else current.pageCount,
            )
            if (merged != current) {
                writeIndex(books.map { if (it.id == bookId) merged else it })
            }
        }
    }

    /** Запоминает SHA-256 файла книги, не меняя её пользовательскую версию. */
    suspend fun setContentHash(bookId: String, hash: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val books = readIndex()
            val target = books.firstOrNull { it.id == bookId } ?: return@withLock
            if (target.contentHash == hash) return@withLock
            writeIndex(books.map { if (it.id == bookId) it.copy(contentHash = hash) else it })
        }
    }

    /**
     * Применяет итог слияния библиотеки: заменяет индекс и удаляет файлы книг,
     * которые были удалены на другом устройстве. [removedIds] — id удалённых книг.
     * [localSnapshot] — локальный индекс на начало синхронизации (не ответ сети!):
     * по нему отличаем импортированные/удалённые во время сети книги от обычных.
     * Более свежие локальные метаданные сохраняются, если файл и обложка не менялись.
     */
    suspend fun replaceBooksForSync(
        books: List<Book>,
        removedIds: Set<String>,
        localSnapshot: List<Book> = emptyList(),
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val existing = readIndex()
            val snapshotById = localSnapshot.associateBy { it.id }
            val existingById = existing.associateBy { it.id }
            val currentById = existingById.filter { (id, current) ->
                snapshotById[id]?.let { old -> current.updatedAt > old.updatedAt } == true
            }
            // Книги, импортированные во время сетевой синхронизации, в снимке
            // отсутствуют — их нельзя удалять как «удалённые с сервера».
            val addedDuringSync = existingById.filterKeys { it !in snapshotById }
            // Книги, удалённые локально во время синхронизации: были в снимке,
            // но пропали из индекса — не воскрешаем их записью из old-снимка.
            val locallyDeleted = snapshotById.keys - existingById.keys
            val synced = books.filterNot { it.id in locallyDeleted }
            val mergedBooks = (synced.map { book ->
                currentById[book.id]?.takeIf {
                    it.fileName == book.fileName && it.coverFileName == book.coverFileName
                }?.copy(contentHash = book.contentHash) ?: book
            } + addedDuringSync.values).distinctBy { it.id }
            val finalIds = mergedBooks.map { it.id }.toSet()
            // Удалённые на другом устройстве книги и книги, убранные из индекса без надгробия.
            (removedIds + existingById.keys.filter { it !in finalIds }).forEach removal@{ id ->
                val old = existingById[id] ?: return@removal
                booksFile(old).delete()
                coverFile(old)?.delete()
            }
            // Если у оставшейся книги сменились имена файлов, старые копии удаляем.
            mergedBooks.filter { book ->
                currentById[book.id]?.let {
                    it.fileName == book.fileName && it.coverFileName == book.coverFileName
                } != true
            }.forEach removal@{ book ->
                val old = existingById[book.id] ?: return@removal
                if (old.fileName != book.fileName) booksFile(old).delete()
                if (old.coverFileName != null && old.coverFileName != book.coverFileName) {
                    coverFileByName(old.coverFileName).delete()
                }
            }
            writeIndex(mergedBooks)
        }
    }

    /** Записывает файл обложки при получении с другого устройства. */
    suspend fun writeCoverFile(name: String, bytes: ByteArray): File = withContext(Dispatchers.IO) {
        coversDir.mkdirs()
        val target = coverFileByName(name)
        val tmp = File(coversDir, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                error("Не удалось сохранить обложку")
            }
        }
        target
    }

    /** Файл обложки по имени в files/covers (может ещё не существовать). */
    fun coverFileByName(name: String): File =
        File(coversDir, safeSyncFileName(name, "cover.img"))

    /** Записывает файл книги при получении с другого устройства, не меняя индекс. */
    suspend fun writeBookFile(book: Book, source: File) = withContext(Dispatchers.IO) {
        mutex.withLock {
            booksDir.mkdirs()
            val target = booksFile(book)
            val tmp = File(booksDir, "${target.name}.tmp")
            source.inputStream().use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    error("Не удалось сохранить файл книги")
                }
            }
            // Старый файл удаляет replaceBooksForSync после обновления индекса:
            // удаление здесь оставило бы книгу без файла при отмене синхронизации.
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
            val format = BookFormat.detect(file) ?: return@mapNotNull null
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
        if (tmp.renameTo(indexFile)) {
            _changes.tryEmit(Unit)
            return
        }
        // На некоторых ФС rename поверх существующего файла не работает.
        indexFile.delete()
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(text)
            tmp.delete()
        }
        _changes.tryEmit(Unit)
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
