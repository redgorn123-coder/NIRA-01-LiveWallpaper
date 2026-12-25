package com.nira.livewallpaper.companion.rig

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.nira.livewallpaper.NiraUiTokens
import com.nira.livewallpaper.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * MVP Companion Vault Slot Card & Quick Tune Drawer (Queue 5B • V3.6.1 / VC 32).
 *
 * Design System V2 AMOLED Spec:
 * - True-black AMOLED `#000000` / Surface `#121216` / Elevated `#1C1C24` / Electric Cyan `#4CE0FF`.
 * - Pure Additive card attached into Customize Sheet Tab 0 (`visualTabCards`) from `MainActivity.kt`
 *   with zero edits to locked `CustomizeSheetUiBinder.kt` or `NiraUiTokens.kt`.
 * - 2-column grid displays lightweight `preview.webp` or built-in chibi preview (never full atlas in UI),
 *   `Active` / `Built-in` / `Custom` / `60 FPS Rig` badges, `+ Empty Slot` placeholder for Queue 7/8,
 *   and expandable Quick Tune Drawer (`2.0-4.5 cm` real-time slider, `Hide on Lock Screen`, `Reset Position`).
 * - Strictly 0 hardcoded Thai strings (100% `R.string.*`) and Kotlin 2.2.10 K2 lint compliant.
 */
object CompanionVaultUiBinder {

    private const val COLOR_AMOLED_BG = 0xFF000000.toInt()
    private const val COLOR_SURFACE_CARD = 0xFF121216.toInt()
    private const val COLOR_SURFACE_ELEVATED = 0xFF1C1C24.toInt()
    private const val COLOR_BORDER_MUTED = 0xFF2B2D3A.toInt()
    private const val COLOR_ACCENT_ELECTRIC_CYAN = 0xFF4CE0FF.toInt()
    private const val COLOR_ACCENT_BADGE_BG = 0x294CE0FF
    private const val COLOR_MUTED_BADGE_BG = 0xFF232531.toInt()
    private const val COLOR_TEXT_PRIMARY = 0xFFF4F7FA.toInt()
    private const val COLOR_TEXT_SECONDARY = 0xFF9EA7B8.toInt()
    private const val COLOR_TEXT_DARK = 0xFF061018.toInt()

    private const val SIZE_SLIDER_MIN_MM = 20
    private const val SIZE_SLIDER_MAX_MM = 45

    class UiHandles(
        val cardView: View,
        private val refreshAction: () -> Unit,
        private val releaseAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }

        fun releasePreviews() {
            releaseAction()
        }
    }

    fun buildCompanionVaultCard(
        activity: Activity,
        onToggleChanged: (Boolean) -> Unit,
        onCompanionEquipped: (String) -> Unit,
        onSizeMmChangedLive: (Float) -> Unit,
        onSizeMmCommitted: (Float) -> Unit,
        onHideLockScreenChanged: (Boolean) -> Unit,
        onResetPositionClicked: () -> Unit
    ): UiHandles {
        val controller = VaultCardController(
            activity = activity,
            onToggleChanged = onToggleChanged,
            onCompanionEquipped = onCompanionEquipped,
            onSizeMmChangedLive = onSizeMmChangedLive,
            onSizeMmCommitted = onSizeMmCommitted,
            onHideLockScreenChanged = onHideLockScreenChanged,
            onResetPositionClicked = onResetPositionClicked
        )
        return UiHandles(
            cardView = controller.cardRoot,
            refreshAction = { controller.refresh() },
            releaseAction = { controller.recyclePreviewBitmaps() }
        )
    }

    private class VaultCardController(
        private val activity: Activity,
        private val onToggleChanged: (Boolean) -> Unit,
        private val onCompanionEquipped: (String) -> Unit,
        private val onSizeMmChangedLive: (Float) -> Unit,
        private val onSizeMmCommitted: (Float) -> Unit,
        private val onHideLockScreenChanged: (Boolean) -> Unit,
        private val onResetPositionClicked: () -> Unit
    ) {
        val cardRoot: LinearLayout
        private val masterSwitch: Switch
        private val statusSubtitle: TextView
        private val gridContainer: LinearLayout
        private val quickTuneDrawer: LinearLayout
        private val sizeValueLabel: TextView
        private val sizeSlider: SeekBar
        private val hideLockSwitch: Switch
        private val previewCache = HashMap<String, Bitmap>()

        private var isBinding: Boolean = true
        private var drawerExpanded: Boolean = false

        private fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        private fun makeRoundedBg(fillColor: Int, borderColor: Int, radiusDp: Int): GradientDrawable {
            val gd = GradientDrawable()
            gd.setColor(fillColor)
            gd.cornerRadius = dp(radiusDp).toFloat()
            gd.setStroke(dp(1), borderColor)
            return gd
        }

        init {
            cardRoot = LinearLayout(activity)
            cardRoot.orientation = LinearLayout.VERTICAL
            cardRoot.background = makeRoundedBg(COLOR_SURFACE_CARD, COLOR_BORDER_MUTED, 16)
            cardRoot.setPadding(dp(14), dp(12), dp(14), dp(12))
            val rootLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            rootLp.bottomMargin = dp(10)
            cardRoot.layoutParams = rootLp

            // 1. Header Row: Title + Master Toggle
            val headerRow = LinearLayout(activity)
            headerRow.orientation = LinearLayout.HORIZONTAL
            headerRow.gravity = Gravity.CENTER_VERTICAL
            val headerLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            headerLp.bottomMargin = dp(4)
            headerRow.layoutParams = headerLp

            val titleCol = LinearLayout(activity)
            titleCol.orientation = LinearLayout.VERTICAL
            titleCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

            val titleText = TextView(activity)
            titleText.text = activity.getString(R.string.companion_tab_title)
            titleText.setTextColor(COLOR_TEXT_PRIMARY)
            titleText.textSize = 14f
            titleText.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            titleCol.addView(titleText)

            val toggleCaption = TextView(activity)
            toggleCaption.text = activity.getString(R.string.companion_toggle_title)
            toggleCaption.setTextColor(COLOR_TEXT_SECONDARY)
            toggleCaption.textSize = 11f
            titleCol.addView(toggleCaption)

            masterSwitch = Switch(activity)
            masterSwitch.minHeight = dp(NiraUiTokens.TOUCH_MIN_DP)
            masterSwitch.setOnCheckedChangeListener { _, checked: Boolean ->
                if (isBinding) return@setOnCheckedChangeListener
                CompanionVaultRepository.setEnabled(activity, checked)
                onToggleChanged(checked)
                refresh()
            }

            headerRow.addView(titleCol)
            headerRow.addView(masterSwitch)
            cardRoot.addView(headerRow)

            statusSubtitle = TextView(activity)
            statusSubtitle.setTextColor(COLOR_ACCENT_ELECTRIC_CYAN)
            statusSubtitle.textSize = 10.5f
            statusSubtitle.typeface = Typeface.MONOSPACE
            statusSubtitle.setPadding(0, 0, 0, dp(8))
            cardRoot.addView(statusSubtitle)

            // 2. 2-Column Companion Vault Grid Host
            gridContainer = LinearLayout(activity)
            gridContainer.orientation = LinearLayout.VERTICAL
            val gridLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            gridLp.bottomMargin = dp(8)
            gridContainer.layoutParams = gridLp
            cardRoot.addView(gridContainer)

            // 3. Expandable Quick Tune Drawer (AMOLED Elevated #1C1C24)
            quickTuneDrawer = LinearLayout(activity)
            quickTuneDrawer.orientation = LinearLayout.VERTICAL
            quickTuneDrawer.background = makeRoundedBg(COLOR_SURFACE_ELEVATED, COLOR_ACCENT_ELECTRIC_CYAN, 14)
            quickTuneDrawer.setPadding(dp(12), dp(10), dp(12), dp(10))
            quickTuneDrawer.visibility = View.GONE

            val drawerTitle = TextView(activity)
            drawerTitle.text = activity.getString(R.string.companion_drawer_title)
            drawerTitle.setTextColor(COLOR_ACCENT_ELECTRIC_CYAN)
            drawerTitle.textSize = 12f
            drawerTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            drawerTitle.setPadding(0, 0, 0, dp(6))
            quickTuneDrawer.addView(drawerTitle)

            sizeValueLabel = TextView(activity)
            sizeValueLabel.setTextColor(COLOR_TEXT_PRIMARY)
            sizeValueLabel.textSize = 11.5f
            sizeValueLabel.setPadding(0, 0, 0, dp(4))
            quickTuneDrawer.addView(sizeValueLabel)

            sizeSlider = SeekBar(activity)
            sizeSlider.max = SIZE_SLIDER_MAX_MM - SIZE_SLIDER_MIN_MM
            val sliderLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            sliderLp.bottomMargin = dp(8)
            sizeSlider.layoutParams = sliderLp
            sizeSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val mm = (SIZE_SLIDER_MIN_MM + progress).toFloat()
                    updateSizeLabel(mm)
                    if (!isBinding && fromUser) {
                        CompanionVaultRepository.setSizeMm(activity, mm)
                        onSizeMmChangedLive(mm)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (isBinding) return
                    val mm = (SIZE_SLIDER_MIN_MM + (seekBar?.progress ?: 10)).toFloat()
                    CompanionVaultRepository.setSizeMm(activity, mm)
                    onSizeMmCommitted(mm)
                }
            })
            quickTuneDrawer.addView(sizeSlider)

            val lockRow = LinearLayout(activity)
            lockRow.orientation = LinearLayout.HORIZONTAL
            lockRow.gravity = Gravity.CENTER_VERTICAL
            val lockRowLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lockRowLp.bottomMargin = dp(8)
            lockRow.layoutParams = lockRowLp

            val lockLabel = TextView(activity)
            lockLabel.text = activity.getString(R.string.companion_hide_lockscreen)
            lockLabel.setTextColor(COLOR_TEXT_PRIMARY)
            lockLabel.textSize = 11.5f
            lockLabel.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

            hideLockSwitch = Switch(activity)
            hideLockSwitch.minHeight = dp(NiraUiTokens.TOUCH_MIN_DP)
            hideLockSwitch.setOnCheckedChangeListener { _, checked: Boolean ->
                if (isBinding) return@setOnCheckedChangeListener
                CompanionVaultRepository.setHideOnLockScreen(activity, checked)
                onHideLockScreenChanged(checked)
            }
            lockRow.addView(lockLabel)
            lockRow.addView(hideLockSwitch)
            quickTuneDrawer.addView(lockRow)

            val resetBtn = Button(activity)
            resetBtn.text = activity.getString(R.string.companion_action_reset_pos)
            resetBtn.isAllCaps = false
            resetBtn.textSize = 11.5f
            resetBtn.setTextColor(COLOR_ACCENT_ELECTRIC_CYAN)
            resetBtn.background = makeRoundedBg(COLOR_AMOLED_BG, COLOR_ACCENT_ELECTRIC_CYAN, 10)
            resetBtn.minHeight = dp(42)
            resetBtn.setOnClickListener {
                CompanionVaultRepository.triggerResetPosition(activity)
                onResetPositionClicked()
                Toast.makeText(
                    activity,
                    activity.getString(R.string.companion_toast_reset_pos),
                    Toast.LENGTH_SHORT
                ).show()
            }
            quickTuneDrawer.addView(resetBtn)
            cardRoot.addView(quickTuneDrawer)

            refresh()
        }

        fun refresh() {
            isBinding = true
            val enabled = CompanionVaultRepository.isEnabled(activity)
            val activeId = CompanionVaultRepository.getActiveCompanionId(activity)
            val sizeMm = CompanionVaultRepository.getSizeMm(activity)
            val hideOnLock = CompanionVaultRepository.isHideOnLockScreen(activity)

            if (masterSwitch.isChecked != enabled) {
                masterSwitch.isChecked = enabled
            }
            if (hideLockSwitch.isChecked != hideOnLock) {
                hideLockSwitch.isChecked = hideOnLock
            }
            val sliderProgress = (sizeMm.roundToInt() - SIZE_SLIDER_MIN_MM).coerceIn(0, SIZE_SLIDER_MAX_MM - SIZE_SLIDER_MIN_MM)
            if (sizeSlider.progress != sliderProgress) {
                sizeSlider.progress = sliderProgress
            }
            updateSizeLabel(sizeMm)

            statusSubtitle.text = if (enabled) {
                activity.getString(R.string.companion_status_on_format, activeId, formatCm(sizeMm))
            } else {
                activity.getString(R.string.companion_status_off)
            }
            quickTuneDrawer.visibility = if (drawerExpanded) View.VISIBLE else View.GONE

            rebuildTwoColumnGrid(enabled, activeId)
            isBinding = false
        }

        fun recyclePreviewBitmaps() {
            for ((_, bmp) in previewCache) {
                if (!bmp.isRecycled) bmp.recycle()
            }
            previewCache.clear()
        }

        private fun updateSizeLabel(heightMm: Float) {
            sizeValueLabel.text = activity.getString(R.string.companion_size_label, formatCm(heightMm))
        }

        private fun formatCm(heightMm: Float): String {
            return String.format(Locale.US, "%.1f", heightMm / 10.0f)
        }

        private fun getOrLoadPreview(companionId: String): Bitmap {
            val cached = previewCache[companionId]
            if (cached != null && !cached.isRecycled) return cached
            val loaded = RigAtlasLoader.loadPreviewBitmap(activity, companionId, targetSizePx = 144)
            previewCache[companionId] = loaded
            return loaded
        }

        private fun rebuildTwoColumnGrid(masterEnabled: Boolean, activeId: String) {
            gridContainer.removeAllViews()
            val packs = CompanionVaultRepository.listCompanions(activity)
            // Build pairs for a clean 2-column grid ending with the "+ Empty Slot" Queue 7/8 card
            val totalCells = packs.size + 1
            var idx = 0
            while (idx < totalCells) {
                val row = LinearLayout(activity)
                row.orientation = LinearLayout.HORIZONTAL
                val rowLp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                rowLp.bottomMargin = dp(8)
                row.layoutParams = rowLp

                val leftCell = if (idx < packs.size) {
                    buildCompanionSlotCard(packs[idx], masterEnabled, activeId)
                } else {
                    buildEmptySlotPlaceholderCard()
                }
                val leftLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                leftLp.marginEnd = dp(4)
                leftCell.layoutParams = leftLp
                row.addView(leftCell)

                val rightIdx = idx + 1
                val rightCell: View = if (rightIdx < packs.size) {
                    buildCompanionSlotCard(packs[rightIdx], masterEnabled, activeId)
                } else if (rightIdx == packs.size) {
                    buildEmptySlotPlaceholderCard()
                } else {
                    View(activity)
                }
                val rightLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                rightLp.marginStart = dp(4)
                rightCell.layoutParams = rightLp
                row.addView(rightCell)

                gridContainer.addView(row)
                idx += 2
            }
        }

        private fun buildCompanionSlotCard(
            pack: CompanionPackInfo,
            masterEnabled: Boolean,
            activeId: String
        ): LinearLayout {
            val isEquipped = pack.companionId.equals(activeId, ignoreCase = true)
            val isLiveActive = masterEnabled && isEquipped

            val tile = LinearLayout(activity)
            tile.orientation = LinearLayout.VERTICAL
            tile.background = makeRoundedBg(
                COLOR_SURFACE_ELEVATED,
                if (isLiveActive) COLOR_ACCENT_ELECTRIC_CYAN else COLOR_BORDER_MUTED,
                14
            )
            tile.setPadding(dp(10), dp(10), dp(10), dp(10))

            // Lightweight preview thumbnail (never full atlas!)
            val previewImg = ImageView(activity)
            previewImg.setImageBitmap(getOrLoadPreview(pack.companionId))
            previewImg.scaleType = ImageView.ScaleType.FIT_CENTER
            previewImg.background = makeRoundedBg(COLOR_AMOLED_BG, COLOR_BORDER_MUTED, 10)
            previewImg.setPadding(dp(4), dp(4), dp(4), dp(4))
            val imgLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84))
            imgLp.bottomMargin = dp(6)
            previewImg.layoutParams = imgLp
            tile.addView(previewImg)

            val nameText = TextView(activity)
            nameText.text = pack.displayName
            nameText.setTextColor(COLOR_TEXT_PRIMARY)
            nameText.textSize = 12f
            nameText.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            nameText.isSingleLine = true
            nameText.setPadding(0, 0, 0, dp(4))
            tile.addView(nameText)

            // Badges Row: Active / Built-in or Custom / 60 FPS Rig
            val badgeRow = LinearLayout(activity)
            badgeRow.orientation = LinearLayout.HORIZONTAL
            val badgeRowLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            badgeRowLp.bottomMargin = dp(6)
            badgeRow.layoutParams = badgeRowLp

            if (isLiveActive) {
                badgeRow.addView(
                    makeBadgeChip(
                        activity.getString(R.string.companion_badge_active),
                        COLOR_ACCENT_BADGE_BG,
                        COLOR_ACCENT_ELECTRIC_CYAN
                    )
                )
            }
            badgeRow.addView(
                makeBadgeChip(
                    if (pack.isBuiltIn) {
                        activity.getString(R.string.companion_badge_builtin)
                    } else {
                        activity.getString(R.string.companion_badge_custom)
                    },
                    COLOR_MUTED_BADGE_BG,
                    COLOR_TEXT_SECONDARY
                )
            )
            tile.addView(badgeRow)

            val rigBadge = makeBadgeChip(
                activity.getString(R.string.companion_badge_60fps),
                COLOR_AMOLED_BG,
                COLOR_ACCENT_ELECTRIC_CYAN
            )
            val rigBadgeLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            rigBadgeLp.bottomMargin = dp(8)
            rigBadge.layoutParams = rigBadgeLp
            tile.addView(rigBadge)

            // Action Row: Equip + Tune
            val actionRow = LinearLayout(activity)
            actionRow.orientation = LinearLayout.HORIZONTAL

            val equipBtn = Button(activity)
            equipBtn.text = if (isLiveActive) {
                activity.getString(R.string.companion_badge_active)
            } else {
                activity.getString(R.string.companion_action_equip)
            }
            equipBtn.isAllCaps = false
            equipBtn.textSize = 10.5f
            equipBtn.isSingleLine = true
            equipBtn.setPadding(dp(4), 0, dp(4), 0)
            equipBtn.setTextColor(if (isLiveActive) COLOR_TEXT_DARK else COLOR_TEXT_PRIMARY)
            equipBtn.background = makeRoundedBg(
                if (isLiveActive) COLOR_ACCENT_ELECTRIC_CYAN else COLOR_AMOLED_BG,
                COLOR_ACCENT_ELECTRIC_CYAN,
                8
            )
            val equipLp = LinearLayout.LayoutParams(0, dp(34), 1f)
            equipLp.marginEnd = dp(4)
            equipBtn.layoutParams = equipLp
            equipBtn.setOnClickListener {
                CompanionVaultRepository.setActiveCompanionId(activity, pack.companionId)
                if (!CompanionVaultRepository.isEnabled(activity)) {
                    CompanionVaultRepository.setEnabled(activity, true)
                    onToggleChanged(true)
                }
                onCompanionEquipped(pack.companionId)
                refresh()
            }

            val tuneBtn = Button(activity)
            tuneBtn.text = activity.getString(R.string.companion_action_tune)
            tuneBtn.isAllCaps = false
            tuneBtn.textSize = 10.5f
            tuneBtn.isSingleLine = true
            tuneBtn.setPadding(dp(4), 0, dp(4), 0)
            tuneBtn.setTextColor(COLOR_ACCENT_ELECTRIC_CYAN)
            tuneBtn.background = makeRoundedBg(COLOR_AMOLED_BG, COLOR_BORDER_MUTED, 8)
            val tuneLp = LinearLayout.LayoutParams(0, dp(34), 1f)
            tuneBtn.layoutParams = tuneLp
            tuneBtn.setOnClickListener {
                drawerExpanded = !drawerExpanded
                quickTuneDrawer.visibility = if (drawerExpanded) View.VISIBLE else View.GONE
            }

            actionRow.addView(equipBtn)
            actionRow.addView(tuneBtn)
            tile.addView(actionRow)

            return tile
        }

        private fun buildEmptySlotPlaceholderCard(): LinearLayout {
            val slot = LinearLayout(activity)
            slot.orientation = LinearLayout.VERTICAL
            slot.gravity = Gravity.CENTER
            slot.background = makeRoundedBg(COLOR_AMOLED_BG, COLOR_BORDER_MUTED, 14)
            slot.setPadding(dp(10), dp(14), dp(10), dp(14))

            val plusIcon = TextView(activity)
            plusIcon.text = "+"
            plusIcon.setTextColor(COLOR_ACCENT_ELECTRIC_CYAN)
            plusIcon.textSize = 24f
            plusIcon.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            plusIcon.gravity = Gravity.CENTER
            slot.addView(plusIcon)

            val slotTitle = TextView(activity)
            slotTitle.text = activity.getString(R.string.companion_empty_slot_title)
            slotTitle.setTextColor(COLOR_TEXT_PRIMARY)
            slotTitle.textSize = 11.5f
            slotTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            slotTitle.gravity = Gravity.CENTER
            slotTitle.setPadding(0, dp(4), 0, dp(2))
            slot.addView(slotTitle)

            val slotSub = TextView(activity)
            slotSub.text = activity.getString(R.string.companion_empty_slot_sub)
            slotSub.setTextColor(COLOR_TEXT_SECONDARY)
            slotSub.textSize = 10f
            slotSub.gravity = Gravity.CENTER
            slot.addView(slotSub)

            slot.setOnClickListener {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.companion_empty_slot_toast),
                    Toast.LENGTH_SHORT
                ).show()
            }
            return slot
        }

        private fun makeBadgeChip(label: String, bgColor: Int, textColor: Int): TextView {
            val chip = TextView(activity)
            chip.text = label
            chip.setTextColor(textColor)
            chip.textSize = 9.5f
            chip.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            chip.background = makeRoundedBg(bgColor, COLOR_BORDER_MUTED, 6)
            chip.setPadding(dp(6), dp(2), dp(6), dp(2))
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.marginEnd = dp(4)
            chip.layoutParams = lp
            return chip
        }
    }
}
// EOF_VERIFIED: CompanionVaultUiBinder.kt
