package com.reader.app.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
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
import com.reader.app.data.ProgressDisplay
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderFontWeight
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingMode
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

private enum class ItemKind { Heading, Subheading, Paragraph, Spacer, Image }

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
        items += ReaderItem(chapter.title.orEmpty(), ItemKind.Heading, chapterIndex, 0)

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
        val headingSet = chapter.headingParagraphs.toSet()
        chapter.paragraphs.forEachIndexed { paragraphIndex, paragraph ->
            val links = chapter.noteLinks.filter { it.paragraphIndex == paragraphIndex }
            items += if (paragraph.isBlank()) {
                ReaderItem("", ItemKind.Spacer, chapterIndex, paragraphIndex, noteLinks = links)
            } else {
                ReaderItem(
                    paragraph,
                    if (paragraphIndex in headingSet) ItemKind.Subheading else ItemKind.Paragraph,
                    chapterIndex,
                    paragraphIndex,
                    noteLinks = links,
                )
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

/** Двухпальцевый щипок меняет размер шрифта после завершения жеста. */
@Composable
private fun Modifier.pinchToZoom(onZoom: (Float) -> Unit): Modifier {
    val callback = rememberUpdatedState(onZoom)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var zoom = 1f
            do {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } >= 2) {
                    val factor = event.calculateZoom()
                    if (factor != 1f) {
                        zoom *= factor
                        event.changes.forEach { it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
            if (zoom != 1f && zoom.isFinite() && zoom > 0f) {
                callback.value(zoom)
            }
        }
    }
}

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

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Яркость окна приложения: null — вернуть системную. */
internal fun applyScreenBrightness(context: Context, value: Float?) {
    val window = context.findActivity()?.window ?: return
    window.attributes = window.attributes.apply {
        screenBrightness = if (value == null) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            value.coerceIn(0.05f, 1f)
        }
    }
}

/** Скрывает или показывает системные строки состояния и навигации. */
@Composable
private fun SystemBarsVisible(visible: Boolean) {
    val view = LocalView.current
    val controller = remember(view) {
        view.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
    }
    // При уходе с экрана чтения возвращаем системные панели.
    DisposableEffect(controller) {
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LaunchedEffect(controller, visible) {
        if (controller != null) {
            if (visible) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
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
fun ReaderScreen(bookId: String, onBack: () -> Unit, startPosition: BookPosition? = null) {
    val app = LocalContext.current.applicationContext as Application
    val factory = remember(bookId, startPosition) { ReaderViewModelFactory(app, bookId, startPosition) }
    val viewModel: ReaderViewModel = viewModel(key = "reader-$bookId", factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val kosyncSettings by viewModel.kosyncSettings.collectAsStateWithLifecycle()
    var showSync by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val cornerInset = rememberRoundedCornerInsets().bottomHorizontal

    // Яркость и режим «не гасить экран» действуют только на экране чтения.
    LaunchedEffect(settings.screenBrightness) {
        applyScreenBrightness(context, settings.screenBrightness.takeIf { it >= 0f })
    }
    DisposableEffect(Unit) {
        onDispose { applyScreenBrightness(context, null) }
    }
    DisposableEffect(settings.keepScreenOn) {
        val window = context.findActivity()?.window
        if (settings.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    val parsed = state.parsed
    val error = state.error

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Фон и текстура привязаны ко всему окну, включая вырез и системные панели.
            .paperTexture(settings.texture, MaterialTheme.colorScheme.onBackground),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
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
            Box(
                Modifier
                    .fillMaxSize()
                    .pinchToZoom { factor ->
                        val newSize = (settings.fontSizeSp * factor).coerceIn(10f, 40f)
                        viewModel.setFontSize(newSize)
                    },
            ) {
                if (settings.mode == ReadingMode.Pages) {
                    PagedReader(
                        title,
                        parsed,
                        settings,
                        state,
                        assets,
                        viewModel,
                        onBack,
                        onSync = { showSync = true },
                        cornerInset = cornerInset,
                    )
                } else {
                    ScrolledReader(
                        title,
                        parsed,
                        settings,
                        state,
                        assets,
                        viewModel,
                        onBack,
                        onSync = { showSync = true },
                        cornerInset = cornerInset,
                    )
                }
            }

            state.syncConflict?.let { conflict ->
                KosyncConflictDialog(
                    conflict = conflict,
                    onUseServer = { viewModel.resolveSyncConflict(true) },
                    onUseLocal = { viewModel.resolveSyncConflict(false) },
                )
            }
            if (showSync && state.syncConflict == null) {
                KosyncSyncDialog(
                    settings = kosyncSettings,
                    syncing = state.syncing,
                    message = state.syncMessage,
                    onToggle = viewModel::setKosyncEnabled,
                    onSync = viewModel::syncNow,
                    onDismiss = {
                        showSync = false
                        viewModel.dismissSyncMessage()
                    },
                )
            }
        }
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

@Composable
private fun SubheadingText(
    text: String,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(22.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f), RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = fontFamily),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Start,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ChapterHeading(
    chapterIndex: Int,
    title: String,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(22.dp)
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.chapter_number, chapterIndex + 1).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp,
            )
        }
        if (title.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = fontFamily),
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Start,
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        )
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
    onSync: () -> Unit,
    cornerInset: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val flat = remember(parsed) { flatten(parsed) }
    val items = flat.first
    val ranges = flat.second
    // Сразу открываем список на нужной позиции: без кадра с началом книги.
    val startIndex = remember {
        viewModel.startPosition(ReadingMode.Scroll)?.itemIndex(items)
            ?: state.initialParagraph.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val textStyle = bodyTextStyle(settings)
    val bookmarkTint = MaterialTheme.colorScheme.tertiary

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

    // Выделение живёт в пределах одного абзаца: диапазон символов + номер элемента.
    var selection by remember { mutableStateOf<IntRange?>(null) }
    var selectionItem by remember { mutableStateOf<Int?>(null) }

    val currentItem by remember(items) {
        derivedStateOf { items.getOrNull(listState.firstVisibleItemIndex) }
    }
    val currentPosition = currentItem?.let { BookPosition(it.chapterIndex, it.paragraphIndex) }
    // Индексы элементов с закладками: для пунктирной полосы и засечек на прогрессбаре.
    val bookmarkedItems = remember(items, bookmarks) {
        bookmarks.map { it.position.itemIndex(items) }.toSet()
    }
    val bookmarkTicks = remember(bookmarkedItems, items.size) {
        if (items.isEmpty()) emptyList() else bookmarkedItems.map { it.toFloat() / items.size }
    }
    // Закладка может стоять на любом абзаце видимого экрана, а не только на первом.
    val visibleBookmark by remember(items, bookmarks) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: return@derivedStateOf null
            val last = visible.lastOrNull()?.index ?: first
            bookmarks.firstOrNull { it.position.itemIndex(items) in first..last }
        }
    }
    val currentBookmarked = visibleBookmark != null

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

    // Якорь позиции: при пересборке списка (например, смена вида сносок) возвращаемся
    // к тому же абзацу, а не к месту открытия книги.
    var anchor by remember { mutableStateOf(viewModel.startPosition(ReadingMode.Scroll)) }

    LaunchedEffect(items) {
        if (items.isEmpty()) return@LaunchedEffect
        val target = anchor?.itemIndex(items)
            ?: state.initialParagraph.coerceIn(0, items.lastIndex)
        listState.scrollToItem(target)
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { index ->
            val item = items.getOrNull(index) ?: return@collectLatest
            val position = BookPosition(item.chapterIndex, item.paragraphIndex)
            val percent = (index + 1).toFloat() / items.size
            anchor = position
            viewModel.trackPosition(position, percent)
            delay(700)
            viewModel.savePosition(position, percent)
        }
    }

    // Переход к позиции с сервера после выбора в конфликте.
    LaunchedEffect(state.jumpTarget, items) {
        val target = state.jumpTarget ?: return@LaunchedEffect
        if (items.isEmpty()) return@LaunchedEffect
        anchor = target
        clearSelection()
        listState.scrollToItem(target.itemIndex(items))
        viewModel.jumpHandled()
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
    val totalPages = remember(parsed) { parsed.estimatedPageCount() }
    val percentText = if (settings.progressDisplay == ProgressDisplay.Pages) {
        progressPagesLabel(fraction, totalPages)
    } else {
        formatPercent(fraction)
    }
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
    // В полноэкранном режиме текст занимает весь экран; под строку прогресса
    // оставляем место, чтобы она не перекрывала текст.
    val fullscreenOverlayVisible = settings.fullscreenClock || settings.fullscreenProgress
    val fullscreenBottom = if (fullscreenOverlayVisible) {
        FullscreenOverlayHeight +
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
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
                        bookmarkTicks = bookmarkTicks,
                        onSeek = ::seek,
                        onSearch = { showSearch = true },
                        onToggleBookmark = {
                            val existing = visibleBookmark
                            if (existing != null) {
                                viewModel.deleteBookmark(existing.id)
                            } else {
                                currentPosition?.let { position ->
                                    val preview = currentItem?.let { it.image?.alt ?: previewText(it.text) }.orEmpty()
                                    pendingBookmark = position to preview
                                }
                            }
                        },
                        onNotes = { showNotes = true },
                        onChapters = { showChapters = true },
                        onSync = onSync,
                        onFonts = { showFonts = true },
                        cornerInset = cornerInset,
                    )
                }
            },
        ) { padding ->
            val contentPadding = if (chromeVisible) padding else PaddingValues(bottom = fullscreenBottom)
            Box(
                Modifier
                    .padding(contentPadding)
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
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = settings.pageMarginHorizontal.dp,
                        vertical = settings.pageMarginVertical.dp,
                    ),
                ) {
                    items(items.size) { index ->
                        val item = items[index]
                        // Пунктирная полоса на полях: у этого элемента есть закладка.
                        val bookmarkModifier = if (index in bookmarkedItems) {
                            Modifier
                                .drawBehind {
                                    drawLine(
                                        color = bookmarkTint.copy(alpha = 0.7f),
                                        start = Offset(1.dp.toPx(), 0f),
                                        end = Offset(1.dp.toPx(), size.height),
                                        strokeWidth = 2.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(
                                            floatArrayOf(10f, 12f),
                                        ),
                                    )
                                }
                                .padding(start = 10.dp)
                        } else {
                            Modifier
                        }
                        when (item.kind) {
                            ItemKind.Paragraph -> SelectableReaderText(
                                text = AnnotatedString(item.text),
                                style = textStyle,
                                modifier = Modifier
                                    .then(bookmarkModifier)
                                    .padding(
                                        vertical = (settings.fontSizeSp * settings.lineHeight *
                                            settings.paragraphGap / 2).dp,
                                    )
                                    .fillMaxWidth(),
                                searchQuery = searchState.query,
                                selection = if (selectionItem == index) selection else null,
                                linkRanges = item.noteLinks.map { it.range to it },
                                noteSuperscript = settings.noteDisplay == NoteDisplay.Superscript,
                                quoteHighlights = remember(quotes, item.text) {
                                    quotes
                                        .filter {
                                            it.position.chapterIndex == item.chapterIndex &&
                                                it.position.paragraphIndex == item.paragraphIndex
                                        }
                                        .mapNotNull { quote ->
                                            quote.resolveRange(item.text)?.let {
                                                QuoteHighlight(it, quote.displayColors)
                                            }
                                        }
                                },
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

                            ItemKind.Heading -> ChapterHeading(
                                chapterIndex = item.chapterIndex,
                                title = item.text,
                                fontFamily = settings.font.family,
                                modifier = bookmarkModifier,
                            )

                            ItemKind.Subheading -> SubheadingText(
                                text = item.text,
                                fontFamily = settings.font.family,
                                modifier = bookmarkModifier,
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
                onQuote = { colors ->
                    val item = selectionItem?.let { items.getOrNull(it) }
                    val range = selection
                    if (item != null && range != null) {
                        viewModel.addQuote(
                            BookPosition(item.chapterIndex, item.paragraphIndex),
                            selectedText,
                            colors,
                            range.first,
                            range.last + 1,
                        )
                    }
                    clearSelection()
                },
                onShare = {
                    shareText(context, selectedText)
                    clearSelection()
                },
                onDismiss = ::clearSelection,
                colorNames = settings.quoteColorNames,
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
                bookmarkTicks = bookmarkTicks,
                modifier = Modifier.align(Alignment.BottomCenter),
                cornerInset = cornerInset,
            )
        }
    }

    if (showFonts) {
        FontSheet(settings, viewModel, onDismiss = { showFonts = false })
    }
    shownNote?.let { note ->
        NoteSheet(
            text = note,
            onQuote = { quote, colors -> currentPosition?.let { viewModel.addQuote(it, quote, colors) } },
            onDismiss = { shownNote = null },
            colorNames = settings.quoteColorNames,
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
        SettingsSheet(
            settings,
            viewModel,
            onDismiss = { showSettings = false },
        )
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
            colorNames = settings.quoteColorNames,
            onRecolorQuote = viewModel::setQuoteColors,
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
    quoteHighlights: List<QuoteHighlight> = emptyList(),
    onSelectionStart: (IntRange) -> Unit,
    onSelectionChange: (IntRange) -> Unit,
    onTap: ((offset: Int, position: Offset, note: String?) -> Unit)? = null,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val searchColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val selectionColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
    val linkColor = MaterialTheme.colorScheme.primary
    val quoteColor = MaterialTheme.colorScheme.primary

    // Жесты живут дольше одной композиции: внутри pointerInput нельзя читать
    // устаревшие захваченные значения (колбэк меняется при пересчёте страниц),
    // поэтому держим его в rememberUpdatedState.
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnSelectionStart by rememberUpdatedState(onSelectionStart)
    val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)

    val displayed = remember(
        text, searchQuery, selection, linkRanges, noteSuperscript,
        searchColor, selectionColor, linkColor, quoteHighlights, quoteColor,
    ) {
        text
            .withQuoteHighlights(quoteHighlights, colorOf = { it.tint(quoteColor) })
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
    onSync: () -> Unit,
    cornerInset: Dp = 0.dp,
) {
    val screenDensity = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val textStyle = bodyTextStyle(settings)
    val headingSize = (settings.fontSizeSp * 1.35f).sp
    val headingColor = MaterialTheme.colorScheme.primary
    val headingBackground = headingColor.copy(alpha = 0.10f)
    val bookmarkTint = MaterialTheme.colorScheme.tertiary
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
    val chapterTexts = remember(
        parsed,
        headingSize,
        settings.paragraphGap,
        settings.firstLineIndent,
        headingColor,
        headingBackground,
    ) {
        parsed.chapters.map {
            layoutChapter(it, indentFor(settings), settings.paragraphGap)
                .toAnnotatedString(headingSize, headingColor, headingBackground)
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
    // Страницы, где есть закладки: ленточка, пунктир и засечки на прогрессбаре.
    val bookmarkPages = remember(pages, layouts, bookmarks) {
        if (pages.isEmpty()) emptySet() else bookmarks.map { it.position.pageIndex(pages, layouts) }.toSet()
    }
    val bookmarkTicks = remember(bookmarkPages, pages.size) {
        if (pages.isEmpty()) emptyList() else bookmarkPages.map { it.toFloat() / pages.size }
    }
    // Закладка может стоять в любом месте страницы, а не только в её начале.
    val currentPageBookmark = if (pages.isEmpty()) {
        null
    } else {
        bookmarks.firstOrNull { it.position.pageIndex(pages, layouts) == pagerState.currentPage }
    }
    val currentBookmarked = currentPageBookmark != null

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
            val start = viewModel.startPosition(ReadingMode.Pages)
            val target = if (start != null) {
                if (start.offset > 0) pageAt(pages, start.chapterIndex, start.offset)
                else start.pageIndex(pages, layouts)
            } else {
                state.initialPage.coerceIn(0, pages.lastIndex)
            }
            pagerState.scrollToPage(target)
            restored = true
        }
    }

    LaunchedEffect(pages, restored) {
        if (!restored || pages.isEmpty()) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage }.collectLatest { page ->
            pages.getOrNull(page)?.let { p ->
                val paragraph = layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0
                viewModel.trackPosition(
                    BookPosition(p.chapterIndex, paragraph, p.chapterOffset),
                    (page + 1).toFloat() / pages.size,
                )
            }
            delay(700)
            saveCurrentPage(page)
        }
    }

    // Переход к позиции с сервера после выбора в конфликте.
    LaunchedEffect(state.jumpTarget, pages) {
        val target = state.jumpTarget ?: return@LaunchedEffect
        if (pages.isEmpty()) return@LaunchedEffect
        clearSelection()
        val page = if (target.offset > 0) {
            pageAt(pages, target.chapterIndex, target.offset)
        } else {
            target.pageIndex(pages, layouts)
        }
        pagerState.scrollToPage(page)
        viewModel.jumpHandled()
    }

    // После пересчёта страниц возвращаемся к тому же тексту, а не к тому же номеру страницы.
    // Сама разбивка идёт в фоне: на большой книге она занимает заметное время.
    // Кнопки громкости листают страницы, пока не открыта ни одна шторка.
    val sheetOpen = showSettings || showChapters || showNotes || showSearch ||
        showFonts || shownNote != null || pendingBookmark != null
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
        if (restored) saveCurrentPage()
        onBack()
    }
    BackHandler(onBack = ::saveAndBack)

    val percent = if (pages.isEmpty()) 0f else (pagerState.currentPage + 1).toFloat() / pages.size
    val percentText = if (settings.progressDisplay == ProgressDisplay.Pages && pages.isNotEmpty()) {
        "${pagerState.currentPage + 1} / ${pages.size}"
    } else {
        formatPercent(percent)
    }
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
    // В полноэкранном режиме текст занимает весь экран; под строку прогресса
    // оставляем место, чтобы она не перекрывала текст.
    val fullscreenOverlayVisible = settings.fullscreenClock || settings.fullscreenProgress
    val fullscreenBottom = if (fullscreenOverlayVisible) {
        FullscreenOverlayHeight +
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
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
                        bookmarkTicks = bookmarkTicks,
                        progressLoading = paginating,
                        onSeek = ::seek,
                        onSearch = { showSearch = true },
                        onToggleBookmark = {
                            val existing = currentPageBookmark
                            if (existing != null) {
                                viewModel.deleteBookmark(existing.id)
                            } else {
                                currentPosition?.let { position ->
                                    val preview = currentPage?.let { page ->
                                        page.image?.alt ?: previewText(page.content.text)
                                    }.orEmpty()
                                    pendingBookmark = position to preview
                                }
                            }
                        },
                        onNotes = { showNotes = true },
                        onChapters = { showChapters = true },
                        onSync = onSync,
                        onFonts = { showFonts = true },
                        cornerInset = cornerInset,
                    )
                }
            },
        ) { padding ->
            val contentPadding = if (chromeVisible) padding else PaddingValues(bottom = fullscreenBottom)
            BoxWithConstraints(
                Modifier
                    .padding(contentPadding)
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

                // Строки глав зависят от ширины и шрифта, но не от высоты страницы:
                // показ/скрытие нижней панели только перерезает их на новые страницы.
                val lineCache = remember(
                    parsed,
                    widthPx,
                    textStyle,
                    headingSize,
                    settings.paragraphGap,
                    settings.firstLineIndent,
                ) {
                    ChapterLineCache(parsed.chapters.size)
                }

                // Даже если страницы взяты из кэша на диске, заранее измеряем строки
                // в фоне — тогда первое переключение полноэкранного режима будет мгновенным.
                LaunchedEffect(lineCache, parsed, chapterTexts) {
                    if (lineCache.isComplete(chapterTexts)) return@LaunchedEffect
                    withContext(Dispatchers.Default) {
                        parsed.chapters.indices.forEach { index ->
                            val text = chapterTexts.getOrNull(index) ?: return@forEach
                            if (text.isNotEmpty()) {
                                lineCache.getOrMeasure(index) {
                                    measureChapterLines(text, measurer, widthPx, textStyle)
                                }
                            }
                        }
                    }
                }

                LaunchedEffect(
                    parsed,
                    settings.fontSizeSp,
                    settings.lineHeight,
                    settings.font,
                    settings.fontWeight,
                    settings.align,
                    settings.hyphenation,
                    settings.paragraphGap,
                    settings.firstLineIndent,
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

                    val linesReady = lineCache.isComplete(chapterTexts)
                    // Готовый кэш страниц подходит без привязки к тексту; если же
                    // строки уже измерены, пересобираем страницы от текущей строки,
                    // чтобы при смене высоты текст не прыгал.
                    if (cached != null && (anchor == null || !linesReady)) {
                        pages = cached
                        paginating = false
                        if (anchor != null) {
                            pagerState.scrollToPage(pageAt(cached, anchor.first, anchor.second))
                        }
                        return@LaunchedEffect
                    }

                    if (!linesReady) paginating = true
                    val result = withContext(Dispatchers.Default) {
                        paginateBook(
                            chapters = parsed.chapters,
                            layouts = layouts,
                            chapterTexts = chapterTexts,
                            height = heightPx,
                            lineCache = lineCache,
                            measureLines = { _, text ->
                                measureChapterLines(text, measurer, widthPx, textStyle)
                            },
                            anchor = anchor,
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
                        } else {
                            PageMemoryCache.put(fingerprint, result)
                            withContext(Dispatchers.IO) {
                                viewModel.pageCache.write(bookId, fingerprint, result.map { it.toCachedPage() })
                            }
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
                            .drawBehind {
                                // Пунктирная полоса в поле: на странице есть закладка.
                                if (page in bookmarkPages) {
                                    val x = settings.pageMarginHorizontal.dp.toPx() / 2
                                    drawLine(
                                        color = bookmarkTint,
                                        start = Offset(x, 0f),
                                        end = Offset(x, size.height),
                                        strokeWidth = 2.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 12f)),
                                    )
                                }
                            }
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
                            // Цитаты главы, пересечённые с текстом этой страницы.
                            val quoteHighlights = remember(quotes, pageData, layouts, parsed) {
                                val data = pageData ?: return@remember emptyList()
                                val layout = layouts.getOrNull(data.chapterIndex) ?: return@remember emptyList()
                                val chapter = parsed.chapters.getOrNull(data.chapterIndex)
                                val pageStart = data.chapterOffset
                                val pageEnd = pageStart + data.content.length
                                quotes
                                    .filter { it.position.chapterIndex == data.chapterIndex }
                                    .mapNotNull { quote ->
                                        val paragraph = chapter?.paragraphs
                                            ?.getOrNull(quote.position.paragraphIndex) ?: return@mapNotNull null
                                        val local = quote.resolveRange(paragraph) ?: return@mapNotNull null
                                        val paragraphStart = layout.paragraphStarts
                                            .getOrNull(quote.position.paragraphIndex) ?: return@mapNotNull null
                                        val from = maxOf(paragraphStart + local.first, pageStart)
                                        val to = minOf(paragraphStart + local.last + 1, pageEnd)
                                        if (from >= to) {
                                            null
                                        } else {
                                            QuoteHighlight(
                                                (from - pageStart) until (to - pageStart),
                                                quote.displayColors,
                                            )
                                        }
                                    }
                            }
                            SelectableReaderText(
                                text = pageData?.content ?: AnnotatedString(""),
                                style = textStyle,
                                modifier = Modifier.fillMaxWidth(),
                                searchQuery = searchState.query,
                                selection = if (selectionPage == page) selection else null,
                                linkRanges = linksOnPage,
                                noteSuperscript = settings.noteDisplay == NoteDisplay.Superscript,
                                quoteHighlights = quoteHighlights,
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
                        // Ленточка на полях: на этой странице есть закладка.
                        if (page in bookmarkPages) {
                            Icon(
                                Icons.Filled.Bookmark,
                                contentDescription = stringResource(R.string.bookmarks),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(18.dp),
                            )
                        }
                    }
                }

                // Пока идёт пересборка страниц, старые нарезки под другую высоту
                // показывать нельзя: текст залезает под панель или оставляет поле снизу.
                // На первой загрузке новой книги страницы показываем постепенно.
                val waitingForPages = paginating &&
                    (restored || state.initialPagePosition != null || state.initialPage > 0)
                if (waitingForPages) {
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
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
                onQuote = { colors ->
                    val page = selectionPage?.let { pages.getOrNull(it) }
                    val range = selection
                    if (page != null && range != null) {
                        val layout = layouts.getOrNull(page.chapterIndex)
                        val chapterStart = page.chapterOffset + range.first
                        val paragraph = layout?.paragraphAt(chapterStart) ?: 0
                        val paragraphStart = layout?.paragraphStarts?.getOrNull(paragraph) ?: 0
                        val start = (chapterStart - paragraphStart).coerceAtLeast(0)
                        val end = start + (range.last + 1 - range.first)
                        viewModel.addQuote(
                            BookPosition(page.chapterIndex, paragraph),
                            selectedText,
                            colors,
                            start,
                            end,
                        )
                    }
                    clearSelection()
                },
                onShare = {
                    shareText(context, selectedText)
                    clearSelection()
                },
                onDismiss = ::clearSelection,
                colorNames = settings.quoteColorNames,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }

        if (!chromeVisible) {
            ReaderFullscreenOverlay(
                progress = percent,
                ticks = ticks,
                clock = clock.takeIf { settings.fullscreenClock },
                percent = percentText.takeIf { settings.fullscreenProgress },
                showProgress = settings.fullscreenProgress,
                onSeek = ::seek,
                bookmarkTicks = bookmarkTicks,
                modifier = Modifier.align(Alignment.BottomCenter),
                cornerInset = cornerInset,
            )
        }
    }

    if (showSettings) {
        SettingsSheet(
            settings,
            viewModel,
            onDismiss = { showSettings = false },
        )
    }
    if (showFonts) {
        FontSheet(settings, viewModel, onDismiss = { showFonts = false })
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
            colorNames = settings.quoteColorNames,
            onRecolorQuote = viewModel::setQuoteColors,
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
            onQuote = { quote, colors ->
                pages.getOrNull(pagerState.currentPage)?.let { page ->
                    viewModel.addQuote(page.position(layouts), quote, colors)
                }
            },
            onDismiss = { shownNote = null },
            colorNames = settings.quoteColorNames,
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
    fontWeight = settings.fontWeight.composeWeight,
    textAlign = settings.align.textAlign(),
    // Ненулевой letterSpacing ломает выравнивание по ширине на Android 15:
    // строки не доходят до правого края. Для текста книги он и не нужен.
    letterSpacing = 0.sp,
    lineBreak = if (settings.hyphenation) LineBreak.Paragraph else LineBreak.Simple,
    // Переносы считает системный движок по правилам языка: русские книги
    // переносятся по-русски, а вставки на других языках остаются целиком.
    hyphens = if (settings.hyphenation) Hyphens.Auto else Hyphens.None,
    localeList = LocaleList("ru"),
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

private val ReaderFontWeight.composeWeight: FontWeight
    get() = when (this) {
        ReaderFontWeight.Light -> FontWeight.Light
        ReaderFontWeight.Normal -> FontWeight.Normal
        ReaderFontWeight.Medium -> FontWeight.Medium
        ReaderFontWeight.SemiBold -> FontWeight.SemiBold
        ReaderFontWeight.Bold -> FontWeight.Bold
    }

private fun ReaderAlign.textAlign(): TextAlign = when (this) {
    ReaderAlign.Start -> TextAlign.Start
    ReaderAlign.Justify -> TextAlign.Justify
    ReaderAlign.Center -> TextAlign.Center
}

