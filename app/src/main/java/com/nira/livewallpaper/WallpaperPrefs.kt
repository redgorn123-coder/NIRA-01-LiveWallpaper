package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Private local SharedPreferences (Offline 100%, Zero-PII, Isolated from NiraVault).
 * V3.1.0 (VC 10 — 2.5D Everyday Edition • Surgical Rebase on V3.0.2):
 * - Preserves all V2.1-V3.0.2 settings & 10 Modular Slots across Guest <-> Google Sign-In <-> Sign Out.
 * - Default Character: "nira_01_tactical" (Tactical Shorts 8572; graceful fallback to nira_01/body.png).
 * - Default FPS Profile: "eco" (Eco 30 FPS + Idle 20 FPS + Charging Thermal Cap).
 * - Dormant 3D Lab: KEY_ENABLE_3D_EXPERIMENTAL = false (0% RAM/GPU until user opts in).
 * - Local-Only Keys (NEVER synced to Cloud Firestore):
 *   * KEY_FPS_PROFILE, KEY_GRAPHICS_QUALITY, KEY_PARALLAX_ENABLED,
 *   * KEY_GYRO_PARALLAX_ENABLED, KEY_GYRO_STRENGTH, KEY_UNLOCK_GREETING_ENABLED,
 *   * KEY_ENABLE_3D_EXPERIMENTAL, KEY_STAGE_RING_DIM, KEY_AMOLED_DIM, KEY_LAST_ENGINE_DIAG
 */
object WallpaperPrefs {
    private const val PREF_NAME = "nira_live_wallpaper_v2_prefs"

    const val ACTION_TEST_UNLOCK_GREETING = "com.nira.livewallpaper.ACTION_TEST_UNLOCK_GREETING"
    const val ACTION_SIMULATE_BATTERY = "com.nira.livewallpaper.ACTION_SIMULATE_BATTERY"

    private const val KEY_CHARACTER_ID = "selected_character_id"
    private const val KEY_STAGE_ASSET = "selected_stage_asset"
    const val KEY_SHOW_CHARACTER = "show_character_layer"
    const val KEY_ACTIVE_PATCH_VERSION = "active_patch_version"
    const val KEY_ACTIVE_PATCH_UPDATED_AT = "active_patch_updated_at"
    const val KEY_PATCH_MANIFEST_URL = "patch_manifest_url"
    const val KEY_LOCAL_GUEST_ID = "local_guest_id"
    const val KEY_EQUIPPED_ACCESSORIES = "equipped_accessories_json"
    const val KEY_MODULAR_SLOTS_JSON = "modular_10_slots_json"

    // Local-Only Performance, 2.5D Sensor & Dormant 3D Lab Keys (NEVER uploaded to Firestore)
    const val KEY_GRAPHICS_QUALITY = "device_graphics_quality"
    const val KEY_FPS_PROFILE = "local_fps_profile"
    const val KEY_PARALLAX_ENABLED = "local_parallax_enabled"
    const val KEY_GYRO_PARALLAX_ENABLED = "local_gyro_parallax_enabled"
    const val KEY_GYRO_STRENGTH = "local_gyro_strength"
    const val KEY_UNLOCK_GREETING_ENABLED = "local_unlock_greeting_enabled"
    const val KEY_ENABLE_3D_EXPERIMENTAL = "local_enable_3d_experimental"
    const val KEY_STAGE_RING_DIM = "local_stage_ring_dim"
    const val KEY_AMOLED_DIM = "local_amoled_dim"
    const val KEY_STYLE_PRESET = "local_style_preset"
    const val KEY_LAST_ENGINE_DIAG = "local_last_engine_diag"
    const val KEY_LAST_GYRO_DIAG = "local_last_gyro_diag"
    const val KEY_LAST_VFX_EVENT = "local_last_vfx_event"
    const val KEY_LAST_CLOUD_SYNC_AT = "last_cloud_sync_at_ms"
    private const val KEY_V311_DEFAULTS_MIGRATED = "local_v311_defaults_migrated"

    // V3.2.0 Local-Only Multi-Media, Dual-Path Video & Smart Auto-Clean Keys (NEVER synced to Firestore)
    const val KEY_THEME_MODE = "local_theme_mode"
    const val KEY_LOCAL_VIDEO_PATH = "local_video_rel_path"
    const val KEY_LOCAL_VIDEO_POSTER_PATH = "local_video_poster_rel_path"
    const val KEY_VIDEO_HUD_OVERLAY = "local_video_hud_overlay"
    const val KEY_AUTO_CLEAN_ENABLED = "local_auto_clean_enabled"
    const val KEY_AUTO_CLEAN_INTERVAL_MIN = "local_auto_clean_interval_min"
    const val KEY_VAULT_CAP_MB = "local_vault_cap_mb"
    const val KEY_LAST_AUTO_CLEAN_AT = "local_last_auto_clean_at_ms"

    // V3.3.0 Local-Only Smart Dock, Schema V3 Theme, Color Drive, Audio Trigger & Play Update Keys
    const val KEY_COLOR_DRIVE_MODE = "local_color_drive_mode"
    const val KEY_ACTIVE_THEME_ID = "local_active_theme_id"
    const val KEY_DOCK_OPACITY = "local_dock_opacity"
    const val KEY_DOCK_FAVORITE_APPS = "local_dock_favorite_apps"
    const val KEY_DOCK_PWA_BRIDGE = "local_dock_pwa_bridge_enabled"
    const val KEY_AUDIO_TRIGGER_ENABLED = "local_audio_trigger_enabled"
    const val KEY_LAST_AUDIO_EVENT = "local_last_audio_event"
    const val KEY_LAST_PLAY_UPDATE_STATUS = "local_last_play_update_status"

    // V3.4.0 Local-Only Weather Simulation FX, Auto Day/Night AMOLED, Quick Settings Tile & Dual-Scene Keys
    const val KEY_WEATHER_FX_ENABLED = "local_weather_fx_enabled"
    const val KEY_WEATHER_PROVINCE_CODE = "local_weather_province_code"
    const val KEY_WEATHER_STORM_FLASH = "local_weather_storm_flash_enabled"
    const val KEY_WEATHER_STATE_STAMP = "local_weather_state_stamp_ms"
    const val KEY_NIGHT_AUTO_ENABLED = "local_night_auto_amoled_enabled"
    const val KEY_NIGHT_START_MIN = "local_night_start_minute"
    const val KEY_NIGHT_END_MIN = "local_night_end_minute"
    const val KEY_NIGHT_MANUAL_OVERRIDE = "local_night_manual_override"
    const val KEY_NIGHT_DIM_STRENGTH = "local_night_dim_strength"
    const val KEY_QS_TILE_MODE = "local_qs_tile_mode"
    const val KEY_QS_ECO_ACTIVE = "local_qs_eco_active"
    const val KEY_DUAL_SCENE_ENABLED = "local_dual_scene_enabled"
    const val KEY_LOCK_SCENE_PRESET = "local_lock_scene_preset"

    // V3.4.1 Local-Only Live Weather API & WorkManager Keys (Zero-GPS, Never Synced to Firestore)
    const val KEY_WEATHER_LIVE_ENABLED = "local_weather_live_api_enabled"
    const val KEY_WEATHER_SYNC_HOURS = "local_weather_sync_interval_hours"
    const val KEY_WEATHER_PROXY_URL = "local_weather_custom_proxy_url"
    const val KEY_WEATHER_LAST_LIVE_SYNC_MS = "local_weather_last_live_sync_ms"
    const val KEY_WEATHER_LAST_SYNC_STATUS = "local_weather_last_sync_status"
    const val KEY_WEATHER_LAST_MANUAL_REFRESH_MS = "local_weather_last_manual_refresh_ms"

    // V3.4.4 Local-Only Cyber Glass Frost Design, Depth-Effect Clock & Smart Dock Style Keys
    const val KEY_UI_DESIGN_PRESET = "ui_design_preset"
    const val KEY_DEPTH_CLOCK_ENABLED = "depth_clock_enabled"
    const val KEY_DEPTH_CLOCK_STYLE = "depth_clock_style"
    const val KEY_DEPTH_CLOCK_SCALE = "depth_clock_scale"
    const val KEY_WIDGET_GLASS_MODE = "widget_glass_mode"
    const val KEY_WIDGET_ACCENT_MODE = "widget_accent_mode"

    // V3.4.5 Local-Only Vector Home Icon Pack Keys (Never Synced to Cloud Firestore)
    const val KEY_ICON_PACK_STYLE = "icon_pack_style"
    const val KEY_ICON_PACK_SHAPE = "icon_pack_shape"
    const val KEY_ICON_PACK_ACCENT_MODE = "icon_pack_accent_mode"

    // V3.5.0 Local-Only 4-in-1 Theme Store & Dual-Scene Pre-Blur Keys (Never Synced to Cloud Firestore)
    const val KEY_ACTIVE_THEME_SET_ID = "active_theme_set_id"
    const val KEY_LOCK_CLOCK_MODE = "lock_clock_mode"
    const val KEY_DEPTH_CLOCK_Y_PCT = "depth_clock_y_pct"
    const val KEY_HOME_BLUR_ENABLED = "home_blur_enabled"

    // V3.5.2 Local-Only Apply Hub & 4x2 Smart Dock Music Control Keys (Never Synced to Cloud Firestore)
    const val KEY_APPLY_HUB_LAST_THEME_ID = "local_apply_hub_last_theme_id"
    const val KEY_APPLY_HUB_STEPS_MASK = "local_apply_hub_steps_mask"
    const val KEY_DOCK_MUSIC_CONTROLS_ENABLED = "local_dock_music_controls_enabled"

    // V3.5.4 Local-Only Per-Mode Character Visibility & Cached Video Metadata Keys (Never Synced to Cloud Firestore)
    const val KEY_VIDEO_SHOW_CHARACTER = "local_video_show_character"
    const val KEY_STAGE25D_SHOW_CHARACTER = "local_stage25d_show_character"
    const val KEY_LOCAL_VIDEO_WIDTH = "local_video_meta_width"
    const val KEY_LOCAL_VIDEO_HEIGHT = "local_video_meta_height"
    const val KEY_LOCAL_VIDEO_ROTATION = "local_video_meta_rotation"
    const val KEY_LOCAL_VIDEO_FPS = "local_video_meta_fps"

    // V3.5.6 Local-Only Global Language, °C/°F Unit & Commercial Weather Attribution (Never Synced to Firestore)
    const val KEY_APP_LANGUAGE = "local_app_language"
    const val KEY_WEATHER_TEMP_UNIT = "local_weather_temp_unit"
    const val KEY_WEATHER_PROVIDER_ATTR = "local_weather_provider_attribution"

    // V3.5.7 Local-Only Cloudflare Billing Verifier & R2 Theme Pack Catalog Keys (Never Synced to Firestore)
    const val KEY_BILLING_VERIFIER_URL = "local_billing_verifier_url"
    const val KEY_BILLING_LAST_VERIFIER_STATUS = "local_billing_last_verifier_status"
    const val KEY_R2_CATALOG_URL = "local_r2_theme_catalog_url"
    const val KEY_R2_LAST_SYNC_STATUS = "local_r2_last_sync_status"

