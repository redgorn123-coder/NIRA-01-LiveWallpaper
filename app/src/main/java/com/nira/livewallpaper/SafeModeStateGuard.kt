package com.nira.livewallpaper

import android.content.Context
import android.os.SystemClock
import org.json.JSONObject

/**
 * High-Level Data Protection & Zero-Uninstall Boot-Loop Rescue Guard (V3.3.1 / VC 15).
 *
 * Tiered State Segregation:
 * - Tier A (NEVER wiped on rescue): Firebase Auth, Cloud 10 Slots, UserEntitlements.
 * - Tier B (NEVER wiped on rescue): nira_vault (videos, themes, characters, stages), Smart Dock favorites & opacity.
 * - Tier C (Volatile Render State & Crash Counters): stored in dedicated `nira_tier_c_render_state` prefs
 *   (excluded from Android Auto Backup) + mirrored via AtomicConfigStore (`lkg_render_state.json` + `.bak`).
 *
 * LKG Two-Phase Commit:
 * - Risky render transitions (Hybrid GL 3-layer / Layer Mixer / new SAF video) start with `trial_active = true`
 *   and increment `render_boot_crash_streak` synchronously via commit() BEFORE creating EGL/ExoPlayer.
 * - Promotes `pending_config` -> `lkg_config` and clears `render_boot_crash_streak = 0` ONLY after
 *   >= 10 rendered frames AND >= 3.0 seconds stable runtime without exception.
 *
 * Zero-Uninstall Upgrade Rescue:
 * - Runs at the start of MainActivity.onCreate() & NiraWallpaperService.Engine.onCreate().
 * - Rescues devices stuck in V3.3.0 (VC < 15) Hybrid GL boot-loop immediately without Clear Storage or Uninstall!
 */
object SafeModeStateGuard {
    const val TIER_C_PREFS_NAME = "nira_tier_c_render_state"
    private const val LKG_STORE_FILE = "lkg_render_state.json"

    private const val KEY_LAST_KNOWN_VC = "last_known_vc"
    private const val KEY_TRIAL_ACTIVE = "trial_active"
    private const val KEY_CRASH_STREAK = "render_boot_crash_streak"
    private const val KEY_SAFE_MODE_RECOVERED = "safe_mode_recovered"
    private const val KEY_SAFE_MODE_REASON = "safe_mode_reason"
    private const val KEY_LKG_THEME_MODE = "lkg_theme_mode"
    private const val KEY_LKG_SHOW_CHAR = "lkg_show_character"
    private const val KEY_LKG_VIDEO_HUD = "lkg_video_hud_overlay"
    private const val KEY_LKG_THEME_ID = "lkg_active_theme_id"
    private const val KEY_PENDING_THEME_MODE = "pending_theme_mode"
    private const val KEY_PENDING_SHOW_CHAR = "pending_show_character"
    private const val KEY_PENDING_VIDEO_HUD = "pending_video_hud_overlay"
    private const val KEY_PENDING_THEME_ID = "pending_active_theme_id"
    private const val KEY_LAST_EXIT_TS = "last_recorded_exit_ts"

    const val PROMOTE_MIN_FRAMES = 10
    const val PROMOTE_MIN_STABLE_MS = 3000L

    data class RescueResult(
        val rescued: Boolean,
        val reason: String
    )

    @Volatile
    private var trialStartUptimeMs: Long = 0L

    @Volatile
    private var trialFramesRendered: Int = 0

    @Volatile
    private var trialSessionActive: Boolean = false

    @Volatile
    private var trialExpectsHybridGl: Boolean = false

    @Synchronized
    fun evaluateAndRescueIfNeeded(context: Context, entryPoint: String): RescueResult {
        val appCtx = context.applicationContext
        val tierC = appCtx.getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)

        // Hydrate LKG from AtomicConfigStore if Tier C prefs were cleared/corrupted
        ensureLkgHydratedFromAtomicStore(appCtx, tierC)

        val lastKnownVc = tierC.getInt(KEY_LAST_KNOWN_VC, 0)
        val trialWasActive = tierC.getBoolean(KEY_TRIAL_ACTIVE, false)
        val crashStreak = tierC.getInt(KEY_CRASH_STREAK, 0)

        val curThemeMode = WallpaperPrefs.getActiveThemeMode(appCtx)
        val curShowChar = WallpaperPrefs.isShowCharacterEnabled(appCtx)
        val curVideoHud = WallpaperPrefs.isVideoHudOverlayEnabled(appCtx)
        val isHybridPoisonState = (curThemeMode == WallpaperPrefs.THEME_USER_VIDEO) && (curShowChar || curVideoHud)

