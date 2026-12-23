package com.nira.livewallpaper

import android.content.Context

/**
 * Pluggable Weather Data Source Interface (V3.4.0 / VC 18).
 * - V3.4.0 ships In-App Simulation (5 presets) & Offline Atomic Cache (100% offline, Zero-GPS).
 * - V3.4.1 plugs in LiveWeatherDataSource (Zero-GPS HTTPS-Only + Custom TMD/Air4Thai Proxy) via registerLiveDataSource().
 */
interface WeatherDataSource {
    val sourceId: String
    val mode: WeatherSourceMode
    fun fetchSnapshot(context: Context, province: ProvinceLocation): WeatherSnapshot
}

object SimulatedWeatherDataSource : WeatherDataSource {
    const val PRESET_SUN = "sim_sun"
    const val PRESET_RAIN = "sim_rain"
    const val PRESET_STORM = "sim_storm"
    const val PRESET_PM25 = "sim_pm25"
    const val PRESET_NORMAL_OFF = "sim_normal_off"

    override val sourceId: String = "nira_in_app_simulation_v340"
    override val mode: WeatherSourceMode = WeatherSourceMode.SIMULATION

    override fun fetchSnapshot(context: Context, province: ProvinceLocation): WeatherSnapshot {
        return WeatherStateStore.getCachedSnapshot(context)
    }

    fun buildPresetSnapshot(
        presetKey: String,
        provinceCode: String,
        preferredIntensity: WeatherFxIntensity,
        stormFlashEnabled: Boolean
    ): WeatherSnapshot {
        val now = System.currentTimeMillis()
        val activeIntensity = if (preferredIntensity == WeatherFxIntensity.OFF) {
            WeatherFxIntensity.SUBTLE
        } else {
            preferredIntensity
        }
        return when (presetKey) {
            PRESET_SUN -> WeatherSnapshot(
                condition = WeatherCondition.CLEAR,
                tempC = 35.0f,
                pm25Ugm3 = 12.0f,
                aqiLevel = 0,
                isDaytime = true,
                sourceMode = WeatherSourceMode.SIMULATION,
                fxIntensity = activeIntensity,
                stormFlashEnabled = stormFlashEnabled,
                provinceCode = provinceCode,
                updatedAtEpochMs = now
            )
            PRESET_RAIN -> WeatherSnapshot(
                condition = WeatherCondition.RAIN,
                tempC = 26.0f,
                pm25Ugm3 = 15.0f,
                aqiLevel = 0,
                isDaytime = true,
                sourceMode = WeatherSourceMode.SIMULATION,
                fxIntensity = activeIntensity,
                stormFlashEnabled = stormFlashEnabled,
                provinceCode = provinceCode,
                updatedAtEpochMs = now
            )
            PRESET_STORM -> WeatherSnapshot(
                condition = WeatherCondition.STORM,
                tempC = 24.0f,
                pm25Ugm3 = 10.0f,
                aqiLevel = 0,
                isDaytime = false,
                sourceMode = WeatherSourceMode.SIMULATION,
                fxIntensity = activeIntensity,
                stormFlashEnabled = stormFlashEnabled,
                provinceCode = provinceCode,
                updatedAtEpochMs = now
            )
            PRESET_PM25 -> WeatherSnapshot(
                condition = WeatherCondition.HAZE_PM25,
                tempC = 33.0f,
                pm25Ugm3 = 95.0f,
                aqiLevel = 3,
                isDaytime = true,
                sourceMode = WeatherSourceMode.SIMULATION,
                fxIntensity = activeIntensity,
                stormFlashEnabled = stormFlashEnabled,
                provinceCode = provinceCode,
                updatedAtEpochMs = now
            )
            else -> WeatherSnapshot(
                condition = WeatherCondition.CLEAR,
                tempC = 30.0f,
                pm25Ugm3 = 18.0f,
                aqiLevel = 0,
                isDaytime = true,
                sourceMode = WeatherSourceMode.OFFLINE_CACHE,
                fxIntensity = WeatherFxIntensity.OFF,
                stormFlashEnabled = stormFlashEnabled,
                provinceCode = provinceCode,
                updatedAtEpochMs = now
            )
        }
    }
}

object OfflineCacheWeatherDataSource : WeatherDataSource {
    override val sourceId: String = "nira_offline_atomic_cache"
    override val mode: WeatherSourceMode = WeatherSourceMode.OFFLINE_CACHE

    override fun fetchSnapshot(context: Context, province: ProvinceLocation): WeatherSnapshot {
        return WeatherStateStore.getCachedSnapshot(context)
    }
}

object WeatherDataSourceRegistry {
    @Volatile
    private var liveProvider: WeatherDataSource? = null

    fun registerLiveDataSource(provider: WeatherDataSource?) {
        liveProvider = provider
    }

    fun getActiveDataSource(preferLive: Boolean = false): WeatherDataSource {
        val provider = liveProvider
        if (preferLive && provider != null) {
            return provider
        }
        return OfflineCacheWeatherDataSource
    }
}
// EOF_VERIFIED: WeatherDataSource.kt
