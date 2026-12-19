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

    fun extract(
        element: Element,
        out: MutableList<String> = mutableListOf(),
        images: MutableList<ChapterImage> = mutableListOf(),
        resolveImage: ((Element) -> ChapterImage?)? = null,
    ): MutableList<String> {
        walk(element, out, images, resolveImage)
        return out
    }

    private fun walk(
        element: Element,
        out: MutableList<String>,
        images: MutableList<ChapterImage>,
        resolveImage: ((Element) -> ChapterImage?)?,
    ) {
        val tag = element.normalName()
        if (tag == "img" || tag == "image") {
            resolveImage?.invoke(element)?.let { images += it.copy(afterParagraph = out.size) }
            return
        }
        if (tag in BLOCK_TAGS) {
            collectImages(element, out.size, images, resolveImage)
            val text = element.text().trim().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) out += text
            return
        }
        if (element.children().isEmpty()) {
            // Листовой элемент без вложенных тегов: забираем его собственный текст.
            val text = element.text().trim().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) out += text
            return
        }
        element.children().forEach { walk(it, out, images, resolveImage) }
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

    /** Убирает первый абзац, если он повторяет заголовок главы. */
    fun dropDuplicateHeading(paragraphs: MutableList<String>, heading: String?): MutableList<String> {
        if (heading != null && paragraphs.firstOrNull() == heading) paragraphs.removeAt(0)
        return paragraphs
    }
}
