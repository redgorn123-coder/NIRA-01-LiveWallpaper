package com.nira.livewallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Internal Non-Exported Receiver for Event-Driven Smart Dock Updates & Quick Mood Switching.
 */
class SmartDockActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        when (intent?.action) {
            SmartDockStateManager.ACTION_QUICK_MOOD_SWITCH -> SmartDockStateManager.cycleQuickMood(ctx)
            SmartDockStateManager.ACTION_SMART_DOCK_SYNC -> SmartDockStateManager.updateAllWidgets(ctx)
        }
    }
}
// EOF_VERIFIED: SmartDockActionReceiver.kt
