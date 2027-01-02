package com.reader.app.desktop

import com.reader.app.data.AccentColor
import com.reader.app.data.AppIconTheme
import com.reader.app.data.AppOrientation
import com.reader.app.data.BookPosition
import com.reader.app.data.CertificateTrustMode
import com.reader.app.data.DriveSyncCrypto
import com.reader.app.data.KosyncChecksum
import com.reader.app.data.KosyncConflict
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
import com.reader.app.data.SyncKeys
import com.reader.app.data.SyncMerge
import com.reader.app.data.SyncPasswordRequiredException
import com.reader.app.data.SyncSettingsCodec
import com.reader.app.data.SyncWrongPasswordException
import com.reader.app.data.TranslationEngine
import com.reader.app.data.TranslationLanguage
import com.reader.app.data.TtsEngine
import com.reader.app.data.TtsNoteMode
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Проверка совместимости формата синхронизации десктопа с Android-версией. */
class DesktopSyncCompatibilityTest {

    private fun tempDir(): File = Files.createTempDirectory("murreader-sync-test").toFile()

    private fun customSettings(): DesktopSettings = DesktopSettings(
        reader = ReaderSettings(
            fontSizeSp = 21f,
            lineHeight = 1.8f,
            theme = ReaderTheme.Cocoa,
            accent = AccentColor.Rose,
            iconTheme = AppIconTheme.Cat,
            mode = ReadingMode.Pages,
            pageTurn = PageTurn.Flip,
            texture = PaperTexture.Linen,
            font = ReaderFont.Serif,
            fontWeight = ReaderFontWeight.Bold,
            align = ReaderAlign.Center,
            hyphenation = false,
            showClock = false,
            showStatus = false,
            showProgress = false,
            fullscreenClock = true,
            fullscreenProgress = true,
            pageMarginHorizontal = 30f,
            pageMarginVertical = 20f,
            paragraphGap = 2,
            firstLineIndent = true,
            startScreen = StartScreen.LastBook,
            libraryViewMode = LibraryViewMode.Shelf,
            librarySort = LibrarySort.Author,
            libraryOpenAnimation = false,
            progressBlockEnabled = true,
            dailyGoalMinutes = 30,
            orientation = AppOrientation.Landscape,
            twoColumnLandscape = true,
            progressDisplay = ProgressDisplay.Pages,
            screenBrightness = 0.7f,
            keepScreenOn = true,
            swipeToTurnPages = false,
            volumeKeysTurnPages = false,
            fastSyncEnabled = true,
            checkUpdatesOnStartup = true,
            noteDisplay = NoteDisplay.Brackets,
            quoteColorNames = mapOf(QuoteColor.Yellow to "Солнце"),
            ttsEngine = TtsEngine.Silero,
            ttsSpeed = 1.4f,
            ttsPitch = 0.8f,
            ttsPronunciation = "Витте=Виттэ",
            ttsNoteMode = TtsNoteMode.LowerPitch,
            ttsSileroVoice = "eugene",
            ttsSystemVoice = "ru-RU",
            ttsServerUrl = "http://example.local:8010",
            ttsApiKey = "silero-key",
            ttsCertificateTrust = CertificateTrustMode.Custom,
            ttsCustomCertificate = "-----BEGIN CERTIFICATE-----",
            translationEngine = TranslationEngine.DeepL,
            translationTarget = TranslationLanguage.English,
            rsvpWpm = 420,
            rsvpFontSizeSp = 40f,
            rsvpFont = ReaderFont.Serif,
            rsvpTextColor = 0xFFF5F1EA.toInt(),
            rsvpOrpColor = 0xFFE0B325.toInt(),
            rsvpBackgroundColor = 0xFF121418.toInt(),
            rsvpCommaPauseMs = 150,
            rsvpPeriodPauseMs = 350,
            rsvpSemicolonPauseMs = 200,
            rsvpColonPauseMs = 220,
            rsvpQuestionPauseMs = 400,
            rsvpExclamationPauseMs = 450,
            rsvpParagraphPauseMs = 600,
            deeplApiKey = "deepl-key",
            yandexApiKey = "yandex-key",
            yandexFolderId = "folder-1",
            libreTranslateUrl = "https://libre.example",
            libreTranslateApiKey = "libre-key",
        ),
        kosync = KosyncSettings(
            serverUrl = "https://sync.example",
            username = "reader",
            password = "secret",
            enabled = true,
            conflict = KosyncConflict.Ask,
            checksum = KosyncChecksum.FileName,
        ),
        opdsCatalogs = listOf(
            OpdsCatalog(
                id = "custom",
                name = "Свой каталог",
                url = "https://opds.example/opds",
                username = "u",
                password = "p",
            ),
        ),
    )

