package com.reader.app.parser

import com.reader.app.data.BookFormat
import com.reader.app.data.NoteDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Примечания в тексте: ссылки из FB2/EPUB и ленивое получение их текста. */
class NotesTest {

    private val fb2 = """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
  <body>
    <section>
      <title><p>Глава</p></title>
      <p>Текст с примечанием<a l:href="#n1">1</a> и продолжением.</p>
      <p>Обычный абзац.</p>
    </section>
  </body>
  <body name="notes">
    <section id="n1">
      <title><p>1</p></title>
      <p>Текст примечания.</p>
    </section>
  </body>
</FictionBook>"""

    @Test
    fun `fb2 достаёт ссылку и текст примечания`() {
        val file = File.createTempFile("notes", ".fb2")
        file.writeText(fb2)
        val book = Fb2Parser.parse(file)

        // Тело примечаний не становится главой.
        assertEquals(1, book.chapters.size)
        val chapter = book.chapters.single()
        val link = chapter.noteLinks.single()
        assertEquals(0, link.paragraphIndex)
        assertEquals("1", chapter.paragraphs[0].substring(link.start, link.end))
        assertEquals("Текст примечания.", link.noteText)
        file.delete()
    }

    @Test
    fun `fb2 без тела примечаний оставляет ссылку без текста`() {
        val file = File.createTempFile("notes", ".fb2")
        file.writeText(fb2.replace(Regex("(?s)<body name=\"notes\">.*?</body>"), ""))
        val book = Fb2Parser.parse(file)
        assertTrue(book.chapters.single().noteLinks.isEmpty())
        file.delete()
    }

    @Test
    fun `epub достаёт ссылку и текст примечания по требованию`() {
        val file = File.createTempFile("notes", ".epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            entry(
                "META-INF/container.xml",
                """<?xml version="1.0"?>
                <container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">
                  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>""",
            )
            entry(
                "OEBPS/content.opf",
                """<?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Сноски</dc:title></metadata>
                  <manifest>
                    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="notes" href="notes.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine><itemref idref="ch1"/></spine>
                </package>""",
            )
            entry(
                "OEBPS/ch1.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><body>
                <p>Текст со сноской<a href="notes.xhtml#n1">1</a>.</p>
                </body></html>""",
            )
            entry(
                "OEBPS/notes.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><body>
                <p id="n1">Примечание из EPUB.</p>
                </body></html>""",
            )
        }

