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

    /** Служебные заголовки, которые генераторы EPUB ставят страницам без названия. */
    private val GENERIC_TITLES = setOf(
        "неизвестный", "неизвестно", "без названия", "без названия.",
        "unknown", "untitled", "no title", "cover", "обложка",
        "table of contents", "содержание", "оглавление",
    )

    private data class DocumentContent(
        val path: String,
        val paragraphs: List<String>,
        val images: List<ChapterImage>,
        val noteLinks: List<NoteLink>,
        val headings: List<Int>,
        val anchors: Map<String, Int>,
        val htmlTitle: String?,
    )

    private data class RawTocEntry(
        val title: String,
        val path: String?,
        val fragment: String?,
        val children: MutableList<RawTocEntry> = mutableListOf(),
    )

    private data class DocSpan(
        val path: String,
        val start: Int,
        val end: Int,
        val paragraphStart: Int,
    )

    private data class ChapterStart(
        val docIndex: Int,
        val localParagraph: Int,
        val title: String?,
    )

    private class ChapterBuilder(var title: String?) {
        val paragraphs = mutableListOf<String>()
        val images = mutableListOf<ChapterImage>()
        val noteLinks = mutableListOf<NoteLink>()
        val headings = mutableListOf<Int>()
        val spans = mutableListOf<DocSpan>()
        var droppedHeading = false

        fun hasContent(): Boolean = paragraphs.isNotEmpty() || images.isNotEmpty()

        fun append(doc: DocumentContent, start: Int, end: Int) {
            if (start >= end && doc.paragraphs.isNotEmpty()) return
            val paragraphOffset = paragraphs.size
            if (start < end) paragraphs += doc.paragraphs.subList(start, end)

            val includeDocEnd = end >= doc.paragraphs.size
            doc.images.forEach { img ->
                val anchor = img.afterParagraph
                val inRange = anchor in start until end || (includeDocEnd && anchor == end)
                if (inRange) {
                    images += img.copy(
                        afterParagraph = (anchor - start + paragraphOffset).coerceAtLeast(0),
                    )
                }
            }
            doc.noteLinks.forEach { link ->
                if (link.paragraphIndex in start until end) {
                    noteLinks += link.copy(
                        paragraphIndex = link.paragraphIndex - start + paragraphOffset,
                    )
                }
            }
            doc.headings.forEach { heading ->
                if (heading in start until end) {
                    headings += heading - start + paragraphOffset
                }
            }
            spans += DocSpan(doc.path, start, end, paragraphOffset)
        }

        /** Убирает первый абзац, если он повторяет название главы. */
        fun dropDuplicateHeading() {
            val chapterTitle = title?.trim() ?: return
            if (paragraphs.firstOrNull()?.trim() != chapterTitle) return
            paragraphs.removeAt(0)
            for (index in images.indices) {
                images[index] = images[index].copy(
                    afterParagraph = (images[index].afterParagraph - 1).coerceAtLeast(0),
                )
            }
            val shiftedLinks = noteLinks
                .map { it.copy(paragraphIndex = it.paragraphIndex - 1) }
                .filter { it.paragraphIndex >= 0 }
            noteLinks.clear()
            noteLinks.addAll(shiftedLinks)
            val shiftedHeadings = headings.map { it - 1 }.filter { it >= 0 }
            headings.clear()
            headings.addAll(shiftedHeadings)
            droppedHeading = true
        }

        fun build(): ParsedBook.Chapter = ParsedBook.Chapter(
            title = title,
            paragraphs = paragraphs.toList(),
            images = images.toList(),
            noteLinks = noteLinks.toList(),
            headingParagraphs = headings.toList(),
        )
    }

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

            val documents = mutableListOf<DocumentContent>()
            for (itemref in opf.getElementsByTag("itemref")) {
                val idref = itemref.attr("idref")
                val (href, mediaType) = manifest[idref] ?: continue
                if (mediaType != "application/xhtml+xml" && mediaType != "text/html") continue

                val chapterPath = resolve(opfDir, href)
                val entry = zip.getEntry(chapterPath) ?: continue
                val html = zip.getInputStream(entry).use { Jsoup.parse(it, "UTF-8", "") }
                val body = html.body() ?: continue
                if (isFootnoteDocument(body)) continue

                val chapterDir = chapterPath.substringBeforeLast('/', "")
                val paragraphs = mutableListOf<String>()
                val images = mutableListOf<ChapterImage>()
                val noteLinks = mutableListOf<NoteLink>()
                val headings = mutableListOf<Int>()
                val anchors = mutableMapOf<String, Int>()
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
                    anchors = anchors,
                )
                if (paragraphs.isEmpty() && images.isEmpty()) continue

                val htmlTitle = html.getElementsByTag("title").firstOrNull()
                    ?.text()
                    ?.replace('\u00A0', ' ')
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    ?.ifBlank { null }
                documents += DocumentContent(
                    path = chapterPath,
                    paragraphs = paragraphs.toList(),
                    images = images.toList(),
                    noteLinks = noteLinks.toList(),
                    headings = headings.toList(),
                    anchors = anchors.toMap(),
                    htmlTitle = htmlTitle,
                )
            }

            val tocTree = parseEpubToc(zip, opf, manifest, opfDir)
            val tocRoots = chapterRoots(tocTree, title)
            val flatToc = mutableListOf<Pair<RawTocEntry, Int>>()
            fun flatten(entries: List<RawTocEntry>, depth: Int) {
                entries.forEach { entry ->
                    if (entry.title.isNotBlank()) flatToc += entry to depth
                    flatten(entry.children, depth + 1)
                }
            }
            flatten(tocRoots, 0)

            val docsByPath = documents.withIndex().associate { it.value.path to it.index }
            val tocStarts = buildList {
                var lastDoc = -1
                var lastParagraph = -1
                for (entry in chapterStartEntries(tocRoots)) {
                    if (entry.title.isBlank()) continue
                    val location = locateTocEntry(entry, documents, docsByPath) ?: continue
                    val (docIndex, paragraphIndex) = location
                    if (docIndex < lastDoc ||
                        (docIndex == lastDoc && paragraphIndex <= lastParagraph)
                    ) {
                        continue
                    }
                    add(ChapterStart(docIndex, paragraphIndex, entry.title))
                    lastDoc = docIndex
                    lastParagraph = paragraphIndex
                }
            }
            val starts = tocStarts.ifEmpty {
                documents.mapIndexedNotNull { index, doc ->
                    if (doc.paragraphs.isEmpty()) return@mapIndexedNotNull null
                    ChapterStart(index, 0, fallbackChapterTitle(doc, title))
                }
            }

            val builders = assembleChapters(documents, starts).mapNotNull { builder ->
                builder.dropDuplicateHeading()
                builder.takeIf { it.hasContent() }
            }
            val chapters = builders.map { it.build() }
            val toc = if (tocStarts.isNotEmpty()) {
                flatToc.mapNotNull { (entry, depth) ->
                    resolveTocEntry(entry, depth, documents, docsByPath, builders)
                }
            } else {
                emptyList()
            }

            return ParsedBook(
                title = title ?: fallbackTitle ?: file.nameWithoutExtension,
                author = author,
                chapters = chapters,
                toc = toc,
            )
        }
    }

    private fun assembleChapters(
        documents: List<DocumentContent>,
        starts: List<ChapterStart>,
    ): List<ChapterBuilder> {
        val chapters = mutableListOf<ChapterBuilder>()
        var current = ChapterBuilder(null)
        var started = false
        val startsByDoc = starts.groupBy { it.docIndex }

        documents.forEachIndexed { docIndex, doc ->
            val docStarts = startsByDoc[docIndex].orEmpty().sortedBy { it.localParagraph }
            var cursor = 0
            for (start in docStarts) {
                val at = start.localParagraph.coerceIn(cursor, doc.paragraphs.size)
                if (at > cursor) current.append(doc, cursor, at)
                if (!started) {
                    current.title = start.title
                    started = true
                } else {
                    chapters += current
                    current = ChapterBuilder(start.title)
                }
                cursor = at
            }
            if (cursor < doc.paragraphs.size || doc.paragraphs.isEmpty()) {
                current.append(doc, cursor, doc.paragraphs.size)
            }
        }
        if (current.title != null || current.hasContent()) chapters += current
        return chapters
    }

    private fun locateTocEntry(
        entry: RawTocEntry,
        documents: List<DocumentContent>,
        docsByPath: Map<String, Int>,
    ): Pair<Int, Int>? {
        val path = entry.path ?: return null
        val docIndex = docsByPath[path] ?: return null
        val doc = documents[docIndex]
        val local = entry.fragment
            ?.let { doc.anchors[it] }
            ?: 0
        return docIndex to local.coerceIn(0, doc.paragraphs.size)
    }

    private fun resolveTocEntry(
        entry: RawTocEntry,
        depth: Int,
        documents: List<DocumentContent>,
        docsByPath: Map<String, Int>,
        builders: List<ChapterBuilder>,
    ): TocEntry? {
        val path = entry.path ?: return null
        val docIndex = docsByPath[path] ?: return null
        val doc = documents[docIndex]
        val local = (entry.fragment?.let { doc.anchors[it] } ?: 0)
            .coerceIn(0, doc.paragraphs.size)
        val spans = builders.flatMapIndexed { chapterIndex, builder ->
            builder.spans.map { span -> Triple(chapterIndex, builder, span) }
        }
        val chosen = spans.firstOrNull { (_, _, span) ->
            span.path == path && (
                local in span.start until span.end ||
                    (span.start == span.end && local == span.start)
                )
        } ?: spans.lastOrNull { (_, _, span) ->
            span.path == path && local >= span.end
        } ?: return null
        val (chapterIndex, builder, span) = chosen
        val localClamped = local.coerceIn(span.start, span.end)
        var paragraphIndex = span.paragraphStart + (localClamped - span.start)
        if (builder.droppedHeading) paragraphIndex = (paragraphIndex - 1).coerceAtLeast(0)
        paragraphIndex = paragraphIndex.coerceIn(0, builder.paragraphs.size)
        return TocEntry(
            title = entry.title,
            chapterIndex = chapterIndex,
            paragraphIndex = paragraphIndex,
            depth = depth,
        )
    }

    private fun fallbackChapterTitle(doc: DocumentContent, bookTitle: String?): String? {
        val heading = doc.headings.firstOrNull()?.let { doc.paragraphs.getOrNull(it) }
        return sanitizeTitle(heading, bookTitle) ?: sanitizeTitle(doc.htmlTitle, bookTitle)
    }

    private fun sanitizeTitle(raw: String?, bookTitle: String?): String? {
        val value = raw?.replace('\u00A0', ' ')?.replace(Regex("\\s+"), " ")?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
        if (bookTitle != null && value.equals(bookTitle.trim(), ignoreCase = true)) return null
        if (value.lowercase().trimEnd('.') in GENERIC_TITLES) return null
        return value
    }

    private fun chapterRoots(tree: List<RawTocEntry>, bookTitle: String?): List<RawTocEntry> {
        if (tree.size != 1) return tree
        val root = tree.first()
        val rootTitle = root.title.trim()
        val wrapper = root.path == null ||
            root.children.size >= 2 && (
                rootTitle.isBlank() ||
                    rootTitle.equals(bookTitle?.trim(), ignoreCase = true) ||
                    rootTitle.lowercase() in setOf("книга", "book", "содержание", "оглавление")
                )
        return if (wrapper && root.children.isNotEmpty()) root.children else tree
    }

    /** Глубина самого глубокого узла с детьми (сам [entry] имеет глубину 0). */
    private fun deepestBranchDepth(entry: RawTocEntry): Int {
        if (entry.children.isEmpty()) return -1
        var deepest = 0
        entry.children.forEach { child ->
            deepest = maxOf(deepest, 1 + deepestBranchDepth(child))
        }
        return deepest
    }

    /**
     * Уровень глав: у каждой ветки оглавления берём самый глубокий уровень,
     * у которого ещё есть подпункты. Так «Глава → Часть» остаётся главой
     * с частями внутри, а «Том → Часть → Главы I, II…» — частями с главами
     * в оглавлении, но не сотней мелких глав.
     */
    private fun chapterStartEntries(roots: List<RawTocEntry>): List<RawTocEntry> {
        val result = mutableListOf<RawTocEntry>()
        fun collectAtDepth(entry: RawTocEntry, depth: Int, out: MutableList<RawTocEntry>) {
            if (depth <= 0) {
                out += entry
            } else {
                entry.children.forEach { collectAtDepth(it, depth - 1, out) }
            }
        }
        roots.forEach { root ->
            result += root
            val depth = deepestBranchDepth(root)
            if (depth > 0) {
                root.children.forEach { child ->
                    collectAtDepth(child, depth - 1, result)
                }
            }
        }
        return result
    }

    private fun parseEpubToc(
        zip: ZipFile,
        opf: Element,
        manifest: Map<String, Pair<String, String>>,
        opfDir: String,
    ): List<RawTocEntry> {
        val spineToc = opf.getElementsByTag("spine").firstOrNull()?.attr("toc").orEmpty()
        val ncxHref = manifest[spineToc]?.first
            ?: opf.getElementsByTag("item")
                .firstOrNull { it.attr("media-type") == "application/x-dtbncx+xml" }
                ?.attr("href")
            ?: return emptyList()
        val ncxPath = resolve(opfDir, ncxHref)
        val entry = zip.getEntry(ncxPath) ?: return emptyList()
        val ncxDir = ncxPath.substringBeforeLast('/', "")
        val document = zip.getInputStream(entry).use {
            Jsoup.parse(it, "UTF-8", "", Parser.xmlParser())
        }
        val navMap = document.getElementsByTag("navMap").firstOrNull() ?: return emptyList()

        fun parseChildren(parent: Element): MutableList<RawTocEntry> {
            val result = mutableListOf<RawTocEntry>()
            parent.children().filter { it.localName() == "navPoint" }.forEach { point ->
                val label = point.children()
                    .firstOrNull { it.localName() == "navLabel" }
                    ?.text()
                    ?.replace('\u00A0', ' ')
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    .orEmpty()
                val src = point.children()
                    .firstOrNull { it.localName() == "content" }
                    ?.attr("src")
                    .orEmpty()
                val pathPart = src.substringBefore('#')
                val fragment = src.substringAfter('#', "").takeIf { it.isNotEmpty() }
                val path = pathPart.takeIf { it.isNotBlank() }?.let { resolve(ncxDir, it) }
                val decodedFragment = fragment?.let {
                    runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                }
                result += RawTocEntry(
                    title = label,
                    path = path,
                    fragment = decodedFragment,
                    children = parseChildren(point),
                )
            }
            return result
        }

        return parseChildren(navMap)
    }

    /** Документ, в котором есть только блоки сносок, в основной текст и оглавление не берём. */
    private fun isFootnoteDocument(body: Element): Boolean {
        if (body.selectFirst("dl.footnote, dl.footnotes, .footnote, .footnotes") == null) {
            return false
        }
        val copy = body.clone()
        copy.select("dl.footnote, dl.footnotes, .footnote, .footnotes, h1, h2, h3, h4, h5, h6")
            .remove()
        return copy.text().isBlank() && copy.select("img, image").isEmpty()
    }

    private fun resolveEpubImage(
        zip: ZipFile,
        img: Element,
        chapterDir: String,
        mediaTypes: Map<String, String>,
    ): ChapterImage? {
        val src = img.attr("src")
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
