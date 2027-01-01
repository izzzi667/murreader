package com.reader.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.reader.app.R
import com.reader.app.data.AchievementState
import com.reader.app.data.AchievementCategory
import com.reader.app.data.Gamification
import com.reader.app.data.HeatmapCell
import com.reader.app.data.ProgressData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Запрос на предпросмотр и публикацию картинки прогресса. */
sealed interface ProgressShareRequest {
    data object Heatmap : ProgressShareRequest
    data class Achievement(val id: String) : ProgressShareRequest
}

private val RussianLocale = Locale("ru")
private val DayMonthFormatter = DateTimeFormatter.ofPattern("d MMMM", RussianLocale)
private val FullDateFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", RussianLocale)
private val PeriodFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", RussianLocale)

@Composable
private fun rememberSharePalette(): ProgressSharePalette {
    val scheme = MaterialTheme.colorScheme
    val bg = scheme.background
    val card = scheme.surfaceContainerLow
    val accent = scheme.primary
    val text = scheme.onBackground
    val muted = scheme.onSurfaceVariant
    return remember(bg, card, accent, text, muted) {
        val empty = lerp(card, text, 0.12f)
        ProgressSharePalette(
            background = bg.toArgb(),
            card = card.toArgb(),
            accent = accent.toArgb(),
            text = text.toArgb(),
            muted = muted.toArgb(),
            levels = IntArray(5) { level ->
                when (level) {
                    0 -> empty.toArgb()
                    1 -> lerp(empty, accent, 0.32f).toArgb()
                    2 -> lerp(empty, accent, 0.56f).toArgb()
                    3 -> lerp(empty, accent, 0.78f).toArgb()
                    else -> accent.toArgb()
                }
            },
        )
    }
}

@Composable
private fun durationLabel(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours > 0 && rest > 0 -> stringResource(R.string.progress_hours, hours, rest)
        hours > 0 -> stringResource(R.string.progress_hours_short, hours)
        else -> stringResource(R.string.progress_minutes, rest)
    }
}

@Composable
private fun streakLabel(days: Int): String = stringResource(R.string.progress_streak_days, days)

private fun heatColor(level: Int, accent: Color, empty: Color): Color = when (level) {
    0 -> empty
    1 -> lerp(empty, accent, 0.28f)
    2 -> lerp(empty, accent, 0.5f)
    3 -> lerp(empty, accent, 0.75f)
    else -> accent
}

// ---------- Блок на главной ----------

