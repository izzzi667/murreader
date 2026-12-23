import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
}

// Десктопное приложение переиспользует парсеры и чистую JVM-логику Android-приложения
// прямо из его исходников: одни и те же файлы компилируются в обоих модулях.
sourceSets {
    main {
        kotlin.srcDir("../app/src/main/java")
        kotlin.include(
            "com/reader/app/desktop/**",
            "com/reader/app/data/DriveAuthBridge.kt",
            "com/reader/app/parser/**",
            "com/reader/app/data/Book.kt",
            "com/reader/app/data/AnnotationsModels.kt",
            "com/reader/app/data/BookmarkExport.kt",
            "com/reader/app/data/BookPosition.kt",
            "com/reader/app/data/BookTextCache.kt",
            "com/reader/app/data/DriveClient.kt",
            "com/reader/app/data/DriveSyncCrypto.kt",
            "com/reader/app/data/Kosync.kt",
            "com/reader/app/data/KosyncClient.kt",
            "com/reader/app/data/Opds.kt",
            "com/reader/app/data/OpdsClient.kt",
            "com/reader/app/data/ProgressModels.kt",
            "com/reader/app/data/QuoteCardModel.kt",
            "com/reader/app/data/QuoteExport.kt",
            "com/reader/app/data/ReaderSettings.kt",
            "com/reader/app/data/ReadingEnums.kt",
            "com/reader/app/data/SpeechText.kt",
            "com/reader/app/data/SyncModels.kt",
            "com/reader/app/data/Tls.kt",
            "com/reader/app/data/Translation.kt",
            "com/reader/app/data/Tts.kt",
            "com/reader/app/data/Updates.kt",
            "com/reader/app/ui/BookSearch.kt",
            "com/reader/app/ui/ChapterLayout.kt",
            "com/reader/app/ui/Paginator.kt",
            "com/reader/app/ui/PageCache.kt",
            "com/reader/app/ui/PaperTexture.kt",
            "com/reader/app/ui/QuoteHighlights.kt",
            "com/reader/app/ui/ReaderSelection.kt",
            "com/reader/app/ui/theme/Theme.kt",
        )
    }
    test {
        kotlin.srcDir("../app/src/test/java")
        kotlin.include(
            "com/reader/app/desktop/**",
            "com/reader/app/parser/**",
            "com/reader/app/data/KosyncClientTest.kt",
            "com/reader/app/data/KosyncTest.kt",
            "com/reader/app/data/DriveSyncCryptoTest.kt",
            "com/reader/app/data/OpdsClientTest.kt",
            "com/reader/app/data/SpeechTextTest.kt",
            "com/reader/app/data/SyncMergeTest.kt",
            "com/reader/app/data/TlsTest.kt",
            "com/reader/app/data/TranslationTest.kt",
            "com/reader/app/data/TtsTest.kt",
            "com/reader/app/data/TtsNotesTest.kt",
            "com/reader/app/data/UpdatesTest.kt",
            "com/reader/app/data/SileroTtsClientTest.kt",
            "com/reader/app/ui/BookSearchTest.kt",
            "com/reader/app/ui/QuoteHighlightsTest.kt",
            "com/reader/app/ui/ReaderSelectionTest.kt",
            "com/reader/app/ui/PageCacheTest.kt",
        )
        // NotesTest опирается на helper из Android-тестов UI, которых нет в десктопном модуле.
        kotlin.exclude("com/reader/app/parser/NotesTest.kt")
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.components.resources)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jsoup)
    implementation(libs.kxml2)

    testImplementation(libs.junit)
    testImplementation(libs.kxml2)
}

val appVersion = providers.gradleProperty("appVersion").get()
// jpackage для macOS/Windows требует, чтобы старшая версия была больше нуля.
val jpackageVersion = if (appVersion.startsWith("0.")) "1.${appVersion.drop(2)}" else appVersion

compose.desktop {
    application {
        mainClass = "com.reader.app.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "MurReader"
            packageVersion = appVersion
            macOS {
                packageVersion = jpackageVersion
                dmgPackageVersion = jpackageVersion
            }
            windows {
                msiPackageVersion = jpackageVersion
            }
            // MSI на Windows ANSI-совместим (WiX LGHT0311 при кириллице), поэтому описание ASCII.
            description = "MurReader - cozy ebook reader"
            vendor = "MurReader"
        }
    }
}
