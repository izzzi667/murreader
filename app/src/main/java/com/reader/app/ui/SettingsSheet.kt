package com.reader.app.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.activity.compose.BackHandler
import androidx.compose.material3.ListItem
import androidx.compose.runtime.key
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reader.app.R
import com.reader.app.data.AccentColor
import com.reader.app.data.AppIconTheme
import com.reader.app.data.AppOrientation
import com.reader.app.data.CertificateTrustMode
import com.reader.app.data.InsecureHttpException
import com.reader.app.data.NetworkPolicy
import com.reader.app.data.NoteDisplay
import com.reader.app.data.PageTurn
import com.reader.app.data.PaperTexture
import com.reader.app.data.ProgressDisplay
import com.reader.app.data.QuoteColor
import com.reader.app.data.ReaderAlign
import com.reader.app.data.ReaderFont
import com.reader.app.data.ReaderFontWeight
import com.reader.app.data.ReaderSettings
import com.reader.app.data.ReaderTheme
import com.reader.app.data.ReadingMode
import com.reader.app.data.SettingsStore
import com.reader.app.data.StartScreen
import com.reader.app.data.SileroTtsClient
import com.reader.app.data.SileroTtsException
import com.reader.app.data.TranslationEngine
import com.reader.app.data.formatSpeechDictionaryRows
import com.reader.app.data.parseSpeechDictionaryRows
import com.reader.app.data.TranslationLanguage
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsNoteMode
import com.reader.app.data.UpdateController
import com.reader.app.data.UpdateState
import com.reader.app.ui.theme.swatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException
import javax.net.ssl.SSLException

/**
 * Действия шторки настроек: их умеют выполнять и читалка, и библиотека,
 * поэтому шторка не зависит от конкретной ViewModel.
 */
interface SettingsActions {
    val settingsStore: SettingsStore
    val settingsScope: CoroutineScope

