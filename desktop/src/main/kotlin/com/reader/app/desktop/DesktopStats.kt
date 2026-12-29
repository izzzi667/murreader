package com.reader.app.desktop

import com.reader.app.data.Book
import com.reader.app.data.DayStats
import com.reader.app.data.ProgressData
import com.reader.app.data.SyncMerge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Тир достижения. */
enum class AchievementTier(val label: String) {
    Bronze("Бронза"),
    Silver("Серебро"),
    Gold("Золото"),
}

/** Раздел достижений. */
enum class AchievementCategory(val label: String) {
    Streak("Серии"),
    Reading("Чтение"),
    Listening("Озвучка"),
    Books("Книги"),
    Exploration("Знакомство"),
}

/** Описание достижения без привязки к Android-ресурсам. */
data class DesktopAchievementDef(
    val id: String,
    val icon: String,
    val title: String,
    val desc: String,
    val tier: AchievementTier,
    val category: AchievementCategory,
    val goal: Float,
    /** Имя картинки в ресурсах десктопного модуля (`ach_<id>.webp`). */
    val artName: String,
    val measure: (ProgressData, DerivedStats) -> Float,
)

/** Оценка достижения для показа в интерфейсе. */
data class DesktopAchievementState(
    val def: DesktopAchievementDef,
    val unlocked: Boolean,
    val unlockedAt: Long,
    val progress: Float,
    val value: Float,
)

/** Производные показатели статистики. */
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

/** Клетка годового heatmap. */
data class HeatmapCell(
    val date: LocalDate,
    val day: DayStats?,
    val level: Int,
    val future: Boolean,
    val inYear: Boolean = true,
)

/** Чистая логика статистики и достижений для десктопа. */
object DesktopGamification {
    const val HEATMAP_WEEKS = 53
    const val ACTIVE_DAY_SECONDS = 60L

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

