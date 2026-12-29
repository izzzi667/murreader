package com.reader.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Сервис машинного перевода выделенного фрагмента. */
enum class TranslationEngine { Google, DeepL, Yandex, LibreTranslate }

/** Язык, на который переводится выделенный текст. */
enum class TranslationLanguage(val code: String) {
    Russian("ru"),
    English("en"),
    German("de"),
    French("fr"),
    Spanish("es"),
    Italian("it"),
    Portuguese("pt"),
    Polish("pl"),
    Ukrainian("uk"),
    Turkish("tr"),
    Chinese("zh-CN"),
    Japanese("ja"),
    Korean("ko"),
}

/** Причина ошибки перевода: текст для пользователя подбирает UI. */
enum class TranslationFailure { MissingConfig, Unauthorized, RateLimited, BadResponse, Server }

/** Ошибка сервиса перевода: вид, HTTP-код и выделенный сервером текст. */
class TranslationException(
    val failure: TranslationFailure,
    val httpCode: Int? = null,
    val detail: String? = null,
) : IOException(detail ?: failure.name)

data class TranslationResult(
    val text: String,
    val detectedSource: String? = null,
)

/** Настройки одного запроса перевода (собираются из [ReaderSettings]). */
data class TranslationConfig(
    val engine: TranslationEngine,
    val target: TranslationLanguage,
    val apiKey: String = "",
    val folderId: String = "",
    val serverUrl: String = "",
    /** Пользователь явно разрешил HTTP для своего сервера LibreTranslate. */
    val allowInsecureHttp: Boolean = false,
)

/** Конфигурация перевода из общих настроек приложения. */
fun ReaderSettings.translationConfig(): TranslationConfig = TranslationConfig(
    engine = translationEngine,
    target = translationTarget,
    apiKey = when (translationEngine) {
        TranslationEngine.DeepL -> deeplApiKey
        TranslationEngine.Yandex -> yandexApiKey
        TranslationEngine.LibreTranslate -> libreTranslateApiKey
        TranslationEngine.Google -> ""
    },
    folderId = yandexFolderId,
    serverUrl = libreTranslateUrl,
    allowInsecureHttp = libreAllowInsecureHttp,
)

/**
 * Клиент машинного перевода без Android-зависимостей.
 *
 * По умолчанию используется Google Translate (auto → выбранный язык, без ключа).
 * Дополнительно поддерживаются DeepL, Yandex Translate API v2 и LibreTranslate.
 * Длинный текст режется на части на границах предложений/слов и переводится по частям.
 */
