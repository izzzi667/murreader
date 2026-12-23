package com.reader.app.parser

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.Base64

object Fb2Parser {

    /** Ссылка на картинку из тела книги: глава ещё не закрыта, помним её номер. */
    private data class PendingImage(
        val chapterIndex: Int,
        val afterParagraph: Int,
        val binaryId: String,
    )

    private data class PendingNoteLink(
        val chapterIndex: Int,
        val paragraphIndex: Int,
        val start: Int,
        val end: Int,
        val noteId: String,
    )

    private data class StyledRun(
        val start: Int,
        val end: Int,
        val bold: Boolean,
        val italic: Boolean,
    )

    /**
     * Собирает абзац с нормализацией пробелов и сохранением inline-стилей.
     * Смещения считаются по уже нормализованному тексту, поэтому совпадают
     * с текстом в ParsedBook, ссылками на примечания и цитатами.
     */
    private class ParagraphCollector {
        private val text = StringBuilder()
        private val runs = mutableListOf<StyledRun>()
        private var pendingSpace = false

        val length: Int get() = text.length

        fun clear() {
            text.setLength(0)
            runs.clear()
            pendingSpace = false
        }

        fun append(raw: String, bold: Boolean, italic: Boolean) {
            for (ch in raw) {
                if (ch.isWhitespace()) {
                    if (text.isNotEmpty()) pendingSpace = true
                } else {
                    if (pendingSpace) {
                        appendChar(' ', false, false)
                        pendingSpace = false
                    }
                    appendChar(ch, bold, italic)
                }
            }
        }

        private fun appendChar(ch: Char, bold: Boolean, italic: Boolean) {
            val start = text.length
            text.append(ch)
            if (!bold && !italic) return
            val last = runs.lastOrNull()
            if (last != null && last.end == start && last.bold == bold && last.italic == italic) {
                runs[runs.lastIndex] = last.copy(end = start + 1)
            } else {
                runs += StyledRun(start, start + 1, bold, italic)
            }
        }

        fun build(): Pair<String, List<StyledRun>> {
            if (text.isNotEmpty() && text.last() == ' ') {
                text.setLength(text.length - 1)
            }
            val limit = text.length
            val cleaned = runs.mapNotNull { run ->
                val end = run.end.coerceAtMost(limit)
                if (run.start < end) run.copy(end = end) else null
            }
            return text.toString() to cleaned
        }
    }

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook =
        file.inputStream().use { parseStream(it, fallbackTitle ?: file.nameWithoutExtension) }

