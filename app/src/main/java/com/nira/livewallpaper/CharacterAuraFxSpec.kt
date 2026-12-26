package com.nira.livewallpaper

import org.json.JSONObject
import java.util.Locale

/**
 * Queue 5 (V3.6.0 / VC 31) Per-Character Aura & Effect Ownership Specification.
 *
 * - Pure-JVM testable (0 android.* dependencies, 0 network calls, Zero-GC RGB & 4-layer helpers).
 * - Decouples Character + Character-Owned Aura/FX cleanly from fixed CyberLab `stage_uv` pedestals
 *   so any character can render cleanly over 2.5D Stage, User Video, Custom Photo, or Procedural GLSL.
 * - Preserves CyberLab's locked `stage_uv` pedestal 100% intact when default CyberLab stage mode is active.
 */
data class CharacterAuraFxSpec(
    val auraStyle: String = STYLE_TRIPLE_RING_CYBER,
    val anchorOffsetX: Float = 0.0f,
    val anchorOffsetY: Float = 0.0f,
    val tilt: Float = DEFAULT_TILT,
    val radiusScale: Float = DEFAULT_RADIUS_SCALE,
    val fxIntensity: Float = DEFAULT_FX_INTENSITY,
    val sparkDensity: Float = DEFAULT_SPARK_DENSITY,
    val colorMode: String = COLOR_CHARACTER_SIGNATURE,
    val signatureColorHex: String = DEFAULT_SIGNATURE_HEX,
    val tapPulseGain: Float = DEFAULT_TAP_PULSE_GAIN,
    val chargeBoostGain: Float = DEFAULT_CHARGE_BOOST_GAIN,
    val unlockWaveGain: Float = DEFAULT_UNLOCK_WAVE_GAIN
) {
    fun sanitized(): CharacterAuraFxSpec {
        return CharacterAuraFxSpec(
            auraStyle = normalizeAuraStyle(auraStyle),
            anchorOffsetX = clampFinite(anchorOffsetX, MIN_ANCHOR_OFFSET_X, MAX_ANCHOR_OFFSET_X, 0.0f),
            anchorOffsetY = clampFinite(anchorOffsetY, MIN_ANCHOR_OFFSET_Y, MAX_ANCHOR_OFFSET_Y, 0.0f),
            tilt = clampFinite(tilt, MIN_TILT, MAX_TILT, DEFAULT_TILT),
            radiusScale = clampFinite(radiusScale, MIN_RADIUS_SCALE, MAX_RADIUS_SCALE, DEFAULT_RADIUS_SCALE),
            fxIntensity = clampFinite(fxIntensity, MIN_FX_INTENSITY, MAX_FX_INTENSITY, DEFAULT_FX_INTENSITY),
            sparkDensity = clampFinite(sparkDensity, MIN_SPARK_DENSITY, MAX_SPARK_DENSITY, DEFAULT_SPARK_DENSITY),
            colorMode = normalizeColorMode(colorMode),
            signatureColorHex = normalizeHexColor(signatureColorHex, DEFAULT_SIGNATURE_HEX),
            tapPulseGain = clampFinite(tapPulseGain, MIN_REACTION_GAIN, MAX_REACTION_GAIN, DEFAULT_TAP_PULSE_GAIN),
            chargeBoostGain = clampFinite(chargeBoostGain, MIN_REACTION_GAIN, MAX_REACTION_GAIN, DEFAULT_CHARGE_BOOST_GAIN),
            unlockWaveGain = clampFinite(unlockWaveGain, MIN_REACTION_GAIN, MAX_REACTION_GAIN, DEFAULT_UNLOCK_WAVE_GAIN)
        )
    }

    fun shaderStyleIndex(): Int = styleToShaderIndex(auraStyle)

    fun signatureRgb24(): Int = parseHexRgb24(signatureColorHex, 0x00E5FF)

    fun signatureArgb(): Int = (0xFF shl 24) or (signatureRgb24() and 0x00FFFFFF)

    fun toJsonObject(): JSONObject {
        val clean = sanitized()
        val obj = JSONObject()
        obj.put("schemaVersion", SCHEMA_VERSION)
        obj.put("auraStyle", clean.auraStyle)
        obj.put("anchorOffsetX", clean.anchorOffsetX.toDouble())
        obj.put("anchorOffsetY", clean.anchorOffsetY.toDouble())
        obj.put("tilt", clean.tilt.toDouble())
        obj.put("radiusScale", clean.radiusScale.toDouble())
        obj.put("fxIntensity", clean.fxIntensity.toDouble())
        obj.put("sparkDensity", clean.sparkDensity.toDouble())
        obj.put("colorMode", clean.colorMode)
        obj.put("signatureColorHex", clean.signatureColorHex)
        obj.put("tapPulseGain", clean.tapPulseGain.toDouble())
        obj.put("chargeBoostGain", clean.chargeBoostGain.toDouble())
        obj.put("unlockWaveGain", clean.unlockWaveGain.toDouble())
        return obj
    }

    /**
     * Decoupled 4-Layer Render Resolution (`Background` <-> `Character` <-> `Character-Owned Aura/FX` <-> `HUD/Clock`).
     */
    data class AuraLayerResolution(
        val backgroundCategory: String,
        val renderMode: String,
        val stageRecessEnabled: Boolean,
        val stagePedestalRingEnabled: Boolean,
        val perCharacterAuraEnabled: Boolean,
        val useStageUvCharacterAnchor: Boolean,
        val effectiveAuraStyle: String
    )

    companion object {
        const val SCHEMA_VERSION = 1

        // Aura Styles (8 procedural styles + NONE, rendered via 0-sampler procedural GLSL)
        const val STYLE_TRIPLE_RING_CYBER = "TRIPLE_RING_CYBER"
        const val STYLE_ORBIT_HALO = "ORBIT_HALO"
        const val STYLE_PULSE_HEX = "PULSE_HEX"
        const val STYLE_HEX_MATRIX = "HEX_MATRIX"
        const val STYLE_AURORA_VEIL = "AURORA_VEIL"
        const val STYLE_PLASMA_ARC = "PLASMA_ARC"
        const val STYLE_COSMIC_ORBIT = "COSMIC_ORBIT"
        const val STYLE_CHRONO_RING = "CHRONO_RING"
        const val STYLE_NONE = "NONE"

        val PROCEDURAL_AURA_STYLES: List<String> = listOf(
            STYLE_TRIPLE_RING_CYBER,
            STYLE_ORBIT_HALO,
            STYLE_PULSE_HEX,
            STYLE_HEX_MATRIX,
            STYLE_AURORA_VEIL,
            STYLE_PLASMA_ARC,
            STYLE_COSMIC_ORBIT,
            STYLE_CHRONO_RING
        )

        val ALL_STYLES: List<String> = listOf(
            STYLE_TRIPLE_RING_CYBER,
            STYLE_ORBIT_HALO,
            STYLE_PULSE_HEX,
            STYLE_HEX_MATRIX,
            STYLE_AURORA_VEIL,
            STYLE_PLASMA_ARC,
            STYLE_COSMIC_ORBIT,
            STYLE_CHRONO_RING,
            STYLE_NONE
        )

        // Color Modes
        const val COLOR_FOLLOW_THEME = "FOLLOW_THEME"
        const val COLOR_FOLLOW_BATTERY = "FOLLOW_BATTERY"
        const val COLOR_FOLLOW_WEATHER = "FOLLOW_WEATHER"
        const val COLOR_CHARACTER_SIGNATURE = "CHARACTER_SIGNATURE"

        val ALL_COLOR_MODES: List<String> = listOf(
            COLOR_FOLLOW_THEME,
            COLOR_FOLLOW_BATTERY,
            COLOR_FOLLOW_WEATHER,
            COLOR_CHARACTER_SIGNATURE
        )

        // Decoupled 4-Layer Background Categories
        const val BG_CYBERLAB_STAGE = "CYBERLAB_STAGE"
        const val BG_USER_VIDEO = "USER_VIDEO"
        const val BG_CUSTOM_PHOTO = "CUSTOM_PHOTO"
        const val BG_PROCEDURAL_GLSL = "PROCEDURAL_GLSL"

        // Resolved Aura Render Modes
        const val RENDER_STAGE_LOCKED_PEDESTAL = "STAGE_LOCKED_PEDESTAL"
        const val RENDER_PER_CHARACTER_AURA = "PER_CHARACTER_AURA"
        const val RENDER_NONE = "NONE"

        // Safety Clamps
        const val MIN_ANCHOR_OFFSET_X = -0.25f
        const val MAX_ANCHOR_OFFSET_X = 0.25f
        const val MIN_ANCHOR_OFFSET_Y = -0.25f
        const val MAX_ANCHOR_OFFSET_Y = 0.25f
        const val MIN_TILT = 0.15f
        const val MAX_TILT = 0.75f
        const val MIN_RADIUS_SCALE = 0.55f
        const val MAX_RADIUS_SCALE = 1.60f
        const val MIN_FX_INTENSITY = 0.00f
        const val MAX_FX_INTENSITY = 1.50f
        const val MIN_SPARK_DENSITY = 0.00f
        const val MAX_SPARK_DENSITY = 1.50f
        const val MIN_REACTION_GAIN = 0.00f
        const val MAX_REACTION_GAIN = 2.00f

        const val DEFAULT_TILT = 0.305f
        const val DEFAULT_RADIUS_SCALE = 1.00f
        const val DEFAULT_FX_INTENSITY = 1.00f
        const val DEFAULT_SPARK_DENSITY = 0.85f
        const val DEFAULT_SIGNATURE_HEX = "#00E5FF"
        const val DEFAULT_TAP_PULSE_GAIN = 1.10f
        const val DEFAULT_CHARGE_BOOST_GAIN = 1.25f
        const val DEFAULT_UNLOCK_WAVE_GAIN = 1.00f

        const val SCREEN_SPACE_ANCHOR_X = 0.50f
        const val SCREEN_SPACE_ANCHOR_Y = 0.81f

        private val HEX_COLOR_REGEX = Regex("^#?[0-9A-Fa-f]{6}$")

        fun normalizeAuraStyle(raw: String?): String {
            return when (raw?.trim()?.uppercase(Locale.US)) {
                STYLE_TRIPLE_RING_CYBER -> STYLE_TRIPLE_RING_CYBER
                STYLE_ORBIT_HALO -> STYLE_ORBIT_HALO
                STYLE_PULSE_HEX -> STYLE_PULSE_HEX
                STYLE_HEX_MATRIX -> STYLE_HEX_MATRIX
                STYLE_AURORA_VEIL -> STYLE_AURORA_VEIL
                STYLE_PLASMA_ARC -> STYLE_PLASMA_ARC
                STYLE_COSMIC_ORBIT -> STYLE_COSMIC_ORBIT
                STYLE_CHRONO_RING -> STYLE_CHRONO_RING
                STYLE_NONE -> STYLE_NONE
                else -> STYLE_TRIPLE_RING_CYBER
            }
        }

        fun normalizeColorMode(raw: String?): String {
            return when (raw?.trim()?.uppercase(Locale.US)) {
                COLOR_FOLLOW_THEME -> COLOR_FOLLOW_THEME
                COLOR_FOLLOW_BATTERY -> COLOR_FOLLOW_BATTERY
                COLOR_FOLLOW_WEATHER -> COLOR_FOLLOW_WEATHER
                COLOR_CHARACTER_SIGNATURE -> COLOR_CHARACTER_SIGNATURE
                else -> COLOR_CHARACTER_SIGNATURE
            }
        }

        fun styleToShaderIndex(style: String): Int {
            return when (normalizeAuraStyle(style)) {
                STYLE_TRIPLE_RING_CYBER -> 0
                STYLE_ORBIT_HALO -> 1
                STYLE_PULSE_HEX -> 2
                STYLE_HEX_MATRIX -> 3
                STYLE_AURORA_VEIL -> 4
                STYLE_PLASMA_ARC -> 5
                STYLE_COSMIC_ORBIT -> 6
                STYLE_CHRONO_RING -> 7
                else -> -1
            }
        }

        fun normalizeHexColor(raw: String?, fallbackHex: String = DEFAULT_SIGNATURE_HEX): String {
            val trimmed = raw?.trim().orEmpty()
            if (!HEX_COLOR_REGEX.matches(trimmed)) {
                return if (HEX_COLOR_REGEX.matches(fallbackHex)) {
                    val cleanFb = fallbackHex.removePrefix("#").uppercase(Locale.US)
                    "#$cleanFb"
                } else {
                    DEFAULT_SIGNATURE_HEX
                }
            }
            return "#" + trimmed.removePrefix("#").uppercase(Locale.US)
        }

        fun parseHexRgb24(hex: String?, fallbackRgb24: Int = 0x00E5FF): Int {
            val clean = hex?.trim()?.removePrefix("#").orEmpty()
            if (clean.length != 6) return fallbackRgb24 and 0x00FFFFFF
            return try {
                clean.toInt(16) and 0x00FFFFFF
            } catch (_: NumberFormatException) {
                fallbackRgb24 and 0x00FFFFFF
            }
        }

        private fun clampFinite(value: Float, minVal: Float, maxVal: Float, fallback: Float): Float {
            if (!value.isFinite()) return fallback
            return value.coerceIn(minVal, maxVal)
        }

        fun fromJsonObject(
            obj: JSONObject?,
            fallback: CharacterAuraFxSpec = CharacterAuraFxSpec()
        ): CharacterAuraFxSpec {
            val base = fallback.sanitized()
            if (obj == null) return base
            return CharacterAuraFxSpec(
                auraStyle = obj.optString("auraStyle", base.auraStyle),
                anchorOffsetX = obj.optDouble("anchorOffsetX", base.anchorOffsetX.toDouble()).toFloat(),
                anchorOffsetY = obj.optDouble("anchorOffsetY", base.anchorOffsetY.toDouble()).toFloat(),
                tilt = obj.optDouble("tilt", base.tilt.toDouble()).toFloat(),
                radiusScale = obj.optDouble("radiusScale", base.radiusScale.toDouble()).toFloat(),
                fxIntensity = obj.optDouble("fxIntensity", base.fxIntensity.toDouble()).toFloat(),
                sparkDensity = obj.optDouble("sparkDensity", base.sparkDensity.toDouble()).toFloat(),
                colorMode = obj.optString("colorMode", base.colorMode),
                signatureColorHex = obj.optString("signatureColorHex", base.signatureColorHex),
                tapPulseGain = obj.optDouble("tapPulseGain", base.tapPulseGain.toDouble()).toFloat(),
                chargeBoostGain = obj.optDouble("chargeBoostGain", base.chargeBoostGain.toDouble()).toFloat(),
                unlockWaveGain = obj.optDouble("unlockWaveGain", base.unlockWaveGain.toDouble()).toFloat()
            ).sanitized()
        }

        /**
         * Backwards-compatible reader for `character.json`.
         * Legacy manifests lacking an `auraFx` object seamlessly inherit [fallback].
         */
        fun parseFromCharacterJson(
            root: JSONObject?,
            fallback: CharacterAuraFxSpec = CharacterAuraFxSpec()
        ): CharacterAuraFxSpec {
            if (root == null) return fallback.sanitized()
            val auraObj = root.optJSONObject("auraFx") ?: return fallback.sanitized()
            return fromJsonObject(auraObj, fallback)
        }

        /**
         * Pure-JVM Decoupled 4-Layer Resolver:
         * - On `BG_CYBERLAB_STAGE`: preserves CyberLab's fixed `stage_uv` pedestal 100% intact when
         *   the default stage-locked `TRIPLE_RING_CYBER` baseline (no custom user override) is active;
         *   cleanly switches to character-owned procedural aura (still anchored to stage spot) if the
         *   active character uses a non-CyberLab signature style (`ORBIT_HALO` / `PULSE_HEX`) or the
         *   user customized aura style/geometry.
         * - On `BG_USER_VIDEO`, `BG_CUSTOM_PHOTO`, and `BG_PROCEDURAL_GLSL`: NEVER forces CyberLab's
         *   fixed `stage_uv` pedestal angle or recess pit onto unrelated backgrounds; renders
         *   Per-Character Aura anchored cleanly to the character's screen-space foot/body anchor.
         */
        fun resolveDecoupled4Layer(
            backgroundCategory: String,
            characterVisible: Boolean,
            auraSpec: CharacterAuraFxSpec,
            hasUserOverride: Boolean,
            mixerAllowsAura: Boolean = true
        ): AuraLayerResolution {
            val clean = auraSpec.sanitized()
            val bg = when (backgroundCategory.trim().uppercase(Locale.US)) {
                BG_USER_VIDEO -> BG_USER_VIDEO
                BG_CUSTOM_PHOTO -> BG_CUSTOM_PHOTO
                BG_PROCEDURAL_GLSL -> BG_PROCEDURAL_GLSL
                else -> BG_CYBERLAB_STAGE
            }

            if (bg == BG_CYBERLAB_STAGE) {
                if (!characterVisible) {
                    return AuraLayerResolution(
                        backgroundCategory = bg,
                        renderMode = RENDER_STAGE_LOCKED_PEDESTAL,
                        stageRecessEnabled = true,
                        stagePedestalRingEnabled = true,
                        perCharacterAuraEnabled = false,
                        useStageUvCharacterAnchor = true,
                        effectiveAuraStyle = STYLE_TRIPLE_RING_CYBER
                    )
                }
                if (clean.auraStyle == STYLE_NONE) {
                    return AuraLayerResolution(
                        backgroundCategory = bg,
                        renderMode = RENDER_NONE,
                        stageRecessEnabled = false,
                        stagePedestalRingEnabled = false,
                        perCharacterAuraEnabled = false,
                        useStageUvCharacterAnchor = true,
                        effectiveAuraStyle = STYLE_NONE
                    )
                }
                val keepCyberLabStageLocked = !hasUserOverride && clean.auraStyle == STYLE_TRIPLE_RING_CYBER
                return if (keepCyberLabStageLocked) {
                    AuraLayerResolution(
                        backgroundCategory = bg,
                        renderMode = RENDER_STAGE_LOCKED_PEDESTAL,
                        stageRecessEnabled = true,
                        stagePedestalRingEnabled = true,
                        perCharacterAuraEnabled = false,
                        useStageUvCharacterAnchor = true,
                        effectiveAuraStyle = STYLE_TRIPLE_RING_CYBER
                    )
                } else {
                    AuraLayerResolution(
                        backgroundCategory = bg,
                        renderMode = RENDER_PER_CHARACTER_AURA,
                        stageRecessEnabled = false,
                        stagePedestalRingEnabled = false,
                        perCharacterAuraEnabled = clean.fxIntensity > 0.005f,
                        useStageUvCharacterAnchor = true,
                        effectiveAuraStyle = clean.auraStyle
                    )
                }
            }

            // Non-CyberLab backgrounds (User Video, Custom Photo, Procedural GLSL):
            // Never force CyberLab's fixed stage_uv pedestal recess or angle.
            val canDrawCharAura = characterVisible &&
                mixerAllowsAura &&
                clean.auraStyle != STYLE_NONE &&
                clean.fxIntensity > 0.005f
            return AuraLayerResolution(
                backgroundCategory = bg,
                renderMode = if (canDrawCharAura) RENDER_PER_CHARACTER_AURA else RENDER_NONE,
                stageRecessEnabled = false,
                stagePedestalRingEnabled = false,
                perCharacterAuraEnabled = canDrawCharAura,
                useStageUvCharacterAnchor = false,
                effectiveAuraStyle = if (canDrawCharAura) clean.auraStyle else STYLE_NONE
            )
        }

        /**
         * Zero-GC & Pure-JVM Effective Aura Color Resolver.
         * Writes linear `[r, g, b]` in `0f..1f` into [outRgb].
         */
        fun resolveEffectiveRgbZeroGc(
            spec: CharacterAuraFxSpec,
            batteryPercent: Int,
            isCharging: Boolean,
            themeAccentRgb24: Int,
            weatherAccentRgb24: Int,
            weatherStale: Boolean,
            nightAuraScale: Float,
            dualSceneAuraBoost: Float,
            outRgb: FloatArray,
            batteryPaletteId: String = com.nira.livewallpaper.theme.ColorMoodCatalog.BATTERY_PALETTE_CLASSIC_CYBER_CYAN
        ) {
            when (normalizeColorMode(spec.colorMode)) {
                COLOR_FOLLOW_THEME -> {
                    if (isCharging) {
                        com.nira.livewallpaper.theme.ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(
                            batteryPaletteId,
                            batteryPercent,
                            true,
                            outRgb
                        )
                    } else {
                        unpackRgb24(themeAccentRgb24, outRgb)
                    }
                }
                COLOR_FOLLOW_BATTERY -> {
                    com.nira.livewallpaper.theme.ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(
                        batteryPaletteId,
                        batteryPercent,
                        isCharging,
                        outRgb
                    )
                }
                COLOR_FOLLOW_WEATHER -> {
                    if (isCharging) {
                        com.nira.livewallpaper.theme.ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(
                            batteryPaletteId,
                            batteryPercent,
                            true,
                            outRgb
                        )
                    } else if (weatherStale) {
                        com.nira.livewallpaper.theme.ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(
                            batteryPaletteId,
                            batteryPercent,
                            false,
                            outRgb
                        )
                    } else {
                        unpackRgb24(weatherAccentRgb24, outRgb)
                    }
                }
                else -> {
                    // CHARACTER_SIGNATURE
                    unpackRgb24(spec.signatureRgb24(), outRgb)
                    if (isCharging) {
                        // Subtle cyber-cyan surge blend while preserving character signature identity
                        outRgb[0] = outRgb[0] * 0.72f + 0.00f * 0.28f
                        outRgb[1] = outRgb[1] * 0.72f + 0.902f * 0.28f
                        outRgb[2] = outRgb[2] * 0.72f + 1.00f * 0.28f
                    }
                }
            }
            val scale = (nightAuraScale * dualSceneAuraBoost).coerceIn(0.35f, 1.45f)
            outRgb[0] = (outRgb[0] * scale).coerceIn(0.0f, 1.0f)
            outRgb[1] = (outRgb[1] * scale).coerceIn(0.0f, 1.0f)
            outRgb[2] = (outRgb[2] * scale).coerceIn(0.0f, 1.0f)
        }

        private fun unpackRgb24(rgb24: Int, outRgb: FloatArray) {
            outRgb[0] = ((rgb24 ushr 16) and 0xFF) / 255f
            outRgb[1] = ((rgb24 ushr 8) and 0xFF) / 255f
            outRgb[2] = (rgb24 and 0xFF) / 255f
        }
    }
}
// EOF_VERIFIED: CharacterAuraFxSpec.kt
