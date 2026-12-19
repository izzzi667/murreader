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
        /** Ссылки на примечания внутри абзацев. */
        val noteLinks: List<NoteLink> = emptyList(),
    )
}

/**
 * Ссылка-примечание в тексте: диапазон символов абзаца [paragraphIndex].
 *
 * [noteText] заполнен, если текст примечания удалось достать сразу при разборе (FB2);
 * иначе текст достаётся по [target] при открытии (EPUB/HTML: «путь#id»).
 */
data class NoteLink(
    val paragraphIndex: Int,
    val start: Int,
    val end: Int,
    val target: String,
    val noteText: String? = null,
) {
    val range: IntRange get() = start until end

    /** Попадание тапа: край диапазона включён, чтобы легко попасть по мелкому маркеру. */
    fun contains(offset: Int): Boolean = offset in start..end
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
