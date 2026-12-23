package com.reader.app.desktop

import com.reader.app.data.DayStats
import com.reader.app.data.ProgressData
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DesktopShareRendererTest {

    private val palette = DesktopSharePalette(
        background = 0xFFF8F3EA.toInt(),
        card = 0xFFF0E9DD.toInt(),
        accent = 0xFFB06A3B.toInt(),
        text = 0xFF2B2118.toInt(),
        muted = 0xFF7A6A58.toInt(),
        levels = intArrayOf(0xFFE9E0D3.toInt(), 0xFFE3C6A8.toInt(), 0xFFD8A87E.toInt(), 0xFFC98A55.toInt(), 0xFFB06A3B.toInt()),
    )

    @Test
    fun `renders heatmap and achievement png`() {
        val today = LocalDate.of(2026, 5, 10)
        val data = ProgressData(
            days = mapOf(
                today.toString() to DayStats(readSeconds = 3700, listenSeconds = 600),
                today.minusDays(1).toString() to DayStats(readSeconds = 400),
            ),
        )
        val derived = DesktopGamification.derive(data, today)
        val heatmap = DesktopShareRenderer.renderHeatmap(
            data = data,
            derived = derived,
            unlockedCount = 3,
            totalAchievements = 36,
            palette = palette,
            today = today,
        )
        assertTrue(heatmap.size > 1000)
        assertPng(heatmap)

        val achievement = DesktopGamification.evaluate(data, today)
            .first { it.def.id == "read_first" }
        val png = DesktopShareRenderer.renderAchievement(
            state = achievement,
            unlockedCount = 3,
            totalAchievements = 36,
            palette = palette,
        )
        assertTrue(png.size > 1000)
        assertPng(png)
    }

    private fun assertPng(bytes: ByteArray) {
        val signature = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
        assertTrue("не PNG", bytes.take(8).toByteArray().contentEquals(signature))
    }
}