    fun parseStream(stream: InputStream, fallbackTitle: String): ParsedBook {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)
        return parseDocument(parser, fallbackTitle)
    }

    private fun parseDocument(parser: XmlPullParser, fallbackTitle: String): ParsedBook {
        val chapters = mutableListOf<ParsedBook.Chapter>()
        var chapterTitle: String? = null
        var chapterParagraphs = mutableListOf<String>()
        val chapterHeadings = mutableListOf<Int>()
        val chapterFormats = mutableListOf<ParagraphFormat>()
        val frontMatterParagraphs = mutableListOf<Int>()
        var pendingFrontMatterTitle: String? = null

        val titleLines = mutableListOf<String>()
        val titleLineBuf = StringBuilder()
        var inTitle = false
        var inTitleLine = false
        val paragraph = ParagraphCollector()
        var inParagraph = false
        var paragraphIsHeading = false
        var strongDepth = 0
        var emphasisDepth = 0
        var sectionDepth = 0
        var inBody = false
        var coverpageDepth = 0

        val pendingImages = mutableListOf<PendingImage>()
        val referencedIds = mutableSetOf<String>()
        val resolvedImages = mutableMapOf<String, Pair<Pair<Int, Int>, String>>()

        // Примечания: тело <body name="notes"> и ссылки на него из текста.
        var notesBody = false
        var noteId: String? = null
        var inNoteTitle = false
        val noteBuf = StringBuilder()
        val notes = mutableMapOf<String, String>()
        val pendingLinks = mutableListOf<PendingNoteLink>()
        var inAnchor = false
        var anchorStart = 0
        var anchorHref: String? = null

        val bookTitleBuf = StringBuilder()
        var inBookTitle = false
        val authors = mutableListOf<String>()
        val currentAuthor = StringBuilder()
        var inAuthor = false

        var inBinary = false
        var binaryId: String? = null
        var binaryType: String? = null
        val binaryBuf = StringBuilder()

        fun flushChapter() {
            if (chapterParagraphs.isNotEmpty() || chapterTitle != null || chapterFormats.isNotEmpty()) {
                chapters += ParsedBook.Chapter(
                    title = chapterTitle,
                    paragraphs = chapterParagraphs.toList(),
                    headingParagraphs = chapterHeadings.toList(),
                    paragraphFormats = chapterFormats.toList(),
                    frontMatterParagraphs = frontMatterParagraphs.toList(),
                )
            }
            chapterTitle = null
            chapterParagraphs = mutableListOf()
            chapterHeadings.clear()
            chapterFormats.clear()
            frontMatterParagraphs.clear()
        }

        fun materializePendingFrontMatter() {
            val title = pendingFrontMatterTitle ?: return
            pendingFrontMatterTitle = null
            frontMatterParagraphs += chapterParagraphs.size
            chapterParagraphs += title
        }

        fun flushParagraph() {
            if (!inParagraph) return
            val (text, runs) = paragraph.build()
            if (text.isNotEmpty()) {
                val paragraphIndex = chapterParagraphs.size
                if (paragraphIsHeading) chapterHeadings += paragraphIndex
                chapterParagraphs += text
                runs.forEach { run ->
                    chapterFormats += ParagraphFormat(
                        paragraphIndex = paragraphIndex,
                        start = run.start,
                        end = run.end,
                        bold = run.bold,
                        italic = run.italic,
                    )
                }
            }
            paragraph.clear()
            inParagraph = false
            paragraphIsHeading = false
        }

        fun flushTitleLine() {
            val line = titleLineBuf.toString().trim().replace(Regex("\\s+"), " ")
            titleLineBuf.setLength(0)
            if (line.isNotEmpty()) titleLines += line
        }

        fun finishTitle() {
            if (inTitleLine) flushTitleLine()
            inTitleLine = false
            inTitle = false
            val joined = titleLines.joinToString("\n")
            titleLines.clear()
            if (joined.isEmpty()) return
            if (sectionDepth > 0) {
                val onlyFrontMatter = chapterTitle == null &&
                    chapterParagraphs.size == frontMatterParagraphs.size
                if (chapterParagraphs.isEmpty() && chapterTitle == null || onlyFrontMatter) {
                    chapterTitle = joined
                } else {
                    joined.lines().filter { it.isNotBlank() }.forEach { line ->
                        chapterHeadings += chapterParagraphs.size
                        chapterParagraphs += line
                    }
                }
            } else {
                // Титульные данные книги (<body><title>) примыкают к первой главе
                // и рисуются чуть крупнее, по центру, без разрыва страницы.
                pendingFrontMatterTitle = pendingFrontMatterTitle?.let { "$it\n\n$joined" } ?: joined
            }
        }

        fun addImage(href: String) {
            val id = href.removePrefix("#")
            if (id.isEmpty()) return
            referencedIds += id
            pendingImages += PendingImage(chapters.size, chapterParagraphs.size, id)
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (notesBody) {
                        when (parser.name) {
                            "section" -> {
                                sectionDepth++
                                if (sectionDepth == 1) {
                                    noteId = parser.getAttributeValue(null, "id")
                                    noteBuf.setLength(0)
                                }
                            }
                            "title" -> inNoteTitle = true
                        }
                    } else when (parser.name) {
                        "body" -> {
                            val name = parser.getAttributeValue(null, "name")
                            if (name == "notes") {
                                notesBody = true
                                inBody = false
                            } else {
                                inBody = true
                            }
                        }
                        "section" -> {
                            if (inBody) {
                                sectionDepth++
                                if (sectionDepth == 1) {
                                    flushChapter()
                                    materializePendingFrontMatter()
                                }
                            }
                        }
                        "coverpage" -> if (inBody) coverpageDepth++
                        "book-title" -> if (!inBody && !notesBody) inBookTitle = true
                        "author" -> if (!inBody && !notesBody && !inBookTitle && authors.isEmpty()) {
                            inAuthor = true
                            currentAuthor.setLength(0)
                        }
                        "title" -> if (inBody) {
                            inTitle = true
                            inTitleLine = false
                            titleLines.clear()
                            titleLineBuf.setLength(0)
                        }
                        "p", "v", "subtitle", "text-author" -> when {
                            inTitle -> {
                                inTitleLine = true
                                titleLineBuf.setLength(0)
                            }
                            inBody -> {
                                inParagraph = true
                                paragraphIsHeading = parser.name == "subtitle"
                                strongDepth = 0
                                emphasisDepth = 0
                                paragraph.clear()
                            }
                        }
                        "empty-line" -> if (inBody) {
                            if (inTitle) flushTitleLine()
                            else chapterParagraphs += ""
                        }
                        "image" -> if (inBody && coverpageDepth == 0) {
                            val href = parser.getAttributeValue(null, "l:href")
                                ?: parser.getAttributeValue(null, "href")
                            if (href != null) addImage(href)
                        }
                        "a" -> if (inBody && inParagraph) {
                            inAnchor = true
                            anchorStart = paragraph.length
                            anchorHref = parser.getAttributeValue(null, "l:href")
                                ?: parser.getAttributeValue(null, "href")
                        }
                        "strong" -> if (inParagraph) strongDepth++
                        "emphasis" -> if (inParagraph) emphasisDepth++
                        "binary" -> {
                            inBinary = true
                            binaryId = parser.getAttributeValue(null, "id")
                            binaryType = parser.getAttributeValue(null, "content-type")
                            binaryBuf.setLength(0)
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    val text = parser.text
                    when {
                        notesBody -> if (sectionDepth >= 1 && noteId != null && !inNoteTitle) {
                            noteBuf.append(text)
                        }
                        inBinary -> binaryBuf.append(text)
                        inBookTitle -> bookTitleBuf.append(text)
                        inAuthor -> currentAuthor.append(text).append(' ')
                        inTitle -> titleLineBuf.append(text)
                        inParagraph -> paragraph.append(
                            raw = text,
                            bold = strongDepth > 0,
                            italic = emphasisDepth > 0,
                        )
                    }
                }

                XmlPullParser.END_TAG -> {
                    if (notesBody) {
                        when (parser.name) {
                            "section" -> {
                                sectionDepth--
                                val id = noteId
                                if (sectionDepth == 0 && id != null) {
                                    notes[id] = noteBuf.toString().trim().replace(Regex("\\s+"), " ")
                                    noteId = null
                                }
                            }
                            "title" -> inNoteTitle = false
                            "body" -> {
                                notesBody = false
                                inBody = false
                            }
                        }
                    } else when (parser.name) {
                        "body" -> {
                            if (inBody) {
                                flushParagraph()
                                materializePendingFrontMatter()
                                flushChapter()
                            }
                            inBody = false
                        }
                        "section" -> if (inBody) {
                            if (sectionDepth > 0) sectionDepth--
                            if (sectionDepth == 0) {
                                flushParagraph()
                                flushChapter()
                            }
                        }
                        "coverpage" -> if (inBody && coverpageDepth > 0) coverpageDepth--
                        "book-title" -> if (inBookTitle) inBookTitle = false
                        "author" -> if (inAuthor) {
                            inAuthor = false
                            val a = currentAuthor.toString().trim().replace(Regex("\\s+"), " ")
                            if (a.isNotEmpty()) authors += a
                        }
                        "title" -> if (inTitle) finishTitle()
                        "p", "v", "subtitle", "text-author" -> when {
                            inTitle && inTitleLine -> flushTitleLine()
                            inParagraph -> {
                                flushParagraph()
                                strongDepth = 0
                                emphasisDepth = 0
                            }
                        }
                        "a" -> if (inAnchor) {
                            val href = anchorHref
                            val end = paragraph.length
                            if (href != null && href.startsWith("#") && end > anchorStart) {
                                pendingLinks += PendingNoteLink(
                                    chapterIndex = chapters.size,
                                    paragraphIndex = chapterParagraphs.size,
                                    start = anchorStart,
                                    end = end,
                                    noteId = href.removePrefix("#"),
                                )
                            }
                            inAnchor = false
                            anchorHref = null
                        }
                        "strong" -> if (inParagraph && strongDepth > 0) strongDepth--
                        "emphasis" -> if (inParagraph && emphasisDepth > 0) emphasisDepth--
                        "binary" -> {
                            val id = binaryId
                            // Декодируем только те картинки, на которые есть ссылки в тексте.
                            if (id != null && id in referencedIds) {
                                val bytes = decodeBase64(binaryBuf.toString())
                                val dimensions = bytes?.let { ImageInfo.dimensions(it) }
                                if (bytes != null && dimensions != null) {
                                    resolvedImages[id] = dimensions to (binaryType ?: ImageInfo.mediaType(bytes))
                                }
                            }
                            inBinary = false
                            binaryId = null
                            binaryType = null
                            binaryBuf.setLength(0)
                        }
                    }
                }
            }
            event = parser.next()
        }

        // Прикрепляем картинки к главам, в которых они встретились.
        pendingImages.groupBy { it.chapterIndex }.forEach { (chapterIndex, refs) ->
            val chapter = chapters.getOrNull(chapterIndex) ?: return@forEach
            val images = refs.mapNotNull { ref ->
                val (dimensions, mediaType) = resolvedImages[ref.binaryId] ?: return@mapNotNull null
                ChapterImage(
                    sourceRef = ref.binaryId,
                    afterParagraph = ref.afterParagraph,
                    width = dimensions.first,
                    height = dimensions.second,
                    mediaType = mediaType,
                )
            }
            if (images.isNotEmpty()) {
                chapters[chapterIndex] = chapter.copy(images = chapter.images + images)
            }
        }

        // Прикрепляем ссылки на примечания: текст берём из тела notes.
        pendingLinks.groupBy { it.chapterIndex }.forEach { (chapterIndex, links) ->
            val chapter = chapters.getOrNull(chapterIndex) ?: return@forEach
            val resolved = links.mapNotNull { link ->
                val text = notes[link.noteId] ?: return@mapNotNull null
                val paragraph = chapter.paragraphs.getOrNull(link.paragraphIndex)
                val start = link.start.coerceIn(0, paragraph?.length ?: 0)
                val end = link.end.coerceIn(start, paragraph?.length ?: 0)
                if (end <= start) null else NoteLink(
                    link.paragraphIndex,
                    start,
                    end,
                    link.noteId,
                    text,
                )
            }
            if (resolved.isNotEmpty()) {
                chapters[chapterIndex] = chapter.copy(noteLinks = chapter.noteLinks + resolved)
            }
        }

        return ParsedBook(
            title = bookTitleBuf.toString().trim().ifBlank { fallbackTitle },
            author = authors.firstOrNull(),
            chapters = chapters,
        )
    }

    /** Находит картинку `<binary>` по id в потоке FB2 (повторно читая файл). */
    fun readBinary(stream: InputStream, binaryId: String): ByteArray? {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        var inBinary = false
        var currentId: String? = null
        val buffer = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> if (parser.name == "binary") {
                    inBinary = true
                    currentId = parser.getAttributeValue(null, "id")
                    buffer.setLength(0)
                }

                XmlPullParser.TEXT -> if (inBinary) buffer.append(parser.text)

                XmlPullParser.END_TAG -> if (parser.name == "binary") {
                    if (inBinary && currentId == binaryId) return decodeBase64(buffer.toString())
                    inBinary = false
                    buffer.setLength(0)
                }
            }
            event = parser.next()
        }
        return null
    }

    private fun decodeBase64(text: String): ByteArray? =
        runCatching { Base64.getMimeDecoder().decode(text) }.getOrNull()
}
