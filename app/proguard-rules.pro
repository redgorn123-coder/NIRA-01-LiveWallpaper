# ============================================================================
# NIRA 01 Live Wallpaper — V3.5.0 (VC 22) R8 / ProGuard Production Rules
# ============================================================================
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# Core Android Entry Points, Application, Wallpaper Engine & Smart Dock AppWidget Providers
-keep class com.nira.livewallpaper.NiraApplication { *; }
-keep class com.nira.livewallpaper.NiraWallpaperService { *; }
-keep class com.nira.livewallpaper.NiraWallpaperService$* { *; }
-keep class com.nira.livewallpaper.MainActivity { *; }
-keep class com.nira.livewallpaper.MainActivity$* { *; }
-keep class com.nira.livewallpaper.HaloCapsuleDockProvider { *; }
-keep class com.nira.livewallpaper.OrbitRingPodProvider { *; }
-keep class com.nira.livewallpaper.CyberCommandDeckProvider { *; }
-keep class com.nira.livewallpaper.SmartDockActionReceiver { *; }
-keep class com.nira.livewallpaper.SmartDockBitmapRenderer { *; }
-keep class com.nira.livewallpaper.SmartDockStateManager { *; }
-keep class com.nira.livewallpaper.SmartDockStateManager$* { *; }
-keep class com.nira.livewallpaper.AudioDeviceTrigger { *; }
-keep class com.nira.livewallpaper.PlayUpdateCoordinator { *; }
-keep class com.nira.livewallpaper.PlayUpdateCoordinator$* { *; }
-keep class com.nira.livewallpaper.I3DCharacterEngine { *; }
-keep class com.nira.livewallpaper.FilamentCharacterRenderer { *; }
-keep class com.nira.livewallpaper.DirectVideoWallpaperRenderer { *; }
-keep class com.nira.livewallpaper.SmartCacheCleaner { *; }
-keep class com.nira.livewallpaper.LtpoFrameRateController { *; }
-keep class com.nira.livewallpaper.CrashTelemetry { *; }

# V3.3.1-V3.3.3 LKG Safe-Mode, Device Containment, Blackbox Forensics & Opt-In Issue Reporter
-keep class com.nira.livewallpaper.SafeModeStateGuard { *; }
-keep class com.nira.livewallpaper.SafeModeStateGuard$* { *; }
-keep class com.nira.livewallpaper.AtomicConfigStore { *; }
-keep class com.nira.livewallpaper.AtomicConfigStore$* { *; }
-keep class com.nira.livewallpaper.MediaCodecLeaseGuard { *; }
-keep class com.nira.livewallpaper.MediaCodecLeaseGuard$* { *; }
-keep class com.nira.livewallpaper.BlackboxRecorder { *; }
-keep class com.nira.livewallpaper.BlackboxRecorder$* { *; }
-keep class com.nira.livewallpaper.ExitForensicsCollector { *; }
-keep class com.nira.livewallpaper.ExitForensicsCollector$* { *; }
-keep class com.nira.livewallpaper.ManualIssueReporter { *; }
-keep class com.nira.livewallpaper.ManualIssueReporter$* { *; }
-keep class com.nira.livewallpaper.UserReportedIssueException { *; }

