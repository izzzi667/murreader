package com.reader.app.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reader.app.data.ProgressData
import com.reader.app.desktop.AchievementCategory
import com.reader.app.desktop.AppState
import com.reader.app.desktop.DesktopAchievementState
import com.reader.app.desktop.DesktopGamification
import com.reader.app.desktop.DesktopSharePalette
import com.reader.app.desktop.DesktopShareRenderer
import com.reader.app.desktop.DerivedStats
import java.time.LocalDate

/** Статистика чтения, график активности и достижения — как в Android-версии. */
@Composable
fun StatsScreen(state: AppState) {
    val data by state.statsStore.data.collectAsState()
    val today = remember { LocalDate.now() }
    val derived = remember(data, today) { DesktopGamification.derive(data, today) }
    val achievements = remember(data, today) { DesktopGamification.evaluate(data, today) }
    val orderedAchievements = remember(achievements) { DesktopGamification.sortForDisplay(achievements) }
    val yearCells = remember(data, today) { DesktopGamification.yearHeatmapCells(data, today) }
    var selected by remember { mutableStateOf<DesktopAchievementState?>(null) }
    var category by remember { mutableStateOf<AchievementCategory?>(null) }
    val palette = sharePalette()
    val unlockedCount = achievements.count { it.unlocked }

    fun shareImage(suggestedName: String, bytes: ByteArray) {
        val chooser = javax.swing.JFileChooser().apply {
            dialogTitle = "Поделиться картинкой"
            selectedFile = java.io.File(suggestedName)
        }
        if (chooser.showSaveDialog(null) != javax.swing.JFileChooser.APPROVE_OPTION) return
        val target = chooser.selectedFile.let {
            if (it.name.endsWith(".png", true)) it else java.io.File(it.parentFile, it.name + ".png")
        }
        runCatching { target.writeBytes(bytes) }
            .onSuccess { state.showMessage("Сохранено: ${target.name}") }
            .onFailure { state.showMessage("Не удалось сохранить: ${it.message}") }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("Статистика", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Чтение и озвучка на этом устройстве",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(
                    icon = Icons.Outlined.LocalFireDepartment,
                    title = "Серия дней",
                    value = "${derived.currentStreak}",
                    subtitle = if (derived.currentStreak > 0) {
                        "Лучшая: ${derived.bestStreak} дн."
                    } else {
                        "Начните сегодня"
                    },
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    icon = Icons.Outlined.Schedule,
                    title = "Сегодня",
                    value = formatDuration(derived.todayActiveSeconds),
                    subtitle = buildString {
                        append("Чтение ${formatDuration(derived.todayReadSeconds)} · слушание ${formatDuration(derived.todayListenSeconds)}")
                        val goal = state.settings.reader.dailyGoalMinutes
                        if (goal > 0) append(" · цель $goal мин")
                    },
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    icon = Icons.Outlined.EmojiEvents,
                    title = "Всего",
                    value = formatTotalDuration(derived.totalActiveSeconds),
                    subtitle = "${pluralRu(derived.readBooks, "книга", "книги", "книг")} · " +
                        pluralRu(derived.authors, "автор", "автора", "авторов"),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    icon = Icons.Outlined.Schedule,
                    title = "За неделю",
                    value = formatDuration(derived.weekActiveSeconds),
                    subtitle = "Активных дней: ${derived.activeDays}",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            SectionCard("Активность за ${today.year} год") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        runCatching {
                            DesktopShareRenderer.renderHeatmap(
                                data = data,
                                derived = derived,
                                unlockedCount = unlockedCount,
                                totalAchievements = achievements.size,
                                palette = palette,
                                today = today,
                            )
                        }.onSuccess { bytes ->
                            shareImage("murreader-activity-${today.year}.png", bytes)
                        }.onFailure { state.showMessage("Не удалось нарисовать картинку: ${it.message}") }
                    }) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Поделиться", modifier = Modifier.padding(start = 6.dp))
                    }
                }
                val columns = yearCells.chunked(7)
                val monthLabels = listOf(
                    "янв.", "февр.", "март", "апр.", "май", "июнь",
                    "июль", "авг.", "сент.", "окт.", "нояб.", "дек.",
                )
                val weekLabels = remember(columns, monthLabels) {
                    var lastMonth = -1
                    columns.mapIndexed { index, week ->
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
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    columns.forEachIndexed { weekIndex, week ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                                Box(
                                    Modifier
                                        .size(12.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(heatmapColor(cell.level, cell.inYear, cell.future, cell.day != null))
                                        .then(
                                            if (cell.date == today) {
                                                Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
                                            } else Modifier,
                                        ),
                                )
                            }
                        }
                    }
                }
                Row(
                    Modifier.padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text("Меньше", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    (0..4).forEach { level ->
                        Box(
                            Modifier.padding(start = 4.dp).size(11.dp).clip(RoundedCornerShape(3.dp))
                                .background(heatmapColor(level, true, false, level > 0)),
                        )
                    }
                    Text(
                        "Больше",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val unlocked = achievements.count { it.unlocked }
                Text(
                    "Достижения",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "$unlocked из ${achievements.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterPill("Все", category == null) { category = null }
                AchievementCategory.entries.forEach { item ->
                    FilterPill(item.label, category == item) { category = item }
                }
            }
        }
        val visible = orderedAchievements.filter { category == null || it.def.category == category }
        visible.chunked(3).forEach { rowItems ->
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowItems.forEach { achievement ->
                        AchievementCard(
                            achievement = achievement,
                            modifier = Modifier.weight(1f),
                            onClick = { if (achievement.unlocked) selected = achievement },
                        )
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    selected?.takeIf { it.unlocked }?.let { achievement ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(achievement.def.title, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
            text = {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ResourceImage(
                        "ach/${achievement.def.artName}.webp",
                        achievement.def.title,
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(18.dp)),
                    )
                    Text(
                        achievement.def.desc,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "${achievement.def.category.label} · ${achievement.def.tier.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Получено",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        runCatching {
                            DesktopShareRenderer.renderAchievement(
                                state = achievement,
                                unlockedCount = unlockedCount,
                                totalAchievements = achievements.size,
                                palette = palette,
                            )
                        }.onSuccess { bytes ->
                            shareImage("murreader-achievement-${achievement.def.id}.png", bytes)
                        }.onFailure { state.showMessage("Не удалось нарисовать картинку: ${it.message}") }
                    }) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Поделиться", modifier = Modifier.padding(start = 6.dp))
                    }
                    TextButton(onClick = { selected = null }) { Text("Закрыть") }
                }
            },
        )
    }
}

