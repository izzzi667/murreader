package com.reader.app.data

import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.cleanNoteLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Ошибка сервера Silero: HTTP-код и текст ответа для сообщения пользователю. */
class SileroTtsException(val code: Int, message: String) : Exception(message)

/**
 * Имеет ли смысл повторять запрос синтеза: временные сетевые и серверные сбои
 * можно повторить, а ошибки TLS, адреса сервера и конфигурации — нет.
 */
fun isRetryableTtsError(error: Throwable): Boolean = when (error) {
    is SileroTtsException -> error.code >= 500 || error.code == 408 || error.code == 429
    is InsecureHttpException -> false
    is TlsConfigurationException -> false
    is SSLException -> false
    is UnknownHostException -> false
    is IOException -> true
    else -> false
}

/** Клиент Silero API: синтез речи в MP3 и список голосов. */
class SileroTtsClient {

    @Serializable
    private data class SpeechRequest(
        val input: String,
        val model: String = "silero-v5-ru",
        val voice: String,
        val response_format: String = "mp3",
        val speed: Float = 1f,
        val sample_rate: Int = 48000,
    )

    @Serializable
    private data class VoicesResponse(val voices: List<String> = emptyList())

    private val json = Json { ignoreUnknownKeys = true }

    /** Синтезирует текст в MP3. Сервер получает только один фрагмент за запрос. */
    suspend fun synthesize(
        baseUrl: String,
        text: String,
        voice: String,
        speed: Float,
        apiKey: String = "",
        trustMode: CertificateTrustMode = CertificateTrustMode.System,
        customCertificate: String = "",
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        /** Формат ответа сервера: mp3 (по умолчанию) или wav для десктопного плеера. */
        responseFormat: String = "mp3",
        /** Пользователь явно разрешил HTTP для сервера. */
        allowInsecureHttp: Boolean = false,
    ): ByteArray = withContext(Dispatchers.IO) {
        val connection = open(
            url = "${normalizeBase(baseUrl)}/v1/audio/speech",
            method = "POST",
            apiKey = apiKey,
            trustMode = trustMode,
            customCertificate = customCertificate,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs,
            allowInsecureHttp = allowInsecureHttp,
        )
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty(
                "Accept",
                when (responseFormat) {
                    "wav" -> "audio/wav"
                    "ogg" -> "audio/ogg"
                    else -> "audio/mpeg"
                },
            )
            val request = SpeechRequest(
                input = text,
                voice = voice.ifBlank { "baya" },
                speed = speed.coerceIn(0.5f, 2f),
                response_format = responseFormat,
            )
            val body = json.encodeToString(request).toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = runCatching {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                throw SileroTtsException(code, detail.ifBlank { "HTTP $code" }.take(300))
            }
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    /** Список доступных голосов сервера. */
    suspend fun voices(
        baseUrl: String,
        apiKey: String = "",
        trustMode: CertificateTrustMode = CertificateTrustMode.System,
        customCertificate: String = "",
        allowInsecureHttp: Boolean = false,
    ): List<String> = withContext(Dispatchers.IO) {
        val connection = open(
            url = "${normalizeBase(baseUrl)}/v1/audio/voices",
            method = "GET",
            apiKey = apiKey,
            trustMode = trustMode,
            customCertificate = customCertificate,
            allowInsecureHttp = allowInsecureHttp,
        )
        try {
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = runCatching {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                throw SileroTtsException(code, detail.ifBlank { "HTTP $code" }.take(300))
            }
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            runCatching { json.decodeFromString<VoicesResponse>(text).voices }.getOrDefault(emptyList())
                .filter { it.isNotBlank() }
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeBase(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty() || (!base.startsWith("http://") && !base.startsWith("https://"))) {
            throw IOException("Укажите адрес сервера http:// или https://")
        }
        return base
    }

    private fun open(
        url: String,
        method: String,
        apiKey: String = "",
        trustMode: CertificateTrustMode = CertificateTrustMode.System,
        customCertificate: String = "",
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        allowInsecureHttp: Boolean = false,
    ): HttpURLConnection {
        NetworkPolicy.requireAllowed(url, allowInsecureHttp)
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs.coerceAtLeast(1)
            readTimeout = readTimeoutMs.coerceAtLeast(1)
            useCaches = false
            if (apiKey.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            // Проверка сертификата настраивается только для выбранного сервера Silero.
            CertificateTrust.apply(this, trustMode, customCertificate)
        }
    }

    companion object {
        /** Голоса сервера по умолчанию: используются, пока список не загружен с сервера. */
        val DEFAULT_VOICES = listOf("aidar", "baya", "kseniya", "xenia", "eugene")

        /** Ожидание соединения с сервером Silero. */
        const val DEFAULT_CONNECT_TIMEOUT_MS = 5_000

        /** Ожидание ответа сервера Silero на синтез. */
        const val DEFAULT_READ_TIMEOUT_MS = 20_000
    }
}

/** Фрагмент абзаца для синтеза: смещение [start] и текст без краевых пробелов. */
data class SpeechChunk(val start: Int, val text: String)

/** Сокращения, после точки которых предложение не заканчивается. */
private val SPEECH_ABBREVIATIONS = setOf(
    "т", "е", "к", "д", "п", "н", "г", "гг", "в", "вв", "с", "стр", "кн", "гл",
    "ч", "т", "им", "проф", "акад", "доц", "ул", "д", "кв", "руб", "коп",
    "тыс", "млн", "млрд", "трлн", "рис", "табл", "разд", "напр", "см", "ср",
    "ок", "др", "пр",
)

/**
 * Точка после сокращения («т. е.», «г. Москва»), инициала («Л. Н.») или
 * перед строчной буквой не режет фразу на отдельные фрагменты озвучки.
 */
private fun isSentenceDot(text: String, rangeStart: Int, dotIndex: Int, runEnd: Int): Boolean {
    var tokenStart = dotIndex
    while (tokenStart > rangeStart && text[tokenStart - 1].isLetter()) tokenStart--
    val token = text.substring(tokenStart, dotIndex).lowercase()
    if (token.length == 1 && text.substring(tokenStart, dotIndex).firstOrNull()?.isLetter() == true) {
        return false
    }
    if (token in SPEECH_ABBREVIATIONS) return false
    var next = runEnd
    while (next < text.length && text[next].isWhitespace()) next++
    val nextChar = text.getOrNull(next)
    if (nextChar != null && nextChar.isLetter() && nextChar.isLowerCase()) return false
    return true
}

/**
 * Режет абзац на небольшие фрагменты для озвучки на лету: по предложениям,
 * а слишком длинные предложения — по пробелам/знакам препинания.
 */
fun splitSpeechChunks(text: String, maxChars: Int = 300): List<SpeechChunk> {
    if (text.isBlank()) return emptyList()
    val limit = maxChars.coerceAtLeast(40)
    val sentences = mutableListOf<IntRange>()
    var start = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '\n' || c == '\r') {
            if (i > start) sentences += start until i
            start = if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i + 2 else i + 1
        } else if (c in ".!?…") {
            var end = i + 1
            while (end < text.length && text[end] in ".!?…\"»”’)]") end++
            val boundary = end >= text.length || text[end].isWhitespace()
            if (boundary && c == '.' && !isSentenceDot(text, start, i, end)) {
                i = end
                continue
            }
            if (boundary) {
                sentences += start until end
                start = end
                i = end
                continue
            }
            i = end
            continue
        }
        i++
    }
    if (start < text.length) sentences += start until text.length

