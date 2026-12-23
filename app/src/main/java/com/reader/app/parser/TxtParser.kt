package com.reader.app.parser

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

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

        return ParsedBook(
            title = fallbackTitle,
            author = null,
            chapters = listOf(ParsedBook.Chapter(title = null, paragraphs = paragraphs)),
        )
    }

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
