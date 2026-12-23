package com.nira.livewallpaper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * Cyber Glass Frost + Auto Obsidian AMOLED Design System Tokens (V3.4.4 / VC 20).
 * - Standardized 4dp/8dp spacing grid (4/8/12/16/24dp), 16dp cards, 48dp minimum touch target,
 *   3-tier typography hierarchy (Title / Label / Caption), and crisp white-cyan vector glyphs.
 * - Automatically adapts glass surface tint to true-black Obsidian AMOLED when Night AMOLED is active.
 * - Zero external UI libraries (pure Android Framework, 0 KB AppCompat bloat).
 */
object NiraUiTokens {
    const val DESIGN_PRESET_CYBER_GLASS_FROST = "cyber_glass_frost"
    const val DESIGN_PRESET_OBSIDIAN_AMOLED = "obsidian_amoled"

    // 4dp / 8dp Spacing System
    const val SP_4 = 4
    const val SP_8 = 8
    const val SP_12 = 12
    const val SP_16 = 16
    const val SP_24 = 24

    // Standardized Radii & Touch Targets
    const val RADIUS_BTN = 12
    const val RADIUS_CARD = 16
    const val RADIUS_PILL = 20
    const val RADIUS_SHEET = 24
    const val RADIUS_WIDGET_SQUIRCLE = 24
    const val TOUCH_MIN_DP = 48

    // Cyber Glass Frost Palette
    const val COLOR_BG_OBSIDIAN = 0xFF040811.toInt()
    const val COLOR_BG_TRUE_BLACK = 0xFF000000.toInt()
    const val COLOR_FROST_SURFACE = 0xD90B1422.toInt()
    const val COLOR_FROST_CARD = 0xCC0D1829.toInt()
    const val COLOR_FROST_CARD_ACTIVE = 0xE610263F.toInt()
    const val COLOR_FROST_SHEET = 0xF208101E.toInt()
    const val COLOR_AMOLED_SURFACE = 0xE803060C.toInt()
    const val COLOR_AMOLED_CARD = 0xE6050912.toInt()
    const val COLOR_AMOLED_SHEET = 0xFA020409.toInt()

    const val COLOR_BORDER_SUBTLE = 0xFF1F3856.toInt()
    const val COLOR_BORDER_FROST = 0x5538BDF8
    const val COLOR_BORDER_DIVIDER = 0x1FFFFFFF

    const val COLOR_ACCENT_CYAN = 0xFF00E5FF.toInt()
    const val COLOR_ACCENT_EMERALD = 0xFF0DF5AD.toInt()
    const val COLOR_ACCENT_ROYAL = 0xFFF5B82E.toInt()
    const val COLOR_ACCENT_DANGER = 0xFFFF4D6D.toInt()

    const val COLOR_TEXT_TITLE = 0xFFF0F9FF.toInt()
    const val COLOR_TEXT_LABEL = 0xFFD8EEFF.toInt()
    const val COLOR_TEXT_CAPTION = 0xFF8EAAC8.toInt()
    const val COLOR_TEXT_ON_ACCENT = 0xFF04101C.toInt()

    fun dp(context: Context, valueDp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            valueDp.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }

    fun isNightObsidianMode(context: Context): Boolean {
        val preset = WallpaperPrefs.getUiDesignPreset(context)
        if (preset == DESIGN_PRESET_OBSIDIAN_AMOLED) return true
        return NightModeScheduler.evaluateNightState(context).isNightActive
    }

    fun surfaceCardColor(context: Context): Int {
        return if (isNightObsidianMode(context)) COLOR_AMOLED_CARD else COLOR_FROST_CARD
    }

    fun surfaceDockColor(context: Context): Int {
        return if (isNightObsidianMode(context)) COLOR_AMOLED_SURFACE else COLOR_FROST_SURFACE
    }

    fun surfaceSheetColor(context: Context): Int {
        return if (isNightObsidianMode(context)) COLOR_AMOLED_SHEET else COLOR_FROST_SHEET
    }

    fun borderTintWithAlpha(accentArgb: Int, alpha: Int = 96): Int {
        return Color.argb(
            alpha.coerceIn(0, 255),
            Color.red(accentArgb),
            Color.green(accentArgb),
            Color.blue(accentArgb)
        )
    }

