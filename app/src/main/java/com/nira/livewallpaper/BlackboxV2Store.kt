package com.nira.livewallpaper

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Dual-Lane Blackbox V2 Flight Recorder (V3.5.5 / VC 26 — 100% Offline, Service + Activity Safe).
 *
 * Box 1 Guarantees:
 * - Stored under context.noBackupFilesDir/nira_blackbox_v2 (strictly excluded from Android Auto Backup
 *   + redundant exclusion in data_extraction_rules.xml & backup_rules.xml).
 * - Strict Dual-Lane Ring Buffers + Single-Writer Executor:
 *     * bb_info.jsonl      <= 30 KB (consecutive duplicate collapsing via "rep" counter)
 *     * bb_incident.jsonl  <= 32 KB (fsync via FileOutputStream.fd.sync() on every incident)
 *     * bb_breadcrumbs.json <= 2 KB (managed by UiBreadcrumbTracker)
 *     * Total combined disk budget strictly <= 64 KB (65,536 bytes).
 * - Zero MappedByteBuffer (avoids SIGBUS on ENOSPC); swallows IOException safely (never crashes app).
 * - High-resolution metadata on every record: vc, sid (4-char), upMs, seq (monotonic).
 * - API 34-37 Exit Forensics: maps codes 14..16 (incl. 16 -> PACKAGE_UPDATED) + BEFORE_UPDATE vs CURRENT_VERSION.
 * - Frozen Incident Snapshot <= 400 bytes UTF-8.
 * - Zero-GC FramePacingHistogram (IntArray(5) in RAM, 0 allocs & 0 disk I/O in GL render loop).
 * - 2-Layer Zero-PII Sanitizer & Allowlist (<= 140 chars/line, strips URIs/paths/emails/phones/IPs/tokens/UIDs).
 * - 100% R8-safe (manual JSONObject serialization + explicit wireCode strings, zero reflection).
 */
object BlackboxV2Store {
    const val DIR_NAME = "nira_blackbox_v2"
    const val INFO_FILE_NAME = "bb_info.jsonl"
    const val INCIDENT_FILE_NAME = "bb_incident.jsonl"

    // 30 KB + 32 KB + 2 KB (breadcrumbs) = 64 KB strictly <= 64 KB total disk cap
    const val MAX_INFO_BYTES = 30 * 1024
    const val MAX_INCIDENT_BYTES = 32 * 1024
    const val MAX_TOTAL_DISK_BYTES = 64 * 1024
    const val MAX_SNAPSHOT_BYTES = 400
    const val MAX_EXPORT_BYTES = 16 * 1024
    const val MAX_LINE_CHARS = 140
    const val MAX_INFO_DETAIL_CHARS = 96
    const val MAX_INCIDENT_DETAIL_CHARS = 120
    const val MAX_EXCEPTION_CLASS_CHARS = 48
    const val MAX_FP_CHARS = 28
    const val MAX_LEGACY_INCIDENT_BRIEF_LINES = 3
    const val FRAME_HISTOGRAM_WRITE_COOLDOWN_MS = 15_000L
    const val FRAME_HISTOGRAM_MIN_FRAMES = 5

    private const val SID_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val RECENT_FATAL_WINDOW_MS = 60_000L

