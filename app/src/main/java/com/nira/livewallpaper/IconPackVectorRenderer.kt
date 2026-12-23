package com.nira.livewallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight Procedural Vector Icon Engine (V3.4.5 / VC 21 — 0 MB Heavy PNG Bloat).
 * - Renders crisp 192x192 ARGB_8888 hardware-safe icons across 2 styles (Cyber Glass Frost & Obsidian Neon),
 *   4 shapes (Squircle / Rounded Square / Circle / Cyber Hex), and 4 Accent Sync modes
 *   (Theme / Battery / Weather / Royal Gold).
 * - Also renders 4 live Adaptive App Icon previews (Normal / Circle / Squircle / Material You Monochrome)
 *   and frames Smart Dock app icons to keep widgets + home icons 100% visually unified.
 */
object IconPackVectorRenderer {

    const val STYLE_CYBER_GLASS = "cyber_glass"
    const val STYLE_OBSIDIAN_NEON = "obsidian_neon"

    const val SHAPE_SQUIRCLE = "squircle"
    const val SHAPE_ROUNDED_SQUARE = "rounded_square"
    const val SHAPE_CIRCLE = "circle"
    const val SHAPE_HEX_CYBER = "hex_cyber"

    const val ACCENT_THEME = "theme"
    const val ACCENT_BATTERY = "battery"
    const val ACCENT_WEATHER = "weather"
    const val ACCENT_ROYAL_GOLD = "royal_gold"

    const val DEFAULT_ICON_PX = 192
    private const val ROYAL_GOLD_ARGB = 0xFFFFC729.toInt()
    private const val CYBER_CYAN_ARGB = 0xFF00E6FF.toInt()

    enum class AdaptiveMaskType(val labelTh: String) {
        NORMAL("ปกติ"),
        CIRCLE("วงกลม"),
        SQUIRCLE("Squircle"),
        MONOCHROME("Monochrome")
    }

