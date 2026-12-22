package com.reader.app.data

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.reader.app.R
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Дневная статистика активности: хранится по дате в формате ISO (`2026-12-21`). */
@Serializable
data class DayStats(
    /** Секунды с открытой читалкой (без озвучки). */
    val readSeconds: Long = 0,
    /** Секунды прослушивания озвучки. */
    val listenSeconds: Long = 0,
    /** Секунды, проведённые в приложении на переднем плане. */
    val appSeconds: Long = 0,
    /** Книги, открытые в этот день (для чтения или прослушивания). */
    val books: Set<String> = emptySet(),
    /** Было чтение или прослушивание ночью (23:00–04:00). */
    val night: Boolean = false,
    /** Было чтение или прослушивание утром (04:00–07:00). */
    val morning: Boolean = false,
) {
    val activeSeconds: Long get() = readSeconds + listenSeconds
    val activeMinutes: Int get() = (activeSeconds / 60L).toInt()
    val readMinutes: Int get() = (readSeconds / 60L).toInt()
    val listenMinutes: Int get() = (listenSeconds / 60L).toInt()
    val appMinutes: Int get() = (appSeconds / 60L).toInt()
}

/** Счётчики для «знакомящих» достижений и разнообразия библиотеки. */
@Serializable
data class ProgressCounters(
    val features: Set<String> = emptySet(),
    val finishedBooks: Set<String> = emptySet(),
    val readBooks: Set<String> = emptySet(),
    val authors: Set<String> = emptySet(),
    val formats: Set<String> = emptySet(),
)

/** Вся локальная история прогресса. Формат версионируется для будущей синхронизации. */
@Serializable
data class ProgressData(
    val version: Int = 1,
    /** Дата ISO → статистика дня. */
    val days: Map<String, DayStats> = emptyMap(),
    /** id достижения → время открытия (epoch millis). */
    val unlocked: Map<String, Long> = emptyMap(),
    val counters: ProgressCounters = ProgressCounters(),
    /**
     * Когда статистику последний раз сбросили. При синхронизации данные снапшотов
     * с более старым сбросом отбрасываются, чтобы сброс не отменялся чужой копией.
     */
    val resetAt: Long = 0L,
)

/** Разовые события-знакомства с функциями приложения. */
enum class ProgressFeature(val key: String) {
    Bookmark("bookmark"),
    Quote("quote"),
    PhotoQuote("photo_quote"),
    Translation("translation"),
    Footnote("footnote"),
    Opds("opds"),
    Shelf("shelf"),
    Like("like"),
}

enum class AchievementTier { Bronze, Silver, Gold }

enum class AchievementCategory { Streak, Reading, Listening, Books, Exploration }

/**
 * Описание достижения: условие задаётся числовой мерой и целью.
 * Мера считается по чистым данным, поэтому открытия можно пересчитывать и «догонять».
 */
data class AchievementDef(
    val id: String,
    val icon: String,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
    val tier: AchievementTier,
    val category: AchievementCategory,
    val goal: Float,
    /** Мультяшная картинка с котиком по теме; показывается только у открытого достижения. */
    @DrawableRes val artRes: Int,
    val measure: (ProgressData, DerivedStats) -> Float,
)

/** Готовая к показу оценка достижения. */
data class AchievementState(
    val def: AchievementDef,
    val unlocked: Boolean,
    val unlockedAt: Long,
    /** Прогресс 0..1 (у открытых всегда 1). */
    val progress: Float,
    /** Текущее значение меры (минуты, дни, книги и т. п.). */
    val value: Float,
) {
    /** Картинка доступна только после разблокировки; у закрытого достижения остаётся иконка. */
    @get:DrawableRes
    val visibleArtRes: Int? get() = if (unlocked) def.artRes else null
}

