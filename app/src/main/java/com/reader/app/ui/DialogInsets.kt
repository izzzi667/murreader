package com.reader.app.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * В полноэкранном Dialog системная навигация может быть видна поверх окна,
 * даже если Android передал нулевой отступ. Оставляем место для трёх кнопок
 * и учитываем больший отступ, если его сообщает устройство.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.dialogSafeArea(): Modifier = windowInsetsPadding(
    WindowInsets.safeDrawing
        .union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets(bottom = 64.dp)),
)
