package com.reader.app.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.reader.app.data.BookPosition
import com.reader.app.data.ReaderSettings
import com.reader.app.data.SileroTtsClient
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsNavigator
import com.reader.app.data.TtsNoteMode
import com.reader.app.data.TtsSegment
import com.reader.app.data.isRetryableTtsError
import com.reader.app.data.prepareSpeechText
import com.reader.app.desktop.DesktopSystemTts
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.LineEvent

/**
 * Озвучка книги на десктопе через Silero API.
 *
 * Текст готовится той же [prepareSpeechText], что и в Android-версии (сокращения,
 * числа, ударения), синтезируется в WAV и проигрывается Clip'ом: это даёт
 * паузу с продолжением. Кнопки «Назад/Вперёд» переходят на соседнюю главу.
 */
class DesktopTtsPlayer(private val scope: CoroutineScope) {
    var active by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var segment by mutableStateOf<TtsSegment?>(null)
        private set
    var bookId: String? = null
        private set

    var sleepTimerMinutes by mutableIntStateOf(0)
        private set
    var sleepTimerDeadlineMs by mutableLongStateOf(0L)
        private set

    private val client = SileroTtsClient()
    private var navigator: TtsNavigator? = null
    private var job: Job? = null
    private var sleepJob: Job? = null
    private var preloadJob: Job? = null
    private val cache = LinkedHashMap<String, ByteArray>(16, 0.75f, true)

    @Volatile
    private var clip: Clip? = null

    @Volatile
    private var generation = 0

    /** Сколько событий STOP ожидается от ручной остановки (пауза), а не от конца фрагмента. */
    @Volatile
    private var expectedStops = 0
    private var follow: ((BookPosition) -> Unit)? = null

    /** Запускает озвучку с текущей позиции или ставит на паузу/продолжает. */
    fun toggle(
        bookId: String,
        book: ParsedBook,
        from: BookPosition,
        settings: ReaderSettings,
        follow: (BookPosition) -> Unit,
    ) {
        if (!active) {
            start(bookId, book, from, settings, follow)
        } else if (playing) {
            pause()
        } else {
            resume()
        }
    }

    fun start(
        bookId: String,
        book: ParsedBook,
        from: BookPosition,
        settings: ReaderSettings,
        follow: (BookPosition) -> Unit,
    ) {
        stop()
        this.bookId = bookId
        this.follow = follow
        val nav = TtsNavigator(book, settings.ttsNoteMode)
        navigator = nav
        segment = nav.startAt(from)
        active = true
        error = null
        segment?.let { play(it, settings) }
    }

    /** Переподключает читалку к уже играющей озвучке после повторного открытия книги. */
    fun attachFollow(bookId: String, follow: (BookPosition) -> Unit) {
        if (this.bookId == bookId) this.follow = follow
    }

    fun detachFollow(bookId: String) {
        if (this.bookId == bookId) follow = null
    }

    fun pause() {
        val current = clip ?: return
        if (!playing) return
        expectedStops++
        current.stop()
        playing = false
    }

    fun resume() {
        val current = clip
        if (current != null && !playing) {
            current.start()
            playing = true
        }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
        preloadJob?.cancel()
        preloadJob = null
        sleepJob?.cancel()
        sleepJob = null
        sleepTimerMinutes = 0
        sleepTimerDeadlineMs = 0L
        clip?.let { runCatching { it.stop() }; runCatching { it.close() } }
        clip = null
        playing = false
        loading = false
        active = false
        segment = null
        bookId = null
    }

    fun nextChapter(settings: ReaderSettings) {
        val next = navigator?.nextChapter() ?: return
        segment = next
        play(next, settings)
    }

    fun previousChapter(settings: ReaderSettings) {
        val previous = navigator?.previousChapter() ?: return
        segment = previous
        play(previous, settings)
    }

