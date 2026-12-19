package com.reader.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.R

/** Засечка главы на полосе прогресса. */
internal data class ChapterTick(val fraction: Float, val title: String)

/** Процент чтения: у начала большой книги честнее показать «<1%», чем «0%». */
internal fun formatPercent(fraction: Float): String {
    val value = fraction.coerceIn(0f, 1f) * 100f
    return if (value > 0f && value < 1f) "<1%" else "${value.toInt()}%"
}

/** Верхняя строка: книга, переход в библиотеку и общие настройки. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderTopBar(
    title: String,
    author: String?,
    onLibrary: () -> Unit,
    onSettings: () -> Unit,
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (!author.isNullOrBlank()) {
                    Text(
                        author,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onLibrary) {
                Icon(
                    Icons.Filled.Home,
                    contentDescription = stringResource(R.string.library),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
        actions = {
            IconButton(onClick = onSettings) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.settings),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}

/** Нижняя панель: прогресс, часы и действия для чтения. */
@Composable
internal fun ReaderBottomBar(
    progress: Float,
    ticks: List<ChapterTick>,
    clock: String?,
    percent: String?,
    showClock: Boolean,
    showPercent: Boolean,
    showProgress: Boolean,
    bookmarked: Boolean,
    onSeek: (Float) -> Unit,
    onSearch: () -> Unit,
    onToggleBookmark: () -> Unit,
    onNotes: () -> Unit,
    onChapters: () -> Unit,
    onFonts: () -> Unit,
    bookmarkTicks: List<Float> = emptyList(),
) {
    Surface {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(top = 2.dp, bottom = 6.dp),
        ) {
            if (showClock || showPercent) {
                ReaderStatusLine(
                    clock = clock.takeIf { showClock },
                    percent = percent.takeIf { showPercent },
                )
            }
            if (showProgress) {
                ReaderProgressBar(progress = progress, ticks = ticks, onSeek = onSeek, bookmarkTicks = bookmarkTicks)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onSearch) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onToggleBookmark) {
                    Icon(
                        if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = stringResource(
                            if (bookmarked) R.string.remove_bookmark else R.string.add_bookmark,
                        ),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onNotes) {
                    Icon(
                        Icons.Filled.EditNote,
                        contentDescription = stringResource(R.string.notes),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onChapters) {
                    Icon(
                        Icons.AutoMirrored.Filled.Toc,
                        contentDescription = stringResource(R.string.contents),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                TextButton(onClick = onFonts) {
                    Text(
                        "Aa",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/** Часы и процент в одну линию. */
@Composable
internal fun ReaderStatusLine(clock: String?, percent: String?, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (clock != null) {
            Text(
                clock,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.weight(1f))
        if (percent != null) {
            Text(
                percent,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Полоса прогресса с засечками глав.
 *
 * Прямой тап ничего не делает: перемотка включается отдельным режимом по долгому
 * нажатию, в нём есть слайдер и подтверждение «Перейти».
 */
@Composable
internal fun ReaderProgressBar(
    progress: Float,
    ticks: List<ChapterTick>,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    bookmarkTicks: List<Float> = emptyList(),
) {
    var seeking by remember { mutableStateOf(false) }
    var target by remember(progress) { mutableStateOf(progress.coerceIn(0f, 1f)) }
    val bookmarkColor = MaterialTheme.colorScheme.tertiary

    if (seeking) {
        Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    chapterAt(ticks, target).orEmpty(),
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(formatPercent(target), style = MaterialTheme.typography.labelMedium)
            }
            Slider(value = target, onValueChange = { target = it }, valueRange = 0f..1f)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { seeking = false }) { Text(stringResource(R.string.cancel)) }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        seeking = false
                        onSeek(target)
                    },
                ) { Text(stringResource(R.string.go_to)) }
            }
        }
    } else {
        val track = MaterialTheme.colorScheme.surfaceVariant
        val fill = MaterialTheme.colorScheme.primary
        val tickColor = MaterialTheme.colorScheme.outline
        Box(
            modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { offset ->
                        target = (offset.x / size.width).coerceIn(0f, 1f)
                        seeking = true
                    })
                },
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
            ) {
                val centerY = size.height / 2
                val stroke = 3.dp.toPx()
                drawLine(track, Offset(0f, centerY), Offset(size.width, centerY), stroke, StrokeCap.Round)

                // Засечки глав: слишком близкие пропускаем, чтобы не было «штрихкода».
                val minGap = 6.dp.toPx()
                var lastX = -minGap
                ticks.forEach { tick ->
                    val x = size.width * tick.fraction.coerceIn(0f, 1f)
                    if (x - lastX < minGap) return@forEach
                    lastX = x
                    drawLine(
                        tickColor.copy(alpha = 0.5f),
                        Offset(x, centerY - 4.dp.toPx()),
                        Offset(x, centerY + 4.dp.toPx()),
                        1.dp.toPx(),
                    )
                }

                // Заливка прогресса поверх засечек.
                val filled = size.width * progress.coerceIn(0f, 1f)
                drawLine(fill, Offset(0f, centerY), Offset(filled, centerY), stroke, StrokeCap.Round)
                drawCircle(fill, radius = 3.dp.toPx(), center = Offset(filled, centerY))

                // Закладки: точки под полосой, чтобы их было видно и без текста.
                bookmarkTicks.forEach { fraction ->
                    drawCircle(
                        bookmarkColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(size.width * fraction.coerceIn(0f, 1f), centerY + 7.dp.toPx()),
                    )
                }
            }
        }
    }
}

/** Минимальная строка прогресса поверх текста в полноэкранном режиме. */
@Composable
internal fun ReaderFullscreenOverlay(
    progress: Float,
    ticks: List<ChapterTick>,
    clock: String?,
    percent: String?,
    showProgress: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    bookmarkTicks: List<Float> = emptyList(),
) {
    if (clock == null && percent == null && !showProgress) return
    Column(modifier.fillMaxWidth().padding(bottom = 2.dp)) {
        ReaderStatusLine(clock = clock, percent = percent)
        if (showProgress) {
            ReaderProgressBar(
                progress = progress,
                ticks = ticks,
                onSeek = onSeek,
                modifier = Modifier.padding(bottom = 2.dp),
                bookmarkTicks = bookmarkTicks,
            )
        }
    }
}

private fun chapterAt(ticks: List<ChapterTick>, fraction: Float): String? {
    var title: String? = ticks.firstOrNull()?.title
    for (tick in ticks) if (tick.fraction <= fraction) title = tick.title
    return title
}
