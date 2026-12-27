package com.nira.livewallpaper

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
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
        private const val POST_UNLOCK_KEYGUARD_RECHECK_MS = 350L
    }

    private enum class ActiveEnginePath {
        NONE,
        DIRECT_VIDEO_FAST_PATH,
        GL_STAGE_OR_HYBRID
    }

    override fun onCreateEngine(): Engine = NiraStageEngine()

    inner class NiraStageEngine : Engine() {
        private var stageRenderer: ModularStageRenderer? = null
        private var gyroController: GyroParallaxController? = null
        private var audioDeviceTrigger: AudioDeviceTrigger? = null
        private var thermalListenerRegistered = false
        private var thermalStatusListener: PowerManager.OnThermalStatusChangedListener? = null

        private var activePath: ActiveEnginePath = ActiveEnginePath.NONE
        private var engineLeaseTag: String = "HybridGLService"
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
        private var lastKnownKeyguardLocked = false

        private val postUnlockKeyguardRecheckRunnable = Runnable {
            if (!engineAlive || !engineVisible) return@Runnable
            val lockedStill = DualSceneController.isDeviceLockedNow(applicationContext)
            lastKnownKeyguardLocked = lockedStill
            stageRenderer?.setKeyguardLockedLive(lockedStill)
        }

        private val leaseReclaimRunnable = Runnable {
            if (!engineAlive || !engineVisible) return@Runnable
            // Live Home Engine reclaims MediaCodec immediately once MainActivity Preview or Picker releases!
            if (!isPreview && MediaCodecLeaseGuard.isMainActivityForeground()) {
                return@Runnable
            }
            videoFallbackTriggered = false
            MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = false)
            if (activePath != ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                reconcileEnginePath(forceRestart = false)
            } else {
                stageRenderer?.setForceFallbackMode(false)
                stageRenderer?.reacquireHybridVideoIfNeeded()
            }
        }

        private val leaseReleasedListener: (String, String) -> Unit = { releasedOwner: String, _: String ->
            val isRelevantRelease = (releasedOwner != engineLeaseTag) && (
                MediaCodecLeaseGuard.isPreviewOwnerTag(releasedOwner) ||
                    releasedOwner == "PickerGL" ||
                    releasedOwner == "PickerDirect" ||
                    releasedOwner == "WallpaperService"
                )
            if (engineAlive && engineVisible && isRelevantRelease) {
                mainHandler.removeCallbacks(leaseReclaimRunnable)
                mainHandler.post(leaseReclaimRunnable)
            }
        }
        private var batteryPercent = 72
        private var batteryCharging = false

        private var touchSlopSq: Float = 576f
        private var touchDownX: Float = 0f
        private var touchDownY: Float = 0f
        private var touchDownMs: Long = 0L
        private var touchExceededSlop: Boolean = false
        private var companionTouchClaimed: Boolean = false
        private var companionDragging: Boolean = false
        private var companionLastMoveX: Float = 0f
        private var companionLastMoveY: Float = 0f
        private var companionLastMoveMs: Long = 0L
        private var companionVelX: Float = 0f
        private var companionVelY: Float = 0f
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
                mainHandler.removeCallbacks(postUnlockKeyguardRecheckRunnable)
                lastKnownKeyguardLocked = false
                if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                    stageRenderer?.setKeyguardLockedLive(false)
                    // Queue 9B-1 Trigger-Only Living Video: play 1 smooth cycle on unlock
                    if (WallpaperPrefs.isTriggerOnlyVideoEnabled(applicationContext)) {
                        stageRenderer?.triggerLivingVideoCycle("UNLOCK")
                    }
                }
                if (!WallpaperPrefs.isUnlockGreetingEnabled(applicationContext)) return
                val now = SystemClock.uptimeMillis()
                if (lastUnlockGreetingMs != 0L && (now - lastUnlockGreetingMs) < UNLOCK_GREETING_COOLDOWN_MS) {
                    return
                }
                lastUnlockGreetingMs = now
                if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID && !isVideoFastPassthroughDesired()) {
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
                    if (engineVisible && (!MediaCodecLeaseGuard.isMainActivityForeground() || isPreview)) {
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
                    maybeNotifyMaterialYouColors(force = false)
                    SmartDockStateManager.notifyBatteryEventIfThresholdCrossed(applicationContext, pct, chg, force = true)
                    try { MusicControlBridge.bindAllCyberDeckMusicControls(applicationContext) } catch (_: Throwable) {}
                }
            }
        }

        private val testGreetingReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == WallpaperPrefs.ACTION_TEST_UNLOCK_GREETING) {
                    if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID && !isVideoFastPassthroughDesired()) {
                        stageRenderer?.triggerUnlockGreetingNow()
                    }
                }
            }
        }

        private val timeTickReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (!engineAlive) return
                // Zero Screen-Off Wakeup: only refresh Depth Clock & Smart Dock when screen is visible!
                if (engineVisible && activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID && !isVideoFastPassthroughDesired()) {
                    stageRenderer?.notifyTimeMinuteTick()
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            try {
                surfaceHolder?.setFormat(PixelFormat.OPAQUE)
            } catch (_: Throwable) {
            }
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
            // Distinct lease owner tags prevent Picker teardown from ever killing Home's active player!
            engineLeaseTag = if (isPreview) "PickerGL" else "HybridGLService"
            stageRenderer = ModularStageRenderer(
                context = applicationContext,
                isPreviewMode = isPreview,
                leaseOwnerTagOverride = engineLeaseTag
            ).apply {
                attachGyroController(gyro)
                setDisplayMaxRefreshRate(maxHz)
                setEngineRoleHint(detectedRole)
            }
            audioDeviceTrigger = AudioDeviceTrigger(applicationContext) { label: String, connected: Boolean ->
                if (engineVisible && activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID && !isVideoFastPassthroughDesired()) {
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
            try {
                holder.setFormat(PixelFormat.OPAQUE)
            } catch (_: Throwable) {
            }
            currentSurfaceHolder = holder
            val frame = holder.surfaceFrame
            surfW = if (frame.width() > 0) frame.width() else resources.displayMetrics.widthPixels
            surfH = if (frame.height() > 0) frame.height() else resources.displayMetrics.heightPixels
            videoFallbackTriggered = false
            val lockedNow = DualSceneController.isDeviceLockedNow(applicationContext)
            lastKnownKeyguardLocked = lockedNow
            stageRenderer?.setKeyguardLockedLive(lockedNow)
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
            if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                stageRenderer?.onSurfaceChanged(surfW, surfH)
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            engineVisible = visible
            if (visible) {
                mainHandler.removeCallbacks(leaseReclaimRunnable)
                mainHandler.removeCallbacks(postUnlockKeyguardRecheckRunnable)
                UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.ENGINE_VISIBLE)
                val maxHz = LtpoFrameRateController.detectMaxSupportedRefreshRateHz(applicationContext)
                stageRenderer?.setDisplayMaxRefreshRate(maxHz)
                val lockedNow = DualSceneController.isDeviceLockedNow(applicationContext)
                lastKnownKeyguardLocked = lockedNow
                stageRenderer?.setKeyguardLockedLive(lockedNow)
                if (!isPreview && lockedNow) {
                    mainHandler.postDelayed(postUnlockKeyguardRecheckRunnable, POST_UNLOCK_KEYGUARD_RECHECK_MS)
                }
                MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = false)
                readInitialStickyBattery()
                pollBatteryPropertyCapacity()
                val needPatchReload = pendingReloadOnVisible
                pendingReloadOnVisible = false
                if (activePath != ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                    reconcileEnginePath(forceRestart = false)
                } else {
                    stageRenderer?.setForceFallbackMode(videoFallbackTriggered)
                    if (needPatchReload) {
                        stageRenderer?.requestPatchHotReload()
                    }
                }
                val isFastVideo = isVideoFastPassthroughDesired()
                if (isFastVideo) {
                    audioDeviceTrigger?.stop()
                    gyroController?.stop()
                } else {
                    audioDeviceTrigger?.start(WallpaperPrefs.isAudioTriggerEnabled(applicationContext))
                    val wantGyro = WallpaperPrefs.isGyroParallaxEnabled(applicationContext) &&
                        (gyroController?.isReduceMotionActiveNow() != true)
                    gyroController?.start(wantGyro)
                }
                maybeNotifyMaterialYouColors(force = false)
                stageRenderer?.setVisible(true)
            } else {
                // Strict Zero-CPU / Zero-FPS / Zero-Sensor / Zero-AudioCallback cutoff on screen off + Piggyback Auto-Clean!
                mainHandler.removeCallbacks(leaseReclaimRunnable)
                mainHandler.removeCallbacks(postUnlockKeyguardRecheckRunnable)
                UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.ENGINE_HIDDEN)
                audioDeviceTrigger?.stop()
                gyroController?.stop()
                stageRenderer?.setVisible(false)
                // Picker preview immediately yields its MediaCodec lease on hide so Home resumes seamlessly!
                if (isPreview) {
                    stageRenderer?.releaseHybridVideoForPause()
                }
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
            if (!isPreview && lastKnownKeyguardLocked && !DualSceneController.isDeviceLockedNow(applicationContext)) {
                lastKnownKeyguardLocked = false
                mainHandler.removeCallbacks(postUnlockKeyguardRecheckRunnable)
                stageRenderer?.setKeyguardLockedLive(false)
            }
            if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID && !isVideoFastPassthroughDesired()) {
                stageRenderer?.onWallpaperOffset(xOffset)
            }
        }

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (event == null || !engineVisible || activePath != ActiveEnginePath.GL_STAGE_OR_HYBRID) return
            if (event.actionMasked == MotionEvent.ACTION_DOWN &&
                !isPreview &&
                lastKnownKeyguardLocked &&
                !DualSceneController.isDeviceLockedNow(applicationContext)
            ) {
                lastKnownKeyguardLocked = false
                mainHandler.removeCallbacks(postUnlockKeyguardRecheckRunnable)
                stageRenderer?.setKeyguardLockedLive(false)
            }
            if (isVideoFastPassthroughDesired()) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val nowMs = SystemClock.uptimeMillis()
                    touchDownX = event.x
                    touchDownY = event.y
                    touchDownMs = nowMs
                    touchExceededSlop = false
                    companionTouchClaimed = stageRenderer?.isCompanionHit(event.x, event.y) == true
                    companionDragging = false
                    companionLastMoveX = event.x
                    companionLastMoveY = event.y
                    companionLastMoveMs = nowMs
                    companionVelX = 0f
                    companionVelY = 0f
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - touchDownX
                    val dy = event.y - touchDownY
                    if (!touchExceededSlop && (dx * dx + dy * dy > touchSlopSq)) {
                        touchExceededSlop = true
                    }
                    if (!companionTouchClaimed) return
                    val nowMs = SystemClock.uptimeMillis()
                    val dtSec = ((nowMs - companionLastMoveMs).coerceAtLeast(1L)) / 1000f
                    val stepVx = ((event.x - companionLastMoveX) / dtSec).coerceIn(-1200f, 1200f)
                    val stepVy = ((event.y - companionLastMoveY) / dtSec).coerceIn(-1200f, 1200f)
                    companionVelX = companionVelX * 0.5f + stepVx * 0.5f
                    companionVelY = companionVelY * 0.5f + stepVy * 0.5f
                    companionLastMoveX = event.x
                    companionLastMoveY = event.y
                    companionLastMoveMs = nowMs
                    if (touchExceededSlop) {
                        if (!companionDragging) {
                            companionDragging = true
                            stageRenderer?.onCompanionDragStart(event.x, event.y)
                        } else {
                            stageRenderer?.onCompanionDragMove(event.x, event.y)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = SystemClock.uptimeMillis() - touchDownMs
                    if (companionTouchClaimed) {
                        if (companionDragging) {
                            stageRenderer?.onCompanionDragRelease(companionVelX, companionVelY)
                        } else if (!touchExceededSlop && elapsed in 0L until SHORT_TAP_MAX_MS) {
                            stageRenderer?.onCompanionTap(event.x, event.y)
                        }
                        companionTouchClaimed = false
                        companionDragging = false
                        return
                    }
                    if (!touchExceededSlop && elapsed in 0L until SHORT_TAP_MAX_MS) {
                        dispatchDebouncedTap(event.x.toInt(), event.y.toInt())
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    touchExceededSlop = true
                    if (companionTouchClaimed && companionDragging) {
                        stageRenderer?.onCompanionDragCancel()
                    }
                    companionTouchClaimed = false
                    companionDragging = false
                }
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
            if (action == WallpaperManager.COMMAND_TAP &&
                activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID &&
                !isVideoFastPassthroughDesired()
            ) {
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
            mainHandler.removeCallbacks(postUnlockKeyguardRecheckRunnable)
            currentSurfaceHolder = null
            stopChargingPoller()
            audioDeviceTrigger?.stop()
            gyroController?.stop()
            stageRenderer?.stop()
            activePath = ActiveEnginePath.NONE
        }

        override fun onDestroy() {
            engineAlive = false
            engineVisible = false
            mainHandler.removeCallbacks(postUnlockKeyguardRecheckRunnable)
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
            stageRenderer?.stop()
            stageRenderer = null
            activePath = ActiveEnginePath.NONE
            super.onDestroy()
        }

        private fun resolveDesiredVideoFile(): File? {
            if (videoFallbackTriggered || MediaCodecLeaseGuard.isCircuitTripped()) return null
            val mode = WallpaperPrefs.getActiveThemeMode(applicationContext)
            val customId = WallpaperPrefs.resolveEffectiveCustomStudioId(
                overrideActiveThemeId = null,
                prefActiveThemeId = WallpaperPrefs.getActiveThemeId(applicationContext),
                prefCustomStudioId = WallpaperPrefs.getActiveCustomStudioId(applicationContext),
                prefActiveThemeSetId = WallpaperPrefs.getActiveThemeSetId(applicationContext)
            )
            val customVideo = if (CustomStudioThemeStore.isCustomStudioThemeId(customId)) {
                CustomStudioThemeStore.resolveVideoBgFile(applicationContext, customId)
            } else {
                null
            }
            if (customVideo != null) return customVideo
            val rel = WallpaperPrefs.resolveActiveVideoRelPath(
                themeMode = mode,
                effectiveCustomStudioId = customId,
                customStudioHasVideo = false,
                localVideoRelPath = WallpaperPrefs.getLocalVideoPath(applicationContext)
            )
            if (rel.isEmpty()) return null
            return PatchAssetResolver.resolveLocalFile(applicationContext, rel)
        }

        private fun isVideoFastPassthroughDesired(): Boolean {
            val mode = WallpaperPrefs.getActiveThemeMode(applicationContext)
            if (mode != WallpaperPrefs.THEME_USER_VIDEO) return false
            val showChar = WallpaperPrefs.resolveShowCharacterForMode(applicationContext, mode)
            val showHud = WallpaperPrefs.isVideoHudOverlayEnabled(applicationContext)
            val companionEnabled = WallpaperPrefs.isCompanionEnabled(applicationContext)
            return !showChar && !showHud && !companionEnabled
        }

        private fun reconcileEnginePath(forceRestart: Boolean) {
            val holder = currentSurfaceHolder ?: return
            val isFastVideo = isVideoFastPassthroughDesired()
            // V3.5.4 Unified Single-EGL-Surface Architecture:
            // Keep WallpaperService.Engine's single SurfaceHolder 100% EGL-owned across all modes
            // (eliminates Android 15-17 EGL<->MediaCodec BLASTBufferQueue collisions permanently).
            val desiredPath = ActiveEnginePath.GL_STAGE_OR_HYBRID

            if (!forceRestart && desiredPath == activePath) {
                stageRenderer?.setForceFallbackMode(videoFallbackTriggered)
                stageRenderer?.requestPatchHotReload()
                if (engineVisible) {
                    val reduceMotion = gyroController?.isReduceMotionActiveNow() == true
                    if (isFastVideo || reduceMotion) {
                        gyroController?.stop()
                    } else {
                        gyroController?.start(WallpaperPrefs.isGyroParallaxEnabled(applicationContext))
                    }
                }
                return
            }

            if (activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID) {
                gyroController?.stop()
                stageRenderer?.flushFrameHistogramNow()
                stageRenderer?.stop()
            }
            activePath = ActiveEnginePath.NONE

            activePath = ActiveEnginePath.GL_STAGE_OR_HYBRID
            val charId = WallpaperPrefs.getSelectedCharacterId(applicationContext)
            stageRenderer?.setForceFallbackMode(videoFallbackTriggered)
            stageRenderer?.updateBatteryState(batteryPercent, batteryCharging)
            stageRenderer?.start(holder, surfW, surfH, charId)
            stageRenderer?.setVisible(engineVisible)
            val reduceMotionActive = gyroController?.isReduceMotionActiveNow() == true
            if (engineVisible && !isFastVideo && !reduceMotionActive) {
                gyroController?.start(WallpaperPrefs.isGyroParallaxEnabled(applicationContext))
            } else {
                gyroController?.stop()
            }
        }

        private fun registerThermalListenerSafe() {
            if (thermalListenerRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
            val pm = powerManager ?: return
            try {
                val listener = PowerManager.OnThermalStatusChangedListener { status: Int ->
                    val severe = status >= PowerManager.THERMAL_STATUS_SEVERE
                    MediaCodecLeaseGuard.setThermalSevereDowngrade(applicationContext, severe)
                    EmergencyMedicV2.applyThermalEphemeralMitigation(applicationContext, status)
                    if (severe) {
                        stageRenderer?.downgradeHybridToSafeStageNow("ThermalSevere")
                    }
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
                if (action == Intent.ACTION_POWER_CONNECTED &&
                    activePath == ActiveEnginePath.GL_STAGE_OR_HYBRID &&
                    WallpaperPrefs.isTriggerOnlyVideoEnabled(applicationContext)
                ) {
                    stageRenderer?.triggerLivingVideoCycle("CHARGER_CONNECT")
                }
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
            updateChargingPollerState()
            maybeNotifyMaterialYouColors(force = false)
            SmartDockStateManager.notifyBatteryEventIfThresholdCrossed(applicationContext, batteryPercent, batteryCharging, force = false)
            try { MusicControlBridge.bindAllCyberDeckMusicControls(applicationContext) } catch (_: Throwable) {}
        }

        /** Material You System Color Integration (API 27+ + gated HINT_SUPPORTS_DARK_THEME on API 31+). */
        override fun onComputeColors(): WallpaperColors? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
            val (primaryArgb, secondaryArgb) = SmartDockStateManager.resolveEffectiveColors(
                applicationContext,
                batteryPercent,
                batteryCharging
            )
            val nightActive = NightModeScheduler.evaluateNightState(applicationContext).isNightActive
            val darkWallpaperActive = nightActive || WallpaperPrefs.isAmoledDimEnabled(applicationContext)
            val tertiaryArgb = if (darkWallpaperActive) 0xFF060D1A.toInt() else secondaryArgb
            val primaryColor = Color.valueOf(primaryArgb)
            val secondaryColor = Color.valueOf(secondaryArgb)
            val tertiaryColor = Color.valueOf(tertiaryArgb)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val colorHints = if (darkWallpaperActive) WallpaperColors.HINT_SUPPORTS_DARK_THEME else 0
                WallpaperColors(
                    primaryColor,
                    secondaryColor,
                    tertiaryColor,
                    colorHints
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
