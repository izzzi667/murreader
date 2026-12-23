package com.reader.app.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.data.Book
import com.reader.app.desktop.AppState

/** Короткая анимация раскрытия книги при переходе из библиотеки в читалку. */
@Composable
internal fun BookOpeningOverlay(state: AppState, book: Book) {
    val cover = remember(book.id) { state.library.coverFile(book) }
    val progress = remember(book.id) { Animatable(0f) }
    LaunchedEffect(book.id) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 650))
    }
    val value = progress.value
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f * value)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            BookCover(
                library = state.library,
                file = cover,
                title = book.title,
                modifier = Modifier
                    .size(width = 230.dp, height = 320.dp)
                    .graphicsLayer {
                        scaleX = 0.82f + 0.18f * value
                        scaleY = 0.82f + 0.18f * value
                        alpha = 0.55f + 0.45f * value
                    },
                corner = 14.dp,
            )
            Text(
                book.title,
                modifier = Modifier.padding(top = 18.dp),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
