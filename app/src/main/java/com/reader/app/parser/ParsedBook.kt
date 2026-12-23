package com.reader.app.parser

/** Диапазон жирного/курсивного текста внутри абзаца. */
data class ParagraphFormat(
    val paragraphIndex: Int,
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
)

data class ParsedBook(
    val title: String,
    val author: String?,
    val chapters: List<Chapter>,
    /** Оглавление книги (EPUB NCX/nav) с вложенностью; пусто — строим по главам. */
    val toc: List<TocEntry> = emptyList(),
) {
    data class Chapter(
        val title: String?,
        val paragraphs: List<String>,
        /** Иллюстрации главы, привязанные к абзацам. */
        val images: List<ChapterImage> = emptyList(),
        /** Ссылки на примечания внутри абзацев. */
        val noteLinks: List<NoteLink> = emptyList(),
        /** Индексы абзацев-подзаголовков (h1–h6, subtitle FB2). */
        val headingParagraphs: List<Int> = emptyList(),
        /** Жирный/курсив внутри абзацев (FB2 emphasis/strong). */
        val paragraphFormats: List<ParagraphFormat> = emptyList(),
        /** Абзацы титульного блока книги (<body><title>): чуть крупнее и по центру. */
        val frontMatterParagraphs: List<Int> = emptyList(),
    )

    /** Оценка числа страниц для отображения прогресса «страница/всего». */
    fun estimatedPageCount(): Int {
        val chars = chapters.sumOf { chapter ->
            (chapter.title?.length ?: 0) + chapter.paragraphs.sumOf { it.length }
        }
        return ((chars + CHARS_PER_PAGE - 1) / CHARS_PER_PAGE).coerceAtLeast(1)
    }

    companion object {
        /** Условный объём одной страницы для стабильного счётчика страниц. */
        const val CHARS_PER_PAGE = 1800
    }
}

/**
 * Пункт оглавления: название, позиция в книге и уровень вложенности
 * (0 — глава верхнего уровня, 1 — её раздел и т. д.).
 */
data class TocEntry(
    val title: String,
    val chapterIndex: Int,
    val paragraphIndex: Int = 0,
    val depth: Int = 0,
)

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
