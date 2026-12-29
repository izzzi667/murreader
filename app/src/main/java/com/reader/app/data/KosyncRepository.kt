package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.reader.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.roundToInt

/** У книги не нашлось ни одного подходящего идентификатора для сервера. */
class KosyncNoDocumentException : IllegalStateException("Нет идентификатора книги")

/** Что делать с неотправленной позицией KOSync после очередной неудачи. */
internal enum class KosyncPushRetryDecision { Retry, Drop, Pause }

/**
 * Политика повторов: до [maxAttempts] пробуем снова; после — постоянные ошибки
 * (401/403/404, отсутствие идентификатора) отбрасываем, а временные приостанавливаем
 * до новой позиции или следующего запуска. Прочие исключения считаем временными,
 * чтобы новая ошибка выполнения не привела к тихой потере позиции.
 */
internal fun kosyncPushRetryDecision(
    error: Throwable?,
    attempts: Int,
    maxAttempts: Int = 3,
): KosyncPushRetryDecision {
    if (attempts < maxAttempts) return KosyncPushRetryDecision.Retry
    val permanent = when (error) {
        is KosyncHttpException -> error.code == 401 || error.code == 403 || error.code == 404
        is KosyncNoDocumentException -> true
        else -> false
    }
    return if (permanent) KosyncPushRetryDecision.Drop else KosyncPushRetryDecision.Pause
}

/** Элемент очереди отправки KOSync (живёт в памяти во время работы процесса). */
internal data class PendingPush(
    val book: Book,
    val position: BookPosition,
    val percentage: Float,
    val updatedAt: Long = System.currentTimeMillis(),
    val intervalMs: Long = 10_000L,
    /** Перед отправкой проверить, не появилась ли на сервере более свежая чужая позиция. */
    val checkRemote: Boolean = false,
)

/**
 * Состояние очереди KOSync: какие позиции ждут отправки и какие приостановлены.
 * Вынесено отдельно от корутин/Android, чтобы переходы состояний покрывались тестами.
 */
internal class KosyncPendingState {
    private val pending = mutableMapOf<String, PendingPush>()
    private val paused = mutableSetOf<String>()

    @Synchronized
    fun enqueue(item: PendingPush) {
        pending[item.book.id] = item
        paused.remove(item.book.id)
    }

    @Synchronized
    fun current(bookId: String): PendingPush? = pending[bookId]

    @Synchronized
    fun markSent(bookId: String, item: PendingPush) {
        if (pending[bookId] === item) pending.remove(bookId)
    }

    @Synchronized
    fun pause(bookId: String, item: PendingPush) {
        if (pending[bookId] === item) paused.add(bookId)
    }

    @Synchronized
    fun finishFailure(bookId: String, item: PendingPush, decision: KosyncPushRetryDecision) {
        if (pending[bookId] !== item) return
        when (decision) {
            KosyncPushRetryDecision.Drop -> pending.remove(bookId)
            KosyncPushRetryDecision.Pause -> paused.add(bookId)
            KosyncPushRetryDecision.Retry -> Unit
        }
    }

    @Synchronized
    fun suppress(bookId: String) {
        pending.remove(bookId)
        paused.remove(bookId)
    }

    @Synchronized
    fun shouldRestart(bookId: String): Boolean = pending[bookId] != null && bookId !in paused

    @Synchronized
    fun snapshot(): List<KosyncPendingPush> = pending.values.map { item ->
        KosyncPendingPush(
            bookId = item.book.id,
            chapterIndex = item.position.chapterIndex,
            paragraphIndex = item.position.paragraphIndex,
            offset = item.position.offset,
            percentage = item.percentage,
            updatedAt = item.updatedAt,
        )
    }

    /** Не затираем более свежую позицию, уже стоящую в памяти, при восстановлении. */
    @Synchronized
    fun shouldRestore(saved: KosyncPendingPush, queued: PendingPush?): Boolean =
        queued == null || queued.updatedAt < saved.updatedAt
}

/** Неотправленная позиция KOSync, переживающая перезапуск процесса. */
@Serializable
data class KosyncPendingPush(
    val bookId: String,
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val offset: Int = 0,
    val percentage: Float = 0f,
    val updatedAt: Long,
)

