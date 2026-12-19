package com.reader.app.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.reader.app.data.PaperTexture

/** Рисует выбранную текстуру бумаги под содержимым. */
fun Modifier.paperTexture(texture: PaperTexture, color: Color): Modifier =
    if (texture == PaperTexture.None) this else drawBehind { drawTexture(texture, color) }

private fun DrawScope.drawTexture(texture: PaperTexture, color: Color) {
    when (texture) {
        PaperTexture.None -> Unit

        PaperTexture.Paper -> {
            // Мелкие волокна бумаги: короткие штрихи, а не точки.
            val count = ((size.width * size.height) / 2200f).toInt().coerceIn(80, 1800)
            for (i in 0 until count) {
                val x = pseudoRandom(i * 3 + 1) * size.width
                val y = pseudoRandom(i * 3 + 2) * size.height
                val length = 1.5f + pseudoRandom(i * 3 + 3) * 4f
                drawLine(
                    color.copy(alpha = 0.13f),
                    Offset(x, y),
                    Offset(x + length, y),
                    strokeWidth = 1f,
                )
            }
        }

        PaperTexture.Kraft -> {
            // Крупные крапинки крафтовой бумаги.
            val count = ((size.width * size.height) / 7000f).toInt().coerceIn(40, 900)
            for (i in 0 until count) {
                val x = pseudoRandom(i * 3 + 11) * size.width
                val y = pseudoRandom(i * 3 + 12) * size.height
                val radius = 1.6f + pseudoRandom(i * 3 + 13) * 3f
                drawCircle(color.copy(alpha = 0.16f), radius = radius, center = Offset(x, y))
            }
        }

        PaperTexture.Linen -> {
            // Ткацкая сетка.
            val step = 9f * density
            var x = 0f
            while (x < size.width) {
                drawLine(color.copy(alpha = 0.05f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(color.copy(alpha = 0.05f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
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
