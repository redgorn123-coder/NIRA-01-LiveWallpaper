package com.nira.livewallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Queue 4B Deterministic Procedural GLSL Background & Filter Generator (V3.5.9 / VC 30 — 0 Texture Samplers).
 *
 * - Provides 5 AMOLED-safe procedural background scenes (`CYBER_GRID`, `NEON_AURORA`, `PLASMA_WAVE`,
 *   `DEEP_STARFIELD`, `OBSIDIAN_PULSE`) plus 6 uniform-only tint/filter presets.
 * - Strictly 0 extra texture samplers (global GLES 2.0 ceiling remains <= 8 units `GL_TEXTURE0..GL_TEXTURE7`).
 * - Pure-JVM deterministic seed -> uniform parameter mapping + AMOLED burn-in luminance cap (`<= 0.72`)
 *   + auto-synthesized WCAG `>= 4.5:1` 4-in-1 `sharedTokens` palette.
 */
object StudioProceduralGlslGenerator {

    const val DEFAULT_SEED = 0x4E495241L // "NIRA"
    const val MAX_AMOLED_CHANNEL_LUMA = 0.72f

    // 5 Procedural Scene Presets
    const val PRESET_CYBER_GRID = "CYBER_GRID"
    const val PRESET_NEON_AURORA = "NEON_AURORA"
    const val PRESET_PLASMA_WAVE = "PLASMA_WAVE"
    const val PRESET_DEEP_STARFIELD = "DEEP_STARFIELD"
    const val PRESET_OBSIDIAN_PULSE = "OBSIDIAN_PULSE"

    // 6 Uniform Tint / Filter Presets (0 extra samplers)
    const val FILTER_NONE = "NONE"
    const val FILTER_CYBER_CYAN = "CYBER_CYAN"
    const val FILTER_SOLAR_GOLD = "SOLAR_GOLD"
    const val FILTER_CRIMSON_PULSE = "CRIMSON_PULSE"
    const val FILTER_EMERALD_MATRIX = "EMERALD_MATRIX"
    const val FILTER_AMOLED_NOIR = "AMOLED_NOIR"

    data class ProceduralPresetDescriptor(
        val presetId: String,
        val shaderIndex: Int,
        val labelEn: String,
        val labelTh: String,
        val baseColorARgb24: Int,
        val baseColorBRgb24: Int,
        val baseColorCRgb24: Int
    )

    data class FilterPresetDescriptor(
        val filterId: String,
        val labelEn: String,
        val labelTh: String,
        val tintRgb24: Int,
        val strength: Float
    )

    data class SeedUniformParams(
        val presetId: String,
        val presetIndex: Int,
        val seed: Long,
        val filterId: String,
        val seedA: Float,
        val seedB: Float,
        val seedC: Float,
        val seedD: Float,
        val colorARgb24: Int,
        val colorBRgb24: Int,
        val colorCRgb24: Int,
        val filterTintRgb24: Int,
        val filterStrength: Float,
        val speedScale: Float,
        val densityScale: Float
    ) {
        fun colorAR(): Float = ((colorARgb24 ushr 16) and 0xFF) / 255f
        fun colorAG(): Float = ((colorARgb24 ushr 8) and 0xFF) / 255f
        fun colorAB(): Float = (colorARgb24 and 0xFF) / 255f

        fun colorBR(): Float = ((colorBRgb24 ushr 16) and 0xFF) / 255f
        fun colorBG(): Float = ((colorBRgb24 ushr 8) and 0xFF) / 255f
        fun colorBB(): Float = (colorBRgb24 and 0xFF) / 255f

        fun colorCR(): Float = ((colorCRgb24 ushr 16) and 0xFF) / 255f
        fun colorCG(): Float = ((colorCRgb24 ushr 8) and 0xFF) / 255f
        fun colorCB(): Float = (colorCRgb24 and 0xFF) / 255f

        fun filterR(): Float = ((filterTintRgb24 ushr 16) and 0xFF) / 255f
        fun filterG(): Float = ((filterTintRgb24 ushr 8) and 0xFF) / 255f
        fun filterB(): Float = (filterTintRgb24 and 0xFF) / 255f
    }

