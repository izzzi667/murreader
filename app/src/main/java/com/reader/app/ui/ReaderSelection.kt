package com.reader.app.ui

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import com.reader.app.data.BookPosition
import com.reader.app.parser.ParsedBook
import kotlin.math.max
import kotlin.math.min

/** Выделение текста в книге: начало включительно, конец — нет. */
data class ReaderSelection(
    val start: BookPosition,
    val end: BookPosition,
)

internal fun compareBookPositions(a: BookPosition, b: BookPosition): Int {
    if (a.chapterIndex != b.chapterIndex) return a.chapterIndex.compareTo(b.chapterIndex)
    if (a.paragraphIndex != b.paragraphIndex) return a.paragraphIndex.compareTo(b.paragraphIndex)
    return a.offset.compareTo(b.offset)
}

internal fun compareParagraphs(a: BookPosition, b: BookPosition): Int {
    if (a.chapterIndex != b.chapterIndex) return a.chapterIndex.compareTo(b.chapterIndex)
    return a.paragraphIndex.compareTo(b.paragraphIndex)
}

internal fun normalizeSelection(a: BookPosition, b: BookPosition): ReaderSelection =
    if (compareBookPositions(a, b) <= 0) ReaderSelection(a, b) else ReaderSelection(b, a)

/** Пересечение выделения с одним абзацем в виде локального диапазона символов. */
internal fun ReaderSelection.localRange(chapterIndex: Int, paragraphIndex: Int, length: Int): IntRange? {
    val paragraphStart = BookPosition(chapterIndex, paragraphIndex, 0)
    val paragraphEnd = BookPosition(chapterIndex, paragraphIndex, length)
    if (compareBookPositions(end, paragraphStart) <= 0) return null
    if (compareBookPositions(start, paragraphEnd) >= 0) return null
    val from = if (compareParagraphs(start, paragraphStart) == 0) {
        start.offset.coerceIn(0, length)
    } else {
        0
    }
    val to = if (compareParagraphs(end, paragraphEnd) == 0) {
        end.offset.coerceIn(0, length)
    } else {
        length
    }
    return if (from < to) from until to else null
}

/** Смещение позиции в объединённом тексте главы (как в [ChapterLayout]). */
internal fun chapterTextOffset(position: BookPosition, layout: ChapterLayout): Int {
    if (position.paragraphIndex == TITLE_PARAGRAPH_INDEX && layout.titleLength > 0) {
        return position.offset.coerceIn(0, layout.titleLength)
    }
    val paragraphStart = layout.paragraphStarts.getOrNull(position.paragraphIndex) ?: 0
    return paragraphStart + position.offset.coerceAtLeast(0)
}

/** Позиция в книге по смещению в тексте главы. */
internal fun chapterOffsetToPosition(
    chapterIndex: Int,
    layout: ChapterLayout,
    paragraphs: List<String>,
    offset: Int,
): BookPosition {
    val clamped = offset.coerceIn(0, layout.text.length)
    if (layout.titleLength > 0) {
        val firstParagraphStart = layout.paragraphStarts.firstOrNull() ?: layout.text.length
        if (clamped < firstParagraphStart) {
            return BookPosition(
                chapterIndex,
                TITLE_PARAGRAPH_INDEX,
                clamped.coerceIn(0, layout.titleLength),
            )
        }
    }
    val paragraph = layout.paragraphAt(clamped)
    val start = layout.paragraphStarts.getOrNull(paragraph) ?: 0
    val length = paragraphs.getOrNull(paragraph)?.length ?: 0
    return BookPosition(chapterIndex, paragraph, (clamped - start).coerceIn(0, length))
}

/** Пересечение выделения со страницей по смещениям в тексте главы. */
internal fun ReaderSelection.localRangeOnPage(
    chapterIndex: Int,
    pageChapterOffset: Int,
    pageLength: Int,
    layout: ChapterLayout,
    paragraphs: List<String>,
): IntRange? {
    if (pageLength <= 0) return null
    val pageStart = chapterOffsetToPosition(chapterIndex, layout, paragraphs, pageChapterOffset)
    val pageEnd = chapterOffsetToPosition(chapterIndex, layout, paragraphs, pageChapterOffset + pageLength)
    if (compareBookPositions(end, pageStart) <= 0) return null
    if (compareBookPositions(start, pageEnd) >= 0) return null
    val from = if (start.chapterIndex == chapterIndex) {
        (chapterTextOffset(start, layout) - pageChapterOffset).coerceIn(0, pageLength)
    } else if (compareBookPositions(start, pageStart) < 0) {
        0
    } else {
        pageLength
    }
    val to = if (end.chapterIndex == chapterIndex) {
        (chapterTextOffset(end, layout) - pageChapterOffset).coerceIn(0, pageLength)
    } else if (compareBookPositions(end, pageEnd) > 0) {
        pageLength
    } else {
        0
    }
    return if (from < to) from until to else null
}

