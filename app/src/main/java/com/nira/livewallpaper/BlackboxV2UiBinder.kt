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
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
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
 * Dual-Blackbox V2 Diagnostics, Tier 2 Quick Fix & 3-Stage AI Debug Brief UI Binder (V3.5.5 / VC 26 — MainActivity Only).
 *
 * - Keeps locked ManualIssueReporter.kt (#14) 100% untouched.
 * - Provides 1-Tap Zero-PII 3-Stage AI Debug Brief preview (Before -> Incident -> After Heal, <= 16 KB).
 * - Provides Tier 2 User-Guided Quick Fix buttons (explicit user tap required):
 *     1) vivo / OEM Home Shortcut & Background Permission shortcut
 *     2) Reset Tier C volatile render state only (Tier A Account/Billing & Tier B nira_vault/Smart Dock 100% safe)
 * - Supports BOTH Opt-In Firebase Crashlytics Non-Fatal (60s cooldown) AND Offline Copy / Android Share.
 */
object BlackboxV2UiBinder {
    private const val SEND_COOLDOWN_MS = 60_000L
    private const val MAX_USER_NOTE_CHARS = 300

    private val CATEGORIES: List<Pair<String, String>> = listOf(
        "auto_rescue" to "ระบบกู้คืนอัตโนมัติ / จอดำ (Emergency Medic)",
        "codec_video_oes" to "วิดีโอพื้นหลัง / Hybrid GL (NIRA-CODEC-01)",
        "smart_dock_widget" to "วิดเจ็ต Smart Dock / ทางลัดไอคอน",
        "thermal_lag" to "เครื่องร้อน / กระตุก (NIRA-THM-04)",
        "other" to "อื่นๆ"
    )

    @Volatile
    private var lastSentUptimeMs: Long = 0L

    fun showV2DiagnosticsDialog(
        activity: Activity,
        defaultCategoryKey: String = "auto_rescue",
        enginePath: String,
        fpsMode: String,
        dispMaxHz: Int,
        onTierCResetDone: () -> Unit
    ) {
        UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.OPEN_ISSUE_V2)
        val density = activity.resources.displayMetrics.density
        val pad16 = (16f * density).toInt()
        val pad10 = (10f * density).toInt()
        val pad8 = (8f * density).toInt()
        val pad4 = (4f * density).toInt()

        val rootScroll = ScrollView(activity)
        val bodyLayout = LinearLayout(activity)
        bodyLayout.orientation = LinearLayout.VERTICAL
        bodyLayout.setPadding(pad16, pad10, pad16, pad8)

        val introLabel = TextView(activity)
        introLabel.text = "Dual-Blackbox V2 (Zero-PII <= 16 KB): สรุป 3 ขั้นตอน (Before -> Incident -> After Heal) ไม่มีอีเมล ชื่อไฟล์สื่อ หรือข้อมูลส่วนตัว"
        introLabel.textSize = 12f
        introLabel.setPadding(0, 0, 0, pad8)
        bodyLayout.addView(introLabel)

        // --- Tier 2 User-Guided Quick Fix Section (Explicit User Tap Only) ---
        val quickFixTitle = TextView(activity)
        quickFixTitle.text = "⚡ Tier 2 Quick Fix (แก้ด่วนด้วยตัวเอง — ข้อมูลบัญชี & คลังสื่ออยู่ครบ 100%):"
        quickFixTitle.textSize = 12f
        quickFixTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        quickFixTitle.setPadding(0, pad4, 0, pad4)
        bodyLayout.addView(quickFixTitle)

