package com.reader.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.reader.app.data.DerivedStats
import com.reader.app.data.Gamification
import com.reader.app.data.ProgressData
import java.time.LocalDate
import java.util.Locale

/** Палитра картинок «Поделиться», собранная из текущей темы приложения. */
data class ProgressSharePalette(
    val background: Int,
    val card: Int,
    val accent: Int,
    val text: Int,
    val muted: Int,
    /** Цвета уровней heatmap 0..4. */
    val levels: IntArray,
)

/**
 * Рисует картинки прогресса для системного меню «Поделиться»: годовой heatmap
 * и карточку достижения с иллюстрацией котика и описанием. На картинках только
 * числа, достижения и их описания — названия книг и личные заметки не попадают.
 */
object ProgressShareRenderer {

    const val HEATMAP_WIDTH = 1080
    const val HEATMAP_HEIGHT = 1350
    const val ACHIEVEMENT_SIZE = 1080

    fun renderHeatmap(
        data: ProgressData,
        derived: DerivedStats,
        unlockedCount: Int,
        totalAchievements: Int,
        palette: ProgressSharePalette,
        today: LocalDate,
        strings: HeatmapShareStrings,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(HEATMAP_WIDTH, HEATMAP_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.background)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.text
            typeface = Typeface.DEFAULT
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            typeface = Typeface.DEFAULT
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.text
            typeface = Typeface.DEFAULT_BOLD
        }

        mutedPaint.textSize = 34f
        canvas.drawText(strings.appName, 72f, 108f, mutedPaint)
        boldPaint.textSize = 68f
        canvas.drawText(strings.heatmapTitle, 72f, 198f, boldPaint)
        mutedPaint.textSize = 30f
        canvas.drawText(strings.periodLabel, 72f, 250f, mutedPaint)

        // Сводка: 4 колонки.
        val stats = listOf(
            strings.streakLabel to strings.streakValue(derived.currentStreak),
            strings.activeDaysLabel to derived.activeDays.toString(),
            strings.totalLabel to formatDuration(derived.totalActiveMinutes, strings),
            strings.achievementsLabel to "$unlockedCount / $totalAchievements",
        )
        val columnWidth = (HEATMAP_WIDTH - 144) / stats.size
        stats.forEachIndexed { index, (label, value) ->
            val x = 72f + index * columnWidth
            mutedPaint.textSize = 26f
            canvas.drawText(label, x, 344f, mutedPaint)
            boldPaint.textSize = 46f
            canvas.drawText(value, x, 402f, boldPaint)
        }

        // Годовая сетка heatmap: календарный год целиком, включая оставшиеся дни.
        val cells = Gamification.yearHeatmapCells(data, today)
        val weekCount = cells.size / 7
        val cellSize = 15f
        val gap = 3.5f
        val step = cellSize + gap
        val gridWidth = weekCount * step - gap
        val startX = (HEATMAP_WIDTH - gridWidth) / 2f
        val monthBaselineY = 478f
        val startY = 498f
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF()

