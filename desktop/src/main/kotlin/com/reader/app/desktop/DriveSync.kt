package com.reader.app.desktop

import com.reader.app.data.Book
import com.reader.app.data.DriveAuthRequiredException
import com.reader.app.data.DriveClient
import com.reader.app.data.DriveHttpException
import com.reader.app.data.DriveSyncCrypto
import com.reader.app.data.DriveSyncFile
import com.reader.app.data.KosyncChecksum
import com.reader.app.data.KosyncDocument
import com.reader.app.data.LibrarySnapshot
import com.reader.app.data.NotesSnapshot
import com.reader.app.data.ProgressSnapshot
import com.reader.app.data.QuoteCard
import com.reader.app.data.RemoteSettingsSnapshot
import com.reader.app.data.SettingsSnapshot
import com.reader.app.data.StatsSnapshot
import com.reader.app.data.SyncDecryptionException
import com.reader.app.data.SyncEnvelopeData
import com.reader.app.data.SyncKeys
import com.reader.app.data.SyncMerge
import com.reader.app.data.SyncProgressRecord
import com.reader.app.data.SyncTombstone
import com.reader.app.data.SyncTombstoneType
import com.reader.app.data.isSafeSyncId
import com.reader.app.data.safeSyncFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Настройки синхронизации неполные (например, выбраны ключи API без пароля). */
class DriveSyncConfigException(message: String) : IllegalArgumentException(message)

/**
 * Синхронизация с Google Drive в формате, который читает Android-версия:
 * снапшоты `murreader.<kind>.<deviceId>.json` в appDataFolder, книги и обложки
 * `murreader.book.<sha256>` / `murreader.cover.<sha256>`, картинки фотоцитат
 * `murreader.card.<sha256>` и фоны `murreader.bg.<sha256>`.
 *
 * Синхронизируются библиотека (метаданные, файлы книг, обложки), настройки чтения,
 * прогресс, статистика и заметки вместе с фотоцитатами.
 */
