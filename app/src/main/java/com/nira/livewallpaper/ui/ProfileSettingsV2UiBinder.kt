package com.nira.livewallpaper.ui

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.nira.livewallpaper.CustomStudioThemeStore
import com.nira.livewallpaper.GlobalCityRegistry
import com.nira.livewallpaper.IconPackVectorRenderer
import com.nira.livewallpaper.LocalePrefHelper
import com.nira.livewallpaper.NiraUiTokens
import com.nira.livewallpaper.OutlineWhiteIconSet
import com.nira.livewallpaper.R
import com.nira.livewallpaper.SmartCacheCleaner
import com.nira.livewallpaper.SmartDockStateManager
import com.nira.livewallpaper.TemperatureUnitHelper
import com.nira.livewallpaper.WallpaperPrefs
import com.nira.livewallpaper.companion.rig.CompanionVaultRepository
import com.nira.livewallpaper.ranking.LocalRankTracker
import com.nira.livewallpaper.settings.OemDeviceSetupHelper

/**
 * Pure Additive V2 UI Binder for Store Sub-Tabs (Wallpaper / Icon Pack 4 Generic Styles),
 * Custom Vault Filtered Sub-Tabs (All / Custom Photos / Videos), and System Settings Grouped Cards
 * (Queue 7A • V3.6.3 / VC 34).
 *
 * - Keeps `MainActivity.kt` lean and modular with zero edits to locked modules.
 * - Strictly 100% R.string.* (0 hardcoded Thai, Custom-only terminology) and Kotlin 2.2.10 K2 lint safe.
 */
object ProfileSettingsV2UiBinder {

    data class GenericIconStyleSpec(
        val id: String,
        val titleResId: Int,
        val descResId: Int,
        val iconPackStyle: String,
        val accentMode: String,
        val accentSwatchArgb: Int
    )

    val GENERIC_VECTOR_ICON_STYLES: List<GenericIconStyleSpec> = listOf(
        GenericIconStyleSpec(
            id = "cyber_glass_frost",
            titleResId = R.string.q7_icon_style_cyber_glass,
            descResId = R.string.q7_icon_style_cyber_glass_desc,
            iconPackStyle = IconPackVectorRenderer.STYLE_CYBER_GLASS,
            accentMode = IconPackVectorRenderer.ACCENT_THEME,
            accentSwatchArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN
        ),
        GenericIconStyleSpec(
            id = "obsidian_neon",
            titleResId = R.string.q7_icon_style_obsidian_neon,
            descResId = R.string.q7_icon_style_obsidian_neon_desc,
            iconPackStyle = IconPackVectorRenderer.STYLE_OBSIDIAN_NEON,
            accentMode = IconPackVectorRenderer.ACCENT_THEME,
            accentSwatchArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD
        ),
        GenericIconStyleSpec(
            id = OutlineWhiteIconSet.GLYPH_STYLE_OUTLINE_WHITE,
            titleResId = R.string.q7_icon_style_outline_white,
            descResId = R.string.q7_icon_style_outline_white_desc,
            iconPackStyle = IconPackVectorRenderer.STYLE_OBSIDIAN_NEON,
            accentMode = IconPackVectorRenderer.ACCENT_THEME,
            accentSwatchArgb = DesignSystemV2Tokens.COLOR_TEXT_PRIMARY
        ),
        GenericIconStyleSpec(
            id = "adaptive_monochrome",
            titleResId = R.string.q7_icon_style_monochrome,
            descResId = R.string.q7_icon_style_monochrome_desc,
            iconPackStyle = IconPackVectorRenderer.STYLE_CYBER_GLASS,
            accentMode = IconPackVectorRenderer.ACCENT_ROYAL_GOLD,
            accentSwatchArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD
        )
    )

