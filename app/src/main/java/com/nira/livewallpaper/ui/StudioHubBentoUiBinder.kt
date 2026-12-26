package com.nira.livewallpaper.ui

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.nira.livewallpaper.R

/**
 * Studio Hub Bento Grid UI Binder (Queue 7A • V3.6.3 / VC 34 — Category 2 Center '+' Tab).
 *
 * - Renders a Design System V2 3-Layer AMOLED Bento Grid with:
 *     1. Photo Studio (3-Tap AI Cutout Local-Only)
 *     2. Video Studio (Media3 Transformer, 0 FFmpeg)
 *     3. 6-Layer Mixer & Procedural GLSL (0 Samplers)
 *     + Reserved "Photo-to-Companion (Coming Soon)" Bento slot
 *     + Direct Live Stage & Customize Sheet shortcut
 * - Strictly 100% R.string.* (0 hardcoded Thai, Custom-only terminology) and Kotlin 2.2.10 K2 lint safe.
 */
object StudioHubBentoUiBinder {

    const val BENTO_CARD_PHOTO = "photo_studio"
    const val BENTO_CARD_VIDEO = "video_studio"
    const val BENTO_CARD_MIXER = "layer_mixer_glsl"
    const val BENTO_CARD_PHOTO_TO_COMPANION = "photo_to_companion_reserved"

    val ALL_BENTO_SLOTS: List<String> = listOf(
        BENTO_CARD_PHOTO,
        BENTO_CARD_VIDEO,
        BENTO_CARD_MIXER,
        BENTO_CARD_PHOTO_TO_COMPANION
    )

    class UiHandles(
        val rootView: View
    )

    fun attachStudioHub(
        activity: Activity,
        parent: LinearLayout,
        onOpenPhotoStudio: () -> Unit,
        onOpenVideoStudio: () -> Unit,
        onOpenMixerGlsl: () -> Unit,
        onOpenLiveStageCustomize: () -> Unit,
        onRequestPhotoToCompanion: () -> Unit = {
            Toast.makeText(
                activity,
                activity.getString(R.string.q7_studio_card_p2c_toast),
                Toast.LENGTH_SHORT
            ).show()
        }
    ): UiHandles {
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        root.addView(
            DesignSystemV2Tokens.createPageHeader(
                context = activity,
                title = activity.getString(R.string.q7_studio_header_title),
                subtitle = activity.getString(R.string.q7_studio_header_subtitle)
            )
        )

        // Bento Hero Card 1: Photo Studio (Full-Width Highlight)
        val photoCard = buildBentoCard(
            activity = activity,
            title = activity.getString(R.string.q7_studio_card_photo_title),
            badge = activity.getString(R.string.q7_studio_card_photo_badge),
            desc = activity.getString(R.string.q7_studio_card_photo_desc),
            ctaLabel = activity.getString(R.string.q7_studio_card_photo_cta),
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
            elevated = true,
            isComingSoon = false,
            onClick = onOpenPhotoStudio
        )
        root.addView(photoCard)

        // Bento Row 2: 2-Column Split (Video Studio + 6-Layer Mixer & GLSL)
        val splitRow = LinearLayout(activity)
        splitRow.orientation = LinearLayout.HORIZONTAL
        val splitLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        splitLp.bottomMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_5_DP)
        splitRow.layoutParams = splitLp

        val videoCard = buildBentoCard(
            activity = activity,
            title = activity.getString(R.string.q7_studio_card_video_title),
            badge = activity.getString(R.string.q7_studio_card_video_badge),
            desc = activity.getString(R.string.q7_studio_card_video_desc),
            ctaLabel = activity.getString(R.string.q7_studio_card_video_cta),
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            elevated = false,
            isComingSoon = false,
            onClick = onOpenVideoStudio
        )
        val videoLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        videoLp.marginEnd = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
        videoCard.layoutParams = videoLp

        val mixerCard = buildBentoCard(
            activity = activity,
            title = activity.getString(R.string.q7_studio_card_mixer_title),
            badge = activity.getString(R.string.q7_studio_card_mixer_badge),
            desc = activity.getString(R.string.q7_studio_card_mixer_desc),
            ctaLabel = activity.getString(R.string.q7_studio_card_mixer_cta),
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_GOLD,
            elevated = false,
            isComingSoon = false,
            onClick = onOpenMixerGlsl
        )
        val mixerLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        mixerCard.layoutParams = mixerLp

