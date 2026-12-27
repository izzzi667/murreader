package com.reader.app.ui

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.reader.app.parser.ParagraphFormat
import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterLayoutTest {

    @Test
    fun `смещения абзацев без текста совпадают с разметкой главы`() {
        val chapter = ParsedBook.Chapter("Заголовок", listOf("Первый", "", "Третий"))
        for (indent in listOf("", "\u2003\u2003")) {
            for (gap in 0..2) {
                assertArrayEquals(
                    layoutChapter(chapter, indent, gap).paragraphStarts,
                    chapterParagraphStarts(chapter, indent, gap),
                )
            }
        }
    }

    @Test
    fun `глава с заголовком и пустым абзацем собирается как при отрисовке`() {
        val layout = layoutChapter(
            ParsedBook.Chapter("Заголовок", listOf("Первый", "", "Третий")),
        )
        assertEquals("Заголовок\n\nПервый\n\n\nТретий", layout.text)
        assertEquals(9, layout.titleLength)
        assertEquals(11, layout.paragraphStarts[0])
        assertEquals("Первый", layout.text.substring(layout.paragraphStarts[0]).take(6))
        assertEquals("Третий", layout.text.substring(layout.paragraphStarts[2]))
    }

    @Test
    fun `глава без заголовка начинается с первого абзаца`() {
        val layout = layoutChapter(ParsedBook.Chapter(null, listOf("Раз", "Два")))
        assertEquals("Раз\n\nДва", layout.text)
        assertEquals(0, layout.titleLength)
        assertEquals(0, layout.paragraphStarts[0])
        assertEquals(5, layout.paragraphStarts[1])
    }

    @Test
    fun `смещение переводится в номер абзаца`() {
        val layout = layoutChapter(ParsedBook.Chapter("T", listOf("aaa", "bbb", "ccc")))
        // "T\n\n" = 3, "aaa\n\n" = 8, "bbb\n\n" = 13
        assertEquals(0, layout.paragraphAt(3))
        assertEquals(0, layout.paragraphAt(7))
        assertEquals(1, layout.paragraphAt(8))
        assertEquals(1, layout.paragraphAt(12))
        assertEquals(2, layout.paragraphAt(13))
        assertEquals(2, layout.paragraphAt(1000))
    }

    @Test
    fun `жирный и курсив из форматов переносятся в размеченный текст`() {
        val paragraph = "Начало и конец"
        val chapter = ParsedBook.Chapter(
            title = "Глава",
            paragraphs = listOf(paragraph),
            paragraphFormats = listOf(
                ParagraphFormat(0, 0, 6, bold = true),
                ParagraphFormat(0, 9, 14, italic = true),
            ),
        )
        val layout = layoutChapter(chapter)
        val styled = layout.toAnnotatedString(20.sp, frontMatterSize = 15.sp)
        assertTrue(styled.paragraphStyles.any { it.item.textAlign == TextAlign.Center })
        val start = layout.paragraphStarts[0]
        assertTrue(
            styled.spanStyles.any {
                it.start == start && it.end == start + 6 && it.item.fontWeight == FontWeight.Bold
            },
        )
        assertTrue(
            styled.spanStyles.any {
                it.start == start + 9 && it.end == start + 14 && it.item.fontStyle == FontStyle.Italic
            },
        )
    }

    @Test
    fun `пустая глава даёт пустой текст`() {
        val layout = layoutChapter(ParsedBook.Chapter(null, emptyList()))
        assertEquals("", layout.text)
        assertEquals(0, layout.paragraphAt(5))
    }
}
