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

    @Test
    fun `regnal roman numerals agree with personal names`() {
        assertEquals("Николай второй сказал", prepareSpeechText("Николай II сказал"))
        assertEquals("к Николаю второму", prepareSpeechText("к Николаю II"))
        assertEquals("видел Николая второго", prepareSpeechText("видел Николая II"))
        assertEquals("с Николаем вторым", prepareSpeechText("с Николаем II"))
        assertEquals("при Николае втором", prepareSpeechText("при Николае II"))
        assertEquals("к Николаю второму", prepareSpeechText("к Николаю\u00A0II"))
        assertEquals("Екатерина вторая", prepareSpeechText("Екатерина II"))
        assertEquals("при Екатерине второй", prepareSpeechText("при Екатерине II"))
        assertEquals("Петра первого", prepareSpeechText("Петра I"))
        assertEquals("к Людовику четырнадцатому", prepareSpeechText("к Людовику XIV"))
        assertEquals("при Александре втором", prepareSpeechText("при Александре II"))
        assertEquals("о Карле пятом", prepareSpeechText("о Карле V"))
    }

    @Test
    fun `arabic regnal numerals after known names`() {
        assertEquals("к Николаю второму", prepareSpeechText("к Николаю 2"))
        assertEquals("Николай второй сказал", prepareSpeechText("Николай 2 сказал"))
        assertEquals("Иван пять лет", prepareSpeechText("Иван 5 лет"))
    }

    @Test
    fun `arabic ordinals after chapter and part keywords`() {
        assertEquals("глава пятая", prepareSpeechText("глава 5"))
        assertEquals("в главе пятой", prepareSpeechText("в главе 5"))
        assertEquals("из главы второй", prepareSpeechText("из главы 2"))
        assertEquals("к главе третьей", prepareSpeechText("к главе 3"))
        assertEquals("вижу главу вторую", prepareSpeechText("вижу главу 2"))
        assertEquals("том третий", prepareSpeechText("том 3"))
        assertEquals("в томе третьем", prepareSpeechText("в томе 3"))
        assertEquals("действие второе", prepareSpeechText("действие 2"))
        assertEquals("сцена четвёртая", prepareSpeechText("сцена 4"))
    }

    @Test
    fun `cardinal numerals decline after prepositions and with nouns`() {
        assertEquals("к пяти домам", prepareSpeechText("к 5 домам"))
        assertEquals("от пяти до десяти", prepareSpeechText("от 5 до 10"))
        assertEquals("около двадцати", prepareSpeechText("около 20"))
        assertEquals("с пятью книгами", prepareSpeechText("с 5 книгами"))
        assertEquals("с пяти книг", prepareSpeechText("с 5 книг"))
        assertEquals("о пяти домах", prepareSpeechText("о 5 домах"))
        assertEquals("в пяти домах", prepareSpeechText("в 5 домах"))
        assertEquals("за пять минут", prepareSpeechText("за 5 минут"))
        assertEquals("за пятью замками", prepareSpeechText("за 5 замками"))
        assertEquals("по пяти причинам", prepareSpeechText("по 5 причинам"))
        assertEquals("по пять книг", prepareSpeechText("по 5 книг"))
        assertEquals("к одной книге", prepareSpeechText("к 1 книге"))
        assertEquals("в одной книге", prepareSpeechText("в 1 книге"))
        assertEquals("в одной новой книге", prepareSpeechText("в 1 новой книге"))
        assertEquals("в двадцати одной главе", prepareSpeechText("в 21 главе"))
        assertEquals("в пятой главе", prepareSpeechText("в V главе"))
        assertEquals("во второй главе", prepareSpeechText("в II главе"))
        assertEquals("в одном доме", prepareSpeechText("в 1 доме"))
        assertEquals("к одному окну", prepareSpeechText("к 1 окну"))
        assertEquals("один дом", prepareSpeechText("1 дом"))
        assertEquals("один герой", prepareSpeechText("1 герой"))
        assertEquals("за один дом", prepareSpeechText("за 1 дом"))
        assertEquals("с одной книгой", prepareSpeechText("с 1 книгой"))
        assertEquals("в пятой главе", prepareSpeechText("в 5-й главе"))
        assertEquals("в пятом доме", prepareSpeechText("в 5-м доме"))
        assertEquals("с пятым домом", prepareSpeechText("с 5-м домом"))
        assertEquals("за пятый дом", prepareSpeechText("за 5-й дом"))
        assertEquals("видел одну книгу", prepareSpeechText("видел 1 книгу"))
        assertEquals("у одного человека", prepareSpeechText("у 1 человека"))
        assertEquals("видел двух человек", prepareSpeechText("видел 2 человек"))
        assertEquals("видел двух мальчиков", prepareSpeechText("видел 2 мальчиков"))
        assertEquals("через два часа", prepareSpeechText("через 2 часа"))
        assertEquals("к двум людям", prepareSpeechText("к 2 людям"))
        assertEquals("со ста", prepareSpeechText("с 100"))
        assertEquals("к двум тысячам", prepareSpeechText("к 2000"))
        assertEquals("о двух тысячах", prepareSpeechText("о 2000"))
    }

    @Test
    fun `percents and decimals decline in context`() {
        assertEquals("около пятидесяти процентов", prepareSpeechText("около 50%"))
        assertEquals("к пяти процентам", prepareSpeechText("к 5%"))
        assertEquals("с пятью процентами", prepareSpeechText("с 5%"))
        assertEquals("об одном проценте", prepareSpeechText("о 1%"))
        assertEquals("около одной целой пяти десятых", prepareSpeechText("около 1,5"))
        assertEquals("к одной целой пяти десятым", prepareSpeechText("к 1,5"))
        assertEquals("с одной целой пятью десятыми", prepareSpeechText("с 1,5"))
        assertEquals("к двум целым пяти десятым", prepareSpeechText("к 2,5"))
    }

    @Test
    fun `system speech preparation expands numerals without transliteration`() {
        assertEquals("к Николаю второму", prepareSystemSpeechText("к Николаю II"))
        assertEquals("в пяти домах", prepareSystemSpeechText("в 5 домах"))
        assertEquals("Hello world", prepareSystemSpeechText("Hello world"))
    }
}
