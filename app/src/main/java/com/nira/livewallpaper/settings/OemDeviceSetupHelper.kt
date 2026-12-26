package com.nira.livewallpaper.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.nira.livewallpaper.R
import com.nira.livewallpaper.ui.DesignSystemV2Tokens
import java.util.Locale

/**
 * OEM Device Setup Helper (Queue 7B • V3.6.4 / VC 35).
 *
 * - Pure-JVM testable manufacturer classifier covering 6 OEM buckets.
 * - Provides bilingual (EN/TH R.string.*) guidance for battery keep-alive & Lock-Screen Depth Clock.
 * - Wraps EVERY Intent launch in try-catch (ActivityNotFoundException / SecurityException / Throwable)
 *   with graceful fallback to App Info & localized Toast — ZERO new AndroidManifest permissions.
 */
object OemDeviceSetupHelper {

    enum class OemBucket {
        SAMSUNG_ONE_UI,
        GOOGLE_PIXEL,
        XIAOMI_HYPEROS,
        ONEPLUS_OPPO,
        VIVO_ORIGIN_FUNTOUCH,
        GENERIC_ANDROID
    }

    data class OemGuidanceSpec(
        val bucket: OemBucket,
        val displayNameResId: Int,
        val batteryGuideResId: Int,
        val lockClockGuideResId: Int,
        val oemIntentComponents: List<Pair<String, String>>
    )

    /**
     * Pure-JVM case-insensitive manufacturer classifier.
     */
    fun classifyManufacturer(manufacturer: String?): OemBucket {
        val norm = manufacturer?.trim()?.lowercase(Locale.US).orEmpty()
        if (norm.isEmpty()) return OemBucket.GENERIC_ANDROID
        return when {
            norm.contains("samsung") -> OemBucket.SAMSUNG_ONE_UI
            norm.contains("google") -> OemBucket.GOOGLE_PIXEL
            norm.contains("xiaomi") || norm.contains("redmi") || norm.contains("poco") -> OemBucket.XIAOMI_HYPEROS
            norm.contains("oneplus") || norm.contains("oppo") || norm.contains("realme") || norm.contains("oplus") -> OemBucket.ONEPLUS_OPPO
            norm.contains("vivo") || norm.contains("iqoo") -> OemBucket.VIVO_ORIGIN_FUNTOUCH
            else -> OemBucket.GENERIC_ANDROID
        }
    }

    fun detectCurrentDeviceBucket(): OemBucket {
        return classifyManufacturer(Build.MANUFACTURER)
    }

    fun resolveGuidanceSpec(bucket: OemBucket): OemGuidanceSpec {
        return when (bucket) {
            OemBucket.SAMSUNG_ONE_UI -> OemGuidanceSpec(
                bucket = bucket,
                displayNameResId = R.string.q7b_oem_name_samsung,
                batteryGuideResId = R.string.q7b_oem_battery_samsung,
                lockClockGuideResId = R.string.q7b_oem_clock_samsung,
                oemIntentComponents = listOf(
                    "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
                    "com.samsung.android.sm" to "com.samsung.android.sm.battery.ui.BatteryActivity"
                )
            )
            OemBucket.GOOGLE_PIXEL -> OemGuidanceSpec(
                bucket = bucket,
                displayNameResId = R.string.q7b_oem_name_pixel,
                batteryGuideResId = R.string.q7b_oem_battery_pixel,
                lockClockGuideResId = R.string.q7b_oem_clock_pixel,
                oemIntentComponents = emptyList()
            )
            OemBucket.XIAOMI_HYPEROS -> OemGuidanceSpec(
                bucket = bucket,
                displayNameResId = R.string.q7b_oem_name_xiaomi,
                batteryGuideResId = R.string.q7b_oem_battery_xiaomi,
                lockClockGuideResId = R.string.q7b_oem_clock_xiaomi,
                oemIntentComponents = listOf(
                    "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
                    "com.miui.powerkeeper" to "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
                )
            )
            OemBucket.ONEPLUS_OPPO -> OemGuidanceSpec(
                bucket = bucket,
                displayNameResId = R.string.q7b_oem_name_oneplus_oppo,
                batteryGuideResId = R.string.q7b_oem_battery_oneplus_oppo,
                lockClockGuideResId = R.string.q7b_oem_clock_oneplus_oppo,
                oemIntentComponents = listOf(
                    "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                    "com.oplus.battery" to "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
                    "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
                )
            )
            OemBucket.VIVO_ORIGIN_FUNTOUCH -> OemGuidanceSpec(
                bucket = bucket,
                displayNameResId = R.string.q7b_oem_name_vivo,
                batteryGuideResId = R.string.q7b_oem_battery_vivo,
                lockClockGuideResId = R.string.q7b_oem_clock_vivo,
                oemIntentComponents = listOf(
                    "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                    "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                )
            )
            OemBucket.GENERIC_ANDROID -> OemGuidanceSpec(
                bucket = bucket,
                displayNameResId = R.string.q7b_oem_name_generic,
                batteryGuideResId = R.string.q7b_oem_battery_generic,
                lockClockGuideResId = R.string.q7b_oem_clock_generic,
                oemIntentComponents = emptyList()
            )
        }
    }

