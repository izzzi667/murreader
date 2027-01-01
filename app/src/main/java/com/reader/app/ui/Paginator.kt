package com.reader.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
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
    /** Иллюстрации-оформление вверху страницы (например, заставка главы). */
    val headerImages: List<ChapterImage> = emptyList(),
    /** Иллюстрации-оформление внизу страницы (концовка главы, мелкие заставки). */
    val footerImages: List<ChapterImage> = emptyList(),
) {
    /** Текст для отображения: на переносе в конце страницы добавляет видимый дефис. */
    val displayContent: AnnotatedString
        get() = if (!hyphenatedEnd || content.isEmpty()) {
            // Завершающий перевод строки создаёт лишнюю пустую строку в Text.
            if (content.text.endsWith('\n')) content.subSequence(0, content.length - 1) else content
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

/** Размечает текст главы: заголовки и подзаголовки по центру, остальное — обычным стилем. */
fun ChapterLayout.toAnnotatedString(
    headingSize: TextUnit,
    headingColor: Color = Color.Unspecified,
    headingBackground: Color = Color.Unspecified,
    frontMatterSize: TextUnit = headingSize,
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
        addStyle(ParagraphStyle(textAlign = TextAlign.Center), 0, titleLength)
    }
    frontMatterRanges.forEach { range ->
        val start = range.first.coerceIn(0, length)
        val end = (range.last + 1).coerceIn(start, length)
        if (end > start) {
            addStyle(SpanStyle(fontSize = frontMatterSize), start, end)
            addStyle(ParagraphStyle(textAlign = TextAlign.Center), start, end)
        }
    }
    formats.forEach { format ->
        val start = format.start.coerceIn(0, length)
        val end = format.end.coerceIn(start, length)
        if (end > start) {
            addStyle(
                SpanStyle(
                    fontWeight = if (format.bold) FontWeight.Bold else null,
                    fontStyle = if (format.italic) FontStyle.Italic else null,
                ),
                start,
                end,
            )
        }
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
            addStyle(ParagraphStyle(textAlign = TextAlign.Center), start, end)
        }
    }
}

/** Текст одного абзаца (или названия главы для [TITLE_PARAGRAPH_INDEX]) с его inline-стилями. */
fun ParsedBook.Chapter.annotatedParagraph(
    paragraphIndex: Int,
    text: String? = null,
): AnnotatedString {
    val value = text ?: if (paragraphIndex == TITLE_PARAGRAPH_INDEX) {
        title.orEmpty()
    } else {
        paragraphs.getOrNull(paragraphIndex).orEmpty()
    }
    if (paragraphIndex == TITLE_PARAGRAPH_INDEX) return AnnotatedString(value)
    val formats = paragraphFormats.filter { it.paragraphIndex == paragraphIndex }
    if (formats.isEmpty()) return AnnotatedString(value)
    return buildAnnotatedString {
        append(value)
        formats.forEach { format ->
            val start = format.start.coerceIn(0, length)
            val end = format.end.coerceIn(start, length)
            if (end > start) {
                addStyle(
                    SpanStyle(
                        fontWeight = if (format.bold) FontWeight.Bold else null,
                        fontStyle = if (format.italic) FontStyle.Italic else null,
                    ),
                    start,
                    end,
                )
            }
        }
    }
}

