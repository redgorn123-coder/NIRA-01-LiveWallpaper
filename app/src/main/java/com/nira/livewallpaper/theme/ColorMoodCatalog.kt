package com.nira.livewallpaper.theme

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Queue 9B-1 (V3.7.2 / VC 38) Color Science, 12 Curated Color Moods, Dual-Tone Accent One-Sync,
 * 3 Battery Color Drive Palettes, Top/Bottom Readability Scrim & Live AMOLED Color Grade.
 *
 * - Strictly 100% Pure-JVM (0 android.* imports, 0 network calls, Zero-GC RGB evaluation).
 * - Every curated mood primary + secondary accent meets WCAG AA >= 4.5:1 contrast on AMOLED dark (#060D1A / #000000).
 * - Pure Additive: preserves cyber_ai_set_01 and active theme defaults when mood override is "default".
 */
object ColorMoodCatalog {

    const val AMOLED_SURFACE_RGB24 = 0x060D1A
    const val AMOLED_BLACK_RGB24 = 0x000000
    const val MIN_AMOLED_CONTRAST_RATIO = 4.5

    // Default sentinel preserves ThemeBundle / cyber_ai_set_01 without forcing an override
    const val MOOD_THEME_DEFAULT = "theme_default"

    // 12 Curated Color Mood Preset IDs
    const val MOOD_CLASSIC_CYBER_CYAN = "classic_cyber_cyan"
    const val MOOD_SAKURA_PASTEL = "sakura_pastel"
    const val MOOD_AMETHYST_VIOLET = "amethyst_violet"
    const val MOOD_CRIMSON_TACTICAL = "crimson_tactical"
    const val MOOD_EMERALD_JADE = "emerald_jade"
    const val MOOD_TITANIUM_MONOCHROME = "titanium_monochrome"
    const val MOOD_SUNSET_AMBER = "sunset_amber"
    const val MOOD_ARCTIC_ICE = "arctic_ice"
    const val MOOD_ROYAL_GOLD = "royal_gold"
    const val MOOD_OBSIDIAN_MINT = "obsidian_mint"
    const val MOOD_NEON_MAGENTA = "neon_magenta"
    const val MOOD_DEEP_OCEAN = "deep_ocean"

    // 3 Battery Color Drive Palettes
    const val BATTERY_PALETTE_CLASSIC_CYBER_CYAN = "classic_cyber_cyan"
    const val BATTERY_PALETTE_STEALTH_MONOCHROME = "stealth_monochrome"
    const val BATTERY_PALETTE_NEON_PLASMA = "neon_plasma"

    val ALL_BATTERY_PALETTES: List<String> = listOf(
        BATTERY_PALETTE_CLASSIC_CYBER_CYAN,
        BATTERY_PALETTE_STEALTH_MONOCHROME,
        BATTERY_PALETTE_NEON_PLASMA
    )

    // Top/Bottom Readability Scrim Bounds (0%..40%, never dims center subject)
    const val MIN_READABILITY_SCRIM = 0.00f
    const val MAX_READABILITY_SCRIM = 0.40f
    const val DEFAULT_READABILITY_SCRIM = 0.00f

    // 5 Live AMOLED Black Crush & Color Grade Modes (0 GLSL samplers)
    const val GRADE_NONE = "none"
    const val GRADE_AMOLED_NOIR = "amoled_noir"
    const val GRADE_CYBER_CYAN = "cyber_cyan"
    const val GRADE_WARM_SUNSET = "warm_sunset"
    const val GRADE_MONOCHROME_FILM = "monochrome_film"

    val ALL_COLOR_GRADES: List<String> = listOf(
        GRADE_NONE,
        GRADE_AMOLED_NOIR,
        GRADE_CYBER_CYAN,
        GRADE_WARM_SUNSET,
        GRADE_MONOCHROME_FILM
    )

    private val HEX_6_REGEX = Regex("^#?[0-9A-Fa-f]{6}$")

    data class ColorMoodPreset(
        val id: String,
        val primaryHex: String,
        val secondaryHex: String,
        val defaultGradeMode: String = GRADE_NONE
    ) {
        val primaryRgb24: Int
            get() = parseHexRgb24(primaryHex, 0x00E5FF)

        val secondaryRgb24: Int
            get() = parseHexRgb24(secondaryHex, 0x0DF5AD)

        val primaryArgb: Int
            get() = (0xFF shl 24) or (primaryRgb24 and 0x00FFFFFF)

        val secondaryArgb: Int
            get() = (0xFF shl 24) or (secondaryRgb24 and 0x00FFFFFF)
    }

    data class DualToneSyncResult(
        val primaryHex: String,
        val secondaryHex: String,
        val primaryRgb24: Int,
        val secondaryRgb24: Int,
        val isOverrideActive: Boolean
    ) {
        val primaryArgb: Int
            get() = (0xFF shl 24) or (primaryRgb24 and 0x00FFFFFF)

        val secondaryArgb: Int
            get() = (0xFF shl 24) or (secondaryRgb24 and 0x00FFFFFF)
    }

    val PRESETS: List<ColorMoodPreset> = listOf(
        ColorMoodPreset(MOOD_CLASSIC_CYBER_CYAN, "#00E5FF", "#0DF5AD", GRADE_CYBER_CYAN),
        ColorMoodPreset(MOOD_SAKURA_PASTEL, "#FF85C0", "#FFD6E7", GRADE_NONE),
        ColorMoodPreset(MOOD_AMETHYST_VIOLET, "#B388FF", "#E0B0FF", GRADE_NONE),
        ColorMoodPreset(MOOD_CRIMSON_TACTICAL, "#FF5C77", "#FF9E64", GRADE_AMOLED_NOIR),
        ColorMoodPreset(MOOD_EMERALD_JADE, "#10F5A0", "#5EEAD4", GRADE_NONE),
        ColorMoodPreset(MOOD_TITANIUM_MONOCHROME, "#E2E8F0", "#94A3B8", GRADE_MONOCHROME_FILM),
        ColorMoodPreset(MOOD_SUNSET_AMBER, "#FFB347", "#FF7A7A", GRADE_WARM_SUNSET),
        ColorMoodPreset(MOOD_ARCTIC_ICE, "#7DD3FC", "#E0F2FE", GRADE_NONE),
        ColorMoodPreset(MOOD_ROYAL_GOLD, "#F5C542", "#FFE599", GRADE_NONE),
        ColorMoodPreset(MOOD_OBSIDIAN_MINT, "#34D399", "#6EE7B7", GRADE_AMOLED_NOIR),
        ColorMoodPreset(MOOD_NEON_MAGENTA, "#FF5CB8", "#C084FC", GRADE_NONE),
        ColorMoodPreset(MOOD_DEEP_OCEAN, "#38BDF8", "#22D3EE", GRADE_CYBER_CYAN)
    )

    fun findPreset(rawId: String?): ColorMoodPreset? {
        val norm = rawId?.trim()?.lowercase(Locale.US).orEmpty()
        if (norm.isEmpty() || norm == MOOD_THEME_DEFAULT) return null
        return PRESETS.firstOrNull { item: ColorMoodPreset -> item.id == norm }
    }

    fun normalizeMoodId(rawId: String?): String {
        val norm = rawId?.trim()?.lowercase(Locale.US).orEmpty()
        if (norm.isEmpty() || norm == MOOD_THEME_DEFAULT) return MOOD_THEME_DEFAULT
        return PRESETS.firstOrNull { item: ColorMoodPreset -> item.id == norm }?.id ?: MOOD_THEME_DEFAULT
    }

    fun normalizeBatteryPaletteId(rawId: String?): String {
        return when (rawId?.trim()?.lowercase(Locale.US)) {
            BATTERY_PALETTE_STEALTH_MONOCHROME -> BATTERY_PALETTE_STEALTH_MONOCHROME
            BATTERY_PALETTE_NEON_PLASMA -> BATTERY_PALETTE_NEON_PLASMA
            else -> BATTERY_PALETTE_CLASSIC_CYBER_CYAN
        }
    }

    fun normalizeColorGrade(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            GRADE_AMOLED_NOIR -> GRADE_AMOLED_NOIR
            GRADE_CYBER_CYAN -> GRADE_CYBER_CYAN
            GRADE_WARM_SUNSET -> GRADE_WARM_SUNSET
            GRADE_MONOCHROME_FILM -> GRADE_MONOCHROME_FILM
            else -> GRADE_NONE
        }
    }

    fun colorGradeToShaderIndex(mode: String?): Int {
        return when (normalizeColorGrade(mode)) {
            GRADE_AMOLED_NOIR -> 1
            GRADE_CYBER_CYAN -> 2
            GRADE_WARM_SUNSET -> 3
            GRADE_MONOCHROME_FILM -> 4
            else -> 0
        }
    }

    fun clampReadabilityScrim(alphaValue: Float): Float {
        if (!alphaValue.isFinite()) return DEFAULT_READABILITY_SCRIM
        return alphaValue.coerceIn(MIN_READABILITY_SCRIM, MAX_READABILITY_SCRIM)
    }

    fun normalizeHexOrEmpty(rawHex: String?): String {
        val trimmed = rawHex?.trim().orEmpty()
        if (!HEX_6_REGEX.matches(trimmed)) return ""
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

    fun formatHexRgb24(rgb24: Int): String {
        return String.format(Locale.US, "#%06X", rgb24 and 0x00FFFFFF)
    }

    /**
     * Exact WCAG 2.1 sRGB Relative Luminance (Pure-JVM).
     */
    fun relativeLuminance(rgb24: Int): Double {
        val sr = ((rgb24 ushr 16) and 0xFF) / 255.0
        val sg = ((rgb24 ushr 8) and 0xFF) / 255.0
        val sb = (rgb24 and 0xFF) / 255.0
        val lr = linearizeSrgbChannel(sr)
        val lg = linearizeSrgbChannel(sg)
        val lb = linearizeSrgbChannel(sb)
        return 0.2126 * lr + 0.7152 * lg + 0.0722 * lb
    }

    private fun linearizeSrgbChannel(c: Double): Double {
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /**
     * Exact WCAG 2.1 Contrast Ratio (`1.0 .. 21.0`).
     */
    fun contrastRatio(fgRgb24: Int, bgRgb24: Int = AMOLED_SURFACE_RGB24): Double {
        val l1 = relativeLuminance(fgRgb24)
        val l2 = relativeLuminance(bgRgb24)
        val hi = max(l1, l2)
        val lo = min(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    fun meetsAmoledContrastSafety(rgb24: Int): Boolean {
        return contrastRatio(rgb24, AMOLED_SURFACE_RGB24) >= MIN_AMOLED_CONTRAST_RATIO &&
            contrastRatio(rgb24, AMOLED_BLACK_RGB24) >= MIN_AMOLED_CONTRAST_RATIO
    }

    /**
     * Dual-Tone Accent One-Sync Resolver:
     * Priority: explicit custom hex pair -> selected curated mood preset -> fallback theme defaults (cyber_ai_set_01 preserved).
     */
    fun resolveDualToneSync(
        moodPresetId: String?,
        customPrimaryHex: String?,
        customSecondaryHex: String?,
        fallbackPrimaryHex: String = "#00E5FF",
        fallbackSecondaryHex: String = "#0DF5AD"
    ): DualToneSyncResult {
        val cleanCustomPrimary = normalizeHexOrEmpty(customPrimaryHex)
        val cleanCustomSecondary = normalizeHexOrEmpty(customSecondaryHex)
        if (cleanCustomPrimary.isNotEmpty()) {
            val secHex = if (cleanCustomSecondary.isNotEmpty()) cleanCustomSecondary else cleanCustomPrimary
            val p24 = parseHexRgb24(cleanCustomPrimary, 0x00E5FF)
            val s24 = parseHexRgb24(secHex, p24)
            return DualToneSyncResult(
                primaryHex = cleanCustomPrimary,
                secondaryHex = secHex,
                primaryRgb24 = p24,
                secondaryRgb24 = s24,
                isOverrideActive = true
            )
        }
        val preset = findPreset(moodPresetId)
        if (preset != null) {
            return DualToneSyncResult(
                primaryHex = preset.primaryHex,
                secondaryHex = preset.secondaryHex,
                primaryRgb24 = preset.primaryRgb24,
                secondaryRgb24 = preset.secondaryRgb24,
                isOverrideActive = true
            )
        }
        val fbPrimary = normalizeHexOrEmpty(fallbackPrimaryHex).ifEmpty { "#00E5FF" }
        val fbSecondary = normalizeHexOrEmpty(fallbackSecondaryHex).ifEmpty { "#0DF5AD" }
        return DualToneSyncResult(
            primaryHex = fbPrimary,
            secondaryHex = fbSecondary,
            primaryRgb24 = parseHexRgb24(fbPrimary, 0x00E5FF),
            secondaryRgb24 = parseHexRgb24(fbSecondary, 0x0DF5AD),
            isOverrideActive = false
        )
    }

    /**
     * Zero-GC Pure-JVM 3-Palette Battery Color Drive Evaluator.
     * Writes linear `[r, g, b]` in `0f..1f` into [outRgb].
     *
     * - `CLASSIC_CYBER_CYAN`: <=20% Ruby Alert -> 21..59% Amber Gold -> 60..100% Emerald -> Cyber Cyan (Charging: Cyber Cyan).
     * - `STEALTH_MONOCHROME`: 20..100% crisp White/Slate monochrome -> turns Crimson Alert strictly < 20% (Charging: Cool Ice White).
     * - `NEON_PLASMA`: smooth piecewise Neon Pink (#FF3CAC) -> Electric Violet (#8B5CF6) -> Plasma Cyan (#00F5FF).
     */
    fun evaluateBatteryPaletteRgbZeroGc(
        paletteId: String?,
        percent: Int,
        isCharging: Boolean,
        outRgb: FloatArray
    ) {
        val norm = normalizeBatteryPaletteId(paletteId)
        val p = percent.coerceIn(0, 100)
        when (norm) {
            BATTERY_PALETTE_STEALTH_MONOCHROME -> {
                if (isCharging) {
                    outRgb[0] = 0.886f
                    outRgb[1] = 0.945f
                    outRgb[2] = 1.000f
                } else if (p < 20) {
                    // Tactical Crimson alert strictly below 20%
                    outRgb[0] = 0.957f
                    outRgb[1] = 0.247f
                    outRgb[2] = 0.369f
                } else {
                    // Cool Slate (#94A3B8) at 20% -> Crisp Titanium White (#E2E8F0) at 100%
                    val t = ((p - 20) / 80f).coerceIn(0f, 1f)
                    outRgb[0] = 0.580f + (0.886f - 0.580f) * t
                    outRgb[1] = 0.639f + (0.910f - 0.639f) * t
                    outRgb[2] = 0.722f + (0.941f - 0.722f) * t
                }
            }
            BATTERY_PALETTE_NEON_PLASMA -> {
                if (isCharging) {
                    outRgb[0] = 0.000f
                    outRgb[1] = 0.961f
                    outRgb[2] = 1.000f
                } else if (p < 50) {
                    // Neon Pink (#FF3CAC) -> Electric Violet (#8B5CF6)
                    val t = (p / 50f).coerceIn(0f, 1f)
                    outRgb[0] = 1.000f + (0.545f - 1.000f) * t
                    outRgb[1] = 0.235f + (0.361f - 0.235f) * t
                    outRgb[2] = 0.675f + (0.965f - 0.675f) * t
                } else {
                    // Electric Violet (#8B5CF6) -> Plasma Cyan (#00F5FF)
                    val t = ((p - 50) / 50f).coerceIn(0f, 1f)
                    outRgb[0] = 0.545f + (0.000f - 0.545f) * t
                    outRgb[1] = 0.361f + (0.961f - 0.361f) * t
                    outRgb[2] = 0.965f + (1.000f - 0.965f) * t
                }
            }
            else -> {
                // CLASSIC_CYBER_CYAN (matches existing V3.3.0 BatteryAuraPalette exactly)
                if (isCharging) {
                    outRgb[0] = 0.000f
                    outRgb[1] = 0.902f
                    outRgb[2] = 1.000f
                } else when {
                    p <= 20 -> {
                        outRgb[0] = 0.949f
                        outRgb[1] = 0.141f
                        outRgb[2] = 0.180f
                    }
                    p < 60 -> {
                        outRgb[0] = 1.000f
                        outRgb[1] = 0.780f
                        outRgb[2] = 0.161f
                    }
                    p < 65 -> {
                        val t = ((p - 60) / 5f).coerceIn(0f, 1f)
                        outRgb[0] = 0.22f + (0.06f - 0.22f) * t
                        outRgb[1] = 0.88f
                        outRgb[2] = 0.42f + (0.48f - 0.42f) * t
                    }
                    p < 85 -> {
                        val t = ((p - 65) / 20f).coerceIn(0f, 1f)
                        outRgb[0] = 0.06f + (0.05f - 0.06f) * t
                        outRgb[1] = 0.88f + (0.96f - 0.88f) * t
                        outRgb[2] = 0.48f + (0.68f - 0.48f) * t
                    }
                    else -> {
                        val t = ((p - 85) / 15f).coerceIn(0f, 1f)
                        outRgb[0] = 0.05f * (1f - t)
                        outRgb[1] = 0.96f + (0.90f - 0.96f) * t
                        outRgb[2] = 0.68f + (1.00f - 0.68f) * t
                    }
                }
            }
        }
    }

    fun unpackRgb24ZeroGc(rgb24: Int, outRgb: FloatArray) {
        outRgb[0] = ((rgb24 ushr 16) and 0xFF) / 255f
        outRgb[1] = ((rgb24 ushr 8) and 0xFF) / 255f
        outRgb[2] = (rgb24 and 0xFF) / 255f
    }
}
// EOF_VERIFIED: ColorMoodCatalog.kt
