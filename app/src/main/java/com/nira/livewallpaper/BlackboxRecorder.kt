package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 100% Offline Local Blackbox Flight Recorder (V3.3.1 / VC 15).
 * - Safe to invoke from BOTH NiraWallpaperService (100% offline) and MainActivity.
 * - Writes NDJSON records to filesDir/nira_blackbox.jsonl on a dedicated Background I/O Thread (Zero Main-Thread Disk I/O).
 * - Enforces Ring Buffer cap: <= 50 entries AND <= 64 KB (65,536 bytes) at all times.
 * - Mandatory sanitizeZeroPii(): strips content/file URIs, storage paths, emails, phone numbers, IPs & raw UIDs.
 */
object BlackboxRecorder {
    const val BLACKBOX_FILE_NAME = "nira_blackbox.jsonl"
    const val MAX_ENTRIES = 50
    const val MAX_FILE_BYTES = 64 * 1024 // 64 KB hard ring-buffer cap
    const val MAX_REPORT_BYTES = 16 * 1024 // 16 KB max export payload

    private val ioLock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable: Runnable ->
        Thread(runnable, "NiraBlackboxIO").apply { isDaemon = true }
    }

    private val REGEX_CONTENT_URI = Regex("content://[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_FILE_URI = Regex("file://[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_LOCAL_PATH = Regex("(?:/storage|/sdcard|/data/user|/data/data|/mnt)/[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val REGEX_IPV4 = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
    private val REGEX_PHONE = Regex("(?:\\+?\\d[\\d\\s-]{8,14}\\d)")
    private val REGEX_UID_TOKEN = Regex("\\b(?:uid|user_id|token|bearer)[=:\\s]+[A-Za-z0-9_\\-]{8,}\\b", RegexOption.IGNORE_CASE)
    private val REGEX_FIREBASE_UID = Regex("\\b[A-Za-z0-9]{24,36}\\b")

    data class BlackboxStats(
        val entryCount: Int,
        val fileBytes: Long
    )

    fun sanitizeZeroPii(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.replace('\r', ' ').replace('\n', ' ').trim()
        s = REGEX_CONTENT_URI.replace(s, "[LOCAL_MEDIA_URI]")
        s = REGEX_FILE_URI.replace(s, "[LOCAL_MEDIA_URI]")
        s = REGEX_LOCAL_PATH.replace(s, "[LOCAL_MEDIA_URI]")
        s = REGEX_EMAIL.replace(s, "[REDACTED]")
        s = REGEX_IPV4.replace(s, "[REDACTED]")
        s = REGEX_UID_TOKEN.replace(s, "[REDACTED]")
        s = REGEX_PHONE.replace(s, "[REDACTED]")
        s = REGEX_FIREBASE_UID.replace(s) { match ->
            val token = match.value
            val hasDigit = token.any { ch: Char -> ch in '0'..'9' }
            val hasAlpha = token.any { ch: Char -> ch in 'a'..'z' || ch in 'A'..'Z' }
            if (hasDigit && hasAlpha) "[REDACTED]" else token
        }
        return s.take(360)
    }

    fun recordEvent(
        context: Context,
        tag: String,
        event: String,
        enginePath: String = "",
        fpsMode: String = "",
        thermal: String = "",
        lkgRollback: Boolean = false,
        throwable: Throwable? = null,
        detail: String = ""
    ) {
        val appCtx = context.applicationContext
        val ts = formatIsoUtcNow()
        val memMb = computeUsedHeapMb()
        val errClass = throwable?.javaClass?.simpleName.orEmpty()
        val rawErrMsg = buildString {
            if (detail.isNotBlank()) append(detail)
            val tMsg = throwable?.message
            if (!tMsg.isNullOrBlank()) {
                if (isNotEmpty()) append(" | ")
                append(tMsg)
            }
        }
        val sanitizedMsg = sanitizeZeroPii(rawErrMsg)
        val topFrame = extractTopSafeStackFrame(throwable)

        val safeTag = sanitizeZeroPii(tag).take(32)
        val safeEvent = sanitizeZeroPii(event).take(48)
        val safePath = sanitizeZeroPii(enginePath).take(36)
        val safeFps = sanitizeZeroPii(fpsMode).take(24)
        val safeThermal = sanitizeZeroPii(thermal).take(24)

        try {
            BlackboxV2Store.ingestLegacyEvent(appCtx, safeTag, safeEvent, safePath, safeFps, safeThermal, lkgRollback, errClass, sanitizedMsg, topFrame)
        } catch (_: Throwable) {
        }

        ioExecutor.execute {
            appendRecordInternal(
                appCtx = appCtx,
                ts = ts,
                tag = safeTag,
                event = safeEvent,
                enginePath = safePath,
                fpsMode = safeFps,
                thermal = safeThermal,
                memMb = memMb,
                lkgRollback = lkgRollback,
                errorClass = errClass,
                errorMsgSanitized = sanitizedMsg,
                topStackFrame = topFrame
            )
        }
    }

    fun getStats(context: Context): BlackboxStats {
        val file = File(context.applicationContext.filesDir, BLACKBOX_FILE_NAME)
        synchronized(ioLock) {
            if (!file.isFile) return BlackboxStats(0, 0L)
            return try {
                val lines = file.readLines(Charsets.UTF_8).filter { line: String -> line.isNotBlank() }
                BlackboxStats(lines.size, file.length())
            } catch (_: Throwable) {
                BlackboxStats(0, 0L)
            }
        }
    }

    fun readRecentSanitizedLines(context: Context, maxLines: Int = MAX_ENTRIES): List<String> {
        val file = File(context.applicationContext.filesDir, BLACKBOX_FILE_NAME)
        synchronized(ioLock) {
            if (!file.isFile) return emptyList()
            return try {
                val all = file.readLines(Charsets.UTF_8).filter { line: String -> line.isNotBlank() }
                all.takeLast(maxLines.coerceIn(1, MAX_ENTRIES))
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    fun buildBoundedPreviewPayload(context: Context, maxBytes: Int = MAX_REPORT_BYTES): String {
        val lines = readRecentSanitizedLines(context, MAX_ENTRIES)
        if (lines.isEmpty()) return "(no blackbox events recorded yet)"
        val sb = StringBuilder()
        val limit = maxBytes.coerceIn(1024, MAX_REPORT_BYTES)
        val kept = ArrayList<String>(lines.size)
        var used = 0
        for (i in lines.indices.reversed()) {
            val ln = sanitizeZeroPii(lines[i])
            val bytesLen = ln.toByteArray(Charsets.UTF_8).size + 1
            if (used + bytesLen > limit) break
            kept.add(ln)
            used += bytesLen
        }
        kept.reverse()
        for (ln in kept) {
            sb.appendLine(ln)
        }
        return sb.toString().trimEnd()
    }

    private fun appendRecordInternal(
        appCtx: Context,
        ts: String,
        tag: String,
        event: String,
        enginePath: String,
        fpsMode: String,
        thermal: String,
        memMb: Int,
        lkgRollback: Boolean,
        errorClass: String,
        errorMsgSanitized: String,
        topStackFrame: String
    ) {
        synchronized(ioLock) {
            try {
                val file = File(appCtx.filesDir, BLACKBOX_FILE_NAME)
                val obj = JSONObject().apply {
                    put("ts", ts)
                    put("tag", tag)
                    put("event", event)
                    if (enginePath.isNotEmpty()) put("enginePath", enginePath)
                    if (fpsMode.isNotEmpty()) put("fpsMode", fpsMode)
                    if (thermal.isNotEmpty()) put("thermal", thermal)
                    put("memMb", memMb)
                    put("lkgRollback", lkgRollback)
                    if (errorClass.isNotEmpty()) put("errorClass", errorClass)
                    if (errorMsgSanitized.isNotEmpty()) put("errorMsgSanitized", errorMsgSanitized)
                    if (topStackFrame.isNotEmpty()) put("topStackFrame", topStackFrame)
                }
                val newLine = obj.toString()

                val existing = if (file.isFile) {
                    try {
                        file.readLines(Charsets.UTF_8).filter { line: String -> line.isNotBlank() }.toMutableList()
                    } catch (_: Throwable) {
                        mutableListOf()
                    }
                } else {
                    mutableListOf()
                }
                existing.add(newLine)
                while (existing.size > MAX_ENTRIES) {
                    existing.removeAt(0)
                }

                var joined = existing.joinToString("\n", postfix = "\n")
                while (existing.size > 1 && joined.toByteArray(Charsets.UTF_8).size > MAX_FILE_BYTES) {
                    existing.removeAt(0)
                    joined = existing.joinToString("\n", postfix = "\n")
                }

                val tmp = File(appCtx.filesDir, "$BLACKBOX_FILE_NAME.tmp")
                tmp.writeText(joined, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(joined, Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun extractTopSafeStackFrame(throwable: Throwable?): String {
        if (throwable == null) return ""
        val frames = throwable.stackTrace ?: return ""
        val appFrame = frames.firstOrNull { st: StackTraceElement ->
            st.className.startsWith("com.nira.livewallpaper")
        } ?: frames.firstOrNull() ?: return ""
        val raw = "${appFrame.className.substringAfterLast('.')}.${appFrame.methodName}:${appFrame.lineNumber}"
        return sanitizeZeroPii(raw).take(96)
    }

    private fun computeUsedHeapMb(): Int {
        return try {
            val rt = Runtime.getRuntime()
            val usedBytes = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
            (usedBytes / (1024L * 1024L)).toInt()
        } catch (_: Throwable) {
            0
        }
    }

    private fun formatIsoUtcNow(): String {
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        } catch (_: Throwable) {
            System.currentTimeMillis().toString()
        }
    }
}
// EOF_VERIFIED: BlackboxRecorder.kt
