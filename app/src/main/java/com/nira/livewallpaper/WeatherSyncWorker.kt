package com.nira.livewallpaper

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * WorkManager Background Live Weather Sync Worker (V3.4.1 / VC 19).
 * - Strictly runs ONLY when user enables Live Weather API AND Weather FX is ON.
 * - Constraints: NetworkType.CONNECTED + setRequiresBatteryNotLow(true) (1 / 2 / 3 hours, default 3h).
 * - Writes updated WeatherSnapshot into WeatherStateStore (AtomicConfigStore) and sends an internal
 *   local broadcast so NiraWallpaperService refreshes purely from local offline cache (100% Offline Service!).
 * - Automatically cancels itself via cancelUniqueWork() whenever user switches to Simulation or turns FX OFF.
 */
class WeatherSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val ctx = applicationContext
        if (!WallpaperPrefs.isWeatherLiveApiEnabled(ctx) || !WallpaperPrefs.isWeatherFxEnabled(ctx)) {
            WeatherSyncScheduler.cancel(ctx)
            return Result.success()
        }
        val outcome = CommercialWeatherProxyClient.syncCurrentCityNow(ctx, recordManualStamp = false)
        if (outcome.success) {
            PatchManager.broadcastPatchUpdated(ctx, WallpaperPrefs.getActivePatchVersion(ctx))
            SmartDockStateManager.broadcastSync(ctx)
        }
        return Result.success()
    }
}

object WeatherSyncScheduler {
    const val UNIQUE_WORK_NAME = "nira_live_weather_sync"
    private const val WORK_TAG = "nira_weather_sync_tag"

    fun reconcileSchedule(context: Context) {
        val appCtx = context.applicationContext
        val liveEnabled = WallpaperPrefs.isWeatherLiveApiEnabled(appCtx)
        val fxEnabled = WallpaperPrefs.isWeatherFxEnabled(appCtx)
        if (!liveEnabled || !fxEnabled) {
            cancel(appCtx)
            return
        }
        schedulePeriodic(appCtx, WallpaperPrefs.getWeatherSyncIntervalHours(appCtx))
    }

    fun schedulePeriodic(context: Context, intervalHours: Int) {
        val appCtx = context.applicationContext
        val safeHours = if (intervalHours in setOf(1, 2, 3)) intervalHours else 3
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<WeatherSyncWorker>(safeHours.toLong(), TimeUnit.HOURS)
                .setConstraints(constraints)
                .addTag(WORK_TAG)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(appCtx, "WeatherSync", "WORK_SCHEDULE_ERR", throwable = t)
        }
    }

    fun cancel(context: Context) {
        val appCtx = context.applicationContext
        try {
            WorkManager.getInstance(appCtx).cancelUniqueWork(UNIQUE_WORK_NAME)
        } catch (_: Throwable) {
        }
    }
}
// EOF_VERIFIED: WeatherSyncWorker.kt
