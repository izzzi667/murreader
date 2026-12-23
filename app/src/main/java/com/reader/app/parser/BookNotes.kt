package com.reader.app.parser

import com.reader.app.data.BookFormat
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.File
import java.util.zip.ZipFile

/** Достаёт текст примечания по ссылке из книги (когда он не был извлечён при разборе). */
object BookNotes {

    /**
     * [target] для EPUB — «путь#id», для HTML — «#id».
     * Для FB2 текст уже лежит в [NoteLink.noteText], сюда он не попадает.
     */
    fun load(file: File, format: BookFormat, target: String): String? =
        loadAll(file, format, listOf(target))[target]

    /**
     * Загружает тексты сразу нескольких примечаний (например, для озвучки):
     * EPUB открывается один раз, а нужные xhtml-файлы разбираются с кэшем.
     */
    fun loadAll(file: File, format: BookFormat, targets: Collection<String>): Map<String, String> {
        val unique = targets.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return emptyMap()
        return when (format) {
            BookFormat.EPUB -> loadEpubAll(file, unique)
            BookFormat.HTML -> {
                val document = file.inputStream().use { Jsoup.parse(it, null, "") }
                unique.mapNotNull { target ->
                    noteText(document, target.substringAfter('#', ""))?.let { target to it }
                }.toMap()
            }

            BookFormat.FB2_ZIP -> loadZipNotes(file, unique)

            else -> emptyMap()
        }
    }

    private fun loadZipNotes(file: File, targets: List<String>): Map<String, String> =
        ZipFile(file).use { zip ->
            val (entry, inner) = Fb2ZipParser.findBookEntry(zip) ?: return@use emptyMap()
            if (inner != BookFormat.HTML) return@use emptyMap()
            val document = zip.getInputStream(entry).use { Jsoup.parse(it, null, "") }
            targets.mapNotNull { target ->
                noteText(document, target.substringAfter('#', ""))?.let { target to it }
            }.toMap()
        }

    private fun loadEpubAll(file: File, targets: List<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        ZipFile(file).use { zip ->
            val documents = mutableMapOf<String, Document?>()
            fun document(path: String): Document? {
                if (documents.containsKey(path)) return documents[path]
                val entry = zip.getEntry(path)
                val parsed = entry?.let { found ->
                    zip.getInputStream(found).use { stream ->
                        Jsoup.parse(stream, "UTF-8", "")
                    }
                }
                documents[path] = parsed
                return parsed
            }

            val unresolved = mutableListOf<String>()
            targets.forEach { target ->
                val path = target.substringBefore('#')
                val id = target.substringAfter('#', "")
                if (id.isEmpty()) return@forEach
                val text = document(path)?.let { noteText(it, id) }
                if (text != null) result[target] = text else unresolved += target
            }
            if (unresolved.isNotEmpty()) {
                // Встречаются EPUB, где ссылка ведёт не в тот файл (например,
                // notes.xhtml вместо notes1.xhtml): ищем якорь по остальным xhtml.
                val entries = zip.entries().asSequence()
                    .filter { entry ->
                        !entry.isDirectory &&
                            (entry.name.endsWith(".xhtml") || entry.name.endsWith(".html") ||
                                entry.name.endsWith(".htm"))
                    }
                    .sortedByDescending { it.name.contains("note", ignoreCase = true) }
                    .toList()
                for (target in unresolved) {
                    val id = target.substringAfter('#', "")
                    if (id.isEmpty()) continue
                    for (entry in entries) {
                        if (entry.name == target.substringBefore('#')) continue
                        val text = document(entry.name)?.let { noteText(it, id) }
                        if (text != null) {
                            result[target] = text
                            break
                        }
                    }
                }
            }
        }
        return result
    }

    private fun noteText(document: Document, id: String): String? {
        if (id.isEmpty()) return null
        val element = document.getElementById(id) ?: return null
        // В EPUB примечание часто лежит в общем div вместе с заголовком-номером
        // («<h2>1</h2><p>Текст</p>») или в <dl> с dt «[←2]»: номер и стрелку
        // назад показывать и озвучивать не нужно.
        fun cleanText(source: Element): String {
            val copy = source.clone()
            copy.select("h1, h2, h3, h4, h5, h6, dt").remove()
            copy.select("a.noteref, a[href*='#back'], a[href*='back_note'], sup.noteref")
                .remove()
            return cleanNoteLabel(copy.text().replace('\u00A0', ' '))
        }
        var text = cleanText(element)
        if (text.isEmpty()) text = element.parent()?.let { cleanText(it) }.orEmpty()
        return text.ifEmpty { null }
    }
}

private val NOTE_LABEL_PATTERNS = listOf(
    Regex("^\\s*\\[\\s*[←↩⬅]?\\s*\\d{1,4}\\s*]\\s*"),
    Regex("^\\s*[←↩⬅]\\s*\\d{1,4}\\s*[.)]?\\s*"),
    Regex("^\\s*\\d{1,4}\\s*[.)]\\s+"),
)

/** Убирает служебную метку сноски в начале текста: «[←2]», «←2», «2.» и т. п. */
internal fun cleanNoteLabel(raw: String): String {
    var text = raw.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    var changed = true
    while (changed && text.isNotEmpty()) {
        changed = false
        for (pattern in NOTE_LABEL_PATTERNS) {
            val match = pattern.find(text)
            if (match != null && match.range.first == 0 && match.value.isNotEmpty()) {
                text = text.removeRange(match.range).trim()
                changed = true
                break
            }
        }
    }
    return text
}
