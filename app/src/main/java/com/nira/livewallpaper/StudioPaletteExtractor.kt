package com.nira.livewallpaper

import android.graphics.Bitmap
import androidx.palette.graphics.Palette
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Queue 4A Auto-Palette & AMOLED Contrast Clamper (V3.5.8 / VC 29).
 *
 * - Extracts Dominant, Vibrant, LightVibrant, Muted, and DarkMuted swatches locally via
 *   `androidx.palette:palette-ktx` (100% pure Java/Kotlin, 0 `.so` binaries, 100% Offline).
 * - Clamps extracted accents with pure-JVM WCAG 2.1 contrast math so every generated
 *   `ThemeSharedTokens` set stays crisp and legible on AMOLED dark glass (`#0A1220`)
 *   and round-trips cleanly through `ThemeSetManifest.parseJsonSafe()`.
 */
object StudioPaletteExtractor {

    const val AMOLED_GLASS_BG_RGB = 0x0A1220
    const val MIN_AMOLED_CONTRAST_RATIO = 4.5
    const val FALLBACK_PRIMARY_RGB = 0x00E5FF
    const val FALLBACK_ACCENT_RGB = 0xF5D061
    const val FALLBACK_SURFACE_RGB = 0x121B2E

    data class ExtractedStudioPalette(
        val sharedTokens: ThemeSharedTokens,
        val primaryRgb24: Int,
        val accentRgb24: Int,
        val bgTopArgb: Int,
        val bgBottomArgb: Int
    )

    fun relativeLuminance(rgb24: Int): Double {
        val r = ((rgb24 ushr 16) and 0xFF) / 255.0
        val g = ((rgb24 ushr 8) and 0xFF) / 255.0
        val b = (rgb24 and 0xFF) / 255.0
        val rl = if (r <= 0.03928) r / 12.92 else ((r + 0.055) / 1.055).pow(2.4)
        val gl = if (g <= 0.03928) g / 12.92 else ((g + 0.055) / 1.055).pow(2.4)
        val bl = if (b <= 0.03928) b / 12.92 else ((b + 0.055) / 1.055).pow(2.4)
        return 0.2126 * rl + 0.7152 * gl + 0.0722 * bl
    }

