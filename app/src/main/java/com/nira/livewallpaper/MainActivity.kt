package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.nira.livewallpaper.companion.rig.CompanionVaultUiBinder
import com.nira.livewallpaper.onboarding.FirstTimeOnboardingUiBinder
import com.nira.livewallpaper.ranking.LocalRankTracker
import com.nira.livewallpaper.review.PlayInAppReviewHelper
import com.nira.livewallpaper.settings.OemDeviceSetupHelper
import com.nira.livewallpaper.ui.CompanionStoreVaultTabBinder
import com.nira.livewallpaper.ui.DesignSystemV2Tokens
import com.nira.livewallpaper.ui.NavFiveCategoryController
import com.nira.livewallpaper.ui.NiraHapticHelper
import com.nira.livewallpaper.ui.ProfileSettingsV2UiBinder
import com.nira.livewallpaper.ui.QuickFxDemoStripBinder
import com.nira.livewallpaper.ui.StudioHubBentoUiBinder
import com.nira.livewallpaper.ui.VisualVarietyUiBinder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * NIRA 01 Live Wallpaper — V3.7.2 (VC 38 • Queue 9B-1 Visual Variety Pack Part 1/2).
 * Pure android.app.Activity + SurfaceView + Edge-to-Edge WindowInsets (API 26-36, Zero AppCompat Bloat).
 *
 * Preserves 100% of V3.1.2-V3.7.1 capabilities: Dual-Blackbox V2, Hybrid GL 3-Layer Rescue, Smart Dock 3 Forms,
 * 10-Theme Global Store, Photo/Video Studio & 6-Layer Mixer, Per-Character 8-Style Aura/FX, Mini Companion 30 mm Cutout Rig,
 * Zero-PII In-App Feedback Box, 5-Category Floating Glass Bottom Bar, Onboarding 30s, OEM Setup Helper, Local Rank,
 * 12 Color Moods (Dual-Tone One-Sync), 5 Depth Clock Fonts + OLED Shift, Trigger-Only Living Video, and Haptic Feedback.
 */
class MainActivity : Activity(), SurfaceHolder.Callback {

    companion object {
        private const val APP_VERSION_DISPLAY = "V3.7.5 (VC 41)"
        private const val REQ_IMPORT_PATCH_ZIP = 2101
        private const val REQ_IMPORT_LOCAL_VIDEO = 2102
        private const val REQ_PICK_STUDIO_PHOTO = 2103
        private const val REQ_PICK_STUDIO_VIDEO = 2104
        private const val REQ_GOOGLE_SIGN_IN = 2301
        private const val REQ_GOOGLE_REAUTH_DELETE = 2302

        private const val URL_PRIVACY_POLICY = "https://redgorn123-coder.github.io/NIRA-01-LiveWallpaper/privacy.html"
        private const val URL_TERMS_OF_USE = "https://redgorn123-coder.github.io/NIRA-01-LiveWallpaper/terms.html"
        private const val URL_DELETE_ACCOUNT = "https://redgorn123-coder.github.io/NIRA-01-LiveWallpaper/delete-account.html"

        // Queue 7A 5-Category Navigation (0..4) + Full-Bleed Live Stage Preview (-1)
        private const val NAV_THEMES = -1
        private const val NAV_STORE = NavFiveCategoryController.CAT_STORE
        private const val NAV_WIDGETS = NavFiveCategoryController.CAT_LIBRARY
        private const val NAV_STUDIO = NavFiveCategoryController.CAT_STUDIO
        private const val NAV_VAULT = NavFiveCategoryController.CAT_PROFILE
        private const val NAV_SETTINGS = NavFiveCategoryController.CAT_SETTINGS

        private const val COLOR_OBSIDIAN = 0xFF000000.toInt()
        private const val COLOR_GLASS_DOCK = 0xDE07101E.toInt()
        private const val COLOR_GLASS_SHEET = 0xF2060D19.toInt()
        private const val COLOR_CARD_BG = 0xFF121216.toInt()
        private const val COLOR_CYBER = 0xFF4CE0FF.toInt()
        private const val COLOR_EMERALD = 0xFF0DF5AD.toInt()
        private const val COLOR_ROYAL = 0xFFF5D061.toInt()
        private const val COLOR_DANGER = 0xFFFF4D6D.toInt()
        private const val COLOR_BORDER = 0xFF262A38.toInt()
    }

    private enum class PreviewEnginePath {
        NONE,
        DIRECT_VIDEO,
        GL_STAGE
    }

    private lateinit var firebaseAuthProvider: FirebaseAuthProvider
    private lateinit var playUpdateCoordinator: PlayUpdateCoordinator
    private var playBillingManager: PlayBillingManager? = null
    private var billingStoreUiHandles: HybridBillingUiBinder.UiHandles? = null
    private var widgetConfigUiHandles: WidgetConfigUiBinder.UiHandles? = null
    private var downloadsTabUiHandles: DownloadsTabUiBinder.UiHandles? = null
    private var myStudioLibraryHandles: PhotoStudioUiBinder.LibraryHandles? = null
    private var selectLibrarySubModeAction: ((Int) -> Unit)? = null
    private var selectStoreSubTabAction: ((Int) -> Unit)? = null
    private var customizeSheetUiHandles: CustomizeSheetUiBinder.UiHandles? = null
    private var charAuraFxUiHandles: CharacterAuraFxUiBinder.UiHandles? = null
    private var visualVarietyUiHandles: VisualVarietyUiBinder.VarietyHandles? = null
    private var companionVaultUiHandles: CompanionVaultUiBinder.UiHandles? = null
    private var feedbackUiHandles: FeedbackUiBinder.UiHandles? = null
    private var themeStoreUiHandles: ThemeLaunchStoreUiBinder.UiHandles? = null
    private var bottomBarHandles: NavFiveCategoryController.BottomBarHandles? = null
    private var quickFxStripHandles: QuickFxDemoStripBinder.StripHandles? = null
    private var storeIconsSubHandles: ProfileSettingsV2UiBinder.RefreshHandles? = null
    private var storeCompanionSubHandles: CompanionStoreVaultTabBinder.UiHandles? = null
    private var vaultCompanionSubHandles: CompanionStoreVaultTabBinder.UiHandles? = null
    private var libAllSubHandles: ProfileSettingsV2UiBinder.RefreshHandles? = null
    private var libPhotosSubHandles: ProfileSettingsV2UiBinder.RefreshHandles? = null
    private var libVideosSubHandles: ProfileSettingsV2UiBinder.RefreshHandles? = null
    private var settingsV2Handles: ProfileSettingsV2UiBinder.RefreshHandles? = null
    private var profileRankCardHandles: ProfileSettingsV2UiBinder.RefreshHandles? = null
    private var currentSession: AuthSession? = null
    private var serverBaseEntitlements: UserEntitlements = UserEntitlements.defaultFree()
    private var currentEntitlements: UserEntitlements = UserEntitlements.defaultFree()
    private var signingShaShort: String = "UNKNOWN"
    private var deviceMaxHz: Float = 60f
    private var deviceSupports120Hz: Boolean = false
    private val ioExecutor = Executors.newSingleThreadExecutor()

    // Full-Bleed Live Preview (Unified Single-EGL-Surface + Singleton MediaCodecLeaseGuard)
    private var previewSurfaceView: SurfaceView? = null
    private var previewSurfaceHolder: SurfaceHolder? = null
    private var previewStageRenderer: ModularStageRenderer? = null
    private var previewGyro: GyroParallaxController? = null
    private var previewEnginePath: PreviewEnginePath = PreviewEnginePath.NONE
    private var previewSurfaceReady = false
    private var previewVideoFallback = false
    private var previewWidth = 1080
    private var previewHeight = 2400

    // V3.5.4 Draft Preview State (decoupled from committed live Home Wallpaper until Apply!)
    private var draftThemeMode: String = WallpaperPrefs.DEFAULT_THEME_MODE
    private var draftThemeId: String = ThemeCatalog.THEME_CYBERLAB_25D
    private var draftShowChar: Boolean = true
    private var draftVideoHud: Boolean = false
    private var hasUnappliedThemeDraft: Boolean = false

    private var previewParallaxOffset = 0.5f
    private var touchSlopPx = 20f
    private var stageDownX = 0f
    private var stageDownY = 0f
    private var stageDownMs = 0L
    private var stageLastDragX = 0f
    private var stageDragging = false
    private var previewCompanionClaimed = false
    private var previewCompanionDragging = false
    private var previewCompanionLastX = 0f
    private var previewCompanionLastY = 0f
    private var previewCompanionLastMs = 0L
    private var previewCompanionVelX = 0f
    private var previewCompanionVelY = 0f

    // Battery & Live Simulator State
    private var realBatteryPct = 72
    private var realCharging = false
    private var simBatteryPct = 72
    private var simCharging = false
    private var isSimulatingBattery = false
    private var receiverRegistered = false
    private var patchBusy = false
    private var cloudBusy = false

    // Queue 9A Ephemeral Live FX Demo & Post-First-Apply OEM Nudge State
    private var awaitingWallpaperPickerReturn = false
    private var quickDemoChargeActive = false
    private var quickDemoRainActive = false
    private var quickDemoPrevWeatherFxEnabled = false
    private var quickDemoPrevWeatherLiveEnabled = false
    private var quickDemoPrevWeatherSnapshot: WeatherSnapshot? = null
    private val quickDemoChargeResetRunnable = Runnable {
        stopQuickChargeDemoIfActive(notifyUi = true)
    }

