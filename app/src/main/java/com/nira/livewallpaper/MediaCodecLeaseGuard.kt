package com.nira.livewallpaper

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.exoplayer.ExoPlayer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Device Blast-Radius Containment & Exclusive MediaCodec Lease Guard (V3.3.3 / VC 17).
 *
 * 1. Singleton MediaCodec Lease + onLeaseReleased Handover:
 *    - Enforces at most 1 active ExoPlayer instance across MainPreview, HybridGLPreview,
 *      WallpaperService, and HybridGLService.
 *    - Always calls stop() -> clearVideoSurface() -> release() inside finally on Main Looper.
 *    - Notifies registered onLeaseReleased listeners immediately when Preview releases the codec
 *      in MainActivity.onPause(), so NiraWallpaperService reclaims playback with zero stutter.
 *    - Prevents background Preview from preempting an active WallpaperService lease.
 * 2. 2-Layer Circuit Breaker: trips after >= 2 real engine failures within 60 seconds.
 * 3. Precision RAM Pressure Guard + 30s Auto-Recovery TTL:
 *    - Exact match ONLY for TRIM_MEMORY_RUNNING_CRITICAL (15) or TRIM_MEMORY_COMPLETE (80)
 *      verified against ActivityManager.MemoryInfo (lowMemory == true || availMem < 256 MB).
 *    - NEVER trips on TRIM_MEMORY_UI_HIDDEN (20) or TRIM_MEMORY_BACKGROUND (40).
 *    - Auto-recovers after 30s when lowMemory == false, and allows instant user recovery on Hybrid GL selection.
 */
object MediaCodecLeaseGuard {
    private const val BREAKER_WINDOW_MS = 60_000L
    private const val BREAKER_MAX_FAILURES = 2
    private const val RAM_DOWNGRADE_TTL_MS = 30_000L
    private const val LOW_AVAIL_RAM_BYTES = 256L * 1024L * 1024L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val leaseLock = Any()
    private val breakerLock = Any()
    private val listenerLock = Any()

    private val leaseReleasedListeners = LinkedHashSet<(String, String) -> Unit>()

    @Volatile
    private var activeOwnerTag: String? = null

    @Volatile
    private var activePlayer: ExoPlayer? = null

    @Volatile
    private var mainActivityForeground: Boolean = false

    private val failureTimestampsMs = ArrayDeque<Long>()

    @Volatile
    private var circuitTripped: Boolean = false

    @Volatile
    private var circuitTripReason: String = ""

    @Volatile
    private var thermalSevereDowngrade: Boolean = false

    @Volatile
    private var memoryPressureDowngrade: Boolean = false

    @Volatile
    private var memoryPressureTriggeredUptimeMs: Long = 0L

    @Volatile
    private var lastAppContext: Context? = null

    fun setMainActivityForeground(inForeground: Boolean) {
        mainActivityForeground = inForeground
    }

    fun isMainActivityForeground(): Boolean = mainActivityForeground

    fun registerOnLeaseReleasedListener(listener: (releasedOwner: String, reason: String) -> Unit) {
        synchronized(listenerLock) {
            leaseReleasedListeners.add(listener)
        }
    }

    fun unregisterOnLeaseReleasedListener(listener: (releasedOwner: String, reason: String) -> Unit) {
        synchronized(listenerLock) {
            leaseReleasedListeners.remove(listener)
        }
    }

    fun isPreviewOwnerTag(tag: String?): Boolean {
        return tag == "MainPreview" || tag == "HybridGLPreview"
    }

    fun isServiceOwnerTag(tag: String?): Boolean {
        return tag == "WallpaperService" || tag == "HybridGLService"
    }

