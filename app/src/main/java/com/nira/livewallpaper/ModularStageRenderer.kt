package com.nira.livewallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Surface
import android.view.SurfaceHolder
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import com.nira.livewallpaper.companion.rig.CompanionPhysicsController
import com.nira.livewallpaper.companion.rig.CompanionRigAnimator
import com.nira.livewallpaper.companion.rig.CompanionRigRenderer
import com.nira.livewallpaper.companion.rig.CompanionVaultRepository
import com.nira.livewallpaper.companion.rig.RigAtlasLoader
import com.nira.livewallpaper.theme.ColorMoodCatalog
import com.nira.livewallpaper.theme.DepthClockTypographyRenderer
import com.nira.livewallpaper.theme.VisualVarietyCore
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 5-Pass OpenGL ES 2.0 2.5D Everyday + P0-Hardened Hybrid GL OES + Frame-Driven Video Fast Path Renderer — V3.5.4 (VC 25).
 *
 * V3.5.4 Universal User Video & Layer Decoupling Architecture:
 * - Dedicated GL_TEXTURE7 isolation for GL_TEXTURE_EXTERNAL_OES (Units 0..6 strictly GL_TEXTURE_2D -> <= 8 total units max).
 * - True Frame-Driven VIDEO_FAST_PASSTHROUGH when mode == THEME_USER_VIDEO && !char && !hud (0% timer spin, 0% Canvas lock,
 *   renders strictly on SurfaceTexture.onFrameAvailable at clip native FPS with LTPO Surface.setFrameRate, drops to 0 FPS when hidden).
 * - Deadlock-free stop() / releaseHybridVideoForPause() (always releases ExoPlayer on Main Looper before awaiting GL thread).
 * - Universal Center-Crop (Aspect-Fill) across 9:16, 16:9, 4:3, 1:1, 21:9, 0/90/180/270 rotation metadata, and PAR.
 * - Audio track disabled + decoder fallback enabled + non-destructive PlaybackException poster fallback (0 false TIER_C_ROLLBACK_RESCUE).
 * - Clean Character / Aura Pedestal FX / HUD decoupling via CharacterStageFxSpec + PreviewRenderOverrides draft isolation.
 */