        val btnVivoPerm = Button(activity)
        val isVivo = HomeShortcutPinHelper.isVivoDevice()
        btnVivoPerm.text = if (isVivo) {
            "🔓 เปิดสิทธิ์ทางลัดหน้าจอ & พื้นหลัง (vivo OriginOS / FuntouchOS)"
        } else {
            "🔓 เปิดสิทธิ์ทางลัดหน้าจอ & แบตเตอรี่ (App Settings)"
        }
        btnVivoPerm.isAllCaps = false
        btnVivoPerm.textSize = 11.5f
        btnVivoPerm.setOnClickListener {
            UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.QUICKFIX_VIVO_PERM)
            openAppPermissionSettings(activity)
        }
        bodyLayout.addView(btnVivoPerm)

        val btnResetTierC = Button(activity)
        btnResetTierC.text = "🛡️ รีเซ็ตเฉพาะโหมดแสดงผล Tier C -> 2.5D (ไม่ลบวิดีโอ/คลัง/บัญชี)"
        btnResetTierC.isAllCaps = false
        btnResetTierC.textSize = 11.5f
        btnResetTierC.setOnClickListener {
            val ok = EmergencyMedicV2.resetTierCOnlyByUser(activity)
            if (ok) {
                Toast.makeText(
                    activity,
                    "รีเซ็ตเฉพาะ Tier C กลับสู่ 2.5D CyberLab เรียบร้อย (บัญชี & nira_vault อยู่ครบ)",
                    Toast.LENGTH_LONG
                ).show()
                onTierCResetDone()
            } else {
                Toast.makeText(activity, "ไม่สามารถรีเซ็ต Tier C ได้ในขณะนี้", Toast.LENGTH_SHORT).show()
            }
        }
        bodyLayout.addView(btnResetTierC)

        // --- Category Selection ---
        val catTitle = TextView(activity)
        catTitle.text = "1) เลือกหมวดปัญหา:"
        catTitle.textSize = 12.5f
        catTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        catTitle.setPadding(0, pad8, 0, pad4)
        bodyLayout.addView(catTitle)

        val catGroup = RadioGroup(activity)
        catGroup.orientation = RadioGroup.VERTICAL
        var selectedKey = defaultCategoryKey
        val hasMatch = CATEGORIES.any { pair -> pair.first == defaultCategoryKey }
        for (idx in CATEGORIES.indices) {
            val key = CATEGORIES[idx].first
            val label = CATEGORIES[idx].second
            val rb = RadioButton(activity)
            rb.id = View.generateViewId()
            rb.text = label
            rb.textSize = 12f
            rb.isChecked = (key == defaultCategoryKey) || (idx == 0 && !hasMatch)
            rb.setOnClickListener { selectedKey = key }
            catGroup.addView(rb)
        }
        bodyLayout.addView(catGroup)

        // --- Optional Note ---
        val noteTitle = TextView(activity)
        noteTitle.text = "2) รายละเอียดเพิ่มเติมสั้นๆ (ไม่บังคับ, <= 300 อักษร):"
        noteTitle.textSize = 12.5f
        noteTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        noteTitle.setPadding(0, pad4, 0, pad4)
        bodyLayout.addView(noteTitle)

        val noteEdit = EditText(activity)
        noteEdit.hint = "เช่น กดสลับโหมดวิดีโอแล้วเด้งกลับ 2.5D..."
        noteEdit.textSize = 12f
        noteEdit.minLines = 2
        noteEdit.maxLines = 4
        noteEdit.filters = arrayOf(InputFilter.LengthFilter(MAX_USER_NOTE_CHARS))
        val noteLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        noteLp.bottomMargin = pad8
        noteEdit.layoutParams = noteLp
        bodyLayout.addView(noteEdit)

        // --- 3-Stage AI Debug Brief Zero-PII Preview ---
        val previewBox = TextView(activity)
        previewBox.textSize = 9.8f
        previewBox.typeface = Typeface.MONOSPACE
        previewBox.visibility = View.GONE
        previewBox.setPadding(pad8, pad8, pad8, pad8)
        previewBox.setBackgroundColor(0x22000000)

        val btnPreview = Button(activity)
        btnPreview.text = "👁️ ดูตัวอย่าง 3-Stage AI Debug Brief (Zero-PII <= 16 KB)"
        btnPreview.isAllCaps = false
        btnPreview.textSize = 11.5f
        btnPreview.setOnClickListener {
            if (previewBox.visibility == View.VISIBLE) {
                previewBox.visibility = View.GONE
            } else {
                val cleanNote = BlackboxV2Store.sanitizeZeroPiiV2(noteEdit.text?.toString(), MAX_USER_NOTE_CHARS)
                previewBox.text = BlackboxV2Store.buildThreeStageBrief(
                    context = activity,
                    categoryKey = selectedKey,
                    userNote = cleanNote,
                    enginePath = enginePath,
                    fpsMode = fpsMode,
                    dispMaxHz = dispMaxHz
                )
                previewBox.visibility = View.VISIBLE
            }
        }
        bodyLayout.addView(btnPreview)
        bodyLayout.addView(previewBox)

        rootScroll.addView(bodyLayout)

        val dlg = AlertDialog.Builder(activity)
            .setTitle("🛠️ Dual-Blackbox V2 & Emergency Medic")
            .setView(rootScroll)
            .setNeutralButton("📋 คัดลอก / แชร์ (ออฟไลน์)", null)
            .setNegativeButton("ปิด", null)
            .setPositiveButton("📤 ส่งรายงาน (Opt-In)", null)
            .create()

        dlg.setOnShowListener {
            val btnSend = dlg.getButton(AlertDialog.BUTTON_POSITIVE)
            val btnOffline = dlg.getButton(AlertDialog.BUTTON_NEUTRAL)

            btnSend.setOnClickListener {
                val now = SystemClock.uptimeMillis()
                val elapsed = now - lastSentUptimeMs
                if (lastSentUptimeMs != 0L && elapsed < SEND_COOLDOWN_MS) {
                    val waitSec = ((SEND_COOLDOWN_MS - elapsed) / 1000L).coerceAtLeast(1L)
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
                        "ไม่มีอินเทอร์เน็ต — กรุณากด 'คัดลอก / แชร์ (ออฟไลน์)' แทนครับ",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                val safeNote = BlackboxV2Store.sanitizeZeroPiiV2(noteEdit.text?.toString(), MAX_USER_NOTE_CHARS)
                val briefPayload = BlackboxV2Store.buildThreeStageBrief(
                    context = activity,
                    categoryKey = selectedKey,
                    userNote = safeNote,
                    enginePath = enginePath,
                    fpsMode = fpsMode,
                    dispMaxHz = dispMaxHz
                )
                val sent = CrashTelemetry.submitOptInUserIssueReport(
                    context = activity,
                    category = selectedKey,
                    sanitizedUserNote = safeNote,
                    enginePath = enginePath,
                    fpsMode = fpsMode,
                    dispMaxHz = dispMaxHz,
                    sanitizedBlackboxPayload = briefPayload
                )
                if (sent) {
                    lastSentUptimeMs = now
                    BlackboxV2Store.recordInfo(activity, "IssueV2", "OPT_IN_BRIEF_SENT", "cat=$selectedKey")
                    Toast.makeText(
                        activity,
                        "ส่ง 3-Stage AI Debug Brief (Zero-PII) เรียบร้อยแล้ว ขอบคุณครับ",
                        Toast.LENGTH_LONG
                    ).show()
                    dlg.dismiss()
                } else {
                    Toast.makeText(
                        activity,
                        "Crashlytics ไม่พร้อมใช้งานในบิลด์นี้ — กรุณาใช้ 'คัดลอก / แชร์ (ออฟไลน์)' แทน",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            btnOffline.setOnClickListener {
                val safeNote = BlackboxV2Store.sanitizeZeroPiiV2(noteEdit.text?.toString(), MAX_USER_NOTE_CHARS)
                val briefPayload = BlackboxV2Store.buildThreeStageBrief(
                    context = activity,
                    categoryKey = selectedKey,
                    userNote = safeNote,
                    enginePath = enginePath,
                    fpsMode = fpsMode,
                    dispMaxHz = dispMaxHz
                )
                copyAndShareOffline(activity, briefPayload)
                dlg.dismiss()
            }
        }
        dlg.show()
    }

    private fun openAppPermissionSettings(activity: Activity) {
        try {
            val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            detailsIntent.data = Uri.fromParts("package", activity.packageName, null)
            activity.startActivity(detailsIntent)
        } catch (_: Throwable) {
            Toast.makeText(activity, "ไม่สามารถเปิดหน้าตั้งค่าสิทธิ์แอปได้", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyAndShareOffline(activity: Activity, reportText: String) {
        try {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("NIRA Dual-Blackbox V2 Brief (Zero-PII)", reportText))
            Toast.makeText(activity, "คัดลอก 3-Stage Debug Brief (Zero-PII) ลงคลิปบอร์ดแล้ว", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
        try {
            val shareActionIntent = Intent(Intent.ACTION_SEND)
            shareActionIntent.type = "text/plain"
            shareActionIntent.putExtra(Intent.EXTRA_SUBJECT, "NIRA Dual-Blackbox V2 Brief (V${BuildConfig.VERSION_NAME})")
            shareActionIntent.putExtra(Intent.EXTRA_TEXT, reportText)
            activity.startActivity(Intent.createChooser(shareActionIntent, "แชร์รายงานปัญหา (Zero-PII)"))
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
// EOF_VERIFIED: BlackboxV2UiBinder.kt
