package com.reader.app.desktop

import com.reader.app.data.Book
import com.reader.app.data.BookPosition
import com.reader.app.data.KosyncChecksum
import com.reader.app.data.KosyncClient
import com.reader.app.data.KosyncDocument
import com.reader.app.data.KosyncHttpException
import com.reader.app.data.KosyncProgress
import com.reader.app.data.KosyncSettings
import com.reader.app.data.kosyncProgressUpdatedAtMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

/** Что удалось узнать о прогрессе книги на сервере KOSync. */
sealed interface KosyncPull {
    data object NotConfigured : KosyncPull
    data object NoRemote : KosyncPull
    data class Remote(
        val position: BookPosition?,
        val percent: Float,
        val updatedAt: Long,
        val device: String?,
    ) : KosyncPull

    data class Failed(val message: String) : KosyncPull
}

/**
 * Синхронизация прогресса по протоколу KOReader (KOSync).
 *
 * Книга опознаётся частичным MD5 файла (как в KOReader), поэтому один и тот же
 * документ получает одинаковый идентификатор на всех устройствах. Строка
 * прогресса MurReader (`mr1:глава:абзац:смещение`) понимается только нашим
 * приложением; чужие строки (xpointer KOReader) заменяются процентом.
 */
class KosyncService(
    private val settingsStore: DesktopSettingsStore,
    private val library: DesktopLibrary,
    private val progressStore: DesktopProgressStore,
) {
    private val client = KosyncClient()
    private val documentCache = mutableMapOf<String, DocumentKey>()
    private val documentCacheLock = Any()
    private val pushMutex = Mutex()
    private val matchedDocuments = java.util.concurrent.ConcurrentHashMap<String, String>()

    private data class DocumentKey(
        val sourceFileName: String,
        val length: Long,
        val lastModified: Long,
        val checksum: KosyncChecksum,
        val ids: List<String>,
    )

    private val settings: KosyncSettings get() = settingsStore.current.kosync

    val configured: Boolean get() = settings.configured

    /** Проверка логина и пароля: возвращает имя пользователя с сервера. */
    suspend fun authorize(
        serverUrl: String,
        username: String,
        password: String,
        allowInsecureHttp: Boolean = false,
    ): String =
        withContext(Dispatchers.IO) {
            client.authorize(serverUrl, username, KosyncDocument.md5(password), allowInsecureHttp)
        }

    @Synchronized
    fun deviceId(): String {
        val existing = settingsStore.current.kosyncDeviceId
        if (existing.isNotBlank()) return existing
        val created = UUID.randomUUID().toString()
        settingsStore.update { it.copy(kosyncDeviceId = created) }
        return created
    }

    fun documentIds(book: Book): List<String> {
        val file = library.booksFile(book)
        if (!file.exists()) return emptyList()
        val checksum = settings.checksum
        if (book.contentHash.isNotBlank()) {
            synchronized(documentCacheLock) {
                documentCache[book.id]?.takeIf {
                    it.sourceFileName == book.contentHash && it.checksum == checksum
                }?.let { return it.ids }
            }
        }
        synchronized(documentCacheLock) {
            documentCache[book.id]?.takeIf {
                it.sourceFileName == book.sourceFileName &&
                    it.length == file.length() &&
                    it.lastModified == file.lastModified() &&
                    it.checksum == checksum
            }?.let { return it.ids }
        }
        val ids = KosyncDocument.documentIds(book, file, checksum)
        synchronized(documentCacheLock) {
            documentCache[book.id] = DocumentKey(
                book.contentHash.ifBlank { book.sourceFileName },
                file.length(),
                file.lastModified(),
                checksum,
                ids,
            )
        }
        return ids
    }

    /** Забирает прогресс с сервера, пробуя оба варианта хэша книги. */
    suspend fun pull(book: Book): KosyncPull = withContext(Dispatchers.IO) {
        val settings = settings
        if (!settings.configured || !settings.enabled) return@withContext KosyncPull.NotConfigured
        val ids = documentIds(book)
        if (ids.isEmpty()) return@withContext KosyncPull.Failed("Файл книги не найден")
        try {
            val found = ids.mapNotNull { document ->
                client.getProgress(
                    settings.serverUrl,
                    settings.username,
                    settings.userKey,
                    document,
                    settings.allowInsecureHttp,
                )
            }
            val remote = found.maxByOrNull { kosyncProgressUpdatedAtMs(it) ?: 0L }
                ?: return@withContext KosyncPull.NoRemote
            matchedDocuments[book.id] = remote.document
            KosyncPull.Remote(
                position = KosyncDocument.decodeProgress(remote.progress),
                percent = remote.percentage.coerceIn(0f, 1f),
                updatedAt = kosyncProgressUpdatedAtMs(remote) ?: 0L,
                device = remote.device,
            )
        } catch (e: Exception) {
            KosyncPull.Failed(e.message ?: "Нет связи с сервером синхронизации")
        }
    }

    /**
     * Отправляет позицию чтения на сервер. Запросы сериализованы, чтобы старая
     * не перезаписала новую. [updatedAt] — время действия пользователя, а не
     * отправки: иначе отложенная отправка получила бы свежую метку и перебила
     * более новую позицию с другого устройства.
     */
    suspend fun push(
        book: Book,
        position: BookPosition,
        percent: Float,
        updatedAt: Long = System.currentTimeMillis(),
    ): Result<Unit> =
        pushMutex.withLock {
            withContext(Dispatchers.IO) {
                val settings = settings
                if (!settings.configured || !settings.enabled) return@withContext Result.success(Unit)
                val ids = documentIds(book)
                val documents = matchedDocuments[book.id]?.takeIf { it in ids }?.let {
                    listOf(it) + ids.filterNot { candidate -> candidate == it }
                } ?: ids
                if (documents.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Файл книги не найден"))
                }
                val stamp = updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                runCatching {
                    var notFound: KosyncHttpException? = null
                    for (document in documents) {
                        try {
                            client.updateProgress(
                                serverUrl = settings.serverUrl,
                                username = settings.username,
                                userKey = settings.userKey,
                                document = document,
                                progress = KosyncDocument.encodeProgress(position, stamp),
                                percentage = percent.coerceIn(0f, 1f),
                                device = DEVICE_NAME,
                                deviceId = deviceId(),
                                allowInsecureHttp = settings.allowInsecureHttp,
                            )
                            matchedDocuments[book.id] = document
                            return@runCatching
                        } catch (e: KosyncHttpException) {
                            if (e.code != 404) throw e
                            notFound = e
                        }
                    }
                    throw notFound ?: IllegalStateException("Нет идентификатора книги")
                }
            }
        }

    /** Применяет удалённый прогресс к локальному хранилищу. */
    fun applyRemote(book: Book, remote: KosyncPull.Remote) {
        val position = remote.position ?: return
        progressStore.applyRemote(book.id, position, remote.percent, remote.updatedAt)
    }

    /** Свежее ли удалённое состояние локального. */
    fun remoteIsNewer(book: Book, remote: KosyncPull.Remote): Boolean {
        val local = progressStore.get(book.id) ?: return true
        return remote.updatedAt > local.updatedAt
    }

    private fun KosyncProgress.timestampOrZero(): Long = timestampMs ?: (timestamp?.let { it * 1000 } ?: 0L)

    companion object {
        const val DEVICE_NAME = "MurReader Desktop"
    }
}
