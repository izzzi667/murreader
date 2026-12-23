package com.reader.app.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Системный TTS для десктопа через штатные средства ОС.
 *
 * Linux: espeak-ng/espeak, macOS: say, Windows: System.Speech через PowerShell.
 * Возвращает WAV, который дальше проигрывается тем же Clip'ом, что и Silero.
 */
object DesktopSystemTts {
    private val os: String = System.getProperty("os.name").lowercase()

    val available: Boolean by lazy {
        when {
            os.contains("win") -> commandExists("powershell")
            os.contains("mac") -> commandExists("say")
            else -> commandExists("espeak-ng") || commandExists("espeak")
        }
    }

    suspend fun synthesize(
        text: String,
        voice: String,
        speed: Float,
        pitch: Float,
    ): ByteArray? = withContext(Dispatchers.IO) {
        when {
            os.contains("win") -> windows(text, voice, speed)
            os.contains("mac") -> mac(text, voice, speed)
            else -> linux(text, voice, speed, pitch)
        }
    }

    private fun linux(text: String, voice: String, speed: Float, pitch: Float): ByteArray? {
        val command = when {
            commandExists("espeak-ng") -> "espeak-ng"
            commandExists("espeak") -> "espeak"
            else -> return null
        }
        val args = mutableListOf(command)
        if (voice.isNotBlank()) {
            args += "-v"
            args += voice
        }
        args += "-s"
        args += (speed * 175f).roundToInt().coerceIn(80, 450).toString()
        args += "-p"
        args += (pitch * 50f).roundToInt().coerceIn(0, 99).toString()
        args += "--stdout"
        args += text
        return runProcess(args, timeoutSeconds = 30)
    }

    private fun mac(text: String, voice: String, speed: Float): ByteArray? {
        if (!commandExists("say")) return null
        val temp = File.createTempFile("murreader-tts-", ".wav")
        try {
            val args = mutableListOf(
                "say",
                "-r",
                (speed * 180f).roundToInt().coerceIn(80, 450).toString(),
                "--data-format=LEI16@22050",
                "-o",
                temp.absolutePath,
            )
            if (voice.isNotBlank()) {
                args += "-v"
                args += voice
            }
            args += text
            val process = ProcessBuilder(args).redirectErrorStream(true).start()
            process.inputStream.readBytes()
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0) return null
            return temp.takeIf { it.isFile && it.length() > 44 }?.readBytes()
        } catch (_: Exception) {
            return null
        } finally {
            temp.delete()
        }
    }

    private fun windows(text: String, voice: String, speed: Float): ByteArray? {
        if (!commandExists("powershell")) return null
        val temp = File.createTempFile("murreader-tts-", ".wav")
        val escapedText = text.replace("'", "''")
        val escapedVoice = voice.replace("'", "''")
        val escapedPath = temp.absolutePath.replace("'", "''")
        val rate = ((speed - 1f) * 5f).roundToInt().coerceIn(-10, 10)
        val script = """
            Add-Type -AssemblyName System.Speech
            ${'$'}s = New-Object System.Speech.Synthesis.SpeechSynthesizer
            ${'$'}s.Rate = $rate
            try { if ('$escapedVoice' -ne '') { ${'$'}s.SelectVoice('$escapedVoice') } } catch { }
            ${'$'}s.SetOutputToWaveFile('$escapedPath')
            ${'$'}s.Speak('$escapedText')
            ${'$'}s.Dispose()
        """.trimIndent()
        return try {
            val process = ProcessBuilder("powershell", "-NoProfile", "-Command", script)
                .redirectErrorStream(true)
                .start()
            process.inputStream.readBytes()
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0) return null
            temp.takeIf { it.isFile && it.length() > 44 }?.readBytes()
        } catch (_: Exception) {
            null
        } finally {
            temp.delete()
        }
    }

    private fun runProcess(args: List<String>, timeoutSeconds: Long): ByteArray? {
        return try {
            val process = ProcessBuilder(args).redirectErrorStream(false).start()
            val bytes = process.inputStream.readBytes()
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0 || bytes.size <= 44) null else bytes
        } catch (_: Exception) {
            null
        }
    }

    private fun commandExists(command: String): Boolean = runCatching {
        val probe = if (os.contains("win")) {
            listOf("where", command)
        } else {
            listOf("sh", "-c", "command -v $command")
        }
        val process = ProcessBuilder(probe).redirectErrorStream(true).start()
        process.inputStream.readBytes()
        process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0
    }.getOrDefault(false)
}
