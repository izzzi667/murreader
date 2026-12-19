package com.reader.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.Book
import com.reader.app.data.BookFormat
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.LibraryViewMode
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Цвета книжных корешков: тёплая библиотечная палитра, не зависящая от темы. */
private val SpinePalette = listOf(
    Color(0xFF7A5A3A),
    Color(0xFF5B6B4A),
    Color(0xFF6B4A5A),
    Color(0xFF3F5A6B),
    Color(0xFF8B5E34),
    Color(0xFF4F5A3A),
    Color(0xFF5A4A6B),
    Color(0xFF7B4A3A),
)

private fun bookColorIndex(book: Book): Int =
    (book.id + book.title).hashCode() and 0x7fffffff

private fun bookBaseColor(book: Book): Color =
    SpinePalette[bookColorIndex(book) % SpinePalette.size]

private const val READING_MIN = 0.001f
private const val READ_MIN = 0.999f

private fun Int.shortBadge(): String = if (this > 99) "99+" else toString()

/** Подразделы библиотеки по состоянию чтения книги. */
private enum class BooksFilter(@StringRes val labelRes: Int) {
    All(R.string.library_filter_all),
    Reading(R.string.library_filter_reading),
    Read(R.string.library_filter_read),
    Unread(R.string.library_filter_unread),
}

@StringRes
private fun BooksFilter.titleRes(): Int = when (this) {
    BooksFilter.All -> R.string.library_all_books
    else -> labelRes
}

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
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var bookToDelete by remember { mutableStateOf<Book?>(null) }
    var actionBook by remember { mutableStateOf<Book?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var bookFilter by rememberSaveable { mutableStateOf(BooksFilter.All) }
    var showSettings by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    val quoteCount = state.quotes.values.sumOf { it.size }
    val bookmarkCount = state.bookmarks.values.sumOf { it.size }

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
                        Column {
                            Text(
                                stringResource(R.string.library_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                if (state.books.isEmpty()) {
                                    stringResource(R.string.library_subtitle)
                                } else {
                                    stringResource(R.string.library_books_total, state.books.size)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                )
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                        )
                    },
                    label = { Text(stringResource(R.string.library_tab_books)) },
                    colors = itemColors,
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (quoteCount > 0) {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ) { Text(quoteCount.shortBadge()) }
                                }
                            },
                        ) {
                            Icon(Icons.Filled.FormatQuote, contentDescription = null)
                        }
                    },
                    label = { Text(stringResource(R.string.quotes)) },
                    colors = itemColors,
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (bookmarkCount > 0) {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ) { Text(bookmarkCount.shortBadge()) }
                                }
                            },
                        ) {
                            Icon(Icons.Filled.Bookmark, contentDescription = null)
                        }
                    },
                    label = { Text(stringResource(R.string.bookmarks)) },
                    colors = itemColors,
                )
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
                    viewMode = settings.libraryViewMode,
                    viewModel = viewModel,
                    filter = bookFilter,
                    onFilterChange = { bookFilter = it },
                    onOpenBook = onOpenBook,
                    onBookMenu = { actionBook = it },
                    onViewModeChange = viewModel::setLibraryViewMode,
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
            title = { Text(stringResource(R.string.delete_book_title)) },
            text = { Text(stringResource(R.string.delete_book_confirm, book.title)) },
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

    actionBook?.let { book ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isRead = (state.progress[book.id] ?: 0f) >= READ_MIN
        ModalBottomSheet(
            onDismissRequest = { actionBook = null },
            sheetState = sheetState,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
                book.author?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
                BookMenuItem(
                    icon = if (isRead) Icons.Filled.Close else Icons.Filled.Check,
                    text = stringResource(
                        if (isRead) R.string.mark_as_unread else R.string.mark_as_read,
                    ),
                    onClick = {
                        viewModel.setBookRead(book, !isRead)
                        actionBook = null
                    },
                )
                BookMenuItem(
                    icon = Icons.Filled.Share,
                    text = stringResource(R.string.share),
                    onClick = {
                        actionBook = null
                        shareBook(context, book, viewModel.bookFile(book))
                    },
                )
                BookMenuItem(
                    icon = Icons.Filled.Delete,
                    text = stringResource(R.string.delete),
                    onClick = {
                        actionBook = null
                        bookToDelete = book
                    },
                )
            }
        }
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
private fun BookMenuItem(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun shareBook(context: Context, book: Book, file: File) {
    if (!file.exists()) return
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = when (book.format) {
                BookFormat.EPUB -> "application/epub+zip"
                BookFormat.FB2 -> "application/x-fictionbook+xml"
                BookFormat.FB2_ZIP -> "application/fb2+zip"
                BookFormat.TXT -> "text/plain"
                BookFormat.HTML -> "text/html"
                BookFormat.MOBI -> "application/x-mobipocket-ebook"
                BookFormat.AZW3 -> "application/vnd.amazon.ebook"
            }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, book.title)
            clipData = ClipData.newUri(context.contentResolver, book.title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }
}

