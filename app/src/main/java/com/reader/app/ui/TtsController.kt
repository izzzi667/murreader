package com.reader.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.reader.app.R
import com.reader.app.data.Book
import com.reader.app.data.BookFormat
import com.reader.app.data.CertificateTrustMode
import com.reader.app.data.BookPosition
import com.reader.app.data.InsecureHttpException
import com.reader.app.data.LibraryRepository
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingStatsRepository
import com.reader.app.data.SileroTtsClient
import com.reader.app.data.SileroTtsException
import com.reader.app.data.SPEECH_TEXT_VERSION
import com.reader.app.data.SystemTtsPlaybackState
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsNavigator
import com.reader.app.data.TlsConfigurationException
import com.reader.app.data.TtsNoteMode
import com.reader.app.data.TtsSegment
import com.reader.app.data.isRetryableTtsError
import com.reader.app.data.prepareSpeechText
import com.reader.app.data.prepareSystemSpeechText
import com.reader.app.data.speechChunkAt
import com.reader.app.parser.BookNotes
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException

/** Вариант голоса в меню плеера. */
data class TtsVoiceOption(val id: String, val label: String)

/** Состояние озвучки для панели плеера и подсветки текста. */
data class TtsUiState(
    val active: Boolean = false,
    val fullScreen: Boolean = false,
    val book: Book? = null,
    val playing: Boolean = false,
    val loading: Boolean = false,
    /** Название книги для плеера и уведомления. */
    val title: String = "",
    /** Идентификатор озвучиваемой книги. */
    val bookId: String = "",
    val segment: TtsSegment? = null,
    val chapterTitle: String? = null,
    val fragmentIndex: Int = 0,
    val fragmentCount: Int = 0,
    val engine: TtsEngine = TtsEngine.System,
    val speed: Float = 1f,
    val voice: String = "",
    val voices: List<TtsVoiceOption> = emptyList(),
    val error: String? = null,
    /** Таймер сна: выбранная длительность в минутах (0 — выключен). */
    val sleepTimerMinutes: Int = 0,
    /** Момент срабатывания таймера сна (SystemClock.elapsedRealtime(), 0 — выключен). */
    val sleepTimerDeadlineMs: Long = 0L,
)

/**
 * Плеер озвучки книги: лениво режет текст на фрагменты, синтезирует текущий
 * (Silero — по сети с предзагрузкой следующего) или отдаёт его системному TTS.
 * Держит только текущий и соседние фрагменты, а не всю книгу.
 */
