package com.reader.app.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.reader.app.desktop.DesktopReaderMode
import com.reader.app.desktop.readerMode
import com.reader.app.ui.theme.ReaderAppTheme
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

fun main(args: Array<String>) = application {
    val scope = rememberCoroutineScope()
    val state = remember { AppState(scope) }
    val externalFiles = remember { externalBookFiles(args.toList()) }
    LaunchedEffect(Unit) {
        state.statsStore.onAppForeground()
        state.startDriveAutoSync()
        if (externalFiles.isNotEmpty()) state.openExternalFiles(args.toList())
    }
    val initial = state.settingsStore.current
    var fullscreen by remember { mutableStateOf(false) }
    val windowState = rememberWindowState(
        width = initial.windowWidth.dp,
        height = initial.windowHeight.dp,
    )
    // Оконный полноэкранный режим переключается кнопкой в читалке (и F11).
    LaunchedEffect(fullscreen) {
        windowState.placement = if (fullscreen) WindowPlacement.Fullscreen else WindowPlacement.Floating
    }
    // Выход из читалки в библиотеку всегда возвращает обычное окно.
    LaunchedEffect(state.readingBookId) {
        if (state.readingBookId == null) fullscreen = false
    }

    Window(
        onCloseRequest = {
            // В полноэкранном режиме размеры окна равны размеру экрана — их не сохраняем.
            if (!fullscreen) {
                state.updateSettings {
                    it.copy(
                        windowWidth = windowState.size.width.value.toInt(),
                        windowHeight = windowState.size.height.value.toInt(),
                    )
                }
            }
            state.closeBook()
            state.statsStore.close()
            exitApplication()
        },
        state = windowState,
        title = "Мурридер",
        onPreviewKeyEvent = { event ->
            if (
                event.type == KeyEventType.KeyDown &&
                event.key == Key.F11 &&
                state.readingBookId != null
            ) {
                fullscreen = !fullscreen
                true
            } else {
                false
            }
        },
    ) {
        // При возврате фокуса в окно подтягиваем свежие данные с Google Drive.
        DisposableEffect(window) {
            val focusListener = object : WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent?) {
                    state.requestDriveSyncOnFocus()
                }
            }
            window.addWindowFocusListener(focusListener)
            onDispose { window.removeWindowFocusListener(focusListener) }
        }
        // В книжном развороте не даём сжать окно до размера, где страницы уже нечитаемы.
        val density = LocalDensity.current
        LaunchedEffect(state.readingBookId, state.settings.readerMode) {
            val bookMode = state.readingBookId != null &&
                state.settings.readerMode == DesktopReaderMode.Book
            window.minimumSize = if (bookMode) {
                with(density) { Dimension(1060.dp.roundToPx(), 720.dp.roundToPx()) }
            } else {
                Dimension(0, 0)
            }
        }
        ReaderAppTheme(state.settings.reader.theme, state.settings.reader.accent) {
            AppRoot(
                state = state,
                windowFullscreen = fullscreen,
                onToggleFullscreen = { fullscreen = !fullscreen },
                autoOpenLastBook = externalFiles.isEmpty(),
            )
        }
    }
}
