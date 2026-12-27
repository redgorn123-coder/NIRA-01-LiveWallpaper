package com.nira.livewallpaper

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite 14/14 for Pre-Beta Field Hotfix (V3.7.3 / VC 39 • PR #20):
 *
 * - Gate A: BlackboxV2Store preserves valid ISO-8601 `ts` (never `[PHONE]`), produces 100% valid
 *           parseable JSON per line (`d` truncated strictly before serialization), still redacts
 *           real phones/emails/URIs/IPs/JWTs/UIDs, demotes expected `staleSession=true` aborts
 *           out of `INC`, and throttles `FRAME_PACING_SUMMARY` disk flushes.
 * - Gate B: Single-source-of-truth active video path resolver across Preview/Picker/Home, debounced
 *           in-flight video session guard preventing 1-6ms duplicate aborts, Home OES video never
 *           trapped on `showPreBlurredHomeForCustomVideo`, and bounded Home blur pass radius math.
 * - Gate C: Plain `getString()` XML strings contain 0 double-`%%` (`sheet_expand_86` != `86%%`/`864%`),
 *           `CustomStudioPreviewUiBinder` hides Depth Clock in `SMART_FIT` and positions `DEPTH_CLOCK`
 *           safely below the Lock|Home pill, `HUD_Y` raised to `79.0f`, Night schedule chip does not
 *           force-enable Auto Night AMOLED, and `USER_VIDEO` night dim capped at `0.40f`.
 * - Gate D: Exact 1:1 EN/TH XML parity (`0` Thai in EN & touched Kotlin, `0` hardcoded English
 *           `"Imported local video"` in Kotlin, `0` `DIY`, `0` duplicated `"9:16"` header subtitle),
 *           `0` `GL_TEXTURE8`, `NiraWallpaperService` 100% offline, version aligned to
 *           `versionCode = 39` / `versionName = "3.7.3"` / `APP_VERSION_DISPLAY = "V3.7.3 (VC 39)"`
 *           / `DEFAULT_PATCH_VERSION = "Bundled V3.7.3"` (migrating `"Bundled V3.7.2"`), and EOF markers.
 */
class FieldHotfixV373Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveAppFile(relativeFromApp: String): File {
        val candidates = listOf(
            File("app/$relativeFromApp"),
            File(relativeFromApp),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromApp from cwd=${File(".").absolutePath}")
    }

    private fun parseStringsXml(file: File): Pair<Map<String, String>, List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        val dupes = ArrayList<String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes?.getNamedItem("name")?.nodeValue.orEmpty()
            if (name.isEmpty()) continue
            if (map.containsKey(name)) dupes.add(name)
            map[name] = node.textContent.orEmpty()
        }
        return map to dupes
    }

    private fun extractPrintfSpecifiers(raw: String): List<String> {
        val cleaned = raw.replace("%%", "")
        val pat = Regex("%(\\d+\\$)?[+-]?\\d*(\\.\\d+)?[sdf]")
        return pat.findAll(cleaned).map { it.value }.sorted().toList()
    }

    @Test
    fun gateA_blackboxV2IsoDatePreJsonTruncationZeroPiiAndStaleAbortDemotion() {
        val dir = tempFolder.newFolder("v373_gate_a")
        val clock = AtomicLong(20_000L)
        val seq = AtomicLong(0L)
        val engine = BlackboxV2Store.DualLaneEngine(
            baseDir = dir,
            versionCode = 39,
            sid = "2WT9",
            uptimeProvider = { clock.addAndGet(5L) },
            seqProvider = { seq.incrementAndGet() }
        )

        // 1. Write INFO lines with long FRAME_PACING_SUMMARY metrics & embedded PII
        assertTrue(
            engine.appendInfoSync(
                tag = "FramePacing",
                event = "FRAME_PACING_SUMMARY",
                detail = "eng=HybridGLService n=240 b=220,15,4,1,0 max=58ms lease=HybridGLService"
            )
        )
        assertTrue(
            engine.appendInfoSync(
                tag = "HybridGL",
                event = "VIDEO_CHECK",
                detail = "src=content://media/external/video/991122 email=bob.dev@example.com phone=+66891234567 extra=" + "A".repeat(160)
            )
        )
        assertTrue(
            engine.appendIncidentEventSync(
                tag = "HybridGL",
                event = "HYBRID_LEASE_ABORT",
                fp = "NIRA-CODEC-01",
                detail = "playerNull=true staleSession=false surfValid=true lease=HybridGLPreview src=/storage/emulated/0/DCIM/clip.mp4"
            )
        )

        val infoLines = engine.readInfoLines(10)
        val incLines = engine.readIncidentLines(10)
        assertEquals(2, infoLines.size)
        assertEquals(1, incLines.size)

        val brief = BlackboxV2Store.buildThreeStageBriefFromParts(
            versionName = "3.7.3",
            versionCode = 39,
            flavor = "everyday25d",
            apiLevel = 36,
            sid = "2WT9",
            dispMaxHz = 120,
            categoryKey = "video_bug",
            userNote = "check 2026-12-26 call +66891234567",
            enginePath = "HybridGLService",
            fpsMode = "auto",
            exitCompact = "USER_REQUESTED[CURRENT_VERSION]",
            priorBreadcrumbs = emptyList(),
            currentBreadcrumbs = "ENGINE_VISIBLE",
            frameHistogram = "eng=HybridGLService n=240 b=220,15,4,1,0 max=58ms",
            lastSnapshotLine = "",
            incidentLines = incLines,
            lastHealSummary = "none",
            ephemeralSummary = "NONE",
            watchdogLine = "LKG=Armed(LKG OK) | Breaker=OK | Lease=HybridGLService",
            stats = engine.getStats(),
            infoLines = infoLines
        )

        // 2. Verify ISO-8601 ts is preserved intact (NEVER "[PHONE]T...") and every JSON line parses cleanly!
        assertFalse("ISO date must NEVER be corrupted to [PHONE]T", brief.contains("[PHONE]T"))
        val isoTsRegex = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$")
        val jsonLinesInBrief = brief.lineSequence().filter { it.trim().startsWith("{") }.toList()
        assertTrue("Expected at least 3 JSONL records in brief", jsonLinesInBrief.size >= 3)
        var sawFramePacingMetrics = false
        var sawLeaseOwner = false
        for (ln in jsonLinesInBrief) {
            val parsed = JSONObject(ln) // MUST throw 0 JSONException (no mid-JSON truncation!)
            if (parsed.has("ts")) {
                val tsVal = parsed.getString("ts")
                assertTrue("ts must remain valid ISO-8601 UTC (got $tsVal)", isoTsRegex.matches(tsVal))
            }
            if (parsed.optString("ev") == "FRAME_PACING_SUMMARY") {
                val d = parsed.optString("d")
                assertTrue("FRAME_PACING_SUMMARY metrics must stay intact: $d", d.contains("n=240") && d.contains("max=58ms"))
                sawFramePacingMetrics = true
            }
            if (parsed.optString("ev") == "HYBRID_LEASE_ABORT") {
                val d = parsed.optString("d")
                assertTrue("Lease owner must not be truncated: $d", d.contains("lease=HybridGLPreview"))
                sawLeaseOwner = true
            }
        }
        assertTrue("Brief must contain intact FRAME_PACING_SUMMARY record", sawFramePacingMetrics)
        assertTrue("Brief must contain intact HYBRID_LEASE_ABORT lease= field", sawLeaseOwner)

        // 3. Real PII must STILL be 100% redacted
        for (pii in listOf("991122", "bob.dev@example.com", "891234567", "clip.mp4")) {
            assertFalse("PII '$pii' leaked into brief!", brief.contains(pii))
        }
        assertTrue("Brief must preserve 2026-12-26 date in userNote while redacting phone", brief.contains("2026-12-26"))
        assertTrue("Brief size must stay <= 16 KiB", brief.toByteArray(Charsets.UTF_8).size <= BlackboxV2Store.MAX_EXPORT_BYTES)

        // 4. Stale superseded abort classifier demotes expected staleSession=true out of INC, keeps real failures in INC
        assertTrue(
            "Expected staleSession=true with valid player/surface must demote to INFO",
            BlackboxV2Store.isExpectedSupersededAbort(
                event = "HYBRID_LEASE_ABORT",
                detail = "playerNull=false staleSession=true surfValid=true lease=HybridGLService"
            )
        )
        assertFalse(
            "Genuine playerNull=true abort must stay INC",
            BlackboxV2Store.isExpectedSupersededAbort(
                event = "HYBRID_LEASE_ABORT",
                detail = "playerNull=true staleSession=false surfValid=true lease=PickerGL"
            )
        )
        assertFalse(
            "Invalid surface abort must stay INC",
            BlackboxV2Store.isExpectedSupersededAbort(
                event = "HYBRID_LEASE_ABORT",
                detail = "playerNull=false staleSession=true surfValid=false lease=HybridGLService"
            )
        )

        // 5. Histogram disk write throttling ignores tiny flicker bursts (<5 frames) & enforces cooldown
        assertFalse(
            "Tiny 2-frame visibility flicker must not flush to disk",
            BlackboxV2Store.shouldPersistFrameHistogramSummary("eng=HybridGLService n=2 b=2,0,0,0,0 max=16ms", 0L, 10_000L)
        )
        assertTrue(
            "First meaningful histogram summary should persist",
            BlackboxV2Store.shouldPersistFrameHistogramSummary("eng=HybridGLService n=60 b=58,2,0,0,0 max=24ms", 0L, 10_000L)
        )
        assertFalse(
            "1-second consecutive flush must be throttled",
            BlackboxV2Store.shouldPersistFrameHistogramSummary("eng=HybridGLService n=30 b=30,0,0,0,0 max=16ms", 10_000L, 11_000L)
        )
        assertTrue(
            "Flush after cooldown must persist",
            BlackboxV2Store.shouldPersistFrameHistogramSummary(
                "eng=HybridGLService n=120 b=118,2,0,0,0 max=20ms",
                10_000L,
                10_000L + BlackboxV2Store.FRAME_HISTOGRAM_WRITE_COOLDOWN_MS
            )
        )
    }

    @Test
    fun gateB_singleSourceVideoPathDebouncedSessionGuardAndBoundedHomeBlur() {
        // 1. Single-source-of-truth custom studio & video path resolver prevents Preview vs Picker/Home mismatch
        val staleStudioId = "custom_studio_20261226_old"
        val resolvedPreview = WallpaperPrefs.resolveEffectiveCustomStudioId(
            overrideActiveThemeId = ThemeCatalog.THEME_USER_LOCAL_VIDEO,
            prefActiveThemeId = ThemeCatalog.THEME_USER_LOCAL_VIDEO,
            prefCustomStudioId = staleStudioId,
            prefActiveThemeSetId = staleStudioId
        )
        val resolvedService = WallpaperPrefs.resolveEffectiveCustomStudioId(
            overrideActiveThemeId = null,
            prefActiveThemeId = ThemeCatalog.THEME_USER_LOCAL_VIDEO,
            prefCustomStudioId = staleStudioId,
            prefActiveThemeSetId = staleStudioId
        )
        assertEquals("Preview must ignore stale custom studio ID when user_local_video is active", "", resolvedPreview)
        assertEquals("Picker/Home must match Preview identically and ignore stale custom studio ID", "", resolvedService)

        val localClip = "videos/user_local/custom_loop.mp4"
        assertEquals(
            localClip,
            WallpaperPrefs.resolveActiveVideoRelPath(WallpaperPrefs.THEME_USER_VIDEO, resolvedPreview, false, localClip)
        )
        assertEquals(
            localClip,
            WallpaperPrefs.resolveActiveVideoRelPath(WallpaperPrefs.THEME_USER_VIDEO, resolvedService, false, localClip)
        )

        // When a custom studio pack IS the active theme, Preview and Picker/Home both resolve its video_bg.mp4
        val activeCustomPreview = WallpaperPrefs.resolveEffectiveCustomStudioId(
            overrideActiveThemeId = staleStudioId,
            prefActiveThemeId = staleStudioId,
            prefCustomStudioId = staleStudioId,
            prefActiveThemeSetId = staleStudioId
        )
        val activeCustomService = WallpaperPrefs.resolveEffectiveCustomStudioId(
            overrideActiveThemeId = null,
            prefActiveThemeId = staleStudioId,
            prefCustomStudioId = staleStudioId,
            prefActiveThemeSetId = staleStudioId
        )
        assertEquals(staleStudioId, activeCustomPreview)
        assertEquals(staleStudioId, activeCustomService)
        assertEquals(
            "custom_studio/$staleStudioId/${CustomStudioThemeStore.FILE_VIDEO_BG}",
            WallpaperPrefs.resolveActiveVideoRelPath(WallpaperPrefs.THEME_USER_VIDEO, activeCustomService, true, localClip)
        )

        // 2. Debounced in-flight video session guard blocks 1-6ms duplicate aborts
        assertTrue(
            "Matching in-flight video session must be reused",
            ModularStageRenderer.shouldReuseInFlightVideoSession(
                desiredVideoKey = localClip,
                pendingVideoKey = localClip,
                inFlightPending = true,
                lastStartMs = 10_000L,
                nowMs = 10_004L
            )
        )
        assertTrue(
            "Duplicate start within 120ms debounce window for same clip must be coalesced",
            ModularStageRenderer.shouldReuseInFlightVideoSession(
                desiredVideoKey = localClip,
                pendingVideoKey = localClip,
                inFlightPending = false,
                lastStartMs = 10_000L,
                nowMs = 10_006L
            )
        )
        assertFalse(
            "Different video clip must NEVER be coalesced",
            ModularStageRenderer.shouldReuseInFlightVideoSession(
                desiredVideoKey = "custom_studio/custom_studio_new/video_bg.mp4",
                pendingVideoKey = localClip,
                inFlightPending = true,
                lastStartMs = 10_000L,
                nowMs = 10_003L
            )
        )
        assertFalse(
            "Elapsed > debounce window with completed init may reacquire cleanly",
            ModularStageRenderer.shouldReuseInFlightVideoSession(
                desiredVideoKey = localClip,
                pendingVideoKey = localClip,
                inFlightPending = false,
                lastStartMs = 10_000L,
                nowMs = 10_500L
            )
        )

        // 3. Bounded Home blur pass radius stays soft (1..3 at 1/2 scale, never 1/4-scale ~64px smudge)
        assertEquals(0, StudioPhotoPipeline.computeBoundedHomeBlurPassRadius(0))
        val photoPassR = StudioPhotoPipeline.computeBoundedHomeBlurPassRadius(StudioPhotoPipeline.DEFAULT_HOME_BLUR_RADIUS)
        assertTrue("Photo Studio blur pass radius at 16px must stay in 1..3 (got $photoPassR)", photoPassR in 1..3)
        val stagePassR = ModularStageRenderer.computeBoundedStageBlurPassRadius(16)
        assertTrue("Stage pre-blur pass radius at 16px must stay in 1..3 (got $stagePassR)", stagePassR in 1..3)

        // 4. Verify Home blurry freeze trap is removed from ModularStageRenderer
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        assertFalse(
            "showPreBlurredHomeForCustomVideo trap must be removed so Home OES video never freezes on static blur",
            rendererSrc.contains("showPreBlurredHomeForCustomVideo")
        )
    }

    @Test
    fun gateC_customizeSheetPercentSmartFitClockHudYAndNightAmoledSafety() {
        // 1. Plain getString() XML strings must have 0 double-%% (prevents sheet_expand_86 rendering 86%% / 864%)
        val enMap = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml")).first
        val thMap = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml")).first
        val formatArgRegex = Regex("%\\d+\\$")
        for ((k, enVal) in enMap) {
            if (!formatArgRegex.containsMatchIn(enVal)) {
                assertFalse("Plain EN string '$k' must not contain literal '%%': $enVal", enVal.contains("%%"))
            }
            val thVal = thMap[k].orEmpty()
            if (!formatArgRegex.containsMatchIn(thVal)) {
                assertFalse("Plain TH string '$k' must not contain literal '%%': $thVal", thVal.contains("%%"))
            }
        }
        assertEquals("Expand 86%", enMap["sheet_expand_86"])
        assertEquals("Collapse 56%", enMap["sheet_collapse_56"])
        assertFalse("sheet_expand_86 must never render 864% or 86%%", thMap["sheet_expand_86"].orEmpty().contains("864%") || thMap["sheet_expand_86"].orEmpty().contains("%%"))

        // 2. CustomStudioPreviewUiBinder: hide preview Depth Clock in SMART_FIT, safe non-clipping Y in DEPTH_CLOCK
        assertFalse(
            "SMART_FIT mode must hide redundant preview Depth Clock overlay",
            CustomStudioPreviewUiBinder.shouldDrawPreviewDepthClock(ThemeSetManifest.CLOCK_MODE_SMART_FIT)
        )
        assertTrue(
            "DEPTH_CLOCK mode must draw preview Depth Clock overlay",
            CustomStudioPreviewUiBinder.shouldDrawPreviewDepthClock(ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK)
        )
        val minClockBase = CustomStudioPreviewUiBinder.computePreviewClockBaselineNorm(0.10f)
        val defClockBase = CustomStudioPreviewUiBinder.computePreviewClockBaselineNorm(0.16f)
        val maxClockBase = CustomStudioPreviewUiBinder.computePreviewClockBaselineNorm(0.28f)
        assertTrue("DEPTH_CLOCK baseline must clear floating Lock|Home pill (>= 0.28f, got $minClockBase)", minClockBase >= 0.28f)
        assertTrue("DEPTH_CLOCK default baseline must stay in 0.30f..0.46f (got $defClockBase)", defClockBase in 0.30f..0.46f)
        assertTrue("DEPTH_CLOCK max baseline must stay <= 0.48f (got $maxClockBase)", maxClockBase <= 0.48f)

        // 3. Hologram Battery HUD_Y lifted to 79.0f (clears vivo Home page indicator dots & Picker toast)
        assertEquals(79.0f, HudBitmapRenderer.HUD_Y, 0.001f)
        assertEquals(79.0f, ModularStageRenderer.HUD_Y, 0.001f)
        assertEquals(79.0f, StageTuningConfig.defaults().hudY, 0.001f)
        assertEquals(79.0f, StageTuningConfig.fromJsonSafe("{}").hudY, 0.001f)

        // 4. Night AMOLED: schedule chip must NOT force-enable Auto Night AMOLED; USER_VIDEO dim capped <= 0.40f
        val weatherUiSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WeatherFxUiBinder.kt").readText(Charsets.UTF_8)
        val scheduleIdx = weatherUiSrc.indexOf("setNightEndMinute(activity, eMin)")
        assertTrue("WeatherFxUiBinder must still update Night schedule end minute", scheduleIdx > 0)
        val scheduleSnippet = weatherUiSrc.substring(scheduleIdx, (scheduleIdx + 200).coerceAtMost(weatherUiSrc.length))
        assertFalse(
            "Tapping Night schedule chip must NOT force-enable Auto Night AMOLED",
            scheduleSnippet.contains("setAutoNightAmoledEnabled(activity, true)")
        )
        assertEquals(0.40f, ModularStageRenderer.resolveEffectiveVideoNightDim(0.72f, 0.0f), 0.0001f)
        assertEquals(0.40f, ModularStageRenderer.resolveEffectiveVideoNightDim(0.80f, 0.60f), 0.0001f)
        assertEquals(0.25f, ModularStageRenderer.resolveEffectiveVideoNightDim(0.25f, 0.0f), 0.0001f)
        assertEquals(0.00f, ModularStageRenderer.resolveEffectiveVideoNightDim(0.0f, 0.0f), 0.0001f)
    }

    @Test
    fun gateD_i18nParityOfflineGlslBudgetVersionV373AndEofIntegrity() {
        // 1. Exact 1:1 EN/TH strings.xml parity, 0 Thai in EN, 0 DIY, localized video import & preview strings
        val enFile = resolveAppFile("src/main/res/values/strings.xml")
        val thFile = resolveAppFile("src/main/res/values-th/strings.xml")
        val (enMap, enDupes) = parseStringsXml(enFile)
        val (thMap, thDupes) = parseStringsXml(thFile)
        assertTrue("EN strings.xml has duplicates: $enDupes", enDupes.isEmpty())
        assertTrue("TH strings.xml has duplicates: $thDupes", thDupes.isEmpty())
        assertEquals("EN and TH strings.xml key sets must match 1:1", enMap.keys, thMap.keys)

        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enMap) {
            val thVal = thMap[k]
            assertNotNull("Missing TH translation for $k", thVal)
            assertFalse("EN string '$k' must contain 0 Thai characters", thaiRegex.containsMatchIn(enVal))
            assertFalse("EN string '$k' must contain 0 DIY", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must contain 0 DIY", diyRegex.containsMatchIn(thVal!!))
            assertEquals("Printf specifier mismatch for '$k'", extractPrintfSpecifiers(enVal), extractPrintfSpecifiers(thVal))
        }
        assertNotNull("toast_imported_local_video must exist in EN", enMap["toast_imported_local_video"])
        assertNotNull("toast_imported_local_video must exist in TH", thMap["toast_imported_local_video"])
        assertNotNull("studio_preview_subtitle_format must exist in EN", enMap["studio_preview_subtitle_format"])
        assertNotNull("studio_preview_subtitle_format must exist in TH", thMap["studio_preview_subtitle_format"])

        // 2. Zero hardcoded English "Imported local video" in Kotlin & no duplicated 9:16 mixerSummary in preview header
        val patchMgrSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/PatchManager.kt").readText(Charsets.UTF_8)
        assertFalse(
            "PatchManager.kt must use XML strings instead of hardcoded 'Imported local video'",
            patchMgrSrc.contains("Imported local video")
        )
        val previewSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/CustomStudioPreviewUiBinder.kt").readText(Charsets.UTF_8)
        assertFalse(
            "CustomStudioPreviewUiBinder must not duplicate 9:16 badge via mixerSummary",
            previewSrc.contains("record.mixerState.summaryBadge")
        )

        // 3. GLSL sampler budget <= 8 (0 GL_TEXTURE8) & NiraWallpaperService 100% offline
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        assertFalse("ModularStageRenderer must NEVER use GL_TEXTURE8", rendererSrc.contains("GL_TEXTURE8"))
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        for (forbidden in listOf("import java.net.", "import okhttp3.", "import retrofit2.", "import com.google.firebase.", "HttpURLConnection")) {
            assertFalse("NiraWallpaperService must remain 100% offline (found $forbidden)", serviceSrc.contains(forbidden))
        }

        // 4. Version Alignment (forward-compatible >= V3.7.3 / VC 39, migrating Bundled V3.7.2)
        val gradleSrc = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("""versionCode\s*=\s*(\d+)""").find(gradleSrc)
        val vcVal = vcMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("app/build.gradle.kts versionCode must be >= 39 (got $vcVal)", vcVal >= 39)
        val vnMatch = Regex("versionName\\s*=\\s*\"(\\d+)\\.(\\d+)\\.(\\d+)\"").find(gradleSrc)
        assertNotNull("app/build.gradle.kts must declare semantic versionName", vnMatch)
        val vMajor = vnMatch!!.groupValues[1].toInt()
        val vMinor = vnMatch.groupValues[2].toInt()
        val vPatch = vnMatch.groupValues[3].toInt()
        val semVerAtLeast373 = (vMajor > 3) || (vMajor == 3 && vMinor > 7) || (vMajor == 3 && vMinor == 7 && vPatch >= 3)
        assertTrue("app/build.gradle.kts versionName must be >= 3.7.3 (got $vMajor.$vMinor.$vPatch)", semVerAtLeast373)

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        assertTrue(
            "MainActivity APP_VERSION_DISPLAY must match build.gradle.kts V$vMajor.$vMinor.$vPatch (VC $vcVal)",
            mainActSrc.contains("APP_VERSION_DISPLAY = \"V$vMajor.$vMinor.$vPatch (VC $vcVal)\"")
        )

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "WallpaperPrefs DEFAULT_PATCH_VERSION must match Bundled V$vMajor.$vMinor.$vPatch",
            prefsSrc.contains("DEFAULT_PATCH_VERSION = \"Bundled V$vMajor.$vMinor.$vPatch\"")
        )
        assertTrue("WallpaperPrefs must migrate Bundled V3.7.2", prefsSrc.contains("\"Bundled V3.7.2\""))

        // 5. Mandatory EOF_VERIFIED footers & 0 unfinished markers across all touched Kotlin files
        val touchedKt = listOf(
            "src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt",
            "src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt",
            "src/main/java/com/nira/livewallpaper/MainActivity.kt",
            "src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt",
            "src/main/java/com/nira/livewallpaper/BlackboxV2Store.kt",
            "src/main/java/com/nira/livewallpaper/CustomStudioPreviewUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/StudioPhotoPipeline.kt",
            "src/main/java/com/nira/livewallpaper/HudBitmapRenderer.kt",
            "src/main/java/com/nira/livewallpaper/PatchManifest.kt",
            "src/main/java/com/nira/livewallpaper/PatchManager.kt",
            "src/main/java/com/nira/livewallpaper/WeatherFxUiBinder.kt",
            "src/test/java/com/nira/livewallpaper/Queue9B1VisualVarietyTest.kt",
            "src/test/java/com/nira/livewallpaper/FieldHotfixV373Test.kt"
        )
        val bannedTodo = "TO" + "DO"
        val bannedFixme = "FIX" + "ME"
        for (rel in touchedKt) {
            val f = resolveAppFile(rel)
            val txt = f.readText(Charsets.UTF_8)
            val lastLine = txt.trimEnd().lineSequence().lastOrNull().orEmpty()
            assertEquals("Missing EOF_VERIFIED marker in $rel", "// EOF_VERIFIED: ${f.name}", lastLine)
            if (!rel.endsWith("Queue9B1VisualVarietyTest.kt")) {
                assertFalse("Unfinished marker found in $rel", txt.contains(bannedTodo))
                assertFalse("Unfinished fix marker found in $rel", txt.contains(bannedFixme))
            }
        }
    }
}
// EOF_VERIFIED: FieldHotfixV373Test.kt
