package com.reader.app.desktop.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.reader.app.data.AccentColor
import com.reader.app.data.AppIconTheme
import com.reader.app.data.CertificateTrustMode
import com.reader.app.data.KosyncChecksum
import com.reader.app.data.KosyncConflict
import com.reader.app.data.LibrarySort
import com.reader.app.data.LibraryViewMode
import com.reader.app.data.PageTurn
import com.reader.app.data.ProgressDisplay
import com.reader.app.data.QuoteColor
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderFontWeight
import com.reader.app.data.ReaderTheme
import com.reader.app.data.StartScreen
import com.reader.app.data.SileroTtsClient
import com.reader.app.data.TranslationEngine
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsNoteMode
import com.reader.app.data.TranslationLanguage
import com.reader.app.data.formatSpeechDictionaryRows
import com.reader.app.data.parseSpeechDictionaryRows
import com.reader.app.desktop.AppDirs
import com.reader.app.desktop.AppState
import com.reader.app.desktop.DesktopReaderMode
import com.reader.app.desktop.readerMode
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Полные настройки десктопного приложения по вкладкам, как в Android-версии. */
@Composable
fun SettingsScreen(state: AppState, onBack: (() -> Unit)? = null) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "Читалка",
        "Экран",
        "Библиотека",
        "Прогресс",
        "Озвучка",
        "Заметки",
        "Сервисы",
        "Синхронизация",
        "Копия",
        "О программе",
    )
    // На широком мониторе настройки не растягиваются на всю ширину: колонка
    // ограничена 760 dp и центрируется, как на планшете в Android-версии.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .fillMaxHeight(),
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.padding(end = 4.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "К чтению")
                    }
                }
                Text("Настройки", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
            SettingsTabs(tabs, tab) { tab = it }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                when (tab) {
                    0 -> ReadingSettings(state)
                    1 -> ScreenSettings(state)
                    2 -> LibrarySettings(state)
                    3 -> ProgressSettings(state)
                    4 -> TtsSettings(state)
                    5 -> NotesSettings(state)
                    6 -> ServicesSettings(state)
                    7 -> SyncSettings(state)
                    8 -> BackupSettings(state)
                    9 -> AboutSettings(state)
                }
            }
        }
    }
}

