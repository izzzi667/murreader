package com.reader.app.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reader.app.data.Book
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.ReaderSettings
import com.reader.app.data.TtsSegment
import com.reader.app.data.Quote
import com.reader.app.desktop.AppDirs
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import com.reader.app.ui.ChapterLayout
import com.reader.app.ui.ChapterLineCache
import com.reader.app.ui.PageCache
import com.reader.app.ui.PageMemoryCache
import com.reader.app.ui.ReaderPage
import com.reader.app.ui.AttachedImageSpacing
import com.reader.app.ui.ReaderSelection
import com.reader.app.ui.SelectionRegistry
import com.reader.app.ui.annotatedParagraph
import com.reader.app.ui.attachedImageMaxHeight
import com.reader.app.ui.displaySizeDp
import com.reader.app.ui.layoutBook
import com.reader.app.ui.measureChapterLines
import com.reader.app.ui.pageFingerprint
import com.reader.app.ui.paginateBook
import com.reader.app.ui.paperTexture
import com.reader.app.ui.toAnnotatedString
import com.reader.app.ui.toCachedPage
import com.reader.app.ui.toReaderPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Геометрия книжного разворота. Размеры подобраны так, чтобы на обычном
// мониторе страницы были крупными, а на ультрашироком разворот не растягивался.
private val BookMaxWidth = 1320.dp
private val BookMaxHeight = 900.dp
private const val BookAspect = 1.4666667f
private val BookOuterMargin = 32.dp
private val BookPageInsetX = 16.dp
private val BookPageInsetTop = 16.dp
private val BookPageInsetBottom = 14.dp
private val BookGutterExtra = 16.dp
private val BookPageFooter = 20.dp
private val BookStackDepth = 9.dp
private val BookStackSides = 2.dp

/** Разворот книжного режима: нечётные страницы лежат слева, чётные — справа. */
internal data class BookSpread(
    val left: ReaderPage?,
    val leftIndex: Int?,
    val right: ReaderPage?,
    val rightIndex: Int?,
)

/** Количество разворотов: первая страница всегда начинается справа, как в бумажной книге. */
internal fun bookSpreadCount(pageCount: Int): Int = if (pageCount <= 0) 0 else pageCount / 2 + 1

/** Разворот, в котором лежит страница [pageIndex]. */
internal fun bookSpreadIndexForPage(pageIndex: Int): Int =
    if (pageIndex % 2 == 0) pageIndex / 2 else (pageIndex + 1) / 2

/**
 * Какая сторона листа обращена к читателю при [progress] от 0 до 1.
 * Для переднего переворота лицевая сторона видна до середины, для заднего —
 * после середины; иначе на обратном листании лицевая страница поворачивается
 * зеркально вместо оборотной.
 */
internal fun flipFaceShowsFront(progress: Float, forward: Boolean): Boolean =
    if (forward) progress < 0.5f else progress >= 0.5f

/** Раскладывает последовательность страниц по разворотам с первой страницей справа. */
internal fun buildBookSpreads(pages: List<ReaderPage>): List<BookSpread> {
    if (pages.isEmpty()) return emptyList()
    return List(bookSpreadCount(pages.size)) { spreadIndex ->
        val rightIndex = spreadIndex * 2
        val leftIndex = rightIndex - 1
        BookSpread(
            left = pages.getOrNull(leftIndex),
            leftIndex = leftIndex.takeIf { it in pages.indices && pages.getOrNull(it) != null },
            right = pages.getOrNull(rightIndex),
            rightIndex = rightIndex.takeIf { it in pages.indices && pages.getOrNull(it) != null },
        )
    }
}

/**
 * Индекс страницы, содержащей позицию [position]. Позиция может указывать
 * в середину страницы (поиск, TTS), поэтому берём последнюю начавшуюся страницу.
 */
internal fun bookPageIndexAt(
    layouts: List<ChapterLayout>,
    pages: List<ReaderPage>,
    position: BookPosition,
): Int {
    if (pages.isEmpty()) return 0
    val layout = layouts.getOrNull(position.chapterIndex)
    val target = (layout?.paragraphStarts?.getOrNull(position.paragraphIndex) ?: 0) +
        position.offset.coerceAtLeast(0)
    var found = -1
    for (index in pages.indices) {
        val page = pages[index]
        if (page.chapterIndex == position.chapterIndex && page.chapterOffset <= target) found = index
    }
    if (found >= 0) return found
    val first = pages.indexOfFirst { it.chapterIndex == position.chapterIndex }
    return if (first >= 0) first else 0
}

private fun BookSpread.representativePage(): ReaderPage? = left ?: right

private fun BookSpread.pageLabel(pageCount: Int): String? {
    val first = leftIndex ?: rightIndex ?: return null
    val last = rightIndex ?: first
    return if (first == last) "${first + 1} / $pageCount" else "${first + 1}–${last + 1} / $pageCount"
}

private fun chapterPagePosition(page: ReaderPage, layouts: List<ChapterLayout>): BookPosition {
    val paragraph = layouts.getOrNull(page.chapterIndex)?.paragraphAt(page.chapterOffset) ?: 0
    return BookPosition(page.chapterIndex, paragraph, page.chapterOffset)
}

@Composable
private fun bookPaperColor(): Color {
    val background = MaterialTheme.colorScheme.background
    // В OLED-теме оставляем чистый чёрный, в остальных — чуть тёплый книжный тон.
    if (background.luminance() < 0.02f) return background
    return if (background.luminance() < 0.4f) {
        lerp(background, Color(0xFFFFF1D9), 0.035f)
    } else {
        lerp(background, Color(0xFFFFFBF2), 0.38f)
    }
}

