package com.reader.app.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.data.Book
import com.reader.app.data.Bookmark
import com.reader.app.data.BookPosition
import com.reader.app.data.NoteDisplay
import com.reader.app.data.PageTurn
import com.reader.app.data.PaperTexture
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderFontWeight
import com.reader.app.data.ReaderTheme
import com.reader.app.data.ReadingMode
import com.reader.app.data.TranslationLanguage
import com.reader.app.desktop.AppState
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.TocEntry
import com.reader.app.ui.SearchMatch
import com.reader.app.ui.highlightRanges
import com.reader.app.ui.searchBook

/** Боковая панель поверх читалки: оглавление, поиск, заметки или настройки. */
@Composable
private fun SidePanel(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            Modifier
                .width(420.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            content()
        }
    }
}

@Composable
fun TocPanel(parsed: ParsedBook, onDismiss: () -> Unit, onSelect: (BookPosition) -> Unit) {
    val entries = parsed.toc.ifEmpty {
        parsed.chapters.mapIndexed { index, chapter ->
            TocEntry(chapter.title?.takeIf { it.isNotBlank() } ?: "Глава ${index + 1}", index)
        }
    }
    SidePanel("Оглавление", onDismiss) {
        LazyColumn(Modifier.weight(1f)) {
            items(entries) { entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(BookPosition(entry.chapterIndex, entry.paragraphIndex)) }
                        .padding(
                            start = (12 + entry.depth * 16).dp,
                            top = 9.dp,
                            bottom = 9.dp,
                            end = 12.dp,
                        ),
                ) {
                    Text(
                        entry.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (entry.depth == 0) FontWeight.Medium else FontWeight.Normal,
                        style = if (entry.depth == 0) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
fun SearchPanel(
    parsed: ParsedBook,
    query: String,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSelect: (SearchMatch) -> Unit,
) {
    val results = remember(query) { searchBook(parsed, query, limit = 200) }
    SidePanel("Поиск по книге", onDismiss) {
        SearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Что найти?",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        if (query.isBlank()) {
            Text(
                "Введите слово или фразу — поиск идёт по всем главам.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        } else if (results.isEmpty()) {
            Text("Ничего не найдено", modifier = Modifier.padding(top = 16.dp))
        } else {
            Text(
                "Найдено: ${results.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                items(results) { match ->
                    val chapter = parsed.chapters.getOrNull(match.chapterIndex)?.title ?: "Глава ${match.chapterIndex + 1}"
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(match) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                    ) {
                        Text(chapter, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(
                            highlighted(match.snippet, query),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

private fun highlighted(text: String, query: String) = buildAnnotatedString {
    append(text)
    highlightRanges(text, query).forEach { range ->
        addStyle(
            SpanStyle(background = Color(0x66FFC857), fontWeight = FontWeight.SemiBold),
            range.first,
            (range.last + 1).coerceAtMost(text.length),
        )
    }
}


/** Нижняя шторка закладок — как в мобильном приложении. */
@Composable
fun BookmarksSheet(
    chapterTitles: List<String?>,
    bookmarks: List<Bookmark>,
    onJump: (BookPosition) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onAddBookmark: () -> Unit,
    onUpdateBookmark: (Bookmark) -> Unit,
    onDismiss: () -> Unit,
) {
    var deletingBookmark by remember { mutableStateOf<Bookmark?>(null) }
    var editingBookmark by remember { mutableStateOf<Bookmark?>(null) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(Modifier.padding(bottom = 18.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .width(36.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Закладки (${bookmarks.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAddBookmark)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 16.dp),
                    )
                    Text("Добавить закладку", color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider()
                if (bookmarks.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("🐾", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Закладок пока нет",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                } else {
                    LazyColumn(Modifier.heightIn(max = 500.dp)) {
                        items(bookmarks, key = { it.id }) { bookmark ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onJump(bookmark.position) }
                                    .padding(start = 20.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 16.dp),
                                )
                                Column(Modifier.weight(1f).padding(end = 6.dp)) {
                                    Text(
                                        bookmark.preview.ifBlank { "(пусто)" },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        chapterTitles.getOrNull(bookmark.position.chapterIndex)
                                            ?: "Глава ${bookmark.position.chapterIndex + 1}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (bookmark.comment.isNotBlank()) {
                                        Text(
                                            bookmark.comment,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                IconButton(onClick = { editingBookmark = bookmark }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Изменить закладку")
                                }
                                IconButton(onClick = { deletingBookmark = bookmark }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Удалить закладку")
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    deletingBookmark?.let { bookmark ->
        AlertDialog(
            onDismissRequest = { deletingBookmark = null },
            title = { Text("Удалить закладку?") },
            text = {
                Text(
                    bookmark.preview.ifBlank { "(пусто)" },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteBookmark(bookmark.id)
                    deletingBookmark = null
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { deletingBookmark = null }) { Text("Отмена") }
            },
        )
    }
    editingBookmark?.let { bookmark ->
        BookmarkEditDialog(
            title = "Изменить закладку",
            defaultName = bookmark.preview,
            initialComment = bookmark.comment,
            onConfirm = { name, comment ->
                onUpdateBookmark(bookmark.copy(preview = name, comment = comment))
                editingBookmark = null
            },
            onDismiss = { editingBookmark = null },
        )
    }
}

/** Диалог названия и комментария закладки. */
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
                    label = { Text("Название закладки") },
                )
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Комментарий") },
                    placeholder = { Text("Заметка к месту в книге") },
                    minLines = 1,
                    maxLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim().ifBlank { defaultName }, comment.trim()) }) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

@Composable
fun NotesPanel(
    state: AppState,
    book: Book,
    onDismiss: () -> Unit,
    onJump: (BookPosition) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onDeleteQuote: (String) -> Unit,
) {
    val notes = state.notes
    val bookmarks = notes.bookmarks[book.id].orEmpty().sortedByDescending { it.createdAt }
    val quotes = notes.quotes[book.id].orEmpty().sortedByDescending { it.createdAt }
    SidePanel("Заметки книги", onDismiss) {
        LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    "Закладки (${bookmarks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            if (bookmarks.isEmpty()) {
                item { EmptyNotesHint("Закладок пока нет: Ctrl+B или кнопка в шапке.") }
            }
            items(bookmarks) { bookmark ->
                Row(
                    Modifier.fillMaxWidth().clickable { onJump(bookmark.position) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            bookmark.preview,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Глава ${bookmark.position.chapterIndex + 1} · ${formatDate(bookmark.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDeleteBookmark(bookmark.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Удалить закладку", Modifier.size(18.dp))
                    }
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(
                    "Цитаты (${quotes.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            if (quotes.isEmpty()) {
                item { EmptyNotesHint("Цитат пока нет: правый клик по абзацу → «Цитата».") }
            }
            items(quotes) { quote ->
                Row(
                    Modifier.fillMaxWidth().clickable { onJump(quote.position) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            quote.displayColors.forEach { color ->
                                Box(
                                    Modifier
                                        .padding(end = 4.dp)
                                        .size(8.dp)
                                        .background(quoteColor(color), RoundedCornerShape(4.dp)),
                                )
                            }
                            Text(
                                "Глава ${quote.position.chapterIndex + 1} · ${formatDate(quote.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(quote.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onDeleteQuote(quote.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Удалить цитату", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private fun quoteColor(color: com.reader.app.data.QuoteColor): Color = when (color) {
    com.reader.app.data.QuoteColor.Default -> Color(0xFF9E9E9E)
    com.reader.app.data.QuoteColor.Yellow -> Color(0xFFF2C14E)
    com.reader.app.data.QuoteColor.Green -> Color(0xFF7DB48A)
    com.reader.app.data.QuoteColor.Blue -> Color(0xFF7FA7D9)
    com.reader.app.data.QuoteColor.Pink -> Color(0xFFD98FB0)
}

@Composable
fun ReaderSettingsPanel(state: AppState, onDismiss: () -> Unit) {
    val settings = state.settings.reader
    SidePanel("Настройки чтения", onDismiss) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("Режим", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                FilterChip(
                    selected = settings.mode == ReadingMode.Scroll,
                    onClick = { state.updateReader { it.copy(mode = ReadingMode.Scroll) } },
                    label = { Text("Прокрутка") },
                )
                FilterChip(
                    selected = settings.mode == ReadingMode.Pages,
                    onClick = { state.updateReader { it.copy(mode = ReadingMode.Pages) } },
                    label = { Text("Страницы") },
                )
            }

            SettingRow("Тема") {
                DropdownPicker(settings.theme, ReaderTheme.entries, ::themeLabel) { value ->
                    state.updateReader { it.copy(theme = value) }
                }
            }

            SettingRow("Шрифт") {
                DropdownPicker(settings.font, ReaderFont.entries, ::fontLabel) {
                    state.updateReader { current -> current.copy(font = it) }
                }
            }
            SettingRow("Насыщенность") {
                DropdownPicker(settings.fontWeight, ReaderFontWeight.entries, ::weightLabel) {
                    state.updateReader { current -> current.copy(fontWeight = it) }
                }
            }
            SettingRow("Выравнивание") {
                DropdownPicker(settings.align, ReaderAlign.entries, ::alignLabel) {
                    state.updateReader { current -> current.copy(align = it) }
                }
            }
            SettingRow("Сноски") {
                DropdownPicker(settings.noteDisplay, NoteDisplay.entries, ::noteLabel) {
                    state.updateReader { current -> current.copy(noteDisplay = it) }
                }
            }

            Text("Размер шрифта: ${settings.fontSizeSp.toInt()} sp", modifier = Modifier.padding(top = 8.dp))
            Slider(
                value = settings.fontSizeSp,
                onValueChange = { value -> state.updateReader { it.copy(fontSizeSp = value) } },
                valueRange = 12f..40f,
            )
            Text("Межстрочный интервал: ${"%.1f".format(settings.lineHeight)}")
            Slider(
                value = settings.lineHeight,
                onValueChange = { value -> state.updateReader { it.copy(lineHeight = value) } },
                valueRange = 1f..2.5f,
            )
            Text("Поля страницы: ${settings.pageMarginHorizontal.toInt()} dp")
            Slider(
                value = settings.pageMarginHorizontal,
                onValueChange = { value -> state.updateReader { it.copy(pageMarginHorizontal = value) } },
                valueRange = 8f..80f,
            )

            SettingRow("Красная строка") {
                Switch(
                    checked = settings.firstLineIndent,
                    onCheckedChange = { value -> state.updateReader { it.copy(firstLineIndent = value) } },
                )
            }
            SettingRow("Переносы") {
                Switch(
                    checked = settings.hyphenation,
                    onCheckedChange = { value -> state.updateReader { it.copy(hyphenation = value) } },
                )
            }
            SettingRow("Отступ между абзацами") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0..2).forEach { gap ->
                        FilterChip(
                            selected = settings.paragraphGap == gap,
                            onClick = { state.updateReader { it.copy(paragraphGap = gap) } },
                            label = { Text("$gap") },
                        )
                    }
                }
            }
            SettingRow("Текстура фона") {
                DropdownPicker(settings.texture, PaperTexture.entries, ::textureLabel) {
                    state.updateReader { current -> current.copy(texture = it) }
                }
            }
            SettingRow("Перелистывание") {
                DropdownPicker(settings.pageTurn, PageTurn.entries, ::pageTurnLabel) {
                    state.updateReader { current -> current.copy(pageTurn = it) }
                }
            }
            TextButton(
                onClick = {
                    state.updateReader {
                        it.copy(
                            fontSizeSp = 18f,
                            lineHeight = 1.5f,
                            paragraphGap = 1,
                            firstLineIndent = false,
                            pageMarginHorizontal = 22f,
                            align = ReaderAlign.Start,
                            fontWeight = ReaderFontWeight.Normal,
                        )
                    }
                },
                modifier = Modifier.padding(top = 12.dp),
            ) { Text("Сбросить оформление") }
        }
    }
}

internal fun themeLabel(theme: ReaderTheme): String = when (theme) {
    ReaderTheme.System -> "Системная"
    ReaderTheme.Light -> "Светлая"
    ReaderTheme.Sepia -> "Сепия"
    ReaderTheme.Dark -> "Тёмная"
    ReaderTheme.Oled -> "OLED"
    ReaderTheme.Night -> "Ночь"
    ReaderTheme.Cocoa -> "Какао"
}

internal fun fontLabel(font: ReaderFont): String = when (font) {
    ReaderFont.Sans -> "Без засечек"
    ReaderFont.Serif -> "С засечками"
    ReaderFont.Mono -> "Моноширинный"
}

internal fun weightLabel(weight: ReaderFontWeight): String = when (weight) {
    ReaderFontWeight.Light -> "Тонкий"
    ReaderFontWeight.Normal -> "Обычный"
    ReaderFontWeight.Medium -> "Средний"
    ReaderFontWeight.SemiBold -> "Полужирный"
    ReaderFontWeight.Bold -> "Жирный"
}

internal fun alignLabel(align: ReaderAlign): String = when (align) {
    ReaderAlign.Start -> "По левому краю"
    ReaderAlign.Justify -> "По ширине"
    ReaderAlign.Center -> "По центру"
}

internal fun noteLabel(display: NoteDisplay): String = when (display) {
    NoteDisplay.Superscript -> "Верхний индекс"
    NoteDisplay.Brackets -> "В квадратных скобках"
    NoteDisplay.Hidden -> "Скрыть"
}

internal fun textureLabel(texture: PaperTexture): String = when (texture) {
    PaperTexture.None -> "Без текстуры"
    PaperTexture.Paper -> "Бумага"
    PaperTexture.Kraft -> "Крафт"
    PaperTexture.Linen -> "Лён"
}

internal fun pageTurnLabel(turn: PageTurn): String = when (turn) {
    PageTurn.Slide -> "Сдвиг"
    PageTurn.Flip -> "Перелистывание"
}

private fun translationLanguageLabel(language: TranslationLanguage): String = when (language) {
    TranslationLanguage.Russian -> "Русский"
    TranslationLanguage.English -> "Английский"
    TranslationLanguage.German -> "Немецкий"
    TranslationLanguage.French -> "Французский"
    TranslationLanguage.Spanish -> "Испанский"
    TranslationLanguage.Italian -> "Итальянский"
    TranslationLanguage.Portuguese -> "Португальский"
    TranslationLanguage.Polish -> "Польский"
    TranslationLanguage.Ukrainian -> "Украинский"
    TranslationLanguage.Turkish -> "Турецкий"
    TranslationLanguage.Chinese -> "Китайский"
    TranslationLanguage.Japanese -> "Японский"
    TranslationLanguage.Korean -> "Корейский"
}

@Composable
internal fun TranslationDialog(
    data: TranslationData,
    onTargetChange: (TranslationLanguage) -> Unit,
    onShare: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(560.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Перевод", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Закрыть") }
            }
            Text(
                data.source,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                Modifier.padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Язык перевода",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                DropdownPicker(
                    value = data.target,
                    options = TranslationLanguage.entries,
                    label = ::translationLanguageLabel,
                    onSelect = onTargetChange,
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            if (data.loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Переводим…", modifier = Modifier.padding(start = 10.dp))
                }
            } else {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(data.translated, style = MaterialTheme.typography.bodyLarge)
                }
                data.detected?.let {
                    Text(
                        "Исходный язык: $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Row(Modifier.padding(top = 15.dp)) {
                    TextButton(onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(data.translated))
                    }) { Text("Копировать") }
                    TextButton(onClick = { onShare(data.translated) }) { Text("Поделиться") }
                }
            }
        }
    }
}

@Composable
internal fun NoteDialog(note: NoteDialogData, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(520.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(note.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Закрыть") }
            }
            if (note.loading) {
                CircularProgressIndicator(Modifier.size(24.dp))
            } else {
                Text(note.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
