package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Cyber Glass Frost Smart Dock Widgets Tab UI Binder with Live Bitmap Previews (V3.4.4 / VC 20).
 * - Renders real-time previews of all 3 Smart Dock forms (4x1 Halo Capsule, 2x2 Orbit Ring,
 *   4x2 Cyber Command Deck) using SmartDockBitmapRenderer before 1-Tap Pinning.
 * - Controls: Glass Transparency Mode (AMOLED Solid / Frost 65% / Clear 30%),
 *   Border & Accent Mode (Theme / Battery / Weather), Favorite Apps Picker (max 6),
 *   1-Tap NIRA AI PWA Bridge, Safe Padding notice (4x6 & 5x6 grids), and V3.4.5 Icon Pack Port card.
 * - Cleanly recycles previous preview Bitmaps on refresh/destroy to prevent memory leaks.
 */
object WidgetConfigUiBinder {

    class UiHandles(
        private val refreshAction: (batteryPct: Int, charging: Boolean, entitlements: UserEntitlements) -> Unit,
        private val releaseAction: () -> Unit
    ) {
        fun refresh(batteryPct: Int, charging: Boolean, entitlements: UserEntitlements) {
            refreshAction(batteryPct, charging, entitlements)
        }

        fun release() {
            releaseAction()
        }
    }

    fun attachWidgetsTab(
        activity: Activity,
        parent: LinearLayout,
        onOpenFavoritesPicker: () -> Unit,
        onSyncWidgets: () -> Unit
    ): UiHandles {
        var isBinding = true
        val previewBitmaps = ArrayList<Bitmap>(3)

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recyclePreviewBitmaps() {
            for (bmp in previewBitmaps) {
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Throwable) {
                }
            }
            previewBitmaps.clear()
        }

