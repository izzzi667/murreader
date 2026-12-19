package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Позиция в книге: глава и абзац внутри неё (не зависит от шрифта и вёрстки). */
@Serializable
data class BookPosition(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    /** Смещение в тексте главы: для прогресса страниц, у закладок и цитат 0. */
    val offset: Int = 0,
)

/** Закладка на позицию в книге с коротким превью текста. */
@Serializable
data class Bookmark(
    val id: String,
    val position: BookPosition,
    val preview: String,
    val createdAt: Long = 0L,
)

/** Цитата: сохранённый фрагмент текста и место, откуда он взят. */
@Serializable
data class Quote(
    val id: String,
    val position: BookPosition,
    val text: String,
    val createdAt: Long = 0L,
)

/**
 * Закладки и цитаты хранятся в общем DataStore: по книге лежит JSON-список.
 * Так заметки переживают перезапуск и живут рядом с прогрессом чтения.
 */
class AnnotationsStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    fun bookmarks(bookId: String): Flow<List<Bookmark>> = context.readerDataStore.data.map { prefs ->
        prefs[bookmarksKey(bookId)].decodeList<Bookmark>()
    }

    fun quotes(bookId: String): Flow<List<Quote>> = context.readerDataStore.data.map { prefs ->
        prefs[quotesKey(bookId)].decodeList<Quote>()
    }

    suspend fun addBookmark(bookId: String, bookmark: Bookmark) {
        context.readerDataStore.edit { prefs ->
            val key = bookmarksKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Bookmark>() + bookmark)
        }
    }

    suspend fun removeBookmark(bookId: String, bookmarkId: String) {
        context.readerDataStore.edit { prefs ->
            val key = bookmarksKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Bookmark>().filterNot { it.id == bookmarkId })
        }
    }

    suspend fun addQuote(bookId: String, quote: Quote) {
        context.readerDataStore.edit { prefs ->
            val key = quotesKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Quote>() + quote)
        }
    }

    suspend fun removeQuote(bookId: String, quoteId: String) {
        context.readerDataStore.edit { prefs ->
            val key = quotesKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Quote>().filterNot { it.id == quoteId })
        }
    }

    private inline fun <reified T> String?.decodeList(): List<T> =
        this?.let { runCatching { json.decodeFromString<List<T>>(it) }.getOrDefault(emptyList()) } ?: emptyList()

    private fun bookmarksKey(bookId: String) = stringPreferencesKey("bookmarks_$bookId")

    private fun quotesKey(bookId: String) = stringPreferencesKey("quotes_$bookId")
}
