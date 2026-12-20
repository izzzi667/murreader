package com.reader.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reader.app.R
import com.reader.app.data.TtsEngine

/** Панель управления озвучкой: пауза, переходы, скорость, голос, движок и остановка. */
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
    modifier: Modifier = Modifier,
    cornerInset: Dp = 0.dp,
    navigationPadding: Boolean = true,
) {
    var speedMenu by remember { mutableStateOf(false) }
    var voiceMenu by remember { mutableStateOf(false) }
    var engineMenu by remember { mutableStateOf(false) }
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
    val cornerExtra = (cornerInset * 0.25f).coerceIn(0.dp, 8.dp)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
    ) {
        Column(
            Modifier
                .then(if (navigationPadding) Modifier.navigationBarsPadding() else Modifier)
                .padding(horizontal = 10.dp + cornerExtra, vertical = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.RecordVoiceOver,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = preview.ifBlank { stringResource(R.string.tts) },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (errorText != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(16.dp),
                        strokeWidth = 2.dp,
                    )
                }
                Box {
                    TextButton(
                        onClick = { engineMenu = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text(engineLabel, style = MaterialTheme.typography.labelMedium) }
                    DropdownMenu(expanded = engineMenu, onDismissRequest = { engineMenu = false }) {
                        TtsEngine.entries.forEach { engine ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (engine == TtsEngine.System) R.string.tts_engine_system
                                            else R.string.tts_engine_silero,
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
                IconButton(onClick = onStop) {
                    Icon(
                        Icons.Filled.Stop,
                        contentDescription = stringResource(R.string.tts_stop_short),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
            ) {
                IconButton(onClick = onPrevious) {
                    Icon(
                        Icons.Filled.SkipPrevious,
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
                        Icon(
                            if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(
                                if (state.playing) R.string.tts_pause else R.string.tts_play,
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = stringResource(R.string.tts_next),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.weight(1f))
                Box {
                    TextButton(
                        onClick = { speedMenu = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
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
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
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
            }
        }
    }
}