    fun contrastRatio(rgbA: Int, rgbB: Int): Double {
        val l1 = relativeLuminance(rgbA and 0xFFFFFF)
        val l2 = relativeLuminance(rgbB and 0xFFFFFF)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun formatHex6(rgb24: Int): String {
        val clean = rgb24 and 0xFFFFFF
        return String.format(Locale.US, "#%06X", clean)
    }

    fun formatRgbaCss(rgb24: Int, alpha: Float): String {
        val r = (rgb24 ushr 16) and 0xFF
        val g = (rgb24 ushr 8) and 0xFF
        val b = rgb24 and 0xFF
        val a = alpha.coerceIn(0.0f, 1.0f)
        return String.format(Locale.US, "rgba(%d, %d, %d, %.2f)", r, g, b, a)
    }

    /**
     * Pure-JVM AMOLED contrast clamper: lifts dark/muddy hues and preserves vivid saturation so
     * accent colors always achieve `>= minContrast` (default `4.5:1`) against `#0A1220` dark glass.
     */
    fun clampForAmoledReadability(
        rgb24: Int,
        minContrast: Double = MIN_AMOLED_CONTRAST_RATIO,
        bgRgb24: Int = AMOLED_GLASS_BG_RGB,
        fallbackRgb24: Int = FALLBACK_PRIMARY_RGB
    ): Int {
        val clean = rgb24 and 0xFFFFFF
        val hsl = rgbToHsl(clean)
        var h = hsl[0]
        var s = hsl[1]
        var l = hsl[2]

        // Near-black or achromatic muddy samples pick up a clean subtle cyber tint if completely dark
        if (l < 0.06f && s < 0.08f) {
            val fbHsl = rgbToHsl(fallbackRgb24 and 0xFFFFFF)
            h = fbHsl[0]
            s = fbHsl[1].coerceIn(0.55f, 0.85f)
            l = fbHsl[2].coerceIn(0.55f, 0.72f)
        } else {
            if (s < 0.22f) s = 0.30f
            if (l > 0.88f) l = 0.82f
        }

        var candidate = hslToRgb(h, s, l)
        var guard = 0
        while (contrastRatio(candidate, bgRgb24) < minContrast && l < 0.92f && guard < 24) {
            l = (l + 0.04f).coerceAtMost(0.92f)
            candidate = hslToRgb(h, s, l)
            guard++
        }
        if (contrastRatio(candidate, bgRgb24) < minContrast) {
            candidate = fallbackRgb24 and 0xFFFFFF
        }
        return candidate
    }

    /**
     * Pure-JVM swatch-to-tokens builder (100% unit-testable without Android Bitmap/Palette runtime).
     */
    fun buildPaletteFromSwatches(
        dominantRgb: Int?,
        vibrantRgb: Int?,
        lightVibrantRgb: Int?,
        mutedRgb: Int?,
        darkMutedRgb: Int?
    ): ExtractedStudioPalette {
        val rawPrimary = vibrantRgb ?: lightVibrantRgb ?: dominantRgb ?: mutedRgb ?: FALLBACK_PRIMARY_RGB
        val primary = clampForAmoledReadability(
            rgb24 = rawPrimary,
            minContrast = MIN_AMOLED_CONTRAST_RATIO,
            bgRgb24 = AMOLED_GLASS_BG_RGB,
            fallbackRgb24 = FALLBACK_PRIMARY_RGB
        )

        val rawAccentCandidate = listOfNotNull(lightVibrantRgb, mutedRgb, dominantRgb)
            .firstOrNull { cand: Int -> colorDistance(cand and 0xFFFFFF, primary) >= 75 }
            ?: shiftHueRgb(primary, 42.0f)
        val accent = clampForAmoledReadability(
            rgb24 = rawAccentCandidate,
            minContrast = MIN_AMOLED_CONTRAST_RATIO,
            bgRgb24 = AMOLED_GLASS_BG_RGB,
            fallbackRgb24 = FALLBACK_ACCENT_RGB
        )

        val rawSurface = darkMutedRgb ?: dominantRgb ?: FALLBACK_SURFACE_RGB
        val surfaceRgb = darkenForAmoledGlass(rawSurface)
        val bgTopRgb = scaleRgb(rawSurface, 0.28f, minFloor = 8, maxCap = 52)
        val bgBottomRgb = 0x040812

        val tokens = ThemeSharedTokens(
            fontFamily = "Inter_Geometric",
            primaryColorHex = formatHex6(primary),
            accentColorHex = formatHex6(accent),
            surfaceGlassCss = formatRgbaCss(surfaceRgb, 0.52f),
            borderStrokeCss = formatRgbaCss(primary, 0.48f),
            textPrimaryHex = "#FFFFFF"
        )
        return ExtractedStudioPalette(
            sharedTokens = tokens,
            primaryRgb24 = primary,
            accentRgb24 = accent,
            bgTopArgb = (0xFF shl 24) or bgTopRgb,
            bgBottomArgb = (0xFF shl 24) or bgBottomRgb
        )
    }

    /**
     * Extracts a cohesive AMOLED-safe 4-in-1 palette directly from a cropped user photo Bitmap
     * using `androidx.palette:palette-ktx`.
     */
    fun extractFromBitmap(bitmap: Bitmap): ExtractedStudioPalette {
        return try {
            val palette = Palette.from(bitmap)
                .maximumColorCount(16)
                .resizeBitmapArea(112 * 112)
                .generate()
            buildPaletteFromSwatches(
                dominantRgb = palette.dominantSwatch?.rgb,
                vibrantRgb = palette.vibrantSwatch?.rgb,
                lightVibrantRgb = palette.lightVibrantSwatch?.rgb,
                mutedRgb = palette.mutedSwatch?.rgb,
                darkMutedRgb = palette.darkMutedSwatch?.rgb
            )
        } catch (_: Throwable) {
            buildPaletteFromSwatches(null, null, null, null, null)
        }
    }

    private fun darkenForAmoledGlass(rgb24: Int): Int {
        return scaleRgb(rgb24, 0.22f, minFloor = 10, maxCap = 42)
    }

    private fun scaleRgb(rgb24: Int, factor: Float, minFloor: Int, maxCap: Int): Int {
        val r = (((rgb24 ushr 16) and 0xFF) * factor).roundToInt().coerceIn(minFloor, maxCap)
        val g = (((rgb24 ushr 8) and 0xFF) * factor).roundToInt().coerceIn(minFloor, maxCap)
        val b = ((rgb24 and 0xFF) * factor).roundToInt().coerceIn(minFloor, maxCap)
        return (r shl 16) or (g shl 8) or b
    }

    private fun colorDistance(rgbA: Int, rgbB: Int): Int {
        val dr = ((rgbA ushr 16) and 0xFF) - ((rgbB ushr 16) and 0xFF)
        val dg = ((rgbA ushr 8) and 0xFF) - ((rgbB ushr 8) and 0xFF)
        val db = (rgbA and 0xFF) - (rgbB and 0xFF)
        return abs(dr) + abs(dg) + abs(db)
    }

    private fun shiftHueRgb(rgb24: Int, deltaDeg: Float): Int {
        val hsl = rgbToHsl(rgb24 and 0xFFFFFF)
        val newH = ((hsl[0] + deltaDeg) % 360f + 360f) % 360f
        return hslToRgb(newH, hsl[1].coerceIn(0.45f, 0.90f), hsl[2].coerceIn(0.54f, 0.78f))
    }

    private fun rgbToHsl(rgb24: Int): FloatArray {
        val r = ((rgb24 ushr 16) and 0xFF) / 255f
        val g = ((rgb24 ushr 8) and 0xFF) / 255f
        val b = (rgb24 and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) * 0.5f
        val s: Float
        val h: Float
        if (delta < 0.0001f) {
            s = 0f
            h = 0f
        } else {
            s = delta / (1f - abs(2f * l - 1f)).coerceAtLeast(0.0001f)
            val rawH = when (maxC) {
                r -> ((g - b) / delta) % 6f
                g -> ((b - r) / delta) + 2f
                else -> ((r - g) / delta) + 4f
            }
            h = ((rawH * 60f) + 360f) % 360f
        }
        return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslToRgb(hDeg: Float, s: Float, l: Float): Int {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs(((hDeg / 60f) % 2f) - 1f))
        val m = l - c * 0.5f
        val r1: Float
        val g1: Float
        val b1: Float
        when {
            hDeg < 60f -> { r1 = c; g1 = x; b1 = 0f }
            hDeg < 120f -> { r1 = x; g1 = c; b1 = 0f }
            hDeg < 180f -> { r1 = 0f; g1 = c; b1 = x }
            hDeg < 240f -> { r1 = 0f; g1 = x; b1 = c }
            hDeg < 300f -> { r1 = x; g1 = 0f; b1 = c }
            else -> { r1 = c; g1 = 0f; b1 = x }
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }
}
// EOF_VERIFIED: StudioPaletteExtractor.kt
