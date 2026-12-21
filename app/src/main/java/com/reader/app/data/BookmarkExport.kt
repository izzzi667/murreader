package com.reader.app.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Одна строка выгрузки: закладка с данными книги и комментарием. */
data class BookmarkExportItem(
    val bookTitle: String,
    val author: String?,
    val name: String,
    val comment: String,
    val chapter: Int,
    val paragraph: Int,
    val createdAt: Long,
)

/** Формирует текст выгрузки всех закладок (TXT или CSV) без привязки к Android. */
object BookmarkExport {

    fun render(
        format: NotesExportFormat,
        bookmarks: Map<String, List<Bookmark>>,
        books: List<Book>,
        deletedBookLabel: String,
    ): String {
        val items = collect(bookmarks, books, deletedBookLabel)
        return when (format) {
            NotesExportFormat.Txt -> renderTxt(items)
            NotesExportFormat.Csv -> renderCsv(items)
        }
    }

    internal fun collect(
        bookmarks: Map<String, List<Bookmark>>,
        books: List<Book>,
        deletedBookLabel: String,
    ): List<BookmarkExportItem> {
        val byId = books.associateBy { it.id }
        return bookmarks.flatMap { (bookId, list) ->
            val book = byId[bookId]
            list.map { bookmark ->
                val title = book?.title?.takeIf { it.isNotBlank() }
                    ?: bookmark.bookTitle.takeIf { it.isNotBlank() }
                    ?: deletedBookLabel
                BookmarkExportItem(
                    bookTitle = title,
                    author = book?.author?.takeIf { it.isNotBlank() },
                    name = bookmark.preview.trim(),
                    comment = bookmark.comment.trim(),
                    chapter = bookmark.position.chapterIndex + 1,
                    paragraph = bookmark.position.paragraphIndex + 1,
                    createdAt = bookmark.createdAt,
                )
            }
        }.sortedWith(
            compareBy<BookmarkExportItem>(
                { it.bookTitle.lowercase(Locale.ROOT) },
                { it.chapter },
                { it.paragraph },
                { it.createdAt },
            ),
        )
    }

    private fun renderTxt(items: List<BookmarkExportItem>): String = buildString {
        appendLine("Закладки Мурридера")
        appendLine("Всего закладок: ${items.size}")
        appendLine()
        var currentBook: String? = null
        var currentAuthor: String? = null
        items.forEachIndexed { index, item ->
            if (item.bookTitle != currentBook || item.author != currentAuthor) {
                currentBook = item.bookTitle
                currentAuthor = item.author
                appendLine("=== ${item.bookTitle}${item.author?.let { " — $it" }.orEmpty()} ===")
                appendLine()
            }
            val details = buildList {
                add("Глава ${item.chapter}, абзац ${item.paragraph}")
                formatDate(item.createdAt)?.let { add(it) }
            }.joinToString(" · ")
            appendLine("[${index + 1}] $details")
            if (item.name.isNotEmpty()) appendLine(item.name)
            if (item.comment.isNotEmpty()) {
                appendLine("Комментарий: ${item.comment}")
            }
            appendLine()
        }
    }

    private fun renderCsv(items: List<BookmarkExportItem>): String = buildString {
        // BOM помогает Excel правильно открыть русский UTF-8 CSV.
        append('\uFEFF')
        appendLine(csvRow("Книга", "Автор", "Закладка", "Комментарий", "Глава", "Абзац", "Дата"))
        items.forEach { item ->
            appendLine(
                csvRow(
                    item.bookTitle,
                    item.author.orEmpty(),
                    item.name,
                    item.comment,
                    item.chapter.toString(),
                    item.paragraph.toString(),
                    formatDate(item.createdAt).orEmpty(),
                ),
            )
        }
    }

    private fun csvRow(vararg fields: String): String =
        fields.joinToString(",") { field ->
            "\"" + field.replace("\"", "\"\"") + "\""
        }

    private fun formatDate(timestamp: Long): String? {
        if (timestamp <= 0L) return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timestamp))
        }.getOrNull()
    }
}