class TranslationClient(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 30_000,
    private val googleUrl: String = "https://translate.googleapis.com/translate_a/single",
    private val deeplFreeUrl: String = "https://api-free.deepl.com/v2/translate",
    private val deeplProUrl: String = "https://api.deepl.com/v2/translate",
    private val yandexUrl: String = "https://translate.api.cloud.yandex.net/translate/v2/translate",
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun translate(text: String, config: TranslationConfig): TranslationResult =
        withContext(Dispatchers.IO) {
            if (text.isBlank()) return@withContext TranslationResult("")
            val chunks = translationChunks(text)
            if (chunks.size == 1) return@withContext translateChunk(chunks[0], config)
            val parts = chunks.map { translateChunk(it, config) }
            TranslationResult(
                text = parts.joinToString(" ") { it.text },
                detectedSource = parts.firstNotNullOfOrNull { it.detectedSource },
            )
        }

    private fun translateChunk(text: String, config: TranslationConfig): TranslationResult =
        when (config.engine) {
            TranslationEngine.Google -> google(text, config.target)
            TranslationEngine.DeepL -> deepl(text, config)
            TranslationEngine.Yandex -> yandex(text, config)
            TranslationEngine.LibreTranslate -> libre(text, config)
        }

    private fun google(text: String, target: TranslationLanguage): TranslationResult {
        val body = formBody(
            "client" to "gtx",
            "sl" to "auto",
            "tl" to target.code,
            "dt" to "t",
            "q" to text,
        )
        val raw = request(googleUrl, body, FORM)
        val root = parseJson(raw) as? JsonArray
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val segments = root.getOrNull(0) as? JsonArray
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val translated = buildString {
            segments.forEach { segment ->
                val part = ((segment as? JsonArray)?.getOrNull(0) as? JsonPrimitive)
                    ?.takeIf { it.isString }?.content
                if (part != null) append(part)
            }
        }
        if (translated.isBlank()) throw TranslationException(TranslationFailure.BadResponse)
        val detected = (root.getOrNull(2) as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
        return TranslationResult(translated.trim(), detected?.lowercase())
    }

    private fun deepl(text: String, config: TranslationConfig): TranslationResult {
        val key = config.apiKey.trim()
        if (key.isEmpty()) throw TranslationException(TranslationFailure.MissingConfig)
        val url = if (key.endsWith(":fx", ignoreCase = true)) deeplFreeUrl else deeplProUrl
        val body = formBody(
            "text" to text,
            "target_lang" to deeplTarget(config.target),
        )
        val raw = request(url, body, FORM, mapOf("Authorization" to "DeepL-Auth-Key $key"))
        val root = parseJson(raw) as? JsonObject
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val first = (root["translations"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val translated = (first["text"] as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val detected = (first["detected_source_language"] as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
        return TranslationResult(translated.trim(), detected?.lowercase())
    }

    private fun yandex(text: String, config: TranslationConfig): TranslationResult {
        val key = config.apiKey.trim()
        val folderId = config.folderId.trim()
        if (key.isEmpty() || folderId.isEmpty()) {
            throw TranslationException(TranslationFailure.MissingConfig)
        }
        val payload = buildJsonObject {
            put("folderId", folderId)
            put("targetLanguageCode", yandexTarget(config.target))
            put("format", "PLAIN_TEXT")
            put("texts", JsonArray(listOf(JsonPrimitive(text))))
        }.toString().toByteArray(Charsets.UTF_8)
        val raw = request(
            yandexUrl,
            payload,
            JSON,
            mapOf("Authorization" to "Api-Key $key"),
        )
        val root = parseJson(raw) as? JsonObject
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val first = (root["translations"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val translated = (first["text"] as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val detected = (first["detectedLanguageCode"] as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
        return TranslationResult(translated.trim(), detected?.lowercase())
    }

    private fun libre(text: String, config: TranslationConfig): TranslationResult {
        val base = try {
            normalizeServerUrl(config.serverUrl)
        } catch (_: IllegalArgumentException) {
            throw TranslationException(TranslationFailure.MissingConfig)
        }
        if (base.isBlank()) throw TranslationException(TranslationFailure.MissingConfig)
        try {
            NetworkPolicy.requireAllowed("$base/translate", config.allowInsecureHttp)
        } catch (e: InsecureHttpException) {
            throw TranslationException(TranslationFailure.MissingConfig, detail = e.message)
        }
        val key = config.apiKey.trim()
        val payload = buildJsonObject {
            put("q", text)
            put("source", "auto")
            put("target", libreTarget(config.target))
            put("format", "text")
            if (key.isNotEmpty()) put("api_key", key)
        }.toString().toByteArray(Charsets.UTF_8)
        val raw = request("$base/translate", payload, JSON)
        val root = parseJson(raw) as? JsonObject
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val translated = (root["translatedText"] as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
            ?: throw TranslationException(TranslationFailure.BadResponse)
        val detected = ((root["detectedLanguage"] as? JsonObject)?.get("language") as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
            ?: (root["detectedLanguage"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return TranslationResult(translated.trim(), detected?.lowercase())
    }

    private fun request(
        url: String,
        body: ByteArray,
        contentType: String,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.useCaches = false
            connection.doOutput = true
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "MurReader/0.2 (Android)")
            connection.setRequestProperty("Content-Type", contentType)
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val raw = runCatching {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                throw httpFailure(code, raw)
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun httpFailure(code: Int, raw: String): TranslationException {
        val failure = when (code) {
            401, 403 -> TranslationFailure.Unauthorized
            429, 456 -> TranslationFailure.RateLimited
            else -> TranslationFailure.Server
        }
        return TranslationException(failure, code, extractErrorDetail(raw))
    }

    private fun extractErrorDetail(raw: String): String? {
        if (raw.isBlank()) return null
        val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        val detail = (obj["message"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (obj["error"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: ((obj["error"] as? JsonObject)?.get("message") as? JsonPrimitive)?.content
            ?: ((obj["details"] as? JsonArray)?.firstOrNull() as? JsonObject)
                ?.let { it["message"] as? JsonPrimitive }?.content
        return detail?.takeIf { it.isNotBlank() }?.take(200)
    }

    private fun parseJson(raw: String): JsonElement =
        runCatching { json.parseToJsonElement(raw) }.getOrElse {
            throw TranslationException(TranslationFailure.BadResponse)
        }

    private fun formBody(vararg pairs: Pair<String, String>): ByteArray =
        pairs.joinToString("&") { (name, value) ->
            "${URLEncoder.encode(name, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
        }.toByteArray(Charsets.UTF_8)

    private fun deeplTarget(language: TranslationLanguage): String = when (language) {
        TranslationLanguage.Russian -> "RU"
        TranslationLanguage.English -> "EN-US"
        TranslationLanguage.German -> "DE"
        TranslationLanguage.French -> "FR"
        TranslationLanguage.Spanish -> "ES"
        TranslationLanguage.Italian -> "IT"
        TranslationLanguage.Portuguese -> "PT-BR"
        TranslationLanguage.Polish -> "PL"
        TranslationLanguage.Ukrainian -> "UK"
        TranslationLanguage.Turkish -> "TR"
        TranslationLanguage.Chinese -> "ZH"
        TranslationLanguage.Japanese -> "JA"
        TranslationLanguage.Korean -> "KO"
    }

    private fun yandexTarget(language: TranslationLanguage): String = when (language) {
        TranslationLanguage.Chinese -> "zh"
        else -> language.code
    }

    private fun libreTarget(language: TranslationLanguage): String = when (language) {
        TranslationLanguage.Chinese -> "zh"
        else -> language.code
    }

    private companion object {
        const val FORM = "application/x-www-form-urlencoded; charset=utf-8"
        const val JSON = "application/json; charset=utf-8"
    }
}

/** Режет длинный текст на части не длиннее [limit] символов по предложениям или пробелам. */
internal fun translationChunks(text: String, limit: Int = 3500): List<String> {
    if (text.length <= limit) return listOf(text.trim()).filter { it.isNotEmpty() }
    val chunks = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + limit, text.length)
        if (end < text.length) {
            val window = text.substring(start, end)
            val boundary = listOf(
                window.lastIndexOf('\n'),
                window.lastIndexOf(". "),
                window.lastIndexOf("! "),
                window.lastIndexOf("? "),
                window.lastIndexOf(' '),
            ).max()
            if (boundary > limit / 3) end = start + boundary + 1
        }
        val chunk = text.substring(start, end).trim()
        if (chunk.isNotEmpty()) chunks += chunk
        start = end
        while (start < text.length && text[start].isWhitespace()) start++
    }
    return chunks.ifEmpty { listOf(text.trim()) }
}