/**
 * Книжный режим: разворот как физическая книга. Пагинация та же, что у
 * постраничного режима, но страницы показываются попарно на подложке-столе,
 * с переплётом, стопкой листов, тенью в корешке и лентами закладок.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun BookReader(
    book: Book,
    parsed: ParsedBook,
    settings: ReaderSettings,
    bookFile: File,
    position: BookPosition,
    jumpRequest: Int,
    jumpTarget: BookPosition,
    bookmarks: List<Bookmark>,
    onPosition: (BookPosition) -> Unit,
    onNote: (NoteLink) -> Unit,
    registerStep: ((Int) -> Unit) -> Unit,
    onPageLabel: (String?) -> Unit,
    onQuote: (BookPosition, String) -> Unit,
    onPhotoQuote: (BookPosition, String) -> Unit,
    onBookmark: (BookPosition) -> Unit,
    onBookmarkRibbon: (Bookmark) -> Unit,
    onCopy: (String) -> Unit,
    onTranslate: (String) -> Unit,
    selection: ReaderSelection?,
    selectionRegistry: SelectionRegistry,
    searchQuery: String,
    quotes: List<Quote>,
    ttsSegment: TtsSegment?,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onGlobalSelectionDrag: (Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    onClearSelection: () -> Unit,
    onPageTurn: () -> Unit,
    onToggleFullscreen: () -> Unit = {},
    onImageOpen: (ChapterImage) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val headingColor = MaterialTheme.colorScheme.primary
    val headingSize = (settings.fontSizeSp * 1.3f).sp
    val bodyStyle = readerTextStyle(settings)
    val paperColor = bookPaperColor()
    val deskBitmap = remember { desktopResourceBitmap("book/desk_wood.webp") }
    val leatherBitmap = remember { desktopResourceBitmap("book/leather_cover.webp") }
    val currentPosition by rememberUpdatedState(position)
    val currentOnPosition by rememberUpdatedState(onPosition)
    val currentOnLabel by rememberUpdatedState(onPageLabel)
    val currentOnPageTurn by rememberUpdatedState(onPageTurn)
    val currentOnClearSelection by rememberUpdatedState(onClearSelection)
    val currentOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)

    val layouts = remember(parsed, settings.paragraphGap, settings.firstLineIndent) {
        layoutBook(parsed, indent = if (settings.firstLineIndent) "\u2003\u2003" else "", paragraphGap = settings.paragraphGap)
    }
    val texts = remember(layouts, headingSize, headingColor) {
        layouts.map {
            it.toAnnotatedString(
                headingSize = headingSize,
                headingColor = headingColor,
                frontMatterSize = (settings.fontSizeSp * 1.2f).sp,
            )
        }
    }
    // Ссылки на примечания (верхний индекс) меняют высоту строк, поэтому
    // разбивка должна измерять текст с теми же стилями, что и отрисовка.
    val measureTexts = remember(texts, parsed, layouts, settings.noteDisplay) {
        texts.mapIndexed { index, text ->
            text.withNoteLinkStyles(
                parsed.chapters.getOrNull(index),
                layouts.getOrNull(index),
                settings.noteDisplay,
            )
        }
    }
    val pageCache = remember { PageCache(AppDirs.cachePages) }
    val lineCache = remember(settings.fontSizeSp, settings.lineHeight, settings.font, settings.fontWeight, settings.align) {
        ChapterLineCache(parsed.chapters.size)
    }
    val turnRegistry = remember { SelectionRegistry() }
    val quietSelection = remember<BookPageActions> {
        BookPageActions(
            onNote = {},
            onQuote = { _, _ -> },
            onPhotoQuote = { _, _ -> },
            onBookmark = {},
            onCopy = {},
            onTranslate = {},
            onSelectionStart = { _, _ -> },
            onSelectionChange = {},
            onGlobalSelectionDrag = {},
            onGlobalSelectionDragEnd = {},
            onClearSelection = {},
            onImageOpen = {},
        )
    }
    val liveActions = BookPageActions(
        onNote = onNote,
        onQuote = onQuote,
        onPhotoQuote = onPhotoQuote,
        onBookmark = onBookmark,
        onCopy = onCopy,
        onTranslate = onTranslate,
        onSelectionStart = onSelectionStart,
        onSelectionChange = onSelectionChange,
        onGlobalSelectionDrag = onGlobalSelectionDrag,
        onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
        onClearSelection = onClearSelection,
        onImageOpen = onImageOpen,
    )

    var pages by remember { mutableStateOf<List<ReaderPage>>(emptyList()) }
    var spreadIndex by remember { mutableIntStateOf(0) }
    var paginating by remember { mutableStateOf(true) }
    var turning by remember { mutableStateOf(false) }
    var turnFrom by remember { mutableIntStateOf(0) }
    var turnTo by remember { mutableIntStateOf(0) }
    var turnDirection by remember { mutableIntStateOf(1) }
    var pendingSpread by remember { mutableStateOf<Int?>(null) }
    var turnJob by remember { mutableStateOf<Job?>(null) }
    val turn = remember { Animatable(1f) }

    DisposableEffect(Unit) {
        onDispose {
            turnJob?.cancel()
            currentOnLabel(null)
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize(),
    ) {
        val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.4f
        val localDensity = LocalDensity.current
        // Всю геометрию считаем в целых пикселях: ширина разбивки должна
        // совпадать с фактической шириной текста после округления раскладки.
        // Иначе при дробном размере разворота страница на 1 px уже
        // измеренной, строка переносится иначе, и последняя строка
        // обрезается снизу за полем.
        val outerMarginPx = with(localDensity) { BookOuterMargin.roundToPx() }
        val insetXPx = with(localDensity) { BookPageInsetX.roundToPx() }
        val insetTopPx = with(localDensity) { BookPageInsetTop.roundToPx() }
        val insetBottomPx = with(localDensity) { BookPageInsetBottom.roundToPx() }
        val maxSpreadWidthPx = with(localDensity) { BookMaxWidth.roundToPx() }
        val maxSpreadHeightPx = with(localDensity) { BookMaxHeight.roundToPx() }
        val limitWidthPx = minOf(
            maxSpreadWidthPx,
            (constraints.maxWidth - outerMarginPx * 2).coerceAtLeast(1),
        )
        val limitHeightPx = minOf(
            maxSpreadHeightPx,
            (constraints.maxHeight - outerMarginPx * 2).coerceAtLeast(1),
        )
        var spreadWidthPx = minOf(limitWidthPx, (limitHeightPx * BookAspect).roundToInt())
        var spreadHeightPx = (spreadWidthPx / BookAspect).roundToInt().coerceAtMost(limitHeightPx)
        // Ширина двух страниц чётная, чтобы левая и правая были одинаковыми
        // до пикселя и разбивка шла по одной и той же ширине.
        val pageWidthPx = ((spreadWidthPx - insetXPx * 2).coerceAtLeast(2)) / 2
        spreadWidthPx = pageWidthPx * 2 + insetXPx * 2
        spreadHeightPx = (spreadWidthPx / BookAspect).roundToInt().coerceAtMost(limitHeightPx)
        val pageHeightPx = (spreadHeightPx - insetTopPx - insetBottomPx).coerceAtLeast(1)
        val marginHPx = with(localDensity) { settings.pageMarginHorizontal.dp.roundToPx() }
        val marginVPx = with(localDensity) { settings.pageMarginVertical.dp.roundToPx() }
        val gutterPx = with(localDensity) { BookGutterExtra.roundToPx() }
        val footerPx = with(localDensity) { BookPageFooter.roundToPx() }
        val contentWidthPx = (pageWidthPx - marginHPx * 2 - gutterPx).coerceAtLeast(1)
        val contentHeightPx = (pageHeightPx - marginVPx * 2 - footerPx).coerceAtLeast(1)
        val spreadWidth = with(localDensity) { spreadWidthPx.toDp() }
        val spreadHeight = with(localDensity) { spreadHeightPx.toDp() }
        val pageWidth = with(localDensity) { pageWidthPx.toDp() }
        val pageHeight = with(localDensity) { pageHeightPx.toDp() }
        val contentWidth = with(localDensity) { contentWidthPx.toDp() }
        val contentHeight = with(localDensity) { contentHeightPx.toDp() }
        val insetXDp = with(localDensity) { insetXPx.toDp() }
        val insetTopDp = with(localDensity) { insetTopPx.toDp() }
        val pageAreaWidth = with(localDensity) { (pageWidthPx * 2).toDp() }
        val spreads = remember(pages) { buildBookSpreads(pages) }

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
            currentOnPageTurn()
            if (!turning) startTurnLoop()
        }

        // Пересобираем страницы под физический размер страниц книги.
        LaunchedEffect(contentWidthPx, contentHeightPx, texts, measureTexts, bodyStyle) {
            cancelTurn()
            paginating = true
            pages = emptyList()
            val anchorPosition = currentPosition
            val bookId = book.id
            val fingerprint = pageFingerprint(
                bookId = bookId,
                fileSize = bookFile.length(),
                fileModified = bookFile.lastModified(),
                settings = settings,
                width = contentWidthPx,
                height = contentHeightPx,
            )
            val cached = PageMemoryCache.get(fingerprint)
                ?: withContext(Dispatchers.IO) { pageCache.read(bookId, fingerprint) }
                    ?.map { it.toReaderPage(parsed, texts) }
                    ?.also { PageMemoryCache.put(fingerprint, it) }
            val result = if (cached != null) {
                cached
            } else {
                withContext(Dispatchers.Default) {
                    paginateBook(
                        chapters = parsed.chapters,
                        layouts = layouts,
                        chapterTexts = texts,
                        height = contentHeightPx,
                        lineCache = lineCache,
                        measureLines = { index, text ->
                            measureChapterLines(measureTexts.getOrNull(index) ?: text, measurer, contentWidthPx, bodyStyle)
                        },
                        anchor = anchorPosition.chapterIndex to
                            (layouts.getOrNull(anchorPosition.chapterIndex)
                                ?.paragraphStarts?.getOrNull(anchorPosition.paragraphIndex) ?: 0),
                        hyphenate = settings.hyphenation,
                        imageHeightPx = { image ->
                            val maxHeight = attachedImageMaxHeight(contentHeight)
                            with(localDensity) {
                                image.displaySizeDp(contentWidth, maxHeight).height.roundToPx()
                            }
                        },
                        imageSpacingPx = with(localDensity) { AttachedImageSpacing.roundToPx() },
                    )
                }.also { computed ->
                    PageMemoryCache.put(fingerprint, computed)
                    withContext(Dispatchers.IO) {
                        pageCache.write(bookId, fingerprint, computed.map { it.toCachedPage() })
                    }
                }
            }
            val anchorIndex = bookPageIndexAt(layouts, result, anchorPosition)
            spreadIndex = bookSpreadIndexForPage(anchorIndex).coerceIn(0, bookSpreadCount(result.size).coerceAtLeast(1) - 1)
            pages = result
            paginating = false
        }

        LaunchedEffect(jumpRequest, pages) {
            if (pages.isEmpty()) return@LaunchedEffect
            val targetPage = bookPageIndexAt(layouts, pages, jumpTarget)
            val targetSpread = bookSpreadIndexForPage(targetPage).coerceIn(0, bookSpreadCount(pages.size) - 1)
            cancelTurn()
            spreadIndex = targetSpread
        }

        LaunchedEffect(pages, spreadIndex, paginating) {
            if (paginating || pages.isEmpty()) {
                currentOnLabel(null)
                return@LaunchedEffect
            }
            val spread = spreads.getOrNull(spreadIndex) ?: return@LaunchedEffect
            currentOnLabel(spread.pageLabel(pages.size))
            spread.representativePage()?.let { currentOnPosition(chapterPagePosition(it, layouts)) }
        }

        LaunchedEffect(pages, layouts, spreads) {
            registerStep { delta -> step(delta) }
        }

        val bookmarkPages = remember(bookmarks, pages, layouts) {
            bookmarks.groupBy { bookmark -> bookPageIndexAt(layouts, pages, bookmark.position) }
        }
        val currentSpread = spreads.getOrNull(spreadIndex)
        val turningActive = turning && turnFrom in spreads.indices && turnTo in spreads.indices
        val fromSpread = spreads.getOrNull(turnFrom)
        val toSpread = spreads.getOrNull(turnTo)
        val forward = turnDirection > 0

        // Во время перелистывания под листом лежат страницы, которые должны
        // остаться после переворота; сам лист несёт лицевую и обратную сторону.
        val baseLeft: BookSpread? = when {
            !turningActive -> currentSpread
            forward -> fromSpread
            else -> toSpread
        }
        val baseRight: BookSpread? = when {
            !turningActive -> currentSpread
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
        val canGoBack = spreadIndex > 0
        val canGoForward = spreadIndex < spreads.lastIndex

        Box(
            Modifier
                .fillMaxSize()
                .then(if (deskBitmap == null) Modifier.bookDeskBackground(darkTheme) else Modifier),
        ) {
            if (deskBitmap != null) {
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
            }
            Canvas(Modifier.fillMaxSize()) {
                drawBookShadow(
                    center = Offset(size.width / 2f, size.height / 2f),
                    width = spreadWidth.toPx(),
                    height = spreadHeight.toPx(),
                )
            }

            Box(
                Modifier
                    .size(spreadWidth, spreadHeight)
                    .clipToBounds()
                    .align(Alignment.Center),
            ) {
                Canvas(Modifier.matchParentSize()) {
                    drawBookCover(
                        width = size.width,
                        height = size.height,
                        leather = leatherBitmap,
                    )
                    drawPageStack(
                        width = size.width,
                        height = size.height,
                        paperColor = paperColor,
                    )
                }

                val edgeZone = maxOf(settings.pageMarginHorizontal.dp + 38.dp, 76.dp)
                    .coerceAtMost(pageWidth * 0.26f)
                val edgeZonePx = with(localDensity) { edgeZone.toPx() }
                Box(
                    Modifier
                        .offset(x = insetXDp, y = insetTopDp)
                        .size(pageAreaWidth, pageHeight)
                        // Двойной щелчок по середине разворота, не по краям страниц,
                        // переключает оконный и полноэкранный режим.
                        .pointerInput(edgeZonePx) {
                            awaitPointerEventScope {
                                var tracking = false
                                var moved = false
                                var downPosition = Offset.Zero
                                var lastTapTime = 0L
                                var lastTapPosition = Offset.Zero
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val changes = event.changes
                                    if (changes.size != 1) {
                                        tracking = false
                                        continue
                                    }
                                    val change = changes[0]
                                    when (event.type) {
                                        PointerEventType.Press -> {
                                            if (event.button == PointerButton.Primary) {
                                                tracking = true
                                                moved = false
                                                downPosition = change.position
                                            } else {
                                                tracking = false
                                            }
                                        }
                                        PointerEventType.Move -> {
                                            if (tracking &&
                                                (change.position - downPosition).getDistance() >
                                                viewConfiguration.touchSlop
                                            ) {
                                                moved = true
                                            }
                                        }
                                        PointerEventType.Release -> {
                                            if (!tracking) continue
                                            tracking = false
                                            if (moved) {
                                                lastTapTime = 0L
                                                continue
                                            }
                                            val position = change.position
                                            if (position.x < edgeZonePx || position.x > size.width - edgeZonePx) {
                                                lastTapTime = 0L
                                                continue
                                            }
                                            val now = change.uptimeMillis
                                            val doubleTap = lastTapTime != 0L &&
                                                now - lastTapTime <= viewConfiguration.doubleTapTimeoutMillis &&
                                                (position - lastTapPosition).getDistance() <=
                                                with(localDensity) { 24.dp.toPx() }
                                            if (doubleTap) {
                                                lastTapTime = 0L
                                                currentOnToggleFullscreen()
                                            } else {
                                                lastTapTime = now
                                                lastTapPosition = position
                                            }
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    Row(Modifier.fillMaxSize()) {
                        BookPageFace(
                            page = baseLeft?.left,
                            pageIndex = baseLeft?.leftIndex,
                            pageBookmarks = baseLeft?.leftIndex?.let { bookmarkPages[it] }.orEmpty(),
                            isRightPage = false,
                            pageWidth = pageWidth,
                            pageHeight = pageHeight,
                            settings = settings,
                            book = book,
                            bookFile = bookFile,
                            layouts = layouts,
                            parsed = parsed,
                            bodyStyle = bodyStyle,
                            paperColor = paperColor,
                            selection = selection,
                            selectionRegistry = selectionRegistry,
                            searchQuery = searchQuery,
                            quotes = quotes,
                            ttsSegment = ttsSegment,
                            actions = liveActions,
                            onBookmarkRibbon = onBookmarkRibbon,
                            modifier = Modifier.width(pageWidth).fillMaxHeight(),
                        )
                        BookPageFace(
                            page = baseRight?.right,
                            pageIndex = baseRight?.rightIndex,
                            pageBookmarks = baseRight?.rightIndex?.let { bookmarkPages[it] }.orEmpty(),
                            isRightPage = true,
                            pageWidth = pageWidth,
                            pageHeight = pageHeight,
                            settings = settings,
                            book = book,
                            bookFile = bookFile,
                            layouts = layouts,
                            parsed = parsed,
                            bodyStyle = bodyStyle,
                            paperColor = paperColor,
                            selection = selection,
                            selectionRegistry = selectionRegistry,
                            searchQuery = searchQuery,
                            quotes = quotes,
                            ttsSegment = ttsSegment,
                            actions = liveActions,
                            onBookmarkRibbon = onBookmarkRibbon,
                            modifier = Modifier.width(pageWidth).fillMaxHeight(),
                        )
                    }

                    if (turningActive) {
                        // Тень от поднятого листа на страницах под ним.
                        Canvas(Modifier.fillMaxSize()) {
                            drawTurnShadow(
                                progress = turn.value,
                                forward = forward,
                                pageWidth = pageWidth.toPx(),
                                height = pageHeight.toPx(),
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
                                        val progress = turn.value
                                        rotationY = if (forward) -180f * progress else -180f + 180f * progress
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        cameraDistance = 96f * density
                                        translationY = -sin(PI.toFloat() * progress) * 5.dp.toPx()
                                    },
                            ) {
                                // Лицевая сторона листа (правая страница).
                                Box(
                                    Modifier.fillMaxSize().graphicsLayer {
                                        alpha = if (flipFaceShowsFront(turn.value, forward)) 1f else 0f
                                    },
                                ) {
                                    BookPageFace(
                                        page = frontPage,
                                        pageIndex = frontIndex,
                                        pageBookmarks = bookmarkPages[frontIndex].orEmpty(),
                                        isRightPage = true,
                                        pageWidth = pageWidth,
                                        pageHeight = pageHeight,
                                        settings = settings,
                                        book = book,
                                        bookFile = bookFile,
                                        layouts = layouts,
                                        parsed = parsed,
                                        bodyStyle = bodyStyle,
                                        paperColor = paperColor,
                                        selection = null,
                                        selectionRegistry = turnRegistry,
                                        searchQuery = searchQuery,
                                        quotes = quotes,
                                        ttsSegment = ttsSegment,
                                        actions = quietSelection,
                                        onBookmarkRibbon = {},
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                // Обратная сторона: кладём её как левую страницу и
                                // зеркалим, чтобы после поворота текст читался нормально.
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = if (!flipFaceShowsFront(turn.value, forward)) 1f else 0f
                                            scaleX = -1f
                                        },
                                ) {
                                    BookPageFace(
                                        page = backPage,
                                        pageIndex = backIndex,
                                        pageBookmarks = bookmarkPages[backIndex].orEmpty(),
                                        isRightPage = false,
                                        pageWidth = pageWidth,
                                        pageHeight = pageHeight,
                                        settings = settings,
                                        book = book,
                                        bookFile = bookFile,
                                        layouts = layouts,
                                        parsed = parsed,
                                        bodyStyle = bodyStyle,
                                        paperColor = paperColor,
                                        selection = null,
                                        selectionRegistry = turnRegistry,
                                        searchQuery = searchQuery,
                                        quotes = quotes,
                                        ttsSegment = ttsSegment,
                                        actions = quietSelection,
                                        onBookmarkRibbon = {},
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                // Блик и тень на изгибе листа.
                                Canvas(Modifier.fillMaxSize()) {
                                    drawLeafShading(
                                        progress = turn.value,
                                        width = size.width,
                                        height = size.height,
                                    )
                                }
                            }
                        }
                    }

                    // Корешок и тень в месте сгиба — поверх текста и листа.
                    Canvas(Modifier.fillMaxSize()) {
                        drawBookGutter(
                            width = size.width,
                            height = size.height,
                            darkTheme = darkTheme,
                        )
                    }

                    // Зоны у внешних краёв страниц: клик по всей высоте перелистывает.
                    if (canGoBack) {
                        Box(
                            Modifier
                                .align(Alignment.CenterStart)
                                .width(edgeZone)
                                .fillMaxHeight()
                                .pointerHoverIcon(PointerIcon.Hand)
                                .pointerInput(spreads, paginating) {
                                    detectTapGestures { step(-1) }
                                },
                        )
                    }
                    if (canGoForward) {
                        Box(
                            Modifier
                                .align(Alignment.CenterEnd)
                                .width(edgeZone)
                                .fillMaxHeight()
                                .pointerHoverIcon(PointerIcon.Hand)
                                .pointerInput(spreads, paginating) {
                                    detectTapGestures { step(1) }
                                },
                        )
                    }
                }
            }

            if (paginating || pages.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(Modifier.width(34.dp).height(34.dp))
                    Text(
                        "Разбиваем на страницы…",
                        color = Color(0xFFF1E3CE),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Страница книги
// ---------------------------------------------------------------------------------------------

private class BookPageActions(
    val onNote: (NoteLink) -> Unit,
    val onQuote: (BookPosition, String) -> Unit,
    val onPhotoQuote: (BookPosition, String) -> Unit,
    val onBookmark: (BookPosition) -> Unit,
    val onCopy: (String) -> Unit,
    val onTranslate: (String) -> Unit,
    val onSelectionStart: (BookPosition, BookPosition) -> Unit,
    val onSelectionChange: (ReaderSelection) -> Unit,
    val onGlobalSelectionDrag: (Offset) -> Unit,
    val onGlobalSelectionDragEnd: () -> Unit,
    val onClearSelection: () -> Unit,
    val onImageOpen: (ChapterImage) -> Unit,
)

@Composable
private fun BookPageFace(
    page: ReaderPage?,
    pageIndex: Int?,
    pageBookmarks: List<Bookmark>,
    isRightPage: Boolean,
    pageWidth: Dp,
    pageHeight: Dp,
    settings: ReaderSettings,
    book: Book,
    bookFile: File,
    layouts: List<ChapterLayout>,
    parsed: ParsedBook,
    bodyStyle: TextStyle,
    paperColor: Color,
    selection: ReaderSelection?,
    selectionRegistry: SelectionRegistry,
    searchQuery: String,
    quotes: List<Quote>,
    ttsSegment: TtsSegment?,
    actions: BookPageActions,
    onBookmarkRibbon: (Bookmark) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    // Отступы переводим в целые пиксели, чтобы фактическая ширина/высота
    // текста на странице точно совпадала с той, по которой шла разбивка.
    val marginHPx = with(density) { settings.pageMarginHorizontal.dp.roundToPx() }
    val marginVPx = with(density) { settings.pageMarginVertical.dp.roundToPx() }
    val gutterPx = with(density) { BookGutterExtra.roundToPx() }
    val footerPx = with(density) { BookPageFooter.roundToPx() }
    val innerPaddingPx = marginHPx + gutterPx
    val startPaddingPx = if (isRightPage) innerPaddingPx else marginHPx
    val endPaddingPx = if (isRightPage) marginHPx else innerPaddingPx
    val startPadding = with(density) { startPaddingPx.toDp() }
    val endPadding = with(density) { endPaddingPx.toDp() }
    val topPadding = with(density) { marginVPx.toDp() }
    val bottomPadding = with(density) { (marginVPx + footerPx).toDp() }
    val marginH = with(density) { marginHPx.toDp() }
    val innerPadding = with(density) { innerPaddingPx.toDp() }
    val shape = if (isRightPage) {
        RoundedCornerShape(topStart = 0.dp, topEnd = 5.dp, bottomEnd = 5.dp, bottomStart = 0.dp)
    } else {
        RoundedCornerShape(topStart = 5.dp, topEnd = 0.dp, bottomEnd = 0.dp, bottomStart = 5.dp)
    }
    val textureColor = MaterialTheme.colorScheme.onBackground
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.4f

    Box(modifier) {
        if (page == null) {
            // Пустая сторона у начала или конца книги — форзац, а не просто
            // чистый лист: он отделяет страницы от переплёта.
            BookEndpaper(
                isRightPage = isRightPage,
                modifier = Modifier.matchParentSize().clip(shape),
            )
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(shape)
                    .background(paperColor)
                    .paperTexture(settings.texture, textureColor)
                    .bookPageLighting(isRightPage = isRightPage, darkTheme = darkTheme),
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
                PageLeaf(
                    page = page,
                    pagePosition = chapterPagePosition(page, layouts),
                    book = book,
                    bookFile = bookFile,
                    layouts = layouts,
                    parsed = parsed,
                    settings = settings,
                    bodyStyle = bodyStyle,
                    selection = selection,
                    selectionRegistry = selectionRegistry,
                    searchQuery = searchQuery,
                    quotes = quotes,
                    ttsSegment = ttsSegment,
                    onSelectionStart = actions.onSelectionStart,
                    onSelectionChange = actions.onSelectionChange,
                    onGlobalSelectionDrag = actions.onGlobalSelectionDrag,
                    onGlobalSelectionDragEnd = actions.onGlobalSelectionDragEnd,
                    onClearSelection = actions.onClearSelection,
                    onImageOpen = actions.onImageOpen,
                    onNote = actions.onNote,
                    onQuote = actions.onQuote,
                    onPhotoQuote = actions.onPhotoQuote,
                    onBookmark = actions.onBookmark,
                    onCopy = actions.onCopy,
                    onTranslate = actions.onTranslate,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            pageIndex?.let { index ->
                Text(
                    text = "${index + 1}",
                    modifier = Modifier
                        .align(if (isRightPage) Alignment.BottomEnd else Alignment.BottomStart)
                        .padding(
                            start = if (isRightPage) 0.dp else marginH,
                            end = if (isRightPage) marginH else 0.dp,
                            bottom = 12.dp,
                        ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f),
                )
            }
        }

        // Ленты закладок: привязаны к странице, поэтому на перелистываемом
        // листе они поворачиваются вместе с бумагой.
        if (page != null && pageIndex != null && pageBookmarks.isNotEmpty()) {
            val ribbonLength = pageHeight * 0.44f
            val count = pageBookmarks.size
            pageBookmarks.forEachIndexed { index, bookmark ->
                val baseCenter = if (isRightPage) innerPadding / 2 else pageWidth - innerPadding / 2
                val spread = 9.dp * (index - (count - 1) / 2f)
                // Ленты остаются в поле у корешка и не залезают на текст.
                val minCenter = if (isRightPage) 9.dp else pageWidth - innerPadding + 9.dp
                val maxCenter = if (isRightPage) innerPadding - 9.dp else pageWidth - 9.dp
                val center = (baseCenter + spread).coerceIn(minCenter, maxCenter)
                BookmarkRibbon(
                    bookmark = bookmark,
                    centerX = center,
                    length = ribbonLength,
                    onClick = { onBookmarkRibbon(bookmark) },
                    modifier = Modifier,
                )
            }
        }
    }
}

/** Форзац: тёмная мраморная бумага с тонкой золотой рамкой. */
@Composable
private fun BookEndpaper(isRightPage: Boolean, modifier: Modifier = Modifier) {
    val shape = if (isRightPage) {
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
        // Струящаяся мраморная текстура форзаца.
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
        // Мягкий блик и тень у корешка.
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
        // Тонкая тиснёная рамка с уголками.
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
        // Небольшой ромб в центре, как книжный экслибрис.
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
// Лента закладки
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
            .pointerHoverIcon(PointerIcon.Hand)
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
            // Мягкая тень под лентой.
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
            // Продольный блик и тонкие края.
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
            // Верхний край уходит под обложку.
            drawRect(Color.Black.copy(alpha = 0.22f), Offset(left, 0f), Size(w, 3.dp.toPx()))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Рисование книги
// ---------------------------------------------------------------------------------------------

private fun Modifier.bookDeskBackground(darkTheme: Boolean): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val top = if (darkTheme) Color(0xFF1B120D) else Color(0xFF36241A)
    val bottom = if (darkTheme) Color(0xFF090605) else Color(0xFF140C08)
    val grain = buildDeskGrain(w, h, density, darkTheme)
    val seams = buildDeskSeams(h, density)
    onDrawBehind {
        drawRect(Brush.verticalGradient(listOf(top, bottom), startY = 0f, endY = h))
        // Тёплое пятно света над столом.
        drawRect(
            Brush.radialGradient(
                colors = listOf(Color(0x38C18A55), Color(0x10A06A3B), Color.Transparent),
                center = Offset(w * 0.47f, h * 0.40f),
                radius = max(w, h) * 0.64f,
            ),
        )
        seams.forEach { seam ->
            drawLine(seam.color, Offset(0f, seam.y), Offset(w, seam.y), seam.width)
        }
        grain.forEach { stroke -> drawPath(stroke.path, stroke.color, style = Stroke(stroke.width)) }
        // Виньетка по краям, чтобы взгляд оставался на книге.
        drawRect(
            Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.55f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = 0.58f),
                ),
                center = Offset(w / 2f, h / 2f),
                radius = max(w, h) * 0.82f,
            ),
        )
    }
}

