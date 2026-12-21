package com.reader.app.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reader.app.R
import com.reader.app.data.TtsEngine
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Панель озвучки: основное управление и превью в две строки, а движок, скорость,
 * голос и таймер сна видны под кнопкой параметров. Панель накладывается поверх
 * текста и не меняет высоту области чтения, поэтому разбивка на страницы
 * не пересчитывается при её появлении.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TtsPlayerBar(
    state: TtsUiState,
    speed: Float,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onVoiceChange: (String) -> Unit,
    onEngineChange: (TtsEngine) -> Unit,
    onSleepTimerChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cornerInset: Dp = 0.dp,
    navigationPadding: Boolean = true,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    var speedMenu by rememberSaveable { mutableStateOf(false) }
    var voiceMenu by rememberSaveable { mutableStateOf(false) }
    var engineMenu by rememberSaveable { mutableStateOf(false) }
    var timerMenu by rememberSaveable { mutableStateOf(false) }
    val errorText = state.error
    val preview = when {
        errorText != null -> errorText
        state.loading && state.segment == null -> stringResource(R.string.tts_loading)
        else -> state.segment?.text.orEmpty()
    }
    val engineLabel = stringResource(
        if (state.engine == TtsEngine.System) R.string.tts_engine_system else R.string.tts_engine_silero,
    )
    val voiceLabel = when {
        state.voice.isBlank() -> stringResource(R.string.tts_voice_default)
        state.engine == TtsEngine.System -> {
            val found = state.voices.firstOrNull { it.id == state.voice }
            found?.label?.substringBefore(" (") ?: state.voice
        }
        else -> state.voice
    }
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    val sleepTimerOptions = listOf(0, 5, 10, 15, 20, 30, 45, 60, 90)
    val timerActive = state.sleepTimerMinutes > 0 && state.sleepTimerDeadlineMs > 0L
    val timerRemainingMs by produceState(
        initialValue = if (timerActive) {
            (state.sleepTimerDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        } else {
            0L
        },
        state.sleepTimerDeadlineMs,
        timerActive,
    ) {
        if (!timerActive) {
            value = 0L
            return@produceState
        }
        while (true) {
            val left = (state.sleepTimerDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            value = left
            if (left <= 0L) break
            delay(minOf(1_000L, left))
        }
    }
    val timerLabel = if (timerActive) {
        val totalSeconds = ((timerRemainingMs + 999L) / 1000L).coerceAtLeast(0L)
        String.format(Locale.ROOT, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
    } else {
        stringResource(R.string.tts_sleep_timer)
    }
    val cornerExtra = (cornerInset * 0.25f).coerceIn(0.dp, 8.dp)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .then(if (navigationPadding) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = 4.dp + cornerExtra, vertical = 2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onPrevious) {
                        AppIcon(
                            MurIcons.SkipPrevious,
                            contentDescription = stringResource(R.string.tts_previous),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = onTogglePlayPause) {
                        if (state.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            AppIcon(
                                if (state.playing) MurIcons.Pause else MurIcons.PlayArrow,
                                contentDescription = stringResource(
                                    if (state.playing) R.string.tts_pause else R.string.tts_play,
                                ),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = onNext) {
                        AppIcon(
                            MurIcons.SkipNext,
                            contentDescription = stringResource(R.string.tts_next),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = preview.ifBlank { stringResource(R.string.tts) },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (errorText != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { expanded = !expanded }) {
                        AppIcon(
                            MurIcons.Settings,
                            contentDescription = stringResource(R.string.tts_player_options),
                            tint = if (expanded) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = onStop) {
                        AppIcon(
                            MurIcons.Stop,
                            contentDescription = stringResource(R.string.tts_stop_short),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (expanded) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        Box {
                            TextButton(
                                onClick = { engineMenu = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            ) { Text(engineLabel, style = MaterialTheme.typography.labelMedium) }
                            DropdownMenu(expanded = engineMenu, onDismissRequest = { engineMenu = false }) {
                                TtsEngine.entries.forEach { engine ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (engine == TtsEngine.System) {
                                                        R.string.tts_engine_system
                                                    } else {
                                                        R.string.tts_engine_silero
                                                    },
                                                ),
                                            )
                                        },
                                        onClick = {
                                            engineMenu = false
                                            onEngineChange(engine)
                                        },
                                    )
                                }
                            }
                        }
                        Box {
                            TextButton(
                                onClick = { speedMenu = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            ) { Text(stringResource(R.string.tts_speed_value, speed)) }
                            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                speeds.forEach { value ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.tts_speed_value, value)) },
                                        onClick = {
                                            speedMenu = false
                                            onSpeedChange(value)
                                        },
                                    )
                                }
                            }
                        }
                        Box {
                            TextButton(
                                onClick = { voiceMenu = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.widthIn(max = 112.dp),
                            ) {
                                Text(
                                    voiceLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            DropdownMenu(expanded = voiceMenu, onDismissRequest = { voiceMenu = false }) {
                                val options = state.voices.ifEmpty {
                                    listOf(TtsVoiceOption("", stringResource(R.string.tts_voice_default)))
                                }
                                options.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            voiceMenu = false
                                            onVoiceChange(option.id)
                                        },
                                    )
                                }
                            }
                        }
                        Box {
                            TextButton(
                                onClick = { timerMenu = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            ) {
                                AppIcon(
                                    MurIcons.Timer,
                                    contentDescription = null,
                                    tint = if (timerActive) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(timerLabel, style = MaterialTheme.typography.labelMedium)
                            }
                            DropdownMenu(expanded = timerMenu, onDismissRequest = { timerMenu = false }) {
                                sleepTimerOptions.forEach { minutes ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (minutes == 0) {
                                                    stringResource(R.string.tts_sleep_timer_off)
                                                } else {
                                                    stringResource(R.string.tts_sleep_timer_minutes, minutes)
                                                },
                                            )
                                        },
                                        leadingIcon = {
                                            if (state.sleepTimerMinutes == minutes) {
                                                AppIcon(MurIcons.Check, contentDescription = null)
                                            }
                                        },
                                        onClick = {
                                            timerMenu = false
                                            onSleepTimerChange(minutes)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
