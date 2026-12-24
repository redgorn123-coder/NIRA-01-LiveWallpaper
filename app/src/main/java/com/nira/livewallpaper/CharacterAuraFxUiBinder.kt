package com.nira.livewallpaper

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Queue 5 (V3.6.0 / VC 31) Per-Character Aura & Effect Animation Customize UI Binder.
 *
 * - Pure Additive Cyber Glass Frost card attached into Customize Sheet Tab 0 from `MainActivity.kt`
 *   (0 edits to locked `CustomizeSheetUiBinder.kt`).
 * - Allows users to:
 *     (a) switch active modular character profile (3 canonical NIRA 01 skins + external vault packs),
 *     (b) pick Per-Character Aura Style (`TRIPLE_RING_CYBER` / `ORBIT_HALO` / `PULSE_HEX` / `NONE`)
 *         and Color Mode (`CHARACTER_SIGNATURE` / `FOLLOW_THEME` / `FOLLOW_BATTERY` / `FOLLOW_WEATHER`),
 *     (c) fine-tune Tilt, Scale, Vertical Anchor Offset, and FX Intensity with live preview feedback,
 *     (d) 1-tap `Reset to Character Default` with per-character isolation in Local-Only prefs.
 * - Strictly Kotlin 2.2.10 K2 safe (0 View/Paint shadowing, 0 local functions, 0 recursive lambdas).
 */
object CharacterAuraFxUiBinder {