    fun makeGlassCard(
        context: Context,
        bgColor: Int = surfaceCardColor(context),
        borderColor: Int = COLOR_BORDER_SUBTLE,
        radiusDp: Int = RADIUS_CARD
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), borderColor)
        }
    }

    fun makePill(
        context: Context,
        bgColor: Int,
        borderColor: Int,
        radiusDp: Int = RADIUS_PILL
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), borderColor)
        }
    }

    fun makeSheetBackground(
        context: Context,
        bgColor: Int = surfaceSheetColor(context),
        borderColor: Int = borderTintWithAlpha(COLOR_ACCENT_CYAN, 110)
    ): GradientDrawable {
        val r = dp(context, RADIUS_SHEET).toFloat()
        return GradientDrawable().apply {
            setColor(bgColor)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setStroke(dp(context, 1), borderColor)
        }
    }

    fun applyTitleStyle(tv: TextView, sizeSp: Float = 14.5f, color: Int = COLOR_TEXT_TITLE) {
        tv.setTextColor(color)
        tv.textSize = sizeSp
        tv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    fun applyLabelStyle(tv: TextView, sizeSp: Float = 12f, color: Int = COLOR_TEXT_LABEL) {
        tv.setTextColor(color)
        tv.textSize = sizeSp
        tv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    fun applyCaptionStyle(tv: TextView, sizeSp: Float = 10.5f, color: Int = COLOR_TEXT_CAPTION) {
        tv.setTextColor(color)
        tv.textSize = sizeSp
        tv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    fun makeSectionHeader(
        context: Context,
        glyph: NiraGlyphView.GlyphType,
        title: String,
        accentArgb: Int = COLOR_ACCENT_CYAN
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, SP_8) }
        }
        row.addView(NiraGlyphView(context, glyph, accentArgb).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 18), dp(context, 18)).apply {
                marginEnd = dp(context, SP_8)
            }
        })
        row.addView(TextView(context).apply {
            text = title
            applyTitleStyle(this, sizeSp = 13f, color = COLOR_TEXT_TITLE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        return row
    }

    fun makeFrostCardContainer(
        context: Context,
        glyph: NiraGlyphView.GlyphType,
        title: String,
        accentArgb: Int = COLOR_ACCENT_CYAN
    ): LinearLayout {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = makeGlassCard(
                context = context,
                bgColor = surfaceCardColor(context),
                borderColor = borderTintWithAlpha(accentArgb, 72),
                radiusDp = RADIUS_CARD
            )
            val padH = dp(context, SP_12)
            val padV = dp(context, SP_12)
            setPadding(padH, padV, padH, padV)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, SP_12) }
        }
        card.addView(makeSectionHeader(context, glyph, title, accentArgb))
        return card
    }

    fun setSwitchCheckedSilently(
        sw: Switch,
        checked: Boolean,
        setBindingFlag: (Boolean) -> Unit
    ) {
        if (sw.isChecked == checked) return
        setBindingFlag(true)
        try {
            sw.isChecked = checked
        } finally {
            setBindingFlag(false)
        }
    }

    fun getDesignDiagTag(context: Context): String {
        return if (isNightObsidianMode(context)) "ObsidianAMOLED(Auto)" else "CyberGlassFrost"
    }
}

/**
 * Lightweight White-Cyan Vector Glyph View replacing cluttered multi-color emojis in primary headers.
 */
