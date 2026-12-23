package com.nira.livewallpaper

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * 1-Tap Custom Home Shortcut Pinning Helper (V3.4.5 / VC 21).
 * - Uses AndroidX ShortcutManagerCompat.requestPinShortcut() compatible with vivo OriginOS / FuntouchOS
 *   and all Android 8-16+ launchers.
 * - Zero QUERY_ALL_PACKAGES: resolves targets strictly from <queries> packages & standard Android categories.
 * - Zero-Crash Guard: gracefully reports missing apps without throwing ActivityNotFoundException.
 */
object HomeShortcutPinHelper {

    const val VIVO_PIN_GUARD_HINT_TH =
        "หากไอคอนไม่ขึ้นหน้าโฮม ให้เปิดสิทธิ์ 'ทางลัดหน้าจอหลัก' ในตั้งค่าแอปของเครื่อง"

    data class PinResult(
        val success: Boolean,
        val appAvailable: Boolean,
        val messageTh: String
    )

    fun isVivoDevice(): Boolean {
        val m = Build.MANUFACTURER.orEmpty().lowercase()
        val b = Build.BRAND.orEmpty().lowercase()
        return m.contains("vivo") || b.contains("vivo") || b.contains("iqoo")
    }

    fun isPinShortcutSupported(context: Context): Boolean {
        return try {
            ShortcutManagerCompat.isRequestPinShortcutSupported(context.applicationContext)
        } catch (_: Throwable) {
            false
        }
    }

