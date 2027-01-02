package com.reader.app.ui

import android.Manifest
import android.graphics.BitmapFactory
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.State
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reader.app.R
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.NoteDisplay
import com.reader.app.data.ProgressDisplay
import com.reader.app.data.ProgressFeature
import com.reader.app.data.Quote
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.data.ReadingMode
import com.reader.app.data.ReadingStatsRepository
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsSegment
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Геометрия книги на телефоне: один лист в портретной ориентации, разворот из
// двух листов в альбомной. Книга занимает почти весь экран, оставляя лишь тонкую
// рамку стола и переплёта для восприятия оформления.
private val BookOuterMargin = 6.dp
private val BookPageInsetX = 6.dp
private val BookPageInsetTop = 10.dp
private val BookPageInsetBottom = 8.dp
private val BookGutterExtra = 8.dp
private val BookPageFooter = 18.dp
private val BookStackDepth = 1.dp
private val BookStackSides = 1.5.dp
private val BookCoverFrameInset = 2.2.dp

/** Один разворот книжного режима: в портрете лист лежит один, в альбоме — парой. */
internal data class BookSpread(
    val left: ReaderPage?,
    val leftIndex: Int?,
    val right: ReaderPage?,
    val rightIndex: Int?,
) {
    val firstPage: ReaderPage? get() = left ?: right
    val firstIndex: Int? get() = leftIndex ?: rightIndex
    val startIndex: Int get() = listOfNotNull(leftIndex, rightIndex).minOrNull() ?: 0
    val pageCount: Int get() = listOfNotNull(left, right).size
    val indices: List<Int> get() = listOfNotNull(leftIndex, rightIndex)
}

private fun Modifier.swipeToTurnPage(enabled: Boolean, onTurnPage: State<(Int) -> Unit>): Modifier {
    if (!enabled) return this
    return pointerInput(Unit) {
        val minDistance = 48.dp.toPx()
        awaitEachGesture {
            // Текст и поля уже обрабатывают нажатие. Перехватываем только горизонтальное движение.
            val down = awaitFirstDown(requireUnconsumed = false)
            var swiping = false
            while (true) {
                val change = awaitPointerEvent().changes.singleOrNull() ?: break
                if (change.isConsumed || change.id != down.id) break
                val delta = change.position - down.position
                if (!swiping && delta.getDistance() > viewConfiguration.touchSlop) {
                    if (abs(delta.x) <= abs(delta.y)) break
                    swiping = true
                }
                if (swiping) change.consume()
                if (!change.pressed) {
                    if (swiping && abs(delta.x) >= minDistance) {
                        onTurnPage.value(if (delta.x < 0) 1 else -1)
                    }
                    break
                }
            }
        }
    }
}

/** Количество разворотов: в портрете каждый лист отдельно, в альбоме — recto-first пары. */
internal fun bookSpreadCount(pageCount: Int, columns: Int): Int = when {
    pageCount <= 0 -> 0
    columns <= 1 -> pageCount
    else -> pageCount / 2 + 1
}

/** Разворот, в котором лежит страница [pageIndex]. */
internal fun bookSpreadIndexForPage(pageIndex: Int, columns: Int): Int {
    if (pageIndex < 0) return 0
    if (columns <= 1) return pageIndex
    return if (pageIndex % 2 == 0) pageIndex / 2 else (pageIndex + 1) / 2
}

/**
 * Раскладывает страницы по книжным разворотам. В альбомной ориентации первая
 * страница всегда справа (как в бумажной книге), в портретной каждый лист
 * показывается отдельно вертикально.
 */
internal fun buildBookSpreads(pages: List<ReaderPage>, columns: Int): List<BookSpread> {
    if (pages.isEmpty()) return emptyList()
    if (columns <= 1) {
        return pages.mapIndexed { index, page ->
            BookSpread(left = null, leftIndex = null, right = page, rightIndex = index)
        }
    }
    return List(bookSpreadCount(pages.size, columns)) { spreadIndex ->
        val rightIndex = spreadIndex * 2
        val leftIndex = rightIndex - 1
        val left = pages.getOrNull(leftIndex)
        val right = pages.getOrNull(rightIndex)
        BookSpread(
            left = left,
            leftIndex = leftIndex.takeIf { it in pages.indices && left != null },
            right = right,
            rightIndex = rightIndex.takeIf { it in pages.indices && right != null },
        )
    }
}

/**
 * Какая сторона листа обращена к читателю при [progress] от 0 до 1.
 * Для переднего переворота лицевая сторона видна до середины, для заднего —
 * после середины; иначе на обратном листании лицевая страница поворачивается
 * зеркально вместо оборотной.
 */
internal fun flipFaceShowsFront(progress: Float, forward: Boolean): Boolean =
    if (forward) progress < 0.5f else progress >= 0.5f

private fun coerceSpreadIndex(index: Int, count: Int): Int =
    if (count <= 0) 0 else index.coerceIn(0, count - 1)

private fun bookPageIndexAt(
    layouts: List<ChapterLayout>,
    pages: List<ReaderPage>,
    position: BookPosition,
): Int {
    if (pages.isEmpty()) return 0
    val layout = layouts.getOrNull(position.chapterIndex) ?: return 0
    return pageAt(pages, position.chapterIndex, chapterTextOffset(position, layout))
}

private fun chapterPagePosition(page: ReaderPage, layouts: List<ChapterLayout>): BookPosition =
    BookPosition(
        page.chapterIndex,
        layouts.getOrNull(page.chapterIndex)?.paragraphAt(page.chapterOffset) ?: 0,
    )

@Composable
private fun bookPaperColor(): Color {
    val background = MaterialTheme.colorScheme.background
    if (background.luminance() < 0.02f) return background
    return if (background.luminance() < 0.4f) {
        lerp(background, Color(0xFFFFF1D9), 0.035f)
    } else {
        lerp(background, Color(0xFFFFFBF2), 0.38f)
    }
}

