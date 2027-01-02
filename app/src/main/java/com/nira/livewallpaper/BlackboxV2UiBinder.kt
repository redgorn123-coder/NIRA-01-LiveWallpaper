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

    private val CATEGORY_RES_IDS: List<Pair<String, Int>> = listOf(
        "auto_rescue" to R.string.bbv2_cat_auto_rescue,
        "codec_video_oes" to R.string.bbv2_cat_codec_video,
        "smart_dock_widget" to R.string.bbv2_cat_smart_dock,
        "thermal_lag" to R.string.bbv2_cat_thermal_lag,
        "other" to R.string.bbv2_cat_other
    )

    @Volatile
    private var lastSentUptimeMs: Long = 0L

    fun showV2DiagnosticsDialog(
        activity: Activity,
        defaultCategoryKey: String = "auto_rescue",
        enginePath: String,
        fpsMode: String,
        dispMaxHz: Int,
        onTierCResetDone: () -> Unit,
        onBannerAcknowledged: (() -> Unit)? = null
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
        introLabel.text = activity.getString(R.string.bbv2_intro)
        introLabel.textSize = 12f
        introLabel.setPadding(0, 0, 0, pad8)
        bodyLayout.addView(introLabel)

        // --- Tier 2 User-Guided Quick Fix Section (Explicit User Tap Only) ---
        val quickFixTitle = TextView(activity)
        quickFixTitle.text = activity.getString(R.string.bbv2_quickfix_title)
        quickFixTitle.textSize = 12f
        quickFixTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        quickFixTitle.setPadding(0, pad4, 0, pad4)
        bodyLayout.addView(quickFixTitle)

        val btnVivoPerm = Button(activity)
        val isVivo = HomeShortcutPinHelper.isVivoDevice()
        btnVivoPerm.text = if (isVivo) {
            activity.getString(R.string.bbv2_btn_vivo_perm)
        } else {
            activity.getString(R.string.bbv2_btn_android_perm)
        }
        btnVivoPerm.isAllCaps = false
        btnVivoPerm.textSize = 11.5f
        btnVivoPerm.setOnClickListener {
            UiBreadcrumbTracker.record(UiBreadcrumbTracker.UiAction.QUICKFIX_VIVO_PERM)
            openAppPermissionSettings(activity)
        }
        bodyLayout.addView(btnVivoPerm)

        val btnResetTierC = Button(activity)
        btnResetTierC.text = activity.getString(R.string.bbv2_btn_reset_tierc)
        btnResetTierC.isAllCaps = false
        btnResetTierC.textSize = 11.5f
        btnResetTierC.setOnClickListener {
            val ok = EmergencyMedicV2.resetTierCOnlyByUser(activity)
            if (ok) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.bbv2_toast_reset_ok),
                    Toast.LENGTH_LONG
                ).show()
                onBannerAcknowledged?.invoke()
                onTierCResetDone()
            } else {
                Toast.makeText(activity, activity.getString(R.string.bbv2_toast_reset_err), Toast.LENGTH_SHORT).show()
            }
        }
        bodyLayout.addView(btnResetTierC)

        // --- Category Selection ---
        val catTitle = TextView(activity)
        catTitle.text = activity.getString(R.string.bbv2_label_category)
        catTitle.textSize = 12.5f
        catTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        catTitle.setPadding(0, pad8, 0, pad4)
        bodyLayout.addView(catTitle)

        val catGroup = RadioGroup(activity)
        catGroup.orientation = RadioGroup.VERTICAL
        var selectedKey = defaultCategoryKey
        val hasMatch = CATEGORY_RES_IDS.any { pair -> pair.first == defaultCategoryKey }
        for (idx in CATEGORY_RES_IDS.indices) {
            val key = CATEGORY_RES_IDS[idx].first
            val labelRes = CATEGORY_RES_IDS[idx].second
            val rb = RadioButton(activity)
            rb.id = View.generateViewId()
            rb.text = activity.getString(labelRes)
            rb.textSize = 12f
            rb.isChecked = (key == defaultCategoryKey) || (idx == 0 && !hasMatch)
            rb.setOnClickListener { selectedKey = key }
            catGroup.addView(rb)
        }
        bodyLayout.addView(catGroup)

        // --- Optional Note ---
        val noteTitle = TextView(activity)
        noteTitle.text = activity.getString(R.string.bbv2_label_note)
        noteTitle.textSize = 12.5f
        noteTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        noteTitle.setPadding(0, pad4, 0, pad4)
        bodyLayout.addView(noteTitle)

        val noteEdit = EditText(activity)
        noteEdit.hint = activity.getString(R.string.bbv2_note_hint)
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
        btnPreview.text = activity.getString(R.string.bbv2_btn_preview)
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
                    dispMaxHz = dispMaxHz,
                    filterCurrentVersionCodeOnly = true
                )
                previewBox.visibility = View.VISIBLE
            }
        }
        bodyLayout.addView(btnPreview)
        bodyLayout.addView(previewBox)

        rootScroll.addView(bodyLayout)

        val dlg = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.bbv2_dialog_title))
            .setView(rootScroll)
            .setNeutralButton(activity.getString(R.string.bbv2_btn_copy_share), null)
            .setNegativeButton(activity.getString(R.string.common_close), null)
            .setPositiveButton(activity.getString(R.string.bbv2_btn_send_optin), null)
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
                        activity.getString(R.string.bbv2_toast_cooldown, waitSec),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                if (!isNetworkAvailable(activity)) {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.bbv2_toast_offline),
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
                    dispMaxHz = dispMaxHz,
                    filterCurrentVersionCodeOnly = true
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
                    EmergencyMedicV2.acknowledgeRescueBanner(activity, "OPT_IN_BRIEF_SENT")
                    onBannerAcknowledged?.invoke()
                    BlackboxV2Store.recordInfo(activity, "IssueV2", "OPT_IN_BRIEF_SENT", "cat=$selectedKey")
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.bbv2_toast_sent_ok),
                        Toast.LENGTH_LONG
                    ).show()
                    dlg.dismiss()
                } else {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.bbv2_toast_crashlytics_unavail),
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
                    dispMaxHz = dispMaxHz,
                    filterCurrentVersionCodeOnly = true
                )
                EmergencyMedicV2.acknowledgeRescueBanner(activity, "COPY_SHARE_BRIEF")
                onBannerAcknowledged?.invoke()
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
            Toast.makeText(activity, activity.getString(R.string.bbv2_toast_perm_err), Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyAndShareOffline(activity: Activity, reportText: String) {
        try {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("NIRA Dual-Blackbox V2 Brief (Zero-PII)", reportText))
            Toast.makeText(activity, activity.getString(R.string.bbv2_toast_copied), Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
        try {
            val shareActionIntent = Intent(Intent.ACTION_SEND)
            shareActionIntent.type = "text/plain"
            shareActionIntent.putExtra(Intent.EXTRA_SUBJECT, "NIRA Dual-Blackbox V2 Brief (V${BuildConfig.VERSION_NAME})")
            shareActionIntent.putExtra(Intent.EXTRA_TEXT, reportText)
            activity.startActivity(Intent.createChooser(shareActionIntent, activity.getString(R.string.bbv2_share_chooser_title)))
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
