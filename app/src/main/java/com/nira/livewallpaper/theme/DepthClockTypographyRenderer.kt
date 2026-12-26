package com.nira.livewallpaper.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import com.nira.livewallpaper.DepthClockRenderer

/**
 * Queue 9B-1 (V3.7.2 / VC 38) Pure Additive Layer 1.5 Depth Clock Typography Renderer.
 *
 * - Leaves locked DepthClockRenderer.kt 100% untouched (0 overrides).
 * - Preserves identical 640x360 ARGB_8888 white-alpha mask contract for HOLO_HUD_FRAG (1 sampler <= 8).
 * - Strictly Zero-GC inside onDrawFrame(): reuses a single persistent Bitmap & Paint pool and redraws
 *   ONLY when minute, 12h/24h, date visibility, frame style, font style, or compact weather info changes.
 * - Supports all 3 frame styles (Frost Glass / Cyber Outline / Minimal Mono) x 5 Font Styles
 *   (TECH_MONO, BOLD_MODERN_SANS, THIN_LUXURY, CONDENSED_TALL, VERTICAL_SIDE).
 * - Strictly Kotlin 2.2.10 K2 safe (0 Paint/Canvas shadowing, 0 local functions).
 */
class DepthClockTypographyRenderer {

    companion object {
        const val TEX_WIDTH = DepthClockRenderer.TEX_WIDTH
        const val TEX_HEIGHT = DepthClockRenderer.TEX_HEIGHT
    }

    val bitmap: Bitmap = Bitmap.createBitmap(TEX_WIDTH, TEX_HEIGHT, Bitmap.Config.ARGB_8888)
    private val maskCanvas: Canvas = Canvas(bitmap)

    // Pre-allocated Typeface cache (Zero-GC during minute redraws)
    private val tfTechMono: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val tfBoldModernSans: Typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
    private val tfThinLuxury: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    private val tfCondensedTall: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val tfVerticalSide: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val amPmPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clockFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clockStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frostFrameFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frostFrameBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frameRect = RectF(32f, 24f, TEX_WIDTH - 32f, TEX_HEIGHT - 24f)

    private var lastClockText: String = ""
    private var lastAmPmText: String = ""
    private var lastDateText: String = ""
    private var lastFrameStyle: String = ""
    private var lastFontStyle: String = ""
    private var lastSubInfo: String = ""
    private var lastShowDate: Boolean = true

    init {
        datePaint.color = Color.argb(232, 255, 255, 255)
        datePaint.textSize = 26f
        datePaint.typeface = tfTechMono
        datePaint.letterSpacing = 0.16f
        datePaint.textAlign = Paint.Align.CENTER

        amPmPaint.color = Color.argb(215, 255, 255, 255)
        amPmPaint.textSize = 30f
        amPmPaint.typeface = tfTechMono
        amPmPaint.letterSpacing = 0.12f
        amPmPaint.textAlign = Paint.Align.LEFT

        clockFillPaint.color = Color.argb(236, 255, 255, 255)
        clockFillPaint.textSize = 182f
        clockFillPaint.typeface = tfTechMono
        clockFillPaint.textAlign = Paint.Align.CENTER
        clockFillPaint.style = Paint.Style.FILL

        clockStrokePaint.color = Color.argb(245, 255, 255, 255)
        clockStrokePaint.textSize = 182f
        clockStrokePaint.typeface = tfTechMono
        clockStrokePaint.textAlign = Paint.Align.CENTER
        clockStrokePaint.style = Paint.Style.STROKE
        clockStrokePaint.strokeWidth = 5.0f

        frostFrameFillPaint.color = Color.argb(36, 255, 255, 255)
        frostFrameFillPaint.style = Paint.Style.FILL

        frostFrameBorderPaint.color = Color.argb(115, 255, 255, 255)
        frostFrameBorderPaint.style = Paint.Style.STROKE
        frostFrameBorderPaint.strokeWidth = 2.6f
    }

    fun markDirty() {
        lastClockText = "__DIRTY__"
    }

