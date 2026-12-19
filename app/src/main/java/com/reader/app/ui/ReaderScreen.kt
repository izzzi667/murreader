package com.reader.app.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.BookFormat
import com.reader.app.data.BookPosition
import com.reader.app.data.NoteDisplay
import com.reader.app.data.PageTurn
import com.reader.app.data.PaperTexture
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.data.ReadingMode
import com.reader.app.data.StartScreen
import com.reader.app.parser.BookNotes
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------- Элементы режима прокрутки ----------

private enum class ItemKind { Heading, Paragraph, Spacer, Image }

private data class ReaderItem(
    val text: String,
    val kind: ItemKind,
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val image: ChapterImage? = null,
    val noteLinks: List<NoteLink> = emptyList(),
)

/** Файл книги для доступа к иллюстрациям. */
private data class ReaderAssets(val bookId: String, val file: File, val format: BookFormat)

private fun flatten(book: ParsedBook): Pair<List<ReaderItem>, List<IntRange>> {
    val items = mutableListOf<ReaderItem>()
    val ranges = mutableListOf<IntRange>()
    book.chapters.forEachIndexed { chapterIndex, chapter ->
        val start = items.size
        chapter.title?.let { items += ReaderItem(it, ItemKind.Heading, chapterIndex, 0) }

        fun addImages(anchor: Int) {
            chapter.images.filter { it.afterParagraph == anchor }.forEach { image ->
                items += ReaderItem(
                    text = "",
                    kind = ItemKind.Image,
                    chapterIndex = chapterIndex,
                    paragraphIndex = (anchor - 1).coerceAtLeast(0),
                    image = image,
                )
            }
        }

        addImages(0)
        chapter.paragraphs.forEachIndexed { paragraphIndex, paragraph ->
            val links = chapter.noteLinks.filter { it.paragraphIndex == paragraphIndex }
            items += if (paragraph.isBlank()) {
                ReaderItem("", ItemKind.Spacer, chapterIndex, paragraphIndex, noteLinks = links)
            } else {
                ReaderItem(paragraph, ItemKind.Paragraph, chapterIndex, paragraphIndex, noteLinks = links)
            }
            addImages(paragraphIndex + 1)
        }
        ranges += start until items.size
    }
    return items to ranges
}

/** Индекс элемента прокрутки для позиции заметки. */
private fun BookPosition.itemIndex(items: List<ReaderItem>): Int {
    val exact = items.indexOfFirst { it.chapterIndex == chapterIndex && it.paragraphIndex == paragraphIndex }
    if (exact >= 0) return exact
    return items.indexOfFirst { it.chapterIndex == chapterIndex }.coerceAtLeast(0)
}

/** Индекс страницы для позиции заметки: по смещению абзаца в тексте главы. */
private fun BookPosition.pageIndex(pages: List<ReaderPage>, layouts: List<ChapterLayout>): Int {
    val offset = layouts.getOrNull(chapterIndex)?.paragraphStarts?.getOrNull(paragraphIndex) ?: 0
    return pageAt(pages, chapterIndex, offset)
}

/** Страница, в которую попадает смещение [offset] текста главы [chapterIndex]. */
private fun pageAt(pages: List<ReaderPage>, chapterIndex: Int, offset: Int): Int {
    if (pages.isEmpty()) return 0
    var found = -1
    for (index in pages.indices) {
        val page = pages[index]
        if (page.chapterIndex == chapterIndex) {
            if (page.chapterOffset <= offset) found = index else break
        } else if (page.chapterIndex > chapterIndex) {
            break
        }
    }
    if (found >= 0) return found
    return pages.indexOfFirst { it.chapterIndex == chapterIndex }.coerceAtLeast(0)
}

/** Позиция начала страницы в книге. */
private fun ReaderPage.position(layouts: List<ChapterLayout>): BookPosition =
    BookPosition(chapterIndex, layouts.getOrNull(chapterIndex)?.paragraphAt(chapterOffset) ?: 0)

internal fun String.substringClamped(from: Int, to: Int): String {
    val start = from.coerceIn(0, length)
    val end = to.coerceIn(start, length)
    return substring(start, end)
}

/** Короткое превью для закладки: без переводов строк и лишних пробелов. */
private fun previewText(text: String, limit: Int = 140): String =
    text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .take(limit)

/** Отдаёт выделенный текст в системное меню «Поделиться». */
internal fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

/** Открывает примечание: текст может быть уже извлечён или достаётся из книги. */
private fun CoroutineScope.openNote(
    note: String,
    assets: ReaderAssets?,
    notFound: String,
    onText: (String) -> Unit,
) {
    val (target, inline) = decodeNote(note)
    if (inline.isNotEmpty()) {
        onText(inline)
        return
    }
    val book = assets ?: return
    launch {
        val text = withContext(Dispatchers.IO) { BookNotes.load(book.file, book.format, target) }
        onText(text ?: notFound)
    }
}

/** Ссылки страницы: диапазоны уже пересчитаны в координаты её текста. */
private fun pageLinks(
    page: ReaderPage,
    layouts: List<ChapterLayout>,
    chapter: ParsedBook.Chapter?,
): List<Pair<IntRange, NoteLink>> {
    if (chapter == null) return emptyList()
    val layout = layouts.getOrNull(page.chapterIndex) ?: return emptyList()
    val pageStart = page.chapterOffset
    val pageEnd = pageStart + page.content.length
    return chapter.noteLinks.mapNotNull { link ->
        val paragraphStart = layout.paragraphStarts.getOrNull(link.paragraphIndex) ?: return@mapNotNull null
        val start = maxOf(paragraphStart + link.start, pageStart)
        val end = minOf(paragraphStart + link.end, pageEnd)
        if (end <= start) null else (start - pageStart until end - pageStart) to link
    }
}

// ---------- Кнопки громкости ----------

