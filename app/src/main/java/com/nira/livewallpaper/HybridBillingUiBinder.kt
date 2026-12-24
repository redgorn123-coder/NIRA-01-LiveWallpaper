package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Pure Additive Hybrid Tier Billing Storefront UI Binder (V3.5.7 / VC 28).
 *
 * - Replaces locked BillingStoreUiBinder attachment in unlocked MainActivity.kt while leaving
 *   BillingStoreUiBinder.kt, PlayBillingManager.kt, and PurchaseVerifier.kt 100% untouched.
 * - Supports all 3 commercial monetization tiers cleanly with Play Billing PPP `formattedPrice`
 *   (and clean bilingual EN/TH fallback prices when sideloaded):
 *     1) Single Theme Packs (INAPP one-time A-la-Carte tiers)
 *     2) NIRA Studio Pass (SUBS Monthly / Yearly)
 *     3) Lifetime Pro (INAPP one-time permanent full unlock)
 * - Exposes optional Cloudflare Worker Receipt Verifier HTTPS URL configuration dialog
 *   (zero hardcoded secrets; blank URL cleanly falls back to Option A / Sideload No-Op)
 *   and displays the No-Blackout Subscription Guarantee notice.
 */
object HybridBillingUiBinder {
    private const val COLOR_CARD_BG = 0xCC0D182B.toInt()
    private const val COLOR_ROW_BG = 0xCC091324.toInt()
    private const val COLOR_BORDER = 0xFF203856.toInt()
    private const val COLOR_CYBER = 0xFF00E5FF.toInt()
    private const val COLOR_EMERALD = 0xFF0DF5AD.toInt()
    private const val COLOR_ROYAL = 0xFFF5B82E.toInt()

    private data class LocalizedSkuMeta(
        val titleRes: Int,
        val subtitleRes: Int,
        val fallbackUsd: String,
        val fallbackThb: String,
        val tierGroup: Int // 0 = Single Pack, 1 = Studio Pass, 2 = Lifetime Pro
    )

    private val SKU_META: Map<String, LocalizedSkuMeta> = mapOf(
        BillingCatalog.SKU_PACK_SINGLE_TIER1 to LocalizedSkuMeta(
            titleRes = R.string.billing_sku_single_t1_title,
            subtitleRes = R.string.billing_sku_single_t1_sub,
            fallbackUsd = "$1.49",
            fallbackThb = "฿39",
            tierGroup = 0
        ),
        BillingCatalog.SKU_PACK_SINGLE_TIER2 to LocalizedSkuMeta(
            titleRes = R.string.billing_sku_single_t2_title,
            subtitleRes = R.string.billing_sku_single_t2_sub,
            fallbackUsd = "$1.99",
            fallbackThb = "฿59",
            tierGroup = 0
        ),
        BillingCatalog.SKU_PACK_CYBER_NEON_01 to LocalizedSkuMeta(
            titleRes = R.string.billing_sku_cyber_neon_title,
            subtitleRes = R.string.billing_sku_cyber_neon_sub,
            fallbackUsd = "$1.99",
            fallbackThb = "฿49",
            tierGroup = 0
        ),
        BillingCatalog.SKU_PACK_RAIN_TOKYO_01 to LocalizedSkuMeta(
            titleRes = R.string.billing_sku_rain_tokyo_title,
            subtitleRes = R.string.billing_sku_rain_tokyo_sub,
            fallbackUsd = "$0.99",
            fallbackThb = "฿29",
            tierGroup = 0
        ),
        BillingCatalog.SKU_NIRA_PASS_MONTHLY to LocalizedSkuMeta(
            titleRes = R.string.billing_sku_pass_monthly_title,
            subtitleRes = R.string.billing_sku_pass_monthly_sub,
            fallbackUsd = "$1.99/mo",
            fallbackThb = "฿59/เดือน",
            tierGroup = 1
        ),
        BillingCatalog.SKU_NIRA_PASS_YEARLY to LocalizedSkuMeta(
            titleRes = R.string.billing_sku_pass_yearly_title,
            subtitleRes = R.string.billing_sku_pass_yearly_sub,
            fallbackUsd = "$14.99/yr",
            fallbackThb = "฿399/ปี",
            tierGroup = 1
        ),
        BillingCatalog.SKU_LIFETIME_PRO to LocalizedSkuMeta(
            titleRes = R.string.billing_sku_lifetime_title,
            subtitleRes = R.string.billing_sku_lifetime_sub,
            fallbackUsd = "$29.99",
            fallbackThb = "฿899",
            tierGroup = 2
        )
    )

