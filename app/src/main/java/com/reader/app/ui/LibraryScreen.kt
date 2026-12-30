package com.reader.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.AchievementState
import com.reader.app.data.Book
import com.reader.app.data.BookFormat
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.Gamification
import com.reader.app.data.LibrarySort
import com.reader.app.data.LibraryViewMode
import com.reader.app.data.ProgressDisplay
import com.reader.app.data.Quote
import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteColor
import com.reader.app.data.NotesExportFormat
import com.reader.app.data.safeSyncFileName
import com.reader.app.data.TtsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.ln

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

private val BookmarkRibbonColors = listOf(
    Color(0xFFC94C4C),
    Color(0xFFD9A441),
    Color(0xFF4C8C8C),
    Color(0xFFB05A8A),
)

private fun bookColorIndex(book: Book): Int =
    (book.id + book.title).hashCode() and 0x7fffffff

private fun bookBaseColor(book: Book): Color =
    SpinePalette[bookColorIndex(book) % SpinePalette.size]

/** Толщина корешка растёт с объёмом книги (по размеру файла). */
private fun spineWidthFor(book: Book): Dp {
    val kb = (book.sizeBytes.coerceAtLeast(1024L) / 1024.0).toFloat()
    val ratio = (ln(kb.toDouble()).toFloat() / ln(6000f)).coerceIn(0f, 1f)
    return (26f + 32f * ratio).dp
}

private fun packShelfRows(books: List<Book>, available: Dp, gap: Dp): List<List<Book>> {
    val rows = mutableListOf<List<Book>>()
    var current = mutableListOf<Book>()
    var used = 0.dp
    books.forEach { book ->
        val width = spineWidthFor(book)
        val addition = if (current.isEmpty()) width else width + gap
        if (current.isNotEmpty() && used + addition > available) {
            rows += current
            current = mutableListOf(book)
            used = width
        } else {
            current += book
            used = used + addition
        }
    }
    if (current.isNotEmpty()) rows += current
    return rows
}

private fun progressTextFor(
    progress: Float?,
    pageCount: Int,
    display: ProgressDisplay,
): String? = progress?.takeIf { it > 0f }?.let { value ->
    if (display == ProgressDisplay.Pages) {
        progressPagesLabel(value, pageCount)
    } else {
        formatPercent(value)
    }
}

private fun sortBooks(books: List<Book>, sort: LibrarySort): List<Book> = when (sort) {
    LibrarySort.Added -> books.sortedByDescending { it.addedAt }
    LibrarySort.Title -> books.sortedWith { a, b ->
        a.title.compareTo(b.title, ignoreCase = true)
    }

    LibrarySort.Author -> books.sortedWith(
        compareBy<Book> { it.author.isNullOrBlank() }
            .thenBy { it.author.orEmpty().lowercase() }
            .thenBy { it.title.lowercase() },
    )
}

@StringRes
private fun LibrarySort.labelRes(): Int = when (this) {
    LibrarySort.Added -> R.string.library_sort_added
    LibrarySort.Title -> R.string.library_sort_title
    LibrarySort.Author -> R.string.library_sort_author
}

private const val READING_MIN = 0.001f
private const val READ_MIN = 0.999f

/** Тёплый красно-розовый цвет сердечка «Понравилась» на всех темах. */
private val LikedHeartColor = Color(0xFFD9536F)

private fun Int.shortBadge(): String = if (this > 99) "99+" else toString()

/** Ключ автора для группировки книг в разделе «Авторы». */
private fun authorKeyOf(book: Book): String = book.author?.trim().orEmpty()

/** Подразделы библиотеки по состоянию чтения книги. */
private enum class BooksFilter(@StringRes val labelRes: Int) {
    All(R.string.library_filter_all),
    Reading(R.string.library_filter_reading),
    Read(R.string.library_filter_read),
    Unread(R.string.library_filter_unread),
    Liked(R.string.library_filter_liked),
}

