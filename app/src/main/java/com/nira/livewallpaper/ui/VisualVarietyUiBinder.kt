package com.nira.livewallpaper.ui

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
import android.widget.Toast
import com.nira.livewallpaper.GyroParallaxController
import com.nira.livewallpaper.NiraGlyphView
import com.nira.livewallpaper.NiraUiTokens
import com.nira.livewallpaper.R
import com.nira.livewallpaper.SmartDockStateManager
import com.nira.livewallpaper.WallpaperPrefs
import com.nira.livewallpaper.theme.ColorMoodCatalog
import com.nira.livewallpaper.theme.VisualVarietyCore
import kotlin.math.roundToInt

/**
 * Queue 9B-1 (V3.7.2 / VC 38) Consumer-First Visual Variety UI Binder.
 *
 * - Preserves the clean Queue 9A Home screen 100% untouched.
 * - Exposes concise 1-tap preset chips inside Customize Sheet Tabs 0, 1, and 3 (0 edits to locked CustomizeSheetUiBinder.kt):
 *     * Tab 0 (Visual): 12 Color Moods (Dual-Tone One-Sync), 3 Battery Palettes, 5 Live Color Looks, Top/Bottom Scrim (0..40%)
 *     * Tab 1 (Weather & Time): 5 Depth Clock Fonts, 24-Hour toggle, Show Date toggle, OLED screen care note
 *     * Tab 3 (Power & System): Gyro Tilt Depth (Off/Soft/Normal/Deep), Invert Tilt, Reduce Motion notice,
 *                               Trigger-Only Living Video toggle, Touch Haptic Feedback toggle
 * - Strictly 100% R.string.* (0 hardcoded Thai, 0 developer jargon, 0 banned acronym) & Kotlin 2.2.10 K2 lint safe.
 */
object VisualVarietyUiBinder {

