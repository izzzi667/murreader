package com.reader.app.desktop

import com.reader.app.data.Book
import com.reader.app.data.DriveAuthRequiredException
import com.reader.app.data.DriveClient
import com.reader.app.data.DriveSyncCrypto
import com.reader.app.data.DriveSyncFile
import com.reader.app.data.KosyncChecksum
import com.reader.app.data.KosyncDocument
import com.reader.app.data.LibrarySnapshot
import com.reader.app.data.NotesSnapshot
import com.reader.app.data.ProgressData
import com.reader.app.data.ProgressSnapshot
import com.reader.app.data.QuoteCard
import com.reader.app.data.ReaderSettings
import com.reader.app.data.SettingsSnapshot
import com.reader.app.data.StatsSnapshot
import com.reader.app.data.SyncMerge
import com.reader.app.data.SyncPasswordRequiredException
import com.reader.app.data.SyncProgressRecord
import com.reader.app.data.SyncTombstone
import com.reader.app.data.SyncTombstoneType
import com.reader.app.data.SyncWrongPasswordException
import com.reader.app.data.isSafeSyncId
import com.reader.app.data.safeSyncFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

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
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val documentCache = mutableMapOf<String, List<String>>()

    suspend fun sync(onProgress: (String) -> Unit = {}): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val drive = settingsStore.current.drive
            if (drive.refreshToken.isBlank()) throw DriveAuthRequiredException()
            auth.accessToken()
            val deviceId = deviceId()
            val client = DriveClient(cacheDir = File(AppDirs.data, "cache/drive").apply { mkdirs() })
            val files = client.listFiles(FILE_PREFIX)
            val password = drive.encryptionPassword.takeIf { it.isNotBlank() }

            if (drive.syncLibrary) {
                onProgress("Библиотека…")
                syncLibrary(client, files, deviceId, password)
            }
            if (drive.syncSettings) {
                onProgress("Настройки…")
                syncSettings(drive, client, files, deviceId, password)
            }
            if (drive.syncProgress) {
                onProgress("Прогресс чтения…")
                syncProgress(client, files, deviceId, password)
            }
            if (drive.syncStats) {
                onProgress("Статистика…")
                syncStats(client, files, deviceId, password)
            }
            if (drive.syncNotes) {
                onProgress("Заметки и фотоцитаты…")
                syncNotes(client, files, deviceId, password)
            }

            val summary = "Синхронизировано в " +
                SimpleDateFormat("HH:mm", Locale("ru")).format(Date())
            settingsStore.update {
                it.copy(drive = it.drive.copy(lastSyncAt = System.currentTimeMillis(), lastSyncResult = summary))
            }
            summary
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /** Быстрая синхронизация только прогресса чтения — для открытия книги и фоновой отправки. */
    suspend fun syncProgressNow(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val drive = settingsStore.current.drive
            if (drive.refreshToken.isBlank()) throw DriveAuthRequiredException()
            if (!drive.syncProgress) return@runCatching "Прогресс не выбран для синхронизации"
            auth.accessToken()
            val deviceId = deviceId()
            val client = DriveClient(cacheDir = File(AppDirs.data, "cache/drive").apply { mkdirs() })
            val files = client.listFiles(FILE_PREFIX)
            val password = drive.encryptionPassword.takeIf { it.isNotBlank() }
            syncProgress(client, files, deviceId, password)
            "Прогресс синхронизирован"
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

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

    private fun syncLibrary(client: DriveClient, files: List<DriveSyncFile>, deviceId: String, password: String?) {
        val localBooks = library.books.value
        val local = LibrarySnapshot(localBooks, library.tombstones(), coverHashes(localBooks))
        val remotes = readPayloads(client, files, KIND_LIBRARY, password)
            .mapNotNull { decode<LibrarySnapshot>(it) }

        val tombstones = SyncMerge.mergeTombstones(
            local.tombstones,
            *remotes.map { it.tombstones }.toTypedArray(),
        )
        val merged = SyncMerge.mergeBooks(local.books, remotes.map { it.books }, tombstones)
        library.replaceAll(merged)
        library.replaceTombstones(tombstones)

        val remoteAssets = remotes.flatMap { it.assetHashes.entries }
            .associate { it.key to it.value }
        syncLibraryFiles(client, files, merged, remoteAssets)

        val payload = LibrarySnapshot(library.books.value, tombstones, coverHashes(library.books.value))
        uploadText(client, files, KIND_LIBRARY, json.encodeToString(payload), deviceId, password)
    }

    /** Докачивает книги и обложки по хэшам и выгружает недостающие файлы. */
    private fun syncLibraryFiles(
        client: DriveClient,
        files: List<DriveSyncFile>,
        books: List<Book>,
        remoteAssets: Map<String, String>,
    ) {
        val remote = files.associateBy { it.name }.toMutableMap()
        books.forEach { original ->
            var book = original
            val target = library.booksFile(book)

            val knownHash = book.contentHash.takeIf { it.isNotBlank() }
            if (!target.exists() && knownHash != null) {
                remote["murreader.book.$knownHash"]?.let { remoteFile ->
                    val tmp = client.newTempFile("book")
                    try {
                        client.downloadToFile(remoteFile.id, tmp)
                        if (DriveSyncCrypto.sha256Hex(tmp) == knownHash) {
                            library.writeBookFile(book, tmp)
                        }
                    } finally {
                        tmp.delete()
                    }
                }
            }
            if (target.exists()) {
                val actual = DriveSyncCrypto.sha256Hex(target)
                if (book.contentHash != actual) {
                    book = book.copy(contentHash = actual, updatedAt = System.currentTimeMillis())
                    library.update(book)
                }
                if (remote["murreader.book.$actual"] == null) {
                    client.uploadFile("murreader.book.$actual", target)
                    remote["murreader.book.$actual"] = DriveSyncFile(id = "", name = "murreader.book.$actual")
                }
            }

            val cover = library.coverFile(book)
            val remoteCoverHash = remoteAssets["cover:${book.id}"]
            if (cover == null && remoteCoverHash != null) {
                remote["murreader.cover.$remoteCoverHash"]?.let { remoteFile ->
                    val tmp = client.newTempFile("cover")
                    try {
                        client.downloadToFile(remoteFile.id, tmp)
                        if (DriveSyncCrypto.sha256Hex(tmp) == remoteCoverHash) {
                            library.writeCoverFile("${book.id}.img", tmp.readBytes())
                            library.update(book.copy(coverFileName = "${book.id}.img", updatedAt = System.currentTimeMillis()))
                        }
                    } finally {
                        tmp.delete()
                    }
                }
            } else if (cover != null) {
                val coverHash = DriveSyncCrypto.sha256Hex(cover)
                if (remote["murreader.cover.$coverHash"] == null) {
                    client.uploadFile("murreader.cover.$coverHash", cover)
                    remote["murreader.cover.$coverHash"] = DriveSyncFile(id = "", name = "murreader.cover.$coverHash")
                }
            }
        }
    }

    private fun coverHashes(books: List<Book>): Map<String, String> = books.mapNotNull { book ->
        library.coverFile(book)?.let { "cover:${book.id}" to DriveSyncCrypto.sha256Hex(it) }
    }.toMap()

    // -----------------------------------------------------------------------------------------
    // Прогресс
    // -----------------------------------------------------------------------------------------

    private fun syncProgress(client: DriveClient, files: List<DriveSyncFile>, deviceId: String, password: String?) {
        val local = progressRecords()
        val remotes = readPayloads(client, files, KIND_PROGRESS, password)
            .mapNotNull { decode<ProgressSnapshot>(it) }
        val merged = mergeProgressRecords(local, remotes.map { it.records })
        merged.forEach(::applyProgressRecord)
        uploadText(
            client,
            files,
            KIND_PROGRESS,
            json.encodeToString(ProgressSnapshot(progressRecords())),
            deviceId,
            password,
        )
    }

    private fun progressRecords(): List<SyncProgressRecord> =
        progressStore.all.value.map { (bookId, value) ->
            val book = library.books.value.firstOrNull { it.id == bookId }
            SyncProgressRecord(
                bookId = bookId,
                title = book?.title.orEmpty(),
                documents = book?.let(::documentIds).orEmpty(),
                scrollPosition = value.scroll,
                pagePosition = value.page,
                percent = value.percent,
                updatedAt = value.updatedAt,
                deviceId = deviceId(),
            )
        }

    private fun applyProgressRecord(record: SyncProgressRecord) {
        val position = record.preferredPosition ?: return
        val book = library.books.value.firstOrNull { it.id == record.bookId }
            ?: library.books.value.firstOrNull { candidate ->
                record.documents.any { it in documentIds(candidate) }
            }
            ?: return
        progressStore.applyRemote(book.id, position, record.percent, record.updatedAt)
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
        val local = localSettingsValues(includeCredentials)
        val base = drive.settingsSyncBase
        val remotes = readPayloads(client, files, KIND_SETTINGS, password)
            .mapNotNull { decode<SettingsSnapshot>(it) }
            .map { snapshot -> snapshot.values.filterKeys { isAllowedDesktopSetting(it, includeCredentials) } }
        var merged = local
        remotes.forEach { remote -> merged = SyncMerge.mergeSettings(base, merged, remote) }
        if (merged != local) applySyncedSettings(merged, includeCredentials)
        settingsStore.update {
            it.copy(drive = it.drive.copy(settingsSyncBase = merged))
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

    private fun isAllowedDesktopSetting(key: String, includeCredentials: Boolean): Boolean = when (key) {
        "reader" -> true
        "opds_catalogs" -> includeCredentials
        else -> false
    }

    private fun localSettingsValues(includeCredentials: Boolean): Map<String, String> {
        val settings = settingsStore.current
        return buildMap {
            put("reader", json.encodeToString(settings.reader.withoutSecrets(includeCredentials)))
            if (includeCredentials) put("opds_catalogs", json.encodeToString(settings.opdsCatalogs))
        }
    }

    private fun ReaderSettings.withoutSecrets(includeCredentials: Boolean): ReaderSettings =
        if (includeCredentials) this else copy(
            ttsApiKey = "",
            deeplApiKey = "",
            yandexApiKey = "",
            yandexFolderId = "",
            libreTranslateApiKey = "",
        )

    private fun applySyncedSettings(values: Map<String, String>, includeCredentials: Boolean) {
        val reader = values["reader"]?.let { raw ->
            runCatching { json.decodeFromString<ReaderSettings>(raw) }.getOrNull()
        }
        val opds = if (includeCredentials) {
            values["opds_catalogs"]?.let { raw ->
                runCatching { json.decodeFromString<List<com.reader.app.data.OpdsCatalog>>(raw) }.getOrNull()
            }
        } else {
            null
        }
        settingsStore.update { current ->
            var next = current
            if (reader != null) {
                next = next.copy(
                    reader = if (includeCredentials) reader else reader.copy(
                        ttsApiKey = current.reader.ttsApiKey,
                        deeplApiKey = current.reader.deeplApiKey,
                        yandexApiKey = current.reader.yandexApiKey,
                        yandexFolderId = current.reader.yandexFolderId,
                        libreTranslateApiKey = current.reader.libreTranslateApiKey,
                    ),
                )
            }
            if (opds != null) next = next.copy(opdsCatalogs = opds)
            next
        }
    }

    // -----------------------------------------------------------------------------------------
    // Заметки и фотоцитаты
    // -----------------------------------------------------------------------------------------

    private fun syncNotes(client: DriveClient, files: List<DriveSyncFile>, deviceId: String, password: String?) {
        val local = notesStore.data.value
        val localCards = quoteCards.cards
        val localCardHashes = localCards.mapNotNull { card ->
            val png = quoteCards.imageFile(card)
            if (png.isFile) card.id to DriveSyncCrypto.sha256Hex(png) else null
        }.toMap()
        fun backgroundFile(card: QuoteCard): File? = quoteCards.backgroundFile(card.backgroundId)
        val localBgHashes = localCards.mapNotNull { card ->
            backgroundFile(card)?.takeIf { it.isFile }?.let { it.name to DriveSyncCrypto.sha256Hex(it) }
        }.toMap()
        val remotes = readPayloads(client, files, KIND_NOTES, password)
            .mapNotNull { decode<NotesSnapshot>(it) }
        val noteTypes = setOf(SyncTombstoneType.BOOKMARK, SyncTombstoneType.QUOTE, SyncTombstoneType.QUOTE_CARD)
        val tombstones = SyncMerge.mergeTombstones(
            local.tombstones,
            quoteCards.data.value.tombstones,
            *remotes.map { it.tombstones }.toTypedArray(),
        )
        val bookmarkTombstones = tombstones.filter { it.type in setOf(SyncTombstoneType.BOOKMARK, SyncTombstoneType.QUOTE) }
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
        val remoteFiles = files.associateBy { it.name }
        fun downloadAsset(name: String, target: File): Boolean {
            val remote = remoteFiles[name] ?: return false
            val tmp = client.newTempFile("sync_asset")
            return try {
                client.downloadToFile(remote.id, tmp)
                target.parentFile?.mkdirs()
                tmp.copyTo(target, overwrite = true)
                restrictToOwner(target)
                true
            } catch (e: Exception) {
                false
            } finally {
                tmp.delete()
            }
        }

        val localCardById = localCards.associateBy { it.id }
        val finalCards = ArrayList<QuoteCard>()
        val finalCardHashes = mutableMapOf<String, String>()
        val finalBgHashes = mutableMapOf<String, String>()
        mergedCards.filter { isSafeSyncId(it.id) }.forEach { card ->
            val png = quoteCards.imageFile(card)
            val localCard = localCardById[card.id]
            val localWins = localCard != null && localCard.updatedAt >= card.updatedAt
            val localHash = localCardHashes[card.id]
            val remoteHash = remoteCardHashes[card.id]
            val expected = when {
                localWins && localHash != null -> localHash
                remoteHash != null -> remoteHash
                else -> localHash
            }
            if (expected != null) {
                val ok = png.isFile && DriveSyncCrypto.sha256Hex(png) == expected
                if (!ok) downloadAsset("$PREFIX_CARD$expected", png)
                if (png.isFile) finalCardHashes[card.id] = DriveSyncCrypto.sha256Hex(png)
            }
            val bg = backgroundFile(card)
            if (bg != null) {
                val bgLocal = localBgHashes[bg.name]
                val bgRemote = remoteBgHashes[bg.name]
                val expectedBg = when {
                    bgLocal != null && (localWins || bgLocal == bgRemote) -> bgLocal
                    bgRemote != null -> bgRemote
                    else -> bgLocal
                }
                if (expectedBg != null) {
                    val ok = bg.isFile && DriveSyncCrypto.sha256Hex(bg) == expectedBg
                    if (!ok) downloadAsset("$PREFIX_BG$expectedBg", bg)
                    if (bg.isFile) finalBgHashes[bg.name] = DriveSyncCrypto.sha256Hex(bg)
                }
            }
            finalCards += card
        }
        notesStore.replaceAll(
            local.copy(bookmarks = bookmarks, quotes = quotes, tombstones = bookmarkTombstones),
        )
        quoteCards.replaceAll(
            finalCards,
            tombstones.filter { it.type == SyncTombstoneType.QUOTE_CARD },
        )
        localCards.filter { it.id !in finalCards.map { c -> c.id }.toSet() }.forEach {
            quoteCards.deleteCardImage(it.id)
        }

        // Выгружаем недостающие PNG и фоны в appDataFolder.
        finalCards.forEach { card ->
            val png = quoteCards.imageFile(card)
            if (png.isFile) {
                val hash = finalCardHashes[card.id] ?: DriveSyncCrypto.sha256Hex(png)
                finalCardHashes[card.id] = hash
                val name = "$PREFIX_CARD$hash"
                if (name !in remoteFiles) client.uploadFile(name, png)
            }
            val bg = backgroundFile(card)
            if (bg != null && bg.isFile) {
                val hash = finalBgHashes[bg.name] ?: DriveSyncCrypto.sha256Hex(bg)
                finalBgHashes[bg.name] = hash
                val name = "$PREFIX_BG$hash"
                if (name !in remoteFiles) client.uploadFile(name, bg)
            }
        }
        val assetHashes = buildMap {
            finalCardHashes.forEach { (id, hash) -> put("card:$id", hash) }
            finalBgHashes.forEach { (name, hash) -> put("bg:$name", hash) }
        }
        val snapshot = NotesSnapshot(
            bookmarks = bookmarks,
            quotes = quotes,
            quoteCards = finalCards,
            tombstones = tombstones.filter { it.type in noteTypes },
            assetHashes = assetHashes,
        )
        uploadText(client, files, KIND_NOTES, json.encodeToString(snapshot), deviceId, password)
    }

    // -----------------------------------------------------------------------------------------
    // Статистика и достижения
    // -----------------------------------------------------------------------------------------

    private fun syncStats(client: DriveClient, files: List<DriveSyncFile>, deviceId: String, password: String?) {
        val remotes = readPayloads(client, files, KIND_STATS, password)
            .mapNotNull { decode<StatsSnapshot>(it) }
            .map { it.progress }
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

    /** Читает и расшифровывает снапшоты нужного вида; битые файлы пропускаются. */
    private fun readPayloads(
        client: DriveClient,
        files: List<DriveSyncFile>,
        kind: String,
        password: String?,
    ): List<String> = files
        .filter { it.name.startsWith("$FILE_PREFIX$kind.") && it.name.endsWith(".json") }
        .mapNotNull { file ->
            try {
                val envelope = DriveSyncCrypto.decodeEnvelope(client.downloadText(file.id))
                DriveSyncCrypto.decryptEnvelope(envelope, password).payload
            } catch (e: SyncPasswordRequiredException) {
                throw e
            } catch (e: SyncWrongPasswordException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }

    private fun documentIds(book: Book): List<String> = documentCache.getOrPut(book.id) {
        val file = library.booksFile(book)
        if (!file.exists()) emptyList() else KosyncDocument.documentIds(book, file, KosyncChecksum.Content)
    }

    private inline fun <reified T> decode(payload: String): T? =
        runCatching { json.decodeFromString<T>(payload) }.getOrNull()

    companion object {
        const val FILE_PREFIX = "murreader."
        private const val KIND_LIBRARY = "library"
        private const val KIND_SETTINGS = "settings"
        private const val KIND_PROGRESS = "progress"
        private const val KIND_STATS = "stats"
        private const val KIND_NOTES = "notes"
        private const val PREFIX_CARD = "murreader.card."
        private const val PREFIX_BG = "murreader.bg."
    }
}
