package com.reader.app.parser

import org.jsoup.nodes.Element

/**
 * Достаёт абзацы текста из HTML-дерева: блочные элементы превращаются в абзацы,
 * вложенные обёртки (div, span) обходятся рекурсивно.
 */
internal object HtmlTextExtractor {

    private val BLOCK_TAGS = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "blockquote", "pre", "td", "th", "dd", "dt", "figcaption",
    )

    fun extract(element: Element, out: MutableList<String> = mutableListOf()): MutableList<String> {
        if (element.normalName() in BLOCK_TAGS) {
            val text = element.text().trim().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) out += text
            return out
        }
        if (element.children().isEmpty()) {
            // Листовой элемент без вложенных тегов: забираем его собственный текст.
            val text = element.text().trim().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) out += text
            return out
        }
        element.children().forEach { extract(it, out) }
        return out
    }

    /** Убирает первый абзац, если он повторяет заголовок главы. */
    fun dropDuplicateHeading(paragraphs: MutableList<String>, heading: String?): MutableList<String> {
        if (heading != null && paragraphs.firstOrNull() == heading) paragraphs.removeAt(0)
        return paragraphs
    }
}
