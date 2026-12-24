package com.nira.livewallpaper

import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin

/**
 * Queue 5 (V3.6.0 / VC 31) Extensible `25d_rig_9part` Motion & Articulation Specification.
 *
 * - Pure-JVM testable (0 android.* dependencies, 0 network calls).
 * - Defines all 9 canonical articulated parts matching `CharacterManifest.RIG_9PART_SLOTS`:
 *   `hair`, `head_face`, `left_arm`, `right_arm`, `torso`, `neck`, `waist`, `right_leg`, `left_leg`.
 * - Paired with Zero-GC `CharacterRig9PartEvaluator` driven by `ActivityMotionBus` signals
 *   (idle breathing, gyro parallax, charging surge, tap react, unlock greeting, weather wind & audio mood)
 *   while keeping single-sprite `approach_a` / `25d_parallax` characters 100% functional with 0 GC allocations.
 */
data class RigPartMotionConfig(
    val partId: String,
    val swayAmpX: Float,
    val swayAmpY: Float,
    val breathWeight: Float,
    val gyroWeight: Float,
    val springStiffness: Float,
    val springDamping: Float
) {
    fun sanitized(): RigPartMotionConfig {
        return RigPartMotionConfig(
            partId = partId.trim().ifEmpty { "torso" },
            swayAmpX = clampFinite(swayAmpX, 0.0f, MAX_SWAY_AMP_X, 0.004f),
            swayAmpY = clampFinite(swayAmpY, 0.0f, MAX_SWAY_AMP_Y, 0.002f),
            breathWeight = clampFinite(breathWeight, 0.0f, MAX_WEIGHT, 0.5f),
            gyroWeight = clampFinite(gyroWeight, 0.0f, MAX_WEIGHT, 0.5f),
            springStiffness = clampFinite(springStiffness, MIN_STIFFNESS, MAX_STIFFNESS, 52.0f),
            springDamping = clampFinite(springDamping, MIN_DAMPING, MAX_DAMPING, 9.0f)
        )
    }

    fun toJsonObject(): JSONObject {
        val clean = sanitized()
        val obj = JSONObject()
        obj.put("swayAmpX", clean.swayAmpX.toDouble())
        obj.put("swayAmpY", clean.swayAmpY.toDouble())
        obj.put("breathWeight", clean.breathWeight.toDouble())
        obj.put("gyroWeight", clean.gyroWeight.toDouble())
        obj.put("springStiffness", clean.springStiffness.toDouble())
        obj.put("springDamping", clean.springDamping.toDouble())
        return obj
    }

    companion object {
        const val MAX_SWAY_AMP_X = 0.05f
        const val MAX_SWAY_AMP_Y = 0.04f
        const val MAX_WEIGHT = 1.50f
        const val MIN_STIFFNESS = 10.0f
        const val MAX_STIFFNESS = 120.0f
        const val MIN_DAMPING = 2.0f
        const val MAX_DAMPING = 24.0f

        private fun clampFinite(v: Float, lo: Float, hi: Float, fb: Float): Float {
            if (!v.isFinite()) return fb
            return v.coerceIn(lo, hi)
        }

        fun fromJsonObject(obj: JSONObject?, fallback: RigPartMotionConfig): RigPartMotionConfig {
            val base = fallback.sanitized()
            if (obj == null) return base
            return RigPartMotionConfig(
                partId = base.partId,
                swayAmpX = obj.optDouble("swayAmpX", base.swayAmpX.toDouble()).toFloat(),
                swayAmpY = obj.optDouble("swayAmpY", base.swayAmpY.toDouble()).toFloat(),
                breathWeight = obj.optDouble("breathWeight", base.breathWeight.toDouble()).toFloat(),
                gyroWeight = obj.optDouble("gyroWeight", base.gyroWeight.toDouble()).toFloat(),
                springStiffness = obj.optDouble("springStiffness", base.springStiffness.toDouble()).toFloat(),
                springDamping = obj.optDouble("springDamping", base.springDamping.toDouble()).toFloat()
            ).sanitized()
        }
    }
}