/**
 * Мост между Activity и читалкой: в постраничном режиме громкость листает страницы.
 * Обработчик живёт, пока читалка на экране; Activity отдаёт ему события первыми.
 */
object ReaderVolumeKeys {
    var handler: ((KeyEvent) -> Boolean)? = null
}

// ---------- Служебные элементы ----------

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Скрывает или показывает системные строки состояния и навигации. */
@Composable
private fun SystemBarsVisible(visible: Boolean) {
    val view = LocalView.current
    DisposableEffect(visible) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            if (visible) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

/** Текущее время для строки состояния, обновляется раз в минуту. */
@Composable
private fun rememberClock(): String {
    var time by remember { mutableStateOf(LocalTime.now().format(clockFormat)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            time = LocalTime.now().format(clockFormat)
        }
    }
    return time
}

// ---------- Экран ----------

@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val factory = remember(bookId) { ReaderViewModelFactory(app, bookId) }
    val viewModel: ReaderViewModel = viewModel(key = "reader-$bookId", factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val parsed = state.parsed
    val error = state.error

    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        error != null -> ErrorView(error, onBack)

        parsed != null -> {
            val title = state.book?.title ?: parsed.title
            val book = state.book
            val file = state.bookFile
            val assets = remember(book, file) {
                if (book != null && file != null) ReaderAssets(book.id, file, book.format) else null
            }
            if (settings.mode == ReadingMode.Pages) {
                PagedReader(title, parsed, settings, state, assets, viewModel, onBack)
            } else {
                ScrolledReader(title, parsed, settings, state, assets, viewModel, onBack)
            }
        }
    }
}

@Composable
private fun ErrorView(message: String, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onBack) { Text("Назад") }
    }
}

