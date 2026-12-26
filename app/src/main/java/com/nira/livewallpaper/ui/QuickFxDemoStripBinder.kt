package com.nira.livewallpaper.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.nira.livewallpaper.R

/**
 * Queue 9A Quick Win 3 (V3.7.1 / VC 37) — 1-Tap Live FX Demo Strip on Preview Stage.
 *
 * Compact vertical 3-icon glass strip anchored to the right edge of the Live Preview stage:
 *   1. Charge Demo (ephemeral 4s charging surge preview; auto-reverts to real battery)
 *   2. Rain Demo (ephemeral preview toggle; restores prior weather state cleanly on off/pause)
 *   3. Mini Companion Toggle (clean 1-tap show/hide without disturbing VIDEO FAST default)
 *
 * Strictly 100% R.string.* (0 hardcoded Thai, 0 banned acronym) & Kotlin 2.2.10 K2 lint safe.
 */
object QuickFxDemoStripBinder {

    const val ACTION_CHARGE_DEMO = "charge_demo"
    const val ACTION_RAIN_DEMO = "rain_demo"
    const val ACTION_COMPANION_TOGGLE = "companion_toggle"

    val ALL_DEMO_ACTIONS: List<String> = listOf(
        ACTION_CHARGE_DEMO,
        ACTION_RAIN_DEMO,
        ACTION_COMPANION_TOGGLE
    )

    const val CHARGE_DEMO_DURATION_MS = 4_000L

    class StripHandles(
        val stripContainer: LinearLayout,
        private val updateStateAction: (chargeActive: Boolean, rainActive: Boolean, companionActive: Boolean) -> Unit
    ) {
        fun updateStates(chargeActive: Boolean, rainActive: Boolean, companionActive: Boolean) {
            updateStateAction(chargeActive, rainActive, companionActive)
        }
    }

    fun buildLiveFxDemoStrip(
        context: Context,
        onChargeDemoClick: () -> Unit,
        onRainDemoClick: () -> Unit,
        onCompanionToggleClick: () -> Unit
    ): StripHandles {
        val strip = LinearLayout(context)
        strip.orientation = LinearLayout.VERTICAL
        strip.gravity = Gravity.CENTER_HORIZONTAL
        strip.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = context,
            fillArgb = 0xCC060C18.toInt(),
            borderArgb = DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
            radiusDp = 22,
            strokeDp = 1
        )
        val pad = DesignSystemV2Tokens.dp(context, 5)
        strip.setPadding(pad, pad, pad, pad)
        val stripLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.END or Gravity.CENTER_VERTICAL
        )
        stripLp.rightMargin = DesignSystemV2Tokens.dp(context, 10)
        strip.layoutParams = stripLp

        val btnSize = DesignSystemV2Tokens.dp(context, 38)
        val gapPx = DesignSystemV2Tokens.dp(context, 6)

        fun makeDemoButton(
            glyph: String,
            contentDescResId: Int,
            addBottomMargin: Boolean,
            onClick: () -> Unit
        ): Button {
            val btn = Button(context)
            btn.text = glyph
            btn.isAllCaps = false
            btn.textSize = 15f
            btn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            btn.contentDescription = context.getString(contentDescResId)
            btn.setPadding(0, 0, 0, 0)
            btn.minWidth = 0
            btn.minimumWidth = 0
            btn.minHeight = 0
            btn.minimumHeight = 0
            val lp = LinearLayout.LayoutParams(btnSize, btnSize)
            if (addBottomMargin) {
                lp.bottomMargin = gapPx
            }
            btn.layoutParams = lp
            btn.setOnClickListener { onClick() }
            return btn
        }

        val chargeBtn = makeDemoButton(
            glyph = "⚡",
            contentDescResId = R.string.q9a_fx_demo_charge_cd,
            addBottomMargin = true,
            onClick = onChargeDemoClick
        )
        val rainBtn = makeDemoButton(
            glyph = "🌧",
            contentDescResId = R.string.q9a_fx_demo_rain_cd,
            addBottomMargin = true,
            onClick = onRainDemoClick
        )
        val companionBtn = makeDemoButton(
            glyph = "👾",
            contentDescResId = R.string.q9a_fx_demo_companion_cd,
            addBottomMargin = false,
            onClick = onCompanionToggleClick
        )

        strip.addView(chargeBtn)
        strip.addView(rainBtn)
        strip.addView(companionBtn)

        fun styleToggle(target: Button, active: Boolean, activeAccentArgb: Int) {
            target.setTextColor(
                if (active) DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT else DesignSystemV2Tokens.COLOR_TEXT_PRIMARY
            )
            target.background = DesignSystemV2Tokens.makeRoundedSurface(
                context = context,
                fillArgb = if (active) activeAccentArgb else DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                borderArgb = if (active) activeAccentArgb else DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
                radiusDp = 19,
                strokeDp = 1
            )
        }

        val updater: (Boolean, Boolean, Boolean) -> Unit = { chg: Boolean, rain: Boolean, comp: Boolean ->
            styleToggle(chargeBtn, chg, DesignSystemV2Tokens.COLOR_ACCENT_GOLD)
            styleToggle(rainBtn, rain, DesignSystemV2Tokens.COLOR_ACCENT_CYAN)
            styleToggle(companionBtn, comp, DesignSystemV2Tokens.COLOR_ACCENT_EMERALD)
        }
        updater(false, false, false)

        return StripHandles(strip, updater)
    }

    fun shouldShowStrip(
        isLiveStageTab: Boolean,
        uiHidden: Boolean,
        customizeSheetOpen: Boolean
    ): Boolean {
        return isLiveStageTab && !uiHidden && !customizeSheetOpen
    }
}
// EOF_VERIFIED: QuickFxDemoStripBinder.kt