// ---------- Книги: список, обложки и книжная полка ----------

@Composable
private fun BooksTab(
    state: LibraryUiState,
    viewMode: LibraryViewMode,
    viewModel: LibraryViewModel,
    filter: BooksFilter,
    onFilterChange: (BooksFilter) -> Unit,
    onOpenBook: (String) -> Unit,
    onBookMenu: (Book) -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
) {
    val inProgress = remember(state.books, state.progress) {
        state.books.filter { book ->
            val percent = state.progress[book.id] ?: 0f
            percent > READING_MIN && percent < READ_MIN
        }.sortedByDescending { state.progress[it.id] ?: 0f }
    }
    val visibleBooks = remember(state.books, state.progress, filter) {
        when (filter) {
            BooksFilter.All -> state.books
            BooksFilter.Reading -> state.books
                .filter { (state.progress[it.id] ?: 0f) > READING_MIN &&
                    (state.progress[it.id] ?: 0f) < READ_MIN }
                .sortedByDescending { state.progress[it.id] ?: 0f }

            BooksFilter.Read -> state.books.filter { (state.progress[it.id] ?: 0f) >= READ_MIN }
            BooksFilter.Unread -> state.books.filter { (state.progress[it.id] ?: 0f) <= READING_MIN }
        }
    }
    // Лента «Продолжить чтение» нужна только в общем разделе, чтобы не дублировать
    // список при выбранном подразделе «Читаю».
    val continueBooks = if (filter == BooksFilter.All) inProgress else emptyList()

    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        state.books.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyLibrary()
        }

        else -> Column(Modifier.fillMaxSize()) {
            BooksFilterTabs(filter, onFilterChange)
            val sectionTitle = if (continueBooks.isNotEmpty()) {
                stringResource(R.string.continue_reading)
            } else {
                stringResource(filter.titleRes())
            }
            Box(Modifier.weight(1f)) {
                when (viewMode) {
                    LibraryViewMode.List -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            top = 6.dp,
                            end = 16.dp,
                            bottom = 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "section") {
                            BooksTopRow(sectionTitle, viewMode, onViewModeChange)
                        }
                        if (continueBooks.isNotEmpty()) {
                            item(key = "continue") {
                                ContinueReadingSection(
                                    books = continueBooks,
                                    progress = state.progress,
                                    coverFile = viewModel::coverFile,
                                    onOpenBook = onOpenBook,
                                    onBookMenu = onBookMenu,
                                )
                            }
                        }
                        if (visibleBooks.isEmpty()) {
                            item(key = "empty") { EmptyBooksSection() }
                        } else {
                            items(visibleBooks, key = { it.id }) { book ->
                                BookRow(
                                    book = book,
                                    coverFile = viewModel.coverFile(book),
                                    progress = state.progress[book.id],
                                    onClick = { onOpenBook(book.id) },
                                    onMenu = { onBookMenu(book) },
                                )
                            }
                        }
                    }

                    LibraryViewMode.Grid -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 132.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            top = 6.dp,
                            end = 16.dp,
                            bottom = 96.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        item(key = "section", span = { GridItemSpan(maxLineSpan) }) {
                            BooksTopRow(sectionTitle, viewMode, onViewModeChange)
                        }
                        if (continueBooks.isNotEmpty()) {
                            item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                                ContinueReadingSection(
                                    books = continueBooks,
                                    progress = state.progress,
                                    coverFile = viewModel::coverFile,
                                    onOpenBook = onOpenBook,
                                    onBookMenu = onBookMenu,
                                )
                            }
                        }
                        if (visibleBooks.isEmpty()) {
                            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                EmptyBooksSection()
                            }
                        } else {
                            items(visibleBooks, key = { it.id }) { book ->
                                GridBookCard(
                                    book = book,
                                    coverFile = viewModel.coverFile(book),
                                    progress = state.progress[book.id],
                                    onClick = { onOpenBook(book.id) },
                                    onMenu = { onBookMenu(book) },
                                )
                            }
                        }
                    }

                    LibraryViewMode.Shelf -> ShelfBooks(
                        books = visibleBooks,
                        inProgress = continueBooks,
                        progress = state.progress,
                        coverFile = viewModel::coverFile,
                        sectionTitle = sectionTitle,
                        viewMode = viewMode,
                        onViewModeChange = onViewModeChange,
                        onOpenBook = onOpenBook,
                        onBookMenu = onBookMenu,
                    )
                }
            }
        }
    }
}