    @Test
    fun desktopSettingsUseAndroidKeysAndCodecTypes() {
        val settings = customSettings()
        val encoded = DesktopSettingsSync.encode(settings, includeCredentials = true)

        assertTrue(encoded.keys.all { it in DesktopSettingsSync.MANAGED_KEYS })
        assertTrue(encoded.keys.all { SyncKeys.isSyncableSettingKey(it) })

        assertEquals("f:21.0", encoded["font_size"])
        assertEquals("f:1.8", encoded["line_height"])
        assertEquals("s:Cocoa", encoded["theme"])
        assertEquals("s:Rose", encoded["accent"])
        assertEquals("s:Cat", encoded["app_icon_theme"])
        assertEquals("b:0", encoded["hyphenation"])
        assertEquals("i:2", encoded["paragraph_gap"])
        assertEquals("f:0.7", encoded["screen_brightness"])
        assertEquals("s:Солнце", encoded["quote_color_name_Yellow"])
        assertEquals("f:1.4", encoded["tts_speed"])
        assertEquals("s:LowerPitch", encoded["tts_note_mode"])
        assertEquals("s:Custom", encoded["tts_certificate_trust"])
        assertEquals("s:English", encoded["translation_target"])
        assertEquals("s:folder-1", encoded["yandex_folder_id"])
        assertEquals("i:420", encoded["rsvp_wpm"])
        assertEquals("f:40.0", encoded["rsvp_font_size"])
        assertEquals("s:Serif", encoded["rsvp_font"])
        assertEquals("i:${0xFFE0B325.toInt()}", encoded["rsvp_orp_color"])
        assertEquals("i:600", encoded["rsvp_pause_paragraph"])

        // Строковые JSON-настройки Android лежат в DataStore как s:<json>.
        assertEquals("s:silero-key", encoded["tts_api_key"])
        assertEquals("s:deepl-key", encoded["deepl_api_key"])
        val kosyncRaw = encoded.getValue("kosync_settings")
        assertTrue(kosyncRaw.startsWith("s:"))
        val kosyncDecoded = SyncSettingsCodec.decode(kosyncRaw) as String
        val kosync = Json { ignoreUnknownKeys = true }.decodeFromString<KosyncSettings>(kosyncDecoded)
        assertEquals(settings.kosync, kosync)

        val opdsRaw = encoded.getValue("opds_catalogs")
        assertTrue(opdsRaw.startsWith("s:"))
        val opdsDecoded = SyncSettingsCodec.decode(opdsRaw) as String
        val catalogs = Json { ignoreUnknownKeys = true }.decodeFromString<List<OpdsCatalog>>(opdsDecoded)
        assertEquals(settings.opdsCatalogs, catalogs)
    }

    @Test
    fun credentialsExcludedWithoutPasswordButFolderIdKept() {
        val settings = customSettings()
        val encoded = DesktopSettingsSync.encode(settings, includeCredentials = false)

        assertFalse(encoded.containsKey("tts_api_key"))
        assertFalse(encoded.containsKey("deepl_api_key"))
        assertFalse(encoded.containsKey("yandex_api_key"))
        assertFalse(encoded.containsKey("libre_translate_api_key"))
        assertFalse(encoded.containsKey("kosync_settings"))
        assertFalse(encoded.containsKey("opds_catalogs"))
        // yandex_folder_id не входит в SyncKeys.CREDENTIAL_KEYS на Android.
        assertFalse(SyncKeys.isCredentialKey("yandex_folder_id"))
        assertEquals("s:folder-1", encoded["yandex_folder_id"])
        assertEquals("s:https://libre.example", encoded["libre_translate_url"])
    }

