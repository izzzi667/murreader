package com.reader.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Типы записей, для которых хранятся надгробия удаления при синхронизации. */
object SyncTombstoneType {
    const val BOOK = "book"
    const val BOOKMARK = "bookmark"
    const val QUOTE = "quote"
    const val QUOTE_CARD = "quote_card"
}

/** Удалённая запись: не даёт ей «воскреснуть» с другого устройства. */
@Serializable
data class SyncTombstone(
    val type: String,
    val id: String,
    val deletedAt: Long,
)

/** Прогресс одной книги в формате, пригодном для обмена между устройствами. */
@Serializable
data class SyncProgressRecord(
    val bookId: String = "",
    val title: String = "",
    /** Идентификаторы файла: общие для KOReader/Grimmory md5 и локальный id. */
    val documents: List<String> = emptyList(),
    val scrollPosition: BookPosition? = null,
    val pagePosition: BookPosition? = null,
    val percent: Float = 0f,
    val updatedAt: Long = 0L,
    val deviceId: String = "",
) {
    /** Позиция для текущего режима: постраничная, если она есть, иначе прокрутка. */
    val preferredPosition: BookPosition?
        get() = pagePosition ?: scrollPosition
}

@Serializable
data class ProgressSnapshot(
    val records: List<SyncProgressRecord> = emptyList(),
)

/** Статистика активности и достижения: слияние описано в [SyncMerge.mergeProgressData]. */
@Serializable
data class StatsSnapshot(
    val progress: ProgressData = ProgressData(),
)

@Serializable
data class LibrarySnapshot(
    val books: List<Book> = emptyList(),
    val tombstones: List<SyncTombstone> = emptyList(),
    /** Хэши обложек: ключ `cover:<bookId>`. */
    val assetHashes: Map<String, String> = emptyMap(),
)

@Serializable
data class SettingsSnapshot(
    val values: Map<String, String> = emptyMap(),
)

/** Снапшот настроек другого устройства с временем его последней загрузки. */
data class RemoteSettingsSnapshot(
    val deviceId: String,
    val updatedAt: Long,
    val values: Map<String, String>,
)

@Serializable
data class NotesSnapshot(
    val bookmarks: Map<String, List<Bookmark>> = emptyMap(),
    val quotes: Map<String, List<Quote>> = emptyMap(),
    val quoteCards: List<QuoteCard> = emptyList(),
    val tombstones: List<SyncTombstone> = emptyList(),
    /** Хэши картинок: `card:<id>` и `bg:<имя файла>`. */
    val assetHashes: Map<String, String> = emptyMap(),
)

/** Чистые функции слияния синхронизируемых данных (покрываются JVM-тестами). */
object SyncMerge {

    fun mergeTombstones(vararg lists: List<SyncTombstone>): List<SyncTombstone> {
        val merged = mutableMapOf<Pair<String, String>, Long>()
        lists.forEach { list ->
            list.forEach { tombstone ->
                val key = tombstone.type to tombstone.id
                val old = merged[key] ?: 0L
                if (tombstone.deletedAt >= old) merged[key] = tombstone.deletedAt
            }
        }
        return merged.map { (key, time) -> SyncTombstone(key.first, key.second, time) }
    }

    fun tombstoneMap(tombstones: List<SyncTombstone>): Map<Pair<String, String>, Long> =
        tombstones.associate { (it.type to it.id) to it.deletedAt }

    private fun isDeleted(tombstones: Map<Pair<String, String>, Long>, type: String, id: String, updatedAt: Long): Boolean {
        val deletedAt = tombstones[type to id] ?: return false
        return deletedAt >= updatedAt
    }

    private fun effectiveUpdated(updatedAt: Long, createdAt: Long): Long =
        maxOf(updatedAt, createdAt)

    fun mergeBookmarks(
        local: Map<String, List<Bookmark>>,
        remotes: List<Map<String, List<Bookmark>>>,
        tombstones: List<SyncTombstone>,
    ): Map<String, List<Bookmark>> =
        mergeAnnotations(
            type = SyncTombstoneType.BOOKMARK,
            localMap = local.mapValues { it.value.toList<Any>() },
            remoteMaps = remotes.map { m -> m.mapValues { it.value.toList<Any>() } },
            tombstones = tombstones,
            idOf = { (it as Bookmark).id },
            timeOf = { (it as Bookmark).let { b -> effectiveUpdated(b.updatedAt, b.createdAt) } },
        ).mapValues { (_, list) -> list.map { it as Bookmark }.sortedBy { it.createdAt } }