class ModularStageRenderer(
    private val context: Context,
    private val isPreviewMode: Boolean = false,
    private val leaseOwnerTagOverride: String? = null
) {
    companion object {
        // Dedicated OES Texture Unit 7 (Units 0..6 = 2D Textures, Unit 7 = External OES -> strictly <= 8 units)
        private const val VIDEO_OES_TEX_UNIT_INDEX = 7

        // Layer 1 — Static Stage (V3.1.2 Stage-Locked Pedestal + Default Dimmer 0%)
        const val FLOOR_BOUNCE = StageManifest.DEFAULT_FLOOR_BOUNCE
        const val DEFAULT_STAGE_RING_DIM = StageManifest.DEFAULT_DIMMER

        // Layer 2A — Stage-Locked Full-Rim 60-Tick Pedestal (stage_uv defaults from cyberlab_calm/stage.json)
        const val PEDESTAL_CENTER_X = StageManifest.DEFAULT_ANCHOR_X
        const val PEDESTAL_CENTER_Y = StageManifest.DEFAULT_ANCHOR_Y
        const val PEDESTAL_RADIUS_X = StageManifest.DEFAULT_RADIUS_X
        private const val CHAR_OVERSCAN_SCALE = 1.07f
        private const val STAGE_PARALLAX_CROP_SCALE = 0.97f
        const val PEDESTAL_TILT = StageManifest.DEFAULT_TILT
        const val FLOOR_GLOW_CAP = StageManifest.DEFAULT_FLOOR_GLOW_CAP
        const val RING_GAIN = StageManifest.DEFAULT_RING_GAIN

        // Layer 2B — Aura & Crisp Micro-Sparks (Locked V2.0.1 Baseline)
        const val PILLAR_STRENGTH = 0.10f
        const val SPARK_SIZE = 0.55f
        const val SPARK_INTENSITY = 0.55f
        const val SMOOTH_SPEED = 2.4f

        // Layer 4A — Frameless Digital Hologram HUD (Locked V2.0.1 Baseline)
        const val HOLO_FONT_STYLE = HudBitmapRenderer.HOLO_FONT_STYLE
        const val HOLO_LAYOUT_MODE = HudBitmapRenderer.HOLO_LAYOUT_MODE
        const val HUD_Y = HudBitmapRenderer.HUD_Y
        const val HOLO_SCALE = HudBitmapRenderer.HOLO_SCALE
        const val HOLO_OPACITY = HudBitmapRenderer.HOLO_OPACITY
        const val HOLO_SCANLINE = HudBitmapRenderer.HOLO_SCANLINE
        const val HOLO_GLOW = HudBitmapRenderer.HOLO_GLOW
        const val HOLO_FLICKER = HudBitmapRenderer.HOLO_FLICKER
        const val HOLO_SHADOW_BACKDROP = HudBitmapRenderer.HOLO_SHADOW_BACKDROP

        // Layer 4B — Raised Bottom Energy Bar (Locked V2.0.1 Baseline)
        const val ENERGY_BAR_MODE = "bottom_raised"
        const val ENERGY_BAR_BOTTOM_PCT = 2.2f
        const val BAR_HEIGHT = 0.004f

        private const val ACTIVE_BURST_MS = 3000L
        private const val IDLE_THROTTLE_MS = 3000L
        private const val THERMAL_POLL_INTERVAL_MS = 2000L
        private const val TAP_RIPPLE_DURATION_SEC = 0.85f
        private const val CHARGE_IN_SCAN_DURATION_SEC = 3.00f
        private const val UNPLUG_SCAN_DURATION_SEC = 1.00f

        // V3.7.3 Pre-Beta Field Hotfix constants & Pure-JVM testable guards
        const val VIDEO_SESSION_DEBOUNCE_MS = 120L
        const val USER_VIDEO_MAX_NIGHT_DIM = 0.40f

        fun shouldReuseInFlightVideoSession(
            desiredVideoKey: String,
            pendingVideoKey: String,
            inFlightPending: Boolean,
            lastStartMs: Long,
            nowMs: Long,
            debounceMs: Long = VIDEO_SESSION_DEBOUNCE_MS
        ): Boolean {
            if (desiredVideoKey.isBlank() || desiredVideoKey != pendingVideoKey) return false
            if (inFlightPending) return true
            val elapsed = (nowMs - lastStartMs).coerceAtLeast(0L)
            return lastStartMs > 0L && elapsed < debounceMs.coerceAtLeast(1L)
        }

        fun resolveEffectiveVideoNightDim(rawNightDim: Float, extraStageDim: Float): Float {
            val safeRaw = if (rawNightDim.isFinite()) rawNightDim.coerceAtLeast(0.0f) else 0.0f
            val safeExtra = if (extraStageDim.isFinite()) extraStageDim.coerceAtLeast(0.0f) else 0.0f
            return max(safeRaw, safeExtra).coerceIn(0.0f, USER_VIDEO_MAX_NIGHT_DIM)
        }

        fun computeBoundedStageBlurPassRadius(blurRadiusPx: Int): Int {
            val safe = blurRadiusPx.coerceIn(0, 25)
            if (safe <= 0) return 0
            return (safe / 5).coerceIn(1, 3)
        }

        // V3.7.4 Home Screen Brightness Parity Single-Source-of-Truth (Zero-GC render path + Pure-JVM testable)
        private const val PARITY_IDX_STAGE_DIM = 0
        private const val PARITY_IDX_NIGHT_DIM = 1
        private const val PARITY_IDX_VIDEO_DIM = 2
        private const val PARITY_IDX_AMOLED_DIM = 3
        private const val PARITY_IDX_HOME_DIM = 4
        private const val PARITY_IDX_SCRIM = 5
        private const val PARITY_IDX_GRADE_INDEX = 6
        private const val KEYGUARD_STALE_RECHECK_INTERVAL_MS = 400L

        data class StageBrightnessParityParams(
            val effectiveStageDim: Float,
            val effectiveNightDim: Float,
            val effectiveVideoDim: Float,
            val effectiveAmoledDim: Float,
            val effectiveHomeDimAlpha: Float,
            val effectiveReadabilityScrim: Float,
            val effectiveColorGradeIndex: Int
        )

        fun resolveStageBrightnessParityInto(
            isPreviewMode: Boolean,
            isVideoSurface: Boolean,
            pedestalFxEnabled: Boolean,
            stageRingDim: Float,
            amoledDimEnabled: Boolean,
            isNightActive: Boolean,
            nightDimFactor: Float,
            dualSceneLockActive: Boolean,
            dualSceneExtraStageDim: Float,
            dualSceneForceAmoled: Boolean,
            homeDimOverlayAlpha: Float,
            readabilityScrimAlpha: Float,
            colorGradeIndex: Int,
            outBuf: FloatArray
        ) {
            require(outBuf.size >= 7) { "resolveStageBrightnessParityInto requires outBuf.size >= 7" }
            val safeStageDim = if (pedestalFxEnabled && stageRingDim.isFinite()) {
                stageRingDim.coerceIn(0.0f, 1.0f)
            } else {
                0.0f
            }
            val safeNightDim = if (isNightActive && nightDimFactor.isFinite()) {
                nightDimFactor.coerceIn(0.0f, 0.85f)
            } else {
                0.0f
            }
            val safeLockExtraDim = if (!isPreviewMode && dualSceneLockActive && dualSceneExtraStageDim.isFinite()) {
                dualSceneExtraStageDim.coerceIn(0.0f, 0.85f)
            } else {
                0.0f
            }
            val effStageNightDim = max(safeNightDim, safeLockExtraDim).coerceIn(0.0f, 0.85f)
            val effVideoDim = resolveEffectiveVideoNightDim(safeNightDim, safeLockExtraDim)
            val lockForceAmoled = !isPreviewMode && dualSceneLockActive && dualSceneForceAmoled
            val effAmoled = if (isVideoSurface) {
                if (amoledDimEnabled || lockForceAmoled) 1.0f else 0.0f
            } else {
                if (amoledDimEnabled || isNightActive || lockForceAmoled) 1.0f else 0.0f
            }
            val effHomeDim = if (isVideoSurface || !homeDimOverlayAlpha.isFinite()) {
                0.0f
            } else {
                homeDimOverlayAlpha.coerceIn(0.0f, 0.85f)
            }
            val effScrim = if (readabilityScrimAlpha.isFinite()) {
                readabilityScrimAlpha.coerceIn(0.0f, 0.40f)
            } else {
                0.0f
            }
            val effGrade = colorGradeIndex.coerceIn(0, 4).toFloat()

            outBuf[PARITY_IDX_STAGE_DIM] = safeStageDim
            outBuf[PARITY_IDX_NIGHT_DIM] = if (isVideoSurface) effVideoDim else effStageNightDim
            outBuf[PARITY_IDX_VIDEO_DIM] = effVideoDim
            outBuf[PARITY_IDX_AMOLED_DIM] = effAmoled
            outBuf[PARITY_IDX_HOME_DIM] = effHomeDim
            outBuf[PARITY_IDX_SCRIM] = effScrim
            outBuf[PARITY_IDX_GRADE_INDEX] = effGrade
        }

        fun resolveStageBrightnessParity(
            isPreviewMode: Boolean,
            isVideoSurface: Boolean,
            pedestalFxEnabled: Boolean,
            stageRingDim: Float,
            amoledDimEnabled: Boolean,
            isNightActive: Boolean,
            nightDimFactor: Float,
            dualSceneLockActive: Boolean,
            dualSceneExtraStageDim: Float,
            dualSceneForceAmoled: Boolean,
            homeDimOverlayAlpha: Float,
            readabilityScrimAlpha: Float,
            colorGradeIndex: Int
        ): StageBrightnessParityParams {
            val buf = FloatArray(7)
            resolveStageBrightnessParityInto(
                isPreviewMode = isPreviewMode,
                isVideoSurface = isVideoSurface,
                pedestalFxEnabled = pedestalFxEnabled,
                stageRingDim = stageRingDim,
                amoledDimEnabled = amoledDimEnabled,
                isNightActive = isNightActive,
                nightDimFactor = nightDimFactor,
                dualSceneLockActive = dualSceneLockActive,
                dualSceneExtraStageDim = dualSceneExtraStageDim,
                dualSceneForceAmoled = dualSceneForceAmoled,
                homeDimOverlayAlpha = homeDimOverlayAlpha,
                readabilityScrimAlpha = readabilityScrimAlpha,
                colorGradeIndex = colorGradeIndex,
                outBuf = buf
            )
            return StageBrightnessParityParams(
                effectiveStageDim = buf[PARITY_IDX_STAGE_DIM],
                effectiveNightDim = buf[PARITY_IDX_NIGHT_DIM],
                effectiveVideoDim = buf[PARITY_IDX_VIDEO_DIM],
                effectiveAmoledDim = buf[PARITY_IDX_AMOLED_DIM],
                effectiveHomeDimAlpha = buf[PARITY_IDX_HOME_DIM],
                effectiveReadabilityScrim = buf[PARITY_IDX_SCRIM],
                effectiveColorGradeIndex = buf[PARITY_IDX_GRADE_INDEX].roundToInt()
            )
        }
    }

    private val hybridOwnerTag: String = leaseOwnerTagOverride?.takeIf { it.isNotBlank() }
        ?: if (isPreviewMode) "HybridGLPreview" else "HybridGLService"
    private val hybridSessionCounter = AtomicLong(0L)

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var eglConfig: EGLConfig? = null
    private var activeSurfaceHolder: SurfaceHolder? = null
    private val mainLooperHandler = Handler(Looper.getMainLooper())

    private var surfaceWidth = 1080
    private var surfaceHeight = 2400
    @Volatile private var isVisible = false
    @Volatile private var isInitialized = false

    @Volatile private var previewOverrides: PreviewRenderOverrides? = null
    @Volatile private var isVideoFastPassthroughActive: Boolean = false
    @Volatile private var lastRenderUptimeMs: Long = 0L

    @Volatile private var targetBatteryPercent = 72
    @Volatile private var targetCharging = false
    @Volatile private var hasInitialBatteryState = false
    @Volatile private var showCharacterLayer = true
    @Volatile private var hudForceDirty = false
    @Volatile private var reloadAssetsPending = false
    @Volatile private var pendingCharacterId: String? = null
    @Volatile private var displayMaxHz: Int = 60
    @Volatile private var activeBurstUntilMs: Long = 0L
    @Volatile private var lastActivityMs: Long = 0L

    // Local-Only Performance, 2.5D Sensor, Color Drive, Dormant 3D & Thermal State
    private var localFpsProfile: String = WallpaperPrefs.DEFAULT_FPS_PROFILE
    private var localGfxQuality: String = WallpaperPrefs.DEFAULT_GRAPHICS_QUALITY
    private var localParallaxEnabled: Boolean = WallpaperPrefs.DEFAULT_PARALLAX_ENABLED
    private var localGyroEnabled: Boolean = WallpaperPrefs.DEFAULT_GYRO_PARALLAX_ENABLED
    private var localGyroStrength: Float = WallpaperPrefs.DEFAULT_GYRO_STRENGTH
    private var localEnable3dExperimental: Boolean = WallpaperPrefs.DEFAULT_ENABLE_3D_EXPERIMENTAL
    private var localStageRingDim: Float = DEFAULT_STAGE_RING_DIM
    private var localAmoledDim: Boolean = WallpaperPrefs.DEFAULT_AMOLED_DIM
    private var localStylePreset: String = WallpaperPrefs.DEFAULT_STYLE_PRESET
    private var localThemeMode: String = WallpaperPrefs.DEFAULT_THEME_MODE
    private var localColorDriveMode: String = WallpaperPrefs.COLOR_DRIVE_BATTERY
    private var localThemeAccentArgb: Int = 0xFF00E5FF.toInt()
    private var localVideoHudOverlay: Boolean = false
    @Volatile private var forcePosterOrShaderFallback: Boolean = false

    // V3.5.4 Decoupled Layer FX Spec (ready for future Per-Character FX expansion)
    private var activeFxSpec: CharacterStageFxSpec = CharacterStageFxSpec(
        characterVisible = true,
        pedestalFxEnabled = true,
        stageRecessEnabled = true,
        hudAndBarEnabled = true,
        isVideoFastPassthrough = false,
        fxProfileId = "stage_calibrated_v1"
    )

    // V3.4.0 Weather FX, Auto Day/Night AMOLED, Quick Eco & Dual-Scene Zero-GC State
    private var localWeatherFxEnabled: Boolean = false
    private var localQuickEcoActive: Boolean = false
    private var activeWeatherSnapshot: WeatherSnapshot = WeatherSnapshot.defaultCalm()
    private var activeNightState: NightModeScheduler.NightEvalState = NightModeScheduler.evaluateNightState(context)
    private var lastNightEvalMs: Long = 0L
    private var lastKeyguardCheckMs: Long = 0L
    @Volatile private var keyguardLockedLive: Boolean = false
    @Volatile private var engineRoleHint: String = DualSceneController.ROLE_AUTO
    private var activeDualScene: DualSceneController.DualSceneRenderParams =
        DualSceneController.resolveRenderParams(context, keyguardLocked = false)
    private val brightnessParityBuf = FloatArray(7)
    private var stormFlashLevel: Float = 0.0f
    private var stormFlashCooldownSec: Float = 3.2f
    private var stormPrng: Int = 0x4F29C13D

    private var lastThermalPollMs: Long = 0L
    private var thermalThrottled: Boolean = false
    private var thermalLabel: String = "NORMAL"
    private var lastAppliedTargetFps: Int = 30
    private var lastSurfaceFrameRateHz: Float = -1f
    private var lastDiagPublishMs: Long = 0L

    // Zero-GC 2.5D Gyro, Home Offset, Tap Pulse & Edge-Triggered Charge Scan State
    private var gyroController: GyroParallaxController? = null
    private val gyroSampleBuf = FloatArray(2)
    private val effectiveGyroBuf = FloatArray(2)
    private var homeOffsetNormX: Float = 0f
    private var lastHomeOffsetRaw: Float = 0.5f

    private var tapPosX: Float = 0.5f
    private var tapPosY: Float = 0.5f
    private var tapAge: Float = 1.0f
    private var chargeScanDir: Float = 0.0f
    private var chargeScanProgress: Float = -1.0f

    private var lastLoadedPatchTs = -1L
    private var tuning: StageTuningConfig = StageTuningConfig.defaults()
    private var activeStage: StageManifest = StageManifest.defaultCyberLabCalm()
    private var activeCharacter: CharacterManifest = CharacterManifest.defaultNira01()
    private var activeModularProfile: ModularCharacterProfile = ModularCharacterRegistry.getDefaultProfile()
    private var activeCharAuraSpec: CharacterAuraFxSpec = activeModularProfile.defaultAuraFx
    private var activeCharHasAuraOverride: Boolean = false
    private val activeRig9PartEvaluator: CharacterRig9PartEvaluator = CharacterRig9PartEvaluator()
    private var activeAuraResolution: CharacterAuraFxSpec.AuraLayerResolution = CharacterAuraFxSpec.resolveDecoupled4Layer(
        backgroundCategory = CharacterAuraFxSpec.BG_CYBERLAB_STAGE,
        characterVisible = true,
        auraSpec = activeCharAuraSpec,
        hasUserOverride = false
    )
    private var fxSpecDirty: Boolean = true

    // Per-frame Unified Stage-UV Transform state (Zero-GC, shared across Layers 1, 2, 3, 3.5)
    private var frameStageUvScaleX = 1.0f
    private var frameStageUvScaleY = 1.0f
    private var frameStageShiftX = 0.0f
    private var frameStageShiftY = 0.0f
    private var framePedRadiusX = StageManifest.DEFAULT_RADIUS_X
    private var framePedRadiusY = StageManifest.DEFAULT_RADIUS_Y
    private var frameScreenAnchorX = StageManifest.DEFAULT_ANCHOR_X
    private var frameScreenAnchorY = StageManifest.DEFAULT_ANCHOR_Y
    private var activeAnimator: CharacterAnimator = CharacterAnimatorFactory.create(activeCharacter)

    private var chargeBlend = 0f
    private var phaseAcc = 0f
    private var elapsedSec = 0f
    private var lastFrameMs = 0L
    private val targetRgb = FloatArray(3)
    private val smoothRgb = floatArrayOf(0.06f, 0.90f, 0.55f)
    private val charAuraTargetRgb = FloatArray(3)
    private val charAuraSmoothRgb = floatArrayOf(0.00f, 0.90f, 1.00f)
    private val deleteTexBuf = IntArray(1)
    private val oesTexMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    // 12 Linked Programs (Max 8 Texture Units globally: 0..6 2D + 7 OES; CHARACTER_AURA_FX uses 0 samplers)
    private var progStage = 0
    private var progStageVideoOes = 0
    private var progPedestal = 0
    private var progPedestalFront = 0
    private var progCharacter = 0
    private var progOesChar = 0
    private var progWeatherFx = 0
    private var progHud = 0
    private var progBar = 0
    private var progStudioCutout = 0
    private var progStudioProceduralBg = 0
    private var progCharAuraFx = 0

    // Hybrid GL & Frame-Driven Fast Path Video Layer 1 (Unit 7 OES + Universal Rotation/PAR Center-Crop)
    @Volatile private var useHybridVideoOes = false
    @Volatile private var hybridBypassedToFallback = false
    private var videoOesTexId = 0
    private var hybridVideoSurfaceTexture: SurfaceTexture? = null
    private var hybridVideoSurface: Surface? = null
    @Volatile private var hybridVideoPlayer: ExoPlayer? = null
    private var hybridVideoCodedW = 1080
    private var hybridVideoCodedH = 1920
    private var hybridVideoDisplayW = 1080f
    private var hybridVideoDisplayH = 1920f
    private var hybridVideoPar = 1.0f
    private var hybridVideoUnappliedRotDeg = 0
    @Volatile private var hybridVideoClipFps = 30f
    private var hybridVideoProbedMeta: VideoMetadataSnapshot = VideoMetadataSnapshot()
    private val hybridVideoFrameAvailable = AtomicBoolean(false)
    private val hybridVideoFirstFrameReady = AtomicBoolean(false)
    private val hybridFrameWakePending = AtomicBoolean(false)
    private val hybridVideoRawTexMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val hybridVideoScratchRotMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val hybridVideoTexMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val resolvedVideoSizeBuf = FloatArray(2)
    @Volatile private var hybridVideoInitInFlight = false
    @Volatile private var hybridVideoInFlightKey: String = ""
    @Volatile private var lastHybridVideoInitUptimeMs: Long = 0L

    // Hot-Swap Dirty Tracking (avoids redundant PNG decode / texture churn on uniform-only changes)
    private var loadedStageAssetKey: String = ""
    private var loadedThemeModeKey: String = ""
    private var loadedVideoPathKey: String = ""
    private var loadedCharacterIdKey: String = ""
    private var loadedCustomStudioIdKey: String = ""

    // GLES 2.0 Textures (Character pass uses Units 0..6 = 7 units; Video OES uses Unit 7 = 8 units max)
    private var texStage = 0
    private var texStageBlurred = 0
    private var texCustomStudioCutout = 0
    private var localCustomStudioId: String = ""
    private var localStudioCutoutEnabled: Boolean = true
    private var activeCustomMixer: StudioLayerMixerSpec.MixerState? = null
    private var activeCustomSeedParams: StudioProceduralGlslGenerator.SeedUniformParams? = null
    private var activeCustomVideoSpeed: Float = 1.0f
    private var activeCustomVideoLoopMode: String = StudioLayerMixerSpec.LOOP_STANDARD
    private var activeCustomPedestalIntensity: Float = 1.0f
    private var stageImgW = 1080

    // V3.5.0 Dual-Scene Pre-Blur Home 350ms Transition & Smart Fit Clock State
    private var activeThemeSet: ThemeSetManifest = ThemeSetManifest.flagshipCyberAiSet01()
    private var localHomeBlurEnabled: Boolean = true
    private var localLockClockMode: String = ThemeSetManifest.CLOCK_MODE_SMART_FIT
    private var localDepthClockYPct: Float = 0.16f
    private var homeBlurProgress: Float = 1.0f
    private var stageImgH = 2400
    private var texChar = 0           // Unit 0
    private var charImgW = 512
    private var charImgH = 768
    private var bodyIsTrueAlpha = true
    private var texBlink = 0          // Unit 1
    private var hasBlinkTex = false
    private var texSwayMask = 0       // Unit 2
    private var hasSwayMask = false
    private var texDepthOrPacked = 0  // Unit 3
    private var hasDepthMap = false
    private var hasPackedMaps = false
    private var texNormal = 0         // Unit 4
    private var hasNormalMap = false
    private var texEmissive = 0       // Unit 5
    private var hasEmissiveMap = false
    private var texSmile = 0          // Unit 6
    private var hasSmileTex = false
    private var texDummyTransparent = 0

    // Dormant 3D Filament Compositor Bridge (Flavor-isolated via I3DCharacterEngine: 0-byte stub on everyday25d)
    private var useFilament3D = false
    private var filamentRenderer: I3DCharacterEngine? = null
    private var oesCharTexId = 0
    private var filamentSurfaceTexture: SurfaceTexture? = null
    private var filamentSurface: Surface? = null
    private var filamentRenderW = 0
    private var filamentRenderH = 0
    private var filamentStatusTag = "2.5D Everyday (3D Dormant)"

    private var texHud = 0
    private var hudRenderer: HudBitmapRenderer? = null

    // V3.4.4 ActivityMotionBus & Layer 1.5 Depth-Effect Real-Time Clock (1 Sampler in dedicated pass <= 8)
    private val motionBus: ActivityMotionBus = ActivityMotionBus(context.applicationContext)
    private var depthClockRenderer: DepthClockTypographyRenderer? = null
    private var texDepthClock = 0
    private var localDepthClockEnabled: Boolean = true
    private var localDepthClockStyle: String = DepthClockRenderer.STYLE_FROST_GLASS
    private var localDepthClockScale: Float = 1.0f
    private var localUseFahrenheit: Boolean = false

    // V3.7.2 Queue 9B-1 Visual Variety Part 1/2 Zero-GC State (0 extra samplers, 0 per-frame allocations)
    private var localBatteryPaletteId: String = ColorMoodCatalog.BATTERY_PALETTE_CLASSIC_CYBER_CYAN
    private var localReadabilityScrim: Float = ColorMoodCatalog.DEFAULT_READABILITY_SCRIM
    private var localColorGradeIndex: Int = 0
    private var localTapFxIndex: Int = 0
    private var localChargeFxIndex: Int = 0
    private var localFxDensityLevel: String = VisualVarietyCore.FX_LEVEL_NORMAL
    private var localGyroInvert: Boolean = false
    private var localReduceMotionActive: Boolean = false
    private var localDepthClockFontStyle: String = VisualVarietyCore.CLOCK_FONT_TECH_MONO
    private var localDepthClock24Hour: Boolean = true
    private var localDepthClockShowDate: Boolean = true
    private var localTriggerOnlyVideoEnabled: Boolean = false
    private val localThemeSecondaryRgb = floatArrayOf(0.051f, 0.961f, 0.678f)
    private val oledShiftPxBuf = FloatArray(2)
    private var visibleElapsedAccumMs: Long = 0L
    private val triggerVideoFsm = VisualVarietyCore.TriggerOnlyVideoStateMachine()

    // V3.6.1 Queue 5B Mini Companion 30 mm Cutout Rig (1 Batched Draw Call, GL_TEXTURE0, 0 MB when OFF)
    private val companionPhysics: CompanionPhysicsController = CompanionPhysicsController()
    private val companionAnimator: CompanionRigAnimator = CompanionRigAnimator()
    private val companionRenderer: CompanionRigRenderer = CompanionRigRenderer()
    @Volatile private var localCompanionEnabled: Boolean = false
    private var localCompanionId: String = RigAtlasLoader.BUILTIN_COMPANION_ID
    private var localCompanionSizeMm: Float = CompanionPhysicsController.DEFAULT_HEIGHT_MM
    private var localCompanionHideOnLockScreen: Boolean = true
    private var lastAppliedCompanionResetStamp: Long = 0L

    private val powerManager: PowerManager? by lazy {
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    private val quadBuffer: FloatBuffer = ByteBuffer.allocateDirect(4 * 4 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply {
            put(
                floatArrayOf(
                    0f, 0f, 0f, 1f,
                    1f, 0f, 1f, 1f,
                    0f, 1f, 0f, 0f,
                    1f, 1f, 1f, 0f
                )
            )
            position(0)
        }

    // V3.5.5 Dual-Blackbox V2 Zero-GC Frame Pacing Histogram (0 allocs, 0 disk I/O in GL render loop)
    private val frameHistogram = BlackboxV2Store.FramePacingHistogram()

    fun flushFrameHistogramNow() {
        val h = glHandler
        if (h != null) {
            h.post {
                val summary = frameHistogram.consumeSummaryAndReset(hybridOwnerTag)
                if (summary != null) {
                    BlackboxV2Store.recordFrameHistogram(context, summary)
                }
            }
        } else {
            val summary = frameHistogram.consumeSummaryAndReset(hybridOwnerTag)
            if (summary != null) {
                BlackboxV2Store.recordFrameHistogram(context, summary)
            }
        }
    }

    private fun computeCurrentActiveSamplerCount(): Int {
        if (!isInitialized) return 0
        var count = 0
        val charActive = showCharacterLayer && texChar != 0
        if (charActive) {
            if (texChar != 0) count++
            if (texBlink != 0) count++
            if (texSwayMask != 0) count++
            if (texDepthOrPacked != 0) count++
            if (texNormal != 0) count++
            if (texEmissive != 0) count++
            if (texSmile != 0) count++
            if (useHybridVideoOes) count++
        } else {
            if (useHybridVideoOes || texStage != 0) count++
            if (texStageBlurred != 0 && homeBlurProgress > 0.01f) count++
            if (texCustomStudioCutout != 0) count++
            if (texDepthClock != 0) count++
            if (texHud != 0 && localVideoHudOverlay) count++
        }
        return count.coerceIn(0, 8)
    }

    private fun handleRenderFrameThrowable(t: Throwable) {
        val eglErrHex = "0x" + Integer.toHexString(EGL14.eglGetError())
        val glErrHex = "0x" + Integer.toHexString(GLES20.glGetError())
        val fp = EmergencyMedicV2.classifyIncident(
            failStage = EmergencyMedicV2.FailStage.RENDER_FRAME,
            throwable = t,
            eglErrHex = eglErrHex,
            glErrHex = glErrHex
        )
        EmergencyMedicV2.handleIncident(
            context = context,
            code = fp,
            failStage = EmergencyMedicV2.FailStage.RENDER_FRAME,
            fromMode = localThemeMode,
            toMode = localThemeMode,
            eglErr = eglErrHex,
            glErr = glErrHex,
            activeSamplers = computeCurrentActiveSamplerCount(),
            battPct = targetBatteryPercent,
            exceptionClass = t.javaClass.simpleName
        )
        BlackboxRecorder.recordEvent(
            context = context,
            tag = "ModularStageRenderer",
            event = "RENDER_FRAME_EXCEPTION",
            enginePath = hybridOwnerTag,
            throwable = t
        )
        if (useHybridVideoOes) {
            releaseHybridVideoResources(skipMainPlayerRelease = false)
            filamentStatusTag = "PosterFallback(GL:${t.javaClass.simpleName})"
        }
    }

    private fun applyVideoFastLtpoFrameRate() {
        val lowBatUnplugged = targetBatteryPercent < 20 && !targetCharging
        val rate = LtpoFrameRateController.resolveVideoSurfaceFrameRate(
            fpsProfile = localFpsProfile,
            clipFps = hybridVideoClipFps,
            hwMaxHz = displayMaxHz,
            thermalThrottled = thermalThrottled,
            lowBatteryUnplugged = lowBatUnplugged
        )
        lastAppliedTargetFps = rate.roundToInt().coerceIn(15, 120)
        applyLtpoSurfaceRateIfChanged(rate)
    }

    private val hybridWakeRenderRunnable = Runnable {
        hybridFrameWakePending.set(false)
        if (!isVisible || !isInitialized || !useHybridVideoOes) return@Runnable
        if (isVideoFastPassthroughActive) {
            // True Frame-Driven VIDEO_FAST_PASSTHROUGH: renders strictly on video frame arrival!
            try {
                pollThermalGuardIfNeeded(SystemClock.uptimeMillis())
                renderFrame()
                applyVideoFastLtpoFrameRate()
            } catch (t: Throwable) {
                handleRenderFrameThrowable(t)
            }
        } else {
            // Hybrid GL 3-Layer: coalesce with renderRunnable so 120/144Hz devices never double-render
            val elapsedSinceLast = SystemClock.uptimeMillis() - lastRenderUptimeMs
            if (elapsedSinceLast >= 6L) {
                try {
                    renderFrame()
                } catch (t: Throwable) {
                    handleRenderFrameThrowable(t)
                }
            }
        }
    }

    private val renderRunnable = object : Runnable {
        override fun run() {
            if (!isVisible || !isInitialized) return
            val frameStartMs = SystemClock.uptimeMillis()
            try {
                renderFrame()
            } catch (t: Throwable) {
                handleRenderFrameThrowable(t)
            }
            if (isVideoFastPassthroughActive) {
                // Frame-driven passthrough: NEVER spin a timer loop!
                if (useHybridVideoOes) {
                    applyVideoFastLtpoFrameRate()
                }
                return
            }
            val targetFps = computeTargetFps(frameStartMs)
            lastAppliedTargetFps = targetFps
            applyLtpoSurfaceRateIfChanged(targetFps.toFloat())
            val targetPeriodMs = (1000L / targetFps.coerceAtLeast(12)).coerceAtLeast(8L)
            val renderElapsedMs = (SystemClock.uptimeMillis() - frameStartMs).coerceAtLeast(0L)
            val delayMs = (targetPeriodMs - renderElapsedMs).coerceAtLeast(1L)
            glHandler?.postDelayed(this, delayMs)
        }
    }

    fun getLeaseOwnerTag(): String = hybridOwnerTag

    fun isVideoFastPassthroughMode(): Boolean = isVideoFastPassthroughActive

    fun setPreviewOverrides(overrides: PreviewRenderOverrides?) {
        previewOverrides = overrides
        requestPatchHotReload()
    }

    fun attachGyroController(controller: GyroParallaxController?) {
        gyroController = controller
    }

    fun setDisplayMaxRefreshRate(hz: Float) {
        displayMaxHz = hz.roundToInt().coerceIn(30, 120)
    }

    fun isUsingFilament3D(): Boolean = useFilament3D

    fun setForceFallbackMode(forceFallback: Boolean) {
        forcePosterOrShaderFallback = forceFallback
    }

    fun setEngineRoleHint(role: String) {
        engineRoleHint = role
    }

    /**
     * 1-Frame EGL Hot-Swap Dual-Scene Transition (Lock <-> Home) without tearing down EGLContext.
     */
    fun setKeyguardLockedLive(locked: Boolean) {
        keyguardLockedLive = locked
        triggerActiveBurstInternal()
        glHandler?.post {
            if (isInitialized) {
                activeDualScene = DualSceneController.resolveRenderParams(context, keyguardLockedLive, engineRoleHint)
                activeNightState = NightModeScheduler.evaluateNightState(context)
                lastNightEvalMs = SystemClock.uptimeMillis()
                if (isVisible) renderFrame()
            }
        }
    }

    fun start(holder: SurfaceHolder, width: Int, height: Int, characterId: String) {
        stop()
        activeSurfaceHolder = holder
        lastSurfaceFrameRateHz = -1f
        val threadName = if (isPreviewMode) "NiraPreviewGLThread" else "NiraStageGLThread"
        val thread = HandlerThread(threadName)
        thread.start()
        val handler = Handler(thread.looper)
        glThread = thread
        glHandler = handler
        handler.post {
            try {
                surfaceWidth = width.coerceAtLeast(1)
                surfaceHeight = height.coerceAtLeast(1)
                refreshLocalSettingsOnGlThread()
                triggerActiveBurstInternal()
                if (initEgl(holder)) {
                    initGlResources(characterId)
                    isInitialized = true
                    lastFrameMs = SystemClock.uptimeMillis()
                    evaluateEffectiveAuraRgb(targetBatteryPercent, smoothRgb)
                    renderFrame()
                    publishRuntimeDiag(force = true)
                    if (isVisible) {
                        handler.removeCallbacks(renderRunnable)
                        handler.post(renderRunnable)
                    }
                } else {
                    val eglErrHex = Integer.toHexString(EGL14.eglGetError())
                    EmergencyMedicV2.handleIncident(
                        context = context,
                        code = EmergencyMedicV2.IncidentCode.EGL_02,
                        failStage = EmergencyMedicV2.FailStage.EGL_INIT,
                        fromMode = localThemeMode,
                        toMode = localThemeMode,
                        eglErr = "0x$eglErrHex",
                        glErr = "0x0",
                        activeSamplers = 0,
                        battPct = targetBatteryPercent,
                        exceptionClass = "EglInitFailed"
                    )
                    BlackboxRecorder.recordEvent(
                        context = context,
                        tag = "ModularStageRenderer",
                        event = "EGL_INIT_FAILED",
                        enginePath = hybridOwnerTag,
                        detail = "eglErr=0x$eglErrHex"
                    )
                    MediaCodecLeaseGuard.recordEngineFailure(context, hybridOwnerTag, "EGL_INIT_FAILED:0x$eglErrHex")
                }
            } catch (t: Throwable) {
                val fp = EmergencyMedicV2.classifyIncident(EmergencyMedicV2.FailStage.EGL_INIT, throwable = t)
                EmergencyMedicV2.handleIncident(
                    context = context,
                    code = fp,
                    failStage = EmergencyMedicV2.FailStage.EGL_INIT,
                    fromMode = localThemeMode,
                    toMode = localThemeMode,
                    eglErr = "0x" + Integer.toHexString(EGL14.eglGetError()),
                    glErr = "0x0",
                    activeSamplers = 0,
                    battPct = targetBatteryPercent,
                    exceptionClass = t.javaClass.simpleName
                )
                BlackboxRecorder.recordEvent(context, "ModularStageRenderer", "START_GL_ERR", enginePath = hybridOwnerTag, throwable = t)
                MediaCodecLeaseGuard.recordEngineFailure(context, hybridOwnerTag, "StartGL:${t.javaClass.simpleName}")
            }
        }
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        glHandler?.post {
            surfaceWidth = width.coerceAtLeast(1)
            surfaceHeight = height.coerceAtLeast(1)
            configureCompanionViewportOnGlThread()
            if (isInitialized) {
                GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
                if (useFilament3D) {
                    resizeFilamentTargetIfNeeded()
                }
                renderFrame()
            }
        }
    }

    private fun syncRenderLoopForVisibilityOnGlThread() {
        val h = glHandler ?: return
        h.removeCallbacks(renderRunnable)
        h.removeCallbacks(hybridWakeRenderRunnable)
        if (!isVisible || !isInitialized) return
        if (isVideoFastPassthroughActive) {
            // Frame-driven passthrough: draw 1 frame now (poster or latest OES) and let onFrameAvailable drive subsequent frames!
            renderFrame()
            if (useHybridVideoOes) {
                applyVideoFastLtpoFrameRate()
            }
        } else {
            h.post(renderRunnable)
        }
    }

    fun setVisible(visible: Boolean) {
        isVisible = visible
        glHandler?.post {
            glHandler?.removeCallbacks(renderRunnable)
            glHandler?.removeCallbacks(hybridWakeRenderRunnable)
            if (visible && isInitialized) {
                lastFrameMs = SystemClock.uptimeMillis()
                frameHistogram.resetTimestampAnchor()
                triggerActiveBurstInternal()
                val prevQuality = localGfxQuality
                val prev3dExp = localEnable3dExperimental
                refreshLocalSettingsOnGlThread()
                val latestPatchTs = WallpaperPrefs.getActivePatchUpdatedAt(context)
                if (reloadAssetsPending || latestPatchTs != lastLoadedPatchTs || prev3dExp != localEnable3dExperimental) {
                    performPatchHotReloadOnGlThread()
                } else {
                    val desiredId = WallpaperPrefs.getSelectedCharacterId(context)
                    if (!desiredId.equals(activeCharacter.id, ignoreCase = true)) {
                        loadCharacterEngineInternal(desiredId)
                    } else if (useFilament3D && prevQuality != localGfxQuality) {
                        resizeFilamentTargetIfNeeded()
                    }
                }
                ensureVideoLeaseActiveIfNeededOnGlThread()
                setHybridVideoPlaybackActive(true)
                publishRuntimeDiag(force = true)
                syncRenderLoopForVisibilityOnGlThread()
            } else {
                if (localTriggerOnlyVideoEnabled) {
                    triggerVideoFsm.onHidden()
                    if (useHybridVideoOes || hybridVideoPlayer != null) {
                        releaseHybridVideoResources(skipMainPlayerRelease = false)
                    }
                } else {
                    setHybridVideoPlaybackActive(false)
                }
                val summary = frameHistogram.consumeSummaryAndReset(hybridOwnerTag)
                if (summary != null) {
                    BlackboxV2Store.recordFrameHistogram(context, summary)
                }
            }
        }
    }

    fun updateBatteryState(percent: Int, isCharging: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        val wasInitialized = hasInitialBatteryState
        val chargingEdge = wasInitialized && (isCharging != targetCharging)
        val changed = clamped != targetBatteryPercent || isCharging != targetCharging
        hasInitialBatteryState = true
        targetBatteryPercent = clamped
        targetCharging = isCharging
        if (chargingEdge) {
            triggerChargeTransitionOnGlThread(isCharging)
        }
        if (changed) {
            hudForceDirty = true
            glHandler?.post {
                if (isVisible && isInitialized && !isVideoFastPassthroughActive) {
                    renderFrame()
                }
            }
        }
    }

    fun setStageRingDimLive(dim: Float) {
        val safe = dim.coerceIn(0.0f, 1.0f)
        triggerActiveBurstInternal()
        glHandler?.post {
            localStageRingDim = safe
            if (isVisible && isInitialized) {
                renderFrame()
            }
        }
    }

    fun setGyroStrengthLive(strength: Float) {
        val safe = strength.coerceIn(0.0f, 1.0f)
        triggerActiveBurstInternal()
        glHandler?.post {
            localGyroStrength = safe
            if (isVisible && isInitialized) {
                renderFrame()
            }
        }
    }

    fun setShowCharacterLive(show: Boolean) {
        triggerActiveBurstInternal()
        glHandler?.post {
            showCharacterLayer = show
            fxSpecDirty = true
            recomputeActiveFxSpecOnGlThread()
            if (isVisible && isInitialized) {
                syncRenderLoopForVisibilityOnGlThread()
            }
        }
    }

    fun setCharacterAuraFxLive(spec: CharacterAuraFxSpec, hasOverride: Boolean) {
        val clean = spec.sanitized()
        triggerActiveBurstInternal()
        glHandler?.post {
            activeCharAuraSpec = clean
            activeCharHasAuraOverride = hasOverride
            fxSpecDirty = true
            recomputeActiveFxSpecOnGlThread()
            if (isVisible && isInitialized) {
                renderFrame()
            }
        }
    }

    /** Thread-safe O(1) hit test against the 30 mm Mini Companion bounding box (Main Thread safe). */
    fun isCompanionHit(xPx: Float, yPx: Float): Boolean {
        if (!localCompanionEnabled) return false
        return companionPhysics.hitTest(xPx, yPx)
    }

    fun onCompanionTap(xPx: Float, yPx: Float) {
        if (!localCompanionEnabled) return
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized || !localCompanionEnabled || isCompanionSuppressedForLockScreen()) return@post
            if (companionPhysics.hitTest(xPx, yPx)) {
                companionPhysics.onTapInsideBounds()
                if (isVisible) renderFrame()
            }
        }
    }

    fun onCompanionDragStart(xPx: Float, yPx: Float) {
        if (!localCompanionEnabled) return
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized || !localCompanionEnabled || isCompanionSuppressedForLockScreen()) return@post
            companionPhysics.onDragStart(xPx, yPx)
            if (isVisible) renderFrame()
        }
    }

    fun onCompanionDragMove(xPx: Float, yPx: Float) {
        if (!localCompanionEnabled) return
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized || !localCompanionEnabled || isCompanionSuppressedForLockScreen()) return@post
            companionPhysics.onDragMove(xPx, yPx)
            if (isVisible) renderFrame()
        }
    }

    fun onCompanionDragRelease(velXPxPerSec: Float, velYPxPerSec: Float) {
        if (!localCompanionEnabled) return
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized || !localCompanionEnabled) return@post
            companionPhysics.onDragRelease(velXPxPerSec, velYPxPerSec)
            if (isVisible) renderFrame()
        }
    }

    fun onCompanionDragCancel() {
        glHandler?.post {
            if (!isInitialized) return@post
            companionPhysics.onDragCancel()
            if (isVisible) renderFrame()
        }
    }

    fun setCompanionEnabledLive(enabled: Boolean) {
        triggerActiveBurstInternal()
        glHandler?.post {
            localCompanionEnabled = enabled
            fxSpecDirty = true
            recomputeActiveFxSpecOnGlThread()
            if (isInitialized) {
                syncCompanionAtlasOnGlThread()
                if (isVisible) {
                    syncRenderLoopForVisibilityOnGlThread()
                }
            }
        }
    }

    fun setCompanionSizeMmLive(sizeMm: Float) {
        val safe = CompanionPhysicsController.clampHeightMm(sizeMm)
        triggerActiveBurstInternal()
        glHandler?.post {
            localCompanionSizeMm = safe
            configureCompanionViewportOnGlThread()
            if (isVisible && isInitialized) {
                renderFrame()
            }
        }
    }

    fun resetCompanionPositionLive() {
        triggerActiveBurstInternal()
        glHandler?.post {
            lastAppliedCompanionResetStamp = CompanionVaultRepository.getResetPositionStamp(context)
            companionPhysics.resetPositionToSafeFloorCenter()
            companionAnimator.reset()
            if (isVisible && isInitialized) {
                renderFrame()
            }
        }
    }

    fun onTap(xPx: Int, yPx: Int) {
        if (isVideoFastPassthroughActive) return
        motionBus.triggerTapPulse()
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized) return@post
            val xNorm = (xPx.toFloat() / surfaceWidth.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            val yNorm = (yPx.toFloat() / surfaceHeight.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            tapPosX = xNorm
            tapPosY = yNorm
            tapAge = 0.002f
            if (useFilament3D) {
                filamentRenderer?.triggerTapReaction(xNorm, yNorm)
            } else {
                val zone = activeAnimator.triggerTap25d(xNorm, yNorm)
                val evName = when (zone) {
                    ApproachAAnimator.ZONE_HEAD -> "Tap Head (Smile+Nod)"
                    ApproachAAnimator.ZONE_BODY -> "Tap Body (Tilt+Pulse)"
                    else -> "Tap Pedestal (Ripple)"
                }
                WallpaperPrefs.setLastVfxEvent(context, evName)
            }
            if (isVisible) {
                renderFrame()
            }
        }
    }

    /** Green-Zone AudioDeviceTrigger Visual Pulse (~1.8s ring wave + HUD badge, zero audio interference). */
    fun triggerAudioDevicePulse(label: String, connected: Boolean) {
        if (isVideoFastPassthroughActive) return
        motionBus.triggerAudioPulse(label)
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized) return@post
            tapPosX = PEDESTAL_CENTER_X
            tapPosY = PEDESTAL_CENTER_Y
            tapAge = 0.002f
            val banner = label.ifBlank { if (connected) "AUDIO LINKED" else "AUDIO UNLINKED" }
            activeAnimator.triggerCustomHudPulse(banner, 1.8f)
            hudForceDirty = true
            WallpaperPrefs.setLastVfxEvent(context, "AudioPulse: $banner")
            if (isVisible) {
                renderFrame()
            }
        }
    }

    fun triggerUnlockGreetingNow() {
        if (isVideoFastPassthroughActive) return
        motionBus.triggerUnlockWake()
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized) return@post
            val greeting = activeAnimator.triggerUnlockGreeting()
            tapPosX = PEDESTAL_CENTER_X
            tapPosY = PEDESTAL_CENTER_Y
            tapAge = 0.002f
            if (abs(chargeScanDir) < 0.1f) {
                chargeScanDir = 1.0f
                chargeScanProgress = 0.0f
            }
            hudForceDirty = true
            WallpaperPrefs.setLastVfxEvent(context, "Unlock Greeting: $greeting")
            if (isVisible) {
                renderFrame()
            }
        }
    }

    fun onWallpaperOffset(xOffset: Float) {
        val clamped = xOffset.coerceIn(0f, 1f)
        if (abs(clamped - lastHomeOffsetRaw) >= 0.005f) {
            lastHomeOffsetRaw = clamped
            triggerActiveBurstInternal()
        }
        homeOffsetNormX = (clamped - 0.5f) * 2.0f
        if (!localParallaxEnabled) return
        val yawDeg = (clamped - 0.5f) * 24f
        glHandler?.post {
            if (isInitialized && useFilament3D) {
                filamentRenderer?.setTargetParallaxDeg(yawDeg)
            }
        }
    }

    fun requestCharacterReload(characterId: String) {
        pendingCharacterId = characterId
        triggerActiveBurstInternal()
        glHandler?.post {
            val id = pendingCharacterId ?: return@post
            pendingCharacterId = null
            if (isInitialized) {
                refreshLocalSettingsOnGlThread()
                loadCharacterEngineInternal(id)
                publishRuntimeDiag(force = true)
                if (isVisible) renderFrame()
            }
        }
    }

    fun requestPatchHotReload() {
        reloadAssetsPending = true
        triggerActiveBurstInternal()
        glHandler?.post {
            if (isInitialized) {
                performPatchHotReloadOnGlThread()
                publishRuntimeDiag(force = true)
                if (isVisible) {
                    syncRenderLoopForVisibilityOnGlThread()
                }
            }
        }
    }

    fun downgradeHybridToSafeStageNow(reason: String) {
        glHandler?.post {
            if (useHybridVideoOes) {
                hybridBypassedToFallback = true
                releaseHybridVideoResources(skipMainPlayerRelease = false)
                filamentStatusTag = "SafeDowngrade($reason)"
                publishRuntimeDiag(force = true)
                if (isVisible && isInitialized) {
                    renderFrame()
                }
            }
        }
    }

    private fun releasePlayerOnMainFromAnyThread() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            releaseHybridVideoPlayerOnlyOnMain()
            return
        }
        val mainLatch = CountDownLatch(1)
        mainLooperHandler.post {
            try {
                releaseHybridVideoPlayerOnlyOnMain()
            } finally {
                mainLatch.countDown()
            }
        }
        try {
            mainLatch.await(1000, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
    }

    /**
     * Deadlock-free lease release called in MainActivity.onPause(), before Picker handoff,
     * and when Picker Engine hides: releases ExoPlayer on Main Looper FIRST (no Main<->GL deadlock!)
     * while preserving EGLContext so WallpaperService can reclaim MediaCodec immediately.
     */
    fun releaseHybridVideoForPause() {
        hybridSessionCounter.incrementAndGet()
        releasePlayerOnMainFromAnyThread()
        val h = glHandler ?: return
        val latch = CountDownLatch(1)
        h.post {
            try {
                if (useHybridVideoOes || hybridVideoSurfaceTexture != null || videoOesTexId != 0) {
                    releaseHybridVideoResources(skipMainPlayerRelease = true)
                    loadedVideoPathKey = ""
                }
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(900, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
    }

    private fun ensureVideoLeaseActiveIfNeededOnGlThread() {
        if (!isInitialized || !isVisible) return
        if ((localThemeMode != WallpaperPrefs.THEME_USER_VIDEO && !isCustomStudioVideoActive()) || forcePosterOrShaderFallback) return
        if (localTriggerOnlyVideoEnabled && !triggerVideoFsm.shouldHoldDecoderLease()) {
            // Trigger-Only Living Video is IDLE_SETTLED: keep MediaCodec released for strictly 0% idle decode!
            if (useHybridVideoOes || hybridVideoPlayer != null) {
                releaseHybridVideoResources(skipMainPlayerRelease = false)
            }
            return
        }
        val customVideoFile = if (isCustomStudioVideoActive()) {
            CustomStudioThemeStore.resolveVideoBgFile(context, localCustomStudioId)
        } else {
            null
        }
        val videoRel = WallpaperPrefs.resolveActiveVideoRelPath(
            themeMode = localThemeMode,
            effectiveCustomStudioId = localCustomStudioId,
            customStudioHasVideo = customVideoFile != null,
            localVideoRelPath = WallpaperPrefs.getLocalVideoPath(context)
        )
        val ownsLease = (MediaCodecLeaseGuard.getActiveOwner() == hybridOwnerTag) &&
            (hybridVideoPlayer != null) &&
            useHybridVideoOes &&
            videoRel.isNotEmpty() &&
            loadedVideoPathKey == videoRel
        if (ownsLease) {
            setHybridVideoPlaybackActive(true)
            return
        }
        val nowMs = SystemClock.uptimeMillis()
        if (useHybridVideoOes &&
            shouldReuseInFlightVideoSession(
                desiredVideoKey = videoRel,
                pendingVideoKey = hybridVideoInFlightKey,
                inFlightPending = hybridVideoInitInFlight,
                lastStartMs = lastHybridVideoInitUptimeMs,
                nowMs = nowMs
            )
        ) {
            return
        }
        val videoFile = customVideoFile
            ?: if (videoRel.isNotEmpty()) PatchAssetResolver.resolveLocalFile(context, videoRel) else null
        MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(context, forceNow = false)
        if (videoFile != null && progStageVideoOes != 0 && !MediaCodecLeaseGuard.shouldBlockHybridGl()) {
            forcePosterOrShaderFallback = false
            hybridBypassedToFallback = false
            releaseHybridVideoResources(skipMainPlayerRelease = false)
            initHybridVideoPlayer(Uri.fromFile(videoFile), videoFile, videoRel)
            loadedVideoPathKey = videoRel
        }
    }

    /**
     * Queue 9B-1 Trigger-Only Living Video: wakes MediaCodec for 1 smooth playback cycle on
     * unlock (ACTION_USER_PRESENT) or charger connect (ACTION_POWER_CONNECTED), then settles
     * gracefully back to poster/pre-blur with 0% idle decode burn.
     */
    fun triggerLivingVideoCycle(reason: String) {
        glHandler?.post {
            if (!isInitialized || !localTriggerOnlyVideoEnabled) return@post
            if (localThemeMode != WallpaperPrefs.THEME_USER_VIDEO && !isCustomStudioVideoActive()) return@post
            if (triggerVideoFsm.onTrigger(reason, SystemClock.uptimeMillis())) {
                triggerActiveBurstInternal()
                if (isVisible) {
                    ensureVideoLeaseActiveIfNeededOnGlThread()
                    syncRenderLoopForVisibilityOnGlThread()
                }
            }
        }
    }

    /**
     * Called by NiraWallpaperService / MainActivity on visibility resume or preview/picker lease release
     * to re-acquire video playback seamlessly even if our previous ExoPlayer was preempted.
     */
    fun reacquireHybridVideoIfNeeded() {
        glHandler?.post {
            if (!isInitialized || !isVisible) return@post
            refreshLocalSettingsOnGlThread()
            if (localThemeMode == WallpaperPrefs.THEME_USER_VIDEO || isCustomStudioVideoActive()) {
                ensureVideoLeaseActiveIfNeededOnGlThread()
                syncRenderLoopForVisibilityOnGlThread()
            }
        }
    }

    /**
     * Deadlock-free synchronous teardown: always releases ExoPlayer on Main Looper FIRST
     * before blocking on GL thread EGL cleanup.
     */
    fun stop() {
        hybridSessionCounter.incrementAndGet()
        isVisible = false
        releasePlayerOnMainFromAnyThread()
        val handler = glHandler
        val thread = glThread
        glHandler = null
        glThread = null
        if (handler != null && thread != null) {
            val latch = CountDownLatch(1)
            handler.post {
                handler.removeCallbacksAndMessages(null)
                val histSummary = frameHistogram.consumeSummaryAndReset(hybridOwnerTag)
                if (histSummary != null) {
                    BlackboxV2Store.recordFrameHistogram(context, histSummary)
                }
                isInitialized = false
                releaseGlAndEgl(skipMainPlayerRelease = true)
                latch.countDown()
            }
            try {
                latch.await(1800, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
            }
            thread.quitSafely()
        }
    }

    fun notifyTimeMinuteTick() {
        if (isVideoFastPassthroughActive) return
        motionBus.forceClockRefreshNow()
        glHandler?.post {
            if (isVisible && isInitialized) {
                depthClockRenderer?.markDirty()
                renderFrame()
            }
        }
    }

    fun getMotionBusDiagBadge(): String = motionBus.state.compactDiagBadge()

    private fun triggerChargeTransitionOnGlThread(isChargeIn: Boolean) {
        if (isVideoFastPassthroughActive) return
        motionBus.triggerChargingSurge(isChargeIn)
        triggerActiveBurstInternal()
        glHandler?.post {
            if (!isInitialized) return@post
            if (isChargeIn) {
                chargeScanDir = 1.0f
                chargeScanProgress = 0.0f
                WallpaperPrefs.setLastVfxEvent(context, "Charging Burst (3.0s Cyan)")
            } else {
                chargeScanDir = -1.0f
                chargeScanProgress = 1.0f
                WallpaperPrefs.setLastVfxEvent(context, "Unplug Cool-Off (1.0s)")
            }
            if (useFilament3D) {
                filamentRenderer?.triggerChargeEvent(isChargeIn)
            }
        }
    }

    private fun triggerActiveBurstInternal() {
        val now = SystemClock.uptimeMillis()
        lastActivityMs = now
        activeBurstUntilMs = now + ACTIVE_BURST_MS
    }

    private fun resolveAuraBackgroundCategoryOnGlThread(): String {
        val mixer = activeCustomMixer
        if (mixer != null && CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId)) {
            return when (mixer.backgroundType) {
                StudioLayerMixerSpec.BG_VIDEO_LOOP -> CharacterAuraFxSpec.BG_USER_VIDEO
                StudioLayerMixerSpec.BG_PROCEDURAL_GLSL -> CharacterAuraFxSpec.BG_PROCEDURAL_GLSL
                else -> CharacterAuraFxSpec.BG_CUSTOM_PHOTO
            }
        }
        if (isCustomStudioPhotoActive()) return CharacterAuraFxSpec.BG_CUSTOM_PHOTO
        return when (localThemeMode) {
            WallpaperPrefs.THEME_USER_VIDEO -> CharacterAuraFxSpec.BG_USER_VIDEO
            WallpaperPrefs.THEME_LIVE_SHADER -> CharacterAuraFxSpec.BG_PROCEDURAL_GLSL
            else -> CharacterAuraFxSpec.BG_CYBERLAB_STAGE
        }
    }

    private fun recomputeActiveFxSpecOnGlThread() {
        val spec = VideoViewportTransform.resolveLayerFxSpec(
            themeMode = localThemeMode,
            showCharacter = showCharacterLayer,
            videoHudOverlay = localVideoHudOverlay,
            characterId = activeCharacter.id
        )
        val mixer = activeCustomMixer
        activeFxSpec = if (mixer != null && CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId)) {
            val charVis = mixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
            val pedOn = mixer.auraPedestalEnabled
            val hudOn = mixer.hudEnergyBarEnabled
            val fastPass = mixer.hasVideoBackground() &&
                !charVis &&
                !pedOn &&
                !hudOn &&
                !mixer.depthClockEnabled &&
                !mixer.weatherFxEnabled &&
                mixer.proceduralFilterId == StudioProceduralGlslGenerator.FILTER_NONE
            spec.copy(
                characterVisible = charVis,
                pedestalFxEnabled = pedOn,
                stageRecessEnabled = false,
                hudAndBarEnabled = hudOn,
                isVideoFastPassthrough = fastPass,
                fxProfileId = "custom_studio_mixer_v2:${mixer.backgroundType.lowercase()}"
            )
        } else if (isCustomStudioPhotoActive()) {
            spec.copy(
                characterVisible = false,
                pedestalFxEnabled = false,
                stageRecessEnabled = false,
                hudAndBarEnabled = true,
                isVideoFastPassthrough = false,
                fxProfileId = "custom_studio_photo_v1"
            )
        } else {
            spec
        }
        val bgCategory = resolveAuraBackgroundCategoryOnGlThread()
        val mixerAllowsAura = mixer?.let { it.characterAuraFxEnabled && (it.auraPedestalEnabled || it.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D) } ?: true
        activeAuraResolution = CharacterAuraFxSpec.resolveDecoupled4Layer(
            backgroundCategory = bgCategory,
            characterVisible = activeFxSpec.characterVisible,
            auraSpec = activeCharAuraSpec,
            hasUserOverride = activeCharHasAuraOverride,
            mixerAllowsAura = mixerAllowsAura
        )
        val resolvedSpec = if (localCompanionEnabled && activeFxSpec.isVideoFastPassthrough) {
            activeFxSpec.copy(isVideoFastPassthrough = false)
        } else {
            activeFxSpec
        }
        activeFxSpec = resolvedSpec
        isVideoFastPassthroughActive = activeFxSpec.isVideoFastPassthrough
        fxSpecDirty = false
    }

    private fun isCustomStudioPackActive(): Boolean {
        return CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId) && activeCustomMixer != null
    }

    private fun isCustomStudioPhotoActive(): Boolean {
        val mixer = activeCustomMixer
        if (mixer != null && CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId)) {
            return mixer.backgroundType == StudioLayerMixerSpec.BG_STATIC_PHOTO
        }
        return localThemeMode != WallpaperPrefs.THEME_USER_VIDEO &&
            localThemeMode != WallpaperPrefs.THEME_LIVE_SHADER &&
            CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId)
    }

    private fun isCustomStudioProceduralActive(): Boolean {
        val mixer = activeCustomMixer
        return mixer != null &&
            CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId) &&
            mixer.hasProceduralBackground()
    }

    private fun isCustomStudioVideoActive(): Boolean {
        val mixer = activeCustomMixer
        return mixer != null &&
            CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId) &&
            mixer.hasVideoBackground()
    }

    private fun refreshLocalSettingsOnGlThread() {
        val overrides = previewOverrides
        localThemeMode = overrides?.themeMode ?: WallpaperPrefs.getActiveThemeMode(context)
        showCharacterLayer = overrides?.showCharacter
            ?: WallpaperPrefs.resolveShowCharacterForMode(context, localThemeMode)
        localVideoHudOverlay = overrides?.videoHudOverlay
            ?: WallpaperPrefs.isVideoHudOverlayEnabled(context)
        localCustomStudioId = WallpaperPrefs.resolveEffectiveCustomStudioId(
            overrideActiveThemeId = overrides?.activeThemeId,
            prefActiveThemeId = WallpaperPrefs.getActiveThemeId(context),
            prefCustomStudioId = WallpaperPrefs.getActiveCustomStudioId(context),
            prefActiveThemeSetId = WallpaperPrefs.getActiveThemeSetId(context)
        )
        val customRecord = if (CustomStudioThemeStore.isCustomStudioThemeId(localCustomStudioId)) {
            CustomStudioThemeStore.loadCustomPack(context, localCustomStudioId)
        } else {
            null
        }
        activeCustomMixer = customRecord?.mixerState?.sanitized()
        if (activeCustomMixer != null) {
            val m = activeCustomMixer!!
            activeCustomSeedParams = if (m.hasProceduralBackground()) {
                StudioProceduralGlslGenerator.computeSeedParams(
                    presetId = m.proceduralPresetId,
                    seed = m.proceduralSeed,
                    filterId = m.proceduralFilterId
                )
            } else {
                null
            }
            activeCustomVideoSpeed = m.videoConfig?.playbackSpeed ?: 1.0f
            activeCustomVideoLoopMode = m.videoConfig?.loopMode ?: StudioLayerMixerSpec.LOOP_STANDARD
            activeCustomPedestalIntensity = m.auraPedestalIntensity
            if (m.hasVideoBackground()) {
                localThemeMode = WallpaperPrefs.THEME_USER_VIDEO
            }
        } else {
            activeCustomSeedParams = null
            activeCustomVideoSpeed = 1.0f
            activeCustomVideoLoopMode = StudioLayerMixerSpec.LOOP_STANDARD
            activeCustomPedestalIntensity = 1.0f
        }
        localStudioCutoutEnabled = WallpaperPrefs.isStudioCutoutEnabled(context)
        localFpsProfile = WallpaperPrefs.getLocalFpsProfile(context)
        localGfxQuality = WallpaperPrefs.getDeviceGraphicsQuality(context)
        localParallaxEnabled = WallpaperPrefs.isParallaxEnabled(context)
        localGyroEnabled = WallpaperPrefs.isGyroParallaxEnabled(context)
        localGyroStrength = WallpaperPrefs.getGyroStrength(context)
        localEnable3dExperimental = WallpaperPrefs.is3dExperimentalEnabled(context)
        localStageRingDim = WallpaperPrefs.getStageRingDim(context)
        localAmoledDim = WallpaperPrefs.isAmoledDimEnabled(context)
        localStylePreset = WallpaperPrefs.getLocalStylePreset(context)
        localColorDriveMode = WallpaperPrefs.getColorDriveMode(context)
        localBatteryPaletteId = WallpaperPrefs.getBatteryPaletteId(context)
        BatteryAuraPalette.setActivePaletteId(localBatteryPaletteId)
        val activeThemeResolved = ThemeCatalog.getActiveTheme(context)
        localThemeAccentArgb = if (overrides != null) {
            if (CustomStudioThemeStore.isCustomStudioThemeId(overrides.activeThemeId)) {
                customRecord?.manifest?.sharedTokens?.primaryArgb
                    ?: activeThemeResolved.accentArgb
            } else {
                ThemeCatalog.listAllThemes(context)
                    .firstOrNull { item: ThemeBundleManifest -> item.themeId.equals(overrides.activeThemeId, ignoreCase = true) }
                    ?.accentArgb
                    ?: activeThemeResolved.accentArgb
            }
        } else {
            activeThemeResolved.accentArgb
        }
        ColorMoodCatalog.unpackRgb24ZeroGc(activeThemeResolved.secondaryArgb and 0x00FFFFFF, localThemeSecondaryRgb)
        localReadabilityScrim = WallpaperPrefs.getReadabilityScrimAlpha(context)
        localColorGradeIndex = ColorMoodCatalog.colorGradeToShaderIndex(WallpaperPrefs.getColorGradeMode(context))
        localTapFxIndex = VisualVarietyCore.tapFxToShaderIndex(WallpaperPrefs.getTapFxStyle(context))
        localChargeFxIndex = VisualVarietyCore.chargeFxToShaderIndex(WallpaperPrefs.getChargeFxStyle(context))
        localFxDensityLevel = WallpaperPrefs.getFxDensityLevel(context)
        localGyroInvert = WallpaperPrefs.isGyroInverted(context)
        localReduceMotionActive = gyroController?.isReduceMotionActiveNow() ?: false
        localDepthClockFontStyle = WallpaperPrefs.getDepthClockFontStyle(context)
        localDepthClock24Hour = WallpaperPrefs.isDepthClock24Hour(context)
        localDepthClockShowDate = WallpaperPrefs.isDepthClockShowDate(context)
        val prevTriggerOnly = localTriggerOnlyVideoEnabled
        localTriggerOnlyVideoEnabled = WallpaperPrefs.isTriggerOnlyVideoEnabled(context)
        triggerVideoFsm.configure(enabled = localTriggerOnlyVideoEnabled, startSettled = false)
        if (localTriggerOnlyVideoEnabled && !prevTriggerOnly) {
            triggerVideoFsm.onTrigger("ENABLED", SystemClock.uptimeMillis())
        }
        localWeatherFxEnabled = activeCustomMixer?.weatherFxEnabled ?: WallpaperPrefs.isWeatherFxEnabled(context)
        localQuickEcoActive = WallpaperPrefs.isQuickEcoModeActive(context)
        localDepthClockEnabled = activeCustomMixer?.depthClockEnabled ?: WallpaperPrefs.isDepthClockEnabled(context)
        localDepthClockStyle = WallpaperPrefs.getDepthClockStyle(context)
        localDepthClockScale = WallpaperPrefs.getDepthClockScale(context)
        activeThemeSet = if (customRecord != null) {
            customRecord.manifest
        } else {
            ThemeLaunchCatalogV357.getActiveThemeSet(context)
        }
        localHomeBlurEnabled = WallpaperPrefs.isHomeBlurEnabled(context)
        localLockClockMode = activeCustomMixer?.depthClockMode ?: WallpaperPrefs.getLockClockMode(context)
        localDepthClockYPct = activeCustomMixer?.depthClockYPct ?: WallpaperPrefs.getDepthClockYPct(context)
        localUseFahrenheit = TemperatureUnitHelper.isFahrenheit(context)
        activeWeatherSnapshot = WeatherStateStore.getCachedSnapshot(context)
        activeNightState = NightModeScheduler.evaluateNightState(context)
        lastNightEvalMs = SystemClock.uptimeMillis()
        if (!isPreviewMode && engineRoleHint != DualSceneController.ROLE_LOCK) {
            keyguardLockedLive = DualSceneController.isDeviceLockedNow(context)
            lastKeyguardCheckMs = lastNightEvalMs
        }
        activeDualScene = DualSceneController.resolveRenderParams(context, keyguardLockedLive, engineRoleHint)
        val activeCharIdForAura = activeCustomMixer?.takeIf {
            it.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
        }?.characterId ?: activeCharacter.id
        activeModularProfile = ModularCharacterRegistry.loadProfile(context, activeCharIdForAura)
        val resolvedAuraPair = ModularCharacterRegistry.resolveEffectiveAuraSpec(
            activeModularProfile,
            WallpaperPrefs.getCharAuraFxOverridesJson(context)
        )
        activeCharAuraSpec = resolvedAuraPair.first
        activeCharHasAuraOverride = resolvedAuraPair.second

        // Queue 5B Local-Only Mini Companion settings (0 MB GPU RAM when disabled)
        localCompanionEnabled = CompanionVaultRepository.isEnabled(context)
        localCompanionId = CompanionVaultRepository.getActiveCompanionId(context)
        localCompanionSizeMm = CompanionVaultRepository.getSizeMm(context)
        localCompanionHideOnLockScreen = CompanionVaultRepository.isHideOnLockScreen(context)
        val resetStamp = CompanionVaultRepository.getResetPositionStamp(context)
        configureCompanionViewportOnGlThread()
        if (resetStamp != 0L && resetStamp != lastAppliedCompanionResetStamp) {
            lastAppliedCompanionResetStamp = resetStamp
            companionPhysics.resetPositionToSafeFloorCenter()
            companionAnimator.reset()
        }
        if (isInitialized) {
            syncCompanionAtlasOnGlThread()
        }

        fxSpecDirty = true
        recomputeActiveFxSpecOnGlThread()
        if (!localParallaxEnabled) {
            filamentRenderer?.setTargetParallaxDeg(0f)
        }
    }

    private fun isCompanionSuppressedForLockScreen(): Boolean {
        if (!localCompanionHideOnLockScreen) return false
        return !isPreviewMode && (keyguardLockedLive || engineRoleHint == DualSceneController.ROLE_LOCK)
    }

    private fun configureCompanionViewportOnGlThread() {
        val dm = context.resources.displayMetrics
        val heightPx = CompanionPhysicsController.computePhysicalHeightPx(localCompanionSizeMm, dm)
        companionPhysics.configureViewport(
            widthPx = surfaceWidth,
            heightPx = surfaceHeight,
            density = dm.density,
            physicalHeightPx = heightPx
        )
    }

    private fun syncCompanionAtlasOnGlThread() {
        if (localCompanionEnabled) {
            companionRenderer.ensureAtlasLoaded(context, localCompanionId)
            companionAnimator.configureFromManifest(companionRenderer.getActiveManifest())
        } else {
            companionRenderer.releaseAtlasTexture()
            companionPhysics.setInteractive(false)
        }
    }

    private fun evaluateEffectiveAuraRgb(percent: Int, outRgb: FloatArray) {
        val hasMoodOverride = WallpaperPrefs.getColorMoodPresetId(context) != ColorMoodCatalog.MOOD_THEME_DEFAULT ||
            WallpaperPrefs.getCustomAccentPrimaryHex(context).isNotEmpty()
        if (!hasMoodOverride && localStylePreset == "royal_gold_25d" && localColorDriveMode == WallpaperPrefs.COLOR_DRIVE_THEME && !targetCharging) {
            val t = percent.coerceIn(0, 100) / 100f
            outRgb[0] = 0.961f * (0.76f + 0.24f * t)
            outRgb[1] = 0.722f * (0.66f + 0.34f * t)
            outRgb[2] = 0.180f * (0.60f + 0.40f * t)
        } else if (localColorDriveMode == WallpaperPrefs.COLOR_DRIVE_WEATHER && !targetCharging) {
            if (WeatherStateStore.isLiveCacheStale(context, activeWeatherSnapshot)) {
                // V3.4.1 6-Hour Stale Cache Guard: fall back cleanly to Battery/Theme color drive
                BatteryAuraPalette.resolveEffectiveRgb(
                    colorDriveMode = WallpaperPrefs.COLOR_DRIVE_BATTERY,
                    percent = percent,
                    isCharging = false,
                    themeAccentArgb = localThemeAccentArgb,
                    outRgb = outRgb,
                    paletteId = localBatteryPaletteId
                )
            } else {
                val weatherArgb = activeWeatherSnapshot.resolveWeatherAccentArgb()
                BatteryAuraPalette.resolveEffectiveRgb(
                    colorDriveMode = WallpaperPrefs.COLOR_DRIVE_THEME,
                    percent = percent,
                    isCharging = false,
                    themeAccentArgb = weatherArgb,
                    outRgb = outRgb,
                    paletteId = localBatteryPaletteId
                )
            }
        } else {
            BatteryAuraPalette.resolveEffectiveRgb(
                colorDriveMode = localColorDriveMode,
                percent = percent,
                isCharging = targetCharging,
                themeAccentArgb = localThemeAccentArgb,
                outRgb = outRgb,
                paletteId = localBatteryPaletteId
            )
        }
        // Apply Auto Night AMOLED 40% aura dimming & Dual-Scene aura scale
        val combinedScale = (activeNightState.auraScale * activeDualScene.auraBoost).coerceIn(0.35f, 1.45f)
        outRgb[0] = (outRgb[0] * combinedScale).coerceIn(0.0f, 1.0f)
        outRgb[1] = (outRgb[1] * combinedScale).coerceIn(0.0f, 1.0f)
        outRgb[2] = (outRgb[2] * combinedScale).coerceIn(0.0f, 1.0f)
    }

    private fun computeQualityScaleFactor(): Float {
        return when (localGfxQuality) {
            WallpaperPrefs.QUALITY_LOW -> 0.65f
            WallpaperPrefs.QUALITY_MEDIUM -> 0.80f
            else -> 1.00f
        }
    }

    private fun computeTargetFps(nowMs: Long): Int {
        pollThermalGuardIfNeeded(nowMs)
        val companionActiveNow = localCompanionEnabled && !isCompanionSuppressedForLockScreen()
        val companionRecFps = if (companionActiveNow) companionPhysics.recommendedFps(isVisible) else 0
        val companionNeedsSmooth60 = companionRecFps >= CompanionPhysicsController.FPS_ACTIVE
        val hasActiveVfx = activeAnimator.isGreetingActive() ||
            abs(chargeScanDir) > 0.1f ||
            tapAge < 1.0f ||
            motionBus.isBurstActive(nowMs) ||
            nowMs < activeBurstUntilMs ||
            companionNeedsSmooth60
        val gyroMoved = localGyroEnabled && (gyroController?.isRecentlyMoved(nowMs, IDLE_THROTTLE_MS) == true)
        val isIdle = !useHybridVideoOes && !hasActiveVfx && !gyroMoved && (nowMs - lastActivityMs) >= IDLE_THROTTLE_MS
        if (localQuickEcoActive) return 20
        val lowBatUnplugged = targetBatteryPercent < 20 && !targetCharging
        var resolved = LtpoFrameRateController.resolveGlTargetFps(
            fpsProfile = localFpsProfile,
            hwMaxHz = displayMaxHz,
            isIdle = isIdle,
            hasActiveBurst = hasActiveVfx,
            thermalThrottled = thermalThrottled,
            lowBatteryUnplugged = lowBatUnplugged
        )
        if (companionNeedsSmooth60 && !thermalThrottled && !lowBatUnplugged) {
            resolved = max(resolved, min(CompanionPhysicsController.FPS_ACTIVE, displayMaxHz))
        } else if (companionActiveNow && isIdle && companionRecFps == CompanionPhysicsController.FPS_SLEEP) {
            resolved = min(resolved, CompanionPhysicsController.FPS_SLEEP)
        }
        val cappedByNight = if (activeNightState.isNightActive) {
            resolved.coerceAtMost(NightModeScheduler.NIGHT_MAX_FPS_CAP)
        } else {
            resolved
        }
        return if (EmergencyMedicV2.isLayerShed(EmergencyMedicV2.SHED_CAP_FPS_30)) {
            cappedByNight.coerceAtMost(30)
        } else {
            cappedByNight
        }
    }

    private fun applyLtpoSurfaceRateIfChanged(desiredHz: Float) {
        if (abs(desiredHz - lastSurfaceFrameRateHz) < 1.0f) return
        lastSurfaceFrameRateHz = desiredHz
        val surf = activeSurfaceHolder?.surface ?: return
        LtpoFrameRateController.applySurfaceFrameRate(surf, desiredHz)
    }

    private fun pollThermalGuardIfNeeded(nowMs: Long) {
        if (nowMs - lastThermalPollMs < THERMAL_POLL_INTERVAL_MS) return
        lastThermalPollMs = nowMs
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val status = powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
                thermalThrottled = status >= PowerManager.THERMAL_STATUS_MODERATE
                val isSevere = status >= PowerManager.THERMAL_STATUS_SEVERE
                MediaCodecLeaseGuard.setThermalSevereDowngrade(context, isSevere)
                EmergencyMedicV2.applyThermalEphemeralMitigation(context, status)
                if (isSevere && useHybridVideoOes) {
                    releaseHybridVideoResources(skipMainPlayerRelease = false)
                    filamentStatusTag = "ThermalDowngrade(Poster/Stage)"
                }
                thermalLabel = when (status) {
                    PowerManager.THERMAL_STATUS_NONE -> "NORMAL"
                    PowerManager.THERMAL_STATUS_LIGHT -> "NORMAL"
                    PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE(30fps)"
                    PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE(Safe)"
                    PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL(Safe)"
                    else -> "GUARD(30fps)"
                }
            } catch (_: Exception) {
                thermalThrottled = false
                thermalLabel = "NORMAL"
            }
        } else {
            thermalThrottled = false
            thermalLabel = "NORMAL"
        }
        publishRuntimeDiag(force = false)
    }

    private fun publishRuntimeDiag(force: Boolean) {
        val nowMs = SystemClock.uptimeMillis()
        if (!force && nowMs - lastDiagPublishMs < 2500L) return
        lastDiagPublishMs = nowMs
        val idleTag = if (isVideoFastPassthroughActive && useHybridVideoOes) {
            "Video${hybridVideoClipFps.roundToInt().coerceIn(15, 120)}fps"
        } else if (lastAppliedTargetFps <= 20) {
            "Idle20"
        } else {
            "${lastAppliedTargetFps}fps"
        }
        val info = "$filamentStatusTag | FPS=$idleTag/$displayMaxHz($localFpsProfile) | Thermal=$thermalLabel"
        WallpaperPrefs.setLastEngineDiag(context, info)
        gyroController?.let { WallpaperPrefs.setLastGyroDiag(context, it.activeSensorLabel) }
    }

    private fun performPatchHotReloadOnGlThread() {
        reloadAssetsPending = false
        val newPatchTs = WallpaperPrefs.getActivePatchUpdatedAt(context)
        val patchChanged = (newPatchTs != lastLoadedPatchTs)
        lastLoadedPatchTs = newPatchTs
        tuning = PatchAssetResolver.resolveTuningOverrides(context)
        val prev3dExp = localEnable3dExperimental
        refreshLocalSettingsOnGlThread()

        val desiredStageAsset = WallpaperPrefs.getSelectedStageAsset(context)
        val customVideoFile = if (isCustomStudioVideoActive()) {
            CustomStudioThemeStore.resolveVideoBgFile(context, localCustomStudioId)
        } else {
            null
        }
        val desiredVideoRel = WallpaperPrefs.resolveActiveVideoRelPath(
            themeMode = localThemeMode,
            effectiveCustomStudioId = localCustomStudioId,
            customStudioHasVideo = customVideoFile != null,
            localVideoRelPath = WallpaperPrefs.getLocalVideoPath(context)
        )
        val wantHybridOes = ((localThemeMode == WallpaperPrefs.THEME_USER_VIDEO && desiredVideoRel.isNotEmpty()) || customVideoFile != null) &&
            !forcePosterOrShaderFallback
        val inFlightSameVideo = useHybridVideoOes && shouldReuseInFlightVideoSession(
            desiredVideoKey = desiredVideoRel,
            pendingVideoKey = hybridVideoInFlightKey,
            inFlightPending = hybridVideoInitInFlight,
            lastStartMs = lastHybridVideoInitUptimeMs,
            nowMs = SystemClock.uptimeMillis()
        )
        val ownsLeaseNow = inFlightSameVideo ||
            ((MediaCodecLeaseGuard.getActiveOwner() == hybridOwnerTag) && (hybridVideoPlayer != null))
        val stageNeedsReload = patchChanged ||
            texStage == 0 ||
            desiredStageAsset != loadedStageAssetKey ||
            localThemeMode != loadedThemeModeKey ||
            desiredVideoRel != loadedVideoPathKey ||
            localCustomStudioId != loadedCustomStudioIdKey ||
            (wantHybridOes && (!useHybridVideoOes || (isVisible && !ownsLeaseNow)) && !MediaCodecLeaseGuard.shouldBlockHybridGl()) ||
            (!wantHybridOes && useHybridVideoOes)
        if (stageNeedsReload) {
            loadStageTextureInternal()
        } else if (useHybridVideoOes) {
            filamentStatusTag = if (isCustomStudioVideoActive()) {
                "CustomVideoOES (Unit7 • ${activeCustomVideoLoopMode})"
            } else if (isVideoFastPassthroughActive) {
                "VideoFastOES (FrameDriven • Unit7)"
            } else {
                "HybridGL+VideoOES (2.5D Overlay • Unit7)"
            }
        }

        val desiredCharId = activeCustomMixer?.takeIf {
            it.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
        }?.characterId ?: WallpaperPrefs.getSelectedCharacterId(context)
        val charNeedsReload = patchChanged ||
            (texChar == 0 && !useFilament3D) ||
            !desiredCharId.equals(loadedCharacterIdKey, ignoreCase = true) ||
            prev3dExp != localEnable3dExperimental
        if (charNeedsReload) {
            loadCharacterEngineInternal(desiredCharId)
        }
        hudForceDirty = true
    }

    private fun initEgl(holder: SurfaceHolder): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] <= 0) {
            return false
        }
        eglConfig = configs[0]
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false

        val surfAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, holder, surfAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false

        GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES20.glClearColor(0.015f, 0.03f, 0.07f, 1.0f)
        return true
    }

    private fun initGlResources(characterId: String) {
        progStage = compileProgram("STAGE", GlShaderLib.QUAD_VERT, GlShaderLib.STAGE_FRAG)
        progStageVideoOes = compileProgram("STAGE_VIDEO_OES", GlShaderLib.QUAD_VERT, GlShaderLib.STAGE_VIDEO_OES_FRAG)
        progPedestal = compileProgram("PEDESTAL", GlShaderLib.QUAD_VERT, GlShaderLib.PEDESTAL_FRAG)
        progPedestalFront = compileProgram("PEDESTAL_FRONT", GlShaderLib.QUAD_VERT, GlShaderLib.PEDESTAL_FRONT_FRAG)
        progCharacter = compileProgram("CHARACTER", GlShaderLib.QUAD_VERT, GlShaderLib.CHARACTER_FRAG)
        progOesChar = compileProgram("OES_CHAR", GlShaderLib.QUAD_VERT, GlShaderLib.OES_CHAR_FRAG)
        progWeatherFx = compileProgram("WEATHER_FX", GlShaderLib.QUAD_VERT, GlShaderLib.WEATHER_FX_FRAG)
        progHud = compileProgram("HOLO_HUD", GlShaderLib.QUAD_VERT, GlShaderLib.HOLO_HUD_FRAG)
        progBar = compileProgram("ENERGY_BAR", GlShaderLib.QUAD_VERT, GlShaderLib.ENERGY_BAR_FRAG)
        progStudioCutout = compileProgram("STUDIO_CUTOUT", GlShaderLib.QUAD_VERT, GlShaderLib.STUDIO_CUTOUT_FRAG)
        progStudioProceduralBg = compileProgram("STUDIO_PROC_BG", GlShaderLib.QUAD_VERT, GlShaderLib.STUDIO_PROCEDURAL_BG_FRAG)
        progCharAuraFx = compileProgram("CHAR_AURA_FX", GlShaderLib.QUAD_VERT, GlShaderLib.CHARACTER_AURA_FX_FRAG)

        texDummyTransparent = create1x1TransparentTexture()
        lastLoadedPatchTs = WallpaperPrefs.getActivePatchUpdatedAt(context)
        tuning = PatchAssetResolver.resolveTuningOverrides(context)
        loadStageTextureInternal()
        loadCharacterEngineInternal(characterId)

        val hr = HudBitmapRenderer()
        hudRenderer = hr
        hr.updateIfNeeded(targetBatteryPercent, targetCharging, "")
        texHud = uploadPremultipliedTexture(hr.bitmap, generateMipmap = false)

        val dcr = DepthClockTypographyRenderer()
        depthClockRenderer = dcr
        val ms = motionBus.updateFrame(
            dtSec = 0.016f,
            nowUptimeMs = SystemClock.uptimeMillis(),
            batteryPercent = targetBatteryPercent,
            isCharging = targetCharging,
            weatherSnapshot = activeWeatherSnapshot,
            weatherFxEnabled = localWeatherFxEnabled,
            nightActive = activeNightState.isNightActive
        )
        dcr.updateIfNeeded(
            hour24 = ms.hour24,
            minute = ms.minute,
            is24Hour = localDepthClock24Hour,
            dateShort = ms.dateShortFormatted,
            showDate = localDepthClockShowDate,
            frameStyle = localDepthClockStyle,
            fontStyle = localDepthClockFontStyle,
            compactInfo = ""
        )
        texDepthClock = uploadPremultipliedTexture(dcr.bitmap, generateMipmap = false)

        // Queue 5B Mini Companion: configure viewport; skip GL atlas allocation completely when OFF (0 MB GPU RAM)
        configureCompanionViewportOnGlThread()
        companionAnimator.reset()
        if (localCompanionEnabled) {
            companionRenderer.ensureAtlasLoaded(context, localCompanionId)
            companionAnimator.configureFromManifest(companionRenderer.getActiveManifest())
        }
    }

    /**
     * V3.3.1 Non-Throwing GLSL Compiler & Linker:
     * Captures glGetShaderInfoLog() / glGetProgramInfoLog() into BlackboxRecorder on error
     * and returns 0 cleanly so caller falls back to Poster WebP -> cyberlab_calm without crashing.
     */
    private fun compileProgram(label: String, vertSrc: String, fragSrc: String): Int {
        val vs = compileShader("${label}_VS", GLES20.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader("${label}_FS", GLES20.GL_FRAGMENT_SHADER, fragSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            val linkLog = try { GLES20.glGetProgramInfoLog(prog) } catch (_: Throwable) { "link_err" }
            BlackboxRecorder.recordEvent(
                context = context,
                tag = "GlShader",
                event = "PROGRAM_LINK_FAIL",
                enginePath = label,
                detail = linkLog
            )
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(label: String, type: Int, src: String): Int {
        val sh = GLES20.glCreateShader(type)
        if (sh == 0) return 0
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        val status = IntArray(1)
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val infoLog = try { GLES20.glGetShaderInfoLog(sh) } catch (_: Throwable) { "compile_err" }
            BlackboxRecorder.recordEvent(
                context = context,
                tag = "GlShader",
                event = "SHADER_COMPILE_FAIL",
                enginePath = label,
                detail = infoLog
            )
            GLES20.glDeleteShader(sh)
            return 0
        }
        return sh
    }

    private fun deleteTextureSafe(texId: Int): Int {
        if (texId != 0) {
            deleteTexBuf[0] = texId
            GLES20.glDeleteTextures(1, deleteTexBuf, 0)
        }
        return 0
    }

    private fun loadStageTextureInternal() {
        releaseHybridVideoResources(skipMainPlayerRelease = false)
        texStage = deleteTextureSafe(texStage)
        texCustomStudioCutout = deleteTextureSafe(texCustomStudioCutout)
        val stagePath = WallpaperPrefs.getSelectedStageAsset(context)
        activeStage = StageManifest.loadForStageAsset(context, stagePath)

        hybridBypassedToFallback = false
        // Queue 4B Local-Only Custom Video Studio Fast-Load Path (100% Offline, Unit 7 OES + poster.webp + home_bg_blur.png)
        if (isCustomStudioVideoActive()) {
            texStageBlurred = deleteTextureSafe(texStageBlurred)
            val posterFile = CustomStudioThemeStore.resolvePosterWebpFile(context, localCustomStudioId)
            val posterBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(posterFile, maxDim = 1600)
            if (posterBmp != null) {
                stageImgW = posterBmp.width.coerceAtLeast(1)
                stageImgH = posterBmp.height.coerceAtLeast(1)
                texStage = uploadPremultipliedTexture(posterBmp, generateMipmap = true)
                val blurBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(
                    CustomStudioThemeStore.resolveHomeBlurFile(context, localCustomStudioId),
                    maxDim = 960
                ) ?: buildPreBlurredStageBitmap(posterBmp, activeThemeSet.homeScreen.blurRadius)
                if (blurBmp != null) {
                    texStageBlurred = uploadPremultipliedTexture(blurBmp, generateMipmap = false)
                    if (!blurBmp.isRecycled) blurBmp.recycle()
                }
                if (!posterBmp.isRecycled) posterBmp.recycle()
            } else {
                val fallbackBmp = CharacterBitmapLoader.loadStageBitmap(context, stagePath)
                stageImgW = fallbackBmp.width.coerceAtLeast(1)
                stageImgH = fallbackBmp.height.coerceAtLeast(1)
                texStage = uploadPremultipliedTexture(fallbackBmp, generateMipmap = true)
                CharacterBitmapLoader.recycleIfUncached(fallbackBmp)
            }
            val customVideoFile = CustomStudioThemeStore.resolveVideoBgFile(context, localCustomStudioId)
            val customVideoKey = "custom_studio/$localCustomStudioId/${CustomStudioThemeStore.FILE_VIDEO_BG}"
            MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(context, forceNow = false)
            val blockedByGuard = MediaCodecLeaseGuard.shouldBlockHybridGl() ||
                EmergencyMedicV2.isLayerShed(EmergencyMedicV2.SHED_VIDEO_OES)
            if (!forcePosterOrShaderFallback && !blockedByGuard && customVideoFile != null && progStageVideoOes != 0) {
                initHybridVideoPlayer(Uri.fromFile(customVideoFile), customVideoFile, customVideoKey)
                filamentStatusTag = "CustomVideoOES (Unit7 • $activeCustomVideoLoopMode)"
            } else {
                hybridBypassedToFallback = true
                filamentStatusTag = "CustomVideoPosterFallback"
            }
            loadedStageAssetKey = stagePath
            loadedThemeModeKey = localThemeMode
            loadedVideoPathKey = customVideoKey
            loadedCustomStudioIdKey = localCustomStudioId
            return
        }

        // Queue 4B Local-Only Procedural GLSL Studio Fast-Load Path (0 Texture Samplers + Pre-Baked Poster Fallback)
        if (isCustomStudioProceduralActive()) {
            texStageBlurred = deleteTextureSafe(texStageBlurred)
            val lockBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(
                CustomStudioThemeStore.resolveLockBgFile(context, localCustomStudioId),
                maxDim = 960
            )
            if (lockBmp != null) {
                stageImgW = lockBmp.width.coerceAtLeast(1)
                stageImgH = lockBmp.height.coerceAtLeast(1)
                texStage = uploadPremultipliedTexture(lockBmp, generateMipmap = false)
                val blurBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(
                    CustomStudioThemeStore.resolveHomeBlurFile(context, localCustomStudioId),
                    maxDim = 540
                )
                if (blurBmp != null) {
                    texStageBlurred = uploadPremultipliedTexture(blurBmp, generateMipmap = false)
                    if (!blurBmp.isRecycled) blurBmp.recycle()
                }
                if (!lockBmp.isRecycled) lockBmp.recycle()
            } else {
                val fallbackBmp = CharacterBitmapLoader.loadStageBitmap(context, stagePath)
                stageImgW = fallbackBmp.width.coerceAtLeast(1)
                stageImgH = fallbackBmp.height.coerceAtLeast(1)
                texStage = uploadPremultipliedTexture(fallbackBmp, generateMipmap = false)
                CharacterBitmapLoader.recycleIfUncached(fallbackBmp)
            }
            loadedStageAssetKey = stagePath
            loadedThemeModeKey = localThemeMode
            loadedVideoPathKey = ""
            loadedCustomStudioIdKey = localCustomStudioId
            filamentStatusTag = "CustomGLSL (0 Samplers • ${activeCustomSeedParams?.presetId ?: "GRID"})"
            return
        }

        // Queue 4A Local-Only Photo Studio Fast-Load Path (100% Offline, <= 2 Texture Samplers)
        if (isCustomStudioPhotoActive()) {
            texStageBlurred = deleteTextureSafe(texStageBlurred)
            val lockBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(
                CustomStudioThemeStore.resolveLockBgFile(context, localCustomStudioId),
                maxDim = 1600
            )
            if (lockBmp != null) {
                stageImgW = lockBmp.width.coerceAtLeast(1)
                stageImgH = lockBmp.height.coerceAtLeast(1)
                texStage = uploadPremultipliedTexture(lockBmp, generateMipmap = true)
                val blurBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(
                    CustomStudioThemeStore.resolveHomeBlurFile(context, localCustomStudioId),
                    maxDim = 960
                ) ?: buildPreBlurredStageBitmap(lockBmp, activeThemeSet.homeScreen.blurRadius)
                if (blurBmp != null) {
                    texStageBlurred = uploadPremultipliedTexture(blurBmp, generateMipmap = false)
                    if (!blurBmp.isRecycled) blurBmp.recycle()
                }
                val wantCutout = activeCustomMixer?.let { it.subjectMode == StudioLayerMixerSpec.SUBJECT_CUSTOM_CUTOUT }
                    ?: localStudioCutoutEnabled
                if (wantCutout) {
                    val cutoutBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(
                        CustomStudioThemeStore.resolveCutoutFgFile(context, localCustomStudioId),
                        maxDim = 1600
                    )
                    if (cutoutBmp != null) {
                        texCustomStudioCutout = uploadStraightAlphaTexture(cutoutBmp)
                        if (!cutoutBmp.isRecycled) cutoutBmp.recycle()
                    }
                }
                if (!lockBmp.isRecycled) lockBmp.recycle()
                loadedStageAssetKey = stagePath
                loadedThemeModeKey = localThemeMode
                loadedVideoPathKey = ""
                loadedCustomStudioIdKey = localCustomStudioId
                filamentStatusTag = if (texCustomStudioCutout != 0) "PhotoStudio (Cutout+Depth)" else "PhotoStudio (9:16 Blur)"
                return
            }
        }
        // 3-Tier Auto-Fallback Chain for User Video Mode:
        //   Tier 1: Frame-Driven Fast Path / Hybrid Video OES on Unit 7 (0ms Poster-First until frame 0)
        //   Tier 2: Center-Cropped Poster WebP thumbnail (if present in nira_vault)
        //   Tier 3: Guaranteed GLSL Stage Shader (cyberlab_calm.png)
        var effectiveStageAssetPath = stagePath
        var activeVideoRel = ""
        if (localThemeMode == WallpaperPrefs.THEME_USER_VIDEO) {
            val posterRel = WallpaperPrefs.getLocalVideoPosterPath(context)
            if (posterRel.isNotEmpty() && PatchAssetResolver.resolveLocalFile(context, posterRel) != null) {
                effectiveStageAssetPath = posterRel
            }
            val videoRel = WallpaperPrefs.getLocalVideoPath(context)
            activeVideoRel = videoRel
            val videoFile = if (videoRel.isNotEmpty()) PatchAssetResolver.resolveLocalFile(context, videoRel) else null
            MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(context, forceNow = false)
            val preFlight = EmergencyMedicV2.evaluatePreFlight(
                context = context,
                desiredMode = localThemeMode,
                desiredOwner = hybridOwnerTag,
                videoRelPath = videoRel
            )
            val blockedByGuard = MediaCodecLeaseGuard.shouldBlockHybridGl() ||
                EmergencyMedicV2.isLayerShed(EmergencyMedicV2.SHED_VIDEO_OES) ||
                preFlight.verdict == EmergencyMedicV2.PreFlightVerdict.FALLBACK_SAFE_STAGE ||
                (preFlight.verdict == EmergencyMedicV2.PreFlightVerdict.DOWNSCALE_EPHEMERAL &&
                    (preFlight.recommendedShedMask and EmergencyMedicV2.SHED_VIDEO_OES) != 0)
            val triggerDeferred = localTriggerOnlyVideoEnabled && !triggerVideoFsm.shouldHoldDecoderLease()
            if (!forcePosterOrShaderFallback && !blockedByGuard && !triggerDeferred && videoFile != null && progStageVideoOes != 0) {
                initHybridVideoPlayer(Uri.fromFile(videoFile), videoFile, videoRel)
            } else if (triggerDeferred) {
                filamentStatusTag = "TriggerVideoSettled(0%Decode)"
            } else if (videoFile != null && (forcePosterOrShaderFallback || progStageVideoOes == 0 || blockedByGuard)) {
                hybridBypassedToFallback = true
                val why = when {
                    progStageVideoOes == 0 -> "OES_SHADER_UNAVAILABLE"
                    preFlight.verdict != EmergencyMedicV2.PreFlightVerdict.PROCEED -> preFlight.reasonCode
                    blockedByGuard -> MediaCodecLeaseGuard.getBreakerStatusLabel()
                    else -> "FORCED_FALLBACK"
                }
                filamentStatusTag = "PosterFallback($why)"
                BlackboxRecorder.recordEvent(
                    context = context,
                    tag = "HybridGL",
                    event = "HYBRID_OES_BYPASSED_FALLBACK",
                    enginePath = hybridOwnerTag,
                    detail = why
                )
            }
        }

        texStageBlurred = deleteTextureSafe(texStageBlurred)
        val stageBmp = CharacterBitmapLoader.loadStageBitmap(context, effectiveStageAssetPath)
        stageImgW = stageBmp.width.coerceAtLeast(1)
        stageImgH = stageBmp.height.coerceAtLeast(1)
        texStage = uploadPremultipliedTexture(stageBmp, generateMipmap = true)
        val preBlurBmp = buildPreBlurredStageBitmap(stageBmp, activeThemeSet.homeScreen.blurRadius)
        if (preBlurBmp != null) {
            texStageBlurred = uploadPremultipliedTexture(preBlurBmp, generateMipmap = false)
            if (!preBlurBmp.isRecycled) preBlurBmp.recycle()
        }
        CharacterBitmapLoader.recycleIfUncached(stageBmp)
        loadedStageAssetKey = stagePath
        loadedThemeModeKey = localThemeMode
        loadedVideoPathKey = activeVideoRel
        loadedCustomStudioIdKey = localCustomStudioId
    }

    /**
     * V3.5.4 Universal Video OES Initializer (Frame-Driven Fast Path & Hybrid GL):
     * - Allocates GL_TEXTURE_EXTERNAL_OES strictly on Unit 7 (GL_TEXTURE7) on GLThread.
     * - Probes/loads cached video metadata (W/H/rotation/FPS) for instant frame-0 Center-Crop parity.
     * - Disables Audio & Text tracks + enables MediaCodec decoder fallback (zero AudioFocus disruption).
     * - Degrades gracefully to Center-Cropped poster.webp on PlaybackException without false TIER_C_ROLLBACK_RESCUE.
     */
    private fun initHybridVideoPlayer(videoUri: Uri, videoFile: File? = null, videoKey: String = "") {
        var probedMeta = WallpaperPrefs.getLocalVideoMetadata(context)
        if (!probedMeta.isValid && videoFile != null && videoFile.isFile) {
            probedMeta = VideoViewportTransform.probeVideoMetadata(videoFile)
            if (probedMeta.isValid) {
                WallpaperPrefs.setLocalVideoMetadata(context, probedMeta)
            }
        }
        hybridVideoProbedMeta = probedMeta
        hybridVideoPar = 1.0f
        hybridVideoUnappliedRotDeg = 0
        hybridVideoClipFps = if (probedMeta.fps in 12f..120f) probedMeta.fps else 30f
        if (probedMeta.isValid) {
            hybridVideoCodedW = probedMeta.width.coerceAtLeast(64)
            hybridVideoCodedH = probedMeta.height.coerceAtLeast(64)
            hybridVideoDisplayW = probedMeta.displayWidth().coerceAtLeast(64).toFloat()
            hybridVideoDisplayH = probedMeta.displayHeight().coerceAtLeast(64).toFloat()
        } else {
            hybridVideoCodedW = 1080
            hybridVideoCodedH = 1920
            hybridVideoDisplayW = 1080f
            hybridVideoDisplayH = 1920f
        }

        val texId = createExternalOesTexture(VIDEO_OES_TEX_UNIT_INDEX)
        if (texId == 0) return
        val sessionToken = hybridSessionCounter.incrementAndGet()
        videoOesTexId = texId
        try {
            val st = SurfaceTexture(texId)
            st.setDefaultBufferSize(hybridVideoCodedW.coerceAtLeast(64), hybridVideoCodedH.coerceAtLeast(64))
            val targetHandler = glHandler
            val frameListener = SurfaceTexture.OnFrameAvailableListener { _: SurfaceTexture ->
                hybridVideoFrameAvailable.set(true)
                if (isVisible && isInitialized && hybridFrameWakePending.compareAndSet(false, true)) {
                    glHandler?.post(hybridWakeRenderRunnable)
                }
            }
            if (targetHandler != null) {
                st.setOnFrameAvailableListener(frameListener, targetHandler)
            } else {
                st.setOnFrameAvailableListener(frameListener)
            }
            hybridVideoSurfaceTexture = st
            val surf = Surface(st)
            hybridVideoSurface = surf
            useHybridVideoOes = true
            hybridBypassedToFallback = false
            hybridVideoInitInFlight = true
            hybridVideoInFlightKey = videoKey.ifBlank { videoFile?.name.orEmpty() }
            lastHybridVideoInitUptimeMs = SystemClock.uptimeMillis()
            hybridVideoFrameAvailable.set(false)
            hybridVideoFirstFrameReady.set(false)
            Matrix.setIdentityM(hybridVideoRawTexMatrix, 0)
            Matrix.setIdentityM(hybridVideoTexMatrix, 0)
            filamentStatusTag = if (isVideoFastPassthroughActive) {
                "VideoFastOES (FrameDriven • Unit7)"
            } else {
                "HybridGL+VideoOES (2.5D Overlay • Unit7)"
            }

            mainLooperHandler.post {
                if (hybridSessionCounter.get() != sessionToken || !surf.isValid) {
                    if (hybridSessionCounter.get() == sessionToken) {
                        hybridVideoInitInFlight = false
                    }
                    return@post
                }
                try {
                    val appCtx = context.applicationContext
                    val player = MediaCodecLeaseGuard.acquirePlayerOnMain(hybridOwnerTag) {
                        val loadControl = DefaultLoadControl.Builder()
                            .setBufferDurationsMs(1500, 3500, 500, 1000)
                            .setPrioritizeTimeOverSizeThresholds(true)
                            .build()
                        val renderersFactory = DefaultRenderersFactory(appCtx)
                            .setEnableDecoderFallback(true)
                        ExoPlayer.Builder(appCtx, renderersFactory)
                            .setLoadControl(loadControl)
                            .build()
                    }
                    val isStale = hybridSessionCounter.get() != sessionToken
                    val surfValidNow = surf.isValid
                    if (player == null || isStale || !surfValidNow) {
                        val abortDetail = "playerNull=${player == null} staleSession=$isStale surfValid=$surfValidNow lease=${MediaCodecLeaseGuard.getActiveOwner()}"
                        BlackboxRecorder.recordEvent(
                            context = context,
                            tag = "HybridGL",
                            event = "HYBRID_LEASE_ABORT",
                            enginePath = hybridOwnerTag,
                            detail = abortDetail
                        )
                        if (player != null) {
                            MediaCodecLeaseGuard.releasePlayer(hybridOwnerTag, "STALE_SESSION_ABORT")
                        }
                        if (!isStale) {
                            // Only mark fallback when THIS active session genuinely failed (never clobber a newer session!)
                            hybridVideoInitInFlight = false
                            useHybridVideoOes = false
                            hybridBypassedToFallback = true
                        }
                        return@post
                    }
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    player.repeatMode = if (localTriggerOnlyVideoEnabled) {
                        Player.REPEAT_MODE_OFF
                    } else {
                        Player.REPEAT_MODE_ONE
                    }
                    player.volume = 0f
                    val targetSpeed = StudioLayerMixerSpec.clampPlaybackSpeed(activeCustomVideoSpeed)
                    if (abs(targetSpeed - 1.0f) > 0.01f) {
                        player.setPlaybackSpeed(targetSpeed)
                    }
                    player.addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED &&
                                localTriggerOnlyVideoEnabled &&
                                hybridSessionCounter.get() == sessionToken
                            ) {
                                glHandler?.post {
                                    if (hybridSessionCounter.get() == sessionToken && triggerVideoFsm.onVideoCycleEnded()) {
                                        // Release MediaCodec lease cleanly so idle decode power is strictly 0%
                                        releaseHybridVideoResources(skipMainPlayerRelease = false)
                                        filamentStatusTag = "TriggerVideoSettled(0%Decode)"
                                        if (isVisible && isInitialized) {
                                            syncRenderLoopForVisibilityOnGlThread()
                                        }
                                    }
                                }
                            }
                        }

                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            if (videoSize.width > 0 && videoSize.height > 0) {
                                val fmtFps = player.videoFormat?.frameRate ?: -1f
                                if (fmtFps in 12f..120f) {
                                    hybridVideoClipFps = fmtFps
                                }
                                val codedW = videoSize.width
                                val codedH = videoSize.height
                                val par = videoSize.pixelWidthHeightRatio
                                val unappliedRot = VideoViewportTransform.normalizeRotation(videoSize.unappliedRotationDegrees)
                                glHandler?.post {
                                    if (hybridSessionCounter.get() != sessionToken) return@post
                                    hybridVideoCodedW = codedW
                                    hybridVideoCodedH = codedH
                                    hybridVideoPar = par
                                    hybridVideoUnappliedRotDeg = unappliedRot
                                    VideoViewportTransform.resolveEffectiveDisplaySize(
                                        codedWidth = codedW,
                                        codedHeight = codedH,
                                        pixelWidthHeightRatio = par,
                                        unappliedRotationDegrees = unappliedRot,
                                        probed = hybridVideoProbedMeta,
                                        surfaceTexMatrix = hybridVideoRawTexMatrix,
                                        outSize = resolvedVideoSizeBuf
                                    )
                                    hybridVideoDisplayW = resolvedVideoSizeBuf[0]
                                    hybridVideoDisplayH = resolvedVideoSizeBuf[1]
                                    try {
                                        hybridVideoSurfaceTexture?.setDefaultBufferSize(codedW, codedH)
                                    } catch (_: Throwable) {
                                    }
                                    if (isVisible && isInitialized) {
                                        renderFrame()
                                        if (isVideoFastPassthroughActive) {
                                            applyVideoFastLtpoFrameRate()
                                        }
                                    }
                                }
                            }
                        }

                        override fun onRenderedFirstFrame() {
                            if (hybridSessionCounter.get() != sessionToken) return
                            if (isVideoFastPassthroughActive) {
                                SafeModeStateGuard.promotePendingToLkg(context)
                            }
                            EmergencyMedicV2.notifyRecoveryHealthy(context, "VIDEO_PLAY_OK")
                            glHandler?.post {
                                if (isVisible && isInitialized && hybridSessionCounter.get() == sessionToken) {
                                    renderFrame()
                                    if (isVideoFastPassthroughActive) {
                                        applyVideoFastLtpoFrameRate()
                                    }
                                }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            val codeName = error.errorCodeName
                            val incidentCode = EmergencyMedicV2.classifyIncident(
                                failStage = EmergencyMedicV2.FailStage.VIDEO_DECODE,
                                throwable = error,
                                errorCodeName = codeName
                            )
                            val activeSamplerCount = computeCurrentActiveSamplerCount()
                            BlackboxRecorder.recordEvent(
                                context = context,
                                tag = "UniversalVideo",
                                event = "VIDEO_PLAYBACK_FALLBACK",
                                enginePath = hybridOwnerTag,
                                detail = "code=$codeName fp=${incidentCode.code}"
                            )
                            // Graceful poster.webp fallback WITHOUT tripping SafeMode TIER_C_ROLLBACK_RESCUE!
                            hybridVideoInitInFlight = false
                            useHybridVideoOes = false
                            hybridBypassedToFallback = true
                            hybridVideoFirstFrameReady.set(false)
                            filamentStatusTag = "PosterFallback($codeName)"
                            releaseHybridVideoPlayerOnlyOnMain()
                            EmergencyMedicV2.handleIncident(
                                context = context,
                                code = incidentCode,
                                failStage = EmergencyMedicV2.FailStage.VIDEO_DECODE,
                                fromMode = localThemeMode,
                                toMode = localThemeMode,
                                eglErr = "0x3000",
                                glErr = "0x0",
                                activeSamplers = activeSamplerCount,
                                battPct = targetBatteryPercent,
                                exceptionClass = codeName,
                                onSoftHandoffRebind = if (incidentCode == EmergencyMedicV2.IncidentCode.MEDIA_UNSUPPORTED) {
                                    null
                                } else {
                                    {
                                        if (!isPreviewMode && isVisible && isInitialized) {
                                            reacquireHybridVideoIfNeeded()
                                        }
                                    }
                                }
                            )
                            glHandler?.post {
                                if (isVisible && isInitialized) {
                                    renderFrame()
                                    publishRuntimeDiag(force = true)
                                }
                            }
                        }
                    })
                    hybridVideoPlayer = player
                    hybridVideoInitInFlight = false
                    player.setVideoSurface(surf)
                    player.setMediaItem(MediaItem.fromUri(videoUri))
                    player.prepare()
                    val visibleNow = isVisible
                    player.playWhenReady = visibleNow
                    if (visibleNow) {
                        player.play()
                    }
                } catch (t: Throwable) {
                    BlackboxRecorder.recordEvent(
                        context = context,
                        tag = "UniversalVideo",
                        event = "VIDEO_INIT_FALLBACK",
                        enginePath = hybridOwnerTag,
                        throwable = t
                    )
                    if (hybridSessionCounter.get() == sessionToken) {
                        hybridVideoInitInFlight = false
                        useHybridVideoOes = false
                        hybridBypassedToFallback = true
                        filamentStatusTag = "PosterFallback(${t.javaClass.simpleName})"
                    }
                    releaseHybridVideoPlayerOnlyOnMain()
                    glHandler?.post {
                        if (isVisible && isInitialized) {
                            renderFrame()
                            publishRuntimeDiag(force = true)
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(
                context = context,
                tag = "UniversalVideo",
                event = "OES_SURFACE_FALLBACK",
                enginePath = hybridOwnerTag,
                throwable = t
            )
            releaseHybridVideoResources(skipMainPlayerRelease = false)
        }
    }

    private fun setHybridVideoPlaybackActive(active: Boolean) {
        if (!useHybridVideoOes) return
        val sessionToken = hybridSessionCounter.get()
        mainLooperHandler.post {
            if (hybridSessionCounter.get() != sessionToken) return@post
            val p = hybridVideoPlayer ?: return@post
            try {
                if (active) {
                    if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                        p.prepare()
                    }
                    p.playWhenReady = true
                    p.play()
                } else {
                    p.playWhenReady = false
                    p.pause()
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun releaseHybridVideoPlayerOnlyOnMain() {
        val p = hybridVideoPlayer
        hybridVideoPlayer = null
        try {
            if (p != null) {
                try { p.playWhenReady = false } catch (_: Throwable) { }
                try { p.stop() } catch (_: Throwable) { }
                try { p.clearVideoSurface() } catch (_: Throwable) { }
            }
        } finally {
            MediaCodecLeaseGuard.releasePlayer(hybridOwnerTag, "HYBRID_GL_RELEASE")
        }
    }

    private fun releaseHybridVideoResources(skipMainPlayerRelease: Boolean = false) {
        hybridSessionCounter.incrementAndGet()
        hybridVideoInitInFlight = false
        hybridVideoInFlightKey = ""
        useHybridVideoOes = false
        hybridVideoFrameAvailable.set(false)
        hybridVideoFirstFrameReady.set(false)
        hybridFrameWakePending.set(false)
        if (!skipMainPlayerRelease) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                releaseHybridVideoPlayerOnlyOnMain()
            } else {
                val latch = CountDownLatch(1)
                mainLooperHandler.post {
                    try {
                        releaseHybridVideoPlayerOnlyOnMain()
                    } finally {
                        latch.countDown()
                    }
                }
                try { latch.await(1200, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { }
            }
        }
        try { hybridVideoSurface?.release() } catch (_: Throwable) { }
        hybridVideoSurface = null
        try { hybridVideoSurfaceTexture?.setOnFrameAvailableListener(null) } catch (_: Throwable) { }
        try { hybridVideoSurfaceTexture?.release() } catch (_: Throwable) { }
        hybridVideoSurfaceTexture = null
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + VIDEO_OES_TEX_UNIT_INDEX)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            videoOesTexId = deleteTextureSafe(videoOesTexId)
        } else {
            videoOesTexId = 0
        }
    }

    private fun loadCharacterEngineInternal(characterId: String) {
        val manifest = CharacterRegistry.getCharacter(context, characterId)
        activeCharacter = manifest
        activeAnimator = CharacterAnimatorFactory.create(manifest)
        activeModularProfile = ModularCharacterRegistry.loadProfile(context, manifest.id)
        val resolvedAura = ModularCharacterRegistry.resolveEffectiveAuraSpec(
            activeModularProfile,
            WallpaperPrefs.getCharAuraFxOverridesJson(context)
        )
        activeCharAuraSpec = resolvedAura.first
        activeCharHasAuraOverride = resolvedAura.second
        activeRig9PartEvaluator.reset()
        fxSpecDirty = true
        recomputeActiveFxSpecOnGlThread()
        releaseFilamentResources()

        if (FilamentCharacterRenderer.IS_AVAILABLE_IN_BUILD && localEnable3dExperimental && manifest.isFilament3D && progOesChar != 0) {
            if (initFilamentForManifest(manifest)) {
                release2DCharacterTextures()
                useFilament3D = true
                filamentStatusTag = filamentRenderer?.lastStatusLabel ?: "3D LAB (Filament Active)"
                return
            } else {
                val failReason = filamentRenderer?.lastStatusLabel ?: "2.5D Fallback (3D Init Error)"
                releaseFilamentResources()
                filamentStatusTag = failReason
            }
        } else if (!useHybridVideoOes) {
            filamentStatusTag = if (localEnable3dExperimental) {
                "2.5D Everyday (3D Lab Ready)"
            } else {
                "2.5D Everyday (GLES 2.0 • 3D Dormant)"
            }
        }
        useFilament3D = false
        load25DCharacterTexturesInternal(manifest)
    }

    private fun initFilamentForManifest(manifest: CharacterManifest): Boolean {
        val scale = computeQualityScaleFactor()
        val fW = max(256, (surfaceWidth * scale).roundToInt())
        val fH = max(256, (surfaceHeight * scale).roundToInt())
        val oesTex = createExternalOesTexture()
        if (oesTex == 0) return false
        oesCharTexId = oesTex
        return try {
            val st = SurfaceTexture(oesTex)
            st.setDefaultBufferSize(fW, fH)
            filamentSurfaceTexture = st
            val surf = Surface(st)
            filamentSurface = surf
            filamentRenderW = fW
            filamentRenderH = fH
            val fr = FilamentCharacterRenderer(context.applicationContext)
            filamentRenderer = fr
            val pedY = manifest.pedestalAnchorY.coerceIn(0.55f, 0.90f)
            val ok = fr.initialize(surf, fW, fH, manifest, pedY)
            if (!ok) {
                filamentStatusTag = fr.lastStatusLabel
            }
            ok
        } catch (_: Throwable) {
            false
        }
    }

    private fun resizeFilamentTargetIfNeeded() {
        val fr = filamentRenderer ?: return
        val st = filamentSurfaceTexture ?: return
        val scale = computeQualityScaleFactor()
        val fW = max(256, (surfaceWidth * scale).roundToInt())
        val fH = max(256, (surfaceHeight * scale).roundToInt())
        if (fW == filamentRenderW && fH == filamentRenderH) return
        try {
            filamentSurface?.release()
            st.setDefaultBufferSize(fW, fH)
            val newSurf = Surface(st)
            filamentSurface = newSurf
            filamentRenderW = fW
            filamentRenderH = fH
            val pedY = activeCharacter.pedestalAnchorY.coerceIn(0.55f, 0.90f)
            if (!fr.resize(newSurf, fW, fH, pedY)) {
                releaseFilamentResources()
                useFilament3D = false
                load25DCharacterTexturesInternal(activeCharacter)
            } else {
                filamentStatusTag = fr.lastStatusLabel
            }
        } catch (_: Throwable) {
            releaseFilamentResources()
            useFilament3D = false
            load25DCharacterTexturesInternal(activeCharacter)
        }
    }

    private fun releaseFilamentResources() {
        useFilament3D = false
        try { filamentRenderer?.destroy() } catch (_: Exception) { }
        filamentRenderer = null
        try { filamentSurface?.release() } catch (_: Exception) { }
        filamentSurface = null
        try { filamentSurfaceTexture?.release() } catch (_: Exception) { }
        filamentSurfaceTexture = null
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
            oesCharTexId = deleteTextureSafe(oesCharTexId)
        } else {
            oesCharTexId = 0
        }
        filamentRenderW = 0
        filamentRenderH = 0
    }

    private fun release2DCharacterTextures() {
        texChar = deleteTextureSafe(texChar)
        texBlink = deleteTextureSafe(texBlink)
        texSwayMask = deleteTextureSafe(texSwayMask)
        texDepthOrPacked = deleteTextureSafe(texDepthOrPacked)
        texNormal = deleteTextureSafe(texNormal)
        texEmissive = deleteTextureSafe(texEmissive)
        texSmile = deleteTextureSafe(texSmile)
        hasBlinkTex = false
        hasSwayMask = false
        hasDepthMap = false
        hasPackedMaps = false
        hasNormalMap = false
        hasEmissiveMap = false
        hasSmileTex = false
    }

    private fun load25DCharacterTexturesInternal(manifest: CharacterManifest) {
        release2DCharacterTextures()
        val bodyRes = CharacterBitmapLoader.loadCharacterBody(context, manifest)
        bodyIsTrueAlpha = bodyRes.isTrueAlpha
        charImgW = bodyRes.bitmap.width.coerceAtLeast(1)
        charImgH = bodyRes.bitmap.height.coerceAtLeast(1)
        texChar = uploadStraightAlphaTexture(bodyRes.bitmap)
        CharacterBitmapLoader.recycleIfUncached(bodyRes.bitmap)
        loadedCharacterIdKey = manifest.id

        val blinkBmp = CharacterBitmapLoader.loadOptionalBlinkBitmap(context, manifest, charImgW, charImgH, bodyRes.isTrueAlpha)
        if (blinkBmp != null) {
            texBlink = uploadStraightAlphaTexture(blinkBmp)
            hasBlinkTex = texBlink != 0
            if (!blinkBmp.isRecycled) blinkBmp.recycle()
        }

        val swayBmp = CharacterBitmapLoader.loadOptionalSwayMaskBitmap(context, manifest)
        if (swayBmp != null) {
            texSwayMask = uploadPremultipliedTexture(swayBmp, generateMipmap = false)
            hasSwayMask = texSwayMask != 0
            if (!swayBmp.isRecycled) swayBmp.recycle()
        }

        val depthRes = CharacterBitmapLoader.loadOptionalDepthOrPackedBitmap(context, manifest)
        if (depthRes.bitmap != null) {
            texDepthOrPacked = uploadPremultipliedTexture(depthRes.bitmap, generateMipmap = false)
            hasDepthMap = texDepthOrPacked != 0
            hasPackedMaps = hasDepthMap && depthRes.isPackedRgb
            if (!depthRes.bitmap.isRecycled) depthRes.bitmap.recycle()
        }

        val normalBmp = CharacterBitmapLoader.loadOptionalNormalBitmap(context, manifest)
        if (normalBmp != null) {
            texNormal = uploadPremultipliedTexture(normalBmp, generateMipmap = false)
            hasNormalMap = texNormal != 0
            if (!normalBmp.isRecycled) normalBmp.recycle()
        }

        if (!hasPackedMaps) {
            val emissiveBmp = CharacterBitmapLoader.loadOptionalEmissiveBitmap(context, manifest)
            if (emissiveBmp != null) {
                texEmissive = uploadPremultipliedTexture(emissiveBmp, generateMipmap = false)
                hasEmissiveMap = texEmissive != 0
                if (!emissiveBmp.isRecycled) emissiveBmp.recycle()
            }
        }

        val smileBmp = CharacterBitmapLoader.loadOptionalSmileBitmap(context, manifest, charImgW, charImgH, bodyRes.isTrueAlpha)
        if (smileBmp != null) {
            texSmile = uploadStraightAlphaTexture(smileBmp)
            hasSmileTex = texSmile != 0
            if (!smileBmp.isRecycled) smileBmp.recycle()
        }
    }

    private fun createExternalOesTexture(texUnitIndex: Int = 0): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0
        val safeUnit = texUnitIndex.coerceIn(0, VIDEO_OES_TEX_UNIT_INDEX)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + safeUnit)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        return texId
    }

    private fun create1x1TransparentTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0
        val buf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).apply {
            put(0); put(0); put(0); put(0)
            position(0)
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        return texId
    }

    private fun uploadStraightAlphaTexture(bitmap: Bitmap): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0
        val w = bitmap.width
        val h = bitmap.height
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        bitmap.copyPixelsToBuffer(buf)
        buf.position(0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        return texId
    }

    private fun uploadPremultipliedTexture(bitmap: Bitmap, generateMipmap: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(
            GLES20.GL_TEXTURE_2D,
            GLES20.GL_TEXTURE_MIN_FILTER,
            if (generateMipmap) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        if (generateMipmap) {
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        }
        return texId
    }

    private fun renderFrame() {
        if (eglDisplay == EGL14.EGL_NO_DISPLAY || eglSurface == EGL14.EGL_NO_SURFACE) return
        if (reloadAssetsPending) {
            performPatchHotReloadOnGlThread()
        }

        // If memory/thermal containment guard or ephemeral RAM shed tripped while running video, downgrade cleanly right away
        if (useHybridVideoOes && (MediaCodecLeaseGuard.shouldBlockHybridGl() || EmergencyMedicV2.isLayerShed(EmergencyMedicV2.SHED_VIDEO_OES))) {
            releaseHybridVideoResources(skipMainPlayerRelease = false)
            filamentStatusTag = "Contained(${MediaCodecLeaseGuard.getBreakerStatusLabel()})"
        }

        val nowMs = SystemClock.uptimeMillis()
        frameHistogram.recordFrameTimestampMs(nowMs)
        lastRenderUptimeMs = nowMs
        val nowNanos = System.nanoTime()
        val deltaMs = (nowMs - lastFrameMs).coerceIn(1L, 100L)
        val dt = deltaMs / 1000f
        lastFrameMs = nowMs
        elapsedSec += dt
        visibleElapsedAccumMs += deltaMs
        VisualVarietyCore.computeOledMicroShiftPx(visibleElapsedAccumMs, oledShiftPxBuf)

        // Queue 9B-1 Trigger-Only Living Video FSM step (releases MediaCodec cleanly on safety timeout)
        if (localTriggerOnlyVideoEnabled && triggerVideoFsm.step(dt, nowMs)) {
            if (useHybridVideoOes || hybridVideoPlayer != null) {
                releaseHybridVideoResources(skipMainPlayerRelease = false)
                filamentStatusTag = "TriggerVideoSettled(0%Decode)"
            }
        }

        // Event-Driven 60s Night Mode re-check strictly while screen is visible (0% screen-off wakeup)
        if (nowMs - lastNightEvalMs >= 60_000L) {
            lastNightEvalMs = nowMs
            activeNightState = NightModeScheduler.evaluateNightState(context)
        }
        // Self-heal mid-unlock keyguard dismissal races strictly while visible (0% screen-off wakeup, Zero-GC)
        if (!isPreviewMode &&
            keyguardLockedLive &&
            engineRoleHint != DualSceneController.ROLE_LOCK &&
            (nowMs - lastKeyguardCheckMs >= KEYGUARD_STALE_RECHECK_INTERVAL_MS)
        ) {
            lastKeyguardCheckMs = nowMs
            val stillLocked = DualSceneController.isDeviceLockedNow(context)
            if (!stillLocked) {
                keyguardLockedLive = false
                activeDualScene = DualSceneController.resolveRenderParams(context, false, engineRoleHint)
            }
        }

        if (fxSpecDirty) {
            recomputeActiveFxSpecOnGlThread()
        }
        val fxSpec = activeFxSpec
        val auraRes = activeAuraResolution

        // Dedicated Unit 7 (GL_TEXTURE7) SurfaceTexture.updateTexImage() strictly on GLThread!
        if (useHybridVideoOes && hybridVideoFrameAvailable.compareAndSet(true, false)) {
            val st = hybridVideoSurfaceTexture
            if (st != null) {
                try {
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + VIDEO_OES_TEX_UNIT_INDEX)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
                    st.updateTexImage()
                    st.getTransformMatrix(hybridVideoRawTexMatrix)
                    VideoViewportTransform.composeVideoUvMatrix(
                        surfaceTexMatrix = hybridVideoRawTexMatrix,
                        unappliedRotationDegrees = hybridVideoUnappliedRotDeg,
                        outMatrix = hybridVideoTexMatrix,
                        scratchRotMatrix = hybridVideoScratchRotMatrix
                    )
                    VideoViewportTransform.resolveEffectiveDisplaySize(
                        codedWidth = hybridVideoCodedW,
                        codedHeight = hybridVideoCodedH,
                        pixelWidthHeightRatio = hybridVideoPar,
                        unappliedRotationDegrees = hybridVideoUnappliedRotDeg,
                        probed = hybridVideoProbedMeta,
                        surfaceTexMatrix = hybridVideoRawTexMatrix,
                        outSize = resolvedVideoSizeBuf
                    )
                    hybridVideoDisplayW = resolvedVideoSizeBuf[0]
                    hybridVideoDisplayH = resolvedVideoSizeBuf[1]
                    hybridVideoFirstFrameReady.set(true)
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                } catch (t: Throwable) {
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    hybridBypassedToFallback = true
                    BlackboxRecorder.recordEvent(context, "UniversalVideo", "UPDATE_TEX_IMAGE_ERR", enginePath = hybridOwnerTag, throwable = t)
                    releaseHybridVideoResources(skipMainPlayerRelease = false)
                }
            }
        }

        val canDrawOesVideo = useHybridVideoOes &&
            hybridVideoFirstFrameReady.get() &&
            progStageVideoOes != 0 &&
            videoOesTexId != 0 &&
            !(localTriggerOnlyVideoEnabled && triggerVideoFsm.shouldDrawPosterStage())
        val aspect = surfaceWidth.toFloat() / surfaceHeight.toFloat().coerceAtLeast(1f)
        val stage = activeStage
        val cfg = tuning

        // True 1-Pass Frame-Driven VIDEO_FAST_PASSTHROUGH (0% character/pedestal/HUD/weather/gyro overhead)
        if (fxSpec.isVideoFastPassthrough) {
            val srcW = if (canDrawOesVideo) hybridVideoDisplayW else stageImgW.toFloat()
            val srcH = if (canDrawOesVideo) hybridVideoDisplayH else stageImgH.toFloat()
            val cropUv = VideoViewportTransform.computeCenterCropUvScale(
                srcDisplayW = srcW,
                srcDisplayH = srcH,
                dstSurfaceW = surfaceWidth,
                dstSurfaceH = surfaceHeight,
                parallaxCropScale = 1.0f
            )
            frameStageUvScaleX = cropUv.scaleX
            frameStageUvScaleY = cropUv.scaleY
            frameStageShiftX = 0.0f
            frameStageShiftY = 0.0f

            GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            if (canDrawOesVideo) {
                drawLayer1StageVideoOes(stage, effectiveShowChar = false, pedestalFxEnabled = false)
            } else {
                drawLayer1Stage(stage, effectiveShowChar = false, pedestalFxEnabled = false)
            }
            val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            if (swapped) {
                SafeModeStateGuard.onRenderFrameRendered(
                    context = context,
                    isHybridBypassedToFallback = false,
                    isHybridVideoFrameReady = true
                )
            }
            return
        }

        // Soft procedural Storm Flash envelope (only when STORM & stormFlashEnabled)
        if (localWeatherFxEnabled &&
            activeWeatherSnapshot.condition == WeatherCondition.STORM &&
            activeWeatherSnapshot.stormFlashEnabled &&
            activeWeatherSnapshot.fxIntensity != WeatherFxIntensity.OFF
        ) {
            if (stormFlashLevel > 0.0f) {
                stormFlashLevel = (stormFlashLevel - dt * 2.8f).coerceAtLeast(0.0f)
            } else {
                stormFlashCooldownSec -= dt
                if (stormFlashCooldownSec <= 0.0f) {
                    stormFlashLevel = 0.85f
                    var x = stormPrng
                    x = x xor (x shl 13)
                    x = x xor (x ushr 17)
                    x = x xor (x shl 5)
                    stormPrng = if (x == 0) 0x4F29C13D else x
                    stormFlashCooldownSec = 3.5f + (((stormPrng ushr 1) % 450) / 100.0f)
                }
            }
        } else {
            stormFlashLevel = 0.0f
        }

        if (tapAge < 1.0f) {
            tapAge = (tapAge + dt / TAP_RIPPLE_DURATION_SEC).coerceAtMost(1.0f)
        }

        if (chargeScanDir > 0.5f) {
            chargeScanProgress += dt / CHARGE_IN_SCAN_DURATION_SEC
            if (chargeScanProgress >= 1.0f) {
                chargeScanProgress = -1.0f
                chargeScanDir = 0.0f
            }
        } else if (chargeScanDir < -0.5f) {
            chargeScanProgress -= dt / UNPLUG_SCAN_DURATION_SEC
            if (chargeScanProgress <= 0.0f) {
                chargeScanProgress = -1.0f
                chargeScanDir = 0.0f
            }
        }

        val gc = gyroController
        if (localReduceMotionActive) {
            effectiveGyroBuf[0] = 0f
            effectiveGyroBuf[1] = 0f
        } else if (gc != null && localGyroEnabled && gc.isRegistered()) {
            gc.sampleSmooth(
                dtSec = dt,
                enabled = true,
                strength = localGyroStrength,
                outXy = gyroSampleBuf,
                invertGyro = localGyroInvert,
                reduceMotion = false
            )
            val homeContrib = if (localParallaxEnabled) homeOffsetNormX * 0.24f else 0f
            effectiveGyroBuf[0] = (gyroSampleBuf[0] + homeContrib).coerceIn(-1f, 1f)
            effectiveGyroBuf[1] = gyroSampleBuf[1]
        } else {
            val gyroSign = if (localGyroInvert) -1f else 1f
            effectiveGyroBuf[0] = if (localParallaxEnabled) (homeOffsetNormX * 0.65f * localGyroStrength * gyroSign).coerceIn(-1f, 1f) else 0f
            effectiveGyroBuf[1] = 0f
        }

        val motionState = motionBus.updateFrame(
            dtSec = dt,
            nowUptimeMs = nowMs,
            batteryPercent = targetBatteryPercent,
            isCharging = targetCharging,
            weatherSnapshot = activeWeatherSnapshot,
            weatherFxEnabled = localWeatherFxEnabled,
            nightActive = activeNightState.isNightActive
        )
        // V3.5.0 Smooth 350ms Lock -> Home Pre-Blur Transition (0f on Lock, 1f on Home)
        val targetHomeBlur = if (!isPreviewMode && !keyguardLockedLive && localHomeBlurEnabled && activeThemeSet.homeScreen.blurRadius > 0) 1.0f else 0.0f
        val transSec = (activeThemeSet.homeScreen.transitionMs.coerceIn(120, 800) / 1000.0f)
        val stepBlur = (dt / transSec).coerceIn(0.01f, 1.0f)
        homeBlurProgress = when {
            homeBlurProgress < targetHomeBlur -> (homeBlurProgress + stepBlur).coerceAtMost(targetHomeBlur)
            homeBlurProgress > targetHomeBlur -> (homeBlurProgress - stepBlur).coerceAtLeast(targetHomeBlur)
            else -> targetHomeBlur
        }

        val targetCharge = if (targetCharging) 1f else 0f
        val smoothAlpha = 1f - exp(-cfg.smoothSpeed * dt)
        chargeBlend += (targetCharge - chargeBlend) * smoothAlpha
        phaseAcc = (phaseAcc + dt * (1.0f + 1.0f * chargeBlend)) % 628.3185f

        evaluateEffectiveAuraRgb(targetBatteryPercent, targetRgb)
        val colorAlpha = 1f - exp(-4.0f * dt)
        smoothRgb[0] += (targetRgb[0] - smoothRgb[0]) * colorAlpha
        smoothRgb[1] += (targetRgb[1] - smoothRgb[1]) * colorAlpha
        smoothRgb[2] += (targetRgb[2] - smoothRgb[2]) * colorAlpha

        // Queue 5 -> Queue 9B-1 Zero-GC Per-Character Aura RGB smoothing (with 3-palette battery support)
        CharacterAuraFxSpec.resolveEffectiveRgbZeroGc(
            spec = activeCharAuraSpec,
            batteryPercent = targetBatteryPercent,
            isCharging = targetCharging,
            themeAccentRgb24 = localThemeAccentArgb and 0x00FFFFFF,
            weatherAccentRgb24 = activeWeatherSnapshot.resolveWeatherAccentArgb() and 0x00FFFFFF,
            weatherStale = WeatherStateStore.isLiveCacheStale(context, activeWeatherSnapshot),
            nightAuraScale = activeNightState.auraScale,
            dualSceneAuraBoost = activeDualScene.auraBoost,
            outRgb = charAuraTargetRgb,
            batteryPaletteId = localBatteryPaletteId
        )
        charAuraSmoothRgb[0] += (charAuraTargetRgb[0] - charAuraSmoothRgb[0]) * colorAlpha
        charAuraSmoothRgb[1] += (charAuraTargetRgb[1] - charAuraSmoothRgb[1]) * colorAlpha
        charAuraSmoothRgb[2] += (charAuraTargetRgb[2] - charAuraSmoothRgb[2]) * colorAlpha

        if (fxSpec.characterVisible && !useFilament3D) {
            activeAnimator.update(elapsedSec, dt, chargeBlend, targetBatteryPercent)
            activeRig9PartEvaluator.updateFromMotionState(
                spec = activeModularProfile.rig9PartSpec,
                elapsedSec = elapsedSec,
                dtSec = dt,
                gyroX = effectiveGyroBuf[0],
                gyroY = effectiveGyroBuf[1],
                motionState = motionState
            )
        }

        val lowBatPulse = if (BatteryAuraPalette.isLowBattery(targetBatteryPercent)) 1.0f else 0.0f
        val srcStageW = if (canDrawOesVideo) hybridVideoDisplayW else stageImgW.toFloat()
        val srcStageH = if (canDrawOesVideo) hybridVideoDisplayH else stageImgH.toFloat()
        val cropScale = if (localParallaxEnabled) STAGE_PARALLAX_CROP_SCALE else 1.0f
        val cropUv = VideoViewportTransform.computeCenterCropUvScale(
            srcDisplayW = srcStageW,
            srcDisplayH = srcStageH,
            dstSurfaceW = surfaceWidth,
            dstSurfaceH = surfaceHeight,
            parallaxCropScale = cropScale
        )
        frameStageUvScaleX = cropUv.scaleX
        frameStageUvScaleY = cropUv.scaleY

        val maxShiftX = ((1.0f - frameStageUvScaleX) * 0.5f).coerceAtLeast(0.0f)
        val maxShiftY = ((1.0f - frameStageUvScaleY) * 0.5f).coerceAtLeast(0.0f)
        val rawShiftX = effectiveGyroBuf[0] * 0.009f + (if (localParallaxEnabled && !localReduceMotionActive) homeOffsetNormX * 0.012f else 0.0f)
        val rawShiftY = -effectiveGyroBuf[1] * 0.007f
        frameStageShiftX = rawShiftX.coerceIn(-maxShiftX, maxShiftX)
        frameStageShiftY = rawShiftY.coerceIn(-maxShiftY, maxShiftY)

        val stageTexAspectHOverW = srcStageH / srcStageW.coerceAtLeast(1f)
        if (stage.isStageUv) {
            framePedRadiusX = stage.radiusX
            framePedRadiusY = stage.resolveRadiusY(stageTexAspectHOverW)
            frameScreenAnchorX = ((stage.anchorX - 0.5f - frameStageShiftX) / frameStageUvScaleX) + 0.5f
            frameScreenAnchorY = ((stage.anchorY - 0.5f - frameStageShiftY) / frameStageUvScaleY) + 0.5f
        } else {
            framePedRadiusX = stage.radiusX
            framePedRadiusY = (stage.radiusX * stage.tilt * aspect).coerceAtLeast(0.01f)
            frameScreenAnchorX = stage.anchorX
            frameScreenAnchorY = stage.anchorY
        }

        val charAnchorX = if (auraRes.useStageUvCharacterAnchor) {
            frameScreenAnchorX
        } else {
            (CharacterAuraFxSpec.SCREEN_SPACE_ANCHOR_X + effectiveGyroBuf[0] * 0.012f).coerceIn(0.15f, 0.85f)
        }
        val charAnchorY = if (auraRes.useStageUvCharacterAnchor) {
            frameScreenAnchorY
        } else {
            (CharacterAuraFxSpec.SCREEN_SPACE_ANCHOR_Y - effectiveGyroBuf[1] * 0.008f).coerceIn(0.45f, 0.94f)
        }

        GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        // Layer 1: Procedural GLSL (0 Samplers) OR 0ms Poster-First Video OES (Unit 7) OR Static Stage (<= 2 Samplers)
        // Strictly passes auraRes.stageRecessEnabled so CyberLab stage_uv recess NEVER bleeds onto Video/Photo/GLSL backgrounds!
        // V3.7.3: Active video (USER_VIDEO or Custom Video) NEVER freezes onto static blurred Home fallback while playing OES.
        if (isCustomStudioProceduralActive() && progStudioProceduralBg != 0 && activeCustomSeedParams != null) {
            drawLayer1StudioProceduralBg(activeCustomSeedParams!!)
        } else if (canDrawOesVideo) {
            drawLayer1StageVideoOes(stage, fxSpec.characterVisible, auraRes.stageRecessEnabled)
        } else {
            drawLayer1Stage(stage, fxSpec.characterVisible, auraRes.stageRecessEnabled)
        }
        // Layer 2 Aura Back: CyberLab Stage-Locked Pedestal (stage_uv intact) OR Character-Owned 0-Sampler Procedural Aura
        if (auraRes.stagePedestalRingEnabled) {
            drawLayer2PedestalBack(aspect, lowBatPulse, cfg, stage)
        } else if (auraRes.perCharacterAuraEnabled) {
            drawLayer2Or35CharacterAuraFx(
                isFrontPass = false,
                aspect = aspect,
                anchorX = charAnchorX,
                anchorY = charAnchorY,
                lowBatPulse = lowBatPulse,
                motionState = motionState
            )
        }
        val shedMaskNow = EmergencyMedicV2.getActiveEphemeralShedMask()
        // Queue 5B Layer 1.25 Mini Companion 30 mm (strictly ABOVE Layer 1 Stage/Video/GLSL & BELOW Layer 1.5 Depth Clock)
        val companionSuppressedForLock = isCompanionSuppressedForLockScreen()
        val drawCompanionNow = localCompanionEnabled && !companionSuppressedForLock
        companionPhysics.setInteractive(drawCompanionNow)
        if (drawCompanionNow) {
            if (!companionRenderer.isAtlasLoaded()) {
                companionRenderer.ensureAtlasLoaded(context, localCompanionId)
                companionAnimator.configureFromManifest(companionRenderer.getActiveManifest())
            }
            companionPhysics.step(dt)
            if (companionPhysics.consumeLandingSquashFlag()) {
                companionAnimator.triggerLandingSquash()
            }
            val companionPose = companionAnimator.update(
                dtSec = dt,
                state = companionPhysics.state,
                facingSign = companionPhysics.facingSign,
                velXPxPerSec = companionPhysics.velX,
                velYPxPerSec = companionPhysics.velY,
                strideLengthPx = companionPhysics.getStrideLengthPx(),
                dragSwingDeg = companionPhysics.dragSwingDeg,
                tapReactProgress = companionPhysics.tapReactProgress
            )
            companionRenderer.render(
                surfaceWidth = surfaceWidth,
                surfaceHeight = surfaceHeight,
                anchorXPx = companionPhysics.posX,
                anchorYPx = companionPhysics.posY,
                companionHeightPx = companionPhysics.companionHeightPx,
                pose = companionPose,
                drawOrder = companionAnimator.getActiveDrawOrder(),
                nightDimFactor = max(activeNightState.dimFactor, activeDualScene.extraStageDim)
            )
        } else if (!localCompanionEnabled && companionRenderer.isAtlasLoaded()) {
            companionRenderer.releaseAtlasTexture()
        }
        // V3.5.0 Smart Fit Clock Gate (honors 6-Layer Mixer depth clock toggle independently of HUD)
        val allowDepthClockNow = (localLockClockMode == ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK) &&
            (keyguardLockedLive || isPreviewMode) &&
            homeBlurProgress < 0.35f &&
            (shedMaskNow and EmergencyMedicV2.SHED_DEPTH_CLOCK) == 0
        val depthClockAllowedByParent = if (isCustomStudioPackActive()) localDepthClockEnabled else (fxSpec.hudAndBarEnabled && localDepthClockEnabled)
        if (depthClockAllowedByParent && allowDepthClockNow && !activeDualScene.isLockScreenActive) {
            drawLayer15DepthClock(aspect, motionState)
        }
        // Queue 4A/4B Local-Only Studio Cutout Foreground Pass (1 Sampler on Unit 0, layered OVER Depth Clock!)
        val drawCutoutNow = (activeCustomMixer?.subjectMode == StudioLayerMixerSpec.SUBJECT_CUSTOM_CUTOUT || isCustomStudioPhotoActive()) &&
            texCustomStudioCutout != 0 &&
            progStudioCutout != 0
        if (drawCutoutNow) {
            drawLayer3CustomStudioCutout()
        }
        // Layer 3 Character (ephemeral RAM shedding preserves theme/colors/clock when BMP/RAM pressured)
        val drawCharNow = fxSpec.characterVisible && (shedMaskNow and EmergencyMedicV2.SHED_CHAR_25D) == 0
        if (drawCharNow) {
            if (useFilament3D) {
                drawLayer3Filament3D(nowNanos, dt)
            } else {
                drawLayer3Character25D(aspect, charAnchorX, charAnchorY, stage, auraRes.perCharacterAuraEnabled)
            }
        }
        // Layer 3.5 Aura Front: CyberLab Stage-Locked Front Arc OR Character-Owned 0-Sampler Procedural Front Arc
        if (auraRes.stagePedestalRingEnabled) {
            drawLayer35PedestalFront(aspect, lowBatPulse, cfg, stage, drawCharNow)
        } else if (auraRes.perCharacterAuraEnabled && drawCharNow) {
            drawLayer2Or35CharacterAuraFx(
                isFrontPass = true,
                aspect = aspect,
                anchorX = charAnchorX,
                anchorY = charAnchorY,
                lowBatPulse = lowBatPulse,
                motionState = motionState
            )
        }
        // V3.4.0 Layer 3.5 Weather FX Overlay: above character/pedestal, strictly BELOW HUD & Energy Bar!
        if ((shedMaskNow and EmergencyMedicV2.SHED_WEATHER_FX) == 0) {
            drawLayer35WeatherFx()
        }
        // Layer 4 HUD & Energy Bar: independent toggle on THEME_USER_VIDEO & 6-Layer Mixer!
        if (fxSpec.hudAndBarEnabled) {
            drawLayer4HudAndBar(aspect, lowBatPulse, cfg)
        }

        val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        if (swapped) {
            val isHybridDesired = (localThemeMode == WallpaperPrefs.THEME_USER_VIDEO) && (fxSpec.characterVisible || fxSpec.hudAndBarEnabled)
            val bypassedNow = hybridBypassedToFallback || (isHybridDesired && !useHybridVideoOes)
            SafeModeStateGuard.onRenderFrameRendered(
                context = context,
                isHybridBypassedToFallback = bypassedNow,
                isHybridVideoFrameReady = !isHybridDesired || canDrawOesVideo
            )
        }
    }

    /**
     * Queue 4B Layer 1 Procedural GLSL Background & Filter Pass (STRICTLY 0 Texture Samplers).
     */
    private fun drawLayer1StudioProceduralBg(params: StudioProceduralGlslGenerator.SeedUniformParams) {
        if (progStudioProceduralBg == 0) return
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(progStudioProceduralBg)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uTime"), elapsedSec)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uResolution"), surfaceWidth.toFloat(), surfaceHeight.toFloat())
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uParallaxOffset"), effectiveGyroBuf[0], effectiveGyroBuf[1])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uPresetId"), params.presetIndex.toFloat())
        GLES20.glUniform4f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uSeedVec"), params.seedA, params.seedB, params.seedC, params.seedD)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uColorA"), params.colorAR(), params.colorAG(), params.colorAB())
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uColorB"), params.colorBR(), params.colorBG(), params.colorBB())
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uColorC"), params.colorCR(), params.colorCG(), params.colorCB())
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uFilterTint"), params.filterR(), params.filterG(), params.filterB())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uFilterStrength"), params.filterStrength)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uSpeedScale"), params.speedScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uDensityScale"), params.densityScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uHomeBlurProgress"), homeBlurProgress)
        resolveStageBrightnessParityInto(
            isPreviewMode = isPreviewMode,
            isVideoSurface = false,
            pedestalFxEnabled = false,
            stageRingDim = localStageRingDim,
            amoledDimEnabled = localAmoledDim,
            isNightActive = activeNightState.isNightActive,
            nightDimFactor = activeNightState.dimFactor,
            dualSceneLockActive = activeDualScene.isLockScreenActive,
            dualSceneExtraStageDim = activeDualScene.extraStageDim,
            dualSceneForceAmoled = activeDualScene.forceAmoled,
            homeDimOverlayAlpha = activeThemeSet.homeScreen.dimOverlayAlpha,
            readabilityScrimAlpha = localReadabilityScrim,
            colorGradeIndex = localColorGradeIndex,
            outBuf = brightnessParityBuf
        )
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uAmoledDim"), brightnessParityBuf[PARITY_IDX_AMOLED_DIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uNightDim"), brightnessParityBuf[PARITY_IDX_NIGHT_DIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uReadabilityScrim"), brightnessParityBuf[PARITY_IDX_SCRIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioProceduralBg, "uColorGradeMode"), brightnessParityBuf[PARITY_IDX_GRADE_INDEX])
        drawBoundQuad(progStudioProceduralBg)
    }

    private fun drawLayer3CustomStudioCutout() {
        if (progStudioCutout == 0 || texCustomStudioCutout == 0) return
        // Fade cutout smoothly into pre-blurred Home background so Home icons remain crisp & legible
        val alphaScale = (1.0f - homeBlurProgress).coerceIn(0.0f, 1.0f)
        if (alphaScale <= 0.01f) return
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFuncSeparate(
            GLES20.GL_SRC_ALPHA,
            GLES20.GL_ONE_MINUS_SRC_ALPHA,
            GLES20.GL_ONE,
            GLES20.GL_ONE_MINUS_SRC_ALPHA
        )
        GLES20.glUseProgram(progStudioCutout)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(progStudioCutout, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStudioCutout, "uStageUvScale"), frameStageUvScaleX, frameStageUvScaleY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStudioCutout, "uStageShift"), frameStageShiftX, frameStageShiftY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioCutout, "uCutoutAlphaScale"), alphaScale)
        val effNightDim = max(activeNightState.dimFactor, activeDualScene.extraStageDim)
        val effAmoled = if (localAmoledDim || activeNightState.isNightActive || activeDualScene.forceAmoled) 1.0f else 0.0f
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioCutout, "uNightDim"), effNightDim)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStudioCutout, "uAmoledDim"), effAmoled)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texCustomStudioCutout)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progStudioCutout, "uCutoutTex"), 0)
        drawBoundQuad(progStudioCutout)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    private fun drawLayer1StageVideoOes(stage: StageManifest, effectiveShowChar: Boolean, pedestalFxEnabled: Boolean) {
        if (progStageVideoOes == 0 || videoOesTexId == 0) return
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(progStageVideoOes)

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progStageVideoOes, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progStageVideoOes, "uVideoTexMatrix"), 1, false, hybridVideoTexMatrix, 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStageVideoOes, "uStageUvScale"), frameStageUvScaleX, frameStageUvScaleY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStageVideoOes, "uStageShift"), frameStageShiftX, frameStageShiftY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStageVideoOes, "uPedestalCenter"), stage.anchorX, stage.anchorY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uPedestalRadiusX"), framePedRadiusX)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uPedestalRadiusY"), framePedRadiusY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uRecessEnabled"), if (stage.recessEnabled && pedestalFxEnabled) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uRecessInner"), stage.recessInner)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uRecessOuter"), stage.recessOuter)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uRecessDarkness"), stage.recessDarkness)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uRecessDesat"), stage.recessDesat)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uBevelShadowStrength"), if (pedestalFxEnabled) stage.bevelShadowStrength else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uBevelShadowWidth"), stage.bevelShadowWidth)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStageVideoOes, "uAuraColor"), smoothRgb[0], smoothRgb[1], smoothRgb[2])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uChargeBlend"), chargeBlend)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uFloorBounce"), if (pedestalFxEnabled) stage.floorBounce else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uContactShadowAlpha"), activeCharacter.contactShadowAlpha)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uShowCharacter"), if (effectiveShowChar) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uPedestalFxEnabled"), if (pedestalFxEnabled) 1.0f else 0.0f)
        resolveStageBrightnessParityInto(
            isPreviewMode = isPreviewMode,
            isVideoSurface = true,
            pedestalFxEnabled = pedestalFxEnabled,
            stageRingDim = localStageRingDim,
            amoledDimEnabled = localAmoledDim,
            isNightActive = activeNightState.isNightActive,
            nightDimFactor = activeNightState.dimFactor,
            dualSceneLockActive = activeDualScene.isLockScreenActive,
            dualSceneExtraStageDim = activeDualScene.extraStageDim,
            dualSceneForceAmoled = activeDualScene.forceAmoled,
            homeDimOverlayAlpha = 0.0f,
            readabilityScrimAlpha = localReadabilityScrim,
            colorGradeIndex = localColorGradeIndex,
            outBuf = brightnessParityBuf
        )
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uStageRingDim"), brightnessParityBuf[PARITY_IDX_STAGE_DIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uAmoledDim"), brightnessParityBuf[PARITY_IDX_AMOLED_DIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uNightDim"), brightnessParityBuf[PARITY_IDX_VIDEO_DIM])
        val videoFilter = StudioProceduralGlslGenerator.findFilter(activeCustomMixer?.proceduralFilterId)
        val fR = ((videoFilter.tintRgb24 ushr 16) and 0xFF) / 255f
        val fG = ((videoFilter.tintRgb24 ushr 8) and 0xFF) / 255f
        val fB = (videoFilter.tintRgb24 and 0xFF) / 255f
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStageVideoOes, "uFilterTint"), fR, fG, fB)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uFilterStrength"), if (isCustomStudioVideoActive()) videoFilter.strength else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uLoopSeamFade"), 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uReadabilityScrim"), brightnessParityBuf[PARITY_IDX_SCRIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStageVideoOes, "uColorGradeMode"), brightnessParityBuf[PARITY_IDX_GRADE_INDEX])

        // Strictly isolated on GL_TEXTURE7 (Units 0..6 unbound before OES draw -> <= 8 total units)
        for (unitIdx in 0 until VIDEO_OES_TEX_UNIT_INDEX) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unitIdx)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + VIDEO_OES_TEX_UNIT_INDEX)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, videoOesTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progStageVideoOes, "uVideoTex"), VIDEO_OES_TEX_UNIT_INDEX)
        drawBoundQuad(progStageVideoOes)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun drawLayer1Stage(stage: StageManifest, effectiveShowChar: Boolean, pedestalFxEnabled: Boolean) {
        if (progStage == 0 || texStage == 0) return
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(progStage)

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progStage, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStage, "uStageUvScale"), frameStageUvScaleX, frameStageUvScaleY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStage, "uStageShift"), frameStageShiftX, frameStageShiftY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progStage, "uPedestalCenter"), stage.anchorX, stage.anchorY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uPedestalRadiusX"), framePedRadiusX)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uPedestalRadiusY"), framePedRadiusY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uRecessEnabled"), if (stage.recessEnabled && pedestalFxEnabled) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uRecessInner"), stage.recessInner)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uRecessOuter"), stage.recessOuter)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uRecessDarkness"), stage.recessDarkness)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uRecessDesat"), stage.recessDesat)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uBevelShadowStrength"), if (pedestalFxEnabled) stage.bevelShadowStrength else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uBevelShadowWidth"), stage.bevelShadowWidth)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStage, "uAuraColor"), smoothRgb[0], smoothRgb[1], smoothRgb[2])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uChargeBlend"), chargeBlend)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uFloorBounce"), if (pedestalFxEnabled) stage.floorBounce else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uContactShadowAlpha"), activeCharacter.contactShadowAlpha)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uShowCharacter"), if (effectiveShowChar) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uPedestalFxEnabled"), if (pedestalFxEnabled) 1.0f else 0.0f)
        val isVideoPosterMode = (localThemeMode == WallpaperPrefs.THEME_USER_VIDEO) || isCustomStudioVideoActive()
        resolveStageBrightnessParityInto(
            isPreviewMode = isPreviewMode,
            isVideoSurface = isVideoPosterMode,
            pedestalFxEnabled = pedestalFxEnabled,
            stageRingDim = localStageRingDim,
            amoledDimEnabled = localAmoledDim,
            isNightActive = activeNightState.isNightActive,
            nightDimFactor = activeNightState.dimFactor,
            dualSceneLockActive = activeDualScene.isLockScreenActive,
            dualSceneExtraStageDim = activeDualScene.extraStageDim,
            dualSceneForceAmoled = activeDualScene.forceAmoled,
            homeDimOverlayAlpha = activeThemeSet.homeScreen.dimOverlayAlpha,
            readabilityScrimAlpha = localReadabilityScrim,
            colorGradeIndex = localColorGradeIndex,
            outBuf = brightnessParityBuf
        )
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uStageRingDim"), brightnessParityBuf[PARITY_IDX_STAGE_DIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uAmoledDim"), brightnessParityBuf[PARITY_IDX_AMOLED_DIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uNightDim"), brightnessParityBuf[PARITY_IDX_NIGHT_DIM])
        val phase = motionBus.state.dayTimePhase
        val ambStrength = if (activeNightState.isNightActive) 0.08f else phase.tintStrength
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progStage, "uAmbientTint"), phase.tintR, phase.tintG, phase.tintB)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uAmbientStrength"), if (pedestalFxEnabled) ambStrength else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uReadabilityScrim"), brightnessParityBuf[PARITY_IDX_SCRIM])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uColorGradeMode"), brightnessParityBuf[PARITY_IDX_GRADE_INDEX])

        val allowBlurForCurrentMode = if (isVideoPosterMode) {
            // Keep active video poster crisp during frame-0 handoff; only blur if Trigger-Only Video is settled!
            localTriggerOnlyVideoEnabled && triggerVideoFsm.shouldDrawPosterStage()
        } else {
            pedestalFxEnabled || isCustomStudioPackActive() || isCustomStudioPhotoActive()
        }
        val hasBlurTex = texStageBlurred != 0 && allowBlurForCurrentMode
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uHomeBlurProgress"), if (hasBlurTex) homeBlurProgress else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progStage, "uHomeDimAlpha"), brightnessParityBuf[PARITY_IDX_HOME_DIM])
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texStage)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progStage, "uStageTex"), 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasBlurTex) texStageBlurred else texStage)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progStage, "uStageBlurTex"), 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        drawBoundQuad(progStage)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    private fun drawLayer2PedestalBack(aspect: Float, lowBatPulse: Float, cfg: StageTuningConfig, stage: StageManifest) {
        if (progPedestal == 0) return
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
        GLES20.glUseProgram(progPedestal)

        val pedScaleX = if (stage.isStageUv) frameStageUvScaleX else 1.0f
        val pedScaleY = if (stage.isStageUv) frameStageUvScaleY else 1.0f
        val pedShiftX = if (stage.isStageUv) frameStageShiftX else 0.0f
        val pedShiftY = if (stage.isStageUv) frameStageShiftY else 0.0f
        val effFx = VisualVarietyCore.resolveEffectiveFxParams(localFxDensityLevel, thermalThrottled)

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progPedestal, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uTime"), elapsedSec * effFx.speedScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uPhase"), phaseAcc * effFx.speedScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uAspect"), aspect)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPedestal, "uStageUvScale"), pedScaleX, pedScaleY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPedestal, "uStageShift"), pedShiftX, pedShiftY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPedestal, "uPedestalCenter"), stage.anchorX, stage.anchorY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uPedestalRadiusX"), framePedRadiusX)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uPedestalRadiusY"), framePedRadiusY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uRingOuterScale"), stage.ringOuterScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uTickCount"), stage.tickCount.toFloat())
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progPedestal, "uAuraColor"), smoothRgb[0], smoothRgb[1], smoothRgb[2])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uChargeBlend"), chargeBlend)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uLowBatPulse"), lowBatPulse)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uFloorGlowCap"), stage.floorGlowCap)
        val surgeGain = motionBus.state.energyPulseGain * activeCustomPedestalIntensity
        val pillarChargeMult = if (localChargeFxIndex == 1 && chargeBlend > 0.1f) 2.2f else 1.0f
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uRingGain"), stage.ringGain * surgeGain)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uPillarStrength"), cfg.pillarStrength * surgeGain * pillarChargeMult)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uSparkSize"), cfg.sparkSize)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uSparkIntensity"), cfg.sparkIntensity * surgeGain * effFx.densityScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestal, "uTapAge"), tapAge)
        drawBoundQuad(progPedestal)
    }

    private fun drawLayer3Filament3D(frameTimeNanos: Long, dt: Float) {
        val fr = filamentRenderer ?: return
        val st = filamentSurfaceTexture ?: return
        if (progOesChar == 0 || oesCharTexId == 0) return

        fr.renderFrame(
            frameTimeNanos = frameTimeNanos,
            deltaSec = dt,
            elapsedSec = elapsedSec,
            auraR = smoothRgb[0],
            auraG = smoothRgb[1],
            auraB = smoothRgb[2],
            chargeBlend = chargeBlend
        )
        try {
            st.updateTexImage()
            st.getTransformMatrix(oesTexMatrix)
        } catch (_: Exception) {
            return
        }

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(progOesChar)

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progOesChar, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progOesChar, "uTexMatrix"), 1, false, oesTexMatrix, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progOesChar, "uAuraColor"), smoothRgb[0], smoothRgb[1], smoothRgb[2])
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progOesChar, "uTapPos"), tapPosX, tapPosY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progOesChar, "uTapAge"), tapAge)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progOesChar, "uChargeScanDir"), chargeScanDir)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progOesChar, "uChargeScanProgress"), chargeScanProgress)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesCharTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progOesChar, "uOesTex"), 0)
        drawBoundQuad(progOesChar)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
    }

    private fun drawLayer3Character25D(
        aspect: Float,
        anchorScreenX: Float,
        anchorScreenY: Float,
        stage: StageManifest,
        usePerCharacterAuraColor: Boolean
    ) {
        if (progCharacter == 0 || texChar == 0) return
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(progCharacter)

        val charAspect = charImgW.toFloat() / charImgH.toFloat()
        val homeSubjScale = 1.0f + (activeThemeSet.homeScreen.subjectScale - 1.0f) * homeBlurProgress
        val baseHeightNorm = (activeCharacter.scale * homeSubjScale).coerceIn(0.28f, 0.92f)
        val quadHeightNorm = baseHeightNorm * CHAR_OVERSCAN_SCALE
        val quadWidthNorm = (quadHeightNorm * charAspect) / aspect
        val effectiveFootY = stage.footAnchorY.coerceIn(0.50f, 1.00f)
        val topNorm = anchorScreenY - (effectiveFootY * quadHeightNorm)
        val bottomNorm = topNorm + quadHeightNorm
        val leftNorm = anchorScreenX - quadWidthNorm * 0.5f
        val rightNorm = leftNorm + quadWidthNorm

        val ndcLeft = leftNorm * 2f - 1f
        val ndcRight = rightNorm * 2f - 1f
        val ndcBottom = 1f - bottomNorm * 2f
        val ndcTop = 1f - topNorm * 2f

        val localTapX = ((tapPosX - leftNorm) / quadWidthNorm.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        val localTapY = ((tapPosY - topNorm) / quadHeightNorm.coerceAtLeast(0.05f)).coerceIn(0f, 1f)

        val auraR = if (usePerCharacterAuraColor) charAuraSmoothRgb[0] else smoothRgb[0]
        val auraG = if (usePerCharacterAuraColor) charAuraSmoothRgb[1] else smoothRgb[1]
        val auraB = if (usePerCharacterAuraColor) charAuraSmoothRgb[2] else smoothRgb[2]

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progCharacter, "uRect"), ndcLeft, ndcBottom, ndcRight, ndcTop)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progCharacter, "uAuraColor"), auraR, auraG, auraB)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progCharacter, "uTexelSize"), 1f / charImgW.toFloat(), 1f / charImgH.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uTime"), elapsedSec)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uBreathPhase"), activeAnimator.getBreathingPhase())
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(progCharacter, "uBreathAmp"),
            activeAnimator.getBreathingAmplitude() * activeRig9PartEvaluator.effectiveBreathMult
        )
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uFootAnchorY"), effectiveFootY)
        val windMult = motionBus.state.windSwayStrength
        val rimPulseBoost = 1.0f + motionBus.state.chargingSurgeProgress * 0.55f + motionBus.state.audioPulse * 0.25f
        val effectiveRimStrength = (if (bodyIsTrueAlpha) activeCharacter.rimLightStrength else (activeCharacter.rimLightStrength * 0.42f)) * rimPulseBoost
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uOuterRimOnly"), if (activeCharacter.outerRimOnly || !bodyIsTrueAlpha) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uRimStrength"), effectiveRimStrength)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uRimWidthPx"), activeCharacter.rimWidthPx)
        val motionDamp = if (localReduceMotionActive) 0.25f else 1.0f
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(progCharacter, "uHairSwayAmp"),
            activeCharacter.hairSwayAmp * windMult * activeRig9PartEvaluator.effectiveHairSwayMult * motionDamp
        )
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(progCharacter, "uClothSwayAmp"),
            activeCharacter.clothSwayAmp * windMult * activeRig9PartEvaluator.effectiveClothSwayMult * motionDamp
        )
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uChargeBlend"), chargeBlend)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uChargeGlowBoost"), activeCharacter.chargeGlowBoost)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uBlinkWeight"), activeAnimator.getBlinkWeight())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uHasBlinkTex"), if (hasBlinkTex) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uHasSwayMask"), if (hasSwayMask) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uHasDepthMap"), if (hasDepthMap) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uHasPackedMaps"), if (hasPackedMaps) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uHasNormalMap"), if (hasNormalMap) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uHasEmissiveMap"), if (hasEmissiveMap) 1.0f else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uHasSmileTex"), if (hasSmileTex) 1.0f else 0.0f)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progCharacter, "uGyro"), effectiveGyroBuf[0], effectiveGyroBuf[1])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uDepthStrength"), activeCharacter.depthStrength)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uSpecularStrength"), activeCharacter.specularStrength)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uLedSyncStrength"), activeCharacter.ledSyncStrength)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uGreetBlend"), activeAnimator.getGreetBlend())
        GLES20.glUniform2f(
            GLES20.glGetUniformLocation(progCharacter, "uSpringOffset"),
            (activeAnimator.getSpringTiltX() + activeRig9PartEvaluator.effectiveSpringOffsetX).coerceIn(-0.08f, 0.08f),
            (activeAnimator.getSpringNodY() + activeRig9PartEvaluator.effectiveSpringOffsetY).coerceIn(-0.04f, 0.04f)
        )
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progCharacter, "uTapPos"), localTapX, localTapY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uTapAge"), tapAge)
        val effNightDim = max(activeNightState.dimFactor, activeDualScene.extraStageDim)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uChargeScanDir"), chargeScanDir)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uChargeScanProgress"), chargeScanProgress)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uNightDim"), effNightDim)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uSilhouetteFactor"), activeDualScene.silhouetteFactor)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uTapFxStyle"), localTapFxIndex.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharacter, "uChargeFxStyle"), localChargeFxIndex.toFloat())

        // Strictly 7 Texture Units (Units 0..6 <= 8 GLES 2.0 minimum)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texChar)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progCharacter, "uCharTex"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasBlinkTex) texBlink else texDummyTransparent)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progCharacter, "uBlinkTex"), 1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasSwayMask) texSwayMask else texDummyTransparent)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progCharacter, "uSwayMaskTex"), 2)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasDepthMap) texDepthOrPacked else texDummyTransparent)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progCharacter, "uDepthTex"), 3)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE4)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasNormalMap) texNormal else texDummyTransparent)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progCharacter, "uNormalTex"), 4)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE5)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasEmissiveMap) texEmissive else texDummyTransparent)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progCharacter, "uEmissiveTex"), 5)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE6)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasSmileTex) texSmile else texDummyTransparent)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progCharacter, "uSmileTex"), 6)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        drawBoundQuad(progCharacter)

        // Explicitly unbind GL_TEXTURE_2D across Units 6..0 to prevent descriptor hazards with Unit 7 OES
        for (unitIdx in 6 downTo 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unitIdx)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        }
    }

    private fun drawLayer35PedestalFront(aspect: Float, lowBatPulse: Float, cfg: StageTuningConfig, stage: StageManifest, effectiveShowChar: Boolean) {
        if (progPedestalFront == 0) return
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
        GLES20.glUseProgram(progPedestalFront)

        val pedScaleX = if (stage.isStageUv) frameStageUvScaleX else 1.0f
        val pedScaleY = if (stage.isStageUv) frameStageUvScaleY else 1.0f
        val pedShiftX = if (stage.isStageUv) frameStageShiftX else 0.0f
        val pedShiftY = if (stage.isStageUv) frameStageShiftY else 0.0f
        val effFx = VisualVarietyCore.resolveEffectiveFxParams(localFxDensityLevel, thermalThrottled)

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progPedestalFront, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uTime"), elapsedSec * effFx.speedScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uPhase"), phaseAcc * effFx.speedScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uAspect"), aspect)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPedestalFront, "uStageUvScale"), pedScaleX, pedScaleY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPedestalFront, "uStageShift"), pedShiftX, pedShiftY)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPedestalFront, "uPedestalCenter"), stage.anchorX, stage.anchorY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uPedestalRadiusX"), framePedRadiusX)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uPedestalRadiusY"), framePedRadiusY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uRingOuterScale"), stage.ringOuterScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uTickCount"), stage.tickCount.toFloat())
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progPedestalFront, "uAuraColor"), smoothRgb[0], smoothRgb[1], smoothRgb[2])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uChargeBlend"), chargeBlend)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uLowBatPulse"), lowBatPulse)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uRingGain"), stage.ringGain * activeCustomPedestalIntensity)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uSparkSize"), cfg.sparkSize)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uSparkIntensity"), cfg.sparkIntensity * activeCustomPedestalIntensity * effFx.densityScale)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPedestalFront, "uTapPos"), tapPosX, tapPosY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uTapAge"), tapAge)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progPedestalFront, "uShowCharacter"), if (effectiveShowChar) 1.0f else 0.0f)
        drawBoundQuad(progPedestalFront)
    }

    /**
     * Queue 5 -> Queue 9B-1 Per-Character Procedural Aura & FX Pass (8 styles, STRICTLY 0 Texture Samplers, Zero-GC).
     * Auto-throttles FX speed & particle density down to LOW when ThermalStatus >= MODERATE.
     */
    private fun drawLayer2Or35CharacterAuraFx(
        isFrontPass: Boolean,
        aspect: Float,
        anchorX: Float,
        anchorY: Float,
        lowBatPulse: Float,
        motionState: ActivityMotionState
    ) {
        if (progCharAuraFx == 0) return
        val spec = activeCharAuraSpec
        val styleIdx = spec.shaderStyleIndex()
        if (styleIdx < 0) return

        val effFx = VisualVarietyCore.resolveEffectiveFxParams(localFxDensityLevel, thermalThrottled)
        val effAnchorX = (anchorX + spec.anchorOffsetX).coerceIn(0.05f, 0.95f)
        val effAnchorY = (anchorY + spec.anchorOffsetY).coerceIn(0.25f, 0.96f)
        val tapWave = ((1.0f - tapAge).coerceIn(0.0f, 1.0f) * spec.tapPulseGain).coerceIn(0.0f, 1.5f)
        val unlockWave = (motionState.unlockWakePulse * spec.unlockWaveGain).coerceIn(0.0f, 1.5f)
        val chargeFactor = (chargeBlend * spec.chargeBoostGain + motionState.chargingSurgeProgress * 0.45f).coerceIn(0.0f, 1.8f)
        val mixerIntensityScale = if (isCustomStudioPackActive()) activeCustomPedestalIntensity else 1.0f
        val effIntensity = (spec.fxIntensity * mixerIntensityScale * (0.90f + 0.10f * motionState.energyPulseGain)).coerceIn(0.0f, 1.5f)
        if (effIntensity < 0.005f) return

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
        GLES20.glUseProgram(progCharAuraFx)

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progCharAuraFx, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uTime"), elapsedSec)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uPhase"), phaseAcc)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uAspect"), aspect)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progCharAuraFx, "uAnchor"), effAnchorX, effAnchorY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uTilt"), spec.tilt)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uRadiusScale"), spec.radiusScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uAuraStyle"), styleIdx.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uPassMode"), if (isFrontPass) 1.0f else 0.0f)
        GLES20.glUniform3f(
            GLES20.glGetUniformLocation(progCharAuraFx, "uAuraColor"),
            charAuraSmoothRgb[0],
            charAuraSmoothRgb[1],
            charAuraSmoothRgb[2]
        )
        GLES20.glUniform3f(
            GLES20.glGetUniformLocation(progCharAuraFx, "uAuraSecondaryColor"),
            localThemeSecondaryRgb[0],
            localThemeSecondaryRgb[1],
            localThemeSecondaryRgb[2]
        )
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uFxIntensity"), effIntensity)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uSparkDensity"), (spec.sparkDensity * effFx.densityScale).coerceIn(0f, 1.5f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uChargeBlend"), chargeFactor)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uTapWave"), tapWave)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uUnlockWave"), unlockWave)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uLowBatPulse"), lowBatPulse)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uTapFxStyle"), localTapFxIndex.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uChargeFxStyle"), localChargeFxIndex.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uFxSpeedScale"), effFx.speedScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCharAuraFx, "uFxMaxSparks"), effFx.maxActiveSparks.toFloat())
        drawBoundQuad(progCharAuraFx)
    }

    /**
     * V3.4.0 Layer 3.5 Procedural GLSL Weather FX Overlay (0 Texture Samplers).
     * Automatically skips when Thermal >= MODERATE, RamDowngrade active, Eco Mode active, or suppressed by Dual-Scene.
     */
    private fun drawLayer35WeatherFx() {
        if (progWeatherFx == 0 || !localWeatherFxEnabled) return
        if (thermalThrottled || MediaCodecLeaseGuard.shouldBlockHybridGl() || localQuickEcoActive) return
        if (localFpsProfile == WallpaperPrefs.FPS_30 || localFpsProfile == WallpaperPrefs.FPS_ECO) return
        if (activeDualScene.suppressWeatherFx) return

        val snap = activeWeatherSnapshot
        val weatherType = snap.resolveShaderWeatherType(localWeatherFxEnabled)
        val motionBoost = 0.88f + 0.12f * motionBus.state.windSwayStrength
        val intensity = (snap.fxIntensity.scale * motionBoost).coerceIn(0.0f, 1.0f)
        if (weatherType < 0.5f || intensity <= 0.01f) return

        resolveStageBrightnessParityInto(
            isPreviewMode = isPreviewMode,
            isVideoSurface = useHybridVideoOes,
            pedestalFxEnabled = false,
            stageRingDim = localStageRingDim,
            amoledDimEnabled = localAmoledDim,
            isNightActive = activeNightState.isNightActive,
            nightDimFactor = activeNightState.dimFactor,
            dualSceneLockActive = activeDualScene.isLockScreenActive,
            dualSceneExtraStageDim = activeDualScene.extraStageDim,
            dualSceneForceAmoled = activeDualScene.forceAmoled,
            homeDimOverlayAlpha = activeThemeSet.homeScreen.dimOverlayAlpha,
            readabilityScrimAlpha = localReadabilityScrim,
            colorGradeIndex = localColorGradeIndex,
            outBuf = brightnessParityBuf
        )
        val effNightDim = brightnessParityBuf[PARITY_IDX_NIGHT_DIM]
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(progWeatherFx)

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progWeatherFx, "uRect"), -1f, -1f, 1f, 1f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progWeatherFx, "uTime"), elapsedSec)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progWeatherFx, "uResolution"), surfaceWidth.toFloat(), surfaceHeight.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progWeatherFx, "uWeatherType"), weatherType)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progWeatherFx, "uWeatherIntensity"), intensity)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progWeatherFx, "uPm25Normalized"), snap.pm25Normalized())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progWeatherFx, "uStormFlash"), if (snap.stormFlashEnabled) stormFlashLevel else 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progWeatherFx, "uNightDim"), effNightDim)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progWeatherFx, "uParallaxOffset"), effectiveGyroBuf[0], effectiveGyroBuf[1])
        drawBoundQuad(progWeatherFx)
    }

    /**
     * V3.4.4 -> V3.7.2 Layer 1.5 Depth-Effect Real-Time Clock Pass (5 Font Styles, 12h/24h, Show Date,
     * Zero-GC OLED Burn-In Micro-Shift +/- 1..2 px; reuses 1-sampler HOLO_HUD_FRAG, leaves DepthClockRenderer locked).
     */
    private fun drawLayer15DepthClock(aspect: Float, motionState: ActivityMotionState) {
        val dcr = depthClockRenderer ?: return
        if (progHud == 0 || texDepthClock == 0) return

        val compactWeather = if (motionState.weatherFxActive) {
            val tempLabel = TemperatureUnitHelper.formatCompactTemp(motionState.weatherTempC, localUseFahrenheit)
            "$tempLabel • PM${motionState.weatherPm25.toInt()}"
        } else {
            motionState.dayTimePhase.shortCode
        }
        val dirty = dcr.updateIfNeeded(
            hour24 = motionState.hour24,
            minute = motionState.minute,
            is24Hour = localDepthClock24Hour,
            dateShort = motionState.dateShortFormatted,
            showDate = localDepthClockShowDate,
            frameStyle = localDepthClockStyle,
            fontStyle = localDepthClockFontStyle,
            compactInfo = compactWeather
        )
        if (dirty) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texDepthClock)
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, dcr.bitmap)
        }

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(progHud)

        val clockWidthNorm = (0.86f * localDepthClockScale).coerceIn(0.56f, 0.96f)
        val clockTexAspect = DepthClockTypographyRenderer.TEX_WIDTH.toFloat() / DepthClockTypographyRenderer.TEX_HEIGHT.toFloat()
        val clockHeightNorm = (clockWidthNorm * aspect) / clockTexAspect
        val centerY = localDepthClockYPct.coerceIn(0.10f, 0.28f) + 0.07f - effectiveGyroBuf[1] * 0.008f
        val centerX = 0.50f + effectiveGyroBuf[0] * 0.010f
        val oledDxNdc = (oledShiftPxBuf[0] * 2f) / surfaceWidth.coerceAtLeast(1).toFloat()
        val oledDyNdc = -(oledShiftPxBuf[1] * 2f) / surfaceHeight.coerceAtLeast(1).toFloat()
        val ndcLeft = (centerX - clockWidthNorm * 0.5f) * 2f - 1f + oledDxNdc
        val ndcRight = (centerX + clockWidthNorm * 0.5f) * 2f - 1f + oledDxNdc
        val ndcTop = 1f - (centerY - clockHeightNorm * 0.5f) * 2f + oledDyNdc
        val ndcBottom = 1f - (centerY + clockHeightNorm * 0.5f) * 2f + oledDyNdc

        val phase = motionState.dayTimePhase
        val clkR = (smoothRgb[0] * 0.55f + phase.tintR * 0.45f).coerceIn(0.0f, 1.0f)
        val clkG = (smoothRgb[1] * 0.55f + phase.tintG * 0.45f).coerceIn(0.0f, 1.0f)
        val clkB = (smoothRgb[2] * 0.55f + phase.tintB * 0.45f).coerceIn(0.0f, 1.0f)
        val effNightDim = max(activeNightState.dimFactor, activeDualScene.extraStageDim)
        val clockOpacity = if (activeNightState.isNightActive) 0.54f else 0.78f

        GLES20.glUniform4f(GLES20.glGetUniformLocation(progHud, "uRect"), ndcLeft, ndcBottom, ndcRight, ndcTop)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(progHud, "uAuraColor"), clkR, clkG, clkB)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uTime"), elapsedSec)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uChargeBlend"), chargeBlend)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloOpacity"), clockOpacity)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloScanline"), 0.14f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloGlow"), 0.36f + motionState.chargingSurgeProgress * 0.25f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloFlicker"), 0.04f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloShadowBackdrop"), 0.16f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uLowBatPulse"), 0.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uGreetAlpha"), 1.0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uNightDim"), effNightDim)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texDepthClock)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progHud, "uHudTex"), 0)
        drawBoundQuad(progHud)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    private fun drawLayer4HudAndBar(aspect: Float, lowBatPulse: Float, cfg: StageTuningConfig) {
        val hr = hudRenderer
        if (progHud != 0 && texHud != 0 && hr != null) {
            if (hudForceDirty) {
                hudForceDirty = false
                hr.markDirty()
            }
            val greetText = if (activeAnimator.isGreetingActive()) activeAnimator.getGreetText() else ""
            val dirty = hr.updateIfNeeded(targetBatteryPercent, targetCharging, greetText)
            if (dirty) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texHud)
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, hr.bitmap)
            }
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUseProgram(progHud)

            val hudWidthNorm = (0.74f * cfg.holoScale).coerceIn(0.35f, 0.92f)
            val hudAspect = HudBitmapRenderer.HUD_TEX_WIDTH.toFloat() / HudBitmapRenderer.HUD_TEX_HEIGHT.toFloat()
            val hudHeightNorm = (hudWidthNorm * aspect) / hudAspect
            val hudCenterY = (cfg.hudY - 1.2f) / 100f
            val hudTopNorm = hudCenterY - hudHeightNorm * 0.5f
            val hudBottomNorm = hudCenterY + hudHeightNorm * 0.5f

            val oledDxNdc = (oledShiftPxBuf[0] * 2f) / surfaceWidth.coerceAtLeast(1).toFloat()
            val oledDyNdc = -(oledShiftPxBuf[1] * 2f) / surfaceHeight.coerceAtLeast(1).toFloat()
            val ndcLeft = (0.5f - hudWidthNorm * 0.5f) * 2f - 1f + oledDxNdc
            val ndcRight = (0.5f + hudWidthNorm * 0.5f) * 2f - 1f + oledDxNdc
            val ndcBottom = 1f - hudBottomNorm * 2f + oledDyNdc
            val ndcTop = 1f - hudTopNorm * 2f + oledDyNdc

            GLES20.glUniform4f(GLES20.glGetUniformLocation(progHud, "uRect"), ndcLeft, ndcBottom, ndcRight, ndcTop)
            GLES20.glUniform3f(GLES20.glGetUniformLocation(progHud, "uAuraColor"), smoothRgb[0], smoothRgb[1], smoothRgb[2])
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uTime"), elapsedSec)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uChargeBlend"), chargeBlend)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloOpacity"), cfg.holoOpacity)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloScanline"), cfg.holoScanline)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloGlow"), cfg.holoGlow)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloFlicker"), cfg.holoFlicker)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uHoloShadowBackdrop"), cfg.holoShadowBackdrop)
            val effNightDim = max(activeNightState.dimFactor, activeDualScene.extraStageDim)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uLowBatPulse"), lowBatPulse)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uGreetAlpha"), activeAnimator.getGreetBlend())
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progHud, "uNightDim"), effNightDim)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texHud)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(progHud, "uHudTex"), 0)
            drawBoundQuad(progHud)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        }

        if (progBar != 0) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUseProgram(progBar)

            val barH = cfg.energyBarHeight * 2f
            val raisedOffsetNdc = (cfg.energyBarBottomPct / 100f) * 2f
            val barBottomNdc = -1f + raisedOffsetNdc
            val barTopNdc = barBottomNdc + barH

            GLES20.glUniform4f(GLES20.glGetUniformLocation(progBar, "uRect"), -0.84f, barBottomNdc, 0.84f, barTopNdc)
            GLES20.glUniform3f(GLES20.glGetUniformLocation(progBar, "uAuraColor"), smoothRgb[0], smoothRgb[1], smoothRgb[2])
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progBar, "uBatteryFill"), targetBatteryPercent / 100f)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progBar, "uChargeBlend"), chargeBlend)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progBar, "uTime"), elapsedSec)
            drawBoundQuad(progBar)
        }
    }

    private fun drawBoundQuad(program: Int) {
        val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
        val uvLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        if (posLoc < 0 || uvLoc < 0) return
        quadBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuffer)
        quadBuffer.position(2)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(uvLoc)
    }

    /**
     * V3.5.0 -> V3.7.3 One-Time Pre-Blur Generator (1/2 downsampled + 2-pass separable box blur).
     * Bounded pass radius prevents 1/4-scale ~64px over-blur smudges while staying 0% runtime blur cost.
     */
    private fun buildPreBlurredStageBitmap(src: Bitmap, blurRadiusPx: Int): Bitmap? {
        val r = computeBoundedStageBlurPassRadius(blurRadiusPx)
        if (r <= 0 || src.isRecycled) return null
        return try {
            val dw = (src.width / 2).coerceIn(180, 540)
            val dh = (src.height / 2).coerceIn(320, 960)
            val small = Bitmap.createScaledBitmap(src, dw, dh, true)
            val out = small.copy(Bitmap.Config.ARGB_8888, true)
            if (small !== src && !small.isRecycled) small.recycle()

            val pix = IntArray(dw * dh)
            val tmp = IntArray(dw * dh)
            out.getPixels(pix, 0, dw, 0, 0, dw, dh)

            for (pass in 0 until 2) {
                // Horizontal box pass
                for (y in 0 until dh) {
                    val row = y * dw
                    for (x in 0 until dw) {
                        var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                        val x0 = (x - r).coerceAtLeast(0)
                        val x1 = (x + r).coerceAtMost(dw - 1)
                        for (kx in x0..x1) {
                            val c = pix[row + kx]
                            sr += (c ushr 16) and 0xFF
                            sg += (c ushr 8) and 0xFF
                            sb += c and 0xFF
                            cnt++
                        }
                        tmp[row + x] = (0xFF shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sb / cnt)
                    }
                }
                // Vertical box pass
                for (x in 0 until dw) {
                    for (y in 0 until dh) {
                        var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                        val y0 = (y - r).coerceAtLeast(0)
                        val y1 = (y + r).coerceAtMost(dh - 1)
                        for (ky in y0..y1) {
                            val c = tmp[ky * dw + x]
                            sr += (c ushr 16) and 0xFF
                            sg += (c ushr 8) and 0xFF
                            sb += c and 0xFF
                            cnt++
                        }
                        pix[y * dw + x] = (0xFF shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sb / cnt)
                    }
                }
            }
            out.setPixels(pix, 0, dw, 0, 0, dw, dh)
            out
        } catch (_: Throwable) {
            null
        }
    }

    private fun releaseGlAndEgl(skipMainPlayerRelease: Boolean = false) {
        releaseHybridVideoResources(skipMainPlayerRelease = skipMainPlayerRelease)
        releaseFilamentResources()
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
            texStage = deleteTextureSafe(texStage)
            texStageBlurred = deleteTextureSafe(texStageBlurred)
            texCustomStudioCutout = deleteTextureSafe(texCustomStudioCutout)
            release2DCharacterTextures()
            texDummyTransparent = deleteTextureSafe(texDummyTransparent)
            texHud = deleteTextureSafe(texHud)
            texDepthClock = deleteTextureSafe(texDepthClock)
            companionRenderer.releaseGl()
            val progs = intArrayOf(progStage, progStageVideoOes, progPedestal, progPedestalFront, progCharacter, progOesChar, progWeatherFx, progHud, progBar, progStudioCutout, progStudioProceduralBg, progCharAuraFx)
            for (p in progs) {
                if (p != 0) GLES20.glDeleteProgram(p)
            }
        }
        companionPhysics.setInteractive(false)
        progStage = 0
        progStageVideoOes = 0
        progPedestal = 0
        progPedestalFront = 0
        progCharacter = 0
        progOesChar = 0
        progWeatherFx = 0
        progHud = 0
        progBar = 0
        progStudioCutout = 0
        progStudioProceduralBg = 0
        progCharAuraFx = 0

        hudRenderer?.release()
        hudRenderer = null
        depthClockRenderer?.release()
        depthClockRenderer = null

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
            }
            EGL14.eglTerminate(eglDisplay)
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
        activeSurfaceHolder = null
    }
}
// EOF_VERIFIED: ModularStageRenderer.kt
