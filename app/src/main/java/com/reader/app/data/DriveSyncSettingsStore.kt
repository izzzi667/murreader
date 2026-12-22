package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** Настройки синхронизации с Google Drive: что синхронизировать и когда. */
@Serializable
data class DriveSyncSettings(
    /** Главный выключатель Google Drive. */
    val enabled: Boolean = true,
    val syncLibrary: Boolean = true,
    /** Настройки приложения (тема, шрифт, вёрстка и т.д.). */
    val syncSettings: Boolean = true,
    /** Синхронизировать вместе с настройками ключи API и пароли сервисов. */
    val syncCredentials: Boolean = false,
    val syncProgress: Boolean = true,
    /** Статистика активности, серии, счётчики и достижения. */
    val syncStats: Boolean = true,
    /** Закладки, цитаты и фотоцитаты. */
    val syncNotes: Boolean = true,
    /** Google-аккаунт подключён и доступ к Диску выдан. */
    val connected: Boolean = false,
    val lastSyncAt: Long = 0L,
    /** Задан ли пароль шифрования (сам пароль лежит в Keystore-сейфе). */
    val hasPassword: Boolean = false,
    /**
     * Периодичность фоновой синхронизации в минутах.
     * 0 — только вручную, без автоматического расписания.
     */
    val syncIntervalMinutes: Int = DEFAULT_SYNC_INTERVAL_MINUTES,
    /** Запретить синхронизацию (в том числе фоновую отправку прогресса) в мобильной сети. */
    val wifiOnly: Boolean = true,
) {
    companion object {
        const val DEFAULT_SYNC_INTERVAL_MINUTES = 60
        val INTERVAL_OPTIONS = listOf(0, 15, 60, 360, 1440)
    }
}

/** Ошибка конфигурации синхронизации: например, ключи без пароля шифрования. */
class DriveSyncConfigException(message: String) : IllegalArgumentException(message)

/**
 * Хранилище настроек Google Drive в общем DataStore. Пароль шифрования
 * хранится зашифрованным ключом Android Keystore ([SecretVault]).
 */
class DriveSyncSettingsStore(private val context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val vault = SecretVault(appContext)

    val settings: Flow<DriveSyncSettings> = appContext.readerDataStore.data.map { prefs ->
        decodeSettings(prefs[KEY_SETTINGS])
    }

    suspend fun current(): DriveSyncSettings = settings.first()

    /**
     * Сохраняет настройки. [password] == null — оставить прежний пароль,
     * пустая строка — снять пароль, непустая — задать новый.
     */
    suspend fun save(settings: DriveSyncSettings, password: String?): DriveSyncSettings =
        withContext(Dispatchers.IO) {
            val previous = current()
            val existingPassword = readPassword()
            val prospective = when {
                password == null -> existingPassword
                password.isEmpty() -> null
                else -> password
            }
            if (settings.syncSettings && settings.syncCredentials && prospective.isNullOrEmpty()) {
                throw DriveSyncConfigException("Для синхронизации ключей и паролей задайте пароль шифрования")
            }
            val newPassword: String? = when {
                password == null -> existingPassword
                password.isEmpty() -> {
                    appContext.readerDataStore.edit { it.remove(KEY_PASSWORD) }
                    vault.clear()
                    null
                }
                else -> {
                    val encrypted = vault.encrypt(password)
                    appContext.readerDataStore.edit { it[KEY_PASSWORD] = encrypted }
                    password
                }
            }
            val normalized = settings.copy(
                connected = previous.connected,
                lastSyncAt = previous.lastSyncAt,
                hasPassword = !newPassword.isNullOrEmpty(),
                syncIntervalMinutes = normalizeInterval(settings.syncIntervalMinutes),
            )
            appContext.readerDataStore.edit { prefs ->
                prefs[KEY_SETTINGS] = json.encodeToString(normalized)
            }
            normalized
        }

    suspend fun password(): String? = withContext(Dispatchers.IO) { readPassword() }

    private suspend fun readPassword(): String? {
        val encrypted = appContext.readerDataStore.data.first()[KEY_PASSWORD] ?: return null
        return vault.decrypt(encrypted)?.takeIf { it.isNotEmpty() }
    }

    suspend fun update(transform: (DriveSyncSettings) -> DriveSyncSettings) {
        updateAndGet(transform)
    }

    /** Обновляет настройки и возвращает сохранённое значение (для пересоздания расписания). */
    suspend fun updateAndGet(transform: (DriveSyncSettings) -> DriveSyncSettings): DriveSyncSettings {
        var result = DriveSyncSettings()
        appContext.readerDataStore.edit { prefs ->
            val current = decodeSettings(prefs[KEY_SETTINGS])
            val updated = transform(current)
            result = updated
            prefs[KEY_SETTINGS] = json.encodeToString(updated)
        }
        return result
    }

    /** Постоянный идентификатор устройства для имён файлов синхронизации. */
    suspend fun deviceId(): String {
        appContext.readerDataStore.data.first()[KEY_DEVICE_ID]?.takeIf { it.isNotBlank() }?.let { return it }
        val created = UUID.randomUUID().toString()
        appContext.readerDataStore.edit { it[KEY_DEVICE_ID] = created }
        return created
    }

    suspend fun fileId(kind: String): String? =
        appContext.readerDataStore.data.first()[fileIdKey(kind)]?.takeIf { it.isNotBlank() }

    suspend fun saveFileId(kind: String, id: String) {
        appContext.readerDataStore.edit { it[fileIdKey(kind)] = id }
    }

    private fun decodeSettings(raw: String?): DriveSyncSettings =
        raw?.let { runCatching { json.decodeFromString<DriveSyncSettings>(it) }.getOrNull() }
            ?.let { it.copy(syncIntervalMinutes = normalizeInterval(it.syncIntervalMinutes)) }
            ?: DriveSyncSettings()

    private fun normalizeInterval(minutes: Int): Int =
        if (minutes <= 0) 0 else minutes.coerceAtLeast(15)

    private fun fileIdKey(kind: String) = stringPreferencesKey("drive_sync_file_$kind")

    private companion object {
        val KEY_SETTINGS = stringPreferencesKey("drive_sync_settings")
        val KEY_PASSWORD = stringPreferencesKey("drive_sync_password")
        val KEY_DEVICE_ID = stringPreferencesKey("drive_sync_device_id")
    }
}
