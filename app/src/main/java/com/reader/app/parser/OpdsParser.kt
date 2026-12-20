package com.reader.app.parser

import com.reader.app.data.OpdsAcquisition
import com.reader.app.data.OpdsEntry
import com.reader.app.data.OpdsFeed
import com.reader.app.data.resolveUrl
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * Разбор OPDS 1.2 (Atom + opds/opensearch/dc). Пространства имён отключены,
 * префиксы тегов (`dc:publisher`) отбрасываются: нам важны только имена.
 */
object OpdsParser {

    private const val ACQUISITION_REL = "http://opds-spec.org/acquisition"
    private const val IMAGE_REL = "http://opds-spec.org/image"
    private const val THUMBNAIL_REL = "http://opds-spec.org/image/thumbnail"

    /** Служебные rel, которые не являются ссылкой на вложенный раздел. */
    private val NON_NAVIGATION_RELS = setOf(
        "self", "start", "up", "next", "previous", "first", "last", "search",
        "alternate", "related", "http://opds-spec.org/catalog",
    )

    fun parse(input: InputStream, baseUrl: String): OpdsFeed {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(normalizeXmlEntities(input), null)
        return parse(parser, baseUrl)
    }

    private val XML_BUILTIN_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")
    private val NAMED_ENTITY = Regex("&([A-Za-z][A-Za-z0-9]+);")

    /**
     * В XML допустимы только пять predefined-сущностей, но OPDS-серверы (например,
     * lib.ru) часто вставляют HTML-сущности вроде `&nbsp;` и `&mdash;`. Заменяем их
     * на числовые ссылки, сохраняя байты и кодировку исходного XML.
     */
    private fun normalizeXmlEntities(input: InputStream): InputStream {
        val bytes = input.readBytes()
        if (bytes.none { it == '&'.code.toByte() }) return ByteArrayInputStream(bytes)
        val raw = bytes.toString(Charsets.ISO_8859_1)
        val fixed = NAMED_ENTITY.replace(raw) { match ->
            val name = match.groupValues[1]
            if (name in XML_BUILTIN_ENTITIES) return@replace match.value
            val decoded = Parser.unescapeEntities(match.value, false)
            if (decoded == match.value) {
                "&amp;$name;"
            } else {
                buildString {
                    var i = 0
                    while (i < decoded.length) {
                        val codePoint = decoded.codePointAt(i)
                        append("&#").append(codePoint).append(';')
                        i += Character.charCount(codePoint)
                    }
                }
            }
        }
        return ByteArrayInputStream(fixed.toByteArray(Charsets.ISO_8859_1))
    }

    private enum class Field { None, FeedTitle, EntryTitle, EntryId, Author, Summary }

    private class EntryBuilder {
        var title: String = ""
        var id: String = ""
        val authors = mutableListOf<String>()
        var summary: String = ""
        var thumbnailUrl: String? = null
        var imageUrl: String? = null
        var navigationUrl: String? = null
        val acquisitions = mutableListOf<OpdsAcquisition>()
    }

    /** Служебные ссылки самого фида (не записи). */
    private class FeedLinks {
        var next: String? = null
        var search: String? = null
    }

