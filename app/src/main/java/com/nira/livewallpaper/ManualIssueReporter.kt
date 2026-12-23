package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.text.InputFilter
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * 100% Opt-In Manual Issue Reporter (V3.3.1 / VC 15 — MainActivity Only).
 * - Strictly user-triggered via "รายงานปัญหาการใช้งาน" or Safe-Mode Recovery Banner.
 * - Zero background auto-uploads, Zero embedded Telegram tokens or webhook URLs.
 * - Works for BOTH Guest Mode and Google Sign-In via Firebase Crashlytics Non-Fatal
 *   (UserReportedIssueException + Custom Keys + <= 16 KB Zero-PII Blackbox + sendUnsentReports()).
 * - Enforces 60-second cooldown and provides offline Copy / Android Share fallback.
 */
object ManualIssueReporter {
    private const val COOLDOWN_MS = 60_000L
    private const val MAX_USER_NOTE_CHARS = 300

    private val CATEGORIES: List<Pair<String, String>> = listOf(
        "crash_black_screen" to "แอปเด้ง / จอดำ",
        "hybrid_gl_3layer" to "โหมดซ้อน 3 เลเยอร์ (Hybrid GL)",
        "smart_dock_widget" to "วิดเจ็ต Smart Dock",
        "thermal_lag" to "เครื่องร้อน / กระตุก",
        "other" to "อื่นๆ"
    )

    @Volatile
    private var lastSentUptimeMs: Long = 0L

    fun showOptInReportDialog(
        activity: Activity,
        defaultCategoryKey: String = "crash_black_screen",
        enginePath: String,
        fpsMode: String,
        dispMaxHz: Int
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val rootScroll = ScrollView(activity)
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }

        body.addView(TextView(activity).apply {
            text = "ส่งข้อมูลทางเทคนิคปลอดข้อมูลส่วนตัว (Zero-PII <= 16 KB) ให้ผู้พัฒนาแก้ไขได้ตรงจุด — ไม่ส่งอีเมล ชื่อบัญชี หรือชื่อไฟล์สื่อส่วนตัว"
            textSize = 12f
            setPadding(0, 0, 0, dp(8))
        })

        body.addView(TextView(activity).apply {
            text = "1) เลือกหมวดปัญหา:"
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })

        val radioGroup = RadioGroup(activity).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        var selectedKey = defaultCategoryKey
        for ((idx, pair) in CATEGORIES.withIndex()) {
            val (key, label) = pair
            val rb = RadioButton(activity).apply {
                id = View.generateViewId()
                text = label
                textSize = 12.5f
                isChecked = (key == defaultCategoryKey) || (idx == 0 && CATEGORIES.none { it.first == defaultCategoryKey })
                setOnClickListener { selectedKey = key }
            }
            radioGroup.addView(rb)
        }
        body.addView(radioGroup)

        body.addView(TextView(activity).apply {
            text = "2) รายละเอียดเพิ่มเติมสั้นๆ (ไม่บังคับ, สูงสุด 300 อักษร):"
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })

        val noteInput = EditText(activity).apply {
            hint = "เช่น เปิดโหมดซ้อนวิดีโอ + ตัวละครแล้วค้าง..."
            textSize = 12.5f
            minLines = 2
            maxLines = 4
            filters = arrayOf(InputFilter.LengthFilter(MAX_USER_NOTE_CHARS))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        body.addView(noteInput)

        val previewText = TextView(activity).apply {
            textSize = 10f
            typeface = Typeface.MONOSPACE
            visibility = View.GONE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(0x22000000)
        }

        val btnTogglePreview = Button(activity).apply {
            text = "👁️ ดูตัวอย่างข้อมูลกล่องดำก่อนส่ง (Zero-PII)"
            isAllCaps = false
            textSize = 11.5f
            setOnClickListener {
                if (previewText.visibility == View.VISIBLE) {
                    previewText.visibility = View.GONE
                } else {
                    val noteSanitized = BlackboxRecorder.sanitizeZeroPii(noteInput.text?.toString())
                    previewText.text = buildFullSanitizedReportText(
                        context = activity,
                        categoryKey = selectedKey,
                        userNote = noteSanitized,
                        enginePath = enginePath,
                        fpsMode = fpsMode,
                        dispMaxHz = dispMaxHz
                    )
                    previewText.visibility = View.VISIBLE
                }
            }
        }
        body.addView(btnTogglePreview)
        body.addView(previewText)

        rootScroll.addView(body)

        val dialog = AlertDialog.Builder(activity)
            .setTitle("🛠️ รายงานปัญหาการใช้งาน (Opt-In)")
            .setView(rootScroll)
            .setNeutralButton("📋 คัดลอก / แชร์ (ออฟไลน์)", null)
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("📤 ส่งรายงานปัญหา", null)
            .create()

        dialog.setOnShowListener {
            val btnSend = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            val btnOffline = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)

            btnSend.setOnClickListener {
                val now = SystemClock.uptimeMillis()
                val elapsed = now - lastSentUptimeMs
                if (lastSentUptimeMs != 0L && elapsed < COOLDOWN_MS) {
                    val waitSec = ((COOLDOWN_MS - elapsed) / 1000L).coerceAtLeast(1L)
                    Toast.makeText(
                        activity,
                        "กรุณารออีก $waitSec วินาทีก่อนส่งรายงานรอบถัดไป (Cooldown 60 วิ)",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }

                if (!isNetworkAvailable(activity)) {
                    Toast.makeText(
                        activity,
                        "ไม่มีอินเทอร์เน็ต — กรุณากดปุ่ม 'คัดลอก / แชร์ (ออฟไลน์)' แทนครับ",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                val safeNote = BlackboxRecorder.sanitizeZeroPii(noteInput.text?.toString()).take(MAX_USER_NOTE_CHARS)
                val blackboxPayload = BlackboxRecorder.buildBoundedPreviewPayload(activity, BlackboxRecorder.MAX_REPORT_BYTES)
                val sent = CrashTelemetry.submitOptInUserIssueReport(
                    context = activity,
                    category = selectedKey,
                    sanitizedUserNote = safeNote,
                    enginePath = enginePath,
                    fpsMode = fpsMode,
                    dispMaxHz = dispMaxHz,
                    sanitizedBlackboxPayload = blackboxPayload
                )
                if (sent) {
                    lastSentUptimeMs = now
                    BlackboxRecorder.recordEvent(
                        context = activity,
                        tag = "IssueReporter",
                        event = "OPT_IN_REPORT_SENT",
                        enginePath = enginePath,
                        fpsMode = fpsMode,
                        detail = "cat=$selectedKey"
                    )
                    Toast.makeText(
                        activity,
                        "ส่งรายงานปัญหา (Zero-PII) ถึงผู้พัฒนาเรียบร้อยแล้ว ขอบคุณครับ",
                        Toast.LENGTH_LONG
                    ).show()
                    dialog.dismiss()
                } else {
                    Toast.makeText(
                        activity,
                        "Crashlytics ไม่พร้อมใช้งานในบิลด์นี้ — กรุณาใช้ปุ่ม 'คัดลอก / แชร์ (ออฟไลน์)' แทน",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            btnOffline.setOnClickListener {
                val safeNote = BlackboxRecorder.sanitizeZeroPii(noteInput.text?.toString()).take(MAX_USER_NOTE_CHARS)
                val fullText = buildFullSanitizedReportText(
                    context = activity,
                    categoryKey = selectedKey,
                    userNote = safeNote,
                    enginePath = enginePath,
                    fpsMode = fpsMode,
                    dispMaxHz = dispMaxHz
                )
                copyAndShareOffline(activity, fullText)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    fun buildFullSanitizedReportText(
        context: Context,
        categoryKey: String,
        userNote: String,
        enginePath: String,
        fpsMode: String,
        dispMaxHz: Int
    ): String {
        val exitSnap = ExitForensicsCollector.getLastSnapshot(context)
        val bbStats = BlackboxRecorder.getStats(context)
        val header = buildString {
            appendLine("=== NIRA 01 Live Wallpaper Opt-In Issue Report (Zero-PII) ===")
            appendLine("Version   : ${BuildConfig.VERSION_NAME} (VC ${BuildConfig.VERSION_CODE}) | Flavor=${BuildConfig.ENGINE_FLAVOR}")
            appendLine("DeviceAPI : Android API ${Build.VERSION.SDK_INT} | DispMax=${dispMaxHz}Hz")
            appendLine("Category  : ${BlackboxRecorder.sanitizeZeroPii(categoryKey)}")
            appendLine("Engine    : ${BlackboxRecorder.sanitizeZeroPii(enginePath)} | FPS=$fpsMode")
            appendLine("Watchdog  : LKG=${SafeModeStateGuard.getStatusBadge(context)} | Breaker=${MediaCodecLeaseGuard.getBreakerStatusLabel()}")
            appendLine("LastExit  : ${exitSnap.reasonName} (PSS=${exitSnap.pssKb / 1024L}MB, RSS=${exitSnap.rssKb / 1024L}MB)")
            if (userNote.isNotBlank()) {
                appendLine("UserNote  : ${BlackboxRecorder.sanitizeZeroPii(userNote).take(MAX_USER_NOTE_CHARS)}")
            }
            appendLine("--- Blackbox Ring Buffer (${bbStats.entryCount} entries, ${bbStats.fileBytes} B) ---")
        }
        val headerBytes = header.toByteArray(Charsets.UTF_8).size
        val remaining = (BlackboxRecorder.MAX_REPORT_BYTES - headerBytes - 32).coerceAtLeast(1024)
        val bbBody = BlackboxRecorder.buildBoundedPreviewPayload(context, remaining)
        return (header + bbBody).take(BlackboxRecorder.MAX_REPORT_BYTES)
    }

    private fun copyAndShareOffline(activity: Activity, reportText: String) {
        try {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("NIRA Issue Report (Zero-PII)", reportText))
            Toast.makeText(activity, "คัดลอกรายงานกล่องดำ Zero-PII ลงคลิปบอร์ดแล้ว", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
        try {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "NIRA 01 Live Wallpaper Issue Report (V${BuildConfig.VERSION_NAME})")
                putExtra(Intent.EXTRA_TEXT, reportText)
            }
            activity.startActivity(Intent.createChooser(shareIntent, "แชร์รายงานปัญหา (Zero-PII)"))
        } catch (_: Throwable) {
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }
}
// EOF_VERIFIED: ManualIssueReporter.kt
