package com.reader.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook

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

/** Копия строки со стилем ссылки на [ranges] — примечания в тексте. */
fun AnnotatedString.withLinks(
    ranges: List<Pair<IntRange, NoteLink>>,
    color: Color,
    superscript: Boolean = false,
): AnnotatedString {
    if (ranges.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withLinks)
        for ((range, link) in ranges) {
            val start = range.first.coerceIn(0, length)
            val end = (range.last + 1).coerceIn(start, length)
            if (start < end) {
                addStyle(SpanStyle(color = color), start, end)
                // Скобки не подчёркиваем: линия сливается с их штрихами и выглядит
                // криво. Подчёркивание (и верхний индекс) получает только сам маркер,
                // а тап ловит аннотация на всём диапазоне.
                var markerStart = start
                var markerEnd = end
                if (end - start >= 3 && this@withLinks[start] == '[' && this@withLinks[end - 1] == ']') {
                    markerStart += 1
                    markerEnd -= 1
                }
                addStyle(
                    SpanStyle(
                        color = color,
                        textDecoration = TextDecoration.Underline,
                        baselineShift = if (superscript) BaselineShift.Superscript else null,
                    ),
                    markerStart,
                    markerEnd,
                )
                // Цель примечания живёт в самой разметке текста: тап по подчёркнутому
                // маркеру всегда попадёт в то, что нарисовано, без сверки по смещениям.
                addStringAnnotation(NOTE_ANNOTATION_TAG, encodeNote(link), start, end)
            }
        }
    }
}

/** Тег StringAnnotation с данными примечания (см. [encodeNote]). */
const val NOTE_ANNOTATION_TAG = "note"

/** Кодирует примечание в строку аннотации: цель и готовый текст (если уже извлечён). */
fun encodeNote(link: NoteLink): String = link.target + NOTE_FIELD_SEPARATOR + (link.noteText ?: "")

/** Разбирает [encodeNote]: цель и текст примечания (может быть пустым). */
fun decodeNote(value: String): Pair<String, String> =
    value.substringBefore(NOTE_FIELD_SEPARATOR) to value.substringAfter(NOTE_FIELD_SEPARATOR)

private const val NOTE_FIELD_SEPARATOR = "\u0001"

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
    indent: String = "",
    paragraphGap: Int = 1,
    onProgress: ((List<ReaderPage>) -> Unit)? = null,
): List<ReaderPage> {
    if (width <= 0 || height <= 0) return emptyList()

    val pages = mutableListOf<ReaderPage>()

    chapters.forEachIndexed { chapterIndex, chapter ->
        val layout = layoutChapter(chapter, indent, paragraphGap)
        val text = layout.toAnnotatedString(headingSize)

        if (text.isNotEmpty()) {
            // Одна раскладка на главу: страницы нарезаются по готовым строкам,
            // поэтому нет повторных измерений остатка текста на каждую страницу.
            val measured = measurer.measure(
                text = text,
                style = bodyStyle,
                constraints = Constraints(maxWidth = width),
            )
            var line = 0
            while (line < measured.lineCount) {
                val pageTop = measured.getLineTop(line)
                var last = line
                while (last + 1 < measured.lineCount &&
                    measured.getLineBottom(last + 1) - pageTop <= height
                ) {
                    last++
                }
                val pageStart = measured.getLineStart(line)
                val pageEnd = measured.getLineEnd(last)
                pages += ReaderPage(chapterIndex, pageStart, text.subSequence(pageStart, pageEnd))

                line = last + 1
                // Не тащим пустые строки в начало следующей страницы.
                while (line < measured.lineCount) {
                    val from = measured.getLineStart(line)
                    val to = measured.getLineEnd(line)
                    if (from < to && text.subSequence(from, to).isBlank()) line++ else break
                }
            }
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
