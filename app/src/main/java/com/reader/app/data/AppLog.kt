package com.reader.app.data

import java.util.logging.Level
import java.util.logging.Logger

/** Общий логгер приложения (работает и на Android, и на десктопе через java.util.logging). */
object AppLog {
    fun warn(tag: String, message: String, error: Throwable? = null) {
        val logger = Logger.getLogger("MurReader.$tag")
        if (error != null) logger.log(Level.WARNING, message, error) else logger.warning(message)
    }
}

/** Как [runCatching], но сбои не теряются: пишутся в лог с понятным контекстом. */
inline fun <T> runCatchingLogged(
    tag: String,
    message: String,
    block: () -> T,
): Result<T> = runCatching(block).onFailure { AppLog.warn(tag, message, it) }