class TtsController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client = SileroTtsClient()
    private val cacheDir = File(context.cacheDir, "tts")

    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    internal val cast = ReaderCast(this)
    private var castFile: File? = null
    private var castCoverBookId = ""
    private var castCoverBytes: ByteArray? = null
    private var settings = ReaderSettings()
    private var bookTitle = ""
    private var bookId = ""
    private var navigator: TtsNavigator? = null
    private var current: TtsSegment? = null
    private var desiredPlaying = false
    private var currentParsed: ParsedBook? = null
    private var currentFile: File? = null
    private var currentFormat: BookFormat? = null
    private var requestedPosition: BookPosition? = null
    private var noteTexts: Map<String, String> = emptyMap()
    private var noteLoadJob: Job? = null
    private var startToken = 0

    // ---------- Таймер сна ----------

    private var sleepTimerJob: Job? = null
    private var sleepTimerDurationMs = 0L
    private var sleepTimerDeadlineMs = 0L

    init {
        // Учёт времени озвучки для прогресса: считается только реальное воспроизведение.
        val stats = ReadingStatsRepository.get(context)
        scope.launch {
            state
                .map { if (it.active && it.playing) it.bookId else null }
                .distinctUntilChanged()
                .collect { playingBookId ->
                    stats.setListening(playingBookId != null, playingBookId.orEmpty())
                }
        }
    }

    // ---------- Silero ----------

    private var playToken = 0
    private var sileroJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var mediaPrepared = false

    /** Фрагмент дочитан до конца, пока была пауза: следующий play должен идти дальше, а не повторять его. */
    private var mediaEnded = false
    private val prefetches = ConcurrentHashMap<String, Deferred<File?>>()
    private var voicesJob: Job? = null

    private data class SileroConfig(
        val server: String,
        val voice: String,
        val speed: Float,
        val pronunciation: String = "",
        val apiKey: String = "",
        val certificateTrust: CertificateTrustMode = CertificateTrustMode.System,
        val customCertificate: String = "",
        val allowInsecureHttp: Boolean = false,
    )

    private fun sileroConfig(source: ReaderSettings = settings) = SileroConfig(
        server = source.ttsServerUrl.trim().trimEnd('/'),
        voice = source.ttsSileroVoice.ifBlank { "baya" },
        speed = source.ttsSpeed.coerceIn(0.5f, 2f),
        pronunciation = source.ttsPronunciation,
        apiKey = source.ttsApiKey,
        certificateTrust = source.ttsCertificateTrust,
        customCertificate = source.ttsCustomCertificate,
        allowInsecureHttp = source.ttsAllowInsecureHttp,
    )

    // ---------- Системный TTS ----------

    private var systemTts: TextToSpeech? = null
    private var systemReady = false
    private var systemToken = 0
    private var systemVoices: List<TtsVoiceOption> = emptyList()
    private var systemVoiceObjects: Map<String, android.speech.tts.Voice> = emptyMap()
    private var utteranceSeq = 0

    // Колбэки UtteranceProgressListener приходят из потока TTS-движка и
    // переключаются на главный scope; состояние меняется атомарно через StateFlow.
    private val systemPlayback = MutableStateFlow(SystemTtsPlaybackState())

    // ---------- Запуск и остановка ----------

    /**
     * Готовит озвучку с [position] или с ближайшего текста после неё.
     * По умолчанию звук не запускается: воспроизведение начинается по кнопке Play.
     */
    fun start(
        parsed: ParsedBook,
        position: BookPosition?,
        newSettings: ReaderSettings,
        bookId: String = "",
        bookFile: File? = null,
        bookFormat: BookFormat? = null,
        autoPlay: Boolean = false,
        book: Book? = null,
    ) {
        stopInternal(clearState = false)
        val token = ++startToken
        settings = newSettings
        bookTitle = book?.title ?: parsed.title
        _state.update { it.copy(fullScreen = true, book = book) }
        this.bookId = bookId
        currentParsed = parsed
        currentFile = bookFile
        currentFormat = bookFormat
        requestedPosition = position
        noteTexts = emptyMap()
        desiredPlaying = autoPlay

        // В режиме «ниже тоном» для EPUB/HTML нужно заранее достать тексты
        // примечаний из файла: делаем это в фоне, не блокируя интерфейс.
        val targets = if (newSettings.ttsNoteMode != TtsNoteMode.Skip) {
            parsed.chapters.flatMap { it.noteLinks }
                .filter { it.noteText.isNullOrBlank() }
                .map { it.target }
                .distinct()
        } else {
            emptyList()
        }
        if (targets.isNotEmpty() && bookFile != null && bookFormat != null) {
            _state.value = freshState(loading = autoPlay)
            noteLoadJob = scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    runCatching { BookNotes.loadAll(bookFile, bookFormat, targets) }
                        .getOrDefault(emptyMap())
                }
                if (token != startToken) return@launch
                noteTexts = loaded
                beginPlayback(parsed, position)
            }
        } else {
            beginPlayback(parsed, position)
        }
    }

    private fun beginPlayback(parsed: ParsedBook, position: BookPosition?) {
        val nav = TtsNavigator(parsed, settings.ttsNoteMode, noteTexts)
        navigator = nav
        val first = nav.startAt(position)
        if (first == null) {
            desiredPlaying = false
            _state.value = freshState(error = context.getString(R.string.tts_error_no_text))
            return
        }
        current = first
        systemPlayback.update { it.onSegmentChanged() }
        val shouldPlay = desiredPlaying
        updateConfigState(
            first,
            loading = shouldPlay && settings.ttsEngine == TtsEngine.Silero,
            error = null,
            playing = false,
        )
        if (settings.ttsEngine == TtsEngine.Silero) {
            fetchSileroVoices(sileroConfig())
            if (shouldPlay) playSileroCurrent()
        } else {
            initSystemTtsIfNeeded()
        }
    }

    /** Останавливает озвучку и освобождает плеер. */
    fun stop() {
        stopInternal(clearState = true)
    }

    private fun stopInternal(clearState: Boolean) {
        desiredPlaying = false
        playToken++
        startToken++
        clearCastMedia()
        castCoverBookId = ""
        castCoverBytes = null
        if (clearState) resetSleepTimer()
        noteLoadJob?.cancel()
        noteLoadJob = null
        sileroJob?.cancel()
        sileroJob = null
        cancelPrefetches()
        releaseMedia()
        shutdownSystemTts()
        current = null
        navigator = null
        currentParsed = null
        currentFile = null
        currentFormat = null
        requestedPosition = null
        noteTexts = emptyMap()
        bookTitle = ""
        bookId = ""
        voicesJob?.cancel()
        voicesJob = null
        if (clearState) {
            _state.update {
                it.copy(
                    active = false,
                    fullScreen = false,
                    book = null,
                    playing = false,
                    loading = false,
                    title = "",
                    bookId = "",
                    segment = null,
                    chapterTitle = null,
                    fragmentIndex = 0,
                    fragmentCount = 0,
                    error = null,
                    engine = settings.ttsEngine,
                    speed = settings.ttsSpeed,
                    voice = configuredVoice(settings),
                    sleepTimerMinutes = 0,
                    sleepTimerDeadlineMs = 0L,
                )
            }
        }
    }

    /** Освобождает все ресурсы при уходе с экрана чтения. */
    fun release() {
        stopInternal(clearState = true)
        scope.cancel()
    }

    // ---------- Управление плеером ----------

    /**
     * Таймер сна: если до истечения [minutes] минут не было активности
     * пользователя, воспроизведение останавливается. 0 — выключить таймер.
     */
    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes <= 0 || !_state.value.active) {
            sleepTimerDurationMs = 0L
            sleepTimerDeadlineMs = 0L
            _state.update { it.copy(sleepTimerMinutes = 0, sleepTimerDeadlineMs = 0L) }
            return
        }
        val durationMs = minutes * 60_000L
        sleepTimerDurationMs = durationMs
        sleepTimerDeadlineMs = SystemClock.elapsedRealtime() + durationMs
        _state.update {
            it.copy(sleepTimerMinutes = minutes, sleepTimerDeadlineMs = sleepTimerDeadlineMs)
        }
        sleepTimerJob = scope.launch {
            while (isActive) {
                val remaining = sleepTimerDeadlineMs - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    sleepTimerDurationMs = 0L
                    sleepTimerDeadlineMs = 0L
                    sleepTimerJob = null
                    _state.update { it.copy(sleepTimerMinutes = 0, sleepTimerDeadlineMs = 0L) }
                    if (desiredPlaying || _state.value.loading) pause()
                    break
                }
                delay(remaining)
            }
        }
    }

    /** Любое действие пользователя отодвигает срабатывание таймера сна. */
    fun noteActivity() {
        if (sleepTimerDurationMs <= 0L || !_state.value.active) return
        val deadline = SystemClock.elapsedRealtime() + sleepTimerDurationMs
        sleepTimerDeadlineMs = deadline
        // Касания и прокрутка приходят часто: обновляем состояние не чаще раза в секунду,
        // чтобы не перерисовывать экран на каждое движение пальца.
        val shown = _state.value.sleepTimerDeadlineMs
        if (kotlin.math.abs(deadline - shown) >= 1_000L) {
            _state.update { it.copy(sleepTimerDeadlineMs = deadline) }
        }
    }

    private fun resetSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerDurationMs = 0L
        sleepTimerDeadlineMs = 0L
    }

    private fun clearCastMedia() {
        cast.stop()
        castFile?.delete()
        castFile = null
    }

    /** Читает обложку текущей книги один раз на сеанс озвучки (вызывается на IO). */
    private fun castCoverFor(book: Book?): ByteArray? {
        if (book == null) return null
        if (castCoverBookId == book.id) return castCoverBytes
        castCoverBookId = book.id
        castCoverBytes = null
        val file = runCatching { LibraryRepository.get(context).coverFile(book) }.getOrNull() ?: return null
        castCoverBytes = runCatching { file.readBytes() }.getOrNull()
        return castCoverBytes
    }

    internal fun onCastConnected() {
        if (!_state.value.active || !desiredPlaying) return
        pause()
        resume()
    }

    internal fun onCastDisconnected() {
        if (!_state.value.active) return
        pause()
        cancelSileroPlayback()
        clearCastMedia()
    }

    internal fun onCastPlaying(playing: Boolean) {
        desiredPlaying = playing
        _state.update { it.copy(playing = playing, loading = false, error = null) }
    }

    internal fun onCastFinished() {
        if (!desiredPlaying) return
        if (settings.ttsEngine == TtsEngine.Silero) onSileroSegmentFinished()
        else speakSystemCurrent(systemPlayback.value.chunkEnd)
    }

    internal fun onCastError() {
        if (!_state.value.active) return
        pause()
        clearCastMedia()
        _state.update { it.copy(playing = false, loading = false, error = context.getString(R.string.tts_cast_error)) }
    }

    fun showPlayer(fullScreen: Boolean) {
        _state.update { it.copy(fullScreen = fullScreen && it.active) }
    }

    fun stepFragment(delta: Int) {
        val nav = navigator ?: return
        seekInChapter(nav.fragmentIndex + delta)
    }

    fun togglePlayPause() {
        if (!_state.value.active) return
        noteActivity()
        if (desiredPlaying) pause() else resume()
    }


    fun pause() {
        if (!_state.value.active || !desiredPlaying) return
        desiredPlaying = false
        if (cast.connected) {
            cast.pause()
            cancelSileroPlayback()
            systemPlayback.update { it.onPaused() }
            systemTts?.stop()
            castFile?.delete()
            castFile = null
            _state.update { it.copy(playing = false, loading = false) }
            return
        }
        if (current == null) {
            _state.update { it.copy(playing = false, loading = false) }
            return
        }
        if (settings.ttsEngine == TtsEngine.Silero) {
            val player = mediaPlayer
            if (mediaPrepared && player != null) {
                runCatching { if (player.isPlaying) player.pause() }
            }
            _state.update { it.copy(playing = false, loading = false) }
        } else {
            // У системного TTS нет паузы: запоминаем смещение и останавливаем фразу.
            systemPlayback.update { it.onPaused() }
            runCatching { systemTts?.stop() }
            _state.update { it.copy(playing = false, loading = false) }
        }
    }

    fun resume() {
        if (!_state.value.active || desiredPlaying) return
        val seg = current
        if (seg == null) {
            // Текст ещё готовится (например, загружаются примечания): запустим после подготовки.
            // Если подготовки нет (в книге нечего озвучивать), не оставляем вечную загрузку.
            if (noteLoadJob?.isActive == true) {
                desiredPlaying = true
                _state.update { it.copy(loading = true, playing = false, error = null) }
            }
            return
        }
        desiredPlaying = true
        if (cast.resume()) {
            _state.update { it.copy(loading = true, error = null) }
            return
        }
        if (settings.ttsEngine == TtsEngine.Silero) {
            val player = mediaPlayer
            when {
                mediaPrepared && player != null && !mediaEnded -> {
                    runCatching {
                        applyMediaPitch(player)
                        player.start()
                    }.onFailure {
                        _state.update { state ->
                            state.copy(
                                playing = false,
                                loading = false,
                                error = context.getString(R.string.tts_error_audio),
                            )
                        }
                        desiredPlaying = false
                    }
                    if (desiredPlaying) {
                        _state.update { it.copy(playing = true, loading = false, error = null) }
                    }
                }
                mediaEnded -> {
                    // Фрагмент дочитан, пока была пауза: продолжаем со следующего, а не повторяем.
                    mediaEnded = false
                    onSileroSegmentFinished()
                }
                _state.value.loading -> {
                    // Синтез уже идёт: onPrepared запустит воспроизведение.
                    _state.update { it.copy(error = null) }
                }
                else -> playSileroCurrent()
            }
        } else {
            val resume = systemPlayback.value.resumeOffset.coerceIn(0, seg.text.length)
                .let { if (it >= seg.text.length) 0 else it }
            systemPlayback.update { it.copy(resumeOffset = resume) }
            _state.update { it.copy(loading = true, playing = false, error = null, segment = seg) }
            if (systemReady) speakSystemCurrent(resume) else initSystemTtsIfNeeded()
        }
    }

    /** Кнопка «Вперёд»: начало следующей главы. */
    fun next() {
        if (!_state.value.active) return
        noteActivity()
        val target = navigator?.nextChapter() ?: return
        moveToSegment(target)
    }

    /** Кнопка «Назад»: начало предыдущей главы. */
    fun previous() {
        if (!_state.value.active) return
        noteActivity()
        val target = navigator?.previousChapter() ?: return
        moveToSegment(target)
    }

    fun seekInChapter(index: Int) {
        if (!_state.value.active || index == navigator?.fragmentIndex) return
        val target = navigator?.seekInChapter(index) ?: return
        noteActivity()
        moveToSegment(target)
    }

    private fun moveToSegment(target: TtsSegment) {
        clearCastMedia()
        current = target
        systemPlayback.update { it.onSegmentChanged() }
        updateConfigState(
            target,
            loading = settings.ttsEngine == TtsEngine.Silero && desiredPlaying,
            error = null,
            playing = false,
        )
        if (settings.ttsEngine == TtsEngine.Silero) {
            if (desiredPlaying) {
                playSileroCurrent()
            } else {
                cancelSileroPlayback()
                _state.update { it.copy(loading = false, playing = false, segment = target, error = null) }
            }
        } else {
            systemPlayback.update { it.onPaused() }
            runCatching { systemTts?.stop() }
            if (desiredPlaying) {
                if (systemReady) speakSystemCurrent(0) else initSystemTtsIfNeeded()
            } else {
                _state.update { it.copy(loading = false, playing = false) }
            }
        }
    }

    /** Настройки изменились в шторке или из плеера: перезапускаем текущий фрагмент при необходимости. */
    fun onSettingsChanged(newSettings: ReaderSettings) {
        val old = settings
        settings = newSettings
        if (!_state.value.active) return
        if (old.ttsNoteMode != newSettings.ttsNoteMode) {
            val parsed = currentParsed
            if (parsed != null) {
                val wasPlaying = desiredPlaying
                val pos = current?.let { BookPosition(it.chapterIndex, it.paragraphIndex, it.startOffset) }
                    ?: requestedPosition
                start(
                    parsed,
                    pos,
                    newSettings,
                    bookId,
                    currentFile,
                    currentFormat,
                    autoPlay = wasPlaying,
                    book = _state.value.book,
                )
            }
            return
        }
        val engineChanged = old.ttsEngine != newSettings.ttsEngine
        val sileroChanged = old.ttsServerUrl != newSettings.ttsServerUrl ||
            old.ttsSileroVoice != newSettings.ttsSileroVoice ||
            old.ttsSpeed != newSettings.ttsSpeed ||
            old.ttsPronunciation != newSettings.ttsPronunciation ||
            old.ttsApiKey != newSettings.ttsApiKey ||
            old.ttsCertificateTrust != newSettings.ttsCertificateTrust ||
            old.ttsAllowInsecureHttp != newSettings.ttsAllowInsecureHttp ||
            old.ttsCustomCertificate != newSettings.ttsCustomCertificate
        val systemChanged = old.ttsSystemVoice != newSettings.ttsSystemVoice ||
            old.ttsSpeed != newSettings.ttsSpeed ||
            old.ttsPitch != newSettings.ttsPitch ||
            old.ttsPronunciation != newSettings.ttsPronunciation
        val pitchChanged = old.ttsPitch != newSettings.ttsPitch
        if (engineChanged || (newSettings.ttsEngine == TtsEngine.Silero && sileroChanged) ||
            (newSettings.ttsEngine == TtsEngine.System && systemChanged)
        ) {
            clearCastMedia()
        }
        val seg = current ?: run {
            _state.update {
                it.copy(
                    engine = newSettings.ttsEngine,
                    speed = newSettings.ttsSpeed,
                    voice = configuredVoice(newSettings),
                )
            }
            if (newSettings.ttsEngine == TtsEngine.Silero) {
                fetchSileroVoices(sileroConfig())
            }
            return
        }

        when (newSettings.ttsEngine) {
            TtsEngine.Silero -> {
                if (engineChanged || sileroChanged) {
                    shutdownSystemTts()
                    cancelSileroPlayback()
                    systemPlayback.update { it.onSegmentChanged() }
                    _state.update {
                        it.copy(
                            engine = TtsEngine.Silero,
                            speed = newSettings.ttsSpeed,
                            voice = configuredVoice(newSettings),
                            voices = sileroVoiceOptions(newSettings.ttsSileroVoice),
                            segment = seg,
                            playing = false,
                            loading = desiredPlaying,
                            error = null,
                        )
                    }
                    fetchSileroVoices(sileroConfig())
                    if (desiredPlaying) playSileroCurrent()
                } else if (pitchChanged) {
                    // Тон — параметр воспроизведения: уже готовый MP3 не синтезируем заново.
                    val player = mediaPlayer
                    if (desiredPlaying && mediaPrepared && player != null) {
                        runCatching { applyMediaPitch(player) }
                    }
                }
            }
            TtsEngine.System -> {
                if (engineChanged || systemChanged) {
                    cancelSileroPlayback()
                    systemPlayback.update { it.onSegmentChanged() }
                    runCatching { systemTts?.stop() }
                    _state.update {
                        it.copy(
                            engine = TtsEngine.System,
                            speed = newSettings.ttsSpeed,
                            voice = configuredVoice(newSettings),
                            voices = systemVoiceOptions(),
                            segment = seg,
                            playing = false,
                            loading = desiredPlaying,
                            error = null,
                        )
                    }
                    if (systemReady) {
                        if (desiredPlaying) speakSystemCurrent(0) else applySystemVoiceAndRate()
                    } else {
                        initSystemTtsIfNeeded()
                    }
                }
            }
        }
    }

    // ---------- Silero: синтез на лету ----------

    private fun playSileroCurrent() {
        val seg = current ?: return
        val config = sileroConfig()
        playToken++
        val token = playToken
        sileroJob?.cancel()
        releaseMedia()
        if (!desiredPlaying) {
            _state.update {
                it.copy(
                    active = true,
                    engine = TtsEngine.Silero,
                    speed = config.speed,
                    voice = config.voice,
                    title = bookTitle,
                    bookId = bookId,
                    segment = seg,
                    loading = false,
                    playing = false,
                    error = null,
                )
            }
            return
        }
        if (!config.server.startsWith("http://") && !config.server.startsWith("https://")) {
            desiredPlaying = false
            _state.update {
                it.copy(
                    loading = false,
                    playing = false,
                    error = context.getString(R.string.tts_error_config),
                )
            }
            return
        }
        _state.update {
            it.copy(
                active = true,
                engine = TtsEngine.Silero,
                speed = config.speed,
                voice = config.voice,
                title = bookTitle,
                bookId = bookId,
                segment = seg,
                loading = true,
                playing = false,
                error = null,
            )
        }
        sileroJob = scope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            var attempt = 0
            while (true) {
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val remaining = SILERO_RESPONSE_TIMEOUT_MS - elapsed
                if (remaining <= 0L) {
                    if (token == playToken && desiredPlaying) {
                        desiredPlaying = false
                        _state.update {
                            it.copy(
                                loading = false,
                                playing = false,
                                error = context.getString(R.string.tts_error_timeout),
                            )
                        }
                    }
                    return@launch
                }
                val file = try {
                    obtainAudioFile(seg, config, remaining)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // В фоне сеть может моргнуть: несколько повторов подряд
                    // лучше, чем остановка озвучки на середине книги.
                    // Но общее ожидание ограничено: недоступный сервер не должен
                    // держать плеер в бесконечной загрузке.
                    val retryDelay = 1_000L shl attempt
                    val withinBudget = SystemClock.elapsedRealtime() - startedAt +
                        retryDelay + MIN_RETRY_WINDOW_MS <= SILERO_RESPONSE_TIMEOUT_MS
                    if (token == playToken && desiredPlaying && attempt < SILERO_RETRIES &&
                        isRetryableTtsError(e) && withinBudget
                    ) {
                        attempt++
                        delay(retryDelay)
                        if (token != playToken || !isActive) return@launch
                        continue
                    }
                    if (token == playToken && desiredPlaying) {
                        desiredPlaying = false
                        _state.update {
                            it.copy(
                                loading = false,
                                playing = false,
                                error = errorText(e, config),
                            )
                        }
                    }
                    return@launch
                }
                if (token != playToken || !isActive) return@launch
                if (cast.connected) {
                    val (bytes, cover) = withContext(Dispatchers.IO) {
                        runCatching { file.readBytes() }.getOrNull() to
                            castCoverFor(_state.value.book)
                    }
                    if (token != playToken || !desiredPlaying) return@launch
                    if (bytes == null) {
                        onCastError()
                    } else {
                        cast.load(bytes, "audio/mpeg", cover)
                        prefetchSileroNext()
                    }
                } else {
                    startMediaPlayer(file, token)
                }
                return@launch
            }
        }
    }

    private fun startMediaPlayer(file: File, token: Int) {
        val created = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                setDataSource(file.absolutePath)
                setOnPreparedListener { player ->
                    if (token != playToken) {
                        runCatching { player.release() }
                        return@setOnPreparedListener
                    }
                    mediaPrepared = true
                    mediaEnded = false
                    runCatching { applyMediaPitch(player) }
                    _state.update { it.copy(loading = false, playing = desiredPlaying, error = null) }
                    if (desiredPlaying) {
                        runCatching { player.start() }.onFailure {
                            desiredPlaying = false
                            _state.update { state ->
                                state.copy(
                                    playing = false,
                                    error = context.getString(R.string.tts_error_audio),
                                )
                            }
                        }
                    }
                    prefetchSileroNext()
                }
                setOnCompletionListener { player ->
                    if (token == playToken) {
                        if (desiredPlaying) {
                            onSileroSegmentFinished()
                        } else {
                            // Пауза пришлась ровно на конец фрагмента: не повторяем его при play.
                            mediaEnded = true
                        }
                    }
                }
                setOnErrorListener { _, _, _ ->
                    if (token == playToken) {
                        desiredPlaying = false
                        _state.update {
                            it.copy(
                                loading = false,
                                playing = false,
                                error = context.getString(R.string.tts_error_audio),
                            )
                        }
                    }
                    true
                }
                prepareAsync()
            }
        }
        created.onSuccess { mediaPlayer = it }
        created.onFailure {
            if (token == playToken) {
                desiredPlaying = false
                _state.update {
                    it.copy(
                        loading = false,
                        playing = false,
                        error = context.getString(R.string.tts_error_audio),
                    )
                }
            }
        }
    }

    private fun pitchFor(segment: TtsSegment?): Float {
        val factor = if (segment?.isNote == true && settings.ttsNoteMode == TtsNoteMode.LowerPitch) {
            NOTE_PITCH_FACTOR
        } else {
            1f
        }
        return (settings.ttsPitch * factor).coerceIn(0.5f, 2f)
    }

    /**
     * Скорость уже применена при синтезе на сервере Silero (она входит в запрос
     * и в ключ кэша), поэтому на плеере выставляем только тон: иначе скорость
     * применилась бы дважды.
     */
    private fun applyMediaPitch(player: MediaPlayer) {
        val pitch = pitchFor(current)
        player.playbackParams = player.playbackParams
            .setSpeed(1f)
            .setPitch(pitch)
    }

    private fun onSileroSegmentFinished() {
        if (advanceSegment()) playSileroCurrent()
    }

    private fun advanceSegment(): Boolean {
        val nav = navigator
        val next = nav?.next()
        if (next == null) {
            stopInternal(clearState = true)
            return false
        }
        current = next
        _state.update {
            it.copy(
                segment = next,
                chapterTitle = nav.chapterTitle,
                fragmentIndex = nav.fragmentIndex,
                fragmentCount = nav.fragmentCount,
                error = null,
            )
        }
        return true
    }

    private fun releaseMedia() {
        mediaPrepared = false
        mediaEnded = false
        mediaPlayer?.let { player ->
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        mediaPlayer = null
    }

    private fun cancelSileroPlayback() {
        playToken++
        sileroJob?.cancel()
        sileroJob = null
        cancelPrefetches()
        releaseMedia()
    }

    private fun prefetchSileroNext() {
        val next = navigator?.peekNext() ?: return
        val config = sileroConfig()
        if (!config.server.startsWith("http://") && !config.server.startsWith("https://")) return
        val key = cacheKey(next, config)
        val file = File(cacheDir, "$key.mp3")
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
            return
        }
        if (prefetches.containsKey(key)) return
        val task = scope.async(Dispatchers.IO) {
            runCatching { synthesizeToFile(next, config, file) }.getOrNull()
        }
        prefetches[key] = task
        task.invokeOnCompletion {
            // Выполняется потоком IO-задачи: у ConcurrentHashMap условное
            // удаление атомарно и не заденет более новый prefetch того же ключа.
            prefetches.remove(key, task)
        }
    }

    private fun cancelPrefetches() {
        prefetches.values.forEach { it.cancel() }
        prefetches.clear()
    }

    private suspend fun obtainAudioFile(
        segment: TtsSegment,
        config: SileroConfig,
        timeoutMs: Long,
    ): File {
        val key = cacheKey(segment, config)
        val file = File(cacheDir, "$key.mp3")
        val deadline = SystemClock.elapsedRealtime() + timeoutMs.coerceAtLeast(1L)
        val pending = prefetches.remove(key)
        if (pending != null) {
            val waitMs = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
            val result = try {
                withTimeoutOrNull(waitMs) { pending.await() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (result != null && result.exists()) {
                result.setLastModified(System.currentTimeMillis())
                return result
            }
            if (SystemClock.elapsedRealtime() >= deadline) {
                throw SocketTimeoutException("Сервер Silero не ответил вовремя")
            }
        }
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }
        val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
        return withContext(Dispatchers.IO) { synthesizeToFile(segment, config, file, remaining) }
    }

    private suspend fun synthesizeToFile(
        segment: TtsSegment,
        config: SileroConfig,
        file: File,
        timeoutMs: Long = SILERO_RESPONSE_TIMEOUT_MS,
    ): File = withContext(Dispatchers.IO) {
        val timeout = timeoutMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        val bytes = client.synthesize(
            baseUrl = config.server,
            text = prepareSpeechText(segment.text, config.pronunciation),
            voice = config.voice,
            speed = config.speed,
            apiKey = config.apiKey,
            trustMode = config.certificateTrust,
            customCertificate = config.customCertificate,
            connectTimeoutMs = minOf(SileroTtsClient.DEFAULT_CONNECT_TIMEOUT_MS, timeout),
            readTimeoutMs = timeout,
            allowInsecureHttp = config.allowInsecureHttp,
        )
        cacheDir.mkdirs()
        com.reader.app.data.AtomicFiles.writeBytes(file, bytes)
        file.setLastModified(System.currentTimeMillis())
        pruneCache(keep = file)
        file
    }

    private fun cacheKey(segment: TtsSegment, config: SileroConfig): String {
        val speech = prepareSpeechText(segment.text, config.pronunciation)
        val raw = listOf(
            "speech-v$SPEECH_TEXT_VERSION",
            config.server, config.voice, config.speed,
            segment.chapterIndex, segment.paragraphIndex, segment.startOffset, speech,
        ).joinToString("|")
        return MessageDigest.getInstance("MD5")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** Держим в кэше только несколько последних фрагментов: книга не копируется целиком. */
    private fun pruneCache(keep: File) {
        val files = cacheDir.listFiles()
            ?.filter { it.extension == "mp3" }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_CACHED_AUDIO).forEach { if (it != keep) runCatching { it.delete() } }
    }

    private fun fetchSileroVoices(config: SileroConfig) {
        voicesJob?.cancel()
        if (!config.server.startsWith("http://") && !config.server.startsWith("https://")) return
        voicesJob = scope.launch {
            val voices = try {
                client.voices(
                    config.server,
                    config.apiKey,
                    config.certificateTrust,
                    config.customCertificate,
                    config.allowInsecureHttp,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            // Отменённый запрос мог завершиться уже после смены настроек:
            // голоса старого сервера не должны перетереть список нового.
            if (voices.isNotEmpty() && _state.value.active &&
                settings.ttsEngine == TtsEngine.Silero && sileroConfig() == config
            ) {
                val current = settings.ttsSileroVoice
                val options = (voices + current).filter { it.isNotBlank() }.distinct()
                    .map { TtsVoiceOption(it, it) }
                _state.update { it.copy(voices = options) }
            }
        }
    }

    private fun sileroVoiceOptions(selected: String): List<TtsVoiceOption> =
        (SileroTtsClient.DEFAULT_VOICES + selected).filter { it.isNotBlank() }.distinct()
            .map { TtsVoiceOption(it, it) }

    private fun errorText(error: Throwable, config: SileroConfig): String = when {
        !config.server.startsWith("http://") && !config.server.startsWith("https://") ->
            context.getString(R.string.tts_error_config)

        error is SileroTtsException && error.code in setOf(401, 403) ->
            context.getString(R.string.tts_error_auth)

        error is SileroTtsException ->
            context.getString(R.string.tts_error_server, error.code)

        error is InsecureHttpException -> context.getString(R.string.tts_error_http_blocked)
        error is TlsConfigurationException -> context.getString(R.string.tts_error_tls_config)
        error is SSLException -> context.getString(R.string.tts_error_certificate)
        error is SocketTimeoutException -> context.getString(R.string.tts_error_timeout)
        error is IOException -> context.getString(R.string.tts_error_network)

        else -> context.getString(R.string.tts_error_unknown)
    }

    // ---------- Системный TTS ----------

    private fun initSystemTtsIfNeeded() {
        if (systemTts != null) {
            if (systemReady) {
                _state.update {
                    it.copy(
                        engine = TtsEngine.System,
                        speed = settings.ttsSpeed,
                        voice = configuredVoice(settings),
                        voices = systemVoiceOptions(),
                    )
                }
                if (desiredPlaying && current != null) {
                    speakSystemCurrent(systemPlayback.value.resumeOffset)
                }
            } else {
                // Инициализация ещё идёт; результат придёт в onSystemInit.
            }
            return
        }
        systemReady = false
        val token = ++systemToken
        val tts = TextToSpeech(context.applicationContext) { status ->
            scope.launch { onSystemInit(token, status) }
        }
        systemTts = tts
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                scope.launch {
                    if (utteranceId != null &&
                        utteranceId == systemPlayback.value.utteranceId && desiredPlaying
                    ) {
                        if (!cast.connected) {
                            _state.update { it.copy(playing = true, loading = false, error = null) }
                        }
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                scope.launch {
                    if (utteranceId != null &&
                        utteranceId == systemPlayback.value.utteranceId && desiredPlaying
                    ) {
                        if (cast.connected) {
                            val file = castFile ?: return@launch
                            val (bytes, cover) = withContext(Dispatchers.IO) {
                                runCatching { file.readBytes() }.getOrNull() to
                                    castCoverFor(_state.value.book)
                            }
                            if (utteranceId != systemPlayback.value.utteranceId || !desiredPlaying) return@launch
                            castFile = null
                            file.delete()
                            if (bytes == null || bytes.isEmpty()) onCastError() else cast.load(bytes, "audio/wav", cover)
                            return@launch
                        }
                        // Говорим системным TTS по фразам: после фразы идём к следующей
                        // или переходим к следующему фрагменту книги.
                        speakSystemCurrent(systemPlayback.value.chunkEnd)
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                scope.launch { onSystemError(utteranceId) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                scope.launch { onSystemError(utteranceId) }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                // Остановку по паузе/переходу контролируем сами через systemPlayback.
            }
        })
    }

    private fun onSystemInit(token: Int, status: Int) {
        // Инициализация устаревшего экземпляра (уже выключен или заменён) не должна
        // сбрасывать текущую озвучку.
        if (token != systemToken) return
        val tts = systemTts
        if (status != TextToSpeech.SUCCESS || tts == null) {
            systemReady = false
            desiredPlaying = false
            runCatching { tts?.shutdown() }
            systemTts = null
            _state.update {
                it.copy(
                    loading = false,
                    playing = false,
                    error = context.getString(R.string.tts_error_system),
                )
            }
            return
        }
        systemReady = true
        val ru = Locale("ru", "RU")
        runCatching {
            val result = tts.setLanguage(ru)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault())
            }
        }
        val all = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
        val ruVoices = all.filter { it.locale.language == "ru" }.sortedBy { it.name }
        val candidates = if (ruVoices.isNotEmpty()) ruVoices else all.sortedBy { it.name }.take(24)
        systemVoiceObjects = candidates.associateBy { it.name }
        systemVoices = buildList {
            add(TtsVoiceOption("", context.getString(R.string.tts_voice_default)))
            candidates.forEach { voice ->
                add(TtsVoiceOption(voice.name, "${voice.name} (${voice.locale.toLanguageTag()})"))
            }
        }
        applySystemVoiceAndRate()
        _state.update {
            it.copy(
                active = it.active,
                engine = TtsEngine.System,
                speed = settings.ttsSpeed,
                voice = configuredVoice(settings),
                voices = systemVoiceOptions(),
                loading = desiredPlaying,
                error = null,
            )
        }
        if (desiredPlaying && current != null) {
            speakSystemCurrent(systemPlayback.value.resumeOffset)
        } else {
            _state.update { it.copy(loading = false, playing = false) }
        }
    }

    private fun applySystemVoiceAndRate() {
        val tts = systemTts ?: return
        runCatching { tts.setSpeechRate(settings.ttsSpeed.coerceIn(0.5f, 2f)) }
        runCatching { tts.setPitch(settings.ttsPitch.coerceIn(0.5f, 2f)) }
        val wanted = settings.ttsSystemVoice
        if (wanted.isNotBlank()) {
            val voice = systemVoiceObjects[wanted]
            if (voice != null) runCatching { tts.voice = voice }
        }
    }

    private fun speakSystemCurrent(fromOffset: Int) {
        val tts = systemTts ?: return
        val seg = current ?: return
        if (!systemReady) return
        if (fromOffset >= seg.text.length) {
            onSystemSegmentFinished()
            return
        }
        // Системный TTS не умеет надёжно сообщать смещение в исходном тексте
        // (подготовленный текст длиннее из-за чисел и сокращений), поэтому читаем
        // фразу отдельным utterance: пауза возобновит именно её с начала.
        val chunk = speechChunkAt(seg.text, fromOffset, SYSTEM_SPEECH_CHUNK_CHARS)
        if (chunk == null) {
            onSystemSegmentFinished()
            return
        }
        val chunkEnd = chunk.start + chunk.text.length
        val spoken = prepareSystemSpeechText(chunk.text, settings.ttsPronunciation)
        if (spoken.isBlank()) {
            speakSystemCurrent(chunkEnd)
            return
        }
        applySystemVoiceAndRate()
        runCatching { tts.setPitch(pitchFor(seg)) }
        runCatching { tts.setSpeechRate(settings.ttsSpeed.coerceIn(0.5f, 2f)) }
        val id = "mr-${++utteranceSeq}"
        systemPlayback.update { it.onSpoken(id, chunkEnd, chunk.start) }
        val result = runCatching {
            if (cast.connected) {
                val file = File.createTempFile("cast-", ".wav", context.cacheDir)
                castFile = file
                tts.synthesizeToFile(spoken, Bundle(), file, id)
            } else {
                tts.speak(spoken, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
            }
        }.getOrDefault(TextToSpeech.ERROR)
        if (result == TextToSpeech.SUCCESS) {
            _state.update {
                it.copy(
                    active = true,
                    engine = TtsEngine.System,
                    segment = seg,
                    loading = cast.connected,
                    playing = !cast.connected,
                    error = null,
                )
            }
        } else {
            clearCastMedia()
            desiredPlaying = false
            _state.update {
                it.copy(
                    loading = false,
                    playing = false,
                    error = context.getString(R.string.tts_error_system),
                )
            }
        }
    }

    private fun onSystemSegmentFinished() {
        if (!advanceSegment()) return
        systemPlayback.update { it.onSegmentChanged() }
        if (desiredPlaying) speakSystemCurrent(0)
    }

    private fun onSystemError(utteranceId: String?) {
        if (utteranceId == null || utteranceId != systemPlayback.value.utteranceId) return
        clearCastMedia()
        desiredPlaying = false
        _state.update {
            it.copy(
                loading = false,
                playing = false,
                error = context.getString(R.string.tts_error_system),
            )
        }
    }

    private fun shutdownSystemTts() {
        systemToken++
        systemPlayback.update { it.onSegmentChanged() }
        systemReady = false
        runCatching { systemTts?.stop() }
        runCatching { systemTts?.shutdown() }
        systemTts = null
        systemVoiceObjects = emptyMap()
        systemVoices = emptyList()
    }

    private fun systemVoiceOptions(): List<TtsVoiceOption> =
        if (systemVoices.isEmpty()) {
            listOf(TtsVoiceOption("", context.getString(R.string.tts_voice_default)))
        } else {
            systemVoices
        }

    // ---------- Общие помощники ----------

    /**
     * Новое состояние плеера с сохранением таймера сна: таймер живёт отдельно
     * от состояния и не должен «исчезать» из интерфейса при перезапуске озвучки.
     */
    private fun freshState(loading: Boolean = false, error: String? = null): TtsUiState =
        _state.value.copy(
            active = true,
            playing = false,
            loading = loading,
            title = bookTitle,
            bookId = bookId,
            segment = null,
            chapterTitle = null,
            fragmentIndex = 0,
            fragmentCount = 0,
            engine = settings.ttsEngine,
            speed = settings.ttsSpeed,
            voice = configuredVoice(settings),
            voices = initialVoices(settings),
            error = error,
            sleepTimerMinutes = (sleepTimerDurationMs / 60_000L).toInt(),
            sleepTimerDeadlineMs = sleepTimerDeadlineMs,
        )

    private fun configuredVoice(source: ReaderSettings): String =
        if (source.ttsEngine == TtsEngine.System) source.ttsSystemVoice else source.ttsSileroVoice

    private fun initialVoices(source: ReaderSettings): List<TtsVoiceOption> =
        if (source.ttsEngine == TtsEngine.System) systemVoiceOptions()
        else sileroVoiceOptions(source.ttsSileroVoice)

    private fun updateConfigState(
        segment: TtsSegment,
        loading: Boolean,
        error: String?,
        playing: Boolean,
    ) {
        val desiredVoices = when (settings.ttsEngine) {
            TtsEngine.Silero -> sileroVoiceOptions(settings.ttsSileroVoice)
            TtsEngine.System -> systemVoiceOptions()
        }
        _state.update {
            it.copy(
                active = true,
                engine = settings.ttsEngine,
                speed = settings.ttsSpeed,
                voice = configuredVoice(settings),
                voices = desiredVoices,
                title = bookTitle,
                bookId = bookId,
                segment = segment,
                chapterTitle = navigator?.chapterTitle,
                fragmentIndex = navigator?.fragmentIndex ?: 0,
                fragmentCount = navigator?.fragmentCount ?: 0,
                loading = loading,
                playing = playing,
                error = error,
            )
        }
    }

    private companion object {
        /** Сколько MP3-фрагментов держать в кэше: текущий, следующий и немного предыдущих. */
        const val MAX_CACHED_AUDIO = 8
        /** Сколько раз повторять запрос к Silero при сетевой ошибке. */
        const val SILERO_RETRIES = 3
        /** Сколько всего ждать ответа сервера Silero на один фрагмент, включая повторы. */
        const val SILERO_RESPONSE_TIMEOUT_MS = 20_000L
        /** Минимальный запас времени, ради которого ещё имеет смысл делать повтор. */
        const val MIN_RETRY_WINDOW_MS = 1_000L
        /** Насколько ниже читать примечания при выбранном режиме. */
        const val NOTE_PITCH_FACTOR = 0.86f
        /** Размер фразы для системного TTS: пауза возобновляет её с начала. */
        const val SYSTEM_SPEECH_CHUNK_CHARS = 120
    }
}
