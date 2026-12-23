package com.nira.livewallpaper

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlin.math.cos
import kotlin.math.sin

/**
 * Expanded Procedural OUTLINE_WHITE Vector Icon Set (V3.5.2 / VC 23 — 28 Popular Apps).
 * - Pure additive module (0 edits to locked IconPackRegistry / IconPackVectorRenderer / HomeShortcutPinHelper).
 * - 0 MB Heavy PNG Bloat: all 28 icons render crisply at runtime via Android Canvas procedural paths.
 * - Generic Vector Glyphs ONLY: zero third-party trademarked logos.
 * - Zero QUERY_ALL_PACKAGES: resolves strictly via existing AndroidManifest <queries> intents/categories/packages.
 */
enum class OutlineWhiteGlyph {
    PHONE,
    MESSAGES,
    CAMERA,
    GALLERY,
    BROWSER,
    VIDEO_STREAM,
    CHAT_SOCIAL,
    SETTINGS,
    CLOCK,
    CALENDAR,
    CALCULATOR,
    MUSIC,
    MAPS,
    MAIL,
    FILES,
    NOTES,
    CONTACTS,
    WEATHER,
    APP_STORE,
    NIRA_AI,
    PODCAST_AUDIO,
    WALLET_PAY,
    SHORT_REEL,
    TRANSLATE_GLOBE,
    ALARM_TIMER,
    COMPASS_TOOLS,
    SECURITY_VAULT,
    GAME_PAD
}

data class OutlineWhiteAppItem(
    val id: String,
    val labelTh: String,
    val labelEn: String,
    val glyph: OutlineWhiteGlyph,
    val launchMode: IconLaunchMode,
    val targetPackages: List<String> = emptyList(),
    val intentAction: String? = null,
    val intentCategory: String? = null,
    val externalUrl: String? = null,
    val isQuickPinDefault: Boolean = false
)

object OutlineWhiteIconSet {

    const val GLYPH_STYLE_OUTLINE_WHITE = "OUTLINE_WHITE"
    const val DEFAULT_ICON_SIZE_PX = 192

