package com.nira.livewallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Memory-Safe Cyber Glass Frost Canvas -> Bitmap Renderer for all 3 Smart Dock Widget Forms (V3.4.4 / VC 20).
 * Strictly stays well beneath Android's 650 KB / 1 MB RemoteViews IPC Binder limit:
 *   - Halo Capsule 4x1 : 560x136 ARGB_8888 (~304 KB < 650 KB)
 *   - Orbit Ring 2x2   : 320x320 ARGB_8888 (~409 KB < 650 KB)
 *   - Cyber Deck 4x2   : 420x201 ARGB_8888 (~338 KB < 380 KB, 0.75x scaled from 560x268 logical space)
 *   - App Icon Slot    : 72x72   ARGB_8888 (~20 KB each)
 */
object SmartDockBitmapRenderer {

    const val CYBER_DECK_BITMAP_WIDTH = 420
    const val CYBER_DECK_BITMAP_HEIGHT = 201
    const val CYBER_DECK_BYTES_PER_PIXEL = 4

    @Volatile private var activeIconStyle: String = IconPackVectorRenderer.STYLE_CYBER_GLASS
    @Volatile private var activeIconShape: String = IconPackVectorRenderer.SHAPE_SQUIRCLE
    @Volatile private var activeIconAccentArgb: Int = NiraUiTokens.COLOR_ACCENT_CYAN

    fun syncIconStyleFromPrefs(context: android.content.Context, accentArgb: Int) {
        activeIconStyle = WallpaperPrefs.getIconPackStyle(context)
        activeIconShape = WallpaperPrefs.getIconPackShape(context)
        activeIconAccentArgb = accentArgb
    }

    private fun resolveFrostFillColor(glassOpacity: Float, glassMode: String): Int {
        return when (glassMode) {
            WallpaperPrefs.WIDGET_GLASS_AMOLED -> Color.argb(244, 2, 4, 9)
            WallpaperPrefs.WIDGET_GLASS_CLEAR_30 -> Color.argb(82, 11, 20, 34)
            else -> {
                val a = (glassOpacity.coerceIn(0.10f, 1.0f) * 224f).roundToInt().coerceIn(48, 240)
                Color.argb(a, 11, 20, 34)
            }
        }
    }

    fun renderHaloCapsuleBackground(
        accentArgb: Int,
        secondaryArgb: Int,
        batteryPct: Int,
        charging: Boolean,
        glassOpacity: Float,
        glassMode: String = WallpaperPrefs.WIDGET_GLASS_FROST_65,
        weatherInfoLabel: String = ""
    ): Bitmap {
        val w = 560
        val h = 136
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val outerRect = RectF(6f, 8f, w - 6f, h - 8f)
        val rad = (h - 16f) * 0.5f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = resolveFrostFillColor(glassOpacity, glassMode)
        }
        c.drawRoundRect(outerRect, rad, rad, bgPaint)

        // Subtle Cyber Glass Frost top sheen highlight
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 8f, 0f, h * 0.55f,
                Color.argb(if (glassMode == WallpaperPrefs.WIDGET_GLASS_AMOLED) 14 else 36, 224, 244, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        c.drawRoundRect(RectF(10f, 10f, w - 10f, h * 0.56f), rad * 0.85f, rad * 0.85f, sheenPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = withAlpha(accentArgb, 58)
        }
        c.drawRoundRect(outerRect, rad, rad, glowPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            shader = LinearGradient(0f, 0f, w.toFloat(), 0f, accentArgb, secondaryArgb, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(outerRect, rad, rad, borderPaint)

        // Subtle vertical divider separating 4 app shortcuts & right telemetry gauge
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(34, 255, 255, 255)
        }
        c.drawLine(w - 132f, 24f, w - 132f, h - 24f, divPaint)

        // Right-side circular battery ring gauge
        val cx = w - 66f
        val cy = h * 0.5f
        val ringR = 42f
        val ringRect = RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
            color = Color.argb(72, 110, 150, 190)
        }
        c.drawOval(ringRect, trackPaint)

        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6.2f
            strokeCap = Paint.Cap.ROUND
            color = if (charging) 0xFF00E6FF.toInt() else accentArgb
        }
        val sweep = (batteryPct.coerceIn(2, 100) / 100f) * 360f
        c.drawArc(ringRect, -90f, sweep, false, arcPaint)