    /** Таймер сна: останавливает озвучку, если пользователь не проявлял активности. */
    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepJob = null
        sleepTimerMinutes = minutes.coerceAtLeast(0)
        if (sleepTimerMinutes == 0) {
            sleepTimerDeadlineMs = 0L
            return
        }
        sleepTimerDeadlineMs = System.currentTimeMillis() + sleepTimerMinutes * 60_000L
        sleepJob = scope.launch {
            while (true) {
                delay(1000L)
                if (System.currentTimeMillis() >= sleepTimerDeadlineMs) {
                    stop()
                    break
                }
            }
        }
    }

    /** Любое действие пользователя отодвигает срабатывание таймера сна. */
    fun noteActivity() {
        if (sleepTimerMinutes > 0) {
            sleepTimerDeadlineMs = System.currentTimeMillis() + sleepTimerMinutes * 60_000L
        }
    }

    private fun play(fragment: TtsSegment, settings: ReaderSettings) {
        generation++
        val myGeneration = generation
        job?.cancel()
        preloadJob?.cancel()
        clip?.let { runCatching { it.stop() }; runCatching { it.close() } }
        clip = null
        playing = false
        loading = true
        error = null

        job = scope.launch {
            try {
                val text = prepareSpeechText(fragment.text, settings.ttsPronunciation)
                val pitch = pitchFor(fragment, settings)
                val bytes = synthesizeCached(text, settings, pitch)
                val player = withContext(Dispatchers.IO) {
                    val stream = AudioSystem.getAudioInputStream(ByteArrayInputStream(bytes))
                    AudioSystem.getClip().apply { open(stream) }
                }
                if (myGeneration != generation) {
                    runCatching { player.close() }
                    return@launch
                }
                clip = player
                player.addLineListener { event ->
                    if (event.type == LineEvent.Type.STOP) {
                        if (expectedStops > 0) {
                            expectedStops--
                            return@addLineListener
                        }
                        scope.launch {
                            if (myGeneration != generation) return@launch
                            runCatching { player.close() }
                            clip = null
                            playing = false
                            // Естественный конец фрагмента: идём к следующему.
                            val next = navigator?.next()
                            if (next != null) {
                                segment = next
                                follow?.invoke(BookPosition(next.chapterIndex, next.paragraphIndex, next.startOffset))
                                play(next, settings)
                            } else {
                                active = false
                            }
                        }
                    }
                }
                player.start()
                playing = true
                follow?.invoke(BookPosition(fragment.chapterIndex, fragment.paragraphIndex, fragment.startOffset))
                preloadNext(settings)
            } catch (e: Exception) {
                error = e.message ?: "Не удалось озвучить фрагмент"
                playing = false
            } finally {
                loading = false
            }
        }
    }

    private fun pitchFor(fragment: TtsSegment, settings: ReaderSettings): Float =
        if (fragment.isNote && settings.ttsNoteMode == TtsNoteMode.LowerPitch) {
            (settings.ttsPitch * NOTE_PITCH_FACTOR).coerceIn(0.5f, 2f)
        } else {
            settings.ttsPitch
        }

    private fun cacheKey(text: String, settings: ReaderSettings, pitch: Float): String =
        "${settings.ttsEngine}|${settings.ttsServerUrl}|${settings.ttsSileroVoice}|" +
            "${settings.ttsSystemVoice}|$pitch|${settings.ttsSpeed}|$text"

    private suspend fun synthesizeCached(
        text: String,
        settings: ReaderSettings,
        pitch: Float,
    ): ByteArray {
        val key = cacheKey(text, settings, pitch)
        synchronized(cache) { cache[key] }?.let { return it }
        val bytes = synthesizeWithRetry(text, settings, pitch)
        synchronized(cache) {
            cache[key] = bytes
            while (cache.size > MAX_CACHED_AUDIO) {
                val oldest = cache.keys.firstOrNull() ?: break
                cache.remove(oldest)
            }
        }
        return bytes
    }

    private suspend fun synthesizeWithRetry(
        text: String,
        settings: ReaderSettings,
        pitch: Float,
    ): ByteArray {
        if (settings.ttsEngine == TtsEngine.System) {
            val bytes = DesktopSystemTts.synthesize(
                text = text,
                voice = settings.ttsSystemVoice,
                speed = settings.ttsSpeed,
                pitch = pitch,
            )
            if (bytes != null) return bytes
            throw IllegalStateException(
                "Системный TTS недоступен. Установите espeak-ng/espeak или выберите Silero.",
            )
        }
        var attempt = 0
        while (true) {
            try {
                return client.synthesize(
                    baseUrl = settings.ttsServerUrl,
                    text = text,
                    voice = settings.ttsSileroVoice,
                    speed = settings.ttsSpeed,
                    apiKey = settings.ttsApiKey,
                    trustMode = settings.ttsCertificateTrust,
                    customCertificate = settings.ttsCustomCertificate,
                    responseFormat = "wav",
                    allowInsecureHttp = settings.ttsAllowInsecureHttp,
                )
            } catch (e: Exception) {
                if (attempt < SILERO_RETRIES - 1 && isRetryableTtsError(e)) {
                    attempt++
                    delay(500L * attempt)
                    continue
                }
                throw e
            }
        }
    }

    private fun preloadNext(settings: ReaderSettings) {
        val next = navigator?.peekNext() ?: return
        preloadJob?.cancel()
        preloadJob = scope.launch {
            runCatching {
                val text = prepareSpeechText(next.text, settings.ttsPronunciation)
                synthesizeCached(text, settings, pitchFor(next, settings))
            }
        }
    }

    private companion object {
        const val MAX_CACHED_AUDIO = 8
        const val SILERO_RETRIES = 3
        const val NOTE_PITCH_FACTOR = 0.86f
    }
}
