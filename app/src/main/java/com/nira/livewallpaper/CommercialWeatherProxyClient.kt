package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Commercial Weather Proxy Adapter (V3.5.6 / VC 27 — Zero-GPS, Zero Embedded API Keys).
 * - Pure `HttpURLConnection`, HTTPS-only (`8_000 ms` connect/read timeout, no redirects).
 * - Commercial License Guard: strictly rejects `open-meteo.com` endpoints and never falls back
 *   to non-commercial free weather APIs. When no Cloudflare Worker Proxy URL is configured,
 *   returns a graceful `UNCONFIGURED_PROXY` outcome while preserving local offline/simulation cache.
 * - Parses unified NIRA Worker JSON responses as well as WeatherAPI.com / OpenWeather payloads
 *   and extracts required provider attribution metadata for display in Weather Settings.
 * - Strictly invoked ONLY from `MainActivity` background threads or `WeatherSyncWorker` (WorkManager);
 *   NEVER invoked from `NiraWallpaperService` (wallpaper engine remains 100% offline!).
 */
object CommercialWeatherProxyClient : WeatherDataSource {
    const val DEFAULT_TIMEOUT_MS = 8_000
    const val MANUAL_REFRESH_COOLDOWN_MS = 5L * 60L * 1000L
    private const val MAX_RESPONSE_CHARS = 32_768

    const val STATUS_OK = "OK"
    const val STATUS_UNCONFIGURED_PROXY = "UNCONFIGURED_PROXY"
    const val STATUS_INVALID_PROXY = "INVALID_PROXY"
    const val STATUS_OFFLINE_CACHE = "OFFLINE_CACHE"
    const val STATUS_STALE_FALLBACK = "STALE_FALLBACK"

    const val PROVIDER_WEATHERAPI = "weatherapi"
    const val PROVIDER_OPENWEATHER = "openweather"
    const val DEFAULT_ATTR_WEATHERAPI = "Powered by WeatherAPI.com"
    const val DEFAULT_ATTR_WEATHERAPI_URL = "https://www.weatherapi.com/"
    const val DEFAULT_ATTR_OPENWEATHER = "Weather data by OpenWeather"
    const val DEFAULT_ATTR_OPENWEATHER_URL = "https://openweathermap.org/"

    override val sourceId: String = "nira_commercial_weather_proxy_v356"
    override val mode: WeatherSourceMode = WeatherSourceMode.LIVE_API

    data class ParsedProxyPayload(
        val snapshot: WeatherSnapshot,
        val providerName: String,
        val attributionLabel: String,
        val attributionUrl: String,
        val cacheTtlSec: Int
    )

    data class CommercialSyncOutcome(
        val success: Boolean,
        val snapshot: WeatherSnapshot,
        val statusCode: String,
        val attributionLabel: String,
        val messageEn: String,
        val messageTh: String
    ) {
        fun localizedMessage(preferThai: Boolean): String = if (preferThai) messageTh else messageEn
    }

    fun registerWithRegistry() {
        WeatherDataSourceRegistry.registerLiveDataSource(this)
    }

