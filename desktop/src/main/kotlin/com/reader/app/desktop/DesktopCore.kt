package com.reader.app.desktop

import com.reader.app.data.Book
import com.reader.app.data.BookFormat
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.KosyncSettings
import com.reader.app.data.OpdsCatalog
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor
import com.reader.app.data.ReaderSettings
import com.reader.app.data.SyncMerge
import com.reader.app.data.SyncTombstone
import com.reader.app.data.TtsEngine
import com.reader.app.data.SyncTombstoneType
import com.reader.app.parser.CoverExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

/** Каталоги данных приложения на десктопе (по правилам каждой ОС). */
object AppDirs {
    private val home: File = File(System.getProperty("user.home"))

    val data: File = run {
        System.getenv("MURREADER_HOME")?.takeIf { it.isNotBlank() }?.let { return@run File(it) }
        val os = System.getProperty("os.name").lowercase()
        when {
            os.contains("win") -> File(System.getenv("APPDATA")?.let(::File) ?: home, "MurReader")
            os.contains("mac") -> File(home, "Library/Application Support/MurReader")
            else -> File(System.getenv("XDG_DATA_HOME") ?: File(home, ".local/share").path, "MurReader")
        }
    }.apply { mkdirs(); restrictToOwner(this) }

    val books: File get() = dir("books")
    val covers: File get() = dir("covers")
    val cacheText: File get() = dir("cache/text")
    val cachePages: File get() = dir("cache/pages")
    val quoteCards: File get() = dir("quote_cards")
    val quoteCardsMeta: File get() = File(data, "quote_cards.json")
    val stats: File get() = dir("stats")

    val indexFile: File get() = File(data, "library.json")
    val indexBackup: File get() = File(data, "library.json.bak")
    val settingsFile: File get() = File(data, "settings.json")
    val progressFile: File get() = File(data, "progress.json")
    val notesFile: File get() = File(data, "notes.json")

    private fun dir(name: String): File = File(data, name).apply { mkdirs(); restrictToOwner(this) }
}

/**
 * Ограничивает доступ к личным данным владельцем (на POSIX-системах).
 * В каталоге лежат пароли сервисов и токены синхронизации.
 */
fun restrictToOwner(file: File) {
    runCatching {
        if (file.toPath().fileSystem.supportedFileAttributeViews().contains("posix")) {
            val perms = if (file.isDirectory) "rwx------" else "rw-------"
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString(perms))
        }
    }
}

/** Режим чтения на десктопе: прокрутка, страницы, книжный разворот и RSVP. */
enum class DesktopReaderMode { Scroll, Pages, Book, Rsvp }

/** Настройки десктопного приложения: общая модель чтения плюс десктопные разделы. */
@Serializable
data class DesktopSettings(
    val reader: ReaderSettings = ReaderSettings(
        ttsEngine = TtsEngine.Silero,
        progressBlockEnabled = true,
    ),
    /**
     * Книжный разворот — только десктопный режим. Базовый режим из [reader]
     * при этом сохраняется для Android и возвращается при выходе из книги.
     */
    val bookMode: Boolean = false,
    val opdsCatalogs: List<OpdsCatalog> = listOf(
        OpdsCatalog(
            id = "lib-ru-moshkov",
            name = "Библиотека Максима Мошкова",
            url = "https://lib.ru/opds/",
        ),
    ),
    val kosync: KosyncSettings = KosyncSettings(),
    val kosyncDeviceId: String = "",
    val lastBookId: String? = null,
    val windowWidth: Int = 1280,
    val windowHeight: Int = 860,
    val updatesLastCheckAt: Long = 0L,
    val updatesSkippedVersion: String = "",
    val drive: DriveSettings = DriveSettings(),
)

/** Действующий режим чтения с учётом книжного разворота. */
val DesktopSettings.readerMode: DesktopReaderMode
    get() = if (bookMode) DesktopReaderMode.Book else when (reader.mode) {
        com.reader.app.data.ReadingMode.Scroll -> DesktopReaderMode.Scroll
        com.reader.app.data.ReadingMode.Pages -> DesktopReaderMode.Pages
        com.reader.app.data.ReadingMode.Book -> DesktopReaderMode.Book
        com.reader.app.data.ReadingMode.Rsvp -> DesktopReaderMode.Rsvp
    }