# V3.4.0 Weather Reactive Core, Auto Day/Night AMOLED, Quick Settings Tile & Lock/Home Dual-Scene
-keep class com.nira.livewallpaper.NiraQuickTileService { *; }
-keep class com.nira.livewallpaper.WeatherCondition { *; }
-keep class com.nira.livewallpaper.WeatherSourceMode { *; }
-keep class com.nira.livewallpaper.WeatherFxIntensity { *; }
-keep class com.nira.livewallpaper.ProvinceLocation { *; }
-keep class com.nira.livewallpaper.WeatherSnapshot { *; }
-keep class com.nira.livewallpaper.WeatherSnapshot$* { *; }
-keep class com.nira.livewallpaper.ThailandProvinceDirectory { *; }
-keep class com.nira.livewallpaper.WeatherDataSource { *; }
-keep class com.nira.livewallpaper.SimulatedWeatherDataSource { *; }
-keep class com.nira.livewallpaper.OfflineCacheWeatherDataSource { *; }
-keep class com.nira.livewallpaper.WeatherDataSourceRegistry { *; }
-keep class com.nira.livewallpaper.WeatherStateStore { *; }
-keep class com.nira.livewallpaper.NightModeScheduler { *; }
-keep class com.nira.livewallpaper.NightModeScheduler$* { *; }
-keep class com.nira.livewallpaper.LockScenePreset { *; }
-keep class com.nira.livewallpaper.DualSceneController { *; }
-keep class com.nira.livewallpaper.DualSceneController$* { *; }
-keep class com.nira.livewallpaper.WeatherFxUiBinder { *; }
-keep class com.nira.livewallpaper.WeatherFxUiBinder$* { *; }

# V3.4.1 Google Play Billing 8.3.0+ (Option A) & Zero-GPS Live Weather WorkManager
-keep class com.nira.livewallpaper.BillingSkuItem { *; }
-keep class com.nira.livewallpaper.BillingCatalog { *; }
-keep class com.nira.livewallpaper.PurchaseVerificationResult { *; }
-keep class com.nira.livewallpaper.PurchaseVerifier { *; }
-keep class com.nira.livewallpaper.BillingEntitlementStore { *; }
-keep class com.nira.livewallpaper.ClientAcknowledgePurchaseVerifier { *; }
-keep class com.nira.livewallpaper.RemoteServerPurchaseVerifierStub { *; }
-keep class com.nira.livewallpaper.PurchaseVerifierRegistry { *; }
-keep class com.nira.livewallpaper.PlayBillingManager { *; }
-keep class com.nira.livewallpaper.PlayBillingManager$* { *; }
-keep class com.nira.livewallpaper.BillingStoreUiBinder { *; }
-keep class com.nira.livewallpaper.BillingStoreUiBinder$* { *; }
-keep class com.nira.livewallpaper.WeatherEndpointConfig { *; }
-keep class com.nira.livewallpaper.WeatherEndpointConfig$* { *; }
-keep class com.nira.livewallpaper.LiveWeatherDataSource { *; }
-keep class com.nira.livewallpaper.LiveWeatherDataSource$* { *; }
-keep class com.nira.livewallpaper.WeatherSyncWorker { *; }
-keep class com.nira.livewallpaper.WeatherSyncScheduler { *; }

# V3.4.4 Cyber Glass Frost Design System, ActivityMotionBus, Depth Clock & Upgraded Smart Dock UI
-keep class com.nira.livewallpaper.NiraUiTokens { *; }
-keep class com.nira.livewallpaper.NiraGlyphView { *; }
-keep class com.nira.livewallpaper.NiraGlyphView$* { *; }
-keep class com.nira.livewallpaper.DayTimePhase { *; }
-keep class com.nira.livewallpaper.ActivityMotionState { *; }
-keep class com.nira.livewallpaper.ActivityMotionBus { *; }
-keep class com.nira.livewallpaper.DepthClockRenderer { *; }
-keep class com.nira.livewallpaper.WidgetConfigUiBinder { *; }
-keep class com.nira.livewallpaper.WidgetConfigUiBinder$* { *; }
-keep class com.nira.livewallpaper.CustomizeSheetUiBinder { *; }
-keep class com.nira.livewallpaper.CustomizeSheetUiBinder$* { *; }