/** Вкладки настроек в несколько строк: переносятся по ширине без горизонтальной прокрутки. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SettingsTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tabs.forEachIndexed { index, title ->
            FilterChip(
                selected = selected == index,
                onClick = { onSelect(index) },
                label = { Text(title) },
            )
        }
    }
}

@Composable
private fun ReadingSettings(state: AppState) {
    val settings = state.settings.reader
    SectionTitle("Оформление текста")
    SettingRow("Шрифт") {
        DropdownPicker(settings.font, ReaderFont.entries, ::fontLabel) { value ->
            state.updateReader { it.copy(font = value) }
        }
    }
    SettingRow("Насыщенность") {
        DropdownPicker(settings.fontWeight, ReaderFontWeight.entries, ::weightLabel) { value ->
            state.updateReader { it.copy(fontWeight = value) }
        }
    }
    SettingRow("Выравнивание") {
        DropdownPicker(settings.align, ReaderAlign.entries, ::alignLabel) { value ->
            state.updateReader { it.copy(align = value) }
        }
    }
    SettingRow("Режим чтения") {
        val mode = state.settings.readerMode
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DesktopReaderMode.entries.forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { state.setReaderMode(option) },
                    label = { Text(option.label) },
                )
            }
        }
    }
    if (state.settings.readerMode == DesktopReaderMode.Rsvp) {
        Text(
            "RSVP: слова показываются по одному на фиксированной точке ORP. " +
                "Пробел запускает и ставит чтение на паузу, стрелки ←/→ переключают слова. " +
                "Настройки режима также открываются кнопкой в самом RSVP-экране.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        DesktopRsvpSettingsControls(state)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
    }
    SettingRow("Размер шрифта") {
        NumberStepper(settings.fontSizeSp, 12f, 40f, 1f) { value ->
            state.updateReader { it.copy(fontSizeSp = value) }
        }
    }
    SettingRow("Межстрочный интервал") {
        NumberStepper(settings.lineHeight, 1f, 2.5f, 0.1f) { value ->
            state.updateReader { it.copy(lineHeight = value) }
        }
    }
    SettingRow("Поля страницы") {
        NumberStepper(settings.pageMarginHorizontal, 8f, 80f, 2f) { value ->
            state.updateReader { it.copy(pageMarginHorizontal = value) }
        }
    }
    SettingRow("Поля сверху и снизу") {
        NumberStepper(settings.pageMarginVertical, 8f, 60f, 2f) { value ->
            state.updateReader { it.copy(pageMarginVertical = value) }
        }
    }
    SettingRow("Красная строка") {
        FilterChip(
            selected = settings.firstLineIndent,
            onClick = { state.updateReader { it.copy(firstLineIndent = !settings.firstLineIndent) } },
            label = { Text(if (settings.firstLineIndent) "Вкл." else "Выкл.") },
        )
    }
    SettingRow("Переносы слов") {
        FilterChip(
            selected = settings.hyphenation,
            onClick = { state.updateReader { it.copy(hyphenation = !settings.hyphenation) } },
            label = { Text(if (settings.hyphenation) "Вкл." else "Выкл.") },
        )
    }
    SettingRow("Отступ между абзацами") {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0..2).forEach { gap ->
                FilterChip(
                    selected = settings.paragraphGap == gap,
                    onClick = { state.updateReader { it.copy(paragraphGap = gap) } },
                    label = { Text("$gap") },
                )
            }
        }
    }
    SettingRow("Перелистывание") {
        DropdownPicker(settings.pageTurn, PageTurn.entries, ::pageTurnLabel) { value ->
            state.updateReader { it.copy(pageTurn = value) }
        }
    }
    SettingRow("Сноски") {
        DropdownPicker(settings.noteDisplay, com.reader.app.data.NoteDisplay.entries, ::noteLabel) { value ->
            state.updateReader { it.copy(noteDisplay = value) }
        }
    }

}

@Composable
private fun ScreenSettings(state: AppState) {
    val settings = state.settings.reader
    SectionTitle("Тема и фон")
    SettingRow("Тема") {
        DropdownPicker(settings.theme, ReaderTheme.entries, ::themeLabel) { value ->
            state.updateReader { it.copy(theme = value) }
        }
    }
    SettingRow("Акцент") {
        DropdownPicker(settings.accent, AccentColor.entries, {
            when (it) {
                AccentColor.Default -> "Тёплый по умолчанию"
                AccentColor.Amber -> "Янтарный"
                AccentColor.Rose -> "Розовый"
                AccentColor.Sage -> "Шалфей"
                AccentColor.Sky -> "Небо"
                AccentColor.Lilac -> "Сирень"
            }
        }) { value -> state.updateReader { it.copy(accent = value) } }
    }
    SettingRow("Тема иконок") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AppIconTheme.entries.forEach { theme ->
                FilterChip(
                    selected = settings.iconTheme == theme,
                    onClick = { state.updateReader { it.copy(iconTheme = theme) } },
                    label = { Text(if (theme == AppIconTheme.Cat) "Кошачьи" else "Обычные") },
                )
            }
        }
    }
    SettingRow("Текстура фона") {
        DropdownPicker(settings.texture, com.reader.app.data.PaperTexture.entries, ::textureLabel) { value ->
            state.updateReader { it.copy(texture = value) }
        }
    }
    SettingRow("Две колонки в альбомной ориентации") {
        FilterChip(
            selected = settings.twoColumnLandscape,
            onClick = { state.updateReader { it.copy(twoColumnLandscape = !settings.twoColumnLandscape) } },
            label = { Text(if (settings.twoColumnLandscape) "Вкл." else "Выкл.") },
        )
    }
    SectionTitle("Строка состояния")
    SettingRow("Часы") {
        FilterChip(
            selected = settings.showClock,
            onClick = { state.updateReader { it.copy(showClock = !settings.showClock) } },
            label = { Text(if (settings.showClock) "Вкл." else "Выкл.") },
        )
    }
    SettingRow("Глава и страница") {
        FilterChip(
            selected = settings.showStatus,
            onClick = { state.updateReader { it.copy(showStatus = !settings.showStatus) } },
            label = { Text(if (settings.showStatus) "Вкл." else "Выкл.") },
        )
    }
    SettingRow("Процент и полоса прогресса") {
        FilterChip(
            selected = settings.showProgress,
            onClick = { state.updateReader { it.copy(showProgress = !settings.showProgress) } },
            label = { Text(if (settings.showProgress) "Вкл." else "Выкл.") },
        )
    }
    SectionTitle("Полноэкранный режим")
    SettingRow("Часы") {
        FilterChip(
            selected = settings.fullscreenClock,
            onClick = { state.updateReader { it.copy(fullscreenClock = !settings.fullscreenClock) } },
            label = { Text(if (settings.fullscreenClock) "Вкл." else "Выкл.") },
        )
    }
    SettingRow("Процент и полоса прогресса") {
        FilterChip(
            selected = settings.fullscreenProgress,
            onClick = { state.updateReader { it.copy(fullscreenProgress = !settings.fullscreenProgress) } },
            label = { Text(if (settings.fullscreenProgress) "Вкл." else "Выкл.") },
        )
    }
}

@Composable
private fun ProgressSettings(state: AppState) {
    val settings = state.settings.reader
    var confirmReset by remember { mutableStateOf(false) }
    SectionTitle("Прогресс")
    SettingRow("Показывать раздел «Прогресс»") {
        FilterChip(
            selected = settings.progressBlockEnabled,
            onClick = { state.updateReader { it.copy(progressBlockEnabled = !settings.progressBlockEnabled) } },
            label = { Text(if (settings.progressBlockEnabled) "Вкл." else "Выкл.") },
        )
    }
    Text(
        "Прогресс и достижения хранятся локально и синхронизируются через Google Drive.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    SectionTitle("Цель чтения")
    SettingRow("Минут в день") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = {
                state.updateReader { it.copy(dailyGoalMinutes = (settings.dailyGoalMinutes - 5).coerceAtLeast(0)) }
            }) { Text("−") }
            Text(
                if (settings.dailyGoalMinutes <= 0) "Без цели" else "${settings.dailyGoalMinutes} мин",
                modifier = Modifier.width(76.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = {
                state.updateReader { it.copy(dailyGoalMinutes = (settings.dailyGoalMinutes + 5).coerceAtMost(240)) }
            }) { Text("+") }
        }
    }
    SettingRow("Показывать прогресс") {
        DropdownPicker(settings.progressDisplay, ProgressDisplay.entries, {
            when (it) {
                ProgressDisplay.Percent -> "Процентом"
                ProgressDisplay.Pages -> "Страницами"
            }
        }) { value -> state.updateReader { it.copy(progressDisplay = value) } }
    }
    TextButton(onClick = { confirmReset = true }) {
        Text("Сбросить статистику и достижения", color = MaterialTheme.colorScheme.error)
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Сбросить статистику?") },
            text = { Text("Серии, время чтения и достижения будут удалены. Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    state.statsStore.resetAll()
                    state.showMessage("Статистика сброшена")
                }) { Text("Сбросить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun NotesSettings(state: AppState) {
    val settings = state.settings.reader
    SectionTitle("Цвета цитат")
    QuoteColor.entries.forEach { color ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(14.dp)
                    .background(quoteColorValue(color), RoundedCornerShape(7.dp)),
            )
            OutlinedTextField(
                value = settings.quoteColorNames[color].orEmpty(),
                onValueChange = { value ->
                    state.updateReader {
                        it.copy(quoteColorNames = it.quoteColorNames + (color to value))
                    }
                },
                placeholder = { Text(quoteColorNames(state)[color] ?: color.name) },
                label = { Text("Название цвета") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
    Text(
        "Пустое название — используется стандартное. Названия показываются в заметках и в меню цитаты.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun LibrarySettings(state: AppState) {
    val settings = state.settings.reader
    SectionTitle("Библиотека")
    SettingRow("Вид по умолчанию") {
        DropdownPicker(settings.libraryViewMode, LibraryViewMode.entries, {
            when (it) {
                LibraryViewMode.List -> "Список"
                LibraryViewMode.Grid -> "Обложки"
                LibraryViewMode.Shelf -> "Полка"
            }
        }) { value -> state.updateReader { it.copy(libraryViewMode = value) } }
    }
    SettingRow("Сортировка") {
        DropdownPicker(settings.librarySort, LibrarySort.entries, {
            when (it) {
                LibrarySort.Added -> "Сначала новые"
                LibrarySort.Title -> "По названию"
                LibrarySort.Author -> "По автору"
            }
        }) { value -> state.updateReader { it.copy(librarySort = value) } }
    }
    SettingRow("Стартовый экран") {
        DropdownPicker(settings.startScreen, StartScreen.entries, {
            when (it) {
                StartScreen.Library -> "Библиотека"
                StartScreen.LastBook -> "Последняя книга"
            }
        }) { value -> state.updateReader { it.copy(startScreen = value) } }
    }
    SettingRow("Анимация открытия книги") {
        FilterChip(
            selected = settings.libraryOpenAnimation,
            onClick = { state.updateReader { it.copy(libraryOpenAnimation = !settings.libraryOpenAnimation) } },
            label = { Text(if (settings.libraryOpenAnimation) "Вкл." else "Выкл.") },
        )
    }
    Spacer(Modifier.height(12.dp))
    Text(
        "Данные приложения: ${AppDirs.data.absolutePath}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SyncSettings(state: AppState) {
    val kosync = state.settings.kosync
    val scope = rememberCoroutineScope()
    SectionTitle("KOSync — прогресс чтения")
    Text(
        "Совместимо с KOReader и другими читалками: сервер хранит позицию по MD5 книги.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    SettingRow("Синхронизация включена") {
        FilterChip(
            selected = kosync.enabled,
            onClick = { state.updateSettings { it.copy(kosync = kosync.copy(enabled = !kosync.enabled)) } },
            label = { Text(if (kosync.enabled) "Вкл." else "Выкл.") },
        )
    }
    SettingTextField("Адрес сервера", kosync.serverUrl) { value ->
        state.updateSettings { it.copy(kosync = kosync.copy(serverUrl = value)) }
    }
    if (com.reader.app.data.NetworkPolicy.requiresInsecureConfirmation(kosync.serverUrl)) {
        Text(
            "Внимание: пароль KOSync будет передаваться по незашифрованному HTTP.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        SettingRow("Разрешить HTTP без шифрования") {
            FilterChip(
                selected = kosync.allowInsecureHttp,
                onClick = {
                    state.updateSettings {
                        it.copy(kosync = kosync.copy(allowInsecureHttp = !kosync.allowInsecureHttp))
                    }
                },
                label = { Text(if (kosync.allowInsecureHttp) "Да" else "Нет") },
            )
        }
    }
    SettingTextField("Логин", kosync.username) { value ->
        state.updateSettings { it.copy(kosync = kosync.copy(username = value)) }
    }
    SettingTextField("Пароль", kosync.password, password = true) { value ->
        state.updateSettings { it.copy(kosync = kosync.copy(password = value)) }
    }
    SettingRow("Как опознавать книгу") {
        DropdownPicker(kosync.checksum, KosyncChecksum.entries, {
            when (it) {
                KosyncChecksum.Content -> "По содержимому файла"
                KosyncChecksum.FileName -> "По имени файла"
            }
        }) { value -> state.updateSettings { it.copy(kosync = kosync.copy(checksum = value)) } }
    }
    SettingRow("При конфликте прогресса") {
        DropdownPicker(kosync.conflict, KosyncConflict.entries, {
            when (it) {
                KosyncConflict.Newest -> "Брать самую свежую"
                KosyncConflict.Ask -> "Спрашивать"
            }
        }) { value -> state.updateSettings { it.copy(kosync = kosync.copy(conflict = value)) } }
    }
    SettingRow("Быстрая синхронизация прогресса") {
        FilterChip(
            selected = state.settings.reader.fastSyncEnabled,
            onClick = {
                state.updateReader { it.copy(fastSyncEnabled = !state.settings.reader.fastSyncEnabled) }
            },
            label = { Text(if (state.settings.reader.fastSyncEnabled) "Вкл." else "Выкл.") },
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Button(
            enabled = kosync.configured,
            onClick = {
                scope.launch {
                    runCatching {
                        state.kosync.authorize(
                            kosync.serverUrl,
                            kosync.username,
                            kosync.password,
                            kosync.allowInsecureHttp,
                        )
                    }
                        .onSuccess { state.showMessage("Подключение есть: $it") }
                        .onFailure { state.showMessage("Ошибка: ${it.message}") }
                }
            },
        ) { Text("Проверить подключение") }
    }
    HorizontalDivider(Modifier.padding(vertical = 18.dp))
    SectionTitle("Google Drive")
    val drive = state.settings.drive
    var driveBusy by remember { mutableStateOf(false) }
    var driveMessage by remember { mutableStateOf<String?>(null) }
    var authUrl by remember { mutableStateOf<String?>(null) }
    Text(
        "Общая скрытая папка приложения на Google Диске. Формат совместим с Android-версией: " +
            "библиотека с файлами книг и обложками, настройки чтения, прогресс, статистика и достижения, " +
            "заметки и фотоцитаты.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    val canConnect = state.driveAuth.hasClient(drive)
    // Поля клиента показываются только в сборке без встроенных OAuth-ключей.
    if (!canConnect) {
        SettingTextField("Client ID", drive.clientId) { value ->
            state.updateSettings { it.copy(drive = drive.copy(clientId = value.trim())) }
        }
        SettingTextField("Client secret", drive.clientSecret, password = true) { value ->
            state.updateSettings { it.copy(drive = drive.copy(clientSecret = value.trim())) }
        }
        Text(
            "В сборку не встроен OAuth-клиент Desktop app. Укажите Client ID и Client secret " +
                "из Google Cloud Console (тип приложения — Desktop app).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
    SettingTextField(
        "Пароль шифрования снапшотов (необязательно)",
        drive.encryptionPassword,
        password = true,
    ) { value ->
        state.updateSettings { it.copy(drive = drive.copy(encryptionPassword = value)) }
    }
    if (drive.refreshToken.isBlank()) {
        Button(
            enabled = !driveBusy && canConnect,
            onClick = {
                driveBusy = true
                authUrl = null
                driveMessage = "Ожидаем подтверждения в браузере…"
                scope.launch {
                    state.driveAuth.connect { authUrl = it }
                        .onSuccess { driveMessage = "Google Drive подключён" }
                        .onFailure { driveMessage = "Не удалось подключить: ${it.message}" }
                    driveBusy = false
                }
            },
            modifier = Modifier.padding(top = 8.dp),
        ) { Text("Войти через Google") }
    } else {
        Row(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Подключено",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Button(
                enabled = !driveBusy,
                onClick = {
                    driveBusy = true
                    scope.launch {
                        state.driveSync.sync { driveMessage = it }
                            .onSuccess { driveMessage = it }
                            .onFailure { driveMessage = "Ошибка синхронизации: ${it.message}" }
                        driveBusy = false
                    }
                },
            ) { Text("Синхронизировать сейчас") }
            TextButton(
                enabled = !driveBusy,
                onClick = {
                    driveBusy = true
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val error = runCatching { state.driveAuth.disconnect() }.exceptionOrNull()
                        authUrl = null
                        driveMessage = error?.message ?: "Google Drive отключён, доступ отозван"
                        driveBusy = false
                    }
                },
            ) { Text("Отключить") }
        }
        Row(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = drive.syncLibrary,
                onClick = { state.updateSettings { it.copy(drive = drive.copy(syncLibrary = !drive.syncLibrary)) } },
                label = { Text("Библиотека") },
            )
            FilterChip(
                selected = drive.syncProgress,
                onClick = { state.updateSettings { it.copy(drive = drive.copy(syncProgress = !drive.syncProgress)) } },
                label = { Text("Прогресс") },
            )
            FilterChip(
                selected = drive.syncNotes,
                onClick = { state.updateSettings { it.copy(drive = drive.copy(syncNotes = !drive.syncNotes)) } },
                label = { Text("Заметки и фотоцитаты") },
            )
        }
        Row(
            Modifier.padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = drive.syncSettings,
                onClick = { state.updateSettings { it.copy(drive = drive.copy(syncSettings = !drive.syncSettings)) } },
                label = { Text("Настройки") },
            )
            FilterChip(
                selected = drive.syncStats,
                onClick = { state.updateSettings { it.copy(drive = drive.copy(syncStats = !drive.syncStats)) } },
                label = { Text("Статистика") },
            )
            FilterChip(
                selected = drive.syncCredentials,
                onClick = { state.updateSettings { it.copy(drive = drive.copy(syncCredentials = !drive.syncCredentials)) } },
                label = { Text("Ключи и пароли") },
            )
        }
        if (drive.syncProgress) {
            Text(
                "Прогресс отправляется в фоне при чтении (не чаще раза в 10 секунд) и подтягивается при открытии книги." +
                    (if (state.settings.reader.fastSyncEnabled) "" else " Для частой отправки включите «Быстрая синхронизация» в KOSync."),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    enabled = !driveBusy && drive.refreshToken.isNotBlank(),
                    onClick = {
                        driveBusy = true
                        scope.launch {
                            val result = state.driveSync.syncProgressNow()
                            driveMessage = result.fold(
                                onSuccess = { it },
                                onFailure = { "Ошибка синхронизации прогресса: ${it.message}" },
                            )
                            driveBusy = false
                        }
                    },
                ) { Text("Синхронизировать прогресс сейчас") }
            }
        }
        if (drive.syncCredentials && drive.encryptionPassword.isBlank()) {
            Text(
                "Ключи API и пароли OPDS/KOSync синхронизируются только при заданном пароле шифрования снапшотов.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        drive.lastSyncResult.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    authUrl?.let { url ->
        Text(
            "Если браузер не открылся, перейдите по адресу:",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 10.dp),
        )
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (driveBusy) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
                driveMessage ?: "Синхронизация…",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    } else {
        driveMessage?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun TtsSettings(state: AppState) {
    val settings = state.settings.reader
    SectionTitle("Озвучка")
    val scope = rememberCoroutineScope()
    var sileroVoices by remember { mutableStateOf(SileroTtsClient.DEFAULT_VOICES) }
    var checking by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf<String?>(null) }
    var dictionaryRows by remember { mutableStateOf(parseSpeechDictionaryRows(settings.ttsPronunciation)) }
    fun saveDictionary(rows: List<Pair<String, String>>) {
        dictionaryRows = rows
        state.updateReader { it.copy(ttsPronunciation = formatSpeechDictionaryRows(rows)) }
    }
    SettingRow("Движок") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TtsEngine.entries.forEach { engine ->
                FilterChip(
                    selected = settings.ttsEngine == engine,
                    onClick = { state.updateReader { it.copy(ttsEngine = engine) } },
                    label = { Text(if (engine == TtsEngine.System) "Системный" else "Silero") },
                )
            }
        }
    }
    Text(
        if (settings.ttsEngine == TtsEngine.System) {
            "Системный TTS использует espeak-ng/espeak, say или PowerShell. Если движок не найден, выберите Silero."
        } else {
            "Silero API: сервер синтезирует речь, десктоп проигрывает WAV."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    if (settings.ttsEngine == TtsEngine.System) {
        SettingTextField("Системный голос", settings.ttsSystemVoice) { value ->
            state.updateReader { it.copy(ttsSystemVoice = value) }
        }
        Text(
            "Пусто — голос по умолчанию. Для espeak можно указать, например, ru или en.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    } else {
        SettingTextField("Адрес сервера", settings.ttsServerUrl) { value ->
            state.updateReader { it.copy(ttsServerUrl = value) }
        }
        SettingTextField("API-ключ", settings.ttsApiKey, password = true) { value ->
            state.updateReader { it.copy(ttsApiKey = value) }
        }
        if (com.reader.app.data.NetworkPolicy.requiresInsecureConfirmation(settings.ttsServerUrl)) {
            Text(
                "Внимание: HTTP передаёт API-ключ и текст открытым текстом.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            SettingRow("Разрешить HTTP без шифрования") {
                FilterChip(
                    selected = settings.ttsAllowInsecureHttp,
                    onClick = {
                        state.updateReader { it.copy(ttsAllowInsecureHttp = !settings.ttsAllowInsecureHttp) }
                    },
                    label = { Text(if (settings.ttsAllowInsecureHttp) "Да" else "Нет") },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                enabled = !checking && settings.ttsServerUrl.isNotBlank(),
                onClick = {
                    checking = true
                    checkStatus = null
                    scope.launch {
                        checkStatus = runCatching {
                            withContext(Dispatchers.IO) {
                                SileroTtsClient().voices(
                                    settings.ttsServerUrl,
                                    settings.ttsApiKey,
                                    settings.ttsCertificateTrust,
                                    settings.ttsCustomCertificate,
                                    settings.ttsAllowInsecureHttp,
                                )
                            }
                        }.fold(
                            onSuccess = { voices ->
                                if (voices.isNotEmpty()) sileroVoices = voices
                                "Сервер доступен: ${voices.size} голосов"
                            },
                            onFailure = { "Ошибка: ${it.message ?: it::class.simpleName}" },
                        )
                        checking = false
                    }
                },
            ) { Text(if (checking) "Проверяем…" else "Проверить сервер") }
        }
        checkStatus?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Text("Голос Silero", style = MaterialTheme.typography.titleSmall)
        sileroVoices.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                row.forEach { voice ->
                    FilterChip(
                        selected = settings.ttsSileroVoice == voice,
                        onClick = { state.updateReader { it.copy(ttsSileroVoice = voice) } },
                        label = { Text(voice) },
                    )
                }
            }
        }
        SettingTextField("Свой голос", settings.ttsSileroVoice) { value ->
            state.updateReader { it.copy(ttsSileroVoice = value) }
        }
        SettingRow("Проверка сертификата") {
            DropdownPicker(settings.ttsCertificateTrust, CertificateTrustMode.entries, {
                when (it) {
                    CertificateTrustMode.System -> "Системный"
                    CertificateTrustMode.Custom -> "Свой сертификат"
                    CertificateTrustMode.Insecure -> "Без проверки"
                }
            }) { value -> state.updateReader { it.copy(ttsCertificateTrust = value) } }
        }
        if (settings.ttsCertificateTrust == CertificateTrustMode.Custom) {
            SettingTextField("Отпечаток SHA-256 или PEM", settings.ttsCustomCertificate) { value ->
                state.updateReader { it.copy(ttsCustomCertificate = value) }
            }
        }
    }
    SettingRow("Скорость речи") {
        NumberStepper(settings.ttsSpeed, 0.5f, 2f, 0.1f) { value ->
            state.updateReader { it.copy(ttsSpeed = value) }
        }
    }
    SettingRow("Тон голоса") {
        NumberStepper(settings.ttsPitch, 0.5f, 2f, 0.1f) { value ->
            state.updateReader { it.copy(ttsPitch = value) }
        }
    }
    Text(
        "Тон применяется к системному TTS; Silero меняет только скорость.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
    )
    SettingRow("Примечания при озвучке") {
        DropdownPicker(settings.ttsNoteMode, TtsNoteMode.entries, {
            when (it) {
                TtsNoteMode.Skip -> "Пропускать"
                TtsNoteMode.SameVoice -> "Читать тем же голосом"
                TtsNoteMode.LowerPitch -> "Читать ниже тоном"
            }
        }) { value -> state.updateReader { it.copy(ttsNoteMode = value) } }
    }
    SectionTitle("Словарь произношения")
    Text(
        "Пары «слово → как произносить». Для ударения: замок → з+амок.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
    )
    dictionaryRows.forEachIndexed { index, (word, value) ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = word,
                onValueChange = { updated ->
                    saveDictionary(
                        dictionaryRows.toMutableList().also {
                            it[index] = updated to it[index].second
                        },
                    )
                },
                label = { Text("Слово") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = value,
                onValueChange = { updated ->
                    saveDictionary(
                        dictionaryRows.toMutableList().also {
                            it[index] = it[index].first to updated
                        },
                    )
                },
                label = { Text("Произношение") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                saveDictionary(dictionaryRows.toMutableList().also { it.removeAt(index) })
            }) {
                Icon(Icons.Outlined.Delete, contentDescription = "Удалить")
            }
        }
    }
    TextButton(onClick = { saveDictionary(dictionaryRows + ("" to "")) }) {
        Text("Добавить слово")
    }

}

@Composable
private fun ServicesSettings(state: AppState) {
    val settings = state.settings.reader
    SectionTitle("Перевод выделенного текста")
    SettingRow("Сервис") {
        DropdownPicker(settings.translationEngine, TranslationEngine.entries, {
            when (it) {
                TranslationEngine.Google -> "Google Translate"
                TranslationEngine.DeepL -> "DeepL"
                TranslationEngine.Yandex -> "Yandex Translate"
                TranslationEngine.LibreTranslate -> "LibreTranslate"
            }
        }) { value -> state.updateReader { it.copy(translationEngine = value) } }
    }
    SettingRow("Язык перевода") {
        DropdownPicker(settings.translationTarget, TranslationLanguage.entries, {
            when (it) {
                TranslationLanguage.Russian -> "Русский"
                TranslationLanguage.English -> "Английский"
                TranslationLanguage.German -> "Немецкий"
                TranslationLanguage.French -> "Французский"
                TranslationLanguage.Spanish -> "Испанский"
                TranslationLanguage.Italian -> "Итальянский"
                TranslationLanguage.Portuguese -> "Португальский"
                TranslationLanguage.Polish -> "Польский"
                TranslationLanguage.Ukrainian -> "Украинский"
                TranslationLanguage.Turkish -> "Турецкий"
                TranslationLanguage.Chinese -> "Китайский"
                TranslationLanguage.Japanese -> "Японский"
                TranslationLanguage.Korean -> "Корейский"
            }
        }) { value -> state.updateReader { it.copy(translationTarget = value) } }
    }
    when (settings.translationEngine) {
        TranslationEngine.DeepL -> SettingTextField("Ключ DeepL", settings.deeplApiKey, password = true) { value ->
            state.updateReader { it.copy(deeplApiKey = value) }
        }
        TranslationEngine.Yandex -> {
            SettingTextField("API-ключ Yandex", settings.yandexApiKey, password = true) { value ->
                state.updateReader { it.copy(yandexApiKey = value) }
            }
            SettingTextField("Каталог (folder id)", settings.yandexFolderId) { value ->
                state.updateReader { it.copy(yandexFolderId = value) }
            }
        }
        TranslationEngine.LibreTranslate -> {
            SettingTextField("Адрес сервера", settings.libreTranslateUrl) { value ->
                state.updateReader { it.copy(libreTranslateUrl = value) }
            }
            if (com.reader.app.data.NetworkPolicy.requiresInsecureConfirmation(settings.libreTranslateUrl)) {
                Text(
                    "Внимание: запросы и ключ LibreTranslate будут передаваться по HTTP.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                SettingRow("Разрешить HTTP без шифрования") {
                    FilterChip(
                        selected = settings.libreAllowInsecureHttp,
                        onClick = {
                            state.updateReader { it.copy(libreAllowInsecureHttp = !settings.libreAllowInsecureHttp) }
                        },
                        label = { Text(if (settings.libreAllowInsecureHttp) "Да" else "Нет") },
                    )
                }
            }
            SettingTextField("Ключ API", settings.libreTranslateApiKey, password = true) { value ->
                state.updateReader { it.copy(libreTranslateApiKey = value) }
            }
        }
        TranslationEngine.Google -> Text(
            "Публичный Google Translate работает без ключа.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


@Composable
private fun BackupSettings(state: AppState) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<File?>(null) }
    SectionTitle("Ручная резервная копия")
    Text(
        "JSON-копия настроек чтения, прогресса, заметок и статистики. " +
            "Файлы книг, обложки, картинки фотоцитат, ключи API и токены сервисов в копию не входят.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 10.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            enabled = !busy,
            onClick = {
                val chooser = JFileChooser().apply {
                    dialogTitle = "Сохранить резервную копию"
                    selectedFile = File("murreader-backup.json")
                    fileFilter = FileNameExtensionFilter("JSON", "json")
                }
                if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return@Button
                val target = chooser.selectedFile.let {
                    if (it.name.endsWith(".json", true)) it else File(it.parentFile, it.name + ".json")
                }
                busy = true
                scope.launch {
                    runCatching { state.backupManager.exportTo(target) }
                        .onSuccess { state.showMessage("Копия сохранена: ${target.name}") }
                        .onFailure { state.showMessage("Не удалось сохранить копию: ${it.message}") }
                    busy = false
                }
            },
        ) { Text("Сохранить копию…") }
        Button(
            enabled = !busy,
            onClick = {
                val chooser = JFileChooser().apply {
                    dialogTitle = "Восстановить из копии"
                    fileFilter = FileNameExtensionFilter("JSON", "json")
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    pendingImport = chooser.selectedFile
                }
            },
        ) { Text("Восстановить из копии…") }
    }
    pendingImport?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Восстановить из копии?") },
            text = { Text("Текущие настройки, прогресс, заметки и статистика будут заменены данными из «${file.name}». Ключи API и пароли останутся прежними.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    pendingImport = null
                    busy = true
                    scope.launch {
                        runCatching { state.backupManager.importFrom(file) }
                            .onSuccess { state.showMessage("Восстановлено разделов: $it") }
                            .onFailure { state.showMessage("Не удалось восстановить: ${it.message}") }
                        busy = false
                    }
                }) { Text("Восстановить") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingImport = null }) { Text("Отмена") }
            },
        )
    }
    if (busy) {
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("Обработка…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 18.dp))
    SectionTitle("Данные приложения")
    Text(AppDirs.data.absolutePath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        "Резервная копия хранится в выбранном вами файле и не отправляется в сеть.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun AboutSettings(state: AppState) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var releaseUrl by remember { mutableStateOf<String?>(null) }
    var showSources by remember { mutableStateOf(false) }
    SectionTitle("Мурридер для десктопа")
    Text("Версия $DESKTOP_VERSION", style = MaterialTheme.typography.bodyLarge)
    Text(
        "Уютная читалка книг: Android-приложение и кроссплатформенный десктоп на Compose Multiplatform.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    SectionTitle("Обновления")
    SettingRow("Проверять обновления при запуске") {
        FilterChip(
            selected = state.settings.reader.checkUpdatesOnStartup,
            onClick = {
                state.updateReader { it.copy(checkUpdatesOnStartup = !it.checkUpdatesOnStartup) }
            },
            label = { Text(if (state.settings.reader.checkUpdatesOnStartup) "Вкл." else "Выкл.") },
        )
    }
    Text(
        "Не чаще раза в сутки проверяет последний релиз на GitHub. Десктопные сборки " +
            "не устанавливаются автоматически — ссылка открывает страницу релиза.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            enabled = !checking,
            onClick = {
                checking = true
                updateStatus = null
                releaseUrl = null
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            com.reader.app.data.UpdateClient().fetchLatestRelease()
                        }
                    }
                    result.onSuccess { release ->
                        state.updateSettings {
                            it.copy(updatesLastCheckAt = System.currentTimeMillis())
                        }
                        if (com.reader.app.data.UpdateClient.isNewerVersion(release.version, DESKTOP_VERSION)) {
                            updateStatus = "Доступна версия ${release.version}"
                            releaseUrl = release.pageUrl
                        } else {
                            updateStatus = "Установлена последняя версия ($DESKTOP_VERSION)"
                        }
                    }.onFailure {
                        updateStatus = "Не удалось проверить обновления: ${it.message}"
                    }
                    checking = false
                }
            },
        ) { Text(if (checking) "Проверяем…" else "Проверить сейчас") }
        releaseUrl?.let { url ->
            TextButton(onClick = {
                runCatching {
                    java.awt.Desktop.getDesktop().browse(java.net.URI(url))
                }.onFailure { state.showMessage("Не удалось открыть браузер: ${it.message}") }
            }) { Text("Открыть страницу релиза") }
        }
    }
    updateStatus?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    SectionTitle("Лицензии")
    listOf(
        "MurReader — MIT" to "Лицензия проекта. Текст лицензии лежит в файле LICENSE репозитория.",
        "Compose Multiplatform (JetBrains) — Apache 2.0" to "UI-фреймворк десктопного приложения.",
        "Kotlin — Apache 2.0" to "Язык и стандартная библиотека.",
        "Jsoup — MIT" to "Разбор HTML/EPUB.",
        "Фотофоны для фотоцитат — CC0 1.0" to "20 фотографий из Wikimedia Commons, общественное достояние.",
        "Иллюстрации достижений и кошачьи иконки" to "Ресурсы проекта MurReader.",
    ).forEach { (title, note) ->
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    TextButton(onClick = { showSources = !showSources }) {
        Text(if (showSources) "Скрыть источники фонов" else "Источники фонов")
    }
    if (showSources) {
        val sources = remember {
            runCatching {
                DesktopSourcesReader.read("quote_background_sources.txt")
            }.getOrNull().orEmpty()
        }
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(
                sources.ifBlank { "Источники недоступны" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    Text("Данные", style = MaterialTheme.typography.titleSmall)
    Text(
        AppDirs.data.absolutePath,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "Книги, обложки, прогресс и заметки хранятся локально в этом каталоге. Индекс библиотеки совместим с Android-версией.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

private object DesktopSourcesReader {
    fun read(name: String): String? =
        DesktopSourcesReader::class.java.classLoader
            ?.getResourceAsStream("com/reader/app/desktop/$name")
            ?.bufferedReader()
            ?.use { it.readText() }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingTextField(
    label: String,
    value: String,
    password: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

/** Ряд «− значение +» для чисел в настройках. */
@Composable
private fun NumberStepper(value: Float, min: Float, max: Float, step: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { onChange((value - step).coerceIn(min, max)) }) { Text("−") }
        Text(
            if (step < 1f) "%.1f".format(value) else value.toInt().toString(),
            modifier = Modifier.width(44.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { onChange((value + step).coerceIn(min, max)) }) { Text("+") }
    }
}
