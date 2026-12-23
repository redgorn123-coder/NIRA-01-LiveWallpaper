package com.nira.livewallpaper

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Zero-Allocation 12-Step Enum UI Breadcrumb Ring Buffer (V3.5.5 / VC 26 — Dual-Blackbox V2).
 *
 * - Stores ONLY strict allowlisted state-changing Enum actions (0 free-text, 0 PII).
 * - In-RAM circular buffer uses primitive IntArray(12) + LongArray(12) (0 allocations on record()).
 * - Zero disk I/O on normal UI clicks; flushes compact JSON (<= 2 KB) ONLY on MainActivity.onPause()
 *   or incident capture so breadcrumbs survive background SIGKILL.
 * - Never uses MappedByteBuffer; swallows IOException safely on full/read-only storage.
 * - 100% R8-safe via explicit wireCode strings (no reliance on obfuscated Enum.name).
 */
object UiBreadcrumbTracker {
    const val MAX_STEPS = 12
    const val MAX_FILE_BYTES = 2 * 1024 // 2 KB hard cap
    const val FILE_NAME = "bb_breadcrumbs.json"

    enum class UiAction(val wireCode: String) {
        APP_LAUNCH("APP_LAUNCH"),
        TAB_THEMES("TAB_THEMES"),
        TAB_WIDGETS("TAB_WIDGETS"),
        TAB_VAULT("TAB_VAULT"),
        TAB_STORE("TAB_STORE"),
        MODE_25D("MODE_25D"),
        MODE_SHADER("MODE_SHADER"),
        MODE_VIDEO("MODE_VIDEO"),
        TOGGLE_CHAR("TOGGLE_CHAR"),
        TOGGLE_HUD("TOGGLE_HUD"),
        OPEN_CUSTOMIZE("OPEN_CUSTOMIZE"),
        APPLY_THEME_SET("APPLY_THEME_SET"),
        LAUNCH_PICKER("LAUNCH_PICKER"),
        PICK_VIDEO("PICK_VIDEO"),
        ENGINE_VISIBLE("ENGINE_VISIBLE"),
        ENGINE_HIDDEN("ENGINE_HIDDEN"),
        THERMAL_MITIGATE("THERMAL_MITIGATE"),
        RESCUE_TRIGGERED("RESCUE_TRIGGERED"),
        OPEN_ISSUE_V2("OPEN_ISSUE_V2"),
        QUICKFIX_VIVO_PERM("QUICKFIX_VIVO_PERM"),
        QUICKFIX_RESET_TIERC("QUICKFIX_RESET_TIERC"),
        DISMISS_RESCUE_BANNER("DISMISS_RESCUE_BANNER")
    }

    data class BreadcrumbEntry(
        val action: UiAction,
        val uptimeMs: Long
    ) {
        fun formatCompact(): String = "${action.wireCode}@${uptimeMs}"
    }

    private val ringLock = Any()
    private val actionsCache: Array<UiAction> = UiAction.values()
    private val actionOrdinals = IntArray(MAX_STEPS) { -1 }
    private val actionUptimes = LongArray(MAX_STEPS)
    private var writeHead = 0
    private var count = 0
    private var dirty = false

    @Volatile
    private var priorLoaded = false

    @Volatile
    private var priorSessionItems: List<String> = emptyList()

    @Volatile
    private var ioErrorCount: Int = 0

    fun record(action: UiAction, uptimeMs: Long = safeUptimeMs()) {
        synchronized(ringLock) {
            actionOrdinals[writeHead] = action.ordinal
            actionUptimes[writeHead] = uptimeMs
            writeHead = (writeHead + 1) % MAX_STEPS
            if (count < MAX_STEPS) {
                count++
            }
            dirty = true
        }
    }

    fun snapshotEntries(): List<BreadcrumbEntry> {
        synchronized(ringLock) {
            if (count == 0) return emptyList()
            val out = ArrayList<BreadcrumbEntry>(count)
            val start = if (count < MAX_STEPS) 0 else writeHead
            for (i in 0 until count) {
                val idx = (start + i) % MAX_STEPS
                val ord = actionOrdinals[idx]
                if (ord in actionsCache.indices) {
                    out.add(BreadcrumbEntry(actionsCache[ord], actionUptimes[idx]))
                }
            }
            return out
        }
    }

