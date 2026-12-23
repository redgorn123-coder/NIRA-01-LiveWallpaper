package com.nira.livewallpaper

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

/**
 * Smart Dock Form 1: Halo Capsule Dock (4x1 — Free Core).
 */
class HaloCapsuleDockProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SmartDockStateManager.updateHaloWidgets(context, appWidgetManager, appWidgetIds)
    }
}
// EOF_VERIFIED: HaloCapsuleDockProvider.kt
