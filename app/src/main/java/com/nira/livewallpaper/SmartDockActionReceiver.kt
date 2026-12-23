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
        val act = intent?.action
        if (MusicControlBridge.handleBroadcastAction(ctx, act)) return
        when (act) {
            SmartDockStateManager.ACTION_QUICK_MOOD_SWITCH -> {
                SmartDockStateManager.cycleQuickMood(ctx)
                MusicControlBridge.bindAllCyberDeckMusicControls(ctx)
            }
            SmartDockStateManager.ACTION_SMART_DOCK_SYNC -> {
                SmartDockStateManager.updateAllWidgets(ctx)
                MusicControlBridge.bindAllCyberDeckMusicControls(ctx)
            }
        }
    }
}
// EOF_VERIFIED: SmartDockActionReceiver.kt
