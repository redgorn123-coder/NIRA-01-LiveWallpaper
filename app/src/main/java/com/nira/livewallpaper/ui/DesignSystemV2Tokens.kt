package com.nira.livewallpaper.ui

import android.content.Context
import android.graphics.Canvas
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
import android.widget.TextView

/**
 * Design System V2 Tokens (Queue 7A • V3.6.3 / VC 34 — Pure Additive, 0-Override).
 *
 * - 3-Layer AMOLED palette: Base #000000 / Surface1 #121216 / Elevated #1C1C24.
 * - 8pt spacing grid (8 / 16 / 24 / 32 dp), Inset Grouped Cards, Floating Glass Bottom Bar,
 *   and Dual-State vector navigation icons (outline inactive vs filled + cyan accent active).
 * - Strictly 0 hardcoded Thai characters, Custom-only terminology, and Kotlin 2.2.10 K2 lint compliant.
 */
object DesignSystemV2Tokens {
    // 3-Layer True-Black AMOLED Palette
    const val COLOR_BASE_AMOLED = 0xFF000000.toInt()
    const val COLOR_SURFACE_1 = 0xFF121216.toInt()
    const val COLOR_SURFACE_ELEVATED = 0xFF1C1C24.toInt()
    const val COLOR_FLOATING_BAR_GLASS = 0xEB0E1017.toInt()
    const val COLOR_FLOATING_BAR_BORDER = 0xFF2D3347.toInt()

    // Accent & Semantic Colors
    const val COLOR_ACCENT_CYAN = 0xFF4CE0FF.toInt()
    const val COLOR_ACCENT_EMERALD = 0xFF0DF5AD.toInt()
    const val COLOR_ACCENT_GOLD = 0xFFF5D061.toInt()
    const val COLOR_ACCENT_DANGER = 0xFFFF5C7A.toInt()

    // Borders & Text Hierarchy
    const val COLOR_BORDER_SUBTLE = 0xFF262A38.toInt()
    const val COLOR_BORDER_ACTIVE = 0xFF4CE0FF.toInt()
    const val COLOR_TEXT_PRIMARY = 0xFFF4F7FA.toInt()
    const val COLOR_TEXT_SECONDARY = 0xFF9EA7B8.toInt()
    const val COLOR_TEXT_MUTED = 0xFF6F7A90.toInt()
    const val COLOR_TEXT_ON_ACCENT = 0xFF050A12.toInt()

    // 8pt Spacing Grid & Radii
    const val GRID_HALF_DP = 4
    const val GRID_1_DP = 8
    const val GRID_1_5_DP = 12
    const val GRID_2_DP = 16
    const val GRID_3_DP = 24
    const val GRID_4_DP = 32

    const val RADIUS_CARD_DP = 16
    const val RADIUS_ELEVATED_DP = 14
    const val RADIUS_PILL_DP = 20
    const val RADIUS_BAR_DP = 26
    const val TOUCH_TARGET_MIN_DP = 48

    // Explicit tag for horizontal carousels, sub-tab strips, and sliders to prevent category swipe hijack
    const val TAG_NO_SWIPE_INTERCEPT = "nira_no_swipe_intercept"

    fun dp(context: Context, dpValue: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dpValue.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }

    fun makeRoundedSurface(
        context: Context,
        fillArgb: Int = COLOR_SURFACE_1,
        borderArgb: Int = COLOR_BORDER_SUBTLE,
        radiusDp: Int = RADIUS_CARD_DP,
        strokeDp: Int = 1
    ): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.setColor(fillArgb)
        drawable.cornerRadius = dp(context, radiusDp).toFloat()
        if (strokeDp > 0) {
            drawable.setStroke(dp(context, strokeDp), borderArgb)
        }
        return drawable
    }

    fun makeFloatingGlassBarBg(context: Context): GradientDrawable {
        return makeRoundedSurface(
            context = context,
            fillArgb = COLOR_FLOATING_BAR_GLASS,
            borderArgb = COLOR_FLOATING_BAR_BORDER,
            radiusDp = RADIUS_BAR_DP,
            strokeDp = 1
        )
    }

    fun createInsetGroupedCard(
        context: Context,
        title: String? = null,
        subtitle: String? = null,
        elevated: Boolean = false
    ): LinearLayout {
        val fill = if (elevated) COLOR_SURFACE_ELEVATED else COLOR_SURFACE_1
        val padH = dp(context, GRID_2_DP)
        val padV = dp(context, GRID_1_5_DP)
        val card = LinearLayout(context)
        card.orientation = LinearLayout.VERTICAL
        card.background = makeRoundedSurface(context, fill, COLOR_BORDER_SUBTLE, RADIUS_CARD_DP, 1)
        card.setPadding(padH, padV, padH, padV)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(context, GRID_1_5_DP)
        card.layoutParams = lp

        if (!title.isNullOrBlank()) {
            val titleTv = TextView(context)
            titleTv.text = title
            titleTv.setTextColor(COLOR_TEXT_PRIMARY)
            titleTv.textSize = 14f
            titleTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            titleTv.setPadding(0, 0, 0, dp(context, GRID_HALF_DP))
            card.addView(titleTv)
        }
        if (!subtitle.isNullOrBlank()) {
            val subTv = TextView(context)
            subTv.text = subtitle
            subTv.setTextColor(COLOR_TEXT_SECONDARY)
            subTv.textSize = 11.5f
            subTv.setPadding(0, 0, 0, dp(context, GRID_1_DP))
            card.addView(subTv)
        }
        return card
    }

    fun createPageHeader(
        context: Context,
        title: String,
        subtitle: String
    ): LinearLayout {
        val header = LinearLayout(context)
        header.orientation = LinearLayout.VERTICAL
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(context, GRID_1_5_DP)
        header.layoutParams = lp

        val titleTv = TextView(context)
        titleTv.text = title
        titleTv.setTextColor(COLOR_TEXT_PRIMARY)
        titleTv.textSize = 18f
        titleTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        header.addView(titleTv)

        val subTv = TextView(context)
        subTv.text = subtitle
        subTv.setTextColor(COLOR_TEXT_SECONDARY)
        subTv.textSize = 11.5f
        subTv.setPadding(0, dp(context, 2), 0, 0)
        header.addView(subTv)
        return header
    }

    fun createBadgeChip(
        context: Context,
        label: String,
        bgArgb: Int = COLOR_SURFACE_ELEVATED,
        textArgb: Int = COLOR_ACCENT_CYAN
    ): TextView {
        val chip = TextView(context)
        chip.text = label
        chip.setTextColor(textArgb)
        chip.textSize = 10f
        chip.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        chip.gravity = Gravity.CENTER
        chip.background = makeRoundedSurface(context, bgArgb, textArgb, RADIUS_PILL_DP, 1)
        chip.setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3))
        return chip
    }

    enum class NavGlyph {
        STORE,
        LIBRARY,
        STUDIO_PLUS,
        PROFILE,
        SETTINGS
    }

    /**
     * Crisp procedural Dual-State navigation vector icon (0 PNG bloat, K2-safe).
     */
    class DualStateNavIconView(
        context: Context,
        private val glyph: NavGlyph
    ) : View(context) {
        private var isActiveState: Boolean = false
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val rectTmp = RectF()
        private val pathTmp = Path()

        fun setActiveState(active: Boolean) {
            if (isActiveState != active) {
                isActiveState = active
                invalidate()
            }
        }

        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val wPx = getWidth().toFloat()
            val hPx = getHeight().toFloat()
            if (wPx <= 2f || hPx <= 2f) return
            val s = if (wPx < hPx) wPx else hPx
            val cx = wPx * 0.5f
            val cy = hPx * 0.5f
            val r = s * 0.34f

            val fgColor = if (isActiveState) COLOR_ACCENT_CYAN else COLOR_TEXT_SECONDARY
            strokePaint.color = fgColor
            strokePaint.strokeWidth = (s * 0.085f).coerceAtLeast(2.2f)
            fillPaint.color = fgColor

            when (glyph) {
                NavGlyph.STORE -> {
                    rectTmp.set(cx - r, cy - r * 0.45f, cx + r, cy + r)
                    if (isActiveState) {
                        fillPaint.alpha = 56
                        c.drawRoundRect(rectTmp, r * 0.28f, r * 0.28f, fillPaint)
                        fillPaint.alpha = 255
                    }
                    c.drawRoundRect(rectTmp, r * 0.28f, r * 0.28f, strokePaint)
                    rectTmp.set(cx - r * 0.48f, cy - r * 1.02f, cx + r * 0.48f, cy - r * 0.08f)
                    c.drawArc(rectTmp, 180f, 180f, false, strokePaint)
                }
                NavGlyph.LIBRARY -> {
                    val gap = r * 0.22f
                    val box = r * 0.85f
                    if (isActiveState) {
                        fillPaint.alpha = 56
                        rectTmp.set(cx - r, cy - r, cx - gap * 0.5f, cy - gap * 0.5f)
                        c.drawRoundRect(rectTmp, r * 0.2f, r * 0.2f, fillPaint)
                        rectTmp.set(cx + gap * 0.5f, cy + gap * 0.5f, cx + r, cy + r)
                        c.drawRoundRect(rectTmp, r * 0.2f, r * 0.2f, fillPaint)
                        fillPaint.alpha = 255
                    }
                    rectTmp.set(cx - r, cy - r, cx - r + box, cy - r + box)
                    c.drawRoundRect(rectTmp, r * 0.2f, r * 0.2f, strokePaint)
                    rectTmp.set(cx + r - box, cy - r, cx + r, cy - r + box)
                    c.drawRoundRect(rectTmp, r * 0.2f, r * 0.2f, strokePaint)
                    rectTmp.set(cx - r, cy + r - box, cx - r + box, cy + r)
                    c.drawRoundRect(rectTmp, r * 0.2f, r * 0.2f, strokePaint)
                    rectTmp.set(cx + r - box, cy + r - box, cx + r, cy + r)
                    c.drawRoundRect(rectTmp, r * 0.2f, r * 0.2f, strokePaint)
                }
                NavGlyph.STUDIO_PLUS -> {
                    val plusColor = if (isActiveState) COLOR_TEXT_ON_ACCENT else COLOR_ACCENT_CYAN
                    strokePaint.color = plusColor
                    strokePaint.strokeWidth = (s * 0.11f).coerceAtLeast(2.8f)
                    val arm = r * 0.88f
                    c.drawLine(cx - arm, cy, cx + arm, cy, strokePaint)
                    c.drawLine(cx, cy - arm, cx, cy + arm, strokePaint)
                }
                NavGlyph.PROFILE -> {
                    val headR = r * 0.44f
                    if (isActiveState) {
                        fillPaint.alpha = 56
                        c.drawCircle(cx, cy - r * 0.36f, headR, fillPaint)
                        fillPaint.alpha = 255
                    }
                    c.drawCircle(cx, cy - r * 0.36f, headR, strokePaint)
                    pathTmp.reset()
                    pathTmp.moveTo(cx - r * 0.92f, cy + r * 0.96f)
                    pathTmp.quadTo(cx, cy + r * 0.08f, cx + r * 0.92f, cy + r * 0.96f)
                    c.drawPath(pathTmp, strokePaint)
                }
                NavGlyph.SETTINGS -> {
                    if (isActiveState) {
                        fillPaint.alpha = 56
                        c.drawCircle(cx, cy, r * 0.72f, fillPaint)
                        fillPaint.alpha = 255
                    }
                    c.drawCircle(cx, cy, r * 0.42f, strokePaint)
                    c.drawCircle(cx, cy, r * 0.86f, strokePaint)
                    c.drawLine(cx, cy - r * 1.08f, cx, cy - r * 0.78f, strokePaint)
                    c.drawLine(cx, cy + r * 0.78f, cx, cy + r * 1.08f, strokePaint)
                    c.drawLine(cx - r * 1.08f, cy, cx - r * 0.78f, cy, strokePaint)
                    c.drawLine(cx + r * 0.78f, cy, cx + r * 1.08f, cy, strokePaint)
                }
            }
        }
    }
}
// EOF_VERIFIED: DesignSystemV2Tokens.kt