        if (weatherInfoLabel.isNotBlank()) {
            val wxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(secondaryArgb, 220)
                textSize = 14f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            c.drawText(weatherInfoLabel.take(18), (w - 132f) * 0.5f, h - 15f, wxPaint)
        }
        return bmp
    }

    fun renderOrbitRingBackground(
        accentArgb: Int,
        secondaryArgb: Int,
        batteryPct: Int,
        charging: Boolean,
        glassOpacity: Float,
        glassMode: String = WallpaperPrefs.WIDGET_GLASS_FROST_65,
        weatherCondition: WeatherCondition = WeatherCondition.CLEAR,
        statusChipLabel: String = ""
    ): Bitmap {
        val size = 320
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size * 0.5f
        val cy = size * 0.5f

        // Squircle R=24dp (~48px) Cyber Glass Frost frame
        val frameRect = RectF(10f, 10f, size - 10f, size - 10f)
        val cornerR = 48f
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = resolveFrostFillColor(glassOpacity, glassMode)
        }
        c.drawRoundRect(frameRect, cornerR, cornerR, fillPaint)

        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 10f, 0f, size * 0.48f,
                Color.argb(if (glassMode == WallpaperPrefs.WIDGET_GLASS_AMOLED) 12 else 30, 224, 244, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        c.drawRoundRect(RectF(14f, 14f, size - 14f, size * 0.48f), cornerR * 0.85f, cornerR * 0.85f, sheenPaint)

        val frameGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = withAlpha(accentArgb, 52)
        }
        c.drawRoundRect(frameRect, cornerR, cornerR, frameGlow)

        val frameBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), accentArgb, secondaryArgb, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(frameRect, cornerR, cornerR, frameBorder)

        // 24 radial cyber ticks around central LED battery orbit
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            color = withAlpha(secondaryArgb, 118)
        }
        for (i in 0 until 24) {
            val rad = Math.toRadians(i * 15.0)
            val r0 = 122f
            val r1 = if (i % 6 == 0) 133f else 128f
            c.drawLine(
                cx + (cos(rad) * r0).toFloat(),
                cy + (sin(rad) * r0).toFloat(),
                cx + (cos(rad) * r1).toFloat(),
                cy + (sin(rad) * r1).toFloat(),
                tickPaint
            )
        }

        val ringRect = RectF(cx - 112f, cy - 112f, cx + 112f, cy + 112f)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 7.5f
            color = Color.argb(66, 90, 130, 175)
        }
        c.drawOval(ringRect, trackPaint)

        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8.0f
            strokeCap = Paint.Cap.ROUND
            color = if (charging) 0xFF00E6FF.toInt() else accentArgb
        }
        val sweep = (batteryPct.coerceIn(2, 100) / 100f) * 360f
        c.drawArc(ringRect, -90f, sweep, false, arcPaint)

        // Center hub circle
        val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            color = withAlpha(accentArgb, 165)
        }
        c.drawCircle(cx, cy, 46f, hubPaint)

        // Top-left minimal line-art weather glyph
        drawWeatherLineGlyph(c, 42f, 40f, 12f, weatherCondition, secondaryArgb)

        // Top-right compact status chip (CHG / AMOLED / LIVE)
        if (statusChipLabel.isNotBlank()) {
            val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accentArgb, 230)
                textSize = 13f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            c.drawText(statusChipLabel.take(8), size - 26f, 44f, chipPaint)
        }
        return bmp
    }

    fun renderCyberDeckBackground(
        accentArgb: Int,
        secondaryArgb: Int,
        batteryPct: Int,
        charging: Boolean,
        glassOpacity: Float,
        glassMode: String = WallpaperPrefs.WIDGET_GLASS_FROST_65,
        weatherSummaryLabel: String = ""
    ): Bitmap {
        val w = 560
        val h = 268
        val bmp = Bitmap.createBitmap(CYBER_DECK_BITMAP_WIDTH, CYBER_DECK_BITMAP_HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(CYBER_DECK_BITMAP_WIDTH.toFloat() / w.toFloat(), CYBER_DECK_BITMAP_HEIGHT.toFloat() / h.toFloat())

        val outerRect = RectF(6f, 6f, w - 6f, h - 6f)
        val rad = 32f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = resolveFrostFillColor(glassOpacity, glassMode)
        }
        c.drawRoundRect(outerRect, rad, rad, bgPaint)

        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 6f, 0f, h * 0.45f,
                Color.argb(if (glassMode == WallpaperPrefs.WIDGET_GLASS_AMOLED) 12 else 28, 224, 244, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        c.drawRoundRect(RectF(10f, 10f, w - 10f, h * 0.45f), rad * 0.85f, rad * 0.85f, sheenPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = withAlpha(accentArgb, 56)
        }
        c.drawRoundRect(outerRect, rad, rad, glowPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), accentArgb, secondaryArgb, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(outerRect, rad, rad, borderPaint)

        // Crisp 12%-opacity divider separating upper left telemetry & right action column + horizontal midline
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(31, 255, 255, 255) // ~12% opacity
        }
        c.drawLine(w * 0.56f, 22f, w * 0.56f, 134f, divPaint)

        // Midline energy bar divider
        val barY = 148f
        val barTrack = RectF(26f, barY, w - 26f, barY + 9f)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(76, 80, 120, 160)
        }
        c.drawRoundRect(barTrack, 5f, 5f, trackPaint)

        val fillW = ((w - 52f) * (batteryPct.coerceIn(2, 100) / 100f)).coerceAtLeast(14f)
        val barFill = RectF(26f, barY, 26f + fillW, barY + 9f)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (charging) 0xFF00E6FF.toInt() else accentArgb
        }
        c.drawRoundRect(barFill, 5f, 5f, fillPaint)

        // V3.5.2 (Scoped Override NIRA-OVR-2026-V352-PHASE2-01): Subtle Cyber Glass Music Control Rail (0 extra Bitmap IPC)
        val musicRailRect = RectF(w * 0.60f, 68f, w - 22f, 114f)
        val musicRailFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = Color.argb(46, 12, 26, 46)
        }
        val musicRailBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = withAlpha(accentArgb, 96)
        }
        c.drawRoundRect(musicRailRect, 14f, 14f, musicRailFill)
        c.drawRoundRect(musicRailRect, 14f, 14f, musicRailBorder)

        if (weatherSummaryLabel.isNotBlank()) {
            val wxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(secondaryArgb, 225)
                textSize = 14.0f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            c.drawText(weatherSummaryLabel.take(22), w - 26f, 138f, wxPaint)
        }
        return bmp
    }

    private fun drawWeatherLineGlyph(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        cond: WeatherCondition,
        colorArgb: Int
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
        }
        when (cond) {
            WeatherCondition.CLEAR -> {
                canvas.drawCircle(cx, cy, r * 0.55f, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    canvas.drawLine(
                        cx + (cos(a) * r * 0.78f).toFloat(),
                        cy + (sin(a) * r * 0.78f).toFloat(),
                        cx + (cos(a) * r * 1.15f).toFloat(),
                        cy + (sin(a) * r * 1.15f).toFloat(),
                        p
                    )
                }
            }
            WeatherCondition.RAIN, WeatherCondition.STORM -> {
                canvas.drawArc(RectF(cx - r, cy - r * 0.7f, cx + r, cy + r * 0.4f), 180f, 180f, false, p)
                canvas.drawLine(cx - r * 0.45f, cy + r * 0.35f, cx - r * 0.65f, cy + r * 0.95f, p)
                canvas.drawLine(cx, cy + r * 0.35f, cx - r * 0.20f, cy + r * 0.95f, p)
                canvas.drawLine(cx + r * 0.45f, cy + r * 0.35f, cx + r * 0.25f, cy + r * 0.95f, p)
            }
            WeatherCondition.HAZE_PM25 -> {
                canvas.drawLine(cx - r, cy - r * 0.4f, cx + r, cy - r * 0.4f, p)
                canvas.drawLine(cx - r * 0.75f, cy, cx + r * 0.95f, cy, p)
                canvas.drawLine(cx - r * 0.90f, cy + r * 0.4f, cx + r * 0.70f, cy + r * 0.4f, p)
            }
            WeatherCondition.CLOUDY -> {
                canvas.drawArc(RectF(cx - r, cy - r * 0.55f, cx + r, cy + r * 0.55f), 180f, 180f, false, p)
                canvas.drawLine(cx - r, cy, cx + r, cy, p)
            }
        }
    }

    fun drawableToCompactBitmap(drawable: Drawable?, sizePx: Int = 72): Bitmap {
        val safeSize = sizePx.coerceIn(36, 96)
        return IconPackVectorRenderer.renderFramedAppDrawable(
            drawable = drawable,
            style = activeIconStyle,
            shape = activeIconShape,
            accentArgb = activeIconAccentArgb,
            sizePx = safeSize
        )
    }

    private fun withAlpha(argb: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(argb), Color.green(argb), Color.blue(argb))
    }
}
// EOF_VERIFIED: SmartDockBitmapRenderer.kt
