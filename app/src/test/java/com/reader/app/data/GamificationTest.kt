package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** Чистая логика прогресса: серии, heatmap, достижения и их открытие. */
class GamificationTest {

    private fun day(
        read: Long = 0,
        listen: Long = 0,
        app: Long = 0,
        night: Boolean = false,
        morning: Boolean = false,
        books: Set<String> = emptySet(),
    ) = DayStats(read, listen, app, books, night, morning)

    private fun data(
        vararg days: Pair<String, DayStats>,
        unlocked: Map<String, Long> = emptyMap(),
        counters: ProgressCounters = ProgressCounters(),
    ) = ProgressData(version = 1, days = days.toMap(), unlocked = unlocked, counters = counters)

    private fun date(y: Int, m: Int, d: Int) = "%04d-%02d-%02d".format(y, m, d)

    @Test
    fun `серии считаются по дням с активностью от минуты`() {
        val today = LocalDate.of(2026, 1, 13)
        val result = Gamification.derive(
            data(
                date(2026, 1, 10) to day(read = 300),
                date(2026, 1, 11) to day(read = 60),
                date(2026, 1, 12) to day(read = 59), // меньше минуты — не активный день
                date(2026, 1, 13) to day(listen = 60),
                "битая дата" to day(read = 999),
            ),
            today,
        )
        assertEquals(1, result.currentStreak)
        assertEquals(2, result.bestStreak)
        assertEquals(3, result.activeDays)

        val continued = Gamification.derive(
            data(
                date(2026, 1, 10) to day(read = 300),
                date(2026, 1, 11) to day(read = 60),
                date(2026, 1, 12) to day(read = 60),
            ),
            today,
        )
        // Сегодня ещё не читали, но вчерашняя серия жива.
        assertEquals(3, continued.currentStreak)
        assertEquals(3, continued.bestStreak)

        val broken = Gamification.derive(
            data(
                date(2026, 1, 10) to day(read = 300),
                date(2026, 1, 11) to day(read = 300),
            ),
            today,
        )
        assertEquals(0, broken.currentStreak)
        assertEquals(2, broken.bestStreak)
    }

    @Test
    fun `итоги недели считаются с понедельника по сегодня`() {
        // 5 января 2026 — понедельник.
        val today = LocalDate.of(2026, 1, 8)
        val stats = Gamification.derive(
            data(
                date(2025, 12, 31) to day(read = 600, listen = 120, app = 900),
                date(2026, 1, 1) to day(read = 600),
                date(2026, 1, 5) to day(read = 300),
                date(2026, 1, 7) to day(listen = 900),
            ),
            today,
        )
        assertEquals(1500L, stats.totalReadSeconds)
        assertEquals(1020L, stats.totalListenSeconds)
        assertEquals(900L, stats.totalAppSeconds)
        assertEquals(1200L, stats.weekActiveSeconds)
        assertEquals(20, stats.weekActiveMinutes)
        assertEquals(25, stats.totalReadMinutes)
        assertEquals(17, stats.totalListenMinutes)
    }

    @Test
    fun `полная неделя выходные и возврат после паузы`() {
        val weekDays = (5..11).map { date(2026, 1, it) to day(read = 60) }
        val fullWeek = Gamification.derive(data(*weekDays.toTypedArray()), LocalDate.of(2026, 1, 11))
        assertEquals(7, fullWeek.maxWeekActiveDays)
        assertTrue(fullWeek.hasFullWeek)
        assertTrue(fullWeek.hasWeekendPair)

        val fiveDays = Gamification.derive(
            data(*(5..9).map { date(2026, 1, it) to day(read = 60) }.toTypedArray()),
            LocalDate.of(2026, 1, 9),
        )
        assertEquals(5, fiveDays.maxWeekActiveDays)
        assertFalse(fiveDays.hasFullWeek)
        assertFalse(fiveDays.hasWeekendPair)

        // 1 января -> 9 января: 7 полных дней паузы.
        val returned = Gamification.derive(
            data(
                date(2026, 1, 1) to day(read = 60),
                date(2026, 1, 9) to day(read = 60),
            ),
            LocalDate.of(2026, 1, 9),
        )
        assertTrue(returned.hasReturnAfterBreak)

        // 1 января -> 8 января: пауза только 6 полных дней.
        val notEnough = Gamification.derive(
            data(
                date(2026, 1, 1) to day(read = 60),
                date(2026, 1, 8) to day(read = 60),
            ),
            LocalDate.of(2026, 1, 8),
        )
        assertFalse(notEnough.hasReturnAfterBreak)
    }

    @Test
    fun `ночное и утреннее чтение учитываются по флагам дня`() {
        val stats = Gamification.derive(
            data(
                date(2026, 1, 1) to day(read = 60, night = true),
                date(2026, 1, 2) to day(listen = 60, morning = true),
            ),
            LocalDate.of(2026, 1, 2),
        )
        assertTrue(stats.hasNight)
        assertTrue(stats.hasMorning)
    }