# V3.4.5-V3.4.6 Adaptive App Icon, Vector Home Icon Engine & 1-Tap Shortcut Pinning
-keep class com.nira.livewallpaper.VectorGlyphType { *; }
-keep class com.nira.livewallpaper.IconLaunchMode { *; }
-keep class com.nira.livewallpaper.CuratedVectorAppItem { *; }
-keep class com.nira.livewallpaper.IconPackRegistry { *; }
-keep class com.nira.livewallpaper.IconPackVectorRenderer { *; }
-keep class com.nira.livewallpaper.IconPackVectorRenderer$* { *; }
-keep class com.nira.livewallpaper.HomeShortcutPinHelper { *; }
-keep class com.nira.livewallpaper.HomeShortcutPinHelper$* { *; }
-keep class com.nira.livewallpaper.IconPackUiBinder { *; }
-keep class com.nira.livewallpaper.IconPackUiBinder$* { *; }

# V3.5.0 4-in-1 Cohesive Theme Store, SharedTokens & Dual-Scene Pre-Blur Home Engine
-keep class com.nira.livewallpaper.ThemeSharedTokens { *; }
-keep class com.nira.livewallpaper.ThemePricingSpec { *; }
-keep class com.nira.livewallpaper.ThemeLockScreenSpec { *; }
-keep class com.nira.livewallpaper.ThemeHomeScreenSpec { *; }
-keep class com.nira.livewallpaper.ThemeWidgetSetSpec { *; }
-keep class com.nira.livewallpaper.ThemeIconSetSpec { *; }
-keep class com.nira.livewallpaper.ThemeSetManifest { *; }
-keep class com.nira.livewallpaper.ThemeSetManifest$* { *; }
-keep class com.nira.livewallpaper.ThemeStoreCatalog { *; }
-keep class com.nira.livewallpaper.ThemeStoreUiBinder { *; }
-keep class com.nira.livewallpaper.ThemeStoreUiBinder$* { *; }
-keep class com.nira.livewallpaper.ThemePreviewUiBinder { *; }
-keep class com.nira.livewallpaper.ThemePreviewUiBinder$* { *; }

# V3.5.2 (VC 23) 4-in-1 Theme Store Phase 2/3: Apply Hub, 4x2 Music Controls, Expanded Outline White Icons & FX Preview
-keep class com.nira.livewallpaper.PreviewFxSimState { *; }
-keep class com.nira.livewallpaper.ApplyHubUiBinder { *; }
-keep class com.nira.livewallpaper.ApplyHubUiBinder$* { *; }
-keep class com.nira.livewallpaper.MusicControlBridge { *; }
-keep class com.nira.livewallpaper.MusicControlBridge$* { *; }
-keep class com.nira.livewallpaper.OutlineWhiteGlyph { *; }
-keep class com.nira.livewallpaper.OutlineWhiteAppItem { *; }
-keep class com.nira.livewallpaper.OutlineWhiteIconSet { *; }
-keep class com.nira.livewallpaper.OutlineWhiteIconSet$* { *; }

# V3.5.3-V3.5.4 Process Boot Rescue Gate & Universal Video Viewport Transform / Layer Decoupling
-keep class com.nira.livewallpaper.ProcessBootRescueGate { *; }
-keep class com.nira.livewallpaper.VideoMetadataSnapshot { *; }
-keep class com.nira.livewallpaper.CenterCropUv { *; }
-keep class com.nira.livewallpaper.CharacterStageFxSpec { *; }
-keep class com.nira.livewallpaper.PreviewRenderOverrides { *; }
-keep class com.nira.livewallpaper.VideoViewportTransform { *; }
-keep class com.nira.livewallpaper.VideoViewportTransform$* { *; }

# V3.5.5 (VC 26) Dual-Blackbox V2 (Flight Recorder & Emergency Medic) R8-Safe JSON & Enum Rules
-keep class com.nira.livewallpaper.BlackboxV2Store { *; }
-keep class com.nira.livewallpaper.BlackboxV2Store$* { *; }
-keep class com.nira.livewallpaper.UiBreadcrumbTracker { *; }
-keep class com.nira.livewallpaper.UiBreadcrumbTracker$* { *; }
-keep class com.nira.livewallpaper.EmergencyMedicV2 { *; }
-keep class com.nira.livewallpaper.EmergencyMedicV2$* { *; }
-keep class com.nira.livewallpaper.BlackboxV2UiBinder { *; }
-keep class com.nira.livewallpaper.BlackboxV2UiBinder$* { *; }

