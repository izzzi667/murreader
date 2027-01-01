package com.reader.app.data

import com.reader.app.parser.ParsedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Логика RSVP: слова, ORP, паузы и восстановление позиции. */
class RsvpTest {

    private fun book(vararg paragraphs: String): ParsedBook = ParsedBook(
        title = "Книга",
        author = "Автор",
        chapters = listOf(
            ParsedBook.Chapter(title = "Глава", paragraphs = paragraphs.toList()),
        ),
    )

    @Test
    fun `ORP по длине слова`() {
        val orp = DefaultOrpStrategy
        assertEquals(0, orp.orpIndex("Я"))
        assertEquals(0, orp.orpIndex("он"))
        assertEquals(1, orp.orpIndex("дом"))
        assertEquals(1, orp.orpIndex("книга"))
        assertEquals(2, orp.orpIndex("чтение"))
        assertEquals(2, orp.orpIndex("читатель"))
        assertEquals(3, orp.orpIndex("путешествие"))
        assertEquals(4, orp.orpIndex("достопримечательность"))
        assertEquals(4, orp.orpIndex("переосвидетельствование"))
    }

    @Test
    fun `ORP считается по буквам и цифрам, игнорируя пунктуацию`() {
        val orp = DefaultOrpStrategy
        // Букв 6 («Привет»), значит третья буква — «и» на индексе 4 (с учётом «— »).
        assertEquals(4, orp.orpIndex("— Привет,"))
        assertEquals(2, orp.orpIndex("«дом»"))
        assertEquals(0, orp.orpIndex("C++"))
        // Спецсимволы без букв не ломают выбор.
        assertEquals(0, orp.orpIndex("***"))
    }

    @Test
    fun `токенизация сохраняет пунктуацию и кириллицу с латиницей`() {
        val tokens = tokenizeRsvpParagraph("— Привет, мир! Hello, world…")
        assertEquals(
            listOf("— Привет,", "мир!", "Hello,", "world…"),
            tokens.map { it.text },
        )
        // Смещение указывает на начало самого слова, а не тире.
        assertEquals(2, tokens[0].offset)
        assertEquals(10, tokens[1].offset)
        assertEquals(15, tokens[2].offset)
        assertEquals(22, tokens[3].offset)
    }

    @Test
    fun `пустые абзацы и абзацы из знаков не дают лишних слов`() {
        assertTrue(tokenizeRsvpParagraph("   \n\t ").isEmpty())
        val tokens = tokenizeRsvpParagraph("***")
        assertEquals(1, tokens.size)
        assertEquals("***", tokens.single().text)
    }

    @Test
    fun `знаки пауз в конце слова`() {
        assertEquals(RsvpPauseKind.Comma, rsvpPauseKind("слово,"))
        assertEquals(RsvpPauseKind.Period, rsvpPauseKind("слово."))
        assertEquals(RsvpPauseKind.Period, rsvpPauseKind("слово…"))
        assertEquals(RsvpPauseKind.Semicolon, rsvpPauseKind("слово;"))
        assertEquals(RsvpPauseKind.Colon, rsvpPauseKind("слово:"))
        assertEquals(RsvpPauseKind.Question, rsvpPauseKind("слово?"))
        assertEquals(RsvpPauseKind.Exclamation, rsvpPauseKind("слово!"))
        assertEquals(RsvpPauseKind.Comma, rsvpPauseKind("слово,»"))
        assertEquals(RsvpPauseKind.None, rsvpPauseKind("слово"))
        assertEquals(RsvpPauseKind.Exclamation, rsvpPauseKind("слово?!"))
    }

    @Test
    fun `сборка слов проставляет позиции и конец абзаца`() {
        val words = RsvpText.words(book("Первое слово.", "Второй абзац!"))
        assertEquals(listOf("Первое", "слово.", "Второй", "абзац!"), words.map { it.text })
        assertEquals(BookPosition(0, 0, 0), words[0].position)
        assertEquals(BookPosition(0, 0, 7), words[1].position)
        assertEquals(BookPosition(0, 1, 0), words[2].position)
        assertFalse(words[0].paragraphEnd)
        assertTrue(words[1].paragraphEnd)
        assertTrue(words[3].paragraphEnd)
        assertEquals(RsvpPauseKind.Period, words[1].pause)
        assertEquals(RsvpPauseKind.Exclamation, words[3].pause)
    }

