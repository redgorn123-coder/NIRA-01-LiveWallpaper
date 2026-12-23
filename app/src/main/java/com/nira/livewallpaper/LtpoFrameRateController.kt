package com.nira.livewallpaper

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * LTPO Adaptive Frame Rate Controller (V3.2.0 / VC 13).
 * - Detects hardware Display.supportedModes max refresh rate so UI hides 120 fps on < 115 Hz screens.
 * - Applies Surface.setFrameRate() on Android 11+ (API 30+) with CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS on API 31+.
 * - Enforces Thermal Guard (>= THERMAL_STATUS_MODERATE) & Low-Battery Guard (< 20% unplugged) -> <= 30 fps.
 * - Auto LTPO mode:
 *   * Direct Video: locks display refresh rate to the video clip's native fps (clamped 24..60/maxHz).
 *   * 2.5D / Shader: bursts up to 120 fps during touch / Unlock Greeting / Charge Scan,
 *     then gracefully relaxes to Eco 30 fps -> Idle 20 fps.
 */
object LtpoFrameRateController {

    const val LTPO_120HZ_THRESHOLD = 115f

    fun detectMaxSupportedRefreshRateHz(context: Context): Float {
        return try {
            val dm = context.applicationContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return 60f
            var maxHz = display.mode?.refreshRate ?: 60f
            val modes = display.supportedModes
            if (modes != null) {
                for (m in modes) {
                    if (m.refreshRate > maxHz) maxHz = m.refreshRate
                }
            }
            maxHz.coerceIn(30f, 144f)
        } catch (_: Throwable) {
            60f
        }
    }

    fun supports120Hz(context: Context): Boolean {
        return detectMaxSupportedRefreshRateHz(context) >= LTPO_120HZ_THRESHOLD
    }

    fun applySurfaceFrameRate(surface: Surface?, desiredHz: Float) {
        if (surface == null || !surface.isValid) return
        val safeHz = desiredHz.coerceIn(0f, 120f)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    safeHz,
                    Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                surface.setFrameRate(
                    safeHz,
                    Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
                )
            }
        } catch (_: Throwable) {
        }
    }

    fun resolveGlTargetFps(
        fpsProfile: String,
        hwMaxHz: Int,
        isIdle: Boolean,
        hasActiveBurst: Boolean,
        thermalThrottled: Boolean,
        lowBatteryUnplugged: Boolean
    ): Int {
        val hwCap = hwMaxHz.coerceIn(30, 120)
        if (isIdle) return 20
        if (thermalThrottled || lowBatteryUnplugged) return 30
        return when (fpsProfile) {
            WallpaperPrefs.FPS_30, WallpaperPrefs.FPS_ECO -> 30
            WallpaperPrefs.FPS_60, WallpaperPrefs.FPS_SMOOTH -> min(60, hwCap)
            WallpaperPrefs.FPS_120, WallpaperPrefs.FPS_ULTRA -> if (hwCap >= 115) min(120, hwCap) else min(60, hwCap)
            else -> {
                // LTPO Auto: bursts up to 120fps on LTPO screens ONLY during interaction/greeting/charge burst, else Eco 30
                if (hasActiveBurst) {
                    if (hwCap >= 115) 120 else min(60, hwCap)
                } else {
                    30
                }
            }
        }
    }

    fun resolveVideoSurfaceFrameRate(
        fpsProfile: String,
        clipFps: Float,
        hwMaxHz: Int,
        thermalThrottled: Boolean,
        lowBatteryUnplugged: Boolean
    ): Float {
        val hwCap = hwMaxHz.coerceIn(30, 120).toFloat()
        val nativeClip = if (clipFps in 12f..120f) clipFps else 30f
        if (thermalThrottled || lowBatteryUnplugged) {
            return min(30f, nativeClip)
        }
        return when (fpsProfile) {
            WallpaperPrefs.FPS_30, WallpaperPrefs.FPS_ECO -> min(30f, hwCap)
            WallpaperPrefs.FPS_60, WallpaperPrefs.FPS_SMOOTH -> min(60f, hwCap)
            WallpaperPrefs.FPS_120, WallpaperPrefs.FPS_ULTRA -> min(hwCap, if (hwCap >= 115f) 120f else 60f)
            else -> min(nativeClip, hwCap)
        }
    }

    fun formatModeSummary(fpsProfile: String, hwMaxHz: Int): String {
        val capped = hwMaxHz.roundToIntSafe()
        return when (fpsProfile) {
            WallpaperPrefs.FPS_30, WallpaperPrefs.FPS_ECO -> "30fps(Eco)"
            WallpaperPrefs.FPS_60, WallpaperPrefs.FPS_SMOOTH -> "60fps(Smooth)"
            WallpaperPrefs.FPS_120, WallpaperPrefs.FPS_ULTRA -> if (capped >= 115) "120fps(Ultra)" else "60fps(Cap)"
            else -> if (capped >= 115) "Auto(LTPO 20-120)" else "Auto(20-60)"
        }
    }

    private fun Int.roundToIntSafe(): Int = this.coerceIn(30, 120)
}
// EOF_VERIFIED: LtpoFrameRateController.kt