# V3.5.6 (VC 27) Queue 3A Global Localization, 220+ Cities, °C/°F & Commercial Weather Proxy Adapter
-keep class com.nira.livewallpaper.LocalePrefHelper { *; }
-keep class com.nira.livewallpaper.TemperatureUnitHelper { *; }
-keep class com.nira.livewallpaper.CityRegion { *; }
-keep class com.nira.livewallpaper.GlobalCity { *; }
-keep class com.nira.livewallpaper.GlobalCityRegistry { *; }
-keep class com.nira.livewallpaper.CommercialWeatherProxyClient { *; }
-keep class com.nira.livewallpaper.CommercialWeatherProxyClient$* { *; }

# V3.5.7 (VC 28) Queue 3B 10-Theme Launch Catalog, Hybrid Billing, Cloudflare Verifier & R2 Downloads
-keep class com.nira.livewallpaper.LaunchAudienceSegment { *; }
-keep class com.nira.livewallpaper.LaunchThemeDescriptor { *; }
-keep class com.nira.livewallpaper.ThemeLaunchCatalogV357 { *; }
-keep class com.nira.livewallpaper.ThemeLaunchStoreUiBinder { *; }
-keep class com.nira.livewallpaper.ThemeLaunchStoreUiBinder$* { *; }
-keep class com.nira.livewallpaper.CloudflareReceiptVerifier { *; }
-keep class com.nira.livewallpaper.CloudflareReceiptVerifier$* { *; }
-keep class com.nira.livewallpaper.HybridBillingUiBinder { *; }
-keep class com.nira.livewallpaper.HybridBillingUiBinder$* { *; }
-keep class com.nira.livewallpaper.ThemeCloudDownloadManager { *; }
-keep class com.nira.livewallpaper.ThemeCloudDownloadManager$* { *; }
-keep class com.nira.livewallpaper.DownloadsTabUiBinder { *; }
-keep class com.nira.livewallpaper.DownloadsTabUiBinder$* { *; }

# V3.5.8 (VC 29) Queue 4A Local-Only Photo Studio, Zero-Cost AI Cutout & Auto-Palette
-keep class com.nira.livewallpaper.StudioCanaryGuard { *; }
-keep class com.nira.livewallpaper.StudioCanaryGuard$* { *; }
-keep class com.nira.livewallpaper.StudioPhotoPipeline { *; }
-keep class com.nira.livewallpaper.StudioPhotoPipeline$* { *; }
-keep class com.nira.livewallpaper.StudioPaletteExtractor { *; }
-keep class com.nira.livewallpaper.StudioPaletteExtractor$* { *; }
-keep class com.nira.livewallpaper.StudioCutoutProcessor { *; }
-keep class com.nira.livewallpaper.StudioCutoutProcessor$* { *; }
-keep class com.nira.livewallpaper.CustomStudioThemeStore { *; }
-keep class com.nira.livewallpaper.CustomStudioThemeStore$* { *; }
-keep class com.nira.livewallpaper.PhotoStudioUiBinder { *; }
-keep class com.nira.livewallpaper.PhotoStudioUiBinder$* { *; }
-keep class com.nira.livewallpaper.CustomStudioPreviewUiBinder { *; }
-keep class com.nira.livewallpaper.CustomStudioPreviewUiBinder$* { *; }

# ML Kit Subject Segmentation Thin Client (Play Services) & AndroidX Palette (0 .so, 16 KB Safe)
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class androidx.palette.** { *; }
-dontwarn androidx.palette.**

