package com.nira.livewallpaper

import android.graphics.Color
import org.json.JSONObject

/**
 * Unified Theme Bundle Schema V3 (theme_bundle.json, schemaVersion = 3).
 * Decouples visual themes across Free Core, Curated Theme Packs, and NIRA Pass.
 */
data class ThemeBundleManifest(
    val schemaVersion: Int = SCHEMA_VERSION_V3,
    val themeId: String,
    val displayName: String,
    val tier: String = TIER_FREE,
    val priceHintThb: Int = 0,
    val engineMode: String = MODE_STAGE_25D,
    val colorDriveDefault: String = WallpaperPrefs.COLOR_DRIVE_BATTERY,
    val accentHex: String = "#00E5FF",
    val secondaryHex: String = "#0DF5AD",
    val stageId: String = "cyberlab_calm",
    val characterId: String = WallpaperPrefs.DEFAULT_CHARACTER_ID,
    val videoFile: String? = null,
    val posterFile: String? = null,
    val defaultDockForm: String = SmartDockStateManager.DOCK_HALO_CAPSULE,
    val description: String = ""
) {
    val accentArgb: Int
        get() = parseColorSafe(accentHex, 0xFF00E5FF.toInt())

    val secondaryArgb: Int
        get() = parseColorSafe(secondaryHex, 0xFF0DF5AD.toInt())

    fun toThemeModePref(): String = when (engineMode) {
        MODE_LIVE_SHADER -> WallpaperPrefs.THEME_LIVE_SHADER
        MODE_DIRECT_VIDEO, MODE_HYBRID_GL -> WallpaperPrefs.THEME_USER_VIDEO
        else -> WallpaperPrefs.THEME_25D_CYBERLAB
    }

    companion object {
        const val SCHEMA_VERSION_V3 = 3

        const val TIER_FREE = "free_core"
        const val TIER_CURATED_PACK = "curated_pack"
        const val TIER_NIRA_PASS = "nira_pass"

        const val MODE_STAGE_25D = "stage_25d"
        const val MODE_LIVE_SHADER = "live_shader"
        const val MODE_DIRECT_VIDEO = "direct_video"
        const val MODE_HYBRID_GL = "hybrid_gl"

        fun parseSafe(rawJson: String?, fallbackId: String): ThemeBundleManifest? {
            if (rawJson.isNullOrBlank()) return null
            return try {
                val root = JSONObject(rawJson)
                val themeId = root.optString("themeId", fallbackId).trim().ifEmpty { fallbackId }
                val displayName = root.optString("displayName", themeId).trim().ifEmpty { themeId }
                val tier = root.optString("tier", TIER_FREE).trim().lowercase()
                val engineMode = root.optString("engineMode", MODE_STAGE_25D).trim().lowercase()
                val colorDrive = root.optString("colorDriveDefault", WallpaperPrefs.COLOR_DRIVE_BATTERY).trim().lowercase()
                val paletteObj = root.optJSONObject("palette")
                val accentHex = paletteObj?.optString("accent", "#00E5FF")
                    ?: root.optString("accentHex", "#00E5FF")
                val secondaryHex = paletteObj?.optString("secondary", "#0DF5AD")
                    ?: root.optString("secondaryHex", "#0DF5AD")
                val assetsObj = root.optJSONObject("assets")
                val stageId = assetsObj?.optString("stageId", "cyberlab_calm")
                    ?: root.optString("stageId", "cyberlab_calm")
                val characterId = assetsObj?.optString("characterId", WallpaperPrefs.DEFAULT_CHARACTER_ID)
                    ?: root.optString("characterId", WallpaperPrefs.DEFAULT_CHARACTER_ID)
                val videoFile = assetsObj?.optString("videoFile", "")?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
                val posterFile = assetsObj?.optString("posterFile", "")?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
                val defaultDock = root.optString("defaultDockForm", SmartDockStateManager.DOCK_HALO_CAPSULE).trim()
                val desc = root.optString("description", "").trim()
                ThemeBundleManifest(
                    schemaVersion = root.optInt("schemaVersion", SCHEMA_VERSION_V3),
                    themeId = themeId,
                    displayName = displayName,
                    tier = tier,
                    priceHintThb = root.optInt("priceHintThb", 0).coerceAtLeast(0),
                    engineMode = engineMode,
                    colorDriveDefault = colorDrive,
                    accentHex = accentHex,
                    secondaryHex = secondaryHex,
                    stageId = stageId,
                    characterId = characterId,
                    videoFile = videoFile,
                    posterFile = posterFile,
                    defaultDockForm = defaultDock,
                    description = desc
                )
            } catch (_: Throwable) {
                null
            }
        }

        fun parseColorSafe(hex: String?, fallback: Int): Int {
            if (hex.isNullOrBlank()) return fallback
            return try {
                Color.parseColor(hex.trim())
            } catch (_: Throwable) {
                fallback
            }
        }
    }
}
// EOF_VERIFIED: ThemeBundleManifest.kt
