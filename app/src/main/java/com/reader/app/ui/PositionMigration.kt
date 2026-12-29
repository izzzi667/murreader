package com.reader.app.ui

import com.reader.app.data.BookFormat
import com.reader.app.data.BookPosition
import com.reader.app.data.ReaderSettings
import com.reader.app.parser.ParsedBook

/**
 * Переводит старую позицию TXT (одна глава, paragraphIndex по всей книге)
 * в новую разбивку на главы. Для остальных форматов и уже новых позиций
 * возвращает позицию без изменений.
 */
fun ParsedBook.migrateLegacyReadPosition(
    position: BookPosition,
    format: BookFormat,
    settings: ReaderSettings = ReaderSettings(),
): BookPosition {
    if (format != BookFormat.TXT || chapters.size <= 1) return position
    if (position.chapterIndex != 0) return position
    val firstChapterSize = chapters.first().paragraphs.size
    // Старая позиция в пределах первой главы имеет те же координаты и в новой.
    if (position.paragraphIndex < firstChapterSize) return position

    var remaining = position.paragraphIndex
    var targetChapter = -1
    var targetParagraph = 0
    chapters.forEachIndexed { index, chapter ->
        if (targetChapter < 0) {
            if (remaining < chapter.paragraphs.size) {
                targetChapter = index
                targetParagraph = remaining
            } else {
                remaining -= chapter.paragraphs.size
            }
        }
    }
    if (targetChapter < 0) {
        // Позиция за концом книги: прижимаем к последнему непустому абзацу.
        val lastChapter = chapters.indexOfLast { it.paragraphs.isNotEmpty() }
        if (lastChapter < 0) return BookPosition(0, 0, 0)
        return BookPosition(lastChapter, chapters[lastChapter].paragraphs.lastIndex, 0)
    }

    val indent = if (settings.firstLineIndent) "\u2003\u2003" else ""
    val oldChapter = ParsedBook.Chapter(
        title = null,
        paragraphs = chapters.flatMap { it.paragraphs },
    )
    val oldStarts = chapterParagraphStarts(oldChapter, indent, settings.paragraphGap)
    val newStarts = chapterParagraphStarts(chapters[targetChapter], indent, settings.paragraphGap)
    val newOffset = if (position.offset > 0 && position.paragraphIndex in oldStarts.indices) {
        val withinParagraph = (position.offset - oldStarts[position.paragraphIndex]).coerceAtLeast(0)
        newStarts.getOrElse(targetParagraph) { 0 } + withinParagraph
    } else {
        0
    }
    return BookPosition(targetChapter, targetParagraph, newOffset)
}

/** Нормализует позицию, прочитанную из DataStore, прогресса KOSync/Drive или заметок. */
fun normalizeReadPosition(
    position: BookPosition,
    parsed: ParsedBook,
    format: BookFormat,
    settings: ReaderSettings = ReaderSettings(),
): BookPosition = parsed.migrateLegacyReadPosition(position, format, settings)
