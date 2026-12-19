package com.reader.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.reader.app.data.AnnotationsStore
import com.reader.app.data.Book
import com.reader.app.data.BookPosition
import com.reader.app.data.BookTextCache
import com.reader.app.data.Bookmark
import com.reader.app.data.LibraryRepository
import com.reader.app.data.NoteDisplay
import com.reader.app.data.PageTurn
import com.reader.app.data.PaperTexture
import com.reader.app.data.Quote
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.data.ReadingMode
import com.reader.app.data.SettingsStore
import com.reader.app.data.StartScreen
import com.reader.app.data.textCacheFingerprint
import com.reader.app.parser.BookParser
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.withNoteDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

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
)

/** Состояние поиска по книге: запрос, результаты и признак выполнения. */
data class SearchUiState(
    val query: String = "",
    val results: List<SearchMatch> = emptyList(),
    val searching: Boolean = false,
)

class ReaderViewModel(application: Application, private val bookId: String) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val settingsStore = SettingsStore(application)
    private val annotationsStore = AnnotationsStore(application)

    /** Кэш разбивки на страницы: одно и то же открытие книги больше не пересчитывается. */
    internal val pageCache = PageCache(File(application.filesDir, "cache/pages"))

    /** Кэш разобранного текста: не парсим книгу заново при каждом открытии. */
    internal val textCache = BookTextCache(File(application.filesDir, "cache/text"))

    val settings: StateFlow<ReaderSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())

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
                _state.update { it.copy(loading = false, error = "Книга не найдена") }
                return@launch
            }
            settingsStore.saveLastBookId(bookId)
            val paragraph = settingsStore.progress(bookId).firstOrNull()?.paragraphIndex ?: 0
            val page = settingsStore.pageProgress(bookId).firstOrNull() ?: 0
            val position = settingsStore.position(bookId).firstOrNull()
            val pagePosition = settingsStore.pagePosition(bookId).firstOrNull()
            val file = repository.booksFile(book)
            val fingerprint = textCacheFingerprint(bookId, file.length(), file.lastModified())
            val cached = withContext(Dispatchers.IO) { textCache.read(bookId, fingerprint) }
            var parseError: Throwable? = null
            val parsed = cached ?: runCatching {
                withContext(Dispatchers.IO) { BookParser.parse(file, book.format) }
            }.onFailure { parseError = it }.getOrNull()?.also { fresh ->
                withContext(Dispatchers.IO) { textCache.write(bookId, fingerprint, fresh) }
            }

            if (parsed == null) {
                _state.update {
                    it.copy(book = book, loading = false, error = parseError?.message ?: "Не удалось открыть книгу")
                }
                return@launch
            }

            rawParsed = parsed
            val shown = withContext(Dispatchers.Default) {
                parsed.withNoteDisplay(settings.value.noteDisplay)
            }
            _state.update {
                it.copy(
                    book = book,
                    bookFile = file,
                    parsed = shown,
                    loading = false,
                    initialParagraph = paragraph,
                    initialPage = page,
                    initialPosition = position,
                    initialPagePosition = pagePosition,
                )
            }
            if (parsed.title.isNotBlank() && (parsed.title != book.title || parsed.author != book.author)) {
                repository.updateBook(book.copy(title = parsed.title, author = parsed.author ?: book.author))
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

    fun toggleBookmark(position: BookPosition, preview: String) {
        viewModelScope.launch {
            val existing = bookmarks.value.firstOrNull { it.position == position }
            if (existing != null) {
                annotationsStore.removeBookmark(bookId, existing.id)
            } else {
                annotationsStore.addBookmark(
                    bookId,
                    Bookmark(UUID.randomUUID().toString(), position, preview, System.currentTimeMillis()),
                )
            }
        }
    }

    fun deleteBookmark(id: String) {
        viewModelScope.launch { annotationsStore.removeBookmark(bookId, id) }
    }

    fun addQuote(position: BookPosition, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            annotationsStore.addQuote(
                bookId,
                Quote(UUID.randomUUID().toString(), position, trimmed, System.currentTimeMillis()),
            )
        }
    }

    fun deleteQuote(id: String) {
        viewModelScope.launch { annotationsStore.removeQuote(bookId, id) }
    }

    // ---------- Прогресс ----------

    fun savePosition(position: BookPosition, percent: Float) {
        viewModelScope.launch { settingsStore.savePosition(bookId, position, percent) }
    }

    fun savePagePosition(position: BookPosition, percent: Float) {
        viewModelScope.launch { settingsStore.savePagePosition(bookId, position, percent) }
    }

    // ---------- Настройки ----------

    fun setFontSize(size: Float) {
        viewModelScope.launch { settingsStore.updateFontSize(size) }
    }

    fun setLineHeight(value: Float) {
        viewModelScope.launch { settingsStore.updateLineHeight(value) }
    }

    fun setTheme(theme: ReaderTheme) {
        viewModelScope.launch { settingsStore.updateTheme(theme) }
    }

    fun setMode(mode: ReadingMode) {
        viewModelScope.launch { settingsStore.updateMode(mode) }
    }

    fun setPageTurn(pageTurn: PageTurn) {
        viewModelScope.launch { settingsStore.updatePageTurn(pageTurn) }
    }

    fun setTexture(texture: PaperTexture) {
        viewModelScope.launch { settingsStore.updateTexture(texture) }
    }

    fun setFont(font: ReaderFont) {
        viewModelScope.launch { settingsStore.updateFont(font) }
    }

    fun setAlign(align: ReaderAlign) {
        viewModelScope.launch { settingsStore.updateAlign(align) }
    }

    fun setHyphenation(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateHyphenation(enabled) }
    }

    fun setShowClock(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateShowClock(enabled) }
    }

    fun setShowStatus(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateShowStatus(enabled) }
    }

    fun setShowProgress(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateShowProgress(enabled) }
    }

    fun setFullscreenClock(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateFullscreenClock(enabled) }
    }

    fun setFullscreenProgress(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateFullscreenProgress(enabled) }
    }

    fun setPageMarginHorizontal(value: Float) {
        viewModelScope.launch { settingsStore.updatePageMarginHorizontal(value) }
    }

    fun setPageMarginVertical(value: Float) {
        viewModelScope.launch { settingsStore.updatePageMarginVertical(value) }
    }

    fun setParagraphGap(value: Int) {
        viewModelScope.launch { settingsStore.updateParagraphGap(value) }
    }

    fun setFirstLineIndent(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateFirstLineIndent(enabled) }
    }

    fun setStartScreen(value: StartScreen) {
        viewModelScope.launch { settingsStore.updateStartScreen(value) }
    }

    fun setNoteDisplay(value: NoteDisplay) {
        viewModelScope.launch { settingsStore.updateNoteDisplay(value) }
    }
}

class ReaderViewModelFactory(
    private val application: Application,
    private val bookId: String,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return ReaderViewModel(application, bookId) as T
    }
}
