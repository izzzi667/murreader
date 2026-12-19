package com.reader.app.parser

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import com.reader.app.data.BookFormat
import java.io.File

object BookParser {

    suspend fun parse(file: File, format: BookFormat, fallbackTitle: String? = null): ParsedBook {
        currentCoroutineContext().ensureActive()
        return when (format) {
            BookFormat.TXT -> TxtParser.parse(file, fallbackTitle)
            BookFormat.FB2 -> Fb2Parser.parse(file, fallbackTitle)
            BookFormat.FB2_ZIP -> Fb2ZipParser.parse(file, fallbackTitle)
            BookFormat.EPUB -> EpubParser.parse(file, fallbackTitle)
            BookFormat.HTML -> HtmlParser.parse(file, fallbackTitle)
            BookFormat.MOBI, BookFormat.AZW3 -> MobiParser.parse(file, fallbackTitle)
        }
    }
}
