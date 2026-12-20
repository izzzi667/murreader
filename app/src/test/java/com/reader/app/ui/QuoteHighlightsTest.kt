package com.reader.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import com.reader.app.data.BookPosition
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Границы и подсветка цитат в тексте. */
class QuoteHighlightsTest {

    private fun quote(
        text: String,
        start: Int = -1,
        end: Int = -1,
        colors: List<QuoteColor> = listOf(QuoteColor.Yellow),
    ) = Quote(
        id = "q",
        position = BookPosition(0, 0),
        text = text,
        colors = colors,
        start = start,
        end = end,
    )

    @Test
    fun `границы берутся из смещений, если текст совпадает`() {
        val paragraph = "До цитаты, сама цитата и после."
        val start = paragraph.indexOf("сама цитата")
        val range = quote("сама цитата", start, start + "сама цитата".length)
            .resolveRange(paragraph)
        assertEquals(start until start + "сама цитата".length, range)
    }

    @Test
    fun `если смещения устарели, цитата ищется по тексту`() {
        val paragraph = "Текст с примечанием[1] и продолжением."
        val found = quote("примечанием[1]", start = 0, end = 5).resolveRange(paragraph)
        val expected = paragraph.indexOf("примечанием[1]")
        assertEquals(expected until expected + "примечанием[1]".length, found)
    }

    @Test
    fun `если текст не найден, остаются сохранённые смещения`() {
        val paragraph = "Совсем другой абзац."
        assertEquals(2 until 7, quote("исчезло", start = 2, end = 7).resolveRange(paragraph))
    }

    @Test
    fun `цитата без границ и без совпадения не подсвечивается`() {
        assertNull(quote("нет такого").resolveRange("Абзац."))
    }

    @Test
    fun `пересекающиеся цитаты дают смешанный цвет на общем отрезке`() {
        val text = AnnotatedString("0123456789")
        val yellow = Color(0xFFF2C94C)
        val blue = Color(0xFF56CCF2)
        val highlights = listOf(
            QuoteHighlight(0..5, listOf(QuoteColor.Yellow)),
            QuoteHighlight(3..9, listOf(QuoteColor.Blue)),
        )
        val result = text.withQuoteHighlights(highlights, colorOf = { if (it == QuoteColor.Yellow) yellow else blue })

        val styles = result.spanStyles
        assertEquals(3, styles.size)
        assertEquals(0 to 3, styles[0].start to styles[0].end)
        assertEquals(3 to 6, styles[1].start to styles[1].end)
        assertEquals(6 to 10, styles[2].start to styles[2].end)
        assertEquals(yellow.copy(alpha = 0.26f), styles[0].item.background)
        assertEquals(blendColors(listOf(yellow, blue)).copy(alpha = 0.26f), styles[1].item.background)
        assertEquals(blue.copy(alpha = 0.26f), styles[2].item.background)
    }

    @Test
    fun `старая цитата не подсвечивается в чужом абзаце`() {
        val quote = quote("цитата", start = 2, end = 8)
        assertEquals(2 until 8, quote.rangeInParagraph(0, 0, "xxцитата"))
        assertNull(quote.rangeInParagraph(0, 1, "другой длинный абзац книги"))
        assertNull(quote.rangeInParagraph(1, 0, "xxцитата"))
    }

    @Test
    fun `цитата на несколько абзацев подсвечивается в каждом абзаце`() {
        val quote = Quote(
            id = "multi",
            position = BookPosition(0, 0),
            text = "Начало\n\nСередина\n\nКонец",
            colors = listOf(QuoteColor.Green),
            start = 2,
            end = 2,
            endPosition = BookPosition(0, 2, 5),
        )
        assertEquals(2 until 8, quote.rangeInParagraph(0, 0, "xxНачало"))
        assertEquals(0 until 8, quote.rangeInParagraph(0, 1, "Середина"))
        assertEquals(0 until 5, quote.rangeInParagraph(0, 2, "Конецxx"))
        assertNull(quote.rangeInParagraph(0, 3, "Дальше"))
    }

    @Test
    fun `одна цитата с несколькими цветами смешивает их на всём диапазоне`() {
        val text = AnnotatedString("абвгде")
        val colors = listOf(QuoteColor.Yellow, QuoteColor.Green)
        val result = text.withQuoteHighlights(
            listOf(QuoteHighlight(1..4, colors)),
            colorOf = { if (it == QuoteColor.Yellow) Color.Red else Color.Blue },
        )
        val style = result.spanStyles.single()
        assertEquals(1 to 5, style.start to style.end)
        assertEquals(blendColors(listOf(Color.Red, Color.Blue)).copy(alpha = 0.26f), style.item.background)
        assertTrue(result.text == "абвгде")
    }
}
