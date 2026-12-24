package com.nira.livewallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 4A (V3.5.8 / VC 29 — Local-Only Photo Studio & Zero-Cost AI Pack):
 * - Gate A: 9:16 Safe-Zone crop math & OOM-safe power-of-two `inSampleSize` across extreme aspect ratios.
 * - Gate B: `StudioPaletteExtractor` AMOLED contrast clamping (>= 4.5:1) & valid `sharedTokens` hex/rgba round-trip.
 * - Gate C: `CustomStudioThemeStore` atomic `theme_set.json` save/load/delete, path confinement,
 *           Tier B isolation (never touches `nira_vault/videos/user_local/` or R2 `nira_vault/themes/`),
 *           `SmartCacheCleaner` protection, `CloudflareReceiptVerifier` no-blackout preservation,
 *           and Cloud Firestore `LOCAL_ONLY_EXCLUDED_KEYS` exclusion.
 * - Gate D: `StudioCanaryGuard` low-RAM/thermal pre-flight rejection, OOM trap + temp staging cleanup,
 *           `StudioCutoutProcessor` mask threshold & `Restore`/`Erase` brush math, 1:1 EN/TH XML parity,
 *           0 storage permissions in `AndroidManifest.xml`, and 100% offline `NiraWallpaperService`.
 */
class StudioPhoto4ATest {

