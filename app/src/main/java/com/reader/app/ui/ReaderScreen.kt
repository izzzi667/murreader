package com.reader.app.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.data.PageTurn
import com.reader.app.data.PaperTexture
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.data.ReadingMode
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

// ---------- Элементы режима прокрутки ----------

private enum class ItemKind { Heading, Paragraph, Spacer }

private data class ReaderItem(val text: String, val kind: ItemKind, val chapterIndex: Int)

private fun flatten(book: ParsedBook): Pair<List<ReaderItem>, List<IntRange>> {
    val items = mutableListOf<ReaderItem>()
    val ranges = mutableListOf<IntRange>()
    book.chapters.forEachIndexed { chapterIndex, chapter ->
        val start = items.size
        chapter.title?.let { items += ReaderItem(it, ItemKind.Heading, chapterIndex) }
        chapter.paragraphs.forEach { paragraph ->
            items += if (paragraph.isBlank()) {
                ReaderItem("", ItemKind.Spacer, chapterIndex)
            } else {
                ReaderItem(paragraph, ItemKind.Paragraph, chapterIndex)
            }
        }
        ranges += start until items.size
    }
    return items to ranges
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
            if (settings.mode == ReadingMode.Pages) {
                PagedReader(title, parsed, settings, state.initialPage, viewModel, onBack)
            } else {
                ScrolledReader(title, parsed, settings, state.initialParagraph, viewModel, onBack)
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
    initialParagraph: Int,
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val flat = remember(parsed) { flatten(parsed) }
    val items = flat.first
    val ranges = flat.second
    val textStyle = bodyTextStyle(settings)

    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var restored by remember(items) { mutableStateOf(false) }

    LaunchedEffect(items) {
        if (!restored && items.isNotEmpty()) {
            listState.scrollToItem(initialParagraph.coerceIn(0, items.lastIndex))
            restored = true
        }
    }

    LaunchedEffect(items) {
        if (items.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { index ->
            delay(700)
            viewModel.saveProgress(index)
        }
    }

    fun saveAndBack() {
        if (items.isNotEmpty()) viewModel.saveProgress(listState.firstVisibleItemIndex)
        onBack()
    }
    BackHandler(onBack = ::saveAndBack)

    val percent = if (items.isEmpty()) 0f else (listState.firstVisibleItemIndex + 1).toFloat() / items.size

    Scaffold(
        topBar = {
            ReaderTopBar(
                title = title,
                hasContent = items.isNotEmpty(),
                onBack = ::saveAndBack,
                onChapters = { showChapters = true },
                onSettings = { showSettings = true },
            )
        },
        bottomBar = { if (items.isNotEmpty()) ReaderProgressBar(percent) },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .paperTexture(settings.texture, MaterialTheme.colorScheme.onBackground),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 16.dp),
        ) {
            items(items.size) { index -> ReaderItemView(items[index], settings, textStyle) }
        }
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
}

@Composable
private fun ReaderItemView(item: ReaderItem, settings: ReaderSettings, textStyle: TextStyle) {
    when (item.kind) {
        ItemKind.Heading -> Text(
            item.text,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = settings.font.family),
            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
        )

        ItemKind.Paragraph -> Text(item.text, style = textStyle, modifier = Modifier.padding(vertical = 4.dp))

        ItemKind.Spacer -> Spacer(Modifier.height(settings.fontSizeSp.dp))
    }
}

