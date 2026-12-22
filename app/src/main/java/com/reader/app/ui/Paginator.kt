package com.reader.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    /** Последняя строка страницы обрывается переносом слова — нужен дефис. */
    val hyphenatedEnd: Boolean = false,
) {
    /** Текст для отображения: на переносе в конце страницы добавляет видимый дефис. */
    val displayContent: AnnotatedString
        get() = if (!hyphenatedEnd || content.isEmpty()) {
            content
        } else {
            buildAnnotatedString {
                append(content)
                append('-')
            }
        }
}

/** Разворот постраничного режима: одна страница или две колонки в альбомной ориентации. */
data class PageSpread(
    val pages: List<ReaderPage>,
    /** Индекс первой страницы разворота в общем списке страниц. */
    val startIndex: Int,
)

/**
 * Группирует страницы в развороты. При [columns] = 2 две текстовые страницы
 * встают рядом, а иллюстрация занимает отдельный разворот целиком.
 */
internal fun buildPageSpreads(pages: List<ReaderPage>, columns: Int): List<PageSpread> {
    if (columns <= 1) return pages.mapIndexed { index, page -> PageSpread(listOf(page), index) }
    val spreads = mutableListOf<PageSpread>()
    var index = 0
    while (index < pages.size) {
        val page = pages[index]
        if (page.image != null) {
            spreads += PageSpread(listOf(page), index)
            index++
        } else if (index + 1 < pages.size && pages[index + 1].image == null) {
            spreads += PageSpread(listOf(page, pages[index + 1]), index)
            index += 2
        } else {
            spreads += PageSpread(listOf(page), index)
            index++
        }
    }
    return spreads
}

/** Таблица «страница → разворот» для переходов по закладкам, цитатам и озвучке. */
internal fun pageToSpreadIndex(pages: List<ReaderPage>, spreads: List<PageSpread>): IntArray {
    val map = IntArray(pages.size) { -1 }
    spreads.forEachIndexed { spreadIndex, spread ->
        val end = minOf(spread.startIndex + spread.pages.size, pages.size)
        for (i in spread.startIndex until end) map[i] = spreadIndex
    }
    return map
}

/**
 * Разворот, в котором находится страница [pageIndex] при [columns] колонках.
 * Нужен после перевёрстки: [PagerState] листает развороты, а не страницы.
 */
internal fun spreadIndexForPage(pages: List<ReaderPage>, pageIndex: Int, columns: Int): Int {
    if (pages.isEmpty()) return 0
    val spreads = buildPageSpreads(pages, columns)
    val page = pageIndex.coerceIn(0, pages.lastIndex)
    return pageToSpreadIndex(pages, spreads).getOrElse(page) { 0 }.coerceAtLeast(0)
}

