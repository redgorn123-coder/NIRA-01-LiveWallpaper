package com.nira.livewallpaper

import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin

/**
 * Extensible Character Animation Interface (Phase 2.1 Approach A -> V3.1.0 2.5D Everyday Zero-GC).
 */
interface CharacterAnimator {
    val animationType: String
    fun update(elapsedSec: Float, deltaSec: Float, chargingBlend: Float, batteryPercent: Int)
    fun getBreathingPhase(): Float
    fun getBreathingAmplitude(): Float
    fun getBlinkWeight(): Float
    fun getActiveTextureSlot(): Int
    fun getUvRect(outRect: FloatArray)
    fun triggerTap25d(xNorm: Float, yNorm: Float): Int
    fun triggerUnlockGreeting(): String
    fun triggerCustomHudPulse(label: String, durationSec: Float = 1.8f): String
    fun isGreetingActive(): Boolean
    fun getGreetBlend(): Float
    fun getGreetText(): String
    fun getSpringTiltX(): Float
    fun getSpringNodY(): Float
}

/**
 * Phase 2.1 Approach A + V3.1.0 2.5D Everyday Zero-GC Animator:
 * - Natural Smooth Crossfade Blink (~140ms duration, 2.8s..5.5s randomized interval, 15% Double-Blink)
 * - Foot-Locked Breathing phase tracking
 * - Spring-Damped 2.5D Head/Body Tap nod & tilt
 * - Unlock Greeting (~2.2s smooth fade-in/hold/fade-out + local time-of-day greeting)
 */