    /**
     * Safely launches OEM power/autostart settings -> Android battery optimization list -> App Info.
     * Every Intent launch is guarded by try-catch (ActivityNotFoundException / SecurityException).
     */
    fun openBatteryKeepAliveSettings(activity: Activity, bucket: OemBucket = detectCurrentDeviceBucket()): Boolean {
        val spec = resolveGuidanceSpec(bucket)
        for ((pkgName, clsName) in spec.oemIntentComponents) {
            val oemIntent = Intent()
            oemIntent.component = ComponentName(pkgName, clsName)
            oemIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launchIntentSafely(activity, oemIntent)) {
                return true
            }
        }
        val optIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        if (launchIntentSafely(activity, optIntent)) {
            return true
        }
        if (openAppDetailsSettings(activity)) {
            return true
        }
        Toast.makeText(
            activity,
            activity.getString(R.string.q7b_oem_fallback_toast),
            Toast.LENGTH_LONG
        ).show()
        return false
    }

    fun openAppDetailsSettings(activity: Activity): Boolean {
        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        detailsIntent.data = Uri.fromParts("package", activity.packageName, null)
        val launched = launchIntentSafely(activity, detailsIntent)
        if (!launched) {
            Toast.makeText(
                activity,
                activity.getString(R.string.q7b_oem_fallback_toast),
                Toast.LENGTH_LONG
            ).show()
        }
        return launched
    }

    private fun launchIntentSafely(activity: Activity, targetIntent: Intent): Boolean {
        return try {
            activity.startActivity(targetIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Opens the bilingual OEM Setup Helper dialog with tailored Battery & Lock-Screen Clock guidance.
     */
    fun showOemSetupDialog(activity: Activity, bucket: OemBucket = detectCurrentDeviceBucket()) {
        if (activity.isFinishing || activity.isDestroyed) return
        val spec = resolveGuidanceSpec(bucket)
        val oemLabel = activity.getString(spec.displayNameResId)

        val scroll = ScrollView(activity)
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        val pad = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_2_DP)
        root.setPadding(pad, pad, pad, pad)
        root.setBackgroundColor(DesignSystemV2Tokens.COLOR_BASE_AMOLED)

        val titleTv = TextView(activity)
        titleTv.text = activity.getString(R.string.q7b_oem_dialog_title_format, oemLabel)
        titleTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        titleTv.textSize = 15.5f
        titleTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        titleTv.setPadding(0, 0, 0, DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_5_DP))
        root.addView(titleTv)

        val batteryCard = DesignSystemV2Tokens.createInsetGroupedCard(
            context = activity,
            title = activity.getString(R.string.q7b_oem_section_battery),
            subtitle = activity.getString(spec.batteryGuideResId),
            elevated = true
        )
        val batBtn = Button(activity)
        batBtn.text = activity.getString(R.string.q7b_oem_btn_battery_settings)
        batBtn.isAllCaps = false
        batBtn.textSize = 11.5f
        batBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        batBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT)
        batBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
            radiusDp = 12,
            strokeDp = 1
        )
        val batBtnLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 38)
        )
        batBtnLp.bottomMargin = DesignSystemV2Tokens.dp(activity, DesignSystemV2Tokens.GRID_1_DP)
        batBtn.layoutParams = batBtnLp
        batBtn.setOnClickListener { openBatteryKeepAliveSettings(activity, bucket) }
        batteryCard.addView(batBtn)

        val detailsBtn = Button(activity)
        detailsBtn.text = activity.getString(R.string.q7b_oem_btn_app_details)
        detailsBtn.isAllCaps = false
        detailsBtn.textSize = 11.5f
        detailsBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        detailsBtn.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_PRIMARY)
        detailsBtn.background = DesignSystemV2Tokens.makeRoundedSurface(
            context = activity,
            fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
            borderArgb = DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
            radiusDp = 12,
            strokeDp = 1
        )
        detailsBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            DesignSystemV2Tokens.dp(activity, 36)
        )
        detailsBtn.setOnClickListener { openAppDetailsSettings(activity) }
        batteryCard.addView(detailsBtn)
        root.addView(batteryCard)

        val clockCard = DesignSystemV2Tokens.createInsetGroupedCard(
            context = activity,
            title = activity.getString(R.string.q7b_oem_section_lock_clock),
            subtitle = activity.getString(spec.lockClockGuideResId),
            elevated = false
        )
        root.addView(clockCard)

        scroll.addView(root)
        val dialog = AlertDialog.Builder(activity)
            .setView(scroll)
            .setNegativeButton(activity.getString(R.string.q7b_oem_btn_close), null)
            .create()
        try {
            dialog.show()
        } catch (_: Throwable) {
        }
    }
}
// EOF_VERIFIED: OemDeviceSetupHelper.kt
