package com.reader.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.reader.app.R
import com.reader.app.data.BookFormat
import com.reader.app.parser.ChapterImage
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Максимальное увеличение иллюстрации в полноэкранном просмотре. */
internal const val IMAGE_VIEWER_MAX_SCALE = 5f

/** Положение и масштаб картинки в просмотрщике. */
internal data class ImageViewerTransform(
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
)

/** Размер картинки, вписанной в область [container] с сохранением пропорций. */
internal fun fitImageSize(container: Size, aspectRatio: Float): Size {
    if (container.width <= 0f || container.height <= 0f) return Size.Zero
    val aspect = if (aspectRatio.isFinite() && aspectRatio > 0f) aspectRatio else 1f
    return if (container.width / container.height > aspect) {
        val height = container.height
        Size(height * aspect, height)
    } else {
        val width = container.width
        Size(width, width / aspect)
    }
}

/** Возвращает точки картинки в пределах её нарисованного прямоугольника. */
internal fun insideFittedImage(point: Offset, container: Size, aspectRatio: Float): Boolean {
    val fitted = fitImageSize(container, aspectRatio)
    if (fitted.width <= 0f || fitted.height <= 0f) return false
    val left = (container.width - fitted.width) / 2f
    val top = (container.height - fitted.height) / 2f
    return point.x in left..(left + fitted.width) &&
        point.y in top..(top + fitted.height)
}

/** Не даёт сдвинуть картинку за пределы экрана и оставить пустые поля. */
internal fun clampImageViewerOffset(
    offset: Offset,
    scale: Float,
    container: Size,
    aspectRatio: Float,
): Offset {
    val fitted = fitImageSize(container, aspectRatio)
    if (fitted.width <= 0f || fitted.height <= 0f) return Offset.Zero
    val safeScale = scale.coerceAtLeast(1f)
    val maxX = ((fitted.width * safeScale - container.width) / 2f).coerceAtLeast(0f)
    val maxY = ((fitted.height * safeScale - container.height) / 2f).coerceAtLeast(0f)
    return Offset(
        offset.x.coerceIn(-maxX, maxX),
        offset.y.coerceIn(-maxY, maxY),
    )
}

/**
 * Применяет жест к картинке: масштаб вокруг точки между пальцами и сдвиг.
 * При изменении масштаба точка под [centroid] остаётся на месте.
 */
internal fun applyImageViewerGesture(
    transform: ImageViewerTransform,
    centroid: Offset,
    pan: Offset,
    zoomChange: Float,
    container: Size,
    aspectRatio: Float,
): ImageViewerTransform {
    if (container.width <= 0f || container.height <= 0f) return transform
    val oldScale = transform.scale.coerceIn(1f, IMAGE_VIEWER_MAX_SCALE)
    val zoom = if (zoomChange.isFinite() && zoomChange > 0f) zoomChange else 1f
    val newScale = (oldScale * zoom).coerceIn(1f, IMAGE_VIEWER_MAX_SCALE)
    val factor = newScale / oldScale
    val center = Offset(container.width / 2f, container.height / 2f)
    val fromCenter = centroid - center
    val current = clampImageViewerOffset(transform.offset, oldScale, container, aspectRatio)
    val nextOffset = fromCenter - (fromCenter - current) * factor + pan
    return ImageViewerTransform(
        scale = newScale,
        offset = clampImageViewerOffset(nextOffset, newScale, container, aspectRatio),
    )
}

/**
 * Долгое нажатие по картинке, не мешающее тапам и прокрутке родителя:
 * события не перехватываются, пока палец остаётся на месте внутри
 * нарисованного прямоугольника изображения.
 */
@Composable
internal fun Modifier.onImageLongPress(
    aspectRatio: Float,
    onLongPress: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentAspect by rememberUpdatedState(aspectRatio)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!insideFittedImage(
                    point = down.position,
                    container = Size(size.width.toFloat(), size.height.toFloat()),
                    aspectRatio = currentAspect,
                )
            ) {
                return@awaitEachGesture
            }
            var canceled = false
            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty() || pressed.size > 1) {
                        canceled = true
                        break
                    }
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null ||
                        (change.position - down.position).getDistance() >
                        viewConfiguration.touchSlop
                    ) {
                        canceled = true
                        break
                    }
                }
            }
            if (!canceled) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnLongPress()
            }
        }
    }
}

/**
 * Полноэкранный просмотр иллюстрации: щипок меняет масштаб, перетаскивание
 * двигает увеличенную картинку, короткий тап или «Назад» возвращают к чтению.
 */
@Composable
internal fun ReaderImageViewer(
    bookId: String,
    file: File,
    format: BookFormat,
    image: ChapterImage,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val imageState = rememberBookImage(bookId, file, format, image)
    val bitmap = (imageState as? BookImageState.Ready)?.bitmap
    val aspect = bitmap?.let { it.width.toFloat() / it.height.coerceAtLeast(1) }
        ?: image.aspectRatio
    val currentAspect by rememberUpdatedState(aspect)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val transformState = remember(image.sourceRef) { mutableStateOf(ImageViewerTransform()) }

    BackHandler(onBack = onDismiss)

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
            .pointerInput(image.sourceRef) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = false
                    var multiTouch = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break
                        if (pressedCount > 1) multiTouch = true
                        val pointer = event.changes.firstOrNull { it.id == down.id }
                        if (!moved && !multiTouch && pointer != null &&
                            (pointer.position - down.position).getDistance() >
                            viewConfiguration.touchSlop
                        ) {
                            moved = true
                        }
                        if (moved || multiTouch) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val container = containerSize
                            if (centroid.isSpecified &&
                                container.width > 0 && container.height > 0 &&
                                (zoom != 1f || pan != Offset.Zero)
                            ) {
                                transformState.value = applyImageViewerGesture(
                                    transform = transformState.value,
                                    centroid = centroid,
                                    pan = pan,
                                    zoomChange = zoom,
                                    container = Size(
                                        container.width.toFloat(),
                                        container.height.toFloat(),
                                    ),
                                    aspectRatio = currentAspect,
                                )
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                    if (!moved && !multiTouch) currentOnDismiss()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when (imageState) {
            is BookImageState.Ready -> {
                val displayedAspect = imageState.bitmap.width.toFloat() /
                    imageState.bitmap.height.coerceAtLeast(1)
                Image(
                    bitmap = imageState.bitmap,
                    contentDescription = image.alt?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.illustration),
                    contentScale = ContentScale.Fit,
                    colorFilter = if (imageState.monochromeInk) {
                        ColorFilter.tint(Color.White, BlendMode.SrcIn)
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val transform = transformState.value
                            val clamped = clampImageViewerOffset(
                                offset = transform.offset,
                                scale = transform.scale,
                                container = Size(size.width, size.height),
                                aspectRatio = displayedAspect,
                            )
                            scaleX = transform.scale
                            scaleY = transform.scale
                            translationX = clamped.x
                            translationY = clamped.y
                        },
                )
            }

            BookImageState.Loading -> CircularProgressIndicator(color = Color.White)

            BookImageState.Failed -> Text(
                text = stringResource(R.string.illustration_load_failed),
                color = Color.White,
            )
        }
    }
}
