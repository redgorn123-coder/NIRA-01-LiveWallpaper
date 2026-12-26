package com.nira.livewallpaper

import android.content.Context

/**
 * Unified Schema V3 Theme Catalog & Read-Only Entitlement Gate (V3.3.0 -> V3.3.1).
 * - Merges built-in Starter Themes (Free Core, Curated Pack, NIRA Pass) with on-demand
 *   nira_vault/themes/{themeId}/theme_bundle.json bundles.
 * - INTERNAL_TESTING_PREVIEW_UNLOCK = true allows full QA preview before Play Billing in V3.4.0.
 */
object ThemeCatalog {
    const val INTERNAL_TESTING_PREVIEW_UNLOCK = true

    const val THEME_CYBERLAB_25D = "nira_cyberlab_25d"
    const val THEME_OBSIDIAN_SHADER = "nira_obsidian_shader"
    const val THEME_USER_LOCAL_VIDEO = "nira_user_local_video"
    const val THEME_ROYAL_GOLD_25D = "nira_royal_gold_25d"
    const val THEME_NEON_OVERDRIVE_PASS = "nira_neon_overdrive_pass"

    private val BUILTIN_THEMES: List<ThemeBundleManifest> = listOf(
        ThemeBundleManifest(
            themeId = THEME_CYBERLAB_25D,
            displayName = "NIRA CyberLab 2.5D",
            tier = ThemeBundleManifest.TIER_FREE,
            priceHintThb = 0,
            engineMode = ThemeBundleManifest.MODE_STAGE_25D,
            colorDriveDefault = WallpaperPrefs.COLOR_DRIVE_BATTERY,
            accentHex = "#00E5FF",
            secondaryHex = "#0DF5AD",
            stageId = "cyberlab_calm",
            characterId = WallpaperPrefs.DEFAULT_CHARACTER_ID,
            defaultDockForm = SmartDockStateManager.DOCK_HALO_CAPSULE,
            description = "Stage-Locked 2.5D + 60-Tick Pedestal + Bevel AO 0.68"
        ),
        ThemeBundleManifest(
            themeId = THEME_OBSIDIAN_SHADER,
            displayName = "Obsidian Live Shader",
            tier = ThemeBundleManifest.TIER_FREE,
            priceHintThb = 0,
            engineMode = ThemeBundleManifest.MODE_LIVE_SHADER,
            colorDriveDefault = WallpaperPrefs.COLOR_DRIVE_BATTERY,
            accentHex = "#00E5FF",
            secondaryHex = "#38BDF8",
            stageId = "cyberlab_calm",
            characterId = WallpaperPrefs.DEFAULT_CHARACTER_ID,
            defaultDockForm = SmartDockStateManager.DOCK_HALO_CAPSULE,
            description = "Character-free minimal mode for maximum battery savings"
        ),
        ThemeBundleManifest(
            themeId = THEME_USER_LOCAL_VIDEO,
            displayName = "Local Device Video (SAF)",
            tier = ThemeBundleManifest.TIER_FREE,
            priceHintThb = 0,
            engineMode = ThemeBundleManifest.MODE_DIRECT_VIDEO,
            colorDriveDefault = WallpaperPrefs.COLOR_DRIVE_BATTERY,
            accentHex = "#0DF5AD",
            secondaryHex = "#00E5FF",
            stageId = "cyberlab_calm",
            characterId = WallpaperPrefs.DEFAULT_CHARACTER_ID,
            defaultDockForm = SmartDockStateManager.DOCK_HALO_CAPSULE,
            description = "Direct Fast Path (0% OpenGL) or 2.5D Hybrid GL overlay"
        ),
        ThemeBundleManifest(
            themeId = THEME_ROYAL_GOLD_25D,
            displayName = "Royal Gold Sovereign",
            tier = ThemeBundleManifest.TIER_CURATED_PACK,
            priceHintThb = 39,
            engineMode = ThemeBundleManifest.MODE_STAGE_25D,
            colorDriveDefault = WallpaperPrefs.COLOR_DRIVE_THEME,
            accentHex = "#F5B82E",
            secondaryHex = "#FFE082",
            stageId = "cyberlab_calm",
            characterId = WallpaperPrefs.DEFAULT_CHARACTER_ID,
            defaultDockForm = SmartDockStateManager.DOCK_ORBIT_RING,
            description = "Executive gold palette + Orbit Ring & Material You sync"
        ),
        ThemeBundleManifest(
            themeId = THEME_NEON_OVERDRIVE_PASS,
            displayName = "Cyber Overdrive Command",
            tier = ThemeBundleManifest.TIER_NIRA_PASS,
            priceHintThb = 59,
            engineMode = ThemeBundleManifest.MODE_STAGE_25D,
            colorDriveDefault = WallpaperPrefs.COLOR_DRIVE_BATTERY,
            accentHex = "#38BDF8",
            secondaryHex = "#0DF5AD",
            stageId = "cyberlab_calm",
            characterId = WallpaperPrefs.DEFAULT_CHARACTER_ID,
            defaultDockForm = SmartDockStateManager.DOCK_CYBER_DECK,
            description = "Full theme set paired with Cyber Command Deck 4x2 + 1-Tap NIRA AI"
        )
    )

