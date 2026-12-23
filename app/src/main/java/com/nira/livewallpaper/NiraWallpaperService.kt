package com.nira.livewallpaper

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Native Android Live Wallpaper Service for NIRA 01 — V3.3.1 (VC 15 • Hybrid GL Rescue & Watchdog Edition).
 *
 * - Strictly 100% Offline (Zero-Network / Zero-Cloud-SDK / Zero-PII / Zero-GC render path).
 * - Zero-Uninstall Boot-Loop Rescue: runs SafeModeStateGuard.evaluateAndRescueIfNeeded() in Engine.onCreate().
 * - Device Blast-Radius Containment:
 *   * DirectVideoWallpaperRenderer shares Singleton MediaCodecLeaseGuard ("WallpaperService").
 *   * PowerManager.OnThermalStatusChangedListener (API 29+) downgrades Hybrid GL immediately on SEVERE+.
 *   * Offline Local BlackboxRecorder records engine errors/fallbacks to filesDir/nira_blackbox.jsonl (<= 64 KB).
 * - Preserves 100% V3.3.0 / V3.2.0 / V3.1.2: Material You onComputeColors(), AudioDeviceTrigger (0 BT perms),
 *   Smart Dock 5% battery bucket sync, Dual-Path Exclusive Engine Lifecycle, Piggyback Auto-Clean, Gyro ~30Hz,
 *   Unlock Greeting (3m cooldown), Short-Tap + COMMAND_TAP, 5s BatteryManager polling & RECEIVER_NOT_EXPORTED.
 */
class NiraWallpaperService : WallpaperService() {

    companion object {
        private const val CHARGING_POLL_INTERVAL_MS = 5000L
        private const val SHORT_TAP_MAX_MS = 280L
        private const val TAP_DEBOUNCE_MS = 120L
        private const val UNLOCK_GREETING_COOLDOWN_MS = 180_000L
    }

    private enum class ActiveEnginePath {
        NONE,
        DIRECT_VIDEO_FAST_PATH,
        GL_STAGE_OR_HYBRID
    }

    override fun onCreateEngine(): Engine = NiraStageEngine()

    inner class NiraStageEngine : Engine() {
        private var stageRenderer: ModularStageRenderer? = null
        private var directVideoRenderer: DirectVideoWallpaperRenderer? = null
        private var gyroController: GyroParallaxController? = null
        private var audioDeviceTrigger: AudioDeviceTrigger? = null
        private var thermalListenerRegistered = false
        private var thermalStatusListener: PowerManager.OnThermalStatusChangedListener? = null

        private var activePath: ActiveEnginePath = ActiveEnginePath.NONE
        private var lastMaterialYouNotifyMs: Long = 0L
        private var lastNotifiedPrimaryArgb: Int = 0
        private var currentSurfaceHolder: SurfaceHolder? = null
        private var surfW: Int = 1080
        private var surfH: Int = 2400
        private var videoFallbackTriggered: Boolean = false

        @Volatile private var engineAlive = false
        @Volatile private var pendingReloadOnVisible = false
        private var receiversRegistered = false
        private var engineVisible = false

        private val leaseReleasedListener: (String, String) -> Unit = { releasedOwner: String, _: String ->
            if (engineAlive && engineVisible && MediaCodecLeaseGuard.isPreviewOwnerTag(releasedOwner)) {
                mainHandler.post {
                    if (!engineAlive || !engineVisible) return@post
                    videoFallbackTriggered = false
                    MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = false)
                    if (activePath == ActiveEnginePath.DIRECT_VIDEO_FAST_PATH) {
                        val holder = currentSurfaceHolder
                        val videoFile = resolveDesiredVideoFile()
                        if (holder != null && videoFile != null) {
                            directVideoRenderer?.ensurePlaybackHeartbeat(holder, videoFile) { reason: String ->
                                mainHandler.post {
                                    WallpaperPrefs.setLastEngineDiag(applicationContext, "DirectFallback->$reason")
                                    videoFallbackTriggered = true
                                    reconcileEnginePath(forceRestart = true)
                                }
                            }
                        } else {
                            reconcileEnginePath(forceRestart = true)
                        }
                    } else {
                        reconcileEnginePath(forceRestart = false)
                        stageRenderer?.reacquireHybridVideoIfNeeded()
                    }
                }
            }
        }
        private var batteryPercent = 72
        private var batteryCharging = false

