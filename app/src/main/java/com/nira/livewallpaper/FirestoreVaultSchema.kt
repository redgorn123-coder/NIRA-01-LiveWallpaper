package com.nira.livewallpaper

import org.json.JSONObject

/**
 * Cloud Firestore Schema v1 — 10 Modular Slots & Read-Only Entitlement/Catalog Models.
 * Matches published Strict Security Rules on Firebase Project NIRA-Ecosystem (asia-southeast1):
 * - Owner Read/Write:
 *     users/{uid}
 *     users/{uid}/config/livewallpaper (10 Modular Slots + activePatchVersion + updatedAt)
 *     users/{uid}/loadouts/{loadoutId}
 * - Client Read-Only (NEVER written by client):
 *     users/{uid}/inventory/entitlements
 *     users/{uid}/purchases/{orderId}
 *     catalog/{docId}
 * - Device-Local Keys (FPS, Gyro, Unlock Greeting, 3D Experimental, Dimmer, Quality) are NEVER uploaded.
 */
data class Modular10SlotsConfig(
    val character: String = WallpaperPrefs.DEFAULT_CHARACTER_ID,
    val animationPack: String = "25d_parallax_default",
    val voicePack: String? = null,
    val pedestal: String = "ped_cyber_ring_3",
    val chargeFx: String = "fx_battery_cyan",
    val stage: String = "cyberlab_calm",
    val lockscreenPack: String? = null,
    val accessory: Map<String, String?> = defaultAccessoryMap(),
    val iconPack: String? = null,
    val hudTheme: String = "holo_frameless_v1"
) {
    companion object {
        const val SCHEMA_VERSION = 1

        const val SLOT_CHARACTER = "character"
        const val SLOT_ANIMATION_PACK = "animation_pack"
        const val SLOT_VOICE_PACK = "voice_pack"
        const val SLOT_PEDESTAL = "pedestal"
        const val SLOT_CHARGE_FX = "charge_fx"
        const val SLOT_STAGE = "stage"
        const val SLOT_LOCKSCREEN_PACK = "lockscreen_pack"
        const val SLOT_ACCESSORY = "accessory"
        const val SLOT_ICON_PACK = "icon_pack"
        const val SLOT_HUD_THEME = "hud_theme"

        val ALL_10_SLOT_KEYS: List<String> = listOf(
            SLOT_CHARACTER,
            SLOT_ANIMATION_PACK,
            SLOT_VOICE_PACK,
            SLOT_PEDESTAL,
            SLOT_CHARGE_FX,
            SLOT_STAGE,
            SLOT_LOCKSCREEN_PACK,
            SLOT_ACCESSORY,
            SLOT_ICON_PACK,
            SLOT_HUD_THEME
        )

        val LOCAL_ONLY_EXCLUDED_KEYS: Set<String> = setOf(
            WallpaperPrefs.KEY_GRAPHICS_QUALITY,
            WallpaperPrefs.KEY_FPS_PROFILE,
            WallpaperPrefs.KEY_PARALLAX_ENABLED,
            WallpaperPrefs.KEY_GYRO_PARALLAX_ENABLED,
            WallpaperPrefs.KEY_GYRO_STRENGTH,
            WallpaperPrefs.KEY_UNLOCK_GREETING_ENABLED,
            WallpaperPrefs.KEY_ENABLE_3D_EXPERIMENTAL,
            WallpaperPrefs.KEY_STAGE_RING_DIM,
            WallpaperPrefs.KEY_AMOLED_DIM,
            WallpaperPrefs.KEY_THEME_MODE,
            WallpaperPrefs.KEY_LOCAL_VIDEO_PATH,
            WallpaperPrefs.KEY_LOCAL_VIDEO_POSTER_PATH,
            WallpaperPrefs.KEY_VIDEO_HUD_OVERLAY,
            WallpaperPrefs.KEY_AUTO_CLEAN_ENABLED,
            WallpaperPrefs.KEY_AUTO_CLEAN_INTERVAL_MIN,
            WallpaperPrefs.KEY_VAULT_CAP_MB,
            WallpaperPrefs.KEY_LAST_AUTO_CLEAN_AT,
            WallpaperPrefs.KEY_COLOR_DRIVE_MODE,
            WallpaperPrefs.KEY_ACTIVE_THEME_ID,
            WallpaperPrefs.KEY_DOCK_OPACITY,
            WallpaperPrefs.KEY_DOCK_FAVORITE_APPS,
            WallpaperPrefs.KEY_DOCK_PWA_BRIDGE,
            WallpaperPrefs.KEY_AUDIO_TRIGGER_ENABLED,
            WallpaperPrefs.KEY_WEATHER_FX_ENABLED,
            WallpaperPrefs.KEY_WEATHER_PROVINCE_CODE,
            WallpaperPrefs.KEY_WEATHER_STORM_FLASH,
            WallpaperPrefs.KEY_WEATHER_STATE_STAMP,
            WallpaperPrefs.KEY_NIGHT_AUTO_ENABLED,
            WallpaperPrefs.KEY_NIGHT_START_MIN,
            WallpaperPrefs.KEY_NIGHT_END_MIN,
            WallpaperPrefs.KEY_NIGHT_MANUAL_OVERRIDE,
            WallpaperPrefs.KEY_NIGHT_DIM_STRENGTH,
            WallpaperPrefs.KEY_QS_TILE_MODE,
            WallpaperPrefs.KEY_QS_ECO_ACTIVE,
            WallpaperPrefs.KEY_DUAL_SCENE_ENABLED,
            WallpaperPrefs.KEY_LOCK_SCENE_PRESET,
            WallpaperPrefs.KEY_WEATHER_LIVE_ENABLED,
            WallpaperPrefs.KEY_WEATHER_SYNC_HOURS,
            WallpaperPrefs.KEY_WEATHER_PROXY_URL,
            WallpaperPrefs.KEY_WEATHER_LAST_LIVE_SYNC_MS,
            WallpaperPrefs.KEY_WEATHER_LAST_SYNC_STATUS,
            WallpaperPrefs.KEY_WEATHER_LAST_MANUAL_REFRESH_MS,
            WallpaperPrefs.KEY_UI_DESIGN_PRESET,
            WallpaperPrefs.KEY_DEPTH_CLOCK_ENABLED,
            WallpaperPrefs.KEY_DEPTH_CLOCK_STYLE,
            WallpaperPrefs.KEY_DEPTH_CLOCK_SCALE,
            WallpaperPrefs.KEY_WIDGET_GLASS_MODE,
            WallpaperPrefs.KEY_WIDGET_ACCENT_MODE,
            WallpaperPrefs.KEY_ICON_PACK_STYLE,
            WallpaperPrefs.KEY_ICON_PACK_SHAPE,
            WallpaperPrefs.KEY_ICON_PACK_ACCENT_MODE,
            WallpaperPrefs.KEY_ACTIVE_THEME_SET_ID,
            WallpaperPrefs.KEY_LOCK_CLOCK_MODE,
            WallpaperPrefs.KEY_DEPTH_CLOCK_Y_PCT,
            WallpaperPrefs.KEY_HOME_BLUR_ENABLED,
            WallpaperPrefs.KEY_APPLY_HUB_LAST_THEME_ID,
            WallpaperPrefs.KEY_APPLY_HUB_STEPS_MASK,
            WallpaperPrefs.KEY_DOCK_MUSIC_CONTROLS_ENABLED,
            WallpaperPrefs.KEY_VIDEO_SHOW_CHARACTER,
            WallpaperPrefs.KEY_STAGE25D_SHOW_CHARACTER,
            WallpaperPrefs.KEY_LOCAL_VIDEO_WIDTH,
            WallpaperPrefs.KEY_LOCAL_VIDEO_HEIGHT,
            WallpaperPrefs.KEY_LOCAL_VIDEO_ROTATION,
            WallpaperPrefs.KEY_LOCAL_VIDEO_FPS,
            WallpaperPrefs.KEY_APP_LANGUAGE,
            WallpaperPrefs.KEY_WEATHER_TEMP_UNIT,
            WallpaperPrefs.KEY_WEATHER_PROVIDER_ATTR,
            WallpaperPrefs.KEY_BILLING_VERIFIER_URL,
            WallpaperPrefs.KEY_BILLING_LAST_VERIFIER_STATUS,
            WallpaperPrefs.KEY_R2_CATALOG_URL,
            WallpaperPrefs.KEY_R2_LAST_SYNC_STATUS,
            WallpaperPrefs.KEY_ACTIVE_CUSTOM_STUDIO_ID,
            WallpaperPrefs.KEY_STUDIO_CUTOUT_ENABLED,
            WallpaperPrefs.KEY_STUDIO_PROCEDURAL_PRESET,
            WallpaperPrefs.KEY_STUDIO_PROCEDURAL_SEED,
            WallpaperPrefs.KEY_STUDIO_VIDEO_LOOP_MODE,
            WallpaperPrefs.KEY_STUDIO_VIDEO_SPEED,
            WallpaperPrefs.KEY_STUDIO_MIXER_PEDESTAL_INTENSITY,
            WallpaperPrefs.KEY_CHAR_AURA_FX_OVERRIDES_JSON,
            WallpaperPrefs.KEY_COMPANION_ENABLED,
            WallpaperPrefs.KEY_COMPANION_ACTIVE_ID,
            WallpaperPrefs.KEY_COMPANION_SIZE_MM,
            WallpaperPrefs.KEY_COMPANION_HIDE_LOCKSCREEN,
            WallpaperPrefs.KEY_COMPANION_RESET_STAMP,
            WallpaperPrefs.KEY_FEEDBACK_LAST_SUBMIT_MS,
            WallpaperPrefs.KEY_FEEDBACK_PROXY_URL,
            WallpaperPrefs.KEY_FEEDBACK_LAST_STATUS,
            WallpaperPrefs.KEY_ONBOARDING_COMPLETED,
            WallpaperPrefs.KEY_ONBOARDING_STYLE,
            WallpaperPrefs.KEY_REVIEW_LAST_PROMPT_MS,
            WallpaperPrefs.KEY_R2_INDEX_ETAG,
            WallpaperPrefs.KEY_R2_SHARD_ETAGS_JSON,
            WallpaperPrefs.KEY_R2_CATALOG_SIG_REQUIRED,
            WallpaperPrefs.KEY_ACTIVE_R2_WALLPAPER_ID,
            WallpaperPrefs.KEY_R2_PREVIEW_CACHE_CAP_MB,
            WallpaperPrefs.KEY_OEM_POST_APPLY_TIP_SHOWN,
            WallpaperPrefs.KEY_COLOR_MOOD_PRESET_ID,
            WallpaperPrefs.KEY_CUSTOM_ACCENT_PRIMARY_HEX,
            WallpaperPrefs.KEY_CUSTOM_ACCENT_SECONDARY_HEX,
            WallpaperPrefs.KEY_BATTERY_PALETTE_ID,
            WallpaperPrefs.KEY_READABILITY_SCRIM_ALPHA,
            WallpaperPrefs.KEY_COLOR_GRADE_MODE,
            WallpaperPrefs.KEY_TAP_FX_STYLE,
            WallpaperPrefs.KEY_CHARGE_FX_STYLE,
            WallpaperPrefs.KEY_FX_DENSITY_LEVEL,
            WallpaperPrefs.KEY_GYRO_DEPTH_PRESET,
            WallpaperPrefs.KEY_GYRO_INVERT,
            WallpaperPrefs.KEY_DEPTH_CLOCK_FONT_STYLE,
            WallpaperPrefs.KEY_DEPTH_CLOCK_24H,
            WallpaperPrefs.KEY_DEPTH_CLOCK_SHOW_DATE,
            WallpaperPrefs.KEY_TRIGGER_ONLY_VIDEO_ENABLED,
            WallpaperPrefs.KEY_HAPTIC_FEEDBACK_ENABLED,
            WallpaperPrefs.KEY_V374_BRIGHTNESS_PARITY_MIGRATED,
            WallpaperPrefs.KEY_ACKED_INCIDENT_SEQ,
            WallpaperPrefs.KEY_LAST_SEEN_APP_VC,
            WallpaperPrefs.KEY_SAFE_MODE_SEEN_EPOCH_MS
        )

        val READ_ONLY_COLLECTIONS: Set<String> = setOf(
            "inventory",
            "entitlements",
            "purchases",
            "catalog"
        )

        fun defaultAccessoryMap(): Map<String, String?> = linkedMapOf(
            AccessorySlot.HEAD_ANCHOR to null,
            AccessorySlot.BACK_ANCHOR to null,
            AccessorySlot.FLOAT_PET_ANCHOR to null,
            AccessorySlot.PEDESTAL_FX to null
        )

        fun defaults(): Modular10SlotsConfig = Modular10SlotsConfig()

        fun fromFirestoreMap(
            map: Map<String, Any>,
            fallback: Modular10SlotsConfig = defaults()
        ): Modular10SlotsConfig {
            val accRaw = map[SLOT_ACCESSORY] as? Map<*, *>
            val accMap = linkedMapOf(
                AccessorySlot.HEAD_ANCHOR to (accRaw?.get(AccessorySlot.HEAD_ANCHOR) as? String)?.trim()?.takeIf { it.isNotEmpty() },
                AccessorySlot.BACK_ANCHOR to (accRaw?.get(AccessorySlot.BACK_ANCHOR) as? String)?.trim()?.takeIf { it.isNotEmpty() },
                AccessorySlot.FLOAT_PET_ANCHOR to (accRaw?.get(AccessorySlot.FLOAT_PET_ANCHOR) as? String)?.trim()?.takeIf { it.isNotEmpty() },
                AccessorySlot.PEDESTAL_FX to (accRaw?.get(AccessorySlot.PEDESTAL_FX) as? String)?.trim()?.takeIf { it.isNotEmpty() }
            )
            return Modular10SlotsConfig(
                character = (map[SLOT_CHARACTER] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback.character,
                animationPack = (map[SLOT_ANIMATION_PACK] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback.animationPack,
                voicePack = (map[SLOT_VOICE_PACK] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                pedestal = (map[SLOT_PEDESTAL] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback.pedestal,
                chargeFx = (map[SLOT_CHARGE_FX] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback.chargeFx,
                stage = (map[SLOT_STAGE] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback.stage,
                lockscreenPack = (map[SLOT_LOCKSCREEN_PACK] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                accessory = accMap,
                iconPack = (map[SLOT_ICON_PACK] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                hudTheme = (map[SLOT_HUD_THEME] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback.hudTheme
            )
        }

        fun fromJsonString(raw: String): Modular10SlotsConfig {
            return try {
                val obj = JSONObject(raw)
                val accObj = obj.optJSONObject(SLOT_ACCESSORY)
                val accMap = linkedMapOf(
                    AccessorySlot.HEAD_ANCHOR to optNullableJsonString(accObj, AccessorySlot.HEAD_ANCHOR),
                    AccessorySlot.BACK_ANCHOR to optNullableJsonString(accObj, AccessorySlot.BACK_ANCHOR),
                    AccessorySlot.FLOAT_PET_ANCHOR to optNullableJsonString(accObj, AccessorySlot.FLOAT_PET_ANCHOR),
                    AccessorySlot.PEDESTAL_FX to optNullableJsonString(accObj, AccessorySlot.PEDESTAL_FX)
                )
                Modular10SlotsConfig(
                    character = obj.optString(SLOT_CHARACTER, WallpaperPrefs.DEFAULT_CHARACTER_ID).trim().ifEmpty { WallpaperPrefs.DEFAULT_CHARACTER_ID },
                    animationPack = obj.optString(SLOT_ANIMATION_PACK, "25d_parallax_default").trim().ifEmpty { "25d_parallax_default" },
                    voicePack = optNullableJsonString(obj, SLOT_VOICE_PACK),
                    pedestal = obj.optString(SLOT_PEDESTAL, "ped_cyber_ring_3").trim().ifEmpty { "ped_cyber_ring_3" },
                    chargeFx = obj.optString(SLOT_CHARGE_FX, "fx_battery_cyan").trim().ifEmpty { "fx_battery_cyan" },
                    stage = obj.optString(SLOT_STAGE, "cyberlab_calm").trim().ifEmpty { "cyberlab_calm" },
                    lockscreenPack = optNullableJsonString(obj, SLOT_LOCKSCREEN_PACK),
                    accessory = accMap,
                    iconPack = optNullableJsonString(obj, SLOT_ICON_PACK),
                    hudTheme = obj.optString(SLOT_HUD_THEME, "holo_frameless_v1").trim().ifEmpty { "holo_frameless_v1" }
                )
            } catch (_: Exception) {
                defaults()
            }
        }

        private fun optNullableJsonString(obj: JSONObject?, key: String): String? {
            if (obj == null || !obj.has(key) || obj.isNull(key)) return null
            val v = obj.optString(key, "").trim()
            return v.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        }
    }

    fun toFirestoreSlotsMap(): MutableMap<String, Any?> {
        val accClean = linkedMapOf<String, Any?>(
            AccessorySlot.HEAD_ANCHOR to accessory[AccessorySlot.HEAD_ANCHOR],
            AccessorySlot.BACK_ANCHOR to accessory[AccessorySlot.BACK_ANCHOR],
            AccessorySlot.FLOAT_PET_ANCHOR to accessory[AccessorySlot.FLOAT_PET_ANCHOR],
            AccessorySlot.PEDESTAL_FX to accessory[AccessorySlot.PEDESTAL_FX]
        )
        return linkedMapOf(
            SLOT_CHARACTER to character,
            SLOT_ANIMATION_PACK to animationPack,
            SLOT_VOICE_PACK to voicePack,
            SLOT_PEDESTAL to pedestal,
            SLOT_CHARGE_FX to chargeFx,
            SLOT_STAGE to stage,
            SLOT_LOCKSCREEN_PACK to lockscreenPack,
            SLOT_ACCESSORY to accClean,
            SLOT_ICON_PACK to iconPack,
            SLOT_HUD_THEME to hudTheme
        )
    }

    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put(SLOT_CHARACTER, character)
        obj.put(SLOT_ANIMATION_PACK, animationPack)
        obj.put(SLOT_VOICE_PACK, voicePack ?: JSONObject.NULL)
        obj.put(SLOT_PEDESTAL, pedestal)
        obj.put(SLOT_CHARGE_FX, chargeFx)
        obj.put(SLOT_STAGE, stage)
        obj.put(SLOT_LOCKSCREEN_PACK, lockscreenPack ?: JSONObject.NULL)
        val accObj = JSONObject()
        for (slotKey in AccessorySlot.ALL) {
            val v = accessory[slotKey]
            accObj.put(slotKey, v ?: JSONObject.NULL)
        }
        obj.put(SLOT_ACCESSORY, accObj)
        obj.put(SLOT_ICON_PACK, iconPack ?: JSONObject.NULL)
        obj.put(SLOT_HUD_THEME, hudTheme)
        return obj.toString()
    }
}

data class LoadoutPreset(
    val loadoutId: String,
    val name: String,
    val slots: Modular10SlotsConfig
)

/**
 * Read-Only Entitlements read from users/{uid}/inventory/entitlements.
 * Client NEVER writes to this document (prevents Firestore PERMISSION_DENIED).
 */
data class UserEntitlements(
    val ownedCharacters: List<String>,
    val ownedStages: List<String>,
    val ownedAccessories: List<String>,
    val ownedIconPacks: List<String>,
    val ownedItems: List<String>,
    val ownedThemes: List<String> = listOf(ThemeCatalog.THEME_CYBERLAB_25D, ThemeCatalog.THEME_OBSIDIAN_SHADER, ThemeCatalog.THEME_USER_LOCAL_VIDEO),
    val hasNiraPass: Boolean = false,
    val fromServerDoc: Boolean
) {
    companion object {
        fun defaultFree(): UserEntitlements = UserEntitlements(
            ownedCharacters = listOf("nira_01", "nira_01_tactical", "nira_01_bodysuit", "nira_01_casual"),
            ownedStages = listOf("cyberlab_calm"),
            ownedAccessories = emptyList(),
            ownedIconPacks = emptyList(),
            ownedItems = listOf("25d_parallax_default", "approach_a_default", "ped_cyber_ring_3", "fx_battery_cyan", "holo_frameless_v1"),
            ownedThemes = listOf(ThemeCatalog.THEME_CYBERLAB_25D, ThemeCatalog.THEME_OBSIDIAN_SHADER, ThemeCatalog.THEME_USER_LOCAL_VIDEO),
            hasNiraPass = false,
            fromServerDoc = false
        )
    }
}

data class PurchaseRecord(
    val orderId: String,
    val productId: String,
    val slotType: String,
    val itemId: String,
    val status: String
)

data class CatalogItem(
    val docId: String,
    val slotType: String,
    val itemId: String,
    val displayName: String,
    val version: String,
    val isFree: Boolean,
    val minAppVersionCode: Int
)
// EOF_VERIFIED: FirestoreVaultSchema.kt
