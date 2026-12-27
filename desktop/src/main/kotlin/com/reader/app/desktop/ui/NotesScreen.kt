package com.reader.app.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.reader.app.data.Book
import com.reader.app.data.Bookmark
import com.reader.app.data.BookmarkExport
import com.reader.app.data.NotesExportFormat
import com.reader.app.data.Quote
import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteColor
import com.reader.app.data.QuoteExport
import com.reader.app.desktop.AppState
import java.io.File
import java.util.UUID
import javax.swing.JFileChooser

private enum class NotesSort(val label: String) { Newest("Сначала новые"), Oldest("Сначала старые"), Book("По книге") }

private enum class QuoteCardsSort(val label: String) {
    Newest("Сначала новые"),
    Author("По автору"),
}

@Composable
fun NotesScreen(state: AppState, quotesTab: Boolean) {
    var showCards by remember(quotesTab) { mutableStateOf(false) }
    var query by remember(quotesTab) { mutableStateOf("") }
    var sort by remember(quotesTab) { mutableStateOf(NotesSort.Newest) }
    var cardSort by remember { mutableStateOf(QuoteCardsSort.Newest) }
    var colorFilter by remember(quotesTab) { mutableStateOf<QuoteColor?>(null) }
    var exportMenu by remember { mutableStateOf(false) }
    var deleteQuote by remember { mutableStateOf<Pair<String, Quote>?>(null) }
    var editingQuote by remember { mutableStateOf<Pair<String, Quote>?>(null) }
    var deleteBookmark by remember { mutableStateOf<Pair<String, Bookmark>?>(null) }
    var editingBookmark by remember { mutableStateOf<Pair<String, Bookmark>?>(null) }
    var editingCard by remember { mutableStateOf<QuoteCard?>(null) }
    var viewingCard by remember { mutableStateOf<QuoteCard?>(null) }
    var deleteCard by remember { mutableStateOf<QuoteCard?>(null) }
    val clipboard = LocalClipboardManager.current
    val notes = state.notes
    val books = state.books
    val quoteCards by state.quoteCardsStore.data.collectAsState()
    val visibleCards = quoteCards.cards
        .filter { card ->
            query.isBlank() || card.text.contains(query, true) || card.author.contains(query, true) ||
                card.book.contains(query, true)
        }
        .sortedWith(
            when (cardSort) {
                QuoteCardsSort.Newest -> compareByDescending { it.createdAt }
                QuoteCardsSort.Author -> compareBy<QuoteCard> {
                    it.author.trim().lowercase().ifBlank {
                        it.book.trim().lowercase().ifBlank { "\uFFFF" }
                    }
                }.thenByDescending { it.createdAt }
            },
        )

    val quotes = notes.quotes.flatMap { (bookId, list) -> list.map { bookId to it } }
        .filter { (_, quote) ->
            (colorFilter == null || colorFilter in quote.displayColors) &&
                (query.isBlank() || quote.text.contains(query, true) || quote.bookTitle.contains(query, true))
        }
        .sortedWith(
            when (sort) {
                NotesSort.Newest -> compareByDescending { it.second.createdAt }
                NotesSort.Oldest -> compareBy { it.second.createdAt }
                NotesSort.Book -> compareBy { it.second.bookTitle.lowercase() }
            },
        )
    val bookmarks = notes.bookmarks.flatMap { (bookId, list) -> list.map { bookId to it } }
        .filter { (_, bookmark) ->
            query.isBlank() || bookmark.preview.contains(query, true) || bookmark.bookTitle.contains(query, true)
        }
        .sortedWith(
            when (sort) {
                NotesSort.Newest -> compareByDescending { it.second.createdAt }
                NotesSort.Oldest -> compareBy { it.second.createdAt }
                NotesSort.Book -> compareBy { it.second.bookTitle.lowercase() }
            },
        )

    fun bookFor(bookId: String): Book? = books.firstOrNull { it.id == bookId }

    fun export(quotesFormat: Boolean, format: NotesExportFormat) {
        val chooser = JFileChooser().apply {
            dialogTitle = "Выгрузить заметки"
            selectedFile = File(if (quotesFormat) "quotes.${format.extension}" else "bookmarks.${format.extension}")
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return
        val target = chooser.selectedFile
        val text = if (quotesFormat) {
            QuoteExport.render(format, notes.quotes, books, quoteColorNames(state), "Книга удалена")
        } else {
            BookmarkExport.render(format, notes.bookmarks, books, "Книга удалена")
        }
        runCatching { target.writeText(text) }
            .onSuccess { state.showMessage("Сохранено: ${target.name}") }
            .onFailure { state.showMessage("Не удалось сохранить: ${it.message}") }
    }

    fun saveCardPng(card: QuoteCard) {
        val chooser = JFileChooser().apply {
            dialogTitle = "Сохранить фотоцитату"
            selectedFile = File("quote_${card.id.take(8)}.png")
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return
        val target = chooser.selectedFile.let {
            if (it.name.endsWith(".png", true)) it else File(it.parentFile, it.name + ".png")
        }
        val source = state.quoteCardsStore.imageFile(card)
        runCatching {
            if (source.isFile) {
                source.copyTo(target, overwrite = true)
            } else {
                target.writeBytes(
                    com.reader.app.desktop.DesktopQuoteCardRenderer.renderPng(
                        card,
                        backgroundFile = { id -> state.quoteCardsStore.backgroundFile(id) },
                    ),
                )
            }
        }.onSuccess { state.showMessage("Сохранено: ${target.name}") }
            .onFailure { state.showMessage("Не удалось сохранить: ${it.message}") }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (quotesTab) "Цитаты" else "Закладки",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (quotesTab) {
                        "${pluralRu(quotes.size, "цитата", "цитаты", "цитат")} · " +
                            pluralRu(quoteCards.cards.size, "фотоцитата", "фотоцитаты", "фотоцитат")
                    } else {
                        pluralRu(bookmarks.size, "закладка", "закладки", "закладок")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SearchField(
                query,
                { query = it },
                if (quotesTab) "Поиск по цитатам" else "Поиск по закладкам",
                Modifier.width(250.dp),
            )
            if (quotesTab && showCards) {
                DropdownPicker(cardSort, QuoteCardsSort.entries, { it.label }, onSelect = { cardSort = it })
            } else {
                DropdownPicker(sort, NotesSort.entries, { it.label }, onSelect = { sort = it })
            }
            Box {
                IconButton(onClick = { exportMenu = true }) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = "Выгрузить")
                }
                DropdownMenu(exportMenu, onDismissRequest = { exportMenu = false }) {
                    if (quotesTab) {
                        DropdownMenuItem(
                            text = { Text("Цитаты в TXT") },
                            onClick = { exportMenu = false; export(quotesFormat = true, NotesExportFormat.Txt) },
                        )
                        DropdownMenuItem(
                            text = { Text("Цитаты в CSV") },
                            onClick = { exportMenu = false; export(quotesFormat = true, NotesExportFormat.Csv) },
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Закладки в TXT") },
                            onClick = { exportMenu = false; export(quotesFormat = false, NotesExportFormat.Txt) },
                        )
                        DropdownMenuItem(
                            text = { Text("Закладки в CSV") },
                            onClick = { exportMenu = false; export(quotesFormat = false, NotesExportFormat.Csv) },
                        )
                    }
                }
            }
        }

        if (quotesTab) {
            TabRow(selectedTabIndex = if (showCards) 1 else 0, modifier = Modifier.padding(horizontal = 24.dp)) {
                Tab(
                    selected = !showCards,
                    onClick = { showCards = false },
                    text = { Text("Цитаты (${quotes.size})") },
                )
                Tab(
                    selected = showCards,
                    onClick = { showCards = true },
                    text = { Text("Фотоцитаты (${quoteCards.cards.size})") },
                )
            }
        }

        if (quotesTab && !showCards) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuoteColor.entries.forEach { color ->
                    FilterChip(
                        selected = colorFilter == color,
                        onClick = {
                            colorFilter = if (colorFilter == color) null else color
                        },
                        label = { Text(quoteColorNames(state)[color] ?: color.name) },
                        leadingIcon = {
                            Box(Modifier.size(10.dp).background(quoteColorValue(color), RoundedCornerShape(5.dp)))
                        },
                    )
                }
                if (colorFilter != null) {
                    TextButton(onClick = { colorFilter = null }) { Text("Сбросить") }
                }
            }
            if (quotes.isEmpty()) {
                EmptyState(
                    title = "Цитат нет",
                    text = "Выделите фрагмент в читалке и сохраните его как цитату.",
                    icon = Icons.Outlined.MenuBook,
                )
            } else {
                val groupedQuotes = quotes.groupBy { it.first }.toList()
                    .sortedBy { (bookId, list) ->
                        (bookFor(bookId)?.title ?: list.first().second.bookTitle).lowercase()
                    }
                LazyColumn(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp)) {
                    groupedQuotes.forEach { (bookId, list) ->
                        item(key = "quote-head-$bookId") {
                            NotesGroupHeader(
                                title = list.first().second.bookTitle.ifBlank {
                                    bookFor(bookId)?.title ?: "Книга удалена"
                                },
                                count = list.size,
                            )
                        }
                        items(list, key = { "${bookId}-${it.second.id}" }) { (_, quote) ->
                            NoteCard(
                                text = quote.text,
                                meta = buildString {
                                    append("глава ${quote.position.chapterIndex + 1}")
                                    append(" · ${formatDate(quote.createdAt)}")
                                },
                                colors = quote.displayColors,
                                colorsNames = quoteColorNames(state),
                                comment = quote.comment,
                                onClick = {
                                    bookFor(bookId)?.let { state.openBook(it, quote.position) }
                                        ?: state.showMessage("Книга удалена из библиотеки")
                                },
                                actions = {
                                    NoteMenu(
                                        onCopy = { clipboard.setText(AnnotatedString(quote.text)) },
                                        onJump = bookFor(bookId)?.let { book -> { state.openBook(book, quote.position) } },
                                        onEdit = { editingQuote = bookId to quote },
                                        onDelete = { deleteQuote = bookId to quote },
                                        onShare = {
                                            shareTextToFile(
                                                state,
                                                quote.text,
                                                "quote_${quote.id.take(8)}.txt",
                                            )
                                        },
                                        onPhotoQuote = {
                                            editingCard = QuoteCard(
                                                id = UUID.randomUUID().toString(),
                                                text = quote.text,
                                                author = bookFor(bookId)?.author.orEmpty(),
                                                book = quote.bookTitle.ifBlank { bookFor(bookId)?.title.orEmpty() },
                                                createdAt = System.currentTimeMillis(),
                                            )
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        } else if (!quotesTab) {
            if (bookmarks.isEmpty()) {
                EmptyState(
                    title = "Закладок нет",
                    text = "Нажмите на закладку в шапке читалки, чтобы сохранить место.",
                    icon = Icons.Outlined.MenuBook,
                )
            } else {
                val groupedBookmarks = bookmarks.groupBy { it.first }.toList()
                    .sortedBy { (bookId, list) ->
                        (bookFor(bookId)?.title ?: list.first().second.bookTitle).lowercase()
                    }
                LazyColumn(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp)) {
                    groupedBookmarks.forEach { (bookId, list) ->
                        item(key = "bookmark-head-$bookId") {
                            NotesGroupHeader(
                                title = list.first().second.bookTitle.ifBlank {
                                    bookFor(bookId)?.title ?: "Книга удалена"
                                },
                                count = list.size,
                            )
                        }
                        items(list, key = { "${bookId}-${it.second.id}" }) { (_, bookmark) ->
                            NoteCard(
                                text = bookmark.preview,
                                meta = buildString {
                                    append("глава ${bookmark.position.chapterIndex + 1}")
                                    append(" · ${formatDate(bookmark.createdAt)}")
                                },
                                colors = emptyList(),
                                colorsNames = emptyMap(),
                                comment = bookmark.comment,
                                onClick = {
                                    bookFor(bookId)?.let { state.openBook(it, bookmark.position) }
                                        ?: state.showMessage("Книга удалена из библиотеки")
                                },
                                actions = {
                                    NoteMenu(
                                        onCopy = { clipboard.setText(AnnotatedString(bookmark.preview)) },
                                        onJump = bookFor(bookId)?.let { book -> { state.openBook(book, bookmark.position) } },
                                        onEdit = { editingBookmark = bookId to bookmark },
                                        onDelete = { deleteBookmark = bookId to bookmark },
                                        onShare = {
                                            shareTextToFile(
                                                state,
                                                buildString {
                                                    append(bookmark.preview)
                                                    if (bookmark.comment.isNotBlank()) {
                                                        append("\n\n")
                                                        append(bookmark.comment)
                                                    }
                                                },
                                                "bookmark_${bookmark.id.take(8)}.txt",
                                            )
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        } else {
            if (visibleCards.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    EmptyState(
                        title = "Фотоцитат нет",
                        text = "Создайте красивую карточку из цитаты: выберите фон, шрифт и подпись.",
                        icon = Icons.Outlined.Image,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = {
                        editingCard = QuoteCard(
                            id = UUID.randomUUID().toString(),
                            text = "",
                            author = "",
                            book = "",
                            createdAt = System.currentTimeMillis(),
                        )
                    }, modifier = Modifier.padding(bottom = 28.dp)) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Новая фотоцитата")
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Нажмите на карточку, чтобы изменить",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = {
                        editingCard = QuoteCard(
                            id = UUID.randomUUID().toString(),
                            text = "",
                            author = "",
                            book = "",
                            createdAt = System.currentTimeMillis(),
                        )
                    }) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Новая фотоцитата")
                    }
                }
                LazyColumn(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 6.dp)) {
                    items(visibleCards.chunked(4), key = { it.joinToString { c -> c.id } }) { rowCards ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowCards.forEach { card ->
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .clickable { viewingCard = card }
                                        .padding(8.dp),
                                ) {
                                    SavedQuoteCardImage(
                                        state,
                                        card,
                                        Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(10.dp)),
                                    )
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                card.text.ifBlank { "Без текста" },
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                buildString {
                                                    if (card.author.isNotBlank()) append(card.author)
                                                    if (card.book.isNotBlank()) {
                                                        if (isNotEmpty()) append(" · ")
                                                        append(card.book)
                                                    }
                                                    if (isNotEmpty()) append(" · ")
                                                    append(formatDate(card.createdAt))
                                                }.trim(' ', '·'),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Box {
                                            var cardMenu by remember(card.id) { mutableStateOf(false) }
                                            IconButton(onClick = { cardMenu = true }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Outlined.MoreVert, "Действия", Modifier.size(18.dp))
                                            }
                                            DropdownMenu(cardMenu, onDismissRequest = { cardMenu = false }) {
                                                DropdownMenuItem(
                                                    text = { Text("Просмотреть") },
                                                    leadingIcon = { Icon(Icons.Outlined.Image, null) },
                                                    onClick = { cardMenu = false; viewingCard = card },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Изменить") },
                                                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                                    onClick = { cardMenu = false; editingCard = card },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Поделиться PNG…") },
                                                    leadingIcon = { Icon(Icons.Outlined.FileDownload, null) },
                                                    onClick = { cardMenu = false; saveCardPng(card) },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Удалить") },
                                                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                                    onClick = { cardMenu = false; deleteCard = card },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            repeat(4 - rowCards.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }

    deleteQuote?.let { (bookId, quote) ->
        ConfirmDialog(
            title = "Удалить цитату?",
            text = "«${quote.text.take(120)}…»",
            onConfirm = { state.notesStore.removeQuote(bookId, quote.id); deleteQuote = null },
            onDismiss = { deleteQuote = null },
        )
    }
    deleteBookmark?.let { (bookId, bookmark) ->
        ConfirmDialog(
            title = "Удалить закладку?",
            text = "«${bookmark.preview.take(120)}»",
            onConfirm = { state.notesStore.removeBookmark(bookId, bookmark.id); deleteBookmark = null },
            onDismiss = { deleteBookmark = null },
        )
    }
    deleteCard?.let { card ->
        ConfirmDialog(
            title = "Удалить фотоцитату?",
            text = "«${card.text.take(120)}»",
            onConfirm = { state.quoteCardsStore.remove(card.id); deleteCard = null },
            onDismiss = { deleteCard = null },
        )
    }
    viewingCard?.let { card ->
        QuoteCardDetailDialog(
            state = state,
            card = card,
            onEdit = {
                viewingCard = null
                editingCard = card
            },
            onShare = { saveCardPng(card) },
            onDelete = {
                viewingCard = null
                deleteCard = card
            },
            onDismiss = { viewingCard = null },
        )
    }
    editingCard?.let { card ->
        QuoteCardEditorDialog(
            state = state,
            initial = card,
            onDismiss = { editingCard = null },
            onSaved = { editingCard = null },
        )
    }
    editingQuote?.let { (bookId, quote) ->
        QuoteEditDialog(
            quote = quote,
            colorNames = quoteColorNames(state),
            onSave = { text, colors, comment ->
                state.notesStore.updateQuote(
                    bookId,
                    quote.copy(
                        text = text,
                        colors = colors,
                        color = colors.firstOrNull() ?: QuoteColor.Default,
                        comment = comment,
                    ),
                )
                editingQuote = null
            },
            onDismiss = { editingQuote = null },
        )
    }
    editingBookmark?.let { (bookId, bookmark) ->
        BookmarkEditDialog(
            title = "Изменить закладку",
            defaultName = bookmark.preview,
            initialComment = bookmark.comment,
            onConfirm = { name, comment ->
                state.notesStore.updateBookmark(
                    bookId,
                    bookmark.copy(preview = name, comment = comment),
                )
                editingBookmark = null
            },
            onDismiss = { editingBookmark = null },
        )
    }
}

@Composable
private fun QuoteCardDetailDialog(
    state: AppState,
    card: QuoteCard,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.widthIn(max = 520.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                SavedQuoteCardImage(
                    state = state,
                    card = card,
                    modifier = Modifier.fillMaxWidth().height(320.dp),
                )
                Text(
                    card.text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                val signature = com.reader.app.desktop.DesktopQuoteCardRenderer
                    .signatureText(card.author, card.book)
                if (signature.isNotBlank()) {
                    Text(
                        signature,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onShare) { Text("Поделиться") }
                    TextButton(onClick = onEdit) { Text("Изменить") }
                    TextButton(onClick = onDelete) { Text("Удалить") }
                    TextButton(onClick = onDismiss) { Text("Закрыть") }
                }
            }
        }
    }
}

@Composable
private fun NotesGroupHeader(title: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            pluralRu(count, "заметка", "заметки", "заметок"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NoteCard(
    text: String,
    meta: String,
    colors: List<QuoteColor>,
    colorsNames: Map<QuoteColor, String>,
    comment: String = "",
    onClick: () -> Unit,
    actions: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            if (colors.isNotEmpty()) {
                Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    colors.forEach { color ->
                        Box(Modifier.size(9.dp).background(quoteColorValue(color), RoundedCornerShape(5.dp)))
                    }
                    Text(
                        colors.mapNotNull { colorsNames[it] }.joinToString(", "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(text, maxLines = 6, overflow = TextOverflow.Ellipsis)
            if (comment.isNotBlank()) {
                Text(
                    comment,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        actions()
    }
}

@Composable
private fun NoteMenu(
    onCopy: () -> Unit,
    onJump: (() -> Unit)?,
    onDelete: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onPhotoQuote: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Outlined.MoreVert, contentDescription = "Действия")
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            if (onJump != null) {
                DropdownMenuItem(
                    text = { Text("Перейти") },
                    leadingIcon = { Icon(Icons.Outlined.MenuBook, null) },
                    onClick = { expanded = false; onJump() },
                )
            }
            DropdownMenuItem(
                text = { Text("Копировать") },
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                onClick = { expanded = false; onCopy() },
            )
            if (onShare != null) {
                DropdownMenuItem(
                    text = { Text("Поделиться…") },
                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                    onClick = { expanded = false; onShare() },
                )
            }
            if (onPhotoQuote != null) {
                DropdownMenuItem(
                    text = { Text("Фотоцитата") },
                    leadingIcon = { Icon(Icons.Outlined.Image, null) },
                    onClick = { expanded = false; onPhotoQuote() },
                )
            }
            if (onEdit != null) {
                DropdownMenuItem(
                    text = { Text("Изменить") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                    onClick = { expanded = false; onEdit() },
                )
            }
            DropdownMenuItem(
                text = { Text("Удалить") },
                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                onClick = { expanded = false; onDelete() },
            )
        }
    }
}

@Composable
private fun QuoteEditDialog(
    quote: Quote,
    colorNames: Map<QuoteColor, String>,
    onSave: (String, List<QuoteColor>, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(quote.id) { mutableStateOf(quote.text) }
    var comment by remember(quote.id) { mutableStateOf(quote.comment) }
    var picked by remember(quote.id) { mutableStateOf(quote.displayColors.firstOrNull() ?: QuoteColor.Default) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Изменить цитату") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Текст цитаты") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Комментарий") },
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                QuoteColor.entries.forEach { color ->
                    FilterChip(
                        selected = picked == color,
                        onClick = { picked = color },
                        label = { Text(colorNames[color] ?: color.name) },
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(12.dp)
                                    .background(quoteColorValue(color), CircleShape),
                            )
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    onSave(
                        text.trim(),
                        listOf(picked),
                        comment.trim(),
                    )
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

fun quoteColorNames(state: AppState): Map<QuoteColor, String> =
    QuoteColor.entries.associateWith { color ->
        state.settings.reader.quoteColorNames[color]?.takeIf { it.isNotBlank() } ?: when (color) {
            QuoteColor.Default -> "Обычная"
            QuoteColor.Yellow -> "Жёлтая"
            QuoteColor.Green -> "Зелёная"
            QuoteColor.Blue -> "Синяя"
            QuoteColor.Pink -> "Розовая"
        }
    }

fun quoteColorValue(color: QuoteColor) = when (color) {
    QuoteColor.Default -> androidx.compose.ui.graphics.Color(0xFF9E9E9E)
    QuoteColor.Yellow -> androidx.compose.ui.graphics.Color(0xFFF2C14E)
    QuoteColor.Green -> androidx.compose.ui.graphics.Color(0xFF7DB48A)
    QuoteColor.Blue -> androidx.compose.ui.graphics.Color(0xFF7FA7D9)
    QuoteColor.Pink -> androidx.compose.ui.graphics.Color(0xFFD98FB0)
}