data class CharacterRig9PartSpec(
    val rigStandard: String = RIG_STANDARD_9PART,
    val enabled: Boolean = true,
    val globalMotionScale: Float = 1.0f,
    val hair: RigPartMotionConfig = defaultPart(PART_HAIR),
    val headFace: RigPartMotionConfig = defaultPart(PART_HEAD_FACE),
    val leftArm: RigPartMotionConfig = defaultPart(PART_LEFT_ARM),
    val rightArm: RigPartMotionConfig = defaultPart(PART_RIGHT_ARM),
    val torso: RigPartMotionConfig = defaultPart(PART_TORSO),
    val neck: RigPartMotionConfig = defaultPart(PART_NECK),
    val waist: RigPartMotionConfig = defaultPart(PART_WAIST),
    val rightLeg: RigPartMotionConfig = defaultPart(PART_RIGHT_LEG),
    val leftLeg: RigPartMotionConfig = defaultPart(PART_LEFT_LEG)
) {
    fun sanitized(): CharacterRig9PartSpec {
        val safeStd = rigStandard.trim().lowercase().takeIf {
            it == RIG_STANDARD_9PART || it == RIG_STANDARD_HUMANOID_V1
        } ?: RIG_STANDARD_9PART
        val safeScale = if (globalMotionScale.isFinite()) globalMotionScale.coerceIn(0.0f, 1.50f) else 1.0f
        return CharacterRig9PartSpec(
            rigStandard = safeStd,
            enabled = enabled,
            globalMotionScale = safeScale,
            hair = hair.sanitized(),
            headFace = headFace.sanitized(),
            leftArm = leftArm.sanitized(),
            rightArm = rightArm.sanitized(),
            torso = torso.sanitized(),
            neck = neck.sanitized(),
            waist = waist.sanitized(),
            rightLeg = rightLeg.sanitized(),
            leftLeg = leftLeg.sanitized()
        )
    }

    fun partAt(index: Int): RigPartMotionConfig {
        return when (index) {
            IDX_HAIR -> hair
            IDX_HEAD_FACE -> headFace
            IDX_LEFT_ARM -> leftArm
            IDX_RIGHT_ARM -> rightArm
            IDX_TORSO -> torso
            IDX_NECK -> neck
            IDX_WAIST -> waist
            IDX_RIGHT_LEG -> rightLeg
            else -> leftLeg
        }
    }

    fun allParts(): List<RigPartMotionConfig> = listOf(
        hair, headFace, leftArm, rightArm, torso, neck, waist, rightLeg, leftLeg
    )

    fun toJsonObject(): JSONObject {
        val clean = sanitized()
        val obj = JSONObject()
        obj.put("schemaVersion", SCHEMA_VERSION)
        obj.put("rigStandard", clean.rigStandard)
        obj.put("enabled", clean.enabled)
        obj.put("globalMotionScale", clean.globalMotionScale.toDouble())
        val partsObj = JSONObject()
        partsObj.put(PART_HAIR, clean.hair.toJsonObject())
        partsObj.put(PART_HEAD_FACE, clean.headFace.toJsonObject())
        partsObj.put(PART_LEFT_ARM, clean.leftArm.toJsonObject())
        partsObj.put(PART_RIGHT_ARM, clean.rightArm.toJsonObject())
        partsObj.put(PART_TORSO, clean.torso.toJsonObject())
        partsObj.put(PART_NECK, clean.neck.toJsonObject())
        partsObj.put(PART_WAIST, clean.waist.toJsonObject())
        partsObj.put(PART_RIGHT_LEG, clean.rightLeg.toJsonObject())
        partsObj.put(PART_LEFT_LEG, clean.leftLeg.toJsonObject())
        obj.put("parts", partsObj)
        return obj
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val RIG_STANDARD_9PART = "25d_rig_9part"
        const val RIG_STANDARD_HUMANOID_V1 = "humanoid_v1"

        const val PART_HAIR = "hair"
        const val PART_HEAD_FACE = "head_face"
        const val PART_LEFT_ARM = "left_arm"
        const val PART_RIGHT_ARM = "right_arm"
        const val PART_TORSO = "torso"
        const val PART_NECK = "neck"
        const val PART_WAIST = "waist"
        const val PART_RIGHT_LEG = "right_leg"
        const val PART_LEFT_LEG = "left_leg"

        const val IDX_HAIR = 0
        const val IDX_HEAD_FACE = 1
        const val IDX_LEFT_ARM = 2
        const val IDX_RIGHT_ARM = 3
        const val IDX_TORSO = 4
        const val IDX_NECK = 5
        const val IDX_WAIST = 6
        const val IDX_RIGHT_LEG = 7
        const val IDX_LEFT_LEG = 8
        const val PART_COUNT = 9

        val CANONICAL_PART_IDS: List<String> = listOf(
            PART_HAIR,
            PART_HEAD_FACE,
            PART_LEFT_ARM,
            PART_RIGHT_ARM,
            PART_TORSO,
            PART_NECK,
            PART_WAIST,
            PART_RIGHT_LEG,
            PART_LEFT_LEG
        )

        fun defaultPart(partId: String): RigPartMotionConfig {
            return when (partId) {
                PART_HAIR -> RigPartMotionConfig(PART_HAIR, 0.0110f, 0.0035f, 0.85f, 1.25f, 44.0f, 7.2f)
                PART_HEAD_FACE -> RigPartMotionConfig(PART_HEAD_FACE, 0.0045f, 0.0030f, 0.90f, 1.15f, 58.0f, 9.8f)
                PART_LEFT_ARM -> RigPartMotionConfig(PART_LEFT_ARM, 0.0060f, 0.0025f, 0.72f, 0.82f, 50.0f, 8.6f)
                PART_RIGHT_ARM -> RigPartMotionConfig(PART_RIGHT_ARM, 0.0060f, 0.0025f, 0.72f, 0.82f, 50.0f, 8.6f)
                PART_TORSO -> RigPartMotionConfig(PART_TORSO, 0.0030f, 0.0045f, 1.00f, 0.75f, 64.0f, 11.0f)
                PART_NECK -> RigPartMotionConfig(PART_NECK, 0.0025f, 0.0020f, 0.80f, 0.92f, 62.0f, 10.5f)
                PART_WAIST -> RigPartMotionConfig(PART_WAIST, 0.0022f, 0.0018f, 0.45f, 0.50f, 70.0f, 12.0f)
                PART_RIGHT_LEG -> RigPartMotionConfig(PART_RIGHT_LEG, 0.0008f, 0.0006f, 0.12f, 0.20f, 85.0f, 14.0f)
                else -> RigPartMotionConfig(PART_LEFT_LEG, 0.0008f, 0.0006f, 0.12f, 0.20f, 85.0f, 14.0f)
            }
        }

        fun defaultSpec(): CharacterRig9PartSpec = CharacterRig9PartSpec()

        fun fromJsonObject(
            obj: JSONObject?,
            fallback: CharacterRig9PartSpec = defaultSpec()
        ): CharacterRig9PartSpec {
            val base = fallback.sanitized()
            if (obj == null) return base
            val partsObj = obj.optJSONObject("parts")
            return CharacterRig9PartSpec(
                rigStandard = obj.optString("rigStandard", base.rigStandard),
                enabled = obj.optBoolean("enabled", base.enabled),
                globalMotionScale = obj.optDouble("globalMotionScale", base.globalMotionScale.toDouble()).toFloat(),
                hair = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_HAIR), base.hair),
                headFace = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_HEAD_FACE), base.headFace),
                leftArm = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_LEFT_ARM), base.leftArm),
                rightArm = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_RIGHT_ARM), base.rightArm),
                torso = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_TORSO), base.torso),
                neck = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_NECK), base.neck),
                waist = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_WAIST), base.waist),
                rightLeg = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_RIGHT_LEG), base.rightLeg),
                leftLeg = RigPartMotionConfig.fromJsonObject(partsObj?.optJSONObject(PART_LEFT_LEG), base.leftLeg)
            ).sanitized()
        }

        /**
         * Backwards-compatible reader for `character.json`.
         * Legacy manifests lacking a `rig9Part` object seamlessly inherit [fallback].
         */
        fun parseFromCharacterJson(
            root: JSONObject?,
            fallback: CharacterRig9PartSpec = defaultSpec()
        ): CharacterRig9PartSpec {
            if (root == null) return fallback.sanitized()
            val rigObj = root.optJSONObject("rig9Part") ?: return fallback.sanitized()
            return fromJsonObject(rigObj, fallback)
        }
    }
}

