package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "reader")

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
)

data class ReadingProgress(
    val bookId: String,
    val paragraphIndex: Int,
)

class SettingsStore(private val context: Context) {

    val settings: Flow<ReaderSettings> = context.dataStore.data.map { p ->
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
        )
    }

    suspend fun updateFontSize(size: Float) {
        context.dataStore.edit { it[KEY_FONT_SIZE] = size.coerceIn(10f, 40f) }
    }

    suspend fun updateLineHeight(value: Float) {
        context.dataStore.edit { it[KEY_LINE_HEIGHT] = value.coerceIn(1f, 2.5f) }
    }

    suspend fun updateTheme(theme: ReaderTheme) {
        context.dataStore.edit { it[KEY_THEME] = theme.name }
    }

    suspend fun updateMode(mode: ReadingMode) {
        context.dataStore.edit { it[KEY_MODE] = mode.name }
    }

    suspend fun updatePageTurn(pageTurn: PageTurn) {
        context.dataStore.edit { it[KEY_PAGE_TURN] = pageTurn.name }
    }

    suspend fun updateTexture(texture: PaperTexture) {
        context.dataStore.edit { it[KEY_TEXTURE] = texture.name }
    }

    suspend fun updateFont(font: ReaderFont) {
        context.dataStore.edit { it[KEY_FONT] = font.name }
    }

    suspend fun updateAlign(align: ReaderAlign) {
        context.dataStore.edit { it[KEY_ALIGN] = align.name }
    }

    suspend fun updateHyphenation(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HYPHENATION] = enabled }
    }

    fun progress(bookId: String): Flow<ReadingProgress?> = context.dataStore.data.map { p ->
        p[progressKey(bookId)]?.let { ReadingProgress(bookId, it) }
    }

    suspend fun saveProgress(bookId: String, paragraphIndex: Int) {
        context.dataStore.edit { it[progressKey(bookId)] = paragraphIndex }
    }

    fun pageProgress(bookId: String): Flow<Int?> = context.dataStore.data.map { p ->
        p[pageKey(bookId)]
    }

    suspend fun savePageProgress(bookId: String, page: Int) {
        context.dataStore.edit { it[pageKey(bookId)] = page }
    }

    private fun progressKey(bookId: String) = intPreferencesKey("progress_$bookId")
    private fun pageKey(bookId: String) = intPreferencesKey("page_$bookId")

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
    }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
