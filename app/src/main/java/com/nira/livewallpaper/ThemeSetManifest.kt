package com.nira.livewallpaper

import android.content.Context
import android.graphics.Color
import org.json.JSONObject

/**
 * Data-Driven 4-in-1 Cohesive Theme Set Schema (V3.5.0 / VC 22 — Pure JSONObject, Zero External Deps).
 * Parses `themes/<themeId>/theme_set.json` with sharedTokens, lockScreen, homeScreen, widgetSet, and iconSet.
 * Sandbox-Locked Flagship Defaults (`cyber_ai_set_01`):
 *   blurRadius = 16, dimOverlayAlpha = 0, transitionMs = 350, subjectScale = 0.92,
 *   liveFxIntensity = 0.4, clockModeDefault = "SMART_FIT",
 *   primaryColor = "#00E5FF", accentColor = "#F5D061",
 *   surfaceGlass = "rgba(18, 27, 46, 0.44)", borderStroke = "rgba(255, 255, 255, 0.45)".
 */
data class ThemeSharedTokens(
    val fontFamily: String = "Inter_Geometric",
    val primaryColorHex: String = "#00E5FF",
    val accentColorHex: String = "#F5D061",
    val surfaceGlassCss: String = "rgba(18, 27, 46, 0.44)",
    val borderStrokeCss: String = "rgba(255, 255, 255, 0.45)",
    val textPrimaryHex: String = "#FFFFFF"
) {
    val primaryArgb: Int get() = ThemeSetManifest.parseCssOrHexColor(primaryColorHex, 0xFF00E5FF.toInt())
    val accentArgb: Int get() = ThemeSetManifest.parseCssOrHexColor(accentColorHex, 0xFFF5D061.toInt())
    val surfaceGlassArgb: Int get() = ThemeSetManifest.parseCssOrHexColor(surfaceGlassCss, 0x70121B2E.toInt())
    val borderStrokeArgb: Int get() = ThemeSetManifest.parseCssOrHexColor(borderStrokeCss, 0x73FFFFFF.toInt())
    val textPrimaryArgb: Int get() = ThemeSetManifest.parseCssOrHexColor(textPrimaryHex, 0xFFFFFFFF.toInt())
}

data class ThemePricingSpec(
    val skuId: String = "free_core_cyberlab",
    val isProIncluded: Boolean = true,
    val priceThb: Int = 0
) {
    val isFree: Boolean get() = priceThb <= 0 || skuId.startsWith("free_", ignoreCase = true)
}

data class ThemeLockScreenSpec(
    val bgAsset: String = "cyberlab_calm.webp",
    val fgCutoutAsset: String = "nira_01_truealpha.webp",
    val liveFx: String = "CYBER_NEON_PARTICLES",
    val clockModeDefault: String = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
    val chargingFx: String = "BOTTOM_ENERGY_RING"
)

data class ThemeHomeScreenSpec(
    val transitionMs: Int = 350,
    val blurRadius: Int = 16,
    val dimOverlayAlpha: Float = 0.0f,
    val subjectScale: Float = 0.92f,
    val liveFxIntensity: Float = 0.40f
)

data class ThemeWidgetSetSpec(
    val style: String = "GLASS_FROSTED",
    val useSharedTokens: Boolean = true,
    val layouts: List<String> = listOf("CLOCK_WEATHER_MUSIC_4x2", "MINIMAL_CLOCK_2x2")
)

data class ThemeIconSetSpec(
    val shape: String = "SQUIRCLE",
    val useSharedTokens: Boolean = true,
    val glyphStyle: String = "OUTLINE_WHITE"
)