        val exitSnap = ExitForensicsCollector.collectAndRecord(appCtx, recordToBlackbox = true)

        val rescueReason: String? = when {
            lastKnownVc < 15 && isHybridPoisonState ->
                "UPGRADE_RESCUE_V330_HYBRID_GL(vc=$lastKnownVc->${BuildConfig.VERSION_CODE})"
            crashStreak >= 2 ->
                "CRASH_STREAK_RESCUE(streak=$crashStreak)"
            trialWasActive && isHybridPoisonState ->
                "TRIAL_CRASH_RESCUE(hybrid_gl)"
            trialWasActive && exitSnap.isRecentFatalCrash ->
                "TRIAL_EXIT_RESCUE(${exitSnap.reasonName})"
            exitSnap.isRecentFatalCrash && isHybridPoisonState ->
                "RECENT_FATAL_EXIT_RESCUE(${exitSnap.reasonName})"
            else -> null
        }

        // Record current VC asynchronously (apply() avoids UI thread disk stall)
        if (lastKnownVc != BuildConfig.VERSION_CODE) {
            tierC.edit().putInt(KEY_LAST_KNOWN_VC, BuildConfig.VERSION_CODE).apply()
        }

        if (rescueReason != null) {
            rollbackTierCToSafeLkg(appCtx, tierC, rescueReason, entryPoint)
            return RescueResult(rescued = true, reason = rescueReason)
        }