/**
 * Strictly Zero-GC Per-Frame `25d_rig_9part` Pose Evaluator wired to `ActivityMotionBus`.
 *
 * - All buffers (`partOffsetX`, `partOffsetY`, `partVelX`, `partVelY`) are pre-allocated once on construction.
 * - Produces both full 9-part articulated pose channels AND backward-compatible projection multipliers
 *   (`effectiveBreathMult`, `effectiveHairSwayMult`, `effectiveClothSwayMult`, `effectiveSpringOffsetX`,
 *   `effectiveSpringOffsetY`) so single-sprite `approach_a` / `25d_parallax` characters benefit immediately
 *   with strictly 0 heap allocations on the GL render thread.
 */
class CharacterRig9PartEvaluator {
    val partOffsetX = FloatArray(CharacterRig9PartSpec.PART_COUNT)
    val partOffsetY = FloatArray(CharacterRig9PartSpec.PART_COUNT)
    private val partVelX = FloatArray(CharacterRig9PartSpec.PART_COUNT)
    private val partVelY = FloatArray(CharacterRig9PartSpec.PART_COUNT)

    var effectiveBreathMult: Float = 1.0f
        private set
    var effectiveHairSwayMult: Float = 1.0f
        private set
    var effectiveClothSwayMult: Float = 1.0f
        private set
    var effectiveSpringOffsetX: Float = 0.0f
        private set
    var effectiveSpringOffsetY: Float = 0.0f
        private set