class NiraGlyphView(
    context: Context,
    private val glyphType: GlyphType,
    strokeColor: Int = NiraUiTokens.COLOR_ACCENT_CYAN
) : View(context) {

    enum class GlyphType {
        THEME_LAYERS,
        WEATHER_CLOCK,
        LOCK_DUAL,
        POWER_SYSTEM,
        WIDGET_GRID,
        VAULT_SHIELD,
        CHEVRON_DOWN,
        CHEVRON_UP,
        SPARK_ICON_PORT
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()
    private var currentType: GlyphType = glyphType

    fun setGlyphType(next: GlyphType) {
        if (currentType != next) {
            currentType = next
            invalidate()
        }
    }

    fun setTint(colorArgb: Int) {
        strokePaint.color = colorArgb
        fillPaint.color = colorArgb
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        strokePaint.strokeWidth = (s * 0.11f).coerceAtLeast(2.2f)
        path.reset()

        when (currentType) {
            GlyphType.THEME_LAYERS -> {
                val r = s * 0.36f
                path.moveTo(cx, cy - r)
                path.lineTo(cx + r, cy - r * 0.15f)
                path.lineTo(cx, cy + r * 0.30f)
                path.lineTo(cx - r, cy - r * 0.15f)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(cx - r * 0.85f, cy + r * 0.45f, cx, cy + r * 0.85f, strokePaint)
                canvas.drawLine(cx, cy + r * 0.85f, cx + r * 0.85f, cy + r * 0.45f, strokePaint)
            }
            GlyphType.WEATHER_CLOCK -> {
                val r = s * 0.34f
                canvas.drawCircle(cx, cy, r, strokePaint)
                canvas.drawLine(cx, cy, cx, cy - r * 0.58f, strokePaint)
                canvas.drawLine(cx, cy, cx + r * 0.45f, cy + r * 0.22f, strokePaint)
            }
            GlyphType.LOCK_DUAL -> {
                val bw = s * 0.56f
                val bh = s * 0.40f
                rect.set(cx - bw * 0.5f, cy - bh * 0.10f, cx + bw * 0.5f, cy + bh * 0.90f)
                canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, strokePaint)
                rect.set(cx - bw * 0.30f, cy - bh * 0.72f, cx + bw * 0.30f, cy + bh * 0.18f)
                canvas.drawArc(rect, 180f, 180f, false, strokePaint)
            }
            GlyphType.POWER_SYSTEM -> {
                val r = s * 0.36f
                path.moveTo(cx + r * 0.15f, cy - r)
                path.lineTo(cx - r * 0.55f, cy + r * 0.08f)
                path.lineTo(cx + r * 0.05f, cy + r * 0.08f)
                path.lineTo(cx - r * 0.15f, cy + r)
                path.lineTo(cx + r * 0.55f, cy - r * 0.08f)
                path.lineTo(cx - r * 0.05f, cy - r * 0.08f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            GlyphType.WIDGET_GRID -> {
                val g = s * 0.10f
                val cell = s * 0.28f
                val left = cx - cell - g * 0.5f
                val top = cy - cell - g * 0.5f
                rect.set(left, top, left + cell, top + cell)
                canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, strokePaint)
                rect.set(cx + g * 0.5f, top, cx + g * 0.5f + cell, top + cell)
                canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, strokePaint)
                rect.set(left, cy + g * 0.5f, left + cell, cy + g * 0.5f + cell)
                canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, strokePaint)
                rect.set(cx + g * 0.5f, cy + g * 0.5f, cx + g * 0.5f + cell, cy + g * 0.5f + cell)
                canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, strokePaint)
            }
            GlyphType.VAULT_SHIELD -> {
                val r = s * 0.36f
                path.moveTo(cx, cy - r)
                path.lineTo(cx + r * 0.85f, cy - r * 0.52f)
                path.lineTo(cx + r * 0.72f, cy + r * 0.32f)
                path.lineTo(cx, cy + r)
                path.lineTo(cx - r * 0.72f, cy + r * 0.32f)
                path.lineTo(cx - r * 0.85f, cy - r * 0.52f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            GlyphType.CHEVRON_DOWN -> {
                val r = s * 0.28f
                path.moveTo(cx - r, cy - r * 0.35f)
                path.lineTo(cx, cy + r * 0.55f)
                path.lineTo(cx + r, cy - r * 0.35f)
                canvas.drawPath(path, strokePaint)
            }
            GlyphType.CHEVRON_UP -> {
                val r = s * 0.28f
                path.moveTo(cx - r, cy + r * 0.35f)
                path.lineTo(cx, cy - r * 0.55f)
                path.lineTo(cx + r, cy + r * 0.35f)
                canvas.drawPath(path, strokePaint)
            }
            GlyphType.SPARK_ICON_PORT -> {
                val r = s * 0.36f
                path.moveTo(cx, cy - r)
                path.lineTo(cx + r * 0.28f, cy - r * 0.28f)
                path.lineTo(cx + r, cy)
                path.lineTo(cx + r * 0.28f, cy + r * 0.28f)
                path.lineTo(cx, cy + r)
                path.lineTo(cx - r * 0.28f, cy + r * 0.28f)
                path.lineTo(cx - r, cy)
                path.lineTo(cx - r * 0.28f, cy - r * 0.28f)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(cx, cy, s * 0.08f, fillPaint)
            }
        }
    }
}
// EOF_VERIFIED: NiraUiTokens.kt
