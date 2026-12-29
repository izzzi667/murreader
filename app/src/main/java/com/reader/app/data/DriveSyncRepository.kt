package com.reader.app.data

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/** Этап полной синхронизации: показывается в настройках. */
enum class DriveSyncStage { Listing, Library, Settings, Progress, Stats, Notes }

/** Почему синхронизация не удалась: экран сам подбирает текст ошибки. */
enum class DriveSyncFailure {
    NotConnected,
    AuthRequired,
    PasswordRequired,
    BadPassword,
    Network,
    /** Синхронизация запрещена в мобильной сети, разрешена только по Wi‑Fi. */
    WifiOnly,
    Server,
    Config,
}

/** Состояние синхронизации с Google Drive. */
sealed interface DriveSyncStatus {
    data object Idle : DriveSyncStatus
    data class Running(val stage: DriveSyncStage) : DriveSyncStatus
    data class Success(val at: Long) : DriveSyncStatus
    data class Error(val failure: DriveSyncFailure, val detail: String? = null) : DriveSyncStatus
}

/** Итог подключения Google-аккаунта: подключено или нужно показать окно согласия. */
sealed interface DriveConnectResult {
    data object Connected : DriveConnectResult
    data class Resolution(val pendingIntent: android.app.PendingIntent) : DriveConnectResult
    data class Failed(val failure: DriveSyncFailure, val detail: String? = null) : DriveConnectResult
}

/**
 * Синхронизация с Google Drive через скрытую папку приложения (appDataFolder).
 *
 * Каждое устройство пишет собственные снапшоты `murreader.<категория>.<device>.json`,
 * а файлы книг, обложек, фотоцитат и фонов лежат отдельными content-addressed
 * файлами `murreader.<тип>.<sha256>`. При слиянии:
 *  - библиотека, закладки, цитаты и фотоцитаты — union по id с LWW по updatedAt и
 *    надгробиями удалений;
 *  - настройки — трёхсторонний merge с базой последней синхронизации;
 *  - прогресс — per-device снапшот, при выборе берётся самая свежая запись по
 *    времени, а книги сопоставляются по id и KOSync-совместимым MD5 документов;
 *  - статистика и достижения — максимум по дням, union открытых достижений
 *    и счётчиков, сброс статистики передаётся отметкой resetAt.
 *
 * Прогресс дополнительно отправляется в фоне не чаще раза в 10 секунд (как KOSync)
 * и подтягивается при открытии книги, чтобы чтение на разных устройствах
 * продолжалось быстро, без ручной полной синхронизации.
 */
class DriveSyncRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val store = DriveSyncSettingsStore(appContext)
    private val client = DriveClient(
        cacheDir = File(appContext.cacheDir, "drive_sync").apply { mkdirs() },
    )
    private val library = LibraryRepository.get(appContext)
    private val annotations = AnnotationsStore(appContext)
    private val quoteCards = QuoteCardsStore(appContext)
    private val tombstones = SyncTombstoneStore(appContext)
    private val settingsStore = SettingsStore(appContext)
    private val stats = ReadingStatsRepository.get(appContext)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val tmpDir: File = File(appContext.cacheDir, "drive_sync_tmp").apply { mkdirs() }

    val settings: Flow<DriveSyncSettings> = store.settings

    private val _status = MutableStateFlow<DriveSyncStatus>(DriveSyncStatus.Idle)
    val status: StateFlow<DriveSyncStatus> = _status.asStateFlow()

    private val syncMutex = Mutex()
    private val progressMutex = Mutex()
    private val progressCache = ConcurrentHashMap<String, CachedProgress>()
    private val syncFailures = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
    @Volatile
    private var inFullSync = false
    @Volatile
    private var reencryptAssets = false

    private data class DocumentKey(
        val sourceFileName: String,
        val length: Long,
        val modifiedAt: Long,
        val contentHash: String,
    )

    /**
     * Идентификаторы книг для KOSync-совместимого сопоставления. Частичный MD5
     * читает файл, поэтому при быстрой отправке прогресса он кэшируется по id
     * книги и отпечатку файла, а не пересчитывается каждые несколько секунд.
     */
    private val documentCache = ConcurrentHashMap<String, Pair<DocumentKey, List<String>>>()

    // ---------- Подключение Google ----------

    suspend fun connect(): DriveConnectResult = withContext(Dispatchers.IO) {
        try {
            when (val outcome = DriveAuthManager.authorize(appContext)) {
                is DriveAuthOutcome.Token -> {
                    val updated = store.updateAndGet { it.copy(connected = true) }
                    DriveSyncScheduler.apply(appContext, updated)
                    DriveConnectResult.Connected
                }
                is DriveAuthOutcome.Resolution -> DriveConnectResult.Resolution(outcome.pendingIntent)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = failureOf(e)
            DriveConnectResult.Failed(error.failure, error.detail)
        }
    }

    suspend fun completeConnect(data: Intent?): Boolean = withContext(Dispatchers.IO) {
        val token = DriveAuthManager.completeAuthorization(appContext, data)
        if (token != null) {
            val updated = store.updateAndGet { it.copy(connected = true) }
            DriveSyncScheduler.apply(appContext, updated)
            _status.value = DriveSyncStatus.Idle
            true
        } else {
            false
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        DriveAuthManager.clearToken()
        progressCache.clear()
        documentCache.clear()
        store.clearFileIds()
        val updated = store.updateAndGet { it.copy(connected = false) }
        DriveSyncScheduler.apply(appContext, updated)
        _status.value = DriveSyncStatus.Idle
    }

    // ---------- Настройки ----------

    suspend fun saveSettings(settings: DriveSyncSettings, password: String?): DriveSyncSettings {
        val saved = store.save(settings, password)
        // Расшифрованные снапшоты в памяти привязаны к старому паролю.
        if (password != null) progressCache.clear()
        DriveSyncScheduler.apply(appContext, saved)
        return saved
    }

    // ---------- Полная синхронизация ----------

    /**
     * Запускает полную синхронизацию. [manual] == true — запуск пользователем:
     * запрет мобильной сети показывается ошибкой, фоновая попытка просто пропускается.
     */
    suspend fun syncNow(manual: Boolean = true): Boolean {
        val settings = store.settings.first()
        // Конфигурационные отказы — не повод для бесконечного retry воркера:
        // возвращаем true (запуск обработан) и для фонового запуска сбрасываем статус.
        fun refuse(failure: DriveSyncFailure, detail: String? = null): Boolean {
            _status.value = if (manual) {
                DriveSyncStatus.Error(failure, detail)
            } else {
                DriveSyncStatus.Idle
            }
            return true
        }
        if (!settings.enabled) {
            return refuse(DriveSyncFailure.Config, "Синхронизация выключена")
        }
        if (!settings.syncLibrary && !settings.syncSettings && !settings.syncProgress &&
            !settings.syncStats && !settings.syncNotes
        ) {
            return refuse(DriveSyncFailure.Config, "Не выбрано, что синхронизировать")
        }
        if (!settings.connected) {
            return refuse(DriveSyncFailure.NotConnected)
        }
        if (DriveNetworkGate.isWifiOnlyBlocked(appContext, settings)) {
            return refuse(DriveSyncFailure.WifiOnly)
        }
        // Параллельный запуск (кнопка + расписание) не должен ставить вторую
        // синхронизацию в очередь: она повторила бы ту же работу сразу после первой.
        if (!syncMutex.tryLock()) return false
        try {
            // После отмены прошлой синхронизации статус мог остаться Running: он не должен
            // навсегда блокировать новые запуски.
            if (_status.value is DriveSyncStatus.Running) _status.value = DriveSyncStatus.Idle
            try {
                withContext(Dispatchers.IO) {
                    withSilentAuth { runFullSync() }
                }
            } catch (e: CancellationException) {
                _status.value = DriveSyncStatus.Idle
                throw e
            } catch (e: Exception) {
                val error = failureOf(e)
                _status.value = DriveSyncStatus.Error(error.failure, error.detail)
            }
            return true
        } finally {
            inFullSync = false
            syncMutex.unlock()
        }
    }

    private suspend fun runFullSync() {
        val settings = store.settings.first()
        val password = store.password()
        if (settings.syncSettings && settings.syncCredentials && password.isNullOrEmpty()) {
            throw DriveSyncConfigException("Для синхронизации ключей и паролей задайте пароль шифрования")
        }
        val deviceId = store.deviceId()
        ensureToken()
        syncFailures.clear()
        inFullSync = true
        reencryptAssets = store.reencryptPending()
        _status.value = DriveSyncStatus.Running(DriveSyncStage.Listing)
        val files = client.listFiles().associateBy { it.name }.toMutableMap()
        // Каждая категория независима: ошибка расшифровки одного чужого снапшота
        // не должна отменять остальные категории. Ошибки копим и показываем в конце.
        suspend fun category(stage: DriveSyncStage, block: suspend () -> Unit) {
            _status.value = DriveSyncStatus.Running(stage)
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncFailures += e
            }
        }
        if (settings.syncLibrary) {
            category(DriveSyncStage.Library) { syncLibrary(password, deviceId, files) }
        }
        if (settings.syncSettings) {
            category(DriveSyncStage.Settings) { syncSettings(settings, password, deviceId, files) }
        }
        if (settings.syncProgress) {
            category(DriveSyncStage.Progress) { syncProgressFull(password, deviceId, files) }
        }
        if (settings.syncStats) {
            category(DriveSyncStage.Stats) { syncStats(password, deviceId, files) }
        }
        if (settings.syncNotes) {
            category(DriveSyncStage.Notes) { syncNotes(password, deviceId, files) }
        }
        inFullSync = false
        val now = System.currentTimeMillis()
        store.update { it.copy(lastSyncAt = now) }
        val firstFailure = syncFailures.firstOrNull()
        if (firstFailure != null) {
            val base = failureOf(firstFailure)
            _status.value = DriveSyncStatus.Error(
                failure = base.failure,
                detail = if (syncFailures.size > 1) {
                    "Не удалось прочитать файлов: ${syncFailures.size}"
                } else {
                    base.detail
                },
            )
        } else {
            // Сбрасываем флаг перешифровки после успешного прохождения включённых
            // категорий с ассетами, иначе он не давал бы покоя при каждой синхронизации.
            if (reencryptAssets && (settings.syncLibrary || settings.syncNotes)) {
                store.clearReencryptPending()
            }
            reencryptAssets = false
            _status.value = DriveSyncStatus.Success(now)
        }
    }

    // ---------- Библиотека ----------

    private suspend fun syncLibrary(
        password: String?,
        deviceId: String,
        files: MutableMap<String, DriveSyncFile>,
    ) {
        val localRaw = library.listBooks()
        val localBooks = localRaw.map { book ->
            val file = library.booksFile(book)
            val hash = if (file.exists()) {
                if (book.contentHash.isNotEmpty()) {
                    book.contentHash
                } else {
                    DriveSyncCrypto.sha256Hex(file).also { library.setContentHash(book.id, it) }
                }
            } else {
                ""
            }
            if (book.contentHash == hash) book else book.copy(contentHash = hash)
        }
        val localById = localBooks.associateBy { it.id }
        val localAssetFiles = mutableMapOf<String, File>()
        val localCoverHashes = mutableMapOf<String, String>()
        localBooks.forEach { book ->
            val cover = library.coverFile(book)
            if (cover != null && cover.exists()) {
                val hash = DriveSyncCrypto.sha256Hex(cover)
                localCoverHashes[book.id] = hash
            }
        }

        val remoteSnapshots = mutableListOf<LibrarySnapshot>()
        val ownName = ownName("library", deviceId)
        files.keys.filter { it.startsWith(PREFIX_LIBRARY) && it.endsWith(".json") && it != ownName }.sorted().forEach { name ->
            val file = files[name] ?: return@forEach
            val data = decryptRemoteJsonSafe(file.id, password, KIND_LIBRARY) ?: return@forEach
            try {
                remoteSnapshots += decodeSnapshot<LibrarySnapshot>(data.payload, "библиотека")
            } catch (e: Exception) {
                syncFailures += e
            }
        }

        val remoteTombstones = remoteSnapshots.flatMap { it.tombstones }
        val mergedTombstones = tombstones.merge(remoteTombstones)
        val mergedBooks = SyncMerge.mergeBooks(
            local = localBooks,
            remotes = remoteSnapshots.map { it.books },
            tombstones = mergedTombstones,
        )
            // Записи из чужих снапшотов не должны давать путям выйти из каталогов.
            .filter { isSafeSyncId(it.id) }
            .map { book ->
                book.copy(
                    fileName = safeSyncFileName(book.fileName, "${book.id}.bin"),
                    coverFileName = book.coverFileName?.let {
                        safeSyncFileName(it, "${book.id}.img")
                    },
                )
            }
        // Хэши файлов и обложек выбираются из снапшота с самой свежей записью книги,
        // а не из произвольного файла: иначе можно скачать старую обложку.
        val remoteContentHashes = mutableMapOf<String, Pair<String, Long>>()
        val remoteCoverHashes = mutableMapOf<String, Pair<String, Long>>()
        remoteSnapshots.forEach { snapshot ->
            val bookTimes = snapshot.books.associate { it.id to maxOf(it.updatedAt, it.addedAt) }
            snapshot.books.forEach { book ->
                if (book.contentHash.isNotEmpty()) {
                    val time = bookTimes[book.id] ?: 0L
                    val old = remoteContentHashes[book.id]
                    if (old == null || time >= old.second) {
                        remoteContentHashes[book.id] = book.contentHash to time
                    }
                }
            }
            snapshot.assetHashes.forEach { (key, hash) ->
                if (key.startsWith("cover:")) {
                    val id = key.removePrefix("cover:")
                    val time = bookTimes[id] ?: 0L
                    val old = remoteCoverHashes[id]
                    if (old == null || time >= old.second) {
                        remoteCoverHashes[id] = hash to time
                    }
                }
            }
        }

        val finalIds = mergedBooks.map { it.id }.toSet()
        val removedIds = localById.keys - finalIds
        val finalBooks = mutableListOf<Book>()
        val finalCoverHashes = mutableMapOf<String, String>()
        mergedBooks.forEach { original ->
            var book = original
            val localBook = localById[book.id]
            // Локальный файл мог пропасть: даже если локальная запись «новее»,
            // берём хэш чужой копии и скачиваем книгу заново.
            if (book.contentHash.isEmpty()) {
                remoteContentHashes[book.id]?.let { book = book.copy(contentHash = it.first) }
            }
            val expectedHash = book.contentHash
            if (expectedHash.isNotEmpty()) {
                val target = library.booksFile(book)
                val localOk = target.exists() && DriveSyncCrypto.sha256Hex(target) == expectedHash
                if (!localOk) {
                    val tmp = File(tmpDir, "book_${book.id}.tmp")
                    downloadBinaryAsset("$PREFIX_BOOK$expectedHash", tmp, expectedHash, password, files)
                    library.writeBookFile(book, tmp)
                    tmp.delete()
                }
            } else {
                // Чужая запись без файла могла «переименовать» книгу: единственную
                // локальную копию сохраняем под её прежним именем, иначе
                // replaceBooksForSync удалит старый файл как устаревший.
                val localFile = localBook?.let { library.booksFile(it) }
                val fallbackHash = localBook?.contentHash.orEmpty()
                if (localBook != null && fallbackHash.isNotEmpty() && localFile != null && localFile.exists()) {
                    book = book.copy(contentHash = fallbackHash, fileName = localBook.fileName)
                }
            }

            val localHash = localCoverHashes[book.id]
            val remoteHash = remoteCoverHashes[book.id]?.first
            val localWins = localBook != null && localBook.updatedAt >= original.updatedAt
            val coverHash = when {
                localWins && localHash != null -> localHash
                remoteHash != null -> remoteHash
                localHash != null -> localHash
                else -> null
            }
            if (coverHash != null) {
                // Если выбран локальный хэш, у него уже есть локальное имя: не качаем заново.
                val coverName = safeSyncFileName(
                    if (coverHash == localHash && localBook?.coverFileName != null) {
                        localBook.coverFileName
                    } else {
                        book.coverFileName
                    },
                    "${book.id}.img",
                )
                val coverFile = library.coverFileByName(coverName)
                val existingOk = coverFile.exists() && DriveSyncCrypto.sha256Hex(coverFile) == coverHash
                if (!existingOk) {
                    val tmp = File(tmpDir, "cover_${book.id}.tmp")
                    downloadBinaryAsset("$PREFIX_COVER$coverHash", tmp, coverHash, password, files)
                    val bytes = tmp.readBytes()
                    library.writeCoverFile(coverName, bytes)
                    tmp.delete()
                }
                book = book.copy(coverFileName = coverName)
                val actual = library.coverFileByName(coverName)
                if (actual.exists()) {
                    val actualHash = DriveSyncCrypto.sha256Hex(actual)
                    finalCoverHashes[book.id] = actualHash
                    localAssetFiles["${PREFIX_COVER}$actualHash"] = actual
                }
            } else if (book.coverFileName != null) {
                if (!library.coverFileByName(book.coverFileName).exists()) {
                    book = book.copy(coverFileName = null)
                }
            }
            finalBooks += book
        }

        library.replaceBooksForSync(finalBooks, removedIds, localSnapshot = localRaw)
        val syncedBooks = library.listBooks()

        // Собираем актуальные файлы уже после скачивания: старые хэши могли
        // указывать на тот же путь, содержимое которого только что заменилось.
        syncedBooks.forEach { book ->
            val bookFile = library.booksFile(book)
            if (book.contentHash.isNotEmpty() && bookFile.exists() &&
                DriveSyncCrypto.sha256Hex(bookFile) == book.contentHash
            ) {
                localAssetFiles["${PREFIX_BOOK}${book.contentHash}"] = bookFile
            }
            val cover = book.coverFileName?.let { library.coverFileByName(it) }
            if (cover != null && cover.exists()) {
                val hash = DriveSyncCrypto.sha256Hex(cover)
                localAssetFiles["${PREFIX_COVER}$hash"] = cover
                finalCoverHashes[book.id] = hash
            }
        }
        localAssetFiles.forEach { (name, file) ->
            if (reencryptAssets || !files.containsKey(name)) {
                uploadBinary(name, file, password, files, force = reencryptAssets)
            }
        }

        val assetHashes = finalCoverHashes.mapKeys { "cover:${it.key}" }
        val snapshot = LibrarySnapshot(
            books = syncedBooks,
            tombstones = mergedTombstones.filter { it.type == SyncTombstoneType.BOOK },
            assetHashes = assetHashes,
        )
        uploadJsonSnapshot(
            kind = KIND_LIBRARY,
            name = ownName,
            payloadJson = json.encodeToString(snapshot),
            password = password,
            deviceId = deviceId,
            files = files,
            fileKind = "library",
        )
    }

    // ---------- Настройки ----------

    private suspend fun syncSettings(
        settings: DriveSyncSettings,
        password: String?,
        deviceId: String,
        files: MutableMap<String, DriveSyncFile>,
    ) {
        val includeCredentials = settings.syncCredentials
        val remotes = mutableListOf<RemoteSettingsSnapshot>()
        val ownName = ownName("settings", deviceId)
        files.keys.filter { it.startsWith(PREFIX_SETTINGS) && it.endsWith(".json") && it != ownName }.sorted().forEach { name ->
            val file = files[name] ?: return@forEach
            val data = decryptRemoteJsonSafe(file.id, password, KIND_SETTINGS) ?: return@forEach
            val snapshot = try {
                decodeSnapshot<SettingsSnapshot>(data.payload, "настройки")
            } catch (e: Exception) {
                syncFailures += e
                return@forEach
            }
            remotes += RemoteSettingsSnapshot(
                deviceId = data.deviceId.ifBlank { name },
                updatedAt = data.updatedAt,
                values = snapshot.values.filterKeys { isAllowedSettingKey(it, includeCredentials) },
            )
        }
        val merged = settingsStore.mergeSyncedSettings(remotes, includeCredentials)
        uploadJsonSnapshot(
            kind = KIND_SETTINGS,
            name = ownName,
            payloadJson = json.encodeToString(SettingsSnapshot(merged)),
            password = password,
            deviceId = deviceId,
            files = files,
            fileKind = "settings",
        )
    }

    private fun isAllowedSettingKey(name: String, includeCredentials: Boolean): Boolean =
        SyncKeys.isSyncableSettingKey(name) &&
            (includeCredentials || !SyncKeys.isCredentialKey(name))

    // ---------- Заметки и фотоцитаты ----------

    private suspend fun syncNotes(
        password: String?,
        deviceId: String,
        files: MutableMap<String, DriveSyncFile>,
    ) {
        // Снимок до слияния: по нему определяем, чья версия карточки выиграла,
        // и какие байты PNG/фона были локальными в начале синхронизации.
        val localCards = quoteCards.cardsSnapshot()
        val localAssetFiles = mutableMapOf<String, File>()
        val localCardHashes = mutableMapOf<String, String>()
        val localBgHashes = mutableMapOf<String, String>()
        localCards.forEach { card ->
            val png = quoteCards.imageFile(card)
            if (png.exists()) localCardHashes[card.id] = DriveSyncCrypto.sha256Hex(png)
            val bg = quoteCards.backgroundFile(card.backgroundId)
            if (bg != null && bg.exists()) localBgHashes[bg.name] = DriveSyncCrypto.sha256Hex(bg)
        }

        val remoteSnapshots = mutableListOf<NotesSnapshot>()
        val ownName = ownName("notes", deviceId)
        files.keys.filter { it.startsWith(PREFIX_NOTES) && it.endsWith(".json") && it != ownName }.sorted().forEach { name ->
            val file = files[name] ?: return@forEach
            val data = decryptRemoteJsonSafe(file.id, password, KIND_NOTES) ?: return@forEach
            try {
                remoteSnapshots += decodeSnapshot<NotesSnapshot>(data.payload, "заметки")
            } catch (e: Exception) {
                syncFailures += e
            }
        }

        val noteTombstoneTypes = setOf(
            SyncTombstoneType.BOOKMARK,
            SyncTombstoneType.QUOTE,
            SyncTombstoneType.QUOTE_CARD,
        )
        val mergedTombstones = tombstones.merge(remoteSnapshots.flatMap { it.tombstones })
        val (mergedBookmarks, mergedQuotes) = annotations.mergeSynced(
            remoteBookmarks = remoteSnapshots.map { it.bookmarks },
            remoteQuotes = remoteSnapshots.map { it.quotes },
            tombstones = mergedTombstones,
        )
        val mergedCards = quoteCards.mergeSynced(
            remotes = remoteSnapshots.map { it.quoteCards },
            tombstones = mergedTombstones,
        )
        val remoteCardsById = remoteSnapshots.flatMap { it.quoteCards }.groupBy { it.id }
        val remoteCardHashes = mutableMapOf<String, String>()
        val remoteBgHashes = mutableMapOf<String, String>()
        remoteSnapshots.forEach { snapshot ->
            snapshot.assetHashes.forEach { (key, hash) ->
                when {
                    key.startsWith("card:") -> remoteCardHashes[key.removePrefix("card:")] = hash
                    key.startsWith("bg:") -> remoteBgHashes[key.removePrefix("bg:")] = hash
                }
            }
        }

        val finalCards = mutableListOf<QuoteCard>()
        val finalCardHashes = mutableMapOf<String, String>()
        val finalBgHashes = mutableMapOf<String, String>()
        // id карточки становится именем PNG-файла: чужие снапшоты не должны приносить пути.
        mergedCards.filter { isSafeSyncId(it.id) }.forEach { original ->
            var card = original
            val png = quoteCards.imageFile(card)
            // После слияния метаданные в DataStore уже содержат победившую версию,
            // поэтому сторону определяем по времени относительно удалённых версий.
            val remoteUpdated = remoteCardsById[original.id]
                ?.maxOfOrNull { maxOf(it.updatedAt, it.createdAt) }
            val mergedUpdated = maxOf(original.updatedAt, original.createdAt)
            val localWins = remoteUpdated == null || mergedUpdated > remoteUpdated
            val localHash = localCardHashes[card.id]
            val remoteHash = remoteCardHashes[card.id]
            val currentHash = if (png.exists()) DriveSyncCrypto.sha256Hex(png) else null
            if (!SyncMerge.canReplaceSyncedAsset(localHash, currentHash)) {
                // PNG изменился после снимка: в снапшот должны попасть и свежие метаданные.
                quoteCards.cardsSnapshot().firstOrNull { it.id == card.id }?.let { card = it }
            }
            val cardHash = SyncMerge.selectSyncedAssetHash(
                localWins = localWins,
                initialLocalHash = localHash,
                remoteHash = remoteHash,
                currentLocalHash = currentHash,
            )
            if (cardHash != null && currentHash != cardHash) {
                val tmp = File(tmpDir, "card_${card.id}.tmp")
                downloadBinaryAsset("$PREFIX_CARD$cardHash", tmp, cardHash, password, files)
                val hashNow = if (png.exists()) DriveSyncCrypto.sha256Hex(png) else null
                if (SyncMerge.canReplaceSyncedAsset(localHash, hashNow)) {
                    quoteCards.writeCardImage(card, tmp.readBytes())
                } else {
                    // Пока шла загрузка, карточку сохранили заново: её свежий PNG должен
                    // остаться, а метаданные в снапшоте — перейти к новой локальной версии.
                    quoteCards.cardsSnapshot().firstOrNull { it.id == card.id }?.let { card = it }
                }
                tmp.delete()
            }

            val bgFile = quoteCards.backgroundFile(card.backgroundId)
            if (bgFile != null) {
                val bgName = bgFile.name
                val bgLocalHash = localBgHashes[bgName]
                val bgRemoteHash = remoteBgHashes[bgName]
                val bgCurrentHash = if (bgFile.exists()) DriveSyncCrypto.sha256Hex(bgFile) else null
                val expected = SyncMerge.selectSyncedAssetHash(
                    localWins = localWins,
                    initialLocalHash = bgLocalHash,
                    remoteHash = bgRemoteHash,
                    currentLocalHash = bgCurrentHash,
                )
                if (expected != null && bgCurrentHash != expected) {
                    val tmp = File(tmpDir, "bg_$bgName.tmp")
                    downloadBinaryAsset("$PREFIX_BG$expected", tmp, expected, password, files)
                    val after = quoteCards.backgroundFileByName(bgName)
                    val hashNow = if (after != null && after.exists()) {
                        DriveSyncCrypto.sha256Hex(after)
                    } else {
                        null
                    }
                    if (SyncMerge.canReplaceSyncedAsset(bgLocalHash, hashNow)) {
                        quoteCards.writeBackground(bgName, tmp.readBytes())
                    } else {
                        quoteCards.cardsSnapshot().firstOrNull { it.id == card.id }?.let { card = it }
                    }
                    tmp.delete()
                }
            }
            finalCards += card
        }

        // mergeSynced уже атомарно записал заметки и карточки в DataStore.
        val finalCardIds = finalCards.map { it.id }.toSet()
        localCards.filter { it.id !in finalCardIds }.forEach { quoteCards.deleteCardImage(it) }

        // Актуальные PNG и фоны после скачивания (пути могли замениться новым содержимым).
        finalCards.forEach { card ->
            val png = quoteCards.imageFile(card)
            if (png.exists()) {
                val hash = DriveSyncCrypto.sha256Hex(png)
                finalCardHashes[card.id] = hash
                localAssetFiles["${PREFIX_CARD}$hash"] = png
            }
            val bg = quoteCards.backgroundFile(card.backgroundId)
            if (bg != null && bg.exists()) {
                val hash = DriveSyncCrypto.sha256Hex(bg)
                finalBgHashes[bg.name] = hash
                localAssetFiles["$PREFIX_BG$hash"] = bg
            }
        }
        localAssetFiles.forEach { (name, file) ->
            if (reencryptAssets || !files.containsKey(name)) {
                uploadBinary(name, file, password, files, force = reencryptAssets)
            }
        }

        val assetHashes = mutableMapOf<String, String>()
        finalCardHashes.forEach { (id, hash) -> assetHashes["card:$id"] = hash }
        finalBgHashes.forEach { (name, hash) -> assetHashes["bg:$name"] = hash }
        val snapshot = NotesSnapshot(
            bookmarks = mergedBookmarks,
            quotes = mergedQuotes,
            quoteCards = finalCards,
            tombstones = mergedTombstones.filter { it.type in noteTombstoneTypes },
            assetHashes = assetHashes,
        )
        uploadJsonSnapshot(
            kind = KIND_NOTES,
            name = ownName,
            payloadJson = json.encodeToString(snapshot),
            password = password,
            deviceId = deviceId,
            files = files,
            fileKind = "notes",
        )
    }

    // ---------- Прогресс чтения ----------

    private data class PendingProgress(
        val book: Book,
        val position: BookPosition,
        val percent: Float,
        val mode: ReadingMode,
        val at: Long,
        val fast: Boolean = false,
    )

    private data class CachedProgress(
        val modifiedTime: String?,
        val deviceId: String,
        val snapshot: ProgressSnapshot,
    )

    /** Почему фоновая отправка прогресса не дошла до сети. */
    private enum class ProgressPushOutcome { Sent, Disabled, WifiOnly }

    private val pendingLock = Any()
    private val pendingProgress = mutableMapOf<String, PendingProgress>()
    private var progressWorker: Job? = null
    private val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val suppressBefore = ConcurrentHashMap<String, Long>()

    init {
        // После запуска приложения восстанавливаем или отменяем расписание
        // по сохранённым настройкам (например, после обновления или резервной копии).
        progressScope.launch {
            runCatchingLogged("DriveSync", "Не удалось применить расписание синхронизации") {
                DriveSyncScheduler.apply(appContext, store.current())
            }
        }
    }

    /**
     * Отменяет фоновую отправку прогресса и ожидающие задачи. Синглтон живёт весь
     * процесс, поэтому в приложении не закрывается; метод нужен для тестов/остановки.
     */
    fun close() {
        synchronized(pendingLock) {
            progressWorker?.cancel()
            progressWorker = null
        }
        progressScope.cancel()
    }

    /**
     * Ставит быструю отправку прогресса книги в фон (не чаще раза в 10 секунд,
     * в ускоренном режиме — чаще).
     */
    fun enqueueProgressPush(
        book: Book,
        position: BookPosition,
        percent: Float,
        mode: ReadingMode,
        updatedAt: Long = System.currentTimeMillis(),
        fast: Boolean = false,
    ) {
        synchronized(pendingLock) {
            pendingProgress[book.id] = PendingProgress(
                book = book,
                position = position,
                percent = percent.coerceIn(0f, 1f),
                mode = mode,
                at = updatedAt,
                fast = fast,
            )
            if (progressWorker == null) {
                val job = progressScope.launch { progressWorkerLoop() }
                progressWorker = job
                job.invokeOnCompletion {
                    synchronized(pendingLock) {
                        if (progressWorker === job) progressWorker = null
                    }
                }
            }
        }
    }

    /** Убирает устаревшую отправку после применения чужой позиции. */
    fun suppressPendingProgressPush(bookId: String, before: Long = System.currentTimeMillis()) {
        suppressBefore.merge(bookId, before) { old, new -> maxOf(old, new) }
        synchronized(pendingLock) { pendingProgress.remove(bookId) }
    }

    /** Возвращает неотправленные позиции в очередь, не затирая более новые. */
    private fun requeueProgress(batch: Map<String, PendingProgress>) {
        synchronized(pendingLock) {
            batch.values.forEach { p ->
                if (pendingProgress[p.book.id] == null) pendingProgress[p.book.id] = p
            }
        }
    }

    private suspend fun progressWorkerLoop() {
        var attempts = 0
        while (true) {
            val rawBatch = synchronized(pendingLock) {
                if (pendingProgress.isEmpty()) {
                    progressWorker = null
                    return
                }
                val copy = pendingProgress.values.associateBy { it.book.id }
                pendingProgress.clear()
                copy
            }
            val batch = rawBatch.filterValues { item ->
                item.at >= (suppressBefore[item.book.id] ?: 0L)
            }
            if (batch.isEmpty()) continue
            val gateSettings = runCatching { store.settings.first() }.getOrNull()
            if (gateSettings != null &&
                DriveNetworkGate.isWifiOnlyBlocked(appContext, gateSettings)
            ) {
                // Ждём Wi‑Fi, сохраняя последнюю позицию в очереди: на мобильной сети
                // фоновый прогресс не отправляется, но и не теряется.
                requeueProgress(batch)
                attempts = 0
                delay(WIFI_RETRY_DELAY_MS)
                continue
            }
            var outcome = ProgressPushOutcome.Sent
            val error = try {
                outcome = pushProgressSnapshot(batch)
                null
            } catch (e: CancellationException) {
                // Возвращаем несохранённые позиции в очередь и выходим.
                requeueProgress(batch)
                throw e
            } catch (e: Throwable) {
                e
            }
            if (error == null) {
                when (outcome) {
                    ProgressPushOutcome.Sent -> {
                        attempts = 0
                        val interval = if (batch.values.any { it.fast }) {
                            FAST_PROGRESS_PUSH_INTERVAL_MS
                        } else {
                            PROGRESS_PUSH_INTERVAL_MS
                        }
                        delay(interval)
                        continue
                    }
                    ProgressPushOutcome.WifiOnly -> {
                        requeueProgress(batch)
                        attempts = 0
                        delay(WIFI_RETRY_DELAY_MS)
                        continue
                    }
                    ProgressPushOutcome.Disabled -> {
                        // Синхронизацию выключили или отключили: не держим воркер
                        // и очередь до конца жизни процесса. Позиции остаются в
                        // локальном хранилище и уйдут при следующем чтении/синхронизации.
                        synchronized(pendingLock) {
                            pendingProgress.clear()
                            progressWorker = null
                        }
                        return
                    }
                }
            }
            val settings = runCatching { store.settings.first() }.getOrNull()
            val permanent = error is DriveAuthRequiredException ||
                settings == null ||
                !settings.enabled || !settings.syncProgress || !settings.connected
            attempts++
            // Даже после исчерпания быстрых повторов сохраняем последнюю позицию.
            // Она будет отправлена следующей итерацией после длительной паузы, а не
            // молча потеряна при восстановлении сети.
            requeueProgress(batch)
            if (attempts >= MAX_PUSH_ATTEMPTS || permanent) {
                attempts = 0
                delay(if (permanent) WIFI_RETRY_DELAY_MS else RETRY_DELAY_MS * MAX_PUSH_ATTEMPTS)
            } else {
                delay(RETRY_DELAY_MS * attempts)
            }
        }
    }

    /**
     * Прогресс книги с других устройств (null — нет данных или синхронизация
     * не настроена). Использует тот же формат [KosyncProgress], что и KOSync.
     */
    suspend fun pullProgress(book: Book, mode: ReadingMode): KosyncProgress? = withContext(Dispatchers.IO) {
        val settings = store.settings.first()
        if (!settings.enabled || !settings.syncProgress || !settings.connected) return@withContext null
        if (DriveNetworkGate.isWifiOnlyBlocked(appContext, settings)) return@withContext null
        try {
            withSilentAuth {
                val password = store.password()
                val deviceId = store.deviceId()
                val docs = documentsFor(book).toSet()
                val remoteRecords = loadProgressSnapshots(password, ignoreErrors = true, skipDeviceId = deviceId)
                    .flatMap { (sourceDevice, snapshot) ->
                        snapshot.records.map { record ->
                            if (record.deviceId.isBlank()) record.copy(deviceId = sourceDevice) else record
                        }
                    }
                    .filter { it.deviceId != deviceId }
                val newest = SyncMerge.newestProgress(remoteRecords, docs, book.id) ?: return@withSilentAuth null
                val position = if (mode.usesPages) {
                    newest.pagePosition ?: newest.scrollPosition
                } else {
                    newest.scrollPosition ?: newest.pagePosition
                } ?: return@withSilentAuth null
                KosyncProgress(
                    document = newest.documents.firstOrNull() ?: newest.bookId,
                    progress = KosyncDocument.encodeProgress(position),
                    percentage = newest.percent,
                    device = "MurReader",
                    deviceId = newest.deviceId,
                    timestamp = newest.updatedAt / 1000L,
                    timestampMs = newest.updatedAt,
                    timestampSecondsOnly = false,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Сеть или доступ недоступны: читалка откроется на локальной позиции.
            null
        }
    }

    /** Отправляет накопленные позиции; [ProgressPushOutcome.Sent] — данные ушли. */
    private suspend fun pushProgressSnapshot(overrides: Map<String, PendingProgress>): ProgressPushOutcome {
        val settings = store.settings.first()
        if (!settings.enabled || !settings.syncProgress || !settings.connected) {
            return ProgressPushOutcome.Disabled
        }
        if (DriveNetworkGate.isWifiOnlyBlocked(appContext, settings)) return ProgressPushOutcome.WifiOnly
        progressMutex.withLock {
            // Пока позиция ждала блокировку/сеть, могла примениться более свежая
            // чужая позиция: старые override-записи отправлять нельзя.
            val freshOverrides = overrides.filterValues { item ->
                item.at >= (suppressBefore[item.book.id] ?: 0L)
            }
            if (overrides.isNotEmpty() && freshOverrides.isEmpty()) return@withLock
            withSilentAuth {
                val password = store.password()
                val deviceId = store.deviceId()
                val books = library.listBooks()
                val local = settingsStore.localProgressSnapshot()
                val docMap = documentMap(books)
                val records = buildProgressRecords(books, local, docMap, deviceId, freshOverrides)
                uploadProgressRecords(records, password, deviceId, null)
            }
        }
        return ProgressPushOutcome.Sent
    }

    /** Принудительная отправка текущей позиции (например, при разрешении конфликта). */
    suspend fun pushProgressNow(
        book: Book,
        position: BookPosition,
        percent: Float,
        mode: ReadingMode,
    ) = withContext(Dispatchers.IO) {
        val settings = store.settings.first()
        if (!settings.enabled || !settings.syncProgress || !settings.connected) return@withContext
        if (DriveNetworkGate.isWifiOnlyBlocked(appContext, settings)) {
            throw IOException("Для отправки прогресса требуется Wi-Fi")
        }
        // Ручная отправка сообщает ошибку вызывающему коду: молчаливый runCatching
        // приводил к ложному сообщению об успешном разрешении конфликта.
        val outcome = pushProgressSnapshot(
            mapOf(
                book.id to PendingProgress(
                    book = book,
                    position = position,
                    percent = percent.coerceIn(0f, 1f),
                    mode = mode,
                    at = System.currentTimeMillis(),
                ),
            ),
        )
        if (outcome != ProgressPushOutcome.Sent) {
            throw IOException(
                if (outcome == ProgressPushOutcome.Disabled) {
                    "Синхронизация прогресса отключена"
                } else {
                    "Для отправки прогресса требуется Wi-Fi"
                },
            )
        }
    }

    private suspend fun syncProgressFull(
        password: String?,
        deviceId: String,
        files: MutableMap<String, DriveSyncFile>,
    ) = progressMutex.withLock {
        val books = library.listBooks()
        val local = settingsStore.localProgressSnapshot().toMutableMap()
        val docMap = documentMap(books)
        val remoteRecords = loadProgressSnapshots(password, ignoreErrors = true, skipDeviceId = deviceId)
            .flatMap { (sourceDevice, snapshot) ->
                snapshot.records.map { record ->
                    if (record.deviceId.isBlank()) record.copy(deviceId = sourceDevice) else record
                }
            }
        books.forEach { book ->
            val docs = docMap[book.id].orEmpty()
            val current = local[book.id]
            val localTime = current?.updatedAt ?: 0L
            val candidates = remoteRecords.filter { record ->
                record.deviceId != deviceId && (
                    (record.bookId.isNotEmpty() && record.bookId == book.id) ||
                        (docs.isNotEmpty() && record.documents.any { it in docs })
                    )
            }
            val newest = candidates.maxByOrNull { it.updatedAt } ?: return@forEach
            if (newest.updatedAt > localTime) {
                val scroll = newest.scrollPosition ?: current?.scrollPosition
                val page = newest.pagePosition ?: current?.pagePosition
                val applied = settingsStore.saveSyncedProgress(
                    bookId = book.id,
                    scrollPosition = scroll,
                    pagePosition = page,
                    percent = newest.percent,
                    updatedAt = newest.updatedAt,
                )
                if (applied) {
                    local[book.id] = LocalBookProgress(
                        scrollPosition = scroll,
                        pagePosition = page,
                        percent = newest.percent,
                        updatedAt = newest.updatedAt,
                    )
                }
            }
        }
        val records = buildProgressRecords(books, local, docMap, deviceId, emptyMap())
        uploadProgressRecords(records, password, deviceId, files)
    }

    private suspend fun documentMap(books: List<Book>): Map<String, List<String>> =
        books.associate { book -> book.id to documentsFor(book) }

    /**
     * Идентификаторы книги с кэшем: пересчёт только при смене файла.
     * Для Drive прогресса всегда пишем оба варианта (содержимое и имя файла),
     * чтобы книги находились независимо от настройки KOSync на другом устройстве.
     */
    private fun documentsFor(book: Book): List<String> {
        val file = library.booksFile(book)
        if (!file.exists()) return emptyList()
        val key = DocumentKey(book.sourceFileName, file.length(), file.lastModified(), book.contentHash)
        val cached = documentCache[book.id]
        if (cached != null && cached.first == key) return cached.second
        val documents = runCatching { DriveSyncProtocol.documentIds(book, file) }
            .getOrDefault(emptyList())
        documentCache[book.id] = key to documents
        return documents
    }

    private fun buildProgressRecords(
        books: List<Book>,
        local: Map<String, LocalBookProgress>,
        docMap: Map<String, List<String>>,
        deviceId: String,
        overrides: Map<String, PendingProgress>,
    ): List<SyncProgressRecord> = books.mapNotNull { book ->
        val current = local[book.id]
        val override = overrides[book.id]
        // override отравляем только если он не старее уже сохранённого прогресса
        // (иначе запоздавшая отправка перештамповала бы старую позицию новым временем).
        val useOverride = override != null && override.at >= (current?.updatedAt ?: 0L)
        // Позиция не зависит от вёрстки: новое место чтения обновляет оба режима.
        // Иначе старая позиция другого режима получила бы свежий updatedAt и откатила
        // читателя на следующем устройстве.
        val scroll = if (useOverride) override!!.position else current?.scrollPosition
        val page = if (useOverride) override!!.position else current?.pagePosition
        val percent = if (useOverride) override!!.percent else current?.percent ?: 0f
        val updatedAt = maxOf(current?.updatedAt ?: 0L, if (useOverride) override!!.at else 0L)
        if (scroll == null && page == null && updatedAt == 0L) return@mapNotNull null
        SyncProgressRecord(
            bookId = book.id,
            title = book.title,
            documents = docMap[book.id].orEmpty(),
            scrollPosition = scroll,
            pagePosition = page,
            percent = percent,
            updatedAt = updatedAt,
            deviceId = deviceId,
        )
    }

    private suspend fun uploadProgressRecords(
        records: List<SyncProgressRecord>,
        password: String?,
        deviceId: String,
        files: MutableMap<String, DriveSyncFile>?,
    ) {
        val name = ownName("progress", deviceId)
        val payload = json.encodeToString(ProgressSnapshot(records))
        val envelope = DriveSyncCrypto.encryptEnvelope(
            kind = KIND_PROGRESS,
            deviceId = deviceId,
            updatedAt = System.currentTimeMillis(),
            payloadJson = payload,
            password = password,
        )
        val existingId = files?.get(name)?.id ?: store.fileId("progress")
        uploadTextFile(name, DriveSyncCrypto.encodeEnvelope(envelope), existingId, files, "progress")
    }

    private suspend fun loadProgressSnapshots(
        password: String?,
        ignoreErrors: Boolean = false,
        skipDeviceId: String? = null,
    ): List<Pair<String, ProgressSnapshot>> {
        val ownProgressName = skipDeviceId?.let { ownName("progress", it) }
        val files = client.listFiles(PREFIX_PROGRESS)
            .filter {
                it.name.startsWith(PREFIX_PROGRESS) &&
                    it.name.endsWith(".json") &&
                    it.name != ownProgressName
            }
            .sortedBy { it.name }
        val result = mutableListOf<Pair<String, ProgressSnapshot>>()
        files.forEach { file ->
            try {
                val cached = progressCache[file.id]
                val snapshot: CachedProgress = if (cached != null && cached.modifiedTime == file.modifiedTime) {
                    cached
                } else {
                    val text = client.downloadText(file.id)
                    val envelope = DriveSyncCrypto.decodeEnvelope(text)
                    val data = DriveSyncProtocol.decryptEnvelope(text, password, KIND_PROGRESS)
                    val decoded = decodeSnapshot<ProgressSnapshot>(data.payload, "прогресс")
                    CachedProgress(
                        modifiedTime = file.modifiedTime,
                        deviceId = data.deviceId.ifBlank { envelope.deviceId },
                        snapshot = decoded,
                    ).also { progressCache[file.id] = it }
                }
                result += snapshot.deviceId to snapshot.snapshot
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!ignoreErrors) throw e
                if (inFullSync) syncFailures += e
            }
        }
        return result
    }

    // ---------- Статистика и достижения ----------

    /**
     * Сливает статистику активности и достижения между устройствами.
     * Секунды по дням берутся максимумом (не суммой), достижения объединяются
     * с самым ранним временем открытия, а сброс статистики распространяется
     * через [ProgressData.resetAt] — подробности в [SyncMerge.mergeProgressData].
     */
    private suspend fun syncStats(
        password: String?,
        deviceId: String,
        files: MutableMap<String, DriveSyncFile>,
    ) {
        val remotes = mutableListOf<ProgressData>()
        val ownName = ownName("stats", deviceId)
        files.keys
            .filter { it.startsWith(PREFIX_STATS) && it.endsWith(".json") && it != ownName }
            .sorted()
            .forEach { name ->
                val file = files[name] ?: return@forEach
                val data = decryptRemoteJsonSafe(file.id, password, KIND_STATS) ?: return@forEach
                try {
                    remotes += decodeSnapshot<StatsSnapshot>(data.payload, "статистика").progress
                } catch (e: Exception) {
                    syncFailures += e
                }
            }
        val merged = stats.mergeData(remotes)
        uploadJsonSnapshot(
            kind = KIND_STATS,
            name = ownName,
            payloadJson = json.encodeToString(StatsSnapshot(merged)),
            password = password,
            deviceId = deviceId,
            files = files,
            fileKind = "stats",
        )
    }

    // ---------- Вспомогательные операции с Drive ----------

    private suspend fun ensureToken(): String {
        DriveAuthManager.peekToken()?.let { return it }
        return when (val outcome = DriveAuthManager.authorize(appContext)) {
            is DriveAuthOutcome.Token -> {
                store.update { it.copy(connected = true) }
                outcome.token
            }
            is DriveAuthOutcome.Resolution ->
                throw DriveAuthRequiredException("Нужно подтвердить доступ к Google Диску")
        }
    }

    /** Повторяет операцию один раз после тихого обновления истёкшего токена. */
    private suspend fun <T> withSilentAuth(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: DriveAuthRequiredException) {
            val outcome = try {
                DriveAuthManager.authorize(appContext)
            } catch (authError: Exception) {
                throw e
            }
            if (outcome is DriveAuthOutcome.Token) {
                store.update { it.copy(connected = true) }
                block()
            } else {
                throw e
            }
        }
    }

    private suspend fun decryptRemoteJson(fileId: String, password: String?, expectedKind: String): SyncEnvelopeData =
        DriveSyncProtocol.decryptEnvelope(client.downloadText(fileId), password, expectedKind)

    /** Читает чужой снапшот; при ошибке расшифровки запоминает её и пропускает файл. */
    private suspend fun decryptRemoteJsonSafe(
        fileId: String,
        password: String?,
        expectedKind: String,
    ): SyncEnvelopeData? = try {
        decryptRemoteJson(fileId, password, expectedKind)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        syncFailures += e
        null
    }

    private inline fun <reified T> decodeSnapshot(payload: String, what: String): T = try {
        json.decodeFromString<T>(payload)
    } catch (e: Exception) {
        throw SyncDecryptionException("Повреждённые данные: $what", e)
    }

    private suspend fun uploadJsonSnapshot(
        kind: String,
        name: String,
        payloadJson: String,
        password: String?,
        deviceId: String,
        files: MutableMap<String, DriveSyncFile>,
        fileKind: String,
    ) {
        val envelope = DriveSyncCrypto.encryptEnvelope(
            kind = kind,
            deviceId = deviceId,
            updatedAt = System.currentTimeMillis(),
            payloadJson = payloadJson,
            password = password,
        )
        val existingId = files[name]?.id ?: store.fileId(fileKind)
        uploadTextFile(name, DriveSyncCrypto.encodeEnvelope(envelope), existingId, files, fileKind)
    }

    private suspend fun uploadTextFile(
        name: String,
        text: String,
        existingId: String?,
        files: MutableMap<String, DriveSyncFile>?,
        fileKind: String?,
    ): String {
        tmpDir.mkdirs()
        val tmp = File.createTempFile("upload", ".json", tmpDir)
        try {
            tmp.writeText(text, Charsets.UTF_8)
            val uploaded = client.uploadFile(name, tmp, "application/json", existingId)
            files?.set(name, uploaded)
            if (fileKind != null) store.saveFileId(fileKind, uploaded.id)
            return uploaded.id
        } finally {
            tmp.delete()
        }
    }

    private suspend fun uploadBinary(
        name: String,
        source: File,
        password: String?,
        files: MutableMap<String, DriveSyncFile>,
        force: Boolean = false,
    ) {
        val existing = files[name]
        if (!force && existing != null) return
        tmpDir.mkdirs()
        val encrypted = File.createTempFile("upload", ".bin", tmpDir)
        try {
            DriveSyncCrypto.encryptBinary(source, encrypted, password)
            // При смене пароля перезаписываем файл с тем же именем-хэшем,
            // иначе он останется зашифрованным старым ключом.
            val uploaded = client.uploadFile(name, encrypted, "application/octet-stream", existing?.id)
            files[name] = uploaded.copy(name = name)
        } finally {
            encrypted.delete()
        }
    }

    private suspend fun downloadBinaryAsset(
        name: String,
        target: File,
        expectedHash: String,
        password: String?,
        files: MutableMap<String, DriveSyncFile>,
    ) {
        val remote = lookupRemoteFile(name, files)
            ?: throw DriveHttpException(404, "В Google Диске нет файла $name")
        target.parentFile?.mkdirs()
        val encrypted = File(tmpDir, "download_${System.nanoTime()}.bin")
        try {
            client.downloadToFile(remote.id, encrypted)
            DriveSyncCrypto.decryptBinary(encrypted, target, password)
            val actual = DriveSyncCrypto.sha256Hex(target)
            if (actual != expectedHash) {
                target.delete()
                throw SyncDecryptionException("Файл $name повреждён или зашифрован другим паролем")
            }
        } finally {
            encrypted.delete()
        }
    }

    private suspend fun lookupRemoteFile(
        name: String,
        files: MutableMap<String, DriveSyncFile>,
    ): DriveSyncFile? {
        files[name]?.let { return it }
        val found = runCatching { client.listFiles().firstOrNull { it.name == name } }.getOrNull() ?: return null
        files[name] = found
        return found
    }

    private fun ownName(category: String, deviceId: String): String =
        DriveSyncProtocol.fileName(category, deviceId)

    private fun failureOf(error: Throwable): DriveSyncStatus.Error = when (error) {
        is DriveAuthRequiredException -> DriveSyncStatus.Error(DriveSyncFailure.AuthRequired, error.message)
        is SyncPasswordRequiredException -> DriveSyncStatus.Error(DriveSyncFailure.PasswordRequired)
        is SyncWrongPasswordException -> DriveSyncStatus.Error(DriveSyncFailure.BadPassword)
        is DriveSyncConfigException -> DriveSyncStatus.Error(DriveSyncFailure.Config, error.message)
        is DriveHttpException -> DriveSyncStatus.Error(DriveSyncFailure.Server, "HTTP ${error.code}")
        is UnknownHostException, is ConnectException, is SocketTimeoutException ->
            DriveSyncStatus.Error(DriveSyncFailure.Network)
        is SyncDecryptionException -> DriveSyncStatus.Error(DriveSyncFailure.Server, error.message)
        is IOException -> DriveSyncStatus.Error(DriveSyncFailure.Network, error.message)
        else -> DriveSyncStatus.Error(DriveSyncFailure.Server, error.message)
    }

    companion object {
        private const val PREFIX_LIBRARY = "murreader.library."
        private const val PREFIX_SETTINGS = "murreader.settings."
        private const val PREFIX_PROGRESS = "murreader.progress."
        private const val PREFIX_STATS = "murreader.stats."
        private const val PREFIX_NOTES = "murreader.notes."
        private const val PREFIX_BOOK = "murreader.book."
        private const val PREFIX_COVER = "murreader.cover."
        private const val PREFIX_CARD = "murreader.card."
        private const val PREFIX_BG = "murreader.bg."

        private const val KIND_LIBRARY = "library"
        private const val KIND_SETTINGS = "settings"
        private const val KIND_PROGRESS = "progress"
        private const val KIND_STATS = "stats"
        private const val KIND_NOTES = "notes"

        private const val PROGRESS_PUSH_INTERVAL_MS = 10_000L
        private const val FAST_PROGRESS_PUSH_INTERVAL_MS = 1_200L
        private const val WIFI_RETRY_DELAY_MS = 30_000L
        private const val RETRY_DELAY_MS = 5_000L
        private const val MAX_PUSH_ATTEMPTS = 3

        @Volatile
        private var shared: DriveSyncRepository? = null

        // Синглтон живёт весь процесс: фоновая отправка прогресса должна работать
        // и после закрытия читалки/экранов, поэтому scope не отменяется активностью.
        fun get(context: Context): DriveSyncRepository =
            shared ?: synchronized(this) {
                shared ?: DriveSyncRepository(context.applicationContext).also { shared = it }
            }
    }
}