    /**
     * Acquires the single process-wide ExoPlayer lease on Main Looper.
     * - WallpaperService/HybridGLService can ALWAYS preempt a stale Preview lease when MainActivity is not foreground.
     * - A background Preview will NEVER preempt an active WallpaperService lease.
     */
    fun acquirePlayerOnMain(ownerTag: String, createPlayer: () -> ExoPlayer): ExoPlayer? {
        var created: ExoPlayer? = null
        runOnMainSync {
            var releasedOwner: String? = null
            synchronized(leaseLock) {
                if (isPreviewOwnerTag(ownerTag) && !mainActivityForeground && isServiceOwnerTag(activeOwnerTag)) {
                    return@runOnMainSync
                }
                if (activePlayer != null) {
                    releasedOwner = releaseActiveLocked("PREEMPTED_BY_$ownerTag")
                }
                created = createPlayer()
                activePlayer = created
                activeOwnerTag = ownerTag
            }
            if (releasedOwner != null && releasedOwner != ownerTag) {
                dispatchLeaseReleased(releasedOwner!!, "PREEMPTED_BY_$ownerTag")
            }
        }
        return created
    }

    /**
     * Releases the active ExoPlayer if owned by `ownerTag` (or unconditionally if ownerTag == null).
     * Strictly executes stop() -> clearVideoSurface() -> release() in a finally block on Main Looper.
     */
    fun releasePlayer(ownerTag: String?, reason: String = "NORMAL_RELEASE") {
        runOnMainSync {
            var releasedOwner: String? = null
            synchronized(leaseLock) {
                if (ownerTag == null || activeOwnerTag == ownerTag) {
                    releasedOwner = releaseActiveLocked(reason)
                }
            }
            if (releasedOwner != null) {
                dispatchLeaseReleased(releasedOwner!!, reason)
            }
        }
    }

    /**
     * Called immediately in MainActivity.onPause() so Preview releases MediaCodec BEFORE
     * NiraWallpaperService.onVisibilityChanged(true) resumes Home Screen playback.
     */
    fun releasePreviewLeases(reason: String = "MAIN_ACTIVITY_PAUSE") {
        runOnMainSync {
            var releasedOwner: String? = null
            synchronized(leaseLock) {
                if (isPreviewOwnerTag(activeOwnerTag)) {
                    releasedOwner = releaseActiveLocked(reason)
                }
            }
            if (releasedOwner != null) {
                dispatchLeaseReleased(releasedOwner!!, reason)
            }
        }
    }

    fun getActiveOwner(): String = activeOwnerTag ?: "NONE"

    fun recordEngineFailure(context: Context, layerTag: String, reason: String): Boolean {
        lastAppContext = context.applicationContext
        val now = System.currentTimeMillis()
        var trippedNow = false
        synchronized(breakerLock) {
            while (failureTimestampsMs.isNotEmpty() && (now - failureTimestampsMs.first()) > BREAKER_WINDOW_MS) {
                failureTimestampsMs.removeFirst()
            }
            failureTimestampsMs.addLast(now)
            if (failureTimestampsMs.size >= BREAKER_MAX_FAILURES) {
                circuitTripped = true
                circuitTripReason = "$layerTag:$reason".take(96)
                trippedNow = true
            }
        }
        BlackboxRecorder.recordEvent(
            context = context,
            tag = "CircuitBreaker",
            event = if (trippedNow) "BREAKER_TRIPPED" else "ENGINE_FAILURE",
            enginePath = layerTag,
            lkgRollback = trippedNow,
            detail = reason
        )
        if (trippedNow) {
            SafeModeStateGuard.recordRenderFailureAndMaybeRollback(context, "$layerTag:$reason")
        }
        return trippedNow
    }

    fun isCircuitTripped(): Boolean = circuitTripped

    fun resetCircuitBreaker() {
        synchronized(breakerLock) {
            failureTimestampsMs.clear()
            circuitTripped = false
            circuitTripReason = ""
        }
    }

    fun setThermalSevereDowngrade(context: Context, severe: Boolean) {
        lastAppContext = context.applicationContext
        if (thermalSevereDowngrade == severe) return
        thermalSevereDowngrade = severe
        if (severe) {
            BlackboxRecorder.recordEvent(
                context = context,
                tag = "ThermalGuard",
                event = "THERMAL_SEVERE_DOWNGRADE",
                thermal = "SEVERE"
            )
        }
    }