    /**
     * Redraws offscreen white-alpha Bitmap ONLY when displayed time, date, font, frame style, or subInfo changes.
     * Returns true when GL texture needs texSubImage2D upload.
     */
    fun updateIfNeeded(
        hour24: Int,
        minute: Int,
        is24Hour: Boolean,
        dateShort: String,
        showDate: Boolean,
        frameStyle: String,
        fontStyle: String,
        compactInfo: String = ""
    ): Boolean {
        val clockDigits = VisualVarietyCore.formatClockDigits(hour24, minute, is24Hour)
        val amPm = VisualVarietyCore.formatClockAmPmSuffix(hour24, is24Hour)
        val normFrame = DepthClockRenderer.normalizeStyle(frameStyle)
        val normFont = VisualVarietyCore.normalizeClockFontStyle(fontStyle)

        if (clockDigits == lastClockText &&
            amPm == lastAmPmText &&
            dateShort == lastDateText &&
            normFrame == lastFrameStyle &&
            normFont == lastFontStyle &&
            compactInfo == lastSubInfo &&
            showDate == lastShowDate
        ) {
            return false
        }

        lastClockText = clockDigits
        lastAmPmText = amPm
        lastDateText = dateShort
        lastFrameStyle = normFrame
        lastFontStyle = normFont
        lastSubInfo = compactInfo
        lastShowDate = showDate

        maskCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val cx = TEX_WIDTH * 0.5f

        // 1. Optional Frost Glass Frame Backdrop (preserves V3.4.4 frame styles)
        if (normFrame == DepthClockRenderer.STYLE_FROST_GLASS) {
            maskCanvas.drawRoundRect(frameRect, 42f, 42f, frostFrameFillPaint)
            maskCanvas.drawRoundRect(frameRect, 42f, 42f, frostFrameBorderPaint)
        }

        // 2. Configure Typography Paint for selected Font Style
        configureTypographyPaints(normFont, normFrame)

        // 3. Render Clock Numerals (Horizontal 4 fonts vs Vertical Stacked Side layout)
        if (normFont == VisualVarietyCore.CLOCK_FONT_VERTICAL_SIDE) {
            val parts = clockDigits.split(":")
            val hourPart = parts.getOrElse(0) { "12" }.padStart(2, '0')
            val minPart = parts.getOrElse(1) { "00" }.padStart(2, '0')
            val sideX = TEX_WIDTH * 0.72f
            drawClockString(hourPart, sideX, 178f, normFrame)
            drawClockString(minPart, sideX, 304f, normFrame)
            if (amPm.isNotEmpty()) {
                amPmPaint.textAlign = Paint.Align.CENTER
                amPmPaint.textSize = 24f
                maskCanvas.drawText(amPm, sideX, 338f, amPmPaint)
            }
            if (showDate) {
                val headerLine = buildHeaderLine(dateShort, compactInfo)
                if (headerLine.isNotEmpty()) {
                    datePaint.textAlign = Paint.Align.LEFT
                    datePaint.textSize = 24f
                    val maxLeftW = TEX_WIDTH * 0.46f
                    val measured = datePaint.measureText(headerLine)
                    if (measured > maxLeftW && measured > 0f) {
                        datePaint.textSize = (24f * (maxLeftW / measured)).coerceAtLeast(15f)
                    }
                    maskCanvas.drawText(headerLine, 54f, 198f, datePaint)
                }
            }
            return true
        }

        val baselineY = if (showDate) 264f else 236f
        drawClockString(clockDigits, cx, baselineY, normFrame)

        if (amPm.isNotEmpty()) {
            val digitsW = clockFillPaint.measureText(clockDigits)
            val amPmX = (cx + digitsW * 0.5f + 10f).coerceAtMost(TEX_WIDTH - 76f)
            amPmPaint.textAlign = Paint.Align.LEFT
            amPmPaint.textSize = 28f
            maskCanvas.drawText(amPm, amPmX, baselineY - 6f, amPmPaint)
        }

        if (showDate) {
            val headerLine = buildHeaderLine(dateShort, compactInfo)
            if (headerLine.isNotEmpty()) {
                datePaint.textAlign = Paint.Align.CENTER
                datePaint.textSize = 26f
                val maxW = TEX_WIDTH - 92f
                val measured = datePaint.measureText(headerLine)
                if (measured > maxW && measured > 0f) {
                    datePaint.textSize = (26f * (maxW / measured)).coerceAtLeast(16f)
                }
                maskCanvas.drawText(headerLine, cx, 78f, datePaint)
            }
        }
        return true
    }

