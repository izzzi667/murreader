package com.reader.app.desktop

import com.reader.app.data.AccentColor
import com.reader.app.data.AppIconTheme
import com.reader.app.data.AppOrientation
import com.reader.app.data.CertificateTrustMode
import com.reader.app.data.KosyncSettings
import com.reader.app.data.LibrarySort
import com.reader.app.data.LibraryViewMode
import com.reader.app.data.NoteDisplay
import com.reader.app.data.OpdsCatalog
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
import com.reader.app.data.StartScreen
import com.reader.app.data.SyncSettingsCodec
import com.reader.app.data.TranslationEngine
import com.reader.app.data.TranslationLanguage
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsNoteMode
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Перевод между [DesktopSettings] десктопа и форматом настроек Android в DataStore.
 *
 * Android синхронизирует настройки как отдельные ключи DataStore (имя ключа → значение
 * с префиксом типа [SyncSettingsCodec]), тогда как десктоп хранит их одной моделью
 * `ReaderSettings` в `settings.json`. Без этого преобразования десктоп и Android
 * записывали в снапшоты разные ключи и не применяли настройки друг друга.
 */
internal object DesktopSettingsSync {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val DEFAULT_OPDS_CATALOG = OpdsCatalog(
        id = "lib-ru-moshkov",
        name = "Библиотека Максима Мошкова",
        url = "https://lib.ru/opds/",
    )

    /** Ключи, которые десктоп сам читает и записывает в формате Android. */
    val MANAGED_KEYS: Set<String> = buildSet {
        add("font_size")
        add("line_height")
        add("theme")
        add("accent")
        add("app_icon_theme")
        add("reading_mode")
        add("page_turn")
        add("texture")
        add("font")
        add("font_weight")
        add("text_align")
        add("hyphenation")
        add("show_clock")
        add("show_status")
        add("show_progress")
        add("fullscreen_clock")
        add("fullscreen_progress")
        add("page_margin_h")
        add("page_margin_v")
        add("paragraph_gap")
        add("first_line_indent")
        add("start_screen")
        add("library_view_mode")
        add("library_sort")
        add("library_open_animation")
        add("progress_block_enabled")
        add("daily_goal_minutes")
        add("app_orientation")
        add("two_columns_landscape")
        add("progress_display")
        add("screen_brightness")
        add("keep_screen_on")
        add("swipe_to_turn_pages")
        add("volume_keys_turn_pages")
        add("fast_sync_enabled")
        add("updates_check_on_startup")
        add("note_display")
        add("tts_engine")
        add("tts_speed")
        add("tts_pitch")
        add("tts_pronunciation")
        add("tts_note_mode")
        add("tts_silero_voice")
        add("tts_system_voice")
        add("tts_server_url")
        add("tts_api_key")
        add("tts_certificate_trust")
        add("tts_custom_certificate")
        add("tts_allow_insecure_http")
        add("translation_engine")
        add("translation_target")
        add("rsvp_wpm")
        add("rsvp_font_size")
        add("rsvp_font")
        add("rsvp_text_color")
        add("rsvp_orp_color")
        add("rsvp_background_color")
        add("rsvp_pause_comma")
        add("rsvp_pause_period")
        add("rsvp_pause_semicolon")
        add("rsvp_pause_colon")
        add("rsvp_pause_question")
        add("rsvp_pause_exclamation")
        add("rsvp_pause_paragraph")
        add("deepl_api_key")
        add("yandex_api_key")
        add("yandex_folder_id")
        add("libre_translate_url")
        add("libre_translate_api_key")
        add("kosync_settings")
        add("opds_catalogs")
        QuoteColor.entries.forEach { add("quote_color_name_${it.name}") }
    }

