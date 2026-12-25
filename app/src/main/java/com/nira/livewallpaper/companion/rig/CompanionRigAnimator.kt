package com.nira.livewallpaper.companion.rig

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Walk-First MVP 7 Companion States (Queue 5B • V3.6.1 / VC 32).
 * Strictly scoped to Walk-First MVP (0 parked-backlog states).
 */
enum class CompanionState {
    IDLE,
    WALK,
    SIT,
    SLEEP,
    DRAG,
    FALL,
    TAP_REACT
}

/**
 * Eye expression indices mapped into the companion rig atlas UV table.
 */
object CompanionEyeExpr {
    const val OPEN = 0
    const val BLINK = 1
    const val WINK = 2
    const val SLEEP = 3
}

/**
 * Canonical 16-part cutout rig bone/part indices (strictly <= MAX_QUADS = 24).
 * Preserves NIRA 01's asymmetric anatomy:
 * - Left arm (`PART_ARM_L_UPPER`, `PART_ARM_L_LOWER`) = Cyborg prosthetic arm
 * - Right leg (`PART_LEG_R_UPPER`, `PART_LEG_R_LOWER`) = Cyborg prosthetic leg
 */
object CompanionRigParts {
    const val PART_HAIR_BACK = 0
    const val PART_LEG_R_UPPER = 1
    const val PART_LEG_R_LOWER = 2
    const val PART_LEG_L_UPPER = 3
    const val PART_LEG_L_LOWER = 4
    const val PART_ARM_R_UPPER = 5
    const val PART_ARM_R_LOWER = 6
    const val PART_TORSO = 7
    const val PART_HEAD = 8
    const val PART_FACE_EYES = 9
    const val PART_HAIR_FRONT = 10
    const val PART_HAIR_SIDE_L = 11
    const val PART_HAIR_SIDE_R = 12
    const val PART_ARM_L_UPPER = 13
    const val PART_ARM_L_LOWER = 14
    const val PART_ZZZ_PROP = 15

    const val PART_COUNT = 16

    /**
     * Draw order when facing right (`facing >= 0f`):
     * Right limbs draw behind torso; left cyborg arm & left hair side draw in foreground.
     */
    val DRAW_ORDER_FACING_RIGHT: IntArray = intArrayOf(
        PART_HAIR_BACK,
        PART_ARM_R_UPPER,
        PART_ARM_R_LOWER,
        PART_LEG_R_UPPER,
        PART_LEG_R_LOWER,
        PART_LEG_L_UPPER,
        PART_LEG_L_LOWER,
        PART_TORSO,
        PART_HEAD,
        PART_FACE_EYES,
        PART_HAIR_FRONT,
        PART_HAIR_SIDE_R,
        PART_HAIR_SIDE_L,
        PART_ARM_L_UPPER,
        PART_ARM_L_LOWER,
        PART_ZZZ_PROP
    )

    /**
     * Draw order when facing left (`facing < 0f`):
     * Z-order swaps front/back limbs WITHOUT horizontal X-flip so NIRA 01's asymmetric
     * left cyborg arm and right cyborg leg stay 100% anatomically accurate.
     */
    val DRAW_ORDER_FACING_LEFT: IntArray = intArrayOf(
        PART_HAIR_BACK,
        PART_ARM_L_UPPER,
        PART_ARM_L_LOWER,
        PART_LEG_L_UPPER,
        PART_LEG_L_LOWER,
        PART_LEG_R_UPPER,
        PART_LEG_R_LOWER,
        PART_TORSO,
        PART_HEAD,
        PART_FACE_EYES,
        PART_HAIR_FRONT,
        PART_HAIR_SIDE_L,
        PART_HAIR_SIDE_R,
        PART_ARM_R_UPPER,
        PART_ARM_R_LOWER,
        PART_ZZZ_PROP
    )

    fun partName(index: Int): String = when (index) {
        PART_HAIR_BACK -> "Hair_Back"
        PART_LEG_R_UPPER -> "Leg_R_Upper"
        PART_LEG_R_LOWER -> "Leg_R_Lower"
        PART_LEG_L_UPPER -> "Leg_L_Upper"
        PART_LEG_L_LOWER -> "Leg_L_Lower"
        PART_ARM_R_UPPER -> "Arm_R_Upper"
        PART_ARM_R_LOWER -> "Arm_R_Lower"
        PART_TORSO -> "Torso"
        PART_HEAD -> "Head"
        PART_FACE_EYES -> "Face_Eyes"
        PART_HAIR_FRONT -> "Hair_Front"
        PART_HAIR_SIDE_L -> "Hair_Side_L"
        PART_HAIR_SIDE_R -> "Hair_Side_R"
        PART_ARM_L_UPPER -> "Arm_L_Upper"
        PART_ARM_L_LOWER -> "Arm_L_Lower"
        PART_ZZZ_PROP -> "Zzz_Prop"
        else -> "Unknown"
    }
}

