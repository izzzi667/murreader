package com.reader.app.data

import kotlinx.serialization.Serializable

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
