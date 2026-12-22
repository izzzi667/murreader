package com.reader.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Статистика и достижения входят в JSON-копию; старые копии без них читаются. */
class BackupProgressTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `статистика переживает экспорт и импорт копии`() {
        val progress = ProgressData(
            version = 1,
            days = mapOf(
                "2026-12-21" to DayStats(
                    readSeconds = 1800,
                    listenSeconds = 600,
                    appSeconds = 3600,
                    books = setOf("book-1"),
                    night = true,
                    morning = false,
                ),
            ),
            unlocked = mapOf("read_first" to 1700000000000L, "streak_3" to 1700000001000L),
            counters = ProgressCounters(
                features = setOf("bookmark", "translation"),
                finishedBooks = setOf("book-1"),
                readBooks = setOf("book-1", "book-2"),
                authors = setOf("пушкин"),
                formats = setOf("EPUB", "FB2"),
            ),
            resetAt = 1700000001500L,
        )
        val backup = ReaderBackup(
            createdAt = 1700000002000L,
            preferences = mapOf("theme" to "s:Sepia"),
            progress = progress,
        )
        val text = json.encodeToString(backup)
        val restored = json.decodeFromString<ReaderBackup>(text)
        assertEquals(2, restored.version)
        assertEquals(backup.preferences, restored.preferences)
        assertEquals(progress, restored.progress)
    }

    @Test
    fun `старая копия без статистики читается с пустым прогрессом`() {
        val legacy = """
            {
              "version": 1,
              "createdAt": 123456,
              "preferences": {
                "theme": "s:Sepia",
                "font_size": "i:20"
              }
            }
        """.trimIndent()
        val restored = json.decodeFromString<ReaderBackup>(legacy)
        assertEquals(1, restored.version)
        assertEquals(mapOf("theme" to "s:Sepia", "font_size" to "i:20"), restored.preferences)
        assertNull(restored.progress)
    }
}
