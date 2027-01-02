package com.nira.livewallpaper

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.util.Locale

/**
 * Box 2 — Emergency Medic V2: Deterministic Self-Healing & Pre-Flight Gate (V3.5.5 / VC 26).
 *
 * Strictly enforces all 4 Iron Rules:
 * 1. Record-Before-Heal: Always persists FrozenIncidentSnapshot (<= 400 B) + breadcrumbs to
 *    bb_incident.jsonl (fsync) BEFORE running any recovery step, then logs SELF_HEAL_OK / SELF_HEAL_FAILED.
 * 2. Ephemeral-First: Tier 1 mitigations (RAM layer shedding / FPS cap) live ONLY in RAM —
 *    never overwrite WallpaperPrefs — and auto-restore when thermal/RAM conditions normalize.
 * 3. Bounded Retry (1x + 60s Cooldown): Never allows retry storms; hands off to MediaCodecLeaseGuard
 *    Circuit Breaker immediately when the single bounded retry fails or cooldown is active.
 * 4. Strict Tier C Wall: Recovery & Tier 2 Quick Fix reset ONLY Tier C volatile render keys
 *    (activeThemeMode, showCharacter, videoHudOverlay, activeThemeId). Tier A (Auth/Billing) and
 *    Tier B (nira_vault user media & Smart Dock) are NEVER touched or deleted.
 *
 * 100% Offline, Service + Activity safe, R8-safe explicit wireCode strings, Queue 4 Studio Canary stub ready.
 */
object EmergencyMedicV2 {
    const val RETRY_COOLDOWN_MS = 60_000L
    const val SAFE_FLOOR_WINDOW_MS = 60_000L
    const val SAFE_FLOOR_FAILURE_THRESHOLD = 3 // Strictly > 2 failures within 60s
    const val SOFT_HANDOFF_DELAY_MS = 150L
    const val BANNER_COOLDOWN_MS = 60_000L
    const val BANNER_TTL_MS = 1_800_000L // 30 minutes stale banner guard TTL
    const val LOW_RAM_PREFLIGHT_MB = 320
    const val RESTORE_RAM_HEALTHY_MB = 384

    // Tier 1 Ephemeral RAM Shedding Bitmask (Iron Rule #2 — RAM ONLY, 0 WallpaperPrefs writes)
    const val SHED_NONE = 0
    const val SHED_VIDEO_OES = 1 shl 0
    const val SHED_WEATHER_FX = 1 shl 1
    const val SHED_DEPTH_CLOCK = 1 shl 2
    const val SHED_CHAR_25D = 1 shl 3
    const val SHED_CAP_FPS_30 = 1 shl 4

    private const val LKG_STORE_FILE = "lkg_render_state.json"

    enum class IncidentCode(val code: String) {
        CODEC_01("NIRA-CODEC-01"),
        MEDIA_UNSUPPORTED("NIRA-MEDIA-UNSUPPORTED"),
        EGL_02("NIRA-EGL-02"),
        BMP_03("NIRA-BMP-03"),
        THM_04("NIRA-THM-04"),
        STUDIO_OOM("NIRA-STUDIO-OOM"),
        STUDIO_CODEC("NIRA-STUDIO-CODEC")
    }

    enum class FailStage(val wireCode: String) {
        PREFLIGHT("PREFLIGHT"),
        EGL_INIT("EGL_INIT"),
        SHADER_COMPILE("SHADER_COMPILE"),
        VIDEO_DECODE("VIDEO_DECODE"),
        TEX_UPLOAD("TEX_UPLOAD"),
        BMP_DECODE("BMP_DECODE"),
        RENDER_FRAME("RENDER_FRAME"),
        THERMAL_GUARD("THERMAL_GUARD"),
        STUDIO_CANARY("STUDIO_CANARY")
    }

    enum class PreFlightVerdict(val wireCode: String) {
        PROCEED("PROCEED"),
        DOWNSCALE_EPHEMERAL("DOWNSCALE_EPHEMERAL"),
        SOFT_HANDOFF("SOFT_HANDOFF"),
        FALLBACK_SAFE_STAGE("FALLBACK_SAFE_STAGE")
    }

    enum class RecoveryStep(val stepNumber: Int, val wireCode: String) {
        STEP_1_SOFT_HANDOFF(1, "SOFT_HANDOFF"),
        STEP_2_LAYER_SHEDDING(2, "LAYER_SHEDDING"),
        STEP_3_LKG_ROLLBACK(3, "LKG_ROLLBACK"),
        STEP_4_SAFE_FLOOR(4, "SAFE_FLOOR_25D")
    }

    data class PreFlightInputs(
        val availRamMb: Int,
        val lowMemory: Boolean,
        val thermalStatus: Int,
        val codecHolder: String,
        val desiredOwner: String,
        val wantsVideoCodec: Boolean,
        val vaultAssetOk: Boolean,
        val circuitTripped: Boolean
    )

    data class PreFlightResult(
        val verdict: PreFlightVerdict,
        val recommendedShedMask: Int,
        val reasonCode: String
    )

    data class RecoveryOutcome(
        val fp: IncidentCode,
        val step: RecoveryStep,
        val healedOk: Boolean,
        val boundedRetryConsumed: Boolean,
        val handedOffToCircuitBreaker: Boolean,
        val appliedShedMask: Int,
        val elapsedMs: Long,
        val detail: String
    )

