package com.nira.livewallpaper

import android.content.Context
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Custom Non-Fatal Exception for 100% Opt-In User Issue Reports via Firebase Crashlytics (V3.3.1 / VC 15).
 */
class UserReportedIssueException(
    val category: String,
    sanitizedSummary: String
) : Exception("USER_ISSUE[$category]: $sanitizedSummary")

/**
 * Zero-PII Firebase Crashlytics Telemetry Wrapper (V3.3.1 / VC 15 — MainActivity Only).
 * - Strictly allows ONLY anonymous technical keys & sanitized Blackbox logs (<= 16 KB).
 * - NEVER logs or sends Email, DisplayName, raw UID, local media URI, or any personal identifier.
 * - Safe no-op if FirebaseApp is unconfigured (e.g. manual debug build without google-services.json).
 */
object CrashTelemetry {
    private const val MAX_LOG_CHUNK_CHARS = 1000

    private fun instanceOrNull(context: Context): FirebaseCrashlytics? {
        return try {
            if (FirebaseApp.getApps(context.applicationContext).isEmpty()) return null
            FirebaseCrashlytics.getInstance()
        } catch (_: Throwable) {
            null
        }
    }

    fun isAvailable(context: Context): Boolean = instanceOrNull(context) != null

    fun syncNonPiiState(
        context: Context,
        enginePath: String,
        fpsMode: String,
        stageId: String
    ) {
        val crash = instanceOrNull(context) ?: return
        try {
            crash.setCustomKey("engine_path", enginePath.take(48))
            crash.setCustomKey("fps_mode", fpsMode.take(24))
            crash.setCustomKey("stage_id", stageId.take(48))
            crash.setCustomKey("app_version_code", BuildConfig.VERSION_CODE)
            crash.setCustomKey("flavor_engine", BuildConfig.ENGINE_FLAVOR)
            crash.setCustomKey("api_level", Build.VERSION.SDK_INT)
            crash.setCustomKey("lkg_rollback", SafeModeStateGuard.isSafeModeRecovered(context))
        } catch (_: Throwable) {
        }
    }

    fun recordNonFatal(context: Context, tag: String, throwable: Throwable) {
        val crash = instanceOrNull(context) ?: return
        try {
            crash.log("NIRA_NONFATAL[$tag]: ${throwable.javaClass.simpleName}")
            crash.recordException(throwable)
        } catch (_: Throwable) {
        }
    }

    fun submitOptInUserIssueReport(
        context: Context,
        category: String,
        sanitizedUserNote: String,
        enginePath: String,
        fpsMode: String,
        dispMaxHz: Int,
        sanitizedBlackboxPayload: String
    ): Boolean {
        val crash = instanceOrNull(context) ?: return false
        return try {
            val safeCat = BlackboxRecorder.sanitizeZeroPii(category).take(48)
            val safeNote = BlackboxRecorder.sanitizeZeroPii(sanitizedUserNote).take(300)
            val exitSnap = ExitForensicsCollector.getLastSnapshot(context)

            crash.setCustomKey("report_category", safeCat)
            crash.setCustomKey("engine_path", enginePath.take(48))
            crash.setCustomKey("fps_mode", fpsMode.take(24))
            crash.setCustomKey("exit_reason", exitSnap.reasonName.take(36))
            crash.setCustomKey("lkg_rollback", SafeModeStateGuard.isSafeModeRecovered(context))
            crash.setCustomKey("app_version_code", BuildConfig.VERSION_CODE)
            crash.setCustomKey("flavor_engine", BuildConfig.ENGINE_FLAVOR)
            crash.setCustomKey("api_level", Build.VERSION.SDK_INT)
            crash.setCustomKey("disp_max_hz", dispMaxHz)

            crash.log("=== NIRA OPT-IN USER REPORT ($safeCat) ===")
            if (safeNote.isNotEmpty()) {
                crash.log("NOTE: $safeNote")
            }
            val bounded = sanitizedBlackboxPayload.take(BlackboxRecorder.MAX_REPORT_BYTES)
            var idx = 0
            while (idx < bounded.length) {
                val end = (idx + MAX_LOG_CHUNK_CHARS).coerceAtMost(bounded.length)
                crash.log(bounded.substring(idx, end))
                idx = end
            }

            val summary = if (safeNote.isNotEmpty()) safeNote.take(120) else "Exit=${exitSnap.reasonName} Engine=$enginePath"
            crash.recordException(UserReportedIssueException(safeCat, summary))
            crash.sendUnsentReports()
            true
        } catch (_: Throwable) {
            false
        }
    }
}
// EOF_VERIFIED: CrashTelemetry.kt
