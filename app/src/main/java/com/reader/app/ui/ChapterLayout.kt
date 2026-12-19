package com.reader.app.ui

import com.reader.app.parser.ParsedBook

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
    val starts = IntArray(chapter.paragraphs.size)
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
        starts[index] = builder.length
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
    return ChapterLayout(builder.toString(), titleLength, starts, headingRanges)
}

fun layoutBook(
    book: ParsedBook,
    indent: String = "",
    paragraphGap: Int = 1,
): List<ChapterLayout> = book.chapters.map { layoutChapter(it, indent, paragraphGap) }
