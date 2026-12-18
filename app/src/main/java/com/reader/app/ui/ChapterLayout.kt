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
 */
fun layoutChapter(chapter: ParsedBook.Chapter): ChapterLayout {
    val builder = StringBuilder()
    val starts = IntArray(chapter.paragraphs.size)
    var titleLength = 0

    chapter.title?.let { title ->
        builder.append(title).append("\n\n")
        titleLength = title.length
    }
    chapter.paragraphs.forEachIndexed { index, paragraph ->
        starts[index] = builder.length
        if (paragraph.isBlank()) {
            builder.append("\n")
        } else {
            builder.append(paragraph)
            if (index != chapter.paragraphs.lastIndex) builder.append("\n\n")
        }
    }
    return ChapterLayout(builder.toString(), titleLength, starts)
}

fun layoutBook(book: ParsedBook): List<ChapterLayout> = book.chapters.map { layoutChapter(it) }
