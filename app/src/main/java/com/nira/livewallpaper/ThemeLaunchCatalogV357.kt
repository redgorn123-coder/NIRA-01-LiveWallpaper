package com.nira.livewallpaper

import android.content.Context
import java.util.Locale

/**
 * V3.5.7 (VC 28) 10-Theme Global Launch Catalog — 60% Mass Premium / 40% Core Fanbase.
 *
 * - Pure Additive expansion layered cleanly on top of locked ThemeStoreCatalog.kt &
 *   locked assets/themes/cyber_ai_set_01/theme_set.json (0 mutations to locked flagship baseline).
 * - 100% Offline: reads only local nira_vault/themes/<id>/theme_set.json (Tier 1) and bundled
 *   APK assets/themes/<id>/theme_set.json (Tier 3) via PatchAssetResolver, with complete procedural
 *   fallbacks so every theme renders cleanly in Store, Interactive Preview (Lock/Home 350ms Blur +
 *   Depth Clock), 03 Apply Hub, and NiraWallpaperService before any R2 pack is downloaded.
 * - Zero bundled .mp4 bloat; bilingual EN/TH titles, subtitles, and tags via strings.xml.
 */
enum class LaunchAudienceSegment(val code: String) {
    MASS_PREMIUM("MASS_PREMIUM"),
    CORE_FANBASE("CORE_FANBASE")
}

data class LaunchThemeDescriptor(
    val themeId: String,
    val audienceSegment: LaunchAudienceSegment,
    val titleResId: Int,
    val subtitleResId: Int,
    val tagsEn: List<String>,
    val tagsTh: List<String>,
    val linkedCharacterId: String?,
    val fallbackPriceUsd: String,
    val fallbackPriceThb: String,
    val estimatedR2SizeKb: Int,
    val defaultManifest: ThemeSetManifest
)

object ThemeLaunchCatalogV357 {

    const val CAT_MASS_PREMIUM = "MASS_PREMIUM"

    // 6 Mass Premium Sets (60%)
    const val ID_MINIMAL_OBSIDIAN = ThemeStoreCatalog.ID_MINIMAL_OBSIDIAN
    const val ID_LIQUID_GLASS_FROST = "liquid_glass_frost"
    const val ID_OBSIDIAN_CARBON_GRID = "obsidian_carbon_grid"
    const val ID_AURORA_LIQUID_PRISM = "aurora_liquid_prism"
    const val ID_CYBER_MATRIX_PULSE = "cyber_matrix_pulse"
    const val ID_SOLAR_ECLIPSE_HORIZON = "solar_eclipse_horizon"

    // 4 Core Fanbase Sets (40%)
    const val ID_CYBER_AI_SET_01 = ThemeStoreCatalog.ID_CYBER_AI_SET_01
    const val ID_CYBER_NEON_OVERDRIVE = ThemeStoreCatalog.ID_CYBER_NEON_OVERDRIVE
    const val ID_TWILIGHT_HORIZON = ThemeStoreCatalog.ID_TWILIGHT_HORIZON
    const val ID_NIRA_CRIMSON_PROTOCOL = "nira_crimson_protocol"

    const val SKU_PACK_SINGLE_TIER1 = "pack_single_theme_t1"
    const val SKU_PACK_SINGLE_TIER2 = "pack_single_theme_t2"
    const val SKU_LIFETIME_PRO = "nira_lifetime_pro"

