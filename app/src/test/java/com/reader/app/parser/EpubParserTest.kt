package com.reader.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {

    private fun createEpub(file: File) {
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
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>""",
            )
            entry(
                "OEBPS/content.opf",
                """<?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Тестовая книга</dc:title>
                    <dc:creator>Иван Иванов</dc:creator>
                  </metadata>
                  <manifest>
                    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
                    <item id="css" href="style.css" media-type="text/css"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                    <itemref idref="ch2"/>
                  </spine>
                </package>""",
            )
            entry(
                "OEBPS/ch1.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Глава 1</title></head>
                <body><h1>Глава 1</h1><p>Первый абзац.</p><p>Второй <em>абзац</em>.</p></body></html>""",
            )
            entry(
                "OEBPS/text/ch2.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Глава 2</title></head>
                <body><div><p>Третья глава.</p><ul><li>Пункт списка</li></ul></div></body></html>""",
            )
        }
    }

    @Test
    fun `parses metadata and spine order`() {
        val file = File.createTempFile("book", ".epub")
        createEpub(file)
        val book = EpubParser.parse(file)
        assertEquals("Тестовая книга", book.title)
        assertEquals("Иван Иванов", book.author)
        assertEquals(2, book.chapters.size)
        assertEquals(listOf("Первый абзац.", "Второй абзац."), book.chapters[0].paragraphs)
        assertEquals(listOf("Третья глава.", "Пункт списка"), book.chapters[1].paragraphs)
        file.delete()
    }

    @Test
    fun `resolves nested href relative to opf dir`() {
        val file = File.createTempFile("book", ".epub")
        createEpub(file)
        val book = EpubParser.parse(file)
        assertEquals("Глава 2", book.chapters[1].title)
        file.delete()
    }

    @Test
    fun `chapter title comes from any heading level and heading classes`() {
        val file = File.createTempFile("book", ".epub")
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
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>""",
            )
            entry(
                "OEBPS/content.opf",
                """<?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Название книги</dc:title>
                  </metadata>
                  <manifest>
                    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch3" href="ch3.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                    <itemref idref="ch2"/>
                    <itemref idref="ch3"/>
                  </spine>
                </package>""",
            )
            entry(
                "OEBPS/ch1.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Название книги</title></head>
                <body><h4>Глава четвёртая</h4><p>Текст.</p></body></html>""",
            )
            entry(
                "OEBPS/ch2.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Название книги</title></head>
                <body><p class="title2">Подзаголовок главы</p><p>Текст.</p></body></html>""",
            )
            entry(
                "OEBPS/ch3.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Название книги</title></head>
                <body><p>Только текст без заголовка.</p></body></html>""",
            )
        }
        val book = EpubParser.parse(file)
        assertEquals("Глава четвёртая", book.chapters[0].title)
        assertEquals(listOf("Текст."), book.chapters[0].paragraphs)
        assertEquals("Подзаголовок главы", book.chapters[1].title)
        assertEquals(listOf("Текст."), book.chapters[1].paragraphs)
        assertNull(book.chapters[2].title)
        file.delete()
    }

    private val onePixelPng: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )

    private fun createTocEpub(file: File, withNcx: Boolean = true) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            fun binaryEntry(name: String, content: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
            entry(
                "META-INF/container.xml",
                """<?xml version="1.0"?>
                <container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>""",
            )
            val ncxItem = if (withNcx) {
                """<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>"""
            } else {
                ""
            }
            val spineToc = if (withNcx) """ toc="ncx"""" else ""
            entry(
                "OEBPS/content.opf",
                """<?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Многоуровневая книга</dc:title>
                  </metadata>
                  <manifest>
                    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="img" href="img.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                    <item id="pic" href="pic.png" media-type="image/png"/>
                    $ncxItem
                  </manifest>
                  <spine$spineToc>
                    <itemref idref="ch1"/>
                    <itemref idref="img"/>
                    <itemref idref="ch2"/>
                  </spine>
                </package>""",
            )
            entry(
                "OEBPS/ch1.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Неизвестный</title></head>
                <body><h2 id="c1">Глава 1</h2><p>Начало.</p>
                <h3 id="p1">Часть 1</h3><p>Часть текста.</p></body></html>""",
            )
            entry(
                "OEBPS/img.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Неизвестный</title></head>
                <body><p><img src="pic.png" alt="Картинка"/></p><p>&#160;</p></body></html>""",
            )
            entry(
                "OEBPS/ch2.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Неизвестный</title></head>
                <body><p>Хвост первой главы.</p><h2 id="c2">Глава 2</h2><p>Вторая.</p></body></html>""",
            )
            binaryEntry("OEBPS/pic.png", onePixelPng)
            if (withNcx) {
                entry(
                    "OEBPS/toc.ncx",
                    """<?xml version="1.0" encoding="utf-8"?>
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                      <navMap>
                        <navPoint id="n1">
                          <navLabel><text>Глава 1</text></navLabel>
                          <content src="ch1.xhtml#c1"/>
                          <navPoint id="n2">
                            <navLabel><text>Часть 1</text></navLabel>
                            <content src="ch1.xhtml#p1"/>
                          </navPoint>
                        </navPoint>
                        <navPoint id="n3">
                          <navLabel><text>Глава 2</text></navLabel>
                          <content src="ch2.xhtml#c2"/>
                        </navPoint>
                      </navMap>
                    </ncx>""",
                )
            }
        }
    }

    @Test
    fun `ncx splits chapters by anchors keeps nested toc and attaches image-only pages`() {
        val file = File.createTempFile("toc-book", ".epub")
        createTocEpub(file)
        val book = EpubParser.parse(file)

        assertEquals(2, book.chapters.size)
        assertEquals("Глава 1", book.chapters[0].title)
        assertEquals("Глава 2", book.chapters[1].title)
        assertEquals(
            listOf("Начало.", "Часть 1", "Часть текста.", "Хвост первой главы."),
            book.chapters[0].paragraphs,
        )
        assertEquals(listOf("Вторая."), book.chapters[1].paragraphs)
        assertEquals(listOf(1), book.chapters[0].headingParagraphs)
        assertEquals(1, book.chapters[0].images.size)
        assertEquals(3, book.chapters[0].images[0].afterParagraph)
        assertEquals("Картинка", book.chapters[0].images[0].alt)
        assertTrue(book.chapters.none { it.title == "Неизвестный" })

        assertEquals(
            listOf(
                TocEntry("Глава 1", chapterIndex = 0, paragraphIndex = 0, depth = 0),
                TocEntry("Часть 1", chapterIndex = 0, paragraphIndex = 1, depth = 1),
                TocEntry("Глава 2", chapterIndex = 1, paragraphIndex = 0, depth = 0),
            ),
            book.toc,
        )
        file.delete()
    }

    @Test
    fun `without ncx image-only page is merged and generic title is not shown`() {
        val file = File.createTempFile("no-ncx-book", ".epub")
        createTocEpub(file, withNcx = false)
        val book = EpubParser.parse(file)

        assertEquals(2, book.chapters.size)
        assertEquals("Глава 1", book.chapters[0].title)
        assertEquals("Глава 2", book.chapters[1].title)
        assertTrue(book.chapters.none { it.title == "Неизвестный" })
        assertEquals(1, book.chapters[0].images.size)
        assertTrue(book.toc.isEmpty())
        file.delete()
    }
}