    /** Значения настроек десктопа в формате ключей DataStore Android. */
    fun encode(settings: DesktopSettings, includeCredentials: Boolean): Map<String, String> {
        val reader = settings.reader
        val defaults = ReaderSettings()
        val result = linkedMapOf<String, String>()
        fun put(key: String, value: Any) {
            result[key] = SyncSettingsCodec.encode(value)
        }
        fun putIf(key: String, value: Any, default: Any) {
            if (value != default) put(key, value)
        }

        putIf("font_size", reader.fontSizeSp, defaults.fontSizeSp)
        putIf("line_height", reader.lineHeight, defaults.lineHeight)
        putIf("theme", reader.theme.name, defaults.theme.name)
        putIf("accent", reader.accent.name, defaults.accent.name)
        putIf("app_icon_theme", reader.iconTheme.name, defaults.iconTheme.name)
        putIf("reading_mode", reader.mode.name, defaults.mode.name)
        putIf("page_turn", reader.pageTurn.name, defaults.pageTurn.name)
        putIf("texture", reader.texture.name, defaults.texture.name)
        putIf("font", reader.font.name, defaults.font.name)
        putIf("font_weight", reader.fontWeight.name, defaults.fontWeight.name)
        putIf("text_align", reader.align.name, defaults.align.name)
        putIf("hyphenation", reader.hyphenation, defaults.hyphenation)
        putIf("show_clock", reader.showClock, defaults.showClock)
        putIf("show_status", reader.showStatus, defaults.showStatus)
        putIf("show_progress", reader.showProgress, defaults.showProgress)
        putIf("fullscreen_clock", reader.fullscreenClock, defaults.fullscreenClock)
        putIf("fullscreen_progress", reader.fullscreenProgress, defaults.fullscreenProgress)
        putIf("page_margin_h", reader.pageMarginHorizontal, defaults.pageMarginHorizontal)
        putIf("page_margin_v", reader.pageMarginVertical, defaults.pageMarginVertical)
        putIf("paragraph_gap", reader.paragraphGap, defaults.paragraphGap)
        putIf("first_line_indent", reader.firstLineIndent, defaults.firstLineIndent)
        putIf("start_screen", reader.startScreen.name, defaults.startScreen.name)
        putIf("library_view_mode", reader.libraryViewMode.name, defaults.libraryViewMode.name)
        putIf("library_sort", reader.librarySort.name, defaults.librarySort.name)
        putIf("library_open_animation", reader.libraryOpenAnimation, defaults.libraryOpenAnimation)
        putIf("progress_block_enabled", reader.progressBlockEnabled, defaults.progressBlockEnabled)
        putIf("daily_goal_minutes", reader.dailyGoalMinutes, defaults.dailyGoalMinutes)
        putIf("app_orientation", reader.orientation.name, defaults.orientation.name)
        putIf("two_columns_landscape", reader.twoColumnLandscape, defaults.twoColumnLandscape)
        putIf("progress_display", reader.progressDisplay.name, defaults.progressDisplay.name)
        // На Android яркость -1 означает «системная» и удаляется из DataStore.
        if (reader.screenBrightness >= 0f) put("screen_brightness", reader.screenBrightness)
        putIf("keep_screen_on", reader.keepScreenOn, defaults.keepScreenOn)
        putIf("swipe_to_turn_pages", reader.swipeToTurnPages, defaults.swipeToTurnPages)
        putIf("volume_keys_turn_pages", reader.volumeKeysTurnPages, defaults.volumeKeysTurnPages)
        putIf("fast_sync_enabled", reader.fastSyncEnabled, defaults.fastSyncEnabled)
        putIf("updates_check_on_startup", reader.checkUpdatesOnStartup, defaults.checkUpdatesOnStartup)
        putIf("note_display", reader.noteDisplay.name, defaults.noteDisplay.name)
        QuoteColor.entries.forEach { color ->
            reader.quoteColorNames[color]?.takeIf { it.isNotBlank() }?.let {
                put("quote_color_name_${color.name}", it)
            }
        }
        putIf("tts_engine", reader.ttsEngine.name, defaults.ttsEngine.name)
        putIf("tts_speed", reader.ttsSpeed, defaults.ttsSpeed)
        putIf("tts_pitch", reader.ttsPitch, defaults.ttsPitch)
        putIf("tts_pronunciation", reader.ttsPronunciation, defaults.ttsPronunciation)
        putIf("tts_note_mode", reader.ttsNoteMode.name, defaults.ttsNoteMode.name)
        putIf("tts_silero_voice", reader.ttsSileroVoice, defaults.ttsSileroVoice)
        putIf("tts_system_voice", reader.ttsSystemVoice, defaults.ttsSystemVoice)
        putIf("tts_server_url", reader.ttsServerUrl, defaults.ttsServerUrl)
        putIf("tts_certificate_trust", reader.ttsCertificateTrust.name, defaults.ttsCertificateTrust.name)
        putIf("tts_custom_certificate", reader.ttsCustomCertificate, defaults.ttsCustomCertificate)
        putIf("tts_allow_insecure_http", reader.ttsAllowInsecureHttp, defaults.ttsAllowInsecureHttp)
        putIf("translation_engine", reader.translationEngine.name, defaults.translationEngine.name)
        putIf("translation_target", reader.translationTarget.name, defaults.translationTarget.name)
        putIf("yandex_folder_id", reader.yandexFolderId, defaults.yandexFolderId)
        putIf("libre_translate_url", reader.libreTranslateUrl, defaults.libreTranslateUrl)
        putIf("libre_allow_insecure_http", reader.libreAllowInsecureHttp, defaults.libreAllowInsecureHttp)
        putIf("rsvp_wpm", reader.rsvpWpm, defaults.rsvpWpm)
        putIf("rsvp_font_size", reader.rsvpFontSizeSp, defaults.rsvpFontSizeSp)
        putIf("rsvp_font", reader.rsvpFont.name, defaults.rsvpFont.name)
        if (reader.rsvpTextColor != 0) put("rsvp_text_color", reader.rsvpTextColor)
        if (reader.rsvpOrpColor != 0) put("rsvp_orp_color", reader.rsvpOrpColor)
        if (reader.rsvpBackgroundColor != 0) put("rsvp_background_color", reader.rsvpBackgroundColor)
        putIf("rsvp_pause_comma", reader.rsvpCommaPauseMs, defaults.rsvpCommaPauseMs)
        putIf("rsvp_pause_period", reader.rsvpPeriodPauseMs, defaults.rsvpPeriodPauseMs)
        putIf("rsvp_pause_semicolon", reader.rsvpSemicolonPauseMs, defaults.rsvpSemicolonPauseMs)
        putIf("rsvp_pause_colon", reader.rsvpColonPauseMs, defaults.rsvpColonPauseMs)
        putIf("rsvp_pause_question", reader.rsvpQuestionPauseMs, defaults.rsvpQuestionPauseMs)
        putIf("rsvp_pause_exclamation", reader.rsvpExclamationPauseMs, defaults.rsvpExclamationPauseMs)
        putIf("rsvp_pause_paragraph", reader.rsvpParagraphPauseMs, defaults.rsvpParagraphPauseMs)

        if (includeCredentials) {
            putIf("tts_api_key", reader.ttsApiKey, defaults.ttsApiKey)
            putIf("deepl_api_key", reader.deeplApiKey, defaults.deeplApiKey)
            putIf("yandex_api_key", reader.yandexApiKey, defaults.yandexApiKey)
            putIf("libre_translate_api_key", reader.libreTranslateApiKey, defaults.libreTranslateApiKey)
            // Это строки с JSON внутри, как их хранит DataStore Android.
            if (settings.kosync != KosyncSettings()) {
                put("kosync_settings", json.encodeToString(settings.kosync))
            }
            if (settings.opdsCatalogs != listOf(DEFAULT_OPDS_CATALOG)) {
                put("opds_catalogs", json.encodeToString(settings.opdsCatalogs))
            }
        }
        return result
    }