class ApproachAAnimator(
    private val manifest: CharacterManifest
) : CharacterAnimator {

    companion object {
        private const val BLINK_DURATION_SEC = 0.140f
        private const val DOUBLE_BLINK_GAP_SEC = 0.115f
        const val UNLOCK_GREET_DURATION_SEC = 2.2f

        const val ZONE_HEAD = 1
        const val ZONE_BODY = 2
        const val ZONE_PEDESTAL = 3

        fun resolveTimeOfDayGreeting(): String {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return when (hour) {
                in 5..11 -> "GOOD MORNING"
                in 12..17 -> "GOOD AFTERNOON"
                in 18..21 -> "GOOD EVENING"
                else -> "WELCOME BACK"
            }
        }
    }

    override val animationType: String = manifest.animationType

    private var phaseRad: Float = 0f
    private var currentAmp: Float = manifest.breathingAmp

    // Zero-GC Blink State Machine
    private var prngState: Int = (manifest.id.hashCode() xor 0x5A3C9E17)
    private var blinkCountdownSec: Float = nextBlinkInterval()
    private var blinkProgressSec: Float = -1f
    private var blinkWeight: Float = 0f
    private var doubleBlinkPending: Boolean = false

    // Zero-GC 2.5D Spring-Damped Nod / Tilt Micro-Interaction
    private var springTiltX: Float = 0f
    private var springTiltVel: Float = 0f
    private var springNodY: Float = 0f
    private var springNodVel: Float = 0f

    // Zero-GC Unlock Greeting (~2.2s sequence)
    private var greetActive: Boolean = false
    private var greetElapsedSec: Float = 0f
    private var greetDurationSec: Float = UNLOCK_GREET_DURATION_SEC
    private var greetBlend: Float = 0f
    private var greetText: String = ""

    private fun nextUnitFloat(): Float {
        var x = prngState
        if (x == 0) x = 0x1234567
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        prngState = x
        return ((x ushr 1) % 10000) / 10000f
    }

    private fun nextBlinkInterval(): Float {
        val minS = manifest.blinkIntervalMin.coerceAtLeast(1.0f)
        val maxS = manifest.blinkIntervalMax.coerceAtLeast(minS + 0.5f)
        return minS + (maxS - minS) * nextUnitFloat()
    }

    override fun triggerTap25d(xNorm: Float, yNorm: Float): Int {
        val zone = when {
            yNorm < 0.38f -> ZONE_HEAD
            yNorm <= 0.80f -> ZONE_BODY
            else -> ZONE_PEDESTAL
        }
        when (zone) {
            ZONE_HEAD -> {
                springNodVel += 0.14f
                springTiltVel += if (xNorm >= 0.5f) 0.18f else -0.18f
                if (blinkProgressSec < 0f) blinkProgressSec = 0f
            }
            ZONE_BODY -> {
                val dir = ((xNorm - 0.5f) * 2.0f).coerceIn(-1f, 1f)
                springTiltVel += dir * 0.24f
            }
            ZONE_PEDESTAL -> {
                springNodVel += 0.05f
            }
        }
        return zone
    }

    override fun triggerUnlockGreeting(): String {
        greetActive = true
        greetElapsedSec = 0f
        greetDurationSec = UNLOCK_GREET_DURATION_SEC
        greetBlend = 0f
        greetText = resolveTimeOfDayGreeting()
        springNodVel += 0.16f
        springTiltVel += 0.08f
        return greetText
    }

    override fun triggerCustomHudPulse(label: String, durationSec: Float): String {
        greetActive = true
        greetElapsedSec = 0f
        greetDurationSec = durationSec.coerceIn(0.8f, 4.0f)
        greetBlend = 0f
        greetText = label.trim().take(28)
        springNodVel += 0.09f
        return greetText
    }

    override fun update(elapsedSec: Float, deltaSec: Float, chargingBlend: Float, batteryPercent: Int) {
        val dt = deltaSec.coerceIn(0f, 0.1f)
        val speed = manifest.breathingSpeed * (1.0f + 0.25f * chargingBlend)
        phaseRad = (phaseRad + dt * speed) % (2.0 * PI).toFloat()
        currentAmp = manifest.breathingAmp

        // Update 2.5D Spring-Damper
        val stiff = 55f
        val damp = 9.5f
        springTiltVel += (-springTiltX * stiff - springTiltVel * damp) * dt
        springTiltX = (springTiltX + springTiltVel * dt).coerceIn(-0.08f, 0.08f)
        springNodVel += (-springNodY * stiff - springNodVel * damp) * dt
        springNodY = (springNodY + springNodVel * dt).coerceIn(-0.04f, 0.04f)

        // Update Smooth Crossfade Blink State Machine
        if (blinkProgressSec >= 0f) {
            blinkProgressSec += dt
            if (blinkProgressSec >= BLINK_DURATION_SEC) {
                blinkProgressSec = -1f
                blinkWeight = 0f
                if (doubleBlinkPending) {
                    doubleBlinkPending = false
                    blinkCountdownSec = DOUBLE_BLINK_GAP_SEC
                } else {
                    blinkCountdownSec = nextBlinkInterval()
                }
            } else {
                val u = (blinkProgressSec / BLINK_DURATION_SEC).coerceIn(0f, 1f)
                blinkWeight = sin(u * PI).toFloat().coerceIn(0f, 1f)
            }
        } else {
            blinkCountdownSec -= dt
            if (blinkCountdownSec <= 0f) {
                blinkProgressSec = 0f
                blinkWeight = 0f
                if (!doubleBlinkPending && nextUnitFloat() < manifest.doubleBlinkChance) {
                    doubleBlinkPending = true
                }
            }
        }

        // Update Unlock Greeting (~2.2s smooth fade-in, hold, fade-out)
        if (greetActive) {
            greetElapsedSec += dt
            val p = (greetElapsedSec / greetDurationSec.coerceAtLeast(0.5f)).coerceIn(0f, 1f)
            if (p >= 1.0f) {
                greetActive = false
                greetBlend = 0f
                greetText = ""
            } else {
                greetBlend = when {
                    p < 0.16f -> p / 0.16f
                    p > 0.68f -> (1.0f - p) / 0.32f
                    else -> 1.0f
                }.coerceIn(0f, 1f)
            }
        }
    }

    override fun getBreathingPhase(): Float = phaseRad
    override fun getBreathingAmplitude(): Float = currentAmp
    override fun getBlinkWeight(): Float = blinkWeight
    override fun getActiveTextureSlot(): Int = 0
    override fun isGreetingActive(): Boolean = greetActive
    override fun getGreetBlend(): Float = greetBlend
    override fun getGreetText(): String = greetText
    override fun getSpringTiltX(): Float = springTiltX
    override fun getSpringNodY(): Float = springNodY

    override fun getUvRect(outRect: FloatArray) {
        outRect[0] = 0f
        outRect[1] = 0f
        outRect[2] = 1f
        outRect[3] = 1f
    }
}

object CharacterAnimatorFactory {
    fun create(manifest: CharacterManifest): CharacterAnimator {
        return when (manifest.animationType.lowercase()) {
            "25d_parallax", "25d_rig_9part", "approach_a", "static_breathing", "spritesheet", "layered_rig" -> ApproachAAnimator(manifest)
            else -> ApproachAAnimator(manifest)
        }
    }
}
// EOF_VERIFIED: CharacterAnimator.kt