/**
 * Применяет выбранный режим: книжный разворот живёт в отдельном флаге `bookMode`,
 * а остальные режимы (включая RSVP) сохраняются в общем `reader.mode`.
 */
fun DesktopSettings.withReaderMode(mode: DesktopReaderMode): DesktopSettings = when (mode) {
    DesktopReaderMode.Book -> copy(bookMode = true)
    DesktopReaderMode.Pages -> copy(
        bookMode = false,
        reader = reader.copy(mode = com.reader.app.data.ReadingMode.Pages),
    )
    DesktopReaderMode.Scroll -> copy(
        bookMode = false,
        reader = reader.copy(mode = com.reader.app.data.ReadingMode.Scroll),
    )
    DesktopReaderMode.Rsvp -> copy(
        bookMode = false,
        reader = reader.copy(mode = com.reader.app.data.ReadingMode.Rsvp),
    )
}

/** Постраничные режимы хранят одну и ту же позицию страницы (RSVP — нет). */
val DesktopReaderMode.usesPages: Boolean
    get() = this == DesktopReaderMode.Pages || this == DesktopReaderMode.Book

/** Настройки синхронизации через Google Drive (OAuth и выбор данных). */
@Serializable
data class DriveSettings(
    val enabled: Boolean = true,
    val clientId: String = "",
    /** Секрет клиента типа «Desktop app» из Google Cloud Console. */
    val clientSecret: String = "",
    val refreshToken: String = "",
    val accessToken: String = "",
    val accessTokenExpiresAt: Long = 0L,
    /** Постоянный идентификатор устройства в облаке. */
    val deviceId: String = "",
    val syncLibrary: Boolean = true,
    val syncSettings: Boolean = true,
    val syncProgress: Boolean = true,
    val syncStats: Boolean = true,
    val syncNotes: Boolean = true,
    /** Синхронизировать ключи API и прочие секреты в настройках (только с паролем шифрования). */
    val syncCredentials: Boolean = false,
    /** Пароль шифрования снапшотов на Диске (пусто — без шифрования). */
    val encryptionPassword: String = "",
    /** После смены пароля нужно перезалить свои ассеты в новом шифровании. */
    val reencryptPending: Boolean = false,
    /** База последнего слияния настроек для трёхстороннего слияния. */
    val settingsSyncBase: Map<String, String> = emptyMap(),
    /**
     * Время последней загрузки снапшотов настроек с других устройств.
     * Неизменившиеся снапшоты пропускаются, чтобы не откатывать локальные правки.
     */
    val settingsSyncSeen: Map<String, Long> = emptyMap(),
    val lastSyncAt: Long = 0L,
    val lastSyncResult: String = "",
)

/**
 * Хранилище настроек в JSON: один файл, атомарная запись во временный файл.
 * Изменения сразу видны подписчикам через [StateFlow].
 */
class DesktopSettingsStore(private val file: File = AppDirs.settingsFile) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<DesktopSettings> = _settings.asStateFlow()

    val current: DesktopSettings get() = _settings.value

    @Synchronized
    fun update(transform: (DesktopSettings) -> DesktopSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        save(next)
    }

    @Synchronized
    fun replace(settings: DesktopSettings) {
        _settings.value = settings
        save(settings)
    }

    private fun load(): DesktopSettings {
        if (!file.exists()) return DesktopSettings()
        return runCatching { json.decodeFromString<DesktopSettings>(file.readText()) }
            .getOrElse { DesktopSettings() }
            .let(DesktopSecretStore::unprotect)
            .let { loaded ->
                // На машине без системного TTS не оставляем пользователя с нерабочим движком.
                if (loaded.reader.ttsEngine == TtsEngine.System && !DesktopSystemTts.available) {
                    loaded.copy(reader = loaded.reader.copy(ttsEngine = TtsEngine.Silero))
                } else {
                    loaded
                }
            }
    }

    @Synchronized
    private fun save(settings: DesktopSettings) {
        com.reader.app.data.runCatchingLogged("DesktopSettings", "Не удалось сохранить settings.json") {
            file.parentFile?.mkdirs()
            com.reader.app.data.AtomicFiles.writeText(
                file,
                json.encodeToString(DesktopSecretStore.protect(settings)),
            )
            restrictToOwner(file)
        }
    }
}

