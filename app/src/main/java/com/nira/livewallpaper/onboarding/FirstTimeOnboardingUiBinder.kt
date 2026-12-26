package com.nira.livewallpaper.onboarding

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.nira.livewallpaper.R
import com.nira.livewallpaper.WallpaperPrefs
import com.nira.livewallpaper.ui.DesignSystemV2Tokens

/**
 * First-Time Onboarding 30s Binder (Queue 7B • V3.6.4 / VC 35).
 *
 * - Shown ONLY on fresh first launch (`KEY_ONBOARDING_COMPLETED == false`) and re-openable
 *   anytime from System Settings (`ProfileSettingsV2UiBinder`).
 * - 3 starter directions: Minimal AMOLED, 2.5D Character, and Mini Companion 30 mm.
 * - Zero login required, 1-tap Skip, and strictly Local-Only prefs (excluded from Firestore).
 */
object FirstTimeOnboardingUiBinder {

    const val STYLE_MINIMAL_AMOLED = "minimal_amoled"
    const val STYLE_CHARACTER_25D = "25d_character"
    const val STYLE_MINI_COMPANION_30MM = "mini_companion_30mm"

    enum class StarterDirection(
        val prefKey: String,
        val titleResId: Int,
        val descResId: Int,
        val accentArgb: Int
    ) {
        MINIMAL_AMOLED(
            prefKey = STYLE_MINIMAL_AMOLED,
            titleResId = R.string.q7b_onboard_style_amoled_title,
            descResId = R.string.q7b_onboard_style_amoled_desc,
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD
        ),
        CHARACTER_25D(
            prefKey = STYLE_CHARACTER_25D,
            titleResId = R.string.q7b_onboard_style_25d_title,
            descResId = R.string.q7b_onboard_style_25d_desc,
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN
        ),
        MINI_COMPANION_30MM(
            prefKey = STYLE_MINI_COMPANION_30MM,
            titleResId = R.string.q7b_onboard_style_companion_title,
            descResId = R.string.q7b_onboard_style_companion_desc,
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD
        )
    }

    val ALL_STARTER_DIRECTIONS: List<StarterDirection> = listOf(
        StarterDirection.MINIMAL_AMOLED,
        StarterDirection.CHARACTER_25D,
        StarterDirection.MINI_COMPANION_30MM
    )

    /**
     * Pure-JVM resolver mapping stored preference string to StarterDirection with safe fallback.
     */
    fun resolveDirectionByKey(rawKey: String?): StarterDirection {
        val clean = rawKey?.trim()?.lowercase().orEmpty()
        for (dir in ALL_STARTER_DIRECTIONS) {
            if (dir.prefKey == clean) return dir
        }
        return StarterDirection.CHARACTER_25D
    }

    fun shouldShowOnLaunch(onboardingCompleted: Boolean): Boolean {
        return !onboardingCompleted
    }

    /**
     * Opens the 2-3 tap 30-second Setup Guide dialog.
     * Supports immediate live preview/apply, optional Set Live Wallpaper CTA, and 1-tap Skip.
     */
    fun showOnboardingDialog(
        activity: Activity,
        onApplyDirection: (StarterDirection) -> Unit,
        onSetLiveWallpaperClick: () -> Unit,
        onFinished: () -> Unit = {}
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val appCtx = activity.applicationContext
        var selectedDirection = resolveDirectionByKey(WallpaperPrefs.getOnboardingStyle(appCtx))

        val scroll = ScrollView(activity)
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        val pad = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_2_DP)
        root.setPadding(pad, pad, pad, pad)
        root.setBackgroundColor(DesignSystemV2Tokens.COLOR_BASE_AMOLED)

        val badgeTv = TextView(activity)
        badgeTv.text = activity.getString(R.string.q7b_onboard_step_badge)
        badgeTv.setTextColor(DesignSystemV2Tokens.COLOR_ACCENT_CYAN)
        badgeTv.textSize = 10f
        badgeTv.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        badgeTv.setPadding(0, 0, 0, DesignSystemV2Tokens.dp(activity, 4))
        root.addView(badgeTv)

        val titleTv = TextView(activity)
        titleTv.text = activity.getString(R.string.q7b_onboard_title)
        titleTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        titleTv.textSize = 18f
        titleTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        root.addView(titleTv)