/** Настройки KOSync и идентификатор устройства в общем DataStore. */
class KosyncSettingsStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val vault = SecretVault(context.applicationContext, SecretVault.KOSYNC_PASSWORD_ALIAS)

    val settings: Flow<KosyncSettings> = context.readerDataStore.data
        .map { prefs ->
            SecretJson.decodeKosync(prefs[KEY_SETTINGS], vault::decrypt).first
        }
        .onStart { migrateLegacyPassword() }

    suspend fun save(settings: KosyncSettings) {
        val normalized = settings.copy(
            serverUrl = normalizeServerUrl(settings.serverUrl),
            username = settings.username.trim(),
        )
        context.readerDataStore.edit { prefs ->
            // Если пароль не удалось расшифровать, не затираем исходный шифротекст
            // пустым значением при сохранении остальных настроек.
            val preservePassword = if (normalized.passwordUnavailable && normalized.password.isEmpty()) {
                SecretJson.rawEncryptedKosyncPassword(prefs[KEY_SETTINGS])
            } else {
                null
            }
            val toStore = if (preservePassword != null) {
                normalized.copy(password = preservePassword)
            } else {
                normalized
            }
            prefs[KEY_SETTINGS] = SecretJson.encodeKosync(toStore, vault::encrypt)
        }
    }

    /** Переносит открытый пароль из старой записи в SecretVault. */
    private suspend fun migrateLegacyPassword() {
        val prefs = context.readerDataStore.data.first()
        val raw = prefs[KEY_SETTINGS] ?: return
        val (settings, legacy) = SecretJson.decodeKosync(raw, vault::decrypt)
        if (!legacy) return
        context.readerDataStore.edit { updated ->
            updated[KEY_SETTINGS] = SecretJson.encodeKosync(settings, vault::encrypt)
        }
    }

    /** Постоянный идентификатор устройства: сервер различает по нему источники прогресса. */
    suspend fun deviceId(): String {
        var result = ""
        context.readerDataStore.edit { prefs ->
            val existing = prefs[KEY_DEVICE_ID]?.takeIf { it.isNotBlank() }
            if (existing != null) {
                result = existing
            } else {
                val created = UUID.randomUUID().toString()
                prefs[KEY_DEVICE_ID] = created
                result = created
            }
        }
        return result
    }

    suspend fun loadPending(): List<KosyncPendingPush> {
        val raw = context.readerDataStore.data.first()[KEY_PENDING] ?: return emptyList()
        return runCatching { json.decodeFromString<List<KosyncPendingPush>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun savePending(items: List<KosyncPendingPush>) {
        context.readerDataStore.edit { prefs ->
            if (items.isEmpty()) prefs.remove(KEY_PENDING) else prefs[KEY_PENDING] = json.encodeToString(items)
        }
    }

    companion object {
        val KEY_SETTINGS = stringPreferencesKey("kosync_settings")
        val KEY_DEVICE_ID = stringPreferencesKey("kosync_device_id")
        val KEY_PENDING = stringPreferencesKey("kosync_pending_push")
    }
}

/**
 * Синхронизация прогресса с KOSync-сервером (протокол KOReader).
 *
 * Один экземпляр на процесс: отправка прогресса идёт в собственной области
 * корутин, поэтому последняя позиция успевает уйти, даже если читалка уже закрыта.
 */
class KosyncRepository private constructor(private val context: Context) {

    private val store = KosyncSettingsStore(context)
    private val client = KosyncClient()
    private val library = LibraryRepository.get(context)
    private val progressStore = SettingsStore(context)

    /** Собственная область: не зависит от ViewModel и живёт весь процесс. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val lock = Any()
    private val queue = KosyncPendingState()
    private val workers = mutableMapOf<String, Job>()
    private val persistMutex = Mutex()

    init {
        scope.launch {
            val current = runCatching { settings.first() }.getOrNull()
            if (current != null && current.configured && current.enabled) restorePending()
        }
    }

    /** Отправки с временем <= порога устарели: их перекрыла применённая чужая позиция. */
    private val suppressBefore = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Идентификатор, под которым сервер уже нашёл книгу: не перебираем варианты каждый раз. */
    private val matchedDocuments = java.util.concurrent.ConcurrentHashMap<String, String>()

    val settings: Flow<KosyncSettings> = store.settings

    suspend fun saveSettings(settings: KosyncSettings) {
        store.save(settings)
        if (settings.configured && settings.enabled) restorePending()
    }

    /** Быстрый переключатель синхронизации из читалки. */
    suspend fun setEnabled(enabled: Boolean) {
        val current = settings.first()
        store.save(current.copy(enabled = enabled))
        if (enabled && current.configured) restorePending()
    }

    /**
     * Отменяет фоновые отправки и ожидающие воркеры. Синглтон живёт весь процесс,
     * поэтому в приложении метод не вызывается; он нужен для явной остановки/тестов.
     */
    fun close() {
        synchronized(lock) {
            workers.values.forEach { it.cancel() }
            workers.clear()
        }
        scope.cancel()
    }

    /** Возвращает в память неотправленные позиции из прошлого запуска. */
    private fun restorePending() {
        scope.launch {
            val saved = runCatching { store.loadPending() }.getOrDefault(emptyList())
            if (saved.isEmpty()) return@launch
            val current = runCatching { settings.first() }.getOrNull() ?: return@launch
            if (!current.configured || !current.enabled) return@launch
            val books = runCatching { library.listBooks() }.getOrDefault(emptyList()).associateBy { it.id }
            saved.forEach { item ->
                val book = books[item.bookId] ?: return@forEach
                // Проверка и постановка в одной блокировке: иначе свежая позиция,
                // поставленная между ними, была бы перезаписана восстановленной.
                val restored = synchronized(lock) {
                    if (!queue.shouldRestore(item, queue.current(book.id))) return@synchronized false
                    queue.enqueue(
                        PendingPush(
                            book = book,
                            position = BookPosition(item.chapterIndex, item.paragraphIndex, item.offset),
                            percentage = item.percentage,
                            updatedAt = item.updatedAt,
                            intervalMs = PUSH_INTERVAL_MS,
                            checkRemote = false,
                        ),
                    )
                    if (workers[book.id] == null) startWorker(book.id)
                    true
                }
                if (restored) persistPending()
            }
        }
    }

    /** Сохраняет актуальную очередь на диск, чтобы она пережила закрытие процесса. */
    private fun persistPending() {
        scope.launch {
            persistMutex.withLock {
                val snapshot = queue.snapshot()
                runCatchingLogged("Kosync", "Не удалось сохранить очередь KOSync") {
                    store.savePending(snapshot)
                }
            }
        }
    }

    /** Проверяет адрес и учётные данные; возвращает имя пользователя с сервера. */
    suspend fun checkConnection(): String = checkConnection(settings.first())

    /** Проверяет переданные настройки, не сохраняя их в DataStore. */
    suspend fun checkConnection(settings: KosyncSettings): String = withContext(Dispatchers.IO) {
        val normalized = settings.copy(
            serverUrl = normalizeServerUrl(settings.serverUrl),
            username = settings.username.trim(),
        )
        require(normalized.configured) { context.getString(R.string.kosync_error_not_configured) }
        client.authorize(
            normalized.serverUrl,
            normalized.username,
            normalized.userKey,
            allowInsecureHttp = normalized.allowInsecureHttp,
        )
    }

    /** Идентификатор этого устройства в KOSync: по нему отличаем свои записи от чужих. */
    suspend fun ownDeviceId(): String = store.deviceId()

    /** Прогресс книги с сервера; null — синхронизация не настроена или записи нет. */
    suspend fun pull(book: Book): KosyncProgress? = withContext(Dispatchers.IO) {
        val current = settings.first()
        if (!current.configured) return@withContext null
        // У книги может быть несколько идентификаторов (KOReader и Grimmory):
        // берём самую свежую запись, а не первую найденную, иначе устаревшая
        // копия прогресса будет вечно перекрывать новую.
        val found = candidates(book, current).mapNotNull { document ->
            client.getProgress(
                serverUrl = current.serverUrl,
                username = current.username,
                userKey = current.userKey,
                document = document,
                allowInsecureHttp = current.allowInsecureHttp,
            )?.let { document to it }
        }
        val best = found.maxByOrNull { it.second.freshness() } ?: return@withContext null
        matchedDocuments[book.id] = best.first
        best.second
    }

    /**
     * Ставит прогресс в очередь на отправку. Запросы к серверу для одной книги
     * идут не чаще раза в [intervalMs], уходит всегда самая свежая позиция.
     */
    fun enqueuePush(
        book: Book,
        position: BookPosition,
        percentage: Float,
        updatedAt: Long = System.currentTimeMillis(),
        intervalMs: Long = PUSH_INTERVAL_MS,
        checkRemote: Boolean = false,
    ) {
        synchronized(lock) {
            queue.enqueue(PendingPush(book, position, percentage, updatedAt, intervalMs, checkRemote))
            if (workers[book.id] == null) startWorker(book.id)
        }
        persistPending()
    }

    /**
     * Убирает из очереди устаревшую отправку и запрещает отправки, поставленные
     * до [before]: после применения чужой позиции они не должны вернуть старую.
     */
    fun suppressPendingPush(bookId: String, before: Long = System.currentTimeMillis()) {
        suppressBefore.merge(bookId, before) { old, new -> maxOf(old, new) }
        synchronized(lock) { queue.suppress(bookId) }
        persistPending()
    }

    /** Запускает отправку книги; вызывается под [lock], чтобы не было двух работников. */
    private fun startWorker(bookId: String) {
        val job = scope.launch { drain(bookId) }
        workers[bookId] = job
        // Пока работник завершался, могла прийти новая позиция: тогда запускаем его снова.
        job.invokeOnCompletion {
            synchronized(lock) {
                if (workers[bookId] === job) workers.remove(bookId)
                if (queue.shouldRestart(bookId) && workers[bookId] == null) {
                    startWorker(bookId)
                }
            }
        }
    }

    private suspend fun drain(bookId: String) {
        var attemptItem: PendingPush? = null
        var attempts = 0
        while (true) {
            val item = queue.current(bookId) ?: return
            if (item !== attemptItem) {
                attemptItem = item
                attempts = 0
            }
            var error: Exception? = null
            var skipped = false
            val sent = try {
                val delivered = push(item, automatic = true)
                if (!delivered) skipped = true
                delivered
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e
                false
            }
            if (sent) {
                queue.markSent(bookId, item)
                persistPending()
                attemptItem = null
                attempts = 0
                delay(item.intervalMs)
                continue
            }
            if (skipped) {
                // Синхронизация не настроена/выключена: не теряем позицию, ждём
                // настройки или новой позиции (после настройки восстановится из DataStore).
                queue.pause(bookId, item)
                persistPending()
                return
            }
            // При ошибке оставляем самую свежую позицию и пробуем ещё несколько раз.
            // Постоянные ошибки (401/403/404, нет идентификатора) отбрасываем, а для
            // временных после серии попыток останавливаемся до новой позиции/запуска.
            if (queue.current(bookId) !== item) {
                attemptItem = null
                continue
            }
            attempts++
            when (val decision = kosyncPushRetryDecision(error, attempts, MAX_PUSH_ATTEMPTS)) {
                KosyncPushRetryDecision.Retry -> delay(RETRY_DELAY_MS * attempts)
                KosyncPushRetryDecision.Drop, KosyncPushRetryDecision.Pause -> {
                    queue.finishFailure(bookId, item, decision)
                    persistPending()
                    return
                }
            }
        }
    }

    /** Принудительная отправка позиции: выполняется сразу, даже если синхронизация выключена. */
    suspend fun pushNow(
        book: Book,
        position: BookPosition,
        percentage: Float,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        withContext(Dispatchers.IO) {
            push(PendingPush(book, position, percentage, updatedAt), automatic = false)
        }
    }

    /** Итог ручной синхронизации прогресса всех книг из библиотеки. */
    data class LibrarySyncResult(
        val pushed: Int = 0,
        val pulled: Int = 0,
        val failed: Int = 0,
    )

    /**
     * Ручная синхронизация прогресса всех книг с KOSync: отправляет более свежие
     * локальные позиции и применяет более свежие серверные.
     */
    suspend fun syncAllBooks(): LibrarySyncResult = withContext(Dispatchers.IO) {
        val current = settings.first()
        if (!current.configured) return@withContext LibrarySyncResult()
        val books = library.listBooks()
        val local = progressStore.localProgressSnapshot()
        var pushed = 0
        var pulled = 0
        var failed = 0
        books.forEach { book ->
            try {
                val localItem = local[book.id]
                val localPos = localItem?.scrollPosition ?: localItem?.pagePosition
                val localPercent = localItem?.percent ?: 0f
                val localTime = localItem?.updatedAt ?: 0L
                val remote = pull(book)
                if (remote == null) {
                    if (localPos != null) {
                        pushNow(book, localPos, localPercent, localTime.takeIf { it > 0L } ?: System.currentTimeMillis())
                        pushed++
                    }
                    return@forEach
                }
                val remotePos = KosyncDocument.decodeProgress(remote.progress)
                if (remotePos == null) {
                    if (localPos != null) {
                        pushNow(book, localPos, localPercent, localTime.takeIf { it > 0L } ?: System.currentTimeMillis())
                        pushed++
                    }
                    return@forEach
                }
                val differs = kosyncProgressDiffers(remotePos, remote.percentage, localPos, localPercent)
                if (!differs) return@forEach
                if (kosyncRemoteIsNewer(remote, localTime, localPercent)) {
                    val remoteTime = kosyncProgressUpdatedAtMs(remote) ?: System.currentTimeMillis()
                    val updateScroll = localItem == null || localItem.scrollPosition != null
                    val updatePage = localItem?.pagePosition != null
                    val applied = progressStore.saveSyncedProgress(
                        bookId = book.id,
                        scrollPosition = if (updateScroll) remotePos else null,
                        pagePosition = if (updatePage) remotePos else null,
                        percent = remote.percentage,
                        updatedAt = remoteTime,
                    )
                    if (applied) pulled++
                } else if (localPos != null) {
                    pushNow(book, localPos, localPercent, localTime.takeIf { it > 0L } ?: System.currentTimeMillis())
                    pushed++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed++
            }
        }
        LibrarySyncResult(pushed, pulled, failed)
    }

    /** Возвращает true, если попытка отправки выполнена; false — отправка пропущена. */
    private suspend fun push(item: PendingPush, automatic: Boolean): Boolean {
        val current = settings.first()
        // Ручной pushNow без настроек просто ничего не делает (как раньше),
        // автоматическая очередь приостанавливается и сохраняет позицию.
        if (!current.configured) return !automatic
        if (automatic && !current.enabled) return false
        if (automatic) {
            val blocked = suppressBefore[item.book.id] ?: 0L
            if (item.updatedAt < blocked) return true
            // В ускоренном режиме перед отправкой проверяем, не ушло ли другое
            // устройство дальше: иначе старую позицию можно перезаписать поверх новой.
            if (item.checkRemote) {
                val ownId = store.deviceId()
                val remote = runCatching { pull(item.book) }.getOrNull()
                if (remote != null && remote.deviceId != ownId) {
                    val remoteTime = kosyncProgressUpdatedAtMs(remote)
                    if (remoteTime != null && remoteTime > item.updatedAt) {
                        val remotePosition = KosyncDocument.decodeProgress(remote.progress)
                        if (remotePosition != null &&
                            kosyncProgressDiffers(remotePosition, remote.percentage, item.position, item.percentage)
                        ) {
                            // Отложенная запоздалая позиция не должна перезаписать более
                            // свежую чужую. fastSyncTick отдельно отправляет новое явное
                            // действие пользователя с новым временем этого действия.
                            suppressPendingPush(item.book.id, remoteTime)
                            return true
                        }
                    }
                }
            }
        }
        var notFound: KosyncHttpException? = null
        for (document in candidates(item.book, current)) {
            try {
                client.updateProgress(
                    serverUrl = current.serverUrl,
                    username = current.username,
                    userKey = current.userKey,
                    document = document,
                    progress = KosyncDocument.encodeProgress(item.position, item.updatedAt),
                    percentage = roundPercent(item.percentage),
                    device = DEVICE_NAME,
                    deviceId = store.deviceId(),
                    allowInsecureHttp = current.allowInsecureHttp,
                )
                matchedDocuments[item.book.id] = document
                return true
            } catch (e: KosyncHttpException) {
                // 404 — сервер не знает этот вариант хэша: пробуем следующий.
                if (e.code != 404) throw e
                notFound = e
            }
        }
        throw notFound ?: KosyncNoDocumentException()
    }

    /** Варианты идентификатора книги: сначала уже известный серверу, потом остальные. */
    private fun candidates(book: Book, settings: KosyncSettings): List<String> {
        val ids = KosyncDocument.documentIds(book, library.booksFile(book), settings.checksum)
        val known = matchedDocuments[book.id]?.takeIf { it in ids }
        return if (known == null) ids else listOf(known) + ids.filter { it != known }
    }

    private fun roundPercent(value: Float): Float =
        (value.coerceIn(0f, 1f) * 10_000).roundToInt() / 10_000f

    companion object {
        private const val DEVICE_NAME = "MurReader"
        private const val PUSH_INTERVAL_MS = 10_000L
        private const val RETRY_DELAY_MS = 5_000L
        private const val MAX_PUSH_ATTEMPTS = 3

        @Volatile
        private var shared: KosyncRepository? = null

        // Синглтон живёт весь процесс (прогресс должен успеть уйти после закрытия читалки),
        // поэтому его scope намеренно не отменяется вместе с ViewModel/активностью.
        fun get(context: Context): KosyncRepository =
            shared ?: synchronized(this) {
                shared ?: KosyncRepository(context.applicationContext).also { shared = it }
            }
    }
}