    val result = mutableListOf<SpeechChunk>()
    fun addTrimmed(from: Int, to: Int) {
        var a = from.coerceIn(0, text.length)
        var b = to.coerceIn(a, text.length)
        while (a < b && text[a].isWhitespace()) a++
        while (b > a && text[b - 1].isWhitespace()) b--
        if (b > a && text.substring(a, b).any { it.isLetterOrDigit() }) {
            result += SpeechChunk(a, text.substring(a, b))
        }
    }

    var bufferStart = -1
    var bufferEnd = -1
    fun flush() {
        if (bufferStart >= 0) addTrimmed(bufferStart, bufferEnd)
        bufferStart = -1
        bufferEnd = -1
    }

    for (range in sentences) {
        val s = range.first
        val e = range.last + 1
        if (text.substring(s, e).isBlank()) continue
        if (bufferStart >= 0 && e - bufferStart <= limit) {
            bufferEnd = e
            continue
        }
        flush()
        if (e - s <= limit) {
            bufferStart = s
            bufferEnd = e
            continue
        }
        var pos = s
        while (pos < e) {
            val end = minOf(pos + limit, e)
            if (end >= e) {
                addTrimmed(pos, e)
                pos = e
            } else {
                var cut = end
                while (cut > pos + limit / 2 &&
                    !text[cut - 1].isWhitespace() && text[cut - 1] !in ",;:—"
                ) {
                    cut--
                }
                if (cut <= pos) cut = end
                addTrimmed(pos, cut)
                pos = cut
                while (pos < e && text[pos].isWhitespace()) pos++
            }
        }
    }
    flush()
    return result
}