/** Текст выделения по абзацам книги; абзацы разделяются пустой строкой. */
internal fun ParsedBook.selectionText(selection: ReaderSelection): String {
    val builder = StringBuilder()
    val firstChapter = selection.start.chapterIndex.coerceAtLeast(0)
    val lastChapter = selection.end.chapterIndex.coerceAtMost(chapters.lastIndex)
    if (chapterRangeInvalid(chapters.size, firstChapter, lastChapter)) return ""
    for (chapterIndex in firstChapter..lastChapter) {
        val chapter = chapters.getOrNull(chapterIndex) ?: continue
        chapterParagraphEntries(chapter).forEach { (paragraphIndex, paragraph) ->
            val range = selection.localRange(chapterIndex, paragraphIndex, paragraph.length) ?: return@forEach
            val part = paragraph.substring(range.first, range.last + 1)
            if (part.isNotEmpty()) {
                if (builder.isNotEmpty()) builder.append("\n\n")
                builder.append(part)
            }
        }
    }
    return builder.toString()
}

private fun chapterParagraphEntries(chapter: ParsedBook.Chapter): List<Pair<Int, String>> {
    val entries = ArrayList<Pair<Int, String>>(chapter.paragraphs.size + 1)
    val title = chapter.title
    if (!title.isNullOrEmpty()) entries += TITLE_PARAGRAPH_INDEX to title
    chapter.paragraphs.forEachIndexed { index, paragraph -> entries += index to paragraph }
    return entries
}

private fun chapterRangeInvalid(size: Int, first: Int, last: Int): Boolean =
    size == 0 || first > last || first >= size || last < 0

/**
 * Готовит цитату из выделения: убирает пустые края по пробелам и возвращает
 * скорректированные границы вместе с текстом. Если текста нет — null.
 */
internal fun ParsedBook.trimmedQuote(selection: ReaderSelection): Pair<ReaderSelection, String>? {
    data class Part(
        val chapter: Int,
        val paragraph: Int,
        val paragraphText: String,
        var start: Int,
        var endExclusive: Int,
    )

    val parts = mutableListOf<Part>()
    val firstChapter = selection.start.chapterIndex.coerceAtLeast(0)
    val lastChapter = selection.end.chapterIndex.coerceAtMost(chapters.lastIndex)
    if (chapterRangeInvalid(chapters.size, firstChapter, lastChapter)) return null
    for (chapterIndex in firstChapter..lastChapter) {
        val chapter = chapters.getOrNull(chapterIndex) ?: continue
        chapterParagraphEntries(chapter).forEach { (paragraphIndex, paragraph) ->
            val range = selection.localRange(chapterIndex, paragraphIndex, paragraph.length) ?: return@forEach
            parts += Part(chapterIndex, paragraphIndex, paragraph, range.first, range.last + 1)
        }
    }
    if (parts.isEmpty()) return null

    // Убираем пробельные края, сдвигая границы выделения.
    while (parts.isNotEmpty()) {
        val first = parts.first()
        val text = first.paragraphText.substring(first.start, first.endExclusive)
        val change = text.indexOfFirst { !it.isWhitespace() }
        if (change >= 0) {
            if (change > 0) first.start += change
            break
        }
        parts.removeAt(0)
    }
    while (parts.isNotEmpty()) {
        val last = parts.last()
        val text = last.paragraphText.substring(last.start, last.endExclusive)
        val lastNonSpace = text.indexOfLast { !it.isWhitespace() }
        if (lastNonSpace >= 0) {
            last.endExclusive = last.start + lastNonSpace + 1
            break
        }
        parts.removeAt(parts.lastIndex)
    }
    if (parts.isEmpty()) return null

    val resultText = parts.joinToString("\n\n") {
        it.paragraphText.substring(it.start, it.endExclusive)
    }
    val startPart = parts.first()
    val endPart = parts.last()
    val startPos = BookPosition(startPart.chapter, startPart.paragraph, startPart.start)
    val endPos = BookPosition(endPart.chapter, endPart.paragraph, endPart.endExclusive)
    return normalizeSelection(startPos, endPos) to resultText
}

/** Привязка выделяемого текста к общему координатору выделения читалки. */
internal data class ReaderTextSelectionBinding(
    val registry: SelectionRegistry,
    val key: Any,
    val rangeStart: BookPosition,
    val rangeEnd: BookPosition,
    val toPosition: (Int) -> BookPosition,
    val toLocalOffset: (BookPosition) -> Int?,
)

/** Кэш геометрии и раскладки выделяемых текстов для жестов и ручек выделения. */
internal class SelectionRegistry {

    data class Entry(
        val key: Any,
        val bounds: Rect,
        val layout: TextLayoutResult,
        val length: Int,
        val rangeStart: BookPosition,
        val rangeEnd: BookPosition,
        val toPosition: (Int) -> BookPosition,
        val toLocalOffset: (BookPosition) -> Int?,
    )