    @Test
    fun defaultDesktopSettingsProduceSparseSnapshot() {
        val encoded = DesktopSettingsSync.encode(DesktopSettings(reader = ReaderSettings()), includeCredentials = true)
        assertTrue("По умолчанию ключи не пишутся: $encoded", encoded.isEmpty())
    }

    @Test
    fun encodedSettingsRoundTripToDesktopModel() {
        val settings = customSettings()
        val encoded = DesktopSettingsSync.encode(settings, includeCredentials = true)
        val applied = DesktopSettingsSync.apply(DesktopSettings(), encoded, includeCredentials = true)
        assertEquals(settings.reader, applied.reader)
        assertEquals(settings.kosync, applied.kosync)
        assertEquals(settings.opdsCatalogs, applied.opdsCatalogs)
    }

    @Test
    fun applyDecodesAndroidSnapshotAndKeepsLocalSecretsWithoutCredentials() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val androidValues = mapOf(
            "font_size" to SyncSettingsCodec.encode(23.5f),
            "theme" to SyncSettingsCodec.encode("Sepia"),
            "hyphenation" to SyncSettingsCodec.encode(false),
            "paragraph_gap" to SyncSettingsCodec.encode(2),
            "quote_color_name_Yellow" to SyncSettingsCodec.encode("Лимон"),
            "tts_engine" to SyncSettingsCodec.encode("Silero"),
            "tts_speed" to SyncSettingsCodec.encode(1.25f),
            "note_display" to SyncSettingsCodec.encode("Brackets"),
            "tts_api_key" to SyncSettingsCodec.encode("android-key"),
            "kosync_settings" to SyncSettingsCodec.encode(
                json.encodeToString(
                    KosyncSettings(serverUrl = "https://sync.android", username = "android"),
                ),
            ),
            "opds_catalogs" to SyncSettingsCodec.encode(
                json.encodeToString(
                    listOf(OpdsCatalog(id = "a1", name = "Android", url = "https://opds.android/opds")),
                ),
            ),
            // Ключ прогресса не является настройкой и не должен применяться.
            "progress_00000000-0000-0000-0000-000000000000" to SyncSettingsCodec.encode(3),
        ).filterKeys { SyncKeys.isSyncableSettingKey(it) }
        val current = DesktopSettings(
            reader = ReaderSettings(ttsApiKey = "local-key", deeplApiKey = "local-deepl"),
            kosync = KosyncSettings(username = "local"),
            opdsCatalogs = listOf(OpdsCatalog(id = "local", name = "Local", url = "https://local/opds")),
            bookMode = true,
            windowWidth = 1600,
        )

        val withCredentials = DesktopSettingsSync.apply(current, androidValues, includeCredentials = true)
        assertEquals(23.5f, withCredentials.reader.fontSizeSp, 0.001f)
        assertEquals(ReaderTheme.Sepia, withCredentials.reader.theme)
        assertFalse(withCredentials.reader.hyphenation)
        assertEquals(2, withCredentials.reader.paragraphGap)
        assertEquals("Лимон", withCredentials.reader.quoteColorNames[QuoteColor.Yellow])
        assertEquals(TtsEngine.Silero, withCredentials.reader.ttsEngine)
        assertEquals(1.25f, withCredentials.reader.ttsSpeed, 0.001f)
        assertEquals(NoteDisplay.Brackets, withCredentials.reader.noteDisplay)
        assertEquals("android-key", withCredentials.reader.ttsApiKey)
        assertEquals("https://sync.android", withCredentials.kosync.serverUrl)
        assertEquals("a1", withCredentials.opdsCatalogs.single().id)
        // Десктоп-специфичные поля не сбрасываются.
        assertTrue(withCredentials.bookMode)
        assertEquals(1600, withCredentials.windowWidth)