        val subTv = TextView(activity)
        subTv.text = activity.getString(R.string.q7b_onboard_subtitle)
        subTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_SECONDARY)
        subTv.textSize = 11.5f
        subTv.setPadding(0, DesignSystemV2Tokens.dp(activity, 4), 0, DesignSystemV2Tokens.dp(activity, 14))
        root.addView(subTv)

        val cardViews = ArrayList<Pair<StarterDirection, LinearLayout>>(ALL_STARTER_DIRECTIONS.size)
        val refreshSelectionVisuals: () -> Unit = {
            for ((dir, cardLayout) in cardViews) {
                val isSelected = (dir == selectedDirection)
                cardLayout.background = DesignSystemV2Tokens.makeRoundedSurface(
                    context = activity,
                    fillArgb = if (isSelected) DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED else DesignSystemV2Tokens.COLOR_SURFACE_1,
                    borderArgb = if (isSelected) dir.accentArgb else DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
                    radiusDp = DesignSystemV2Tokens.RADIUS_CARD_DP,
                    strokeDp = if (isSelected) 2 else 1
                )
            }
        }

        for (dir in ALL_STARTER_DIRECTIONS) {
            val card = DesignSystemV2Tokens.createInsetGroupedCard(
                context = activity,
                title = activity.getString(dir.titleResId),
                subtitle = activity.getString(dir.descResId),
                elevated = (dir == selectedDirection)
            )
            card.isClickable = true
            card.isFocusable = true
            card.setOnClickListener {
                selectedDirection = dir
                refreshSelectionVisuals()
            }
            cardViews.add(dir to card)
            root.addView(card)
        }
        refreshSelectionVisuals()

        var dialogRef: AlertDialog? = null

        val applyBtn = Button(activity)
        applyBtn.text = activity.getString(R.string.q7b_onboard_btn_apply_preview)
        applyBtn.isAllCaps = false
        applyBtn.textSize = 12.5f
        applyBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        applyBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
        applyBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            radiusDp = 14,
            strokeDp = 1
        )
        val applyLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 42)
        )
        applyLp.topMargin = DesignSystemV2Tokens.dp(activity, 4)
        applyLp.bottomMargin = DesignSystemV2Tokens.dp(activity, 8)
        applyBtn.layoutParams = applyLp
        applyBtn.setOnClickListener {
            WallpaperPrefs.setOnboardingStyle(appCtx, selectedDirection.prefKey)
            WallpaperPrefs.setOnboardingCompleted(appCtx, true)
            onApplyDirection(selectedDirection)
            Toast.makeText(
                activity,
                activity.getString(
                    R.string.q7b_onboard_applied_toast,
                    activity.getString(selectedDirection.titleResId)
                ),
                Toast.LENGTH_SHORT
            ).show()
            dialogRef?.dismiss()
            onFinished()
        }
        root.addView(applyBtn)

        val secondaryRow = LinearLayout(activity)
        secondaryRow.orientation = LinearLayout.HORIZONTAL
        secondaryRow.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val setWpBtn = Button(activity)
        setWpBtn.text = activity.getString(R.string.q7b_onboard_btn_set_wallpaper)
        setWpBtn.isAllCaps = false
        setWpBtn.textSize = 11.5f
        setWpBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        setWpBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        setWpBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
            radiusDp = 12,
            strokeDp = 1
        )
        val setWpLp = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 1.2f)
        setWpLp.marginEnd = DesignSystemV2Tokens.dp(activity, 6)
        setWpBtn.layoutParams = setWpLp
        setWpBtn.setOnClickListener {
            WallpaperPrefs.setOnboardingStyle(appCtx, selectedDirection.prefKey)
            WallpaperPrefs.setOnboardingCompleted(appCtx, true)
            onApplyDirection(selectedDirection)
            dialogRef?.dismiss()
            onSetLiveWallpaperClick()
            onFinished()
        }

        val skipBtn = Button(activity)
        skipBtn.text = activity.getString(R.string.q7b_onboard_btn_skip)
        skipBtn.isAllCaps = false
        skipBtn.textSize = 11.5f
        skipBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_SECONDARY)
        skipBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_1,
            borderArgb = DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
            radiusDp = 12,
            strokeDp = 1
        )
        skipBtn.layoutParams = LinearLayout.LayoutParams(0, DesignSystemV2Tokens.dp(activity, 38), 0.9f)
        skipBtn.setOnClickListener {
            WallpaperPrefs.setOnboardingCompleted(appCtx, true)
            dialogRef?.dismiss()
            onFinished()
        }

        secondaryRow.addView(setWpBtn)
        secondaryRow.addView(skipBtn)
        root.addView(secondaryRow)

        scroll.addView(root)
        val dialog = AlertDialog.Builder(activity)
            .setView(scroll)
            .setCancelable(true)
            .create()
        dialog.setOnCancelListener {
            WallpaperPrefs.setOnboardingCompleted(appCtx, true)
            onFinished()
        }
        dialogRef = dialog
        try {
            dialog.show()
        } catch (_: Throwable) {
        }
    }
}
// EOF_VERIFIED: FirstTimeOnboardingUiBinder.kt
