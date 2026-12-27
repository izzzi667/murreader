package com.reader.app.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ParsedBook
import kotlin.math.min

/** Индекс виртуального абзаца с названием главы для выделения, цитат и перевода. */
const val TITLE_PARAGRAPH_INDEX = -1

/** Вертикальный отступ вокруг иллюстрации, встроенной в текстовую страницу. */
val AttachedImageSpacing: Dp = 12.dp

/** Нижняя граница доли высоты страницы, которую может занять встроенная иллюстрация. */
private const val ATTACHED_IMAGE_MAX_FRACTION = 0.35f

/** Максимальная высота иллюстрации на странице: чтобы под ней осталось место для текста. */
fun attachedImageMaxHeight(pageHeight: Dp): Dp =
    (pageHeight.value * ATTACHED_IMAGE_MAX_FRACTION).coerceAtMost(360f).dp

/**
 * Размер показа иллюстрации: не растягиваем маленькие картинки выше их
 * собственных пикселей (в dp) и вписываем большие в доступную область.
 */
fun ChapterImage.displaySizeDp(maxWidth: Dp, maxHeight: Dp): DpSize {
    if (maxWidth.value <= 0f || maxHeight.value <= 0f) return DpSize(0.dp, 0.dp)
    val naturalWidth = width.coerceAtLeast(1).toFloat()
    val naturalHeight = height.coerceAtLeast(1).toFloat()
    val scale = min(1f, min(maxWidth.value / naturalWidth, maxHeight.value / naturalHeight))
    return DpSize((naturalWidth * scale).dp, (naturalHeight * scale).dp)
}

/** Перенос inline-форматирования абзаца в координаты объединённого текста главы. */
data class LayoutFormat(
    val start: Int,
    val end: Int,
    val bold: Boolean,
    val italic: Boolean,
)

/** Абзац (или заголовок главы с индексом [TITLE_PARAGRAPH_INDEX]) в координатах [ChapterLayout]. */
data class ParagraphSpan(
    val index: Int,
    val start: Int,
    val end: Int,
    val text: String,
) {
    val endExclusive: Int get() = end
}

/**
 * Глава, собранная в одну строку: так её измеряет пагинатор и по ней же
 * ищется место абзаца или цитаты в страницах.
 *
 * [paragraphStarts] — смещение начала каждого абзаца в [text].
 */
class ChapterLayout(
    val text: String,
    val titleLength: Int,
    val paragraphStarts: IntArray,
    /** Диапазоны абзацев-подзаголовков (h1–h6, subtitle) в [text]. */
    val headingRanges: List<IntRange> = emptyList(),
    /** Жирный/курсив внутри абзацев в координатах [text]. */
    val formats: List<LayoutFormat> = emptyList(),
    /** Диапазоны титульного блока книги (<body><title>) в координатах [text]. */
    val frontMatterRanges: List<IntRange> = emptyList(),
) {
    /** Номер абзаца, в который попадает смещение [offset] (для позиции по выделению). */
    fun paragraphAt(offset: Int): Int {
        var index = 0
        for (i in paragraphStarts.indices) {
            if (paragraphStarts[i] <= offset) index = i else break
        }
        return index
    }
}

/**
 * Смещения начал абзацев в тексте главы, совпадающие с [layoutChapter],
 * но без сбора самого текста: нужны RSVP, чтобы переводить слова в общие
 * координаты позиции книги (как у постраничного режима).
 */
fun chapterParagraphStarts(
    chapter: ParsedBook.Chapter,
    indent: String = "",
    paragraphGap: Int = 1,
): IntArray {
    val starts = IntArray(chapter.paragraphs.size)
    var offset = 0
    chapter.title?.let { offset += it.length + 2 }
    val separatorLength = 1 + paragraphGap.coerceIn(0, 2)
    chapter.paragraphs.forEachIndexed { index, paragraph ->
        if (paragraph.isNotBlank() && indent.isNotEmpty()) offset += indent.length
        starts[index] = offset
        if (paragraph.isBlank()) {
            offset += 1
        } else {
            offset += paragraph.length
            if (index != chapter.paragraphs.lastIndex) offset += separatorLength
        }
    }
    return starts
}