/** Производные показатели, посчитанные один раз для набора достижений и UI. */
data class DerivedStats(
    val today: LocalDate,
    val totalReadSeconds: Long,
    val totalListenSeconds: Long,
    val totalAppSeconds: Long,
    val todayActiveSeconds: Long,
    val todayReadSeconds: Long,
    val todayListenSeconds: Long,
    val weekActiveSeconds: Long,
    val activeDays: Int,
    val currentStreak: Int,
    val bestStreak: Int,
    val maxWeekActiveDays: Int,
    val hasFullWeek: Boolean,
    val hasWeekendPair: Boolean,
    val hasReturnAfterBreak: Boolean,
    val hasNight: Boolean,
    val hasMorning: Boolean,
    val readBooks: Int,
    val finishedBooks: Int,
    val authors: Int,
    val formats: Int,
) {
    val totalActiveSeconds: Long get() = totalReadSeconds + totalListenSeconds
    val totalReadMinutes: Int get() = (totalReadSeconds / 60L).toInt()
    val totalListenMinutes: Int get() = (totalListenSeconds / 60L).toInt()
    val totalActiveMinutes: Int get() = (totalActiveSeconds / 60L).toInt()
    val todayReadMinutes: Int get() = (todayReadSeconds / 60L).toInt()
    val todayListenMinutes: Int get() = (todayListenSeconds / 60L).toInt()
    val todayActiveMinutes: Int get() = (todayActiveSeconds / 60L).toInt()
    val weekActiveMinutes: Int get() = (weekActiveSeconds / 60L).toInt()
}

/** Клетка годового heatmap: дата, статистика дня и уровень интенсивности 0..4. */
data class HeatmapCell(
    val date: LocalDate,
    val day: DayStats?,
    val level: Int,
    val future: Boolean,
    /** День входит в отображаемый календарный год (края недель могут выходить за его пределы). */
    val inYear: Boolean = true,
)

object Gamification {

    const val HEATMAP_WEEKS = 53
    const val ACTIVE_DAY_SECONDS = 60L

    // ---------- Производные показатели ----------

    fun derive(data: ProgressData, today: LocalDate = LocalDate.now()): DerivedStats {
        val parsed = data.days.mapNotNull { (key, day) ->
            runCatching { LocalDate.parse(key) to day }.getOrNull()
        }.toMap()

        val activeDates = parsed.filter { it.value.activeSeconds >= ACTIVE_DAY_SECONDS }.keys
        val activeSorted = activeDates.sorted()

        var bestStreak = 0
        var run = 0
        var previous: LocalDate? = null
        for (date in activeSorted) {
            if (previous != null && ChronoUnit.DAYS.between(previous, date) == 1L) {
                run++
            } else {
                run = 1
            }
            if (run > bestStreak) bestStreak = run
            previous = date
        }

        var currentStreak = 0
        var cursor = if (today in activeDates) today else today.minusDays(1)
        while (cursor in activeDates) {
            currentStreak++
            cursor = cursor.minusDays(1)
        }

        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekActiveSeconds = parsed
            .filterKeys { !it.isBefore(weekStart) && !it.isAfter(today) }
            .values.sumOf { it.activeSeconds }

        val weekCounts = activeDates.groupingBy {
            it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        }.eachCount()
        val maxWeekActiveDays = weekCounts.values.maxOrNull() ?: 0

        val hasWeekendPair = activeDates.any { date ->
            date.dayOfWeek == DayOfWeek.SATURDAY && date.plusDays(1) in activeDates
        }
        val hasReturnAfterBreak = activeSorted.zipWithNext().any { (previousDate, nextDate) ->
            ChronoUnit.DAYS.between(previousDate, nextDate) >= 8L
        }

        val todayStats = parsed[today]
        return DerivedStats(
            today = today,
            totalReadSeconds = data.days.values.sumOf { it.readSeconds },
            totalListenSeconds = data.days.values.sumOf { it.listenSeconds },
            totalAppSeconds = data.days.values.sumOf { it.appSeconds },
            todayActiveSeconds = todayStats?.activeSeconds ?: 0L,
            todayReadSeconds = todayStats?.readSeconds ?: 0L,
            todayListenSeconds = todayStats?.listenSeconds ?: 0L,
            weekActiveSeconds = weekActiveSeconds,
            activeDays = activeDates.size,
            currentStreak = currentStreak,
            bestStreak = bestStreak,
            maxWeekActiveDays = maxWeekActiveDays,
            hasFullWeek = weekCounts.values.any { it >= 7 },
            hasWeekendPair = hasWeekendPair,
            hasReturnAfterBreak = hasReturnAfterBreak,
            hasNight = data.days.values.any { it.night },
            hasMorning = data.days.values.any { it.morning },
            readBooks = maxOf(data.counters.readBooks.size, data.counters.finishedBooks.size),
            finishedBooks = data.counters.finishedBooks.size,
            authors = data.counters.authors.size,
            formats = data.counters.formats.size,
        )
    }

