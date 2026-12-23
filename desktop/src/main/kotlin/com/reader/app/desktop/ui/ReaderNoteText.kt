package com.reader.app.desktop.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import com.reader.app.data.NoteDisplay
import com.reader.app.parser.ParsedBook
import com.reader.app.ui.ChapterLayout

/** Цвет маркеров и ссылок примечаний: одинаковый в отрисовке и в измерении строк. */
internal val NoteLinkColor = Color(0xFF7C6BD6)

/**
 * Добавляет к тексту главы тот же стиль ссылок на примечания, который
 * [PageText] применяет при отрисовке страницы.
 *
 * Верхний индекс меняет высоту строки, поэтому измерять главу для разбивки
 * нужно уже со стилями ссылок: иначе на страницах с примечаниями текст
 * вылезает за нижнее поле и обрезается.
 */
internal fun AnnotatedString.withNoteLinkStyles(
    chapter: ParsedBook.Chapter?,
    layout: ChapterLayout?,
    display: NoteDisplay,
): AnnotatedString {
    if (chapter == null || layout == null || chapter.noteLinks.isEmpty() || display == NoteDisplay.Hidden) {
        return this
    }
    val superscript = display == NoteDisplay.Superscript
    return buildAnnotatedString {
        append(this@withNoteLinkStyles)
        chapter.noteLinks.forEach { link ->
            val paragraphStart = layout.paragraphStarts.getOrNull(link.paragraphIndex) ?: return@forEach
            val start = (paragraphStart + link.start).coerceIn(0, length)
            val end = (paragraphStart + link.end).coerceIn(start, length)
            if (end > start) {
                addStyle(
                    SpanStyle(
                        color = NoteLinkColor,
                        baselineShift = if (superscript) BaselineShift.Superscript else null,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.Medium,
                    ),
                    start,
                    end,
                )
            }
        }
    }
}
