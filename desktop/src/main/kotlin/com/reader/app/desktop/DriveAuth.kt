package com.reader.app.desktop

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.Desktop
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Нужно подтверждение доступа к Google Диску (или истёк токен). */
class DriveAuthRequiredException(message: String = "Требуется подключение Google Диска") : IOException(message)

/**
 * OAuth 2.0 для десктопа: локальный HTTP-сервер на 127.0.0.1 принимает код
 * подтверждения из браузера, затем код меняется на токены Google.
 *
 * По умолчанию используется встроенный OAuth-клиент типа «Desktop app»
 * ([EmbeddedOAuth]); поля в настройках нужны только как переопределение.
 * Refresh-токен позволяет обновлять access-токен без повторного входа в браузере.
 */
class DriveAuth(
    private val settingsStore: DesktopSettingsStore,
    /** Отзыв токена у Google; вынесен параметром, чтобы отключение не зависело от сети. */
    private val tokenRevoker: (String) -> Unit = ::revokeGoogleToken,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Фактический Client ID: из настроек, иначе встроенный. */
    fun effectiveClientId(drive: DriveSettings = settingsStore.current.drive): String =
        drive.clientId.trim().ifBlank { EmbeddedOAuth.CLIENT_ID }

    /** Фактический Client secret: из настроек, иначе встроенный. */
    fun effectiveClientSecret(drive: DriveSettings = settingsStore.current.drive): String =
        drive.clientSecret.trim().ifBlank { EmbeddedOAuth.CLIENT_SECRET }

    /** Можно ли войти одной кнопкой без ручного ввода ключей клиента. */
    fun hasClient(drive: DriveSettings = settingsStore.current.drive): Boolean =
        effectiveClientId(drive).isNotBlank()

    /** Токен из памяти/настроек, если он ещё не истёк. */
    fun peekToken(): String? {
        val drive = settingsStore.current.drive
        return drive.accessToken.takeIf {
            it.isNotBlank() && drive.accessTokenExpiresAt > System.currentTimeMillis() + 30_000
        }
    }

    /** Действующий access-токен: при необходимости обновляется по refresh-токену. */
    suspend fun accessToken(): String = withContext(Dispatchers.IO) {
        peekToken()?.let { return@withContext it }
        val drive = settingsStore.current.drive
        if (drive.refreshToken.isBlank()) throw DriveAuthRequiredException()
        val response = postForm(
            TOKEN_URL,
            mapOf(
                "client_id" to effectiveClientId(drive),
                "client_secret" to effectiveClientSecret(drive),
                "refresh_token" to drive.refreshToken,
                "grant_type" to "refresh_token",
            ),
        )
        val token = response.text("access_token")
            ?: throw IOException(response.text("error_description") ?: "Google не выдал токен")
        val expiresAt = System.currentTimeMillis() +
            (response.text("expires_in")?.toLongOrNull() ?: 3600L) * 1000L - 60_000L
        settingsStore.update {
            it.copy(drive = it.drive.copy(accessToken = token, accessTokenExpiresAt = expiresAt))
        }
        token
    }

    /**
     * Запускает вход через браузер. [onUrl] получает адрес согласия только если
     * автоматически открыть браузер не удалось — тогда его можно скопировать.
     */
    /**
     * Вход одной кнопкой: использует встроенный или заданный в настройках OAuth-клиент.
     */
    suspend fun connect(onUrl: (String) -> Unit): Result<String> {
        val drive = settingsStore.current.drive
        return connect(effectiveClientId(drive), effectiveClientSecret(drive), onUrl)
    }

    suspend fun connect(
        clientId: String,
        clientSecret: String,
        onUrl: (String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (clientId.isBlank()) return@withContext Result.failure(IOException("Не заполнен Client ID"))
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val code = CompletableDeferred<String>()
        val state = randomToken()
        server.createContext("/") { exchange ->
            val params = (exchange.requestURI.rawQuery ?: "")
                .split('&')
                .filter { it.isNotBlank() }
                .associate {
                    val key = it.substringBefore('=')
                    key to URLDecoder.decode(it.substringAfter('=', ""), Charsets.UTF_8)
                }
            val html = when {
                !MessageDigest.isEqual(
                    params["state"].orEmpty().toByteArray(Charsets.UTF_8),
                    state.toByteArray(Charsets.UTF_8),
                ) -> {
                    exchange.sendResponseHeaders(400, -1)
                    return@createContext
                }
                params["code"] != null -> {
                    code.complete(params.getValue("code"))
                    "<h2>Мурридер подключён к Google Drive</h2><p>Можно закрыть это окно и вернуться в приложение.</p>"
                }
                params["error"] != null -> {
                    code.completeExceptionally(IOException("Google не выдал доступ"))
                    "<h2>Доступ не выдан</h2>"
                }
                else -> {
                    exchange.sendResponseHeaders(400, -1)
                    return@createContext
                }
            }
            val bytes = html.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.responseHeaders.add("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'")
            exchange.responseHeaders.add("X-Content-Type-Options", "nosniff")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val port = server.address.port
            val redirect = "http://127.0.0.1:$port"
            val verifier = randomToken()
            val challenge = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
            val url = AUTH_URL +
                "?client_id=" + enc(clientId) +
                "&redirect_uri=" + enc(redirect) +
                "&response_type=code" +
                "&scope=" + enc(SCOPE) +
                "&access_type=offline" +
                "&prompt=consent" +
                "&code_challenge=" + enc(challenge) +
                "&code_challenge_method=S256" +
                "&state=" + enc(state)
            val opened = runCatching {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(URI(url))
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
            // Ссылку показываем только как запасной вариант, если браузер не открылся.
            if (!opened) onUrl(url)
            val authCode = withTimeout(5 * 60_000L) { code.await() }
            val response = postForm(
                TOKEN_URL,
                mapOf(
                    "client_id" to clientId,
                    "client_secret" to clientSecret,
                    "code" to authCode,
                    "code_verifier" to verifier,
                    "grant_type" to "authorization_code",
                    "redirect_uri" to redirect,
                ),
            )
            val access = response.text("access_token")
                ?: return@withContext Result.failure(IOException(response.text("error_description") ?: "Google не выдал токен"))
            val refresh = response.text("refresh_token").orEmpty()
            val expiresAt = System.currentTimeMillis() +
                (response.text("expires_in")?.toLongOrNull() ?: 3600L) * 1000L - 60_000L
            settingsStore.update {
                it.copy(
                    drive = it.drive.copy(
                        clientId = clientId,
                        clientSecret = clientSecret,
                        refreshToken = refresh.ifBlank { it.drive.refreshToken },
                        accessToken = access,
                        accessTokenExpiresAt = expiresAt,
                    ),
                )
            }
            Result.success(access)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            server.stop(0)
        }
    }

    fun disconnect() {
        val drive = settingsStore.current.drive
        val token = drive.refreshToken.ifBlank { drive.accessToken }
        // Локально отключаем Drive сразу: недоступная сеть не должна мешать
        // пользователю выйти из аккаунта. Отзыв — best effort, а его ошибку
        // показываем после очистки, чтобы предупредить о действующем доступе.
        settingsStore.update {
            it.copy(drive = it.drive.copy(refreshToken = "", accessToken = "", accessTokenExpiresAt = 0L))
        }
        if (token.isBlank()) return
        val error = runCatching { tokenRevoker(token) }.exceptionOrNull() ?: return
        throw IOException(
            "Google Drive отключён локально, но доступ не отозван: ${error.message ?: "сетевая ошибка"}. " +
                "Отзовите его в настройках аккаунта Google.",
            error,
        )
    }

    private fun postForm(url: String, fields: Map<String, String>): JsonObject {
        val body = fields.entries.joinToString("&") { (key, value) ->
            "${enc(key)}=${enc(value)}"
        }.toByteArray(Charsets.UTF_8)
        val connection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json")
            setFixedLengthStreamingMode(body.size)
        }
        return try {
            connection.outputStream.use { it.write(body) }
            val text = if (connection.responseCode in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }
            runCatching { json.parseToJsonElement(text) as JsonObject }.getOrElse {
                throw IOException("Google вернул непонятный ответ (HTTP ${connection.responseCode})")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun JsonObject.text(name: String): String? =
        (this[name] as? kotlinx.serialization.json.JsonPrimitive)?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun randomToken(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    }
}

private const val REVOKE_URL = "https://oauth2.googleapis.com/revoke"

/** Отзывает refresh-токен (или access-токен, если refresh отсутствует) у Google. */
private fun revokeGoogleToken(token: String) {
    val connection = (URI(REVOKE_URL).toURL().openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 20_000
        readTimeout = 30_000
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
    }
    try {
        val body = "token=${URLEncoder.encode(token, Charsets.UTF_8.name())}".toByteArray(Charsets.UTF_8)
        connection.setFixedLengthStreamingMode(body.size)
        connection.outputStream.use { it.write(body) }
        val code = connection.responseCode
        if (code !in 200..299 && code != 400) {
            throw IOException("Google не отозвал доступ (HTTP $code). Отзовите его в настройках аккаунта.")
        }
    } finally {
        connection.disconnect()
    }
}