    class VarietyHandles(
        val colorMoodCard: View,
        val clockFontCard: View,
        val motionHapticCard: View,
        private val refreshAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }
    }

    private fun moodLabelRes(moodId: String): Int {
        return when (moodId) {
            ColorMoodCatalog.MOOD_CLASSIC_CYBER_CYAN -> R.string.q9b1_mood_classic_cyber_cyan
            ColorMoodCatalog.MOOD_SAKURA_PASTEL -> R.string.q9b1_mood_sakura_pastel
            ColorMoodCatalog.MOOD_AMETHYST_VIOLET -> R.string.q9b1_mood_amethyst_violet
            ColorMoodCatalog.MOOD_CRIMSON_TACTICAL -> R.string.q9b1_mood_crimson_tactical
            ColorMoodCatalog.MOOD_EMERALD_JADE -> R.string.q9b1_mood_emerald_jade
            ColorMoodCatalog.MOOD_TITANIUM_MONOCHROME -> R.string.q9b1_mood_titanium_monochrome
            ColorMoodCatalog.MOOD_SUNSET_AMBER -> R.string.q9b1_mood_sunset_amber
            ColorMoodCatalog.MOOD_ARCTIC_ICE -> R.string.q9b1_mood_arctic_ice
            ColorMoodCatalog.MOOD_ROYAL_GOLD -> R.string.q9b1_mood_royal_gold
            ColorMoodCatalog.MOOD_OBSIDIAN_MINT -> R.string.q9b1_mood_obsidian_mint
            ColorMoodCatalog.MOOD_NEON_MAGENTA -> R.string.q9b1_mood_neon_magenta
            ColorMoodCatalog.MOOD_DEEP_OCEAN -> R.string.q9b1_mood_deep_ocean
            else -> R.string.q9b1_mood_theme_default
        }
    }

    private fun batteryPaletteLabelRes(paletteId: String): Int {
        return when (paletteId) {
            ColorMoodCatalog.BATTERY_PALETTE_STEALTH_MONOCHROME -> R.string.q9b1_battery_palette_stealth
            ColorMoodCatalog.BATTERY_PALETTE_NEON_PLASMA -> R.string.q9b1_battery_palette_plasma
            else -> R.string.q9b1_battery_palette_classic
        }
    }

    private fun gradeLabelRes(gradeId: String): Int {
        return when (gradeId) {
            ColorMoodCatalog.GRADE_AMOLED_NOIR -> R.string.q9b1_grade_amoled_noir
            ColorMoodCatalog.GRADE_CYBER_CYAN -> R.string.q9b1_grade_cyber_cyan
            ColorMoodCatalog.GRADE_WARM_SUNSET -> R.string.q9b1_grade_warm_sunset
            ColorMoodCatalog.GRADE_MONOCHROME_FILM -> R.string.q9b1_grade_mono_film
            else -> R.string.q9b1_grade_none
        }
    }

    private fun clockFontLabelRes(fontId: String): Int {
        return when (fontId) {
            VisualVarietyCore.CLOCK_FONT_BOLD_MODERN_SANS -> R.string.q9b1_clock_font_bold_sans
            VisualVarietyCore.CLOCK_FONT_THIN_LUXURY -> R.string.q9b1_clock_font_thin_luxury
            VisualVarietyCore.CLOCK_FONT_CONDENSED_TALL -> R.string.q9b1_clock_font_condensed_tall
            VisualVarietyCore.CLOCK_FONT_VERTICAL_SIDE -> R.string.q9b1_clock_font_vertical_side
            else -> R.string.q9b1_clock_font_tech_mono
        }
    }

    private fun gyroPresetLabelRes(presetId: String): Int {
        return when (presetId) {
            VisualVarietyCore.GYRO_PRESET_OFF -> R.string.q9b1_gyro_off
            VisualVarietyCore.GYRO_PRESET_SOFT -> R.string.q9b1_gyro_soft
            VisualVarietyCore.GYRO_PRESET_DEEP -> R.string.q9b1_gyro_deep
            else -> R.string.q9b1_gyro_normal
        }
    }

    private class BinderController(
        private val activity: Activity,
        private val onVisualChanged: (immediateReload: Boolean) -> Unit
    ) {
        var isBinding: Boolean = true

        val colorMoodCard: LinearLayout
        val clockFontCard: LinearLayout
        val motionHapticCard: LinearLayout

        private val moodGridHost: LinearLayout
        private val batteryPaletteRow: LinearLayout
        private val gradeGridHost: LinearLayout
        private val scrimLabel: TextView
        private val scrimSeek: SeekBar

        private val fontGridHost: LinearLayout
        private val clock24hSwitch: Switch
        private val clockDateSwitch: Switch

        private val gyroPresetRow: LinearLayout
        private val gyroInvertSwitch: Switch
        private val reduceMotionNotice: TextView
        private val triggerVideoSwitch: Switch
        private val hapticSwitch: Switch

        private fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        private fun makeSectionLabel(textRes: Int): TextView {
            val tv = TextView(activity)
            tv.text = activity.getString(textRes)
            NiraUiTokens.applyCaptionStyle(tv, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
            tv.setPadding(0, dp(NiraUiTokens.SP_8), 0, dp(NiraUiTokens.SP_4))
            return tv
        }

        private fun makeSwitchRow(labelRes: Int, initialChecked: Boolean, onChanged: (Switch, Boolean) -> Unit): Pair<LinearLayout, Switch> {
            val row = LinearLayout(activity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val rowLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rowLp.bottomMargin = dp(NiraUiTokens.SP_8)
            row.layoutParams = rowLp

            val lbl = TextView(activity)
            lbl.text = activity.getString(labelRes)
            NiraUiTokens.applyLabelStyle(lbl, sizeSp = 11.5f)
            val lblLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lblLp.marginEnd = dp(NiraUiTokens.SP_8)
            lbl.layoutParams = lblLp

            val sw = Switch(activity)
            sw.isChecked = initialChecked
            sw.setOnCheckedChangeListener { _, checked: Boolean ->
                if (!isBinding && !activity.isFinishing && !activity.isDestroyed) {
                    onChanged(sw, checked)
                }
            }
            row.addView(lbl)
            row.addView(sw)
            return row to sw
        }

        private fun styleChipButton(btn: Button, selected: Boolean, accentArgb: Int) {
            btn.isAllCaps = false
            btn.textSize = 10f
            btn.isSingleLine = true
            btn.gravity = Gravity.CENTER
            btn.setTextColor(if (selected) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btn.typeface = Typeface.create(Typeface.SANS_SERIF, if (selected) Typeface.BOLD else Typeface.NORMAL)
            btn.background = NiraUiTokens.makePill(
                activity,
                if (selected) accentArgb else 0xFF0E1D33.toInt(),
                if (selected) accentArgb else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            btn.setPadding(dp(4), 0, dp(4), 0)
        }

        init {
            // --- Card 1 (Tab 0 Visual): Color Moods, Battery Palette, Live Color Look, Readability Scrim ---
            colorMoodCard = NiraUiTokens.makeFrostCardContainer(
                context = activity,
                glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
                title = activity.getString(R.string.q9b1_mood_card_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
            )
            val moodSub = TextView(activity)
            moodSub.text = activity.getString(R.string.q9b1_mood_card_sub)
            NiraUiTokens.applyCaptionStyle(moodSub, sizeSp = 10.5f)
            moodSub.setPadding(0, 0, 0, dp(NiraUiTokens.SP_8))
            colorMoodCard.addView(moodSub)

            moodGridHost = LinearLayout(activity)
            moodGridHost.orientation = LinearLayout.VERTICAL
            colorMoodCard.addView(moodGridHost)

            colorMoodCard.addView(makeSectionLabel(R.string.q9b1_battery_palette_label))
            batteryPaletteRow = LinearLayout(activity)
            batteryPaletteRow.orientation = LinearLayout.HORIZONTAL
            val bpLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            bpLp.bottomMargin = dp(NiraUiTokens.SP_8)
            batteryPaletteRow.layoutParams = bpLp
            colorMoodCard.addView(batteryPaletteRow)

            colorMoodCard.addView(makeSectionLabel(R.string.q9b1_grade_label))
            gradeGridHost = LinearLayout(activity)
            gradeGridHost.orientation = LinearLayout.VERTICAL
            colorMoodCard.addView(gradeGridHost)

            scrimLabel = TextView(activity)
            NiraUiTokens.applyCaptionStyle(scrimLabel, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
            scrimLabel.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            scrimLabel.setPadding(0, dp(NiraUiTokens.SP_8), 0, 0)
            colorMoodCard.addView(scrimLabel)

            scrimSeek = SeekBar(activity)
            scrimSeek.max = 40
            scrimSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val clampedPct = progress.coerceIn(0, 40)
                    scrimLabel.text = activity.getString(R.string.q9b1_scrim_label_format, clampedPct)
                    if (fromUser && !isBinding) {
                        WallpaperPrefs.setReadabilityScrimAlpha(activity, clampedPct / 100f)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (!isBinding) {
                        NiraHapticHelper.triggerClockTick(scrimSeek)
                        onVisualChanged(false)
                    }
                }
            })
            colorMoodCard.addView(scrimSeek)

            // --- Card 2 (Tab 1 Weather & Time): Depth Clock 5 Fonts + 24h + Show Date + OLED Care ---
            clockFontCard = NiraUiTokens.makeFrostCardContainer(
                context = activity,
                glyph = NiraGlyphView.GlyphType.WEATHER_CLOCK,
                title = activity.getString(R.string.q9b1_clock_font_card_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
            )
            clockFontCard.addView(makeSectionLabel(R.string.q9b1_clock_font_label))
            fontGridHost = LinearLayout(activity)
            fontGridHost.orientation = LinearLayout.VERTICAL
            clockFontCard.addView(fontGridHost)

            val clock24hPair = makeSwitchRow(
                R.string.q9b1_clock_24h_switch,
                WallpaperPrefs.isDepthClock24Hour(activity)
            ) { swRef: Switch, checked: Boolean ->
                NiraHapticHelper.triggerClockTick(swRef)
                WallpaperPrefs.setDepthClock24Hour(activity, checked)
                onVisualChanged(false)
            }
            clock24hSwitch = clock24hPair.second
            clockFontCard.addView(clock24hPair.first)

            val clockDatePair = makeSwitchRow(
                R.string.q9b1_clock_show_date_switch,
                WallpaperPrefs.isDepthClockShowDate(activity)
            ) { swRef: Switch, checked: Boolean ->
                NiraHapticHelper.triggerClockTick(swRef)
                WallpaperPrefs.setDepthClockShowDate(activity, checked)
                onVisualChanged(false)
            }
            clockDateSwitch = clockDatePair.second
            clockFontCard.addView(clockDatePair.first)

            val oledNote = TextView(activity)
            oledNote.text = activity.getString(R.string.q9b1_oled_care_note)
            NiraUiTokens.applyCaptionStyle(oledNote, sizeSp = 10f, color = 0xFF8FB7D9.toInt())
            clockFontCard.addView(oledNote)

            // --- Card 3 (Tab 3 Power & System): Gyro Depth Presets, Invert, Reduce Motion, Trigger-Only Video, Haptics ---
            motionHapticCard = NiraUiTokens.makeFrostCardContainer(
                context = activity,
                glyph = NiraGlyphView.GlyphType.POWER_SYSTEM,
                title = activity.getString(R.string.q9b1_motion_card_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_EMERALD
            )
            motionHapticCard.addView(makeSectionLabel(R.string.q9b1_gyro_depth_label))
            gyroPresetRow = LinearLayout(activity)
            gyroPresetRow.orientation = LinearLayout.HORIZONTAL
            val gLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            gLp.bottomMargin = dp(NiraUiTokens.SP_8)
            gyroPresetRow.layoutParams = gLp
            motionHapticCard.addView(gyroPresetRow)

            val invertPair = makeSwitchRow(
                R.string.q9b1_gyro_invert_switch,
                WallpaperPrefs.isGyroInverted(activity)
            ) { swRef: Switch, checked: Boolean ->
                NiraHapticHelper.triggerClockTick(swRef)
                WallpaperPrefs.setGyroInverted(activity, checked)
                onVisualChanged(false)
            }
            gyroInvertSwitch = invertPair.second
            motionHapticCard.addView(invertPair.first)

            reduceMotionNotice = TextView(activity)
            reduceMotionNotice.text = activity.getString(R.string.q9b1_reduce_motion_note)
            NiraUiTokens.applyCaptionStyle(reduceMotionNotice, sizeSp = 10f, color = 0xFFFFD166.toInt())
            reduceMotionNotice.setPadding(0, 0, 0, dp(NiraUiTokens.SP_8))
            motionHapticCard.addView(reduceMotionNotice)

            val trigPair = makeSwitchRow(
                R.string.q9b1_trigger_video_switch,
                WallpaperPrefs.isTriggerOnlyVideoEnabled(activity)
            ) { swRef: Switch, checked: Boolean ->
                NiraHapticHelper.triggerClockTick(swRef)
                WallpaperPrefs.setTriggerOnlyVideoEnabled(activity, checked)
                onVisualChanged(true)
            }
            triggerVideoSwitch = trigPair.second
            motionHapticCard.addView(trigPair.first)

            val trigDesc = TextView(activity)
            trigDesc.text = activity.getString(R.string.q9b1_trigger_video_desc)
            NiraUiTokens.applyCaptionStyle(trigDesc, sizeSp = 10f)
            trigDesc.setPadding(0, 0, 0, dp(NiraUiTokens.SP_8))
            motionHapticCard.addView(trigDesc)

            val hapticPair = makeSwitchRow(
                R.string.q9b1_haptic_switch,
                WallpaperPrefs.isHapticFeedbackEnabled(activity)
            ) { swRef: Switch, checked: Boolean ->
                WallpaperPrefs.setHapticFeedbackEnabled(activity, checked)
                if (checked) {
                    NiraHapticHelper.triggerGestureEnd(swRef)
                }
            }
            hapticSwitch = hapticPair.second
            motionHapticCard.addView(hapticPair.first)

            refresh()
        }

        private fun rebuildMoodChips() {
            moodGridHost.removeAllViews()
            val activeMood = WallpaperPrefs.getColorMoodPresetId(activity)

            // 1-tap Theme Default reset pill
            val defaultRow = LinearLayout(activity)
            defaultRow.orientation = LinearLayout.HORIZONTAL
            val defLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            defLp.bottomMargin = dp(4)
            defaultRow.layoutParams = defLp
            val defaultBtn = Button(activity)
            defaultBtn.text = activity.getString(R.string.q9b1_mood_theme_default)
            styleChipButton(defaultBtn, activeMood == ColorMoodCatalog.MOOD_THEME_DEFAULT, NiraUiTokens.COLOR_ACCENT_CYAN)
            defaultBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32))
            defaultBtn.setOnClickListener {
                NiraHapticHelper.triggerClockTick(defaultBtn)
                WallpaperPrefs.applyColorMoodPresetOneSync(activity, ColorMoodCatalog.MOOD_THEME_DEFAULT)
                SmartDockStateManager.broadcastSync(activity.applicationContext)
                onVisualChanged(false)
                refresh()
            }
            defaultRow.addView(defaultBtn)
            moodGridHost.addView(defaultRow)

            // 12 Curated Color Moods arranged cleanly in 4 rows x 3 chips
            val chunked = ColorMoodCatalog.PRESETS.chunked(3)
            for (rowItems in chunked) {
                val row = LinearLayout(activity)
                row.orientation = LinearLayout.HORIZONTAL
                val rLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                rLp.bottomMargin = dp(4)
                row.layoutParams = rLp
                rowItems.forEachIndexed { idx: Int, preset: ColorMoodCatalog.ColorMoodPreset ->
                    val isSel = (activeMood == preset.id)
                    val chip = Button(activity)
                    chip.text = activity.getString(moodLabelRes(preset.id))
                    styleChipButton(chip, isSel, preset.primaryArgb)
                    val cLp = LinearLayout.LayoutParams(0, dp(32), 1f)
                    if (idx > 0) cLp.marginStart = dp(4)
                    chip.layoutParams = cLp
                    chip.setOnClickListener {
                        NiraHapticHelper.triggerGestureEnd(chip)
                        WallpaperPrefs.applyColorMoodPresetOneSync(activity, preset.id)
                        SmartDockStateManager.broadcastSync(activity.applicationContext)
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.q9b1_mood_applied_toast, activity.getString(moodLabelRes(preset.id))),
                            Toast.LENGTH_SHORT
                        ).show()
                        onVisualChanged(false)
                        refresh()
                    }
                    row.addView(chip)
                }
                moodGridHost.addView(row)
            }
        }

        private fun rebuildBatteryPaletteChips() {
            batteryPaletteRow.removeAllViews()
            val activePalette = WallpaperPrefs.getBatteryPaletteId(activity)
            ColorMoodCatalog.ALL_BATTERY_PALETTES.forEachIndexed { idx: Int, palId: String ->
                val isSel = (activePalette == palId)
                val chip = Button(activity)
                chip.text = activity.getString(batteryPaletteLabelRes(palId))
                styleChipButton(chip, isSel, NiraUiTokens.COLOR_ACCENT_EMERALD)
                val cLp = LinearLayout.LayoutParams(0, dp(32), 1f)
                if (idx > 0) cLp.marginStart = dp(4)
                chip.layoutParams = cLp
                chip.setOnClickListener {
                    NiraHapticHelper.triggerClockTick(chip)
                    WallpaperPrefs.setBatteryPaletteId(activity, palId)
                    WallpaperPrefs.setColorDriveMode(activity, WallpaperPrefs.COLOR_DRIVE_BATTERY)
                    SmartDockStateManager.broadcastSync(activity.applicationContext)
                    onVisualChanged(false)
                    refresh()
                }
                batteryPaletteRow.addView(chip)
            }
        }

        private fun rebuildColorGradeChips() {
            gradeGridHost.removeAllViews()
            val activeGrade = WallpaperPrefs.getColorGradeMode(activity)
            val rows = listOf(
                ColorMoodCatalog.ALL_COLOR_GRADES.take(3),
                ColorMoodCatalog.ALL_COLOR_GRADES.drop(3)
            )
            for (rowGrades in rows) {
                val row = LinearLayout(activity)
                row.orientation = LinearLayout.HORIZONTAL
                val rLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                rLp.bottomMargin = dp(4)
                row.layoutParams = rLp
                rowGrades.forEachIndexed { idx: Int, gradeId: String ->
                    val isSel = (activeGrade == gradeId)
                    val chip = Button(activity)
                    chip.text = activity.getString(gradeLabelRes(gradeId))
                    styleChipButton(chip, isSel, NiraUiTokens.COLOR_ACCENT_CYAN)
                    val cLp = LinearLayout.LayoutParams(0, dp(32), 1f)
                    if (idx > 0) cLp.marginStart = dp(4)
                    chip.layoutParams = cLp
                    chip.setOnClickListener {
                        NiraHapticHelper.triggerClockTick(chip)
                        WallpaperPrefs.setColorGradeMode(activity, gradeId)
                        onVisualChanged(false)
                        refresh()
                    }
                    row.addView(chip)
                }
                gradeGridHost.addView(row)
            }
        }

        private fun rebuildClockFontChips() {
            fontGridHost.removeAllViews()
            val activeFont = WallpaperPrefs.getDepthClockFontStyle(activity)
            val rows = listOf(
                VisualVarietyCore.ALL_CLOCK_FONT_STYLES.take(3),
                VisualVarietyCore.ALL_CLOCK_FONT_STYLES.drop(3)
            )
            for (rowFonts in rows) {
                val row = LinearLayout(activity)
                row.orientation = LinearLayout.HORIZONTAL
                val rLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                rLp.bottomMargin = dp(6)
                row.layoutParams = rLp
                rowFonts.forEachIndexed { idx: Int, fontId: String ->
                    val isSel = (activeFont == fontId)
                    val chip = Button(activity)
                    chip.text = activity.getString(clockFontLabelRes(fontId))
                    styleChipButton(chip, isSel, NiraUiTokens.COLOR_ACCENT_CYAN)
                    val cLp = LinearLayout.LayoutParams(0, dp(32), 1f)
                    if (idx > 0) cLp.marginStart = dp(4)
                    chip.layoutParams = cLp
                    chip.setOnClickListener {
                        NiraHapticHelper.triggerClockTick(chip)
                        WallpaperPrefs.setDepthClockFontStyle(activity, fontId)
                        WallpaperPrefs.setDepthClockEnabled(activity, true)
                        onVisualChanged(false)
                        refresh()
                    }
                    row.addView(chip)
                }
                fontGridHost.addView(row)
            }
        }

        private fun rebuildGyroPresetChips() {
            gyroPresetRow.removeAllViews()
            val activePreset = WallpaperPrefs.getGyroDepthPreset(activity)
            VisualVarietyCore.ALL_GYRO_PRESETS.forEachIndexed { idx: Int, presetId: String ->
                val isSel = (activePreset == presetId)
                val chip = Button(activity)
                chip.text = activity.getString(gyroPresetLabelRes(presetId))
                styleChipButton(chip, isSel, NiraUiTokens.COLOR_ACCENT_EMERALD)
                val cLp = LinearLayout.LayoutParams(0, dp(32), 1f)
                if (idx > 0) cLp.marginStart = dp(4)
                chip.layoutParams = cLp
                chip.setOnClickListener {
                    NiraHapticHelper.triggerClockTick(chip)
                    WallpaperPrefs.setGyroDepthPreset(activity, presetId)
                    onVisualChanged(false)
                    refresh()
                }
                gyroPresetRow.addView(chip)
            }
        }

        fun refresh() {
            if (activity.isFinishing || activity.isDestroyed) return
            isBinding = true
            try {
                rebuildMoodChips()
                rebuildBatteryPaletteChips()
                rebuildColorGradeChips()
                val scrimPct = (WallpaperPrefs.getReadabilityScrimAlpha(activity) * 100f).roundToInt().coerceIn(0, 40)
                scrimLabel.text = activity.getString(R.string.q9b1_scrim_label_format, scrimPct)
                if (scrimSeek.progress != scrimPct) scrimSeek.progress = scrimPct

                rebuildClockFontChips()
                NiraUiTokens.setSwitchCheckedSilently(clock24hSwitch, WallpaperPrefs.isDepthClock24Hour(activity)) { flag: Boolean -> isBinding = flag }
                NiraUiTokens.setSwitchCheckedSilently(clockDateSwitch, WallpaperPrefs.isDepthClockShowDate(activity)) { flag: Boolean -> isBinding = flag }

                rebuildGyroPresetChips()
                NiraUiTokens.setSwitchCheckedSilently(gyroInvertSwitch, WallpaperPrefs.isGyroInverted(activity)) { flag: Boolean -> isBinding = flag }
                val reduceMotionOn = GyroParallaxController(activity.applicationContext).isReduceMotionActiveNow()
                reduceMotionNotice.visibility = if (reduceMotionOn) View.VISIBLE else View.GONE
                NiraUiTokens.setSwitchCheckedSilently(triggerVideoSwitch, WallpaperPrefs.isTriggerOnlyVideoEnabled(activity)) { flag: Boolean -> isBinding = flag }
                NiraUiTokens.setSwitchCheckedSilently(hapticSwitch, WallpaperPrefs.isHapticFeedbackEnabled(activity)) { flag: Boolean -> isBinding = flag }
            } finally {
                isBinding = false
            }
        }
    }

    fun buildVisualVarietyCards(
        activity: Activity,
        onVisualChanged: (immediateReload: Boolean) -> Unit
    ): VarietyHandles {
        val controller = BinderController(activity, onVisualChanged)
        return VarietyHandles(
            colorMoodCard = controller.colorMoodCard,
            clockFontCard = controller.clockFontCard,
            motionHapticCard = controller.motionHapticCard,
            refreshAction = { controller.refresh() }
        )
    }
}
// EOF_VERIFIED: VisualVarietyUiBinder.kt
