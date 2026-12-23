package com.nira.livewallpaper

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews

/**
 * Smart Dock 4x2 Music Control Bridge (V3.5.2 / VC 23).
 * - Uses standard Android AudioManager.dispatchMediaKeyEvent() ONLY (Prev / Play-Pause / Next).
 * - STRICT: Zero NotificationListenerService, zero new permissions in AndroidManifest.xml.
 * - Uses explicit ComponentName PendingIntents targeting non-exported SmartDockActionReceiver
 *   with PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE (Android 14-16 safe).
 * - Zero extra IPC Bitmaps: binds lightweight XML TextView glyphs via partiallyUpdateAppWidget()
 *   so Smart Dock bitmaps strictly remain < 650 KB.
 */
object MusicControlBridge {

    const val ACTION_MEDIA_PREV = "com.nira.livewallpaper.ACTION_DOCK_MEDIA_PREV"
    const val ACTION_MEDIA_PLAY_PAUSE = "com.nira.livewallpaper.ACTION_DOCK_MEDIA_PLAY_PAUSE"
    const val ACTION_MEDIA_NEXT = "com.nira.livewallpaper.ACTION_DOCK_MEDIA_NEXT"

    private const val REQ_CODE_BASE_PREV = 6100
    private const val REQ_CODE_BASE_PLAY = 6200
    private const val REQ_CODE_BASE_NEXT = 6300
    private const val DEBOUNCE_WINDOW_MS = 180L

    @Volatile
    private var lastDispatchUptimeMs: Long = 0L

    /**
     * Dispatches a paired ACTION_DOWN + ACTION_UP media key event through Android AudioManager.
     * Safe against rapid double-taps and defensive against OEM audio manager exceptions.
     */
    fun dispatchMediaKey(context: Context, keyCode: Int): Boolean {
        val nowUptime = SystemClock.uptimeMillis()
        if (nowUptime - lastDispatchUptimeMs < DEBOUNCE_WINDOW_MS) {
            return false
        }
        lastDispatchUptimeMs = nowUptime

        return try {
            val appCtx = context.applicationContext
            val audioMgr = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            val downEvent = KeyEvent(nowUptime, nowUptime, KeyEvent.ACTION_DOWN, keyCode, 0)
            val upEvent = KeyEvent(nowUptime, nowUptime + 12L, KeyEvent.ACTION_UP, keyCode, 0)
            audioMgr.dispatchMediaKeyEvent(downEvent)
            audioMgr.dispatchMediaKeyEvent(upEvent)
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "MusicControl",
                event = "MEDIA_KEY_DISPATCHED",
                detail = "keyCode=$keyCode"
            )
            true
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "MusicControl", "MEDIA_KEY_ERR", throwable = t)
            false
        }
    }

    /**
     * Handles an explicit broadcast action from SmartDockActionReceiver.
     * Returns true if the action belonged to MusicControlBridge.
     */
    fun handleBroadcastAction(context: Context, actionName: String?): Boolean {
        return when (actionName) {
            ACTION_MEDIA_PREV -> {
                dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                true
            }
            ACTION_MEDIA_PLAY_PAUSE -> {
                dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                true
            }
            ACTION_MEDIA_NEXT -> {
                dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                true
            }
            else -> false
        }
    }

    /**
     * Binds explicit PendingIntents for Prev / Play-Pause / Next onto active 4x2 Cyber Command Deck widgets
     * via AppWidgetManager.partiallyUpdateAppWidget() (0 extra Bitmaps, 0 edits to locked SmartDockStateManager).
     */
    fun bindCyberDeckMusicControls(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        try {
            val appCtx = context.applicationContext
            val enabled = WallpaperPrefs.isDockMusicControlsEnabled(appCtx)
            for (widgetId in appWidgetIds) {
                val partialRv = RemoteViews(appCtx.packageName, R.layout.widget_cyber_deck)
                val vis = if (enabled) View.VISIBLE else View.GONE
                partialRv.setViewVisibility(R.id.deck_music_bar, vis)
                if (enabled) {
                    partialRv.setOnClickPendingIntent(
                        R.id.deck_music_prev,
                        createExplicitMediaPendingIntent(appCtx, ACTION_MEDIA_PREV, REQ_CODE_BASE_PREV + widgetId)
                    )
                    partialRv.setOnClickPendingIntent(
                        R.id.deck_music_play_pause,
                        createExplicitMediaPendingIntent(appCtx, ACTION_MEDIA_PLAY_PAUSE, REQ_CODE_BASE_PLAY + widgetId)
                    )
                    partialRv.setOnClickPendingIntent(
                        R.id.deck_music_next,
                        createExplicitMediaPendingIntent(appCtx, ACTION_MEDIA_NEXT, REQ_CODE_BASE_NEXT + widgetId)
                    )
                }
                appWidgetManager.partiallyUpdateAppWidget(widgetId, partialRv)
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "MusicControl", "BIND_WIDGET_ERR", throwable = t)
        }
    }

    /**
     * Finds all placed 4x2 Cyber Command Deck widget IDs and re-attaches music PendingIntents cleanly.
     * 100% offline, non-blocking, and safe to invoke from BroadcastReceivers or Service callbacks.
     */
    fun bindAllCyberDeckMusicControls(context: Context) {
        try {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val deckIds = mgr.getAppWidgetIds(ComponentName(appCtx, CyberCommandDeckProvider::class.java))
            if (deckIds.isNotEmpty()) {
                bindCyberDeckMusicControls(appCtx, mgr, deckIds)
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(context, "MusicControl", "BIND_ALL_ERR", throwable = t)
        }
    }

    private fun createExplicitMediaPendingIntent(
        context: Context,
        mediaAction: String,
        reqCode: Int
    ): PendingIntent {
        val explicitIntent = Intent(context, SmartDockActionReceiver::class.java).apply {
            this.action = mediaAction
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            explicitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
// EOF_VERIFIED: MusicControlBridge.kt
