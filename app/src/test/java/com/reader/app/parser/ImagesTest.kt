package com.reader.app.parser

import com.reader.app.data.BookFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Картинки в книгах: определение размеров, извлечение из EPUB/FB2/MOBI,
 * чтение байтов и обложки. Текстовые тесты лежат в тестах соответствующих парсеров.
 */
class ImagesTest {

    companion object {

        /** Заголовок PNG с нужными размерами: для проверки метаданных достаточно IHDR. */
        fun pngBytes(width: Int, height: Int): ByteArray {
            val bytes = ByteArray(33)
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(bytes)
            bytes[11] = 13 // длина IHDR
            "IHDR".toByteArray(Charsets.US_ASCII).copyInto(bytes, 12)
            putBe(bytes, 16, width)
            putBe(bytes, 20, height)
            return bytes
        }

        private fun putBe(bytes: ByteArray, offset: Int, value: Int) {
            bytes[offset] = (value shr 24).toByte()
            bytes[offset + 1] = (value shr 16).toByte()
            bytes[offset + 2] = (value shr 8).toByte()
            bytes[offset + 3] = value.toByte()
        }

        fun epubWithImage(file: File, cover: Boolean = false) {
            val png = pngBytes(120, 80)
            ZipOutputStream(file.outputStream()).use { zip ->
                fun entryBytes(name: String, content: ByteArray) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content)
                    zip.closeEntry()
                }
                fun entry(name: String, content: String) = entryBytes(name, content.toByteArray())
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
                        <dc:title>Книга с картинками</dc:title>
                        <meta name="cover" content="cover-img"/>
                      </metadata>
                      <manifest>
                        <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="pic" href="images/pic.png" media-type="image/png"/>
                        <item id="cover-img" href="images/cover.png" media-type="image/png"/>
                      </manifest>
                      <spine><itemref idref="ch1"/></spine>
                    </package>""",
                )
                entry(
                    "OEBPS/ch1.xhtml",
                    """<html xmlns="http://www.w3.org/1999/xhtml"><body>
                    <p>До картинки.</p>
                    <p><img src="images/pic.png" alt="Кот"/></p>
                    <p>После картинки.</p>
                    </body></html>""",
                )
                entryBytes("OEBPS/images/pic.png", png)
                if (cover) entryBytes("OEBPS/images/cover.png", pngBytes(200, 300))
            }
        }

        fun fb2WithImage(): String {
            val base64 = Base64.getMimeEncoder().encodeToString(pngBytes(40, 30))
            return """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
  <description>
    <title-info>
      <book-title>С картинкой</book-title>
      <coverpage><image l:href="#cover"/></coverpage>
    </title-info>
  </description>
  <body>
    <section>
      <title><p>Глава</p></title>
      <p>Первый абзац.</p>
      <image l:href="#pic"/>
      <p>Второй абзац.</p>
    </section>
  </body>
  <binary id="pic" content-type="image/png">$base64</binary>
  <binary id="cover" content-type="image/png">${Base64.getMimeEncoder().encodeToString(pngBytes(10, 20))}</binary>
</FictionBook>"""
        }

        /** Минимальный MOBI с одной текстовой записью, картинкой и EXTH-обложкой. */
        fun mobiWithCover(image: ByteArray): ByteArray {
            val mobiHeaderLen = 232
            val exth = ByteArrayOutputStream().apply {
                write("EXTH".toByteArray())
                write(ByteBuffer.allocate(4).putInt(12 + 8).array()) // длина блока
                write(ByteBuffer.allocate(4).putInt(1).array())      // одна запись
                write(ByteBuffer.allocate(4).putInt(201).array())    // тип: обложка
                write(ByteBuffer.allocate(4).putInt(12).array())     // длина записи
                write(ByteBuffer.allocate(4).putInt(0).array())      // смещение картинки
            }.toByteArray()
            val name = "Cover book".toByteArray(Charsets.US_ASCII)
            val record0 = ByteArray(16 + mobiHeaderLen + exth.size + name.size)

            fun put16(offset: Int, value: Int) {
                record0[offset] = (value shr 8).toByte()
                record0[offset + 1] = value.toByte()
            }

            fun put32(offset: Int, value: Int) {
                record0[offset] = (value shr 24).toByte()
                record0[offset + 1] = (value shr 16).toByte()
                record0[offset + 2] = (value shr 8).toByte()
                record0[offset + 3] = value.toByte()
            }

            put16(0, 1)            // без сжатия
            put32(4, 8)            // длина текста
            put16(8, 1)            // одна текстовая запись
            put16(10, 4096)
            put16(12, 0)
            "MOBI".toByteArray(Charsets.US_ASCII).copyInto(record0, 16)
            put32(20, mobiHeaderLen)
            put32(28, 65001)
            put32(84, 16 + mobiHeaderLen + exth.size)
            put32(88, name.size)
            put32(128, 0x40)        // есть EXTH
            exth.copyInto(record0, 16 + mobiHeaderLen)
            name.copyInto(record0, 16 + mobiHeaderLen + exth.size)

            val text = "<html><body><p>Текст.</p></body></html>".toByteArray()
            val headerSize = 78
            val offsets = intArrayOf(headerSize + 3 * 8, headerSize + 3 * 8 + record0.size, headerSize + 3 * 8 + record0.size + text.size)

            val out = ByteArrayOutputStream()
            val header = ByteBuffer.allocate(headerSize).order(ByteOrder.BIG_ENDIAN)
            "Test".toByteArray(Charsets.US_ASCII).copyInto(header.array(), 0)
            "BOOK".toByteArray(Charsets.US_ASCII).copyInto(header.array(), 60)
            "MOBI".toByteArray(Charsets.US_ASCII).copyInto(header.array(), 64)
            header.putShort(76, 3)
            out.write(header.array())
            offsets.forEach { out.write(ByteBuffer.allocate(4).putInt(it).array()); out.write(ByteArray(4)) }
            out.write(record0)
            out.write(text)
            out.write(image)
            return out.toByteArray()
        }
    }

    // ---------- Размеры по заголовку ----------

    @Test
    fun `размеры png`() {
        assertEquals(120 to 80, ImageInfo.dimensions(pngBytes(120, 80)))
    }

    @Test
    fun `размеры gif`() {
        val gif = byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x2A, 0x00, 0x19, 0x00)
        assertEquals(42 to 25, ImageInfo.dimensions(gif))
    }

    @Test
    fun `размеры jpeg`() {
        // SOI + SOF0: длина 17, точность 8, высота 200, ширина 300
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xC0.toByte(), 0x00, 0x11, 0x08,
            0x00, 0xC8.toByte(), 0x01, 0x2C,
            0x03, 0x01, 0x11, 0x00, 0x02, 0x11, 0x01, 0x03, 0x11, 0x01,
        )
        assertEquals(300 to 200, ImageInfo.dimensions(jpeg))
    }

    @Test
    fun `неизвестный формат не разбирается`() {
        assertNull(ImageInfo.dimensions("просто текст".toByteArray()))
        assertNull(ImageInfo.dimensions(ByteArray(0)))
    }

    @Test
    fun `градации серого png считаются чёрной тушью для перекраски`() {
        val png = ByteArray(26).apply {
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(this)
            "IHDR".toByteArray().copyInto(this, 12)
            this[24] = 8
            this[25] = 4
        }
        assertTrue(ImageInfo.isMonochromeInk(png))
        png[25] = 6
        assertFalse(ImageInfo.isMonochromeInk(png))
        assertFalse(ImageInfo.isMonochromeInk(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
    }

    // ---------- EPUB ----------

    @Test
    fun `картинки из epub привязаны к абзацам`() {
        val file = File.createTempFile("images", ".epub")
        epubWithImage(file)
        val book = EpubParser.parse(file)

        val chapter = book.chapters.single()
        assertEquals(listOf("До картинки.", "После картинки."), chapter.paragraphs)
        val image = chapter.images.single()
        assertEquals("OEBPS/images/pic.png", image.sourceRef)
        assertEquals(1, image.afterParagraph)
        assertEquals(120, image.width)
        assertEquals(80, image.height)
        assertEquals("image/png", image.mediaType)
        assertEquals("Кот", image.alt)
        file.delete()
    }

    @Test
    fun `обложка epub`() {
        val file = File.createTempFile("cover", ".epub")
        epubWithImage(file, cover = true)
        val cover = CoverExtractor.extract(file, BookFormat.EPUB)
        assertArrayEquals(pngBytes(200, 300), cover)
        file.delete()
    }

    @Test
    fun `байты картинки epub читаются из архива`() {
        val file = File.createTempFile("images", ".epub")
        epubWithImage(file)
        val image = EpubParser.parse(file).chapters.single().images.single()
        assertArrayEquals(pngBytes(120, 80), BookImages.load(file, BookFormat.EPUB, image))
        file.delete()
    }

    // ---------- FB2 ----------

    @Test
    fun `картинки из fb2 привязаны к абзацам`() {
        val file = File.createTempFile("images", ".fb2")
        file.writeText(fb2WithImage())
        val book = Fb2Parser.parse(file)

        val image = book.chapters.single().images.single()
        assertEquals("pic", image.sourceRef)
        assertEquals(1, image.afterParagraph)
        assertEquals(40, image.width)
        assertEquals(30, image.height)
        file.delete()
    }

    @Test
    fun `байты картинки fb2 читаются по id`() {
        val file = File.createTempFile("images", ".fb2")
        file.writeText(fb2WithImage())
        val image = Fb2Parser.parse(file).chapters.single().images.single()
        assertArrayEquals(pngBytes(40, 30), BookImages.load(file, BookFormat.FB2, image))
        file.delete()
    }

    @Test
    fun `обложка fb2`() {
        val file = File.createTempFile("cover", ".fb2")
        file.writeText(fb2WithImage())
        assertArrayEquals(pngBytes(10, 20), CoverExtractor.extract(file, BookFormat.FB2))
        file.delete()
    }

    // ---------- MOBI ----------

    @Test
    fun `обложка mobi берется из exth`() {
        val image = pngBytes(64, 96)
        val mobi = mobiWithCover(image)
        assertArrayEquals(image, MobiParser.cover(mobi))
    }

    // ---------- Модель ----------

    @Test
    fun `соотношение сторон`() {
        val image = ChapterImage("ref", 0, 200, 100, "image/png")
        assertEquals(2f, image.aspectRatio)
        val broken = ChapterImage("ref", 0, 0, 0, "image/png")
        assertEquals(1f, broken.aspectRatio)
        assertTrue(image.afterParagraph == 0)
    }
}
