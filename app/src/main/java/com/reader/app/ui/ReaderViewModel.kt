package com.reader.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.reader.app.data.Book
import com.reader.app.data.LibraryRepository
import com.reader.app.data.PageTurn
import com.reader.app.data.PaperTexture
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.data.ReadingMode
import com.reader.app.data.SettingsStore
import com.reader.app.parser.BookParser
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReaderUiState(
    val book: Book? = null,
    val parsed: ParsedBook? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val initialParagraph: Int = 0,
    val initialPage: Int = 0,
)

class ReaderViewModel(application: Application, private val bookId: String) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val settingsStore = SettingsStore(application)

    val settings: StateFlow<ReaderSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val book = repository.listBooks().firstOrNull { it.id == bookId }
            if (book == null) {
                _state.update { it.copy(loading = false, error = "Книга не найдена") }
                return@launch
            }
            val paragraph = settingsStore.progress(bookId).firstOrNull()?.paragraphIndex ?: 0
            val page = settingsStore.pageProgress(bookId).firstOrNull() ?: 0
            val file = repository.booksFile(book)
            runCatching { withContext(Dispatchers.IO) { BookParser.parse(file, book.format) } }
                .onSuccess { parsed ->
                    _state.update {
                        it.copy(
                            book = book,
                            parsed = parsed,
                            loading = false,
                            initialParagraph = paragraph,
                            initialPage = page,
                        )
                    }
                    if (parsed.title.isNotBlank() && (parsed.title != book.title || parsed.author != book.author)) {
                        repository.updateBook(book.copy(title = parsed.title, author = parsed.author ?: book.author))
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(book = book, loading = false, error = e.message ?: "Не удалось открыть книгу")
                    }
                }
        }
    }

    fun saveProgress(index: Int) {
        viewModelScope.launch { settingsStore.saveProgress(bookId, index) }
    }

    fun savePage(page: Int) {
        viewModelScope.launch { settingsStore.savePageProgress(bookId, page) }
    }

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
