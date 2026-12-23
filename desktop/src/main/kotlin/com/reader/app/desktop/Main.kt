package com.reader.app.desktop

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.reader.app.ui.theme.ReaderAppTheme

fun main() = application {
    val scope = rememberCoroutineScope()
    val state = remember { AppState(scope) }
    androidx.compose.runtime.LaunchedEffect(Unit) { state.statsStore.onAppForeground() }
    val initial = state.settingsStore.current
    val windowState = rememberWindowState(
        width = initial.windowWidth.dp,
        height = initial.windowHeight.dp,
    )

    Window(
        onCloseRequest = {
            state.updateSettings {
                it.copy(
                    windowWidth = windowState.size.width.value.toInt(),
                    windowHeight = windowState.size.height.value.toInt(),
                )
            }
            state.closeBook()
            state.statsStore.close()
            exitApplication()
        },
        state = windowState,
        title = "Мурридер",
    ) {
        ReaderAppTheme(state.settings.reader.theme, state.settings.reader.accent) {
            AppRoot(state)
        }
    }
}
