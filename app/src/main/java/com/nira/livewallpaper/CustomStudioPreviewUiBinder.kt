package com.nira.livewallpaper

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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
import kotlin.math.roundToInt

/**
 * Queue 4A Interactive Custom Studio Theme Preview Dialog (V3.5.8 / VC 29).
 *
 * - Pure Additive counterpart to locked `ThemePreviewUiBinder.kt` (0 edits to locked file).
 * - Renders the user's actual local `lock_bg.png`, pre-blurred `home_bg_blur.png` (16px, 0% dim),
 *   and optional ML Kit True Alpha `cutout_fg.png` layered OVER the Depth Clock so users preview
 *   their exact Lock | Home 350ms transition before entering `03 Apply Hub`.
 * - Strictly recycles every preview Bitmap on dialog dismiss (0 Memory Leak) & 0 K2 shadowing.
 */
object CustomStudioPreviewUiBinder {

    /**
     * Pure-JVM preview Depth Clock visibility rule (V3.7.3):
     * - `SMART_FIT` hides the redundant preview Depth Clock overlay (native Android lock clock is used).
     * - `DEPTH_CLOCK` draws the custom depth clock cleanly below the floating Lock|Home pill.
     */
    fun shouldDrawPreviewDepthClock(clockMode: String): Boolean {
        return ThemeSetManifest.normalizeClockMode(clockMode) == ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK
    }

    /**
     * Pure-JVM normalized baseline Y for preview `DEPTH_CLOCK` keeping date + digits strictly below
     * the floating `Lock Screen | Home Screen` segmented pill with zero top clipping.
     */
    fun computePreviewClockBaselineNorm(clockYPct: Float): Float {
        val safeY = if (clockYPct.isFinite()) clockYPct.coerceIn(0.10f, 0.28f) else 0.16f
        return (safeY + 0.18f).coerceIn(0.28f, 0.48f)
    }

    fun showCustomStudioPreviewDialog(
        activity: Activity,
        record: CustomStudioThemeStore.CustomStudioPackRecord,
        onLivePreviewClick: (ThemeSetManifest) -> Unit,
        onApplyThemeClick: (ThemeSetManifest) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val themeSet = record.manifest
        val previewBitmaps = ArrayList<Bitmap>(6)
        var homeAnimator: ValueAnimator? = null

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recycleAll() {
            homeAnimator?.cancel()
            homeAnimator = null
            StudioCanaryGuard.recycleBitmapsSafe(previewBitmaps)
            previewBitmaps.clear()
        }

        val lockSrc = CustomStudioThemeStore.decodeBoundedFileBitmap(
            CustomStudioThemeStore.resolveLockBgFile(activity, record.customId),
            maxDim = 720
        )
        val homeSrc = CustomStudioThemeStore.decodeBoundedFileBitmap(
            CustomStudioThemeStore.resolveHomeBlurFile(activity, record.customId),
            maxDim = 540
        )
        val cutoutSrc = if (record.hasCutout) {
            CustomStudioThemeStore.decodeBoundedFileBitmap(
                CustomStudioThemeStore.resolveCutoutFgFile(activity, record.customId),
                maxDim = 720
            )
        } else {
            null
        }
        if (lockSrc != null) previewBitmaps.add(lockSrc)
        if (homeSrc != null) previewBitmaps.add(homeSrc)
        if (cutoutSrc != null) previewBitmaps.add(cutoutSrc)

        fun composePreviewFrame(isHomeMode: Boolean, clockMode: String, clockYPct: Float): Bitmap {
            val w = 420
            val h = 746
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvasRef = Canvas(out)
            val primary = themeSet.sharedTokens.primaryArgb
            val accent = themeSet.sharedTokens.accentArgb
            val glassSurface = themeSet.sharedTokens.surfaceGlassArgb
            val borderStroke = themeSet.sharedTokens.borderStrokeArgb

            val bgSrc = if (isHomeMode) (homeSrc ?: lockSrc) else lockSrc
            val dstRect = Rect(0, 0, w, h)
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (bgSrc != null && !bgSrc.isRecycled) {
                canvasRef.drawBitmap(bgSrc, null, dstRect, bmpPaint)
            } else {
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = themeSet.proceduralBgTopArgb
                    this.style = Paint.Style.FILL
                }
                canvasRef.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fillPaint)
            }

