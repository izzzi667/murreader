package com.reader.app.data

import kotlinx.serialization.Serializable

/** Шрифт надписи на фотоцитате. */
@Serializable
enum class QuoteCardFont { Serif, Sans, Handwritten, Mono }

/**
 * Сохранённая фотоцитата: квадратная картинка 1:1 с настройками оформления.
 * Сама PNG-картинка лежит в files/quote_cards/<id>.png, а здесь хранится только описание.
 *
 * Положение цитаты и автора — центр текстового блока в долях стороны карточки (0..1):
 * пользователь перетягивает блоки пальцем прямо на предпросмотре.
 */
@Serializable
data class QuoteCard(
    val id: String,
    val text: String,
    val author: String = "",
    val book: String = "",
    val backgroundId: String = DEFAULT_BACKGROUND_ID,
    val quoteFont: QuoteCardFont = QuoteCardFont.Serif,
    val quoteX: Float = 0.5f,
    val quoteY: Float = 0.5f,
    val quoteSize: Float = 1f,
    val quoteColor: Int = WHITE_COLOR,
    val authorFont: QuoteCardFont = QuoteCardFont.Sans,
    val authorX: Float = 0.5f,
    val authorY: Float = 0.88f,
    val authorSize: Float = 1f,
    val authorColor: Int = WHITE_COLOR,
    /** Размытие фона: 0 — без размытия, 1 — максимальное. */
    val backgroundBlur: Float = 0f,
    /** Положение центра квадратной области обрезки выбранного фона (доли 0..1). */
    val backgroundCropX: Float = 0.5f,
    val backgroundCropY: Float = 0.5f,
    /** Масштаб обрезки выбранного фона: 1 — вписать меньшую сторону, больше — ближе. */
    val backgroundZoom: Float = 1f,
    val createdAt: Long = 0L,
    /** Когда карточка последний раз менялась: для слияния при синхронизации. */
    val updatedAt: Long = 0L,
) {
    val imageFileName: String get() = "$id.png"

    companion object {
        const val DEFAULT_BACKGROUND_ID = "sunset_sea"
        const val WHITE_COLOR = 0xFFFFFFFF.toInt()
        const val USER_BACKGROUND_PREFIX = "user:"
    }
}