    fun normalizeStyle(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            STYLE_OBSIDIAN_NEON -> STYLE_OBSIDIAN_NEON
            else -> STYLE_CYBER_GLASS
        }
    }

    fun normalizeShape(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            SHAPE_ROUNDED_SQUARE -> SHAPE_ROUNDED_SQUARE
            SHAPE_CIRCLE -> SHAPE_CIRCLE
            SHAPE_HEX_CYBER -> SHAPE_HEX_CYBER
            else -> SHAPE_SQUIRCLE
        }
    }

    fun normalizeAccentMode(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            ACCENT_BATTERY -> ACCENT_BATTERY
            ACCENT_WEATHER -> ACCENT_WEATHER
            ACCENT_ROYAL_GOLD -> ACCENT_ROYAL_GOLD
            else -> ACCENT_THEME
        }
    }

    fun resolveAccentArgb(
        context: Context,
        accentMode: String,
        batteryPct: Int,
        isCharging: Boolean
    ): Int {
        val norm = normalizeAccentMode(accentMode)
        return when (norm) {
            ACCENT_ROYAL_GOLD -> ROYAL_GOLD_ARGB
            ACCENT_BATTERY -> BatteryAuraPalette.resolveEffectiveArgb(
                colorDriveMode = WallpaperPrefs.COLOR_DRIVE_BATTERY,
                percent = batteryPct,
                isCharging = isCharging,
                themeAccentArgb = CYBER_CYAN_ARGB
            )
            ACCENT_WEATHER -> {
                val snap = WeatherStateStore.getCachedSnapshot(context)
                if (WeatherStateStore.isLiveCacheStale(context, snap)) {
                    ThemeCatalog.getActiveTheme(context).accentArgb
                } else {
                    snap.resolveWeatherAccentArgb()
                }
            }
            else -> ThemeCatalog.getActiveTheme(context).accentArgb
        }
    }

    fun renderVectorIcon(
        glyphType: VectorGlyphType,
        style: String,
        shape: String,
        accentArgb: Int,
        sizePx: Int = DEFAULT_ICON_PX
    ): Bitmap {
        val safeSize = sizePx.coerceIn(64, 256)
        val normStyle = normalizeStyle(style)
        val normShape = normalizeShape(shape)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pad = safeSize * 0.06f
        val bounds = RectF(pad, pad, safeSize - pad, safeSize - pad)
        val shapePath = Path()
        buildShapePath(normShape, bounds, shapePath)

        drawStyledPlate(canvas, shapePath, bounds, normStyle, accentArgb, safeSize.toFloat())
        drawVectorGlyph(canvas, glyphType, safeSize * 0.5f, safeSize * 0.5f, safeSize * 0.25f, normStyle, accentArgb)
        return bmp
    }

    fun renderFramedAppDrawable(
        drawable: Drawable?,
        style: String,
        shape: String,
        accentArgb: Int,
        sizePx: Int = 72
    ): Bitmap {
        val safeSize = sizePx.coerceIn(36, 128)
        val normStyle = normalizeStyle(style)
        val normShape = normalizeShape(shape)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pad = safeSize * 0.05f
        val bounds = RectF(pad, pad, safeSize - pad, safeSize - pad)
        val shapePath = Path()
        buildShapePath(normShape, bounds, shapePath)

        drawStyledPlate(canvas, shapePath, bounds, normStyle, accentArgb, safeSize.toFloat())

        val inset = (safeSize * 0.20f).toInt().coerceAtLeast(6)
        canvas.save()
        canvas.clipPath(shapePath)
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            val dst = RectF(inset.toFloat(), inset.toFloat(), (safeSize - inset).toFloat(), (safeSize - inset).toFloat())
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(drawable.bitmap, null, dst, p)
        } else if (drawable != null) {
            drawable.setBounds(inset, inset, safeSize - inset, safeSize - inset)
            drawable.draw(canvas)
        } else {
            drawVectorGlyph(canvas, VectorGlyphType.NIRA_AI, safeSize * 0.5f, safeSize * 0.5f, safeSize * 0.22f, normStyle, accentArgb)
        }
        canvas.restore()
        return bmp
    }

    fun renderAdaptiveIconPreview(
        maskType: AdaptiveMaskType,
        accentArgb: Int,
        sizePx: Int = 144
    ): Bitmap {
        val safeSize = sizePx.coerceIn(64, 192)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pad = safeSize * 0.06f
        val bounds = RectF(pad, pad, safeSize - pad, safeSize - pad)
        val shapeKey = when (maskType) {
            AdaptiveMaskType.CIRCLE -> SHAPE_CIRCLE
            AdaptiveMaskType.SQUIRCLE -> SHAPE_SQUIRCLE
            AdaptiveMaskType.MONOCHROME -> SHAPE_CIRCLE
            AdaptiveMaskType.NORMAL -> SHAPE_ROUNDED_SQUARE
        }
        val maskPath = Path()
        buildShapePath(shapeKey, bounds, maskPath)

        val cx = safeSize * 0.5f
        val cy = safeSize * 0.5f
        val r = (safeSize - pad * 2f) * 0.5f

        canvas.save()
        canvas.clipPath(maskPath)
        if (maskType == AdaptiveMaskType.MONOCHROME) {
            // Material You Monochrome Tonal Preview
            val bgTone = Color.argb(
                255,
                (Color.red(accentArgb) * 0.16f + 12f).toInt().coerceIn(0, 255),
                (Color.green(accentArgb) * 0.16f + 16f).toInt().coerceIn(0, 255),
                (Color.blue(accentArgb) * 0.16f + 22f).toInt().coerceIn(0, 255)
            )
            canvas.drawColor(bgTone)
            val monoStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentArgb
                this.style = Paint.Style.STROKE
                strokeWidth = safeSize * 0.032f
            }
            val monoFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentArgb
                this.style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, r * 0.62f, monoStroke)
            val dPath = Path().apply {
                moveTo(cx, cy - r * 0.48f)
                lineTo(cx + r * 0.28f, cy - r * 0.06f)
                lineTo(cx, cy + r * 0.28f)
                lineTo(cx - r * 0.28f, cy - r * 0.06f)
                close()
            }
            canvas.drawPath(dPath, monoFill)
            canvas.drawOval(
                RectF(cx - r * 0.44f, cy + r * 0.24f, cx + r * 0.44f, cy + r * 0.50f),
                monoStroke
            )
        } else {
            // 3-Layer Obsidian Cyber Glass + Safe-Zone 66/108dp Diamond & Triple Halo
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    0xFF0D1E32.toInt(), 0xFF07101C.toInt(), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(bounds, bgPaint)

            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, r * 0.85f,
                    intArrayOf(withAlpha(0xFF00E5FF.toInt(), 64), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, r * 0.85f, glowPaint)

            val outerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(0xFF00E5FF.toInt(), 128)
                this.style = Paint.Style.STROKE
                strokeWidth = safeSize * 0.020f
            }
            canvas.drawCircle(cx, cy, r * 0.62f, outerRing)

            val emeraldHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0DF5AD.toInt()
                this.style = Paint.Style.STROKE
                strokeWidth = safeSize * 0.024f
            }
            canvas.drawOval(
                RectF(cx - r * 0.48f, cy + r * 0.22f, cx + r * 0.48f, cy + r * 0.52f),
                emeraldHalo
            )

            val diamondOuter = Path().apply {
                moveTo(cx, cy - r * 0.50f)
                lineTo(cx + r * 0.30f, cy - r * 0.06f)
                lineTo(cx, cy + r * 0.30f)
                lineTo(cx - r * 0.30f, cy - r * 0.06f)
                close()
            }
            canvas.drawPath(diamondOuter, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF00E5FF.toInt()
                this.style = Paint.Style.FILL
            })
            val diamondInner = Path().apply {
                moveTo(cx, cy - r * 0.34f)
                lineTo(cx + r * 0.16f, cy - r * 0.06f)
                lineTo(cx, cy + r * 0.14f)
                lineTo(cx - r * 0.16f, cy - r * 0.06f)
                close()
            }
            canvas.drawPath(diamondInner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFE8FDFF.toInt()
                this.style = Paint.Style.FILL
            })
        }
        canvas.restore()

        val rimBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentArgb, 130)
            this.style = Paint.Style.STROKE
            strokeWidth = (safeSize * 0.018f).coerceAtLeast(1.8f)
        }
        canvas.drawPath(maskPath, rimBorder)
        return bmp
    }

    private fun buildShapePath(shape: String, r: RectF, outPath: Path) {
        outPath.reset()
        val w = r.width()
        val h = r.height()
        val cx = r.centerX()
        val cy = r.centerY()
        when (shape) {
            SHAPE_CIRCLE -> {
                outPath.addOval(r, Path.Direction.CW)
            }
            SHAPE_ROUNDED_SQUARE -> {
                val rad = minOf(w, h) * 0.24f
                outPath.addRoundRect(r, rad, rad, Path.Direction.CW)
            }
            SHAPE_HEX_CYBER -> {
                val rx = w * 0.50f
                val ry = h * 0.50f
                val inset = 0.24f
                outPath.moveTo(cx, r.top)
                outPath.lineTo(r.right - w * 0.06f, r.top + h * inset)
                outPath.lineTo(r.right - w * 0.06f, r.bottom - h * inset)
                outPath.lineTo(cx, r.bottom)
                outPath.lineTo(r.left + w * 0.06f, r.bottom - h * inset)
                outPath.lineTo(r.left + w * 0.06f, r.top + h * inset)
                outPath.close()
                if (rx <= 0f || ry <= 0f) outPath.addRect(r, Path.Direction.CW)
            }
            else -> {
                // Smooth Flagship Squircle (Superellipse Bezier)
                val k = 0.10f
                outPath.moveTo(cx, r.top)
                outPath.cubicTo(r.right - w * k, r.top, r.right, r.top + h * k, r.right, cy)
                outPath.cubicTo(r.right, r.bottom - h * k, r.right - w * k, r.bottom, cx, r.bottom)
                outPath.cubicTo(r.left + w * k, r.bottom, r.left, r.bottom - h * k, r.left, cy)
                outPath.cubicTo(r.left, r.top + h * k, r.left + w * k, r.top, cx, r.top)
                outPath.close()
            }
        }
    }

    private fun drawStyledPlate(
        canvas: Canvas,
        shapePath: Path,
        bounds: RectF,
        iconStyle: String,
        accentArgb: Int,
        sizeF: Float
    ) {
        canvas.save()
        canvas.clipPath(shapePath)

        if (iconStyle == STYLE_OBSIDIAN_NEON) {
            // Obsidian AMOLED Neon Matte Black Plate
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF060A10.toInt()
                this.style = Paint.Style.FILL
            }
            canvas.drawPath(shapePath, bgPaint)

            val radialGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    bounds.centerX(), bounds.centerY(), bounds.width() * 0.56f,
                    intArrayOf(withAlpha(accentArgb, 42), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(bounds.centerX(), bounds.centerY(), bounds.width() * 0.56f, radialGlow)
        } else {
            // Cyber Glass Frost Translucent Plate (#0F2136 -> #091524) + Diagonal Top-Left Glass Sheen
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    0xEB0F2136.toInt(), 0xE6091524.toInt(), Shader.TileMode.CLAMP
                )
            }
            canvas.drawPath(shapePath, bgPaint)

            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    bounds.left, bounds.top, bounds.right * 0.72f, bounds.bottom * 0.62f,
                    Color.argb(68, 224, 246, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(bounds.left, bounds.top, bounds.right, bounds.centerY() + bounds.height() * 0.14f, sheenPaint)

            val ambientTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    bounds.centerX(), bounds.bottom, bounds.width() * 0.65f,
                    intArrayOf(withAlpha(accentArgb, 48), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(bounds.centerX(), bounds.bottom, bounds.width() * 0.65f, ambientTint)
        }
        canvas.restore()

        // Border Rendering: Obsidian Neon (2-layer Outer Glow + Crisp 2dp) vs Cyber Glass (1.5dp Glow Stroke)
        if (iconStyle == STYLE_OBSIDIAN_NEON) {
            val outerGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accentArgb, 90)
                this.style = Paint.Style.STROKE
                strokeWidth = (sizeF * 0.044f).coerceAtLeast(3.5f)
            }
            canvas.drawPath(shapePath, outerGlow)

            val innerNeon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentArgb
                this.style = Paint.Style.STROKE
                strokeWidth = (sizeF * 0.022f).coerceAtLeast(2.0f)
            }
            canvas.drawPath(shapePath, innerNeon)
        } else {
            val frostGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accentArgb, 65)
                this.style = Paint.Style.STROKE
                strokeWidth = (sizeF * 0.032f).coerceAtLeast(2.6f)
            }
            canvas.drawPath(shapePath, frostGlow)

            val frostEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (sizeF * 0.017f).coerceAtLeast(1.6f)
                shader = LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    withAlpha(0xFFFFFFFF.toInt(), 185), accentArgb, Shader.TileMode.CLAMP
                )
            }
            canvas.drawPath(shapePath, frostEdge)
        }
    }

    private fun drawVectorGlyph(
        canvas: Canvas,
        type: VectorGlyphType,
        cx: Float,
        cy: Float,
        r: Float,
        iconStyle: String,
        accentArgb: Int
    ) {
        val isNeon = iconStyle == STYLE_OBSIDIAN_NEON
        val primaryColor = if (isNeon) accentArgb else 0xFFEAF9FF.toInt()
        val secondaryColor = if (isNeon) 0xFFFFFFFF.toInt() else accentArgb

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentArgb, if (isNeon) 105 else 68)
            this.style = Paint.Style.STROKE
            strokeWidth = (r * 0.28f).coerceAtLeast(4.5f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            this.style = Paint.Style.STROKE
            strokeWidth = (r * 0.135f).coerceAtLeast(2.4f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val accentStroke = Paint(stroke).apply {
            color = secondaryColor
        }
        val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryColor
            this.style = Paint.Style.FILL
        }

        val p = Path()
        val rf = RectF()

        fun drawPathWithGlow(path: Path, useAccent: Boolean = false) {
            canvas.drawPath(path, glowPaint)
            canvas.drawPath(path, if (useAccent) accentStroke else stroke)
        }

        when (type) {
            VectorGlyphType.PHONE -> {
                p.moveTo(cx - r * 0.62f, cy - r * 0.56f)
                p.quadTo(cx - r * 0.72f, cy + r * 0.10f, cx - r * 0.12f, cy + r * 0.58f)
                p.quadTo(cx + r * 0.28f, cy + r * 0.78f, cx + r * 0.66f, cy + r * 0.54f)
                p.lineTo(cx + r * 0.44f, cy + r * 0.24f)
                p.lineTo(cx + r * 0.18f, cy + r * 0.34f)
                p.quadTo(cx - r * 0.16f, cy + r * 0.16f, cx - r * 0.34f, cy - r * 0.18f)
                p.lineTo(cx - r * 0.24f, cy - r * 0.44f)
                p.close()
                drawPathWithGlow(p)
            }
            VectorGlyphType.MESSAGES -> {
                rf.set(cx - r * 0.80f, cy - r * 0.66f, cx + r * 0.80f, cy + r * 0.38f)
                p.addRoundRect(rf, r * 0.26f, r * 0.26f, Path.Direction.CW)
                drawPathWithGlow(p)
                val tail = Path().apply {
                    moveTo(cx - r * 0.36f, cy + r * 0.38f)
                    lineTo(cx - r * 0.56f, cy + r * 0.74f)
                    lineTo(cx - r * 0.04f, cy + r * 0.38f)
                }
                drawPathWithGlow(tail)
                canvas.drawLine(cx - r * 0.42f, cy - r * 0.22f, cx + r * 0.42f, cy - r * 0.22f, accentStroke)
                canvas.drawLine(cx - r * 0.42f, cy + r * 0.06f, cx + r * 0.18f, cy + r * 0.06f, accentStroke)
            }
            VectorGlyphType.CAMERA -> {
                rf.set(cx - r * 0.84f, cy - r * 0.44f, cx + r * 0.84f, cy + r * 0.66f)
                p.addRoundRect(rf, r * 0.22f, r * 0.22f, Path.Direction.CW)
                drawPathWithGlow(p)
                val topCap = Path().apply {
                    moveTo(cx - r * 0.36f, cy - r * 0.44f)
                    lineTo(cx - r * 0.22f, cy - r * 0.70f)
                    lineTo(cx + r * 0.22f, cy - r * 0.70f)
                    lineTo(cx + r * 0.36f, cy - r * 0.44f)
                }
                drawPathWithGlow(topCap)
                canvas.drawCircle(cx, cy + r * 0.11f, r * 0.32f, glowPaint)
                canvas.drawCircle(cx, cy + r * 0.11f, r * 0.32f, accentStroke)
                canvas.drawCircle(cx + r * 0.52f, cy - r * 0.18f, r * 0.08f, dotFill)
            }
            VectorGlyphType.GALLERY -> {
                rf.set(cx - r * 0.80f, cy - r * 0.68f, cx + r * 0.80f, cy + r * 0.68f)
                p.addRoundRect(rf, r * 0.20f, r * 0.20f, Path.Direction.CW)
                drawPathWithGlow(p)
                val mtn = Path().apply {
                    moveTo(cx - r * 0.68f, cy + r * 0.54f)
                    lineTo(cx - r * 0.18f, cy - r * 0.06f)
                    lineTo(cx + r * 0.18f, cy + r * 0.30f)
                    lineTo(cx + r * 0.44f, cy + r * 0.04f)
                    lineTo(cx + r * 0.70f, cy + r * 0.54f)
                }
                drawPathWithGlow(mtn, useAccent = true)
                canvas.drawCircle(cx + r * 0.36f, cy - r * 0.32f, r * 0.14f, dotFill)
            }
            VectorGlyphType.BROWSER -> {
                canvas.drawCircle(cx, cy, r * 0.78f, glowPaint)
                canvas.drawCircle(cx, cy, r * 0.78f, stroke)
                canvas.drawOval(RectF(cx - r * 0.38f, cy - r * 0.78f, cx + r * 0.38f, cy + r * 0.78f), accentStroke)
                canvas.drawLine(cx - r * 0.76f, cy, cx + r * 0.76f, cy, accentStroke)
                canvas.drawLine(cx - r * 0.64f, cy - r * 0.38f, cx + r * 0.64f, cy - r * 0.38f, stroke)
                canvas.drawLine(cx - r * 0.64f, cy + r * 0.38f, cx + r * 0.64f, cy + r * 0.38f, stroke)
            }
            VectorGlyphType.YOUTUBE -> {
                rf.set(cx - r * 0.86f, cy - r * 0.58f, cx + r * 0.86f, cy + r * 0.58f)
                p.addRoundRect(rf, r * 0.28f, r * 0.28f, Path.Direction.CW)
                drawPathWithGlow(p)
                val play = Path().apply {
                    moveTo(cx - r * 0.22f, cy - r * 0.30f)
                    lineTo(cx + r * 0.36f, cy)
                    lineTo(cx - r * 0.22f, cy + r * 0.30f)
                    close()
                }
                drawPathWithGlow(play, useAccent = true)
            }
            VectorGlyphType.LINE -> {
                rf.set(cx - r * 0.80f, cy - r * 0.64f, cx + r * 0.80f, cy + r * 0.44f)
                p.addOval(rf, Path.Direction.CW)
                drawPathWithGlow(p)
                val tail = Path().apply {
                    moveTo(cx + r * 0.08f, cy + r * 0.42f)
                    lineTo(cx - r * 0.16f, cy + r * 0.78f)
                    lineTo(cx + r * 0.38f, cy + r * 0.34f)
                }
                drawPathWithGlow(tail)
                // Clean "LN" cyber strokes
                canvas.drawLine(cx - r * 0.38f, cy - r * 0.24f, cx - r * 0.38f, cy + r * 0.12f, accentStroke)
                canvas.drawLine(cx - r * 0.38f, cy + r * 0.12f, cx - r * 0.12f, cy + r * 0.12f, accentStroke)
                canvas.drawLine(cx + r * 0.10f, cy + r * 0.12f, cx + r * 0.10f, cy - r * 0.24f, accentStroke)
                canvas.drawLine(cx + r * 0.10f, cy - r * 0.24f, cx + r * 0.38f, cy + r * 0.12f, accentStroke)
                canvas.drawLine(cx + r * 0.38f, cy + r * 0.12f, cx + r * 0.38f, cy - r * 0.24f, accentStroke)
            }
            VectorGlyphType.SETTINGS -> {
                canvas.drawCircle(cx, cy, r * 0.34f, glowPaint)
                canvas.drawCircle(cx, cy, r * 0.34f, accentStroke)
                canvas.drawCircle(cx, cy, r * 0.64f, stroke)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x0 = cx + (cos(a) * r * 0.64f).toFloat()
                    val y0 = cy + (sin(a) * r * 0.64f).toFloat()
                    val x1 = cx + (cos(a) * r * 0.86f).toFloat()
                    val y1 = cy + (sin(a) * r * 0.86f).toFloat()
                    canvas.drawLine(x0, y0, x1, y1, stroke)
                }
            }
            VectorGlyphType.CLOCK -> {
                canvas.drawCircle(cx, cy, r * 0.78f, glowPaint)
                canvas.drawCircle(cx, cy, r * 0.78f, stroke)
                canvas.drawLine(cx, cy, cx, cy - r * 0.46f, accentStroke)
                canvas.drawLine(cx, cy, cx + r * 0.36f, cy + r * 0.20f, accentStroke)
                canvas.drawCircle(cx, cy, r * 0.08f, dotFill)
            }
            VectorGlyphType.CALENDAR -> {
                rf.set(cx - r * 0.76f, cy - r * 0.56f, cx + r * 0.76f, cy + r * 0.72f)
                p.addRoundRect(rf, r * 0.18f, r * 0.18f, Path.Direction.CW)
                drawPathWithGlow(p)
                canvas.drawLine(cx - r * 0.76f, cy - r * 0.18f, cx + r * 0.76f, cy - r * 0.18f, accentStroke)
                canvas.drawLine(cx - r * 0.38f, cy - r * 0.76f, cx - r * 0.38f, cy - r * 0.38f, stroke)
                canvas.drawLine(cx + r * 0.38f, cy - r * 0.76f, cx + r * 0.38f, cy - r * 0.38f, stroke)
                canvas.drawCircle(cx - r * 0.32f, cy + r * 0.14f, r * 0.08f, dotFill)
                canvas.drawCircle(cx, cy + r * 0.14f, r * 0.08f, dotFill)
                canvas.drawCircle(cx + r * 0.32f, cy + r * 0.14f, r * 0.08f, dotFill)
                canvas.drawCircle(cx - r * 0.32f, cy + r * 0.44f, r * 0.08f, dotFill)
            }
            VectorGlyphType.CALCULATOR -> {
                rf.set(cx - r * 0.66f, cy - r * 0.80f, cx + r * 0.66f, cy + r * 0.80f)
                p.addRoundRect(rf, r * 0.18f, r * 0.18f, Path.Direction.CW)
                drawPathWithGlow(p)
                canvas.drawRoundRect(RectF(cx - r * 0.44f, cy - r * 0.58f, cx + r * 0.44f, cy - r * 0.24f), r * 0.08f, r * 0.08f, accentStroke)
                // + and = symbols
                canvas.drawLine(cx - r * 0.38f, cy + r * 0.14f, cx - r * 0.08f, cy + r * 0.14f, stroke)
                canvas.drawLine(cx - r * 0.23f, cy - r * 0.01f, cx - r * 0.23f, cy + r * 0.29f, stroke)
                canvas.drawLine(cx + r * 0.08f, cy + r * 0.38f, cx + r * 0.40f, cy + r * 0.38f, accentStroke)
                canvas.drawLine(cx + r * 0.08f, cy + r * 0.54f, cx + r * 0.40f, cy + r * 0.54f, accentStroke)
            }
            VectorGlyphType.MUSIC -> {
                p.moveTo(cx - r * 0.24f, cy + r * 0.46f)
                p.lineTo(cx - r * 0.24f, cy - r * 0.54f)
                p.lineTo(cx + r * 0.54f, cy - r * 0.72f)
                p.lineTo(cx + r * 0.54f, cy + r * 0.30f)
                drawPathWithGlow(p)
                canvas.drawCircle(cx - r * 0.44f, cy + r * 0.50f, r * 0.22f, accentStroke)
                canvas.drawCircle(cx + r * 0.34f, cy + r * 0.34f, r * 0.22f, accentStroke)
            }
            VectorGlyphType.MAPS -> {
                p.moveTo(cx, cy + r * 0.78f)
                p.cubicTo(cx - r * 0.68f, cy + r * 0.18f, cx - r * 0.68f, cy - r * 0.68f, cx, cy - r * 0.74f)
                p.cubicTo(cx + r * 0.68f, cy - r * 0.68f, cx + r * 0.68f, cy + r * 0.18f, cx, cy + r * 0.78f)
                p.close()
                drawPathWithGlow(p)
                canvas.drawCircle(cx, cy - r * 0.18f, r * 0.24f, accentStroke)
            }
            VectorGlyphType.MAIL -> {
                rf.set(cx - r * 0.82f, cy - r * 0.56f, cx + r * 0.82f, cy + r * 0.56f)
                p.addRoundRect(rf, r * 0.18f, r * 0.18f, Path.Direction.CW)
                drawPathWithGlow(p)
                val flap = Path().apply {
                    moveTo(cx - r * 0.76f, cy - r * 0.44f)
                    lineTo(cx, cy + r * 0.10f)
                    lineTo(cx + r * 0.76f, cy - r * 0.44f)
                }
                drawPathWithGlow(flap, useAccent = true)
            }
            VectorGlyphType.FILES -> {
                p.moveTo(cx - r * 0.80f, cy - r * 0.56f)
                p.lineTo(cx - r * 0.22f, cy - r * 0.56f)
                p.lineTo(cx - r * 0.04f, cy - r * 0.34f)
                p.lineTo(cx + r * 0.80f, cy - r * 0.34f)
                p.lineTo(cx + r * 0.80f, cy + r * 0.60f)
                p.lineTo(cx - r * 0.80f, cy + r * 0.60f)
                p.close()
                drawPathWithGlow(p)
                canvas.drawLine(cx - r * 0.48f, cy + r * 0.14f, cx + r * 0.48f, cy + r * 0.14f, accentStroke)
            }
            VectorGlyphType.NOTES -> {
                rf.set(cx - r * 0.66f, cy - r * 0.76f, cx + r * 0.66f, cy + r * 0.76f)
                p.addRoundRect(rf, r * 0.18f, r * 0.18f, Path.Direction.CW)
                drawPathWithGlow(p)
                canvas.drawLine(cx - r * 0.38f, cy - r * 0.34f, cx + r * 0.38f, cy - r * 0.34f, accentStroke)
                canvas.drawLine(cx - r * 0.38f, cy, cx + r * 0.38f, cy, stroke)
                canvas.drawLine(cx - r * 0.38f, cy + r * 0.34f, cx + r * 0.16f, cy + r * 0.34f, stroke)
            }
            VectorGlyphType.CONTACTS -> {
                canvas.drawCircle(cx, cy - r * 0.34f, r * 0.28f, glowPaint)
                canvas.drawCircle(cx, cy - r * 0.34f, r * 0.28f, accentStroke)
                rf.set(cx - r * 0.68f, cy + r * 0.08f, cx + r * 0.68f, cy + r * 0.92f)
                p.addArc(rf, 180f, 180f)
                drawPathWithGlow(p)
            }
            VectorGlyphType.WEATHER -> {
                canvas.drawCircle(cx + r * 0.28f, cy - r * 0.30f, r * 0.26f, accentStroke)
                rf.set(cx - r * 0.74f, cy - r * 0.16f, cx + r * 0.56f, cy + r * 0.54f)
                p.addRoundRect(rf, r * 0.34f, r * 0.34f, Path.Direction.CW)
                drawPathWithGlow(p)
            }
            VectorGlyphType.STORE -> {
                p.moveTo(cx - r * 0.54f, cy - r * 0.68f)
                p.lineTo(cx + r * 0.68f, cy)
                p.lineTo(cx - r * 0.54f, cy + r * 0.68f)
                p.close()
                drawPathWithGlow(p)
                canvas.drawLine(cx - r * 0.50f, cy - r * 0.62f, cx + r * 0.18f, cy + r * 0.28f, accentStroke)
                canvas.drawLine(cx - r * 0.50f, cy + r * 0.62f, cx + r * 0.18f, cy - r * 0.28f, accentStroke)
            }
            VectorGlyphType.NIRA_AI -> {
                // Signature NIRA Cyber Diamond + Pedestal Halo
                p.moveTo(cx, cy - r * 0.74f)
                p.lineTo(cx + r * 0.46f, cy - r * 0.06f)
                p.lineTo(cx, cy + r * 0.46f)
                p.lineTo(cx - r * 0.46f, cy - r * 0.06f)
                p.close()
                drawPathWithGlow(p)
                canvas.drawOval(RectF(cx - r * 0.66f, cy + r * 0.40f, cx + r * 0.66f, cy + r * 0.76f), accentStroke)
                canvas.drawCircle(cx, cy - r * 0.08f, r * 0.11f, dotFill)
            }
        }
    }

    private fun withAlpha(argb: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(argb), Color.green(argb), Color.blue(argb))
    }
}
// EOF_VERIFIED: IconPackVectorRenderer.kt
