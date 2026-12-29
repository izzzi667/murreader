package com.reader.app.desktop.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reader.app.data.BookPosition
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderSettings
import com.reader.app.data.RsvpText
import com.reader.app.data.RsvpWord
import com.reader.app.data.chapterPosition
import com.reader.app.data.rsvpFraction
import com.reader.app.data.rsvpIndexForFraction
import com.reader.app.data.rsvpWordDurationMs
import com.reader.app.data.rsvpWordIndexForPosition
import com.reader.app.desktop.AppState
import com.reader.app.parser.ParsedBook
import com.reader.app.ui.bookParagraphStarts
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
 * Действия RSVP-экрана для клавиатуры читалки.
 * Заполняется самим экраном через [SideEffect], чтобы родительская читалка
 * могла обрабатывать пробел и стрелки, не перенося сюда всё состояние.
 */
internal class RsvpController {
    var togglePlay: () -> Unit = {}
    var stepWord: (Int) -> Unit = {}
    var saveAndExit: () -> Unit = {}
}

/**
 * RSVP-режим на десктопе: слово показывается по одному в фиксированной точке ORP.
 * Позиция восстанавливается из общей [BookPosition] (смещение в тексте главы),
 * а при смене слова сразу обновляется в родителе — поэтому переключение режимов
 * и закрытие книги не теряют место чтения.
 */
