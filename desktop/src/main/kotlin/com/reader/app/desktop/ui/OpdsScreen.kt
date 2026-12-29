package com.reader.app.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.data.CertificateTrustMode
import com.reader.app.data.OpdsAcquisition
import com.reader.app.data.OpdsCatalog
import com.reader.app.data.OpdsClient
import com.reader.app.data.OpdsEntry
import com.reader.app.data.OpdsFeed
import com.reader.app.data.bookFormat
import com.reader.app.data.fileExtension
import com.reader.app.data.formatLabel
import com.reader.app.desktop.AppDirs
import com.reader.app.desktop.AppState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import java.util.UUID

/** Звено истории переходов внутри OPDS-каталога. */
private data class OpdsCrumb(val title: String, val url: String)

/**
 * OPDS-каталоги: список сохранённых адресов слева, просмотр фида справа,
 * скачивание книг прямо в библиотеку.
 */
@Composable
fun OpdsScreen(state: AppState) {
    val catalogs = state.settings.opdsCatalogs
    val client = remember { OpdsClient() }
    val scope = rememberCoroutineScope()

    var selectedId by remember { mutableStateOf<String?>(null) }
    var requestUrl by remember { mutableStateOf<String?>(null) }
    var pageUrl by remember { mutableStateOf<String?>(null) }
    var feed by remember { mutableStateOf<OpdsFeed?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf<List<OpdsCrumb>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf<Set<String>>(emptySet()) }
    var downloaded by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var editorTarget by remember { mutableStateOf<OpdsCatalog?>(null) }
    var editorVisible by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<OpdsCatalog?>(null) }

    val catalog = catalogs.firstOrNull { it.id == selectedId }

    fun openCatalog(value: OpdsCatalog) {
        selectedId = value.id
        requestUrl = value.url
        pageUrl = value.url
        history = emptyList()
        feed = null
        query = ""
    }

    LaunchedEffect(selectedId, requestUrl, reload) {
        val target = catalog ?: return@LaunchedEffect
        val url = requestUrl ?: return@LaunchedEffect
        loading = true
        error = null
        runCatching { withContext(Dispatchers.IO) { client.fetchPage(url, target) } }
            .onSuccess {
                feed = it.feed
                pageUrl = it.url
            }
            .onFailure { error = it.message ?: "Не удалось открыть каталог" }
        loading = false
    }

    fun navigate(url: String) {
        pageUrl?.let { current ->
            history = history + OpdsCrumb(
                title = feed?.title?.takeIf { it.isNotBlank() } ?: catalog?.name ?: "Каталог",
                url = current,
            )
        }
        requestUrl = url
        query = ""
    }

    fun download(entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val target = catalog ?: return
        scope.launch {
            downloading = downloading + acquisition.url
            runCatching {
                withContext(Dispatchers.IO) {
                    val format = acquisition.bookFormat()
                    val fromUrl = acquisition.url.substringBefore('?').substringAfterLast('/')
                        .substringAfterLast('.', "")
                        .takeIf { it.length in 2..5 }
                    val name = "${entry.title}.${format?.fileExtension ?: fromUrl ?: "bin"}"
                    val download = client.download(
                        acquisition.url,
                        target,
                        File(AppDirs.data, "cache/opds"),
                        name,
                        acquisition.mimeType,
                    )
                    try {
                        val result = state.library.importBook(
                            download.fileName,
                            download.file.inputStream(),
                        )
                        if (result is com.reader.app.desktop.DesktopLibrary.ImportResult.Imported) {
                            entry.coverUrl?.let { coverUrl ->
                                runCatching { client.fetchBytes(coverUrl, target) }
                                    .getOrNull()
                                    ?.let { bytes -> state.library.saveCover(result.book, bytes) }
                            }
                        }
                        result
                    } finally {
                        download.file.delete()
                    }
                }
            }.onSuccess { result ->
                val book = (result as? com.reader.app.desktop.DesktopLibrary.ImportResult.Imported)?.book
                if (book != null) {
                    downloaded = downloaded + (acquisition.url to book.id)
                    state.recordFeature("opds")
                }
                state.showMessage(
                    text = when (result) {
                        is com.reader.app.desktop.DesktopLibrary.ImportResult.Imported ->
                            "«${entry.title}» добавлена в библиотеку"
                        com.reader.app.desktop.DesktopLibrary.ImportResult.Duplicate ->
                            "«${entry.title}» уже есть в библиотеке"
                        is com.reader.app.desktop.DesktopLibrary.ImportResult.Failed ->
                            "Не удалось добавить: ${result.message}"
                    },
                    actionLabel = if (book != null) "Открыть" else null,
                    action = if (book != null) {
                        { state.openBook(book) }
                    } else {
                        null
                    },
                )
            }.onFailure { state.showMessage("Ошибка загрузки: ${it.message}") }
            downloading = downloading - acquisition.url
        }
    }

    Row(Modifier.fillMaxSize()) {
        // Список каталогов.
        Column(
            Modifier
                .width(290.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("OPDS-каталоги", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    editorTarget = null
                    editorVisible = true
                }) { Icon(Icons.Outlined.Add, contentDescription = "Добавить каталог") }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            if (catalogs.isEmpty()) {
                Text(
                    "Добавьте адрес каталога, например Библиотеки Максима Мошкова: https://lib.ru/opds/",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(catalogs, key = { it.id }) { value ->
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (value.id == selectedId) MaterialTheme.colorScheme.secondaryContainer
                                else androidx.compose.ui.graphics.Color.Transparent,
                            )
                            .clickable { openCatalog(value) }
                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(value.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                value.url,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Меню каталога", Modifier.size(18.dp))
                            }
                            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Изменить") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                    onClick = { menu = false; editorTarget = value; editorVisible = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Удалить") },
                                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                    onClick = { menu = false; deleteTarget = value },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Просмотр выбранного каталога.
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (catalog == null) {
                EmptyState(
                    title = "Выберите каталог",
                    text = "OPDS — открытый каталог книг: разделы, поиск и скачивание прямо в библиотеку.",
                    icon = Icons.Outlined.CloudDownload,
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            enabled = history.isNotEmpty(),
                            onClick = {
                                val previous = history.lastOrNull() ?: return@IconButton
                                history = history.dropLast(1)
                                requestUrl = previous.url
                                pageUrl = previous.url
                            },
                        ) { Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад") }
                        Column(Modifier.weight(1f)) {
                            Text(
                                feed?.title ?: catalog.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            pageUrl?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        SearchField(query, { query = it }, "Поиск по каталогу", Modifier.width(240.dp))
                        TextButton(
                            enabled = query.isNotBlank() && feed?.searchUrl != null,
                            onClick = {
                                val searchUrl = feed?.searchUrl ?: return@TextButton
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            client.fetchSearchTemplate(searchUrl, catalog)
                                                ?: searchUrl
                                        }
                                    }.onSuccess { template ->
                                        val term = URLEncoder.encode(query, Charsets.UTF_8.name())
                                        navigate(template.replace("{searchTerms}", term))
                                    }.onFailure { state.showMessage("Поиск недоступен: ${it.message}") }
                                }
                            },
                        ) { Text("Найти") }
                        IconButton(onClick = { reload++ }) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
                        }
                    }
                    if (history.isNotEmpty()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            history.forEachIndexed { index, crumb ->
                                TextButton(
                                    onClick = {
                                        requestUrl = crumb.url
                                        pageUrl = crumb.url
                                        history = history.take(index)
                                    },
                                ) {
                                    Text(
                                        crumb.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    "›",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                feed?.title ?: catalog.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                    HorizontalDivider()
                    when {
                        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        error != null -> EmptyState(
                            title = "Каталог не открылся",
                            text = error ?: "",
                            action = { Button(onClick = { reload++ }) { Text("Повторить") } },
                        )
                        else -> LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val entries = feed?.entries.orEmpty()
                            items(entries, key = { it.id }) { entry ->
                                OpdsEntryRow(
                                    entry = entry,
                                    catalog = catalog,
                                    client = client,
                                    downloading = downloading,
                                    downloaded = downloaded,
                                    onNavigate = { navigate(it) },
                                    onDownload = { entryValue, acquisition -> download(entryValue, acquisition) },
                                    onOpenBook = { id ->
                                        state.books.firstOrNull { it.id == id }?.let(state::openBook)
                                    },
                                )
                            }
                            feed?.nextUrl?.let { next ->
                                item {
                                    TextButton(onClick = { navigate(next) }) { Text("Загрузить ещё") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editorVisible) {
        OpdsCatalogEditor(
            initial = editorTarget,
            onDismiss = { editorVisible = false },
            onSave = { value ->
                val list = catalogs.filterNot { it.id == value.id } + value
                state.updateSettings { it.copy(opdsCatalogs = list) }
                editorVisible = false
                if (selectedId == value.id || selectedId == null) {
                    openCatalog(value)
                }
            },
        )
    }
    deleteTarget?.let { value ->
        ConfirmDialog(
            title = "Удалить каталог?",
            text = "«${value.name}» пропадёт из списка. Книги из него останутся в библиотеке.",
            onConfirm = {
                state.updateSettings { it.copy(opdsCatalogs = catalogs.filterNot { c -> c.id == value.id }) }
                if (selectedId == value.id) {
                    selectedId = null
                    feed = null
                    pageUrl = null
                }
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun OpdsEntryRow(
    entry: OpdsEntry,
    catalog: OpdsCatalog,
    client: OpdsClient,
    downloading: Set<String>,
    downloaded: Map<String, String>,
    onNavigate: (String) -> Unit,
    onDownload: (OpdsEntry, OpdsAcquisition) -> Unit,
    onOpenBook: (String) -> Unit,
) {
    var cover by remember(entry.id, entry.coverUrl) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    LaunchedEffect(entry.id, entry.coverUrl) {
        val url = entry.coverUrl ?: return@LaunchedEffect
        cover = runCatching {
            withContext(Dispatchers.IO) { client.fetchBytes(url, catalog) }
        }.getOrNull()?.let(::decodeImage)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(enabled = entry.navigationUrl != null) { entry.navigationUrl?.let(onNavigate) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry.coverUrl != null) {
            Box(
                Modifier
                    .size(width = 56.dp, height = 76.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = cover
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = entry.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(entry.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            entry.author?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            entry.summary?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it.replace(Regex("<[^>]+>"), " ").take(240),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (entry.navigationUrl != null && entry.acquisitions.isEmpty()) {
            Text("Раздел →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        entry.acquisitions.forEach { acquisition ->
            val downloadedBookId = downloaded[acquisition.url]
            if (downloadedBookId != null) {
                TextButton(
                    onClick = { onOpenBook(downloadedBookId) },
                    modifier = Modifier.padding(start = 6.dp),
                ) {
                    Text("Открыть")
                }
            } else {
                TextButton(
                    enabled = acquisition.url !in downloading,
                    onClick = { onDownload(entry, acquisition) },
                    modifier = Modifier.padding(start = 6.dp),
                ) {
                    if (acquisition.url in downloading) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.CloudDownload, null, Modifier.size(16.dp))
                    }
                    Text(" ${acquisition.formatLabel()}", modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun OpdsCatalogEditor(initial: OpdsCatalog?, onDismiss: () -> Unit, onSave: (OpdsCatalog) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "http://") }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var trust by remember { mutableStateOf(initial?.certificateTrust ?: CertificateTrustMode.System) }
    var certificate by remember { mutableStateOf(initial?.customCertificate ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Новый OPDS-каталог" else "Изменить каталог") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(
                    url,
                    { url = it },
                    label = { Text("Адрес каталога") },
                    singleLine = true,
                    modifier = Modifier.padding(top = 6.dp),
                )
                OutlinedTextField(
                    username,
                    { username = it },
                    label = { Text("Логин (если нужен)") },
                    singleLine = true,
                    modifier = Modifier.padding(top = 6.dp),
                )
                OutlinedTextField(
                    password,
                    { password = it },
                    label = { Text("Пароль") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.padding(top = 6.dp),
                )
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Сертификат", modifier = Modifier.weight(1f))
                    DropdownPicker(trust, CertificateTrustMode.entries, {
                        when (it) {
                            CertificateTrustMode.System -> "Системный"
                            CertificateTrustMode.Custom -> "Свой"
                            CertificateTrustMode.Insecure -> "Без проверки"
                        }
                    }) { trust = it }
                }
                if (trust == CertificateTrustMode.Custom) {
                    OutlinedTextField(
                        certificate,
                        { certificate = it },
                        label = { Text("SHA-256 отпечаток или PEM") },
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && url.isNotBlank(),
                onClick = {
                    onSave(
                        OpdsCatalog(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(),
                            url = url.trim(),
                            username = username.trim(),
                            password = password,
                            certificateTrust = trust,
                            customCertificate = certificate,
                        ),
                    )
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
