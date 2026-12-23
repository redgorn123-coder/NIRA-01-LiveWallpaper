package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Configurable HTTPS-Only Endpoint Configuration for Live Weather & PM2.5 Data (V3.4.1 / VC 19).
 * - Zero embedded API keys or secrets.
 * - Supports custom Cloudflare Worker Proxy (TMD Open Data + Air4Thai) returning standard JSON:
 *   { "condition": "CLEAR|CLOUDY|RAIN|STORM|HAZE_PM25", "tempC": 32.0, "pm25Ugm3": 18.0, "aqiLevel": 0, "isDaytime": true }
 * - Defaults to keyless public HTTPS Open-Meteo Forecast + Air Quality endpoints using ONLY static
 *   provincial center lat/lon from ThailandProvinceDirectory (100% Zero-GPS).
 */
data class WeatherEndpointConfig(
    val customProxyUrlHttps: String = "",
    val connectTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
    val readTimeoutMs: Int = DEFAULT_TIMEOUT_MS
) {
    companion object {
        const val DEFAULT_TIMEOUT_MS = 8_000
        const val PUBLIC_FORECAST_BASE = "https://api.open-meteo.com/v1/forecast"
        const val PUBLIC_AIR_QUALITY_BASE = "https://air-quality-api.open-meteo.com/v1/air-quality"

        fun fromPrefs(context: Context): WeatherEndpointConfig {
            val proxy = WallpaperPrefs.getWeatherCustomProxyUrl(context)
            return WeatherEndpointConfig(
                customProxyUrlHttps = if (PatchSecurityValidator.isValidHttpsUrl(proxy)) proxy else ""
            )
        }
    }
}

/**
 * Live Zero-GPS Weather Data Source plugging directly into V3.4.0 WeatherDataSource Interface.
 * - Strictly invoked ONLY from MainActivity background threads or WeatherSyncWorker (WorkManager).
 * - NEVER invoked from NiraWallpaperService (Service remains 100% offline!).
 * - Pure HttpURLConnection, HTTPS-Only, 8s Connect/Read Timeout, Zero-PII, Graceful Fallback to OFFLINE_CACHE.
 */
object LiveWeatherDataSource : WeatherDataSource {
    const val MANUAL_REFRESH_COOLDOWN_MS = 5L * 60L * 1000L // 5-minute manual refresh cooldown
    private const val MAX_RESPONSE_CHARS = 32_768

    override val sourceId: String = "nira_live_weather_zero_gps_v341"
    override val mode: WeatherSourceMode = WeatherSourceMode.LIVE_API

    data class LiveSyncOutcome(
        val success: Boolean,
        val snapshot: WeatherSnapshot,
        val statusCode: String,
        val messageTh: String
    )

    fun registerWithRegistry() {
        WeatherDataSourceRegistry.registerLiveDataSource(this)
    }

    fun remainingManualCooldownSec(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        val last = WallpaperPrefs.getWeatherLastManualRefreshMs(context)
        if (last <= 0L) return 0L
        val elapsed = (nowMs - last).coerceAtLeast(0L)
        if (elapsed >= MANUAL_REFRESH_COOLDOWN_MS) return 0L
        return ((MANUAL_REFRESH_COOLDOWN_MS - elapsed + 999L) / 1000L).coerceAtLeast(1L)
    }

    override fun fetchSnapshot(context: Context, province: ProvinceLocation): WeatherSnapshot {
        return syncProvinceNow(context, province, recordManualStamp = false).snapshot
    }

    fun syncCurrentProvinceNow(
        context: Context,
        recordManualStamp: Boolean = false
    ): LiveSyncOutcome {
        val appCtx = context.applicationContext
        val provCode = WallpaperPrefs.getWeatherProvinceCode(appCtx)
        val province = ThailandProvinceDirectory.findByCode(provCode)
        return syncProvinceNow(appCtx, province, recordManualStamp = recordManualStamp)
    }