        // V3.4.5 Tab 2 Dual Sub-Mode Switcher (Smart Dock 3 Forms | Vector Home Icons)
        var activeSubMode = 0
        val subModeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_12) }
        }
        val btnSubWidgets = Button(activity).apply {
            text = activity.getString(R.string.widget_cfg_tab_dock)
            isAllCaps = false
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(NiraUiTokens.SP_8) }
        }
        val btnSubIcons = Button(activity).apply {
            text = activity.getString(R.string.widget_cfg_tab_icons)
            isAllCaps = false
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
        }
        subModeRow.addView(btnSubWidgets)
        subModeRow.addView(btnSubIcons)
        parent.addView(subModeRow)

        val widgetsSectionHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val iconsSectionHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        parent.addView(widgetsSectionHost)
        parent.addView(iconsSectionHost)

        fun updateSubModeChrome() {
            val isWidgets = activeSubMode == 0
            widgetsSectionHost.visibility = if (isWidgets) android.view.View.VISIBLE else android.view.View.GONE
            iconsSectionHost.visibility = if (isWidgets) android.view.View.GONE else android.view.View.VISIBLE

            btnSubWidgets.setTextColor(if (isWidgets) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSubWidgets.typeface = Typeface.create(Typeface.SANS_SERIF, if (isWidgets) Typeface.BOLD else Typeface.NORMAL)
            btnSubWidgets.background = NiraUiTokens.makePill(
                activity,
                if (isWidgets) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                if (isWidgets) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                12
            )

            btnSubIcons.setTextColor(if (!isWidgets) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSubIcons.typeface = Typeface.create(Typeface.SANS_SERIF, if (!isWidgets) Typeface.BOLD else Typeface.NORMAL)
            btnSubIcons.background = NiraUiTokens.makePill(
                activity,
                if (!isWidgets) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                if (!isWidgets) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                12
            )
        }
        btnSubWidgets.setOnClickListener {
            activeSubMode = 0
            updateSubModeChrome()
        }
        btnSubIcons.setOnClickListener {
            activeSubMode = 1
            updateSubModeChrome()
        }
        updateSubModeChrome()

        // Section Header (inside Widgets sub-section)
        widgetsSectionHost.addView(
            NiraUiTokens.makeSectionHeader(
                context = activity,
                glyph = NiraGlyphView.GlyphType.WIDGET_GRID,
                title = activity.getString(R.string.widget_cfg_header_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
            )
        )
        widgetsSectionHost.addView(TextView(activity).apply {
            text = activity.getString(R.string.widget_cfg_header_desc)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_12))
        })

        // Control Card: Glass Mode + Accent Mode + Favorites + PWA Bridge
        val cfgCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
            title = activity.getString(R.string.widget_cfg_style_title),
            accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
        )

        cfgCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.widget_cfg_label_glass)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
        })
        val glassModeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        cfgCard.addView(glassModeRow)

        cfgCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.widget_cfg_label_accent)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
        })
        val accentModeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        cfgCard.addView(accentModeRow)

        val favoritesSummaryText = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = 0xFF9AC5E8.toInt())
            setPadding(0, dp(NiraUiTokens.SP_4), 0, dp(NiraUiTokens.SP_8))
        }
        cfgCard.addView(favoritesSummaryText)

        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        actionRow.addView(Button(activity).apply {
            text = activity.getString(R.string.widget_cfg_btn_favorites)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(activity, NiraUiTokens.COLOR_ACCENT_CYAN, NiraUiTokens.COLOR_ACCENT_CYAN, NiraUiTokens.RADIUS_BTN)
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1.4f).apply { marginEnd = dp(NiraUiTokens.SP_8) }
            setOnClickListener { onOpenFavoritesPicker() }
        })
        actionRow.addView(Button(activity).apply {
            text = activity.getString(R.string.widget_cfg_btn_sync)
            isAllCaps = false
            textSize = 11.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF10243E.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, NiraUiTokens.RADIUS_BTN)
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 0.9f)
            setOnClickListener {
                onSyncWidgets()
                Toast.makeText(activity, activity.getString(R.string.widget_cfg_toast_synced), Toast.LENGTH_SHORT).show()
            }
        })
        cfgCard.addView(actionRow)

        val pwaRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        pwaRow.addView(TextView(activity).apply {
            text = activity.getString(R.string.widget_cfg_switch_pwa)
            NiraUiTokens.applyLabelStyle(this, sizeSp = 11.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(NiraUiTokens.SP_8)
            }
        })
        val pwaSwitch = Switch(activity).apply {
            isChecked = WallpaperPrefs.isDockPwaBridgeEnabled(activity)
            setOnCheckedChangeListener { _, checked: Boolean ->
                if (!isBinding && !activity.isFinishing && !activity.isDestroyed) {
                    WallpaperPrefs.setDockPwaBridgeEnabled(activity, checked)
                    onSyncWidgets()
                }
            }
        }
        pwaRow.addView(pwaSwitch)
        cfgCard.addView(pwaRow)
        widgetsSectionHost.addView(cfgCard)

        // Live Preview Cards Container for all 3 Smart Dock Forms
        val cardsContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        widgetsSectionHost.addView(cardsContainer)

        // V3.4.5 Live Home Icon Pack Studio plugged into Tab 2 Port
        val iconPackHandles = IconPackUiBinder.attachIconStudioSection(
            activity = activity,
            parent = iconsSectionHost,
            onIconStyleChanged = { onSyncWidgets() }
        )

        val refreshFn: (Int, Boolean, UserEntitlements) -> Unit = { batPct: Int, charging: Boolean, entitlements: UserEntitlements ->
            if (!activity.isFinishing && !activity.isDestroyed) {
                isBinding = true
                try {
                    val curGlass = WallpaperPrefs.getWidgetGlassMode(activity)
                    val curAccentMode = WallpaperPrefs.getWidgetAccentMode(activity)
                    val opacity = WallpaperPrefs.getDockOpacity(activity)
                    val pwaOn = WallpaperPrefs.isDockPwaBridgeEnabled(activity)
                    if (pwaSwitch.isChecked != pwaOn) pwaSwitch.isChecked = pwaOn

                    val favPkgs = SmartDockStateManager.resolveFavoritePackages(activity, 6)
                    val favSummary = favPkgs.take(4).joinToString(", ") { pkg: String -> pkg.substringAfterLast('.') } +
                        if (favPkgs.size > 4) " +${favPkgs.size - 4}" else ""
                    favoritesSummaryText.text = activity.getString(R.string.widget_cfg_fav_summary, favPkgs.size, favSummary)

                    // Glass Mode 3-Option Selector
                    glassModeRow.removeAllViews()
                    val glassSpecs = listOf(
                        WallpaperPrefs.WIDGET_GLASS_AMOLED to activity.getString(R.string.widget_glass_amoled),
                        WallpaperPrefs.WIDGET_GLASS_FROST_65 to activity.getString(R.string.widget_glass_frost65),
                        WallpaperPrefs.WIDGET_GLASS_CLEAR_30 to activity.getString(R.string.widget_glass_clear30)
                    )
                    for ((key, label) in glassSpecs) {
                        val sel = key == curGlass
                        glassModeRow.addView(Button(activity).apply {
                            text = label
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                            background = NiraUiTokens.makePill(
                                activity,
                                if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                                if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                                10
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setWidgetGlassMode(activity, key)
                                onSyncWidgets()
                            }
                        })
                    }

                    // Accent Mode 3-Option Selector
                    accentModeRow.removeAllViews()
                    val accentSpecs = listOf(
                        WallpaperPrefs.COLOR_DRIVE_THEME to activity.getString(R.string.widget_accent_theme),
                        WallpaperPrefs.COLOR_DRIVE_BATTERY to activity.getString(R.string.widget_accent_battery),
                        WallpaperPrefs.COLOR_DRIVE_WEATHER to activity.getString(R.string.widget_accent_weather)
                    )
                    for ((key, label) in accentSpecs) {
                        val sel = key == curAccentMode
                        accentModeRow.addView(Button(activity).apply {
                            text = label
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                            background = NiraUiTokens.makePill(
                                activity,
                                if (sel) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                                if (sel) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                                10
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setWidgetAccentMode(activity, key)
                                onSyncWidgets()
                            }
                        })
                    }

                    // Rebuild 3 Live Preview Cards
                    recyclePreviewBitmaps()
                    cardsContainer.removeAllViews()

                    val (accentArgb, secondaryArgb) = SmartDockStateManager.resolveWidgetColors(activity, batPct, charging)
                    val effGlass = SmartDockStateManager.resolveWidgetGlassModeEffective(activity)
                    val weatherSnap = WeatherStateStore.getCachedSnapshot(activity)
                    val city = GlobalCityRegistry.findByCode(weatherSnap.provinceCode)
                    val tempStr = TemperatureUnitHelper.formatCompactTemp(activity, weatherSnap.tempC)
                    val weatherBadge = SmartDockStateManager.formatCompactWeatherBadge(activity)
                    val statusChip = SmartDockStateManager.formatWidgetStatusChip(activity, charging)

                    data class WidgetPreviewSpec(
                        val formId: String,
                        val title: String,
                        val desc: String,
                        val providerCls: Class<*>,
                        val tierTag: String,
                        val previewHeightDp: Int,
                        val bitmap: Bitmap
                    )

                    val bmpHalo = SmartDockBitmapRenderer.renderHaloCapsuleBackground(
                        accentArgb, secondaryArgb, batPct, charging, opacity, effGlass, weatherBadge
                    )
                    val bmpOrbit = SmartDockBitmapRenderer.renderOrbitRingBackground(
                        accentArgb, secondaryArgb, batPct, charging, opacity, effGlass, weatherSnap.condition, statusChip
                    )
                    val bmpDeck = SmartDockBitmapRenderer.renderCyberDeckBackground(
                        accentArgb, secondaryArgb, batPct, charging, opacity, effGlass,
                        "${city.nameEn.take(9)} $tempStr PM${weatherSnap.pm25Ugm3.toInt()}"
                    )
                    previewBitmaps.add(bmpHalo)
                    previewBitmaps.add(bmpOrbit)
                    previewBitmaps.add(bmpDeck)

                    val specs = listOf(
                        WidgetPreviewSpec(
                            SmartDockStateManager.DOCK_HALO_CAPSULE,
                            "Halo Capsule Dock (4×1)",
                            activity.getString(R.string.widget_spec_halo_desc),
                            HaloCapsuleDockProvider::class.java,
                            "FREE CORE",
                            68,
                            bmpHalo
                        ),
                        WidgetPreviewSpec(
                            SmartDockStateManager.DOCK_ORBIT_RING,
                            "Orbit Ring Pod (2×2)",
                            activity.getString(R.string.widget_spec_orbit_desc),
                            OrbitRingPodProvider::class.java,
                            if (ThemeCatalog.INTERNAL_TESTING_PREVIEW_UNLOCK) "NIRA PASS • PREVIEW" else "NIRA PASS",
                            132,
                            bmpOrbit
                        ),
                        WidgetPreviewSpec(
                            SmartDockStateManager.DOCK_CYBER_DECK,
                            "Cyber Command Deck (4×2)",
                            activity.getString(R.string.widget_spec_deck_desc),
                            CyberCommandDeckProvider::class.java,
                            if (ThemeCatalog.INTERNAL_TESTING_PREVIEW_UNLOCK) "NIRA PASS • PREVIEW" else "NIRA PASS",
                            118,
                            bmpDeck
                        )
                    )

                    for (spec in specs) {
                        val unlocked = ThemeCatalog.isDockFormUnlocked(spec.formId, entitlements)
                        val card = NiraUiTokens.makeFrostCardContainer(
                            context = activity,
                            glyph = NiraGlyphView.GlyphType.WIDGET_GRID,
                            title = "${spec.title} [${spec.tierTag}]",
                            accentArgb = accentArgb
                        )
                        card.addView(TextView(activity).apply {
                            text = spec.desc
                            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
                            setPadding(0, 0, 0, dp(NiraUiTokens.SP_8))
                        })
                        card.addView(ImageView(activity).apply {
                            setImageBitmap(spec.bitmap)
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            contentDescription = spec.title
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                dp(spec.previewHeightDp)
                            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
                        })
                        card.addView(Button(activity).apply {
                            text = if (unlocked) activity.getString(R.string.widget_cfg_btn_pin) else activity.getString(R.string.widget_cfg_btn_unlock)
                            isAllCaps = false
                            textSize = 12f
                            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
                            background = NiraUiTokens.makePill(
                                activity,
                                if (unlocked) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_ACCENT_ROYAL,
                                accentArgb,
                                NiraUiTokens.RADIUS_BTN
                            )
                            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
                            setOnClickListener {
                                if (!unlocked) {
                                    Toast.makeText(activity, activity.getString(R.string.widget_cfg_toast_unlock), Toast.LENGTH_SHORT).show()
                                    return@setOnClickListener
                                }
                                val pinned = SmartDockStateManager.requestPinWidget(activity, spec.providerCls)
                                if (pinned) {
                                    Toast.makeText(activity, activity.getString(R.string.widget_cfg_toast_pinned, spec.title), Toast.LENGTH_SHORT).show()
                                } else {
                                    AlertDialog.Builder(activity)
                                        .setTitle(activity.getString(R.string.widget_cfg_manual_title, spec.title))
                                        .setMessage(activity.getString(R.string.widget_cfg_manual_msg, spec.title))
                                        .setPositiveButton(activity.getString(R.string.common_got_it), null)
                                        .show()
                                }
                            }
                        })
                        cardsContainer.addView(card)
                    }
                    iconPackHandles.refresh(batPct, charging)
                } finally {
                    isBinding = false
                }
            }
        }

        isBinding = false
        return UiHandles(refreshFn, {
            recyclePreviewBitmaps()
            iconPackHandles.release()
        })
    }
}
// EOF_VERIFIED: WidgetConfigUiBinder.kt