        // If first healthy launch on VC 15 and no LKG saved yet, persist safe LKG snapshot
        if (!tierC.contains(KEY_LKG_THEME_MODE)) {
            val safeMode = if (isHybridPoisonState) WallpaperPrefs.THEME_25D_CYBERLAB else curThemeMode
            val safeShow = if (isHybridPoisonState) true else curShowChar
            val safeHud = if (isHybridPoisonState) false else curVideoHud
            val safeThemeId = if (isHybridPoisonState) ThemeCatalog.THEME_CYBERLAB_25D else WallpaperPrefs.getActiveThemeId(appCtx)
            persistLkgSnapshot(appCtx, tierC, safeMode, safeShow, safeHud, safeThemeId)
        }
        return RescueResult(rescued = false, reason = "CLEAN")
    }

    /**
     * Phase 1 of LKG Two-Phase Commit:
     * Synchronously commits pending_config + trial_active = true + increments crash streak BEFORE starting risky engine.
     */
    @Synchronized
    fun beginRenderTrial(
        context: Context,
        themeMode: String,
        showCharacter: Boolean,
        videoHudOverlay: Boolean,
        activeThemeId: String,
        reasonTag: String
    ) {
        val appCtx = context.applicationContext
        val tierC = appCtx.getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
        val nextStreak = (tierC.getInt(KEY_CRASH_STREAK, 0) + 1).coerceAtMost(10)
        tierC.edit()
            .putBoolean(KEY_TRIAL_ACTIVE, true)
            .putInt(KEY_CRASH_STREAK, nextStreak)
            .putString(KEY_PENDING_THEME_MODE, themeMode)
            .putBoolean(KEY_PENDING_SHOW_CHAR, showCharacter)
            .putBoolean(KEY_PENDING_VIDEO_HUD, videoHudOverlay)
            .putString(KEY_PENDING_THEME_ID, activeThemeId)
            .commit()

        trialStartUptimeMs = SystemClock.uptimeMillis()
        trialFramesRendered = 0
        trialExpectsHybridGl = (themeMode == WallpaperPrefs.THEME_USER_VIDEO) && (showCharacter || videoHudOverlay)
        trialSessionActive = true

        BlackboxRecorder.recordEvent(
            context = appCtx,
            tag = "SafeModeGuard",
            event = "TRIAL_START",
            enginePath = reasonTag,
            detail = "mode=$themeMode char=$showCharacter hud=$videoHudOverlay streak=$nextStreak"
        )
    }

    /**
     * Phase 2 of LKG Two-Phase Commit:
     * Called on each healthy rendered frame. Promotes pending_config -> lkg_config ONLY after
     * >= 10 frames AND >= 3.0 seconds stable uptime.
     */
    fun onRenderFrameRendered(
        context: Context,
        isHybridBypassedToFallback: Boolean = false,
        isHybridVideoFrameReady: Boolean = true
    ) {
        if (!trialSessionActive) return
        // Never count or promote LKG_PROMOTED when Hybrid GL was bypassed to fallback or hasn't rendered real OES frames!
        if (trialExpectsHybridGl && (isHybridBypassedToFallback || !isHybridVideoFrameReady || MediaCodecLeaseGuard.shouldBlockHybridGl())) {
            return
        }
        trialFramesRendered++
        val elapsedMs = SystemClock.uptimeMillis() - trialStartUptimeMs
        if (trialFramesRendered >= PROMOTE_MIN_FRAMES && elapsedMs >= PROMOTE_MIN_STABLE_MS) {
            promotePendingToLkg(context)
        }
    }

    @Synchronized
    fun promotePendingToLkg(context: Context) {
        if (!trialSessionActive) return
        if (trialExpectsHybridGl && MediaCodecLeaseGuard.shouldBlockHybridGl()) {
            return
        }
        trialSessionActive = false
        trialExpectsHybridGl = false
        val appCtx = context.applicationContext
        val tierC = appCtx.getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
        val mode = tierC.getString(KEY_PENDING_THEME_MODE, WallpaperPrefs.getActiveThemeMode(appCtx))
            ?: WallpaperPrefs.THEME_25D_CYBERLAB
        val showChar = tierC.getBoolean(KEY_PENDING_SHOW_CHAR, WallpaperPrefs.isShowCharacterEnabled(appCtx))
        val videoHud = tierC.getBoolean(KEY_PENDING_VIDEO_HUD, WallpaperPrefs.isVideoHudOverlayEnabled(appCtx))
        val themeId = tierC.getString(KEY_PENDING_THEME_ID, WallpaperPrefs.getActiveThemeId(appCtx))
            ?: ThemeCatalog.THEME_CYBERLAB_25D

        persistLkgSnapshot(appCtx, tierC, mode, showChar, videoHud, themeId)
        tierC.edit()
            .putBoolean(KEY_TRIAL_ACTIVE, false)
            .putInt(KEY_CRASH_STREAK, 0)
            .apply()

        BlackboxRecorder.recordEvent(
            context = appCtx,
            tag = "SafeModeGuard",
            event = "LKG_PROMOTED",
            detail = "mode=$mode char=$showChar hud=$videoHud frames=$trialFramesRendered"
        )
    }

    @Synchronized
    fun recordRenderFailureAndMaybeRollback(context: Context, reason: String): Boolean {
        val appCtx = context.applicationContext
        val tierC = appCtx.getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
        val nextStreak = (tierC.getInt(KEY_CRASH_STREAK, 0) + 1).coerceAtMost(10)
        tierC.edit().putInt(KEY_CRASH_STREAK, nextStreak).commit()
        if (nextStreak >= 2 || trialSessionActive) {
            rollbackTierCToSafeLkg(appCtx, tierC, "RUNTIME_FAIL($reason)", "RuntimeGuard")
            return true
        }
        return false
    }

    fun isSafeModeRecovered(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SAFE_MODE_RECOVERED, false)
    }

    fun getSafeModeReason(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAFE_MODE_REASON, "")
            .orEmpty()
    }

    fun dismissSafeModeBanner(context: Context) {
        context.applicationContext
            .getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SAFE_MODE_RECOVERED, false)
            .apply()
    }

    fun getStatusBadge(context: Context): String {
        val tierC = context.applicationContext.getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
        val recovered = tierC.getBoolean(KEY_SAFE_MODE_RECOVERED, false)
        val streak = tierC.getInt(KEY_CRASH_STREAK, 0)
        return when {
            recovered -> "Recovered(SafeMode)"
            trialSessionActive -> "Trial($trialFramesRendered/10)"
            streak > 0 -> "Armed(Streak=$streak)"
            else -> "Armed(LKG OK)"
        }
    }

    fun getLastRecordedExitTimestamp(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_EXIT_TS, 0L)
    }

    fun setLastRecordedExitTimestamp(context: Context, tsMs: Long) {
        context.applicationContext
            .getSharedPreferences(TIER_C_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_EXIT_TS, tsMs)
            .apply()
    }

    private fun rollbackTierCToSafeLkg(
        appCtx: Context,
        tierC: android.content.SharedPreferences,
        reason: String,
        entryPoint: String
    ) {
        trialSessionActive = false
        trialExpectsHybridGl = false
        val lkgModeRaw = tierC.getString(KEY_LKG_THEME_MODE, WallpaperPrefs.THEME_25D_CYBERLAB)
            ?: WallpaperPrefs.THEME_25D_CYBERLAB
        val lkgShowRaw = tierC.getBoolean(KEY_LKG_SHOW_CHAR, true)
        val lkgHudRaw = tierC.getBoolean(KEY_LKG_VIDEO_HUD, false)
        val lkgThemeIdRaw = tierC.getString(KEY_LKG_THEME_ID, ThemeCatalog.THEME_CYBERLAB_25D)
            ?: ThemeCatalog.THEME_CYBERLAB_25D

        // Never roll back INTO Hybrid GL poison state — guarantee clean stage_25d fallback
        val lkgIsHybrid = (lkgModeRaw == WallpaperPrefs.THEME_USER_VIDEO) && (lkgShowRaw || lkgHudRaw)
        val targetMode = if (lkgIsHybrid) WallpaperPrefs.THEME_25D_CYBERLAB else lkgModeRaw
        val targetShow = if (lkgIsHybrid) true else lkgShowRaw
        val targetHud = if (lkgIsHybrid) false else lkgHudRaw
        val targetThemeId = if (lkgIsHybrid) ThemeCatalog.THEME_CYBERLAB_25D else lkgThemeIdRaw

        // Roll back ONLY Tier C volatile render keys (Tier A Auth/Cloud & Tier B nira_vault/SmartDock untouched 100%)
        WallpaperPrefs.setActiveThemeMode(appCtx, targetMode)
        WallpaperPrefs.setShowCharacterEnabled(appCtx, targetShow)
        WallpaperPrefs.setVideoHudOverlayEnabled(appCtx, targetHud)
        WallpaperPrefs.setActiveThemeId(appCtx, targetThemeId)

        tierC.edit()
            .putBoolean(KEY_TRIAL_ACTIVE, false)
            .putInt(KEY_CRASH_STREAK, 0)
            .putBoolean(KEY_SAFE_MODE_RECOVERED, true)
            .putString(KEY_SAFE_MODE_REASON, reason.take(120))
            .putString(KEY_LKG_THEME_MODE, targetMode)
            .putBoolean(KEY_LKG_SHOW_CHAR, targetShow)
            .putBoolean(KEY_LKG_VIDEO_HUD, targetHud)
            .putString(KEY_LKG_THEME_ID, targetThemeId)
            .commit()

        persistLkgSnapshot(appCtx, tierC, targetMode, targetShow, targetHud, targetThemeId)

        BlackboxRecorder.recordEvent(
            context = appCtx,
            tag = "SafeModeGuard",
            event = "TIER_C_ROLLBACK_RESCUE",
            enginePath = entryPoint,
            lkgRollback = true,
            detail = "reason=$reason -> mode=$targetMode char=$targetShow hud=$targetHud"
        )
    }

    private fun persistLkgSnapshot(
        appCtx: Context,
        tierC: android.content.SharedPreferences,
        mode: String,
        showChar: Boolean,
        videoHud: Boolean,
        themeId: String
    ) {
        tierC.edit()
            .putString(KEY_LKG_THEME_MODE, mode)
            .putBoolean(KEY_LKG_SHOW_CHAR, showChar)
            .putBoolean(KEY_LKG_VIDEO_HUD, videoHud)
            .putString(KEY_LKG_THEME_ID, themeId)
            .apply()

        val json = JSONObject().apply {
            put("themeMode", mode)
            put("showCharacter", showChar)
            put("videoHudOverlay", videoHud)
            put("activeThemeId", themeId)
            put("versionCode", BuildConfig.VERSION_CODE)
        }
        AtomicConfigStore.writeJsonAtomic(appCtx, LKG_STORE_FILE, json)
    }

    private fun ensureLkgHydratedFromAtomicStore(appCtx: Context, tierC: android.content.SharedPreferences) {
        if (tierC.contains(KEY_LKG_THEME_MODE)) return
        val res = AtomicConfigStore.readJsonVerified(appCtx, LKG_STORE_FILE)
        val obj = res.json ?: return
        tierC.edit()
            .putString(KEY_LKG_THEME_MODE, obj.optString("themeMode", WallpaperPrefs.THEME_25D_CYBERLAB))
            .putBoolean(KEY_LKG_SHOW_CHAR, obj.optBoolean("showCharacter", true))
            .putBoolean(KEY_LKG_VIDEO_HUD, obj.optBoolean("videoHudOverlay", false))
            .putString(KEY_LKG_THEME_ID, obj.optString("activeThemeId", ThemeCatalog.THEME_CYBERLAB_25D))
            .commit()
    }
}
// EOF_VERIFIED: SafeModeStateGuard.kt
