package com.reader.app.parser

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import com.reader.app.parser.TocEntry

object TxtParser {

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook =
        parseBytes(file.readBytes(), fallbackTitle ?: file.nameWithoutExtension)

    fun parseBytes(bytes: ByteArray, fallbackTitle: String): ParsedBook {
        val text = decode(bytes)
        val paragraphs = mutableListOf<String>()
        val buffer = StringBuilder()

        fun flush() {
            val p = buffer.toString().trim()
            if (p.isNotEmpty()) paragraphs += p
            buffer.setLength(0)
        }

        for (line in text.lineSequence()) {
            if (line.isBlank()) {
                flush()
            } else {
                if (buffer.isNotEmpty()) buffer.append(' ')
                buffer.append(line.trim())
            }
        }
        flush()

        // Крупный TXT иначе становится одной гигантской главой и измеряется целиком
        // при постраничной вёрстке. Режем его на главы по границам абзацев.
        val chapters = mutableListOf<ParsedBook.Chapter>()
        var current = mutableListOf<String>()
        var chars = 0
        fun flushChapter() {
            if (current.isNotEmpty()) {
                chapters += ParsedBook.Chapter(title = null, paragraphs = current)
                current = mutableListOf()
                chars = 0
            }
        }
        for (paragraph in paragraphs) {
            if (current.isNotEmpty() && chars + paragraph.length > CHAPTER_TARGET_CHARS) {
                flushChapter()
            }
            current += paragraph
            chars += paragraph.length
        }
        flushChapter()
        if (chapters.isEmpty()) {
            chapters += ParsedBook.Chapter(title = null, paragraphs = emptyList())
        }

        return ParsedBook(
            title = fallbackTitle,
            author = null,
            chapters = chapters,
            toc = chapters.mapIndexedNotNull { index, _ ->
                if (index == 0) null else TocEntry(
                    title = "Часть ${index + 1}",
                    chapterIndex = index,
                    paragraphIndex = 0,
                    depth = 0,
                )
            },
        )
    }

    /** Максимальный объём текста в одной главе TXT: ограничивает память при вёрстке. */
    internal const val CHAPTER_TARGET_CHARS = 40_000

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1251"))
        }
    }
}