@StringRes
private fun BooksFilter.titleRes(): Int = when (this) {
    BooksFilter.All -> R.string.library_all_books
    BooksFilter.Liked -> R.string.library_liked_books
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
    val kosyncSettings by viewModel.kosyncSettings.collectAsStateWithLifecycle()
    val driveSettings by viewModel.driveSettings.collectAsStateWithLifecycle()
    val driveStatus by viewModel.driveStatus.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val progressData by viewModel.progressData.collectAsStateWithLifecycle()
    val pendingUnlocks by viewModel.progressUnlocks.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.import(uris)
    }
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val ttsController = remember { TtsPlayback.controller(appContext) }
    val ttsState by ttsController.state.collectAsStateWithLifecycle()
    LaunchedEffect(
        settings.ttsEngine,
        settings.ttsSpeed,
        settings.ttsPitch,
        settings.ttsPronunciation,
        settings.ttsNoteMode,
        settings.ttsSileroVoice,
        settings.ttsSystemVoice,
        settings.ttsServerUrl,
        settings.ttsApiKey,
        settings.ttsCertificateTrust,
        settings.ttsCustomCertificate,
    ) {
        ttsController.onSettingsChanged(settings)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var bookToDelete by remember { mutableStateOf<Book?>(null) }
    var actionBook by remember { mutableStateOf<Book?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var bookFilter by rememberSaveable { mutableStateOf(BooksFilter.All) }
    var bookSearchOpen by rememberSaveable { mutableStateOf(false) }
    var bookQuery by rememberSaveable { mutableStateOf("") }
    var authorSearchOpen by rememberSaveable { mutableStateOf(false) }
    var authorQuery by rememberSaveable { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var selectedAchievement by remember { mutableStateOf<AchievementState?>(null) }
    var shareRequest by remember { mutableStateOf<ProgressShareRequest?>(null) }

    // Если раздел «Прогресс» выключили в настройках, не оставляем пользователя на пустой вкладке.
    LaunchedEffect(settings.progressBlockEnabled) {
        if (!settings.progressBlockEnabled && tab == 4) tab = 0
    }
    val quoteCount = state.quotes.values.sumOf { it.size }
    val bookmarkCount = state.bookmarks.values.sumOf { it.size }
    val bookmarkCounts = remember(state.bookmarks) { state.bookmarks.mapValues { it.value.size } }
    val authorGroups = remember(state.books) {
        state.books
            .groupBy { authorKeyOf(it) }
            .map { (key, books) -> key to books.sortedBy { it.title.lowercase() } }
            .sortedWith(compareBy({ it.first.isBlank() }, { it.first.lowercase() }))
    }
    val authorCount = authorGroups.size
    var selectedAuthor by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var openingBook by remember { mutableStateOf<Book?>(null) }
    val openingProgress = remember { Animatable(0f) }

    // Озвучка относится к одной книге: переход в другую книгу закрывает плеер,
    // а открытие той же книги продолжает воспроизведение.
    fun stopTtsForOtherBook(bookId: String) {
        if (ttsState.active && ttsState.bookId.isNotBlank() && ttsState.bookId != bookId) {
            ttsController.stop()
        }
    }

    fun openBookAnimated(book: Book) {
        if (openingBook != null) return
        stopTtsForOtherBook(book.id)
        if (!settings.libraryOpenAnimation) {
            onOpenBook(book.id)
            return
        }
        openingBook = book
        scope.launch {
            try {
                openingProgress.snapTo(0f)
                openingProgress.animateTo(
                    1f,
                    tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                )
                openingBook = null
                onOpenBook(book.id)
            } finally {
                if (openingBook?.id == book.id) openingBook = null
            }
        }
    }

    BackHandler(enabled = tab == 1 && selectedAuthor != null) {
        selectedAuthor = null
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    // Новые достижения показываем по одному в снекбаре и убираем из очереди.
    LaunchedEffect(pendingUnlocks) {
        val id = pendingUnlocks.firstOrNull() ?: return@LaunchedEffect
        val def = Gamification.achievementById(id)
        if (def != null) {
            val title = context.getString(def.titleRes)
            snackbarHostState.showSnackbar(
                context.getString(R.string.progress_unlock_message, title),
            )
        }
        viewModel.consumeProgressUnlock(id)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(
                                if (tab == 4) R.string.progress_title else R.string.library_title,
                            ),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    actions = {
                        if (tab == 0) {
                            IconButton(
                                onClick = {
                                    bookSearchOpen = !bookSearchOpen
                                    if (!bookSearchOpen) bookQuery = ""
                                },
                            ) {
                                AppIcon(
                                    if (bookSearchOpen) MurIcons.Close else MurIcons.Search,
                                    contentDescription = stringResource(R.string.search),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else if (tab == 1 && selectedAuthor == null) {
                            IconButton(
                                onClick = {
                                    authorSearchOpen = !authorSearchOpen
                                    if (!authorSearchOpen) authorQuery = ""
                                },
                            ) {
                                AppIcon(
                                    if (authorSearchOpen) MurIcons.Close else MurIcons.Search,
                                    contentDescription = stringResource(R.string.search),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        IconButton(onClick = { showSyncDialog = true }) {
                            AppIcon(
                                MurIcons.CloudSync,
                                contentDescription = stringResource(R.string.sync_library_button),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { showSettings = true }) {
                            AppIcon(
                                MurIcons.Settings,
                                contentDescription = stringResource(R.string.settings),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                )
                if (tab == 0 && bookSearchOpen) {
                    CompactLibrarySearchField(
                        value = bookQuery,
                        onValueChange = { bookQuery = it },
                        placeholder = stringResource(R.string.library_search_hint),
                        onClear = { bookQuery = "" },
                    )
                }
                if (tab == 1 && selectedAuthor == null && authorSearchOpen) {
                    CompactLibrarySearchField(
                        value = authorQuery,
                        onValueChange = { authorQuery = it },
                        placeholder = stringResource(R.string.authors_search_hint),
                        onClear = { authorQuery = "" },
                    )
                }
            }
        },
        bottomBar = {
            Column {
                if (ttsState.active) {
                    TtsPlayerBar(
                        state = ttsState,
                        speed = settings.ttsSpeed,
                        onTogglePlayPause = ttsController::togglePlayPause,
                        onPrevious = ttsController::previous,
                        onNext = ttsController::next,
                        onStop = ttsController::stop,
                        onSpeedChange = viewModel::setTtsSpeed,
                        onVoiceChange = { voice ->
                            if (ttsState.engine == TtsEngine.System) viewModel.setTtsSystemVoice(voice)
                            else viewModel.setTtsSileroVoice(voice)
                        },
                        onEngineChange = viewModel::setTtsEngine,
                        onSleepTimerChange = ttsController::setSleepTimer,
                        navigationPadding = false,
                    )
                }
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
                            BadgedBox(
                                badge = {
                                    if (state.books.isNotEmpty()) {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ) { Text(state.books.size.shortBadge()) }
                                    }
                                },
                            ) {
                                AppIcon(
                                    MurIcons.MenuBook,
                                    contentDescription = null,
                                )
                            }
                        },
                        label = { Text(stringResource(R.string.library_tab_books)) },
                        colors = itemColors,
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = {
                            selectedAuthor = null
                            tab = 1
                        },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (authorCount > 0) {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ) { Text(authorCount.shortBadge()) }
                                    }
                                },
                            ) {
                                AppIcon(MurIcons.Person, contentDescription = null)
                            }
                        },
                        label = { Text(stringResource(R.string.library_tab_authors)) },
                        colors = itemColors,
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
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
                                AppIcon(MurIcons.FormatQuote, contentDescription = null)
                            }
                        },
                        label = { Text(stringResource(R.string.quotes)) },
                        colors = itemColors,
                    )
                    NavigationBarItem(
                        selected = tab == 3,
                        onClick = { tab = 3 },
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
                                AppIcon(MurIcons.Bookmark, contentDescription = null)
                            }
                        },
                        label = { Text(stringResource(R.string.bookmarks)) },
                        colors = itemColors,
                    )
                    if (settings.progressBlockEnabled) {
                        NavigationBarItem(
                            selected = tab == 4,
                            onClick = {
                                selectedAuthor = null
                                tab = 4
                            },
                            icon = {
                                AppIcon(MurIcons.Progress, contentDescription = null)
                            },
                            label = { Text(stringResource(R.string.progress_title)) },
                            colors = itemColors,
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
                        AppIcon(MurIcons.Add, contentDescription = stringResource(R.string.add_book))
                    }
                    DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_local)) },
                            leadingIcon = { AppIcon(MurIcons.FolderOpen, contentDescription = null) },
                            onClick = {
                                addMenu = false
                                launcher.launch(arrayOf("*/*"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_from_source)) },
                            leadingIcon = { AppIcon(MurIcons.Cloud, contentDescription = null) },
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
                    sort = settings.librarySort,
                    viewModel = viewModel,
                    filter = bookFilter,
                    bookmarkCounts = bookmarkCounts,
                    progressDisplay = settings.progressDisplay,
                    searchQuery = bookQuery,
                    onFilterChange = { bookFilter = it },
                    onSortChange = viewModel::setLibrarySort,
                    onOpenBook = { book -> openBookAnimated(book) },
                    onBookMenu = { actionBook = it },
                    onViewModeChange = viewModel::setLibraryViewMode,
                )

                1 -> AuthorsTab(
                    state = state,
                    groups = authorGroups,
                    selectedAuthor = selectedAuthor,
                    query = authorQuery,
                    onSelectAuthor = { author ->
                        selectedAuthor = author
                        if (author != null) {
                            authorSearchOpen = false
                            authorQuery = ""
                        }
                    },
                    viewMode = settings.libraryViewMode,
                    sort = settings.librarySort,
                    viewModel = viewModel,
                    bookmarkCounts = bookmarkCounts,
                    progressDisplay = settings.progressDisplay,
                    onSortChange = viewModel::setLibrarySort,
                    onOpenBook = { book -> openBookAnimated(book) },
                    onBookMenu = { actionBook = it },
                    onViewModeChange = viewModel::setLibraryViewMode,
                )

                2 -> QuotesTab(
                    quotes = state.quotes,
                    cards = state.quoteCards,
                    books = state.books,
                    colorNames = settings.quoteColorNames,
                    coverFile = viewModel::coverFile,
                    onOpen = { book, position ->
                        stopTtsForOtherBook(book.id)
                        onOpenBookAt(book.id, position)
                    },
                    onDelete = viewModel::deleteQuote,
                    onUpdate = viewModel::updateQuote,
                    onExport = viewModel::exportQuotes,
                    cardFile = viewModel::quoteCardFile,
                    onDeleteCard = viewModel::deleteQuoteCard,
                )

                3 -> BookmarksTab(
                    bookmarks = state.bookmarks,
                    books = state.books,
                    coverFile = viewModel::coverFile,
                    onOpen = { book, position ->
                        stopTtsForOtherBook(book.id)
                        onOpenBookAt(book.id, position)
                    },
                    onDelete = viewModel::deleteBookmark,
                    onUpdate = viewModel::updateBookmark,
                    onExport = viewModel::exportBookmarks,
                )

                else -> ProgressScreen(
                    data = progressData,
                    goalMinutes = settings.dailyGoalMinutes,
                    onShareHeatmap = { shareRequest = ProgressShareRequest.Heatmap },
                    onAchievementClick = { selectedAchievement = it },
                )
            }

            openingBook?.let { book ->
                BookOpeningOverlay(
                    book = book,
                    coverFile = viewModel.coverFile(book),
                    progress = openingProgress.value,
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
                    icon = if (book.liked) MurIcons.Favorite else MurIcons.FavoriteBorder,
                    text = stringResource(
                        if (book.liked) R.string.unlike_book else R.string.like_book,
                    ),
                    onClick = {
                        viewModel.setBookLiked(book, !book.liked)
                        actionBook = null
                    },
                )
                BookMenuItem(
                    icon = if (isRead) MurIcons.Close else MurIcons.Check,
                    text = stringResource(
                        if (isRead) R.string.mark_as_unread else R.string.mark_as_read,
                    ),
                    onClick = {
                        viewModel.setBookRead(book, !isRead)
                        actionBook = null
                    },
                )
                BookMenuItem(
                    icon = MurIcons.Share,
                    text = stringResource(R.string.share),
                    onClick = {
                        actionBook = null
                        shareBook(context, book, viewModel.bookFile(book))
                    },
                )
                BookMenuItem(
                    icon = MurIcons.Delete,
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

    if (showSyncDialog) {
        UnifiedSyncDialog(
            kosync = kosyncSettings,
            drive = driveSettings,
            driveStatus = driveStatus,
            fastSyncEnabled = settings.fastSyncEnabled,
            kosyncSyncing = syncState.kosyncSyncing,
            kosyncMessage = syncState.kosyncMessage,
            onToggleKosync = viewModel::setKosyncEnabled,
            onToggleFastSync = viewModel::setFastSyncEnabled,
            onSyncKosync = viewModel::syncKosync,
            onSyncDrive = viewModel::syncDrive,
            onDismiss = {
                showSyncDialog = false
                viewModel.clearSyncMessage()
            },
        )
    }

    selectedAchievement?.let { achievement ->
        AchievementDialog(
            state = achievement,
            onDismiss = { selectedAchievement = null },
            onShare = {
                shareRequest = ProgressShareRequest.Achievement(achievement.def.id)
                selectedAchievement = null
            },
        )
    }

    shareRequest?.let { request ->
        ProgressShareDialog(
            request = request,
            data = progressData,
            onDismiss = { shareRequest = null },
        )
    }
}

@Composable
private fun BookMenuItem(
    icon: AppIconSpec,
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
        AppIcon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Убирает старые временные копии: получатель мог так и не открыть файл сразу. */
private fun pruneShareDir(dir: File) {
    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
}

private fun shareBook(context: Context, book: Book, file: File) {
    if (!file.exists()) return
    runCatching {
        // В библиотеке файл называется технически (<uuid>_<имя>), а FileProvider
        // отдаёт получателю имя из пути. Поэтому делимся копией (или жёсткой
        // ссылкой) во временном каталоге под исходным именем книги.
        val shareDir = File(context.cacheDir, "book_share").apply { mkdirs() }
        pruneShareDir(shareDir)
        val shareFile = File(shareDir, safeSyncFileName(book.sourceFileName, file.name))
        shareFile.delete()
        val linked = runCatching {
            android.system.Os.link(file.absolutePath, shareFile.absolutePath)
        }.isSuccess
        if (!linked) file.copyTo(shareFile, overwrite = true)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shareFile)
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
    sort: LibrarySort,
    viewModel: LibraryViewModel,
    filter: BooksFilter,
    bookmarkCounts: Map<String, Int>,
    progressDisplay: ProgressDisplay,
    searchQuery: String,
    onFilterChange: (BooksFilter) -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onOpenBook: (Book) -> Unit,
    onBookMenu: (Book) -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
    authorMode: Boolean = false,
) {
    val inProgress = remember(state.books, state.progress) {
        state.books.filter { book ->
            val percent = state.progress[book.id] ?: 0f
            percent > READING_MIN && percent < READ_MIN
        }.sortedByDescending { state.progress[it.id] ?: 0f }
    }
    val sortedBooks = remember(state.books, sort) { sortBooks(state.books, sort) }
    val searchedBooks = remember(sortedBooks, searchQuery) {
        val needle = searchQuery.trim()
        if (needle.isEmpty()) {
            sortedBooks
        } else {
            sortedBooks.filter { book ->
                book.title.contains(needle, ignoreCase = true) ||
                    book.author.orEmpty().contains(needle, ignoreCase = true)
            }
        }
    }
    val visibleBooks = remember(searchedBooks, state.progress, filter) {
        when (filter) {
            BooksFilter.All -> searchedBooks
            BooksFilter.Reading -> searchedBooks.filter { (state.progress[it.id] ?: 0f) > READING_MIN &&
                (state.progress[it.id] ?: 0f) < READ_MIN }

            BooksFilter.Read -> searchedBooks.filter { (state.progress[it.id] ?: 0f) >= READ_MIN }
            BooksFilter.Unread -> searchedBooks.filter { (state.progress[it.id] ?: 0f) <= READING_MIN }
            BooksFilter.Liked -> searchedBooks.filter { it.liked }
        }
    }
    val searching = searchQuery.isNotBlank()
    // Лента «Продолжить чтение» нужна только в общем разделе без поиска.
    val continueBooks = if (!authorMode && filter == BooksFilter.All && !searching) inProgress else emptyList()

    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        state.books.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyLibrary()
        }

        else -> Column(Modifier.fillMaxSize()) {
            if (!authorMode) BooksFilterTabs(filter, onFilterChange)
            val sectionTitle = when {
                authorMode -> stringResource(R.string.author_books_section)
                searching -> stringResource(R.string.library_search_results)
                continueBooks.isNotEmpty() && viewMode != LibraryViewMode.Shelf ->
                    stringResource(R.string.continue_reading)

                else -> stringResource(filter.titleRes())
            }
            val emptyText = stringResource(
                if (searching) R.string.search_nothing_found else R.string.library_filter_empty,
            )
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
                            BooksTopRow(sectionTitle, sort, onSortChange, viewMode, onViewModeChange)
                        }
                        if (continueBooks.isNotEmpty()) {
                            item(key = "continue") {
                                ContinueReadingSection(
                                    books = continueBooks,
                                    progress = state.progress,
                                    bookPages = state.bookPages,
                                    progressDisplay = progressDisplay,
                                    coverFile = viewModel::coverFile,
                                    onOpenBook = onOpenBook,
                                    onBookMenu = onBookMenu,
                                    onToggleLiked = viewModel::toggleBookLiked,
                                )
                            }
                        }
                        if (visibleBooks.isEmpty()) {
                            item(key = "empty") { EmptyBooksSection(emptyText) }
                        } else {
                            items(visibleBooks, key = { it.id }) { book ->
                                BookRow(
                                    book = book,
                                    coverFile = viewModel.coverFile(book),
                                    progress = state.progress[book.id],
                                    progressText = progressTextFor(
                                        state.progress[book.id],
                                        state.bookPages[book.id] ?: book.approximatePageCount(),
                                        progressDisplay,
                                    ),
                                    onClick = { onOpenBook(book) },
                                    onMenu = { onBookMenu(book) },
                                    onToggleLiked = { viewModel.toggleBookLiked(book) },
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
                            BooksTopRow(sectionTitle, sort, onSortChange, viewMode, onViewModeChange)
                        }
                        if (continueBooks.isNotEmpty()) {
                            item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                                ContinueReadingSection(
                                    books = continueBooks,
                                    progress = state.progress,
                                    bookPages = state.bookPages,
                                    progressDisplay = progressDisplay,
                                    coverFile = viewModel::coverFile,
                                    onOpenBook = onOpenBook,
                                    onBookMenu = onBookMenu,
                                    onToggleLiked = viewModel::toggleBookLiked,
                                )
                            }
                        }
                        if (visibleBooks.isEmpty()) {
                            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                EmptyBooksSection(emptyText)
                            }
                        } else {
                            items(visibleBooks, key = { it.id }) { book ->
                                GridBookCard(
                                    book = book,
                                    coverFile = viewModel.coverFile(book),
                                    progress = state.progress[book.id],
                                    progressText = progressTextFor(
                                        state.progress[book.id],
                                        state.bookPages[book.id] ?: book.approximatePageCount(),
                                        progressDisplay,
                                    ),
                                    onClick = { onOpenBook(book) },
                                    onMenu = { onBookMenu(book) },
                                    onToggleLiked = { viewModel.toggleBookLiked(book) },
                                )
                            }
                        }
                    }

                    LibraryViewMode.Shelf -> ShelfBooks(
                        books = visibleBooks,
                        sectionTitle = sectionTitle,
                        emptyText = emptyText,
                        bookmarkCounts = bookmarkCounts,
                        sort = sort,
                        onSortChange = onSortChange,
                        viewMode = viewMode,
                        onViewModeChange = onViewModeChange,
                        onOpenBook = onOpenBook,
                        onBookMenu = onBookMenu,
                        onToggleLiked = viewModel::toggleBookLiked,
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthorsTab(
    state: LibraryUiState,
    groups: List<Pair<String, List<Book>>>,
    selectedAuthor: String?,
    query: String,
    onSelectAuthor: (String?) -> Unit,
    viewMode: LibraryViewMode,
    sort: LibrarySort,
    viewModel: LibraryViewModel,
    bookmarkCounts: Map<String, Int>,
    progressDisplay: ProgressDisplay,
    onSortChange: (LibrarySort) -> Unit,
    onOpenBook: (Book) -> Unit,
    onBookMenu: (Book) -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
) {
    val unknownAuthor = stringResource(R.string.unknown_author)
    val needle = query.trim()
    val visibleGroups = remember(groups, needle, unknownAuthor) {
        if (needle.isEmpty()) {
            groups
        } else {
            groups.filter { (key, _) ->
                key.ifBlank { unknownAuthor }.contains(needle, ignoreCase = true)
            }
        }
    }
    if (selectedAuthor != null) {
        val authorBooks = remember(state.books, selectedAuthor) {
            state.books.filter { authorKeyOf(it) == selectedAuthor }
        }
        val displayName = selectedAuthor.ifBlank { unknownAuthor }
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 4.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onSelectAuthor(null) }) {
                    AppIcon(
                        MurIcons.ArrowBack,
                        contentDescription = stringResource(R.string.opds_back),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        pluralStringResource(R.plurals.book_count, authorBooks.size, authorBooks.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(Modifier.weight(1f)) {
                BooksTab(
                    state = state.copy(books = authorBooks),
                    viewMode = viewMode,
                    sort = sort,
                    viewModel = viewModel,
                    filter = BooksFilter.All,
                    bookmarkCounts = bookmarkCounts,
                    progressDisplay = progressDisplay,
                    searchQuery = "",
                    onFilterChange = {},
                    onSortChange = onSortChange,
                    onOpenBook = onOpenBook,
                    onBookMenu = onBookMenu,
                    onViewModeChange = onViewModeChange,
                    authorMode = true,
                )
            }
        }
        return
    }
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        state.books.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyLibrary()
        }

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (visibleGroups.isEmpty()) {
                item(key = "empty") {
                    EmptyBooksSection(stringResource(R.string.search_nothing_found))
                }
            } else {
                items(visibleGroups, key = { it.first.ifBlank { "__no_author__" } }) { (key, books) ->
                    AuthorCard(
                        name = key.ifBlank { unknownAuthor },
                        bookCount = books.size,
                        onClick = { onSelectAuthor(key) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthorCard(
    name: String,
    bookCount: Int,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.book_count, bookCount, bookCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AppIcon(
                MurIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Компактное однострочное поле поиска в шапке библиотеки (книги и авторы). */
@Composable
private fun CompactLibrarySearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onClear: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .height(42.dp),
        shape = RoundedCornerShape(21.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(
                MurIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(32.dp),
                ) {
                    AppIcon(
                        MurIcons.Close,
                        contentDescription = stringResource(R.string.search_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Spacer(Modifier.size(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BooksFilterTabs(
    filter: BooksFilter,
    onFilterChange: (BooksFilter) -> Unit,
) {
    val entries = BooksFilter.entries
    ScrollableTabRow(
        selectedTabIndex = entries.indexOf(filter).coerceAtLeast(0),
        modifier = Modifier.fillMaxWidth(),
        edgePadding = 8.dp,
        containerColor = Color.Transparent,
    ) {
        entries.forEach { option ->
            Tab(
                selected = filter == option,
                onClick = { onFilterChange(option) },
                text = {
                    Text(
                        stringResource(option.labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyBooksSection(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BooksTopRow(
    title: String,
    sort: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    viewMode: LibraryViewMode,
    onViewModeChange: (LibraryViewMode) -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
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
        Box {
            IconButton(
                onClick = { sortMenu = true },
                modifier = Modifier.size(36.dp),
            ) {
                AppIcon(
                    MurIcons.Sort,
                    contentDescription = stringResource(R.string.sort),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = sortMenu,
                onDismissRequest = { sortMenu = false },
            ) {
                LibrarySort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(option.labelRes())) },
                        leadingIcon = {
                            if (sort == option) {
                                AppIcon(MurIcons.Check, contentDescription = null)
                            }
                        },
                        onClick = {
                            sortMenu = false
                            onSortChange(option)
                        },
                    )
                }
            }
        }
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
                    AppIcon(
                        icon = when (mode) {
                            LibraryViewMode.List -> MurIcons.ViewList
                            LibraryViewMode.Grid -> MurIcons.GridView
                            LibraryViewMode.Shelf -> MurIcons.ViewWeek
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
    bookPages: Map<String, Int>,
    progressDisplay: ProgressDisplay,
    coverFile: (Book) -> File?,
    onOpenBook: (Book) -> Unit,
    onBookMenu: (Book) -> Unit,
    onToggleLiked: (Book) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(books, key = { it.id }) { book ->
            val bookProgress = progress[book.id] ?: 0f
            ContinueBookCard(
                book = book,
                coverFile = coverFile(book),
                progress = bookProgress,
                progressText = progressTextFor(
                    bookProgress,
                    bookPages[book.id] ?: book.approximatePageCount(),
                    progressDisplay,
                ).orEmpty(),
                onClick = { onOpenBook(book) },
                onLongPress = { onBookMenu(book) },
                onToggleLiked = { onToggleLiked(book) },
            )
        }
    }
}

/** Долгое нажатие на книгу: лёгкая вибрация и меню действий. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.longPressClickable(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    return combinedClickable(
        onClick = onClick,
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongClick()
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueBookCard(
    book: Book,
    coverFile: File?,
    progress: Float,
    progressText: String,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleLiked: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .width(236.dp)
            .height(110.dp)
            .longPressClickable(onClick = onClick, onLongClick = onLongPress),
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
                        " $progressText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = onToggleLiked,
                modifier = Modifier.size(32.dp),
            ) {
                AppIcon(
                    if (book.liked) MurIcons.Favorite else MurIcons.FavoriteBorder,
                    contentDescription = stringResource(
                        if (book.liked) R.string.unlike_book else R.string.like_book,
                    ),
                    tint = if (book.liked) LikedHeartColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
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
    progressText: String?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onToggleLiked: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .longPressClickable(onClick = onClick, onLongClick = onMenu),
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
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f))
                    .clickable(onClick = onToggleLiked),
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(
                    if (book.liked) MurIcons.Favorite else MurIcons.FavoriteBorder,
                    contentDescription = stringResource(
                        if (book.liked) R.string.unlike_book else R.string.like_book,
                    ),
                    tint = if (book.liked) LikedHeartColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Start,
            maxLines = libraryTitleMaxLines(book.title),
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
                    progressText?.let { append(" · $it") }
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
                AppIcon(
                    MurIcons.MoreVert,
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
    sectionTitle: String,
    emptyText: String,
    bookmarkCounts: Map<String, Int>,
    sort: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    viewMode: LibraryViewMode,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onOpenBook: (Book) -> Unit,
    onBookMenu: (Book) -> Unit,
    onToggleLiked: (Book) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 4.dp
        val available = (maxWidth - 32.dp).coerceAtLeast(120.dp)
        val rows = remember(books, available, gap) { packShelfRows(books, available, gap) }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "section") {
                BooksTopRow(sectionTitle, sort, onSortChange, viewMode, onViewModeChange)
            }
            item(key = "shelf-hint") {
                Text(
                    stringResource(R.string.library_shelf_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (books.isEmpty()) {
                item(key = "empty") { EmptyBooksSection(emptyText) }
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
                                    width = spineWidthFor(book),
                                    bookmarkCount = bookmarkCounts[book.id] ?: 0,
                                    onClick = { onOpenBook(book) },
                                    onMenu = { onBookMenu(book) },
                                    onToggleLiked = { onToggleLiked(book) },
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
    bookmarkCount: Int,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onToggleLiked: () -> Unit,
) {
    val hash = remember(book.id, book.title) { bookColorIndex(book) }
    val title = book.title.ifBlank { stringResource(R.string.opds_untitled) }
    val compactTitle = title.length > 34
    val titleStyle = (if (compactTitle) {
        MaterialTheme.typography.labelSmall
    } else {
        MaterialTheme.typography.labelMedium
    }).copy(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        shadow = Shadow(
            color = Color.Black.copy(alpha = 0.55f),
            offset = Offset(0.8f, 0.8f),
            blurRadius = 1.5f,
        ),
    )
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textWidth = with(density) {
        measurer.measure(title, style = titleStyle, maxLines = 1, softWrap = false)
            .size.width.toDp()
    }
    val neededHeight = textWidth + 76.dp
    // Высота корешка ограничена, чтобы длинные названия не вытягивали полку:
    // не влезший заголовок аккуратно обрезается многоточием.
    val height = maxOf((112 + hash % 44).dp, neededHeight).coerceAtMost(300.dp)
    val base = SpinePalette[hash % SpinePalette.size]
    val textColor = Color(0xFFFFE7B5)
    val ribbonHeight = if (bookmarkCount > 0) 22.dp else 0.dp
    // Над корешком всегда оставляем место под ленты и сердечко «Понравилась»:
    // иначе без закладок сердечко перекрывалось самим корешком.
    val heartHeight = if (book.liked) 22.dp else 0.dp
    val topExtra = maxOf(ribbonHeight, heartHeight)
    val spineShape = RoundedCornerShape(
        topStart = 6.dp,
        topEnd = 6.dp,
        bottomStart = 3.dp,
        bottomEnd = 3.dp,
    )

    Box(
        Modifier
            .width(width)
            .height(height + topExtra),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (bookmarkCount > 0) {
            val shown = minOf(bookmarkCount, 3)
            val ribbonGap = 2.dp
            val ribbonWidth = ((width - 6.dp - ribbonGap * (shown - 1).toFloat()) / shown.toFloat())
                .coerceIn(4.dp, 9.dp)
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .height(ribbonHeight),
                horizontalArrangement = Arrangement.spacedBy(ribbonGap),
                verticalAlignment = Alignment.Bottom,
            ) {
                repeat(shown) { index ->
                    val ribbonColor =
                        BookmarkRibbonColors[(index + hash) % BookmarkRibbonColors.size]
                    Canvas(
                        Modifier
                            .width(ribbonWidth)
                            .height(ribbonHeight),
                    ) {
                        val w = size.width
                        val h = size.height
                        val ribbon = Path().apply {
                            moveTo(0f, h)
                            lineTo(0f, h * 0.08f)
                            lineTo(w * 0.5f, h * 0.28f)
                            lineTo(w, h * 0.08f)
                            lineTo(w, h)
                            close()
                        }
                        drawPath(ribbon, ribbonColor)
                        drawLine(
                            Color.White.copy(alpha = 0.25f),
                            Offset(w * 0.25f, h * 0.2f),
                            Offset(w * 0.25f, h),
                            strokeWidth = w * 0.14f,
                        )
                        drawLine(
                            Color.Black.copy(alpha = 0.18f),
                            Offset(w * 0.78f, h * 0.2f),
                            Offset(w * 0.78f, h),
                            strokeWidth = w * 0.12f,
                        )
                    }
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .width(width)
                .height(height)
                .shadow(4.dp, spineShape)
                .clip(spineShape)
                .clipToBounds()
                .background(
                    Brush.horizontalGradient(
                        0f to lerp(base, Color.Black, 0.48f),
                        0.14f to lerp(base, Color.Black, 0.18f),
                        0.34f to lerp(base, Color.White, 0.22f),
                        0.68f to base,
                        1f to lerp(base, Color.Black, 0.45f),
                    ),
                )
                .border(0.8.dp, Color.Black.copy(alpha = 0.18f), spineShape)
                .longPressClickable(onClick = onClick, onLongClick = onMenu),
        ) {
            // Тонкая полотняная фактура обложки.
            Canvas(Modifier.fillMaxSize()) {
                val verticalStep = 2.4f * this.density
                var x = 0f
                while (x < size.width) {
                    drawLine(
                        Color.White.copy(alpha = 0.026f),
                        Offset(x, 0f),
                        Offset(x, size.height),
                        strokeWidth = 1f,
                    )
                    x += verticalStep
                }
                val horizontalStep = 5.2f * this.density
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        Color.Black.copy(alpha = 0.018f),
                        Offset(0f, y),
                        Offset(size.width, y),
                        strokeWidth = 1f,
                    )
                    y += horizontalStep
                }
            }
            // Объёмная светотень по высоте корешка.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.08f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.14f),
                            ),
                        ),
                    ),
            )
            // Каптал (полоска ткани) сверху.
            Canvas(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(5.dp),
            ) {
                val segment = size.width / 5f
                for (index in 0 until 5) {
                    drawRect(
                        if (index % 2 == 0) Color(0xFFE8D2AC) else lerp(base, Color.Black, 0.35f),
                        topLeft = Offset(index * segment, 0f),
                        size = Size(segment, size.height),
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 5.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.Black.copy(alpha = 0.28f)),
            )
            // Каптал снизу (полоска ткани у нижнего края корешка).
            Canvas(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(4.dp),
            ) {
                val segment = size.width / 4f
                for (index in 0 until 4) {
                    drawRect(
                        if (index % 2 == 0) Color(0xFFDCC49C) else lerp(base, Color.Black, 0.38f),
                        topLeft = Offset(index * segment, 0f),
                        size = Size(segment, size.height),
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.Black.copy(alpha = 0.24f)),
            )
            // Бинты и золотые линии сверху и снизу.
            listOf(13.dp, 20.dp).forEach { offset ->
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = offset)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(Color.White.copy(alpha = 0.18f)),
                )
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = offset + 2.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.Black.copy(alpha = 0.26f)),
                )
            }
            listOf(13.dp, 20.dp).forEach { offset ->
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = offset)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(Color.White.copy(alpha = 0.14f)),
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = offset + 2.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.Black.copy(alpha = 0.22f)),
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 30.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFE3BD78).copy(alpha = 0.65f)),
            )
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 33.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFE3BD78).copy(alpha = 0.32f)),
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 30.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFE3BD78).copy(alpha = 0.65f)),
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 33.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFE3BD78).copy(alpha = 0.32f)),
            )
            Text(
                text = title,
                color = textColor,
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .rotate(-90f)
                    .requiredWidth((height - 60.dp).coerceAtLeast(40.dp)),
            )
        }
        if (book.liked) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .size(22.dp)
                    .clickable(onClick = onToggleLiked),
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(
                    MurIcons.Favorite,
                    contentDescription = stringResource(R.string.unlike_book),
                    tint = LikedHeartColor,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** Реалистичное раскрытие книги с полки: обложка отгибается вокруг левого корешка. */
@Composable
private fun BookOpeningOverlay(
    book: Book,
    coverFile: File?,
    progress: Float,
) {
    val lift = FastOutSlowInEasing.transform((progress / 0.28f).coerceIn(0f, 1f))
    val open = FastOutSlowInEasing.transform(((progress - 0.18f) / 0.58f).coerceIn(0f, 1f))
    val zoom = ((progress - 0.76f) / 0.24f).coerceIn(0f, 1f)
    val scrim = minOf(progress * 3f, 1f) * (1f - ((progress - 0.88f) / 0.12f).coerceIn(0f, 1f))

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f * scrim)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(210.dp)
                .height(300.dp)
                .graphicsLayer {
                    val scale = (0.72f + 0.28f * lift) * (1f + 0.05f * zoom)
                    scaleX = scale
                    scaleY = scale
                    alpha = lift * (1f - 0.15f * zoom)
                    translationY = (1f - lift) * 44.dp.toPx()
                },
        ) {
            // Страница книги с текстом.
            Box(
                Modifier
                    .fillMaxSize()
                    .shadow(12.dp, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFFFF7EA)),
            ) {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        book.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Serif,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    repeat(8) { index ->
                        Box(
                            Modifier
                                .fillMaxWidth(
                                    when {
                                        index == 7 -> 0.55f
                                        index % 3 == 2 -> 0.86f
                                        else -> 1f
                                    },
                                )
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFFD8CBB8)),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(4.dp)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .background(Color(0xFFE8DBC7)),
            )
            // Обложка, отгибающаяся вокруг левого края.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationY = -82f * open
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        cameraDistance = 10f * density
                        alpha = 1f - 0.15f * zoom
                    },
            ) {
                CoverArt(
                    book = book,
                    coverFile = coverFile,
                    decodeSize = 512,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(10.dp, RoundedCornerShape(8.dp)),
                )
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(5.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent),
                            ),
                        ),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookRow(
    book: Book,
    coverFile: File?,
    progress: Float?,
    progressText: String?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onToggleLiked: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .longPressClickable(onClick = onClick, onLongClick = onMenu),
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
                    textAlign = TextAlign.Start,
                    maxLines = libraryTitleMaxLines(book.title),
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
                            " ${progressText.orEmpty()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            IconButton(onClick = onToggleLiked) {
                AppIcon(
                    if (book.liked) MurIcons.Favorite else MurIcons.FavoriteBorder,
                    contentDescription = stringResource(
                        if (book.liked) R.string.unlike_book else R.string.like_book,
                    ),
                    tint = if (book.liked) LikedHeartColor else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onMenu) {
                AppIcon(MurIcons.MoreVert, contentDescription = stringResource(R.string.more))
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
    cards: List<QuoteCard>,
    books: List<Book>,
    colorNames: Map<QuoteColor, String>,
    coverFile: (Book) -> File?,
    onOpen: (Book, BookPosition) -> Unit,
    onDelete: (String, String) -> Unit,
    onUpdate: (String, String, String, List<QuoteColor>, String) -> Unit,
    onExport: (Uri, NotesExportFormat, Map<QuoteColor, String>, String) -> Unit,
    cardFile: (QuoteCard) -> File,
    onDeleteCard: (QuoteCard) -> Unit,
) {
    val byId = remember(books) { books.associateBy { it.id } }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<Pair<String, Quote>?>(null) }
    var editingQuote by remember { mutableStateOf<Pair<String, Quote>?>(null) }
    var section by rememberSaveable { mutableStateOf(if (quotes.isEmpty() && cards.isNotEmpty()) 1 else 0) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(QuotesSort.Date) }
    var sortMenu by remember { mutableStateOf(false) }
    var colorFilterName by rememberSaveable { mutableStateOf("") }
    val colorFilter = QuoteColor.entries.firstOrNull { it.name == colorFilterName }
    val searchFocus = remember { FocusRequester() }
    val deletedBookLabel = stringResource(R.string.deleted_book)
    var exportMenu by remember { mutableStateOf(false) }
    val colorLabels = mapOf(
        QuoteColor.Default to stringResource(R.string.quote_color_default),
        QuoteColor.Yellow to stringResource(R.string.quote_color_yellow),
        QuoteColor.Green to stringResource(R.string.quote_color_green),
        QuoteColor.Blue to stringResource(R.string.quote_color_blue),
        QuoteColor.Pink to stringResource(R.string.quote_color_pink),
    ) + colorNames
    val exportTxt = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(NotesExportFormat.Txt.mimeType),
    ) { uri ->
        if (uri != null) onExport(uri, NotesExportFormat.Txt, colorLabels, deletedBookLabel)
    }
    val exportCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(NotesExportFormat.Csv.mimeType),
    ) { uri ->
        if (uri != null) onExport(uri, NotesExportFormat.Csv, colorLabels, deletedBookLabel)
    }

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
                    val matchesQuery = needle.isEmpty() ||
                        quote.text.contains(needle, ignoreCase = true) ||
                        quote.comment.contains(needle, ignoreCase = true)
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

    if (quotes.isEmpty() && cards.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyNotes(stringResource(R.string.no_quotes))
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = section) {
            Tab(
                selected = section == 0,
                onClick = { section = 0 },
                text = { Text(stringResource(R.string.quotes)) },
            )
            Tab(
                selected = section == 1,
                onClick = { section = 1 },
                text = { Text(stringResource(R.string.quote_card_favorite_quotes)) },
            )
        }
        if (section == 1) {
            FavoriteQuoteCards(
                cards = cards,
                imageFile = cardFile,
                onDelete = onDeleteCard,
                modifier = Modifier.weight(1f),
            )
        } else if (quotes.isEmpty()) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                EmptyNotes(stringResource(R.string.no_quotes))
            }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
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
                        AppIcon(MurIcons.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                query = ""
                                searchOpen = false
                            },
                        ) {
                            AppIcon(
                                MurIcons.Close,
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
                    AppIcon(
                        MurIcons.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Box {
                IconButton(onClick = { exportMenu = true }) {
                    AppIcon(
                        MurIcons.Download,
                        contentDescription = stringResource(R.string.quote_export),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(expanded = exportMenu, onDismissRequest = { exportMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.quote_export_txt)) },
                        leadingIcon = { AppIcon(MurIcons.Description, contentDescription = null) },
                        onClick = {
                            exportMenu = false
                            exportTxt.launch("murreader-quotes.txt")
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.quote_export_csv)) },
                        leadingIcon = { AppIcon(MurIcons.Description, contentDescription = null) },
                        onClick = {
                            exportMenu = false
                            exportCsv.launch("murreader-quotes.csv")
                        },
                    )
                }
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    AppIcon(
                        MurIcons.Sort,
                        contentDescription = stringResource(R.string.sort),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    QuotesSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            leadingIcon = {
                                if (sort == option) AppIcon(MurIcons.Check, contentDescription = null)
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
                            onEdit = { editingQuote = bookId to quote },
                            onCardEditor = {
                                QuoteCardEditorController.open(
                                    text = quote.text,
                                    author = byId[bookId]?.author.orEmpty(),
                                    book = quote.bookTitle.ifBlank { book?.title.orEmpty() },
                                )
                            },
                            onDelete = { pendingDelete = bookId to quote },
                        )
                    }
                }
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

    editingQuote?.let { (bookId, quote) ->
        QuoteEditDialog(
            quote = quote,
            colorNames = colorNames,
            onSave = { text, colors, comment ->
                onUpdate(bookId, quote.id, text, colors, comment)
                editingQuote = null
            },
            onDismiss = { editingQuote = null },
        )
    }

}

@Composable
internal fun QuoteCard(
    quote: Quote,
    colorNames: Map<QuoteColor, String>,
    bookAvailable: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    openLabelRes: Int = R.string.quote_open_book,
    onEdit: (() -> Unit)? = null,
    onCardEditor: (() -> Unit)? = null,
    showMenu: Boolean = true,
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
                if (quote.comment.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.comment),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        quote.comment,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
                    val endParagraph = quote.endPosition
                        ?.takeIf { it.chapterIndex == quote.position.chapterIndex }
                        ?.paragraphIndex
                    val position = if (endParagraph != null && endParagraph != quote.position.paragraphIndex) {
                        stringResource(
                            R.string.quote_position_range,
                            quote.position.chapterIndex + 1,
                            quote.position.paragraphIndex + 1,
                            endParagraph + 1,
                        )
                    } else {
                        stringResource(
                            R.string.quote_position,
                            quote.position.chapterIndex + 1,
                            quote.position.paragraphIndex + 1,
                        )
                    }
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
            if (showMenu) {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        AppIcon(
                            MurIcons.MoreVert,
                            contentDescription = stringResource(R.string.more),
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        if (bookAvailable) {
                            DropdownMenuItem(
                                text = { Text(stringResource(openLabelRes)) },
                                leadingIcon = { AppIcon(MurIcons.MenuBook, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onOpen()
                                },
                            )
                        }
                        if (onEdit != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.edit)) },
                                leadingIcon = { AppIcon(MurIcons.Edit, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onEdit()
                                },
                            )
                        }
                        if (onCardEditor != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.quote_card_editor_short)) },
                                leadingIcon = { AppIcon(MurIcons.Photo, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onCardEditor()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.copy)) },
                            leadingIcon = { AppIcon(MurIcons.ContentCopy, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onCopy()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.share)) },
                            leadingIcon = { AppIcon(MurIcons.Share, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onShare()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            leadingIcon = { AppIcon(MurIcons.Delete, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(8.dp))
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
    onUpdate: (String, String, String, String) -> Unit,
    onExport: (Uri, NotesExportFormat, String) -> Unit,
) {
    val byId = remember(books) { books.associateBy { it.id } }
    val clipboard = LocalClipboardManager.current
    var pendingDelete by remember { mutableStateOf<Pair<String, Bookmark>?>(null) }
    var editingBookmark by remember { mutableStateOf<Pair<String, Bookmark>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(BookmarksSort.Date) }
    var sortMenu by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val deletedBookLabel = stringResource(R.string.deleted_book)
    val exportTxt = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(NotesExportFormat.Txt.mimeType),
    ) { uri ->
        if (uri != null) onExport(uri, NotesExportFormat.Txt, deletedBookLabel)
    }
    val exportCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(NotesExportFormat.Csv.mimeType),
    ) { uri ->
        if (uri != null) onExport(uri, NotesExportFormat.Csv, deletedBookLabel)
    }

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
                    list.filter {
                        it.preview.contains(needle, ignoreCase = true) ||
                            it.comment.contains(needle, ignoreCase = true)
                    }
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
                    leadingIcon = { AppIcon(MurIcons.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                query = ""
                                searchOpen = false
                            },
                        ) {
                            AppIcon(
                                MurIcons.Close,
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
                    AppIcon(
                        MurIcons.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Box {
                IconButton(onClick = { exportMenu = true }) {
                    AppIcon(
                        MurIcons.Download,
                        contentDescription = stringResource(R.string.bookmark_export),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(expanded = exportMenu, onDismissRequest = { exportMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookmark_export_txt)) },
                        leadingIcon = { AppIcon(MurIcons.Description, contentDescription = null) },
                        onClick = {
                            exportMenu = false
                            exportTxt.launch("murreader-bookmarks.txt")
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookmark_export_csv)) },
                        leadingIcon = { AppIcon(MurIcons.Description, contentDescription = null) },
                        onClick = {
                            exportMenu = false
                            exportCsv.launch("murreader-bookmarks.csv")
                        },
                    )
                }
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    AppIcon(
                        MurIcons.Sort,
                        contentDescription = stringResource(R.string.sort),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    BookmarksSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            leadingIcon = {
                                if (sort == option) AppIcon(MurIcons.Check, contentDescription = null)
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
                            onEdit = { editingBookmark = bookId to bookmark },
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

    editingBookmark?.let { (bookId, bookmark) ->
        BookmarkEditDialog(
            title = stringResource(R.string.edit_bookmark),
            defaultName = bookmark.preview,
            initialComment = bookmark.comment,
            onConfirm = { name, comment ->
                onUpdate(bookId, bookmark.id, name, comment)
                editingBookmark = null
            },
            onDismiss = { editingBookmark = null },
        )
    }
}

@Composable
private fun BookmarkCard(
    bookmark: Bookmark,
    bookAvailable: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onEdit: (() -> Unit)? = null,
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
                AppIcon(
                    MurIcons.Bookmark,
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
                if (bookmark.comment.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.comment),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        bookmark.comment,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
                    AppIcon(
                        MurIcons.MoreVert,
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
                            leadingIcon = { AppIcon(MurIcons.MenuBook, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpen()
                            },
                        )
                    }
                    if (onEdit != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.edit_bookmark)) },
                            leadingIcon = { AppIcon(MurIcons.Edit, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onEdit()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.copy)) },
                        leadingIcon = { AppIcon(MurIcons.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onCopy()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete)) },
                        leadingIcon = { AppIcon(MurIcons.Delete, contentDescription = null) },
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
                AppIcon(
                    MurIcons.MenuBook,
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

internal fun formatNoteDate(timestamp: Long): String? {
    if (timestamp <= 0L) return null
    return runCatching {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp))
    }.getOrNull()
}