        private var touchSlopSq: Float = 576f
        private var touchDownX: Float = 0f
        private var touchDownY: Float = 0f
        private var touchDownMs: Long = 0L
        private var touchExceededSlop: Boolean = false
        private var lastTapDispatchMs: Long = 0L
        private var lastUnlockGreetingMs: Long = 0L

        private val mainHandler = Handler(Looper.getMainLooper())
        private val batteryManager: BatteryManager? by lazy {
            applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        }
        private val powerManager: PowerManager? by lazy {
            applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        }

        private val chargingPollRunnable = object : Runnable {
            override fun run() {
                if (!engineVisible || !batteryCharging) return
                pollBatteryPropertyCapacity()
                mainHandler.postDelayed(this, CHARGING_POLL_INTERVAL_MS)
            }
        }

        private val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (engineAlive && intent != null) applyBatteryIntent(intent)
            }
        }

        private val userPresentReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_USER_PRESENT) return
                // V3.4.0 Dual-Scene 1-Frame EGL Hot-Swap: Lock Scene -> Home Scene immediately on unlock!
                if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                    stageRenderer?.setKeyguardLockedLive(false)
                }
                if (!WallpaperPrefs.isUnlockGreetingEnabled(applicationContext)) return
                val now = SystemClock.uptimeMillis()
                if (lastUnlockGreetingMs != 0L && (now - lastUnlockGreetingMs) < UNLOCK_GREETING_COOLDOWN_MS) {
                    return
                }
                lastUnlockGreetingMs = now
                if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                    stageRenderer?.triggerUnlockGreetingNow()
                }
            }
        }

        private val patchAppliedReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == PatchManager.ACTION_PATCH_APPLIED) {
                    videoFallbackTriggered = false
                    maybeNotifyMaterialYouColors(force = true)
                    SmartDockStateManager.updateAllWidgets(applicationContext)
                    // Foreground Isolation: never collide with MainActivity Preview while wallpaper is hidden!
                    if (engineVisible && !MediaCodecLeaseGuard.isMainActivityForeground()) {
                        reconcileEnginePath(forceRestart = false)
                    } else {
                        pendingReloadOnVisible = true
                    }
                }
            }
        }

        private val simBatteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null) return
                val pct = intent.getIntExtra("pct", -1)
                val chg = intent.getBooleanExtra("charging", false)
                if (pct == -1) {
                    readInitialStickyBattery()
                    pollBatteryPropertyCapacity()
                } else if (pct in 0..100) {
                    batteryPercent = pct
                    batteryCharging = chg
                    stageRenderer?.updateBatteryState(pct, chg)
                    syncDirectVideoPowerGuard()
                    maybeNotifyMaterialYouColors(force = false)
                    SmartDockStateManager.notifyBatteryEventIfThresholdCrossed(applicationContext, pct, chg, force = true)
                    try { MusicControlBridge.bindAllCyberDeckMusicControls(applicationContext) } catch (_: Throwable) {}
                }
            }
        }

        private val testGreetingReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == WallpaperPrefs.ACTION_TEST_UNLOCK_GREETING) {
                    if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                        stageRenderer?.triggerUnlockGreetingNow()
                    }
                }
            }
        }

        private val timeTickReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (!engineAlive) return
                // Zero Screen-Off Wakeup: only refresh Depth Clock & Smart Dock when screen is visible!
                if (engineVisible && activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                    stageRenderer?.notifyTimeMinuteTick()
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            WallpaperPrefs.migrateV311DefaultsIfNeeded(applicationContext)
            // V3.5.3 Process-Scoped Cold-Boot Rescue Gate (Tier C only; Tier A & B untouched; skips warm in-process Engine/Picker creation)
            ProcessBootRescueGate.evaluateColdBootOnly(
                context = applicationContext,
                entryPoint = "WallpaperService",
                isPreviewEngine = isPreview
            )

            val slop = ViewConfiguration.get(applicationContext).scaledTouchSlop.toFloat().coerceAtLeast(8f)
            touchSlopSq = slop * slop
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(true)

            val gyro = GyroParallaxController(applicationContext)
            gyroController = gyro

            val maxHz = LtpoFrameRateController.detectMaxSupportedRefreshRateHz(applicationContext)
            val detectedRole = DualSceneController.detectEngineRole(this)
            stageRenderer = ModularStageRenderer(applicationContext, isPreviewMode = isPreview).apply {
                attachGyroController(gyro)
                setDisplayMaxRefreshRate(maxHz)
                setEngineRoleHint(detectedRole)
            }
            directVideoRenderer = DirectVideoWallpaperRenderer(
                context = applicationContext,
                ownerTag = "WallpaperService"
            ).apply {
                setDisplayMaxRefreshRate(maxHz)
            }
            audioDeviceTrigger = AudioDeviceTrigger(applicationContext) { label: String, connected: Boolean ->
                if (engineVisible && activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                    stageRenderer?.triggerAudioDevicePulse(label, connected)
                }
            }

            engineAlive = true
            MediaCodecLeaseGuard.registerOnLeaseReleasedListener(leaseReleasedListener)
            registerThermalListenerSafe()
            registerOfflineReceiversSafe()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            currentSurfaceHolder = holder
            val frame = holder.surfaceFrame
            surfW = if (frame.width() > 0) frame.width() else resources.displayMetrics.widthPixels
            surfH = if (frame.height() > 0) frame.height() else resources.displayMetrics.heightPixels
            videoFallbackTriggered = false
            readInitialStickyBattery()
            pollBatteryPropertyCapacity()
            reconcileEnginePath(forceRestart = true)
            updateChargingPollerState()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            currentSurfaceHolder = holder
            surfW = width.coerceAtLeast(1)
            surfH = height.coerceAtLeast(1)
            val maxHz = LtpoFrameRateController.detectMaxSupportedRefreshRateHz(applicationContext)
            stageRenderer?.setDisplayMaxRefreshRate(maxHz)
            directVideoRenderer?.setDisplayMaxRefreshRate(maxHz)
            if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                stageRenderer?.onSurfaceChanged(surfW, surfH)
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            engineVisible = visible
            if (visible) {
                val maxHz = LtpoFrameRateController.detectMaxSupportedRefreshRateHz(applicationContext)
                stageRenderer?.setDisplayMaxRefreshRate(maxHz)
                directVideoRenderer?.setDisplayMaxRefreshRate(maxHz)
                val lockedNow = DualSceneController.isDeviceLockedNow(applicationContext)
                stageRenderer?.setKeyguardLockedLive(lockedNow)
                MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = false)
                readInitialStickyBattery()
                pollBatteryPropertyCapacity()
                pendingReloadOnVisible = false
                reconcileEnginePath(forceRestart = false)
                audioDeviceTrigger?.start(WallpaperPrefs.isAudioTriggerEnabled(applicationContext))
                maybeNotifyMaterialYouColors(force = false)
                if (activePath == ActiveEnginePath.DIRECT_VIDEO_FAST_PATH) {
                    gyroController?.stop()
                    directVideoRenderer?.setVisible(true)
                    directVideoRenderer?.ensurePlaybackHeartbeat(currentSurfaceHolder, resolveDesiredVideoFile()) { reason: String ->
                        mainHandler.post {
                            WallpaperPrefs.setLastEngineDiag(applicationContext, "DirectFallback->$reason")
                            videoFallbackTriggered = true
                            reconcileEnginePath(forceRestart = true)
                        }
                    }
                } else {
                    gyroController?.start(WallpaperPrefs.isGyroParallaxEnabled(applicationContext))
                    stageRenderer?.setVisible(true)
                    stageRenderer?.reacquireHybridVideoIfNeeded()
                }
            } else {
                // Strict Zero-CPU / Zero-FPS / Zero-Sensor / Zero-AudioCallback cutoff on screen off + Piggyback Auto-Clean!
                audioDeviceTrigger?.stop()
                gyroController?.stop()
                directVideoRenderer?.setVisible(false)
                stageRenderer?.setVisible(false)
                SmartCacheCleaner.runPiggybackCleanupIfDue(applicationContext, forceNow = false)
            }
            updateChargingPollerState()
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int
        ) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset)
            if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                stageRenderer?.onWallpaperOffset(xOffset)
            }
        }

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (event == null || !engineVisible || activePath != ActiveEnginePath.GL_STAGE_OR_HYBRID) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownX = event.x
                    touchDownY = event.y
                    touchDownMs = SystemClock.uptimeMillis()
                    touchExceededSlop = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!touchExceededSlop) {
                        val dx = event.x - touchDownX
                        val dy = event.y - touchDownY
                        if (dx * dx + dy * dy > touchSlopSq) touchExceededSlop = true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = SystemClock.uptimeMillis() - touchDownMs
                    if (!touchExceededSlop && elapsed in 0L until SHORT_TAP_MAX_MS) {
                        dispatchDebouncedTap(event.x.toInt(), event.y.toInt())
                    }
                }
                MotionEvent.ACTION_CANCEL -> touchExceededSlop = true
            }
        }

        override fun onCommand(
            action: String?,
            x: Int,
            y: Int,
            z: Int,
            extras: Bundle?,
            resultRequested: Boolean
        ): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP && activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                dispatchDebouncedTap(x, y)
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        private fun dispatchDebouncedTap(xPx: Int, yPx: Int) {
            val nowMs = SystemClock.uptimeMillis()
            if (nowMs - lastTapDispatchMs < TAP_DEBOUNCE_MS) return
            lastTapDispatchMs = nowMs
            stageRenderer?.onTap(xPx, yPx)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            engineVisible = false
            currentSurfaceHolder = null
            stopChargingPoller()
            audioDeviceTrigger?.stop()
            gyroController?.stop()
            directVideoRenderer?.stopSynchronously()
            stageRenderer?.stop()
            activePath = ActiveEnginePath.NONE
        }

        override fun onDestroy() {
            engineAlive = false
            engineVisible = false
            MediaCodecLeaseGuard.unregisterOnLeaseReleasedListener(leaseReleasedListener)
            currentSurfaceHolder = null
            stopChargingPoller()
            mainHandler.removeCallbacksAndMessages(null)
            unregisterThermalListenerSafe()
            audioDeviceTrigger?.stop()
            audioDeviceTrigger = null
            gyroController?.stop()
            gyroController = null
            unregisterOfflineReceiversSafe()
            directVideoRenderer?.stopSynchronously()
            directVideoRenderer = null
            stageRenderer?.stop()
            stageRenderer = null
            activePath = ActiveEnginePath.NONE
            super.onDestroy()
        }

        private fun resolveDesiredVideoFile(): File? {
            if (videoFallbackTriggered || MediaCodecLeaseGuard.isCircuitTripped()) return null
            if (WallpaperPrefs.getActiveThemeMode(applicationContext) != WallpaperPrefs.THEME_USER_VIDEO) return null
            val rel = WallpaperPrefs.getLocalVideoPath(applicationContext)
            if (rel.isEmpty()) return null
            return PatchAssetResolver.resolveLocalFile(applicationContext, rel)
        }

        private fun shouldUseDirectFastPath(): Boolean {
            val videoFile = resolveDesiredVideoFile() ?: return false
            if (!videoFile.isFile || videoFile.length() <= 0L) return false
            val showChar = WallpaperPrefs.isShowCharacterEnabled(applicationContext)
            val showHud = WallpaperPrefs.isVideoHudOverlayEnabled(applicationContext)
            return !showChar && !showHud
        }

        private fun reconcileEnginePath(forceRestart: Boolean) {
            val holder = currentSurfaceHolder ?: return
            val wantDirect = shouldUseDirectFastPath()
            val desiredPath = if (wantDirect) {
                ActiveEnginePath.DIRECT_VIDEO_FAST_PATH
            } else {
                ActiveEnginePath.GL_STAGE_OR_HYBRID
            }

            if (!forceRestart && desiredPath == activePath) {
                if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                    stageRenderer?.setForceFallbackMode(videoFallbackTriggered)
                    stageRenderer?.requestPatchHotReload()
                    if (engineVisible) {
                        gyroController?.start(WallpaperPrefs.isGyroParallaxEnabled(applicationContext))
                    }
                } else if (activePath == ActiveEnginePath.DIRECT_VIDEO_FAST_PATH) {
                    syncDirectVideoPowerGuard()
                }
                return
            }

            // Step 1: Strictly tear down outgoing engine synchronously
            if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                gyroController?.stop()
                stageRenderer?.stop()
            } else if (activePath == ActiveEnginePath.DIRECT_VIDEO_FAST_PATH) {
                directVideoRenderer?.stopSynchronously()
            }
            activePath = ActiveEnginePath.NONE

            // Step 2: Start incoming engine cleanly on the detached SurfaceHolder
            if (desiredPath == ActiveEnginePath.DIRECT_VIDEO_FAST_PATH) {
                val videoFile = resolveDesiredVideoFile()
                if (videoFile != null) {
                    activePath = ActiveEnginePath.DIRECT_VIDEO_FAST_PATH
                    gyroController?.stop()
                    syncDirectVideoPowerGuard()
                    directVideoRenderer?.setVisible(engineVisible)
                    directVideoRenderer?.start(holder, videoFile) { reason: String ->
                        mainHandler.post {
                            WallpaperPrefs.setLastEngineDiag(applicationContext, "DirectFallback->$reason")
                            videoFallbackTriggered = true
                            reconcileEnginePath(forceRestart = true)
                        }
                    }
                    WallpaperPrefs.setLastEngineDiag(applicationContext, "DirectFastPath (HW Video • 0% GL)")
                    return
                }
            }

            activePath = ActiveEnginePath.GL_STAGE_OR_HYBRID
            val charId = WallpaperPrefs.getSelectedCharacterId(applicationContext)
            stageRenderer?.setForceFallbackMode(videoFallbackTriggered)
            stageRenderer?.updateBatteryState(batteryPercent, batteryCharging)
            stageRenderer?.start(holder, surfW, surfH, charId)
            stageRenderer?.setVisible(engineVisible)
            if (engineVisible) {
                gyroController?.start(WallpaperPrefs.isGyroParallaxEnabled(applicationContext))
            }
        }

        private fun registerThermalListenerSafe() {
            if (thermalListenerRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
            val pm = powerManager ?: return
            try {
                val listener = PowerManager.OnThermalStatusChangedListener { status: Int ->
                    val severe = status >= PowerManager.THERMAL_STATUS_SEVERE
                    MediaCodecLeaseGuard.setThermalSevereDowngrade(applicationContext, severe)
                    if (severe) {
                        stageRenderer?.downgradeHybridToSafeStageNow("ThermalSevere")
                    }
                    syncDirectVideoPowerGuard()
                }
                pm.addThermalStatusListener(listener)
                thermalStatusListener = listener
                thermalListenerRegistered = true
            } catch (_: Throwable) {
            }
        }

        private fun unregisterThermalListenerSafe() {
            if (!thermalListenerRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
            thermalListenerRegistered = false
            val listener = thermalStatusListener
            thermalStatusListener = null
            if (listener != null) {
                try {
                    powerManager?.removeThermalStatusListener(listener)
                } catch (_: Throwable) {
                }
            }
        }

        private fun syncDirectVideoPowerGuard() {
            val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    (powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_MODERATE
                } catch (_: Throwable) {
                    false
                }
            } else {
                false
            }
            val lowBat = batteryPercent < 20 && !batteryCharging
            directVideoRenderer?.updatePowerGuardState(thermal, lowBat)
        }

        private fun updateChargingPollerState() {
            mainHandler.removeCallbacks(chargingPollRunnable)
            if (engineVisible && batteryCharging) {
                mainHandler.postDelayed(chargingPollRunnable, CHARGING_POLL_INTERVAL_MS)
            }
        }

        private fun stopChargingPoller() {
            mainHandler.removeCallbacks(chargingPollRunnable)
        }

        private fun pollBatteryPropertyCapacity() {
            try {
                val bm = batteryManager ?: return
                val cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                if (cap in 0..100 && cap != batteryPercent) {
                    batteryPercent = cap
                    stageRenderer?.updateBatteryState(batteryPercent, batteryCharging)
                    syncDirectVideoPowerGuard()
                }
            } catch (_: Exception) {
            }
        }

        private fun registerOfflineReceiversSafe() {
            if (receiversRegistered) return
            receiversRegistered = true
            val flags = ContextCompat.RECEIVER_NOT_EXPORTED
            val batFilter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            val sticky = ContextCompat.registerReceiver(applicationContext, batteryReceiver, batFilter, flags)
            ContextCompat.registerReceiver(applicationContext, userPresentReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), flags)
            ContextCompat.registerReceiver(applicationContext, patchAppliedReceiver, IntentFilter(PatchManager.ACTION_PATCH_APPLIED), flags)
            ContextCompat.registerReceiver(applicationContext, simBatteryReceiver, IntentFilter(WallpaperPrefs.ACTION_SIMULATE_BATTERY), flags)
            ContextCompat.registerReceiver(applicationContext, testGreetingReceiver, IntentFilter(WallpaperPrefs.ACTION_TEST_UNLOCK_GREETING), flags)
            val timeFilter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(applicationContext, timeTickReceiver, timeFilter, flags)
            if (sticky != null) applyBatteryIntent(sticky)
        }

        private fun unregisterOfflineReceiversSafe() {
            if (!receiversRegistered) return
            receiversRegistered = false
            try { applicationContext.unregisterReceiver(batteryReceiver) } catch (_: Exception) { }
            try { applicationContext.unregisterReceiver(userPresentReceiver) } catch (_: Exception) { }
            try { applicationContext.unregisterReceiver(patchAppliedReceiver) } catch (_: Exception) { }
            try { applicationContext.unregisterReceiver(simBatteryReceiver) } catch (_: Exception) { }
            try { applicationContext.unregisterReceiver(testGreetingReceiver) } catch (_: Exception) { }
            try { applicationContext.unregisterReceiver(timeTickReceiver) } catch (_: Exception) { }
        }

        private fun readInitialStickyBattery() {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val sticky = ContextCompat.registerReceiver(applicationContext, null, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            if (sticky != null) applyBatteryIntent(sticky)
        }

        private fun applyBatteryIntent(intent: Intent) {
            if (!engineAlive) return
            val action = intent.action
            if (action == Intent.ACTION_POWER_CONNECTED || action == Intent.ACTION_POWER_DISCONNECTED) {
                readInitialStickyBattery()
                pollBatteryPropertyCapacity()
                return
            }
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            var pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else batteryPercent
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                plugged != 0
            try {
                val bmCap = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                if (bmCap in 0..100) pct = bmCap
            } catch (_: Exception) {
            }
            batteryPercent = pct
            batteryCharging = isCharging
            stageRenderer?.updateBatteryState(batteryPercent, batteryCharging)
            syncDirectVideoPowerGuard()
            updateChargingPollerState()
            maybeNotifyMaterialYouColors(force = false)
            SmartDockStateManager.notifyBatteryEventIfThresholdCrossed(applicationContext, batteryPercent, batteryCharging, force = false)
            try { MusicControlBridge.bindAllCyberDeckMusicControls(applicationContext) } catch (_: Throwable) {}
        }

        /** Material You System Color Integration (API 27+ + HINT_SUPPORTS_DARK_THEME on API 31+). */
        override fun onComputeColors(): WallpaperColors? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
            val (primaryArgb, secondaryArgb) = SmartDockStateManager.resolveEffectiveColors(
                applicationContext,
                batteryPercent,
                batteryCharging
            )
            val tertiaryArgb = 0xFF060D1A.toInt()
            val primaryColor = Color.valueOf(primaryArgb)
            val secondaryColor = Color.valueOf(secondaryArgb)
            val tertiaryColor = Color.valueOf(tertiaryArgb)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                WallpaperColors(
                    primaryColor,
                    secondaryColor,
                    tertiaryColor,
                    WallpaperColors.HINT_SUPPORTS_DARK_THEME
                )
            } else {
                WallpaperColors(primaryColor, secondaryColor, tertiaryColor)
            }
        }

        private fun maybeNotifyMaterialYouColors(force: Boolean) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return
            val now = SystemClock.uptimeMillis()
            val (primaryArgb, _) = SmartDockStateManager.resolveEffectiveColors(
                applicationContext,
                batteryPercent,
                batteryCharging
            )
            if (!force && primaryArgb == lastNotifiedPrimaryArgb) return
            if (!force && (now - lastMaterialYouNotifyMs) < 2000L) return
            lastNotifiedPrimaryArgb = primaryArgb
            lastMaterialYouNotifyMs = now
            try {
                notifyColorsChanged()
            } catch (_: Throwable) {
            }
        }
    }
}
// EOF_VERIFIED: NiraWallpaperService.kt