        val book = EpubParser.parse(file)
        val link = book.chapters.single().noteLinks.single()
        assertEquals("OEBPS/notes.xhtml#n1", link.target)
        assertEquals("1", book.chapters.single().paragraphs[0].substring(link.start, link.end))
        assertNull(link.noteText)
        assertEquals(
            "Примечание из EPUB.",
            BookNotes.load(file, BookFormat.EPUB, link.target),
        )
        assertNull(BookNotes.load(file, BookFormat.EPUB, "OEBPS/notes.xhtml#missing"))
        file.delete()
    }

    @Test
    fun `epub Война и мир - все сноски указывают на маркер и находятся`() {
        val file = com.reader.app.ui.sampleFile("voina-i-mir.epub")
        org.junit.Assume.assumeTrue("Нет файла samples/voina-i-mir.epub", file.exists())
        val book = EpubParser.parse(file)

        val links = book.chapters.flatMap { chapter ->
            chapter.noteLinks.map { link ->
                val marker = chapter.paragraphs.getOrNull(link.paragraphIndex)
                    ?.substring(link.start, link.end)
                Triple(link, marker, chapter.title)
            }
        }
        assertTrue("сносок: ${links.size}", links.size > 100)
        links.forEach { (link, marker, chapterTitle) ->
            assertTrue(
                "пустой маркер в главе «$chapterTitle» ($link)",
                marker != null && marker.isNotEmpty(),
            )
            // Ссылки с числовым маркером — сноски: текст примечания обязан найтись.
            if (marker!!.all { it.isDigit() }) {
                org.junit.Assert.assertNotNull(
                    "нет текста для ${link.target} (глава «$chapterTitle»)",
                    BookNotes.load(file, BookFormat.EPUB, link.target),
                )
            }
        }

        // В режиме скобок каждый диапазон обнимает ровно «[маркер]».
        val styled = book.withNoteDisplay(NoteDisplay.Brackets)
        styled.chapters.forEach { chapter ->
            chapter.noteLinks.forEach { link ->
                val marker = chapter.paragraphs[link.paragraphIndex].substring(link.start, link.end)
                assertTrue(
                    "маркер «$marker» в главе «${chapter.title}»",
                    marker.length >= 3 && marker.startsWith("[") && marker.endsWith("]"),
                )
            }
        }
    }

    @Test
    fun `вид сносок - скобки расширяют ссылку, скрытие убирает маркер`() {
        // Две сноски в одном абзаце: правка первой не должна ломать диапазон второй.
        val twoNotes = fb2
            .replace(
                "<p>Текст с примечанием<a l:href=\"#n1\">1</a> и продолжением.</p>",
                "<p>Текст с примечанием<a l:href=\"#n1\">1</a> и ещё<a l:href=\"#n2\">2</a>.</p>",
            )
            .replace(
                "<section id=\"n1\">",
                "<section id=\"n2\"><title><p>2</p></title><p>Второе примечание.</p></section>\n    <section id=\"n1\">",
            )
        val file = File.createTempFile("notes", ".fb2")
        file.writeText(twoNotes)
        val book = Fb2Parser.parse(file)

        val bracketed = book.withNoteDisplay(NoteDisplay.Brackets)
        val chapter = bracketed.chapters.single()
        assertEquals(2, chapter.noteLinks.size)
        assertEquals("[1]", chapter.paragraphs[0].substring(chapter.noteLinks[0].start, chapter.noteLinks[0].end))
        assertEquals("[2]", chapter.paragraphs[0].substring(chapter.noteLinks[1].start, chapter.noteLinks[1].end))
        assertTrue(chapter.paragraphs[0].contains("примечанием[1] и ещё[2]."))

        val hidden = book.withNoteDisplay(NoteDisplay.Hidden)
        val hiddenChapter = hidden.chapters.single()
        assertEquals("Текст с примечанием и ещё.", hiddenChapter.paragraphs[0])
        assertEquals(2, hiddenChapter.noteLinks.size)
        assertTrue(hiddenChapter.noteLinks.all { it.start == it.end })
        assertEquals(hiddenChapter.paragraphs[0].indexOf(" и ещё"), hiddenChapter.noteLinks[0].start)
        assertEquals(hiddenChapter.paragraphs[0].indexOf('.'), hiddenChapter.noteLinks[1].start)

        // Верхний индекс текст не меняет: он рисуется стилем.
        assertEquals(book, book.withNoteDisplay(NoteDisplay.Superscript))
        file.delete()
    }

    @Test
    fun `html примечание без номера в заголовке`() {
        val file = File.createTempFile("notes-heading", ".html")
        file.writeText(
            """<html><body><div id="n1"><h2>7</h2><p>Пояснение без номера.</p></div></body></html>""",
        )
        assertEquals(
            "Пояснение без номера.",
            BookNotes.load(file, BookFormat.HTML, "#n1"),
        )
        file.delete()
    }

    @Test
    fun `примечание в dl не содержит номер и стрелку назад`() {
        val file = File.createTempFile("notes-dl", ".html")
        file.writeText(
            """<html><body>
            <dl id="n2" class="footnote">
              <dt>[<a href="ch.xhtml#back_note_2" title="2">←2</a>]</dt>
              <dd><p>Пояснение из сноски.</p></dd>
            </dl>
            </body></html>""",
        )
        assertEquals(
            "Пояснение из сноски.",
            BookNotes.load(file, BookFormat.HTML, "#n2"),
        )
        assertEquals("Текст без номера.", cleanNoteLabel("[←7] Текст без номера."))
        file.delete()
    }

    @Test
    fun `html достаёт примечание по якорю`() {
        val file = File.createTempFile("notes", ".html")
        file.writeText(
            """<html><body><p>Абзац<a href="#n1">1</a>.</p><p id="n1">Пояснение.</p></body></html>""",
        )
        val document = file.readText()
        assertTrue(document.contains("href=\"#n1\""))
        assertEquals("Пояснение.", BookNotes.load(file, BookFormat.HTML, "#n1"))
        file.delete()
    }
}
