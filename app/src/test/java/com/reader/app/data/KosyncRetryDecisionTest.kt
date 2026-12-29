package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class KosyncRetryDecisionTest {

    @Test
    fun retriesBeforeMaxAttemptsRegardlessOfError() {
        val errors = listOf<Throwable?>(
            null,
            IOException("сеть"),
            KosyncHttpException(401),
            KosyncHttpException(404),
            KosyncNoDocumentException(),
        )
        errors.forEach { error ->
            assertEquals(KosyncPushRetryDecision.Retry, kosyncPushRetryDecision(error, 1, 3))
            assertEquals(KosyncPushRetryDecision.Retry, kosyncPushRetryDecision(error, 2, 3))
        }
    }

    @Test
    fun permanentErrorsAreDroppedAfterMaxAttempts() {
        assertEquals(
            KosyncPushRetryDecision.Drop,
            kosyncPushRetryDecision(KosyncHttpException(401), 3, 3),
        )
        assertEquals(
            KosyncPushRetryDecision.Drop,
            kosyncPushRetryDecision(KosyncHttpException(403), 3, 3),
        )
        assertEquals(
            KosyncPushRetryDecision.Drop,
            kosyncPushRetryDecision(KosyncHttpException(404), 3, 3),
        )
        assertEquals(
            KosyncPushRetryDecision.Drop,
            kosyncPushRetryDecision(KosyncNoDocumentException(), 3, 3),
        )
    }

    @Test
    fun transientErrorsPauseAfterMaxAttempts() {
        assertEquals(
            KosyncPushRetryDecision.Pause,
            kosyncPushRetryDecision(IOException("сеть"), 3, 3),
        )
        assertEquals(
            KosyncPushRetryDecision.Pause,
            kosyncPushRetryDecision(KosyncHttpException(500), 3, 3),
        )
        assertEquals(
            KosyncPushRetryDecision.Pause,
            kosyncPushRetryDecision(KosyncHttpException(429), 3, 3),
        )
        // Непредвиденное исключение не должно приводить к тихой потере позиции.
        assertEquals(
            KosyncPushRetryDecision.Pause,
            kosyncPushRetryDecision(IllegalStateException("временный сбой"), 3, 3),
        )
        assertEquals(
            KosyncPushRetryDecision.Pause,
            kosyncPushRetryDecision(null, 3, 3),
        )
    }
}