/**
 * Unconditionally bounded damped harmonic spring bone for hair & secondary motion.
 * - Strict dt clamping in `[0.001f, 0.033f]` with 2x sub-stepping for stiff springs.
 * - Zero NaN/Infinity guarantees under arbitrary impulse or dt spikes.
 * - Angle strictly clamped within `[-maxAngleDeg, +maxAngleDeg]`.
 */
class SpringBone(
    var stiffness: Float,
    var damping: Float,
    var maxAngleDeg: Float
) {
    companion object {
        const val MIN_DT_SEC = 0.001f
        const val MAX_DT_SEC = 0.033f
        private const val MAX_VELOCITY_DEG_PER_SEC = 2400f
    }

    var angleDeg: Float = 0f
        private set
    var velocityDegPerSec: Float = 0f
        private set

    fun configure(newStiffness: Float, newDamping: Float, newMaxAngleDeg: Float) {
        if (newStiffness.isFinite() && newStiffness > 0f) stiffness = newStiffness
        if (newDamping.isFinite() && newDamping >= 0f) damping = newDamping
        if (newMaxAngleDeg.isFinite() && newMaxAngleDeg > 0f) maxAngleDeg = newMaxAngleDeg
        angleDeg = angleDeg.coerceIn(-maxAngleDeg, maxAngleDeg)
    }

    fun reset() {
        angleDeg = 0f
        velocityDegPerSec = 0f
    }

    fun update(dtSec: Float, targetAngleDeg: Float = 0f, externalAccelDegPerSec2: Float = 0f): Float {
        val safeMax = if (maxAngleDeg.isFinite() && maxAngleDeg > 0f) maxAngleDeg else 1f
        val safeStiff = if (stiffness.isFinite() && stiffness > 0f) stiffness else 80f
        val safeDamp = if (damping.isFinite() && damping >= 0f) damping else 10f
        val safeTarget = if (targetAngleDeg.isFinite()) targetAngleDeg.coerceIn(-safeMax, safeMax) else 0f
        val safeExt = if (externalAccelDegPerSec2.isFinite()) {
            externalAccelDegPerSec2.coerceIn(-8000f, 8000f)
        } else {
            0f
        }

        val clampedDt = if (dtSec.isFinite()) dtSec.coerceIn(MIN_DT_SEC, MAX_DT_SEC) else MIN_DT_SEC
        val subDt = clampedDt * 0.5f

        var curAngle = if (angleDeg.isFinite()) angleDeg else 0f
        var curVel = if (velocityDegPerSec.isFinite()) velocityDegPerSec else 0f

        for (step in 0 until 2) {
            val accel = -safeStiff * (curAngle - safeTarget) - safeDamp * curVel + safeExt
            curVel += accel * subDt
            if (!curVel.isFinite()) curVel = 0f
            curVel = curVel.coerceIn(-MAX_VELOCITY_DEG_PER_SEC, MAX_VELOCITY_DEG_PER_SEC)
            curAngle += curVel * subDt
            if (!curAngle.isFinite()) {
                curAngle = 0f
                curVel = 0f
            }
            if (curAngle > safeMax) {
                curAngle = safeMax
                if (curVel > 0f) curVel = 0f
            } else if (curAngle < -safeMax) {
                curAngle = -safeMax
                if (curVel < 0f) curVel = 0f
            }
        }

        angleDeg = curAngle
        velocityDegPerSec = curVel
        return angleDeg
    }
}

/**
 * Mutable, pre-allocated pose snapshot (strictly Zero-GC on render thread).
 * All angles are in degrees; root offsets are normalized to companion height (`1.0f = full height`).
 */
