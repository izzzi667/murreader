package com.reader.app.ui

import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Скругления углов физического экрана (Android 12+), в dp. */
data class RoundedCornerInsets(
    val topLeft: Dp = 0.dp,
    val topRight: Dp = 0.dp,
    val bottomLeft: Dp = 0.dp,
    val bottomRight: Dp = 0.dp,
) {
    /** Отступ, безопасный для контента у нижних углов экрана. */
    val bottomHorizontal: Dp get() = maxOf(bottomLeft, bottomRight)
}

@Composable
internal fun rememberRoundedCornerInsets(): RoundedCornerInsets {
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    var insets by remember { mutableStateOf(RoundedCornerInsets()) }
    LaunchedEffect(view, configuration) {
        withFrameNanos { }
        insets = readRoundedCornerInsets(view)
    }
    return insets
}

private fun readRoundedCornerInsets(view: View): RoundedCornerInsets {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return RoundedCornerInsets()
    val windowInsets = view.rootWindowInsets ?: return RoundedCornerInsets()
    val density = view.resources.displayMetrics.density.takeIf { it > 0f } ?: return RoundedCornerInsets()
    fun radius(position: Int): Dp {
        val px = windowInsets.getRoundedCorner(position)?.radius ?: 0
        return if (px > 0) (px / density).dp else 0.dp
    }
    return RoundedCornerInsets(
        topLeft = radius(RoundedCorner.POSITION_TOP_LEFT),
        topRight = radius(RoundedCorner.POSITION_TOP_RIGHT),
        bottomLeft = radius(RoundedCorner.POSITION_BOTTOM_LEFT),
        bottomRight = radius(RoundedCorner.POSITION_BOTTOM_RIGHT),
    )
}