    private val entries = mutableStateMapOf<Any, Entry>()
    private val version = mutableIntStateOf(0)

    fun put(entry: Entry) {
        entries[entry.key] = entry
        version.intValue++
    }

    fun remove(key: Any) {
        entries.remove(key)
        version.intValue++
    }

    fun snapshot(): List<Entry> = entries.values.toList()

    private fun distance(rect: Rect, point: Offset): Float {
        val dx = when {
            point.x < rect.left -> rect.left - point.x
            point.x > rect.right -> point.x - rect.right
            else -> 0f
        }
        val dy = when {
            point.y < rect.top -> rect.top - point.y
            point.y > rect.bottom -> point.y - rect.bottom
            else -> 0f
        }
        return dx * dx + dy * dy
    }

    /** Ближайший к точке на экране текстовый блок: позволяет тянуть выделение через абзацы. */
    fun locate(point: Offset): Entry? =
        entries.values
            .filter { it.bounds.width > 0f && it.bounds.height > 0f }
            .minWithOrNull(
                compareBy<Entry> { distance(it.bounds, point) }
                    .thenBy { it.bounds.top }
                    .thenBy { it.bounds.left },
            )

    private fun localIn(entry: Entry, point: Offset): Offset = Offset(
        (point.x - entry.bounds.left).coerceIn(0f, entry.bounds.width),
        (point.y - entry.bounds.top).coerceIn(0f, entry.bounds.height),
    )

    fun positionAt(point: Offset): BookPosition? {
        val entry = locate(point) ?: return null
        val local = localIn(entry, point)
        val offset = entry.layout.getOffsetForPosition(local).coerceIn(0, entry.length)
        return entry.toPosition(offset)
    }

    private fun entryRange(entry: Entry, selection: ReaderSelection): IntRange? {
        if (compareBookPositions(selection.end, entry.rangeStart) <= 0) return null
        if (compareBookPositions(selection.start, entry.rangeEnd) >= 0) return null
        val from = entry.toLocalOffset(selection.start)?.coerceIn(0, entry.length) ?: 0
        val to = entry.toLocalOffset(selection.end)?.coerceIn(0, entry.length) ?: entry.length
        return if (from < to) from until to else null
    }

    private fun anchorsIn(entry: Entry, range: IntRange): Pair<Offset, Offset> {
        val first = range.first.coerceIn(0, entry.length - 1)
        val last = range.last.coerceIn(0, entry.length - 1)
        val startBox = entry.layout.getBoundingBox(first)
        val endBox = entry.layout.getBoundingBox(last)
        val origin = entry.bounds.topLeft
        return Offset(origin.x + startBox.left, origin.y + startBox.bottom) to
            Offset(origin.x + endBox.right, origin.y + endBox.bottom)
    }

    /** Точки крепления ручек начала и конца выделения в координатах корня. */
    fun handleAnchors(selection: ReaderSelection): Pair<Offset?, Offset?> {
        version.intValue
        var startAnchor: Offset? = null
        var endAnchor: Offset? = null
        // Порядок обхода должен быть книжным, а не зависеть от порядка вставки в карту.
        val list = entries.values.sortedWith(
            compareBy<Entry> { it.rangeStart.chapterIndex }
                .thenBy { it.rangeStart.paragraphIndex }
                .thenBy { it.rangeStart.offset }
                .thenBy { it.bounds.top }
                .thenBy { it.bounds.left },
        )
        val startEntry = list.firstOrNull { entryRange(it, selection) != null && it.toLocalOffset(selection.start) != null }
            ?: list.firstOrNull { entryRange(it, selection) != null && compareBookPositions(it.rangeStart, selection.start) <= 0 }
        val endEntry = list.firstOrNull { entryRange(it, selection) != null && it.toLocalOffset(selection.end) != null }
            ?: list.firstOrNull { entryRange(it, selection) != null && compareBookPositions(it.rangeEnd, selection.end) >= 0 }
        startEntry?.let { entry ->
            val range = entryRange(entry, selection) ?: return@let
            startAnchor = anchorsIn(entry, range).first
        }
        endEntry?.let { entry ->
            val range = entryRange(entry, selection) ?: return@let
            endAnchor = anchorsIn(entry, range).second
        }
        return startAnchor to endAnchor
    }

    /** Общая рамка выделения на видимых блоках для выбора места панели действий. */
    fun selectionBounds(selection: ReaderSelection): Rect? {
        version.intValue
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        entries.values.toList().forEach { entry ->
            val range = entryRange(entry, selection) ?: return@forEach
            val (start, end) = anchorsIn(entry, range)
            left = min(left, min(start.x, end.x))
            top = min(top, min(start.y, end.y))
            right = max(right, max(start.x, end.x))
            bottom = max(bottom, max(start.y, end.y))
        }
        if (left > right || top > bottom) return null
        return Rect(left, top, right, bottom)
    }
}