    fun reset() {
        for (i in 0 until CharacterRig9PartSpec.PART_COUNT) {
            partOffsetX[i] = 0.0f
            partOffsetY[i] = 0.0f
            partVelX[i] = 0.0f
            partVelY[i] = 0.0f
        }
        effectiveBreathMult = 1.0f
        effectiveHairSwayMult = 1.0f
        effectiveClothSwayMult = 1.0f
        effectiveSpringOffsetX = 0.0f
        effectiveSpringOffsetY = 0.0f
    }

    /**
     * Convenience Zero-GC entry point reading directly from `ActivityMotionBus.state`.
     */
    fun updateFromMotionState(
        spec: CharacterRig9PartSpec,
        elapsedSec: Float,
        dtSec: Float,
        gyroX: Float,
        gyroY: Float,
        motionState: ActivityMotionState
    ) {
        update(
            spec = spec,
            elapsedSec = elapsedSec,
            dtSec = dtSec,
            gyroX = gyroX,
            gyroY = gyroY,
            windSwayStrength = motionState.windSwayStrength,
            energyPulseGain = motionState.energyPulseGain,
            moodCalmFactor = motionState.moodCalmFactor,
            chargingSurgeProgress = motionState.chargingSurgeProgress,
            tapPulse = motionState.tapPulse,
            unlockWakePulse = motionState.unlockWakePulse,
            audioPulse = motionState.audioPulse
        )
    }

