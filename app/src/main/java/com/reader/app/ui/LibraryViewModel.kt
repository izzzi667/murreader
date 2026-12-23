package com.reader.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reader.app.R
import com.reader.app.data.AnnotationsStore
import com.reader.app.data.BackupManager
import com.reader.app.data.Book
import com.reader.app.data.Bookmark
import com.reader.app.data.BookTextCache
import com.reader.app.data.BookmarkExport
import com.reader.app.data.DriveSyncRepository
import com.reader.app.data.DriveSyncSettings
import com.reader.app.data.DriveSyncStatus
import com.reader.app.data.KosyncRepository
import com.reader.app.data.KosyncSettings
import com.reader.app.data.LibraryRepository
import com.reader.app.data.LibrarySort
import com.reader.app.data.LibraryViewMode
import com.reader.app.data.NotesExportFormat
import com.reader.app.data.Quote
import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteCardsStore
import com.reader.app.data.QuoteExport
import com.reader.app.data.QuoteColor
import com.reader.app.data.ProgressData
import com.reader.app.data.ProgressFeature
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingStatsRepository
import com.reader.app.data.SettingsStore
import com.reader.app.data.textCacheFingerprint
import com.reader.app.parser.CoverExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Состояние ручной синхронизации в библиотеке. */
data class LibrarySyncState(
    val kosyncSyncing: Boolean = false,
    val kosyncMessage: String? = null,
)

