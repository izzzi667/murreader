package com.reader.app.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

/** Локальное хранилище статистики: атомарная запись, `.bak` и устойчивость к повреждениям. */
class ProgressStoreTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = File(
            System.getProperty("java.io.tmpdir") ?: "/tmp",
            "murreader-progress-test-${UUID.randomUUID()}",
        ).apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private val sample = ProgressData(
        version = 1,
        days = mapOf(
            "2026-12-21" to DayStats(
                readSeconds = 120,
                listenSeconds = 60,
                appSeconds = 300,
                books = setOf("b1"),
                night = true,
            ),
        ),
        unlocked = mapOf("streak_3" to 123456789L),
        counters = ProgressCounters(
            features = setOf("bookmark", "opds"),
            finishedBooks = setOf("b1"),
            readBooks = setOf("b1", "b2"),
            authors = setOf("пушкин"),
            formats = setOf("EPUB"),
        ),
        resetAt = 42L,
    )

    @Test
    fun `сохранение и загрузка возвращают те же данные`() = runBlocking {
        val store = LocalProgressStore(dir)
        assertEquals(ProgressData(), store.load())
        store.save(sample)
        assertTrue(File(dir, LocalProgressStore.FILE_NAME).isFile)
        assertEquals(sample, store.load())
    }

    @Test
    fun `повреждённый основной файл читается из bak`() = runBlocking {
        val store = LocalProgressStore(dir)
        store.save(sample)
        val updated = sample.copy(
            days = sample.days + ("2026-12-22" to DayStats(readSeconds = 900)),
        )
        store.save(updated)
        assertEquals(updated, store.load())

        // В .bak осталась предыдущая версия, основной файл испорчен.
        File(dir, LocalProgressStore.FILE_NAME).writeText("{это не json")
        assertEquals(sample, store.load())
    }

    @Test
    fun `если испорчены оба файла возвращается пустая статистика`() = runBlocking {
        File(dir, LocalProgressStore.FILE_NAME).writeText("не json")
        File(dir, LocalProgressStore.BACKUP_NAME).writeText("тоже не json")
        val store = LocalProgressStore(dir)
        assertEquals(ProgressData(), store.load())
    }

    @Test
    fun `повреждённый основной файл не затирает читаемый bak при сохранении`() = runBlocking {
        val store = LocalProgressStore(dir)
        store.save(sample)
        val updated = sample.copy(
            days = sample.days + ("2026-12-22" to DayStats(readSeconds = 900)),
        )
        // .bak теперь содержит sample, а основной файл повреждён.
        store.save(updated)
        File(dir, LocalProgressStore.FILE_NAME).writeText("{битый json")

        val newer = updated.copy(resetAt = 99L)
        store.save(newer)
        assertEquals(newer, store.load())

        // В .bak осталась последняя читаемая версия до повреждения (sample),
        // а не повреждённый основной файл.
        val backupBytes = File(dir, LocalProgressStore.BACKUP_NAME).readBytes()
        File(dir, LocalProgressStore.FILE_NAME).writeText("{битый json")
        assertEquals(sample, LocalProgressStore(dir).load())
        assertEquals(sample, kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
            .decodeFromString<ProgressData>(backupBytes.decodeToString()))
    }

    @Test
    fun `неизвестные поля в файле игнорируются`() = runBlocking {
        File(dir, LocalProgressStore.FILE_NAME).writeText(
            """{"version":1,"days":{},"unlocked":{},"counters":{},"futureField":"x"}""",
        )
        val store = LocalProgressStore(dir)
        assertEquals(ProgressData(), store.load())
    }
}