/** Прогресс чтения книги: позиции обоих режимов и процент. */
@Serializable
data class LocalProgress(
    val scroll: BookPosition? = null,
    val page: BookPosition? = null,
    val percent: Float = 0f,
    val updatedAt: Long = 0L,
)

/** Прогресс всех книг в одном JSON-файле. */
class DesktopProgressStore(private val file: File = AppDirs.progressFile) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _all = MutableStateFlow(load())
    val all: StateFlow<Map<String, LocalProgress>> = _all.asStateFlow()

    fun get(bookId: String): LocalProgress? = _all.value[bookId]

    @Synchronized
    fun save(bookId: String, position: BookPosition, isPageMode: Boolean, percent: Float) {
        val old = _all.value[bookId] ?: LocalProgress()
        // Позиция не зависит от вёрстки, поэтому обе формы хранят последнее место:
        // переключение прокрутки и страниц не должно откатывать прогресс.
        val updated = old.copy(
            scroll = position,
            page = position,
            percent = percent.coerceIn(0f, 1f),
            updatedAt = System.currentTimeMillis(),
        )
        _all.update { it + (bookId to updated) }
        persist()
    }

    /** Заменяет мигрированные позиции TXT, сохраняя время изменения прогресса. */
    @Synchronized
    fun migratePositions(bookId: String, scroll: BookPosition?, page: BookPosition?) {
        val old = _all.value[bookId] ?: return
        if ((scroll == null || scroll == old.scroll) && (page == null || page == old.page)) return
        _all.update {
            it + (bookId to old.copy(
                scroll = scroll ?: old.scroll,
                page = page ?: old.page,
            ))
        }
        persist()
    }

    /** Файл книги в `books/`; запись прогресса не зависит от вёрстки. */
    fun applyRemote(bookId: String, position: BookPosition, percent: Float, updatedAt: Long) {
        applyRemote(bookId, position, position, percent, updatedAt)
    }

    /**
     * Записывает прогресс, пришедший с другого устройства (KOSync/Drive),
     * сохраняя раздельные позиции прокрутки и страниц, если они заданы.
     */
    @Synchronized
    fun applyRemote(
        bookId: String,
        scrollPosition: BookPosition?,
        pagePosition: BookPosition?,
        percent: Float,
        updatedAt: Long,
    ) {
        val old = _all.value[bookId] ?: LocalProgress()
        // Пока сеть скачивала снапшот, пользователь мог уйти дальше. Такая локальная
        // позиция новее удалённой и не должна быть перезаписана её устаревшими полями.
        if (updatedAt <= old.updatedAt) return
        _all.update {
            it + (bookId to old.copy(
                scroll = scrollPosition ?: old.scroll,
                page = pagePosition ?: old.page,
                percent = percent.coerceIn(0f, 1f),
                updatedAt = updatedAt,
            ))
        }
        persist()
    }

    @Synchronized
    fun replaceAll(values: Map<String, LocalProgress>) {
        _all.value = values
        persist()
    }

    /** Помечает книгу прочитанной, не теряя последнюю позицию. */
    @Synchronized
    fun markFinished(bookId: String) {
        val old = _all.value[bookId] ?: LocalProgress()
        _all.update { it + (bookId to old.copy(percent = 1f, updatedAt = System.currentTimeMillis())) }
        persist()
    }

    /**
     * Помечает книгу непрочитанной. Нулевой процент со свежим временем синхронизируется,
     * а сохранённая позиция позволяет начать повторное чтение с прежнего места.
     */
    @Synchronized
    fun clear(bookId: String) {
        val old = _all.value[bookId] ?: LocalProgress()
        _all.update { it + (bookId to old.copy(percent = 0f, updatedAt = System.currentTimeMillis())) }
        persist()
    }

    private fun load(): Map<String, LocalProgress> {
        if (!file.exists()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, LocalProgress>>(file.readText()) }
            .getOrDefault(emptyMap())
    }

    @Synchronized
    private fun persist() {
        com.reader.app.data.runCatchingLogged("DesktopProgress", "Не удалось сохранить progress.json") {
            com.reader.app.data.AtomicFiles.writeText(file, json.encodeToString(_all.value))
            restrictToOwner(file)
        }
    }
}