@Composable
internal fun DesktopRsvpReader(
    bookId: String,
    parsed: ParsedBook,
    settings: ReaderSettings,
    jumpRequest: Int,
    jumpTarget: BookPosition,
    controller: RsvpController,
    pausedByModal: Boolean,
    topInset: Dp,
    onPosition: (BookPosition) -> Unit,
    onSave: (BookPosition) -> Unit,
    onWpmChange: (Int) -> Unit,
    onQuickSettings: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Ключи — книга и вид примечаний, а не весь ParsedBook: сравнение больших
    // глав при каждой смене слова было бы лишней работой.
    var words by remember(bookId, settings.noteDisplay) { mutableStateOf<List<RsvpWord>?>(null) }
    // Смещения абзацев в координатах главы — те же, что у страниц/книги,
    // поэтому слово переводится в общую позицию без потери места.
    val paragraphStarts = remember(
        bookId,
        settings.noteDisplay,
        settings.paragraphGap,
        settings.firstLineIndent,
    ) {
        bookParagraphStarts(parsed, rsvpIndentFor(settings), settings.paragraphGap)
    }
    LaunchedEffect(bookId, settings.noteDisplay) {
        words = withContext(Dispatchers.Default) { RsvpText.words(parsed) }
    }

    var index by remember(bookId, settings.noteDisplay) { mutableIntStateOf(-1) }
    var playing by remember(bookId, settings.noteDisplay) { mutableStateOf(false) }
    var seeking by remember(bookId, settings.noteDisplay) { mutableStateOf(false) }
    val latestStarts = rememberUpdatedState(paragraphStarts)
    val latestJumpTarget = rememberUpdatedState(jumpTarget)
    val latestOnPosition = rememberUpdatedState(onPosition)
    val latestOnSave = rememberUpdatedState(onSave)

    fun wordChapterPosition(word: RsvpWord): BookPosition =
        word.chapterPosition(latestStarts.value)

    val wordList = words
    if (wordList == null) {
        SideEffect {
            controller.togglePlay = {}
            controller.stepWord = {}
            controller.saveAndExit = {}
        }
        RsvpMessage(
            message = "Подготавливаем слова…",
            loading = true,
            topInset = topInset,
            modifier = modifier,
        )
        return
    }
    if (wordList.isEmpty()) {
        SideEffect {
            controller.togglePlay = {}
            controller.stepWord = {}
            controller.saveAndExit = {}
        }
        RsvpMessage(
            message = "В этой книге нет текста для чтения",
            loading = false,
            topInset = topInset,
            modifier = modifier,
        )
        return
    }

    // Восстановление места чтения при загрузке слов и переходы из оглавления,
    // поиска, заметок и синхронизации. После перехода чтение ставится на паузу.
    LaunchedEffect(wordList, jumpRequest) {
        val target = rsvpWordIndexForPosition(
            wordList,
            latestJumpTarget.value,
            latestStarts.value,
        ).coerceIn(0, wordList.lastIndex)
        index = target
        playing = false
        latestOnPosition.value(
            wordList[target].chapterPosition(latestStarts.value),
        )
    }

    // Запоминаем позицию в родителе сразу при смене слова (для смены режима и sync).
    LaunchedEffect(index, wordList) {
        if (index !in wordList.indices) return@LaunchedEffect
        latestOnPosition.value(
            wordList[index].chapterPosition(latestStarts.value),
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
            latestOnSave.value(
                wordList[index].chapterPosition(latestStarts.value),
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
                latestOnSave.value(list[i].chapterPosition(latestStarts.value))
            }
        }
    }

    // На паузе/перемотке сохраняем с небольшой задержкой, чтобы перетаскивание
    // полосы прогресса не писало файл на каждый кадр.
    LaunchedEffect(index, playing, wordList) {
        if (playing || index !in wordList.indices) return@LaunchedEffect
        delay(RSVP_IDLE_SAVE_DELAY_MS)
        if (!playing && index in wordList.indices) {
            latestOnSave.value(wordList[index].chapterPosition(latestStarts.value))
        }
    }

    // При уходе с экрана (смена режима, переход в библиотеку) позиция не теряется.
    val latestForDispose = rememberUpdatedState(index)
    val wordsForDispose = rememberUpdatedState(wordList)
    val startsForDispose = rememberUpdatedState(paragraphStarts)
    val onSaveForDispose = rememberUpdatedState(onSave)
    DisposableEffect(bookId) {
        onDispose {
            val i = latestForDispose.value
            val list = wordsForDispose.value
            if (i in list.indices) {
                onSaveForDispose.value(list[i].chapterPosition(startsForDispose.value))
            }
        }
    }

    // Открытые настройки, панели и диалоги не должны пролистывать слова под собой.
    LaunchedEffect(pausedByModal) {
        if (pausedByModal) playing = false
    }

    fun saveNow() {
        val i = index
        if (i in wordList.indices) {
            latestOnSave.value(wordList[i].chapterPosition(latestStarts.value))
        }
    }

    fun saveAndExit() {
        playing = false
        saveNow()
        onExit()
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

    SideEffect {
        controller.togglePlay = ::togglePlay
        controller.stepWord = ::stepWord
        controller.saveAndExit = ::saveAndExit
    }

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
    val currentTogglePlay by rememberUpdatedState(newValue = { togglePlay() })

    Box(
        modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(topInset))
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { currentTogglePlay() })
                    },
            ) {
                val halfWidthPx = with(density) {
                    (maxWidth / 2 - 16.dp).toPx().coerceAtLeast(1f)
                }
                val availableHeightPx = with(density) {
                    (maxHeight - 16.dp).toPx().coerceAtLeast(24.dp.toPx())
                }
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
                Canvas(Modifier.fillMaxSize()) {
                    val anchorX = size.width / 2f
                    val anchorY = size.height / 2f
                    if (layout != null) {
                        val guideColor = orpColor.copy(alpha = 0.6f)
                        val tick = 14.dp.toPx()
                        val clearance = 8.dp.toPx()
                        val stroke = 3.dp.toPx()
                        // Маркеры привязаны к фиксированной точке ORP, но отступают
                        // от фактической высоты слова: на крупном шрифте фиксированный
                        // зазор оказывался поверх букв (особенно у заглавных и ё/й).
                        val halfHeight = layout.height / 2f
                        val topEnd = anchorY - halfHeight - clearance
                        val bottomStart = anchorY + halfHeight + clearance
                        if (topEnd - tick >= 0f) {
                            drawLine(
                                guideColor,
                                Offset(anchorX, topEnd - tick),
                                Offset(anchorX, topEnd),
                                stroke,
                                StrokeCap.Round,
                            )
                        }
                        if (bottomStart + tick <= size.height) {
                            drawLine(
                                guideColor,
                                Offset(anchorX, bottomStart),
                                Offset(anchorX, bottomStart + tick),
                                stroke,
                                StrokeCap.Round,
                            )
                        }
                        val textTopLeft = Offset(
                            x = anchorX - layout.orpCenterX,
                            y = anchorY - layout.height / 2f,
                        )
                        if (layout.horizontalScale < 0.999f) {
                            // Сверхдлинное слово сжимаем по горизонтали вокруг ORP.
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

            // Нижняя панель управления RSVP.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 3.dp,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Перемотка по книге.
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Slider(
                            value = fraction,
                            onValueChange = {
                                seeking = true
                                seekTo(it)
                            },
                            onValueChangeFinished = { seeking = false },
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(10.dp))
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
                            "${
                                settings.rsvpWpm
                            } слов/мин",
                            modifier = Modifier.width(126.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Slider(
                            value = settings.rsvpWpm.toFloat(),
                            onValueChange = { onWpmChange(it.roundToInt().coerceIn(100, 1000)) },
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
                            Icon(
                                Icons.Filled.SkipPrevious,
                                contentDescription = "Предыдущее слово",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = ::togglePlay,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(
                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playing) "Пауза" else "Запустить",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        IconButton(onClick = { stepWord(1) }) {
                            Icon(
                                Icons.Filled.SkipNext,
                                contentDescription = "Следующее слово",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = ::saveAndExit) {
                            Icon(
                                Icons.Filled.Stop,
                                contentDescription = "Остановить и выйти",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                        IconButton(onClick = onQuickSettings) {
                            Icon(
                                Icons.Outlined.Tune,
                                contentDescription = "Настройки RSVP",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RsvpMessage(
    message: String,
    loading: Boolean,
    topInset: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = topInset),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
            }
            Text(
                message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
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
    val box = if (text.isNotEmpty()) {
        result.getBoundingBox(orp.coerceIn(0, text.lastIndex))
    } else {
        Rect.Zero
    }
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

/** Красная строка в тех же координатах, что использует постраничная вёрстка. */
private fun rsvpIndentFor(settings: ReaderSettings): String =
    if (settings.firstLineIndent) "\u2003\u2003" else ""

// ---------- Настройки RSVP для десктопа ----------

/** Настройки RSVP: используются во вкладке «Читалка» и в быстрой шторке. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopRsvpSettingsControls(state: AppState) {
    val settings = state.settings.reader
    fun update(transform: (ReaderSettings) -> ReaderSettings) =
        state.updateReader(transform)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Скорость чтения", modifier = Modifier.weight(1f))
        Text(
            "${settings.rsvpWpm} слов/мин",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Slider(
        value = settings.rsvpWpm.toFloat(),
        onValueChange = { value ->
            update { it.copy(rsvpWpm = value.roundToInt().coerceIn(100, 1000)) }
        },
        valueRange = 100f..1000f,
        modifier = Modifier.fillMaxWidth(),
    )

    Text("Тип шрифта RSVP", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderFont.entries.forEach { font ->
            FilterChip(
                selected = settings.rsvpFont == font,
                onClick = { update { it.copy(rsvpFont = font) } },
                label = { Text(fontLabel(font)) },
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Размер шрифта RSVP", modifier = Modifier.weight(1f))
        Text(
            "${settings.rsvpFontSizeSp.roundToInt()} sp",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Slider(
        value = settings.rsvpFontSizeSp,
        onValueChange = { value ->
            update { it.copy(rsvpFontSizeSp = value.coerceIn(16f, 72f)) }
        },
        valueRange = 16f..72f,
        modifier = Modifier.fillMaxWidth(),
    )

    Text("Цвет текста", style = MaterialTheme.typography.titleSmall)
    RsvpColorSwatches(
        selected = settings.rsvpTextColor,
        options = RSVP_TEXT_COLORS,
        fallback = MaterialTheme.colorScheme.onSurface,
        onSelect = { argb -> update { it.copy(rsvpTextColor = argb) } },
    )
    Text("Цвет ORP", style = MaterialTheme.typography.titleSmall)
    RsvpColorSwatches(
        selected = settings.rsvpOrpColor,
        options = RSVP_ORP_COLORS,
        fallback = MaterialTheme.colorScheme.primary,
        onSelect = { argb -> update { it.copy(rsvpOrpColor = argb) } },
    )
    Text("Цвет фона", style = MaterialTheme.typography.titleSmall)
    RsvpColorSwatches(
        selected = settings.rsvpBackgroundColor,
        options = RSVP_BACKGROUND_COLORS,
        fallback = MaterialTheme.colorScheme.background,
        onSelect = { argb -> update { it.copy(rsvpBackgroundColor = argb) } },
    )

    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text("Дополнительные паузы", style = MaterialTheme.typography.titleSmall)

    RsvpPauseSlider(
        label = "После запятой",
        value = settings.rsvpCommaPauseMs,
        range = 0f..600f,
        onChange = { value -> update { it.copy(rsvpCommaPauseMs = value) } },
    )
    RsvpPauseSlider(
        label = "После точки",
        value = settings.rsvpPeriodPauseMs,
        range = 0f..1000f,
        onChange = { value -> update { it.copy(rsvpPeriodPauseMs = value) } },
    )
    RsvpPauseSlider(
        label = "После точки с запятой",
        value = settings.rsvpSemicolonPauseMs,
        range = 0f..600f,
        onChange = { value -> update { it.copy(rsvpSemicolonPauseMs = value) } },
    )
    RsvpPauseSlider(
        label = "После двоеточия",
        value = settings.rsvpColonPauseMs,
        range = 0f..600f,
        onChange = { value -> update { it.copy(rsvpColonPauseMs = value) } },
    )
    RsvpPauseSlider(
        label = "После вопросительного знака",
        value = settings.rsvpQuestionPauseMs,
        range = 0f..1000f,
        onChange = { value -> update { it.copy(rsvpQuestionPauseMs = value) } },
    )
    RsvpPauseSlider(
        label = "После восклицательного знака",
        value = settings.rsvpExclamationPauseMs,
        range = 0f..1000f,
        onChange = { value -> update { it.copy(rsvpExclamationPauseMs = value) } },
    )
    RsvpPauseSlider(
        label = "Между абзацами",
        value = settings.rsvpParagraphPauseMs,
        range = 0f..2000f,
        onChange = { value -> update { it.copy(rsvpParagraphPauseMs = value) } },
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
                "$value мс",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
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
    onSelect: (Int) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    .clickable { onSelect(argb) },
                contentAlignment = Alignment.Center,
            ) {
                if (isAuto) {
                    Text(
                        "А",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (color.luminance() > 0.5f) Color(0xFF1E1A16) else Color(0xFFF4EFE6),
                    )
                }
            }
        }
    }
}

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
