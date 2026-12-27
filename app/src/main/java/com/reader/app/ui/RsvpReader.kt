package com.reader.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reader.app.R
import com.reader.app.data.BookPosition
import com.reader.app.data.RsvpWord
import com.reader.app.data.RsvpText
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingMode
import com.reader.app.data.chapterPosition
import com.reader.app.data.rsvpFraction
import com.reader.app.data.rsvpIndexForFraction
import com.reader.app.data.rsvpWordDurationMs
import com.reader.app.data.rsvpWordIndexForPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Сколько миллисекунд между автосохранениями позиции во время воспроизведения. */
private const val RSVP_SAVE_INTERVAL_MS = 3_000L

/** Задержка сохранения после ручной остановки/перемотки, мс. */
private const val RSVP_IDLE_SAVE_DELAY_MS = 350L

/**
 * RSVP-режим: показывает слова по одному в фиксированной области.
 * Буква ORP всегда находится в одной и той же точке экрана, поэтому
 * слово не «прыгает» при смене длины.
 */
@Composable
internal fun RsvpReader(
    title: String,
    parsed: com.reader.app.parser.ParsedBook,
    settings: ReaderSettings,
    state: ReaderUiState,
    viewModel: ReaderViewModel,
    ttsController: TtsController,
    onBack: () -> Unit,
    bookId: String,
) {
    // Читалка открывается без системных панелей; при уходе они вернутся сами.
    SystemBarsVisible(visible = false)
    var words by remember(parsed) { mutableStateOf<List<RsvpWord>?>(null) }
    // Общие координаты позиции книги: offset от начала текста главы с заголовком
    // и разделителями — те же, что использует постраничный режим.
    val paragraphStarts = remember(parsed, settings.paragraphGap, settings.firstLineIndent) {
        bookParagraphStarts(parsed, indentFor(settings), settings.paragraphGap)
    }
    LaunchedEffect(parsed) {
        words = withContext(Dispatchers.Default) { RsvpText.words(parsed) }
    }
    // RSVP и озвучка одновременно не нужны: при входе в режим останавливаем TTS.
    LaunchedEffect(bookId) { ttsController.stop() }

    var index by remember(parsed) { mutableIntStateOf(-1) }
    var playing by remember(parsed) { mutableStateOf(false) }
    var seeking by remember(parsed) { mutableStateOf(false) }
    var showRsvpSettings by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val clock = rememberClock()

    // В фоне не пролистываем слова: возвращаемся на паузу с сохранением позиции.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) playing = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val wordList = words
    if (wordList == null) {
        RsvpMessageScreen(
            title = title,
            message = stringResource(R.string.rsvp_loading),
            settings = settings,
            onBack = onBack,
            loading = true,
        )
        return
    }
    if (wordList.isEmpty()) {
        RsvpMessageScreen(
            title = title,
            message = stringResource(R.string.rsvp_empty),
            settings = settings,
            onBack = onBack,
            loading = false,
        )
        return
    }

    val latestStarts = rememberUpdatedState(paragraphStarts)

    fun wordChapterPosition(word: RsvpWord): BookPosition =
        word.chapterPosition(latestStarts.value)

    // Восстанавливаем место чтения один раз после сборки списка слов.
    LaunchedEffect(wordList) {
        if (index < 0) {
            val start = viewModel.startPosition(ReadingMode.Rsvp)
            val target = if (start != null) {
                rsvpWordIndexForPosition(wordList, start, latestStarts.value)
            } else {
                0
            }
            index = target.coerceIn(0, wordList.lastIndex)
            val position = wordChapterPosition(wordList[index])
            viewModel.acknowledgeRemotePosition(position)
            // Сразу фиксируем позицию восстановленного слова, чтобы смена режима
            // не теряла прогресс до первого изменения слова.
            viewModel.trackPosition(
                position,
                rsvpFraction(index, wordList.size),
            )
        }
    }

    // Переход к позиции с сервера (ручная синхронизация/конфликт).
    LaunchedEffect(state.jumpTarget, wordList) {
        val target = state.jumpTarget ?: return@LaunchedEffect
        val targetIndex = rsvpWordIndexForPosition(wordList, target, latestStarts.value)
            .coerceIn(0, wordList.lastIndex)
        index = targetIndex
        playing = false
        viewModel.acknowledgeRemotePosition(wordChapterPosition(wordList[targetIndex]))
        viewModel.jumpHandled()
    }

    // Запоминаем позицию в памяти сразу при смене слова (для смены режима и sync).
    LaunchedEffect(index, wordList) {
        if (index !in wordList.indices) return@LaunchedEffect
        viewModel.trackPosition(
            wordChapterPosition(wordList[index]),
            rsvpFraction(index, wordList.size),
        )
    }

    // Таймер показа текущего слова. Смена WPM или пауз перезапускает только
    // ожидание текущего слова, не сбрасывая место чтения.
    LaunchedEffect(
        playing,
        seeking,
        index,
        wordList,
        settings.rsvpWpm,
        settings.rsvpCommaPauseMs,
        settings.rsvpPeriodPauseMs,
        settings.rsvpSemicolonPauseMs,
        settings.rsvpColonPauseMs,
        settings.rsvpQuestionPauseMs,
        settings.rsvpExclamationPauseMs,
        settings.rsvpParagraphPauseMs,
    ) {
        if (!playing || seeking || index !in wordList.indices) return@LaunchedEffect
        delay(rsvpWordDurationMs(wordList[index], settings))
        if (index >= wordList.lastIndex) {
            playing = false
            viewModel.savePosition(
                wordChapterPosition(wordList[index]),
                rsvpFraction(index, wordList.size),
            )
        } else if (playing && !seeking) {
            index += 1
        }
    }

    // Автосохранение во время воспроизведения: не чаще раза в 3 секунды.
    val latestIndex = rememberUpdatedState(index)
    val latestWords = rememberUpdatedState(wordList)
    LaunchedEffect(playing, wordList) {
        if (!playing) return@LaunchedEffect
        while (isActive) {
            delay(RSVP_SAVE_INTERVAL_MS)
            val i = latestIndex.value
            val list = latestWords.value
            if (i in list.indices) {
                viewModel.savePosition(wordChapterPosition(list[i]), rsvpFraction(i, list.size))
            }
        }
    }

    // На паузе/перемотке сохраняем с небольшой задержкой, чтобы перетаскивание
    // полосы прогресса не писало DataStore на каждый кадр.
    LaunchedEffect(index, playing, wordList) {
        if (playing || index !in wordList.indices) return@LaunchedEffect
        delay(RSVP_IDLE_SAVE_DELAY_MS)
        if (!playing && index in wordList.indices) {
            viewModel.savePosition(
                wordChapterPosition(wordList[index]),
                rsvpFraction(index, wordList.size),
            )
        }
    }

    // При уходе с экрана (смена режима, переход в библиотеку) позиция не теряется.
    val latestForDispose = rememberUpdatedState(index)
    val wordsForDispose = rememberUpdatedState(wordList)
    DisposableEffect(Unit) {
        onDispose {
            val i = latestForDispose.value
            val list = wordsForDispose.value
            if (i in list.indices) {
                viewModel.savePosition(wordChapterPosition(list[i]), rsvpFraction(i, list.size))
            }
        }
    }

    fun saveNow() {
        val i = index
        if (i in wordList.indices) {
            viewModel.savePosition(wordChapterPosition(wordList[i]), rsvpFraction(i, wordList.size))
        }
    }

    fun saveAndBack() {
        playing = false
        saveNow()
        onBack()
    }

    fun togglePlay() {
        if (index !in wordList.indices) return
        if (playing) {
            playing = false
        } else {
            if (index >= wordList.lastIndex) index = 0
            seeking = false
            playing = true
        }
    }

    fun stepWord(delta: Int) {
        if (index !in wordList.indices) return
        index = (index + delta).coerceIn(0, wordList.lastIndex)
    }

    fun seekTo(fraction: Float) {
        index = rsvpIndexForFraction(fraction, wordList.size)
    }

    BackHandler(enabled = true, onBack = ::saveAndBack)

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val themeBackground = MaterialTheme.colorScheme.background
    val customBackground = settings.rsvpBackgroundColor != 0
    val backgroundColor = settings.rsvpBackgroundColor.toColorOr(themeBackground)
    val darkBackground = backgroundColor.luminance() < 0.5f
    val defaultTextColor = when {
        !customBackground -> MaterialTheme.colorScheme.onBackground
        darkBackground -> Color(0xFFF4EFE6)
        else -> Color(0xFF1E1A16)
    }
    val textColor = settings.rsvpTextColor.toColorOr(defaultTextColor)
    val defaultOrpColor = when {
        !customBackground -> MaterialTheme.colorScheme.primary
        darkBackground -> Color(0xFFFFB454)
        else -> Color(0xFFB3411F)
    }
    val orpColor = settings.rsvpOrpColor.toColorOr(defaultOrpColor)
    val fontFamily = settings.rsvpFont.family
    val word = if (index in wordList.indices) wordList[index] else null
    val safeIndex = index.coerceIn(0, wordList.lastIndex)
    val fraction = rsvpFraction(safeIndex, wordList.size)
    val percentText = formatPercent(fraction)
    var topBarHeightPx by remember { mutableStateOf(0f) }
    var bottomPanelHeightPx by remember { mutableStateOf(0f) }

    Box(
        Modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                // Только вырез: геометрия слова не должна прыгать при появлении
                // системных панелей, а фон заходит под них.
                .windowInsetsPadding(WindowInsets.displayCutout),
        ) {
            val halfWidthPx = with(density) {
                (maxWidth / 2 - 16.dp).toPx().coerceAtLeast(1f)
            }
            val availableHeightPx = (
                with(density) { maxHeight.toPx() } - topBarHeightPx - bottomPanelHeightPx -
                    with(density) { 16.dp.toPx() }
                ).coerceAtLeast(with(density) { 24.dp.toPx() })
            val layout = if (word != null) {
                remember(
                    measurer,
                    word,
                    halfWidthPx,
                    availableHeightPx,
                    settings.rsvpFontSizeSp,
                    fontFamily,
                    textColor,
                    orpColor,
                ) {
                    measureRsvpWord(
                        measurer = measurer,
                        word = word,
                        baseFontSizeSp = settings.rsvpFontSizeSp,
                        fontFamily = fontFamily,
                        textColor = textColor,
                        orpColor = orpColor,
                        maxHalfWidthPx = halfWidthPx,
                        maxHeightPx = availableHeightPx,
                    )
                }
            } else {
                null
            }
            val onTapToggle = rememberUpdatedState(newValue = { togglePlay() })

            // Область слова: тап по пустому месту запускает/ставит паузу.
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onTapToggle.value() })
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val anchorX = size.width / 2f
                    val edgeGap = 8.dp.toPx()
                    val topEdge = topBarHeightPx + edgeGap
                    val bottomEdge = size.height - bottomPanelHeightPx - edgeGap
                    val anchorY = if (bottomEdge > topEdge + 1f) {
                        (topEdge + bottomEdge) / 2f
                    } else {
                        size.height * 0.4f
                    }
                    if (layout != null) {
                        val guideColor = orpColor.copy(alpha = 0.42f)
                        val tick = 12.dp.toPx()
                        val gap = 12.dp.toPx()
                        // Вертикальные маркеры привязаны к фиксированному
                        // центру ORP, а не к высоте текущего слова:
                        // у длинных слов и букв вроде ё/й линии не прыгали.
                        val top = anchorY - gap - tick
                        val bottom = anchorY + gap + tick
                        val stroke = 2.dp.toPx()
                        drawLine(
                            guideColor,
                            Offset(anchorX, top - gap - tick),
                            Offset(anchorX, top - gap),
                            stroke,
                            StrokeCap.Round,
                        )
                        drawLine(
                            guideColor,
                            Offset(anchorX, bottom + gap),
                            Offset(anchorX, bottom + gap + tick),
                            stroke,
                            StrokeCap.Round,
                        )
                        val textTopLeft = Offset(
                            x = anchorX - layout.orpCenterX,
                            y = anchorY - layout.height / 2f,
                        )
                        if (layout.horizontalScale < 0.999f) {
                            // Совсем длинное слово уже не влезает даже минимальным
                            // кеглем — сжимаем по горизонтали вокруг буквы ORP.
                            scale(
                                scaleX = layout.horizontalScale,
                                scaleY = 1f,
                                pivot = Offset(anchorX, anchorY),
                            ) {
                                drawText(
                                    textLayoutResult = layout.layout,
                                    topLeft = textTopLeft,
                                )
                            }
                        } else {
                            drawText(
                                textLayoutResult = layout.layout,
                                topLeft = textTopLeft,
                            )
                        }
                    }
                }
            }

            // Минимальная верхняя строка: выход, название книги и настройки.
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onGloballyPositioned { topBarHeightPx = it.size.height.toFloat() }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = ::saveAndBack) {
                    AppIcon(
                        MurIcons.ArrowBack,
                        contentDescription = stringResource(R.string.rsvp_back),
                        tint = textColor,
                    )
                }
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    color = textColor.copy(alpha = 0.85f),
                )
                if (settings.showClock) {
                    Text(
                        clock,
                        modifier = Modifier.padding(horizontal = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.7f),
                    )
                }
                IconButton(onClick = { showRsvpSettings = true }) {
                    AppIcon(
                        MurIcons.Settings,
                        contentDescription = stringResource(R.string.rsvp_settings),
                        tint = textColor,
                    )
                }
                IconButton(onClick = { showSettings = true }) {
                    AppIcon(
                        MurIcons.MoreVert,
                        contentDescription = stringResource(R.string.settings),
                        tint = textColor,
                    )
                }
            }

            // Нижняя панель управления.
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onGloballyPositioned { bottomPanelHeightPx = it.size.height.toFloat() }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 3.dp,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Перемотка по книге.
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MurSlider(
                            value = fraction,
                            onValueChange = {
                                seeking = true
                                seekTo(it)
                            },
                            onValueChangeFinished = { seeking = false },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            percentText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    // Скорость: текущее значение и изменение на лету.
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.rsvp_wpm_value, settings.rsvpWpm),
                            modifier = Modifier.width(118.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        MurSlider(
                            value = settings.rsvpWpm.toFloat(),
                            onValueChange = { viewModel.setRsvpWpm(it.roundToInt()) },
                            valueRange = 100f..1000f,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Управление воспроизведением и переходами по словам.
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { stepWord(-1) }) {
                            AppIcon(
                                MurIcons.SkipPrevious,
                                contentDescription = stringResource(R.string.rsvp_prev_word),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = ::togglePlay,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        ) {
                            AppIcon(
                                if (playing) MurIcons.Pause else MurIcons.PlayArrow,
                                contentDescription = stringResource(
                                    if (playing) R.string.rsvp_pause else R.string.rsvp_play,
                                ),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        IconButton(onClick = { stepWord(1) }) {
                            AppIcon(
                                MurIcons.SkipNext,
                                contentDescription = stringResource(R.string.rsvp_next_word),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = ::saveAndBack) {
                            AppIcon(
                                MurIcons.Stop,
                                contentDescription = stringResource(R.string.rsvp_exit),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRsvpSettings) {
        RsvpSettingsSheet(
            settings = settings,
            actions = viewModel,
            onDismiss = { showRsvpSettings = false },
        )
    }
    if (showSettings) {
        SettingsSheet(
            settings = settings,
            actions = viewModel,
            onDismiss = { showSettings = false },
        )
    }
}

/** Экран загрузки/пустой книги для RSVP. */
@Composable
private fun RsvpMessageScreen(
    title: String,
    message: String,
    settings: ReaderSettings,
    onBack: () -> Unit,
    loading: Boolean,
) {
    val backgroundColor = settings.rsvpBackgroundColor.toColorOr(MaterialTheme.colorScheme.background)
    val customBackground = settings.rsvpBackgroundColor != 0
    val defaultTextColor = when {
        !customBackground -> MaterialTheme.colorScheme.onBackground
        backgroundColor.luminance() < 0.5f -> Color(0xFFF4EFE6)
        else -> Color(0xFF1E1A16)
    }
    val textColor = settings.rsvpTextColor.toColorOr(defaultTextColor)
    BackHandler(enabled = true, onBack = onBack)
    Box(
        Modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout),
        ) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    AppIcon(
                        MurIcons.ArrowBack,
                        contentDescription = stringResource(R.string.rsvp_back),
                        tint = textColor,
                    )
                }
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    color = textColor.copy(alpha = 0.85f),
                )
            }
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(color = textColor)
                }
                Text(
                    message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
    }
}