    /**
     * Enforces HTTPS-only Commercial Worker Proxy URLs and explicitly blocks non-commercial
     * Open-Meteo endpoints per Commercial License Guard.
     */
    fun isValidCommercialProxyUrl(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (!PatchSecurityValidator.isValidHttpsUrl(clean)) return false
        return try {
            val host = URI(clean).host?.trim()?.lowercase(Locale.US).orEmpty()
            if (host.isEmpty()) return false
            if (host == "open-meteo.com" || host.endsWith(".open-meteo.com")) return false
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun remainingManualCooldownSec(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        val last = WallpaperPrefs.getWeatherLastManualRefreshMs(context)
        if (last <= 0L) return 0L
        val elapsed = (nowMs - last).coerceAtLeast(0L)
        if (elapsed >= MANUAL_REFRESH_COOLDOWN_MS) return 0L
        return ((MANUAL_REFRESH_COOLDOWN_MS - elapsed + 999L) / 1000L).coerceAtLeast(1L)
    }

    override fun fetchSnapshot(context: Context, province: ProvinceLocation): WeatherSnapshot {
        val city = GlobalCityRegistry.findByCode(province.code)
        return syncCityNow(context, city, recordManualStamp = false).snapshot
    }

    fun syncCurrentCityNow(
        context: Context,
        recordManualStamp: Boolean = false
    ): CommercialSyncOutcome {
        val appCtx = context.applicationContext
        val cityCode = WallpaperPrefs.getWeatherProvinceCode(appCtx)
        val city = GlobalCityRegistry.findByCode(cityCode)
        return syncCityNow(appCtx, city, recordManualStamp = recordManualStamp)
    }

    fun syncCityNow(
        context: Context,
        city: GlobalCity,
        recordManualStamp: Boolean = false
    ): CommercialSyncOutcome {
        val appCtx = context.applicationContext
        registerWithRegistry()
        val nowMs = System.currentTimeMillis()
        val cached = WeatherStateStore.getCachedSnapshot(appCtx)
        val proxyUrl = WallpaperPrefs.getWeatherCustomProxyUrl(appCtx).trim()
        val preferredIntensity = if (cached.fxIntensity == WeatherFxIntensity.OFF) {
            WeatherFxIntensity.SUBTLE
        } else {
            cached.fxIntensity
        }
        val stormFlash = WallpaperPrefs.isWeatherStormFlashEnabled(appCtx)

        if (proxyUrl.isEmpty()) {
            return buildUnconfiguredOutcome(appCtx, cached, city)
        }
        if (!isValidCommercialProxyUrl(proxyUrl)) {
            WallpaperPrefs.setWeatherLastSyncStatus(appCtx, STATUS_INVALID_PROXY)
            return CommercialSyncOutcome(
                success = false,
                snapshot = cached.copy(sourceMode = WeatherSourceMode.OFFLINE_CACHE),
                statusCode = STATUS_INVALID_PROXY,
                attributionLabel = WallpaperPrefs.getWeatherProviderAttribution(appCtx),
                messageEn = "Commercial Weather Proxy URL must be a valid HTTPS Worker URL (Open-Meteo free tier is disabled). Using offline cache.",
                messageTh = "URL ของ Weather Proxy ต้องเป็นลิงก์ HTTPS ของ Worker ที่ถูกต้อง (ไม่ใช้ Open-Meteo ฟรีเพื่อการค้า) — คงใช้แคชออฟไลน์"
            )
        }

        return try {
            val sep = if (proxyUrl.contains('?')) '&' else '?'
            val encodedCode = URLEncoder.encode(city.code, "UTF-8")
            val latStr = String.format(Locale.US, "%.4f", city.lat)
            val lonStr = String.format(Locale.US, "%.4f", city.lon)
            val fullUrl = "${proxyUrl}${sep}city=$encodedCode&province=$encodedCode&lat=$latStr&lon=$lonStr"
            val raw = httpGetHttpsOnly(fullUrl, DEFAULT_TIMEOUT_MS, DEFAULT_TIMEOUT_MS)
            val parsed = if (raw != null) {
                parseProxyResponseJson(
                    rawJson = raw,
                    cityCode = city.code,
                    preferredIntensity = preferredIntensity,
                    stormFlashEnabled = stormFlash,
                    nowMs = nowMs
                )
            } else {
                null
            }
            if (parsed != null) {
                val saved = WeatherStateStore.saveSnapshot(appCtx, parsed.snapshot)
                WallpaperPrefs.setWeatherLastLiveSyncMs(appCtx, nowMs)
                WallpaperPrefs.setWeatherLastSyncStatus(appCtx, STATUS_OK)
                if (parsed.attributionLabel.isNotBlank()) {
                    WallpaperPrefs.setWeatherProviderAttribution(appCtx, parsed.attributionLabel)
                }
                if (recordManualStamp) {
                    WallpaperPrefs.setWeatherLastManualRefreshMs(appCtx, nowMs)
                }
                val unitF = TemperatureUnitHelper.isFahrenheit(appCtx)
                val tempDisplay = TemperatureUnitHelper.formatTemp(saved.tempC, unitF)
                BlackboxRecorder.recordEvent(
                    context = appCtx,
                    tag = "CommercialWeather",
                    event = "COMMERCIAL_WEATHER_SYNC_OK",
                    detail = "city=${city.code} cond=${saved.condition.shortCode} temp=${saved.tempC.toInt()}C pm25=${saved.pm25Ugm3.toInt()} prov=${parsed.providerName}"
                )
                CommercialSyncOutcome(
                    success = true,
                    snapshot = saved,
                    statusCode = STATUS_OK,
                    attributionLabel = parsed.attributionLabel,
                    messageEn = "Live weather updated: ${city.nameEn} • ${saved.condition.shortCode} ($tempDisplay, PM2.5=${saved.pm25Ugm3.toInt()})",
                    messageTh = "อัปเดตสภาพอากาศสดสำเร็จ: ${city.nameTh} • ${saved.condition.labelTh} ($tempDisplay, PM2.5=${saved.pm25Ugm3.toInt()})"
                )
            } else {
                buildFallbackOutcome(appCtx, cached, city, "PARSE_OR_HTTP_ERR")
            }
        } catch (t: Throwable) {
            buildFallbackOutcome(appCtx, cached, city, t.javaClass.simpleName)
        }
    }

    /**
     * Pure-JVM graceful offline outcome when no Commercial Cloudflare Worker Proxy URL is configured.
     */
    fun buildUnconfiguredOutcomePure(cached: WeatherSnapshot, city: GlobalCity): CommercialSyncOutcome {
        return CommercialSyncOutcome(
            success = false,
            snapshot = cached.copy(sourceMode = WeatherSourceMode.OFFLINE_CACHE),
            statusCode = STATUS_UNCONFIGURED_PROXY,
            attributionLabel = "",
            messageEn = "Commercial Weather Proxy URL is not configured yet. Using offline/simulation mode for ${city.nameEn}. Configure your HTTPS Worker URL in Proxy settings.",
            messageTh = "ยังไม่ได้ตั้งค่า Commercial Weather Proxy URL — คงใช้โหมดออฟไลน์/จำลองสำหรับ ${city.nameTh} (ตั้งค่า Worker HTTPS ในปุ่ม Proxy)"
        )
    }

    private fun buildUnconfiguredOutcome(
        appCtx: Context,
        cached: WeatherSnapshot,
        city: GlobalCity
    ): CommercialSyncOutcome {
        WallpaperPrefs.setWeatherLastSyncStatus(appCtx, STATUS_UNCONFIGURED_PROXY)
        return buildUnconfiguredOutcomePure(cached, city)
    }

    private fun buildFallbackOutcome(
        appCtx: Context,
        cached: WeatherSnapshot,
        city: GlobalCity,
        reasonTag: String
    ): CommercialSyncOutcome {
        val isStale = WeatherStateStore.isLiveCacheStale(appCtx, cached)
        val fallbackStatus = if (isStale) STATUS_STALE_FALLBACK else STATUS_OFFLINE_CACHE
        WallpaperPrefs.setWeatherLastSyncStatus(appCtx, fallbackStatus)
        val safeReason = BlackboxRecorder.sanitizeZeroPii(reasonTag).take(48)
        BlackboxRecorder.recordEvent(
            context = appCtx,
            tag = "CommercialWeather",
            event = "COMMERCIAL_WEATHER_SYNC_FALLBACK",
            detail = "city=${city.code} status=$fallbackStatus err=$safeReason"
        )
        val fallbackSnap = cached.copy(sourceMode = WeatherSourceMode.OFFLINE_CACHE)
        val attr = WallpaperPrefs.getWeatherProviderAttribution(appCtx)
        return CommercialSyncOutcome(
            success = false,
            snapshot = fallbackSnap,
            statusCode = fallbackStatus,
            attributionLabel = attr,
            messageEn = if (isStale) {
                "Unable to reach Weather Proxy and cache is older than 6h — falling back to theme/battery accent."
            } else {
                "Unable to reach Weather Proxy — keeping cached weather for ${city.nameEn}."
            },
            messageTh = if (isStale) {
                "เชื่อมต่อ Weather Proxy ไม่ได้และแคชเก่าเกิน 6 ชม. — สลับสีกลับธีม/แบตอัตโนมัติ"
            } else {
                "ไม่สามารถเชื่อมต่อ Weather Proxy ได้ — คงใช้แคชออฟไลน์ล่าสุดของ ${city.nameTh}"
            }
        )
    }

    /**
     * Pure-JVM JSON parser supporting:
     * 1) Unified NIRA Cloudflare Worker contract (`condition`, `tempC`, `pm25Ugm3`, `aqiLevel`, `isDaytime`, `provider`, `attribution`)
     * 2) WeatherAPI.com payload (`current.temp_c`, `current.condition.code`, `current.is_day`, `current.air_quality.pm2_5`)
     * 3) OpenWeather payload (`main.temp`, `weather[0].id`, `sys.sunrise`/`sys.sunset`)
     */
    fun parseProxyResponseJson(
        rawJson: String,
        cityCode: String,
        preferredIntensity: WeatherFxIntensity = WeatherFxIntensity.SUBTLE,
        stormFlashEnabled: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): ParsedProxyPayload? {
        if (rawJson.isBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            val safeCityCode = cityCode.trim().ifEmpty { GlobalCityRegistry.DEFAULT_CITY_CODE }
            val cacheTtlSec = root.optInt("cacheTtlSec", 3000).coerceIn(60, 86_400)

            // 1) Unified NIRA Commercial Proxy Schema
            if (root.has("condition") && root.has("tempC")) {
                val tempC = root.optDouble("tempC", 30.0).toFloat().coerceIn(-30.0f, 55.0f)
                val pm25 = root.optDouble("pm25Ugm3", 18.0).toFloat().coerceIn(0.0f, 500.0f)
                val aqi = if (root.has("aqiLevel")) {
                    root.optInt("aqiLevel", computeAqiLevel(pm25)).coerceIn(0, 4)
                } else {
                    computeAqiLevel(pm25)
                }
                val isDay = root.optBoolean("isDaytime", true)
                val cond = WeatherCondition.fromNameSafe(root.optString("condition", "CLEAR"))
                val providerRaw = root.optString("provider", PROVIDER_WEATHERAPI).trim().lowercase(Locale.US)
                val (attrLabel, attrUrl) = resolveAttribution(
                    provider = providerRaw,
                    explicitLabel = root.optString("attribution", ""),
                    explicitUrl = root.optString("attributionUrl", "")
                )
                return ParsedProxyPayload(
                    snapshot = WeatherSnapshot(
                        condition = cond,
                        tempC = tempC,
                        pm25Ugm3 = pm25,
                        aqiLevel = aqi,
                        isDaytime = isDay,
                        sourceMode = WeatherSourceMode.LIVE_API,
                        fxIntensity = preferredIntensity,
                        stormFlashEnabled = stormFlashEnabled,
                        provinceCode = safeCityCode,
                        updatedAtEpochMs = nowMs
                    ),
                    providerName = providerRaw.ifEmpty { PROVIDER_WEATHERAPI },
                    attributionLabel = attrLabel,
                    attributionUrl = attrUrl,
                    cacheTtlSec = cacheTtlSec
                )
            }

            // 2) WeatherAPI.com structure
            val waCurrent = root.optJSONObject("current")
            if (waCurrent != null && waCurrent.has("temp_c")) {
                val tempC = waCurrent.optDouble("temp_c", 30.0).toFloat().coerceIn(-30.0f, 55.0f)
                val isDay = waCurrent.optInt("is_day", 1) == 1
                val condCode = waCurrent.optJSONObject("condition")?.optInt("code", 1000) ?: 1000
                val pm25 = waCurrent.optJSONObject("air_quality")?.optDouble("pm2_5", 18.0)?.toFloat()
                    ?.coerceIn(0.0f, 500.0f) ?: 18.0f
                val cond = mapWeatherApiCode(condCode, pm25)
                return ParsedProxyPayload(
                    snapshot = WeatherSnapshot(
                        condition = cond,
                        tempC = tempC,
                        pm25Ugm3 = pm25,
                        aqiLevel = computeAqiLevel(pm25),
                        isDaytime = isDay,
                        sourceMode = WeatherSourceMode.LIVE_API,
                        fxIntensity = preferredIntensity,
                        stormFlashEnabled = stormFlashEnabled,
                        provinceCode = safeCityCode,
                        updatedAtEpochMs = nowMs
                    ),
                    providerName = PROVIDER_WEATHERAPI,
                    attributionLabel = DEFAULT_ATTR_WEATHERAPI,
                    attributionUrl = DEFAULT_ATTR_WEATHERAPI_URL,
                    cacheTtlSec = cacheTtlSec
                )
            }

            // 3) OpenWeather structure
            val owMain = root.optJSONObject("main")
            if (owMain != null && owMain.has("temp")) {
                val rawTemp = owMain.optDouble("temp", 30.0)
                val tempC = (if (rawTemp > 150.0) rawTemp - 273.15 else rawTemp).toFloat().coerceIn(-30.0f, 55.0f)
                val owArr = root.optJSONArray("weather")
                val owId = if (owArr != null && owArr.length() > 0) {
                    owArr.optJSONObject(0)?.optInt("id", 800) ?: 800
                } else {
                    800
                }
                val pm25 = root.optDouble("pm25Ugm3", 18.0).toFloat().coerceIn(0.0f, 500.0f)
                val dt = root.optLong("dt", 0L)
                val sysObj = root.optJSONObject("sys")
                val sunrise = sysObj?.optLong("sunrise", 0L) ?: 0L
                val sunset = sysObj?.optLong("sunset", 0L) ?: 0L
                val isDay = if (dt > 0L && sunrise > 0L && sunset > sunrise) {
                    dt in sunrise..sunset
                } else {
                    true
                }
                val cond = mapOpenWeatherId(owId, pm25)
                return ParsedProxyPayload(
                    snapshot = WeatherSnapshot(
                        condition = cond,
                        tempC = tempC,
                        pm25Ugm3 = pm25,
                        aqiLevel = computeAqiLevel(pm25),
                        isDaytime = isDay,
                        sourceMode = WeatherSourceMode.LIVE_API,
                        fxIntensity = preferredIntensity,
                        stormFlashEnabled = stormFlashEnabled,
                        provinceCode = safeCityCode,
                        updatedAtEpochMs = nowMs
                    ),
                    providerName = PROVIDER_OPENWEATHER,
                    attributionLabel = DEFAULT_ATTR_OPENWEATHER,
                    attributionUrl = DEFAULT_ATTR_OPENWEATHER_URL,
                    cacheTtlSec = cacheTtlSec
                )
            }

            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveAttribution(
        provider: String,
        explicitLabel: String,
        explicitUrl: String
    ): Pair<String, String> {
        val cleanLabel = explicitLabel.trim()
        val cleanUrl = explicitUrl.trim().takeIf { PatchSecurityValidator.isValidHttpsUrl(it) }.orEmpty()
        return when {
            provider.contains("openweather") -> {
                (cleanLabel.ifEmpty { DEFAULT_ATTR_OPENWEATHER }) to (cleanUrl.ifEmpty { DEFAULT_ATTR_OPENWEATHER_URL })
            }
            else -> {
                (cleanLabel.ifEmpty { DEFAULT_ATTR_WEATHERAPI }) to (cleanUrl.ifEmpty { DEFAULT_ATTR_WEATHERAPI_URL })
            }
        }
    }

    private fun mapWeatherApiCode(code: Int, pm25Ugm3: Float): WeatherCondition {
        return when {
            code in setOf(1087, 1273, 1276, 1279, 1282) -> WeatherCondition.STORM
            code in 1150..1264 || code == 1063 -> WeatherCondition.RAIN
            pm25Ugm3 >= 37.6f -> WeatherCondition.HAZE_PM25
            code in setOf(1030, 1135, 1147) -> WeatherCondition.HAZE_PM25
            code in setOf(1003, 1006, 1009) -> WeatherCondition.CLOUDY
            else -> WeatherCondition.CLEAR
        }
    }

    private fun mapOpenWeatherId(id: Int, pm25Ugm3: Float): WeatherCondition {
        return when {
            id in 200..299 -> WeatherCondition.STORM
            id in 300..599 -> WeatherCondition.RAIN
            pm25Ugm3 >= 37.6f -> WeatherCondition.HAZE_PM25
            id in 700..799 -> WeatherCondition.HAZE_PM25
            id in 801..804 -> WeatherCondition.CLOUDY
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
        if (!isValidCommercialProxyUrl(rawUrl)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectMs.coerceIn(2_000, 12_000)
                readTimeout = readMs.coerceIn(2_000, 12_000)
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "NIRA-LiveWallpaper/3.5.6")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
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
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
// EOF_VERIFIED: CommercialWeatherProxyClient.kt