private class BookPageActions(
    val onSelectionStart: (BookPosition, BookPosition) -> Unit,
    val onSelectionChange: (ReaderSelection) -> Unit,
    val onOpenNote: (String, ReaderPage?) -> Unit,
    val onClearSelection: () -> Unit,
    val onTurnPage: (Int) -> Unit,
    val onToggleChrome: () -> Unit,
    val onQuoteMenu: (Quote) -> Unit,
    val onGlobalSelectionDrag: (Offset) -> Unit,
    val onGlobalSelectionDragEnd: () -> Unit,
    val onImageLongPress: (ChapterImage) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BookReader(
    title: String,
    parsed: ParsedBook,
    settings: ReaderSettings,
    state: ReaderUiState,
    assets: ReaderAssets?,
    viewModel: ReaderViewModel,
    ttsController: TtsController,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onTranslate: (String) -> Unit,
    bookId: String,
    imageViewerOpen: Boolean,
    onImageLongPress: (ChapterImage) -> Unit,
    cornerInset: Dp = 0.dp,
) {
    val screenDensity = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val textStyle = bodyTextStyle(settings)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val columns = if (landscape) 2 else 1
    val singlePage = columns == 1
    val headingSize = (settings.fontSizeSp * 1.35f).sp
    val headingColor = if (settings.theme == ReaderTheme.Cocoa) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.primary
    }
    val headingBackground = if (settings.theme == ReaderTheme.Cocoa) {
        Color.Transparent
    } else {
        headingColor.copy(alpha = 0.10f)
    }
    val bookmarkTint = MaterialTheme.colorScheme.tertiary
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.4f
    val paperColor = bookPaperColor()
    val deskBitmap = remember {
        BitmapFactory.decodeResource(context.resources, R.drawable.desk_wood).asImageBitmap()
    }
    val leatherBitmap = remember {
        BitmapFactory.decodeResource(context.resources, R.drawable.leather_cover).asImageBitmap()
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val liftPx = with(screenDensity) { 5.dp.toPx() }

    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val quotes by viewModel.quotes.collectAsStateWithLifecycle()
    val searchState by viewModel.search.collectAsStateWithLifecycle()
    val ttsState by ttsController.state.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showQuotes by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showFonts by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(false) }
    var shownNote by remember { mutableStateOf<String?>(null) }
    var shownNotePage by remember { mutableStateOf<ReaderPage?>(null) }
    var pendingBookmark by remember { mutableStateOf<Pair<BookPosition, String>?>(null) }
    val clock = rememberClock()
    val noteNotFound = stringResource(R.string.note_not_found)

    var pages by remember { mutableStateOf<List<ReaderPage>>(emptyList()) }
    val spreads = remember(pages, columns) { buildBookSpreads(pages, columns) }
    val layouts = remember(parsed, settings.paragraphGap, settings.firstLineIndent) {
        layoutBook(parsed, indentFor(settings), settings.paragraphGap)
    }
    // Страницы с закладками: индекс страницы зависит только от текста и раскладки.
    val bookmarkPages = remember(bookmarks, pages, layouts) {
        bookmarks.groupBy { bookmark -> bookmark.position.pageIndex(pages, layouts) }
    }
    val bookmarkPageIndices = remember(bookmarkPages) { bookmarkPages.keys }

    var restored by remember { mutableStateOf(false) }
    var paginating by remember { mutableStateOf(true) }
    val paginationRun = remember { AtomicInteger() }
    var currentAnchor by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var lastBookPosition by remember { mutableStateOf<BookPosition?>(null) }
    // При смене ориентации или перевёрстке текущий разворот заново находится
    // по якорю в тексте, поэтому лист не «перескакивает» на чужую страницу.
    var spreadIndex by remember(pages, columns) {
        val anchor = currentAnchor
        val startPos = lastBookPosition ?: viewModel.startPosition(ReadingMode.Pages)
        val page = when {
            pages.isEmpty() -> 0
            anchor != null -> pageAt(pages, anchor.first, anchor.second)
            startPos != null && startPos.offset > 0 ->
                pageAt(pages, startPos.chapterIndex, startPos.offset)
            startPos != null -> startPos.pageIndex(pages, layouts)
            else -> state.initialPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        }
        val initSpread = coerceSpreadIndex(
            bookSpreadIndexForPage(page, columns),
            bookSpreadCount(pages.size, columns),
        )
        mutableIntStateOf(initSpread)
    }
    var pendingSpread by remember { mutableStateOf<Int?>(null) }
    var turning by remember { mutableStateOf(false) }
    var turnFrom by remember { mutableIntStateOf(0) }
    var turnTo by remember { mutableIntStateOf(0) }
    var turnDirection by remember { mutableIntStateOf(1) }
    var turnJob by remember { mutableStateOf<Job?>(null) }
    val turn = remember { Animatable(1f) }

    var selection by remember { mutableStateOf<ReaderSelection?>(null) }
    var selectionAnchor by remember { mutableStateOf<BookPosition?>(null) }
    var selectionBaseEnd by remember { mutableStateOf<BookPosition?>(null) }
    val selectionRegistry = remember { SelectionRegistry() }
    val turnRegistry = remember { SelectionRegistry() }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var quoteMenu by remember { mutableStateOf<Quote?>(null) }
    var editingQuote by remember { mutableStateOf<Quote?>(null) }
    var deletingQuote by remember { mutableStateOf<Quote?>(null) }
    var autoPageJob by remember { mutableStateOf<Job?>(null) }
    var autoPageRoot by remember { mutableStateOf<Offset?>(null) }
    var autoPageHandle by remember { mutableStateOf<Boolean?>(null) }
    var autoPageToken by remember { mutableStateOf(0) }

    val chapterTexts = remember(
        parsed,
        headingSize,
        settings.paragraphGap,
        settings.firstLineIndent,
        headingColor,
        headingBackground,
    ) {
        parsed.chapters.map { chapter ->
            layoutChapter(chapter, indentFor(settings), settings.paragraphGap)
                .toAnnotatedString(
                    headingSize = headingSize,
                    headingColor = headingColor,
                    headingBackground = headingBackground,
                    frontMatterSize = (settings.fontSizeSp * 1.2f).sp,
                )
        }
    }

    fun updateAnchorForSpread(index: Int) {
        val spread = spreads.getOrNull(index) ?: return
        val page = spread.firstPage ?: return
        val paragraph = layouts.getOrNull(page.chapterIndex)?.paragraphAt(page.chapterOffset) ?: 0
        currentAnchor = page.chapterIndex to page.chapterOffset
        lastBookPosition = BookPosition(page.chapterIndex, paragraph, page.chapterOffset)
    }

    fun cancelTurn() {
        turnJob?.cancel()
        turnJob = null
        turning = false
        pendingSpread = null
    }

    fun startTurnLoop() {
        if (turning) return
        turning = true
        turnJob = scope.launch {
            try {
                while (true) {
                    val goal = pendingSpread ?: break
                    if (goal == spreadIndex) {
                        pendingSpread = null
                        break
                    }
                    val from = spreadIndex
                    val to = from + if (goal > from) 1 else -1
                    if (to !in spreads.indices) {
                        pendingSpread = null
                        break
                    }
                    turnFrom = from
                    turnTo = to
                    turnDirection = if (to > from) 1 else -1
                    turn.snapTo(0f)
                    turn.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
                    )
                    spreadIndex = to
                    updateAnchorForSpread(to)
                    if (pendingSpread == to) pendingSpread = null
                }
            } finally {
                turning = false
                turnJob = null
            }
        }
    }

    fun step(delta: Int) {
        if (paginating || spreads.isEmpty()) return
        val anchor = pendingSpread ?: if (turning) turnTo else spreadIndex
        val target = (anchor + delta).coerceIn(0, spreads.lastIndex)
        if (target == anchor) return
        pendingSpread = target
        if (!turning) startTurnLoop()
    }

    fun toggleChrome() {
        if (!chromeVisible) pendingSpread = null
        chromeVisible = !chromeVisible
    }

    fun turnPage(delta: Int) {
        if (spreads.isEmpty()) return
        if (chromeVisible) {
            chromeVisible = false
            return
        }
        step(delta)
    }

    fun stopAutoPage() {
        autoPageToken++
        autoPageJob?.cancel()
        autoPageJob = null
        autoPageRoot = null
        autoPageHandle = null
    }

    fun clearSelection() {
        selection = null
        selectionAnchor = null
        selectionBaseEnd = null
        stopAutoPage()
    }

    fun updateSelectionFromRoot(root: Offset, isEnd: Boolean) {
        val position = selectionRegistry.positionAt(root) ?: return
        val current = selection ?: return
        if (isEnd) {
            if (compareBookPositions(position, current.start) > 0) {
                selection = ReaderSelection(current.start, position)
            }
        } else if (compareBookPositions(position, current.end) < 0) {
            selection = ReaderSelection(position, current.end)
        }
    }

    fun updateFreeSelection(root: Offset) {
        val position = selectionRegistry.positionAt(root) ?: return
        val anchor = selectionAnchor ?: return
        val baseEnd = selectionBaseEnd ?: return
        selection = when {
            compareBookPositions(position, anchor) < 0 -> normalizeSelection(position, baseEnd)
            compareBookPositions(position, baseEnd) > 0 -> normalizeSelection(anchor, position)
            else -> ReaderSelection(anchor, baseEnd)
        }
    }

    fun autoPageDirection(point: Offset): Int {
        if (spreads.size <= 1 || overlaySize.width <= 0) return 0
        val local = point - overlayOrigin
        val edge = with(screenDensity) { 40.dp.toPx() }
        return when {
            local.x > overlaySize.width - edge -> 1
            local.x < edge -> -1
            else -> 0
        }
    }

    fun scheduleAutoPage(root: Offset, handle: Boolean?) {
        autoPageRoot = root
        autoPageHandle = handle
        if (autoPageDirection(root) == 0 || spreads.isEmpty()) {
            stopAutoPage()
            return
        }
        if (autoPageJob != null) return
        val token = ++autoPageToken
        val job = scope.launch {
            try {
                delay(350)
                while (isActive) {
                    val point = autoPageRoot ?: break
                    val direction = autoPageDirection(point)
                    if (direction == 0) break
                    val target = coerceSpreadIndex(
                        spreadIndex + direction,
                        spreads.size,
                    )
                    if (target == spreadIndex) break
                    cancelTurn()
                    spreadIndex = target
                    updateAnchorForSpread(target)
                    delay(120)
                    val currentPoint = autoPageRoot ?: break
                    val mode = autoPageHandle
                    if (mode == null) {
                        updateFreeSelection(currentPoint)
                        break
                    }
                    updateSelectionFromRoot(currentPoint, mode)
                    delay(350)
                }
            } finally {
                if (autoPageToken == token) {
                    autoPageJob = null
                    autoPageRoot = null
                }
            }
        }
        autoPageJob = job
    }

    fun dragHandle(root: Offset, isEnd: Boolean) {
        updateSelectionFromRoot(root, isEnd)
        scheduleAutoPage(root, isEnd)
    }

    fun stopHandleDrag() {
        stopAutoPage()
    }

    fun freeDrag(root: Offset) {
        updateFreeSelection(root)
        scheduleAutoPage(root, null)
    }

    fun freeDragEnd() {
        stopAutoPage()
    }

    fun jumpToSpread(target: Int) {
        cancelTurn()
        val safe = coerceSpreadIndex(target, spreads.size)
        spreadIndex = safe
        updateAnchorForSpread(safe)
    }

    fun jumpTo(position: BookPosition) {
        if (pages.isEmpty() || spreads.isEmpty()) return
        clearSelection()
        val page = position.pageIndex(pages, layouts)
        jumpToSpread(bookSpreadIndexForPage(page, columns))
    }

    fun saveCurrentPage(spreadIdx: Int = spreadIndex) {
        val spread = spreads.getOrNull(spreadIdx) ?: return
        val page = spread.firstPage ?: return
        val paragraph = layouts.getOrNull(page.chapterIndex)?.paragraphAt(page.chapterOffset) ?: 0
        val pagesRead = (spread.startIndex + spread.pageCount).coerceAtMost(pages.size)
        viewModel.savePagePosition(
            BookPosition(page.chapterIndex, paragraph, page.chapterOffset),
            if (pages.isEmpty()) 0f else pagesRead.toFloat() / pages.size,
        )
    }

    val currentSpread = spreads.getOrNull(spreadIndex)
    val currentPage = currentSpread?.firstPage
    val currentPosition = currentPage?.let { chapterPagePosition(it, layouts) }
    val currentSpreadIndices = currentSpread?.indices.orEmpty()
    val currentPageBookmark = if (pages.isEmpty() || currentSpread == null) {
        null
    } else {
        bookmarks.firstOrNull { bookmark ->
            bookmark.position.pageIndex(pages, layouts) in currentSpreadIndices
        }
    }
    val currentBookmarked = currentPageBookmark != null

    fun addBookmarkAtCurrentPosition() {
        val position = currentPosition ?: return
        val preview = currentPage?.let { page ->
            val chapterTitle = parsed.chapters.getOrNull(page.chapterIndex)?.title
            bookmarkDefaultName(chapterTitle, page.image?.alt ?: page.content.text)
        }.orEmpty()
        pendingBookmark = position to preview
    }

    val selectedText = remember(selection, parsed) {
        selection?.let { parsed.selectionText(it) }.orEmpty()
    }

    val quietActions = remember {
        BookPageActions(
            onSelectionStart = { _, _ -> },
            onSelectionChange = {},
            onOpenNote = { _, _ -> },
            onClearSelection = {},
            onTurnPage = {},
            onToggleChrome = {},
            onQuoteMenu = {},
            onGlobalSelectionDrag = {},
            onGlobalSelectionDragEnd = {},
            onImageLongPress = {},
        )
    }
    val liveActions = BookPageActions(
        onSelectionStart = { startPos, endPos ->
            selectionAnchor = startPos
            selectionBaseEnd = endPos
            selection = ReaderSelection(startPos, endPos)
        },
        onSelectionChange = { newSelection -> selection = newSelection },
        onOpenNote = { note, page ->
            shownNotePage = page
            ReadingStatsRepository.get(context).recordFeature(ProgressFeature.Footnote)
            scope.openNote(note, assets, noteNotFound) { shownNote = it }
        },
        onClearSelection = ::clearSelection,
        onTurnPage = ::turnPage,
        onToggleChrome = ::toggleChrome,
        onQuoteMenu = { quoteMenu = it },
        onGlobalSelectionDrag = ::freeDrag,
        onGlobalSelectionDragEnd = ::freeDragEnd,
        onImageLongPress = { image ->
            clearSelection()
            onImageLongPress(image)
        },
    )

    val sheetOpen = showSettings || showChapters || showBookmarks || showQuotes || showSearch ||
        showFonts || shownNote != null || pendingBookmark != null || imageViewerOpen
    val volumePaging = settings.volumeKeysTurnPages && !ttsState.active
    val currentTurnPage = rememberUpdatedState<(Int) -> Unit>({ delta -> turnPage(delta) })
    DisposableEffect(sheetOpen, volumePaging) {
        if (!sheetOpen && volumePaging) {
            ReaderVolumeKeys.handler = { event ->
                when {
                    event.keyCode != KeyEvent.KEYCODE_VOLUME_UP &&
                        event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN -> false

                    event.action == KeyEvent.ACTION_DOWN -> {
                        if (event.repeatCount == 0) {
                            currentTurnPage.value(if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) -1 else 1)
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
    androidx.activity.compose.BackHandler(enabled = !imageViewerOpen, onBack = ::saveAndBack)

    DisposableEffect(Unit) {
        onDispose { cancelTurn() }
    }

    val chapterNames = parsed.chapters.mapIndexed { index, chapter ->
        chapter.title ?: stringResource(R.string.chapter_number, index + 1)
    }
    val chapterFirstSpread = remember(pages, columns) {
        val map = mutableMapOf<Int, Int>()
        pages.forEachIndexed { index, page ->
            map.putIfAbsent(page.chapterIndex, bookSpreadIndexForPage(index, columns))
        }
        map
    }
    val ticks = chapterFirstSpread.entries
        .sortedBy { it.value }
        .map { (chapter, spread) ->
            ChapterTick(spread.toFloat() / spreads.size.coerceAtLeast(1), chapterNames[chapter])
        }

    fun seek(target: Float) {
        if (spreads.isEmpty()) return
        clearSelection()
        jumpToSpread((target * spreads.size).toInt())
    }

    SystemBarsVisible(chromeVisible && !imageViewerOpen)

    val bookmarkTicks = remember(bookmarkPageIndices, columns, spreads.size) {
        if (spreads.isEmpty()) {
            emptyList()
        } else {
            bookmarkPageIndices
                .mapNotNull { page -> bookSpreadIndexForPage(page, columns).takeIf { it in spreads.indices } }
                .distinct()
                .map { it.toFloat() / spreads.size }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Подложка-стол рисуется на всё окно, включая вырез и системные панели.
        Image(
            bitmap = deskBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(Modifier.fillMaxSize()) {
            drawDeskPhotoLighting(
                width = size.width,
                height = size.height,
                darkTheme = darkTheme,
            )
        }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.union(
                        WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom),
                    ),
                )
                .onGloballyPositioned {
                    overlayOrigin = it.positionInRoot()
                    overlaySize = it.size
                },
        ) {
            val outerMarginPx = with(screenDensity) { BookOuterMargin.roundToPx() }
            val insetXPx = with(screenDensity) { BookPageInsetX.roundToPx() }
            val insetTopPx = with(screenDensity) { BookPageInsetTop.roundToPx() }
            val insetBottomPx = with(screenDensity) { BookPageInsetBottom.roundToPx() }
            val marginHPx = with(screenDensity) { settings.pageMarginHorizontal.dp.roundToPx() }
            val marginVPx = with(screenDensity) { settings.pageMarginVertical.dp.roundToPx() }
            val gutterPx = if (singlePage) 0 else with(screenDensity) { BookGutterExtra.roundToPx() }
            val footerPx = with(screenDensity) { BookPageFooter.roundToPx() }
            val bookHeightPx = (constraints.maxHeight - outerMarginPx * 2).coerceAtLeast(1)
            var bookWidthPx = (constraints.maxWidth - outerMarginPx * 2).coerceAtLeast(1)
            val pageWidthPx = if (singlePage) {
                (bookWidthPx - insetXPx * 2).coerceAtLeast(2)
            } else {
                ((bookWidthPx - insetXPx * 2).coerceAtLeast(2)) / 2
            }
            // Ширина двух страниц чётная, чтобы левая и правая совпадали до пикселя.
            bookWidthPx = pageWidthPx * columns + insetXPx * 2
            val pageHeightPx = (bookHeightPx - insetTopPx - insetBottomPx).coerceAtLeast(1)
            val contentWidthPx = (pageWidthPx - marginHPx * 2 - gutterPx).coerceAtLeast(1)
            val contentHeightPx = (pageHeightPx - marginVPx * 2 - footerPx).coerceAtLeast(1)
            val pageAreaWidthPx = pageWidthPx * columns
            val pageAreaLeftPx = (constraints.maxWidth - bookWidthPx) / 2 + insetXPx
            val screenWidthPx = constraints.maxWidth
            val bookWidth = with(screenDensity) { bookWidthPx.toDp() }
            val bookHeight = with(screenDensity) { bookHeightPx.toDp() }
            val pageWidth = with(screenDensity) { pageWidthPx.toDp() }
            val pageHeight = with(screenDensity) { pageHeightPx.toDp() }
            val insetXDp = with(screenDensity) { insetXPx.toDp() }
            val insetTopDp = with(screenDensity) { insetTopPx.toDp() }
            val contentWidth = with(screenDensity) { contentWidthPx.toDp() }
            val contentHeight = with(screenDensity) { contentHeightPx.toDp() }
            val lineCache = remember(
                parsed,
                contentWidthPx,
                textStyle,
                headingSize,
                settings.paragraphGap,
                settings.firstLineIndent,
            ) {
                ChapterLineCache(parsed.chapters.size)
            }

            // Строки измеряем заранее: переключение ориентации и нарезка будут быстрыми.
            LaunchedEffect(lineCache, parsed, chapterTexts) {
                if (lineCache.isComplete(chapterTexts)) return@LaunchedEffect
                withContext(Dispatchers.Default) {
                    parsed.chapters.indices.forEach { index ->
                        val text = chapterTexts.getOrNull(index) ?: return@forEach
                        if (text.isNotEmpty()) {
                            lineCache.getOrMeasure(index) {
                                measureChapterLines(text, measurer, contentWidthPx, textStyle)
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
                settings.noteDisplay,
                contentWidthPx,
                contentHeightPx,
                columns,
                textStyle,
                chapterTexts,
                layouts,
            ) {
                if (contentWidthPx <= 0 || contentHeightPx <= 0) return@LaunchedEffect
                val run = paginationRun.incrementAndGet()
                cancelTurn()
                paginating = true
                val startPosition = lastBookPosition ?: viewModel.startPosition(ReadingMode.Pages)
                val anchor = currentAnchor ?: startPosition?.let { pos ->
                    val layout = layouts.getOrNull(pos.chapterIndex)
                    val offset = when {
                        pos.offset > 0 -> pos.offset
                        layout == null -> 0
                        else -> layout.paragraphStarts.getOrNull(pos.paragraphIndex) ?: 0
                    }
                    pos.chapterIndex to offset
                }
                val resolvedBookId = assets?.bookId ?: "unknown"
                val fingerprint = pageFingerprint(
                    bookId = resolvedBookId,
                    fileSize = assets?.file?.length() ?: 0L,
                    fileModified = assets?.file?.lastModified() ?: 0L,
                    settings = settings,
                    width = contentWidthPx,
                    height = contentHeightPx,
                )
                val cached = PageMemoryCache.get(fingerprint)
                    ?: withContext(Dispatchers.IO) {
                        viewModel.pageCache.read(resolvedBookId, fingerprint)
                    }?.map { it.toReaderPage(parsed, chapterTexts) }?.also {
                        PageMemoryCache.put(fingerprint, it)
                    }

                val linesReady = lineCache.isComplete(chapterTexts)
                if (cached != null && (anchor == null || !linesReady)) {
                    if (paginationRun.get() == run) {
                        pages = cached
                        val anchorPage = when {
                            anchor != null -> pageAt(cached, anchor.first, anchor.second)
                            startPosition != null && startPosition.offset > 0 ->
                                pageAt(cached, startPosition.chapterIndex, startPosition.offset)
                            startPosition != null -> startPosition.pageIndex(cached, layouts)
                            else -> state.initialPage.coerceIn(0, (cached.size - 1).coerceAtLeast(0))
                        }
                        val targetSpread = coerceSpreadIndex(
                            bookSpreadIndexForPage(anchorPage, columns),
                            bookSpreadCount(cached.size, columns),
                        )
                        cached.getOrNull(anchorPage)?.let { p ->
                            val paragraph = layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0
                            currentAnchor = p.chapterIndex to p.chapterOffset
                            lastBookPosition = BookPosition(p.chapterIndex, paragraph, p.chapterOffset)
                        }
                        paginating = false
                        restored = true
                    }
                    return@LaunchedEffect
                }

                val result = withContext(Dispatchers.Default) {
                    paginateBook(
                        chapters = parsed.chapters,
                        layouts = layouts,
                        chapterTexts = chapterTexts,
                        height = contentHeightPx,
                        lineCache = lineCache,
                        measureLines = { _, text ->
                            measureChapterLines(text, measurer, contentWidthPx, textStyle)
                        },
                        anchor = anchor,
                        hyphenate = settings.hyphenation,
                        measurePageHeight = { page ->
                            measurePageHeight(page, parsed, layouts, settings, measurer, contentWidthPx, textStyle)
                        },
                        imageHeightPx = { image ->
                            val maxHeight = attachedImageMaxHeight(contentHeight)
                            with(screenDensity) {
                                image.displaySizeDp(contentWidth, maxHeight).height.roundToPx()
                            }
                        },
                        imageSpacingPx = with(screenDensity) { AttachedImageSpacing.roundToPx() },
                    )
                }
                if (paginationRun.get() == run) {
                    pages = result
                    val anchorPage = when {
                        anchor != null -> pageAt(result, anchor.first, anchor.second)
                        startPosition != null && startPosition.offset > 0 ->
                            pageAt(result, startPosition.chapterIndex, startPosition.offset)
                        startPosition != null -> startPosition.pageIndex(result, layouts)
                        else -> state.initialPage.coerceIn(0, (result.size - 1).coerceAtLeast(0))
                    }
                    val targetSpread = coerceSpreadIndex(
                        bookSpreadIndexForPage(anchorPage, columns),
                        bookSpreadCount(result.size, columns),
                    )
                    result.getOrNull(anchorPage)?.let { p ->
                        val paragraph = layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0
                        currentAnchor = p.chapterIndex to p.chapterOffset
                        lastBookPosition = BookPosition(p.chapterIndex, paragraph, p.chapterOffset)
                    }
                    paginating = false
                    restored = true
                    PageMemoryCache.put(fingerprint, result)
                    withContext(Dispatchers.IO) {
                        viewModel.pageCache.write(resolvedBookId, fingerprint, result.map { it.toCachedPage() })
                    }
                }
            }

            // Позиция чтения и сохранение прогресса при перелистывании.
            LaunchedEffect(pages, layouts, spreads, restored) {
                if (!restored || pages.isEmpty() || spreads.isEmpty()) return@LaunchedEffect
                snapshotFlow { spreadIndex }.collectLatest { index ->
                    val spread = spreads.getOrNull(index) ?: return@collectLatest
                    val page = spread.firstPage ?: return@collectLatest
                    val paragraph = layouts.getOrNull(page.chapterIndex)?.paragraphAt(page.chapterOffset) ?: 0
                    val pagesRead = (spread.startIndex + spread.pageCount).coerceAtMost(pages.size)
                    val position = BookPosition(page.chapterIndex, paragraph, page.chapterOffset)
                    currentAnchor = page.chapterIndex to page.chapterOffset
                    lastBookPosition = position
                    viewModel.trackPosition(position, pagesRead.toFloat() / pages.size)
                    delay(if (settings.fastSyncEnabled) 250 else 700)
                    saveCurrentPage(index)
                }
            }

            // Переход к позиции с сервера после выбора в конфликте.
            LaunchedEffect(state.jumpTarget, pages, columns) {
                val target = state.jumpTarget ?: return@LaunchedEffect
                if (pages.isEmpty() || spreads.isEmpty()) return@LaunchedEffect
                clearSelection()
                val page = if (target.offset > 0) {
                    pageAt(pages, target.chapterIndex, target.offset)
                } else {
                    target.pageIndex(pages, layouts)
                }
                val targetSpread = coerceSpreadIndex(
                    bookSpreadIndexForPage(page, columns),
                    spreads.size,
                )
                jumpToSpread(targetSpread)
                spreads.getOrNull(targetSpread)?.firstPage?.let { p ->
                    viewModel.acknowledgeRemotePosition(
                        BookPosition(
                            p.chapterIndex,
                            layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0,
                            p.chapterOffset,
                        ),
                    )
                }
                viewModel.jumpHandled()
            }

            // Озвучка ведёт читалку за текущим фрагментом.
            LaunchedEffect(ttsState.segment, pages, columns, ttsState.bookId) {
                val seg = ttsState.segment ?: return@LaunchedEffect
                if (ttsState.bookId != bookId) return@LaunchedEffect
                if (pages.isEmpty() || spreads.isEmpty()) return@LaunchedEffect
                val layout = layouts.getOrNull(seg.chapterIndex) ?: return@LaunchedEffect
                val start = layout.paragraphStarts.getOrNull(seg.paragraphIndex) ?: return@LaunchedEffect
                val page = pageAt(pages, seg.chapterIndex, start + seg.startOffset)
                val target = coerceSpreadIndex(
                    bookSpreadIndexForPage(page, columns),
                    spreads.size,
                )
                if (target != spreadIndex) jumpToSpread(target)
            }

            LaunchedEffect(spreads.size) {
                if (spreads.isNotEmpty() && spreadIndex > spreads.lastIndex) {
                    spreadIndex = spreads.lastIndex
                }
            }

            // Тень под книгой.
            Canvas(Modifier.fillMaxSize()) {
                drawBookShadow(
                    center = Offset(size.width / 2f, size.height / 2f),
                    width = bookWidthPx.toFloat(),
                    height = bookHeightPx.toFloat(),
                )
            }

            val turningActive = turning && turnFrom in spreads.indices && turnTo in spreads.indices
            val fromSpread = spreads.getOrNull(turnFrom)
            val toSpread = spreads.getOrNull(turnTo)
            val forward = turnDirection > 0
            val turnValue = turn.value
            val activeSpread = spreads.getOrNull(spreadIndex)

            Box(
                Modifier
                    .align(Alignment.Center)
                    .swipeToTurnPage(
                        enabled = settings.swipeToTurnPages && !chromeVisible &&
                            !imageViewerOpen && selection == null,
                        onTurnPage = currentTurnPage,
                    )
                    .size(bookWidth, bookHeight)
                    .clipToBounds(),
            ) {
                Canvas(Modifier.matchParentSize()) {
                    drawBookCover(
                        width = size.width,
                        height = size.height,
                        leather = leatherBitmap,
                        singlePage = singlePage,
                    )
                    drawPageStack(
                        width = size.width,
                        height = size.height,
                        paperColor = paperColor,
                    )
                }

                Box(
                    Modifier
                        .offset(x = insetXDp, y = insetTopDp)
                        .size(with(screenDensity) { pageAreaWidthPx.toDp() }, pageHeight)
                        .pointerInput(spreads, pageAreaLeftPx, screenWidthPx, imageViewerOpen) {
                            detectTapGestures(
                                onLongPress = {},
                                onTap = { offset ->
                                    if (imageViewerOpen) return@detectTapGestures
                                    val rootX = pageAreaLeftPx + offset.x
                                    if (selection != null) {
                                        clearSelection()
                                    } else {
                                        when {
                                            rootX < screenWidthPx * 0.3f -> turnPage(-1)
                                            rootX > screenWidthPx * 0.7f -> turnPage(1)
                                            else -> toggleChrome()
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    if (singlePage) {
                        val basePage = when {
                            !turningActive -> activeSpread?.right
                            forward -> toSpread?.right
                            else -> fromSpread?.right
                        }
                        val baseIndex = when {
                            !turningActive -> activeSpread?.rightIndex
                            forward -> toSpread?.rightIndex
                            else -> fromSpread?.rightIndex
                        }
                        val leafPage = when {
                            !turningActive -> null
                            forward -> fromSpread?.right
                            else -> toSpread?.right
                        }
                        val leafIndex = when {
                            !turningActive -> null
                            forward -> fromSpread?.rightIndex
                            else -> toSpread?.rightIndex
                        }
                        val baseBookmark = baseIndex?.let { bookmarkPages[it] } ?: emptyList()
                        BookPageFace(
                            page = basePage,
                            pageIndex = baseIndex,
                            pageBookmarks = baseBookmark,
                            isRightPage = true,
                            standalone = true,
                            pageWidth = pageWidth,
                            pageHeight = pageHeight,
                            settings = settings,
                            assets = assets,
                            parsed = parsed,
                            layouts = layouts,
                            paperColor = paperColor,
                            selection = selection,
                            selectionAnchor = selectionAnchor,
                            selectionBaseEnd = selectionBaseEnd,
                            selectionRegistry = selectionRegistry,
                            searchQuery = searchState.query,
                            quotes = quotes,
                            ttsSegment = ttsState.segment?.takeIf {
                                ttsState.bookId == bookId && !it.isNote
                            },
                            actions = liveActions,
                            tapOffsetPx = pageAreaLeftPx.toFloat() + marginHPx.toFloat(),
                            tapScreenWidthPx = screenWidthPx.toFloat(),
                            hasBookmark = baseIndex != null && baseIndex in bookmarkPageIndices,
                            onBookmarkRibbon = { showBookmarks = true },
                            interactive = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (turningActive) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawSingleTurnShadow(
                                    progress = turnValue,
                                    forward = forward,
                                    width = size.width,
                                    height = size.height,
                                )
                            }
                            if (leafPage != null) {
                                Box(Modifier.fillMaxSize().clipToBounds()) {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val progress = turnValue
                                                rotationY = if (forward) -180f * progress else -180f + 180f * progress
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                                cameraDistance = 96f * density
                                                translationY = -sin(PI.toFloat() * progress) * liftPx
                                            },
                                    ) {
                                        BookPageFace(
                                            page = leafPage,
                                            pageIndex = leafIndex,
                                            pageBookmarks = leafIndex?.let { bookmarkPages[it] } ?: emptyList(),
                                            isRightPage = true,
                                            standalone = true,
                                            pageWidth = pageWidth,
                                            pageHeight = pageHeight,
                                            settings = settings,
                                            assets = assets,
                                            parsed = parsed,
                                            layouts = layouts,
                                            paperColor = paperColor,
                                            selection = null,
                                            selectionAnchor = null,
                                            selectionBaseEnd = null,
                                            selectionRegistry = turnRegistry,
                                            searchQuery = searchState.query,
                                            quotes = quotes,
                                            ttsSegment = ttsState.segment?.takeIf {
                                                ttsState.bookId == bookId && !it.isNote
                                            },
                                            actions = quietActions,
                                            tapOffsetPx = 0f,
                                            tapScreenWidthPx = screenWidthPx.toFloat(),
                                            hasBookmark = false,
                                            onBookmarkRibbon = {},
                                            interactive = false,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Canvas(Modifier.fillMaxSize()) {
                                            drawLeafShading(
                                                progress = turnValue,
                                                width = size.width,
                                                height = size.height,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Canvas(Modifier.fillMaxSize()) {
                            drawSinglePageSpine(
                                width = size.width,
                                height = size.height,
                                darkTheme = darkTheme,
                            )
                        }
                    } else {
                        val baseLeft = when {
                            !turningActive -> activeSpread
                            forward -> fromSpread
                            else -> toSpread
                        }
                        val baseRight = when {
                            !turningActive -> activeSpread
                            forward -> toSpread
                            else -> fromSpread
                        }
                        val leafFront = when {
                            !turningActive -> null
                            forward -> fromSpread?.right?.let { fromSpread.rightIndex to it }
                            else -> toSpread?.right?.let { toSpread.rightIndex to it }
                        }
                        val leafBack = when {
                            !turningActive -> null
                            forward -> toSpread?.left?.let { toSpread.leftIndex to it }
                            else -> fromSpread?.left?.let { fromSpread.leftIndex to it }
                        }
                        Row(Modifier.fillMaxSize()) {
                            val leftIndex = baseLeft?.leftIndex
                            BookPageFace(
                                page = baseLeft?.left,
                                pageIndex = leftIndex,
                                pageBookmarks = leftIndex?.let { bookmarkPages[it] } ?: emptyList(),
                                isRightPage = false,
                                standalone = false,
                                pageWidth = pageWidth,
                                pageHeight = pageHeight,
                                settings = settings,
                                assets = assets,
                                parsed = parsed,
                                layouts = layouts,
                                paperColor = paperColor,
                                selection = selection,
                                selectionAnchor = selectionAnchor,
                                selectionBaseEnd = selectionBaseEnd,
                                selectionRegistry = selectionRegistry,
                                searchQuery = searchState.query,
                                quotes = quotes,
                                ttsSegment = ttsState.segment?.takeIf {
                                    ttsState.bookId == bookId && !it.isNote
                                },
                                actions = liveActions,
                                tapOffsetPx = pageAreaLeftPx.toFloat() + marginHPx.toFloat(),
                                tapScreenWidthPx = screenWidthPx.toFloat(),
                                hasBookmark = leftIndex != null && leftIndex in bookmarkPageIndices,
                                onBookmarkRibbon = { showBookmarks = true },
                                interactive = true,
                                modifier = Modifier.width(pageWidth).fillMaxHeight(),
                            )
                            val rightIndex = baseRight?.rightIndex
                            BookPageFace(
                                page = baseRight?.right,
                                pageIndex = rightIndex,
                                pageBookmarks = rightIndex?.let { bookmarkPages[it] } ?: emptyList(),
                                isRightPage = true,
                                standalone = false,
                                pageWidth = pageWidth,
                                pageHeight = pageHeight,
                                settings = settings,
                                assets = assets,
                                parsed = parsed,
                                layouts = layouts,
                                paperColor = paperColor,
                                selection = selection,
                                selectionAnchor = selectionAnchor,
                                selectionBaseEnd = selectionBaseEnd,
                                selectionRegistry = selectionRegistry,
                                searchQuery = searchState.query,
                                quotes = quotes,
                                ttsSegment = ttsState.segment?.takeIf {
                                    ttsState.bookId == bookId && !it.isNote
                                },
                                actions = liveActions,
                                tapOffsetPx = pageAreaLeftPx.toFloat() + pageWidthPx.toFloat() +
                                    marginHPx.toFloat() + gutterPx.toFloat(),
                                tapScreenWidthPx = screenWidthPx.toFloat(),
                                hasBookmark = rightIndex != null && rightIndex in bookmarkPageIndices,
                                onBookmarkRibbon = { showBookmarks = true },
                                interactive = true,
                                modifier = Modifier.width(pageWidth).fillMaxHeight(),
                            )
                        }

                        if (turningActive) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawTurnShadow(
                                    progress = turnValue,
                                    forward = forward,
                                    pageWidth = pageWidthPx.toFloat(),
                                    height = pageHeightPx.toFloat(),
                                )
                            }
                            if (leafFront != null && leafBack != null) {
                                val (frontIndex, frontPage) = leafFront
                                val (backIndex, backPage) = leafBack
                                Box(
                                    Modifier
                                        .offset(x = pageWidth)
                                        .size(pageWidth, pageHeight)
                                        .graphicsLayer {
                                            val progress = turnValue
                                            rotationY = if (forward) -180f * progress else -180f + 180f * progress
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                            cameraDistance = 96f * density
                                            translationY = -sin(PI.toFloat() * progress) * liftPx
                                        },
                                ) {
                                    Box(
                                        Modifier.fillMaxSize().graphicsLayer {
                                            alpha = if (flipFaceShowsFront(turnValue, forward)) 1f else 0f
                                        },
                                    ) {
                                        BookPageFace(
                                            page = frontPage,
                                            pageIndex = frontIndex,
                                            pageBookmarks = bookmarkPages[frontIndex] ?: emptyList(),
                                            isRightPage = true,
                                            standalone = false,
                                            pageWidth = pageWidth,
                                            pageHeight = pageHeight,
                                            settings = settings,
                                            assets = assets,
                                            parsed = parsed,
                                            layouts = layouts,
                                            paperColor = paperColor,
                                            selection = null,
                                            selectionAnchor = null,
                                            selectionBaseEnd = null,
                                            selectionRegistry = turnRegistry,
                                            searchQuery = searchState.query,
                                            quotes = quotes,
                                            ttsSegment = ttsState.segment?.takeIf {
                                                ttsState.bookId == bookId && !it.isNote
                                            },
                                            actions = quietActions,
                                            tapOffsetPx = 0f,
                                            tapScreenWidthPx = screenWidthPx.toFloat(),
                                            hasBookmark = false,
                                            onBookmarkRibbon = {},
                                            interactive = false,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                alpha = if (!flipFaceShowsFront(turnValue, forward)) 1f else 0f
                                                scaleX = -1f
                                            },
                                    ) {
                                        BookPageFace(
                                            page = backPage,
                                            pageIndex = backIndex,
                                            pageBookmarks = bookmarkPages[backIndex] ?: emptyList(),
                                            isRightPage = false,
                                            standalone = false,
                                            pageWidth = pageWidth,
                                            pageHeight = pageHeight,
                                            settings = settings,
                                            assets = assets,
                                            parsed = parsed,
                                            layouts = layouts,
                                            paperColor = paperColor,
                                            selection = null,
                                            selectionAnchor = null,
                                            selectionBaseEnd = null,
                                            selectionRegistry = turnRegistry,
                                            searchQuery = searchState.query,
                                            quotes = quotes,
                                            ttsSegment = ttsState.segment?.takeIf {
                                                ttsState.bookId == bookId && !it.isNote
                                            },
                                            actions = quietActions,
                                            tapOffsetPx = 0f,
                                            tapScreenWidthPx = screenWidthPx.toFloat(),
                                            hasBookmark = false,
                                            onBookmarkRibbon = {},
                                            interactive = false,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    Canvas(Modifier.fillMaxSize()) {
                                        drawLeafShading(
                                            progress = turnValue,
                                            width = size.width,
                                            height = size.height,
                                        )
                                    }
                                }
                            }
                        }

                        // Корешок и тень в месте сгиба поверх текста и листа.
                        Canvas(Modifier.fillMaxSize()) {
                            drawBookGutter(
                                width = size.width,
                                height = size.height,
                                darkTheme = darkTheme,
                            )
                        }
                    }
                }
            }

            if (paginating && (restored || state.initialPagePosition != null || state.initialPage > 0)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            if (paginating) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                )
            }

            val pagesRead = (currentSpread?.let { it.startIndex + it.pageCount } ?: 0)
                .coerceAtMost(pages.size)
            val percent = if (pages.isEmpty()) 0f else pagesRead.toFloat() / pages.size
            val percentText = if (settings.progressDisplay == ProgressDisplay.Pages && pages.isNotEmpty()) {
                "$pagesRead / ${pages.size}"
            } else {
                formatPercent(percent)
            }

            // Верхняя/нижняя панели, плеер и выделение — оверлеи поверх книги.
            if (chromeVisible) {
                ReaderTopBar(
                    title = title,
                    author = state.book?.author,
                    onLibrary = ::saveAndBack,
                    onSettings = { showSettings = true },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                )
            }
            val ttsBarVisible = ttsState.active && ttsState.bookId == bookId
            val showBottomBar = chromeVisible && pages.isNotEmpty()
            val showFullscreenOverlay = !chromeVisible &&
                (settings.fullscreenProgress || settings.fullscreenClock)
            val bottomHandlesInsets = showBottomBar || showFullscreenOverlay
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
            ) {
                if (ttsBarVisible) {
                    TtsPlayerBar(
                        state = ttsState,
                        speed = settings.ttsSpeed,
                        controller = ttsController,
                        onSpeedChange = viewModel::setTtsSpeed,
                        onVoiceChange = { voice ->
                            if (ttsState.engine == TtsEngine.System) viewModel.setTtsSystemVoice(voice)
                            else viewModel.setTtsSileroVoice(voice)
                        },
                        onEngineChange = viewModel::setTtsEngine,
                        cornerInset = cornerInset,
                        navigationPadding = !bottomHandlesInsets,
                    )
                }
                if (showBottomBar) {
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
                        onBookmarks = { showBookmarks = true },
                        onQuotes = { showQuotes = true },
                        onChapters = { showChapters = true },
                        onSync = onSync,
                        onFonts = { showFonts = true },
                        onTts = {
                            if (ttsState.active) {
                                ttsController.showPlayer(true)
                            } else {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                    PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                ttsController.start(
                                    parsed = parsed,
                                    position = currentPosition,
                                    newSettings = settings,
                                    bookId = bookId,
                                    book = state.book,
                                    bookFile = assets?.file,
                                    bookFormat = assets?.format,
                                )
                                TtsPlayback.start(context)
                            }
                        },
                        ttsActive = ttsBarVisible,
                        cornerInset = cornerInset,
                    )
                } else if (showFullscreenOverlay) {
                    ReaderFullscreenOverlay(
                        progress = percent,
                        ticks = ticks,
                        clock = clock.takeIf { settings.fullscreenClock },
                        percent = percentText.takeIf { settings.fullscreenProgress },
                        showProgress = settings.fullscreenProgress,
                        onSeek = ::seek,
                        bookmarkTicks = bookmarkTicks,
                        modifier = Modifier.fillMaxWidth(),
                        cornerInset = cornerInset,
                    )
                }
            }

            SelectionOverlay(
                registry = selectionRegistry,
                selection = selection,
                overlayOrigin = overlayOrigin,
                onDragHandle = ::dragHandle,
                onDragEnd = ::stopHandleDrag,
            )

            if (selectedText.isNotBlank()) {
                val bounds = selection?.let { selectionRegistry.selectionBounds(it) }
                val centerY = bounds?.let { (it.top + it.bottom) / 2f - overlayOrigin.y }
                val barAtTop = centerY != null && centerY > overlaySize.height / 2f
                SelectionActionBar(
                    text = selectedText,
                    onCopy = {
                        clipboard.setText(AnnotatedString(selectedText))
                        clearSelection()
                    },
                    onQuote = { colors ->
                        selection?.let { viewModel.addQuote(it.start, it.end, colors) }
                        clearSelection()
                    },
                    onTranslate = {
                        clearSelection()
                        onTranslate(selectedText)
                    },
                    onShare = {
                        shareText(context, selectedText)
                        clearSelection()
                    },
                    onDismiss = ::clearSelection,
                    colorNames = settings.quoteColorNames,
                    modifier = Modifier
                        .align(if (barAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                        .then(
                            if (barAtTop) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding(),
                        )
                        .padding(horizontal = 12.dp, vertical = 12.dp),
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
    if (showFonts) {
        FontSheet(settings, viewModel, onDismiss = { showFonts = false })
    }
    if (showChapters) {
        ChaptersSheet(
            entries = remember(parsed) { parsed.chapterListEntries() },
            onSelect = { chapterIndex, paragraphIndex ->
                showChapters = false
                if (pages.isNotEmpty() && spreads.isNotEmpty()) {
                    val page = BookPosition(chapterIndex, paragraphIndex).pageIndex(pages, layouts)
                    jumpToSpread(bookSpreadIndexForPage(page, columns))
                }
            },
            onDismiss = { showChapters = false },
        )
    }
    if (showBookmarks) {
        BookmarksSheet(
            chapterTitles = parsed.chapters.map { it.title },
            bookmarks = bookmarks,
            onJump = { position ->
                showBookmarks = false
                jumpTo(position)
            },
            onDeleteBookmark = viewModel::deleteBookmark,
            onDismiss = { showBookmarks = false },
            onAddBookmark = {
                showBookmarks = false
                addBookmarkAtCurrentPosition()
            },
            onUpdateBookmark = { bookmark ->
                viewModel.updateBookmark(bookmark.id, bookmark.preview, bookmark.comment)
            },
        )
    }
    if (showQuotes) {
        QuotesSheet(
            quotes = quotes,
            onJump = { position ->
                showQuotes = false
                jumpTo(position)
            },
            onDeleteQuote = viewModel::deleteQuote,
            onDismiss = { showQuotes = false },
            colorNames = settings.quoteColorNames,
            onUpdateQuote = { id, text, colors, comment ->
                viewModel.updateQuote(id, text, colors, comment)
            },
            bookAuthor = parsed.author.orEmpty(),
            bookTitle = title,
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
            onTranslate = { selected ->
                shownNote = null
                onTranslate(selected)
            },
            onQuote = { quote, colors ->
                (shownNotePage ?: currentSpread?.firstPage)?.let { page ->
                    viewModel.addQuote(chapterPagePosition(page, layouts), quote, colors)
                }
            },
            onDismiss = {
                shownNote = null
                shownNotePage = null
            },
            colorNames = settings.quoteColorNames,
        )
    }
    pendingBookmark?.let { (position, defaultName) ->
        BookmarkEditDialog(
            title = stringResource(R.string.new_bookmark),
            defaultName = defaultName,
            onConfirm = { name, comment ->
                viewModel.addBookmark(position, name, comment)
                pendingBookmark = null
            },
            onDismiss = { pendingBookmark = null },
        )
    }
    QuoteMenuHost(
        quoteMenu = quoteMenu,
        editingQuote = editingQuote,
        deletingQuote = deletingQuote,
        colorNames = settings.quoteColorNames,
        bookAuthor = parsed.author.orEmpty(),
        bookTitle = title,
        viewModel = viewModel,
        onQuoteMenuChange = { quoteMenu = it },
        onEditingQuoteChange = { editingQuote = it },
        onDeletingQuoteChange = { deletingQuote = it },
        onTranslate = onTranslate,
    )
}

@Composable
private fun BookPageFace(
    page: ReaderPage?,
    pageIndex: Int?,
    pageBookmarks: List<Bookmark>,
    isRightPage: Boolean,
    standalone: Boolean,
    pageWidth: Dp,
    pageHeight: Dp,
    settings: ReaderSettings,
    assets: ReaderAssets?,
    parsed: ParsedBook,
    layouts: List<ChapterLayout>,
    paperColor: Color,
    selection: ReaderSelection?,
    selectionAnchor: BookPosition?,
    selectionBaseEnd: BookPosition?,
    selectionRegistry: SelectionRegistry,
    searchQuery: String,
    quotes: List<Quote>,
    ttsSegment: TtsSegment?,
    actions: BookPageActions,
    tapOffsetPx: Float,
    tapScreenWidthPx: Float,
    hasBookmark: Boolean,
    onBookmarkRibbon: () -> Unit,
    interactive: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val marginHPx = with(density) { settings.pageMarginHorizontal.dp.roundToPx() }
    val marginVPx = with(density) { settings.pageMarginVertical.dp.roundToPx() }
    val gutterPx = if (standalone) 0 else with(density) { BookGutterExtra.roundToPx() }
    val footerPx = with(density) { BookPageFooter.roundToPx() }
    val innerPaddingPx = marginHPx + gutterPx
    val startPaddingPx = if (standalone) marginHPx else if (isRightPage) innerPaddingPx else marginHPx
    val endPaddingPx = if (standalone) marginHPx else if (isRightPage) marginHPx else innerPaddingPx
    val startPadding = with(density) { startPaddingPx.toDp() }
    val endPadding = with(density) { endPaddingPx.toDp() }
    val topPadding = with(density) { marginVPx.toDp() }
    val bottomPadding = with(density) { (marginVPx + footerPx).toDp() }
    val marginH = with(density) { marginHPx.toDp() }
    val innerPadding = with(density) { innerPaddingPx.toDp() }
    val shape = if (standalone) {
        RoundedCornerShape(5.dp)
    } else if (isRightPage) {
        RoundedCornerShape(topStart = 0.dp, topEnd = 5.dp, bottomEnd = 5.dp, bottomStart = 0.dp)
    } else {
        RoundedCornerShape(topStart = 5.dp, topEnd = 0.dp, bottomEnd = 0.dp, bottomStart = 5.dp)
    }
    val textureColor = MaterialTheme.colorScheme.onBackground
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.4f

    Box(modifier) {
        if (page == null) {
            BookEndpaper(
                isRightPage = isRightPage,
                standalone = standalone,
                modifier = Modifier.matchParentSize().clip(shape),
            )
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(shape)
                    .background(paperColor)
                    .paperTexture(settings.texture, textureColor)
                    .bookPageLighting(
                        isRightPage = isRightPage,
                        standalone = standalone,
                        darkTheme = darkTheme,
                    ),
            )
        }
        if (page != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(
                        start = startPadding,
                        end = endPadding,
                        top = topPadding,
                        bottom = bottomPadding,
                    ),
            ) {
                PagedPageView(
                    pageIndex = pageIndex ?: 0,
                    pageData = page,
                    assets = assets,
                    parsed = parsed,
                    layouts = layouts,
                    settings = settings,
                    quotes = quotes,
                    searchQuery = searchQuery,
                    ttsSegment = ttsSegment,
                    selection = selection,
                    selectionAnchor = selectionAnchor,
                    selectionBaseEnd = selectionBaseEnd,
                    selectionRegistry = selectionRegistry,
                    tapOffsetPx = tapOffsetPx,
                    tapScreenWidthPx = tapScreenWidthPx,
                    hasBookmark = hasBookmark,
                    onSelectionStart = actions.onSelectionStart,
                    onSelectionChange = actions.onSelectionChange,
                    onOpenNote = actions.onOpenNote,
                    onClearSelection = actions.onClearSelection,
                    onTurnPage = actions.onTurnPage,
                    onToggleChrome = actions.onToggleChrome,
                    onQuoteMenu = actions.onQuoteMenu,
                    onGlobalSelectionDrag = actions.onGlobalSelectionDrag,
                    onGlobalSelectionDragEnd = actions.onGlobalSelectionDragEnd,
                    onImageLongPress = actions.onImageLongPress,
                    showBookmarkBadge = false,
                    interactive = interactive,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            pageIndex?.let { index ->
                val atEnd = standalone || isRightPage
                Text(
                    text = "${index + 1}",
                    modifier = Modifier
                        .align(if (atEnd) Alignment.BottomEnd else Alignment.BottomStart)
                        .padding(
                            start = if (atEnd) 0.dp else marginH,
                            end = if (atEnd) marginH else 0.dp,
                            bottom = 10.dp,
                        ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f),
                )
            }
        }

        if (page != null && pageIndex != null && pageBookmarks.isNotEmpty()) {
            val ribbonLength = pageHeight * 0.44f
            val count = pageBookmarks.size
            pageBookmarks.forEachIndexed { index, bookmark ->
                val baseCenter = if (isRightPage || standalone) {
                    innerPadding / 2
                } else {
                    pageWidth - innerPadding / 2
                }
                val spread = 9.dp * (index - (count - 1) / 2f)
                val minCenter = if (isRightPage || standalone) {
                    9.dp
                } else {
                    pageWidth - innerPadding + 9.dp
                }
                val maxCenter = if (isRightPage || standalone) {
                    innerPadding - 9.dp
                } else {
                    pageWidth - 9.dp
                }
                val lo = minOf(minCenter, maxCenter)
                val hi = maxOf(minCenter, maxCenter)
                val center = (baseCenter + spread).coerceIn(lo, hi)
                BookmarkRibbon(
                    bookmark = bookmark,
                    centerX = center,
                    length = ribbonLength,
                    onClick = onBookmarkRibbon,
                    modifier = Modifier,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Рисование книги
// ---------------------------------------------------------------------------------------------

private fun DrawScope.drawDeskPhotoLighting(
    width: Float,
    height: Float,
    darkTheme: Boolean,
) {
    drawRect(Color(0xFF140B07).copy(alpha = if (darkTheme) 0.40f else 0.22f))
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x30D39A5B), Color.Transparent),
            center = Offset(width * 0.47f, height * 0.38f),
            radius = max(width, height) * 0.58f,
        ),
    )
    drawRect(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to Color.Transparent,
                0.48f to Color.Transparent,
                1.0f to Color.Black.copy(alpha = 0.62f),
            ),
            center = Offset(width / 2f, height / 2f),
            radius = max(width, height) * 0.82f,
        ),
    )
}

private fun DrawScope.drawBookShadow(
    center: Offset,
    width: Float,
    height: Float,
) {
    val layers = 26
    val maxSpread = 34.dp.toPx()
    val shadowCenterY = center.y + 16.dp.toPx()
    for (layer in 0 until layers) {
        val fraction = layer / (layers - 1f)
        val spread = maxSpread * (1f - fraction)
        val alpha = 0.0045f + fraction * 0.0065f
        drawRoundRect(
            color = Color.Black.copy(alpha = alpha),
            topLeft = Offset(center.x - width / 2f - spread, shadowCenterY - height / 2f - spread * 0.45f),
            size = Size(width + spread * 2f, height + spread * 1.25f),
            cornerRadius = CornerRadius(18.dp.toPx() + spread * 0.3f),
        )
    }
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.34f),
        topLeft = Offset(center.x - width / 2f + 8.dp.toPx(), center.y + height / 2f - 2.dp.toPx()),
        size = Size(width - 16.dp.toPx(), 16.dp.toPx()),
        cornerRadius = CornerRadius(14.dp.toPx()),
    )
}

private fun DrawScope.drawBookCover(
    width: Float,
    height: Float,
    leather: ImageBitmap?,
    singlePage: Boolean,
) {
    val top = 4.dp.toPx()
    val bottom = height - 2.dp.toPx()
    val radius = 17.dp.toPx()
    val coverTop = Color(0xFF553624)
    val coverMid = Color(0xFF2F1B11)
    val coverBottom = Color(0xFF1A0E09)
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(coverTop, coverMid, coverBottom),
            start = Offset(0f, top),
            end = Offset(width, bottom),
        ),
        topLeft = Offset(0f, top),
        size = Size(width, bottom - top),
        cornerRadius = CornerRadius(radius),
    )
    if (leather != null) {
        val coverPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(0f, top, width, bottom),
                    cornerRadius = CornerRadius(radius),
                ),
            )
        }
        clipPath(coverPath) {
            drawImage(
                image = leather,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(leather.width, leather.height),
                dstOffset = IntOffset(0, top.roundToInt()),
                dstSize = IntSize(width.roundToInt(), (bottom - top).roundToInt()),
                filterQuality = FilterQuality.High,
            )
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.36f),
                        Color.Transparent,
                        Color(0xFF090403).copy(alpha = 0.42f),
                    ),
                    start = Offset(0f, top),
                    end = Offset(width, bottom),
                ),
                topLeft = Offset(0f, top),
                size = Size(width, bottom - top),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x33B7774A), Color.Transparent),
                    center = Offset(width * 0.38f, top + (bottom - top) * 0.25f),
                    radius = width * 0.72f,
                ),
                topLeft = Offset(0f, top),
                size = Size(width, bottom - top),
            )
        }
    }
    drawRoundRect(
        color = Color.White.copy(alpha = 0.08f),
        topLeft = Offset(2.dp.toPx(), top + 1.dp.toPx()),
        size = Size(width - 4.dp.toPx(), bottom - top - 2.dp.toPx()),
        cornerRadius = CornerRadius(radius - 1.dp.toPx()),
        style = Stroke(width = 1.dp.toPx()),
    )
    val inset = BookCoverFrameInset.toPx()
    val frameTop = top + inset
    val frameHeight = bottom - top - inset * 2f
    val innerOffset = 1.4.dp.toPx()
    drawRoundRect(
        color = Color(0xFF090503).copy(alpha = 0.65f),
        topLeft = Offset(inset, frameTop),
        size = Size(width - inset * 2f, frameHeight),
        cornerRadius = CornerRadius((radius - inset).coerceAtLeast(2f)),
        style = Stroke(width = 1.2.dp.toPx()),
    )
    drawRoundRect(
        color = Color(0xFFCBA65F).copy(alpha = 0.30f),
        topLeft = Offset(inset + innerOffset, frameTop + innerOffset),
        size = Size(
            width - (inset + innerOffset) * 2f,
            frameHeight - innerOffset * 2f,
        ),
        cornerRadius = CornerRadius((radius - inset - innerOffset).coerceAtLeast(2f)),
        style = Stroke(width = 0.8.dp.toPx()),
    )
    if (!singlePage) {
        drawLine(
            Color.Black.copy(alpha = 0.33f),
            Offset(width / 2f, top + 2.dp.toPx()),
            Offset(width / 2f, bottom - 2.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
        )
    }
}

private fun DrawScope.drawPageStack(
    width: Float,
    height: Float,
    paperColor: Color,
) {
    val left = BookPageInsetX.toPx()
    val right = width - BookPageInsetX.toPx()
    val top = BookPageInsetTop.toPx()
    val pageBottom = height - BookPageInsetBottom.toPx()
    val edgeBase = if (paperColor.luminance() > 0.5f) {
        lerp(paperColor, Color(0xFFC7B596), 0.38f)
    } else {
        lerp(paperColor, Color(0xFF5D4A37), 0.46f)
    }
    val layers = 4
    for (layer in layers downTo 1) {
        val depth = layer * 1.dp.toPx()
        val layerColor = if (layer % 2 == 0) {
            edgeBase
        } else {
            lerp(edgeBase, Color.Black, 0.12f)
        }
        drawRoundRect(
            color = layerColor,
            topLeft = Offset(left - BookStackSides.toPx(), top),
            size = Size(right - left + BookStackSides.toPx() * 2f, pageBottom - top + depth),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
    }
    for (layer in 1..layers) {
        val y = pageBottom + layer * 1.dp.toPx()
        drawLine(
            Color.Black.copy(alpha = 0.14f),
            Offset(left - BookStackSides.toPx(), y),
            Offset(right + BookStackSides.toPx(), y),
            strokeWidth = 0.6.dp.toPx(),
        )
    }
    val headbandWidth = 46.dp.toPx()
    val headbandLeft = width / 2f - headbandWidth / 2f
    val stripe = 2.6.dp.toPx()
    for (band in listOf(top - 2.dp.toPx(), pageBottom + BookStackDepth.toPx())) {
        var x = headbandLeft
        var index = 0
        while (x < headbandLeft + headbandWidth) {
            val color = if (index % 2 == 0) Color(0xFFD8B98B) else Color(0xFF7A3730)
            drawRect(
                color,
                Offset(x, band),
                Size(min(stripe, headbandLeft + headbandWidth - x), 3.dp.toPx()),
            )
            x += stripe
            index++
        }
    }
}

private fun Modifier.bookPageLighting(
    isRightPage: Boolean,
    standalone: Boolean,
    darkTheme: Boolean,
): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val grain = buildPageGrain(w, h, density, darkTheme)
    onDrawBehind {
        drawRect(
            Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = if (darkTheme) 0.035f else 0.10f), Color.Transparent),
                center = Offset(w * 0.28f, h * 0.05f),
                radius = max(w, h) * 0.82f,
            ),
        )
        grain.forEach { stroke -> drawPath(stroke.path, stroke.color, style = Stroke(stroke.width)) }
        drawRect(
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Black.copy(alpha = 0.10f),
                    0.06f to Color.Transparent,
                    0.94f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = if (darkTheme) 0.16f else 0.10f),
                ),
                startY = 0f,
                endY = h,
            ),
        )
        if (standalone) {
            drawRect(
                Brush.horizontalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.10f), Color.Transparent),
                    startX = 0f,
                    endX = w * 0.08f,
                ),
            )
            drawRect(
                Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.10f)),
                    startX = w * 0.92f,
                    endX = w,
                ),
            )
        } else if (isRightPage) {
            drawRect(
                Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.10f)),
                    startX = 0f,
                    endX = w,
                ),
            )
        } else {
            drawRect(
                Brush.horizontalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.10f), Color.Transparent, Color.Transparent),
                    startX = 0f,
                    endX = w,
                ),
            )
        }
    }
}

