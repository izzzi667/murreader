package com.reader.app.parser

data class ParsedBook(
    val title: String,
    val author: String?,
    val chapters: List<Chapter>,
) {
    data class Chapter(
        val title: String?,
        val paragraphs: List<String>,
        /** Иллюстрации главы, привязанные к абзацам. */
        val images: List<ChapterImage> = emptyList(),
    )
}

/**
 * Картинка внутри главы.
 *
 * [sourceRef] хранит ссылку на изображение внутри книги: путь записи в ZIP (EPUB),
 * id элемента `<binary>` (FB2), индекс записи (MOBI). Сами байты не держим в модели.
 * [afterParagraph] — якорь: картинка показывается после абзаца с этим номером
 * (0 — перед первым абзацем).
 */
data class ChapterImage(
    val sourceRef: String,
    val afterParagraph: Int,
    val width: Int,
    val height: Int,
    val mediaType: String,
    val alt: String? = null,
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height else 1f
}
