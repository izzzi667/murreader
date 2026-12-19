package com.reader.app.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.reader.app.data.PaperTexture
import kotlin.math.cos
import kotlin.math.sin

/** Рисует выбранную текстуру бумаги под содержимым. */
fun Modifier.paperTexture(texture: PaperTexture, color: Color): Modifier =
    if (texture == PaperTexture.None) this else drawBehind { drawTexture(texture, color) }

private fun DrawScope.drawTexture(texture: PaperTexture, color: Color) {
    when (texture) {
        PaperTexture.None -> Unit

        PaperTexture.Paper -> {
            // Пятна бумажной массы: сетка привязана к левому верхнему углу,
            // поэтому при изменении размера экрана рисунок не «уезжает».
            val cloudStep = 74f * density
            val cloudCellsX = (size.width / cloudStep).toInt() + 1
            val cloudCellsY = (size.height / cloudStep).toInt() + 1
            for (cy in 0 until cloudCellsY) {
                for (cx in 0 until cloudCellsX) {
                    val seed = cx * 92821 xor cy * 68917 xor 101
                    val x = (cx + pseudoRandom(seed)) * cloudStep
                    val y = (cy + pseudoRandom(seed + 1)) * cloudStep
                    val radius = (30f + pseudoRandom(seed + 2) * 78f) * density
                    drawCircle(
                        color.copy(alpha = 0.012f + pseudoRandom(seed + 3) * 0.012f),
                        radius = radius,
                        center = Offset(x, y),
                    )
                }
            }

            // Волокна бумаги: несколько коротких штрихов в каждой ячейке.
            val fiberStep = 20f * density
            val fiberCellsX = (size.width / fiberStep).toInt() + 1
            val fiberCellsY = (size.height / fiberStep).toInt() + 1
            for (cy in 0 until fiberCellsY) {
                for (cx in 0 until fiberCellsX) {
                    val cellSeed = cx * 73856093 xor cy * 19349663 xor 11
                    val count = 2 + (pseudoRandom(cellSeed) * 2f).toInt()
                    repeat(count) { index ->
                        val seed = cellSeed + index * 97
                        val x = (cx + pseudoRandom(seed)) * fiberStep
                        val y = (cy + pseudoRandom(seed + 1)) * fiberStep
                        val length = (2.2f + pseudoRandom(seed + 2) * 9.5f) * density
                        val angle = (pseudoRandom(seed + 3) - 0.5f) * 0.9f
                        drawLine(
                            color.copy(alpha = 0.055f + pseudoRandom(seed + 4) * 0.085f),
                            Offset(x, y),
                            Offset(x + cos(angle) * length, y + sin(angle) * length),
                            strokeWidth = (0.65f + pseudoRandom(seed + 5) * 0.65f) * density,
                        )
                    }
                }
            }

            // Редкие длинные волокна.
            val longStep = 110f * density
            val longCellsX = (size.width / longStep).toInt() + 1
            val longCellsY = (size.height / longStep).toInt() + 1
            for (cy in 0 until longCellsY) {
                for (cx in 0 until longCellsX) {
                    val seed = cx * 65293 xor cy * 31337 xor 57
                    if (pseudoRandom(seed) > 0.55f) continue
                    val x = (cx + pseudoRandom(seed + 1)) * longStep
                    val y = (cy + pseudoRandom(seed + 2)) * longStep
                    val length = (14f + pseudoRandom(seed + 3) * 24f) * density
                    val angle = (pseudoRandom(seed + 4) - 0.5f) * 0.35f
                    drawLine(
                        color.copy(alpha = 0.045f + pseudoRandom(seed + 5) * 0.04f),
                        Offset(x, y),
                        Offset(x + cos(angle) * length, y + sin(angle) * length),
                        strokeWidth = 0.8f * density,
                    )
                }
            }

            // Мелкая зернистость.
            val grainStep = 13f * density
            val grainCellsX = (size.width / grainStep).toInt() + 1
            val grainCellsY = (size.height / grainStep).toInt() + 1
            for (cy in 0 until grainCellsY) {
                for (cx in 0 until grainCellsX) {
                    val seed = cx * 73757 xor cy * 51487 xor 101
                    if (pseudoRandom(seed) > 0.55f) continue
                    val x = (cx + pseudoRandom(seed + 1)) * grainStep
                    val y = (cy + pseudoRandom(seed + 2)) * grainStep
                    val radius = (0.45f + pseudoRandom(seed + 3) * 0.7f) * density
                    drawCircle(
                        color.copy(alpha = 0.05f + pseudoRandom(seed + 4) * 0.07f),
                        radius = radius,
                        center = Offset(x, y),
                    )
                }
            }
        }

        PaperTexture.Kraft -> {
            val cloudStep = 64f * density
            val cloudCellsX = (size.width / cloudStep).toInt() + 1
            val cloudCellsY = (size.height / cloudStep).toInt() + 1
            for (cy in 0 until cloudCellsY) {
                for (cx in 0 until cloudCellsX) {
                    val seed = cx * 92821 xor cy * 68917 xor 201
                    val x = (cx + pseudoRandom(seed)) * cloudStep
                    val y = (cy + pseudoRandom(seed + 1)) * cloudStep
                    val radius = (28f + pseudoRandom(seed + 2) * 70f) * density
                    drawCircle(
                        color.copy(alpha = 0.018f + pseudoRandom(seed + 3) * 0.015f),
                        radius = radius,
                        center = Offset(x, y),
                    )
                }
            }

            val fleckStep = 15f * density
            val fleckCellsX = (size.width / fleckStep).toInt() + 1
            val fleckCellsY = (size.height / fleckStep).toInt() + 1
            for (cy in 0 until fleckCellsY) {
                for (cx in 0 until fleckCellsX) {
                    val cellSeed = cx * 73856093 xor cy * 19349663 xor 211
                    val count = 1 + (pseudoRandom(cellSeed) * 2f).toInt()
                    repeat(count) { index ->
                        val seed = cellSeed + index * 41
                        val x = (cx + pseudoRandom(seed)) * fleckStep
                        val y = (cy + pseudoRandom(seed + 1)) * fleckStep
                        val length = (1.8f + pseudoRandom(seed + 2) * 8f) * density
                        val angle = (pseudoRandom(seed + 3) - 0.5f) * 2.4f
                        drawLine(
                            color.copy(alpha = 0.07f + pseudoRandom(seed + 4) * 0.10f),
                            Offset(x, y),
                            Offset(x + cos(angle) * length, y + sin(angle) * length),
                            strokeWidth = (0.7f + pseudoRandom(seed + 5) * 0.9f) * density,
                        )
                    }
                }
            }

            val speckStep = 18f * density
            val speckCellsX = (size.width / speckStep).toInt() + 1
            val speckCellsY = (size.height / speckStep).toInt() + 1
            for (cy in 0 until speckCellsY) {
                for (cx in 0 until speckCellsX) {
                    val seed = cx * 65293 xor cy * 31337 xor 311
                    if (pseudoRandom(seed) > 0.45f) continue
                    val x = (cx + pseudoRandom(seed + 1)) * speckStep
                    val y = (cy + pseudoRandom(seed + 2)) * speckStep
                    val radius = (0.8f + pseudoRandom(seed + 3) * 1.8f) * density
                    drawCircle(
                        color.copy(alpha = 0.09f + pseudoRandom(seed + 4) * 0.08f),
                        radius = radius,
                        center = Offset(x, y),
                    )
                }
            }
        }

        PaperTexture.Linen -> {
            // Тканое полотно: нити с тенью и бликом, привязанные к углу экрана.
            val step = 7.5f * density
            val thread = 1.15f * density
            var x = 0f
            while (x < size.width) {
                val wobble = (pseudoRandom((x / density).toInt() + 501) - 0.5f) * 1.2f * density
                drawLine(
                    color.copy(alpha = 0.065f),
                    Offset(x + wobble, 0f),
                    Offset(x + wobble, size.height),
                    strokeWidth = thread,
                )
                drawLine(
                    color.copy(alpha = 0.03f),
                    Offset(x + 1.4f * density + wobble, 0f),
                    Offset(x + 1.4f * density + wobble, size.height),
                    strokeWidth = thread * 0.7f,
                )
                x += step
            }
            var y = 0f
            while (y < size.height) {
                val wobble = (pseudoRandom((y / density).toInt() + 701) - 0.5f) * 1.2f * density
                drawLine(
                    color.copy(alpha = 0.055f),
                    Offset(0f, y + wobble),
                    Offset(size.width, y + wobble),
                    strokeWidth = thread,
                )
                drawLine(
                    color.copy(alpha = 0.025f),
                    Offset(0f, y + 1.4f * density + wobble),
                    Offset(size.width, y + 1.4f * density + wobble),
                    strokeWidth = thread * 0.7f,
                )
                y += step
            }
            val knotsX = (size.width / step).toInt() + 1
            val knotsY = (size.height / step).toInt() + 1
            for (gy in 0 until knotsY step 3) {
                for (gx in 0 until knotsX step 3) {
                    val seed = gx * 13 + gy * 17
                    if (pseudoRandom(seed) > 0.72f) continue
                    drawCircle(
                        color.copy(alpha = 0.035f),
                        radius = 1.1f * density,
                        center = Offset((gx + 0.5f) * step, (gy + 0.5f) * step),
                    )
                }
            }
        }
    }
}

/** Детерминированный псевдослучайный генератор 0..1 (одинаковый при каждом перерисовывании). */
private fun pseudoRandom(seed: Int): Float {
    var x = seed * 747796405 + 2891336453.toInt()
    x = x xor (x ushr 16)
    x *= 0x7feb352d
    x = x xor (x ushr 15)
    x *= 0x846ca68b.toInt()
    x = x xor (x ushr 16)
    return (x ushr 1) / Int.MAX_VALUE.toFloat()
}