    /**
     * Ready-to-use Queue 4 Studio Canary Hook (interface/stub only; zero Studio UI built in V3.5.5).
     */
    interface StudioCanaryHook {
        fun reportStudioOom(context: Context, availRamMb: Int, detailStage: String = "STUDIO_CANARY"): RecoveryOutcome
        fun reportStudioCodecFailure(context: Context, errorClass: String, codecHolder: String): RecoveryOutcome
    }

    val studioCanary: StudioCanaryHook = object : StudioCanaryHook {
        override fun reportStudioOom(context: Context, availRamMb: Int, detailStage: String): RecoveryOutcome {
            return handleIncident(
                context = context,
                code = IncidentCode.STUDIO_OOM,
                failStage = FailStage.STUDIO_CANARY,
                fromMode = "studio_canary",
                toMode = "25d_cyberlab",
                eglErr = "0x3000",
                glErr = "0x0",
                activeSamplers = 0,
                battPct = 50,
                exceptionClass = "OutOfMemoryError"
            )
        }

        override fun reportStudioCodecFailure(context: Context, errorClass: String, codecHolder: String): RecoveryOutcome {
            return handleIncident(
                context = context,
                code = IncidentCode.STUDIO_CODEC,
                failStage = FailStage.STUDIO_CANARY,
                fromMode = "studio_canary",
                toMode = "25d_cyberlab",
                eglErr = "0x3000",
                glErr = "0x0",
                activeSamplers = 0,
                battPct = 50,
                exceptionClass = errorClass
            )
        }
    }