private data class DeskStroke(val path: Path, val color: Color, val width: Float)

private fun buildPageGrain(w: Float, h: Float, density: Float, darkTheme: Boolean): List<DeskStroke> {
    val random = BookRandom((w.toInt() * 31 + h.toInt() * 17 + 911).toInt())
    val result = ArrayList<DeskStroke>(180)
    repeat(150) {
        val x = random.next() * w
        val y = random.next() * h
        val length = (1.2f + random.next() * 5.5f) * density
        val angle = (random.next() - 0.5f) * 0.7f
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x + cos(angle) * length, y + sin(angle) * length)
        }
        val alpha = (if (darkTheme) 0.026f else 0.024f) * (0.55f + random.next())
        val color = if (random.next() > 0.5f) Color.White.copy(alpha = alpha) else Color.Black.copy(alpha = alpha)
        result += DeskStroke(path, color, (0.45f + random.next() * 0.65f) * density)
    }
    return result
}

private fun DrawScope.drawBookGutter(width: Float, height: Float, darkTheme: Boolean) {
    val center = width / 2f
    val fade = 44.dp.toPx()
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.30f)),
            startX = center - fade,
            endX = center,
        ),
        topLeft = Offset(center - fade, 0f),
        size = Size(fade, height),
    )
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.18f), Color.Transparent),
            startX = center,
            endX = center + fade,
        ),
        topLeft = Offset(center, 0f),
        size = Size(fade, height),
    )
    drawLine(
        Color.Black.copy(alpha = 0.50f),
        Offset(center, 0f),
        Offset(center, height),
        strokeWidth = 2.4.dp.toPx(),
    )
    drawLine(
        Color.White.copy(alpha = if (darkTheme) 0.04f else 0.08f),
        Offset(center - 2.4.dp.toPx(), 0f),
        Offset(center - 2.4.dp.toPx(), height),
        strokeWidth = 1.dp.toPx(),
    )
    drawLine(
        Color.White.copy(alpha = 0.05f),
        Offset(center + 2.4.dp.toPx(), 0f),
        Offset(center + 2.4.dp.toPx(), height),
        strokeWidth = 1.dp.toPx(),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.10f), Color.Transparent),
            endY = 14.dp.toPx(),
        ),
        topLeft = Offset(0f, 0f),
        size = Size(width, 14.dp.toPx()),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.12f)),
            startY = height - 12.dp.toPx(),
            endY = height,
        ),
        topLeft = Offset(0f, height - 12.dp.toPx()),
        size = Size(width, 12.dp.toPx()),
    )
}