    /**
     * 28 popular apps using generic procedural white-outline glyphs (6 flagged as Quick-Pin defaults for Apply Hub).
     */
    val EXPANDED_28_APPS: List<OutlineWhiteAppItem> = listOf(
        OutlineWhiteAppItem(
            id = "ow_phone",
            labelTh = "โทรศัพท์",
            labelEn = "Phone",
            glyph = OutlineWhiteGlyph.PHONE,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = Intent.ACTION_DIAL,
            isQuickPinDefault = true
        ),
        OutlineWhiteAppItem(
            id = "ow_messages",
            labelTh = "ข้อความ",
            labelEn = "Messages",
            glyph = OutlineWhiteGlyph.MESSAGES,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_MESSAGING,
            isQuickPinDefault = true
        ),
        OutlineWhiteAppItem(
            id = "ow_camera",
            labelTh = "กล้อง",
            labelEn = "Camera",
            glyph = OutlineWhiteGlyph.CAMERA,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA,
            isQuickPinDefault = true
        ),
        OutlineWhiteAppItem(
            id = "ow_browser",
            labelTh = "เว็บเบราว์เซอร์",
            labelEn = "Browser",
            glyph = OutlineWhiteGlyph.BROWSER,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.android.chrome"),
            intentCategory = Intent.CATEGORY_APP_BROWSER,
            isQuickPinDefault = true
        ),
        OutlineWhiteAppItem(
            id = "ow_music",
            labelTh = "เพลง",
            labelEn = "Music",
            glyph = OutlineWhiteGlyph.MUSIC,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_MUSIC,
            isQuickPinDefault = true
        ),
        OutlineWhiteAppItem(
            id = "ow_nira_ai",
            labelTh = "NIRA AI",
            labelEn = "NIRA AI",
            glyph = OutlineWhiteGlyph.NIRA_AI,
            launchMode = IconLaunchMode.EXTERNAL_URL,
            externalUrl = SmartDockStateManager.NIRA_EXECUTIVE_AI_PWA_URL,
            isQuickPinDefault = true
        ),
        OutlineWhiteAppItem(
            id = "ow_gallery",
            labelTh = "แกลเลอรี",
            labelEn = "Gallery",
            glyph = OutlineWhiteGlyph.GALLERY,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_GALLERY
        ),
        OutlineWhiteAppItem(
            id = "ow_video",
            labelTh = "วิดีโอสตรีม",
            labelEn = "Video",
            glyph = OutlineWhiteGlyph.VIDEO_STREAM,
            launchMode = IconLaunchMode.PACKAGE_ONLY,
            targetPackages = listOf("com.google.android.youtube")
        ),
        OutlineWhiteAppItem(
            id = "ow_chat",
            labelTh = "แชทออนไลน์",
            labelEn = "Chat",
            glyph = OutlineWhiteGlyph.CHAT_SOCIAL,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("jp.naver.line.android"),
            intentCategory = Intent.CATEGORY_APP_MESSAGING
        ),
        OutlineWhiteAppItem(
            id = "ow_settings",
            labelTh = "ตั้งค่า",
            labelEn = "Settings",
            glyph = OutlineWhiteGlyph.SETTINGS,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = Settings.ACTION_SETTINGS
        ),
        OutlineWhiteAppItem(
            id = "ow_clock",
            labelTh = "นาฬิกา",
            labelEn = "Clock",
            glyph = OutlineWhiteGlyph.CLOCK,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.deskclock", "com.android.BBKClock", "com.android.deskclock"),
            intentAction = AlarmClock.ACTION_SHOW_ALARMS
        ),
        OutlineWhiteAppItem(
            id = "ow_calendar",
            labelTh = "ปฏิทิน",
            labelEn = "Calendar",
            glyph = OutlineWhiteGlyph.CALENDAR,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_CALENDAR
        ),
        OutlineWhiteAppItem(
            id = "ow_calculator",
            labelTh = "เครื่องคิดเลข",
            labelEn = "Calculator",
            glyph = OutlineWhiteGlyph.CALCULATOR,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_CALCULATOR
        ),
        OutlineWhiteAppItem(
            id = "ow_maps",
            labelTh = "แผนที่",
            labelEn = "Maps",
            glyph = OutlineWhiteGlyph.MAPS,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.apps.maps"),
            intentCategory = Intent.CATEGORY_APP_MAPS
        ),
        OutlineWhiteAppItem(
            id = "ow_mail",
            labelTh = "อีเมล",
            labelEn = "Mail",
            glyph = OutlineWhiteGlyph.MAIL,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.gm"),
            intentCategory = Intent.CATEGORY_APP_EMAIL
        ),
        OutlineWhiteAppItem(
            id = "ow_files",
            labelTh = "จัดการไฟล์",
            labelEn = "Files",
            glyph = OutlineWhiteGlyph.FILES,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.apps.nbu.files", "com.android.filemanager", "com.google.android.documentsui", "com.android.documentsui"),
            intentAction = Intent.ACTION_GET_CONTENT
        ),
        OutlineWhiteAppItem(
            id = "ow_notes",
            labelTh = "สมุดโน้ต",
            labelEn = "Notes",
            glyph = OutlineWhiteGlyph.NOTES,
            launchMode = IconLaunchMode.PACKAGE_ONLY,
            targetPackages = listOf("com.google.android.keep", "com.vivo.notes", "com.android.notes")
        ),
        OutlineWhiteAppItem(
            id = "ow_contacts",
            labelTh = "รายชื่อ",
            labelEn = "Contacts",
            glyph = OutlineWhiteGlyph.CONTACTS,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_CONTACTS
        ),
        OutlineWhiteAppItem(
            id = "ow_weather",
            labelTh = "สภาพอากาศ",
            labelEn = "Weather",
            glyph = OutlineWhiteGlyph.WEATHER,
            launchMode = IconLaunchMode.NIRA_WEATHER_TAB
        ),
        OutlineWhiteAppItem(
            id = "ow_store",
            labelTh = "ร้านค้าแอป",
            labelEn = "Store",
            glyph = OutlineWhiteGlyph.APP_STORE,
            launchMode = IconLaunchMode.PACKAGE_ONLY,
            targetPackages = listOf("com.android.vending")
        ),
        OutlineWhiteAppItem(
            id = "ow_audio_cast",
            labelTh = "พอดแคสต์",
            labelEn = "Audio",
            glyph = OutlineWhiteGlyph.PODCAST_AUDIO,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_MUSIC
        ),
        OutlineWhiteAppItem(
            id = "ow_wallet",
            labelTh = "กระเป๋าเงิน",
            labelEn = "Wallet",
            glyph = OutlineWhiteGlyph.WALLET_PAY,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.apps.walletnfcrel"),
            intentAction = Settings.ACTION_NFC_SETTINGS
        ),
        OutlineWhiteAppItem(
            id = "ow_reels",
            labelTh = "คลิปสั้น",
            labelEn = "Clips",
            glyph = OutlineWhiteGlyph.SHORT_REEL,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.youtube"),
            intentCategory = Intent.CATEGORY_APP_GALLERY
        ),
        OutlineWhiteAppItem(
            id = "ow_translate",
            labelTh = "แปลภาษา",
            labelEn = "Translate",
            glyph = OutlineWhiteGlyph.TRANSLATE_GLOBE,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.apps.translate"),
            intentCategory = Intent.CATEGORY_APP_BROWSER
        ),
        OutlineWhiteAppItem(
            id = "ow_alarm",
            labelTh = "ตั้งปลุก",
            labelEn = "Alarms",
            glyph = OutlineWhiteGlyph.ALARM_TIMER,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = AlarmClock.ACTION_SHOW_ALARMS
        ),
        OutlineWhiteAppItem(
            id = "ow_tools",
            labelTh = "เครื่องมือ",
            labelEn = "Tools",
            glyph = OutlineWhiteGlyph.COMPASS_TOOLS,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = Settings.ACTION_DEVICE_INFO_SETTINGS
        ),
        OutlineWhiteAppItem(
            id = "ow_security",
            labelTh = "ความปลอดภัย",
            labelEn = "Security",
            glyph = OutlineWhiteGlyph.SECURITY_VAULT,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = Settings.ACTION_SECURITY_SETTINGS
        ),
        OutlineWhiteAppItem(
            id = "ow_games",
            labelTh = "เกมและสื่อ",
            labelEn = "Games",
            glyph = OutlineWhiteGlyph.GAME_PAD,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.play.games", "com.android.vending"),
            intentCategory = Intent.CATEGORY_APP_MARKET
        )
    )