    /**
     * Pure-JVM testable 4-Step Ladder & Bounded Retry Coordinator.
     */
    class LadderCoordinator(
        private val uptimeProvider: () -> Long = { BlackboxV2Store.currentUptimeMs() }
    ) {
        private val lock = Any()
        private val lastRetryUptimeMs = LongArray(IncidentCode.values().size) { -1L }
        private val recentFailureUptimesMs = ArrayDeque<Long>()

        @Volatile
        private var shedMask: Int = SHED_NONE

        @Volatile
        private var rescueBannerPending: Boolean = false

        @Volatile
        private var rescueBannerReason: String = ""

        @Volatile
        private var rescueBannerIncidentSeq: Long = 0L

        @Volatile
        private var rescueBannerIncidentUpMs: Long = -1L

        @Volatile
        private var rescueBannerIncidentVc: Int = 0

        @Volatile
        private var latestIncidentSeq: Long = 0L

        @Volatile
        private var lastBannerShownUptimeMs: Long = -1L

        fun getEphemeralShedMask(): Int = shedMask

        fun isLayerShed(flag: Int): Boolean = (shedMask and flag) != 0

        fun applyEphemeralShed(flag: Int) {
            synchronized(lock) {
                shedMask = shedMask or flag
            }
        }

        fun clearEphemeralShed(flag: Int = -1) {
            synchronized(lock) {
                shedMask = if (flag == -1) SHED_NONE else (shedMask and flag.inv())
            }
        }

        fun tryAutoRestoreIfHealthy(availRamMb: Int, thermalStatus: Int): Boolean {
            synchronized(lock) {
                if (shedMask == SHED_NONE) return false
                if (thermalStatus < 3 && availRamMb >= RESTORE_RAM_HEALTHY_MB) {
                    shedMask = SHED_NONE
                    return true
                }
                return false
            }
        }

        fun getLatestIncidentSeq(): Long = latestIncidentSeq

        fun getBannerIncidentSeq(): Long = rescueBannerIncidentSeq

        fun getBannerIncidentUpMs(): Long = rescueBannerIncidentUpMs

        fun getBannerIncidentVc(): Int = rescueBannerIncidentVc

        fun isBannerPendingWithCooldown(): Boolean {
            if (!rescueBannerPending) return false
            val now = uptimeProvider()
            val last = lastBannerShownUptimeMs
            if (last >= 0L && (now - last) < BANNER_COOLDOWN_MS) {
                return false
            }
            return true
        }

        fun isBannerEligible(
            ackedIncidentSeq: Long,
            currentVersionCode: Int,
            circuitTripped: Boolean
        ): Boolean {
            return shouldAutoShowRescueBannerPure(
                bannerPending = rescueBannerPending,
                incidentSeq = rescueBannerIncidentSeq,
                incidentUpMs = rescueBannerIncidentUpMs,
                incidentVc = rescueBannerIncidentVc,
                ackedIncidentSeq = ackedIncidentSeq,
                currentVersionCode = currentVersionCode,
                nowUpMs = uptimeProvider(),
                lastBannerShownUpMs = lastBannerShownUptimeMs,
                circuitTripped = circuitTripped
            )
        }

        fun getPendingRescueReason(): String = rescueBannerReason

        fun markBannerShown() {
            lastBannerShownUptimeMs = uptimeProvider()
        }

        fun dismissBanner() {
            rescueBannerPending = false
            rescueBannerReason = ""
            rescueBannerIncidentSeq = 0L
            rescueBannerIncidentUpMs = -1L
            rescueBannerIncidentVc = 0
            lastBannerShownUptimeMs = uptimeProvider()
        }

        fun armBanner(
            reason: String,
            incidentSeq: Long = 0L,
            incidentUpMs: Long = uptimeProvider(),
            incidentVc: Int = 0
        ) {
            rescueBannerPending = true
            rescueBannerReason = BlackboxV2Store.sanitizeZeroPiiV2(reason, 48)
            rescueBannerIncidentSeq = incidentSeq.coerceAtLeast(0L)
            rescueBannerIncidentUpMs = incidentUpMs
            rescueBannerIncidentVc = incidentVc
            if (incidentSeq > latestIncidentSeq) {
                latestIncidentSeq = incidentSeq
            }
        }

        fun formatShedSummary(): String {
            val mask = shedMask
            if (mask == SHED_NONE) return "NONE"
            val parts = ArrayList<String>(5)
            if ((mask and SHED_VIDEO_OES) != 0) parts.add("VIDEO_OES")
            if ((mask and SHED_WEATHER_FX) != 0) parts.add("WEATHER_FX")
            if ((mask and SHED_DEPTH_CLOCK) != 0) parts.add("DEPTH_CLK")
            if ((mask and SHED_CHAR_25D) != 0) parts.add("CHAR_25D")
            if ((mask and SHED_CAP_FPS_30) != 0) parts.add("CAP30")
            return parts.joinToString("+")
        }

        /**
         * Executes deterministic 4-Step Ladder with strict Record-Before-Heal & Bounded 1x/60s Retry.
         * Unsupported media (`MEDIA_UNSUPPORTED`) bypasses Step 1 soft-handoff & CircuitBreaker completely
         * and falls back directly to poster/2.5D stage.
         */
        fun executeLadder(
            code: IncidentCode,
            snapshot: BlackboxV2Store.FrozenIncidentSnapshot,
            recordSnapshotBeforeHeal: (BlackboxV2Store.FrozenIncidentSnapshot) -> Boolean,
            recordHealOutcome: (fp: String, ok: Boolean, stepNumber: Int, elapsedMs: Long, detail: String) -> Boolean,
            onStep1SoftHandoff: () -> Boolean,
            onStep2LayerShed: (Int) -> Boolean,
            onStep3LkgRollback: () -> Boolean,
            onStep4SafeFloor: () -> Boolean,
            onTripCircuitBreaker: (String) -> Unit
        ): RecoveryOutcome {
            val startMs = uptimeProvider()

            // IRON RULE #1: Record-Before-Heal (always write Frozen Snapshot BEFORE recovery)
            recordSnapshotBeforeHeal(snapshot)
            if (snapshot.seq > latestIncidentSeq) {
                latestIncidentSeq = snapshot.seq
            }

            if (code == IncidentCode.MEDIA_UNSUPPORTED) {
                // Unsupported container/codec file: skip Step 1 soft-handoff & NEVER trip CircuitBreaker
                val appliedMask = SHED_VIDEO_OES
                applyEphemeralShed(appliedMask)
                val healedOk = onStep2LayerShed(appliedMask)
                val detail = "media_unsupported_fallback_poster"
                val elapsedMs = (uptimeProvider() - startMs).coerceAtLeast(0L)
                recordHealOutcome(code.code, healedOk, RecoveryStep.STEP_2_LAYER_SHEDDING.stepNumber, elapsedMs, detail)
                return RecoveryOutcome(
                    fp = code,
                    step = RecoveryStep.STEP_2_LAYER_SHEDDING,
                    healedOk = healedOk,
                    boundedRetryConsumed = false,
                    handedOffToCircuitBreaker = false,
                    appliedShedMask = appliedMask,
                    elapsedMs = elapsedMs,
                    detail = detail
                )
            }

            val recentCount: Int
            val canRetryStep1: Boolean
            synchronized(lock) {
                val now = uptimeProvider()
                while (recentFailureUptimesMs.isNotEmpty() && (now - recentFailureUptimesMs.first()) > SAFE_FLOOR_WINDOW_MS) {
                    recentFailureUptimesMs.removeFirst()
                }
                recentFailureUptimesMs.addLast(now)
                recentCount = recentFailureUptimesMs.size

                val ord = code.ordinal
                val prevRetry = lastRetryUptimeMs[ord]
                canRetryStep1 = (prevRetry < 0L) || ((now - prevRetry) >= RETRY_COOLDOWN_MS)
                if (canRetryStep1 && code == IncidentCode.CODEC_01 && recentCount < SAFE_FLOOR_FAILURE_THRESHOLD) {
                    lastRetryUptimeMs[ord] = now
                }
            }

            val chosenStep: RecoveryStep
            val healedOk: Boolean
            var handedOffToBreaker = false
            var retryConsumed = false
            var appliedMask = SHED_NONE
            val detail: String

            if (recentCount >= SAFE_FLOOR_FAILURE_THRESHOLD) {
                // Step 4: Safe Floor (25d_cyberlab) ONLY when > 2 failures occur within 60 seconds
                chosenStep = RecoveryStep.STEP_4_SAFE_FLOOR
                handedOffToBreaker = true
                onTripCircuitBreaker("${code.code}:SAFE_FLOOR_n$recentCount")
                healedOk = onStep4SafeFloor()
                armBanner("${code.code} SafeFloor", snapshot.seq, snapshot.upMs, snapshot.vc)
                detail = "safe_floor_25d n60s=$recentCount"
            } else if (code == IncidentCode.CODEC_01 && canRetryStep1) {
                // Step 1: Soft Handoff (release preview lease -> 150 ms -> re-bind, max 1x per 60s)
                chosenStep = RecoveryStep.STEP_1_SOFT_HANDOFF
                retryConsumed = true
                val handoffOk = onStep1SoftHandoff()
                if (handoffOk) {
                    healedOk = true
                    detail = "soft_handoff_150ms"
                } else {
                    // 1 retry failed -> hand off to Circuit Breaker & shed video OES ephemerally
                    handedOffToBreaker = true
                    appliedMask = SHED_VIDEO_OES
                    applyEphemeralShed(appliedMask)
                    onStep2LayerShed(appliedMask)
                    onTripCircuitBreaker("${code.code}:HANDOFF_FAIL")
                    healedOk = false
                    detail = "handoff_failed->breaker+shed_oes"
                }
            } else if (code == IncidentCode.CODEC_01 || code == IncidentCode.THM_04 || code == IncidentCode.BMP_03) {
                // Step 2: Graceful Layer Shedding in RAM (Iron Rule #2: Ephemeral-First, 0 WallpaperPrefs writes)
                chosenStep = RecoveryStep.STEP_2_LAYER_SHEDDING
                appliedMask = when (code) {
                    IncidentCode.CODEC_01 -> SHED_VIDEO_OES
                    IncidentCode.THM_04 -> SHED_VIDEO_OES or SHED_WEATHER_FX or SHED_CAP_FPS_30
                    IncidentCode.BMP_03 -> SHED_CHAR_25D or SHED_WEATHER_FX
                    else -> SHED_WEATHER_FX
                }
                applyEphemeralShed(appliedMask)
                if (code == IncidentCode.CODEC_01 && !canRetryStep1) {
                    handedOffToBreaker = true
                    onTripCircuitBreaker("${code.code}:COOLDOWN_EXCEEDED")
                }
                healedOk = onStep2LayerShed(appliedMask)
                if (code != IncidentCode.THM_04) {
                    armBanner("${code.code} LayerShed", snapshot.seq, snapshot.upMs, snapshot.vc)
                }
                detail = "shed=${formatShedSummary()}"
            } else if (code == IncidentCode.STUDIO_OOM || code == IncidentCode.STUDIO_CODEC) {
                // Queue 4 Studio Canary stub: shed heavy video/char ephemerally without altering permanent prefs
                chosenStep = RecoveryStep.STEP_2_LAYER_SHEDDING
                appliedMask = if (code == IncidentCode.STUDIO_OOM) (SHED_CHAR_25D or SHED_WEATHER_FX) else SHED_VIDEO_OES
                applyEphemeralShed(appliedMask)
                healedOk = onStep2LayerShed(appliedMask)
                detail = "studio_canary_shed=${formatShedSummary()}"
            } else {
                // Step 3: LKG Rollback (lkg_config — Tier C keys only)
                chosenStep = RecoveryStep.STEP_3_LKG_ROLLBACK
                handedOffToBreaker = true
                onTripCircuitBreaker("${code.code}:EGL_LKG_ROLLBACK")
                healedOk = onStep3LkgRollback()
                armBanner("${code.code} LKG", snapshot.seq, snapshot.upMs, snapshot.vc)
                detail = "lkg_tier_c_rollback"
            }

            val elapsedMs = (uptimeProvider() - startMs).coerceAtLeast(0L)
            recordHealOutcome(code.code, healedOk, chosenStep.stepNumber, elapsedMs, detail)

            return RecoveryOutcome(
                fp = code,
                step = chosenStep,
                healedOk = healedOk,
                boundedRetryConsumed = retryConsumed,
                handedOffToCircuitBreaker = handedOffToBreaker,
                appliedShedMask = appliedMask,
                elapsedMs = elapsedMs,
                detail = detail
            )
        }
    }

