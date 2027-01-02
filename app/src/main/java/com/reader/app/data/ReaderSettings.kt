package com.reader.app.data

import kotlinx.serialization.Serializable

// Общая модель настроек чтения: используется Android- и десктопным приложением.

enum class ReaderTheme { System, Light, Sepia, Dark, Oled, Night, Cocoa }
enum class ReadingMode { Scroll, Pages, Book, Rsvp }

/**
 * Постраничные режимы (обычные страницы и книжный разворот) делят позицию страницы.
 * RSVP показывает слова по одному и хранит прогресс в обычной позиции чтения.
 */
val ReadingMode.usesPages: Boolean get() = this == ReadingMode.Pages || this == ReadingMode.Book
enum class PageTurn { Slide, Flip }
enum class ReaderFont { Sans, Serif, Mono }
enum class ReaderFontWeight { Light, Normal, Medium, SemiBold, Bold }
enum class ReaderAlign { Start, Justify, Center }
enum class PaperTexture { None, Paper, Kraft, Linen }
enum class StartScreen { Library, LastBook }
enum class LibraryViewMode { List, Grid, Shelf }
enum class LibrarySort { Added, Title, Author }
enum class ProgressDisplay { Percent, Pages }

/** Ориентация экрана приложения: системная, только портрет или только альбомная. */
enum class AppOrientation { Auto, Portrait, Landscape }

/** Движок синтеза речи: системный Android TTS или сервер Silero API. */
enum class TtsEngine { System, Silero }

/** Тема значков интерфейса: мультяшные коты или обычные иконки Material. */
enum class AppIconTheme { Standard, Cat }

/** Акцентный цвет интерфейса поверх выбранной темы. */
enum class AccentColor { Default, Amber, Rose, Sage, Sky, Lilac }