        // Подписи месяцев над колонками, где начинается соответствующий месяц.
        val monthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            textSize = 22f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.LEFT
        }
        var lastMonth = -1
        for (week in 0 until weekCount) {
            val weekCells = cells.subList(week * 7, (week + 1) * 7)
            val marker = weekCells.firstOrNull { it.inYear && it.date.dayOfMonth == 1 }?.date
                ?: if (week == 0) weekCells.firstOrNull { it.inYear }?.date else null
            val month = marker?.monthValue ?: continue
            if (month == lastMonth) continue
            lastMonth = month
            val label = strings.months.getOrElse(month - 1) { "" }
            if (label.isNotEmpty()) {
                canvas.drawText(label, startX + week * step, monthBaselineY, monthPaint)
            }
        }

        for (week in 0 until weekCount) {
            for (dayOfWeek in 0 until 7) {
                val cell = cells.getOrNull(week * 7 + dayOfWeek) ?: continue
                if (!cell.inYear) continue
                val left = startX + week * step
                val top = startY + dayOfWeek * step
                rect.set(left, top, left + cellSize, top + cellSize)
                cellPaint.color = palette.levels[cell.level.coerceIn(0, 4)]
                canvas.drawRoundRect(rect, 3.5f, 3.5f, cellPaint)
            }
        }

        // Легенда.
        val legendY = 700f
        mutedPaint.textSize = 26f
        canvas.drawText(strings.lessLabel, 72f, legendY + 16f, mutedPaint)
        val legendStart = 72f + mutedPaint.measureText(strings.lessLabel) + 18f
        for (level in 0..4) {
            val left = legendStart + level * 26f
            rect.set(left, legendY, left + 18f, legendY + 18f)
            cellPaint.color = palette.levels[level]
            canvas.drawRoundRect(rect, 4f, 4f, cellPaint)
        }
        canvas.drawText(
            strings.moreLabel,
            legendStart + 5 * 26f + 10f,
            legendY + 16f,
            mutedPaint,
        )

        // Итоги чтения и озвучки.
        val detailLeft = 72f
        val detailRight = 580f
        var detailY = 878f
        mutedPaint.textSize = 32f
        boldPaint.textSize = 40f
        canvas.drawText(strings.readLabel, detailLeft, detailY, mutedPaint)
        canvas.drawText(formatDuration(derived.totalReadMinutes, strings), detailLeft, detailY + 48f, boldPaint)
        canvas.drawText(strings.listenLabel, detailRight, detailY, mutedPaint)
        canvas.drawText(formatDuration(derived.totalListenMinutes, strings), detailRight, detailY + 48f, boldPaint)
        detailY += 142f
        canvas.drawText(strings.bestStreakLabel, detailLeft, detailY, mutedPaint)
        canvas.drawText(strings.streakValue(derived.bestStreak), detailLeft, detailY + 48f, boldPaint)
        canvas.drawText(strings.activeDaysLabel, detailRight, detailY, mutedPaint)
        canvas.drawText(derived.activeDays.toString(), detailRight, detailY + 48f, boldPaint)

        mutedPaint.textSize = 26f
        mutedPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(strings.footer, HEATMAP_WIDTH / 2f, HEATMAP_HEIGHT - 62f, mutedPaint)
        mutedPaint.textAlign = Paint.Align.LEFT
        return bitmap
    }

    fun renderAchievement(
        artwork: Bitmap,
        title: String,
        description: String,
        dateLabel: String,
        palette: ProgressSharePalette,
        strings: AchievementShareStrings,
    ): Bitmap {
        val size = ACHIEVEMENT_SIZE
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.background)
        val center = size / 2f

        // Иллюстрация котика в скруглённой рамке.
        val artSize = 640f
        val artLeft = (size - artSize) / 2f
        val artTop = 60f
        val artRect = RectF(artLeft, artTop, artLeft + artSize, artTop + artSize)
        val clipPath = Path().apply {
            addRoundRect(artRect, 44f, 44f, Path.Direction.CW)
        }
        val save = canvas.save()
        canvas.clipPath(clipPath)
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(artwork, null, artRect, artPaint)
        canvas.restoreToCount(save)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.text
            textSize = 56f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(title, center, 782f, titlePaint)

        val descPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            textSize = 34f
            textAlign = Paint.Align.CENTER
        }
        val lines = wrapText(description, descPaint, 860f)
        var y = 842f
        for (line in lines.take(3)) {
            canvas.drawText(line, center, y, descPaint)
            y += 46f
        }

        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accent
            textSize = 30f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(dateLabel, center, 982f, datePaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(strings.footer, center, size - 48f, footerPaint)
        return bitmap
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(' ')
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                current = candidate
            } else {
                lines += current
                current = word
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }

    private fun formatDuration(minutes: Int, strings: HeatmapShareStrings): String {
        val hours = minutes / 60
        val rest = minutes % 60
        return if (hours > 0) {
            if (rest > 0) strings.hoursMinutes.format(Locale("ru"), hours, rest)
            else strings.hoursOnly.format(Locale("ru"), hours)
        } else {
            strings.minutesOnly.format(Locale("ru"), rest)
        }
    }
}

/** Подписи для картинки heatmap. */
data class HeatmapShareStrings(
    val appName: String,
    val heatmapTitle: String,
    val periodLabel: String,
    val streakLabel: String,
    val activeDaysLabel: String,
    val totalLabel: String,
    val achievementsLabel: String,
    val lessLabel: String,
    val moreLabel: String,
    val readLabel: String,
    val listenLabel: String,
    val bestStreakLabel: String,
    val footer: String,
    val hoursMinutes: String,
    val hoursOnly: String,
    val minutesOnly: String,
    val streakDays: String,
    /** Короткие названия месяцев январь..декабрь. */
    val months: List<String>,
) {
    fun streakValue(days: Int): String = streakDays.format(Locale("ru"), days)
}

/** Подписи для карточки достижения. */
data class AchievementShareStrings(
    val footer: String,
)
