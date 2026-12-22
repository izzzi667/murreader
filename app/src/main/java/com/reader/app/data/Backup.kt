package com.reader.app.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Резервная копия: все ключи хранилища с типизированными значениями и локальная статистика. */
@Serializable
data class ReaderBackup(
    val version: Int = 2,
    val createdAt: Long = 0L,
    /** Имя ключа → значение с префиксом типа (см. [BackupCodec]). */
    val preferences: Map<String, String> = emptyMap(),
    /** Статистика активности и достижения (файл stats/activity.json). */
    val progress: ProgressData? = null,
)

/**
 * Кодирует значения DataStore в строку с префиксом типа и обратно.
 * Preferences хранит ключи разного типа под одинаковыми именами, поэтому тип
 * приходится сохранять рядом со значением.
 */
object BackupCodec {

    fun encode(value: Any): String = when (value) {
        is String -> "s:$value"
        is Int -> "i:$value"
        is Long -> "l:$value"
        is Float -> "f:$value"
        is Boolean -> "b:$value"
        is Set<*> -> "ss:" + value.joinToString("\u0000")
        else -> "s:$value"
    }

    fun decode(raw: String): Any? = when (raw.substringBefore(':', "")) {
        "s" -> raw.substringAfter(':')
        "i" -> raw.substringAfter(':').toIntOrNull()
        "l" -> raw.substringAfter(':').toLongOrNull()
        "f" -> raw.substringAfter(':').toFloatOrNull()
        "b" -> raw.substringAfter(':').toBooleanStrictOrNull()
        "ss" -> raw.substringAfter(':').split('\u0000').filter { it.isNotEmpty() }.toSet()
        else -> null
    }
}

/**
 * Экспорт и восстановление настроек, цитат, закладок и прогресса чтения.
 * Всё это лежит в одном DataStore, поэтому копия — это его карта «ключ → значение».
 */
class BackupManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    suspend fun export(): String {
        val preferences = context.readerDataStore.data.first().asMap()
            .filterKeys { !isSensitiveKey(it.name) }
        val progress = ReadingStatsRepository.get(context).snapshot()
        return json.encodeToString(
            ReaderBackup(
                createdAt = System.currentTimeMillis(),
                preferences = preferences.entries.associate { (key, value) -> key.name to BackupCodec.encode(value) },
                progress = progress,
            ),
        )
    }

    /** Восстанавливает записи из копии: совпадающие ключи заменяются. Возвращает число записей. */
    suspend fun import(text: String): Int {
        val backup = json.decodeFromString<ReaderBackup>(text)
        val values = backup.preferences.mapNotNull { (key, raw) ->
            if (isSensitiveKey(key)) null else BackupCodec.decode(raw)?.let { key to it }
        }
        context.readerDataStore.edit { prefs ->
            values.forEach { (key, value) ->
                when (value) {
                    is String -> prefs[stringPreferencesKey(key)] = value
                    is Int -> prefs[intPreferencesKey(key)] = value
                    is Long -> prefs[longPreferencesKey(key)] = value
                    is Float -> prefs[floatPreferencesKey(key)] = value
                    is Boolean -> prefs[booleanPreferencesKey(key)] = value
                    is Set<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        prefs[stringSetPreferencesKey(key)] = value as Set<String>
                    }
                }
            }
        }
        backup.progress?.let { progress ->
            ReadingStatsRepository.get(context).replaceData(progress)
        }
        return values.size + if (backup.progress != null) 1 else 0
    }

    /** Сохраняет копию в файл, выбранный пользователем через SAF. */
    suspend fun exportTo(uri: Uri) {
        val text = export()
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                ?: error("Не удалось открыть файл")
        }
    }

    /** Читает копию из выбранного файла и восстанавливает записи. Возвращает их число. */
    suspend fun importFrom(uri: Uri): Int {
        val text = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Не удалось открыть файл")
        }
        return import(text)
    }

    private fun isSensitiveKey(name: String): Boolean =
        name in SENSITIVE_KEYS || name.startsWith("drive_sync_")

    private companion object {
        /** Секреты и данные с паролями не попадают в экспортируемую копию и не восстанавливаются из неё. */
        val SENSITIVE_KEYS = setOf(
            "deepl_api_key",
            "yandex_api_key",
            "libre_translate_api_key",
            "tts_api_key",
            "kosync_settings",
            "opds_catalogs",
            // Фотоцитаты хранят PNG отдельно в files/quote_cards и в JSON-копию не входят.
            QuoteCardsStore.KEY_CARDS,
        )
    }
}
