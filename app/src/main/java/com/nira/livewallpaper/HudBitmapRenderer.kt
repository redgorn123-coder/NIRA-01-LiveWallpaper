package com.nira.livewallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Typeface

/**
 * Zero-GC Layer 4A Frameless Digital Hologram HUD White-Alpha Mask Generator (V2.0.1 -> V3.1.0).
 * - 100% Capsule/Border/Background-Box Removed.
 * - Renders pure White Mask Alpha onto cached 640x208 ARGB_8888 bitmap ONLY when battery %, charging,
 *   or greetingText changes.
 * - Upper strip (uv.y < 0.24) carries the time-of-day Unlock Greeting ("GOOD MORNING" / "GOOD AFTERNOON"
 *   / "GOOD EVENING" / "WELCOME BACK") faded smoothly by HOLO_HUD_FRAG uGreetAlpha.
 */
class HudBitmapRenderer {
    companion object {
        const val HUD_TEX_WIDTH = 640
        const val HUD_TEX_HEIGHT = 208

        // Locked Real-Code Spec Parameters (Preserved 100% from V2.0.1)
        const val HOLO_FONT_STYLE = "tech_mono"
        const val HOLO_LAYOUT_MODE = "digits_compact_zone"
        // Safe default HUD_Y = 79.0f clears vivo/OEM Home page indicator dots & Picker bottom toast (V3.7.3)
        const val HUD_Y = 79.0f
        const val HOLO_SCALE = 0.90f
        const val HOLO_OPACITY = 0.59f
        const val HOLO_SCANLINE = 0.56f
        const val HOLO_GLOW = 0.58f
        const val HOLO_FLICKER = 0.29f
        const val HOLO_SHADOW_BACKDROP = 0.21f
    }

    val bitmap: Bitmap = Bitmap.createBitmap(HUD_TEX_WIDTH, HUD_TEX_HEIGHT, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)

    private val greetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(245, 255, 255, 255)
        textSize = 24f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.16f
        textAlign = Paint.Align.CENTER
    }

    private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 72f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.08f
        textAlign = Paint.Align.LEFT
    }

    private val zonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(232, 255, 255, 255)
        textSize = 23f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.14f
        textAlign = Paint.Align.CENTER
    }

    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val boltPath = Path()
    private var lastPct = -1
    private var lastCharging: Boolean? = null
    private var lastGreeting: String = ""

    fun markDirty() {
        lastPct = -1
        lastCharging = null
        lastGreeting = "__DIRTY__"
    }

    fun updateIfNeeded(percent: Int, isCharging: Boolean, greetingText: String = ""): Boolean {
        val safePct = percent.coerceIn(0, 100)
        if (safePct == lastPct && isCharging == lastCharging && greetingText == lastGreeting) {
            return false
        }
        lastPct = safePct
        lastCharging = isCharging
        lastGreeting = greetingText

        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val centerX = HUD_TEX_WIDTH * 0.5f

        // Upper Unlock Greeting strip (uv.y < 0.24)
        if (greetingText.isNotEmpty()) {
            canvas.drawText(greetingText, centerX, 36f, greetPaint)
        }

        val pctText = "$safePct%"
        val maxDigitW = HUD_TEX_WIDTH - 96f
        digitPaint.textSize = 72f
        var digitW = digitPaint.measureText(pctText)

        val boltW = if (isCharging) 34f else 0f
        val boltGap = if (isCharging) 10f else 0f
        val totalPrimaryW = boltW + boltGap + digitW
        if (totalPrimaryW > maxDigitW && digitW > 0f) {
            val scale = (maxDigitW - boltW - boltGap) / digitW
            digitPaint.textSize = (72f * scale).coerceAtLeast(44f)
            digitW = digitPaint.measureText(pctText)
        }

        val startX = centerX - (boltW + boltGap + digitW) * 0.5f
        val digitBaselineY = 132f

        if (isCharging) {
            val bx = startX + boltW * 0.5f
            val by = digitBaselineY - 27f
            boltPath.reset()
            boltPath.moveTo(bx + 5f, by - 25f)
            boltPath.lineTo(bx - 13f, by + 3f)
            boltPath.lineTo(bx - 1f, by + 3f)
            boltPath.lineTo(bx - 7f, by + 26f)
            boltPath.lineTo(bx + 14f, by - 3f)
            boltPath.lineTo(bx + 2f, by - 3f)
            boltPath.close()
            canvas.drawPath(boltPath, boltPaint)
        }

        canvas.drawText(pctText, startX + boltW + boltGap, digitBaselineY, digitPaint)

        val zoneText = if (isCharging) {
            "CHG • ${BatteryAuraPalette.zoneLabel(safePct)}"
        } else {
            BatteryAuraPalette.zoneLabel(safePct)
        }
        val maxZoneW = HUD_TEX_WIDTH - 80f
        zonePaint.textSize = 23f
        val measuredZoneW = zonePaint.measureText(zoneText)
        if (measuredZoneW > maxZoneW && measuredZoneW > 0f) {
            zonePaint.textSize = (23f * (maxZoneW / measuredZoneW)).coerceAtLeast(15f)
        }
        canvas.drawText(zoneText, centerX, 174f, zonePaint)
        return true
    }

    fun release() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
// EOF_VERIFIED: HudBitmapRenderer.kt