    private fun mergeAnnotations(
        type: String,
        localMap: Map<String, List<Any>>,
        remoteMaps: List<Map<String, List<Any>>>,
        tombstones: List<SyncTombstone>,
        idOf: (Any) -> String,
        timeOf: (Any) -> Long,
    ): Map<String, List<Any>> {
        val deleted = tombstoneMap(tombstones)
        val chosen = mutableMapOf<String, Pair<String, Any>>()
        fun add(map: Map<String, List<Any>>) {
            map.forEach { (bookKey, list) ->
                list.forEach { item ->
                    val id = idOf(item)
                    val old = chosen[id]?.second
                    val itemTime = timeOf(item)
                    // При равном времени выбор должен быть одинаковым на всех
                    // устройствах независимо от порядка снапшотов: сравниваем
                    // стабильное строковое представление записи.
                    val wins = old == null ||
                        itemTime > timeOf(old) ||
                        (itemTime == timeOf(old) && item.toString() >= old.toString())
                    if (wins) {
                        chosen[id] = bookKey to item
                    }
                }
            }
        }
        add(localMap)
        remoteMaps.forEach(::add)
        return chosen.values
            .filterNot { (_, item) -> isDeleted(deleted, type, idOf(item), timeOf(item)) }
            .groupBy({ it.first }, { it.second })
    }

    fun mergeQuotes(
        local: Map<String, List<Quote>>,
        remotes: List<Map<String, List<Quote>>>,
        tombstones: List<SyncTombstone>,
    ): Map<String, List<Quote>> =
        mergeAnnotations(
            type = SyncTombstoneType.QUOTE,
            localMap = local.mapValues { it.value.toList<Any>() },
            remoteMaps = remotes.map { m -> m.mapValues { it.value.toList<Any>() } },
            tombstones = tombstones,
            idOf = { (it as Quote).id },
            timeOf = { (it as Quote).let { q -> effectiveUpdated(q.updatedAt, q.createdAt) } },
        ).mapValues { (_, list) -> list.map { it as Quote }.sortedBy { it.createdAt } }

    fun mergeQuoteCards(
        local: List<QuoteCard>,
        remotes: List<List<QuoteCard>>,
        tombstones: List<SyncTombstone>,
    ): List<QuoteCard> {
        val deleted = tombstoneMap(tombstones)
        val chosen = mutableMapOf<String, QuoteCard>()
        fun add(list: List<QuoteCard>) {
            list.forEach { card ->
                val old = chosen[card.id]
                val cardTime = effectiveUpdated(card.updatedAt, card.createdAt)
                val wins = old == null ||
                    cardTime > effectiveUpdated(old.updatedAt, old.createdAt) ||
                    (cardTime == effectiveUpdated(old.updatedAt, old.createdAt) &&
                        card.toString() >= old.toString())
                if (wins) {
                    chosen[card.id] = card
                }
            }
        }
        add(local)
        remotes.forEach(::add)
        return chosen.values
            .filterNot {
                isDeleted(
                    deleted,
                    SyncTombstoneType.QUOTE_CARD,
                    it.id,
                    effectiveUpdated(it.updatedAt, it.createdAt),
                )
            }
            .sortedBy { it.createdAt }
    }

    /**
     * Хэш файла карточки/фона, который должен стать итогом синхронизации.
     * [initialLocalHash] снят до слияния, [currentLocalHash] — прямо сейчас.
     * Изменённый во время синхронизации локальный файл всегда важнее снапшота.
     */
    fun selectSyncedAssetHash(
        localWins: Boolean,
        initialLocalHash: String?,
        remoteHash: String?,
        currentLocalHash: String?,
    ): String? {
        val changedDuringSync = currentLocalHash != initialLocalHash
        return when {
            changedDuringSync -> currentLocalHash
            localWins && initialLocalHash != null -> initialLocalHash
            remoteHash != null -> remoteHash
            initialLocalHash != null -> initialLocalHash
            else -> null
        }
    }

    /** Скачанный файл можно писать, только если локальный не менялся с начала синхронизации. */
    fun canReplaceSyncedAsset(initialLocalHash: String?, currentLocalHash: String?): Boolean =
        currentLocalHash == initialLocalHash

    fun mergeBooks(
        local: List<Book>,
        remotes: List<List<Book>>,
        tombstones: List<SyncTombstone>,
    ): List<Book> {
        val deleted = tombstoneMap(tombstones)
        val chosen = mutableMapOf<String, Book>()
        fun add(list: List<Book>) {
            list.forEach { book ->
                val old = chosen[book.id]
                val bookTime = effectiveUpdated(book.updatedAt, book.addedAt)
                val wins = old == null ||
                    bookTime > effectiveUpdated(old.updatedAt, old.addedAt) ||
                    (bookTime == effectiveUpdated(old.updatedAt, old.addedAt) &&
                        book.toString() >= old.toString())
                if (wins) {
                    chosen[book.id] = book
                }
            }
        }
        add(local)
        remotes.forEach(::add)
        return chosen.values
            .filterNot {
                isDeleted(
                    deleted,
                    SyncTombstoneType.BOOK,
                    it.id,
                    effectiveUpdated(it.updatedAt, it.addedAt),
                )
            }
            .sortedByDescending { it.addedAt }
    }

