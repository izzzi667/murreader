package com.reader.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.reader.app.data.AppIconTheme
import com.reader.app.data.AppOrientation
import com.reader.app.data.BookPosition
import com.reader.app.data.LibraryRepository
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReadingStatsRepository
import com.reader.app.data.SettingsStore
import com.reader.app.data.StartScreen
import com.reader.app.data.UpdateController
import com.reader.app.ui.LibraryScreen
import com.reader.app.ui.LocalCatIcons
import com.reader.app.ui.OpdsScreen
import com.reader.app.ui.QuoteCardEditorHost
import com.reader.app.ui.ReaderScreen
import com.reader.app.ui.ReaderVolumeKeys
import com.reader.app.ui.TtsPlayback
import com.reader.app.ui.UpdateDialogHost
import com.reader.app.ui.theme.ReaderAppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

class MainActivity : FragmentActivity() {

    /** URI книг, пришедших через VIEW/SEND; обрабатываются после появления навигации. */
    private val incomingUris = MutableStateFlow<List<Uri>>(emptyList())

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
        TtsPlayback.controller(this).cast.initialize(this)
        if (savedInstanceState == null) handleIncomingIntent(intent)
        enableEdgeToEdge()
        setContent {
            val incoming by incomingUris.collectAsStateWithLifecycle()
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

            // Необязательная фоновая проверка обновлений: не чаще раза в сутки и не блокирует запуск.
            LaunchedEffect(Unit) {
                UpdateController.get(applicationContext).checkOnStartupIfDue()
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
                        val context = LocalContext.current
                        LaunchedEffect(incoming) {
                            if (incoming.isEmpty()) return@LaunchedEffect
                            val repository = LibraryRepository.get(context)
                            val results = repository.importUris(incoming)
                            val openResult = results.firstNotNullOfOrNull { result ->
                                when (result) {
                                    is LibraryRepository.ImportUriResult.Imported -> result
                                    is LibraryRepository.ImportUriResult.Existing -> result
                                    is LibraryRepository.ImportUriResult.Failed -> null
                                }
                            }
                            val book = when (openResult) {
                                is LibraryRepository.ImportUriResult.Imported -> openResult.book
                                is LibraryRepository.ImportUriResult.Existing -> openResult.book
                                is LibraryRepository.ImportUriResult.Failed, null -> null
                            }
                            if (book != null) {
                                if (openResult is LibraryRepository.ImportUriResult.Existing) {
                                    Toast.makeText(
                                        context,
                                        R.string.book_already_in_library,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                navController.navigate("reader/${book.id}")
                            } else {
                                val reason = results
                                    .filterIsInstance<LibraryRepository.ImportUriResult.Failed>()
                                    .firstOrNull()?.reason
                                    ?: "Не удалось открыть книгу"
                                Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                            }
                            incomingUris.value = emptyList()
                        }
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
                                    LibraryScreen(
                                        onOpenBook = { id -> navController.navigate("reader/$id") },
                                        onOpenBookAt = { id, position ->
                                            navController.navigate("reader/$id/${position.chapterIndex}/${position.paragraphIndex}")
                                        },
                                        onOpenOpds = { navController.navigate("opds") },
                                    )
                                }
                                composable("opds") {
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
                            UpdateDialogHost()
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val uris = extractIncomingUris(intent)
        if (uris.isNotEmpty()) {
            incomingUris.value = incomingUris.value + uris
        }
    }

    private fun extractIncomingUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                uris.orEmpty()
            }
            else -> emptyList()
        }
    }
}