    // ---------- Достижения ----------

    private fun bool(value: Boolean): Float = if (value) 1f else 0f

    val achievements: List<AchievementDef> = listOf(
        // Серии дней
        def("streak_3", "🔥", R.string.ach_streak_3_title, R.string.ach_streak_3_desc, AchievementTier.Bronze, AchievementCategory.Streak, 3f) { _, d -> d.bestStreak.toFloat() },
        def("streak_7", "🔥", R.string.ach_streak_7_title, R.string.ach_streak_7_desc, AchievementTier.Silver, AchievementCategory.Streak, 7f) { _, d -> d.bestStreak.toFloat() },
        def("streak_14", "🔥", R.string.ach_streak_14_title, R.string.ach_streak_14_desc, AchievementTier.Silver, AchievementCategory.Streak, 14f) { _, d -> d.bestStreak.toFloat() },
        def("streak_30", "🔥", R.string.ach_streak_30_title, R.string.ach_streak_30_desc, AchievementTier.Gold, AchievementCategory.Streak, 30f) { _, d -> d.bestStreak.toFloat() },
        def("streak_100", "🔥", R.string.ach_streak_100_title, R.string.ach_streak_100_desc, AchievementTier.Gold, AchievementCategory.Streak, 100f) { _, d -> d.bestStreak.toFloat() },

        // Чтение
        def("read_first", "📖", R.string.ach_read_first_title, R.string.ach_read_first_desc, AchievementTier.Bronze, AchievementCategory.Reading, 1f) { data, _ -> bool(data.days.values.any { it.readSeconds >= ACTIVE_DAY_SECONDS }) },
        def("read_1h", "⏳", R.string.ach_read_1h_title, R.string.ach_read_1h_desc, AchievementTier.Bronze, AchievementCategory.Reading, 60f) { _, d -> d.totalReadMinutes.toFloat() },
        def("read_10h", "📚", R.string.ach_read_10h_title, R.string.ach_read_10h_desc, AchievementTier.Silver, AchievementCategory.Reading, 600f) { _, d -> d.totalReadMinutes.toFloat() },
        def("read_100h", "🏆", R.string.ach_read_100h_title, R.string.ach_read_100h_desc, AchievementTier.Gold, AchievementCategory.Reading, 6000f) { _, d -> d.totalReadMinutes.toFloat() },
        def("read_night", "🦉", R.string.ach_read_night_title, R.string.ach_read_night_desc, AchievementTier.Bronze, AchievementCategory.Reading, 1f) { _, d -> bool(d.hasNight) },
        def("read_morning", "🌅", R.string.ach_read_morning_title, R.string.ach_read_morning_desc, AchievementTier.Bronze, AchievementCategory.Reading, 1f) { _, d -> bool(d.hasMorning) },

        // Недели и возвращение
        def("weekend_pair", "🛋️", R.string.ach_weekend_title, R.string.ach_weekend_desc, AchievementTier.Bronze, AchievementCategory.Streak, 1f) { _, d -> bool(d.hasWeekendPair) },
        def("week_5", "📅", R.string.ach_week5_title, R.string.ach_week5_desc, AchievementTier.Silver, AchievementCategory.Streak, 5f) { _, d -> d.maxWeekActiveDays.toFloat() },
        def("week_7", "🗓️", R.string.ach_week7_title, R.string.ach_week7_desc, AchievementTier.Gold, AchievementCategory.Streak, 1f) { _, d -> bool(d.hasFullWeek) },
        def("returning", "🐾", R.string.ach_returning_title, R.string.ach_returning_desc, AchievementTier.Bronze, AchievementCategory.Streak, 1f) { _, d -> bool(d.hasReturnAfterBreak) },

        // Книги и разнообразие
        def("books_finished_1", "✅", R.string.ach_books1_title, R.string.ach_books1_desc, AchievementTier.Bronze, AchievementCategory.Books, 1f) { _, d -> d.finishedBooks.toFloat() },
        def("books_finished_5", "📕", R.string.ach_books5_title, R.string.ach_books5_desc, AchievementTier.Silver, AchievementCategory.Books, 5f) { _, d -> d.finishedBooks.toFloat() },
        def("books_finished_20", "🏅", R.string.ach_books20_title, R.string.ach_books20_desc, AchievementTier.Gold, AchievementCategory.Books, 20f) { _, d -> d.finishedBooks.toFloat() },
        def("books_finished_50", "👑", R.string.ach_books50_title, R.string.ach_books50_desc, AchievementTier.Gold, AchievementCategory.Books, 50f) { _, d -> d.finishedBooks.toFloat() },
        def("books_opened_10", "📚", R.string.ach_opened10_title, R.string.ach_opened10_desc, AchievementTier.Silver, AchievementCategory.Books, 10f) { _, d -> d.readBooks.toFloat() },
        def("authors_3", "✍️", R.string.ach_authors3_title, R.string.ach_authors3_desc, AchievementTier.Bronze, AchievementCategory.Books, 3f) { _, d -> d.authors.toFloat() },
        def("authors_10", "🗂️", R.string.ach_authors10_title, R.string.ach_authors10_desc, AchievementTier.Gold, AchievementCategory.Books, 10f) { _, d -> d.authors.toFloat() },
        def("formats_3", "🎭", R.string.ach_formats3_title, R.string.ach_formats3_desc, AchievementTier.Bronze, AchievementCategory.Books, 3f) { _, d -> d.formats.toFloat() },

        // Озвучка
        def("listen_first", "🎧", R.string.ach_listen_first_title, R.string.ach_listen_first_desc, AchievementTier.Bronze, AchievementCategory.Listening, 1f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_10m", "🎶", R.string.ach_listen_10m_title, R.string.ach_listen_10m_desc, AchievementTier.Bronze, AchievementCategory.Listening, 10f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_1h", "🔊", R.string.ach_listen_1h_title, R.string.ach_listen_1h_desc, AchievementTier.Silver, AchievementCategory.Listening, 60f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_10h", "🎼", R.string.ach_listen_10h_title, R.string.ach_listen_10h_desc, AchievementTier.Gold, AchievementCategory.Listening, 600f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_100h", "🏆", R.string.ach_listen_100h_title, R.string.ach_listen_100h_desc, AchievementTier.Gold, AchievementCategory.Listening, 6000f) { _, d -> d.totalListenMinutes.toFloat() },

        // Знакомство с функциями
        featureDef("bookmark_1", "🔖", R.string.ach_bookmark_title, R.string.ach_bookmark_desc, ProgressFeature.Bookmark),
        featureDef("quote_1", "💬", R.string.ach_quote_title, R.string.ach_quote_desc, ProgressFeature.Quote),
        featureDef("photo_quote_1", "🖼️", R.string.ach_photo_quote_title, R.string.ach_photo_quote_desc, ProgressFeature.PhotoQuote),
        featureDef("translation_1", "🌐", R.string.ach_translation_title, R.string.ach_translation_desc, ProgressFeature.Translation),
        featureDef("footnote_1", "📑", R.string.ach_footnote_title, R.string.ach_footnote_desc, ProgressFeature.Footnote),
        featureDef("opds_1", "⬇️", R.string.ach_opds_title, R.string.ach_opds_desc, ProgressFeature.Opds),
        featureDef("shelf_1", "🪵", R.string.ach_shelf_title, R.string.ach_shelf_desc, ProgressFeature.Shelf),
        featureDef("liked_1", "❤️", R.string.ach_liked_title, R.string.ach_liked_desc, ProgressFeature.Like),
    )