/** Закладки и цитаты всех книг. */
@Serializable
data class NotesData(
    val bookmarks: Map<String, List<Bookmark>> = emptyMap(),
    val quotes: Map<String, List<Quote>> = emptyMap(),
    /** Надгробия удалённых заметок: не дают им вернуться с другого устройства. */
    val tombstones: List<SyncTombstone> = emptyList(),
)

class DesktopNotesStore(private val file: File = AppDirs.notesFile) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _data = MutableStateFlow(load())
    val data: StateFlow<NotesData> = _data.asStateFlow()

    /** Пересчитывает позиции заметок после миграции разбиения TXT на главы. */
    @Synchronized
    fun migrateLegacyPositions(bookId: String, transform: (BookPosition) -> BookPosition) {
        val current = _data.value
        val oldBookmarks = current.bookmarks[bookId].orEmpty()
        val newBookmarks = oldBookmarks.map { it.copy(position = transform(it.position)) }
        val oldQuotes = current.quotes[bookId].orEmpty()
        val newQuotes = oldQuotes.map { quote ->
            quote.copy(
                position = transform(quote.position),
                endPosition = quote.endPosition?.let(transform),
            )
        }
        if (newBookmarks == oldBookmarks && newQuotes == oldQuotes) return
        _data.value = current.copy(
            bookmarks = if (newBookmarks != oldBookmarks) current.bookmarks + (bookId to newBookmarks) else current.bookmarks,
            quotes = if (newQuotes != oldQuotes) current.quotes + (bookId to newQuotes) else current.quotes,
        )
        persist()
    }

    @Synchronized
    fun addBookmark(bookId: String, bookmark: Bookmark) {
        val stored = bookmark.copy(updatedAt = bookmark.updatedAt.takeIf { it > 0 } ?: System.currentTimeMillis())
        _data.update { current ->
            current.copy(bookmarks = current.bookmarks + (bookId to (current.bookmarks[bookId].orEmpty() + stored)))
        }
        persist()
    }

    @Synchronized
    fun updateBookmark(bookId: String, bookmark: Bookmark) {
        val updated = bookmark.copy(updatedAt = System.currentTimeMillis())
        _data.update { current ->
            current.copy(
                bookmarks = current.bookmarks + (
                    bookId to current.bookmarks[bookId].orEmpty().map {
                        if (it.id == bookmark.id) updated else it
                    }
                ),
            )
        }
        persist()
    }

    @Synchronized
    fun removeBookmark(bookId: String, id: String) {
        _data.update { current ->
            current.copy(
                bookmarks = current.bookmarks + (bookId to current.bookmarks[bookId].orEmpty().filterNot { it.id == id }),
                tombstones = SyncMerge.mergeTombstones(
                    current.tombstones,
                    listOf(SyncTombstone(SyncTombstoneType.BOOKMARK, id, System.currentTimeMillis())),
                ),
            )
        }
        persist()
    }

    @Synchronized
    fun addQuote(bookId: String, quote: Quote) {
        val stored = quote.copy(updatedAt = quote.updatedAt.takeIf { it > 0 } ?: System.currentTimeMillis())
        _data.update { current ->
            current.copy(quotes = current.quotes + (bookId to (current.quotes[bookId].orEmpty() + stored)))
        }
        persist()
    }

    @Synchronized
    fun updateQuote(bookId: String, quote: Quote) {
        val updated = quote.copy(updatedAt = System.currentTimeMillis())
        _data.update { current ->
            current.copy(
                quotes = current.quotes + (
                    bookId to current.quotes[bookId].orEmpty().map {
                        if (it.id == quote.id) updated else it
                    }
                ),
            )
        }
        persist()
    }

    @Synchronized
    fun removeQuote(bookId: String, id: String) {
        _data.update { current ->
            current.copy(
                quotes = current.quotes + (bookId to current.quotes[bookId].orEmpty().filterNot { it.id == id }),
                tombstones = SyncMerge.mergeTombstones(
                    current.tombstones,
                    listOf(SyncTombstone(SyncTombstoneType.QUOTE, id, System.currentTimeMillis())),
                ),
            )
        }
        persist()
    }

    @Synchronized
    fun setQuoteColors(bookId: String, id: String, colors: List<QuoteColor>) {
        _data.update { current ->
            val updated = current.quotes[bookId].orEmpty().map {
                if (it.id == id) it.copy(colors = colors, color = colors.firstOrNull() ?: it.color, updatedAt = System.currentTimeMillis()) else it
            }
            current.copy(quotes = current.quotes + (bookId to updated))
        }
        persist()
    }

    @Synchronized
    fun replaceAll(values: NotesData) {
        _data.value = values
        persist()
    }

    private fun load(): NotesData {
        if (!file.exists()) return NotesData()
        return runCatching { json.decodeFromString<NotesData>(file.readText()) }.getOrDefault(NotesData())
    }

    @Synchronized
    private fun persist() {
        val data = _data.value
        com.reader.app.data.runCatchingLogged("DesktopNotes", "Не удалось сохранить notes.json") {
            com.reader.app.data.AtomicFiles.writeText(file, json.encodeToString(data))
            restrictToOwner(file)
        }
    }
}