    private val defaultCoordinator = LadderCoordinator()
    private val mainHandlerLazy: Handler? by lazy {
        try {
            Handler(Looper.getMainLooper())
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Pure-JVM Stale Banner Guard (V3.7.5):
     * Enforces vc == currentVersionCode, incidentSeq > ackedIncidentSeq, and 30-min TTL when breaker is OK.
     */
    fun shouldAutoShowRescueBannerPure(
        bannerPending: Boolean,
        incidentSeq: Long,
        incidentUpMs: Long,
        incidentVc: Int,
        ackedIncidentSeq: Long,
        currentVersionCode: Int,
        nowUpMs: Long,
        lastBannerShownUpMs: Long,
        circuitTripped: Boolean,
        safeModeRecovered: Boolean = false,
        safeModeRecordedVc: Int = currentVersionCode,
        safeModeAgeMs: Long = 0L,
        bannerCooldownMs: Long = BANNER_COOLDOWN_MS,
        bannerTtlMs: Long = BANNER_TTL_MS
    ): Boolean {
        val cooldownActive = lastBannerShownUpMs >= 0L && (nowUpMs - lastBannerShownUpMs) < bannerCooldownMs
        if (cooldownActive) return false

        if (bannerPending) {
            if (incidentVc > 0 && incidentVc != currentVersionCode) return false
            if (incidentSeq > 0L && incidentSeq <= ackedIncidentSeq) return false
            val ageMs = if (incidentUpMs >= 0L) (nowUpMs - incidentUpMs).coerceAtLeast(0L) else 0L
            if (incidentUpMs >= 0L && ageMs > bannerTtlMs && !circuitTripped) return false
            return true
        }

        if (safeModeRecovered) {
            if (safeModeRecordedVc > 0 && safeModeRecordedVc != currentVersionCode) return false
            if (safeModeAgeMs > bannerTtlMs && !circuitTripped) return false
            return true
        }

        return false
    }

    /**
     * Pure-JVM classifier detecting unsupported container/parsing errors (e.g. ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED).
     */
    fun isUnsupportedMediaError(errorCodeName: String?, throwable: Throwable? = null): Boolean {
        val upperCode = errorCodeName?.trim()?.uppercase(Locale.US).orEmpty()
        if (upperCode.startsWith("ERROR_CODE_PARSING_") ||
            upperCode.contains("CONTAINER_UNSUPPORTED") ||
            upperCode.contains("MANIFEST_UNSUPPORTED") ||
            upperCode.contains("UNRECOGNIZED_INPUT_FORMAT")
        ) {
            return true
        }
        val clsName = throwable?.javaClass?.simpleName.orEmpty().lowercase(Locale.US)
        val msg = throwable?.message.orEmpty().lowercase(Locale.US)
        return clsName.contains("unrecognizedinputformat") ||
            clsName.contains("parserexception") ||
            msg.contains("error_code_parsing_") ||
            msg.contains("container_unsupported")
    }

    /**
     * Fast < 1 ms Incident Fingerprinter.
     */
    fun classifyIncident(
        failStage: FailStage,
        throwable: Throwable? = null,
        eglErrHex: String = "0x3000",
        glErrHex: String = "0x0",
        thermalStatus: Int = 0,
        errorCodeName: String = ""
    ): IncidentCode {
        if (failStage == FailStage.STUDIO_CANARY) {
            return if (throwable is OutOfMemoryError) IncidentCode.STUDIO_OOM else IncidentCode.STUDIO_CODEC
        }
        if (isUnsupportedMediaError(errorCodeName, throwable)) {
            return IncidentCode.MEDIA_UNSUPPORTED
        }
        if (throwable is OutOfMemoryError || failStage == FailStage.BMP_DECODE) {
            return IncidentCode.BMP_03
        }
        if (thermalStatus >= 3 || failStage == FailStage.THERMAL_GUARD) {
            return IncidentCode.THM_04
        }
        if (failStage == FailStage.VIDEO_DECODE) {
            return IncidentCode.CODEC_01
        }
        if (failStage == FailStage.EGL_INIT ||
            failStage == FailStage.SHADER_COMPILE ||
            (eglErrHex != "0x3000" && eglErrHex != "0x0") ||
            (glErrHex != "0x0" && glErrHex != "0")
        ) {
            return IncidentCode.EGL_02
        }
        val clsName = throwable?.javaClass?.simpleName.orEmpty().lowercase(Locale.US)
        return when {
            clsName.contains("codec") || clsName.contains("playback") || clsName.contains("exo") -> IncidentCode.CODEC_01
            clsName.contains("memory") || clsName.contains("bitmap") -> IncidentCode.BMP_03
            else -> IncidentCode.EGL_02
        }
    }

    /**
     * Pure-JVM testable Pre-Flight Gate (< 2 ms).
     */
    fun evaluatePreFlightPure(inputs: PreFlightInputs): PreFlightResult {
        if (inputs.wantsVideoCodec && inputs.circuitTripped) {
            return PreFlightResult(
                verdict = PreFlightVerdict.FALLBACK_SAFE_STAGE,
                recommendedShedMask = SHED_VIDEO_OES,
                reasonCode = "BREAKER_TRIPPED"
            )
        }
        if (inputs.wantsVideoCodec && !inputs.vaultAssetOk) {
            return PreFlightResult(
                verdict = PreFlightVerdict.FALLBACK_SAFE_STAGE,
                recommendedShedMask = SHED_VIDEO_OES,
                reasonCode = "VAULT_ASSET_MISSING"
            )
        }
        if (inputs.thermalStatus >= 3) {
            return PreFlightResult(
                verdict = PreFlightVerdict.DOWNSCALE_EPHEMERAL,
                recommendedShedMask = SHED_VIDEO_OES or SHED_WEATHER_FX or SHED_CAP_FPS_30,
                reasonCode = "THERMAL_SEVERE"
            )
        }
        if (inputs.lowMemory || inputs.availRamMb < LOW_RAM_PREFLIGHT_MB) {
            val mask = if (inputs.wantsVideoCodec) (SHED_VIDEO_OES or SHED_WEATHER_FX) else SHED_WEATHER_FX
            return PreFlightResult(
                verdict = PreFlightVerdict.DOWNSCALE_EPHEMERAL,
                recommendedShedMask = mask,
                reasonCode = "LOW_RAM_${inputs.availRamMb}MB"
            )
        }
        val isPreviewHolder = (inputs.codecHolder == "MainPreview" || inputs.codecHolder == "HybridGLPreview")
        if (inputs.wantsVideoCodec &&
            inputs.codecHolder != "NONE" &&
            inputs.codecHolder != inputs.desiredOwner &&
            isPreviewHolder
        ) {
            return PreFlightResult(
                verdict = PreFlightVerdict.SOFT_HANDOFF,
                recommendedShedMask = SHED_NONE,
                reasonCode = "PREVIEW_LEASE_HELD"
            )
        }
        return PreFlightResult(
            verdict = PreFlightVerdict.PROCEED,
            recommendedShedMask = SHED_NONE,
            reasonCode = "OK"
        )
    }

    fun evaluatePreFlight(
        context: Context,
        desiredMode: String,
        desiredOwner: String,
        videoRelPath: String
    ): PreFlightResult {
        val appCtx = context.applicationContext
        val wantsVideo = desiredMode == WallpaperPrefs.THEME_USER_VIDEO
        val ramPair = queryAvailRamMbAndLowFlag(appCtx)
        val thermal = queryThermalStatusInt(appCtx)
        val holder = MediaCodecLeaseGuard.getActiveOwner()
        val vaultOk = if (wantsVideo) {
            val f = if (videoRelPath.isNotEmpty()) PatchAssetResolver.resolveLocalFile(appCtx, videoRelPath) else null
            f != null && f.isFile && f.length() > 0L
        } else {
            true
        }
        val result = evaluatePreFlightPure(
            PreFlightInputs(
                availRamMb = ramPair.first,
                lowMemory = ramPair.second,
                thermalStatus = thermal,
                codecHolder = holder,
                desiredOwner = desiredOwner,
                wantsVideoCodec = wantsVideo,
                vaultAssetOk = vaultOk,
                circuitTripped = MediaCodecLeaseGuard.isCircuitTripped()
            )
        )
        if (result.verdict == PreFlightVerdict.DOWNSCALE_EPHEMERAL) {
            defaultCoordinator.applyEphemeralShed(result.recommendedShedMask)
            BlackboxV2Store.recordInfo(
                appCtx,
                "PreFlight",
                "PREFLIGHT_DOWNSCALE",
                "reason=${result.reasonCode} shed=${defaultCoordinator.formatShedSummary()}"
            )
        } else if (result.verdict == PreFlightVerdict.PROCEED) {
            if (defaultCoordinator.tryAutoRestoreIfHealthy(ramPair.first, thermal)) {
                BlackboxV2Store.recordInfo(appCtx, "MedicV2", "EPHEMERAL_AUTO_RESTORED", "ram=${ramPair.first}MB")
            }
        }
        return result
    }

    fun isLayerShed(flag: Int): Boolean = defaultCoordinator.isLayerShed(flag)

    fun getActiveEphemeralShedMask(): Int = defaultCoordinator.getEphemeralShedMask()

    fun getActiveEphemeralSummary(): String = defaultCoordinator.formatShedSummary()

    fun applyThermalEphemeralMitigation(context: Context, thermalStatus: Int) {
        val appCtx = context.applicationContext
        if (thermalStatus >= 3) {
            defaultCoordinator.applyEphemeralShed(SHED_VIDEO_OES or SHED_WEATHER_FX or SHED_CAP_FPS_30)
            UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.THERMAL_MITIGATE)
            BlackboxV2Store.recordInfo(
                appCtx,
                "MedicV2",
                "THERMAL_EPHEMERAL_SHED",
                "thm=${BlackboxV2Store.mapThermalStatusCode(thermalStatus)} shed=${defaultCoordinator.formatShedSummary()}"
            )
        } else {
            val ramPair = queryAvailRamMbAndLowFlag(appCtx)
            if (defaultCoordinator.tryAutoRestoreIfHealthy(ramPair.first, thermalStatus)) {
                BlackboxV2Store.recordInfo(
                    appCtx,
                    "MedicV2",
                    "THERMAL_EPHEMERAL_RESTORED",
                    "thm=${BlackboxV2Store.mapThermalStatusCode(thermalStatus)} ram=${ramPair.first}MB"
                )
            }
        }
    }

    fun handleIncident(
        context: Context,
        code: IncidentCode,
        failStage: FailStage,
        fromMode: String,
        toMode: String,
        eglErr: String = "0x3000",
        glErr: String = "0x0",
        activeSamplers: Int = 0,
        battPct: Int = 50,
        exceptionClass: String = "None",
        onSoftHandoffRebind: (() -> Unit)? = null,
        onEphemeralShedApplied: ((Int) -> Unit)? = null
    ): RecoveryOutcome {
        val appCtx = context.applicationContext
        UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.RESCUE_TRIGGERED)
        val ramPair = queryAvailRamMbAndLowFlag(appCtx)
        val thermalStatus = queryThermalStatusInt(appCtx)
        val snapshot = BlackboxV2Store.FrozenIncidentSnapshot(
            fp = code.code,
            vc = BuildConfig.VERSION_CODE,
            sid = BlackboxV2Store.processSessionId,
            upMs = BlackboxV2Store.currentUptimeMs(),
            seq = BlackboxV2Store.nextSeq(),
            fromMode = fromMode,
            toMode = toMode,
            codecHolder = MediaCodecLeaseGuard.getActiveOwner(),
            eglErr = eglErr,
            glErr = glErr,
            activeSamplers = activeSamplers.coerceIn(0, 8),
            thermal = BlackboxV2Store.mapThermalStatusCode(thermalStatus),
            battPct = battPct.coerceIn(0, 100),
            availRamMb = ramPair.first,
            exceptionClass = exceptionClass,
            failStage = failStage.wireCode
        )

        return defaultCoordinator.executeLadder(
            code = code,
            snapshot = snapshot,
            recordSnapshotBeforeHeal = { snap ->
                BlackboxV2Store.recordIncidentSnapshotBeforeHeal(appCtx, snap)
            },
            recordHealOutcome = { fp, ok, stepNumber, elapsedMs, detail ->
                BlackboxV2Store.recordHealOutcomeSync(appCtx, fp, ok, stepNumber, elapsedMs, detail)
            },
            onStep1SoftHandoff = {
                try {
                    MediaCodecLeaseGuard.releasePreviewLeases("MEDIC_SOFT_HANDOFF")
                    val handler = mainHandlerLazy
                    if (onSoftHandoffRebind != null && handler != null) {
                        handler.postDelayed({
                            try {
                                onSoftHandoffRebind()
                            } catch (_: Throwable) {
                            }
                        }, SOFT_HANDOFF_DELAY_MS)
                        true
                    } else {
                        false
                    }
                } catch (_: Throwable) {
                    false
                }
            },
            onStep2LayerShed = { mask ->
                try {
                    onEphemeralShedApplied?.invoke(mask)
                    true
                } catch (_: Throwable) {
                    false
                }
            },
            onStep3LkgRollback = {
                rollbackTierCToVerifiedLkg(appCtx)
            },
            onStep4SafeFloor = {
                applyTierCSafeFloor25d(appCtx)
            },
            onTripCircuitBreaker = { reason ->
                try {
                    MediaCodecLeaseGuard.recordEngineFailure(appCtx, "MedicV2", reason)
                } catch (_: Throwable) {
                }
            }
        )
    }

