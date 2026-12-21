package com.reader.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reader.app.R

/** Засечка главы на полосе прогресса. */
internal data class ChapterTick(val fraction: Float, val title: String)

/** Процент чтения: у начала большой книги честнее показать «<1%», чем «0%». */
internal fun formatPercent(fraction: Float): String {
    val value = fraction.coerceIn(0f, 1f) * 100f
    return if (value > 0f && value < 1f) "<1%" else "${value.toInt()}%"
}

/** Прогресс в страницах: «прочитано / всего» по оценке объёма книги. */
internal fun progressPagesLabel(fraction: Float, totalPages: Int): String {
    val total = totalPages.coerceAtLeast(1)
    val value = fraction.coerceIn(0f, 1f)
    val read = when {
        value <= 0f -> 0
        value >= 1f -> total
        else -> kotlin.math.ceil(value * total).toInt().coerceIn(1, total)
    }
    return "$read / $total"
}

/** Верхняя строка: книга, переход в библиотеку и общие настройки. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderTopBar(
    title: String,
    author: String?,
    onLibrary: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        title = {
            Column {
                Text(
                    title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!author.isNullOrBlank()) {
                    Text(
                        author,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onLibrary) {
                AppIcon(
                    MurIcons.Home,
                    contentDescription = stringResource(R.string.library),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
        actions = {
            IconButton(onClick = onSettings) {
                AppIcon(
                    MurIcons.Settings,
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
    onSync: () -> Unit,
    onFonts: () -> Unit,
    onTts: () -> Unit = {},
    ttsActive: Boolean = false,
    bookmarkTicks: List<Float> = emptyList(),
    /** Отступ от скруглений экрана, чтобы счётчик не залезал на угол. */
    cornerInset: Dp = 0.dp,
    /** Идёт пересборка страниц: показываем только трек, без заполнения. */
    progressLoading: Boolean = false,
) {
    val cornerExtra = (cornerInset * 0.25f).coerceIn(0.dp, 8.dp)
    val horizontalPadding = 12.dp + cornerExtra
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(top = 2.dp, bottom = 6.dp),
        ) {
            // Время и процент справа от полосы, сама полоса уже.
            // Высота строки постоянна: скрытие полосы не должно менять вёрстку,
            // иначе пересчёт страниц зациклится на собственной перестройке.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .heightIn(min = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showProgress) {
                    ReaderProgressBar(
                        progress = progress,
                        ticks = ticks,
                        onSeek = onSeek,
                        bookmarkTicks = bookmarkTicks,
                        modifier = Modifier.weight(1f),
                        loading = progressLoading,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (showClock && clock != null) {
                    Text(
                        clock,
                        Modifier.padding(start = 10.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (showPercent && percent != null) {
                    Text(
                        percent,
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp + cornerExtra),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onSearch) {
                    AppIcon(
                        MurIcons.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onToggleBookmark) {
                    AppIcon(
                        if (bookmarked) MurIcons.Bookmark else MurIcons.BookmarkBorder,
                        contentDescription = stringResource(
                            if (bookmarked) R.string.remove_bookmark else R.string.add_bookmark,
                        ),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onNotes) {
                    AppIcon(
                        MurIcons.EditNote,
                        contentDescription = stringResource(R.string.notes),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onChapters) {
                    AppIcon(
                        MurIcons.Toc,
                        contentDescription = stringResource(R.string.contents),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onSync) {
                    AppIcon(
                        MurIcons.CloudSync,
                        contentDescription = stringResource(R.string.kosync),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onTts) {
                    AppIcon(
                        MurIcons.RecordVoiceOver,
                        contentDescription = stringResource(
                            if (ttsActive) R.string.tts_stop else R.string.tts_start,
                        ),
                        tint = if (ttsActive) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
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
    loading: Boolean = false,
) {
    var seeking by remember { mutableStateOf(false) }
    var target by remember(progress) { mutableStateOf(progress.coerceIn(0f, 1f)) }
    val bookmarkColor = MaterialTheme.colorScheme.tertiary
    val haptics = LocalHapticFeedback.current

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
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        target = (offset.x / size.width).coerceIn(0f, 1f)
                        seeking = true
                    })
                },
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
            ) {
                val centerY = size.height / 2
                val stroke = 3.dp.toPx()
                drawLine(track, Offset(0f, centerY), Offset(size.width, centerY), stroke, StrokeCap.Round)

                // Пока страницы пересобираются, заполнение и засечки скачут:
                // оставляем только трек и рисуем прогресс, когда он готов.
                if (!loading) {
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
}

/** Высота минимальной строки прогресса в полноэкранном режиме (без системных отступов). */
internal val FullscreenOverlayHeight = 32.dp

/** Минимальная строка прогресса в полноэкранном режиме. */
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
    cornerInset: Dp = 0.dp,
) {
    if (clock == null && percent == null && !showProgress) return
    val cornerExtra = (cornerInset * 0.25f).coerceIn(0.dp, 8.dp)
    Row(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.86f))
            .height(FullscreenOverlayHeight)
            .padding(horizontal = 12.dp + cornerExtra, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showProgress) {
            ReaderProgressBar(
                progress = progress,
                ticks = ticks,
                onSeek = onSeek,
                bookmarkTicks = bookmarkTicks,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        clock?.let {
            Text(
                it,
                Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        percent?.let {
            Text(
                it,
                Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun chapterAt(ticks: List<ChapterTick>, fraction: Float): String? {
    var title: String? = ticks.firstOrNull()?.title
    for (tick in ticks) if (tick.fraction <= fraction) title = tick.title
    return title
}
