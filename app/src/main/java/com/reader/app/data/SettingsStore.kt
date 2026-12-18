package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "reader")

enum class ReaderTheme { System, Light, Sepia, Dark }

data class ReaderSettings(
    val fontSizeSp: Float = 18f,
    val lineHeight: Float = 1.5f,
    val theme: ReaderTheme = ReaderTheme.System,
    val serif: Boolean = false,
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
            theme = p[KEY_THEME]?.let { runCatching { ReaderTheme.valueOf(it) }.getOrNull() } ?: ReaderTheme.System,
            serif = p[KEY_SERIF] ?: false,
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

    suspend fun updateSerif(serif: Boolean) {
        context.dataStore.edit { it[KEY_SERIF] = serif }
    }

    fun progress(bookId: String): Flow<ReadingProgress?> = context.dataStore.data.map { p ->
        p[progressKey(bookId)]?.let { ReadingProgress(bookId, it) }
    }

    suspend fun saveProgress(bookId: String, paragraphIndex: Int) {
        context.dataStore.edit { it[progressKey(bookId)] = paragraphIndex }
    }

    private fun progressKey(bookId: String) = intPreferencesKey("progress_$bookId")

    private companion object {
        val KEY_FONT_SIZE = floatPreferencesKey("font_size")
        val KEY_LINE_HEIGHT = floatPreferencesKey("line_height")
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_SERIF = booleanPreferencesKey("serif")
    }
}
