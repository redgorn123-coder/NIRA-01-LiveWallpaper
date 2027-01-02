package com.nira.livewallpaper

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * Interactive 02 Theme Preview Screen (V3.5.0 / VC 22).
 * - Floating `Lock | Home` switcher with smooth 350ms transition (Lock crisp 1.0x -> Home pre-blur 16px,
 *   dimOverlayAlpha = 0, subjectScale = 0.92x + Frosted 4x2 Widget + White-Outline Squircle Icons).
 * - Lock Screen Clock Mode selector: `SMART_FIT` (default — zero collision with system lock clock)
 *   vs `DEPTH_CLOCK` (Layer 1.5 behind character) + height slider (`depth_clock_y_pct`).
 * - Bottom 2-button bar: `Live Preview` and `ใช้ธีมนี้เลย` / `ปลดล็อก XX ฿`.
 * - Strictly recycles every preview Bitmap on dialog dismiss (0 Memory Leak) & 0 K2 Paint shadowing.
 */
/**
 * V3.5.2 Live FX Preview Simulation State (Scoped Override NIRA-OVR-2026-V352-PHASE2-01).
 */
data class PreviewFxSimState(
    val chargingSurge: Boolean = false,
    val rainFx: Boolean = false,
    val nightAmoled: Boolean = false
) {
    val hasAnyFx: Boolean get() = chargingSurge || rainFx || nightAmoled

    fun badgeLabel(): String {
        val parts = ArrayList<String>(3)
        if (chargingSurge) parts.add("CHARGING")
        if (rainFx) parts.add("RAIN")
        if (nightAmoled) parts.add("AMOLED")
        return if (parts.isEmpty()) "DEFAULT" else parts.joinToString(" + ")
    }
}

object ThemePreviewUiBinder {

    /**
     * Scoped Override NIRA-OVR-2027-V375-HARDENING-01:
     * Maps raw Lock Clock mode key (`SMART_FIT` / `DEPTH_CLOCK`) to localized display text.
     */
    fun formatLockClockModeDisplayLabel(
        rawMode: String?,
        smartFitLabel: String,
        depthClockLabel: String
    ): String {
        return if (rawMode.equals(ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK, ignoreCase = true)) {
            depthClockLabel
        } else {
            smartFitLabel
        }
    }