    fun setFontSize(size: Float) { settingsScope.launch { settingsStore.updateFontSize(size) } }
    fun setLineHeight(value: Float) { settingsScope.launch { settingsStore.updateLineHeight(value) } }
    fun setTheme(theme: ReaderTheme) { settingsScope.launch { settingsStore.updateTheme(theme) } }
    fun setAccent(accent: AccentColor) { settingsScope.launch { settingsStore.updateAccent(accent) } }
    fun setIconTheme(theme: AppIconTheme) { settingsScope.launch { settingsStore.updateIconTheme(theme) } }
    fun setMode(mode: ReadingMode) { settingsScope.launch { settingsStore.updateMode(mode) } }
    fun setPageTurn(turn: PageTurn) { settingsScope.launch { settingsStore.updatePageTurn(turn) } }
    fun setTexture(texture: PaperTexture) { settingsScope.launch { settingsStore.updateTexture(texture) } }
    fun setFont(font: ReaderFont) { settingsScope.launch { settingsStore.updateFont(font) } }
    fun setFontWeight(weight: ReaderFontWeight) { settingsScope.launch { settingsStore.updateFontWeight(weight) } }
    fun setAlign(align: ReaderAlign) { settingsScope.launch { settingsStore.updateAlign(align) } }
    fun setHyphenation(enabled: Boolean) { settingsScope.launch { settingsStore.updateHyphenation(enabled) } }
    fun setShowClock(enabled: Boolean) { settingsScope.launch { settingsStore.updateShowClock(enabled) } }
    fun setShowStatus(enabled: Boolean) { settingsScope.launch { settingsStore.updateShowStatus(enabled) } }
    fun setShowProgress(enabled: Boolean) { settingsScope.launch { settingsStore.updateShowProgress(enabled) } }
    fun setFullscreenClock(enabled: Boolean) { settingsScope.launch { settingsStore.updateFullscreenClock(enabled) } }
    fun setFullscreenProgress(enabled: Boolean) { settingsScope.launch { settingsStore.updateFullscreenProgress(enabled) } }
    fun setPageMarginHorizontal(value: Float) { settingsScope.launch { settingsStore.updatePageMarginHorizontal(value) } }
    fun setPageMarginVertical(value: Float) { settingsScope.launch { settingsStore.updatePageMarginVertical(value) } }
    fun setParagraphGap(value: Int) { settingsScope.launch { settingsStore.updateParagraphGap(value) } }
    fun setFirstLineIndent(enabled: Boolean) { settingsScope.launch { settingsStore.updateFirstLineIndent(enabled) } }
    fun setStartScreen(value: StartScreen) { settingsScope.launch { settingsStore.updateStartScreen(value) } }
    fun setNoteDisplay(value: NoteDisplay) { settingsScope.launch { settingsStore.updateNoteDisplay(value) } }
    fun setRsvpWpm(wpm: Int) { settingsScope.launch { settingsStore.updateRsvpWpm(wpm) } }
    fun setRsvpFontSize(size: Float) { settingsScope.launch { settingsStore.updateRsvpFontSize(size) } }
    fun setRsvpFont(font: ReaderFont) { settingsScope.launch { settingsStore.updateRsvpFont(font) } }
    fun setRsvpTextColor(color: Int) { settingsScope.launch { settingsStore.updateRsvpTextColor(color) } }
    fun setRsvpOrpColor(color: Int) { settingsScope.launch { settingsStore.updateRsvpOrpColor(color) } }
    fun setRsvpBackgroundColor(color: Int) {
        settingsScope.launch { settingsStore.updateRsvpBackgroundColor(color) }
    }
    fun setRsvpCommaPauseMs(value: Int) {
        settingsScope.launch { settingsStore.updateRsvpCommaPauseMs(value) }
    }
    fun setRsvpPeriodPauseMs(value: Int) {
        settingsScope.launch { settingsStore.updateRsvpPeriodPauseMs(value) }
    }
    fun setRsvpSemicolonPauseMs(value: Int) {
        settingsScope.launch { settingsStore.updateRsvpSemicolonPauseMs(value) }
    }
    fun setRsvpColonPauseMs(value: Int) {
        settingsScope.launch { settingsStore.updateRsvpColonPauseMs(value) }
    }
    fun setRsvpQuestionPauseMs(value: Int) {
        settingsScope.launch { settingsStore.updateRsvpQuestionPauseMs(value) }
    }
    fun setRsvpExclamationPauseMs(value: Int) {
        settingsScope.launch { settingsStore.updateRsvpExclamationPauseMs(value) }
    }
    fun setRsvpParagraphPauseMs(value: Int) {
        settingsScope.launch { settingsStore.updateRsvpParagraphPauseMs(value) }
    }
    fun setQuoteColorName(color: QuoteColor, name: String) {
        settingsScope.launch { settingsStore.updateQuoteColorName(color, name) }
    }
    fun setScreenBrightness(value: Float) {
        settingsScope.launch { settingsStore.updateScreenBrightness(value) }
    }
    fun setKeepScreenOn(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateKeepScreenOn(enabled) }
    }
    fun setSwipeToTurnPages(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateSwipeToTurnPages(enabled) }
    }

    fun setVolumeKeysTurnPages(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateVolumeKeysTurnPages(enabled) }
    }
    fun setFastSyncEnabled(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateFastSyncEnabled(enabled) }
    }
    fun setCheckUpdatesOnStartup(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateCheckUpdatesOnStartup(enabled) }
    }
    fun setLibraryOpenAnimation(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateLibraryOpenAnimation(enabled) }
    }
    fun setProgressBlockEnabled(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateProgressBlockEnabled(enabled) }
    }
    fun setDailyGoalMinutes(minutes: Int) {
        settingsScope.launch { settingsStore.updateDailyGoalMinutes(minutes) }
    }

    /** Сбрасывает локальную статистику и достижения. */
    fun resetProgressStats()
    fun setOrientation(orientation: AppOrientation) {
        settingsScope.launch { settingsStore.updateOrientation(orientation) }
    }
    fun setTwoColumnLandscape(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateTwoColumnLandscape(enabled) }
    }
    fun setProgressDisplay(value: ProgressDisplay) {
        settingsScope.launch { settingsStore.updateProgressDisplay(value) }
    }
    fun setTtsEngine(engine: TtsEngine) { settingsScope.launch { settingsStore.updateTtsEngine(engine) } }
    fun setTtsSpeed(speed: Float) { settingsScope.launch { settingsStore.updateTtsSpeed(speed) } }
    fun setTtsPitch(pitch: Float) { settingsScope.launch { settingsStore.updateTtsPitch(pitch) } }
    fun setTtsPronunciation(rules: String) {
        settingsScope.launch { settingsStore.updateTtsPronunciation(rules) }
    }
    fun setTtsNoteMode(mode: TtsNoteMode) {
        settingsScope.launch { settingsStore.updateTtsNoteMode(mode) }
    }
    fun setTtsSileroVoice(voice: String) { settingsScope.launch { settingsStore.updateTtsSileroVoice(voice) } }
    fun setTtsSystemVoice(voice: String) { settingsScope.launch { settingsStore.updateTtsSystemVoice(voice) } }
    fun setTtsServerUrl(url: String) { settingsScope.launch { settingsStore.updateTtsServerUrl(url) } }
    fun setTtsApiKey(key: String) { settingsScope.launch { settingsStore.updateTtsApiKey(key) } }
    fun setTtsCertificateTrust(mode: CertificateTrustMode) {
        settingsScope.launch { settingsStore.updateTtsCertificateTrust(mode) }
    }
    fun setTtsCustomCertificate(value: String) {
        settingsScope.launch { settingsStore.updateTtsCustomCertificate(value) }
    }
    fun setTtsAllowInsecureHttp(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateTtsAllowInsecureHttp(enabled) }
    }
    fun setTranslationEngine(engine: TranslationEngine) {
        settingsScope.launch { settingsStore.updateTranslationEngine(engine) }
    }
    fun setTranslationTarget(target: TranslationLanguage) {
        settingsScope.launch { settingsStore.updateTranslationTarget(target) }
    }
    fun setDeeplApiKey(key: String) {
        settingsScope.launch { settingsStore.updateDeeplApiKey(key) }
    }
    fun setYandexApiKey(key: String) {
        settingsScope.launch { settingsStore.updateYandexApiKey(key) }
    }
    fun setYandexFolderId(folderId: String) {
        settingsScope.launch { settingsStore.updateYandexFolderId(folderId) }
    }
    fun setLibreTranslateUrl(url: String) {
        settingsScope.launch { settingsStore.updateLibreTranslateUrl(url) }
    }
    fun setLibreTranslateApiKey(key: String) {
        settingsScope.launch { settingsStore.updateLibreTranslateApiKey(key) }
    }
    fun setLibreAllowInsecureHttp(enabled: Boolean) {
        settingsScope.launch { settingsStore.updateLibreAllowInsecureHttp(enabled) }
    }

    suspend fun exportBackup(uri: Uri): String
    suspend fun importBackup(uri: Uri): String
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    settings: ReaderSettings,
    actions: SettingsActions,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var section by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    var editingColor by remember { mutableStateOf<QuoteColor?>(null) }
    var colorName by remember { mutableStateOf("") }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var backupMessage by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) scope.launch { backupMessage = actions.exportBackup(uri) }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) pendingImport = uri }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            Modifier
                .fillMaxSize()
                .dialogSafeArea(),
        ) {
            BackHandler(enabled = section != null) { section = null }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(section?.title ?: R.string.settings)) },
                        navigationIcon = {
                            IconButton(onClick = {
                                if (section == null) onDismiss() else section = null
                            }) {
                                AppIcon(
                                    if (section == null) MurIcons.ClosePlain else MurIcons.ArrowBack,
                                    stringResource(if (section == null) R.string.close else R.string.settings_back),
                                )
                            }
                        },
                    )
                },
            ) { padding ->
                val contentModifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                key(section) {
                    SettingsTabScroll(contentModifier) {
                        when (section) {
                            null -> SettingsMenu { section = it }
                            SettingsSection.Reader -> ReadingTab(settings, actions)
                            SettingsSection.Screen -> ScreenTab(settings, actions)
                            SettingsSection.Audio -> TtsSettingsTab(settings, actions)
                            SettingsSection.Library -> LibraryTab(settings, actions)
                            SettingsSection.Progress -> ProgressTab(settings, actions)
                            SettingsSection.Notes -> NotesTab(
                                settings = settings,
                                actions = actions,
                                onEditColor = { color ->
                                    editingColor = color
                                    colorName = settings.quoteColorNames[color].orEmpty()
                                },
                            )
                            SettingsSection.Sources -> OpdsCatalogsTab()
                            SettingsSection.Translation -> TranslationSettingsSection(settings, actions)
                            SettingsSection.Sync -> {
                                FastSyncSettingsSection(settings, actions)
                                HorizontalDivider()
                                KosyncSettingsTab()
                                HorizontalDivider()
                                DriveSyncSettingsTab()
                            }
                            SettingsSection.About -> AboutTab(settings, actions) {
                                BackupTab(
                                    backupMessage = backupMessage,
                                    onExport = { exportLauncher.launch("murreader-backup.json") },
                                    onImport = { importLauncher.launch(arrayOf("*/*")) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingColor?.let { color ->
        AlertDialog(
            onDismissRequest = { editingColor = null },
            title = { Text(stringResource(R.string.quote_color_name)) },
            text = {
                OutlinedTextField(
                    value = colorName,
                    onValueChange = { colorName = it },
                    singleLine = true,
                    label = { Text(color.label(settings.quoteColorNames)) },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        actions.setQuoteColorName(color, colorName)
                        editingColor = null
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingColor = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    pendingImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.backup_import)) },
            text = { Text(stringResource(R.string.backup_import_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImport = null
                        scope.launch { backupMessage = actions.importBackup(uri) }
                    },
                ) { Text(stringResource(R.string.backup_import)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private enum class SettingsSection(val title: Int, val icon: AppIconSpec, val summary: String) {
    Reader(R.string.settings_tab_reader, MurIcons.MenuBook, "Режим чтения, шрифт и поля"),
    Screen(R.string.settings_tab_screen, MurIcons.Brightness6, "Тема, значки и ориентация"),
    Audio(R.string.settings_tab_tts, MurIcons.RecordVoiceOver, "Голос, скорость и произношение"),
    Library(R.string.settings_library, MurIcons.FolderOpen, "Запуск и анимация обложки"),
    Progress(R.string.settings_tab_progress, MurIcons.Progress, "Цели и достижения"),
    Notes(R.string.settings_tab_notes, MurIcons.Bookmark, "Цвета и названия меток цитат"),
    Sources(R.string.settings_tab_sources, MurIcons.Cloud, "Каталоги OPDS"),
    Translation(R.string.settings_translation, MurIcons.Translate, "Язык и сервис перевода"),
    Sync(R.string.settings_tab_sync, MurIcons.CloudSync, "KOSync и Google Диск"),
    About(R.string.settings_tab_about, MurIcons.Description, "Резервная копия и обновления"),
}

@Composable
private fun SettingsMenu(onSelect: (SettingsSection) -> Unit) {
    Column {
        SettingsSection.entries.forEach { section ->
            if (section == SettingsSection.Library || section == SettingsSection.Sources ||
                section == SettingsSection.About
            ) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }
            ListItem(
                modifier = Modifier.clickable { onSelect(section) },
                headlineContent = { Text(stringResource(section.title)) },
                supportingContent = { Text(section.summary) },
                leadingContent = { AppIcon(section.icon, null, Modifier.size(28.dp)) },
                trailingContent = { AppIcon(MurIcons.ChevronRight, null, Modifier.size(20.dp)) },
            )
        }
    }
}

@Composable
private fun SettingsTabScroll(
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingTab(settings: ReaderSettings, actions: SettingsActions) {
    Text("Режим чтения", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReadingMode.entries.forEach { mode ->
            FilterChip(
                selected = settings.mode == mode,
                onClick = { actions.setMode(mode) },
                label = { Text(mode.label()) },
            )
        }
    }

    if (settings.mode == ReadingMode.Pages) {
        Text("Перелистывание", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageTurn.entries.forEach { turn ->
                FilterChip(
                    selected = settings.pageTurn == turn,
                    onClick = { actions.setPageTurn(turn) },
                    label = { Text(turn.label()) },
                )
            }
        }
    } else if (settings.mode == ReadingMode.Book) {
        Text(
            "Книжный режим: в портретной ориентации — одна страница, в альбомной — две.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (settings.mode == ReadingMode.Rsvp) {
        Text(
            stringResource(R.string.rsvp_mode_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RsvpSettingsControls(settings, actions)
        return
    }

    HorizontalDivider()
    Text("Шрифт", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderFont.entries.forEach { font ->
            FilterChip(
                selected = settings.font == font,
                onClick = { actions.setFont(font) },
                label = { Text(font.label()) },
            )
        }
    }

    Text("Жирность текста", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderFontWeight.entries.forEach { weight ->
            FilterChip(
                selected = settings.fontWeight == weight,
                onClick = { actions.setFontWeight(weight) },
                label = { Text(weight.label()) },
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Размер шрифта", Modifier.weight(1f))
        OutlinedIconButton(onClick = { actions.setFontSize(settings.fontSizeSp - 1f) }) { Text("−") }
        Text(
            "${settings.fontSizeSp.toInt()}",
            Modifier.padding(horizontal = 14.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        OutlinedIconButton(onClick = { actions.setFontSize(settings.fontSizeSp + 1f) }) { Text("+") }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Межстрочный", Modifier.weight(1f))
        MurSlider(
            value = settings.lineHeight,
            onValueChange = actions::setLineHeight,
            valueRange = 1.1f..2.2f,
            modifier = Modifier.weight(1.6f),
        )
    }

    Text("Выравнивание", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderAlign.entries.forEach { align ->
            FilterChip(
                selected = settings.align == align,
                onClick = { actions.setAlign(align) },
                label = { Text(align.label()) },
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Переносы слов", Modifier.weight(1f))
        Switch(checked = settings.hyphenation, onCheckedChange = actions::setHyphenation)
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.swipe_to_turn_pages), Modifier.weight(1f))
        Switch(
            checked = settings.swipeToTurnPages,
            onCheckedChange = actions::setSwipeToTurnPages,
        )
    }
    Text(
        stringResource(R.string.swipe_to_turn_pages_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.volume_keys_turn_pages), Modifier.weight(1f))
        Switch(
            checked = settings.volumeKeysTurnPages,
            onCheckedChange = actions::setVolumeKeysTurnPages,
        )
    }
    Text(
        stringResource(R.string.volume_keys_turn_pages_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    HorizontalDivider()
    Text("Поля страницы", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Слева и справа", Modifier.weight(1f))
        MurSlider(
            value = settings.pageMarginHorizontal,
            onValueChange = actions::setPageMarginHorizontal,
            valueRange = 8f..40f,
            modifier = Modifier.weight(1.4f),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Сверху и снизу", Modifier.weight(1f))
        MurSlider(
            value = settings.pageMarginVertical,
            onValueChange = actions::setPageMarginVertical,
            valueRange = 8f..40f,
            modifier = Modifier.weight(1.4f),
        )
    }

    Text("Абзацы", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0 to "Плотно", 1 to "Обычно", 2 to "Свободно").forEach { (value, label) ->
            FilterChip(
                selected = settings.paragraphGap == value,
                onClick = { actions.setParagraphGap(value) },
                label = { Text(label) },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Красная строка", Modifier.weight(1f))
        Switch(checked = settings.firstLineIndent, onCheckedChange = actions::setFirstLineIndent)
    }

    HorizontalDivider()
    Text(stringResource(R.string.note_display), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NoteDisplay.entries.forEach { display ->
            FilterChip(
                selected = settings.noteDisplay == display,
                onClick = { actions.setNoteDisplay(display) },
                label = {
                    Text(
                        when (display) {
                            NoteDisplay.Superscript -> stringResource(R.string.note_display_superscript)
                            NoteDisplay.Brackets -> stringResource(R.string.note_display_brackets)
                            NoteDisplay.Hidden -> stringResource(R.string.note_display_hidden)
                        },
                    )
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScreenTab(settings: ReaderSettings, actions: SettingsActions) {
    Text(stringResource(R.string.orientation), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppOrientation.entries.forEach { orientation ->
            FilterChip(
                selected = settings.orientation == orientation,
                onClick = { actions.setOrientation(orientation) },
                label = {
                    Text(
                        stringResource(
                            when (orientation) {
                                AppOrientation.Auto -> R.string.orientation_auto
                                AppOrientation.Portrait -> R.string.orientation_portrait
                                AppOrientation.Landscape -> R.string.orientation_landscape
                            },
                        ),
                    )
                },
            )
        }
    }
    Text(
        stringResource(R.string.orientation_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.two_columns_landscape), Modifier.weight(1f))
        Switch(
            checked = settings.twoColumnLandscape,
            onCheckedChange = actions::setTwoColumnLandscape,
        )
    }
    Text(
        stringResource(R.string.two_columns_landscape_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    HorizontalDivider()
    Text("Тема", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderTheme.entries.forEach { theme ->
            FilterChip(
                selected = settings.theme == theme,
                onClick = { actions.setTheme(theme) },
                label = { Text(theme.label()) },
            )
        }
    }

    Text("Акцентный цвет", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AccentColor.entries.forEach { accent ->
            val selected = settings.accent == accent
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.swatch)
                    .clickable { actions.setAccent(accent) }
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    AppIcon(
                        MurIcons.Check,
                        contentDescription = accent.label(),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
    Text(
        "«По теме» оставляет цвет, задуманный для каждой темы.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Text(stringResource(R.string.icon_theme), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppIconTheme.entries.forEach { theme ->
            val cats = theme == AppIconTheme.Cat
            Surface(
                selected = settings.iconTheme == theme,
                border = if (settings.iconTheme == theme) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else null,
                onClick = { actions.setIconTheme(theme) },
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.large,
                color = if (settings.iconTheme == theme) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    Modifier.padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompositionLocalProvider(LocalCatIcons provides cats) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(MurIcons.MenuBook, MurIcons.FormatQuote, MurIcons.Bookmark).forEach {
                                AppIcon(it, null, Modifier.size(28.dp))
                            }
                        }
                    }
                    Text(
                        stringResource(if (cats) R.string.icon_theme_cat else R.string.icon_theme_standard),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }

    Text("Фон", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperTexture.entries.forEach { texture ->
            FilterChip(
                selected = settings.texture == texture,
                onClick = { actions.setTexture(texture) },
                label = { Text(texture.label()) },
            )
        }
    }

    HorizontalDivider()
    Text(stringResource(R.string.status_bar), style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.status_clock), Modifier.weight(1f))
        Switch(checked = settings.showClock, onCheckedChange = actions::setShowClock)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.status_counter), Modifier.weight(1f))
        Switch(checked = settings.showStatus, onCheckedChange = actions::setShowStatus)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.status_progress), Modifier.weight(1f))
        Switch(checked = settings.showProgress, onCheckedChange = actions::setShowProgress)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.keep_screen_on), Modifier.weight(1f))
        Switch(checked = settings.keepScreenOn, onCheckedChange = actions::setKeepScreenOn)
    }
    Text(stringResource(R.string.progress_display), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProgressDisplay.entries.forEach { display ->
            FilterChip(
                selected = settings.progressDisplay == display,
                onClick = { actions.setProgressDisplay(display) },
                label = {
                    Text(
                        stringResource(
                            if (display == ProgressDisplay.Percent) {
                                R.string.progress_display_percent
                            } else {
                                R.string.progress_display_pages
                            },
                        ),
                    )
                },
            )
        }
    }
    Text(
        stringResource(R.string.fullscreen_elements),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.status_clock), Modifier.weight(1f))
        Switch(checked = settings.fullscreenClock, onCheckedChange = actions::setFullscreenClock)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.status_progress), Modifier.weight(1f))
        Switch(checked = settings.fullscreenProgress, onCheckedChange = actions::setFullscreenProgress)
    }
    Text(
        stringResource(R.string.status_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryTab(settings: ReaderSettings, actions: SettingsActions) {
    Text("При запуске открывать", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StartScreen.entries.forEach { screen ->
            FilterChip(
                selected = settings.startScreen == screen,
                onClick = { actions.setStartScreen(screen) },
                label = { Text(if (screen == StartScreen.Library) "Библиотеку" else "Последнюю книгу") },
            )
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.settings_library), style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.library_open_animation), Modifier.weight(1f))
        Switch(
            checked = settings.libraryOpenAnimation,
            onCheckedChange = actions::setLibraryOpenAnimation,
        )
    }
    Text(
        stringResource(R.string.library_open_animation_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressTab(settings: ReaderSettings, actions: SettingsActions) {
    val context = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }
    Text(stringResource(R.string.progress_title), style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.progress_show_block), Modifier.weight(1f))
        Switch(
            checked = settings.progressBlockEnabled,
            onCheckedChange = actions::setProgressBlockEnabled,
        )
    }
    Text(
        stringResource(R.string.progress_show_block_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        stringResource(R.string.progress_local_only),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HorizontalDivider()
    Text(stringResource(R.string.progress_goal_title), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 10, 15, 20, 30, 45, 60, 90, 120).forEach { minutes ->
            FilterChip(
                selected = settings.dailyGoalMinutes == minutes,
                onClick = { actions.setDailyGoalMinutes(minutes) },
                label = {
                    Text(
                        if (minutes == 0) {
                            stringResource(R.string.progress_goal_off)
                        } else {
                            stringResource(R.string.progress_goal_minutes, minutes)
                        },
                    )
                },
            )
        }
    }
    HorizontalDivider()
    TextButton(onClick = { confirmReset = true }) {
        Text(
            stringResource(R.string.progress_reset),
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.progress_reset)) },
            text = { Text(stringResource(R.string.progress_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    actions.resetProgressStats()
                    Toast.makeText(context, R.string.progress_reset_done, Toast.LENGTH_SHORT).show()
                }) {
                    Text(stringResource(R.string.progress_reset), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TtsSettingsTab(settings: ReaderSettings, actions: SettingsActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var serverUrl by rememberSaveable { mutableStateOf(settings.ttsServerUrl) }
    var apiKey by rememberSaveable { mutableStateOf(settings.ttsApiKey) }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var customCertificate by rememberSaveable { mutableStateOf(settings.ttsCustomCertificate) }
    var checking by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf<String?>(null) }
    var sileroVoices by remember { mutableStateOf(SileroTtsClient.DEFAULT_VOICES) }
    var dictionaryRows by remember {
        mutableStateOf(parseSpeechDictionaryRows(settings.ttsPronunciation))
    }

    LaunchedEffect(serverUrl) { actions.setTtsServerUrl(serverUrl) }
    LaunchedEffect(apiKey) {
        if (apiKey.trim() != settings.ttsApiKey) actions.setTtsApiKey(apiKey)
    }
    LaunchedEffect(customCertificate) {
        if (customCertificate != settings.ttsCustomCertificate) {
            actions.setTtsCustomCertificate(customCertificate)
        }
    }
    LaunchedEffect(serverUrl) { checkStatus = null }
    LaunchedEffect(dictionaryRows) {
        val serialized = formatSpeechDictionaryRows(dictionaryRows)
        if (serialized != settings.ttsPronunciation) actions.setTtsPronunciation(serialized)
    }

    Text(stringResource(R.string.tts_engine), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TtsEngine.entries.forEach { engine ->
            FilterChip(
                selected = settings.ttsEngine == engine,
                onClick = { actions.setTtsEngine(engine) },
                label = {
                    Text(
                        stringResource(
                            if (engine == TtsEngine.System) R.string.tts_engine_system
                            else R.string.tts_engine_silero,
                        ),
                    )
                },
            )
        }
    }
    Text(
        stringResource(R.string.tts_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tts_speed), Modifier.weight(1f))
        MurSlider(
            value = settings.ttsSpeed,
            onValueChange = actions::setTtsSpeed,
            valueRange = 0.5f..2f,
            modifier = Modifier.weight(1.4f),
        )
        Text(
            stringResource(R.string.tts_speed_value, settings.ttsSpeed),
            Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tts_pitch), Modifier.weight(1f))
        MurSlider(
            value = settings.ttsPitch,
            onValueChange = actions::setTtsPitch,
            valueRange = 0.5f..2f,
            modifier = Modifier.weight(1.4f),
        )
        Text(
            stringResource(R.string.tts_pitch_value, settings.ttsPitch),
            Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
    Text(
        stringResource(R.string.tts_pitch_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Text(stringResource(R.string.tts_dictionary), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.tts_dictionary_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    dictionaryRows.forEachIndexed { index, (word, value) ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = word,
                onValueChange = { updated ->
                    dictionaryRows = dictionaryRows.toMutableList().also {
                        it[index] = updated to it[index].second
                    }
                },
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.tts_dictionary_word)) },
                placeholder = { Text(stringResource(R.string.tts_dictionary_placeholder)) },
                singleLine = true,
            )
            Text(
                "→",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = value,
                onValueChange = { updated ->
                    dictionaryRows = dictionaryRows.toMutableList().also {
                        it[index] = it[index].first to updated
                    }
                },
                modifier = Modifier.weight(1.15f),
                label = { Text(stringResource(R.string.tts_dictionary_pronunciation)) },
                placeholder = { Text(stringResource(R.string.tts_dictionary_pronunciation_placeholder)) },
                singleLine = true,
            )
            IconButton(
                onClick = {
                    dictionaryRows = dictionaryRows.toMutableList().also { it.removeAt(index) }
                },
            ) {
                AppIcon(
                    MurIcons.Delete,
                    contentDescription = stringResource(R.string.delete),
                )
            }
        }
    }
    TextButton(onClick = { dictionaryRows = dictionaryRows + ("" to "") }) {
        AppIcon(MurIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.tts_dictionary_add), Modifier.padding(start = 6.dp))
    }

    Text(stringResource(R.string.tts_notes), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TtsNoteMode.entries.forEach { mode ->
            FilterChip(
                selected = settings.ttsNoteMode == mode,
                onClick = { actions.setTtsNoteMode(mode) },
                label = {
                    Text(
                        stringResource(
                            when (mode) {
                                TtsNoteMode.Skip -> R.string.tts_notes_skip
                                TtsNoteMode.SameVoice -> R.string.tts_notes_same
                                TtsNoteMode.LowerPitch -> R.string.tts_notes_lower
                            },
                        ),
                    )
                },
            )
        }
    }
    Text(
        stringResource(R.string.tts_notes_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (settings.ttsEngine == TtsEngine.Silero) {
        HorizontalDivider()
        OutlinedTextField(
            value = serverUrl,
            onValueChange = {
                serverUrl = it
                checkStatus = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.tts_server)) },
            singleLine = true,
        )
        if (NetworkPolicy.requiresInsecureConfirmation(serverUrl)) {
            Text(
                stringResource(R.string.network_http_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = settings.ttsAllowInsecureHttp,
                    onCheckedChange = actions::setTtsAllowInsecureHttp,
                )
                Text(stringResource(R.string.network_http_confirm))
            }
        }
        OutlinedTextField(
            value = apiKey,
            onValueChange = {
                apiKey = it
                checkStatus = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.tts_api_key)) },
            placeholder = { Text(stringResource(R.string.tts_api_key_placeholder)) },
            singleLine = true,
            visualTransformation = if (apiKeyVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                    AppIcon(
                        if (apiKeyVisible) MurIcons.VisibilityOff else MurIcons.Visibility,
                        contentDescription = stringResource(
                            if (apiKeyVisible) R.string.translate_hide_key else R.string.translate_show_key,
                        ),
                    )
                }
            },
        )
        Text(
            stringResource(R.string.tts_api_key_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CertificateTrustFields(
            mode = settings.ttsCertificateTrust,
            customCertificate = customCertificate,
            onModeChange = actions::setTtsCertificateTrust,
            onCustomChange = { customCertificate = it },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                enabled = !checking && serverUrl.isNotBlank(),
                onClick = {
                    checking = true
                    checkStatus = null
                    scope.launch {
                        checkStatus = runCatching {
                            val voices = SileroTtsClient().voices(
                                serverUrl,
                                apiKey,
                                settings.ttsCertificateTrust,
                                customCertificate,
                                settings.ttsAllowInsecureHttp,
                            )
                            sileroVoices = voices.ifEmpty { SileroTtsClient.DEFAULT_VOICES }
                            context.getString(R.string.tts_server_ok, voices.size)
                        }.getOrElse { error ->
                            val reason = when (error) {
                                is SileroTtsException -> if (error.code in setOf(401, 403)) {
                                    context.getString(R.string.tts_error_auth)
                                } else {
                                    context.getString(R.string.tts_error_server, error.code)
                                }

                                is InsecureHttpException ->
                                    context.getString(R.string.tts_error_http_blocked)

                                is com.reader.app.data.TlsConfigurationException ->
                                    context.getString(R.string.tts_error_tls_config)

                                is SSLException -> context.getString(R.string.tts_error_certificate)
                                is IOException -> context.getString(R.string.tts_error_network)
                                else -> context.getString(R.string.tts_error_unknown)
                            }
                            context.getString(R.string.tts_server_error, reason)
                        }
                        checking = false
                    }
                },
            ) { Text(stringResource(R.string.tts_server_check)) }
            if (checking) {
                Text(
                    stringResource(R.string.tts_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        checkStatus?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(stringResource(R.string.tts_voice), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sileroVoices.forEach { voice ->
                FilterChip(
                    selected = settings.ttsSileroVoice == voice,
                    onClick = { actions.setTtsSileroVoice(voice) },
                    label = { Text(voice) },
                )
            }
        }
        Text(
            stringResource(R.string.tts_silero_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(
            stringResource(R.string.tts_system_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotesTab(
    settings: ReaderSettings,
    actions: SettingsActions,
    onEditColor: (QuoteColor) -> Unit,
) {
    Text(stringResource(R.string.quote_colors), style = MaterialTheme.typography.titleMedium)
    QuoteColor.entries.forEach { color ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(14.dp)
                    .background(color.uiColor(), CircleShape),
            )
            Text(
                color.label(settings.quoteColorNames),
                Modifier
                    .weight(1f)
                    .padding(start = 8.dp),
            )
            IconButton(onClick = { onEditColor(color) }) {
                AppIcon(
                    MurIcons.Edit,
                    contentDescription = stringResource(R.string.quote_color_name),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
    Text(
        stringResource(R.string.quote_colors_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Общий переключатель ускоренной синхронизации позиции для KOSync и Google Drive. */
@Composable
private fun FastSyncSettingsSection(settings: ReaderSettings, actions: SettingsActions) {
    Text(
        stringResource(R.string.fast_sync_title),
        style = MaterialTheme.typography.titleMedium,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.fast_sync_enabled),
            Modifier.weight(1f),
        )
        Switch(
            checked = settings.fastSyncEnabled,
            onCheckedChange = actions::setFastSyncEnabled,
        )
    }
    Text(
        stringResource(R.string.fast_sync_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Отдельная вкладка: резервная копия настроек, заметок и прогресса. */
@Composable
private fun BackupTab(
    backupMessage: String?,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    Text(stringResource(R.string.backup), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.backup_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onExport) { Text(stringResource(R.string.backup_export)) }
        TextButton(onClick = onImport) { Text(stringResource(R.string.backup_import)) }
    }
    backupMessage?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}

// ---------- О программе ----------

private enum class AboutLicense(
    @StringRes val titleRes: Int,
    @StringRes val licenseRes: Int,
    @StringRes val noticeRes: Int,
) {
    MurReader(
        R.string.about_license_murreader,
        R.string.about_license_mit,
        R.string.about_license_murreader_notice,
    ),
    Compose(
        R.string.about_license_compose,
        R.string.about_license_apache,
        R.string.about_license_apache_notice,
    ),
    Kotlin(
        R.string.about_license_kotlin,
        R.string.about_license_apache,
        R.string.about_license_apache_notice,
    ),
    Jsoup(
        R.string.about_license_jsoup,
        R.string.about_license_mit,
        R.string.about_license_mit_notice,
    ),
    PhotoBackgrounds(
        R.string.about_license_photo_backgrounds,
        R.string.about_license_cc0,
        R.string.about_license_cc0_notice,
    ),
}

@Composable
private fun UpdatesSection(settings: ReaderSettings, actions: SettingsActions) {
    val context = LocalContext.current
    val controller = remember(context) { UpdateController.get(context.applicationContext) }
    val state by controller.state.collectAsStateWithLifecycle(initialValue = UpdateState.Idle)
    val busy = state is UpdateState.Checking || state is UpdateState.Downloading
    val availableRelease = when (val current = state) {
        is UpdateState.Available -> current.release
        is UpdateState.Error -> current.release
        else -> null
    }
    val statusText = when (val current = state) {
        is UpdateState.Checking -> stringResource(R.string.updates_checking)
        is UpdateState.UpToDate -> stringResource(R.string.updates_up_to_date, current.currentVersion)
        is UpdateState.Available -> stringResource(R.string.updates_available, current.release.version)
        is UpdateState.Downloading -> stringResource(R.string.updates_available, current.release.version)
        is UpdateState.NeedsPermission -> stringResource(R.string.updates_available, current.release.version)
        is UpdateState.Error -> if (current.release == null) {
            stringResource(updateErrorMessage(current.kind))
        } else {
            null
        }
        UpdateState.Idle -> null
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.updates_title), style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.updates_check_startup), Modifier.weight(1f))
            Switch(
                checked = settings.checkUpdatesOnStartup,
                onCheckedChange = actions::setCheckUpdatesOnStartup,
            )
        }
        Text(
            stringResource(R.string.updates_check_startup_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = controller::checkNow, enabled = !busy) {
                Text(stringResource(R.string.updates_check_now))
            }
            if (availableRelease != null) {
                TextButton(onClick = controller::downloadAndInstall, enabled = !busy) {
                    Text(stringResource(R.string.update_download_install))
                }
            }
        }
        statusText?.let { text ->
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = if (state is UpdateState.Error) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        }
    }
}

@Composable
private fun AboutTab(settings: ReaderSettings, actions: SettingsActions, backup: @Composable () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrNull().orEmpty().ifBlank { "0.1.0" }
    }
    var selectedLicense by remember { mutableStateOf<AboutLicense?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.about_version, version),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.about_description),
            style = MaterialTheme.typography.bodyMedium,
        )

        HorizontalDivider()
        backup()
        HorizontalDivider()
        UpdatesSection(settings, actions)
        HorizontalDivider()
        Text(stringResource(R.string.about_licenses), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.about_licenses_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AboutLicense.entries.forEach { license ->
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedLicense = license },
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(license.titleRes),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            stringResource(license.licenseRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AppIcon(
                        MurIcons.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    selectedLicense?.let { license ->
        val sources = license == AboutLicense.PhotoBackgrounds
        val dialogText = if (sources) {
            remember(context) { loadQuoteBackgroundSources(context) }
        } else {
            stringResource(license.noticeRes)
        }
        AlertDialog(
            onDismissRequest = { selectedLicense = null },
            title = { Text(stringResource(license.titleRes)) },
            text = {
                Text(
                    dialogText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = if (sources) {
                        Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                    } else {
                        Modifier
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { selectedLicense = null }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

private fun loadQuoteBackgroundSources(context: Context): String =
    runCatching {
        context.assets.open("quote_background_sources.txt").bufferedReader().use { it.readText() }
    }.getOrDefault("")

// ---------- Подписи значений ----------

internal fun ReaderTheme.label(): String = when (this) {
    ReaderTheme.System -> "Система"
    ReaderTheme.Light -> "Светлая"
    ReaderTheme.Sepia -> "Сепия"
    ReaderTheme.Dark -> "Тёмная"
    ReaderTheme.Oled -> "OLED"
    ReaderTheme.Night -> "Ночь"
    ReaderTheme.Cocoa -> "Какао"
}

internal fun AccentColor.label(): String = when (this) {
    AccentColor.Default -> "По теме"
    AccentColor.Amber -> "Янтарь"
    AccentColor.Rose -> "Роза"
    AccentColor.Sage -> "Шалфей"
    AccentColor.Sky -> "Небо"
    AccentColor.Lilac -> "Сирень"
}

internal fun ReadingMode.label(): String = when (this) {
    ReadingMode.Scroll -> "Прокрутка"
    ReadingMode.Pages -> "Постранично"
    ReadingMode.Book -> "Книга"
    ReadingMode.Rsvp -> "По слову (RSVP)"
}

internal fun PageTurn.label(): String = when (this) {
    PageTurn.Slide -> "Сдвиг"
    PageTurn.Flip -> "Перелистывание"
}

internal fun PaperTexture.label(): String = when (this) {
    PaperTexture.None -> "Нет"
    PaperTexture.Paper -> "Бумага"
    PaperTexture.Kraft -> "Крафт"
    PaperTexture.Linen -> "Лён"
}

internal fun ReaderFont.label(): String = when (this) {
    ReaderFont.Sans -> "Без засечек"
    ReaderFont.Serif -> "С засечками"
    ReaderFont.Mono -> "Моно"
}

internal fun ReaderFontWeight.label(): String = when (this) {
    ReaderFontWeight.Light -> "Тонкий"
    ReaderFontWeight.Normal -> "Обычный"
    ReaderFontWeight.Medium -> "Средний"
    ReaderFontWeight.SemiBold -> "Полужирный"
    ReaderFontWeight.Bold -> "Жирный"
}

internal fun ReaderAlign.label(): String = when (this) {
    ReaderAlign.Start -> "Слева"
    ReaderAlign.Justify -> "По ширине"
    ReaderAlign.Center -> "Центр"
}