    private fun def(
        id: String,
        icon: String,
        @StringRes titleRes: Int,
        @StringRes descRes: Int,
        tier: AchievementTier,
        category: AchievementCategory,
        goal: Float,
        measure: (ProgressData, DerivedStats) -> Float,
    ) = AchievementDef(
        id = id,
        icon = icon,
        titleRes = titleRes,
        descRes = descRes,
        tier = tier,
        category = category,
        goal = goal,
        artRes = requireNotNull(achievementArtRes(id)) { "Нет картинки для достижения $id" },
        measure = measure,
    )

    /** Ресурс мультяшной картинки с котиком для каждого достижения. */
    @DrawableRes
    fun achievementArtRes(id: String): Int? = when (id) {
        "streak_3" -> R.drawable.ach_streak_3
        "streak_7" -> R.drawable.ach_streak_7
        "streak_14" -> R.drawable.ach_streak_14
        "streak_30" -> R.drawable.ach_streak_30
        "streak_100" -> R.drawable.ach_streak_100
        "read_first" -> R.drawable.ach_read_first
        "read_1h" -> R.drawable.ach_read_1h
        "read_10h" -> R.drawable.ach_read_10h
        "read_100h" -> R.drawable.ach_read_100h
        "read_night" -> R.drawable.ach_read_night
        "read_morning" -> R.drawable.ach_read_morning
        "weekend_pair" -> R.drawable.ach_weekend_pair
        "week_5" -> R.drawable.ach_week_5
        "week_7" -> R.drawable.ach_week_7
        "returning" -> R.drawable.ach_returning
        "books_finished_1" -> R.drawable.ach_books_finished_1
        "books_finished_5" -> R.drawable.ach_books_finished_5
        "books_finished_20" -> R.drawable.ach_books_finished_20
        "books_finished_50" -> R.drawable.ach_books_finished_50
        "books_opened_10" -> R.drawable.ach_books_opened_10
        "authors_3" -> R.drawable.ach_authors_3
        "authors_10" -> R.drawable.ach_authors_10
        "formats_3" -> R.drawable.ach_formats_3
        "listen_first" -> R.drawable.ach_listen_first
        "listen_10m" -> R.drawable.ach_listen_10m
        "listen_1h" -> R.drawable.ach_listen_1h
        "listen_10h" -> R.drawable.ach_listen_10h
        "listen_100h" -> R.drawable.ach_listen_100h
        "bookmark_1" -> R.drawable.ach_bookmark_1
        "quote_1" -> R.drawable.ach_quote_1
        "photo_quote_1" -> R.drawable.ach_photo_quote_1
        "translation_1" -> R.drawable.ach_translation_1
        "footnote_1" -> R.drawable.ach_footnote_1
        "opds_1" -> R.drawable.ach_opds_1
        "shelf_1" -> R.drawable.ach_shelf_1
        "liked_1" -> R.drawable.ach_liked_1
        else -> null
    }