private fun DrawScope.drawSinglePageSpine(
    width: Float,
    height: Float,
    darkTheme: Boolean,
) {
    val fade = 16.dp.toPx()
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent),
            startX = 0f,
            endX = fade,
        ),
        topLeft = Offset(0f, 0f),
        size = Size(fade, height),
    )
    drawLine(
        Color.Black.copy(alpha = 0.38f),
        Offset(0f, 0f),
        Offset(0f, height),
        strokeWidth = 1.8.dp.toPx(),
    )
    drawLine(
        Color.White.copy(alpha = if (darkTheme) 0.04f else 0.08f),
        Offset(2.dp.toPx(), 0f),
        Offset(2.dp.toPx(), height),
        strokeWidth = 1.dp.toPx(),
    )
}

private fun DrawScope.drawTurnShadow(
    progress: Float,
    forward: Boolean,
    pageWidth: Float,
    height: Float,
) {
    val strength = abs(sin(2f * PI.toFloat() * progress))
    if (strength <= 0.01f) return
    val fade = pageWidth * (0.30f + 0.30f * progress)
    val center = size.width / 2f
    val onRight = if (forward) progress < 0.5f else progress >= 0.5f
    if (onRight) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Black.copy(alpha = 0.42f * strength), Color.Transparent),
                startX = center,
                endX = center + fade,
            ),
            topLeft = Offset(center, 0f),
            size = Size(fade, height),
        )
    } else {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f * strength)),
                startX = center - fade,
                endX = center,
            ),
            topLeft = Offset(center - fade, 0f),
            size = Size(fade, height),
        )
    }
}