@Composable
fun ProgressSection(
    data: ProgressData,
    goalMinutes: Int,
    onOpenDetails: () -> Unit,
    onShareHeatmap: () -> Unit,
    onAchievementClick: (AchievementState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    val derived = remember(data, today) { Gamification.derive(data, today) }
    val states = remember(data, today) { Gamification.evaluate(data, today) }
    val cells = remember(data, today) { Gamification.yearHeatmapCells(data, today) }
    val unlocked = states.filter { it.unlocked }
    val featured = remember(states) {
        val recent = states.filter { it.unlocked }.sortedByDescending { it.unlockedAt }.take(4)
        if (recent.size >= 4) {
            recent
        } else {
            val upcoming = states
                .filter { !it.unlocked && it.progress > 0f }
                .sortedByDescending { it.progress }
                .take(4 - recent.size)
            recent + upcoming
        }
    }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.progress_block_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(
                            R.string.progress_unlocked_count,
                            unlocked.size,
                            states.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onShareHeatmap) {
                    AppIcon(
                        MurIcons.Share,
                        contentDescription = stringResource(R.string.progress_share_year),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                TextButton(onClick = onOpenDetails) {
                    Text(stringResource(R.string.progress_more))
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatCell(
                    label = stringResource(R.string.progress_streak),
                    value = streakLabel(derived.currentStreak),
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = stringResource(R.string.progress_today),
                    value = durationLabel(derived.todayActiveMinutes),
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = stringResource(R.string.progress_week),
                    value = durationLabel(derived.weekActiveMinutes),
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = stringResource(R.string.progress_total),
                    value = durationLabel(derived.totalActiveMinutes),
                    modifier = Modifier.weight(1f),
                )
            }

            if (goalMinutes > 0) {
                val met = derived.todayActiveMinutes >= goalMinutes
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (met) {
                            stringResource(R.string.progress_goal_met)
                        } else {
                            stringResource(
                                R.string.progress_goal_progress,
                                derived.todayActiveMinutes,
                                goalMinutes,
                            )
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (met) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(
                        progress = { (derived.todayActiveMinutes.toFloat() / goalMinutes).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp),
                    )
                }
            }

            ProgressHeatmap(
                cells = cells,
                goalMinutes = goalMinutes,
                selectedDate = selectedDate,
                onSelect = { selectedDate = it },
            )
            selectedDate?.let { DaySummaryLine(data = data, date = it, goalMinutes = goalMinutes) }
            HeatmapLegend()

            if (featured.isNotEmpty()) {
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.progress_featured_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.progress_heatmap_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    featured.forEach { state ->
                        AchievementChip(state = state, onClick = { onAchievementClick(state) })
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProgressHeatmap(
    cells: List<HeatmapCell>,
    goalMinutes: Int,
    selectedDate: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    cellSize: Dp = 11.dp,
    gap: Dp = 3.dp,
) {
    val accent = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val selection = MaterialTheme.colorScheme.onSurface
    val scroll = rememberScrollState(initial = 100000)
    val weeks = remember(cells) { cells.chunked(7) }
    val monthLabels = listOf(
        stringResource(R.string.progress_month_jan),
        stringResource(R.string.progress_month_feb),
        stringResource(R.string.progress_month_mar),
        stringResource(R.string.progress_month_apr),
        stringResource(R.string.progress_month_may),
        stringResource(R.string.progress_month_jun),
        stringResource(R.string.progress_month_jul),
        stringResource(R.string.progress_month_aug),
        stringResource(R.string.progress_month_sep),
        stringResource(R.string.progress_month_oct),
        stringResource(R.string.progress_month_nov),
        stringResource(R.string.progress_month_dec),
    )
    val weekLabels = remember(weeks, monthLabels) {
        var lastMonth = -1
        weeks.mapIndexed { index, week ->
            val marker = week.firstOrNull { it.inYear && it.date.dayOfMonth == 1 }?.date
                ?: if (index == 0) week.firstOrNull { it.inYear }?.date else null
            val month = marker?.monthValue
            if (month != null && month != lastMonth) {
                lastMonth = month
                monthLabels.getOrElse(month - 1) { "" }
            } else {
                ""
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        weeks.forEachIndexed { weekIndex, week ->
            Column(
                Modifier.width(cellSize),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                Text(
                    weekLabels.getOrElse(weekIndex) { "" },
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .height(12.dp)
                        .wrapContentWidth(Alignment.Start, unbounded = true),
                )
                week.forEach { cell ->
                    val shape = RoundedCornerShape(3.dp)
                    val metGoal = goalMinutes > 0 && cell.inYear && !cell.future &&
                        (cell.day?.activeMinutes ?: 0) >= goalMinutes
                    val background = if (!cell.inYear) {
                        Color.Transparent
                    } else {
                        heatColor(cell.level, accent, empty)
                    }
                    Box(
                        Modifier
                            .size(cellSize)
                            .clip(shape)
                            .background(background)
                            .then(
                                if (cell.date == selectedDate) {
                                    Modifier.border(1.5.dp, selection, shape)
                                } else {
                                    Modifier
                                },
                            )
                            .then(
                                if (cell.inYear && !cell.future) {
                                    Modifier.clickable { onSelect(cell.date) }
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (metGoal) {
                            Box(
                                Modifier
                                    .size(3.dp)
                                    .clip(CircleShape)
                                    .background(if (cell.level >= 3) onPrimary else accent),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatmapLegend() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val accent = MaterialTheme.colorScheme.primary
        val empty = MaterialTheme.colorScheme.surfaceVariant
        Text(
            stringResource(R.string.progress_legend_less),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (level in 0..4) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(heatColor(level, accent, empty)),
            )
        }
        Text(
            stringResource(R.string.progress_legend_more),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DaySummaryLine(data: ProgressData, date: LocalDate, goalMinutes: Int) {
    val day = data.days[date.toString()]
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            date.format(DayMonthFormatter),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        if (day == null || (day.activeSeconds == 0L && day.appSeconds == 0L)) {
            Text(
                stringResource(R.string.progress_day_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val parts = buildList {
                if (day.readMinutes > 0) add(stringResource(R.string.progress_day_read, day.readMinutes))
                if (day.listenMinutes > 0) add(stringResource(R.string.progress_day_listen, day.listenMinutes))
                if (day.appMinutes > 0) add(stringResource(R.string.progress_day_app, day.appMinutes))
                if (day.books.isNotEmpty()) add(stringResource(R.string.progress_day_books, day.books.size))
                if (goalMinutes > 0 && day.activeMinutes >= goalMinutes) {
                    add(stringResource(R.string.progress_day_goal_met))
                }
            }
            Text(
                parts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AchievementChip(state: AchievementState, onClick: () -> Unit) {
    val enabled = state.unlocked
    val artRes = state.visibleArtRes
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.widthIn(min = 120.dp, max = 172.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (artRes != null) {
                Image(
                    painter = painterResource(artRes),
                    contentDescription = stringResource(state.def.titleRes),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Text(
                    state.def.icon,
                    fontSize = 22.sp,
                    modifier = Modifier.alpha(0.45f),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(state.def.titleRes),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (!enabled) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                }
            }
        }
    }
}

// ---------- Вкладка «Прогресс» ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressScreen(
    data: ProgressData,
    goalMinutes: Int,
    onShareHeatmap: () -> Unit,
    onAchievementClick: (AchievementState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    val derived = remember(data, today) { Gamification.derive(data, today) }
    val states = remember(data, today) { Gamification.evaluate(data, today) }
    val cells = remember(data, today) { Gamification.yearHeatmapCells(data, today) }
    val unlockedCount = remember(states) { states.count { it.unlocked } }
    var filter by remember { mutableStateOf(AchievementFilter.All) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }

    val sorted = remember(states) {
        val unlocked = states.filter { it.unlocked }.sortedByDescending { it.unlockedAt }
        val locked = states.filter { !it.unlocked }.sortedWith(
            compareByDescending<AchievementState> { it.progress > 0f }
                .thenByDescending { it.progress },
        )
        unlocked + locked
    }
    val visible = remember(sorted, filter) {
        when (filter) {
            AchievementFilter.All -> sorted
            AchievementFilter.Unlocked -> sorted.filter { it.unlocked }
            AchievementFilter.Locked -> sorted.filter { !it.unlocked }
        }
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCell(
                            label = stringResource(R.string.progress_streak),
                            value = streakLabel(derived.currentStreak),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = stringResource(R.string.progress_best_streak),
                            value = streakLabel(derived.bestStreak),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = stringResource(R.string.progress_days_active),
                            value = derived.activeDays.toString(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCell(
                            label = stringResource(R.string.progress_today),
                            value = durationLabel(derived.todayActiveMinutes),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = stringResource(R.string.progress_week),
                            value = durationLabel(derived.weekActiveMinutes),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = stringResource(R.string.progress_total),
                            value = durationLabel(derived.totalActiveMinutes),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCell(
                            label = stringResource(R.string.progress_read_total),
                            value = durationLabel(derived.totalReadMinutes),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = stringResource(R.string.progress_listen_total),
                            value = durationLabel(derived.totalListenMinutes),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = stringResource(R.string.progress_app_total),
                            value = durationLabel((derived.totalAppSeconds / 60L).toInt()),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (goalMinutes > 0) {
                        val met = derived.todayActiveMinutes >= goalMinutes
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (met) {
                                    stringResource(R.string.progress_goal_met)
                                } else {
                                    stringResource(
                                        R.string.progress_goal_progress,
                                        derived.todayActiveMinutes,
                                        goalMinutes,
                                    )
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (met) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            LinearProgressIndicator(
                                progress = {
                                    (derived.todayActiveMinutes.toFloat() / goalMinutes).coerceIn(0f, 1f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp),
                            )
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(R.string.progress_share_year_subtitle),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    ProgressHeatmap(
                        cells = cells,
                        goalMinutes = goalMinutes,
                        selectedDate = selectedDate,
                        onSelect = { selectedDate = it },
                    )
                    selectedDate?.let {
                        DaySummaryLine(data = data, date = it, goalMinutes = goalMinutes)
                    }
                    HeatmapLegend()
                    Button(onClick = onShareHeatmap) {
                        AppIcon(MurIcons.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.progress_share_year))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.progress_achievements),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(
                        R.string.progress_unlocked_count,
                        unlockedCount,
                        states.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                AchievementFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(stringResource(item.labelRes)) },
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                visible.forEach { state ->
                    AchievementCard(
                        state = state,
                        onClick = { onAchievementClick(state) },
                    )
                }
            }
        }
    }
}

private enum class AchievementFilter(val labelRes: Int) {
    All(R.string.progress_filter_all),
    Unlocked(R.string.progress_filter_unlocked),
    Locked(R.string.progress_filter_locked),
}

@Composable
private fun AchievementCard(state: AchievementState, onClick: () -> Unit) {
    val artRes = state.visibleArtRes
    // У открытого достижения показываем картинку, у закрытого — только иконку.
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (artRes != null) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.width(160.dp),
    ) {
        if (artRes != null) {
            Column(
                Modifier.padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp)),
                ) {
                    Image(
                        painter = painterResource(artRes),
                        contentDescription = stringResource(state.def.titleRes),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "✓",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Text(
                    stringResource(state.def.titleRes),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            // Закрытые достижения серые; начатые показывают полоску прогресса, неначатые — просто серые.
            val notStarted = state.progress <= 0f
            val contentAlpha = if (notStarted) 0.38f else 0.65f
            Column(
                Modifier.padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.def.icon,
                        fontSize = 26.sp,
                        modifier = Modifier.alpha(contentAlpha),
                    )
                }
                Text(
                    stringResource(state.def.titleRes),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                )
                if (!notStarted) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                    )
                }
            }
        }
    }
}

// ---------- Диалог достижения ----------

@Composable
fun AchievementDialog(
    state: AchievementState,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
) {
    val artRes = state.visibleArtRes
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = if (artRes == null) {
            { Text(state.def.icon, fontSize = 40.sp) }
        } else {
            null
        },
        title = {
            Text(
                stringResource(state.def.titleRes),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (artRes != null) {
                    Image(
                        painter = painterResource(artRes),
                        contentDescription = stringResource(state.def.titleRes),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(200.dp)
                            .clip(RoundedCornerShape(18.dp)),
                    )
                }
                Text(
                    stringResource(state.def.descRes),
                    textAlign = TextAlign.Center,
                )
                if (state.unlocked) {
                    if (state.unlockedAt > 0L) {
                        val date = Instant.ofEpochMilli(state.unlockedAt)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                            .format(FullDateFormatter)
                        Text(
                            stringResource(R.string.progress_unlocked_at, date),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    )
                    Text(
                        stringResource(R.string.progress_percent, (state.progress * 100f).toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (state.unlocked) {
                TextButton(onClick = onShare) {
                    Text(stringResource(R.string.progress_share))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.progress_close))
                }
            }
        },
        dismissButton = if (state.unlocked) {
            {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.progress_close))
                }
            }
        } else {
            null
        },
    )
}

// ---------- Предпросмотр и отправка картинки ----------

@Composable
fun ProgressShareDialog(
    request: ProgressShareRequest,
    data: ProgressData,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = rememberSharePalette()
    val today = LocalDate.now()
    val derived = remember(data, today) { Gamification.derive(data, today) }
    val states = remember(data, today) { Gamification.evaluate(data, today) }
    val heatmapStrings = HeatmapShareStrings(
        appName = stringResource(R.string.app_name),
        heatmapTitle = stringResource(R.string.progress_share_year_subtitle),
        periodLabel = remember(today) {
            val start = LocalDate.of(today.year, 1, 1)
            val end = LocalDate.of(today.year, 12, 31)
            "${start.format(PeriodFormatter)} — ${end.format(PeriodFormatter)}"
        },
        streakLabel = stringResource(R.string.progress_share_streak_label),
        activeDaysLabel = stringResource(R.string.progress_share_days_label),
        totalLabel = stringResource(R.string.progress_total),
        achievementsLabel = stringResource(R.string.progress_achievements),
        lessLabel = stringResource(R.string.progress_legend_less),
        moreLabel = stringResource(R.string.progress_legend_more),
        readLabel = stringResource(R.string.progress_share_read_label),
        listenLabel = stringResource(R.string.progress_share_listen_label),
        bestStreakLabel = stringResource(R.string.progress_share_best_label),
        footer = stringResource(R.string.progress_share_footer),
        hoursMinutes = stringResource(R.string.progress_hours),
        hoursOnly = stringResource(R.string.progress_hours_short),
        minutesOnly = stringResource(R.string.progress_minutes),
        streakDays = stringResource(R.string.progress_streak_days),
        months = listOf(
            stringResource(R.string.progress_month_jan),
            stringResource(R.string.progress_month_feb),
            stringResource(R.string.progress_month_mar),
            stringResource(R.string.progress_month_apr),
            stringResource(R.string.progress_month_may),
            stringResource(R.string.progress_month_jun),
            stringResource(R.string.progress_month_jul),
            stringResource(R.string.progress_month_aug),
            stringResource(R.string.progress_month_sep),
            stringResource(R.string.progress_month_oct),
            stringResource(R.string.progress_month_nov),
            stringResource(R.string.progress_month_dec),
        ),
    )
    val achievementStrings = AchievementShareStrings(
        footer = stringResource(R.string.progress_share_footer),
    )
    val achievementTitles = states.associate { it.def.id to stringResource(it.def.titleRes) }
    val achievementDescriptions = states.associate { it.def.id to stringResource(it.def.descRes) }

    // Строки из ресурсов читаем в композиции: фоновая отрисовка картинки должна быть чистой.
    val bitmap by produceState<Bitmap?>(initialValue = null, request, data, palette) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                when (request) {
                    ProgressShareRequest.Heatmap -> ProgressShareRenderer.renderHeatmap(
                        data = data,
                        derived = derived,
                        unlockedCount = states.count { it.unlocked },
                        totalAchievements = states.size,
                        palette = palette,
                        today = today,
                        strings = heatmapStrings,
                    )

                    is ProgressShareRequest.Achievement -> {
                        // Карточка открытого достижения: картинка котика и описание.
                        val state = states.firstOrNull { it.def.id == request.id }
                            ?: return@runCatching null
                        val artRes = state.visibleArtRes ?: return@runCatching null
                        val artwork = BitmapFactory.decodeResource(context.resources, artRes)
                            ?: return@runCatching null
                        val unlockedDate = if (state.unlockedAt > 0L) {
                            Instant.ofEpochMilli(state.unlockedAt)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate()
                                .format(FullDateFormatter)
                        } else {
                            today.format(FullDateFormatter)
                        }
                        ProgressShareRenderer.renderAchievement(
                            artwork = artwork,
                            title = achievementTitles[state.def.id].orEmpty(),
                            description = achievementDescriptions[state.def.id].orEmpty(),
                            dateLabel = unlockedDate,
                            palette = palette,
                            strings = achievementStrings,
                        )
                    }
                }
            }.getOrNull()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.progress_share_preview_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (request is ProgressShareRequest.Heatmap) {
                    Text(
                        stringResource(R.string.progress_share_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val image = bitmap
                if (image != null) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(
                                if (request is ProgressShareRequest.Heatmap) {
                                    ProgressShareRenderer.HEATMAP_WIDTH.toFloat() /
                                        ProgressShareRenderer.HEATMAP_HEIGHT
                                } else {
                                    1f
                                },
                            )
                            .clip(RoundedCornerShape(14.dp)),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.progress_close))
                    }
                    Button(
                        enabled = image != null,
                        onClick = {
                            val ready = image ?: return@Button
                            scope.launch {
                                val ok = shareProgressBitmap(context, ready)
                                if (ok) onDismiss()
                            }
                        },
                    ) {
                        Text(stringResource(R.string.progress_share))
                    }
                }
            }
        }
    }
}

private suspend fun shareProgressBitmap(context: Context, bitmap: Bitmap): Boolean {
    val file = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "progress_share").apply { mkdirs() }
            val target = File(dir, "progress_${System.currentTimeMillis()}.png")
            target.outputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            target
        }.getOrNull()
    } ?: return false
    return runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null))
        true
    }.getOrDefault(false)
}