    fun syncProvinceNow(
        context: Context,
        province: ProvinceLocation,
        recordManualStamp: Boolean = false
    ): LiveSyncOutcome {
        val appCtx = context.applicationContext
        registerWithRegistry()
        val nowMs = System.currentTimeMillis()
        val cached = WeatherStateStore.getCachedSnapshot(appCtx)
        val cfg = WeatherEndpointConfig.fromPrefs(appCtx)
        val preferredIntensity = if (cached.fxIntensity == WeatherFxIntensity.OFF) {
            WeatherFxIntensity.SUBTLE
        } else {
            cached.fxIntensity
        }
        val stormFlash = WallpaperPrefs.isWeatherStormFlashEnabled(appCtx)

        return try {
            val fetched = if (cfg.customProxyUrlHttps.isNotEmpty()) {
                fetchFromCustomProxyHttps(cfg, province, preferredIntensity, stormFlash, nowMs)
            } else {
                fetchFromPublicZeroGpsHttps(cfg, province, preferredIntensity, stormFlash, nowMs)
            }
            if (fetched != null) {
                val saved = WeatherStateStore.saveSnapshot(appCtx, fetched)
                WallpaperPrefs.setWeatherLastLiveSyncMs(appCtx, nowMs)
                WallpaperPrefs.setWeatherLastSyncStatus(appCtx, "OK")
                if (recordManualStamp) {
                    WallpaperPrefs.setWeatherLastManualRefreshMs(appCtx, nowMs)
                }
                BlackboxRecorder.recordEvent(
                    context = appCtx,
                    tag = "LiveWeather",
                    event = "LIVE_WEATHER_SYNC_OK",
                    detail = "prov=${province.code} cond=${saved.condition.shortCode} temp=${saved.tempC.toInt()}C pm25=${saved.pm25Ugm3.toInt()}"
                )
                LiveSyncOutcome(
                    success = true,
                    snapshot = saved,
                    statusCode = "OK",
                    messageTh = "อัปเดตสภาพอากาศสดสำเร็จ: ${province.nameTh} • ${saved.condition.labelTh} (${saved.tempC.toInt()}°C, PM2.5=${saved.pm25Ugm3.toInt()})"
                )
            } else {
                handleFallbackToCache(appCtx, cached, province, "PARSE_OR_EMPTY")
            }
        } catch (t: Throwable) {
            handleFallbackToCache(appCtx, cached, province, t.javaClass.simpleName)
        }
    }

    private fun handleFallbackToCache(
        appCtx: Context,
        cached: WeatherSnapshot,
        province: ProvinceLocation,
        reasonTag: String
    ): LiveSyncOutcome {
        val isStale = WeatherStateStore.isLiveCacheStale(appCtx, cached)
        val fallbackStatus = if (isStale) "STALE_FALLBACK" else "OFFLINE_CACHE"
        WallpaperPrefs.setWeatherLastSyncStatus(appCtx, fallbackStatus)
        val safeReason = BlackboxRecorder.sanitizeZeroPii(reasonTag).take(48)
        BlackboxRecorder.recordEvent(
            context = appCtx,
            tag = "LiveWeather",
            event = "LIVE_WEATHER_SYNC_FALLBACK",
            detail = "prov=${province.code} status=$fallbackStatus err=$safeReason"
        )
        val fallbackSnap = cached.copy(sourceMode = WeatherSourceMode.OFFLINE_CACHE)
        return LiveSyncOutcome(
            success = false,
            snapshot = fallbackSnap,
            statusCode = fallbackStatus,
            messageTh = if (isStale) {
                "เชื่อมต่อ Live Weather ไม่ได้ และแคชเก่าเกิน 6 ชม. — สลับสีกลับธีม/แบตอัตโนมัติ (STALE_FALLBACK)"
            } else {
                "ไม่สามารถเชื่อมต่อ Live Weather ได้ — คงใช้แคชออฟไลน์ล่าสุดของ ${province.nameTh}"
            }
        )
    }

    private fun fetchFromCustomProxyHttps(
        cfg: WeatherEndpointConfig,
        province: ProvinceLocation,
        intensity: WeatherFxIntensity,
        stormFlash: Boolean,
        nowMs: Long
    ): WeatherSnapshot? {
        val base = cfg.customProxyUrlHttps
        if (!PatchSecurityValidator.isValidHttpsUrl(base)) return null
        val sep = if (base.contains('?')) '&' else '?'
        val encodedCode = URLEncoder.encode(province.code, "UTF-8")
        val latStr = String.format(Locale.US, "%.4f", province.lat)
        val lonStr = String.format(Locale.US, "%.4f", province.lon)
        val fullUrl = "${base}${sep}province=$encodedCode&lat=$latStr&lon=$lonStr"
        val raw = httpGetHttpsOnly(fullUrl, cfg.connectTimeoutMs, cfg.readTimeoutMs) ?: return null
        val obj = JSONObject(raw)
        val condRaw = obj.optString("condition", "CLEAR")
        val tempC = obj.optDouble("tempC", 30.0).toFloat().coerceIn(-30.0f, 55.0f)
        val pm25 = obj.optDouble("pm25Ugm3", 18.0).toFloat().coerceIn(0.0f, 500.0f)
        val aqi = if (obj.has("aqiLevel")) obj.optInt("aqiLevel", computeAqiLevel(pm25)) else computeAqiLevel(pm25)
        val isDay = obj.optBoolean("isDaytime", true)
        return WeatherSnapshot(
            condition = WeatherCondition.fromNameSafe(condRaw),
            tempC = tempC,
            pm25Ugm3 = pm25,
            aqiLevel = aqi.coerceIn(0, 4),
            isDaytime = isDay,
            sourceMode = WeatherSourceMode.LIVE_API,
            fxIntensity = intensity,
            stormFlashEnabled = stormFlash,
            provinceCode = province.code,
            updatedAtEpochMs = nowMs
        )
    }

