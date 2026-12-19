package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ReaderTheme { System, Light, Sepia, Dark }
enum class ReadingMode { Scroll, Pages }
enum class PageTurn { Slide, Flip }
enum class ReaderFont { Sans, Serif, Mono }
enum class ReaderAlign { Start, Justify, Center }
enum class PaperTexture { None, Paper, Kraft, Linen }

data class ReaderSettings(
    val fontSizeSp: Float = 18f,
    val lineHeight: Float = 1.5f,
    val theme: ReaderTheme = ReaderTheme.System,
    val mode: ReadingMode = ReadingMode.Scroll,
    val pageTurn: PageTurn = PageTurn.Slide,
    val texture: PaperTexture = PaperTexture.None,
    val font: ReaderFont = ReaderFont.Sans,
    val align: ReaderAlign = ReaderAlign.Start,
    val hyphenation: Boolean = true,
    val showClock: Boolean = true,
    val showStatus: Boolean = true,
    val showProgress: Boolean = true,
    val fullscreenClock: Boolean = false,
    val fullscreenProgress: Boolean = false,
)

data class ReadingProgress(
    val bookId: String,
    val paragraphIndex: Int,
)

class SettingsStore(private val context: Context) {

    val settings: Flow<ReaderSettings> = context.readerDataStore.data.map { p ->
        ReaderSettings(
            fontSizeSp = p[KEY_FONT_SIZE] ?: 18f,
            lineHeight = p[KEY_LINE_HEIGHT] ?: 1.5f,
            theme = p[KEY_THEME].toEnum(ReaderTheme.System),
            mode = p[KEY_MODE].toEnum(ReadingMode.Scroll),
            pageTurn = p[KEY_PAGE_TURN].toEnum(PageTurn.Slide),
            texture = p[KEY_TEXTURE].toEnum(PaperTexture.None),
            font = p[KEY_FONT].toEnum(ReaderFont.Sans),
            align = p[KEY_ALIGN].toEnum(ReaderAlign.Start),
            hyphenation = p[KEY_HYPHENATION] ?: true,
            showClock = p[KEY_SHOW_CLOCK] ?: true,
            showStatus = p[KEY_SHOW_STATUS] ?: true,
            showProgress = p[KEY_SHOW_PROGRESS] ?: true,
            fullscreenClock = p[KEY_FULLSCREEN_CLOCK] ?: false,
            fullscreenProgress = p[KEY_FULLSCREEN_PROGRESS] ?: false,
        )
    }

    suspend fun updateFontSize(size: Float) {
        context.readerDataStore.edit { it[KEY_FONT_SIZE] = size.coerceIn(10f, 40f) }
    }

    suspend fun updateLineHeight(value: Float) {
        context.readerDataStore.edit { it[KEY_LINE_HEIGHT] = value.coerceIn(1f, 2.5f) }
    }

    suspend fun updateTheme(theme: ReaderTheme) {
        context.readerDataStore.edit { it[KEY_THEME] = theme.name }
    }

    suspend fun updateMode(mode: ReadingMode) {
        context.readerDataStore.edit { it[KEY_MODE] = mode.name }
    }

    suspend fun updatePageTurn(pageTurn: PageTurn) {
        context.readerDataStore.edit { it[KEY_PAGE_TURN] = pageTurn.name }
    }

    suspend fun updateTexture(texture: PaperTexture) {
        context.readerDataStore.edit { it[KEY_TEXTURE] = texture.name }
    }

    suspend fun updateFont(font: ReaderFont) {
        context.readerDataStore.edit { it[KEY_FONT] = font.name }
    }

    suspend fun updateAlign(align: ReaderAlign) {
        context.readerDataStore.edit { it[KEY_ALIGN] = align.name }
    }

    suspend fun updateHyphenation(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_HYPHENATION] = enabled }
    }

    suspend fun updateShowClock(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_SHOW_CLOCK] = enabled }
    }

    suspend fun updateShowStatus(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_SHOW_STATUS] = enabled }
    }

    suspend fun updateShowProgress(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_SHOW_PROGRESS] = enabled }
    }

    suspend fun updateFullscreenClock(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_FULLSCREEN_CLOCK] = enabled }
    }

    suspend fun updateFullscreenProgress(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_FULLSCREEN_PROGRESS] = enabled }
    }

    fun progress(bookId: String): Flow<ReadingProgress?> = context.readerDataStore.data.map { p ->
        p[progressKey(bookId)]?.let { ReadingProgress(bookId, it) }
    }

    suspend fun saveProgress(bookId: String, paragraphIndex: Int) {
        context.readerDataStore.edit { it[progressKey(bookId)] = paragraphIndex }
    }

    fun pageProgress(bookId: String): Flow<Int?> = context.readerDataStore.data.map { p ->
        p[pageKey(bookId)]
    }

    suspend fun savePageProgress(bookId: String, page: Int) {
        context.readerDataStore.edit { it[pageKey(bookId)] = page }
    }

    // Позиция чтения (глава + абзац) не зависит от шрифта и вёрстки.

    fun position(bookId: String): Flow<BookPosition?> = context.readerDataStore.data.map { p ->
        p[positionKey(bookId)]?.let(::decodePosition)
    }

    suspend fun savePosition(bookId: String, position: BookPosition) {
        context.readerDataStore.edit { it[positionKey(bookId)] = encodePosition(position) }
    }

    fun pagePosition(bookId: String): Flow<BookPosition?> = context.readerDataStore.data.map { p ->
        p[pagePositionKey(bookId)]?.let(::decodePosition)
    }

    suspend fun savePagePosition(bookId: String, position: BookPosition) {
        context.readerDataStore.edit { it[pagePositionKey(bookId)] = encodePosition(position) }
    }

    private fun progressKey(bookId: String) = intPreferencesKey("progress_$bookId")
    private fun pageKey(bookId: String) = intPreferencesKey("page_$bookId")
    private fun positionKey(bookId: String) = stringPreferencesKey("position_$bookId")
    private fun pagePositionKey(bookId: String) = stringPreferencesKey("page_position_$bookId")

    private fun encodePosition(position: BookPosition): String =
        "${position.chapterIndex}:${position.paragraphIndex}:${position.offset}"

    private fun decodePosition(value: String): BookPosition? {
        val parts = value.split(':')
        if (parts.size < 2) return null
        val chapter = parts[0].toIntOrNull() ?: return null
        val paragraph = parts[1].toIntOrNull() ?: return null
        val offset = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return BookPosition(chapter, paragraph, offset)
    }

    private companion object {
        val KEY_FONT_SIZE = floatPreferencesKey("font_size")
        val KEY_LINE_HEIGHT = floatPreferencesKey("line_height")
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_MODE = stringPreferencesKey("reading_mode")
        val KEY_PAGE_TURN = stringPreferencesKey("page_turn")
        val KEY_TEXTURE = stringPreferencesKey("texture")
        val KEY_FONT = stringPreferencesKey("font")
        val KEY_ALIGN = stringPreferencesKey("text_align")
        val KEY_HYPHENATION = booleanPreferencesKey("hyphenation")
        val KEY_SHOW_CLOCK = booleanPreferencesKey("show_clock")
        val KEY_SHOW_STATUS = booleanPreferencesKey("show_status")
        val KEY_SHOW_PROGRESS = booleanPreferencesKey("show_progress")
        val KEY_FULLSCREEN_CLOCK = booleanPreferencesKey("fullscreen_clock")
        val KEY_FULLSCREEN_PROGRESS = booleanPreferencesKey("fullscreen_progress")
    }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
