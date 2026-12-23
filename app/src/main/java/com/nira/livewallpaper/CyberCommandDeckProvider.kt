package com.nira.livewallpaper

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

/**
 * Smart Dock Form 3: Cyber Command Deck (4x2 — NIRA Pass / Internal Testing Preview + 1-Tap NIRA PWA Bridge).
 */
class CyberCommandDeckProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SmartDockStateManager.updateCyberDeckWidgets(context, appWidgetManager, appWidgetIds)
        MusicControlBridge.bindCyberDeckMusicControls(context, appWidgetManager, appWidgetIds)
    }
}
// EOF_VERIFIED: CyberCommandDeckProvider.kt