    fun isSystemMemoryCriticallyLow(context: Context): Boolean {
        return try {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return false
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            memInfo.lowMemory || memInfo.availMem < LOW_AVAIL_RAM_BYTES
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Exact-Match Critical Memory Trim Guard:
     * Only trips RamDowngrade when level == TRIM_MEMORY_RUNNING_CRITICAL (15) or TRIM_MEMORY_COMPLETE (80)
     * AND ActivityManager.MemoryInfo confirms lowMemory == true OR availMem < 256 MB.
     */
    fun onCriticalTrimMemory(context: Context, level: Int) {
        val appCtx = context.applicationContext
        lastAppContext = appCtx
        val isCriticalMem = (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        if (!isCriticalMem) return
        if (!isSystemMemoryCriticallyLow(appCtx)) return
        val wasDown = memoryPressureDowngrade
        memoryPressureDowngrade = true
        memoryPressureTriggeredUptimeMs = SystemClock.uptimeMillis()
        if (!wasDown) {
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "MemoryGuard",
                event = "TRIM_MEMORY_DOWNGRADE",
                detail = "critical_level=$level"
            )
        }
    }

    fun setMemoryPressureDowngrade(context: Context, pressured: Boolean, level: Int) {
        val appCtx = context.applicationContext
        lastAppContext = appCtx
        if (pressured) {
            onCriticalTrimMemory(appCtx, level)
        } else if (memoryPressureDowngrade) {
            memoryPressureDowngrade = false
            memoryPressureTriggeredUptimeMs = 0L
        }
    }

    /**
     * Auto-Recovery TTL (30s) & User-Triggered Immediate Recovery:
     * Unlocks RamDowngrade when ActivityManager.MemoryInfo reports lowMemory == false (and availMem >= 256 MB),
     * either after 30 seconds automatically or immediately when user selects Hybrid GL in MainActivity.
     */
    fun tryRecoverMemoryPressureIfHealthy(context: Context? = null, forceNow: Boolean = false): Boolean {
        val appCtx = context?.applicationContext ?: lastAppContext
        if (appCtx != null) lastAppContext = appCtx
        if (!memoryPressureDowngrade) return true
        if (appCtx == null) return false

        val elapsed = SystemClock.uptimeMillis() - memoryPressureTriggeredUptimeMs
        if (!forceNow && elapsed < RAM_DOWNGRADE_TTL_MS) {
            return false
        }
        if (isSystemMemoryCriticallyLow(appCtx)) {
            return false
        }
        memoryPressureDowngrade = false
        memoryPressureTriggeredUptimeMs = 0L
        BlackboxRecorder.recordEvent(
            context = appCtx,
            tag = "MemoryGuard",
            event = if (forceNow) "RAM_DOWNGRADE_USER_RESET" else "RAM_DOWNGRADE_TTL_RECOVERED",
            detail = "elapsedMs=$elapsed"
        )
        return true
    }

    fun shouldBlockHybridGl(): Boolean {
        if (memoryPressureDowngrade) {
            tryRecoverMemoryPressureIfHealthy(lastAppContext, forceNow = false)
        }
        return circuitTripped || thermalSevereDowngrade || memoryPressureDowngrade
    }

    fun getBreakerStatusLabel(): String {
        if (memoryPressureDowngrade) {
            tryRecoverMemoryPressureIfHealthy(lastAppContext, forceNow = false)
        }
        return when {
            circuitTripped -> "Tripped($circuitTripReason)"
            thermalSevereDowngrade -> "ThermalDowngrade"
            memoryPressureDowngrade -> "RamDowngrade"
            else -> "OK"
        }
    }

    private fun releaseActiveLocked(reason: String): String? {
        val p = activePlayer
        val prevOwner = activeOwnerTag
        activePlayer = null
        activeOwnerTag = null
        if (p == null) return prevOwner
        try {
            try { p.playWhenReady = false } catch (_: Throwable) { }
            try { p.stop() } catch (_: Throwable) { }
            try { p.clearVideoSurface() } catch (_: Throwable) { }
        } finally {
            try { p.release() } catch (_: Throwable) { }
        }
        return prevOwner
    }

    private fun dispatchLeaseReleased(releasedOwner: String, reason: String) {
        val snapshot = synchronized(listenerLock) { leaseReleasedListeners.toList() }
        if (snapshot.isEmpty()) return
        mainHandler.post {
            for (cb in snapshot) {
                try {
                    cb(releasedOwner, reason)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun runOnMainSync(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(1500, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
    }
}
// EOF_VERIFIED: MediaCodecLeaseGuard.kt
