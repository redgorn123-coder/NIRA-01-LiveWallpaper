package com.nira.livewallpaper

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import java.io.File

/**
 * Queue 4A Studio Canary Guard (V3.5.8 / VC 29 — Dual-Blackbox V2 Integration).
 *
 * - Runs deterministic Pre-Flight RAM & Thermal checks via EmergencyMedicV2 before heavy Studio
 *   bitmap decode, ML Kit Subject Segmentation, and pre-blur/export stages.
 * - Traps OutOfMemoryError / runtime failures, reports `NIRA-STUDIO-OOM` through
 *   `EmergencyMedicV2.studioCanary`, recycles working Bitmaps, and deterministically purges
 *   `custom_studio_staging/` temporary artifacts with zero crashes and zero Tier B vault loss.
 * - Pure-JVM testable pre-flight and staging cleanup primitives (100% Offline, Zero-PII).
 */
object StudioCanaryGuard {

    const val STAGING_ROOT_NAME = "custom_studio_staging"
    const val MIN_SAFE_RAM_MB = EmergencyMedicV2.LOW_RAM_PREFLIGHT_MB // 320 MB
    const val DOWNSCALE_RAM_MB = 448
    const val MAX_CUTOUT_TIMEOUT_MS = 15_000L
    const val MAX_DIM_NORMAL = 1600
    const val MAX_DIM_CONSTRAINED = 1080
    const val MAX_DIM_LOW_RAM_FLOOR = 720

    enum class StudioStage(val wireCode: String) {
        PICK_DECODE("PICK_DECODE"),
        AI_CUTOUT("AI_CUTOUT"),
        BLUR_EXPORT("BLUR_EXPORT"),
        VIDEO_TRANSFORM("VIDEO_TRANSFORM")
    }

    enum class StudioPreflightVerdict(val wireCode: String) {
        PROCEED("PROCEED"),
        DOWNSCALE_SAFE("DOWNSCALE_SAFE"),
        REJECT_LOW_RAM("REJECT_LOW_RAM"),
        REJECT_THERMAL("REJECT_THERMAL")
    }

    data class StudioPreflightInputs(
        val availRamMb: Int,
        val lowMemory: Boolean,
        val thermalStatus: Int,
        val stage: StudioStage
    )

    data class StudioPreflightDecision(
        val verdict: StudioPreflightVerdict,
        val recommendedMaxDim: Int,
        val allowAiCutout: Boolean,
        val reasonCode: String
    ) {
        val canProceed: Boolean
            get() = verdict == StudioPreflightVerdict.PROCEED || verdict == StudioPreflightVerdict.DOWNSCALE_SAFE
    }

    data class GuardedPureOutcome(
        val success: Boolean,
        val oomTrapped: Boolean,
        val incidentCode: String,
        val stagingFilesCleaned: Int,
        val errorClass: String
    )

    /**
     * Pure-JVM testable Pre-Flight Gate backed by EmergencyMedicV2.evaluatePreFlightPure().
     */
    fun evaluatePreFlightPure(inputs: StudioPreflightInputs): StudioPreflightDecision {
        val basePreFlight = EmergencyMedicV2.evaluatePreFlightPure(
            EmergencyMedicV2.PreFlightInputs(
                availRamMb = inputs.availRamMb,
                lowMemory = inputs.lowMemory,
                thermalStatus = inputs.thermalStatus,
                codecHolder = "NONE",
                desiredOwner = "PhotoStudio",
                wantsVideoCodec = false,
                vaultAssetOk = true,
                circuitTripped = false
            )
        )
        if (inputs.thermalStatus >= 3 || basePreFlight.reasonCode == "THERMAL_SEVERE") {
            return StudioPreflightDecision(
                verdict = StudioPreflightVerdict.REJECT_THERMAL,
                recommendedMaxDim = MAX_DIM_CONSTRAINED,
                allowAiCutout = false,
                reasonCode = "STUDIO_THERMAL_SEVERE"
            )
        }
        if (inputs.lowMemory || inputs.availRamMb < MIN_SAFE_RAM_MB) {
            return StudioPreflightDecision(
                verdict = StudioPreflightVerdict.REJECT_LOW_RAM,
                recommendedMaxDim = MAX_DIM_LOW_RAM_FLOOR,
                allowAiCutout = false,
                reasonCode = "STUDIO_LOW_RAM_${inputs.availRamMb.coerceAtLeast(0)}MB"
            )
        }
        if (inputs.availRamMb < DOWNSCALE_RAM_MB) {
            return StudioPreflightDecision(
                verdict = StudioPreflightVerdict.DOWNSCALE_SAFE,
                recommendedMaxDim = MAX_DIM_CONSTRAINED,
                allowAiCutout = inputs.stage != StudioStage.AI_CUTOUT || inputs.availRamMb >= MIN_SAFE_RAM_MB,
                reasonCode = "STUDIO_CONSTRAINED_RAM_${inputs.availRamMb}MB"
            )
        }
        return StudioPreflightDecision(
            verdict = StudioPreflightVerdict.PROCEED,
            recommendedMaxDim = MAX_DIM_NORMAL,
            allowAiCutout = true,
            reasonCode = "OK"
        )
    }