    // UI Lifecycle, Debounced Sync & Re-Entrancy Guards (V3.3.2 Cold-Start + V3.3.3 Lease/Perf Hotfix)
    @Volatile private var isUiInitialized: Boolean = false
    private var isBindingControls: Boolean = false
    private val mainUiHandler = Handler(Looper.getMainLooper())
    @Volatile private var pendingWallpaperSyncOnPause: Boolean = false
    private val debouncedWallpaperReloadRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            pendingWallpaperSyncOnPause = false
            PatchManager.broadcastPatchUpdated(this, WallpaperPrefs.getActivePatchVersion(this))
            SmartDockStateManager.broadcastSync(this)
        }
    }

    // UI Navigation State
    private var activeNavTab = NAV_THEMES
    private var lastSelectedCategory = NAV_STORE
    private var activeCarouselIndex = 0
    private var uiHidden = false
    private var customizeSheetOpen = false
    private var customizeSheetExpanded = false

    private var safeTopPx = 0
    private var safeBottomPx = 0
    private var safeLeftPx = 0
    private var safeRightPx = 0

    // Core Chrome Views
    private lateinit var topBarContainer: LinearLayout
    private lateinit var safeModeBannerRow: LinearLayout
    private lateinit var safeModeBannerText: TextView
    private lateinit var oemNudgeBannerRow: LinearLayout
    private lateinit var oemNudgeBannerText: TextView
    private lateinit var headerSubtitleText: TextView
    private lateinit var liveStageToggleBtn: Button
    private lateinit var stageHintPill: TextView
    private lateinit var themeDockContainer: LinearLayout
    private lateinit var themeCarouselRow: LinearLayout
    private lateinit var themeVideoActionRow: LinearLayout
    private lateinit var btnUseThemeNow: Button
    private lateinit var btnOpenCustomize: Button
    private lateinit var bottomNavBar: LinearLayout
    private lateinit var categorySwipeHost: NavFiveCategoryController.SwipeConflictGuardFrameLayout
    private lateinit var restoreUiPillBtn: Button

    // Queue 7A 5-Category Overlays (Store / Library-Custom Vault / Studio Hub / Profile / System Settings)
    private lateinit var storeOverlayScroll: ScrollView
    private lateinit var widgetsOverlayScroll: ScrollView
    private lateinit var studioOverlayScroll: ScrollView
    private lateinit var vaultOverlayScroll: ScrollView
    private lateinit var settingsOverlayScroll: ScrollView
    private lateinit var dockOpacityLabel: TextView
    private lateinit var dockOpacitySeekBar: SeekBar
    private lateinit var dockFavoritesSummaryText: TextView
    private lateinit var dockPwaBridgeSwitch: Switch
    private lateinit var dockCardsContainer: LinearLayout

    // Customize Bottom Sheet ("🎛️ แต่ง")
    private lateinit var customizeScrim: View
    private lateinit var customizeSheetPanel: LinearLayout
    private lateinit var btnSheetSnapToggle: Button
    private lateinit var colorDriveRow: LinearLayout
    private lateinit var audioTriggerSwitch: Switch
    private lateinit var themeCatalogContainer: LinearLayout
    private var weatherFxUiHandles: WeatherFxUiBinder.UiHandles? = null
    private lateinit var stylePresetsContainer: LinearLayout
    private lateinit var standardSkinsContainer: LinearLayout
    private lateinit var extraCharListContainer: LinearLayout
    private lateinit var showCharSwitch: Switch
    private lateinit var videoHudOverlaySwitch: Switch
    private lateinit var localVideoStatusText: TextView
    private lateinit var realDotView: View
    private lateinit var realStatusText: TextView
    private lateinit var realSubText: TextView
    private lateinit var simReadoutText: TextView
    private lateinit var simSeekBar: SeekBar
    private lateinit var simChargeSwitch: Switch
    private lateinit var gyroSwitch: Switch
    private lateinit var gyroStrengthLabel: TextView
    private lateinit var gyroStrengthSeekBar: SeekBar
    private lateinit var unlockGreetingSwitch: Switch
    private lateinit var fpsButtonsRow: LinearLayout
    private lateinit var fpsHardwareNoteText: TextView
    private lateinit var parallaxSwitch: Switch
    private lateinit var dimmerLabelText: TextView
    private lateinit var dimmerSeekBar: SeekBar
    private lateinit var lab3dCard: LinearLayout
    private lateinit var exp3dSwitch: Switch
    private lateinit var exp3dScaleSection: LinearLayout
    private lateinit var qualityButtonsRow: LinearLayout

    // Tab 3 (Vault & Package) Controls
    private lateinit var vaultVersionBadgeText: TextView
    private lateinit var playUpdateBannerRow: LinearLayout
    private lateinit var playUpdateBannerText: TextView
    private lateinit var playUpdateActionBtn: Button
    private var playUpdateState: PlayUpdateCoordinator.UpdateUiState = PlayUpdateCoordinator.UpdateUiState.IDLE
    private lateinit var accountStatusText: TextView
    private lateinit var accountSubText: TextView
    private lateinit var slotsSummaryText: TextView
    private lateinit var btnGoogleSignIn: Button
    private lateinit var onlineActionsRow: LinearLayout
    private lateinit var btnCloudSyncNow: Button
    private lateinit var btnGoogleSignOut: Button
    private lateinit var btnDeleteAccount: Button
    private lateinit var patchUrlInput: EditText
    private lateinit var btnCloudPatch: Button
    private lateinit var btnImportZip: Button
    private lateinit var btnRollback: Button
    private lateinit var patchProgressBar: ProgressBar
    private lateinit var patchStatusText: TextView
    private lateinit var vaultCacheHeaderText: TextView
    private lateinit var vaultCacheContainer: LinearLayout
    private lateinit var autoCleanSwitch: Switch
    private lateinit var autoCleanIntervalRow: LinearLayout
    private lateinit var vaultCapRow: LinearLayout
    private lateinit var autoCleanStatsText: TextView
    private lateinit var diagnosticsText: TextView

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent != null && !isFinishing && !isDestroyed) {
                parseRealBatteryIntent(intent)
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocalePrefHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-Edge compliance for Android 15/16 (API 35/36)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WallpaperPrefs.migrateV311DefaultsIfNeeded(applicationContext)

        UiBreadcrumbTracker.loadPriorSessionIfNeeded(applicationContext)
        UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.APP_LAUNCH)

        // V3.5.3 Process-Scoped Cold-Boot Rescue Gate (runs BEFORE inflating preview SurfaceView!)
        val rescue = ProcessBootRescueGate.evaluateColdBootOnly(applicationContext, "MainActivity")
        if (rescue.rescued) {
            notifyWallpaperLocalReload(immediate = true)
        }

        touchSlopPx = ViewConfiguration.get(this).scaledTouchSlop.toFloat().coerceAtLeast(10f)
        CommercialWeatherProxyClient.registerWithRegistry()
        CloudflareReceiptVerifier.registerAsActiveVerifier()
        WeatherSyncScheduler.reconcileSchedule(applicationContext)
        firebaseAuthProvider = FirebaseAuthProvider(applicationContext)
        playUpdateCoordinator = PlayUpdateCoordinator(applicationContext)
        currentSession = firebaseAuthProvider.currentState()
        updateMergedEntitlements(serverBaseEntitlements)
        playBillingManager = PlayBillingManager(applicationContext) { snap: PlayBillingManager.BillingUiSnapshot, toastMsg: String? ->
            if (!isUiInitialized || isFinishing || isDestroyed) return@PlayBillingManager
            updateMergedEntitlements(serverBaseEntitlements, snap.ownedSkus)
            val nbDecision = CloudflareReceiptVerifier.reconcileActiveThemeNoBlackout(applicationContext, currentEntitlements)
            if (nbDecision.fallbackApplied) {
                notifyWallpaperLocalReload(immediate = true)
            }
            billingStoreUiHandles?.refresh(snap)
            themeStoreUiHandles?.refresh(currentEntitlements, snap.livePrices)
            downloadsTabUiHandles?.refresh(currentEntitlements)
            refreshColorDriveAndThemes()
            refreshWidgetsTabUi()
            refreshDiagnostics()
            if (!toastMsg.isNullOrBlank()) {
                Toast.makeText(this@MainActivity, toastMsg, Toast.LENGTH_LONG).show()
            }
        }
        signingShaShort = PatchManager.getAppSigningSha256Short(applicationContext)
        deviceMaxHz = LtpoFrameRateController.detectMaxSupportedRefreshRateHz(applicationContext)
        deviceSupports120Hz = LtpoFrameRateController.supports120Hz(applicationContext)

        draftThemeMode = WallpaperPrefs.getActiveThemeMode(this)
        draftThemeId = WallpaperPrefs.getActiveThemeId(this)
        draftShowChar = WallpaperPrefs.resolveShowCharacterForMode(this, draftThemeMode)
        draftVideoHud = WallpaperPrefs.isVideoHudOverlayEnabled(this)
        hasUnappliedThemeDraft = false
        activeCarouselIndex = themeModeToCarouselIndex(draftThemeMode)

        val gyro = GyroParallaxController(applicationContext)
        previewGyro = gyro
        previewStageRenderer = ModularStageRenderer(
            context = applicationContext,
            isPreviewMode = true,
            leaseOwnerTagOverride = "HybridGLPreview"
        ).apply {
            attachGyroController(gyro)
            setDisplayMaxRefreshRate(deviceMaxHz)
            setPreviewOverrides(buildPreviewOverrides())
        }

        // Strictly build and attach ALL View / lateinit var references BEFORE enabling UI callbacks or Sticky Broadcasts!
        setContentView(buildRootLayout())
        isUiInitialized = true
        applySafeInsetsToAllViews()

        // Safe final phase of onCreate(): read sticky battery state -> render full UI -> kick off async listeners
        readStickyBatteryOnce()
        val initIconAccent = IconPackVectorRenderer.resolveAccentArgb(
            applicationContext,
            WallpaperPrefs.getIconPackAccentMode(applicationContext),
            realBatteryPct,
            realCharging
        )
        SmartDockBitmapRenderer.syncIconStyleFromPrefs(applicationContext, initIconAccent)
        refreshAllUi()
        syncCrashlyticsNonPii()
        if (intent?.getStringExtra(IconPackRegistry.EXTRA_OPEN_NIRA_TAB) == IconPackRegistry.TAB_WEATHER_TARGET) {
            openCustomizeSheet()
            customizeSheetUiHandles?.selectTab(1)
        }
        playBillingManager?.startConnection()

        // Non-intrusive Google Play Flexible Update Check (Graceful Sideload No-Op)
        playUpdateCoordinator.checkForFlexibleUpdate { state: PlayUpdateCoordinator.UpdateUiState, msg: String ->
            runOnUiThread {
                if (!isUiInitialized || isFinishing || isDestroyed) return@runOnUiThread
                playUpdateState = state
                refreshPlayUpdateBanner(msg)
                refreshDiagnostics()
            }
        }

        val activeSession = currentSession
        if (activeSession != null && activeSession.mode == AuthMode.ONLINE) {
            runCloudVaultSync(activeSession, silent = true)
        }

        // Queue 7B: Offline Local-Only Rank Day Tracker, First-Time 30s Onboarding, & Polite Play Review
        val currentRankState = LocalRankTracker.recordAppOpenDay(applicationContext)
        profileRankCardHandles?.refresh()
        if (!rescue.rescued) {
            if (FirstTimeOnboardingUiBinder.shouldShowOnLaunch(WallpaperPrefs.isOnboardingCompleted(applicationContext))) {
                window.decorView.post {
                    if (!isFinishing && !isDestroyed) {
                        openOnboardingSetupGuide()
                    }
                }
            } else {
                PlayInAppReviewHelper.maybeRequestReviewIfEligible(
                    activity = this,
                    rankState = currentRankState
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (isUiInitialized && !isFinishing && !isDestroyed) {
            registerBatteryReceiverSafe()
            refreshDiagnostics()
        }
    }

    override fun onResume() {
        super.onResume()
        MediaCodecLeaseGuard.setMainActivityForeground(true)
        MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = false)
        deviceMaxHz = LtpoFrameRateController.detectMaxSupportedRefreshRateHz(applicationContext)
        deviceSupports120Hz = LtpoFrameRateController.supports120Hz(applicationContext)
        previewStageRenderer?.setDisplayMaxRefreshRate(deviceMaxHz)
        if (!hasUnappliedThemeDraft) {
            draftThemeMode = WallpaperPrefs.getActiveThemeMode(this)
            draftThemeId = WallpaperPrefs.getActiveThemeId(this)
            draftShowChar = WallpaperPrefs.resolveShowCharacterForMode(this, draftThemeMode)
            draftVideoHud = WallpaperPrefs.isVideoHudOverlayEnabled(this)
            activeCarouselIndex = themeModeToCarouselIndex(draftThemeMode)
            if (!previewSurfaceReady || activeNavTab != NAV_THEMES) {
                previewStageRenderer?.setPreviewOverrides(buildPreviewOverrides())
            }
        }
        if (previewSurfaceReady && activeNavTab == NAV_THEMES) {
            reconcilePreviewEngine(forceRestart = false)
        }
        playBillingManager?.onHostResume()
        if (awaitingWallpaperPickerReturn) {
            awaitingWallpaperPickerReturn = false
            maybeShowPostFirstApplyOemNudge()
        }
        if (isUiInitialized && !isFinishing && !isDestroyed) {
            refreshAllUi()
        }
    }

    override fun onPause() {
        MediaCodecLeaseGuard.setMainActivityForeground(false)
        mainUiHandler.removeCallbacks(debouncedWallpaperReloadRunnable)
        stopAllEphemeralFxDemos(notifyUi = false)
        // Release Preview MediaCodec lease IMMEDIATELY in onPause() before Home Screen Wallpaper becomes visible!
        setPreviewRenderRunning(false)
        previewStageRenderer?.flushFrameHistogramNow()
        previewStageRenderer?.releaseHybridVideoForPause()
        MediaCodecLeaseGuard.releasePreviewLeases("MAIN_ACTIVITY_PAUSE")
        UiBreadcrumbTracker.flush(applicationContext, force = false)
        if (pendingWallpaperSyncOnPause) {
            pendingWallpaperSyncOnPause = false
            PatchManager.broadcastPatchUpdated(this, WallpaperPrefs.getActivePatchVersion(this))
            SmartDockStateManager.broadcastSync(this)
        }
        super.onPause()
    }

    override fun onStop() {
        unregisterBatteryReceiverSafe()
        // Piggyback Smart Auto-Clean when leaving settings (Zero CPU wakeups!)
        SmartCacheCleaner.runPiggybackCleanupIfDue(applicationContext, forceNow = false)
        super.onStop()
    }

    override fun onDestroy() {
        isUiInitialized = false
        MediaCodecLeaseGuard.setMainActivityForeground(false)
        mainUiHandler.removeCallbacks(debouncedWallpaperReloadRunnable)
        playBillingManager?.release()
        playBillingManager = null
        widgetConfigUiHandles?.release()
        widgetConfigUiHandles = null
        downloadsTabUiHandles?.release()
        downloadsTabUiHandles = null
        myStudioLibraryHandles?.release()
        myStudioLibraryHandles = null
        companionVaultUiHandles?.releasePreviews()
        companionVaultUiHandles = null
        storeCompanionSubHandles?.release()
        storeCompanionSubHandles = null
        vaultCompanionSubHandles?.release()
        vaultCompanionSubHandles = null
        themeStoreUiHandles?.release()
        themeStoreUiHandles = null
        if (::playUpdateCoordinator.isInitialized) {
            playUpdateCoordinator.release()
        }
        previewSurfaceReady = false
        previewSurfaceHolder = null
        previewGyro?.stop()
        previewGyro = null
        previewStageRenderer?.stop()
        previewStageRenderer = null
        previewEnginePath = PreviewEnginePath.NONE
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Pure Framework Back handler")
    override fun onBackPressed() {
        when {
            customizeSheetOpen -> closeCustomizeSheet()
            activeNavTab != NAV_THEMES -> selectNavTab(NAV_THEMES)
            uiHidden -> setUiHiddenMode(false)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    @Deprecated("Pure Framework Activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_IMPORT_PATCH_ZIP && resultCode == RESULT_OK) {
            data?.data?.let { uri: Uri -> runLocalZipImport(uri) }
            return
        }
        if (requestCode == REQ_IMPORT_LOCAL_VIDEO && resultCode == RESULT_OK) {
            data?.data?.let { uri: Uri -> runLocalVideoImport(uri) }
            return
        }
        if (requestCode == REQ_PICK_STUDIO_PHOTO && resultCode == RESULT_OK) {
            data?.data?.let { uri: Uri -> openPhotoStudioForPickedUri(uri) }
            return
        }
        if (requestCode == REQ_PICK_STUDIO_VIDEO && resultCode == RESULT_OK) {
            data?.data?.let { uri: Uri -> openVideoStudioForPickedUri(uri) }
            return
        }
        if (requestCode == REQ_GOOGLE_SIGN_IN) {
            firebaseAuthProvider.handleSignInResult(data) { ok: Boolean, session: AuthSession, msg: String ->
                cloudBusy = false
                currentSession = session
                refreshLobbyStatus()
                refreshDiagnostics()
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                if (ok && session.mode == AuthMode.ONLINE) {
                    runCloudVaultSync(session, silent = false)
                }
            }
            return
        }
        if (requestCode == REQ_GOOGLE_REAUTH_DELETE) {
            firebaseAuthProvider.reauthenticateAndDeleteAccount(data) { ok: Boolean, session: AuthSession, msg: String ->
                cloudBusy = false
                currentSession = session
                if (ok) updateMergedEntitlements(UserEntitlements.defaultFree())
                refreshAllUi()
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        previewSurfaceReady = true
        previewSurfaceHolder = holder
        val frame = holder.surfaceFrame
        previewWidth = if (frame.width() > 0) frame.width() else resources.displayMetrics.widthPixels
        previewHeight = if (frame.height() > 0) frame.height() else resources.displayMetrics.heightPixels
        previewVideoFallback = false
        reconcilePreviewEngine(forceRestart = true)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        previewSurfaceHolder = holder
        previewWidth = width.coerceAtLeast(1)
        previewHeight = height.coerceAtLeast(1)
        if (previewEnginePath == PreviewEnginePath.GL_STAGE) {
            previewStageRenderer?.onSurfaceChanged(previewWidth, previewHeight)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        previewSurfaceReady = false
        previewSurfaceHolder = null
        previewGyro?.stop()
        previewStageRenderer?.stop()
        previewEnginePath = PreviewEnginePath.NONE
    }

    private fun buildPreviewOverrides(): PreviewRenderOverrides {
        return PreviewRenderOverrides(
            themeMode = draftThemeMode,
            showCharacter = draftShowChar,
            videoHudOverlay = draftVideoHud,
            activeThemeId = draftThemeId
        )
    }

    private fun pushDraftToPreviewRenderer() {
        previewStageRenderer?.setPreviewOverrides(buildPreviewOverrides())
    }

    private fun resolvePreviewVideoFile(): File? {
        if (previewVideoFallback || MediaCodecLeaseGuard.isCircuitTripped()) return null
        val effCustomId = WallpaperPrefs.resolveEffectiveCustomStudioId(
            overrideActiveThemeId = draftThemeId,
            prefActiveThemeId = WallpaperPrefs.getActiveThemeId(this),
            prefCustomStudioId = WallpaperPrefs.getActiveCustomStudioId(this),
            prefActiveThemeSetId = WallpaperPrefs.getActiveThemeSetId(this)
        )
        if (CustomStudioThemeStore.isCustomStudioThemeId(effCustomId)) {
            val customVid = CustomStudioThemeStore.resolveVideoBgFile(this, effCustomId)
            if (customVid != null) return customVid
        }
        val rel = WallpaperPrefs.resolveActiveVideoRelPath(
            themeMode = draftThemeMode,
            effectiveCustomStudioId = effCustomId,
            customStudioHasVideo = false,
            localVideoRelPath = WallpaperPrefs.getLocalVideoPath(this)
        )
        if (rel.isEmpty()) return null
        return PatchAssetResolver.resolveLocalFile(this, rel)
    }

    private fun shouldPreviewUseDirectFastPath(): Boolean {
        val f = resolvePreviewVideoFile() ?: return false
        if (!f.isFile || f.length() <= 0L) return false
        return !draftShowChar && !draftVideoHud
    }

    private fun isHybrid3LayerActive(): Boolean {
        return draftThemeMode == WallpaperPrefs.THEME_USER_VIDEO &&
            resolvePreviewVideoFile() != null &&
            (draftShowChar || draftVideoHud)
    }

    private fun armLkgTrialIfRiskyTransition(reasonTag: String) {
        val mode = WallpaperPrefs.getActiveThemeMode(this)
        val showChar = WallpaperPrefs.resolveShowCharacterForMode(this, mode)
        val hudOv = WallpaperPrefs.isVideoHudOverlayEnabled(this)
        if (mode == WallpaperPrefs.THEME_USER_VIDEO && (showChar || hudOv)) {
            val activeThemeId = WallpaperPrefs.getActiveThemeId(this)
            val appCtx = applicationContext
            // Allow immediate RamDowngrade reset when user explicitly enters Hybrid GL while RAM is healthy
            MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(appCtx, forceNow = true)
            // Avoid double-arming / inflating crashStreak while an active in-process trial is already running
            if (SafeModeStateGuard.getStatusBadge(appCtx).startsWith("Trial(")) {
                return
            }
            // Persist trial_active synchronously via commit() on Background I/O thread (zero Main-Thread stall!)
            ioExecutor.execute {
                SafeModeStateGuard.beginRenderTrial(
                    context = appCtx,
                    themeMode = mode,
                    showCharacter = showChar,
                    videoHudOverlay = hudOv,
                    activeThemeId = activeThemeId,
                    reasonTag = reasonTag
                )
            }
        }
    }

    private fun releasePreviewMediaLeaseBeforePicker() {
        ProcessBootRescueGate.markInProcessPickerHandoff()
        // Clear foreground flag BEFORE launching Picker so Service/Picker never hits foreground preemption guard
        MediaCodecLeaseGuard.setMainActivityForeground(false)
        setPreviewRenderRunning(false)
        previewStageRenderer?.releaseHybridVideoForPause()
        MediaCodecLeaseGuard.releasePreviewLeases("PICKER_HANDOFF")
    }

    private fun reconcilePreviewEngine(forceRestart: Boolean) {
        val holder = previewSurfaceHolder ?: return
        if (!previewSurfaceReady) return
        val shouldRun = (activeNavTab == NAV_THEMES)
        val isFastVideo = shouldPreviewUseDirectFastPath()
        // V3.5.4 Unified Single-EGL-Surface Preview:
        // Keeps previewSurfaceView 100% EGL-owned (zero EGL<->MediaCodec BLASTBufferQueue collisions,
        // 100% WYSIWYG Center-Crop parity with Picker & Home).
        val desired = PreviewEnginePath.GL_STAGE

        if (!forceRestart && desired == previewEnginePath) {
            previewStageRenderer?.setForceFallbackMode(previewVideoFallback)
            previewStageRenderer?.setPreviewOverrides(buildPreviewOverrides())
            previewStageRenderer?.setVisible(shouldRun)
            if (shouldRun && !isFastVideo) {
                previewGyro?.start(WallpaperPrefs.isGyroParallaxEnabled(this))
            } else {
                previewGyro?.stop()
            }
            syncCrashlyticsNonPii()
            return
        }

        if (previewEnginePath == PreviewEnginePath.GL_STAGE) {
            previewGyro?.stop()
            previewStageRenderer?.stop()
        }
        previewEnginePath = PreviewEnginePath.NONE

        previewEnginePath = PreviewEnginePath.GL_STAGE
        val charId = WallpaperPrefs.getSelectedCharacterId(applicationContext)
        previewStageRenderer?.setForceFallbackMode(previewVideoFallback)
        previewStageRenderer?.setPreviewOverrides(buildPreviewOverrides())
        previewStageRenderer?.updateBatteryState(
            if (isSimulatingBattery) simBatteryPct else realBatteryPct,
            if (isSimulatingBattery) simCharging else realCharging
        )
        previewStageRenderer?.start(holder, previewWidth, previewHeight, charId)
        previewStageRenderer?.setVisible(shouldRun)
        if (shouldRun && !isFastVideo) {
            previewGyro?.start(WallpaperPrefs.isGyroParallaxEnabled(this))
        } else {
            previewGyro?.stop()
        }
        syncCrashlyticsNonPii()
    }

    private fun setPreviewRenderRunning(running: Boolean) {
        if (!running) {
            previewGyro?.stop()
            previewStageRenderer?.setVisible(false)
            return
        }
        val isFastVideo = shouldPreviewUseDirectFastPath()
        if (previewEnginePath == PreviewEnginePath.GL_STAGE) {
            if (isFastVideo) {
                previewGyro?.stop()
            } else {
                previewGyro?.start(WallpaperPrefs.isGyroParallaxEnabled(this))
            }
            previewStageRenderer?.setVisible(true)
        } else if (previewSurfaceReady) {
            reconcilePreviewEngine(forceRestart = true)
        }
    }

    private fun resolveCurrentEnginePathKey(): String = when {
        shouldPreviewUseDirectFastPath() -> "video_fast_oes_passthrough"
        isHybrid3LayerActive() -> "hybrid_gl_3layer"
        draftThemeMode == WallpaperPrefs.THEME_LIVE_SHADER -> "live_shader_gl"
        else -> "25d_stage_locked"
    }

    private fun updateMergedEntitlements(serverEnt: UserEntitlements, verifiedSkus: Set<String> = BillingEntitlementStore.loadVerifiedSkus(applicationContext)) {
        serverBaseEntitlements = serverEnt
        currentEntitlements = BillingCatalog.mergeWithBillingSkus(serverEnt, verifiedSkus)
    }

    private fun syncCrashlyticsNonPii() {
        val pathLabel = resolveCurrentEnginePathKey()
        val fpsMode = WallpaperPrefs.getLocalFpsProfile(this)
        val stageId = WallpaperPrefs.stageAssetPathToId(WallpaperPrefs.getSelectedStageAsset(this))
        CrashTelemetry.syncNonPiiState(applicationContext, pathLabel, fpsMode, stageId)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun activeAccentColor(): Int {
        val (accent, _) = SmartDockStateManager.resolveEffectiveColors(this, realBatteryPct, realCharging)
        return accent
    }

    private fun makeGlassDrawable(bgColor: Int, borderColor: Int, radiusDp: Int = 18): GradientDrawable {
        return GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), borderColor)
        }
    }

    private fun makeSheetDrawable(bgColor: Int, borderColor: Int, topRadiusDp: Int = 22): GradientDrawable {
        val r = dp(topRadiusDp).toFloat()
        return GradientDrawable().apply {
            setColor(bgColor)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setStroke(dp(1), borderColor)
        }
    }

    private fun notifyWallpaperLocalReload(immediate: Boolean = false) {
        mainUiHandler.removeCallbacks(debouncedWallpaperReloadRunnable)
        if (immediate) {
            pendingWallpaperSyncOnPause = false
            PatchManager.broadcastPatchUpdated(this, WallpaperPrefs.getActivePatchVersion(this))
            SmartDockStateManager.broadcastSync(this)
            return
        }
        // Foreground Isolation: while MainActivity is active on Video/Hybrid GL, defer WallpaperService wake until Apply/onPause
        if (MediaCodecLeaseGuard.isMainActivityForeground() &&
            WallpaperPrefs.getActiveThemeMode(this) == WallpaperPrefs.THEME_USER_VIDEO
        ) {
            pendingWallpaperSyncOnPause = true
            SmartDockStateManager.broadcastSync(this)
            return
        }
        pendingWallpaperSyncOnPause = true
        mainUiHandler.postDelayed(debouncedWallpaperReloadRunnable, 220L)
    }

    private fun themeModeToCarouselIndex(mode: String): Int = when (mode) {
        WallpaperPrefs.THEME_LIVE_SHADER -> 1
        WallpaperPrefs.THEME_USER_VIDEO -> 2
        else -> 0
    }

    private fun carouselIndexToThemeMode(index: Int): String = when (index) {
        1 -> WallpaperPrefs.THEME_LIVE_SHADER
        2 -> WallpaperPrefs.THEME_USER_VIDEO
        else -> WallpaperPrefs.THEME_25D_CYBERLAB
    }

    private fun queryThermalLabel(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "NORMAL"
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            when (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) {
                PowerManager.THERMAL_STATUS_NONE, PowerManager.THERMAL_STATUS_LIGHT -> "NORMAL"
                PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE(30fps)"
                PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE(Safe)"
                PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL(Safe)"
                else -> "GUARD(30fps)"
            }
        } catch (_: Exception) {
            "NORMAL"
        }
    }

    // =========================================================================
    // ROOT LAYOUT (Edge-to-Edge Full-Bleed Stage + Safe-Mode Banner + 3-Tab Chrome)
    // =========================================================================
    private fun buildRootLayout(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(COLOR_OBSIDIAN)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val sv = SurfaceView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            holder.addCallback(this@MainActivity)
            setOnTouchListener { _: View, event: MotionEvent -> handleStageTouch(event) }
        }
        previewSurfaceView = sv
        root.addView(sv)

        // Slim Top Bar + Safe-Mode Recovery Banner Wrapper
        topBarContainer = buildSlimTopBar()
        root.addView(topBarContainer)

        stageHintPill = TextView(this).apply {
            text = getString(R.string.stage_hint_swipe_tap)
            setTextColor(0xFFD6EEFF.toInt())
            textSize = 11f
            gravity = Gravity.CENTER
            background = makeGlassDrawable(0x88050B16.toInt(), 0x4438BDF8, 16)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(210) }
        }
        root.addView(stageHintPill)

        quickFxStripHandles = QuickFxDemoStripBinder.buildLiveFxDemoStrip(
            context = this,
            onChargeDemoClick = { triggerQuickChargeDemo() },
            onRainDemoClick = { toggleQuickRainDemo() },
            onCompanionToggleClick = { toggleQuickCompanionDemo() }
        )
        quickFxStripHandles?.stripContainer?.let { stripView: LinearLayout ->
            root.addView(stripView)
        }

        themeDockContainer = buildTheme2TapDock()
        root.addView(themeDockContainer)

        categorySwipeHost = NavFiveCategoryController.SwipeConflictGuardFrameLayout(this).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isSwipeEnabledProvider = { activeNavTab in NAV_STORE..NAV_SETTINGS && !customizeSheetOpen && !uiHidden }
            currentCategoryProvider = { activeNavTab.coerceIn(NAV_STORE, NAV_SETTINGS) }
            onSwipeToCategory = { targetCat: Int -> selectNavTab(targetCat) }
        }

        storeOverlayScroll = buildStoreTabOverlay()
        categorySwipeHost.addView(storeOverlayScroll)

        widgetsOverlayScroll = buildWidgetsPreviewOverlay()
        categorySwipeHost.addView(widgetsOverlayScroll)

        studioOverlayScroll = buildStudioHubOverlay()
        categorySwipeHost.addView(studioOverlayScroll)

        vaultOverlayScroll = buildVaultAndPackageOverlay()
        categorySwipeHost.addView(vaultOverlayScroll)

        settingsOverlayScroll = buildSettingsOverlay()
        categorySwipeHost.addView(settingsOverlayScroll)

        root.addView(categorySwipeHost)

        val navHandles = NavFiveCategoryController.buildFloatingGlassBottomBar(
            context = this,
            onCategorySelected = { catIdx: Int -> selectNavTab(catIdx) }
        )
        bottomBarHandles = navHandles
        bottomNavBar = navHandles.barContainer
        root.addView(bottomNavBar)

        restoreUiPillBtn = Button(this).apply {
            text = getString(R.string.stage_tap_show_menu)
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFFEAF7FF.toInt())
            background = makeGlassDrawable(0xCC091526.toInt(), COLOR_CYBER, 20)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(38),
                Gravity.BOTTOM or Gravity.END
            ).apply {
                marginEnd = dp(16)
                bottomMargin = dp(24)
            }
            setOnClickListener { setUiHiddenMode(false) }
        }
        root.addView(restoreUiPillBtn)

        customizeScrim = View(this).apply {
            setBackgroundColor(0x8802050B.toInt())
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { closeCustomizeSheet() }
        }
        root.addView(customizeScrim)
        customizeSheetPanel = buildCustomizeBottomSheet()
        root.addView(customizeSheetPanel)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _: View, windowInsets: WindowInsetsCompat ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            safeTopPx = bars.top
            safeBottomPx = bars.bottom
            safeLeftPx = bars.left
            safeRightPx = bars.right
            applySafeInsetsToAllViews()
            windowInsets
        }
        return root
    }

    private fun applySafeInsetsToAllViews() {
        if (!isUiInitialized || !::topBarContainer.isInitialized || !::bottomNavBar.isInitialized ||
            !::themeDockContainer.isInitialized || !::stageHintPill.isInitialized ||
            !::safeModeBannerRow.isInitialized || !::widgetsOverlayScroll.isInitialized ||
            !::vaultOverlayScroll.isInitialized || !::restoreUiPillBtn.isInitialized ||
            !::customizeSheetPanel.isInitialized
        ) return
        val navHeightPx = dp(82) + safeBottomPx
        topBarContainer.setPadding(
            dp(12) + safeLeftPx,
            dp(10) + safeTopPx,
            dp(12) + safeRightPx,
            dp(8)
        )
        (bottomNavBar.layoutParams as FrameLayout.LayoutParams).apply {
            leftMargin = dp(12) + safeLeftPx
            rightMargin = dp(12) + safeRightPx
            bottomMargin = dp(10) + safeBottomPx
        }
        bottomNavBar.requestLayout()

        (themeDockContainer.layoutParams as FrameLayout.LayoutParams).apply {
            leftMargin = dp(12) + safeLeftPx
            rightMargin = dp(12) + safeRightPx
            bottomMargin = navHeightPx + dp(8)
        }
        themeDockContainer.requestLayout()

        (stageHintPill.layoutParams as FrameLayout.LayoutParams).apply {
            bottomMargin = navHeightPx + dp(148)
        }
        stageHintPill.requestLayout()

        quickFxStripHandles?.stripContainer?.let { stripView: LinearLayout ->
            (stripView.layoutParams as FrameLayout.LayoutParams).apply {
                rightMargin = dp(10) + safeRightPx
            }
            stripView.requestLayout()
        }

        val hasExtraBanner = safeModeBannerRow.visibility == View.VISIBLE ||
            (::oemNudgeBannerRow.isInitialized && oemNudgeBannerRow.visibility == View.VISIBLE)
        val overlayTopPad = dp(if (hasExtraBanner) 118 else 68) + safeTopPx
        val overlayScrolls = listOfNotNull(
            if (::storeOverlayScroll.isInitialized) storeOverlayScroll else null,
            widgetsOverlayScroll,
            if (::studioOverlayScroll.isInitialized) studioOverlayScroll else null,
            vaultOverlayScroll,
            if (::settingsOverlayScroll.isInitialized) settingsOverlayScroll else null
        )
        for (sc in overlayScrolls) {
            sc.setPadding(
                dp(14) + safeLeftPx,
                overlayTopPad,
                dp(14) + safeRightPx,
                navHeightPx + dp(16)
            )
        }

        (restoreUiPillBtn.layoutParams as FrameLayout.LayoutParams).apply {
            rightMargin = dp(16) + safeRightPx
            bottomMargin = dp(20) + safeBottomPx
        }
        restoreUiPillBtn.requestLayout()

        customizeSheetPanel.setPadding(dp(14), dp(8), dp(14), dp(14) + safeBottomPx)
    }

    private fun handleStageTouch(event: MotionEvent): Boolean {
        if (customizeSheetOpen || activeNavTab != NAV_THEMES) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val nowMs = SystemClock.uptimeMillis()
                stageDownX = event.x
                stageDownY = event.y
                stageLastDragX = event.x
                stageDownMs = nowMs
                stageDragging = false
                previewCompanionClaimed = previewEnginePath == PreviewEnginePath.GL_STAGE &&
                    (previewStageRenderer?.isCompanionHit(event.x, event.y) == true)
                previewCompanionDragging = false
                previewCompanionLastX = event.x
                previewCompanionLastY = event.y
                previewCompanionLastMs = nowMs
                previewCompanionVelX = 0f
                previewCompanionVelY = 0f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dxTotal = event.x - stageDownX
                val dyTotal = event.y - stageDownY
                if (!stageDragging && (dxTotal * dxTotal + dyTotal * dyTotal > touchSlopPx * touchSlopPx)) {
                    stageDragging = true
                }
                if (previewCompanionClaimed) {
                    val nowMs = SystemClock.uptimeMillis()
                    val dtSec = ((nowMs - previewCompanionLastMs).coerceAtLeast(1L)) / 1000f
                    val stepVx = ((event.x - previewCompanionLastX) / dtSec).coerceIn(-1200f, 1200f)
                    val stepVy = ((event.y - previewCompanionLastY) / dtSec).coerceIn(-1200f, 1200f)
                    previewCompanionVelX = previewCompanionVelX * 0.5f + stepVx * 0.5f
                    previewCompanionVelY = previewCompanionVelY * 0.5f + stepVy * 0.5f
                    previewCompanionLastX = event.x
                    previewCompanionLastY = event.y
                    previewCompanionLastMs = nowMs
                    if (stageDragging) {
                        if (!previewCompanionDragging) {
                            previewCompanionDragging = true
                            previewStageRenderer?.onCompanionDragStart(event.x, event.y)
                        } else {
                            previewStageRenderer?.onCompanionDragMove(event.x, event.y)
                        }
                    }
                    return true
                }
                if (stageDragging && previewEnginePath == PreviewEnginePath.GL_STAGE) {
                    val stepDx = event.x - stageLastDragX
                    stageLastDragX = event.x
                    val widthF = (previewSurfaceView?.width ?: resources.displayMetrics.widthPixels)
                        .coerceAtLeast(1).toFloat()
                    previewParallaxOffset = (previewParallaxOffset + (stepDx / (widthF * 0.75f))).coerceIn(0f, 1f)
                    previewStageRenderer?.onWallpaperOffset(previewParallaxOffset)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val elapsed = SystemClock.uptimeMillis() - stageDownMs
                if (previewCompanionClaimed) {
                    if (previewCompanionDragging) {
                        previewStageRenderer?.onCompanionDragRelease(previewCompanionVelX, previewCompanionVelY)
                        NiraHapticHelper.triggerGestureEnd(previewSurfaceView)
                        LocalRankTracker.recordCompanionInteraction(applicationContext)
                        profileRankCardHandles?.refresh()
                    } else if (!stageDragging && elapsed < 280L) {
                        previewStageRenderer?.onCompanionTap(event.x, event.y)
                        NiraHapticHelper.triggerClockTick(previewSurfaceView)
                        LocalRankTracker.recordCompanionInteraction(applicationContext)
                        profileRankCardHandles?.refresh()
                    }
                    previewCompanionClaimed = false
                    previewCompanionDragging = false
                    stageDragging = false
                    return true
                }
                val dxTotal = event.x - stageDownX
                val dyTotal = event.y - stageDownY
                val swipeThreshold = dp(64).toFloat()
                if (stageDragging && abs(dxTotal) > swipeThreshold && abs(dxTotal) > abs(dyTotal) * 1.3f) {
                    val nextIdx = if (dxTotal < 0f) (activeCarouselIndex + 1) % 3 else (activeCarouselIndex + 2) % 3
                    selectStarterThemeCard(nextIdx)
                } else if (!stageDragging && elapsed < 280L) {
                    if (previewEnginePath == PreviewEnginePath.GL_STAGE) {
                        previewStageRenderer?.onTap(event.x.toInt(), event.y.toInt())
                        NiraHapticHelper.triggerClockTick(previewSurfaceView)
                        refreshDiagnostics()
                    }
                }
                stageDragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (previewCompanionClaimed && previewCompanionDragging) {
                    previewStageRenderer?.onCompanionDragCancel()
                }
                previewCompanionClaimed = false
                previewCompanionDragging = false
                stageDragging = false
                return true
            }
        }
        return false
    }

    private fun buildSlimTopBar(): LinearLayout {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0x66040914)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        brandCol.addView(TextView(this).apply {
            text = "NIRA 01"
            setTextColor(0xFFF0F9FF.toInt())
            textSize = 16.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        headerSubtitleText = TextView(this).apply {
            text = getString(R.string.home_header_subtitle_25d)
            setTextColor(COLOR_EMERALD)
            textSize = 10.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        brandCol.addView(headerSubtitleText)
        bar.addView(brandCol)

        // Shown ONLY on 5-Category overlays so users can jump back to full-screen Live Stage (hidden on Home)
        liveStageToggleBtn = Button(this).apply {
            text = getString(R.string.q7_topbar_live_stage)
            isAllCaps = false
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
            background = makeGlassDrawable(DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED, COLOR_CYBER, 16)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), 0, dp(10), 0)
            isSingleLine = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34)
            ).apply { marginEnd = dp(6) }
            setOnClickListener { selectNavTab(NAV_THEMES) }
        }
        bar.addView(liveStageToggleBtn)

        bar.addView(EyeIconButtonView(this).apply {
            contentDescription = getString(R.string.stage_hide_menu_cd)
            background = makeGlassDrawable(0xAA0A1628.toInt(), COLOR_BORDER, 12)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(34))
            setOnClickListener { setUiHiddenMode(true) }
        })
        wrapper.addView(bar)

        // V3.3.1 Safe-Mode Recovery Banner (shown ONLY after an automatic Tier C boot-loop rescue)
        safeModeBannerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = makeGlassDrawable(0xE82A141E.toInt(), COLOR_ROYAL, 12)
            setPadding(dp(10), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        safeModeBannerText = TextView(this).apply {
            text = getString(R.string.safe_mode_banner_default)
            setTextColor(0xFFFFF1D0.toInt())
            textSize = 10.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        safeModeBannerRow.addView(safeModeBannerText)
        safeModeBannerRow.addView(Button(this).apply {
            text = getString(R.string.safe_mode_banner_report)
            isAllCaps = false
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_ROYAL, 0xFFFFE082.toInt(), 9)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply {
                marginEnd = dp(4)
            }
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener {
                BlackboxV2UiBinder.showV2DiagnosticsDialog(
                    activity = this@MainActivity,
                    defaultCategoryKey = "auto_rescue",
                    enginePath = resolveCurrentEnginePathKey(),
                    fpsMode = WallpaperPrefs.getLocalFpsProfile(this@MainActivity),
                    dispMaxHz = deviceMaxHz.roundToInt(),
                    onTierCResetDone = {
                        draftThemeMode = WallpaperPrefs.THEME_25D_CYBERLAB
                        draftThemeId = ThemeCatalog.THEME_CYBERLAB_25D
                        draftShowChar = true
                        draftVideoHud = false
                        hasUnappliedThemeDraft = false
                        activeCarouselIndex = themeModeToCarouselIndex(draftThemeMode)
                        pushDraftToPreviewRenderer()
                        notifyWallpaperLocalReload(immediate = true)
                        refreshAllUi()
                    },
                    onBannerAcknowledged = {
                        refreshSafeModeBanner()
                        applySafeInsetsToAllViews()
                    }
                )
            }
        })
        safeModeBannerRow.addView(Button(this).apply {
            text = "✕"
            textSize = 11f
            setTextColor(0xFFFFD8DC.toInt())
            background = makeGlassDrawable(0xFF3A1622.toInt(), COLOR_DANGER, 9)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(30))
            setPadding(0, 0, 0, 0)
            setOnClickListener {
                EmergencyMedicV2.dismissPostRescueBanner(this@MainActivity)
                refreshSafeModeBanner()
                applySafeInsetsToAllViews()
            }
        })
        wrapper.addView(safeModeBannerRow)

        // Queue 9A Quick Win 4: Gentle Post-First-Apply OEM Helper Nudge Banner (shown once)
        oemNudgeBannerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = makeGlassDrawable(0xE80A1E30.toInt(), COLOR_EMERALD, 12)
            setPadding(dp(10), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        oemNudgeBannerText = TextView(this).apply {
            setTextColor(0xFFEAF7FF.toInt())
            textSize = 10.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        oemNudgeBannerRow.addView(oemNudgeBannerText)
        oemNudgeBannerRow.addView(Button(this).apply {
            text = getString(R.string.q9a_oem_nudge_btn_guide)
            isAllCaps = false
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_EMERALD, 0xFF66FFD0.toInt(), 9)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply {
                marginEnd = dp(4)
            }
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener {
                WallpaperPrefs.setOemPostApplyTipShown(this@MainActivity, true)
                oemNudgeBannerRow.visibility = View.GONE
                applySafeInsetsToAllViews()
                OemDeviceSetupHelper.showOemSetupDialog(this@MainActivity)
            }
        })
        oemNudgeBannerRow.addView(Button(this).apply {
            text = "✕"
            textSize = 11f
            setTextColor(0xFFD6EEFF.toInt())
            background = makeGlassDrawable(0xFF10243E.toInt(), COLOR_BORDER, 9)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(30))
            setPadding(0, 0, 0, 0)
            setOnClickListener {
                WallpaperPrefs.setOemPostApplyTipShown(this@MainActivity, true)
                oemNudgeBannerRow.visibility = View.GONE
                applySafeInsetsToAllViews()
            }
        })
        wrapper.addView(oemNudgeBannerRow)

        return wrapper
    }

    private fun maybeShowPostFirstApplyOemNudge() {
        if (!isUiInitialized || isFinishing || isDestroyed || !::oemNudgeBannerRow.isInitialized) return
        if (WallpaperPrefs.isOemPostApplyTipShown(this)) return
        val isActiveNow = try {
            val wm = WallpaperManager.getInstance(this)
            wm.wallpaperInfo?.packageName == packageName
        } catch (_: Throwable) {
            false
        }
        if (!isActiveNow) return
        val bucket = OemDeviceSetupHelper.detectCurrentDeviceBucket()
        val spec = OemDeviceSetupHelper.resolveGuidanceSpec(bucket)
        val oemLabel = getString(spec.displayNameResId)
        oemNudgeBannerText.text = getString(R.string.q9a_oem_nudge_text_format, oemLabel)
        oemNudgeBannerRow.visibility = View.VISIBLE
        applySafeInsetsToAllViews()
    }

    private fun refreshSafeModeBanner() {
        if (!isUiInitialized || !::safeModeBannerRow.isInitialized || !::safeModeBannerText.isInitialized) return
        val show = EmergencyMedicV2.shouldShowPostRescueBanner(this)
        val wasVisible = safeModeBannerRow.visibility == View.VISIBLE
        safeModeBannerRow.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            if (!wasVisible) {
                EmergencyMedicV2.markPostRescueBannerShown()
            }
            val reason = EmergencyMedicV2.getPostRescueBannerReason(this).take(48)
            safeModeBannerText.text = getString(R.string.safe_mode_banner_medic, reason)
        }
    }

    // --- Queue 9A Quick Win 3: Ephemeral 1-Tap Live FX Demo Strip Helpers ---
    private fun refreshQuickFxDemoStripUi() {
        val handles = quickFxStripHandles ?: return
        val show = QuickFxDemoStripBinder.shouldShowStrip(
            isLiveStageTab = (activeNavTab == NAV_THEMES),
            uiHidden = uiHidden,
            customizeSheetOpen = customizeSheetOpen
        )
        handles.stripContainer.visibility = if (show) View.VISIBLE else View.GONE
        val compEnabled = com.nira.livewallpaper.companion.rig.CompanionVaultRepository.isEnabled(applicationContext)
        handles.updateStates(
            chargeActive = quickDemoChargeActive,
            rainActive = quickDemoRainActive,
            companionActive = compEnabled
        )
    }

    private fun triggerQuickChargeDemo() {
        if (previewEnginePath == PreviewEnginePath.DIRECT_VIDEO) {
            Toast.makeText(this, getString(R.string.q9a_fx_demo_video_fast_hint), Toast.LENGTH_SHORT).show()
            return
        }
        mainUiHandler.removeCallbacks(quickDemoChargeResetRunnable)
        quickDemoChargeActive = true
        previewStageRenderer?.updateBatteryState(96, true)
        refreshQuickFxDemoStripUi()
        Toast.makeText(this, getString(R.string.q9a_fx_demo_charge_toast), Toast.LENGTH_SHORT).show()
        mainUiHandler.postDelayed(quickDemoChargeResetRunnable, QuickFxDemoStripBinder.CHARGE_DEMO_DURATION_MS)
    }

    private fun stopQuickChargeDemoIfActive(notifyUi: Boolean) {
        mainUiHandler.removeCallbacks(quickDemoChargeResetRunnable)
        if (!quickDemoChargeActive) return
        quickDemoChargeActive = false
        val pct = if (isSimulatingBattery) simBatteryPct else realBatteryPct
        val chg = if (isSimulatingBattery) simCharging else realCharging
        previewStageRenderer?.updateBatteryState(pct, chg)
        if (notifyUi && isUiInitialized && !isFinishing && !isDestroyed) {
            refreshQuickFxDemoStripUi()
        }
    }

    private fun toggleQuickRainDemo() {
        if (previewEnginePath == PreviewEnginePath.DIRECT_VIDEO) {
            Toast.makeText(this, getString(R.string.q9a_fx_demo_video_fast_hint), Toast.LENGTH_SHORT).show()
            return
        }
        if (quickDemoRainActive) {
            stopQuickRainDemoIfActive(notifyUi = true)
            Toast.makeText(this, getString(R.string.q9a_fx_demo_rain_off_toast), Toast.LENGTH_SHORT).show()
        } else {
            quickDemoPrevWeatherFxEnabled = WallpaperPrefs.isWeatherFxEnabled(this)
            quickDemoPrevWeatherLiveEnabled = WallpaperPrefs.isWeatherLiveApiEnabled(this)
            quickDemoPrevWeatherSnapshot = WeatherStateStore.getCachedSnapshot(this)
            WallpaperPrefs.setWeatherFxEnabled(this, true)
            WallpaperPrefs.setWeatherLiveApiEnabled(this, false)
            WeatherStateStore.applySimulationPreset(this, SimulatedWeatherDataSource.PRESET_RAIN)
            quickDemoRainActive = true
            previewStageRenderer?.requestPatchHotReload()
            refreshQuickFxDemoStripUi()
            Toast.makeText(this, getString(R.string.q9a_fx_demo_rain_on_toast), Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopQuickRainDemoIfActive(notifyUi: Boolean) {
        if (!quickDemoRainActive) return
        quickDemoRainActive = false
        WallpaperPrefs.setWeatherFxEnabled(this, quickDemoPrevWeatherFxEnabled)
        WallpaperPrefs.setWeatherLiveApiEnabled(this, quickDemoPrevWeatherLiveEnabled)
        val prevSnap = quickDemoPrevWeatherSnapshot
        if (prevSnap != null) {
            WeatherStateStore.saveSnapshot(this, prevSnap)
        }
        quickDemoPrevWeatherSnapshot = null
        previewStageRenderer?.requestPatchHotReload()
        if (notifyUi && isUiInitialized && !isFinishing && !isDestroyed) {
            refreshQuickFxDemoStripUi()
        }
    }

    private fun stopAllEphemeralFxDemos(notifyUi: Boolean) {
        stopQuickChargeDemoIfActive(notifyUi = notifyUi)
        stopQuickRainDemoIfActive(notifyUi = notifyUi)
    }

    private fun toggleQuickCompanionDemo() {
        if (previewEnginePath == PreviewEnginePath.DIRECT_VIDEO) {
            Toast.makeText(this, getString(R.string.q9a_fx_demo_video_fast_hint), Toast.LENGTH_SHORT).show()
            return
        }
        val nextEnabled = !com.nira.livewallpaper.companion.rig.CompanionVaultRepository.isEnabled(applicationContext)
        com.nira.livewallpaper.companion.rig.CompanionVaultRepository.setEnabled(applicationContext, nextEnabled)
        previewStageRenderer?.setCompanionEnabledLive(nextEnabled)
        if (nextEnabled) {
            previewStageRenderer?.resetCompanionPositionLive()
            LocalRankTracker.recordCompanionInteraction(applicationContext)
        }
        notifyWallpaperLocalReload(immediate = false)
        companionVaultUiHandles?.refresh()
        vaultCompanionSubHandles?.refresh()
        refreshQuickFxDemoStripUi()
        Toast.makeText(
            this,
            getString(if (nextEnabled) R.string.q9a_fx_demo_companion_on_toast else R.string.q9a_fx_demo_companion_off_toast),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun resolveFriendlyEngineDiagTag(): String {
        val selectedChar = CharacterRegistry.getCharacter(this, WallpaperPrefs.getSelectedCharacterId(this))
        val isDirect = shouldPreviewUseDirectFastPath()
        val isHybridVid = isHybrid3LayerActive()
        val is3dActive = FilamentCharacterRenderer.IS_AVAILABLE_IN_BUILD &&
            WallpaperPrefs.is3dExperimentalEnabled(this) &&
            selectedChar.isFilament3D
        return when {
            isDirect -> "VIDEO FAST"
            isHybridVid -> "HYBRID GL"
            is3dActive -> "3D LAB"
            else -> "2.5D"
        }
    }

    // --- Tab 1 (Live): Zero-Friction 2-Tap Dock ---
    private fun buildTheme2TapDock(): LinearLayout {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeGlassDrawable(COLOR_GLASS_DOCK, COLOR_BORDER, 20)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }

        themeCarouselRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        dock.addView(themeCarouselRow)

        themeVideoActionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        themeVideoActionRow.addView(Button(this).apply {
            text = getString(R.string.dock_pick_video_free)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_EMERALD, 0xFF66FFD0.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36))
            setOnClickListener { openLocalVideoPickerSaf() }
        })
        dock.addView(themeVideoActionRow)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        btnUseThemeNow = Button(this).apply {
            text = getString(R.string.dock_apply_theme_now)
            isAllCaps = false
            textSize = 14.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_ROYAL, 0xFFFFE699.toInt(), 14)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) }
            setOnClickListener { applySelectedThemeAndOpenPicker() }
        }
        btnOpenCustomize = Button(this).apply {
            text = getString(R.string.dock_customize_short)
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFFEAF7FF.toInt())
            background = makeGlassDrawable(0xFF10243E.toInt(), 0xFF2B5685.toInt(), 14)
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(46))
            setOnClickListener { openCustomizeSheet() }
        }
        actionRow.addView(btnUseThemeNow)
        actionRow.addView(btnOpenCustomize)
        dock.addView(actionRow)
        return dock
    }

    private fun triggerTestCompanionPoseOnStage() {
        previewStageRenderer?.setCompanionEnabledLive(true)
        previewStageRenderer?.resetCompanionPositionLive()
        previewStageRenderer?.onCompanionTap(previewWidth * 0.5f, previewHeight * 0.82f)
        LocalRankTracker.recordCompanionInteraction(applicationContext)
        notifyWallpaperLocalReload(immediate = true)
        selectNavTab(NAV_THEMES)
        refreshAllUi()
    }

    private fun openOnboardingSetupGuide() {
        if (isFinishing || isDestroyed) return
        FirstTimeOnboardingUiBinder.showOnboardingDialog(
            activity = this,
            onApplyDirection = { direction: FirstTimeOnboardingUiBinder.StarterDirection ->
                applyOnboardingDirection(direction)
            },
            onSetLiveWallpaperClick = {
                openLiveWallpaperPicker()
            }
        )
    }

    private fun applyOnboardingDirection(direction: FirstTimeOnboardingUiBinder.StarterDirection) {
        when (direction) {
            FirstTimeOnboardingUiBinder.StarterDirection.MINIMAL_AMOLED -> {
                WallpaperPrefs.setLocalStylePreset(this, "amoled_eco")
                WallpaperPrefs.setActiveThemeMode(this, WallpaperPrefs.THEME_25D_CYBERLAB)
                WallpaperPrefs.setActiveThemeId(this, ThemeCatalog.THEME_CYBERLAB_25D)
                WallpaperPrefs.setStageRingDim(this, 0.88f)
                WallpaperPrefs.setAmoledDimEnabled(this, true)
                WallpaperPrefs.setUiDesignPreset(this, NiraUiTokens.DESIGN_PRESET_OBSIDIAN_AMOLED)
                WallpaperPrefs.setLocalFpsProfile(this, WallpaperPrefs.FPS_AUTO)
                WallpaperPrefs.setShowCharacterForMode(this, WallpaperPrefs.THEME_25D_CYBERLAB, true, syncLegacyKey = true)
                com.nira.livewallpaper.companion.rig.CompanionVaultRepository.setEnabled(applicationContext, false)
                previewStageRenderer?.setCompanionEnabledLive(false)
                draftThemeMode = WallpaperPrefs.THEME_25D_CYBERLAB
                draftThemeId = ThemeCatalog.THEME_CYBERLAB_25D
                draftShowChar = true
                activeCarouselIndex = 0
                hasUnappliedThemeDraft = false
            }
            FirstTimeOnboardingUiBinder.StarterDirection.CHARACTER_25D -> {
                WallpaperPrefs.setLocalStylePreset(this, "cyber_lab_25d")
                WallpaperPrefs.setActiveThemeMode(this, WallpaperPrefs.THEME_25D_CYBERLAB)
                WallpaperPrefs.setActiveThemeId(this, ThemeCatalog.THEME_CYBERLAB_25D)
                WallpaperPrefs.setStageRingDim(this, 0.00f)
                WallpaperPrefs.setAmoledDimEnabled(this, false)
                WallpaperPrefs.setUiDesignPreset(this, NiraUiTokens.DESIGN_PRESET_CYBER_GLASS_FROST)
                WallpaperPrefs.setLocalFpsProfile(this, WallpaperPrefs.FPS_AUTO)
                WallpaperPrefs.setShowCharacterForMode(this, WallpaperPrefs.THEME_25D_CYBERLAB, true, syncLegacyKey = true)
                com.nira.livewallpaper.companion.rig.CompanionVaultRepository.setEnabled(applicationContext, false)
                previewStageRenderer?.setCompanionEnabledLive(false)
                draftThemeMode = WallpaperPrefs.THEME_25D_CYBERLAB
                draftThemeId = ThemeCatalog.THEME_CYBERLAB_25D
                draftShowChar = true
                activeCarouselIndex = 0
                hasUnappliedThemeDraft = false
            }
            FirstTimeOnboardingUiBinder.StarterDirection.MINI_COMPANION_30MM -> {
                WallpaperPrefs.setLocalStylePreset(this, "cyber_lab_25d")
                WallpaperPrefs.setActiveThemeMode(this, WallpaperPrefs.THEME_25D_CYBERLAB)
                WallpaperPrefs.setActiveThemeId(this, ThemeCatalog.THEME_CYBERLAB_25D)
                WallpaperPrefs.setStageRingDim(this, 0.00f)
                WallpaperPrefs.setAmoledDimEnabled(this, false)
                WallpaperPrefs.setShowCharacterForMode(this, WallpaperPrefs.THEME_25D_CYBERLAB, true, syncLegacyKey = true)
                com.nira.livewallpaper.companion.rig.CompanionVaultRepository.setActiveCompanionId(
                    applicationContext,
                    com.nira.livewallpaper.companion.rig.RigAtlasLoader.BUILTIN_COMPANION_ID
                )
                com.nira.livewallpaper.companion.rig.CompanionVaultRepository.setSizeMm(applicationContext, 30.0f)
                com.nira.livewallpaper.companion.rig.CompanionVaultRepository.setEnabled(applicationContext, true)
                previewStageRenderer?.setCompanionSizeMmLive(30.0f)
                previewStageRenderer?.setCompanionEnabledLive(true)
                previewStageRenderer?.resetCompanionPositionLive()
                LocalRankTracker.recordCompanionInteraction(applicationContext)
                draftThemeMode = WallpaperPrefs.THEME_25D_CYBERLAB
                draftThemeId = ThemeCatalog.THEME_CYBERLAB_25D
                draftShowChar = true
                activeCarouselIndex = 0
                hasUnappliedThemeDraft = false
            }
        }
        pushDraftToPreviewRenderer()
        reconcilePreviewEngine(forceRestart = false)
        notifyWallpaperLocalReload(immediate = true)
        selectNavTab(NAV_THEMES)
        refreshAllUi()
    }

    private fun openThemeSetPreviewDialog(themeSet: ThemeSetManifest) {
        val preferThai = LocalePrefHelper.isThaiEffective(this)
        val livePrices = playBillingManager?.getCurrentSnapshot()?.livePrices ?: emptyMap()
        val pppPrice = ThemeLaunchCatalogV357.resolveUnlockPriceLabel(themeSet, livePrices, preferThai)
        ThemePreviewUiBinder.showThemePreviewDialog(
            activity = this@MainActivity,
            themeSet = themeSet,
            entitlements = currentEntitlements,
            onLivePreviewClick = { chosen: ThemeSetManifest ->
                draftThemeMode = chosen.linkedEngineMode
                draftThemeId = chosen.linkedThemeCatalogId
                draftShowChar = if (chosen.linkedEngineMode == WallpaperPrefs.THEME_USER_VIDEO) {
                    WallpaperPrefs.isVideoShowCharacterEnabled(this@MainActivity)
                } else {
                    chosen.showCharacterOnStage
                }
                draftVideoHud = if (chosen.linkedEngineMode != WallpaperPrefs.THEME_USER_VIDEO) {
                    false
                } else {
                    WallpaperPrefs.isVideoHudOverlayEnabled(this@MainActivity)
                }
                hasUnappliedThemeDraft = (draftThemeMode != WallpaperPrefs.getActiveThemeMode(this@MainActivity))
                if (::videoHudOverlaySwitch.isInitialized) setSwitchCheckedSilently(videoHudOverlaySwitch, draftVideoHud)
                if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, draftShowChar)
                activeCarouselIndex = themeModeToCarouselIndex(chosen.linkedEngineMode)
                pushDraftToPreviewRenderer()
                reconcilePreviewEngine(forceRestart = false)
                selectNavTab(NAV_THEMES)
                refreshAllUi()
            },
            onApplyThemeClick = { chosen: ThemeSetManifest ->
                ThemeLaunchCatalogV357.applyLaunchThemeToLocalPrefs(this@MainActivity, chosen)
                if (chosen.linkedEngineMode != WallpaperPrefs.THEME_USER_VIDEO) {
                    WallpaperPrefs.setVideoHudOverlayEnabled(this@MainActivity, false)
                    if (::videoHudOverlaySwitch.isInitialized) setSwitchCheckedSilently(videoHudOverlaySwitch, false)
                }
                draftThemeMode = chosen.linkedEngineMode
                draftThemeId = chosen.linkedThemeCatalogId
                draftShowChar = chosen.showCharacterOnStage
                draftVideoHud = WallpaperPrefs.isVideoHudOverlayEnabled(this@MainActivity)
                hasUnappliedThemeDraft = false
                if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, chosen.showCharacterOnStage)
                WallpaperPrefs.setDualSceneEnabled(this@MainActivity, true)
                activeCarouselIndex = themeModeToCarouselIndex(chosen.linkedEngineMode)
                pushDraftToPreviewRenderer()
                reconcilePreviewEngine(forceRestart = false)
                notifyWallpaperLocalReload(immediate = true)
                MusicControlBridge.bindAllCyberDeckMusicControls(this@MainActivity)
                refreshAllUi()
                releasePreviewMediaLeaseBeforePicker()
                openLiveWallpaperPicker()
            },
            onBuyThemeClick = { chosen: ThemeSetManifest ->
                selectNavTab(NAV_VAULT)
                playBillingManager?.launchPurchase(this@MainActivity, chosen.pricing.skuId)
            },
            formattedPriceOverride = pppPrice
        )
    }

    private fun openCustomStudioPreviewDialog(record: CustomStudioThemeStore.CustomStudioPackRecord) {
        val mixer = record.mixerState.sanitized()
        val wantsChar25d = mixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
        val wantsOverlayOnVideo = mixer.hudEnergyBarEnabled ||
            mixer.auraPedestalEnabled ||
            mixer.depthClockEnabled ||
            mixer.weatherFxEnabled
        CustomStudioPreviewUiBinder.showCustomStudioPreviewDialog(
            activity = this@MainActivity,
            record = record,
            onLivePreviewClick = { chosen: ThemeSetManifest ->
                draftThemeMode = chosen.linkedEngineMode
                draftThemeId = chosen.themeId
                draftShowChar = wantsChar25d
                draftVideoHud = wantsOverlayOnVideo
                hasUnappliedThemeDraft = (draftThemeId != WallpaperPrefs.getActiveThemeId(this@MainActivity))
                if (::videoHudOverlaySwitch.isInitialized) setSwitchCheckedSilently(videoHudOverlaySwitch, wantsOverlayOnVideo)
                if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, wantsChar25d)
                activeCarouselIndex = themeModeToCarouselIndex(chosen.linkedEngineMode)
                pushDraftToPreviewRenderer()
                reconcilePreviewEngine(forceRestart = true)
                selectNavTab(NAV_THEMES)
                refreshAllUi()
            },
            onApplyThemeClick = { chosen: ThemeSetManifest ->
                ThemeLaunchCatalogV357.applyLaunchThemeToLocalPrefs(this@MainActivity, chosen)
                if (::videoHudOverlaySwitch.isInitialized) setSwitchCheckedSilently(videoHudOverlaySwitch, wantsOverlayOnVideo)
                draftThemeMode = chosen.linkedEngineMode
                draftThemeId = chosen.themeId
                draftShowChar = wantsChar25d
                draftVideoHud = wantsOverlayOnVideo
                hasUnappliedThemeDraft = false
                if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, wantsChar25d)
                WallpaperPrefs.setDualSceneEnabled(this@MainActivity, true)
                activeCarouselIndex = themeModeToCarouselIndex(chosen.linkedEngineMode)
                pushDraftToPreviewRenderer()
                reconcilePreviewEngine(forceRestart = true)
                notifyWallpaperLocalReload(immediate = true)
                MusicControlBridge.bindAllCyberDeckMusicControls(this@MainActivity)
                myStudioLibraryHandles?.refresh()
                refreshAllUi()
                releasePreviewMediaLeaseBeforePicker()
                openLiveWallpaperPicker()
            }
        )
    }

    // --- Category 0 (Store): 4-in-1 Themes / Wallpaper / Icon Pack / Mini Companions ---
    private fun buildStoreTabOverlay(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(DesignSystemV2Tokens.COLOR_BASE_AMOLED)
            visibility = View.GONE
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val rootBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val themesSubHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        themeStoreUiHandles = ThemeLaunchStoreUiBinder.attachStoreTab(
            activity = this,
            parent = themesSubHost,
            onProClick = { selectNavTab(NAV_VAULT) },
            onDownloadsClick = {
                selectNavTab(NAV_WIDGETS)
                selectLibrarySubModeAction?.invoke(NavFiveCategoryController.LIB_SUB_THEMES)
            },
            onThemeCardClick = { themeSet: ThemeSetManifest ->
                openThemeSetPreviewDialog(themeSet)
            },
            onCreateMyThemeClick = {
                selectNavTab(NAV_STUDIO)
            }
        )

        val wallpaperSubHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        ProfileSettingsV2UiBinder.attachStoreWallpaperSubTab(
            activity = this,
            parent = wallpaperSubHost,
            onPreviewMode = { carouselIdx: Int ->
                selectStarterThemeCard(carouselIdx)
                selectNavTab(NAV_THEMES)
            },
            onPickLocalVideo = { openLocalVideoPickerSaf() }
        )

        val iconsSubHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        storeIconsSubHandles = ProfileSettingsV2UiBinder.attachStoreIconsSubTab(
            activity = this,
            parent = iconsSubHost,
            onIconStyleApplied = {
                storeIconsSubHandles?.refresh()
                refreshWidgetsTabUi()
                refreshDiagnostics()
            },
            onOpenPinShortcuts = {
                selectNavTab(NAV_WIDGETS)
                selectLibrarySubModeAction?.invoke(NavFiveCategoryController.LIB_SUB_ICONS)
            }
        )

        val companionsSubHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        storeCompanionSubHandles = CompanionStoreVaultTabBinder.attachStoreCompanionsTab(
            activity = this,
            parent = companionsSubHost,
            onToggleChanged = { enabled: Boolean ->
                previewStageRenderer?.setCompanionEnabledLive(enabled)
                notifyWallpaperLocalReload(immediate = true)
                companionVaultUiHandles?.refresh()
                vaultCompanionSubHandles?.refresh()
            },
            onCompanionEquipped = {
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = true)
                companionVaultUiHandles?.refresh()
                vaultCompanionSubHandles?.refresh()
            },
            onTestCompanionPose = { triggerTestCompanionPoseOnStage() }
        )

        val stripRef = arrayOfNulls<NavFiveCategoryController.SubTabStripHandles>(1)
        fun applyStoreSubTab(subIdx: Int) {
            val safe = NavFiveCategoryController.clampStoreSubTab(subIdx)
            themesSubHost.visibility = if (safe == NavFiveCategoryController.STORE_SUB_THEMES) View.VISIBLE else View.GONE
            wallpaperSubHost.visibility = if (safe == NavFiveCategoryController.STORE_SUB_WALLPAPER) View.VISIBLE else View.GONE
            iconsSubHost.visibility = if (safe == NavFiveCategoryController.STORE_SUB_ICONS) View.VISIBLE else View.GONE
            companionsSubHost.visibility = if (safe == NavFiveCategoryController.STORE_SUB_COMPANIONS) View.VISIBLE else View.GONE
            stripRef[0]?.setSelectedIndex(safe)
            when (safe) {
                NavFiveCategoryController.STORE_SUB_THEMES ->
                    themeStoreUiHandles?.refresh(currentEntitlements, playBillingManager?.getCurrentSnapshot()?.livePrices ?: emptyMap())
                NavFiveCategoryController.STORE_SUB_ICONS -> storeIconsSubHandles?.refresh()
                NavFiveCategoryController.STORE_SUB_COMPANIONS -> storeCompanionSubHandles?.refresh()
            }
        }
        val strip = NavFiveCategoryController.buildSubTabStrip(
            context = this,
            labels = listOf(
                getString(R.string.q7_store_sub_themes),
                getString(R.string.q7_store_sub_wallpaper),
                getString(R.string.q7_store_sub_icons),
                getString(R.string.q7_store_sub_companions)
            ),
            initialIndex = NavFiveCategoryController.STORE_SUB_THEMES,
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            onSubTabSelected = { idx: Int -> applyStoreSubTab(idx) }
        )
        stripRef[0] = strip
        selectStoreSubTabAction = { idx: Int -> applyStoreSubTab(idx) }

        rootBody.addView(strip.stripScrollView)
        rootBody.addView(themesSubHost)
        rootBody.addView(wallpaperSubHost)
        rootBody.addView(iconsSubHost)
        rootBody.addView(companionsSubHost)
        scroll.addView(rootBody)
        return scroll
    }

    // --- Tab 2 (🧩 วิดเจ็ต): Live Smart Dock Widgets (3 Forms + 1-Tap Pin + Favorite Apps) ---
    private fun buildWidgetsPreviewOverlay(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xEA050A14.toInt())
            visibility = View.GONE
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        body.addView(TextView(this).apply {
            text = getString(R.string.widgets_header_title)
            setTextColor(0xFFEAF7FF.toInt())
            textSize = 16.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, 0, 0, dp(4))
        })
        body.addView(TextView(this).apply {
            text = getString(R.string.widgets_header_subtitle)
            setTextColor(0xFF93B3D0.toInt())
            textSize = 11.5f
            setPadding(0, 0, 0, dp(10))
        })

        val cfgCard = makeCard(getString(R.string.widgets_cfg_card_title))
        dockOpacityLabel = TextView(this).apply {
            setTextColor(0xFFB9E5FF.toInt())
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        cfgCard.addView(dockOpacityLabel)
        dockOpacitySeekBar = SeekBar(this).apply {
            max = 100
            progress = (WallpaperPrefs.getDockOpacity(this@MainActivity) * 100f).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    dockOpacityLabel.text = getString(R.string.widgets_dock_opacity_label, progress)
                    if (fromUser) {
                        WallpaperPrefs.setDockOpacity(this@MainActivity, (progress / 100f).coerceIn(0.05f, 1.0f))
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    SmartDockStateManager.broadcastSync(this@MainActivity)
                }
            })
        }
        cfgCard.addView(dockOpacitySeekBar)

        dockFavoritesSummaryText = TextView(this).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            setPadding(0, dp(6), 0, dp(6))
        }
        cfgCard.addView(dockFavoritesSummaryText)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        btnRow.addView(Button(this).apply {
            text = getString(R.string.widgets_btn_pick_favorites)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_CYBER, 0xFF7CEEFF.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.4f).apply { marginEnd = dp(6) }
            setOnClickListener { openDockFavoriteAppsPicker() }
        })
        btnRow.addView(Button(this).apply {
            text = getString(R.string.widgets_btn_sync_dock)
            isAllCaps = false
            textSize = 11.5f
            setTextColor(0xFFEAF7FF.toInt())
            background = makeGlassDrawable(0xFF10243E.toInt(), 0xFF285582.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.9f)
            setOnClickListener {
                SmartDockStateManager.broadcastSync(this@MainActivity)
                refreshWidgetsTabUi()
                Toast.makeText(this@MainActivity, getString(R.string.widgets_toast_synced), Toast.LENGTH_SHORT).show()
            }
        })
        cfgCard.addView(btnRow)

        val pwaRow = makeSwitchRow(
            getString(R.string.widgets_switch_pwa_bridge),
            WallpaperPrefs.isDockPwaBridgeEnabled(this)
        ) { isChecked: Boolean ->
            WallpaperPrefs.setDockPwaBridgeEnabled(this@MainActivity, isChecked)
            SmartDockStateManager.broadcastSync(this@MainActivity)
        }
        dockPwaBridgeSwitch = pwaRow.second
        cfgCard.addView(pwaRow.first)
        body.addView(cfgCard)

        dockCardsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(dockCardsContainer)

        // V3.4.4 Widgets & Icons + V3.5.8 My Studio (Local-Only 3-Tap) + V3.5.7 R2 Downloads Sub-Tabs
        cfgCard.visibility = View.GONE
        dockCardsContainer.visibility = View.GONE
        val v344WidgetsHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        widgetConfigUiHandles = WidgetConfigUiBinder.attachWidgetsTab(
            activity = this,
            parent = v344WidgetsHost,
            onOpenFavoritesPicker = { openDockFavoriteAppsPicker() },
            onSyncWidgets = {
                SmartDockStateManager.broadcastSync(this@MainActivity)
                refreshWidgetsTabUi()
                refreshDiagnostics()
            }
        )
        val v358MyStudioHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        myStudioLibraryHandles = PhotoStudioUiBinder.attachMyStudioSection(
            activity = this,
            parent = v358MyStudioHost,
            onCreateNewThemeClick = { openStudioPhotoPickerSaf() },
            onOpenCustomPreview = { rec: CustomStudioThemeStore.CustomStudioPackRecord ->
                openCustomStudioPreviewDialog(rec)
            },
            onPacksChanged = {
                refreshVaultCacheList()
                refreshAutoCleanControls()
                notifyWallpaperLocalReload(immediate = true)
                refreshAllUi()
            },
            onOpenVideoStudioClick = { openStudioVideoPickerSaf() },
            onOpenMixerGlslClick = { openProceduralMixerStudio() }
        )
        val v357DownloadsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        downloadsTabUiHandles = DownloadsTabUiBinder.attachDownloadsSection(
            activity = this,
            parent = v357DownloadsHost,
            onOpenThemePreview = { themeSet: ThemeSetManifest -> openThemeSetPreviewDialog(themeSet) },
            onVaultChanged = {
                refreshVaultCacheList()
                refreshAutoCleanControls()
                themeStoreUiHandles?.refresh(currentEntitlements, playBillingManager?.getCurrentSnapshot()?.livePrices ?: emptyMap())
                refreshDiagnostics()
            }
        )

        val libAllHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        libAllSubHandles = ProfileSettingsV2UiBinder.attachCustomMediaListSection(
            activity = this,
            parent = libAllHost,
            filterVideoOnly = false,
            includeSummaryBanner = true,
            onOpenStudioHub = { selectNavTab(NAV_STUDIO) },
            onPickLocalVideo = { openLocalVideoPickerSaf() },
            onPreviewCustomPack = { rec: CustomStudioThemeStore.CustomStudioPackRecord ->
                openCustomStudioPreviewDialog(rec)
            }
        )
        libAllHost.addView(v358MyStudioHost)

        val libPhotosHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        libPhotosSubHandles = ProfileSettingsV2UiBinder.attachCustomMediaListSection(
            activity = this,
            parent = libPhotosHost,
            filterVideoOnly = false,
            includeSummaryBanner = false,
            onOpenStudioHub = { selectNavTab(NAV_STUDIO) },
            onPickLocalVideo = { openLocalVideoPickerSaf() },
            onPreviewCustomPack = { rec: CustomStudioThemeStore.CustomStudioPackRecord ->
                openCustomStudioPreviewDialog(rec)
            }
        )

        val libVideosHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        libVideosSubHandles = ProfileSettingsV2UiBinder.attachCustomMediaListSection(
            activity = this,
            parent = libVideosHost,
            filterVideoOnly = true,
            includeSummaryBanner = false,
            onOpenStudioHub = { selectNavTab(NAV_STUDIO) },
            onPickLocalVideo = { openLocalVideoPickerSaf() },
            onPreviewCustomPack = { rec: CustomStudioThemeStore.CustomStudioPackRecord ->
                openCustomStudioPreviewDialog(rec)
            }
        )

        val vaultCompanionHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        vaultCompanionSubHandles = CompanionStoreVaultTabBinder.attachVaultCompanionsTab(
            activity = this,
            parent = vaultCompanionHost,
            onToggleChanged = { enabled: Boolean ->
                previewStageRenderer?.setCompanionEnabledLive(enabled)
                notifyWallpaperLocalReload(immediate = true)
                companionVaultUiHandles?.refresh()
                storeCompanionSubHandles?.refresh()
            },
            onCompanionEquipped = {
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = true)
                companionVaultUiHandles?.refresh()
                storeCompanionSubHandles?.refresh()
            },
            onSizeMmChangedLive = { sizeMm: Float ->
                previewStageRenderer?.setCompanionSizeMmLive(sizeMm)
            },
            onSizeMmCommitted = { sizeMm: Float ->
                previewStageRenderer?.setCompanionSizeMmLive(sizeMm)
                notifyWallpaperLocalReload(immediate = false)
                companionVaultUiHandles?.refresh()
            },
            onTestCompanionPose = { triggerTestCompanionPoseOnStage() },
            onPackDeleted = {
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = true)
                refreshVaultCacheList()
                companionVaultUiHandles?.refresh()
                storeCompanionSubHandles?.refresh()
            }
        )

        val libStripRef = arrayOfNulls<NavFiveCategoryController.SubTabStripHandles>(1)
        fun applyLibrarySubMode(subIdx: Int) {
            val safe = NavFiveCategoryController.clampLibrarySubTab(subIdx)
            val isAll = (safe == NavFiveCategoryController.LIB_SUB_ALL)
            val isThemes = (safe == NavFiveCategoryController.LIB_SUB_THEMES)
            val isPhotos = (safe == NavFiveCategoryController.LIB_SUB_PHOTOS)
            val isVideos = (safe == NavFiveCategoryController.LIB_SUB_VIDEOS)
            val isIcons = (safe == NavFiveCategoryController.LIB_SUB_ICONS)
            val isComp = (safe == NavFiveCategoryController.LIB_SUB_COMPANIONS)

            libAllHost.visibility = if (isAll) View.VISIBLE else View.GONE
            v358MyStudioHost.visibility = if (isAll) View.VISIBLE else View.GONE
            v357DownloadsHost.visibility = if (isThemes) View.VISIBLE else View.GONE
            libPhotosHost.visibility = if (isPhotos) View.VISIBLE else View.GONE
            libVideosHost.visibility = if (isVideos) View.VISIBLE else View.GONE
            v344WidgetsHost.visibility = if (isIcons) View.VISIBLE else View.GONE
            vaultCompanionHost.visibility = if (isComp) View.VISIBLE else View.GONE
            libStripRef[0]?.setSelectedIndex(safe)

            when (safe) {
                NavFiveCategoryController.LIB_SUB_ALL -> {
                    libAllSubHandles?.refresh()
                    myStudioLibraryHandles?.refresh()
                }
                NavFiveCategoryController.LIB_SUB_THEMES -> downloadsTabUiHandles?.refresh(currentEntitlements)
                NavFiveCategoryController.LIB_SUB_PHOTOS -> libPhotosSubHandles?.refresh()
                NavFiveCategoryController.LIB_SUB_VIDEOS -> libVideosSubHandles?.refresh()
                NavFiveCategoryController.LIB_SUB_ICONS -> refreshWidgetsTabUi()
                NavFiveCategoryController.LIB_SUB_COMPANIONS -> vaultCompanionSubHandles?.refresh()
            }
        }
        val libStrip = NavFiveCategoryController.buildSubTabStrip(
            context = this,
            labels = listOf(
                getString(R.string.q7_lib_sub_all),
                getString(R.string.q7_lib_sub_themes),
                getString(R.string.q7_lib_sub_photos),
                getString(R.string.q7_lib_sub_videos),
                getString(R.string.q7_lib_sub_icons),
                getString(R.string.q7_lib_sub_companions)
            ),
            initialIndex = NavFiveCategoryController.LIB_SUB_ALL,
            accentArgb = DesignSystemV2Tokens.COLOR_ACCENT_EMERALD,
            onSubTabSelected = { idx: Int -> applyLibrarySubMode(idx) }
        )
        libStripRef[0] = libStrip
        selectLibrarySubModeAction = { idx: Int -> applyLibrarySubMode(idx) }
        applyLibrarySubMode(NavFiveCategoryController.LIB_SUB_ALL)

        scroll.setBackgroundColor(DesignSystemV2Tokens.COLOR_BASE_AMOLED)
        body.removeAllViews()
        body.addView(
            DesignSystemV2Tokens.createPageHeader(
                context = this,
                title = getString(R.string.q7_lib_header_title),
                subtitle = getString(R.string.q7_lib_header_subtitle)
            )
        )
        body.addView(libStrip.stripScrollView)
        body.addView(libAllHost)
        body.addView(v357DownloadsHost)
        body.addView(libPhotosHost)
        body.addView(libVideosHost)
        body.addView(v344WidgetsHost)
        body.addView(vaultCompanionHost)

        scroll.addView(body)
        return scroll
    }

    // --- Category 2 (Studio Hub — Center '+' Button): Bento Grid 3 Cards + Photo-to-Companion Reserved ---
    private fun buildStudioHubOverlay(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(DesignSystemV2Tokens.COLOR_BASE_AMOLED)
            visibility = View.GONE
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        StudioHubBentoUiBinder.attachStudioHub(
            activity = this,
            parent = body,
            onOpenPhotoStudio = { openStudioPhotoPickerSaf() },
            onOpenVideoStudio = { openStudioVideoPickerSaf() },
            onOpenMixerGlsl = { openProceduralMixerStudio() },
            onOpenLiveStageCustomize = {
                selectNavTab(NAV_THEMES)
                openCustomizeSheet()
            },
            onRequestPhotoToCompanion = {
                FeedbackUiBinder.showFeedbackDialog(
                    activity = this,
                    isHybrid3Layer = isHybrid3LayerActive(),
                    initialCategory = FeedbackCategory.FEATURE_IDEA,
                    onStateUpdated = { feedbackUiHandles?.refresh() }
                )
            }
        )
        scroll.addView(body)
        return scroll
    }

    // --- Category 3 (Profile): Account & Entitlements + Queue 6 Feedback Box + Dual-Blackbox V2 ---
    private fun buildVaultAndPackageOverlay(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(DesignSystemV2Tokens.COLOR_BASE_AMOLED)
            visibility = View.GONE
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        body.addView(
            DesignSystemV2Tokens.createPageHeader(
                context = this,
                title = getString(R.string.q7_profile_header_title),
                subtitle = getString(R.string.q7_profile_header_subtitle)
            )
        )
        vaultVersionBadgeText = TextView(this).apply {
            setTextColor(COLOR_CYBER)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        }
        body.addView(vaultVersionBadgeText)

        // Google Play In-App Updates Flexible Banner
        playUpdateBannerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = makeGlassDrawable(0xFF0E2942.toInt(), COLOR_EMERALD, 12)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        playUpdateBannerText = TextView(this).apply {
            setTextColor(0xFFEAF7FF.toInt())
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        playUpdateActionBtn = Button(this).apply {
            text = getString(R.string.play_update_btn)
            isAllCaps = false
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_EMERALD, 0xFF66FFD0.toInt(), 9)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32))
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                when (playUpdateState) {
                    PlayUpdateCoordinator.UpdateUiState.AVAILABLE -> playUpdateCoordinator.startFlexibleDownload(this@MainActivity)
                    PlayUpdateCoordinator.UpdateUiState.READY_TO_INSTALL -> playUpdateCoordinator.completeFlexibleInstall()
                    else -> Unit
                }
            }
        }
        playUpdateBannerRow.addView(playUpdateBannerText)
        playUpdateBannerRow.addView(playUpdateActionBtn)
        body.addView(playUpdateBannerRow)

        // Card 0B: Queue 7B Ranking Phase 0 Local-Only Rank Card + Early Supporter Badge
        profileRankCardHandles = ProfileSettingsV2UiBinder.attachProfileRankCard(
            activity = this,
            parent = body
        )

        // Card 1: Firebase Identity, Cloud 10 Slots & Google Play Delete Account
        val accCard = makeCard(getString(R.string.card_account_title))
        accountStatusText = TextView(this).apply {
            setTextColor(0xFFE6F6FF.toInt())
            textSize = 13.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(2))
        }
        accountSubText = TextView(this).apply {
            setTextColor(0xFF8AA8C6.toInt())
            textSize = 11f
            setPadding(0, 0, 0, dp(4))
        }
        slotsSummaryText = TextView(this).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setLineSpacing(dp(2).toFloat(), 1.0f)
            setPadding(0, 0, 0, dp(8))
        }
        btnGoogleSignIn = Button(this).apply {
            text = getString(R.string.btn_google_sign_in)
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(0xFF38BDF8.toInt(), 0xFF7DD3FC.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            setOnClickListener { startGoogleSignInFlow() }
        }
        onlineActionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        btnCloudSyncNow = Button(this).apply {
            text = getString(R.string.btn_cloud_sync_now)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_EMERALD, 0xFF66FFD0.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.3f).apply { marginEnd = dp(6) }
            setOnClickListener {
                val sess = currentSession ?: firebaseAuthProvider.currentState()
                runCloudVaultSync(sess, silent = false)
            }
        }
        btnGoogleSignOut = Button(this).apply {
            text = getString(R.string.btn_google_sign_out)
            isAllCaps = false
            textSize = 11f
            setTextColor(0xFFFFD8DC.toInt())
            background = makeGlassDrawable(0xFF2B1219.toInt(), 0xFF703140.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
            setOnClickListener { performGoogleSignOut() }
        }
        onlineActionsRow.addView(btnCloudSyncNow)
        onlineActionsRow.addView(btnGoogleSignOut)

        btnDeleteAccount = Button(this).apply {
            text = getString(R.string.btn_delete_account)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFFFFD8DC.toInt())
            background = makeGlassDrawable(0xFF3A0F1B.toInt(), COLOR_DANGER, 10)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            setOnClickListener { showDeleteAccountStep1Dialog() }
        }

        accCard.addView(accountStatusText)
        accCard.addView(accountSubText)
        accCard.addView(slotsSummaryText)
        accCard.addView(btnGoogleSignIn)
        accCard.addView(onlineActionsRow)
        accCard.addView(btnDeleteAccount)
        body.addView(accCard)

        // Card 1B: V3.5.7 Hybrid Tier Billing Storefront (Entitlements & Pro Tiers)
        billingStoreUiHandles = HybridBillingUiBinder.attachHybridStorefrontCard(
            activity = this,
            parent = body,
            onPurchaseClick = { skuId: String -> playBillingManager?.launchPurchase(this@MainActivity, skuId) },
            onRestoreClick = { playBillingManager?.restorePurchases(force = true, userInitiated = true) },
            onVerifierUrlUpdated = { refreshDiagnostics() }
        )

        // Card 2: V3.6.2 Queue 6 In-App Zero-PII Feedback Box (Decoupled from Dual-Blackbox V2)
        feedbackUiHandles = FeedbackUiBinder.attachFeedbackCard(
            activity = this,
            parent = body,
            resolveHybrid3Layer = { isHybrid3LayerActive() }
        )

        // Card 3: Dual-Blackbox V2 Diagnostics Button & Legal Links
        val legalCard = makeCard(getString(R.string.card_legal_title))
        legalCard.addView(Button(this).apply {
            text = getString(R.string.btn_open_blackbox_v2)
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_ROYAL, 0xFFFFE082.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply { bottomMargin = dp(8) }
            setOnClickListener {
                BlackboxV2UiBinder.showV2DiagnosticsDialog(
                    activity = this@MainActivity,
                    defaultCategoryKey = "auto_rescue",
                    enginePath = resolveCurrentEnginePathKey(),
                    fpsMode = WallpaperPrefs.getLocalFpsProfile(this@MainActivity),
                    dispMaxHz = deviceMaxHz.roundToInt(),
                    onTierCResetDone = {
                        draftThemeMode = WallpaperPrefs.THEME_25D_CYBERLAB
                        draftThemeId = ThemeCatalog.THEME_CYBERLAB_25D
                        draftShowChar = true
                        draftVideoHud = false
                        hasUnappliedThemeDraft = false
                        activeCarouselIndex = themeModeToCarouselIndex(draftThemeMode)
                        pushDraftToPreviewRenderer()
                        notifyWallpaperLocalReload(immediate = true)
                        refreshAllUi()
                    },
                    onBannerAcknowledged = {
                        refreshSafeModeBanner()
                        applySafeInsetsToAllViews()
                    }
                )
            }
        })

        val legalRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        legalRow.addView(Button(this).apply {
            text = getString(R.string.btn_privacy_policy)
            isAllCaps = false
            textSize = 10.5f
            setTextColor(0xFFD8EEFF.toInt())
            background = makeGlassDrawable(0xFF102038.toInt(), 0xFF28537E.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { openExternalHttpsUrl(URL_PRIVACY_POLICY) }
        })
        legalRow.addView(Button(this).apply {
            text = getString(R.string.btn_terms_of_use)
            isAllCaps = false
            textSize = 10.5f
            setTextColor(0xFFD8EEFF.toInt())
            background = makeGlassDrawable(0xFF102038.toInt(), 0xFF28537E.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { openExternalHttpsUrl(URL_TERMS_OF_USE) }
        })
        legalRow.addView(Button(this).apply {
            text = getString(R.string.btn_delete_account_web)
            isAllCaps = false
            textSize = 10.5f
            setTextColor(0xFFFFD8DC.toInt())
            background = makeGlassDrawable(0xFF26121A.toInt(), 0xFF6B3242.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { openExternalHttpsUrl(URL_DELETE_ACCOUNT) }
        })
        legalCard.addView(legalRow)

        legalCard.addView(Button(this).apply {
            text = getString(R.string.btn_background_battery)
            isAllCaps = false
            textSize = 12f
            setTextColor(0xFFD8EEFF.toInt())
            background = makeGlassDrawable(0xFF102038.toInt(), 0xFF28537E.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            setOnClickListener { OemDeviceSetupHelper.showOemSetupDialog(this@MainActivity) }
        })
        body.addView(legalCard)

        scroll.addView(body)
        return scroll
    }

    // --- Category 4 (System Settings): Display/FPS/Blur + Language/233 Cities + Companion & Safe Storage + OTA ---
    private fun buildSettingsOverlay(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(DesignSystemV2Tokens.COLOR_BASE_AMOLED)
            visibility = View.GONE
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        settingsV2Handles = ProfileSettingsV2UiBinder.attachSystemSettingsGroupedCards(
            activity = this,
            parent = body,
            onSettingsChangedReload = {
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = true)
                refreshAllUi()
            },
            onLanguageChangedRecreate = { recreate() },
            onOpenFullCustomizeSheet = {
                selectNavTab(NAV_THEMES)
                openCustomizeSheet()
            },
            onOpenWeather233Cities = {
                selectNavTab(NAV_THEMES)
                openCustomizeSheet()
                customizeSheetUiHandles?.selectTab(1)
            },
            onResetCompanionPosition = {
                previewStageRenderer?.resetCompanionPositionLive()
                notifyWallpaperLocalReload(immediate = true)
                companionVaultUiHandles?.refresh()
                vaultCompanionSubHandles?.refresh()
            },
            onSafeCacheCleared = { freedKb: Long, evictedCount: Int ->
                refreshVaultCacheList()
                refreshAutoCleanControls()
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.toast_autoclean_done, freedKb, evictedCount),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onReopenOnboardingGuide = { openOnboardingSetupGuide() },
            aboutSummaryProvider = {
                getString(
                    R.string.q9a_settings_about_summary_format,
                    APP_VERSION_DISPLAY,
                    resolveFriendlyEngineDiagTag(),
                    WallpaperPrefs.getActivePatchVersion(this@MainActivity)
                )
            }
        )

        // Smart Auto-Clean Policy Card
        val cleanCard = makeCard(getString(R.string.card_autoclean_title))
        val cleanToggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        cleanToggleRow.addView(TextView(this).apply {
            text = getString(R.string.switch_autoclean_enable)
            setTextColor(0xFFD6ECFF.toInt())
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        autoCleanSwitch = Switch(this).apply {
            isChecked = WallpaperPrefs.isAutoCleanEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, isChecked: Boolean ->
                if (!isUiInitialized || isBindingControls || isFinishing || isDestroyed) return@setOnCheckedChangeListener
                WallpaperPrefs.setAutoCleanEnabled(this@MainActivity, isChecked)
                refreshAutoCleanControls()
            }
        }
        cleanToggleRow.addView(autoCleanSwitch)
        cleanCard.addView(cleanToggleRow)

        cleanCard.addView(makeSmallLabel(getString(R.string.label_autoclean_tier1)))
        autoCleanIntervalRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        cleanCard.addView(autoCleanIntervalRow)

        cleanCard.addView(makeSmallLabel(getString(R.string.label_autoclean_tier2)))
        vaultCapRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        cleanCard.addView(vaultCapRow)

        autoCleanStatsText = TextView(this).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(8))
        }
        cleanCard.addView(autoCleanStatsText)

        cleanCard.addView(Button(this).apply {
            text = getString(R.string.btn_autoclean_now)
            isAllCaps = false
            textSize = 12f
            setTextColor(0xFFEAF7FF.toInt())
            background = makeGlassDrawable(0xFF10243E.toInt(), 0xFF285582.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            setOnClickListener {
                val rep = SmartCacheCleaner.runPiggybackCleanupIfDue(this@MainActivity, forceNow = true)
                val freedKb = (rep.tier1FreedBytes + rep.tier2FreedBytes) / 1024L
                refreshVaultCacheList()
                refreshAutoCleanControls()
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.toast_autoclean_done, freedKb, rep.evictedModulesCount),
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
        body.addView(cleanCard)

        // OTA Patch Center & nira_vault Per-Module Cache
        val otaCard = makeCard(getString(R.string.card_ota_title))
        patchUrlInput = EditText(this).apply {
            setText(WallpaperPrefs.getPatchManifestUrl(this@MainActivity))
            hint = WallpaperPrefs.DEFAULT_PATCH_MANIFEST_URL
            setHintTextColor(0xFF536C86.toInt())
            setTextColor(0xFFEAF7FF.toInt())
            textSize = 12f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            background = makeGlassDrawable(0xFF07101E.toInt(), 0xFF1F3D5E.toInt(), 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        otaCard.addView(patchUrlInput)

        btnCloudPatch = Button(this).apply {
            text = getString(R.string.btn_check_ota)
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_EMERALD, 0xFF66FFD0.toInt(), 12)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply { bottomMargin = dp(6) }
            setOnClickListener { startCloudPatchCheck() }
        }
        otaCard.addView(btnCloudPatch)

        val rowBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        btnImportZip = Button(this).apply {
            text = getString(R.string.btn_import_zip)
            isAllCaps = false
            textSize = 12f
            setTextColor(0xFFE4F4FF.toInt())
            background = makeGlassDrawable(0xFF10243E.toInt(), 0xFF285582.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) }
            setOnClickListener { openOfflineZipPicker() }
        }
        btnRollback = Button(this).apply {
            text = getString(R.string.btn_rollback_factory)
            isAllCaps = false
            textSize = 12f
            setTextColor(0xFFFFD8DC.toInt())
            background = makeGlassDrawable(0xFF2B1219.toInt(), 0xFF703140.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            setOnClickListener { runRollbackBaseline() }
        }
        rowBtns.addView(btnImportZip)
        rowBtns.addView(btnRollback)
        otaCard.addView(rowBtns)

        patchProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(8)
            ).apply { bottomMargin = dp(6) }
        }
        otaCard.addView(patchProgressBar)

        patchStatusText = TextView(this).apply {
            text = getString(R.string.ota_status_ready)
            setTextColor(0xFF8AB4D8.toInt())
            textSize = 11f
            setPadding(0, 0, 0, dp(8))
        }
        otaCard.addView(patchStatusText)

        vaultCacheHeaderText = TextView(this).apply {
            setTextColor(0xFFB9E5FF.toInt())
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        }
        otaCard.addView(vaultCacheHeaderText)
        vaultCacheContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        otaCard.addView(vaultCacheContainer)
        body.addView(otaCard)

        val diagCard = makeCard("Diagnostics $APP_VERSION_DISPLAY")
        diagnosticsText = TextView(this).apply {
            setTextColor(0xFF93B3D0.toInt())
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setLineSpacing(dp(2).toFloat(), 1.0f)
            setPadding(0, dp(4), 0, 0)
        }
        diagCard.addView(diagnosticsText)
        CustomizeSheetUiBinder.attachDiagnosticsAccordion(this, body, listOf(diagCard))

        scroll.addView(body)
        return scroll
    }

    // --- Power-User Customize Bottom Sheet ("🎛️ แต่ง") ---
    private fun buildCustomizeBottomSheet(): LinearLayout {
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeSheetDrawable(COLOR_GLASS_SHEET, 0xFF264568.toInt(), 22)
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.56f).toInt(),
                Gravity.BOTTOM
            )
        }

        val handle = View(this).apply {
            background = makeGlassDrawable(0xFF456385.toInt(), 0xFF456385.toInt(), 4)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(2)
                bottomMargin = dp(8)
            }
            setOnClickListener { toggleCustomizeSnap() }
        }
        sheet.addView(handle)

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        headerRow.addView(TextView(this).apply {
            text = getString(R.string.sheet_title_advanced)
            setTextColor(0xFFEAF7FF.toInt())
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        btnSheetSnapToggle = Button(this).apply {
            text = getString(R.string.sheet_expand_86)
            isAllCaps = false
            textSize = 11f
            setTextColor(0xFFB9E5FF.toInt())
            background = makeGlassDrawable(0xFF102038.toInt(), 0xFF25476B.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
                marginEnd = dp(6)
            }
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { toggleCustomizeSnap() }
        }
        val btnClose = Button(this).apply {
            text = "✕"
            textSize = 13f
            setTextColor(0xFFFFD8DC.toInt())
            background = makeGlassDrawable(0xFF26121A.toInt(), 0xFF6B3242.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(32))
            setPadding(0, 0, 0, 0)
            setOnClickListener { closeCustomizeSheet() }
        }
        headerRow.addView(btnSheetSnapToggle)
        headerRow.addView(btnClose)
        sheet.addView(headerRow)

        val customizeTabBarHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sheet.addView(customizeTabBarHost)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // A. Layer Mixer & Free SAF Video Import (LKG Two-Phase Commit Armed!)
        val mixerCard = makeCard(getString(R.string.card_mixer_title))
        localVideoStatusText = TextView(this).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            setPadding(0, 0, 0, dp(6))
        }
        mixerCard.addView(localVideoStatusText)

        mixerCard.addView(Button(this).apply {
            text = getString(R.string.btn_import_video_saf)
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_EMERALD, 0xFF66FFD0.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(38)
            ).apply { bottomMargin = dp(8) }
            setOnClickListener { openLocalVideoPickerSaf() }
        })

        val charRow = makeSwitchRow(
            getString(R.string.switch_show_character),
            draftShowChar
        ) { isChecked: Boolean ->
            MediaCodecLeaseGuard.resetCircuitBreaker()
            MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = true)
            previewVideoFallback = false
            draftShowChar = isChecked
            WallpaperPrefs.setShowCharacterForMode(
                this@MainActivity,
                draftThemeMode,
                isChecked,
                syncLegacyKey = !hasUnappliedThemeDraft
            )
            pushDraftToPreviewRenderer()
            if (!hasUnappliedThemeDraft) {
                armLkgTrialIfRiskyTransition("ToggleShowCharacter")
                notifyWallpaperLocalReload()
            }
            reconcilePreviewEngine(forceRestart = false)
            refreshAllUi()
        }
        showCharSwitch = charRow.second
        mixerCard.addView(charRow.first)

        val hudRow = makeSwitchRow(
            getString(R.string.switch_video_hud_overlay),
            draftVideoHud
        ) { isChecked: Boolean ->
            MediaCodecLeaseGuard.resetCircuitBreaker()
            MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = true)
            previewVideoFallback = false
            draftVideoHud = isChecked
            WallpaperPrefs.setVideoHudOverlayEnabled(this@MainActivity, isChecked)
            pushDraftToPreviewRenderer()
            if (!hasUnappliedThemeDraft) {
                armLkgTrialIfRiskyTransition("ToggleVideoHudOverlay")
                notifyWallpaperLocalReload()
            }
            reconcilePreviewEngine(forceRestart = false)
            refreshAllUi()
        }
        videoHudOverlaySwitch = hudRow.second
        mixerCard.addView(hudRow.first)
        body.addView(mixerCard)

        // A2. Battery Color Drive, Audio Device Pulse & Theme Schema V3 Catalog
        val colorCard = makeCard(getString(R.string.card_color_drive_title))
        colorCard.addView(makeSmallLabel(getString(R.string.label_color_drive_mode)))
        colorDriveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        colorCard.addView(colorDriveRow)

        val audioR = makeSwitchRow(
            getString(R.string.switch_audio_pulse),
            WallpaperPrefs.isAudioTriggerEnabled(this)
        ) { isChecked: Boolean ->
            WallpaperPrefs.setAudioTriggerEnabled(this@MainActivity, isChecked)
            notifyWallpaperLocalReload()
            refreshDiagnostics()
        }
        audioTriggerSwitch = audioR.second
        colorCard.addView(audioR.first)

        colorCard.addView(makeSmallLabel(getString(R.string.label_theme_catalog_v3)))
        themeCatalogContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        colorCard.addView(themeCatalogContainer)
        body.addView(colorCard)

        // A3. V3.4.0 Modular Cards staged cleanly for 4-Tab Customize Sheet categorization
        val v340StagingCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        weatherFxUiHandles = WeatherFxUiBinder.attachV340Cards(this, v340StagingCol) { immediate: Boolean ->
            previewStageRenderer?.requestPatchHotReload()
            notifyWallpaperLocalReload(immediate = immediate)
            refreshAllUi()
        }
        val v340WeatherCard = v340StagingCol.getChildAt(0)
        val v340NightTileCard = v340StagingCol.getChildAt(1)
        val v340DualSceneCard = v340StagingCol.getChildAt(2)
        v340StagingCol.removeAllViews()

        // B. 3 Standard Skins & Style Presets
        val styleCard = makeCard(getString(R.string.card_skins_title))
        standardSkinsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        styleCard.addView(standardSkinsContainer)

        stylePresetsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        styleCard.addView(stylePresetsContainer)

        extraCharListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        styleCard.addView(extraCharListContainer)
        body.addView(styleCard)

        // C. LTPO Adaptive FPS & 2.5D Power Controls (Local-Only)
        val perfCard = makeCard("LTPO Adaptive FPS & 2.5D Sensors (Local-Only)")
        fpsHardwareNoteText = makeSmallLabel("")
        perfCard.addView(fpsHardwareNoteText)

        fpsButtonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        perfCard.addView(fpsButtonsRow)

        val gyroR = makeSwitchRow(
            "Gyroscope 2.5D Parallax (~30Hz)",
            WallpaperPrefs.isGyroParallaxEnabled(this)
        ) { isChecked: Boolean ->
            WallpaperPrefs.setGyroParallaxEnabled(this@MainActivity, isChecked)
            if (activeNavTab == NAV_THEMES && previewEnginePath == PreviewEnginePath.GL_STAGE) {
                previewGyro?.start(isChecked)
            }
            previewStageRenderer?.requestPatchHotReload()
            notifyWallpaperLocalReload()
            refreshDiagnostics()
        }
        gyroSwitch = gyroR.second
        perfCard.addView(gyroR.first)

        gyroStrengthLabel = TextView(this).apply {
            setTextColor(0xFFB9E5FF.toInt())
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        perfCard.addView(gyroStrengthLabel)
        gyroStrengthSeekBar = SeekBar(this).apply {
            max = 100
            progress = (WallpaperPrefs.getGyroStrength(this@MainActivity) * 100f).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val s = (progress / 100f).coerceIn(0f, 1f)
                    gyroStrengthLabel.text = getString(R.string.label_gyro_strength, progress)
                    if (fromUser) {
                        WallpaperPrefs.setGyroStrength(this@MainActivity, s)
                        previewStageRenderer?.setGyroStrengthLive(s)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) { notifyWallpaperLocalReload() }
            })
        }
        perfCard.addView(gyroStrengthSeekBar)

        val greetR = makeSwitchRow(
            getString(R.string.switch_unlock_greeting),
            WallpaperPrefs.isUnlockGreetingEnabled(this)
        ) { isChecked: Boolean ->
            WallpaperPrefs.setUnlockGreetingEnabled(this@MainActivity, isChecked)
            notifyWallpaperLocalReload()
            refreshDiagnostics()
        }
        unlockGreetingSwitch = greetR.second
        perfCard.addView(greetR.first)

        val parR = makeSwitchRow(
            getString(R.string.switch_home_parallax),
            WallpaperPrefs.isParallaxEnabled(this)
        ) { isChecked: Boolean ->
            WallpaperPrefs.setParallaxEnabled(this@MainActivity, isChecked)
            previewStageRenderer?.requestPatchHotReload()
            notifyWallpaperLocalReload()
        }
        parallaxSwitch = parR.second
        perfCard.addView(parR.first)

        dimmerLabelText = TextView(this).apply {
            setTextColor(0xFFB9E5FF.toInt())
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        perfCard.addView(dimmerLabelText)
        dimmerSeekBar = SeekBar(this).apply {
            max = 100
            progress = (WallpaperPrefs.getStageRingDim(this@MainActivity) * 100f).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dimF = (progress / 100f).coerceIn(0f, 1f)
                    dimmerLabelText.text = getString(R.string.label_stage_dimmer, progress)
                    if (fromUser) {
                        WallpaperPrefs.setStageRingDim(this@MainActivity, dimF)
                        previewStageRenderer?.setStageRingDimLive(dimF)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) { notifyWallpaperLocalReload() }
            })
        }
        perfCard.addView(dimmerSeekBar)
        body.addView(perfCard)

        // D. Battery Live Simulator & Test Unlock Greeting
        val batCard = makeCard(getString(R.string.card_battery_sim_title))
        val realRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        realDotView = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(8) }
        }
        val realCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        realStatusText = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        realSubText = TextView(this).apply {
            setTextColor(0xFF93B3D0.toInt())
            textSize = 10.5f
        }
        realCol.addView(realStatusText)
        realCol.addView(realSubText)
        realRow.addView(realDotView)
        realRow.addView(realCol)
        batCard.addView(realRow)

        simReadoutText = TextView(this).apply {
            setTextColor(COLOR_CYBER)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        }
        batCard.addView(simReadoutText)

        simSeekBar = SeekBar(this).apply {
            max = 100
            progress = simBatteryPct
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        isSimulatingBattery = true
                        simBatteryPct = progress
                        applyPreviewBatteryState(broadcastToWallpaper = true)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        batCard.addView(simSeekBar)

        val batChips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(6))
        }
        for ((pct, label) in listOf(
            15 to getString(R.string.sim_batt_15),
            45 to getString(R.string.sim_batt_45),
            72 to getString(R.string.sim_batt_72),
            100 to getString(R.string.sim_batt_100)
        )) {
            batChips.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 10.5f
                setTextColor(0xFFE6F4FF.toInt())
                background = makeGlassDrawable(0xFF102038.toInt(), 0xFF23476F.toInt(), 10)
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    isSimulatingBattery = true
                    simBatteryPct = pct
                    simSeekBar.progress = pct
                    applyPreviewBatteryState(broadcastToWallpaper = true)
                }
            })
        }
        batCard.addView(batChips)

        batCard.addView(Button(this).apply {
            text = getString(R.string.btn_test_unlock_greeting)
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = makeGlassDrawable(COLOR_CYBER, 0xFF7CEEFF.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(38)
            ).apply { bottomMargin = dp(6) }
            setOnClickListener {
                previewStageRenderer?.triggerUnlockGreetingNow()
                sendBroadcast(Intent(WallpaperPrefs.ACTION_TEST_UNLOCK_GREETING).apply { setPackage(packageName) })
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.toast_test_greeting, ApproachAAnimator.resolveTimeOfDayGreeting()),
                    Toast.LENGTH_SHORT
                ).show()
            }
        })

        val chgR = makeSwitchRow(
            getString(R.string.switch_sim_charging),
            simCharging
        ) { isChecked: Boolean ->
            isSimulatingBattery = true
            simCharging = isChecked
            applyPreviewBatteryState(broadcastToWallpaper = true)
        }
        simChargeSwitch = chgR.second
        batCard.addView(chgR.first)

        batCard.addView(Button(this).apply {
            text = getString(R.string.btn_reset_real_battery)
            isAllCaps = false
            textSize = 11.5f
            setTextColor(0xFFB9E5FF.toInt())
            background = makeGlassDrawable(0xFF102038.toInt(), 0xFF24476B.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34))
            setOnClickListener { resetToRealDeviceBattery() }
        })
        body.addView(batCard)

        // E. Dormant 3D Lab Card (Visible ONLY in lab3d flavor)
        lab3dCard = makeCard(getString(R.string.card_lab3d_title))
        lab3dCard.visibility = if (FilamentCharacterRenderer.IS_AVAILABLE_IN_BUILD) View.VISIBLE else View.GONE
        val expR = makeSwitchRow(
            getString(R.string.switch_enable_3d_filament),
            WallpaperPrefs.is3dExperimentalEnabled(this)
        ) { isChecked: Boolean ->
            WallpaperPrefs.set3dExperimentalEnabled(this@MainActivity, isChecked)
            if (!isChecked) {
                val sel = CharacterRegistry.getCharacter(this@MainActivity, WallpaperPrefs.getSelectedCharacterId(this@MainActivity))
                if (sel.isFilament3D) WallpaperPrefs.setSelectedCharacterId(this@MainActivity, WallpaperPrefs.DEFAULT_CHARACTER_ID)
            }
            previewStageRenderer?.requestPatchHotReload()
            notifyWallpaperLocalReload()
            refreshAllUi()
        }
        exp3dSwitch = expR.second
        lab3dCard.addView(expR.first)

        exp3dScaleSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (WallpaperPrefs.is3dExperimentalEnabled(this@MainActivity)) View.VISIBLE else View.GONE
        }
        exp3dScaleSection.addView(makeSmallLabel(getString(R.string.label_3d_res_scale)))
        qualityButtonsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        exp3dScaleSection.addView(qualityButtonsRow)
        lab3dCard.addView(exp3dScaleSection)
        body.addView(lab3dCard)

        // Queue 5 (V3.6.0 / VC 31): Pure Additive Per-Character Aura & FX Customize Card (0 edits to locked CustomizeSheetUiBinder)
        val auraFxHandles = CharacterAuraFxUiBinder.buildCharacterAuraFxCard(
            activity = this,
            onCharacterSelected = { charId: String ->
                draftShowChar = true
                WallpaperPrefs.setShowCharacterForMode(
                    this@MainActivity,
                    draftThemeMode,
                    true,
                    syncLegacyKey = !hasUnappliedThemeDraft
                )
                if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, true)
                WallpaperPrefs.setSelectedCharacterId(this@MainActivity, charId)
                pushDraftToPreviewRenderer()
                if (!hasUnappliedThemeDraft) {
                    notifyWallpaperLocalReload()
                }
                reconcilePreviewEngine(forceRestart = false)
                previewStageRenderer?.requestCharacterReload(charId)
                refreshAllUi()
            },
            onAuraChangedLive = { spec: CharacterAuraFxSpec, hasOverride: Boolean ->
                previewStageRenderer?.setCharacterAuraFxLive(spec, hasOverride)
            },
            onAuraCommitted = {
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = false)
            }
        )
        charAuraFxUiHandles = auraFxHandles

        // Queue 5B (V3.6.1 / VC 32): Pure Additive MVP Companion Vault Card + Quick Tune Drawer (Tab 0 ONLY; 0 locked edits)
        val companionHandles = CompanionVaultUiBinder.buildCompanionVaultCard(
            activity = this,
            onToggleChanged = { enabled: Boolean ->
                previewStageRenderer?.setCompanionEnabledLive(enabled)
                notifyWallpaperLocalReload(immediate = true)
            },
            onCompanionEquipped = {
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = true)
            },
            onSizeMmChangedLive = { sizeMm: Float ->
                previewStageRenderer?.setCompanionSizeMmLive(sizeMm)
            },
            onSizeMmCommitted = { sizeMm: Float ->
                previewStageRenderer?.setCompanionSizeMmLive(sizeMm)
                notifyWallpaperLocalReload(immediate = false)
            },
            onHideLockScreenChanged = {
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = false)
            },
            onResetPositionClicked = {
                previewStageRenderer?.resetCompanionPositionLive()
                notifyWallpaperLocalReload(immediate = true)
            }
        )
        companionVaultUiHandles = companionHandles

        // Queue 9B-1 (V3.7.2 / VC 38): Pure Additive Visual Variety Cards (Tabs 0, 1, 3; Home screen 100% untouched)
        val varietyHandles = VisualVarietyUiBinder.buildVisualVarietyCards(
            activity = this,
            onVisualChanged = { immediate: Boolean ->
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = immediate)
                refreshAllUi()
            }
        )
        visualVarietyUiHandles = varietyHandles

        // V3.4.4 Organize all Customize Sheet cards into 4 clean categories + Depth Clock Layer 1.5 controls
        customizeSheetUiHandles = CustomizeSheetUiBinder.attach4TabCustomizeWorkspace(
            activity = this,
            tabBarHost = customizeTabBarHost,
            scrollBody = body,
            visualTabCards = listOf(
                mixerCard,
                varietyHandles.colorMoodCard,
                auraFxHandles.cardView,
                companionHandles.cardView,
                colorCard,
                styleCard,
                lab3dCard
            ),
            weatherTimeTabCards = listOfNotNull(varietyHandles.clockFontCard, v340WeatherCard, v340NightTileCard),
            lockTabCards = listOfNotNull(v340DualSceneCard, batCard),
            powerSystemTabCards = listOf(varietyHandles.motionHapticCard, perfCard),
            onDepthClockChanged = { immediate: Boolean ->
                previewStageRenderer?.requestPatchHotReload()
                notifyWallpaperLocalReload(immediate = immediate)
                refreshAllUi()
            }
        )

        scroll.addView(body)
        sheet.addView(scroll)
        return sheet
    }

    private fun makeCard(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeGlassDrawable(COLOR_CARD_BG, COLOR_BORDER, 14)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        card.addView(TextView(this).apply {
            text = title
            setTextColor(0xFFB9E5FF.toInt())
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        })
        return card
    }

    private fun makeSmallLabel(textStr: String): TextView {
        return TextView(this).apply {
            text = textStr
            setTextColor(0xFF93B3D0.toInt())
            textSize = 11f
            setPadding(0, dp(2), 0, dp(4))
        }
    }

    private fun setSwitchCheckedSilently(sw: Switch, checked: Boolean) {
        if (sw.isChecked == checked) return
        val prev = isBindingControls
        isBindingControls = true
        try {
            sw.isChecked = checked
        } finally {
            isBindingControls = prev
        }
    }

    private fun makeSwitchRow(
        label: String,
        initialChecked: Boolean = false,
        onToggle: (Boolean) -> Unit
    ): Pair<LinearLayout, Switch> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        row.addView(TextView(this).apply {
            text = label
            setTextColor(0xFFD6ECFF.toInt())
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        })
        val sw = Switch(this).apply {
            // Strictly set initialChecked BEFORE attaching listener so view inflation NEVER triggers callbacks!
            isChecked = initialChecked
            setOnCheckedChangeListener { _, isChecked: Boolean ->
                if (!isUiInitialized || isBindingControls || isFinishing || isDestroyed) {
                    return@setOnCheckedChangeListener
                }
                onToggle(isChecked)
            }
        }
        row.addView(sw)
        return row to sw
    }

    // =========================================================================
    // NAVIGATION, 2-TAP CAROUSEL & CUSTOMIZE SHEET CONTROLLERS
    // =========================================================================
    private fun selectNavTab(tabIdx: Int) {
        activeNavTab = tabIdx
        if (tabIdx in NAV_STORE..NAV_SETTINGS) {
            lastSelectedCategory = tabIdx
        }
        closeCustomizeSheet()
        if (::storeOverlayScroll.isInitialized) {
            storeOverlayScroll.visibility = if (tabIdx == NAV_STORE) View.VISIBLE else View.GONE
        }
        widgetsOverlayScroll.visibility = if (tabIdx == NAV_WIDGETS) View.VISIBLE else View.GONE
        if (::studioOverlayScroll.isInitialized) {
            studioOverlayScroll.visibility = if (tabIdx == NAV_STUDIO) View.VISIBLE else View.GONE
        }
        vaultOverlayScroll.visibility = if (tabIdx == NAV_VAULT) View.VISIBLE else View.GONE
        if (::settingsOverlayScroll.isInitialized) {
            settingsOverlayScroll.visibility = if (tabIdx == NAV_SETTINGS) View.VISIBLE else View.GONE
        }
        if (::categorySwipeHost.isInitialized) {
            categorySwipeHost.visibility = if (tabIdx in NAV_STORE..NAV_SETTINGS) View.VISIBLE else View.GONE
        }
        themeDockContainer.visibility = if (tabIdx == NAV_THEMES && !uiHidden) View.VISIBLE else View.GONE
        stageHintPill.visibility = if (tabIdx == NAV_THEMES && !uiHidden) View.VISIBLE else View.GONE
        if (tabIdx != NAV_THEMES) {
            stopAllEphemeralFxDemos(notifyUi = false)
        }
        refreshQuickFxDemoStripUi()

        setPreviewRenderRunning(tabIdx == NAV_THEMES)
        refreshNavBarStyles()
        when (tabIdx) {
            NAV_STORE -> {
                themeStoreUiHandles?.refresh(currentEntitlements, playBillingManager?.getCurrentSnapshot()?.livePrices ?: emptyMap())
                storeIconsSubHandles?.refresh()
                storeCompanionSubHandles?.refresh()
            }
            NAV_WIDGETS -> {
                refreshWidgetsTabUi()
                libAllSubHandles?.refresh()
                libPhotosSubHandles?.refresh()
                libVideosSubHandles?.refresh()
                myStudioLibraryHandles?.refresh()
                downloadsTabUiHandles?.refresh(currentEntitlements)
                vaultCompanionSubHandles?.refresh()
            }
            NAV_VAULT -> {
                refreshLobbyStatus()
                feedbackUiHandles?.refresh()
            }
            NAV_SETTINGS -> {
                settingsV2Handles?.refresh()
                refreshVaultCacheList()
                refreshAutoCleanControls()
                refreshDiagnostics()
            }
        }
    }

    private fun refreshNavBarStyles() {
        if (!isUiInitialized) return
        val isLiveStage = (activeNavTab == NAV_THEMES)
        bottomBarHandles?.updateSelection(
            activeCategory = if (isLiveStage) lastSelectedCategory else activeNavTab,
            isLiveStageMode = isLiveStage
        )
        if (::liveStageToggleBtn.isInitialized) {
            liveStageToggleBtn.visibility = if (isLiveStage) View.GONE else View.VISIBLE
            if (!isLiveStage) {
                liveStageToggleBtn.text = getString(R.string.q7_topbar_live_stage)
                liveStageToggleBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
                liveStageToggleBtn.background = makeGlassDrawable(
                    DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                    COLOR_CYBER,
                    16
                )
            }
        }
    }

    private fun selectStarterThemeCard(index: Int) {
        activeCarouselIndex = index.coerceIn(0, 2)
        val mode = carouselIndexToThemeMode(activeCarouselIndex)
        UiBreadcrumbTracker.record(
            when (mode) {
                WallpaperPrefs.THEME_LIVE_SHADER -> UiBreadcrumbTracker.UiAction.MODE_SHADER
                WallpaperPrefs.THEME_USER_VIDEO -> UiBreadcrumbTracker.UiAction.MODE_VIDEO
                else -> UiBreadcrumbTracker.UiAction.MODE_25D
            }
        )
        MediaCodecLeaseGuard.resetCircuitBreaker()
        MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = true)
        previewVideoFallback = false
        // V3.5.4 Draft Preview Isolation: swiping/tapping cards NEVER mutates live Home Wallpaper
        // or leaks showCharacter across modes before tapping Apply!
        draftThemeMode = mode
        draftThemeId = when (mode) {
            WallpaperPrefs.THEME_LIVE_SHADER -> ThemeCatalog.THEME_OBSIDIAN_SHADER
            WallpaperPrefs.THEME_USER_VIDEO -> ThemeCatalog.THEME_USER_LOCAL_VIDEO
            else -> ThemeCatalog.THEME_CYBERLAB_25D
        }
        draftShowChar = WallpaperPrefs.resolveShowCharacterForMode(this, mode)
        draftVideoHud = WallpaperPrefs.isVideoHudOverlayEnabled(this)
        hasUnappliedThemeDraft = (draftThemeMode != WallpaperPrefs.getActiveThemeMode(this)) ||
            !draftThemeId.equals(WallpaperPrefs.getActiveThemeId(this), ignoreCase = true)

        if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, draftShowChar)
        if (::videoHudOverlaySwitch.isInitialized) setSwitchCheckedSilently(videoHudOverlaySwitch, draftVideoHud)

        pushDraftToPreviewRenderer()
        reconcilePreviewEngine(forceRestart = false)
        refreshAllUi()
    }

    private fun applySelectedThemeAndOpenPicker() {
        val mode = carouselIndexToThemeMode(activeCarouselIndex)
        draftThemeMode = mode
        if (mode == WallpaperPrefs.THEME_USER_VIDEO && resolvePreviewVideoFile() == null) {
            Toast.makeText(this, getString(R.string.toast_pick_video_first), Toast.LENGTH_SHORT).show()
            UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.PICK_VIDEO)
            openLocalVideoPickerSaf()
            return
        }
        UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.LAUNCH_PICKER)
        // Commit draft state to live WallpaperPrefs strictly upon explicit Apply!
        WallpaperPrefs.setActiveThemeMode(this, mode)
        WallpaperPrefs.setActiveThemeId(this, draftThemeId)
        WallpaperPrefs.clearActiveCustomStudioIfNonCustomTheme(this, draftThemeId)
        val isCustomStudioVideo = CustomStudioThemeStore.isCustomStudioThemeId(draftThemeId) &&
            CustomStudioThemeStore.resolveVideoBgFile(this, draftThemeId) != null
        WallpaperPrefs.clearNonAmoledBrightnessDimCarryOver(
            context = this,
            forceClearForVideoMode = (mode == WallpaperPrefs.THEME_USER_VIDEO || isCustomStudioVideo)
        )
        WallpaperPrefs.setShowCharacterForMode(this, mode, draftShowChar, syncLegacyKey = true)
        WallpaperPrefs.setVideoHudOverlayEnabled(this, draftVideoHud)
        EmergencyMedicV2.notifyRecoveryHealthy(this, "THEME_APPLIED_OK")
        refreshSafeModeBanner()
        hasUnappliedThemeDraft = false
        pushDraftToPreviewRenderer()
        armLkgTrialIfRiskyTransition("ApplyThemeToWallpaper")
        notifyWallpaperLocalReload(immediate = true)
        val sess = currentSession ?: firebaseAuthProvider.currentState()
        if (sess.mode == AuthMode.ONLINE) {
            CloudVaultRepository.pushCurrentSlotsIfSignedIn(this, sess)
        }
        releasePreviewMediaLeaseBeforePicker()
        openLiveWallpaperPicker()
    }

    private fun setUiHiddenMode(hidden: Boolean) {
        uiHidden = hidden
        if (hidden) {
            closeCustomizeSheet()
            topBarContainer.visibility = View.GONE
            themeDockContainer.visibility = View.GONE
            bottomNavBar.visibility = View.GONE
            stageHintPill.visibility = View.GONE
            restoreUiPillBtn.visibility = View.VISIBLE
        } else {
            topBarContainer.visibility = View.VISIBLE
            bottomNavBar.visibility = View.VISIBLE
            themeDockContainer.visibility = if (activeNavTab == NAV_THEMES) View.VISIBLE else View.GONE
            stageHintPill.visibility = if (activeNavTab == NAV_THEMES) View.VISIBLE else View.GONE
            restoreUiPillBtn.visibility = View.GONE
        }
        refreshQuickFxDemoStripUi()
    }

    private fun openCustomizeSheet() {
        UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.OPEN_CUSTOMIZE)
        customizeSheetOpen = true
        customizeSheetExpanded = false
        updateCustomizeSheetHeight()
        refreshAllUi()
        customizeScrim.visibility = View.VISIBLE
        customizeSheetPanel.visibility = View.VISIBLE
        stageHintPill.visibility = View.GONE
        refreshQuickFxDemoStripUi()
    }

    private fun closeCustomizeSheet() {
        customizeSheetOpen = false
        customizeScrim.visibility = View.GONE
        customizeSheetPanel.visibility = View.GONE
        if (!uiHidden && activeNavTab == NAV_THEMES) {
            stageHintPill.visibility = View.VISIBLE
        }
        refreshQuickFxDemoStripUi()
    }

    private fun toggleCustomizeSnap() {
        customizeSheetExpanded = !customizeSheetExpanded
        updateCustomizeSheetHeight()
    }

    private fun updateCustomizeSheetHeight() {
        val ratio = if (customizeSheetExpanded) 0.86f else 0.56f
        val targetH = (resources.displayMetrics.heightPixels * ratio).toInt()
        (customizeSheetPanel.layoutParams as FrameLayout.LayoutParams).height = targetH
        customizeSheetPanel.requestLayout()
        btnSheetSnapToggle.text = if (customizeSheetExpanded) getString(R.string.sheet_collapse_56) else getString(R.string.sheet_expand_86)
    }

    // =========================================================================
    // REFRESH UI METHODS
    // =========================================================================
    private fun refreshAllUi() {
        if (!isUiInitialized || isFinishing || isDestroyed) return
        refreshSafeModeBanner()
        refreshThemeCarousel()
        refreshNavBarStyles()
        themeStoreUiHandles?.refresh(currentEntitlements, playBillingManager?.getCurrentSnapshot()?.livePrices ?: emptyMap())
        downloadsTabUiHandles?.refresh(currentEntitlements)
        refreshWidgetsTabUi()
        refreshColorDriveAndThemes()
        weatherFxUiHandles?.refresh()
        customizeSheetUiHandles?.refresh()
        charAuraFxUiHandles?.refresh()
        visualVarietyUiHandles?.refresh()
        companionVaultUiHandles?.refresh()
        profileRankCardHandles?.refresh()
        billingStoreUiHandles?.refresh(playBillingManager?.getCurrentSnapshot())
        refreshLobbyStatus()
        refreshStylePresets()
        refreshCharacterCards()
        refreshLocalPerfControls()
        refreshAutoCleanControls()
        refreshVaultCacheList()
        updateRealBatteryUi()
        updateSimulatorReadout()
        refreshDiagnostics()
    }

    private fun refreshPlayUpdateBanner(customMsg: String = "") {
        if (!isUiInitialized || !::playUpdateBannerRow.isInitialized || !::playUpdateBannerText.isInitialized || !::playUpdateActionBtn.isInitialized) return
        when (playUpdateState) {
            PlayUpdateCoordinator.UpdateUiState.AVAILABLE -> {
                playUpdateBannerRow.visibility = View.VISIBLE
                playUpdateBannerText.text = customMsg.ifEmpty { getString(R.string.play_update_available) }
                playUpdateActionBtn.text = getString(R.string.play_update_download)
                playUpdateActionBtn.isEnabled = true
            }
            PlayUpdateCoordinator.UpdateUiState.DOWNLOADING -> {
                playUpdateBannerRow.visibility = View.VISIBLE
                playUpdateBannerText.text = customMsg.ifEmpty { getString(R.string.play_update_downloading) }
                playUpdateActionBtn.text = getString(R.string.play_update_loading)
                playUpdateActionBtn.isEnabled = false
            }
            PlayUpdateCoordinator.UpdateUiState.READY_TO_INSTALL -> {
                playUpdateBannerRow.visibility = View.VISIBLE
                playUpdateBannerText.text = customMsg.ifEmpty { getString(R.string.play_update_ready) }
                playUpdateActionBtn.text = getString(R.string.play_update_restart)
                playUpdateActionBtn.isEnabled = true
            }
            else -> {
                playUpdateBannerRow.visibility = View.GONE
            }
        }
    }

    private fun refreshWidgetsTabUi() {
        if (!isUiInitialized || !::dockOpacityLabel.isInitialized || !::dockOpacitySeekBar.isInitialized ||
            !::dockFavoritesSummaryText.isInitialized || !::dockCardsContainer.isInitialized
        ) return
        widgetConfigUiHandles?.refresh(realBatteryPct, realCharging, currentEntitlements)
        myStudioLibraryHandles?.refresh()
        val opPct = (WallpaperPrefs.getDockOpacity(this) * 100f).roundToInt()
        dockOpacityLabel.text = getString(R.string.widgets_dock_opacity_label, opPct)
        if (dockOpacitySeekBar.progress != opPct) dockOpacitySeekBar.progress = opPct
        val favPkgs = SmartDockStateManager.resolveFavoritePackages(this, 6)
        val favList = favPkgs.take(4).joinToString(", ") { pkg: String -> pkg.substringAfterLast('.') } +
            if (favPkgs.size > 4) " +${favPkgs.size - 4}" else ""
        dockFavoritesSummaryText.text = getString(R.string.widgets_favorites_summary, favPkgs.size, favList)

        dockCardsContainer.removeAllViews()
        val (accent, _) = SmartDockStateManager.resolveEffectiveColors(this, realBatteryPct, realCharging)
        data class DockSpec(
            val formId: String,
            val title: String,
            val desc: String,
            val mockup: String,
            val providerCls: Class<*>,
            val tierTag: String
        )
        val specs = listOf(
            DockSpec(
                SmartDockStateManager.DOCK_HALO_CAPSULE,
                "Halo Capsule Dock (4×1)",
                getString(R.string.widgets_halo_desc),
                "[ App1 App2 App3 App4 | ⚡${realBatteryPct}% ]",
                HaloCapsuleDockProvider::class.java,
                "FREE CORE"
            ),
            DockSpec(
                SmartDockStateManager.DOCK_ORBIT_RING,
                "Orbit Ring Pod (2×2)",
                getString(R.string.widgets_orbit_desc),
                getString(R.string.widgets_orbit_preview, realBatteryPct),
                OrbitRingPodProvider::class.java,
                if (ThemeCatalog.INTERNAL_TESTING_PREVIEW_UNLOCK) "NIRA PASS • PREVIEW" else "NIRA PASS"
            ),
            DockSpec(
                SmartDockStateManager.DOCK_CYBER_DECK,
                "Cyber Command Deck (4×2)",
                getString(R.string.widgets_deck_desc),
                getString(R.string.widgets_deck_preview, realBatteryPct),
                CyberCommandDeckProvider::class.java,
                if (ThemeCatalog.INTERNAL_TESTING_PREVIEW_UNLOCK) "NIRA PASS • PREVIEW" else "NIRA PASS"
            )
        )
        for (spec in specs) {
            val unlocked = ThemeCatalog.isDockFormUnlocked(spec.formId, currentEntitlements)
            val card = makeCard("${spec.title} [${spec.tierTag}]")
            card.addView(TextView(this).apply {
                text = spec.desc
                setTextColor(0xFF93B3D0.toInt())
                textSize = 11.5f
                setPadding(0, 0, 0, dp(6))
            })
            card.addView(TextView(this).apply {
                text = spec.mockup
                setTextColor(accent)
                textSize = 11f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = makeGlassDrawable(0xFF06101F.toInt(), accent, 12)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            })
            card.addView(Button(this).apply {
                text = if (unlocked) getString(R.string.widgets_btn_pin_home) else getString(R.string.widgets_btn_unlock_pass)
                isAllCaps = false
                textSize = 12.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setTextColor(0xFF04101C.toInt())
                background = makeGlassDrawable(if (unlocked) COLOR_EMERALD else COLOR_ROYAL, accent, 10)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
                setOnClickListener {
                    if (!unlocked) {
                        Toast.makeText(this@MainActivity, getString(R.string.widgets_toast_pass_ready), Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    val pinned = SmartDockStateManager.requestPinWidget(this@MainActivity, spec.providerCls)
                    if (pinned) {
                        Toast.makeText(this@MainActivity, getString(R.string.widgets_toast_pin_requested, spec.title), Toast.LENGTH_SHORT).show()
                    } else {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle(getString(R.string.widgets_dialog_manual_title, spec.title))
                            .setMessage(getString(R.string.widgets_dialog_manual_msg, spec.title))
                            .setPositiveButton(getString(R.string.common_got_it), null)
                            .show()
                    }
                }
            })
            dockCardsContainer.addView(card)
        }
    }

    private fun openDockFavoriteAppsPicker() {
        val apps = SmartDockStateManager.discoverLaunchableApps(this)
        if (apps.isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_no_apps_found), Toast.LENGTH_SHORT).show()
            return
        }
        val currentFavs = SmartDockStateManager.resolveFavoritePackages(this, 6).toMutableSet()
        val labels = apps.map { entry: SmartDockStateManager.LaunchableAppEntry -> entry.label }.toTypedArray()
        val checked = BooleanArray(apps.size) { idx: Int -> apps[idx].packageName in currentFavs }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.widgets_dialog_fav_title))
            .setMultiChoiceItems(labels, checked) { _, which: Int, isChecked: Boolean ->
                val pkg = apps[which].packageName
                if (isChecked) {
                    if (currentFavs.size >= 6) {
                        Toast.makeText(this@MainActivity, getString(R.string.widgets_toast_fav_max), Toast.LENGTH_SHORT).show()
                    } else {
                        currentFavs.add(pkg)
                    }
                } else {
                    currentFavs.remove(pkg)
                }
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .setPositiveButton(getString(R.string.widgets_btn_save_sync_dock)) { _, _ ->
                WallpaperPrefs.setDockFavoriteApps(this@MainActivity, currentFavs.toList())
                SmartDockStateManager.broadcastSync(this@MainActivity)
                refreshWidgetsTabUi()
                Toast.makeText(this@MainActivity, getString(R.string.widgets_toast_fav_updated), Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun refreshColorDriveAndThemes() {
        if (!isUiInitialized || !::colorDriveRow.isInitialized || !::themeCatalogContainer.isInitialized) return
        val activeDrive = WallpaperPrefs.getColorDriveMode(this)
        colorDriveRow.removeAllViews()
        val modes = listOf(
            Triple(WallpaperPrefs.COLOR_DRIVE_BATTERY, getString(R.string.color_drive_battery), true),
            Triple(WallpaperPrefs.COLOR_DRIVE_THEME, getString(R.string.color_drive_theme), true),
            Triple(WallpaperPrefs.COLOR_DRIVE_WEATHER, getString(R.string.color_drive_weather), true)
        )
        for ((key, label, enabled) in modes) {
            val sel = key == activeDrive && enabled
            colorDriveRow.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 10.5f
                isEnabled = enabled
                setTextColor(if (sel) 0xFF04101C.toInt() else if (enabled) 0xFFDCEFFF.toInt() else 0xFF6B8199.toInt())
                background = makeGlassDrawable(
                    if (sel) COLOR_CYBER else 0xFF102038.toInt(),
                    if (sel) COLOR_CYBER else 0xFF23476F.toInt(),
                    9
                )
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    WallpaperPrefs.setColorDriveMode(this@MainActivity, key)
                    previewStageRenderer?.requestPatchHotReload()
                    notifyWallpaperLocalReload()
                    refreshAllUi()
                }
            })
        }

        themeCatalogContainer.removeAllViews()
        val activeThemeId = WallpaperPrefs.getActiveThemeId(this)
        val themes = ThemeCatalog.listAllThemes(this)
        for (item in themes) {
            val selected = item.themeId.equals(activeThemeId, ignoreCase = true)
            val badge = ThemeCatalog.tierDisplayBadge(item, currentEntitlements)
            val unlocked = ThemeCatalog.isThemeUnlocked(item, currentEntitlements)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = makeGlassDrawable(
                    if (selected) 0xFF0E2942.toInt() else COLOR_CARD_BG,
                    if (selected) item.accentArgb else COLOR_BORDER,
                    10
                )
                setPadding(dp(10), dp(7), dp(10), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) }
                setOnClickListener {
                    if (!unlocked) {
                        Toast.makeText(this@MainActivity, getString(R.string.toast_theme_pack_play_billing, item.displayName), Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    MediaCodecLeaseGuard.resetCircuitBreaker()
                    previewVideoFallback = false
                    val targetMode = item.toThemeModePref()
                    val targetShowChar = if (targetMode == WallpaperPrefs.THEME_USER_VIDEO) {
                        WallpaperPrefs.isVideoShowCharacterEnabled(this@MainActivity)
                    } else {
                        item.engineMode == ThemeBundleManifest.MODE_STAGE_25D || item.engineMode == ThemeBundleManifest.MODE_HYBRID_GL
                    }
                    WallpaperPrefs.setActiveThemeId(this@MainActivity, item.themeId)
                    WallpaperPrefs.setActiveThemeMode(this@MainActivity, targetMode)
                    WallpaperPrefs.clearActiveCustomStudioIfNonCustomTheme(this@MainActivity, item.themeId)
                    WallpaperPrefs.setColorDriveMode(this@MainActivity, item.colorDriveDefault)
                    WallpaperPrefs.setSelectedCharacterId(this@MainActivity, item.characterId)
                    WallpaperPrefs.setShowCharacterForMode(this@MainActivity, targetMode, targetShowChar, syncLegacyKey = true)
                    draftThemeMode = targetMode
                    draftThemeId = item.themeId
                    draftShowChar = targetShowChar
                    draftVideoHud = WallpaperPrefs.isVideoHudOverlayEnabled(this@MainActivity)
                    hasUnappliedThemeDraft = false
                    activeCarouselIndex = themeModeToCarouselIndex(targetMode)
                    if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, draftShowChar)
                    if (item.themeId == ThemeCatalog.THEME_ROYAL_GOLD_25D) {
                        WallpaperPrefs.setLocalStylePreset(this@MainActivity, "royal_gold_25d")
                    } else {
                        WallpaperPrefs.setLocalStylePreset(this@MainActivity, "cyber_lab_25d")
                    }
                    pushDraftToPreviewRenderer()
                    armLkgTrialIfRiskyTransition("SelectThemeCatalog:${item.themeId}")
                    reconcilePreviewEngine(forceRestart = false)
                    notifyWallpaperLocalReload()
                    refreshAllUi()
                    Toast.makeText(this@MainActivity, getString(R.string.toast_applied_schema_v3, item.displayName), Toast.LENGTH_SHORT).show()
                }
            }
            row.addView(TextView(this).apply {
                text = (if (selected) "● " else "○ ") + "${item.displayName} [$badge]"
                setTextColor(if (selected) item.accentArgb else 0xFFEAF7FF.toInt())
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            })
            if (item.description.isNotEmpty()) {
                row.addView(TextView(this).apply {
                    text = item.description
                    setTextColor(0xFF8AA8C6.toInt())
                    textSize = 9.5f
                })
            }
            themeCatalogContainer.addView(row)
        }
    }

    private fun refreshThemeCarousel() {
        if (!isUiInitialized || !::themeCarouselRow.isInitialized || !::btnUseThemeNow.isInitialized ||
            !::themeVideoActionRow.isInitialized || !::localVideoStatusText.isInitialized
        ) return
        themeCarouselRow.removeAllViews()
        val hasVideo = WallpaperPrefs.getLocalVideoPath(this).isNotEmpty() &&
            PatchAssetResolver.resolveLocalFile(this, WallpaperPrefs.getLocalVideoPath(this)) != null
        val isDirectPath = shouldPreviewUseDirectFastPath()
        val cards = listOf(
            Triple(0, "NIRA 2.5D", getString(R.string.home_card_25d_sub)),
            Triple(1, "Live Shader", getString(R.string.home_card_shader_sub)),
            Triple(
                2,
                getString(R.string.carousel_user_video_title),
                if (hasVideo) getString(R.string.home_card_video_sub_ready) else getString(R.string.carousel_user_video_import_hint)
            )
        )
        if (::headerSubtitleText.isInitialized) {
            headerSubtitleText.text = when (activeCarouselIndex) {
                1 -> getString(R.string.home_header_subtitle_shader)
                2 -> getString(R.string.home_header_subtitle_video)
                else -> getString(R.string.home_header_subtitle_25d)
            }
        }
        val accent = activeAccentColor()
        btnUseThemeNow.background = makeGlassDrawable(COLOR_ROYAL, 0xFFFFE699.toInt(), 14)
        btnUseThemeNow.setTextColor(0xFF04101C.toInt())

        for ((idx, title, sub) in cards) {
            val active = idx == activeCarouselIndex
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = makeGlassDrawable(
                    if (active) 0xFF0E2942.toInt() else 0xAA0A1424.toInt(),
                    if (active) accent else COLOR_BORDER,
                    12
                )
                setPadding(dp(8), dp(7), dp(8), dp(7))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = dp(6)
                }
                setOnClickListener { selectStarterThemeCard(idx) }
            }
            card.addView(TextView(this).apply {
                text = (if (active) "● " else "") + title
                setTextColor(if (active) accent else 0xFFEAF7FF.toInt())
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                isSingleLine = true
            })
            card.addView(TextView(this).apply {
                text = sub
                setTextColor(if (active) COLOR_EMERALD else 0xFF8AA8C6.toInt())
                textSize = 9.5f
                isSingleLine = true
            })
            themeCarouselRow.addView(card)
        }

        themeVideoActionRow.visibility = if (activeCarouselIndex == 2) View.VISIBLE else View.GONE
        val videoRel = WallpaperPrefs.getLocalVideoPath(this)
        localVideoStatusText.text = if (hasVideo) {
            val modeTag = if (isDirectPath) "Video Fast Path (Frame-Driven OES)" else "Hybrid GL 3-Layer (LKG Protected)"
            getString(R.string.video_status_active, videoRel, modeTag)
        } else {
            getString(R.string.video_status_empty)
        }
        refreshQuickFxDemoStripUi()
    }

    private fun refreshStylePresets() {
        if (!isUiInitialized || !::stylePresetsContainer.isInitialized) return
        stylePresetsContainer.removeAllViews()
        val currentPreset = WallpaperPrefs.getLocalStylePreset(this)
        val presets = listOf(
            Triple("cyber_lab_25d", "Cyber Lab (2.5D)", "Cyan #00E5FF • Auto LTPO • Dim 0%"),
            Triple("royal_gold_25d", "Royal Gold (2.5D)", "Royal #F5B82E • Dim 0%"),
            Triple("amoled_eco", getString(R.string.preset_amoled_eco_title), getString(R.string.preset_amoled_eco_sub)),
            Triple("calm_greeting", "Calm Greeting", "Unlock Greeting + Gyro 65%")
        )
        for (rowIdx in 0..1) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            for (colIdx in 0..1) {
                val item = presets[rowIdx * 2 + colIdx]
                val selected = item.first == currentPreset
                val border = when {
                    selected && item.first == "royal_gold_25d" -> COLOR_ROYAL
                    selected && item.first == "amoled_eco" -> COLOR_EMERALD
                    selected -> COLOR_CYBER
                    else -> COLOR_BORDER
                }
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = makeGlassDrawable(
                        if (selected) 0xFF102840.toInt() else COLOR_CARD_BG,
                        border,
                        11
                    )
                    setPadding(dp(9), dp(7), dp(9), dp(7))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (colIdx == 0) marginEnd = dp(6)
                    }
                    setOnClickListener { applyStylePreset(item.first, item.second) }
                }
                card.addView(TextView(this).apply {
                    text = (if (selected) "● " else "") + item.second
                    setTextColor(if (selected) border else 0xFFEAF7FF.toInt())
                    textSize = 11.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                })
                card.addView(TextView(this).apply {
                    text = item.third
                    setTextColor(0xFF8AA8C6.toInt())
                    textSize = 9.5f
                })
                row.addView(card)
            }
            stylePresetsContainer.addView(row)
        }
    }

    private fun applyStylePreset(presetKey: String, label: String) {
        WallpaperPrefs.setLocalStylePreset(this, presetKey)
        WallpaperPrefs.setActiveThemeMode(this, WallpaperPrefs.THEME_25D_CYBERLAB)
        activeCarouselIndex = 0
        WallpaperPrefs.setShowCharacterForMode(this, WallpaperPrefs.THEME_25D_CYBERLAB, true, syncLegacyKey = true)
        draftThemeMode = WallpaperPrefs.THEME_25D_CYBERLAB
        draftShowChar = true
        hasUnappliedThemeDraft = false
        if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, true)
        when (presetKey) {
            "cyber_lab_25d" -> {
                WallpaperPrefs.setActiveThemeId(this, ThemeCatalog.THEME_CYBERLAB_25D)
                draftThemeId = ThemeCatalog.THEME_CYBERLAB_25D
                WallpaperPrefs.setStageRingDim(this, 0.00f)
                WallpaperPrefs.setAmoledDimEnabled(this, false)
                WallpaperPrefs.setLocalFpsProfile(this, WallpaperPrefs.FPS_AUTO)
            }
            "royal_gold_25d" -> {
                WallpaperPrefs.setActiveThemeId(this, ThemeCatalog.THEME_ROYAL_GOLD_25D)
                draftThemeId = ThemeCatalog.THEME_ROYAL_GOLD_25D
                WallpaperPrefs.setStageRingDim(this, 0.00f)
                WallpaperPrefs.setAmoledDimEnabled(this, false)
            }
            "amoled_eco" -> {
                WallpaperPrefs.setStageRingDim(this, 0.88f)
                WallpaperPrefs.setAmoledDimEnabled(this, true)
                WallpaperPrefs.setLocalFpsProfile(this, WallpaperPrefs.FPS_30)
            }
            "calm_greeting" -> {
                WallpaperPrefs.setStageRingDim(this, 0.00f)
                WallpaperPrefs.setAmoledDimEnabled(this, false)
                WallpaperPrefs.setUnlockGreetingEnabled(this, true)
                WallpaperPrefs.setGyroParallaxEnabled(this, true)
                WallpaperPrefs.setGyroStrength(this, 0.65f)
                previewStageRenderer?.triggerUnlockGreetingNow()
            }
        }
        pushDraftToPreviewRenderer()
        reconcilePreviewEngine(forceRestart = false)
        notifyWallpaperLocalReload()
        val sess = currentSession ?: firebaseAuthProvider.currentState()
        if (sess.mode == AuthMode.ONLINE) CloudVaultRepository.pushCurrentSlotsIfSignedIn(this, sess)
        refreshAllUi()
        Toast.makeText(this, getString(R.string.toast_applied_preset, label), Toast.LENGTH_SHORT).show()
    }

    private fun refreshLocalPerfControls() {
        if (!isUiInitialized || !::gyroStrengthLabel.isInitialized || !::gyroStrengthSeekBar.isInitialized ||
            !::dimmerLabelText.isInitialized || !::dimmerSeekBar.isInitialized ||
            !::fpsHardwareNoteText.isInitialized || !::fpsButtonsRow.isInitialized
        ) return
        val activeFps = WallpaperPrefs.getLocalFpsProfile(this)
        val activeQual = WallpaperPrefs.getDeviceGraphicsQuality(this)
        val dimPct = (WallpaperPrefs.getStageRingDim(this) * 100f).roundToInt()
        val gyroPct = (WallpaperPrefs.getGyroStrength(this) * 100f).roundToInt()

        gyroStrengthLabel.text = getString(R.string.label_gyro_strength, gyroPct)
        if (gyroStrengthSeekBar.progress != gyroPct) gyroStrengthSeekBar.progress = gyroPct

        dimmerLabelText.text = getString(R.string.label_stage_dimmer, dimPct)
        if (dimmerSeekBar.progress != dimPct) dimmerSeekBar.progress = dimPct

        val maxHzInt = deviceMaxHz.roundToInt()
        fpsHardwareNoteText.text = if (deviceSupports120Hz) {
            getString(R.string.label_ltpo_fps_120, maxHzInt)
        } else {
            getString(R.string.label_ltpo_fps_standard, maxHzInt)
        }

        fpsButtonsRow.removeAllViews()
        val fpsOptions = mutableListOf(
            WallpaperPrefs.FPS_AUTO to "Auto LTPO",
            WallpaperPrefs.FPS_30 to "30 fps",
            WallpaperPrefs.FPS_60 to "60 fps"
        )
        if (deviceSupports120Hz) {
            fpsOptions.add(WallpaperPrefs.FPS_120 to "120 fps")
        }
        for ((key, label) in fpsOptions) {
            val selected = key == activeFps
            fpsButtonsRow.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                background = makeGlassDrawable(
                    if (selected) COLOR_CYBER else 0xFF102038.toInt(),
                    if (selected) 0xFF66F2FF.toInt() else 0xFF23476F.toInt(),
                    10
                )
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    WallpaperPrefs.setLocalFpsProfile(this@MainActivity, key)
                    previewStageRenderer?.requestPatchHotReload()
                    notifyWallpaperLocalReload()
                    syncCrashlyticsNonPii()
                    refreshLocalPerfControls()
                    refreshDiagnostics()
                }
            })
        }

        if (FilamentCharacterRenderer.IS_AVAILABLE_IN_BUILD) {
            exp3dScaleSection.visibility = if (WallpaperPrefs.is3dExperimentalEnabled(this)) View.VISIBLE else View.GONE
            qualityButtonsRow.removeAllViews()
            for ((key, label) in listOf(
                WallpaperPrefs.QUALITY_LOW to "0.65x",
                WallpaperPrefs.QUALITY_MEDIUM to "0.80x",
                WallpaperPrefs.QUALITY_HIGH to "1.0x"
            )) {
                val selected = key == activeQual
                qualityButtonsRow.addView(Button(this).apply {
                    text = label
                    isAllCaps = false
                    textSize = 10.5f
                    setTextColor(if (selected) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                    background = makeGlassDrawable(
                        if (selected) COLOR_EMERALD else 0xFF102038.toInt(),
                        if (selected) 0xFF66FFD0.toInt() else 0xFF23476F.toInt(),
                        10
                    )
                    layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
                    setOnClickListener {
                        WallpaperPrefs.setDeviceGraphicsQuality(this@MainActivity, key)
                        previewStageRenderer?.requestPatchHotReload()
                        notifyWallpaperLocalReload()
                        refreshLocalPerfControls()
                    }
                })
            }
        }
    }

    private fun refreshAutoCleanControls() {
        if (!isUiInitialized || !::autoCleanIntervalRow.isInitialized || !::vaultCapRow.isInitialized ||
            !::autoCleanStatsText.isInitialized
        ) return
        val enabled = WallpaperPrefs.isAutoCleanEnabled(this)
        val curInterval = WallpaperPrefs.getAutoCleanIntervalMinutes(this)
        val curCapMb = WallpaperPrefs.getVaultCapMb(this)

        autoCleanIntervalRow.removeAllViews()
        for ((mins, label) in listOf(
            0 to getString(R.string.autoclean_interval_off),
            10 to getString(R.string.autoclean_interval_10m),
            15 to getString(R.string.autoclean_interval_15m),
            20 to getString(R.string.autoclean_interval_20m)
        )) {
            val sel = mins == curInterval
            autoCleanIntervalRow.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 10.5f
                isEnabled = enabled
                setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                background = makeGlassDrawable(
                    if (sel) COLOR_CYBER else 0xFF102038.toInt(),
                    if (sel) COLOR_CYBER else 0xFF23476F.toInt(),
                    9
                )
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    WallpaperPrefs.setAutoCleanIntervalMinutes(this@MainActivity, mins)
                    refreshAutoCleanControls()
                    refreshDiagnostics()
                }
            })
        }

        vaultCapRow.removeAllViews()
        for (cap in listOf(150, 300, 500)) {
            val sel = cap == curCapMb
            vaultCapRow.addView(Button(this).apply {
                text = "$cap MB"
                isAllCaps = false
                textSize = 10.5f
                setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                background = makeGlassDrawable(
                    if (sel) COLOR_EMERALD else 0xFF102038.toInt(),
                    if (sel) COLOR_EMERALD else 0xFF23476F.toInt(),
                    9
                )
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    WallpaperPrefs.setVaultCapMb(this@MainActivity, cap)
                    refreshAutoCleanControls()
                    refreshDiagnostics()
                }
            })
        }

        val cacheKb = SmartCacheCleaner.measureDirBytes(cacheDir) / 1024L
        val vaultMb = PatchAssetResolver.getTotalVaultBytes(this) / (1024.0 * 1024.0)
        val lastClean = formatSyncTime(WallpaperPrefs.getLastAutoCleanAtMs(this))
        autoCleanStatsText.text = getString(R.string.autoclean_stats_format, cacheKb, vaultMb, curCapMb, lastClean)
    }

    private fun refreshCharacterCards() {
        if (!isUiInitialized || !::standardSkinsContainer.isInitialized || !::extraCharListContainer.isInitialized) return
        standardSkinsContainer.removeAllViews()
        extraCharListContainer.removeAllViews()

        val selectedId = WallpaperPrefs.getSelectedCharacterId(this)
        val skins = CharacterRegistry.listStandardSkins(this)
        skins.forEachIndexed { idx: Int, skin: CharacterManifest ->
            val isSelected = skin.id.equals(selectedId, ignoreCase = true)
            val badge = CharacterRegistry.getSkinBadgeLabel(this, skin.id)
            val inVault = PatchAssetResolver.hasSkinBodyInVault(this, skin.id)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = makeGlassDrawable(
                    if (isSelected) 0xFF0E2942.toInt() else COLOR_CARD_BG,
                    if (isSelected) COLOR_CYBER else COLOR_BORDER,
                    11
                )
                setPadding(dp(8), dp(8), dp(8), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = dp(6)
                }
                setOnClickListener {
                    draftShowChar = true
                    WallpaperPrefs.setShowCharacterForMode(
                        this@MainActivity,
                        draftThemeMode,
                        true,
                        syncLegacyKey = !hasUnappliedThemeDraft
                    )
                    if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, true)
                    WallpaperPrefs.setSelectedCharacterId(this@MainActivity, skin.id)
                    pushDraftToPreviewRenderer()
                    if (!hasUnappliedThemeDraft) {
                        armLkgTrialIfRiskyTransition("SelectSkin:${skin.id}")
                        notifyWallpaperLocalReload()
                    }
                    reconcilePreviewEngine(forceRestart = false)
                    previewStageRenderer?.requestCharacterReload(skin.id)
                    val sess = currentSession ?: firebaseAuthProvider.currentState()
                    if (sess.mode == AuthMode.ONLINE) CloudVaultRepository.pushCurrentSlotsIfSignedIn(this@MainActivity, sess)
                    refreshAllUi()
                    Toast.makeText(this@MainActivity, getString(R.string.toast_selected_skin, skin.displayName), Toast.LENGTH_SHORT).show()
                }
            }
            card.addView(TextView(this).apply {
                text = (if (isSelected) "● " else "") + skin.displayName
                setTextColor(if (isSelected) COLOR_CYBER else 0xFFEAF7FF.toInt())
                textSize = 11f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = badge
                setTextColor(if (inVault) COLOR_EMERALD else 0xFF8AA8C6.toInt())
                textSize = 9.5f
            })
            standardSkinsContainer.addView(card)
        }

        val extraChars = CharacterRegistry.listCharacters(this).filter { cm: CharacterManifest ->
            cm.id !in CharacterRegistry.STANDARD_SKIN_IDS && cm.id != WallpaperPrefs.FALLBACK_CHARACTER_ID
        }
        for (item in extraChars) {
            val isSelected = item.id.equals(selectedId, ignoreCase = true)
            val is3D = item.isFilament3D
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = makeGlassDrawable(
                    if (isSelected) 0xFF0E2942.toInt() else COLOR_CARD_BG,
                    if (isSelected) COLOR_CYBER else COLOR_BORDER,
                    10
                )
                setPadding(dp(10), dp(7), dp(10), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
                setOnClickListener {
                    if (is3D && (!FilamentCharacterRenderer.IS_AVAILABLE_IN_BUILD || !WallpaperPrefs.is3dExperimentalEnabled(this@MainActivity))) {
                        Toast.makeText(this@MainActivity, getString(R.string.toast_lab3d_only), Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    WallpaperPrefs.setSelectedCharacterId(this@MainActivity, item.id)
                    previewStageRenderer?.requestCharacterReload(item.id)
                    notifyWallpaperLocalReload()
                    refreshAllUi()
                }
            }
            row.addView(TextView(this).apply {
                text = (if (isSelected) "● " else "○ ") + item.displayName + " (ID: ${item.id})"
                setTextColor(0xFFE2F1FF.toInt())
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            })
            extraCharListContainer.addView(row)
        }
    }

    private fun refreshLobbyStatus() {
        if (!isUiInitialized || !::firebaseAuthProvider.isInitialized || !::vaultVersionBadgeText.isInitialized ||
            !::accountStatusText.isInitialized || !::accountSubText.isInitialized ||
            !::slotsSummaryText.isInitialized || !::btnGoogleSignIn.isInitialized || !::onlineActionsRow.isInitialized ||
            !::btnDeleteAccount.isInitialized
        ) return
        val sess = firebaseAuthProvider.currentState()
        currentSession = sess
        val patchVer = WallpaperPrefs.getActivePatchVersion(this)
        val buildTag = "${BuildConfig.ENGINE_FLAVOR}/${BuildConfig.BUILD_TYPE}".uppercase(Locale.US)
        vaultVersionBadgeText.text = "$APP_VERSION_DISPLAY • $buildTag • SIG:$signingShaShort • $patchVer"

        val idLabel = if (sess.mode == AuthMode.ONLINE) "UID:${sess.uidShort}" else sess.localGuestId
        accountStatusText.text = "${sess.displayName} [$idLabel]"
        accountSubText.text = getString(R.string.account_sub_format, sess.accountBadge, formatSyncTime(sess.lastCloudSyncAtMs))

        val slots = WallpaperPrefs.getModularSlots(this)
        val entCount = currentEntitlements.ownedCharacters.size + currentEntitlements.ownedStages.size + currentEntitlements.ownedItems.size
        slotsSummaryText.text = "10 Slots: char=${slots.character} | stage=${slots.stage} | ped=${slots.pedestal} | Ent=$entCount"

        if (sess.mode == AuthMode.ONLINE) {
            btnGoogleSignIn.visibility = View.GONE
            onlineActionsRow.visibility = View.VISIBLE
            btnDeleteAccount.visibility = View.VISIBLE
            btnCloudSyncNow.isEnabled = !cloudBusy
            btnGoogleSignOut.isEnabled = !cloudBusy
            btnDeleteAccount.isEnabled = !cloudBusy
        } else {
            btnGoogleSignIn.visibility = View.VISIBLE
            btnGoogleSignIn.isEnabled = !cloudBusy
            onlineActionsRow.visibility = View.GONE
            btnDeleteAccount.visibility = View.GONE
        }
    }

    // =========================================================================
    // GOOGLE PLAY 2-STEP IN-APP DELETE ACCOUNT FLOW (+ RecentLogin Re-Auth)
    // =========================================================================
    private fun showDeleteAccountStep1Dialog() {
        val sess = currentSession ?: firebaseAuthProvider.currentState()
        if (sess.mode != AuthMode.ONLINE || sess.uid.isNullOrBlank()) return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_step1_title))
            .setMessage(getString(R.string.delete_step1_msg))
            .setNegativeButton(getString(R.string.common_cancel), null)
            .setPositiveButton(getString(R.string.common_continue)) { _, _ ->
                showDeleteAccountStep2ConfirmDialog(sess)
            }
            .show()
    }

    private fun showDeleteAccountStep2ConfirmDialog(session: AuthSession) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_step2_title))
            .setMessage(getString(R.string.delete_step2_msg, session.displayName))
            .setNegativeButton(getString(R.string.common_cancel), null)
            .setPositiveButton(getString(R.string.delete_step2_confirm)) { _, _ ->
                executeInAppAccountDeletion(session)
            }
            .show()
    }

    private fun executeInAppAccountDeletion(session: AuthSession) {
        val uid = session.uid?.trim().orEmpty()
        if (uid.isEmpty() || cloudBusy) return
        cloudBusy = true
        refreshLobbyStatus()

        CloudVaultRepository.deleteAllUserCloudData(this, uid) { _: Boolean, _: String ->
            firebaseAuthProvider.deleteCurrentAuthAccount { status: FirebaseAuthProvider.DeleteAuthStatus, msg: String ->
                when (status) {
                    FirebaseAuthProvider.DeleteAuthStatus.DELETED -> {
                        cloudBusy = false
                        currentSession = firebaseAuthProvider.signOut()
                        updateMergedEntitlements(UserEntitlements.defaultFree())
                        refreshAllUi()
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.toast_account_deleted),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    FirebaseAuthProvider.DeleteAuthStatus.NEEDS_REAUTH -> {
                        val reauthIntent = firebaseAuthProvider.getSignInIntent()
                        if (reauthIntent != null) {
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                            try {
                                @Suppress("DEPRECATION")
                                startActivityForResult(reauthIntent, REQ_GOOGLE_REAUTH_DELETE)
                            } catch (_: Exception) {
                                cloudBusy = false
                                refreshLobbyStatus()
                            }
                        } else {
                            cloudBusy = false
                            refreshLobbyStatus()
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                    FirebaseAuthProvider.DeleteAuthStatus.FAILED -> {
                        cloudBusy = false
                        refreshLobbyStatus()
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    // =========================================================================
    // OTA PATCH, SAF ZIP, SAF LOCAL VIDEO IMPORT & ROLLBACK
    // =========================================================================
    private fun setPatchButtonsEnabled(enabled: Boolean) {
        if (!isUiInitialized || !::btnCloudPatch.isInitialized || !::btnImportZip.isInitialized ||
            !::btnRollback.isInitialized || !::patchUrlInput.isInitialized || !::patchProgressBar.isInitialized
        ) return
        patchBusy = !enabled
        btnCloudPatch.isEnabled = enabled
        btnImportZip.isEnabled = enabled
        btnRollback.isEnabled = enabled
        patchUrlInput.isEnabled = enabled
        patchProgressBar.visibility = if (enabled) View.GONE else View.VISIBLE
    }

    private fun startCloudPatchCheck() {
        if (patchBusy) return
        val url = patchUrlInput.text?.toString()?.trim().orEmpty()
        if (!PatchSecurityValidator.isValidHttpsUrl(url)) {
            patchStatusText.text = getString(R.string.ota_error_https_only)
            Toast.makeText(this, getString(R.string.toast_https_manifest_only), Toast.LENGTH_SHORT).show()
            return
        }
        WallpaperPrefs.setPatchManifestUrl(this, url)
        setPatchButtonsEnabled(false)
        ioExecutor.execute {
            val result = PatchManager.applyManifestFromHttps(this, url) { msg: String ->
                runOnUiThread { if (isUiInitialized && !isFinishing && !isDestroyed && ::patchStatusText.isInitialized) patchStatusText.text = msg }
            }
            runOnUiThread {
                if (!isUiInitialized || isFinishing || isDestroyed) return@runOnUiThread
                setPatchButtonsEnabled(true)
                patchStatusText.text = result.message
                reconcilePreviewEngine(forceRestart = false)
                refreshAllUi()
                val sess = currentSession ?: firebaseAuthProvider.currentState()
                if (result.success && sess.mode == AuthMode.ONLINE) CloudVaultRepository.pushCurrentSlotsIfSignedIn(this@MainActivity, sess)
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openOfflineZipPicker() {
        if (patchBusy) return
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed"))
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_IMPORT_PATCH_ZIP)
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.toast_no_file_picker), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openLocalVideoPickerSaf() {
        if (patchBusy) return
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/mp4", "video/webm"))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_IMPORT_LOCAL_VIDEO)
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.toast_no_video_picker), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Queue 4A Zero-Permission Local Photo Picker (Android 13+ Photo Picker with SAF ACTION_OPEN_DOCUMENT fallback).
     */
    private fun openStudioPhotoPickerSaf() {
        if (patchBusy) return
        try {
            val pickerIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).apply {
                    this.type = "image/*"
                }
            } else {
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    this.type = "image/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png", "image/webp"))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            @Suppress("DEPRECATION")
            startActivityForResult(pickerIntent, REQ_PICK_STUDIO_PHOTO)
        } catch (_: Throwable) {
            try {
                val safFallback = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    this.type = "image/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                @Suppress("DEPRECATION")
                startActivityForResult(safFallback, REQ_PICK_STUDIO_PHOTO)
            } catch (_: Throwable) {
                Toast.makeText(this, getString(R.string.studio_toast_no_photo_picker), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openPhotoStudioForPickedUri(uri: Uri) {
        PhotoStudioUiBinder.showPhotoStudioWizardDialog(
            activity = this,
            photoUri = uri,
            onThemeSaved = { savedRecord: CustomStudioThemeStore.CustomStudioPackRecord ->
                LocalRankTracker.recordCustomThemeCreated(applicationContext)
                profileRankCardHandles?.refresh()
                refreshVaultCacheList()
                refreshAutoCleanControls()
                myStudioLibraryHandles?.refresh()
                selectNavTab(NAV_WIDGETS)
                selectLibrarySubModeAction?.invoke(NavFiveCategoryController.LIB_SUB_ALL)
                openCustomStudioPreviewDialog(savedRecord)
            }
        )
    }

    /**
     * Queue 4B Zero-Permission Local Video Picker (Android 13+ Photo Picker with SAF ACTION_OPEN_DOCUMENT fallback).
     */
    private fun openStudioVideoPickerSaf() {
        if (patchBusy) return
        try {
            val pickerIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).apply {
                    this.type = "video/*"
                }
            } else {
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    this.type = "video/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/mp4", "video/webm", "video/quicktime"))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            @Suppress("DEPRECATION")
            startActivityForResult(pickerIntent, REQ_PICK_STUDIO_VIDEO)
        } catch (_: Throwable) {
            try {
                val safFallback = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    this.type = "video/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                @Suppress("DEPRECATION")
                startActivityForResult(safFallback, REQ_PICK_STUDIO_VIDEO)
            } catch (_: Throwable) {
                Toast.makeText(this, getString(R.string.studio_toast_no_video_picker), Toast.LENGTH_SHORT).show()
            }
        }
    }

    @androidx.media3.common.util.UnstableApi
    private fun openVideoStudioForPickedUri(uri: Uri) {
        VideoMixerStudioUiBinder.showVideoStudioDialog(
            activity = this,
            videoUri = uri,
            onBeforeExportReleaseLease = {
                setPreviewRenderRunning(false)
                previewStageRenderer?.releaseHybridVideoForPause()
                MediaCodecLeaseGuard.releasePreviewLeases("STUDIO_VIDEO_EXPORT")
            },
            onAfterExportRestorePreview = {
                if (!isFinishing && !isDestroyed) {
                    MediaCodecLeaseGuard.setMainActivityForeground(true)
                    reconcilePreviewEngine(forceRestart = true)
                    if (activeNavTab == NAV_THEMES) {
                        setPreviewRenderRunning(true)
                    }
                }
            },
            onThemeSaved = { savedRecord: CustomStudioThemeStore.CustomStudioPackRecord ->
                LocalRankTracker.recordCustomThemeCreated(applicationContext)
                profileRankCardHandles?.refresh()
                refreshVaultCacheList()
                refreshAutoCleanControls()
                myStudioLibraryHandles?.refresh()
                selectNavTab(NAV_WIDGETS)
                selectLibrarySubModeAction?.invoke(NavFiveCategoryController.LIB_SUB_ALL)
                openCustomStudioPreviewDialog(savedRecord)
            }
        )
    }

    private fun openProceduralMixerStudio() {
        VideoMixerStudioUiBinder.showProceduralMixerStudioDialog(
            activity = this,
            onThemeSaved = { savedRecord: CustomStudioThemeStore.CustomStudioPackRecord ->
                LocalRankTracker.recordCustomThemeCreated(applicationContext)
                profileRankCardHandles?.refresh()
                refreshVaultCacheList()
                refreshAutoCleanControls()
                myStudioLibraryHandles?.refresh()
                selectNavTab(NAV_WIDGETS)
                selectLibrarySubModeAction?.invoke(NavFiveCategoryController.LIB_SUB_ALL)
                openCustomStudioPreviewDialog(savedRecord)
            }
        )
    }

    private fun runLocalZipImport(uri: Uri) {
        if (patchBusy) return
        setPatchButtonsEnabled(false)
        ioExecutor.execute {
            val result = PatchManager.applyLocalZipPatch(this, uri) { msg: String ->
                runOnUiThread { if (isUiInitialized && !isFinishing && !isDestroyed && ::patchStatusText.isInitialized) patchStatusText.text = msg }
            }
            runOnUiThread {
                if (!isUiInitialized || isFinishing || isDestroyed) return@runOnUiThread
                setPatchButtonsEnabled(true)
                patchStatusText.text = result.message
                reconcilePreviewEngine(forceRestart = false)
                refreshAllUi()
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun runLocalVideoImport(uri: Uri) {
        if (patchBusy) return
        patchBusy = true
        Toast.makeText(this, getString(R.string.toast_importing_video), Toast.LENGTH_SHORT).show()
        ioExecutor.execute {
            val result = PatchManager.importLocalVideoSaf(this, uri)
            runOnUiThread {
                if (!isUiInitialized || isFinishing || isDestroyed) return@runOnUiThread
                patchBusy = false
                if (result.success) {
                    MediaCodecLeaseGuard.resetCircuitBreaker()
                    MediaCodecLeaseGuard.tryRecoverMemoryPressureIfHealthy(applicationContext, forceNow = true)
                    activeCarouselIndex = 2
                    previewVideoFallback = false
                    draftThemeMode = WallpaperPrefs.THEME_USER_VIDEO
                    draftThemeId = ThemeCatalog.THEME_USER_LOCAL_VIDEO
                    draftShowChar = WallpaperPrefs.isVideoShowCharacterEnabled(this@MainActivity)
                    draftVideoHud = WallpaperPrefs.isVideoHudOverlayEnabled(this@MainActivity)
                    hasUnappliedThemeDraft = (WallpaperPrefs.getActiveThemeMode(this@MainActivity) != WallpaperPrefs.THEME_USER_VIDEO) ||
                        !draftThemeId.equals(WallpaperPrefs.getActiveThemeId(this@MainActivity), ignoreCase = true)
                    if (::showCharSwitch.isInitialized) setSwitchCheckedSilently(showCharSwitch, draftShowChar)
                    if (::videoHudOverlaySwitch.isInitialized) setSwitchCheckedSilently(videoHudOverlaySwitch, draftVideoHud)
                    pushDraftToPreviewRenderer()
                    if (!hasUnappliedThemeDraft) {
                        WallpaperPrefs.clearActiveCustomStudioIfNonCustomTheme(this@MainActivity, draftThemeId)
                        armLkgTrialIfRiskyTransition("ImportLocalVideoSaf")
                        notifyWallpaperLocalReload()
                    }
                    reconcilePreviewEngine(forceRestart = true)
                    refreshAllUi()
                }
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun runRollbackBaseline() {
        if (patchBusy) return
        setPatchButtonsEnabled(false)
        ioExecutor.execute {
            val result = PatchManager.rollbackToBundledBaseline(this)
            runOnUiThread {
                if (!isUiInitialized || isFinishing || isDestroyed) return@runOnUiThread
                setPatchButtonsEnabled(true)
                patchStatusText.text = result.message
                MediaCodecLeaseGuard.resetCircuitBreaker()
                WallpaperPrefs.setLocalVideoPath(this@MainActivity, "", "")
                WallpaperPrefs.setLocalVideoMetadata(this@MainActivity, VideoMetadataSnapshot())
                WallpaperPrefs.setActiveThemeMode(this@MainActivity, WallpaperPrefs.THEME_25D_CYBERLAB)
                WallpaperPrefs.setActiveThemeId(this@MainActivity, ThemeCatalog.THEME_CYBERLAB_25D)
                WallpaperPrefs.clearActiveCustomStudioIfNonCustomTheme(this@MainActivity, ThemeCatalog.THEME_CYBERLAB_25D)
                WallpaperPrefs.setShowCharacterForMode(this@MainActivity, WallpaperPrefs.THEME_25D_CYBERLAB, true, syncLegacyKey = true)
                draftThemeMode = WallpaperPrefs.THEME_25D_CYBERLAB
                draftThemeId = ThemeCatalog.THEME_CYBERLAB_25D
                draftShowChar = true
                draftVideoHud = false
                hasUnappliedThemeDraft = false
                activeCarouselIndex = 0
                pushDraftToPreviewRenderer()
                reconcilePreviewEngine(forceRestart = true)
                refreshAllUi()
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshVaultCacheList() {
        if (!isUiInitialized || !::vaultCacheContainer.isInitialized || !::vaultCacheHeaderText.isInitialized) return
        vaultCacheContainer.removeAllViews()
        val modules = PatchAssetResolver.listVaultModules(this)
        val totalKb = PatchAssetResolver.getTotalVaultBytes(this) / 1024L
        vaultCacheHeaderText.text = getString(R.string.vault_cache_header_format, modules.size, totalKb)
        if (modules.isEmpty()) {
            vaultCacheContainer.addView(TextView(this).apply {
                text = getString(R.string.vault_cache_empty)
                setTextColor(0xFF728CA8.toInt())
                textSize = 11f
            })
            return
        }
        val protectedSet = SmartCacheCleaner.getProtectedRelativeKeys(this)
        for (mod in modules) {
            val isLocked = mod.relativeKey in protectedSet || mod.slotDir in protectedSet
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeGlassDrawable(COLOR_CARD_BG, COLOR_BORDER, 10)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
            }
            val sizeLabel = if (mod.totalBytes >= 1024L * 1024L) {
                String.format(Locale.US, "%.2f MB", mod.totalBytes / (1024.0 * 1024.0))
            } else {
                "${(mod.totalBytes / 1024L).coerceAtLeast(1L)} KB"
            }
            val lockTag = if (isLocked) " [ACTIVE LOCK]" else ""
            row.addView(TextView(this).apply {
                text = getString(R.string.vault_cache_item_format, mod.relativeKey, lockTag, mod.fileCount, sizeLabel)
                setTextColor(if (isLocked) COLOR_EMERALD else 0xFFD8EEFF.toInt())
                textSize = 10.5f
                typeface = Typeface.MONOSPACE
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            })
            row.addView(Button(this).apply {
                text = getString(R.string.btn_clear_cache)
                isAllCaps = false
                textSize = 10.5f
                setTextColor(0xFFFFD8DC.toInt())
                background = makeGlassDrawable(0xFF2B1219.toInt(), 0xFF703140.toInt(), 8)
                layoutParams = LinearLayout.LayoutParams(dp(64), dp(28))
                setPadding(dp(4), 0, dp(4), 0)
                setOnClickListener {
                    val res = PatchManager.deleteSingleVaultModule(this@MainActivity, mod.slotDir, mod.itemId)
                    if (mod.relativeKey == "videos/user_local") {
                        WallpaperPrefs.setLocalVideoPath(this@MainActivity, "", "")
                        WallpaperPrefs.setLocalVideoMetadata(this@MainActivity, VideoMetadataSnapshot())
                    }
                    reconcilePreviewEngine(forceRestart = true)
                    refreshAllUi()
                    Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_SHORT).show()
                }
            })
            vaultCacheContainer.addView(row)
        }
    }

    private fun refreshDiagnostics() {
        if (!isUiInitialized || !::diagnosticsText.isInitialized || !::firebaseAuthProvider.isInitialized) return
        val stagePath = WallpaperPrefs.getSelectedStageAsset(this)
        val stageOk = CharacterRegistry.hasAssetFile(this, stagePath)
        val selected = CharacterRegistry.getCharacter(this, WallpaperPrefs.getSelectedCharacterId(this))
        val showChar = draftShowChar
        val patchSummary = PatchAssetResolver.getActivePatchSummary(this)
        val vaultMods = PatchAssetResolver.listVaultModules(this).size
        val patchKb = PatchAssetResolver.getTotalVaultBytes(this) / 1024L
        val sess = currentSession ?: firebaseAuthProvider.currentState()

        val fpsProfile = WallpaperPrefs.getLocalFpsProfile(this)
        val fpsSummary = LtpoFrameRateController.formatModeSummary(fpsProfile, deviceMaxHz.roundToInt())
        val gyroOn = WallpaperPrefs.isGyroParallaxEnabled(this)
        val gyroPct = (WallpaperPrefs.getGyroStrength(this) * 100f).roundToInt()
        val dimPct = (WallpaperPrefs.getStageRingDim(this) * 100f).roundToInt()
        val thermalNow = queryThermalLabel()
        val approachDiag = CharacterBitmapLoader.inspectApproachAAssetStatus(this, selected)
        val stageMan = StageManifest.loadForStageAsset(this, stagePath)
        val rxFmt = String.format(Locale.US, "%.3f", stageMan.radiusX)
        val ryFmt = String.format(Locale.US, "%.4f", stageMan.radiusY)
        val tiltFmt = String.format(Locale.US, "%.3f", stageMan.tilt)
        val bevelFmt = String.format(Locale.US, "%.2f", stageMan.bevelShadowStrength)

        val enginePathStr = when {
            shouldPreviewUseDirectFastPath() -> "VideoFastOES (FrameDriven • Unit7 • 0% Timer)"
            isHybrid3LayerActive() -> "HybridGL+VideoOES (3-Layer • Unit7 OES + 0..6 2D <=8)"
            else -> "2.5D Everyday (GLES 2.0 • Flavor=${BuildConfig.ENGINE_FLAVOR})"
        }

        val dockSummary = SmartDockStateManager.getActiveWidgetCountsSummary(this)
        val colorDrive = WallpaperPrefs.getColorDriveMode(this)
        val activeTheme = ThemeCatalog.getActiveTheme(this)
        val audioDiag = if (WallpaperPrefs.isAudioTriggerEnabled(this)) WallpaperPrefs.getLastAudioEvent(this) else "Off"
        val playUpdDiag = WallpaperPrefs.getLastPlayUpdateStatus(this)
        val bbStats = BlackboxRecorder.getStats(this)
        val bbV2Stats = BlackboxV2Store.getStats(this)
        val exitV2Summary = BlackboxV2Store.getLastExitForensicsV2(this).formatCompact()
        val ramShedDiag = EmergencyMedicV2.getActiveEphemeralSummary()
        val exitSummary = ExitForensicsCollector.formatCompactSummary(this)
        val lkgBadge = SafeModeStateGuard.getStatusBadge(this)
        val breakerBadge = MediaCodecLeaseGuard.getBreakerStatusLabel()
        val weatherSnap = WeatherStateStore.getCachedSnapshot(this)
        val weatherDiag = weatherSnap.shortDiagTag(WallpaperPrefs.isWeatherFxEnabled(this))
        val nightDiag = NightModeScheduler.evaluateNightState(this).statusBadge
        val qsTileDiag = WallpaperPrefs.getQuickTileMode(this)
        val dualSceneDiag = DualSceneController.getDiagnosticsLabel(this)
        val billingSnap = playBillingManager?.getCurrentSnapshot()
        val billingDiag = billingSnap?.diagnosticsBadge() ?: "Init/Free"
        val verifierDiag = PurchaseVerifierRegistry.getActiveVerifier().verifierTag
        val weatherSrcDiag = WeatherStateStore.getWeatherSourceDiagLabel(this, weatherSnap)
        val lastSyncAge = WeatherStateStore.formatLastSyncAgeLabel(this, weatherSnap)
        val langDiag = LocalePrefHelper.getSelectedLanguage(this)
        val unitDiag = TemperatureUnitHelper.getSelectedUnit(this)
        val proxyConfigured = CommercialWeatherProxyClient.isValidCommercialProxyUrl(WallpaperPrefs.getWeatherCustomProxyUrl(this))

        val sb = StringBuilder()
        val designDiag = NiraUiTokens.getDesignDiagTag(this)
        val depthClkDiag = if (WallpaperPrefs.isDepthClockEnabled(this)) {
            "ON(${WallpaperPrefs.getDepthClockStyle(this)}/${(WallpaperPrefs.getDepthClockScale(this) * 100f).roundToInt()}%)"
        } else {
            "OFF"
        }
        val motionDiag = previewStageRenderer?.getMotionBusDiagBadge() ?: "READY"
        val dockGlassDiag = "${WallpaperPrefs.getWidgetGlassMode(this)}/${WallpaperPrefs.getWidgetAccentMode(this)}"
        val iconPackDiag = "${WallpaperPrefs.getIconPackStyle(this)}/${WallpaperPrefs.getIconPackShape(this)}/${WallpaperPrefs.getIconPackAccentMode(this)}"
        val pinSupportDiag = if (HomeShortcutPinHelper.isPinShortcutSupported(this)) "OK" else "Manual"
        val activeSet = ThemeLaunchCatalogV357.getActiveThemeSet(this)
        val clockModeDiag = "${WallpaperPrefs.getLockClockMode(this)}(Y=${(WallpaperPrefs.getDepthClockYPct(this) * 100f).roundToInt()}%)"
        val homeBlurDiag = if (WallpaperPrefs.isHomeBlurEnabled(this)) "ON(${activeSet.homeScreen.blurRadius}px/Dim=${(activeSet.homeScreen.dimOverlayAlpha * 100f).roundToInt()}%/${activeSet.homeScreen.transitionMs}ms)" else "OFF"
        val verifierUrlOk = CloudflareReceiptVerifier.isValidVerifierEndpoint(WallpaperPrefs.getBillingVerifierUrl(this))
        val r2StatusDiag = WallpaperPrefs.getR2LastSyncStatus(this)
        sb.appendLine("Version   : $APP_VERSION_DISPLAY | ${BuildConfig.ENGINE_FLAVOR.uppercase(Locale.US)}/${BuildConfig.BUILD_TYPE.uppercase(Locale.US)} | SIG:$signingShaShort")
        sb.appendLine("V3.5.7    : LaunchCatalog=${ThemeLaunchCatalogV357.LAUNCH_DESCRIPTORS.size}(6M/4F) | Verifier=${if (verifierUrlOk) "WORKER_HTTPS" else "OPTION_A_FALLBACK"} | R2=$r2StatusDiag")
        sb.appendLine("V3.5.6    : Lang=$langDiag | Unit=$unitDiag | Cities=${GlobalCityRegistry.ALL_CITIES.size} | CommercialProxy=${if (proxyConfigured) "CONFIGURED" else "OFFLINE_SIM"}")
        sb.appendLine("V3.5.5    : BBv2=${bbV2Stats.infoLines}i/${bbV2Stats.incidentLines}inc (${bbV2Stats.totalBytes}B/64KB) | sid=${BlackboxV2Store.processSessionId} | RamShed=$ramShedDiag")
        sb.appendLine("ExitV2    : $exitV2Summary | FramePcg=${BlackboxV2Store.getLastFrameHistogramSummary()}")
        sb.appendLine("V3.5.0    : ThemeSet=${activeSet.themeId} | ClockMode=$clockModeDiag | HomeBlur=$homeBlurDiag | Subj=${activeSet.homeScreen.subjectScale}x")
        sb.appendLine("V3.4.5    : Adaptive=3Layer(Mono) | IconPack=$iconPackDiag | 20VecApps | Pin=$pinSupportDiag")
        sb.appendLine("V3.4.4    : Design=$designDiag | DepthClock=$depthClkDiag | MotionBus=$motionDiag | DockGlass=$dockGlassDiag")
        sb.appendLine("V3.4.1    : $APP_VERSION_DISPLAY | Billing=$billingDiag | Verifier=$verifierDiag | WeatherSrc=$weatherSrcDiag | LastSync=$lastSyncAge")
        sb.appendLine("V3.4.0    : WeatherFx=$weatherDiag | NightAMOLED=$nightDiag | QSTile=$qsTileDiag | DualScene=$dualSceneDiag")
        sb.appendLine("Watchdog  : LKG=$lkgBadge | Breaker=$breakerBadge | CodecLease=${MediaCodecLeaseGuard.getActiveOwner()}")
        sb.appendLine("Blackbox  : ${bbStats.entryCount} entries (${bbStats.fileBytes} B/64KB) | LastExit=$exitSummary")
        sb.appendLine("PlayReady : API 36 | 16KBPage=${!BuildConfig.HAS_FILAMENT_3D} | R8=Release | OptInReport=ZeroPII")
        sb.appendLine("SmartDock : $dockSummary | Schema=V3 (${activeTheme.themeId}) | ColorDrive=$colorDrive")
        sb.appendLine("SystemSync: MaterialYou=Active | AudioTrigger=$audioDiag | PlayUpdate=$playUpdDiag")
        sb.appendLine("Engine    : $enginePathStr")
        sb.appendLine("Pedestal  : StageLocked(${stageMan.coordinateSpace}) RX=$rxFmt/RY=$ryFmt T=$tiltFmt Tick=${stageMan.tickCount} Bevel=$bevelFmt")
        sb.appendLine("LTPO FPS  : $fpsSummary | DispMax=${deviceMaxHz.roundToInt()}Hz | Thermal=$thermalNow")
        sb.appendLine("AutoClean : On=${WallpaperPrefs.isAutoCleanEnabled(this)} (${WallpaperPrefs.getAutoCleanIntervalMinutes(this)}m Piggyback) | Cap=${WallpaperPrefs.getVaultCapMb(this)}MB")
        sb.appendLine("Gyro      : On=$gyroOn (${gyroPct}%) | Sensor=${WallpaperPrefs.getLastGyroDiag(this)}")
        sb.appendLine("Identity  : ${sess.mode.name} (${sess.uidShort}) | DeleteAccount=InApp2Step")
        sb.appendLine("OTA Vault : $patchSummary | nira_vault=$vaultMods mod(s) (${patchKb} KB)")
        sb.appendLine("Skin L3   : ${selected.id} | Alpha=${approachDiag.bodySourceLabel} | Show=$showChar")
        sb.appendLine("Stage L1  : ${stageMan.stageId}(" + (if (stageOk) "OK" else "FALLBACK") + ") | Bounce=${stageMan.floorBounce} | Dim=${dimPct}%")
        sb.append("Security  : Service Offline 100% • Tier-C AutoBackup Excluded • Zero-Bundled-MP4")
        diagnosticsText.text = sb.toString()
    }

    private fun startGoogleSignInFlow() {
        if (cloudBusy) return
        val signInIntent = firebaseAuthProvider.getSignInIntent()
        if (signInIntent == null) {
            Toast.makeText(this, getString(R.string.toast_firebase_client_id_missing), Toast.LENGTH_LONG).show()
            return
        }
        cloudBusy = true
        refreshLobbyStatus()
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(signInIntent, REQ_GOOGLE_SIGN_IN)
        } catch (_: Exception) {
            cloudBusy = false
            refreshLobbyStatus()
        }
    }

    private fun performGoogleSignOut() {
        if (cloudBusy) return
        currentSession = firebaseAuthProvider.signOut()
        updateMergedEntitlements(UserEntitlements.defaultFree())
        refreshAllUi()
        Toast.makeText(this, getString(R.string.toast_signed_out), Toast.LENGTH_SHORT).show()
    }

    private fun runCloudVaultSync(session: AuthSession, silent: Boolean) {
        if (cloudBusy) return
        cloudBusy = true
        refreshLobbyStatus()
        CloudVaultRepository.syncFullVault(this, session) { summary: CloudVaultRepository.SyncSummary ->
            cloudBusy = false
            updateMergedEntitlements(summary.entitlements)
            refreshAllUi()
            if (!silent) Toast.makeText(this@MainActivity, summary.message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatSyncTime(tsMs: Long): String {
        if (tsMs <= 0L) return getString(R.string.common_never_run)
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(tsMs))
        } catch (_: Exception) {
            "OK"
        }
    }

    private fun applyPreviewBatteryState(broadcastToWallpaper: Boolean) {
        val pct = if (isSimulatingBattery) simBatteryPct else realBatteryPct
        val chg = if (isSimulatingBattery) simCharging else realCharging
        previewStageRenderer?.updateBatteryState(pct, chg)
        if (broadcastToWallpaper) {
            sendBroadcast(Intent(WallpaperPrefs.ACTION_SIMULATE_BATTERY).apply {
                setPackage(packageName)
                putExtra("pct", pct)
                putExtra("charging", chg)
            })
        }
        updateSimulatorReadout()
    }

    private fun resetToRealDeviceBattery() {
        isSimulatingBattery = false
        readStickyBatteryOnce()
        simBatteryPct = realBatteryPct
        simCharging = realCharging
        if (::simSeekBar.isInitialized) simSeekBar.progress = realBatteryPct
        if (::simChargeSwitch.isInitialized) setSwitchCheckedSilently(simChargeSwitch, realCharging)
        applyPreviewBatteryState(broadcastToWallpaper = false)
        sendBroadcast(Intent(WallpaperPrefs.ACTION_SIMULATE_BATTERY).apply {
            setPackage(packageName)
            putExtra("pct", -1)
        })
        Toast.makeText(this, getString(R.string.toast_synced_real_battery, realBatteryPct), Toast.LENGTH_SHORT).show()
    }

    private fun updateRealBatteryUi() {
        if (!isUiInitialized || isFinishing || isDestroyed || !::realDotView.isInitialized ||
            !::realStatusText.isInitialized || !::realSubText.isInitialized ||
            !::simSeekBar.isInitialized || !::simChargeSwitch.isInitialized
        ) return
        val color = BatteryAuraPalette.evaluateArgb(realBatteryPct)
        val zone = BatteryAuraPalette.zoneLabel(realBatteryPct)
        realDotView.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        realStatusText.text = "$realBatteryPct% • $zone"
        realStatusText.setTextColor(color)
        realSubText.text = if (realCharging) {
            getString(R.string.battery_status_charging)
        } else {
            getString(R.string.battery_status_ltpo, deviceMaxHz.roundToInt())
        }
        if (!isSimulatingBattery) {
            simBatteryPct = realBatteryPct
            simCharging = realCharging
            simSeekBar.progress = realBatteryPct
            setSwitchCheckedSilently(simChargeSwitch, realCharging)
            if (!quickDemoChargeActive) {
                previewStageRenderer?.updateBatteryState(realBatteryPct, realCharging)
            }
            updateSimulatorReadout()
        }
    }

    private fun updateSimulatorReadout() {
        if (!isUiInitialized || !::simReadoutText.isInitialized) return
        val pct = if (isSimulatingBattery) simBatteryPct else realBatteryPct
        val chg = if (isSimulatingBattery) simCharging else realCharging
        val color = BatteryAuraPalette.evaluateArgb(pct)
        val zone = BatteryAuraPalette.zoneLabel(pct)
        val srcTag = if (isSimulatingBattery) {
            getString(R.string.battery_source_sim)
        } else {
            getString(R.string.battery_source_real)
        }
        simReadoutText.text = "$srcTag: $pct% • $zone [${if (chg) "CHARGING" else "IDLE"}]"
        simReadoutText.setTextColor(color)
    }

    private fun openLiveWallpaperPicker() {
        awaitingWallpaperPickerReturn = true
        try {
            val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(this@MainActivity, NiraWallpaperService::class.java)
                )
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (_: Exception) {
                awaitingWallpaperPickerReturn = false
                Toast.makeText(this, getString(R.string.toast_no_wallpaper_picker), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openAppBatterySettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            })
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.toast_cannot_open_settings), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openExternalHttpsUrl(url: String) {
        if (!PatchSecurityValidator.isValidHttpsUrl(url)) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.toast_cannot_open_browser), Toast.LENGTH_SHORT).show()
        }
    }

    private fun registerBatteryReceiverSafe() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        val sticky = ContextCompat.registerReceiver(this, batteryReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        if (sticky != null) parseRealBatteryIntent(sticky)
    }

    private fun unregisterBatteryReceiverSafe() {
        if (!receiverRegistered) return
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) { }
        receiverRegistered = false
    }

    private fun readStickyBatteryOnce() {
        val sticky = ContextCompat.registerReceiver(this, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        if (sticky != null) parseRealBatteryIntent(sticky)
    }

    private fun parseRealBatteryIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_POWER_CONNECTED || intent.action == Intent.ACTION_POWER_DISCONNECTED) {
            readStickyBatteryOnce()
            return
        }
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        if (level >= 0) realBatteryPct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
        try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val bmCap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            if (bmCap in 0..100) realBatteryPct = bmCap
        } catch (_: Exception) {
        }
        realCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0
        // Update state variables first; only touch UI Views when Activity UI is fully initialized & alive!
        if (isUiInitialized && !isFinishing && !isDestroyed) {
            updateRealBatteryUi()
        }
    }

    private class EyeIconButtonView(context: Context) : View(context) {
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEAF7FF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CYBER
            style = Paint.Style.FILL
        }
        private val eyePath = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = w * 0.5f
            val cy = h * 0.5f
            val rx = w * 0.28f
            val ry = h * 0.24f
            eyePath.reset()
            eyePath.moveTo(cx - rx, cy)
            eyePath.quadTo(cx, cy - ry * 1.45f, cx + rx, cy)
            eyePath.quadTo(cx, cy + ry * 1.45f, cx - rx, cy)
            eyePath.close()
            canvas.drawPath(eyePath, strokePaint)
            canvas.drawCircle(cx, cy, ry * 0.52f, pupilPaint)
        }
    }
}
// EOF_VERIFIED: MainActivity.kt
