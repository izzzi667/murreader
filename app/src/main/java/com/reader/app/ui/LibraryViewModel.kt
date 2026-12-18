package com.reader.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reader.app.data.Book
import com.reader.app.data.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val books: List<Book> = emptyList(),
    val loading: Boolean = true,
    val message: String? = null,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val books = repository.listBooks().sortedByDescending { it.addedAt }
            _state.update { it.copy(books = books, loading = false) }
        }
    }

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = repository.importBooks(uris)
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
            refresh()
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