    val PRESETS: List<ProceduralPresetDescriptor> = listOf(
        ProceduralPresetDescriptor(
            presetId = PRESET_CYBER_GRID,
            shaderIndex = 0,
            labelEn = "Cyber Grid",
            labelTh = "กริดไซเบอร์",
            baseColorARgb24 = 0x050D1E,
            baseColorBRgb24 = 0x00A8C8,
            baseColorCRgb24 = 0x1A428A
        ),
        ProceduralPresetDescriptor(
            presetId = PRESET_NEON_AURORA,
            shaderIndex = 1,
            labelEn = "Neon Aurora",
            labelTh = "แสงเหนือนีออน",
            baseColorARgb24 = 0x040E1A,
            baseColorBRgb24 = 0x09B88A,
            baseColorCRgb24 = 0x5B35B5
        ),
        ProceduralPresetDescriptor(
            presetId = PRESET_PLASMA_WAVE,
            shaderIndex = 2,
            labelEn = "Plasma Wave",
            labelTh = "คลื่นพลาสมา",
            baseColorARgb24 = 0x0A081A,
            baseColorBRgb24 = 0x2588D8,
            baseColorCRgb24 = 0xB8327A
        ),
        ProceduralPresetDescriptor(
            presetId = PRESET_DEEP_STARFIELD,
            shaderIndex = 3,
            labelEn = "Deep Starfield",
            labelTh = "อวกาศดาวลึก",
            baseColorARgb24 = 0x02040A,
            baseColorBRgb24 = 0x389CE0,
            baseColorCRgb24 = 0xB89844
        ),
        ProceduralPresetDescriptor(
            presetId = PRESET_OBSIDIAN_PULSE,
            shaderIndex = 4,
            labelEn = "Obsidian Pulse",
            labelTh = "ออบซิเดียนพัลส์",
            baseColorARgb24 = 0x020306,
            baseColorBRgb24 = 0x00B2CC,
            baseColorCRgb24 = 0xC89624
        )
    )

    val FILTERS: List<FilterPresetDescriptor> = listOf(
        FilterPresetDescriptor(FILTER_NONE, "Original", "ปกติ", 0x000000, 0.0f),
        FilterPresetDescriptor(FILTER_CYBER_CYAN, "Cyber Cyan", "ไซเบอร์ไซแอน", 0x00D4F5, 0.28f),
        FilterPresetDescriptor(FILTER_SOLAR_GOLD, "Solar Gold", "ทองโซลาร์", 0xE8B43C, 0.26f),
        FilterPresetDescriptor(FILTER_CRIMSON_PULSE, "Crimson Pulse", "แดงคริมสัน", 0xE03C5C, 0.28f),
        FilterPresetDescriptor(FILTER_EMERALD_MATRIX, "Emerald Matrix", "มรกตเมทริกซ์", 0x14CC8C, 0.26f),
        FilterPresetDescriptor(FILTER_AMOLED_NOIR, "AMOLED Noir", "AMOLED มืดลึก", 0x04070E, 0.42f)
    )

    fun normalizePresetId(raw: String?): String {
        val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return PRESETS.firstOrNull { it.presetId == clean }?.presetId ?: PRESET_CYBER_GRID
    }

    fun normalizeFilterId(raw: String?): String {
        val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return FILTERS.firstOrNull { it.filterId == clean }?.filterId ?: FILTER_NONE
    }

    fun findPreset(presetId: String?): ProceduralPresetDescriptor {
        val safe = normalizePresetId(presetId)
        return PRESETS.first { it.presetId == safe }
    }

    fun findFilter(filterId: String?): FilterPresetDescriptor {
        val safe = normalizeFilterId(filterId)
        return FILTERS.first { it.filterId == safe }
    }