    /**
     * Трёхстороннее слияние настроек: [base] — то, что было при прошлой синхронизации.
     * Если ключ менялся только на одной стороне, берётся изменённое значение; если
     * обе стороны изменили его по-разному — остаётся локальное (пользователь только что
     * был в приложении). Отсутствие ключа означает удаление.
     */
    fun mergeSettings(
        base: Map<String, String>,
        local: Map<String, String>,
        remote: Map<String, String>,
    ): Map<String, String> {
        val keys = base.keys + local.keys + remote.keys
        val result = mutableMapOf<String, String>()
        keys.forEach { key ->
            val b = base[key]
            val l = local[key]
            val r = remote[key]
            val chosen = when {
                l == r -> l
                l == b -> r
                r == b -> l
                else -> l
            }
            if (chosen != null) result[key] = chosen
        }
        return result
    }

    /**
     * Сливает снапшоты настроек других устройств, пропуская неизменившиеся
     * с прошлой синхронизации. Иначе давно не запускавшееся устройство со своей
     * старой копией выглядело бы как свежее изменение и откатывало бы
     * локальные настройки при каждой синхронизации.
     */
    fun mergeSettingsSnapshots(
        base: Map<String, String>,
        local: Map<String, String>,
        seen: Map<String, Long>,
        remotes: List<RemoteSettingsSnapshot>,
    ): Pair<Map<String, String>, Map<String, Long>> {
        var merged = local
        val nextSeen = seen.toMutableMap()
        // Порядок применения снапшотов не должен зависеть от порядка листинга
        // файлов в Drive: иначе при конфликте двух устройств результат разный.
        remotes.sortedBy { it.deviceId.ifBlank { "time:${it.updatedAt}" } }.forEach { remote ->
            val key = remote.deviceId.ifBlank { "time:${remote.updatedAt}" }
            if (seen[key] == remote.updatedAt) return@forEach
            merged = mergeSettings(base, merged, remote.values)
            nextSeen[key] = remote.updatedAt
        }
        return merged to nextSeen
    }

    /** Совпадают ли записи прогресса по общему идентификатору файла или id книги. */
    fun progressMatches(a: SyncProgressRecord, b: SyncProgressRecord): Boolean {
        if (a.bookId.isNotEmpty() && a.bookId == b.bookId) return true
        val docs = a.documents.toSet()
        return docs.isNotEmpty() && b.documents.any { it in docs }
    }

    /** Выбирает самую свежую запись прогресса среди подходящих по идентификатору. */
    fun newestProgress(
        candidates: List<SyncProgressRecord>,
        targetDocuments: Set<String>,
        targetBookId: String,
    ): SyncProgressRecord? =
        candidates.filter { record ->
            (targetBookId.isNotEmpty() && record.bookId == targetBookId) ||
                (targetDocuments.isNotEmpty() && record.documents.any { it in targetDocuments })
        }.maxByOrNull { it.updatedAt }

    /**
     * Слияние статистики активности и достижений.
     *
     * Снапшоты хранят накопленные значения каждого устройства, поэтому секунды
     * не складываются (одно и то же чтение удвоилось бы при повторном слиянии):
     * по каждому дню берётся максимум, наборы книг объединяются, флаги ночи/утра
     * складываются по «или». Открытые достижения объединяются с самым ранним
     * временем открытия, счётчики — объединением множеств.
     *
     * Сброс статистики передаётся через [ProgressData.resetAt]: источники,
     * записанные до последнего сброса, при слиянии отбрасываются целиком.
     */
    fun mergeProgressData(local: ProgressData, remotes: List<ProgressData>): ProgressData {
        val all = listOf(local) + remotes
        val resetAt = all.maxOf { it.resetAt }
        val fresh = all.filter { it.resetAt >= resetAt }
        val days = mutableMapOf<String, DayStats>()
        fresh.forEach { data ->
            data.days.forEach { (date, day) ->
                days[date] = days[date]?.let { mergeDay(it, day) } ?: day
            }
        }
        val unlocked = mutableMapOf<String, Long>()
        fresh.forEach { data ->
            data.unlocked.forEach { (id, at) ->
                unlocked[id] = minOf(unlocked[id] ?: at, at)
            }
        }
        val counters = ProgressCounters(
            features = fresh.flatMap { it.counters.features }.toSet(),
            finishedBooks = fresh.flatMap { it.counters.finishedBooks }.toSet(),
            readBooks = fresh.flatMap { it.counters.readBooks }.toSet(),
            authors = fresh.flatMap { it.counters.authors }.toSet(),
            formats = fresh.flatMap { it.counters.formats }.toSet(),
        )
        return ProgressData(
            version = fresh.maxOf { it.version },
            days = days,
            unlocked = unlocked,
            counters = counters,
            resetAt = resetAt,
        )
    }

