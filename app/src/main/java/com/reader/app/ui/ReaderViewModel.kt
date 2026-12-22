package com.reader.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.reader.app.R
import com.reader.app.data.AnnotationsStore
import com.reader.app.data.BackupManager
import com.reader.app.data.Book
import com.reader.app.data.BookPosition
import com.reader.app.data.BookTextCache
import com.reader.app.data.Bookmark
import com.reader.app.data.DriveSyncRepository
import com.reader.app.data.DriveSyncSettings
import com.reader.app.data.DriveSyncStatus
import com.reader.app.data.KosyncConflict
import com.reader.app.data.KosyncDocument
import com.reader.app.data.KosyncHttpException
import com.reader.app.data.KosyncProgress
import com.reader.app.data.KosyncRepository
import com.reader.app.data.KosyncSettings
import com.reader.app.data.KOSYNC_PERCENT_TOLERANCE
import com.reader.app.data.LibraryRepository
import com.reader.app.data.ProgressFeature
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingMode
import com.reader.app.data.ReadingStatsRepository
import com.reader.app.data.SettingsStore
import com.reader.app.data.kosyncProgressDiffers
import com.reader.app.data.kosyncRemoteIsNewer
import com.reader.app.data.kosyncServerMessage
import com.reader.app.data.positionAtPercent
import com.reader.app.data.textCacheFingerprint
import com.reader.app.parser.BookParser
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.withNoteDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID

/** Конфликт прогресса: на сервере и в приложении разные позиции. */
data class SyncConflict(
    val remote: KosyncProgress,
    val remotePosition: BookPosition,
    val localPercent: Float,
)

data class ReaderUiState(
    val book: Book? = null,
    val bookFile: File? = null,
    val parsed: ParsedBook? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val initialParagraph: Int = 0,
    val initialPage: Int = 0,
    val initialPosition: BookPosition? = null,
    val initialPagePosition: BookPosition? = null,
    /** Позиция с сервера, к которой нужно перейти после решения пользователя. */
    val jumpTarget: BookPosition? = null,
    /** Разные версии прогресса, ждущие выбора пользователя. */
    val syncConflict: SyncConflict? = null,
    /** Итог ручной синхронизации для диалога. */
    val syncMessage: String? = null,
    val syncing: Boolean = false,
)

/** Состояние поиска по книге: запрос, результаты и признак выполнения. */
data class SearchUiState(
    val query: String = "",
    val results: List<SearchMatch> = emptyList(),
    val searching: Boolean = false,
)

