package com.reader.app.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile

object EpubParser {

    /** Ограничение на одну картинку, чтобы не вычитывать в память гигантские файлы. */
    private const val MAX_IMAGE_BYTES = 20L * 1024 * 1024

    fun parse(file: File, fallbackTitle: String? = null): ParsedBook {
        ZipFile(file).use { zip ->
            val opfPath = findOpfPath(zip) ?: error("В EPUB не найден OPF-файл")
            val opfDir = opfPath.substringBeforeLast('/', "")
            val opfEntry = zip.getEntry(opfPath) ?: error("Не удалось открыть OPF")
            val opf = zip.getInputStream(opfEntry).use {
                Jsoup.parse(it, "UTF-8", "", Parser.xmlParser())
            }

            val metadata = opf.getElementsByTag("metadata").firstOrNull()
            val title = metadata?.childElementsWithLocalName("title")?.firstOrNull()?.text()?.trim()
                ?.ifBlank { null }
            val author = metadata?.childElementsWithLocalName("creator")?.firstOrNull()?.text()?.trim()
                ?.ifBlank { null }

            val manifest = mutableMapOf<String, Pair<String, String>>()
            val mediaTypes = mutableMapOf<String, String>()
            opf.getElementsByTag("item").forEach { item ->
                val id = item.attr("id")
                val href = item.attr("href")
                val mediaType = item.attr("media-type")
                if (id.isNotEmpty() && href.isNotEmpty()) {
                    manifest[id] = href to mediaType
                    mediaTypes[resolve(opfDir, href)] = mediaType
                }
            }

            val chapters = mutableListOf<ParsedBook.Chapter>()
            for (itemref in opf.getElementsByTag("itemref")) {
                val idref = itemref.attr("idref")
                val (href, mediaType) = manifest[idref] ?: continue
                if (mediaType != "application/xhtml+xml" && mediaType != "text/html") continue

                val chapterPath = resolve(opfDir, href)
                val entry = zip.getEntry(chapterPath) ?: continue
                val html = zip.getInputStream(entry).use { Jsoup.parse(it, "UTF-8", "") }
                val body = html.body() ?: continue

                val chapterDir = chapterPath.substringBeforeLast('/', "")
                val paragraphs = mutableListOf<String>()
                val images = mutableListOf<ChapterImage>()
                val noteLinks = mutableListOf<NoteLink>()
                val headings = mutableListOf<Int>()
                HtmlTextExtractor.extract(
                    element = body,
                    out = paragraphs,
                    images = images,
                    resolveImage = { img -> resolveEpubImage(zip, img, chapterDir, mediaTypes) },
                    links = noteLinks,
                    resolveLink = { anchor, paragraphIndex, start, end ->
                        resolveEpubLink(anchor, chapterPath, chapterDir, paragraphIndex, start, end)
                    },
                    headings = headings,
                )
                if (paragraphs.isEmpty() && images.isEmpty()) continue

                val chapterTitle = headings.firstOrNull()
                    ?.let { paragraphs.getOrNull(it) }
                    ?.ifBlank { null }
                    ?: html.getElementsByTag("title").firstOrNull()
                        ?.text()
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                        ?.ifBlank { null }
                        // В некоторых EPUB <title> повторяет название книги на каждой странице:
                        // такое название не помогает понять, какая это глава.
                        ?.takeIf { title == null || !it.equals(title, ignoreCase = true) }

                if (HtmlTextExtractor.dropDuplicateHeading(paragraphs, chapterTitle)) {
                    // Абзац удалили — якоря картинок и примечаний сдвигаются на один.
                    val shiftedImages = images.map { it.copy(afterParagraph = (it.afterParagraph - 1).coerceAtLeast(0)) }
                    images.clear()
                    images.addAll(shiftedImages)

                    val shiftedLinks = noteLinks
                        .map { it.copy(paragraphIndex = it.paragraphIndex - 1) }
                        .filter { it.paragraphIndex >= 0 }
                    noteLinks.clear()
                    noteLinks.addAll(shiftedLinks)

                    val shiftedHeadings = headings.map { it - 1 }.filter { it >= 0 }
                    headings.clear()
                    headings.addAll(shiftedHeadings)
                }
                if (paragraphs.isEmpty() && images.isEmpty()) continue

                chapters += ParsedBook.Chapter(
                    title = chapterTitle,
                    paragraphs = paragraphs,
                    images = images,
                    noteLinks = noteLinks,
                    headingParagraphs = headings.toList(),
                )
            }

            return ParsedBook(
                title = title ?: fallbackTitle ?: file.nameWithoutExtension,
                author = author,
                chapters = chapters,
            )
        }
    }

    private fun resolveEpubImage(
        zip: ZipFile,
        img: Element,
        chapterDir: String,
        mediaTypes: Map<String, String>,
    ): ChapterImage? {        val src = img.attr("src")
            .ifBlank { img.attr("xlink:href") }
            .ifBlank { img.attr("href") }
        if (src.isBlank() || src.startsWith("data:")) return null

        val path = resolve(chapterDir, src)
        val entry = zip.getEntry(path) ?: return null
        if (entry.size > MAX_IMAGE_BYTES) return null
        val bytes = zip.getInputStream(entry).use { it.readBytes() }
        val (width, height) = ImageInfo.dimensions(bytes) ?: return null

        return ChapterImage(
            sourceRef = path,
            afterParagraph = 0,
            width = width,
            height = height,
            mediaType = mediaTypes[path] ?: ImageInfo.mediaType(bytes),
            alt = img.attr("alt").ifBlank { null },
        )
    }

    internal fun findOpfPath(zip: ZipFile): String? {
        val container = zip.getEntry("META-INF/container.xml")
        if (container != null) {
            zip.getInputStream(container).use { input ->
                Jsoup.parse(input, "UTF-8", "", Parser.xmlParser())
                    .selectFirst("rootfile")?.attr("full-path")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
            }
        }
        return zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf") }?.name
    }

    private fun Element.childElementsWithLocalName(name: String): List<Element> =
        children().filter { it.localName() == name }

    private fun Element.localName(): String = tagName().substringAfterLast(':')

    /** Ссылка на примечание внутри книги: разрешаем её путь относительно главы. */
    private fun resolveEpubLink(
        anchor: Element,
        chapterPath: String,
        chapterDir: String,
        paragraphIndex: Int,
        start: Int,
        end: Int,
    ): NoteLink? {
        val href = anchor.attr("href")
        if (href.isBlank() || '#' !in href) return null
        if (href.startsWith("http", true) || href.startsWith("mailto:", true)) return null
        val pathPart = href.substringBefore('#')
        val fragment = href.substringAfter('#')
        val path = if (pathPart.isEmpty()) chapterPath else resolve(chapterDir, pathPart)
        return NoteLink(paragraphIndex, start, end, "$path#$fragment")
    }

    internal fun resolve(baseDir: String, href: String): String {
        val decoded = URLDecoder.decode(href, "UTF-8")
        val parts = (if (baseDir.isEmpty()) emptyList() else baseDir.split('/')) + decoded.split('/')
        val stack = ArrayDeque<String>()
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> stack.removeLastOrNull()
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }
}
