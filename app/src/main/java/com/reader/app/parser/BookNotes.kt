package com.reader.app.parser

import com.reader.app.data.BookFormat
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Достаёт текст примечания по ссылке из книги (когда он не был извлечён при разборе). */
object BookNotes {

    /**
     * [target] для EPUB — «путь#id», для HTML — «#id».
     * Для FB2 текст уже лежит в [NoteLink.noteText], сюда он не попадает.
     */
    fun load(file: File, format: BookFormat, target: String): String? {
        return when (format) {
            BookFormat.EPUB -> loadEpub(file, target)
            BookFormat.HTML -> {
                val document = file.inputStream().use { Jsoup.parse(it, null, "") }
                noteText(document, target.substringAfter('#', ""))
            }

            else -> null
        }
    }

    private fun loadEpub(file: File, target: String): String? {
        val path = target.substringBefore('#')
        val id = target.substringAfter('#', "")
        if (id.isEmpty()) return null
        ZipFile(file).use { zip ->
            fun from(entry: ZipEntry): String? =
                zip.getInputStream(entry).use { stream ->
                    noteText(Jsoup.parse(stream, "UTF-8", ""), id)
                }

            zip.getEntry(path)?.let { entry ->
                from(entry)?.let { return it }
            }
            // Встречаются EPUB, где ссылка ведёт не в тот файл (например,
            // notes.xhtml вместо notes1.xhtml): ищем якорь по остальным xhtml.
            val entries = zip.entries().asSequence()
                .filter { entry ->
                    !entry.isDirectory &&
                        entry.name != path &&
                        (entry.name.endsWith(".xhtml") || entry.name.endsWith(".html") ||
                            entry.name.endsWith(".htm"))
                }
                .sortedByDescending { it.name.contains("note", ignoreCase = true) }
            for (entry in entries) {
                from(entry)?.let { return it }
            }
            return null
        }
    }

    private fun noteText(document: Document, id: String): String? {
        if (id.isEmpty()) return null
        val element = document.getElementById(id) ?: return null
        var text = element.text().trim()
        if (text.isEmpty()) text = element.parent()?.text()?.trim().orEmpty()
        return text.ifEmpty { null }
    }
}
