package com.nira.livewallpaper

import com.nira.livewallpaper.security.AssetSecurityValidator
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite 16/16 for V3.7.5 Hardening Patch (VC 41 • PR #22):
 *
 * - Gate A (Group 1): Stale Banner VC/TTL/Ack Guard (30-min TTL + KEY_ACKED_INCIDENT_SEQ local-only),
 *                     NIRA-MEDIA-UNSUPPORTED fast poster fallback (skips Step 1 & never trips CircuitBreaker),
 *                     SAF video container pre-check, 3-Stage Brief VC filter (current VC + max 3 legacy),
 *                     atomic monotonic seq, 48-char exception class cap, and `" -> "` boundary breadcrumb truncation.
 * - Gate B (Group 2): NiraWallpaperService darkWallpaperActive tracking + dead code removal,
 *                     1:1 Preview/Home effHomeDim parity + outBuf.size >= 7 guard + progWeatherFx parity,
 *                     CompanionRigRenderer glBlendFuncSeparate, and NaN-safe NightDimStrength + Locale.US.
 * - Gate C (Group 3): Hardened Cloudflare feedback worker (2048B cap, kill switch, daily cap, fail-closed salt,
 *                     locked routes, nosniff, 5s webhook timeout), backup XML nira_vault exclusions,
 *                     AssetSecurityValidator example.com removal + strict production host lock + GLB v2 JSON chunk
 *                     check + 8 MB image bound + streaming Direct MP4 installer with fd.sync().
 * - Gate D (Group 4): ThemePreviewUiBinder localized clockMode display, Thai UI English-leak sweep with
 *                     exact 1:1 EN/TH XML + printf parity, V3.7.5 (VC 41) alignment, and EOF integrity.
 */
class HardeningPatchV375Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveAppFile(relativeFromApp: String): File {
        val candidates = listOf(
            File("app/$relativeFromApp"),
            File(relativeFromApp),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { f: File -> f.isFile }
            ?: error("Could not locate app/$relativeFromApp from cwd=${File(".").absolutePath}")
    }

    private fun resolveRepoFile(relativeFromRoot: String): File {
        val candidates = listOf(
            File(relativeFromRoot),
            File("../$relativeFromRoot")
        )
        return candidates.firstOrNull { f: File -> f.isFile }
            ?: error("Could not locate $relativeFromRoot from cwd=${File(".").absolutePath}")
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
        return pat.findAll(cleaned).map { m: MatchResult -> m.value }.sorted().toList()
    }

    private fun buildValidGlbV2(
        version: Int = 2,
        totalBytes: Int = 24,
        declaredLen: Int = totalBytes,
        chunkLen: Int = 4,
        chunkType: Int = 0x4E4F534A
    ): ByteArray {
        val out = ByteArray(totalBytes.coerceAtLeast(20))
        out[0] = 0x67; out[1] = 0x6C; out[2] = 0x54; out[3] = 0x46 // "glTF"
        out[4] = (version and 0xFF).toByte()
        out[5] = ((version ushr 8) and 0xFF).toByte()
        out[6] = ((version ushr 16) and 0xFF).toByte()
        out[7] = ((version ushr 24) and 0xFF).toByte()
        out[8] = (declaredLen and 0xFF).toByte()
        out[9] = ((declaredLen ushr 8) and 0xFF).toByte()
        out[10] = ((declaredLen ushr 16) and 0xFF).toByte()
        out[11] = ((declaredLen ushr 24) and 0xFF).toByte()
        out[12] = (chunkLen and 0xFF).toByte()
        out[13] = ((chunkLen ushr 8) and 0xFF).toByte()
        out[14] = ((chunkLen ushr 16) and 0xFF).toByte()
        out[15] = ((chunkLen ushr 24) and 0xFF).toByte()
        out[16] = (chunkType and 0xFF).toByte()
        out[17] = ((chunkType ushr 8) and 0xFF).toByte()
        out[18] = ((chunkType ushr 16) and 0xFF).toByte()
        out[19] = ((chunkType ushr 24) and 0xFF).toByte()
        if (out.size >= 24) {
            out[20] = 0x7B; out[21] = 0x7D; out[22] = 0x20; out[23] = 0x20
        }
        return out
    }

    private fun buildValidMp4Bytes(totalSize: Int = 2048): ByteArray {
        val out = ByteArray(totalSize.coerceAtLeast(32))
        out[3] = 24
        out[4] = 0x66; out[5] = 0x74; out[6] = 0x79; out[7] = 0x70 // "ftyp"
        out[8] = 0x6D; out[9] = 0x70; out[10] = 0x34; out[11] = 0x32 // "mp42"
        out[16] = 0x69; out[17] = 0x73; out[18] = 0x6F; out[19] = 0x6D // "isom"
        return out
    }

    // =========================================================================
    // GATE A: Group 1 — Dual-Blackbox V2 & Emergency Medic Hardening
    // =========================================================================

    @Test
    fun gateA_staleBannerGuard_mediaUnsupported_vcFilter_atomicSeq_ex48_andCleanBreadcrumbs() {
        // 1. Stale Banner Guard: VC mismatch, acked seq, and 30-min TTL
        assertEquals(1_800_000L, EmergencyMedicV2.BANNER_TTL_MS)
        assertTrue(
            "Fresh unacked current-VC banner must show",
            EmergencyMedicV2.shouldAutoShowRescueBannerPure(
                bannerPending = true,
                incidentSeq = 12L,
                incidentUpMs = 100_000L,
                incidentVc = 41,
                ackedIncidentSeq = 10L,
                currentVersionCode = 41,
                nowUpMs = 200_000L,
                lastBannerShownUpMs = -1L,
                circuitTripped = false
            )
        )
        assertFalse(
            "Banner from older VC must never auto-show",
            EmergencyMedicV2.shouldAutoShowRescueBannerPure(
                bannerPending = true,
                incidentSeq = 12L,
                incidentUpMs = 100_000L,
                incidentVc = 40,
                ackedIncidentSeq = 0L,
                currentVersionCode = 41,
                nowUpMs = 110_000L,
                lastBannerShownUpMs = -1L,
                circuitTripped = false
            )
        )
        assertFalse(
            "Already acknowledged incidentSeq must never auto-show",
            EmergencyMedicV2.shouldAutoShowRescueBannerPure(
                bannerPending = true,
                incidentSeq = 12L,
                incidentUpMs = 100_000L,
                incidentVc = 41,
                ackedIncidentSeq = 12L,
                currentVersionCode = 41,
                nowUpMs = 110_000L,
                lastBannerShownUpMs = -1L,
                circuitTripped = false
            )
        )
        assertFalse(
            "Banner older than 30 minutes with healthy breaker must be suppressed",
            EmergencyMedicV2.shouldAutoShowRescueBannerPure(
                bannerPending = true,
                incidentSeq = 15L,
                incidentUpMs = 10_000L,
                incidentVc = 41,
                ackedIncidentSeq = 0L,
                currentVersionCode = 41,
                nowUpMs = 10_000L + EmergencyMedicV2.BANNER_TTL_MS + 1_000L,
                lastBannerShownUpMs = -1L,
                circuitTripped = false
            )
        )
        assertTrue(
            "Banner older than 30 minutes may still show while CircuitBreaker is tripped",
            EmergencyMedicV2.shouldAutoShowRescueBannerPure(
                bannerPending = true,
                incidentSeq = 15L,
                incidentUpMs = 10_000L,
                incidentVc = 41,
                ackedIncidentSeq = 0L,
                currentVersionCode = 41,
                nowUpMs = 10_000L + EmergencyMedicV2.BANNER_TTL_MS + 1_000L,
                lastBannerShownUpMs = -1L,
                circuitTripped = true
            )
        )
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_ACKED_INCIDENT_SEQ))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_LAST_SEEN_APP_VC))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_SAFE_MODE_SEEN_EPOCH_MS))

        // 2. NIRA-MEDIA-UNSUPPORTED classification + skips Step 1 + never trips CircuitBreaker/SafeFloor
        val mediaFp = EmergencyMedicV2.classifyIncident(
            failStage = EmergencyMedicV2.FailStage.VIDEO_DECODE,
            errorCodeName = "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"
        )
        assertEquals(EmergencyMedicV2.IncidentCode.MEDIA_UNSUPPORTED, mediaFp)
        assertEquals("NIRA-MEDIA-UNSUPPORTED", mediaFp.code)

        val simClock = AtomicLong(50_000L)
        val coord = EmergencyMedicV2.LadderCoordinator(uptimeProvider = { simClock.addAndGet(100L) })
        var step1Calls = 0
        var breakerTrips = 0
        var safeFloorCalls = 0
        for (attempt in 1..5) {
            val snap = BlackboxV2Store.FrozenIncidentSnapshot(
                fp = mediaFp.code,
                vc = 41,
                sid = "V375",
                upMs = simClock.get(),
                seq = attempt.toLong(),
                fromMode = "user_video",
                toMode = "user_video",
                codecHolder = "NONE",
                eglErr = "0x3000",
                glErr = "0x0",
                activeSamplers = 1,
                thermal = "NONE",
                battPct = 80,
                availRamMb = 1024,
                exceptionClass = "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED",
                failStage = EmergencyMedicV2.FailStage.VIDEO_DECODE.wireCode
            )
            val outcome = coord.executeLadder(
                code = mediaFp,
                snapshot = snap,
                recordSnapshotBeforeHeal = { true },
                recordHealOutcome = { _, _, _, _, _ -> true },
                onStep1SoftHandoff = { step1Calls++; true },
                onStep2LayerShed = { true },
                onStep3LkgRollback = { true },
                onStep4SafeFloor = { safeFloorCalls++; true },
                onTripCircuitBreaker = { breakerTrips++ }
            )
            assertEquals(EmergencyMedicV2.RecoveryStep.STEP_2_LAYER_SHEDDING, outcome.step)
            assertFalse("MEDIA_UNSUPPORTED must skip Step 1 soft handoff", outcome.boundedRetryConsumed)
            assertFalse("MEDIA_UNSUPPORTED must NEVER trip CircuitBreaker", outcome.handedOffToCircuitBreaker)
            assertEquals(EmergencyMedicV2.SHED_VIDEO_OES, outcome.appliedShedMask)
            assertTrue(snap.toBoundedJsonLine().contains("NIRA-MEDIA-UNSUPPORTED"))
            assertTrue(snap.toBoundedJsonLine().contains("ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"))
            assertTrue(snap.toBoundedJsonLine().toByteArray(Charsets.UTF_8).size <= BlackboxV2Store.MAX_SNAPSHOT_BYTES)
        }
        assertEquals(0, step1Calls)
        assertEquals(0, breakerTrips)
        assertEquals(0, safeFloorCalls)

        // 3. SAF local video MediaExtractor/header pre-check rejects corrupt file, accepts valid MP4/WebM headers
        val badVideo = tempFolder.newFile("corrupt.mp4").apply { writeBytes("NOT_A_VIDEO".repeat(200).toByteArray()) }
        val goodVideo = tempFolder.newFile("valid.mp4").apply { writeBytes(buildValidMp4Bytes(2048)) }
        assertFalse(PatchManager.probeDecodableVideoTrackWithMediaExtractor(badVideo).decodable)
        assertTrue(PatchManager.probeDecodableVideoTrackWithMediaExtractor(goodVideo).decodable)

        // 4. 3-Stage Brief VC filter (current VC primary + max 3 legacy), 48-char ex cap, atomic monotonic seq, clean breadcrumbs
        val dir = tempFolder.newFolder("v375_bb_dir")
        val seqGen = AtomicLong(10L)
        val engine = BlackboxV2Store.DualLaneEngine(
            baseDir = dir,
            versionCode = 41,
            sid = "H375",
            uptimeProvider = { simClock.addAndGet(5L) },
            seqProvider = { seqGen.decrementAndGet().coerceAtLeast(1L) } // Intentionally non-monotonic provider
        )
        assertTrue(engine.appendInfoSync("Test", "EV_1", "a"))
        assertTrue(engine.appendInfoSync("Test", "EV_2", "b"))
        assertTrue(engine.appendInfoSync("Test", "EV_3", "c"))
        val infoLines = engine.readInfoLines(10)
        assertEquals(3, infoLines.size)
        val s0 = JSONObject(infoLines[0]).getLong("seq")
        val s1 = JSONObject(infoLines[1]).getLong("seq")
        val s2 = JSONObject(infoLines[2]).getLong("seq")
        assertTrue("DualLaneEngine must enforce strictly monotonic seq ($s0 < $s1 < $s2)", s0 < s1 && s1 < s2)

        val ex48 = "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED_1234567" // 48 chars
        assertEquals(48, ex48.length)
        val snap48 = BlackboxV2Store.FrozenIncidentSnapshot(
            fp = "NIRA-MEDIA-UNSUPPORTED",
            vc = 41,
            sid = "H375",
            upMs = 99_000L,
            seq = 100L,
            fromMode = "user_video",
            toMode = "25d_cyberlab",
            codecHolder = "NONE",
            eglErr = "0x3000",
            glErr = "0x0",
            activeSamplers = 2,
            thermal = "NONE",
            battPct = 75,
            availRamMb = 900,
            exceptionClass = ex48,
            failStage = "VIDEO_DECODE"
        )
        val parsed48 = JSONObject(snap48.toBoundedJsonLine())
        assertEquals(ex48, parsed48.getString("ex"))

        val legacyList = (1..5).map { idx: Int ->
            """{"t":"INC","vc":40,"sid":"OLD1","upMs":${idx * 100},"seq":$idx,"tag":"Legacy","ev":"OLD_ERR_$idx","d":"legacy"}"""
        }
        val currentList = listOf(
            """{"t":"INC","vc":41,"sid":"H375","upMs":5000,"seq":50,"tag":"Curr","ev":"CURR_ERR_1","d":"active"}"""
        )
        val longCrumbs = (1..12).map { i: Int -> "ACTION_STEP_NUMBER_${i.toString().padStart(2, '0')}@${i * 100}" }
        val brief = BlackboxV2Store.buildThreeStageBriefFromParts(
            versionName = "3.7.5",
            versionCode = 41,
            flavor = "everyday25d",
            apiLevel = 36,
            sid = "H375",
            dispMaxHz = 120,
            categoryKey = "codec_video_oes",
            userNote = "",
            enginePath = "HybridGLService",
            fpsMode = "auto",
            exitCompact = "USER_REQUESTED[CURRENT_VERSION]",
            priorBreadcrumbs = longCrumbs,
            currentBreadcrumbs = longCrumbs.joinToString(" -> "),
            frameHistogram = "none",
            lastSnapshotLine = snap48.toBoundedJsonLine(),
            incidentLines = legacyList + currentList,
            lastHealSummary = "SELF_HEAL_OK",
            ephemeralSummary = "VIDEO_OES",
            watchdogLine = "LKG=Armed(LKG OK) | Breaker=OK | Lease=NONE",
            stats = engine.getStats(),
            infoLines = infoLines,
            filterCurrentVersionCodeOnly = true
        )
        assertTrue(brief.contains("CURR_ERR_1"))
        assertTrue(brief.contains("LegacyInc(vc<41):"))
        assertFalse("Only latest 3 legacy lines allowed (OLD_ERR_1 must be dropped)", brief.contains("OLD_ERR_1"))
        assertFalse("Only latest 3 legacy lines allowed (OLD_ERR_2 must be dropped)", brief.contains("OLD_ERR_2"))
        assertTrue(brief.contains("OLD_ERR_3"))
        assertTrue(brief.contains("OLD_ERR_4"))
        assertTrue(brief.contains("OLD_ERR_5"))

        val truncatedChain = BlackboxV2Store.truncateBreadcrumbChainAtBoundary(longCrumbs.joinToString(" -> "), 90)
        assertTrue("Truncated breadcrumb chain must stay <= 90 chars", truncatedChain.length <= 90)
        for (tok in truncatedChain.split(" -> ")) {
            assertTrue("Breadcrumb token '$tok' must remain intact (no mid-word cut)", tok in longCrumbs)
        }

        val uiBinderSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/BlackboxV2UiBinder.kt").readText(Charsets.UTF_8)
        assertTrue(uiBinderSrc.contains("filterCurrentVersionCodeOnly = true"))
        assertTrue(uiBinderSrc.contains("R.string.bbv2_dialog_title"))
        assertFalse(uiBinderSrc.contains(".setTitle(\"🛠️ Dual-Blackbox V2 & Emergency Medic\")"))
    }

    // =========================================================================
    // GATE B: Group 2 — V3.7.4 Brightness Parity Edge Cases & Companion Blend
    // =========================================================================

    @Test
    fun gateB_brightnessParityEdgeCases_companionBlend_andServiceCleanup() {
        // 1. effHomeDim 1:1 parity between Home Preview and Home Service when theme has dimOverlayAlpha
        val previewWithHomeDim = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = true,
            isVideoSurface = false,
            pedestalFxEnabled = true,
            stageRingDim = 0.0f,
            amoledDimEnabled = false,
            isNightActive = false,
            nightDimFactor = 0.0f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.25f,
            readabilityScrimAlpha = 0.0f,
            colorGradeIndex = 0
        )
        val serviceWithHomeDim = ModularStageRenderer.resolveStageBrightnessParity(
            isPreviewMode = false,
            isVideoSurface = false,
            pedestalFxEnabled = true,
            stageRingDim = 0.0f,
            amoledDimEnabled = false,
            isNightActive = false,
            nightDimFactor = 0.0f,
            dualSceneLockActive = false,
            dualSceneExtraStageDim = 0.0f,
            dualSceneForceAmoled = false,
            homeDimOverlayAlpha = 0.25f,
            readabilityScrimAlpha = 0.0f,
            colorGradeIndex = 0
        )
        assertEquals(previewWithHomeDim, serviceWithHomeDim)
        assertEquals(0.25f, previewWithHomeDim.effectiveHomeDimAlpha, 0.0001f)

        // 2. outBuf.size >= 7 guard
        var threwForShortBuf = false
        try {
            ModularStageRenderer.resolveStageBrightnessParityInto(
                isPreviewMode = false,
                isVideoSurface = false,
                pedestalFxEnabled = false,
                stageRingDim = 0f,
                amoledDimEnabled = false,
                isNightActive = false,
                nightDimFactor = 0f,
                dualSceneLockActive = false,
                dualSceneExtraStageDim = 0f,
                dualSceneForceAmoled = false,
                homeDimOverlayAlpha = 0f,
                readabilityScrimAlpha = 0f,
                colorGradeIndex = 0,
                outBuf = FloatArray(6)
            )
        } catch (_: IllegalArgumentException) {
            threwForShortBuf = true
        }
        assertTrue("resolveStageBrightnessParityInto must guard outBuf.size >= 7", threwForShortBuf)

        // 3. progWeatherFx uses resolveStageBrightnessParityInto & CompanionRigRenderer uses glBlendFuncSeparate
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        val weatherFnIdx = rendererSrc.indexOf("private fun drawLayer35WeatherFx()")
        assertTrue(weatherFnIdx > 0)
        val weatherFnSnippet = rendererSrc.substring(weatherFnIdx, (weatherFnIdx + 1600).coerceAtMost(rendererSrc.length))
        assertTrue("progWeatherFx must resolve brightness parity via resolveStageBrightnessParityInto", weatherFnSnippet.contains("resolveStageBrightnessParityInto("))

        val compSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/companion/rig/CompanionRigRenderer.kt").readText(Charsets.UTF_8)
        assertFalse(
            "CompanionRigRenderer must NOT use alpha-eroding glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)",
            compSrc.contains("glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)")
        )
        assertTrue(
            "CompanionRigRenderer must use glBlendFuncSeparate",
            compSrc.contains("GLES20.glBlendFuncSeparate(")
        )

        // 4. NiraWallpaperService tracks darkWallpaperActive & removes dead code
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        assertTrue(serviceSrc.contains("private var lastNotifiedDarkWallpaperActive: Boolean? = null"))
        assertFalse("Dead resolveDesiredVideoFile() must be removed", serviceSrc.contains("resolveDesiredVideoFile"))
        assertFalse("Dead DIRECT_VIDEO_FAST_PATH enum must be removed", serviceSrc.contains("DIRECT_VIDEO_FAST_PATH"))

        // 5. NaN-safe NightDimStrength + Locale.US + Custom Studio Video clear
        assertEquals(NightModeScheduler.DEFAULT_NIGHT_DIM_STRENGTH, WallpaperPrefs.sanitizeNightDimStrength(Float.NaN), 0.0001f)
        assertEquals(NightModeScheduler.DEFAULT_NIGHT_DIM_STRENGTH, WallpaperPrefs.sanitizeNightDimStrength(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0.75f, WallpaperPrefs.sanitizeNightDimStrength(0.75f), 0.0001f)
        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(prefsSrc.contains("activeModeNow == THEME_USER_VIDEO"))
        assertTrue(prefsSrc.contains("lowercase(Locale.US)"))
        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        assertTrue(mainActSrc.contains("isCustomStudioVideo"))
    }

    // =========================================================================
    // GATE C: Group 3 — Security Phase 1 Hardening
    // =========================================================================

    @Test
    fun gateC_securityPhase1Hardening_worker_backupXmls_andAssetSecurityValidator() {
        // 1. Feedback proxy worker hardening
        val workerSrc = resolveRepoFile("docs/cloudflare/feedback_proxy_worker.example.js").readText(Charsets.UTF_8)
        val requiredWorkerTokens = listOf(
            "MAX_BODY_BYTES = 2048",
            "KILL_SWITCH_WRITE",
            "GLOBAL_DAILY_WRITE_CAP",
            "SERVER_MISCONFIGURED",
            "\"/v1/feedback\"",
            "\"/health\"",
            "X-Content-Type-Options",
            "nosniff",
            "AbortSignal.timeout(",
            "VERSION_NAME_REGEX",
            "sanitizeServerZeroPii",
            "pruneMemoryRateMap",
            "// EOF_VERIFIED: feedback_proxy_worker.example.js"
        )
        for (tok in requiredWorkerTokens) {
            assertTrue("feedback_proxy_worker.example.js missing required token: $tok", workerSrc.contains(tok))
        }

        // 2. Backup XMLs keep all 7 existing exclusions + add nira_vault root exclusion
        val dataExtXml = resolveAppFile("src/main/res/xml/data_extraction_rules.xml").readText(Charsets.UTF_8)
        val backupXml = resolveAppFile("src/main/res/xml/backup_rules.xml").readText(Charsets.UTF_8)
        val cloudPart = dataExtXml.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        assertTrue("data_extraction_rules.xml <cloud-backup> must exclude nira_vault", cloudPart.contains("path=\"nira_vault\""))
        assertTrue("backup_rules.xml must exclude nira_vault", backupXml.contains("path=\"nira_vault\""))

        // 3. AssetSecurityValidator: no example.com in DEFAULT_R2_ALLOWED_HOSTS + strict production host lock
        for (host in AssetSecurityValidator.DEFAULT_R2_ALLOWED_HOSTS) {
            assertFalse("DEFAULT_R2_ALLOWED_HOSTS must NOT include example domain: $host", host.contains("example.com"))
        }
        assertFalse(AssetSecurityValidator.isAllowedHttpsHost("https://cdn.example.com/a.mp4"))
        assertTrue(AssetSecurityValidator.isAllowedProductionHttpsHost("https://cdn.nira-assets.app/wallpapers/a/media_v1.mp4"))
        assertFalse(AssetSecurityValidator.isAllowedProductionHttpsHost("https://pub-1234.r2.dev/wallpapers/a/media_v1.mp4"))
        assertFalse(AssetSecurityValidator.isAllowedProductionHttpsHost("https://nira-api.workers.dev/dl"))
        assertFalse(AssetSecurityValidator.isAllowedProductionHttpsHost("https://cdn.example.com/media_v1.mp4"))

        // 4. Hardened GLB v2 validation (header >= 20B, total >= 22B, exact declaredLen, JSON chunk type & alignment)
        val goodGlb = buildValidGlbV2(version = 2, totalBytes = 24, declaredLen = 24, chunkLen = 4, chunkType = 0x4E4F534A)
        assertTrue(AssetSecurityValidator.isValidGlbV2(goodGlb, 24L))
        assertFalse("Short < 20B GLB must fail", AssetSecurityValidator.isValidGlbV2(goodGlb.copyOf(19), 24L))
        assertFalse("totalSizeBytes < 22 must fail", AssetSecurityValidator.isValidGlbV2(goodGlb, 21L))
        assertFalse("declaredLen != totalSizeBytes must fail", AssetSecurityValidator.isValidGlbV2(buildValidGlbV2(declaredLen = 28), 24L))
        assertFalse("Wrong first chunk type must fail", AssetSecurityValidator.isValidGlbV2(buildValidGlbV2(chunkType = 0x004E4942), 24L))
        assertFalse("Unaligned firstChunkLen must fail", AssetSecurityValidator.isValidGlbV2(buildValidGlbV2(chunkLen = 3), 24L))
        assertFalse("Overflowing firstChunkLen must fail", AssetSecurityValidator.isValidGlbV2(buildValidGlbV2(chunkLen = 8), 24L))

        val glbFile = tempFolder.newFile("valid_model.glb").apply { writeBytes(goodGlb) }
        assertTrue(AssetSecurityValidator.isValidGlbV2File(glbFile))

        // 5. isWithinImageBounds <= 8 MB file size cap
        assertEquals(8L * 1024L * 1024L, AssetSecurityValidator.MAX_IMAGE_FILE_BYTES)
        val oversizedPng = tempFolder.newFile("huge_9mb.png")
        RandomAccessFile(oversizedPng, "rw").use { raf: RandomAccessFile ->
            raf.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            raf.setLength(AssetSecurityValidator.MAX_IMAGE_FILE_BYTES + 1024L)
        }
        assertFalse("Image file > 8 MB must be rejected by isWithinImageBounds", AssetSecurityValidator.isWithinImageBounds(oversizedPng))

        // 6. Streaming stagedFile overload of validateAndInstallDirectVideoMp4Atomic + fd.sync()
        val vaultRoot = tempFolder.newFolder("vault_stream")
        val stagingRoot = tempFolder.newFolder("staging_stream")
        val mp4Bytes = buildValidMp4Bytes(4096)
        val stagedMp4 = tempFolder.newFile("downloaded.mp4").apply { writeBytes(mp4Bytes) }
        val shaHex = AssetSecurityValidator.bytesToHexLower(AssetSecurityValidator.computeSha256Bytes(mp4Bytes))
        val streamRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
            vaultRootDir = vaultRoot,
            stagingRootDir = stagingRoot,
            wallId = "neon_rain_v375",
            mediaFileName = "media_v1.mp4",
            sourceUrl = "https://cdn.nira-assets.app/wallpapers/neon_rain_v375/media_v1.mp4",
            stagedFile = stagedMp4,
            expectedSha256Hex = shaHex
        )
        assertTrue("Streaming Direct MP4 install must pass all 7 gates: ${streamRes.detail}", streamRes.allowed)
        assertNotNull(streamRes.installedFile)
        assertTrue(streamRes.installedFile!!.isFile)
        val validatorSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/security/AssetSecurityValidator.kt").readText(Charsets.UTF_8)
        assertTrue("AssetSecurityValidator must call output.fd.sync() before renameTo()", validatorSrc.contains("output.fd.sync()"))
    }

    // =========================================================================
    // GATE D: Group 4 — Thai UI, Version V3.7.5 (VC 41) & EOF Integrity
    // =========================================================================

    @Test
    fun gateD_thaiLocalization_previewClockLabel_versionV375_andEofHygiene() {
        // 1. ThemePreviewUiBinder localized clockMode display helper
        assertEquals(
            "จัดตำแหน่งอัตโนมัติ",
            ThemePreviewUiBinder.formatLockClockModeDisplayLabel(
                ThemeSetManifest.CLOCK_MODE_SMART_FIT,
                "จัดตำแหน่งอัตโนมัติ",
                "นาฬิกาซ้อนหลังตัวละคร"
            )
        )
        assertEquals(
            "นาฬิกาซ้อนหลังตัวละคร",
            ThemePreviewUiBinder.formatLockClockModeDisplayLabel(
                ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK,
                "จัดตำแหน่งอัตโนมัติ",
                "นาฬิกาซ้อนหลังตัวละคร"
            )
        )

        // 2. Exact 1:1 EN/TH strings.xml parity, printf parity, 0 Thai in EN, 0 DIY, 0 English leaks in TH preview/store
        val (enMap, enDupes) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
        val (thMap, thDupes) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
        assertTrue("EN strings.xml duplicates: $enDupes", enDupes.isEmpty())
        assertTrue("TH strings.xml duplicates: $thDupes", thDupes.isEmpty())
        assertEquals("EN and TH strings.xml keys must match 1:1", enMap.keys, thMap.keys)

        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enMap) {
            val thVal = thMap[k]!!
            assertFalse("EN string '$k' must contain 0 Thai characters", thaiRegex.containsMatchIn(enVal))
            assertFalse("EN string '$k' must contain 0 DIY", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must contain 0 DIY", diyRegex.containsMatchIn(thVal))
            assertEquals("Printf mismatch for '$k'", extractPrintfSpecifiers(enVal), extractPrintfSpecifiers(thVal))
        }

        val thLockDef = thMap["preview_lock_caption_default"].orEmpty()
        val thHomeFmt = thMap["preview_home_caption_format"].orEmpty()
        val thLockFmt = thMap["preview_lock_caption_format"].orEmpty()
        val thFxDef = thMap["preview_fx_status_default"].orEmpty()
        assertFalse(thLockDef.contains("Lock Scene") || thLockDef.contains("Smart Fit Clock"))
        assertFalse(thHomeFmt.contains("Home Scene: Pre-Blur") || thHomeFmt.contains("Dim 0%%"))
        assertFalse(thLockFmt.contains("Lock Scene"))
        assertFalse(thFxDef.contains("DEFAULT"))
        assertFalse(thMap["store_badge_mass"].orEmpty().contains("MASS PREMIUM"))
        assertFalse(thMap["billing_btn_verifier_cfg"].orEmpty().contains("Verifier"))
        assertFalse(thMap["billing_sku_single_t1_title"].orEmpty().contains("Tier 1"))
        assertNotNull(thMap["bbv2_dialog_title"])
        assertNotNull(thMap["toast_import_local_video_unsupported"])
        assertNotNull(thMap["preview_clock_mode_smart_fit_label"])
        assertNotNull(thMap["preview_clock_mode_depth_label"])

        // 3. Version V3.7.5 (VC 41) alignment
        val gradleSrc = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        assertTrue("app/build.gradle.kts must set versionCode = 41", gradleSrc.contains("versionCode = 41"))
        assertTrue("app/build.gradle.kts must set versionName = \"3.7.5\"", gradleSrc.contains("versionName = \"3.7.5\""))

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        assertTrue(mainActSrc.contains("APP_VERSION_DISPLAY = \"V3.7.5 (VC 41)\""))

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(prefsSrc.contains("DEFAULT_PATCH_VERSION = \"Bundled V3.7.5\""))
        assertTrue(prefsSrc.contains("\"Bundled V3.7.4\""))

        // 4. EOF_VERIFIED markers across all touched files + 100% offline NiraWallpaperService + 0 GL_TEXTURE8
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        for (forbidden in listOf("import java.net.", "import okhttp3.", "import retrofit2.", "import com.google.firebase.", "HttpURLConnection")) {
            assertFalse("NiraWallpaperService must stay 100% offline (found $forbidden)", serviceSrc.contains(forbidden))
        }
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        assertFalse("ModularStageRenderer must NEVER use GL_TEXTURE8", rendererSrc.contains("GL_TEXTURE8"))

        val touchedFiles = listOf(
            "build.gradle.kts",
            "src/main/java/com/nira/livewallpaper/EmergencyMedicV2.kt",
            "src/main/java/com/nira/livewallpaper/BlackboxV2Store.kt",
            "src/main/java/com/nira/livewallpaper/BlackboxV2UiBinder.kt",
            "src/main/java/com/nira/livewallpaper/PatchManager.kt",
            "src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt",
            "src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt",
            "src/main/java/com/nira/livewallpaper/companion/rig/CompanionRigRenderer.kt",
            "src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt",
            "src/main/java/com/nira/livewallpaper/FirestoreVaultSchema.kt",
            "src/main/java/com/nira/livewallpaper/MainActivity.kt",
            "src/main/java/com/nira/livewallpaper/ThemePreviewUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/CustomStudioPreviewUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/security/AssetSecurityValidator.kt",
            "src/test/java/com/nira/livewallpaper/HomeBrightnessParityV374Test.kt",
            "src/test/java/com/nira/livewallpaper/Queue8R2SecurityTest.kt",
            "src/test/java/com/nira/livewallpaper/HardeningPatchV375Test.kt"
        )
        for (rel in touchedFiles) {
            val f = resolveAppFile(rel)
            val txt = f.readText(Charsets.UTF_8)
            val lastLine = txt.trimEnd().lineSequence().lastOrNull().orEmpty()
            val expected = if (rel == "build.gradle.kts") "// EOF_VERIFIED: app/build.gradle.kts" else "// EOF_VERIFIED: ${f.name}"
            assertEquals("Missing EOF_VERIFIED footer on $rel", expected, lastLine)
        }
    }
}
// EOF_VERIFIED: HardeningPatchV375Test.kt
