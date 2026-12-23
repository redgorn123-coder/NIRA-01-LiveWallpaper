package com.nira.livewallpaper

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Android Quick Settings Tile Service for NIRA 01 Live Wallpaper (V3.4.0 / VC 18).
 * - Registered in AndroidManifest.xml with android.permission.BIND_QUICK_SETTINGS_TILE.
 * - Supports 3 user-selectable action modes configured in MainActivity:
 *   1) NIGHT_TOGGLE  (Default): 1-tap toggle Night AMOLED ON/OFF
 *   2) LOADOUT_CYCLE          : 1-tap cycle 2.5D -> Local Video (auto-skips if missing) -> Live Shader
 *   3) ECO_TOGGLE             : 1-tap toggle Eco 20fps + disable Weather FX
 * - Strictly uses WallpaperPrefs + internal package-scoped broadcast (respects SafeModeStateGuard
 *   & Singleton MediaCodecLeaseGuard; never spawns duplicate ExoPlayer).
 */
class NiraQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisuals()
    }

    override fun onClick() {
        super.onClick()
        val appCtx = applicationContext
        try {
            val mode = WallpaperPrefs.getQuickTileMode(appCtx)
            when (mode) {
                WallpaperPrefs.QS_MODE_LOADOUT_CYCLE -> performSafeLoadoutCycle(appCtx)
                WallpaperPrefs.QS_MODE_ECO_TOGGLE -> {
                    val nextEco = !WallpaperPrefs.isQuickEcoModeActive(appCtx)
                    WallpaperPrefs.setQuickEcoModeActive(appCtx, nextEco)
                    if (nextEco) {
                        WallpaperPrefs.setWeatherFxEnabled(appCtx, false)
                    }
                }
                else -> {
                    NightModeScheduler.toggleManualOverride(appCtx)
                }
            }
            PatchManager.broadcastPatchUpdated(appCtx, WallpaperPrefs.getActivePatchVersion(appCtx))
            SmartDockStateManager.broadcastSync(appCtx)
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "QuickTile",
                event = "QS_TILE_CLICK",
                detail = "mode=$mode"
            )
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(appCtx, "QuickTile", "QS_TILE_ERR", throwable = t)
        }
        refreshTileVisuals()
    }

    private fun performSafeLoadoutCycle(appCtx: android.content.Context) {
        val cur = WallpaperPrefs.getActiveThemeMode(appCtx)
        val videoRel = WallpaperPrefs.getLocalVideoPath(appCtx)
        val hasLocalVideo = videoRel.isNotEmpty() &&
            PatchAssetResolver.resolveLocalFile(appCtx, videoRel) != null &&
            !MediaCodecLeaseGuard.isCircuitTripped()

        val nextMode = when (cur) {
            WallpaperPrefs.THEME_25D_CYBERLAB -> {
                if (hasLocalVideo) {
                    WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_USER_LOCAL_VIDEO)
                    // Cycle into safe Direct Fast Path (0% GL) to respect SafeModeStateGuard
                    WallpaperPrefs.setShowCharacterEnabled(appCtx, false)
                    WallpaperPrefs.setVideoHudOverlayEnabled(appCtx, false)
                    WallpaperPrefs.THEME_USER_VIDEO
                } else {
                    WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_OBSIDIAN_SHADER)
                    WallpaperPrefs.setShowCharacterEnabled(appCtx, false)
                    WallpaperPrefs.THEME_LIVE_SHADER
                }
            }
            WallpaperPrefs.THEME_USER_VIDEO -> {
                WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_OBSIDIAN_SHADER)
                WallpaperPrefs.setShowCharacterEnabled(appCtx, false)
                WallpaperPrefs.THEME_LIVE_SHADER
            }
            else -> {
                WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_CYBERLAB_25D)
                WallpaperPrefs.setShowCharacterEnabled(appCtx, true)
                WallpaperPrefs.THEME_25D_CYBERLAB
            }
        }
        WallpaperPrefs.setActiveThemeMode(appCtx, nextMode)
    }

    private fun refreshTileVisuals() {
        val tile = qsTile ?: return
        val appCtx = applicationContext
        try {
            tile.icon = Icon.createWithResource(appCtx, R.drawable.ic_nira_qs_tile)
            tile.label = getString(R.string.qs_tile_label)
            val mode = WallpaperPrefs.getQuickTileMode(appCtx)
            when (mode) {
                WallpaperPrefs.QS_MODE_LOADOUT_CYCLE -> {
                    val cur = WallpaperPrefs.getActiveThemeMode(appCtx)
                    tile.state = Tile.STATE_ACTIVE
                    val sub = when (cur) {
                        WallpaperPrefs.THEME_USER_VIDEO -> "โหมดวิดีโอเครื่อง"
                        WallpaperPrefs.THEME_LIVE_SHADER -> "โหมด Live Shader"
                        else -> "โหมด 2.5D"
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        tile.subtitle = sub
                    }
                }
                WallpaperPrefs.QS_MODE_ECO_TOGGLE -> {
                    val ecoOn = WallpaperPrefs.isQuickEcoModeActive(appCtx)
                    tile.state = if (ecoOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        tile.subtitle = if (ecoOn) "Eco 20fps (ปิด FX)" else "Eco ปกติ"
                    }
                }
                else -> {
                    val night = NightModeScheduler.evaluateNightState(appCtx)
                    tile.state = if (night.isNightActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        tile.subtitle = if (night.isNightActive) "AMOLED กลางคืน" else "โหมดปกติ"
                    }
                }
            }
            tile.updateTile()
        } catch (_: Throwable) {
        }
    }
}
// EOF_VERIFIED: NiraQuickTileService.kt
