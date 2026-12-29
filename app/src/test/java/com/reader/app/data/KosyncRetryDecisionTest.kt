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

    private fun book(id: String = "book-1") = Book(
        id = id, title = "Книга", fileName = "$id.epub", format = BookFormat.EPUB,
    )

    private fun item(updatedAt: Long = 100L, id: String = "book-1") = PendingPush(
        book = book(id),
        position = BookPosition(1, 2, 3),
        percentage = 0.25f,
        updatedAt = updatedAt,
    )

    @Test
    fun transientFailurePausesKeepsPersistedEntryAndResumesOnNewPosition() {
        val state = KosyncPendingState()
        val first = item(updatedAt = 100L)
        state.enqueue(first)
        state.finishFailure("book-1", first, KosyncPushRetryDecision.Pause)
        assertEquals(first, state.current("book-1"))
        assertEquals(false, state.shouldRestart("book-1"))
        assertEquals(1, state.snapshot().size)
        assertEquals(100L, state.snapshot().single().updatedAt)

        // Новая позиция снимает паузу и заменяет сохранённую.
        val newer = item(updatedAt = 200L)
        state.enqueue(newer)
        assertEquals(true, state.shouldRestart("book-1"))
        assertEquals(200L, state.snapshot().single().updatedAt)
    }

    @Test
    fun permanentFailureDropsEntryAndClearsSnapshot() {
        val state = KosyncPendingState()
        val entry = item()
        state.enqueue(entry)
        state.finishFailure("book-1", entry, KosyncPushRetryDecision.Drop)
        assertEquals(null, state.current("book-1"))
        assertEquals(emptyList<KosyncPendingPush>(), state.snapshot())
        assertEquals(false, state.shouldRestart("book-1"))
    }

    @Test
    fun staleFailureDoesNotDropOrPauseNewerPosition() {
        val state = KosyncPendingState()
        val old = item(updatedAt = 100L)
        state.enqueue(old)
        val fresh = item(updatedAt = 200L)
        state.enqueue(fresh)
        state.finishFailure("book-1", old, KosyncPushRetryDecision.Drop)
        assertEquals(fresh, state.current("book-1"))
        assertEquals(true, state.shouldRestart("book-1"))
        assertEquals(1, state.snapshot().size)

        state.markSent("book-1", old)
        assertEquals(fresh, state.current("book-1"))
        state.markSent("book-1", fresh)
        assertEquals(null, state.current("book-1"))
    }

    @Test
    fun skippedBecauseDisabledPausesAndRestorePrefersNewer() {
        val state = KosyncPendingState()
        val entry = item(updatedAt = 100L)
        state.enqueue(entry)
        state.pause("book-1", entry)
        assertEquals(false, state.shouldRestart("book-1"))

        val saved = KosyncPendingPush("book-1", 1, 2, 3, 0.25f, 100L)
        // В памяти уже более свежая позиция — старую из DataStore не восстанавливаем.
        assertEquals(false, state.shouldRestore(saved, state.current("book-1")))
        // После выгрузки очереди сохранённая позиция восстанавливается.
        state.suppress("book-1")
        assertEquals(true, state.shouldRestore(saved, state.current("book-1")))
        assertEquals(false, state.shouldRestore(saved, item(updatedAt = 100L)))
        assertEquals(true, state.shouldRestore(saved.copy(updatedAt = 101L), item(updatedAt = 100L)))
    }
}