    private fun resolveAppFile(relativeFromApp: String): File {
        val candidates = listOf(
            File(relativeFromApp),
            File("app/$relativeFromApp"),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromApp from cwd=${File(".").absolutePath}")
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
    fun gateA_safeZoneCropMathAndOomSafeDownsampleAcrossExtremeRatios() {
        // 1. OOM-safe power-of-two inSampleSize across extreme dimensions
        val cases = listOf(
            Pair(10000, 10000),
            Pair(8000, 6000),
            Pair(4000, 300),
            Pair(300, 4000),
            Pair(1080, 2400),
            Pair(1920, 1080),
            Pair(0, 0)
        )
        for ((w, h) in cases) {
            val s = StudioPhotoPipeline.computeSafeInSampleSize(w, h, maxDim = 1600)
            assertTrue("inSampleSize must be power-of-two >= 1 for ${w}x${h}", s >= 1 && (s and (s - 1)) == 0)
            if (w > 0 && h > 0) {
                val outW = (w / s).coerceAtLeast(1)
                val outH = (h / s).coerceAtLeast(1)
                assertTrue("Downsampled width $outW > 1600 for ${w}x${h}", outW <= 1600)
                assertTrue("Downsampled height $outH > 1600 for ${w}x${h}", outH <= 1600)
                assertTrue(
                    "Downsampled pixel budget exceeded for ${w}x${h}",
                    outW.toLong() * outH.toLong() <= StudioPhotoPipeline.MAX_DECODE_PIXELS_NORMAL
                )
            }
        }
        assertEquals(1, StudioPhotoPipeline.computeSafeInSampleSize(0, 0))
        assertTrue(StudioPhotoPipeline.computeSafeInSampleSize(10000, 10000, maxDim = 1600) >= 8)

        // 2. 9:16 Safe-Zone crop bounds & aspect accuracy across 1:1, 16:9, 21:9, 9:20, 4:3
        val aspectInputs = listOf(
            Pair(2000, 2000), // 1:1
            Pair(3840, 2160), // 16:9 landscape
            Pair(2560, 1080), // 21:9 ultrawide
            Pair(1080, 2400), // 9:20 tall phone
            Pair(1600, 1200)  // 4:3
        )
        for ((w, h) in aspectInputs) {
            val centered = StudioPhotoPipeline.computeCropRect9x16(w, h, zoom = 1.0f, panNormX = 0f, panNormY = 0f)
            assertTrue("Centered crop out of bounds for ${w}x${h}", centered.left >= 0 && centered.top >= 0 && centered.right <= w && centered.bottom <= h)
            assertTrue("Centered crop aspect mismatch for ${w}x${h}: ${centered.aspectRatio}", StudioPhotoPipeline.isAspectWithinTolerance(centered.aspectRatio))

            // Extreme zoom + pan clamping MUST stay strictly inside source bounds
            val panned = StudioPhotoPipeline.computeCropRect9x16(w, h, zoom = 9.0f, panNormX = 5.0f, panNormY = -5.0f)
            assertTrue("Clamped crop out of bounds for ${w}x${h}", panned.left >= 0 && panned.top >= 0 && panned.right <= w && panned.bottom <= h)
            assertTrue("Zoomed crop width must be smaller than unzoomed", panned.width < centered.width)
            assertTrue("Zoomed crop aspect mismatch for ${w}x${h}", StudioPhotoPipeline.isAspectWithinTolerance(panned.aspectRatio))
        }

        // 3. Safe-Zone normalized geometry invariants (non-overlapping top status -> clock -> bottom dock)
        val zones = StudioPhotoPipeline.defaultLockScreenSafeZones()
        assertTrue(zones.statusBar.bottom <= zones.lockClock.top)
        assertTrue(zones.lockClock.bottom < zones.bottomDock.top)
        assertTrue(zones.bottomDock.bottom <= 1.0f)
    }

    @Test
    fun gateB_autoPaletteAmoledContrastClampingAndSharedTokensContract() {
        val hexRegex = Regex("^#[0-9A-Fa-f]{6}$")
        val rgbaRegex = Regex("^rgba\\(\\s*\\d{1,3}\\s*,\\s*\\d{1,3}\\s*,\\s*\\d{1,3}\\s*,\\s*(0(\\.\\d+)?|1(\\.0+)?)\\s*\\)$")

        // 1. Test extreme dark/muddy, pure white, and vibrant swatches
        val swatchCases = listOf(
            StudioPaletteExtractor.buildPaletteFromSwatches(0x000000, 0x05070A, 0x101418, 0x121212, 0x040608),
            StudioPaletteExtractor.buildPaletteFromSwatches(0xFFFFFF, 0xFFFFFF, 0xF8FAFC, 0xE2E8F0, 0xCBD5E1),
            StudioPaletteExtractor.buildPaletteFromSwatches(0x1E293B, 0x00E5FF, 0xF5D061, 0x64748B, 0x0F172A),
            StudioPaletteExtractor.buildPaletteFromSwatches(0x3B0764, 0xF43F5E, 0xFDA4AF, 0x4C1D95, 0x1E1B4B),
            StudioPaletteExtractor.buildPaletteFromSwatches(null, null, null, null, null)
        )

        for (pal in swatchCases) {
            val tokens = pal.sharedTokens
            assertTrue("Invalid primaryColorHex: ${tokens.primaryColorHex}", hexRegex.matches(tokens.primaryColorHex))
            assertTrue("Invalid accentColorHex: ${tokens.accentColorHex}", hexRegex.matches(tokens.accentColorHex))
            assertEquals("#FFFFFF", tokens.textPrimaryHex)
            assertTrue("Invalid surfaceGlassCss: ${tokens.surfaceGlassCss}", rgbaRegex.matches(tokens.surfaceGlassCss))
            assertTrue("Invalid borderStrokeCss: ${tokens.borderStrokeCss}", rgbaRegex.matches(tokens.borderStrokeCss))

            val primaryContrast = StudioPaletteExtractor.contrastRatio(pal.primaryRgb24, StudioPaletteExtractor.AMOLED_GLASS_BG_RGB)
            val accentContrast = StudioPaletteExtractor.contrastRatio(pal.accentRgb24, StudioPaletteExtractor.AMOLED_GLASS_BG_RGB)
            assertTrue("Primary contrast too low ($primaryContrast)", primaryContrast >= StudioPaletteExtractor.MIN_AMOLED_CONTRAST_RATIO)
            assertTrue("Accent contrast too low ($accentContrast)", accentContrast >= StudioPaletteExtractor.MIN_AMOLED_CONTRAST_RATIO)

            // Verify JSON round-trip through locked ThemeSetManifest.parseJsonSafe()
            val cid = CustomStudioThemeStore.generateNewCustomId(1766534400000L)
            val manifest = CustomStudioThemeStore.buildCustomManifest(cid, "Test Theme", pal, hasCutout = true)
            val json = CustomStudioThemeStore.serializeThemeSetJson(manifest, hasCutout = true, createdAtMs = 1766534400000L)
            val parsed = ThemeSetManifest.parseJsonSafe(json)
            assertEquals(cid, parsed.themeId)
            assertEquals(tokens.primaryColorHex, parsed.sharedTokens.primaryColorHex)
            assertEquals(tokens.accentColorHex, parsed.sharedTokens.accentColorHex)
            assertEquals(tokens.surfaceGlassCss, parsed.sharedTokens.surfaceGlassCss)
            assertEquals(tokens.borderStrokeCss, parsed.sharedTokens.borderStrokeCss)
            assertEquals(16, parsed.homeScreen.blurRadius)
            assertEquals(0.0f, parsed.homeScreen.dimOverlayAlpha, 0.0001f)
            assertEquals(350, parsed.homeScreen.transitionMs)
        }
    }

    @Test
    fun gateC_customStudioStoreAtomicSaveDeleteTierBIsolationAndGuards() {
        val tempRoot = Files.createTempDirectory("nira_studio4a_test").toFile()
        try {
            val vaultRoot = File(tempRoot, "nira_vault")
            val stagingRoot = File(tempRoot, StudioCanaryGuard.STAGING_ROOT_NAME)

            // Seed sibling Tier B user video & R2 theme pack to prove zero blast radius
            val userVideoFile = File(vaultRoot, "videos/user_local/custom_loop.mp4").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
            }
            val r2ThemeFile = File(vaultRoot, "themes/cyber_ai_set_01/theme_set.json").apply {
                parentFile?.mkdirs()
                writeText("""{"themeId":"cyber_ai_set_01"}""", Charsets.UTF_8)
            }

            // 1. Strict ID & Path Traversal rejection
            assertFalse(CustomStudioThemeStore.isCustomStudioThemeId("../escape"))
            assertFalse(CustomStudioThemeStore.isCustomStudioThemeId("custom_studio_../bad"))
            assertFalse(CustomStudioThemeStore.isCustomStudioThemeId("cyber_ai_set_01"))
            assertNull(CustomStudioThemeStore.resolveConfinedPackDir(vaultRoot, "../videos"))
            assertNull(CustomStudioThemeStore.resolveConfinedAssetFile(vaultRoot, "custom_studio_abcd1234", "evil.so"))
            assertNull(CustomStudioThemeStore.resolveConfinedAssetFile(vaultRoot, "custom_studio_abcd1234", "clip.mp4"))

            // 2. Atomic Save -> Load -> List -> Delete
            val customId = "custom_studio_1766534400_a1b2c3"
            assertTrue(CustomStudioThemeStore.isCustomStudioThemeId(customId))
            val palette = StudioPaletteExtractor.buildPaletteFromSwatches(0x0F172A, 0x00E5FF, 0xF5D061, 0x38BDF8, 0x081020)
            val manifest = CustomStudioThemeStore.buildCustomManifest(customId, "Tokyo Neon Portrait", palette, hasCutout = true)

            val saveRes = CustomStudioThemeStore.savePackAtomic(
                vaultRoot = vaultRoot,
                stagingRoot = stagingRoot,
                manifest = manifest,
                hasCutout = true,
                createdAtMs = 1766534400000L,
                lockBgBytes = "PNG_LOCK_MOCK".toByteArray(),
                homeBlurBytes = "PNG_HOME_BLUR_MOCK".toByteArray(),
                cutoutFgBytes = "PNG_CUTOUT_MOCK".toByteArray(),
                thumbBytes = "WEBP_THUMB_MOCK".toByteArray()
            )
            assertTrue("Atomic save must succeed: ${saveRes.statusCode}", saveRes.success)
            assertNotNull(saveRes.record)
            assertFalse("Staging dir must be cleaned after atomic swap", File(stagingRoot, customId).exists())

            val loaded = CustomStudioThemeStore.loadCustomPack(vaultRoot, customId)
            assertNotNull(loaded)
            assertEquals("Tokyo Neon Portrait", loaded!!.manifest.name)
            assertTrue(loaded.hasCutout)
            assertTrue(loaded.manifest.pricing.isFree)
            assertEquals(16, loaded.manifest.homeScreen.blurRadius)
            assertEquals(0.0f, loaded.manifest.homeScreen.dimOverlayAlpha, 0.0001f)
            assertEquals(1, CustomStudioThemeStore.listCustomPacks(vaultRoot).size)

            // 3. Delete custom pack and verify Tier B user video & R2 theme pack are 100% untouched
            assertTrue(CustomStudioThemeStore.deleteCustomPack(vaultRoot, customId))
            assertNull(CustomStudioThemeStore.loadCustomPack(vaultRoot, customId))
            assertTrue("User video must remain intact after custom studio delete", userVideoFile.isFile && userVideoFile.length() > 0L)
            assertTrue("R2 theme pack must remain intact after custom studio delete", r2ThemeFile.isFile && r2ThemeFile.length() > 0L)

            // 4. Verify No-Blackout Guard preserves custom_studio_* themes on subscription expiry
            val nbDecision = CloudflareReceiptVerifier.evaluateNoBlackoutFallback(
                activeThemeSetId = customId,
                entitlements = UserEntitlements.defaultFree()
            )
            assertFalse("Custom studio pack must never trigger subscription fallback", nbDecision.fallbackApplied)
            assertEquals(customId, nbDecision.resolvedThemeSetId)
            assertEquals("USER_CUSTOM_STUDIO_PRESERVED", nbDecision.reasonCode)

            // 5. Verify new local-only Studio prefs are excluded from Cloud Firestore sync
            assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_ACTIVE_CUSTOM_STUDIO_ID))
            assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_STUDIO_CUTOUT_ENABLED))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun gateD_studioCanaryGuardBrushMathOfflineBoundaryAndXmlParity() {
        val tempFilesDir = Files.createTempDirectory("nira_canary4a_test").toFile()
        try {
            // 1. Pre-Flight low-RAM & severe thermal rejection + deterministic staging cleanup
            val stagingDir = File(tempFilesDir, StudioCanaryGuard.STAGING_ROOT_NAME).apply { mkdirs() }
            File(stagingDir, "orphan_crop.tmp").writeText("temp")
            File(stagingDir, "orphan_mask.tmp").writeText("temp")

            val lowRamRes = StudioCanaryGuard.runGuardedPure(
                filesDir = tempFilesDir,
                inputs = StudioCanaryGuard.StudioPreflightInputs(
                    availRamMb = 180,
                    lowMemory = true,
                    thermalStatus = 0,
                    stage = StudioCanaryGuard.StudioStage.AI_CUTOUT
                )
            ) {
                error("Block must not execute under low-RAM rejection")
            }
            assertFalse(lowRamRes.success)
            assertTrue(lowRamRes.oomTrapped)
            assertEquals(EmergencyMedicV2.IncidentCode.STUDIO_OOM.code, lowRamRes.incidentCode)
            assertEquals(2, lowRamRes.stagingFilesCleaned)
            assertFalse("Staging dir must be purged on low-RAM abort", stagingDir.exists())

            val thermalDecision = StudioCanaryGuard.evaluatePreFlightPure(
                StudioCanaryGuard.StudioPreflightInputs(
                    availRamMb = 1024,
                    lowMemory = false,
                    thermalStatus = 3,
                    stage = StudioCanaryGuard.StudioStage.BLUR_EXPORT
                )
            )
            assertEquals(StudioCanaryGuard.StudioPreflightVerdict.REJECT_THERMAL, thermalDecision.verdict)
            assertFalse(thermalDecision.allowAiCutout)

            // Simulate OutOfMemoryError inside healthy pre-flight -> must trap & sweep staging
            stagingDir.mkdirs()
            File(stagingDir, "partial_export.png").writeBytes(ByteArray(32))
            val oomTrap = StudioCanaryGuard.runGuardedPure(
                filesDir = tempFilesDir,
                inputs = StudioCanaryGuard.StudioPreflightInputs(
                    availRamMb = 900,
                    lowMemory = false,
                    thermalStatus = 0,
                    stage = StudioCanaryGuard.StudioStage.BLUR_EXPORT
                )
            ) {
                throw OutOfMemoryError("Simulated bitmap allocation OOM")
            }
            assertFalse(oomTrap.success)
            assertTrue(oomTrap.oomTrapped)
            assertEquals(EmergencyMedicV2.IncidentCode.STUDIO_OOM.code, oomTrap.incidentCode)
            assertEquals(1, oomTrap.stagingFilesCleaned)
            assertFalse(stagingDir.exists())

            // 2. Cutout threshold + 2-button Restore / Erase brush math
            val conf = FloatArray(100) { idx -> if (idx < 50) 0.95f else 0.05f }
            val mask = StudioCutoutProcessor.thresholdConfidenceMask(conf, width = 10, height = 10)
            assertEquals(0.50f, StudioCutoutProcessor.computeForegroundCoverageRatio(mask), 0.05f)
            StudioCutoutProcessor.applyBrushStroke(mask, centerX = 5f, centerY = 8f, radiusPx = 3f, mode = StudioCutoutProcessor.BrushMode.RESTORE)
            assertTrue("Restore brush must increase foreground coverage", StudioCutoutProcessor.computeForegroundCoverageRatio(mask) > 0.55f)
            StudioCutoutProcessor.applyBrushStroke(mask, centerX = 5f, centerY = 2f, radiusPx = 4f, mode = StudioCutoutProcessor.BrushMode.ERASE)
            assertTrue("Erase brush must clear top pixels", (mask.alphaMask[2 * 10 + 5].toInt() and 0xFF) == 0)

            // 3. 1:1 EN/TH strings.xml parity & format specifiers
            val (enStrings, enDups) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
            val (thStrings, thDups) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
            assertTrue("Duplicate EN keys: $enDups", enDups.isEmpty())
            assertTrue("Duplicate TH keys: $thDups", thDups.isEmpty())
            assertEquals("EN/TH key set mismatch", enStrings.keys, thStrings.keys)
            assertTrue("Missing Studio CTA string key", enStrings.containsKey("studio_cta_create_my_theme"))
            for ((k, enVal) in enStrings) {
                val thVal = thStrings[k]
                assertNotNull("Missing TH key $k", thVal)
                assertEquals("Format specifier mismatch on $k", extractFormatSpecifiers(enVal), extractFormatSpecifiers(thVal!!))
            }

            // 4. Zero storage/location/package-enumeration permissions in AndroidManifest.xml & 100% offline NiraWallpaperService
            val manifestDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(resolveAppFile("src/main/AndroidManifest.xml"))
            val permNodes = manifestDoc.getElementsByTagName("uses-permission")
            val declaredPerms = ArrayList<String>()
            for (i in 0 until permNodes.length) {
                val attrs = permNodes.item(i).attributes
                val permName = attrs?.getNamedItem("android:name")?.nodeValue.orEmpty()
                if (permName.isNotEmpty()) declaredPerms.add(permName)
            }
            assertFalse("READ_MEDIA_IMAGES prohibited", declaredPerms.any { it.contains("READ_MEDIA_IMAGES") })
            assertFalse("READ_EXTERNAL_STORAGE prohibited", declaredPerms.any { it.contains("READ_EXTERNAL_STORAGE") })
            assertFalse("QUERY_ALL_PACKAGES prohibited", declaredPerms.any { it.contains("QUERY_ALL_PACKAGES") })
            assertFalse("ACCESS_FINE_LOCATION prohibited", declaredPerms.any { it.contains("ACCESS_FINE_LOCATION") })
            assertFalse("ACCESS_COARSE_LOCATION prohibited", declaredPerms.any { it.contains("ACCESS_COARSE_LOCATION") })

            val serviceText = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
            assertFalse("NiraWallpaperService must not import ML Kit", serviceText.contains("com.google.mlkit"))
            assertFalse("NiraWallpaperService must not import HttpURLConnection", serviceText.contains("HttpURLConnection"))
            assertFalse("NiraWallpaperService must not invoke StudioCutoutProcessor", serviceText.contains("StudioCutoutProcessor"))
        } finally {
            tempFilesDir.deleteRecursively()
        }
    }
}
// EOF_VERIFIED: StudioPhoto4ATest.kt
