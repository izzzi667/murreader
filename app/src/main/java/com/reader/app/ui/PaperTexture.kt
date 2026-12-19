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
            val area = size.width * size.height
            // Неравномерность бумажной массы: мягкие светлые/тёмные пятна pulp.
            val clouds = (area / 48_000f).toInt().coerceIn(18, 140)
            for (i in 0 until clouds) {
                val x = pseudoRandom(i * 5 + 1) * size.width
                val y = pseudoRandom(i * 5 + 2) * size.height
                val radius = (46f + pseudoRandom(i * 5 + 3) * 120f) * density
                drawCircle(
                    color.copy(alpha = 0.014f + pseudoRandom(i * 5 + 4) * 0.012f),
                    radius = radius,
                    center = Offset(x, y),
                )
            }

            // Волокна бумаги: короткие штрихи под небольшим углом, разной длины и толщины.
            val fibers = (area / 2_100f).toInt().coerceIn(260, 2_600)
            for (i in 0 until fibers) {
                val x = pseudoRandom(i * 7 + 11) * size.width
                val y = pseudoRandom(i * 7 + 12) * size.height
                val length = (2.2f + pseudoRandom(i * 7 + 13) * 9.5f) * density
                val angle = (pseudoRandom(i * 7 + 14) - 0.5f) * 0.9f
                val dx = cos(angle) * length
                val dy = sin(angle) * length
                drawLine(
                    color.copy(alpha = 0.055f + pseudoRandom(i * 7 + 15) * 0.085f),
                    Offset(x, y),
                    Offset(x + dx, y + dy),
                    strokeWidth = (0.65f + pseudoRandom(i * 7 + 16) * 0.65f) * density,
                )
            }

            // Редкие более длинные волокна и мелкая зернистость.
            val longFibers = (fibers / 14).coerceIn(12, 180)
            for (i in 0 until longFibers) {
                val x = pseudoRandom(i * 3 + 57) * size.width
                val y = pseudoRandom(i * 3 + 58) * size.height
                val length = (14f + pseudoRandom(i * 3 + 59) * 24f) * density
                val angle = (pseudoRandom(i * 59 + 60) - 0.5f) * 0.35f
                drawLine(
                    color.copy(alpha = 0.045f + pseudoRandom(i * 3 + 60) * 0.04f),
                    Offset(x, y),
                    Offset(x + cos(angle) * length, y + sin(angle) * length),
                    strokeWidth = 0.8f * density,
                )
            }
            val grains = (area / 13_000f).toInt().coerceIn(50, 520)
            for (i in 0 until grains) {
                val x = pseudoRandom(i * 4 + 101) * size.width
                val y = pseudoRandom(i * 4 + 102) * size.height
                val radius = (0.45f + pseudoRandom(i * 4 + 103) * 0.7f) * density
                drawCircle(
                    color.copy(alpha = 0.05f + pseudoRandom(i * 4 + 104) * 0.07f),
                    radius = radius,
                    center = Offset(x, y),
                )
            }
        }

        PaperTexture.Kraft -> {
            val area = size.width * size.height
            // Крафт: неоднородная масса и много коротких тёмных волокон.
            val clouds = (area / 36_000f).toInt().coerceIn(20, 160)
            for (i in 0 until clouds) {
                val x = pseudoRandom(i * 5 + 201) * size.width
                val y = pseudoRandom(i * 5 + 202) * size.height
                val radius = (34f + pseudoRandom(i * 5 + 203) * 95f) * density
                drawCircle(
                    color.copy(alpha = 0.02f + pseudoRandom(i * 5 + 204) * 0.015f),
                    radius = radius,
                    center = Offset(x, y),
                )
            }
            val flecks = (area / 1_500f).toInt().coerceIn(180, 1_900)
            for (i in 0 until flecks) {
                val x = pseudoRandom(i * 7 + 211) * size.width
                val y = pseudoRandom(i * 7 + 212) * size.height
                val length = (1.8f + pseudoRandom(i * 7 + 213) * 8f) * density
                val angle = (pseudoRandom(i * 7 + 214) - 0.5f) * 2.4f
                drawLine(
                    color.copy(alpha = 0.07f + pseudoRandom(i * 7 + 215) * 0.10f),
                    Offset(x, y),
                    Offset(x + cos(angle) * length, y + sin(angle) * length),
                    strokeWidth = (0.7f + pseudoRandom(i * 7 + 216) * 0.9f) * density,
                )
            }
            val specks = (area / 9_000f).toInt().coerceIn(40, 420)
            for (i in 0 until specks) {
                val x = pseudoRandom(i * 3 + 311) * size.width
                val y = pseudoRandom(i * 3 + 312) * size.height
                val radius = (0.8f + pseudoRandom(i * 3 + 313) * 1.8f) * density
                drawCircle(
                    color.copy(alpha = 0.09f + pseudoRandom(i * 3 + 314) * 0.08f),
                    radius = radius,
                    center = Offset(x, y),
                )
            }
        }

        PaperTexture.Linen -> {
            // Тканое полотно: нити с тенью и бликом, чуть неровные.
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
            // Узелки тканого полотна на пересечениях.
            val knotsX = (size.width / step).toInt()
            val knotsY = (size.height / step).toInt()
            for (gy in 0 until knotsY step 3) {
                for (gx in 0 until knotsX step 3) {
                    val seed = gx * 13 + gy * 17
                    if (pseudoRandom(seed) > 0.72f) continue
                    val cx = (gx + 0.5f) * step
                    val cy = (gy + 0.5f) * step
                    drawCircle(
                        color.copy(alpha = 0.035f),
                        radius = 1.1f * density,
                        center = Offset(cx, cy),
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
