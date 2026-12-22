package com.reader.app.data

import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.withNoteDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsNotesTest {

    private val book = ParsedBook(
        title = "Книга",
        author = null,
        chapters = listOf(
            ParsedBook.Chapter(
                title = null,
                paragraphs = listOf("Текст с примечанием1 и продолжением."),
                noteLinks = listOf(NoteLink(0, 19, 20, "n1", "Текст примечания.")),
            ),
        ),
    )

    private fun collect(nav: TtsNavigator): List<TtsSegment> {
        val first = nav.startAt(BookPosition(0, 0)) ?: return emptyList()
        val result = mutableListOf(first)
        while (true) {
            val next = nav.next() ?: break
            result += next
        }
        return result
    }

    @Test
    fun `skip mode drops note markers and note text`() {
        val segments = collect(TtsNavigator(book, TtsNoteMode.Skip))
        assertTrue(segments.none { it.isNote })
        val spoken = segments.joinToString(" ") { prepareSpeechText(it.text) }
        assertFalse(spoken.contains("примечанием1"))
        assertTrue(spoken.contains("Текст с примечанием и продолжением."))
    }

    @Test
    fun `lower pitch mode adds note text as separate segment`() {
        val segments = collect(TtsNavigator(book, TtsNoteMode.LowerPitch))
        val note = segments.single { it.isNote }
        assertEquals("Текст примечания.", note.text)
        assertEquals(0, note.chapterIndex)
        assertEquals(0, note.paragraphIndex)
        val main = segments.filterNot { it.isNote }
        assertTrue(main.none { prepareSpeechText(it.text).contains("примечанием1") })
        assertTrue(segments.indexOf(note) > 0)
    }

    @Test
    fun `same voice mode adds note text as separate segment`() {
        val segments = collect(TtsNavigator(book, TtsNoteMode.SameVoice))
        assertEquals("Текст примечания.", segments.single { it.isNote }.text)
        val main = segments.filterNot { it.isNote }
        assertTrue(main.none { prepareSpeechText(it.text).contains("примечанием1") })
    }

    @Test
    fun `notes chapter is skipped and note numbers are not spoken`() {
        val withNotesChapter = ParsedBook(
            title = "Книга",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(
                    title = "Глава 1",
                    paragraphs = listOf("Обычный текст."),
                ),
                ParsedBook.Chapter(
                    title = "Примечания",
                    paragraphs = listOf("1", "Текст примечания.", "2", "Ещё примечание."),
                    headingParagraphs = listOf(0, 2),
                ),
            ),
        )
        val segments = collect(
            TtsNavigator(withNotesChapter, TtsNoteMode.SameVoice),
        )
        assertEquals(listOf("Обычный текст."), segments.map { it.text })
    }

    @Test
    fun `note text is inserted immediately after its marker`() {
        val segments = collect(TtsNavigator(book, TtsNoteMode.SameVoice))
        assertEquals(
            listOf("Текст с примечанием", "Текст примечания.", "и продолжением."),
            segments.map { it.text },
        )
        assertEquals(listOf(false, true, false), segments.map { it.isNote })
    }

    @Test
    fun `note label at the start of note text is not spoken`() {
        val withLabel = book.copy(
            chapters = listOf(
                book.chapters.single().let { chapter ->
                    chapter.copy(
                        noteLinks = listOf(
                            NoteLink(0, 19, 20, "n1", "[←2] можно перевести как «маги»."),
                        ),
                    )
                },
            ),
        )
        val note = collect(TtsNavigator(withLabel, TtsNoteMode.SameVoice)).single { it.isNote }
        assertEquals("можно перевести как «маги».", note.text)
    }

    @Test
    fun `hidden markers still keep note position for speech`() {
        val hidden = book.withNoteDisplay(NoteDisplay.Hidden)
        val segments = collect(TtsNavigator(hidden, TtsNoteMode.SameVoice))
        assertEquals(
            listOf("Текст с примечанием", "Текст примечания.", "и продолжением."),
            segments.map { it.text },
        )
    }

    @Test
    fun `lower pitch mode resolves text from map for external notes`() {
        val epubBook = ParsedBook(
            title = "Книга",
            author = null,
            chapters = listOf(
                ParsedBook.Chapter(
                    title = null,
                    paragraphs = listOf("Слово2 конец."),
                    noteLinks = listOf(NoteLink(0, 5, 6, "notes.xhtml#n2")),
                ),
            ),
        )
        val segments = collect(
            TtsNavigator(
                book = epubBook,
                noteMode = TtsNoteMode.LowerPitch,
                noteTexts = mapOf("notes.xhtml#n2" to "Внешнее примечание."),
            ),
        )
        assertEquals("Внешнее примечание.", segments.single { it.isNote }.text)
    }

    @Test
    fun `long note is split into several speech segments`() {
        val longNote = buildString {
            repeat(12) { append("Это довольно длинное предложение примечания номер $it. ") }
        }.trim()
        val withLongNote = book.copy(
            chapters = listOf(
                book.chapters.single().let { chapter ->
                    chapter.copy(
                        noteLinks = listOf(NoteLink(0, 19, 20, "n1", longNote)),
                    )
                },
            ),
        )
        val notes = collect(TtsNavigator(withLongNote, TtsNoteMode.SameVoice)).filter { it.isNote }
        assertTrue(notes.size > 1)
        assertTrue(notes.all { it.text.length <= 300 })
        assertEquals(longNote, notes.joinToString(" ") { it.text })
    }

    @Test
    fun `dictionary rows round trip through editor format`() {
        val rows = listOf("Витте" to "Виттэ", "замок" to "з+амок", "" to "ignore")
        val serialized = formatSpeechDictionaryRows(rows)
        assertEquals("Витте=Виттэ\nзамок=з+амок", serialized)
        assertEquals(
            listOf("Витте" to "Виттэ", "замок" to "з+амок"),
            parseSpeechDictionaryRows(serialized),
        )
    }
}
