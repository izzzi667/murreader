package com.reader.app.parser

import org.jsoup.nodes.Element

/**
 * Достаёт абзацы текста из HTML-дерева: блочные элементы превращаются в абзацы,
 * вложенные обёртки (div, span) обходятся рекурсивно.
 *
 * Если передан [resolveImage], попутно собираются картинки: каждая привязывается
 * к числу уже собранных абзацев (то есть встаёт перед абзацем своего блока).
 */
internal object HtmlTextExtractor {

    private val BLOCK_TAGS = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "blockquote", "pre", "td", "th", "dd", "dt", "figcaption",
    )

    private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val HEADING_CLASS = Regex("^(title\\d*|subtitle\\d*|heading\\d*)$")

    /** Классы вроде title1..title6/subtitle часто используют вместо h1–h6 в EPUB. */
    private fun isHeadingClass(element: Element): Boolean =
        element.classNames().any { HEADING_CLASS.matches(it.lowercase()) }

    fun extract(
        element: Element,
        out: MutableList<String> = mutableListOf(),
        images: MutableList<ChapterImage> = mutableListOf(),
        resolveImage: ((Element) -> ChapterImage?)? = null,
        links: MutableList<NoteLink> = mutableListOf(),
        resolveLink: ((Element, paragraphIndex: Int, start: Int, end: Int) -> NoteLink?)? = null,
        headings: MutableList<Int>? = null,
        anchors: MutableMap<String, Int>? = null,
    ): MutableList<String> {
        walk(
            element, out, images, resolveImage, links, resolveLink, headings, anchors,
            inheritedHeading = false,
        )
        return out
    }

    private fun normalizedText(element: Element): String =
        element.text().replace('\u00A0', ' ').trim().replace(Regex("\\s+"), " ")

    private fun walk(
        element: Element,
        out: MutableList<String>,
        images: MutableList<ChapterImage>,
        resolveImage: ((Element) -> ChapterImage?)?,
        links: MutableList<NoteLink>,
        resolveLink: ((Element, paragraphIndex: Int, start: Int, end: Int) -> NoteLink?)?,
        headings: MutableList<Int>?,
        anchors: MutableMap<String, Int>?,
        inheritedHeading: Boolean,
    ) {
        val tag = element.normalName()
        val elementId = element.id().takeIf { it.isNotEmpty() }
        if (anchors != null && elementId != null) anchors[elementId] = out.size
        if (tag == "img" || tag == "image") {
            resolveImage?.invoke(element)?.let { images += it.copy(afterParagraph = out.size) }
            return
        }
        if (tag in BLOCK_TAGS) {
            val paragraphIndex = out.size
            if (anchors != null) {
                element.select("[id]").forEach { child ->
                    child.id().takeIf { it.isNotEmpty() }?.let { anchors[it] = paragraphIndex }
                }
            }
            collectImages(element, paragraphIndex, images, resolveImage)
            val text = normalizedText(element)
            if (text.isNotEmpty()) {
                if (inheritedHeading || tag in HEADING_TAGS || isHeadingClass(element)) {
                    headings?.add(paragraphIndex)
                }
                out += text
                if (resolveLink != null) {
                    collectLinks(element, text).forEach { (anchor, start, end) ->
                        resolveLink.invoke(anchor, paragraphIndex, start, end)?.let { links += it }
                    }
                }
            }
            return
        }
        if (element.children().isEmpty()) {
            // Листовой элемент без вложенных тегов: забираем его собственный текст.
            val text = normalizedText(element)
            if (text.isNotEmpty()) {
                if (inheritedHeading || isHeadingClass(element)) headings?.add(out.size)
                out += text
            }
            return
        }
        val childHeading = inheritedHeading || isHeadingClass(element)
        element.children().forEach {
            walk(it, out, images, resolveImage, links, resolveLink, headings, anchors, childHeading)
        }
    }

    /** Ссылки внутри блока: текст ссылки ищем в уже нормализованном тексте абзаца. */
    private fun collectLinks(block: Element, text: String): List<Triple<Element, Int, Int>> {
        val result = mutableListOf<Triple<Element, Int, Int>>()
        var searchFrom = 0
        block.select("a[href]").forEach { anchor ->
            val label = normalizedText(anchor)
            if (label.isEmpty()) return@forEach
            val start = text.indexOf(label, searchFrom)
            if (start >= 0) {
                searchFrom = start + label.length
                result += Triple(anchor, start, start + label.length)
            }
        }
        return result
    }

    /** Картинки внутри блока: в порядке документа, все перед текстом этого блока. */
    private fun collectImages(
        element: Element,
        anchor: Int,
        images: MutableList<ChapterImage>,
        resolveImage: ((Element) -> ChapterImage?)?,
    ) {
        if (resolveImage == null) return
        element.children().forEach { child ->
            val tag = child.normalName()
            if (tag == "img" || tag == "image") {
                resolveImage.invoke(child)?.let { images += it.copy(afterParagraph = anchor) }
            } else {
                collectImages(child, anchor, images, resolveImage)
            }
        }
    }

    /** Убирает первый абзац, если он повторяет заголовок главы. Возвращает true, если убрали. */
    fun dropDuplicateHeading(paragraphs: MutableList<String>, heading: String?): Boolean {
        if (heading != null && paragraphs.firstOrNull() == heading) {
            paragraphs.removeAt(0)
            return true
        }
        return false
    }
}