    val processSessionId: String = generateSessionId()
    private val seqCounter = AtomicLong(0L)
    private val lastFrameHistogramWriteUptimeMs = AtomicLong(0L)
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable: Runnable ->
        Thread(runnable, "NiraBlackboxV2IO").apply { isDaemon = true }
    }

    @Volatile
    private var defaultEngine: DualLaneEngine? = null

    @Volatile
    private var lastExitForensicsV2: ExitForensicsV2Snapshot? = null

    @Volatile
    private var lastFrameHistogramSummary: String = "none"

    @Volatile
    private var lastSnapshotCached: FrozenIncidentSnapshot? = null

    @Volatile
    private var lastHealSummaryCached: String = "none"

    private val REGEX_CONTENT_URI = Regex("content://[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_FILE_URI = Regex("file://[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_LOCAL_PATH = Regex("(?:/storage|/sdcard|/data/user|/data/data|/mnt|/emulated)/[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val REGEX_IPV4 = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
    private val REGEX_IPV6 = Regex("\\b(?:[0-9a-fA-F]{1,4}:){3,7}[0-9a-fA-F]{1,4}\\b")
    private val REGEX_ISO_DATE = Regex("^(?:19|20)\\d{2}-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12]\\d|3[01])$")
    private val REGEX_ISO_TS_STRICT = Regex("^(?:19|20)\\d{2}-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12]\\d|3[01])T\\d{2}:\\d{2}:\\d{2}Z$")
    private val REGEX_PHONE = Regex("(?:\\+?\\d[\\d\\s-]{8,14}\\d)")
    private val REGEX_JWT = Regex("\\beyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}(?:\\.[A-Za-z0-9_\\-]*)?\\b")
    private val REGEX_AUTH_KV = Regex("\\b(?:uid|user_id|token|bearer|apikey|api_key|secret|auth)[=:\\s]+[A-Za-z0-9_\\-.]{6,}\\b", RegexOption.IGNORE_CASE)
    private val REGEX_FIREBASE_UID = Regex("\\b[A-Za-z0-9]{20,40}\\b")
    private val REGEX_HIST_FRAMES = Regex("\\bn=(\\d+)\\b")

    private val ALLOWED_MODES = setOf(
        "25d_cyberlab",
        "live_shader",
        "user_video",
        "hybrid_gl",
        "video_fast",
        "studio_canary",
        "unknown"
    )

    private val ALLOWED_CODEC_HOLDERS = setOf(
        "NONE",
        "MainPreview",
        "HybridGLPreview",
        "WallpaperService",
        "HybridGLService",
        "PickerGL",
        "PickerDirect",
        "StudioCanary",
        "OTHER"
    )

    private val ALLOWED_THERMAL = setOf(
        "NONE",
        "LIGHT",
        "MODERATE",
        "SEVERE",
        "CRITICAL",
        "EMERGENCY",
        "SHUTDOWN",
        "UNKNOWN"
    )

    enum class ExitVersionRelation(val wireCode: String) {
        BEFORE_UPDATE("BEFORE_UPDATE"),
        CURRENT_VERSION("CURRENT_VERSION"),
        UNKNOWN("UNKNOWN")
    }

    data class ExitForensicsV2Snapshot(
        val reasonCode: Int,
        val reasonName: String,
        val versionRelation: ExitVersionRelation,
        val exitTimestampMs: Long,
        val lastUpdateTimeMs: Long,
        val pssKb: Long,
        val rssKb: Long,
        val status: Int,
        val isCurrentVersionFatal: Boolean,
        val descriptionSanitized: String
    ) {
        fun formatCompact(): String {
            return if (exitTimestampMs > 0L) {
                "$reasonName[${versionRelation.wireCode}](PSS=${pssKb / 1024L}MB/RSS=${rssKb / 1024L}MB)"
            } else {
                "$reasonName[${versionRelation.wireCode}]"
            }
        }
    }

    data class StorageStats(
        val infoLines: Int,
        val infoBytes: Long,
        val incidentLines: Int,
        val incidentBytes: Long,
        val breadcrumbsBytes: Long,
        val totalBytes: Long,
        val ioErrorCount: Int
    )

    /**
     * Immutable Frozen Incident Snapshot captured BEFORE healing (Iron Rule #1).
     * Hard-capped <= 400 bytes UTF-8.
     */
    data class FrozenIncidentSnapshot(
        val fp: String,
        val vc: Int,
        val sid: String,
        val upMs: Long,
        val seq: Long,
        val fromMode: String,
        val toMode: String,
        val codecHolder: String,
        val eglErr: String,
        val glErr: String,
        val activeSamplers: Int,
        val thermal: String,
        val battPct: Int,
        val availRamMb: Int,
        val exceptionClass: String,
        val failStage: String
    ) {
        fun toBoundedJsonLine(): String {
            val safeFp = sanitizeAllowlistToken(fp, MAX_FP_CHARS, "NIRA-UNK-00")
            val safeFrom = allowMode(fromMode)
            val safeTo = allowMode(toMode)
            val safeCodec = allowCodecHolder(codecHolder)
            val safeEgl = sanitizeHexCode(eglErr)
            val safeGl = sanitizeHexCode(glErr)
            val safeSamplers = activeSamplers.coerceIn(0, 8)
            val safeThermal = allowThermal(thermal)
            val safeBat = battPct.coerceIn(0, 100)
            val safeRam = availRamMb.coerceAtLeast(0)
            val safeStage = sanitizeAllowlistToken(failStage, 20, "UNKNOWN")
            var safeEx = sanitizeAllowlistToken(exceptionClass, MAX_EXCEPTION_CLASS_CHARS, "None")

            fun encode(exText: String): String {
                val obj = JSONObject()
                obj.put("t", "SNAP")
                obj.put("fp", safeFp)
                obj.put("vc", vc)
                obj.put("sid", sid.take(4))
                obj.put("upMs", upMs)
                obj.put("seq", seq)
                obj.put("from", safeFrom)
                obj.put("to", safeTo)
                obj.put("codec", safeCodec)
                obj.put("egl", safeEgl)
                obj.put("gl", safeGl)
                obj.put("smp", safeSamplers)
                obj.put("thm", safeThermal)
                obj.put("bat", safeBat)
                obj.put("ramMb", safeRam)
                obj.put("ex", exText)
                obj.put("stg", safeStage)
                return obj.toString()
            }

            var line = encode(safeEx)
            if (line.toByteArray(Charsets.UTF_8).size > MAX_SNAPSHOT_BYTES) {
                safeEx = safeEx.take(12)
                line = encode(safeEx)
            }
            if (line.toByteArray(Charsets.UTF_8).size > MAX_SNAPSHOT_BYTES) {
                line = encode("Err")
            }
            return line
        }
    }

    /**
     * Zero-GC Frame Pacing Histogram (Box 1.4):
     * Fixed IntArray(5) in RAM:
     *   [0] <17ms, [1] 17-33ms, [2] 33-50ms, [3] 50-100ms, [4] >100ms
     * Strictly 0 allocations, 0 locks, and 0 disk I/O inside the GL render loop (< 0.05 ms/frame).
     */
    class FramePacingHistogram {
        val buckets = IntArray(5)
        var totalFrames: Int = 0
            private set
        var maxDeltaMs: Long = 0L
            private set
        private var lastFrameUptimeMs: Long = 0L

        fun recordFrameDeltaMs(deltaMs: Long) {
            val d = if (deltaMs < 0L) 0L else deltaMs
            val idx = when {
                d < 17L -> 0
                d < 33L -> 1
                d < 50L -> 2
                d < 100L -> 3
                else -> 4
            }
            buckets[idx] = buckets[idx] + 1
            totalFrames++
            if (d > maxDeltaMs) {
                maxDeltaMs = d
            }
        }

        fun recordFrameTimestampMs(nowUptimeMs: Long) {
            val prev = lastFrameUptimeMs
            lastFrameUptimeMs = nowUptimeMs
            if (prev <= 0L) return
            val delta = nowUptimeMs - prev
            if (delta in 1L..2000L) {
                recordFrameDeltaMs(delta)
            }
        }

        fun resetTimestampAnchor() {
            lastFrameUptimeMs = 0L
        }

        fun resetAll() {
            buckets[0] = 0
            buckets[1] = 0
            buckets[2] = 0
            buckets[3] = 0
            buckets[4] = 0
            totalFrames = 0
            maxDeltaMs = 0L
            lastFrameUptimeMs = 0L
        }

        fun consumeSummaryAndReset(engineLabel: String): String? {
            if (totalFrames <= 0) {
                lastFrameUptimeMs = 0L
                return null
            }
            val safeEngine = sanitizeAllowlistToken(engineLabel, 24, "GL")
            val summary = "eng=$safeEngine n=$totalFrames b=${buckets[0]},${buckets[1]},${buckets[2]},${buckets[3]},${buckets[4]} max=${maxDeltaMs}ms"
            resetAll()
            return summary
        }
    }

    /**
     * Pure-JVM testable Dual-Lane Ring Buffer Engine (standard FileOutputStream + fsync, 0 MappedByteBuffer).
     */
    class DualLaneEngine(
        val baseDir: File,
        private val versionCode: Int,
        private val sid: String,
        private val uptimeProvider: () -> Long = { currentUptimeMs() },
        private val seqProvider: () -> Long = { nextSeq() },
        private val maxInfoBytes: Int = MAX_INFO_BYTES,
        private val maxIncidentBytes: Int = MAX_INCIDENT_BYTES
    ) {
        private val ioLock = Any()
        private val ioErrors = AtomicInteger(0)

        private var lastInfoCollapseKey: String? = null
        private var lastInfoRepCount: Int = 0
        private var lastWrittenSeq: Long = 0L

        private fun allocateMonotonicSeqLocked(): Long {
            val raw = seqProvider()
            val seq = if (raw > lastWrittenSeq) raw else (lastWrittenSeq + 1L)
            lastWrittenSeq = seq
            return seq
        }

        fun getIoErrorCount(): Int = ioErrors.get()

        fun infoFile(): File = File(baseDir, INFO_FILE_NAME)

        fun incidentFile(): File = File(baseDir, INCIDENT_FILE_NAME)

        fun appendInfoSync(tag: String, event: String, detail: String = ""): Boolean {
            val safeTag = sanitizeAllowlistToken(tag, 24, "INFO")
            val safeEvent = sanitizeAllowlistToken(event, 36, "EVENT")
            val safeDetail = sanitizeZeroPiiV2(detail, MAX_INFO_DETAIL_CHARS)
            val collapseKey = "$safeTag|$safeEvent|$safeDetail"

            synchronized(ioLock) {
                return try {
                    ensureDir()
                    val upMs = uptimeProvider()
                    val seq = allocateMonotonicSeqLocked()
                    val ts = formatIsoUtcNow()
                    val file = infoFile()
                    val lines = readNonBlankLinesLocked(file)

                    if (lines.isNotEmpty() && lastInfoCollapseKey == null) {
                        val hydrated = extractCollapseInfo(lines.last())
                        if (hydrated != null) {
                            lastInfoCollapseKey = hydrated.first
                            lastInfoRepCount = hydrated.second
                        }
                    }

                    if (lines.isNotEmpty() && collapseKey == lastInfoCollapseKey) {
                        lastInfoRepCount = (lastInfoRepCount + 1).coerceAtMost(999_999)
                        val collapsedLine = buildInfoJsonLine(
                            vc = versionCode,
                            sid = sid,
                            upMs = upMs,
                            seq = seq,
                            ts = ts,
                            tag = safeTag,
                            event = safeEvent,
                            detail = safeDetail,
                            rep = lastInfoRepCount
                        )
                        lines[lines.lastIndex] = collapsedLine
                    } else {
                        lastInfoCollapseKey = collapseKey
                        lastInfoRepCount = 1
                        val freshLine = buildInfoJsonLine(
                            vc = versionCode,
                            sid = sid,
                            upMs = upMs,
                            seq = seq,
                            ts = ts,
                            tag = safeTag,
                            event = safeEvent,
                            detail = safeDetail,
                            rep = 1
                        )
                        lines.add(freshLine)
                    }

                    val bounded = trimLinesToByteBudget(lines, maxInfoBytes)
                    writeAtomicLocked(file, bounded, doFsync = false)
                    true
                } catch (_: Throwable) {
                    ioErrors.incrementAndGet()
                    false
                }
            }
        }

        fun appendIncidentSnapshotSync(snapshot: FrozenIncidentSnapshot): Boolean {
            synchronized(ioLock) {
                return try {
                    ensureDir()
                    val orderedSnap = if (snapshot.seq > lastWrittenSeq) {
                        lastWrittenSeq = snapshot.seq
                        snapshot
                    } else {
                        val monotonicSeq = allocateMonotonicSeqLocked()
                        snapshot.copy(seq = monotonicSeq)
                    }
                    appendRawIncidentLineLocked(orderedSnap.toBoundedJsonLine())
                    true
                } catch (_: Throwable) {
                    ioErrors.incrementAndGet()
                    false
                }
            }
        }

        fun appendIncidentEventSync(
            tag: String,
            event: String,
            fp: String = "",
            detail: String = ""
        ): Boolean {
            val safeTag = sanitizeAllowlistToken(tag, 24, "INC")
            val safeEvent = sanitizeAllowlistToken(event, 36, "INCIDENT")
            val safeFp = if (fp.isNotBlank()) sanitizeAllowlistToken(fp, MAX_FP_CHARS, "") else ""
            val safeDetail = sanitizeZeroPiiV2(detail, MAX_INCIDENT_DETAIL_CHARS)
            synchronized(ioLock) {
                return try {
                    ensureDir()
                    val obj = JSONObject()
                    obj.put("t", "INC")
                    obj.put("vc", versionCode)
                    obj.put("sid", sid.take(4))
                    obj.put("upMs", uptimeProvider())
                    obj.put("seq", allocateMonotonicSeqLocked())
                    obj.put("tag", safeTag)
                    obj.put("ev", safeEvent)
                    if (safeFp.isNotEmpty()) obj.put("fp", safeFp)
                    if (safeDetail.isNotEmpty()) obj.put("d", safeDetail)
                    appendRawIncidentLineLocked(obj.toString())
                    true
                } catch (_: Throwable) {
                    ioErrors.incrementAndGet()
                    false
                }
            }
        }

        private fun appendRawIncidentLineLocked(jsonLine: String) {
            val file = incidentFile()
            val lines = readNonBlankLinesLocked(file)
            lines.add(jsonLine)
            val bounded = trimLinesToByteBudget(lines, maxIncidentBytes)
            writeAtomicLocked(file, bounded, doFsync = true)
        }

        fun readInfoLines(maxLines: Int = 40): List<String> {
            synchronized(ioLock) {
                return readNonBlankLinesLocked(infoFile()).takeLast(maxLines.coerceAtLeast(1))
            }
        }

        fun readIncidentLines(maxLines: Int = 40): List<String> {
            synchronized(ioLock) {
                return readNonBlankLinesLocked(incidentFile()).takeLast(maxLines.coerceAtLeast(1))
            }
        }

        fun getStats(): StorageStats {
            synchronized(ioLock) {
                val fInfo = infoFile()
                val fInc = incidentFile()
                val fCrumb = File(baseDir, UiBreadcrumbTracker.FILE_NAME)
                val infoLines = readNonBlankLinesLocked(fInfo).size
                val incLines = readNonBlankLinesLocked(fInc).size
                val bInfo = if (fInfo.isFile) fInfo.length() else 0L
                val bInc = if (fInc.isFile) fInc.length() else 0L
                val bCrumb = if (fCrumb.isFile) fCrumb.length() else 0L
                return StorageStats(
                    infoLines = infoLines,
                    infoBytes = bInfo,
                    incidentLines = incLines,
                    incidentBytes = bInc,
                    breadcrumbsBytes = bCrumb,
                    totalBytes = bInfo + bInc + bCrumb,
                    ioErrorCount = ioErrors.get() + UiBreadcrumbTracker.getIoErrorCount()
                )
            }
        }

        private fun ensureDir() {
            if (!baseDir.exists()) {
                baseDir.mkdirs()
            }
            if (!baseDir.isDirectory || !baseDir.canWrite()) {
                throw java.io.IOException("BlackboxV2 storage dir not writable")
            }
        }

        private fun readNonBlankLinesLocked(file: File): MutableList<String> {
            if (!file.isFile) return mutableListOf()
            return try {
                file.readLines(Charsets.UTF_8)
                    .filter { ln: String -> ln.isNotBlank() }
                    .toMutableList()
            } catch (_: Throwable) {
                mutableListOf()
            }
        }

        private fun trimLinesToByteBudget(lines: MutableList<String>, maxBytes: Int): String {
            var joined = lines.joinToString("\n", postfix = "\n")
            while (lines.size > 1 && joined.toByteArray(Charsets.UTF_8).size > maxBytes) {
                lines.removeAt(0)
                joined = lines.joinToString("\n", postfix = "\n")
            }
            if (joined.toByteArray(Charsets.UTF_8).size > maxBytes) {
                val single = lines.lastOrNull().orEmpty()
                val rawBytes = single.toByteArray(Charsets.UTF_8)
                val safeLen = (maxBytes - 1).coerceAtLeast(1).coerceAtMost(rawBytes.size)
                return String(rawBytes, 0, safeLen, Charsets.UTF_8) + "\n"
            }
            return joined
        }

        private fun writeAtomicLocked(target: File, content: String, doFsync: Boolean) {
            val bytes = content.toByteArray(Charsets.UTF_8)
            val tmp = File(baseDir, "${target.name}.tmp")
            FileOutputStream(tmp, false).use { fos ->
                fos.write(bytes)
                fos.flush()
                if (doFsync) {
                    try {
                        fos.fd.sync()
                    } catch (_: Throwable) {
                    }
                }
            }
            if (!tmp.renameTo(target)) {
                FileOutputStream(target, false).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    if (doFsync) {
                        try {
                            fos.fd.sync()
                        } catch (_: Throwable) {
                        }
                    }
                }
                tmp.delete()
            }
        }

        private fun buildInfoJsonLine(
            vc: Int,
            sid: String,
            upMs: Long,
            seq: Long,
            ts: String,
            tag: String,
            event: String,
            detail: String,
            rep: Int
        ): String {
            val obj = JSONObject()
            obj.put("t", "INFO")
            obj.put("vc", vc)
            obj.put("sid", sid.take(4))
            obj.put("upMs", upMs)
            obj.put("seq", seq)
            obj.put("ts", ts)
            obj.put("tag", tag)
            obj.put("ev", event)
            if (detail.isNotEmpty()) obj.put("d", detail)
            obj.put("rep", rep)
            return obj.toString()
        }

        private fun extractCollapseInfo(jsonLine: String): Pair<String, Int>? {
            return try {
                val obj = JSONObject(jsonLine)
                val tag = obj.optString("tag", "")
                val ev = obj.optString("ev", "")
                val d = obj.optString("d", "")
                val rep = obj.optInt("rep", 1).coerceAtLeast(1)
                if (tag.isEmpty() || ev.isEmpty()) null else Pair("$tag|$ev|$d", rep)
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun resolveStorageDir(context: Context): File {
        val appCtx = context.applicationContext
        val root = try {
            appCtx.noBackupFilesDir ?: appCtx.filesDir
        } catch (_: Throwable) {
            appCtx.filesDir
        }
        return File(root, DIR_NAME)
    }

    fun getEngine(context: Context): DualLaneEngine {
        val existing = defaultEngine
        if (existing != null) return existing
        val created = DualLaneEngine(
            baseDir = resolveStorageDir(context),
            versionCode = BuildConfig.VERSION_CODE,
            sid = processSessionId
        )
        defaultEngine = created
        return created
    }

    fun recordInfo(context: Context, tag: String, event: String, detail: String = "") {
        val eng = getEngine(context)
        ioExecutor.execute {
            eng.appendInfoSync(tag, event, detail)
        }
    }

    fun shouldPersistFrameHistogramSummary(
        summary: String,
        lastWriteUptimeMs: Long,
        nowUptimeMs: Long,
        minIntervalMs: Long = FRAME_HISTOGRAM_WRITE_COOLDOWN_MS,
        minFrames: Int = FRAME_HISTOGRAM_MIN_FRAMES
    ): Boolean {
        if (summary.isBlank()) return false
        val frameCount = REGEX_HIST_FRAMES.find(summary)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        if (frameCount < minFrames) return false
        if (lastWriteUptimeMs <= 0L) return true
        val elapsed = (nowUptimeMs - lastWriteUptimeMs).coerceAtLeast(0L)
        return elapsed >= minIntervalMs.coerceAtLeast(1L)
    }

    fun recordFrameHistogram(context: Context, summary: String) {
        val clean = sanitizeZeroPiiV2(summary, MAX_INFO_DETAIL_CHARS)
        lastFrameHistogramSummary = clean
        val nowMs = currentUptimeMs()
        val prevMs = lastFrameHistogramWriteUptimeMs.get()
        if (shouldPersistFrameHistogramSummary(clean, prevMs, nowMs)) {
            if (lastFrameHistogramWriteUptimeMs.compareAndSet(prevMs, nowMs)) {
                recordInfo(context, "FramePacing", "FRAME_PACING_SUMMARY", clean)
            }
        }
    }

    fun getLastFrameHistogramSummary(): String = lastFrameHistogramSummary

    fun getLastSnapshotCached(): FrozenIncidentSnapshot? = lastSnapshotCached

    fun getLastHealSummaryCached(): String = lastHealSummaryCached

    /**
     * Iron Rule #1 (Record-Before-Heal): synchronously writes Frozen Snapshot + breadcrumbs with fsync.
     */
    fun recordIncidentSnapshotBeforeHeal(
        context: Context,
        snapshot: FrozenIncidentSnapshot
    ): Boolean {
        lastSnapshotCached = snapshot
        UiBreadcrumbTracker.flush(context, force = true)
        return getEngine(context).appendIncidentSnapshotSync(snapshot)
    }

    fun recordHealOutcomeSync(
        context: Context,
        fp: String,
        healedOk: Boolean,
        stepNumber: Int,
        elapsedMs: Long,
        detail: String
    ): Boolean {
        val ev = if (healedOk) "SELF_HEAL_OK" else "SELF_HEAL_FAILED"
        val compact = "step=$stepNumber ms=${elapsedMs.coerceAtLeast(0L)} ${sanitizeZeroPiiV2(detail, 56)}".trim()
        lastHealSummaryCached = "$ev fp=$fp $compact"
        return getEngine(context).appendIncidentEventSync(
            tag = "MedicV2",
            event = ev,
            fp = fp,
            detail = compact
        )
    }

    /**
     * Pure-JVM classifier separating expected superseded-session aborts (`staleSession=true`,
     * `playerNull=false`, `surfValid=true`) into coalesced INFO while keeping genuine lease failures as INC.
     */
    fun isExpectedSupersededAbort(
        event: String,
        detail: String,
        errorClass: String = "",
        lkgRollback: Boolean = false
    ): Boolean {
        if (lkgRollback || errorClass.isNotBlank()) return false
        if (!event.equals("HYBRID_LEASE_ABORT", ignoreCase = true)) return false
        return detail.contains("staleSession=true") &&
            detail.contains("playerNull=false") &&
            detail.contains("surfValid=true")
    }

    /**
     * EXTEND-ONLY Legacy Forwarder called from BlackboxRecorder.recordEvent(...) (NIRA-OVR-2026-V355-BLACKBOX2-01).
     * Separates noise events (e.g. LIVE_WEATHER_SYNC_OK -> bb_info.jsonl with rep collapse) from
     * incident events (errors, rollbacks, crashes, breaker trips -> bb_incident.jsonl with fsync).
     */
    fun ingestLegacyEvent(
        context: Context,
        tag: String,
        event: String,
        enginePath: String,
        fpsMode: String,
        thermal: String,
        lkgRollback: Boolean,
        errorClass: String,
        errorMsgSanitized: String,
        topStackFrame: String
    ) {
        val eng = getEngine(context)
        val upperEv = event.uppercase(Locale.US)
        val supersededAbort = isExpectedSupersededAbort(
            event = event,
            detail = errorMsgSanitized,
            errorClass = errorClass,
            lkgRollback = lkgRollback
        )
        val isIncident = !supersededAbort && (
            lkgRollback ||
                errorClass.isNotEmpty() ||
                upperEv.contains("ERR") ||
                upperEv.contains("FAIL") ||
                upperEv.contains("CRASH") ||
                upperEv.contains("RESCUE") ||
                upperEv.contains("BREAKER") ||
                upperEv.contains("ABORT") ||
                upperEv.contains("DOWNGRADE")
            )

        val detail = if (supersededAbort) {
            buildString {
                if (enginePath.isNotEmpty()) append("p=").append(enginePath).append(' ')
                append("superseded=true staleSession=true")
            }
        } else {
            buildString {
                if (enginePath.isNotEmpty()) append("p=").append(enginePath)
                if (fpsMode.isNotEmpty()) {
                    if (isNotEmpty()) append(' ')
                    append("fps=").append(fpsMode)
                }
                if (thermal.isNotEmpty()) {
                    if (isNotEmpty()) append(' ')
                    append("thm=").append(thermal)
                }
                if (errorClass.isNotEmpty()) {
                    if (isNotEmpty()) append(' ')
                    append("ex=").append(errorClass)
                }
                if (errorMsgSanitized.isNotEmpty()) {
                    if (isNotEmpty()) append(' ')
                    append(errorMsgSanitized)
                }
                if (topStackFrame.isNotEmpty() && length < 90) {
                    if (isNotEmpty()) append(' ')
                    append('@').append(topStackFrame)
                }
            }
        }

        if (isIncident) {
            ioExecutor.execute {
                eng.appendIncidentEventSync(tag = tag, event = event, detail = detail)
            }
        } else {
            ioExecutor.execute {
                eng.appendInfoSync(tag = tag, event = event, detail = detail)
            }
        }
    }

    /**
     * API 34-37 Exit Reason Mapper (fixes UNKNOWN_16 / killDueToPackageUpdate).
     */
    fun mapExitReasonApi37(code: Int): String = when (code) {
        0 -> "UNKNOWN"
        1 -> "EXIT_SELF"
        2 -> "SIGNALED"
        3 -> "LOW_MEMORY"
        4 -> "CRASH"
        5 -> "CRASH_NATIVE"
        6 -> "ANR"
        7 -> "INIT_FAILURE"
        8 -> "PERM_CHANGE"
        9 -> "EXCESSIVE_RESOURCE"
        10 -> "USER_REQUESTED"
        11 -> "USER_STOPPED"
        12 -> "DEPENDENCY_DIED"
        13 -> "OTHER"
        14 -> "FREEZER"
        15 -> "PACKAGE_STATE_CHANGE"
        16 -> "PACKAGE_UPDATED"
        else -> "API37_REASON_$code"
    }

    fun classifyExitVersionRelation(exitTimestampMs: Long, lastUpdateTimeMs: Long): ExitVersionRelation {
        if (exitTimestampMs <= 0L || lastUpdateTimeMs <= 0L) return ExitVersionRelation.UNKNOWN
        return if (exitTimestampMs < lastUpdateTimeMs) {
            ExitVersionRelation.BEFORE_UPDATE
        } else {
            ExitVersionRelation.CURRENT_VERSION
        }
    }

    fun collectExitForensicsV2(context: Context, recordToLane: Boolean = true): ExitForensicsV2Snapshot {
        val appCtx = context.applicationContext
        val lastUpdateMs = resolveLastUpdateTimeMs(appCtx)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val snap = ExitForensicsV2Snapshot(
                reasonCode = 0,
                reasonName = "API_LT_30",
                versionRelation = ExitVersionRelation.UNKNOWN,
                exitTimestampMs = 0L,
                lastUpdateTimeMs = lastUpdateMs,
                pssKb = 0L,
                rssKb = 0L,
                status = 0,
                isCurrentVersionFatal = false,
                descriptionSanitized = "API<30"
            )
            lastExitForensicsV2 = snap
            return snap
        }

        return try {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val reasons = am?.getHistoricalProcessExitReasons(appCtx.packageName, 0, 5).orEmpty()
            val latest = reasons.firstOrNull()
            if (latest == null) {
                val none = ExitForensicsV2Snapshot(
                    reasonCode = 0,
                    reasonName = "NONE",
                    versionRelation = ExitVersionRelation.UNKNOWN,
                    exitTimestampMs = 0L,
                    lastUpdateTimeMs = lastUpdateMs,
                    pssKb = 0L,
                    rssKb = 0L,
                    status = 0,
                    isCurrentVersionFatal = false,
                    descriptionSanitized = "no_prior_exit"
                )
                lastExitForensicsV2 = none
                return none
            }

            val code = latest.reason
            val reasonName = mapExitReasonApi37(code)
            val relation = classifyExitVersionRelation(latest.timestamp, lastUpdateMs)
            val ageMs = (System.currentTimeMillis() - latest.timestamp).coerceAtLeast(0L)
            val isFatalReason = (code == ApplicationExitInfo.REASON_CRASH ||
                code == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                code == ApplicationExitInfo.REASON_ANR)
            val isCurrentFatal = isFatalReason &&
                relation == ExitVersionRelation.CURRENT_VERSION &&
                ageMs <= RECENT_FATAL_WINDOW_MS
            val safeDesc = sanitizeZeroPiiV2(latest.description, 80)

            val snap = ExitForensicsV2Snapshot(
                reasonCode = code,
                reasonName = reasonName,
                versionRelation = relation,
                exitTimestampMs = latest.timestamp,
                lastUpdateTimeMs = lastUpdateMs,
                pssKb = latest.pss,
                rssKb = latest.rss,
                status = latest.status,
                isCurrentVersionFatal = isCurrentFatal,
                descriptionSanitized = safeDesc
            )
            lastExitForensicsV2 = snap

            if (recordToLane) {
                val detail = "rel=${relation.wireCode} pss=${latest.pss}KB rss=${latest.rss}KB st=${latest.status} $safeDesc".trim()
                if (isCurrentFatal) {
                    ioExecutor.execute {
                        getEngine(appCtx).appendIncidentEventSync("ExitV2", "EXIT_$reasonName", detail = detail)
                    }
                } else {
                    recordInfo(appCtx, "ExitV2", "EXIT_$reasonName", detail)
                }
            }
            snap
        } catch (t: Throwable) {
            val err = ExitForensicsV2Snapshot(
                reasonCode = -1,
                reasonName = "QUERY_ERR",
                versionRelation = ExitVersionRelation.UNKNOWN,
                exitTimestampMs = 0L,
                lastUpdateTimeMs = lastUpdateMs,
                pssKb = 0L,
                rssKb = 0L,
                status = 0,
                isCurrentVersionFatal = false,
                descriptionSanitized = sanitizeZeroPiiV2(t.javaClass.simpleName, MAX_EXCEPTION_CLASS_CHARS)
            )
            lastExitForensicsV2 = err
            err
        }
    }

    fun getLastExitForensicsV2(context: Context): ExitForensicsV2Snapshot {
        return lastExitForensicsV2 ?: collectExitForensicsV2(context, recordToLane = false)
    }

    fun getStats(context: Context): StorageStats = getEngine(context).getStats()

    /**
     * Truncates a `" -> "` breadcrumb chain strictly on separator boundaries (never mid-token),
     * preserving the most recent complete actions within [maxChars].
     */
    fun truncateBreadcrumbChainAtBoundary(rawChain: String?, maxChars: Int = MAX_LINE_CHARS): String {
        val clean = sanitizeZeroPiiV2(rawChain, MAX_SNAPSHOT_BYTES)
        if (clean.isEmpty()) return ""
        val cap = maxChars.coerceIn(16, MAX_SNAPSHOT_BYTES)
        if (clean.length <= cap) return clean
        val sep = " -> "
        val parts = clean.split(sep).map { tok: String -> tok.trim() }.filter { tok: String -> tok.isNotEmpty() }
        if (parts.isEmpty()) return clean.take(cap)
        val kept = ArrayList<String>(parts.size)
        var used = 0
        for (idx in parts.indices.reversed()) {
            val token = parts[idx]
            val added = if (kept.isEmpty()) token.length else (sep.length + token.length)
            if (used + added > cap) break
            kept.add(token)
            used += added
        }
        if (kept.isEmpty()) {
            return parts.last().take(cap)
        }
        kept.reverse()
        return kept.joinToString(sep)
    }

    /**
     * Extracts integer `vc` from a JSONL record line, returning null if absent or non-JSON.
     */
    fun extractRecordVersionCode(rawLine: String): Int? {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        return try {
            val obj = JSONObject(trimmed)
            if (obj.has("vc")) obj.optInt("vc", -1).takeIf { v: Int -> v > 0 } else null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Builds the bounded 3-Stage AI Debug Brief (Before -> Incident -> After Heal, <= 16 KB, Zero-PII).
     */
    fun buildThreeStageBrief(
        context: Context,
        categoryKey: String = "auto_rescue",
        userNote: String = "",
        enginePath: String = "",
        fpsMode: String = "",
        dispMaxHz: Int = 60,
        filterCurrentVersionCodeOnly: Boolean = true
    ): String {
        val eng = getEngine(context)
        val exitV2 = getLastExitForensicsV2(context)
        val stats = eng.getStats()
        val lkgBadge = SafeModeStateGuard.getStatusBadge(context)
        val breakerBadge = MediaCodecLeaseGuard.getBreakerStatusLabel()
        val codecOwner = MediaCodecLeaseGuard.getActiveOwner()
        val shedSummary = EmergencyMedicV2.getActiveEphemeralSummary()
        val priorCrumbs = UiBreadcrumbTracker.getPriorSessionBreadcrumbs()
        val curCrumbs = UiBreadcrumbTracker.formatCurrentCompact()

        return buildThreeStageBriefFromParts(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            flavor = BuildConfig.ENGINE_FLAVOR,
            apiLevel = Build.VERSION.SDK_INT,
            sid = processSessionId,
            dispMaxHz = dispMaxHz,
            categoryKey = categoryKey,
            userNote = userNote,
            enginePath = enginePath,
            fpsMode = fpsMode,
            exitCompact = exitV2.formatCompact(),
            priorBreadcrumbs = priorCrumbs,
            currentBreadcrumbs = curCrumbs,
            frameHistogram = lastFrameHistogramSummary,
            lastSnapshotLine = lastSnapshotCached?.toBoundedJsonLine().orEmpty(),
            incidentLines = eng.readIncidentLines(24),
            lastHealSummary = lastHealSummaryCached,
            ephemeralSummary = shedSummary,
            watchdogLine = "LKG=$lkgBadge | Breaker=$breakerBadge | Lease=$codecOwner",
            stats = stats,
            infoLines = eng.readInfoLines(20),
            filterCurrentVersionCodeOnly = filterCurrentVersionCodeOnly
        )
    }

    fun buildThreeStageBriefFromParts(
        versionName: String,
        versionCode: Int,
        flavor: String,
        apiLevel: Int,
        sid: String,
        dispMaxHz: Int,
        categoryKey: String,
        userNote: String,
        enginePath: String,
        fpsMode: String,
        exitCompact: String,
        priorBreadcrumbs: List<String>,
        currentBreadcrumbs: String,
        frameHistogram: String,
        lastSnapshotLine: String,
        incidentLines: List<String>,
        lastHealSummary: String,
        ephemeralSummary: String,
        watchdogLine: String,
        stats: StorageStats,
        infoLines: List<String>,
        maxBytes: Int = MAX_EXPORT_BYTES,
        filterCurrentVersionCodeOnly: Boolean = true,
        maxLegacyIncidentLines: Int = MAX_LEGACY_INCIDENT_BRIEF_LINES
    ): String {
        val limit = maxBytes.coerceIn(1024, MAX_EXPORT_BYTES)
        val safeCat = sanitizeZeroPiiV2(categoryKey, 36)
        val safeNote = sanitizeZeroPiiV2(userNote, MAX_LINE_CHARS)
        val safePath = sanitizeZeroPiiV2(enginePath, 40)
        val safeFps = sanitizeZeroPiiV2(fpsMode, 24)

        val sb = StringBuilder(4096)
        sb.appendLine("=== NIRA Dual-Blackbox V2 — 3-Stage AI Debug Brief (Zero-PII <= 16KB) ===")
        sb.appendLine("Build    : V$versionName (VC $versionCode) | sid=$sid | Flavor=$flavor | API=$apiLevel | MaxHz=$dispMaxHz")
        sb.appendLine("Category : $safeCat | Engine=$safePath | FPS=$safeFps")
        if (safeNote.isNotEmpty()) {
            sb.appendLine("UserNote : $safeNote")
        }

        sb.appendLine("--- [1/3 BEFORE] ---")
        sb.appendLine("LastExit : ${sanitizeZeroPiiV2(exitCompact, MAX_LINE_CHARS)}")
        if (priorBreadcrumbs.isNotEmpty()) {
            sb.appendLine("PrevUI12 : ${truncateBreadcrumbChainAtBoundary(priorBreadcrumbs.joinToString(" -> "), MAX_LINE_CHARS)}")
        }
        sb.appendLine("CurrUI12 : ${truncateBreadcrumbChainAtBoundary(currentBreadcrumbs, MAX_LINE_CHARS)}")
        sb.appendLine("FramePcg : ${sanitizeZeroPiiV2(frameHistogram, MAX_LINE_CHARS)}")

        sb.appendLine("--- [2/3 INCIDENT] ---")
        if (lastSnapshotLine.isNotEmpty()) {
            val snapVc = extractRecordVersionCode(lastSnapshotLine)
            if (!filterCurrentVersionCodeOnly || snapVc == null || snapVc == versionCode) {
                sb.appendLine("Snap     : $lastSnapshotLine")
            }
        }
        val currentVcInc = ArrayList<String>(incidentLines.size)
        val legacyVcInc = ArrayList<String>(incidentLines.size)
        for (rawInc in incidentLines) {
            if (!filterCurrentVersionCodeOnly) {
                currentVcInc.add(rawInc)
            } else {
                val recVc = extractRecordVersionCode(rawInc)
                if (recVc == null || recVc == versionCode) {
                    currentVcInc.add(rawInc)
                } else if (recVc < versionCode) {
                    legacyVcInc.add(rawInc)
                }
            }
        }

        val incBudget = (limit * 45) / 100
        var incUsed = 0
        val keptInc = ArrayList<String>(currentVcInc.size)
        for (i in currentVcInc.indices.reversed()) {
            val ln = sanitizeJsonRecordLineForBrief(currentVcInc[i], MAX_INCIDENT_DETAIL_CHARS)
            if (ln.isEmpty()) continue
            val b = ln.toByteArray(Charsets.UTF_8).size + 1
            if (incUsed + b > incBudget) break
            keptInc.add(ln)
            incUsed += b
        }
        keptInc.reverse()

        val legacyCap = maxLegacyIncidentLines.coerceIn(0, MAX_LEGACY_INCIDENT_BRIEF_LINES)
        val keptLegacy = ArrayList<String>(legacyCap)
        if (filterCurrentVersionCodeOnly && legacyCap > 0 && legacyVcInc.isNotEmpty()) {
            val legacyHeader = "LegacyInc(vc<$versionCode):"
            val headerBytes = legacyHeader.toByteArray(Charsets.UTF_8).size + 1
            if (incUsed + headerBytes < incBudget) {
                var legUsed = headerBytes
                for (i in legacyVcInc.indices.reversed()) {
                    if (keptLegacy.size >= legacyCap) break
                    val ln = sanitizeJsonRecordLineForBrief(legacyVcInc[i], MAX_INCIDENT_DETAIL_CHARS)
                    if (ln.isEmpty()) continue
                    val b = ln.toByteArray(Charsets.UTF_8).size + 1
                    if (incUsed + legUsed + b > incBudget) break
                    keptLegacy.add(ln)
                    legUsed += b
                }
                keptLegacy.reverse()
            }
        }

        if (keptInc.isEmpty() && keptLegacy.isEmpty()) {
            sb.appendLine("(no incident records)")
        } else {
            if (keptInc.isEmpty()) {
                sb.appendLine("(no current-version vc=$versionCode incident records)")
            } else {
                for (ln in keptInc) sb.appendLine(ln)
            }
            if (keptLegacy.isNotEmpty()) {
                sb.appendLine("LegacyInc(vc<$versionCode):")
                for (ln in keptLegacy) sb.appendLine(ln)
            }
        }

        sb.appendLine("--- [3/3 AFTER HEAL] ---")
        sb.appendLine("HealOut  : ${sanitizeZeroPiiV2(lastHealSummary, MAX_LINE_CHARS)}")
        sb.appendLine("RamShed  : ${sanitizeZeroPiiV2(ephemeralSummary, MAX_LINE_CHARS)}")
        sb.appendLine("Watchdog : ${sanitizeZeroPiiV2(watchdogLine, MAX_LINE_CHARS)}")
        sb.appendLine("Storage  : info=${stats.infoLines}L/${stats.infoBytes}B inc=${stats.incidentLines}L/${stats.incidentBytes}B ui=${stats.breadcrumbsBytes}B tot=${stats.totalBytes}B/64KB")

        val usedSoFar = sb.toString().toByteArray(Charsets.UTF_8).size
        val remaining = (limit - usedSoFar - 16).coerceAtLeast(0)
        if (remaining > 64 && infoLines.isNotEmpty()) {
            val keptInfo = ArrayList<String>(infoLines.size)
            var infoUsed = 0
            for (i in infoLines.indices.reversed()) {
                val ln = sanitizeJsonRecordLineForBrief(infoLines[i], MAX_INFO_DETAIL_CHARS)
                val b = ln.toByteArray(Charsets.UTF_8).size + 1
                if (infoUsed + b > remaining) break
                keptInfo.add(ln)
                infoUsed += b
            }
            keptInfo.reverse()
            for (ln in keptInfo) sb.appendLine(ln)
        }

        val full = sb.toString().trimEnd()
        val fullBytes = full.toByteArray(Charsets.UTF_8)
        return if (fullBytes.size <= limit) {
            full
        } else {
            String(fullBytes, 0, limit, Charsets.UTF_8)
        }
    }

    /**
     * JSON-aware Zero-PII sanitizer for brief export (V3.7.3 -> V3.7.5):
     * - Restricts PII regexes & length truncation strictly to message/detail fields (`d`, `ex`, `tag`, `ev`)
     *   BEFORE re-serialization so every JSONL line remains valid parseable JSON.
     * - Preserves ISO-8601 `ts` intact (never misclassifying `YYYY-MM-DD` as `[PHONE]`).
     */
    fun sanitizeJsonRecordLineForBrief(rawLine: String, maxDetailChars: Int = MAX_INFO_DETAIL_CHARS): String {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                val obj = JSONObject(trimmed)
                if (obj.has("d")) {
                    obj.put("d", sanitizeZeroPiiV2(obj.optString("d", ""), maxDetailChars))
                }
                if (obj.has("tag")) {
                    obj.put("tag", sanitizeAllowlistToken(obj.optString("tag", ""), 24, "LOG"))
                }
                if (obj.has("ev")) {
                    obj.put("ev", sanitizeAllowlistToken(obj.optString("ev", ""), 36, "EVENT"))
                }
                if (obj.has("ex")) {
                    obj.put("ex", sanitizeAllowlistToken(obj.optString("ex", ""), MAX_EXCEPTION_CLASS_CHARS, "None"))
                }
                if (obj.has("ts")) {
                    val rawTs = obj.optString("ts", "").trim()
                    val safeTs = if (REGEX_ISO_TS_STRICT.matches(rawTs) || rawTs.all { ch: Char -> ch in '0'..'9' }) {
                        rawTs
                    } else {
                        ""
                    }
                    if (safeTs.isNotEmpty()) obj.put("ts", safeTs) else obj.remove("ts")
                }
                val serialized = obj.toString()
                if (serialized.toByteArray(Charsets.UTF_8).size <= MAX_SNAPSHOT_BYTES) {
                    return serialized
                }
                if (obj.has("d")) {
                    obj.put("d", sanitizeZeroPiiV2(obj.optString("d", ""), 48))
                }
                return obj.toString()
            } catch (_: Throwable) {
                // Fall through to plain line sanitizer if input was not valid JSON
            }
        }
        return sanitizeZeroPiiV2(trimmed, MAX_LINE_CHARS)
    }

    /**
     * Layer 2 Zero-PII Sanitizer: strips URIs, local paths, emails, phones, IPs, JWT/Bearer tokens,
     * and Firebase UIDs, and enforces <= 140 chars/line by default while preserving ISO-8601 dates.
     */
    fun sanitizeZeroPiiV2(raw: String?, maxChars: Int = MAX_LINE_CHARS): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ').trim()
        s = REGEX_CONTENT_URI.replace(s, "[URI]")
        s = REGEX_FILE_URI.replace(s, "[URI]")
        s = REGEX_LOCAL_PATH.replace(s, "[PATH]")
        s = REGEX_EMAIL.replace(s, "[EMAIL]")
        s = REGEX_JWT.replace(s, "[JWT]")
        s = REGEX_AUTH_KV.replace(s, "[TOKEN]")
        s = REGEX_IPV6.replace(s, "[IP]")
        s = REGEX_IPV4.replace(s, "[IP]")
        s = REGEX_PHONE.replace(s) { match ->
            val candidate = match.value.trim()
            if (REGEX_ISO_DATE.matches(candidate)) match.value else "[PHONE]"
        }
        s = REGEX_FIREBASE_UID.replace(s) { match ->
            val tok = match.value
            val hasDigit = tok.any { ch: Char -> ch in '0'..'9' }
            val hasAlpha = tok.any { ch: Char -> ch in 'a'..'z' || ch in 'A'..'Z' }
            if (hasDigit && hasAlpha) "[UID]" else tok
        }
        val cap = maxChars.coerceIn(16, MAX_SNAPSHOT_BYTES)
        return s.take(cap)
    }

    fun allowMode(raw: String?): String {
        val norm = raw?.trim()?.lowercase(Locale.US).orEmpty()
        return if (norm in ALLOWED_MODES) norm else "unknown"
    }

    fun allowCodecHolder(raw: String?): String {
        val norm = raw?.trim().orEmpty()
        return if (norm in ALLOWED_CODEC_HOLDERS) norm else "OTHER"
    }

    fun allowThermal(raw: String?): String {
        val norm = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return if (norm in ALLOWED_THERMAL) norm else "UNKNOWN"
    }

    fun mapThermalStatusCode(status: Int): String = when (status) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        5 -> "EMERGENCY"
        6 -> "SHUTDOWN"
        else -> "UNKNOWN"
    }

    fun nextSeq(): Long = seqCounter.incrementAndGet()

    fun currentSeq(): Long = seqCounter.get()

    fun currentUptimeMs(): Long {
        return try {
            SystemClock.uptimeMillis()
        } catch (_: Throwable) {
            System.nanoTime() / 1_000_000L
        }
    }

    private fun resolveLastUpdateTimeMs(appCtx: Context): Long {
        return try {
            val pm = appCtx.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(appCtx.packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(appCtx.packageName, 0)
            }
            info.lastUpdateTime
        } catch (_: Throwable) {
            0L
        }
    }

    private fun sanitizeAllowlistToken(raw: String?, maxLen: Int, fallback: String): String {
        if (raw.isNullOrBlank()) return fallback
        val sb = StringBuilder(maxLen)
        for (ch in raw) {
            if (sb.length >= maxLen) break
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-' || ch == '.') {
                sb.append(ch)
            }
        }
        return if (sb.isEmpty()) fallback else sb.toString()
    }

    private fun sanitizeHexCode(raw: String?): String {
        val clean = sanitizeAllowlistToken(raw, 12, "0x0")
        return if (clean.startsWith("0x") || clean.startsWith("0X")) clean else "0x$clean"
    }

    private fun generateSessionId(): String {
        val rng = SecureRandom()
        val sb = StringBuilder(4)
        for (i in 0 until 4) {
            sb.append(SID_ALPHABET[rng.nextInt(SID_ALPHABET.length)])
        }
        return sb.toString()
    }

    private fun formatIsoUtcNow(): String {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            sdf.format(Date())
        } catch (_: Throwable) {
            System.currentTimeMillis().toString()
        }
    }
}
// EOF_VERIFIED: BlackboxV2Store.kt
