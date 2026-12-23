package com.nira.livewallpaper

import android.app.Application
import android.content.ComponentCallbacks2

/**
 * Lightweight Application class for Process-Level Memory Pressure Containment (V3.3.3 / VC 17).
 * - Strictly uses Exact Match on genuinely critical trim levels ONLY:
 *   TRIM_MEMORY_RUNNING_CRITICAL (15) or TRIM_MEMORY_COMPLETE (80).
 * - NEVER uses `>= TRIM_MEMORY_RUNNING_LOW` (which falsely caught TRIM_MEMORY_UI_HIDDEN = 20
 *   and TRIM_MEMORY_BACKGROUND = 40 when switching apps or opening SAF!).
 * - Double-checks ActivityManager.MemoryInfo inside MediaCodecLeaseGuard before tripping RamDowngrade.
 */
class NiraApplication : Application() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val isCriticalMem = (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        if (isCriticalMem) {
            CharacterBitmapLoader.clearBitmapCache()
            MediaCodecLeaseGuard.onCriticalTrimMemory(applicationContext, level)
        } else if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            // Normal UI hide / background transition: never trip RamDowngrade; check TTL recovery instead.
            MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = false)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        CharacterBitmapLoader.clearBitmapCache()
        MediaCodecLeaseGuard.onCriticalTrimMemory(
            applicationContext,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        )
    }
}
// EOF_VERIFIED: NiraApplication.kt
