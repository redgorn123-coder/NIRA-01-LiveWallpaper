package com.nira.livewallpaper

/**
 * Character Anchor Coordinates for Modular Accessories (headAnchor, backAnchor, floatPetAnchor).
 */
data class CharacterAnchors(
    val headY: Float = 0.18f,
    val backY: Float = 0.42f,
    val floatPetX: Float = 0.78f,
    val floatPetY: Float = 0.34f
)

/**
 * Modular Character Manifest loaded from characters/<id>/character.json (Patch-First via PatchAssetResolver).
 * V3.1.0 (VC 10 — 2.5D Everyday Edition):
 * - Supports "25d_parallax" (Default), "approach_a" (Backward Compatible), "25d_rig_9part" (Reserved V3.2.0),
 *   and "3d_filament" (Dormant Experimental).
 * - Adds optional 2.5D maps (depthMap, normalMap, emissiveMap, packedMaps, smileImage) and strengths
 *   (depthStrength, specularStrength, ledSyncStrength) while preserving 100% of V3.0.2 fields.
 */
data class CharacterManifest(
    val id: String,
    val displayName: String,
    val version: String,
    val subtitle: String = "",
    val engineType: String = ENGINE_25D_PARALLAX,
    val bodyImage: String,
    val blinkImage: String?,
    val swayMask: String?,
    val smileImage: String? = "smile.png",
    val depthMap: String? = "depth.png",
    val normalMap: String? = "normal.png",
    val emissiveMap: String? = "emissive.png",
    val packedMaps: String? = "maps_packed.png",
    val modelGlb: String? = null,
    val animationType: String,
    val footAnchorY: Float,
    val pedestalAnchorY: Float,
    val scale: Float,
    val targetHeightM: Float = DEFAULT_TARGET_HEIGHT_M,
    val verticalFovDeg: Float = DEFAULT_VERTICAL_FOV_DEG,
    val lightingPreset: String = DEFAULT_LIGHTING_PRESET,
    val exposure: Float = DEFAULT_EXPOSURE,
    val batteryAuraBounce: Float = DEFAULT_BATTERY_AURA_BOUNCE,
    val trueAlpha: Boolean = TRUE_ALPHA,
    val outerRimOnly: Boolean = OUTER_RIM_ONLY,
    val rimLightStrength: Float = RIM_STRENGTH,
    val rimWidthPx: Float = RIM_WIDTH_PX,
    val breathingAmp: Float = BREATHING_AMP,
    val breathingSpeed: Float = BREATHING_SPEED,
    val hairSwayAmp: Float = HAIR_SWAY_AMP,
    val clothSwayAmp: Float = CLOTH_SWAY_AMP,
    val blinkIntervalMin: Float = BLINK_INTERVAL_MIN,
    val blinkIntervalMax: Float = BLINK_INTERVAL_MAX,
    val doubleBlinkChance: Float = DOUBLE_BLINK_CHANCE,
    val chargeGlowBoost: Float = CHARGE_GLOW_BOOST,
    val contactShadowAlpha: Float = CONTACT_SHADOW_ALPHA,
    val depthStrength: Float = DEPTH_STRENGTH,
    val specularStrength: Float = SPECULAR_STRENGTH,
    val ledSyncStrength: Float = LED_SYNC_STRENGTH,
    val isBuiltInSkin: Boolean = false,
    val anchors: CharacterAnchors = CharacterAnchors()
) {
    val assetDir: String get() = "characters/$id"
    val bodyAssetPath: String get() = "$assetDir/$bodyImage"
    val blinkAssetPath: String? get() = blinkImage?.takeIf { it.isNotBlank() }?.let { "$assetDir/$it" }
    val smileAssetPath: String? get() = smileImage?.takeIf { it.isNotBlank() }?.let { "$assetDir/$it" }
    val swayMaskAssetPath: String? get() = swayMask?.takeIf { it.isNotBlank() }?.let { "$assetDir/$it" }
    val depthMapAssetPath: String? get() = depthMap?.takeIf { it.isNotBlank() }?.let { "$assetDir/$it" }
    val normalMapAssetPath: String? get() = normalMap?.takeIf { it.isNotBlank() }?.let { "$assetDir/$it" }
    val emissiveMapAssetPath: String? get() = emissiveMap?.takeIf { it.isNotBlank() }?.let { "$assetDir/$it" }
    val packedMapsAssetPath: String? get() = packedMaps?.takeIf { it.isNotBlank() }?.let { "$assetDir/$it" }
    val modelGlbAssetPath: String?
        get() = modelGlb?.takeIf { it.isNotBlank() }?.let { raw ->
            if (raw.contains('/')) raw else "$assetDir/$raw"
        }

    val isFilament3D: Boolean
        get() = engineType.equals(ENGINE_3D_FILAMENT, ignoreCase = true) && !modelGlbAssetPath.isNullOrBlank()

    val isRig9PartReserved: Boolean
        get() = engineType.equals(ENGINE_25D_RIG_9PART, ignoreCase = true)

    companion object {
        const val ENGINE_25D_PARALLAX = "25d_parallax"
        const val ENGINE_APPROACH_A = "approach_a"
        const val ENGINE_25D_RIG_9PART = "25d_rig_9part"
        const val ENGINE_3D_FILAMENT = "3d_filament"

        // Forward-compatible V3.2.0 9-part articulated rig slot names
        val RIG_9PART_SLOTS: List<String> = listOf(
            "hair", "head_face", "left_arm", "right_arm", "torso", "neck", "waist", "right_leg", "left_leg"
        )

        // Stage 2A 3D Filament Camera & Lighting Defaults (Preserved 100%)
        const val DEFAULT_TARGET_HEIGHT_M = 1.65f
        const val DEFAULT_VERTICAL_FOV_DEG = 34.0f
        const val DEFAULT_LIGHTING_PRESET = "bright_studio"
        const val DEFAULT_EXPOSURE = 1.25f
        const val DEFAULT_BATTERY_AURA_BOUNCE = 0.45f

        // Locked Real-Code Spec Parameters — Phase 2.1 Approach A + V3.1.0 2.5D Everyday
        const val TRUE_ALPHA = true
        const val OUTER_RIM_ONLY = true
        const val RIM_STRENGTH = 0.42f
        const val RIM_WIDTH_PX = 2.2f
        const val BREATHING_AMP = 0.0060f
        const val BREATHING_SPEED = 1.45f
        const val HAIR_SWAY_AMP = 0.0075f
        const val CLOTH_SWAY_AMP = 0.0045f
        const val BLINK_INTERVAL_MIN = 2.8f
        const val BLINK_INTERVAL_MAX = 5.5f
        const val DOUBLE_BLINK_CHANCE = 0.15f
        const val CHARGE_GLOW_BOOST = 0.38f
        const val CONTACT_SHADOW_ALPHA = 0.52f
        const val DEPTH_STRENGTH = 0.022f
        const val SPECULAR_STRENGTH = 0.48f
        const val LED_SYNC_STRENGTH = 0.85f

        fun defaultNira01(): CharacterManifest = CharacterManifest(
            id = "nira_01",
            displayName = "NIRA 01 • Cyber Core (2.5D)",
            version = "3.1.0",
            subtitle = "Bundled APK Baseline",
            engineType = ENGINE_25D_PARALLAX,
            bodyImage = "body.png",
            blinkImage = "blink.png",
            swayMask = null,
            smileImage = "smile.png",
            depthMap = "depth.png",
            normalMap = "normal.png",
            emissiveMap = "emissive.png",
            packedMaps = "maps_packed.png",
            modelGlb = null,
            animationType = ENGINE_25D_PARALLAX,
            footAnchorY = 0.94f,
            pedestalAnchorY = 0.794f,
            scale = 0.68f,
            targetHeightM = DEFAULT_TARGET_HEIGHT_M,
            verticalFovDeg = DEFAULT_VERTICAL_FOV_DEG,
            lightingPreset = DEFAULT_LIGHTING_PRESET,
            exposure = DEFAULT_EXPOSURE,
            batteryAuraBounce = DEFAULT_BATTERY_AURA_BOUNCE,
            trueAlpha = TRUE_ALPHA,
            outerRimOnly = OUTER_RIM_ONLY,
            rimLightStrength = RIM_STRENGTH,
            rimWidthPx = RIM_WIDTH_PX,
            breathingAmp = BREATHING_AMP,
            breathingSpeed = BREATHING_SPEED,
            hairSwayAmp = HAIR_SWAY_AMP,
            clothSwayAmp = CLOTH_SWAY_AMP,
            blinkIntervalMin = BLINK_INTERVAL_MIN,
            blinkIntervalMax = BLINK_INTERVAL_MAX,
            doubleBlinkChance = DOUBLE_BLINK_CHANCE,
            chargeGlowBoost = CHARGE_GLOW_BOOST,
            contactShadowAlpha = CONTACT_SHADOW_ALPHA,
            depthStrength = DEPTH_STRENGTH,
            specularStrength = SPECULAR_STRENGTH,
            ledSyncStrength = LED_SYNC_STRENGTH,
            isBuiltInSkin = false,
            anchors = CharacterAnchors()
        )
    }
}
// EOF_VERIFIED: CharacterManifest.kt
