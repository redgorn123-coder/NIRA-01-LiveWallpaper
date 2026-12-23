package com.nira.livewallpaper

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/**
 * 4-Tab Categorized Customize Drawer & Diagnostics Accordion UI Binder (V3.4.4 / VC 20).
 * - Organizes Customize Sheet into 4 crisp Cyber Glass Frost tabs (no endless single scroll):
 *     Tab 0: ภาพ & ตัวละคร (Render/Video/Hybrid GL, Skins, Aura, Style Presets, 3D Lab)
 *     Tab 1: อากาศ & เวลา  (Depth-Effect Clock Layer 1.5, Weather FX Live/Sim, Auto Night AMOLED, QS Tile)
 *     Tab 2: หน้าจอล็อก    (Lock vs Home Dual-Scene, Static Lock Companion, Live Battery Simulator)
 *     Tab 3: ระบบ & พลังงาน (LTPO Adaptive FPS, Gyroscope, Home Offset Parallax, Stage Dimmer)
 * - Provides collapsible Diagnostics & Opt-In Issue Reporter Accordion for Tab 3 (Vault & Settings).
 * - Strictly honors Cold-Start safety via `isBinding` & `NiraUiTokens.setSwitchCheckedSilently()`.
 */
object CustomizeSheetUiBinder {

    class UiHandles(
        private val refreshAction: () -> Unit,
        private val selectTabAction: (Int) -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }

        fun selectTab(tabIndex: Int) {
            selectTabAction(tabIndex)
        }
    }

    fun attach4TabCustomizeWorkspace(
        activity: Activity,
        tabBarHost: LinearLayout,
        scrollBody: LinearLayout,
        visualTabCards: List<View>,
        weatherTimeTabCards: List<View>,
        lockTabCards: List<View>,
        powerSystemTabCards: List<View>,
        onDepthClockChanged: (immediateReload: Boolean) -> Unit
    ): UiHandles {
        var isBinding = true
        var activeSubTab = 0
        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        // 1. Build Fixed 4-Tab Segmented Bar above ScrollView
        val tabBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        val tabLabels = listOf(
            activity.getString(R.string.customize_tab_visual),
            activity.getString(R.string.customize_tab_weather),
            activity.getString(R.string.customize_tab_lock),
            activity.getString(R.string.customize_tab_power)
        )
        val tabButtons = ArrayList<Button>(4)

        // 2. Build 4 Category Containers inside ScrollView
        val tabContainers = ArrayList<LinearLayout>(4)
        for (i in 0 until 4) {
            val container = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (i == 0) View.VISIBLE else View.GONE
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            tabContainers.add(container)
            scrollBody.addView(container)
        }

        // 3. Build V3.4.4 Depth-Effect Clock (Layer 1.5) & UI Theme Card for Tab 1 (อากาศ & เวลา)
        val depthClockCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.WEATHER_CLOCK,
            title = activity.getString(R.string.customize_depth_card_title),
            accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
        )
        val depthStatusText = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFF9AC5E8.toInt())
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
        }
        depthClockCard.addView(depthStatusText)

        val clockToggleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        clockToggleRow.addView(TextView(activity).apply {
            text = activity.getString(R.string.customize_depth_switch)
            NiraUiTokens.applyLabelStyle(this, sizeSp = 11.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(NiraUiTokens.SP_8)
            }
        })
        val depthClockSwitch = Switch(activity).apply {
            isChecked = WallpaperPrefs.isDepthClockEnabled(activity)
            setOnCheckedChangeListener { _, checked: Boolean ->
                if (!isBinding && !activity.isFinishing && !activity.isDestroyed) {
                    WallpaperPrefs.setDepthClockEnabled(activity, checked)
                    onDepthClockChanged(false)
                }
            }
        }
        clockToggleRow.addView(depthClockSwitch)
        depthClockCard.addView(clockToggleRow)

        depthClockCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.customize_depth_style_label)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
        })
        val clockStyleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        depthClockCard.addView(clockStyleRow)

        val clockScaleLabel = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = 0xFFB9E5FF.toInt())
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        depthClockCard.addView(clockScaleLabel)
        val clockScaleSeekBar = SeekBar(activity).apply {
            max = 50 // maps 0..50 -> 75%..125%
            progress = ((WallpaperPrefs.getDepthClockScale(activity) - 0.75f) * 100f).toInt().coerceIn(0, 50)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val pct = 75 + progress
                    clockScaleLabel.text = activity.getString(R.string.customize_depth_scale_format, pct)
                    if (fromUser && !isBinding) {
                        WallpaperPrefs.setDepthClockScale(activity, (pct / 100f).coerceIn(0.75f, 1.25f))
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (!isBinding) onDepthClockChanged(false)
                }
            })
        }
        depthClockCard.addView(clockScaleSeekBar)

        depthClockCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.customize_design_label)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, dp(NiraUiTokens.SP_8), 0, dp(NiraUiTokens.SP_4))
        })
        val designPresetRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        depthClockCard.addView(designPresetRow)

        // Attach cards into their respective 4 tab containers
        for (v in visualTabCards) {
            (v.parent as? ViewGroup)?.removeView(v)
            tabContainers[0].addView(v)
        }
        tabContainers[1].addView(depthClockCard)
        for (v in weatherTimeTabCards) {
            (v.parent as? ViewGroup)?.removeView(v)
            tabContainers[1].addView(v)
        }
        for (v in lockTabCards) {
            (v.parent as? ViewGroup)?.removeView(v)
            tabContainers[2].addView(v)
        }
        for (v in powerSystemTabCards) {
            (v.parent as? ViewGroup)?.removeView(v)
            tabContainers[3].addView(v)
        }

        fun updateTabStyles() {
            for (idx in tabButtons.indices) {
                val active = idx == activeSubTab
                val btn = tabButtons[idx]
                btn.setTextColor(if (active) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                btn.typeface = Typeface.create(Typeface.SANS_SERIF, if (active) Typeface.BOLD else Typeface.NORMAL)
                btn.background = NiraUiTokens.makePill(
                    activity,
                    if (active) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF0E1D33.toInt(),
                    if (active) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                    10
                )
                tabContainers[idx].visibility = if (active) View.VISIBLE else View.GONE
            }
        }

        for (i in tabLabels.indices) {
            val btn = Button(activity).apply {
                text = tabLabels[i]
                isAllCaps = false
                textSize = 10f
                isSingleLine = true
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                    if (i > 0) marginStart = dp(4)
                }
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    activeSubTab = i
                    updateTabStyles()
                }
            }
            tabButtons.add(btn)
            tabBar.addView(btn)
        }
        tabBarHost.addView(tabBar)
        updateTabStyles()

        val refreshFn: () -> Unit = {
            if (!activity.isFinishing && !activity.isDestroyed) {
                isBinding = true
                try {
                    val clkOn = WallpaperPrefs.isDepthClockEnabled(activity)
                    val clkStyle = WallpaperPrefs.getDepthClockStyle(activity)
                    val clkScalePct = (WallpaperPrefs.getDepthClockScale(activity) * 100f).toInt().coerceIn(75, 125)
                    val designPreset = WallpaperPrefs.getUiDesignPreset(activity)

                    NiraUiTokens.setSwitchCheckedSilently(depthClockSwitch, clkOn) { flag: Boolean -> isBinding = flag }
                    clockScaleLabel.text = activity.getString(R.string.customize_depth_scale_format, clkScalePct)
                    val seekTarget = (clkScalePct - 75).coerceIn(0, 50)
                    if (clockScaleSeekBar.progress != seekTarget) clockScaleSeekBar.progress = seekTarget
                    depthStatusText.text = "DepthClock=${if (clkOn) "ON($clkStyle/${clkScalePct}%)" else "OFF"} | Theme=${NiraUiTokens.getDesignDiagTag(activity)}"

                    clockStyleRow.removeAllViews()
                    val styleSpecs = listOf(
                        DepthClockRenderer.STYLE_FROST_GLASS to "Frost Glass",
                        DepthClockRenderer.STYLE_CYBER_OUTLINE to "Cyber Outline",
                        DepthClockRenderer.STYLE_MINIMAL_MONO to "Minimal Mono"
                    )
                    for ((key, lbl) in styleSpecs) {
                        val sel = key == clkStyle
                        clockStyleRow.addView(Button(activity).apply {
                            text = lbl
                            isAllCaps = false
                            textSize = 10f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                            background = NiraUiTokens.makePill(
                                activity,
                                if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                                if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setDepthClockStyle(activity, key)
                                WallpaperPrefs.setDepthClockEnabled(activity, true)
                                onDepthClockChanged(false)
                            }
                        })
                    }

                    designPresetRow.removeAllViews()
                    val designSpecs = listOf(
                        NiraUiTokens.DESIGN_PRESET_CYBER_GLASS_FROST to "Cyber Glass Frost (Auto)",
                        NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED to "Obsidian AMOLED"
                    )
                    for ((key, lbl) in designSpecs) {
                        val sel = key == designPreset
                        designPresetRow.addView(Button(activity).apply {
                            text = lbl
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                            background = NiraUiTokens.makePill(
                                activity,
                                if (sel) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                                if (sel) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setUiDesignPreset(activity, key)
                                onDepthClockChanged(false)
                            }
                        })
                    }
                    updateTabStyles()
                } finally {
                    isBinding = false
                }
            }
        }

        isBinding = false
        return UiHandles(refreshFn, { idx: Int ->
            activeSubTab = idx.coerceIn(0, 3)
            updateTabStyles()
        })
    }

    /**
     * Wraps Advanced Legal/Opt-In Issue Reporter + Diagnostics inside a sleek Cyber Glass Frost Accordion
     * (collapsed by default in Tab 3 Vault & Settings; 1-tap expand anytime).
     */
    fun attachDiagnosticsAccordion(
        activity: Activity,
        parent: LinearLayout,
        childCards: List<View>
    ): LinearLayout {
        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)
        var expanded = false

        val accordionCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = NiraUiTokens.makeGlassCard(
                context = activity,
                bgColor = NiraUiTokens.surfaceCardColor(activity),
                borderColor = NiraUiTokens.borderTintWithAlpha(NiraUiTokens.COLOR_ACCENT_CYAN, 72),
                radiusDp = NiraUiTokens.RADIUS_CARD
            )
            setPadding(dp(NiraUiTokens.SP_12), dp(NiraUiTokens.SP_12), dp(NiraUiTokens.SP_12), dp(NiraUiTokens.SP_12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_12) }
        }

        val chevronView = NiraGlyphView(activity, NiraGlyphView.GlyphType.CHEVRON_DOWN, NiraUiTokens.COLOR_ACCENT_CYAN).apply {
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        }
        val subtitleBadge = TextView(activity).apply {
            text = activity.getString(R.string.customize_diag_collapsed)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f)
        }

        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(NiraUiTokens.TOUCH_MIN_DP)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        headerRow.addView(NiraGlyphView(activity, NiraGlyphView.GlyphType.VAULT_SHIELD, NiraUiTokens.COLOR_ACCENT_ROYAL).apply {
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(NiraUiTokens.SP_8) }
        })
        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(NiraUiTokens.SP_8)
            }
        }
        titleCol.addView(TextView(activity).apply {
            text = activity.getString(R.string.customize_diag_header)
            NiraUiTokens.applyTitleStyle(this, sizeSp = 12.5f)
        })
        titleCol.addView(subtitleBadge)
        headerRow.addView(titleCol)
        headerRow.addView(chevronView)

        val contentBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(NiraUiTokens.SP_8), 0, 0)
        }
        for (c in childCards) {
            (c.parent as? ViewGroup)?.removeView(c)
            contentBox.addView(c)
        }

        headerRow.setOnClickListener {
            expanded = !expanded
            contentBox.visibility = if (expanded) View.VISIBLE else View.GONE
            chevronView.setGlyphType(if (expanded) NiraGlyphView.GlyphType.CHEVRON_UP else NiraGlyphView.GlyphType.CHEVRON_DOWN)
            subtitleBadge.text = if (expanded) {
                activity.getString(R.string.customize_diag_expanded)
            } else {
                activity.getString(R.string.customize_diag_collapsed)
            }
        }

        accordionCard.addView(headerRow)
        accordionCard.addView(contentBox)
        parent.addView(accordionCard)
        return accordionCard
    }
}
// EOF_VERIFIED: CustomizeSheetUiBinder.kt