    fun evaluatePreFlight(context: Context, stage: StudioStage): StudioPreflightDecision {
        val appCtx = context.applicationContext
        val ramPair = queryAvailRamMbAndLowFlag(appCtx)
        val thermal = queryThermalStatusInt(appCtx)
        val decision = evaluatePreFlightPure(
            StudioPreflightInputs(
                availRamMb = ramPair.first,
                lowMemory = ramPair.second,
                thermalStatus = thermal,
                stage = stage
            )
        )
        if (decision.verdict != StudioPreflightVerdict.PROCEED) {
            BlackboxV2Store.recordInfo(
                appCtx,
                "StudioCanary",
                "STUDIO_PREFLIGHT_${decision.verdict.wireCode}",
                "stage=${stage.wireCode} reason=${decision.reasonCode} maxDim=${decision.recommendedMaxDim}"
            )
        }
        return decision
    }

    /**
     * Pure-JVM testable staging directory sweeper. Deletes ONLY `filesDir/custom_studio_staging/`
     * and never touches Tier B `nira_vault/`.
     */
    fun cleanupStagingDir(filesDir: File): Int {
        val stagingDir = File(filesDir, STAGING_ROOT_NAME)
        if (!stagingDir.exists()) return 0
        val fileCount = countFilesRecursive(stagingDir)
        return try {
            if (stagingDir.deleteRecursively()) fileCount else 0
        } catch (_: Throwable) {
            0
        }
    }

    fun cleanupStagingDir(context: Context): Int {
        return cleanupStagingDir(context.applicationContext.filesDir)
    }

