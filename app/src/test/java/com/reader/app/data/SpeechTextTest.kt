package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {

    @Test
    fun `years are read as ordinal with noun case`() {
        assertEquals(
            "В тысяча восемьсот шестьдесят девятом году вышла книга.",
            prepareSpeechText("В 1869 году вышла книга."),
        )
        assertEquals("тысяча восемьсот шестьдесят девятый год", prepareSpeechText("1869 год"))
        assertEquals("тысяча восемьсот шестьдесят девятого года", prepareSpeechText("1869 года"))
        assertEquals("к тысяча восемьсот шестьдесят девятому году", prepareSpeechText("к 1869 году"))
    }

    @Test
    fun `cardinal numbers agree with common nouns`() {
        assertEquals("две книги", prepareSpeechText("2 книги"))
        assertEquals("одна книга", prepareSpeechText("1 книга"))
        assertEquals("одно окно", prepareSpeechText("1 окно"))
        assertEquals("два стола", prepareSpeechText("2 стола"))
        assertEquals("двадцать одна книга", prepareSpeechText("21 книга"))
        assertEquals("пять книг", prepareSpeechText("5 книг"))
        assertEquals("тысяча", prepareSpeechText("1000"))
        assertEquals("две тысячи двадцать шесть", prepareSpeechText("2026"))
    }

    @Test
    fun `ordinal suffixes and roman numerals are expanded`() {
        assertEquals("второй этаж", prepareSpeechText("2-й этаж"))
        assertEquals("пятого мая", prepareSpeechText("5-го мая"))
        assertEquals("восьмидесятые годы", prepareSpeechText("80-е годы"))
        assertEquals("тысяча девятьсот девяностых годов", prepareSpeechText("1990-х годов"))
        assertEquals("девятнадцатый век", prepareSpeechText("XIX век"))
        assertEquals("в девятнадцатом веке", prepareSpeechText("в XIX веке"))
        assertEquals("глава вторая", prepareSpeechText("глава II"))
        assertEquals("Петр первый", prepareSpeechText("Петр I"))
        assertEquals("в девятнадцатом веке", prepareSpeechText("в XIX в."))
    }

    @Test
    fun `dates are spoken in genitive`() {
        assertEquals(
            "двенадцатого апреля тысяча восемьсот первого года",
            prepareSpeechText("12 апреля 1801 года"),
        )
    }

    @Test
    fun `abbreviations initials and symbols`() {
        assertEquals("то есть это так", prepareSpeechText("т.е. это так"))
        assertEquals("и так далее", prepareSpeechText("и т.д."))
        assertEquals("эл эн Толстой", prepareSpeechText("Л. Н. Толстой"))
        assertEquals("номер пять", prepareSpeechText("№ 5"))
        assertEquals("пятьдесят процентов", prepareSpeechText("50%"))
        assertEquals("два процента", prepareSpeechText("2%"))
        assertEquals("один процент", prepareSpeechText("1%"))
        assertEquals("одна целая пять десятых", prepareSpeechText("1,5"))
        assertEquals("две целых пять десятых", prepareSpeechText("2.5"))
        assertEquals("двадцать первый век", prepareSpeechText("21-й век"))
    }

    @Test
    fun `user dictionary replaces words and stress marks`() {
        assertEquals("Виттэ сказал.", prepareSpeechText("Витте сказал.", "Витте=Виттэ"))
        assertEquals("Виттэ сказал.", prepareSpeechText("витте сказал.", "витте=Виттэ"))
        assertEquals("з+амок стоит.", prepareSpeechText("Замок стоит.", "замок=з+амок"))
        assertEquals("з+амок стоит.", prepareSpeechText("Замок стоит.", "замок=за́мок"))
        assertEquals("з+амок", prepareSpeechText("з+амок"))
        assertEquals("замок", stripSpeechStressMarks("з+амок"))
        // Многословная фраза и удаление слова.
        assertEquals("Лев Николаевич Толстой", prepareSpeechText("Л. Н. Толстой", "Л. Н.=Лев Николаевич"))
        assertEquals("сказал", prepareSpeechText("Витте сказал", "Витте="))
    }

    @Test
    fun `latin and greek words are transliterated`() {
        val hello = prepareSpeechText("Hello world")
        assertFalse(hello.any { it in 'A'..'Z' || it in 'a'..'z' })
        assertTrue(hello.contains("хелло"))
        val french = prepareSpeechText("Soyez tranquille, Lise.")
        assertFalse(french.any { it in 'A'..'Z' || it in 'a'..'z' })
        assertTrue(french.contains("суайе"))
        assertEquals("а в", prepareSpeechText("α β"))
    }

    @Test
    fun `pure digits and symbols become speakable text`() {
        assertEquals("сто двадцать три", prepareSpeechText("123"))
        assertEquals("ноль ноль семь", prepareSpeechText("007"))
        assertEquals("параграф пять номер десять", prepareSpeechText("§ 5 № 10"))
        assertFalse(prepareSpeechText("50%").any { it.isDigit() })
    }

    @Test
    fun `speech chunks keep initials and abbreviations together`() {
        val text = "Л. Н. Толстой родился в 1828 году. Он сказал: «Привет!»"
        val chunks = splitSpeechChunks(text, maxChars = 300)
        assertEquals(1, chunks.size)
        assertEquals(text, chunks.single().text)
        val small = splitSpeechChunks("Он сказал: «Привет!» Потом ушёл.", maxChars = 20)
        assertTrue(small.isNotEmpty())
        assertTrue(small.none { it.text == "Он сказал:" || it.text == "Привет!" })
    }
}