data class LibraryUiState(
    val books: List<Book> = emptyList(),
    /** Доля прочитанного по книгам для полосок на полке. */
    val progress: Map<String, Float> = emptyMap(),
    /** Оценка числа страниц книг для отображения «прочитано / всего». */
    val bookPages: Map<String, Int> = emptyMap(),
    /** Цитаты всех книг: живут и после удаления книги из библиотеки. */
    val quotes: Map<String, List<Quote>> = emptyMap(),
    /** Закладки всех книг. */
    val bookmarks: Map<String, List<Bookmark>> = emptyMap(),
    /** Избранные фотоцитаты. */
    val quoteCards: List<QuoteCard> = emptyList(),
    val loading: Boolean = true,
    val message: String? = null,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application), SettingsActions {

    private val repository = LibraryRepository.get(application)
    private val kosync = KosyncRepository.get(application)
    private val driveSync = DriveSyncRepository.get(application)
    override val settingsStore = SettingsStore(application)
    override val settingsScope: CoroutineScope get() = viewModelScope
    private val annotationsStore = AnnotationsStore(application)
    private val quoteCardsStore = QuoteCardsStore(application)
    private val backupManager = BackupManager(application)
    private val statsRepository = ReadingStatsRepository.get(application)
    private val textCache = BookTextCache(File(application.filesDir, "cache/text"))
    private val pageCache = PageCache(File(application.filesDir, "cache/pages"))
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    /** Настройки нужны для названий цветов цитат. */
    val settings: StateFlow<ReaderSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())

    val kosyncSettings: StateFlow<KosyncSettings> = kosync.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, KosyncSettings())

    val driveSettings: StateFlow<DriveSyncSettings> = driveSync.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, DriveSyncSettings())

    val driveStatus: StateFlow<DriveSyncStatus> = driveSync.status

    private val _syncState = MutableStateFlow(LibrarySyncState())
    val syncState: StateFlow<LibrarySyncState> = _syncState.asStateFlow()

    /** Ручная синхронизация KOSync по всем книгам библиотеки. */
    fun syncKosync() {
        if (_syncState.value.kosyncSyncing) return
        viewModelScope.launch {
            _syncState.update { it.copy(kosyncSyncing = true, kosyncMessage = null) }
            try {
                val result = kosync.syncAllBooks()
                val message = when {
                    result.pushed == 0 && result.pulled == 0 && result.failed == 0 ->
                        getApplication<Application>().getString(R.string.kosync_sync_already_equal)

                    result.failed > 0 -> getApplication<Application>().getString(
                        R.string.sync_library_result_with_errors,
                        result.pushed,
                        result.pulled,
                        result.failed,
                    )

                    else -> getApplication<Application>().getString(
                        R.string.sync_library_result,
                        result.pushed,
                        result.pulled,
                    )
                }
                _syncState.update { it.copy(kosyncSyncing = false, kosyncMessage = message) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _syncState.update {
                    it.copy(
                        kosyncSyncing = false,
                        kosyncMessage = getApplication<Application>().getString(
                            R.string.kosync_sync_error,
                            e.message ?: getApplication<Application>().getString(R.string.kosync_sync_error_unknown),
                        ),
                    )
                }
            }
        }
    }

    /** Ручная полная синхронизация Google Drive из библиотеки. */
    fun syncDrive() {
        viewModelScope.launch { driveSync.syncNow() }
    }

    fun setKosyncEnabled(enabled: Boolean) {
        viewModelScope.launch { kosync.setEnabled(enabled) }
    }

    fun clearSyncMessage() {
        _syncState.update { it.copy(kosyncMessage = null) }
    }

    /** Локальная статистика чтения, озвучки и достижений. */
    val progressData: StateFlow<ProgressData> = statsRepository.data

    /** Новые достижения, ожидающие показа уведомлением. */
    val progressUnlocks: StateFlow<List<String>> = statsRepository.recentUnlocks

    /** Книги, для которых обложку уже пытались извлечь (чтобы не повторять на каждый refresh). */
    private val coverChecked = mutableSetOf<String>()

    init {
        refresh()
        // Книга могла появиться из другого экрана (OPDS, импорт) или исчезнуть.
        viewModelScope.launch {
            repository.changes.collect { refresh() }
        }
        viewModelScope.launch {
            settingsStore.bookPercents().collect { percents ->
                _state.update { it.copy(progress = percents) }
            }
        }
        viewModelScope.launch {
            annotationsStore.allQuotes().collect { quotes ->
                _state.update { it.copy(quotes = quotes) }
            }
        }
        viewModelScope.launch {
            annotationsStore.allBookmarks().collect { bookmarks ->
                _state.update { it.copy(bookmarks = bookmarks) }
            }
        }
        viewModelScope.launch {
            quoteCardsStore.cards().collect { cards ->
                _state.update { it.copy(quoteCards = cards) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val books = repository.listBooks().sortedByDescending { it.addedAt }
            _state.update { it.copy(books = books, loading = false) }
            ensureCovers(books)
            ensurePageCounts(books)
        }
    }

    /** Считает или достаёт из кэша текста оценку числа страниц для книг. */
    private suspend fun ensurePageCounts(books: List<Book>) {
        val known = _state.value.bookPages
        val missing = books.filter { book ->
            if (book.pageCount > 0) known[book.id] != book.pageCount else known[book.id] == null
        }
        if (missing.isEmpty()) return
        val computed = withContext(Dispatchers.IO) {
            missing.associate { book ->
                val pages = if (book.pageCount > 0) {
                    book.pageCount
                } else {
                    val file = repository.booksFile(book)
                    val fingerprint = textCacheFingerprint(
                        book.id,
                        file.length(),
                        file.lastModified(),
                    )
                    textCache.read(book.id, fingerprint)?.estimatedPageCount()
                        ?: book.approximatePageCount()
                }
                book.id to pages
            }
        }
        _state.update { it.copy(bookPages = it.bookPages + computed) }
    }

    /** Достаёт обложки для книг, у которых их ещё нет (например, добавленных раньше). */
    private suspend fun ensureCovers(books: List<Book>) {
        val missing = books.filter { it.coverFileName == null && coverChecked.add(it.id) }
        if (missing.isEmpty()) return
        val updated = withContext(Dispatchers.IO) {
            missing.mapNotNull { book ->
                // Битая или неподдерживаемая книга не должна ронять загрузку библиотеки.
                val bytes = runCatching {
                    CoverExtractor.extract(repository.booksFile(book), book.format)
                }.getOrNull() ?: return@mapNotNull null
                runCatching { repository.saveCover(book, bytes) }.getOrNull()
            }
        }
        if (updated.isNotEmpty()) {
            val byId = updated.associateBy { it.id }
            _state.update { state -> state.copy(books = state.books.map { byId[it.id] ?: it }) }
        }
    }

    fun coverFile(book: Book): File? = repository.coverFile(book)

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val results = repository.importUris(uris)
            val added = results.filterIsInstance<LibraryRepository.ImportUriResult.Imported>().map { it.book }
            val existing = results.count { it is LibraryRepository.ImportUriResult.Existing }
            val failed = results.filterIsInstance<LibraryRepository.ImportUriResult.Failed>()
            withContext(Dispatchers.IO) {
                added.forEach { book ->
                    runCatching {
                        CoverExtractor.extract(repository.booksFile(book), book.format)
                            ?.let { repository.saveCover(book, it) }
                    }
                }
            }
            val message = buildString {
                append(if (added.isEmpty()) "Книги не добавлены" else "Добавлено книг: ${added.size}")
                if (existing > 0) append(", уже в библиотеке: $existing")
                if (failed.isNotEmpty()) append(", ошибок: ${failed.size}")
                if (added.isEmpty()) {
                    val reason = failed.firstOrNull()?.reason
                    if (!reason.isNullOrBlank()) append(": $reason")
                    else append(" (поддерживаются TXT, EPUB, FB2, HTML, MOBI, AZW3 и ZIP с книгой)")
                }
            }
            _state.update { it.copy(message = message) }
            refresh()
        }
    }

    fun delete(book: Book) {
        viewModelScope.launch {
            repository.deleteBook(book)
            withContext(Dispatchers.IO) {
                textCache.delete(book.id)
                pageCache.delete(book.id)
            }
            // Цитаты и прогресс книги не трогаем: цитаты должны пережить удаление.
            refresh()
        }
    }

    fun deleteQuote(bookId: String, quoteId: String) {
        viewModelScope.launch { annotationsStore.removeQuote(bookId, quoteId) }
    }

    fun deleteQuoteCard(card: QuoteCard) {
        viewModelScope.launch { quoteCardsStore.remove(card.id) }
    }

    fun quoteCardFile(card: QuoteCard): File = quoteCardsStore.imageFile(card)

    /** Выгружает все цитаты в выбранный пользователем файл (TXT или CSV). */
    fun exportQuotes(
        uri: Uri,
        format: NotesExportFormat,
        colorNames: Map<QuoteColor, String>,
        deletedBookLabel: String,
    ) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val message = writeExport(
                render = {
                    QuoteExport.render(
                        format = format,
                        quotes = _state.value.quotes,
                        books = _state.value.books,
                        colorNames = colorNames,
                        deletedBookLabel = deletedBookLabel,
                    )
                },
                uri = uri,
                successRes = R.string.quote_export_saved,
                failedRes = R.string.quote_export_failed,
            )
            _state.update { it.copy(message = message) }
        }
    }

    /** Выгружает все закладки в выбранный пользователем файл (TXT или CSV). */
    fun exportBookmarks(
        uri: Uri,
        format: NotesExportFormat,
        deletedBookLabel: String,
    ) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val message = writeExport(
                render = {
                    BookmarkExport.render(
                        format = format,
                        bookmarks = _state.value.bookmarks,
                        books = _state.value.books,
                        deletedBookLabel = deletedBookLabel,
                    )
                },
                uri = uri,
                successRes = R.string.bookmark_export_saved,
                failedRes = R.string.bookmark_export_failed,
            )
            _state.update { it.copy(message = message) }
        }
    }

    private suspend fun writeExport(
        render: () -> String,
        uri: Uri,
        successRes: Int,
        failedRes: Int,
    ): String {
        val app = getApplication<Application>()
        return runCatching {
            val text = render()
            withContext(Dispatchers.IO) {
                app.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(text.toByteArray(Charsets.UTF_8))
                } ?: error("Не удалось открыть файл")
            }
            app.getString(successRes)
        }.getOrElse { app.getString(failedRes) }
    }

    fun updateQuote(
        bookId: String,
        quoteId: String,
        text: String,
        colors: List<QuoteColor>,
        comment: String = "",
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val existing = _state.value.quotes[bookId]?.firstOrNull { it.id == quoteId } ?: return
        val picked = colors.ifEmpty { listOf(QuoteColor.Default) }
        viewModelScope.launch {
            annotationsStore.updateQuote(
                bookId,
                existing.copy(
                    text = trimmed,
                    colors = picked,
                    color = picked.first(),
                    comment = comment.trim(),
                ),
            )
        }
    }

    fun updateBookmark(bookId: String, bookmarkId: String, preview: String, comment: String) {
        val existing = _state.value.bookmarks[bookId]?.firstOrNull { it.id == bookmarkId } ?: return
        viewModelScope.launch {
            annotationsStore.updateBookmark(
                bookId,
                existing.copy(preview = preview.trim(), comment = comment.trim()),
            )
        }
    }

    fun deleteBookmark(bookId: String, bookmarkId: String) {
        viewModelScope.launch { annotationsStore.removeBookmark(bookId, bookmarkId) }
    }

    /** Отмечает книгу сердечком «Понравилась» и сохраняет признак в индексе библиотеки. */
    fun setBookLiked(book: Book, liked: Boolean) {
        if (book.liked == liked) return
        val updated = book.copy(liked = liked)
        _state.update { state ->
            state.copy(books = state.books.map { if (it.id == book.id) updated else it })
        }
        if (liked) statsRepository.recordFeature(ProgressFeature.Like)
        viewModelScope.launch { repository.updateBook(updated) }
    }

    fun toggleBookLiked(book: Book) = setBookLiked(book, !book.liked)

    fun setLibraryViewMode(mode: LibraryViewMode) {
        if (mode == LibraryViewMode.Shelf) statsRepository.recordFeature(ProgressFeature.Shelf)
        viewModelScope.launch { settingsStore.updateLibraryViewMode(mode) }
    }

    fun setLibrarySort(sort: LibrarySort) {
        viewModelScope.launch { settingsStore.updateLibrarySort(sort) }
    }

    fun bookFile(book: Book): File = repository.booksFile(book)

    fun setBookRead(book: Book, read: Boolean) {
        if (read) statsRepository.recordBookFinished(book)
        viewModelScope.launch {
            if (read) settingsStore.markBookRead(book.id) else settingsStore.markBookUnread(book.id)
        }
    }

    fun consumeProgressUnlock(id: String) {
        statsRepository.consumeUnlock(id)
    }

    override fun resetProgressStats() {
        statsRepository.resetAll()
    }

    override suspend fun exportBackup(uri: Uri): String = runCatching {
        backupManager.exportTo(uri)
        "Копия сохранена"
    }.getOrElse { "Не удалось сохранить копию" }

    override suspend fun importBackup(uri: Uri): String = runCatching {
        "Восстановлено записей: ${backupManager.importFrom(uri)}"
    }.getOrElse { "Не удалось прочитать копию" }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
