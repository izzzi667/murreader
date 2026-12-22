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
                // По порядку от начала абзаца: правка текста сдвигает только то,
                // что правее, и этот сдвиг учитывает [shift].
                val ordered = chapter.noteLinks.sortedWith(
                    compareBy<NoteLink> { it.paragraphIndex }.thenBy { it.start },
                )
                var shift = 0
                var shiftParagraph = -1
                for (link in ordered) {
                    if (link.paragraphIndex != shiftParagraph) {
                        shift = 0
                        shiftParagraph = link.paragraphIndex
                    }
                    val paragraph = paragraphs.getOrNull(link.paragraphIndex) ?: continue
                    val start = (link.start + shift).coerceIn(0, paragraph.length)
                    val end = (link.end + shift).coerceIn(start, paragraph.length)
                    when (display) {
                        NoteDisplay.Brackets -> {
                            val marker = paragraph.substring(start, end)
                            paragraphs[link.paragraphIndex] = paragraph.replaceRange(start, end, "[$marker]")
                            links += link.copy(start = start, end = end + 2)
                            shift += 2
                        }

                        NoteDisplay.Hidden -> {
                            paragraphs[link.paragraphIndex] = paragraph.removeRange(start, end)
                            // Ссылка остаётся пустой в месте маркера: по ней озвучка
                            // понимает, где вставить текст сноски, хотя маркер скрыт.
                            links += link.copy(start = start, end = start)
                            shift -= end - start
                        }

                        NoteDisplay.Superscript -> Unit
                    }
                }
                chapter.copy(paragraphs = paragraphs, noteLinks = links)
            }
        },
    )
}
