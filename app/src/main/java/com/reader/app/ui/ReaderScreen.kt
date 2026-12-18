package com.reader.app.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.parser.ParsedBook
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val factory = remember(bookId) { ReaderViewModelFactory(app, bookId) }
    val viewModel: ReaderViewModel = viewModel(key = "reader-$bookId", factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val parsed = state.parsed
    val flat = remember(parsed) { parsed?.let { flatten(it) } }
    val items = flat?.first ?: emptyList()
    val ranges = flat?.second ?: emptyList()

    var restored by remember(items) { mutableStateOf(false) }
    LaunchedEffect(items) {
        if (!restored && items.isNotEmpty()) {
            listState.scrollToItem(state.initialParagraph.coerceIn(0, items.lastIndex))
            restored = true
        }
    }

    LaunchedEffect(items) {
        if (items.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .collectLatest { index ->
                delay(700)
                viewModel.saveProgress(index)
            }
    }

    fun saveAndBack() {
        if (items.isNotEmpty()) viewModel.saveProgress(listState.firstVisibleItemIndex)
        onBack()
    }

    BackHandler(onBack = ::saveAndBack)

    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    val percent = if (items.isEmpty()) 0f else (listState.firstVisibleItemIndex + 1).toFloat() / items.size
    val error = state.error

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.book?.title ?: "Книга",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::saveAndBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        IconButton(onClick = { showChapters = true }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Содержание")
                        }
                    }
                    TextButton(onClick = { showSettings = true }) {
                        Text("Aa", style = MaterialTheme.typography.titleMedium)
                    }
                },
            )
        },
        bottomBar = {
            if (items.isNotEmpty()) {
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
        },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                error != null -> Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(error, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack) { Text("Назад") }
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 16.dp),
                ) {
                    items(items.size) { index -> ReaderItemView(items[index], settings) }
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            settings = settings,
            onFontSize = viewModel::setFontSize,
            onLineHeight = viewModel::setLineHeight,
            onTheme = viewModel::setTheme,
            onSerif = viewModel::setSerif,
            onDismiss = { showSettings = false },
        )
    }

    if (showChapters && parsed != null) {
        ChaptersSheet(
            chapters = parsed.chapters,
            onSelect = { index ->
                showChapters = false
                ranges.getOrNull(index)?.let { range ->
                    scope.launch { listState.scrollToItem(range.first) }
                }
            },
            onDismiss = { showChapters = false },
        )
    }
}

@Composable
private fun ReaderItemView(item: ReaderItem, settings: ReaderSettings) {
    val fontFamily = if (settings.serif) FontFamily.Serif else FontFamily.Default
    when (item.kind) {
        ItemKind.Heading -> Text(
            item.text,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = fontFamily),
            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
        )

        ItemKind.Paragraph -> Text(
            item.text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = settings.fontSizeSp.sp,
                lineHeight = (settings.fontSizeSp * settings.lineHeight).sp,
                fontFamily = fontFamily,
            ),
            modifier = Modifier.padding(vertical = 4.dp),
        )

        ItemKind.Spacer -> Spacer(Modifier.height(settings.fontSizeSp.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsSheet(
    settings: ReaderSettings,
    onFontSize: (Float) -> Unit,
    onLineHeight: (Float) -> Unit,
    onTheme: (ReaderTheme) -> Unit,
    onSerif: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Чтение", style = MaterialTheme.typography.titleMedium)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Размер шрифта", Modifier.weight(1f))
                OutlinedIconButton(onClick = { onFontSize(settings.fontSizeSp - 1f) }) { Text("−") }
                Text(
                    "${settings.fontSizeSp.toInt()}",
                    Modifier.padding(horizontal = 14.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedIconButton(onClick = { onFontSize(settings.fontSizeSp + 1f) }) { Text("+") }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Межстрочный", Modifier.weight(1f))
                Slider(
                    value = settings.lineHeight,
                    onValueChange = onLineHeight,
                    valueRange = 1.1f..2.2f,
                    modifier = Modifier.weight(1.6f),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Шрифт с засечками", Modifier.weight(1f))
                Switch(checked = settings.serif, onCheckedChange = onSerif)
            }

            Text("Тема", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderTheme.entries.forEach { theme ->
                    FilterChip(
                        selected = settings.theme == theme,
                        onClick = { onTheme(theme) },
                        label = { Text(theme.label()) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChaptersSheet(
    chapters: List<ParsedBook.Chapter>,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(Modifier.fillMaxWidth()) {
            items(chapters.size) { index ->
                val chapter = chapters[index]
                ListItem(
                    headlineContent = { Text(chapter.title ?: "Глава ${index + 1}") },
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                HorizontalDivider()
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun ReaderTheme.label(): String = when (this) {
    ReaderTheme.System -> "Система"
    ReaderTheme.Light -> "Светлая"
    ReaderTheme.Sepia -> "Сепия"
    ReaderTheme.Dark -> "Тёмная"
}
