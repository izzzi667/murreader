package com.reader.app

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.reader.app.data.AppIconTheme
import com.reader.app.data.AppOrientation
import com.reader.app.data.BookPosition
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingStatsRepository
import com.reader.app.data.SettingsStore
import com.reader.app.data.StartScreen
import com.reader.app.ui.LibraryScreen
import com.reader.app.ui.LocalCatIcons
import com.reader.app.ui.OpdsScreen
import com.reader.app.ui.QuoteCardEditorHost
import com.reader.app.ui.ReaderScreen
import com.reader.app.ui.ReaderVolumeKeys
import com.reader.app.ui.TtsPlayback
import com.reader.app.ui.theme.ReaderAppTheme
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {

    /**
     * Кнопки громкости в читалке листают страницы. Обработчик ставит только
     * постраничный режим на время, пока открыт экран чтения и нет шторок.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) TtsPlayback.notifyActivity()
        if (ReaderVolumeKeys.handler?.invoke(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        ReadingStatsRepository.get(applicationContext).onAppForeground()
    }

    override fun onStop() {
        ReadingStatsRepository.get(applicationContext).onAppBackground()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsStore = remember { SettingsStore(applicationContext) }
            val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = ReaderSettings())

            // Блокировка ориентации по выбору пользователя.
            LaunchedEffect(settings.orientation) {
                requestedOrientation = when (settings.orientation) {
                    AppOrientation.Auto -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    AppOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    AppOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }

            // Что открыть при запуске: библиотеку или последнюю книгу.
            var startDestination by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) {
                val loaded = settingsStore.settings.first()
                val lastBook = settingsStore.lastBookId().first()
                startDestination =
                    if (loaded.startScreen == StartScreen.LastBook && !lastBook.isNullOrBlank()) {
                        "reader/$lastBook"
                    } else {
                        "library"
                    }
            }

            ReaderAppTheme(settings.theme, settings.accent) {
                CompositionLocalProvider(LocalCatIcons provides (settings.iconTheme == AppIconTheme.Cat)) {
                    val destination = startDestination
                    if (destination != null) {
                        val navController = rememberNavController()
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(PointerEventPass.Initial)
                                            TtsPlayback.notifyActivity()
                                        }
                                    }
                                },
                        ) {
                            NavHost(
                                modifier = Modifier.fillMaxSize(),
                                navController = navController,
                                startDestination = destination,
                            ) {
                                composable("library") {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .windowInsetsPadding(WindowInsets.safeDrawing),
                                    ) {
                                        LibraryScreen(
                                            onOpenBook = { id -> navController.navigate("reader/$id") },
                                            onOpenBookAt = { id, position ->
                                                navController.navigate("reader/$id/${position.chapterIndex}/${position.paragraphIndex}")
                                            },
                                            onOpenOpds = { navController.navigate("opds") },
                                        )
                                    }
                                }
                                composable("opds") {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .windowInsetsPadding(WindowInsets.safeDrawing),
                                    ) {
                                        OpdsScreen(
                                            onBack = { navController.popBackStack() },
                                            onHome = {
                                                if (!navController.popBackStack("library", inclusive = false)) {
                                                    navController.navigate("library") {
                                                        popUpTo(navController.graph.id) { inclusive = true }
                                                    }
                                                }
                                            },
                                            onOpenBook = { id -> navController.navigate("reader/$id") },
                                        )
                                    }
                                }
                                composable("reader/{bookId}") { entry ->
                                    val bookId = entry.arguments?.getString("bookId").orEmpty()
                                    ReaderScreen(
                                        bookId = bookId,
                                        onBack = {
                                            if (!navController.popBackStack()) {
                                                navController.navigate("library") {
                                                    popUpTo(navController.graph.id) { inclusive = true }
                                                }
                                            }
                                        },
                                    )
                                }
                                // Открытие книги сразу на позиции цитаты из библиотеки.
                                composable("reader/{bookId}/{chapter}/{paragraph}") { entry ->
                                    val bookId = entry.arguments?.getString("bookId").orEmpty()
                                    val chapter = entry.arguments?.getString("chapter")?.toIntOrNull() ?: 0
                                    val paragraph = entry.arguments?.getString("paragraph")?.toIntOrNull() ?: 0
                                    ReaderScreen(
                                        bookId = bookId,
                                        startPosition = BookPosition(chapter, paragraph),
                                        onBack = {
                                            if (!navController.popBackStack()) {
                                                navController.navigate("library") {
                                                    popUpTo(navController.graph.id) { inclusive = true }
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                            QuoteCardEditorHost()
                        }
                    }
                }
            }
        }
    }
}
