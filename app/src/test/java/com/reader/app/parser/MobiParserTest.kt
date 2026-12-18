package com.reader.app.parser

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MobiParserTest {

    /**
     * Собирает минимальный валидный MOBI: PalmDB-заголовок + запись 0
     * (PalmDOC + MOBI header) + одна текстовая запись.
     */
    private fun buildMobi(
        textRecord: ByteArray,
        textLength: Int,
        compression: Int = 1,
        bookName: String = "Test Book",
    ): ByteArray {
        val name = bookName.toByteArray(Charsets.US_ASCII)
        val mobiHeaderLen = 232
        val record0 = ByteArray(16 + mobiHeaderLen + name.size)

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

        put16(0, compression)       // сжатие
        put32(4, textLength)        // длина текста
        put16(8, 1)                 // число текстовых записей
        put16(10, 4096)             // размер записи
        put16(12, 0)                // шифрование

        "MOBI".toByteArray(Charsets.US_ASCII).copyInto(record0, 16)
        put32(20, mobiHeaderLen)
        put32(24, 2)                // тип: книга
        put32(28, 65001)            // UTF-8
        put32(36, 6)                // версия
        put32(84, 16 + mobiHeaderLen) // смещение имени
        put32(88, name.size)         // длина имени
        name.copyInto(record0, 16 + mobiHeaderLen)

        val headerSize = 78
        val recordListSize = 2 * 8
        val record0Offset = headerSize + recordListSize
        val record1Offset = record0Offset + record0.size

        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(headerSize).order(ByteOrder.BIG_ENDIAN)
        "Test".toByteArray(Charsets.US_ASCII).copyInto(header.array(), 0)
        "BOOK".toByteArray(Charsets.US_ASCII).copyInto(header.array(), 60)
        "MOBI".toByteArray(Charsets.US_ASCII).copyInto(header.array(), 64)
        header.putShort(76, 2)
        out.write(header.array())

        val list = ByteBuffer.allocate(recordListSize).order(ByteOrder.BIG_ENDIAN)
        list.putInt(0, record0Offset)
        list.putInt(8, record1Offset)
        out.write(list.array())

        out.write(record0)
        out.write(textRecord)
        return out.toByteArray()
    }

    @Test
    fun `parses uncompressed mobi text and metadata`() {
        val html = "<html><body><h1>Глава 1</h1><p>Привет, мир.</p><p>Второй абзац.</p></body></html>"
        val text = html.toByteArray(Charsets.UTF_8)
        val book = MobiParser.parse(buildMobi(text, text.size), "fallback")

        assertEquals("Test Book", book.title)
        assertEquals("Глава 1", book.chapters.single().title)
        assertEquals(listOf("Привет, мир.", "Второй абзац."), book.chapters.single().paragraphs)
    }

    @Test
    fun `decompresses palmdoc back references`() {
        // "aaaaaa": литерал 'a' + back-reference (distance=1, length=5)
        val compressed = byteArrayOf('a'.code.toByte(), 0x80.toByte(), 0x0A)
        val book = MobiParser.parse(buildMobi(compressed, textLength = 6, compression = 2), "fallback")

        assertEquals("aaaaaa", book.chapters.single().paragraphs.single())
    }
}