    fun recycleBitmapsSafe(bitmaps: List<Bitmap?>) {
        for (bmp in bitmaps) {
            if (bmp != null) {
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Throwable) {
                }
            }
        }
    }

    /**
     * Reports Studio OOM / fatal processing errors via EmergencyMedicV2.studioCanary (`NIRA-STUDIO-OOM`),
     * recycles temporary Bitmaps, and sweeps `custom_studio_staging/`.
     */
    fun handleStudioFailure(
        context: Context,
        stage: StudioStage,
        throwable: Throwable,
        workingBitmaps: List<Bitmap?> = emptyList()
    ): EmergencyMedicV2.RecoveryOutcome {
        val appCtx = context.applicationContext
        recycleBitmapsSafe(workingBitmaps)
        val cleaned = cleanupStagingDir(appCtx)
        val ramPair = queryAvailRamMbAndLowFlag(appCtx)
        val isOom = (throwable is OutOfMemoryError) ||
            (throwable.cause is OutOfMemoryError) ||
            throwable.javaClass.simpleName.contains("OutOfMemory", ignoreCase = true)
        BlackboxV2Store.recordInfo(
            appCtx,
            "StudioCanary",
            if (isOom) "STUDIO_OOM_TRAPPED" else "STUDIO_STAGE_ABORTED",
            "stage=${stage.wireCode} ram=${ramPair.first}MB cleaned=$cleaned err=${throwable.javaClass.simpleName}"
        )
        return if (isOom) {
            EmergencyMedicV2.studioCanary.reportStudioOom(
                context = appCtx,
                availRamMb = ramPair.first,
                detailStage = stage.wireCode
            )
        } else {
            EmergencyMedicV2.handleIncident(
                context = appCtx,
                code = EmergencyMedicV2.IncidentCode.STUDIO_OOM,
                failStage = EmergencyMedicV2.FailStage.STUDIO_CANARY,
                fromMode = "studio_${stage.wireCode.lowercase()}",
                toMode = "25d_cyberlab",
                eglErr = "0x3000",
                glErr = "0x0",
                activeSamplers = 0,
                battPct = 50,
                exceptionClass = throwable.javaClass.simpleName
            )
        }
    }

    /**
     * Reports hardware encoder / Media3 Transformer failures via EmergencyMedicV2.studioCanary
     * (`NIRA-STUDIO-CODEC`), recycles temporary Bitmaps, and deterministically purges `custom_studio_staging/`.
     */
    fun handleStudioCodecFailure(
        context: Context,
        stage: StudioStage,
        throwable: Throwable,
        codecHolder: String = "Transformer",
        workingBitmaps: List<Bitmap?> = emptyList()
    ): EmergencyMedicV2.RecoveryOutcome {
        val appCtx = context.applicationContext
        recycleBitmapsSafe(workingBitmaps)
        val cleaned = cleanupStagingDir(appCtx)
        val ramPair = queryAvailRamMbAndLowFlag(appCtx)
        BlackboxV2Store.recordInfo(
            appCtx,
            "StudioCanary",
            "STUDIO_CODEC_ABORTED",
            "stage=${stage.wireCode} holder=$codecHolder ram=${ramPair.first}MB cleaned=$cleaned err=${throwable.javaClass.simpleName}"
        )
        return EmergencyMedicV2.studioCanary.reportStudioCodecFailure(
            context = appCtx,
            errorClass = throwable.javaClass.simpleName,
            codecHolder = codecHolder
        )
    }

    /**
     * Pure-JVM testable guarded execution helper verifying deterministic OOM trap + temp staging sweep.
     */
    fun runGuardedPure(
        filesDir: File,
        inputs: StudioPreflightInputs,
        block: () -> Unit
    ): GuardedPureOutcome {
        val preFlight = evaluatePreFlightPure(inputs)
        if (!preFlight.canProceed) {
            val cleaned = cleanupStagingDir(filesDir)
            val code = if (inputs.stage == StudioStage.VIDEO_TRANSFORM && preFlight.verdict == StudioPreflightVerdict.REJECT_THERMAL) {
                EmergencyMedicV2.IncidentCode.STUDIO_CODEC.code
            } else {
                EmergencyMedicV2.IncidentCode.STUDIO_OOM.code
            }
            return GuardedPureOutcome(
                success = false,
                oomTrapped = preFlight.verdict == StudioPreflightVerdict.REJECT_LOW_RAM,
                incidentCode = code,
                stagingFilesCleaned = cleaned,
                errorClass = preFlight.reasonCode
            )
        }
        return try {
            block()
            GuardedPureOutcome(
                success = true,
                oomTrapped = false,
                incidentCode = "OK",
                stagingFilesCleaned = 0,
                errorClass = "None"
            )
        } catch (t: Throwable) {
            val cleaned = cleanupStagingDir(filesDir)
            val isOom = (t is OutOfMemoryError) || (t.cause is OutOfMemoryError)
            val code = if (isOom) {
                EmergencyMedicV2.IncidentCode.STUDIO_OOM.code
            } else if (inputs.stage == StudioStage.VIDEO_TRANSFORM) {
                EmergencyMedicV2.IncidentCode.STUDIO_CODEC.code
            } else {
                EmergencyMedicV2.IncidentCode.STUDIO_OOM.code
            }
            GuardedPureOutcome(
                success = false,
                oomTrapped = isOom,
                incidentCode = code,
                stagingFilesCleaned = cleaned,
                errorClass = t.javaClass.simpleName
            )
        }
    }

    private fun countFilesRecursive(dir: File): Int {
        if (!dir.exists()) return 0
        if (dir.isFile) return 1
        var total = 0
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (c in children) {
                if (c.isDirectory) stack.add(c) else if (c.isFile) total++
            }
        }
        return total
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
// EOF_VERIFIED: StudioCanaryGuard.kt
