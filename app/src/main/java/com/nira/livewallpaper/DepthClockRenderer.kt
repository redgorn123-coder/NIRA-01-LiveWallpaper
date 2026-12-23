package com.nira.livewallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface

/**
 * Layer 1.5 Depth-Effect Real-Time Clock Mask Renderer (V3.4.4 / VC 20).
 * - Drawn in ModularStageRenderer AFTER Layer 1 Stage & Layer 2 Pedestal Back, strictly BEHIND
 *   Layer 3 True Alpha Character so NIRA's hair/head/shoulders naturally occlude the lower edge
 *   of the large clock numerals (True Depth Effect!).
 * - Zero-GC & Zero Screen-Off Wakeup: reuses a single 640x360 ARGB_8888 Bitmap and redraws ONLY
 *   when (hour, minute, date, style, compactWeatherLabel) changes -> 0% per-frame CPU redraw!
 * - Renders pure white-alpha mask compatible with HOLO_HUD_FRAG (1 Texture Sampler in its own pass,
 *   preserving Global Max 7 Samplers <= 8 across all 10 shaders!).
 */
class DepthClockRenderer {
    companion object {
        const val TEX_WIDTH = 640
        const val TEX_HEIGHT = 360

        const val STYLE_FROST_GLASS = "frost_glass"
        const val STYLE_CYBER_OUTLINE = "cyber_outline"
        const val STYLE_MINIMAL_MONO = "minimal_mono"

        fun normalizeStyle(raw: String?): String {
            return when (raw?.trim()?.lowercase()) {
                STYLE_CYBER_OUTLINE -> STYLE_CYBER_OUTLINE
                STYLE_MINIMAL_MONO -> STYLE_MINIMAL_MONO
                else -> STYLE_FROST_GLASS
            }
        }
    }

    val bitmap: Bitmap = Bitmap.createBitmap(TEX_WIDTH, TEX_HEIGHT, Bitmap.Config.ARGB_8888)
    private val canvas: Canvas = Canvas(bitmap)

    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(232, 255, 255, 255)
        textSize = 27f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.16f
        textAlign = Paint.Align.CENTER
    }

    private val clockFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(236, 255, 255, 255)
        textSize = 188f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        letterSpacing = 0.03f
        textAlign = Paint.Align.CENTER
        style = Paint.Style.FILL
    }

    private val clockStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(245, 255, 255, 255)
        textSize = 188f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        letterSpacing = 0.03f
        textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE
        strokeWidth = 5.5f
    }

    private val frostFrameFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(36, 255, 255, 255)
        style = Paint.Style.FILL
    }

    private val frostFrameBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
    }

    private val frameRect = RectF(32f, 24f, TEX_WIDTH - 32f, TEX_HEIGHT - 24f)

    private var lastClockText: String = ""
    private var lastDateText: String = ""
    private var lastStyle: String = ""
    private var lastSubInfo: String = ""

    fun markDirty() {
        lastClockText = "__DIRTY__"
    }

    /**
     * Redraws offscreen Bitmap ONLY when minute, date, style, or compact info changes.
     * Returns true if GL texture needs texSubImage2D upload.
     */
    fun updateIfNeeded(
        clockHHmm: String,
        dateShort: String,
        style: String,
        compactInfo: String = ""
    ): Boolean {
        val normStyle = normalizeStyle(style)
        if (clockHHmm == lastClockText &&
            dateShort == lastDateText &&
            normStyle == lastStyle &&
            compactInfo == lastSubInfo
        ) {
            return false
        }
        lastClockText = clockHHmm
        lastDateText = dateShort
        lastStyle = normStyle
        lastSubInfo = compactInfo

        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val cx = TEX_WIDTH * 0.5f

        when (normStyle) {
            STYLE_FROST_GLASS -> {
                canvas.drawRoundRect(frameRect, 42f, 42f, frostFrameFillPaint)
                canvas.drawRoundRect(frameRect, 42f, 42f, frostFrameBorderPaint)
                clockFillPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                clockFillPaint.color = Color.argb(232, 255, 255, 255)
                clockFillPaint.textSize = 178f
                canvas.drawText(clockHHmm, cx, 260f, clockFillPaint)
            }
            STYLE_CYBER_OUTLINE -> {
                clockFillPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                clockFillPaint.color = Color.argb(68, 255, 255, 255)
                clockFillPaint.textSize = 174f
                clockStrokePaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                clockStrokePaint.textSize = 174f
                canvas.drawText(clockHHmm, cx, 258f, clockFillPaint)
                canvas.drawText(clockHHmm, cx, 258f, clockStrokePaint)
            }
            else -> {
                clockFillPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                clockFillPaint.color = Color.argb(226, 255, 255, 255)
                clockFillPaint.textSize = 182f
                canvas.drawText(clockHHmm, cx, 260f, clockFillPaint)
            }
        }

        val headerLine = if (compactInfo.isNotBlank()) "$dateShort  •  $compactInfo" else dateShort
        datePaint.textSize = 26f
        val maxW = TEX_WIDTH - 92f
        val measured = datePaint.measureText(headerLine)
        if (measured > maxW && measured > 0f) {
            datePaint.textSize = (26f * (maxW / measured)).coerceAtLeast(16f)
        }
        canvas.drawText(headerLine, cx, 78f, datePaint)
        return true
    }

    fun release() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
// EOF_VERIFIED: DepthClockRenderer.kt