    @Test
    fun `счётчики книг авторов и форматов попадают в производные показатели`() {
        val counters = ProgressCounters(
            finishedBooks = setOf("b1", "b2"),
            readBooks = setOf("b1", "b2", "b3"),
            authors = setOf("пушкин", "толстой", "гоголь"),
            formats = setOf("EPUB", "FB2", "TXT"),
        )
        val stats = Gamification.derive(data(counters = counters), LocalDate.of(2026, 1, 1))
        assertEquals(3, stats.readBooks)
        assertEquals(2, stats.finishedBooks)
        assertEquals(3, stats.authors)
        assertEquals(3, stats.formats)
    }

    @Test
    fun `уровни heatmap по минутам чтения и озвучки`() {
        assertEquals(0, Gamification.levelFor(null))
        assertEquals(0, Gamification.levelFor(day(read = 59)))
        assertEquals(1, Gamification.levelFor(day(read = 30, listen = 30)))
        assertEquals(1, Gamification.levelFor(day(read = 14 * 60 + 59)))
        assertEquals(2, Gamification.levelFor(day(read = 15 * 60)))
        assertEquals(2, Gamification.levelFor(day(read = 29 * 60 + 59)))
        assertEquals(3, Gamification.levelFor(day(read = 30 * 60)))
        assertEquals(3, Gamification.levelFor(day(listen = 59 * 60 + 59)))
        assertEquals(4, Gamification.levelFor(day(listen = 60 * 60)))
        assertEquals(4, Gamification.levelFor(day(read = 200 * 60)))
    }

    @Test
    fun `сетка heatmap начинается с воскресенья и помечает будущие дни`() {
        // 11 января 2026 — воскресенье.
        val sunday = LocalDate.of(2026, 1, 11)
        val cells = Gamification.heatmapCells(
            data(date(2026, 1, 10) to day(read = 20 * 60)),
            today = sunday,
            weeks = 3,
        )
        assertEquals(21, cells.size)
        assertEquals(DayOfWeek.SUNDAY, cells.first().date.dayOfWeek)
        assertEquals(LocalDate.of(2025, 12, 28), cells.first().date)
        // Воскресенье 11 января — первый день последнего столбца, сегодня не будущее.
        val todayCell = cells.first { it.date == sunday }
        assertEquals(DayOfWeek.SUNDAY, todayCell.date.dayOfWeek)
        assertFalse(todayCell.future)
        // Суббота 10 января — в той же последней колонке, уровни по данным.
        val saturdayCell = cells.first { it.date == LocalDate.of(2026, 1, 10) }
        assertEquals(2, saturdayCell.level)
        assertTrue(saturdayCell.date < sunday)
        // Дни после сегодняшнего — будущие и всегда нулевого уровня.
        val future = cells.filter { it.future }
        assertEquals(6, future.size)
        assertTrue(future.all { it.level == 0 && it.date.isAfter(sunday) })
    }

    @Test
    fun `годовая сетка содержит 53 недели и заканчивается текущей неделей`() {
        val today = LocalDate.of(2026, 12, 21)
        val cells = Gamification.heatmapCells(ProgressData(), today)
        assertEquals(Gamification.HEATMAP_WEEKS * 7, cells.size)
        assertEquals(DayOfWeek.SUNDAY, cells.first().date.dayOfWeek)
        val todayCell = cells.first { it.date == today && !it.future }
        assertTrue(todayCell.date == today)
        assertTrue(cells.last().date >= today)
        assertTrue(java.time.temporal.ChronoUnit.DAYS.between(today, cells.last().date) < 7)
    }

    @Test
    fun `годовой heatmap показывает календарный год целиком включая оставшиеся дни`() {
        val today = LocalDate.of(2026, 12, 21)
        val cells = Gamification.yearHeatmapCells(
            data(date(2026, 12, 21) to day(read = 30 * 60)),
            today,
        )
        assertEquals(0, cells.size % 7)
        assertEquals(53 * 7, cells.size)
        assertEquals(LocalDate.of(2025, 12, 28), cells.first().date)
        assertFalse(cells.first().inYear)

        val newYear = cells.first { it.date == LocalDate.of(2026, 1, 1) }
        assertTrue(newYear.inYear)
        assertFalse(newYear.future)

        val todayCell = cells.first { it.date == today }
        assertTrue(todayCell.inYear)
        assertFalse(todayCell.future)
        assertEquals(3, todayCell.level)

        // После сегодняшнего дня год продолжается: оставшиеся дни видны в сетке как будущие.
        val lastDay = cells.first { it.date == LocalDate.of(2026, 12, 31) }
        assertTrue(lastDay.inYear)
        assertTrue(lastDay.future)
        assertEquals(0, lastDay.level)
        assertTrue(cells.last().date.isAfter(LocalDate.of(2026, 12, 31)))
        assertFalse(cells.last().inYear)

        // Високосный год с воскресеньем 31 декабря требует 54 столбца недель.
        val leap = Gamification.yearHeatmapCells(ProgressData(), LocalDate.of(2028, 6, 1))
        assertEquals(0, leap.size % 7)
        assertTrue(leap.size > 53 * 7)
    }