    private fun featureDef(
        id: String,
        icon: String,
        @StringRes titleRes: Int,
        @StringRes descRes: Int,
        feature: ProgressFeature,
    ) = def(id, icon, titleRes, descRes, AchievementTier.Bronze, AchievementCategory.Exploration, 1f) { data, _ ->
        bool(feature.key in data.counters.features)
    }

    fun achievementById(id: String): AchievementDef? = achievements.firstOrNull { it.id == id }

    /** Оценивает все достижения на момент [today]. Открытые берутся из [ProgressData.unlocked]. */
    fun evaluate(
        data: ProgressData,
        today: LocalDate = LocalDate.now(),
    ): List<AchievementState> {
        val derived = derive(data, today)
        return achievements.map { def ->
            val value = def.measure(data, derived)
            val unlockedAt = data.unlocked[def.id] ?: 0L
            val unlocked = unlockedAt > 0L || value >= def.goal
            AchievementState(
                def = def,
                unlocked = unlocked,
                unlockedAt = unlockedAt,
                progress = if (unlocked && unlockedAt > 0L) 1f else (value / def.goal).coerceIn(0f, 1f),
                value = value,
            )
        }
    }

    /** id достижений, условие которых выполнено, но время открытия ещё не записано. */
    fun newlyUnlocked(data: ProgressData, today: LocalDate = LocalDate.now()): List<String> {
        val derived = derive(data, today)
        return achievements
            .filter { it.id !in data.unlocked }
            .filter { it.measure(data, derived) >= it.goal }
            .map { it.id }
    }

