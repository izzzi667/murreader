@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.reader.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.OpdsAcquisition
import com.reader.app.data.OpdsCatalog
import com.reader.app.data.OpdsEntry
import com.reader.app.data.bookFormat
import com.reader.app.data.formatLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * OPDS: выбор сохранённого каталога и просмотр его разделов.
 * Список каталогов редактируется в настройках, здесь только выбор и чтение.
 */
@Composable
fun OpdsScreen(
    onBack: () -> Unit,
    onHome: () -> Unit = onBack,
    onOpenBook: (String) -> Unit = {},
    viewModel: OpdsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showAddCatalog by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    val openLabel = stringResource(R.string.open)
    LaunchedEffect(state.message, state.messageBookId) {
        val message = state.message ?: return@LaunchedEffect
        val bookId = state.messageBookId
        val result = snackbarHostState.showSnackbar(
            message = message,
            actionLabel = if (bookId != null) openLabel else null,
            duration = if (bookId != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed && bookId != null) {
            onOpenBook(bookId)
        }
        viewModel.consumeMessage()
    }

    LaunchedEffect(state.error, state.feedUrl) {
        val error = state.error ?: return@LaunchedEffect
        if (state.feed != null) snackbarHostState.showSnackbar(error)
    }

    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocus.requestFocus()
    }

    LaunchedEffect(state.catalog?.id) {
        searchOpen = false
        query = ""
    }

    // Внутри каталога системная «назад» возвращает по истории разделов.
    BackHandler(enabled = state.catalog != null) { viewModel.back() }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.feed?.title?.ifBlank { null }
                            ?: state.catalog?.name
                            ?: stringResource(R.string.opds),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = { if (state.catalog != null) viewModel.back() else onBack() },
                    ) {
                        AppIcon(
                            MurIcons.ArrowBack,
                            contentDescription = stringResource(
                                if (state.catalog != null) R.string.opds_back else R.string.close,
                            ),
                        )
                    }
                },
                actions = {
                    if (state.catalog != null) {
                        IconButton(
                            onClick = onHome,
                        ) {
                            AppIcon(
                                MurIcons.Home,
                                contentDescription = stringResource(R.string.opds_home),
                            )
                        }
                        if (state.feed?.searchUrl != null) {
                            IconButton(onClick = { searchOpen = !searchOpen }) {
                                AppIcon(
                                    if (searchOpen) MurIcons.Close else MurIcons.Search,
                                    contentDescription = stringResource(R.string.search),
                                )
                            }
                        }
                        IconButton(onClick = viewModel::refresh, enabled = !state.loading) {
                            AppIcon(MurIcons.Refresh, contentDescription = stringResource(R.string.opds_refresh))
                        }
                    } else {
                        IconButton(onClick = { showAddCatalog = true }) {
                            AppIcon(MurIcons.Add, contentDescription = stringResource(R.string.opds_add_catalog))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (state.catalog == null) {
                CatalogPicker(
                    catalogs = state.catalogs,
                    onOpen = viewModel::openCatalog,
                    onAdd = { showAddCatalog = true },
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    if (searchOpen) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .focusRequester(searchFocus),
                            placeholder = { Text(stringResource(R.string.opds_search_hint)) },
                            leadingIcon = { AppIcon(MurIcons.Search, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        query = ""
                                        searchOpen = false
                                    },
                                ) {
                                    AppIcon(MurIcons.Close, contentDescription = stringResource(R.string.search_clear))
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboard?.hide()
                                    viewModel.search(query)
                                },
                            ),
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        CatalogContent(state = state, viewModel = viewModel, onOpenBook = onOpenBook)
                    }
                }
            }
        }
    }

    if (showAddCatalog) {
        CatalogEditorDialog(
            initial = null,
            onDismiss = { showAddCatalog = false },
            onSave = { catalog ->
                viewModel.saveCatalog(catalog)
                showAddCatalog = false
            },
        )
    }
}