# Keep all JSON / Firestore / Theme Bundle V3 / Stage / Character / Patch Manifest Data Models
-keep class com.nira.livewallpaper.ThemeBundleManifest { *; }
-keep class com.nira.livewallpaper.ThemeBundleManifest$* { *; }
-keep class com.nira.livewallpaper.ThemeCatalog { *; }
-keep class com.nira.livewallpaper.StageManifest { *; }
-keep class com.nira.livewallpaper.StageManifest$* { *; }
-keep class com.nira.livewallpaper.CharacterManifest { *; }
-keep class com.nira.livewallpaper.CharacterAnchors { *; }
-keep class com.nira.livewallpaper.PatchManifest { *; }
-keep class com.nira.livewallpaper.PatchAssetEntry { *; }
-keep class com.nira.livewallpaper.CompatibilityTag { *; }
-keep class com.nira.livewallpaper.StageTuningConfig { *; }
-keep class com.nira.livewallpaper.AccessoryManifest { *; }
-keep class com.nira.livewallpaper.Modular10SlotsConfig { *; }
-keep class com.nira.livewallpaper.LoadoutPreset { *; }
-keep class com.nira.livewallpaper.UserEntitlements { *; }
-keep class com.nira.livewallpaper.PurchaseRecord { *; }
-keep class com.nira.livewallpaper.CatalogItem { *; }
-keep class com.nira.livewallpaper.AuthSession { *; }
-keep class com.nira.livewallpaper.AuthMode { *; }

# Google Play In-App Updates Core & Google Play Billing Library 8.3.0+
-keep class com.google.android.play.core.** { *; }
-dontwarn com.google.android.play.core.**
-keep class com.android.billingclient.** { *; }
-dontwarn com.android.billingclient.**

# AndroidX WorkManager (Periodic Zero-GPS WeatherSyncWorker)
-keep class androidx.work.** { *; }
-dontwarn androidx.work.**

# Firebase Auth, Cloud Firestore, Crashlytics & Play Services Auth
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# V3.5.9 (VC 30) Queue 4B Local-Only Video Studio (Media3 Transformer), 6-Layer Mixer & Procedural GLSL
-keep class com.nira.livewallpaper.StudioVideoTransformer { *; }
-keep class com.nira.livewallpaper.StudioVideoTransformer$* { *; }
-keep class com.nira.livewallpaper.StudioLayerMixerSpec { *; }
-keep class com.nira.livewallpaper.StudioLayerMixerSpec$* { *; }
-keep class com.nira.livewallpaper.StudioProceduralGlslGenerator { *; }
-keep class com.nira.livewallpaper.StudioProceduralGlslGenerator$* { *; }
-keep class com.nira.livewallpaper.VideoMixerStudioUiBinder { *; }
-keep class com.nira.livewallpaper.VideoMixerStudioUiBinder$* { *; }

# V3.6.0 (VC 31) Queue 5 Modular Independent Character, Per-Character Aura/FX & 25d_rig_9part Motion Spec
-keep class com.nira.livewallpaper.CharacterAuraFxSpec { *; }
-keep class com.nira.livewallpaper.CharacterAuraFxSpec$* { *; }
-keep class com.nira.livewallpaper.RigPartMotionConfig { *; }
-keep class com.nira.livewallpaper.RigPartMotionConfig$* { *; }
-keep class com.nira.livewallpaper.CharacterRig9PartSpec { *; }
-keep class com.nira.livewallpaper.CharacterRig9PartSpec$* { *; }
-keep class com.nira.livewallpaper.CharacterRig9PartEvaluator { *; }
-keep class com.nira.livewallpaper.ModularCharacterProfile { *; }
-keep class com.nira.livewallpaper.ModularCharacterRegistry { *; }
-keep class com.nira.livewallpaper.CharacterAuraFxUiBinder { *; }
-keep class com.nira.livewallpaper.CharacterAuraFxUiBinder$* { *; }

