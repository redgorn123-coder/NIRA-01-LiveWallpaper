package com.nira.livewallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 4B (V3.5.9 / VC 30 — Video Studio Media3, 6-Layer Mixer & Procedural GLSL):
 * - Gate A: Video Studio trim clamping (5-15s), speed clamping (0.5x-1.25x), 9:16 crop/downscale (<=1080p, 30fps),
 *           audio-stripped invariant, loop modes (STANDARD / CROSSFADE / PING_PONG), and Media3 Gradle alignment (0 FFmpeg).
 * - Gate B: 6-Layer Mixer invariants (max 1 video layer at Layer 1), JSON round-trip in `nira_vault/custom_studio/<customId>/`,
 *           path confinement (`video_bg.mp4` + `poster.webp` allowed; `clip.mp4` / traversal rejected),
 *           Tier B isolation, `SmartCacheCleaner` & `USER_CUSTOM_STUDIO_PRESERVED` protection, and Firestore exclusion.
 * - Gate C: Procedural GLSL preset/seed determinism across 5 presets + 6 filters, AMOLED luma cap & contrast >= 4.5:1,
 *           0 extra samplers in `STUDIO_PROCEDURAL_BG_FRAG`, Line-1 `#extension` in `STAGE_VIDEO_OES_FRAG`,
 *           and global `<= 8` texture units (`0` `GL_TEXTURE8`).
 * - Gate D: `StudioCanaryGuard` (`NIRA-STUDIO-CODEC` / `NIRA-STUDIO-OOM`) pre-flight abort + staging cleanup,
 *           100% offline `NiraWallpaperService` & `ModularStageRenderer`, 0 storage/location/package perms,
 *           0 bundled `.mp4` assets, 1:1 EN/TH `strings.xml` parity, and `0` `DIY` in strings.
 */
class StudioVideoMixer4BTest {

    private fun resolveAppFile(relativeFromApp: String): File {
        val candidates = listOf(
            File("app/$relativeFromApp"),
            File(relativeFromApp),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromApp from cwd=${File(".").absolutePath}")
    }

    private fun resolveAppDir(relativeFromApp: String): File {
        val candidates = listOf(
            File("app/$relativeFromApp"),
            File(relativeFromApp),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate dir $relativeFromApp from cwd=${File(".").absolutePath}")
    }

    private fun parseStringsXml(file: File): Pair<Map<String, String>, List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        val duplicates = ArrayList<String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val nameAttr = node.attributes?.getNamedItem("name")?.nodeValue?.trim().orEmpty()
            val textVal = node.textContent ?: ""
            if (nameAttr.isNotEmpty()) {
                if (map.containsKey(nameAttr)) duplicates.add(nameAttr)
                map[nameAttr] = textVal
            }
        }
        return map to duplicates
    }

    private fun extractFormatSpecifiers(raw: String): List<String> {
        val cleaned = raw.replace("%%", "")
        val regex = Regex("%(\\d+\\$)?[+-]?\\d*(\\.\\d+)?[sdf]")
        return regex.findAll(cleaned).map { it.value }.sorted().toList()
    }

