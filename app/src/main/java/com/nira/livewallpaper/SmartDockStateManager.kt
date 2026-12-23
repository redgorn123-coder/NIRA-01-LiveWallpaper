package com.nira.livewallpaper

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat

/**
 * Event-Driven Smart Dock Widgets State & IPC Manager (V3.3.0 -> V3.3.1 Hardened).
 * - Zero polling loops (updatePeriodMillis="0" in all 3 widget XMLs).
 * - Uses direct Launch PendingIntent (< 200ms) + 1-Tap NIRA Executive AI PWA Bridge.
 * - Wrapped in defensive try/catch guards so widget updates never propagate exceptions to Launcher/SystemUI.
 */
object SmartDockStateManager {
    const val ACTION_SMART_DOCK_SYNC = "com.nira.livewallpaper.ACTION_SMART_DOCK_SYNC"
    const val ACTION_QUICK_MOOD_SWITCH = "com.nira.livewallpaper.ACTION_QUICK_MOOD_SWITCH"
    const val NIRA_EXECUTIVE_AI_PWA_URL = "https://redgorn123-coder.github.io/NIRA/"

    const val DOCK_HALO_CAPSULE = "halo_capsule_4x1"
    const val DOCK_ORBIT_RING = "orbit_ring_2x2"
    const val DOCK_CYBER_DECK = "cyber_deck_4x2"

    data class LaunchableAppEntry(
        val packageName: String,
        val label: String
    )

    @Volatile private var lastSyncedBatteryBucket: Int = -1
    @Volatile private var lastSyncedCharging: Boolean? = null

    fun notifyBatteryEventIfThresholdCrossed(
        context: Context,
        batteryPct: Int,
        isCharging: Boolean,
        force: Boolean = false
    ) {
        val bucket = batteryPct.coerceIn(0, 100) / 5
        val chargeChanged = lastSyncedCharging != null && lastSyncedCharging != isCharging
        val firstRun = lastSyncedBatteryBucket < 0
        if (!force && !firstRun && !chargeChanged && bucket == lastSyncedBatteryBucket) {
            return
        }
        lastSyncedBatteryBucket = bucket
        lastSyncedCharging = isCharging
        updateAllWidgets(context.applicationContext)
    }