class RigPose {
    var rootOffsetX: Float = 0f
    var rootOffsetY: Float = 0f
    var rootRotDeg: Float = 0f
    var scaleX: Float = 1f
    var scaleY: Float = 1f
    var torsoRotDeg: Float = 0f
    var headRotDeg: Float = 0f
    var armLUpperDeg: Float = 0f
    var armLLowerDeg: Float = 0f
    var armRUpperDeg: Float = 0f
    var armRLowerDeg: Float = 0f
    var legLUpperDeg: Float = 0f
    var legLLowerDeg: Float = 0f
    var legRUpperDeg: Float = 0f
    var legRLowerDeg: Float = 0f
    var hairBackDeg: Float = 0f
    var hairSideLDeg: Float = 0f
    var hairSideRDeg: Float = 0f
    var breathScaleY: Float = 1f
    var facingSign: Float = 1f
    var eyeExpr: Int = CompanionEyeExpr.OPEN
    var zzzAlpha: Float = 0f
    var zzzPhase: Float = 0f
    var propAlpha: Float = 0f
    var activeState: CompanionState = CompanionState.IDLE
    var isBlinking: Boolean = false

    fun copyFrom(other: RigPose) {
        rootOffsetX = other.rootOffsetX
        rootOffsetY = other.rootOffsetY
        rootRotDeg = other.rootRotDeg
        scaleX = other.scaleX
        scaleY = other.scaleY
        torsoRotDeg = other.torsoRotDeg
        headRotDeg = other.headRotDeg
        armLUpperDeg = other.armLUpperDeg
        armLLowerDeg = other.armLLowerDeg
        armRUpperDeg = other.armRUpperDeg
        armRLowerDeg = other.armRLowerDeg
        legLUpperDeg = other.legLUpperDeg
        legLLowerDeg = other.legLLowerDeg
        legRUpperDeg = other.legRUpperDeg
        legRLowerDeg = other.legRLowerDeg
        hairBackDeg = other.hairBackDeg
        hairSideLDeg = other.hairSideLDeg
        hairSideRDeg = other.hairSideRDeg
        breathScaleY = other.breathScaleY
        facingSign = other.facingSign
        eyeExpr = other.eyeExpr
        zzzAlpha = other.zzzAlpha
        zzzPhase = other.zzzPhase
        propAlpha = other.propAlpha
        activeState = other.activeState
        isBlinking = other.isBlinking
    }

    fun blendFrom(from: RigPose, to: RigPose, alpha: Float) {
        val t = alpha.coerceIn(0f, 1f)
        val s = t * t * (3f - 2f * t)
        rootOffsetX = lerp(from.rootOffsetX, to.rootOffsetX, s)
        rootOffsetY = lerp(from.rootOffsetY, to.rootOffsetY, s)
        rootRotDeg = lerp(from.rootRotDeg, to.rootRotDeg, s)
        scaleX = lerp(from.scaleX, to.scaleX, s)
        scaleY = lerp(from.scaleY, to.scaleY, s)
        torsoRotDeg = lerp(from.torsoRotDeg, to.torsoRotDeg, s)
        headRotDeg = lerp(from.headRotDeg, to.headRotDeg, s)
        armLUpperDeg = lerp(from.armLUpperDeg, to.armLUpperDeg, s)
        armLLowerDeg = lerp(from.armLLowerDeg, to.armLLowerDeg, s)
        armRUpperDeg = lerp(from.armRUpperDeg, to.armRUpperDeg, s)
        armRLowerDeg = lerp(from.armRLowerDeg, to.armRLowerDeg, s)
        legLUpperDeg = lerp(from.legLUpperDeg, to.legLUpperDeg, s)
        legLLowerDeg = lerp(from.legLLowerDeg, to.legLLowerDeg, s)
        legRUpperDeg = lerp(from.legRUpperDeg, to.legRUpperDeg, s)
        legRLowerDeg = lerp(from.legRLowerDeg, to.legRLowerDeg, s)
        breathScaleY = lerp(from.breathScaleY, to.breathScaleY, s)
        facingSign = to.facingSign
        eyeExpr = to.eyeExpr
        zzzAlpha = lerp(from.zzzAlpha, to.zzzAlpha, s)
        zzzPhase = to.zzzPhase
        propAlpha = lerp(from.propAlpha, to.propAlpha, s)
        activeState = to.activeState
        isBlinking = to.isBlinking
    }