    private fun mergeDay(a: DayStats, b: DayStats): DayStats = DayStats(
        readSeconds = maxOf(a.readSeconds, b.readSeconds),
        listenSeconds = maxOf(a.listenSeconds, b.listenSeconds),
        appSeconds = maxOf(a.appSeconds, b.appSeconds),
        books = a.books + b.books,
        night = a.night || b.night,
        morning = a.morning || b.morning,
    )
}

/** Простой компонент пути: не пустой, не `.`/`..`, без разделителей и NUL. */
fun isSafeSyncFileName(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." &&
        !name.contains('/') && !name.contains('\\') && !name.contains('\u0000')

/**
 * Имя файла из синхронизированных данных: только простой компонент пути.
 * Всё, что может выйти из каталога (разделители, `..`, NUL), заменяется запасным именем.
 */
fun safeSyncFileName(name: String?, fallback: String): String {
    val trimmed = name?.trim().orEmpty()
    return if (isSafeSyncFileName(trimmed)) trimmed else fallback
}

/** Идентификатор из снапшота безопасно использовать как часть имени файла и ключа. */
fun isSafeSyncId(id: String): Boolean = isSafeSyncFileName(id)

/** Ключи DataStore, которые относятся к настройкам (а не к прогрессу/заметкам/служебным данным). */
object SyncKeys {

    val CREDENTIAL_KEYS = setOf(
        "deepl_api_key",
        "yandex_api_key",
        "libre_translate_api_key",
        "tts_api_key",
        "kosync_settings",
        "opds_catalogs",
    )

    private val UUID_REGEX =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val PROGRESS_PREFIXES = listOf("position_", "page_position_", "progress_time_", "percent_")
    private val PROGRESS_ID_PREFIXES = listOf("progress_", "page_")
    private val NOTE_PREFIXES = listOf("bookmarks_", "quotes_")
    private val EXCLUDED_EXACT = setOf(
        "quote_cards",
        "last_book_id",
        "kosync_device_id",
        "kosync_pending_push",
        "sync_tombstones",
        "drive_sync_base_settings",
        // Служебные ключи проверки обновлений привязаны к устройству.
        "updates_last_check_at",
        "updates_skipped_version",
    )
    private const val DRIVE_PREFIX = "drive_sync_"

    fun isCredentialKey(name: String): Boolean = name in CREDENTIAL_KEYS

    fun isSyncableSettingKey(name: String): Boolean {
        if (name in EXCLUDED_EXACT) return false
        if (name.startsWith(DRIVE_PREFIX)) return false
        if (PROGRESS_PREFIXES.any { name.startsWith(it) }) return false
        if (NOTE_PREFIXES.any { name.startsWith(it) }) return false
        // page_turn/page_margin_* и progress_display — настройки, а page_<uuid>/progress_<uuid> — прогресс.
        if (PROGRESS_ID_PREFIXES.any { prefix ->
                name.startsWith(prefix) && UUID_REGEX.matches(name.removePrefix(prefix))
            }
        ) return false
        return true
    }
}

/**
 * Кодирование значений DataStore Preferences в строку для снапшота настроек.
 * Тип сохраняется префиксом, чтобы при слиянии и записи значение вернулось
 * тем же типом: строки, числа, флаги и наборы строк.
 */
object SyncSettingsCodec {

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(value: Any): String = when (value) {
        is Boolean -> "b:" + if (value) "1" else "0"
        is Int -> "i:$value"
        is Long -> "l:$value"
        is Float -> "f:$value"
        is Double -> "d:$value"
        is String -> "s:$value"
        is Set<*> -> "ss:" + json.encodeToString(value.filterIsInstance<String>())
        else -> "s:$value"
    }

    fun decode(raw: String): Any? {
        val sep = raw.indexOf(':')
        if (sep < 0) return null
        val body = raw.substring(sep + 1)
        return when (raw.substring(0, sep)) {
            "b" -> body == "1"
            "i" -> body.toIntOrNull()
            "l" -> body.toLongOrNull()
            "f" -> body.toFloatOrNull()
            "d" -> body.toDoubleOrNull()
            "s" -> body
            "ss" -> runCatching {
                json.decodeFromString<List<String>>(body).toSet()
            }.getOrNull()
            else -> null
        }
    }
}
