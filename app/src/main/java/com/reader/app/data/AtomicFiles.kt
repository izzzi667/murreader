package com.reader.app.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Надёжная атомарная запись файлов: данные пишутся во временный файл рядом
 * с целевым, сбрасываются на диск (`fsync`) и только затем переименовываются.
 * При сбое или прерывании целевой файл остаётся прежним, а временный удаляется.
 */
object AtomicFiles {

    /** Атомарно записывает байты в [target] (родительские каталоги создаются). */
    fun writeBytes(target: File, bytes: ByteArray) {
        write(target) { output -> output.write(bytes) }
    }

    /** Атомарно записывает текст UTF-8 в [target]. */
    fun writeText(target: File, text: String) {
        writeBytes(target, text.toByteArray(Charsets.UTF_8))
    }

    /**
     * Пишет содержимое через [producer] во временный файл, синхронизирует его
     * и атомарно заменяет [target]. Любое исключение оставляет [target] нетронутым.
     */
    fun write(target: File, producer: (OutputStream) -> Unit) {
        val parent = target.absoluteFile.parentFile
            ?: throw IOException("Не удалось определить каталог файла ${target.name}")
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Не удалось создать каталог ${parent.path}")
        }
        val temp = File.createTempFile(".${target.name}.", ".tmp", parent)
        try {
            FileOutputStream(temp).use { output ->
                producer(output)
                output.flush()
                output.fd.sync()
            }
            replace(temp, target)
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }

    /**
     * Атомарно заменяет [target] уже готовым временным файлом [temp].
     * Перед перемещением содержимое [temp] тоже сбрасывается на диск.
     */
    fun replace(temp: File, target: File) {
        if (!temp.isFile) throw IOException("Временный файл не найден: ${temp.name}")
        val parent = target.absoluteFile.parentFile
            ?: throw IOException("Не удалось определить каталог файла ${target.name}")
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Не удалось создать каталог ${parent.path}")
        }
        // Временный файл мог быть создан не через write(): сбрасываем его содержимое.
        FileOutputStream(temp, true).use { it.fd.sync() }
        try {
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (e: IOException) {
            temp.delete()
            throw IOException("Не удалось атомарно сохранить файл ${target.name}", e)
        }
    }
}
