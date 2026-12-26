package com.nira.livewallpaper.theme

import java.util.Locale

/**
 * Queue 9B-1 (V3.7.2 / VC 38) Pure-JVM Visual Variety Core Logic:
 * - Tap FX (4 styles) & Charging FX (3 styles) shader index mapping
 * - FX Speed / Particle Density (3 levels) with automatic Thermal >= MODERATE throttle
 * - Depth Clock 5 Font Styles + 12h/24h formatting
 * - Zero-GC OLED Burn-In Micro-Shift (strictly bounded within [-2f, +2f] px every 12 min)
 * - Gyro Depth Presets (OFF / SOFT / NORMAL / DEEP) + invertGyro + Android Reduce Motion
 * - Trigger-Only Living Video Finite State Machine (plays 1 cycle on unlock/charger, 0% idle decode)
 *
 * Strictly 0 android.* imports, 0 network calls, 0 allocations in hot paths.
 */
object VisualVarietyCore {

    // 4 Tap FX Styles (0 GLSL samplers)
    const val TAP_FX_CYBER_RIPPLE = "cyber_ripple"
    const val TAP_FX_STAR_SPARK_BURST = "star_spark_burst"
    const val TAP_FX_HEX_PULSE = "hex_pulse"
    const val TAP_FX_SOFT_GLOW_BLOOM = "soft_glow_bloom"

    val ALL_TAP_FX_STYLES: List<String> = listOf(
        TAP_FX_CYBER_RIPPLE,
        TAP_FX_STAR_SPARK_BURST,
        TAP_FX_HEX_PULSE,
        TAP_FX_SOFT_GLOW_BLOOM
    )

    // 3 Charging FX Styles (0 GLSL samplers)
    const val CHARGE_FX_SCAN_UP = "scan_up"
    const val CHARGE_FX_VERTICAL_PILLAR = "vertical_pillar"
    const val CHARGE_FX_MINIMAL_CORNER_PULSE = "minimal_corner_pulse"

    val ALL_CHARGE_FX_STYLES: List<String> = listOf(
        CHARGE_FX_SCAN_UP,
        CHARGE_FX_VERTICAL_PILLAR,
        CHARGE_FX_MINIMAL_CORNER_PULSE
    )

    // 3 FX Speed / Particle Density Levels (auto-throttled to LOW on ThermalStatus >= MODERATE)
    const val FX_LEVEL_LOW = "low"
    const val FX_LEVEL_NORMAL = "normal"
    const val FX_LEVEL_VIVID = "vivid"

    val ALL_FX_LEVELS: List<String> = listOf(
        FX_LEVEL_LOW,
        FX_LEVEL_NORMAL,
        FX_LEVEL_VIVID
    )

    data class EffectiveFxParams(
        val effectiveLevel: String,
        val speedScale: Float,
        val densityScale: Float,
        val maxActiveSparks: Int,
        val wasThermalThrottled: Boolean
    )

    // 5 Depth Clock Font Styles
    const val CLOCK_FONT_TECH_MONO = "tech_mono"
    const val CLOCK_FONT_BOLD_MODERN_SANS = "bold_modern_sans"
    const val CLOCK_FONT_THIN_LUXURY = "thin_luxury"
    const val CLOCK_FONT_CONDENSED_TALL = "condensed_tall"
    const val CLOCK_FONT_VERTICAL_SIDE = "vertical_side"

    val ALL_CLOCK_FONT_STYLES: List<String> = listOf(
        CLOCK_FONT_TECH_MONO,
        CLOCK_FONT_BOLD_MODERN_SANS,
        CLOCK_FONT_THIN_LUXURY,
        CLOCK_FONT_CONDENSED_TALL,
        CLOCK_FONT_VERTICAL_SIDE
    )

    // 4 Gyro Depth Presets
    const val GYRO_PRESET_OFF = "off"
    const val GYRO_PRESET_SOFT = "soft"
    const val GYRO_PRESET_NORMAL = "normal"
    const val GYRO_PRESET_DEEP = "deep"