            if (!isHomeMode) {
                if (shouldDrawPreviewDepthClock(clockMode)) {
                    val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = accent
                        textSize = w * 0.042f
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                        setShadowLayer(6f, 0f, 2f, 0xAA000000.toInt())
                    }
                    val clkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = themeSet.sharedTokens.textPrimaryArgb
                        textSize = w * 0.20f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                        setShadowLayer(10f, 0f, 3f, 0xBB000000.toInt())
                    }
                    val clockBaselineY = h * computePreviewClockBaselineNorm(clockYPct)
                    val dateBaselineY = (clockBaselineY - w * 0.185f).coerceAtLeast(h * 0.165f)
                    canvasRef.drawText("THU, 24 DEC", w * 0.5f, dateBaselineY, datePaint)
                    canvasRef.drawText("11:30", w * 0.5f, clockBaselineY, clkPaint)

                    // Draw True Alpha AI Cutout OVER the clock in DEPTH_CLOCK mode!
                    if (cutoutSrc != null && !cutoutSrc.isRecycled) {
                        canvasRef.drawBitmap(cutoutSrc, null, dstRect, bmpPaint)
                    }
                }
            } else {
                // Home Screen: Frosted 4x2 Smart Dock Widget + 4 Outline White Icons tinted with Auto-Palette
                val widgetRect = RectF(w * 0.08f, h * 0.16f, w * 0.92f, h * 0.36f)
                val wFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = glassSurface
                    this.style = Paint.Style.FILL
                }
                val wBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = borderStroke
                    this.style = Paint.Style.STROKE
                    strokeWidth = 2.2f
                }
                canvasRef.drawRoundRect(widgetRect, 24f, 24f, wFill)
                canvasRef.drawRoundRect(widgetRect, 24f, 24f, wBorder)

                val wClock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = Color.WHITE
                    textSize = w * 0.084f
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
                canvasRef.drawText("11:30", widgetRect.left + 20f, widgetRect.top + widgetRect.height() * 0.46f, wClock)
                canvasRef.drawText("MY STUDIO • 4-IN-1", widgetRect.left + 20f, widgetRect.top + widgetRect.height() * 0.78f, wSub)
                canvasRef.drawText("⏮  ⏯  ⏭", widgetRect.right - 18f, widgetRect.top + widgetRect.height() * 0.46f, wMusic)

                val iconSize = w * 0.14f
                val gap = (w * 0.84f - iconSize * 4f) / 3f
                val rowTop = h * 0.82f
                for (i in 0 until 4) {
                    val ix = w * 0.08f + i * (iconSize + gap)
                    val ir = RectF(ix, rowTop, ix + iconSize, rowTop + iconSize)
                    canvasRef.drawRoundRect(ir, iconSize * 0.28f, iconSize * 0.28f, wFill)
                    canvasRef.drawRoundRect(ir, iconSize * 0.28f, iconSize * 0.28f, wBorder)
                    val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = if (i == 3) accent else Color.WHITE
                        this.style = Paint.Style.STROKE
                        strokeWidth = 2.4f
                    }
                    canvasRef.drawCircle(ir.centerX(), ir.centerY(), iconSize * 0.20f, dotP)
                }
            }
            return out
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
            val modeTag = when {
                record.hasVideoBackground -> activity.getString(R.string.studio_badge_custom_video)
                record.hasProceduralBackground -> activity.getString(R.string.studio_badge_custom_glsl)
                record.hasCutout -> activity.getString(R.string.studio_badge_cutout_ready)
                else -> activity.getString(R.string.studio_badge_fullbleed)
            }
            val activeLayers = StudioLayerMixerSpec.countActiveOverlayLayers(record.mixerState.sanitized())
            val charAuraBadge = if (record.mixerState.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D) {
                val prof = ModularCharacterRegistry.loadProfile(activity, record.mixerState.characterId)
                val effAura = ModularCharacterRegistry.resolveEffectiveAuraSpec(activity, record.mixerState.characterId).first
                " • " + activity.getString(R.string.char_aura_preview_badge_format, prof.displayName, effAura.auraStyle)
            } else {
                ""
            }
            text = activity.getString(
                R.string.studio_preview_subtitle_format,
                modeTag,
                activeLayers
            ) + charAuraBadge
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = themeSet.sharedTokens.primaryArgb)
        })
        topRow.addView(titleCol)
        root.addView(topRow)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        val initClockMode = WallpaperPrefs.getLockClockMode(activity)
        val initClockYPct = WallpaperPrefs.getDepthClockYPct(activity)
        var renderedLockBmp = composePreviewFrame(false, initClockMode, initClockYPct)
        var renderedHomeBmp = composePreviewFrame(true, initClockMode, initClockYPct)
        previewBitmaps.add(renderedLockBmp)
        previewBitmaps.add(renderedHomeBmp)

        val dm = activity.resources.displayMetrics
        val availWidthPx = (dm.widthPixels - dp(28)).coerceAtLeast(dp(240))
        val targetHeightPx = (dm.heightPixels * 0.56f).roundToInt().coerceIn(dp(440), dp(580))
        val targetWidthPx = (targetHeightPx * (9.0f / 16.0f)).roundToInt().coerceIn(dp(248), availWidthPx)
        val stageFrame = FrameLayout(activity).apply {
            background = NiraUiTokens.makeGlassCard(
                activity,
                bgColor = 0xFF060C18.toInt(),
                borderColor = themeSet.sharedTokens.borderStrokeArgb,
                radiusDp = 22
            )
            layoutParams = LinearLayout.LayoutParams(
                targetWidthPx,
                targetHeightPx
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            }
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val lockImgView = ImageView(activity).apply {
            setImageBitmap(renderedLockBmp)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val homeImgView = ImageView(activity).apply {
            setImageBitmap(renderedHomeBmp)
            scaleType = ImageView.ScaleType.FIT_CENTER
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        stageFrame.addView(lockImgView)
        stageFrame.addView(homeImgView)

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

        fun rebuildLockPreviewBitmap() {
            val newLock = composePreviewFrame(
                isHomeMode = false,
                clockMode = WallpaperPrefs.getLockClockMode(activity),
                clockYPct = WallpaperPrefs.getDepthClockYPct(activity)
            )
            val prev = renderedLockBmp
            renderedLockBmp = newLock
            previewBitmaps.add(newLock)
            lockImgView.setImageBitmap(newLock)
            previewBitmaps.remove(prev)
            StudioCanaryGuard.recycleBitmapsSafe(listOf(prev))
        }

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
                val clockDisplay = ThemePreviewUiBinder.formatLockClockModeDisplayLabel(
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
                    homeImgView.alpha = (va.animatedValue as? Float) ?: targetAlpha
                }
                homeAnimator = anim
                anim.start()
            }
        }
        btnLockMode.setOnClickListener { updateLockHomeChrome(targetHome = false, animate = true) }
        btnHomeMode.setOnClickListener { updateLockHomeChrome(targetHome = true, animate = true) }
        updateLockHomeChrome(targetHome = false, animate = false)

        // Lock Clock Mode Card (SMART_FIT vs DEPTH_CLOCK + height slider)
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

        val clockSliderBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val yPctLabel = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
            typeface = Typeface.MONOSPACE
        }
        val yPctSeek = SeekBar(activity).apply {
            max = 18
            progress = ((WallpaperPrefs.getDepthClockYPct(activity) * 100f).roundToInt() - 10).coerceIn(0, 18)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val pct = 10 + progress
                    yPctLabel.text = activity.getString(R.string.preview_clock_y_format, pct)
                    if (fromUser) {
                        WallpaperPrefs.setDepthClockYPct(activity, (pct / 100f).coerceIn(0.10f, 0.28f))
                        rebuildLockPreviewBitmap()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        clockSliderBox.addView(yPctLabel)
        clockSliderBox.addView(yPctSeek)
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
                val clockDisplay = ThemePreviewUiBinder.formatLockClockModeDisplayLabel(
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
            rebuildLockPreviewBitmap()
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

        // Bottom 2-Button Action Bar: Live Preview + Apply Now (opens 03 Apply Hub)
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
            text = activity.getString(R.string.preview_btn_apply_now)
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(
                activity,
                themeSet.sharedTokens.primaryArgb,
                themeSet.sharedTokens.primaryArgb,
                14
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.35f)
            setOnClickListener {
                dialog.dismiss()
                ApplyHubUiBinder.showApplyHubDialog(
                    activity = activity,
                    themeSet = themeSet,
                    onApplyWallpaperClick = onApplyThemeClick,
                    onSyncSmartDock = {
                        SmartDockStateManager.broadcastSync(activity)
                        MusicControlBridge.bindAllCyberDeckMusicControls(activity)
                    }
                )
            }
        })
        root.addView(bottomBar)

        dialog.setContentView(root)
        dialog.setOnDismissListener { recycleAll() }
        dialog.show()
    }
}
// EOF_VERIFIED: CustomStudioPreviewUiBinder.kt
