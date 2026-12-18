package com.reader.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import com.reader.app.parser.ParsedBook

/**
 * Одна страница постраничного режима.
 *
 * [chapterOffset] — смещение начала страницы в тексте главы (см. [ChapterLayout]);
 * по нему находится страница для закладки, цитаты или результата поиска.
 */
class ReaderPage(
    val chapterIndex: Int,
    val chapterOffset: Int,
    val content: AnnotatedString,
)

/** Размечает текст главы: заголовок жирным и крупнее, остальное — обычным стилем. */
fun ChapterLayout.toAnnotatedString(headingSize: TextUnit): AnnotatedString = buildAnnotatedString {
    append(text)
    if (titleLength > 0) {
        addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = headingSize), 0, titleLength)
    }
}

/** Копия строки с фоном под каждым из [ranges] — подсветка поиска. */
fun AnnotatedString.withHighlights(ranges: List<IntRange>, background: Color): AnnotatedString {
    if (ranges.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withHighlights)
        for (range in ranges) {
            val start = range.first.coerceIn(0, length)
            val end = (range.last + 1).coerceIn(start, length)
            if (start < end) addStyle(SpanStyle(background = background), start, end)
        }
    }
}

/**
 * Разбивает книгу на страницы по фактической вёрстке текста.
 *
 * Для каждой главы текст измеряется [TextMeasurer] с реальной шириной страницы,
 * затем отрезается столько строк, сколько умещается в её высоту. Следующая итерация
 * начинается с оставшегося текста, поэтому перенос строк в конце страницы совпадает
 * с тем, что отрисуется на следующей.
 */
fun paginateBook(
    chapters: List<ParsedBook.Chapter>,
    measurer: TextMeasurer,
    width: Int,
    height: Int,
    bodyStyle: TextStyle,
    headingSize: TextUnit,
): List<ReaderPage> {
    if (width <= 0 || height <= 0) return emptyList()

    val pages = mutableListOf<ReaderPage>()
    val probeLineHeight = measurer
        .measure(AnnotatedString("Ag"), bodyStyle, constraints = Constraints(maxWidth = width))
        .size.height
        .coerceAtLeast(1)
    // +2 строки запаса: больше maxLines мы всё равно не отрисуем за страницу.
    val maxLinesGuess = (height / probeLineHeight) + 2

    chapters.forEachIndexed { chapterIndex, chapter ->
        val layout = layoutChapter(chapter)
        val text = layout.toAnnotatedString(headingSize)
        var start = 0
        while (start < text.length) {
            val remaining = text.subSequence(start, text.length)
            val measured = measurer.measure(
                text = remaining,
                style = bodyStyle,
                constraints = Constraints(maxWidth = width),
                maxLines = maxLinesGuess,
            )

            if (!measured.hasVisualOverflow && measured.size.height <= height) {
                pages += ReaderPage(chapterIndex, start, remaining)
                break
            }

            var fitLines = 0
            for (line in 0 until measured.lineCount) {
                if (measured.getLineBottom(line) > height) break
                fitLines = line + 1
            }
            if (fitLines == 0) fitLines = 1

            val end = measured.getLineEnd(fitLines - 1).coerceIn(1, remaining.length)
            pages += ReaderPage(chapterIndex, start, remaining.subSequence(0, end))

            start += end
            // Не тащим пустые строки в начало следующей страницы.
            while (start < text.length && text[start] == '\n') start++
        }
    }
    return pages
}