    fun shouldShowPostRescueBanner(context: Context): Boolean {
        val appCtx = context.applicationContext
        val ackedSeq = WallpaperPrefs.getAckedIncidentSeq(appCtx)
        val curVc = BuildConfig.VERSION_CODE
        val breakerTripped = MediaCodecLeaseGuard.isCircuitTripped()

        if (defaultCoordinator.isBannerEligible(ackedSeq, curVc, breakerTripped)) {
            return true
        }

        val safeRecovered = SafeModeStateGuard.isSafeModeRecovered(appCtx)
        if (!safeRecovered) {
            if (WallpaperPrefs.getSafeModeSeenEpochMs(appCtx) != 0L) {
                WallpaperPrefs.setSafeModeSeenEpochMs(appCtx, 0L)
            }
            return false
        }

        val recordedVc = WallpaperPrefs.getLastSeenAppVc(appCtx)
        if (recordedVc != 0 && recordedVc != curVc) {
            SafeModeStateGuard.dismissSafeModeBanner(appCtx)
            WallpaperPrefs.setSafeModeSeenEpochMs(appCtx, 0L)
            return false
        }

        val nowEpoch = System.currentTimeMillis()
        var seenEpoch = WallpaperPrefs.getSafeModeSeenEpochMs(appCtx)
        if (seenEpoch <= 0L) {
            seenEpoch = nowEpoch
            WallpaperPrefs.setSafeModeSeenEpochMs(appCtx, seenEpoch)
        }
        val safeAgeMs = (nowEpoch - seenEpoch).coerceAtLeast(0L)
        val showSafe = shouldAutoShowRescueBannerPure(
            bannerPending = false,
            incidentSeq = 0L,
            incidentUpMs = -1L,
            incidentVc = curVc,
            ackedIncidentSeq = ackedSeq,
            currentVersionCode = curVc,
            nowUpMs = BlackboxV2Store.currentUptimeMs(),
            lastBannerShownUpMs = -1L,
            circuitTripped = breakerTripped,
            safeModeRecovered = true,
            safeModeRecordedVc = if (recordedVc > 0) recordedVc else curVc,
            safeModeAgeMs = safeAgeMs
        )
        if (!showSafe && safeAgeMs > BANNER_TTL_MS && !breakerTripped) {
            SafeModeStateGuard.dismissSafeModeBanner(appCtx)
            WallpaperPrefs.setSafeModeSeenEpochMs(appCtx, 0L)
        }
        return showSafe
    }