private fun DrawScope.drawSingleTurnShadow(
    progress: Float,
    forward: Boolean,
    width: Float,
    height: Float,
) {
    val strength = abs(sin(PI.toFloat() * progress))
    if (strength <= 0.01f) return
    val fade = width * (0.34f + 0.28f * progress)
    // Тень от поднятого листа ложится на левую половину одиночной страницы.
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.26f * strength),
                Color.Transparent,
            ),
            startX = 0f,
            endX = fade,
        ),
        topLeft = Offset(0f, 0f),
        size = Size(fade, height),
    )
}

private fun DrawScope.drawLeafShading(
    progress: Float,
    width: Float,
    height: Float,
) {
    val edge = sin(PI.toFloat() * progress)
    if (edge <= 0f) return
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.17f * edge),
                Color.Transparent,
                Color.White.copy(alpha = 0.05f * edge),
                Color.Black.copy(alpha = 0.10f * edge),
            ),
            startX = 0f,
            endX = width,
        ),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.04f * edge), Color.Transparent, Color.Black.copy(alpha = 0.08f * edge)),
        ),
    )
    drawLine(
        Color.Black.copy(alpha = 0.20f * edge),
        Offset(width - 1.dp.toPx(), 0f),
        Offset(width - 1.dp.toPx(), height),
        strokeWidth = 1.5.dp.toPx(),
    )
}

