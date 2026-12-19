package com.reader.app.parser

import com.reader.app.data.NoteDisplay

/**
 * Применяет выбранный вид маркеров примечаний к тексту книги.
 *
 * [NoteDisplay.Brackets] оборачивает маркер в квадратные скобки и расширяет
 * диапазон ссылки вместе с ними; [NoteDisplay.Hidden] убирает маркеры из текста
 * вместе со ссылками. [NoteDisplay.Superscript] текст не меняет — верхний индекс
 * рисуется стилем.
 */
fun ParsedBook.withNoteDisplay(display: NoteDisplay): ParsedBook {
    if (display == NoteDisplay.Superscript) return this
    return copy(
        chapters = chapters.map { chapter ->
            if (chapter.noteLinks.isEmpty()) {
                chapter
            } else {
                val paragraphs = chapter.paragraphs.toMutableList()
                val links = mutableListOf<NoteLink>()
                // С конца текста к началу: правка не сдвигает ещё не обработанные ссылки.
                val ordered = chapter.noteLinks.sortedWith(
                    compareByDescending<NoteLink> { it.paragraphIndex }.thenByDescending { it.start },
                )
                for (link in ordered) {
                    val paragraph = paragraphs.getOrNull(link.paragraphIndex) ?: continue
                    val start = link.start.coerceIn(0, paragraph.length)
                    val end = link.end.coerceIn(start, paragraph.length)
                    when (display) {
                        NoteDisplay.Brackets -> {
                            val marker = paragraph.substring(start, end)
                            paragraphs[link.paragraphIndex] = paragraph.replaceRange(start, end, "[$marker]")
                            links += link.copy(start = start, end = end + 2)
                        }

                        NoteDisplay.Hidden -> {
                            paragraphs[link.paragraphIndex] = paragraph.removeRange(start, end)
                        }

                        NoteDisplay.Superscript -> Unit
                    }
                }
                chapter.copy(
                    paragraphs = paragraphs,
                    noteLinks = links.sortedWith(compareBy({ it.paragraphIndex }, { it.start })),
                )
            }
        },
    )
}