private data class DeskStroke(val path: Path, val color: Color, val width: Float)
private data class DeskSeam(val y: Float, val color: Color, val width: Float)

private fun buildDeskGrain(w: Float, h: Float, density: Float, darkTheme: Boolean): List<DeskStroke> {
    val random = BookRandom(0x51A7)
    val result = ArrayList<DeskStroke>(76)
    val dark = if (darkTheme) 0.055f else 0.07f
    val light = if (darkTheme) 0.018f else 0.028f
    repeat(72) {
        val baseY = random.next() * h
        val amplitude = (2f + random.next() * 11f) * density
        val frequency = 1.6f + random.next() * 2.4f
        val phase = random.next() * 6.2831855f
        val path = Path()
        val steps = 18
        val left = -30f * density
        val right = w + 30f * density
        for (step in 0..steps) {
            val fraction = step / steps.toFloat()
            val x = left + (right - left) * fraction
            val wave = sin(fraction * frequency * 2f * PI.toFloat() + phase) * amplitude +
                sin(fraction * 5.1f * PI.toFloat() + phase * 0.7f) * amplitude * 0.24f
            val y = baseY + wave
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val isLight = random.next() > 0.44f
        val color = if (isLight) {
            Color(0xFFB98251).copy(alpha = light * (0.6f + random.next()))
        } else {
            Color(0xFF050302).copy(alpha = dark * (0.55f + random.next()))
        }
        result += DeskStroke(path, color, (0.55f + random.next() * 1.45f) * density)
    }
    // Несколько длинных волокон, почти незаметных на общем фоне.
    repeat(7) {
        val y = random.next() * h
        val path = Path().apply {
            moveTo(-20f * density, y)
            val x1 = w * (0.24f + random.next() * 0.18f)
            val x2 = w * (0.58f + random.next() * 0.20f)
            val end = w + 20f * density
            cubicTo(
                x1, y + (random.next() - 0.5f) * 18f * density,
                x2, y + (random.next() - 0.5f) * 18f * density,
                end, y + (random.next() - 0.5f) * 10f * density,
            )
        }
        result += DeskStroke(
            path,
            Color(0xFFB97C49).copy(alpha = if (darkTheme) 0.022f else 0.032f),
            (0.7f + random.next() * 0.8f) * density,
        )
    }
    return result
}

private fun buildDeskSeams(h: Float, density: Float): List<DeskSeam> =
    listOf(0.17f, 0.40f, 0.64f, 0.86f).mapIndexed { index, fraction ->
        DeskSeam(
            y = h * fraction + (index - 1) * 3f * density,
            color = Color.Black.copy(alpha = 0.26f),
            width = 2.2f * density,
        )
    } + listOf(0.17f, 0.40f, 0.64f, 0.86f).mapIndexed { index, fraction ->
        DeskSeam(
            y = h * fraction + (index - 1) * 3f * density + 2.4f * density,
            color = Color(0xFF9A693E).copy(alpha = 0.07f),
            width = 1f * density,
        )
    }

private fun DrawScope.drawDeskPhotoLighting(
    width: Float,
    height: Float,
    darkTheme: Boolean,
) {
    // Единый тёплый тон, чтобы сгенерированный стол не спорил с темой.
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
    // Плотная тень прямо под книгой.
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
            // Приглушаем текстуру и уводим её в тёплую тень, как у старого переплёта.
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
    // Тёплый блик на верхней кромке переплёта.
    drawRoundRect(
        color = Color.White.copy(alpha = 0.08f),
        topLeft = Offset(2.dp.toPx(), top + 1.dp.toPx()),
        size = Size(width - 4.dp.toPx(), bottom - top - 2.dp.toPx()),
        cornerRadius = CornerRadius(radius - 1.dp.toPx()),
        style = Stroke(width = 1.dp.toPx()),
    )
    // Тиснёная рамка и золотой кант.
    val inset = 9.dp.toPx()
    val frameTop = top + inset
    val frameHeight = bottom - top - inset * 2f
    drawRoundRect(
        color = Color(0xFF090503).copy(alpha = 0.65f),
        topLeft = Offset(inset, frameTop),
        size = Size(width - inset * 2f, frameHeight),
        cornerRadius = CornerRadius(radius - 6.dp.toPx()),
        style = Stroke(width = 2.4.dp.toPx()),
    )
    drawRoundRect(
        color = Color(0xFFCBA65F).copy(alpha = 0.30f),
        topLeft = Offset(inset + 2.2.dp.toPx(), frameTop + 2.2.dp.toPx()),
        size = Size(width - (inset + 2.2.dp.toPx()) * 2f, frameHeight - 4.4.dp.toPx()),
        cornerRadius = CornerRadius(radius - 8.dp.toPx()),
        style = Stroke(width = 1.2.dp.toPx()),
    )
    // Тонкая линия по центру корешка.
    drawLine(
        Color.Black.copy(alpha = 0.33f),
        Offset(width / 2f, top + 2.dp.toPx()),
        Offset(width / 2f, bottom - 2.dp.toPx()),
        strokeWidth = 2.dp.toPx(),
    )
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
    val layers = 9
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
    // Тонкие линии между листами стопки.
    for (layer in 1..layers) {
        val y = pageBottom + layer * 1.dp.toPx()
        drawLine(
            Color.Black.copy(alpha = 0.14f),
            Offset(left - BookStackSides.toPx(), y),
            Offset(right + BookStackSides.toPx(), y),
            strokeWidth = 0.6.dp.toPx(),
        )
    }
    // Каптал у корешка: маленькая тканевая перекладина сверху и снизу.
    val headbandWidth = 52.dp.toPx()
    val headbandLeft = width / 2f - headbandWidth / 2f
    val stripe = 3.dp.toPx()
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

private fun Modifier.bookPageLighting(isRightPage: Boolean, darkTheme: Boolean): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val grain = buildPageGrain(w, h, density, darkTheme)
    onDrawBehind {
        // Мягкий верхний свет.
        drawRect(
            Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = if (darkTheme) 0.035f else 0.10f), Color.Transparent),
                center = Offset(w * 0.28f, h * 0.05f),
                radius = max(w, h) * 0.82f,
            ),
        )
        grain.forEach { stroke -> drawPath(stroke.path, stroke.color, style = Stroke(stroke.width)) }
        // Верхний и нижний края стопки слегка затенены.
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
        // Затенение у внешнего края страницы.
        if (isRightPage) {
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
    // Тень уходит в корешок с обеих сторон.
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
    // Вертикальная щель между страницами и блик на сгибе.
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
    // Лёгкое затемнение под верхним краем и у нижней кромки.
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

private fun DrawScope.drawTurnShadow(
    progress: Float,
    forward: Boolean,
    pageWidth: Float,
    height: Float,
) {
    // Тень падает только на ту половину, где сейчас находится лист. После
    // прохождения середины открытая страница уже не получает движущейся тени,
    // иначе кажется, будто по ней идёт вторая часть анимации.
    val strength = kotlin.math.abs(sin(2f * PI.toFloat() * progress))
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

private fun DrawScope.drawLeafShading(
    progress: Float,
    width: Float,
    height: Float,
) {
    // Приближение листа к ребру делает его темнее: свет скользит по бумаге.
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
    // Тонкая тёмная кромка листа, когда он поднят.
    drawLine(
        Color.Black.copy(alpha = 0.20f * edge),
        Offset(width - 1.dp.toPx(), 0f),
        Offset(width - 1.dp.toPx(), height),
        strokeWidth = 1.5.dp.toPx(),
    )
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