    private val STATIC_MANIFESTS: Map<String, ThemeSetManifest> = linkedMapOf(
        ID_CYBER_AI_SET_01 to ThemeSetManifest.flagshipCyberAiSet01(),
        ID_MINIMAL_OBSIDIAN to ThemeSetManifest(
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
            rating = 4.9f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = "free_minimal_obsidian",
                isProIncluded = true,
                priceThb = 0
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "obsidian_amoled_bg.webp",
                fgCutoutAsset = "",
                liveFx = "MINIMAL_RING",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
                chargingFx = "BOTTOM_ENERGY_RING"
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
        ),
        ID_LIQUID_GLASS_FROST to ThemeSetManifest(
            themeId = ID_LIQUID_GLASS_FROST,
            name = "Liquid Glass Frost",
            subtitleTh = "กระจกฝ้าเหลวโทนน้ำแข็งไซเบอร์ • Depth Clock + ไอคอนขอบใส",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#38BDF8",
                accentColorHex = "#BAE6FD",
                surfaceGlassCss = "rgba(18, 36, 58, 0.42)",
                borderStrokeCss = "rgba(186, 230, 253, 0.50)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_MINIMAL,
            tags = listOf("4-in-1", "Liquid Glass", "Depth Clock"),
            rating = 4.9f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = "free_liquid_glass_frost",
                isProIncluded = true,
                priceThb = 0
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "liquid_glass_frost_bg.webp",
                fgCutoutAsset = "",
                liveFx = "LIQUID_FROST_SHIMMER",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK,
                chargingFx = "FROST_WAVE_RING"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.35f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "GLASS_FROSTED"),
            iconSet = ThemeIconSetSpec(shape = "ROUNDED_SQUARE"),
            linkedEngineMode = WallpaperPrefs.THEME_LIVE_SHADER,
            linkedThemeCatalogId = ThemeCatalog.THEME_OBSIDIAN_SHADER,
            proceduralBgTopArgb = 0xFF0F2944.toInt(),
            proceduralBgBottomArgb = 0xFF06111F.toInt(),
            showCharacterOnStage = false
        ),
        ID_OBSIDIAN_CARBON_GRID to ThemeSetManifest(
            themeId = ID_OBSIDIAN_CARBON_GRID,
            name = "Obsidian Carbon",
            subtitleTh = "คาร์บอนดำด้านสไตล์เรือธง • เส้นกริดไทเทเนียม + AMOLED 100%",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#94A3B8",
                accentColorHex = "#38BDF8",
                surfaceGlassCss = "rgba(10, 14, 22, 0.80)",
                borderStrokeCss = "rgba(148, 163, 184, 0.42)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_MINIMAL,
            tags = listOf("4-in-1", "Dark Minimal", "AMOLED"),
            rating = 4.8f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = SKU_PACK_SINGLE_TIER1,
                isProIncluded = true,
                priceThb = 39
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "obsidian_carbon_bg.webp",
                fgCutoutAsset = "",
                liveFx = "CARBON_MICRO_GRID",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
                chargingFx = "TITANIUM_PULSE_BAR"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.32f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "OBSIDIAN_AMOLED"),
            iconSet = ThemeIconSetSpec(shape = "SQUIRCLE"),
            linkedEngineMode = WallpaperPrefs.THEME_LIVE_SHADER,
            linkedThemeCatalogId = ID_OBSIDIAN_CARBON_GRID,
            proceduralBgTopArgb = 0xFF141B26.toInt(),
            proceduralBgBottomArgb = 0xFF020408.toInt(),
            showCharacterOnStage = false
        ),
        ID_AURORA_LIQUID_PRISM to ThemeSetManifest(
            themeId = ID_AURORA_LIQUID_PRISM,
            name = "Aurora Liquid Prism",
            subtitleTh = "แสงเหนือปริซึมเหลวโทนมรกต-คราม • กระจกใส 30% + ไอคอนวงกลม",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#2DD4BF",
                accentColorHex = "#818CF8",
                surfaceGlassCss = "rgba(12, 26, 40, 0.46)",
                borderStrokeCss = "rgba(45, 212, 191, 0.48)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_LIVE,
            tags = listOf("4-in-1", "Liquid Glass", "Live"),
            rating = 4.9f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = SKU_PACK_SINGLE_TIER1,
                isProIncluded = true,
                priceThb = 39
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "aurora_liquid_prism_bg.webp",
                fgCutoutAsset = "",
                liveFx = "AURORA_PRISM_WAVE",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK,
                chargingFx = "PRISM_HALO_RING"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.40f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "CLEAR_GLASS"),
            iconSet = ThemeIconSetSpec(shape = "CIRCLE"),
            linkedEngineMode = WallpaperPrefs.THEME_LIVE_SHADER,
            linkedThemeCatalogId = ID_AURORA_LIQUID_PRISM,
            proceduralBgTopArgb = 0xFF0D2F3A.toInt(),
            proceduralBgBottomArgb = 0xFF090E24.toInt(),
            showCharacterOnStage = false
        ),
        ID_CYBER_MATRIX_PULSE to ThemeSetManifest(
            themeId = ID_CYBER_MATRIX_PULSE,
            name = "Cyber Matrix Pulse",
            subtitleTh = "วงจรไซเบอร์มรกต-ฟ้า • ไอคอนหกเหลี่ยม Hex + พัลส์ชาร์จสด",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#10B981",
                accentColorHex = "#00E5FF",
                surfaceGlassCss = "rgba(6, 24, 24, 0.56)",
                borderStrokeCss = "rgba(16, 185, 129, 0.52)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_LIVE,
            tags = listOf("4-in-1", "Cyber Tech", "Live"),
            rating = 4.8f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = SKU_PACK_SINGLE_TIER2,
                isProIncluded = true,
                priceThb = 59
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "cyber_matrix_pulse_bg.webp",
                fgCutoutAsset = "",
                liveFx = "CYBER_TELEMETRY_PULSE",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
                chargingFx = "MATRIX_SURGE_RING"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.42f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "OBSIDIAN_AMOLED"),
            iconSet = ThemeIconSetSpec(shape = "HEX_CYBER"),
            linkedEngineMode = WallpaperPrefs.THEME_LIVE_SHADER,
            linkedThemeCatalogId = ID_CYBER_MATRIX_PULSE,
            proceduralBgTopArgb = 0xFF072B24.toInt(),
            proceduralBgBottomArgb = 0xFF02090B.toInt(),
            showCharacterOnStage = false
        ),
        ID_SOLAR_ECLIPSE_HORIZON to ThemeSetManifest(
            themeId = ID_SOLAR_ECLIPSE_HORIZON,
            name = "Solar Eclipse Minimal",
            subtitleTh = "วงแหวนสุริยุปราคาทองคำบนพื้นดำ AMOLED • Depth Clock เรียบหรู",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#F59E0B",
                accentColorHex = "#FDE68A",
                surfaceGlassCss = "rgba(22, 14, 8, 0.62)",
                borderStrokeCss = "rgba(245, 158, 11, 0.48)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_MINIMAL,
            tags = listOf("4-in-1", "Dark Minimal", "Depth Clock"),
            rating = 4.9f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = SKU_PACK_SINGLE_TIER1,
                isProIncluded = true,
                priceThb = 39
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "solar_eclipse_bg.webp",
                fgCutoutAsset = "",
                liveFx = "SOLAR_CORONA_RING",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK,
                chargingFx = "ECLIPSE_GOLD_RING"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.36f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "OBSIDIAN_AMOLED"),
            iconSet = ThemeIconSetSpec(shape = "CIRCLE"),
            linkedEngineMode = WallpaperPrefs.THEME_LIVE_SHADER,
            linkedThemeCatalogId = ThemeCatalog.THEME_ROYAL_GOLD_25D,
            proceduralBgTopArgb = 0xFF2B180A.toInt(),
            proceduralBgBottomArgb = 0xFF040302.toInt(),
            showCharacterOnStage = false
        ),
        ID_CYBER_NEON_OVERDRIVE to ThemeSetManifest(
            themeId = ID_CYBER_NEON_OVERDRIVE,
            name = "Cyber Neon v2",
            subtitleTh = "NIRA 01 Bodysuit โทน Cyan-Violet • ฝนไซเบอร์ + ออร่าพลังงาน",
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
                bgAsset = "cyber_neon_stage.webp",
                fgCutoutAsset = "nira_01_bodysuit.webp",
                liveFx = "CYBER_RAIN_NEON",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
                chargingFx = "NEON_OVERDRIVE_RING"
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
        ),
        ID_TWILIGHT_HORIZON to ThemeSetManifest(
            themeId = ID_TWILIGHT_HORIZON,
            name = "Twilight Horizon",
            subtitleTh = "NIRA 01 Casual ยามเย็นไล่เฉด • นาฬิกา Depth Clock + ละอองแสง",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#F59E0B",
                accentColorHex = "#F5D061",
                surfaceGlassCss = "rgba(32, 18, 36, 0.48)",
                borderStrokeCss = "rgba(245, 208, 97, 0.48)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_LIVE,
            tags = listOf("4-in-1", "Character", "Depth Clock"),
            rating = 4.8f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = BillingCatalog.SKU_PACK_RAIN_TOKYO_01,
                isProIncluded = true,
                priceThb = 29
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "twilight_horizon_stage.webp",
                fgCutoutAsset = "nira_01_casual.webp",
                liveFx = "TWILIGHT_GLOW",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK,
                chargingFx = "AMBER_HORIZON_RING"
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
        ),
        ID_NIRA_CRIMSON_PROTOCOL to ThemeSetManifest(
            themeId = ID_NIRA_CRIMSON_PROTOCOL,
            name = "NIRA Crimson Protocol",
            subtitleTh = "NIRA 01 โอเวอร์คล็อกแดง-ทอง • Depth Clock + ออร่าพลังงานสูง",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#F43F5E",
                accentColorHex = "#F5D061",
                surfaceGlassCss = "rgba(32, 10, 20, 0.54)",
                borderStrokeCss = "rgba(244, 63, 94, 0.54)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = ThemeSetManifest.CAT_CHARACTER,
            tags = listOf("4-in-1", "Character", "Overclock"),
            rating = 4.9f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = SKU_PACK_SINGLE_TIER2,
                isProIncluded = true,
                priceThb = 59
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "crimson_protocol_stage.webp",
                fgCutoutAsset = "nira_01_tactical.webp",
                liveFx = "CRIMSON_OVERCLOCK_SPARKS",
                clockModeDefault = ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK,
                chargingFx = "CRIMSON_CORE_RING"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.42f
            ),
            widgetSet = ThemeWidgetSetSpec(style = "GLASS_FROSTED"),
            iconSet = ThemeIconSetSpec(shape = "HEX_CYBER"),
            linkedEngineMode = WallpaperPrefs.THEME_25D_CYBERLAB,
            linkedThemeCatalogId = ThemeCatalog.THEME_NEON_OVERDRIVE_PASS,
            proceduralBgTopArgb = 0xFF340C1B.toInt(),
            proceduralBgBottomArgb = 0xFF09040A.toInt(),
            showCharacterOnStage = true
        )
    )

    /**
     * Complete 10-theme launch catalog:
     * - 6 Mass Premium Sets (60%): Dark Minimal / Obsidian AMOLED / Liquid Glass / Cyber Tech
     * - 4 Core Fanbase Sets (40%): 2.5D Interactive NIRA 01 Character Themes
     */
    val LAUNCH_DESCRIPTORS: List<LaunchThemeDescriptor> = listOf(
        // 1. Flagship Core Fanbase (Featured)
        LaunchThemeDescriptor(
            themeId = ID_CYBER_AI_SET_01,
            audienceSegment = LaunchAudienceSegment.CORE_FANBASE,
            titleResId = R.string.theme_title_cyber_ai_set_01,
            subtitleResId = R.string.theme_sub_cyber_ai_set_01,
            tagsEn = listOf("4-in-1", "2.5D NIRA", "Free"),
            tagsTh = listOf("4-in-1", "ตัวละคร 2.5D", "ฟรี"),
            linkedCharacterId = CharacterRegistry.SKIN_TACTICAL,
            fallbackPriceUsd = "Free",
            fallbackPriceThb = "ฟรี",
            estimatedR2SizeKb = 1850,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_CYBER_AI_SET_01)
        ),
        // 2. Mass Premium 1/6 (Free)
        LaunchThemeDescriptor(
            themeId = ID_MINIMAL_OBSIDIAN,
            audienceSegment = LaunchAudienceSegment.MASS_PREMIUM,
            titleResId = R.string.theme_title_minimal_obsidian,
            subtitleResId = R.string.theme_sub_minimal_obsidian,
            tagsEn = listOf("4-in-1", "AMOLED", "Eco"),
            tagsTh = listOf("4-in-1", "AMOLED", "ประหยัดแบต"),
            linkedCharacterId = null,
            fallbackPriceUsd = "Free",
            fallbackPriceThb = "ฟรี",
            estimatedR2SizeKb = 920,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_MINIMAL_OBSIDIAN)
        ),
        // 3. Mass Premium 2/6 (Free)
        LaunchThemeDescriptor(
            themeId = ID_LIQUID_GLASS_FROST,
            audienceSegment = LaunchAudienceSegment.MASS_PREMIUM,
            titleResId = R.string.theme_title_liquid_glass_frost,
            subtitleResId = R.string.theme_sub_liquid_glass_frost,
            tagsEn = listOf("4-in-1", "Liquid Glass", "Depth Clock"),
            tagsTh = listOf("4-in-1", "กระจกเหลว", "Depth Clock"),
            linkedCharacterId = null,
            fallbackPriceUsd = "Free",
            fallbackPriceThb = "ฟรี",
            estimatedR2SizeKb = 1140,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_LIQUID_GLASS_FROST)
        ),
        // 4. Mass Premium 3/6 (Single Pack T1)
        LaunchThemeDescriptor(
            themeId = ID_OBSIDIAN_CARBON_GRID,
            audienceSegment = LaunchAudienceSegment.MASS_PREMIUM,
            titleResId = R.string.theme_title_obsidian_carbon_grid,
            subtitleResId = R.string.theme_sub_obsidian_carbon_grid,
            tagsEn = listOf("4-in-1", "Dark Minimal", "AMOLED"),
            tagsTh = listOf("4-in-1", "ดาร์กมินิมอล", "AMOLED"),
            linkedCharacterId = null,
            fallbackPriceUsd = "$1.49",
            fallbackPriceThb = "฿39",
            estimatedR2SizeKb = 1280,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_OBSIDIAN_CARBON_GRID)
        ),
        // 5. Mass Premium 4/6 (Single Pack T1)
        LaunchThemeDescriptor(
            themeId = ID_AURORA_LIQUID_PRISM,
            audienceSegment = LaunchAudienceSegment.MASS_PREMIUM,
            titleResId = R.string.theme_title_aurora_liquid_prism,
            subtitleResId = R.string.theme_sub_aurora_liquid_prism,
            tagsEn = listOf("4-in-1", "Liquid Glass", "Live"),
            tagsTh = listOf("4-in-1", "กระจกเหลว", "เอฟเฟกต์สด"),
            linkedCharacterId = null,
            fallbackPriceUsd = "$1.49",
            fallbackPriceThb = "฿39",
            estimatedR2SizeKb = 1460,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_AURORA_LIQUID_PRISM)
        ),
        // 6. Mass Premium 5/6 (Single Pack T2)
        LaunchThemeDescriptor(
            themeId = ID_CYBER_MATRIX_PULSE,
            audienceSegment = LaunchAudienceSegment.MASS_PREMIUM,
            titleResId = R.string.theme_title_cyber_matrix_pulse,
            subtitleResId = R.string.theme_sub_cyber_matrix_pulse,
            tagsEn = listOf("4-in-1", "Cyber Tech", "Live"),
            tagsTh = listOf("4-in-1", "ไซเบอร์เทค", "เอฟเฟกต์สด"),
            linkedCharacterId = null,
            fallbackPriceUsd = "$1.99",
            fallbackPriceThb = "฿59",
            estimatedR2SizeKb = 1620,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_CYBER_MATRIX_PULSE)
        ),
        // 7. Mass Premium 6/6 (Single Pack T1)
        LaunchThemeDescriptor(
            themeId = ID_SOLAR_ECLIPSE_HORIZON,
            audienceSegment = LaunchAudienceSegment.MASS_PREMIUM,
            titleResId = R.string.theme_title_solar_eclipse_horizon,
            subtitleResId = R.string.theme_sub_solar_eclipse_horizon,
            tagsEn = listOf("4-in-1", "Dark Minimal", "Depth Clock"),
            tagsTh = listOf("4-in-1", "ดาร์กมินิมอล", "Depth Clock"),
            linkedCharacterId = null,
            fallbackPriceUsd = "$1.49",
            fallbackPriceThb = "฿39",
            estimatedR2SizeKb = 1350,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_SOLAR_ECLIPSE_HORIZON)
        ),
        // 8. Core Fanbase 2/4 (Single Pack)
        LaunchThemeDescriptor(
            themeId = ID_CYBER_NEON_OVERDRIVE,
            audienceSegment = LaunchAudienceSegment.CORE_FANBASE,
            titleResId = R.string.theme_title_cyber_neon_overdrive,
            subtitleResId = R.string.theme_sub_cyber_neon_overdrive,
            tagsEn = listOf("4-in-1", "2.5D NIRA", "Rain FX"),
            tagsTh = listOf("4-in-1", "ตัวละคร 2.5D", "ฝนไซเบอร์"),
            linkedCharacterId = CharacterRegistry.SKIN_BODYSUIT,
            fallbackPriceUsd = "$1.99",
            fallbackPriceThb = "฿49",
            estimatedR2SizeKb = 2180,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_CYBER_NEON_OVERDRIVE)
        ),
        // 9. Core Fanbase 3/4 (Single Pack)
        LaunchThemeDescriptor(
            themeId = ID_TWILIGHT_HORIZON,
            audienceSegment = LaunchAudienceSegment.CORE_FANBASE,
            titleResId = R.string.theme_title_twilight_horizon,
            subtitleResId = R.string.theme_sub_twilight_horizon,
            tagsEn = listOf("4-in-1", "2.5D NIRA", "Depth Clock"),
            tagsTh = listOf("4-in-1", "ตัวละคร 2.5D", "Depth Clock"),
            linkedCharacterId = CharacterRegistry.SKIN_CASUAL,
            fallbackPriceUsd = "$0.99",
            fallbackPriceThb = "฿29",
            estimatedR2SizeKb = 1940,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_TWILIGHT_HORIZON)
        ),
        // 10. Core Fanbase 4/4 (Single Pack T2)
        LaunchThemeDescriptor(
            themeId = ID_NIRA_CRIMSON_PROTOCOL,
            audienceSegment = LaunchAudienceSegment.CORE_FANBASE,
            titleResId = R.string.theme_title_nira_crimson_protocol,
            subtitleResId = R.string.theme_sub_nira_crimson_protocol,
            tagsEn = listOf("4-in-1", "2.5D NIRA", "Overclock"),
            tagsTh = listOf("4-in-1", "ตัวละคร 2.5D", "โอเวอร์คล็อก"),
            linkedCharacterId = CharacterRegistry.SKIN_TACTICAL,
            fallbackPriceUsd = "$1.99",
            fallbackPriceThb = "฿59",
            estimatedR2SizeKb = 2340,
            defaultManifest = STATIC_MANIFESTS.getValue(ID_NIRA_CRIMSON_PROTOCOL)
        )
    )

    fun listStaticLaunchManifests(): List<ThemeSetManifest> {
        return LAUNCH_DESCRIPTORS.map { d: LaunchThemeDescriptor -> d.defaultManifest }
    }

    fun findDescriptor(themeId: String?): LaunchThemeDescriptor? {
        val clean = themeId?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return LAUNCH_DESCRIPTORS.firstOrNull { d: LaunchThemeDescriptor ->
            d.themeId.equals(clean, ignoreCase = true)
        }
    }

    fun countBySegment(segment: LaunchAudienceSegment): Int {
        return LAUNCH_DESCRIPTORS.count { d: LaunchThemeDescriptor -> d.audienceSegment == segment }
    }

    /**
     * Loads all 10 cohesive theme sets 100% offline:
     * - `cyber_ai_set_01` delegates directly to locked ThemeStoreCatalog.loadFlagshipFromAsset().
     * - All other 9 sets resolve via PatchAssetResolver (nira_vault Tier 1 -> bundled assets Tier 3)
     *   and fall back safely to their deterministic procedural manifest if not yet downloaded.
     */
    fun listAllLaunchSets(context: Context): List<ThemeSetManifest> {
        val result = ArrayList<ThemeSetManifest>(LAUNCH_DESCRIPTORS.size)
        for (desc in LAUNCH_DESCRIPTORS) {
            val manifest = if (desc.themeId == ID_CYBER_AI_SET_01) {
                ThemeStoreCatalog.loadFlagshipFromAsset(context)
            } else {
                val raw = PatchAssetResolver.readTextAsset(context, "themes/${desc.themeId}/theme_set.json")
                ThemeSetManifest.parseJsonSafe(raw, desc.defaultManifest)
            }
            result.add(manifest)
        }
        return result
    }

    fun getActiveThemeSet(context: Context): ThemeSetManifest {
        val activeId = WallpaperPrefs.getActiveThemeSetId(context)
        if (CustomStudioThemeStore.isCustomStudioThemeId(activeId)) {
            val customRec = CustomStudioThemeStore.loadCustomPack(context, activeId)
            if (customRec != null) return customRec.manifest
        }
        val all = listAllLaunchSets(context)
        return all.firstOrNull { item: ThemeSetManifest ->
            item.themeId.equals(activeId, ignoreCase = true)
        } ?: all.first()
    }

    fun getLocalizedTitle(context: Context, item: ThemeSetManifest): String {
        val desc = findDescriptor(item.themeId) ?: return item.name
        return try {
            context.getString(desc.titleResId)
        } catch (_: Throwable) {
            item.name
        }
    }

    fun getLocalizedSubtitle(context: Context, item: ThemeSetManifest): String {
        val desc = findDescriptor(item.themeId) ?: return item.subtitleTh
        return try {
            context.getString(desc.subtitleResId)
        } catch (_: Throwable) {
            item.subtitleTh
        }
    }

    fun getLocalizedTags(item: ThemeSetManifest, preferThai: Boolean): List<String> {
        val desc = findDescriptor(item.themeId) ?: return item.tags
        return if (preferThai) desc.tagsTh else desc.tagsEn
    }

    fun filterLaunchSets(
        context: Context,
        category: String,
        query: String,
        preferThai: Boolean
    ): List<ThemeSetManifest> {
        val all = listAllLaunchSets(context)
        val cleanCat = category.trim().uppercase(Locale.US)
        val cleanQuery = query.trim().lowercase(Locale.US)
        return all.filter { item: ThemeSetManifest ->
            val desc = findDescriptor(item.themeId)
            val catMatch = when (cleanCat) {
                "", ThemeSetManifest.CAT_ALL -> true
                CAT_MASS_PREMIUM -> desc?.audienceSegment == LaunchAudienceSegment.MASS_PREMIUM
                ThemeSetManifest.CAT_PACK_4IN1 -> true
                ThemeSetManifest.CAT_CHARACTER -> desc?.audienceSegment == LaunchAudienceSegment.CORE_FANBASE ||
                    item.showCharacterOnStage || item.category == ThemeSetManifest.CAT_CHARACTER
                ThemeSetManifest.CAT_MINIMAL -> item.category == ThemeSetManifest.CAT_MINIMAL
                ThemeSetManifest.CAT_LIVE -> item.category == ThemeSetManifest.CAT_LIVE ||
                    item.tags.any { t: String -> t.equals("Live", ignoreCase = true) }
                else -> item.category.equals(cleanCat, ignoreCase = true)
            }
            val qMatch = if (cleanQuery.isEmpty()) {
                true
            } else {
                val title = getLocalizedTitle(context, item).lowercase(Locale.US)
                val sub = getLocalizedSubtitle(context, item).lowercase(Locale.US)
                val tags = getLocalizedTags(item, preferThai)
                item.themeId.lowercase(Locale.US).contains(cleanQuery) ||
                    item.name.lowercase(Locale.US).contains(cleanQuery) ||
                    title.contains(cleanQuery) ||
                    sub.contains(cleanQuery) ||
                    item.subtitleTh.lowercase(Locale.US).contains(cleanQuery) ||
                    tags.any { t: String -> t.lowercase(Locale.US).contains(cleanQuery) }
            }
            catMatch && qMatch
        }
    }

    fun isThemeSetOwned(item: ThemeSetManifest, entitlements: UserEntitlements): Boolean {
        if (SKU_LIFETIME_PRO in entitlements.ownedItems) return true
        return ThemeStoreCatalog.isThemeSetOwned(item, entitlements)
    }

    /**
     * Resolves Play Billing PPP localized `formattedPrice` first, then falls back cleanly
     * to region-friendly EN (USD) / TH (THB) display labels when sideloaded.
     */
    fun resolveUnlockPriceLabel(
        item: ThemeSetManifest,
        livePrices: Map<String, String>,
        preferThai: Boolean
    ): String {
        val playFormatted = livePrices[item.pricing.skuId]?.trim().orEmpty()
        if (playFormatted.isNotEmpty()) return playFormatted
        val desc = findDescriptor(item.themeId)
        if (desc != null) {
            return if (preferThai) desc.fallbackPriceThb else desc.fallbackPriceUsd
        }
        return if (preferThai) "฿${item.pricing.priceThb}" else "$1.49"
    }

    fun resolvePriceBadgeLabel(
        item: ThemeSetManifest,
        entitlements: UserEntitlements,
        livePrices: Map<String, String>,
        preferThai: Boolean,
        freeLabel: String,
        ownedLabel: String
    ): String {
        return when {
            item.pricing.isFree -> freeLabel
            isThemeSetOwned(item, entitlements) -> ownedLabel
            else -> resolveUnlockPriceLabel(item, livePrices, preferThai)
        }
    }

    /**
     * Applies this ThemeSet's sharedTokens + optional linked NIRA 01 character skin to local prefs.
     */
    fun applyLaunchThemeToLocalPrefs(context: Context, item: ThemeSetManifest) {
        item.applySharedTokensToLocalPrefs(context)
        if (CustomStudioThemeStore.isCustomStudioThemeId(item.themeId)) {
            val rec = CustomStudioThemeStore.loadCustomPack(context, item.themeId)
            val mixer = rec?.mixerState?.sanitized()
                ?: StudioLayerMixerSpec.defaultForPhotoPack(item.lockScreen.fgCutoutAsset.isNotBlank())
            WallpaperPrefs.setActiveCustomStudioId(context, item.themeId)
            WallpaperPrefs.setStudioCutoutEnabled(
                context,
                mixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CUSTOM_CUTOUT
            )
            WallpaperPrefs.setStudioProceduralPreset(context, mixer.proceduralPresetId)
            WallpaperPrefs.setStudioProceduralSeed(context, mixer.proceduralSeed)
            WallpaperPrefs.setStudioMixerPedestalIntensity(context, mixer.auraPedestalIntensity)
            mixer.videoConfig?.let { vc: StudioLayerMixerSpec.VideoLayerConfig ->
                WallpaperPrefs.setStudioVideoLoopMode(context, vc.loopMode)
                WallpaperPrefs.setStudioVideoSpeed(context, vc.playbackSpeed)
            }
            WallpaperPrefs.setColorDriveMode(context, WallpaperPrefs.COLOR_DRIVE_THEME)
            WallpaperPrefs.setWidgetAccentMode(context, WallpaperPrefs.COLOR_DRIVE_THEME)
            WallpaperPrefs.setDepthClockEnabled(context, mixer.depthClockEnabled)
            WallpaperPrefs.setLockClockMode(context, mixer.depthClockMode)
            WallpaperPrefs.setDepthClockYPct(context, mixer.depthClockYPct)
            WallpaperPrefs.setWeatherFxEnabled(context, mixer.weatherFxEnabled)
            val needsOverlayOnVideo = mixer.hudEnergyBarEnabled ||
                mixer.auraPedestalEnabled ||
                mixer.depthClockEnabled ||
                mixer.weatherFxEnabled
            WallpaperPrefs.setVideoHudOverlayEnabled(context, needsOverlayOnVideo)
            if (mixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D) {
                WallpaperPrefs.setSelectedCharacterId(context, mixer.characterId)
            }
            WallpaperPrefs.setShowCharacterForMode(
                context = context,
                themeMode = item.linkedEngineMode,
                enabled = (mixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D),
                syncLegacyKey = true
            )
            return
        } else {
            WallpaperPrefs.setActiveCustomStudioId(context, "")
        }
        val desc = findDescriptor(item.themeId)
        val charId = desc?.linkedCharacterId
        if (!charId.isNullOrBlank() && item.showCharacterOnStage) {
            WallpaperPrefs.setSelectedCharacterId(context, charId)
        }
        WallpaperPrefs.setShowCharacterForMode(
            context = context,
            themeMode = item.linkedEngineMode,
            enabled = item.showCharacterOnStage,
            syncLegacyKey = true
        )
    }
}
// EOF_VERIFIED: ThemeLaunchCatalogV357.kt