// ---------- Отрисовка слова ----------

private data class RsvpLayout(
    val layout: TextLayoutResult,
    /** Центр буквы ORP относительно левого края слова, px. */
    val orpCenterX: Float,
    val height: Float,
    /** Дополнительное сжатие по горизонтали для сверхдлинных слов. */
    val horizontalScale: Float,
)

/**
 * Измеряет слово с подсвеченной буквой ORP. Если слово не помещается
 * по ширине от фиксированной точки, размер шрифта уменьшается.
 */
private fun measureRsvpWord(
    measurer: TextMeasurer,
    word: RsvpWord,
    baseFontSizeSp: Float,
    fontFamily: FontFamily,
    textColor: Color,
    orpColor: Color,
    maxHalfWidthPx: Float,
    maxHeightPx: Float,
): RsvpLayout {
    val text = word.text
    val orp = word.orpIndex.coerceIn(0, (text.length - 1).coerceAtLeast(0))

    fun measure(sizeSp: Float): TextLayoutResult {
        val annotated = buildAnnotatedString {
            if (orp > 0) append(text.substring(0, orp))
            if (text.isNotEmpty()) {
                withStyle(SpanStyle(color = orpColor)) { append(text[orp]) }
                if (orp + 1 < text.length) append(text.substring(orp + 1))
            }
        }
        return measurer.measure(
            text = annotated,
            style = TextStyle(
                color = textColor,
                fontSize = sizeSp.sp,
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
                lineHeight = (sizeSp * 1.2f).sp,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }

    fun centerAndWidth(result: TextLayoutResult): Pair<Float, Float> {
        if (text.isEmpty()) return 0f to 0f
        val box = result.getBoundingBox(orp.coerceIn(0, text.lastIndex))
        return box.center.x to (result.size.width - box.center.x)
    }

    var sizeSp = baseFontSizeSp.coerceIn(8f, 72f)
    var result = measure(sizeSp)
    var guard = 0
    while (guard < 8) {
        val (left, right) = centerAndWidth(result)
        val heightPx = result.size.height.toFloat()
        if (left <= maxHalfWidthPx && right <= maxHalfWidthPx && heightPx <= maxHeightPx) break
        val widthFactor = minOf(
            if (left > 0f) maxHalfWidthPx / left else 1f,
            if (right > 0f) maxHalfWidthPx / right else 1f,
        )
        val heightFactor = if (heightPx > 0f) maxHeightPx / heightPx else 1f
        val factor = minOf(widthFactor, heightFactor).coerceIn(0.35f, 0.94f)
        val next = (sizeSp * factor).coerceAtLeast(8f)
        if (next >= sizeSp - 0.01f) break
        sizeSp = next
        result = measure(sizeSp)
        guard++
    }
    val box = if (text.isNotEmpty()) result.getBoundingBox(orp.coerceIn(0, text.lastIndex)) else Rect.Zero
    val halfExtent = maxOf(box.center.x, result.size.width - box.center.x)
    val horizontalScale = if (halfExtent > maxHalfWidthPx && halfExtent > 0f) {
        (maxHalfWidthPx / halfExtent).coerceIn(0.05f, 1f)
    } else {
        1f
    }
    return RsvpLayout(
        layout = result,
        orpCenterX = box.center.x,
        height = result.size.height.toFloat(),
        horizontalScale = horizontalScale,
    )
}

private fun Int.toColorOr(fallback: Color): Color = if (this == 0) fallback else Color(this)

// ---------- Настройки RSVP ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RsvpSettingsSheet(
    settings: ReaderSettings,
    actions: SettingsActions,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.rsvp_settings),
                style = MaterialTheme.typography.titleLarge,
            )
            RsvpSettingsControls(settings, actions)
        }
    }
}