    private fun parse(parser: XmlPullParser, baseUrl: String): OpdsFeed {
        var feedTitle = ""
        val feedLinks = FeedLinks()
        val entries = mutableListOf<OpdsEntry>()
        var entry: EntryBuilder? = null

        var field = Field.None
        var fieldDepth = -1
        val buffer = StringBuilder()
        var inAuthor = false

        fun startField(newField: Field) {
            field = newField
            fieldDepth = parser.depth
            buffer.clear()
        }

        fun flushField() {
            val text = buffer.toString().replace('\u00A0', ' ').trim().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) {
                val current = entry
                when (field) {
                    Field.FeedTitle -> if (feedTitle.isBlank()) feedTitle = text
                    Field.EntryTitle -> if (current != null && current.title.isBlank()) current.title = text
                    Field.EntryId -> if (current != null && current.id.isBlank()) current.id = text
                    Field.Author -> current?.authors?.add(text)
                    Field.Summary -> if (current != null && current.summary.isBlank()) current.summary = cleanHtml(text)
                    Field.None -> Unit
                }
            }
            buffer.clear()
            field = Field.None
            fieldDepth = -1
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "entry" -> entry = EntryBuilder()
                        "title" -> startField(if (entry == null) Field.FeedTitle else Field.EntryTitle)
                        "id" -> if (entry != null) startField(Field.EntryId)
                        "author" -> inAuthor = true
                        "name" -> if (inAuthor) startField(Field.Author)
                        "summary", "content" -> if (entry != null) startField(Field.Summary)
                        "link" -> readLink(parser, entry, baseUrl, feedLinks)
                    }
                }

                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> {
                    if (field != Field.None) buffer.append(parser.text)
                }

                XmlPullParser.END_TAG -> {
                    if (field != Field.None && parser.depth == fieldDepth) flushField()
                    when (parser.name.substringAfter(':')) {
                        "author" -> inAuthor = false
                        "entry" -> {
                            entry?.let { entries += it.build() }
                            entry = null
                        }
                    }
                }
            }
            event = parser.next()
        }

        return OpdsFeed(
            title = feedTitle,
            entries = entries,
            nextUrl = feedLinks.next,
            searchUrl = feedLinks.search,
        )
    }

    private fun readLink(
        parser: XmlPullParser,
        entry: EntryBuilder?,
        baseUrl: String,
        feedLinks: FeedLinks,
    ) {
        val href = parser.getAttributeValue(null, "href") ?: return
        val rel = parser.getAttributeValue(null, "rel").orEmpty()
        val type = parser.getAttributeValue(null, "type").orEmpty()
        val title = parser.getAttributeValue(null, "title")
        val url = resolveUrl(baseUrl, href)
        // В Atom rel может содержать несколько разделённых пробелами значений.
        val rels = rel.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

        if (entry == null) {
            if ("next" in rels) feedLinks.next = url
            if ("search" in rels) feedLinks.search = url
            return
        }
        val isAcquisition = rels.any { it == ACQUISITION_REL || it.startsWith("$ACQUISITION_REL/") }
        val isNavigation = rels.contains("subsection") ||
            (type.contains("atom+xml", ignoreCase = true) &&
                rels.none { it in NON_NAVIGATION_RELS })
        when {
            isAcquisition ->
                entry.acquisitions += OpdsAcquisition(url, type, title?.takeIf { it.isNotBlank() })

            THUMBNAIL_REL in rels -> entry.thumbnailUrl = url
            IMAGE_REL in rels -> entry.imageUrl = url
            isNavigation -> if (entry.navigationUrl == null) entry.navigationUrl = url
        }
    }

    private fun EntryBuilder.build(): OpdsEntry {
        val acquisitionUrls = acquisitions.map { it.url }
        return OpdsEntry(
            id = id.ifBlank { navigationUrl ?: acquisitionUrls.firstOrNull() ?: title },
            title = title,
            author = authors.joinToString(", ").ifBlank { null },
            summary = summary.ifBlank { null },
            coverUrl = thumbnailUrl ?: imageUrl,
            navigationUrl = navigationUrl,
            acquisitions = acquisitions,
        )
    }

    /** Описания в OPDS часто размечены HTML: оставляем только текст. */
    private fun cleanHtml(text: String): String =
        if (text.contains('<') || text.contains('&')) Jsoup.parse(text).text() else text

    /**
     * Шаблон поиска из OpenSearch-описания: `<Url template="...{searchTerms}..."/>`.
     * Предпочитаем Atom-шаблон, но подойдёт любой с подстановкой запроса.
     */
    fun parseSearchTemplate(input: InputStream): String? {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(normalizeXmlEntities(input), null)
        var fallback: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "Url") {
                val template = parser.getAttributeValue(null, "template")
                val type = parser.getAttributeValue(null, "type").orEmpty()
                if (template != null && template.contains("{searchTerms}")) {
                    if (type.contains("atom+xml")) return template
                    if (fallback == null) fallback = template
                }
            }
            event = parser.next()
        }
        return fallback
    }
}
