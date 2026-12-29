package com.reader.app.data

import java.io.IOException

/** Адрес использует незашифрованный HTTP, а пользователь этого не подтверждал. */
class InsecureHttpException(message: String) : IOException(message)

/**
 * Единая проверка схемы пользовательских сетевых адресов (OPDS, KOSync, Silero,
 * LibreTranslate). По умолчанию разрешён только HTTPS; HTTP допускается лишь после
 * явного подтверждения пользователя, потому что пароли и API-ключи идут открытым текстом.
 */
object NetworkPolicy {

    fun isInsecureHttp(url: String): Boolean =
        url.trim().startsWith("http://", ignoreCase = true)

    /** Требуется ли от пользователя явное подтверждение использования HTTP для URL. */
    fun requiresInsecureConfirmation(url: String): Boolean = isInsecureHttp(url)

    /**
     * Проверяет адрес перед открытием соединения. Бросает [InsecureHttpException]
     * с понятным текстом, если HTTPS не используется, а HTTP не разрешён.
     */
    fun requireAllowed(url: String, allowInsecureHttp: Boolean) {
        if (isInsecureHttp(url) && !allowInsecureHttp) {
            throw InsecureHttpException(
                "Адрес $url использует незашифрованный HTTP: пароли и данные передаются " +
                    "открытым текстом. Включите подтверждение HTTP в настройках или используйте HTTPS.",
            )
        }
    }
}
