package com.nira.livewallpaper

import android.content.Context
import java.util.Calendar
import java.util.Locale

/**
 * Event-Driven Auto Day/Night AMOLED Mode Scheduler (V3.4.0 / VC 18).
 * - Strictly 0% Background Wakeups: NEVER uses AlarmManager or WorkManager while screen is off.
 * - Evaluates ONLY on natural lifecycle events (onVisibilityChanged(true), UI click, Quick Tile click,
 *   and 60s active-screen throttle inside ModularStageRenderer).
 * - When active: pulls background down toward true-black #000000 (65-80% dimmer, default 72%),
 *   dims aura intensity by 40% (auraScale = 0.60f), and caps LTPO FPS <= 30fps.
 */
object NightModeScheduler {
    const val DEFAULT_START_MINUTE = 22 * 60 // 22:00
    const val DEFAULT_END_MINUTE = 6 * 60    // 06:00
    const val DEFAULT_NIGHT_DIM_STRENGTH = 0.72f
    const val NIGHT_AURA_SCALE = 0.60f       // 40% aura reduction for eye comfort & OLED savings
    const val NIGHT_MAX_FPS_CAP = 30

    data class NightEvalState(
        val isNightActive: Boolean,
        val isManualOverride: Boolean,
        val isAutoScheduleEnabled: Boolean,
        val dimFactor: Float,
        val auraScale: Float,
        val maxFpsCap: Int,
        val scheduleLabel: String,
        val statusBadge: String
    )

    fun evaluateNightState(context: Context, nowMillis: Long = System.currentTimeMillis()): NightEvalState {
        val autoEnabled = WallpaperPrefs.isAutoNightAmoledEnabled(context)
        val manualOverride = WallpaperPrefs.isNightAmoledManualOverride(context)
        val startMin = WallpaperPrefs.getNightStartMinute(context)
        val endMin = WallpaperPrefs.getNightEndMinute(context)
        val dimStrength = WallpaperPrefs.getNightDimStrength(context).coerceIn(0.65f, 0.80f)
        val schedLabel = "${formatMinuteOfDay(startMin)}-${formatMinuteOfDay(endMin)}"

        val inScheduledWindow = if (autoEnabled) {
            val cal = Calendar.getInstance()
            cal.timeInMillis = nowMillis
            val curMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            isWithinNightWindow(curMin, startMin, endMin)
        } else {
            false
        }

        val active = manualOverride || inScheduledWindow
        val badge = when {
            manualOverride -> "ON(Manual)"
            inScheduledWindow -> "ON(Auto $schedLabel)"
            autoEnabled -> "OFF(Auto $schedLabel)"
            else -> "OFF"
        }
        return NightEvalState(
            isNightActive = active,
            isManualOverride = manualOverride,
            isAutoScheduleEnabled = autoEnabled,
            dimFactor = if (active) dimStrength else 0.0f,
            auraScale = if (active) NIGHT_AURA_SCALE else 1.0f,
            maxFpsCap = if (active) NIGHT_MAX_FPS_CAP else 120,
            scheduleLabel = schedLabel,
            statusBadge = badge
        )
    }

    fun isWithinNightWindow(currentMinuteOfDay: Int, startMinute: Int, endMinute: Int): Boolean {
        val cur = currentMinuteOfDay.coerceIn(0, 1439)
        val start = startMinute.coerceIn(0, 1439)
        val end = endMinute.coerceIn(0, 1439)
        if (start == end) return false
        return if (start > end) {
            // Overnight span e.g. 22:00 (1320) -> 06:00 (360)
            cur >= start || cur < end
        } else {
            // Same-day span
            cur in start until end
        }
    }

    fun toggleManualOverride(context: Context): Boolean {
        val next = !WallpaperPrefs.isNightAmoledManualOverride(context)
        WallpaperPrefs.setNightAmoledManualOverride(context, next)
        return next
    }

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val clamped = minuteOfDay.coerceIn(0, 1439)
        val h = clamped / 60
        val m = clamped % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }
}
// EOF_VERIFIED: NightModeScheduler.kt
