package com.reader.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Состояние проверки и установки обновления; общее для запуска и вкладки «О программе». */
sealed interface UpdateState {
    /** Ничего не происходит и показывать нечего. */
    data object Idle : UpdateState

    /** Идёт ручная проверка из настроек (автопроверка идёт молча). */
    data object Checking : UpdateState

    /** Установлена последняя версия (после ручной проверки). */
    data class UpToDate(val currentVersion: String) : UpdateState

    /** Найдена новая версия, ожидает решения пользователя. */
    data class Available(val release: ReleaseInfo, val currentVersion: String) : UpdateState

    /** Идёт скачивание APK. */
    data class Downloading(
        val release: ReleaseInfo,
        val currentVersion: String,
        val downloaded: Long,
        val total: Long,
    ) : UpdateState

    /** APK скачан и проверен, но Android не разрешает установку из приложения. */
    data class NeedsPermission(
        val release: ReleaseInfo,
        val currentVersion: String,
        val file: File,
    ) : UpdateState

    /** Ошибка проверки, скачивания или установки. */
    data class Error(
        val kind: UpdateErrorKind,
        val release: ReleaseInfo? = null,
        val currentVersion: String = "",
        val file: File? = null,
        val detail: String? = null,
    ) : UpdateState
}

/**
 * Проверка обновлений на GitHub Releases, загрузка и установка APK.
 * Один экземпляр на процесс, чтобы диалог в MainActivity и кнопка в настройках
 * работали с одним состоянием.
 */
