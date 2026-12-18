package com.reader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.reader.app.data.ReaderTheme

private val LightScheme = lightColorScheme(
    primary = Color(0xFF7A5A3A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF3E2CE),
    onPrimaryContainer = Color(0xFF2B1D0E),
    secondary = Color(0xFF6B5B4B),
    background = Color(0xFFFDF8F2),
    onBackground = Color(0xFF201A15),
    surface = Color(0xFFFDF8F2),
    onSurface = Color(0xFF201A15),
    surfaceVariant = Color(0xFFEFE4D8),
    onSurfaceVariant = Color(0xFF4E453C),
)

private val SepiaScheme = lightColorScheme(
    primary = Color(0xFF8B5E34),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEBD9BE),
    onPrimaryContainer = Color(0xFF33200D),
    secondary = Color(0xFF7A6650),
    background = Color(0xFFF4ECD8),
    onBackground = Color(0xFF3B2F22),
    surface = Color(0xFFF4ECD8),
    onSurface = Color(0xFF3B2F22),
    surfaceVariant = Color(0xFFE7DCC6),
    onSurfaceVariant = Color(0xFF5A4C3B),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFD9BE9F),
    onPrimary = Color(0xFF3E2D1A),
    primaryContainer = Color(0xFF55432E),
    onPrimaryContainer = Color(0xFFF6E5D1),
    secondary = Color(0xFFC9B8A6),
    background = Color(0xFF121212),
    onBackground = Color(0xFFE6E1D9),
    surface = Color(0xFF1A1A1A),
    onSurface = Color(0xFFE6E1D9),
    surfaceVariant = Color(0xFF2A2622),
    onSurfaceVariant = Color(0xFFCFC5B8),
)

@Composable
fun ReaderAppTheme(theme: ReaderTheme, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = when (theme) {
        ReaderTheme.System -> if (dark) DarkScheme else LightScheme
        ReaderTheme.Light -> LightScheme
        ReaderTheme.Sepia -> SepiaScheme
        ReaderTheme.Dark -> DarkScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
