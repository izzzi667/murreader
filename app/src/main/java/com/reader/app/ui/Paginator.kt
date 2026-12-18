package com.reader.app.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import com.reader.app.parser.ParsedBook

/** Одна страница постраничного режима: содержимое и глава, к которой оно относится. */
class ReaderPage(val chapterIndex: Int, val content: AnnotatedString)

/** Собирает текст главы в одну размеченную строку: заголовок жирным, абзацы через пустую строку. */
fun buildChapterText(chapter: ParsedBook.Chapter, headingSize: TextUnit): AnnotatedString =
    buildAnnotatedString {
        chapter.title?.let { title ->
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = headingSize)) { append(title) }
            append("\n\n")
        }
        chapter.paragraphs.forEachIndexed { index, paragraph ->
            if (paragraph.isBlank()) {
                append("\n")
            } else {
                append(paragraph)
                if (index != chapter.paragraphs.lastIndex) append("\n\n")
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
        val text = buildChapterText(chapter, headingSize)
        var start = 0
        while (start < text.length) {
            val remaining = text.subSequence(start, text.length)
            val layout = measurer.measure(
                text = remaining,
                style = bodyStyle,
                constraints = Constraints(maxWidth = width),
                maxLines = maxLinesGuess,
            )

            if (!layout.hasVisualOverflow && layout.size.height <= height) {
                pages += ReaderPage(chapterIndex, remaining)
                break
            }

            var fitLines = 0
            for (line in 0 until layout.lineCount) {
                if (layout.getLineBottom(line) > height) break
                fitLines = line + 1
            }
            if (fitLines == 0) fitLines = 1

            val end = layout.getLineEnd(fitLines - 1).coerceIn(1, remaining.length)
            pages += ReaderPage(chapterIndex, remaining.subSequence(0, end))

            start += end
            // Не тащим пустые строки в начало следующей страницы.
            while (start < text.length && text[start] == '\n') start++
        }
    }
    return pages
}
