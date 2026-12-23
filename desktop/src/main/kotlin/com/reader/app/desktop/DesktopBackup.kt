package com.reader.app.desktop

import com.reader.app.data.ProgressData
import com.reader.app.data.ReaderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Ручная резервная копия десктопной версии: настройки чтения, прогресс, заметки
 * и статистика. Книги, обложки, фотоцитаты, ключи API и токены синхронизации
 * в копию не входят. Формат — обычный JSON, чтобы копию можно было прочитать
 * и перенести между устройствами.
 */
@Serializable
data class DesktopBackup(
    val version: Int = 1,
    val createdAt: Long = 0L,
    val reader: ReaderSettings? = null,
    val settings: DesktopSettings? = null,
    val progress: Map<String, LocalProgress> = emptyMap(),
    val notes: NotesData? = null,
    val stats: ProgressData? = null,
)

object DesktopBackupCodec {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    /** Убирает секреты из настроек перед экспортом и не восстанавливает их из копии. */
    fun sanitize(settings: DesktopSettings): DesktopSettings = settings.copy(
        reader = settings.reader.copy(
            ttsApiKey = "",
            deeplApiKey = "",
            yandexApiKey = "",
            yandexFolderId = "",
            libreTranslateApiKey = "",
        ),
        opdsCatalogs = emptyList(),
        kosync = settings.kosync.copy(username = "", password = ""),
        kosyncDeviceId = "",
        drive = DriveSettings(),
    )

    fun encode(
        settings: DesktopSettings,
        progress: Map<String, LocalProgress>,
        notes: NotesData,
        stats: ProgressData,
        now: Long = System.currentTimeMillis(),
    ): String = json.encodeToString(
        DesktopBackup(
            createdAt = now,
            reader = sanitize(settings).reader,
            settings = sanitize(settings),
            progress = progress,
            notes = notes,
            stats = stats,
        ),
    )

    fun decode(text: String): DesktopBackup = json.decodeFromString(text)

    fun decodeSafe(text: String): Result<DesktopBackup> = runCatching { decode(text) }
}

/** Экспорт и восстановление ручной копии на десктопе. */
class DesktopBackupManager(private val state: AppState) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    fun exportText(): String = DesktopBackupCodec.encode(
        settings = state.settings,
        progress = state.progressStore.all.value,
        notes = state.notesStore.data.value,
        stats = state.statsStore.snapshot(),
    )

    suspend fun exportTo(file: File) = withContext(Dispatchers.IO) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(exportText())
        tmp.copyTo(file, overwrite = true)
        tmp.delete()
    }

    /** Восстанавливает копию. Возвращает число восстановленных разделов. */
    suspend fun importText(text: String): Int = withContext(Dispatchers.IO) {
        val backup = DesktopBackupCodec.decode(text)
        var count = 0
        val reader = backup.reader ?: backup.settings?.reader
        if (reader != null) {
            state.updateReader { current ->
                // Секреты не затираем, даже если в старой копии они были.
                reader.copy(
                    ttsApiKey = current.ttsApiKey,
                    deeplApiKey = current.deeplApiKey,
                    yandexApiKey = current.yandexApiKey,
                    yandexFolderId = current.yandexFolderId,
                    libreTranslateApiKey = current.libreTranslateApiKey,
                )
            }
            count++
        }
        if (backup.progress.isNotEmpty()) {
            state.progressStore.replaceAll(backup.progress)
            count++
        }
        backup.notes?.let { notes ->
            state.notesStore.replaceAll(notes)
            count++
        }
        backup.stats?.let { stats ->
            state.statsStore.replaceData(stats)
            count++
        }
        count
    }

    suspend fun importFrom(file: File): Int = withContext(Dispatchers.IO) {
        importText(file.readText())
    }
}
