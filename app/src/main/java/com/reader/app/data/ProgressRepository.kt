package com.reader.app.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId

/**
 * Абстракция хранилища прогресса. Сейчас реализация только локальная
 * ([LocalProgressStore]); позже сюда можно подставить синхронизацию с сервером,
 * не меняя UI и правила подсчёта достижений.
 */
interface ProgressStore {
    suspend fun load(): ProgressData
    suspend fun save(data: ProgressData)
}

/**
 * Локальное хранилище статистики: `files/stats/activity.json` с резервной копией
 * `.bak` и атомарной записью (временный файл + переименование).
 */
class LocalProgressStore(private val dir: File) : ProgressStore {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, "stats"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun file() = File(dir, FILE_NAME)
    private fun backupFile() = File(dir, BACKUP_NAME)

    override suspend fun load(): ProgressData = withContext(Dispatchers.IO) {
        read(file()) ?: read(backupFile()) ?: ProgressData()
    }

    private fun read(target: File): ProgressData? {
        if (!target.isFile) return null
        return runCatchingLogged("ProgressStore", "Не удалось прочитать ${target.name}") {
            json.decodeFromString<ProgressData>(target.readText())
        }.getOrNull()
    }

    override suspend fun save(data: ProgressData) = withContext(Dispatchers.IO) {
        if (!dir.exists()) dir.mkdirs()
        val target = file()
        val text = json.encodeToString(data)
        // Резервную копию обновляем только из читаемого основного файла:
        // повреждённый файл не должен затирать последнюю хорошую версию.
        if (target.isFile && read(target) != null) {
            runCatchingLogged("ProgressStore", "Не удалось обновить резервную копию статистики") {
                AtomicFiles.writeBytes(backupFile(), target.readBytes())
            }
        }
        AtomicFiles.writeText(target, text)
    }

    companion object {
        const val FILE_NAME = "activity.json"
        const val BACKUP_NAME = "activity.json.bak"
    }
}

/**
 * Сбор и хранение статистики активности. Всё локально: время чтения (пока экран
 * читалки активен и есть взаимодействие), прослушивание озвучки, время в приложении
 * на переднем плане, разовые события и достижения.
 *
 * Сбор идёт сразу с первого запуска, независимо от того, включён ли показ блока.
 */
