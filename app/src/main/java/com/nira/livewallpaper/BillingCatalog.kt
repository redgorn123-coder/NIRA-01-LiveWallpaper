package com.nira.livewallpaper

import com.android.billingclient.api.BillingClient

/**
 * Google Play Billing 8.3.0+ Product Catalog & Schema V3 Entitlement Mapper (V3.4.1 / VC 19).
 * - 3-Tier Commercial Structure:
 *   1) Free Core (Always unlocked, 0 paywall)
 *   2) Curated Theme Packs (INAPP Non-Consumable): pack_cyber_neon_01, pack_rain_tokyo_01
 *   3) NIRA Pass (SUBS Auto-Renewing): nira_pass_monthly, nira_pass_yearly
 * - Union Entitlements: merges Play Billing verified SKUs with Cloud Firestore ownedItems
 *   in-memory ONLY (NEVER writes to read-only server collections!).
 */
data class BillingSkuItem(
    val skuId: String,
    val productType: String,
    val displayNameTh: String,
    val subtitleTh: String,
    val fallbackPriceLabel: String,
    val grantsNiraPass: Boolean,
    val unlockedThemeIds: List<String>,
    val unlockedItemIds: List<String>
)

object BillingCatalog {
    const val SKU_PACK_CYBER_NEON_01 = "pack_cyber_neon_01"
    const val SKU_PACK_RAIN_TOKYO_01 = "pack_rain_tokyo_01"
    const val SKU_NIRA_PASS_MONTHLY = "nira_pass_monthly"
    const val SKU_NIRA_PASS_YEARLY = "nira_pass_yearly"

    val INAPP_SKUS: List<BillingSkuItem> = listOf(
        BillingSkuItem(
            skuId = SKU_PACK_CYBER_NEON_01,
            productType = BillingClient.ProductType.INAPP,
            displayNameTh = "Cyber Neon Bundle",
            subtitleTh = "ซื้อขาด • ปลดล็อก Royal Gold & ธีมไซเบอร์คัดพิเศษ",
            fallbackPriceLabel = "฿49",
            grantsNiraPass = false,
            unlockedThemeIds = listOf(ThemeCatalog.THEME_ROYAL_GOLD_25D, SKU_PACK_CYBER_NEON_01),
            unlockedItemIds = listOf(SKU_PACK_CYBER_NEON_01, SmartDockStateManager.DOCK_ORBIT_RING)
        ),
        BillingSkuItem(
            skuId = SKU_PACK_RAIN_TOKYO_01,
            productType = BillingClient.ProductType.INAPP,
            displayNameTh = "Rain Tokyo Bundle",
            subtitleTh = "ซื้อขาด • ชุดบรรยากาศฝนโตเกียว & ธีมพรีเมียม",
            fallbackPriceLabel = "฿59",
            grantsNiraPass = false,
            unlockedThemeIds = listOf(SKU_PACK_RAIN_TOKYO_01),
            unlockedItemIds = listOf(SKU_PACK_RAIN_TOKYO_01)
        )
    )

    val SUBS_SKUS: List<BillingSkuItem> = listOf(
        BillingSkuItem(
            skuId = SKU_NIRA_PASS_MONTHLY,
            productType = BillingClient.ProductType.SUBS,
            displayNameTh = "NIRA Pass (รายเดือน)",
            subtitleTh = "ปลดล็อกทุกธีม V3 + Smart Dock 3 ทรง + แพ็กเสริมทั้งหมด",
            fallbackPriceLabel = "฿59/เดือน",
            grantsNiraPass = true,
            unlockedThemeIds = listOf(
                ThemeCatalog.THEME_ROYAL_GOLD_25D,
                ThemeCatalog.THEME_NEON_OVERDRIVE_PASS,
                SKU_PACK_CYBER_NEON_01,
                SKU_PACK_RAIN_TOKYO_01
            ),
            unlockedItemIds = listOf(
                SKU_NIRA_PASS_MONTHLY,
                SmartDockStateManager.DOCK_ORBIT_RING,
                SmartDockStateManager.DOCK_CYBER_DECK
            )
        ),
        BillingSkuItem(
            skuId = SKU_NIRA_PASS_YEARLY,
            productType = BillingClient.ProductType.SUBS,
            displayNameTh = "NIRA Pass (รายปี • คุ้มสุด)",
            subtitleTh = "ประหยัดกว่า 40% • ปลดล็อกครบทุกฟีเจอร์และธีมทั้งหมด",
            fallbackPriceLabel = "฿399/ปี",
            grantsNiraPass = true,
            unlockedThemeIds = listOf(
                ThemeCatalog.THEME_ROYAL_GOLD_25D,
                ThemeCatalog.THEME_NEON_OVERDRIVE_PASS,
                SKU_PACK_CYBER_NEON_01,
                SKU_PACK_RAIN_TOKYO_01
            ),
            unlockedItemIds = listOf(
                SKU_NIRA_PASS_YEARLY,
                SmartDockStateManager.DOCK_ORBIT_RING,
                SmartDockStateManager.DOCK_CYBER_DECK
            )
        )
    )

    val ALL_SKUS: List<BillingSkuItem> = INAPP_SKUS + SUBS_SKUS

    fun findSku(skuId: String?): BillingSkuItem? {
        val clean = skuId?.trim().orEmpty()
        return ALL_SKUS.firstOrNull { item: BillingSkuItem -> item.skuId.equals(clean, ignoreCase = true) }
    }

    /**
     * Merges server read-only UserEntitlements (Firestore) with local verified Play Billing SKUs (Union).
     * Never mutates or writes back to Firestore read-only inventory collections.
     */
    fun mergeWithBillingSkus(
        serverEntitlements: UserEntitlements,
        verifiedBillingSkus: Set<String>
    ): UserEntitlements {
        if (verifiedBillingSkus.isEmpty()) return serverEntitlements
        val mergedThemes = LinkedHashSet<String>(serverEntitlements.ownedThemes)
        val mergedItems = LinkedHashSet<String>(serverEntitlements.ownedItems)
        var passActive = serverEntitlements.hasNiraPass

        for (sku in verifiedBillingSkus) {
            val spec = findSku(sku)
            mergedItems.add(sku)
            if (spec != null) {
                if (spec.grantsNiraPass) passActive = true
                mergedThemes.addAll(spec.unlockedThemeIds)
                mergedItems.addAll(spec.unlockedItemIds)
            }
        }
        return serverEntitlements.copy(
            ownedThemes = mergedThemes.toList(),
            ownedItems = mergedItems.toList(),
            hasNiraPass = passActive
        )
    }
}
// EOF_VERIFIED: BillingCatalog.kt
