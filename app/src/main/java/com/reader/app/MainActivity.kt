package com.reader.app

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.reader.app.data.ReaderSettings
import com.reader.app.data.SettingsStore
import com.reader.app.ui.LibraryScreen
import com.reader.app.ui.ReaderScreen
import com.reader.app.ui.ReaderVolumeKeys
import com.reader.app.ui.theme.ReaderAppTheme

class MainActivity : ComponentActivity() {

    /**
     * Кнопки громкости в читалке листают страницы. Обработчик ставит только
     * постраничный режим на время, пока открыт экран чтения и нет шторок.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (ReaderVolumeKeys.handler?.invoke(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsStore = remember { SettingsStore(applicationContext) }
            val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = ReaderSettings())
            ReaderAppTheme(settings.theme) {
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "library") {
                    composable("library") {
                        LibraryScreen(onOpenBook = { id -> navController.navigate("reader/$id") })
                    }
                    composable("reader/{bookId}") { entry ->
                        val bookId = entry.arguments?.getString("bookId").orEmpty()
                        ReaderScreen(bookId = bookId, onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }
}
