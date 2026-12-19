package com.reader.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.Book
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenBook: (String) -> Unit,
    onOpenBookAt: (String, BookPosition) -> Unit = { _, _ -> },
    onOpenOpds: () -> Unit = {},
    viewModel: LibraryViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.import(uris)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var bookToDelete by remember { mutableStateOf<Book?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.library),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.settings),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                )
                TabRow(selectedTabIndex = tab) {
                    val quoteCount = state.quotes.values.sumOf { it.size }
                    val bookmarkCount = state.bookmarks.values.sumOf { it.size }
                    listOf(
                        stringResource(R.string.library_tab_books),
                        "${stringResource(R.string.quotes)} ($quoteCount)",
                        "${stringResource(R.string.bookmarks)} ($bookmarkCount)",
                    ).forEachIndexed { index, label ->
                        Tab(
                            selected = tab == index,
                            onClick = { tab = index },
                            text = { Text(label) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (tab == 0) {
                Box {
                    FloatingActionButton(
                        onClick = { addMenu = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_book))
                    }
                    DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_local)) },
                            leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                            onClick = {
                                addMenu = false
                                launcher.launch(arrayOf("*/*"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_from_source)) },
                            leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null) },
                            onClick = {
                                addMenu = false
                                onOpenOpds()
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            when (tab) {
                0 -> BooksTab(
                    state = state,
                    viewModel = viewModel,
                    onOpenBook = onOpenBook,
                    onDelete = { bookToDelete = it },
                )

                1 -> QuotesTab(
                    quotes = state.quotes,
                    books = state.books,
                    colorNames = settings.quoteColorNames,
                    coverFile = viewModel::coverFile,
                    onOpen = { book, position -> onOpenBookAt(book.id, position) },
                    onDelete = viewModel::deleteQuote,
                )

                else -> BookmarksTab(
                    bookmarks = state.bookmarks,
                    books = state.books,
                    coverFile = viewModel::coverFile,
                    onOpen = { book, position -> onOpenBookAt(book.id, position) },
                    onDelete = viewModel::deleteBookmark,
                )
            }
        }
    }

    bookToDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { bookToDelete = null },
            title = { Text("Удалить книгу?") },
            text = { Text("«${book.title}» будет удалена из библиотеки. Цитаты и прогресс останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(book)
                    bookToDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { bookToDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showSettings) {
        SettingsSheet(
            settings,
            viewModel,
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun BooksTab(
    state: LibraryUiState,
    viewModel: LibraryViewModel,
    onOpenBook: (String) -> Unit,
    onDelete: (Book) -> Unit,
) {
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        state.books.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyLibrary()
        }

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.books, key = { it.id }) { book ->
                BookRow(
                    book = book,
                    coverFile = viewModel.coverFile(book),
                    progress = state.progress[book.id],
                    onClick = { onOpenBook(book.id) },
                    onDelete = { onDelete(book) },
                )
            }
        }
    }
}

private enum class QuotesSort(@StringRes val labelRes: Int) {
    Date(R.string.sort_by_date),
    Book(R.string.sort_by_book),
}