/** Смещения абзацев всех глав книги (см. [chapterParagraphStarts]). */
fun bookParagraphStarts(
    book: ParsedBook,
    indent: String = "",
    paragraphGap: Int = 1,
): List<IntArray> = book.chapters.map { chapterParagraphStarts(it, indent, paragraphGap) }

/**
 * Раскладывает главу в строку ровно так, как она рисуется читалкой:
 * заголовок, пустая строка, абзацы через пустую строку.
 *
 * [indent] добавляется перед каждым абзацем (красная строка), но в
 * [paragraphStarts] попадает уже позиция после него — смещения внутри
 * абзацев не меняются. [paragraphGap] задаёт число пустых строк между абзацами.
 */
fun layoutChapter(
    chapter: ParsedBook.Chapter,
    indent: String = "",
    paragraphGap: Int = 1,
): ChapterLayout {
    val builder = StringBuilder()
    val starts = chapterParagraphStarts(chapter, indent, paragraphGap)
    val headingRanges = mutableListOf<IntRange>()
    val headingSet = chapter.headingParagraphs.toSet()
    var titleLength = 0

    chapter.title?.let { title ->
        builder.append(title).append("\n\n")
        titleLength = title.length
    }
    val separator = "\n".repeat(1 + paragraphGap.coerceIn(0, 2))
    chapter.paragraphs.forEachIndexed { index, paragraph ->
        if (paragraph.isNotBlank() && indent.isNotEmpty()) builder.append(indent)
        if (paragraph.isBlank()) {
            builder.append("\n")
        } else {
            val start = builder.length
            builder.append(paragraph)
            if (index in headingSet) {
                headingRanges += start until start + paragraph.length
            }
            if (index != chapter.paragraphs.lastIndex) builder.append(separator)
        }
    }
    val layoutFormats = chapter.paragraphFormats.mapNotNull { format ->
        val paragraphIndex = format.paragraphIndex
        if (paragraphIndex !in chapter.paragraphs.indices) return@mapNotNull null
        val paragraphStart = starts[paragraphIndex]
        val length = chapter.paragraphs[paragraphIndex].length
        val from = format.start.coerceIn(0, length)
        val to = format.end.coerceIn(from, length)
        if (from >= to) null else LayoutFormat(
            start = paragraphStart + from,
            end = paragraphStart + to,
            bold = format.bold,
            italic = format.italic,
        )
    }
    val frontMatterRanges = chapter.frontMatterParagraphs.mapNotNull { paragraphIndex ->
        if (paragraphIndex !in chapter.paragraphs.indices) return@mapNotNull null
        val start = starts[paragraphIndex]
        val end = start + chapter.paragraphs[paragraphIndex].length
        if (end > start) start until end else null
    }
    return ChapterLayout(
        text = builder.toString(),
        titleLength = titleLength,
        paragraphStarts = starts,
        headingRanges = headingRanges,
        formats = layoutFormats,
        frontMatterRanges = frontMatterRanges,
    )
}

/** Абзацы главы в порядке текста, включая название главы как [TITLE_PARAGRAPH_INDEX]. */
fun ChapterLayout.paragraphSpans(chapter: ParsedBook.Chapter): List<ParagraphSpan> {
    val spans = ArrayList<ParagraphSpan>(chapter.paragraphs.size + 1)
    val title = chapter.title
    if (title != null && titleLength > 0) {
        spans += ParagraphSpan(TITLE_PARAGRAPH_INDEX, 0, titleLength, title)
    }
    chapter.paragraphs.forEachIndexed { index, paragraph ->
        val start = paragraphStarts.getOrElse(index) { 0 }
        spans += ParagraphSpan(index, start, start + paragraph.length, paragraph)
    }
    return spans
}

fun layoutBook(
    book: ParsedBook,
    indent: String = "",
    paragraphGap: Int = 1,
): List<ChapterLayout> = book.chapters.map { layoutChapter(it, indent, paragraphGap) }