    fun broadcastSync(context: Context) {
        try {
            val appCtx = context.applicationContext
            updateAllWidgets(appCtx)
            val intent = Intent(ACTION_SMART_DOCK_SYNC).apply {
                setPackage(appCtx.packageName)
            }
            appCtx.sendBroadcast(intent)
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "SmartDock", "BROADCAST_SYNC_ERR", throwable = t)
        }
    }

    fun requestPinWidget(context: Context, providerClass: Class<*>): Boolean {
        return try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val mgr = AppWidgetManager.getInstance(context)
            if (!mgr.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, providerClass)
            mgr.requestPinAppWidget(provider, null, null)
        } catch (_: Throwable) {
            false
        }
    }

    fun discoverLaunchableApps(context: Context): List<LaunchableAppEntry> {
        return try {
            val pm = context.packageManager
            val queryIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolves = pm.queryIntentActivities(queryIntent, 0)
            val seen = LinkedHashSet<String>()
            val out = mutableListOf<LaunchableAppEntry>()
            for (ri in resolves) {
                val pkg = ri.activityInfo?.packageName?.trim().orEmpty()
                if (pkg.isEmpty() || pkg == context.packageName || !seen.add(pkg)) continue
                val label = try {
                    ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg.substringAfterLast('.') }
                } catch (_: Throwable) {
                    pkg.substringAfterLast('.')
                }
                out.add(LaunchableAppEntry(pkg, label))
            }
            out.sortedBy { entry: LaunchableAppEntry -> entry.label.lowercase() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun resolveFavoritePackages(context: Context, maxCount: Int = 6): List<String> {
        val saved = WallpaperPrefs.getDockFavoriteApps(context)
        val pm = context.packageManager
        val valid = saved.filter { pkg: String ->
            try { pm.getLaunchIntentForPackage(pkg) != null } catch (_: Throwable) { false }
        }.toMutableList()
        if (valid.size < maxCount) {
            val discovered = discoverLaunchableApps(context)
            for (app in discovered) {
                if (valid.size >= maxCount) break
                if (app.packageName !in valid) valid.add(app.packageName)
            }
        }
        return valid.take(maxCount)
    }

    fun resolveWidgetColors(context: Context, batteryPct: Int, charging: Boolean): Pair<Int, Int> {
        val theme = ThemeCatalog.getActiveTheme(context)
        val widgetMode = WallpaperPrefs.getWidgetAccentMode(context)
        val weatherSnap = WeatherStateStore.getCachedSnapshot(context)
        val weatherStale = (widgetMode == WallpaperPrefs.COLOR_DRIVE_WEATHER) &&
            WeatherStateStore.isLiveCacheStale(context, weatherSnap)
        val effectiveThemeAccent = if (widgetMode == WallpaperPrefs.COLOR_DRIVE_WEATHER && !weatherStale) {
            weatherSnap.resolveWeatherAccentArgb()
        } else {
            theme.accentArgb
        }
        val effectiveDrive = when {
            widgetMode == WallpaperPrefs.COLOR_DRIVE_WEATHER && weatherStale -> WallpaperPrefs.COLOR_DRIVE_BATTERY
            widgetMode == WallpaperPrefs.COLOR_DRIVE_WEATHER -> WallpaperPrefs.COLOR_DRIVE_THEME
            else -> widgetMode
        }
        val accent = BatteryAuraPalette.resolveEffectiveArgb(
            colorDriveMode = effectiveDrive,
            percent = batteryPct,
            isCharging = charging,
            themeAccentArgb = effectiveThemeAccent
        )
        return accent to theme.secondaryArgb
    }

    fun resolveWidgetGlassModeEffective(context: Context): String {
        val nightActive = NightModeScheduler.evaluateNightState(context).isNightActive
        if (nightActive) return WallpaperPrefs.WIDGET_GLASS_AMOLED
        return WallpaperPrefs.getWidgetGlassMode(context)
    }

    fun formatCompactWeatherBadge(context: Context): String {
        val snap = WeatherStateStore.getCachedSnapshot(context)
        val tempStr = TemperatureUnitHelper.formatCompactTemp(context, snap.tempC)
        return "$tempStr • PM${snap.pm25Ugm3.toInt()}"
    }

    fun formatWidgetStatusChip(context: Context, charging: Boolean): String {
        return when {
            charging -> "CHG"
            NightModeScheduler.evaluateNightState(context).isNightActive -> "AMOLED"
            WallpaperPrefs.isWeatherLiveApiEnabled(context) -> "LIVE"
            else -> "FROST"
        }
    }

    fun resolveEffectiveColors(context: Context, batteryPct: Int, charging: Boolean): Pair<Int, Int> {
        val theme = ThemeCatalog.getActiveTheme(context)
        val driveMode = WallpaperPrefs.getColorDriveMode(context)
        val weatherSnap = WeatherStateStore.getCachedSnapshot(context)
        val weatherStale = (driveMode == WallpaperPrefs.COLOR_DRIVE_WEATHER) &&
            WeatherStateStore.isLiveCacheStale(context, weatherSnap)
        val effectiveThemeAccent = if (driveMode == WallpaperPrefs.COLOR_DRIVE_WEATHER && !weatherStale) {
            weatherSnap.resolveWeatherAccentArgb()
        } else {
            theme.accentArgb
        }
        val effectiveDrive = when {
            driveMode == WallpaperPrefs.COLOR_DRIVE_WEATHER && weatherStale -> WallpaperPrefs.COLOR_DRIVE_BATTERY
            driveMode == WallpaperPrefs.COLOR_DRIVE_WEATHER -> WallpaperPrefs.COLOR_DRIVE_THEME
            else -> driveMode
        }
        val accent = BatteryAuraPalette.resolveEffectiveArgb(
            colorDriveMode = effectiveDrive,
            percent = batteryPct,
            isCharging = charging,
            themeAccentArgb = effectiveThemeAccent
        )
        return accent to theme.secondaryArgb
    }

    fun getActiveWidgetCountsSummary(context: Context): String {
        return try {
            val mgr = AppWidgetManager.getInstance(context)
            val c1 = mgr.getAppWidgetIds(ComponentName(context, HaloCapsuleDockProvider::class.java)).size
            val c2 = mgr.getAppWidgetIds(ComponentName(context, OrbitRingPodProvider::class.java)).size
            val c3 = mgr.getAppWidgetIds(ComponentName(context, CyberCommandDeckProvider::class.java)).size
            "3Forms(4x1=$c1,2x2=$c2,4x2=$c3)"
        } catch (_: Throwable) {
            "3Forms(Ready)"
        }
    }

    fun cycleQuickMood(context: Context) {
        try {
            val appCtx = context.applicationContext
            val nextMode = when (WallpaperPrefs.getActiveThemeMode(appCtx)) {
                WallpaperPrefs.THEME_25D_CYBERLAB -> {
                    WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_OBSIDIAN_SHADER)
                    WallpaperPrefs.setShowCharacterEnabled(appCtx, false)
                    WallpaperPrefs.THEME_LIVE_SHADER
                }
                WallpaperPrefs.THEME_LIVE_SHADER -> {
                    val hasVideo = WallpaperPrefs.getLocalVideoPath(appCtx).isNotEmpty() &&
                        PatchAssetResolver.resolveLocalFile(appCtx, WallpaperPrefs.getLocalVideoPath(appCtx)) != null
                    if (hasVideo) {
                        WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_USER_LOCAL_VIDEO)
                        WallpaperPrefs.setShowCharacterEnabled(appCtx, false)
                        WallpaperPrefs.setVideoHudOverlayEnabled(appCtx, false)
                        WallpaperPrefs.THEME_USER_VIDEO
                    } else {
                        WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_CYBERLAB_25D)
                        WallpaperPrefs.setShowCharacterEnabled(appCtx, true)
                        WallpaperPrefs.THEME_25D_CYBERLAB
                    }
                }
                else -> {
                    WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_CYBERLAB_25D)
                    WallpaperPrefs.setShowCharacterEnabled(appCtx, true)
                    WallpaperPrefs.THEME_25D_CYBERLAB
                }
            }
            WallpaperPrefs.setActiveThemeMode(appCtx, nextMode)
            PatchManager.broadcastPatchUpdated(appCtx, WallpaperPrefs.getActivePatchVersion(appCtx))
            updateAllWidgets(appCtx)
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "SmartDock", "QUICK_MOOD_ERR", throwable = t)
        }
    }

    fun updateAllWidgets(context: Context) {
        try {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val haloIds = mgr.getAppWidgetIds(ComponentName(appCtx, HaloCapsuleDockProvider::class.java))
            if (haloIds.isNotEmpty()) updateHaloWidgets(appCtx, mgr, haloIds)
            val orbitIds = mgr.getAppWidgetIds(ComponentName(appCtx, OrbitRingPodProvider::class.java))
            if (orbitIds.isNotEmpty()) updateOrbitWidgets(appCtx, mgr, orbitIds)
            val deckIds = mgr.getAppWidgetIds(ComponentName(appCtx, CyberCommandDeckProvider::class.java))
            if (deckIds.isNotEmpty()) updateCyberDeckWidgets(appCtx, mgr, deckIds)
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "SmartDock", "UPDATE_ALL_ERR", throwable = t)
        }
    }

    fun updateHaloWidgets(context: Context, mgr: AppWidgetManager, widgetIds: IntArray) {
        try {
            val (batPct, charging) = readBatterySnapshot(context)
            val (accent, secondary) = resolveWidgetColors(context, batPct, charging)
            val opacity = WallpaperPrefs.getDockOpacity(context)
            val glassMode = resolveWidgetGlassModeEffective(context)
            val weatherBadge = formatCompactWeatherBadge(context)
            val favs = resolveFavoritePackages(context, 4)
            val bgBmp = SmartDockBitmapRenderer.renderHaloCapsuleBackground(
                accentArgb = accent,
                secondaryArgb = secondary,
                batteryPct = batPct,
                charging = charging,
                glassOpacity = opacity,
                glassMode = glassMode,
                weatherInfoLabel = weatherBadge
            )
            val slotIds = intArrayOf(R.id.dock_slot_0, R.id.dock_slot_1, R.id.dock_slot_2, R.id.dock_slot_3)

            for (id in widgetIds) {
                val rv = RemoteViews(context.packageName, R.layout.widget_halo_capsule)
                rv.setImageViewBitmap(R.id.widget_bg_canvas, bgBmp)
                rv.setTextViewText(R.id.halo_bat_pct, "$batPct%")
                rv.setTextViewText(R.id.halo_bat_tag, if (charging) "CHG" else "NIRA")
                rv.setTextColor(R.id.halo_bat_tag, accent)
                rv.setOnClickPendingIntent(R.id.dock_battery_hit, createOpenMainPendingIntent(context, 100 + id))
                bindAppSlots(context, rv, slotIds, favs, reqBase = 1000 + id * 10)
                mgr.updateAppWidget(id, rv)
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "SmartDock", "UPDATE_HALO_ERR", throwable = t)
        }
    }

    fun updateOrbitWidgets(context: Context, mgr: AppWidgetManager, widgetIds: IntArray) {
        try {
            val (batPct, charging) = readBatterySnapshot(context)
            val (accent, secondary) = resolveWidgetColors(context, batPct, charging)
            val opacity = WallpaperPrefs.getDockOpacity(context)
            val glassMode = resolveWidgetGlassModeEffective(context)
            val weatherSnap = WeatherStateStore.getCachedSnapshot(context)
            val statusChip = formatWidgetStatusChip(context, charging)
            val favs = resolveFavoritePackages(context, 4)
            val bgBmp = SmartDockBitmapRenderer.renderOrbitRingBackground(
                accentArgb = accent,
                secondaryArgb = secondary,
                batteryPct = batPct,
                charging = charging,
                glassOpacity = opacity,
                glassMode = glassMode,
                weatherCondition = weatherSnap.condition,
                statusChipLabel = statusChip
            )
            val slotIds = intArrayOf(R.id.orbit_slot_0, R.id.orbit_slot_1, R.id.orbit_slot_2, R.id.orbit_slot_3)
            val modeTag = when (WallpaperPrefs.getActiveThemeMode(context)) {
                WallpaperPrefs.THEME_LIVE_SHADER -> "SHADER"
                WallpaperPrefs.THEME_USER_VIDEO -> "VIDEO"
                else -> "2.5D"
            }

            for (id in widgetIds) {
                val rv = RemoteViews(context.packageName, R.layout.widget_orbit_ring)
                rv.setImageViewBitmap(R.id.widget_bg_canvas, bgBmp)
                rv.setTextViewText(R.id.orbit_bat_pct, "$batPct%")
                rv.setTextViewText(R.id.orbit_mood_label, modeTag)
                rv.setTextColor(R.id.orbit_mood_label, accent)
                rv.setOnClickPendingIntent(R.id.orbit_center_mood, createQuickMoodPendingIntent(context, 200 + id))
                bindAppSlots(context, rv, slotIds, favs, reqBase = 2000 + id * 10)
                mgr.updateAppWidget(id, rv)
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "SmartDock", "UPDATE_ORBIT_ERR", throwable = t)
        }
    }

    fun updateCyberDeckWidgets(context: Context, mgr: AppWidgetManager, widgetIds: IntArray) {
        try {
            val (batPct, charging) = readBatterySnapshot(context)
            val (accent, secondary) = resolveWidgetColors(context, batPct, charging)
            val opacity = WallpaperPrefs.getDockOpacity(context)
            val glassMode = resolveWidgetGlassModeEffective(context)
            val weatherSnap = WeatherStateStore.getCachedSnapshot(context)
            val city = GlobalCityRegistry.findByCode(weatherSnap.provinceCode)
            val tempStr = TemperatureUnitHelper.formatCompactTemp(context, weatherSnap.tempC)
            val weatherSummary = "${city.nameEn.take(9)} $tempStr PM${weatherSnap.pm25Ugm3.toInt()}"
            val favs = resolveFavoritePackages(context, 6)
            val showPwa = WallpaperPrefs.isDockPwaBridgeEnabled(context)
            val bgBmp = SmartDockBitmapRenderer.renderCyberDeckBackground(
                accentArgb = accent,
                secondaryArgb = secondary,
                batteryPct = batPct,
                charging = charging,
                glassOpacity = opacity,
                glassMode = glassMode,
                weatherSummaryLabel = weatherSummary
            )
            val slotIds = intArrayOf(
                R.id.deck_slot_0, R.id.deck_slot_1, R.id.deck_slot_2,
                R.id.deck_slot_3, R.id.deck_slot_4, R.id.deck_slot_5
            )
            val zone = BatteryAuraPalette.zoneLabel(batPct)

            for (id in widgetIds) {
                val rv = RemoteViews(context.packageName, R.layout.widget_cyber_deck)
                rv.setImageViewBitmap(R.id.widget_bg_canvas, bgBmp)
                rv.setTextViewText(R.id.deck_bat_label, if (charging) "⚡ $batPct% • CHARGING" else "$batPct% • $zone")
                rv.setTextColor(R.id.deck_bat_label, accent)
                rv.setOnClickPendingIntent(R.id.deck_clock_hit, createOpenMainPendingIntent(context, 300 + id))
                rv.setOnClickPendingIntent(R.id.deck_btn_mood, createQuickMoodPendingIntent(context, 400 + id))
                rv.setViewVisibility(R.id.deck_btn_nira_pwa, if (showPwa) View.VISIBLE else View.GONE)
                if (showPwa) {
                    rv.setOnClickPendingIntent(R.id.deck_btn_nira_pwa, createNiraPwaPendingIntent(context, 500 + id))
                }
                bindAppSlots(context, rv, slotIds, favs, reqBase = 3000 + id * 10)
                mgr.updateAppWidget(id, rv)
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "SmartDock", "UPDATE_DECK_ERR", throwable = t)
        }
    }

    private fun bindAppSlots(
        context: Context,
        rv: RemoteViews,
        slotIds: IntArray,
        packages: List<String>,
        reqBase: Int
    ) {
        val pm = context.packageManager
        for (i in slotIds.indices) {
            val viewId = slotIds[i]
            val pkg = packages.getOrNull(i)
            if (pkg.isNullOrBlank()) {
                rv.setViewVisibility(viewId, View.INVISIBLE)
                continue
            }
            val launchIntent = try {
                pm.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
            } catch (_: Throwable) {
                null
            }
            val drawable = try {
                pm.getApplicationIcon(pkg)
            } catch (_: Throwable) {
                null
            }
            rv.setViewVisibility(viewId, View.VISIBLE)
            rv.setImageViewBitmap(viewId, SmartDockBitmapRenderer.drawableToCompactBitmap(drawable, 72))
            val targetIntent = launchIntent ?: Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val pi = PendingIntent.getActivity(
                context,
                reqBase + i,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(viewId, pi)
        }
    }

    private fun createOpenMainPendingIntent(context: Context, reqCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createQuickMoodPendingIntent(context: Context, reqCode: Int): PendingIntent {
        val intent = Intent(context, SmartDockActionReceiver::class.java).apply {
            action = ACTION_QUICK_MOOD_SWITCH
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNiraPwaPendingIntent(context: Context, reqCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(NIRA_EXECUTIVE_AI_PWA_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun readBatterySnapshot(context: Context): Pair<Int, Boolean> {
        return try {
            val sticky = ContextCompat.registerReceiver(
                context.applicationContext,
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            var pct = 72
            var chg = false
            if (sticky != null) {
                val lvl = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val sc = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val st = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val pl = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                if (lvl >= 0) pct = ((lvl * 100f) / sc).toInt().coerceIn(0, 100)
                chg = st == BatteryManager.BATTERY_STATUS_CHARGING ||
                    st == BatteryManager.BATTERY_STATUS_FULL ||
                    pl != 0
            }
            pct to chg
        } catch (_: Throwable) {
            72 to false
        }
    }
}
// EOF_VERIFIED: SmartDockStateManager.kt
