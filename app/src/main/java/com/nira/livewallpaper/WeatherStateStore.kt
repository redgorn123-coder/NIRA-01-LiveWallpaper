package com.nira.livewallpaper

import android.content.Context

/**
 * Atomic Offline Weather Snapshot Store (V3.4.0 / VC 18).
 * - Persists WeatherSnapshot via AtomicConfigStore (CRC32 + SHA-256 + .bak self-healing).
 * - Maintains a Zero-GC in-memory snapshot cache for 60fps/120fps GL render thread reads.
 * - 100% Offline Safe: NiraWallpaperService reads ONLY local AtomicConfigStore cache (Zero network calls).
 */
object WeatherStateStore {
    private const val WEATHER_STORE_FILE = "weather_snapshot_v340.json"
    const val STALE_CACHE_MS = 21_600_000L // 6 hours max age for Live Weather cache

    @Volatile
    private var cachedSnapshot: WeatherSnapshot? = null

    @Volatile
    private var lastLoadedVersionStamp: Long = -1L

    fun getCachedSnapshot(context: Context, forceReload: Boolean = false): WeatherSnapshot {
        val stamp = WallpaperPrefs.getWeatherStateStamp(context)
        val existing = cachedSnapshot
        if (!forceReload && existing != null && stamp == lastLoadedVersionStamp) {
            return existing
        }
        val appCtx = context.applicationContext
        val res = AtomicConfigStore.readJsonVerified(appCtx, WEATHER_STORE_FILE)
        val snap = if (res.json != null) {
            WeatherSnapshot.fromJsonSafe(res.json)
        } else {
            WeatherSnapshot.defaultCalm(WallpaperPrefs.getWeatherProvinceCode(appCtx))
        }
        cachedSnapshot = snap
        lastLoadedVersionStamp = stamp
        return snap
    }

    fun saveSnapshot(context: Context, snapshot: WeatherSnapshot): WeatherSnapshot {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val stamped = snapshot.copy(updatedAtEpochMs = if (snapshot.updatedAtEpochMs > 0L) snapshot.updatedAtEpochMs else now)
        cachedSnapshot = stamped
        AtomicConfigStore.writeJsonAtomic(appCtx, WEATHER_STORE_FILE, stamped.toJson())
        WallpaperPrefs.setWeatherProvinceCode(appCtx, stamped.provinceCode)
        WallpaperPrefs.setWeatherStormFlashEnabled(appCtx, stamped.stormFlashEnabled)
        WallpaperPrefs.bumpWeatherStateStamp(appCtx, now)
        lastLoadedVersionStamp = now
        return stamped
    }

    fun applySimulationPreset(context: Context, presetKey: String): WeatherSnapshot {
        val appCtx = context.applicationContext
        val cur = getCachedSnapshot(appCtx)
        val provCode = WallpaperPrefs.getWeatherProvinceCode(appCtx)
        val flashOn = WallpaperPrefs.isWeatherStormFlashEnabled(appCtx)
        val next = SimulatedWeatherDataSource.buildPresetSnapshot(
            presetKey = presetKey,
            provinceCode = provCode,
            preferredIntensity = cur.fxIntensity,
            stormFlashEnabled = flashOn
        )
        if (presetKey == SimulatedWeatherDataSource.PRESET_NORMAL_OFF) {
            WallpaperPrefs.setWeatherFxEnabled(appCtx, false)
        } else {
            WallpaperPrefs.setWeatherFxEnabled(appCtx, true)
        }
        return saveSnapshot(appCtx, next)
    }

    fun updateFxIntensity(context: Context, intensity: WeatherFxIntensity): WeatherSnapshot {
        val appCtx = context.applicationContext
        val cur = getCachedSnapshot(appCtx)
        if (intensity == WeatherFxIntensity.OFF) {
            WallpaperPrefs.setWeatherFxEnabled(appCtx, false)
        } else {
            WallpaperPrefs.setWeatherFxEnabled(appCtx, true)
        }
        return saveSnapshot(appCtx, cur.copy(fxIntensity = intensity, updatedAtEpochMs = System.currentTimeMillis()))
    }

    fun updateProvinceCode(context: Context, provinceCode: String): WeatherSnapshot {
        val appCtx = context.applicationContext
        val valid = ThailandProvinceDirectory.findByCode(provinceCode)
        val cur = getCachedSnapshot(appCtx)
        return saveSnapshot(appCtx, cur.copy(provinceCode = valid.code, updatedAtEpochMs = System.currentTimeMillis()))
    }

    fun updateStormFlashEnabled(context: Context, enabled: Boolean): WeatherSnapshot {
        val appCtx = context.applicationContext
        val cur = getCachedSnapshot(appCtx)
        return saveSnapshot(appCtx, cur.copy(stormFlashEnabled = enabled, updatedAtEpochMs = System.currentTimeMillis()))
    }

    fun isLiveCacheStale(
        context: Context,
        snapshot: WeatherSnapshot = getCachedSnapshot(context),
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!WallpaperPrefs.isWeatherLiveApiEnabled(context)) return false
        if (snapshot.sourceMode == WeatherSourceMode.SIMULATION) return false
        val refTs = maxOf(snapshot.updatedAtEpochMs, WallpaperPrefs.getWeatherLastLiveSyncMs(context))
        if (refTs <= 0L) return true
        return (nowMs - refTs) > STALE_CACHE_MS
    }

    fun getWeatherSourceDiagLabel(
        context: Context,
        snapshot: WeatherSnapshot = getCachedSnapshot(context)
    ): String {
        val liveOn = WallpaperPrefs.isWeatherLiveApiEnabled(context)
        return when {
            !liveOn -> if (snapshot.sourceMode == WeatherSourceMode.SIMULATION) "SIM" else "CACHE"
            isLiveCacheStale(context, snapshot) -> "STALE_FALLBACK"
            snapshot.sourceMode == WeatherSourceMode.LIVE_API -> "LIVE(${WallpaperPrefs.getWeatherSyncIntervalHours(context)}h)"
            else -> "CACHE"
        }
    }

    fun formatLastSyncAgeLabel(
        context: Context,
        snapshot: WeatherSnapshot = getCachedSnapshot(context),
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val ts = maxOf(snapshot.updatedAtEpochMs, WallpaperPrefs.getWeatherLastLiveSyncMs(context))
        if (ts <= 0L) return "Never"
        val diffMin = ((nowMs - ts).coerceAtLeast(0L) / 60_000L)
        return when {
            diffMin < 1L -> "<1m"
            diffMin < 60L -> "${diffMin}m"
            else -> "${diffMin / 60L}h${diffMin % 60L}m"
        }
    }

    fun invalidateMemoryCache() {
        lastLoadedVersionStamp = -1L
    }
}
// EOF_VERIFIED: WeatherStateStore.kt