/** Размечает текст главы: заголовок жирным, крупнее и цветом главы, остальное — обычным стилем. */
fun ChapterLayout.toAnnotatedString(
    headingSize: TextUnit,
    headingColor: Color = Color.Unspecified,
    headingBackground: Color = Color.Unspecified,
): AnnotatedString = buildAnnotatedString {
    append(text)
    if (titleLength > 0) {
        addStyle(
            SpanStyle(
                fontWeight = FontWeight.Bold,
                fontSize = headingSize,
                color = headingColor,
                background = headingBackground,
            ),
            0,
            titleLength,
        )
        // Заголовок главы не растягивается по ширине вместе с основным текстом.
        addStyle(ParagraphStyle(textAlign = TextAlign.Start), 0, titleLength)
    }
    headingRanges.forEach { range ->
        val start = range.first.coerceIn(0, length)
        val end = (range.last + 1).coerceIn(start, length)
        if (end > start) {
            addStyle(
                SpanStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = headingSize,
                    color = headingColor,
                ),
                start,
                end,
            )
            addStyle(ParagraphStyle(textAlign = TextAlign.Start), start, end)
        }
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
 * Метрики строк главы после переноса по ширине страницы.
 *
 * Не зависят от высоты страницы: при показе/скрытии панелей меняется только
 * высота, поэтому строки можно не измерять заново, а лишь перерезать на страницы.
 */
class ChapterLineMetrics internal constructor(
    val lineStarts: IntArray,
    val lineEnds: IntArray,
    val lineTops: FloatArray,
    val lineBottoms: FloatArray,
) {
    val lineCount: Int get() = lineStarts.size
}

/** Измеряет главу и запоминает только границы строк — этого достаточно для нарезки. */
fun measureChapterLines(
    text: AnnotatedString,
    measurer: TextMeasurer,
    width: Int,
    bodyStyle: TextStyle,
): ChapterLineMetrics {
    val measured: TextLayoutResult = measurer.measure(
        text = text,
        style = bodyStyle,
        constraints = Constraints(maxWidth = width),
    )
    val count = measured.lineCount
    return ChapterLineMetrics(
        lineStarts = IntArray(count) { measured.getLineStart(it) },
        lineEnds = IntArray(count) { measured.getLineEnd(it) },
        lineTops = FloatArray(count) { measured.getLineTop(it) },
        lineBottoms = FloatArray(count) { measured.getLineBottom(it) },
    )
}

/** Кэш измеренных строк глав: переживает смену высоты страницы. */
class ChapterLineCache(private val size: Int) {
    private val entries = arrayOfNulls<ChapterLineMetrics>(size)
    private val mutex = Mutex()

    @Synchronized
    fun peek(index: Int): ChapterLineMetrics? = entries.getOrNull(index)

    @Synchronized
    fun isComplete(texts: List<AnnotatedString>): Boolean =
        entries.indices.all { entries[it] != null || texts.getOrNull(it).isNullOrEmpty() }

    @Synchronized
    private fun put(index: Int, metrics: ChapterLineMetrics) {
        entries[index] = metrics
    }

    /** Берёт готовые метрики главы или измеряет её (под замком, чтобы не мерить дважды). */
    suspend fun getOrMeasure(
        index: Int,
        measure: () -> ChapterLineMetrics,
    ): ChapterLineMetrics {
        peek(index)?.let { return it }
        return mutex.withLock {
            peek(index)?.let { return@withLock it }
            val value = measure()
            put(index, value)
            value
        }
    }
}

/** Индекс строки, с которой начинается позиция [offset] (ближайшая строка не правее). */
private fun lineAtOffset(metrics: ChapterLineMetrics, offset: Int): Int {
    if (metrics.lineCount == 0) return 0
    var lo = 0
    var hi = metrics.lineCount - 1
    var found = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (metrics.lineStarts[mid] <= offset) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return found
}

/** Перенос внутри слова на границе строк: в конце строки нужен дефис. */
private fun hyphenatedBreakAt(text: AnnotatedString, metrics: ChapterLineMetrics, line: Int): Boolean {
    if (line < 0 || line + 1 >= metrics.lineCount) return false
    val end = metrics.lineEnds[line]
    val nextStart = metrics.lineStarts[line + 1]
    if (end <= 0 || end >= text.length || nextStart != end) return false
    val last = text[end - 1]
    // После уже стоящего дефиса/мягкого переноса второй дефис не нужен.
    if (last == '-' || last == '\u00AD') return false
    return !last.isWhitespace() && !text[end].isWhitespace()
}

/**
 * Режет измеренные строки главы на страницы высотой [height].
 * Если задан [anchorOffset], страница с этой позицией начинается ровно с её начала:
 * так при смене высоты текст остаётся на том же месте.
 */
internal fun sliceChapterPages(
    chapterIndex: Int,
    text: AnnotatedString,
    metrics: ChapterLineMetrics,
    height: Int,
    anchorOffset: Int? = null,
    hyphenate: Boolean = false,
): List<ReaderPage> {
    if (height <= 0 || text.isEmpty() || metrics.lineCount == 0) return emptyList()
    val pages = mutableListOf<ReaderPage>()
    val anchorLine = anchorOffset?.let { lineAtOffset(metrics, it) } ?: -1

    var line = 0
    while (line < metrics.lineCount) {
        val pageTop = metrics.lineTops[line]
        var last = line
        while (last + 1 < metrics.lineCount &&
            metrics.lineBottoms[last + 1] - pageTop <= height
        ) {
            last++
        }
        // Якорь текущей страницы: не даём ему уехать внутрь следующей страницы.
        if (anchorLine in (line + 1)..last) {
            last = anchorLine - 1
        }
        val pageStart = metrics.lineStarts[line].coerceIn(0, text.length)
        val pageEnd = metrics.lineEnds[last].coerceIn(pageStart, text.length)
        val hyphenatedEnd = hyphenate && hyphenatedBreakAt(text, metrics, last)
        pages += ReaderPage(
            chapterIndex,
            pageStart,
            text.subSequence(pageStart, pageEnd),
            hyphenatedEnd = hyphenatedEnd,
        )

        line = last + 1
        // Не тащим пустые строки в начало следующей страницы.
        while (line < metrics.lineCount) {
            val from = metrics.lineStarts[line].coerceIn(0, text.length)
            val to = metrics.lineEnds[line].coerceIn(from, text.length)
            if (from == to || text.subSequence(from, to).isBlank()) line++ else break
        }
    }
    return pages
}

/**
 * Разбивает книгу на страницы по фактической вёрстке текста.
 *
 * Строки глав измеряются один раз на ширину/настройки ([measureChapterLines]) и
 * кэшируются в [lineCache]; от высоты зависит только нарезка строк на страницы.
 * Если задан [anchor] (глава и смещение в её тексте), страница с этим смещением
 * начинается ровно с него: при смене высоты текст на экране остаётся на месте.
 * При этом остальные страницы главы до якоря могут стать короче на одну страницу.
 *
 * [onProgress] вызывается по ходу работы с уже готовым префиксом страниц:
 * так большую книгу можно показывать, не дожидаясь конца разбивки.
 */
suspend fun paginateBook(
    chapters: List<ParsedBook.Chapter>,
    layouts: List<ChapterLayout>,
    chapterTexts: List<AnnotatedString>,
    height: Int,
    lineCache: ChapterLineCache,
    measureLines: (Int, AnnotatedString) -> ChapterLineMetrics,
    anchor: Pair<Int, Int>? = null,
    hyphenate: Boolean = false,
    onProgress: ((List<ReaderPage>) -> Unit)? = null,
): List<ReaderPage> {
    if (height <= 0) return emptyList()

    val pages = mutableListOf<ReaderPage>()

    chapters.forEachIndexed { chapterIndex, chapter ->
        val layout = layouts.getOrNull(chapterIndex)
        val text = chapterTexts.getOrNull(chapterIndex) ?: AnnotatedString("")

        if (text.isNotEmpty()) {
            val metrics = lineCache.getOrMeasure(chapterIndex) { measureLines(chapterIndex, text) }
            val chapterAnchor = anchor?.takeIf { it.first == chapterIndex }?.second
            pages += sliceChapterPages(chapterIndex, text, metrics, height, chapterAnchor, hyphenate)
        }

        // Иллюстрации: отдельная страница сразу после страницы с концом абзаца-якоря.
        chapter.images.sortedBy { it.afterParagraph }.forEach { image ->
            val offset = if (chapter.paragraphs.isEmpty() || image.afterParagraph <= 0) {
                0
            } else {
                val paragraph = (image.afterParagraph - 1).coerceAtMost(chapter.paragraphs.lastIndex)
                (layout?.paragraphStarts?.getOrElse(paragraph) { 0 } ?: 0) +
                    chapter.paragraphs[paragraph].length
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
