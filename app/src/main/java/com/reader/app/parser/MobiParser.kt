package com.reader.app.parser

import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset

/**
 * Парсер MOBI/AZW3 (PalmDB + MOBI).
 *
 * Поддерживается незашифрованный текст без сжатия и с PalmDOC-сжатием.
 * HUFF/CDIC-сжатие и DRM не поддерживаются.
 * Для KF8-only AZW3 текст собирается best-effort из текстовых записей.
 */
object MobiParser {

    private const val COMPRESSION_NONE = 1
    private const val COMPRESSION_PALMDOC = 2
    private const val COMPRESSION_HUFFCDIC = 17480

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook =
        parse(file.readBytes(), fallbackTitle ?: file.nameWithoutExtension)

    fun parse(bytes: ByteArray, fallbackTitle: String): ParsedBook {
        val records = splitRecords(bytes)
        require(records.isNotEmpty() && records[0].size >= 16) { "Файл не похож на MOBI" }
        val record0 = records[0]

        val compression = u16(record0, 0)
        val textLength = u32(record0, 4)
        val textRecordCount = u16(record0, 8)
        val encryption = u16(record0, 12)
        if (encryption != 0) error("Книга защищена DRM и не может быть открыта")

        var textEncoding = 1252
        var fullName: String? = null
        var exthTitle: String? = null
        var exthAuthor: String? = null

        if (record0.size >= 20 && String(record0, 16, 4, Charsets.US_ASCII) == "MOBI") {
            val mobiHeaderLength = u32(record0, 20)
            textEncoding = u32(record0, 28)

            val fullNameOffset = u32(record0, 84)
            val fullNameLength = u32(record0, 88)
            if (fullNameLength > 0 && fullNameOffset + fullNameLength <= record0.size) {
                fullName = String(record0, fullNameOffset, fullNameLength, Charset.forName("windows-1252")).trim()
            }

            val exthFlags = u32(record0, 128)
            if (exthFlags and 0x40 != 0) {
                val exthOffset = 16 + mobiHeaderLength
                if (exthOffset + 12 <= record0.size && String(record0, exthOffset, 4, Charsets.US_ASCII) == "EXTH") {
                    val count = u32(record0, exthOffset + 8)
                    var pos = exthOffset + 12
                    repeat(count) {
                        if (pos + 8 > record0.size) return@repeat
                        val type = u32(record0, pos)
                        val len = u32(record0, pos + 4)
                        if (len < 8 || pos + len > record0.size) return@repeat
                        val data = String(record0, pos + 8, len - 8, Charsets.UTF_8).trim()
                        when (type) {
                            100 -> if (exthAuthor == null) exthAuthor = data
                            503 -> if (data.isNotEmpty()) exthTitle = data
                        }
                        pos += len
                    }
                }
            }
        }

        val textBytes = ByteArrayOutputStream()
        for (index in 1..textRecordCount) {
            val record = records.getOrNull(index) ?: break
            val chunk = when (compression) {
                COMPRESSION_NONE -> record
                COMPRESSION_PALMDOC -> palmdocDecompress(record)
                COMPRESSION_HUFFCDIC -> error("Сжатие HUFF/CDIC пока не поддерживается")
                else -> error("Неизвестный тип сжатия MOBI: $compression")
            }
            textBytes.write(chunk)
        }
        var raw = textBytes.toByteArray()
        if (textLength in 1..raw.size) raw = raw.copyOf(textLength)

        val charset = detectCharset(raw, textEncoding)
        val html = String(raw, charset).trimEnd('\u0000')

        val chapters = mutableListOf<ParsedBook.Chapter>()
        val parts = html.split(Regex("(?i)<mbp:pagebreak[^>]*>"))
        for (part in parts) {
            val doc = Jsoup.parse(part)
            val body = doc.body() ?: continue
            val headings = mutableListOf<Int>()
            val paragraphs = HtmlTextExtractor.extract(body, headings = headings)
            if (paragraphs.isEmpty()) continue

            val heading = doc.selectFirst("h1, h2, h3")?.text()?.trim()?.ifBlank { null }
            if (HtmlTextExtractor.dropDuplicateHeading(paragraphs, heading)) {
                val shifted = headings.map { it - 1 }.filter { it >= 0 }
                headings.clear()
                headings.addAll(shifted)
            }
            if (paragraphs.isEmpty() && heading == null) continue
            chapters += ParsedBook.Chapter(
                title = heading,
                paragraphs = paragraphs,
                headingParagraphs = headings.toList(),
            )
        }

        return ParsedBook(
            title = exthTitle ?: fullName?.ifBlank { null } ?: fallbackTitle,
            author = exthAuthor?.ifBlank { null },
            chapters = chapters,
        )
    }