private data class QuoteGroup(
    val bookId: String,
    val book: Book?,
    val quotes: List<Quote>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuotesTab(
    quotes: Map<String, List<Quote>>,
    books: List<Book>,
    colorNames: Map<QuoteColor, String>,
    coverFile: (Book) -> File?,
    onOpen: (Book, BookPosition) -> Unit,
    onDelete: (String, String) -> Unit,
) {
    val byId = remember(books) { books.associateBy { it.id } }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<Pair<String, Quote>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(QuotesSort.Date) }
    var sortMenu by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val deletedBookLabel = stringResource(R.string.deleted_book)

    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocus.requestFocus()
    }

    val groups = remember(quotes, byId, query, sort, deletedBookLabel) {
        val needle = query.trim()
        quotes.entries
            .mapNotNull { (bookId, list) ->
                val book = byId[bookId]
                val matched = if (needle.isEmpty()) {
                    list
                } else {
                    list.filter { it.text.contains(needle, ignoreCase = true) }
                }
                if (matched.isEmpty()) return@mapNotNull null
                val ordered = when (sort) {
                    QuotesSort.Date -> matched.sortedWith(
                        compareByDescending<Quote> { it.createdAt }
                            .thenBy { it.position.chapterIndex }
                            .thenBy { it.position.paragraphIndex },
                    )

                    QuotesSort.Book -> matched.sortedWith(
                        compareBy({ it.position.chapterIndex }, { it.position.paragraphIndex }),
                    )
                }
                QuoteGroup(bookId, book, ordered)
            }
            .sortedWith { a, b ->
                when (sort) {
                    QuotesSort.Date -> {
                        val left = a.quotes.maxOfOrNull { it.createdAt } ?: 0L
                        val right = b.quotes.maxOfOrNull { it.createdAt } ?: 0L
                        if (left != right) right.compareTo(left) else compareBookTitles(a, b, deletedBookLabel)
                    }

                    QuotesSort.Book -> compareBookTitles(a, b, deletedBookLabel)
                }
            }
    }

    if (quotes.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyNotes(stringResource(R.string.no_quotes))
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (searchOpen) 16.dp else 0.dp, top = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(searchFocus),
                    placeholder = { Text(stringResource(R.string.quote_search_hint)) },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                query = ""
                                searchOpen = false
                            },
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.search_clear),
                            )
                        }
                    },
                    singleLine = true,
                )
            } else {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { searchOpen = true }) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(
                        Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(R.string.sort),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    QuotesSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            leadingIcon = {
                                if (sort == option) Icon(Icons.Filled.Check, contentDescription = null)
                            },
                            onClick = {
                                sort = option
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        }

        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyNotes(stringResource(R.string.search_nothing_found))
            }
        } else {
            LazyColumn(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                groups.forEach { group ->
                    val bookId = group.bookId
                    val book = group.book
                    val list = group.quotes
                    item(key = "head-$bookId") {
                        GroupHeader(
                            book = book,
                            coverFile = book?.let(coverFile),
                            storedTitle = list.firstOrNull()?.bookTitle,
                            countLabel = pluralStringResource(R.plurals.quote_count, list.size, list.size),
                        )
                    }
                    items(list, key = { "$bookId-${it.id}" }) { quote ->
                        ListItem(
                            headlineContent = {
                                Text(quote.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                val labels = quote.displayColors.map { it.label(colorNames) }
                                val position = stringResource(
                                    R.string.quote_position,
                                    quote.position.chapterIndex + 1,
                                    quote.position.paragraphIndex + 1,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    quote.displayColors.forEach { color ->
                                        Box(
                                            Modifier
                                                .padding(end = 4.dp)
                                                .size(8.dp)
                                                .background(color.uiColor(), RoundedCornerShape(50)),
                                        )
                                    }
                                    Text((labels + position).joinToString(" · "))
                                }
                            },
                            leadingContent = {
                                Icon(
                                    Icons.Filled.FormatQuote,
                                    contentDescription = null,
                                    tint = quote.displayColors.first().uiColor(),
                                )
                            },
                            trailingContent = {
                                var menuOpen by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(
                                            Icons.Filled.MoreVert,
                                            contentDescription = stringResource(R.string.more),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.copy)) },
                                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                            onClick = {
                                                menuOpen = false
                                                clipboard.setText(AnnotatedString(quote.text))
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.share)) },
                                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                            onClick = {
                                                menuOpen = false
                                                shareText(context, quote.text)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.delete)) },
                                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                            onClick = {
                                                menuOpen = false
                                                pendingDelete = bookId to quote
                                            },
                                        )
                                    }
                                }
                            },
                            modifier = if (book != null) {
                                Modifier.clickable { onOpen(book, quote.position) }
                            } else {
                                Modifier
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    pendingDelete?.let { (bookId, quote) ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_quote_confirm)) },
            text = { Text(quote.text, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(bookId, quote.id)
                        pendingDelete = null
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private fun compareBookTitles(a: QuoteGroup, b: QuoteGroup, deletedBookLabel: String): Int =
    displayBookTitle(a, deletedBookLabel).lowercase()
        .compareTo(displayBookTitle(b, deletedBookLabel).lowercase())

private fun displayBookTitle(group: QuoteGroup, deletedBookLabel: String): String =
    group.book?.title
        ?: group.quotes.firstOrNull()?.bookTitle?.takeIf { it.isNotBlank() }
        ?: deletedBookLabel

@Composable
private fun BookmarksTab(
    bookmarks: Map<String, List<Bookmark>>,
    books: List<Book>,
    coverFile: (Book) -> File?,
    onOpen: (Book, BookPosition) -> Unit,
    onDelete: (String, String) -> Unit,
) {
    val byId = remember(books) { books.associateBy { it.id } }
    var pendingDelete by remember { mutableStateOf<Pair<String, Bookmark>?>(null) }
    val groups = remember(bookmarks, byId) {
        bookmarks.entries
            .map { (bookId, list) ->
                Triple(
                    bookId,
                    byId[bookId],
                    list.sortedWith(compareBy({ it.position.chapterIndex }, { it.position.paragraphIndex })),
                )
            }
            .sortedWith(
                compareByDescending<Triple<String, Book?, List<Bookmark>>> { it.second != null }
                    .thenBy { it.second?.title ?: it.third.firstOrNull()?.bookTitle.orEmpty() },
            )
    }

    if (groups.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyNotes(stringResource(R.string.no_bookmarks))
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        groups.forEach { (bookId, book, list) ->
            item(key = "head-$bookId") {
                GroupHeader(
                    book = book,
                    coverFile = book?.let(coverFile),
                    storedTitle = list.firstOrNull()?.bookTitle,
                    countLabel = pluralStringResource(R.plurals.bookmark_count, list.size, list.size),
                )
            }
            items(list, key = { "$bookId-${it.id}" }) { bookmark ->
                ListItem(
                    headlineContent = {
                        Text(
                            bookmark.preview.ifBlank { stringResource(R.string.empty_preview) },
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    supportingContent = {
                        Text(
                            stringResource(
                                R.string.quote_position,
                                bookmark.position.chapterIndex + 1,
                                bookmark.position.paragraphIndex + 1,
                            ),
                        )
                    },
                    leadingContent = {
                        Icon(
                            Icons.Filled.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingContent = {
                        IconButton(onClick = { pendingDelete = bookId to bookmark }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    },
                    modifier = if (book != null) {
                        Modifier.clickable { onOpen(book, bookmark.position) }
                    } else {
                        Modifier
                    },
                )
                HorizontalDivider()
            }
        }
    }

    pendingDelete?.let { (bookId, bookmark) ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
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
                        onDelete(bookId, bookmark.id)
                        pendingDelete = null
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** Заголовок группы заметок одной книги. */
@Composable
private fun GroupHeader(
    book: Book?,
    coverFile: File?,
    storedTitle: String?,
    countLabel: String,
) {
    ListItem(
        leadingContent = if (book != null) {
            {
                BookCover(
                    book = book,
                    coverFile = coverFile,
                    width = 28.dp,
                    height = 38.dp,
                    compact = true,
                )
            }
        } else {
            null
        },
        headlineContent = {
            Text(
                book?.title
                    ?: storedTitle?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.deleted_book),
                style = MaterialTheme.typography.titleSmall,
            )
        },
        supportingContent = {
            Text(
                if (book == null) "$countLabel · ${stringResource(R.string.deleted_book)}" else countLabel,
            )
        },
    )
}

@Composable
private fun BookRow(
    book: Book,
    coverFile: File?,
    progress: Float?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCover(book, coverFile)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                book.author?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    book.format.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                progress?.takeIf { it > 0f }?.let { value ->
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = { value },
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp),
                        )
                        Text(
                            " ${formatPercent(value)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
            }
        }
    }
}

@Composable
private fun BookCover(
    book: Book,
    coverFile: File?,
    width: Dp = 48.dp,
    height: Dp = 64.dp,
    compact: Boolean = false,
) {
    val cover by produceState<ImageBitmap?>(initialValue = null, coverFile?.path, compact) {
        value = coverFile?.let {
            withContext(Dispatchers.IO) { decodeImage(it, if (compact) 128 else 256) }
        }
    }
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(6.dp))
            .background(
                Brush.linearGradient(
                    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = cover
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                book.title.firstOrNull()?.uppercase() ?: "?",
                color = MaterialTheme.colorScheme.onPrimary,
                style = if (compact) {
                    MaterialTheme.typography.labelMedium
                } else {
                    MaterialTheme.typography.titleMedium
                },
            )
        }
    }
}

@Composable
private fun EmptyLibrary(modifier: Modifier = Modifier) {
    Column(
        modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("📚", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text("Библиотека пуста", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Нажмите +, чтобы добавить книги (TXT, EPUB, FB2, FB2.ZIP, HTML, MOBI, AZW3)",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