    class UiHandles(
        private val refreshAction: (PlayBillingManager.BillingUiSnapshot?) -> Unit
    ) {
        fun refresh(snapshot: PlayBillingManager.BillingUiSnapshot?) {
            refreshAction(snapshot)
        }
    }

    fun attachHybridStorefrontCard(
        activity: Activity,
        parent: LinearLayout,
        onPurchaseClick: (skuId: String) -> Unit,
        onRestoreClick: () -> Unit,
        onVerifierUrlUpdated: () -> Unit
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
            text = activity.getString(R.string.billing_hybrid_card_title)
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
            setPadding(0, 0, 0, dp(4))
        }
        storeCard.addView(billingStatusText)

        val verifierStatusText = TextView(activity).apply {
            setTextColor(0xFF8AA8C6.toInt())
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        storeCard.addView(verifierStatusText)

        val noBlackoutNotice = TextView(activity).apply {
            text = activity.getString(R.string.billing_no_blackout_guarantee)
            setTextColor(0xFF7BE8C8.toInt())
            textSize = 10f
            background = glass(0x88081C24.toInt(), 0x550DF5AD.toInt(), 8)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        storeCard.addView(noBlackoutNotice)

        val skuListContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        storeCard.addView(skuListContainer)

        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val btnRestore = Button(activity).apply {
            text = activity.getString(R.string.billing_btn_restore)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFFEAF7FF.toInt())
            background = glass(0xFF10243E.toInt(), 0xFF285582.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1.35f).apply { marginEnd = dp(6) }
            setOnClickListener { onRestoreClick() }
        }
        val btnVerifierSettings = Button(activity).apply {
            text = activity.getString(R.string.billing_btn_verifier_cfg)
            isAllCaps = false
            textSize = 11f
            setTextColor(0xFFB9E5FF.toInt())
            background = glass(0xFF0A182B.toInt(), 0xFF24476D.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 0.9f)
        }
        actionRow.addView(btnRestore)
        actionRow.addView(btnVerifierSettings)
        storeCard.addView(actionRow)
        parent.addView(storeCard)

        var lastSnap: PlayBillingManager.BillingUiSnapshot? = null

        fun refreshInternal(snap: PlayBillingManager.BillingUiSnapshot?) {
            lastSnap = snap
            if (activity.isFinishing || activity.isDestroyed) return

            val preferThai = LocalePrefHelper.isThaiEffective(activity)
            val ownedSkus = snap?.ownedSkus ?: BillingEntitlementStore.loadVerifiedSkus(activity)
            val livePrices = snap?.livePrices ?: emptyMap()
            val state = snap?.state ?: PlayBillingManager.BillingState.INITIALIZING
            val hasLifetime = BillingCatalog.SKU_LIFETIME_PRO in ownedSkus
            val hasPass = hasLifetime || ownedSkus.any { s: String -> BillingCatalog.findSku(s)?.grantsNiraPass == true }
            val packCount = ownedSkus.count { s: String -> BillingCatalog.findSku(s)?.grantsNiraPass == false }

            tierBadgeText.text = when {
                hasLifetime -> activity.getString(R.string.billing_tier_lifetime)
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
                    activity.getString(R.string.billing_status_ready, snap?.verifierTag ?: CloudflareReceiptVerifier.verifierTag)
                else ->
                    activity.getString(R.string.billing_status_check)
            }
            billingStatusText.text = stateLabel

            val configuredUrl = WallpaperPrefs.getBillingVerifierUrl(activity)
            val verifierModeLbl = if (CloudflareReceiptVerifier.isValidVerifierEndpoint(configuredUrl)) {
                activity.getString(R.string.billing_verifier_worker_ready, WallpaperPrefs.getBillingLastVerifierStatus(activity))
            } else {
                activity.getString(R.string.billing_verifier_fallback_option_a)
            }
            verifierStatusText.text = verifierModeLbl

            skuListContainer.removeAllViews()
            val sections = listOf(
                2 to activity.getString(R.string.billing_group_lifetime),
                1 to activity.getString(R.string.billing_group_pass),
                0 to activity.getString(R.string.billing_group_single_packs)
            )
            for ((groupKey, groupTitle) in sections) {
                val itemsInGroup = BillingCatalog.ALL_SKUS.filter { item: BillingSkuItem ->
                    (SKU_META[item.skuId]?.tierGroup ?: 0) == groupKey
                }
                if (itemsInGroup.isEmpty()) continue

                skuListContainer.addView(TextView(activity).apply {
                    text = groupTitle
                    setTextColor(if (groupKey == 0) COLOR_CYBER else COLOR_ROYAL)
                    textSize = 10.5f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setPadding(0, dp(4), 0, dp(4))
                })

                for (item in itemsInGroup) {
                    val meta = SKU_META[item.skuId]
                    val isOwned = item.skuId in ownedSkus || hasLifetime || (hasPass && !item.grantsNiraPass)
                    val fallbackLocalized = if (meta != null) {
                        if (preferThai) meta.fallbackThb else meta.fallbackUsd
                    } else {
                        item.fallbackPriceLabel
                    }
                    val displayPrice = livePrices[item.skuId]?.takeIf { p: String -> p.isNotBlank() } ?: fallbackLocalized
                    val accent = when (groupKey) {
                        2 -> COLOR_ROYAL
                        1 -> COLOR_EMERALD
                        else -> COLOR_CYBER
                    }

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
                        text = if (meta != null) activity.getString(meta.titleRes) else item.displayNameTh
                        setTextColor(if (isOwned) COLOR_EMERALD else accent)
                        textSize = 12f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    })
                    infoCol.addView(TextView(activity).apply {
                        text = if (meta != null) activity.getString(meta.subtitleRes) else item.subtitleTh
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

        btnVerifierSettings.setOnClickListener {
            val input = EditText(activity).apply {
                setText(WallpaperPrefs.getBillingVerifierUrl(activity))
                hint = activity.getString(R.string.billing_verifier_hint)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                isSingleLine = true
            }
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.billing_verifier_dialog_title))
                .setMessage(activity.getString(R.string.billing_verifier_dialog_msg))
                .setView(input)
                .setPositiveButton(activity.getString(R.string.common_save)) { _, _ ->
                    val raw = input.text?.toString()?.trim().orEmpty()
                    if (raw.isEmpty()) {
                        WallpaperPrefs.setBillingVerifierUrl(activity, "")
                        WallpaperPrefs.setBillingLastVerifierStatus(activity, CloudflareReceiptVerifier.STATUS_UNCONFIGURED_FALLBACK)
                        Toast.makeText(activity, activity.getString(R.string.billing_verifier_cleared_toast), Toast.LENGTH_SHORT).show()
                        refreshInternal(lastSnap)
                        onVerifierUrlUpdated()
                    } else if (CloudflareReceiptVerifier.isValidVerifierEndpoint(raw)) {
                        WallpaperPrefs.setBillingVerifierUrl(activity, raw)
                        Toast.makeText(activity, activity.getString(R.string.billing_verifier_saved_toast), Toast.LENGTH_SHORT).show()
                        refreshInternal(lastSnap)
                        onVerifierUrlUpdated()
                    } else {
                        Toast.makeText(activity, activity.getString(R.string.billing_verifier_invalid_toast), Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton(activity.getString(R.string.common_cancel), null)
                .show()
        }

        return UiHandles { snap: PlayBillingManager.BillingUiSnapshot? ->
            refreshInternal(snap)
        }
    }
}
// EOF_VERIFIED: HybridBillingUiBinder.kt
