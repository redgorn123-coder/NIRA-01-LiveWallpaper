package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject

/**
 * Auto-discovers 3 Standard 2.5D Skins (8572/8568/8565), bundled nira_01 baseline,
 * custom 2.5D/9-part packs, and Dormant 3D Filament (.glb) packs across
 * nira_vault, patches_active, and bundled APK assets via PatchAssetResolver.
 */
object CharacterRegistry {
    private const val CHARACTERS_ROOT = "characters"

    const val SKIN_TACTICAL = "nira_01_tactical"
    const val SKIN_BODYSUIT = "nira_01_bodysuit"
    const val SKIN_CASUAL = "nira_01_casual"

    val STANDARD_SKIN_IDS: List<String> = listOf(SKIN_TACTICAL, SKIN_BODYSUIT, SKIN_CASUAL)

    private fun buildStandardSkins(): List<CharacterManifest> {
        val base = CharacterManifest.defaultNira01()
        return listOf(
            base.copy(
                id = SKIN_TACTICAL,
                displayName = "Tactical Shorts",
                subtitle = "NIRA 01 Tactical Armor & Shorts (8572)",
                engineType = CharacterManifest.ENGINE_25D_PARALLAX,
                isBuiltInSkin = true
            ),
            base.copy(
                id = SKIN_BODYSUIT,
                displayName = "Cyber Bodysuit",
                subtitle = "Full Cyber Bodysuit (8568)",
                engineType = CharacterManifest.ENGINE_25D_PARALLAX,
                isBuiltInSkin = true
            ),
            base.copy(
                id = SKIN_CASUAL,
                displayName = "Casual Cyber",
                subtitle = "Navy-Black Sleeveless Cyber Dress (8565)",
                engineType = CharacterManifest.ENGINE_25D_PARALLAX,
                isBuiltInSkin = true
            )
        )
    }

    fun listStandardSkins(context: Context): List<CharacterManifest> {
        val byId = LinkedHashMap<String, CharacterManifest>()
        for (skin in buildStandardSkins()) {
            val manifestPath = "$CHARACTERS_ROOT/${skin.id}/character.json"
            val parsed = parseManifestSafe(context, skin.id, manifestPath)
            byId[skin.id] = if (parsed != null) {
                parsed.copy(
                    displayName = skin.displayName,
                    subtitle = skin.subtitle,
                    isBuiltInSkin = true
                )
            } else {
                skin
            }
        }
        return byId.values.toList()
    }

    fun listCharacters(context: Context): List<CharacterManifest> {
        val byId = LinkedHashMap<String, CharacterManifest>()
        // 1. Always register the 3 standard 2.5D skins first
        for (skin in listStandardSkins(context)) {
            byId[skin.id] = skin
        }
        // 2. Merge all discovered directories across nira_vault, patches_active, bundled assets
        val dirs = PatchAssetResolver.listMergedSubdirs(context, CHARACTERS_ROOT)
        for (dirName in dirs) {
            if (dirName.equals(PatchAssetResolver.SHARED_MAPS_FOLDER, ignoreCase = true)) continue
            val manifestPath = "$CHARACTERS_ROOT/$dirName/character.json"
            val parsed = parseManifestSafe(context, dirName, manifestPath)
            if (parsed != null) {
                val existing = byId[parsed.id]
                byId[parsed.id] = if (existing != null && existing.isBuiltInSkin) {
                    parsed.copy(
                        displayName = existing.displayName,
                        subtitle = existing.subtitle,
                        isBuiltInSkin = true
                    )
                } else {
                    parsed
                }
            } else if (!byId.containsKey(dirName) && PatchAssetResolver.exists(context, "$CHARACTERS_ROOT/$dirName/body.png")) {
                byId[dirName] = CharacterManifest.defaultNira01().copy(
                    id = dirName,
                    displayName = dirName,
                    subtitle = "nira_vault 2.5D Pack"
                )
            }
        }
        if (byId.isEmpty()) {
            byId["nira_01"] = CharacterManifest.defaultNira01()
        }
        return byId.values.toList()
    }

