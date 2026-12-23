package com.reader.app.desktop.ui

import com.reader.app.desktop.AppState
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** Сохранение текста в выбранный файл — десктопный аналог «Поделиться». */
fun shareTextToFile(
    state: AppState,
    text: String,
    suggestedName: String,
    extension: String = "txt",
) {
    val chooser = JFileChooser().apply {
        dialogTitle = "Поделиться текстом"
        selectedFile = File(suggestedName)
        fileFilter = FileNameExtensionFilter("Текст", extension)
    }
    if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return
    val target = chooser.selectedFile.let {
        if (it.name.endsWith(".$extension", ignoreCase = true)) it
        else File(it.parentFile, "${it.name}.$extension")
    }
    runCatching { target.writeText(text) }
        .onSuccess { state.showMessage("Сохранено: ${target.name}") }
        .onFailure { state.showMessage("Не удалось сохранить: ${it.message}") }
}

/** Сохранение копии файла (книги, PNG фотоцитаты) в выбранное место. */
fun shareFileTo(
    state: AppState,
    source: File,
    suggestedName: String = source.name,
    extension: String? = null,
) {
    if (!source.isFile) {
        state.showMessage("Файл не найден")
        return
    }
    val chooser = JFileChooser().apply {
        dialogTitle = "Поделиться файлом"
        selectedFile = File(suggestedName)
    }
    if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return
    val target = if (extension != null && !chooser.selectedFile.name.endsWith(".$extension", true)) {
        File(chooser.selectedFile.parentFile, "${chooser.selectedFile.name}.$extension")
    } else {
        chooser.selectedFile
    }
    runCatching { source.copyTo(target, overwrite = true) }
        .onSuccess { state.showMessage("Сохранено: ${target.name}") }
        .onFailure { state.showMessage("Не удалось сохранить: ${it.message}") }
}
