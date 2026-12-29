package com.reader.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Фоновая периодическая синхронизация Google Drive.
 * Расписание пересоздаётся при каждом изменении настроек и отменяется,
 * когда синхронизация выключена или выбрано «Только вручную».
 */
object DriveSyncScheduler {
    private const val UNIQUE_WORK = "drive_sync_periodic"
    private const val MIN_INTERVAL_MINUTES = 15L

    fun apply(context: Context, settings: DriveSyncSettings) {
        val appContext = context.applicationContext
        val workManager = WorkManager.getInstance(appContext)
        if (!settings.enabled || !settings.connected || settings.syncIntervalMinutes <= 0) {
            workManager.cancelUniqueWork(UNIQUE_WORK)
            return
        }
        val interval = settings.syncIntervalMinutes.coerceAtLeast(MIN_INTERVAL_MINUTES.toInt()).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED,
            )
            .build()
        val request = PeriodicWorkRequestBuilder<DriveSyncWorker>(interval, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}

/** Рабочий запуск периодической синхронизации. */
class DriveSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = DriveSyncRepository.get(applicationContext)
        val settings = repository.settings.first()
        if (!settings.enabled || !settings.connected || settings.syncIntervalMinutes <= 0) {
            return Result.success()
        }
        if (!settings.syncLibrary && !settings.syncSettings && !settings.syncProgress &&
            !settings.syncStats && !settings.syncNotes
        ) {
            return Result.success()
        }
        val ran = repository.syncNow(manual = false)
        val status = repository.status.value
        val transientServer = status is DriveSyncStatus.Error &&
            status.failure == DriveSyncFailure.Server &&
            status.detail?.let { Regex("HTTP (5\\d\\d|429)").containsMatchIn(it) } == true
        val shouldRetry = !ran ||
            status is DriveSyncStatus.Error && (status.failure == DriveSyncFailure.Network || transientServer)
        return if (shouldRetry) Result.retry() else Result.success()
    }
}

/**
 * Проверяет запрет синхронизации в мобильной сети. Блокирует только активное
 * мобильное (лимитное) подключение; без сети запрос упадёт обычной сетевой ошибкой.
 */
object DriveNetworkGate {
    fun isWifiOnlyBlocked(context: Context, settings: DriveSyncSettings): Boolean {
        if (!settings.wifiOnly) return false
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
