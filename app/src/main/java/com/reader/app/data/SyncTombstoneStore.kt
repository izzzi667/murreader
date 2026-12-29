package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Локальный журнал удалений для синхронизации. Удалённые книги, закладки,
 * цитаты и фотоцитаты не исчезают из журнала сразу, иначе после синхронизации
 * с устройством, где они ещё есть, записи «воскресли» бы.
 */
class SyncTombstoneStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    val tombstones: Flow<List<SyncTombstone>> = context.readerDataStore.data.map { prefs ->
        decode(prefs[KEY])
    }

    suspend fun snapshot(): List<SyncTombstone> = tombstones.first()

    suspend fun add(type: String, id: String, at: Long = System.currentTimeMillis()) {
        context.readerDataStore.edit { prefs -> addToPrefs(prefs, type, id, at) }
    }

    /**
     * Добавляет надгробие в уже открытую транзакцию DataStore: удаление записи
     * и надгробие должны попасть на диск вместе, иначе удалённое может воскреснуть.
     */
    fun addToPrefs(prefs: MutablePreferences, type: String, id: String, at: Long = System.currentTimeMillis()) {
        val current = decode(prefs[KEY])
        val updated = SyncMerge.mergeTombstones(current, listOf(SyncTombstone(type, id, at)))
        prefs[KEY] = json.encodeToString(updated)
    }

    /** Объединяет локальные надгробия с полученными и сохраняет результат. */
    suspend fun merge(remote: List<SyncTombstone>): List<SyncTombstone> {
        var merged: List<SyncTombstone> = emptyList()
        context.readerDataStore.edit { prefs ->
            merged = SyncMerge.mergeTombstones(decode(prefs[KEY]), remote)
            prefs[KEY] = json.encodeToString(merged)
        }
        return merged
    }

    suspend fun replace(all: List<SyncTombstone>) {
        val merged = SyncMerge.mergeTombstones(all)
        context.readerDataStore.edit { prefs ->
            prefs[KEY] = json.encodeToString(merged)
        }
    }

    private fun decode(raw: String?): List<SyncTombstone> =
        raw?.let { runCatching { json.decodeFromString<List<SyncTombstone>>(it) }.getOrNull() }
            .orEmpty()

    private companion object {
        val KEY = stringPreferencesKey("sync_tombstones")
    }
}