    fun quickPinDefaultApps(): List<OutlineWhiteAppItem> {
        return EXPANDED_28_APPS.filter { item: OutlineWhiteAppItem -> item.isQuickPinDefault }.take(6)
    }

    fun resolveLaunchIntent(context: Context, item: OutlineWhiteAppItem): Intent? {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        return try {
            when (item.launchMode) {
                IconLaunchMode.NIRA_WEATHER_TAB -> {
                    Intent(appCtx, MainActivity::class.java).apply {
                        this.action = Intent.ACTION_MAIN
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
                                this.type = "*/*"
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

    fun isTargetAvailable(context: Context, item: OutlineWhiteAppItem): Boolean {
        return resolveLaunchIntent(context, item) != null
    }

    fun renderOutlineWhiteIcon(
        glyph: OutlineWhiteGlyph,
        shape: String,
        sharedTokens: ThemeSharedTokens,
        sizePx: Int = DEFAULT_ICON_SIZE_PX
    ): Bitmap {
        val safeSize = sizePx.coerceIn(64, 256)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvasRef = Canvas(bmp)
        val pad = safeSize * 0.06f
        val bounds = RectF(pad, pad, safeSize - pad, safeSize - pad)
        val shapePath = Path()
        buildOutlineShapePath(shape, bounds, shapePath)

        val primaryArgb = sharedTokens.primaryArgb
        val accentArgb = sharedTokens.accentArgb
        val glassArgb = sharedTokens.surfaceGlassArgb
        val borderArgb = sharedTokens.borderStrokeArgb

        // 1. Frosted Translucent Plate aligned to ThemeSet sharedTokens
        canvasRef.save()
        canvasRef.clipPath(shapePath)
        val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            shader = LinearGradient(
                bounds.left,
                bounds.top,
                bounds.right,
                bounds.bottom,
                boostAlpha(glassArgb, 226),
                0xE0071122.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        canvasRef.drawPath(shapePath, platePaint)

        val topSheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            shader = LinearGradient(
                bounds.left,
                bounds.top,
                bounds.right * 0.65f,
                bounds.centerY(),
                Color.argb(54, 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvasRef.drawRect(bounds.left, bounds.top, bounds.right, bounds.centerY(), topSheen)
        canvasRef.restore()

        // 2. Crisp White-Outline Border + Subtle Theme Primary Glow
        val glowBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (safeSize * 0.030f).coerceAtLeast(2.4f)
            color = withAlpha(primaryArgb, 72)
        }
        canvasRef.drawPath(shapePath, glowBorder)

        val edgeBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (safeSize * 0.017f).coerceAtLeast(1.6f)
            shader = LinearGradient(
                bounds.left,
                bounds.top,
                bounds.right,
                bounds.bottom,
                boostAlpha(borderArgb, 210),
                withAlpha(primaryArgb, 185),
                Shader.TileMode.CLAMP
            )
        }
        canvasRef.drawPath(shapePath, edgeBorder)

        // 3. Pure White-Outline Procedural Generic Glyph
        drawOutlineWhiteGlyph(
            canvasRef = canvasRef,
            glyph = glyph,
            cx = safeSize * 0.5f,
            cy = safeSize * 0.5f,
            r = safeSize * 0.25f,
            primaryArgb = primaryArgb,
            accentArgb = accentArgb
        )
        return bmp
    }

    fun requestPinOutlineShortcut(
        context: Context,
        item: OutlineWhiteAppItem,
        themeSet: ThemeSetManifest
    ): HomeShortcutPinHelper.PinResult {
        val appCtx = context.applicationContext
        val launchIntent = resolveLaunchIntent(appCtx, item)
            ?: return HomeShortcutPinHelper.PinResult(
                success = false,
                appAvailable = false,
                messageTh = "ไม่พบแอป ${item.labelTh} ในเครื่องนี้"
            )

        if (!HomeShortcutPinHelper.isPinShortcutSupported(appCtx)) {
            return HomeShortcutPinHelper.PinResult(
                success = false,
                appAvailable = true,
                messageTh = "Launcher เครื่องนี้ไม่รองรับการปักหมุดอัตโนมัติ — ${HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH}"
            )
        }

        val shape = resolveShapeFromThemeSet(themeSet)
        val shortcutId = "nira_ow_${item.id}_${themeSet.themeId}_$shape"

        return try {
            if (launchIntent.action.isNullOrBlank()) {
                launchIntent.action = Intent.ACTION_MAIN
            }
            val iconBmp = renderOutlineWhiteIcon(
                glyph = item.glyph,
                shape = shape,
                sharedTokens = themeSet.sharedTokens,
                sizePx = DEFAULT_ICON_SIZE_PX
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
                tag = "OutlineWhitePin",
                event = if (pinned) "SHORTCUT_PIN_REQUESTED" else "SHORTCUT_PIN_DECLINED",
                detail = "id=${item.id} shape=$shape vivo=${HomeShortcutPinHelper.isVivoDevice()}"
            )
            if (pinned) {
                val hint = if (HomeShortcutPinHelper.isVivoDevice()) " (${HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH})" else ""
                HomeShortcutPinHelper.PinResult(
                    success = true,
                    appAvailable = true,
                    messageTh = "ส่งคำขอปักหมุด '${item.labelTh}' (Outline White) ลงหน้าโฮมแล้ว$hint"
                )
            } else {
                HomeShortcutPinHelper.PinResult(
                    success = false,
                    appAvailable = true,
                    messageTh = "ปักหมุดไม่สำเร็จ — ${HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH}"
                )
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(appCtx, "OutlineWhitePin", "SHORTCUT_PIN_ERR", throwable = t)
            HomeShortcutPinHelper.PinResult(
                success = false,
                appAvailable = true,
                messageTh = "ไม่สามารถปักหมุดไอคอนได้ (${t.javaClass.simpleName}) — ${HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH}"
            )
        }
    }

    fun resolveShapeFromThemeSet(themeSet: ThemeSetManifest): String {
        return when (themeSet.iconSet.shape.trim().uppercase()) {
            "CIRCLE" -> IconPackVectorRenderer.SHAPE_CIRCLE
            "ROUNDED_SQUARE" -> IconPackVectorRenderer.SHAPE_ROUNDED_SQUARE
            "HEX_CYBER" -> IconPackVectorRenderer.SHAPE_HEX_CYBER
            else -> IconPackVectorRenderer.SHAPE_SQUIRCLE
        }
    }

    private fun buildOutlineShapePath(rawShape: String, bounds: RectF, outPath: Path) {
        outPath.reset()
        val w = bounds.width()
        val h = bounds.height()
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        when (IconPackVectorRenderer.normalizeShape(rawShape)) {
            IconPackVectorRenderer.SHAPE_CIRCLE -> {
                outPath.addOval(bounds, Path.Direction.CW)
            }
            IconPackVectorRenderer.SHAPE_ROUNDED_SQUARE -> {
                val rad = minOf(w, h) * 0.24f
                outPath.addRoundRect(bounds, rad, rad, Path.Direction.CW)
            }
            IconPackVectorRenderer.SHAPE_HEX_CYBER -> {
                val inset = 0.24f
                outPath.moveTo(cx, bounds.top)
                outPath.lineTo(bounds.right - w * 0.06f, bounds.top + h * inset)
                outPath.lineTo(bounds.right - w * 0.06f, bounds.bottom - h * inset)
                outPath.lineTo(cx, bounds.bottom)
                outPath.lineTo(bounds.left + w * 0.06f, bounds.bottom - h * inset)
                outPath.lineTo(bounds.left + w * 0.06f, bounds.top + h * inset)
                outPath.close()
            }
            else -> {
                val k = 0.10f
                outPath.moveTo(cx, bounds.top)
                outPath.cubicTo(bounds.right - w * k, bounds.top, bounds.right, bounds.top + h * k, bounds.right, cy)
                outPath.cubicTo(bounds.right, bounds.bottom - h * k, bounds.right - w * k, bounds.bottom, cx, bounds.bottom)
                outPath.cubicTo(bounds.left + w * k, bounds.bottom, bounds.left, bounds.bottom - h * k, bounds.left, cy)
                outPath.cubicTo(bounds.left, bounds.top + h * k, bounds.left + w * k, bounds.top, cx, bounds.top)
                outPath.close()
            }
        }
    }

    private fun drawOutlineWhiteGlyph(
        canvasRef: Canvas,
        glyph: OutlineWhiteGlyph,
        cx: Float,
        cy: Float,
        r: Float,
        primaryArgb: Int,
        accentArgb: Int
    ) {
        val whiteStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xFFFFFFFF.toInt()
            this.style = Paint.Style.STROKE
            strokeWidth = (r * 0.135f).coerceAtLeast(2.2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val glowStroke = Paint(whiteStroke).apply {
            this.color = withAlpha(primaryArgb, 70)
            strokeWidth = (r * 0.25f).coerceAtLeast(4.0f)
        }
        val accentStroke = Paint(whiteStroke).apply {
            this.color = primaryArgb
            strokeWidth = (r * 0.125f).coerceAtLeast(2.0f)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = accentArgb
            this.style = Paint.Style.FILL
        }

        val path = Path()
        val rect = RectF()

        fun strokePath(targetPath: Path, useAccent: Boolean = false) {
            canvasRef.drawPath(targetPath, glowStroke)
            canvasRef.drawPath(targetPath, if (useAccent) accentStroke else whiteStroke)
        }

        when (glyph) {
            OutlineWhiteGlyph.PHONE -> {
                path.moveTo(cx - r * 0.62f, cy - r * 0.54f)
                path.quadTo(cx - r * 0.72f, cy + r * 0.12f, cx - r * 0.10f, cy + r * 0.58f)
                path.quadTo(cx + r * 0.28f, cy + r * 0.78f, cx + r * 0.64f, cy + r * 0.52f)
                path.lineTo(cx + r * 0.44f, cy + r * 0.24f)
                path.lineTo(cx + r * 0.18f, cy + r * 0.34f)
                path.quadTo(cx - r * 0.14f, cy + r * 0.16f, cx - r * 0.34f, cy - r * 0.18f)
                path.lineTo(cx - r * 0.24f, cy - r * 0.44f)
                path.close()
                strokePath(path)
            }
            OutlineWhiteGlyph.MESSAGES -> {
                rect.set(cx - r * 0.80f, cy - r * 0.64f, cx + r * 0.80f, cy + r * 0.38f)
                path.addRoundRect(rect, r * 0.26f, r * 0.26f, Path.Direction.CW)
                strokePath(path)
                val tail = Path().apply {
                    moveTo(cx - r * 0.34f, cy + r * 0.38f)
                    lineTo(cx - r * 0.56f, cy + r * 0.74f)
                    lineTo(cx - r * 0.04f, cy + r * 0.38f)
                }
                strokePath(tail)
                canvasRef.drawLine(cx - r * 0.42f, cy - r * 0.20f, cx + r * 0.42f, cy - r * 0.20f, accentStroke)
                canvasRef.drawLine(cx - r * 0.42f, cy + r * 0.08f, cx + r * 0.18f, cy + r * 0.08f, accentStroke)
            }
            OutlineWhiteGlyph.CAMERA -> {
                rect.set(cx - r * 0.82f, cy - r * 0.42f, cx + r * 0.82f, cy + r * 0.64f)
                path.addRoundRect(rect, r * 0.22f, r * 0.22f, Path.Direction.CW)
                strokePath(path)
                val topCap = Path().apply {
                    moveTo(cx - r * 0.34f, cy - r * 0.42f)
                    lineTo(cx - r * 0.20f, cy - r * 0.68f)
                    lineTo(cx + r * 0.20f, cy - r * 0.68f)
                    lineTo(cx + r * 0.34f, cy - r * 0.42f)
                }
                strokePath(topCap)
                canvasRef.drawCircle(cx, cy + r * 0.11f, r * 0.30f, whiteStroke)
                canvasRef.drawCircle(cx + r * 0.52f, cy - r * 0.18f, r * 0.08f, dotPaint)
            }
            OutlineWhiteGlyph.GALLERY -> {
                rect.set(cx - r * 0.78f, cy - r * 0.66f, cx + r * 0.78f, cy + r * 0.66f)
                path.addRoundRect(rect, r * 0.20f, r * 0.20f, Path.Direction.CW)
                strokePath(path)
                val mtn = Path().apply {
                    moveTo(cx - r * 0.64f, cy + r * 0.52f)
                    lineTo(cx - r * 0.18f, cy - r * 0.04f)
                    lineTo(cx + r * 0.18f, cy + r * 0.28f)
                    lineTo(cx + r * 0.44f, cy + r * 0.04f)
                    lineTo(cx + r * 0.66f, cy + r * 0.52f)
                }
                strokePath(mtn, useAccent = true)
                canvasRef.drawCircle(cx + r * 0.36f, cy - r * 0.30f, r * 0.12f, dotPaint)
            }
            OutlineWhiteGlyph.BROWSER -> {
                canvasRef.drawCircle(cx, cy, r * 0.76f, glowStroke)
                canvasRef.drawCircle(cx, cy, r * 0.76f, whiteStroke)
                canvasRef.drawOval(RectF(cx - r * 0.36f, cy - r * 0.76f, cx + r * 0.36f, cy + r * 0.76f), accentStroke)
                canvasRef.drawLine(cx - r * 0.74f, cy, cx + r * 0.74f, cy, whiteStroke)
                canvasRef.drawLine(cx - r * 0.62f, cy - r * 0.36f, cx + r * 0.62f, cy - r * 0.36f, whiteStroke)
                canvasRef.drawLine(cx - r * 0.62f, cy + r * 0.36f, cx + r * 0.62f, cy + r * 0.36f, whiteStroke)
            }
            OutlineWhiteGlyph.VIDEO_STREAM -> {
                rect.set(cx - r * 0.84f, cy - r * 0.58f, cx + r * 0.84f, cy + r * 0.58f)
                path.addRoundRect(rect, r * 0.26f, r * 0.26f, Path.Direction.CW)
                strokePath(path)
                val playTri = Path().apply {
                    moveTo(cx - r * 0.20f, cy - r * 0.28f)
                    lineTo(cx + r * 0.34f, cy)
                    lineTo(cx - r * 0.20f, cy + r * 0.28f)
                    close()
                }
                strokePath(playTri, useAccent = true)
            }
            OutlineWhiteGlyph.CHAT_SOCIAL -> {
                rect.set(cx - r * 0.78f, cy - r * 0.62f, cx + r * 0.78f, cy + r * 0.42f)
                path.addOval(rect, Path.Direction.CW)
                strokePath(path)
                val tail = Path().apply {
                    moveTo(cx + r * 0.10f, cy + r * 0.40f)
                    lineTo(cx - r * 0.16f, cy + r * 0.76f)
                    lineTo(cx + r * 0.40f, cy + r * 0.32f)
                }
                strokePath(tail)
                canvasRef.drawCircle(cx - r * 0.30f, cy - r * 0.10f, r * 0.09f, dotPaint)
                canvasRef.drawCircle(cx, cy - r * 0.10f, r * 0.09f, dotPaint)
                canvasRef.drawCircle(cx + r * 0.30f, cy - r * 0.10f, r * 0.09f, dotPaint)
            }
            OutlineWhiteGlyph.SETTINGS -> {
                canvasRef.drawCircle(cx, cy, r * 0.32f, accentStroke)
                canvasRef.drawCircle(cx, cy, r * 0.62f, whiteStroke)
                for (i in 0 until 8) {
                    val ang = Math.toRadians(i * 45.0)
                    canvasRef.drawLine(
                        cx + (cos(ang) * r * 0.62f).toFloat(),
                        cy + (sin(ang) * r * 0.62f).toFloat(),
                        cx + (cos(ang) * r * 0.84f).toFloat(),
                        cy + (sin(ang) * r * 0.84f).toFloat(),
                        whiteStroke
                    )
                }
            }
            OutlineWhiteGlyph.CLOCK -> {
                canvasRef.drawCircle(cx, cy, r * 0.76f, glowStroke)
                canvasRef.drawCircle(cx, cy, r * 0.76f, whiteStroke)
                canvasRef.drawLine(cx, cy, cx, cy - r * 0.44f, accentStroke)
                canvasRef.drawLine(cx, cy, cx + r * 0.34f, cy + r * 0.18f, whiteStroke)
                canvasRef.drawCircle(cx, cy, r * 0.08f, dotPaint)
            }
            OutlineWhiteGlyph.CALENDAR -> {
                rect.set(cx - r * 0.74f, cy - r * 0.54f, cx + r * 0.74f, cy + r * 0.70f)
                path.addRoundRect(rect, r * 0.18f, r * 0.18f, Path.Direction.CW)
                strokePath(path)
                canvasRef.drawLine(cx - r * 0.74f, cy - r * 0.16f, cx + r * 0.74f, cy - r * 0.16f, accentStroke)
                canvasRef.drawLine(cx - r * 0.36f, cy - r * 0.74f, cx - r * 0.36f, cy - r * 0.36f, whiteStroke)
                canvasRef.drawLine(cx + r * 0.36f, cy - r * 0.74f, cx + r * 0.36f, cy - r * 0.36f, whiteStroke)
                canvasRef.drawCircle(cx - r * 0.30f, cy + r * 0.16f, r * 0.08f, dotPaint)
                canvasRef.drawCircle(cx, cy + r * 0.16f, r * 0.08f, dotPaint)
                canvasRef.drawCircle(cx + r * 0.30f, cy + r * 0.16f, r * 0.08f, dotPaint)
            }
            OutlineWhiteGlyph.CALCULATOR -> {
                rect.set(cx - r * 0.64f, cy - r * 0.78f, cx + r * 0.64f, cy + r * 0.78f)
                path.addRoundRect(rect, r * 0.18f, r * 0.18f, Path.Direction.CW)
                strokePath(path)
                canvasRef.drawRoundRect(RectF(cx - r * 0.42f, cy - r * 0.56f, cx + r * 0.42f, cy - r * 0.24f), r * 0.08f, r * 0.08f, accentStroke)
                canvasRef.drawLine(cx - r * 0.36f, cy + r * 0.14f, cx - r * 0.08f, cy + r * 0.14f, whiteStroke)
                canvasRef.drawLine(cx - r * 0.22f, cy, cx - r * 0.22f, cy + r * 0.28f, whiteStroke)
                canvasRef.drawLine(cx + r * 0.08f, cy + r * 0.36f, cx + r * 0.38f, cy + r * 0.36f, accentStroke)
                canvasRef.drawLine(cx + r * 0.08f, cy + r * 0.52f, cx + r * 0.38f, cy + r * 0.52f, accentStroke)
            }
            OutlineWhiteGlyph.MUSIC -> {
                path.moveTo(cx - r * 0.22f, cy + r * 0.44f)
                path.lineTo(cx - r * 0.22f, cy - r * 0.52f)
                path.lineTo(cx + r * 0.52f, cy - r * 0.70f)
                path.lineTo(cx + r * 0.52f, cy + r * 0.28f)
                strokePath(path)
                canvasRef.drawCircle(cx - r * 0.42f, cy + r * 0.48f, r * 0.21f, accentStroke)
                canvasRef.drawCircle(cx + r * 0.32f, cy + r * 0.32f, r * 0.21f, accentStroke)
            }
            OutlineWhiteGlyph.MAPS -> {
                path.moveTo(cx, cy + r * 0.76f)
                path.cubicTo(cx - r * 0.66f, cy + r * 0.16f, cx - r * 0.66f, cy - r * 0.66f, cx, cy - r * 0.72f)
                path.cubicTo(cx + r * 0.66f, cy - r * 0.66f, cx + r * 0.66f, cy + r * 0.16f, cx, cy + r * 0.76f)
                path.close()
                strokePath(path)
                canvasRef.drawCircle(cx, cy - r * 0.16f, r * 0.22f, accentStroke)
            }
            OutlineWhiteGlyph.MAIL -> {
                rect.set(cx - r * 0.80f, cy - r * 0.54f, cx + r * 0.80f, cy + r * 0.54f)
                path.addRoundRect(rect, r * 0.18f, r * 0.18f, Path.Direction.CW)
                strokePath(path)
                val flap = Path().apply {
                    moveTo(cx - r * 0.74f, cy - r * 0.42f)
                    lineTo(cx, cy + r * 0.10f)
                    lineTo(cx + r * 0.74f, cy - r * 0.42f)
                }
                strokePath(flap, useAccent = true)
            }
            OutlineWhiteGlyph.FILES -> {
                path.moveTo(cx - r * 0.78f, cy - r * 0.54f)
                path.lineTo(cx - r * 0.20f, cy - r * 0.54f)
                path.lineTo(cx - r * 0.04f, cy - r * 0.32f)
                path.lineTo(cx + r * 0.78f, cy - r * 0.32f)
                path.lineTo(cx + r * 0.78f, cy + r * 0.58f)
                path.lineTo(cx - r * 0.78f, cy + r * 0.58f)
                path.close()
                strokePath(path)
                canvasRef.drawLine(cx - r * 0.46f, cy + r * 0.14f, cx + r * 0.46f, cy + r * 0.14f, accentStroke)
            }
            OutlineWhiteGlyph.NOTES -> {
                rect.set(cx - r * 0.64f, cy - r * 0.74f, cx + r * 0.64f, cy + r * 0.74f)
                path.addRoundRect(rect, r * 0.18f, r * 0.18f, Path.Direction.CW)
                strokePath(path)
                canvasRef.drawLine(cx - r * 0.36f, cy - r * 0.32f, cx + r * 0.36f, cy - r * 0.32f, accentStroke)
                canvasRef.drawLine(cx - r * 0.36f, cy, cx + r * 0.36f, cy, whiteStroke)
                canvasRef.drawLine(cx - r * 0.36f, cy + r * 0.32f, cx + r * 0.14f, cy + r * 0.32f, whiteStroke)
            }
            OutlineWhiteGlyph.CONTACTS -> {
                canvasRef.drawCircle(cx, cy - r * 0.32f, r * 0.26f, accentStroke)
                rect.set(cx - r * 0.66f, cy + r * 0.08f, cx + r * 0.66f, cy + r * 0.88f)
                path.addArc(rect, 180f, 180f)
                strokePath(path)
            }
            OutlineWhiteGlyph.WEATHER -> {
                canvasRef.drawCircle(cx + r * 0.28f, cy - r * 0.30f, r * 0.24f, accentStroke)
                rect.set(cx - r * 0.72f, cy - r * 0.16f, cx + r * 0.54f, cy + r * 0.52f)
                path.addRoundRect(rect, r * 0.34f, r * 0.34f, Path.Direction.CW)
                strokePath(path)
            }
            OutlineWhiteGlyph.APP_STORE -> {
                // Generic shopping bag outline (zero trademarked store logos)
                rect.set(cx - r * 0.66f, cy - r * 0.32f, cx + r * 0.66f, cy + r * 0.72f)
                path.addRoundRect(rect, r * 0.18f, r * 0.18f, Path.Direction.CW)
                strokePath(path)
                val handle = Path().apply {
                    addArc(RectF(cx - r * 0.34f, cy - r * 0.74f, cx + r * 0.34f, cy + r * 0.04f), 180f, 180f)
                }
                strokePath(handle, useAccent = true)
            }
            OutlineWhiteGlyph.NIRA_AI -> {
                path.moveTo(cx, cy - r * 0.72f)
                path.lineTo(cx + r * 0.44f, cy - r * 0.06f)
                path.lineTo(cx, cy + r * 0.44f)
                path.lineTo(cx - r * 0.44f, cy - r * 0.06f)
                path.close()
                strokePath(path)
                canvasRef.drawOval(RectF(cx - r * 0.64f, cy + r * 0.38f, cx + r * 0.64f, cy + r * 0.74f), accentStroke)
                canvasRef.drawCircle(cx, cy - r * 0.08f, r * 0.10f, dotPaint)
            }
            OutlineWhiteGlyph.PODCAST_AUDIO -> {
                canvasRef.drawCircle(cx, cy - r * 0.04f, r * 0.14f, dotPaint)
                path.addArc(RectF(cx - r * 0.42f, cy - r * 0.46f, cx + r * 0.42f, cy + r * 0.38f), 150f, 240f)
                strokePath(path, useAccent = true)
                val outerArc = Path().apply {
                    addArc(RectF(cx - r * 0.72f, cy - r * 0.74f, cx + r * 0.72f, cy + r * 0.66f), 145f, 250f)
                }
                strokePath(outerArc)
                canvasRef.drawLine(cx, cy + r * 0.24f, cx, cy + r * 0.72f, whiteStroke)
            }
            OutlineWhiteGlyph.WALLET_PAY -> {
                rect.set(cx - r * 0.78f, cy - r * 0.54f, cx + r * 0.78f, cy + r * 0.56f)
                path.addRoundRect(rect, r * 0.20f, r * 0.20f, Path.Direction.CW)
                strokePath(path)
                canvasRef.drawRoundRect(
                    RectF(cx + r * 0.24f, cy - r * 0.16f, cx + r * 0.78f, cy + r * 0.22f),
                    r * 0.12f,
                    r * 0.12f,
                    accentStroke
                )
                canvasRef.drawCircle(cx + r * 0.46f, cy + r * 0.03f, r * 0.07f, dotPaint)
            }
            OutlineWhiteGlyph.SHORT_REEL -> {
                rect.set(cx - r * 0.70f, cy - r * 0.70f, cx + r * 0.70f, cy + r * 0.70f)
                path.addRoundRect(rect, r * 0.22f, r * 0.22f, Path.Direction.CW)
                strokePath(path)
                canvasRef.drawLine(cx - r * 0.68f, cy - r * 0.26f, cx + r * 0.68f, cy - r * 0.26f, whiteStroke)
                val play = Path().apply {
                    moveTo(cx - r * 0.14f, cy + r * 0.02f)
                    lineTo(cx + r * 0.26f, cy + r * 0.24f)
                    lineTo(cx - r * 0.14f, cy + r * 0.46f)
                    close()
                }
                strokePath(play, useAccent = true)
            }
            OutlineWhiteGlyph.TRANSLATE_GLOBE -> {
                rect.set(cx - r * 0.78f, cy - r * 0.66f, cx + r * 0.18f, cy + r * 0.24f)
                path.addRoundRect(rect, r * 0.16f, r * 0.16f, Path.Direction.CW)
                strokePath(path)
                val secondBox = Path().apply {
                    addRoundRect(RectF(cx - r * 0.16f, cy - r * 0.18f, cx + r * 0.78f, cy + r * 0.68f), r * 0.16f, r * 0.16f, Path.Direction.CW)
                }
                strokePath(secondBox, useAccent = true)
                canvasRef.drawLine(cx - r * 0.54f, cy - r * 0.22f, cx - r * 0.08f, cy - r * 0.22f, whiteStroke)
                canvasRef.drawLine(cx + r * 0.08f, cy + r * 0.26f, cx + r * 0.54f, cy + r * 0.26f, whiteStroke)
            }
            OutlineWhiteGlyph.ALARM_TIMER -> {
                canvasRef.drawCircle(cx, cy + r * 0.08f, r * 0.64f, whiteStroke)
                canvasRef.drawLine(cx - r * 0.54f, cy - r * 0.64f, cx - r * 0.24f, cy - r * 0.44f, accentStroke)
                canvasRef.drawLine(cx + r * 0.54f, cy - r * 0.64f, cx + r * 0.24f, cy - r * 0.44f, accentStroke)
                canvasRef.drawLine(cx, cy + r * 0.08f, cx, cy - r * 0.26f, accentStroke)
                canvasRef.drawLine(cx, cy + r * 0.08f, cx + r * 0.28f, cy + r * 0.22f, whiteStroke)
            }
            OutlineWhiteGlyph.COMPASS_TOOLS -> {
                canvasRef.drawCircle(cx, cy, r * 0.76f, whiteStroke)
                val needle = Path().apply {
                    moveTo(cx + r * 0.34f, cy - r * 0.34f)
                    lineTo(cx + r * 0.10f, cy + r * 0.10f)
                    lineTo(cx - r * 0.34f, cy + r * 0.34f)
                    lineTo(cx - r * 0.10f, cy - r * 0.10f)
                    close()
                }
                strokePath(needle, useAccent = true)
                canvasRef.drawCircle(cx, cy, r * 0.07f, dotPaint)
            }
            OutlineWhiteGlyph.SECURITY_VAULT -> {
                path.moveTo(cx, cy - r * 0.76f)
                path.lineTo(cx + r * 0.66f, cy - r * 0.46f)
                path.lineTo(cx + r * 0.66f, cy + r * 0.06f)
                path.quadTo(cx + r * 0.62f, cy + r * 0.56f, cx, cy + r * 0.78f)
                path.quadTo(cx - r * 0.62f, cy + r * 0.56f, cx - r * 0.66f, cy + r * 0.06f)
                path.lineTo(cx - r * 0.66f, cy - r * 0.46f)
                path.close()
                strokePath(path)
                val check = Path().apply {
                    moveTo(cx - r * 0.28f, cy + r * 0.02f)
                    lineTo(cx - r * 0.06f, cy + r * 0.24f)
                    lineTo(cx + r * 0.32f, cy - r * 0.18f)
                }
                strokePath(check, useAccent = true)
            }
            OutlineWhiteGlyph.GAME_PAD -> {
                rect.set(cx - r * 0.80f, cy - r * 0.42f, cx + r * 0.80f, cy + r * 0.44f)
                path.addRoundRect(rect, r * 0.38f, r * 0.38f, Path.Direction.CW)
                strokePath(path)
                canvasRef.drawLine(cx - r * 0.48f, cy, cx - r * 0.20f, cy, whiteStroke)
                canvasRef.drawLine(cx - r * 0.34f, cy - r * 0.14f, cx - r * 0.34f, cy + r * 0.14f, whiteStroke)
                canvasRef.drawCircle(cx + r * 0.26f, cy - r * 0.10f, r * 0.08f, dotPaint)
                canvasRef.drawCircle(cx + r * 0.44f, cy + r * 0.10f, r * 0.08f, dotPaint)
            }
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

    private fun withAlpha(argb: Int, targetAlpha: Int): Int {
        return Color.argb(targetAlpha.coerceIn(0, 255), Color.red(argb), Color.green(argb), Color.blue(argb))
    }

    private fun boostAlpha(argb: Int, minAlpha: Int): Int {
        val cur = Color.alpha(argb)
        val effective = maxOf(cur, minAlpha).coerceIn(0, 255)
        return Color.argb(effective, Color.red(argb), Color.green(argb), Color.blue(argb))
    }
}
// EOF_VERIFIED: OutlineWhiteIconSet.kt
