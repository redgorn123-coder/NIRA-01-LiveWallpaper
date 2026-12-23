package com.nira.livewallpaper

import android.content.Context

/**
 * 4-in-1 Cohesive Theme Store Catalog (V3.5.0 / VC 22 — 0 MB Heavy PNG Bloat).
 * Ships 4 curated starter theme sets:
 *   1. cyber_ai_set_01           ("NIRA 01 CyberLab" — Featured • PACK_4IN1 • CHARACTER • Free)
 *   2. cyber_neon_overdrive      ("Cyber Neon v2" — PACK_4IN1 • CHARACTER • 49 THB / SKU pack_cyber_neon_01)
 *   3. minimal_obsidian_amoled   ("Minimal Obsidian" — MINIMAL • PACK_4IN1 • Free)
 *   4. twilight_horizon_live     ("Twilight Horizon" — LIVE • PACK_4IN1 • 29 THB / SKU pack_rain_tokyo_01)
 * Automatically reads `assets/themes/cyber_ai_set_01/theme_set.json` via PatchAssetResolver for Sandbox parity.
 */
object ThemeStoreCatalog {

    const val ID_CYBER_AI_SET_01 = "cyber_ai_set_01"
    const val ID_CYBER_NEON_OVERDRIVE = "cyber_neon_overdrive"
    const val ID_MINIMAL_OBSIDIAN = "minimal_obsidian_amoled"
    const val ID_TWILIGHT_HORIZON = "twilight_horizon_live"

    @Volatile
    private var cachedFlagship: ThemeSetManifest? = null

    fun loadFlagshipFromAsset(context: Context): ThemeSetManifest {
        val existing = cachedFlagship
        if (existing != null) return existing
        val raw = PatchAssetResolver.readTextAsset(context, "themes/$ID_CYBER_AI_SET_01/theme_set.json")
        val parsed = ThemeSetManifest.parseJsonSafe(raw, ThemeSetManifest.flagshipCyberAiSet01())
        cachedFlagship = parsed
        return parsed
    }

    fun listAllThemeSets(context: Context): List<ThemeSetManifest> {
        val flagship = loadFlagshipFromAsset(context)
        val cyberNeon = ThemeSetManifest(
            themeId = ID_CYBER_NEON_OVERDRIVE,
            name = "Cyber Neon v2",
            subtitleTh = "โทน Cyan-Violet จัดเต็ม • ฝนไซเบอร์ + ออร่าพลังงาน",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#38BDF8",
                accentColorHex = "#C084FC",
                surfaceGlassCss = "rgba(16, 20, 46, 0.50)",
                borderStrokeCss = "rgba(192, 132, 252, 0.52)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_CHARACTER,
            tags = listOf("4-in-1", "Character", "Rain FX"),
            rating = 4.9f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = BillingCatalog.SKU_PACK_CYBER_NEON_01,
                isProIncluded = true,
                priceThb = 49
            ),
            lockScreen = ThemeLockScreenSpec(
                liveFx = "CYBER_RAIN_NEON",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_SMART_FIT
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.40f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "GLASS_FROSTED"),
            iconSet = ThemeIconSetSpec(shape = "HEX_CYBER"),
            linkedEngineMode = WallpaperPrefs.THEME_25D_CYBERLAB,
            linkedThemeCatalogId = ThemeCatalog.THEME_NEON_OVERDRIVE_PASS,
            proceduralBgTopArgb = 0xFF1A103D.toInt(),
            proceduralBgBottomArgb = 0xFF060B1A.toInt(),
            showCharacterOnStage = true
        )