    fun hasAllFiniteValues(): Boolean {
        return rootOffsetX.isFinite() &&
            rootOffsetY.isFinite() &&
            rootRotDeg.isFinite() &&
            scaleX.isFinite() &&
            scaleY.isFinite() &&
            torsoRotDeg.isFinite() &&
            headRotDeg.isFinite() &&
            armLUpperDeg.isFinite() &&
            armLLowerDeg.isFinite() &&
            armRUpperDeg.isFinite() &&
            armRLowerDeg.isFinite() &&
            legLUpperDeg.isFinite() &&
            legLLowerDeg.isFinite() &&
            legRUpperDeg.isFinite() &&
            legRLowerDeg.isFinite() &&
            hairBackDeg.isFinite() &&
            hairSideLDeg.isFinite() &&
            hairSideRDeg.isFinite() &&
            breathScaleY.isFinite() &&
            facingSign.isFinite() &&
            zzzAlpha.isFinite() &&
            zzzPhase.isFinite() &&
            propAlpha.isFinite()
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/**
 * 60 FPS 2.5D Cutout Rig Animator for NIRA 01 Mini Companion (Walk-First MVP).
 *
 * Features:
 * - Hair SpringBones: `Hair_Back` (`115 / 11.5 / ±24°`), `Hair_Side_L/R` (`165 / 13.0 / ±28°`).
 * - `180 ms` smoothstep pose crossfade blending on state transitions.
 * - Landing Squash & Stretch (`scaleX = 1.13f`, `scaleY = 0.87f`).
 * - Asymmetric Z-order draw-order swap (`facing = +1f` vs `-1f`) with zero horizontal X-flip.
 * - Velocity-synced 8-phase WALK stride (`0%` foot sliding), natural `2.6-5.0 s` eye blink,
 *   `±1.4%` IDLE breathing, `SLEEP` Zzz prop, and `TAP_REACT` wink + hop + left-cyborg-arm wave.
 * - Strictly Zero-GC inside `update()`.
 */
class CompanionRigAnimator {
    companion object {
        const val HAIR_BACK_STIFFNESS = 115.0f
        const val HAIR_BACK_DAMPING = 11.5f
        const val HAIR_BACK_MAX_DEG = 24.0f

        const val HAIR_SIDE_STIFFNESS = 165.0f
        const val HAIR_SIDE_DAMPING = 13.0f
        const val HAIR_SIDE_MAX_DEG = 28.0f

        const val CROSSFADE_DURATION_SEC = 0.180f
        const val LANDING_SQUASH_SCALE_X = 1.13f
        const val LANDING_SQUASH_SCALE_Y = 0.87f
        const val IDLE_BREATH_AMP = 0.014f
        const val DRAG_MAX_ROOT_TILT_DEG = 20.0f

        const val BLINK_MIN_INTERVAL_SEC = 2.6f
        const val BLINK_MAX_INTERVAL_SEC = 5.0f
        const val BLINK_DURATION_SEC = 0.13f
        private const val TWO_PI = (PI * 2.0).toFloat()
    }

    val hairBackSpring = SpringBone(HAIR_BACK_STIFFNESS, HAIR_BACK_DAMPING, HAIR_BACK_MAX_DEG)
    val hairSideLSpring = SpringBone(HAIR_SIDE_STIFFNESS, HAIR_SIDE_DAMPING, HAIR_SIDE_MAX_DEG)
    val hairSideRSpring = SpringBone(HAIR_SIDE_STIFFNESS, HAIR_SIDE_DAMPING, HAIR_SIDE_MAX_DEG)

    private var currentState: CompanionState = CompanionState.IDLE
    private var stateElapsedSec: Float = 0f
    private var totalElapsedSec: Float = 0f
    private var blendElapsedSec: Float = CROSSFADE_DURATION_SEC

    private val fromPose = RigPose()
    private val targetPose = RigPose()
    val outputPose = RigPose()

    private var squashScaleX: Float = 1f
    private var squashScaleY: Float = 1f
    private var prevVelX: Float = 0f
    private var prevVelY: Float = 0f
    private var walkPhaseRad: Float = 0f
    private var blinkTimerSec: Float = 3.2f
    private var blinkActiveSec: Float = 0f
    private var prngState: Int = 0x5EED1234

    fun reset() {
        currentState = CompanionState.IDLE
        stateElapsedSec = 0f
        totalElapsedSec = 0f
        blendElapsedSec = CROSSFADE_DURATION_SEC
        squashScaleX = 1f
        squashScaleY = 1f
        prevVelX = 0f
        prevVelY = 0f
        walkPhaseRad = 0f
        blinkTimerSec = 3.2f
        blinkActiveSec = 0f
        hairBackSpring.reset()
        hairSideLSpring.reset()
        hairSideRSpring.reset()
        evaluateStatePose(CompanionState.IDLE, 1f, 0f, 0f, 0f, 0f, outputPose)
        fromPose.copyFrom(outputPose)
        targetPose.copyFrom(outputPose)
    }

    /**
     * Applies spring-bone parameters parsed from Track-1 `rig_companion.json` (`springBones[]`).
     * Falls back cleanly to canonical defaults when absent.
     */
    fun configureFromManifest(manifest: CompanionRigManifest?) {
        val springs = manifest?.track1Rig?.springBones
        val backSpec = springs?.get("Hair_Back")
        val sideLSpec = springs?.get("Hair_Side_L")
        val sideRSpec = springs?.get("Hair_Side_R")

        if (backSpec != null) {
            hairBackSpring.configure(backSpec.stiffness, backSpec.damping, backSpec.maxAngleDeg)
        } else {
            hairBackSpring.configure(HAIR_BACK_STIFFNESS, HAIR_BACK_DAMPING, HAIR_BACK_MAX_DEG)
        }
        if (sideLSpec != null) {
            hairSideLSpring.configure(sideLSpec.stiffness, sideLSpec.damping, sideLSpec.maxAngleDeg)
        } else {
            hairSideLSpring.configure(HAIR_SIDE_STIFFNESS, HAIR_SIDE_DAMPING, HAIR_SIDE_MAX_DEG)
        }
        if (sideRSpec != null) {
            hairSideRSpring.configure(sideRSpec.stiffness, sideRSpec.damping, sideRSpec.maxAngleDeg)
        } else {
            hairSideRSpring.configure(HAIR_SIDE_STIFFNESS, HAIR_SIDE_DAMPING, HAIR_SIDE_MAX_DEG)
        }
    }

    fun triggerLandingSquash() {
        squashScaleX = LANDING_SQUASH_SCALE_X
        squashScaleY = LANDING_SQUASH_SCALE_Y
    }

    fun getDrawOrderForFacing(facingSign: Float): IntArray {
        return if (facingSign >= 0f) {
            CompanionRigParts.DRAW_ORDER_FACING_RIGHT
        } else {
            CompanionRigParts.DRAW_ORDER_FACING_LEFT
        }
    }

    fun getActiveDrawOrder(): IntArray = getDrawOrderForFacing(outputPose.facingSign)

    /**
     * Advances the 60 FPS rig pose with zero heap allocations.
     *
     * @param dtSec frame delta time in seconds (strictly clamped internally)
     * @param state active FSM state from `CompanionPhysicsController`
     * @param facingSign `+1f` facing right, `-1f` facing left (drives Z-order swap, never X-flip)
     * @param velXPxPerSec real horizontal velocity in px/sec (syncs WALK stride for 0% foot sliding)
     * @param velYPxPerSec real vertical velocity in px/sec (drives hair inertia & FALL pose)
     * @param strideLengthPx full 2-step stride distance in pixels for velocity-synced WALK
     * @param dragSwingDeg velocity-driven drag pendulum angle clamped within `±25°`
     * @param tapReactProgress normalized `0..1` progress during `TAP_REACT`
     */
    fun update(
        dtSec: Float,
        state: CompanionState,
        facingSign: Float,
        velXPxPerSec: Float,
        velYPxPerSec: Float,
        strideLengthPx: Float,
        dragSwingDeg: Float,
        tapReactProgress: Float
    ): RigPose {
        val dt = if (dtSec.isFinite()) dtSec.coerceIn(SpringBone.MIN_DT_SEC, SpringBone.MAX_DT_SEC) else SpringBone.MIN_DT_SEC
        val safeFacing = if (facingSign < 0f) -1f else 1f
        val safeVelX = if (velXPxPerSec.isFinite()) velXPxPerSec.coerceIn(-4000f, 4000f) else 0f
        val safeVelY = if (velYPxPerSec.isFinite()) velYPxPerSec.coerceIn(-4000f, 4000f) else 0f
        val safeStride = if (strideLengthPx.isFinite() && strideLengthPx > 4f) strideLengthPx else 48f
        val safeDragSwing = if (dragSwingDeg.isFinite()) {
            dragSwingDeg.coerceIn(-DRAG_MAX_ROOT_TILT_DEG, DRAG_MAX_ROOT_TILT_DEG)
        } else {
            0f
        }
        val safeTapProg = if (tapReactProgress.isFinite()) tapReactProgress.coerceIn(0f, 1f) else 0f

        if (state != currentState) {
            fromPose.copyFrom(outputPose)
            currentState = state
            stateElapsedSec = 0f
            blendElapsedSec = 0f
        } else {
            stateElapsedSec += dt
            if (blendElapsedSec < CROSSFADE_DURATION_SEC) {
                blendElapsedSec = (blendElapsedSec + dt).coerceAtMost(CROSSFADE_DURATION_SEC)
            }
        }
        totalElapsedSec += dt

        // Velocity-synced 8-phase WALK stride: advances strictly by real travel distance (0% foot sliding)
        if (state == CompanionState.WALK) {
            val distPx = abs(safeVelX) * dt
            walkPhaseRad = (walkPhaseRad + (distPx / safeStride) * TWO_PI) % TWO_PI
        }

        // Natural 2.6-5.0 s eye blink timer
        updateBlinkTimer(dt)

        // Evaluate target state pose
        evaluateStatePose(
            state = state,
            facing = safeFacing,
            velX = safeVelX,
            velY = safeVelY,
            dragSwingDeg = safeDragSwing,
            tapProg = safeTapProg,
            out = targetPose
        )

        // 180 ms smoothstep pose crossfade
        if (blendElapsedSec < CROSSFADE_DURATION_SEC) {
            val alpha = (blendElapsedSec / CROSSFADE_DURATION_SEC).coerceIn(0f, 1f)
            outputPose.blendFrom(fromPose, targetPose, alpha)
        } else {
            outputPose.copyFrom(targetPose)
        }

        // Exponential squash & stretch recovery (strictly positive scaleX/scaleY, zero X-flip!)
        val squashDecay = (dt * 11.5f).coerceIn(0f, 1f)
        squashScaleX += (1.0f - squashScaleX) * squashDecay
        squashScaleY += (1.0f - squashScaleY) * squashDecay
        outputPose.scaleX = (outputPose.scaleX * squashScaleX).coerceIn(0.75f, 1.30f)
        outputPose.scaleY = (outputPose.scaleY * squashScaleY * outputPose.breathScaleY).coerceIn(0.75f, 1.30f)

        // Hair SpringBones driven by real horizontal/vertical acceleration + ambient breeze
        val accelX = ((safeVelX - prevVelX) / dt).coerceIn(-6000f, 6000f)
        val accelY = ((safeVelY - prevVelY) / dt).coerceIn(-6000f, 6000f)
        prevVelX = safeVelX
        prevVelY = safeVelY

        val velocityDragDeg = (-safeVelX * 0.045f).coerceIn(-16f, 16f)
        val fallLiftDeg = (safeVelY * 0.018f).coerceIn(-14f, 14f)
        val ambientWave = sin(totalElapsedSec * 2.1f) * 2.2f
        val impulseBack = (-accelX * 0.09f + accelY * 0.04f)
        val impulseSideL = (-accelX * 0.12f - safeDragSwing * 14f)
        val impulseSideR = (-accelX * 0.12f + safeDragSwing * 14f)

        val backTarget = (velocityDragDeg + fallLiftDeg * safeFacing + ambientWave).coerceIn(-HAIR_BACK_MAX_DEG, HAIR_BACK_MAX_DEG)
        val sideLTarget = (velocityDragDeg * 0.85f + sin(totalElapsedSec * 2.6f + 0.7f) * 2.6f).coerceIn(-HAIR_SIDE_MAX_DEG, HAIR_SIDE_MAX_DEG)
        val sideRTarget = (velocityDragDeg * 0.85f + cos(totalElapsedSec * 2.5f + 0.4f) * 2.6f).coerceIn(-HAIR_SIDE_MAX_DEG, HAIR_SIDE_MAX_DEG)

        outputPose.hairBackDeg = hairBackSpring.update(dt, backTarget, impulseBack)
        outputPose.hairSideLDeg = hairSideLSpring.update(dt, sideLTarget, impulseSideL)
        outputPose.hairSideRDeg = hairSideRSpring.update(dt, sideRTarget, impulseSideR)

        return outputPose
    }

    private fun updateBlinkTimer(dt: Float) {
        if (blinkActiveSec > 0f) {
            blinkActiveSec = (blinkActiveSec - dt).coerceAtLeast(0f)
            return
        }
        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkActiveSec = BLINK_DURATION_SEC
            val r = nextUnitFloat()
            blinkTimerSec = BLINK_MIN_INTERVAL_SEC + r * (BLINK_MAX_INTERVAL_SEC - BLINK_MIN_INTERVAL_SEC)
        }
    }

    private fun nextUnitFloat(): Float {
        var x = prngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        prngState = if (x == 0) 0x5EED1234 else x
        return ((prngState ushr 1) % 10000) / 10000.0f
    }

    private fun evaluateStatePose(
        state: CompanionState,
        facing: Float,
        velX: Float,
        velY: Float,
        dragSwingDeg: Float,
        tapProg: Float,
        out: RigPose
    ) {
        out.rootOffsetX = 0f
        out.rootOffsetY = 0f
        out.rootRotDeg = 0f
        out.scaleX = 1f
        out.scaleY = 1f
        out.torsoRotDeg = 0f
        out.headRotDeg = 0f
        out.armLUpperDeg = 0f
        out.armLLowerDeg = 0f
        out.armRUpperDeg = 0f
        out.armRLowerDeg = 0f
        out.legLUpperDeg = 0f
        out.legLLowerDeg = 0f
        out.legRUpperDeg = 0f
        out.legRLowerDeg = 0f
        out.breathScaleY = 1f
        out.facingSign = facing
        out.activeState = state
        out.isBlinking = blinkActiveSec > 0f
        out.eyeExpr = if (blinkActiveSec > 0f) CompanionEyeExpr.BLINK else CompanionEyeExpr.OPEN
        out.zzzAlpha = 0f
        out.zzzPhase = 0f
        out.propAlpha = 0f

        when (state) {
            CompanionState.IDLE -> {
                val breathSin = sin(totalElapsedSec * 2.2f)
                out.breathScaleY = 1.0f + breathSin * IDLE_BREATH_AMP
                out.torsoRotDeg = sin(totalElapsedSec * 1.1f) * 1.5f
                out.headRotDeg = sin(totalElapsedSec * 1.35f + 0.5f) * 3.0f
                // V2 outward-hanging arms rest naturally at 0° with gentle ±2.5° breathing sway (within ±3°)
                out.armLUpperDeg = breathSin * 2.5f
                out.armLLowerDeg = 0f
                out.armRUpperDeg = -breathSin * 2.5f
                out.armRLowerDeg = 0f
                out.legLUpperDeg = 0f
                out.legLLowerDeg = 0f
                out.legRUpperDeg = 0f
                out.legRLowerDeg = 0f
            }

            CompanionState.WALK -> {
                // 8-phase stride curve synced to walkPhaseRad (0..2pi)
                val speedBlend = (abs(velX) / 90f).coerceIn(0.25f, 1.0f)
                val strideSin = sin(walkPhaseRad)
                val strideCos = cos(walkPhaseRad)
                val doubleBounce = abs(sin(walkPhaseRad))
                // Positive-only calf knee bend (0°..+20°): never negative knee hyperextension
                val kneeBendL = (0.5f - 0.5f * strideCos) * 20f * speedBlend
                val kneeBendR = (0.5f + 0.5f * strideCos) * 20f * speedBlend

                out.rootOffsetY = -doubleBounce * 0.042f * speedBlend
                out.torsoRotDeg = 4.5f * facing * speedBlend
                out.headRotDeg = -2.5f * facing * speedBlend + strideCos * 2.0f
                out.breathScaleY = 1.0f + strideCos * 0.010f

                // V2 3-segment leg stride: Thigh ±22° + Calf 0°..+20°
                val legSwingAmp = 22f * speedBlend
                out.legLUpperDeg = strideSin * legSwingAmp * facing
                out.legLLowerDeg = kneeBendL
                out.legRUpperDeg = -strideSin * legSwingAmp * facing
                out.legRLowerDeg = kneeBendR

                // V2 outward-hanging arm swing: ±17° (within ±16°..18°)
                val armSwingAmp = 17f * speedBlend
                out.armLUpperDeg = -strideSin * armSwingAmp * facing
                out.armLLowerDeg = 0f
                out.armRUpperDeg = strideSin * armSwingAmp * facing
                out.armRLowerDeg = 0f
            }

            CompanionState.SIT -> {
                val calmBreath = sin(totalElapsedSec * 1.7f)
                out.rootOffsetY = 0.14f
                out.breathScaleY = 1.0f + calmBreath * 0.012f
                out.torsoRotDeg = -4f * facing
                out.headRotDeg = 4f * facing + sin(totalElapsedSec * 0.9f) * 2.5f
                // V2 seated 3-segment legs: Thigh -45°..-48°, Calf +52°..+55°
                out.legLUpperDeg = -46f
                out.legLLowerDeg = 53f
                out.legRUpperDeg = -48f
                out.legRLowerDeg = 55f
                out.armLUpperDeg = -10f + calmBreath * 1.5f
                out.armLLowerDeg = 0f
                out.armRUpperDeg = 8f - calmBreath * 1.5f
                out.armRLowerDeg = 0f
            }

            CompanionState.SLEEP -> {
                val slowBreath = sin(totalElapsedSec * 1.15f)
                out.rootOffsetY = 0.16f
                out.breathScaleY = 1.0f + slowBreath * 0.014f
                out.torsoRotDeg = -6f * facing
                out.headRotDeg = 10f * facing + slowBreath * 2.0f
                // Seated resting legs matching V2 anatomical knee-bend sign
                out.legLUpperDeg = -46f
                out.legLLowerDeg = 54f
                out.legRUpperDeg = -48f
                out.legRLowerDeg = 55f
                out.armLUpperDeg = -8f
                out.armLLowerDeg = 0f
                out.armRUpperDeg = 8f
                out.armRLowerDeg = 0f
                out.eyeExpr = CompanionEyeExpr.SLEEP
                out.zzzAlpha = 0.72f + 0.25f * sin(totalElapsedSec * 1.6f)
                out.zzzPhase = (totalElapsedSec * 0.45f) % 1.0f
                out.propAlpha = out.zzzAlpha
            }

            CompanionState.DRAG -> {
                val clampedTilt = dragSwingDeg.coerceIn(-DRAG_MAX_ROOT_TILT_DEG, DRAG_MAX_ROOT_TILT_DEG)
                out.rootRotDeg = clampedTilt
                out.torsoRotDeg = clampedTilt * 0.35f
                out.headRotDeg = -clampedTilt * 0.30f
                val dangle = sin(totalElapsedSec * 8.5f) * 9f
                out.legLUpperDeg = -14f + clampedTilt * 0.45f + dangle
                out.legLLowerDeg = 16f
                out.legRUpperDeg = 14f + clampedTilt * 0.45f - dangle
                out.legRLowerDeg = 12f
                out.armLUpperDeg = -42f + clampedTilt * 0.3f
                out.armLLowerDeg = 0f
                out.armRUpperDeg = 42f + clampedTilt * 0.3f
                out.armRLowerDeg = 0f
            }

            CompanionState.FALL -> {
                val fallFactor = (velY / 900f).coerceIn(-0.4f, 1.0f)
                out.torsoRotDeg = -6f * facing * fallFactor
                out.headRotDeg = -8f * facing
                out.scaleX = 0.94f
                out.scaleY = 1.06f
                out.armLUpperDeg = -58f - fallFactor * 14f
                out.armLLowerDeg = 0f
                out.armRUpperDeg = 58f + fallFactor * 14f
                out.armRLowerDeg = 0f
                out.legLUpperDeg = -16f
                out.legLLowerDeg = 22f
                out.legRUpperDeg = 12f
                out.legRLowerDeg = 18f
            }

            CompanionState.TAP_REACT -> {
                // Playful mini-hop + wink + left cyborg arm raised cleanly upward (-105°..-115° wave)
                val hopCurve = sin(tapProg * PI.toFloat()).coerceAtLeast(0f)
                val waveSin = sin(tapProg * TWO_PI * 2.5f)
                out.rootOffsetY = -hopCurve * 0.14f
                out.scaleX = 1.0f - hopCurve * 0.05f
                out.scaleY = 1.0f + hopCurve * 0.06f
                out.headRotDeg = -8f * facing + waveSin * 4f
                out.torsoRotDeg = -4f * facing
                // Left Cyborg Arm raised & waving cleanly upward in [-115°, -105°]
                out.armLUpperDeg = -110f + waveSin * 5f
                out.armLLowerDeg = 0f
                out.armRUpperDeg = 10f - hopCurve * 6f
                out.armRLowerDeg = 0f
                out.legLUpperDeg = -6f * hopCurve
                out.legLLowerDeg = 10f * hopCurve
                out.legRUpperDeg = 6f * hopCurve
                out.legRLowerDeg = 10f * hopCurve
                out.eyeExpr = CompanionEyeExpr.WINK
                out.propAlpha = hopCurve.coerceIn(0f, 1f)
            }
        }
    }
}
// EOF_VERIFIED: CompanionRigAnimator.kt