    // V3.5.8 Local-Only Photo Studio Keys (Never Synced to Cloud Firestore)
    const val KEY_ACTIVE_CUSTOM_STUDIO_ID = "local_active_custom_studio_id"
    const val KEY_STUDIO_CUTOUT_ENABLED = "local_studio_cutout_enabled"

    // V3.5.9 Local-Only Video Studio, 6-Layer Mixer & Procedural GLSL Keys (Never Synced to Cloud Firestore)
    const val KEY_STUDIO_PROCEDURAL_PRESET = "local_studio_procedural_preset"
    const val KEY_STUDIO_PROCEDURAL_SEED = "local_studio_procedural_seed"
    const val KEY_STUDIO_VIDEO_LOOP_MODE = "local_studio_video_loop_mode"
    const val KEY_STUDIO_VIDEO_SPEED = "local_studio_video_speed"
    const val KEY_STUDIO_MIXER_PEDESTAL_INTENSITY = "local_studio_mixer_pedestal_intensity"

    // V3.6.0 Queue 5 Local-Only Per-Character Aura & FX Overrides Map (Never Synced to Cloud Firestore)
    const val KEY_CHAR_AURA_FX_OVERRIDES_JSON = "local_char_aura_fx_overrides_json"

    // V3.6.1 Queue 5B Local-Only Mini Companion 30 mm Rig & Vault Keys (Never Synced to Cloud Firestore)
    const val KEY_COMPANION_ENABLED = "local_companion_enabled"
    const val KEY_COMPANION_ACTIVE_ID = "local_companion_active_id"
    const val KEY_COMPANION_SIZE_MM = "local_companion_size_mm"
    const val KEY_COMPANION_HIDE_LOCKSCREEN = "local_companion_hide_lockscreen"
    const val KEY_COMPANION_RESET_STAMP = "local_companion_reset_stamp_ms"

    // V3.6.2 Queue 6 Local-Only In-App Feedback Box Keys (Never Synced to Cloud Firestore)
    const val KEY_FEEDBACK_LAST_SUBMIT_MS = "local_feedback_last_submit_ms"
    const val KEY_FEEDBACK_PROXY_URL = "local_feedback_proxy_url"
    const val KEY_FEEDBACK_LAST_STATUS = "local_feedback_last_status"

    // V3.6.4 Queue 7B Local-Only First-Time Onboarding & Play In-App Review Keys (Never Synced to Cloud Firestore)
    const val KEY_ONBOARDING_COMPLETED = "local_onboarding_completed"
    const val KEY_ONBOARDING_STYLE = "local_onboarding_style"
    const val KEY_REVIEW_LAST_PROMPT_MS = "local_review_last_prompt_ms"

    // V3.7.0 Queue 8 Local-Only R2 Multi-Catalog ETag, Signature & Preview Cache Keys (Never Synced to Firestore)
    const val KEY_R2_INDEX_ETAG = "local_r2_index_etag"
    const val KEY_R2_SHARD_ETAGS_JSON = "local_r2_shard_etags_json"
    const val KEY_R2_CATALOG_SIG_REQUIRED = "local_r2_catalog_sig_required"
    const val KEY_ACTIVE_R2_WALLPAPER_ID = "local_active_r2_wallpaper_id"
    const val KEY_R2_PREVIEW_CACHE_CAP_MB = "local_r2_preview_cache_cap_mb"

    // V3.7.1 Queue 9A Local-Only Post-First-Apply OEM Nudge Flag (Never Synced to Firestore)
    const val KEY_OEM_POST_APPLY_TIP_SHOWN = "local_oem_post_apply_tip_shown"

    // V3.7.2 Queue 9B-1 Local-Only Visual Variety Pack Part 1/2 Keys (Never Synced to Firestore)
    const val KEY_COLOR_MOOD_PRESET_ID = "local_color_mood_preset_id"
    const val KEY_CUSTOM_ACCENT_PRIMARY_HEX = "local_custom_accent_primary_hex"
    const val KEY_CUSTOM_ACCENT_SECONDARY_HEX = "local_custom_accent_secondary_hex"
    const val KEY_BATTERY_PALETTE_ID = "local_battery_palette_id"
    const val KEY_READABILITY_SCRIM_ALPHA = "local_readability_scrim_alpha"
    const val KEY_COLOR_GRADE_MODE = "local_color_grade_mode"
    const val KEY_TAP_FX_STYLE = "local_tap_fx_style"
    const val KEY_CHARGE_FX_STYLE = "local_charge_fx_style"
    const val KEY_FX_DENSITY_LEVEL = "local_fx_density_level"
    const val KEY_GYRO_DEPTH_PRESET = "local_gyro_depth_preset"
    const val KEY_GYRO_INVERT = "local_gyro_invert"
    const val KEY_DEPTH_CLOCK_FONT_STYLE = "local_depth_clock_font_style"
    const val KEY_DEPTH_CLOCK_24H = "local_depth_clock_24h"
    const val KEY_DEPTH_CLOCK_SHOW_DATE = "local_depth_clock_show_date"
    const val KEY_TRIGGER_ONLY_VIDEO_ENABLED = "local_trigger_only_video_enabled"
    const val KEY_HAPTIC_FEEDBACK_ENABLED = "local_haptic_feedback_enabled"
    const val KEY_V374_BRIGHTNESS_PARITY_MIGRATED = "local_v374_brightness_parity_migrated"
    // V3.7.5 Hardening Patch Local-Only Banner Ack & VC Tracking Keys (Never Synced to Firestore)
    const val KEY_ACKED_INCIDENT_SEQ = "local_acked_incident_seq"
    const val KEY_LAST_SEEN_APP_VC = "local_last_seen_app_vc"
    const val KEY_SAFE_MODE_SEEN_EPOCH_MS = "local_safe_mode_seen_epoch_ms"

    const val WIDGET_GLASS_AMOLED = "amoled_solid"
    const val WIDGET_GLASS_FROST_65 = "frost_65"
    const val WIDGET_GLASS_CLEAR_30 = "clear_30"

    const val QS_MODE_NIGHT_TOGGLE = "NIGHT_TOGGLE"
    const val QS_MODE_LOADOUT_CYCLE = "LOADOUT_CYCLE"
    const val QS_MODE_ECO_TOGGLE = "ECO_TOGGLE"

    const val COLOR_DRIVE_BATTERY = "battery"
    const val COLOR_DRIVE_THEME = "theme"
    const val COLOR_DRIVE_WEATHER = "weather"

    const val THEME_25D_CYBERLAB = "25d_cyberlab"
    const val THEME_LIVE_SHADER = "live_shader"
    const val THEME_USER_VIDEO = "user_video"
    const val DEFAULT_THEME_MODE = THEME_25D_CYBERLAB

    const val DEFAULT_CHARACTER_ID = "nira_01_tactical"
    const val FALLBACK_CHARACTER_ID = "nira_01"
    const val DEFAULT_STAGE_ASSET = "stages/cyberlab_calm.png"
    const val DEFAULT_SHOW_CHARACTER = true
    const val DEFAULT_PATCH_VERSION = "Bundled V3.7.5"
    const val DEFAULT_PATCH_MANIFEST_URL = "https://redgorn123-coder.github.io/NIRA-01-LiveWallpaper/patch_manifest.json"

    // Local-Only 3D Resolution Quality ("low" | "medium" | "high")
    const val QUALITY_LOW = "low"
    const val QUALITY_MEDIUM = "medium"
    const val QUALITY_HIGH = "high"
    const val DEFAULT_GRAPHICS_QUALITY = QUALITY_MEDIUM

    // Local-Only LTPO Adaptive FPS Profile ("auto" default | "30" | "60" | "120", backward-compatible aliases)
    const val FPS_AUTO = "auto"
    const val FPS_30 = "30"
    const val FPS_60 = "60"
    const val FPS_120 = "120"
    const val FPS_ECO = "eco"
    const val FPS_SMOOTH = "smooth"
    const val FPS_ULTRA = "ultra"
    const val DEFAULT_FPS_PROFILE = FPS_AUTO

    const val DEFAULT_PARALLAX_ENABLED = true
    const val DEFAULT_GYRO_PARALLAX_ENABLED = true
    const val DEFAULT_GYRO_STRENGTH = 0.75f
    const val DEFAULT_UNLOCK_GREETING_ENABLED = true
    const val DEFAULT_ENABLE_3D_EXPERIMENTAL = false
    const val DEFAULT_STAGE_RING_DIM = 0.00f
    const val DEFAULT_AMOLED_DIM = false
    const val DEFAULT_STYLE_PRESET = "cyber_lab_25d"

