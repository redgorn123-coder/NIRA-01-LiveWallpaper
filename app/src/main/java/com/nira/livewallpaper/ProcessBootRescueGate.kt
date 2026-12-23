package com.nira.livewallpaper

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Process-Scoped Cold-Boot Rescue Gate & Zero-PII Diagnostic Context (V3.5.3 / VC 24).
 *
 * Prevents false-positive `TRIAL_CRASH_RESCUE(hybrid_gl)` rollbacks when a live OS process
 * creates a new `WallpaperService.Engine` (e.g., Live Wallpaper Picker preview or Set Wallpaper
 * handoff) or recreates `MainActivity` while an in-process LKG trial was just armed.
 *
 * Invariants:
 * - Thread-safe `AtomicBoolean.compareAndSet(false, true)` guarantees `SafeModeStateGuard.evaluateAndRescueIfNeeded`
 *   executes AT MOST ONCE per OS process cold start even under concurrent Activity + Service creation.
 * - Genuine process crashes/kills reset process memory to `false`, preserving 100% Zero-Uninstall
 *   boot-loop rescue on the next cold process restart.
 * - 100% Offline, Zero-PII, zero blocking sleeps, zero GL thread blocking.
 */
object ProcessBootRescueGate {

    private val coldBootEvaluated = AtomicBoolean(false)
    private val engineCreateSeq = AtomicInteger(0)

    @Volatile
    private var lastPickerHandoffUptimeMs: Long = 0L

    fun markInProcessPickerHandoff() {
        lastPickerHandoffUptimeMs = SystemClock.uptimeMillis()
    }

    fun evaluateColdBootOnly(
        context: Context,
        entryPoint: String,
        isPreviewEngine: Boolean = false
    ): SafeModeStateGuard.RescueResult {
        val isService = entryPoint.startsWith("WallpaperService")
        val engSeq = if (isService) engineCreateSeq.incrementAndGet() else 0

        if (!coldBootEvaluated.compareAndSet(false, true)) {
            return SafeModeStateGuard.RescueResult(
                rescued = false,
                reason = "SKIP_WARM_IN_PROCESS"
            )
        }

        val appCtx = context.applicationContext
        UiBreadcrumbTracker.loadPriorSessionIfNeeded(appCtx)
        BlackboxV2Store.collectExitForensicsV2(appCtx, recordToLane = true)
        val preMode = WallpaperPrefs.getActiveThemeMode(appCtx)
        val preChar = WallpaperPrefs.isShowCharacterEnabled(appCtx)
        val preHud = WallpaperPrefs.isVideoHudOverlayEnabled(appCtx)

        val stageTag = buildString {
            append(entryPoint)
            if (isService && isPreviewEngine) {
                append(":cold_prev")
            } else {
                append(":cold")
            }
        }.take(36)

        val result = SafeModeStateGuard.evaluateAndRescueIfNeeded(appCtx, stageTag)
        if (result.rescued) {
            val lastExit = ExitForensicsCollector.getLastSnapshot(appCtx)
            val breaker = MediaCodecLeaseGuard.getBreakerStatusLabel()
            val leaseOwner = MediaCodecLeaseGuard.getActiveOwner()
            val handoffTs = lastPickerHandoffUptimeMs
            val handoffAgeMs = if (handoffTs > 0L) {
                (SystemClock.uptimeMillis() - handoffTs).coerceAtLeast(0L)
            } else {
                -1L
            }
            val safeDetail = "cause=${result.reason} stage=$stageTag isPreview=$isPreviewEngine engSeq=$engSeq lastExit=${lastExit.reasonName} recentFatal=${lastExit.isRecentFatalCrash} breaker=$breaker lease=$leaseOwner preMode=$preMode preChar=$preChar preHud=$preHud handoffAgeMs=$handoffAgeMs"
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "SafeModeGuard",
                event = "TIER_C_RESCUE_DIAG",
                enginePath = stageTag,
                lkgRollback = true,
                detail = safeDetail
            )
        }
        return result
    }
}
// EOF_VERIFIED: ProcessBootRescueGate.kt
