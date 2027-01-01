package com.reader.app.ui

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.reader.app.data.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.runtime.remember
import kotlin.math.roundToInt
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

/** Компактная панель остаётся доступной из книги и библиотеки после сворачивания. */
@Composable
internal fun TtsPlayerBar(
    state: TtsUiState,
    controller: TtsController,
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onVoiceChange: (String) -> Unit,
    onEngineChange: (TtsEngine) -> Unit,
    modifier: Modifier = Modifier,
    cornerInset: Dp = 0.dp,
    navigationPadding: Boolean = true,
) {
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, state.book) {
        value = withContext(Dispatchers.IO) {
            state.book?.let { LibraryRepository.get(context).coverFile(it) }?.let { decodeImage(it, 900) }
        }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = { controller.showPlayer(true) },
    ) {
        Row(
            Modifier
                .then(if (navigationPadding) Modifier.navigationBarsPadding() else Modifier)
                .padding(horizontal = 10.dp + cornerInset.coerceAtMost(8.dp), vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerCover(cover, Modifier.size(44.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    state.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    state.error ?: state.segment?.text.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = controller::togglePlayPause) {
                AppIcon(
                    if (state.playing || state.loading) MurIcons.Pause else MurIcons.PlayArrow,
                    stringResource(if (state.playing || state.loading) R.string.tts_pause else R.string.tts_play),
                )
            }
            IconButton(onClick = controller::stop) {
                AppIcon(MurIcons.Close, stringResource(R.string.tts_stop_short))
            }
        }
    }
    if (state.fullScreen) {
        Dialog(
            onDismissRequest = { controller.showPlayer(false) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            FullPlayer(state, controller, cover, speed, onSpeedChange, onVoiceChange, onEngineChange)
        }
    }
}

@Composable
private fun PlayerCover(cover: ImageBitmap?, modifier: Modifier) {
    Box(
        modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (cover == null) {
            AppIcon(MurIcons.MenuBook, null, Modifier.fillMaxSize(0.5f))
        } else {
            Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

@Composable
private fun FullPlayer(
    state: TtsUiState,
    controller: TtsController,
    cover: ImageBitmap?,
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onVoiceChange: (String) -> Unit,
    onEngineChange: (TtsEngine) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var speedMenu by rememberSaveable { mutableStateOf(false) }
    var selection by rememberSaveable { mutableStateOf<Int?>(null) }
    var timerMenu by rememberSaveable { mutableStateOf(false) }
    val errorText = state.error
    val preview = state.segment?.text ?: if (state.loading) stringResource(R.string.tts_loading) else ""
    val engineLabel = stringResource(state.engine.labelRes)
    val voiceLabel = state.voices.firstOrNull { it.id == state.voice }?.label
        ?: state.voice.ifBlank { stringResource(R.string.tts_voice_default) }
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
    val colors = MaterialTheme.colorScheme
    val chapter = state.chapterTitle?.takeIf { it.isNotBlank() }
        ?: state.segment?.let { stringResource(R.string.tts_chapter, it.chapterIndex + 1) }
    val coverRatio = cover?.let { it.width.toFloat() / it.height } ?: 0.72f
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(colors.secondaryContainer, colors.background)))
                .dialogSafeArea()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val availableHeight = maxHeight
            val landscape = maxWidth > availableHeight
            // На низких экранах сначала оставляем место для текста и управления.
            val coverHeight = minOf(
                maxHeight * 0.36f,
                340.dp,
                maxWidth * 0.8f / coverRatio,
                (maxHeight - 320.dp).coerceAtLeast(0.dp),
            )
            Column(Modifier.widthIn(max = 920.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { controller.showPlayer(false) }) {
                        Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.tts_collapse))
                    }
                    Text(
                        state.title.ifBlank { stringResource(R.string.tts) },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CastButton(controller)
                    Box {
                        IconButton(onClick = { expanded = true }) {
                            AppIcon(MurIcons.MoreVert, stringResource(R.string.tts_player_options))
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            modifier = Modifier.widthIn(min = 224.dp, max = 300.dp),
                        ) {
                            PlayerOption(R.string.tts_engine, engineLabel) {
                                expanded = false
                                selection = R.string.tts_engine
                            }
                            PlayerOption(R.string.tts_voice, voiceLabel) {
                                expanded = false
                                selection = R.string.tts_voice
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.tts_stop), color = colors.error) },
                                leadingIcon = { AppIcon(MurIcons.Stop, null, tint = colors.error) },
                                onClick = {
                                    expanded = false
                                    controller.stop()
                                },
                            )
                        }
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (landscape) {
                        PlayerCover(cover, Modifier.weight(0.4f).fillMaxHeight().padding(12.dp))
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().widthIn(max = 640.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (!landscape && coverHeight >= 64.dp) {
                            PlayerCover(
                                cover,
                                Modifier.padding(vertical = 12.dp)
                                    .size(coverHeight * coverRatio, coverHeight)
                                    .shadow(8.dp, MaterialTheme.shapes.medium),
                            )
                        }
                        if (availableHeight >= 300.dp) Text(
                            listOfNotNull(state.book?.author, chapter).joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        val scroll = rememberScrollState()
                        LaunchedEffect(state.segment) { scroll.scrollTo(0) }
                        Box(
                            Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp)
                                .verticalScroll(scroll),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                Modifier.widthIn(max = 540.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (preview.isNotBlank()) {
                                    Text(
                                        preview,
                                        style = MaterialTheme.typography.bodyLarge,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                if (errorText != null) {
                                    Text(
                                        errorText,
                                        color = colors.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        if (state.fragmentCount > 0) {
                            var drag by remember(state.bookId, state.segment?.chapterIndex) {
                                mutableStateOf<Float?>(null)
                            }
                            val last = state.fragmentCount - 1
                            val position = drag ?: state.fragmentIndex.toFloat()
                            if (availableHeight >= 260.dp) Text(
                                stringResource(R.string.tts_fragment, position.roundToInt() + 1, state.fragmentCount),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                            MurSlider(
                                value = position,
                                valueRange = 0f..last.coerceAtLeast(1).toFloat(),
                                enabled = last > 0,
                                onValueChange = { drag = it },
                                onValueChangeFinished = {
                                    drag?.let { controller.seekInChapter(it.roundToInt()) }
                                    drag = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        PlaybackControls(
                            playing = state.playing,
                            loading = state.loading,
                            previousLabel = stringResource(R.string.tts_previous_fragment),
                            nextLabel = stringResource(R.string.tts_next_fragment),
                            onPrevious = { controller.stepFragment(-1) },
                            onNext = { controller.stepFragment(1) },
                            fragmentNavigation = true,
                            onToggle = controller::togglePlayPause,
                            buttonSize = if (landscape || availableHeight < 480.dp) 52.dp else 68.dp,
                            leading = {
                                IconButton(onClick = controller::previous) {
                                    AppIcon(MurIcons.SkipPrevious, stringResource(R.string.tts_previous))
                                }
                            },
                            trailing = {
                                IconButton(onClick = controller::next) {
                                    AppIcon(MurIcons.SkipNext, stringResource(R.string.tts_next))
                                }
                            },
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box {
                                TextButton(onClick = { speedMenu = true }) {
                                    Text(stringResource(R.string.tts_speed_value, speed))
                                }
                                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                    speeds.forEach { value ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.tts_speed_value, value)) },
                                            onClick = { speedMenu = false; onSpeedChange(value) },
                                        )
                                    }
                                }
                            }
                            Box {
                                TextButton(onClick = { timerMenu = true }) {
                                    AppIcon(MurIcons.Timer, null)
                                    Text(timerLabel, Modifier.padding(start = 6.dp))
                                }
                                SleepTimerMenu(timerMenu, { timerMenu = false }, sleepTimerOptions, controller::setSleepTimer)
                            }
                        }
                    }
                }
            }
        }
    }
    when (selection) {
        R.string.tts_engine -> PlayerChoiceDialog(
            title = R.string.tts_engine,
            options = TtsEngine.entries,
            selected = state.engine,
            label = { stringResource(it.labelRes) },
            onDismiss = { selection = null },
            onSelect = onEngineChange,
        )
        R.string.tts_voice -> PlayerChoiceDialog(
            title = R.string.tts_voice,
            options = state.voices.map { it.id },
            selected = state.voice,
            label = { id -> state.voices.first { it.id == id }.label },
            onDismiss = { selection = null },
            onSelect = onVoiceChange,
        )
    }
}

private val TtsEngine.labelRes: Int
    get() = if (this == TtsEngine.System) R.string.tts_engine_system else R.string.tts_engine_silero

@Composable
private fun PlayerOption(title: Int, value: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(
                    value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingIcon = { AppIcon(MurIcons.ChevronRight, null, Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

@Composable
private fun <T> PlayerChoiceDialog(
    title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            if (options.isEmpty()) {
                Text(stringResource(R.string.tts_voices_unavailable))
            } else {
                LazyColumn(Modifier.selectableGroup()) {
                    items(options) { option ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = option == selected,
                                role = Role.RadioButton,
                                onClick = {
                                    onDismiss()
                                    if (option != selected) onSelect(option)
                                },
                            ).padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == selected, onClick = null)
                            Text(label(option), Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun SleepTimerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    options: List<Int>,
    onSelect: (Int) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        options.forEach { minutes ->
            DropdownMenuItem(
                text = {
                    Text(if (minutes == 0) stringResource(R.string.tts_sleep_timer_off)
                        else stringResource(R.string.tts_sleep_timer_minutes, minutes))
                },
                onClick = {
                    onDismiss()
                    onSelect(minutes)
                },
            )
        }
    }
}

@Composable
internal fun PlaybackControls(
    playing: Boolean,
    previousLabel: String,
    nextLabel: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggle: () -> Unit,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    loading: Boolean = false,
    playLabel: String = stringResource(R.string.tts_play),
    buttonSize: Dp = 56.dp,
    fragmentNavigation: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box { leading() }
        IconButton(onClick = onPrevious) {
            if (fragmentNavigation) Icon(Icons.Default.Replay, previousLabel, Modifier.size(28.dp))
            else AppIcon(MurIcons.SkipPrevious, previousLabel, Modifier.size(28.dp))
        }
        FilledIconButton(onClick = onToggle, modifier = Modifier.size(buttonSize)) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                )
            } else {
                AppIcon(
                    if (playing) MurIcons.Pause else MurIcons.PlayArrow,
                    if (playing) stringResource(R.string.tts_pause) else playLabel,
                    Modifier.size(30.dp),
                )
            }
        }
        IconButton(onClick = onNext) {
            if (fragmentNavigation) Icon(Icons.AutoMirrored.Filled.Forward, nextLabel, Modifier.size(28.dp))
            else AppIcon(MurIcons.SkipNext, nextLabel, Modifier.size(28.dp))
        }
        Box { trailing() }
    }
}