class UpdateController private constructor(
    context: Context,
    private val store: SettingsStore,
    private val client: UpdateClient,
    private val clock: () -> Long,
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null

    /** Текущая установленная версия приложения. */
    fun currentVersion(): String = runCatching {
        appContext.packageManager
            .getPackageInfo(appContext.packageName, 0)
            .versionName
            .orEmpty()
    }.getOrNull().orEmpty().ifBlank { "0.1.0" }

    /**
     * Проверка при запуске: только если включена настройка, не чаще раза в сутки
     * и без показа прежнего отложенного релиза. Ошибки сети глотаются молча.
     */
    fun checkOnStartupIfDue() {
        if (job?.isActive == true || _state.value !is UpdateState.Idle) return
        job = scope.launch {
            val settings = store.settings.first()
            if (!settings.checkUpdatesOnStartup) return@launch
            val now = clock()
            if (now - store.lastUpdateCheckAt() < CHECK_INTERVAL_MS) return@launch
            runCheck(manual = false)
        }
    }

    /** Ручная проверка из настроек: показывает и «нет обновлений», и ошибки. */
    fun checkNow() {
        if (job?.isActive == true) return
        if (_state.value is UpdateState.Downloading) return
        job = scope.launch {
            _state.value = UpdateState.Checking
            runCheck(manual = true)
        }
    }

    private suspend fun runCheck(manual: Boolean) {
        val current = currentVersion()
        try {
            val release = withContext(Dispatchers.IO) { client.fetchLatestRelease() }
            store.saveUpdateCheckAt(clock())
            if (!UpdateClient.isNewerVersion(release.version, current)) {
                _state.value = if (manual) UpdateState.UpToDate(current) else UpdateState.Idle
                return
            }
            if (!manual && store.skippedUpdateVersion() == release.version) {
                _state.value = UpdateState.Idle
                return
            }
            _state.value = UpdateState.Available(release, current)
        } catch (e: UpdateException) {
            if (manual) {
                _state.value = UpdateState.Error(e.kind, detail = e.detail)
            } else {
                _state.value = UpdateState.Idle
            }
            runCatchingLogged("Updates", "Не удалось сохранить время проверки обновлений") {
                store.saveUpdateCheckAt(clock())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = if (manual) {
                UpdateState.Error(UpdateErrorKind.Unknown, detail = e.message)
            } else {
                UpdateState.Idle
            }
        }
    }

    /** Скачивает APK, проверяет SHA-256 и подпись, затем открывает системную установку. */
    fun downloadAndInstall() {
        val (release, current) = when (val state = _state.value) {
            is UpdateState.Available -> state.release to state.currentVersion
            is UpdateState.Error -> state.release?.let { it to state.currentVersion } ?: return
            else -> return
        }
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = UpdateState.Downloading(release, current, 0L, 0L)
            try {
                val directory = File(appContext.cacheDir, UPDATE_DIR)
                directory.mkdirs()
                directory.listFiles()?.forEach { it.delete() }
                val safeName = release.apkName
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .ifBlank { "murreader-update.apk" }
                val target = File(directory, safeName)
                val file = client.downloadApk(release.apkUrl, target, release.sha256) { downloaded, total ->
                    val currentState = _state.value
                    if (currentState is UpdateState.Downloading) {
                        _state.value = currentState.copy(downloaded = downloaded, total = total)
                    }
                }
                if (!signatureMatches(file)) {
                    file.delete()
                    _state.value = UpdateState.Error(
                        kind = UpdateErrorKind.Signature,
                        release = release,
                        currentVersion = current,
                    )
                    return@launch
                }
                installFile(release, current, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                _state.value = UpdateState.Error(e.kind, release, current, detail = e.detail)
            } catch (e: Exception) {
                _state.value = UpdateState.Error(
                    UpdateErrorKind.Unknown,
                    release,
                    current,
                    detail = e.message,
                )
            }
        }
    }

    /** Повторная попытка установки уже скачанного и проверенного APK. */
    fun retryInstall() {
        val state = _state.value as? UpdateState.NeedsPermission ?: return
        installFile(state.release, state.currentVersion, state.file)
    }

    /** Открывает системные настройки разрешения установки неизвестных приложений. */
    fun openInstallPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
    }

    /** Открывает страницу релиза в браузере: запасной путь, если установка не удалась. */
    fun openReleasePage(release: ReleaseInfo?) {
        val url = release?.pageUrl?.takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: UpdateClient.RELEASES_PAGE
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
    }

    /** «Позже»: запоминает версию, чтобы автопроверка не предлагала её снова. */
    fun dismiss() {
        val release = when (val state = _state.value) {
            is UpdateState.Available -> state.release
            is UpdateState.Downloading -> state.release
            is UpdateState.NeedsPermission -> state.release
            is UpdateState.Error -> state.release
            else -> null
        }
        if (release != null) {
            scope.launch { store.saveSkippedUpdateVersion(release.version) }
        }
        close()
    }

    /** Закрывает диалог без запоминания версии (крестик/нажатие вне окна/ошибка). */
    fun close() {
        if (_state.value is UpdateState.Downloading) {
            job?.cancel()
        }
        _state.value = UpdateState.Idle
    }

    /**
     * Полностью останавливает контроллер (отменяет задания и scope).
     * Синглтон [get] живёт весь процесс; метод нужен тестам/явному завершению.
     */
    fun shutdown() {
        job?.cancel()
        job = null
        scope.cancel()
        _state.value = UpdateState.Idle
    }

    private fun installFile(release: ReleaseInfo, current: String, file: File) {
        if (!canInstallPackages()) {
            _state.value = UpdateState.NeedsPermission(release, current, file)
            return
        }
        val started = runCatching {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }.isSuccess
        _state.value = if (started) {
            UpdateState.Idle
        } else {
            UpdateState.Error(UpdateErrorKind.Install, release, current, file)
        }
    }

    private fun canInstallPackages(): Boolean =
        runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    /** Подпись скачанного APK должна совпадать с подписью установленного приложения. */
    private fun signatureMatches(apk: File): Boolean {
        val pm = appContext.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val installed = runCatching {
            pm.getPackageInfo(appContext.packageName, flags)
        }.getOrNull() ?: return false
        val archive = runCatching {
            pm.getPackageArchiveInfo(apk.absolutePath, flags)
        }.getOrNull() ?: return false
        if (!archive.packageName.isNullOrBlank() && archive.packageName != appContext.packageName) {
            return false
        }
        val expected = signerDigests(installed)
        val actual = signerDigests(archive)
        return expected.isNotEmpty() && actual.isNotEmpty() && expected == actual
    }

    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners
            } else {
                signing.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures
            ?.map { signature -> sha256Hex(signature.toByteArray()) }
            ?.toSet()
            .orEmpty()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    companion object {
        /** Проверять обновления при запуске не чаще раза в сутки. */
        const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L
        private const val UPDATE_DIR = "updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

        @Volatile
        private var instance: UpdateController? = null

        // Синглтон живёт весь процесс: общий для диалога и вкладки настроек;
        // scope отменяется только явным shutdown(), а не закрытием диалога.
        fun get(context: Context): UpdateController =
            instance ?: synchronized(this) {
                instance ?: UpdateController(
                    context = context.applicationContext,
                    store = SettingsStore(context.applicationContext),
                    client = UpdateClient(),
                    clock = { System.currentTimeMillis() },
                ).also { instance = it }
            }
    }
}