/**
 * Библиотека книг на десктопе: тот же формат индекса, что и на Android
 * (`library.json` со списком Book), файлы книг `<id>_<имя>` и обложки.
 */
class DesktopLibrary(
    private val booksDir: File = AppDirs.books,
    private val coversDir: File = AppDirs.covers,
    private val indexFile: File = AppDirs.indexFile,
    private val backupFile: File = AppDirs.indexBackup,
) {
    sealed interface ImportResult {
        data class Imported(val book: Book) : ImportResult
        data object Duplicate : ImportResult
        data class Failed(val message: String) : ImportResult
    }

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val _books = MutableStateFlow(readIndex())
    val books: StateFlow<List<Book>> = _books.asStateFlow()

    private val tombstonesFile = File(indexFile.parentFile, "tombstones.json")
    private var tombstonesCache: List<SyncTombstone> = readTombstones()

    fun booksFile(book: Book): File = File(booksDir, safeFileName(book.fileName, "book_${book.id.hashCode()}.bin"))

    fun coverFileByName(name: String): File = File(coversDir, safeFileName(name, "cover.img"))

    fun coverFile(book: Book): File? =
        book.coverFileName?.let(::coverFileByName)?.takeIf { it.exists() }

    suspend fun importFiles(files: List<File>): List<ImportResult> = withContext(Dispatchers.IO) {
        val results = files.map { file ->
            try {
                val format = BookFormat.detect(file)
                if (format == null) {
                    ImportResult.Failed("Формат не поддерживается")
                } else {
                    file.inputStream().use { importStream(file.name, it, format) }
                }
            } catch (e: Exception) {
                ImportResult.Failed(e.message ?: "Не удалось импортировать ${file.name}")
            }
        }
        // Обложки извлекаем один раз после записи индекса.
        results.filterIsInstance<ImportResult.Imported>().forEach { result ->
            runCatching {
                val cover = CoverExtractor.extract(booksFile(result.book), result.book.format)
                if (cover != null) saveCover(result.book, cover)
            }
        }
        results
    }

    suspend fun importBook(name: String, input: InputStream): ImportResult = withContext(Dispatchers.IO) {
        try {
            input.use { importStream(name, it) }
        } catch (e: Exception) {
            ImportResult.Failed(e.message ?: "Не удалось сохранить книгу")
        }
    }

    @Synchronized
    private fun importStream(
        rawName: String,
        input: InputStream,
        knownFormat: BookFormat? = null,
    ): ImportResult {
        val name = rawName.replace(Regex("[/\\\\\\u0000]"), "_").trim()
        if (name.isBlank()) return ImportResult.Failed("Пустое имя файла")
        val existing = _books.value
        val id = UUID.randomUUID().toString()
        booksDir.mkdirs()
        val target = File(booksDir, "${id}_$name")
        try {
            target.outputStream().use { output -> input.copyTo(output) }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        val size = target.length()
        if (existing.any { it.sourceFileName == name && it.sizeBytes == size }) {
            target.delete()
            return ImportResult.Duplicate
        }
        // Формат zip определяется после сохранения по содержимому архива.
        val format = knownFormat ?: BookFormat.detect(target)
        if (format == null) {
            target.delete()
            return ImportResult.Failed("Формат не поддерживается")
        }
        val now = System.currentTimeMillis()
        val book = Book(
            id = id,
            title = Book.defaultTitleOf(name),
            fileName = target.name,
            format = format,
            sizeBytes = size,
            addedAt = now,
            updatedAt = now,
        )
        commit(_books.value + book)
        return ImportResult.Imported(book)
    }

    @Synchronized
    fun delete(book: Book) {
        // Надгробие пишем до удаления файлов и индекса, чтобы книга не воскресла.
        tombstonesCache = SyncMerge.mergeTombstones(
            tombstonesCache,
            listOf(SyncTombstone(SyncTombstoneType.BOOK, book.id, System.currentTimeMillis())),
        )
        writeTombstones()
        booksFile(book).delete()
        coverFile(book)?.delete()
        commit(_books.value.filterNot { it.id == book.id })
    }

    @Synchronized
    fun tombstones(): List<SyncTombstone> = tombstonesCache

    @Synchronized
    fun replaceTombstones(values: List<SyncTombstone>) {
        tombstonesCache = SyncMerge.mergeTombstones(values)
        writeTombstones()
    }

    private fun readTombstones(): List<SyncTombstone> {
        if (!tombstonesFile.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<SyncTombstone>>(tombstonesFile.readText()) }
            .getOrDefault(emptyList())
    }

    private fun writeTombstones() {
        com.reader.app.data.runCatchingLogged("DesktopNotes", "Не удалось сохранить tombstones.json") {
            com.reader.app.data.AtomicFiles.writeText(tombstonesFile, json.encodeToString(tombstonesCache))
            restrictToOwner(tombstonesFile)
        }
    }

    @Synchronized
    fun update(book: Book) {
        // Любая правка записи книги должна быть новее чужой копии при слиянии библиотеки.
        val updated = book.copy(updatedAt = System.currentTimeMillis())
        commit(_books.value.map { if (it.id == updated.id) updated else it })
    }

    @Synchronized
    fun saveCover(book: Book, bytes: ByteArray): Book {
        coversDir.mkdirs()
        val name = "${book.id}.img"
        File(coversDir, name).writeBytes(bytes)
        val updated = book.copy(coverFileName = name, updatedAt = System.currentTimeMillis())
        update(updated)
        return updated
    }

    @Synchronized
    fun replaceAll(books: List<Book>) = commit(books)

    /**
     * Применяет итог слияния библиотеки: заменяет индекс и удаляет файлы книг
     * и обложек, которые были удалены или переименованы на другом устройстве.
     * [localSnapshot] — локальный индекс на начало синхронизации (не ответ сети!):
     * по нему отличаем импортированные/удалённые во время сети книги от обычных.
     */
    @Synchronized
    fun replaceBooksForSync(books: List<Book>, removedIds: Set<String>, localSnapshot: List<Book> = emptyList()) {
        val existing = _books.value
        val snapshotById = localSnapshot.associateBy { it.id }
        val existingById = existing.associateBy { it.id }
        val currentById = existingById.filter { (id, current) ->
            snapshotById[id]?.let { old -> current.updatedAt > old.updatedAt } == true
        }
        // Книги, импортированные во время синхронизации, сохраняем.
        val addedDuringSync = existingById.filterKeys { it !in snapshotById }
        // Книги, удалённые локально во время синхронизации, не воскрешаем.
        val locallyDeleted = snapshotById.keys - existingById.keys
        val synced = books.filterNot { it.id in locallyDeleted }
        val mergedBooks = (synced.map { book ->
            currentById[book.id]?.takeIf {
                it.fileName == book.fileName && it.coverFileName == book.coverFileName
            }?.copy(contentHash = book.contentHash) ?: book
        } + addedDuringSync.values).distinctBy { it.id }
        val finalIds = mergedBooks.map { it.id }.toSet()
        (removedIds + existingById.keys.filter { it !in finalIds }).forEach { id ->
            val old = existingById[id] ?: return@forEach
            booksFile(old).delete()
            coverFile(old)?.delete()
        }
        mergedBooks.filter { book ->
            currentById[book.id]?.let {
                it.fileName == book.fileName && it.coverFileName == book.coverFileName
            } != true
        }.forEach { book ->
            val old = existingById[book.id] ?: return@forEach
            if (old.fileName != book.fileName) booksFile(old).delete()
            if (old.coverFileName != null && old.coverFileName != book.coverFileName) {
                old.coverFileName?.let(::coverFileByName)?.delete()
            }
        }
        commit(mergedBooks)
    }

    /** Записывает файл книги, пришедший с другого устройства. */
    @Synchronized
    fun writeBookFile(book: Book, source: File) {
        booksDir.mkdirs()
        val target = booksFile(book)
        com.reader.app.data.AtomicFiles.write(target) { output ->
            source.inputStream().use { input -> input.copyTo(output) }
        }
    }

    /** Записывает файл обложки с другим устройств. */
    @Synchronized
    fun writeCoverFile(name: String, bytes: ByteArray) {
        coversDir.mkdirs()
        val target = coverFileByName(name)
        com.reader.app.data.AtomicFiles.writeBytes(target, bytes)
        restrictToOwner(target)
    }

    /**
     * Обновляет поля, полученные парсером, только если их не изменила
     * синхронизация, и не поднимает updatedAt (аналогично Android).
     */
    @Synchronized
    fun updateParsedMetadata(
        bookId: String,
        expectedTitle: String,
        expectedAuthor: String?,
        expectedPageCount: Int,
        title: String,
        author: String?,
        pageCount: Int,
    ) {
        val books = _books.value
        val current = books.firstOrNull { it.id == bookId } ?: return
        val merged = current.copy(
            title = if (current.title == expectedTitle) title else current.title,
            author = if (current.author == expectedAuthor) author else current.author,
            pageCount = if (current.pageCount == expectedPageCount) pageCount else current.pageCount,
        )
        if (merged != current) {
            commit(books.map { if (it.id == bookId) merged else it })
        }
    }

    private fun readIndex(): List<Book> {
        readIndexFile(indexFile)?.let { return it }
        readIndexFile(backupFile)?.let { return it }
        val recovered = rebuildIndex()
        if (recovered.isNotEmpty()) {
            com.reader.app.data.runCatchingLogged("DesktopLibrary", "Не удалось сохранить восстановленный индекс") {
                writeIndex(recovered)
            }
        }
        return recovered
    }

    private fun readIndexFile(file: File): List<Book>? {
        if (!file.exists()) return null
        return runCatching { json.decodeFromString<List<Book>>(file.readText()) }.getOrNull()
    }

    private fun rebuildIndex(): List<Book> = booksDir.listFiles()?.filter { it.isFile }.orEmpty().mapNotNull { file ->
        val format = BookFormat.detect(file) ?: return@mapNotNull null
        val id = Book.uuidPrefixOf(file.name) ?: UUID.nameUUIDFromBytes(file.name.toByteArray()).toString()
        Book(
            id = id,
            title = Book.defaultTitleOf(Book.sourceFileNameOf(file.name)),
            fileName = file.name,
            format = format,
            sizeBytes = file.length(),
            addedAt = file.lastModified(),
        )
    }

    private fun writeIndex(books: List<Book>) {
        booksDir.mkdirs()
        val text = json.encodeToString(books)
        if (indexFile.exists() && readIndexFile(indexFile) != null) {
            com.reader.app.data.runCatchingLogged("DesktopLibrary", "Не удалось обновить library.json.bak") {
                com.reader.app.data.AtomicFiles.writeBytes(backupFile, indexFile.readBytes())
            }
        }
        com.reader.app.data.AtomicFiles.writeText(indexFile, text)
        restrictToOwner(indexFile)
    }

    /** Запись индекса с обновлением подписчиков (во время init _books ещё не создан). */
    @Synchronized
    private fun commit(books: List<Book>) {
        writeIndex(books)
        _books.value = books
    }
}

/**
 * Файлы книг из аргументов командной строки (ассоциация файлов, «Открыть с помощью»).
 * Понимает локальные пути и file:// URI; несуществующие пути и каталоги пропускает.
 */
fun externalBookFiles(args: List<String>): List<File> = args
    .asSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("-") }
    .mapNotNull { value ->
        if (value.startsWith("file:", ignoreCase = true)) {
            runCatching { File(URI(value)) }.getOrNull()
        } else {
            File(value)
        }
    }
    .filter { it.isFile }
    .distinctBy { it.absolutePath }
    .toList()

/** Простое имя файла: без разделителей пути и переходов вверх. */
fun safeFileName(name: String?, fallback: String): String {
    val trimmed = name?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed == "." || trimmed == ".." ||
        trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')
    ) {
        return fallback
    }
    return trimmed
}