    fun nextDeterministicSeed(currentSeed: Long): Long {
        var z = currentSeed + 0x9E3779B97F4A7C15UL.toLong()
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
        val mixed = z xor (z ushr 31)
        return if (mixed == 0L) DEFAULT_SEED else abs(mixed) and 0x7FFFFFFFL
    }

    /**
     * Pure-JVM deterministic SplitMix64 seed -> uniform parameters with AMOLED burn-in luminance cap.
     */
    fun computeSeedParams(
        presetId: String,
        seed: Long,
        filterId: String = FILTER_NONE
    ): SeedUniformParams {
        val preset = findPreset(presetId)
        val filter = findFilter(filterId)
        val s1 = splitMixUnitFloat(seed xor (preset.shaderIndex.toLong() * 0x9E3779B9L + 17L))
        val s2 = splitMixUnitFloat(seed * 31L + 0x517CC1B7L)
        val s3 = splitMixUnitFloat(seed * 131L + 0x2545F491L)
        val s4 = splitMixUnitFloat(seed * 997L + 0x7F4A7C15L)

        val colA = clampAmoledSafeRgb24(varyRgb24(preset.baseColorARgb24, s1, 0.14f), 0.16f)
        val colB = clampAmoledSafeRgb24(varyRgb24(preset.baseColorBRgb24, s2, 0.22f), MAX_AMOLED_CHANNEL_LUMA)
        val colC = clampAmoledSafeRgb24(varyRgb24(preset.baseColorCRgb24, s3, 0.24f), MAX_AMOLED_CHANNEL_LUMA)

        return SeedUniformParams(
            presetId = preset.presetId,
            presetIndex = preset.shaderIndex,
            seed = seed,
            filterId = filter.filterId,
            seedA = s1,
            seedB = s2,
            seedC = s3,
            seedD = s4,
            colorARgb24 = colA,
            colorBRgb24 = colB,
            colorCRgb24 = colC,
            filterTintRgb24 = filter.tintRgb24,
            filterStrength = filter.strength,
            speedScale = 0.65f + s4 * 0.60f,
            densityScale = 0.80f + s2 * 0.55f
        )
    }

    /**
     * Synthesizes a guaranteed WCAG >= 4.5:1 AMOLED 4-in-1 palette from procedural seed params.
     */
    fun buildExtractedPalette(params: SeedUniformParams): StudioPaletteExtractor.ExtractedStudioPalette {
        val accentBase = if (params.filterStrength > 0.05f && params.filterId != FILTER_AMOLED_NOIR) {
            params.filterTintRgb24
        } else {
            params.colorCRgb24
        }
        return StudioPaletteExtractor.buildPaletteFromSwatches(
            dominantRgb = params.colorARgb24,
            vibrantRgb = params.colorBRgb24,
            lightVibrantRgb = accentBase,
            mutedRgb = params.colorCRgb24,
            darkMutedRgb = params.colorARgb24
        )
    }

