package com.nira.livewallpaper

import com.nira.livewallpaper.theme.ColorMoodCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure-JVM Verification Suite 15/15 for Home Screen Brightness Parity Hotfix (V3.7.4 / VC 40 • PR #21):
 * - Gate A: Single-Source-of-Truth daytime 1:1 brightness parity between Preview and Home Service
 *           across both CyberLab Stage and User Video (VIDEO FAST / Hybrid GL), while preserving
 *           Night AMOLED (USER_VIDEO capped at 0.40f) and genuine Lock Screen presets.
 * - Gate B: Framebuffer alpha preservation (glBlendFuncSeparate, 0 alpha-eroding glBlendFunc),
 *           PixelFormat.OPAQUE on WallpaperService SurfaceHolder, cancelable 350ms unlock re-check
 *           with strict screen-off cancellation, and gated HINT_SUPPORTS_DARK_THEME in onComputeColors.
 * - Gate C: Zero Sensor.TYPE_LIGHT, 100% offline NiraWallpaperService, global GLSL <= 8 samplers
 *           (0 GL_TEXTURE8), and #extension GL_OES_EGL_image_external : require on Line 1.
 * - Gate D: Version alignment (versionCode = 40, versionName = "3.7.4", V3.7.4 (VC 40),
 *           DEFAULT_PATCH_VERSION = "Bundled V3.7.4" migrating "Bundled V3.7.3"),
 *           KEY_V374_BRIGHTNESS_PARITY_MIGRATED registered in LOCAL_ONLY_EXCLUDED_KEYS,
 *           and mandatory EOF_VERIFIED footers + 0 unfinished markers.
 */
class HomeBrightnessParityV374Test {

    private fun resolveAppFile(relPath: String): File {
        val candidates = listOf(
            File(relPath),
            File("app/$relPath"),
            File("../app/$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not resolve $relPath from cwd=${File(".").absolutePath}")
    }

    // =========================================================================
    // GATE A: Daytime 1:1 Brightness Parity & Night/Lock Preservation
    // =========================================================================

    @Test
    fun gateA_daytimeNormalMode_hasExactZeroDimAndBitExactPreviewHomeParity() {
        // Default preference constants must be strictly bright/neutral
        assertEquals(0.0f, WallpaperPrefs.DEFAULT_STAGE_RING_DIM, 0.0001f)
        assertFalse(WallpaperPrefs.DEFAULT_AMOLED_DIM)
        assertEquals(0.0f, ColorMoodCatalog.DEFAULT_READABILITY_SCRIM, 0.0001f)
        assertEquals("none", ColorMoodCatalog.GRADE_NONE)

        // CyberLab Stage: Preview vs Home at 09:37 AM daytime (isNightActive = false, unlocked)
        val previewStage = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = true,
            isVideoSurface = false,
            pedestalFxEnabled = true,
            stageRingDim = WallpaperPrefs.DEFAULT_STAGE_RING_DIM,
            amoledDimEnabled = WallpaperPrefs.DEFAULT_AMOLED_DIM,
            isNightActive = false,
            nightDimFactor = 0.0f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.0f,
            readabilityScrimAlpha = ColorMoodCatalog.DEFAULT_READABILITY_SCRIM,
            colorGradeIndex = ColorMoodCatalog.colorGradeToShaderIndex(ColorMoodCatalog.GRADE_NONE)
        )
        val homeStage = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = false,
            isVideoSurface = false,
            pedestalFxEnabled = true,
            stageRingDim = WallpaperPrefs.DEFAULT_STAGE_RING_DIM,
            amoledDimEnabled = WallpaperPrefs.DEFAULT_AMOLED_DIM,
            isNightActive = false,
            nightDimFactor = 0.0f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.0f,
            readabilityScrimAlpha = ColorMoodCatalog.DEFAULT_READABILITY_SCRIM,
            colorGradeIndex = ColorMoodCatalog.colorGradeToShaderIndex(ColorMoodCatalog.GRADE_NONE)
        )
        assertEquals(previewStage, homeStage)
        assertEquals(0.0f, homeStage.effectiveStageDim, 0.0001f)
        assertEquals(0.0f, homeStage.effectiveNightDim, 0.0001f)
        assertEquals(0.0f, homeStage.effectiveVideoDim, 0.0001f)
        assertEquals(0.0f, homeStage.effectiveAmoledDim, 0.0001f)
        assertEquals(0.0f, homeStage.effectiveHomeDimAlpha, 0.0001f)
        assertEquals(0.0f, homeStage.effectiveReadabilityScrim, 0.0001f)
        assertEquals(0, homeStage.effectiveColorGradeIndex)

        // User Video (VIDEO FAST & Hybrid GL): Preview vs Home daytime parity
        val previewVideo = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = true,
            isVideoSurface = true,
            pedestalFxEnabled = false,
            stageRingDim = WallpaperPrefs.DEFAULT_STAGE_RING_DIM,
            amoledDimEnabled = WallpaperPrefs.DEFAULT_AMOLED_DIM,
            isNightActive = false,
            nightDimFactor = 0.0f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.0f,
            readabilityScrimAlpha = ColorMoodCatalog.DEFAULT_READABILITY_SCRIM,
            colorGradeIndex = ColorMoodCatalog.colorGradeToShaderIndex(ColorMoodCatalog.GRADE_NONE)
        )
        val homeVideo = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = false,
            isVideoSurface = true,
            pedestalFxEnabled = false,
            stageRingDim = WallpaperPrefs.DEFAULT_STAGE_RING_DIM,
            amoledDimEnabled = WallpaperPrefs.DEFAULT_AMOLED_DIM,
            isNightActive = false,
            nightDimFactor = 0.0f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.0f,
            readabilityScrimAlpha = ColorMoodCatalog.DEFAULT_READABILITY_SCRIM,
            colorGradeIndex = ColorMoodCatalog.colorGradeToShaderIndex(ColorMoodCatalog.GRADE_NONE)
        )
        assertEquals(previewVideo, homeVideo)
        assertEquals(0.0f, homeVideo.effectiveStageDim, 0.0001f)
        assertEquals(0.0f, homeVideo.effectiveNightDim, 0.0001f)
        assertEquals(0.0f, homeVideo.effectiveVideoDim, 0.0001f)
        assertEquals(0.0f, homeVideo.effectiveAmoledDim, 0.0001f)
        assertEquals(0.0f, homeVideo.effectiveHomeDimAlpha, 0.0001f)
        assertEquals(0.0f, homeVideo.effectiveReadabilityScrim, 0.0001f)
        assertEquals(0, homeVideo.effectiveColorGradeIndex)
    }

    @Test
    fun gateA_nightAmoledAndLockPresets_preservedWithVideoCapAndNanSafety() {
        // Genuine Night AMOLED on CyberLab stage dims to 0.72f + AMOLED dim
        val nightStage = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = false,
            isVideoSurface = false,
            pedestalFxEnabled = true,
            stageRingDim = 0.0f,
            amoledDimEnabled = false,
            isNightActive = true,
            nightDimFactor = 0.72f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.0f,
            readabilityScrimAlpha = 0.0f,
            colorGradeIndex = 0
        )
        assertEquals(0.72f, nightStage.effectiveNightDim, 0.0001f)
        assertEquals(1.0f, nightStage.effectiveAmoledDim, 0.0001f)

        // Genuine Night AMOLED on USER_VIDEO stays capped at 0.40f with no double AMOLED multiply
        val nightVideo = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = false,
            isVideoSurface = true,
            pedestalFxEnabled = false,
            stageRingDim = 0.0f,
            amoledDimEnabled = false,
            isNightActive = true,
            nightDimFactor = 0.72f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.0f,
            readabilityScrimAlpha = 0.0f,
            colorGradeIndex = 0
        )
        assertEquals(0.40f, nightVideo.effectiveVideoDim, 0.0001f)
        assertEquals(0.40f, nightVideo.effectiveNightDim, 0.0001f)
        assertEquals(0.0f, nightVideo.effectiveAmoledDim, 0.0001f)

        // Daytime 09:37 AM (577 min) is strictly outside default 22:00-06:00 night window
        assertFalse(
            "09:37 AM must NOT be inside default 22:00-06:00 night window",
            NightModeScheduler.isWithinNightWindow(
                currentMinuteOfDay = 9 * 60 + 37,
                startMinute = NightModeScheduler.DEFAULT_START_MINUTE,
                endMinute = NightModeScheduler.DEFAULT_END_MINUTE
            )
        )

        // Non-finite inputs sanitize safely to 0.0f
        val nanSafe = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = false,
            isVideoSurface = true,
            pedestalFxEnabled = true,
            stageRingDim = Float.NaN,
            amoledDimEnabled = false,
            isNightActive = true,
            nightDimFactor = Float.POSITIVE_INFINITY,
            dualSceneLockActive = true,
            dualSceneExtraStageDim = Float.NaN,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = Float.NaN,
            readabilityScrimAlpha = Float.NaN,
            colorGradeIndex = -5
        )
        assertEquals(0.0f, nanSafe.effectiveStageDim, 0.0001f)
        assertEquals(0.0f, nanSafe.effectiveNightDim, 0.0001f)
        assertEquals(0.0f, nanSafe.effectiveVideoDim, 0.0001f)
        assertEquals(0.0f, nanSafe.effectiveHomeDimAlpha, 0.0001f)
        assertEquals(0.0f, nanSafe.effectiveReadabilityScrim, 0.0001f)
        assertEquals(0, nanSafe.effectiveColorGradeIndex)
    }

    // =========================================================================
    // GATE B: GL Alpha Integrity, Opaque Surface, Unlock Sync & Color Hints
    // =========================================================================

    @Test
    fun gateB_glBlendFuncSeparate_opaqueSurface_unlockSelfHeal_andGatedColorHints() {
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        assertFalse(
            "ModularStageRenderer must NOT use alpha-eroding glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)",
            rendererSrc.contains("glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)")
        )
        val sepCount = Regex("""glBlendFuncSeparate\(""").findAll(rendererSrc).count()
        assertTrue("ModularStageRenderer must use glBlendFuncSeparate on all 6 alpha-blended passes (found $sepCount)", sepCount >= 6)
        assertTrue(
            "ModularStageRenderer must wire resolveStageBrightnessParityInto into Layer 1 passes",
            rendererSrc.contains("resolveStageBrightnessParityInto(")
        )
        assertTrue(
            "ModularStageRenderer must re-verify DualSceneController.isDeviceLockedNow on Home refresh/render",
            rendererSrc.contains("DualSceneController.isDeviceLockedNow(context)")
        )

        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        assertTrue(
            "NiraWallpaperService must lock SurfaceHolder format to PixelFormat.OPAQUE",
            serviceSrc.contains("setFormat(PixelFormat.OPAQUE)")
        )
        assertTrue(
            "NiraWallpaperService must define cancelable postUnlockKeyguardRecheckRunnable",
            serviceSrc.contains("postUnlockKeyguardRecheckRunnable")
        )
        val cancelCount = Regex("""removeCallbacks\(postUnlockKeyguardRecheckRunnable\)""").findAll(serviceSrc).count()
        assertTrue(
            "postUnlockKeyguardRecheckRunnable must be canceled across visibility/hide/destroy/unlock paths (found $cancelCount)",
            cancelCount >= 5
        )
        assertTrue(
            "onComputeColors must gate HINT_SUPPORTS_DARK_THEME on active Night/AMOLED state",
            serviceSrc.contains("val darkWallpaperActive = nightActive || WallpaperPrefs.isAmoledDimEnabled(applicationContext)") &&
                serviceSrc.contains("val colorHints = if (darkWallpaperActive) WallpaperColors.HINT_SUPPORTS_DARK_THEME else 0")
        )
    }

    // =========================================================================
    // GATE C: Zero Sensor.TYPE_LIGHT, Offline Service & GLSL Invariants
    // =========================================================================

    @Test
    fun gateC_zeroAmbientLightSensor_offlineService_andGlslInvariants() {
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val shaderSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/GlShaderLib.kt").readText(Charsets.UTF_8)

        assertFalse("NiraWallpaperService must NEVER use Sensor.TYPE_LIGHT", serviceSrc.contains("TYPE_LIGHT"))
        assertFalse("ModularStageRenderer must NEVER use Sensor.TYPE_LIGHT", rendererSrc.contains("TYPE_LIGHT"))
        assertFalse("MainActivity must NEVER use Sensor.TYPE_LIGHT", mainActSrc.contains("TYPE_LIGHT"))

        for (forbidden in listOf("import java.net.", "import okhttp3.", "import retrofit2.", "import com.google.firebase.", "HttpURLConnection")) {
            assertFalse("NiraWallpaperService must remain 100% offline (found $forbidden)", serviceSrc.contains(forbidden))
        }

        assertFalse("ModularStageRenderer must NEVER use GL_TEXTURE8", rendererSrc.contains("GL_TEXTURE8"))
        assertFalse("GlShaderLib must NEVER use GL_TEXTURE8", shaderSrc.contains("GL_TEXTURE8"))

        val oesFirstLine = GlShaderLib.STAGE_VIDEO_OES_FRAG.lineSequence().first().trim()
        assertEquals("#extension GL_OES_EGL_image_external : require", oesFirstLine)
    }

    // =========================================================================
    // GATE D: Version V3.7.4 (VC 40), Local-Only Schema Key & EOF Hygiene
    // =========================================================================

    @Test
    fun gateD_versionAlignment_localOnlySchemaKey_andEofIntegrity() {
        val gradleSrc = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("""versionCode\s*=\s*(\d+)""").find(gradleSrc)
        val vcVal = vcMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("app/build.gradle.kts versionCode must be >= 40 (got $vcVal)", vcVal >= 40)
        val vnMatch = Regex("versionName\\s*=\\s*\"(\\d+)\\.(\\d+)\\.(\\d+)\"").find(gradleSrc)
        assertTrue("app/build.gradle.kts must declare semantic versionName", vnMatch != null)
        val vMajor = vnMatch!!.groupValues[1].toInt()
        val vMinor = vnMatch.groupValues[2].toInt()
        val vPatch = vnMatch.groupValues[3].toInt()
        val semVerAtLeast374 = (vMajor > 3) || (vMajor == 3 && vMinor > 7) || (vMajor == 3 && vMinor == 7 && vPatch >= 4)
        assertTrue("app/build.gradle.kts versionName must be >= 3.7.4 (got $vMajor.$vMinor.$vPatch)", semVerAtLeast374)

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        assertTrue(
            "MainActivity must set APP_VERSION_DISPLAY = \"V$vMajor.$vMinor.$vPatch (VC $vcVal)\"",
            mainActSrc.contains("APP_VERSION_DISPLAY = \"V$vMajor.$vMinor.$vPatch (VC $vcVal)\"")
        )
        assertTrue(
            "MainActivity must clear orphaned AMOLED dim carry-over on theme apply",
            mainActSrc.contains("clearNonAmoledBrightnessDimCarryOver(")
        )

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "WallpaperPrefs must set DEFAULT_PATCH_VERSION = \"Bundled V$vMajor.$vMinor.$vPatch\"",
            prefsSrc.contains("DEFAULT_PATCH_VERSION = \"Bundled V$vMajor.$vMinor.$vPatch\"")
        )
        assertTrue("WallpaperPrefs must migrate Bundled V3.7.3", prefsSrc.contains("\"Bundled V3.7.3\""))
        assertTrue(
            "WallpaperPrefs must define KEY_V374_BRIGHTNESS_PARITY_MIGRATED",
            prefsSrc.contains("KEY_V374_BRIGHTNESS_PARITY_MIGRATED")
        )

        // Guardrail #2: KEY_V374_BRIGHTNESS_PARITY_MIGRATED strictly registered in LOCAL_ONLY_EXCLUDED_KEYS
        assertTrue(
            "FirestoreVaultSchema.LOCAL_ONLY_EXCLUDED_KEYS must exclude KEY_V374_BRIGHTNESS_PARITY_MIGRATED",
            Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_V374_BRIGHTNESS_PARITY_MIGRATED)
        )

        val touchedFiles = listOf(
            "build.gradle.kts",
            "src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt",
            "src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt",
            "src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt",
            "src/main/java/com/nira/livewallpaper/FirestoreVaultSchema.kt",
            "src/main/java/com/nira/livewallpaper/MainActivity.kt",
            "src/test/java/com/nira/livewallpaper/FieldHotfixV373Test.kt",
            "src/test/java/com/nira/livewallpaper/HomeBrightnessParityV374Test.kt"
        )
        val bannedTodo = "TO" + "DO"
        val bannedFixme = "FIX" + "ME"
        for (rel in touchedFiles) {
            val f = resolveAppFile(rel)
            val txt = f.readText(Charsets.UTF_8)
            val lastNonBlank = txt.lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
            val expectedEof = if (rel == "build.gradle.kts") {
                "// EOF_VERIFIED: app/build.gradle.kts"
            } else {
                "// EOF_VERIFIED: ${f.name}"
            }
            assertEquals("EOF_VERIFIED footer required on $rel", expectedEof, lastNonBlank)
            assertFalse("Unfinished marker found in $rel", txt.contains(bannedTodo) || txt.contains(bannedFixme))
        }
    }
}
// EOF_VERIFIED: HomeBrightnessParityV374Test.kt