    /**
     * One-time Zero-Uninstall migration when upgrading V3.1.0 (VC 10) -> V3.7.4 (VC 40):
     * - Ensures Show Character = true (guards against hidden Layer 3 from V3.1.0 upgrade).
     * - Resets legacy V3.1.0 default 70% Gunmetal Dimmer to 0% in 2.5D Everyday mode
     *   (while preserving 88% AMOLED preset & 3D Lab settings).
     * - Marks KEY_ONBOARDING_COMPLETED = true for returning users upgrading from <= V3.6.3
     *   so existing users are never blocked on launch (still re-openable from System Settings).
     * - V3.7.4 Brightness Parity hygiene: clears orphaned amoled_dim_enabled = true when not using amoled_eco.
     */
    fun migrateV311DefaultsIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val curPatchVer = prefs.getString(KEY_ACTIVE_PATCH_VERSION, "").orEmpty()
        if (!prefs.contains(KEY_ONBOARDING_COMPLETED)) {
            val isUpgradingExistingUser = curPatchVer.isNotBlank() ||
                prefs.getBoolean(KEY_V311_DEFAULTS_MIGRATED, false)
            if (isUpgradingExistingUser) {
                prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, true).apply()
            }
        }
        if (curPatchVer.equals("Bundled V3.7.4", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.7.3", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.7.2", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.7.1", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.7.0", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.6.4", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.6.3", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.6.2", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.6.1", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.6.0", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.9", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.8", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.7", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.6", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.5", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.4", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.3", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.2", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.1", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.5.0", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.4.5", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.4.4", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.4.1", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.4.2", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.4.3", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.4.0", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.3.3", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.3.2", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.3.1", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.3.0", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.2.0", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.1.2", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.1.1", ignoreCase = true) ||
            curPatchVer.equals("Bundled V3.1.0", ignoreCase = true)
        ) {
            prefs.edit().putString(KEY_ACTIVE_PATCH_VERSION, DEFAULT_PATCH_VERSION).apply()
        }
        val prevSeenVc = prefs.getInt(KEY_LAST_SEEN_APP_VC, 0)
        if (prevSeenVc != BuildConfig.VERSION_CODE) {
            if (prevSeenVc != 0 && SafeModeStateGuard.isSafeModeRecovered(context)) {
                SafeModeStateGuard.dismissSafeModeBanner(context)
            }
            prefs.edit()
                .putInt(KEY_LAST_SEEN_APP_VC, BuildConfig.VERSION_CODE)
                .putLong(KEY_SAFE_MODE_SEEN_EPOCH_MS, 0L)
                .apply()
        }
        val activeModeNow = prefs.getString(KEY_THEME_MODE, DEFAULT_THEME_MODE)?.trim()?.lowercase(Locale.US).orEmpty()
        if (!prefs.getBoolean(KEY_V374_BRIGHTNESS_PARITY_MIGRATED, false) ||
            (activeModeNow == THEME_USER_VIDEO && prefs.getBoolean(KEY_AMOLED_DIM, DEFAULT_AMOLED_DIM))
        ) {
            val v374Ed = prefs.edit()
            val presetNow = prefs.getString(KEY_STYLE_PRESET, DEFAULT_STYLE_PRESET)?.trim()?.lowercase(Locale.US).orEmpty()
            val exp3dNow = prefs.getBoolean(KEY_ENABLE_3D_EXPERIMENTAL, DEFAULT_ENABLE_3D_EXPERIMENTAL)
            val shouldClearAmoled = (activeModeNow == THEME_USER_VIDEO || (presetNow != "amoled_eco" && !exp3dNow)) &&
                prefs.getBoolean(KEY_AMOLED_DIM, DEFAULT_AMOLED_DIM)
            if (shouldClearAmoled) {
                v374Ed.putBoolean(KEY_AMOLED_DIM, false)
            }
            v374Ed.putBoolean(KEY_V374_BRIGHTNESS_PARITY_MIGRATED, true)
            v374Ed.apply()
        }
        if (prefs.getBoolean(KEY_V311_DEFAULTS_MIGRATED, false)) return
        val editor = prefs.edit()
        editor.putBoolean(KEY_SHOW_CHARACTER, true)
        val exp3d = prefs.getBoolean(KEY_ENABLE_3D_EXPERIMENTAL, DEFAULT_ENABLE_3D_EXPERIMENTAL)
        val preset = prefs.getString(KEY_STYLE_PRESET, DEFAULT_STYLE_PRESET)?.trim()?.lowercase(Locale.US).orEmpty()
        val storedDim = prefs.getFloat(KEY_STAGE_RING_DIM, DEFAULT_STAGE_RING_DIM)
        if (!exp3d && preset != "amoled_eco" && storedDim in 0.65f..0.76f) {
            editor.putFloat(KEY_STAGE_RING_DIM, 0.00f)
        }
        val storedPatchVer = prefs.getString(KEY_ACTIVE_PATCH_VERSION, "").orEmpty()
        if (storedPatchVer.equals("Bundled V3.1.0", ignoreCase = true) || storedPatchVer.isBlank()) {
            editor.putString(KEY_ACTIVE_PATCH_VERSION, DEFAULT_PATCH_VERSION)
        }
        editor.putBoolean(KEY_V311_DEFAULTS_MIGRATED, true)
        editor.apply()
    }

    /**
     * V3.7.4 Brightness Parity Guard: clears orphaned AMOLED dim carry-over when applying standard
     * daytime modes (or switching into User Video / Custom Studio Video from an older amoled_eco preset).
     */
    fun clearNonAmoledBrightnessDimCarryOver(context: Context, forceClearForVideoMode: Boolean = false) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val presetNow = prefs.getString(KEY_STYLE_PRESET, DEFAULT_STYLE_PRESET)?.trim()?.lowercase(Locale.US).orEmpty()
        if (forceClearForVideoMode || presetNow != "amoled_eco") {
            val ed = prefs.edit()
            var dirty = false
            if (prefs.getBoolean(KEY_AMOLED_DIM, DEFAULT_AMOLED_DIM)) {
                ed.putBoolean(KEY_AMOLED_DIM, false)
                dirty = true
            }
            if (forceClearForVideoMode && presetNow == "amoled_eco") {
                ed.putString(KEY_STYLE_PRESET, DEFAULT_STYLE_PRESET)
                ed.putFloat(KEY_STAGE_RING_DIM, DEFAULT_STAGE_RING_DIM)
                dirty = true
            }
            if (dirty) ed.apply()
        }
    }

    fun getSelectedCharacterId(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_CHARACTER_ID, DEFAULT_CHARACTER_ID)
        return if (stored.isNullOrBlank()) DEFAULT_CHARACTER_ID else stored.trim()
    }

    fun setSelectedCharacterId(context: Context, characterId: String) {
        val safeId = characterId.trim().ifEmpty { DEFAULT_CHARACTER_ID }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CHARACTER_ID, safeId)
            .apply()
        val slots = getModularSlots(context).copy(character = safeId)
        saveModularSlotsInternal(context, slots, syncLegacyKeys = false)
    }

    fun getSelectedStageAsset(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_STAGE_ASSET, DEFAULT_STAGE_ASSET)
        return if (stored.isNullOrBlank()) DEFAULT_STAGE_ASSET else stored.trim()
    }

    fun setSelectedStageAsset(context: Context, stageAssetPath: String) {
        val safeAsset = stageAssetPath.trim().ifEmpty { DEFAULT_STAGE_ASSET }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STAGE_ASSET, safeAsset)
            .apply()
        val stageId = stageAssetPathToId(safeAsset)
        val slots = getModularSlots(context).copy(stage = stageId)
        saveModularSlotsInternal(context, slots, syncLegacyKeys = false)
    }

    fun isShowCharacterEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_SHOW_CHARACTER, DEFAULT_SHOW_CHARACTER)
    }

    fun setShowCharacterEnabled(context: Context, show: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_CHARACTER, show)
            .apply()
    }

    fun getActivePatchVersion(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_ACTIVE_PATCH_VERSION, DEFAULT_PATCH_VERSION)
        return if (stored.isNullOrBlank()) DEFAULT_PATCH_VERSION else stored.trim()
    }

    fun setActivePatchInfo(context: Context, version: String, updatedAtMs: Long) {
        val safeVer = version.trim().ifEmpty { DEFAULT_PATCH_VERSION }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_PATCH_VERSION, safeVer)
            .putLong(KEY_ACTIVE_PATCH_UPDATED_AT, updatedAtMs)
            .apply()
    }

    fun getActivePatchUpdatedAt(context: Context): Long {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_ACTIVE_PATCH_UPDATED_AT, 0L)
    }

    fun getPatchManifestUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_PATCH_MANIFEST_URL, null)?.trim().orEmpty()
        return if (stored.isEmpty()) DEFAULT_PATCH_MANIFEST_URL else stored
    }

    fun setPatchManifestUrl(context: Context, url: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PATCH_MANIFEST_URL, url.trim())
            .apply()
    }

    fun getOrCreateLocalGuestId(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_LOCAL_GUEST_ID, null)?.trim()
        if (!existing.isNullOrEmpty()) return existing
        val generated = "GUEST-" + UUID.randomUUID().toString().replace("-", "").take(8).uppercase()
        prefs.edit().putString(KEY_LOCAL_GUEST_ID, generated).apply()
        return generated
    }

    fun getDeviceGraphicsQuality(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return when (prefs.getString(KEY_GRAPHICS_QUALITY, DEFAULT_GRAPHICS_QUALITY)?.trim()?.lowercase()) {
            QUALITY_LOW, "eco" -> QUALITY_LOW
            QUALITY_MEDIUM, "balanced" -> QUALITY_MEDIUM
            QUALITY_HIGH -> QUALITY_HIGH
            else -> DEFAULT_GRAPHICS_QUALITY
        }
    }

    fun setDeviceGraphicsQuality(context: Context, quality: String) {
        val safe = when (quality.trim().lowercase()) {
            QUALITY_LOW, "eco" -> QUALITY_LOW
            QUALITY_MEDIUM, "balanced" -> QUALITY_MEDIUM
            else -> QUALITY_HIGH
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GRAPHICS_QUALITY, safe)
            .apply()
    }

    fun getLocalFpsProfile(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_FPS_PROFILE, DEFAULT_FPS_PROFILE)?.trim()?.lowercase().orEmpty()
        return when (stored) {
            FPS_AUTO -> FPS_AUTO
            FPS_30, FPS_ECO -> FPS_30
            FPS_60, FPS_SMOOTH -> FPS_60
            FPS_120, FPS_ULTRA -> FPS_120
            else -> DEFAULT_FPS_PROFILE
        }
    }

    fun setLocalFpsProfile(context: Context, profile: String) {
        val safe = when (profile.trim().lowercase()) {
            FPS_AUTO -> FPS_AUTO
            FPS_30, FPS_ECO -> FPS_30
            FPS_60, FPS_SMOOTH -> FPS_60
            FPS_120, FPS_ULTRA -> FPS_120
            else -> DEFAULT_FPS_PROFILE
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FPS_PROFILE, safe)
            .apply()
    }

    fun getActiveThemeMode(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_THEME_MODE, DEFAULT_THEME_MODE)?.trim()?.lowercase().orEmpty()
        return if (stored in setOf(THEME_25D_CYBERLAB, THEME_LIVE_SHADER, THEME_USER_VIDEO)) stored else DEFAULT_THEME_MODE
    }

    fun setActiveThemeMode(context: Context, mode: String) {
        val safe = when (mode.trim().lowercase()) {
            THEME_LIVE_SHADER -> THEME_LIVE_SHADER
            THEME_USER_VIDEO -> THEME_USER_VIDEO
            else -> THEME_25D_CYBERLAB
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, safe)
            .apply()
    }

    fun getLocalVideoPath(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LOCAL_VIDEO_PATH, "")?.trim().orEmpty()
    }

    fun setLocalVideoPath(context: Context, relPath: String, posterRelPath: String = "") {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCAL_VIDEO_PATH, relPath.trim())
            .putString(KEY_LOCAL_VIDEO_POSTER_PATH, posterRelPath.trim())
            .apply()
    }

    fun getLocalVideoPosterPath(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LOCAL_VIDEO_POSTER_PATH, "")?.trim().orEmpty()
    }

    fun isVideoHudOverlayEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_VIDEO_HUD_OVERLAY, false)
    }

    fun setVideoHudOverlayEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_VIDEO_HUD_OVERLAY, enabled)
            .apply()
    }

    fun isAutoCleanEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_AUTO_CLEAN_ENABLED, true)
    }

    fun setAutoCleanEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CLEAN_ENABLED, enabled)
            .apply()
    }

    fun getAutoCleanIntervalMinutes(context: Context): Int {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getInt(KEY_AUTO_CLEAN_INTERVAL_MIN, SmartCacheCleaner.INTERVAL_15_MIN)
        return if (raw in setOf(0, 10, 15, 20)) raw else SmartCacheCleaner.INTERVAL_15_MIN
    }

    fun setAutoCleanIntervalMinutes(context: Context, minutes: Int) {
        val safe = if (minutes in setOf(0, 10, 15, 20)) minutes else SmartCacheCleaner.INTERVAL_15_MIN
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_AUTO_CLEAN_INTERVAL_MIN, safe)
            .apply()
    }

    fun getVaultCapMb(context: Context): Int {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getInt(KEY_VAULT_CAP_MB, SmartCacheCleaner.CAP_300_MB)
        return if (raw in setOf(150, 300, 500)) raw else SmartCacheCleaner.CAP_300_MB
    }

    fun setVaultCapMb(context: Context, capMb: Int) {
        val safe = if (capMb in setOf(150, 300, 500)) capMb else SmartCacheCleaner.CAP_300_MB
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_VAULT_CAP_MB, safe)
            .apply()
    }

    fun getLastAutoCleanAtMs(context: Context): Long {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_LAST_AUTO_CLEAN_AT, 0L)
    }

    fun setLastAutoCleanAtMs(context: Context, tsMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_AUTO_CLEAN_AT, tsMs)
            .apply()
    }

    fun getColorDriveMode(context: Context): String {
        val stored = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COLOR_DRIVE_MODE, COLOR_DRIVE_BATTERY)?.trim()?.lowercase().orEmpty()
        return if (stored in setOf(COLOR_DRIVE_BATTERY, COLOR_DRIVE_THEME, COLOR_DRIVE_WEATHER)) stored else COLOR_DRIVE_BATTERY
    }

    fun setColorDriveMode(context: Context, mode: String) {
        val clean = mode.trim().lowercase()
        val safe = when (clean) {
            COLOR_DRIVE_THEME -> COLOR_DRIVE_THEME
            COLOR_DRIVE_WEATHER -> COLOR_DRIVE_WEATHER
            else -> COLOR_DRIVE_BATTERY
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COLOR_DRIVE_MODE, safe)
            .apply()
    }

    fun getActiveThemeId(context: Context): String {
        val stored = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_THEME_ID, ThemeCatalog.THEME_CYBERLAB_25D)?.trim().orEmpty()
        return stored.ifEmpty { ThemeCatalog.THEME_CYBERLAB_25D }
    }

    fun setActiveThemeId(context: Context, themeId: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_THEME_ID, themeId.trim().ifEmpty { ThemeCatalog.THEME_CYBERLAB_25D })
            .apply()
    }

    fun getDockOpacity(context: Context): Float {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_DOCK_OPACITY, 0.72f).coerceIn(0.05f, 1.0f)
    }

    fun setDockOpacity(context: Context, opacity: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_DOCK_OPACITY, opacity.coerceIn(0.05f, 1.0f))
            .apply()
    }

    fun getDockFavoriteApps(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DOCK_FAVORITE_APPS, "")?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(',').map { item: String -> item.trim() }.filter { item: String -> item.isNotEmpty() }.take(6)
    }

    fun setDockFavoriteApps(context: Context, pkgs: List<String>) {
        val clean = pkgs.map { item: String -> item.trim() }.filter { item: String -> item.isNotEmpty() }.distinct().take(6)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DOCK_FAVORITE_APPS, clean.joinToString(","))
            .apply()
    }

    fun isDockPwaBridgeEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DOCK_PWA_BRIDGE, true)
    }

    fun setDockPwaBridgeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DOCK_PWA_BRIDGE, enabled)
            .apply()
    }

    fun isAudioTriggerEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUDIO_TRIGGER_ENABLED, true)
    }

    fun setAudioTriggerEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUDIO_TRIGGER_ENABLED, enabled)
            .apply()
    }

    fun getLastAudioEvent(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_AUDIO_EVENT, "Ready")?.trim().orEmpty().ifEmpty { "Ready" }
    }

    fun setLastAudioEvent(context: Context, label: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_AUDIO_EVENT, label.trim().take(64))
            .apply()
    }

    fun getLastPlayUpdateStatus(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_PLAY_UPDATE_STATUS, "Ready")?.trim().orEmpty().ifEmpty { "Ready" }
    }

    fun setLastPlayUpdateStatus(context: Context, status: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_PLAY_UPDATE_STATUS, status.trim().take(48))
            .apply()
    }

    // --- V3.4.0 Local-Only Accessors (Weather FX, Night AMOLED, Quick Tile, Dual-Scene) ---

    fun isWeatherFxEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WEATHER_FX_ENABLED, false)
    }

    fun setWeatherFxEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WEATHER_FX_ENABLED, enabled)
            .apply()
    }

    fun getWeatherProvinceCode(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WEATHER_PROVINCE_CODE, ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE)
            ?.trim().orEmpty().ifEmpty { ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE }
    }

    fun setWeatherProvinceCode(context: Context, code: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WEATHER_PROVINCE_CODE, code.trim().ifEmpty { ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE })
            .apply()
    }

    fun isWeatherStormFlashEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WEATHER_STORM_FLASH, true)
    }

    fun setWeatherStormFlashEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WEATHER_STORM_FLASH, enabled)
            .apply()
    }

    fun getWeatherStateStamp(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_WEATHER_STATE_STAMP, 0L)
    }

    fun bumpWeatherStateStamp(context: Context, tsMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_WEATHER_STATE_STAMP, tsMs)
            .apply()
    }

    fun isAutoNightAmoledEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NIGHT_AUTO_ENABLED, false)
    }

    fun setAutoNightAmoledEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NIGHT_AUTO_ENABLED, enabled)
            .apply()
    }

    fun getNightStartMinute(context: Context): Int {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_NIGHT_START_MIN, NightModeScheduler.DEFAULT_START_MINUTE)
            .coerceIn(0, 1439)
    }

    fun setNightStartMinute(context: Context, minuteOfDay: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_NIGHT_START_MIN, minuteOfDay.coerceIn(0, 1439))
            .apply()
    }

    fun getNightEndMinute(context: Context): Int {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_NIGHT_END_MIN, NightModeScheduler.DEFAULT_END_MINUTE)
            .coerceIn(0, 1439)
    }

    fun setNightEndMinute(context: Context, minuteOfDay: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_NIGHT_END_MIN, minuteOfDay.coerceIn(0, 1439))
            .apply()
    }

    fun isNightAmoledManualOverride(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NIGHT_MANUAL_OVERRIDE, false)
    }

    fun setNightAmoledManualOverride(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NIGHT_MANUAL_OVERRIDE, enabled)
            .apply()
    }

    fun sanitizeNightDimStrength(rawStrength: Float): Float {
        return if (rawStrength.isFinite()) {
            rawStrength.coerceIn(0.65f, 0.80f)
        } else {
            NightModeScheduler.DEFAULT_NIGHT_DIM_STRENGTH
        }
    }

    fun getNightDimStrength(context: Context): Float {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_NIGHT_DIM_STRENGTH, NightModeScheduler.DEFAULT_NIGHT_DIM_STRENGTH)
        return sanitizeNightDimStrength(raw)
    }

    fun setNightDimStrength(context: Context, strength: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_NIGHT_DIM_STRENGTH, sanitizeNightDimStrength(strength))
            .apply()
    }

    fun getQuickTileMode(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QS_TILE_MODE, QS_MODE_NIGHT_TOGGLE)?.trim()?.uppercase().orEmpty()
        return if (raw in setOf(QS_MODE_NIGHT_TOGGLE, QS_MODE_LOADOUT_CYCLE, QS_MODE_ECO_TOGGLE)) {
            raw
        } else {
            QS_MODE_NIGHT_TOGGLE
        }
    }

    fun setQuickTileMode(context: Context, mode: String) {
        val safe = when (mode.trim().uppercase()) {
            QS_MODE_LOADOUT_CYCLE -> QS_MODE_LOADOUT_CYCLE
            QS_MODE_ECO_TOGGLE -> QS_MODE_ECO_TOGGLE
            else -> QS_MODE_NIGHT_TOGGLE
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QS_TILE_MODE, safe)
            .apply()
    }

    fun isQuickEcoModeActive(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_QS_ECO_ACTIVE, false)
    }

    fun setQuickEcoModeActive(context: Context, active: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_QS_ECO_ACTIVE, active)
            .apply()
    }

    fun isDualSceneEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DUAL_SCENE_ENABLED, false)
    }

    fun setDualSceneEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DUAL_SCENE_ENABLED, enabled)
            .apply()
    }

    fun getLockScenePresetId(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOCK_SCENE_PRESET, LockScenePreset.MATCH_HOME.id)
            ?.trim().orEmpty().ifEmpty { LockScenePreset.MATCH_HOME.id }
    }

    fun setLockScenePresetId(context: Context, presetId: String) {
        val safe = LockScenePreset.fromIdSafe(presetId).id
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCK_SCENE_PRESET, safe)
            .apply()
    }

    // --- V3.4.1 Local-Only Live Weather API & WorkManager Accessors ---

    fun isWeatherLiveApiEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WEATHER_LIVE_ENABLED, false)
    }

    fun setWeatherLiveApiEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WEATHER_LIVE_ENABLED, enabled)
            .apply()
    }

    fun getWeatherSyncIntervalHours(context: Context): Int {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_WEATHER_SYNC_HOURS, 3)
        return if (raw in setOf(1, 2, 3)) raw else 3
    }

    fun setWeatherSyncIntervalHours(context: Context, hours: Int) {
        val safe = if (hours in setOf(1, 2, 3)) hours else 3
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_WEATHER_SYNC_HOURS, safe)
            .apply()
    }

    fun getWeatherCustomProxyUrl(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WEATHER_PROXY_URL, "")?.trim().orEmpty()
    }

    fun setWeatherCustomProxyUrl(context: Context, url: String) {
        val clean = url.trim()
        val safe = if (clean.isEmpty() || PatchSecurityValidator.isValidHttpsUrl(clean)) clean else ""
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WEATHER_PROXY_URL, safe)
            .apply()
    }

    fun getWeatherLastLiveSyncMs(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_WEATHER_LAST_LIVE_SYNC_MS, 0L)
    }

    fun setWeatherLastLiveSyncMs(context: Context, tsMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_WEATHER_LAST_LIVE_SYNC_MS, tsMs)
            .apply()
    }

    fun getWeatherLastSyncStatus(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WEATHER_LAST_SYNC_STATUS, "IDLE")?.trim().orEmpty().ifEmpty { "IDLE" }
    }

    fun setWeatherLastSyncStatus(context: Context, status: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WEATHER_LAST_SYNC_STATUS, status.trim().take(48))
            .apply()
    }

    fun getWeatherLastManualRefreshMs(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_WEATHER_LAST_MANUAL_REFRESH_MS, 0L)
    }

    fun setWeatherLastManualRefreshMs(context: Context, tsMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_WEATHER_LAST_MANUAL_REFRESH_MS, tsMs)
            .apply()
    }

    fun isParallaxEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_PARALLAX_ENABLED, DEFAULT_PARALLAX_ENABLED)
    }

    fun setParallaxEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PARALLAX_ENABLED, enabled)
            .apply()
    }

    fun isGyroParallaxEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_GYRO_PARALLAX_ENABLED, DEFAULT_GYRO_PARALLAX_ENABLED)
    }

    fun setGyroParallaxEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_GYRO_PARALLAX_ENABLED, enabled)
            .apply()
    }

    fun getGyroStrength(context: Context): Float {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_GYRO_STRENGTH, DEFAULT_GYRO_STRENGTH).coerceIn(0.0f, 1.0f)
    }

    fun setGyroStrength(context: Context, strength: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_GYRO_STRENGTH, strength.coerceIn(0.0f, 1.0f))
            .apply()
    }

    fun isUnlockGreetingEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_UNLOCK_GREETING_ENABLED, DEFAULT_UNLOCK_GREETING_ENABLED)
    }

    fun setUnlockGreetingEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UNLOCK_GREETING_ENABLED, enabled)
            .apply()
    }

    fun is3dExperimentalEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLE_3D_EXPERIMENTAL, DEFAULT_ENABLE_3D_EXPERIMENTAL)
    }

    fun set3dExperimentalEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLE_3D_EXPERIMENTAL, enabled)
            .apply()
    }

    fun getStageRingDim(context: Context): Float {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_STAGE_RING_DIM, DEFAULT_STAGE_RING_DIM).coerceIn(0.0f, 1.0f)
    }

    fun setStageRingDim(context: Context, dim: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_STAGE_RING_DIM, dim.coerceIn(0.0f, 1.0f))
            .apply()
    }

    fun isAmoledDimEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_AMOLED_DIM, DEFAULT_AMOLED_DIM)
    }

    fun setAmoledDimEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AMOLED_DIM, enabled)
            .apply()
    }

    fun getLocalStylePreset(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_STYLE_PRESET, DEFAULT_STYLE_PRESET)?.trim()?.lowercase().orEmpty()
        return when (stored) {
            "cyber_lab", "cyber_lab_25d" -> "cyber_lab_25d"
            "royal_gold", "royal_gold_25d" -> "royal_gold_25d"
            "amoled_eco" -> "amoled_eco"
            "calm_greeting" -> "calm_greeting"
            else -> DEFAULT_STYLE_PRESET
        }
    }

    fun setLocalStylePreset(context: Context, preset: String) {
        val safe = when (preset.trim().lowercase()) {
            "cyber_lab", "cyber_lab_25d" -> "cyber_lab_25d"
            "royal_gold", "royal_gold_25d" -> "royal_gold_25d"
            "amoled_eco" -> "amoled_eco"
            "calm_greeting" -> "calm_greeting"
            else -> DEFAULT_STYLE_PRESET
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE_PRESET, safe)
            .apply()
    }

    fun getLastEngineDiag(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_ENGINE_DIAG, "")?.trim().orEmpty()
    }

    fun setLastEngineDiag(context: Context, status: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_ENGINE_DIAG, status.trim().take(200))
            .apply()
    }

    fun getLastGyroDiag(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_GYRO_DIAG, "Waiting sensor")?.trim().orEmpty().ifEmpty { "Waiting sensor" }
    }

    fun setLastGyroDiag(context: Context, status: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_GYRO_DIAG, status.trim().take(96))
            .apply()
    }

    fun getLastVfxEvent(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_VFX_EVENT, "Idle")?.trim().orEmpty().ifEmpty { "Idle" }
    }

    fun setLastVfxEvent(context: Context, eventLabel: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_VFX_EVENT, eventLabel.trim().take(96))
            .apply()
    }

    fun getLastCloudSyncAt(context: Context): Long {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_LAST_CLOUD_SYNC_AT, 0L)
    }

    fun setLastCloudSyncAt(context: Context, timestampMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CLOUD_SYNC_AT, timestampMs)
            .apply()
    }

    fun getEquippedAccessoriesMap(context: Context): Map<String, String> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_EQUIPPED_ACCESSORIES, null)?.trim()
        if (raw.isNullOrEmpty()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val slot = keys.next()
                val accId = obj.optString(slot, "").trim()
                if (slot.isNotBlank() && accId.isNotBlank()) {
                    result[slot] = accId
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun setEquippedAccessory(context: Context, slot: String, accessoryId: String?) {
        val safeSlot = slot.trim()
        if (safeSlot.isEmpty()) return
        val current = getEquippedAccessoriesMap(context).toMutableMap()
        val cleanId = accessoryId?.trim().orEmpty()
        if (cleanId.isEmpty()) {
            current.remove(safeSlot)
        } else {
            current[safeSlot] = cleanId
        }
        val obj = JSONObject()
        for ((k, v) in current) {
            obj.put(k, v)
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EQUIPPED_ACCESSORIES, obj.toString())
            .apply()

        val updatedSlots = getModularSlots(context).copy(
            accessory = mapOf(
                AccessorySlot.HEAD_ANCHOR to current[AccessorySlot.HEAD_ANCHOR],
                AccessorySlot.BACK_ANCHOR to current[AccessorySlot.BACK_ANCHOR],
                AccessorySlot.FLOAT_PET_ANCHOR to current[AccessorySlot.FLOAT_PET_ANCHOR],
                AccessorySlot.PEDESTAL_FX to current[AccessorySlot.PEDESTAL_FX]
            )
        )
        saveModularSlotsInternal(context, updatedSlots, syncLegacyKeys = false)
    }

    fun getModularSlots(context: Context): Modular10SlotsConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MODULAR_SLOTS_JSON, null)?.trim()
        val base = if (!raw.isNullOrEmpty()) {
            Modular10SlotsConfig.fromJsonString(raw)
        } else {
            Modular10SlotsConfig.defaults()
        }
        val charId = getSelectedCharacterId(context)
        val stageId = stageAssetPathToId(getSelectedStageAsset(context))
        val eqAcc = getEquippedAccessoriesMap(context)
        return base.copy(
            character = charId,
            stage = stageId,
            accessory = mapOf(
                AccessorySlot.HEAD_ANCHOR to (eqAcc[AccessorySlot.HEAD_ANCHOR] ?: base.accessory[AccessorySlot.HEAD_ANCHOR]),
                AccessorySlot.BACK_ANCHOR to (eqAcc[AccessorySlot.BACK_ANCHOR] ?: base.accessory[AccessorySlot.BACK_ANCHOR]),
                AccessorySlot.FLOAT_PET_ANCHOR to (eqAcc[AccessorySlot.FLOAT_PET_ANCHOR] ?: base.accessory[AccessorySlot.FLOAT_PET_ANCHOR]),
                AccessorySlot.PEDESTAL_FX to (eqAcc[AccessorySlot.PEDESTAL_FX] ?: base.accessory[AccessorySlot.PEDESTAL_FX])
            )
        )
    }

    fun setModularSlots(context: Context, slots: Modular10SlotsConfig) {
        saveModularSlotsInternal(context, slots, syncLegacyKeys = true)
    }

    private fun saveModularSlotsInternal(
        context: Context,
        slots: Modular10SlotsConfig,
        syncLegacyKeys: Boolean
    ) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().putString(KEY_MODULAR_SLOTS_JSON, slots.toJsonString())
        if (syncLegacyKeys) {
            val safeChar = slots.character.trim().ifEmpty { DEFAULT_CHARACTER_ID }
            editor.putString(KEY_CHARACTER_ID, safeChar)
            val stagePath = stageIdToAssetPath(slots.stage)
            editor.putString(KEY_STAGE_ASSET, stagePath)
            val accObj = JSONObject()
            for ((k, v) in slots.accessory) {
                if (!v.isNullOrBlank()) {
                    accObj.put(k, v.trim())
                }
            }
            editor.putString(KEY_EQUIPPED_ACCESSORIES, accObj.toString())
        }
        editor.apply()
    }

    // --- V3.4.4 Local-Only Cyber Glass Frost, Depth-Effect Clock & Smart Dock Style Accessors ---

    fun getUiDesignPreset(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_UI_DESIGN_PRESET, NiraUiTokens.DESIGN_PRESET_CYBER_GLASS_FROST)
            ?.trim()?.lowercase().orEmpty()
        return if (raw == NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED) {
            NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED
        } else {
            NiraUiTokens.DESIGN_PRESET_CYBER_GLASS_FROST
        }
    }

    fun setUiDesignPreset(context: Context, preset: String) {
        val safe = if (preset.trim().equals(NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED, ignoreCase = true)) {
            NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED
        } else {
            NiraUiTokens.DESIGN_PRESET_CYBER_GLASS_FROST
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_UI_DESIGN_PRESET, safe)
            .apply()
    }

    fun isDepthClockEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEPTH_CLOCK_ENABLED, true)
    }

    fun setDepthClockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEPTH_CLOCK_ENABLED, enabled)
            .apply()
    }

    fun getDepthClockStyle(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEPTH_CLOCK_STYLE, DepthClockRenderer.STYLE_FROST_GLASS)
        return DepthClockRenderer.normalizeStyle(raw)
    }

    fun setDepthClockStyle(context: Context, style: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DEPTH_CLOCK_STYLE, DepthClockRenderer.normalizeStyle(style))
            .apply()
    }

    fun getDepthClockScale(context: Context): Float {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_DEPTH_CLOCK_SCALE, 1.0f)
            .coerceIn(0.75f, 1.25f)
    }

    fun setDepthClockScale(context: Context, scale: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_DEPTH_CLOCK_SCALE, scale.coerceIn(0.75f, 1.25f))
            .apply()
    }

    fun getWidgetGlassMode(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WIDGET_GLASS_MODE, WIDGET_GLASS_FROST_65)?.trim()?.lowercase().orEmpty()
        return when (raw) {
            WIDGET_GLASS_AMOLED -> WIDGET_GLASS_AMOLED
            WIDGET_GLASS_CLEAR_30 -> WIDGET_GLASS_CLEAR_30
            else -> WIDGET_GLASS_FROST_65
        }
    }

    fun setWidgetGlassMode(context: Context, mode: String) {
        val safe = when (mode.trim().lowercase()) {
            WIDGET_GLASS_AMOLED -> WIDGET_GLASS_AMOLED
            WIDGET_GLASS_CLEAR_30 -> WIDGET_GLASS_CLEAR_30
            else -> WIDGET_GLASS_FROST_65
        }
        val mappedOpacity = when (safe) {
            WIDGET_GLASS_AMOLED -> 0.96f
            WIDGET_GLASS_CLEAR_30 -> 0.30f
            else -> 0.65f
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WIDGET_GLASS_MODE, safe)
            .putFloat(KEY_DOCK_OPACITY, mappedOpacity)
            .apply()
    }

    fun getWidgetAccentMode(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WIDGET_ACCENT_MODE, COLOR_DRIVE_BATTERY)?.trim()?.lowercase().orEmpty()
        return when (raw) {
            COLOR_DRIVE_THEME -> COLOR_DRIVE_THEME
            COLOR_DRIVE_WEATHER -> COLOR_DRIVE_WEATHER
            else -> COLOR_DRIVE_BATTERY
        }
    }

    fun setWidgetAccentMode(context: Context, mode: String) {
        val safe = when (mode.trim().lowercase()) {
            COLOR_DRIVE_THEME -> COLOR_DRIVE_THEME
            COLOR_DRIVE_WEATHER -> COLOR_DRIVE_WEATHER
            else -> COLOR_DRIVE_BATTERY
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WIDGET_ACCENT_MODE, safe)
            .apply()
    }

    // --- V3.4.5 Local-Only Vector Home Icon Pack Accessors ---

    fun getIconPackStyle(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ICON_PACK_STYLE, IconPackVectorRenderer.STYLE_CYBER_GLASS)
        return IconPackVectorRenderer.normalizeStyle(raw)
    }

    fun setIconPackStyle(context: Context, style: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ICON_PACK_STYLE, IconPackVectorRenderer.normalizeStyle(style))
            .apply()
    }

    fun getIconPackShape(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ICON_PACK_SHAPE, IconPackVectorRenderer.SHAPE_SQUIRCLE)
        return IconPackVectorRenderer.normalizeShape(raw)
    }

    fun setIconPackShape(context: Context, shape: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ICON_PACK_SHAPE, IconPackVectorRenderer.normalizeShape(shape))
            .apply()
    }

    fun getIconPackAccentMode(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ICON_PACK_ACCENT_MODE, IconPackVectorRenderer.ACCENT_THEME)
        return IconPackVectorRenderer.normalizeAccentMode(raw)
    }

    fun setIconPackAccentMode(context: Context, mode: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ICON_PACK_ACCENT_MODE, IconPackVectorRenderer.normalizeAccentMode(mode))
            .apply()
    }

    // --- V3.5.0 Local-Only 4-in-1 Theme Store & Dual-Scene Pre-Blur Accessors ---

    fun getActiveThemeSetId(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_THEME_SET_ID, ThemeStoreCatalog.ID_CYBER_AI_SET_01)
            ?.trim().orEmpty()
        return raw.ifEmpty { ThemeStoreCatalog.ID_CYBER_AI_SET_01 }
    }

    fun setActiveThemeSetId(context: Context, themeSetId: String) {
        val safe = themeSetId.trim().ifEmpty { ThemeStoreCatalog.ID_CYBER_AI_SET_01 }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_THEME_SET_ID, safe)
            .apply()
    }

    fun getLockClockMode(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOCK_CLOCK_MODE, ThemeSetManifest.CLOCK_MODE_SMART_FIT)
        return ThemeSetManifest.normalizeClockMode(raw)
    }

    fun setLockClockMode(context: Context, mode: String) {
        val safe = ThemeSetManifest.normalizeClockMode(mode)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCK_CLOCK_MODE, safe)
            .apply()
    }

    fun getDepthClockYPct(context: Context): Float {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_DEPTH_CLOCK_Y_PCT, 0.16f)
            .coerceIn(0.10f, 0.28f)
    }

    fun setDepthClockYPct(context: Context, yPct: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_DEPTH_CLOCK_Y_PCT, yPct.coerceIn(0.10f, 0.28f))
            .apply()
    }

    fun isHomeBlurEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HOME_BLUR_ENABLED, true)
    }

    fun setHomeBlurEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HOME_BLUR_ENABLED, enabled)
            .apply()
    }

    // --- V3.5.2 Local-Only Apply Hub & 4x2 Smart Dock Music Control Accessors ---

    fun getApplyHubLastThemeId(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APPLY_HUB_LAST_THEME_ID, "")?.trim().orEmpty()
    }

    fun getApplyHubStepsMask(context: Context): Int {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_APPLY_HUB_STEPS_MASK, 0).coerceIn(0, 7)
    }

    fun setApplyHubProgress(context: Context, themeId: String, stepsMask: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APPLY_HUB_LAST_THEME_ID, themeId.trim())
            .putInt(KEY_APPLY_HUB_STEPS_MASK, stepsMask.coerceIn(0, 7))
            .apply()
    }

    fun isDockMusicControlsEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DOCK_MUSIC_CONTROLS_ENABLED, true)
    }

    fun setDockMusicControlsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DOCK_MUSIC_CONTROLS_ENABLED, enabled)
            .apply()
    }

    // --- V3.5.4 Local-Only Per-Mode Character Visibility & Cached Video Metadata Accessors ---

    fun isVideoShowCharacterEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_VIDEO_SHOW_CHARACTER)) {
            return prefs.getBoolean(KEY_VIDEO_SHOW_CHARACTER, false)
        }
        // Upgrade compatibility: preserve existing live user_video setting if active, otherwise default OFF
        return if (getActiveThemeMode(context) == THEME_USER_VIDEO) {
            prefs.getBoolean(KEY_SHOW_CHARACTER, false)
        } else {
            false
        }
    }

    fun setVideoShowCharacterEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_VIDEO_SHOW_CHARACTER, enabled)
            .apply()
    }

    fun isStage25dShowCharacterEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_STAGE25D_SHOW_CHARACTER)) {
            return prefs.getBoolean(KEY_STAGE25D_SHOW_CHARACTER, true)
        }
        return if (getActiveThemeMode(context) == THEME_25D_CYBERLAB) {
            prefs.getBoolean(KEY_SHOW_CHARACTER, true)
        } else {
            true
        }
    }

    fun setStage25dShowCharacterEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_STAGE25D_SHOW_CHARACTER, enabled)
            .apply()
    }

    fun resolveShowCharacterForMode(context: Context, themeMode: String): Boolean {
        return when (themeMode) {
            THEME_USER_VIDEO -> isVideoShowCharacterEnabled(context)
            THEME_LIVE_SHADER -> false
            else -> isStage25dShowCharacterEnabled(context)
        }
    }

    fun setShowCharacterForMode(context: Context, themeMode: String, enabled: Boolean, syncLegacyKey: Boolean = false) {
        val editor = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
        when (themeMode) {
            THEME_USER_VIDEO -> editor.putBoolean(KEY_VIDEO_SHOW_CHARACTER, enabled)
            THEME_25D_CYBERLAB -> editor.putBoolean(KEY_STAGE25D_SHOW_CHARACTER, enabled)
            THEME_LIVE_SHADER -> {
                // Live Shader never renders character; never leak onto other modes
            }
        }
        if (syncLegacyKey) {
            editor.putBoolean(KEY_SHOW_CHARACTER, if (themeMode == THEME_LIVE_SHADER) false else enabled)
        }
        editor.apply()
    }

    fun getLocalVideoMetadata(context: Context): VideoMetadataSnapshot {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val w = prefs.getInt(KEY_LOCAL_VIDEO_WIDTH, 0)
        val h = prefs.getInt(KEY_LOCAL_VIDEO_HEIGHT, 0)
        val rot = VideoViewportTransform.normalizeRotation(prefs.getInt(KEY_LOCAL_VIDEO_ROTATION, 0))
        val fps = prefs.getFloat(KEY_LOCAL_VIDEO_FPS, 30f).let { if (it in 12f..120f) it else 30f }
        return VideoMetadataSnapshot(
            width = w,
            height = h,
            rotationDegrees = rot,
            fps = fps,
            isValid = (w > 0 && h > 0)
        )
    }

    fun setLocalVideoMetadata(context: Context, meta: VideoMetadataSnapshot) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_LOCAL_VIDEO_WIDTH, meta.width.coerceAtLeast(0))
            .putInt(KEY_LOCAL_VIDEO_HEIGHT, meta.height.coerceAtLeast(0))
            .putInt(KEY_LOCAL_VIDEO_ROTATION, VideoViewportTransform.normalizeRotation(meta.rotationDegrees))
            .putFloat(KEY_LOCAL_VIDEO_FPS, if (meta.fps in 12f..120f) meta.fps else 30f)
            .apply()
    }

    // --- V3.5.6 Local-Only Global Language, °C/°F Temperature Unit & Provider Attribution ---

    fun getAppLanguage(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_LANGUAGE, LocalePrefHelper.LANG_SYSTEM)
        return LocalePrefHelper.normalizeLanguageMode(raw)
    }

    fun setAppLanguage(context: Context, mode: String) {
        val safe = LocalePrefHelper.normalizeLanguageMode(mode)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LANGUAGE, safe)
            .apply()
    }

    fun getWeatherTempUnit(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WEATHER_TEMP_UNIT, TemperatureUnitHelper.UNIT_CELSIUS)
        return TemperatureUnitHelper.normalizeUnit(raw)
    }

    fun setWeatherTempUnit(context: Context, unit: String) {
        val safe = TemperatureUnitHelper.normalizeUnit(unit)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WEATHER_TEMP_UNIT, safe)
            .apply()
    }

    fun getWeatherProviderAttribution(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WEATHER_PROVIDER_ATTR, "")?.trim().orEmpty()
    }

    fun setWeatherProviderAttribution(context: Context, attribution: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WEATHER_PROVIDER_ATTR, attribution.trim().take(96))
            .apply()
    }

    // --- V3.5.7 Local-Only Cloudflare Billing Verifier & R2 Theme Catalog Accessors ---

    fun getBillingVerifierUrl(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BILLING_VERIFIER_URL, "")?.trim().orEmpty()
    }

    fun setBillingVerifierUrl(context: Context, url: String) {
        val clean = url.trim()
        val safe = if (clean.isEmpty() || PatchSecurityValidator.isValidHttpsUrl(clean)) clean else ""
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BILLING_VERIFIER_URL, safe)
            .apply()
    }

    fun getBillingLastVerifierStatus(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BILLING_LAST_VERIFIER_STATUS, CloudflareReceiptVerifier.STATUS_UNCONFIGURED_FALLBACK)
            ?.trim().orEmpty().ifEmpty { CloudflareReceiptVerifier.STATUS_UNCONFIGURED_FALLBACK }
    }

    fun setBillingLastVerifierStatus(context: Context, status: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BILLING_LAST_VERIFIER_STATUS, status.trim().take(48))
            .apply()
    }

    fun getR2CatalogUrl(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_R2_CATALOG_URL, "")?.trim().orEmpty()
    }

    fun setR2CatalogUrl(context: Context, url: String) {
        val clean = url.trim()
        val safe = if (clean.isEmpty() || PatchSecurityValidator.isValidHttpsUrl(clean)) clean else ""
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_R2_CATALOG_URL, safe)
            .apply()
    }

    fun getR2LastSyncStatus(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_R2_LAST_SYNC_STATUS, "OFFLINE_BUNDLED")
            ?.trim().orEmpty().ifEmpty { "OFFLINE_BUNDLED" }
    }

    fun setR2LastSyncStatus(context: Context, status: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_R2_LAST_SYNC_STATUS, status.trim().take(48))
            .apply()
    }

    // --- V3.5.8 Local-Only Photo Studio Accessors (Never Synced to Cloud Firestore) ---

    fun getActiveCustomStudioId(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_CUSTOM_STUDIO_ID, "")?.trim().orEmpty()
        return if (CustomStudioThemeStore.isCustomStudioThemeId(raw)) raw else ""
    }

    fun setActiveCustomStudioId(context: Context, customId: String) {
        val clean = customId.trim()
        val safe = if (CustomStudioThemeStore.isCustomStudioThemeId(clean)) clean else ""
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_CUSTOM_STUDIO_ID, safe)
            .apply()
    }

    /**
     * Pure-JVM single-source-of-truth Custom Studio ID resolver across Preview, Picker, and Home (V3.7.3).
     * Prevents stale `activeCustomStudioId` / `activeThemeSetId` from overriding `user_local_video` or starter themes.
     */
    fun resolveEffectiveCustomStudioId(
        overrideActiveThemeId: String?,
        prefActiveThemeId: String,
        prefCustomStudioId: String,
        prefActiveThemeSetId: String
    ): String {
        if (overrideActiveThemeId != null) {
            val cleanOverride = overrideActiveThemeId.trim()
            return if (CustomStudioThemeStore.isCustomStudioThemeId(cleanOverride)) cleanOverride else ""
        }
        val cleanActiveTheme = prefActiveThemeId.trim()
        if (CustomStudioThemeStore.isCustomStudioThemeId(cleanActiveTheme)) {
            return cleanActiveTheme
        }
        if (cleanActiveTheme.isNotEmpty()) {
            return ""
        }
        val cleanCustom = prefCustomStudioId.trim()
        if (CustomStudioThemeStore.isCustomStudioThemeId(cleanCustom)) return cleanCustom
        val cleanSet = prefActiveThemeSetId.trim()
        return if (CustomStudioThemeStore.isCustomStudioThemeId(cleanSet)) cleanSet else ""
    }

    /**
     * Pure-JVM single-source-of-truth active relative video path resolver shared by Preview, Picker, and Home (V3.7.3).
     */
    fun resolveActiveVideoRelPath(
        themeMode: String,
        effectiveCustomStudioId: String,
        customStudioHasVideo: Boolean,
        localVideoRelPath: String
    ): String {
        if (CustomStudioThemeStore.isCustomStudioThemeId(effectiveCustomStudioId) && customStudioHasVideo) {
            return "custom_studio/$effectiveCustomStudioId/${CustomStudioThemeStore.FILE_VIDEO_BG}"
        }
        if (themeMode == THEME_USER_VIDEO) {
            return localVideoRelPath.trim()
        }
        return ""
    }

    /**
     * Clears stale Custom Studio pointers whenever a non-custom theme (e.g. user_local_video or 2.5D) becomes active.
     */
    fun clearActiveCustomStudioIfNonCustomTheme(context: Context, activeThemeId: String) {
        if (CustomStudioThemeStore.isCustomStudioThemeId(activeThemeId)) return
        setActiveCustomStudioId(context, "")
        val curSet = getActiveThemeSetId(context)
        if (CustomStudioThemeStore.isCustomStudioThemeId(curSet)) {
            setActiveThemeSetId(context, ThemeLaunchCatalogV357.ID_CYBER_AI_SET_01)
        }
    }

    fun isStudioCutoutEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_STUDIO_CUTOUT_ENABLED, true)
    }

    fun setStudioCutoutEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_STUDIO_CUTOUT_ENABLED, enabled)
            .apply()
    }

    // --- V3.5.9 Local-Only Video Studio, 6-Layer Mixer & Procedural GLSL Accessors ---

    fun getStudioProceduralPreset(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STUDIO_PROCEDURAL_PRESET, StudioProceduralGlslGenerator.PRESET_CYBER_GRID)
            ?.trim().orEmpty()
        return StudioProceduralGlslGenerator.normalizePresetId(raw)
    }

    fun setStudioProceduralPreset(context: Context, presetId: String) {
        val safe = StudioProceduralGlslGenerator.normalizePresetId(presetId)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STUDIO_PROCEDURAL_PRESET, safe)
            .apply()
    }

    fun getStudioProceduralSeed(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_STUDIO_PROCEDURAL_SEED, StudioProceduralGlslGenerator.DEFAULT_SEED)
    }

    fun setStudioProceduralSeed(context: Context, seed: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_STUDIO_PROCEDURAL_SEED, seed)
            .apply()
    }

    fun getStudioVideoLoopMode(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STUDIO_VIDEO_LOOP_MODE, StudioLayerMixerSpec.LOOP_STANDARD)
            ?.trim().orEmpty()
        return StudioLayerMixerSpec.normalizeLoopMode(raw)
    }

    fun setStudioVideoLoopMode(context: Context, loopMode: String) {
        val safe = StudioLayerMixerSpec.normalizeLoopMode(loopMode)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STUDIO_VIDEO_LOOP_MODE, safe)
            .apply()
    }

    fun getStudioVideoSpeed(context: Context): Float {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_STUDIO_VIDEO_SPEED, 1.0f)
        return StudioLayerMixerSpec.clampPlaybackSpeed(raw)
    }

    fun setStudioVideoSpeed(context: Context, speed: Float) {
        val safe = StudioLayerMixerSpec.clampPlaybackSpeed(speed)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_STUDIO_VIDEO_SPEED, safe)
            .apply()
    }

    fun getStudioMixerPedestalIntensity(context: Context): Float {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_STUDIO_MIXER_PEDESTAL_INTENSITY, 1.0f)
        return StudioLayerMixerSpec.clampPedestalIntensity(raw)
    }

    fun setStudioMixerPedestalIntensity(context: Context, intensity: Float) {
        val safe = StudioLayerMixerSpec.clampPedestalIntensity(intensity)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_STUDIO_MIXER_PEDESTAL_INTENSITY, safe)
            .apply()
    }

    // --- V3.6.0 Queue 5 Local-Only Per-Character Aura & FX Overrides Accessors (Never Synced to Cloud Firestore) ---

    fun getCharAuraFxOverridesJson(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CHAR_AURA_FX_OVERRIDES_JSON, "")
            ?.trim().orEmpty()
    }

    fun setCharAuraFxOverride(context: Context, characterId: String, spec: CharacterAuraFxSpec) {
        val current = getCharAuraFxOverridesJson(context)
        val updated = ModularCharacterRegistry.putOverrideInJson(current, characterId, spec)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CHAR_AURA_FX_OVERRIDES_JSON, updated)
            .apply()
    }

    fun resetCharAuraFxOverride(context: Context, characterId: String) {
        val current = getCharAuraFxOverridesJson(context)
        val updated = ModularCharacterRegistry.removeOverrideInJson(current, characterId)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CHAR_AURA_FX_OVERRIDES_JSON, updated)
            .apply()
    }

    fun hasCharAuraFxOverride(context: Context, characterId: String): Boolean {
        return ModularCharacterRegistry.hasOverrideInJson(getCharAuraFxOverridesJson(context), characterId)
    }

    // --- V3.6.1 Queue 5B Local-Only Mini Companion 30 mm Rig & Vault Accessors (Never Synced to Cloud Firestore) ---

    fun isCompanionEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COMPANION_ENABLED, false)
    }

    fun setCompanionEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COMPANION_ENABLED, enabled)
            .apply()
    }

    fun getActiveCompanionId(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COMPANION_ACTIVE_ID, "nira_chibi_01")
            ?.trim().orEmpty()
        return raw.ifEmpty { "nira_chibi_01" }
    }

    fun setActiveCompanionId(context: Context, companionId: String) {
        val safe = companionId.trim().ifEmpty { "nira_chibi_01" }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COMPANION_ACTIVE_ID, safe)
            .apply()
    }

    fun getCompanionSizeMm(context: Context): Float {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_COMPANION_SIZE_MM, 30.0f)
        return if (raw.isFinite()) raw.coerceIn(20.0f, 45.0f) else 30.0f
    }

    fun setCompanionSizeMm(context: Context, heightMm: Float) {
        val safe = if (heightMm.isFinite()) heightMm.coerceIn(20.0f, 45.0f) else 30.0f
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_COMPANION_SIZE_MM, safe)
            .apply()
    }

    fun isCompanionHideOnLockScreen(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COMPANION_HIDE_LOCKSCREEN, true)
    }

    fun setCompanionHideOnLockScreen(context: Context, hide: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COMPANION_HIDE_LOCKSCREEN, hide)
            .apply()
    }

    fun getCompanionResetPositionStamp(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_COMPANION_RESET_STAMP, 0L)
    }

    fun setCompanionResetPositionStamp(context: Context, stampMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_COMPANION_RESET_STAMP, stampMs)
            .apply()
    }

    // --- V3.6.2 Queue 6 Local-Only In-App Feedback Box Accessors (Never Synced to Cloud Firestore) ---

    fun getFeedbackLastSubmitMs(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_FEEDBACK_LAST_SUBMIT_MS, 0L)
            .coerceAtLeast(0L)
    }

    fun setFeedbackLastSubmitMs(context: Context, timestampMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_FEEDBACK_LAST_SUBMIT_MS, timestampMs.coerceAtLeast(0L))
            .apply()
    }

    fun getFeedbackProxyUrl(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FEEDBACK_PROXY_URL, "")?.trim().orEmpty()
    }

    fun setFeedbackProxyUrl(context: Context, url: String) {
        val clean = url.trim()
        val safe = if (clean.isEmpty() || FeedbackSubmitClient.isValidFeedbackProxyUrl(clean)) clean else ""
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FEEDBACK_PROXY_URL, safe)
            .apply()
    }

    fun getFeedbackLastStatus(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FEEDBACK_LAST_STATUS, FeedbackSubmitStatus.UNCONFIGURED_PROXY.wireCode)
            ?.trim().orEmpty().ifEmpty { FeedbackSubmitStatus.UNCONFIGURED_PROXY.wireCode }
    }

    fun setFeedbackLastStatus(context: Context, status: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FEEDBACK_LAST_STATUS, status.trim().take(48))
            .apply()
    }

    // --- V3.6.4 Queue 7B Local-Only Onboarding & Play In-App Review Accessors (Never Synced to Firestore) ---

    fun isOnboardingCompleted(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARDING_COMPLETED, false)
    }

    fun setOnboardingCompleted(context: Context, completed: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_COMPLETED, completed)
            .apply()
    }

    fun getOnboardingStyle(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ONBOARDING_STYLE, "25d_character")
            ?.trim().orEmpty()
        return raw.ifEmpty { "25d_character" }
    }

    fun setOnboardingStyle(context: Context, styleId: String) {
        val safe = styleId.trim().take(40).ifEmpty { "25d_character" }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ONBOARDING_STYLE, safe)
            .apply()
    }

    fun getReviewLastPromptMs(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_REVIEW_LAST_PROMPT_MS, 0L)
            .coerceAtLeast(0L)
    }

    fun setReviewLastPromptMs(context: Context, timestampMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_REVIEW_LAST_PROMPT_MS, timestampMs.coerceAtLeast(0L))
            .apply()
    }

    // --- V3.7.0 Queue 8 Local-Only R2 Multi-Catalog & Preview Cache Accessors ---

    fun getR2IndexEtag(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_R2_INDEX_ETAG, "")?.trim().orEmpty()
    }

    fun setR2IndexEtag(context: Context, etag: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_R2_INDEX_ETAG, etag.trim().take(128))
            .apply()
    }

    fun getR2ShardEtagsJson(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_R2_SHARD_ETAGS_JSON, "{}")?.trim().orEmpty().ifEmpty { "{}" }
    }

    fun setR2ShardEtagsJson(context: Context, json: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_R2_SHARD_ETAGS_JSON, json.trim().take(2048).ifEmpty { "{}" })
            .apply()
    }

    fun isR2CatalogSigRequired(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_R2_CATALOG_SIG_REQUIRED, false)
    }

    fun setR2CatalogSigRequired(context: Context, required: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_R2_CATALOG_SIG_REQUIRED, required)
            .apply()
    }

    fun getActiveR2WallpaperId(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_R2_WALLPAPER_ID, "")?.trim().orEmpty()
        return if (com.nira.livewallpaper.security.AssetSecurityValidator.isValidVaultId(raw)) raw else ""
    }

    fun setActiveR2WallpaperId(context: Context, wallId: String) {
        val clean = wallId.trim()
        val safe = if (com.nira.livewallpaper.security.AssetSecurityValidator.isValidVaultId(clean)) clean else ""
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_R2_WALLPAPER_ID, safe)
            .apply()
    }

    fun getR2PreviewCacheCapMb(context: Context): Int {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_R2_PREVIEW_CACHE_CAP_MB, 40)
            .coerceIn(10, 40)
    }

    fun setR2PreviewCacheCapMb(context: Context, capMb: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_R2_PREVIEW_CACHE_CAP_MB, capMb.coerceIn(10, 40))
            .apply()
    }

    // --- V3.7.1 Queue 9A Local-Only Post-First-Apply OEM Helper Nudge Flag ---

    fun isOemPostApplyTipShown(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OEM_POST_APPLY_TIP_SHOWN, false)
    }

    fun setOemPostApplyTipShown(context: Context, shown: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OEM_POST_APPLY_TIP_SHOWN, shown)
            .apply()
    }

    // --- V3.7.2 Queue 9B-1 Local-Only Visual Variety Pack Part 1/2 Prefs (Never Synced to Firestore) ---

    fun getColorMoodPresetId(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COLOR_MOOD_PRESET_ID, com.nira.livewallpaper.theme.ColorMoodCatalog.MOOD_THEME_DEFAULT)
        return com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeMoodId(raw)
    }

    fun setColorMoodPresetId(context: Context, presetId: String) {
        val norm = com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeMoodId(presetId)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COLOR_MOOD_PRESET_ID, norm)
            .putString(KEY_CUSTOM_ACCENT_PRIMARY_HEX, "")
            .putString(KEY_CUSTOM_ACCENT_SECONDARY_HEX, "")
            .apply()
    }

    fun getCustomAccentPrimaryHex(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM_ACCENT_PRIMARY_HEX, "")
        return com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeHexOrEmpty(raw)
    }

    fun getCustomAccentSecondaryHex(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM_ACCENT_SECONDARY_HEX, "")
        return com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeHexOrEmpty(raw)
    }

    fun setCustomDualToneAccentHex(context: Context, primaryHex: String, secondaryHex: String) {
        val cleanP = com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeHexOrEmpty(primaryHex)
        val cleanS = com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeHexOrEmpty(secondaryHex)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_ACCENT_PRIMARY_HEX, cleanP)
            .putString(KEY_CUSTOM_ACCENT_SECONDARY_HEX, cleanS)
            .apply()
    }

    /**
     * Dual-Tone Accent One-Sync: applies a Color Mood Preset cleanly across Wallpaper Aura/HUD,
     * Depth Clock, Smart Dock border accent, and Icon Pack accent via existing Local-Only prefs
     * (preserves cyber_ai_set_01 defaults when MOOD_THEME_DEFAULT is chosen; 0 login required).
     */
    fun applyColorMoodPresetOneSync(context: Context, presetId: String) {
        val norm = com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeMoodId(presetId)
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_COLOR_MOOD_PRESET_ID, norm)
            .putString(KEY_CUSTOM_ACCENT_PRIMARY_HEX, "")
            .putString(KEY_CUSTOM_ACCENT_SECONDARY_HEX, "")
        if (norm != com.nira.livewallpaper.theme.ColorMoodCatalog.MOOD_THEME_DEFAULT) {
            editor.putString(KEY_COLOR_DRIVE_MODE, COLOR_DRIVE_THEME)
            editor.putString(KEY_WIDGET_ACCENT_MODE, COLOR_DRIVE_THEME)
            editor.putString(KEY_ICON_PACK_ACCENT_MODE, IconPackVectorRenderer.ACCENT_THEME)
        }
        editor.apply()
    }

    fun getBatteryPaletteId(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BATTERY_PALETTE_ID, com.nira.livewallpaper.theme.ColorMoodCatalog.BATTERY_PALETTE_CLASSIC_CYBER_CYAN)
        return com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeBatteryPaletteId(raw)
    }

    fun setBatteryPaletteId(context: Context, paletteId: String) {
        val norm = com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeBatteryPaletteId(paletteId)
        BatteryAuraPalette.setActivePaletteId(norm)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BATTERY_PALETTE_ID, norm)
            .apply()
    }

    fun getReadabilityScrimAlpha(context: Context): Float {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_READABILITY_SCRIM_ALPHA, com.nira.livewallpaper.theme.ColorMoodCatalog.DEFAULT_READABILITY_SCRIM)
        return com.nira.livewallpaper.theme.ColorMoodCatalog.clampReadabilityScrim(raw)
    }

    fun setReadabilityScrimAlpha(context: Context, scrimAlpha: Float) {
        val safe = com.nira.livewallpaper.theme.ColorMoodCatalog.clampReadabilityScrim(scrimAlpha)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_READABILITY_SCRIM_ALPHA, safe)
            .apply()
    }

    fun getColorGradeMode(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COLOR_GRADE_MODE, com.nira.livewallpaper.theme.ColorMoodCatalog.GRADE_NONE)
        return com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeColorGrade(raw)
    }

    fun setColorGradeMode(context: Context, mode: String) {
        val norm = com.nira.livewallpaper.theme.ColorMoodCatalog.normalizeColorGrade(mode)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COLOR_GRADE_MODE, norm)
            .apply()
    }

    fun getTapFxStyle(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TAP_FX_STYLE, com.nira.livewallpaper.theme.VisualVarietyCore.TAP_FX_CYBER_RIPPLE)
        return com.nira.livewallpaper.theme.VisualVarietyCore.normalizeTapFxStyle(raw)
    }

    fun setTapFxStyle(context: Context, style: String) {
        val norm = com.nira.livewallpaper.theme.VisualVarietyCore.normalizeTapFxStyle(style)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TAP_FX_STYLE, norm)
            .apply()
    }

    fun getChargeFxStyle(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CHARGE_FX_STYLE, com.nira.livewallpaper.theme.VisualVarietyCore.CHARGE_FX_SCAN_UP)
        return com.nira.livewallpaper.theme.VisualVarietyCore.normalizeChargeFxStyle(raw)
    }

    fun setChargeFxStyle(context: Context, style: String) {
        val norm = com.nira.livewallpaper.theme.VisualVarietyCore.normalizeChargeFxStyle(style)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CHARGE_FX_STYLE, norm)
            .apply()
    }

    fun getFxDensityLevel(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FX_DENSITY_LEVEL, com.nira.livewallpaper.theme.VisualVarietyCore.FX_LEVEL_NORMAL)
        return com.nira.livewallpaper.theme.VisualVarietyCore.normalizeFxLevel(raw)
    }

    fun setFxDensityLevel(context: Context, level: String) {
        val norm = com.nira.livewallpaper.theme.VisualVarietyCore.normalizeFxLevel(level)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FX_DENSITY_LEVEL, norm)
            .apply()
    }

    fun getGyroDepthPreset(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_GYRO_DEPTH_PRESET)) {
            if (!isGyroParallaxEnabled(context)) {
                return com.nira.livewallpaper.theme.VisualVarietyCore.GYRO_PRESET_OFF
            }
            return com.nira.livewallpaper.theme.VisualVarietyCore.strengthToGyroPreset(getGyroStrength(context))
        }
        return com.nira.livewallpaper.theme.VisualVarietyCore.normalizeGyroPreset(
            prefs.getString(KEY_GYRO_DEPTH_PRESET, com.nira.livewallpaper.theme.VisualVarietyCore.GYRO_PRESET_NORMAL)
        )
    }

    fun setGyroDepthPreset(context: Context, preset: String) {
        val norm = com.nira.livewallpaper.theme.VisualVarietyCore.normalizeGyroPreset(preset)
        val strength = com.nira.livewallpaper.theme.VisualVarietyCore.gyroPresetToStrength(norm)
        val enabled = (norm != com.nira.livewallpaper.theme.VisualVarietyCore.GYRO_PRESET_OFF)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GYRO_DEPTH_PRESET, norm)
            .putBoolean(KEY_GYRO_PARALLAX_ENABLED, enabled)
            .putFloat(KEY_GYRO_STRENGTH, strength)
            .apply()
    }

    fun isGyroInverted(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_GYRO_INVERT, false)
    }

    fun setGyroInverted(context: Context, inverted: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_GYRO_INVERT, inverted)
            .apply()
    }

    fun getDepthClockFontStyle(context: Context): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEPTH_CLOCK_FONT_STYLE, com.nira.livewallpaper.theme.VisualVarietyCore.CLOCK_FONT_TECH_MONO)
        return com.nira.livewallpaper.theme.VisualVarietyCore.normalizeClockFontStyle(raw)
    }

    fun setDepthClockFontStyle(context: Context, fontStyle: String) {
        val norm = com.nira.livewallpaper.theme.VisualVarietyCore.normalizeClockFontStyle(fontStyle)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DEPTH_CLOCK_FONT_STYLE, norm)
            .apply()
    }

    fun isDepthClock24Hour(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEPTH_CLOCK_24H, true)
    }

    fun setDepthClock24Hour(context: Context, is24h: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEPTH_CLOCK_24H, is24h)
            .apply()
    }

    fun isDepthClockShowDate(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEPTH_CLOCK_SHOW_DATE, true)
    }

    fun setDepthClockShowDate(context: Context, showDate: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEPTH_CLOCK_SHOW_DATE, showDate)
            .apply()
    }

    fun isTriggerOnlyVideoEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_TRIGGER_ONLY_VIDEO_ENABLED, false)
    }

    fun setTriggerOnlyVideoEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TRIGGER_ONLY_VIDEO_ENABLED, enabled)
            .apply()
    }

    fun isHapticFeedbackEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, true)
    }

    fun setHapticFeedbackEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, enabled)
            .apply()
    }

    fun getAckedIncidentSeq(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_ACKED_INCIDENT_SEQ, 0L)
            .coerceAtLeast(0L)
    }

    fun setAckedIncidentSeq(context: Context, seq: Long) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val cur = prefs.getLong(KEY_ACKED_INCIDENT_SEQ, 0L).coerceAtLeast(0L)
        val next = maxOf(cur, seq.coerceAtLeast(0L))
        if (next != cur) {
            prefs.edit().putLong(KEY_ACKED_INCIDENT_SEQ, next).apply()
        }
    }

    fun getLastSeenAppVc(context: Context): Int {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_LAST_SEEN_APP_VC, 0)
    }

    fun setLastSeenAppVc(context: Context, vc: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_LAST_SEEN_APP_VC, vc)
            .apply()
    }

    fun getSafeModeSeenEpochMs(context: Context): Long {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_SAFE_MODE_SEEN_EPOCH_MS, 0L)
            .coerceAtLeast(0L)
    }

    fun setSafeModeSeenEpochMs(context: Context, epochMs: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_SAFE_MODE_SEEN_EPOCH_MS, epochMs.coerceAtLeast(0L))
            .apply()
    }

    fun stageAssetPathToId(assetPath: String): String {
        val clean = assetPath.trim().substringAfterLast('/')
        return clean.substringBeforeLast('.').ifEmpty { "cyberlab_calm" }
    }

    fun stageIdToAssetPath(stageId: String): String {
        val clean = stageId.trim().ifEmpty { "cyberlab_calm" }
        return if (clean.contains('/')) clean else "stages/$clean.png"
    }
}
// EOF_VERIFIED: WallpaperPrefs.kt
