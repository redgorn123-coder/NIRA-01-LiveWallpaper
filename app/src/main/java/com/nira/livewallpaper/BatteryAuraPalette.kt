package com.nira.livewallpaper

import android.graphics.Color
import kotlin.math.roundToInt

/**
 * Palette "nira_battery_cyan" — Piecewise Linear RGB Interpolation (0%..100%)
 * 0% - 20%   : Ruby Red (0.95, 0.14, 0.18) -> Amber Orange (1.00, 0.45, 0.08)
 * 20% - 45%  : Amber Orange (1.00, 0.45, 0.08) -> Warm Gold (1.00, 0.78, 0.16)
 * 45% - 65%  : Warm Gold (1.00, 0.78, 0.16) -> Lime-Emerald (0.22, 0.88, 0.42) -> Emerald (0.06, 0.88, 0.48)
 * 65% - 85%  : Emerald Green (0.06, 0.88, 0.48) -> Bright Neon Green (0.05, 0.96, 0.68) [72% vivid Emerald]
 * 85% - 100% : Bright Neon Green (0.05, 0.96, 0.68) -> Full-Power Cyber Cyan (0.00, 0.90, 1.00)
 */
object BatteryAuraPalette {
    const val PALETTE_ID = "nira_battery_cyan"

    private data class ColorStop(val pct: Float, val r: Float, val g: Float, val b: Float)

    private val STOPS = arrayOf(
        ColorStop(0f, 0.95f, 0.14f, 0.18f),
        ColorStop(20f, 1.00f, 0.45f, 0.08f),
        ColorStop(45f, 1.00f, 0.78f, 0.16f),
        ColorStop(60f, 0.22f, 0.88f, 0.42f),
        ColorStop(65f, 0.06f, 0.88f, 0.48f),
        ColorStop(85f, 0.05f, 0.96f, 0.68f),
        ColorStop(100f, 0.00f, 0.90f, 1.00f)
    )

    fun evaluateRgb(percent: Int, outRgb: FloatArray) {
        val p = percent.coerceIn(0, 100).toFloat()
        for (i in 0 until STOPS.size - 1) {
            val s0 = STOPS[i]
            val s1 = STOPS[i + 1]
            if (p <= s1.pct || i == STOPS.size - 2) {
                val span = (s1.pct - s0.pct).coerceAtLeast(0.0001f)
                val t = ((p - s0.pct) / span).coerceIn(0f, 1f)
                outRgb[0] = s0.r + (s1.r - s0.r) * t
                outRgb[1] = s0.g + (s1.g - s0.g) * t
                outRgb[2] = s0.b + (s1.b - s0.b) * t
                return
            }
        }
        outRgb[0] = 0.00f
        outRgb[1] = 0.90f
        outRgb[2] = 1.00f
    }

    fun evaluateArgb(percent: Int, alpha: Int = 255): Int {
        val rgb = FloatArray(3)
        evaluateRgb(percent, rgb)
        return toArgb(rgb[0], rgb[1], rgb[2], alpha)
    }

    fun toArgb(r: Float, g: Float, b: Float, alpha: Int = 255): Int {
        val a = alpha.coerceIn(0, 255)
        val ri = (r.coerceIn(0f, 1f) * 255f).roundToInt()
        val gi = (g.coerceIn(0f, 1f) * 255f).roundToInt()
        val bi = (b.coerceIn(0f, 1f) * 255f).roundToInt()
        return Color.argb(a, ri, gi, bi)
    }

    fun zoneLabel(percent: Int): String {
        val p = percent.coerceIn(0, 100)
        return when {
            p <= 20 -> "RUBY ALERT"
            p < 45 -> "AMBER GOLD"
            p < 65 -> "LIME EMERALD"
            p < 85 -> "EMERALD GREEN"
            else -> "CYAN FULL POWER"
        }
    }

    fun isLowBattery(percent: Int): Boolean = percent.coerceIn(0, 100) <= 20

    @Volatile
    var activeBatteryPaletteId: String = com.nira.livewallpaper.theme.ColorMoodCatalog.BATTERY_PALETTE_CLASSIC_CYBER_CYAN

    fun setActivePaletteId(paletteId: String?) {
        activeBatteryPaletteId = com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeBatteryPaletteId(paletteId)
    }

    /**
     * V3.3.0 -> V3.7.2 Battery Color Drive Resolver (shared identically by Wallpaper, Smart Dock 3 Forms & Icon Pack):
     * Supports 3 palettes: CLASSIC_CYBER_CYAN, STEALTH_MONOCHROME (crimson only <20%), and NEON_PLASMA.
     */
    fun resolveEffectiveRgb(
        colorDriveMode: String,
        percent: Int,
        isCharging: Boolean,
        themeAccentArgb: Int,
        outRgb: FloatArray,
        paletteId: String = activeBatteryPaletteId
    ) {
        if (colorDriveMode.equals(WallpaperPrefs.COLOR_DRIVE_THEME, ignoreCase = true) && !isCharging) {
            outRgb[0] = Color.red(themeAccentArgb) / 255f
            outRgb[1] = Color.green(themeAccentArgb) / 255f
            outRgb[2] = Color.blue(themeAccentArgb) / 255f
            return
        }
        com.nira.livewallpaper.theme.ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(
            paletteId = paletteId,
            percent = percent,
            isCharging = isCharging,
            outRgb = outRgb
        )
    }

    fun resolveEffectiveArgb(
        colorDriveMode: String,
        percent: Int,
        isCharging: Boolean,
        themeAccentArgb: Int,
        paletteId: String = activeBatteryPaletteId
    ): Int {
        val rgb = FloatArray(3)
        resolveEffectiveRgb(colorDriveMode, percent, isCharging, themeAccentArgb, rgb, paletteId)
        return toArgb(rgb[0], rgb[1], rgb[2], 255)
    }
}
// EOF_VERIFIED: BatteryAuraPalette.kt