    // ---------- PalmDB ----------

    /** Обложка из хвостовых записей: EXTH 201/202, иначе первая картинка после текста. */
    fun cover(bytes: ByteArray): ByteArray? {
        val records = splitRecords(bytes)
        val record0 = records.firstOrNull() ?: return null
        if (record0.size < 16) return null

        var coverOffset: Int? = null
        var thumbOffset: Int? = null
        if (record0.size >= 20 && String(record0, 16, 4, Charsets.US_ASCII) == "MOBI") {
            val mobiHeaderLength = u32(record0, 20)
            val exthFlags = u32(record0, 128)
            if (exthFlags and 0x40 != 0) {
                val exthOffset = 16 + mobiHeaderLength
                if (exthOffset + 12 <= record0.size && String(record0, exthOffset, 4, Charsets.US_ASCII) == "EXTH") {
                    val count = u32(record0, exthOffset + 8)
                    var pos = exthOffset + 12
                    repeat(count) {
                        if (pos + 8 > record0.size) return@repeat
                        val type = u32(record0, pos)
                        val len = u32(record0, pos + 4)
                        if (len < 8 || pos + len > record0.size) return@repeat
                        when (type) {
                            201 -> coverOffset = u32(record0, pos + 8)
                            202 -> thumbOffset = u32(record0, pos + 8)
                        }
                        pos += len
                    }
                }
            }
        }

        val imageStart = u16(record0, 8) + 1
        val offset = coverOffset ?: thumbOffset
        if (offset != null) {
            records.getOrNull(imageStart + offset)?.let { record ->
                if (ImageInfo.dimensions(record) != null) return record
            }
        }
        for (index in imageStart until records.size) {
            val record = records[index]
            if (ImageInfo.dimensions(record) != null) return record
        }
        return null
    }

    private fun splitRecords(bytes: ByteArray): List<ByteArray> {
        require(bytes.size > 78) { "Файл слишком мал для PalmDB" }
        val count = u16(bytes, 76)
        val offsets = (0 until count).map { u32(bytes, 78 + it * 8) }
        return offsets.mapIndexed { index, start ->
            val end = offsets.getOrNull(index + 1) ?: bytes.size
            require(start in 0..end && end <= bytes.size) { "Повреждён заголовок PalmDB" }
            bytes.copyOfRange(start, end)
        }
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun u32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    // ---------- Сжатие ----------

    private fun palmdocDecompress(input: ByteArray): ByteArray {
        var out = ByteArray(input.size * 3 + 16)
        var outLen = 0

        fun ensure(extra: Int) {
            if (outLen + extra > out.size) out = out.copyOf(maxOf(out.size * 2, outLen + extra))
        }

        var i = 0
        while (i < input.size) {
            val c = input[i++].toInt() and 0xFF
            when {
                c == 0 -> {
                    ensure(1); out[outLen++] = 0
                }
                c in 0x01..0x08 -> repeat(c) {
                    if (i < input.size) {
                        ensure(1); out[outLen++] = input[i++]
                    }
                }
                c in 0x09..0x7F -> {
                    ensure(1); out[outLen++] = c.toByte()
                }
                c in 0x80..0xBF -> {
                    if (i < input.size) {
                        val pair = (c shl 8) or (input[i++].toInt() and 0xFF)
                        val distance = (pair shr 3) and 0x07FF
                        val length = (pair and 0x7) + 3
                        ensure(length)
                        var src = outLen - distance
                        repeat(length) {
                            out[outLen++] = if (src in 0 until outLen) out[src++] else 0
                        }
                    }
                }
                else -> {
                    ensure(2)
                    out[outLen++] = ' '.code.toByte()
                    out[outLen++] = (c xor 0x80).toByte()
                }
            }
        }
        return out.copyOf(outLen)
    }

    // ---------- Кодировка ----------

    private fun detectCharset(raw: ByteArray, declared: Int): Charset {
        if (declared == 65001) return Charsets.UTF_8
        // Многие русские MOBI объявляют 1252, но содержат windows-1251.
        val highBytes = raw.count { (it.toInt() and 0xFF) >= 0xC0 }
        return if (raw.isNotEmpty() && highBytes > raw.size / 20) {
            Charset.forName("windows-1251")
        } else {
            Charset.forName("windows-1252")
        }
    }
}