/**
 * Фрагмент, с которого нужно продолжить озвучку с позиции [offset]:
 * если смещение попало внутрь фрагмента, возвращается он целиком (с начала фразы).
 */
fun speechChunkAt(text: String, offset: Int, maxChars: Int = 300): SpeechChunk? {
    val from = offset.coerceAtLeast(0)
    return splitSpeechChunks(text, maxChars)
        .firstOrNull { from < it.start + it.text.length }
}

/** Озвучиваемый фрагмент: глава, абзац, смещение в абзаце и текст. */
/**
 * Атомарное состояние системного TTS: активный utterance, конец текущей фразы
 * и смещение возобновления. Обновляется через `StateFlow.update { }` в одном месте.
 */
data class SystemTtsPlaybackState(
    val utteranceId: String = "",
    val chunkEnd: Int = 0,
    val resumeOffset: Int = 0,
) {
    fun onSpoken(utteranceId: String, chunkEnd: Int, chunkStart: Int): SystemTtsPlaybackState =
        copy(utteranceId = utteranceId, chunkEnd = chunkEnd, resumeOffset = chunkStart)

    /** Пауза сбрасывает активную фразу, но сохраняет смещение для продолжения. */
    fun onPaused(): SystemTtsPlaybackState = copy(utteranceId = "")

    /** Смена фрагмента/главы сбрасывает и фразу, и позицию внутри текста. */
    fun onSegmentChanged(): SystemTtsPlaybackState = SystemTtsPlaybackState()
}

data class TtsSegment(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val startOffset: Int,
    val text: String,
    /** Это текст примечания (озвучивается ниже тоном и не подсвечивается). */
    val isNote: Boolean = false,
) {
    val endOffset: Int get() = startOffset + text.length
}

/**
 * Ленивый курсор по фрагментам книги: абзацы режутся на фрагменты только при
 * подходе к ним, поэтому вся книга заранее не готовится.
 *
 * Маркеры примечаний не читаются: в [TtsNoteMode.SameVoice] и [TtsNoteMode.LowerPitch]
 * текст примечания ([TtsSegment.isNote]) вставляется сразу после места маркера,
 * до продолжения фразы; в [TtsNoteMode.LowerPitch] он читается ниже тоном.
 */