    @Test
    fun `оценка достижений открывает условие и сохраняет время открытия`() {
        val today = LocalDate.of(2026, 1, 1)
        val history = data(
            date(2026, 1, 1) to day(read = 3600, books = setOf("b1")),
            counters = ProgressCounters(readBooks = setOf("b1"), formats = setOf("EPUB")),
        )
        val due = Gamification.newlyUnlocked(history, today)
        assertTrue("read_first" in due)
        assertTrue("read_1h" in due)
        assertFalse("read_10h" in due)
        assertFalse("listen_first" in due)

        val unlocked = history.copy(unlocked = due.associateWith { 123456789L })
        assertTrue(Gamification.newlyUnlocked(unlocked, today).isEmpty())

        val states = Gamification.evaluate(unlocked, today).associateBy { it.def.id }
        val readFirst = states.getValue("read_first")
        assertTrue(readFirst.unlocked)
        assertEquals(123456789L, readFirst.unlockedAt)
        assertEquals(1f, readFirst.progress, 0.0001f)

        val read10h = states.getValue("read_10h")
        assertFalse(read10h.unlocked)
        assertEquals(0.1f, read10h.progress, 0.001f)

        val half = Gamification.evaluate(
            data(date(2026, 1, 1) to day(read = 5 * 3600)),
            today,
        ).first { it.def.id == "read_10h" }
        assertFalse(half.unlocked)
        assertEquals(0.5f, half.progress, 0.001f)
        assertEquals(300f, half.value, 0.001f)
    }

    @Test
    fun `открытые достижения не отзываются если история дней изменилась`() {
        val unlocked = mapOf("streak_30" to 42L)
        val states = Gamification.evaluate(
            ProgressData(unlocked = unlocked),
            LocalDate.of(2026, 1, 1),
        ).associateBy { it.def.id }
        assertTrue(states.getValue("streak_30").unlocked)
        assertEquals(42L, states.getValue("streak_30").unlockedAt)
        assertFalse(states.getValue("streak_3").unlocked)
    }

    @Test
    fun `озвучка и знакомство с функциями открывают свои достижения`() {
        val today = LocalDate.of(2026, 1, 1)
        val listening = data(
            date(2026, 1, 1) to day(listen = 60),
        )
        val listenDue = Gamification.newlyUnlocked(listening, today)
        assertTrue("listen_first" in listenDue)
        assertFalse("listen_10m" in listenDue)

        val tenMinutes = data(date(2026, 1, 1) to day(listen = 600))
        val tenDue = Gamification.newlyUnlocked(tenMinutes, today)
        assertTrue("listen_10m" in tenDue)
        assertFalse("listen_1h" in tenDue)

        val features = ProgressCounters(features = ProgressFeature.entries.map { it.key }.toSet())
        val featureDue = Gamification.newlyUnlocked(data(counters = features), today)
        listOf(
            "bookmark_1",
            "quote_1",
            "photo_quote_1",
            "translation_1",
            "footnote_1",
            "opds_1",
            "shelf_1",
            "liked_1",
        ).forEach { id ->
            assertTrue("ожидалось открытие $id", id in featureDue)
        }
        assertFalse("listen_first" in featureDue)
    }

    @Test
    fun `достижения книг и разнообразия считаются по счётчикам`() {
        val counters = ProgressCounters(
            finishedBooks = (1..5).map { "b$it" }.toSet(),
            readBooks = (1..10).map { "b$it" }.toSet(),
            authors = setOf("a1", "a2", "a3"),
            formats = setOf("EPUB", "FB2", "TXT"),
        )
        val due = Gamification.newlyUnlocked(data(counters = counters), LocalDate.of(2026, 1, 1))
        listOf(
            "books_finished_1",
            "books_finished_5",
            "books_opened_10",
            "authors_3",
            "formats_3",
        ).forEach { id ->
            assertTrue("ожидалось открытие $id", id in due)
        }
        assertFalse("books_finished_20" in due)
        assertFalse("authors_10" in due)
    }

    @Test
    fun `все идентификаторы достижений уникальны`() {
        val ids = Gamification.achievements.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(Gamification.achievements.all { it.goal > 0f })
    }

    @Test
    fun `у каждого достижения своя картинка и она доступна только после открытия`() {
        val all = Gamification.achievements
        assertTrue(all.all { it.artRes != 0 })
        assertEquals(all.size, all.map { it.artRes }.toSet().size)
        all.forEach { def ->
            assertEquals(def.artRes, Gamification.achievementArtRes(def.id))
        }
        assertNull(Gamification.achievementArtRes("unknown"))

        val today = LocalDate.of(2026, 1, 1)
        val locked = Gamification.evaluate(ProgressData(), today).first { it.def.id == "read_1h" }
        assertFalse(locked.unlocked)
        assertNull(locked.visibleArtRes)

        val unlocked = Gamification.evaluate(
            ProgressData(unlocked = mapOf("read_1h" to 42L)),
            today,
        ).first { it.def.id == "read_1h" }
        assertTrue(unlocked.unlocked)
        assertEquals(unlocked.def.artRes, unlocked.visibleArtRes)
    }
}