    fun getPriorSessionBreadcrumbs(): List<String> = priorSessionItems

    fun getIoErrorCount(): Int = ioErrorCount

    fun formatCurrentCompact(): String {
        val list = snapshotEntries()
        if (list.isEmpty()) return "(none)"
        val sb = StringBuilder(list.size * 20)
        for (i in list.indices) {
            if (i > 0) sb.append(" -> ")
            sb.append(list[i].formatCompact())
        }
        return sb.toString()
    }

    fun loadPriorSessionIfNeeded(context: Context) {
        if (priorLoaded) return
        val dir = BlackboxV2Store.resolveStorageDir(context)
        loadPriorSessionFromDir(dir)
    }

    fun loadPriorSessionFromDir(baseDir: File) {
        if (priorLoaded) return
        priorLoaded = true
        try {
            val f = File(baseDir, FILE_NAME)
            if (!f.isFile || f.length() <= 0L || f.length() > MAX_FILE_BYTES * 2L) return
            val raw = f.readText(Charsets.UTF_8)
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("items") ?: return
            val parsed = ArrayList<String>(arr.length().coerceAtMost(MAX_STEPS))
            val limit = arr.length().coerceAtMost(MAX_STEPS)
            for (i in 0 until limit) {
                val item = BlackboxV2Store.sanitizeZeroPiiV2(arr.optString(i, ""), 40)
                if (item.isNotEmpty()) {
                    parsed.add(item)
                }
            }
            priorSessionItems = parsed
        } catch (_: Throwable) {
            ioErrorCount++
        }
    }

    fun flush(context: Context, force: Boolean = false): Boolean {
        val dir = BlackboxV2Store.resolveStorageDir(context)
        return flushToDir(
            baseDir = dir,
            sid = BlackboxV2Store.processSessionId,
            vc = BuildConfig.VERSION_CODE,
            force = force
        )
    }

    fun flushToDir(baseDir: File, sid: String, vc: Int, force: Boolean = false): Boolean {
        val entries: List<BreadcrumbEntry>
        synchronized(ringLock) {
            if (!force && !dirty) return true
            if (count == 0) {
                dirty = false
                return true
            }
            entries = snapshotEntries()
            dirty = false
        }
        return try {
            if (!baseDir.exists()) {
                baseDir.mkdirs()
            }
            val arr = JSONArray()
            for (entry in entries) {
                arr.put(entry.formatCompact())
            }
            val payload = JSONObject().apply {
                put("vc", vc)
                put("sid", sid.take(4))
                put("n", entries.size)
                put("items", arr)
            }.toString()

            var bytes = payload.toByteArray(Charsets.UTF_8)
            if (bytes.size > MAX_FILE_BYTES) {
                val trimmedArr = JSONArray()
                for (entry in entries.takeLast(8)) {
                    trimmedArr.put(entry.action.wireCode)
                }
                val compact = JSONObject().apply {
                    put("vc", vc)
                    put("sid", sid.take(4))
                    put("n", trimmedArr.length())
                    put("items", trimmedArr)
                }.toString()
                bytes = compact.toByteArray(Charsets.UTF_8)
            }
            if (bytes.size > MAX_FILE_BYTES) {
                bytes = bytes.copyOf(MAX_FILE_BYTES)
            }

            val target = File(baseDir, FILE_NAME)
            val tmp = File(baseDir, "$FILE_NAME.tmp")
            FileOutputStream(tmp, false).use { fos ->
                fos.write(bytes)
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Throwable) {
                }
            }
            if (!tmp.renameTo(target)) {
                FileOutputStream(target, false).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                tmp.delete()
            }
            true
        } catch (_: Throwable) {
            ioErrorCount++
            false
        }
    }

    fun resetForTest() {
        synchronized(ringLock) {
            for (i in 0 until MAX_STEPS) {
                actionOrdinals[i] = -1
                actionUptimes[i] = 0L
            }
            writeHead = 0
            count = 0
            dirty = false
        }
        priorLoaded = false
        priorSessionItems = emptyList()
        ioErrorCount = 0
    }

    private fun safeUptimeMs(): Long {
        return try {
            SystemClock.uptimeMillis()
        } catch (_: Throwable) {
            System.nanoTime() / 1_000_000L
        }
    }
}
// EOF_VERIFIED: UiBreadcrumbTracker.kt