    @Test
    fun gateA_videoStudioTransformClampingSpeedCropFpsMuteAndLoopModes() {
        // 1. Trim window clamping (5-15s on >=5s clips; safe clamp on shorter clips; never inverted)
        val longSpec = StudioVideoTransformer.buildClampedSpec(
            sourceDurationMs = 90_000L,
            requestedStartMs = -5_000L,
            requestedEndMs = 80_000L,
            requestedSpeed = 3.0f,
            requestedLoopMode = "crossfade",
            srcWidth = 3840,
            srcHeight = 2160,
            requestedFps = 60,
            constrainedRam = false
        )
        assertEquals(0L, longSpec.trimStartMs)
        assertEquals(15_000L, longSpec.trimmedDurationMs)
        assertEquals(1.25f, longSpec.playbackSpeed, 0.0001f)
        assertEquals(StudioLayerMixerSpec.LOOP_CROSSFADE, longSpec.loopMode)
        assertTrue("Audio MUST always be stripped", longSpec.removeAudio)
        assertTrue("Width must be <= 1080", longSpec.targetWidth <= 1080)
        assertTrue("Height must be <= 1920", longSpec.targetHeight <= 1920)
        assertEquals(30, longSpec.targetFps)
        assertTrue("Export must be 9:16 aspect", StudioPhotoPipeline.isAspectWithinTolerance(longSpec.targetWidth.toFloat() / longSpec.targetHeight.toFloat()))
        assertEquals(1080, longSpec.targetWidth)
        assertEquals(1920, longSpec.targetHeight)
        assertEquals(0, longSpec.targetWidth % 8)
        assertEquals(0, longSpec.targetHeight % 16)

        val tooShortWindow = StudioVideoTransformer.buildClampedSpec(
            sourceDurationMs = 30_000L,
            requestedStartMs = 10_000L,
            requestedEndMs = 11_000L,
            requestedSpeed = 0.10f,
            requestedLoopMode = "PING_PONG",
            srcWidth = 1920,
            srcHeight = 1080,
            requestedFps = 120,
            constrainedRam = true
        )
        assertEquals(5_000L, tooShortWindow.trimmedDurationMs)
        assertEquals(0.50f, tooShortWindow.playbackSpeed, 0.0001f)
        assertEquals(StudioLayerMixerSpec.LOOP_PING_PONG, tooShortWindow.loopMode)
        assertEquals(720, tooShortWindow.targetWidth)
        assertEquals(1280, tooShortWindow.targetHeight)
        assertEquals(30, tooShortWindow.targetFps)
        assertTrue(tooShortWindow.removeAudio)

        val shortSourceClip = StudioVideoTransformer.buildClampedSpec(
            sourceDurationMs = 3_200L,
            requestedStartMs = 2_000L,
            requestedEndMs = 10_000L,
            requestedSpeed = Float.NaN,
            requestedLoopMode = "UNKNOWN_MODE"
        )
        assertEquals(0L, shortSourceClip.trimStartMs)
        assertEquals(3_200L, shortSourceClip.trimEndMs)
        assertEquals(1.0f, shortSourceClip.playbackSpeed, 0.0001f)
        assertEquals(StudioLayerMixerSpec.LOOP_STANDARD, shortSourceClip.loopMode)
        assertTrue(shortSourceClip.removeAudio)

        // 2. Gradle Media3 alignment & zero FFmpeg check (forward-compatible versionCode >= 30)
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        val vcVal = vcMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        assertTrue("versionCode must be >= 30 (found $vcVal)", vcVal >= 30)
        assertTrue("versionName must be declared", Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle))
        assertTrue("media3-exoplayer must use media3Version", appGradle.contains("androidx.media3:media3-exoplayer:\$media3Version"))
        assertTrue("media3-transformer must match media3Version", appGradle.contains("androidx.media3:media3-transformer:\$media3Version"))
        assertTrue("media3-effect must match media3Version", appGradle.contains("androidx.media3:media3-effect:\$media3Version"))
        val nonCommentGradle = appGradle.lines()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
            .lowercase()
        assertFalse("FFmpeg is strictly prohibited", nonCommentGradle.contains("ffmpeg"))
    }

    @Test
    fun gateB_sixLayerMixerInvariantsAtomicPersistenceTierBIsolationAndGuards() {
        val tempRoot = Files.createTempDirectory("nira_studio4b_mixer_test").toFile()
        try {
            val vaultRoot = File(tempRoot, "nira_vault")
            val stagingRoot = File(tempRoot, StudioCanaryGuard.STAGING_ROOT_NAME)

            // Seed sibling Tier B user video & R2 theme pack
            val userVideoFile = File(vaultRoot, "videos/user_local/custom_loop.mp4").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
            }
            val r2ThemeFile = File(vaultRoot, "themes/cyber_ai_set_01/theme_set.json").apply {
                parentFile?.mkdirs()
                writeText("""{"themeId":"cyber_ai_set_01"}""", Charsets.UTF_8)
            }

            // 1. Strict max-1-video-layer invariant & non-video videoConfig stripping
            val nonVideoWithStaleVideoCfg = StudioLayerMixerSpec.MixerState(
                backgroundType = StudioLayerMixerSpec.BG_PROCEDURAL_GLSL,
                videoConfig = StudioLayerMixerSpec.VideoLayerConfig(),
                auraPedestalEnabled = true,
                auraPedestalIntensity = 9.0f,
                subjectMode = StudioLayerMixerSpec.SUBJECT_CHARACTER_25D,
                weatherFxEnabled = true,
                hudEnergyBarEnabled = true
            ).sanitized()
            assertEquals(0, nonVideoWithStaleVideoCfg.videoLayerCount())
            assertNull("Non-video Layer 1 must strip videoConfig", nonVideoWithStaleVideoCfg.videoConfig)
            assertEquals(1.50f, nonVideoWithStaleVideoCfg.auraPedestalIntensity, 0.0001f)
            assertTrue(StudioLayerMixerSpec.validateLayer1OnlyVideoInvariant(nonVideoWithStaleVideoCfg))

            val videoSpec = StudioVideoTransformer.buildClampedSpec(
                sourceDurationMs = 20_000L,
                requestedStartMs = 2_000L,
                requestedEndMs = 12_000L,
                requestedSpeed = 0.75f,
                requestedLoopMode = StudioLayerMixerSpec.LOOP_CROSSFADE
            )
            val videoMixer = StudioLayerMixerSpec.defaultForVideoPack(videoSpec.toVideoLayerConfig()).copy(
                depthClockEnabled = true,
                depthClockMode = ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK,
                auraPedestalEnabled = true,
                auraPedestalIntensity = 1.15f,
                subjectMode = StudioLayerMixerSpec.SUBJECT_CHARACTER_25D,
                weatherFxEnabled = true,
                hudEnergyBarEnabled = false
            ).sanitized()
            assertEquals(1, videoMixer.videoLayerCount())
            assertTrue(StudioLayerMixerSpec.validateLayer1OnlyVideoInvariant(videoMixer))

            // 2. Path confinement whitelist verification (`video_bg.mp4` + `poster.webp` allowed; `clip.mp4` & traversal rejected)
            val videoPackId = "custom_studio_1766539900_v4b001"
            assertNotNull(CustomStudioThemeStore.resolveConfinedAssetFile(vaultRoot, videoPackId, CustomStudioThemeStore.FILE_VIDEO_BG))
            assertNotNull(CustomStudioThemeStore.resolveConfinedAssetFile(vaultRoot, videoPackId, CustomStudioThemeStore.FILE_POSTER_WEBP))
            assertNull(CustomStudioThemeStore.resolveConfinedAssetFile(vaultRoot, videoPackId, "clip.mp4"))
            assertNull(CustomStudioThemeStore.resolveConfinedAssetFile(vaultRoot, videoPackId, "../escape.mp4"))
            assertNull(CustomStudioThemeStore.resolveConfinedAssetFile(vaultRoot, videoPackId, "native.so"))

            // 3. Atomic save & JSON round-trip for Video 6-Layer Pack
            val palette = StudioPaletteExtractor.buildPaletteFromSwatches(0x0A1628, 0x00E5FF, 0xF5D061, 0x38BDF8, 0x050912)
            val videoManifest = CustomStudioThemeStore.buildCustomManifest(
                customId = videoPackId,
                displayName = "Rainy Night Drive",
                palette = palette,
                hasCutout = false,
                mixerState = videoMixer
            )
            val videoSave = CustomStudioThemeStore.saveMixedPackAtomic(
                vaultRoot = vaultRoot,
                stagingRoot = stagingRoot,
                manifest = videoManifest,
                mixerState = videoMixer,
                hasCutout = false,
                createdAtMs = 1766539900000L,
                lockBgBytes = "PNG_LOCK_MOCK".toByteArray(),
                homeBlurBytes = "PNG_HOME_BLUR_MOCK".toByteArray(),
                thumbBytes = "WEBP_THUMB_MOCK".toByteArray(),
                posterWebpBytes = "WEBP_POSTER_MOCK".toByteArray(),
                videoBytes = byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70)
            )
            assertTrue("Video pack atomic save must succeed: ${videoSave.statusCode}", videoSave.success)
            assertFalse("Staging dir must be swept after swap", File(stagingRoot, videoPackId).exists())

            val loadedVideo = CustomStudioThemeStore.loadCustomPack(vaultRoot, videoPackId)
            assertNotNull(loadedVideo)
            assertTrue(loadedVideo!!.hasVideoBackground)
            assertEquals(1, loadedVideo.mixerState.videoLayerCount())
            assertEquals(StudioLayerMixerSpec.LOOP_CROSSFADE, loadedVideo.mixerState.videoConfig?.loopMode)
            assertEquals(0.75f, loadedVideo.mixerState.videoConfig?.playbackSpeed ?: 0f, 0.001f)
            assertEquals(true, loadedVideo.mixerState.videoConfig?.audioRemoved)
            assertEquals(1.15f, loadedVideo.mixerState.auraPedestalIntensity, 0.001f)
            assertEquals(StudioLayerMixerSpec.SUBJECT_CHARACTER_25D, loadedVideo.mixerState.subjectMode)
            assertTrue(loadedVideo.mixerState.weatherFxEnabled)
            assertFalse(loadedVideo.mixerState.hudEnergyBarEnabled)
            assertEquals(16, loadedVideo.manifest.homeScreen.blurRadius)
            assertEquals(0.0f, loadedVideo.manifest.homeScreen.dimOverlayAlpha, 0.0001f)

            // 4. Atomic save & JSON round-trip for Procedural GLSL 6-Layer Pack
            val glslPackId = "custom_studio_1766539950_g4b002"
            val glslMixer = StudioLayerMixerSpec.defaultForProceduralPack(
                presetId = StudioProceduralGlslGenerator.PRESET_NEON_AURORA,
                seed = 987654321L,
                filterId = StudioProceduralGlslGenerator.FILTER_CYBER_CYAN
            )
            val glslPalette = StudioProceduralGlslGenerator.buildExtractedPalette(
                StudioProceduralGlslGenerator.computeSeedParams(
                    glslMixer.proceduralPresetId,
                    glslMixer.proceduralSeed,
                    glslMixer.proceduralFilterId
                )
            )
            val glslManifest = CustomStudioThemeStore.buildCustomManifest(
                customId = glslPackId,
                displayName = "Aurora Custom Grid",
                palette = glslPalette,
                hasCutout = false,
                mixerState = glslMixer
            )
            val glslSave = CustomStudioThemeStore.saveMixedPackAtomic(
                vaultRoot = vaultRoot,
                stagingRoot = stagingRoot,
                manifest = glslManifest,
                mixerState = glslMixer,
                hasCutout = false,
                createdAtMs = 1766539950000L,
                lockBgBytes = "PNG_GLSL_MOCK".toByteArray(),
                homeBlurBytes = "PNG_GLSL_BLUR_MOCK".toByteArray()
            )
            assertTrue("GLSL pack save must succeed: ${glslSave.statusCode}", glslSave.success)
            val loadedGlsl = CustomStudioThemeStore.loadCustomPack(vaultRoot, glslPackId)
            assertNotNull(loadedGlsl)
            assertTrue(loadedGlsl!!.hasProceduralBackground)
            assertEquals(0, loadedGlsl.mixerState.videoLayerCount())
            assertEquals(StudioProceduralGlslGenerator.PRESET_NEON_AURORA, loadedGlsl.mixerState.proceduralPresetId)
            assertEquals(987654321L, loadedGlsl.mixerState.proceduralSeed)
            assertEquals(StudioProceduralGlslGenerator.FILTER_CYBER_CYAN, loadedGlsl.mixerState.proceduralFilterId)

            // 5. No-Blackout Guard preserves custom packs on subscription expiry
            val nbVideo = CloudflareReceiptVerifier.evaluateNoBlackoutFallback(videoPackId, UserEntitlements.defaultFree())
            assertFalse(nbVideo.fallbackApplied)
            assertEquals("USER_CUSTOM_STUDIO_PRESERVED", nbVideo.reasonCode)

            // 6. Tier B deletion isolation & SmartCacheCleaner + Cloud Firestore exclusion
            assertTrue(CustomStudioThemeStore.deleteCustomPack(vaultRoot, videoPackId))
            assertTrue(CustomStudioThemeStore.deleteCustomPack(vaultRoot, glslPackId))
            assertTrue("Tier B user video must stay untouched", userVideoFile.isFile && userVideoFile.length() > 0L)
            assertTrue("Tier B R2 theme pack must stay untouched", r2ThemeFile.isFile && r2ThemeFile.length() > 0L)

            val cleanerSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/SmartCacheCleaner.kt").readText(Charsets.UTF_8)
            assertTrue("SmartCacheCleaner must protect custom_studio", cleanerSrc.contains("CustomStudioThemeStore.VAULT_SLOT_DIR"))

            val excluded = Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS
            assertTrue(excluded.contains(WallpaperPrefs.KEY_STUDIO_PROCEDURAL_PRESET))
            assertTrue(excluded.contains(WallpaperPrefs.KEY_STUDIO_PROCEDURAL_SEED))
            assertTrue(excluded.contains(WallpaperPrefs.KEY_STUDIO_VIDEO_LOOP_MODE))
            assertTrue(excluded.contains(WallpaperPrefs.KEY_STUDIO_VIDEO_SPEED))
            assertTrue(excluded.contains(WallpaperPrefs.KEY_STUDIO_MIXER_PEDESTAL_INTENSITY))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun gateC_proceduralGlslDeterminismAmoledSafetyAndGlobalSamplerCeiling() {
        // 1. Determinism & AMOLED burn-in luma safety across all 5 presets and 6 filters
        assertEquals(5, StudioProceduralGlslGenerator.PRESETS.size)
        assertEquals(6, StudioProceduralGlslGenerator.FILTERS.size)

        val seed1 = 123456789L
        val seed2 = StudioProceduralGlslGenerator.nextDeterministicSeed(seed1)
        assertNotEquals("nextDeterministicSeed must advance seed", seed1, seed2)

        for (preset in StudioProceduralGlslGenerator.PRESETS) {
            for (filter in StudioProceduralGlslGenerator.FILTERS) {
                val a = StudioProceduralGlslGenerator.computeSeedParams(preset.presetId, seed1, filter.filterId)
                val b = StudioProceduralGlslGenerator.computeSeedParams(preset.presetId, seed1, filter.filterId)
                val c = StudioProceduralGlslGenerator.computeSeedParams(preset.presetId, seed2, filter.filterId)
                assertEquals("Same preset/seed/filter must be deterministic", a, b)
                assertNotEquals("Different seeds must produce distinct params", a, c)
                assertTrue("Color A luma must stay AMOLED safe", StudioProceduralGlslGenerator.relativeLuma24(a.colorARgb24) <= 0.25f)
                assertTrue("Color B luma must stay AMOLED safe", StudioProceduralGlslGenerator.relativeLuma24(a.colorBRgb24) <= StudioProceduralGlslGenerator.MAX_AMOLED_CHANNEL_LUMA + 0.02f)
                assertTrue("Color C luma must stay AMOLED safe", StudioProceduralGlslGenerator.relativeLuma24(a.colorCRgb24) <= StudioProceduralGlslGenerator.MAX_AMOLED_CHANNEL_LUMA + 0.02f)

                val pal = StudioProceduralGlslGenerator.buildExtractedPalette(a)
                val primaryContrast = StudioPaletteExtractor.contrastRatio(pal.primaryRgb24, StudioPaletteExtractor.AMOLED_GLASS_BG_RGB)
                assertTrue("Derived palette contrast must be >= 4.5:1", primaryContrast >= StudioPaletteExtractor.MIN_AMOLED_CONTRAST_RATIO)
            }
        }

        // 2. Strict 0-sampler Procedural GLSL & <= 8 Global GLES 2.0 Texture Unit verification
        assertEquals(
            "STUDIO_PROCEDURAL_BG_FRAG MUST declare strictly 0 texture samplers",
            0,
            StudioProceduralGlslGenerator.auditShaderSamplerCount(GlShaderLib.STUDIO_PROCEDURAL_BG_FRAG)
        )
        assertFalse(
            "STUDIO_PROCEDURAL_BG_FRAG must not call texture2D",
            GlShaderLib.STUDIO_PROCEDURAL_BG_FRAG.contains("texture2D")
        )
        assertTrue(
            "STAGE_VIDEO_OES_FRAG MUST keep #extension GL_OES_EGL_image_external : require on Line 1",
            GlShaderLib.STAGE_VIDEO_OES_FRAG.startsWith("#extension GL_OES_EGL_image_external : require")
        )
        assertEquals(
            "STAGE_VIDEO_OES_FRAG must use exactly 1 external OES sampler",
            1,
            StudioProceduralGlslGenerator.auditShaderSamplerCount(GlShaderLib.STAGE_VIDEO_OES_FRAG)
        )
        assertTrue(
            "CHARACTER_FRAG must stay <= 7 samplers",
            StudioProceduralGlslGenerator.auditShaderSamplerCount(GlShaderLib.CHARACTER_FRAG) <= 7
        )

        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        assertFalse("GL_TEXTURE8 is strictly prohibited (max 8 units 0..7)", rendererSrc.contains("GL_TEXTURE8"))
        assertTrue("Video OES must stay isolated on Unit 7", rendererSrc.contains("private const val VIDEO_OES_TEX_UNIT_INDEX = 7"))
    }

    @Test
    fun gateD_canaryGuardOfflineServiceZeroPermsEnThParityAndZeroDiy() {
        val tempFilesDir = Files.createTempDirectory("nira_canary4b_test").toFile()
        try {
            // 1. StudioCanaryGuard VIDEO_TRANSFORM pre-flight aborts & exception traps + staging purge
            val stagingDir = File(tempFilesDir, StudioCanaryGuard.STAGING_ROOT_NAME).apply { mkdirs() }
            File(stagingDir, "tx_partial.mp4").writeBytes(ByteArray(16))

            val thermalAbort = StudioCanaryGuard.runGuardedPure(
                filesDir = tempFilesDir,
                inputs = StudioCanaryGuard.StudioPreflightInputs(
                    availRamMb = 1024,
                    lowMemory = false,
                    thermalStatus = 3,
                    stage = StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM
                )
            ) {
                error("Must not run video transform under severe thermal")
            }
            assertFalse(thermalAbort.success)
            assertEquals(EmergencyMedicV2.IncidentCode.STUDIO_CODEC.code, thermalAbort.incidentCode)
            assertEquals(1, thermalAbort.stagingFilesCleaned)
            assertFalse("Staging dir must be purged on thermal abort", stagingDir.exists())

            stagingDir.mkdirs()
            File(stagingDir, "tx_oom.mp4").writeBytes(ByteArray(16))
            val lowRamAbort = StudioCanaryGuard.runGuardedPure(
                filesDir = tempFilesDir,
                inputs = StudioCanaryGuard.StudioPreflightInputs(
                    availRamMb = 200,
                    lowMemory = true,
                    thermalStatus = 0,
                    stage = StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM
                )
            ) {
                error("Must not run video transform under low RAM")
            }
            assertFalse(lowRamAbort.success)
            assertTrue(lowRamAbort.oomTrapped)
            assertEquals(EmergencyMedicV2.IncidentCode.STUDIO_OOM.code, lowRamAbort.incidentCode)
            assertEquals(1, lowRamAbort.stagingFilesCleaned)
            assertFalse(stagingDir.exists())

            stagingDir.mkdirs()
            File(stagingDir, "tx_encoder_fail.mp4").writeBytes(ByteArray(16))
            val codecTrap = StudioCanaryGuard.runGuardedPure(
                filesDir = tempFilesDir,
                inputs = StudioCanaryGuard.StudioPreflightInputs(
                    availRamMb = 900,
                    lowMemory = false,
                    thermalStatus = 0,
                    stage = StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM
                )
            ) {
                throw IllegalStateException("Simulated MediaCodec encoder rejection")
            }
            assertFalse(codecTrap.success)
            assertFalse(codecTrap.oomTrapped)
            assertEquals(EmergencyMedicV2.IncidentCode.STUDIO_CODEC.code, codecTrap.incidentCode)
            assertEquals(1, codecTrap.stagingFilesCleaned)
            assertFalse(stagingDir.exists())

            // 2. 100% Offline Wallpaper Service & Renderer (0 Transformer / 0 Network imports)
            val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
            val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
            for (src in listOf(serviceSrc, rendererSrc)) {
                assertFalse("Service/Renderer must never import media3.transformer", src.contains("androidx.media3.transformer"))
                assertFalse("Service/Renderer must never import media3.effect", src.contains("androidx.media3.effect"))
                assertFalse("Service/Renderer must never invoke StudioVideoTransformer", src.contains("StudioVideoTransformer"))
                assertFalse("Service/Renderer must never use HttpURLConnection", src.contains("HttpURLConnection"))
            }

            // 3. Zero storage/location/package-enumeration permissions & 0 bundled .mp4 assets
            val manifestDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(resolveAppFile("src/main/AndroidManifest.xml"))
            val permNodes = manifestDoc.getElementsByTagName("uses-permission")
            val declaredPerms = ArrayList<String>()
            for (i in 0 until permNodes.length) {
                val permName = permNodes.item(i).attributes?.getNamedItem("android:name")?.nodeValue.orEmpty()
                if (permName.isNotEmpty()) declaredPerms.add(permName)
            }
            assertFalse(declaredPerms.any { it.contains("READ_MEDIA_VIDEO") })
            assertFalse(declaredPerms.any { it.contains("READ_MEDIA_IMAGES") })
            assertFalse(declaredPerms.any { it.contains("READ_EXTERNAL_STORAGE") })
            assertFalse(declaredPerms.any { it.contains("QUERY_ALL_PACKAGES") })
            assertFalse(declaredPerms.any { it.contains("ACCESS_FINE_LOCATION") })
            assertFalse(declaredPerms.any { it.contains("ACCESS_COARSE_LOCATION") })

            val assetsDir = resolveAppDir("src/main/assets")
            val bundledMp4s = assetsDir.walkTopDown().filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }.toList()
            assertTrue("Zero bundled .mp4 assets allowed under app/src/main/assets/", bundledMp4s.isEmpty())

            // 4. 1:1 EN/TH strings.xml parity & 0 occurrences of DIY
            val (enStrings, enDups) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
            val (thStrings, thDups) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
            assertTrue("Duplicate EN keys: $enDups", enDups.isEmpty())
            assertTrue("Duplicate TH keys: $thDups", thDups.isEmpty())
            assertEquals("EN/TH key set mismatch", enStrings.keys, thStrings.keys)
            assertTrue(enStrings.containsKey("studio_cta_video_studio"))
            assertTrue(enStrings.containsKey("studio_cta_mixer_glsl"))
            val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
            for ((k, enVal) in enStrings) {
                val thVal = thStrings[k]
                assertNotNull("Missing TH key $k", thVal)
                assertEquals("Format specifier mismatch on $k", extractFormatSpecifiers(enVal), extractFormatSpecifiers(thVal!!))
                assertFalse("EN string '$k' must use 'Custom', never 'DIY'", diyRegex.containsMatchIn(enVal))
                assertFalse("TH string '$k' must use 'Custom', never 'DIY'", diyRegex.containsMatchIn(thVal))
            }
        } finally {
            tempFilesDir.deleteRecursively()
        }
    }
}
// EOF_VERIFIED: StudioVideoMixer4BTest.kt