@Composable
private fun sharePalette(): DesktopSharePalette {
    val scheme = MaterialTheme.colorScheme
    val background = scheme.background
    val card = scheme.surfaceContainerLow
    val accent = scheme.primary
    val text = scheme.onBackground
    val muted = scheme.onSurfaceVariant
    return remember(background, card, accent, text, muted) {
        val empty = lerp(card, text, 0.12f)
        DesktopSharePalette(
            background = background.toArgb(),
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
private fun StatTile(
    icon: ImageVector,
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AchievementCard(
    achievement: DesktopAchievementState,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val notStarted = achievement.progress <= 0f
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = achievement.unlocked, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (achievement.unlocked) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (achievement.unlocked) {
            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        } else null,
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (achievement.unlocked) {
                    ResourceImage(
                        "ach/${achievement.def.artName}.webp",
                        achievement.def.title,
                        Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        achievement.def.icon,
                        fontSize = 26.sp,
                        modifier = Modifier.alpha(if (notStarted) 0.38f else 0.65f),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    achievement.def.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (achievement.unlocked) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (notStarted) 0.38f else 0.65f)
                    },
                )
                Text(
                    achievement.def.desc,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                when {
                    achievement.unlocked -> Text(
                        "Получено",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    !notStarted -> LinearProgressIndicator(
                        progress = { achievement.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp),
                    )
                }
            }
        }
    }
}

private fun heatmapColor(level: Int, inYear: Boolean, future: Boolean, hasDay: Boolean): Color {
    if (!inYear) return Color.Transparent
    if (future) return Color(0x14888888)
    val base = Color(0xFF4C9A6A)
    return when (level) {
        0 -> if (hasDay) base.copy(alpha = 0.18f) else Color(0x22888888)
        1 -> base.copy(alpha = 0.35f)
        2 -> base.copy(alpha = 0.55f)
        3 -> base.copy(alpha = 0.78f)
        else -> base
    }
}

private fun formatDuration(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "0 мин"
        minutes < 60 -> "$minutes мин"
        else -> "${minutes / 60} ч ${minutes % 60} мин"
    }
}

private fun formatTotalDuration(seconds: Long): String {
    val minutes = seconds / 60
    return if (minutes < 60) "$minutes мин" else "${minutes / 60} ч"
}
