package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * 03 Apply Hub Screen (V3.5.2 / VC 23 — Unified 3-Step Checklist UI).
 * Opened from ThemePreviewUiBinder for owned 4-in-1 theme sets:
 *   Step 1: Set Live Wallpaper (Dual-Scene Lock -> Home 350ms, Pre-Blur 16px, Dim 0%)
 *   Step 2: Pin Matching Smart Dock 4x2 Widget (1-tap Cyber Command Deck + Music Controls)
 *   Step 3: Quick-Pin 4-6 OUTLINE_WHITE Home Icon Shortcuts + Expanded 28-App Catalog
 *           + vivo / Android Home Shortcut permission helper hint & App Info shortcut.
 * Strictly recycles every preview Bitmap on dismiss (0 Memory Leak) & passes Kotlin 2.2.10 K2 lint.
 */
object ApplyHubUiBinder {

    private const val STEP_BIT_WALLPAPER = 1
    private const val STEP_BIT_WIDGET = 2
    private const val STEP_BIT_ICONS = 4

    fun showApplyHubDialog(
        activity: Activity,
        themeSet: ThemeSetManifest,
        onApplyWallpaperClick: (ThemeSetManifest) -> Unit,
        onSyncSmartDock: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val previewBitmaps = ArrayList<Bitmap>(10)
        val iconShape = OutlineWhiteIconSet.resolveShapeFromThemeSet(themeSet)
        val primaryArgb = themeSet.sharedTokens.primaryArgb
        val accentArgb = themeSet.sharedTokens.accentArgb

        var stepsMask = if (WallpaperPrefs.getApplyHubLastThemeId(activity) == themeSet.themeId) {
            WallpaperPrefs.getApplyHubStepsMask(activity)
        } else {
            0
        }
        var pinnedIconsCount = 0

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recycleAllBitmaps() {
            for (bmp in previewBitmaps) {
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Throwable) {
                }
            }
            previewBitmaps.clear()
        }