    fun getCharacter(context: Context, characterId: String): CharacterManifest {
        val list = listCharacters(context)
        return list.firstOrNull { it.id.equals(characterId, ignoreCase = true) }
            ?: list.firstOrNull { it.id == WallpaperPrefs.DEFAULT_CHARACTER_ID }
            ?: list.firstOrNull { it.id == WallpaperPrefs.FALLBACK_CHARACTER_ID }
            ?: list.first()
    }

    fun hasAssetFile(context: Context, assetPath: String): Boolean {
        return PatchAssetResolver.exists(context, assetPath)
    }

    fun getSkinBadgeLabel(context: Context, skinId: String): String {
        val directVault = PatchAssetResolver.resolveLocalFile(context, "characters/$skinId/body.png") != null
        val aliasVault = skinId == SKIN_TACTICAL &&
            PatchAssetResolver.resolveLocalFile(context, "characters/nira_01/body.png") != null
        return when {
            directVault -> "nira_vault Ready"
            aliasVault -> "Vault Alias Ready"
            skinId == SKIN_TACTICAL -> "Built-in (Ready)"
            else -> "Base (Pending .zip)"
        }
    }

    private fun optNullableString(primary: JSONObject?, fallback: JSONObject, key: String, defaultVal: String?): String? {
        if (primary != null && primary.has(key)) {
            if (primary.isNull(key)) return null
            val v = primary.optString(key, "").trim()
            return v.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        }
        if (fallback.has(key)) {
            if (fallback.isNull(key)) return null
            val v = fallback.optString(key, "").trim()
            return v.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        }
        return defaultVal
    }

    private fun optFloatNested(primary: JSONObject?, fallback: JSONObject, key: String, altKey: String?, defaultVal: Float): Float {
        if (primary != null) {
            if (primary.has(key) && !primary.isNull(key)) return primary.optDouble(key, defaultVal.toDouble()).toFloat()
            if (altKey != null && primary.has(altKey) && !primary.isNull(altKey)) return primary.optDouble(altKey, defaultVal.toDouble()).toFloat()
        }
        if (fallback.has(key) && !fallback.isNull(key)) return fallback.optDouble(key, defaultVal.toDouble()).toFloat()
        if (altKey != null && fallback.has(altKey) && !fallback.isNull(altKey)) return fallback.optDouble(altKey, defaultVal.toDouble()).toFloat()
        return defaultVal
    }

    private fun optBoolNested(primary: JSONObject?, fallback: JSONObject, key: String, defaultVal: Boolean): Boolean {
        if (primary != null && primary.has(key) && !primary.isNull(key)) {
            return primary.optBoolean(key, defaultVal)
        }
        if (fallback.has(key) && !fallback.isNull(key)) {
            return fallback.optBoolean(key, defaultVal)
        }
        return defaultVal
    }