        splitRow.addView(videoCard)
        splitRow.addView(mixerCard)
        root.addView(splitRow)

        // Bento Card 4: Actionable "Photo-to-Companion (Coming Soon)" Vote / Feature Request Slot
        val p2cCard = buildBentoCard(
            activity = activity,
            title = activity.getString(R.string.q7_studio_card_p2c_title),
            badge = activity.getString(R.string.q7_studio_card_p2c_badge),
            desc = activity.getString(R.string.q7_studio_card_p2c_desc),
            ctaLabel = activity.getString(R.string.q9a_studio_card_p2c_vote_cta),
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            elevated = false,
            isComingSoon = true,
            onClick = onRequestPhotoToCompanion
        )
        root.addView(p2cCard)

        // Local-Only Privacy Badge + Quick Live Stage & Customize CTA
        val privacyNote = TextView(activity)
        privacyNote.text = activity.getString(R.string.studio_local_only_badge)
        privacyNote.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_SECONDARY)
        privacyNote.textSize = 10.5f
        privacyNote.gravity = Gravity.CENTER
        privacyNote.setPadding(0, DesignSystemV2Tokens.dp(activity, 4), 0, DesignSystemV2Tokens.dp(activity, 10))
        root.addView(privacyNote)

        val stageBtn = Button(activity)
        stageBtn.text = activity.getString(R.string.q7_studio_card_stage_cta)
        stageBtn.isAllCaps = false
        stageBtn.textSize = 12.5f
        stageBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        stageBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        stageBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            radiusDp = 14,
            strokeDp = 1
        )
        stageBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.TOUCH_TARGET_MIN_DP)
        )
        stageBtn.setOnClickListener { onOpenLiveStageCustomize() }
        root.addView(stageBtn)

        parent.addView(root)
        return UiHandles(root)
    }

    private fun buildBentoCard(
        activity: Activity,
        title: String,
        badge: String,
        desc: String,
        ctaLabel: String,
        accentArgb: Int,
        elevated: Boolean,
        isComingSoon: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        val card = LinearLayout(activity)
        card.orientation = LinearLayout.VERTICAL
        val fillArgb = if (elevated) DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED else DesignSystemV2Tokens.COLOR_SURFACE_1
        val borderArgb = if (isComingSoon) DesignSystemV2Tokens.COLOR_BORDER_SUBTLE else accentArgb
        card.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = fillArgb,
            borderArgb = borderArgb,
            radiusDp = DesignSystemV2Tokens.RADIUS_CARD_DP,
            strokeDp = 1
        )
        val pad = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_2_DP)
        card.setPadding(pad, pad, pad, pad)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_5_DP)
        card.layoutParams = lp

        val chip = DesignSystemV2Tokens.createBadgeChip(
            context = activity,
            label = badge,
            bgArgb = DesignSystemV2Tokens.COLOR_BASE_AMOLED,
            textArgb = accentArgb
        )
        val chipLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        chipLp.bottomMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
        chip.layoutParams = chipLp
        card.addView(chip)

        val titleTv = TextView(activity)
        titleTv.text = title
        titleTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        titleTv.textSize = 14.5f
        titleTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        card.addView(titleTv)

        val descTv = TextView(activity)
        descTv.text = desc
        descTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_SECONDARY)
        descTv.textSize = 11f
        descTv.setPadding(0, DesignSystemV2Tokens.dp(activity, 4), 0, DesignSystemV2Tokens.dp(activity, 10))
        descTv.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
        card.addView(descTv)

        val cta = Button(activity)
        cta.text = ctaLabel
        cta.isAllCaps = false
        cta.textSize = 11.5f
        cta.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        cta.setTextColor(
            if (isComingSoon) DesignSystemV2Tokens.COLOR_TEXT_SECONDARY else DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT
        )
        cta.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = if (isComingSoon) DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED else accentArgb,
            borderArgb = if (isComingSoon) DesignSystemV2Tokens.COLOR_BORDER_SUBTLE else accentArgb,
            radiusDp = 12,
            strokeDp = 1
        )
        cta.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 38)
        )
        cta.setOnClickListener { onClick() }
        card.addView(cta)

        card.setOnClickListener { onClick() }
        return card
    }
}
// EOF_VERIFIED: StudioHubBentoUiBinder.kt