        fun persistProgress(newMask: Int) {
            stepsMask = newMask
            WallpaperPrefs.setApplyHubProgress(activity, themeSet.themeId, stepsMask)
        }

        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF040812.toInt())
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        // Top Bar
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        topBar.addView(Button(activity).apply {
            text = "← ปิด"
            isAllCaps = false
            textSize = 11.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF102038.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(10)
            }
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { dialog.dismiss() }
        })
        val headerCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerCol.addView(TextView(activity).apply {
            text = "Apply Hub • ${themeSet.name}"
            NiraUiTokens.applyTitleStyle(this, sizeSp = 15.5f)
        })
        val progressBadge = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = primaryArgb)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        headerCol.addView(progressBadge)
        topBar.addView(headerCol)
        root.addView(topBar)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // Step 1 Card: Live Wallpaper (Dual-Scene Lock -> Home 350ms)
        val step1Card = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
            title = "ขั้นที่ 1 • ตั้งค่า Live Wallpaper (Lock -> Home 350ms)",
            accentArgb = primaryArgb
        )
        val step1Status = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(8))
        }
        val btnStep1 = Button(activity).apply {
            text = "⚡ ตั้งค่า Live Wallpaper ตอนนี้"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(activity, primaryArgb, primaryArgb, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        }
        step1Card.addView(step1Status)
        step1Card.addView(btnStep1)
        body.addView(step1Card)

        // Step 2 Card: Pin Matching Smart Dock 4x2 Widget (with Music Controls)
        val step2Card = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.WIDGET_GRID,
            title = "ขั้นที่ 2 • ปักหมุดวิดเจ็ต Smart Dock 4×2 (พร้อมปุ่มเพลง)",
            accentArgb = NiraUiTokens.COLOR_ACCENT_EMERALD
        )
        val deckPreviewBmp = SmartDockBitmapRenderer.renderCyberDeckBackground(
            accentArgb = primaryArgb,
            secondaryArgb = accentArgb,
            batteryPct = 86,
            charging = false,
            glassOpacity = 0.65f,
            glassMode = WallpaperPrefs.WIDGET_GLASS_FROST_65,
            weatherSummaryLabel = "Bangkok 30C PM18"
        )
        previewBitmaps.add(deckPreviewBmp)
        step2Card.addView(ImageView(activity).apply {
            setImageBitmap(deckPreviewBmp)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Smart Dock 4x2 Preview"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(104)).apply {
                bottomMargin = dp(6)
            }
        })
        val step2Status = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f)
            setPadding(0, 0, 0, dp(8))
        }
        val btnStep2 = Button(activity).apply {
            text = "🧩 ปักหมุด Smart Dock 4×2 (1 แตะ)"
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(
                activity,
                NiraUiTokens.COLOR_ACCENT_EMERALD,
                NiraUiTokens.COLOR_ACCENT_EMERALD,
                12
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        }
        step2Card.addView(step2Status)
        step2Card.addView(btnStep2)
        body.addView(step2Card)

        // Step 3 Card: Quick-Pin 4-6 OUTLINE_WHITE Home Icon Shortcuts + vivo Permission Helper
        val step3Card = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.SPARK_ICON_PORT,
            title = "ขั้นที่ 3 • ปักหมุดไอคอน Outline White (6 แอปด่วน / ทั้งหมด 28 แอป)",
            accentArgb = accentArgb
        )
        val step3Status = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f)
            setPadding(0, 0, 0, dp(8))
        }
        step3Card.addView(step3Status)

        val quickGrid = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        step3Card.addView(quickGrid)

        val btnBrowseAll28 = Button(activity).apply {
            text = "✨ ดูและปักหมุดไอคอน Outline White ทั้งหมด (${OutlineWhiteIconSet.EXPANDED_28_APPS.size} แอป)"
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF10243E.toInt(), accentArgb, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)).apply {
                bottomMargin = dp(8)
            }
        }
        step3Card.addView(btnBrowseAll28)

        // vivo / Android Home Shortcut Permission Helper Box
        val vivoHelperBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = NiraUiTokens.makeGlassCard(
                activity,
                bgColor = 0xCC161C2C.toInt(),
                borderColor = 0x88F5D061.toInt(),
                radiusDp = 12
            )
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val vivoPrefix = if (HomeShortcutPinHelper.isVivoDevice()) {
            "ตรวจพบเครื่อง vivo / iQOO — "
        } else {
            "คำแนะนำ vivo / Android — "
        }
        vivoHelperBox.addView(TextView(activity).apply {
            text = "$vivoPrefix${HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH}"
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = 0xFFF5D487.toInt())
            setPadding(0, 0, 0, dp(6))
        })
        vivoHelperBox.addView(Button(activity).apply {
            text = "⚙ เปิดหน้าตั้งค่าสิทธิ์แอป (ทางลัดหน้าจอหลัก)"
            isAllCaps = false
            textSize = 10.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF1A253B.toInt(), 0x99F5D061.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34))
            setOnClickListener { openAppPermissionSettings(activity) }
        })
        step3Card.addView(vivoHelperBox)
        body.addView(step3Card)

        // Named local functions declared BEFORE callers (Kotlin 2.2.10 K2 safe)
        fun refreshChecklistUi() {
            val done1 = (stepsMask and STEP_BIT_WALLPAPER) != 0
            val done2 = (stepsMask and STEP_BIT_WIDGET) != 0
            val done3 = (stepsMask and STEP_BIT_ICONS) != 0
            val totalDone = (if (done1) 1 else 0) + (if (done2) 1 else 0) + (if (done3) 1 else 0)
            progressBadge.text = "ความคืบหน้าชุด 4-in-1: $totalDone/3 ขั้นตอน • ${themeSet.iconSet.glyphStyle} (${themeSet.iconSet.shape})"

            step1Status.text = if (done1) {
                "✓ ตั้งค่าซิงก์ Dual-Scene (Lock คมชัด -> Home เบลอ ${themeSet.homeScreen.blurRadius}px / ${themeSet.homeScreen.transitionMs}ms) แล้ว"
            } else {
                "แนะนำ: เลือก 'หน้าจอหลักและหน้าจอล็อก' เพื่อใช้งาน Dual-Scene Lock -> Home ${themeSet.homeScreen.transitionMs}ms"
            }
            step1Status.setTextColor(if (done1) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_TEXT_CAPTION)

            step2Status.text = if (done2) {
                "✓ ส่งคำขอปักหมุด Smart Dock 4×2 พร้อมปุ่มเพลง ⏮ ⏯ ⏭ แล้ว (Zero NotificationListener)"
            } else {
                "วิดเจ็ต 4×2 แสดงนาฬิกา + แบต + PM2.5 + ปุ่มคุมเพลงมาตรฐาน AudioManager + 6 แอปโปรด"
            }
            step2Status.setTextColor(if (done2) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_TEXT_CAPTION)

            step3Status.text = if (done3) {
                "✓ ปักหมุดไอคอน Outline White แล้ว ($pinnedIconsCount ไอคอนในรอบนี้) — แตะเพิ่มได้ตลอด"
            } else {
                "แตะไอคอนด้านล่างเพื่อปักหมุด 4–6 แอปยอดนิยมลงหน้าโฮม (เวกเตอร์ล้วน 0 MB PNG Bloat)"
            }
            step3Status.setTextColor(if (done3) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_TEXT_CAPTION)
        }

        fun handleQuickPin(item: OutlineWhiteAppItem) {
            val res = OutlineWhiteIconSet.requestPinOutlineShortcut(activity, item, themeSet)
            Toast.makeText(activity, res.messageTh, Toast.LENGTH_LONG).show()
            if (res.success) {
                pinnedIconsCount += 1
                persistProgress(stepsMask or STEP_BIT_ICONS)
                refreshChecklistUi()
            }
        }

        fun openAll28IconsDialog() {
            if (activity.isFinishing || activity.isDestroyed) return
            val modalBitmaps = ArrayList<Bitmap>(OutlineWhiteIconSet.EXPANDED_28_APPS.size)
            val dlgScroll = ScrollView(activity)
            val dlgGrid = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }
            val allApps = OutlineWhiteIconSet.EXPANDED_28_APPS
            var rowIdx = 0
            while (rowIdx < allApps.size) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                for (c in 0 until 4) {
                    val item = allApps.getOrNull(rowIdx + c)
                    val cell = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        setPadding(dp(2), dp(4), dp(2), dp(4))
                    }
                    if (item != null) {
                        val iconBmp = OutlineWhiteIconSet.renderOutlineWhiteIcon(
                            glyph = item.glyph,
                            shape = iconShape,
                            sharedTokens = themeSet.sharedTokens,
                            sizePx = 120
                        )
                        modalBitmaps.add(iconBmp)
                        cell.addView(ImageView(activity).apply {
                            setImageBitmap(iconBmp)
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            contentDescription = item.labelTh
                            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                                bottomMargin = dp(3)
                            }
                        })
                        cell.addView(TextView(activity).apply {
                            text = item.labelTh
                            textSize = 9.5f
                            gravity = Gravity.CENTER
                            isSingleLine = true
                        })
                        cell.setOnClickListener { handleQuickPin(item) }
                    }
                    row.addView(cell)
                }
                dlgGrid.addView(row)
                rowIdx += 4
            }
            dlgScroll.addView(dlgGrid)
            val allDlg = AlertDialog.Builder(activity)
                .setTitle("ชุดไอคอน Outline White (${allApps.size} แอป)")
                .setView(dlgScroll)
                .setNegativeButton("ปิด", null)
                .create()
            allDlg.setOnDismissListener {
                for (bmp in modalBitmaps) {
                    try {
                        if (!bmp.isRecycled) bmp.recycle()
                    } catch (_: Throwable) {
                    }
                }
                modalBitmaps.clear()
            }
            allDlg.show()
        }

        // Populate 6 Quick-Pin Icons (2 rows x 3 columns)
        val quickApps = OutlineWhiteIconSet.quickPinDefaultApps()
        var idx = 0
        while (idx < quickApps.size) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            for (c in 0 until 3) {
                val item = quickApps.getOrNull(idx + c)
                val cell = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = NiraUiTokens.makeGlassCard(
                        activity,
                        bgColor = 0xAA0C182B.toInt(),
                        borderColor = NiraUiTokens.COLOR_BORDER_SUBTLE,
                        radiusDp = 12
                    )
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c < 2) marginEnd = dp(6)
                    }
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                }
                if (item != null) {
                    val iconBmp = OutlineWhiteIconSet.renderOutlineWhiteIcon(
                        glyph = item.glyph,
                        shape = iconShape,
                        sharedTokens = themeSet.sharedTokens,
                        sizePx = 128
                    )
                    previewBitmaps.add(iconBmp)
                    cell.addView(ImageView(activity).apply {
                        setImageBitmap(iconBmp)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = item.labelTh
                        layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                            bottomMargin = dp(4)
                        }
                    })
                    cell.addView(TextView(activity).apply {
                        text = item.labelTh
                        NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = NiraUiTokens.COLOR_TEXT_TITLE)
                        gravity = Gravity.CENTER
                        isSingleLine = true
                    })
                    cell.addView(TextView(activity).apply {
                        text = "+ ปักหมุด"
                        NiraUiTokens.applyCaptionStyle(this, sizeSp = 9f, color = primaryArgb)
                        gravity = Gravity.CENTER
                    })
                    cell.setOnClickListener { handleQuickPin(item) }
                }
                row.addView(cell)
            }
            quickGrid.addView(row)
            idx += 3
        }

        // Bind Step 1 / Step 2 / Step 3 Actions
        btnStep1.setOnClickListener {
            themeSet.applySharedTokensToLocalPrefs(activity)
            if (themeSet.linkedEngineMode != WallpaperPrefs.THEME_USER_VIDEO) {
                WallpaperPrefs.setVideoHudOverlayEnabled(activity, false)
            }
            WallpaperPrefs.setDualSceneEnabled(activity, true)
            WallpaperPrefs.setHomeBlurEnabled(activity, themeSet.homeScreen.blurRadius > 0)
            persistProgress(stepsMask or STEP_BIT_WALLPAPER)
            refreshChecklistUi()
            Toast.makeText(
                activity,
                "แนะนำ: เลือก 'หน้าจอหลักและหน้าจอล็อก' เพื่อใช้งาน Dual-Scene Lock -> Home ${themeSet.homeScreen.transitionMs}ms",
                Toast.LENGTH_LONG
            ).show()
            onApplyWallpaperClick(themeSet)
        }

        btnStep2.setOnClickListener {
            themeSet.applySharedTokensToLocalPrefs(activity)
            onSyncSmartDock()
            MusicControlBridge.bindAllCyberDeckMusicControls(activity)
            val pinned = SmartDockStateManager.requestPinWidget(activity, CyberCommandDeckProvider::class.java)
            if (pinned) {
                persistProgress(stepsMask or STEP_BIT_WIDGET)
                refreshChecklistUi()
                Toast.makeText(
                    activity,
                    "ส่งคำขอวาง Smart Dock 4×2 (พร้อมปุ่มเพลง) ลงหน้าโฮมแล้ว",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(
                    activity,
                    "หาก Launcher ไม่เด้งหน้าต่างปักหมุด ให้แตะค้างหน้าโฮม -> วิดเจ็ต -> เลือก NIRA Cyber Command Deck (4x2)",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        btnBrowseAll28.setOnClickListener { openAll28IconsDialog() }

        refreshChecklistUi()

        scroll.addView(body)
        root.addView(scroll)

        // Bottom Done Bar
        val doneBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        doneBar.addView(Button(activity).apply {
            text = "✓ เสร็จสิ้น Apply Hub"
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(activity, primaryArgb, primaryArgb, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
            setOnClickListener {
                onSyncSmartDock()
                MusicControlBridge.bindAllCyberDeckMusicControls(activity)
                dialog.dismiss()
            }
        })
        root.addView(doneBar)

        dialog.setContentView(root)
        dialog.setOnDismissListener { recycleAllBitmaps() }
        dialog.show()
    }

    private fun openAppPermissionSettings(activity: Activity) {
        try {
            val settingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                this.data = Uri.fromParts("package", activity.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(settingsIntent)
        } catch (_: Throwable) {
            Toast.makeText(activity, HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH, Toast.LENGTH_LONG).show()
        }
    }
}
// EOF_VERIFIED: ApplyHubUiBinder.kt