    private fun parseManifestSafe(
        context: Context,
        folderId: String,
        manifestPath: String
    ): CharacterManifest? {
        return try {
            val raw = PatchAssetResolver.readTextAsset(context, manifestPath) ?: return null
            val obj = JSONObject(raw)
            val assetsObj = obj.optJSONObject("assets")
            val appAObj = obj.optJSONObject("approachA")
            val compatObj = obj.optJSONObject("compatibility")
            val filamentObj = obj.optJSONObject("filament") ?: obj.optJSONObject("render3d")

            val id = obj.optString("id", folderId).trim().ifEmpty { folderId }
            val displayName = obj.optString("displayName", id).trim().ifEmpty { id }
            val subtitle = obj.optString("subtitle", "").trim()
            val version = obj.optString("version", "3.1.0").trim().ifEmpty { "3.1.0" }

            val modelGlb = optNullableString(assetsObj, obj, "modelGlb", null)
                ?: optNullableString(filamentObj, obj, "modelGlb", null)
                ?: optNullableString(assetsObj, obj, "model", null)

            val rawEngine = optNullableString(compatObj, obj, "engineType", null)
                ?: optNullableString(filamentObj, obj, "engineType", null)

            val engineType = when {
                !rawEngine.isNullOrBlank() -> rawEngine.lowercase()
                !modelGlb.isNullOrBlank() -> CharacterManifest.ENGINE_3D_FILAMENT
                else -> CharacterManifest.ENGINE_25D_PARALLAX
            }

            val bodyImage = optNullableString(assetsObj, obj, "bodyImage", "body.png") ?: "body.png"
            val blinkImage = optNullableString(assetsObj, obj, "blinkImage", "blink.png")
            val smileImage = optNullableString(assetsObj, obj, "smileImage", "smile.png")
            val swayMask = optNullableString(assetsObj, obj, "swayMask", null)
            val depthMap = optNullableString(assetsObj, obj, "depthMap", "depth.png")
            val normalMap = optNullableString(assetsObj, obj, "normalMap", "normal.png")
            val emissiveMap = optNullableString(assetsObj, obj, "emissiveMap", "emissive.png")
            val packedMaps = optNullableString(assetsObj, obj, "packedMaps", "maps_packed.png")

            val animationType = obj.optString("animationType", engineType).trim().ifEmpty { engineType }
            val footAnchorY = obj.optDouble("footAnchorY", 0.94).toFloat().coerceIn(0.50f, 1.00f)
            val pedestalAnchorY = obj.optDouble("pedestalAnchorY", 0.794).toFloat().coerceIn(0.50f, 0.95f)
            val scale = obj.optDouble("scale", 0.68).toFloat().coerceIn(0.30f, 1.15f)

            val targetHeightM = optFloatNested(filamentObj, obj, "targetHeightM", null, CharacterManifest.DEFAULT_TARGET_HEIGHT_M)
                .coerceIn(0.80f, 2.50f)
            val verticalFovDeg = optFloatNested(filamentObj, obj, "verticalFovDeg", null, CharacterManifest.DEFAULT_VERTICAL_FOV_DEG)
                .coerceIn(22.0f, 55.0f)
            val lightingPreset = optNullableString(filamentObj, obj, "lightingPreset", CharacterManifest.DEFAULT_LIGHTING_PRESET)
                ?.lowercase()
                ?.takeIf { it == "bright_studio" || it == "cyber_night" }
                ?: CharacterManifest.DEFAULT_LIGHTING_PRESET
            val exposure = optFloatNested(filamentObj, obj, "exposure", null, CharacterManifest.DEFAULT_EXPOSURE)
                .coerceIn(0.50f, 2.50f)
            val batteryAuraBounce = optFloatNested(filamentObj, obj, "batteryAuraBounce", null, CharacterManifest.DEFAULT_BATTERY_AURA_BOUNCE)
                .coerceIn(0.0f, 1.50f)

            val trueAlpha = optBoolNested(appAObj, obj, "trueAlpha", CharacterManifest.TRUE_ALPHA)
            val outerRimOnly = optBoolNested(appAObj, obj, "outerRimOnly", CharacterManifest.OUTER_RIM_ONLY)
            val rimStrength = optFloatNested(appAObj, obj, "rimStrength", "rimLightStrength", CharacterManifest.RIM_STRENGTH)
                .coerceIn(0.0f, 1.50f)
            val rimWidthPx = optFloatNested(appAObj, obj, "rimWidthPx", null, CharacterManifest.RIM_WIDTH_PX)
                .coerceIn(0.5f, 8.0f)
            val breathingAmp = optFloatNested(appAObj, obj, "breathingAmp", null, CharacterManifest.BREATHING_AMP)
                .coerceIn(0.0f, 0.025f)
            val breathingSpeed = optFloatNested(appAObj, obj, "breathingSpeed", null, CharacterManifest.BREATHING_SPEED)
                .coerceIn(0.2f, 5.0f)
            val hairSwayAmp = optFloatNested(appAObj, obj, "hairSwayAmp", null, CharacterManifest.HAIR_SWAY_AMP)
                .coerceIn(0.0f, 0.04f)
            val clothSwayAmp = optFloatNested(appAObj, obj, "clothSwayAmp", null, CharacterManifest.CLOTH_SWAY_AMP)
                .coerceIn(0.0f, 0.04f)
            val blinkMin = optFloatNested(appAObj, obj, "blinkIntervalMin", null, CharacterManifest.BLINK_INTERVAL_MIN)
                .coerceIn(1.0f, 12.0f)
            val blinkMax = optFloatNested(appAObj, obj, "blinkIntervalMax", null, CharacterManifest.BLINK_INTERVAL_MAX)
                .coerceIn(blinkMin + 0.5f, 20.0f)
            val doubleBlinkChance = optFloatNested(appAObj, obj, "doubleBlinkChance", null, CharacterManifest.DOUBLE_BLINK_CHANCE)
                .coerceIn(0.0f, 0.80f)
            val chargeGlowBoost = optFloatNested(appAObj, obj, "chargeGlowBoost", null, CharacterManifest.CHARGE_GLOW_BOOST)
                .coerceIn(0.0f, 1.50f)
            val contactShadowAlpha = optFloatNested(appAObj, obj, "contactShadowAlpha", null, CharacterManifest.CONTACT_SHADOW_ALPHA)
                .coerceIn(0.0f, 0.90f)
            val depthStrength = optFloatNested(appAObj, obj, "depthStrength", null, CharacterManifest.DEPTH_STRENGTH)
                .coerceIn(0.0f, 0.06f)
            val specularStrength = optFloatNested(appAObj, obj, "specularStrength", null, CharacterManifest.SPECULAR_STRENGTH)
                .coerceIn(0.0f, 1.50f)
            val ledSyncStrength = optFloatNested(appAObj, obj, "ledSyncStrength", null, CharacterManifest.LED_SYNC_STRENGTH)
                .coerceIn(0.0f, 1.50f)

            val anchorsObj = obj.optJSONObject("anchors")
            val anchors = if (anchorsObj != null) {
                CharacterAnchors(
                    headY = anchorsObj.optDouble("headY", 0.18).toFloat().coerceIn(0.02f, 0.50f),
                    backY = anchorsObj.optDouble("backY", 0.42).toFloat().coerceIn(0.10f, 0.80f),
                    floatPetX = anchorsObj.optDouble("floatPetX", 0.78).toFloat().coerceIn(0.05f, 0.95f),
                    floatPetY = anchorsObj.optDouble("floatPetY", 0.34).toFloat().coerceIn(0.05f, 0.85f)
                )
            } else {
                CharacterAnchors()
            }

            CharacterManifest(
                id = id,
                displayName = displayName,
                version = version,
                subtitle = subtitle,
                engineType = engineType,
                bodyImage = bodyImage,
                blinkImage = blinkImage,
                swayMask = swayMask,
                smileImage = smileImage,
                depthMap = depthMap,
                normalMap = normalMap,
                emissiveMap = emissiveMap,
                packedMaps = packedMaps,
                modelGlb = modelGlb,
                animationType = animationType,
                footAnchorY = footAnchorY,
                pedestalAnchorY = pedestalAnchorY,
                scale = scale,
                targetHeightM = targetHeightM,
                verticalFovDeg = verticalFovDeg,
                lightingPreset = lightingPreset,
                exposure = exposure,
                batteryAuraBounce = batteryAuraBounce,
                trueAlpha = trueAlpha,
                outerRimOnly = outerRimOnly,
                rimLightStrength = rimStrength,
                rimWidthPx = rimWidthPx,
                breathingAmp = breathingAmp,
                breathingSpeed = breathingSpeed,
                hairSwayAmp = hairSwayAmp,
                clothSwayAmp = clothSwayAmp,
                blinkIntervalMin = blinkMin,
                blinkIntervalMax = blinkMax,
                doubleBlinkChance = doubleBlinkChance,
                chargeGlowBoost = chargeGlowBoost,
                contactShadowAlpha = contactShadowAlpha,
                depthStrength = depthStrength,
                specularStrength = specularStrength,
                ledSyncStrength = ledSyncStrength,
                isBuiltInSkin = false,
                anchors = anchors
            )
        } catch (_: Exception) {
            null
        }
    }
}
// EOF_VERIFIED: CharacterRegistry.kt
