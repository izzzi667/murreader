package com.reader.app.desktop

import com.reader.app.data.ProgressData
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Typeface
import java.time.LocalDate
import java.util.Locale

/** Палитра картинок «Поделиться», собранная из текущей темы приложения. */
data class DesktopSharePalette(
    val background: Int,
    val card: Int,
    val accent: Int,
    val text: Int,
    val muted: Int,
    /** Цвета уровней heatmap 0..4. */
    val levels: IntArray,
)

/**
 * Рисует картинки прогресса на десктопе через Skia: годовой heatmap и карточку
 * достижения. Состав как в Android-версии: только числа, достижения и описания,
 * без названий книг и личных заметок.
 */
object DesktopShareRenderer {
    const val HEATMAP_WIDTH = 1080
    const val HEATMAP_HEIGHT = 1350
    const val ACHIEVEMENT_SIZE = 1080

    private val resourceCache = java.util.concurrent.ConcurrentHashMap<String, Image?>()

    private fun typeface(bold: Boolean): Typeface {
        val style = if (bold) FontStyle.BOLD else FontStyle.NORMAL
        return runCatching { FontMgr.default.matchFamilyStyle("DejaVu Sans", style) }.getOrNull()
            ?: runCatching { FontMgr.default.matchFamilyStyle("sans-serif", style) }.getOrNull()
            ?: FontMgr.default.matchFamilyStyle(null, style)
            ?: error("Не найден системный шрифт")
    }

    private fun Paint.paint(color: Int, antiAlias: Boolean = true): Paint = this.apply {
        this.color = color
        isAntiAlias = antiAlias
    }

    private fun Canvas.text(
        value: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        bold: Boolean = false,
    ) {
        drawString(value, x, y, Font(typeface(bold), size), Paint().paint(color))
    }

    private fun encode(surface: Surface): ByteArray {
        val image = surface.makeImageSnapshot()
        return image.encodeToData(EncodedImageFormat.PNG, 100)?.bytes
            ?: error("Не удалось закодировать PNG")
    }

    fun renderHeatmap(
        data: ProgressData,
        derived: DerivedStats,
        unlockedCount: Int,
        totalAchievements: Int,
        palette: DesktopSharePalette,
        today: LocalDate = LocalDate.now(),
    ): ByteArray {
        val surface = Surface.makeRasterN32Premul(HEATMAP_WIDTH, HEATMAP_HEIGHT)
        try {
            val canvas = surface.canvas
            canvas.clear(palette.background)
            val w = HEATMAP_WIDTH.toFloat()

            canvas.text("Мурридер", 72f, 108f, 34f, palette.muted)
            canvas.text("Активность за ${today.year} год", 72f, 198f, 68f, palette.text, bold = true)
            canvas.text("${today.dayOfMonth} ${monthName(today.monthValue)} ${today.year}", 72f, 250f, 30f, palette.muted)

            // Сводка: 4 карточки в ряд.
            val stats = listOf(
                "Серия" to "${derived.currentStreak}",
                "Активных дней" to "${derived.activeDays}",
                "Всего" to formatMinutes(derived.totalActiveMinutes),
                "Достижения" to "$unlockedCount / $totalAchievements",
            )
            val cardGap = 18f
            val cardWidth = (w - 144f - cardGap * (stats.size - 1)) / stats.size
            stats.forEachIndexed { index, (label, value) ->
                val x = 72f + index * (cardWidth + cardGap)
                val top = 300f
                canvas.drawRRect(
                    org.jetbrains.skia.RRect.makeXYWH(x, top, cardWidth, 150f, 22f),
                    Paint().paint(palette.card),
                )
                canvas.text(label, x + 22f, top + 52f, 24f, palette.muted)
                val valueSize = if (value.length > 7) 32f else 44f
                canvas.text(value, x + 22f, top + 112f, valueSize, palette.text, bold = true)
            }

            // Сетка года: 53 недели × 7 дней.
            val cells = DesktopGamification.yearHeatmapCells(data, today)
            val gridTop = 520f
            val gridLeft = 72f
            val gridWidth = w - 144f
            val gap = 4f
            val cell = ((gridWidth - gap * 52) / 53f).coerceAtLeast(8f)
            cells.forEachIndexed { index, cellInfo ->
                val week = index / 7
                val day = index % 7
                if (!cellInfo.inYear) return@forEachIndexed
                val color = when {
                    cellInfo.future -> palette.levels[0]
                    cellInfo.level <= 0 -> palette.levels[0]
                    else -> palette.levels[cellInfo.level.coerceIn(1, 4)]
                }
                val x = gridLeft + week * (cell + gap)
                val y = gridTop + day * (cell + gap)
                canvas.drawRRect(
                    org.jetbrains.skia.RRect.makeXYWH(x, y, cell, cell, 5f),
                    Paint().paint(color),
                )
            }

            // Легенда.
            val legendY = gridTop + 7 * (cell + gap) + 42f
            canvas.text("Меньше", 72f, legendY + 18f, 24f, palette.muted)
            (0..4).forEach { level ->
                val x = 190f + level * 34f
                canvas.drawRRect(
                    org.jetbrains.skia.RRect.makeXYWH(x, legendY, 24f, 24f, 6f),
                    Paint().paint(palette.levels[level]),
                )
            }
            canvas.text("Больше", 190f + 5 * 34f + 6f, legendY + 18f, 24f, palette.muted)

            canvas.text(
                "Чтение и озвучка на этом устройстве",
                72f,
                HEATMAP_HEIGHT - 72f,
                28f,
                palette.muted,
            )
            return encode(surface)
        } finally {
            surface.close()
        }
    }