# V3.6.1 (VC 32) Queue 5B Mini Companion 30 mm Cutout Rig & MVP Companion Vault
-keep class com.nira.livewallpaper.companion.rig.** { *; }

# V3.6.2 (VC 33) Queue 6 In-App Feedback Box (Zero-PII & Zero-Cost Cloudflare Worker Proxy)
-keep class com.nira.livewallpaper.FeedbackCategory { *; }
-keep class com.nira.livewallpaper.FeedbackContextMeta { *; }
-keep class com.nira.livewallpaper.FeedbackPayload { *; }
-keep class com.nira.livewallpaper.FeedbackSubmitStatus { *; }
-keep class com.nira.livewallpaper.FeedbackSubmitResult { *; }
-keep class com.nira.livewallpaper.FeedbackSubmitClient { *; }
-keep class com.nira.livewallpaper.FeedbackSubmitClient$* { *; }
-keep class com.nira.livewallpaper.FeedbackUiBinder { *; }
-keep class com.nira.livewallpaper.FeedbackUiBinder$* { *; }

# V3.6.3 (VC 34) Queue 7A Design System V2 5-Category Navigation, Swipe Guard & UI Binders
-keep class com.nira.livewallpaper.ui.** { *; }

# V3.6.4 (VC 35) Queue 7B Pre-Beta Onboarding, OEM Setup Helper, Play In-App Review & Local Rank Tracker
-keep class com.nira.livewallpaper.onboarding.** { *; }
-keep class com.nira.livewallpaper.settings.** { *; }
-keep class com.nira.livewallpaper.review.** { *; }
-keep class com.nira.livewallpaper.ranking.** { *; }

# V3.7.0 (VC 36) Queue 8 Online Security Phase 1/1C & Cloudflare R2 Multi-Catalog Engine
-keep class com.nira.livewallpaper.security.** { *; }
-keep class com.nira.livewallpaper.r2.** { *; }

# V3.7.1 (VC 37) Queue 9A Pre-Beta UX Polish (1-Tap Live FX Demo Strip)
-keep class com.nira.livewallpaper.ui.QuickFxDemoStripBinder { *; }
-keep class com.nira.livewallpaper.ui.QuickFxDemoStripBinder$* { *; }

# V3.7.2 (VC 38) Queue 9B-1 Visual Variety Pack Part 1/2 (Color Moods, Depth Clock Fonts, Visual Variety Core)
-keep class com.nira.livewallpaper.theme.** { *; }

# Media3 ExoPlayer Core + Transformer/Effect (0 FFmpeg, 0 .so, 16 KB Safe)
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.effect.** { *; }
-keep class androidx.media3.muxer.** { *; }
-keep class androidx.media3.common.** { *; }
-keep class androidx.media3.datasource.** { *; }
-keep class androidx.media3.extractor.** { *; }
-keep class androidx.media3.decoder.** { *; }
-dontwarn androidx.media3.**

# Filament 3D PBR Engine (lab3d flavor only; dontwarn ensures 0 warnings on everyday25d flavor)
-keep class com.google.android.filament.** { *; }
-dontwarn com.google.android.filament.**

# OpenGL ES, SurfaceTexture OES, Surface, Sensor & Audio Callbacks
-keep class android.graphics.SurfaceTexture$OnFrameAvailableListener { *; }
-keepclassmembers class * implements android.graphics.SurfaceTexture$OnFrameAvailableListener {
    public void onFrameAvailable(android.graphics.SurfaceTexture);
}
-keepclassmembers class * implements android.view.SurfaceHolder$Callback {
    public void surface*(***);
}
-keepclassmembers class * implements android.hardware.SensorEventListener {
    public void onSensorChanged(android.hardware.SensorEvent);
    public void onAccuracyChanged(android.hardware.Sensor, int);
}
# EOF_VERIFIED: app/proguard-rules.pro