class ReaderViewModel(
    application: Application,
    private val bookId: String,
    /** Позиция, с которой открыть книгу (переход к цитате из библиотеки). */
    private val startPosition: BookPosition? = null,
) : AndroidViewModel(application), SettingsActions {

    private val repository = LibraryRepository.get(application)
    override val settingsStore = SettingsStore(application)
    override val settingsScope: CoroutineScope get() = viewModelScope
    private val annotationsStore = AnnotationsStore(application)
    private val backupManager = BackupManager(application)
    private val kosync = KosyncRepository.get(application)
    private val driveSync = DriveSyncRepository.get(application)
    private val statsRepository = ReadingStatsRepository.get(application)

    /** Кэш разбивки на страницы: одно и то же открытие книги больше не пересчитывается. */
    internal val pageCache = PageCache(File(application.filesDir, "cache/pages"))

    /** Кэш разобранного текста: не парсим книгу заново при каждом открытии. */
    internal val textCache = BookTextCache(File(application.filesDir, "cache/text"))

    val settings: StateFlow<ReaderSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())

    /** Настройки KOSync: нужны диалогу синхронизации в читалке. */
    val kosyncSettings: StateFlow<KosyncSettings> = kosync.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, KosyncSettings())

    /** Настройки Google Drive: по ним решается, отправлять/получать ли прогресс. */
    val driveSettings: StateFlow<DriveSyncSettings> = driveSync.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, DriveSyncSettings())

    /** Состояние полной синхронизации Google Drive для диалога в читалке. */
    val driveStatus: StateFlow<DriveSyncStatus> = driveSync.status

    val bookmarks: StateFlow<List<Bookmark>> = annotationsStore.bookmarks(bookId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val quotes: StateFlow<List<Quote>> = annotationsStore.quotes(bookId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    private var searchJob: Job? = null

    /** Книга как разобрана, без оформления маркеров: пересобирается при смене настройки. */
    private var rawParsed: ParsedBook? = null

    init {
        load()
        viewModelScope.launch {
            settings
                .map { it.noteDisplay }
                .distinctUntilChanged()
                .collect { display ->
                    val raw = rawParsed ?: return@collect
                    val shown = withContext(Dispatchers.Default) { raw.withNoteDisplay(display) }
                    _state.update { it.copy(parsed = shown) }
                }
        }
    }

    private fun load() {
        viewModelScope.launch {
            val book = repository.listBooks().firstOrNull { it.id == bookId }
            if (book == null) {
                _state.update {
                    it.copy(loading = false, error = text(R.string.reader_error_not_found))
                }
                return@launch
            }
            settingsStore.saveLastBookId(bookId)
            val paragraph = settingsStore.progress(bookId).firstOrNull()?.paragraphIndex ?: 0
            val page = settingsStore.pageProgress(bookId).firstOrNull() ?: 0
            val position = startPosition ?: settingsStore.position(bookId).firstOrNull()
            val pagePosition = startPosition ?: settingsStore.pagePosition(bookId).firstOrNull()
            val file = repository.booksFile(book)
            // Синхронизация идёт параллельно с разбором книги: сеть не должна задерживать открытие.
            val syncSettings = kosync.settings.first()
            val driveSyncSettings = driveSync.settings.first()
            val remoteJob = if (startPosition == null && syncSettings.enabled && syncSettings.configured) {
                async {
                    try {
                        kosync.pull(book)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            } else {
                null
            }
            val driveJob = if (startPosition == null && driveSyncSettings.enabled &&
                driveSyncSettings.syncProgress && driveSyncSettings.connected
            ) {
                async {
                    try {
                        driveSync.pullProgress(book, settings.value.mode)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            } else {
                null
            }
            val fingerprint = textCacheFingerprint(bookId, file.length(), file.lastModified())
            val cached = withContext(Dispatchers.IO) { textCache.read(bookId, fingerprint) }
            var parseError: Throwable? = null
            val parsed = cached ?: runCatching {
                withContext(Dispatchers.IO) { BookParser.parse(file, book.format, book.defaultTitle) }
            }.onFailure { parseError = it }.getOrNull()?.also { fresh ->
                withContext(Dispatchers.IO) { textCache.write(bookId, fingerprint, fresh) }
            }

            if (parsed == null) {
                remoteJob?.cancel()
                driveJob?.cancel()
                _state.update {
                    it.copy(book = book, loading = false, error = text(R.string.reader_error_open))
                }
                return@launch
            }

            val kosyncRemote = remoteJob?.let { job ->
                val result = withTimeoutOrNull(KOSYNC_PULL_TIMEOUT_MS) { job.await() }
                if (result == null) job.cancel()
                result
            }
            val driveRemote = driveJob?.let { job ->
                val result = withTimeoutOrNull(KOSYNC_PULL_TIMEOUT_MS) { job.await() }
                if (result == null) job.cancel()
                result
            }
            // Если оба источника ответили, берём более свежую позицию.
            val remote = listOfNotNull(kosyncRemote, driveRemote).maxByOrNull { it.timestamp ?: 0L }
            val remoteActive = (kosyncRemote != null && syncSettings.enabled && syncSettings.configured) ||
                (driveRemote != null && driveSyncSettings.enabled && driveSyncSettings.syncProgress)
            val localPercent = settingsStore.bookPercents().first()[bookId] ?: 0f
            val localTime = settingsStore.progressTime(bookId).firstOrNull() ?: 0L
            val localPosition = if (settings.value.mode == ReadingMode.Pages) {
                pagePosition ?: position
            } else {
                position ?: pagePosition
            }
            val remotePosition = remote?.let { progress ->
                KosyncDocument.decodeProgress(progress.progress) ?: parsed.positionAtPercent(progress.percentage)
            }
            // При конфликте политика решает: спросить пользователя или взять самую свежую версию.
            var appliedRemote: BookPosition? = null
            var conflict: SyncConflict? = null
            if (remote != null && remotePosition != null && remoteActive &&
                kosyncProgressDiffers(remotePosition, remote.percentage, localPosition, localPercent)
            ) {
                // У книги без локального прогресса спрашивать нечего: берём серверную позицию.
                val hasLocalProgress = localPercent > KOSYNC_PERCENT_TOLERANCE
                if (syncSettings.conflict == KosyncConflict.Ask && hasLocalProgress) {
                    conflict = SyncConflict(remote, remotePosition, localPercent)
                } else if (kosyncRemoteIsNewer(remote, localTime, localPercent)) {
                    appliedRemote = remotePosition
                }
            }

            rawParsed = parsed
            val shown = withContext(Dispatchers.Default) {
                parsed.withNoteDisplay(settings.value.noteDisplay)
            }
            // Ручная синхронизация сразу знает, где мы и насколько прочитано.
            lastPosition = appliedRemote ?: localPosition
            lastPercent = if (appliedRemote != null) remote?.percentage ?: localPercent else localPercent
            _state.update {
                it.copy(
                    book = book,
                    bookFile = file,
                    parsed = shown,
                    loading = false,
                    initialParagraph = paragraph,
                    initialPage = page,
                    initialPosition = appliedRemote ?: position,
                    initialPagePosition = appliedRemote ?: pagePosition,
                    syncConflict = conflict,
                )
            }
            val updatedBook = book.copy(
                title = parsed.title.takeIf { it.isNotBlank() } ?: book.title,
                author = parsed.author ?: book.author,
                pageCount = parsed.estimatedPageCount(),
            )
            if (updatedBook != book) {
                repository.updateBook(updatedBook)
            }
        }
    }

    // ---------- Поиск ----------

    fun setSearchQuery(query: String) {
        _search.update { it.copy(query = query) }
        searchJob?.cancel()

        if (query.isBlank()) {
            _search.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        val parsed = _state.value.parsed ?: return

        searchJob = viewModelScope.launch(Dispatchers.Default) {
            delay(250) // не ищем на каждую букву
            _search.update { it.copy(searching = true) }
            val results = searchBook(parsed, query)
            // Пока искали, запрос мог смениться — устаревший результат не публикуем.
            if (_search.value.query == query) {
                _search.update { it.copy(results = results, searching = false) }
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _search.value = SearchUiState()
    }

    // ---------- Закладки и цитаты ----------

    /**
     * Готовит закладку, если в книге на этой позиции ещё нет такой же.
     * Повторное добавление не удаляет существующую закладку.
     */
    fun addBookmark(position: BookPosition, preview: String, comment: String = "") {
        viewModelScope.launch {
            if (bookmarks.value.any { it.position == position }) return@launch
            annotationsStore.addBookmark(
                bookId,
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    position = position,
                    preview = preview,
                    createdAt = System.currentTimeMillis(),
                    bookTitle = _state.value.book?.title.orEmpty(),
                    comment = comment.trim(),
                ),
            )
            statsRepository.recordFeature(ProgressFeature.Bookmark)
        }
    }

    fun updateBookmark(id: String, preview: String, comment: String) {
        val existing = bookmarks.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            annotationsStore.updateBookmark(
                bookId,
                existing.copy(preview = preview.trim(), comment = comment.trim()),
            )
        }
    }

    fun deleteBookmark(id: String) {
        viewModelScope.launch { annotationsStore.removeBookmark(bookId, id) }
    }

    /**
     * Сохраняет цитату. [start] и [end] — границы выделения в абзаце: по ним
     * цитата подсвечивается в тексте; -1 значит «границы неизвестны».
     */
    fun addQuote(
        position: BookPosition,
        text: String,
        colors: List<QuoteColor>,
        start: Int = -1,
        end: Int = -1,
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        // Текст храним без краевых пробелов: смещение начала сдвигаем на их длину.
        val lead = text.indexOf(trimmed).coerceAtLeast(0)
        val quoteStart = if (start >= 0) start + lead else -1
        val quoteEnd = if (quoteStart >= 0) quoteStart + trimmed.length else -1
        viewModelScope.launch {
            annotationsStore.addQuote(
                bookId,
                Quote(
                    id = UUID.randomUUID().toString(),
                    position = position,
                    text = trimmed,
                    createdAt = System.currentTimeMillis(),
                    colors = colors,
                    start = quoteStart,
                    end = quoteEnd,
                    bookTitle = _state.value.book?.title.orEmpty(),
                ),
            )
            statsRepository.recordFeature(ProgressFeature.Quote)
        }
    }

    /** Сохраняет цитату из выделенного диапазона, в том числе на несколько абзацев/страниц. */
    fun addQuote(start: BookPosition, end: BookPosition, colors: List<QuoteColor>) {
        val parsed = _state.value.parsed ?: return
        val (range, text) = parsed.trimmedQuote(normalizeSelection(start, end)) ?: return
        val sameParagraph = compareParagraphs(range.start, range.end) == 0
        viewModelScope.launch {
            annotationsStore.addQuote(
                bookId,
                Quote(
                    id = UUID.randomUUID().toString(),
                    position = BookPosition(range.start.chapterIndex, range.start.paragraphIndex, 0),
                    text = text,
                    createdAt = System.currentTimeMillis(),
                    colors = colors,
                    color = colors.firstOrNull() ?: QuoteColor.Default,
                    start = range.start.offset,
                    end = if (sameParagraph) range.end.offset else -1,
                    endPosition = range.end,
                    bookTitle = _state.value.book?.title.orEmpty(),
                ),
            )
            statsRepository.recordFeature(ProgressFeature.Quote)
        }
    }

    fun deleteQuote(id: String) {
        viewModelScope.launch { annotationsStore.removeQuote(bookId, id) }
    }

    fun setQuoteColors(id: String, colors: List<QuoteColor>) {
        viewModelScope.launch { annotationsStore.setQuoteColors(bookId, id, colors) }
    }

    /** Меняет текст, цвета и комментарий цитаты, сохраняя её позицию в книге. */
    fun updateQuote(id: String, text: String, colors: List<QuoteColor>, comment: String = "") {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val existing = quotes.value.firstOrNull { it.id == id } ?: return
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

    // ---------- Прогресс ----------

    /**
     * Последняя позиция в текущем сеансе чтения. Нужна при смене режима: в новом
     * режиме читатель открывается там, где остановился в старом, а не там, где
     * книга была открыта (позиции прокрутки и страниц хранятся раздельно).
     */
    private var lastPosition: BookPosition? = null

    /** Последний сохранённый процент: нужен для ручной синхронизации. */
    private var lastPercent = 0f

    /** Стартовая позиция для режима: свежая из сеанса или сохранённая при открытии. */
    fun startPosition(mode: ReadingMode): BookPosition? = lastPosition
        ?: if (mode == ReadingMode.Pages) {
            state.value.initialPagePosition ?: state.value.initialPosition
        } else {
            state.value.initialPosition ?: state.value.initialPagePosition
        }

    fun savePosition(position: BookPosition, percent: Float) {
        lastPosition = position
        lastPercent = percent
        statsRepository.touchReading()
        statsRepository.recordProgress(_state.value.book, percent)
        viewModelScope.launch { settingsStore.savePosition(bookId, position, percent) }
        enqueueAutomaticPush(position, percent, ReadingMode.Scroll)
    }

    fun savePagePosition(position: BookPosition, percent: Float) {
        lastPosition = position
        lastPercent = percent
        statsRepository.touchReading()
        statsRepository.recordProgress(_state.value.book, percent)
        viewModelScope.launch { settingsStore.savePagePosition(bookId, position, percent) }
        enqueueAutomaticPush(position, percent, ReadingMode.Pages)
    }

    /**
     * Автоматическая отправка прогресса. Пока не решён конфликт с сервером,
     * отправлять нельзя: иначе локальная версия затрёт серверную до выбора.
     */
    private fun enqueueAutomaticPush(position: BookPosition, percent: Float, mode: ReadingMode) {
        if (_state.value.syncConflict != null) return
        val book = _state.value.book ?: return
        kosync.enqueuePush(book, position, percent)
        val drive = driveSettings.value
        if (drive.enabled && drive.syncProgress && drive.connected) {
            driveSync.enqueueProgressPush(book, position, percent, mode)
        }
    }

    /** Запоминает позицию сразу, не дожидаясь отложенной записи в DataStore. */
    fun trackPosition(position: BookPosition, percent: Float? = null) {
        lastPosition = position
        if (percent != null) {
            lastPercent = percent.coerceIn(0f, 1f)
            statsRepository.recordProgress(_state.value.book, lastPercent)
        }
        statsRepository.touchReading()
    }

    override fun resetProgressStats() {
        statsRepository.resetAll()
    }

    // ---------- Синхронизация KOSync ----------

    /** Переключатель синхронизации из диалога в читалке. */
    fun setKosyncEnabled(enabled: Boolean) {
        viewModelScope.launch { kosync.setEnabled(enabled) }
    }

    /** Полная синхронизация Google Drive по кнопке из читалки. */
    fun syncDrive() {
        viewModelScope.launch { driveSync.syncNow() }
    }

    /**
     * Принудительная синхронизация: получает позицию с сервера и оставляет
     * самую свежую версию (или спрашивает пользователя, если так настроено).
     */
    fun syncNow() {
        val book = _state.value.book ?: return
        val parsed = rawParsed ?: return
        val position = lastPosition ?: _state.value.initialPosition ?: _state.value.initialPagePosition
        if (position == null) {
            showSyncMessage(text(R.string.kosync_sync_no_position))
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(syncing = true, syncMessage = null) }
            try {
                val localPercent = lastPercent
                val localTime = settingsStore.progressTime(bookId).firstOrNull() ?: 0L
                val remote = kosync.pull(book)
                val remotePosition = remote?.let {
                    KosyncDocument.decodeProgress(it.progress) ?: parsed.positionAtPercent(it.percentage)
                }
                when {
                    remote == null -> {
                        kosync.pushNow(book, position, localPercent)
                        showSyncMessage(text(R.string.kosync_sync_no_remote_pushed))
                    }

                    remotePosition == null -> {
                        kosync.pushNow(book, position, localPercent)
                        showSyncMessage(text(R.string.kosync_sync_unrecognized_remote))
                    }

                    !kosyncProgressDiffers(remotePosition, remote.percentage, position, localPercent) ->
                        showSyncMessage(text(R.string.kosync_sync_already_equal))

                    kosyncSettings.value.conflict == KosyncConflict.Ask ->
                        _state.update { it.copy(syncConflict = SyncConflict(remote, remotePosition, localPercent)) }

                    kosyncRemoteIsNewer(remote, localTime, localPercent) -> {
                        applyRemotePosition(remotePosition, remote.percentage)
                        showSyncMessage(text(R.string.kosync_sync_remote_received))
                    }

                    else -> {
                        kosync.pushNow(book, position, localPercent)
                        showSyncMessage(text(R.string.kosync_sync_local_pushed))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showSyncMessage(text(R.string.kosync_sync_error, syncError(e)))
            } finally {
                _state.update { it.copy(syncing = false) }
            }
        }
    }

    /** Решение по конфликту: принять серверную версию или отправить локальную. */
    fun resolveSyncConflict(useServer: Boolean) {
        val conflict = _state.value.syncConflict ?: return
        _state.update { it.copy(syncConflict = null) }
        if (!useServer) {
            pushLocalProgress()
            return
        }
        viewModelScope.launch {
            lastPosition = conflict.remotePosition
            lastPercent = conflict.remote.percentage
            if (settings.value.mode == ReadingMode.Pages) {
                settingsStore.savePagePosition(bookId, conflict.remotePosition, conflict.remote.percentage)
            } else {
                settingsStore.savePosition(bookId, conflict.remotePosition, conflict.remote.percentage)
            }
            _state.update {
                it.copy(
                    jumpTarget = conflict.remotePosition,
                    syncMessage = text(R.string.kosync_sync_server_applied),
                )
            }
        }
    }

    /** Читалка перешла к серверной позиции: цель больше не нужна. */
    fun jumpHandled() {
        _state.update { it.copy(jumpTarget = null) }
    }

    fun dismissSyncMessage() {
        _state.update { it.copy(syncMessage = null) }
    }

    private fun pushLocalProgress() {
        val book = _state.value.book ?: return
        val position = lastPosition ?: _state.value.initialPosition ?: _state.value.initialPagePosition ?: return
        viewModelScope.launch {
            try {
                driveSync.pushProgressNow(book, position, lastPercent, settings.value.mode)
                kosync.pushNow(book, position, lastPercent)
                showSyncMessage(text(R.string.kosync_sync_local_pushed))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showSyncMessage(text(R.string.kosync_sync_push_failed, syncError(e)))
            }
        }
    }

    private suspend fun applyRemotePosition(position: BookPosition, percent: Float) {
        lastPosition = position
        lastPercent = percent
        if (settings.value.mode == ReadingMode.Pages) {
            settingsStore.savePagePosition(bookId, position, percent)
        } else {
            settingsStore.savePosition(bookId, position, percent)
        }
        _state.update { it.copy(jumpTarget = position) }
    }

    private fun showSyncMessage(text: String) {
        _state.update { it.copy(syncMessage = text) }
    }

    private fun syncError(error: Throwable): String = when (error) {
        is KosyncHttpException -> when (error.code) {
            401, 403 -> text(R.string.kosync_sync_error_unauthorized)
            404 -> text(R.string.kosync_sync_error_not_found)
            else -> kosyncServerMessage(error.detail) ?: "HTTP ${error.code}"
        }

        is UnknownHostException, is ConnectException, is SocketTimeoutException,
        is IOException -> text(R.string.kosync_sync_error_network)

        else -> text(R.string.kosync_sync_error_unknown)
    }

    private fun text(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    // ---------- Настройки ----------
    // Установка значений приходит из [SettingsActions]: так шторка настроек
    // работает и в читалке, и в библиотеке.

    override suspend fun exportBackup(uri: Uri): String = runCatching {
        backupManager.exportTo(uri)
        "Копия сохранена"
    }.getOrElse { "Не удалось сохранить копию" }

    override suspend fun importBackup(uri: Uri): String = runCatching {
        "Восстановлено записей: ${backupManager.importFrom(uri)}"
    }.getOrElse { "Не удалось прочитать копию" }

    private companion object {
        /** Сколько ждём сервер при открытии книги: дальше читаем с локальной позиции. */
        const val KOSYNC_PULL_TIMEOUT_MS = 3_000L
    }
}

class ReaderViewModelFactory(
    private val application: Application,
    private val bookId: String,
    private val startPosition: BookPosition? = null,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return ReaderViewModel(application, bookId, startPosition) as T
    }
}