    class UiHandles(
        val cardView: View,
        private val refreshAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }
    }

    private fun styleLabel(activity: Activity, style: String): String {
        return when (CharacterAuraFxSpec.normalizeAuraStyle(style)) {
            CharacterAuraFxSpec.STYLE_ORBIT_HALO -> activity.getString(R.string.char_aura_style_orbit_halo)
            CharacterAuraFxSpec.STYLE_PULSE_HEX -> activity.getString(R.string.char_aura_style_pulse_hex)
            CharacterAuraFxSpec.STYLE_NONE -> activity.getString(R.string.char_aura_style_none)
            else -> activity.getString(R.string.char_aura_style_triple_ring)
        }
    }

    private fun colorModeLabel(activity: Activity, mode: String): String {
        return when (CharacterAuraFxSpec.normalizeColorMode(mode)) {
            CharacterAuraFxSpec.COLOR_FOLLOW_THEME -> activity.getString(R.string.char_aura_color_theme)
            CharacterAuraFxSpec.COLOR_FOLLOW_BATTERY -> activity.getString(R.string.char_aura_color_battery)
            CharacterAuraFxSpec.COLOR_FOLLOW_WEATHER -> activity.getString(R.string.char_aura_color_weather)
            else -> activity.getString(R.string.char_aura_color_signature)
        }
    }

    private class CardController(
        private val activity: Activity,
        private val onCharacterSelected: (String) -> Unit,
        private val onAuraChangedLive: (CharacterAuraFxSpec, Boolean) -> Unit,
        private val onAuraCommitted: () -> Unit
    ) {
        var isBinding: Boolean = true
        var activeCharId: String = WallpaperPrefs.getSelectedCharacterId(activity)
        var activeProfile: ModularCharacterProfile = ModularCharacterRegistry.loadProfile(activity, activeCharId)
        var currentSpec: CharacterAuraFxSpec = ModularCharacterRegistry.resolveEffectiveAuraSpec(activity, activeCharId).first
        var hasCustomOverride: Boolean = WallpaperPrefs.hasCharAuraFxOverride(activity, activeCharId)

        val card: LinearLayout
        private val statusSummary: TextView
        private val profileRow: LinearLayout
        private val styleRow: LinearLayout
        private val colorRow: LinearLayout
        private val tiltLabel: TextView
        private val scaleLabel: TextView
        private val offsetYLabel: TextView
        private val intensityLabel: TextView
        private val tiltSeek: SeekBar
        private val scaleSeek: SeekBar
        private val offsetYSeek: SeekBar
        private val intensitySeek: SeekBar

        private fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        init {
            card = NiraUiTokens.makeFrostCardContainer(
                context = activity,
                glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
                title = activity.getString(R.string.char_aura_card_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
            )

            statusSummary = TextView(activity).apply {
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFF9AC5E8.toInt())
                typeface = Typeface.MONOSPACE
                setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
            }
            card.addView(statusSummary)

            // 1. Modular Character Profile Switcher
            card.addView(TextView(activity).apply {
                text = activity.getString(R.string.char_aura_profile_label)
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
                setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
            })
            profileRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
            }
            card.addView(profileRow)

            // 2. Per-Character Aura Style Picker
            card.addView(TextView(activity).apply {
                text = activity.getString(R.string.char_aura_style_label)
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
                setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
            })
            styleRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
            }
            card.addView(styleRow)

            // 3. Per-Character Color Mode Picker
            card.addView(TextView(activity).apply {
                text = activity.getString(R.string.char_aura_color_label)
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
                setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
            })
            colorRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
            }
            card.addView(colorRow)

            // 4. Fine-Tuning SeekBars
            tiltLabel = TextView(activity).apply {
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            scaleLabel = TextView(activity).apply {
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            offsetYLabel = TextView(activity).apply {
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            intensityLabel = TextView(activity).apply {
                NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }

            tiltSeek = SeekBar(activity).apply {
                max = 60
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val v = (0.15f + progress * 0.01f).coerceIn(CharacterAuraFxSpec.MIN_TILT, CharacterAuraFxSpec.MAX_TILT)
                        if (fromUser && !isBinding) {
                            commitSpecChange(currentSpec.copy(tilt = v), persistAndNotify = false)
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        if (!isBinding) commitSpecChange(currentSpec, persistAndNotify = true)
                    }
                })
            }

            scaleSeek = SeekBar(activity).apply {
                max = 105
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val v = (0.55f + progress * 0.01f).coerceIn(CharacterAuraFxSpec.MIN_RADIUS_SCALE, CharacterAuraFxSpec.MAX_RADIUS_SCALE)
                        if (fromUser && !isBinding) {
                            commitSpecChange(currentSpec.copy(radiusScale = v), persistAndNotify = false)
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        if (!isBinding) commitSpecChange(currentSpec, persistAndNotify = true)
                    }
                })
            }

            offsetYSeek = SeekBar(activity).apply {
                max = 50
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val v = ((progress - 25) * 0.01f).coerceIn(CharacterAuraFxSpec.MIN_ANCHOR_OFFSET_Y, CharacterAuraFxSpec.MAX_ANCHOR_OFFSET_Y)
                        if (fromUser && !isBinding) {
                            commitSpecChange(currentSpec.copy(anchorOffsetY = v), persistAndNotify = false)
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        if (!isBinding) commitSpecChange(currentSpec, persistAndNotify = true)
                    }
                })
            }

            intensitySeek = SeekBar(activity).apply {
                max = 150
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val v = (progress * 0.01f).coerceIn(CharacterAuraFxSpec.MIN_FX_INTENSITY, CharacterAuraFxSpec.MAX_FX_INTENSITY)
                        if (fromUser && !isBinding) {
                            commitSpecChange(currentSpec.copy(fxIntensity = v), persistAndNotify = false)
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        if (!isBinding) commitSpecChange(currentSpec, persistAndNotify = true)
                    }
                })
            }

            card.addView(tiltLabel)
            card.addView(tiltSeek)
            card.addView(scaleLabel)
            card.addView(scaleSeek)
            card.addView(offsetYLabel)
            card.addView(offsetYSeek)
            card.addView(intensityLabel)
            card.addView(intensitySeek)

            // 5. 1-Tap Reset to Character Default Button
            val resetBtn = Button(activity).apply {
                text = activity.getString(R.string.char_aura_btn_reset_default)
                isAllCaps = false
                textSize = 11f
                setTextColor(0xFFB9E5FF.toInt())
                background = NiraUiTokens.makePill(activity, 0xFF102038.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 10)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(36)
                ).apply { topMargin = dp(NiraUiTokens.SP_8) }
                setOnClickListener {
                    handleResetToDefault()
                }
            }
            card.addView(resetBtn)

            refresh()
        }

        private fun updateSliderCaptions(spec: CharacterAuraFxSpec) {
            val tiltPct = (spec.tilt * 100f).roundToInt()
            val scalePct = (spec.radiusScale * 100f).roundToInt()
            val offsetYPct = (spec.anchorOffsetY * 100f).roundToInt()
            val intPct = (spec.fxIntensity * 100f).roundToInt()
            tiltLabel.text = activity.getString(R.string.char_aura_tilt_format, tiltPct)
            scaleLabel.text = activity.getString(R.string.char_aura_scale_format, scalePct)
            offsetYLabel.text = activity.getString(R.string.char_aura_offset_y_format, offsetYPct)
            intensityLabel.text = activity.getString(R.string.char_aura_intensity_format, intPct)
        }

        private fun updateStatusBanner() {
            val overrideTag = if (hasCustomOverride) {
                activity.getString(R.string.char_aura_badge_custom)
            } else {
                activity.getString(R.string.char_aura_badge_default)
            }
            val sigHex = currentSpec.signatureColorHex.uppercase(Locale.US)
            statusSummary.text = "${activeProfile.displayName} • ${styleLabel(activity, currentSpec.auraStyle)} • $sigHex • $overrideTag"
        }

        private fun commitSpecChange(nextSpec: CharacterAuraFxSpec, persistAndNotify: Boolean) {
            val clean = nextSpec.sanitized()
            currentSpec = clean
            hasCustomOverride = true
            updateSliderCaptions(clean)
            updateStatusBanner()
            onAuraChangedLive(clean, true)
            if (persistAndNotify) {
                WallpaperPrefs.setCharAuraFxOverride(activity, activeCharId, clean)
                onAuraCommitted()
            }
        }

        private fun syncSeekBarsFromSpec(spec: CharacterAuraFxSpec) {
            val tProg = ((spec.tilt - 0.15f) * 100f).roundToInt().coerceIn(0, 60)
            val sProg = ((spec.radiusScale - 0.55f) * 100f).roundToInt().coerceIn(0, 105)
            val yProg = ((spec.anchorOffsetY * 100f) + 25f).roundToInt().coerceIn(0, 50)
            val iProg = (spec.fxIntensity * 100f).roundToInt().coerceIn(0, 150)
            if (tiltSeek.progress != tProg) tiltSeek.progress = tProg
            if (scaleSeek.progress != sProg) scaleSeek.progress = sProg
            if (offsetYSeek.progress != yProg) offsetYSeek.progress = yProg
            if (intensitySeek.progress != iProg) intensitySeek.progress = iProg
            updateSliderCaptions(spec)
        }

        private fun handleResetToDefault() {
            if (activity.isFinishing || activity.isDestroyed) return
            WallpaperPrefs.resetCharAuraFxOverride(activity, activeCharId)
            val defaultSpec = activeProfile.defaultAuraFx.sanitized()
            onAuraChangedLive(defaultSpec, false)
            onAuraCommitted()
            refresh()
            Toast.makeText(
                activity,
                activity.getString(R.string.char_aura_toast_reset, activeProfile.displayName),
                Toast.LENGTH_SHORT
            ).show()
        }

        private fun rebuildOptionPills() {
            val activeAccent = currentSpec.signatureArgb()

            profileRow.removeAllViews()
            val profiles = ModularCharacterRegistry.listProfiles(activity).take(4)
            profiles.forEachIndexed { idx: Int, prof: ModularCharacterProfile ->
                val isSelected = prof.characterId.equals(activeCharId, ignoreCase = true)
                val sigColor = prof.defaultAuraFx.signatureArgb()
                val btn = Button(activity).apply {
                    text = prof.displayName
                    isAllCaps = false
                    textSize = 9.8f
                    isSingleLine = true
                    gravity = Gravity.CENTER
                    setTextColor(if (isSelected) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                    typeface = Typeface.create(Typeface.SANS_SERIF, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    background = NiraUiTokens.makePill(
                        activity,
                        if (isSelected) sigColor else 0xFF0E1D33.toInt(),
                        if (isSelected) sigColor else NiraUiTokens.COLOR_BORDER_SUBTLE,
                        10
                    )
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                        if (idx > 0) marginStart = dp(4)
                    }
                    setPadding(dp(3), 0, dp(3), 0)
                    setOnClickListener {
                        if (!isBinding) {
                            onCharacterSelected(prof.characterId)
                        }
                    }
                }
                profileRow.addView(btn)
            }

            styleRow.removeAllViews()
            CharacterAuraFxSpec.ALL_STYLES.forEachIndexed { idx: Int, styleId: String ->
                val isSelected = currentSpec.auraStyle.equals(styleId, ignoreCase = true)
                val btn = Button(activity).apply {
                    text = styleLabel(activity, styleId)
                    isAllCaps = false
                    textSize = 9.5f
                    isSingleLine = true
                    gravity = Gravity.CENTER
                    setTextColor(if (isSelected) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                    typeface = Typeface.create(Typeface.SANS_SERIF, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    background = NiraUiTokens.makePill(
                        activity,
                        if (isSelected) activeAccent else 0xFF0E1D33.toInt(),
                        if (isSelected) activeAccent else NiraUiTokens.COLOR_BORDER_SUBTLE,
                        10
                    )
                    layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                        if (idx > 0) marginStart = dp(4)
                    }
                    setPadding(dp(2), 0, dp(2), 0)
                    setOnClickListener {
                        if (!isBinding) {
                            commitSpecChange(currentSpec.copy(auraStyle = styleId), persistAndNotify = true)
                            rebuildOptionPills()
                        }
                    }
                }
                styleRow.addView(btn)
            }

            colorRow.removeAllViews()
            CharacterAuraFxSpec.ALL_COLOR_MODES.forEachIndexed { idx: Int, modeId: String ->
                val isSelected = currentSpec.colorMode.equals(modeId, ignoreCase = true)
                val btn = Button(activity).apply {
                    text = colorModeLabel(activity, modeId)
                    isAllCaps = false
                    textSize = 9.5f
                    isSingleLine = true
                    gravity = Gravity.CENTER
                    setTextColor(if (isSelected) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                    typeface = Typeface.create(Typeface.SANS_SERIF, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    background = NiraUiTokens.makePill(
                        activity,
                        if (isSelected) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF0E1D33.toInt(),
                        if (isSelected) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                        10
                    )
                    layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                        if (idx > 0) marginStart = dp(4)
                    }
                    setPadding(dp(2), 0, dp(2), 0)
                    setOnClickListener {
                        if (!isBinding) {
                            commitSpecChange(currentSpec.copy(colorMode = modeId), persistAndNotify = true)
                            rebuildOptionPills()
                        }
                    }
                }
                colorRow.addView(btn)
            }
        }

        fun refresh() {
            if (activity.isFinishing || activity.isDestroyed) return
            isBinding = true
            try {
                activeCharId = WallpaperPrefs.getSelectedCharacterId(activity)
                activeProfile = ModularCharacterRegistry.loadProfile(activity, activeCharId)
                val resolved = ModularCharacterRegistry.resolveEffectiveAuraSpec(activity, activeCharId)
                currentSpec = resolved.first
                hasCustomOverride = resolved.second
                syncSeekBarsFromSpec(currentSpec)
                updateStatusBanner()
                rebuildOptionPills()
            } finally {
                isBinding = false
            }
        }
    }

    fun buildCharacterAuraFxCard(
        activity: Activity,
        onCharacterSelected: (String) -> Unit,
        onAuraChangedLive: (CharacterAuraFxSpec, Boolean) -> Unit,
        onAuraCommitted: () -> Unit
    ): UiHandles {
        val controller = CardController(
            activity = activity,
            onCharacterSelected = onCharacterSelected,
            onAuraChangedLive = onAuraChangedLive,
            onAuraCommitted = onAuraCommitted
        )
        return UiHandles(cardView = controller.card, refreshAction = { controller.refresh() })
    }
}
// EOF_VERIFIED: CharacterAuraFxUiBinder.kt
