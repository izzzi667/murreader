package com.reader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.reader.app.data.AccentColor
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

/** Чистый чёрный для OLED: экономит батарею и не светит фоном. */
private val OledScheme = darkColorScheme(
    primary = Color(0xFFD9BE9F),
    onPrimary = Color(0xFF3E2D1A),
    primaryContainer = Color(0xFF55432E),
    onPrimaryContainer = Color(0xFFF6E5D1),
    secondary = Color(0xFFC9B8A6),
    background = Color.Black,
    onBackground = Color(0xFFE6E1D9),
    surface = Color.Black,
    onSurface = Color(0xFFE6E1D9),
    surfaceVariant = Color(0xFF1C1A18),
    onSurfaceVariant = Color(0xFFCFC5B8),
)

/** Ночь: тёмно-синие тона для чтения при выключенном свете. */
private val NightScheme = darkColorScheme(
    primary = Color(0xFFA8C7F0),
    onPrimary = Color(0xFF0D2238),
    primaryContainer = Color(0xFF1E3A5C),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = Color(0xFF9FB6CE),
    background = Color(0xFF0D1420),
    onBackground = Color(0xFFDCE6F2),
    surface = Color(0xFF131C2B),
    onSurface = Color(0xFFDCE6F2),
    surfaceVariant = Color(0xFF1E2A3D),
    onSurfaceVariant = Color(0xFFB8C6D9),
)

/** Какао: тёплый коричневый вариант тёмной темы. */
private val CocoaScheme = darkColorScheme(
    primary = Color(0xFFE8B98F),
    onPrimary = Color(0xFF3A2413),
    primaryContainer = Color(0xFF53361F),
    onPrimaryContainer = Color(0xFFFFE0C4),
    secondary = Color(0xFFD3B39A),
    background = Color(0xFF1E1410),
    onBackground = Color(0xFFF0E0D2),
    surface = Color(0xFF271B15),
    onSurface = Color(0xFFF0E0D2),
    surfaceVariant = Color(0xFF3A2A20),
    onSurfaceVariant = Color(0xFFD9C2AF),
)

/** Оттенок акцента для превью в настройках. */
internal val AccentColor.swatch: Color get() = light

/** Оттенок акцента для светлых и тёмных тем: на светлом фоне нужен темнее. */
private val AccentColor.light: Color
    get() = when (this) {
        AccentColor.Default -> Color(0xFF7A5A3A)
        AccentColor.Amber -> Color(0xFF9A6B00)
        AccentColor.Rose -> Color(0xFFA34A6B)
        AccentColor.Sage -> Color(0xFF4F7A52)
        AccentColor.Sky -> Color(0xFF3F6E8C)
        AccentColor.Lilac -> Color(0xFF7A5A9E)
    }

private val AccentColor.dark: Color
    get() = when (this) {
        AccentColor.Default -> Color(0xFFD9BE9F)
        AccentColor.Amber -> Color(0xFFF0C36B)
        AccentColor.Rose -> Color(0xFFF2A7C0)
        AccentColor.Sage -> Color(0xFFA8D5A9)
        AccentColor.Sky -> Color(0xFF9CCBE8)
        AccentColor.Lilac -> Color(0xFFCDB6F0)
    }

@Composable
fun ReaderAppTheme(theme: ReaderTheme, accent: AccentColor = AccentColor.Default, content: @Composable () -> Unit) {
    val dark = when (theme) {
        ReaderTheme.System -> isSystemInDarkTheme()
        ReaderTheme.Light, ReaderTheme.Sepia -> false
        ReaderTheme.Dark, ReaderTheme.Oled, ReaderTheme.Night, ReaderTheme.Cocoa -> true
    }
    val scheme = when (theme) {
        ReaderTheme.System -> if (dark) DarkScheme else LightScheme
        ReaderTheme.Light -> LightScheme
        ReaderTheme.Sepia -> SepiaScheme
        ReaderTheme.Dark -> DarkScheme
        ReaderTheme.Oled -> OledScheme
        ReaderTheme.Night -> NightScheme
        ReaderTheme.Cocoa -> CocoaScheme
    }
    val accented = if (accent == AccentColor.Default) {
        scheme
    } else {
        scheme.copy(
            primary = if (dark) accent.dark else accent.light,
            onPrimary = if (dark) Color(0xFF1E1E1E) else Color.White,
        )
    }
    MaterialTheme(colorScheme = accented, content = content)
}