/** Текст абзаца главы с учётом особого индекса названия. */
fun ParsedBook.Chapter.paragraphTextAt(paragraphIndex: Int): String? =
    if (paragraphIndex == TITLE_PARAGRAPH_INDEX) {
        title?.takeIf { it.isNotEmpty() }
    } else {
        paragraphs.getOrNull(paragraphIndex)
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

/** Иллюстрация, встроенная в текстовую страницу (оформление главы/концовка). */
internal data class PageAttachment(
    val offset: Int,
    val image: ChapterImage,
    val heightPx: Int,
    val header: Boolean,
)

/**
 * Режет измеренные строки главы на страницы высотой [height].
 * Если задан [anchorOffset], страница с этой позицией начинается ровно с её начала:
 * так при смене высоты текст остаётся на том же месте.
 *
 * [attachments] — иллюстрации-оформление: они прикрепляются к странице, где
 * заканчивается их абзац-якорь, и их высота вычитается из текста страницы.
 */
internal fun sliceChapterPages(
    chapterIndex: Int,
    text: AnnotatedString,
    metrics: ChapterLineMetrics,
    height: Int,
    anchorOffset: Int? = null,
    hyphenate: Boolean = false,
    attachments: List<PageAttachment> = emptyList(),
    measurePageHeight: ((ReaderPage) -> Int)? = null,
): List<ReaderPage> {
    if (height <= 0 || text.isEmpty() || metrics.lineCount == 0) return emptyList()
    val pages = mutableListOf<ReaderPage>()
    val sortedAttachments = attachments.sortedBy { it.offset }
    var attachmentCursor = 0
    val anchorLine = anchorOffset?.let { lineAtOffset(metrics, it) } ?: -1

    fun attachmentsUpTo(pageStart: Int, endOffset: Int): List<PageAttachment> {
        val list = mutableListOf<PageAttachment>()
        var cursor = attachmentCursor
        while (cursor < sortedAttachments.size) {
            val attachment = sortedAttachments[cursor]
            if (attachment.offset <= endOffset || attachment.offset <= pageStart) {
                list += attachment
                cursor++
            } else {
                break
            }
        }
        return list
    }

    var line = 0
    while (line < metrics.lineCount) {
        val pageTop = metrics.lineTops[line]
        val pageStartOffset = metrics.lineStarts[line].coerceIn(0, text.length)
        var acceptedLast = line
        var acceptedAttachments = attachmentsUpTo(
            pageStartOffset,
            metrics.lineEnds[line].coerceIn(0, text.length),
        )
        var candidate = line + 1
        while (candidate < metrics.lineCount) {
            val candidateEnd = metrics.lineEnds[candidate].coerceIn(0, text.length)
            val included = attachmentsUpTo(pageStartOffset, candidateEnd)
            val reserve = included.sumOf { it.heightPx }
            if (metrics.lineBottoms[candidate] - pageTop + reserve <= height) {
                acceptedLast = candidate
                acceptedAttachments = included
                candidate++
            } else {
                break
            }
        }
        // Якорь текущей страницы: не даём ему уехать внутрь следующей страницы.
        if (anchorLine in (line + 1)..acceptedLast) {
            acceptedLast = anchorLine - 1
            val endOffset = metrics.lineEnds[acceptedLast].coerceIn(0, text.length)
            acceptedAttachments = attachmentsUpTo(pageStartOffset, endOffset)
        }
        val pageStart = metrics.lineStarts[line].coerceIn(0, text.length)
        // При повторной вёрстке фрагмента меняются переносы и высота строк.
        // Проверяем именно текст страницы, включая добавленный в конце дефис.
        while (true) {
            val pageEnd = metrics.lineEnds[acceptedLast].coerceIn(pageStart, text.length)
            val page = ReaderPage(
                chapterIndex = chapterIndex,
                chapterOffset = pageStart,
                content = text.subSequence(pageStart, pageEnd),
                hyphenatedEnd = hyphenate && hyphenatedBreakAt(text, metrics, acceptedLast),
                headerImages = acceptedAttachments.filter { it.header }.map { it.image },
                footerImages = acceptedAttachments.filterNot { it.header }.map { it.image },
            )
            val available = height - acceptedAttachments.sumOf { it.heightPx }
            if (acceptedLast == line || measurePageHeight == null || measurePageHeight(page) <= available) {
                pages += page
                attachmentCursor += acceptedAttachments.size
                break
            }
            acceptedLast--
            acceptedAttachments = attachmentsUpTo(pageStartOffset, metrics.lineEnds[acceptedLast])
        }

        line = acceptedLast + 1
        // Не тащим пустые строки в начало следующей страницы.
        while (line < metrics.lineCount) {
            val from = metrics.lineStarts[line].coerceIn(0, text.length)
            val to = metrics.lineEnds[line].coerceIn(from, text.length)
            if (from == to || text.subSequence(from, to).isBlank()) line++ else break
        }
    }
    // Если последняя иллюстрация оказалась уже за последней строкой — не теряем её.
    if (attachmentCursor < sortedAttachments.size && pages.isNotEmpty()) {
        val rest = sortedAttachments.subList(attachmentCursor, sortedAttachments.size).map { it.image }
        val last = pages.removeAt(pages.lastIndex)
        pages += ReaderPage(
            chapterIndex = last.chapterIndex,
            chapterOffset = last.chapterOffset,
            content = last.content,
            image = last.image,
            hyphenatedEnd = last.hyphenatedEnd,
            headerImages = last.headerImages,
            footerImages = last.footerImages + rest,
        )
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
 * [imageHeightPx] возвращает высоту показа иллюстрации на странице (без отступа);
 * такие картинки встраиваются в страницу с текстом, а не занимают отдельный лист.
 * Если текста у главы нет, иллюстрации остаются отдельными страницами.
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
    imageHeightPx: (ChapterImage) -> Int = { 0 },
    imageSpacingPx: Int = 0,
    measurePageHeight: ((ReaderPage) -> Int)? = null,
    onProgress: ((List<ReaderPage>) -> Unit)? = null,
): List<ReaderPage> {
    if (height <= 0) return emptyList()

    val pages = mutableListOf<ReaderPage>()

    chapters.forEachIndexed { chapterIndex, chapter ->
        val layout = layouts.getOrNull(chapterIndex)
        val text = chapterTexts.getOrNull(chapterIndex) ?: AnnotatedString("")
        val hasText = !chapter.title.isNullOrBlank() || chapter.paragraphs.any { it.isNotBlank() }

        if (hasText && text.isNotEmpty()) {
            val metrics = lineCache.getOrMeasure(chapterIndex) { measureLines(chapterIndex, text) }
            val chapterAnchor = anchor?.takeIf { it.first == chapterIndex }?.second
            val attachments = chapter.images.map { image ->
                val offset = if (chapter.paragraphs.isEmpty() || image.afterParagraph <= 0) {
                    0
                } else {
                    val paragraph = (image.afterParagraph - 1).coerceAtMost(chapter.paragraphs.lastIndex)
                    (layout?.paragraphStarts?.getOrElse(paragraph) { 0 } ?: 0) +
                        chapter.paragraphs[paragraph].length
                }
                PageAttachment(
                    offset = offset.coerceIn(0, text.length),
                    image = image,
                    heightPx = imageHeightPx(image).let { h ->
                        if (h > 0) h + imageSpacingPx else 0
                    },
                    header = offset <= 0,
                )
            }
            pages += sliceChapterPages(
                chapterIndex = chapterIndex,
                text = text,
                metrics = metrics,
                height = height,
                anchorOffset = chapterAnchor,
                hyphenate = hyphenate,
                attachments = attachments,
                measurePageHeight = measurePageHeight,
            )
        } else {
            // Глава без текста (только картинки/пустые строки) — отдельные страницы иллюстраций.
            chapter.images.sortedBy { it.afterParagraph }.forEach { image ->
                val offset = if (chapter.paragraphs.isEmpty() || image.afterParagraph <= 0) {
                    0
                } else {
                    val paragraph = (image.afterParagraph - 1).coerceAtMost(chapter.paragraphs.lastIndex)
                    (layout?.paragraphStarts?.getOrElse(paragraph) { 0 } ?: 0) +
                        chapter.paragraphs[paragraph].length
                }
                pages.add(ReaderPage(chapterIndex, offset, AnnotatedString(""), image))
            }
        }
        onProgress?.invoke(pages.toList())
    }
    return pages
}
