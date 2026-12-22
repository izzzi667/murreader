package com.reader.app.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.reader.app.data.BookFormat
import com.reader.app.parser.BookImages
import com.reader.app.parser.ChapterImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Декодирует картинку с уменьшением под [maxSize] по большей стороне. */
fun decodeImage(bytes: ByteArray, maxSize: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2

    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

fun decodeImage(file: File, maxSize: Int): ImageBitmap? =
    runCatching { decodeImage(file.readBytes(), maxSize) }.getOrNull()

/** Кэш иллюстраций: ограничен восьмой частью доступной памяти приложения. */
object BookImageCache {
    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun put(key: String, value: ImageBitmap) {
        cache.put(key, value)
    }
}

sealed interface BookImageState {
    data object Loading : BookImageState
    data object Failed : BookImageState
    data class Ready(val bitmap: ImageBitmap) : BookImageState
}

@Composable
fun rememberBookImage(
    bookId: String,
    file: File,
    format: BookFormat,
    image: ChapterImage,
): BookImageState {
    val key = "$bookId:${image.sourceRef}"
    var state by remember(key) { mutableStateOf<BookImageState>(BookImageState.Loading) }
    LaunchedEffect(key) {
        BookImageCache.get(key)?.let {
            state = BookImageState.Ready(it)
            return@LaunchedEffect
        }
        val bitmap = withContext(Dispatchers.IO) {
            BookImages.load(file, format, image)?.let { decodeImage(it, 1600) }
        }
        state = if (bitmap != null) {
            BookImageCache.put(key, bitmap)
            BookImageState.Ready(bitmap)
        } else {
            BookImageState.Failed
        }
    }
    return state
}

@Composable
fun BookImageView(
    bookId: String,
    file: File?,
    format: BookFormat,
    image: ChapterImage,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
) {
    if (file == null) return
    when (val state = rememberBookImage(bookId, file, format, image)) {
        is BookImageState.Ready -> Image(
            bitmap = state.bitmap,
            contentDescription = image.alt,
            modifier = if (onLongPress != null) {
                val aspect = state.bitmap.width.toFloat() /
                    state.bitmap.height.coerceAtLeast(1)
                modifier.onImageLongPress(aspect, onLongPress)
            } else {
                modifier
            },
            contentScale = ContentScale.Fit,
        )

        BookImageState.Loading -> Box(
            modifier.heightIn(min = 80.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(20.dp))
        }

        BookImageState.Failed -> Unit
    }
}
