package com.reader.app.data

import kotlinx.serialization.Serializable

/** Закладка на позицию в книге с коротким превью текста. */
@Serializable
data class Bookmark(
    val id: String,
    val position: BookPosition,
    val preview: String,
    val createdAt: Long = 0L,
    /** Название книги на момент сохранения: переживает удаление книги. */
    val bookTitle: String = "",
    /** Комментарий пользователя к закладке. */
    val comment: String = "",
    /** Когда закладка последний раз менялась: для слияния при синхронизации. */
    val updatedAt: Long = 0L,
)

/** Цвет цитаты: хранится именем, показывается оттенком в списке заметок. */
@Serializable
enum class QuoteColor { Default, Yellow, Green, Blue, Pink }

/**
 * Цитата: сохранённый фрагмент текста и место, откуда он взят.
 *
 * [colors] — цвета-метки: цитата может относиться сразу к нескольким.
 * [start] и [end] — границы в тексте абзаца для подсветки; -1 значит «неизвестно».
 * [bookTitle] хранится вместе с цитатой, чтобы она пережила удаление книги.
 */
@Serializable
data class Quote(
    val id: String,
    val position: BookPosition,
    val text: String,
    val createdAt: Long = 0L,
    /** Устаревшее одиночное значение: у старых цитат был один цвет. */
    val color: QuoteColor = QuoteColor.Default,
    val colors: List<QuoteColor> = emptyList(),
    val start: Int = -1,
    val end: Int = -1,
    /** Конец цитаты в другой позиции для цитат на несколько абзацев или страниц. */
    val endPosition: BookPosition? = null,
    val bookTitle: String = "",
    /** Комментарий пользователя к цитате. */
    val comment: String = "",
    /** Когда цитата последний раз менялась: для слияния при синхронизации. */
    val updatedAt: Long = 0L,
) {
    /** Все цвета с учётом записей, сохранённых до появления списка цветов. */
    val displayColors: List<QuoteColor> get() = colors.ifEmpty { listOf(color) }

    /** Конец цитаты одной позицией: поддержка старых записей и новых диапазонов. */
    val endBookPosition: BookPosition?
        get() = endPosition ?: if (end >= 0) {
            BookPosition(position.chapterIndex, position.paragraphIndex, end)
        } else {
            null
        }
}