@Serializable
data class ReaderSettings(
    val fontSizeSp: Float = 18f,
    val lineHeight: Float = 1.5f,
    val theme: ReaderTheme = ReaderTheme.System,
    /** Акцентный цвет элементов поверх темы. */
    val accent: AccentColor = AccentColor.Default,
    /** Тема значков интерфейса. */
    val iconTheme: AppIconTheme = AppIconTheme.Standard,
    val mode: ReadingMode = ReadingMode.Scroll,
    val pageTurn: PageTurn = PageTurn.Slide,
    val texture: PaperTexture = PaperTexture.None,
    val font: ReaderFont = ReaderFont.Sans,
    val fontWeight: ReaderFontWeight = ReaderFontWeight.Normal,
    val align: ReaderAlign = ReaderAlign.Start,
    val hyphenation: Boolean = true,
    val showClock: Boolean = true,
    val showStatus: Boolean = true,
    val showProgress: Boolean = true,
    val fullscreenClock: Boolean = false,
    val fullscreenProgress: Boolean = false,
    /** Поля страницы в dp. */
    val pageMarginHorizontal: Float = 22f,
    val pageMarginVertical: Float = 16f,
    /** Пустых строк между абзацами: 0 — плотно, 1 — обычно, 2 — свободно. */
    val paragraphGap: Int = 1,
    val firstLineIndent: Boolean = false,
    val startScreen: StartScreen = StartScreen.Library,
    /** Как показывать библиотеку: списком, обложками или полкой с корешками. */
    val libraryViewMode: LibraryViewMode = LibraryViewMode.Grid,
    /** Сортировка списка книг в библиотеке. */
    val librarySort: LibrarySort = LibrarySort.Added,
    /** Проигрывать анимацию раскрытия книги при открытии. */
    val libraryOpenAnimation: Boolean = true,
    /** Показывать блок «Прогресс» на главной странице (по умолчанию выключен). */
    val progressBlockEnabled: Boolean = false,
    /** Цель чтения в минутах в день; 0 — без цели. */
    val dailyGoalMinutes: Int = 0,
    /** Ориентация экрана: автоматически, портрет или альбомная. */
    val orientation: AppOrientation = AppOrientation.Auto,
    /** В альбомной ориентации показывать две колонки текста (постраничный режим). */
    val twoColumnLandscape: Boolean = false,
    /** Показывать прогресс процентом или страницами (прочитано/всего). */
    val progressDisplay: ProgressDisplay = ProgressDisplay.Percent,
    /** Яркость экрана в читалке (0.05..1) или -1 — системная. */
    val screenBrightness: Float = -1f,
    /** Не гасить экран, пока открыта читалка. */
    val keepScreenOn: Boolean = false,
    /** Кнопки громкости листают страницы в постраничном режиме. */
    val swipeToTurnPages: Boolean = true,
    val volumeKeysTurnPages: Boolean = true,
    /** Ускоренная синхронизация позиции: чаще отправлять и проверять прогресс во время чтения. */
    val fastSyncEnabled: Boolean = false,
    /** Проверять обновления на GitHub при запуске (не чаще раза в сутки). */
    val checkUpdatesOnStartup: Boolean = false,
    /** Вид маркеров примечаний: верхний индекс, [скобки] или скрыть. */
    val noteDisplay: NoteDisplay = NoteDisplay.Superscript,
    /** Пользовательские названия цветов цитат: пусто — название по умолчанию. */
    val quoteColorNames: Map<QuoteColor, String> = emptyMap(),
    /** Синтезатор речи для озвучки книги. */
    val ttsEngine: TtsEngine = TtsEngine.System,
    /** Скорость речи: 1.0 — обычная. */
    val ttsSpeed: Float = 1f,
    /** Тон голоса: 1.0 — обычный, меньше — ниже, больше — выше. */
    val ttsPitch: Float = 1f,
    /** Пользовательский словарь TTS: строки «слово=как произносить». */
    val ttsPronunciation: String = "",
    /** Примечания при озвучке: пропускать или читать чуть более низким тоном. */
    val ttsNoteMode: TtsNoteMode = TtsNoteMode.Skip,
    /** Голос Silero API. */
    val ttsSileroVoice: String = "baya",
    /** Имя выбранного системного голоса; пусто — голос по умолчанию. */
    val ttsSystemVoice: String = "",
    /** Адрес сервера Silero API. */
    val ttsServerUrl: String = "http://192.168.10.36:8010",
    /** API-ключ Silero-сервера (заголовок Authorization: Bearer). */
    val ttsApiKey: String = "",
    /** Режим проверки TLS-сертификата сервера Silero. */
    val ttsCertificateTrust: CertificateTrustMode = CertificateTrustMode.System,
    /** SHA-256 отпечаток или PEM своего CA для Silero в режиме Custom. */
    val ttsCustomCertificate: String = "",
    /** Пользователь явно разрешил HTTP для сервера Silero (ключ и текст идут открыто). */
    val ttsAllowInsecureHttp: Boolean = false,
    /** Сервис перевода выделенного фрагмента. */
    val translationEngine: TranslationEngine = TranslationEngine.Google,
    /** Язык, на который переводится выделенный текст. */
    val translationTarget: TranslationLanguage = TranslationLanguage.Russian,
    /** Ключ DeepL API (бесплатный тариф заканчивается на «:fx»). */
    val deeplApiKey: String = "",
    /** API-ключ Yandex Translate. */
    val yandexApiKey: String = "",
    /** Идентификатор каталога Yandex Cloud для Translate. */
    val yandexFolderId: String = "",
    /** Адрес своего сервера LibreTranslate. */
    val libreTranslateUrl: String = "",
    /** Ключ API LibreTranslate, если сервер его требует. */
    val libreTranslateApiKey: String = "",
    /** Пользователь явно разрешил HTTP для сервера LibreTranslate. */
    val libreAllowInsecureHttp: Boolean = false,
    /** Скорость RSVP-режима: слов в минуту. */
    val rsvpWpm: Int = 250,
    /** Размер шрифта слова в RSVP-режиме, sp. */
    val rsvpFontSizeSp: Float = 34f,
    /** Шрифт слова в RSVP-режиме. */
    val rsvpFont: ReaderFont = ReaderFont.Sans,
    /** Цвет текста RSVP (ARGB); 0 — цвет темы. */
    val rsvpTextColor: Int = 0,
    /** Цвет буквы ORP (ARGB); 0 — акцентный цвет темы. */
    val rsvpOrpColor: Int = 0,
    /** Цвет фона RSVP (ARGB); 0 — фон темы. */
    val rsvpBackgroundColor: Int = 0,
    /** Дополнительная пауза после запятой, мс. */
    val rsvpCommaPauseMs: Int = 100,
    /** Дополнительная пауза после точки / многоточия, мс. */
    val rsvpPeriodPauseMs: Int = 240,
    /** Дополнительная пауза после точки с запятой, мс. */
    val rsvpSemicolonPauseMs: Int = 160,
    /** Дополнительная пауза после двоеточия, мс. */
    val rsvpColonPauseMs: Int = 160,
    /** Дополнительная пауза после вопросительного знака, мс. */
    val rsvpQuestionPauseMs: Int = 260,
    /** Дополнительная пауза после восклицательного знака, мс. */
    val rsvpExclamationPauseMs: Int = 260,
    /** Дополнительная пауза между абзацами, мс. */
    val rsvpParagraphPauseMs: Int = 320,
)