// ---------- Режим прокрутки ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ScrolledReader(
    title: String,
    parsed: ParsedBook,
    settings: ReaderSettings,
    state: ReaderUiState,
    assets: ReaderAssets?,
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val flat = remember(parsed) { flatten(parsed) }
    val items = flat.first
    val ranges = flat.second
    val textStyle = bodyTextStyle(settings)

    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val quotes by viewModel.quotes.collectAsStateWithLifecycle()
    val searchState by viewModel.search.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showFonts by remember { mutableStateOf(false) }
    var restored by remember(items) { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }
    var shownNote by remember { mutableStateOf<String?>(null) }
    var pendingBookmark by remember { mutableStateOf<Pair<BookPosition, String>?>(null) }
    val clock = rememberClock()
    val noteNotFound = stringResource(R.string.note_not_found)

    // Выделение живёт в пределах одного абзаца: диапазон символов + номер элемента.
    var selection by remember { mutableStateOf<IntRange?>(null) }
    var selectionItem by remember { mutableStateOf<Int?>(null) }

    val currentItem by remember(items) {
        derivedStateOf { items.getOrNull(listState.firstVisibleItemIndex) }
    }
    val currentPosition = currentItem?.let { BookPosition(it.chapterIndex, it.paragraphIndex) }
    val currentBookmarked = currentPosition != null && bookmarks.any { it.position == currentPosition }

    val selectedText = remember(selection, selectionItem, items) {
        val range = selection ?: return@remember ""
        val text = selectionItem?.let { items.getOrNull(it) }?.text ?: return@remember ""
        text.substringClamped(range.first, range.last + 1)
    }

    fun clearSelection() {
        selection = null
        selectionItem = null
    }

    fun jumpTo(position: BookPosition) {
        clearSelection()
        scope.launch { listState.scrollToItem(position.itemIndex(items)) }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) clearSelection()
        }
    }

    LaunchedEffect(items) {
        if (!restored && items.isNotEmpty()) {
            val target = state.initialPosition?.itemIndex(items)
                ?: state.initialParagraph.coerceIn(0, items.lastIndex)
            listState.scrollToItem(target)
            restored = true
        }
    }

    LaunchedEffect(items) {
        if (items.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { index ->
            delay(700)
            items.getOrNull(index)?.let {
                viewModel.savePosition(
                    BookPosition(it.chapterIndex, it.paragraphIndex),
                    (index + 1).toFloat() / items.size,
                )
            }
        }
    }

    fun saveAndBack() {
        val index = listState.firstVisibleItemIndex
        items.getOrNull(index)?.let {
            viewModel.savePosition(BookPosition(it.chapterIndex, it.paragraphIndex), (index + 1).toFloat() / items.size)
        }
        onBack()
    }
    BackHandler(onBack = ::saveAndBack)

    val fraction = if (items.isEmpty()) 0f else (listState.firstVisibleItemIndex + 1).toFloat() / items.size
    val percentText = formatPercent(fraction)
    val chapterNames = parsed.chapters.mapIndexed { index, chapter ->
        chapter.title ?: stringResource(R.string.chapter_number, index + 1)
    }
    val ticks = ranges.mapIndexedNotNull { index, range ->
        if (range.isEmpty()) null else ChapterTick(range.first.toFloat() / items.size, chapterNames[index])
    }

    fun seek(target: Float) {
        if (items.isEmpty()) return
        val index = (target * items.size).toInt().coerceIn(0, items.lastIndex)
        clearSelection()
        scope.launch { listState.scrollToItem(index) }
    }

    SystemBarsVisible(chromeVisible)

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                if (chromeVisible) {
                    ReaderTopBar(
                        title = title,
                        author = state.book?.author,
                        onLibrary = ::saveAndBack,
                        onSettings = { showSettings = true },
                    )
                }
            },
            bottomBar = {
                if (chromeVisible && items.isNotEmpty()) {
                    ReaderBottomBar(
                        progress = fraction,
                        ticks = ticks,
                        clock = clock,
                        percent = percentText,
                        showClock = settings.showClock,
                        showPercent = settings.showStatus,
                        showProgress = settings.showProgress,
                        bookmarked = currentBookmarked,
                        onSeek = ::seek,
                        onSearch = { showSearch = true },
                        onToggleBookmark = {
                            currentPosition?.let { position ->
                                val existing = bookmarks.firstOrNull { it.position == position }
                                if (existing != null) {
                                    viewModel.deleteBookmark(existing.id)
                                } else {
                                    val preview = currentItem?.let { it.image?.alt ?: previewText(it.text) }.orEmpty()
                                    pendingBookmark = position to preview
                                }
                            }
                        },
                        onNotes = { showNotes = true },
                        onChapters = { showChapters = true },
                        onFonts = { showFonts = true },
                    )
                }
            },
        ) { padding ->
            Box(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            // Долгое нажатие выделяет текст, а не считаетcя тапом.
                            onLongPress = {},
                            onTap = { offset ->
                                if (selection != null) {
                                    clearSelection()
                                } else if (offset.x > size.width * 0.3f && offset.x < size.width * 0.7f) {
                                    chromeVisible = !chromeVisible
                                }
                            },
                        )
                    },
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .paperTexture(settings.texture, MaterialTheme.colorScheme.onBackground),
                    contentPadding = PaddingValues(
                        horizontal = settings.pageMarginHorizontal.dp,
                        vertical = settings.pageMarginVertical.dp,
                    ),
                ) {
                    items(items.size) { index ->
                        val item = items[index]
                        when (item.kind) {
                            ItemKind.Paragraph -> SelectableReaderText(
                                text = AnnotatedString(item.text),
                                style = textStyle,
                                modifier = Modifier
                                    .padding(
                                        vertical = (settings.fontSizeSp * settings.lineHeight *
                                            settings.paragraphGap / 2).dp,
                                    )
                                    .fillMaxWidth(),
                                searchQuery = searchState.query,
                                selection = if (selectionItem == index) selection else null,
                                linkRanges = item.noteLinks.map { it.range to it },
                                noteSuperscript = settings.noteDisplay == NoteDisplay.Superscript,
                                onSelectionStart = { range ->
                                    selectionItem = index
                                    selection = range
                                },
                                onSelectionChange = { range ->
                                    if (selectionItem == index) selection = range
                                },
                                onTap = { _, _, note ->
                                    when {
                                        note != null -> scope.openNote(note, assets, noteNotFound) { shownNote = it }
                                        selection != null -> clearSelection()
                                        else -> chromeVisible = !chromeVisible
                                    }
                                },
                            )

                            ItemKind.Heading -> Text(
                                item.text,
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = settings.font.family),
                                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
                            )

                            ItemKind.Spacer -> Spacer(Modifier.height(settings.fontSizeSp.dp))

                            ItemKind.Image -> {
                                val image = item.image
                                val book = assets
                                if (image != null && book != null) {
                                    BoxWithConstraints(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val imageHeight = minOf(maxWidth / image.aspectRatio, 480.dp)
                                        BookImageView(
                                            bookId = book.bookId,
                                            file = book.file,
                                            format = book.format,
                                            image = image,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(imageHeight),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedText.isNotBlank()) {
            SelectionActionBar(
                text = selectedText,
                onCopy = {
                    clipboard.setText(AnnotatedString(selectedText))
                    clearSelection()
                },
                onQuote = {
                    val item = selectionItem?.let { items.getOrNull(it) }
                    if (item != null) {
                        viewModel.addQuote(BookPosition(item.chapterIndex, item.paragraphIndex), selectedText)
                    }
                    clearSelection()
                },
                onShare = {
                    shareText(context, selectedText)
                    clearSelection()
                },
                onDismiss = ::clearSelection,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }

        if (!chromeVisible) {
            ReaderFullscreenOverlay(
                progress = fraction,
                ticks = ticks,
                clock = clock.takeIf { settings.fullscreenClock },
                percent = percentText.takeIf { settings.fullscreenProgress },
                showProgress = settings.fullscreenProgress,
                onSeek = ::seek,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (showFonts) {
        FontSheet(settings, viewModel, onDismiss = { showFonts = false })
    }
    shownNote?.let { note ->
        NoteSheet(
            text = note,
            onQuote = { quote -> currentPosition?.let { viewModel.addQuote(it, quote) } },
            onDismiss = { shownNote = null },
        )
    }
    pendingBookmark?.let { (position, defaultName) ->
        BookmarkNameDialog(
            defaultName = defaultName,
            onConfirm = { name ->
                viewModel.toggleBookmark(position, name)
                pendingBookmark = null
            },
            onDismiss = { pendingBookmark = null },
        )
    }
    if (showSettings) {
        SettingsSheet(settings, viewModel, onDismiss = { showSettings = false })
    }
    if (showChapters) {
        ChaptersSheet(
            titles = parsed.chapters.map { it.title },
            onSelect = { index ->
                showChapters = false
                ranges.getOrNull(index)?.let { range -> scope.launch { listState.scrollToItem(range.first) } }
            },
            onDismiss = { showChapters = false },
        )
    }
    if (showNotes) {
        NotesSheet(
            chapterTitles = parsed.chapters.map { it.title },
            bookmarks = bookmarks,
            quotes = quotes,
            onJump = { position ->
                showNotes = false
                jumpTo(position)
            },
            onDeleteBookmark = viewModel::deleteBookmark,
            onDeleteQuote = viewModel::deleteQuote,
            onDismiss = { showNotes = false },
        )
    }
    if (showSearch) {
        SearchSheet(
            state = searchState,
            chapterTitles = parsed.chapters.map { it.title },
            onQueryChange = viewModel::setSearchQuery,
            onJump = { match ->
                showSearch = false
                jumpTo(BookPosition(match.chapterIndex, match.paragraphIndex))
            },
            onDismiss = { showSearch = false },
        )
    }
}

/**
 * Текст с выделением: долгое нажатие выбирает слово, протяжка расширяет фрагмент.
 * Выделенный диапазон подсвечивается, а панель действий показывает сама читалка.
 */
@Composable
internal fun SelectableReaderText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    searchQuery: String,
    selection: IntRange?,
    linkRanges: List<Pair<IntRange, NoteLink>> = emptyList(),
    noteSuperscript: Boolean = false,
    onSelectionStart: (IntRange) -> Unit,
    onSelectionChange: (IntRange) -> Unit,
    onTap: ((offset: Int, position: Offset, note: String?) -> Unit)? = null,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val searchColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val selectionColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
    val linkColor = MaterialTheme.colorScheme.primary

    // Жесты живут дольше одной композиции: внутри pointerInput нельзя читать
    // устаревшие захваченные значения (колбэк меняется при пересчёте страниц),
    // поэтому держим его в rememberUpdatedState.
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnSelectionStart by rememberUpdatedState(onSelectionStart)
    val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)

    val displayed = remember(text, searchQuery, selection, linkRanges, noteSuperscript, searchColor, selectionColor, linkColor) {
        text
            .withHighlights(highlightRanges(text.text, searchQuery), searchColor)
            .withLinks(linkRanges, linkColor, noteSuperscript)
            .withHighlights(selection?.let { listOf(it) } ?: emptyList(), selectionColor)
    }

    Box(modifier) {
        Text(
            text = displayed,
            style = style,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(text.text) {
                    var anchor = 0
                    detectDragGesturesAfterLongPress(
                        onDragStart = { position ->
                            val result = layout ?: return@detectDragGesturesAfterLongPress
                            if (text.isEmpty()) return@detectDragGesturesAfterLongPress
                            val offset = result.getOffsetForPosition(position).coerceIn(0, text.length - 1)
                            val word = result.getWordBoundary(offset)
                            anchor = word.start
                            if (word.length > 0) currentOnSelectionStart(word.start until word.end)
                        },
                        onDrag = { change, _ ->
                            val result = layout ?: return@detectDragGesturesAfterLongPress
                            val offset = result.getOffsetForPosition(change.position).coerceIn(0, text.length)
                            val from = minOf(anchor, offset)
                            val to = maxOf(anchor, offset)
                            if (to > from) currentOnSelectionChange(from until to)
                        },
                    )
                }
                .then(
                    if (onTap != null) {
                        Modifier.pointerInput(text.text) {
                            detectTapGestures(
                                // Долгое нажатие уже обрабатывает выделение.
                                onLongPress = {},
                                onTap = { position ->
                                    val result = layout ?: return@detectTapGestures
                                    val offset = result.getOffsetForPosition(position)
                                    // Аннотацию берём из самого нарисованного текста:
                                    // она всегда совпадает с видимой ссылкой. У края глифа
                                    // getOffsetForPosition может вернуть соседний символ,
                                    // поэтому заглядываем на один в обе стороны.
                                    val annotations = result.layoutInput.text
                                    val note = listOf(offset, offset - 1, offset + 1)
                                        .firstNotNullOfOrNull { o ->
                                            annotations.getStringAnnotations(NOTE_ANNOTATION_TAG, o, o)
                                                .firstOrNull()
                                                ?.item
                                        }
                                    currentOnTap?.invoke(offset, position, note)
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
            onTextLayout = { layout = it },
        )

        val result = layout
        val range = selection
        if (result != null && range != null && !range.isEmpty()) {
            val maxIndex = text.length - 1
            val startBox = result.getBoundingBox(range.first.coerceIn(0, maxIndex))
            val endBox = result.getBoundingBox(range.last.coerceIn(0, maxIndex))
            val color = MaterialTheme.colorScheme.primary
            SelectionHandle(anchor = Offset(startBox.left, startBox.bottom), color = color) { position ->
                val offset = result.getOffsetForPosition(position).coerceIn(0, text.length)
                val newStart = offset.coerceAtMost(range.last).coerceAtLeast(0)
                if (newStart != range.first) currentOnSelectionChange(newStart until range.last + 1)
            }
            SelectionHandle(anchor = Offset(endBox.right, endBox.bottom), color = color) { position ->
                val offset = result.getOffsetForPosition(position).coerceIn(0, text.length)
                val newEnd = offset.coerceAtLeast(range.first + 1).coerceAtMost(text.length)
                if (newEnd != range.last + 1) currentOnSelectionChange(range.first until newEnd)
            }
        }
    }
}

/** Кружок-ручка у края выделения: его можно тянуть, чтобы поправить границу. */
@Composable
private fun SelectionHandle(anchor: Offset, color: Color, onDrag: (Offset) -> Unit) {
    val touchSize = 32.dp
    val touchPx = with(LocalDensity.current) { touchSize.toPx() }
    val radiusPx = with(LocalDensity.current) { 7.dp.toPx() }
    // Ручка висит чуть ниже строки, центр кружка — в точке [anchor] + отступ вниз.
    val stem = with(LocalDensity.current) { 10.dp.toPx() }
    val topLeft = Offset(anchor.x - touchPx / 2, anchor.y + stem - touchPx / 2)
    val currentTopLeft by rememberUpdatedState(topLeft)
    val currentOnDrag by rememberUpdatedState(onDrag)

    Box(
        Modifier
            .offset { IntOffset(currentTopLeft.x.roundToInt(), currentTopLeft.y.roundToInt()) }
            .size(touchSize)
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    currentOnDrag(currentTopLeft + change.position)
                }
            },
    ) {
        Canvas(Modifier.size(touchSize)) {
            drawCircle(color = color, radius = radiusPx, center = Offset(touchPx / 2, touchPx / 2))
        }
    }
}

// ---------- Постраничный режим ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PagedReader(
    title: String,
    parsed: ParsedBook,
    settings: ReaderSettings,
    state: ReaderUiState,
    assets: ReaderAssets?,
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
) {
    val screenDensity = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val textStyle = bodyTextStyle(settings)
    val headingSize = (settings.fontSizeSp * 1.35f).sp
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val quotes by viewModel.quotes.collectAsStateWithLifecycle()
    val searchState by viewModel.search.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showFonts by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }
    var shownNote by remember { mutableStateOf<String?>(null) }
    var pendingBookmark by remember { mutableStateOf<Pair<BookPosition, String>?>(null) }
    val clock = rememberClock()
    val noteNotFound = stringResource(R.string.note_not_found)

    var pages by remember { mutableStateOf<List<ReaderPage>>(emptyList()) }
    val pagerState = rememberPagerState { pages.size }
    var restored by remember { mutableStateOf(false) }
    var paginating by remember { mutableStateOf(false) }
    // Защита от устаревших результатов, если разбивка перезапустилась.
    val paginationRun = remember { AtomicInteger() }

    val layouts = remember(parsed, settings.paragraphGap, settings.firstLineIndent) {
        layoutBook(parsed, indentFor(settings), settings.paragraphGap)
    }
    val chapterTexts = remember(parsed, headingSize, settings.paragraphGap, settings.firstLineIndent) {
        parsed.chapters.map {
            layoutChapter(it, indentFor(settings), settings.paragraphGap).toAnnotatedString(headingSize)
        }
    }

    var selection by remember { mutableStateOf<IntRange?>(null) }
    var selectionPage by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(pagerState.currentPage) {
        selection = null
        selectionPage = null
    }

    fun turnPage(delta: Int) {
        if (pages.isEmpty()) return
        val target = (pagerState.currentPage + delta).coerceIn(0, pages.lastIndex)
        if (target != pagerState.currentPage) scope.launch { pagerState.animateScrollToPage(target) }
    }

    /** Сохраняет точную позицию страницы: главу, абзац и смещение в тексте главы. */
    fun saveCurrentPage(page: Int = pagerState.currentPage) {
        pages.getOrNull(page)?.let { p ->
            val paragraph = layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0
            viewModel.savePagePosition(
                BookPosition(p.chapterIndex, paragraph, p.chapterOffset),
                (page + 1).toFloat() / pages.size,
            )
        }
    }

    val currentPage = pages.getOrNull(pagerState.currentPage)
    val currentPosition = currentPage?.position(layouts)
    val currentBookmarked = currentPosition != null && bookmarks.any { it.position == currentPosition }

    val selectedText = remember(selection, selectionPage, pages) {
        val range = selection ?: return@remember ""
        val page = selectionPage?.let { pages.getOrNull(it) } ?: return@remember ""
        page.content.text.substringClamped(range.first, range.last + 1)
    }

    fun clearSelection() {
        selection = null
        selectionPage = null
    }

    fun jumpTo(position: BookPosition) {
        if (pages.isEmpty()) return
        clearSelection()
        scope.launch { pagerState.scrollToPage(position.pageIndex(pages, layouts)) }
    }

    LaunchedEffect(pages, paginating) {
        if (!restored && !paginating && pages.isNotEmpty()) {
            val target = state.initialPagePosition?.let { position ->
                if (position.offset > 0) pageAt(pages, position.chapterIndex, position.offset)
                else position.pageIndex(pages, layouts)
            } ?: state.initialPage.coerceIn(0, pages.lastIndex)
            pagerState.scrollToPage(target)
            restored = true
        }
    }

    LaunchedEffect(pages) {
        if (pages.isEmpty()) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage }.collectLatest { page ->
            delay(700)
            saveCurrentPage(page)
        }
    }

    // После пересчёта страниц возвращаемся к тому же тексту, а не к тому же номеру страницы.
    // Сама разбивка идёт в фоне: на большой книге она занимает заметное время.
    // Кнопки громкости листают страницы, пока не открыта ни одна шторка.
    val sheetOpen = showSettings || showChapters || showNotes || showSearch
    DisposableEffect(sheetOpen) {
        if (!sheetOpen) {
            ReaderVolumeKeys.handler = { event ->
                when {
                    event.keyCode != KeyEvent.KEYCODE_VOLUME_UP &&
                        event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN -> false

                    event.action == KeyEvent.ACTION_DOWN -> {
                        if (event.repeatCount == 0) {
                            turnPage(if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) -1 else 1)
                        }
                        true
                    }

                    event.action == KeyEvent.ACTION_UP -> true
                    else -> false
                }
            }
        }
        onDispose { ReaderVolumeKeys.handler = null }
    }

    fun saveAndBack() {
        saveCurrentPage()
        onBack()
    }
    BackHandler(onBack = ::saveAndBack)

    val percent = if (pages.isEmpty()) 0f else (pagerState.currentPage + 1).toFloat() / pages.size
    val percentText = formatPercent(percent)
    val chapterNames = parsed.chapters.mapIndexed { index, chapter ->
        chapter.title ?: stringResource(R.string.chapter_number, index + 1)
    }
    val chapterFirstPage = remember(pages) {
        val map = mutableMapOf<Int, Int>()
        pages.forEachIndexed { index, page -> map.putIfAbsent(page.chapterIndex, index) }
        map
    }
    val ticks = chapterFirstPage.entries
        .sortedBy { it.value }
        .map { (chapter, page) -> ChapterTick(page.toFloat() / pages.size, chapterNames[chapter]) }

    fun seek(target: Float) {
        if (pages.isEmpty()) return
        clearSelection()
        scope.launch { pagerState.scrollToPage((target * pages.size).toInt().coerceIn(0, pages.lastIndex)) }
    }

    SystemBarsVisible(chromeVisible)

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                if (chromeVisible) {
                    ReaderTopBar(
                        title = title,
                        author = state.book?.author,
                        onLibrary = ::saveAndBack,
                        onSettings = { showSettings = true },
                    )
                }
            },
            bottomBar = {
                if (chromeVisible && pages.isNotEmpty()) {
                    ReaderBottomBar(
                        progress = percent,
                        ticks = ticks,
                        clock = clock,
                        percent = percentText,
                        showClock = settings.showClock,
                        showPercent = settings.showStatus,
                        showProgress = settings.showProgress,
                        bookmarked = currentBookmarked,
                        onSeek = ::seek,
                        onSearch = { showSearch = true },
                        onToggleBookmark = {
                            currentPosition?.let { position ->
                                val existing = bookmarks.firstOrNull { it.position == position }
                                if (existing != null) {
                                    viewModel.deleteBookmark(existing.id)
                                } else {
                                    val preview = currentPage?.let { page ->
                                        page.image?.alt ?: previewText(page.content.text)
                                    }.orEmpty()
                                    pendingBookmark = position to preview
                                }
                            }
                        },
                        onNotes = { showNotes = true },
                        onChapters = { showChapters = true },
                        onFonts = { showFonts = true },
                    )
                }
            },
        ) { padding ->
            BoxWithConstraints(
                Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) {
                val widthPx = with(screenDensity) {
                    (maxWidth - (settings.pageMarginHorizontal * 2).dp).toPx().toInt()
                }
                val heightPx = with(screenDensity) {
                    (maxHeight - (settings.pageMarginVertical * 2).dp).toPx().toInt()
                }
                val textWidthPx = with(screenDensity) {
                    (maxWidth - (settings.pageMarginHorizontal * 2).dp).toPx()
                }

                LaunchedEffect(
                    parsed,
                    settings.fontSizeSp,
                    settings.lineHeight,
                    settings.font,
                    settings.align,
                    settings.hyphenation,
                    widthPx,
                    heightPx,
                ) {
                    if (widthPx <= 0 || heightPx <= 0) return@LaunchedEffect
                    val run = paginationRun.incrementAndGet()
                    val anchor = if (restored) {
                        pages.getOrNull(pagerState.currentPage)?.let { it.chapterIndex to it.chapterOffset }
                    } else {
                        null
                    }

                    // Разбивка зависит только от книги, настроек и размеров экрана:
                    // если такой вариант уже считали, берём его из памяти или с диска.
                    val bookId = assets?.bookId ?: "unknown"
                    val fingerprint = pageFingerprint(
                        bookId = bookId,
                        fileSize = assets?.file?.length() ?: 0L,
                        fileModified = assets?.file?.lastModified() ?: 0L,
                        settings = settings,
                        width = widthPx,
                        height = heightPx,
                    )
                    val cached = PageMemoryCache.get(fingerprint) ?: withContext(Dispatchers.IO) {
                        viewModel.pageCache.read(bookId, fingerprint)
                    }?.map { it.toReaderPage(parsed, chapterTexts) }?.also {
                        PageMemoryCache.put(fingerprint, it)
                    }

                    if (cached != null) {
                        pages = cached
                        paginating = false
                        if (anchor != null) {
                            pagerState.scrollToPage(pageAt(cached, anchor.first, anchor.second))
                        }
                        return@LaunchedEffect
                    }

                    paginating = true
                    val result = withContext(Dispatchers.Default) {
                        paginateBook(
                            parsed.chapters, measurer, widthPx, heightPx, textStyle, headingSize,
                            indent = indentFor(settings),
                            paragraphGap = settings.paragraphGap,
                        ) { partial ->
                            // Постепенно показываем только первую разбивку: при пересчёте
                            // нельзя подменять текст под читателем, ждём готового результата.
                            if (!restored && paginationRun.get() == run) pages = partial
                        }
                    }
                    if (paginationRun.get() == run) {
                        pages = result
                        paginating = false
                        if (anchor != null) {
                            pagerState.scrollToPage(pageAt(result, anchor.first, anchor.second))
                        }
                        PageMemoryCache.put(fingerprint, result)
                        withContext(Dispatchers.IO) {
                            viewModel.pageCache.write(bookId, fingerprint, result.map { it.toCachedPage() })
                        }
                    }
                }

                val position by remember {
                    derivedStateOf { pagerState.currentPage + pagerState.currentPageOffsetFraction }
                }

                HorizontalPager(state = pagerState) { page ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    // Долгое нажатие выделяет текст, а не считаетcя тапом.
                                    onLongPress = {},
                                    onTap = { offset ->
                                        if (selection != null) {
                                            clearSelection()
                                        } else {
                                            when {
                                                offset.x < size.width * 0.3f -> turnPage(-1)
                                                offset.x > size.width * 0.7f -> turnPage(1)
                                                else -> chromeVisible = !chromeVisible
                                            }
                                        }
                                    },
                                )
                            }
                            .graphicsLayer {
                                if (settings.pageTurn == PageTurn.Flip) {
                                    val turned = position - page
                                    rotationY = (-90f * turned).coerceIn(-90f, 90f)
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    cameraDistance = 16f * density
                                    alpha = 1f - abs(turned).coerceIn(0f, 1f)
                                }
                            }
                            .paperTexture(settings.texture, MaterialTheme.colorScheme.onBackground)
                            .padding(
                                horizontal = settings.pageMarginHorizontal.dp,
                                vertical = settings.pageMarginVertical.dp,
                            ),
                    ) {
                        val pageData = pages.getOrNull(page)
                        val image = pageData?.image
                        val book = assets
                        if (image != null && book != null) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BookImageView(
                                    bookId = book.bookId,
                                    file = book.file,
                                    format = book.format,
                                    image = image,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else {
                            val linksOnPage = pageData?.let {
                                pageLinks(it, layouts, parsed.chapters.getOrNull(it.chapterIndex))
                            } ?: emptyList()
                            SelectableReaderText(
                                text = pageData?.content ?: AnnotatedString(""),
                                style = textStyle,
                                modifier = Modifier.fillMaxWidth(),
                                searchQuery = searchState.query,
                                selection = if (selectionPage == page) selection else null,
                                linkRanges = linksOnPage,
                                noteSuperscript = settings.noteDisplay == NoteDisplay.Superscript,
                                onSelectionStart = { range ->
                                    selectionPage = page
                                    selection = range
                                },
                                onSelectionChange = { range ->
                                    if (selectionPage == page) selection = range
                                },
                                onTap = { _, position, note ->
                                    when {
                                        note != null -> scope.openNote(note, assets, noteNotFound) { shownNote = it }
                                        position.x < textWidthPx * 0.3f -> turnPage(-1)
                                        position.x > textWidthPx * 0.7f -> turnPage(1)
                                        else -> chromeVisible = !chromeVisible
                                    }
                                },
                            )
                        }
                    }
                }

                if (paginating) {
                    // Разбивка идёт в фоне: показываем, что книга ещё обрабатывается.
                    LinearProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                    )
                }
            }
        }

        if (selectedText.isNotBlank()) {
            SelectionActionBar(
                text = selectedText,
                onCopy = {
                    clipboard.setText(AnnotatedString(selectedText))
                    clearSelection()
                },
                onQuote = {
                    val page = selectionPage?.let { pages.getOrNull(it) }
                    val range = selection
                    if (page != null && range != null) {
                        val paragraph = layouts.getOrNull(page.chapterIndex)
                            ?.paragraphAt(page.chapterOffset + range.first) ?: 0
                        viewModel.addQuote(BookPosition(page.chapterIndex, paragraph), selectedText)
                    }
                    clearSelection()
                },
                onShare = {
                    shareText(context, selectedText)
                    clearSelection()
                },
                onDismiss = ::clearSelection,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
    }

    if (showSettings) {
        SettingsSheet(settings, viewModel, onDismiss = { showSettings = false })
    }
    if (showChapters) {
        ChaptersSheet(
            titles = parsed.chapters.map { it.title },
            onSelect = { chapterIndex ->
                showChapters = false
                chapterFirstPage[chapterIndex]?.let { page -> scope.launch { pagerState.scrollToPage(page) } }
            },
            onDismiss = { showChapters = false },
        )
    }
    if (showNotes) {
        NotesSheet(
            chapterTitles = parsed.chapters.map { it.title },
            bookmarks = bookmarks,
            quotes = quotes,
            onJump = { position ->
                showNotes = false
                jumpTo(position)
            },
            onDeleteBookmark = viewModel::deleteBookmark,
            onDeleteQuote = viewModel::deleteQuote,
            onDismiss = { showNotes = false },
        )
    }
    if (showSearch) {
        SearchSheet(
            state = searchState,
            chapterTitles = parsed.chapters.map { it.title },
            onQueryChange = viewModel::setSearchQuery,
            onJump = { match ->
                showSearch = false
                jumpTo(BookPosition(match.chapterIndex, match.paragraphIndex))
            },
            onDismiss = { showSearch = false },
        )
    }
    shownNote?.let { note ->
        NoteSheet(
            text = note,
            onQuote = { quote ->
                pages.getOrNull(pagerState.currentPage)?.let { page ->
                    viewModel.addQuote(page.position(layouts), quote)
                }
            },
            onDismiss = { shownNote = null },
        )
    }
    pendingBookmark?.let { (position, defaultName) ->
        BookmarkNameDialog(
            defaultName = defaultName,
            onConfirm = { name ->
                viewModel.toggleBookmark(position, name)
                pendingBookmark = null
            },
            onDismiss = { pendingBookmark = null },
        )
    }
}

