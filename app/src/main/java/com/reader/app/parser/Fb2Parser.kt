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

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook =
        file.inputStream().use { parseStream(it, fallbackTitle ?: file.nameWithoutExtension) }

    fun parseStream(stream: InputStream, fallbackTitle: String): ParsedBook {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)
        return parseDocument(parser, fallbackTitle)
    }

    private data class PendingNoteLink(
        val chapterIndex: Int,
        val paragraphIndex: Int,
        val start: Int,
        val end: Int,
        val noteId: String,
    )

    private fun parseDocument(parser: XmlPullParser, fallbackTitle: String): ParsedBook {
        val chapters = mutableListOf<ParsedBook.Chapter>()
        var chapterTitle: String? = null
        var chapterParagraphs = mutableListOf<String>()
        val chapterHeadings = mutableListOf<Int>()

        val titleBuf = StringBuilder()
        var inTitle = false
        val paraBuf = StringBuilder()
        var inParagraph = false
        var paragraphIsHeading = false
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
        var currentAuthor = StringBuilder()
        var inAuthor = false

        var inBinary = false
        var binaryId: String? = null
        var binaryType: String? = null
        val binaryBuf = StringBuilder()

        fun flushChapter() {
            if (chapterParagraphs.isNotEmpty() || chapterTitle != null) {
                chapters += ParsedBook.Chapter(
                    title = chapterTitle,
                    paragraphs = chapterParagraphs.toList(),
                    headingParagraphs = chapterHeadings.toList(),
                )
            }
            chapterTitle = null
            chapterParagraphs = mutableListOf()
            chapterHeadings.clear()
        }

        fun flushParagraph() {
            val text = paraBuf.toString().trim().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) {
                if (paragraphIsHeading) chapterHeadings += chapterParagraphs.size
                chapterParagraphs += text
            }
            paraBuf.setLength(0)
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
                            inBody = true
                            notesBody = parser.getAttributeValue(null, "name") == "notes"
                        }
                        "section" -> {
                            sectionDepth++
                            if (sectionDepth == 1) flushChapter()
                        }
                        "coverpage" -> coverpageDepth++
                        "book-title" -> inBookTitle = true
                        "author" -> if (authors.isEmpty()) {
                            inAuthor = true
                            currentAuthor = StringBuilder()
                        }
                        "title" -> if (inBody && sectionDepth >= 1) {
                            inTitle = true
                            titleBuf.setLength(0)
                        }
                        "p", "v", "subtitle", "text-author" -> {
                            inParagraph = true
                            paragraphIsHeading = parser.name == "subtitle"
                            paraBuf.setLength(0)
                        }
                        "empty-line" -> if (inBody) chapterParagraphs += ""
                        "image" -> if (inBody && coverpageDepth == 0) {
                            val href = parser.getAttributeValue(null, "l:href")
                                ?: parser.getAttributeValue(null, "href")
                            if (href != null) addImage(href)
                        }
                        "a" -> if (inBody && inParagraph) {
                            inAnchor = true
                            anchorStart = paraBuf.length
                            anchorHref = parser.getAttributeValue(null, "l:href")
                                ?: parser.getAttributeValue(null, "href")
                        }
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
                        notesBody -> if (sectionDepth >= 1 && noteId != null && !inNoteTitle) noteBuf.append(text)
                        inBinary -> binaryBuf.append(text)
                        inBookTitle -> bookTitleBuf.append(text)
                        inAuthor -> currentAuthor.append(text).append(' ')
                        inTitle -> titleBuf.append(text)
                        inParagraph -> paraBuf.append(text)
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
                            inBody = false
                            flushChapter()
                        }
                        "section" -> {
                            sectionDepth--
                            if (sectionDepth == 0) flushChapter()
                        }
                        "coverpage" -> if (coverpageDepth > 0) coverpageDepth--
                        "book-title" -> inBookTitle = false
                        "author" -> if (inAuthor) {
                            inAuthor = false
                            val a = currentAuthor.toString().trim().replace(Regex("\\s+"), " ")
                            if (a.isNotEmpty()) authors += a
                        }
                        "title" -> if (inTitle) {
                            inTitle = false
                            val t = titleBuf.toString().trim().replace(Regex("\\s+"), " ")
                            if (t.isNotEmpty()) {
                                if (chapterParagraphs.isEmpty() && chapterTitle == null) {
                                    chapterTitle = t
                                } else {
                                    chapterHeadings += chapterParagraphs.size
                                    chapterParagraphs += t
                                }
                            }
                        }
                        "p", "v", "subtitle", "text-author" -> if (inParagraph) {
                            inParagraph = false
                            flushParagraph()
                            paragraphIsHeading = false
                        }
                        "a" -> if (inAnchor) {
                            val href = anchorHref
                            val end = paraBuf.length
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
                NoteLink(link.paragraphIndex, link.start, link.end, link.noteId, text)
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