    /**
     * Renders a crisp 9:16 offline preview/thumbnail/poster Bitmap matching the procedural preset & seed
     * (used for My Studio cards, preview dialog, and static fallback without requiring an EGL FBO).
     */
    fun renderProceduralPreviewBitmap(
        params: SeedUniformParams,
        width: Int = 540,
        height: Int = 960
    ): Bitmap {
        val safeW = width.coerceIn(180, 1080)
        val safeH = height.coerceIn(320, 1920)
        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvasRef = Canvas(out)
        val wf = safeW.toFloat()
        val hf = safeH.toFloat()

        val bgTop = (0xFF shl 24) or params.colorARgb24
        val bgMid = (0xFF shl 24) or blendRgb24(params.colorARgb24, params.colorCRgb24, 0.34f)
        val bgBottom = (0xFF shl 24) or blendRgb24(params.colorARgb24, 0x020408, 0.65f)
        val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, hf,
                intArrayOf(bgTop, bgMid, bgBottom),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvasRef.drawRect(0f, 0f, wf, hf, gradPaint)

        val primaryColor = (0xFF shl 24) or params.colorBRgb24
        val secondaryColor = (0xFF shl 24) or params.colorCRgb24

        when (params.presetId) {
            PRESET_CYBER_GRID -> {
                val horizonY = hf * (0.48f + params.seedA * 0.10f)
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf * 0.5f, horizonY, wf * 0.72f,
                        intArrayOf((0x66 shl 24) or params.colorBRgb24, 0x00000000),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvasRef.drawRect(0f, horizonY - wf * 0.65f, wf, horizonY + wf * 0.65f, glowPaint)

                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = (0x88 shl 24) or params.colorBRgb24
                    strokeWidth = (safeW / 270f).coerceAtLeast(1.2f)
                }
                for (i in 0..9) {
                    val t = i / 9f
                    val y = horizonY + (hf - horizonY) * (t * t)
                    canvasRef.drawLine(0f, y, wf, y, linePaint)
                }
                for (j in -5..5) {
                    val topX = wf * 0.5f + j * wf * 0.08f
                    val botX = wf * 0.5f + j * wf * 0.30f
                    canvasRef.drawLine(topX, horizonY, botX, hf, linePaint)
                }
            }
            PRESET_NEON_AURORA -> {
                for (band in 0 until 4) {
                    val cx = wf * (0.20f + band * 0.22f + (params.seedB - 0.5f) * 0.14f)
                    val cy = hf * (0.28f + band * 0.14f)
                    val col = if (band % 2 == 0) params.colorBRgb24 else params.colorCRgb24
                    val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            cx, cy, wf * 0.58f,
                            intArrayOf((0x68 shl 24) or col, 0x00000000),
                            floatArrayOf(0f, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvasRef.drawCircle(cx, cy, wf * 0.58f, bandPaint)
                }
            }
            PRESET_PLASMA_WAVE -> {
                val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = (safeW / 140f).coerceAtLeast(2.0f)
                }
                for (wIdx in 0 until 7) {
                    val frac = wIdx / 6f
                    val colRgb = blendRgb24(params.colorBRgb24, params.colorCRgb24, frac)
                    wavePaint.color = (0x72 shl 24) or colRgb
                    val baseY = hf * (0.20f + frac * 0.62f)
                    var prevX = 0f
                    var prevY = baseY
                    for (step in 1..24) {
                        val nx = step / 24f
                        val px = nx * wf
                        val py = baseY + sin(nx * 6.283f * params.densityScale + wIdx + params.seedC * 6.28f) * (hf * 0.045f)
                        canvasRef.drawLine(prevX, prevY, px, py, wavePaint)
                        prevX = px
                        prevY = py
                    }
                }
            }
            PRESET_DEEP_STARFIELD -> {
                val nebulaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf * (0.35f + params.seedA * 0.30f), hf * 0.42f, wf * 0.70f,
                        intArrayOf((0x44 shl 24) or params.colorCRgb24, 0x00000000),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvasRef.drawRect(0f, 0f, wf, hf, nebulaPaint)
                val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
                var st = params.seed xor 0x55AA33L
                for (s in 0 until 84) {
                    st = nextDeterministicSeed(st + s.toLong())
                    val sx = ((st and 0xFFFFL) / 65535f) * wf
                    val sy = (((st ushr 16) and 0xFFFFL) / 65535f) * hf
                    val rad = (1.1f + (s % 3) * 0.75f) * (safeW / 540f).coerceAtLeast(0.6f)
                    starPaint.color = if (s % 5 == 0) primaryColor else if (s % 7 == 0) secondaryColor else 0xD8EAF7FF.toInt()
                    canvasRef.drawCircle(sx, sy, rad, starPaint)
                }
            }
            else -> {
                // OBSIDIAN_PULSE
                val cx = wf * 0.5f
                val cy = hf * 0.52f
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = (safeW / 180f).coerceAtLeast(1.8f)
                }
                for (rIdx in 1..6) {
                    val radius = wf * (0.10f + rIdx * 0.11f)
                    val colRgb = if (rIdx % 2 == 0) params.colorCRgb24 else params.colorBRgb24
                    ringPaint.color = (((125 - rIdx * 15).coerceAtLeast(24)) shl 24) or colRgb
                    canvasRef.drawCircle(cx, cy, radius, ringPaint)
                }
            }
        }

        if (params.filterStrength > 0.01f) {
            val tintAlpha = (params.filterStrength * 145f).toInt().coerceIn(0, 128)
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = (tintAlpha shl 24) or params.filterTintRgb24
                this.style = Paint.Style.FILL
            }
            canvasRef.drawRect(0f, 0f, wf, hf, tintPaint)
        }
        return out
    }

    /**
     * Pure-JVM static audit helper returning the exact number of `sampler2D` + `samplerExternalOES`
     * declarations in a GLSL fragment shader string (must equal `0` for procedural shaders).
     */
    fun auditShaderSamplerCount(shaderSource: String): Int {
        val regex = Regex("\\buniform\\s+(sampler2D|samplerExternalOES|samplerCube)\\b")
        return regex.findAll(shaderSource).count()
    }

    fun relativeLuma24(rgb24: Int): Float {
        val r = ((rgb24 ushr 16) and 0xFF) / 255f
        val g = ((rgb24 ushr 8) and 0xFF) / 255f
        val b = (rgb24 and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    private fun splitMixUnitFloat(raw: Long): Float {
        var z = raw + 0x9E3779B97F4A7C15UL.toLong()
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
        val bits = ((z xor (z ushr 31)) ushr 40).toInt() and 0xFFFFFF
        return bits / 16777215f
    }

    private fun varyRgb24(baseRgb24: Int, unit: Float, amplitude: Float): Int {
        val angle = (unit - 0.5f) * 6.283185f * amplitude
        val r = ((baseRgb24 ushr 16) and 0xFF) / 255f
        val g = ((baseRgb24 ushr 8) and 0xFF) / 255f
        val b = (baseRgb24 and 0xFF) / 255f
        val nr = (r + sin(angle) * 0.18f).coerceIn(0.01f, 0.92f)
        val ng = (g + cos(angle) * 0.12f).coerceIn(0.01f, 0.92f)
        val nb = (b - sin(angle) * 0.15f).coerceIn(0.01f, 0.92f)
        return ((nr * 255f).toInt() shl 16) or ((ng * 255f).toInt() shl 8) or (nb * 255f).toInt()
    }

    private fun clampAmoledSafeRgb24(rgb24: Int, maxLuma: Float): Int {
        val luma = relativeLuma24(rgb24)
        if (luma <= maxLuma || luma <= 0.001f) return rgb24
        val scale = (maxLuma / luma).coerceIn(0.1f, 1.0f)
        val r = (((rgb24 ushr 16) and 0xFF) * scale).toInt().coerceIn(0, 255)
        val g = (((rgb24 ushr 8) and 0xFF) * scale).toInt().coerceIn(0, 255)
        val b = ((rgb24 and 0xFF) * scale).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun blendRgb24(aRgb24: Int, bRgb24: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val ar = (aRgb24 ushr 16) and 0xFF
        val ag = (aRgb24 ushr 8) and 0xFF
        val ab = aRgb24 and 0xFF
        val br = (bRgb24 ushr 16) and 0xFF
        val bg = (bRgb24 ushr 8) and 0xFF
        val bb = bRgb24 and 0xFF
        val r = (ar + (br - ar) * k).toInt().coerceIn(0, 255)
        val g = (ag + (bg - ag) * k).toInt().coerceIn(0, 255)
        val b = (ab + (bb - ab) * k).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }
}
// EOF_VERIFIED: StudioProceduralGlslGenerator.kt