    // ---------- Heatmap ----------

    /** Уровень интенсивности дня по минутам чтения и озвучки: 0..4. */
    fun levelFor(day: DayStats?): Int {
        val minutes = day?.activeMinutes ?: 0
        return when {
            minutes < 1 -> 0
            minutes < 15 -> 1
            minutes < 30 -> 2
            minutes < 60 -> 3
            else -> 4
        }
    }

    /**
     * Клетки heatmap календарного года [today]: с 1 января по 31 декабря,
     * сетка выровнена по неделям с воскресенья по субботу. Дни других лет
     * нужны только для формы сетки и помечены [HeatmapCell.inYear] = false.
     */
    fun yearHeatmapCells(
        data: ProgressData,
        today: LocalDate = LocalDate.now(),
    ): List<HeatmapCell> {
        val days = data.days.mapNotNull { (key, day) ->
            runCatching { LocalDate.parse(key) to day }.getOrNull()
        }.toMap()
        val year = today.year
        val jan1 = LocalDate.of(year, 1, 1)
        val dec31 = LocalDate.of(year, 12, 31)
        // День недели: понедельник = 1 … воскресенье = 7; столбец начинается с воскресенья.
        val gridStart = jan1.minusDays((jan1.dayOfWeek.value % 7).toLong())
        val daysToSaturday = (6 - dec31.dayOfWeek.value + 7) % 7
        val gridEnd = dec31.plusDays(daysToSaturday.toLong())
        val totalDays = ChronoUnit.DAYS.between(gridStart, gridEnd).toInt() + 1
        val result = ArrayList<HeatmapCell>(totalDays)
        var date = gridStart
        while (!date.isAfter(gridEnd)) {
            val inYear = date.year == year
            val future = date.isAfter(today)
            val day = if (inYear && !future) days[date] else null
            result += HeatmapCell(
                date = date,
                day = day,
                level = if (inYear && !future) levelFor(day) else 0,
                future = future,
                inYear = inYear,
            )
            date = date.plusDays(1)
        }
        return result
    }

    /**
     * Клетки годового heatmap: [HEATMAP_WEEKS] столбцов-недель по 7 дней,
     * столбец начинается с воскресенья, последний столбец — текущая неделя.
     */
    fun heatmapCells(
        data: ProgressData,
        today: LocalDate = LocalDate.now(),
        weeks: Int = HEATMAP_WEEKS,
    ): List<HeatmapCell> {
        val days = data.days.mapNotNull { (key, day) ->
            runCatching { LocalDate.parse(key) to day }.getOrNull()
        }.toMap()
        val endSunday = today.minusDays((today.dayOfWeek.value % 7).toLong())
        val start = endSunday.minusWeeks((weeks - 1).toLong())
        val result = ArrayList<HeatmapCell>(weeks * 7)
        for (week in 0 until weeks) {
            for (dayOfWeek in 0 until 7) {
                val date = start.plusDays((week * 7 + dayOfWeek).toLong())
                val future = date.isAfter(today)
                val day = days[date]
                result += HeatmapCell(date, day, if (future) 0 else levelFor(day), future)
            }
        }
        return result
    }
}
