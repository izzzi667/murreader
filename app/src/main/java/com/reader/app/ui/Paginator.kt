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
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ParsedBook

/** Сколько символов главы измерять за раз: с запасом на страницу строк. */
private const val MEASURE_WINDOW = 12_000

/**
 * Одна страница постраничного режима.
 *
 * [chapterOffset] — смещение начала страницы в тексте главы (см. [ChapterLayout]);
 * по нему находится страница для закладки, цитаты или результата поиска.
 * У страницы-иллюстрации текст пустой, а картинка лежит в [image].
 */
class ReaderPage(
    val chapterIndex: Int,
    val chapterOffset: Int,
    val content: AnnotatedString,
    val image: ChapterImage? = null,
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
 *
 * [onProgress] вызывается по ходу работы с уже готовым префиксом страниц:
 * так большую книгу можно показывать, не дожидаясь конца разбивки.
 */
fun paginateBook(
    chapters: List<ParsedBook.Chapter>,
    measurer: TextMeasurer,
    width: Int,
    height: Int,
    bodyStyle: TextStyle,
    headingSize: TextUnit,
    onProgress: ((List<ReaderPage>) -> Unit)? = null,
): List<ReaderPage> {
    if (width <= 0 || height <= 0) return emptyList()

    val pages = mutableListOf<ReaderPage>()
    val probeLineHeight = measurer
        .measure(AnnotatedString("Ag"), bodyStyle, constraints = Constraints(maxWidth = width))
        .size.height
        .coerceAtLeast(1)
    // +2 строки запаса: больше maxLines мы всё равно не отрисуем за страницу.
    val maxLinesGuess = (height / probeLineHeight) + 2
    // Окно измерения: с запасом покрывает страницу даже при очень длинных строках.
    val windowChars = (maxLinesGuess * 300).coerceAtLeast(MEASURE_WINDOW)

    chapters.forEachIndexed { chapterIndex, chapter ->
        val layout = layoutChapter(chapter)
        val text = layout.toAnnotatedString(headingSize)
        var start = 0
        while (start < text.length) {
            // Меряем не весь остаток главы, а окно: стоимость разметки не растёт с главой.
            val windowEnd = (start + windowChars).coerceAtMost(text.length)
            val remaining = text.subSequence(start, windowEnd)
            val measured = measurer.measure(
                text = remaining,
                style = bodyStyle,
                constraints = Constraints(maxWidth = width),
                maxLines = maxLinesGuess,
            )

            if (windowEnd == text.length && !measured.hasVisualOverflow && measured.size.height <= height) {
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

        // Иллюстрации: отдельная страница сразу после страницы с концом абзаца-якоря.
        chapter.images.sortedBy { it.afterParagraph }.forEach { image ->
            val offset = if (chapter.paragraphs.isEmpty() || image.afterParagraph <= 0) {
                0
            } else {
                val paragraph = (image.afterParagraph - 1).coerceAtMost(chapter.paragraphs.lastIndex)
                layout.paragraphStarts.getOrElse(paragraph) { 0 } + chapter.paragraphs[paragraph].length
            }
            var insertAt = pages.size
            for (index in pages.indices.reversed()) {
                val page = pages[index]
                if (page.chapterIndex != chapterIndex) break
                if (page.chapterOffset <= offset) {
                    insertAt = index + 1
                    break
                }
            }
            pages.add(insertAt, ReaderPage(chapterIndex, offset, AnnotatedString(""), image))
        }
        onProgress?.invoke(pages.toList())
    }
    return pages
}
