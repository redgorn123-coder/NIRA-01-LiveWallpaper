package com.nira.livewallpaper

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Modular Google Play Billing 8.3.0+ Storefront UI Binder (V3.4.1 / VC 19 — Option A).
 * Attached cleanly into Tab 3 (Vault & Package) of MainActivity without bloating MainActivity.kt.
 * - Displays active tier badge (Free Core / NIRA Pass Active / Owned Packs),
 *   2 INAPP Curated Packs + 2 SUBS NIRA Pass plans (with Play live price or fallback label),
 *   1-Tap Purchase buttons, PurchaseState.PENDING indicator, Restore Purchases button,
 *   and Graceful Sideload No-Op banner (Billing=StoreRequired (Sideload OK)).
 */
object BillingStoreUiBinder {
    private const val COLOR_CARD_BG = 0xCC0D182B.toInt()
    private const val COLOR_ROW_BG = 0xCC091324.toInt()
    private const val COLOR_BORDER = 0xFF203856.toInt()
    private const val COLOR_CYBER = 0xFF00E5FF.toInt()
    private const val COLOR_EMERALD = 0xFF0DF5AD.toInt()
    private const val COLOR_ROYAL = 0xFFF5B82E.toInt()

    class UiHandles(
        private val refreshAction: (PlayBillingManager.BillingUiSnapshot?) -> Unit
    ) {
        fun refresh(snapshot: PlayBillingManager.BillingUiSnapshot?) {
            refreshAction(snapshot)
        }
    }

    fun attachStorefrontCard(
        activity: Activity,
        parent: LinearLayout,
        onPurchaseClick: (skuId: String) -> Unit,
        onRestoreClick: () -> Unit
    ): UiHandles {
        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            activity.resources.displayMetrics
        ).toInt()

        fun glass(bg: Int, border: Int, radiusDp: Int = 10): GradientDrawable {
            return GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(radiusDp).toFloat()
                setStroke(dp(1), border)
            }
        }

        val storeCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(COLOR_CARD_BG, COLOR_BORDER, 14)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        storeCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.billing_card_title)
            setTextColor(0xFFB9E5FF.toInt())
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, 0, 0, dp(4))
        })

        val tierBadgeText = TextView(activity).apply {
            text = activity.getString(R.string.billing_tier_default)
            setTextColor(COLOR_EMERALD)
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, 0, 0, dp(2))
        }
        storeCard.addView(tierBadgeText)

        val billingStatusText = TextView(activity).apply {
            text = activity.getString(R.string.billing_connecting)
            setTextColor(0xFF93B3D0.toInt())
            textSize = 10.5f
            setPadding(0, 0, 0, dp(8))
        }
        storeCard.addView(billingStatusText)

        val skuListContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        storeCard.addView(skuListContainer)

        val btnRestore = Button(activity).apply {
            text = activity.getString(R.string.billing_btn_restore)
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFFEAF7FF.toInt())
            background = glass(0xFF10243E.toInt(), 0xFF285582.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            setOnClickListener { onRestoreClick() }
        }
        storeCard.addView(btnRestore)
        parent.addView(storeCard)

        val refreshFn: (PlayBillingManager.BillingUiSnapshot?) -> Unit = { snap: PlayBillingManager.BillingUiSnapshot? ->
            if (!activity.isFinishing && !activity.isDestroyed) {
                val ownedSkus = snap?.ownedSkus ?: BillingEntitlementStore.loadVerifiedSkus(activity)
                val livePrices = snap?.livePrices ?: emptyMap()
                val state = snap?.state ?: PlayBillingManager.BillingState.INITIALIZING
                val hasPass = ownedSkus.any { s: String -> BillingCatalog.findSku(s)?.grantsNiraPass == true }
                val packCount = ownedSkus.count { s: String -> BillingCatalog.findSku(s)?.grantsNiraPass == false }

                tierBadgeText.text = when {
                    hasPass -> activity.getString(R.string.billing_tier_pass)
                    packCount > 0 -> activity.getString(R.string.billing_tier_packs, packCount)
                    else -> activity.getString(R.string.billing_tier_free)
                }
                tierBadgeText.setTextColor(if (hasPass) COLOR_ROYAL else COLOR_EMERALD)

                val stateLabel = when (state) {
                    PlayBillingManager.BillingState.STORE_REQUIRED_SIDELOAD ->
                        activity.getString(R.string.billing_status_sideload)
                    PlayBillingManager.BillingState.PENDING_PURCHASE ->
                        activity.getString(R.string.billing_status_pending)
                    PlayBillingManager.BillingState.READY ->
                        activity.getString(R.string.billing_status_ready, snap?.verifierTag ?: "OptionA_ClientAck")
                    else ->
                        snap?.statusSummaryTh ?: activity.getString(R.string.billing_status_check)
                }
                billingStatusText.text = stateLabel

                skuListContainer.removeAllViews()
                for (item in BillingCatalog.ALL_SKUS) {
                    val isOwned = item.skuId in ownedSkus || (hasPass && !item.grantsNiraPass)
                    val displayPrice = livePrices[item.skuId] ?: item.fallbackPriceLabel
                    val accent = if (item.grantsNiraPass) COLOR_ROYAL else COLOR_CYBER

                    val row = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = glass(
                            if (isOwned) 0xFF0E2942.toInt() else COLOR_ROW_BG,
                            if (isOwned) COLOR_EMERALD else COLOR_BORDER,
                            11
                        )
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(6) }
                    }

                    val infoCol = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = dp(8)
                        }
                    }
                    infoCol.addView(TextView(activity).apply {
                        text = item.displayNameTh
                        setTextColor(if (isOwned) COLOR_EMERALD else accent)
                        textSize = 12f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    })
                    infoCol.addView(TextView(activity).apply {
                        text = item.subtitleTh
                        setTextColor(0xFF93B3D0.toInt())
                        textSize = 10f
                    })
                    row.addView(infoCol)

                    row.addView(Button(activity).apply {
                        text = when {
                            isOwned -> activity.getString(R.string.billing_btn_owned)
                            snap?.hasPendingPurchase == true -> activity.getString(R.string.billing_btn_pending)
                            else -> displayPrice
                        }
                        isAllCaps = false
                        isEnabled = !isOwned
                        textSize = 11f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        setTextColor(if (isOwned) COLOR_EMERALD else 0xFF04101C.toInt())
                        background = glass(
                            if (isOwned) 0xFF0A2420.toInt() else accent,
                            if (isOwned) COLOR_EMERALD else accent,
                            9
                        )
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34))
                        setPadding(dp(10), 0, dp(10), 0)
                        setOnClickListener { onPurchaseClick(item.skuId) }
                    })
                    skuListContainer.addView(row)
                }
            }
        }

        return UiHandles(refreshFn)
    }
}
// EOF_VERIFIED: BillingStoreUiBinder.kt
