package com.reader.app.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ExecutionException

/** Нужно подтверждение доступа к Google Диску (или истёк токен). */
class DriveAuthRequiredException(message: String = "Требуется подключение Google Диска") : IOException(message)

/** Итог запроса токена: либо готовый токен, либо окно согласия, которое надо показать. */
sealed interface DriveAuthOutcome {
    data class Token(val token: String) : DriveAuthOutcome
    data class Resolution(val pendingIntent: PendingIntent) : DriveAuthOutcome
}

/**
 * Авторизация Google Drive через AuthorizationClient (play-services-auth).
 * Токен живёт в памяти процесса; при 401 его сбрасывает [DriveClient], после
 * чего можно повторить authorize() — если согласие уже выдано, токен вернётся
 * без окна, иначе снова понадобится [DriveAuthOutcome.Resolution].
 */
object DriveAuthManager {

    const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"

    @Volatile
    private var cachedToken: String? = null

    fun peekToken(): String? = cachedToken

    fun clearToken() {
        cachedToken = null
    }

    suspend fun authorize(context: Context): DriveAuthOutcome = withContext(Dispatchers.IO) {
        val client = Identity.getAuthorizationClient(context.applicationContext)
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE)))
            .build()
        val result = try {
            Tasks.await(client.authorize(request))
        } catch (e: ExecutionException) {
            val cause = e.cause ?: e
            if (cause is DriveAuthRequiredException) throw cause
            throw IOException(cause.message ?: "Не удалось запросить доступ к Google Диску", cause)
        } catch (e: DriveAuthRequiredException) {
            throw e
        } catch (e: Exception) {
            throw IOException(e.message ?: "Не удалось запросить доступ к Google Диску", e)
        }
        if (result.hasResolution()) {
            val intent = result.pendingIntent
                ?: throw IOException("Google не вернул окно подтверждения доступа")
            DriveAuthOutcome.Resolution(intent)
        } else {
            val token = result.accessToken
                ?: throw DriveAuthRequiredException("Google не выдал токен доступа")
            cachedToken = token
            DriveAuthOutcome.Token(token)
        }
    }

    /** Забирает токен из результата окна согласия Google. */
    fun completeAuthorization(context: Context, data: Intent?): String? {
        if (data == null) return null
        val client = Identity.getAuthorizationClient(context.applicationContext)
        val result = runCatching { client.getAuthorizationResultFromIntent(data) }.getOrNull()
            ?: return null
        val token = result.accessToken ?: return null
        cachedToken = token
        return token
    }
}
