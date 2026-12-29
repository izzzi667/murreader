package com.reader.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Ответ KOSync-сервера с ошибкой: код нужен, чтобы UI подсказал причину. */
class KosyncHttpException(val code: Int, val detail: String? = null) : IOException("HTTP $code")

/** Сообщение сервера из тела ошибки (`{"message": "..."}`), если оно есть. */
fun kosyncServerMessage(detail: String?): String? = detail?.let { raw ->
    runCatching {
        val obj = Json.parseToJsonElement(raw) as? JsonObject
        (obj?.get("message") as? JsonPrimitive)?.content
    }.getOrNull()
}

/**
 * Клиент протокола KOSync (KOReader sync server): HTTP и JSON без Android.
 *
 * Запросы подписываются заголовками `X-Auth-User` и `X-Auth-Key` (MD5 пароля).
 * Адреса: `/users/auth`, `/syncs/progress` (PUT), `/syncs/progress/<document>` (GET).
 */
class KosyncClient(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 20_000,
) {

    /** Проверка логина и пароля; возвращает имя пользователя с сервера. */
    fun authorize(
        serverUrl: String,
        username: String,
        userKey: String,
        allowInsecureHttp: Boolean = false,
    ): String {
        val text = request(serverUrl, "/users/auth", "GET", username, userKey, allowInsecureHttp = allowInsecureHttp)
        return jsonObject(text)?.text("username")?.takeIf { it.isNotBlank() } ?: username
    }

    /** Прогресс книги с сервера; null — для этой книги на сервере ничего нет. */
    fun getProgress(
        serverUrl: String,
        username: String,
        userKey: String,
        document: String,
        allowInsecureHttp: Boolean = false,
    ): KosyncProgress? = try {
        val text = request(
            serverUrl,
            "/syncs/progress/$document",
            "GET",
            username,
            userKey,
            allowInsecureHttp = allowInsecureHttp,
        )
        parseProgress(text, document)
    } catch (e: KosyncHttpException) {
        if (e.code == 404) null else throw e
    }

    /** Отправляет прогресс и возвращает сохранённое сервером состояние. */
    fun updateProgress(
        serverUrl: String,
        username: String,
        userKey: String,
        document: String,
        progress: String,
        percentage: Float,
        device: String,
        deviceId: String,
        allowInsecureHttp: Boolean = false,
    ): KosyncProgress {
        val body = buildJsonObject {
            put("document", document)
            put("progress", progress)
            put("percentage", percentage)
            put("device", device)
            put("device_id", deviceId)
        }.toString()
        val text = request(
            serverUrl,
            "/syncs/progress",
            "PUT",
            username,
            userKey,
            body,
            allowInsecureHttp = allowInsecureHttp,
        )
        return parseProgress(text, document).copy(
            progress = jsonObject(text)?.text("progress") ?: progress,
            percentage = jsonObject(text)?.number("percentage")?.toFloat() ?: percentage,
        )
    }

    private fun request(
        serverUrl: String,
        path: String,
        method: String,
        username: String,
        userKey: String,
        body: String? = null,
        allowInsecureHttp: Boolean = false,
    ): String {
        val base = normalizeServerUrl(serverUrl)
        if (base.isBlank()) throw IOException("Не указан адрес сервера")
        val url = base + path
        // Пароль/ключ не должны уходить открытым текстом без явного подтверждения.
        NetworkPolicy.requireAllowed(url, allowInsecureHttp)
        val origin = URI(base)
        val connection = URL(url).openConnection() as HttpURLConnection
        // Не следуем редиректам автоматически: HttpURLConnection может переслать
        // X-Auth-Key на другой сервер или при переходе HTTPS → HTTP.
        connection.instanceFollowRedirects = false
        try {
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.requestMethod = method
            connection.setRequestProperty("Accept", ACCEPT)
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("X-Auth-User", username)
            connection.setRequestProperty("X-Auth-Key", userKey)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val target = connection.getHeaderField("Location")?.let { origin.resolve(it) }
                if (target == null || target.scheme != origin.scheme || target.host != origin.host ||
                    target.effectivePort() != origin.effectivePort()
                ) {
                    throw IOException("Небезопасный редирект KOSync: проверьте адрес сервера")
                }
                throw IOException("KOSync возвращает редирект; укажите конечный HTTPS-адрес сервера")
            }
            if (code !in 200..299) {
                val detail = runCatching {
                    connection.errorStream?.bufferedReader()?.use { it.readText().take(300) }
                }.getOrNull()
                throw KosyncHttpException(code, detail)
            }
            return connection.inputStream.use { input ->
                input.bufferedReader().readLimited(MAX_RESPONSE_CHARS)
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Разбор ответа с прогрессом: поля могут быть строками или числами. */
    private fun parseProgress(text: String, fallbackDocument: String): KosyncProgress {
        val obj = jsonObject(text)
        val timestamp = obj?.number("timestamp")?.toLong()
        return KosyncProgress(
            document = obj?.text("document") ?: fallbackDocument,
            progress = obj?.text("progress").orEmpty(),
            percentage = obj?.number("percentage")?.toFloat() ?: 0f,
            device = obj?.text("device"),
            deviceId = obj?.text("device_id"),
            timestamp = timestamp,
            timestampMs = timestamp?.times(1000L),
            timestampSecondsOnly = timestamp != null,
        )
    }

    private fun jsonObject(text: String): JsonObject? =
        runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.text(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content

    private fun JsonObject.number(name: String): Double? = text(name)?.toDoubleOrNull()

    companion object {
        private const val USER_AGENT = "MurReader/0.1 (Android)"
        private const val ACCEPT = "application/vnd.koreader.v1+json"
    }
}

private fun URI.effectivePort(): Int = when {
    port >= 0 -> port
    scheme.equals("https", ignoreCase = true) -> 443
    else -> 80
}

private fun java.io.Reader.readLimited(limit: Int): String {
    val buffer = CharArray(8192)
    val result = StringBuilder()
    while (true) {
        val read = read(buffer, 0, minOf(buffer.size, limit - result.length + 1))
        if (read < 0) return result.toString()
        result.append(buffer, 0, read)
        if (result.length > limit) throw IOException("Слишком большой ответ KOSync")
    }
}

private const val MAX_RESPONSE_CHARS = 1024 * 1024

/** Адрес сервера без хвостового слэша; без схемы считаем, что это https. */
fun normalizeServerUrl(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return ""
    val lower = trimmed.lowercase()
    val hasScheme = trimmed.contains("://")
    val scheme = when {
        lower.startsWith("http://") -> "http://"
        lower.startsWith("https://") -> "https://"
        hasScheme -> throw IllegalArgumentException("Поддерживаются только http:// и https://")
        else -> "https://"
    }
    val rest = (if (hasScheme) trimmed.substringAfter("://") else trimmed).trim().trimEnd('/')
    if (rest.isBlank()) return ""
    return scheme + rest
}