    val ALL_GYRO_PRESETS: List<String> = listOf(
        GYRO_PRESET_OFF,
        GYRO_PRESET_SOFT,
        GYRO_PRESET_NORMAL,
        GYRO_PRESET_DEEP
    )

    // OLED Burn-In Micro-Shift Constants (12 min cadence within 10-15 min target, strictly +/- 1..2 px)
    const val OLED_SHIFT_INTERVAL_MS = 720_000L
    const val OLED_SHIFT_MAX_PX = 2.0f

    private val OLED_SHIFT_DX = floatArrayOf(
        0f, 1f, 2f, 1f, 0f, -1f, -2f, -1f, -2f, -1f, 0f, 1f, 2f, 1f
    )
    private val OLED_SHIFT_DY = floatArrayOf(
        0f, 0f, 1f, 2f, 1f, 2f, 1f, 0f, -1f, -2f, -1f, -2f, -1f, -1f
    )

    fun normalizeTapFxStyle(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            TAP_FX_STAR_SPARK_BURST -> TAP_FX_STAR_SPARK_BURST
            TAP_FX_HEX_PULSE -> TAP_FX_HEX_PULSE
            TAP_FX_SOFT_GLOW_BLOOM -> TAP_FX_SOFT_GLOW_BLOOM
            else -> TAP_FX_CYBER_RIPPLE
        }
    }

    fun tapFxToShaderIndex(style: String?): Int {
        return when (normalizeTapFxStyle(style)) {
            TAP_FX_STAR_SPARK_BURST -> 1
            TAP_FX_HEX_PULSE -> 2
            TAP_FX_SOFT_GLOW_BLOOM -> 3
            else -> 0
        }
    }

    fun normalizeChargeFxStyle(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            CHARGE_FX_VERTICAL_PILLAR -> CHARGE_FX_VERTICAL_PILLAR
            CHARGE_FX_MINIMAL_CORNER_PULSE -> CHARGE_FX_MINIMAL_CORNER_PULSE
            else -> CHARGE_FX_SCAN_UP
        }
    }

    fun chargeFxToShaderIndex(style: String?): Int {
        return when (normalizeChargeFxStyle(style)) {
            CHARGE_FX_VERTICAL_PILLAR -> 1
            CHARGE_FX_MINIMAL_CORNER_PULSE -> 2
            else -> 0
        }
    }

    fun normalizeFxLevel(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            FX_LEVEL_LOW -> FX_LEVEL_LOW
            FX_LEVEL_VIVID -> FX_LEVEL_VIVID
            else -> FX_LEVEL_NORMAL
        }
    }

    fun resolveEffectiveFxParams(selectedLevel: String?, thermalThrottled: Boolean): EffectiveFxParams {
        val norm = normalizeFxLevel(selectedLevel)
        val eff = if (thermalThrottled) FX_LEVEL_LOW else norm
        return when (eff) {
            FX_LEVEL_LOW -> EffectiveFxParams(
                effectiveLevel = FX_LEVEL_LOW,
                speedScale = 0.60f,
                densityScale = 0.45f,
                maxActiveSparks = 4,
                wasThermalThrottled = thermalThrottled && norm != FX_LEVEL_LOW
            )
            FX_LEVEL_VIVID -> EffectiveFxParams(
                effectiveLevel = FX_LEVEL_VIVID,
                speedScale = 1.35f,
                densityScale = 1.40f,
                maxActiveSparks = 12,
                wasThermalThrottled = false
            )
            else -> EffectiveFxParams(
                effectiveLevel = FX_LEVEL_NORMAL,
                speedScale = 1.00f,
                densityScale = 1.00f,
                maxActiveSparks = 8,
                wasThermalThrottled = false
            )
        }
    }

    fun normalizeClockFontStyle(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            CLOCK_FONT_BOLD_MODERN_SANS -> CLOCK_FONT_BOLD_MODERN_SANS
            CLOCK_FONT_THIN_LUXURY -> CLOCK_FONT_THIN_LUXURY
            CLOCK_FONT_CONDENSED_TALL -> CLOCK_FONT_CONDENSED_TALL
            CLOCK_FONT_VERTICAL_SIDE -> CLOCK_FONT_VERTICAL_SIDE
            else -> CLOCK_FONT_TECH_MONO
        }
    }

    fun formatClockDigits(hour24: Int, minute: Int, is24Hour: Boolean): String {
        val h24 = hour24.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val m1 = ('0'.code + (m / 10)).toChar()
        val m2 = ('0'.code + (m % 10)).toChar()
        return if (is24Hour) {
            val h1 = ('0'.code + (h24 / 10)).toChar()
            val h2 = ('0'.code + (h24 % 10)).toChar()
            "$h1$h2:$m1$m2"
        } else {
            val h12 = when {
                h24 == 0 -> 12
                h24 > 12 -> h24 - 12
                else -> h24
            }
            "$h12:$m1$m2"
        }
    }

    fun formatClockAmPmSuffix(hour24: Int, is24Hour: Boolean): String {
        if (is24Hour) return ""
        return if (hour24.coerceIn(0, 23) < 12) "AM" else "PM"
    }

    /**
     * Zero-GC OLED Burn-In Micro-Shift Calculator.
     * Steps once every 12 minutes while visible, strictly bounded to [-2f, +2f] px.
     */
    fun computeOledMicroShiftPx(visibleElapsedMs: Long, outOffsetPx: FloatArray) {
        val safeMs = if (visibleElapsedMs < 0L) 0L else visibleElapsedMs
        val stepIndex = ((safeMs / OLED_SHIFT_INTERVAL_MS) % OLED_SHIFT_DX.size.toLong()).toInt()
        outOffsetPx[0] = OLED_SHIFT_DX[stepIndex].coerceIn(-OLED_SHIFT_MAX_PX, OLED_SHIFT_MAX_PX)
        outOffsetPx[1] = OLED_SHIFT_DY[stepIndex].coerceIn(-OLED_SHIFT_MAX_PX, OLED_SHIFT_MAX_PX)
    }

    fun normalizeGyroPreset(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            GYRO_PRESET_OFF -> GYRO_PRESET_OFF
            GYRO_PRESET_SOFT -> GYRO_PRESET_SOFT
            GYRO_PRESET_DEEP -> GYRO_PRESET_DEEP
            else -> GYRO_PRESET_NORMAL
        }
    }

    fun gyroPresetToStrength(preset: String?): Float {
        return when (normalizeGyroPreset(preset)) {
            GYRO_PRESET_OFF -> 0.00f
            GYRO_PRESET_SOFT -> 0.40f
            GYRO_PRESET_DEEP -> 1.00f
            else -> 0.75f
        }
    }

    fun strengthToGyroPreset(strength: Float): String {
        if (!strength.isFinite() || strength <= 0.05f) return GYRO_PRESET_OFF
        return when {
            strength < 0.55f -> GYRO_PRESET_SOFT
            strength > 0.88f -> GYRO_PRESET_DEEP
            else -> GYRO_PRESET_NORMAL
        }
    }

    fun isReduceMotionScale(animatorDurationScale: Float): Boolean {
        return !animatorDurationScale.isFinite() || animatorDurationScale <= 0.001f
    }

    /**
     * Zero-GC Gyro Depth + Invert + Android Reduce Motion Resolver.
     * Writes final normalized gyro `(x, y)` in `[-1f, +1f]` into [outXy].
     */
    fun resolveEffectiveGyroZeroGc(
        rawX: Float,
        rawY: Float,
        preset: String?,
        invertGyro: Boolean,
        animatorDurationScale: Float,
        outXy: FloatArray
    ) {
        if (isReduceMotionScale(animatorDurationScale)) {
            outXy[0] = 0f
            outXy[1] = 0f
            return
        }
        val strength = gyroPresetToStrength(preset)
        if (strength <= 0.001f) {
            outXy[0] = 0f
            outXy[1] = 0f
            return
        }
        val sign = if (invertGyro) -1f else 1f
        val safeX = if (rawX.isFinite()) rawX else 0f
        val safeY = if (rawY.isFinite()) rawY else 0f
        outXy[0] = (safeX * strength * sign).coerceIn(-1f, 1f)
        outXy[1] = (safeY * strength * sign).coerceIn(-1f, 1f)
    }

    /**
     * Pure-JVM Trigger-Only Living Video Finite State Machine.
     *
     * - When disabled (`DISABLED`), video loops continuously as before.
     * - When enabled, video plays 1 smooth cycle on unlock (`ACTION_USER_PRESENT`) or charger connect,
     *   then transitions via `SETTLING_TO_POSTER` -> `IDLE_SETTLED` (releasing MediaCodec for 0% idle decode burn).
     */
    class TriggerOnlyVideoStateMachine {
        enum class State {
            DISABLED,
            PLAYING_CYCLE,
            SETTLING_TO_POSTER,
            IDLE_SETTLED
        }

        companion object {
            const val SETTLE_FADE_SEC = 0.35f
            const val MAX_CYCLE_SAFETY_MS = 15_000L
        }

        var state: State = State.DISABLED
            private set

        var settleProgress: Float = 0f
            private set

        var lastTriggerReason: String = ""
            private set

        private var cycleStartedMs: Long = 0L

        fun configure(enabled: Boolean, startSettled: Boolean = false) {
            if (!enabled) {
                state = State.DISABLED
                settleProgress = 0f
                cycleStartedMs = 0L
                return
            }
            if (state == State.DISABLED) {
                state = if (startSettled) State.IDLE_SETTLED else State.PLAYING_CYCLE
                settleProgress = if (startSettled) 1f else 0f
                cycleStartedMs = 0L
            }
        }

        /**
         * Triggers a fresh single playback cycle (on unlock, charger connect, or initial preview).
         * Returns true when the caller should wake/seek/play the ExoPlayer lease.
         */
        fun onTrigger(reason: String, nowMs: Long): Boolean {
            if (state == State.DISABLED) return false
            lastTriggerReason = reason
            state = State.PLAYING_CYCLE
            settleProgress = 0f
            cycleStartedMs = nowMs
            return true
        }

        /**
         * Called when ExoPlayer reports Player.STATE_ENDED (1 cycle finished).
         * Returns true when caller should pause/release MediaCodec immediately for 0% idle decode.
         */
        fun onVideoCycleEnded(): Boolean {
            if (state != State.PLAYING_CYCLE) return false
            state = State.SETTLING_TO_POSTER
            settleProgress = 0f
            return true
        }

        /**
         * Advances settle crossfade or safety cycle timeout.
         * Returns true if a transition just occurred that requires releasing MediaCodec.
         */
        fun step(dtSec: Float, nowMs: Long): Boolean {
            val dt = dtSec.coerceIn(0.001f, 0.2f)
            when (state) {
                State.PLAYING_CYCLE -> {
                    if (cycleStartedMs == 0L) {
                        cycleStartedMs = nowMs
                    } else if (nowMs - cycleStartedMs >= MAX_CYCLE_SAFETY_MS) {
                        state = State.SETTLING_TO_POSTER
                        settleProgress = 0f
                        return true
                    }
                    return false
                }
                State.SETTLING_TO_POSTER -> {
                    settleProgress = (settleProgress + dt / SETTLE_FADE_SEC).coerceAtMost(1f)
                    if (settleProgress >= 1f) {
                        state = State.IDLE_SETTLED
                    }
                    return false
                }
                State.DISABLED, State.IDLE_SETTLED -> return false
            }
        }

        fun onHidden() {
            if (state != State.DISABLED) {
                state = State.IDLE_SETTLED
                settleProgress = 1f
            }
        }

        fun isEnabled(): Boolean = state != State.DISABLED

        fun shouldHoldDecoderLease(): Boolean = state == State.DISABLED || state == State.PLAYING_CYCLE

        fun shouldDrawPosterStage(): Boolean = state == State.IDLE_SETTLED || state == State.SETTLING_TO_POSTER
    }
}
// EOF_VERIFIED: VisualVarietyCore.kt