    fun listAllThemes(context: Context): List<ThemeBundleManifest> {
        val byId = LinkedHashMap<String, ThemeBundleManifest>()
        for (item in BUILTIN_THEMES) {
            byId[item.themeId] = item
        }
        val vaultDirs = PatchAssetResolver.listMergedSubdirs(context, "themes")
        for (dir in vaultDirs) {
            val raw = PatchAssetResolver.readTextAsset(context, "themes/$dir/theme_bundle.json")
            val parsed = ThemeBundleManifest.parseSafe(raw, dir)
            if (parsed != null) {
                byId[parsed.themeId] = parsed
            }
        }
        return byId.values.toList()
    }

    fun getActiveTheme(context: Context): ThemeBundleManifest {
        BatteryAuraPalette.setActivePaletteId(WallpaperPrefs.getBatteryPaletteId(context))
        val id = WallpaperPrefs.getActiveThemeId(context)
        val baseTheme = if (CustomStudioThemeStore.isCustomStudioThemeId(id)) {
            val rec = CustomStudioThemeStore.loadCustomPack(context, id)
            if (rec != null) {
                CustomStudioThemeStore.toThemeBundleManifest(rec)
            } else {
                val all = listAllThemes(context)
                all.firstOrNull { item: ThemeBundleManifest -> item.themeId.equals(id, ignoreCase = true) }
                    ?: all.first()
            }
        } else {
            val all = listAllThemes(context)
            all.firstOrNull { item: ThemeBundleManifest -> item.themeId.equals(id, ignoreCase = true) }
                ?: all.first()
        }
        val synced = com.nira.livewallpaper.theme.ColorMoodCatalog.resolveDualToneSync(
            moodPresetId = WallpaperPrefs.getColorMoodPresetId(context),
            customPrimaryHex = WallpaperPrefs.getCustomAccentPrimaryHex(context),
            customSecondaryHex = WallpaperPrefs.getCustomAccentSecondaryHex(context),
            fallbackPrimaryHex = baseTheme.accentHex,
            fallbackSecondaryHex = baseTheme.secondaryHex
        )
        return if (synced.isOverrideActive) {
            baseTheme.copy(
                accentHex = synced.primaryHex,
                secondaryHex = synced.secondaryHex
            )
        } else {
            baseTheme
        }
    }

    fun isThemeUnlocked(theme: ThemeBundleManifest, entitlements: UserEntitlements): Boolean {
        if (theme.tier == ThemeBundleManifest.TIER_FREE) return true
        if (INTERNAL_TESTING_PREVIEW_UNLOCK) return true
        return theme.themeId in entitlements.ownedThemes ||
            theme.themeId in entitlements.ownedItems ||
            entitlements.hasNiraPass
    }

    fun isDockFormUnlocked(dockFormId: String, entitlements: UserEntitlements): Boolean {
        if (dockFormId == SmartDockStateManager.DOCK_HALO_CAPSULE) return true
        if (INTERNAL_TESTING_PREVIEW_UNLOCK) return true
        return entitlements.hasNiraPass || dockFormId in entitlements.ownedItems
    }

    fun tierDisplayBadge(theme: ThemeBundleManifest, entitlements: UserEntitlements): String {
        return when (theme.tier) {
            ThemeBundleManifest.TIER_FREE -> "FREE CORE"
            ThemeBundleManifest.TIER_CURATED_PACK -> {
                if (isThemeUnlocked(theme, entitlements)) {
                    if (INTERNAL_TESTING_PREVIEW_UNLOCK) "CURATED • PREVIEW" else "OWNED"
                } else {
                    "THB ${theme.priceHintThb.coerceAtLeast(39)}"
                }
            }
            ThemeBundleManifest.TIER_NIRA_PASS -> {
                if (isThemeUnlocked(theme, entitlements)) {
                    if (INTERNAL_TESTING_PREVIEW_UNLOCK) "NIRA PASS • PREVIEW" else "NIRA PASS"
                } else {
                    "NIRA PASS"
                }
            }
            else -> "PACK"
        }
    }
}
// EOF_VERIFIED: ThemeCatalog.kt