    fun resolveLaunchIntent(context: Context, item: CuratedVectorAppItem): Intent? {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        return try {
            when (item.launchMode) {
                IconLaunchMode.NIRA_WEATHER_TAB -> {
                    Intent(appCtx, MainActivity::class.java).apply {
                        action = Intent.ACTION_MAIN
                        putExtra(IconPackRegistry.EXTRA_OPEN_NIRA_TAB, IconPackRegistry.TAB_WEATHER_TARGET)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                }
                IconLaunchMode.EXTERNAL_URL -> {
                    val url = item.externalUrl?.trim().orEmpty()
                    if (!PatchSecurityValidator.isValidHttpsUrl(url)) return null
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                IconLaunchMode.ACTION_INTENT -> {
                    val act = item.intentAction ?: return null
                    val candidate = Intent(act).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (pm.resolveActivity(candidate, 0) != null) candidate else null
                }
                IconLaunchMode.CATEGORY_APP -> {
                    val cat = item.intentCategory ?: return null
                    val candidate = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (pm.resolveActivity(candidate, 0) != null) candidate else null
                }
                IconLaunchMode.PACKAGE_ONLY -> {
                    resolveFirstInstalledPackageIntent(appCtx, item.targetPackages)
                }
                IconLaunchMode.PACKAGE_OR_CATEGORY -> {
                    val byPkg = resolveFirstInstalledPackageIntent(appCtx, item.targetPackages)
                    if (byPkg != null) return byPkg
                    val cat = item.intentCategory
                    if (!cat.isNullOrBlank()) {
                        val byCat = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        if (pm.resolveActivity(byCat, 0) != null) return byCat
                    }
                    val act = item.intentAction
                    if (!act.isNullOrBlank()) {
                        val byAct = Intent(act).apply {
                            if (act == Intent.ACTION_GET_CONTENT) {
                                type = "*/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            }
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        if (pm.resolveActivity(byAct, 0) != null) return byAct
                    }
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun isTargetAppAvailable(context: Context, item: CuratedVectorAppItem): Boolean {
        return resolveLaunchIntent(context, item) != null
    }

    fun launchTargetAppSafely(context: Context, item: CuratedVectorAppItem): PinResult {
        val intent = resolveLaunchIntent(context, item)
            ?: return PinResult(
                success = false,
                appAvailable = false,
                messageTh = "ไม่พบแอป ${item.labelTh} ในเครื่องนี้"
            )
        return try {
            context.startActivity(intent)
            PinResult(true, true, "เปิด ${item.labelTh} แล้ว")
        } catch (_: Throwable) {
            PinResult(false, false, "ไม่สามารถเปิดแอป ${item.labelTh} บนเครื่องนี้ได้")
        }
    }

    fun requestPinVectorShortcut(
        context: Context,
        item: CuratedVectorAppItem,
        style: String,
        shape: String,
        accentArgb: Int
    ): PinResult {
        val appCtx = context.applicationContext
        val launchIntent = resolveLaunchIntent(appCtx, item)
            ?: return PinResult(
                success = false,
                appAvailable = false,
                messageTh = "ไม่พบแอป ${item.labelTh} ในเครื่องนี้"
            )

        if (!isPinShortcutSupported(appCtx)) {
            return PinResult(
                success = false,
                appAvailable = true,
                messageTh = "Launcher เครื่องนี้ไม่รองรับการปักหมุดทางลัดอัตโนมัติ — $VIVO_PIN_GUARD_HINT_TH"
            )
        }

        val normStyle = IconPackVectorRenderer.normalizeStyle(style)
        val normShape = IconPackVectorRenderer.normalizeShape(shape)
        val shortcutId = "nira_icon_${item.id}_${normStyle}_${normShape}"

        return try {
            if (launchIntent.action.isNullOrBlank()) {
                launchIntent.action = Intent.ACTION_MAIN
            }
            val iconBmp = IconPackVectorRenderer.renderVectorIcon(
                glyphType = item.glyphType,
                style = normStyle,
                shape = normShape,
                accentArgb = accentArgb,
                sizePx = IconPackVectorRenderer.DEFAULT_ICON_PX
            )
            val shortcutInfo = ShortcutInfoCompat.Builder(appCtx, shortcutId)
                .setShortLabel(item.labelTh)
                .setLongLabel("${item.labelTh} (NIRA)")
                .setIcon(IconCompat.createWithBitmap(iconBmp))
                .setIntent(launchIntent)
                .build()

            val pinned = ShortcutManagerCompat.requestPinShortcut(appCtx, shortcutInfo, null)
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "IconPackPin",
                event = if (pinned) "SHORTCUT_PIN_REQUESTED" else "SHORTCUT_PIN_DECLINED",
                detail = "id=${item.id} style=$normStyle shape=$normShape vivo=${isVivoDevice()}"
            )
            if (pinned) {
                val hintSuffix = if (isVivoDevice()) " ($VIVO_PIN_GUARD_HINT_TH)" else ""
                PinResult(
                    success = true,
                    appAvailable = true,
                    messageTh = "ส่งคำขอวางไอคอน '${item.labelTh}' ลงหน้าโฮมแล้ว$hintSuffix"
                )
            } else {
                PinResult(
                    success = false,
                    appAvailable = true,
                    messageTh = "ส่งคำขอปักหมุดไม่สำเร็จ — $VIVO_PIN_GUARD_HINT_TH"
                )
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(appCtx, "IconPackPin", "SHORTCUT_PIN_ERR", throwable = t)
            PinResult(
                success = false,
                appAvailable = true,
                messageTh = "ไม่สามารถปักหมุดไอคอนได้ (${t.javaClass.simpleName}) — $VIVO_PIN_GUARD_HINT_TH"
            )
        }
    }

    private fun resolveFirstInstalledPackageIntent(context: Context, packages: List<String>): Intent? {
        val pm = context.packageManager
        for (pkg in packages) {
            val clean = pkg.trim()
            if (clean.isEmpty()) continue
            try {
                val launch = pm.getLaunchIntentForPackage(clean)
                if (launch != null) {
                    if (launch.action.isNullOrBlank()) launch.action = Intent.ACTION_MAIN
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    return launch
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }
}
// EOF_VERIFIED: HomeShortcutPinHelper.kt
