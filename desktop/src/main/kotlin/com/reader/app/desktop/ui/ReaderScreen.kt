package com.reader.app.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.reader.app.data.Book
import com.reader.app.data.BookPosition
import com.reader.app.data.Bookmark
import com.reader.app.data.NoteDisplay
import com.reader.app.data.Quote
import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteColor
import com.reader.app.data.ReaderAlign
import com.reader.app.data.PageTurn
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ProgressDisplay
import com.reader.app.data.TranslationLanguage
import com.reader.app.data.TtsSegment
import com.reader.app.data.positionAtPercent
import com.reader.app.data.translationConfig
import com.reader.app.desktop.AppState
import com.reader.app.desktop.DesktopReaderMode
import com.reader.app.desktop.readerMode
import com.reader.app.desktop.usesPages
import com.reader.app.desktop.percentAt
import com.reader.app.parser.BookImages
import com.reader.app.parser.BookNotes
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ImageInfo
import com.reader.app.parser.NoteLink
import com.reader.app.parser.ParsedBook
import com.reader.app.parser.withNoteDisplay
import com.reader.app.ui.ChapterLayout
import com.reader.app.ui.ChapterLineCache
import com.reader.app.ui.PageMemoryCache
import com.reader.app.ui.QuoteHighlight
import com.reader.app.ui.ReaderPage
import com.reader.app.ui.ReaderSelection
import com.reader.app.ui.ReaderTextSelectionBinding
import com.reader.app.ui.SearchMatch
import com.reader.app.ui.AttachedImageSpacing
import com.reader.app.ui.SelectionRegistry
import com.reader.app.ui.annotatedParagraph
import com.reader.app.ui.attachedImageMaxHeight
import com.reader.app.ui.displaySizeDp
import com.reader.app.ui.buildPageSpreads
import com.reader.app.ui.chapterOffsetToPosition
import com.reader.app.ui.chapterTextOffset
import com.reader.app.ui.compareBookPositions
import com.reader.app.ui.compareParagraphs
import com.reader.app.ui.layoutBook
import com.reader.app.ui.localRange
import com.reader.app.ui.localRangeOnPage
import com.reader.app.ui.normalizeSelection
import com.reader.app.ui.pageFingerprint
import com.reader.app.ui.pageToSpreadIndex
import com.reader.app.ui.paragraphSpans
import com.reader.app.ui.rangeInParagraph
import com.reader.app.ui.selectionText
import com.reader.app.ui.toCachedPage
import com.reader.app.ui.toReaderPage
import com.reader.app.ui.trimmedQuote
import com.reader.app.ui.measureChapterLines
import com.reader.app.ui.paperTexture
import com.reader.app.ui.paginateBook
import com.reader.app.ui.searchBook
import com.reader.app.ui.toAnnotatedString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Элемент прокручиваемой ленты книги. */
internal sealed interface ReaderItem {
    val chapter: Int

    data class Header(override val chapter: Int, val title: String) : ReaderItem
    data class Paragraph(override val chapter: Int, val index: Int, val text: String) : ReaderItem
    data class Picture(override val chapter: Int, val after: Int, val image: ChapterImage) : ReaderItem
}

/** Открытая боковая панель читалки. */
internal enum class ReaderPanel { Toc, Search, Quotes, Bookmarks }

internal data class NoteDialogData(val title: String, val text: String, val loading: Boolean = false)

internal data class TranslationData(
    val source: String,
    val target: TranslationLanguage,
    val translated: String = "",
    val loading: Boolean = true,
    val detected: String? = null,
)

private const val NOTE_TAG = "mur_note"