    fun showThemePreviewDialog(
        activity: Activity,
        themeSet: ThemeSetManifest,
        entitlements: UserEntitlements,
        onLivePreviewClick: (ThemeSetManifest) -> Unit,
        onApplyThemeClick: (ThemeSetManifest) -> Unit,
        onBuyThemeClick: (ThemeSetManifest) -> Unit,
        formattedPriceOverride: String? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val owned = ThemeStoreCatalog.isThemeSetOwned(themeSet, entitlements)
        val previewBitmaps = ArrayList<Bitmap>(4)
        var homeAnimator: ValueAnimator? = null
        var fxPulseAnimator: ValueAnimator? = null
        var fxState = PreviewFxSimState()

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recycleAll() {
            homeAnimator?.cancel()
            homeAnimator = null
            fxPulseAnimator?.cancel()
            fxPulseAnimator = null
            for (bmp in previewBitmaps) {
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Throwable) {
                }
            }
            previewBitmaps.clear()
        }

        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF040812.toInt())
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        // Top Bar: Back + Theme Name + Badge
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        topRow.addView(Button(activity).apply {
            text = activity.getString(R.string.common_back)
            isAllCaps = false
            textSize = 11.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF102038.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(10)
            }
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { dialog.dismiss() }
        })
        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(activity).apply {
            text = themeSet.name
            NiraUiTokens.applyTitleStyle(this, sizeSp = 15.5f)
        })
        titleCol.addView(TextView(activity).apply {
            text = "4-in-1 Cohesive Set • Blur ${themeSet.homeScreen.blurRadius}px • Dim ${(themeSet.homeScreen.dimOverlayAlpha * 100f).roundToInt()}% • ${themeSet.homeScreen.transitionMs}ms"
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = themeSet.sharedTokens.primaryArgb)
        })
        topRow.addView(titleCol)
        root.addView(topRow)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // Interactive Dual-Scene Preview Stage Frame (Lock vs Home 350ms Animation)
        val lockBmp = renderPreviewSceneBitmap(themeSet, isHomeMode = false, widthPx = 420, heightPx = 680)
        val homeBmp = renderPreviewSceneBitmap(themeSet, isHomeMode = true, widthPx = 420, heightPx = 680)
        previewBitmaps.add(lockBmp)
        previewBitmaps.add(homeBmp)

        val stageFrame = FrameLayout(activity).apply {
            background = NiraUiTokens.makeGlassCard(
                activity,
                bgColor = 0xFF060C18.toInt(),
                borderColor = themeSet.sharedTokens.borderStrokeArgb,
                radiusDp = 22
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(360)
            ).apply { bottomMargin = dp(12) }
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }

        val lockImgView = ImageView(activity).apply {
            setImageBitmap(lockBmp)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val homeImgView = ImageView(activity).apply {
            setImageBitmap(homeBmp)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        stageFrame.addView(lockImgView)
        stageFrame.addView(homeImgView)

        // Floating Lock | Home Pill Switcher at top-center of preview frame
        val pillSwitcher = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = NiraUiTokens.makePill(activity, 0xCC060E1C.toInt(), themeSet.sharedTokens.borderStrokeArgb, 20)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = dp(12) }
        }
        val btnLockMode = Button(activity).apply {
            text = "Lock Screen"
            isAllCaps = false
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(dp(106), dp(32)).apply { marginEnd = dp(4) }
            setPadding(dp(6), 0, dp(6), 0)
        }
        val btnHomeMode = Button(activity).apply {
            text = "Home Screen"
            isAllCaps = false
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(dp(106), dp(32))
            setPadding(dp(6), 0, dp(6), 0)
        }
        pillSwitcher.addView(btnLockMode)
        pillSwitcher.addView(btnHomeMode)
        stageFrame.addView(pillSwitcher)

        val previewModeCaption = TextView(activity).apply {
            text = activity.getString(R.string.preview_lock_caption_default)
            setTextColor(0xFFEAF7FF.toInt())
            textSize = 10.5f
            gravity = Gravity.CENTER
            background = NiraUiTokens.makePill(activity, 0xBB060E1C.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(10) }
        }
        stageFrame.addView(previewModeCaption)
        body.addView(stageFrame)

        var showingHome = false
        fun updateLockHomeChrome(targetHome: Boolean, animate: Boolean) {
            showingHome = targetHome
            btnLockMode.setTextColor(if (!targetHome) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnLockMode.typeface = Typeface.create(Typeface.SANS_SERIF, if (!targetHome) Typeface.BOLD else Typeface.NORMAL)
            btnLockMode.background = NiraUiTokens.makePill(
                activity,
                if (!targetHome) themeSet.sharedTokens.primaryArgb else Color.TRANSPARENT,
                if (!targetHome) themeSet.sharedTokens.primaryArgb else Color.TRANSPARENT,
                16
            )
            btnHomeMode.setTextColor(if (targetHome) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnHomeMode.typeface = Typeface.create(Typeface.SANS_SERIF, if (targetHome) Typeface.BOLD else Typeface.NORMAL)
            btnHomeMode.background = NiraUiTokens.makePill(
                activity,
                if (targetHome) themeSet.sharedTokens.primaryArgb else Color.TRANSPARENT,
                if (targetHome) themeSet.sharedTokens.primaryArgb else Color.TRANSPARENT,
                16
            )
            previewModeCaption.text = if (targetHome) {
                activity.getString(
                    R.string.preview_home_caption_format,
                    themeSet.homeScreen.blurRadius,
                    themeSet.homeScreen.subjectScale.toString()
                )
            } else {
                val clockDisplay = formatLockClockModeDisplayLabel(
                    rawMode = WallpaperPrefs.getLockClockMode(activity),
                    smartFitLabel = activity.getString(R.string.preview_clock_mode_smart_fit_label),
                    depthClockLabel = activity.getString(R.string.preview_clock_mode_depth_label)
                )
                activity.getString(
                    R.string.preview_lock_caption_format,
                    clockDisplay
                )
            }
            homeAnimator?.cancel()
            val targetAlpha = if (targetHome) 1.0f else 0.0f
            if (!animate) {
                homeImgView.alpha = targetAlpha
            } else {
                val anim = ValueAnimator.ofFloat(homeImgView.alpha, targetAlpha)
                anim.duration = themeSet.homeScreen.transitionMs.toLong().coerceIn(150L, 600L)
                anim.addUpdateListener { va: ValueAnimator ->
                    val v = (va.animatedValue as? Float) ?: targetAlpha
                    homeImgView.alpha = v
                }
                homeAnimator = anim
                anim.start()
            }
        }
        btnLockMode.setOnClickListener { updateLockHomeChrome(targetHome = false, animate = true) }
        btnHomeMode.setOnClickListener { updateLockHomeChrome(targetHome = true, animate = true) }
        updateLockHomeChrome(targetHome = false, animate = false)

        // V3.5.2 Live FX Preview Simulation Card (Charging Surge / Rain / Night AMOLED / Reset)
        val fxSimCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.SPARK_ICON_PORT,
            title = activity.getString(R.string.preview_fx_title),
            accentArgb = themeSet.sharedTokens.accentArgb
        )
        val fxStatusLabel = TextView(activity).apply {
            text = activity.getString(R.string.preview_fx_status_default)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = 0xFFB9E5FF.toInt())
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        fxSimCard.addView(fxStatusLabel)

        val fxRowTop = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        val btnSimCharge = Button(activity).apply {
            text = "⚡ Charging Surge"
            isAllCaps = false
            textSize = 10.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(6) }
            setPadding(dp(4), 0, dp(4), 0)
        }
        val btnSimRain = Button(activity).apply {
            text = "🌧 Test Rain"
            isAllCaps = false
            textSize = 10.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
            setPadding(dp(4), 0, dp(4), 0)
        }
        fxRowTop.addView(btnSimCharge)
        fxRowTop.addView(btnSimRain)
        fxSimCard.addView(fxRowTop)

        val fxRowBottom = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val btnSimNight = Button(activity).apply {
            text = "🌙 Night AMOLED"
            isAllCaps = false
            textSize = 10.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.3f).apply { marginEnd = dp(6) }
            setPadding(dp(4), 0, dp(4), 0)
        }
        val btnSimReset = Button(activity).apply {
            text = activity.getString(R.string.common_reset_short)
            isAllCaps = false
            textSize = 10.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_LABEL)
            background = NiraUiTokens.makePill(activity, 0xFF102038.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.7f)
            setPadding(dp(4), 0, dp(4), 0)
        }
        fxRowBottom.addView(btnSimNight)
        fxRowBottom.addView(btnSimReset)
        fxSimCard.addView(fxRowBottom)
        body.addView(fxSimCard)

        fun applyFxSimulationState(nextFx: PreviewFxSimState, animatePulse: Boolean) {
            fxState = nextFx
            val newLockBmp = renderFxPreviewSceneBitmap(themeSet, isHomeMode = false, widthPx = 420, heightPx = 680, fxState = fxState)
            val newHomeBmp = renderFxPreviewSceneBitmap(themeSet, isHomeMode = true, widthPx = 420, heightPx = 680, fxState = fxState)
            val oldBitmaps = ArrayList<Bitmap>(previewBitmaps)
            previewBitmaps.clear()
            previewBitmaps.add(newLockBmp)
            previewBitmaps.add(newHomeBmp)
            lockImgView.setImageBitmap(newLockBmp)
            homeImgView.setImageBitmap(newHomeBmp)
            for (oldBmp in oldBitmaps) {
                try {
                    if (!oldBmp.isRecycled) oldBmp.recycle()
                } catch (_: Throwable) {
                }
            }

            btnSimCharge.setTextColor(if (fxState.chargingSurge) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSimCharge.typeface = Typeface.create(Typeface.SANS_SERIF, if (fxState.chargingSurge) Typeface.BOLD else Typeface.NORMAL)
            btnSimCharge.background = NiraUiTokens.makePill(
                activity,
                if (fxState.chargingSurge) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                if (fxState.chargingSurge) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            btnSimRain.setTextColor(if (fxState.rainFx) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSimRain.typeface = Typeface.create(Typeface.SANS_SERIF, if (fxState.rainFx) Typeface.BOLD else Typeface.NORMAL)
            btnSimRain.background = NiraUiTokens.makePill(
                activity,
                if (fxState.rainFx) 0xFF38BDF8.toInt() else 0xFF102038.toInt(),
                if (fxState.rainFx) 0xFF38BDF8.toInt() else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            btnSimNight.setTextColor(if (fxState.nightAmoled) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSimNight.typeface = Typeface.create(Typeface.SANS_SERIF, if (fxState.nightAmoled) Typeface.BOLD else Typeface.NORMAL)
            btnSimNight.background = NiraUiTokens.makePill(
                activity,
                if (fxState.nightAmoled) NiraUiTokens.COLOR_ACCENT_ROYAL else 0xFF102038.toInt(),
                if (fxState.nightAmoled) NiraUiTokens.COLOR_ACCENT_ROYAL else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            fxStatusLabel.text = activity.getString(R.string.preview_fx_status_format, fxState.badgeLabel())

            fxPulseAnimator?.cancel()
            if (animatePulse && fxState.hasAnyFx) {
                val pulseAnim = ValueAnimator.ofFloat(0.84f, 1.0f)
                pulseAnim.duration = 280L
                pulseAnim.addUpdateListener { va: ValueAnimator ->
                    val v = (va.animatedValue as? Float) ?: 1.0f
                    stageFrame.alpha = v
                }
                fxPulseAnimator = pulseAnim
                pulseAnim.start()
            } else {
                stageFrame.alpha = 1.0f
            }
        }
        btnSimCharge.setOnClickListener {
            applyFxSimulationState(fxState.copy(chargingSurge = !fxState.chargingSurge), animatePulse = true)
        }
        btnSimRain.setOnClickListener {
            applyFxSimulationState(fxState.copy(rainFx = !fxState.rainFx), animatePulse = true)
        }
        btnSimNight.setOnClickListener {
            applyFxSimulationState(fxState.copy(nightAmoled = !fxState.nightAmoled), animatePulse = true)
        }
        btnSimReset.setOnClickListener {
            applyFxSimulationState(PreviewFxSimState(), animatePulse = false)
        }
        applyFxSimulationState(PreviewFxSimState(), animatePulse = false)

        // Lock Screen Clock Mode Card (SMART_FIT vs DEPTH_CLOCK + Height Slider)
        val clockCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.WEATHER_CLOCK,
            title = activity.getString(R.string.preview_clock_mode_title),
            accentArgb = themeSet.sharedTokens.primaryArgb
        )
        val clockBtnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val btnSmartFit = Button(activity).apply {
            text = activity.getString(R.string.preview_clock_smart_fit)
            isAllCaps = false
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) }
        }
        val btnDepthClock = Button(activity).apply {
            text = activity.getString(R.string.preview_clock_depth)
            isAllCaps = false
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
        }
        clockBtnRow.addView(btnSmartFit)
        clockBtnRow.addView(btnDepthClock)
        clockCard.addView(clockBtnRow)

        val clockSliderBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val yPctLabel = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
            typeface = Typeface.MONOSPACE
        }
        val yPctSeek = SeekBar(activity).apply {
            max = 18 // 10..28 -> 0.10f..0.28f
            progress = ((WallpaperPrefs.getDepthClockYPct(activity) * 100f).roundToInt() - 10).coerceIn(0, 18)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val pct = 10 + progress
                    yPctLabel.text = activity.getString(R.string.preview_clock_y_format, pct)
                    if (fromUser) {
                        WallpaperPrefs.setDepthClockYPct(activity, (pct / 100f).coerceIn(0.10f, 0.28f))
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        val depthClockTip = TextView(activity).apply {
            text = activity.getString(R.string.preview_clock_vivo_guide)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = 0xFFF5D487.toInt())
            setPadding(0, dp(4), 0, 0)
        }
        clockSliderBox.addView(yPctLabel)
        clockSliderBox.addView(yPctSeek)
        clockSliderBox.addView(depthClockTip)
        clockCard.addView(clockSliderBox)
        body.addView(clockCard)

        fun refreshClockModeUi() {
            val curMode = WallpaperPrefs.getLockClockMode(activity)
            val isSmart = curMode == ThemeSetManifest.CLOCK_MODE_SMART_FIT
            btnSmartFit.setTextColor(if (isSmart) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSmartFit.typeface = Typeface.create(Typeface.SANS_SERIF, if (isSmart) Typeface.BOLD else Typeface.NORMAL)
            btnSmartFit.background = NiraUiTokens.makePill(
                activity,
                if (isSmart) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                if (isSmart) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            btnDepthClock.setTextColor(if (!isSmart) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnDepthClock.typeface = Typeface.create(Typeface.SANS_SERIF, if (!isSmart) Typeface.BOLD else Typeface.NORMAL)
            btnDepthClock.background = NiraUiTokens.makePill(
                activity,
                if (!isSmart) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                if (!isSmart) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            clockSliderBox.visibility = if (isSmart) View.GONE else View.VISIBLE
            val pct = (WallpaperPrefs.getDepthClockYPct(activity) * 100f).roundToInt()
            yPctLabel.text = activity.getString(R.string.preview_clock_y_format, pct)
            if (!showingHome) {
                val clockDisplay = formatLockClockModeDisplayLabel(
                    rawMode = curMode,
                    smartFitLabel = activity.getString(R.string.preview_clock_mode_smart_fit_label),
                    depthClockLabel = activity.getString(R.string.preview_clock_mode_depth_label)
                )
                previewModeCaption.text = activity.getString(R.string.preview_lock_caption_format, clockDisplay)
            } else {
                previewModeCaption.text = activity.getString(
                    R.string.preview_home_caption_format,
                    themeSet.homeScreen.blurRadius,
                    themeSet.homeScreen.subjectScale.toString()
                )
            }
        }
        btnSmartFit.setOnClickListener {
            WallpaperPrefs.setLockClockMode(activity, ThemeSetManifest.CLOCK_MODE_SMART_FIT)
            refreshClockModeUi()
        }
        btnDepthClock.setOnClickListener {
            WallpaperPrefs.setLockClockMode(activity, ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK)
            WallpaperPrefs.setDepthClockEnabled(activity, true)
            refreshClockModeUi()
        }
        refreshClockModeUi()

        scroll.addView(body)
        root.addView(scroll)

        // Bottom 2-Button Action Bar: Live Preview + Apply / Buy
        val bottomBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        bottomBar.addView(Button(activity).apply {
            text = "Live Preview"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF10243E.toInt(), themeSet.sharedTokens.primaryArgb, 14)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) }
            setOnClickListener {
                dialog.dismiss()
                onLivePreviewClick(themeSet)
            }
        })
        bottomBar.addView(Button(activity).apply {
            text = if (owned) {
                activity.getString(R.string.preview_btn_apply_now)
            } else if (!formattedPriceOverride.isNullOrBlank()) {
                activity.getString(R.string.preview_btn_unlock_price, formattedPriceOverride)
            } else {
                activity.getString(R.string.preview_btn_unlock_thb, themeSet.pricing.priceThb)
            }
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(
                activity,
                if (owned) themeSet.sharedTokens.primaryArgb else themeSet.sharedTokens.accentArgb,
                if (owned) themeSet.sharedTokens.primaryArgb else themeSet.sharedTokens.accentArgb,
                14
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.35f)
            setOnClickListener {
                dialog.dismiss()
                if (owned) {
                    ApplyHubUiBinder.showApplyHubDialog(
                        activity = activity,
                        themeSet = themeSet,
                        onApplyWallpaperClick = onApplyThemeClick,
                        onSyncSmartDock = {
                            SmartDockStateManager.broadcastSync(activity)
                            MusicControlBridge.bindAllCyberDeckMusicControls(activity)
                        }
                    )
                } else {
                    onBuyThemeClick(themeSet)
                }
            }
        })
        root.addView(bottomBar)

        dialog.setContentView(root)
        dialog.setOnDismissListener { recycleAll() }
        dialog.show()
    }

    /**
     * Renders a crisp procedural preview Bitmap for Lock Scene or Home Scene (0 MB Heavy PNG Bloat).
     * Strictly uses `this.style = Paint.Style.*` (0 K2 shadowing).
     * Signature kept 100% backward-compatible for locked ThemeStoreUiBinder.kt.
     */
    fun renderPreviewSceneBitmap(
        themeSet: ThemeSetManifest,
        isHomeMode: Boolean,
        widthPx: Int,
        heightPx: Int
    ): Bitmap {
        return renderFxPreviewSceneBitmap(
            themeSet = themeSet,
            isHomeMode = isHomeMode,
            widthPx = widthPx,
            heightPx = heightPx,
            fxState = PreviewFxSimState()
        )
    }

    /**
     * V3.5.2 FX-aware procedural preview renderer supporting live simulation of Charging Surge,
     * Rain streaks, and Night AMOLED dimming (Scoped Override NIRA-OVR-2026-V352-PHASE2-01).
     */
    fun renderFxPreviewSceneBitmap(
        themeSet: ThemeSetManifest,
        isHomeMode: Boolean,
        widthPx: Int,
        heightPx: Int,
        fxState: PreviewFxSimState
    ): Bitmap {
        val w = widthPx.coerceIn(180, 540)
        val h = heightPx.coerceIn(240, 820)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvasRef = Canvas(bmp)
        val primary = if (fxState.chargingSurge) 0xFF00F0FF.toInt() else themeSet.sharedTokens.primaryArgb
        val accent = themeSet.sharedTokens.accentArgb
        val glassSurface = if (fxState.nightAmoled) 0xE6050810.toInt() else themeSet.sharedTokens.surfaceGlassArgb
        val borderStroke = if (fxState.chargingSurge) primary else themeSet.sharedTokens.borderStrokeArgb

        val bgTop = if (fxState.nightAmoled) 0xFF020408.toInt() else themeSet.proceduralBgTopArgb
        val bgBottom = if (fxState.nightAmoled) 0xFF000000.toInt() else themeSet.proceduralBgBottomArgb

        // 1. Stage Gradient Backdrop (Home Mode preserves full brightness: dimOverlayAlpha = 0!)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                bgTop, bgBottom, Shader.TileMode.CLAMP
            )
            this.style = Paint.Style.FILL
        }
        canvasRef.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Subtle atmospheric halo (softened in Home pre-blur / Night AMOLED mode, boosted in Charging Surge)
        val baseHaloAlpha = if (isHomeMode) 56 else 92
        val haloAlpha = when {
            fxState.chargingSurge -> (baseHaloAlpha + 48).coerceAtMost(160)
            fxState.nightAmoled -> (baseHaloAlpha / 2).coerceAtLeast(24)
            else -> baseHaloAlpha
        }
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(haloAlpha, Color.red(primary), Color.green(primary), Color.blue(primary))
            this.style = Paint.Style.FILL
        }
        canvasRef.drawCircle(w * 0.5f, h * 0.52f, w * (if (isHomeMode) 0.48f else 0.38f), glowPaint)

        // 2. Pedestal Ring + Character Silhouette (1.0x on Lock, subjectScale = 0.92x on Home)
        val subjScale = if (isHomeMode) themeSet.homeScreen.subjectScale else 1.0f
        val pedY = h * 0.80f
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = primary
            this.style = Paint.Style.STROKE
            strokeWidth = if (fxState.chargingSurge) 6.2f else if (isHomeMode) 3.0f else 4.2f
        }
        val rx = w * 0.30f * subjScale
        val ry = w * 0.075f * subjScale
        canvasRef.drawOval(RectF(w * 0.5f - rx, pedY - ry, w * 0.5f + rx, pedY + ry), ringPaint)

        if (fxState.chargingSurge) {
            val surgeOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent))
                this.style = Paint.Style.STROKE
                strokeWidth = 3.2f
            }
            canvasRef.drawOval(RectF(w * 0.5f - rx * 1.24f, pedY - ry * 1.32f, w * 0.5f + rx * 1.24f, pedY + ry * 1.32f), surgeOuter)
            val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.FILL
                shader = LinearGradient(
                    0f, h * 0.36f, 0f, pedY,
                    Color.TRANSPARENT,
                    Color.argb(96, Color.red(primary), Color.green(primary), Color.blue(primary)),
                    Shader.TileMode.CLAMP
                )
            }
            canvasRef.drawRect(w * 0.18f, h * 0.36f, w * 0.82f, pedY, scanPaint)
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = primary
                this.style = Paint.Style.FILL
            }
            canvasRef.drawRoundRect(RectF(w * 0.06f, h * 0.955f, w * 0.94f, h * 0.972f), 6f, 6f, barPaint)
        }

        if (themeSet.showCharacterOnStage) {
            val charPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = if (fxState.nightAmoled) 0xEE0B1422.toInt() else if (isHomeMode) 0xCC162B46.toInt() else 0xEE183354.toInt()
                this.style = Paint.Style.FILL
            }
            val charRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = primary
                this.style = Paint.Style.STROKE
                strokeWidth = if (fxState.chargingSurge) 3.6f else 2.4f
            }
            val headR = w * 0.088f * subjScale
            val headCy = h * 0.42f + (if (isHomeMode) h * 0.03f else 0f)
            canvasRef.drawCircle(w * 0.5f, headCy, headR, charPaint)
            canvasRef.drawCircle(w * 0.5f, headCy, headR, charRim)
            val bodyRect = RectF(
                w * 0.5f - w * 0.14f * subjScale,
                headCy + headR * 1.05f,
                w * 0.5f + w * 0.14f * subjScale,
                pedY
            )
            canvasRef.drawRoundRect(bodyRect, 24f, 24f, charPaint)
            canvasRef.drawRoundRect(bodyRect, 24f, 24f, charRim)
        }

        if (fxState.rainFx) {
            val rainTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = 0x260A3658.toInt()
                this.style = Paint.Style.FILL
            }
            canvasRef.drawRect(0f, 0f, w.toFloat(), h.toFloat(), rainTint)
            val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = 0xAA7CE8FF.toInt()
                this.style = Paint.Style.STROKE
                strokeWidth = 2.0f
                strokeCap = Paint.Cap.ROUND
            }
            for (i in 0 until 22) {
                val sx = ((i * 53 + 17) % 100) / 100f * w
                val sy = ((i * 37 + 11) % 88) / 100f * h
                val len = 24f + (i % 4) * 9f
                canvasRef.drawLine(sx, sy, sx - len * 0.24f, sy + len, dropPaint)
            }
        }

        if (!isHomeMode) {
            // 3A. Lock Screen: Smart Fit Clock Safe Zone Preview
            val clkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = themeSet.sharedTokens.textPrimaryArgb
                textSize = w * 0.19f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = accent
                textSize = w * 0.042f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvasRef.drawText("TUE, 22 DEC", w * 0.5f, h * 0.17f, datePaint)
            canvasRef.drawText("11:30", w * 0.5f, h * 0.27f, clkPaint)
            if (fxState.hasAnyFx) {
                val fxTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = primary
                    textSize = w * 0.036f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvasRef.drawText("FX: ${fxState.badgeLabel()}", w * 0.5f, h * 0.32f, fxTagPaint)
            }
        } else {
            // 3B. Home Screen: Frosted 4x2 Widget (with Music Controls) + White-Outline Squircle Icon Row
            val widgetRect = RectF(w * 0.08f, h * 0.14f, w * 0.92f, h * 0.35f)
            val wFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = glassSurface
                this.style = Paint.Style.FILL
            }
            val wBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = borderStroke
                this.style = Paint.Style.STROKE
                strokeWidth = 2.0f
            }
            canvasRef.drawRoundRect(widgetRect, 24f, 24f, wFill)
            canvasRef.drawRoundRect(widgetRect, 24f, 24f, wBorder)

            val wClock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = 0xFFFFFFFF.toInt()
                textSize = w * 0.085f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val wSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = primary
                textSize = w * 0.034f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val wMusic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = 0xFFEAF7FF.toInt()
                textSize = w * 0.038f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            val subText = when {
                fxState.chargingSurge -> "⚡ 100% SURGE • NIRA"
                fxState.rainFx -> "26C RAIN • PM12 • NIRA"
                fxState.nightAmoled -> "AMOLED NIGHT • NIRA"
                else -> "30C • PM18 • NIRA"
            }
            canvasRef.drawText("11:30", widgetRect.left + 20f, widgetRect.top + widgetRect.height() * 0.45f, wClock)
            canvasRef.drawText(subText, widgetRect.left + 20f, widgetRect.top + widgetRect.height() * 0.78f, wSub)
            canvasRef.drawText("⏮  ⏯  ⏭", widgetRect.right - 18f, widgetRect.top + widgetRect.height() * 0.45f, wMusic)

            // 4 White-Outline Squircle Icons along lower dock
            val iconSize = w * 0.14f
            val gap = (w * 0.84f - iconSize * 4f) / 3f
            val rowTop = h * 0.82f
            for (i in 0 until 4) {
                val ix = w * 0.08f + i * (iconSize + gap)
                val ir = RectF(ix, rowTop, ix + iconSize, rowTop + iconSize)
                canvasRef.drawRoundRect(ir, iconSize * 0.28f, iconSize * 0.28f, wFill)
                canvasRef.drawRoundRect(ir, iconSize * 0.28f, iconSize * 0.28f, wBorder)
                val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = if (i == 3) accent else 0xFFFFFFFF.toInt()
                    this.style = Paint.Style.STROKE
                    strokeWidth = 2.4f
                }
                canvasRef.drawCircle(ir.centerX(), ir.centerY(), iconSize * 0.20f, dotP)
            }
        }
        return bmp
    }
}
// EOF_VERIFIED: ThemePreviewUiBinder.kt
