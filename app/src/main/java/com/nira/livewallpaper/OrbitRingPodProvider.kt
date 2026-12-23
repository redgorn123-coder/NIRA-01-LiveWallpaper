package com.nira.livewallpaper

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

/**
 * Smart Dock Form 2: Orbit Ring Pod (2x2 — NIRA Pass / Internal Testing Preview).
 */
class OrbitRingPodProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SmartDockStateManager.updateOrbitWidgets(context, appWidgetManager, appWidgetIds)
    }
}
// EOF_VERIFIED: OrbitRingPodProvider.kt