class TtsNavigator(
    private val book: ParsedBook,
    private val noteMode: TtsNoteMode = TtsNoteMode.Skip,
    private val noteTexts: Map<String, String> = emptyMap(),
) {

    private val chapterSegments = mutableMapOf<Int, List<TtsSegment>>()
    private var chapter = -1
    private var local = -1

    private fun segments(chapterIndex: Int): List<TtsSegment> =
        chapterSegments.getOrPut(chapterIndex) {
            val source = book.chapters.getOrNull(chapterIndex) ?: return@getOrPut emptyList()
            // Отдельные главы с примечаниями не читаем: примечания озвучиваются
            // по месту ссылки (или пропускаются), без дублирования и номеров.
            if (isNotesChapter(source)) return@getOrPut emptyList()
            buildList {
                val linksByParagraph = source.noteLinks.groupBy { it.paragraphIndex }
                source.paragraphs.forEachIndexed { paragraphIndex, paragraph ->
                    addAll(paragraphSegments(chapterIndex, paragraphIndex, paragraph, linksByParagraph[paragraphIndex].orEmpty()))
                }
            }
        }

    private fun paragraphSegments(
        chapterIndex: Int,
        paragraphIndex: Int,
        paragraph: String,
        links: List<NoteLink>,
    ): List<TtsSegment> {
        val validLinks = links.filter { link ->
            link.start in 0..paragraph.length && link.end in link.start..paragraph.length
        }.sortedBy { it.start }
        if (validLinks.isEmpty()) {
            return splitSpeechChunks(paragraph).map { chunk ->
                TtsSegment(chapterIndex, paragraphIndex, chunk.start, chunk.text)
            }
        }
        // Маскируем маркеры примечаний пробелами той же длины: смещения
        // в абзаце не сдвигаются, а текст маркеров не попадает в озвучку.
        val chars = paragraph.toCharArray()
        validLinks.forEach { link ->
            for (i in link.start until link.end) chars[i] = ' '
        }
        val masked = String(chars)
        if (noteMode == TtsNoteMode.Skip) {
            return splitSpeechChunks(masked).map { chunk ->
                TtsSegment(chapterIndex, paragraphIndex, chunk.start, chunk.text)
            }
        }
        val result = mutableListOf<TtsSegment>()
        var cursor = 0
        validLinks.forEach { link ->
            val markerStart = link.start.coerceAtLeast(cursor).coerceAtMost(paragraph.length)
            val markerEnd = link.end.coerceAtLeast(markerStart).coerceAtMost(paragraph.length)
            if (markerStart > cursor) {
                addTextSegments(result, chapterIndex, paragraphIndex, masked, cursor, markerStart)
            }
            addNoteSegment(result, chapterIndex, paragraphIndex, link)
            cursor = markerEnd
        }
        if (cursor < paragraph.length) {
            addTextSegments(result, chapterIndex, paragraphIndex, masked, cursor, paragraph.length)
        }
        return result
    }

    private fun addTextSegments(
        target: MutableList<TtsSegment>,
        chapterIndex: Int,
        paragraphIndex: Int,
        masked: String,
        from: Int,
        to: Int,
    ) {
        if (from >= to) return
        splitSpeechChunks(masked.substring(from, to)).forEach { chunk ->
            target += TtsSegment(
                chapterIndex = chapterIndex,
                paragraphIndex = paragraphIndex,
                startOffset = from + chunk.start,
                text = chunk.text,
            )
        }
    }

    private fun isNotesChapter(chapter: ParsedBook.Chapter): Boolean {
        val title = chapter.title?.lowercase().orEmpty()
        if (title.isBlank()) return false
        return listOf("примеч", "сноск", "коммент", "endnote", "footnote", "notes")
            .any { title.contains(it) }
    }

    private fun addNoteSegment(
        target: MutableList<TtsSegment>,
        chapterIndex: Int,
        paragraphIndex: Int,
        link: NoteLink,
    ) {
        val rawText = link.noteText?.takeIf { it.isNotBlank() }
            ?: noteTexts[link.target]?.takeIf { it.isNotBlank() }
            ?: return
        val text = cleanNoteLabel(rawText)
        if (text.isBlank()) return
        // Длинное примечание режем на фрагменты, как обычный текст: один запрос
        // на всю сноску рискует не уложиться в таймаут и лимит сервера Silero.
        splitSpeechChunks(text).forEach { chunk ->
            target += TtsSegment(
                chapterIndex = chapterIndex,
                paragraphIndex = paragraphIndex,
                startOffset = link.start,
                text = chunk.text,
                isNote = true,
            )
        }
    }

    /** Встаёт на первый фрагмент в позиции [position] или на ближайший следующий текст. */
    fun startAt(position: BookPosition?): TtsSegment? {
        val chapters = book.chapters.indices
        if (chapters.isEmpty()) return null
        val wantedChapter = (position?.chapterIndex ?: 0).coerceIn(0, chapters.last)
        val wantedParagraph = position?.paragraphIndex ?: 0
        for (ch in wantedChapter..chapters.last) {
            val segs = segments(ch)
            if (segs.isEmpty()) continue
            val minParagraph = if (ch == wantedChapter) wantedParagraph else 0
            val index = segs.indexOfFirst { it.paragraphIndex >= minParagraph }
            if (index >= 0) {
                chapter = ch
                local = index
                return segs[index]
            }
        }
        // Позиция могла оказаться в конце книги: начинаем с первого текста.
        for (ch in chapters) {
            val segs = segments(ch)
            if (segs.isNotEmpty()) {
                chapter = ch
                local = 0
                return segs[0]
            }
        }
        return null
    }

    val chapterTitle: String? get() = book.chapters.getOrNull(chapter)?.title
    val fragmentCount: Int get() = segments(chapter).size
    val fragmentIndex: Int get() = local

    fun seekInChapter(index: Int): TtsSegment? {
        val fragments = segments(chapter)
        if (fragments.isEmpty()) return null
        local = index.coerceIn(fragments.indices)
        return fragments[local]
    }

    fun current(): TtsSegment? {
        if (chapter < 0 || local < 0) return null
        return segments(chapter).getOrNull(local)
    }

    private fun nextLocation(): Pair<Int, Int>? {
        if (chapter < 0) return null
        var ch = chapter
        var index = local + 1
        while (ch <= book.chapters.lastIndex) {
            val segs = segments(ch)
            if (index < segs.size) return ch to index
            ch++
            index = 0
        }
        return null
    }

    fun peekNext(): TtsSegment? =
        nextLocation()?.let { (ch, index) -> segments(ch).getOrNull(index) }

    fun next(): TtsSegment? {
        val location = nextLocation() ?: return null
        chapter = location.first
        local = location.second
        return current()
    }

    /** Первый фрагмент следующей непустой главы (переход кнопкой «Вперёд»). */
    fun nextChapter(): TtsSegment? {
        if (chapter < 0) return null
        var ch = chapter + 1
        while (ch <= book.chapters.lastIndex) {
            val segs = segments(ch)
            if (segs.isNotEmpty()) {
                chapter = ch
                local = 0
                return segs[0]
            }
            ch++
        }
        return null
    }

    /** Начало предыдущей непустой главы (переход кнопкой «Назад»). */
    fun previousChapter(): TtsSegment? {
        if (chapter < 0) return null
        var ch = chapter - 1
        while (ch >= 0) {
            val segs = segments(ch)
            if (segs.isNotEmpty()) {
                chapter = ch
                local = 0
                return segs[0]
            }
            ch--
        }
        return null
    }

    fun previous(): TtsSegment? {
        if (chapter < 0) return null
        var ch = chapter
        var index = local - 1
        while (ch >= 0) {
            val segs = segments(ch)
            if (index >= 0 && index < segs.size) {
                chapter = ch
                local = index
                return segs[index]
            }
            ch--
            index = if (ch >= 0) segments(ch).lastIndex else -1
        }
        return null
    }
}