// ---------- Общие части ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsSheet(settings: ReaderSettings, viewModel: ReaderViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Настройки чтения", style = MaterialTheme.typography.headlineSmall)
            Text("Режим чтения", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadingMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.mode == mode,
                        onClick = { viewModel.setMode(mode) },
                        label = { Text(mode.label()) },
                    )
                }
            }

            if (settings.mode == ReadingMode.Pages) {
                Text("Перелистывание", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageTurn.entries.forEach { turn ->
                        FilterChip(
                            selected = settings.pageTurn == turn,
                            onClick = { viewModel.setPageTurn(turn) },
                            label = { Text(turn.label()) },
                        )
                    }
                }
            }

            HorizontalDivider()
            Text(stringResource(R.string.status_bar), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.status_clock), Modifier.weight(1f))
                Switch(checked = settings.showClock, onCheckedChange = viewModel::setShowClock)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.status_counter), Modifier.weight(1f))
                Switch(checked = settings.showStatus, onCheckedChange = viewModel::setShowStatus)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.status_progress), Modifier.weight(1f))
                Switch(checked = settings.showProgress, onCheckedChange = viewModel::setShowProgress)
            }
            Text(
                stringResource(R.string.fullscreen_elements),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.status_clock), Modifier.weight(1f))
                Switch(
                    checked = settings.fullscreenClock,
                    onCheckedChange = viewModel::setFullscreenClock,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.status_progress), Modifier.weight(1f))
                Switch(
                    checked = settings.fullscreenProgress,
                    onCheckedChange = viewModel::setFullscreenProgress,
                )
            }
            Text(
                stringResource(R.string.status_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()

            Text("Поля страницы", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Слева и справа", Modifier.weight(1f))
                Slider(
                    value = settings.pageMarginHorizontal,
                    onValueChange = viewModel::setPageMarginHorizontal,
                    valueRange = 8f..40f,
                    modifier = Modifier.weight(1.4f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Сверху и снизу", Modifier.weight(1f))
                Slider(
                    value = settings.pageMarginVertical,
                    onValueChange = viewModel::setPageMarginVertical,
                    valueRange = 8f..40f,
                    modifier = Modifier.weight(1.4f),
                )
            }

            Text("Абзацы", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Плотно", 1 to "Обычно", 2 to "Свободно").forEach { (value, label) ->
                    FilterChip(
                        selected = settings.paragraphGap == value,
                        onClick = { viewModel.setParagraphGap(value) },
                        label = { Text(label) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Красная строка", Modifier.weight(1f))
                Switch(checked = settings.firstLineIndent, onCheckedChange = viewModel::setFirstLineIndent)
            }

            Text(
                stringResource(R.string.note_display),
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NoteDisplay.entries.forEach { display ->
                    FilterChip(
                        selected = settings.noteDisplay == display,
                        onClick = { viewModel.setNoteDisplay(display) },
                        label = {
                            Text(
                                when (display) {
                                    NoteDisplay.Superscript -> stringResource(R.string.note_display_superscript)
                                    NoteDisplay.Brackets -> stringResource(R.string.note_display_brackets)
                                    NoteDisplay.Hidden -> stringResource(R.string.note_display_hidden)
                                },
                            )
                        },
                    )
                }
            }
            HorizontalDivider()

            Text("При запуске открывать", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StartScreen.entries.forEach { screen ->
                    FilterChip(
                        selected = settings.startScreen == screen,
                        onClick = { viewModel.setStartScreen(screen) },
                        label = {
                            Text(if (screen == StartScreen.Library) "Библиотеку" else "Последнюю книгу")
                        },
                    )
                }
            }
            HorizontalDivider()

            Text("Фон", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperTexture.entries.forEach { texture ->
                    FilterChip(
                        selected = settings.texture == texture,
                        onClick = { viewModel.setTexture(texture) },
                        label = { Text(texture.label()) },
                    )
                }
            }

            Text("Шрифт", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderFont.entries.forEach { font ->
                    FilterChip(
                        selected = settings.font == font,
                        onClick = { viewModel.setFont(font) },
                        label = { Text(font.label()) },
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
                Slider(
                    value = settings.lineHeight,
                    onValueChange = viewModel::setLineHeight,
                    valueRange = 1.1f..2.2f,
                    modifier = Modifier.weight(1.6f),
                )
            }

            Text("Выравнивание", style = MaterialTheme.typography.titleMedium)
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
                Text("Переносы слов", Modifier.weight(1f))
                Switch(checked = settings.hyphenation, onCheckedChange = viewModel::setHyphenation)
            }

            Text("Тема", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderTheme.entries.forEach { theme ->
                    FilterChip(
                        selected = settings.theme == theme,
                        onClick = { viewModel.setTheme(theme) },
                        label = { Text(theme.label()) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChaptersSheet(titles: List<String?>, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(Modifier.fillMaxWidth()) {
            items(titles.size) { index ->
                ListItem(
                    headlineContent = { Text(titles[index] ?: "Глава ${index + 1}") },
                    modifier = Modifier
                        .clickable { onSelect(index) }
                        .padding(horizontal = 4.dp),
                )
                HorizontalDivider()
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------- Стили ----------

/** Отступ красной строки для постраничного текста (2 em). */
private fun indentFor(settings: ReaderSettings): String =
    if (settings.firstLineIndent) "\u2003\u2003" else ""

@Composable
private fun bodyTextStyle(settings: ReaderSettings): TextStyle = MaterialTheme.typography.bodyLarge.copy(
    fontSize = settings.fontSizeSp.sp,
    lineHeight = (settings.fontSizeSp * settings.lineHeight).sp,
    fontFamily = settings.font.family,
    textAlign = settings.align.textAlign(),
    lineBreak = if (settings.hyphenation) LineBreak.Paragraph else LineBreak.Simple,
    // В постраничном режиме красную строку даёт сам текст главы (layoutChapter),
    // иначе она сдвигала бы первую строку каждой страницы-продолжения.
    textIndent = if (settings.firstLineIndent && settings.mode == ReadingMode.Scroll) {
        TextIndent(firstLine = (settings.fontSizeSp * 2f).sp)
    } else {
        TextIndent.None
    },
)

private val ReaderFont.family: FontFamily
    get() = when (this) {
        ReaderFont.Sans -> FontFamily.SansSerif
        ReaderFont.Serif -> FontFamily.Serif
        ReaderFont.Mono -> FontFamily.Monospace
    }

private fun ReaderAlign.textAlign(): TextAlign = when (this) {
    ReaderAlign.Start -> TextAlign.Start
    ReaderAlign.Justify -> TextAlign.Justify
    ReaderAlign.Center -> TextAlign.Center
}

private fun ReaderTheme.label(): String = when (this) {
    ReaderTheme.System -> "Система"
    ReaderTheme.Light -> "Светлая"
    ReaderTheme.Sepia -> "Сепия"
    ReaderTheme.Dark -> "Тёмная"
}

private fun ReadingMode.label(): String = when (this) {
    ReadingMode.Scroll -> "Прокрутка"
    ReadingMode.Pages -> "Страницы"
}

private fun PageTurn.label(): String = when (this) {
    PageTurn.Slide -> "Слайд"
    PageTurn.Flip -> "Листание"
}

private fun PaperTexture.label(): String = when (this) {
    PaperTexture.None -> "Нет"
    PaperTexture.Paper -> "Бумага"
    PaperTexture.Kraft -> "Крафт"
    PaperTexture.Linen -> "Лён"
}

internal fun ReaderFont.label(): String = when (this) {
    ReaderFont.Sans -> "Без засечек"
    ReaderFont.Serif -> "С засечками"
    ReaderFont.Mono -> "Моно"
}

internal fun ReaderAlign.label(): String = when (this) {
    ReaderAlign.Start -> "Слева"
    ReaderAlign.Justify -> "По ширине"
    ReaderAlign.Center -> "Центр"
}
