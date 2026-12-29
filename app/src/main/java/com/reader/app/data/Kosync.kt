package com.reader.app.data

import com.reader.app.parser.ParsedBook
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Как сервер синхронизации опознаёт книгу: по содержимому файла или по его имени. */
@Serializable
enum class KosyncChecksum { Content, FileName }

/** Что делать, если позиция на сервере и в приложении отличаются. */
@Serializable
enum class KosyncConflict { Newest, Ask }

/**
 * Настройки синхронизации прогресса по протоколу KOReader (KOSync).
 *
 * Сервер KOSync хранит прогресс по идентификатору книги (MD5) и пользователю.
 * Пароль на сервер не уходит: отправляется его MD5 ([userKey]), как в KOReader.
 */
@Serializable
data class KosyncSettings(
    val serverUrl: String = DEFAULT_SERVER,
    val username: String = "",
    val password: String = "",
    /** Переключатель синхронизации: выключенная ничего не получает и не отправляет. */
    val enabled: Boolean = true,
    /** При различии позиций: взять самую свежую или спросить. */
    val conflict: KosyncConflict = KosyncConflict.Newest,
    val checksum: KosyncChecksum = KosyncChecksum.Content,
    /** Пользователь осознанно подтвердил передачу пароля по незашифрованному HTTP. */
    val allowInsecureHttp: Boolean = false,
    /** Шифротекст сохранён, но ключ недоступен: пароль нужно ввести заново. */
    @Transient
    val passwordUnavailable: Boolean = false,
) {
    /** Заполнено ли всё нужное для синхронизации. */
    val configured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotEmpty()

    /** Ключ авторизации: сервер ждёт MD5 пароля, а не сам пароль. */
    val userKey: String
        get() = KosyncDocument.md5(password)

    companion object {
        const val DEFAULT_SERVER = "https://sync.koreader.rocks"
    }
}

/** Прогресс книги, сохранённый на сервере синхронизации. */
data class KosyncProgress(
    val document: String,
    val progress: String = "",
    /** Доля прочитанного от 0 до 1. */
    val percentage: Float = 0f,
    val device: String? = null,
    val deviceId: String? = null,
    /** Время последней записи на сервере (секунды эпохи), если сервер его отдаёт. */
    val timestamp: Long? = null,
    /** Точное время изменения в миллисекундах (Drive) или секунды*1000 (KOSync). */
    val timestampMs: Long? = null,
    /** Сервер KOSync отдаёт время только с точностью до секунды. */
    val timestampSecondsOnly: Boolean = false,
)

/**
 * Идентификаторы книг и позиций для KOSync.
 *
 * Идентификатор книги совместим с KOReader: частичный MD5 файла (или MD5 имени
 * файла), поэтому одна и та же книга получает одинаковый идентификатор и здесь,
 * и в KOReader, и на сервере.
 */
object KosyncDocument {

    /** Префикс своего формата строки прогресса: чужие строки не трогаем. */
    private const val PROGRESS_PREFIX = "mr1"

    /** Размер выборки в частичном MD5, как в KOReader. */
    private const val SAMPLE = 1024

    fun md5(text: String): String = md5(text.toByteArray(Charsets.UTF_8))

    fun md5(bytes: ByteArray): String =
        hex(MessageDigest.getInstance("MD5").digest(bytes))

    /**
     * Частичный MD5 файла, как `util.partialMD5` в KOReader: хэшируются выборки
     * по 1024 байта со смещений 256, 1024, 4096, 16384, ... (степени четвёрки),
     * пока файл не кончится. Так большой файл не читается целиком, а одинаковые
     * книги на разных устройствах получают один идентификатор.
     */
    fun partialMd5(file: File): String = sampledMd5(file, firstOffset = SAMPLE.toLong() shr 2)

    /**
     * Вариант частичного MD5, который считает Grimmory/Booklore: в Java
     * `1024L << -2` из-за переполнения сдвига даёт 0, поэтому первая выборка
     * берётся с начала файла, а не со 256-го байта. Остальные выборки совпадают.
     */
    fun bookloreMd5(file: File): String = sampledMd5(file, firstOffset = 0L)