// ---------- Постраничный режим ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PagedReader(
    title: String,
    parsed: ParsedBook,
    settings: ReaderSettings,
    initialPage: Int,
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
) {
    val screenDensity = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val textStyle = bodyTextStyle(settings)
    val headingSize = (settings.fontSizeSp * 1.35f).sp
    val scope = rememberCoroutineScope()

    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }

    var pages by remember { mutableStateOf<List<ReaderPage>>(emptyList()) }
    val pagerState = rememberPagerState { pages.size }
    var restored by remember { mutableStateOf(false) }

    LaunchedEffect(pages) {
        if (!restored && pages.isNotEmpty()) {
            pagerState.scrollToPage(initialPage.coerceIn(0, pages.lastIndex))
            restored = true
        }
    }

    LaunchedEffect(pages) {
        if (pages.isEmpty()) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage }.collectLatest { page ->
            delay(700)
            viewModel.savePage(page)
        }
    }

    fun saveAndBack() {
        if (pages.isNotEmpty()) viewModel.savePage(pagerState.currentPage)
        onBack()
    }
    BackHandler(onBack = ::saveAndBack)

    val percent = if (pages.isEmpty()) 0f else (pagerState.currentPage + 1).toFloat() / pages.size

    Scaffold(
        topBar = {
            ReaderTopBar(
                title = title,
                hasContent = pages.isNotEmpty(),
                onBack = ::saveAndBack,
                onChapters = { showChapters = true },
                onSettings = { showSettings = true },
            )
        },
        bottomBar = { if (pages.isNotEmpty()) ReaderProgressBar(percent) },
    ) { padding ->
        BoxWithConstraints(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            val widthPx = with(screenDensity) { (maxWidth - 44.dp).toPx().toInt() }
            val heightPx = with(screenDensity) { (maxHeight - 32.dp).toPx().toInt() }

            val computed = remember(
                parsed,
                settings.fontSizeSp,
                settings.lineHeight,
                settings.font,
                settings.align,
                settings.hyphenation,
                widthPx,
                heightPx,
            ) {
                paginateBook(parsed.chapters, measurer, widthPx, heightPx, textStyle, headingSize)
            }
            SideEffect { if (computed != pages) pages = computed }

            val position by remember {
                derivedStateOf { pagerState.currentPage + pagerState.currentPageOffsetFraction }
            }

            HorizontalPager(state = pagerState) { page ->
                Box(
                    Modifier
                        .fillMaxSize()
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
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                ) {
                    Text(pages.getOrNull(page)?.content ?: AnnotatedString(""), style = textStyle)
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(settings, viewModel, onDismiss = { showSettings = false })
    }
    if (showChapters) {
        val chapterFirstPage = remember(pages) {
            val map = mutableMapOf<Int, Int>()
            pages.forEachIndexed { index, page -> map.putIfAbsent(page.chapterIndex, index) }
            map
        }
        ChaptersSheet(
            titles = parsed.chapters.map { it.title },
            onSelect = { chapterIndex ->
                showChapters = false
                chapterFirstPage[chapterIndex]?.let { page -> scope.launch { pagerState.scrollToPage(page) } }
            },
            onDismiss = { showChapters = false },
        )
    }
}

// ---------- Общие части ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderTopBar(
    title: String,
    hasContent: Boolean,
    onBack: () -> Unit,
    onChapters: () -> Unit,
    onSettings: () -> Unit,
) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
            }
        },
        actions = {
            if (hasContent) {
                IconButton(onClick = onChapters) {
                    Icon(Icons.Filled.Menu, contentDescription = "Содержание")
                }
            }
            TextButton(onClick = onSettings) {
                Text("Aa", style = MaterialTheme.typography.titleMedium)
            }
        },
    )
}

@Composable
private fun ReaderProgressBar(percent: Float) {
    Surface {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            LinearProgressIndicator(progress = { percent }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Text(
                "${(percent * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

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

@Composable
private fun bodyTextStyle(settings: ReaderSettings): TextStyle = MaterialTheme.typography.bodyLarge.copy(
    fontSize = settings.fontSizeSp.sp,
    lineHeight = (settings.fontSizeSp * settings.lineHeight).sp,
    fontFamily = settings.font.family,
    textAlign = settings.align.textAlign(),
    lineBreak = if (settings.hyphenation) LineBreak.Paragraph else LineBreak.Simple,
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

private fun ReaderFont.label(): String = when (this) {
    ReaderFont.Sans -> "Без засечек"
    ReaderFont.Serif -> "С засечками"
    ReaderFont.Mono -> "Моно"
}

private fun ReaderAlign.label(): String = when (this) {
    ReaderAlign.Start -> "Слева"
    ReaderAlign.Justify -> "По ширине"
    ReaderAlign.Center -> "Центр"
}