    /**
     * Pure-JVM Zero-GC per-frame rig spring solver.
     */
    fun update(
        spec: CharacterRig9PartSpec,
        elapsedSec: Float,
        dtSec: Float,
        gyroX: Float,
        gyroY: Float,
        windSwayStrength: Float,
        energyPulseGain: Float,
        moodCalmFactor: Float,
        chargingSurgeProgress: Float,
        tapPulse: Float,
        unlockWakePulse: Float,
        audioPulse: Float
    ) {
        if (!spec.enabled || spec.globalMotionScale <= 0.001f) {
            reset()
            return
        }
        val dt = dtSec.coerceIn(0.001f, 0.05f)
        val calmDamp = (1.0f - moodCalmFactor.coerceIn(0.0f, 1.0f) * 0.42f).coerceIn(0.45f, 1.0f)
        val scale = spec.globalMotionScale.coerceIn(0.0f, 1.50f) * calmDamp
        val wind = windSwayStrength.coerceIn(0.50f, 2.20f)
        val pulseBoost = 1.0f +
            chargingSurgeProgress.coerceIn(0.0f, 1.0f) * 0.42f +
            tapPulse.coerceIn(0.0f, 1.0f) * 0.25f +
            unlockWakePulse.coerceIn(0.0f, 1.0f) * 0.30f +
            audioPulse.coerceIn(0.0f, 1.0f) * 0.28f

        val breathWave = sin(elapsedSec * 1.45f)
        val windWave = sin(elapsedSec * (1.85f * wind))
        val altWave = cos(elapsedSec * (1.35f * wind))

        for (i in 0 until CharacterRig9PartSpec.PART_COUNT) {
            val p = spec.partAt(i)
            val phaseShift = i * 0.55f
            val waveX = if (i % 2 == 0) sin(elapsedSec * 1.65f + phaseShift) else cos(elapsedSec * 1.50f + phaseShift)
            val targetX = (waveX * p.swayAmpX * wind * pulseBoost + gyroX * 0.012f * p.gyroWeight) * scale
            val targetY = (breathWave * p.swayAmpY * p.breathWeight +
                gyroY * 0.008f * p.gyroWeight +
                unlockWakePulse * 0.006f * p.breathWeight +
                tapPulse * 0.005f * p.breathWeight) * scale

            val stiff = p.springStiffness.coerceIn(10.0f, 120.0f)
            val damp = p.springDamping.coerceIn(2.0f, 24.0f)
            val accX = (targetX - partOffsetX[i]) * stiff - partVelX[i] * damp
            val accY = (targetY - partOffsetY[i]) * stiff - partVelY[i] * damp
            partVelX[i] += accX * dt
            partVelY[i] += accY * dt
            partOffsetX[i] = (partOffsetX[i] + partVelX[i] * dt).coerceIn(-0.08f, 0.08f)
            partOffsetY[i] = (partOffsetY[i] + partVelY[i] * dt).coerceIn(-0.06f, 0.06f)
        }

        // Project 9-part rig state onto single-sprite 2.5D shader controls cleanly
        val energyFactor = energyPulseGain.coerceIn(0.85f, 2.15f)
        effectiveBreathMult = (spec.torso.breathWeight * scale * (1.0f + 0.12f * chargingSurgeProgress))
            .coerceIn(0.50f, 1.65f)
        effectiveHairSwayMult = ((spec.hair.swayAmpX / 0.0110f) * scale * (0.90f + 0.10f * energyFactor))
            .coerceIn(0.40f, 1.85f)
        val armAvg = (spec.leftArm.swayAmpX + spec.rightArm.swayAmpX) * 0.5f
        effectiveClothSwayMult = ((armAvg / 0.0060f) * scale * (0.92f + 0.08f * altWave * 0.25f + 0.08f * windWave * 0.25f))
            .coerceIn(0.40f, 1.75f)
        effectiveSpringOffsetX = (partOffsetX[CharacterRig9PartSpec.IDX_HEAD_FACE] * 0.65f +
            partOffsetX[CharacterRig9PartSpec.IDX_TORSO] * 0.35f).coerceIn(-0.04f, 0.04f)
        effectiveSpringOffsetY = (partOffsetY[CharacterRig9PartSpec.IDX_HEAD_FACE] * 0.60f +
            partOffsetY[CharacterRig9PartSpec.IDX_NECK] * 0.40f).coerceIn(-0.03f, 0.03f)
    }
}
// EOF_VERIFIED: CharacterRig9PartSpec.kt
