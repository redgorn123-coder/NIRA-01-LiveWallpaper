package com.nira.livewallpaper.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import com.nira.livewallpaper.WallpaperPrefs

/**
 * Queue 9B-1 (V3.7.2 / VC 38) Zero-Permission Haptic Micro-Feedback Helper.
 *
 * - Strictly uses View.performHapticFeedback(CLOCK_TICK / GESTURE_END) — requires ZERO VIBRATE permission
 *   in AndroidManifest.xml and honors Android system haptic settings automatically.
 * - Master toggle stored in Local-Only prefs (WallpaperPrefs.KEY_HAPTIC_FEEDBACK_ENABLED, default ON).
 */
object NiraHapticHelper {

    fun triggerClockTick(targetView: View?) {
        val host = targetView ?: return
        val ctx = host.context ?: return
        if (!WallpaperPrefs.isHapticFeedbackEnabled(ctx)) return
        try {
            host.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } catch (_: Throwable) {
        }
    }

    fun triggerGestureEnd(targetView: View?) {
        val host = targetView ?: return
        val ctx = host.context ?: return
        if (!WallpaperPrefs.isHapticFeedbackEnabled(ctx)) return
        try {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_END
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            host.performHapticFeedback(constant)
        } catch (_: Throwable) {
        }
    }
}
// EOF_VERIFIED: NiraHapticHelper.kt
