package com.reader.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.reader.app.data.BookPosition
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor

/** Диапазон цитаты в тексте абзаца вместе с её цветами-метками. */
data class QuoteHighlight(val range: IntRange, val colors: List<QuoteColor>)

/**
 * Ищет границы цитаты в абзаце.
 *
 * Сначала пробуем сохранённые смещения (они точны, если текст не менялся),
 * затем сам текст (он переживает смену вида сносок), и только в конце —
 * смещения без сверки текста.
 */
fun Quote.resolveRange(paragraph: String): IntRange? {
    if (text.isEmpty() || paragraph.isEmpty()) return null
    val rangeEnd = if (endPosition != null &&
        endPosition.chapterIndex == position.chapterIndex &&
        endPosition.paragraphIndex == position.paragraphIndex
    ) {
        endPosition.offset
    } else {
        end
    }
    if (start in 0..paragraph.length && rangeEnd in start..paragraph.length &&
        paragraph.substring(start, rangeEnd) == text
    ) {
        return start until rangeEnd
    }
    val found = paragraph.indexOf(text)
    if (found >= 0) return found until found + text.length
    if (start in 0 until paragraph.length && rangeEnd in start..paragraph.length) {
        return start until rangeEnd
    }
    return null
}

/**
 * Диапазон цитаты в конкретном абзаце главы. Для цитаты на несколько
 * абзацев/страниц возвращает части в начальном, промежуточных и конечном абзацах.
 */
fun Quote.rangeInParagraph(chapterIndex: Int, paragraphIndex: Int, paragraph: String): IntRange? {
    val endPos = endPosition
    val startPos = BookPosition(position.chapterIndex, position.paragraphIndex, start.coerceAtLeast(0))
    val multiParagraph = endPos != null &&
        (endPos.chapterIndex != startPos.chapterIndex || endPos.paragraphIndex != startPos.paragraphIndex)
    if (!multiParagraph) {
        if (chapterIndex != startPos.chapterIndex || paragraphIndex != startPos.paragraphIndex) return null
        return resolveRange(paragraph)
    }
    if (paragraph.isEmpty()) return null

    if (compareParagraphs(startPos, endPos) == 0) return resolveRange(paragraph)
    val current = BookPosition(chapterIndex, paragraphIndex, 0)
    return when {
        compareParagraphs(current, startPos) == 0 -> {
            val from = startPos.offset.coerceIn(0, paragraph.length)
            if (from < paragraph.length) from until paragraph.length else null
        }

        compareParagraphs(current, endPos) == 0 -> {
            val to = endPos.offset.coerceIn(0, paragraph.length)
            if (to > 0) 0 until to else null
        }

        compareParagraphs(current, startPos) > 0 && compareParagraphs(current, endPos) < 0 ->
            0 until paragraph.length

        else -> null
    }
}

/** Оттенок цвета цитаты: [default] используется для «основного» цвета темы. */
fun QuoteColor.tint(default: Color): Color = when (this) {
    QuoteColor.Default -> default
    QuoteColor.Yellow -> Color(0xFFF2C94C)
    QuoteColor.Green -> Color(0xFF6FCF97)
    QuoteColor.Blue -> Color(0xFF56CCF2)
    QuoteColor.Pink -> Color(0xFFF178B6)
}

/** Средний цвет нескольких меток: пересечение цитат видно одним оттенком. */
internal fun blendColors(colors: List<Color>): Color {
    if (colors.isEmpty()) return Color.Transparent
    if (colors.size == 1) return colors.first()
    var red = 0f
    var green = 0f
    var blue = 0f
    colors.forEach {
        red += it.red
        green += it.green
        blue += it.blue
    }
    val count = colors.size
    return Color(red / count, green / count, blue / count)
}

/**
 * Копия строки с подложкой под цитатами. Диапазоны могут пересекаться:
 * каждый отрезок текста получает смешанный цвет всех действующих в нём меток.
 */
fun AnnotatedString.withQuoteHighlights(
    highlights: List<QuoteHighlight>,
    colorOf: (QuoteColor) -> Color,
    alpha: Float = 0.26f,
): AnnotatedString {
    if (highlights.isEmpty() || isEmpty()) return this

    data class Segment(val start: Int, val end: Int, val colors: List<QuoteColor>)

    val valid = highlights.mapNotNull { highlight ->
        val start = highlight.range.first.coerceIn(0, length)
        val end = (highlight.range.last + 1).coerceIn(0, length)
        if (start < end && highlight.colors.isNotEmpty()) Segment(start, end, highlight.colors) else null
    }
    if (valid.isEmpty()) return this

    val boundaries = (valid.flatMap { listOf(it.start, it.end) } + listOf(0, length))
        .distinct()
        .sorted()

    return buildAnnotatedString {
        append(this@withQuoteHighlights)
        for (index in 0 until boundaries.lastIndex) {
            val from = boundaries[index]
            val to = boundaries[index + 1]
            if (from >= to) continue
            val colors = valid
                .filter { it.start <= from && to <= it.end }
                .flatMap { it.colors }
                .distinct()
            if (colors.isEmpty()) continue
            val background = blendColors(colors.map(colorOf))
            addStyle(SpanStyle(background = background.copy(alpha = alpha)), from, to)
        }
    }
}
