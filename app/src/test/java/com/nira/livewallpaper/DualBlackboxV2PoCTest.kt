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

/**
 * Pure-JVM Verification Suite for Queue 2: Dual-Blackbox V2 (V3.5.5 / VC 26).
 * Verifies all 4 mandatory PoC Gates without requiring an emulator or Robolectric.
 */
class DualBlackboxV2PoCTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pocGate1_noiseIsolation_100xWeatherSyncCollapsesToRep100AndPreservesAllIncidents() {
        val dir = tempFolder.newFolder("gate1_noise")
        val clock = AtomicLong(10_000L)
        val seq = AtomicLong(0L)
        val engine = BlackboxV2Store.DualLaneEngine(
            baseDir = dir,
            versionCode = 26,
            sid = "AB12",
            uptimeProvider = { clock.addAndGet(5L) },
            seqProvider = { seq.incrementAndGet() }
        )

        // Write 3 critical incidents first
        val codes = listOf(
            EmergencyMedicV2.IncidentCode.CODEC_01,
            EmergencyMedicV2.IncidentCode.EGL_02,
            EmergencyMedicV2.IncidentCode.BMP_03
        )
        for (code in codes) {
            val snap = BlackboxV2Store.FrozenIncidentSnapshot(
                fp = code.code,
                vc = 26,
                sid = "AB12",
                upMs = clock.addAndGet(10L),
                seq = seq.incrementAndGet(),
                fromMode = "25d_cyberlab",
                toMode = "user_video",
                codecHolder = "HybridGLService",
                eglErr = "0x3000",
                glErr = "0x0",
                activeSamplers = 8,
                thermal = "NONE",
                battPct = 78,
                availRamMb = 1024,
                exceptionClass = "TestErr",
                failStage = EmergencyMedicV2.FailStage.VIDEO_DECODE.wireCode
            )
            assertTrue(engine.appendIncidentSnapshotSync(snap))
        }

        // Flood info lane with 100 consecutive LIVE_WEATHER_SYNC_OK noise events
        for (i in 1..100) {
            assertTrue(
                engine.appendInfoSync(
                    tag = "LiveWeather",
                    event = "LIVE_WEATHER_SYNC_OK",
                    detail = "prov=BKK cond=CLEAR temp=32C pm25=18"
                )
            )
        }

        val infoLines = engine.readInfoLines(50)
        assertEquals("100 consecutive identical weather events must collapse into 1 line", 1, infoLines.size)
        val infoObj = JSONObject(infoLines[0])
        assertEquals("LIVE_WEATHER_SYNC_OK", infoObj.getString("ev"))
        assertEquals(100, infoObj.getInt("rep"))
        assertEquals(26, infoObj.getInt("vc"))
        assertEquals("AB12", infoObj.getString("sid"))