class DriveSync(
    private val settingsStore: DesktopSettingsStore,
    private val library: DesktopLibrary,
    private val progressStore: DesktopProgressStore,
    private val notesStore: DesktopNotesStore,
    private val statsStore: DesktopStatsStore,
    private val quoteCards: DesktopQuoteCardsStore,
    private val auth: DriveAuth,
) {
    private data class DocumentKey(
        val sourceFileName: String,
        val length: Long,
        val lastModified: Long,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val documentCache = mutableMapOf<String, Pair<DocumentKey, List<String>>>()
    // Полная и быстрая синхронизации не должны идти одновременно: иначе они
    // перезапишут снапшоты прогресса/библиотеки устаревшими данными.
    private val syncMutex = Mutex()
    private val syncFailures = mutableListOf<Throwable>()
    private var reencryptAssets = false

    suspend fun sync(onProgress: (String) -> Unit = {}): Result<String> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val drive = settingsStore.current.drive
                if (drive.refreshToken.isBlank()) throw DriveAuthRequiredException()
                val password = drive.encryptionPassword.takeIf { it.isNotBlank() }
                if (drive.syncSettings && drive.syncCredentials && password == null) {
                    throw DriveSyncConfigException("Для синхронизации ключей и паролей задайте пароль шифрования")
                }
                auth.accessToken()
                val deviceId = deviceId()
                val client = DriveClient(
                    cacheDir = File(AppDirs.data, "cache/drive").apply { mkdirs() },
                    patchSender = DesktopDriveHttp::patch,
                )
                val files = client.listFiles(FILE_PREFIX)
                syncFailures.clear()
                reencryptAssets = drive.reencryptPending
                fun category(block: () -> Unit) {
                    try {
                        block()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        syncFailures += e
                    }
                }

                if (drive.syncLibrary) {
                    onProgress("Библиотека…")
                    category { syncLibrary(client, files, deviceId, password) }
                }
                if (drive.syncSettings) {
                    onProgress("Настройки…")
                    category { syncSettings(drive, client, files, deviceId, password) }
                }
                if (drive.syncProgress) {
                    onProgress("Прогресс чтения…")
                    category { syncProgress(client, files, deviceId, password) }
                }
                if (drive.syncStats) {
                    onProgress("Статистика…")
                    category { syncStats(client, files, deviceId, password) }
                }
                if (drive.syncNotes) {
                    onProgress("Заметки и фотоцитаты…")
                    category { syncNotes(client, files, deviceId, password) }
                }

                val summary = "Синхронизировано в " +
                    SimpleDateFormat("HH:mm", Locale("ru")).format(Date())
                val failures = syncFailures.toList()
                val clearReencrypt = reencryptAssets && failures.isEmpty() &&
                    (drive.syncLibrary || drive.syncNotes)
                settingsStore.update {
                    it.copy(
                        drive = it.drive.copy(
                            lastSyncAt = System.currentTimeMillis(),
                            lastSyncResult = summary,
                            reencryptPending = if (clearReencrypt) false else it.drive.reencryptPending,
                        ),
                    )
                }
                reencryptAssets = false
                if (failures.isNotEmpty()) {
                    val first = failures.first()
                    throw if (failures.size > 1) {
                        SyncDecryptionException("Не удалось прочитать файлов: ${failures.size}", first)
                    } else {
                        first
                    }
                }
                summary
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        }
    }

    /** Быстрая синхронизация только прогресса чтения — для открытия книги и фоновой отправки. */
    suspend fun syncProgressNow(): Result<String> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val drive = settingsStore.current.drive
                if (drive.refreshToken.isBlank()) throw DriveAuthRequiredException()
                if (!drive.syncProgress) return@runCatching "Прогресс не выбран для синхронизации"
                auth.accessToken()
                val deviceId = deviceId()
                val client = DriveClient(
                    cacheDir = File(AppDirs.data, "cache/drive").apply { mkdirs() },
                    patchSender = DesktopDriveHttp::patch,
                )
                val files = client.listFiles(FILE_PREFIX)
                val password = drive.encryptionPassword.takeIf { it.isNotBlank() }
                syncFailures.clear()
                syncProgress(client, files, deviceId, password)
                syncFailures.firstOrNull()?.let { throw it }
                "Прогресс синхронизирован"
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        }
    }

    @Synchronized
    private fun deviceId(): String {
        val existing = settingsStore.current.drive.deviceId
        if (existing.isNotBlank()) return existing
        val created = UUID.randomUUID().toString()
        settingsStore.update { it.copy(drive = it.drive.copy(deviceId = created)) }
        return created
    }

    // -----------------------------------------------------------------------------------------
    // Библиотека
    // -----------------------------------------------------------------------------------------

    private fun syncLibrary(
        client: DriveClient,
        files: List<DriveSyncFile>,
        deviceId: String,
        password: String?,
    ) {
        // Ошибки декодирования одного чужого снапшота копим и пропускаем файл.
        val localBooks = library.books.value.map { book ->
            val file = library.booksFile(book)
            val hash = if (file.exists()) {
                if (book.contentHash.isNotEmpty()) {
                    book.contentHash
                } else {
                    DriveSyncCrypto.sha256Hex(file)
                }
            } else {
                ""
            }
            if (book.contentHash == hash) book else book.copy(contentHash = hash)
        }
        val localById = localBooks.associateBy { it.id }
        val localCoverHashes = mutableMapOf<String, String>()
        localBooks.forEach { book ->
            val cover = library.coverFile(book)
            if (cover != null && cover.exists()) {
                localCoverHashes[book.id] = DriveSyncCrypto.sha256Hex(cover)
            }
        }

        val remoteSnapshots = readPayloads(client, files, KIND_LIBRARY, deviceId, password)
            .mapNotNull { payload ->
                try {
                    decodeOrThrow<LibrarySnapshot>(payload, "библиотека")
                } catch (e: Exception) {
                    syncFailures += e
                    null
                }
            }

        val remoteTombstones = remoteSnapshots.flatMap { it.tombstones }
        val mergedTombstones = SyncMerge.mergeTombstones(library.tombstones(), remoteTombstones)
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

        val remoteFiles = files.associateBy { it.name }.toMutableMap()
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
                    val tmp = client.newTempFile("book")
                    try {
                        downloadBinaryAsset(client, "$PREFIX_BOOK$expectedHash", tmp, expectedHash, password, remoteFiles)
                        library.writeBookFile(book, tmp)
                    } finally {
                        tmp.delete()
                    }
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
                    val tmp = client.newTempFile("cover")
                    try {
                        downloadBinaryAsset(client, "$PREFIX_COVER$coverHash", tmp, coverHash, password, remoteFiles)
                        library.writeCoverFile(coverName, tmp.readBytes())
                    } finally {
                        tmp.delete()
                    }
                }
                book = book.copy(coverFileName = coverName)
                val actual = library.coverFileByName(coverName)
                if (actual.exists()) {
                    finalCoverHashes[book.id] = DriveSyncCrypto.sha256Hex(actual)
                }
            } else if (book.coverFileName != null) {
                if (!library.coverFileByName(book.coverFileName).exists()) {
                    book = book.copy(coverFileName = null)
                }
            }
            finalBooks += book
        }

        library.replaceBooksForSync(finalBooks, removedIds, localSnapshot = localBooks)
        library.replaceTombstones(mergedTombstones)
        val syncedBooks = library.books.value

        // Собираем актуальные файлы уже после скачивания: старые хэши могли
        // указывать на тот же путь, содержимое которого только что заменилось.
        syncedBooks.forEach { book ->
            val bookFile = library.booksFile(book)
            if (book.contentHash.isNotEmpty() && bookFile.exists() &&
                DriveSyncCrypto.sha256Hex(bookFile) == book.contentHash
            ) {
                uploadBinaryAsset(client, "$PREFIX_BOOK${book.contentHash}", bookFile, password, remoteFiles, reencryptAssets)
            }
            val cover = book.coverFileName?.let { library.coverFileByName(it) }
            if (cover != null && cover.exists()) {
                val hash = DriveSyncCrypto.sha256Hex(cover)
                finalCoverHashes[book.id] = hash
                uploadBinaryAsset(client, "$PREFIX_COVER$hash", cover, password, remoteFiles, reencryptAssets)
            }
        }

        val snapshot = LibrarySnapshot(
            books = syncedBooks,
            tombstones = mergedTombstones.filter { it.type == SyncTombstoneType.BOOK },
            assetHashes = finalCoverHashes.mapKeys { "cover:${it.key}" },
        )
        uploadText(client, files, KIND_LIBRARY, json.encodeToString(snapshot), deviceId, password)
    }

    // -----------------------------------------------------------------------------------------
    // Прогресс
    // -----------------------------------------------------------------------------------------

    private fun syncProgress(
        client: DriveClient,
        files: List<DriveSyncFile>,
        deviceId: String,
        password: String?,
    ) {
        val books = library.books.value
        val docMap = books.associate { it.id to documentIds(it) }
        val remotes = readPayloads(client, files, KIND_PROGRESS, deviceId, password)
            .mapNotNull { payload ->
                try {
                    decodeOrThrow<ProgressSnapshot>(payload, "прогресс")
                } catch (e: Exception) {
                    syncFailures += e
                    null
                }
            }
        val remoteRecords = remotes.flatMap { it.records }

        // Как в Android: для каждой книги применяем только самую свежую чужую
        // запись, совпадающую по id книги или общему хэшу документа.
        books.forEach { book ->
            val docs = docMap[book.id].orEmpty()
            val current = progressStore.get(book.id)
            val localTime = current?.updatedAt ?: 0L
            val candidates = remoteRecords.filter { record ->
                record.deviceId != deviceId && (
                    (record.bookId.isNotEmpty() && record.bookId == book.id) ||
                        (docs.isNotEmpty() && record.documents.any { it in docs })
                    )
            }
            val newest = candidates.maxByOrNull { it.updatedAt } ?: return@forEach
            if (newest.updatedAt > localTime) {
                // null означает «не менять этот режим». Актуальные значения подставит
                // атомарный applyRemote после повторной проверки времени в store.
                progressStore.applyRemote(
                    book.id,
                    newest.scrollPosition,
                    newest.pagePosition,
                    newest.percent,
                    newest.updatedAt,
                )
            }
        }

        val records = books.mapNotNull { book ->
            val current = progressStore.get(book.id) ?: return@mapNotNull null
            if (current.scroll == null && current.page == null && current.updatedAt == 0L) {
                return@mapNotNull null
            }
            SyncProgressRecord(
                bookId = book.id,
                title = book.title,
                documents = docMap[book.id].orEmpty(),
                scrollPosition = current.scroll,
                pagePosition = current.page,
                percent = current.percent,
                updatedAt = current.updatedAt,
                deviceId = deviceId,
            )
        }
        uploadText(
            client,
            files,
            KIND_PROGRESS,
            json.encodeToString(ProgressSnapshot(records)),
            deviceId,
            password,
        )
    }

    /**
     * Объединяет записи прогресса, считая одной книгой записи с общим id книги
     * или общим хэшем документа (у Android и десктопа разные локальные id).
     */
    internal fun mergeProgressRecords(
        local: List<SyncProgressRecord>,
        remotes: List<List<SyncProgressRecord>>,
    ): List<SyncProgressRecord> {
        val all = local + remotes.flatten()
        if (all.isEmpty()) return emptyList()
        val parent = IntArray(all.size) { it }
        fun find(index: Int): Int {
            var current = index
            while (parent[current] != current) current = parent[current]
            var compress = index
            while (parent[compress] != compress) {
                val next = parent[compress]
                parent[compress] = current
                compress = next
            }
            return current
        }
        for (i in all.indices) {
            for (j in i + 1 until all.size) {
                if (SyncMerge.progressMatches(all[i], all[j])) {
                    val a = find(i)
                    val b = find(j)
                    if (a != b) parent[b] = a
                }
            }
        }
        return all.indices.groupBy(::find).values.map { indices ->
            val group = indices.map { all[it] }
            val newest = group.maxBy { it.updatedAt }
            newest.copy(
                documents = group.flatMap { it.documents }.distinct(),
                scrollPosition = group.filter { it.scrollPosition != null }
                    .maxByOrNull { it.updatedAt }?.scrollPosition,
                pagePosition = group.filter { it.pagePosition != null }
                    .maxByOrNull { it.updatedAt }?.pagePosition,
                percent = newest.percent,
            )
        }
    }

    // -----------------------------------------------------------------------------------------
    // Настройки
    // -----------------------------------------------------------------------------------------

    private fun syncSettings(
        drive: DriveSettings,
        client: DriveClient,
        files: List<DriveSyncFile>,
        deviceId: String,
        password: String?,
    ) {
        val includeCredentials = drive.syncCredentials && !password.isNullOrEmpty()
        if (drive.syncCredentials && password.isNullOrEmpty()) {
            throw DriveSyncConfigException("Для синхронизации ключей и паролей задайте пароль шифрования")
        }
        val remotes = readEnvelopeData(client, files, KIND_SETTINGS, deviceId, password)
            .mapNotNull { data ->
                try {
                    val snapshot = decodeOrThrow<SettingsSnapshot>(data.payload, "настройки")
                    RemoteSettingsSnapshot(
                        deviceId = data.deviceId,
                        updatedAt = data.updatedAt,
                        values = snapshot.values.filterKeys { isAllowedSettingKey(it, includeCredentials) },
                    )
                } catch (e: Exception) {
                    syncFailures += e
                    null
                }
            }
        var merged = emptyMap<String, String>()
        // Пересчитываем слияние с актуальными локальными настройками после сети:
        // настройку, изменённую пользователем во время синхронизации, не откатываем.
        settingsStore.update { old ->
            val currentBase = old.drive.settingsSyncBase
                .filterKeys { isAllowedSettingKey(it, includeCredentials) }
            val localNow = localSettingsForSync(old, currentBase, includeCredentials)
            val (mergedNow, seenNow) = SyncMerge.mergeSettingsSnapshots(
                base = currentBase,
                local = localNow,
                seen = old.drive.settingsSyncSeen,
                remotes = remotes,
            )
            merged = mergedNow
            DesktopSettingsSync.apply(old, mergedNow, includeCredentials).copy(
                drive = old.drive.copy(
                    settingsSyncBase = mergedNow,
                    settingsSyncSeen = seenNow,
                ),
            )
        }
        uploadText(
            client,
            files,
            KIND_SETTINGS,
            json.encodeToString(SettingsSnapshot(merged)),
            deviceId,
            password,
        )
    }

    /**
     * Локальный набор настроек для слияния: управляемые ключи из модели десктопа
     * плюс неизвестные десктопу ключи Android, перенесённые через базу последнего
     * слияния (чтобы слияние не считало их удалёнными).
     */
    internal fun localSettingsForSync(
        current: DesktopSettings,
        base: Map<String, String>,
        includeCredentials: Boolean,
    ): Map<String, String> {
        val managed = DesktopSettingsSync.encode(current, includeCredentials)
        return managed + base.filterKeys { it !in DesktopSettingsSync.MANAGED_KEYS }
    }

    private fun isAllowedSettingKey(name: String, includeCredentials: Boolean): Boolean =
        SyncKeys.isSyncableSettingKey(name) &&
            (includeCredentials || !SyncKeys.isCredentialKey(name))

    // -----------------------------------------------------------------------------------------
    // Заметки и фотоцитаты
    // -----------------------------------------------------------------------------------------

    private fun syncNotes(
        client: DriveClient,
        files: List<DriveSyncFile>,
        deviceId: String,
        password: String?,
    ) {
        val local = notesStore.data.value
        val localCards = quoteCards.cardsSnapshot()
        val localCardHashes = localCards.mapNotNull { card ->
            val png = quoteCards.imageFile(card)
            if (png.isFile) card.id to DriveSyncCrypto.sha256Hex(png) else null
        }.toMap()
        fun backgroundFile(card: QuoteCard): File? = quoteCards.backgroundFile(card.backgroundId)
        val localBgHashes = localCards.mapNotNull { card ->
            backgroundFile(card)?.takeIf { it.isFile }?.let { it.name to DriveSyncCrypto.sha256Hex(it) }
        }.toMap()

        val remotes = readPayloads(client, files, KIND_NOTES, deviceId, password)
            .mapNotNull { payload ->
                try {
                    decodeOrThrow<NotesSnapshot>(payload, "заметки")
                } catch (e: Exception) {
                    syncFailures += e
                    null
                }
            }
        val noteTypes = setOf(
            SyncTombstoneType.BOOKMARK,
            SyncTombstoneType.QUOTE,
            SyncTombstoneType.QUOTE_CARD,
        )
        val tombstones = SyncMerge.mergeTombstones(
            local.tombstones,
            quoteCards.data.value.tombstones,
            *remotes.map { it.tombstones }.toTypedArray(),
        )
        val bookmarks = SyncMerge.mergeBookmarks(local.bookmarks, remotes.map { it.bookmarks }, tombstones)
        val quotes = SyncMerge.mergeQuotes(local.quotes, remotes.map { it.quotes }, tombstones)
        val mergedCards = SyncMerge.mergeQuoteCards(localCards, remotes.map { it.quoteCards }, tombstones)

        val remoteCardHashes = mutableMapOf<String, String>()
        val remoteBgHashes = mutableMapOf<String, String>()
        remotes.forEach { snapshot ->
            snapshot.assetHashes.forEach { (key, hash) ->
                when {
                    key.startsWith("card:") -> remoteCardHashes[key.removePrefix("card:")] = hash
                    key.startsWith("bg:") -> remoteBgHashes[key.removePrefix("bg:")] = hash
                }
            }
        }
        val remoteFiles = files.associateBy { it.name }.toMutableMap()

        val localCardById = localCards.associateBy { it.id }
        val finalCards = mutableListOf<QuoteCard>()
        val finalCardHashes = mutableMapOf<String, String>()
        val finalBgHashes = mutableMapOf<String, String>()
        // id карточки становится именем PNG-файла: чужие снапшоты не должны приносить пути.
        mergedCards.filter { isSafeSyncId(it.id) }.forEach { original ->
            val card = original
            val png = quoteCards.imageFile(card)
            val localCard = localCardById[card.id]
            val localWins = localCard != null && localCard.updatedAt >= original.updatedAt
            val localHash = localCardHashes[card.id]
            val remoteHash = remoteCardHashes[card.id]
            val cardHash = when {
                localWins && localHash != null -> localHash
                remoteHash != null -> remoteHash
                localHash != null -> localHash
                else -> null
            }
            if (cardHash != null) {
                val ok = png.isFile && DriveSyncCrypto.sha256Hex(png) == cardHash
                if (!ok) {
                    val tmp = client.newTempFile("card")
                    try {
                        downloadBinaryAsset(client, "$PREFIX_CARD$cardHash", tmp, cardHash, password, remoteFiles)
                        val currentPngHash = if (png.isFile) DriveSyncCrypto.sha256Hex(png) else null
                        // Не перезаписываем PNG, который изменили во время синхронизации.
                        if (currentPngHash == localHash) {
                            quoteCards.writeCardImage(card, tmp.readBytes())
                        }
                    } finally {
                        tmp.delete()
                    }
                }
                if (png.isFile) {
                    finalCardHashes[card.id] = DriveSyncCrypto.sha256Hex(png)
                }
            }

            val bgFile = backgroundFile(card)
            if (bgFile != null) {
                val bgName = bgFile.name
                val bgLocalHash = localBgHashes[bgName]
                val bgRemoteHash = remoteBgHashes[bgName]
                val expected = when {
                    bgLocalHash != null && (localWins || bgLocalHash == bgRemoteHash) -> bgLocalHash
                    bgRemoteHash != null -> bgRemoteHash
                    else -> bgLocalHash
                }
                if (expected != null) {
                    val ok = bgFile.exists() && DriveSyncCrypto.sha256Hex(bgFile) == expected
                    if (!ok) {
                        val tmp = client.newTempFile("bg")
                        try {
                            downloadBinaryAsset(client, "$PREFIX_BG$expected", tmp, expected, password, remoteFiles)
                            val currentBgHash = if (bgFile.exists()) DriveSyncCrypto.sha256Hex(bgFile) else null
                            if (currentBgHash == bgLocalHash) {
                                quoteCards.writeBackground(bgName, tmp.readBytes())
                            }
                        } finally {
                            tmp.delete()
                        }
                    }
                    val after = quoteCards.backgroundFileByName(bgName)
                    if (after != null && after.exists()) {
                        finalBgHashes[bgName] = DriveSyncCrypto.sha256Hex(after)
                    }
                }
            }
            finalCards += card
        }

        // Финальный merge с актуальным состоянием: заметки/карточки, созданные
        // или удалённые во время сетевой части, не должны потеряться.
        val notesNow = notesStore.data.value
        val cardsNow = quoteCards.cardsSnapshot()
        val finalTombstones = SyncMerge.mergeTombstones(
            tombstones,
            notesNow.tombstones,
            quoteCards.data.value.tombstones,
        )
        val finalBookmarks = SyncMerge.mergeBookmarks(notesNow.bookmarks, listOf(bookmarks), finalTombstones)
        val finalQuotes = SyncMerge.mergeQuotes(notesNow.quotes, listOf(quotes), finalTombstones)
        val finalCardsNow = SyncMerge.mergeQuoteCards(cardsNow, listOf(finalCards), finalTombstones)
        val bookmarkTombstones = finalTombstones.filter {
            it.type == SyncTombstoneType.BOOKMARK || it.type == SyncTombstoneType.QUOTE
        }
        notesStore.replaceAll(
            notesNow.copy(bookmarks = finalBookmarks, quotes = finalQuotes, tombstones = bookmarkTombstones),
        )
        quoteCards.replaceAll(
            finalCardsNow,
            finalTombstones.filter { it.type == SyncTombstoneType.QUOTE_CARD },
        )
        val finalCardIds = finalCardsNow.map { it.id }.toSet()
        localCards.filter { it.id !in finalCardIds }.forEach {
            quoteCards.deleteCardImage(it)
        }

        // После скачивания пересчитываем хэши по фактическим файлам и выгружаем
        // недостающие PNG и фоны в appDataFolder (в бинарном формате с заголовком).
        finalCardsNow.forEach { card ->
            val png = quoteCards.imageFile(card)
            if (png.isFile) {
                val hash = DriveSyncCrypto.sha256Hex(png)
                finalCardHashes[card.id] = hash
                uploadBinaryAsset(client, "$PREFIX_CARD$hash", png, password, remoteFiles, reencryptAssets)
            }
            val bg = backgroundFile(card)
            if (bg != null && bg.isFile) {
                val hash = DriveSyncCrypto.sha256Hex(bg)
                finalBgHashes[bg.name] = hash
                uploadBinaryAsset(client, "$PREFIX_BG$hash", bg, password, remoteFiles, reencryptAssets)
            }
        }
        val assetHashes = buildMap {
            finalCardHashes.forEach { (id, hash) -> put("card:$id", hash) }
            finalBgHashes.forEach { (name, hash) -> put("bg:$name", hash) }
        }
        val snapshot = NotesSnapshot(
            bookmarks = finalBookmarks,
            quotes = finalQuotes,
            quoteCards = finalCardsNow,
            tombstones = finalTombstones.filter { it.type in noteTypes },
            assetHashes = assetHashes,
        )
        uploadText(client, files, KIND_NOTES, json.encodeToString(snapshot), deviceId, password)
    }

    // -----------------------------------------------------------------------------------------
    // Статистика и достижения
    // -----------------------------------------------------------------------------------------

    private fun syncStats(
        client: DriveClient,
        files: List<DriveSyncFile>,
        deviceId: String,
        password: String?,
    ) {
        val remotes = readPayloads(client, files, KIND_STATS, deviceId, password)
            .mapNotNull { payload ->
                try {
                    decodeOrThrow<StatsSnapshot>(payload, "статистика").progress
                } catch (e: Exception) {
                    syncFailures += e
                    null
                }
            }
        val merged = statsStore.mergeData(remotes)
        uploadText(
            client,
            files,
            KIND_STATS,
            json.encodeToString(StatsSnapshot(merged)),
            deviceId,
            password,
        )
    }

    // -----------------------------------------------------------------------------------------
    // Общие операции с файлами
    // -----------------------------------------------------------------------------------------

    private fun uploadText(
        client: DriveClient,
        files: List<DriveSyncFile>,
        kind: String,
        payload: String,
        deviceId: String,
        password: String?,
    ) {
        val name = "$FILE_PREFIX$kind.$deviceId.json"
        val existing = files.firstOrNull { it.name == name }
        val envelope = DriveSyncCrypto.encryptEnvelope(
            kind = kind,
            deviceId = deviceId,
            updatedAt = System.currentTimeMillis(),
            payloadJson = payload,
            password = password,
        )
        val tmp = client.newTempFile("sync_$kind")
        try {
            tmp.writeText(DriveSyncCrypto.encodeEnvelope(envelope))
            client.uploadFile(name, tmp, "application/json", existing?.id)
        } finally {
            tmp.delete()
        }
    }

    private fun uploadBinaryAsset(
        client: DriveClient,
        name: String,
        source: File,
        password: String?,
        files: MutableMap<String, DriveSyncFile>,
        force: Boolean = false,
    ) {
        val existing = files[name]
        if (!force && existing != null) return
        val encrypted = client.newTempFile("upload")
        try {
            DriveSyncCrypto.encryptBinary(source, encrypted, password)
            val uploaded = client.uploadFile(name, encrypted, "application/octet-stream", existing?.id)
            files[name] = uploaded.copy(name = name)
        } finally {
            encrypted.delete()
        }
    }

    private fun downloadBinaryAsset(
        client: DriveClient,
        name: String,
        target: File,
        expectedHash: String,
        password: String?,
        files: MutableMap<String, DriveSyncFile>,
    ) {
        val remote = lookupRemoteFile(client, name, files)
            ?: throw DriveHttpException(404, "В Google Диске нет файла $name")
        target.parentFile?.mkdirs()
        val encrypted = client.newTempFile("download")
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

    private fun lookupRemoteFile(
        client: DriveClient,
        name: String,
        files: MutableMap<String, DriveSyncFile>,
    ): DriveSyncFile? {
        files[name]?.let { return it }
        val found = runCatching { client.listFiles(name).firstOrNull { it.name == name } }
            .getOrNull() ?: return null
        files[name] = found
        return found
    }

    /** Читает и расшифровывает чужие снапшоты нужного вида. */
    private fun readEnvelopeData(
        client: DriveClient,
        files: List<DriveSyncFile>,
        kind: String,
        deviceId: String,
        password: String?,
    ): List<SyncEnvelopeData> = files
        .filter {
            it.name.startsWith("$FILE_PREFIX$kind.") &&
                it.name.endsWith(".json") &&
                it.name != "$FILE_PREFIX$kind.$deviceId.json"
        }
        .sortedBy { it.name }
        .mapNotNull { file ->
            try {
                val envelope = DriveSyncCrypto.decodeEnvelope(client.downloadText(file.id))
                val data = DriveSyncCrypto.decryptEnvelope(envelope, password)
                if (data.kind != kind) {
                    throw SyncDecryptionException("Неожиданный тип файла синхронизации: ${data.kind}")
                }
                data
            } catch (e: Exception) {
                syncFailures += e
                null
            }
        }

    /** Читает и расшифровывает полезную нагрузку чужих снапшотов нужного вида. */
    private fun readPayloads(
        client: DriveClient,
        files: List<DriveSyncFile>,
        kind: String,
        deviceId: String,
        password: String?,
    ): List<String> = readEnvelopeData(client, files, kind, deviceId, password).map { it.payload }

    private fun documentIds(book: Book): List<String> {
        val file = library.booksFile(book)
        if (!file.exists()) return emptyList()
        val key = DocumentKey(book.sourceFileName, file.length(), file.lastModified())
        documentCache[book.id]?.takeIf { it.first == key }?.let { return it.second }
        // Пишем все варианты идентификаторов (содержимое и имя файла), чтобы книга
        // находилась независимо от выбранного способа опознания на Android.
        val ids = (KosyncDocument.documentIds(book, file, KosyncChecksum.Content) +
            KosyncDocument.documentIds(book, file, KosyncChecksum.FileName)).distinct()
        documentCache[book.id] = key to ids
        return ids
    }

    private inline fun <reified T> decodeOrThrow(payload: String, what: String): T = try {
        json.decodeFromString<T>(payload)
    } catch (e: Exception) {
        throw SyncDecryptionException("Повреждённые данные: $what", e)
    }

    companion object {
        const val FILE_PREFIX = "murreader."
        private const val KIND_LIBRARY = "library"
        private const val KIND_SETTINGS = "settings"
        private const val KIND_PROGRESS = "progress"
        private const val KIND_STATS = "stats"
        private const val KIND_NOTES = "notes"
        private const val PREFIX_BOOK = "murreader.book."
        private const val PREFIX_COVER = "murreader.cover."
        private const val PREFIX_CARD = "murreader.card."
        private const val PREFIX_BG = "murreader.bg."
    }
}
