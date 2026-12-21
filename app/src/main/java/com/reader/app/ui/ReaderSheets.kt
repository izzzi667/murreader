package com.reader.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.R
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderFontWeight
import com.reader.app.data.ReaderSettings

// ---------- Поиск по книге ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchSheet(
    state: SearchUiState,
    chapterTitles: List<String?>,
    onQueryChange: (String) -> Unit,
    onJump: (SearchMatch) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { FocusRequester() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = { Text(stringResource(R.string.search_in_book)) },
                leadingIcon = { AppIcon(MurIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            AppIcon(MurIcons.Close, contentDescription = stringResource(R.string.search_clear))
                        }
                    }
                },
                singleLine = true,
            )
            LaunchedEffect(Unit) { focusRequester.requestFocus() }

            Spacer(Modifier.height(12.dp))
            when {
                state.query.isBlank() -> Unit

                state.searching -> Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(22.dp))
                }

                state.results.isEmpty() -> Text(
                    stringResource(R.string.search_nothing_found),
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> {
                    Text(
                        if (state.results.size >= DEFAULT_SEARCH_LIMIT) {
                            stringResource(R.string.search_results_limited, state.results.size, DEFAULT_SEARCH_LIMIT)
                        } else {
                            stringResource(R.string.search_results, state.results.size)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(state.results.size) { index ->
                            val match = state.results[index]
                            SearchResultRow(
                                match = match,
                                query = state.query,
                                chapterTitle = chapterTitles.getOrNull(match.chapterIndex),
                                onClick = { onJump(match) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    match: SearchMatch,
    query: String,
    chapterTitle: String?,
    onClick: () -> Unit,
) {
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    val snippet = remember(match.snippet, query) {
        buildAnnotatedString {
            append(match.snippet)
            highlightRanges(match.snippet, query).forEach { range ->
                addStyle(SpanStyle(background = highlight), range.first, range.last + 1)
            }
        }
    }
    ListItem(
        headlineContent = {
            Text(snippet, maxLines = 3, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                chapterTitle ?: stringResource(R.string.chapter_number, match.chapterIndex + 1),
                style = MaterialTheme.typography.labelSmall,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

// ---------- Закладки ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    chapterTitles: List<String?>,
    bookmarks: List<Bookmark>,
    onJump: (BookPosition) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onDismiss: () -> Unit,
    onAddBookmark: (() -> Unit)? = null,
    onUpdateBookmark: ((Bookmark) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var deletingBookmark by remember { mutableStateOf<Bookmark?>(null) }
    var editingBookmark by remember { mutableStateOf<Bookmark?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            NotesHeader("${stringResource(R.string.bookmarks)} (${bookmarks.size})")

            if (onAddBookmark != null) {
                ListItem(
                    headlineContent = {
                        Text(
                            stringResource(R.string.add_bookmark),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    leadingContent = {
                        AppIcon(
                            MurIcons.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier = Modifier.clickable(onClick = onAddBookmark),
                )
                HorizontalDivider()
            }
            if (bookmarks.isEmpty()) {
                EmptyNotes(stringResource(R.string.no_bookmarks))
            } else {
                LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    items(bookmarks, key = { it.id }) { bookmark ->
                        ListItem(
                            headlineContent = {
                                Text(
                                    bookmark.preview.ifBlank { stringResource(R.string.empty_preview) },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Column {
                                    Text(chapterLabel(chapterTitles, bookmark.position.chapterIndex))
                                    if (bookmark.comment.isNotBlank()) {
                                        Text(
                                            bookmark.comment,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            },
                            leadingContent = {
                                AppIcon(
                                    MurIcons.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            trailingContent = {
                                Row {
                                    if (onUpdateBookmark != null) {
                                        IconButton(onClick = { editingBookmark = bookmark }) {
                                            AppIcon(
                                                MurIcons.Edit,
                                                contentDescription = stringResource(R.string.edit_bookmark),
                                            )
                                        }
                                    }
                                    IconButton(onClick = { deletingBookmark = bookmark }) {
                                        AppIcon(MurIcons.Delete, contentDescription = stringResource(R.string.delete))
                                    }
                                }
                            },
                            modifier = Modifier.clickable { onJump(bookmark.position) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    deletingBookmark?.let { bookmark ->
        AlertDialog(
            onDismissRequest = { deletingBookmark = null },
            title = { Text(stringResource(R.string.delete_bookmark_confirm)) },
            text = {
                Text(
                    bookmark.preview.ifBlank { stringResource(R.string.empty_preview) },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteBookmark(bookmark.id)
                        deletingBookmark = null
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingBookmark = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    editingBookmark?.let { bookmark ->
        BookmarkEditDialog(
            title = stringResource(R.string.edit_bookmark),
            defaultName = bookmark.preview,
            initialComment = bookmark.comment,
            onConfirm = { name, comment ->
                onUpdateBookmark?.invoke(
                    bookmark.copy(preview = name, comment = comment.trim()),
                )
                editingBookmark = null
            },
            onDismiss = { editingBookmark = null },
        )
    }
}

// ---------- Цитаты ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotesSheet(
    quotes: List<Quote>,
    onJump: (BookPosition) -> Unit,
    onDeleteQuote: (String) -> Unit,
    onDismiss: () -> Unit,
    colorNames: Map<QuoteColor, String> = emptyMap(),
    onUpdateQuote: (String, String, List<QuoteColor>, String) -> Unit = { _, _, _, _ -> },
    bookAuthor: String = "",
    bookTitle: String = "",
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var editingQuote by remember { mutableStateOf<Quote?>(null) }
    var deletingQuote by remember { mutableStateOf<Quote?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            NotesHeader("${stringResource(R.string.quotes)} (${quotes.size})")

            if (quotes.isEmpty()) {
                EmptyNotes(stringResource(R.string.no_quotes))
            } else {
                LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    items(quotes, key = { it.id }) { quote ->
                        QuoteCard(
                            quote = quote,
                            colorNames = colorNames,
                            bookAvailable = true,
                            onOpen = { onJump(quote.position) },
                            onCopy = { clipboard.setText(AnnotatedString(quote.text)) },
                            onShare = { shareText(context, quote.text) },
                            onEdit = { editingQuote = quote },
                            onCardEditor = {
                                QuoteCardEditorController.open(quote.text, bookAuthor, bookTitle)
                            },
                            onDelete = { deletingQuote = quote },
                            openLabelRes = R.string.go_to,
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.notes_hint),
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    editingQuote?.let { quote ->
        QuoteEditDialog(
            quote = quote,
            colorNames = colorNames,
            onSave = { text, colors, comment ->
                onUpdateQuote(quote.id, text, colors, comment)
                editingQuote = null
            },
            onDismiss = { editingQuote = null },
        )
    }

    deletingQuote?.let { quote ->
        AlertDialog(
            onDismissRequest = { deletingQuote = null },
            title = { Text(stringResource(R.string.delete_quote_confirm)) },
            text = { Text(quote.text, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteQuote(quote.id)
                        deletingQuote = null
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingQuote = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun NotesHeader(text: String) {
    Text(
        text,
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        style = MaterialTheme.typography.titleMedium,
    )
}

// ---------- Меню и редактирование цитаты ----------

/** Диалог изменения текста, цветов-меток и комментария существующей цитаты. */
@Composable
fun QuoteEditDialog(
    quote: Quote,
    colorNames: Map<QuoteColor, String>,
    onSave: (String, List<QuoteColor>, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(quote.id) { mutableStateOf(quote.text) }
    var pickedColors by remember(quote.id) { mutableStateOf(quote.displayColors) }
    var comment by remember(quote.id) { mutableStateOf(quote.comment) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_quote)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.quote_text)) },
                    minLines = 2,
                    maxLines = 5,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.comment)) },
                    placeholder = { Text(stringResource(R.string.comment_hint)) },
                    minLines = 1,
                    maxLines = 4,
                )
                Spacer(Modifier.height(12.dp))
                QuoteColor.entries.forEach { color ->
                    val selected = color in pickedColors
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                pickedColors = if (selected) pickedColors - color else pickedColors + color
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(14.dp).background(color.uiColor(), CircleShape))
                        Text(
                            color.label(colorNames),
                            Modifier
                                .weight(1f)
                                .padding(start = 10.dp),
                        )
                        if (selected) AppIcon(MurIcons.Check, contentDescription = null)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    onSave(
                        text.trim(),
                        pickedColors.ifEmpty { listOf(QuoteColor.Default) },
                        comment.trim(),
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Меню цитаты по нажатию на неё прямо в тексте книги. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteActionsSheet(
    quote: Quote,
    colorNames: Map<QuoteColor, String>,
    onEdit: () -> Unit,
    onTranslate: () -> Unit,
    onCopy: () -> Unit,
    onCardEditor: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            QuoteCard(
                quote = quote,
                colorNames = colorNames,
                bookAvailable = false,
                onOpen = {},
                onCopy = onCopy,
                onShare = onShare,
                onDelete = onDelete,
                showMenu = false,
            )
            HorizontalDivider()
            QuoteActionRow(
                icon = MurIcons.Edit,
                label = stringResource(R.string.edit),
                onClick = onEdit,
            )
            QuoteActionRow(
                icon = MurIcons.Translate,
                label = stringResource(R.string.translate),
                onClick = onTranslate,
            )
            QuoteActionRow(
                icon = MurIcons.ContentCopy,
                label = stringResource(R.string.copy),
                onClick = onCopy,
            )
            QuoteActionRow(
                icon = MurIcons.Photo,
                label = stringResource(R.string.quote_card_editor_short),
                onClick = onCardEditor,
            )
            QuoteActionRow(
                icon = MurIcons.Share,
                label = stringResource(R.string.share),
                onClick = onShare,
            )
            QuoteActionRow(
                icon = MurIcons.Delete,
                label = stringResource(R.string.delete),
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun QuoteActionRow(
    icon: AppIconSpec,
    label: String,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { AppIcon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
internal fun EmptyNotes(text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🐾", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun chapterLabel(titles: List<String?>, chapterIndex: Int): String =
    titles.getOrNull(chapterIndex) ?: stringResource(R.string.chapter_number, chapterIndex + 1)

// ---------- Примечание ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteSheet(
    text: String,
    onTranslate: (String) -> Unit,
    onQuote: ((String, List<QuoteColor>) -> Unit)? = null,
    onDismiss: () -> Unit,
    colorNames: Map<QuoteColor, String> = emptyMap(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var selection by remember { mutableStateOf<IntRange?>(null) }
    val selectedText = selection?.let { text.substringClamped(it.first, it.last + 1) }.orEmpty()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.note), style = MaterialTheme.typography.titleMedium)
            // Текст примечания можно выделять так же, как текст книги.
            SelectableReaderText(
                text = AnnotatedString(text),
                style = MaterialTheme.typography.bodyLarge,
                searchQuery = "",
                selection = selection,
                onSelectionStart = { selection = it },
                onSelectionChange = { selection = it },
            )
            if (selectedText.isNotBlank()) {
                SelectionActionBar(
                    text = selectedText,
                    onCopy = {
                        clipboard.setText(AnnotatedString(selectedText))
                        selection = null
                    },
                    onQuote = { colors ->
                        onQuote?.invoke(selectedText, colors)
                        selection = null
                    },
                    onTranslate = {
                        onTranslate(selectedText)
                        selection = null
                    },
                    onShare = {
                        shareText(context, selectedText)
                        selection = null
                    },
                    onDismiss = { selection = null },
                    colorNames = colorNames,
                )
            }
        }
    }
}

// ---------- Быстрые настройки шрифта ----------

/** Компактная шторка шрифта: то, что чаще всего меняют во время чтения. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FontSheet(settings: ReaderSettings, viewModel: ReaderViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var brightness by remember(settings.screenBrightness) {
        mutableFloatStateOf(
            if (settings.screenBrightness >= 0f) {
                settings.screenBrightness.coerceIn(0.05f, 1f)
            } else {
                systemBrightness(context)
            },
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.fonts_and_text), style = MaterialTheme.typography.titleMedium)

            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(
                    MurIcons.Brightness6,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.screen_brightness), Modifier.weight(1f))
                MurSlider(
                    value = brightness,
                    onValueChange = { value ->
                        brightness = value
                        applyScreenBrightness(context, value)
                    },
                    onValueChangeFinished = { viewModel.setScreenBrightness(brightness) },
                    valueRange = 0.05f..1f,
                    modifier = Modifier.weight(1.6f),
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderFont.entries.forEach { font ->
                    FilterChip(
                        selected = settings.font == font,
                        onClick = { viewModel.setFont(font) },
                        label = { Text(font.label()) },
                    )
                }
            }

            Text("Жирность текста", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderFontWeight.entries.forEach { weight ->
                    FilterChip(
                        selected = settings.fontWeight == weight,
                        onClick = { viewModel.setFontWeight(weight) },
                        label = { Text(weight.label()) },
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Размер шрифта", Modifier.weight(1f))
                OutlinedIconButton(onClick = { viewModel.setFontSize(settings.fontSizeSp - 1f) }) { Text("−") }
                Text(
                    "${settings.fontSizeSp.toInt()}",
                    Modifier.padding(horizontal = 14.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedIconButton(onClick = { viewModel.setFontSize(settings.fontSizeSp + 1f) }) { Text("+") }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Межстрочный", Modifier.weight(1f))
                MurSlider(
                    value = settings.lineHeight,
                    onValueChange = viewModel::setLineHeight,
                    valueRange = 1.1f..2.2f,
                    modifier = Modifier.weight(1.6f),
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderAlign.entries.forEach { align ->
                    FilterChip(
                        selected = settings.align == align,
                        onClick = { viewModel.setAlign(align) },
                        label = { Text(align.label()) },
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Абзацы", Modifier.weight(1f))
                listOf(0 to "Плотно", 1 to "Обычно", 2 to "Свободно").forEach { (value, label) ->
                    FilterChip(
                        selected = settings.paragraphGap == value,
                        onClick = { viewModel.setParagraphGap(value) },
                        label = { Text(label) },
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Красная строка", Modifier.weight(1f))
                Switch(checked = settings.firstLineIndent, onCheckedChange = viewModel::setFirstLineIndent)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Переносы слов", Modifier.weight(1f))
                Switch(checked = settings.hyphenation, onCheckedChange = viewModel::setHyphenation)
            }
        }
    }
}

private fun systemBrightness(context: Context): Float = runCatching {
    val raw = android.provider.Settings.System.getInt(
        context.contentResolver,
        android.provider.Settings.System.SCREEN_BRIGHTNESS,
    )
    (raw / 255f).coerceIn(0.05f, 1f)
}.getOrDefault(0.5f)

// ---------- Название и комментарий закладки ----------

@Composable
fun BookmarkEditDialog(
    title: String,
    defaultName: String,
    initialComment: String = "",
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(defaultName, initialComment) { mutableStateOf(defaultName) }
    var comment by remember(defaultName, initialComment) { mutableStateOf(initialComment) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.bookmark_name)) },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.comment)) },
                    placeholder = { Text(stringResource(R.string.comment_hint)) },
                    minLines = 1,
                    maxLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim().ifBlank { defaultName }, comment.trim()) },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

// ---------- Панель действий при выделении ----------

@Composable
fun SelectionActionBar(
    text: String,
    onCopy: () -> Unit,
    onQuote: (List<QuoteColor>) -> Unit,
    onTranslate: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    colorNames: Map<QuoteColor, String> = emptyMap(),
) {
    var paletteOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 4.dp)) {
            Text(
                text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionBarAction(
                    icon = MurIcons.ContentCopy,
                    label = stringResource(R.string.copy),
                    modifier = Modifier.weight(1f),
                    onClick = onCopy,
                )
                Box(Modifier.weight(1f)) {
                    SelectionBarAction(
                        icon = MurIcons.FormatQuote,
                        label = stringResource(R.string.quote),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { paletteOpen = true },
                    )
                    // Цвета-метки выбираются при сохранении: их может быть несколько.
                    DropdownMenu(expanded = paletteOpen, onDismissRequest = { paletteOpen = false }) {
                        QuoteColor.entries.forEach { color ->
                            DropdownMenuItem(
                                text = { Text(color.label(colorNames)) },
                                leadingIcon = {
                                    Box(
                                        Modifier
                                            .size(14.dp)
                                            .background(color.uiColor(), CircleShape),
                                    )
                                },
                                onClick = {
                                    // Один тап по цвету сохраняет цитату: лишний шаг
                                    // подтверждения легко пропустить. Несколько цветов
                                    // можно назначить потом в списке заметок.
                                    paletteOpen = false
                                    onQuote(listOf(color))
                                },
                            )
                        }
                    }
                }
                SelectionBarAction(
                    icon = MurIcons.Translate,
                    label = stringResource(R.string.translate),
                    modifier = Modifier.weight(1f),
                    onClick = onTranslate,
                )
                SelectionBarAction(
                    icon = MurIcons.Share,
                    label = stringResource(R.string.share),
                    modifier = Modifier.weight(1f),
                    onClick = onShare,
                )
                IconButton(onClick = onDismiss) {
                    AppIcon(MurIcons.Close, contentDescription = stringResource(R.string.close))
                }
            }
        }
    }
}

@Composable
private fun SelectionBarAction(
    icon: AppIconSpec,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        AppIcon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Подпись цвета цитаты: своё название пользователя или встроенное. */
@Composable
internal fun QuoteColor.label(overrides: Map<QuoteColor, String> = emptyMap()): String =
    overrides[this] ?: stringResource(defaultNameRes())

/** Встроенное название цвета. */
internal fun QuoteColor.defaultNameRes(): Int = when (this) {
    QuoteColor.Default -> R.string.quote_color_default
    QuoteColor.Yellow -> R.string.quote_color_yellow
    QuoteColor.Green -> R.string.quote_color_green
    QuoteColor.Blue -> R.string.quote_color_blue
    QuoteColor.Pink -> R.string.quote_color_pink
}

/** Цвет цитаты для интерфейса. */
@Composable
internal fun QuoteColor.uiColor(): Color = tint(MaterialTheme.colorScheme.primary)