    @Test
    fun `длительность слова складывает базу, знак и абзац`() {
        val words = RsvpText.words(book("Раз, два.", "Три"))
        val settings = ReaderSettings(
            rsvpWpm = 300, // база 200 мс
            rsvpCommaPauseMs = 100,
            rsvpPeriodPauseMs = 300,
            rsvpParagraphPauseMs = 400,
        )
        assertEquals(300L, rsvpWordDurationMs(words[0], settings))
        // «два.» — конец первого абзаца: точка 300 + абзац 400.
        assertEquals(900L, rsvpWordDurationMs(words[1], settings))
        // Скорость меняется без перезапуска: 1000 WPM — база 60 мс.
        assertEquals(
            60L,
            rsvpWordDurationMs(
                words[2],
                ReaderSettings(rsvpWpm = 1000, rsvpParagraphPauseMs = 0),
            ),
        )
    }

    @Test
    fun `быстрая скорость не даёт нулевой задержки`() {
        val rounded = ReaderSettings(rsvpWpm = 1000, rsvpParagraphPauseMs = 0)
        val word = RsvpText.words(book("слово")).single()
        assertTrue(rsvpWordDurationMs(word, rounded) >= 16L)
    }

    @Test
    fun `восстановление индекса по позиции книги`() {
        val words = RsvpText.words(book("Первое слово.", "Второй абзац!"))
        assertEquals(0, rsvpWordIndexForPosition(words, BookPosition(0, 0, 0)))
        assertEquals(1, rsvpWordIndexForPosition(words, BookPosition(0, 0, 8)))
        assertEquals(1, rsvpWordIndexForPosition(words, BookPosition(0, 0, 12)))
        assertEquals(2, rsvpWordIndexForPosition(words, BookPosition(0, 1, 0)))
        assertEquals(3, rsvpWordIndexForPosition(words, BookPosition(0, 1, 50)))
        // Позиция в несуществующей главе не выходит за пределы списка.
        assertEquals(0, rsvpWordIndexForPosition(words, BookPosition(5, 0, 0)))
    }

    @Test
    fun `позиция слова переводится в координаты постраничного режима`() {
        val words = RsvpText.words(book("Первое слово.", "Второй абзац!"))
        // Заголовок «Глава» + пустая строка = 7; «Первое слово.» (13) + разделитель (2) = 22.
        val starts = listOf(intArrayOf(7, 22))
        assertEquals(BookPosition(0, 0, 7), words[0].chapterPosition(starts))
        assertEquals(BookPosition(0, 0, 14), words[1].chapterPosition(starts))
        assertEquals(BookPosition(0, 1, 22), words[2].chapterPosition(starts))
        assertEquals(BookPosition(0, 1, 29), words[3].chapterPosition(starts))
        // Восстановление после постраничного режима попадает в то же слово.
        assertEquals(0, rsvpWordIndexForPosition(words, BookPosition(0, 0, 7), starts))
        assertEquals(1, rsvpWordIndexForPosition(words, BookPosition(0, 0, 14), starts))
        assertEquals(2, rsvpWordIndexForPosition(words, BookPosition(0, 1, 22), starts))
        assertEquals(3, rsvpWordIndexForPosition(words, BookPosition(0, 1, 29), starts))
    }

    @Test
    fun `доля прогресса и перемотка взаимно обратны`() {
        assertEquals(0f, rsvpFraction(0, 5))
        assertEquals(1f, rsvpFraction(4, 5))
        assertEquals(0, rsvpIndexForFraction(0f, 5))
        assertEquals(4, rsvpIndexForFraction(1f, 5))
        assertEquals(2, rsvpIndexForFraction(0.5f, 5))
        assertEquals(0f, rsvpFraction(0, 1))
        assertEquals(0, rsvpIndexForFraction(0.9f, 1))
    }
}
