package com.reader.app.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile

object EpubParser {

    fun parse(file: File): ParsedBook {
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
            opf.getElementsByTag("item").forEach { item ->
                val id = item.attr("id")
                val href = item.attr("href")
                val mediaType = item.attr("media-type")
                if (id.isNotEmpty() && href.isNotEmpty()) manifest[id] = href to mediaType
            }

            val chapters = mutableListOf<ParsedBook.Chapter>()
            for (itemref in opf.getElementsByTag("itemref")) {
                val idref = itemref.attr("idref")
                val (href, mediaType) = manifest[idref] ?: continue
                if (mediaType != "application/xhtml+xml" && mediaType != "text/html") continue

                val entry = zip.getEntry(resolve(opfDir, href)) ?: continue
                val html = zip.getInputStream(entry).use { Jsoup.parse(it, "UTF-8", "") }
                val body = html.body() ?: continue

                val paragraphs = HtmlTextExtractor.extract(body)
                if (paragraphs.isEmpty()) continue

                val chapterTitle = html.selectFirst("h1, h2, h3")?.text()?.trim()?.ifBlank { null }
                    ?: html.getElementsByTag("title").firstOrNull()?.text()?.trim()?.ifBlank { null }

                HtmlTextExtractor.dropDuplicateHeading(paragraphs, chapterTitle)
                if (paragraphs.isEmpty()) continue

                chapters += ParsedBook.Chapter(chapterTitle, paragraphs)
            }

            return ParsedBook(
                title = title ?: file.nameWithoutExtension,
                author = author,
                chapters = chapters,
            )
        }
    }

    private fun findOpfPath(zip: ZipFile): String? {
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

    private fun resolve(baseDir: String, href: String): String {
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
