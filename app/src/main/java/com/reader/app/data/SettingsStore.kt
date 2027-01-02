package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Сохранённый локальный прогресс одной книги: позиции обоих режимов и процент. */
data class LocalBookProgress(
    val scrollPosition: BookPosition? = null,
    val pagePosition: BookPosition? = null,
    val percent: Float = 0f,
    val updatedAt: Long = 0L,
)

data class ReadingProgress(
    val bookId: String,
    val paragraphIndex: Int,
)

class SettingsStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val kosyncVault = SecretVault(context.applicationContext, SecretVault.KOSYNC_PASSWORD_ALIAS)
    private val opdsVault = SecretVault(context.applicationContext, SecretVault.OPDS_PASSWORD_ALIAS)

    /** Значение DataStore → открытое значение для снапшота настроек Drive. */
    private fun storageToPlain(name: String, encoded: String): String {
        if (!SyncKeys.isCredentialKey(name)) return encoded
        val raw = SyncSettingsCodec.decode(encoded) as? String ?: return encoded
        val plain = when (name) {
            "kosync_settings" -> SecretJson.kosyncStorageToPlain(raw, kosyncVault::decrypt)
            "opds_catalogs" -> SecretJson.opdsStorageToPlain(raw, opdsVault::decrypt)
            else -> raw
        }
        return SyncSettingsCodec.encode(plain)
    }

    /** Открытое значение из снапшота/слияния → зашифрованное значение DataStore. */
    private fun plainToStorage(name: String, encoded: String): String {
        if (!SyncKeys.isCredentialKey(name)) return encoded
        val raw = SyncSettingsCodec.decode(encoded) as? String ?: return encoded
        val storage = when (name) {
            "kosync_settings" -> SecretJson.kosyncPlainToStorage(raw, kosyncVault::encrypt)
            "opds_catalogs" -> SecretJson.opdsPlainToStorage(raw, opdsVault::encrypt)
            else -> raw
        }
        return SyncSettingsCodec.encode(storage)
    }

    val settings: Flow<ReaderSettings> = context.readerDataStore.data.map { p ->
        val rsvpDefaults = ReaderSettings()
        ReaderSettings(
            fontSizeSp = p[KEY_FONT_SIZE] ?: 18f,
            lineHeight = p[KEY_LINE_HEIGHT] ?: 1.5f,
            theme = p[KEY_THEME].toEnum(ReaderTheme.System),
            accent = p[KEY_ACCENT].toEnum(AccentColor.Default),
            iconTheme = p[KEY_ICON_THEME].toEnum(AppIconTheme.Standard),
            mode = p[KEY_MODE].toEnum(ReadingMode.Scroll),
            pageTurn = p[KEY_PAGE_TURN].toEnum(PageTurn.Slide),
            texture = p[KEY_TEXTURE].toEnum(PaperTexture.None),
            font = p[KEY_FONT].toEnum(ReaderFont.Sans),
            fontWeight = p[KEY_FONT_WEIGHT].toEnum(ReaderFontWeight.Normal),
            align = p[KEY_ALIGN].toEnum(ReaderAlign.Start),
            hyphenation = p[KEY_HYPHENATION] ?: true,
            showClock = p[KEY_SHOW_CLOCK] ?: true,
            showStatus = p[KEY_SHOW_STATUS] ?: true,
            showProgress = p[KEY_SHOW_PROGRESS] ?: true,
            fullscreenClock = p[KEY_FULLSCREEN_CLOCK] ?: false,
            fullscreenProgress = p[KEY_FULLSCREEN_PROGRESS] ?: false,
            pageMarginHorizontal = p[KEY_MARGIN_H] ?: 22f,
            pageMarginVertical = p[KEY_MARGIN_V] ?: 16f,
            paragraphGap = p[KEY_PARAGRAPH_GAP] ?: 1,
            firstLineIndent = p[KEY_FIRST_LINE_INDENT] ?: false,
            startScreen = p[KEY_START_SCREEN].toEnum(StartScreen.Library),
            libraryViewMode = p[KEY_LIBRARY_VIEW_MODE].toEnum(LibraryViewMode.Grid),
            librarySort = p[KEY_LIBRARY_SORT].toEnum(LibrarySort.Added),
            libraryOpenAnimation = p[KEY_LIBRARY_OPEN_ANIMATION] ?: true,
            progressBlockEnabled = p[KEY_PROGRESS_BLOCK_ENABLED] ?: false,
            dailyGoalMinutes = (p[KEY_DAILY_GOAL_MINUTES] ?: 0).coerceIn(0, 600),
            orientation = p[KEY_ORIENTATION].toEnum(AppOrientation.Auto),
            twoColumnLandscape = p[KEY_TWO_COLUMN_LANDSCAPE] ?: false,
            progressDisplay = p[KEY_PROGRESS_DISPLAY].toEnum(ProgressDisplay.Percent),
            screenBrightness = p[KEY_SCREEN_BRIGHTNESS] ?: -1f,
            keepScreenOn = p[KEY_KEEP_SCREEN_ON] ?: false,
            swipeToTurnPages = p[KEY_SWIPE_TO_TURN_PAGES] ?: true,
            volumeKeysTurnPages = p[KEY_VOLUME_KEYS_TURN_PAGES] ?: true,
            fastSyncEnabled = p[KEY_FAST_SYNC_ENABLED] ?: false,
            checkUpdatesOnStartup = p[KEY_CHECK_UPDATES_ON_STARTUP] ?: false,
            noteDisplay = p[KEY_NOTE_DISPLAY].toEnum(NoteDisplay.Superscript),
            quoteColorNames = QuoteColor.entries.mapNotNull { color ->
                p[colorNameKey(color)]?.takeIf { it.isNotBlank() }?.let { color to it }
            }.toMap(),
            ttsEngine = p[KEY_TTS_ENGINE].toEnum(TtsEngine.System),
            ttsSpeed = (p[KEY_TTS_SPEED] ?: 1f).coerceIn(0.5f, 2f),
            ttsPitch = (p[KEY_TTS_PITCH] ?: 1f).coerceIn(0.5f, 2f),
            ttsPronunciation = p[KEY_TTS_PRONUNCIATION].orEmpty(),
            ttsNoteMode = p[KEY_TTS_NOTE_MODE].toEnum(TtsNoteMode.Skip),
            ttsSileroVoice = p[KEY_TTS_SILERO_VOICE]?.takeIf { it.isNotBlank() } ?: "baya",
            ttsSystemVoice = p[KEY_TTS_SYSTEM_VOICE].orEmpty(),
            ttsServerUrl = p[KEY_TTS_SERVER_URL]?.takeIf { it.isNotBlank() } ?: "http://192.168.10.36:8010",
            ttsApiKey = p[KEY_TTS_API_KEY].orEmpty(),
            ttsCertificateTrust = p[KEY_TTS_CERTIFICATE_TRUST].toEnum(CertificateTrustMode.System),
            ttsCustomCertificate = p[KEY_TTS_CUSTOM_CERTIFICATE].orEmpty(),
            ttsAllowInsecureHttp = p[KEY_TTS_ALLOW_INSECURE_HTTP] ?: false,
            translationEngine = p[KEY_TRANSLATION_ENGINE].toEnum(TranslationEngine.Google),
            translationTarget = p[KEY_TRANSLATION_TARGET].toEnum(TranslationLanguage.Russian),
            deeplApiKey = p[KEY_DEEPL_API_KEY].orEmpty(),
            yandexApiKey = p[KEY_YANDEX_API_KEY].orEmpty(),
            yandexFolderId = p[KEY_YANDEX_FOLDER_ID].orEmpty(),
            libreTranslateUrl = p[KEY_LIBRE_TRANSLATE_URL].orEmpty(),
            libreTranslateApiKey = p[KEY_LIBRE_TRANSLATE_API_KEY].orEmpty(),
            libreAllowInsecureHttp = p[KEY_LIBRE_ALLOW_INSECURE_HTTP] ?: false,
            rsvpWpm = (p[KEY_RSVP_WPM] ?: rsvpDefaults.rsvpWpm).coerceIn(100, 1000),
            rsvpFontSizeSp = (p[KEY_RSVP_FONT_SIZE] ?: rsvpDefaults.rsvpFontSizeSp).coerceIn(16f, 72f),
            rsvpFont = p[KEY_RSVP_FONT].toEnum(ReaderFont.Sans),
            rsvpTextColor = p[KEY_RSVP_TEXT_COLOR] ?: 0,
            rsvpOrpColor = p[KEY_RSVP_ORP_COLOR] ?: 0,
            rsvpBackgroundColor = p[KEY_RSVP_BACKGROUND_COLOR] ?: 0,
            rsvpCommaPauseMs = (p[KEY_RSVP_COMMA_PAUSE] ?: rsvpDefaults.rsvpCommaPauseMs).coerceIn(0, 2000),
            rsvpPeriodPauseMs = (p[KEY_RSVP_PERIOD_PAUSE] ?: rsvpDefaults.rsvpPeriodPauseMs).coerceIn(0, 3000),
            rsvpSemicolonPauseMs = (p[KEY_RSVP_SEMICOLON_PAUSE] ?: rsvpDefaults.rsvpSemicolonPauseMs).coerceIn(0, 2000),
            rsvpColonPauseMs = (p[KEY_RSVP_COLON_PAUSE] ?: rsvpDefaults.rsvpColonPauseMs).coerceIn(0, 2000),
            rsvpQuestionPauseMs = (p[KEY_RSVP_QUESTION_PAUSE] ?: rsvpDefaults.rsvpQuestionPauseMs).coerceIn(0, 3000),
            rsvpExclamationPauseMs = (p[KEY_RSVP_EXCLAMATION_PAUSE] ?: rsvpDefaults.rsvpExclamationPauseMs).coerceIn(0, 3000),
            rsvpParagraphPauseMs = (p[KEY_RSVP_PARAGRAPH_PAUSE] ?: rsvpDefaults.rsvpParagraphPauseMs).coerceIn(0, 5000),
        )
    }

    suspend fun updateFontSize(size: Float) {
        context.readerDataStore.edit { it[KEY_FONT_SIZE] = size.coerceIn(10f, 40f) }
    }

    suspend fun updateLineHeight(value: Float) {
        context.readerDataStore.edit { it[KEY_LINE_HEIGHT] = value.coerceIn(1f, 2.5f) }
    }

    suspend fun updateTheme(theme: ReaderTheme) {
        context.readerDataStore.edit { it[KEY_THEME] = theme.name }
    }

    suspend fun updateAccent(accent: AccentColor) {
        context.readerDataStore.edit { it[KEY_ACCENT] = accent.name }
    }

    suspend fun updateIconTheme(theme: AppIconTheme) {
        context.readerDataStore.edit { it[KEY_ICON_THEME] = theme.name }
    }

    suspend fun updateMode(mode: ReadingMode) {
        context.readerDataStore.edit { it[KEY_MODE] = mode.name }
    }

    suspend fun updatePageTurn(pageTurn: PageTurn) {
        context.readerDataStore.edit { it[KEY_PAGE_TURN] = pageTurn.name }
    }

    suspend fun updateTexture(texture: PaperTexture) {
        context.readerDataStore.edit { it[KEY_TEXTURE] = texture.name }
    }

    suspend fun updateFont(font: ReaderFont) {
        context.readerDataStore.edit { it[KEY_FONT] = font.name }
    }

    suspend fun updateFontWeight(weight: ReaderFontWeight) {
        context.readerDataStore.edit { it[KEY_FONT_WEIGHT] = weight.name }
    }

    suspend fun updateAlign(align: ReaderAlign) {
        context.readerDataStore.edit { it[KEY_ALIGN] = align.name }
    }

    suspend fun updateHyphenation(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_HYPHENATION] = enabled }
    }

    suspend fun updateShowClock(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_SHOW_CLOCK] = enabled }
    }

    suspend fun updateShowStatus(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_SHOW_STATUS] = enabled }
    }

    suspend fun updateShowProgress(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_SHOW_PROGRESS] = enabled }
    }

    suspend fun updateFullscreenClock(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_FULLSCREEN_CLOCK] = enabled }
    }

    suspend fun updateFullscreenProgress(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_FULLSCREEN_PROGRESS] = enabled }
    }

    suspend fun updatePageMarginHorizontal(value: Float) {
        context.readerDataStore.edit { it[KEY_MARGIN_H] = value.coerceIn(0f, 48f) }
    }

    suspend fun updatePageMarginVertical(value: Float) {
        context.readerDataStore.edit { it[KEY_MARGIN_V] = value.coerceIn(0f, 48f) }
    }

    suspend fun updateParagraphGap(value: Int) {
        context.readerDataStore.edit { it[KEY_PARAGRAPH_GAP] = value.coerceIn(0, 2) }
    }

    suspend fun updateFirstLineIndent(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_FIRST_LINE_INDENT] = enabled }
    }

    suspend fun updateStartScreen(value: StartScreen) {
        context.readerDataStore.edit { it[KEY_START_SCREEN] = value.name }
    }

    suspend fun updateLibraryViewMode(value: LibraryViewMode) {
        context.readerDataStore.edit { it[KEY_LIBRARY_VIEW_MODE] = value.name }
    }

    suspend fun updateLibrarySort(value: LibrarySort) {
        context.readerDataStore.edit { it[KEY_LIBRARY_SORT] = value.name }
    }

    suspend fun updateLibraryOpenAnimation(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_LIBRARY_OPEN_ANIMATION] = enabled }
    }

    suspend fun updateProgressBlockEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_PROGRESS_BLOCK_ENABLED] = enabled }
    }

    suspend fun updateDailyGoalMinutes(minutes: Int) {
        context.readerDataStore.edit { it[KEY_DAILY_GOAL_MINUTES] = minutes.coerceIn(0, 600) }
    }

    suspend fun updateOrientation(orientation: AppOrientation) {
        context.readerDataStore.edit { it[KEY_ORIENTATION] = orientation.name }
    }

    suspend fun updateTwoColumnLandscape(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_TWO_COLUMN_LANDSCAPE] = enabled }
    }

    suspend fun updateProgressDisplay(value: ProgressDisplay) {
        context.readerDataStore.edit { it[KEY_PROGRESS_DISPLAY] = value.name }
    }

    suspend fun updateScreenBrightness(value: Float) {
        context.readerDataStore.edit { prefs ->
            if (value < 0f) prefs.remove(KEY_SCREEN_BRIGHTNESS)
            else prefs[KEY_SCREEN_BRIGHTNESS] = value.coerceIn(0.05f, 1f)
        }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_KEEP_SCREEN_ON] = enabled }
    }

    suspend fun updateSwipeToTurnPages(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_SWIPE_TO_TURN_PAGES] = enabled }
    }

    suspend fun updateVolumeKeysTurnPages(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_VOLUME_KEYS_TURN_PAGES] = enabled }
    }

    suspend fun updateFastSyncEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_FAST_SYNC_ENABLED] = enabled }
    }

    suspend fun updateCheckUpdatesOnStartup(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_CHECK_UPDATES_ON_STARTUP] = enabled }
    }

    /** Время последней проверки обновлений: автопроверка не чаще раза в сутки. */
    suspend fun lastUpdateCheckAt(): Long =
        context.readerDataStore.data.first()[KEY_UPDATES_LAST_CHECK] ?: 0L

    suspend fun saveUpdateCheckAt(time: Long) {
        context.readerDataStore.edit { it[KEY_UPDATES_LAST_CHECK] = time }
    }

    /** Версия, которую пользователь отложил кнопкой «Позже»: автопроверка её не предлагает. */
    suspend fun skippedUpdateVersion(): String? =
        context.readerDataStore.data.first()[KEY_UPDATES_SKIPPED]

    suspend fun saveSkippedUpdateVersion(version: String?) {
        context.readerDataStore.edit { prefs ->
            if (version.isNullOrBlank()) prefs.remove(KEY_UPDATES_SKIPPED)
            else prefs[KEY_UPDATES_SKIPPED] = version
        }
    }

    suspend fun updateTtsEngine(engine: TtsEngine) {
        context.readerDataStore.edit { it[KEY_TTS_ENGINE] = engine.name }
    }

    suspend fun updateTtsSpeed(speed: Float) {
        context.readerDataStore.edit { it[KEY_TTS_SPEED] = speed.coerceIn(0.5f, 2f) }
    }

    suspend fun updateTtsPitch(pitch: Float) {
        context.readerDataStore.edit { it[KEY_TTS_PITCH] = pitch.coerceIn(0.5f, 2f) }
    }

    suspend fun updateTtsPronunciation(rules: String) {
        context.readerDataStore.edit { it[KEY_TTS_PRONUNCIATION] = rules }
    }

    suspend fun updateTtsNoteMode(mode: TtsNoteMode) {
        context.readerDataStore.edit { it[KEY_TTS_NOTE_MODE] = mode.name }
    }

    suspend fun updateTtsSileroVoice(voice: String) {
        context.readerDataStore.edit { prefs ->
            val value = voice.trim()
            if (value.isEmpty()) prefs.remove(KEY_TTS_SILERO_VOICE) else prefs[KEY_TTS_SILERO_VOICE] = value
        }
    }

    suspend fun updateTtsSystemVoice(voice: String) {
        context.readerDataStore.edit { prefs ->
            if (voice.isBlank()) prefs.remove(KEY_TTS_SYSTEM_VOICE) else prefs[KEY_TTS_SYSTEM_VOICE] = voice
        }
    }

    suspend fun updateTtsServerUrl(url: String) {
        context.readerDataStore.edit { prefs ->
            val value = url.trim()
            if (value.isEmpty()) prefs.remove(KEY_TTS_SERVER_URL) else prefs[KEY_TTS_SERVER_URL] = value
        }
    }

    suspend fun updateTtsApiKey(key: String) {
        context.readerDataStore.edit { prefs ->
            val value = key.trim()
            if (value.isEmpty()) prefs.remove(KEY_TTS_API_KEY) else prefs[KEY_TTS_API_KEY] = value
        }
    }

    suspend fun updateTtsCertificateTrust(mode: CertificateTrustMode) {
        context.readerDataStore.edit { it[KEY_TTS_CERTIFICATE_TRUST] = mode.name }
    }

    suspend fun updateTtsCustomCertificate(value: String) {
        context.readerDataStore.edit { it[KEY_TTS_CUSTOM_CERTIFICATE] = value }
    }

    suspend fun updateTtsAllowInsecureHttp(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_TTS_ALLOW_INSECURE_HTTP] = enabled }
    }

    suspend fun updateTranslationEngine(engine: TranslationEngine) {
        context.readerDataStore.edit { it[KEY_TRANSLATION_ENGINE] = engine.name }
    }

    suspend fun updateTranslationTarget(target: TranslationLanguage) {
        context.readerDataStore.edit { it[KEY_TRANSLATION_TARGET] = target.name }
    }

    suspend fun updateDeeplApiKey(key: String) {
        context.readerDataStore.edit { it[KEY_DEEPL_API_KEY] = key.trim() }
    }

    suspend fun updateYandexApiKey(key: String) {
        context.readerDataStore.edit { it[KEY_YANDEX_API_KEY] = key.trim() }
    }

    suspend fun updateYandexFolderId(folderId: String) {
        context.readerDataStore.edit { it[KEY_YANDEX_FOLDER_ID] = folderId.trim() }
    }

    suspend fun updateLibreTranslateUrl(url: String) {
        context.readerDataStore.edit { it[KEY_LIBRE_TRANSLATE_URL] = url.trim() }
    }

    suspend fun updateLibreTranslateApiKey(key: String) {
        context.readerDataStore.edit { it[KEY_LIBRE_TRANSLATE_API_KEY] = key.trim() }
    }

    suspend fun updateLibreAllowInsecureHttp(enabled: Boolean) {
        context.readerDataStore.edit { it[KEY_LIBRE_ALLOW_INSECURE_HTTP] = enabled }
    }

    suspend fun updateNoteDisplay(value: NoteDisplay) {
        context.readerDataStore.edit { it[KEY_NOTE_DISPLAY] = value.name }
    }

    // ---------- RSVP-режим ----------

    suspend fun updateRsvpWpm(wpm: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_WPM] = wpm.coerceIn(100, 1000) }
    }

    suspend fun updateRsvpFontSize(size: Float) {
        context.readerDataStore.edit { it[KEY_RSVP_FONT_SIZE] = size.coerceIn(16f, 72f) }
    }

    suspend fun updateRsvpFont(font: ReaderFont) {
        context.readerDataStore.edit { it[KEY_RSVP_FONT] = font.name }
    }

    suspend fun updateRsvpTextColor(color: Int) {
        updateRsvpColor(KEY_RSVP_TEXT_COLOR, color)
    }

    suspend fun updateRsvpOrpColor(color: Int) {
        updateRsvpColor(KEY_RSVP_ORP_COLOR, color)
    }

    suspend fun updateRsvpBackgroundColor(color: Int) {
        updateRsvpColor(KEY_RSVP_BACKGROUND_COLOR, color)
    }

    private suspend fun updateRsvpColor(
        key: Preferences.Key<Int>,
        color: Int,
    ) {
        context.readerDataStore.edit { prefs ->
            // 0 — «как в теме», ключ не храним, чтобы смена темы применялась сразу.
            if (color == 0) prefs.remove(key) else prefs[key] = color
        }
    }

    suspend fun updateRsvpCommaPauseMs(value: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_COMMA_PAUSE] = value.coerceIn(0, 2000) }
    }

    suspend fun updateRsvpPeriodPauseMs(value: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_PERIOD_PAUSE] = value.coerceIn(0, 3000) }
    }

    suspend fun updateRsvpSemicolonPauseMs(value: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_SEMICOLON_PAUSE] = value.coerceIn(0, 2000) }
    }

    suspend fun updateRsvpColonPauseMs(value: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_COLON_PAUSE] = value.coerceIn(0, 2000) }
    }

    suspend fun updateRsvpQuestionPauseMs(value: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_QUESTION_PAUSE] = value.coerceIn(0, 3000) }
    }

    suspend fun updateRsvpExclamationPauseMs(value: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_EXCLAMATION_PAUSE] = value.coerceIn(0, 3000) }
    }

    suspend fun updateRsvpParagraphPauseMs(value: Int) {
        context.readerDataStore.edit { it[KEY_RSVP_PARAGRAPH_PAUSE] = value.coerceIn(0, 5000) }
    }

    /** Задаёт своё название цвета цитаты; пустая строка возвращает название по умолчанию. */
    suspend fun updateQuoteColorName(color: QuoteColor, name: String) {
        context.readerDataStore.edit { prefs ->
            if (name.isBlank()) prefs.remove(colorNameKey(color)) else prefs[colorNameKey(color)] = name.trim()
        }
    }

    /** Последняя открытая книга: для запуска сразу в неё. */
    fun lastBookId(): Flow<String?> = context.readerDataStore.data.map { it[KEY_LAST_BOOK] }

    suspend fun saveLastBookId(bookId: String) {
        context.readerDataStore.edit { it[KEY_LAST_BOOK] = bookId }
    }

    fun progress(bookId: String): Flow<ReadingProgress?> = context.readerDataStore.data.map { p ->
        p[progressKey(bookId)]?.let { ReadingProgress(bookId, it) }
    }

    suspend fun saveProgress(bookId: String, paragraphIndex: Int) {
        context.readerDataStore.edit { it[progressKey(bookId)] = paragraphIndex }
    }

    fun pageProgress(bookId: String): Flow<Int?> = context.readerDataStore.data.map { p ->
        p[pageKey(bookId)]
    }

    suspend fun savePageProgress(bookId: String, page: Int) {
        context.readerDataStore.edit { it[pageKey(bookId)] = page }
    }

    // Позиция чтения (глава + абзац) не зависит от шрифта и вёрстки.

    fun position(bookId: String): Flow<BookPosition?> = context.readerDataStore.data.map { p ->
        p[positionKey(bookId)]?.let(::decodePosition)
    }

    suspend fun savePosition(
        bookId: String,
        position: BookPosition,
        percent: Float? = null,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        context.readerDataStore.edit {
            val key = positionKey(bookId)
            val encoded = encodePosition(position)
            // Время меняем только при реальном переходе: открытие книги не делает её «свежей».
            if (it[key] != encoded) it[progressTimeKey(bookId)] = updatedAt
            it[key] = encoded
            if (percent != null) it[percentKey(bookId)] = percent.coerceIn(0f, 1f)
        }
    }

    fun pagePosition(bookId: String): Flow<BookPosition?> = context.readerDataStore.data.map { p ->
        p[pagePositionKey(bookId)]?.let(::decodePosition)
    }

    /** Заменяет старые позиции TXT после миграции, не меняя время изменения прогресса. */
    suspend fun migrateLegacyReadPositions(
        bookId: String,
        position: BookPosition?,
        pagePosition: BookPosition?,
    ) {
        context.readerDataStore.edit { prefs ->
            if (position != null) prefs[positionKey(bookId)] = encodePosition(position)
            if (pagePosition != null) prefs[pagePositionKey(bookId)] = encodePosition(pagePosition)
        }
    }

    suspend fun savePagePosition(
        bookId: String,
        position: BookPosition,
        percent: Float? = null,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        context.readerDataStore.edit {
            val key = pagePositionKey(bookId)
            val encoded = encodePosition(position)
            if (it[key] != encoded) it[progressTimeKey(bookId)] = updatedAt
            it[key] = encoded
            if (percent != null) it[percentKey(bookId)] = percent.coerceIn(0f, 1f)
        }
    }

    /** Когда позиция книги последний раз сохранялась: для выбора «самой свежей» версии. */
    fun progressTime(bookId: String): Flow<Long?> = context.readerDataStore.data.map { p ->
        p[progressTimeKey(bookId)]
    }

    /** Снимок сохранённых позиций всех книг для синхронизации прогресса. */
    suspend fun localProgressSnapshot(): Map<String, LocalBookProgress> {
        val prefs = context.readerDataStore.data.first()
        val map = prefs.asMap()
        val ids = hashSetOf<String>()
        map.keys.forEach { key ->
            val name = key.name
            when {
                name.startsWith("position_") -> ids += name.removePrefix("position_")
                name.startsWith("page_position_") -> ids += name.removePrefix("page_position_")
                name.startsWith("percent_") -> ids += name.removePrefix("percent_")
                name.startsWith("progress_time_") -> ids += name.removePrefix("progress_time_")
            }
        }
        return ids.mapNotNull { id ->
            val scroll = prefs[positionKey(id)]?.let(::decodePosition)
            val page = prefs[pagePositionKey(id)]?.let(::decodePosition)
            val percent = prefs[percentKey(id)]
            val updatedAt = prefs[progressTimeKey(id)] ?: 0L
            if (scroll == null && page == null && percent == null) {
                null
            } else {
                id to LocalBookProgress(
                    scrollPosition = scroll,
                    pagePosition = page,
                    percent = percent ?: 0f,
                    updatedAt = updatedAt,
                )
            }
        }.toMap()
    }

    /**
     * Применяет прогресс, полученный с другого устройства: сохраняет время
     * обновления как есть (а не текущее), чтобы при следующем слиянии не
     * перекрыть более свежую запись.
     */
    suspend fun saveSyncedProgress(
        bookId: String,
        scrollPosition: BookPosition?,
        pagePosition: BookPosition?,
        percent: Float,
        updatedAt: Long,
    ): Boolean {
        var applied = false
        context.readerDataStore.edit { prefs ->
            val existingTime = prefs[progressTimeKey(bookId)] ?: 0L
            // Пока сеть скачивала снапшот, пользователь мог уйти дальше:
            // более старую серверную позицию поверх свежей не пишем.
            if (updatedAt > 0L && existingTime > updatedAt) return@edit
            if (scrollPosition != null) prefs[positionKey(bookId)] = encodePosition(scrollPosition)
            if (pagePosition != null) prefs[pagePositionKey(bookId)] = encodePosition(pagePosition)
            prefs[percentKey(bookId)] = percent.coerceIn(0f, 1f)
            if (updatedAt > 0L) prefs[progressTimeKey(bookId)] = updatedAt
            applied = true
        }
        return applied
    }

    // ---------- Синхронизация настроек с Google Drive ----------

    /** Настройки для снапшота: только синхронизируемые ключи, без прогресса и заметок. */
    suspend fun syncSettingsValues(includeCredentials: Boolean): Map<String, String> {
        val prefs = context.readerDataStore.data.first()
        return prefs.asMap().mapNotNull { (key, value) ->
            val name = key.name
            if (!SyncKeys.isSyncableSettingKey(name)) return@mapNotNull null
            if (!includeCredentials && SyncKeys.isCredentialKey(name)) return@mapNotNull null
            val encoded = SyncSettingsCodec.encode(value)
            name to if (includeCredentials) storageToPlain(name, encoded) else encoded
        }.toMap()
    }

    /** Применяет результат слияния настроек, не трогая прогресс, заметки и служебные ключи. */
    suspend fun applySyncedSettings(values: Map<String, String>, includeCredentials: Boolean) {
        context.readerDataStore.edit { prefs -> applySyncedSettings(prefs, values, includeCredentials) }
    }

    /**
     * Сливает скачанные настройки с актуальными локальными в одной транзакции DataStore,
     * сохраняет новую базу и возвращает результат, который нужно отправить на Диск.
     */
    suspend fun mergeSyncedSettings(
        remoteSnapshots: List<RemoteSettingsSnapshot>,
        includeCredentials: Boolean,
    ): Map<String, String> {
        var merged = emptyMap<String, String>()
        context.readerDataStore.edit { prefs ->
            val local = prefs.asMap().mapNotNull { (key, value) ->
                val name = key.name
                if (!SyncKeys.isSyncableSettingKey(name)) return@mapNotNull null
                if (!includeCredentials && SyncKeys.isCredentialKey(name)) return@mapNotNull null
                val encoded = SyncSettingsCodec.encode(value)
                name to if (includeCredentials) storageToPlain(name, encoded) else encoded
            }.toMap()
            val base = prefs[KEY_SYNC_BASE]?.let { raw ->
                runCatchingLogged("SettingsSync", "Не удалось прочитать базу слияния настроек") {
                    json.decodeFromString<Map<String, String>>(raw)
                }.getOrDefault(emptyMap())
            }.orEmpty().filterKeys { name ->
                SyncKeys.isSyncableSettingKey(name) &&
                    (includeCredentials || !SyncKeys.isCredentialKey(name))
            }.mapValues { (name, encoded) ->
                if (includeCredentials) storageToPlain(name, encoded) else encoded
            }
            val seen = prefs[KEY_SYNC_SEEN]?.let { raw ->
                runCatchingLogged("SettingsSync", "Не удалось прочитать метки синхронизации настроек") {
                    json.decodeFromString<Map<String, Long>>(raw)
                }.getOrDefault(emptyMap())
            }.orEmpty()
            val remotes = remoteSnapshots.map { snapshot ->
                snapshot.copy(
                    values = snapshot.values.filterKeys { name ->
                        SyncKeys.isSyncableSettingKey(name) &&
                            (includeCredentials || !SyncKeys.isCredentialKey(name))
                    },
                )
            }
            val (newMerged, newSeen) = SyncMerge.mergeSettingsSnapshots(base, local, seen, remotes)
            merged = newMerged
            applySyncedSettings(prefs, newMerged, includeCredentials)
            // В базе слияния пароли тоже храним только зашифрованными.
            prefs[KEY_SYNC_BASE] = json.encodeToString(
                newMerged.mapValues { (name, encoded) ->
                    if (includeCredentials) plainToStorage(name, encoded) else encoded
                },
            )
            prefs[KEY_SYNC_SEEN] = json.encodeToString(newSeen)
        }
        return merged
    }

    private fun applySyncedSettings(
        prefs: MutablePreferences,
        values: Map<String, String>,
        includeCredentials: Boolean,
    ) {
        val current = prefs.asMap().entries.filter { (key, _) ->
            val name = key.name
            SyncKeys.isSyncableSettingKey(name) &&
                (includeCredentials || !SyncKeys.isCredentialKey(name)) &&
                name !in values
        }
        current.forEach { (key, _) ->
            @Suppress("UNCHECKED_CAST")
            prefs.remove(key as Preferences.Key<Any>)
        }
        values.forEach { (name, encoded) ->
            if (!SyncKeys.isSyncableSettingKey(name)) return@forEach
            if (!includeCredentials && SyncKeys.isCredentialKey(name)) return@forEach
            val stored = if (includeCredentials) plainToStorage(name, encoded) else encoded
            when (val decoded = SyncSettingsCodec.decode(stored)) {
                is Boolean -> prefs[booleanPreferencesKey(name)] = decoded
                is Int -> prefs[intPreferencesKey(name)] = decoded
                is Long -> prefs[longPreferencesKey(name)] = decoded
                is Float -> prefs[floatPreferencesKey(name)] = decoded
                is Double -> prefs[doublePreferencesKey(name)] = decoded
                is String -> prefs[stringPreferencesKey(name)] = decoded
                is Set<*> -> prefs[stringSetPreferencesKey(name)] = decoded.filterIsInstance<String>().toSet()
            }
        }
    }

    /** База последней синхронизации настроек для трёхстороннего слияния. */
    suspend fun syncSettingsBase(): Map<String, String> {
        val raw = context.readerDataStore.data.first()[KEY_SYNC_BASE] ?: return emptyMap()
        return runCatchingLogged("SettingsSync", "Не удалось прочитать базу слияния настроек") {
            json.decodeFromString<Map<String, String>>(raw)
        }.getOrDefault(emptyMap())
            .mapValues { (name, encoded) -> storageToPlain(name, encoded) }
    }

    suspend fun saveSyncSettingsBase(base: Map<String, String>) {
        context.readerDataStore.edit { prefs ->
            prefs[KEY_SYNC_BASE] = json.encodeToString(
                base.mapValues { (name, encoded) -> plainToStorage(name, encoded) },
            )
        }
    }

    /** Помечает книгу прочитанной, не трогая текущую позицию. */
    suspend fun markBookRead(bookId: String) {
        context.readerDataStore.edit { prefs ->
            prefs[percentKey(bookId)] = 1f
            prefs[progressTimeKey(bookId)] = System.currentTimeMillis()
        }
    }

    /**
     * Помечает книгу непрочитанной. Позиции остаются для повторного чтения, а нулевой
     * процент и свежее время образуют запись сброса, которая распространяется через Drive.
     */
    suspend fun markBookUnread(bookId: String) {
        context.readerDataStore.edit { prefs ->
            prefs[percentKey(bookId)] = 0f
            prefs[progressTimeKey(bookId)] = System.currentTimeMillis()
        }
    }

    /** Доли прочитанного по всем книгам — для полосок прогресса на полке. */
    fun bookPercents(): Flow<Map<String, Float>> = context.readerDataStore.data.map { prefs ->
        prefs.asMap().mapNotNull { (key, value) ->
            if (key.name.startsWith(PERCENT_PREFIX) && value is Float) {
                key.name.removePrefix(PERCENT_PREFIX) to value
            } else {
                null
            }
        }.toMap()
    }

    private fun progressKey(bookId: String) = intPreferencesKey("progress_$bookId")
    private fun pageKey(bookId: String) = intPreferencesKey("page_$bookId")
    private fun positionKey(bookId: String) = stringPreferencesKey("position_$bookId")
    private fun pagePositionKey(bookId: String) = stringPreferencesKey("page_position_$bookId")
    private fun progressTimeKey(bookId: String) = longPreferencesKey("progress_time_$bookId")
    private fun percentKey(bookId: String) = floatPreferencesKey("$PERCENT_PREFIX$bookId")

    private fun colorNameKey(color: QuoteColor) = stringPreferencesKey("quote_color_name_${color.name}")

    private fun encodePosition(position: BookPosition): String =
        "${position.chapterIndex}:${position.paragraphIndex}:${position.offset}"

    private fun decodePosition(value: String): BookPosition? {
        val parts = value.split(':')
        if (parts.size < 2) return null
        val chapter = parts[0].toIntOrNull() ?: return null
        val paragraph = parts[1].toIntOrNull() ?: return null
        val offset = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return BookPosition(chapter, paragraph, offset)
    }

    private companion object {
        val KEY_FONT_SIZE = floatPreferencesKey("font_size")
        val KEY_LINE_HEIGHT = floatPreferencesKey("line_height")
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_ACCENT = stringPreferencesKey("accent")
        val KEY_ICON_THEME = stringPreferencesKey("app_icon_theme")
        val KEY_MODE = stringPreferencesKey("reading_mode")
        val KEY_PAGE_TURN = stringPreferencesKey("page_turn")
        val KEY_TEXTURE = stringPreferencesKey("texture")
        val KEY_FONT = stringPreferencesKey("font")
        val KEY_FONT_WEIGHT = stringPreferencesKey("font_weight")
        val KEY_ALIGN = stringPreferencesKey("text_align")
        val KEY_HYPHENATION = booleanPreferencesKey("hyphenation")
        val KEY_SHOW_CLOCK = booleanPreferencesKey("show_clock")
        val KEY_SHOW_STATUS = booleanPreferencesKey("show_status")
        val KEY_SHOW_PROGRESS = booleanPreferencesKey("show_progress")
        val KEY_FULLSCREEN_CLOCK = booleanPreferencesKey("fullscreen_clock")
        val KEY_FULLSCREEN_PROGRESS = booleanPreferencesKey("fullscreen_progress")
        val KEY_MARGIN_H = floatPreferencesKey("page_margin_h")
        val KEY_MARGIN_V = floatPreferencesKey("page_margin_v")
        val KEY_PARAGRAPH_GAP = intPreferencesKey("paragraph_gap")
        val KEY_FIRST_LINE_INDENT = booleanPreferencesKey("first_line_indent")
        val KEY_START_SCREEN = stringPreferencesKey("start_screen")
        val KEY_LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val KEY_LIBRARY_SORT = stringPreferencesKey("library_sort")
        val KEY_LIBRARY_OPEN_ANIMATION = booleanPreferencesKey("library_open_animation")
        val KEY_PROGRESS_BLOCK_ENABLED = booleanPreferencesKey("progress_block_enabled")
        val KEY_DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val KEY_ORIENTATION = stringPreferencesKey("app_orientation")
        val KEY_TWO_COLUMN_LANDSCAPE = booleanPreferencesKey("two_columns_landscape")
        val KEY_PROGRESS_DISPLAY = stringPreferencesKey("progress_display")
        val KEY_SCREEN_BRIGHTNESS = floatPreferencesKey("screen_brightness")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_SWIPE_TO_TURN_PAGES = booleanPreferencesKey("swipe_to_turn_pages")
        val KEY_VOLUME_KEYS_TURN_PAGES = booleanPreferencesKey("volume_keys_turn_pages")
        val KEY_FAST_SYNC_ENABLED = booleanPreferencesKey("fast_sync_enabled")
        val KEY_CHECK_UPDATES_ON_STARTUP = booleanPreferencesKey("updates_check_on_startup")
        val KEY_UPDATES_LAST_CHECK = longPreferencesKey("updates_last_check_at")
        val KEY_UPDATES_SKIPPED = stringPreferencesKey("updates_skipped_version")
        val KEY_NOTE_DISPLAY = stringPreferencesKey("note_display")
        val KEY_TTS_ENGINE = stringPreferencesKey("tts_engine")
        val KEY_TTS_SPEED = floatPreferencesKey("tts_speed")
        val KEY_TTS_PITCH = floatPreferencesKey("tts_pitch")
        val KEY_TTS_PRONUNCIATION = stringPreferencesKey("tts_pronunciation")
        val KEY_TTS_NOTE_MODE = stringPreferencesKey("tts_note_mode")
        val KEY_TTS_SILERO_VOICE = stringPreferencesKey("tts_silero_voice")
        val KEY_TTS_SYSTEM_VOICE = stringPreferencesKey("tts_system_voice")
        val KEY_TTS_SERVER_URL = stringPreferencesKey("tts_server_url")
        val KEY_TTS_API_KEY = stringPreferencesKey("tts_api_key")
        val KEY_TTS_CERTIFICATE_TRUST = stringPreferencesKey("tts_certificate_trust")
        val KEY_TTS_CUSTOM_CERTIFICATE = stringPreferencesKey("tts_custom_certificate")
        val KEY_TTS_ALLOW_INSECURE_HTTP = booleanPreferencesKey("tts_allow_insecure_http")
        val KEY_TRANSLATION_ENGINE = stringPreferencesKey("translation_engine")
        val KEY_TRANSLATION_TARGET = stringPreferencesKey("translation_target")
        val KEY_DEEPL_API_KEY = stringPreferencesKey("deepl_api_key")
        val KEY_YANDEX_API_KEY = stringPreferencesKey("yandex_api_key")
        val KEY_YANDEX_FOLDER_ID = stringPreferencesKey("yandex_folder_id")
        val KEY_LIBRE_TRANSLATE_URL = stringPreferencesKey("libre_translate_url")
        val KEY_LIBRE_TRANSLATE_API_KEY = stringPreferencesKey("libre_translate_api_key")
        val KEY_LIBRE_ALLOW_INSECURE_HTTP = booleanPreferencesKey("libre_allow_insecure_http")
        val KEY_RSVP_WPM = intPreferencesKey("rsvp_wpm")
        val KEY_RSVP_FONT_SIZE = floatPreferencesKey("rsvp_font_size")
        val KEY_RSVP_FONT = stringPreferencesKey("rsvp_font")
        val KEY_RSVP_TEXT_COLOR = intPreferencesKey("rsvp_text_color")
        val KEY_RSVP_ORP_COLOR = intPreferencesKey("rsvp_orp_color")
        val KEY_RSVP_BACKGROUND_COLOR = intPreferencesKey("rsvp_background_color")
        val KEY_RSVP_COMMA_PAUSE = intPreferencesKey("rsvp_pause_comma")
        val KEY_RSVP_PERIOD_PAUSE = intPreferencesKey("rsvp_pause_period")
        val KEY_RSVP_SEMICOLON_PAUSE = intPreferencesKey("rsvp_pause_semicolon")
        val KEY_RSVP_COLON_PAUSE = intPreferencesKey("rsvp_pause_colon")
        val KEY_RSVP_QUESTION_PAUSE = intPreferencesKey("rsvp_pause_question")
        val KEY_RSVP_EXCLAMATION_PAUSE = intPreferencesKey("rsvp_pause_exclamation")
        val KEY_RSVP_PARAGRAPH_PAUSE = intPreferencesKey("rsvp_pause_paragraph")
        val KEY_LAST_BOOK = stringPreferencesKey("last_book_id")
        val KEY_SYNC_BASE = stringPreferencesKey("drive_sync_base_settings")
        val KEY_SYNC_SEEN = stringPreferencesKey("drive_sync_seen_settings")
        const val PERCENT_PREFIX = "percent_"
    }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
