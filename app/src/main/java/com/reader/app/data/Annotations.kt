package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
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
    /** Название книги на момент сохранения: переживает удаление книги. */
    val bookTitle: String = "",
    /** Комментарий пользователя к закладке. */
    val comment: String = "",
    /** Когда закладка последний раз менялась: для слияния при синхронизации. */
    val updatedAt: Long = 0L,
)

/** Цвет цитаты: хранится именем, показывается оттенком в списке заметок. */
@Serializable
enum class QuoteColor { Default, Yellow, Green, Blue, Pink }

/**
 * Цитата: сохранённый фрагмент текста и место, откуда он взят.
 *
 * [colors] — цвета-метки: цитата может относиться сразу к нескольким.
 * [start] и [end] — границы в тексте абзаца для подсветки; -1 значит «неизвестно».
 * [bookTitle] хранится вместе с цитатой, чтобы она пережила удаление книги.
 */
@Serializable
data class Quote(
    val id: String,
    val position: BookPosition,
    val text: String,
    val createdAt: Long = 0L,
    /** Устаревшее одиночное значение: у старых цитат был один цвет. */
    val color: QuoteColor = QuoteColor.Default,
    val colors: List<QuoteColor> = emptyList(),
    val start: Int = -1,
    val end: Int = -1,
    /** Конец цитаты в другой позиции для цитат на несколько абзацев или страниц. */
    val endPosition: BookPosition? = null,
    val bookTitle: String = "",
    /** Комментарий пользователя к цитате. */
    val comment: String = "",
    /** Когда цитата последний раз менялась: для слияния при синхронизации. */
    val updatedAt: Long = 0L,
) {
    /** Все цвета с учётом записей, сохранённых до появления списка цветов. */
    val displayColors: List<QuoteColor> get() = colors.ifEmpty { listOf(color) }

    /** Конец цитаты одной позицией: поддержка старых записей и новых диапазонов. */
    val endBookPosition: BookPosition?
        get() = endPosition ?: if (end >= 0) {
            BookPosition(position.chapterIndex, position.paragraphIndex, end)
        } else {
            null
        }
}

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
        }
        tombstones.add(SyncTombstoneType.BOOKMARK, bookmarkId)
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
        }
        tombstones.add(SyncTombstoneType.QUOTE, quoteId)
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

    /** Полностью заменяет заметки при слиянии с другими устройствами. */
    suspend fun replaceAll(bookmarks: Map<String, List<Bookmark>>, quotes: Map<String, List<Quote>>) {
        context.readerDataStore.edit { prefs ->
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