        return DerivedStats(
            today = today,
            totalReadSeconds = data.days.values.sumOf { it.readSeconds },
            totalListenSeconds = data.days.values.sumOf { it.listenSeconds },
            totalAppSeconds = data.days.values.sumOf { it.appSeconds },
            todayActiveSeconds = parsed[today]?.activeSeconds ?: 0L,
            todayReadSeconds = parsed[today]?.readSeconds ?: 0L,
            todayListenSeconds = parsed[today]?.listenSeconds ?: 0L,
            weekActiveSeconds = weekActiveSeconds,
            activeDays = activeDates.size,
            currentStreak = currentStreak,
            bestStreak = bestStreak,
            maxWeekActiveDays = weekCounts.values.maxOrNull() ?: 0,
            hasFullWeek = weekCounts.values.any { it >= 7 },
            hasWeekendPair = activeDates.any { date ->
                date.dayOfWeek == DayOfWeek.SATURDAY && date.plusDays(1) in activeDates
            },
            hasReturnAfterBreak = activeSorted.zipWithNext().any { (a, b) ->
                ChronoUnit.DAYS.between(a, b) >= 8L
            },
            hasNight = data.days.values.any { it.night },
            hasMorning = data.days.values.any { it.morning },
            readBooks = maxOf(data.counters.readBooks.size, data.counters.finishedBooks.size),
            finishedBooks = data.counters.finishedBooks.size,
            authors = data.counters.authors.size,
            formats = data.counters.formats.size,
        )
    }

    private fun bool(value: Boolean): Float = if (value) 1f else 0f

    private fun def(
        id: String,
        icon: String,
        title: String,
        desc: String,
        tier: AchievementTier,
        category: AchievementCategory,
        goal: Float,
        measure: (ProgressData, DerivedStats) -> Float,
    ) = DesktopAchievementDef(id, icon, title, desc, tier, category, goal, "ach_$id", measure)

    private fun featureDef(
        id: String,
        featureKey: String,
        icon: String,
        title: String,
        desc: String,
    ) = def(id, icon, title, desc, AchievementTier.Bronze, AchievementCategory.Exploration, 1f) { data, _ ->
        bool(featureKey in data.counters.features)
    }

    val achievements: List<DesktopAchievementDef> = listOf(
        // Серии дней
        def("streak_3", "🔥", "Три дня подряд", "Читайте три дня подряд", AchievementTier.Bronze, AchievementCategory.Streak, 3f) { _, d -> d.bestStreak.toFloat() },
        def("streak_7", "🔥", "Неделя с книгой", "Читайте семь дней подряд", AchievementTier.Silver, AchievementCategory.Streak, 7f) { _, d -> d.bestStreak.toFloat() },
        def("streak_14", "🔥", "Две недели подряд", "Читайте четырнадцать дней подряд", AchievementTier.Silver, AchievementCategory.Streak, 14f) { _, d -> d.bestStreak.toFloat() },
        def("streak_30", "🔥", "Месяц в книге", "Читайте тридцать дней подряд", AchievementTier.Gold, AchievementCategory.Streak, 30f) { _, d -> d.bestStreak.toFloat() },
        def("streak_100", "🔥", "Сто дней чтения", "Читайте сто дней подряд", AchievementTier.Gold, AchievementCategory.Streak, 100f) { _, d -> d.bestStreak.toFloat() },

        // Чтение
        def("read_first", "📖", "Первые минуты", "Проведите минуту за чтением", AchievementTier.Bronze, AchievementCategory.Reading, 1f) { data, _ ->
            bool(data.days.values.any { it.readSeconds >= ACTIVE_DAY_SECONDS })
        },
        def("read_1h", "⏳", "Час за страницами", "Прочитайте час", AchievementTier.Bronze, AchievementCategory.Reading, 60f) { _, d -> d.totalReadMinutes.toFloat() },
        def("read_10h", "📚", "Десять часов", "Прочитайте десять часов", AchievementTier.Silver, AchievementCategory.Reading, 600f) { _, d -> d.totalReadMinutes.toFloat() },
        def("read_100h", "🏆", "Сто часов", "Прочитайте сто часов", AchievementTier.Gold, AchievementCategory.Reading, 6000f) { _, d -> d.totalReadMinutes.toFloat() },
        def("read_night", "🦉", "Ночной читатель", "Почитайте между 23:00 и 4:00", AchievementTier.Bronze, AchievementCategory.Reading, 1f) { _, d -> bool(d.hasNight) },
        def("read_morning", "🌅", "Утреннее чтение", "Почитайте между 4:00 и 7:00", AchievementTier.Bronze, AchievementCategory.Reading, 1f) { _, d -> bool(d.hasMorning) },

        // Недели и возвращение
        def("weekend_pair", "🛋️", "Выходные с книгой", "Почитайте в субботу и воскресенье", AchievementTier.Bronze, AchievementCategory.Streak, 1f) { _, d -> bool(d.hasWeekendPair) },
        def("week_5", "📅", "Пять дней в неделю", "Читайте пять дней за одну неделю", AchievementTier.Silver, AchievementCategory.Streak, 5f) { _, d -> d.maxWeekActiveDays.toFloat() },
        def("week_7", "🗓️", "Полная неделя", "Читайте каждый день недели", AchievementTier.Gold, AchievementCategory.Streak, 1f) { _, d -> bool(d.hasFullWeek) },
        def("returning", "🐾", "С возвращением", "Вернитесь к чтению после паузы", AchievementTier.Bronze, AchievementCategory.Streak, 1f) { _, d -> bool(d.hasReturnAfterBreak) },

        // Книги и разнообразие
        def("books_finished_1", "✅", "Первая дочитанная", "Дочитайте первую книгу", AchievementTier.Bronze, AchievementCategory.Books, 1f) { _, d -> d.finishedBooks.toFloat() },
        def("books_finished_5", "📕", "Пять книг", "Дочитайте пять книг", AchievementTier.Silver, AchievementCategory.Books, 5f) { _, d -> d.finishedBooks.toFloat() },
        def("books_finished_20", "🏅", "Двадцать книг", "Дочитайте двадцать книг", AchievementTier.Gold, AchievementCategory.Books, 20f) { _, d -> d.finishedBooks.toFloat() },
        def("books_finished_50", "👑", "Пятьдесят книг", "Дочитайте пятьдесят книг", AchievementTier.Gold, AchievementCategory.Books, 50f) { _, d -> d.finishedBooks.toFloat() },
        def("books_opened_10", "📚", "Десять открытых книг", "Откройте десять разных книг", AchievementTier.Silver, AchievementCategory.Books, 10f) { _, d -> d.readBooks.toFloat() },
        def("authors_3", "✍️", "Три автора", "Почитайте трёх разных авторов", AchievementTier.Bronze, AchievementCategory.Books, 3f) { _, d -> d.authors.toFloat() },
        def("authors_10", "🗂️", "Десять авторов", "Почитайте десять разных авторов", AchievementTier.Gold, AchievementCategory.Books, 10f) { _, d -> d.authors.toFloat() },
        def("formats_3", "🎭", "Три формата", "Почитайте книги трёх форматов", AchievementTier.Bronze, AchievementCategory.Books, 3f) { _, d -> d.formats.toFloat() },

        // Озвучка
        def("listen_first", "🎧", "Первое прослушивание", "Послушайте минуту книги", AchievementTier.Bronze, AchievementCategory.Listening, 1f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_10m", "🎶", "Десять минут вслух", "Послушайте десять минут", AchievementTier.Bronze, AchievementCategory.Listening, 10f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_1h", "🔊", "Час вслух", "Послушайте час", AchievementTier.Silver, AchievementCategory.Listening, 60f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_10h", "🎼", "Десять часов вслух", "Послушайте десять часов", AchievementTier.Gold, AchievementCategory.Listening, 600f) { _, d -> d.totalListenMinutes.toFloat() },
        def("listen_100h", "🏆", "Сто часов вслух", "Послушайте сто часов", AchievementTier.Gold, AchievementCategory.Listening, 6000f) { _, d -> d.totalListenMinutes.toFloat() },

        // Знакомство с функциями
        featureDef("bookmark_1", "bookmark", "🔖", "Первая закладка", "Сохраните закладку в книге"),
        featureDef("quote_1", "quote", "💬", "Первая цитата", "Сохраните цитату из книги"),
        featureDef("photo_quote_1", "photo_quote", "🖼️", "Фотоцитата", "Создайте фотоцитату"),
        featureDef("translation_1", "translation", "🌐", "Переводчик", "Переведите фрагмент книги"),
        featureDef("footnote_1", "footnote", "📑", "Примечание", "Откройте сноску или примечание"),
        featureDef("opds_1", "opds", "⬇️", "Книжный каталог", "Скачайте книгу из OPDS-каталога"),
        featureDef("shelf_1", "shelf", "🪵", "Книжная полка", "Откройте библиотеку в виде полки"),
        featureDef("liked_1", "like", "❤️", "Любимая книга", "Отметьте книгу понравившейся"),
    )

    fun achievementById(id: String): DesktopAchievementDef? = achievements.firstOrNull { it.id == id }

    fun evaluate(data: ProgressData, today: LocalDate = LocalDate.now()): List<DesktopAchievementState> {
        val derived = derive(data, today)
        return achievements.map { def ->
            val value = def.measure(data, derived)
            val unlockedAt = data.unlocked[def.id] ?: 0L
            val unlocked = unlockedAt > 0L || value >= def.goal
            DesktopAchievementState(
                def = def,
                unlocked = unlocked,
                unlockedAt = unlockedAt,
                progress = if (unlocked && unlockedAt > 0L) 1f else (value / def.goal).coerceIn(0f, 1f),
                value = value,
            )
        }
    }

    /** Порядок достижений в интерфейсе: полученные первыми (свежие выше), затем начатые. */
    fun sortForDisplay(states: List<DesktopAchievementState>): List<DesktopAchievementState> {
        val unlocked = states.filter { it.unlocked }.sortedByDescending { it.unlockedAt }
        val locked = states.filter { !it.unlocked }.sortedWith(
            compareByDescending<DesktopAchievementState> { it.progress > 0f }
                .thenByDescending { it.progress },
        )
        return unlocked + locked
    }

    fun newlyUnlocked(data: ProgressData, today: LocalDate = LocalDate.now()): List<String> {
        val derived = derive(data, today)
        return achievements
            .filter { it.id !in data.unlocked }
            .filter { it.measure(data, derived) >= it.goal }
            .map { it.id }
    }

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

    fun yearHeatmapCells(data: ProgressData, today: LocalDate = LocalDate.now()): List<HeatmapCell> {
        val days = data.days.mapNotNull { (key, day) ->
            runCatching { LocalDate.parse(key) to day }.getOrNull()
        }.toMap()
        val year = today.year
        val jan1 = LocalDate.of(year, 1, 1)
        val dec31 = LocalDate.of(year, 12, 31)
        val gridStart = jan1.minusDays((jan1.dayOfWeek.value % 7).toLong())
        val daysToSaturday = (6 - dec31.dayOfWeek.value + 7) % 7
        val gridEnd = dec31.plusDays(daysToSaturday.toLong())
        val result = ArrayList<HeatmapCell>()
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

/**
 * Статистика активности и достижения на десктопе.
 * Формат файла совпадает с Android: `stats/activity.json` (+ `.bak`),
 * поэтому статистика переносится через Google Drive и резервную копию.
 */
class DesktopStatsStore(
    private val scope: CoroutineScope,
    private val file: File = File(AppDirs.data, "stats/activity.json"),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val monoClock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val backupFile = File(file.parentFile, "${file.name}.bak")

    private val _data = MutableStateFlow(ProgressData())
    val data: StateFlow<ProgressData> = _data.asStateFlow()

    private val _recentUnlocks = MutableStateFlow<List<String>>(emptyList())
    val recentUnlocks: StateFlow<List<String>> = _recentUnlocks.asStateFlow()

    private data class ReadingSession(val bookId: String, val author: String?, val format: String)

    private var session: ReadingSession? = null
    private var sessionPaused = false
    private var foreground = false
    private var listening = false
    private var listeningBookId = ""
    private var lastInteractionMono = 0L
    private var lastTickMono = monoClock()
    private var pendingReadMs = 0L
    private var pendingListenMs = 0L
    private var pendingAppMs = 0L
    private var tickJob: Job? = null

    init {
        synchronized(lock) {
            val loaded = readFile(file) ?: readFile(backupFile) ?: ProgressData()
            _data.value = unlockDueLocked(loaded)
        }
        tickJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(TICK_MS)
                synchronized(lock) { flushTimeLocked(); unlockDueLocked(_data.value) }
            }
        }
    }

    fun beginReading(book: Book) {
        synchronized(lock) {
            flushTimeLocked()
            session = ReadingSession(book.id, book.author, book.format.name)
            sessionPaused = false
            lastInteractionMono = monoClock()
        }
    }

    /** Любое действие в читалке продлевает активную сессию. */
    fun touchReading() {
        lastInteractionMono = monoClock()
    }

    fun pauseReading(bookId: String) {
        synchronized(lock) {
            if (session?.bookId != bookId) return
            flushTimeLocked()
            sessionPaused = true
        }
    }

    fun resumeReading(bookId: String) {
        synchronized(lock) {
            if (session?.bookId != bookId) return
            flushTimeLocked()
            sessionPaused = false
            lastInteractionMono = monoClock()
        }
    }

    fun endReading(bookId: String) {
        synchronized(lock) {
            if (session?.bookId != bookId) return
            flushTimeLocked()
            session = null
            sessionPaused = false
        }
    }

    fun onAppForeground() {
        synchronized(lock) {
            flushTimeLocked()
            foreground = true
            lastTickMono = monoClock()
        }
    }

    fun onAppBackground() {
        synchronized(lock) {
            flushTimeLocked()
            foreground = false
        }
    }

    fun setListening(playing: Boolean, bookId: String) {
        synchronized(lock) {
            val target = if (playing) bookId else ""
            if (listening == playing && listeningBookId == target) return
            flushTimeLocked()
            listening = playing
            listeningBookId = target
        }
    }

    fun recordFeature(key: String) {
        synchronized(lock) {
            if (key in _data.value.counters.features) return
            flushTimeLocked()
            mutateLocked { data ->
                data.copy(counters = data.counters.copy(features = data.counters.features + key))
            }
        }
    }

    fun recordBookFinished(book: Book) {
        synchronized(lock) {
            if (book.id in _data.value.counters.finishedBooks) return
            flushTimeLocked()
            val author = book.author?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            mutateLocked { data ->
                val counters = data.counters
                data.copy(
                    counters = counters.copy(
                        finishedBooks = counters.finishedBooks + book.id,
                        readBooks = counters.readBooks + book.id,
                        formats = counters.formats + book.format.name,
                        authors = if (author != null) counters.authors + author else counters.authors,
                    ),
                )
            }
        }
    }

    fun recordProgress(book: Book?, percent: Float) {
        if (book != null && percent >= FINISHED_THRESHOLD &&
            book.id !in _data.value.counters.finishedBooks
        ) {
            recordBookFinished(book)
        }
    }

    fun consumeUnlock(id: String) {
        _recentUnlocks.value = _recentUnlocks.value.filterNot { it == id }
    }

    /** Снимок истории с дозаписью накопленных секунд. */
    fun snapshot(): ProgressData = synchronized(lock) {
        flushTimeLocked()
        if (unlockDueLocked(_data.value) != _data.value) Unit
        _data.value
    }

    /** Сливает статистику с других устройств; общие данные сохраняются как есть. */
    fun mergeData(remotes: List<ProgressData>): ProgressData = synchronized(lock) {
        flushTimeLocked()
        val merged = SyncMerge.mergeProgressData(_data.value, remotes)
        val prepared = unlockDueLocked(merged)
        if (prepared != _data.value || merged != _data.value) {
            _data.value = prepared
            persist(prepared)
        }
        prepared
    }

    /** Заменяет историю данными из резервной копии. */
    fun replaceData(data: ProgressData) {
        synchronized(lock) {
            pendingReadMs = 0
            pendingListenMs = 0
            pendingAppMs = 0
            lastTickMono = monoClock()
            val prepared = unlockDueLocked(data)
            _data.value = prepared
            persist(prepared)
            _recentUnlocks.value = emptyList()
        }
    }

    fun resetAll() {
        synchronized(lock) {
            pendingReadMs = 0
            pendingListenMs = 0
            pendingAppMs = 0
            lastTickMono = monoClock()
            val fresh = ProgressData(resetAt = clock())
            _data.value = fresh
            persist(fresh)
            _recentUnlocks.value = emptyList()
        }
    }

    fun close() {
        tickJob?.cancel()
        synchronized(lock) {
            flushTimeLocked()
            foreground = false
            session = null
            listening = false
        }
    }

    private fun unlockDueLocked(data: ProgressData): ProgressData {
        val due = DesktopGamification.newlyUnlocked(data, todayDate(clock()))
        if (due.isEmpty()) return data
        val now = clock()
        _recentUnlocks.value = _recentUnlocks.value + due
        val updated = data.copy(unlocked = data.unlocked + due.associateWith { now })
        _data.value = updated
        persist(updated)
        return updated
    }

    private fun mutateLocked(transform: (ProgressData) -> ProgressData) {
        val updated = transform(_data.value)
        if (updated != _data.value) {
            _data.value = updated
            if (unlockDueLocked(updated) == updated) persist(updated)
        }
    }

    private fun flushTimeLocked() {
        val nowMono = monoClock()
        val deltaMs = (nowMono - lastTickMono).coerceIn(0L, MAX_TICK_MS)
        lastTickMono = nowMono
        if (deltaMs > 0L) {
            val activeSession = session
            val readingActive = activeSession != null && !sessionPaused && !listening &&
                nowMono - lastInteractionMono <= IDLE_TIMEOUT_MS
            if (readingActive) pendingReadMs += deltaMs
            if (listening) pendingListenMs += deltaMs
            if (foreground) pendingAppMs += deltaMs
        }
        val readSec = pendingReadMs / 1000L
        val listenSec = pendingListenMs / 1000L
        val appSec = pendingAppMs / 1000L
        if (readSec == 0L && listenSec == 0L && appSec == 0L) return
        pendingReadMs %= 1000L
        pendingListenMs %= 1000L
        pendingAppMs %= 1000L
        val nowMs = clock()
        val zoned = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
        val dateKey = zoned.toLocalDate().toString()
        val hour = zoned.hour
        val night = (hour >= 23 || hour < 4) && (readSec > 0L || listenSec > 0L)
        val morning = (hour in 4..6) && (readSec > 0L || listenSec > 0L)
        val activeSession = session
        mutateLocked { data ->
            val day = data.days[dateKey] ?: DayStats()
            val addedBooks = buildSet {
                addAll(day.books)
                if (readSec > 0L && activeSession != null) add(activeSession.bookId)
                if (listenSec > 0L && listeningBookId.isNotBlank()) add(listeningBookId)
            }
            val updatedDay = day.copy(
                readSeconds = day.readSeconds + readSec,
                listenSeconds = day.listenSeconds + listenSec,
                appSeconds = day.appSeconds + appSec,
                books = addedBooks,
                night = day.night || night,
                morning = day.morning || morning,
            )
            var counters = data.counters
            if (readSec > 0L && activeSession != null) {
                val author = activeSession.author?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                counters = counters.copy(
                    readBooks = counters.readBooks + activeSession.bookId,
                    formats = counters.formats + activeSession.format,
                    authors = if (author != null) counters.authors + author else counters.authors,
                )
            }
            data.copy(days = data.days + (dateKey to updatedDay), counters = counters)
        }
    }

    private fun readFile(target: File): ProgressData? {
        if (!target.isFile) return null
        return runCatching { json.decodeFromString<ProgressData>(target.readText()) }.getOrNull()
    }

    private fun persist(data: ProgressData) {
        com.reader.app.data.runCatchingLogged("DesktopStats", "Не удалось сохранить статистику") {
            file.parentFile?.mkdirs()
            // Повреждённый основной файл не должен затирать хорошую резервную копию.
            if (file.isFile && readFile(file) != null) {
                com.reader.app.data.runCatchingLogged(
                    "DesktopStats",
                    "Не удалось обновить резервную копию статистики",
                ) {
                    com.reader.app.data.AtomicFiles.writeBytes(backupFile, file.readBytes())
                }
            }
            com.reader.app.data.AtomicFiles.writeText(file, json.encodeToString(data))
            restrictToOwner(file)
        }
    }

    private fun todayDate(nowMs: Long): LocalDate =
        Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate()

    companion object {
        private const val TICK_MS = 10_000L
        private const val MAX_TICK_MS = 60_000L
        private const val IDLE_TIMEOUT_MS = 5 * 60 * 1000L
        private const val FINISHED_THRESHOLD = 0.995f
    }
}