class ReadingStatsRepository private constructor(
    private val store: ProgressStore,
    private val clock: () -> Long,
    private val monoClock: () -> Long,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _data = MutableStateFlow(ProgressData())
    val data: StateFlow<ProgressData> = _data.asStateFlow()

    /** Очередь новых достижений для показа уведомления; забирается через [consumeUnlock]. */
    private val _recentUnlocks = MutableStateFlow<List<String>>(emptyList())
    val recentUnlocks: StateFlow<List<String>> = _recentUnlocks.asStateFlow()

    private data class ReadingSession(val bookId: String, val author: String?, val format: String)

    /** Последнее взаимодействие с читалкой: по нему считается «заснувшая» сессия. */
    @Volatile
    private var lastInteractionMono = 0L

    private var session: ReadingSession? = null
    private var sessionPaused = false
    private var foreground = false
    private var listening = false
    private var listeningBookId = ""
    private var lastTickMono = monoClock()
    private var pendingReadMs = 0L
    private var pendingListenMs = 0L
    private var pendingAppMs = 0L
    private var loaded = false

    init {
        scope.launch {
            mutex.withLock { ensureLoadedLocked() }
        }
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                mutex.withLock { flushTimeLocked() }
            }
        }
    }

    /**
     * Останавливает фоновый тик и запись статистики. Нужен тестам и явному
     * завершению владельца; синглтон [get] живёт весь процесс и не закрывается.
     */
    fun close() {
        scope.cancel()
    }

    // ---------- Чтение ----------

    fun beginReading(book: Book) {
        scope.launch {
            mutex.withLock {
                flushTimeLocked()
                session = ReadingSession(book.id, book.author, book.format.name)
                sessionPaused = false
                lastInteractionMono = monoClock()
            }
        }
    }

    /** Любое действие в читалке (перелистывание, прокрутка): сессия считается активной. */
    fun touchReading() {
        lastInteractionMono = monoClock()
    }

    fun pauseReading(bookId: String) {
        scope.launch {
            mutex.withLock {
                if (session?.bookId != bookId) return@withLock
                flushTimeLocked()
                sessionPaused = true
            }
        }
    }

    fun resumeReading(bookId: String) {
        scope.launch {
            mutex.withLock {
                if (session?.bookId != bookId) return@withLock
                flushTimeLocked()
                sessionPaused = false
                lastInteractionMono = monoClock()
            }
        }
    }

    fun endReading(bookId: String) {
        scope.launch {
            mutex.withLock {
                if (session?.bookId != bookId) return@withLock
                flushTimeLocked()
                session = null
                sessionPaused = false
            }
        }
    }

    // ---------- Время в приложении и озвучка ----------

    fun onAppForeground() {
        scope.launch {
            mutex.withLock {
                flushTimeLocked()
                foreground = true
            }
        }
    }

    fun onAppBackground() {
        scope.launch {
            mutex.withLock {
                flushTimeLocked()
                foreground = false
            }
        }
    }

    fun setListening(playing: Boolean, bookId: String) {
        scope.launch {
            mutex.withLock {
                val targetBookId = if (playing) bookId else ""
                // Смена книги во время озвучки тоже должна переключить счётчик.
                if (listening == playing && listeningBookId == targetBookId) return@withLock
                flushTimeLocked()
                listening = playing
                listeningBookId = targetBookId
            }
        }
    }

    // ---------- События и достижения ----------

    fun recordFeature(feature: ProgressFeature) {
        scope.launch {
            mutex.withLock {
                if (feature.key in _data.value.counters.features) return@withLock
                flushTimeLocked()
                mutateLocked { data ->
                    data.copy(
                        counters = data.counters.copy(
                            features = data.counters.features + feature.key,
                        ),
                    )
                }
            }
        }
    }

    fun recordBookFinished(book: Book) {
        scope.launch {
            mutex.withLock {
                if (book.id in _data.value.counters.finishedBooks) return@withLock
                flushTimeLocked()
                mutateLocked { data ->
                    val counters = data.counters
                    val author = book.author?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                    counters.let { current ->
                        data.copy(
                            counters = current.copy(
                                finishedBooks = current.finishedBooks + book.id,
                                readBooks = current.readBooks + book.id,
                                formats = current.formats + book.format.name,
                                authors = if (author != null) current.authors + author else current.authors,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun recordProgress(book: Book?, percent: Float) {
        if (book != null && percent >= FINISHED_THRESHOLD &&
            book.id !in _data.value.counters.finishedBooks
        ) {
            recordBookFinished(book)
        }
    }

    fun consumeUnlock(id: String) {
        _recentUnlocks.update { it.filterNot { queued -> queued == id } }
    }

    /** Снимок истории (с дозаписью накопленных секунд): для резервной копии. */
    suspend fun snapshot(): ProgressData = mutex.withLock {
        ensureLoadedLocked()
        flushTimeLocked()
        _data.value
    }

    /**
     * Сливает статистику с других устройств и возвращает актуальный снимок.
     * Накопленные секунды сначала дозаписываются, а достижения, ставшие возможными
     * по общим данным, открываются тем же правилом, что и при обычной записи.
     */
    suspend fun mergeData(remotes: List<ProgressData>): ProgressData = mutex.withLock {
        ensureLoadedLocked()
        flushTimeLocked()
        val merged = SyncMerge.mergeProgressData(_data.value, remotes)
        val prepared = unlockDueLocked(merged)
        if (prepared != _data.value) {
            _data.value = prepared
            store.save(prepared)
        }
        prepared
    }

    /** Заменяет историю данными из резервной копии. */
    suspend fun replaceData(data: ProgressData) = mutex.withLock {
        pendingReadMs = 0
        pendingListenMs = 0
        pendingAppMs = 0
        lastTickMono = monoClock()
        loaded = true
        val prepared = unlockDueLocked(data)
        _data.value = prepared
        store.save(prepared)
        _recentUnlocks.value = emptyList()
    }

    fun resetAll() {
        scope.launch {
            mutex.withLock {
                pendingReadMs = 0
                pendingListenMs = 0
                pendingAppMs = 0
                lastTickMono = monoClock()
                // Время сброса не даёт другому устройству вернуть старую статистику при синхронизации.
                val fresh = ProgressData(resetAt = clock())
                loaded = true
                _data.value = fresh
                store.save(fresh)
                _recentUnlocks.value = emptyList()
            }
        }
    }

    // ---------- Внутреннее ----------

    /** Загружает историю с диска один раз; вызывается под Mutex. */
    private suspend fun ensureLoadedLocked() {
        if (loaded) return
        // Загрузка под тем же Mutex: ни одно событие не потеряется до восстановления истории.
        val loadedData = store.load()
        val prepared = unlockDueLocked(loadedData)
        loaded = true
        _data.value = prepared
        if (prepared != loadedData) store.save(prepared)
    }

    private fun todayDate(): java.time.LocalDate =
        Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun unlockDueLocked(data: ProgressData): ProgressData {
        val due = Gamification.newlyUnlocked(data, todayDate())
        if (due.isEmpty()) return data
        val now = clock()
        _recentUnlocks.update { it + due }
        return data.copy(unlocked = data.unlocked + due.associateWith { now })
    }

    private suspend fun mutateLocked(transform: (ProgressData) -> ProgressData) {
        val current = _data.value
        val updated = transform(current)
        val withUnlocks = unlockDueLocked(updated)
        if (withUnlocks != current) {
            _data.value = withUnlocks
            store.save(withUnlocks)
        }
    }

    private suspend fun flushTimeLocked() {
        val nowMono = monoClock()
        val deltaMs = (nowMono - lastTickMono).coerceIn(0L, MAX_TICK_MS)
        lastTickMono = nowMono
        if (deltaMs > 0L) {
            val activeSession = session
            // Пока идёт озвучка, время засчитывается как прослушивание, а не как чтение:
            // иначе одна и та же минута удвоила бы интенсивность heatmap.
            val readingActive = activeSession != null && !sessionPaused && !listening &&
                nowMono - lastInteractionMono <= IDLE_TIMEOUT_MS
            if (readingActive) pendingReadMs += deltaMs
            if (listening) pendingListenMs += deltaMs
            if (foreground) pendingAppMs += deltaMs
        }
        val readSec = pendingReadMs / 1000L
        val listenSec = pendingListenMs / 1000L
        val appSec = pendingAppMs / 1000L
        if (readSec == 0L && listenSec == 0L && appSec == 0L) return
        pendingReadMs %= 1000L
        pendingListenMs %= 1000L
        pendingAppMs %= 1000L
        val nowMs = clock()
        val zoned = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
        val dateKey = zoned.toLocalDate().toString()
        val hour = zoned.hour
        val night = (hour >= 23 || hour < 4) && (readSec > 0L || listenSec > 0L)
        val morning = (hour in 4..6) && (readSec > 0L || listenSec > 0L)
        val activeSession = session
        mutateLocked { data ->
            val day = data.days[dateKey] ?: DayStats()
            val addedBooks = buildSet {
                addAll(day.books)
                if (readSec > 0L && activeSession != null) add(activeSession.bookId)
                if (listenSec > 0L && listeningBookId.isNotBlank()) add(listeningBookId)
            }
            val updatedDay = day.copy(
                readSeconds = day.readSeconds + readSec,
                listenSeconds = day.listenSeconds + listenSec,
                appSeconds = day.appSeconds + appSec,
                books = addedBooks,
                night = day.night || night,
                morning = day.morning || morning,
            )
            var counters = data.counters
            if (readSec > 0L && activeSession != null) {
                val author = activeSession.author?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                counters = counters.copy(
                    readBooks = counters.readBooks + activeSession.bookId,
                    formats = counters.formats + activeSession.format,
                    authors = if (author != null) counters.authors + author else counters.authors,
                )
            }
            data.copy(days = data.days + (dateKey to updatedDay), counters = counters)
        }
    }

    companion object {
        private const val TICK_MS = 10_000L
        private const val MAX_TICK_MS = 60_000L
        private const val IDLE_TIMEOUT_MS = 5 * 60 * 1000L
        private const val FINISHED_THRESHOLD = 0.995f

        @Volatile
        private var instance: ReadingStatsRepository? = null

        // Синглтон живёт весь процесс: его scope не отменяется при закрытии экранов,
        // иначе статистика и таймер сна перестали бы работать после возврата в приложение.
        fun get(context: Context): ReadingStatsRepository =
            instance ?: synchronized(this) {
                instance ?: ReadingStatsRepository(
                    store = LocalProgressStore(context.applicationContext),
                    clock = { System.currentTimeMillis() },
                    monoClock = { SystemClock.elapsedRealtime() },
                ).also { instance = it }
            }
    }
}