        val minimalObsidian = ThemeSetManifest(
            themeId = ID_MINIMAL_OBSIDIAN,
            name = "Minimal Obsidian",
            subtitleTh = "AMOLED ดำสนิท #000000 • วงแหวนบางประหยัดแบตสูงสุด",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#0DF5AD",
                accentColorHex = "#E2E8F0",
                surfaceGlassCss = "rgba(5, 9, 18, 0.78)",
                borderStrokeCss = "rgba(255, 255, 255, 0.28)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_MINIMAL,
            tags = listOf("4-in-1", "AMOLED", "Eco"),
            rating = 4.8f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = "free_minimal_obsidian",
                isProIncluded = true,
                priceThb = 0
            ),
            lockScreen = ThemeLockScreenSpec(
                liveFx = "MINIMAL_RING",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_SMART_FIT
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.30f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "OBSIDIAN_AMOLED"),
            iconSet = ThemeIconSetSpec(shape = "SQUIRCLE"),
            linkedEngineMode = WallpaperPrefs.THEME_LIVE_SHADER,
            linkedThemeCatalogId = ThemeCatalog.THEME_OBSIDIAN_SHADER,
            proceduralBgTopArgb = 0xFF070B12.toInt(),
            proceduralBgBottomArgb = 0xFF000000.toInt(),
            showCharacterOnStage = false
        )

        val twilightHorizon = ThemeSetManifest(
            themeId = ID_TWILIGHT_HORIZON,
            name = "Twilight Horizon",
            subtitleTh = "ท้องฟ้ายามเย็นไล่เฉด • นาฬิกา Depth Clock + ละอองแสง",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#F59E0B",
                accentColorHex = "#F5D061",
                surfaceGlassCss = "rgba(32, 18, 36, 0.48)",
                borderStrokeCss = "rgba(245, 208, 97, 0.48)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_LIVE,
            tags = listOf("4-in-1", "Live", "Depth Clock"),
            rating = 4.8f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = BillingCatalog.SKU_PACK_RAIN_TOKYO_01,
                isProIncluded = true,
                priceThb = 29
            ),
            lockScreen = ThemeLockScreenSpec(
                liveFx = "TWILIGHT_GLOW",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.40f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "GLASS_FROSTED"),
            iconSet = ThemeIconSetSpec(shape = "ROUNDED_SQUARE"),
            linkedEngineMode = WallpaperPrefs.THEME_25D_CYBERLAB,
            linkedThemeCatalogId = ThemeCatalog.THEME_ROYAL_GOLD_25D,
            proceduralBgTopArgb = 0xFF2D1436.toInt(),
            proceduralBgBottomArgb = 0xFF0B1020.toInt(),
            showCharacterOnStage = true
        )

        return listOf(flagship, cyberNeon, minimalObsidian, twilightHorizon)
    }

    fun getActiveThemeSet(context: Context): ThemeSetManifest {
        val activeId = WallpaperPrefs.getActiveThemeSetId(context)
        val all = listAllThemeSets(context)
        return all.firstOrNull { item: ThemeSetManifest -> item.themeId.equals(activeId, ignoreCase = true) }
            ?: all.first()
    }

    fun filterThemeSets(
        context: Context,
        category: String,
        query: String
    ): List<ThemeSetManifest> {
        val all = listAllThemeSets(context)
        val cleanCat = category.trim().uppercase()
        val cleanQuery = query.trim().lowercase()
        return all.filter { item: ThemeSetManifest ->
            val catMatch = when (cleanCat) {
                "", ThemeSetManifest.CAT_ALL -> true
                ThemeSetManifest.CAT_PACK_4IN1 -> true // all 4 sets are 4-in-1 cohesive sets
                ThemeSetManifest.CAT_CHARACTER -> item.showCharacterOnStage || item.category == ThemeSetManifest.CAT_CHARACTER
                ThemeSetManifest.CAT_MINIMAL -> item.category == ThemeSetManifest.CAT_MINIMAL
                ThemeSetManifest.CAT_LIVE -> item.category == ThemeSetManifest.CAT_LIVE || item.tags.any { t: String -> t.equals("Live", ignoreCase = true) }
                else -> item.category.equals(cleanCat, ignoreCase = true)
            }
            val qMatch = if (cleanQuery.isEmpty()) {
                true
            } else {
                item.name.lowercase().contains(cleanQuery) ||
                    item.subtitleTh.lowercase().contains(cleanQuery) ||
                    item.tags.any { t: String -> t.lowercase().contains(cleanQuery) }
            }
            catMatch && qMatch
        }
    }

    fun isThemeSetOwned(item: ThemeSetManifest, entitlements: UserEntitlements): Boolean {
        if (item.pricing.isFree) return true
        if (entitlements.hasNiraPass && item.pricing.isProIncluded) return true
        return item.pricing.skuId in entitlements.ownedItems ||
            item.themeId in entitlements.ownedThemes ||
            item.linkedThemeCatalogId in entitlements.ownedThemes
    }

    fun priceBadgeLabel(item: ThemeSetManifest, entitlements: UserEntitlements): String {
        return when {
            item.pricing.isFree -> "ฟรี"
            isThemeSetOwned(item, entitlements) -> "มีแล้ว"
            else -> "${item.pricing.priceThb} ฿"
        }
    }
}
// EOF_VERIFIED: ThemeStoreCatalog.kt
