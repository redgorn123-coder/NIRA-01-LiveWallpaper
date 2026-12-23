package com.nira.livewallpaper

import android.content.Context
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure-Additive Temperature Unit Helper (V3.5.6 / VC 27 — °C / °F).
 * - All persisted `WeatherSnapshot.tempC` values remain canonical Celsius for backward compatibility.
 * - UI, Smart Dock widgets (`4x1`, `2x2`, `4x2`), and Live Wallpaper Depth Clock format via this helper.
 * - Preference key `WallpaperPrefs.KEY_WEATHER_TEMP_UNIT` is strictly Local-Only (never synced to Firestore).
 */
object TemperatureUnitHelper {
    const val UNIT_CELSIUS = "C"
    const val UNIT_FAHRENHEIT = "F"

    fun normalizeUnit(raw: String?): String {
        val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return when (clean) {
            UNIT_FAHRENHEIT, "°F", "FAHRENHEIT" -> UNIT_FAHRENHEIT
            else -> UNIT_CELSIUS
        }
    }

    fun cToF(tempC: Float): Float = (tempC * 9.0f / 5.0f) + 32.0f

    fun fToC(tempF: Float): Float = (tempF - 32.0f) * 5.0f / 9.0f

    fun getSelectedUnit(context: Context): String {
        return try {
            normalizeUnit(WallpaperPrefs.getWeatherTempUnit(context))
        } catch (_: Throwable) {
            UNIT_CELSIUS
        }
    }

    fun isFahrenheit(context: Context): Boolean = getSelectedUnit(context) == UNIT_FAHRENHEIT

    fun setSelectedUnit(context: Context, unit: String): String {
        val safe = normalizeUnit(unit)
        WallpaperPrefs.setWeatherTempUnit(context, safe)
        return safe
    }

    fun formatTemp(tempC: Float, useFahrenheit: Boolean): String {
        val value = if (useFahrenheit) cToF(tempC).roundToInt() else tempC.roundToInt()
        val symbol = if (useFahrenheit) "°F" else "°C"
        return "$value$symbol"
    }

    fun formatTemp(context: Context, tempC: Float): String {
        return formatTemp(tempC, isFahrenheit(context))
    }

    /**
     * Compact ASCII-friendly temperature label (`30C` / `86F`) suited for Smart Dock bitmaps
     * and Layer 1.5 Depth Clock telemetry strips.
     */
    fun formatCompactTemp(tempC: Float, useFahrenheit: Boolean): String {
        val value = if (useFahrenheit) cToF(tempC).roundToInt() else tempC.roundToInt()
        val symbol = if (useFahrenheit) "F" else "C"
        return "$value$symbol"
    }

    fun formatCompactTemp(context: Context, tempC: Float): String {
        return formatCompactTemp(tempC, isFahrenheit(context))
    }
}
// EOF_VERIFIED: TemperatureUnitHelper.kt