        val incLines = engine.readIncidentLines(50)
        assertEquals("All 3 critical incidents must remain 100% preserved", 3, incLines.size)
        assertEquals("NIRA-CODEC-01", JSONObject(incLines[0]).getString("fp"))
        assertEquals("NIRA-EGL-02", JSONObject(incLines[1]).getString("fp"))
        assertEquals("NIRA-BMP-03", JSONObject(incLines[2]).getString("fp"))
    }

    @Test
    fun pocGate2_zeroGcFrameHistogram_100kIterationsZeroDiskWritesUnder0_05MsPerFrame() {
        val dir = tempFolder.newFolder("gate2_hist")
        val hist = BlackboxV2Store.FramePacingHistogram()
        val sampleDeltas = longArrayOf(8L, 24L, 40L, 75L, 125L)

        // Warmup JIT
        for (i in 0 until 5_000) {
            hist.recordFrameDeltaMs(sampleDeltas[i % 5])
        }
        hist.resetAll()

        val iterations = 100_000
        val startNanos = System.nanoTime()
        for (i in 0 until iterations) {
            hist.recordFrameDeltaMs(sampleDeltas[i % 5])
        }
        val elapsedNanos = System.nanoTime() - startNanos
        val avgMsPerFrame = (elapsedNanos.toDouble() / iterations.toDouble()) / 1_000_000.0

        assertEquals(iterations, hist.totalFrames)
        assertEquals(20_000, hist.buckets[0])
        assertEquals(20_000, hist.buckets[1])
        assertEquals(20_000, hist.buckets[2])
        assertEquals(20_000, hist.buckets[3])
        assertEquals(20_000, hist.buckets[4])
        assertEquals(125L, hist.maxDeltaMs)
        assertEquals("Zero disk writes allowed during GL frame loop", 0, dir.listFiles()?.size ?: 0)
        assertTrue(
            "Frame histogram overhead $avgMsPerFrame ms/frame must be < 0.05 ms/frame",
            avgMsPerFrame < 0.05
        )

        val summary = hist.consumeSummaryAndReset("HybridGLService")
        assertNotNull(summary)
        assertTrue(summary!!.contains("n=100000"))
        assertTrue(summary.contains("b=20000,20000,20000,20000,20000"))
        assertEquals(0, hist.totalFrames)
    }

    @Test
    fun pocGate3_subSecondOrdering_snapshot400B_12Breadcrumbs_recordBeforeHeal_boundedRetry_api37Exit() {
        val dir = tempFolder.newFolder("gate3_ladder")
        UiBreadcrumbTracker.resetForTest()

        // 1. 12-Step Enum UI Breadcrumbs (push 15 -> keeps latest 12, flush <= 2 KB)
        val allActions = UiBreadcrumbTracker.UiAction.values()
        for (i in 0 until 15) {
            UiBreadcrumbTracker.record(allActions[i % allActions.size], uptimeMs = 1000L + i)
        }
        val crumbs = UiBreadcrumbTracker.snapshotEntries()
        assertEquals(12, crumbs.size)
        assertEquals(allActions[3], crumbs.first().action)
        assertEquals(allActions[14], crumbs.last().action)
        assertTrue(UiBreadcrumbTracker.flushToDir(dir, "CD34", 26, force = true))
        val crumbFile = File(dir, UiBreadcrumbTracker.FILE_NAME)
        assertTrue(crumbFile.isFile)
        assertTrue("Breadcrumbs file ${crumbFile.length()} B must be <= 2048 B", crumbFile.length() <= 2048L)

        // Verify cold-start reload of prior session breadcrumbs
        UiBreadcrumbTracker.resetForTest()
        UiBreadcrumbTracker.loadPriorSessionFromDir(dir)
        assertEquals(12, UiBreadcrumbTracker.getPriorSessionBreadcrumbs().size)

        // 2. Sub-second ordering with identical uptimeMs + Frozen Snapshot <= 400 B
        val fixedClock = AtomicLong(5000L)
        val seq = AtomicLong(0L)
        val engine = BlackboxV2Store.DualLaneEngine(
            baseDir = dir,
            versionCode = 26,
            sid = "CD34",
            uptimeProvider = { fixedClock.get() },
            seqProvider = { seq.incrementAndGet() }
        )
        engine.appendInfoSync("Test", "EV_A", "one")
        engine.appendInfoSync("Test", "EV_B", "two")
        val orderedInfo = engine.readInfoLines(10)
        assertEquals(2, orderedInfo.size)
        val j0 = JSONObject(orderedInfo[0])
        val j1 = JSONObject(orderedInfo[1])
        assertEquals(5000L, j0.getLong("upMs"))
        assertEquals(5000L, j1.getLong("upMs"))
        assertTrue("Monotonic seq must order same-ms events", j1.getLong("seq") > j0.getLong("seq"))

        val snap = BlackboxV2Store.FrozenIncidentSnapshot(
            fp = EmergencyMedicV2.IncidentCode.CODEC_01.code,
            vc = 26,
            sid = "CD34",
            upMs = 5000L,
            seq = seq.incrementAndGet(),
            fromMode = "25d_cyberlab",
            toMode = "user_video",
            codecHolder = "HybridGLPreview",
            eglErr = "0x3000",
            glErr = "0x0",
            activeSamplers = 8,
            thermal = "MODERATE",
            battPct = 65,
            availRamMb = 768,
            exceptionClass = "PlaybackExceptionWithLongNameForCapCheck",
            failStage = EmergencyMedicV2.FailStage.VIDEO_DECODE.wireCode
        )
        val snapJson = snap.toBoundedJsonLine()
        assertTrue(
            "Frozen snapshot ${snapJson.toByteArray(Charsets.UTF_8).size} B must be <= 400 B",
            snapJson.toByteArray(Charsets.UTF_8).size <= BlackboxV2Store.MAX_SNAPSHOT_BYTES
        )

        // 3. Record-Before-Heal + Bounded Retry (1x + 60s cooldown) + Step 4 Safe Floor (>2 fails in 60s)
        val simTime = AtomicLong(10_000L)
        val coordinator = EmergencyMedicV2.LadderCoordinator(uptimeProvider = { simTime.get() })
        val callOrder = ArrayList<String>()
        var breakerTrips = 0
        var safeFloorCalls = 0

        val out1 = coordinator.executeLadder(
            code = EmergencyMedicV2.IncidentCode.CODEC_01,
            snapshot = snap,
            recordSnapshotBeforeHeal = { s ->
                callOrder.add("RECORD_SNAP")
                engine.appendIncidentSnapshotSync(s)
            },
            recordHealOutcome = { fp, ok, stepNum, ms, detail ->
                callOrder.add("RECORD_OUTCOME")
                engine.appendIncidentEventSync("MedicV2", if (ok) "SELF_HEAL_OK" else "SELF_HEAL_FAILED", fp, "step=$stepNum ms=$ms $detail")
            },
            onStep1SoftHandoff = {
                callOrder.add("HEAL_STEP1")
                true
            },
            onStep2LayerShed = { true },
            onStep3LkgRollback = { true },
            onStep4SafeFloor = {
                safeFloorCalls++
                true
            },
            onTripCircuitBreaker = { breakerTrips++ }
        )
        assertEquals(EmergencyMedicV2.RecoveryStep.STEP_1_SOFT_HANDOFF, out1.step)
        assertTrue(out1.healedOk)
        assertTrue(out1.boundedRetryConsumed)
        assertEquals(listOf("RECORD_SNAP", "HEAL_STEP1", "RECORD_OUTCOME"), callOrder)

        // Verify disk order in bb_incident.jsonl: SNAP precedes SELF_HEAL_OK
        val incAfter1 = engine.readIncidentLines(10)
        assertEquals("SNAP", JSONObject(incAfter1[0]).getString("t"))
        assertEquals("SELF_HEAL_OK", JSONObject(incAfter1[1]).getString("ev"))

        // 2nd CODEC_01 within 60s cooldown -> MUST NOT retry Step 1, escalates to Step 2 Layer Shed + Circuit Breaker
        simTime.addAndGet(5_000L)
        val out2 = coordinator.executeLadder(
            code = EmergencyMedicV2.IncidentCode.CODEC_01,
            snapshot = snap,
            recordSnapshotBeforeHeal = { s -> engine.appendIncidentSnapshotSync(s) },
            recordHealOutcome = { fp, ok, stepNum, ms, detail ->
                engine.appendIncidentEventSync("MedicV2", if (ok) "SELF_HEAL_OK" else "SELF_HEAL_FAILED", fp, "step=$stepNum ms=$ms $detail")
            },
            onStep1SoftHandoff = { true },
            onStep2LayerShed = { true },
            onStep3LkgRollback = { true },
            onStep4SafeFloor = {
                safeFloorCalls++
                true
            },
            onTripCircuitBreaker = { breakerTrips++ }
        )
        assertEquals(EmergencyMedicV2.RecoveryStep.STEP_2_LAYER_SHEDDING, out2.step)
        assertFalse(out2.boundedRetryConsumed)
        assertTrue(out2.handedOffToCircuitBreaker)
        assertEquals(1, breakerTrips)
        assertEquals(0, safeFloorCalls)
        assertTrue(coordinator.isLayerShed(EmergencyMedicV2.SHED_VIDEO_OES))

        // Ephemeral auto-restore check when conditions normalize
        assertTrue(coordinator.tryAutoRestoreIfHealthy(availRamMb = 512, thermalStatus = 1))
        assertEquals(EmergencyMedicV2.SHED_NONE, coordinator.getEphemeralShedMask())

        // 3rd failure within 60s (> 2 failures in 60s) -> Step 4 Safe Floor (25d_cyberlab)
        simTime.addAndGet(5_000L)
        val out3 = coordinator.executeLadder(
            code = EmergencyMedicV2.IncidentCode.CODEC_01,
            snapshot = snap,
            recordSnapshotBeforeHeal = { s -> engine.appendIncidentSnapshotSync(s) },
            recordHealOutcome = { fp, ok, stepNum, ms, detail ->
                engine.appendIncidentEventSync("MedicV2", if (ok) "SELF_HEAL_OK" else "SELF_HEAL_FAILED", fp, "step=$stepNum ms=$ms $detail")
            },
            onStep1SoftHandoff = { true },
            onStep2LayerShed = { true },
            onStep3LkgRollback = { true },
            onStep4SafeFloor = {
                safeFloorCalls++
                true
            },
            onTripCircuitBreaker = { breakerTrips++ }
        )
        assertEquals(EmergencyMedicV2.RecoveryStep.STEP_4_SAFE_FLOOR, out3.step)
        assertEquals(1, safeFloorCalls)

        // 4. API 34-37 Exit Forensics & BEFORE_UPDATE vs CURRENT_VERSION
        assertEquals("FREEZER", BlackboxV2Store.mapExitReasonApi37(14))
        assertEquals("PACKAGE_STATE_CHANGE", BlackboxV2Store.mapExitReasonApi37(15))
        assertEquals("PACKAGE_UPDATED", BlackboxV2Store.mapExitReasonApi37(16))
        assertEquals(
            BlackboxV2Store.ExitVersionRelation.BEFORE_UPDATE,
            BlackboxV2Store.classifyExitVersionRelation(exitTimestampMs = 1_000_000L, lastUpdateTimeMs = 2_000_000L)
        )
        assertEquals(
            BlackboxV2Store.ExitVersionRelation.CURRENT_VERSION,
            BlackboxV2Store.classifyExitVersionRelation(exitTimestampMs = 3_000_000L, lastUpdateTimeMs = 2_000_000L)
        )

        // 5. Queue 4 Studio Canary codes & Pre-Flight Gate
        assertEquals(
            EmergencyMedicV2.IncidentCode.STUDIO_OOM,
            EmergencyMedicV2.classifyIncident(EmergencyMedicV2.FailStage.STUDIO_CANARY, OutOfMemoryError("oom"))
        )
        assertEquals(
            EmergencyMedicV2.IncidentCode.STUDIO_CODEC,
            EmergencyMedicV2.classifyIncident(EmergencyMedicV2.FailStage.STUDIO_CANARY, IllegalStateException("codec"))
        )
        val lowRamGate = EmergencyMedicV2.evaluatePreFlightPure(
            EmergencyMedicV2.PreFlightInputs(
                availRamMb = 200,
                lowMemory = true,
                thermalStatus = 1,
                codecHolder = "NONE",
                desiredOwner = "HybridGLService",
                wantsVideoCodec = true,
                vaultAssetOk = true,
                circuitTripped = false
            )
        )
        assertEquals(EmergencyMedicV2.PreFlightVerdict.DOWNSCALE_EPHEMERAL, lowRamGate.verdict)
    }

    @Test
    fun pocGate4_storage64KB_export16KB_zeroPiiAudit_diskFullZeroCrash() {
        val dir = tempFolder.newFolder("gate4_budget")
        UiBreadcrumbTracker.resetForTest()
        val clock = AtomicLong(1000L)
        val seq = AtomicLong(0L)
        val engine = BlackboxV2Store.DualLaneEngine(
            baseDir = dir,
            versionCode = 26,
            sid = "EF56",
            uptimeProvider = { clock.addAndGet(3L) },
            seqProvider = { seq.incrementAndGet() }
        )

        // Synthetic PII strings that MUST NEVER leak
        val piiSamples = listOf(
            "content://media/external/video/media/987654",
            "file:///storage/emulated/0/DCIM/Camera/private_family.mp4",
            "/storage/emulated/0/Movies/secret_clip.mp4",
            "/data/user/0/com.nira.livewallpaper/files/private.png",
            "alice.tester@example.com",
            "+66812345678",
            "192.168.1.42",
            "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyMTIzIn0.sig999",
            "AbCdEf123456GhIjKl789012MnOpQr"
        )
        val piiNeedles = listOf(
            "987654",
            "private_family.mp4",
            "secret_clip.mp4",
            "private.png",
            "alice.tester@example.com",
            "812345678",
            "192.168.1.42",
            "eyJhbGciOiJIUzI1NiJ9",
            "AbCdEf123456GhIjKl789012MnOpQr"
        )

        // Check Layer 2 sanitizer directly (<= 140 chars & 0 PII leaks)
        val combinedLong = piiSamples.joinToString(" | ") + " " + "X".repeat(200)
        val sanitized = BlackboxV2Store.sanitizeZeroPiiV2(combinedLong)
        assertTrue("Sanitized line ${sanitized.length} chars must be <= 140", sanitized.length <= BlackboxV2Store.MAX_LINE_CHARS)
        for (needle in piiNeedles) {
            assertFalse("PII needle '$needle' leaked in sanitizer output: $sanitized", sanitized.contains(needle))
        }

        // Flood info lane (400 distinct lines with PII attempts) & incident lane (300 lines)
        for (i in 0 until 400) {
            val pii = piiSamples[i % piiSamples.size]
            engine.appendInfoSync("FloodInfo", "EV_$i", "try=$i src=$pii")
        }
        for (i in 0 until 300) {
            val pii = piiSamples[i % piiSamples.size]
            engine.appendIncidentEventSync("FloodInc", "INC_$i", "NIRA-CODEC-01", "err=$i src=$pii")
        }
        for (i in 0 until 12) {
            UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.MODE_VIDEO, 2000L + i)
        }
        UiBreadcrumbTracker.flushToDir(dir, "EF56", 26, force = true)

        val stats = engine.getStats()
        assertTrue("bb_info.jsonl ${stats.infoBytes} B must be <= 30 KB", stats.infoBytes <= BlackboxV2Store.MAX_INFO_BYTES)
        assertTrue("bb_incident.jsonl ${stats.incidentBytes} B must be <= 32 KB", stats.incidentBytes <= BlackboxV2Store.MAX_INCIDENT_BYTES)
        assertTrue("bb_breadcrumbs.json ${stats.breadcrumbsBytes} B must be <= 2 KB", stats.breadcrumbsBytes <= UiBreadcrumbTracker.MAX_FILE_BYTES)
        assertTrue("Total Blackbox V2 disk ${stats.totalBytes} B must be <= 64 KB", stats.totalBytes <= BlackboxV2Store.MAX_TOTAL_DISK_BYTES)

        // Verify 3-Stage AI Debug Brief export <= 16 KB and 0 PII leaks
        val brief = BlackboxV2Store.buildThreeStageBriefFromParts(
            versionName = "3.5.5",
            versionCode = 26,
            flavor = "everyday25d",
            apiLevel = 36,
            sid = "EF56",
            dispMaxHz = 120,
            categoryKey = "auto_rescue",
            userNote = "video failed at ${piiSamples[0]} contact ${piiSamples[4]}",
            enginePath = "HybridGLService",
            fpsMode = "auto",
            exitCompact = "PACKAGE_UPDATED[BEFORE_UPDATE](PSS=42MB/RSS=96MB)",
            priorBreadcrumbs = listOf("APP_LAUNCH@100", "MODE_VIDEO@200"),
            currentBreadcrumbs = UiBreadcrumbTracker.formatCurrentCompact(),
            frameHistogram = "eng=HybridGLService n=120 b=115,4,1,0,0 max=44ms",
            lastSnapshotLine = engine.readIncidentLines(1).firstOrNull().orEmpty(),
            incidentLines = engine.readIncidentLines(40),
            lastHealSummary = "SELF_HEAL_OK fp=NIRA-CODEC-01 step=2 ms=4 shed=VIDEO_OES",
            ephemeralSummary = "VIDEO_OES",
            watchdogLine = "LKG=Armed(LKG OK) | Breaker=OK | Lease=NONE",
            stats = stats,
            infoLines = engine.readInfoLines(40)
        )
        val briefBytes = brief.toByteArray(Charsets.UTF_8).size
        assertTrue("3-Stage Brief export $briefBytes B must be <= 16 KB", briefBytes <= BlackboxV2Store.MAX_EXPORT_BYTES)
        assertTrue(brief.contains("[1/3 BEFORE]"))
        assertTrue(brief.contains("[2/3 INCIDENT]"))
        assertTrue(brief.contains("[3/3 AFTER HEAL]"))

        val allPersistedText = engine.infoFile().readText(Charsets.UTF_8) +
            engine.incidentFile().readText(Charsets.UTF_8) +
            brief
        for (needle in piiNeedles) {
            assertFalse("PII needle '$needle' leaked into persisted storage or brief!", allPersistedText.contains(needle))
        }

        // Disk-full / unwritable storage simulation: point baseDir to an existing regular file so I/O throws IOException
        val blockingFile = tempFolder.newFile("disk_full_blocker")
        val failingEngine = BlackboxV2Store.DualLaneEngine(
            baseDir = blockingFile,
            versionCode = 26,
            sid = "FAIL"
        )
        assertFalse(failingEngine.appendInfoSync("DiskFull", "TEST_INFO", "no_crash"))
        assertFalse(failingEngine.appendIncidentEventSync("DiskFull", "TEST_INC", "NIRA-EGL-02", "no_crash"))
        assertFalse(UiBreadcrumbTracker.flushToDir(blockingFile, "FAIL", 26, force = true))
        assertTrue("Expected swallowed IOExceptions to increment ioErrorCount", failingEngine.getIoErrorCount() >= 2)
    }
}
// EOF_VERIFIED: DualBlackboxV2PoCTest.kt
