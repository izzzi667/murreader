package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Закладки и цитаты хранятся в общем DataStore: по книге лежит JSON-список.
 * Так заметки переживают перезапуск и живут рядом с прогрессом чтения.
 */
class AnnotationsStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val tombstones = SyncTombstoneStore(context)

    fun bookmarks(bookId: String): Flow<List<Bookmark>> = context.readerDataStore.data.map { prefs ->
        prefs[bookmarksKey(bookId)].decodeList<Bookmark>()
    }

    /** Закладки всех книг разом: нужны на экране библиотеки. */
    fun allBookmarks(): Flow<Map<String, List<Bookmark>>> = context.readerDataStore.data.map { prefs ->
        prefs.asMap()
            .mapNotNull { (key, value) ->
                if (key.name.startsWith(BOOKMARKS_PREFIX) && value is String) {
                    key.name.removePrefix(BOOKMARKS_PREFIX) to value.decodeList<Bookmark>()
                } else {
                    null
                }
            }
            .filter { it.second.isNotEmpty() }
            .toMap()
    }

    fun quotes(bookId: String): Flow<List<Quote>> = context.readerDataStore.data.map { prefs ->
        prefs[quotesKey(bookId)].decodeList<Quote>()
    }

    /** Цитаты всех книг разом: нужны на экране библиотеки, книги могут уже не быть. */
    fun allQuotes(): Flow<Map<String, List<Quote>>> = context.readerDataStore.data.map { prefs ->
        prefs.asMap()
            .mapNotNull { (key, value) ->
                if (key.name.startsWith(QUOTES_PREFIX) && value is String) {
                    key.name.removePrefix(QUOTES_PREFIX) to value.decodeList<Quote>()
                } else {
                    null
                }
            }
            .filter { it.second.isNotEmpty() }
            .toMap()
    }

    suspend fun bookmarksSnapshot(): Map<String, List<Bookmark>> = allBookmarks().first()

    suspend fun quotesSnapshot(): Map<String, List<Quote>> = allQuotes().first()

    suspend fun addBookmark(bookId: String, bookmark: Bookmark) {
        val now = System.currentTimeMillis()
        val stored = bookmark.copy(updatedAt = if (bookmark.updatedAt > 0L) bookmark.updatedAt else now)
        context.readerDataStore.edit { prefs ->
            val key = bookmarksKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Bookmark>() + stored)
        }
    }

    suspend fun removeBookmark(bookId: String, bookmarkId: String) {
        context.readerDataStore.edit { prefs ->
            val key = bookmarksKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Bookmark>().filterNot { it.id == bookmarkId })
            tombstones.addToPrefs(prefs, SyncTombstoneType.BOOKMARK, bookmarkId)
        }
    }

    /** Пересчитывает позиции закладок и цитат (например, после разбиения TXT на главы). */
    suspend fun migrateLegacyPositions(bookId: String, transform: (BookPosition) -> BookPosition) {
        context.readerDataStore.edit { prefs ->
            val bKey = bookmarksKey(bookId)
            val oldBookmarks = prefs[bKey].decodeList<Bookmark>()
            val newBookmarks = oldBookmarks.map { it.copy(position = transform(it.position)) }
            if (newBookmarks != oldBookmarks) prefs[bKey] = json.encodeToString(newBookmarks)

            val qKey = quotesKey(bookId)
            val oldQuotes = prefs[qKey].decodeList<Quote>()
            val newQuotes = oldQuotes.map { quote ->
                quote.copy(
                    position = transform(quote.position),
                    endPosition = quote.endPosition?.let(transform),
                )
            }
            if (newQuotes != oldQuotes) prefs[qKey] = json.encodeToString(newQuotes)
        }
    }

    /** Полностью обновляет закладку с тем же id (название, комментарий, позиция). */
    suspend fun updateBookmark(bookId: String, bookmark: Bookmark) {
        val updated = bookmark.copy(updatedAt = System.currentTimeMillis())
        context.readerDataStore.edit { prefs ->
            val key = bookmarksKey(bookId)
            prefs[key] = json.encodeToString(
                prefs[key].decodeList<Bookmark>().map { if (it.id == bookmark.id) updated else it },
            )
        }
    }

    suspend fun addQuote(bookId: String, quote: Quote) {
        val now = System.currentTimeMillis()
        val stored = quote.copy(updatedAt = if (quote.updatedAt > 0L) quote.updatedAt else now)
        context.readerDataStore.edit { prefs ->
            val key = quotesKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Quote>() + stored)
        }
    }

    suspend fun removeQuote(bookId: String, quoteId: String) {
        context.readerDataStore.edit { prefs ->
            val key = quotesKey(bookId)
            prefs[key] = json.encodeToString(prefs[key].decodeList<Quote>().filterNot { it.id == quoteId })
            tombstones.addToPrefs(prefs, SyncTombstoneType.QUOTE, quoteId)
        }
    }

    /** Меняет цвета-метки цитаты, не трогая текст и позицию. */
    suspend fun setQuoteColors(bookId: String, quoteId: String, colors: List<QuoteColor>) {
        val now = System.currentTimeMillis()
        context.readerDataStore.edit { prefs ->
            val key = quotesKey(bookId)
            prefs[key] = json.encodeToString(
                prefs[key].decodeList<Quote>().map {
                    if (it.id == quoteId) {
                        it.copy(colors = colors, color = colors.firstOrNull() ?: it.color, updatedAt = now)
                    } else {
                        it
                    }
                },
            )
        }
    }

    /** Полностью обновляет цитату с тем же id (текст, цвета, позиция). */
    suspend fun updateQuote(bookId: String, quote: Quote) {
        val updated = quote.copy(updatedAt = System.currentTimeMillis())
        context.readerDataStore.edit { prefs ->
            val key = quotesKey(bookId)
            prefs[key] = json.encodeToString(
                prefs[key].decodeList<Quote>().map { if (it.id == quote.id) updated else it },
            )
        }
    }

    /**
     * Повторно сливает скачанные заметки с актуальными данными DataStore и записывает
     * результат атомарно, чтобы не потерять заметки, созданные во время скачивания.
     */
    suspend fun mergeSynced(
        remoteBookmarks: List<Map<String, List<Bookmark>>>,
        remoteQuotes: List<Map<String, List<Quote>>>,
        tombstones: List<SyncTombstone>,
    ): Pair<Map<String, List<Bookmark>>, Map<String, List<Quote>>> {
        var merged: Pair<Map<String, List<Bookmark>>, Map<String, List<Quote>>> = emptyMap<String, List<Bookmark>>() to emptyMap()
        context.readerDataStore.edit { prefs ->
            val localBookmarks = prefs.asMap().mapNotNull { (key, value) ->
                if (key.name.startsWith(BOOKMARKS_PREFIX) && value is String) {
                    key.name.removePrefix(BOOKMARKS_PREFIX) to value.decodeList<Bookmark>()
                } else {
                    null
                }
            }.filter { it.second.isNotEmpty() }.toMap()
            val localQuotes = prefs.asMap().mapNotNull { (key, value) ->
                if (key.name.startsWith(QUOTES_PREFIX) && value is String) {
                    key.name.removePrefix(QUOTES_PREFIX) to value.decodeList<Quote>()
                } else {
                    null
                }
            }.filter { it.second.isNotEmpty() }.toMap()
            merged = SyncMerge.mergeBookmarks(localBookmarks, remoteBookmarks, tombstones) to
                SyncMerge.mergeQuotes(localQuotes, remoteQuotes, tombstones)
            writeAll(prefs, merged.first, merged.second)
        }
        return merged
    }

    /** Полностью заменяет заметки при слиянии с другими устройствами. */
    suspend fun replaceAll(bookmarks: Map<String, List<Bookmark>>, quotes: Map<String, List<Quote>>) {
        context.readerDataStore.edit { prefs -> writeAll(prefs, bookmarks, quotes) }
    }

    private fun writeAll(
        prefs: MutablePreferences,
        bookmarks: Map<String, List<Bookmark>>,
        quotes: Map<String, List<Quote>>,
    ) {
        val oldBookmarkKeys = prefs.asMap().keys
            .map { it.name }
            .filter { it.startsWith(BOOKMARKS_PREFIX) }
        val oldQuoteKeys = prefs.asMap().keys
            .map { it.name }
            .filter { it.startsWith(QUOTES_PREFIX) }
        oldBookmarkKeys.forEach { name ->
            val id = name.removePrefix(BOOKMARKS_PREFIX)
            if (bookmarks[id].isNullOrEmpty()) {
                prefs.remove(stringPreferencesKey(name))
            }
        }
        oldQuoteKeys.forEach { name ->
            val id = name.removePrefix(QUOTES_PREFIX)
            if (quotes[id].isNullOrEmpty()) {
                prefs.remove(stringPreferencesKey(name))
            }
        }
        bookmarks.forEach { (bookId, list) ->
            if (list.isNotEmpty()) {
                prefs[bookmarksKey(bookId)] = json.encodeToString(list)
            }
        }
        quotes.forEach { (bookId, list) ->
            if (list.isNotEmpty()) {
                prefs[quotesKey(bookId)] = json.encodeToString(list)
            }
        }
    }

    private inline fun <reified T> String?.decodeList(): List<T> =
        this?.let { runCatching { json.decodeFromString<List<T>>(it) }.getOrDefault(emptyList()) } ?: emptyList()

    private fun bookmarksKey(bookId: String) = stringPreferencesKey("$BOOKMARKS_PREFIX$bookId")

    private fun quotesKey(bookId: String) = stringPreferencesKey("$QUOTES_PREFIX$bookId")

    companion object {
        /** Префикс ключей закладок. */
        const val BOOKMARKS_PREFIX = "bookmarks_"

        /** Префикс ключей цитат: по нему они находятся и без списка книг. */
        const val QUOTES_PREFIX = "quotes_"
    }
}
