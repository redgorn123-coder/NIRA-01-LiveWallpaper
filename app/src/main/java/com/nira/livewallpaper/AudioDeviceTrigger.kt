package com.nira.livewallpaper

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Green-Zone Android Audio Device Visual Trigger (V3.3.0 -> V3.3.1 / VC 15).
 * - Uses ONLY AudioManager.registerAudioDeviceCallback() (Zero BLUETOOTH_CONNECT, Zero RECORD_AUDIO).
 * - Zero AudioFocus / Zero MediaSession interference (never interrupts user music/calls).
 * - Immediately unregisters when wallpaper is hidden (0% screen-off overhead).
 */
class AudioDeviceTrigger(
    private val context: Context,
    private val onVisualPulse: (label: String, connected: Boolean) -> Unit
) {
    companion object {
        private const val DEBOUNCE_MS = 1200L
    }

    private val audioManager: AudioManager? by lazy {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var registered = false
    private var lastTriggerUptimeMs = 0L

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (addedDevices == null) return
            val match = addedDevices.firstOrNull { info: AudioDeviceInfo -> isTargetPersonalAudioOutput(info) } ?: return
            dispatchDebounced(labelForDevice(match, connected = true), connected = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (removedDevices == null) return
            val match = removedDevices.firstOrNull { info: AudioDeviceInfo -> isTargetPersonalAudioOutput(info) } ?: return
            dispatchDebounced(labelForDevice(match, connected = false), connected = false)
        }
    }

    fun start(enabled: Boolean) {
        if (!enabled) {
            stop()
            return
        }
        if (registered) return
        try {
            audioManager?.registerAudioDeviceCallback(callback, mainHandler)
            registered = true
        } catch (_: Throwable) {
            registered = false
        }
    }

    fun stop() {
        if (!registered) return
        registered = false
        try {
            audioManager?.unregisterAudioDeviceCallback(callback)
        } catch (_: Throwable) {
        }
    }

    private fun dispatchDebounced(label: String, connected: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTriggerUptimeMs < DEBOUNCE_MS) return
        lastTriggerUptimeMs = now
        try {
            WallpaperPrefs.setLastAudioEvent(context, label)
            onVisualPulse(label, connected)
        } catch (_: Throwable) {
        }
    }

    private fun isTargetPersonalAudioOutput(info: AudioDeviceInfo): Boolean {
        if (!info.isSink) return false
        return when (info.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET -> true
            else -> false
        }
    }

    private fun labelForDevice(info: AudioDeviceInfo, connected: Boolean): String {
        val verb = if (connected) "AUDIO LINKED" else "AUDIO UNLINKED"
        val kind = when (info.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> "BT AUDIO"
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB AUDIO"
            else -> "HEADSET"
        }
        return "$kind • $verb"
    }
}
// EOF_VERIFIED: AudioDeviceTrigger.kt
