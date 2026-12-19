package com.reader.app.parser

import com.reader.app.data.BookFormat
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.util.zip.ZipFile

/** Достаёт текст примечания по ссылке из книги (когда он не был извлечён при разборе). */
object BookNotes {

    /**
     * [target] для EPUB — «путь#id», для HTML — «#id».
     * Для FB2 текст уже лежит в [NoteLink.noteText], сюда он не попадает.
     */
    fun load(file: File, format: BookFormat, target: String): String? = when (format) {
        BookFormat.EPUB -> {
            val path = target.substringBefore('#')
            val id = target.substringAfter('#', "")
            ZipFile(file).use { zip ->
                val entry = zip.getEntry(path) ?: return null
                val document = zip.getInputStream(entry).use { Jsoup.parse(it, "UTF-8", "") }
                noteText(document, id)
            }
        }

        BookFormat.HTML -> {
            val document = file.inputStream().use { Jsoup.parse(it, null, "") }
            noteText(document, target.substringAfter('#', ""))
        }

        else -> null
    }

    private fun noteText(document: Document, id: String): String? {
        if (id.isEmpty()) return null
        val element = document.getElementById(id) ?: return null
        var text = element.text().trim()
        if (text.isEmpty()) text = element.parent()?.text()?.trim().orEmpty()
        return text.ifEmpty { null }
    }
}
