import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
}

// Встроенный OAuth-клиент типа «Desktop app» для входа в Google Drive одной кнопкой.
// Локально ключи берутся из .google-oauth.properties (в .gitignore), в CI — из
// переменных окружения MURREADER_GOOGLE_CLIENT_ID / MURREADER_GOOGLE_CLIENT_SECRET.
// Если ключей нет, приложение всё равно собирается: поля клиента остаются в настройках.
val oauthProps = Properties().apply {
    val file = rootProject.file(".google-oauth.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val embeddedClientId = (
    oauthProps.getProperty("clientId") ?: System.getenv("MURREADER_GOOGLE_CLIENT_ID") ?: ""
).trim()
val embeddedClientSecret = (
    oauthProps.getProperty("clientSecret") ?: System.getenv("MURREADER_GOOGLE_CLIENT_SECRET") ?: ""
).trim()
val oauthSourceDir = layout.buildDirectory.dir("generated/oauth/kotlin")
val versionSourceDir = layout.buildDirectory.dir("generated/version/kotlin")

val generateAppVersion = tasks.register("generateAppVersion") {
    val outputDir = versionSourceDir
    val version = appVersion
    inputs.property("appVersion", version)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("com/reader/app/desktop/ui/AppVersion.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |package com.reader.app.desktop.ui
            |
            |/** Версия приложения из gradle.properties (генерируется сборкой). */
            |internal const val DESKTOP_VERSION: String = "$version"
            |""".trimMargin(),
        )
    }
}

val generateOAuthConfig = tasks.register("generateOAuthConfig") {
    val outputDir = oauthSourceDir
    val clientId = embeddedClientId
    val clientSecret = embeddedClientSecret
    inputs.property("oauthConfigured", clientId.isNotEmpty())
    inputs.property("oauthDigest", (clientId + ":" + clientSecret).hashCode())
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("com/reader/app/desktop/EmbeddedOAuth.kt").asFile
        file.parentFile.mkdirs()
        fun esc(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        file.writeText(
            """
            |package com.reader.app.desktop
            |
            |/** Встроенный OAuth-клиент Desktop app (генерируется сборкой). */
            |internal object EmbeddedOAuth {
            |    const val CLIENT_ID: String = "${esc(clientId)}"
            |    const val CLIENT_SECRET: String = "${esc(clientSecret)}"
            |
            |    /** Ключи встроены в сборку — вход доступен одной кнопкой. */
            |    val configured: Boolean get() = CLIENT_ID.isNotBlank()
            |}
            |""".trimMargin(),
        )
    }
}

// Десктопное приложение переиспользует парсеры и чистую JVM-логику Android-приложения
// прямо из его исходников: одни и те же файлы компилируются в обоих модулях.
val sharedMainIncludes = listOf(
    "com/reader/app/desktop/**",
    "com/reader/app/data/DriveAuthBridge.kt",
    "com/reader/app/parser/**",
    "com/reader/app/data/Book.kt",
    "com/reader/app/data/AnnotationsModels.kt",
    "com/reader/app/data/AppLog.kt",
    "com/reader/app/data/AtomicFiles.kt",
    "com/reader/app/data/BookmarkExport.kt",
    "com/reader/app/data/BookPosition.kt",
    "com/reader/app/data/BookTextCache.kt",
    "com/reader/app/data/DriveClient.kt",
    "com/reader/app/data/DriveSyncCrypto.kt",
    "com/reader/app/data/DriveSyncProtocol.kt",
    "com/reader/app/data/Kosync.kt",
    "com/reader/app/data/KosyncClient.kt",
    "com/reader/app/data/NetworkPolicy.kt",
    "com/reader/app/data/SecretJson.kt",
    "com/reader/app/data/LibraryIndexStore.kt",
    "com/reader/app/data/Opds.kt",
    "com/reader/app/data/OpdsClient.kt",
    "com/reader/app/data/ProgressModels.kt",
    "com/reader/app/data/QuoteCardModel.kt",
    "com/reader/app/data/QuoteExport.kt",
    "com/reader/app/data/ReaderSettings.kt",
    "com/reader/app/data/ReadingEnums.kt",
    "com/reader/app/data/Rsvp.kt",
    "com/reader/app/data/SpeechText.kt",
    "com/reader/app/data/SyncModels.kt",
    "com/reader/app/data/Tls.kt",
    "com/reader/app/data/Translation.kt",
    "com/reader/app/data/Tts.kt",
    "com/reader/app/data/Updates.kt",
    "com/reader/app/ui/BookSearch.kt",
    "com/reader/app/ui/CastAudioServer.kt",
    "com/reader/app/ui/CastNetwork.kt",
    "com/reader/app/ui/ChapterLayout.kt",
    "com/reader/app/ui/LibraryTitleLayout.kt",
    "com/reader/app/ui/PositionMigration.kt",
    "com/reader/app/ui/Paginator.kt",
    "com/reader/app/ui/PageCache.kt",
    "com/reader/app/ui/PaperTexture.kt",
    "com/reader/app/ui/QuoteHighlights.kt",
    "com/reader/app/ui/ReaderSelection.kt",
    "com/reader/app/ui/theme/Theme.kt",
)

val sharedTestIncludes = listOf(
    "com/reader/app/desktop/**",
    "com/reader/app/parser/**",
    "com/reader/app/data/AtomicFilesTest.kt",
    "com/reader/app/data/KosyncClientTest.kt",
    "com/reader/app/data/LibraryIndexStoreTest.kt",
    "com/reader/app/data/NetworkPolicyTest.kt",
    "com/reader/app/data/PositionMigrationTest.kt",
    "com/reader/app/data/SecretJsonTest.kt",
    "com/reader/app/data/KosyncTest.kt",
    "com/reader/app/data/DriveSyncCryptoTest.kt",
    "com/reader/app/data/OpdsClientTest.kt",
    "com/reader/app/data/SpeechTextTest.kt",
    "com/reader/app/data/RsvpTest.kt",
    "com/reader/app/data/SyncMergeTest.kt",
    "com/reader/app/data/TlsTest.kt",
    "com/reader/app/data/TranslationTest.kt",
    "com/reader/app/data/TtsTest.kt",
    "com/reader/app/data/TtsNotesTest.kt",
    "com/reader/app/data/UpdatesTest.kt",
    "com/reader/app/data/SileroTtsClientTest.kt",
    "com/reader/app/ui/BookSearchTest.kt",
    "com/reader/app/ui/CastAudioServerTest.kt",
    "com/reader/app/ui/LibraryTitleTest.kt",
    "com/reader/app/ui/QuoteHighlightsTest.kt",
    "com/reader/app/ui/ReaderSelectionTest.kt",
    "com/reader/app/ui/PageCacheTest.kt",
    "com/reader/app/data/BookFormatTest.kt",
    "com/reader/app/data/BookTest.kt",
    "com/reader/app/data/BookTextCacheTest.kt",
    "com/reader/app/data/BookmarkExportTest.kt",
    "com/reader/app/data/QuoteExportTest.kt",
)

sourceSets {
    main {
        kotlin.srcDir(oauthSourceDir)
        kotlin.srcDir(versionSourceDir)
        kotlin.srcDir("../app/src/main/java")
        kotlin.include(*sharedMainIncludes.toTypedArray())
    }
    test {
        kotlin.srcDir("../app/src/test/java")
        kotlin.include(*sharedTestIncludes.toTypedArray())
        // NotesTest опирается на helper из Android-тестов UI, которых нет в десктопном модуле.
        kotlin.exclude("com/reader/app/parser/NotesTest.kt")
    }
}


/** Проверка, что новые чистые JVM-исходники и тесты не забыты в общем списке десктопа. */
val checkSharedSources = tasks.register("checkSharedSources") {
    group = "verification"
    description = "Проверяет, что чистые JVM-исходники Android перечислены в общих исходниках десктопа"
    val appMain = rootProject.file("app/src/main/java")
    val appTest = rootProject.file("app/src/test/java")
    val mainIncludes = sharedMainIncludes
    val testIncludes = sharedTestIncludes
    // Чистые по импортам тесты, которые зависят от Android-классов (DataStore, Context, R).
    val androidOnlyPureTests = setOf(
        "com/reader/app/data/BackupCodecTest.kt",
        "com/reader/app/data/BackupProgressTest.kt",
        "com/reader/app/data/GamificationTest.kt",
        "com/reader/app/data/KosyncRetryDecisionTest.kt",
        "com/reader/app/data/ProgressStoreTest.kt",
        "com/reader/app/ui/LargeBookTest.kt",
    )
    inputs.files(fileTree(appMain) { include("com/reader/app/data/**", "com/reader/app/parser/**", "com/reader/app/ui/**") })
    inputs.files(fileTree(appTest) { include("**/*.kt") })
    doLast {
        fun matches(rel: String, patterns: List<String>): Boolean = patterns.any { pattern ->
            if (pattern.endsWith("/**")) rel.startsWith(pattern.dropLast(2)) else rel == pattern
        }
        fun isPure(file: java.io.File): Boolean {
            val text = file.readText()
            return !Regex("(?m)^import\\s+(android\\.|androidx\\.|com\\.reader\\.app\\.R\\b)").containsMatchIn(text)
        }
        val problems = mutableListOf<String>()
        appMain.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val rel = file.relativeTo(appMain).invariantSeparatorsPath
            if (!rel.startsWith("com/reader/app/data/") &&
                !rel.startsWith("com/reader/app/parser/") &&
                !rel.startsWith("com/reader/app/ui/")
            ) return@forEach
            if (isPure(file) && !matches(rel, mainIncludes)) {
                problems += "Чистый исходник не добавлен в sharedMainIncludes: $rel"
            }
        }
        appTest.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val rel = file.relativeTo(appTest).invariantSeparatorsPath
            if (isPure(file) && !matches(rel, testIncludes) && rel !in androidOnlyPureTests) {
                problems += "Чистый тест не добавлен в sharedTestIncludes: $rel"
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Список общих исходников десктопа рассинхронизирован:\n" +
                    problems.joinToString("\n") { " - $it" } +
                    "\nОбновите sharedMainIncludes/sharedTestIncludes в desktop/build.gradle.kts.",
            )
        }
    }
}

kotlin {
    jvmToolchain(21)
}

tasks.named("compileKotlin") {
    dependsOn(generateOAuthConfig, generateAppVersion, checkSharedSources)
}
tasks.named("check") {
    dependsOn(checkSharedSources)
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
            // Локальный OAuth-сервер входа в Google Drive использует com.sun.net.httpserver,
            // а PATCH-запросы к Google Drive — java.net.http.HttpClient.
            modules("jdk.httpserver", "java.net.http")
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

// На Linux нативный jpackage-лаунчер порождает вспомогательный процесс, который
// при выходе падает в libapplauncher (core dump в systemd-coredump на каждом запуске).
// Заменяем его небольшой обёрткой, запускающей JVM напрямую из runtime приложения,
// и кладём туда же стандартный launcher `java` из JDK сборки.
if (System.getProperty("os.name").lowercase().contains("linux")) {
    tasks.configureEach {
        if (name == "createDistributable") {
            doLast {
                val appDir = layout.buildDirectory
                    .dir("compose/binaries/main/app/MurReader")
                    .get().asFile
                val appLib = File(appDir, "lib/app")
                val runtimeBin = File(appDir, "lib/runtime/bin")
                val jdkJava = File(System.getProperty("java.home"), "bin/java")
                check(jdkJava.isFile) { "Не найден launcher java: $jdkJava" }
                runtimeBin.mkdirs()
                val runtimeJava = File(runtimeBin, "java")
                jdkJava.copyTo(runtimeJava, overwrite = true)
                runtimeJava.setExecutable(true)

                val launcher = File(appDir, "bin/MurReader")
                check(launcher.isFile) { "Не найден launcher jpackage: $launcher" }
                launcher.writeText(
                    """
                    |#!/bin/sh
                    |# Запуск JVM напрямую: обход нативного jpackage-лаунчера,
                    |# который на Linux оставляет core dump при выходе.
                    |APPDIR="${'$'}(CDPATH= cd -- "${'$'}(dirname -- "${'$'}0")/.." && pwd)"
                    |exec "${'$'}APPDIR/lib/runtime/bin/java" \
                    |  -Djpackage.app-version=$appVersion \
                    |  -Dcompose.application.resources.dir="${'$'}APPDIR/lib/app/resources" \
                    |  -Dcompose.application.configure.swing.globals=true \
                    |  -Dskiko.library.path="${'$'}APPDIR/lib/app" \
                    |  -cp "${'$'}APPDIR/lib/app/*" \
                    |  com.reader.app.desktop.MainKt "${'$'}@"
                    |""".trimMargin(),
                )
                launcher.setExecutable(true)
            }
        }
    }
}