@Composable
private fun CatalogPicker(catalogs: List<OpdsCatalog>, onOpen: (OpdsCatalog) -> Unit, onAdd: () -> Unit) {
    if (catalogs.isEmpty()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("🌐", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.opds_empty_catalogs), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.opds_empty_catalogs_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAdd) {
                AppIcon(MurIcons.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.opds_add_catalog))
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(catalogs, key = { it.id }) { catalog ->
            ListItem(
                headlineContent = { Text(catalog.name) },
                supportingContent = {
                    Text(
                        catalog.url,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
                leadingContent = {
                    AppIcon(MurIcons.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = { AppIcon(MurIcons.ChevronRight, contentDescription = null) },
                modifier = Modifier.clickable { onOpen(catalog) },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun CatalogContent(
    state: OpdsUiState,
    viewModel: OpdsViewModel,
    onOpenBook: (String) -> Unit,
) {
    when {
        state.loading && state.feed == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        state.error != null && state.feed == null -> Column(
            Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("⚠️", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.opds_load_error_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                state.error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = viewModel::refresh) { Text(stringResource(R.string.opds_retry)) }
        }

        else -> {
            val feed = state.feed
            if (feed == null || (feed.entries.isEmpty() && feed.nextUrl == null)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.opds_empty_feed),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                ) {
                    itemsIndexed(feed.entries, key = { index, entry -> "$index:${entry.id}" }) { _, entry ->
                        EntryRow(entry = entry, state = state, viewModel = viewModel, onOpenBook = onOpenBook)
                    }
                    if (feed.nextUrl != null) {
                        item(key = "next") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Button(onClick = viewModel::loadMore, enabled = !state.loadingMore) {
                                    if (state.loadingMore) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text(stringResource(R.string.opds_load_more))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(
    entry: OpdsEntry,
    state: OpdsUiState,
    viewModel: OpdsViewModel,
    onOpenBook: (String) -> Unit,
) {
    val hasSupportedAcquisition = entry.acquisitions.any { it.bookFormat() != null }
    when {
        entry.navigationUrl != null && !hasSupportedAcquisition -> ListItem(
            headlineContent = { Text(entry.title.ifBlank { stringResource(R.string.opds_untitled) }) },
            supportingContent = {
                Column {
                    entry.author?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    entry.summary?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            },
            leadingContent = {
                AppIcon(MurIcons.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            trailingContent = { AppIcon(MurIcons.ChevronRight, contentDescription = null) },
            modifier = Modifier.clickable { viewModel.openEntry(entry) },
        )

        entry.acquisitions.isNotEmpty() -> Card(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Row(Modifier.padding(12.dp)) {
                OpdsCover(url = entry.coverUrl, viewModel = viewModel)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.title.ifBlank { stringResource(R.string.opds_untitled) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    entry.author?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    entry.summary?.let {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val supported = entry.acquisitions.filter { it.bookFormat() != null }
                    if (supported.isEmpty()) {
                        Text(
                            stringResource(R.string.opds_unsupported_format),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            supported.forEach { acquisition ->
                                DownloadButton(acquisition, state, viewModel, entry, onOpenBook)
                            }
                        }
                    }
                }
            }
        }

        else -> ListItem(
            headlineContent = { Text(entry.title.ifBlank { stringResource(R.string.opds_untitled) }) },
            supportingContent = entry.summary?.let { text ->
                { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            },
        )
    }
}

@Composable
private fun DownloadButton(
    acquisition: OpdsAcquisition,
    state: OpdsUiState,
    viewModel: OpdsViewModel,
    entry: OpdsEntry,
    onOpenBook: (String) -> Unit,
) {
    val key = acquisition.url
    val downloading = key in state.downloading
    val downloadedBookId = state.downloaded[key]
    FilledTonalButton(
        onClick = {
            if (downloadedBookId != null) onOpenBook(downloadedBookId)
            else viewModel.download(entry, acquisition)
        },
        enabled = !downloading,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
    ) {
        when {
            downloading -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            downloadedBookId != null -> Text(
                stringResource(R.string.open),
                style = MaterialTheme.typography.labelMedium,
            )
            else -> Text(acquisition.formatLabel(), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun OpdsCover(
    url: String?,
    viewModel: OpdsViewModel,
    width: Dp = 56.dp,
    height: Dp = 80.dp,
) {
    var bitmap by remember(url) {
        mutableStateOf<ImageBitmap?>(url?.let { BookImageCache.get(it)?.bitmap })
    }
    LaunchedEffect(url) {
        if (url == null || bitmap != null) return@LaunchedEffect
        val bytes = viewModel.loadCover(url) ?: return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) { decodeImage(bytes, 240) }
        if (decoded != null) {
            BookImageCache.put(url, CachedBookImage(decoded, monochromeInk = false))
            bitmap = decoded
        }
    }
    Box(
        Modifier
            .size(width, height)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AppIcon(
                MurIcons.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
