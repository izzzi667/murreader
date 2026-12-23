package com.reader.app.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.reader.app.data.BookPosition
import com.reader.app.data.ReaderSettings
import com.reader.app.data.SileroTtsClient
import com.reader.app.data.TtsNavigator
import com.reader.app.data.TtsSegment
import com.reader.app.data.prepareSpeechText
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    private val client = SileroTtsClient()
    private var navigator: TtsNavigator? = null
    private var job: Job? = null

    @Volatile
    private var clip: Clip? = null

    @Volatile
    private var generation = 0

    /** Сколько событий STOP ожидается от ручной остановки (пауза), а не от конца фрагмента. */
    @Volatile
    private var expectedStops = 0
    private var follow: ((BookPosition) -> Unit)? = null

    /** Запускает озвучку с текущей позиции или ставит на паузу/продолжает. */
    fun toggle(book: ParsedBook, from: BookPosition, settings: ReaderSettings, follow: (BookPosition) -> Unit) {
        if (!active) {
            start(book, from, settings, follow)
        } else if (playing) {
            pause()
        } else {
            resume()
        }
    }

    fun start(book: ParsedBook, from: BookPosition, settings: ReaderSettings, follow: (BookPosition) -> Unit) {
        stop()
        this.follow = follow
        val nav = TtsNavigator(book, settings.ttsNoteMode)
        navigator = nav
        segment = nav.startAt(from)
        active = true
        error = null
        segment?.let { play(it, settings) }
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
        clip?.let { runCatching { it.stop() }; runCatching { it.close() } }
        clip = null
        playing = false
        loading = false
        active = false
        segment = null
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

    private fun play(fragment: TtsSegment, settings: ReaderSettings) {
        generation++
        val myGeneration = generation
        job?.cancel()
        clip?.let { runCatching { it.stop() }; runCatching { it.close() } }
        clip = null
        playing = false
        loading = true
        error = null

        job = scope.launch {
            try {
                val text = prepareSpeechText(fragment.text, settings.ttsPronunciation)
                val bytes = withContext(Dispatchers.IO) {
                    client.synthesize(
                        baseUrl = settings.ttsServerUrl,
                        text = text,
                        voice = settings.ttsSileroVoice,
                        speed = settings.ttsSpeed,
                        apiKey = settings.ttsApiKey,
                        trustMode = settings.ttsCertificateTrust,
                        customCertificate = settings.ttsCustomCertificate,
                        responseFormat = "wav",
                    )
                }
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
            } catch (e: Exception) {
                error = e.message ?: "Не удалось озвучить фрагмент"
                playing = false
            } finally {
                loading = false
            }
        }
    }
}
