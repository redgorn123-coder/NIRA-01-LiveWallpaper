package com.nira.livewallpaper

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

/**
 * OS-Level Process Exit Forensics Collector via ActivityManager.getHistoricalProcessExitReasons (API 30+).
 * - Captures prior crash/native-crash/ANR/LMK reason, timestamp, PSS & RSS memory metrics.
 * - Detects recent fatal crashes within 60 seconds to trigger Zero-Uninstall Safe-Mode Rescue.
 * - 100% Zero-PII & offline safe.
 */
object ExitForensicsCollector {
    private const val RECENT_CRASH_WINDOW_MS = 60_000L

    data class ExitSnapshot(
        val reasonCode: Int,
        val reasonName: String,
        val timestampMs: Long,
        val pssKb: Long,
        val rssKb: Long,
        val status: Int,
        val descriptionSanitized: String,
        val isRecentFatalCrash: Boolean
    )

    @Volatile
    private var lastCollected: ExitSnapshot? = null

    fun collectAndRecord(context: Context, recordToBlackbox: Boolean = true): ExitSnapshot {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val fallback = ExitSnapshot(
                reasonCode = 0,
                reasonName = "API_LT_30",
                timestampMs = 0L,
                pssKb = 0L,
                rssKb = 0L,
                status = 0,
                descriptionSanitized = "ApplicationExitInfo requires Android 11+",
                isRecentFatalCrash = false
            )
            lastCollected = fallback
            return fallback
        }
        return try {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val reasons = am?.getHistoricalProcessExitReasons(appCtx.packageName, 0, 5).orEmpty()
            val latest = reasons.firstOrNull()
            if (latest == null) {
                val none = ExitSnapshot(0, "NONE", 0L, 0L, 0L, 0, "No prior process exits", false)
                lastCollected = none
                return none
            }
            val rCode = latest.reason
            val rName = mapReasonName(rCode)
            val nowMs = System.currentTimeMillis()
            val ageMs = (nowMs - latest.timestamp).coerceAtLeast(0L)
            val isFatal = (rCode == ApplicationExitInfo.REASON_CRASH ||
                rCode == ApplicationExitInfo.REASON_CRASH_NATIVE)
            val recentFatal = isFatal && ageMs <= RECENT_CRASH_WINDOW_MS
            val safeDesc = BlackboxRecorder.sanitizeZeroPii(latest.description).take(140)
            val snap = ExitSnapshot(
                reasonCode = rCode,
                reasonName = rName,
                timestampMs = latest.timestamp,
                pssKb = latest.pss,
                rssKb = latest.rss,
                status = latest.status,
                descriptionSanitized = safeDesc,
                isRecentFatalCrash = recentFatal
            )
            lastCollected = snap
            if (recordToBlackbox) {
                val prevTs = SafeModeStateGuard.getLastRecordedExitTimestamp(appCtx)
                if (latest.timestamp > 0L && latest.timestamp != prevTs) {
                    SafeModeStateGuard.setLastRecordedExitTimestamp(appCtx, latest.timestamp)
                    BlackboxRecorder.recordEvent(
                        context = appCtx,
                        tag = "ExitForensics",
                        event = "PRIOR_EXIT_$rName",
                        detail = "pss=${latest.pss}KB rss=${latest.rss}KB status=${latest.status} desc=$safeDesc"
                    )
                }
            }
            snap
        } catch (t: Throwable) {
            val err = ExitSnapshot(-1, "QUERY_ERROR", 0L, 0L, 0L, 0, BlackboxRecorder.sanitizeZeroPii(t.message), false)
            lastCollected = err
            err
        }
    }

    fun getLastSnapshot(context: Context): ExitSnapshot {
        return lastCollected ?: collectAndRecord(context, recordToBlackbox = false)
    }

    fun formatCompactSummary(context: Context): String {
        val s = getLastSnapshot(context)
        return if (s.timestampMs > 0L) {
            "${s.reasonName}(PSS=${s.pssKb / 1024L}MB/RSS=${s.rssKb / 1024L}MB)"
        } else {
            s.reasonName
        }
    }

    private fun mapReasonName(code: Int): String = when (code) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "REASON_CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "REASON_CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "REASON_ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERM_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "UNKNOWN_$code"
    }
}
// EOF_VERIFIED: ExitForensicsCollector.kt
