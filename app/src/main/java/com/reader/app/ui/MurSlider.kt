package com.reader.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/**
 * Слайдер в стиле приложения: компактный круглый бегунок вместо
 * вертикального линейного индикатора Material 3 и тонкая скруглённая полоса.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MurSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    colors: SliderColors = SliderDefaults.colors(),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val thumbColor = if (enabled) colors.thumbColor else colors.disabledThumbColor
    val activeTrackColor = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor
    val inactiveTrackColor = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        interactionSource = interactionSource,
        steps = steps,
        thumb = { _ ->
            Box(
                Modifier
                    .size(20.dp)
                    .drawBehind {
                        drawCircle(
                            color = thumbColor,
                            radius = (if (pressed) 9.dp else 7.5.dp).toPx(),
                            center = center,
                        )
                    },
            )
        },
        track = { state ->
            val start = state.valueRange.start
            val end = state.valueRange.endInclusive
            val span = end - start
            val fraction = if (span > 0f) {
                ((state.value - start) / span).coerceIn(0f, 1f)
            } else {
                0f
            }
            // Фиксированная высота: fillMaxSize внутри незафиксированного Row
            // растягивал трек на весь экран и ломал вёрстку режима перемотки.
            Canvas(Modifier.fillMaxWidth().height(48.dp)) {
                val stroke = 4.dp.toPx()
                val y = size.height / 2f
                val startX = stroke / 2f
                val endX = size.width - stroke / 2f
                drawLine(
                    color = inactiveTrackColor,
                    start = Offset(startX, y),
                    end = Offset(endX, y),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                val activeX = startX + (endX - startX) * fraction
                if (activeX > startX) {
                    drawLine(
                        color = activeTrackColor,
                        start = Offset(startX, y),
                        end = Offset(activeX, y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        },
        valueRange = valueRange,
    )
}
