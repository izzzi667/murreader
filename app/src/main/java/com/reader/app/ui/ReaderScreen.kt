package com.reader.app.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.BookFormat
import com.reader.app.data.BookPosition
import com.reader.app.data.NoteDisplay
import com.reader.app.data.PageTurn
import com.reader.app.data.ProgressDisplay
import com.reader.app.data.ProgressFeature
import com.reader.app.data.ReadingStatsRepository
import com.reader.app.data.Quote
import com.reader.app.data.QuoteColor
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderFontWeight
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsSegment
import com.reader.app.data.ReadingMode
import com.reader.app.parser.BookNotes
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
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
internal data class ReaderAssets(val bookId: String, val file: File, val format: BookFormat)

private fun flatten(book: ParsedBook): Pair<List<ReaderItem>, List<IntRange>> {
    val items = mutableListOf<ReaderItem>()
    val ranges = mutableListOf<IntRange>()
    book.chapters.forEachIndexed { chapterIndex, chapter ->
        val start = items.size
        val chapterTitle = chapter.title
        if (!chapterTitle.isNullOrBlank()) {
            items += ReaderItem(chapterTitle, ItemKind.Heading, chapterIndex, TITLE_PARAGRAPH_INDEX)
        }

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
internal fun BookPosition.pageIndex(pages: List<ReaderPage>, layouts: List<ChapterLayout>): Int {
    val offset = layouts.getOrNull(chapterIndex)?.paragraphStarts?.getOrNull(paragraphIndex) ?: 0
    return pageAt(pages, chapterIndex, offset)
}

/** Страница, в которую попадает смещение [offset] текста главы [chapterIndex]. */
internal fun pageAt(pages: List<ReaderPage>, chapterIndex: Int, offset: Int): Int {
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

/** Короткое превью: без переводов строк и лишних пробелов. */
private fun previewText(text: String, limit: Int = 140): String =
    text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .take(limit)

/** Имя закладки по умолчанию: глава, а если её нет — короткий фрагмент текста. */
internal fun bookmarkDefaultName(
    chapterTitle: String?,
    text: String,
    limit: Int = 60,
): String {
    val title = chapterTitle?.trim().orEmpty()
    if (title.isNotEmpty()) return title
    val normalized = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
    if (normalized.isEmpty()) return ""
    return if (normalized.length <= limit) {
        normalized
    } else {
        normalized.take(limit).trimEnd() + "…"
    }
}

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
internal fun CoroutineScope.openNote(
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

/** Высота текста после переноса строк и оформления сносок, без ограничения по высоте. */
internal fun measurePageHeight(
    page: ReaderPage,
    parsed: ParsedBook,
    layouts: List<ChapterLayout>,
    settings: ReaderSettings,
    measurer: TextMeasurer,
    width: Int,
    style: TextStyle,
): Int {
    val chapter = parsed.chapters.getOrNull(page.chapterIndex)
    val text = page.displayContent.withLinks(
        pageLinks(page, layouts, chapter),
        Color.Unspecified,
        settings.noteDisplay == NoteDisplay.Superscript,
    )
    return measurer.measure(
        text = text,
        style = style,
        constraints = Constraints(maxWidth = width),
        skipCache = true,
    ).size.height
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
internal fun SystemBarsVisible(visible: Boolean) {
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

/** Комфортная ширина строки на планшете: одна колонка или разворот из двух. */
private val MaxReadingWidth = 640.dp

/** Интервал опроса позиции в ускоренной синхронизации. */
private const val FAST_SYNC_POLL_MS = 2_500L

/** Текущее время для строки состояния, обновляется раз в минуту. */
@Composable
internal fun rememberClock(): String {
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
    val driveSettings by viewModel.driveSettings.collectAsStateWithLifecycle()
    val driveStatus by viewModel.driveStatus.collectAsStateWithLifecycle()
    var showSync by remember { mutableStateOf(false) }
    var translationRequest by remember { mutableStateOf<String?>(null) }
    var viewedImage by remember(bookId) { mutableStateOf<ChapterImage?>(null) }
    val context = LocalContext.current
    val cornerInset = rememberRoundedCornerInsets().bottomHorizontal
    // Озвучка живёт в общем плеере: переживает уход в фон и смену экрана.
    val ttsController = remember { TtsPlayback.controller(app) }
    val globalTtsState by ttsController.state.collectAsStateWithLifecycle()
    // Открытие другой книги закрывает плеер озвучки предыдущей.
    LaunchedEffect(bookId, globalTtsState.active, globalTtsState.bookId) {
        if (globalTtsState.active &&
            globalTtsState.bookId.isNotBlank() &&
            globalTtsState.bookId != bookId
        ) {
            ttsController.stop()
        }
    }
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

    // Учёт времени чтения: сессия живёт, пока экран читалки активен (STARTED..STOPPED).
    val statsRepository = remember { ReadingStatsRepository.get(app) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val trackedBook = state.book
    DisposableEffect(trackedBook?.id, lifecycleOwner) {
        val book = trackedBook
        if (book == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> statsRepository.beginReading(book)
                    Lifecycle.Event.ON_RESUME -> statsRepository.resumeReading(book.id)
                    Lifecycle.Event.ON_PAUSE -> statsRepository.pauseReading(book.id)
                    Lifecycle.Event.ON_STOP -> statsRepository.endReading(book.id)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                statsRepository.beginReading(book)
            }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                statsRepository.endReading(book.id)
            }
        }
    }

    // Ускоренная синхронизация позиции: опрашиваем серверы, только пока читалка
    // на экране и приложение не свёрнуто.
    LaunchedEffect(settings.fastSyncEnabled, state.book?.id, lifecycleOwner) {
        if (!settings.fastSyncEnabled) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                viewModel.fastSyncTick()
                delay(FAST_SYNC_POLL_MS)
            }
        }
    }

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
    val book = state.book
    val file = state.bookFile
    val assets = remember(book, file) {
        if (book != null && file != null) ReaderAssets(book.id, file, book.format) else null
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Фон и текстура привязаны ко всему окну, включая вырез и системные панели.
            .paperTexture(settings.texture, MaterialTheme.colorScheme.onBackground),
    ) {
        // Для области чтения важна стабильная геометрия: системные панели
        // скрываются в полноэкранном режиме, а при показе верхней/нижней панели
        // накладываются поверх текста. Поэтому постоянный отступ берём только
        // по вырезу камеры; системные панели учитывают сами оверлеи.
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    // В книжном и RSVP-режиме фон должен заходить в вырез, поэтому
                    // отступ по вырезу применяет сам экран только к содержимому и панелям.
                    if (settings.mode == ReadingMode.Book || settings.mode == ReadingMode.Rsvp) {
                        Modifier
                    } else {
                        Modifier.windowInsetsPadding(WindowInsets.displayCutout)
                    },
                ),
        ) {
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        error != null -> ErrorView(error, onBack)

        parsed != null -> {
            val title = state.book?.title ?: parsed.title
            Box(
                Modifier
                    .fillMaxSize()
                    .pinchToZoom { factor ->
                        if (settings.mode == ReadingMode.Rsvp) {
                            val newSize = (settings.rsvpFontSizeSp * factor).coerceIn(16f, 72f)
                            viewModel.setRsvpFontSize(newSize)
                        } else {
                            val newSize = (settings.fontSizeSp * factor).coerceIn(10f, 40f)
                            viewModel.setFontSize(newSize)
                        }
                    },
            ) {
                when (settings.mode) {
                    ReadingMode.Pages -> PagedReader(
                        title,
                        parsed,
                        settings,
                        state,
                        assets,
                        viewModel,
                        ttsController,
                        onBack,
                        onSync = { showSync = true },
                        onTranslate = { translationRequest = it },
                        bookId = bookId,
                        imageViewerOpen = viewedImage != null,
                        onImageLongPress = { viewedImage = it },
                        cornerInset = cornerInset,
                    )
                    ReadingMode.Book -> BookReader(
                        title,
                        parsed,
                        settings,
                        state,
                        assets,
                        viewModel,
                        ttsController,
                        onBack,
                        onSync = { showSync = true },
                        onTranslate = { translationRequest = it },
                        bookId = bookId,
                        imageViewerOpen = viewedImage != null,
                        onImageLongPress = { viewedImage = it },
                        cornerInset = cornerInset,
                    )
                    ReadingMode.Scroll -> ScrolledReader(
                        title,
                        parsed,
                        settings,
                        state,
                        assets,
                        viewModel,
                        ttsController,
                        onBack,
                        onSync = { showSync = true },
                        onTranslate = { translationRequest = it },
                        bookId = bookId,
                        imageViewerOpen = viewedImage != null,
                        onImageLongPress = { viewedImage = it },
                        cornerInset = cornerInset,
                    )
                    ReadingMode.Rsvp -> RsvpReader(
                        title = title,
                        parsed = parsed,
                        settings = settings,
                        state = state,
                        viewModel = viewModel,
                        ttsController = ttsController,
                        onBack = onBack,
                        bookId = bookId,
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
                UnifiedSyncDialog(
                    kosync = kosyncSettings,
                    drive = driveSettings,
                    driveStatus = driveStatus,
                    fastSyncEnabled = settings.fastSyncEnabled,
                    kosyncSyncing = state.syncing,
                    kosyncMessage = state.syncMessage,
                    onToggleKosync = viewModel::setKosyncEnabled,
                    onToggleFastSync = viewModel::setFastSyncEnabled,
                    onSyncKosync = viewModel::syncNow,
                    onSyncDrive = viewModel::syncDrive,
                    onDismiss = {
                        showSync = false
                        viewModel.dismissSyncMessage()
                    },
                )
            }
            translationRequest?.let { selected ->
                TranslationSheet(
                    text = selected,
                    settings = settings,
                    onTargetChange = viewModel::setTranslationTarget,
                    onDismiss = { translationRequest = null },
                )
            }
        }
    }
        }
        val image = viewedImage
        if (parsed != null && error == null && image != null && assets != null) {
            ReaderImageViewer(
                bookId = assets.bookId,
                file = assets.file,
                format = assets.format,
                image = image,
                onDismiss = { viewedImage = null },
            )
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
        Text("⚠️", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.reader_error_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onBack) { Text(stringResource(R.string.opds_back)) }
    }
}

@Composable
private fun SubheadingText(
    text: String,
    fontFamily: FontFamily,
    color: Color,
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
                .background(color.copy(alpha = 0.8f), RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = fontFamily),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Start,
            color = color,
        )
    }
}

@Composable
private fun ChapterHeading(
    chapterIndex: Int,
    title: String,
    fontFamily: FontFamily,
    color: Color,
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
                    .background(color),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.chapter_number, chapterIndex + 1).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = color,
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
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(
            color = color.copy(alpha = 0.35f),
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
    ttsController: TtsController,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onTranslate: (String) -> Unit,
    bookId: String,
    imageViewerOpen: Boolean,
    onImageLongPress: (ChapterImage) -> Unit,
    cornerInset: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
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
    val headingColor = if (settings.theme == ReaderTheme.Cocoa) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.primary
    }
    val bookmarkTint = MaterialTheme.colorScheme.tertiary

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
    var pendingBookmark by remember { mutableStateOf<Pair<BookPosition, String>?>(null) }
    val clock = rememberClock()
    val noteNotFound = stringResource(R.string.note_not_found)

    // Выделение хранится в книжных координатах: так цитата может занимать
    // несколько абзацев и страниц, а не только один текстовый блок.
    var selection by remember { mutableStateOf<ReaderSelection?>(null) }
    var selectionAnchor by remember { mutableStateOf<BookPosition?>(null) }
    var selectionBaseEnd by remember { mutableStateOf<BookPosition?>(null) }
    val selectionRegistry = remember { SelectionRegistry() }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var quoteMenu by remember { mutableStateOf<Quote?>(null) }
    var editingQuote by remember { mutableStateOf<Quote?>(null) }
    var deletingQuote by remember { mutableStateOf<Quote?>(null) }
    var autoScrollJob by remember { mutableStateOf<Job?>(null) }
    var autoScrollRoot by remember { mutableStateOf<Offset?>(null) }
    var autoScrollMode by remember { mutableStateOf(0) }
    val density = LocalDensity.current

    val currentItem by remember(items) {
        derivedStateOf { items.getOrNull(listState.firstVisibleItemIndex) }
    }
    val currentPosition = currentItem?.let { BookPosition(it.chapterIndex, it.paragraphIndex) }
    LaunchedEffect(ttsState.segment, items, ttsState.bookId) {
        val seg = ttsState.segment ?: return@LaunchedEffect
        if (ttsState.bookId != bookId) return@LaunchedEffect
        if (items.isEmpty()) return@LaunchedEffect
        val target = BookPosition(seg.chapterIndex, seg.paragraphIndex).itemIndex(items)
        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == target }
        if (!visible) listState.animateScrollToItem(target)
    }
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

    fun addBookmarkAtCurrentPosition() {
        val position = currentPosition ?: return
        val preview = currentItem?.let { item ->
            val chapterTitle = parsed.chapters.getOrNull(item.chapterIndex)?.title
            bookmarkDefaultName(
                chapterTitle,
                item.image?.alt ?: item.text,
            )
        }.orEmpty()
        pendingBookmark = position to preview
    }

    val selectedText = remember(selection, parsed) {
        selection?.let { parsed.selectionText(it) }.orEmpty()
    }

    fun clearSelection() {
        selection = null
        selectionAnchor = null
        selectionBaseEnd = null
        autoScrollJob?.cancel()
        autoScrollJob = null
        autoScrollRoot = null
        autoScrollMode = 0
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

    fun applyDrag(root: Offset, mode: Int) {
        when (mode) {
            1 -> updateSelectionFromRoot(root, false)
            2 -> updateSelectionFromRoot(root, true)
            3 -> updateFreeSelection(root)
        }
    }

    fun stopAutoScroll() {
        autoScrollJob?.cancel()
        autoScrollJob = null
        autoScrollRoot = null
        autoScrollMode = 0
    }

    fun scheduleAutoScroll(root: Offset, mode: Int) {
        autoScrollRoot = root
        autoScrollMode = mode
        val local = root - overlayOrigin
        val edge = with(density) { 40.dp.toPx() }
        val direction = when {
            local.y > overlaySize.height - edge -> 1
            local.y < edge -> -1
            else -> 0
        }
        if (direction == 0) {
            autoScrollJob?.cancel()
            autoScrollJob = null
            return
        }
        if (autoScrollJob != null) return
        autoScrollJob = scope.launch {
            try {
                while (isActive) {
                    val point = autoScrollRoot ?: break
                    val localPoint = point - overlayOrigin
                    val dir = when {
                        localPoint.y > overlaySize.height - edge -> 1
                        localPoint.y < edge -> -1
                        else -> 0
                    }
                    if (dir == 0) break
                    val consumed = listState.scrollBy(dir * 24f)
                    if (consumed == 0f) break
                    delay(16)
                    val current = autoScrollRoot ?: break
                    applyDrag(current, autoScrollMode)
                }
            } finally {
                autoScrollJob = null
            }
        }
    }

    fun dragHandle(root: Offset, isEnd: Boolean) {
        val mode = if (isEnd) 2 else 1
        applyDrag(root, mode)
        scheduleAutoScroll(root, mode)
    }

    fun stopHandleDrag() {
        stopAutoScroll()
    }

    fun freeDrag(root: Offset) {
        applyDrag(root, 3)
        scheduleAutoScroll(root, 3)
    }

    fun freeDragEnd() {
        stopAutoScroll()
    }

    fun jumpTo(position: BookPosition) {
        clearSelection()
        scope.launch { listState.scrollToItem(position.itemIndex(items)) }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            // Автопрокрутка при протяжке выделения не должна его сбрасывать,
            // даже если она только что дошла до края списка.
            if (scrolling && autoScrollJob == null && autoScrollRoot == null) clearSelection()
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
        items.getOrNull(target)?.let {
            viewModel.acknowledgeRemotePosition(BookPosition(it.chapterIndex, it.paragraphIndex))
        }
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { index ->
            val item = items.getOrNull(index) ?: return@collectLatest
            val position = BookPosition(item.chapterIndex, item.paragraphIndex)
            val percent = (index + 1).toFloat() / items.size
            anchor = position
            viewModel.trackPosition(position, percent)
            delay(if (settings.fastSyncEnabled) 250 else 700)
            viewModel.savePosition(position, percent)
        }
    }

    // Переход к позиции с сервера после выбора в конфликте.
    LaunchedEffect(state.jumpTarget, items) {
        val target = state.jumpTarget ?: return@LaunchedEffect
        if (items.isEmpty()) return@LaunchedEffect
        anchor = target
        clearSelection()
        val targetIndex = target.itemIndex(items)
        listState.scrollToItem(targetIndex)
        items.getOrNull(targetIndex)?.let {
            viewModel.acknowledgeRemotePosition(BookPosition(it.chapterIndex, it.paragraphIndex))
        }
        viewModel.jumpHandled()
    }

    fun saveAndBack() {
        val index = listState.firstVisibleItemIndex
        items.getOrNull(index)?.let {
            viewModel.savePosition(BookPosition(it.chapterIndex, it.paragraphIndex), (index + 1).toFloat() / items.size)
        }
        onBack()
    }
    BackHandler(enabled = !imageViewerOpen, onBack = ::saveAndBack)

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

    SystemBarsVisible(chromeVisible && !imageViewerOpen)

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                overlayOrigin = it.positionInRoot()
                overlaySize = it.size
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        // Долгое нажатие выделяет текст, а не считается тапом.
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
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val horizontalMargin = maxOf(
                        settings.pageMarginHorizontal.dp,
                        ((maxWidth - MaxReadingWidth) / 2).coerceAtLeast(0.dp),
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = horizontalMargin,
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
                            ItemKind.Paragraph, ItemKind.Heading, ItemKind.Subheading -> {
                                val textBinding = remember(
                                    index,
                                    item.chapterIndex,
                                    item.paragraphIndex,
                                    item.text,
                                    selectionRegistry,
                                ) {
                                    ReaderTextSelectionBinding(
                                        registry = selectionRegistry,
                                        key = "scroll:$index",
                                        rangeStart = BookPosition(item.chapterIndex, item.paragraphIndex, 0),
                                        rangeEnd = BookPosition(item.chapterIndex, item.paragraphIndex, item.text.length),
                                        toPosition = { offset ->
                                            BookPosition(item.chapterIndex, item.paragraphIndex, offset)
                                        },
                                        toLocalOffset = { position ->
                                            if (position.chapterIndex == item.chapterIndex &&
                                                position.paragraphIndex == item.paragraphIndex
                                            ) {
                                                position.offset
                                            } else {
                                                null
                                            }
                                        },
                                    )
                                }
                                val chapter = parsed.chapters.getOrNull(item.chapterIndex)
                                val paragraphStyle = when {
                                    chapter?.frontMatterParagraphs?.contains(item.paragraphIndex) == true -> textStyle.copy(
                                        fontSize = (settings.fontSizeSp * 1.2f).sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    item.kind == ItemKind.Heading -> textStyle.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        fontSize = (settings.fontSizeSp * 1.35f).sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    item.kind == ItemKind.Subheading -> textStyle.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = headingColor,
                                        fontSize = (settings.fontSizeSp * 1.2f).sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    else -> textStyle
                                }
                                val ttsHighlight = remember(ttsState.segment, ttsState.bookId, item.chapterIndex, item.paragraphIndex, item.text) {
                                    val seg = ttsState.segment ?: return@remember null
                                    if (ttsState.bookId != bookId || seg.isNote) return@remember null
                                    if (seg.chapterIndex == item.chapterIndex && seg.paragraphIndex == item.paragraphIndex) {
                                        val from = seg.startOffset.coerceIn(0, item.text.length)
                                        val to = seg.endOffset.coerceIn(from, item.text.length)
                                        if (from < to) from until to else null
                                    } else {
                                        null
                                    }
                                }
                                SelectableReaderText(
                                    text = chapter?.annotatedParagraph(item.paragraphIndex, item.text)
                                        ?: AnnotatedString(item.text),
                                    style = paragraphStyle,
                                    modifier = Modifier
                                        .then(bookmarkModifier)
                                        .padding(
                                            vertical = (settings.fontSizeSp * settings.lineHeight *
                                                settings.paragraphGap / 2).dp,
                                        )
                                        .fillMaxWidth(),
                                    searchQuery = searchState.query,
                                    selection = selection?.localRange(
                                        item.chapterIndex,
                                        item.paragraphIndex,
                                        item.text.length,
                                    ),
                                    linkRanges = item.noteLinks.map { it.range to it },
                                    noteSuperscript = settings.noteDisplay == NoteDisplay.Superscript,
                                    quoteHighlights = remember(
                                        quotes,
                                        item.chapterIndex,
                                        item.paragraphIndex,
                                        item.text,
                                    ) {
                                        quotes.mapNotNull { quote ->
                                            quote.rangeInParagraph(
                                                item.chapterIndex,
                                                item.paragraphIndex,
                                                item.text,
                                            )?.let { QuoteHighlight(it, quote.displayColors) }
                                        }
                                    },
                                    speechHighlight = ttsHighlight,
                                    onSelectionStart = { range ->
                                        val start = BookPosition(item.chapterIndex, item.paragraphIndex, range.first)
                                        val end = BookPosition(item.chapterIndex, item.paragraphIndex, range.last + 1)
                                        selectionAnchor = start
                                        selectionBaseEnd = end
                                        selection = ReaderSelection(start, end)
                                    },
                                    onSelectionChange = { range ->
                                        val anchor = selectionAnchor
                                        val baseEnd = selectionBaseEnd
                                        if (anchor != null && baseEnd != null) {
                                            val offset = if (
                                                range.first <= anchor.offset &&
                                                anchor.chapterIndex == item.chapterIndex &&
                                                anchor.paragraphIndex == item.paragraphIndex
                                            ) {
                                                range.first
                                            } else {
                                                range.last + 1
                                            }
                                            selection = normalizeSelection(
                                                anchor,
                                                BookPosition(item.chapterIndex, item.paragraphIndex, offset),
                                            )
                                        }
                                    },
                                    onTap = { _, _, note ->
                                        when {
                                            note != null -> {
                                                ReadingStatsRepository.get(context)
                                                    .recordFeature(ProgressFeature.Footnote)
                                                scope.openNote(note, assets, noteNotFound) { shownNote = it }
                                            }
                                            selection != null -> clearSelection()
                                            else -> chromeVisible = !chromeVisible
                                        }
                                    },
                                    onQuoteLongPress = { offset ->
                                        quotes.firstOrNull { quote ->
                                            quote.rangeInParagraph(
                                                item.chapterIndex,
                                                item.paragraphIndex,
                                                item.text,
                                            )?.contains(offset) == true
                                        }?.let { quoteMenu = it }
                                    },
                                    selectionBinding = textBinding,
                                    onGlobalSelectionDrag = ::freeDrag,
                                    onGlobalSelectionDragEnd = ::freeDragEnd,
                                    showHandles = false,
                                )
                            }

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
                                        val imageSize = image.displaySizeDp(maxWidth, 480.dp)
                                        BookImageView(
                                            bookId = book.bookId,
                                            file = book.file,
                                            format = book.format,
                                            image = image,
                                            modifier = Modifier
                                                .width(imageSize.width)
                                                .height(imageSize.height),
                                            onLongPress = {
                                                clearSelection()
                                                onImageLongPress(image)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
        }

        // Верхняя и нижняя панели накладываются поверх текста, не меняя
        // размер области чтения: вёрстка и разбивка страниц не перестраиваются.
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
        val showBottomBar = chromeVisible && items.isNotEmpty()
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
                    progress = fraction,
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

    if (showFonts) {
        FontSheet(settings, viewModel, onDismiss = { showFonts = false })
    }
    shownNote?.let { note ->
        NoteSheet(
            text = note,
            onTranslate = { selected ->
                shownNote = null
                onTranslate(selected)
            },
            onQuote = { quote, colors -> currentPosition?.let { viewModel.addQuote(it, quote, colors) } },
            onDismiss = { shownNote = null },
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
    if (showSettings) {
        SettingsSheet(
            settings,
            viewModel,
            onDismiss = { showSettings = false },
        )
    }
    if (showChapters) {
        ChaptersSheet(
            entries = remember(parsed) { parsed.chapterListEntries() },
            onSelect = { chapterIndex, paragraphIndex ->
                showChapters = false
                val target = BookPosition(chapterIndex, paragraphIndex).itemIndex(items)
                scope.launch { listState.scrollToItem(target) }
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
    speechHighlight: IntRange? = null,
    onSelectionStart: (IntRange) -> Unit,
    onSelectionChange: (IntRange) -> Unit,
    onTap: ((offset: Int, position: Offset, note: String?) -> Unit)? = null,
    onQuoteLongPress: ((offset: Int) -> Unit)? = null,
    selectionBinding: ReaderTextSelectionBinding? = null,
    onGlobalSelectionDrag: ((Offset) -> Unit)? = null,
    onGlobalSelectionDragEnd: (() -> Unit)? = null,
    showHandles: Boolean = true,
    gesturesEnabled: Boolean = true,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val searchColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val selectionColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
    val linkColor = MaterialTheme.colorScheme.primary
    val quoteColor = MaterialTheme.colorScheme.primary
    val speechColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val haptics = LocalHapticFeedback.current

    val binding = selectionBinding
    fun updateRegistryEntry() {
        val currentBinding = binding ?: return
        val coords = textCoordinates ?: return
        val result = layout ?: return
        if (text.isEmpty()) return
        currentBinding.registry.put(
            SelectionRegistry.Entry(
                key = currentBinding.key,
                bounds = coords.boundsInRoot(),
                layout = result,
                length = text.length,
                rangeStart = currentBinding.rangeStart,
                rangeEnd = currentBinding.rangeEnd,
                toPosition = currentBinding.toPosition,
                toLocalOffset = currentBinding.toLocalOffset,
            ),
        )
    }
    DisposableEffect(binding?.registry, binding?.key) {
        onDispose { binding?.registry?.remove(binding.key) }
    }
    LaunchedEffect(binding, text.text) {
        updateRegistryEntry()
    }

    // Жесты живут дольше одной композиции: внутри pointerInput нельзя читать
    // устаревшие захваченные значения (колбэк меняется при пересчёте страниц),
    // поэтому держим его в rememberUpdatedState.
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnSelectionStart by rememberUpdatedState(onSelectionStart)
    val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)
    val currentOnGlobalSelectionDrag by rememberUpdatedState(onGlobalSelectionDrag)
    val currentOnGlobalSelectionDragEnd by rememberUpdatedState(onGlobalSelectionDragEnd)
    val currentOnQuoteLongPress by rememberUpdatedState(onQuoteLongPress)
    val currentQuoteHighlights by rememberUpdatedState(quoteHighlights)

    val displayed = remember(
        text, searchQuery, selection, linkRanges, noteSuperscript,
        searchColor, selectionColor, linkColor, quoteHighlights, quoteColor,
        speechHighlight, speechColor,
    ) {
        text
            .withQuoteHighlights(quoteHighlights, colorOf = { it.tint(quoteColor) })
            .withHighlights(highlightRanges(text.text, searchQuery), searchColor)
            .withHighlights(speechHighlight?.let { listOf(it) } ?: emptyList(), speechColor)
            .withLinks(linkRanges, linkColor, noteSuperscript)
            .withHighlights(selection?.let { listOf(it) } ?: emptyList(), selectionColor)
    }

    Box(modifier) {
        Text(
            text = displayed,
            style = style,
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned {
                    textCoordinates = it
                    updateRegistryEntry()
                }
                .then(
                    if (gesturesEnabled) {
                        Modifier.pointerInput(text.text) {
                            var anchor = 0
                            var longPressedQuote = false
                            detectDragGesturesAfterLongPress(
                                onDragStart = { position ->
                                    val result = layout ?: return@detectDragGesturesAfterLongPress
                                    if (text.isEmpty()) return@detectDragGesturesAfterLongPress
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val offset = result.getOffsetForPosition(position).coerceIn(0, text.length - 1)
                                    // Долгое нажатие на готовую цитату открывает её меню, а не новое выделение.
                                    if (currentOnQuoteLongPress != null &&
                                        currentQuoteHighlights.any { offset in it.range }
                                    ) {
                                        longPressedQuote = true
                                        currentOnQuoteLongPress?.invoke(offset)
                                        return@detectDragGesturesAfterLongPress
                                    }
                                    longPressedQuote = false
                                    val word = result.getWordBoundary(offset)
                                    anchor = word.start
                                    if (word.length > 0) currentOnSelectionStart(word.start until word.end)
                                },
                                onDrag = { change, _ ->
                                    if (longPressedQuote) return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    val globalDrag = currentOnGlobalSelectionDrag
                                    if (globalDrag != null) {
                                        val root = textCoordinates?.localToRoot(change.position)
                                        if (root != null) globalDrag(root)
                                    } else {
                                        val result = layout ?: return@detectDragGesturesAfterLongPress
                                        val offset = result.getOffsetForPosition(change.position).coerceIn(0, text.length)
                                        val from = minOf(anchor, offset)
                                        val to = maxOf(anchor, offset)
                                        if (to > from) currentOnSelectionChange(from until to)
                                    }
                                },
                                onDragEnd = {
                                    if (!longPressedQuote) currentOnGlobalSelectionDragEnd?.invoke()
                                    longPressedQuote = false
                                },
                                onDragCancel = {
                                    if (!longPressedQuote) currentOnGlobalSelectionDragEnd?.invoke()
                                    longPressedQuote = false
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (gesturesEnabled && onTap != null) {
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
            onTextLayout = {
                layout = it
                updateRegistryEntry()
            },
        )

        val result = layout
        val range = selection
        if (showHandles && result != null && range != null && !range.isEmpty()) {
            val maxIndex = text.length - 1
            val startBox = result.getBoundingBox(range.first.coerceIn(0, maxIndex))
            val endBox = result.getBoundingBox(range.last.coerceIn(0, maxIndex))
            val color = MaterialTheme.colorScheme.primary
            SelectionHandle(anchor = Offset(startBox.left, startBox.bottom), color = color, onDrag = { position ->
                val offset = result.getOffsetForPosition(position).coerceIn(0, text.length)
                val newStart = offset.coerceAtMost(range.last).coerceAtLeast(0)
                if (newStart != range.first) currentOnSelectionChange(newStart until range.last + 1)
            })
            SelectionHandle(anchor = Offset(endBox.right, endBox.bottom), color = color, onDrag = { position ->
                val offset = result.getOffsetForPosition(position).coerceIn(0, text.length)
                val newEnd = offset.coerceAtLeast(range.first + 1).coerceAtMost(text.length)
                if (newEnd != range.last + 1) currentOnSelectionChange(range.first until newEnd)
            })
        }
    }
}

/** Иллюстрация-оформление внутри текстовой страницы: вписана в ширину и не растягивает мелкие. */
@Composable
private fun AttachedPageImage(
    book: ReaderAssets?,
    image: ChapterImage,
    maxWidth: Dp,
    maxHeight: Dp,
    onLongPress: (() -> Unit)?,
) {
    if (book == null) return
    val size = image.displaySizeDp(maxWidth, maxHeight)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BookImageView(
            bookId = book.bookId,
            file = book.file,
            format = book.format,
            image = image,
            modifier = Modifier.size(size.width, size.height),
            onLongPress = onLongPress,
        )
    }
}

/** Кружок-ручка у края выделения: его можно тянуть, чтобы поправить границу. */
@Composable
private fun SelectionHandle(
    anchor: Offset,
    color: Color,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit = {},
) {
    val touchSize = 32.dp
    val touchPx = with(LocalDensity.current) { touchSize.toPx() }
    val radiusPx = with(LocalDensity.current) { 7.dp.toPx() }
    // Ручка висит чуть ниже строки, центр кружка — в точке [anchor] + отступ вниз.
    val stem = with(LocalDensity.current) { 10.dp.toPx() }
    val topLeft = Offset(anchor.x - touchPx / 2, anchor.y + stem - touchPx / 2)
    val currentTopLeft by rememberUpdatedState(topLeft)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    Box(
        Modifier
            .offset { IntOffset(currentTopLeft.x.roundToInt(), currentTopLeft.y.roundToInt()) }
            .size(touchSize)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, _ ->
                        change.consume()
                        currentOnDrag(currentTopLeft + change.position)
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() },
                )
            },
    ) {
        Canvas(Modifier.size(touchSize)) {
            drawCircle(color = color, radius = radiusPx, center = Offset(touchPx / 2, touchPx / 2))
        }
    }
}

/** Ручки выделения поверх читалки: рисуются в координатах экрана, а не абзаца. */
@Composable
internal fun SelectionOverlay(
    registry: SelectionRegistry,
    selection: ReaderSelection?,
    overlayOrigin: Offset,
    onDragHandle: (Offset, Boolean) -> Unit,
    onDragEnd: () -> Unit,
) {
    if (selection == null) return
    val (startAnchor, endAnchor) = registry.handleAnchors(selection)
    val color = MaterialTheme.colorScheme.primary
    startAnchor?.let { anchor ->
        SelectionHandle(
            anchor = anchor - overlayOrigin,
            color = color,
            onDrag = { local -> onDragHandle(local + overlayOrigin, false) },
            onDragEnd = onDragEnd,
        )
    }
    endAnchor?.let { anchor ->
        SelectionHandle(
            anchor = anchor - overlayOrigin,
            color = color,
            onDrag = { local -> onDragHandle(local + overlayOrigin, true) },
            onDragEnd = onDragEnd,
        )
    }
}

/** Меню готовой цитаты, диалог изменения и подтверждение удаления в читалке. */
@Composable
internal fun QuoteMenuHost(
    quoteMenu: Quote?,
    editingQuote: Quote?,
    deletingQuote: Quote?,
    colorNames: Map<QuoteColor, String>,
    bookAuthor: String = "",
    bookTitle: String = "",
    viewModel: ReaderViewModel,
    onQuoteMenuChange: (Quote?) -> Unit,
    onEditingQuoteChange: (Quote?) -> Unit,
    onDeletingQuoteChange: (Quote?) -> Unit,
    onTranslate: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    quoteMenu?.let { quote ->
        QuoteActionsSheet(
            quote = quote,
            colorNames = colorNames,
            onEdit = {
                onQuoteMenuChange(null)
                onEditingQuoteChange(quote)
            },
            onTranslate = {
                onQuoteMenuChange(null)
                onTranslate(quote.text)
            },
            onCopy = {
                clipboard.setText(AnnotatedString(quote.text))
                onQuoteMenuChange(null)
            },
            onCardEditor = {
                onQuoteMenuChange(null)
                QuoteCardEditorController.open(quote.text, bookAuthor, bookTitle)
            },
            onShare = {
                shareText(context, quote.text)
                onQuoteMenuChange(null)
            },
            onDelete = {
                onQuoteMenuChange(null)
                onDeletingQuoteChange(quote)
            },
            onDismiss = { onQuoteMenuChange(null) },
        )
    }
    editingQuote?.let { quote ->
        QuoteEditDialog(
            quote = quote,
            colorNames = colorNames,
            onSave = { text, colors, comment ->
                viewModel.updateQuote(quote.id, text, colors, comment)
                onEditingQuoteChange(null)
            },
            onDismiss = { onEditingQuoteChange(null) },
        )
    }
    deletingQuote?.let { quote ->
        AlertDialog(
            onDismissRequest = { onDeletingQuoteChange(null) },
            title = { Text(stringResource(R.string.delete_quote_confirm)) },
            text = { Text(quote.text, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteQuote(quote.id)
                        onDeletingQuoteChange(null)
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { onDeletingQuoteChange(null) }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private data class PageQuote(val quote: Quote, val ranges: List<IntRange>)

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
    val textStyle = bodyTextStyle(settings)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val columns = if (settings.twoColumnLandscape && landscape) 2 else 1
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
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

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
    val spreads = remember(pages, columns) { buildPageSpreads(pages, columns) }
    val pageToSpread = remember(pages, spreads) { pageToSpreadIndex(pages, spreads) }
    val pagerState = rememberPagerState { spreads.size }
    fun spreadOfPage(page: Int): Int = pageToSpread.getOrElse(page) { 0 }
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

    var selection by remember { mutableStateOf<ReaderSelection?>(null) }
    var selectionAnchor by remember { mutableStateOf<BookPosition?>(null) }
    var selectionBaseEnd by remember { mutableStateOf<BookPosition?>(null) }
    val selectionRegistry = remember { SelectionRegistry() }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var quoteMenu by remember { mutableStateOf<Quote?>(null) }
    var editingQuote by remember { mutableStateOf<Quote?>(null) }
    var deletingQuote by remember { mutableStateOf<Quote?>(null) }
    var autoPageJob by remember { mutableStateOf<Job?>(null) }
    var autoPageRoot by remember { mutableStateOf<Offset?>(null) }
    var autoPageHandle by remember { mutableStateOf<Boolean?>(null) }
    var autoPageToken by remember { mutableStateOf(0) }
    val localDensity = LocalDensity.current

    // Быстрые тапы складываются: цель перелистывания считается от ещё не
    // завершённой цели, а не от текущей страницы, поэтому серия тапов
    // пролистывает несколько страниц подряд. Одиночный тап листает с короткой
    // анимацией, а в серии быстрых тапов следующие страницы открываются сразу,
    // без накопления и перезапуска долгой анимации.
    var pageTurnTarget by remember { mutableStateOf<Int?>(null) }
    var pageTurnFast by remember { mutableStateOf(false) }
    var lastTurnTapAt by remember { mutableStateOf(0L) }
    LaunchedEffect(pageTurnTarget, pageTurnFast) {
        val target = pageTurnTarget ?: return@LaunchedEffect
        if (target !in spreads.indices) {
            pageTurnTarget = null
            return@LaunchedEffect
        }
        if (target == pagerState.currentPage) {
            pageTurnTarget = null
            return@LaunchedEffect
        }
        if (pageTurnFast) {
            pagerState.scrollToPage(target)
        } else {
            pagerState.animateScrollToPage(
                page = target,
                animationSpec = tween(durationMillis = 180),
            )
        }
        if (pageTurnTarget == target) pageTurnTarget = null
    }
    fun toggleChrome() {
        if (!chromeVisible) pageTurnTarget = null
        chromeVisible = !chromeVisible
    }
    fun turnPage(delta: Int) {
        if (spreads.isEmpty()) return
        // В обычном (неполноэкранном) режиме страницы не листаются: попытка
        // перелистнуть страницу сначала включает полноэкранный режим.
        if (chromeVisible) {
            chromeVisible = false
            return
        }
        val now = SystemClock.uptimeMillis()
        val rapid = pageTurnTarget != null || (lastTurnTapAt != 0L && now - lastTurnTapAt <= 300L)
        lastTurnTapAt = now
        val base = pageTurnTarget ?: pagerState.currentPage
        val target = (base + delta).coerceIn(0, spreads.lastIndex)
        if (target == base) return
        pageTurnFast = rapid
        pageTurnTarget = target
    }

    /** Сохраняет точную позицию первой страницы разворота. */
    fun saveCurrentPage(spreadIndex: Int = pagerState.currentPage) {
        val spread = spreads.getOrNull(spreadIndex) ?: return
        val page = spread.pages.firstOrNull() ?: return
        val paragraph = layouts.getOrNull(page.chapterIndex)?.paragraphAt(page.chapterOffset) ?: 0
        val pagesRead = (spread.startIndex + spread.pages.size).coerceAtMost(pages.size)
        viewModel.savePagePosition(
            BookPosition(page.chapterIndex, paragraph, page.chapterOffset),
            pagesRead.toFloat() / pages.size,
        )
    }

    val currentSpread = spreads.getOrNull(pagerState.currentPage)
    val currentPages = currentSpread?.pages.orEmpty()
    val currentPage = currentPages.firstOrNull()
    val currentPosition = currentPage?.position(layouts)
    // Страницы, где есть закладки: ленточка, пунктир и засечки на прогрессбаре.
    val bookmarkPages = remember(pages, layouts, bookmarks) {
        if (pages.isEmpty()) emptySet() else bookmarks.map { it.position.pageIndex(pages, layouts) }.toSet()
    }
    val bookmarkTicks = remember(bookmarkPages, pageToSpread, spreads.size) {
        if (spreads.isEmpty()) {
            emptyList()
        } else {
            bookmarkPages.mapNotNull { pageToSpread.getOrNull(it) }
                .distinct()
                .map { it.toFloat() / spreads.size }
        }
    }
    // Закладка может стоять в любом месте любой страницы разворота.
    val currentPageBookmark = if (pages.isEmpty() || currentSpread == null) {
        null
    } else {
        val range = currentSpread.startIndex until (currentSpread.startIndex + currentSpread.pages.size)
        bookmarks.firstOrNull { it.position.pageIndex(pages, layouts) in range }
    }
    val currentBookmarked = currentPageBookmark != null

    fun addBookmarkAtCurrentPosition() {
        val position = currentPosition ?: return
        val preview = currentPage?.let { page ->
            val chapterTitle = parsed.chapters.getOrNull(page.chapterIndex)?.title
            bookmarkDefaultName(
                chapterTitle,
                page.image?.alt ?: page.content.text,
            )
        }.orEmpty()
        pendingBookmark = position to preview
    }

    val selectedText = remember(selection, parsed) {
        selection?.let { parsed.selectionText(it) }.orEmpty()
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
        val edge = with(localDensity) { 40.dp.toPx() }
        return when {
            local.x > overlaySize.width - edge -> 1
            local.x < edge -> -1
            else -> 0
        }
    }

    /**
     * Держит перелистывание, пока палец у левого или правого края.
     * После каждого перелистывания выделение обновляется уже по новой странице:
     * так его можно протянуть на несколько страниц подряд, а не только на одну.
     */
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
                // Небольшая задержка, чтобы случайное касание края не перелистывало страницу.
                delay(350)
                while (isActive) {
                    val point = autoPageRoot ?: break
                    val direction = autoPageDirection(point)
                    if (direction == 0) break
                    val target = (pagerState.currentPage + direction).coerceIn(0, spreads.lastIndex)
                    if (target == pagerState.currentPage) break
                    pagerState.scrollToPage(target)
                    // Ждём, пока новая страница разметится и зарегистрирует текст.
                    delay(120)
                    val currentPoint = autoPageRoot ?: break
                    val mode = autoPageHandle
                    if (mode == null) {
                        updateFreeSelection(currentPoint)
                        // Страница со старым жестом после перелистывания закрывается,
                        // поэтому свободную протяжку продолжаем уже ручкой выделения.
                        break
                    }
                    updateSelectionFromRoot(currentPoint, mode)
                    // Если палец всё ещё у края — через паузу листнём следующую страницу.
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

    fun jumpTo(position: BookPosition) {
        if (pages.isEmpty() || spreads.isEmpty()) return
        clearSelection()
        scope.launch { pagerState.scrollToPage(spreadOfPage(position.pageIndex(pages, layouts))) }
    }

    LaunchedEffect(pages, columns, paginating) {
        if (!restored && !paginating && pages.isNotEmpty() && spreads.isNotEmpty()) {
            val start = viewModel.startPosition(ReadingMode.Pages)
            val target = if (start != null) {
                if (start.offset > 0) pageAt(pages, start.chapterIndex, start.offset)
                else start.pageIndex(pages, layouts)
            } else {
                state.initialPage.coerceIn(0, pages.lastIndex)
            }
            val spreadIndex = spreadOfPage(target)
            pagerState.scrollToPage(spreadIndex)
            spreads.getOrNull(spreadIndex)?.pages?.firstOrNull()?.let { p ->
                viewModel.acknowledgeRemotePosition(
                    BookPosition(p.chapterIndex, layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0, p.chapterOffset),
                )
            }
            restored = true
        }
    }

    LaunchedEffect(spreads.size) {
        if (spreads.isNotEmpty() && pagerState.currentPage > spreads.lastIndex) {
            pagerState.scrollToPage(spreads.lastIndex)
        }
    }

    LaunchedEffect(spreads, restored) {
        if (!restored || pages.isEmpty() || spreads.isEmpty()) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage }.collectLatest { spreadIndex ->
            val spread = spreads.getOrNull(spreadIndex)
            spread?.pages?.firstOrNull()?.let { p ->
                val paragraph = layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0
                val pagesRead = (spread.startIndex + spread.pages.size).coerceAtMost(pages.size)
                viewModel.trackPosition(
                    BookPosition(p.chapterIndex, paragraph, p.chapterOffset),
                    pagesRead.toFloat() / pages.size,
                )
            }
            delay(if (settings.fastSyncEnabled) 250 else 700)
            saveCurrentPage(spreadIndex)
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
        val spreadIndex = spreadOfPage(page)
        pagerState.scrollToPage(spreadIndex)
        spreads.getOrNull(spreadIndex)?.pages?.firstOrNull()?.let { p ->
            viewModel.acknowledgeRemotePosition(
                BookPosition(p.chapterIndex, layouts.getOrNull(p.chapterIndex)?.paragraphAt(p.chapterOffset) ?: 0, p.chapterOffset),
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
        val spread = spreadOfPage(page)
        if (spread != pagerState.currentPage) pagerState.scrollToPage(spread)
    }

    // После пересчёта страниц возвращаемся к тому же тексту, а не к тому же номеру страницы.
    // Сама разбивка идёт в фоне: на большой книге она занимает заметное время.
    // Кнопки громкости листают страницы, если это включено в настройках, пока не
    // открыта ни одна шторка. Во время озвучки они всегда управляют громкостью:
    // текст сам идёт за синтезируемым местом.
    val sheetOpen = showSettings || showChapters || showBookmarks || showQuotes || showSearch ||
        showFonts || shownNote != null || pendingBookmark != null || imageViewerOpen
    val volumePaging = settings.volumeKeysTurnPages && !ttsState.active
    DisposableEffect(sheetOpen, volumePaging) {
        if (!sheetOpen && volumePaging) {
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
    BackHandler(enabled = !imageViewerOpen, onBack = ::saveAndBack)

    val pagesRead = (currentSpread?.let { it.startIndex + it.pages.size } ?: 0)
        .coerceAtMost(pages.size)
    val percent = if (pages.isEmpty()) 0f else pagesRead.toFloat() / pages.size
    val percentText = if (settings.progressDisplay == ProgressDisplay.Pages && pages.isNotEmpty()) {
        "$pagesRead / ${pages.size}"
    } else {
        formatPercent(percent)
    }
    val chapterNames = parsed.chapters.mapIndexed { index, chapter ->
        chapter.title ?: stringResource(R.string.chapter_number, index + 1)
    }
    val chapterFirstPage = remember(pages, pageToSpread) {
        val map = mutableMapOf<Int, Int>()
        pages.forEachIndexed { index, page ->
            map.putIfAbsent(page.chapterIndex, pageToSpread.getOrElse(index) { 0 })
        }
        map
    }
    val ticks = chapterFirstPage.entries
        .sortedBy { it.value }
        .map { (chapter, page) ->
            ChapterTick(page.toFloat() / spreads.size.coerceAtLeast(1), chapterNames[chapter])
        }

    fun seek(target: Float) {
        if (spreads.isEmpty()) return
        clearSelection()
        scope.launch {
            pagerState.scrollToPage((target * spreads.size).toInt().coerceIn(0, spreads.lastIndex))
        }
    }

    SystemBarsVisible(chromeVisible && !imageViewerOpen)

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                overlayOrigin = it.positionInRoot()
                overlaySize = it.size
            },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
                val columnGap = 20.dp
                val maxReadingWidth = if (columns == 2) {
                    MaxReadingWidth * 2 + columnGap
                } else {
                    MaxReadingWidth
                }
                val horizontalMargin = maxOf(
                    settings.pageMarginHorizontal.dp,
                    ((maxWidth - maxReadingWidth) / 2).coerceAtLeast(0.dp),
                )
                val availableWidth = (maxWidth - horizontalMargin * 2).coerceAtLeast(80.dp)
                val columnWidth = if (columns == 2) {
                    ((availableWidth - columnGap) / 2).coerceAtLeast(40.dp)
                } else {
                    availableWidth
                }
                val widthPx = with(screenDensity) {
                    val innerWidth = constraints.maxWidth - 2 * horizontalMargin.roundToPx()
                    if (columns == 2) (innerWidth - columnGap.roundToPx()) / 2 else innerWidth
                }
                val heightPx = with(screenDensity) {
                    constraints.maxHeight - 2 * settings.pageMarginVertical.dp.roundToPx()
                }
                // Зоны перелистывания привязаны ко всему экрану, а не к колонке.
                val screenWidthPx = with(screenDensity) { maxWidth.toPx() }
                val horizontalMarginPx = with(screenDensity) { horizontalMargin.toPx() }
                val columnGapPx = with(screenDensity) { columnGap.toPx() }
                val columnWidthPx = with(screenDensity) { columnWidth.toPx() }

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
                        spreads.getOrNull(pagerState.currentPage)?.pages?.firstOrNull()
                            ?.let { it.chapterIndex to it.chapterOffset }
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
                            val page = pageAt(cached, anchor.first, anchor.second)
                            pagerState.scrollToPage(spreadIndexForPage(cached, page, columns))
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
                            hyphenate = settings.hyphenation,
                            measurePageHeight = { page ->
                                measurePageHeight(page, parsed, layouts, settings, measurer, widthPx, textStyle)
                            },
                            imageHeightPx = { image ->
                                val maxHeight = attachedImageMaxHeight((heightPx / screenDensity.density).dp)
                                with(screenDensity) {
                                    image.displaySizeDp(columnWidth, maxHeight).height.roundToPx()
                                }
                            },
                            imageSpacingPx = with(screenDensity) { AttachedImageSpacing.roundToPx() },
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
                            val page = pageAt(result, anchor.first, anchor.second)
                            pagerState.scrollToPage(spreadIndexForPage(result, page, columns))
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

                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = settings.swipeToTurnPages && !chromeVisible && !imageViewerOpen,
                ) { spreadIndex ->
                    val spread = spreads.getOrNull(spreadIndex)
                    val spreadPages = spread?.pages.orEmpty()
                    val spreadStart = spread?.startIndex ?: 0
                    val spreadIndices = spreadPages.indices.map { spreadStart + it }
                    val isImageSpread = spreadPages.size == 1 && spreadPages[0].image != null
                    val slotCount = if (isImageSpread) 1 else columns
                    val columnGap = 20.dp
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    // Долгое нажатие выделяет текст, а не считается тапом.
                                    onLongPress = {},
                                    onTap = { offset ->
                                        if (selection != null) {
                                            clearSelection()
                                        } else {
                                            when {
                                                offset.x < size.width * 0.3f -> turnPage(-1)
                                                offset.x > size.width * 0.7f -> turnPage(1)
                                                else -> toggleChrome()
                                            }
                                        }
                                    },
                                )
                            }
                            .graphicsLayer {
                                if (settings.pageTurn == PageTurn.Flip) {
                                    val turned = position - spreadIndex
                                    rotationY = (-90f * turned).coerceIn(-90f, 90f)
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    cameraDistance = 16f * density
                                    alpha = 1f - abs(turned).coerceIn(0f, 1f)
                                }
                            }
                            .drawBehind {
                                // Пунктирная полоса в поле: на развороте есть закладка.
                                if (spreadIndices.any { it in bookmarkPages }) {
                                    val x = horizontalMargin.toPx() / 2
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
                                horizontal = horizontalMargin,
                                vertical = settings.pageMarginVertical.dp,
                            ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(columnGap),
                        ) {
                            repeat(slotCount) { column ->
                                val singleIndex = spreadStart + column
                                val data = if (isImageSpread) {
                                    spreadPages.firstOrNull()
                                } else {
                                    spreadPages.getOrNull(column)
                                }
                                if (data != null) {
                                    PagedPageView(
                                        pageIndex = singleIndex,
                                        pageData = data,
                                        assets = assets,
                                        parsed = parsed,
                                        layouts = layouts,
                                        settings = settings,
                                        quotes = quotes,
                                        searchQuery = searchState.query,
                                        ttsSegment = ttsState.segment?.takeIf {
                                            ttsState.bookId == bookId && !it.isNote
                                        },
                                        selection = selection,
                                        selectionAnchor = selectionAnchor,
                                        selectionBaseEnd = selectionBaseEnd,
                                        selectionRegistry = selectionRegistry,
                                        tapOffsetPx = horizontalMarginPx +
                                            column * (columnWidthPx + columnGapPx),
                                        tapScreenWidthPx = screenWidthPx,
                                        hasBookmark = singleIndex in bookmarkPages,
                                        onSelectionStart = { startPos, endPos ->
                                            selectionAnchor = startPos
                                            selectionBaseEnd = endPos
                                            selection = ReaderSelection(startPos, endPos)
                                        },
                                        onSelectionChange = { newSelection ->
                                            selection = newSelection
                                        },
                                        onOpenNote = { note, page ->
                                            shownNotePage = page
                                            ReadingStatsRepository.get(context)
                                                .recordFeature(ProgressFeature.Footnote)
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
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f).fillMaxHeight())
                                }
                            }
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

        // Панели и плеер озвучки — оверлеи поверх текста: размер страницы
        // не зависит от их видимости, поэтому страницы не перестраиваются.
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
                    scope.launch { pagerState.scrollToPage(spreadOfPage(page)) }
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
                (shownNotePage ?: currentSpread?.pages?.firstOrNull())?.let { page ->
                    viewModel.addQuote(page.position(layouts), quote, colors)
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

/** Содержимое одной страницы (или одной колонки разворота) в постраничном режиме. */
@Composable
internal fun PagedPageView(
    pageIndex: Int,
    pageData: ReaderPage?,
    assets: ReaderAssets?,
    parsed: ParsedBook,
    layouts: List<ChapterLayout>,
    settings: ReaderSettings,
    quotes: List<Quote>,
    searchQuery: String,
    ttsSegment: TtsSegment?,
    selection: ReaderSelection?,
    selectionAnchor: BookPosition?,
    selectionBaseEnd: BookPosition?,
    selectionRegistry: SelectionRegistry,
    tapOffsetPx: Float,
    tapScreenWidthPx: Float,
    hasBookmark: Boolean,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onOpenNote: (String, ReaderPage?) -> Unit,
    onClearSelection: () -> Unit,
    onTurnPage: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onQuoteMenu: (Quote) -> Unit,
    onGlobalSelectionDrag: (Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    onImageLongPress: (ChapterImage) -> Unit,
    showBookmarkBadge: Boolean = true,
    interactive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val textStyle = bodyTextStyle(settings)
    val bookmarkTint = MaterialTheme.colorScheme.tertiary
    BoxWithConstraints(modifier) {
        val image = pageData?.image
        val book = assets
        val pageWidth = maxWidth
        val pageHeight = maxHeight
        val attachedImageHeight = attachedImageMaxHeight(pageHeight)
        if (image != null && book != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val imageSize = image.displaySizeDp(pageWidth - 16.dp, pageHeight - 16.dp)
                BookImageView(
                    bookId = book.bookId,
                    file = book.file,
                    format = book.format,
                    image = image,
                    modifier = Modifier.size(imageSize.width, imageSize.height),
                    onLongPress = if (interactive) {
                        { onImageLongPress(image) }
                    } else {
                        null
                    },
                )
            }
        } else {
            val linksOnPage = pageData?.let {
                pageLinks(it, layouts, parsed.chapters.getOrNull(it.chapterIndex))
            } ?: emptyList()
            // Цитаты, пересечённые с текстом этой страницы (в том числе
            // цитаты на несколько абзацев и страниц).
            val pageQuotes = remember(quotes, pageData, layouts, parsed) {
                val data = pageData ?: return@remember emptyList()
                val layout = layouts.getOrNull(data.chapterIndex) ?: return@remember emptyList()
                val chapter = parsed.chapters.getOrNull(data.chapterIndex) ?: return@remember emptyList()
                val pageStart = data.chapterOffset
                val pageEnd = pageStart + data.content.length
                if (pageEnd <= pageStart) return@remember emptyList()
                val spans = layout.paragraphSpans(chapter)
                quotes.mapNotNull { quote ->
                    val ranges = mutableListOf<IntRange>()
                    for (span in spans) {
                        val local = quote.rangeInParagraph(
                            data.chapterIndex,
                            span.index,
                            span.text,
                        ) ?: continue
                        val paragraphStart = span.start
                        val paragraphEnd = span.end
                        if (paragraphEnd <= pageStart || paragraphStart >= pageEnd) continue
                        val from = maxOf(paragraphStart + local.first, pageStart)
                        val to = minOf(paragraphStart + local.last + 1, pageEnd)
                        if (from < to) ranges += (from - pageStart) until (to - pageStart)
                    }
                    if (ranges.isEmpty()) null else PageQuote(quote, ranges)
                }
            }
            val quoteHighlights = remember(pageQuotes) {
                pageQuotes.flatMap { (quote, ranges) ->
                    ranges.map { QuoteHighlight(it, quote.displayColors) }
                }
            }
            val data = pageData
            val layout = data?.let { layouts.getOrNull(it.chapterIndex) }
            val paragraphs = data?.let { parsed.chapters.getOrNull(it.chapterIndex)?.paragraphs }
            val pageBinding = remember(pageIndex, pageData, layouts, parsed, selectionRegistry) {
                val d = pageData
                val l = d?.let { layouts.getOrNull(it.chapterIndex) }
                val ps = d?.let { parsed.chapters.getOrNull(it.chapterIndex)?.paragraphs }
                if (d == null || l == null || ps == null) {
                    null
                } else {
                    ReaderTextSelectionBinding(
                        registry = selectionRegistry,
                        key = "page:$pageIndex",
                        rangeStart = chapterOffsetToPosition(
                            d.chapterIndex,
                            l,
                            ps,
                            d.chapterOffset,
                        ),
                        rangeEnd = chapterOffsetToPosition(
                            d.chapterIndex,
                            l,
                            ps,
                            d.chapterOffset + d.content.length,
                        ),
                        toPosition = { offset ->
                            // В конце перенесённой строки показан дефис, которого нет
                            // в исходном тексте страницы: не уводим позицию за её предел.
                            chapterOffsetToPosition(
                                d.chapterIndex,
                                l,
                                ps,
                                d.chapterOffset + offset.coerceIn(0, d.content.length),
                            )
                        },
                        toLocalOffset = { position ->
                            if (position.chapterIndex == d.chapterIndex) {
                                val local = chapterTextOffset(position, l) - d.chapterOffset
                                if (local in 0..d.content.length) local else null
                            } else {
                                null
                            }
                        },
                    )
                }
            }
            val localSelection = if (
                selection != null && data != null && layout != null && paragraphs != null
            ) {
                selection.localRangeOnPage(
                    data.chapterIndex,
                    data.chapterOffset,
                    data.content.length,
                    layout,
                    paragraphs,
                )
            } else {
                null
            }
            val speechHighlight = remember(ttsSegment, pageData, layouts) {
                val seg = ttsSegment ?: return@remember null
                val d = pageData ?: return@remember null
                if (seg.chapterIndex != d.chapterIndex) return@remember null
                val l = layouts.getOrNull(seg.chapterIndex) ?: return@remember null
                val paragraphStart = l.paragraphStarts.getOrNull(seg.paragraphIndex) ?: return@remember null
                val pageStart = d.chapterOffset
                val pageEnd = pageStart + d.content.length
                val from = (paragraphStart + seg.startOffset).coerceIn(pageStart, pageEnd) - pageStart
                val to = (paragraphStart + seg.endOffset).coerceIn(pageStart, pageEnd) - pageStart
                if (from < to) from until to else null
            }
            Column(Modifier.fillMaxWidth()) {
                pageData?.headerImages.orEmpty().forEach { attached ->
                    AttachedPageImage(
                        book = book,
                        image = attached,
                        maxWidth = pageWidth,
                        maxHeight = attachedImageHeight,
                        onLongPress = if (interactive) {
                            {
                                onClearSelection()
                                onImageLongPress(attached)
                            }
                        } else {
                            null
                        },
                    )
                }
                SelectableReaderText(
                    text = pageData?.displayContent ?: AnnotatedString(""),
                    style = textStyle,
                    modifier = Modifier.fillMaxWidth(),
                    searchQuery = searchQuery,
                    selection = localSelection,
                    linkRanges = linksOnPage,
                    noteSuperscript = settings.noteDisplay == NoteDisplay.Superscript,
                    quoteHighlights = quoteHighlights,
                    speechHighlight = speechHighlight,
                    onSelectionStart = { range ->
                        if (data != null && layout != null && paragraphs != null) {
                            val startOffset = range.first.coerceIn(0, data.content.length)
                            val endOffset = (range.last + 1).coerceIn(startOffset, data.content.length)
                            val startPos = chapterOffsetToPosition(
                                data.chapterIndex,
                                layout,
                                paragraphs,
                                data.chapterOffset + startOffset,
                            )
                            val endPos = chapterOffsetToPosition(
                                data.chapterIndex,
                                layout,
                                paragraphs,
                                data.chapterOffset + endOffset,
                            )
                            onSelectionStart(startPos, endPos)
                        }
                    },
                    onSelectionChange = { range ->
                        if (selectionAnchor != null && selectionBaseEnd != null &&
                            data != null && layout != null && paragraphs != null
                        ) {
                            val anchorInPage = chapterTextOffset(selectionAnchor, layout) - data.chapterOffset
                            val offset = (if (range.first <= anchorInPage) range.first else range.last + 1)
                                .coerceIn(0, data.content.length)
                            val position = chapterOffsetToPosition(
                                data.chapterIndex,
                                layout,
                                paragraphs,
                                data.chapterOffset + offset,
                            )
                            onSelectionChange(normalizeSelection(selectionAnchor, position))
                        }
                    },
                    onTap = { _, position, note ->
                        val screenX = tapOffsetPx + position.x
                        when {
                            note != null -> onOpenNote(note, pageData)
                            selection != null -> onClearSelection()
                            screenX < tapScreenWidthPx * 0.3f -> onTurnPage(-1)
                            screenX > tapScreenWidthPx * 0.7f -> onTurnPage(1)
                            else -> onToggleChrome()
                        }
                    },
                    onQuoteLongPress = { offset ->
                        pageQuotes.firstOrNull { pageQuote ->
                            pageQuote.ranges.any { offset in it }
                        }?.quote?.let(onQuoteMenu)
                    },
                    selectionBinding = pageBinding,
                    onGlobalSelectionDrag = onGlobalSelectionDrag,
                    onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
                    showHandles = false,
                    gesturesEnabled = interactive,
                )
                pageData?.footerImages.orEmpty().forEach { attached ->
                    AttachedPageImage(
                        book = book,
                        image = attached,
                        maxWidth = pageWidth,
                        maxHeight = attachedImageHeight,
                        onLongPress = if (interactive) {
                            {
                                onClearSelection()
                                onImageLongPress(attached)
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        // Ленточка на полях: на этой странице есть закладка.
        if (hasBookmark && showBookmarkBadge) {
            AppIcon(
                MurIcons.Bookmark,
                contentDescription = stringResource(R.string.bookmarks),
                tint = bookmarkTint,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp),
            )
        }
    }
}

// ---------- Общие части ----------

internal data class ChapterListEntry(
    val title: String?,
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val depth: Int,
)

/** Оглавление из EPUB с вложенностью; для книг без TOC — плоский список глав. */
internal fun ParsedBook.chapterListEntries(): List<ChapterListEntry> =
    if (toc.isNotEmpty()) {
        toc.map {
            ChapterListEntry(
                title = it.title,
                chapterIndex = it.chapterIndex,
                paragraphIndex = it.paragraphIndex,
                depth = it.depth,
            )
        }
    } else {
        chapters.mapIndexed { index, chapter ->
            ChapterListEntry(chapter.title, index, 0, 0)
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChaptersSheet(
    entries: List<ChapterListEntry>,
    onSelect: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(Modifier.fillMaxWidth()) {
            items(entries.size) { index ->
                val entry = entries[index]
                val depth = entry.depth.coerceIn(0, 6)
                ListItem(
                    headlineContent = {
                        Text(
                            entry.title ?: stringResource(
                                R.string.chapter_number,
                                entry.chapterIndex + 1,
                            ),
                            style = if (depth == 0) {
                                MaterialTheme.typography.bodyLarge
                            } else {
                                MaterialTheme.typography.bodyMedium
                            },
                        )
                    },
                    modifier = Modifier
                        .clickable { onSelect(entry.chapterIndex, entry.paragraphIndex) }
                        .padding(start = (depth * 16 + 4).dp, end = 4.dp),
                )
                HorizontalDivider()
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------- Стили ----------

/** Отступ красной строки для постраничного текста (2 em). */
internal fun indentFor(settings: ReaderSettings): String =
    if (settings.firstLineIndent) "\u2003\u2003" else ""

@Composable
internal fun bodyTextStyle(settings: ReaderSettings): TextStyle = MaterialTheme.typography.bodyLarge.copy(
    color = MaterialTheme.colorScheme.onBackground,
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

internal val ReaderFont.family: FontFamily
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

