package com.reader.app.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.reader.app.data.Book
import com.reader.app.parser.BookImages
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ImageInfo
import java.io.File

/**
 * Полноэкранный просмотр иллюстрации: колесо мыши меняет масштаб,
 * перетаскивание двигает увеличенную картинку, двойной клик сбрасывает вид.
 */
@Composable
internal fun DesktopImageViewer(
    book: Book,
    bookFile: File,
    image: ChapterImage,
    onDismiss: () -> Unit,
) {
    var bitmap by remember(image.sourceRef) { mutableStateOf<ImageBitmap?>(null) }
    var monochromeInk by remember(image.sourceRef) { mutableStateOf(false) }
    LaunchedEffect(image.sourceRef) {
        val bytes = runCatching { BookImages.load(bookFile, book.format, image) }.getOrNull()
        bitmap = bytes?.let(::decodeImage)
        monochromeInk = bytes?.let(ImageInfo::isMonochromeInk) == true
    }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.94f))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, 6f)
                    scale = next
                    offset = if (next <= 1f) Offset.Zero else offset + pan
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                            val next = (scale * (1f - delta * 0.12f)).coerceIn(1f, 6f)
                            scale = next
                            if (next <= 1f) offset = Offset.Zero
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = 1f
                        offset = Offset.Zero
                    },
                )
            },
    ) {
        val picture = bitmap
        if (picture != null) {
            Image(
                bitmap = picture,
                contentDescription = image.alt,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                contentScale = ContentScale.Fit,
                colorFilter = if (monochromeInk) {
                    ColorFilter.tint(Color.White, BlendMode.SrcIn)
                } else {
                    null
                },
            )
        } else {
            Text(
                "Загрузка иллюстрации…",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(44.dp),
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = "Закрыть",
                tint = Color.White,
            )
        }
        Text(
            "Колесо — масштаб, перетаскивание — сдвиг, двойной клик — сброс",
            color = Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        )
    }
}