    private fun sampledMd5(file: File, firstOffset: Long): String {
        val digest = MessageDigest.getInstance("MD5")
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            val buffer = ByteArray(SAMPLE)
            for (i in -1..10) {
                val offset = if (i == -1) firstOffset else SAMPLE.toLong() shl (2 * i)
                // За пределами файла чтение в KOReader не удаётся — выборки больше нет.
                if (offset >= length) break
                raf.seek(offset)
                var read = 0
                while (read < SAMPLE) {
                    val n = raf.read(buffer, read, SAMPLE - read)
                    if (n <= 0) break
                    read += n
                }
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    /**
     * Все идентификаторы книги для выбранного способа опознания. Для содержимого
     * их два: стандартный KOReader и вариант Grimmory/Booklore.
     */
    fun documentIds(book: Book, file: File, checksum: KosyncChecksum): List<String> = when (checksum) {
        KosyncChecksum.Content -> listOf(partialMd5(file), bookloreMd5(file)).distinct()
        KosyncChecksum.FileName -> listOf(md5(book.sourceFileName))
    }

    /**
     * Позиция в строке прогресса: глава, абзац и смещение в главе.
     * Необязательное пятое поле — время изменения в мс для разрешения
     * одновременных записей с разных устройств; старые версии его игнорируют.
     */
    fun encodeProgress(position: BookPosition, updatedAtMs: Long? = null): String {
        val base = "$PROGRESS_PREFIX:${position.chapterIndex}:${position.paragraphIndex}:${position.offset}"
        return if (updatedAtMs != null && updatedAtMs > 0L) "$base:$updatedAtMs" else base
    }

    /** Время изменения, зашитое в строку прогресса, если оно есть. */
    fun decodeUpdatedAt(raw: String): Long? {
        val parts = raw.trim().split(':')
        if (parts.size < 5 || parts[0] != PROGRESS_PREFIX) return null
        return parts[4].toLongOrNull()?.takeIf { it > 0L }
    }

    /** Разбирает строку прогресса; null — строка чужая (например, xpointer из KOReader). */
    fun decodeProgress(raw: String): BookPosition? {
        val parts = raw.trim().split(':')
        if (parts.size < 3 || parts[0] != PROGRESS_PREFIX) return null
        val chapter = parts[1].toIntOrNull() ?: return null
        val paragraph = parts[2].toIntOrNull() ?: return null
        val offset = parts.getOrNull(3)?.toIntOrNull() ?: 0
        if (chapter < 0 || paragraph < 0 || offset < 0) return null
        return BookPosition(chapter, paragraph, offset)
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }
}

/**
 * Приблизительная позиция по доле прочитанного: нужна, когда сервер хранит
 * прогресс из KOReader (xpointer), который мы разобрать не можем.
 */
fun ParsedBook.positionAtPercent(percent: Float): BookPosition? {
    val total = chapters.sumOf { it.paragraphs.size }
    if (total == 0) return null
    var target = (percent.coerceIn(0f, 1f) * total).toInt().coerceIn(0, total - 1)
    chapters.forEachIndexed { index, chapter ->
        if (target < chapter.paragraphs.size) return BookPosition(index, target)
        target -= chapter.paragraphs.size
    }
    return null
}

/** Допуск сравнения процентов: меньшее расхождение считаем той же позицией. */
const val KOSYNC_PERCENT_TOLERANCE = 0.005f

/** Позиции действительно разные: сравниваем место и процент. */
fun kosyncProgressDiffers(
    remotePosition: BookPosition,
    remotePercent: Float,
    localPosition: BookPosition?,
    localPercent: Float,
): Boolean {
    val samePosition = localPosition != null &&
        remotePosition.chapterIndex == localPosition.chapterIndex &&
        remotePosition.paragraphIndex == localPosition.paragraphIndex
    val samePercent = kotlin.math.abs(remotePercent - localPercent) <= KOSYNC_PERCENT_TOLERANCE
    return !samePosition && !samePercent
}

/**
 * Серверная версия свежее локальной: по времени записи, а если времени нет
 * или у локальной позиции оно ещё не сохранено (старые записи до появления
 * progress_time), — по проценту.
 */
fun kosyncRemoteIsNewer(remote: KosyncProgress, localTimeMs: Long, localPercent: Float): Boolean {
    val remoteTimeMs = kosyncProgressUpdatedAtMs(remote) ?: 0L
    return if (remoteTimeMs > 0L && localTimeMs > 0L) {
        remoteTimeMs > localTimeMs
    } else {
        remote.percentage > localPercent
    }
}

/** Точное время изменения позиции с учётом клиентского времени в строке KOSync. */
fun kosyncProgressUpdatedAtMs(remote: KosyncProgress): Long? {
    if (remote.timestampSecondsOnly) {
        KosyncDocument.decodeUpdatedAt(remote.progress)?.let { return it }
    }
    return remote.timestampMs ?: remote.timestamp?.times(1000L)
}

/** Ключ свежести записи прогресса: время изменения, затем процент (сравнимы как пара). */
data class KosyncFreshness(val timeMs: Long, val percent: Float) : Comparable<KosyncFreshness> {
    override fun compareTo(other: KosyncFreshness): Int =
        compareValuesBy(this, other, { it.timeMs }, { it.percent })
}

fun KosyncProgress.freshness(): KosyncFreshness =
    KosyncFreshness(timeMs = kosyncProgressUpdatedAtMs(this) ?: 0L, percent = percentage)

/**
 * Правило «чужая позиция новее» для ускоренной синхронизации: у KOSync время
 * сервера округлено до секунды, поэтому в пределах одной секунды сравниваем
 * клиентское время из строки прогресса.
 */
fun kosyncRemoteIsNewerForFastSync(
    remote: KosyncProgress,
    localTimeMs: Long,
    localPercent: Float,
): Boolean {
    val remoteMs = remote.timestampMs ?: remote.timestamp?.times(1000L) ?: 0L
    if (remoteMs > 0L && localTimeMs > 0L) {
        if (remote.timestampSecondsOnly) {
            // Сначала клиентское время из строки: серверное время секунды не различает
            // одновременные записи и не спасает от запоздавшей отправки старой позиции.
            val clientMs = KosyncDocument.decodeUpdatedAt(remote.progress)
            if (clientMs != null) return clientMs > localTimeMs
            val remoteSec = remoteMs / 1000L
            val localSec = localTimeMs / 1000L
            return remoteSec > localSec
        }
        return remoteMs > localTimeMs
    }
    return remote.percentage > localPercent
}
