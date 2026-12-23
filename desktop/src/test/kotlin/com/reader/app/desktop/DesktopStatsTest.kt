package com.reader.app.desktop

import com.reader.app.data.DayStats
import com.reader.app.data.ProgressData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

class DesktopStatsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `derive counts streak and totals`() {
        val today = LocalDate.of(2026, 5, 10)
        val yesterday = today.minusDays(1)
        val data = ProgressData(
            days = mapOf(
                today.toString() to DayStats(readSeconds = 600, listenSeconds = 120),
                yesterday.toString() to DayStats(readSeconds = 300),
            ),
            unlocked = mapOf("streak_3" to 100L),
        )
        val derived = DesktopGamification.derive(data, today)
        assertEquals(2, derived.currentStreak)
        assertEquals(2, derived.bestStreak)
        assertEquals(900L, derived.totalReadSeconds)
        assertEquals(120L, derived.totalListenSeconds)
        assertEquals(120L, derived.todayListenSeconds)
        assertEquals(2, derived.activeDays)
    }

    @Test
    fun `achievements evaluate and newly unlock once`() {
        val today = LocalDate.of(2026, 5, 10)
        val data = ProgressData(
            days = mapOf(today.toString() to DayStats(readSeconds = 3700)),
            counters = com.reader.app.data.ProgressCounters(features = setOf("bookmark")),
            unlocked = mapOf("read_1h" to 1L),
        )
        val evaluated = DesktopGamification.evaluate(data, today).associateBy { it.def.id }
        assertTrue(evaluated.getValue("read_1h").unlocked)
        assertTrue(evaluated.getValue("bookmark_1").unlocked)
        assertFalse(evaluated.getValue("quote_1").unlocked)
        assertTrue(evaluated.getValue("streak_3").progress in 0f..1f)
        val due = DesktopGamification.newlyUnlocked(data, today)
        assertTrue(due.contains("read_first"))
        assertTrue(due.contains("bookmark_1"))
        assertFalse(due.contains("read_1h"))
    }

    @Test
    fun `display order puts unlocked first and then started locked`() {
        val today = LocalDate.of(2026, 5, 10)
        val data = ProgressData(
            days = mapOf(today.toString() to DayStats(readSeconds = 3700)),
            unlocked = mapOf("read_first" to 200L, "streak_3" to 100L),
        )
        val ordered = DesktopGamification.sortForDisplay(DesktopGamification.evaluate(data, today))
        val firstLocked = ordered.indexOfFirst { !it.unlocked }
        assertTrue(firstLocked > 0)
        assertTrue(ordered.take(firstLocked).all { it.unlocked })
        assertTrue(ordered.drop(firstLocked).none { it.unlocked })
        assertEquals(listOf("read_first", "streak_3"), ordered.take(2).map { it.def.id })
        val locked = ordered.drop(firstLocked)
        val expectedLocked = locked.sortedWith(
            compareByDescending<DesktopAchievementState> { it.progress > 0f }
                .thenByDescending { it.progress },
        )
        assertEquals(expectedLocked.map { it.def.id }, locked.map { it.def.id })
    }

    @Test
    fun `year heatmap covers count of days`() {
        val today = LocalDate.of(2026, 5, 10)
        val cells = DesktopGamification.yearHeatmapCells(ProgressData(), today)
        assertEquals(0, cells.size % 7)
        assertTrue(cells.any { it.date == today })
        assertTrue(cells.filter { it.future }.all { !it.inYear || it.level == 0 })
    }

    @Test
    fun `store persists feature and restores backup`() {
        val file = tmp.newFile("stats.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = DesktopStatsStore(scope, file)
            store.onAppForeground()
            store.recordFeature("quote")
            store.recordFeature("quote")
            assertTrue("quote" in store.snapshot().counters.features)
            assertTrue(store.snapshot().unlocked.containsKey("quote_1"))
            val reloaded = DesktopStatsStore(scope, file)
            assertTrue("quote" in reloaded.snapshot().counters.features)
            reloaded.replaceData(ProgressData())
            assertTrue(reloaded.snapshot().days.isEmpty())
            reloaded.close()
        } finally {
            scope.cancel()
        }
    }
}
