package com.reader.app.ui

import com.reader.app.parser.ParsedBook

/** Совпадение поиска: где находится и что показать в списке результатов. */
data class SearchMatch(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    /** Смещение совпадения внутри абзаца. */
    val matchStart: Int,
    val matchLength: Int,
    /** Короткий фрагмент абзаца вокруг совпадения. */
    val snippet: String,
)

const val DEFAULT_SEARCH_LIMIT = 300

/**
 * Ищет строку по всем абзацам книги без учёта регистра.
 * Возвращает каждое вхождение отдельным результатом, но не больше [limit].
 */
fun searchBook(book: ParsedBook, query: String, limit: Int = DEFAULT_SEARCH_LIMIT): List<SearchMatch> {
    val needle = query.trim()
    if (needle.isEmpty() || limit <= 0) return emptyList()

    val results = mutableListOf<SearchMatch>()
    outer@ for ((chapterIndex, chapter) in book.chapters.withIndex()) {
        for ((paragraphIndex, paragraph) in chapter.paragraphs.withIndex()) {
            if (paragraph.isBlank()) continue
            var index = paragraph.indexOf(needle, ignoreCase = true)
            while (index >= 0) {
                results += SearchMatch(
                    chapterIndex = chapterIndex,
                    paragraphIndex = paragraphIndex,
                    matchStart = index,
                    matchLength = needle.length,
                    snippet = snippetAround(paragraph, index, needle.length),
                )
                if (results.size >= limit) break@outer
                index = paragraph.indexOf(needle, index + needle.length.coerceAtLeast(1), ignoreCase = true)
            }
        }
    }
    return results
}

/** Все вхождения [query] в [text] без учёта регистра — для подсветки. */
fun highlightRanges(text: String, query: String): List<IntRange> {
    val needle = query.trim()
    if (needle.isEmpty() || text.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    var index = text.indexOf(needle, ignoreCase = true)
    while (index >= 0) {
        ranges += index until index + needle.length
        index = text.indexOf(needle, index + needle.length.coerceAtLeast(1), ignoreCase = true)
    }
    return ranges
}

private fun snippetAround(text: String, start: Int, length: Int, radius: Int = 42): String {
    val from = (start - radius).coerceAtLeast(0)
    val to = (start + length + radius).coerceAtMost(text.length)
    return buildString {
        if (from > 0) append('…')
        append(text, from, to)
        if (to < text.length) append('…')
    }
}
