package com.reader.app.data

import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParagraphFormat
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.TocEntry
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

// Версия 13: крупный TXT разбивается на главы по границам абзацев.
private const val TEXT_CACHE_VERSION = 13
private const val TEXT_CACHE_MAGIC = 0x4D555252 // "MURR"

/** Отпечаток книги для кэша текста: файл книги и версия формата. */
internal fun textCacheFingerprint(bookId: String, fileSize: Long, fileModified: Long): String {
    val raw = "$TEXT_CACHE_VERSION|$bookId|$fileSize|$fileModified"
    return MessageDigest.getInstance("MD5")
        .digest(raw.toByteArray())
        .joinToString("") { "%02x".format(it) }
}

/**
 * Кэш разобранной книги в компактном бинарном виде: повторное открытие
 * не тратит время на парсинг EPUB/FB2/MOBI. Инвалидируется по файлу книги
 * и версии формата.
 */
class BookTextCache(private val dir: File) {

    fun read(bookId: String, fingerprint: String): ParsedBook? = runCatchingLogged(
        "BookTextCache",
        "Не удалось прочитать кэш текста $bookId",
    ) {
        val file = fileFor(bookId, fingerprint)
        if (!file.exists()) return@runCatchingLogged null
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != TEXT_CACHE_MAGIC) return null
            if (input.readInt() != TEXT_CACHE_VERSION) return null
            if (input.readString() != fingerprint) return null

            val title = input.readString()
            val author = input.readNullableString()
            val chapters = List(input.readInt()) {
                val chapterTitle = input.readNullableString()
                val paragraphs = List(input.readInt()) { input.readString() }
                val images = List(input.readInt()) {
                    ChapterImage(
                        sourceRef = input.readString(),
                        afterParagraph = input.readInt(),
                        width = input.readInt(),
                        height = input.readInt(),
                        mediaType = input.readString(),
                        alt = input.readNullableString(),
                    )
                }
                val noteLinks = List(input.readInt()) {
                    NoteLink(
                        paragraphIndex = input.readInt(),
                        start = input.readInt(),
                        end = input.readInt(),
                        target = input.readString(),
                        noteText = input.readNullableString(),
                    )
                }
                val headingParagraphs = List(input.readInt()) { input.readInt() }
                val paragraphFormats = List(input.readInt()) {
                    ParagraphFormat(
                        paragraphIndex = input.readInt(),
                        start = input.readInt(),
                        end = input.readInt(),
                        bold = input.readBoolean(),
                        italic = input.readBoolean(),
                    )
                }
                val frontMatterParagraphs = List(input.readInt()) { input.readInt() }
                ParsedBook.Chapter(
                    title = chapterTitle,
                    paragraphs = paragraphs,
                    images = images,
                    noteLinks = noteLinks,
                    headingParagraphs = headingParagraphs,
                    paragraphFormats = paragraphFormats,
                    frontMatterParagraphs = frontMatterParagraphs,
                )
            }
            val toc = List(input.readInt()) {
                TocEntry(
                    title = input.readString(),
                    chapterIndex = input.readInt(),
                    paragraphIndex = input.readInt(),
                    depth = input.readInt(),
                )
            }
            ParsedBook(title, author, chapters, toc)
        }.also { file.setLastModified(System.currentTimeMillis()) }
    }.getOrNull()

    fun write(bookId: String, fingerprint: String, book: ParsedBook) {
        runCatchingLogged("BookTextCache", "Не удалось записать кэш текста $bookId") {
            dir.mkdirs()
            DataOutputStream(fileFor(bookId, fingerprint).outputStream().buffered()).use { out ->
                out.writeInt(TEXT_CACHE_MAGIC)
                out.writeInt(TEXT_CACHE_VERSION)
                out.writeString(fingerprint)
                out.writeString(book.title)
                out.writeNullableString(book.author)
                out.writeInt(book.chapters.size)
                book.chapters.forEach { chapter ->
                    out.writeNullableString(chapter.title)
                    out.writeInt(chapter.paragraphs.size)
                    chapter.paragraphs.forEach { out.writeString(it) }
                    out.writeInt(chapter.images.size)
                    chapter.images.forEach { image ->
                        out.writeString(image.sourceRef)
                        out.writeInt(image.afterParagraph)
                        out.writeInt(image.width)
                        out.writeInt(image.height)
                        out.writeString(image.mediaType)
                        out.writeNullableString(image.alt)
                    }
                    out.writeInt(chapter.noteLinks.size)
                    chapter.noteLinks.forEach { link ->
                        out.writeInt(link.paragraphIndex)
                        out.writeInt(link.start)
                        out.writeInt(link.end)
                        out.writeString(link.target)
                        out.writeNullableString(link.noteText)
                    }
                    out.writeInt(chapter.headingParagraphs.size)
                    chapter.headingParagraphs.forEach { out.writeInt(it) }
                    out.writeInt(chapter.paragraphFormats.size)
                    chapter.paragraphFormats.forEach { format ->
                        out.writeInt(format.paragraphIndex)
                        out.writeInt(format.start)
                        out.writeInt(format.end)
                        out.writeBoolean(format.bold)
                        out.writeBoolean(format.italic)
                    }
                    out.writeInt(chapter.frontMatterParagraphs.size)
                    chapter.frontMatterParagraphs.forEach { out.writeInt(it) }
                }
                out.writeInt(book.toc.size)
                book.toc.forEach { entry ->
                    out.writeString(entry.title)
                    out.writeInt(entry.chapterIndex)
                    out.writeInt(entry.paragraphIndex)
                    out.writeInt(entry.depth)
                }
            }
            prune(bookId)
        }
    }

    private fun fileFor(bookId: String, fingerprint: String) = File(dir, "text_${bookId}_$fingerprint.bin")

    /** Удаляет кэш книги (книгу убрали из библиотеки). */
    fun delete(bookId: String) {
        val prefix = "text_${bookId}_"
        dir.listFiles { file -> file.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    /** Для книги достаточно одного варианта кэша. */
    private fun prune(bookId: String) {
        val prefix = "text_${bookId}_"
        dir.listFiles { file -> file.name.startsWith(prefix) }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(1)
            ?.forEach { it.delete() }
    }
}

private fun DataOutputStream.writeString(value: String) {
    val bytes = value.toByteArray(Charsets.UTF_8)
    writeInt(bytes.size)
    write(bytes)
}

private fun DataOutputStream.writeNullableString(value: String?) {
    writeBoolean(value != null)
    if (value != null) writeString(value)
}

private fun DataInputStream.readString(): String {
    val bytes = ByteArray(readInt())
    readFully(bytes)
    return String(bytes, Charsets.UTF_8)
}

private fun DataInputStream.readNullableString(): String? =
    if (readBoolean()) readString() else null
