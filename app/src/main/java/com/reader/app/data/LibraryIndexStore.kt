package com.reader.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Чтение, восстановление и атомарная запись индекса библиотеки `library.json`
 * с резервной копией `.bak`. Не зависит от Android, поэтому покрывается JVM-тестами.
 */
class LibraryIndexStore(
    val booksDir: File,
    val indexFile: File,
    val backupFile: File,
    private val onWritten: () -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    /**
     * Читает основной индекс, затем резервную копию. Если оба повреждены —
     * восстанавливает книги по файлам `books/`; результат сразу сохраняется.
     */
    fun read(): List<Book> {
        readFile(indexFile)?.let { return it }
        // Из .bak возвращаются все поля, включая статусы, лайки и addedAt.
        readFile(backupFile)?.let { return it }
        val recovered = rebuild()
        if (recovered.isNotEmpty()) {
            runCatchingLogged("LibraryIndex", "Не удалось сохранить восстановленный индекс") {
                write(recovered)
            }
        }
        return recovered
    }

    fun readFile(file: File): List<Book>? {
        if (!file.exists()) return null
        return runCatchingLogged("LibraryIndex", "Не удалось прочитать ${file.name}") {
            json.decodeFromString<List<Book>>(file.readText())
        }.getOrNull()
    }

    /** Восстанавливает индекс по реально лежащим книгам (имя, формат, размер). */
    fun rebuild(): List<Book> {
        val files = booksDir.listFiles()?.filter { it.isFile } ?: emptyList()
        return files.mapNotNull { file ->
            val format = BookFormat.detect(file) ?: return@mapNotNull null
            // Новые файлы несут id книги в UUID-префиксе; старые получают синтетический id.
            val id = Book.uuidPrefixOf(file.name)
                ?: UUID.nameUUIDFromBytes(file.name.toByteArray()).toString()
            Book(
                id = id,
                title = Book.defaultTitleOf(Book.sourceFileNameOf(file.name)),
                fileName = file.name,
                format = format,
                sizeBytes = file.length(),
                addedAt = file.lastModified(),
            )
        }
    }

    /** Атомарно пишет индекс, сохраняя предыдущую читаемую версию в `.bak`. */
    fun write(books: List<Book>) {
        indexFile.parentFile?.mkdirs()
        val text = json.encodeToString(books)
        if (indexFile.exists() && readFile(indexFile) != null) {
            runCatchingLogged("LibraryIndex", "Не удалось обновить library.json.bak") {
                AtomicFiles.writeBytes(backupFile, indexFile.readBytes())
            }
        }
        AtomicFiles.writeText(indexFile, text)
        onWritten()
    }
}
