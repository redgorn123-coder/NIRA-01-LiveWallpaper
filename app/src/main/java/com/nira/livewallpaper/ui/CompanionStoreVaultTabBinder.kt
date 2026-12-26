package com.nira.livewallpaper.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Typeface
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
import com.nira.livewallpaper.R
import com.nira.livewallpaper.companion.rig.CompanionPackInfo
import com.nira.livewallpaper.companion.rig.CompanionVaultRepository
import com.nira.livewallpaper.companion.rig.RigAtlasLoader
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Mini Companion Store & Library Vault Tab Binder (Queue 7A • V3.6.3 / VC 34).
 *
 * - Pure Additive UI binder using read-only `CompanionVaultRepository` & `RigAtlasLoader`
 *   (zero edits to `companion.rig` package, `ModularStageRenderer.kt`, or `NiraWallpaperService.kt`).
 * - Store sub-tab: Showcases built-in `nira_chibi_01` + R2 downloadable companion catalog slot.
 * - Library / Custom Vault sub-tab: Implements all 4 Quick Actions:
 *     1. Toggle ON/OFF
 *     2. Size tune slider (20-45 mm, tagged `TAG_NO_SWIPE_INTERCEPT` so swipe never hijacks it)
 *     3. Test animation/pose on Live Stage
 *     4. Delete downloaded packs (strictly delete-protecting built-in `nira_chibi_01`)
 * - Strictly 0 hardcoded Thai characters, Custom-only terminology, and Kotlin 2.2.10 K2 lint compliant.
 */
object CompanionStoreVaultTabBinder {

    const val SIZE_MIN_MM = 20
    const val SIZE_MAX_MM = 45
    const val BUILTIN_PROTECTED_ID = RigAtlasLoader.BUILTIN_COMPANION_ID

    enum class QuickAction {
        TOGGLE_ON_OFF,
        SIZE_TUNE_MM,
        TEST_ANIMATION_POSE,
        DELETE_DOWNLOADED_PACK
    }

    val VAULT_QUICK_ACTIONS: List<QuickAction> = listOf(
        QuickAction.TOGGLE_ON_OFF,
        QuickAction.SIZE_TUNE_MM,
        QuickAction.TEST_ANIMATION_POSE,
        QuickAction.DELETE_DOWNLOADED_PACK
    )

    /**
     * Pure-JVM delete-protection guard: built-in `nira_chibi_01` and invalid IDs
     * are permanently locked against deletion.
     */
    fun canDeleteCompanionPack(companionId: String): Boolean {
        val clean = companionId.trim()
        if (!RigAtlasLoader.isValidCompanionId(clean)) return false
        return !CompanionVaultRepository.isBuiltInProtected(clean)
    }

    class UiHandles(
        val rootView: View,
        private val refreshAction: () -> Unit,
        private val releaseAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }

        fun release() {
            releaseAction()
        }
    }

    /**
     * Attaches the Store -> "Mini Companions" sub-tab view.
     */
    fun attachStoreCompanionsTab(
        activity: Activity,
        parent: LinearLayout,
        onToggleChanged: (Boolean) -> Unit,
        onCompanionEquipped: (String) -> Unit,
        onTestCompanionPose: () -> Unit
    ): UiHandles {
        val controller = CompanionTabController(
            activity = activity,
            isStoreMode = true,
            onToggleChanged = onToggleChanged,
            onCompanionEquipped = onCompanionEquipped,
            onSizeMmChangedLive = {},
            onSizeMmCommitted = {},
            onTestCompanionPose = onTestCompanionPose,
            onPackDeleted = {}
        )
        parent.addView(controller.rootLayout)
        controller.refresh()
        return UiHandles(
            rootView = controller.rootLayout,
            refreshAction = { controller.refresh() },
            releaseAction = { controller.releaseBitmaps() }
        )
    }

    /**
     * Attaches the Library (Custom Vault) -> "Companions" sub-tab view with all 4 Quick Actions.
     */
    fun attachVaultCompanionsTab(
        activity: Activity,
        parent: LinearLayout,
        onToggleChanged: (Boolean) -> Unit,
        onCompanionEquipped: (String) -> Unit,
        onSizeMmChangedLive: (Float) -> Unit,
        onSizeMmCommitted: (Float) -> Unit,
        onTestCompanionPose: () -> Unit,
        onPackDeleted: (String) -> Unit
    ): UiHandles {
        val controller = CompanionTabController(
            activity = activity,
            isStoreMode = false,
            onToggleChanged = onToggleChanged,
            onCompanionEquipped = onCompanionEquipped,
            onSizeMmChangedLive = onSizeMmChangedLive,
            onSizeMmCommitted = onSizeMmCommitted,
            onTestCompanionPose = onTestCompanionPose,
            onPackDeleted = onPackDeleted
        )
        parent.addView(controller.rootLayout)
        controller.refresh()
        return UiHandles(
            rootView = controller.rootLayout,
            refreshAction = { controller.refresh() },
            releaseAction = { controller.releaseBitmaps() }
        )
    }

    private class CompanionTabController(
        private val activity: Activity,
        private val isStoreMode: Boolean,
        private val onToggleChanged: (Boolean) -> Unit,
        private val onCompanionEquipped: (String) -> Unit,
        private val onSizeMmChangedLive: (Float) -> Unit,
        private val onSizeMmCommitted: (Float) -> Unit,
        private val onTestCompanionPose: () -> Unit,
        private val onPackDeleted: (String) -> Unit
    ) {
        val rootLayout: LinearLayout
        private val masterSwitch: Switch
        private val sizeLabel: TextView
        private val sizeSeekBar: SeekBar
        private val listContainer: LinearLayout
        private val previewCache = HashMap<String, Bitmap>()
        private var isBinding: Boolean = true

        init {
            rootLayout = LinearLayout(activity)
            rootLayout.orientation = LinearLayout.VERTICAL
            rootLayout.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )

            // Header
            rootLayout.addView(
                DesignSystemV2Tokens.createPageHeader(
                    context = activity,
                    title = activity.getString(
                        if (isStoreMode) R.string.q7_comp_store_title else R.string.q7_comp_vault_title
                    ),
                    subtitle = activity.getString(
                        if (isStoreMode) R.string.q7_comp_store_subtitle else R.string.q7_comp_vault_subtitle
                    )
                )
            )

            // Quick Actions Card (Action 1: Toggle ON/OFF, Action 2: Size Tune, Action 3: Test Pose)
            val controlsCard = DesignSystemV2Tokens.createInsetGroupedCard(
                context = activity,
                elevated = true
            )

            val toggleRow = LinearLayout(activity)
            toggleRow.orientation = LinearLayout.HORIZONTAL
            toggleRow.gravity = Gravity.CENTER_VERTICAL
            val toggleLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            toggleLp.bottomMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
            toggleRow.layoutParams = toggleLp

            val toggleTitle = TextView(activity)
            toggleTitle.text = activity.getString(R.string.q7_comp_action_toggle)
            toggleTitle.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
            toggleTitle.textSize = 13f
            toggleTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            toggleTitle.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

            masterSwitch = Switch(activity)
            masterSwitch.minimumHeight = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.TOUCH_TARGET_MIN_DP)
            masterSwitch.setOnCheckedChangeListener { _, checked: Boolean ->
                if (isBinding) return@setOnCheckedChangeListener
                CompanionVaultRepository.setEnabled(activity, checked)
                onToggleChanged(checked)
                refresh()
            }
            toggleRow.addView(toggleTitle)
            toggleRow.addView(masterSwitch)
            controlsCard.addView(toggleRow)

            sizeLabel = TextView(activity)
            sizeLabel.setTextColor(DesignSystemV2Tokens.COLOR_ACCENT_CYAN)
            sizeLabel.textSize = 11.5f
            sizeLabel.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            sizeLabel.setPadding(0, DesignSystemV2Tokens.dp(activity, 2), 0, DesignSystemV2Tokens.dp(activity, 4))

            sizeSeekBar = SeekBar(activity)
            sizeSeekBar.max = SIZE_MAX_MM - SIZE_MIN_MM
            sizeSeekBar.tag = DesignSystemV2Tokens.TAG_NO_SWIPE_INTERCEPT
            sizeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val mm = (SIZE_MIN_MM + progress).coerceIn(SIZE_MIN_MM, SIZE_MAX_MM)
                    updateSizeLabelText(mm)
                    if (fromUser && !isBinding) {
                        CompanionVaultRepository.setSizeMm(activity, mm.toFloat())
                        onSizeMmChangedLive(mm.toFloat())
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val mm = (SIZE_MIN_MM + (seekBar?.progress ?: 10)).coerceIn(SIZE_MIN_MM, SIZE_MAX_MM)
                    CompanionVaultRepository.setSizeMm(activity, mm.toFloat())
                    onSizeMmCommitted(mm.toFloat())
                }
            })

            if (!isStoreMode) {
                controlsCard.addView(sizeLabel)
                controlsCard.addView(sizeSeekBar)
            }

            val testPoseBtn = Button(activity)
            testPoseBtn.text = activity.getString(R.string.q7_comp_action_test_pose)
            testPoseBtn.isAllCaps = false
            testPoseBtn.textSize = 12f
            testPoseBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            testPoseBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
            testPoseBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                context = activity,
                fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                radiusDp = 12,
                strokeDp = 1
            )
            val testLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                DesignSystemV2Tokens.dp(activity, 40)
            )
            testLp.topMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
            testPoseBtn.layoutParams = testLp
            testPoseBtn.setOnClickListener {
                if (!CompanionVaultRepository.isEnabled(activity)) {
                    CompanionVaultRepository.setEnabled(activity, true)
                    onToggleChanged(true)
                }
                Toast.makeText(
                    activity,
                    activity.getString(R.string.q7_comp_toast_test_pose),
                    Toast.LENGTH_SHORT
                ).show()
                onTestCompanionPose()
                refresh()
            }
            controlsCard.addView(testPoseBtn)
            rootLayout.addView(controlsCard)

            // Installed / Store Companion Packs List
            listContainer = LinearLayout(activity)
            listContainer.orientation = LinearLayout.VERTICAL
            listContainer.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            rootLayout.addView(listContainer)

            if (isStoreMode) {
                val comingCard = DesignSystemV2Tokens.createInsetGroupedCard(
                    context = activity,
                    subtitle = activity.getString(R.string.q7_comp_store_coming_slot),
                    elevated = false
                )
                rootLayout.addView(comingCard)
            }
        }

        private fun updateSizeLabelText(mm: Int) {
            val cm = mm / 10f
            sizeLabel.text = activity.getString(R.string.q7_comp_action_size_format, cm, mm)
        }

        private fun getOrLoadPreview(companionId: String): Bitmap {
            val existing = previewCache[companionId]
            if (existing != null && !existing.isRecycled) return existing
            val loaded = RigAtlasLoader.loadPreviewBitmap(activity, companionId, 160)
            previewCache[companionId] = loaded
            return loaded
        }

        fun refresh() {
            if (activity.isFinishing || activity.isDestroyed) return
            isBinding = true
            try {
                val enabled = CompanionVaultRepository.isEnabled(activity)
                val activeId = CompanionVaultRepository.getActiveCompanionId(activity)
                val sizeMm = CompanionVaultRepository.getSizeMm(activity).roundToInt().coerceIn(SIZE_MIN_MM, SIZE_MAX_MM)
                masterSwitch.isChecked = enabled
                sizeSeekBar.progress = sizeMm - SIZE_MIN_MM
                updateSizeLabelText(sizeMm)

                listContainer.removeAllViews()
                val packs = CompanionVaultRepository.listCompanions(activity)
                for (pack in packs) {
                    listContainer.addView(buildPackCard(pack, activeId))
                }
            } finally {
                isBinding = false
            }
        }

        private fun buildPackCard(pack: CompanionPackInfo, activeId: String): LinearLayout {
            val isActive = pack.companionId.equals(activeId, ignoreCase = true)
            val isProtected = !canDeleteCompanionPack(pack.companionId)
            val card = DesignSystemV2Tokens.createInsetGroupedCard(
                context = activity,
                elevated = isActive
            )
            if (isActive) {
                card.background = DesignSystemV2Tokens.makeRoundedSurface(
                    context = activity,
                    fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                    borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                    radiusDp = DesignSystemV2Tokens.RADIUS_CARD_DP,
                    strokeDp = 1
                )
            }

            val topRow = LinearLayout(activity)
            topRow.orientation = LinearLayout.HORIZONTAL
            topRow.gravity = Gravity.CENTER_VERTICAL

            val thumb = ImageView(activity)
            val thumbSize = DesignSystemV2Tokens.dp(activity, 64)
            val thumbLp = LinearLayout.LayoutParams(thumbSize, thumbSize)
            thumbLp.marginEnd = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_5_DP)
            thumb.layoutParams = thumbLp
            thumb.scaleType = ImageView.ScaleType.FIT_CENTER
            thumb.background = DesignSystemV2Tokens.makeRoundedSurface(
                context = activity,
                fillArgb = DesignSystemV2Tokens.COLOR_BASE_AMOLED,
                borderArgb = DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
                radiusDp = 12,
                strokeDp = 1
            )
            thumb.setPadding(
                DesignSystemV2Tokens.dp(activity, 4),
                DesignSystemV2Tokens.dp(activity, 4),
                DesignSystemV2Tokens.dp(activity, 4),
                DesignSystemV2Tokens.dp(activity, 4)
            )
            thumb.setImageBitmap(getOrLoadPreview(pack.companionId))

            val metaCol = LinearLayout(activity)
            metaCol.orientation = LinearLayout.VERTICAL
            metaCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

            val nameTv = TextView(activity)
            nameTv.text = pack.displayName
            nameTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
            nameTv.textSize = 14f
            nameTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            metaCol.addView(nameTv)

            val idTv = TextView(activity)
            idTv.text = pack.companionId
            idTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_MUTED)
            idTv.textSize = 10.5f
            idTv.typeface = Typeface.MONOSPACE
            idTv.setPadding(0, DesignSystemV2Tokens.dp(activity, 1), 0, DesignSystemV2Tokens.dp(activity, 6))
            metaCol.addView(idTv)

            val badgeRow = LinearLayout(activity)
            badgeRow.orientation = LinearLayout.HORIZONTAL
            badgeRow.gravity = Gravity.CENTER_VERTICAL

            val sourceChip = DesignSystemV2Tokens.createBadgeChip(
                context = activity,
                label = activity.getString(
                    if (isProtected) R.string.q7_comp_badge_builtin else R.string.q7_comp_badge_downloaded
                ),
                bgArgb = DesignSystemV2Tokens.COLOR_BASE_AMOLED,
                textArgb = if (isProtected) DesignSystemV2Tokens.COLOR_ACCENT_GOLD else DesignSystemV2Tokens.COLOR_ACCENT_EMERALD
            )
            val srcLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            srcLp.marginEnd = DesignSystemV2Tokens.dp(activity, 6)
            sourceChip.layoutParams = srcLp
            badgeRow.addView(sourceChip)

            val rigChip = DesignSystemV2Tokens.createBadgeChip(
                context = activity,
                label = activity.getString(if (isActive) R.string.q7_comp_badge_active else R.string.q7_comp_badge_60fps),
                bgArgb = DesignSystemV2Tokens.COLOR_BASE_AMOLED,
                textArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN
            )
            badgeRow.addView(rigChip)
            metaCol.addView(badgeRow)

            topRow.addView(thumb)
            topRow.addView(metaCol)
            card.addView(topRow)

            // Action Row: Equip + Action 4 (Delete Downloaded Pack / Protected Lock)
            val btnRow = LinearLayout(activity)
            btnRow.orientation = LinearLayout.HORIZONTAL
            val btnRowLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            btnRowLp.topMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_5_DP)
            btnRow.layoutParams = btnRowLp

            val equipBtn = Button(activity)
            equipBtn.text = activity.getString(
                if (isActive) R.string.q7_comp_action_equipped else R.string.q7_comp_action_equip
            )
            equipBtn.isAllCaps = false
            equipBtn.textSize = 11.5f
            equipBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            equipBtn.setTextColor(
                if (isActive) DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT else DesignSystemV2Tokens.COLOR_TEXT_PRIMARY
            )
            equipBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                context = activity,
                fillArgb = if (isActive) DesignSystemV2Tokens.COLOR_ACCENT_EMERALD else DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                borderArgb = if (isActive) DesignSystemV2Tokens.COLOR_ACCENT_EMERALD else DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                radiusDp = 12,
                strokeDp = 1
            )
            val equipLp = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1f)
            if (!isStoreMode) {
                equipLp.marginEnd = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
            }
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
            btnRow.addView(equipBtn)

            if (!isStoreMode) {
                val delBtn = Button(activity)
                delBtn.text = activity.getString(
                    if (isProtected) R.string.q7_comp_action_protected else R.string.q7_comp_action_delete
                )
                delBtn.isAllCaps = false
                delBtn.textSize = 11.5f
                delBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                delBtn.setTextColor(
                    if (isProtected) DesignSystemV2Tokens.COLOR_TEXT_MUTED else DesignSystemV2Tokens.COLOR_ACCENT_DANGER
                )
                delBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
                    context = activity,
                    fillArgb = DesignSystemV2Tokens.COLOR_BASE_AMOLED,
                    borderArgb = if (isProtected) DesignSystemV2Tokens.COLOR_BORDER_SUBTLE else DesignSystemV2Tokens.COLOR_ACCENT_DANGER,
                    radiusDp = 12,
                    strokeDp = 1
                )
                delBtn.layoutParams = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1f)
                delBtn.setOnClickListener {
                    if (isProtected) {
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.q7_comp_toast_protected),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        confirmDeletePack(pack)
                    }
                }
                btnRow.addView(delBtn)
            }

            card.addView(btnRow)
            return card
        }

        private fun confirmDeletePack(pack: CompanionPackInfo) {
            if (!canDeleteCompanionPack(pack.companionId)) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.q7_comp_toast_protected),
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.q7_comp_delete_confirm_title))
                .setMessage(activity.getString(R.string.q7_comp_delete_confirm_body, pack.displayName))
                .setNegativeButton(activity.getString(R.string.common_cancel), null)
                .setPositiveButton(activity.getString(R.string.q7_comp_action_delete)) { _, _ ->
                    val deleted = CompanionVaultRepository.deleteCompanionPack(activity, pack.companionId)
                    if (deleted) {
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.q7_comp_toast_deleted_format, pack.displayName),
                            Toast.LENGTH_SHORT
                        ).show()
                        onPackDeleted(pack.companionId)
                        refresh()
                    } else {
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.q7_comp_toast_delete_failed),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .show()
        }

        fun releaseBitmaps() {
            for (bmp in previewCache.values) {
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Throwable) {
                }
            }
            previewCache.clear()
        }
    }
}
// EOF_VERIFIED: CompanionStoreVaultTabBinder.kt