    /** Применяет слитые ключи настроек Android к текущим настройкам десктопа. */
    fun apply(current: DesktopSettings, values: Map<String, String>, includeCredentials: Boolean): DesktopSettings {
        val defaults = ReaderSettings()
        fun raw(key: String): Any? = values[key]?.let(SyncSettingsCodec::decode)
        fun str(key: String, default: String = ""): String = raw(key) as? String ?: default
        fun bool(key: String, default: Boolean): Boolean = raw(key) as? Boolean ?: default
        fun int(key: String, default: Int): Int = (raw(key) as? Number)?.toInt() ?: default
        fun float(key: String, default: Float): Float = (raw(key) as? Number)?.toFloat() ?: default

        val quoteColorNames = QuoteColor.entries.mapNotNull { color ->
            (raw("quote_color_name_${color.name}") as? String)
                ?.takeIf { it.isNotBlank() }
                ?.let { color to it }
        }.toMap()

        val decodedReader = ReaderSettings(
            fontSizeSp = float("font_size", defaults.fontSizeSp),
            lineHeight = float("line_height", defaults.lineHeight),
            theme = enumOrDefault(raw("theme"), defaults.theme),
            accent = enumOrDefault(raw("accent"), defaults.accent),
            iconTheme = enumOrDefault(raw("app_icon_theme"), defaults.iconTheme),
            mode = enumOrDefault(raw("reading_mode"), defaults.mode),
            pageTurn = enumOrDefault(raw("page_turn"), defaults.pageTurn),
            texture = enumOrDefault(raw("texture"), defaults.texture),
            font = enumOrDefault(raw("font"), defaults.font),
            fontWeight = enumOrDefault(raw("font_weight"), defaults.fontWeight),
            align = enumOrDefault(raw("text_align"), defaults.align),
            hyphenation = bool("hyphenation", defaults.hyphenation),
            showClock = bool("show_clock", defaults.showClock),
            showStatus = bool("show_status", defaults.showStatus),
            showProgress = bool("show_progress", defaults.showProgress),
            fullscreenClock = bool("fullscreen_clock", defaults.fullscreenClock),
            fullscreenProgress = bool("fullscreen_progress", defaults.fullscreenProgress),
            pageMarginHorizontal = float("page_margin_h", defaults.pageMarginHorizontal),
            pageMarginVertical = float("page_margin_v", defaults.pageMarginVertical),
            paragraphGap = int("paragraph_gap", defaults.paragraphGap),
            firstLineIndent = bool("first_line_indent", defaults.firstLineIndent),
            startScreen = enumOrDefault(raw("start_screen"), defaults.startScreen),
            libraryViewMode = enumOrDefault(raw("library_view_mode"), defaults.libraryViewMode),
            librarySort = enumOrDefault(raw("library_sort"), defaults.librarySort),
            libraryOpenAnimation = bool("library_open_animation", defaults.libraryOpenAnimation),
            progressBlockEnabled = bool("progress_block_enabled", defaults.progressBlockEnabled),
            dailyGoalMinutes = int("daily_goal_minutes", defaults.dailyGoalMinutes),
            orientation = enumOrDefault(raw("app_orientation"), defaults.orientation),
            twoColumnLandscape = bool("two_columns_landscape", defaults.twoColumnLandscape),
            progressDisplay = enumOrDefault(raw("progress_display"), defaults.progressDisplay),
            screenBrightness = float("screen_brightness", defaults.screenBrightness),
            keepScreenOn = bool("keep_screen_on", defaults.keepScreenOn),
            swipeToTurnPages = bool("swipe_to_turn_pages", defaults.swipeToTurnPages),
            volumeKeysTurnPages = bool("volume_keys_turn_pages", defaults.volumeKeysTurnPages),
            fastSyncEnabled = bool("fast_sync_enabled", defaults.fastSyncEnabled),
            checkUpdatesOnStartup = bool("updates_check_on_startup", defaults.checkUpdatesOnStartup),
            noteDisplay = enumOrDefault(raw("note_display"), defaults.noteDisplay),
            quoteColorNames = quoteColorNames,
            ttsEngine = enumOrDefault(raw("tts_engine"), defaults.ttsEngine),
            ttsSpeed = float("tts_speed", defaults.ttsSpeed),
            ttsPitch = float("tts_pitch", defaults.ttsPitch),
            ttsPronunciation = str("tts_pronunciation", defaults.ttsPronunciation),
            ttsNoteMode = enumOrDefault(raw("tts_note_mode"), defaults.ttsNoteMode),
            ttsSileroVoice = str("tts_silero_voice", defaults.ttsSileroVoice),
            ttsSystemVoice = str("tts_system_voice", defaults.ttsSystemVoice),
            ttsServerUrl = str("tts_server_url", defaults.ttsServerUrl),
            ttsCertificateTrust = enumOrDefault(raw("tts_certificate_trust"), defaults.ttsCertificateTrust),
            ttsCustomCertificate = str("tts_custom_certificate", defaults.ttsCustomCertificate),
            ttsAllowInsecureHttp = bool("tts_allow_insecure_http", defaults.ttsAllowInsecureHttp),
            translationEngine = enumOrDefault(raw("translation_engine"), defaults.translationEngine),
            translationTarget = enumOrDefault(raw("translation_target"), defaults.translationTarget),
            yandexFolderId = str("yandex_folder_id", defaults.yandexFolderId),
            libreTranslateUrl = str("libre_translate_url", defaults.libreTranslateUrl),
            libreAllowInsecureHttp = bool("libre_allow_insecure_http", defaults.libreAllowInsecureHttp),
            rsvpWpm = int("rsvp_wpm", defaults.rsvpWpm).coerceIn(100, 1000),
            rsvpFontSizeSp = float("rsvp_font_size", defaults.rsvpFontSizeSp).coerceIn(16f, 72f),
            rsvpFont = enumOrDefault(raw("rsvp_font"), defaults.rsvpFont),
            rsvpTextColor = int("rsvp_text_color", defaults.rsvpTextColor),
            rsvpOrpColor = int("rsvp_orp_color", defaults.rsvpOrpColor),
            rsvpBackgroundColor = int("rsvp_background_color", defaults.rsvpBackgroundColor),
            rsvpCommaPauseMs = int("rsvp_pause_comma", defaults.rsvpCommaPauseMs).coerceIn(0, 2000),
            rsvpPeriodPauseMs = int("rsvp_pause_period", defaults.rsvpPeriodPauseMs).coerceIn(0, 3000),
            rsvpSemicolonPauseMs = int("rsvp_pause_semicolon", defaults.rsvpSemicolonPauseMs).coerceIn(0, 2000),
            rsvpColonPauseMs = int("rsvp_pause_colon", defaults.rsvpColonPauseMs).coerceIn(0, 2000),
            rsvpQuestionPauseMs = int("rsvp_pause_question", defaults.rsvpQuestionPauseMs).coerceIn(0, 3000),
            rsvpExclamationPauseMs = int("rsvp_pause_exclamation", defaults.rsvpExclamationPauseMs).coerceIn(0, 3000),
            rsvpParagraphPauseMs = int("rsvp_pause_paragraph", defaults.rsvpParagraphPauseMs).coerceIn(0, 5000),
        )
        val reader = if (includeCredentials) {
            decodedReader.copy(
                ttsApiKey = str("tts_api_key"),
                deeplApiKey = str("deepl_api_key"),
                yandexApiKey = str("yandex_api_key"),
                libreTranslateApiKey = str("libre_translate_api_key"),
            )
        } else {
            decodedReader.copy(
                ttsApiKey = current.reader.ttsApiKey,
                deeplApiKey = current.reader.deeplApiKey,
                yandexApiKey = current.reader.yandexApiKey,
                libreTranslateApiKey = current.reader.libreTranslateApiKey,
            )
        }

        val kosync = if (!includeCredentials) {
            current.kosync
        } else if (!values.containsKey("kosync_settings")) {
            KosyncSettings()
        } else {
            (SyncSettingsCodec.decode(values.getValue("kosync_settings")) as? String)
                ?.let { rawJson -> runCatching { json.decodeFromString<KosyncSettings>(rawJson) }.getOrNull() }
                ?: KosyncSettings()
        }

        val opdsCatalogs = if (!includeCredentials) {
            current.opdsCatalogs
        } else if (!values.containsKey("opds_catalogs")) {
            listOf(DEFAULT_OPDS_CATALOG)
        } else {
            (SyncSettingsCodec.decode(values.getValue("opds_catalogs")) as? String)
                ?.let { rawJson -> runCatching { json.decodeFromString<List<OpdsCatalog>>(rawJson) }.getOrNull() }
                ?: emptyList()
        }

        return current.copy(
            reader = reader,
            kosync = kosync,
            opdsCatalogs = opdsCatalogs,
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(value: Any?, default: T): T {
        val name = value as? String ?: return default
        return enumValues<T>().firstOrNull { it.name == name } ?: default
    }
}
