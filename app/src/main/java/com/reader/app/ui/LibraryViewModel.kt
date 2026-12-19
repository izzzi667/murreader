package com.reader.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reader.app.data.Book
import com.reader.app.data.BookTextCache
import com.reader.app.data.LibraryRepository
import com.reader.app.data.SettingsStore
import com.reader.app.parser.CoverExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class LibraryUiState(
    val books: List<Book> = emptyList(),
    /** Доля прочитанного по книгам для полосок на полке. */
    val progress: Map<String, Float> = emptyMap(),
    val loading: Boolean = true,
    val message: String? = null,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val settingsStore = SettingsStore(application)
    private val textCache = BookTextCache(File(application.filesDir, "cache/text"))
    private val pageCache = PageCache(File(application.filesDir, "cache/pages"))
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    /** Книги, для которых обложку уже пытались извлечь (чтобы не повторять на каждый refresh). */
    private val coverChecked = mutableSetOf<String>()

    init {
        refresh()
        viewModelScope.launch {
            settingsStore.bookPercents().collect { percents ->
                _state.update { it.copy(progress = percents) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val books = repository.listBooks().sortedByDescending { it.addedAt }
            _state.update { it.copy(books = books, loading = false) }
            ensureCovers(books)
        }
    }

    /** Достаёт обложки для книг, у которых их ещё нет (например, добавленных раньше). */
    private suspend fun ensureCovers(books: List<Book>) {
        val missing = books.filter { it.coverFileName == null && coverChecked.add(it.id) }
        if (missing.isEmpty()) return
        val updated = withContext(Dispatchers.IO) {
            missing.mapNotNull { book ->
                val bytes = CoverExtractor.extract(repository.booksFile(book), book.format)
                    ?: return@mapNotNull null
                repository.saveCover(book, bytes)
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
            val added = repository.importBooks(uris)
            withContext(Dispatchers.IO) {
                added.forEach { book ->
                    CoverExtractor.extract(repository.booksFile(book), book.format)
                        ?.let { repository.saveCover(book, it) }
                }
            }
            val skipped = uris.size - added.size
            val message = buildString {
                append(if (added.isEmpty()) "Книги не добавлены" else "Добавлено книг: ${added.size}")
                if (skipped > 0 && added.isNotEmpty()) append(", пропущено: $skipped")
                if (added.isEmpty()) append(" (поддерживаются TXT, EPUB, FB2, FB2.ZIP, HTML, MOBI, AZW3)")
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
            refresh()
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