    class RefreshHandles(
        val rootView: View,
        private val refreshAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }
    }

    /**
     * Store -> Sub-tab 1: Live Wallpaper Engines (2.5D Interactive / Obsidian Shader / Local Video SAF).
     */
    fun attachStoreWallpaperSubTab(
        activity: Activity,
        parent: LinearLayout,
        onPreviewMode: (carouselIndex: Int) -> Unit,
        onPickLocalVideo: () -> Unit
    ): View {
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.addView(
            DesignSystemV2Tokens.createPageHeader(
                context = activity,
                title = activity.getString(R.string.q7_store_wp_title),
                subtitle = activity.getString(R.string.q7_store_wp_subtitle)
            )
        )

        val entries = listOf(
            Triple(R.string.q7_store_wp_25d_title, R.string.q7_store_wp_25d_desc, 0),
            Triple(R.string.q7_store_wp_shader_title, R.string.q7_store_wp_shader_desc, 1),
            Triple(R.string.q7_store_wp_video_title, R.string.q7_store_wp_video_desc, 2)
        )
        for ((titleRes, descRes, carouselIdx) in entries) {
            val card = DesignSystemV2Tokens.createInsetGroupedCard(
                context = activity,
                title = activity.getString(titleRes),
                subtitle = activity.getString(descRes),
                elevated = (carouselIdx == 0)
            )
            val btnRow = LinearLayout(activity)
            btnRow.orientation = LinearLayout.HORIZONTAL

            val previewBtn = Button(activity)
            previewBtn.text = activity.getString(R.string.q7_store_wp_btn_preview)
            previewBtn.isAllCaps = false
            previewBtn.textSize = 11.5f
            previewBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            previewBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
            previewBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                context = activity,
                fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                radiusDp = 12,
                strokeDp = 1
            )
            val previewLp = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1f)
            if (carouselIdx == 2) {
                previewLp.marginEnd = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
            }
            previewBtn.layoutParams = previewLp
            previewBtn.setOnClickListener { onPreviewMode(carouselIdx) }
            btnRow.addView(previewBtn)

            if (carouselIdx == 2) {
                val pickBtn = Button(activity)
                pickBtn.text = activity.getString(R.string.q7_store_wp_btn_pick_video)
                pickBtn.isAllCaps = false
                pickBtn.textSize = 11.5f
                pickBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                pickBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
                pickBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                    context = activity,
                    fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                    borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
                    radiusDp = 12,
                    strokeDp = 1
                )
                pickBtn.layoutParams = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1f)
                pickBtn.setOnClickListener { onPickLocalVideo() }
                btnRow.addView(pickBtn)
            }

            card.addView(btnRow)
            root.addView(card)
        }

        parent.addView(root)
        return root
    }

    /**
     * Store -> Sub-tab 2: Icon Pack (4 Generic Procedural Vector Styles — 0 Trademarks).
     */
    fun attachStoreIconsSubTab(
        activity: Activity,
        parent: LinearLayout,
        onIconStyleApplied: () -> Unit,
        onOpenPinShortcuts: () -> Unit
    ): RefreshHandles {
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.addView(
            DesignSystemV2Tokens.createPageHeader(
                context = activity,
                title = activity.getString(R.string.q7_store_icons_title),
                subtitle = activity.getString(R.string.q7_store_icons_subtitle)
            )
        )
        val cardsHost = LinearLayout(activity)
        cardsHost.orientation = LinearLayout.VERTICAL
        root.addView(cardsHost)

        val openPinsBtn = Button(activity)
        openPinsBtn.text = activity.getString(R.string.q7_icon_open_pins)
        openPinsBtn.isAllCaps = false
        openPinsBtn.textSize = 12f
        openPinsBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        openPinsBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        openPinsBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            radiusDp = 14,
            strokeDp = 1
        )
        openPinsBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 42)
        )
        openPinsBtn.setOnClickListener { onOpenPinShortcuts() }
        root.addView(openPinsBtn)

        val rebuildAction: () -> Unit = {
            if (!activity.isFinishing && !activity.isDestroyed) {
                cardsHost.removeAllViews()
                val curStyle = WallpaperPrefs.getIconPackStyle(activity)
                val curAccent = WallpaperPrefs.getIconPackAccentMode(activity)
                for (spec in GENERIC_VECTOR_ICON_STYLES) {
                    val isSelected = (spec.iconPackStyle == curStyle && spec.accentMode == curAccent)
                    val card = DesignSystemV2Tokens.createInsetGroupedCard(
                        context = activity,
                        title = activity.getString(spec.titleResId),
                        subtitle = activity.getString(spec.descResId),
                        elevated = isSelected
                    )
                    val applyBtn = Button(activity)
                    applyBtn.text = activity.getString(
                        if (isSelected) R.string.q7_icon_btn_active else R.string.q7_icon_btn_apply
                    )
                    applyBtn.isAllCaps = false
                    applyBtn.textSize = 11.5f
                    applyBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    applyBtn.setTextColor(
                        if (isSelected) DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT else DesignSystemV2Tokens.COLOR_TEXT_PRIMARY
                    )
                    applyBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                        context = activity,
                        fillArgb = if (isSelected) spec.accentSwatchArgb else DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                        borderArgb = spec.accentSwatchArgb,
                        radiusDp = 12,
                        strokeDp = 1
                    )
                    applyBtn.layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        DesignSystemV2Tokens.dp(activity, 36)
                    )
                    applyBtn.setOnClickListener {
                        WallpaperPrefs.setIconPackStyle(activity, spec.iconPackStyle)
                        WallpaperPrefs.setIconPackAccentMode(activity, spec.accentMode)
                        SmartDockStateManager.broadcastSync(activity.applicationContext)
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.q7_icon_style_applied_toast, activity.getString(spec.titleResId)),
                            Toast.LENGTH_SHORT
                        ).show()
                        onIconStyleApplied()
                    }
                    card.addView(applyBtn)
                    cardsHost.addView(card)
                }
            }
        }
        rebuildAction()
        parent.addView(root)
        return RefreshHandles(root, rebuildAction)
    }

    /**
     * Library -> Sub-tabs: All Summary / Custom Photos / Videos (Local SAF + Custom Studio Video).
     */
    fun attachCustomMediaListSection(
        activity: Activity,
        parent: LinearLayout,
        filterVideoOnly: Boolean,
        includeSummaryBanner: Boolean,
        onOpenStudioHub: () -> Unit,
        onPickLocalVideo: () -> Unit,
        onPreviewCustomPack: (CustomStudioThemeStore.CustomStudioPackRecord) -> Unit
    ): RefreshHandles {
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL

        val summaryTv = TextView(activity)
        summaryTv.setTextColor(DesignSystemV2Tokens.COLOR_ACCENT_CYAN)
        summaryTv.textSize = 11.5f
        summaryTv.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        summaryTv.setPadding(0, 0, 0, DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP))
        if (includeSummaryBanner) {
            root.addView(summaryTv)
        }

        val listHost = LinearLayout(activity)
        listHost.orientation = LinearLayout.VERTICAL
        root.addView(listHost)

        val rebuildAction: () -> Unit = {
            if (!activity.isFinishing && !activity.isDestroyed) {
                val allPacks = CustomStudioThemeStore.listCustomPacks(activity)
                val compCount = CompanionVaultRepository.listCompanions(activity).size
                val hasLocalVideo = WallpaperPrefs.getLocalVideoPath(activity).isNotBlank()
                if (includeSummaryBanner) {
                    val videoStatus = activity.getString(
                        if (hasLocalVideo) R.string.q7_lib_all_video_ready else R.string.q7_lib_all_video_none
                    )
                    summaryTv.text = activity.getString(
                        R.string.q7_lib_all_summary_format,
                        allPacks.size,
                        compCount,
                        videoStatus
                    )
                }

                listHost.removeAllViews()
                if (filterVideoOnly || includeSummaryBanner) {
                    val localVidCard = DesignSystemV2Tokens.createInsetGroupedCard(
                        context = activity,
                        title = activity.getString(R.string.q7_lib_local_video_card_title),
                        subtitle = activity.getString(
                            if (hasLocalVideo) R.string.q7_lib_local_video_ready_desc else R.string.q7_lib_local_video_none_desc
                        ),
                        elevated = hasLocalVideo
                    )
                    val pickBtn = Button(activity)
                    pickBtn.text = activity.getString(R.string.q7_store_wp_btn_pick_video)
                    pickBtn.isAllCaps = false
                    pickBtn.textSize = 11.5f
                    pickBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    pickBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
                    pickBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                        context = activity,
                        fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
                        borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
                        radiusDp = 12,
                        strokeDp = 1
                    )
                    pickBtn.layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        DesignSystemV2Tokens.dp(activity, 36)
                    )
                    pickBtn.setOnClickListener { onPickLocalVideo() }
                    localVidCard.addView(pickBtn)
                    listHost.addView(localVidCard)
                }

                val filtered = if (includeSummaryBanner) {
                    allPacks
                } else if (filterVideoOnly) {
                    allPacks.filter { rec: CustomStudioThemeStore.CustomStudioPackRecord -> rec.hasVideoBackground }
                } else {
                    allPacks.filter { rec: CustomStudioThemeStore.CustomStudioPackRecord -> !rec.hasVideoBackground }
                }

                if (filtered.isEmpty()) {
                    val emptyCard = DesignSystemV2Tokens.createInsetGroupedCard(
                        context = activity,
                        subtitle = activity.getString(
                            if (filterVideoOnly) R.string.q7_lib_videos_empty else R.string.q7_lib_photos_empty
                        ),
                        elevated = false
                    )
                    val openBtn = Button(activity)
                    openBtn.text = activity.getString(R.string.q7_lib_btn_open_studio)
                    openBtn.isAllCaps = false
                    openBtn.textSize = 11.5f
                    openBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    openBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
                    openBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                        context = activity,
                        fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                        borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                        radiusDp = 12,
                        strokeDp = 1
                    )
                    openBtn.layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        DesignSystemV2Tokens.dp(activity, 36)
                    )
                    openBtn.setOnClickListener { onOpenStudioHub() }
                    emptyCard.addView(openBtn)
                    listHost.addView(emptyCard)
                } else {
                    val preferThai = LocalePrefHelper.isThaiEffective(activity)
                    for (rec in filtered) {
                        val card = DesignSystemV2Tokens.createInsetGroupedCard(
                            context = activity,
                            title = rec.manifest.name,
                            subtitle = rec.mixerState.summaryBadge(preferThai),
                            elevated = false
                        )
                        val prevBtn = Button(activity)
                        prevBtn.text = activity.getString(R.string.q7_lib_btn_preview_pack)
                        prevBtn.isAllCaps = false
                        prevBtn.textSize = 11.5f
                        prevBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        prevBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
                        prevBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                            context = activity,
                            fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                            radiusDp = 12,
                            strokeDp = 1
                        )
                        prevBtn.layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            DesignSystemV2Tokens.dp(activity, 36)
                        )
                        prevBtn.setOnClickListener { onPreviewCustomPack(rec) }
                        card.addView(prevBtn)
                        listHost.addView(card)
                    }
                }
            }
        }
        rebuildAction()
        parent.addView(root)
        return RefreshHandles(root, rebuildAction)
    }

    /**
     * Category 3 (Profile): Ranking Phase 0 Local-Only Progress Card + Early Supporter Badge.
     */
    fun attachProfileRankCard(
        activity: Activity,
        parent: LinearLayout
    ): RefreshHandles {
        val card = DesignSystemV2Tokens.createInsetGroupedCard(
            context = activity,
            title = activity.getString(R.string.q7b_rank_card_title),
            subtitle = activity.getString(R.string.q7b_rank_card_subtitle),
            elevated = true
        )

        val topRow = LinearLayout(activity)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        val topRowLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        topRowLp.bottomMargin = DesignSystemV2Tokens.dp(activity, 8)
        topRow.layoutParams = topRowLp

        val tierTv = TextView(activity)
        tierTv.setTextColor(DesignSystemV2Tokens.COLOR_ACCENT_CYAN)
        tierTv.textSize = 15f
        tierTv.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        tierTv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        topRow.addView(tierTv)

        val badgeTv = TextView(activity)
        badgeTv.text = activity.getString(R.string.q7b_rank_badge_early_supporter)
        badgeTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
        badgeTv.textSize = 10f
        badgeTv.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        badgeTv.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD,
            radiusDp = 10,
            strokeDp = 1
        )
        badgeTv.setPadding(
            DesignSystemV2Tokens.dp(activity, 8),
            DesignSystemV2Tokens.dp(activity, 3),
            DesignSystemV2Tokens.dp(activity, 8),
            DesignSystemV2Tokens.dp(activity, 3)
        )
        topRow.addView(badgeTv)
        card.addView(topRow)

        val statsTv = TextView(activity)
        statsTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        statsTv.textSize = 11.5f
        statsTv.setPadding(0, 0, 0, DesignSystemV2Tokens.dp(activity, 4))
        card.addView(statsTv)

        val noteTv = TextView(activity)
        noteTv.text = activity.getString(R.string.q7b_rank_storage_note)
        noteTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_SECONDARY)
        noteTv.textSize = 10.5f
        card.addView(noteTv)

        val refreshAction: () -> Unit = {
            if (!activity.isFinishing && !activity.isDestroyed) {
                val st = LocalRankTracker.readState(activity.applicationContext)
                tierTv.text = activity.getString(R.string.q7b_rank_tier_format, st.tier.code, st.score)
                statsTv.text = activity.getString(
                    R.string.q7b_rank_stats_format,
                    st.activeDaysCount,
                    st.activeStreak,
                    st.customThemesCreated,
                    st.companionInteractions
                )
                badgeTv.visibility = if (st.earlySupporter) View.VISIBLE else View.GONE
            }
        }
        refreshAction()
        parent.addView(card)
        return RefreshHandles(card, refreshAction)
    }

    /**
     * Category 4 (System Settings): Grouped Cards for Display/FPS/Blur, Language EN/TH + 233 Cities
     * (°C/°F), Mini Companion & Safe Storage (preserving custom_studio/, videos/user_local/, companions/, profile/),
     * and OEM Device Setup Helper + Re-open Onboarding Setup Guide.
     */
    fun attachSystemSettingsGroupedCards(
        activity: Activity,
        parent: LinearLayout,
        onSettingsChangedReload: () -> Unit,
        onLanguageChangedRecreate: () -> Unit,
        onOpenFullCustomizeSheet: () -> Unit,
        onOpenWeather233Cities: () -> Unit,
        onResetCompanionPosition: () -> Unit,
        onSafeCacheCleared: (freedKb: Long, evictedCount: Int) -> Unit,
        onReopenOnboardingGuide: () -> Unit = {},
        aboutSummaryProvider: (() -> String)? = null
    ): RefreshHandles {
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        var isBinding = true

        root.addView(
            DesignSystemV2Tokens.createPageHeader(
                context = activity,
                title = activity.getString(R.string.q7_settings_header_title),
                subtitle = activity.getString(R.string.q7_settings_header_subtitle)
            )
        )

        // Group 1: Display, FPS & Home Pre-Blur
        val displayCard = DesignSystemV2Tokens.createInsetGroupedCard(
            context = activity,
            title = activity.getString(R.string.q7_settings_group_display),
            elevated = false
        )
        val fpsLabel = TextView(activity)
        fpsLabel.text = activity.getString(R.string.q7_settings_fps_label)
        fpsLabel.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_SECONDARY)
        fpsLabel.textSize = 11f
        fpsLabel.setPadding(0, 0, 0, DesignSystemV2Tokens.dp(activity, 6))
        displayCard.addView(fpsLabel)

        val fpsRow = LinearLayout(activity)
        fpsRow.orientation = LinearLayout.HORIZONTAL
        val fpsRowLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        fpsRowLp.bottomMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
        fpsRow.layoutParams = fpsRowLp
        displayCard.addView(fpsRow)

        val fpsOptions = listOf(
            WallpaperPrefs.FPS_AUTO to "Auto",
            WallpaperPrefs.FPS_30 to "30 Hz",
            WallpaperPrefs.FPS_60 to "60 Hz",
            WallpaperPrefs.FPS_120 to "120 Hz"
        )
        val fpsButtons = ArrayList<Pair<String, Button>>(fpsOptions.size)
        for ((idx, pair) in fpsOptions.withIndex()) {
            val fpsKey = pair.first
            val fpsTitle = pair.second
            val btn = Button(activity)
            btn.text = fpsTitle
            btn.isAllCaps = false
            btn.textSize = 11f
            val bLp = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 34), 1f)
            if (idx < fpsOptions.size - 1) {
                bLp.marginEnd = DesignSystemV2Tokens.dp(activity, 6)
            }
            btn.layoutParams = bLp
            btn.setPadding(DesignSystemV2Tokens.dp(activity, 2), 0, DesignSystemV2Tokens.dp(activity, 2), 0)
            fpsButtons.add(fpsKey to btn)
            fpsRow.addView(btn)
        }

        val blurPair = createSettingsSwitchRow(activity, activity.getString(R.string.q7_settings_blur_switch))
        val blurSwitch = blurPair.second
        blurSwitch.setOnCheckedChangeListener { _, checked: Boolean ->
            if (isBinding) return@setOnCheckedChangeListener
            WallpaperPrefs.setHomeBlurEnabled(activity, checked)
            onSettingsChangedReload()
        }
        displayCard.addView(blurPair.first)

        val amoledPair = createSettingsSwitchRow(activity, activity.getString(R.string.q7_settings_amoled_switch))
        val amoledSwitch = amoledPair.second
        amoledSwitch.setOnCheckedChangeListener { _, checked: Boolean ->
            if (isBinding) return@setOnCheckedChangeListener
            val preset = if (checked) {
                NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED
            } else {
                NiraUiTokens.DESIGN_PRESET_CYBER_GLASS_FROST
            }
            WallpaperPrefs.setUiDesignPreset(activity, preset)
            onSettingsChangedReload()
        }
        displayCard.addView(amoledPair.first)

        val triggerVideoPair = createSettingsSwitchRow(activity, activity.getString(R.string.q9b1_trigger_video_switch))
        val triggerVideoSwitch = triggerVideoPair.second
        triggerVideoSwitch.setOnCheckedChangeListener { switchView, checked: Boolean ->
            if (isBinding) return@setOnCheckedChangeListener
            NiraHapticHelper.triggerClockTick(switchView)
            WallpaperPrefs.setTriggerOnlyVideoEnabled(activity, checked)
            onSettingsChangedReload()
        }
        displayCard.addView(triggerVideoPair.first)

        val hapticPair = createSettingsSwitchRow(activity, activity.getString(R.string.q9b1_haptic_switch))
        val hapticSwitch = hapticPair.second
        hapticSwitch.setOnCheckedChangeListener { switchView, checked: Boolean ->
            if (isBinding) return@setOnCheckedChangeListener
            WallpaperPrefs.setHapticFeedbackEnabled(activity, checked)
            if (checked) {
                NiraHapticHelper.triggerClockTick(switchView)
            }
            onSettingsChangedReload()
        }
        displayCard.addView(hapticPair.first)

        val openCustomizeBtn = Button(activity)
        openCustomizeBtn.text = activity.getString(R.string.q7_settings_open_customize)
        openCustomizeBtn.isAllCaps = false
        openCustomizeBtn.textSize = 11.5f
        openCustomizeBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        openCustomizeBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        openCustomizeBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            radiusDp = 12,
            strokeDp = 1
        )
        openCustomizeBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 38)
        )
        openCustomizeBtn.setOnClickListener { onOpenFullCustomizeSheet() }
        displayCard.addView(openCustomizeBtn)
        root.addView(displayCard)

        // Group 2: Language EN/TH + 233 Cities Weather (°C/°F)
        val langWeatherCard = DesignSystemV2Tokens.createInsetGroupedCard(
            context = activity,
            title = activity.getString(R.string.q7_settings_group_lang_weather),
            subtitle = activity.getString(R.string.lang_card_subtitle),
            elevated = false
        )
        val langRow = LinearLayout(activity)
        langRow.orientation = LinearLayout.HORIZONTAL
        val langRowLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        langRowLp.bottomMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_5_DP)
        langRow.layoutParams = langRowLp
        val langChoices = listOf(
            LocalePrefHelper.LANG_SYSTEM to activity.getString(R.string.lang_option_system),
            LocalePrefHelper.LANG_EN to activity.getString(R.string.lang_option_en),
            LocalePrefHelper.LANG_TH to activity.getString(R.string.lang_option_th)
        )
        val langButtons = ArrayList<Pair<String, Button>>(langChoices.size)
        for ((idx, pair) in langChoices.withIndex()) {
            val langKey = pair.first
            val langLbl = pair.second
            val btn = Button(activity)
            btn.text = langLbl
            btn.isAllCaps = false
            btn.textSize = 11.5f
            val bLp = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 36), 1f)
            if (idx < langChoices.size - 1) {
                bLp.marginEnd = DesignSystemV2Tokens.dp(activity, 6)
            }
            btn.layoutParams = bLp
            btn.setPadding(DesignSystemV2Tokens.dp(activity, 4), 0, DesignSystemV2Tokens.dp(activity, 4), 0)
            btn.setOnClickListener {
                if (LocalePrefHelper.getSelectedLanguage(activity) != langKey) {
                    LocalePrefHelper.setSelectedLanguage(activity, langKey)
                    SmartDockStateManager.broadcastSync(activity.applicationContext)
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.lang_switched_toast, langLbl),
                        Toast.LENGTH_SHORT
                    ).show()
                    onLanguageChangedRecreate()
                }
            }
            langButtons.add(langKey to btn)
            langRow.addView(btn)
        }
        langWeatherCard.addView(langRow)

        val weatherSummaryTv = TextView(activity)
        weatherSummaryTv.setTextColor(DesignSystemV2Tokens.COLOR_ACCENT_CYAN)
        weatherSummaryTv.textSize = 11.5f
        weatherSummaryTv.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        weatherSummaryTv.setPadding(0, 0, 0, DesignSystemV2Tokens.dp(activity, 8))
        langWeatherCard.addView(weatherSummaryTv)

        val weatherBtnRow = LinearLayout(activity)
        weatherBtnRow.orientation = LinearLayout.HORIZONTAL
        val unitBtn = Button(activity)
        unitBtn.text = activity.getString(R.string.q7_settings_unit_toggle)
        unitBtn.isAllCaps = false
        unitBtn.textSize = 11.5f
        unitBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        unitBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
        unitBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD,
            radiusDp = 12,
            strokeDp = 1
        )
        val unitLp = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 0.9f)
        unitLp.marginEnd = DesignSystemV2Tokens.dp(activity, 6)
        unitBtn.layoutParams = unitLp

        val openWeatherBtn = Button(activity)
        openWeatherBtn.text = activity.getString(R.string.q7_settings_open_weather)
        openWeatherBtn.isAllCaps = false
        openWeatherBtn.textSize = 11.5f
        openWeatherBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        openWeatherBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        openWeatherBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            radiusDp = 12,
            strokeDp = 1
        )
        openWeatherBtn.layoutParams = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1.3f)
        openWeatherBtn.setOnClickListener { onOpenWeather233Cities() }
        weatherBtnRow.addView(unitBtn)
        weatherBtnRow.addView(openWeatherBtn)
        langWeatherCard.addView(weatherBtnRow)
        root.addView(langWeatherCard)

        // Group 3: Mini Companion & Safe Storage Cache Cleaner
        val compStorageCard = DesignSystemV2Tokens.createInsetGroupedCard(
            context = activity,
            title = activity.getString(R.string.q7_settings_group_companion_storage),
            subtitle = activity.getString(R.string.q7b_settings_storage_protect_note_v364),
            elevated = false
        )
        val hideLockPair = createSettingsSwitchRow(activity, activity.getString(R.string.q7_settings_companion_hide_lock))
        val hideLockSwitch = hideLockPair.second
        hideLockSwitch.setOnCheckedChangeListener { _, checked: Boolean ->
            if (isBinding) return@setOnCheckedChangeListener
            CompanionVaultRepository.setHideOnLockScreen(activity, checked)
            onSettingsChangedReload()
        }
        compStorageCard.addView(hideLockPair.first)

        val storageBtnsRow = LinearLayout(activity)
        storageBtnsRow.orientation = LinearLayout.HORIZONTAL

        val resetPosBtn = Button(activity)
        resetPosBtn.text = activity.getString(R.string.q7_settings_companion_reset_pos)
        resetPosBtn.isAllCaps = false
        resetPosBtn.textSize = 11f
        resetPosBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        resetPosBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
            radiusDp = 12,
            strokeDp = 1
        )
        val resetLp = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1f)
        resetLp.marginEnd = DesignSystemV2Tokens.dp(activity, 6)
        resetPosBtn.layoutParams = resetLp
        resetPosBtn.setOnClickListener {
            CompanionVaultRepository.triggerResetPosition(activity)
            Toast.makeText(
                activity,
                activity.getString(R.string.q7_settings_companion_reset_toast),
                Toast.LENGTH_SHORT
            ).show()
            onResetCompanionPosition()
        }

        val clearCacheBtn = Button(activity)
        clearCacheBtn.text = activity.getString(R.string.q7_settings_btn_clear_cache_safe)
        clearCacheBtn.isAllCaps = false
        clearCacheBtn.textSize = 11f
        clearCacheBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        clearCacheBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
        clearCacheBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
            radiusDp = 12,
            strokeDp = 1
        )
        clearCacheBtn.layoutParams = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1f)
        clearCacheBtn.setOnClickListener {
            val report = SmartCacheCleaner.runPiggybackCleanupIfDue(activity, forceNow = true)
            val freedKb = (report.tier1FreedBytes + report.tier2FreedBytes) / 1024L
            onSafeCacheCleared(freedKb, report.evictedModulesCount)
        }

        storageBtnsRow.addView(resetPosBtn)
        storageBtnsRow.addView(clearCacheBtn)
        compStorageCard.addView(storageBtnsRow)
        root.addView(compStorageCard)

        // Group 4 (Queue 7B): OEM Device Setup Helper & Re-open 30s Onboarding Setup Guide
        val oemBucket = OemDeviceSetupHelper.detectCurrentDeviceBucket()
        val oemSpec = OemDeviceSetupHelper.resolveGuidanceSpec(oemBucket)
        val oemName = activity.getString(oemSpec.displayNameResId)
        val setupHelperCard = DesignSystemV2Tokens.createInsetGroupedCard(
            context = activity,
            title = activity.getString(R.string.q7b_oem_card_title),
            subtitle = activity.getString(R.string.q7b_oem_card_subtitle_format, oemName),
            elevated = false
        )
        val oemGuideBtn = Button(activity)
        oemGuideBtn.text = activity.getString(R.string.q7b_oem_btn_open_guide)
        oemGuideBtn.isAllCaps = false
        oemGuideBtn.textSize = 11.5f
        oemGuideBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        oemGuideBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
        oemGuideBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            radiusDp = 12,
            strokeDp = 1
        )
        val oemGuideLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 38)
        )
        oemGuideLp.bottomMargin = DesignSystemV2Tokens.dp(activity, 8)
        oemGuideBtn.layoutParams = oemGuideLp
        oemGuideBtn.setOnClickListener {
            OemDeviceSetupHelper.showOemSetupDialog(activity, oemBucket)
        }
        setupHelperCard.addView(oemGuideBtn)

        val reopenSetupBtn = Button(activity)
        reopenSetupBtn.text = activity.getString(R.string.q7b_settings_reopen_setup_btn)
        reopenSetupBtn.isAllCaps = false
        reopenSetupBtn.textSize = 11.5f
        reopenSetupBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        reopenSetupBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        reopenSetupBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD,
            radiusDp = 12,
            strokeDp = 1
        )
        reopenSetupBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 38)
        )
        reopenSetupBtn.setOnClickListener { onReopenOnboardingGuide() }
        setupHelperCard.addView(reopenSetupBtn)
        root.addView(setupHelperCard)

        // Group 5 (Queue 9A Quick Win 1): About & Diagnostics Version/Engine Summary
        val aboutSummaryTv = TextView(activity)
        aboutSummaryTv.setTextColor(DesignSystemV2Tokens.COLOR_ACCENT_CYAN)
        aboutSummaryTv.textSize = 11f
        aboutSummaryTv.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        if (aboutSummaryProvider != null) {
            val aboutCard = DesignSystemV2Tokens.createInsetGroupedCard(
                context = activity,
                title = activity.getString(R.string.q9a_settings_about_title),
                elevated = false
            )
            aboutCard.addView(aboutSummaryTv)
            root.addView(aboutCard)
        }

        val refreshAction: () -> Unit = {
            if (!activity.isFinishing && !activity.isDestroyed) {
                isBinding = true
                try {
                    val activeFps = WallpaperPrefs.getLocalFpsProfile(activity)
                    for ((fpsKey, btn) in fpsButtons) {
                        val sel = activeFps.equals(fpsKey, ignoreCase = true)
                        btn.setTextColor(
                            if (sel) DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT else DesignSystemV2Tokens.COLOR_TEXT_PRIMARY
                        )
                        btn.typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                        btn.background = DesignSystemV2Tokens.makeRoundedSurface(
                            context = activity,
                            fillArgb = if (sel) DesignSystemV2Tokens.COLOR_ACCENT_CYAN else DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                            borderArgb = if (sel) DesignSystemV2Tokens.COLOR_ACCENT_CYAN else DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
                            radiusDp = 10,
                            strokeDp = 1
                        )
                    }
                    blurSwitch.isChecked = WallpaperPrefs.isHomeBlurEnabled(activity)
                    amoledSwitch.isChecked = WallpaperPrefs.getUiDesignPreset(activity) == NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED
                    triggerVideoSwitch.isChecked = WallpaperPrefs.isTriggerOnlyVideoEnabled(activity)
                    hapticSwitch.isChecked = WallpaperPrefs.isHapticFeedbackEnabled(activity)

                    val activeLang = LocalePrefHelper.getSelectedLanguage(activity)
                    for ((langKey, btn) in langButtons) {
                        val sel = (langKey == activeLang)
                        btn.setTextColor(
                            if (sel) DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT else DesignSystemV2Tokens.COLOR_TEXT_PRIMARY
                        )
                        btn.typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                        btn.background = DesignSystemV2Tokens.makeRoundedSurface(
                            context = activity,
                            fillArgb = if (sel) DesignSystemV2Tokens.COLOR_ACCENT_CYAN else DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                            borderArgb = if (sel) DesignSystemV2Tokens.COLOR_ACCENT_CYAN else DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
                            radiusDp = 10,
                            strokeDp = 1
                        )
                    }

                    val preferThai = LocalePrefHelper.isThaiEffective(activity)
                    val city = GlobalCityRegistry.findByCode(WallpaperPrefs.getWeatherProvinceCode(activity))
                    val unitCode = WallpaperPrefs.getWeatherTempUnit(activity)
                    val unitDisp = if (unitCode.equals(TemperatureUnitHelper.UNIT_FAHRENHEIT, ignoreCase = true)) "°F" else "°C"
                    val fxState = activity.getString(
                        if (WallpaperPrefs.isWeatherFxEnabled(activity)) R.string.q7_settings_weather_on else R.string.q7_settings_weather_off
                    )
                    weatherSummaryTv.text = activity.getString(
                        R.string.q7_settings_weather_summary_format,
                        if (preferThai) city.nameTh else city.nameEn,
                        unitDisp,
                        fxState
                    )
                    hideLockSwitch.isChecked = CompanionVaultRepository.isHideOnLockScreen(activity)
                    if (aboutSummaryProvider != null) {
                        aboutSummaryTv.text = aboutSummaryProvider()
                    }
                } finally {
                    isBinding = false
                }
            }
        }

        for ((fpsKey, btn) in fpsButtons) {
            btn.setOnClickListener {
                WallpaperPrefs.setLocalFpsProfile(activity, fpsKey)
                onSettingsChangedReload()
                refreshAction()
            }
        }
        unitBtn.setOnClickListener {
            val cur = WallpaperPrefs.getWeatherTempUnit(activity)
            val next = if (cur.equals(TemperatureUnitHelper.UNIT_FAHRENHEIT, ignoreCase = true)) {
                TemperatureUnitHelper.UNIT_CELSIUS
            } else {
                TemperatureUnitHelper.UNIT_FAHRENHEIT
            }
            WallpaperPrefs.setWeatherTempUnit(activity, next)
            SmartDockStateManager.broadcastSync(activity.applicationContext)
            onSettingsChangedReload()
            refreshAction()
        }

        refreshAction()
        parent.addView(root)
        return RefreshHandles(root, refreshAction)
    }

    private fun createSettingsSwitchRow(activity: Activity, label: String): Pair<LinearLayout, Switch> {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val rowLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        rowLp.bottomMargin = DesignSystemV2Tokens.dp(activity, 6)
        row.layoutParams = rowLp

        val tv = TextView(activity)
        tv.text = label
        tv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        tv.textSize = 12f
        tv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

        val sw = Switch(activity)
        sw.minimumHeight = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.TOUCH_TARGET_MIN_DP)
        row.addView(tv)
        row.addView(sw)
        return row to sw
    }
}
// EOF_VERIFIED: ProfileSettingsV2UiBinder.kt