@Composable
private fun BookEndpaper(
    isRightPage: Boolean,
    standalone: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = if (standalone) {
        RoundedCornerShape(5.dp)
    } else if (isRightPage) {
        RoundedCornerShape(topStart = 0.dp, topEnd = 5.dp, bottomEnd = 5.dp, bottomStart = 0.dp)
    } else {
        RoundedCornerShape(topStart = 5.dp, topEnd = 0.dp, bottomEnd = 0.dp, bottomStart = 5.dp)
    }
    Canvas(modifier.clip(shape)) {
        val w = size.width
        val h = size.height
        val baseTop = Color(0xFF5B3834)
        val baseBottom = Color(0xFF2B1817)
        drawRect(Brush.linearGradient(listOf(baseTop, baseBottom), start = Offset(0f, 0f), end = Offset(w, h)))
        val random = BookRandom(0x1F0A)
        repeat(26) { index ->
            val yBase = h * (0.08f + index * 0.036f) + random.next() * h * 0.02f
            val amplitude = (7f + random.next() * 20f) * density
            val phase = random.next() * 6.2831855f
            val path = Path()
            val steps = 14
            for (step in 0..steps) {
                val fraction = step / steps.toFloat()
                val x = -20f * density + (w + 40f * density) * fraction
                val y = yBase + sin(fraction * 3.4f * PI.toFloat() + phase) * amplitude +
                    sin(fraction * 8.7f * PI.toFloat() + phase * 0.6f) * amplitude * 0.22f
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val color = if (index % 3 == 0) {
                Color(0xFFD6A68A).copy(alpha = 0.035f + random.next() * 0.025f)
            } else {
                Color(0xFF1A0A0A).copy(alpha = 0.06f + random.next() * 0.05f)
            }
            drawPath(path, color, style = Stroke((0.7f + random.next() * 2.2f) * density))
        }
        val innerSideStart = !isRightPage
        drawRect(
            Brush.horizontalGradient(
                colors = if (innerSideStart) {
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f))
                } else {
                    listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent)
                },
                startX = 0f,
                endX = w,
            ),
        )
        val inset = 22.dp.toPx()
        val frameColor = Color(0xFFD2AE72).copy(alpha = 0.42f)
        drawRect(
            frameColor,
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2f, h - inset * 2f),
            style = Stroke(1.2.dp.toPx()),
        )
        drawRect(
            Color.Black.copy(alpha = 0.22f),
            topLeft = Offset(inset + 3.dp.toPx(), inset + 3.dp.toPx()),
            size = Size(w - (inset + 3.dp.toPx()) * 2f, h - (inset + 3.dp.toPx()) * 2f),
            style = Stroke(0.9.dp.toPx()),
        )
        val cx = w / 2f
        val cy = h * 0.42f
        val d = 22.dp.toPx()
        val diamond = Path().apply {
            moveTo(cx, cy - d)
            lineTo(cx + d * 0.72f, cy)
            lineTo(cx, cy + d)
            lineTo(cx - d * 0.72f, cy)
            close()
        }
        drawPath(diamond, Color(0xFFD2AE72).copy(alpha = 0.22f), style = Stroke(1.2.dp.toPx()))
        drawPath(
            Path().apply {
                moveTo(cx, cy - d * 0.44f)
                lineTo(cx + d * 0.32f, cy)
                lineTo(cx, cy + d * 0.44f)
                lineTo(cx - d * 0.32f, cy)
                close()
            },
            Color(0xFFD2AE72).copy(alpha = 0.24f),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Ленты закладок
// ---------------------------------------------------------------------------------------------

private val BookmarkRibbonColors = listOf(
    Color(0xFFA9362F),
    Color(0xFF3C6B53),
    Color(0xFF365D80),
    Color(0xFF94702E),
    Color(0xFF744D7E),
    Color(0xFFB04F6B),
)

private fun bookmarkRibbonColor(bookmark: Bookmark): Color {
    val hash = bookmark.id.hashCode() and 0x7fffffff
    return BookmarkRibbonColors[hash % BookmarkRibbonColors.size]
}

@Composable
private fun BookmarkRibbon(
    bookmark: Bookmark,
    centerX: Dp,
    length: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = bookmarkRibbonColor(bookmark)
    val ribbonWidth = 11.dp
    val clickWidth = 22.dp
    val topOverhang = 12.dp
    val ribbonHeight = length + topOverhang
    Box(
        modifier = modifier
            .offset(x = centerX - clickWidth / 2, y = -topOverhang)
            .width(clickWidth)
            .height(ribbonHeight)
            .pointerInput(bookmark.id) {
                detectTapGestures { onClick() }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = ribbonWidth.toPx()
            val left = (size.width - w) / 2f
            val right = left + w
            val bottom = size.height - 1.dp.toPx()
            val notch = 7.dp.toPx()
            val body = Path().apply {
                moveTo(left, 0f)
                lineTo(right, 0f)
                lineTo(right, bottom - notch * 0.35f)
                lineTo((left + right) / 2f, bottom)
                lineTo(left, bottom - notch * 0.35f)
                close()
            }
            translate(1.6.dp.toPx(), 2.4.dp.toPx()) {
                drawPath(body, Color.Black.copy(alpha = 0.26f))
            }
            drawPath(
                body,
                Brush.horizontalGradient(
                    colors = listOf(
                        color.copy(red = (color.red * 0.62f), green = (color.green * 0.62f), blue = (color.blue * 0.62f)),
                        color.copy(red = min(1f, color.red * 1.12f), green = min(1f, color.green * 1.12f), blue = min(1f, color.blue * 1.12f)),
                        color.copy(red = (color.red * 0.80f), green = (color.green * 0.80f), blue = (color.blue * 0.80f)),
                    ),
                    startX = left,
                    endX = right,
                ),
            )
            drawLine(
                Color.White.copy(alpha = 0.22f),
                Offset(left + w * 0.28f, 2.dp.toPx()),
                Offset(left + w * 0.28f, bottom - notch * 1.6f),
                strokeWidth = 1.1.dp.toPx(),
            )
            drawLine(
                color.copy(alpha = 0.45f),
                Offset(left, 0f),
                Offset(left, bottom - notch * 0.35f),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                Color.Black.copy(alpha = 0.22f),
                Offset(right, 0f),
                Offset(right, bottom - notch * 0.35f),
                strokeWidth = 1.dp.toPx(),
            )
            drawRect(Color.Black.copy(alpha = 0.22f), Offset(left, 0f), Size(w, 3.dp.toPx()))
        }
    }
}

/** Детерминированный генератор для зерна и волокон: рисунок не «мигает» при перерисовке. */
private class BookRandom(seed: Int) {
    private var state: Int = seed * 747796405 + 2891336453.toInt()

    fun next(): Float {
        var x = state
        x = x xor (x ushr 16)
        x *= 0x7feb352d
        x = x xor (x ushr 15)
        x *= 0x846ca68b.toInt()
        x = x xor (x ushr 16)
        state = x + 0x9e3779b9.toInt()
        return (x ushr 1) / Int.MAX_VALUE.toFloat()
    }
}
