package com.reader.app.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reader.app.data.Book
import com.reader.app.data.BookFormat
import com.reader.app.data.LibrarySort
import com.reader.app.data.LibraryViewMode
import com.reader.app.desktop.AppState
import com.reader.app.desktop.LocalProgress
import kotlinx.coroutines.launch
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** Фильтр библиотеки по статусу чтения. */
private enum class LibraryFilter(val label: String) {
    All("Все"),
    Reading("Читаю"),
    Finished("Прочитано"),
    Unread("Не читал"),
    Liked("Понравилась"),
}

@Composable
fun LibraryScreen(state: AppState, authorsMode: Boolean) {
    val books by state.library.books.collectAsState()
    val progress by state.progressStore.all.collectAsState()
    val notes by state.notesStore.data.collectAsState()
    val bookmarkCounts = remember(notes) { notes.bookmarks.mapValues { it.value.size } }
    val viewMode = state.settings.reader.libraryViewMode
    val sort = state.settings.reader.librarySort
    var filter by remember { mutableStateOf(LibraryFilter.All) }
    var deleteTarget by remember { mutableStateOf<Book?>(null) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val selectedAuthor = state.selectedAuthor

    fun importBooks() {
        val chooser = JFileChooser().apply {
            isMultiSelectionEnabled = true
            dialogTitle = "Добавить книги"
            fileFilter = FileNameExtensionFilter(
                "Книги (${BookFormat.entries.joinToString(", ") { it.name.lowercase() }})",
                *BookFormat.entries.map { it.name.lowercase() }.toTypedArray(),
                "text", "htm", "xhtml", "zip",
            )
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return
        val files = chooser.selectedFiles.toList()
        scope.launch {
            importing = true
            val results = state.library.importFiles(files)
            importing = false
            val added = results.filterIsInstance<com.reader.app.desktop.DesktopLibrary.ImportResult.Imported>().size
            val duplicates = results.count { it == com.reader.app.desktop.DesktopLibrary.ImportResult.Duplicate }
            val failed = results.filterIsInstance<com.reader.app.desktop.DesktopLibrary.ImportResult.Failed>()
            state.showMessage(
                buildString {
                    append("Добавлено книг: $added")
                    if (duplicates > 0) append(", уже в библиотеке: $duplicates")
                    if (failed.isNotEmpty()) append(", ошибок: ${failed.size}")
                },
            )
        }
    }

    val authors = remember(books) {
        books.groupBy { it.author?.takeIf { it.isNotBlank() } ?: "Без автора" }
            .toSortedMap(compareBy { if (it == "Без автора") "я" else it.lowercase() })
    }

    Column(Modifier.fillMaxSize()) {
        // Верхняя панель.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (authorsMode && selectedAuthor != null) {
                IconButton(onClick = { state.selectedAuthor = null }) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "К авторам")
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        authorsMode && selectedAuthor != null -> selectedAuthor
                        authorsMode -> "Авторы"
                        else -> "Библиотека"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    when {
                        authorsMode && selectedAuthor != null -> "Книги автора"
                        authorsMode -> pluralRu(authors.size, "автор", "автора", "авторов")
                        else -> pluralRu(books.size, "книга", "книги", "книг")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SearchField(
                value = state.libraryQuery,
                onValueChange = { state.libraryQuery = it },
                placeholder = if (authorsMode) "Поиск авторов" else "Поиск книг",
                modifier = Modifier.width(260.dp),
            )
            if (!authorsMode) {
                Button(onClick = ::importBooks, enabled = !importing) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Добавить", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }

        if (authorsMode && selectedAuthor == null) {
            AuthorsList(
                authors = authors.keys.filter { it.contains(state.libraryQuery, ignoreCase = true) },
                counts = authors.mapValues { it.value.size },
                onSelect = {
                    state.selectedAuthor = it
                    state.libraryQuery = ""
                },
            )
            return@Column
        }

        // Фильтры и вид — только для книг.
        if (!authorsMode) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LibraryFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(option.label) },
                    )
                }
                Spacer(Modifier.weight(1f))
                DropdownPicker(
                    value = sort,
                    options = LibrarySort.entries,
                    label = {
                        when (it) {
                            LibrarySort.Added -> "Сначала новые"
                            LibrarySort.Title -> "По названию"
                            LibrarySort.Author -> "По автору"
                        }
                    },
                    onSelect = { value -> state.updateReader { it.copy(librarySort = value) } },
                    trailing = { Icon(Icons.Outlined.Sort, null, Modifier.size(16.dp)) },
                )
                IconButton(onClick = {
                    val next = when (viewMode) {
                        LibraryViewMode.List -> LibraryViewMode.Grid
                        LibraryViewMode.Grid -> LibraryViewMode.Shelf
                        LibraryViewMode.Shelf -> LibraryViewMode.List
                    }
                    state.updateReader { it.copy(libraryViewMode = next) }
                    if (next == LibraryViewMode.Shelf) state.recordFeature("shelf")
                }) {
                    Icon(
                        when (viewMode) {
                            LibraryViewMode.List -> Icons.Outlined.ViewList
                            LibraryViewMode.Grid -> Icons.Outlined.GridView
                            LibraryViewMode.Shelf -> Icons.Outlined.MenuBook
                        },
                        contentDescription = "Вид библиотеки",
                    )
                }
            }
            ContinueReading(state, books, progress) { state.openBookAnimated(it) }
        }

        val filtered = books
            .asSequence()
            .filter { selectedAuthor == null || (it.author?.takeIf { a -> a.isNotBlank() } ?: "Без автора") == selectedAuthor }
            .filter {
                val query = state.libraryQuery.trim()
                query.isEmpty() || it.title.contains(query, true) || it.author?.contains(query, true) == true
            }
            .filter { book ->
                val percent = progress[book.id]?.percent ?: 0f
                when (filter) {
                    LibraryFilter.All -> true
                    LibraryFilter.Reading -> percent > 0f && percent < 1f
                    LibraryFilter.Finished -> percent >= 1f
                    LibraryFilter.Unread -> percent <= 0f
                    LibraryFilter.Liked -> book.liked
                }
            }
            .sortedWith(
                when (sort) {
                    LibrarySort.Added -> compareByDescending { it.addedAt }
                    LibrarySort.Title -> compareBy { it.title.lowercase() }
                    LibrarySort.Author -> compareBy { (it.author ?: "я").lowercase() }
                },
            )
            .toList()

        when {
            books.isEmpty() -> EmptyState(
                title = "Библиотека пуста",
                text = "Добавьте книги в поддерживаемых форматах: TXT, EPUB, FB2, FB2.ZIP, HTML, MOBI, AZW3.",
                icon = Icons.Outlined.MenuBook,
                action = { Button(onClick = ::importBooks) { Text("Добавить книги") } },
            )
            filtered.isEmpty() -> EmptyState(
                title = "Ничего не найдено",
                text = "Поменяйте фильтр или строку поиска.",
            )
            else -> when (viewMode) {
                LibraryViewMode.Grid -> BooksGrid(state, filtered, progress, onDelete = { deleteTarget = it })
                LibraryViewMode.List -> BooksList(state, filtered, progress, onDelete = { deleteTarget = it })
                LibraryViewMode.Shelf -> BooksShelf(state, filtered, progress, bookmarkCounts, onDelete = { deleteTarget = it })
            }
        }
    }

    deleteTarget?.let { book ->
        ConfirmDialog(
            title = "Удалить книгу?",
            text = "«${book.title}» будет удалена из библиотеки. Заметки и прогресс останутся.",
            onConfirm = {
                state.library.delete(book)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun AuthorsList(authors: List<String>, counts: Map<String, Int>, onSelect: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(220.dp),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(authors) { author ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable { onSelect(author) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    author.take(1).uppercase(),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(40.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(author, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        pluralRu(counts[author] ?: 0, "книга", "книги", "книг"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReading(
    state: AppState,
    books: List<Book>,
    progress: Map<String, LocalProgress>,
    onOpen: (Book) -> Unit,
) {
    val candidates = books
        .mapNotNull { book -> progress[book.id]?.let { book to it } }
        .filter { it.second.percent in 0f..0.999f }
        .sortedByDescending { it.second.updatedAt }
        .ifEmpty {
            state.settings.lastBookId?.let { id ->
                books.firstOrNull { it.id == id }?.let { listOf(it to (progress[it.id] ?: LocalProgress())) }
            }.orEmpty()
        }
        .take(12)
    if (candidates.isEmpty()) return
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(candidates, key = { it.first.id }) { (book, value) ->
            Row(
                Modifier
                    .width(330.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable { onOpen(book) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCover(
                    state.library,
                    state.library.coverFile(book),
                    book.title,
                    Modifier.size(width = 48.dp, height = 68.dp),
                )
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Продолжить чтение", style = MaterialTheme.typography.labelMedium)
                    Text(
                        book.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${formatPercent(value.percent)} · ${book.author ?: "Без автора"}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ProgressLine(value.percent, Modifier.padding(top = 6.dp))
                }
                Button(onClick = { onOpen(book) }) { Text("Читать") }
            }
        }
    }
}

@Composable
private fun BooksGrid(
    state: AppState,
    books: List<Book>,
    progress: Map<String, LocalProgress>,
    onDelete: (Book) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(156.dp),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        items(books, key = { it.id }) { book ->
            GridCard(state, book, progress[book.id], onDelete)
        }
    }
}

@Composable
private fun GridCard(state: AppState, book: Book, progress: LocalProgress?, onDelete: (Book) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.width(156.dp)) {
        Box {
            BookCover(
                state.library,
                state.library.coverFile(book),
                book.title,
                Modifier.fillMaxWidth().height(214.dp).clickable { state.openBookAnimated(book) },
            )
            if (book.liked) {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = "Понравилась",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp),
                )
            }
            IconButton(onClick = { menu = true }, modifier = Modifier.align(Alignment.BottomEnd)) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "Меню", tint = MaterialTheme.colorScheme.onSurface)
            }
            BookMenu(
                expanded = menu,
                onDismiss = { menu = false },
                state = state,
                book = book,
                progress = progress,
                onDelete = onDelete,
            )
        }
        Text(
            book.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            book.author ?: "Без автора",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val percent = progress?.percent ?: 0f
        if (percent > 0f) {
            ProgressLine(percent, Modifier.padding(top = 6.dp))
            Text(
                formatPercent(percent),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BooksList(
    state: AppState,
    books: List<Book>,
    progress: Map<String, LocalProgress>,
    onDelete: (Book) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        items(books, key = { it.id }) { book ->
            var menu by remember { mutableStateOf(false) }
            Box {
                BookRow(
                    library = state.library,
                    title = book.title,
                    author = book.author,
                    progress = progress[book.id],
                    cover = state.library.coverFile(book),
                    onClick = { state.openBookAnimated(book) },
                ) {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Меню")
                    }
                }
                BookMenu(
                    expanded = menu,
                    onDismiss = { menu = false },
                    state = state,
                    book = book,
                    progress = progress[book.id],
                    onDelete = onDelete,
                )
            }
        }
    }
}

@Composable
private fun BooksShelf(
    state: AppState,
    books: List<Book>,
    progress: Map<String, LocalProgress>,
    bookmarkCounts: Map<String, Int>,
    onDelete: (Book) -> Unit,
) {
    val ribbonColors = listOf(
        Color(0xFFC62828),
        Color(0xFF2E7D32),
        Color(0xFF1565C0),
        Color(0xFF6A1B9A),
    )
    LazyColumn(contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        items(books.chunked(7)) { row ->
            Column {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(240.dp)) {
                    items(row, key = { it.id }) { book ->
                        val color = remember(book.id) {
                            val palette = listOf(
                                Color(0xFF6D4C41), Color(0xFF5D4037), Color(0xFF455A64), Color(0xFF4E342E),
                                Color(0xFF37474F), Color(0xFF7B1FA2), Color(0xFF00695C), Color(0xFFC62828),
                                Color(0xFF283593), Color(0xFFEF6C00),
                            )
                            palette[(book.title.hashCode() and Int.MAX_VALUE) % palette.size]
                        }
                        val spineWidth = (30 + (book.sizeBytes / 120_000).coerceIn(0L, 22L).toInt()).dp
                        val spineHeight = (150 + (book.title.length * 3).coerceIn(0, 60)).dp
                        val ribbonCount = (bookmarkCounts[book.id] ?: 0).coerceAtMost(4)
                        Column(
                            Modifier.width(spineWidth).height(240.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (ribbonCount > 0) {
                                Row(
                                    Modifier.height(22.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    repeat(ribbonCount) { index ->
                                        Box(
                                            Modifier
                                                .width(5.dp)
                                                .height(22.dp)
                                                .background(ribbonColors[index % ribbonColors.size]),
                                        )
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(22.dp))
                            }
                            Box(
                                Modifier
                                    .width(spineWidth)
                                    .height(spineHeight)
                                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                color.copy(alpha = 0.72f),
                                                color,
                                                color.copy(alpha = 0.62f),
                                            ),
                                        ),
                                    )
                                    .clickable { state.openBookAnimated(book) },
                                contentAlignment = Alignment.Center,
                            ) {
                                // Бинты на корешке.
                                Box(
                                    Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 18.dp)
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(Color.Black.copy(alpha = 0.18f)),
                                )
                                Box(
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 18.dp)
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(Color.Black.copy(alpha = 0.18f)),
                                )
                                Text(
                                    book.title,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        // Текст измеряется как горизонтальная строка высотой корешка,
                                        // а затем поворачивается: иначе в узком корешке видны пара букв.
                                        .layout { measurable, constraints ->
                                            val placeable = measurable.measure(
                                                Constraints(
                                                    maxWidth = constraints.maxHeight,
                                                    maxHeight = constraints.maxWidth,
                                                ),
                                            )
                                            layout(constraints.maxWidth, constraints.maxHeight) {
                                                placeable.place(
                                                    (constraints.maxWidth - placeable.width) / 2,
                                                    (constraints.maxHeight - placeable.height) / 2,
                                                )
                                            }
                                        }
                                        .rotate(-90f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                )
                                if (book.liked) {
                                    Icon(
                                        Icons.Filled.Favorite,
                                        contentDescription = "Понравилась",
                                        tint = Color(0xFFFF6B8A),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(14.dp),
                                    )
                                }
                                if ((progress[book.id]?.percent ?: 0f) > 0f) {
                                    Box(
                                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
        }
    }
}

@Composable
private fun BookMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    state: AppState,
    book: Book,
    progress: LocalProgress?,
    onDelete: (Book) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Открыть") },
            onClick = { onDismiss(); state.openBookAnimated(book) },
        )
        DropdownMenuItem(
            text = { Text(if ((progress?.percent ?: 0f) >= 1f) "Пометить непрочитанной" else "Пометить прочитанной") },
            leadingIcon = { Icon(Icons.Outlined.Check, null) },
            onClick = {
                onDismiss()
                if ((progress?.percent ?: 0f) >= 1f) state.progressStore.clear(book.id)
                else state.progressStore.markFinished(book.id)
            },
        )
        DropdownMenuItem(
            text = { Text(if (book.liked) "Убрать из избранного" else "Понравилась") },
            leadingIcon = {
                Icon(if (book.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, null)
            },
            onClick = {
                onDismiss()
                state.library.update(book.copy(liked = !book.liked))
                if (!book.liked) state.recordFeature("like")
            },
        )
        DropdownMenuItem(
            text = { Text("Поделиться копией…") },
            leadingIcon = { Icon(Icons.Outlined.FileDownload, null) },
            onClick = {
                onDismiss()
                val source = state.library.booksFile(book)
                if (!source.isFile) {
                    state.showMessage("Файл книги не найден")
                } else {
                    val chooser = JFileChooser().apply {
                        dialogTitle = "Сохранить копию книги"
                        selectedFile = File(book.sourceFileName)
                    }
                    if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val target = chooser.selectedFile
                        runCatching { source.copyTo(target, overwrite = true) }
                            .onSuccess { state.showMessage("Копия сохранена: ${target.name}") }
                            .onFailure { state.showMessage("Не удалось сохранить: ${it.message}") }
                    }
                }
            },
        )
        DropdownMenuItem(
            text = { Text("Удалить") },
            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
            onClick = { onDismiss(); onDelete(book) },
        )
    }
}