    private fun configureTypographyPaints(fontStyle: String, frameStyle: String) {
        val isOutline = (frameStyle == DepthClockRenderer.STYLE_CYBER_OUTLINE)
        when (fontStyle) {
            VisualVarietyCore.CLOCK_FONT_BOLD_MODERN_SANS -> {
                clockFillPaint.typeface = tfBoldModernSans
                clockStrokePaint.typeface = tfBoldModernSans
                clockFillPaint.textSize = 186f
                clockStrokePaint.textSize = 186f
                clockFillPaint.letterSpacing = -0.02f
                clockStrokePaint.letterSpacing = -0.02f
                clockFillPaint.textScaleX = 1.0f
                clockStrokePaint.textScaleX = 1.0f
                clockStrokePaint.strokeWidth = 5.5f
            }
            VisualVarietyCore.CLOCK_FONT_THIN_LUXURY -> {
                clockFillPaint.typeface = tfThinLuxury
                clockStrokePaint.typeface = tfThinLuxury
                clockFillPaint.textSize = 192f
                clockStrokePaint.textSize = 192f
                clockFillPaint.letterSpacing = 0.08f
                clockStrokePaint.letterSpacing = 0.08f
                clockFillPaint.textScaleX = 1.0f
                clockStrokePaint.textScaleX = 1.0f
                clockStrokePaint.strokeWidth = 3.2f
            }
            VisualVarietyCore.CLOCK_FONT_CONDENSED_TALL -> {
                clockFillPaint.typeface = tfCondensedTall
                clockStrokePaint.typeface = tfCondensedTall
                clockFillPaint.textSize = 210f
                clockStrokePaint.textSize = 210f
                clockFillPaint.letterSpacing = 0.02f
                clockStrokePaint.letterSpacing = 0.02f
                clockFillPaint.textScaleX = 0.78f
                clockStrokePaint.textScaleX = 0.78f
                clockStrokePaint.strokeWidth = 4.6f
            }
            VisualVarietyCore.CLOCK_FONT_VERTICAL_SIDE -> {
                clockFillPaint.typeface = tfVerticalSide
                clockStrokePaint.typeface = tfVerticalSide
                clockFillPaint.textSize = 136f
                clockStrokePaint.textSize = 136f
                clockFillPaint.letterSpacing = 0.06f
                clockStrokePaint.letterSpacing = 0.06f
                clockFillPaint.textScaleX = 0.94f
                clockStrokePaint.textScaleX = 0.94f
                clockStrokePaint.strokeWidth = 4.4f
            }
            else -> {
                // TECH_MONO
                clockFillPaint.typeface = tfTechMono
                clockStrokePaint.typeface = tfTechMono
                clockFillPaint.textSize = 176f
                clockStrokePaint.textSize = 176f
                clockFillPaint.letterSpacing = 0.03f
                clockStrokePaint.letterSpacing = 0.03f
                clockFillPaint.textScaleX = 1.0f
                clockStrokePaint.textScaleX = 1.0f
                clockStrokePaint.strokeWidth = 5.2f
            }
        }
        clockFillPaint.color = if (isOutline) Color.argb(68, 255, 255, 255) else Color.argb(236, 255, 255, 255)
    }

    private fun drawClockString(textStr: String, xPos: Float, yPos: Float, frameStyle: String) {
        maskCanvas.drawText(textStr, xPos, yPos, clockFillPaint)
        if (frameStyle == DepthClockRenderer.STYLE_CYBER_OUTLINE) {
            maskCanvas.drawText(textStr, xPos, yPos, clockStrokePaint)
        }
    }

    private fun buildHeaderLine(dateShort: String, compactInfo: String): String {
        val cleanDate = dateShort.trim()
        val cleanInfo = compactInfo.trim()
        return when {
            cleanDate.isNotEmpty() && cleanInfo.isNotEmpty() -> "$cleanDate  •  $cleanInfo"
            cleanDate.isNotEmpty() -> cleanDate
            else -> cleanInfo
        }
    }

    fun release() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
// EOF_VERIFIED: DepthClockTypographyRenderer.kt