data class ThemeSetManifest(
    val themeId: String,
    val name: String,
    val subtitleTh: String = "",
    val sharedTokens: ThemeSharedTokens = ThemeSharedTokens(),
    val category: String = CAT_PACK_4IN1,
    val tags: List<String> = listOf("Live", "Widget", "Icons"),
    val rating: Float = 4.9f,
    val isFeatured: Boolean = false,
    val pricing: ThemePricingSpec = ThemePricingSpec(),
    val lockScreen: ThemeLockScreenSpec = ThemeLockScreenSpec(),
    val homeScreen: ThemeHomeScreenSpec = ThemeHomeScreenSpec(),
    val widgetSet: ThemeWidgetSetSpec = ThemeWidgetSetSpec(),
    val iconSet: ThemeIconSetSpec = ThemeIconSetSpec(),
    val linkedEngineMode: String = WallpaperPrefs.THEME_25D_CYBERLAB,
    val linkedThemeCatalogId: String = ThemeCatalog.THEME_CYBERLAB_25D,
    val proceduralBgTopArgb: Int = 0xFF0A192F.toInt(),
    val proceduralBgBottomArgb: Int = 0xFF040812.toInt(),
    val showCharacterOnStage: Boolean = true
) {
    /**
     * Synchronizes this ThemeSet's sharedTokens & sandbox-locked configuration into local WallpaperPrefs
     * without touching Cloud Firestore 10 Slots or locked modules.
     */
    fun applySharedTokensToLocalPrefs(context: Context) {
        WallpaperPrefs.setActiveThemeSetId(context, themeId)
        WallpaperPrefs.setActiveThemeId(context, linkedThemeCatalogId)
        WallpaperPrefs.setActiveThemeMode(context, linkedEngineMode)
        WallpaperPrefs.setShowCharacterEnabled(context, showCharacterOnStage)
        WallpaperPrefs.setHomeBlurEnabled(context, homeScreen.blurRadius > 0)

        val iconShape = when (iconSet.shape.trim().uppercase()) {
            "CIRCLE" -> IconPackVectorRenderer.SHAPE_CIRCLE
            "ROUNDED_SQUARE" -> IconPackVectorRenderer.SHAPE_ROUNDED_SQUARE
            "HEX_CYBER" -> IconPackVectorRenderer.SHAPE_HEX_CYBER
            else -> IconPackVectorRenderer.SHAPE_SQUIRCLE
        }
        val iconStyle = if (widgetSet.style.equals("OBSIDIAN_AMOLED", ignoreCase = true)) {
            IconPackVectorRenderer.STYLE_OBSIDIAN_NEON
        } else {
            IconPackVectorRenderer.STYLE_CYBER_GLASS
        }
        WallpaperPrefs.setIconPackShape(context, iconShape)
        WallpaperPrefs.setIconPackStyle(context, iconStyle)

        val glassMode = when (widgetSet.style.trim().uppercase()) {
            "OBSIDIAN_AMOLED" -> WallpaperPrefs.WIDGET_GLASS_AMOLED
            "CLEAR_GLASS" -> WallpaperPrefs.WIDGET_GLASS_CLEAR_30
            else -> WallpaperPrefs.WIDGET_GLASS_FROST_65
        }
        WallpaperPrefs.setWidgetGlassMode(context, glassMode)
        SmartDockBitmapRenderer.syncIconStyleFromPrefs(context, sharedTokens.primaryArgb)
    }

    companion object {
        const val CLOCK_MODE_SMART_FIT = "SMART_FIT"
        const val CLOCK_MODE_DEPTH_CLOCK = "DEPTH_CLOCK"

        const val CAT_ALL = "ALL"
        const val CAT_CHARACTER = "CHARACTER"
        const val CAT_PACK_4IN1 = "PACK_4IN1"
        const val CAT_MINIMAL = "MINIMAL"
        const val CAT_LIVE = "LIVE"

        fun normalizeClockMode(raw: String?): String {
            return when (raw?.trim()?.uppercase()) {
                CLOCK_MODE_DEPTH_CLOCK -> CLOCK_MODE_DEPTH_CLOCK
                else -> CLOCK_MODE_SMART_FIT
            }
        }

        fun flagshipCyberAiSet01(): ThemeSetManifest = ThemeSetManifest(
            themeId = "cyber_ai_set_01",
            name = "NIRA 01 CyberLab",
            subtitleTh = "ชุดครบเซต 4-in-1 • Lock คมชัด + Home พรีเบลอ 16px (ไม่ดรอปแสง)",
            sharedTokens = ThemeSharedTokens(
                fontFamily = "Inter_Geometric",
                primaryColorHex = "#00E5FF",
                accentColorHex = "#F5D061",
                surfaceGlassCss = "rgba(18, 27, 46, 0.44)",
                borderStrokeCss = "rgba(255, 255, 255, 0.45)",
                textPrimaryHex = "#FFFFFF"
            ),
            category = CAT_PACK_4IN1,
            tags = listOf("Live", "Widget", "Icons"),
            rating = 4.9f,
            isFeatured = true,
            pricing = ThemePricingSpec(skuId = "free_core_cyberlab", isProIncluded = true, priceThb = 0),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = "cyberlab_calm.webp",
                fgCutoutAsset = "nira_01_truealpha.webp",
                liveFx = "CYBER_NEON_PARTICLES",
                clockModeDefault = CLOCK_MODE_SMART_FIT,
                chargingFx = "BOTTOM_ENERGY_RING"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = 16,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.40f
            ),
            widgetSet = ThemeWidgetSetSpec(
                style = "GLASS_FROSTED",
                useSharedTokens = true,
                layouts = listOf("CLOCK_WEATHER_MUSIC_4x2", "MINIMAL_CLOCK_2x2")
            ),
            iconSet = ThemeIconSetSpec(
                shape = "SQUIRCLE",
                useSharedTokens = true,
                glyphStyle = "OUTLINE_WHITE"
            ),
            linkedEngineMode = WallpaperPrefs.THEME_25D_CYBERLAB,
            linkedThemeCatalogId = ThemeCatalog.THEME_CYBERLAB_25D,
            proceduralBgTopArgb = 0xFF0A1E38.toInt(),
            proceduralBgBottomArgb = 0xFF050A14.toInt(),
            showCharacterOnStage = true
        )

        fun parseJsonSafe(rawJson: String?, fallback: ThemeSetManifest = flagshipCyberAiSet01()): ThemeSetManifest {
            if (rawJson.isNullOrBlank()) return fallback
            return try {
                val root = JSONObject(rawJson)
                val id = root.optString("themeId", fallback.themeId).trim().ifEmpty { fallback.themeId }
                val name = root.optString("name", fallback.name).trim().ifEmpty { fallback.name }
                val cat = root.optString("category", fallback.category).trim().ifEmpty { fallback.category }

                val stObj = root.optJSONObject("sharedTokens")
                val tokens = if (stObj != null) {
                    ThemeSharedTokens(
                        fontFamily = stObj.optString("fontFamily", fallback.sharedTokens.fontFamily),
                        primaryColorHex = stObj.optString("primaryColor", fallback.sharedTokens.primaryColorHex),
                        accentColorHex = stObj.optString("accentColor", fallback.sharedTokens.accentColorHex),
                        surfaceGlassCss = stObj.optString("surfaceGlass", fallback.sharedTokens.surfaceGlassCss),
                        borderStrokeCss = stObj.optString("borderStroke", fallback.sharedTokens.borderStrokeCss),
                        textPrimaryHex = stObj.optString("textPrimary", fallback.sharedTokens.textPrimaryHex)
                    )
                } else {
                    fallback.sharedTokens
                }

                val prObj = root.optJSONObject("pricing")
                val pricing = if (prObj != null) {
                    ThemePricingSpec(
                        skuId = prObj.optString("skuId", fallback.pricing.skuId),
                        isProIncluded = prObj.optBoolean("isProIncluded", fallback.pricing.isProIncluded),
                        priceThb = prObj.optInt("priceThb", fallback.pricing.priceThb).coerceAtLeast(0)
                    )
                } else {
                    fallback.pricing
                }

                val lsObj = root.optJSONObject("lockScreen")
                val lockSpec = if (lsObj != null) {
                    ThemeLockScreenSpec(
                        bgAsset = lsObj.optString("bgAsset", fallback.lockScreen.bgAsset),
                        fgCutoutAsset = lsObj.optString("fgCutoutAsset", fallback.lockScreen.fgCutoutAsset),
                        liveFx = lsObj.optString("liveFx", fallback.lockScreen.liveFx),
                        clockModeDefault = normalizeClockMode(lsObj.optString("clockModeDefault", fallback.lockScreen.clockModeDefault)),
                        chargingFx = lsObj.optString("chargingFx", fallback.lockScreen.chargingFx)
                    )
                } else {
                    fallback.lockScreen
                }

                val hsObj = root.optJSONObject("homeScreen")
                val homeSpec = if (hsObj != null) {
                    ThemeHomeScreenSpec(
                        transitionMs = hsObj.optInt("transitionMs", fallback.homeScreen.transitionMs).coerceIn(120, 800),
                        blurRadius = hsObj.optInt("blurRadius", fallback.homeScreen.blurRadius).coerceIn(0, 25),
                        dimOverlayAlpha = hsObj.optDouble("dimOverlayAlpha", fallback.homeScreen.dimOverlayAlpha.toDouble())
                            .toFloat().coerceIn(0.0f, 0.85f),
                        subjectScale = hsObj.optDouble("subjectScale", fallback.homeScreen.subjectScale.toDouble())
                            .toFloat().coerceIn(0.65f, 1.05f),
                        liveFxIntensity = hsObj.optDouble("liveFxIntensity", fallback.homeScreen.liveFxIntensity.toDouble())
                            .toFloat().coerceIn(0.0f, 1.0f)
                    )
                } else {
                    fallback.homeScreen
                }

                val wsObj = root.optJSONObject("widgetSet")
                val widgetSpec = if (wsObj != null) {
                    val arr = wsObj.optJSONArray("layouts")
                    val layouts = mutableListOf<String>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val s = arr.optString(i, "").trim()
                            if (s.isNotEmpty()) layouts.add(s)
                        }
                    }
                    ThemeWidgetSetSpec(
                        style = wsObj.optString("style", fallback.widgetSet.style),
                        useSharedTokens = wsObj.optBoolean("useSharedTokens", fallback.widgetSet.useSharedTokens),
                        layouts = if (layouts.isNotEmpty()) layouts else fallback.widgetSet.layouts
                    )
                } else {
                    fallback.widgetSet
                }

                val isObj = root.optJSONObject("iconSet")
                val iconSpec = if (isObj != null) {
                    ThemeIconSetSpec(
                        shape = isObj.optString("shape", fallback.iconSet.shape),
                        useSharedTokens = isObj.optBoolean("useSharedTokens", fallback.iconSet.useSharedTokens),
                        glyphStyle = isObj.optString("glyphStyle", fallback.iconSet.glyphStyle)
                    )
                } else {
                    fallback.iconSet
                }

                fallback.copy(
                    themeId = id,
                    name = name,
                    sharedTokens = tokens,
                    category = cat,
                    pricing = pricing,
                    lockScreen = lockSpec,
                    homeScreen = homeSpec,
                    widgetSet = widgetSpec,
                    iconSet = iconSpec
                )
            } catch (_: Throwable) {
                fallback
            }
        }

        fun parseCssOrHexColor(raw: String?, fallback: Int): Int {
            val s = raw?.trim().orEmpty()
            if (s.isEmpty()) return fallback
            return try {
                if (s.startsWith("#")) {
                    Color.parseColor(s)
                } else if (s.startsWith("rgba(", ignoreCase = true) && s.endsWith(")")) {
                    val inner = s.substring(5, s.length - 1)
                    val parts = inner.split(',').map { p: String -> p.trim() }
                    if (parts.size == 4) {
                        val r = parts[0].toInt().coerceIn(0, 255)
                        val g = parts[1].toInt().coerceIn(0, 255)
                        val b = parts[2].toInt().coerceIn(0, 255)
                        val aF = parts[3].toFloat().coerceIn(0.0f, 1.0f)
                        Color.argb((aF * 255f).toInt().coerceIn(0, 255), r, g, b)
                    } else {
                        fallback
                    }
                } else {
                    fallback
                }
            } catch (_: Throwable) {
                fallback
            }
        }
    }
}
// EOF_VERIFIED: ThemeSetManifest.kt