/** Общие элементы настройки RSVP: используются в шторке читалки и в настройках. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RsvpSettingsControls(
    settings: ReaderSettings,
    actions: SettingsActions,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.rsvp_speed),
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.rsvp_wpm_value, settings.rsvpWpm),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    MurSlider(
        value = settings.rsvpWpm.toFloat(),
        onValueChange = { actions.setRsvpWpm(it.roundToInt()) },
        valueRange = 100f..1000f,
        modifier = Modifier.fillMaxWidth(),
    )

    Text(
        stringResource(R.string.rsvp_font_type),
        style = MaterialTheme.typography.titleMedium,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderFont.entries.forEach { font ->
            FilterChip(
                selected = settings.rsvpFont == font,
                onClick = { actions.setRsvpFont(font) },
                label = { Text(font.label()) },
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.rsvp_font_size),
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.rsvp_font_size_value, settings.rsvpFontSizeSp.roundToInt()),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    MurSlider(
        value = settings.rsvpFontSizeSp,
        onValueChange = actions::setRsvpFontSize,
        valueRange = 16f..72f,
        modifier = Modifier.fillMaxWidth(),
    )

    Text(
        stringResource(R.string.rsvp_text_color),
        style = MaterialTheme.typography.titleMedium,
    )
    RsvpColorSwatches(
        selected = settings.rsvpTextColor,
        options = RSVP_TEXT_COLORS,
        fallback = MaterialTheme.colorScheme.onSurface,
        autoLabel = stringResource(R.string.rsvp_color_auto),
        onSelect = actions::setRsvpTextColor,
    )

    Text(
        stringResource(R.string.rsvp_orp_color),
        style = MaterialTheme.typography.titleMedium,
    )
    RsvpColorSwatches(
        selected = settings.rsvpOrpColor,
        options = RSVP_ORP_COLORS,
        fallback = MaterialTheme.colorScheme.primary,
        autoLabel = stringResource(R.string.rsvp_color_auto),
        onSelect = actions::setRsvpOrpColor,
    )

    Text(
        stringResource(R.string.rsvp_background_color),
        style = MaterialTheme.typography.titleMedium,
    )
    RsvpColorSwatches(
        selected = settings.rsvpBackgroundColor,
        options = RSVP_BACKGROUND_COLORS,
        fallback = MaterialTheme.colorScheme.background,
        autoLabel = stringResource(R.string.rsvp_color_auto),
        onSelect = actions::setRsvpBackgroundColor,
    )

    HorizontalDivider()

    Text(
        stringResource(R.string.rsvp_pauses_title),
        style = MaterialTheme.typography.titleMedium,
    )
    RsvpPauseSlider(
        label = stringResource(R.string.rsvp_pause_comma),
        value = settings.rsvpCommaPauseMs,
        range = 0f..600f,
        onChange = actions::setRsvpCommaPauseMs,
    )
    RsvpPauseSlider(
        label = stringResource(R.string.rsvp_pause_period),
        value = settings.rsvpPeriodPauseMs,
        range = 0f..1000f,
        onChange = actions::setRsvpPeriodPauseMs,
    )
    RsvpPauseSlider(
        label = stringResource(R.string.rsvp_pause_semicolon),
        value = settings.rsvpSemicolonPauseMs,
        range = 0f..600f,
        onChange = actions::setRsvpSemicolonPauseMs,
    )
    RsvpPauseSlider(
        label = stringResource(R.string.rsvp_pause_colon),
        value = settings.rsvpColonPauseMs,
        range = 0f..600f,
        onChange = actions::setRsvpColonPauseMs,
    )
    RsvpPauseSlider(
        label = stringResource(R.string.rsvp_pause_question),
        value = settings.rsvpQuestionPauseMs,
        range = 0f..1000f,
        onChange = actions::setRsvpQuestionPauseMs,
    )
    RsvpPauseSlider(
        label = stringResource(R.string.rsvp_pause_exclamation),
        value = settings.rsvpExclamationPauseMs,
        range = 0f..1000f,
        onChange = actions::setRsvpExclamationPauseMs,
    )
    RsvpPauseSlider(
        label = stringResource(R.string.rsvp_pause_paragraph),
        value = settings.rsvpParagraphPauseMs,
        range = 0f..2000f,
        onChange = actions::setRsvpParagraphPauseMs,
    )
}

@Composable
private fun RsvpPauseSlider(
    label: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Int) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Text(
                stringResource(R.string.rsvp_ms, value),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        MurSlider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RsvpColorSwatches(
    selected: Int,
    options: List<Int>,
    fallback: Color,
    autoLabel: String,
    onSelect: (Int) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { argb ->
            val isAuto = argb == 0
            val color = if (isAuto) fallback else Color(argb)
            val isSelected = selected == argb
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(argb) }
                    .semantics {
                        if (isAuto) contentDescription = autoLabel
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isAuto) {
                    Text(
                        stringResource(R.string.rsvp_color_auto).take(1),
                        style = MaterialTheme.typography.labelMedium,
                        color = contrastColor(color),
                    )
                }
            }
        }
    }
}

private fun contrastColor(background: Color): Color =
    if (background.luminance() > 0.5f) Color(0xFF1E1A16) else Color(0xFFF4EFE6)

private val RSVP_TEXT_COLORS = listOf(
    0,
    0xFFF5F1EA.toInt(),
    0xFF111111.toInt(),
    0xFF2B2118.toInt(),
    0xFF3B2F2F.toInt(),
    0xFFE8DCC8.toInt(),
    0xFF8B1E1E.toInt(),
    0xFF4F6B8A.toInt(),
)

private val RSVP_ORP_COLORS = listOf(
    0,
    0xFFD94B3D.toInt(),
    0xFFE08A1E.toInt(),
    0xFFE0B325.toInt(),
    0xFF2F9E6F.toInt(),
    0xFF3A7BD5.toInt(),
    0xFF8E5BD9.toInt(),
    0xFFD95B95.toInt(),
)

private val RSVP_BACKGROUND_COLORS = listOf(
    0,
    0xFF000000.toInt(),
    0xFF121418.toInt(),
    0xFF1E1A16.toInt(),
    0xFFF4ECD8.toInt(),
    0xFFF7F2E8.toInt(),
    0xFFE8EEF5.toInt(),
    0xFF2A211B.toInt(),
)
