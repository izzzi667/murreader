package com.reader.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Геометрия полноэкранного просмотра иллюстрацией: вписывание, зум и границы сдвига. */
class ImageViewerTest {

    private fun assertOffset(expected: Offset, actual: Offset, delta: Float = 0.001f) {
        assertEquals(expected.x, actual.x, delta)
        assertEquals(expected.y, actual.y, delta)
    }

    @Test
    fun `картинка вписывается в экран с сохранением пропорций`() {
        assertEquals(Size(1000f, 500f), fitImageSize(Size(1000f, 1000f), 2f))
        assertEquals(Size(500f, 1000f), fitImageSize(Size(1000f, 1000f), 0.5f))
        assertEquals(Size.Zero, fitImageSize(Size.Zero, 2f))
    }

    @Test
    fun `долгое нажатие срабатывает только внутри нарисованной картинки`() {
        val container = Size(1000f, 1000f)
        assertTrue(insideFittedImage(Offset(500f, 500f), container, aspectRatio = 2f))
        assertTrue(insideFittedImage(Offset(10f, 260f), container, aspectRatio = 2f))
        assertFalse(insideFittedImage(Offset(500f, 100f), container, aspectRatio = 2f))
        assertFalse(insideFittedImage(Offset(500f, 900f), container, aspectRatio = 2f))
    }

    @Test
    fun `без увеличения картинка остаётся по центру`() {
        val clamped = clampImageViewerOffset(
            offset = Offset(100f, -80f),
            scale = 1f,
            container = Size(1000f, 1000f),
            aspectRatio = 1f,
        )
        assertOffset(Offset.Zero, clamped)
    }

    @Test
    fun `сдвиг увеличенной картинки ограничен краями экрана`() {
        val container = Size(1000f, 1000f)
        assertOffset(
            Offset(500f, -500f),
            clampImageViewerOffset(Offset(900f, -900f), 2f, container, 1f),
        )
        // Широкая картинка при 2x занимает экран по высоте: по вертикали двигать нечего.
        assertOffset(
            Offset(100f, 0f),
            clampImageViewerOffset(Offset(100f, 100f), 2f, container, 2f),
        )
    }

    @Test
    fun `щипок масштабирует вокруг точки между пальцами`() {
        val result = applyImageViewerGesture(
            transform = ImageViewerTransform(),
            centroid = Offset(750f, 500f),
            pan = Offset.Zero,
            zoomChange = 2f,
            container = Size(1000f, 1000f),
            aspectRatio = 1f,
        )
        assertEquals(2f, result.scale, 0.001f)
        assertOffset(Offset(-250f, 0f), result.offset)

        val panned = applyImageViewerGesture(
            transform = result,
            centroid = Offset(750f, 500f),
            pan = Offset(10f, 20f),
            zoomChange = 1f,
            container = Size(1000f, 1000f),
            aspectRatio = 1f,
        )
        assertEquals(2f, panned.scale, 0.001f)
        assertOffset(Offset(-240f, 20f), panned.offset)
    }

    @Test
    fun `масштаб ограничен максимумом а уменьшение возвращает центровку`() {
        val max = applyImageViewerGesture(
            transform = ImageViewerTransform(scale = 4.5f, offset = Offset(400f, 0f)),
            centroid = Offset(0f, 500f),
            pan = Offset.Zero,
            zoomChange = 4f,
            container = Size(1000f, 1000f),
            aspectRatio = 1f,
        )
        assertEquals(IMAGE_VIEWER_MAX_SCALE, max.scale, 0.001f)
        assertEquals(500f, max.offset.x, 0.001f)
        assertEquals(0f, max.offset.y, 0.001f)

        val reset = applyImageViewerGesture(
            transform = max,
            centroid = Offset(500f, 500f),
            pan = Offset.Zero,
            zoomChange = 0.01f,
            container = Size(1000f, 1000f),
            aspectRatio = 1f,
        )
        assertEquals(1f, reset.scale, 0.001f)
        assertOffset(Offset.Zero, reset.offset)
    }
}