        val withoutCredentials = DesktopSettingsSync.apply(current, androidValues, includeCredentials = false)
        assertEquals("local-key", withoutCredentials.reader.ttsApiKey)
        assertEquals("local-deepl", withoutCredentials.reader.deeplApiKey)
        assertEquals("local", withoutCredentials.kosync.username)
        assertEquals("local", withoutCredentials.opdsCatalogs.single().id)
        assertEquals(ReaderTheme.Sepia, withoutCredentials.reader.theme)
    }

    @Test
    fun binaryAssetsUseHeaderAndPasswordLikeAndroid() {
        val dir = tempDir()
        val source = File(dir, "source.bin").apply {
            writeBytes(ByteArray(150_000) { (it % 251).toByte() })
        }
        val sourceHash = DriveSyncCrypto.sha256Hex(source)
        for (password in listOf(null, "пароль синхронизации")) {
            val encrypted = File(dir, "encrypted_${password == null}.bin")
            val restored = File(dir, "restored_${password == null}.bin")
            DriveSyncCrypto.encryptBinary(source, encrypted, password)
            val headerLine = encrypted.inputStream().bufferedReader(Charsets.UTF_8).readLine().orEmpty()
            assertTrue(headerLine.contains("murreader-sync-binary"))
            assertEquals(password != null, headerLine.contains("\"encrypted\":true"))
            DriveSyncCrypto.decryptBinary(encrypted, restored, password)
            assertArrayEquals(source.readBytes(), restored.readBytes())
            assertEquals(sourceHash, DriveSyncCrypto.sha256Hex(restored))
        }

        val encrypted = File(dir, "encrypted.bin")
        DriveSyncCrypto.encryptBinary(source, encrypted, "верный пароль")
        val noPassword = File(dir, "no-password.bin")
        val noPasswordError = runCatching { DriveSyncCrypto.decryptBinary(encrypted, noPassword, null) }.exceptionOrNull()
        assertTrue(noPasswordError is SyncPasswordRequiredException)
        assertFalse(noPassword.exists())
        val wrongPassword = File(dir, "wrong-password.bin")
        val wrongError = runCatching { DriveSyncCrypto.decryptBinary(encrypted, wrongPassword, "неверный") }.exceptionOrNull()
        assertTrue(wrongError is SyncWrongPasswordException)
        assertFalse(wrongPassword.exists())
    }

    @Test
    fun remoteProgressPreservesSeparateScrollAndPagePositions() {
        val store = DesktopProgressStore(File(tempDir(), "progress.json"))
        store.save("b1", BookPosition(0, 1), isPageMode = false, percent = 0.2f)
        val before = store.get("b1")!!
        store.applyRemote(
            bookId = "b1",
            scrollPosition = null,
            pagePosition = BookPosition(2, 5),
            percent = 0.6f,
            updatedAt = before.updatedAt + 10,
        )
        val after = store.get("b1")!!
        assertNotNull(after.scroll)
        assertEquals(before.scroll, after.scroll)
        assertEquals(BookPosition(2, 5), after.page)
        assertEquals(0.6f, after.percent, 0.001f)
        assertEquals(before.updatedAt + 10, after.updatedAt)

        // Более старая запись не перетирает локальный прогресс.
        store.applyRemote(
            bookId = "b1",
            scrollPosition = BookPosition(4, 4),
            pagePosition = null,
            percent = 0.1f,
            updatedAt = before.updatedAt,
        )
        assertEquals(BookPosition(2, 5), store.get("b1")?.page)
        assertNull(store.get("missing")?.scroll)
    }
    @Test
    fun settingsThreeWayMergeKeepsDesktopChangesAndAndroidUnknownKeys() {
        val base = mapOf(
            "font_size" to SyncSettingsCodec.encode(18f),
            "theme" to SyncSettingsCodec.encode("System"),
            "page_margin_h" to SyncSettingsCodec.encode(30f),
            "future_android_setting" to SyncSettingsCodec.encode("old"),
        )
        val desktop = DesktopSettings(
            reader = ReaderSettings(fontSizeSp = 22f, theme = ReaderTheme.Cocoa),
        )
        val android = mapOf(
            "font_size" to SyncSettingsCodec.encode(22f),
            "theme" to SyncSettingsCodec.encode("Sepia"),
            "line_height" to SyncSettingsCodec.encode(1.7f),
            "page_margin_h" to SyncSettingsCodec.encode(30f),
            "future_android_setting" to SyncSettingsCodec.encode("new-from-android"),
        )
        val local = DriveSync(
            DesktopSettingsStore(File(tempDir(), "settings.json")),
            DesktopLibrary(
                booksDir = File(tempDir(), "books"),
                coversDir = File(tempDir(), "covers"),
                indexFile = File(tempDir(), "library.json"),
                backupFile = File(tempDir(), "library.json.bak"),
            ),
            DesktopProgressStore(File(tempDir(), "progress.json")),
            DesktopNotesStore(File(tempDir(), "notes.json")),
            DesktopStatsStore(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), File(tempDir(), "stats.json")),
            DesktopQuoteCardsStore(File(tempDir(), "quote_cards"), File(tempDir(), "quote_cards.json")),
            DriveAuth(DesktopSettingsStore(File(tempDir(), "auth.json"))),
        ).localSettingsForSync(desktop, base, includeCredentials = true)
        // Неизвестный ключ из базы переносится без изменений.
        assertEquals("s:old", local["future_android_setting"])
        // Ключ, сброшенный к умолчанию на десктопе, не возвращается из базы.
        assertFalse(local.containsKey("page_margin_h"))

        var merged = SyncMerge.mergeSettings(base, local, android)
        // Тот же проход, что и в syncSettings: база + локальный + удалённый.
        assertEquals("f:22.0", merged["font_size"])
        // Обе стороны поменяли theme по-разному — остаётся локальное решение.
        assertEquals("s:Cocoa", merged["theme"])
        // Менял только Android — берётся значение Android.
        assertEquals("f:1.7", merged["line_height"])
        // На десктопе вернули значение по умолчанию, Android не менял — ключ удаляется.
        assertFalse(merged.containsKey("page_margin_h"))
        assertEquals("s:new-from-android", merged["future_android_setting"])

        val applied = DesktopSettingsSync.apply(DesktopSettings(), merged, includeCredentials = true)
        assertEquals(22f, applied.reader.fontSizeSp, 0.001f)
        assertEquals(ReaderTheme.Cocoa, applied.reader.theme)
        assertEquals(1.7f, applied.reader.lineHeight, 0.001f)
    }

    @Test
    fun driveAuthUsesEmbeddedClientAndSettingsOverride() {
        val store = DesktopSettingsStore(File(tempDir(), "settings.json"))
        val auth = DriveAuth(store)
        val initial = store.current.drive
        // Пустые поля настроек означают вход одной кнопкой через встроенный клиент.
        assertEquals(EmbeddedOAuth.CLIENT_ID, auth.effectiveClientId(initial))
        assertEquals(EmbeddedOAuth.CLIENT_SECRET, auth.effectiveClientSecret(initial))
        assertEquals(EmbeddedOAuth.CLIENT_ID.isNotBlank(), auth.hasClient(initial))
        // Явно заданные в настройках ключи имеют приоритет.
        val overridden = initial.copy(clientId = "custom-id", clientSecret = "custom-secret")
        assertEquals("custom-id", auth.effectiveClientId(overridden))
        assertEquals("custom-secret", auth.effectiveClientSecret(overridden))
        assertTrue(auth.hasClient(overridden))
        // Пробельные значения считаются незаполненными и откатываются к встроенным.
        val blank = initial.copy(clientId = "  ", clientSecret = "  ")
        assertEquals(EmbeddedOAuth.CLIENT_ID, auth.effectiveClientId(blank))
    }

}