@Composable
private fun BooksFilterTabs(
    filter: BooksFilter,
    onFilterChange: (BooksFilter) -> Unit,
) {
    TabRow(
        selectedTabIndex = filter.ordinal,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
    ) {
        BooksFilter.entries.forEach { option ->
            Tab(
                selected = filter == option,
                onClick = { onFilterChange(option) },
                text = {
                    Text(
                        stringResource(option.labelRes),
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

@Composable
private fun EmptyBooksSection() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.library_filter_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BooksTopRow(
    title: String,
    viewMode: LibraryViewMode,
    onViewModeChange: (LibraryViewMode) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(18.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            LibraryViewMode.entries.forEach { mode ->
                val selected = viewMode == mode
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else Color.Transparent,
                        )
                        .clickable { onViewModeChange(mode) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (mode) {
                            LibraryViewMode.List -> Icons.AutoMirrored.Filled.ViewList
                            LibraryViewMode.Grid -> Icons.Filled.GridView
                            LibraryViewMode.Shelf -> Icons.Filled.ViewWeek
                        },
                        contentDescription = stringResource(mode.labelRes()),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@StringRes
private fun LibraryViewMode.labelRes(): Int = when (this) {
    LibraryViewMode.List -> R.string.library_view_list
    LibraryViewMode.Grid -> R.string.library_view_grid
    LibraryViewMode.Shelf -> R.string.library_view_shelf
}

@Composable
private fun ContinueReadingSection(
    books: List<Book>,
    progress: Map<String, Float>,
    coverFile: (Book) -> File?,
    onOpenBook: (String) -> Unit,
    onBookMenu: (Book) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(books, key = { it.id }) { book ->
            ContinueBookCard(
                book = book,
                coverFile = coverFile(book),
                progress = progress[book.id] ?: 0f,
                onClick = { onOpenBook(book.id) },
                onLongPress = { onBookMenu(book) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueBookCard(
    book: Book,
    coverFile: File?,
    progress: Float,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .width(236.dp)
            .height(110.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                book = book,
                coverFile = coverFile,
                modifier = Modifier.size(width = 50.dp, height = 68.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                book.author?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp),
                    )
                    Text(
                        " ${formatPercent(progress)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridBookCard(
    book: Book,
    coverFile: File?,
    progress: Float?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onMenu),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f),
        ) {
            CoverArt(
                book = book,
                coverFile = coverFile,
                decodeSize = 360,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxSize(),
            )
            progress?.takeIf { it > 0f }?.let { value ->
                LinearProgressIndicator(
                    progress = { value.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(5.dp)
                        .padding(horizontal = 0.dp),
                    trackColor = Color.Black.copy(alpha = 0.35f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        book.author?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildString {
                    append(book.format.name)
                    progress?.takeIf { it > 0f }?.let { append(" · ${formatPercent(it)}") }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = onMenu,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ShelfBooks(
    books: List<Book>,
    inProgress: List<Book>,
    progress: Map<String, Float>,
    coverFile: (Book) -> File?,
    sectionTitle: String,
    viewMode: LibraryViewMode,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onOpenBook: (String) -> Unit,
    onBookMenu: (Book) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val horizontalPadding = 32.dp
        val gap = 4.dp
        val minSpine = 40.dp
        val usable = (maxWidth - horizontalPadding).coerceAtLeast(120.dp)
        val columns = ((usable + gap) / (minSpine + gap)).toInt().coerceAtLeast(3)
        val spineWidth = (usable - gap * (columns - 1).toFloat()) / columns.toFloat()
        val rows = remember(books, columns) { books.chunked(columns) }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "section") {
                BooksTopRow(sectionTitle, viewMode, onViewModeChange)
            }
            item(key = "shelf-hint") {
                Text(
                    stringResource(R.string.library_shelf_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (inProgress.isNotEmpty()) {
                item(key = "continue") {
                    ContinueReadingSection(
                        books = inProgress,
                        progress = progress,
                        coverFile = coverFile,
                        onOpenBook = onOpenBook,
                        onBookMenu = onBookMenu,
                    )
                }
            }
            if (books.isEmpty()) {
                item(key = "empty") { EmptyBooksSection() }
            } else {
                itemsIndexed(
                    rows,
                    key = { index, row -> "shelf-$index-${row.firstOrNull()?.id.orEmpty()}" },
                ) { _, row ->
                    Column {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            row.forEach { book ->
                                BookSpine(
                                    book = book,
                                    width = spineWidth,
                                    onClick = { onOpenBook(book.id) },
                                    onMenu = { onBookMenu(book) },
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.outlineVariant,
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookSpine(
    book: Book,
    width: Dp,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val hash = remember(book.id, book.title) { bookColorIndex(book) }
    val title = book.title.ifBlank { stringResource(R.string.opds_untitled) }
    val compactTitle = title.length > 34
    val charWidth = if (compactTitle) 6.2f else 7.2f
    val neededHeight = (title.length * charWidth + 34f).dp
    val height = maxOf((112 + hash % 44).dp, neededHeight).coerceAtMost(360.dp)
    val base = SpinePalette[hash % SpinePalette.size]
    val textColor = Color(0xFFFFF4E0)
    Box(
        Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
            .clipToBounds()
            .background(
                Brush.verticalGradient(
                    listOf(
                        lerp(base, Color.White, 0.10f),
                        base,
                        lerp(base, Color.Black, 0.18f),
                    ),
                ),
            )
            .combinedClickable(onClick = onClick, onLongClick = onMenu),
    ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(9.dp)
                .background(Color.White.copy(alpha = 0.16f)),
        )
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.22f)),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(4.dp)
                .background(Color.Black.copy(alpha = 0.20f)),
        )
        Text(
            text = title,
            color = textColor,
            style = if (compactTitle) {
                MaterialTheme.typography.labelSmall
            } else {
                MaterialTheme.typography.labelMedium
            },
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .rotate(-90f)
                .requiredWidth((height - 30.dp).coerceAtLeast(40.dp)),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookRow(
    book: Book,
    coverFile: File?,
    progress: Float?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onMenu),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                book = book,
                coverFile = coverFile,
                modifier = Modifier.size(width = 52.dp, height = 70.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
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
                            progress = { value.coerceIn(0f, 1f) },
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
            IconButton(onClick = onMenu) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
            }
        }
    }
}

// ---------- Заметки: цитаты ----------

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
    var colorFilterName by rememberSaveable { mutableStateOf("") }
    val colorFilter = QuoteColor.entries.firstOrNull { it.name == colorFilterName }
    val searchFocus = remember { FocusRequester() }
    val deletedBookLabel = stringResource(R.string.deleted_book)

    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocus.requestFocus()
    }

    val allQuotes = remember(quotes) { quotes.values.flatten() }
    val availableColors = remember(allQuotes) {
        QuoteColor.entries.filter { color -> allQuotes.any { color in it.displayColors } }
    }

    LaunchedEffect(availableColors, colorFilter) {
        if (colorFilter != null && colorFilter !in availableColors) colorFilterName = ""
    }

    val groups = remember(quotes, byId, query, sort, colorFilter, deletedBookLabel) {
        val needle = query.trim()
        quotes.entries
            .mapNotNull { (bookId, list) ->
                val book = byId[bookId]
                val matched = list.filter { quote ->
                    val matchesQuery = needle.isEmpty() || quote.text.contains(needle, ignoreCase = true)
                    val matchesColor = colorFilter == null || colorFilter in quote.displayColors
                    matchesQuery && matchesColor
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
    val visibleCount = groups.sumOf { it.quotes.size }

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
                .padding(start = if (searchOpen) 16.dp else 20.dp, top = 4.dp, end = 8.dp),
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
                    shape = RoundedCornerShape(14.dp),
                )
            } else {
                Text(
                    pluralStringResource(R.plurals.quote_count, visibleCount, visibleCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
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

        if (availableColors.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
            ) {
                item {
                    FilterChip(
                        selected = colorFilter == null,
                        onClick = { colorFilterName = "" },
                        label = { Text(stringResource(R.string.quotes_filter_all)) },
                    )
                }
                items(availableColors, key = { it.name }) { color ->
                    FilterChip(
                        selected = colorFilter == color,
                        onClick = {
                            colorFilterName = if (colorFilter == color) "" else color.name
                        },
                        label = { Text(color.label(colorNames)) },
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(color.uiColor()),
                            )
                        },
                    )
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
                        QuoteCard(
                            quote = quote,
                            colorNames = colorNames,
                            bookAvailable = book != null,
                            onOpen = { book?.let { onOpen(it, quote.position) } },
                            onCopy = { clipboard.setText(AnnotatedString(quote.text)) },
                            onShare = { shareText(context, quote.text) },
                            onDelete = { pendingDelete = bookId to quote },
                        )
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

@Composable
private fun QuoteCard(
    quote: Quote,
    colorNames: Map<QuoteColor, String>,
    bookAvailable: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = quote.displayColors.first().uiColor()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .then(
                if (bookAvailable) Modifier.clickable(onClick = onOpen) else Modifier,
            ),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, end = 6.dp, bottom = 12.dp)) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(18.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "«${quote.text}»",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    quote.displayColors.forEach { color ->
                        Box(
                            Modifier
                                .padding(end = 4.dp)
                                .size(8.dp)
                                .background(color.uiColor(), RoundedCornerShape(50)),
                        )
                    }
                    val labels = quote.displayColors.map { it.label(colorNames) }
                    val position = stringResource(
                        R.string.quote_position,
                        quote.position.chapterIndex + 1,
                        quote.position.paragraphIndex + 1,
                    )
                    val date = formatNoteDate(quote.createdAt)
                    val details = buildList {
                        addAll(labels)
                        add(position)
                        date?.let { add(it) }
                    }.joinToString(" · ")
                    Text(
                        details,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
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
                    if (bookAvailable) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.quote_open_book)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpen()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.copy)) },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onCopy()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.share)) },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

private fun compareBookTitles(a: QuoteGroup, b: QuoteGroup, deletedBookLabel: String): Int =
    displayBookTitle(a, deletedBookLabel).lowercase()
        .compareTo(displayBookTitle(b, deletedBookLabel).lowercase())

private fun displayBookTitle(group: QuoteGroup, deletedBookLabel: String): String =
    group.book?.title
        ?: group.quotes.firstOrNull()?.bookTitle?.takeIf { it.isNotBlank() }
        ?: deletedBookLabel

// ---------- Заметки: закладки ----------

private enum class BookmarksSort(@StringRes val labelRes: Int) {
    Date(R.string.sort_by_date),
    Book(R.string.sort_by_book),
}

private data class BookmarkGroup(
    val bookId: String,
    val book: Book?,
    val bookmarks: List<Bookmark>,
)

@Composable
private fun BookmarksTab(
    bookmarks: Map<String, List<Bookmark>>,
    books: List<Book>,
    coverFile: (Book) -> File?,
    onOpen: (Book, BookPosition) -> Unit,
    onDelete: (String, String) -> Unit,
) {
    val byId = remember(books) { books.associateBy { it.id } }
    val clipboard = LocalClipboardManager.current
    var pendingDelete by remember { mutableStateOf<Pair<String, Bookmark>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(BookmarksSort.Date) }
    var sortMenu by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val deletedBookLabel = stringResource(R.string.deleted_book)

    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocus.requestFocus()
    }

    val groups = remember(bookmarks, byId, query, sort, deletedBookLabel) {
        val needle = query.trim()
        bookmarks.entries
            .mapNotNull { (bookId, list) ->
                val book = byId[bookId]
                val matched = if (needle.isEmpty()) {
                    list
                } else {
                    list.filter { it.preview.contains(needle, ignoreCase = true) }
                }
                if (matched.isEmpty()) return@mapNotNull null
                val ordered = when (sort) {
                    BookmarksSort.Date -> matched.sortedWith(
                        compareByDescending<Bookmark> { it.createdAt }
                            .thenBy { it.position.chapterIndex }
                            .thenBy { it.position.paragraphIndex },
                    )

                    BookmarksSort.Book -> matched.sortedWith(
                        compareBy({ it.position.chapterIndex }, { it.position.paragraphIndex }),
                    )
                }
                BookmarkGroup(bookId, book, ordered)
            }
            .sortedWith { a, b ->
                when (sort) {
                    BookmarksSort.Date -> {
                        val left = a.bookmarks.maxOfOrNull { it.createdAt } ?: 0L
                        val right = b.bookmarks.maxOfOrNull { it.createdAt } ?: 0L
                        if (left != right) right.compareTo(left) else compareBookmarkGroups(a, b, deletedBookLabel)
                    }

                    BookmarksSort.Book -> compareBookmarkGroups(a, b, deletedBookLabel)
                }
            }
    }
    val visibleCount = groups.sumOf { it.bookmarks.size }

    if (bookmarks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyNotes(stringResource(R.string.no_bookmarks))
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (searchOpen) 16.dp else 20.dp, top = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(searchFocus),
                    placeholder = { Text(stringResource(R.string.bookmark_search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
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
                    shape = RoundedCornerShape(14.dp),
                )
            } else {
                Text(
                    pluralStringResource(R.plurals.bookmark_count, visibleCount, visibleCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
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
                    BookmarksSort.entries.forEach { option ->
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
                    val list = group.bookmarks
                    item(key = "head-$bookId") {
                        GroupHeader(
                            book = book,
                            coverFile = book?.let(coverFile),
                            storedTitle = list.firstOrNull()?.bookTitle,
                            countLabel = pluralStringResource(R.plurals.bookmark_count, list.size, list.size),
                        )
                    }
                    items(list, key = { "$bookId-${it.id}" }) { bookmark ->
                        BookmarkCard(
                            bookmark = bookmark,
                            bookAvailable = book != null,
                            onOpen = { book?.let { onOpen(it, bookmark.position) } },
                            onCopy = {
                                clipboard.setText(
                                    AnnotatedString(bookmark.preview.ifBlank { bookmark.bookTitle }),
                                )
                            },
                            onDelete = { pendingDelete = bookId to bookmark },
                        )
                    }
                }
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

@Composable
private fun BookmarkCard(
    bookmark: Bookmark,
    bookAvailable: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .then(
                if (bookAvailable) Modifier.clickable(onClick = onOpen) else Modifier,
            ),
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 12.dp, end = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Bookmark,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    bookmark.preview.ifBlank { stringResource(R.string.empty_preview) },
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                val position = stringResource(
                    R.string.quote_position,
                    bookmark.position.chapterIndex + 1,
                    bookmark.position.paragraphIndex + 1,
                )
                val date = formatNoteDate(bookmark.createdAt)
                Text(
                    if (date != null) "$position · $date" else position,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
                    if (bookAvailable) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.quote_open_book)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpen()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.copy)) },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onCopy()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

private fun compareBookmarkGroups(a: BookmarkGroup, b: BookmarkGroup, deletedBookLabel: String): Int =
    displayBookmarkTitle(a, deletedBookLabel).lowercase()
        .compareTo(displayBookmarkTitle(b, deletedBookLabel).lowercase())

private fun displayBookmarkTitle(group: BookmarkGroup, deletedBookLabel: String): String =
    group.book?.title
        ?: group.bookmarks.firstOrNull()?.bookTitle?.takeIf { it.isNotBlank() }
        ?: deletedBookLabel

// ---------- Общие элементы ----------

/** Заголовок группы заметок одной книги: обложка, название и счётчик. */
@Composable
private fun GroupHeader(
    book: Book?,
    coverFile: File?,
    storedTitle: String?,
    countLabel: String,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (book != null) {
            CoverArt(
                book = book,
                coverFile = coverFile,
                compact = true,
                modifier = Modifier.size(width = 34.dp, height = 46.dp),
            )
        } else {
            Box(
                Modifier
                    .size(width = 34.dp, height = 46.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                book?.title
                    ?: storedTitle?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.deleted_book),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (book == null) "$countLabel · ${stringResource(R.string.deleted_book)}" else countLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CoverArt(
    book: Book,
    coverFile: File?,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(6.dp),
    compact: Boolean = false,
    decodeSize: Int = 256,
) {
    val cover by produceState<ImageBitmap?>(initialValue = null, coverFile?.path, compact, decodeSize) {
        value = coverFile?.let {
            withContext(Dispatchers.IO) { decodeImage(it, if (compact) 128 else decodeSize) }
        }
    }
    val base = bookBaseColor(book)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(lerp(base, Color.White, 0.18f), lerp(base, Color.Black, 0.20f)),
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
                color = Color(0xFFFFF4E0),
                fontWeight = FontWeight.Bold,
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
        Text(stringResource(R.string.library_empty_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.library_empty_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun formatNoteDate(timestamp: Long): String? {
    if (timestamp <= 0L) return null
    return runCatching {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp))
    }.getOrNull()
}
