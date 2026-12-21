package com.reader.app.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Формат файла для выгрузки цитат и закладок. */
enum class NotesExportFormat(val extension: String, val mimeType: String) {
    Txt("txt", "text/plain"),
    Csv("csv", "text/csv"),
}

/** Одна строка выгрузки: цитата с данными книги, меток и комментария. */
data class QuoteExportItem(
    val bookTitle: String,
    val author: String?,
    val text: String,
    val colors: List<String>,
    val chapter: Int,
    val paragraph: Int,
    val createdAt: Long,
    val comment: String,
)

/** Формирует текст выгрузки всех цитат (TXT или CSV) без привязки к Android. */
object QuoteExport {

    fun render(
        format: NotesExportFormat,
        quotes: Map<String, List<Quote>>,
        books: List<Book>,
        colorNames: Map<QuoteColor, String>,
        deletedBookLabel: String,
    ): String {
        val items = collect(quotes, books, colorNames, deletedBookLabel)
        return when (format) {
            NotesExportFormat.Txt -> renderTxt(items)
            NotesExportFormat.Csv -> renderCsv(items)
        }
    }

    internal fun collect(
        quotes: Map<String, List<Quote>>,
        books: List<Book>,
        colorNames: Map<QuoteColor, String>,
        deletedBookLabel: String,
    ): List<QuoteExportItem> {
        val byId = books.associateBy { it.id }
        return quotes.flatMap { (bookId, list) ->
            val book = byId[bookId]
            list.map { quote ->
                val title = book?.title?.takeIf { it.isNotBlank() }
                    ?: quote.bookTitle.takeIf { it.isNotBlank() }
                    ?: deletedBookLabel
                QuoteExportItem(
                    bookTitle = title,
                    author = book?.author?.takeIf { it.isNotBlank() },
                    text = quote.text,
                    colors = quote.displayColors.map { color -> colorNames[color] ?: color.name },
                    chapter = quote.position.chapterIndex + 1,
                    paragraph = quote.position.paragraphIndex + 1,
                    createdAt = quote.createdAt,
                    comment = quote.comment.trim(),
                )
            }
        }.sortedWith(
            compareBy<QuoteExportItem>(
                { it.bookTitle.lowercase(Locale.ROOT) },
                { it.chapter },
                { it.paragraph },
                { it.createdAt },
            ),
        )
    }

    private fun renderTxt(items: List<QuoteExportItem>): String = buildString {
        appendLine("Цитаты Мурридера")
        appendLine("Всего цитат: ${items.size}")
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
                if (item.colors.isNotEmpty()) add(item.colors.joinToString(", "))
                formatDate(item.createdAt)?.let { add(it) }
            }.joinToString(" · ")
            appendLine("[${index + 1}] $details")
            appendLine(item.text)
            if (item.comment.isNotEmpty()) {
                appendLine("Комментарий: ${item.comment}")
            }
            appendLine()
        }
    }

    private fun renderCsv(items: List<QuoteExportItem>): String = buildString {
        // BOM помогает Excel правильно открыть русский UTF-8 CSV.
        append('\uFEFF')
        appendLine(csvRow("Книга", "Автор", "Цитата", "Комментарий", "Цвета", "Глава", "Абзац", "Дата"))
        items.forEach { item ->
            appendLine(
                csvRow(
                    item.bookTitle,
                    item.author.orEmpty(),
                    item.text,
                    item.comment,
                    item.colors.joinToString(", "),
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