@Composable
fun ReaderScreen(
    state: AppState,
    book: Book,
    windowFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
) {
    var parsed by remember(book.id) { mutableStateOf<ParsedBook?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(book.id) {
        runCatching { state.parsedBook(book) }
            .onSuccess { parsed = it }
            .onFailure { error = it.message ?: "Не удалось открыть книгу" }
    }

    when {
        error != null -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Не удалось открыть книгу", style = MaterialTheme.typography.titleLarge)
            Text(error ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
            androidx.compose.material3.Button(onClick = { state.closeBook() }) { Text("Назад в библиотеку") }
        }
        parsed == null -> LoadingState("Открываем «${book.title}»…")
        else -> ReaderContent(
            state = state,
            book = book,
            parsed = parsed!!,
            windowFullscreen = windowFullscreen,
            onToggleFullscreen = onToggleFullscreen,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ReaderContent(
    state: AppState,
    book: Book,
    parsed: ParsedBook,
    windowFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
) {
    val settings = state.settings.reader
    val readerMode = state.settings.readerMode
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val bookFile = remember(book.id) { state.library.booksFile(book) }

    val initialProgress = remember(book.id) { state.progressStore.get(book.id) }
    fun normalize(position: BookPosition?): BookPosition? =
        position?.let {
            com.reader.app.ui.normalizeReadPosition(it, parsed, book.format, settings)
        }
    val initialPosition = remember(book.id) {
        val pending = state.pendingPosition
        normalize(
            pending
                ?: (if (state.settings.readerMode.usesPages) initialProgress?.page else initialProgress?.scroll)
                ?: initialProgress?.page
                ?: initialProgress?.scroll
                ?: initialProgress?.percent?.takeIf { it > 0f }?.let { parsed.positionAtPercent(it) }
                ?: BookPosition(0, 0),
        )!!
    }
    LaunchedEffect(book.id, parsed) {
        state.consumePendingPosition()
        initialProgress?.let { progress ->
            val scroll = normalize(progress.scroll)
            val page = normalize(progress.page)
            if (scroll != progress.scroll || page != progress.page) {
                state.progressStore.migratePositions(book.id, scroll, page)
            }
        }
    }

    var position by remember(book.id) { mutableStateOf(initialPosition) }
    var percent by remember(book.id) { mutableStateOf(parsed.percentAt(initialPosition)) }
    var selection by remember(book.id) { mutableStateOf<ReaderSelection?>(null) }
    var selectionAnchor by remember(book.id) { mutableStateOf<BookPosition?>(null) }
    var selectionBaseEnd by remember(book.id) { mutableStateOf<BookPosition?>(null) }
    val selectionRegistry = remember(book.id) { SelectionRegistry() }
    var searchQuery by remember(book.id) { mutableStateOf("") }
    var panel by remember { mutableStateOf<ReaderPanel?>(null) }
    var fullSettings by remember { mutableStateOf(false) }
    var quickSettings by remember { mutableStateOf(false) }
    var chromeVisible by remember(book.id) { mutableStateOf(true) }
    // Вход в оконный полноэкранный режим сразу скрывает панели читалки.
    LaunchedEffect(windowFullscreen) {
        if (windowFullscreen) chromeVisible = false
    }
    val displayParsed = remember(parsed, settings.noteDisplay) { parsed.withNoteDisplay(settings.noteDisplay) }
    var noteDialog by remember { mutableStateOf<NoteDialogData?>(null) }
    var translation by remember { mutableStateOf<TranslationData?>(null) }
    var photoCard by remember { mutableStateOf<QuoteCard?>(null) }
    var viewerImage by remember(book.id) { mutableStateOf<ChapterImage?>(null) }
    var pendingBookmark by remember { mutableStateOf<Pair<BookPosition, String>?>(null) }
    var pageLabel by remember { mutableStateOf<String?>(null) }
    val translationClient = remember { com.reader.app.data.TranslationClient() }
    var jumpRequest by remember(book.id) { mutableIntStateOf(0) }
    var jumpTarget by remember(book.id) { mutableStateOf(initialPosition) }

    val listState = rememberLazyListState()
    val items = remember(displayParsed) { flattenBook(displayParsed) }
    val notes by state.notesStore.data.collectAsState()
    val bookBookmarks = notes.bookmarks[book.id].orEmpty().sortedByDescending { it.createdAt }
    val bookQuotes = notes.quotes[book.id].orEmpty()
    val selectedText = remember(selection, displayParsed) {
        selection?.let { displayParsed.selectionText(it) }.orEmpty()
    }
    val mode by rememberUpdatedState(readerMode)
    val latestPosition by rememberUpdatedState(position)
    val tts = state.tts
    // RSVP и озвучка одновременно не нужны: при входе в режим останавливаем TTS.
    LaunchedEffect(readerMode) {
        if (readerMode == DesktopReaderMode.Rsvp) tts.stop()
    }
    DisposableEffect(Unit) {
        state.statsStore.beginReading(book)
        onDispose {
            tts.detachFollow(book.id)
            if (!tts.active || tts.bookId != book.id) {
                state.statsStore.setListening(false, book.id)
            }
            state.statsStore.endReading(book.id)
        }
    }
    val modalOpen = panel != null || fullSettings || quickSettings || noteDialog != null || translation != null || photoCard != null || pendingBookmark != null
    LaunchedEffect(modalOpen) {
        if (modalOpen) state.statsStore.pauseReading(book.id) else state.statsStore.resumeReading(book.id)
    }
    // После закрытия шторки или диалога возвращаем клавиатурный фокус читалке,
    // чтобы стрелки и PgUp/PgDn снова листали страницы.
    LaunchedEffect(modalOpen, viewerImage) {
        if (!modalOpen && viewerImage == null) runCatching { focusRequester.requestFocus() }
    }
    // Скрытие панелей (например, после кнопки полноэкранного режима) не должно
    // оставлять фокус на скрывшейся кнопке: клавиши листания должны работать сразу.
    LaunchedEffect(chromeVisible, modalOpen, viewerImage) {
        if (!chromeVisible && !modalOpen && viewerImage == null) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(position) {
        state.statsStore.touchReading()
        tts.noteActivity()
    }
    LaunchedEffect(tts.active, tts.playing) {
        state.statsStore.setListening(tts.active && tts.playing, book.id)
        if (tts.active && tts.playing) state.statsStore.touchReading()
    }

    fun persist(pos: BookPosition, pageMode: Boolean = mode.usesPages) {
        state.saveProgress(book, pos, pageMode, parsed.percentAt(pos))
    }

    fun goTo(target: BookPosition) {
        position = target
        percent = parsed.percentAt(target)
        jumpTarget = target
        jumpRequest++
    }

    LaunchedEffect(tts.active, tts.bookId) {
        if (tts.active && tts.bookId == book.id) {
            tts.attachFollow(book.id) { goTo(it) }
        }
    }

    // Позиция, подтянутая с сервера уже после открытия книги: переводим
    // открытую читалку на неё, не закрывая и не переоткрывая книгу.
    val pendingReaderJump = state.pendingReaderJump
    LaunchedEffect(pendingReaderJump, book.id) {
        if (pendingReaderJump != null) {
            goTo(pendingReaderJump)
            state.consumePendingReaderJump()
        }
    }

    fun clearSelection() {
        selection = null
        selectionAnchor = null
        selectionBaseEnd = null
    }

    /** Щелчок по чтению сбрасывает выделение и убирает панели. */
    fun handleReaderTap() {
        clearSelection()
        chromeVisible = false
        runCatching { focusRequester.requestFocus() }
    }

    fun seek(target: Float) {
        clearSelection()
        parsed.positionAtPercent(target.coerceIn(0f, 1f))?.let(::goTo)
    }

    fun startSelection(start: BookPosition, end: BookPosition) {
        selectionAnchor = start
        selectionBaseEnd = end
        selection = normalizeSelection(start, end)
    }

    fun updateFreeSelection(root: androidx.compose.ui.geometry.Offset) {
        val current = selectionRegistry.positionAt(root) ?: return
        val anchor = selectionAnchor ?: return
        val baseEnd = selectionBaseEnd ?: return
        selection = when {
            compareBookPositions(current, anchor) < 0 -> normalizeSelection(current, baseEnd)
            compareBookPositions(current, baseEnd) > 0 -> normalizeSelection(anchor, current)
            else -> ReaderSelection(anchor, baseEnd)
        }
    }

    fun saveQuoteFromSelection(colors: List<QuoteColor>) {
        val range = selection ?: return
        val (trimmedRange, text) = displayParsed.trimmedQuote(range) ?: return
        if (text.isBlank()) return
        val sameParagraph = compareParagraphs(trimmedRange.start, trimmedRange.end) == 0
        val picked = colors.ifEmpty { listOf(QuoteColor.Default) }
        state.notesStore.addQuote(
            book.id,
            Quote(
                id = UUID.randomUUID().toString(),
                position = BookPosition(
                    trimmedRange.start.chapterIndex,
                    trimmedRange.start.paragraphIndex,
                    0,
                ),
                text = text,
                createdAt = System.currentTimeMillis(),
                color = picked.first(),
                colors = picked,
                start = trimmedRange.start.offset,
                end = if (sameParagraph) trimmedRange.end.offset else -1,
                endPosition = trimmedRange.end,
                bookTitle = book.title,
            ),
        )
        state.statsStore.recordFeature("quote")
        clearSelection()
        state.showMessage("Цитата сохранена")
    }

    // Позиция сохраняется с задержкой, а при закрытии книги — сразу.
    LaunchedEffect(position, readerMode) {
        delay(700)
        persist(position, readerMode.usesPages)
    }
    // Смена режима из любого места (меню в шапке или полноценные настройки)
    // переводит новое представление на текущую позицию, а не на начало книги.
    var lastMode by remember(book.id) { mutableStateOf(readerMode) }
    LaunchedEffect(readerMode) {
        if (readerMode != lastMode) {
            lastMode = readerMode
            jumpTarget = latestPosition
            jumpRequest++
            // После смены режима кнопка прошлого режима исчезает — возвращаем
            // клавиатурный фокус читалке, чтобы Ctrl+M и стрелки работали сразу.
            if (!modalOpen) runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(readerMode) {
        if (!readerMode.usesPages) pageLabel = null
    }
    DisposableEffect(Unit) {
        onDispose { persist(latestPosition, mode.usesPages) }
    }

    fun chapterTitle(index: Int): String =
        parsed.chapters.getOrNull(index)?.title?.takeIf { it.isNotBlank() } ?: "Глава ${index + 1}"

    fun requestAddBookmark(pos: BookPosition = position) {
        val paragraph = parsed.chapters.getOrNull(pos.chapterIndex)?.paragraphs?.getOrNull(pos.paragraphIndex).orEmpty()
        pendingBookmark = pos to bookmarkDefaultName(chapterTitle(pos.chapterIndex), paragraph)
    }

    fun confirmAddBookmark(pos: BookPosition, name: String, comment: String) {
        val paragraph = parsed.chapters.getOrNull(pos.chapterIndex)?.paragraphs?.getOrNull(pos.paragraphIndex).orEmpty()
        val exists = notes.bookmarks[book.id].orEmpty().any {
            it.position.chapterIndex == pos.chapterIndex && it.position.paragraphIndex == pos.paragraphIndex
        }
        if (exists) {
            state.showMessage("Закладка здесь уже есть")
            return
        }
        state.notesStore.addBookmark(
            book.id,
            Bookmark(
                id = UUID.randomUUID().toString(),
                position = pos,
                preview = name.trim().ifBlank { bookmarkDefaultName(chapterTitle(pos.chapterIndex), paragraph) },
                createdAt = System.currentTimeMillis(),
                bookTitle = book.title,
                comment = comment.trim(),
            ),
        )
        state.statsStore.recordFeature("bookmark")
        state.showMessage("Закладка добавлена")
    }

    fun addQuote(pos: BookPosition, text: String) {
        if (text.isBlank()) return
        state.notesStore.addQuote(
            book.id,
            Quote(
                id = UUID.randomUUID().toString(),
                position = pos,
                text = text,
                createdAt = System.currentTimeMillis(),
                bookTitle = book.title,
                start = 0,
                end = text.length,
            ),
        )
        state.statsStore.recordFeature("quote")
        state.showMessage("Цитата сохранена")
    }

    fun openPhotoQuote(pos: BookPosition, text: String) {
        if (text.isBlank()) return
        val quote = text.trim()
        photoCard = QuoteCard(
            id = UUID.randomUUID().toString(),
            text = quote,
            author = book.author.orEmpty(),
            book = book.title,
            createdAt = System.currentTimeMillis(),
        )
    }

    fun openNote(link: NoteLink) {
        state.statsStore.recordFeature("footnote")
        val known = link.noteText?.takeIf { it.isNotBlank() }
        if (known != null) {
            noteDialog = NoteDialogData("Примечание", known)
        } else {
            noteDialog = NoteDialogData("Примечание", "", loading = true)
            scope.launch {
                val text = runCatching { BookNotes.load(bookFile, book.format, link.target) }.getOrNull()
                noteDialog = NoteDialogData(
                    "Примечание",
                    text?.takeIf { it.isNotBlank() } ?: "Текст примечания не найден в книге.",
                )
            }
        }
    }

    fun setMode(target: DesktopReaderMode) {
        if (target != readerMode) state.setReaderMode(target)
    }

    fun cycleMode() {
        setMode(
            when (readerMode) {
                DesktopReaderMode.Scroll -> DesktopReaderMode.Pages
                DesktopReaderMode.Pages -> DesktopReaderMode.Book
                DesktopReaderMode.Book -> DesktopReaderMode.Rsvp
                DesktopReaderMode.Rsvp -> DesktopReaderMode.Scroll
            },
        )
    }

    fun translateTo(text: String, target: TranslationLanguage) {
        if (text.isBlank()) return
        state.statsStore.recordFeature("translation")
        translation = TranslationData(source = text, target = target)
        scope.launch {
            runCatching {
                translationClient.translate(
                    text,
                    state.settings.reader.translationConfig().copy(target = target),
                )
            }
                .onSuccess {
                    translation = TranslationData(
                        source = text,
                        target = target,
                        translated = it.text,
                        loading = false,
                        detected = it.detectedSource,
                    )
                }
                .onFailure {
                    translation = TranslationData(
                        source = text,
                        target = target,
                        translated = it.message ?: "Ошибка перевода",
                        loading = false,
                    )
                }
        }
    }

    fun translate(text: String) = translateTo(text, settings.translationTarget)

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val pageStep = remember { mutableStateOf<(Int) -> Unit>({}) }
    val rsvpController = remember(book.id) { RsvpController() }
    val density = LocalDensity.current
    val showChromeBlocked by rememberUpdatedState(modalOpen || viewerImage != null)
    val currentOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    val dblChromeVisible by rememberUpdatedState(chromeVisible)
    val dblTtsActive by rememberUpdatedState(tts.active)
    val dblSelectionActive by rememberUpdatedState(selection != null)
    val dblFullscreenClock by rememberUpdatedState(settings.fullscreenClock)
    val dblFullscreenProgress by rememberUpdatedState(settings.fullscreenProgress)
    val dblBookMode by rememberUpdatedState(readerMode == DesktopReaderMode.Book)
    val hoverTopPx = with(density) { 56.dp.toPx() }
    val hoverBottomPx = with(density) { 96.dp.toPx() }
    val edgeZonePx = with(density) { (settings.pageMarginHorizontal.dp + 48.dp).toPx() }
    val topBarPx = with(density) { 56.dp.toPx() }
    val bottomBarPx = with(density) { 60.dp.toPx() }
    val ttsBarPx = with(density) { 56.dp.toPx() }
    val ttsBottomShownPx = with(density) { 64.dp.toPx() }
    val ttsBottomHiddenPx = with(density) { 8.dp.toPx() }
    val selectionBarPx = with(density) { 56.dp.toPx() }
    val selectionBottomShownPx = with(density) { 96.dp.toPx() }
    val selectionBottomHiddenPx = with(density) { 16.dp.toPx() }
    val fullscreenOverlayPx = with(density) { 72.dp.toPx() }
    val doubleTapDistancePx = with(density) { 24.dp.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // В книжном режиме фон рисует сам разворот (стол, тени, бумага).
            .then(
                if (readerMode == DesktopReaderMode.Book) Modifier
                else Modifier.paperTexture(settings.texture, MaterialTheme.colorScheme.onBackground),
            )
            // Панели появляются, когда мышь подведена к верхнему или нижнему краю окна.
            .pointerInput(hoverTopPx, hoverBottomPx) {
                awaitPointerEventScope {
                    var inEdge = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Exit) {
                            inEdge = false
                            continue
                        }
                        if (event.type != PointerEventType.Move && event.type != PointerEventType.Enter) continue
                        val y = event.changes.firstOrNull()?.position?.y ?: continue
                        val nextInEdge = y <= hoverTopPx || y >= size.height - hoverBottomPx
                        if (nextInEdge && !inEdge && !showChromeBlocked) {
                            chromeVisible = true
                        }
                        inEdge = nextInEdge
                    }
                }
            }
            // Двойной щелчок в центре переключает оконный и полноэкранный режим.
            .pointerInput(
                edgeZonePx, doubleTapDistancePx, topBarPx, bottomBarPx, ttsBarPx,
                ttsBottomShownPx, ttsBottomHiddenPx, selectionBarPx,
                selectionBottomShownPx, selectionBottomHiddenPx, fullscreenOverlayPx,
            ) {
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
                                val position = change.position
                                val now = change.uptimeMillis
                                val chrome = dblChromeVisible
                                var topSkip = if (chrome) topBarPx else 0f
                                if (!chrome && dblFullscreenClock) {
                                    topSkip = maxOf(topSkip, topBarPx)
                                }
                                var bottomSkip = if (chrome) bottomBarPx else 0f
                                if (dblTtsActive) {
                                    val bar = ttsBarPx + if (chrome) ttsBottomShownPx else ttsBottomHiddenPx
                                    bottomSkip = maxOf(bottomSkip, bar)
                                }
                                if (dblSelectionActive) {
                                    val bar = selectionBarPx +
                                        if (chrome) selectionBottomShownPx else selectionBottomHiddenPx
                                    bottomSkip = maxOf(bottomSkip, bar)
                                }
                                if (!chrome && dblFullscreenProgress) {
                                    bottomSkip = maxOf(bottomSkip, fullscreenOverlayPx)
                                }
                                val inCenter = position.x > edgeZonePx &&
                                    position.x < size.width - edgeZonePx &&
                                    position.y > topSkip &&
                                    position.y < size.height - bottomSkip
                                if (moved || !inCenter || showChromeBlocked) {
                                    lastTapTime = 0L
                                    continue
                                }
                                // В книжном режиме двойной щелчок обрабатывает сама книга:
                                // у неё другие границы страниц и зоны перелистывания.
                                if (dblBookMode) {
                                    lastTapTime = 0L
                                    continue
                                }
                                val doubleTap = lastTapTime != 0L &&
                                    now - lastTapTime <= viewConfiguration.doubleTapTimeoutMillis &&
                                    (position - lastTapPosition).getDistance() <= doubleTapDistancePx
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
            }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape && fullSettings -> { fullSettings = false; true }
                    event.key == Key.Escape && quickSettings -> { quickSettings = false; true }
                    event.key == Key.Escape && panel != null -> { panel = null; true }
                    event.key == Key.Escape && noteDialog != null -> { noteDialog = null; true }
                    event.key == Key.Escape && viewerImage != null -> { viewerImage = null; true }
                    event.key == Key.Escape && !chromeVisible -> { chromeVisible = true; true }
                    event.key == Key.Escape -> { state.closeBook(); true }
                    event.key == Key.F && event.isCtrlPressed -> { panel = ReaderPanel.Search; true }
                    event.key == Key.B && event.isCtrlPressed -> { requestAddBookmark(); true }
                    event.key == Key.M && event.isCtrlPressed -> { cycleMode(); true }
                    event.key == Key.Comma && event.isCtrlPressed -> { fullSettings = true; true }
                    readerMode == DesktopReaderMode.Rsvp && !showChromeBlocked &&
                        event.key == Key.Spacebar -> {
                        rsvpController.togglePlay(); true
                    }
                    readerMode == DesktopReaderMode.Rsvp && !showChromeBlocked &&
                        event.key in setOf(Key.DirectionLeft, Key.DirectionUp) -> {
                        rsvpController.stepWord(-1); true
                    }
                    readerMode == DesktopReaderMode.Rsvp && !showChromeBlocked &&
                        event.key in setOf(Key.DirectionRight, Key.DirectionDown) -> {
                        rsvpController.stepWord(1); true
                    }
                    readerMode.usesPages && !showChromeBlocked &&
                        event.key in setOf(Key.DirectionRight, Key.PageDown, Key.Spacebar) -> {
                        pageStep.value(1); true
                    }
                    readerMode.usesPages && !showChromeBlocked &&
                        event.key in setOf(Key.DirectionLeft, Key.PageUp) -> {
                        pageStep.value(-1); true
                    }
                    else -> false
                }
            },
    ) {
        Box(Modifier.fillMaxSize()) {
            when (readerMode) {
            DesktopReaderMode.Scroll -> {
                ScrollReader(
                    book = book,
                    parsed = displayParsed,
                    settings = settings,
                    bookFile = bookFile,
                    items = items,
                    listState = listState,
                    jumpRequest = jumpRequest,
                    jumpTarget = jumpTarget,
                    onPosition = {
                        position = it
                        percent = parsed.percentAt(it)
                        jumpTarget = it
                    },
                    onNote = ::openNote,
                    onQuote = { pos, text -> addQuote(pos, text) },
                    onPhotoQuote = ::openPhotoQuote,
                    onBookmark = { pos -> requestAddBookmark(pos) },
                    onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
                    onTranslate = ::translate,
                    selection = selection,
                    selectionRegistry = selectionRegistry,
                    searchQuery = searchQuery,
                    quotes = bookQuotes,
                    ttsSegment = tts.segment,
                    onSelectionStart = ::startSelection,
                    onSelectionChange = { selection = it },
                    onGlobalSelectionDrag = ::updateFreeSelection,
                    onGlobalSelectionDragEnd = {},
                    onClearSelection = ::handleReaderTap,
                    onImageOpen = { viewerImage = it },
                )
            }
            DesktopReaderMode.Pages -> {
                PageReader(
                    book = book,
                    parsed = displayParsed,
                    settings = settings,
                    bookFile = bookFile,
                    position = position,
                    jumpRequest = jumpRequest,
                    jumpTarget = jumpTarget,
                    onPosition = {
                        position = it
                        percent = parsed.percentAt(it)
                        jumpTarget = it
                    },
                    onNote = ::openNote,
                    registerStep = { pageStep.value = it },
                    onPageLabel = { pageLabel = it },
                    onQuote = { pos, text -> addQuote(pos, text) },
                    onPhotoQuote = ::openPhotoQuote,
                    onBookmark = { pos -> requestAddBookmark(pos) },
                    onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
                    onTranslate = ::translate,
                    selection = selection,
                    selectionRegistry = selectionRegistry,
                    searchQuery = searchQuery,
                    quotes = bookQuotes,
                    ttsSegment = tts.segment,
                    onSelectionStart = ::startSelection,
                    onSelectionChange = { selection = it },
                    onGlobalSelectionDrag = ::updateFreeSelection,
                    onGlobalSelectionDragEnd = {},
                    onClearSelection = ::handleReaderTap,
                    onPageTurn = {
                        chromeVisible = false
                        runCatching { focusRequester.requestFocus() }
                    },
                    onImageOpen = { viewerImage = it },
                )
            }
            DesktopReaderMode.Book -> {
                BookReader(
                    book = book,
                    parsed = displayParsed,
                    settings = settings,
                    bookFile = bookFile,
                    position = position,
                    jumpRequest = jumpRequest,
                    jumpTarget = jumpTarget,
                    bookmarks = bookBookmarks,
                    onPosition = {
                        position = it
                        percent = parsed.percentAt(it)
                        jumpTarget = it
                    },
                    onNote = ::openNote,
                    registerStep = { pageStep.value = it },
                    onPageLabel = { pageLabel = it },
                    onQuote = { pos, text -> addQuote(pos, text) },
                    onPhotoQuote = ::openPhotoQuote,
                    onBookmark = { pos -> requestAddBookmark(pos) },
                    onBookmarkRibbon = { panel = ReaderPanel.Bookmarks },
                    onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
                    onTranslate = ::translate,
                    selection = selection,
                    selectionRegistry = selectionRegistry,
                    searchQuery = searchQuery,
                    quotes = bookQuotes,
                    ttsSegment = tts.segment,
                    onSelectionStart = ::startSelection,
                    onSelectionChange = { selection = it },
                    onGlobalSelectionDrag = ::updateFreeSelection,
                    onGlobalSelectionDragEnd = {},
                    onClearSelection = ::handleReaderTap,
                    onPageTurn = {
                        chromeVisible = false
                        runCatching { focusRequester.requestFocus() }
                    },
                    onToggleFullscreen = onToggleFullscreen,
                    onImageOpen = { viewerImage = it },
                )
            }
            DesktopReaderMode.Rsvp -> {
                DesktopRsvpReader(
                    bookId = book.id,
                    parsed = displayParsed,
                    settings = settings,
                    jumpRequest = jumpRequest,
                    jumpTarget = jumpTarget,
                    controller = rsvpController,
                    pausedByModal = modalOpen,
                    topInset = if (chromeVisible) 56.dp else 0.dp,
                    onPosition = {
                        position = it
                        percent = parsed.percentAt(it)
                        jumpTarget = it
                    },
                    onSave = { pos -> persist(pos, false) },
                    onWpmChange = { wpm ->
                        state.updateReader { it.copy(rsvpWpm = wpm) }
                    },
                    onQuickSettings = { quickSettings = true },
                    onExit = {
                        persist(latestPosition, false)
                        state.closeBook()
                    },
                )
            }
            }

            if (!chromeVisible && readerMode != DesktopReaderMode.Rsvp &&
                (settings.fullscreenClock || settings.fullscreenProgress)
            ) {
                ReaderFullscreenOverlay(
                    settings = settings,
                    percent = percent,
                    onSeek = ::seek,
                    onDesk = readerMode == DesktopReaderMode.Book,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (selectedText.isNotBlank()) {
                DesktopSelectionActionBar(
                    colorNames = quoteColorNames(state),
                    onCopy = {
                        clipboard.setText(AnnotatedString(selectedText))
                        clearSelection()
                    },
                    onQuote = ::saveQuoteFromSelection,
                    onTranslate = {
                        clearSelection()
                        translate(selectedText)
                    },
                    onShare = {
                        shareTextToFile(state, selectedText, "quote_${book.id.take(8)}.txt")
                        clearSelection()
                    },
                    onDismiss = ::clearSelection,
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = if (chromeVisible) 96.dp else 16.dp)
                        .padding(horizontal = 12.dp),
                )
            }

            if (tts.active) {
                TtsBar(
                    player = tts,
                    settings = settings,
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = if (chromeVisible) 64.dp else 8.dp),
                ) { speed -> state.updateReader { it.copy(ttsSpeed = speed) } }
            }

            if (chromeVisible) {
                ReaderTopBar(
                    state = state,
                    book = book,
                    chapter = chapterTitle(position.chapterIndex),
                    mode = readerMode,
                    bookmarked = bookBookmarks.any {
                        it.position.chapterIndex == position.chapterIndex &&
                            it.position.paragraphIndex == position.paragraphIndex
                    },
                    onPanel = { panel = it },
                    onSettings = { fullSettings = true },
                    onQuickSettings = { quickSettings = true },
                    fullscreen = windowFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onSync = { state.syncNow(book) },
                    onSetMode = ::setMode,
                    onTts = { tts.toggle(book.id, displayParsed, position, settings) { goTo(it) } },
                    ttsActive = tts.active,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                if (readerMode != DesktopReaderMode.Rsvp) {
                    ReaderBottomBar(
                        chapter = chapterTitle(position.chapterIndex),
                        percent = percent,
                        mode = readerMode,
                        pageLabel = pageLabel,
                        settings = settings,
                        onSeek = ::seek,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        when (panel) {
            ReaderPanel.Toc -> TocPanel(
                parsed = displayParsed,
                onDismiss = { panel = null },
                onSelect = { goTo(it); panel = null },
            )
            ReaderPanel.Search -> SearchPanel(
                parsed = displayParsed,
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onDismiss = { panel = null },
                onSelect = { match ->
                    goTo(BookPosition(match.chapterIndex, match.paragraphIndex, match.matchStart))
                    panel = null
                },
            )
            ReaderPanel.Quotes -> QuotesPanel(
                state = state,
                book = book,
                onDismiss = { panel = null },
                onJump = { goTo(it); panel = null },
                onDeleteQuote = { state.notesStore.removeQuote(book.id, it) },
            )
            ReaderPanel.Bookmarks -> BookmarksSheet(
                chapterTitles = parsed.chapters.map { it.title },
                bookmarks = bookBookmarks,
                onJump = { goTo(it); panel = null },
                onDeleteBookmark = { state.notesStore.removeBookmark(book.id, it) },
                onAddBookmark = {
                    val pos = position
                    val paragraph = parsed.chapters.getOrNull(pos.chapterIndex)
                        ?.paragraphs?.getOrNull(pos.paragraphIndex).orEmpty()
                    pendingBookmark = pos to bookmarkDefaultName(chapterTitle(pos.chapterIndex), paragraph)
                    panel = null
                },
                onUpdateBookmark = { updated -> state.notesStore.updateBookmark(book.id, updated) },
                onDismiss = { panel = null },
            )
            null -> Unit
        }

        viewerImage?.let { image ->
            DesktopImageViewer(
                book = book,
                bookFile = bookFile,
                image = image,
                onDismiss = { viewerImage = null },
            )
        }

        noteDialog?.let { note ->
            NoteDialog(note) { noteDialog = null }
        }
        translation?.let { value ->
            TranslationDialog(
                data = value,
                onTargetChange = { target ->
                    state.updateReader { it.copy(translationTarget = target) }
                    translateTo(value.source, target)
                },
                onShare = { text ->
                    shareTextToFile(state, text, "translation.txt")
                },
                onDismiss = { translation = null },
            )
        }
        photoCard?.let { card ->
            QuoteCardEditorDialog(
                state = state,
                initial = card,
                onDismiss = { photoCard = null },
                onSaved = { photoCard = null },
            )
        }

        pendingBookmark?.let { (pos, defaultName) ->
            BookmarkEditDialog(
                title = "Новая закладка",
                defaultName = defaultName,
                onConfirm = { name, comment ->
                    confirmAddBookmark(pos, name, comment)
                    pendingBookmark = null
                },
                onDismiss = { pendingBookmark = null },
            )
        }

        // Полноценные настройки поверх читалки: сама книга остаётся открытой
        // и не пересчитывает страницы при возврате.
        if (fullSettings) {
            Surface(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
                color = MaterialTheme.colorScheme.background,
            ) {
                SettingsScreen(state, onBack = { fullSettings = false })
            }
        }
        if (quickSettings) {
            ReaderSettingsPanel(state) { quickSettings = false }
        }
    }
}

@Composable
private fun ReaderTopBar(
    state: AppState,
    book: Book,
    chapter: String,
    mode: DesktopReaderMode,
    bookmarked: Boolean,
    onPanel: (ReaderPanel) -> Unit,
    onSettings: () -> Unit,
    onQuickSettings: () -> Unit,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onSync: () -> Unit,
    onSetMode: (DesktopReaderMode) -> Unit,
    onTts: () -> Unit,
    ttsActive: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { state.closeBook() }) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "В библиотеку")
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(
                chapter,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { onPanel(ReaderPanel.Toc) }) {
            Icon(Icons.Outlined.List, contentDescription = "Оглавление")
        }
        IconButton(onClick = { onPanel(ReaderPanel.Search) }) {
            Icon(Icons.Outlined.Search, contentDescription = "Поиск по книге")
        }
        IconButton(onClick = { onPanel(ReaderPanel.Bookmarks) }) {
            Icon(
                if (bookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                contentDescription = "Закладки",
                tint = if (bookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (mode != DesktopReaderMode.Rsvp) {
            IconButton(onClick = onTts) {
                Icon(
                    Icons.Outlined.RecordVoiceOver,
                    contentDescription = "Озвучка",
                    tint = if (ttsActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        IconButton(onClick = { onPanel(ReaderPanel.Quotes) }) {
            Icon(Icons.Outlined.FormatQuote, contentDescription = "Цитаты книги")
        }
        IconButton(onClick = onSync) {
            Icon(Icons.Outlined.Sync, contentDescription = "Синхронизировать прогресс")
        }
        Box {
            var modeMenu by remember { mutableStateOf(false) }
            IconButton(onClick = { modeMenu = true }) {
                Icon(
                    Icons.Outlined.AutoStories,
                    contentDescription = "Режим чтения: ${mode.label}",
                )
            }
            DropdownMenu(
                expanded = modeMenu,
                onDismissRequest = { modeMenu = false },
            ) {
                DesktopReaderMode.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            modeMenu = false
                            onSetMode(option)
                        },
                        trailingIcon = {
                            if (option == mode) {
                                Icon(Icons.Outlined.Check, contentDescription = "Выбрано")
                            }
                        },
                    )
                }
            }
        }
        IconButton(onClick = onQuickSettings) {
            Icon(Icons.Outlined.FormatSize, contentDescription = "Шрифт и оформление")
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Outlined.Tune, contentDescription = "Настройки")
        }
        IconButton(onClick = onToggleFullscreen) {
            Icon(
                if (fullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                contentDescription = if (fullscreen) "Выйти из полноэкранного режима" else "Полноэкранный режим",
            )
        }
    }
}

@Composable
private fun ReaderBottomBar(
    chapter: String,
    percent: Float,
    mode: DesktopReaderMode,
    pageLabel: String? = null,
    settings: ReaderSettings,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clock = rememberClock()
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (settings.showStatus) {
                Text(
                    chapter,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (pageLabel != null && settings.progressDisplay == ProgressDisplay.Percent) {
                    Text(
                        pageLabel,
                        modifier = Modifier.padding(horizontal = 12.dp),
                        maxLines = 1,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (settings.showClock) {
                Text(
                    clock,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    maxLines = 1,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (settings.showProgress) {
                val progressText = if (
                    settings.progressDisplay == ProgressDisplay.Pages && pageLabel != null
                ) {
                    pageLabel
                } else {
                    formatPercent(percent)
                }
                Text(
                    "$progressText · ${mode.label.lowercase()}",
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (settings.showProgress) {
            SeekableProgressBar(percent, onSeek, Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun rememberClock(): String {
    var time by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            time = LocalTime.now()
            delay(1000L)
        }
    }
    return time.format(DateTimeFormatter.ofPattern("HH:mm"))
}

/** Часы и прогресс поверх текста в полноэкранном режиме. */
@Composable
private fun ReaderFullscreenOverlay(
    settings: ReaderSettings,
    percent: Float,
    onSeek: (Float) -> Unit,
    onDesk: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val clock = rememberClock()
    val overlayText = if (onDesk) Color(0xFFF0E2CD).copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
    val barTrack = if (onDesk) Color.White.copy(alpha = 0.20f) else null
    val barProgress = if (onDesk) Color(0xFFD8B783) else null
    Box(modifier) {
        if (settings.fullscreenClock) {
            Text(
                clock,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
                style = MaterialTheme.typography.labelLarge,
                color = overlayText,
            )
        }
        if (settings.fullscreenProgress) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    formatPercent(percent),
                    style = MaterialTheme.typography.labelLarge,
                    color = overlayText,
                )
                SeekableProgressBar(
                    percent,
                    onSeek,
                    Modifier.padding(top = 6.dp),
                    trackColor = barTrack,
                    progressColor = barProgress,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Режим прокрутки
// ---------------------------------------------------------------------------------------------

private fun flattenBook(book: ParsedBook): List<ReaderItem> {
    val result = ArrayList<ReaderItem>()
    book.chapters.forEachIndexed { chapterIndex, chapter ->
        chapter.title?.takeIf { it.isNotBlank() }?.let { title ->
            result += ReaderItem.Header(chapterIndex, title)
        }
        val imagesByParagraph = chapter.images.groupBy { it.afterParagraph }
        chapter.paragraphs.forEachIndexed { index, paragraph ->
            result += ReaderItem.Paragraph(chapterIndex, index, paragraph)
            imagesByParagraph[index]?.forEach { image ->
                result += ReaderItem.Picture(chapterIndex, index, image)
            }
        }
        imagesByParagraph.filterKeys { it > chapter.paragraphs.lastIndex }.values.flatten().forEach { image ->
            result += ReaderItem.Picture(chapterIndex, chapter.paragraphs.lastIndex.coerceAtLeast(0), image)
        }
    }
    return result
}

private fun List<ReaderItem>.indexOfPosition(position: BookPosition): Int {
    val found = indexOfFirst { item ->
        item.chapter == position.chapterIndex && when (item) {
            is ReaderItem.Header -> position.paragraphIndex == 0
            is ReaderItem.Paragraph -> item.index >= position.paragraphIndex
            is ReaderItem.Picture -> item.after >= position.paragraphIndex
        }
    }
    return if (found >= 0) found else 0
}

private fun ReaderItem.positionOf(): BookPosition = when (this) {
    is ReaderItem.Header -> BookPosition(chapter, 0)
    is ReaderItem.Paragraph -> BookPosition(chapter, index)
    is ReaderItem.Picture -> BookPosition(chapter, after)
}

@Composable
private fun ScrollReader(
    book: Book,
    parsed: ParsedBook,
    settings: ReaderSettings,
    bookFile: java.io.File,
    items: List<ReaderItem>,
    listState: LazyListState,
    jumpRequest: Int,
    jumpTarget: BookPosition,
    onPosition: (BookPosition) -> Unit,
    onNote: (NoteLink) -> Unit,
    onQuote: (BookPosition, String) -> Unit,
    onPhotoQuote: (BookPosition, String) -> Unit,
    onBookmark: (BookPosition) -> Unit,
    onCopy: (String) -> Unit,
    onTranslate: (String) -> Unit,
    selection: ReaderSelection?,
    selectionRegistry: SelectionRegistry,
    searchQuery: String,
    quotes: List<Quote>,
    ttsSegment: TtsSegment?,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onGlobalSelectionDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    onClearSelection: () -> Unit,
    onImageOpen: (ChapterImage) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }

    // Однократное восстановление позиции при открытии.
    LaunchedEffect(Unit) {
        listState.scrollToItem(items.indexOfPosition(jumpTarget))
        ready = true
    }
    // Переходы из оглавления/поиска/заметок.
    LaunchedEffect(jumpRequest) {
        if (jumpRequest > 0) {
            scope.launch { listState.animateScrollToItem(items.indexOfPosition(jumpTarget)) }
        }
    }
    LaunchedEffect(listState, items, ready) {
        if (!ready) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { index ->
                items.getOrNull(index)?.let { onPosition(it.positionOf()) }
            }
    }

    val bodyStyle = readerTextStyle(settings)
    val headingColor = MaterialTheme.colorScheme.primary
    val containerWidth = 760.dp
    val currentOnClearSelection by rememberUpdatedState(onClearSelection)

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnClearSelection() })
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = containerWidth).fillMaxHeight(),
            contentPadding = PaddingValues(
                start = settings.pageMarginHorizontal.dp,
                end = settings.pageMarginHorizontal.dp,
                top = settings.pageMarginVertical.dp,
                bottom = 56.dp,
            ),
        ) {
            items(items) { item ->
                when (item) {
                    is ReaderItem.Header -> {
                        val titleIndex = com.reader.app.ui.TITLE_PARAGRAPH_INDEX
                        val binding = remember(item.chapter, item.title, selectionRegistry) {
                            ReaderTextSelectionBinding(
                                registry = selectionRegistry,
                                key = "scroll:${item.chapter}:title",
                                rangeStart = BookPosition(item.chapter, titleIndex, 0),
                                rangeEnd = BookPosition(item.chapter, titleIndex, item.title.length),
                                toPosition = { offset -> BookPosition(item.chapter, titleIndex, offset) },
                                toLocalOffset = { position ->
                                    if (position.chapterIndex == item.chapter &&
                                        position.paragraphIndex == titleIndex
                                    ) {
                                        position.offset
                                    } else {
                                        null
                                    }
                                },
                            )
                        }
                        val localSelection = remember(selection, item.chapter, item.title) {
                            selection?.localRange(item.chapter, titleIndex, item.title.length)
                        }
                        val quoteHighlights = remember(quotes, item.chapter, item.title) {
                            quotes.mapNotNull { quote ->
                                quote.rangeInParagraph(item.chapter, titleIndex, item.title)
                                    ?.let { QuoteHighlight(it, quote.displayColors) }
                            }
                        }
                        Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                            HorizontalDivider(Modifier.padding(bottom = 12.dp))
                            ParagraphView(
                                position = BookPosition(item.chapter, titleIndex),
                                plainText = item.title,
                                annotated = AnnotatedString(item.title),
                                style = bodyStyle.copy(
                                    fontSize = (settings.fontSizeSp * 1.3f).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = headingColor,
                                    textAlign = TextAlign.Center,
                                ),
                                spacing = settings.paragraphGap,
                                selectionRange = localSelection,
                                searchQuery = searchQuery,
                                quoteHighlights = quoteHighlights,
                                speechHighlight = null,
                                binding = binding,
                                onSelectionStart = onSelectionStart,
                                onSelectionChange = onSelectionChange,
                                onGlobalSelectionDrag = onGlobalSelectionDrag,
                                onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
                                onClearSelection = onClearSelection,
                                onNote = onNote,
                                onQuote = onQuote,
                                onPhotoQuote = onPhotoQuote,
                                onBookmark = onBookmark,
                                onCopy = onCopy,
                                onTranslate = onTranslate,
                            )
                        }
                    }
                    is ReaderItem.Paragraph -> {
                        val chapter = parsed.chapters.getOrNull(item.chapter)
                        val isHeading = chapter?.headingParagraphs?.contains(item.index) == true
                        val isFrontMatter = chapter?.frontMatterParagraphs?.contains(item.index) == true
                        val links = chapter?.noteLinks?.filter { it.paragraphIndex == item.index }.orEmpty()
                        val baseText = chapter?.annotatedParagraph(item.index, item.text) ?: AnnotatedString(item.text)
                        val annotated = buildParagraphText(item.text, links, settings.noteDisplay, baseText)
                        val binding = remember(item.chapter, item.index, item.text, selectionRegistry) {
                            ReaderTextSelectionBinding(
                                registry = selectionRegistry,
                                key = "scroll:${item.chapter}:${item.index}",
                                rangeStart = BookPosition(item.chapter, item.index, 0),
                                rangeEnd = BookPosition(item.chapter, item.index, item.text.length),
                                toPosition = { offset -> BookPosition(item.chapter, item.index, offset) },
                                toLocalOffset = { position ->
                                    if (position.chapterIndex == item.chapter &&
                                        position.paragraphIndex == item.index
                                    ) {
                                        position.offset
                                    } else {
                                        null
                                    }
                                },
                            )
                        }
                        val localSelection = remember(selection, item.chapter, item.index, item.text) {
                            selection?.localRange(item.chapter, item.index, item.text.length)
                        }
                        val quoteHighlights = remember(quotes, item.chapter, item.index, item.text) {
                            quotes.mapNotNull { quote ->
                                quote.rangeInParagraph(item.chapter, item.index, item.text)
                                    ?.let { QuoteHighlight(it, quote.displayColors) }
                            }
                        }
                        val speechHighlight = remember(ttsSegment, item.chapter, item.index, item.text) {
                            val seg = ttsSegment ?: return@remember null
                            if (seg.isNote || seg.chapterIndex != item.chapter || seg.paragraphIndex != item.index) {
                                null
                            } else {
                                val from = seg.startOffset.coerceIn(0, item.text.length)
                                val to = seg.endOffset.coerceIn(from, item.text.length)
                                if (from < to) from until to else null
                            }
                        }
                        ParagraphView(
                            position = BookPosition(item.chapter, item.index),
                            plainText = item.text,
                            annotated = annotated,
                            style = when {
                                isFrontMatter -> bodyStyle.copy(
                                    fontSize = (settings.fontSizeSp * 1.2f).sp,
                                    textAlign = TextAlign.Center,
                                )
                                isHeading -> bodyStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = headingColor,
                                    textAlign = TextAlign.Center,
                                )
                                else -> bodyStyle.copy(
                                    textIndent = if (settings.firstLineIndent) androidx.compose.ui.text.style.TextIndent(20.sp) else androidx.compose.ui.text.style.TextIndent.None,
                                )
                            },
                            spacing = settings.paragraphGap,
                            selectionRange = localSelection,
                            searchQuery = searchQuery,
                            quoteHighlights = quoteHighlights,
                            speechHighlight = speechHighlight,
                            binding = binding,
                            onSelectionStart = onSelectionStart,
                            onSelectionChange = onSelectionChange,
                            onGlobalSelectionDrag = onGlobalSelectionDrag,
                            onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
                            onClearSelection = onClearSelection,
                            onNote = onNote,
                            onQuote = onQuote,
                            onPhotoQuote = onPhotoQuote,
                            onBookmark = onBookmark,
                            onCopy = onCopy,
                            onTranslate = onTranslate,
                        )
                    }
                    is ReaderItem.Picture -> {
                        BookPicture(book, bookFile, item.image) { onImageOpen(item.image) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParagraphView(
    position: BookPosition,
    plainText: String,
    annotated: AnnotatedString,
    style: TextStyle,
    spacing: Int,
    selectionRange: IntRange?,
    searchQuery: String,
    quoteHighlights: List<QuoteHighlight>,
    speechHighlight: IntRange?,
    binding: ReaderTextSelectionBinding,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onGlobalSelectionDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    onClearSelection: () -> Unit,
    onNote: (NoteLink) -> Unit,
    onQuote: (BookPosition, String) -> Unit,
    onPhotoQuote: (BookPosition, String) -> Unit,
    onBookmark: (BookPosition) -> Unit,
    onCopy: (String) -> Unit,
    onTranslate: (String) -> Unit,
) {
    val plain = annotated.text

    @OptIn(ExperimentalFoundationApi::class)
    ContextMenuArea(
        items = {
            listOf(
                ContextMenuItem("Цитата") { onQuote(position, plain) },
                ContextMenuItem("Фотоцитата") { onPhotoQuote(position, plain) },
                ContextMenuItem("Закладка") { onBookmark(position) },
                ContextMenuItem("Копировать") { onCopy(plain) },
                ContextMenuItem("Перевести") { onTranslate(plain) },
            )
        },
    ) {
        DesktopSelectableText(
            text = annotated,
            plainText = plainText,
            style = style,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = (4 + spacing * 4).dp),
            selectionRange = selectionRange,
            searchQuery = searchQuery,
            quoteHighlights = quoteHighlights,
            speechHighlight = speechHighlight,
            binding = binding,
            onSelectionStart = onSelectionStart,
            onSelectionChange = onSelectionChange,
            onGlobalSelectionDrag = onGlobalSelectionDrag,
            onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
            noteTag = NOTE_TAG,
            onNote = { value -> onNote(noteFromAnnotation(value)) },
            onTap = onClearSelection,
        )
    }
}

/** Стилизует и размечает маркеры примечаний в тексте (сами маркеры уже подготовлены withNoteDisplay). */
private fun buildParagraphText(
    text: String,
    links: List<NoteLink>,
    display: NoteDisplay,
    base: AnnotatedString = AnnotatedString(text),
): AnnotatedString {
    if (links.isEmpty() || display == NoteDisplay.Hidden) return base
    val superscript = display == NoteDisplay.Superscript
    return buildAnnotatedString {
        append(base)
        links.forEach { link ->
            val start = link.start.coerceIn(0, text.length)
            val end = link.end.coerceIn(start, text.length)
            if (end > start) {
                addStringAnnotation(NOTE_TAG, encodeNoteForUi(link), start, end)
                addStyle(
                    SpanStyle(
                        color = NoteLinkColor,
                        baselineShift = if (superscript) BaselineShift.Superscript else null,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.Medium,
                    ),
                    start,
                    end,
                )
            }
        }
    }
}

private fun encodeNoteForUi(link: NoteLink): String =
    link.target + "\u0001" + (link.noteText ?: "")

private fun noteFromAnnotation(value: String): NoteLink {
    val target = value.substringBefore('\u0001')
    val noteText = value.substringAfter('\u0001').takeIf { it.isNotEmpty() }
    return NoteLink(0, 0, 0, target, noteText)
}

@Composable
private fun BookPicture(
    book: Book,
    bookFile: java.io.File,
    image: ChapterImage,
    maxHeight: androidx.compose.ui.unit.Dp = 560.dp,
    onOpen: (() -> Unit)? = null,
) {
    var bitmap by remember(image.sourceRef) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var monochromeInk by remember(image.sourceRef) { mutableStateOf(false) }
    LaunchedEffect(image.sourceRef) {
        val bytes = runCatching { BookImages.load(bookFile, book.format, image) }.getOrNull()
        bitmap = bytes?.let(::decodeImage)
        monochromeInk = bytes?.let(ImageInfo::isMonochromeInk) == true
    }
    val picture = bitmap ?: return
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val size = image.displaySizeDp(maxWidth, maxHeight)
        androidx.compose.foundation.Image(
            bitmap = picture,
            contentDescription = image.alt,
            modifier = Modifier.size(size.width, size.height),
            contentScale = ContentScale.Fit,
            colorFilter = if (monochromeInk) {
                ColorFilter.tint(MaterialTheme.colorScheme.onBackground, BlendMode.SrcIn)
            } else {
                null
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Постраничный режим
// ---------------------------------------------------------------------------------------------

private fun ReaderPage.toPosition(layouts: List<ChapterLayout>): BookPosition {
    val paragraph = layouts.getOrNull(chapterIndex)?.paragraphAt(chapterOffset) ?: 0
    return BookPosition(chapterIndex, paragraph, chapterOffset)
}

private fun List<ReaderPage>.indexOfPosition(layouts: List<ChapterLayout>, position: BookPosition): Int {
    val offset = layouts.getOrNull(position.chapterIndex)?.paragraphStarts?.getOrNull(position.paragraphIndex) ?: 0
    val found = indexOfFirst { it.chapterIndex == position.chapterIndex && it.chapterOffset >= offset }
    if (found >= 0) return found
    val chapterStart = indexOfFirst { it.chapterIndex == position.chapterIndex }
    return if (chapterStart >= 0) chapterStart else 0
}

@Composable
private fun PageReader(
    book: Book,
    parsed: ParsedBook,
    settings: ReaderSettings,
    bookFile: java.io.File,
    position: BookPosition,
    jumpRequest: Int,
    jumpTarget: BookPosition,
    onPosition: (BookPosition) -> Unit,
    onNote: (NoteLink) -> Unit,
    registerStep: ((Int) -> Unit) -> Unit,
    onPageLabel: (String?) -> Unit,
    onQuote: (BookPosition, String) -> Unit,
    onPhotoQuote: (BookPosition, String) -> Unit,
    onBookmark: (BookPosition) -> Unit,
    onCopy: (String) -> Unit,
    onTranslate: (String) -> Unit,
    selection: ReaderSelection?,
    selectionRegistry: SelectionRegistry,
    searchQuery: String,
    quotes: List<Quote>,
    ttsSegment: TtsSegment?,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onGlobalSelectionDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    onClearSelection: () -> Unit,
    onPageTurn: () -> Unit,
    onImageOpen: (ChapterImage) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val headingColor = MaterialTheme.colorScheme.primary
    val headingSize = (settings.fontSizeSp * 1.3f).sp
    val bodyStyle = readerTextStyle(settings)
    val currentPosition by rememberUpdatedState(position)
    val currentOnClearSelection by rememberUpdatedState(onClearSelection)
    val currentOnPageTurn by rememberUpdatedState(onPageTurn)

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
    // Для измерения строк важны стили ссылок на примечания: верхний индекс
    // делает строку выше, и без него текст на странице вылезал за нижнее поле.
    val measureTexts = remember(texts, parsed, layouts, settings.noteDisplay) {
        texts.mapIndexed { index, text ->
            text.withNoteLinkStyles(
                parsed.chapters.getOrNull(index),
                layouts.getOrNull(index),
                settings.noteDisplay,
            )
        }
    }
    val pageCache = remember { com.reader.app.ui.PageCache(com.reader.app.desktop.AppDirs.cachePages) }
    val lineCache = remember(settings.fontSizeSp, settings.lineHeight, settings.font, settings.fontWeight, settings.align) {
        ChapterLineCache(parsed.chapters.size)
    }

    var pages by remember { mutableStateOf<List<ReaderPage>>(emptyList()) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var paginating by remember { mutableStateOf(true) }
    val density = androidx.compose.ui.platform.LocalDensity.current

    // Плавное перелистывание: старый лист уезжает/поворачивается, новый приходит.
    var shownIndex by remember { mutableIntStateOf(0) }
    var outgoingIndex by remember { mutableStateOf<Int?>(null) }
    var direction by remember { mutableIntStateOf(1) }
    var knownPages by remember { mutableStateOf<List<ReaderPage>?>(null) }
    val turnProgress = remember { Animatable(1f) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (settings.twoColumnLandscape && maxWidth > maxHeight) 2 else 1
        val maxContentWidth = if (columns == 2) 1300.dp else 760.dp
        val gutter = if (columns == 2) 24.dp else 0.dp
        val columnWidth = (
            minOf(maxWidth, maxContentWidth) -
                settings.pageMarginHorizontal.dp * 2 -
                gutter * (columns - 1).toFloat()
            ) / columns
        val widthPx = with(density) {
            columnWidth.coerceAtLeast(1.dp).roundToPx().coerceAtLeast(1)
        }
        val heightPx = with(density) {
            (maxHeight - settings.pageMarginVertical.dp * 2).roundToPx().coerceAtLeast(1)
        }
        val spreads = remember(pages, columns) { buildPageSpreads(pages, columns) }
        val currentSpreadIndex = remember(spreads, pages, pageIndex) {
            pageToSpreadIndex(pages, spreads).getOrElse(pageIndex) { 0 }
        }

        // Для двух колонок плавное перелистывание отключаем: разворот
        // перерисовывается целиком, без анимации отдельного листа.
        LaunchedEffect(pageIndex, paginating, pages, columns) {
            if (columns > 1) {
                shownIndex = pageIndex
                outgoingIndex = null
                turnProgress.snapTo(1f)
                return@LaunchedEffect
            }
            if (knownPages !== pages) {
                knownPages = pages
                shownIndex = pageIndex
                outgoingIndex = null
                turnProgress.snapTo(1f)
                return@LaunchedEffect
            }
            val old = shownIndex
            if (pageIndex == old) return@LaunchedEffect
            if (paginating || old !in pages.indices || pageIndex !in pages.indices) {
                shownIndex = pageIndex
                outgoingIndex = null
                turnProgress.snapTo(1f)
                return@LaunchedEffect
            }
            direction = if (pageIndex > old) 1 else -1
            outgoingIndex = old
            shownIndex = pageIndex
            turnProgress.snapTo(0f)
            turnProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(if (settings.pageTurn == PageTurn.Flip) 320 else 220),
            )
            outgoingIndex = null
        }

        LaunchedEffect(widthPx, heightPx, texts, measureTexts, bodyStyle) {
            paginating = true
            pages = emptyList()
            val anchorPosition = currentPosition
            val anchorOffset = layouts.getOrNull(anchorPosition.chapterIndex)
                ?.paragraphStarts?.getOrNull(anchorPosition.paragraphIndex) ?: 0
            val bookId = book.id
            val fingerprint = pageFingerprint(
                bookId = bookId,
                fileSize = bookFile.length(),
                fileModified = bookFile.lastModified(),
                settings = settings,
                width = widthPx,
                height = heightPx,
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
                        height = heightPx,
                        lineCache = lineCache,
                        measureLines = { index, text ->
                            measureChapterLines(measureTexts.getOrNull(index) ?: text, measurer, widthPx, bodyStyle)
                        },
                        anchor = anchorPosition.chapterIndex to anchorOffset,
                        hyphenate = settings.hyphenation,
                        imageHeightPx = { image ->
                            val maxHeight = attachedImageMaxHeight((heightPx / density.density).dp)
                            with(density) {
                                image.displaySizeDp(columnWidth, maxHeight).height.roundToPx()
                            }
                        },
                        imageSpacingPx = with(density) { AttachedImageSpacing.roundToPx() },
                    )
                }.also { computed ->
                    PageMemoryCache.put(fingerprint, computed)
                    withContext(Dispatchers.IO) {
                        pageCache.write(bookId, fingerprint, computed.map { it.toCachedPage() })
                    }
                }
            }
            val targetIndex = result.indexOfPosition(layouts, anchorPosition)
            pageIndex = targetIndex
            pages = result
            paginating = false
            result.getOrNull(targetIndex)?.let { onPosition(it.toPosition(layouts)) }
            onPageLabel("${targetIndex + 1} / ${result.size}")
        }

        LaunchedEffect(jumpRequest) {
            if (pages.isNotEmpty()) {
                pageIndex = pages.indexOfPosition(layouts, jumpTarget)
                pages.getOrNull(pageIndex)?.let { onPosition(it.toPosition(layouts)) }
            }
        }

        LaunchedEffect(pages, pageIndex, paginating, spreads, currentSpreadIndex) {
            onPageLabel(
                if (paginating || pages.isEmpty()) {
                    null
                } else {
                    val spread = spreads.getOrNull(currentSpreadIndex)
                    when {
                        spread == null -> null
                        spread.pages.size > 1 ->
                            "${spread.startIndex + 1}–${spread.startIndex + spread.pages.size} / ${pages.size}"
                        else -> "${spread.startIndex + 1} / ${pages.size}"
                    }
                },
            )
        }

        DisposableEffect(Unit) {
            onDispose { onPageLabel(null) }
        }

        fun step(delta: Int) {
            if (pages.isEmpty() || spreads.isEmpty()) return
            val current = pageToSpreadIndex(pages, spreads).getOrElse(pageIndex) { 0 }
            val next = (current + delta).coerceIn(0, spreads.lastIndex)
            if (next == current) return
            pageIndex = spreads[next].startIndex
            onPosition(pages[pageIndex].toPosition(layouts))
            currentOnPageTurn()
        }

        LaunchedEffect(layouts, onPosition, spreads) {
            registerStep { delta ->
                if (pages.isNotEmpty() && spreads.isNotEmpty()) {
                    val current = pageToSpreadIndex(pages, spreads).getOrElse(pageIndex) { 0 }
                    val next = (current + delta).coerceIn(0, spreads.lastIndex)
                    if (next == current) return@registerStep
                    pageIndex = spreads[next].startIndex
                    onPosition(pages[pageIndex].toPosition(layouts))
                    currentOnPageTurn()
                }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { currentOnClearSelection() })
                },
        ) {
            if (paginating && pages.isEmpty()) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LinearProgressIndicator(Modifier.widthIn(max = 220.dp))
                    Text("Разбиваем на страницы…", modifier = Modifier.padding(top = 10.dp))
                }
            } else {
                val edgeWidth = settings.pageMarginHorizontal.dp + 48.dp
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PageTurnEdge(
                        direction = -1,
                        enabled = currentSpreadIndex > 0,
                        onClick = { step(-1) },
                        modifier = Modifier.width(edgeWidth).fillMaxHeight(),
                    )
                    BoxWithConstraints(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(vertical = settings.pageMarginVertical.dp),
                    ) {
                        if (columns > 1) {
                            val spread = spreads.getOrNull(currentSpreadIndex)
                            if (spread != null) {
                                val imageSpread = spread.pages.size == 1 && spread.pages[0].image != null
                                Row(
                                    Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(gutter),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    spread.pages.forEach { page ->
                                        PageLeaf(
                                            page = page,
                                            pagePosition = page.toPosition(layouts),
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
                                            onSelectionStart = onSelectionStart,
                                            onSelectionChange = onSelectionChange,
                                            onGlobalSelectionDrag = onGlobalSelectionDrag,
                                            onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
                                            onClearSelection = onClearSelection,
                                            onImageOpen = onImageOpen,
                                            onNote = onNote,
                                            onQuote = onQuote,
                                            onPhotoQuote = onPhotoQuote,
                                            onBookmark = onBookmark,
                                            onCopy = onCopy,
                                            onTranslate = onTranslate,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                        )
                                    }
                                    if (!imageSpread) {
                                        repeat(2 - spread.pages.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        } else {
                        val areaWidth = constraints.maxWidth.toFloat()
                        val progress = turnProgress.value
                        val flip = settings.pageTurn == PageTurn.Flip
                        val flipOrigin = if (direction > 0) TransformOrigin(0f, 0.5f) else TransformOrigin(1f, 0.5f)
                        // Перелистывание идёт по очереди: старый лист складывается и исчезает,
                        // затем из-за корешка появляется новый. Сдвиг оставляет плавный обмен.
                        outgoingIndex?.takeIf { !flip || progress <= 0.5f }?.let { oldIndex ->
                            pages.getOrNull(oldIndex)?.let { oldPage ->
                                PageLeaf(
                                    page = oldPage,
                                    pagePosition = oldPage.toPosition(layouts),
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
                                    onSelectionStart = onSelectionStart,
                                    onSelectionChange = onSelectionChange,
                                    onGlobalSelectionDrag = onGlobalSelectionDrag,
                                    onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
                                    onClearSelection = onClearSelection,
                                    onImageOpen = onImageOpen,
                                    onNote = onNote,
                                    onQuote = onQuote,
                                    onPhotoQuote = onPhotoQuote,
                                    onBookmark = onBookmark,
                                    onCopy = onCopy,
                                    onTranslate = onTranslate,
                                    modifier = Modifier.fillMaxSize().graphicsLayer {
                                        if (flip) {
                                            transformOrigin = flipOrigin
                                            rotationY = -direction * (progress / 0.5f).coerceIn(0f, 1f) * 90f
                                            cameraDistance = 12f * density.density
                                            alpha = (1f - (progress / 0.5f).coerceIn(0f, 1f)).coerceAtLeast(0.15f)
                                        } else {
                                            translationX = -direction * progress * areaWidth
                                        }
                                    },
                                )
                            }
                        }
                        if (!flip || progress >= 0.5f) pages.getOrNull(shownIndex)?.let { currentPage ->
                            val appear = if (flip) ((progress - 0.5f) / 0.5f).coerceIn(0f, 1f) else 1f
                            PageLeaf(
                                page = currentPage,
                                pagePosition = currentPage.toPosition(layouts),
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
                                onSelectionStart = onSelectionStart,
                                onSelectionChange = onSelectionChange,
                                onGlobalSelectionDrag = onGlobalSelectionDrag,
                                onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
                                onClearSelection = onClearSelection,
                                onImageOpen = onImageOpen,
                                onNote = onNote,
                                onQuote = onQuote,
                                onPhotoQuote = onPhotoQuote,
                                onBookmark = onBookmark,
                                onCopy = onCopy,
                                onTranslate = onTranslate,
                                modifier = Modifier.fillMaxSize().graphicsLayer {
                                    if (flip) {
                                        transformOrigin = flipOrigin
                                        rotationY = direction * (1f - appear) * 90f
                                        cameraDistance = 12f * density.density
                                        alpha = appear.coerceAtLeast(0.15f)
                                    } else {
                                        translationX = direction * (1f - progress) * areaWidth
                                    }
                                },
                            )
                        }
                        }
                    }
                    PageTurnEdge(
                        direction = 1,
                        enabled = currentSpreadIndex < spreads.lastIndex,
                        onClick = { step(1) },
                        modifier = Modifier.width(edgeWidth).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

/** Полоса у края страницы: тап в любом её месте перелистывает книгу. */
@Composable
private fun PageTurnEdge(
    direction: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
    }
    Box(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (direction < 0) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight,
            contentDescription = if (direction < 0) "Назад" else "Вперёд",
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun PageLeaf(
    page: ReaderPage,
    pagePosition: BookPosition,
    book: Book,
    bookFile: java.io.File,
    layouts: List<ChapterLayout>,
    parsed: ParsedBook,
    settings: ReaderSettings,
    bodyStyle: TextStyle,
    selection: ReaderSelection?,
    selectionRegistry: SelectionRegistry,
    searchQuery: String,
    quotes: List<Quote>,
    ttsSegment: TtsSegment?,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onGlobalSelectionDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    onClearSelection: () -> Unit,
    onImageOpen: (ChapterImage) -> Unit,
    onNote: (NoteLink) -> Unit,
    onQuote: (BookPosition, String) -> Unit,
    onPhotoQuote: (BookPosition, String) -> Unit,
    onBookmark: (BookPosition) -> Unit,
    onCopy: (String) -> Unit,
    onTranslate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (page.image != null) {
        BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            BookPicture(
                book = book,
                bookFile = bookFile,
                image = page.image,
                maxHeight = maxHeight,
                onOpen = { onImageOpen(page.image) },
            )
        }
    } else {
        val layout = layouts.getOrNull(page.chapterIndex)
        val paragraphs = parsed.chapters.getOrNull(page.chapterIndex)?.paragraphs
        val binding = remember(page, layouts, parsed, selectionRegistry) {
            val l = layout
            val ps = paragraphs
            if (l == null || ps == null) {
                null
            } else {
                ReaderTextSelectionBinding(
                    registry = selectionRegistry,
                    key = "page:${page.chapterIndex}:${page.chapterOffset}",
                    rangeStart = chapterOffsetToPosition(page.chapterIndex, l, ps, page.chapterOffset),
                    rangeEnd = chapterOffsetToPosition(
                        page.chapterIndex,
                        l,
                        ps,
                        page.chapterOffset + page.content.length,
                    ),
                    toPosition = { offset ->
                        chapterOffsetToPosition(
                            page.chapterIndex,
                            l,
                            ps,
                            page.chapterOffset + offset.coerceIn(0, page.content.length),
                        )
                    },
                    toLocalOffset = { position ->
                        if (position.chapterIndex == page.chapterIndex) {
                            val local = chapterTextOffset(position, l) - page.chapterOffset
                            if (local in 0..page.content.length) local else null
                        } else {
                            null
                        }
                    },
                )
            }
        }
        val localSelection = remember(selection, page, layout, paragraphs) {
            if (selection != null && layout != null && paragraphs != null) {
                selection.localRangeOnPage(
                    page.chapterIndex,
                    page.chapterOffset,
                    page.content.length,
                    layout,
                    paragraphs,
                )
            } else {
                null
            }
        }
        val quoteHighlights = remember(quotes, page, layouts, parsed) {
            val chapter = parsed.chapters.getOrNull(page.chapterIndex) ?: return@remember emptyList()
            val l = layouts.getOrNull(page.chapterIndex) ?: return@remember emptyList()
            val pageStart = page.chapterOffset
            val pageEnd = pageStart + page.content.length
            if (pageEnd <= pageStart) return@remember emptyList()
            val spans = l.paragraphSpans(chapter)
            quotes.flatMap { quote ->
                val ranges = mutableListOf<IntRange>()
                for (span in spans) {
                    val local = quote.rangeInParagraph(
                        page.chapterIndex,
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
                ranges.map { QuoteHighlight(it, quote.displayColors) }
            }
        }
        val speechHighlight = remember(ttsSegment, page, layouts, parsed) {
            val seg = ttsSegment ?: return@remember null
            if (seg.isNote || seg.chapterIndex != page.chapterIndex) return@remember null
            val l = layouts.getOrNull(page.chapterIndex) ?: return@remember null
            val ps = parsed.chapters.getOrNull(page.chapterIndex)?.paragraphs ?: return@remember null
            val start = chapterTextOffset(
                BookPosition(seg.chapterIndex, seg.paragraphIndex, seg.startOffset),
                l,
            ) - page.chapterOffset
            val end = chapterTextOffset(
                BookPosition(seg.chapterIndex, seg.paragraphIndex, seg.endOffset),
                l,
            ) - page.chapterOffset
            val from = start.coerceIn(0, page.content.length)
            val to = end.coerceIn(from, page.content.length)
            if (from < to) from until to else null
        }
        @OptIn(ExperimentalFoundationApi::class)
        BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
            val attachedMaxHeight = attachedImageMaxHeight(maxHeight)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                page.headerImages.forEach { attached ->
                    BookPicture(
                        book = book,
                        bookFile = bookFile,
                        image = attached,
                        maxHeight = attachedMaxHeight,
                        onOpen = { onImageOpen(attached) },
                    )
                }
                ContextMenuArea(
                    items = {
                        listOf(
                            ContextMenuItem("Цитата") { onQuote(pagePosition, page.content.text) },
                            ContextMenuItem("Фотоцитата") { onPhotoQuote(pagePosition, page.content.text) },
                            ContextMenuItem("Закладка") { onBookmark(pagePosition) },
                            ContextMenuItem("Копировать") { onCopy(page.content.text) },
                            ContextMenuItem("Перевести") { onTranslate(page.content.text) },
                        )
                    },
                ) {
                    PageText(
                        page = page,
                        chapter = parsed.chapters.getOrNull(page.chapterIndex),
                        layout = layout,
                        settings = settings,
                        style = bodyStyle,
                        selectionRange = localSelection,
                        searchQuery = searchQuery,
                        quoteHighlights = quoteHighlights,
                        speechHighlight = speechHighlight,
                        binding = binding,
                        onSelectionStart = onSelectionStart,
                        onSelectionChange = onSelectionChange,
                        onGlobalSelectionDrag = onGlobalSelectionDrag,
                        onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
                        onClearSelection = onClearSelection,
                        onNote = onNote,
                    )
                }
                page.footerImages.forEach { attached ->
                    BookPicture(
                        book = book,
                        bookFile = bookFile,
                        image = attached,
                        maxHeight = attachedMaxHeight,
                        onOpen = { onImageOpen(attached) },
                    )
                }
            }
        }
    }
}

/** Ссылки примечаний страницы в координатах её текста. */
private fun pageNoteLinks(
    page: ReaderPage,
    layout: ChapterLayout?,
    chapter: ParsedBook.Chapter?,
): List<Pair<IntRange, NoteLink>> {
    if (chapter == null || layout == null) return emptyList()
    val pageStart = page.chapterOffset
    val pageEnd = pageStart + page.content.length
    return chapter.noteLinks.mapNotNull { link ->
        val paragraphStart = layout.paragraphStarts.getOrNull(link.paragraphIndex) ?: return@mapNotNull null
        val start = maxOf(paragraphStart + link.start, pageStart)
        val end = minOf(paragraphStart + link.end, pageEnd)
        if (end <= start) null else (start - pageStart until end - pageStart) to link
    }
}

@Composable
private fun PageText(
    page: ReaderPage,
    chapter: ParsedBook.Chapter?,
    layout: ChapterLayout?,
    settings: ReaderSettings,
    style: TextStyle,
    selectionRange: IntRange?,
    searchQuery: String,
    quoteHighlights: List<QuoteHighlight>,
    speechHighlight: IntRange?,
    binding: ReaderTextSelectionBinding?,
    onSelectionStart: (BookPosition, BookPosition) -> Unit,
    onSelectionChange: (ReaderSelection) -> Unit,
    onGlobalSelectionDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onGlobalSelectionDragEnd: () -> Unit,
    onClearSelection: () -> Unit,
    onNote: (NoteLink) -> Unit,
) {
    val links = remember(page, chapter, layout) { pageNoteLinks(page, layout, chapter) }
    val display = remember(page) { page.displayContent }
    val superscript = settings.noteDisplay == NoteDisplay.Superscript
    val annotated = remember(display, links, superscript) {
        buildAnnotatedString {
            append(display)
            links.forEach { (range, link) ->
                val start = range.first.coerceIn(0, length)
                val end = (range.last + 1).coerceIn(start, length)
                if (end > start) {
                    addStringAnnotation(NOTE_TAG, encodeNoteForUi(link), start, end)
                    addStyle(
                        SpanStyle(
                            color = NoteLinkColor,
                            baselineShift = if (superscript) BaselineShift.Superscript else null,
                            textDecoration = TextDecoration.Underline,
                            fontWeight = FontWeight.Medium,
                        ),
                        start,
                        end,
                    )
                }
            }
        }
    }
    DesktopSelectableText(
        text = annotated,
        plainText = display.text,
        style = style,
        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
        selectionRange = selectionRange,
        searchQuery = searchQuery,
        quoteHighlights = quoteHighlights,
        speechHighlight = speechHighlight,
        binding = binding,
        onSelectionStart = onSelectionStart,
        onSelectionChange = onSelectionChange,
        onGlobalSelectionDrag = onGlobalSelectionDrag,
        onGlobalSelectionDragEnd = onGlobalSelectionDragEnd,
        noteTag = NOTE_TAG,
        onNote = { value -> onNote(noteFromAnnotation(value)) },
        onTap = onClearSelection,
    )
}

/** Строка управления озвучкой над нижней панелью. */
@Composable
private fun TtsBar(
    player: DesktopTtsPlayer,
    settings: ReaderSettings,
    modifier: Modifier = Modifier,
    onSpeed: (Float) -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { player.previousChapter(settings) }) {
            Icon(Icons.Filled.SkipPrevious, contentDescription = "Предыдущая глава")
        }
        IconButton(onClick = { if (player.playing) player.pause() else player.resume() }) {
            Icon(
                if (player.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (player.playing) "Пауза" else "Продолжить",
            )
        }
        IconButton(onClick = { player.stop() }) {
            Icon(Icons.Filled.Stop, contentDescription = "Остановить озвучку")
        }
        IconButton(onClick = { player.nextChapter(settings) }) {
            Icon(Icons.Filled.SkipNext, contentDescription = "Следующая глава")
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                player.segment?.text ?: "Озвучка",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                when {
                    player.loading -> "Синтез речи…"
                    player.error != null -> player.error ?: ""
                    player.segment != null -> "Глава ${(player.segment?.chapterIndex ?: 0) + 1} · " +
                        if (player.playing) "играет" else "пауза"
                    else -> ""
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = if (player.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        DropdownPicker(
            value = settings.ttsSpeed,
            options = listOf(0.75f, 1f, 1.25f, 1.5f, 2f),
            label = { "%.2fx".format(it) },
            onSelect = onSpeed,
        )
        DropdownPicker(
            value = player.sleepTimerMinutes,
            options = listOf(0, 5, 10, 15, 20, 30, 45, 60, 90),
            label = { if (it == 0) "Таймер" else "$it мин" },
            onSelect = { player.setSleepTimer(it) },
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** Название режима для меню и строки состояния. */
internal val DesktopReaderMode.label: String
    get() = when (this) {
        DesktopReaderMode.Scroll -> "Прокрутка"
        DesktopReaderMode.Pages -> "Страницы"
        DesktopReaderMode.Book -> "Книга"
        DesktopReaderMode.Rsvp -> "RSVP"
    }

/** Имя закладки по умолчанию: глава, а если её нет — короткий фрагмент. */
private fun bookmarkDefaultName(chapterTitle: String?, text: String, limit: Int = 60): String {
    val title = chapterTitle?.trim().orEmpty()
    if (title.isNotEmpty()) return title
    val normalized = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    if (normalized.isEmpty()) return ""
    return if (normalized.length <= limit) normalized else normalized.take(limit).trimEnd() + "…"
}

/** Общий стиль текста книги по настройкам чтения. */
@Composable
internal fun readerTextStyle(settings: ReaderSettings): TextStyle = TextStyle(
    color = MaterialTheme.colorScheme.onBackground,
    fontFamily = settings.font.family,
    fontSize = settings.fontSizeSp.sp,
    lineHeight = (settings.fontSizeSp * settings.lineHeight).sp,
    fontWeight = settings.fontWeight.weight,
    textAlign = when (settings.align) {
        com.reader.app.data.ReaderAlign.Start -> TextAlign.Start
        com.reader.app.data.ReaderAlign.Justify -> TextAlign.Justify
        com.reader.app.data.ReaderAlign.Center -> TextAlign.Center
    },
)
