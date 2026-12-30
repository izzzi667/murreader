package com.reader.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reader.app.data.AppIconTheme
import com.reader.app.data.StartScreen
import com.reader.app.desktop.DesktopGamification
import com.reader.app.data.UpdateClient
import com.reader.app.desktop.ui.BookOpeningOverlay
import com.reader.app.desktop.ui.CatIcon
import com.reader.app.desktop.ui.DESKTOP_VERSION
import com.reader.app.desktop.ui.DesktopTtsMiniPlayer
import com.reader.app.desktop.ui.LibraryScreen
import com.reader.app.desktop.ui.NotesScreen
import com.reader.app.desktop.ui.OpdsScreen
import com.reader.app.desktop.ui.ReaderScreen
import com.reader.app.desktop.ui.SettingsScreen
import com.reader.app.desktop.ui.StatsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Корневой экран: боковая навигация или открытая книга поверх неё. */
@Composable
fun AppRoot(
    state: AppState,
    windowFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    /** Не открывать последнюю книгу при запуске с файлом в аргументах. */
    autoOpenLastBook: Boolean = true,
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        val text = state.message ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = text,
            actionLabel = state.messageActionLabel,
        )
        if (result == SnackbarResult.ActionPerformed) {
            state.messageAction?.invoke()
        }
        state.showMessage(null)
    }
    // «Стартовый экран: последняя книга» из настроек.
    LaunchedEffect(Unit) {
        if (autoOpenLastBook && state.settings.reader.startScreen == StartScreen.LastBook) {
            state.settings.lastBookId?.let { id ->
                state.books.firstOrNull { it.id == id }?.let { state.openBook(it) }
            }
        }
    }

    val pendingUnlocks by state.statsStore.recentUnlocks.collectAsState()
    LaunchedEffect(pendingUnlocks) {
        val id = pendingUnlocks.firstOrNull() ?: return@LaunchedEffect
        state.statsStore.consumeUnlock(id)
        val def = DesktopGamification.achievements.firstOrNull { it.id == id }
        if (def != null) state.showMessage("Достижение получено: ${def.title}")
    }

    // Необязательная проверка обновлений при запуске: не чаще раза в сутки, ошибки молчат.
    LaunchedEffect(Unit) {
        val settings = state.settings
        val due = System.currentTimeMillis() - settings.updatesLastCheckAt >= 24 * 60 * 60 * 1000L
        if (!settings.reader.checkUpdatesOnStartup || !due) return@LaunchedEffect
        state.updateSettings { it.copy(updatesLastCheckAt = System.currentTimeMillis()) }
        val release = runCatching {
            withContext(Dispatchers.IO) { UpdateClient().fetchLatestRelease() }
        }.getOrNull() ?: return@LaunchedEffect
        if (UpdateClient.isNewerVersion(release.version, DESKTOP_VERSION)) {
            state.showMessage("Доступна версия ${release.version}: ${release.pageUrl}")
        }
    }

    val libraryBooks by state.library.books.collectAsState()
    val notes by state.notesStore.data.collectAsState()
    val authorCount = remember(libraryBooks) {
        libraryBooks.map { it.author?.takeIf { a -> a.isNotBlank() } ?: "Без автора" }.distinct().size
    }
    val quoteCount = notes.quotes.values.sumOf { it.size }
    val bookmarkCount = notes.bookmarks.values.sumOf { it.size }

    val book = state.readingBook
    var lastTtsBookId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.tts.bookId) {
        state.tts.bookId?.let { lastTtsBookId = it }
    }
    LaunchedEffect(state.tts.active, state.tts.playing, state.readingBook) {
        val id = state.tts.bookId ?: lastTtsBookId
        if (state.readingBook == null && id != null) {
            state.statsStore.setListening(state.tts.active && state.tts.playing, id)
        }
    }
    LaunchedEffect(state.settings.reader.progressBlockEnabled) {
        if (!state.settings.reader.progressBlockEnabled && state.section == AppSection.Stats) {
            state.navigate(AppSection.Library)
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            if (book != null) {
                ReaderScreen(
                    state = state,
                    book = book,
                    windowFullscreen = windowFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                )
            } else {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .width(108.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 8.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier.padding(bottom = 14.dp).size(54.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            com.reader.app.desktop.ui.ResourceImage(
                                path = "logo.png",
                                contentDescription = "Мурридер",
                                modifier = Modifier.size(54.dp),
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            )
                        }
                        NavItem(Icons.Outlined.MenuBook, "Книги", state.section == AppSection.Library, libraryBooks.size.takeIf { it > 0 }?.toString(), catName = "book", useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat) {
                            state.navigate(AppSection.Library)
                        }
                        NavItem(Icons.Outlined.People, "Авторы", state.section == AppSection.Authors, authorCount.takeIf { it > 0 }?.toString(), catName = "description", useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat) {
                            state.navigate(AppSection.Authors)
                        }
                        NavItem(Icons.Outlined.FormatQuote, "Цитаты", state.section == AppSection.Quotes, quoteCount.takeIf { it > 0 }?.toString(), catName = "format_quote", useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat) {
                            state.navigate(AppSection.Quotes)
                        }
                        NavItem(Icons.Outlined.Bookmarks, "Закладки", state.section == AppSection.Bookmarks, bookmarkCount.takeIf { it > 0 }?.toString(), catName = "bookmark", useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat) {
                            state.navigate(AppSection.Bookmarks)
                        }
                        if (state.settings.reader.progressBlockEnabled) {
                            NavItem(Icons.Outlined.EmojiEvents, "Прогресс", state.section == AppSection.Stats, catName = "view_week", useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat) {
                                state.navigate(AppSection.Stats)
                            }
                        }
                        NavItem(Icons.Outlined.CloudDownload, "OPDS", state.section == AppSection.Opds, catName = "cloud", useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat) {
                            state.navigate(AppSection.Opds)
                        }
                        Spacer(Modifier.weight(1f))
                        NavItem(
                            Icons.Outlined.Sync,
                            if (state.syncRunning) "Синхронизация…" else "Синхронизация",
                            selected = false,
                            catName = "cloud_sync",
                            useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat,
                        ) {
                            if (!state.syncRunning) state.syncAllNow()
                        }
                        NavItem(Icons.Outlined.Settings, "Настройки", state.section == AppSection.Settings, catName = "settings", useCatIcons = state.settings.reader.iconTheme == AppIconTheme.Cat) {
                            state.navigate(AppSection.Settings)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when (state.section) {
                            AppSection.Library -> LibraryScreen(state, authorsMode = false)
                            AppSection.Authors -> LibraryScreen(state, authorsMode = true)
                            AppSection.Quotes -> NotesScreen(state, quotesTab = true)
                            AppSection.Bookmarks -> NotesScreen(state, quotesTab = false)
                            AppSection.Opds -> OpdsScreen(state)
                            AppSection.Stats -> StatsScreen(state)
                            AppSection.Settings -> SettingsScreen(state)
                        }
                    }
                }
            }
            if (state.tts.active && state.readingBook == null) {
                DesktopTtsMiniPlayer(
                    player = state.tts,
                    settings = state.settings.reader,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                )
            }
            state.openingBook?.let { book ->
                BookOpeningOverlay(state, book)
            }
            SnackbarHost(
                snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(
                    bottom = if (state.tts.active && state.readingBook == null) 96.dp else 24.dp,
                    start = 24.dp,
                    end = 24.dp,
                ),
            )

            state.conflict?.let { conflict ->
                AlertDialog(
                    onDismissRequest = { state.resolveConflict(takeRemote = false) },
                    title = { Text("Прогресс отличается") },
                    text = {
                        Text(
                            "«${conflict.book.title}»: на сервере позиция " +
                                "«${(conflict.remote.percent * 100).toInt()}%»" +
                                (conflict.remote.device?.let { ", устройство: $it" } ?: "") +
                                ". Оставить локальную позицию или перейти на серверную?",
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { state.resolveConflict(takeRemote = true) }) {
                            Text("Взять серверную")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { state.resolveConflict(takeRemote = false) }) {
                            Text("Оставить мою")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun NavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    badge: String? = null,
    catName: String? = null,
    useCatIcons: Boolean = false,
    onClick: () -> Unit,
) {
    val content = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .width(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            if (useCatIcons && catName != null) {
                CatIcon(
                    name = catName,
                    contentDescription = label,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Icon(
                    icon,
                    contentDescription = label,
                    modifier = Modifier.size(22.dp),
                    tint = content,
                )
            }
            if (badge != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(start = 14.dp)
                        .height(16.dp)
                        .widthIn(min = 16.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        badge,
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
        Text(
            label,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 3.dp),
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
