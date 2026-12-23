package com.reader.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Fb2ParserTest {

    companion object {
        val FB2 = """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
  <description>
    <title-info>
      <author><first-name>Александр</first-name><last-name>Пушкин</last-name></author>
      <book-title>Евгений Онегин</book-title>
      <lang>ru</lang>
    </title-info>
  </description>
  <body>
    <section>
      <title><p>Глава первая</p></title>
      <p>Мой дядя самых честных правил.</p>
      <p>Когда не в шутку занемог,</p>
    </section>
    <section>
      <title><p>Глава вторая</p></title>
      <p>Так думал молодой повеса.</p>
    </section>
  </body>
</FictionBook>"""

        fun writeFb2(): File {
            val file = File.createTempFile("book", ".fb2")
            file.writeText(FB2)
            return file
        }
    }

    @Test
    fun `description is not rendered as chapters and title lines are preserved`() {
        val file = File.createTempFile("book", ".fb2")
        file.writeText(
            """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
  <description>
    <title-info>
      <author><first-name>Ангелина</first-name><last-name>Шэн</last-name></author>
      <book-title>Книга</book-title>
      <annotation><p>Аннотации в тексте быть не должно.</p></annotation>
    </title-info>
    <document-info><history><p>v 1.0 – создание</p></history></document-info>
  </description>
  <body>
    <title><p>Автор</p></title>
    <section>
      <title><p>Глава 1</p><p>会うは別れの始め</p><p>Встреча – начало расставания</p></title>
      <p>Текст главы.</p>
    </section>
  </body>
</FictionBook>""",
        )
        val book = Fb2Parser.parse(file)
        assertEquals("Книга", book.title)
        assertEquals("Ангелина Шэн", book.author)
        assertEquals(1, book.chapters.size)
        assertEquals(
            "Глава 1\n会うは別れの始め\nВстреча – начало расставания",
            book.chapters[0].title,
        )
        assertEquals(listOf("Автор", "Текст главы."), book.chapters[0].paragraphs)
        assertEquals(listOf(0), book.chapters[0].frontMatterParagraphs)
        file.delete()
    }

    @Test
    fun `strong and emphasis are kept as paragraph formats`() {
        val file = File.createTempFile("book", ".fb2")
        file.writeText(
            """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
  <description><title-info><book-title>Книга</book-title></title-info></description>
  <body><section>
    <title><p>Глава</p></title>
    <p><strong>П</strong>рокурор сказал <emphasis>важно</emphasis> и <strong>громко</strong>.</p>
  </section></body>
</FictionBook>""",
        )
        val chapter = Fb2Parser.parse(file).chapters.single()
        val paragraph = chapter.paragraphs.single()
        assertEquals("Прокурор сказал важно и громко.", paragraph)
        val formats = chapter.paragraphFormats
        assertTrue(formats.any { it.bold && paragraph.substring(it.start, it.end) == "П" })
        assertTrue(formats.any { it.italic && paragraph.substring(it.start, it.end) == "важно" })
        assertTrue(formats.any { it.bold && paragraph.substring(it.start, it.end) == "громко" })
        file.delete()
    }

    @Test
    fun `parses title author and sections`() {
        val file = writeFb2()
        val book = Fb2Parser.parse(file)
        assertEquals("Евгений Онегин", book.title)
        assertEquals("Александр Пушкин", book.author)
        assertEquals(2, book.chapters.size)
        assertEquals("Глава первая", book.chapters[0].title)
        assertEquals(listOf("Мой дядя самых честных правил.", "Когда не в шутку занемог,"), book.chapters[0].paragraphs)
        file.delete()
    }

    @Test
    fun `parses fb2 inside zip`() {
        val zipFile = File.createTempFile("book", ".fb2.zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("book.fb2"))
            zip.write(FB2.toByteArray())
            zip.closeEntry()
        }
        val book = Fb2ZipParser.parse(zipFile)
        assertEquals("Евгений Онегин", book.title)
        assertEquals(2, book.chapters.size)
        zipFile.delete()
    }

    @Test
    fun `parses fb2 inside generic zip with service files`() {
        val zipFile = File.createTempFile("book", ".zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("__MACOSX/._book.fb2"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("readme.txt"))
            zip.write("описание".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("dir/book.fb2"))
            zip.write(FB2.toByteArray())
            zip.closeEntry()
        }
        val book = Fb2ZipParser.parse(zipFile)
        assertEquals("Евгений Онегин", book.title)
        assertEquals(2, book.chapters.size)
        zipFile.delete()
    }

    @Test
    fun `parses txt inside generic zip`() {
        val zipFile = File.createTempFile("book", ".zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("book.txt"))
            zip.write("Первая строка.\n\nВторая строка.".toByteArray())
            zip.closeEntry()
        }
        val book = Fb2ZipParser.parse(zipFile)
        assertEquals("book", book.title)
        assertEquals(listOf("Первая строка.", "Вторая строка."), book.chapters.single().paragraphs)
        zipFile.delete()
    }
}