    private fun fetchFromPublicZeroGpsHttps(
        cfg: WeatherEndpointConfig,
        province: ProvinceLocation,
        intensity: WeatherFxIntensity,
        stormFlash: Boolean,
        nowMs: Long
    ): WeatherSnapshot? {
        val latStr = String.format(Locale.US, "%.4f", province.lat)
        val lonStr = String.format(Locale.US, "%.4f", province.lon)
        val wxUrl = "${WeatherEndpointConfig.PUBLIC_FORECAST_BASE}?latitude=$latStr&longitude=$lonStr&current=temperature_2m,weather_code,is_day&timezone=auto"
        val wxRaw = httpGetHttpsOnly(wxUrl, cfg.connectTimeoutMs, cfg.readTimeoutMs) ?: return null
        val wxJson = JSONObject(wxRaw)
        val curObj = wxJson.optJSONObject("current") ?: return null
        val tempC = curObj.optDouble("temperature_2m", 30.0).toFloat().coerceIn(-30.0f, 55.0f)
        val wmoCode = curObj.optInt("weather_code", 0)
        val isDaytime = curObj.optInt("is_day", 1) == 1

        // Best-effort keyless PM2.5 fetch (gracefully keeps 18.0 ug/m3 if air-quality endpoint times out)
        var pm25 = 18.0f
        try {
            val aqUrl = "${WeatherEndpointConfig.PUBLIC_AIR_QUALITY_BASE}?latitude=$latStr&longitude=$lonStr&current=pm2_5"
            val aqRaw = httpGetHttpsOnly(aqUrl, cfg.connectTimeoutMs, cfg.readTimeoutMs)
            if (aqRaw != null) {
                val aqCur = JSONObject(aqRaw).optJSONObject("current")
                if (aqCur != null && aqCur.has("pm2_5") && !aqCur.isNull("pm2_5")) {
                    pm25 = aqCur.optDouble("pm2_5", 18.0).toFloat().coerceIn(0.0f, 500.0f)
                }
            }
        } catch (_: Throwable) {
        }

        val condition = mapWmoAndPm25ToCondition(wmoCode, pm25)
        return WeatherSnapshot(
            condition = condition,
            tempC = tempC,
            pm25Ugm3 = pm25,
            aqiLevel = computeAqiLevel(pm25),
            isDaytime = isDaytime,
            sourceMode = WeatherSourceMode.LIVE_API,
            fxIntensity = intensity,
            stormFlashEnabled = stormFlash,
            provinceCode = province.code,
            updatedAtEpochMs = nowMs
        )
    }

    private fun mapWmoAndPm25ToCondition(wmoCode: Int, pm25Ugm3: Float): WeatherCondition {
        return when {
            wmoCode >= 95 -> WeatherCondition.STORM
            wmoCode in 51..67 || wmoCode in 80..82 -> WeatherCondition.RAIN
            pm25Ugm3 >= 37.6f -> WeatherCondition.HAZE_PM25
            wmoCode in 45..48 -> WeatherCondition.HAZE_PM25
            wmoCode in 1..3 -> WeatherCondition.CLOUDY
            else -> WeatherCondition.CLEAR
        }
    }

    fun computeAqiLevel(pm25Ugm3: Float): Int = when {
        pm25Ugm3 <= 25.0f -> 0
        pm25Ugm3 <= 37.5f -> 1
        pm25Ugm3 <= 50.0f -> 2
        pm25Ugm3 <= 75.0f -> 3
        else -> 4
    }

    private fun httpGetHttpsOnly(rawUrl: String, connectMs: Int, readMs: Int): String? {
        if (!PatchSecurityValidator.isValidHttpsUrl(rawUrl)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectMs.coerceIn(2_000, 12_000)
                readTimeout = readMs.coerceIn(2_000, 12_000)
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "NIRA-LiveWallpaper/3.4.1")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) return null
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader: BufferedReader ->
                val buf = CharArray(1024)
                while (sb.length < MAX_RESPONSE_CHARS) {
                    val read = reader.read(buf)
                    if (read <= 0) break
                    val allowed = (MAX_RESPONSE_CHARS - sb.length).coerceAtMost(read)
                    sb.append(buf, 0, allowed)
                }
            }
            sb.toString().takeIf { text: String -> text.isNotBlank() }
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) { }
        }
    }
}
// EOF_VERIFIED: LiveWeatherDataSource.kt
