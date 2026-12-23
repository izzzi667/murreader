package com.reader.app.data

import java.io.IOException

/** Нужно подтверждение доступа к Google Диску (или истёк токен). */
class DriveAuthRequiredException(message: String = "Требуется подключение Google Диска") : IOException(message)

/**
 * Мостик между общим [DriveClient] и десктопной OAuth-авторизацией.
 * В Android-модуле этот объект реализован через play-services-auth, здесь —
 * через [com.reader.app.desktop.DriveAuth].
 */
object DriveAuthManager {
    @Volatile
    var tokenProvider: () -> String? = { null }

    @Volatile
    var tokenClearer: () -> Unit = {}

    fun peekToken(): String? = tokenProvider()

    fun clearToken() {
        tokenClearer()
    }
}