    fun renderAchievement(
        state: DesktopAchievementState,
        unlockedCount: Int,
        totalAchievements: Int,
        palette: DesktopSharePalette,
    ): ByteArray {
        val size = ACHIEVEMENT_SIZE
        val surface = Surface.makeRasterN32Premul(size, size)
        try {
            val canvas = surface.canvas
            canvas.clear(palette.background)
            canvas.text("Мурридер", 72f, 108f, 34f, palette.muted)
            canvas.text("Достижение", 72f, 198f, 68f, palette.text, bold = true)

            // Иллюстрация достижения.
            val artSize = 520f
            val artLeft = (size - artSize) / 2f
            val artTop = 280f
            canvas.drawRRect(
                org.jetbrains.skia.RRect.makeXYWH(artLeft, artTop, artSize, artSize, 48f),
                Paint().paint(palette.card),
            )
            val art = resourceImage("ach/${state.def.artName}.webp")
            if (art != null) {
                val pad = 28f
                canvas.drawImageRect(
                    art,
                    Rect.makeWH(art.width.toFloat(), art.height.toFloat()),
                    Rect.makeXYWH(artLeft + pad, artTop + pad, artSize - pad * 2, artSize - pad * 2),
                )
            }

            val title = state.def.title
            val titleSize = fitSize(title, 62f, 40f, 22)
            canvas.text(title, (size - measure(title, titleSize, bold = true)) / 2f, artTop + artSize + 110f, titleSize, palette.text, bold = true)
            val desc = state.def.desc
            canvas.text(desc, (size - measure(desc, 32f)) / 2f, artTop + artSize + 174f, 32f, palette.muted)
            val meta = "${state.def.tier.label} · ${state.def.category.label}"
            canvas.text(meta, (size - measure(meta, 28f)) / 2f, artTop + artSize + 226f, 28f, palette.accent)
            val status = if (state.unlocked) "Получено" else "Прогресс: ${(state.progress * 100).toInt()}%"
            canvas.text(status, (size - measure(status, 30f, bold = true)) / 2f, artTop + artSize + 284f, 30f, palette.accent, bold = true)

            canvas.text(
                "$unlockedCount из $totalAchievements достижений",
                72f,
                size - 72f,
                28f,
                palette.muted,
            )
            return encode(surface)
        } finally {
            surface.close()
        }
    }

    private fun measure(text: String, size: Float, bold: Boolean = false): Float =
        Font(typeface(bold), size).measureTextWidth(text)

    private fun fitSize(text: String, max: Float, min: Float, maxChars: Int): Float {
        if (text.length <= maxChars) return max
        return (max * maxChars / text.length).coerceIn(min, max)
    }

    private fun resourceImage(path: String): Image? = resourceCache.getOrPut(path) {
        val bytes = runCatching {
            DesktopShareRenderer::class.java.classLoader
                ?.getResourceAsStream("com/reader/app/desktop/$path")
                ?.use { it.readBytes() }
        }.getOrNull()
        bytes?.let { runCatching { Image.makeFromEncoded(it) }.getOrNull() }
    }

    private fun monthName(month: Int): String = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    ).getOrElse(month - 1) { month.toString() }

    private fun formatMinutes(minutes: Int): String {
        val hours = minutes / 60
        val rest = minutes % 60
        return if (hours <= 0) "$rest мин" else "$hours ч $rest мин"
    }
}