    fun getPostRescueBannerReason(context: Context): String {
        val v2 = defaultCoordinator.getPendingRescueReason()
        if (v2.isNotEmpty()) return v2
        return SafeModeStateGuard.getSafeModeReason(context).take(48)
    }

    fun markPostRescueBannerShown() {
        defaultCoordinator.markBannerShown()
    }

    fun acknowledgeRescueBanner(context: Context, reasonEvent: String = "USER_ACK") {
        val appCtx = context.applicationContext
        val seqToAck = maxOf(
            defaultCoordinator.getLatestIncidentSeq(),
            BlackboxV2Store.getLastSnapshotCached()?.seq ?: 0L,
            BlackboxV2Store.currentSeq()
        )
        if (seqToAck > 0L) {
            WallpaperPrefs.setAckedIncidentSeq(appCtx, seqToAck)
        }
        WallpaperPrefs.setSafeModeSeenEpochMs(appCtx, 0L)
        defaultCoordinator.dismissBanner()
        SafeModeStateGuard.dismissSafeModeBanner(appCtx)
        BlackboxV2Store.recordInfo(appCtx, "MedicV2", "BANNER_ACKED", "by=$reasonEvent seq=$seqToAck")
    }

    fun notifyRecoveryHealthy(context: Context, event: String = "VIDEO_PLAY_OK") {
        val appCtx = context.applicationContext
        acknowledgeRescueBanner(appCtx, event)
        BlackboxV2Store.recordInfo(appCtx, "MedicV2", event, "recovery_healthy")
    }

