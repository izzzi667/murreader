package com.reader.app.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.reader.app.data.BookPosition
import com.reader.app.data.QuoteColor
import com.reader.app.ui.QuoteHighlight
import com.reader.app.ui.ReaderSelection
import com.reader.app.ui.ReaderTextSelectionBinding
import com.reader.app.ui.SelectionRegistry
import com.reader.app.ui.highlightRanges
import com.reader.app.ui.normalizeSelection
import com.reader.app.ui.tint
import com.reader.app.ui.withHighlights
import com.reader.app.ui.withQuoteHighlights

/**
 * Текст книги с выделением мышью.
 *
 * В отличие от Android-версии, выделение начинается обычным перетаскиванием
 * (без долгого нажатия): на десктопе это привычнее. Диапазон хранится в
 * книжных координатах через [ReaderTextSelectionBinding], поэтому может
 * пересекать абзацы и страницы.
 */
@Composable
internal fun DesktopSelectableText(
    text: AnnotatedString,
    plainText: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    selectionRange: IntRange?,
    searchQuery: String,
    quoteHighlights: List<QuoteHighlight>,
    speechHighlight: IntRange? = null,
    binding: ReaderTextSelectionBinding?,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onGlobalSelectionDrag: (Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    noteTag: String? = null,
    onNote: ((String) -> Unit)? = null,
    onTap: (() -> Unit)? = null,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val searchColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val selectionColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
    val speechColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val quoteColor = MaterialTheme.colorScheme.primary

    fun updateRegistryEntry() {
        val currentBinding = binding ?: return
        val coords = coordinates ?: return
        val result = layout ?: return
        if (plainText.isEmpty()) return
        currentBinding.registry.put(
            SelectionRegistry.Entry(
                key = currentBinding.key,
                bounds = coords.boundsInRoot(),
                layout = result,
                length = plainText.length,
                rangeStart = currentBinding.rangeStart,
                rangeEnd = currentBinding.rangeEnd,
                toPosition = currentBinding.toPosition,
                toLocalOffset = currentBinding.toLocalOffset,
            ),
        )
    }

    DisposableEffect(binding?.registry, binding?.key) {
        onDispose { binding?.registry?.remove(binding.key) }
    }
    LaunchedEffect(binding, plainText) { updateRegistryEntry() }

    val currentOnSelectionStart by rememberUpdatedState(onSelectionStart)
    val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)
    val currentOnGlobalSelectionDrag by rememberUpdatedState(onGlobalSelectionDrag)
    val currentOnGlobalSelectionDragEnd by rememberUpdatedState(onGlobalSelectionDragEnd)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnNote by rememberUpdatedState(onNote)
    val currentNoteTag by rememberUpdatedState(noteTag)

    val displayed = remember(
        text, plainText, searchQuery, selectionRange, quoteHighlights, speechHighlight,
        searchColor, selectionColor, speechColor, quoteColor,
    ) {
        text
            .withQuoteHighlights(quoteHighlights, colorOf = { it.tint(quoteColor) })
            .withHighlights(highlightRanges(plainText, searchQuery), searchColor)
            .withHighlights(speechHighlight?.let { listOf(it) } ?: emptyList(), speechColor)
            .withHighlights(selectionRange?.let { listOf(it) } ?: emptyList(), selectionColor)
    }

    Box(modifier) {
        Text(
            text = displayed,
            style = style,
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned {
                    coordinates = it
                    updateRegistryEntry()
                }
                .pointerInput(plainText) {
                    var anchor = 0
                    detectDragGestures(
                        onDragStart = { position ->
                            val result = layout ?: return@detectDragGestures
                            val currentBinding = binding ?: return@detectDragGestures
                            if (plainText.isEmpty()) return@detectDragGestures
                            val offset = result.getOffsetForPosition(position).coerceIn(0, plainText.length - 1)
                            val word = result.getWordBoundary(offset)
                            anchor = word.start
                            if (word.length > 0) {
                                currentOnSelectionStart(
                                    currentBinding.toPosition(word.start),
                                    currentBinding.toPosition(word.end),
                                )
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val currentBinding = binding ?: return@detectDragGestures
                            val root = coordinates?.localToRoot(change.position)
                            if (root != null) {
                                currentOnGlobalSelectionDrag(root)
                            } else {
                                val result = layout ?: return@detectDragGestures
                                val offset = result.getOffsetForPosition(change.position)
                                    .coerceIn(0, plainText.length)
                                val from = minOf(anchor, offset)
                                val to = maxOf(anchor, offset)
                                if (to > from) {
                                    currentOnSelectionChange(
                                        normalizeSelection(
                                            currentBinding.toPosition(from),
                                            currentBinding.toPosition(to),
                                        ),
                                    )
                                }
                            }
                        },
                        onDragEnd = { currentOnGlobalSelectionDragEnd() },
                        onDragCancel = { currentOnGlobalSelectionDragEnd() },
                    )
                }
                .pointerInput(plainText) {
                    detectTapGestures(
                        onTap = { position ->
                            val result = layout ?: return@detectTapGestures
                            val offset = result.getOffsetForPosition(position)
                            val tag = currentNoteTag
                            val note = if (tag != null) {
                                val annotations = result.layoutInput.text
                                listOf(offset, offset - 1, offset + 1).firstNotNullOfOrNull { i ->
                                    annotations.getStringAnnotations(
                                        tag,
                                        i.coerceIn(0, displayed.length),
                                        i.coerceIn(0, displayed.length),
                                    ).firstOrNull()?.item
                                }
                            } else {
                                null
                            }
                            if (note != null) currentOnNote?.invoke(note) else currentOnTap?.invoke()
                        },
                    )
                },
            onTextLayout = {
                layout = it
                updateRegistryEntry()
            },
        )
    }
}

/** Панель действий над выделенным фрагментом. */
@Composable
internal fun DesktopSelectionActionBar(
    colorNames: Map<QuoteColor, String>,
    onCopy: () -> Unit,
    onQuote: (List<QuoteColor>) -> Unit,
    onTranslate: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showColors by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TextButton(onClick = onCopy) { Text("Копировать") }
            TextButton(onClick = { showColors = true }) { Text("Цитата") }
            TextButton(onClick = onTranslate) { Text("Перевести") }
            TextButton(onClick = onShare) { Text("Поделиться") }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Закрыть выделение")
            }
        }
    }
    if (showColors) {
        QuoteColorsDialog(
            colorNames = colorNames,
            onConfirm = { colors ->
                showColors = false
                onQuote(colors)
            },
            onDismiss = { showColors = false },
        )
    }
}

/** Выбор цветов-меток для новой или существующей цитаты. */
@Composable
internal fun QuoteColorsDialog(
    colorNames: Map<QuoteColor, String>,
    initial: List<QuoteColor> = listOf(QuoteColor.Default),
    onConfirm: (List<QuoteColor>) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember { mutableStateOf(initial.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Цвета цитаты") },
        text = {
            Column {
                QuoteColor.entries.forEach { color ->
                    FilterChip(
                        selected = color in picked,
                        onClick = {
                            picked = if (color in picked) picked - color else picked + color
                        },
                        label = { Text(colorNames[color] ?: color.name) },
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(12.dp)
                                    .background(quoteColorValue(color), CircleShape),
                            )
                        },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = picked.isNotEmpty(),
                onClick = { onConfirm(picked.toList()) },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
