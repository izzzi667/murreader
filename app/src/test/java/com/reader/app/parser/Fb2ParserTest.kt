package com.reader.app.parser

import org.junit.Assert.assertEquals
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
}