    fun dismissPostRescueBanner(context: Context) {
        UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.DISMISS_RESCUE_BANNER)
        acknowledgeRescueBanner(context, "DISMISS_RESCUE_BANNER")
    }

    /**
     * Tier 2 User-Guided Quick Fix: Resets ONLY Tier C volatile render keys to 25d_cyberlab
     * and clears breaker/ephemeral RAM sheds. Tier A (Account/Billing) & Tier B (nira_vault / Smart Dock)
     * are 100% untouched.
     */
    fun resetTierCOnlyByUser(context: Context): Boolean {
        val appCtx = context.applicationContext
        UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.QUICKFIX_RESET_TIERC)
        val ok = applyTierCSafeFloor25d(appCtx)
        defaultCoordinator.clearEphemeralShed()
        acknowledgeRescueBanner(appCtx, "USER_QUICKFIX_RESET_TIERC")
        MediaCodecLeaseGuard.resetCircuitBreaker()
        MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(appCtx, forceNow = true)
        BlackboxV2Store.recordInfo(appCtx, "MedicV2", "USER_QUICKFIX_RESET_TIERC", "mode=25d_cyberlab")
        return ok
    }

    private fun rollbackTierCToVerifiedLkg(appCtx: Context): Boolean {
        return try {
            val res = AtomicConfigStore.readJsonVerified(appCtx, LKG_STORE_FILE)
            val obj = res.json
            val rawMode = obj?.optString("themeMode", WallpaperPrefs.THEME_25D_CYBERLAB)
                ?: WallpaperPrefs.THEME_25D_CYBERLAB
            val rawShow = obj?.optBoolean("showCharacter", true) ?: true
            val rawHud = obj?.optBoolean("videoHudOverlay", false) ?: false
            val rawThemeId = obj?.optString("activeThemeId", ThemeCatalog.THEME_CYBERLAB_25D)
                ?: ThemeCatalog.THEME_CYBERLAB_25D

            val isHybrid = (rawMode == WallpaperPrefs.THEME_USER_VIDEO) && (rawShow || rawHud)
            val targetMode = if (isHybrid) WallpaperPrefs.THEME_25D_CYBERLAB else rawMode
            val targetShow = if (isHybrid) true else rawShow
            val targetHud = if (isHybrid) false else rawHud
            val targetTheme = if (isHybrid) ThemeCatalog.THEME_CYBERLAB_25D else rawThemeId

            // Strict Tier C Wall: write ONLY volatile render keys
            WallpaperPrefs.setActiveThemeMode(appCtx, targetMode)
            WallpaperPrefs.setShowCharacterForMode(appCtx, targetMode, targetShow, syncLegacyKey = true)
            WallpaperPrefs.setVideoHudOverlayEnabled(appCtx, targetHud)
            WallpaperPrefs.setActiveThemeId(appCtx, targetTheme)
            true
        } catch (_: Throwable) {
            applyTierCSafeFloor25d(appCtx)
        }
    }

    private fun applyTierCSafeFloor25d(appCtx: Context): Boolean {
        return try {
            // Strict Tier C Wall: touch ONLY Tier C volatile render keys (Tier A/B untouched 100%)
            WallpaperPrefs.setActiveThemeMode(appCtx, WallpaperPrefs.THEME_25D_CYBERLAB)
            WallpaperPrefs.setShowCharacterForMode(appCtx, WallpaperPrefs.THEME_25D_CYBERLAB, true, syncLegacyKey = true)
            WallpaperPrefs.setVideoHudOverlayEnabled(appCtx, false)
            WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_CYBERLAB_25D)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryAvailRamMbAndLowFlag(appCtx: Context): Pair<Int, Boolean> {
        return try {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return Pair(512, false)
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val mb = (info.availMem / (1024L * 1024L)).toInt().coerceAtLeast(0)
            Pair(mb, info.lowMemory)
        } catch (_: Throwable) {
            Pair(512, false)
        }
    }

    private fun queryThermalStatusInt(appCtx: Context): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        return try {
            val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.currentThermalStatus ?: 0
        } catch (_: Throwable) {
            0
        }
    }
}
// EOF_VERIFIED: EmergencyMedicV2.kt
