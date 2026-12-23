package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Cyber Glass Frost & Obsidian Neon Home Icon Studio UI Binder (V3.4.5 / VC 21).
 * Plugs directly into Tab 2 (WidgetConfigUiBinder.kt) without bloating MainActivity.kt:
 * - Adaptive App Icon V3.4.5 4-Mask Live Preview (Normal / Circle / Squircle / Material You Monochrome)
 * - Style Selector (Cyber Glass Frost / Obsidian Neon), 4 Shapes, 4 Accent Sync Modes
 * - Live 4x5 Grid Preview of all 20 Curated Vector Apps with 1-Tap Home Shortcut Pinning
 * - Strictly tracks and recycles every preview Bitmap on refresh and release() (0 Memory Leak).
 */
object IconPackUiBinder {

    class UiHandles(
        private val refreshAction: (batteryPct: Int, charging: Boolean) -> Unit,
        private val releaseAction: () -> Unit
    ) {
        fun refresh(batteryPct: Int, charging: Boolean) {
            refreshAction(batteryPct, charging)
        }

        fun release() {
            releaseAction()
        }
    }

    fun attachIconStudioSection(
        activity: Activity,
        parent: LinearLayout,
        onIconStyleChanged: () -> Unit
    ): UiHandles {
        val previewBitmaps = ArrayList<Bitmap>(24)
        var lastBatteryPct = 72
        var lastCharging = false

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recycleAllPreviewBitmaps() {
            for (bmp in previewBitmaps) {
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Throwable) {
                }
            }
            previewBitmaps.clear()
        }

        // Card 1: Adaptive App Icon V3.4.5 3-Layer Live Preview
        val adaptiveCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.SPARK_ICON_PORT,
            title = activity.getString(R.string.icon_adaptive_title),
            accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
        )
        adaptiveCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.icon_adaptive_desc)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_8))
        })
        val adaptivePreviewRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        adaptiveCard.addView(adaptivePreviewRow)
        parent.addView(adaptiveCard)

        // Card 2: Vector Home Icon Controls (2 Styles x 4 Shapes x 4 Accent Modes)
        val controlCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
            title = activity.getString(R.string.icon_control_title),
            accentArgb = NiraUiTokens.COLOR_ACCENT_EMERALD
        )

        controlCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.icon_label_style)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
        })
        val styleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        controlCard.addView(styleRow)

        controlCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.icon_label_shape)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
        })
        val shapeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_8) }
        }
        controlCard.addView(shapeRow)

        controlCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.icon_label_accent)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_4))
        })
        val accentRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(NiraUiTokens.SP_4) }
        }
        controlCard.addView(accentRow)

        val statusSummaryText = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFF9AC5E8.toInt())
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(NiraUiTokens.SP_4), 0, 0)
        }
        controlCard.addView(statusSummaryText)
        parent.addView(controlCard)

        // Card 3: Live 20-App Vector Grid (Tap any icon -> 1-Tap Pin Shortcut)
        val gridCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.WIDGET_GRID,
            title = activity.getString(R.string.icon_grid_title),
            accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
        )
        gridCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.icon_grid_desc)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f)
            setPadding(0, 0, 0, dp(NiraUiTokens.SP_8))
        })
        val iconGridContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        gridCard.addView(iconGridContainer)
        gridCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.icon_vivo_note, HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = 0xFFF5D487.toInt())
            setPadding(0, dp(NiraUiTokens.SP_8), 0, 0)
        })
        parent.addView(gridCard)

        fun openIconPinDialog(
            item: CuratedVectorAppItem,
            style: String,
            shape: String,
            accentArgb: Int
        ) {
            if (activity.isFinishing || activity.isDestroyed) return
            val available = HomeShortcutPinHelper.isTargetAppAvailable(activity, item)
            val dialogBmp = IconPackVectorRenderer.renderVectorIcon(
                glyphType = item.glyphType,
                style = style,
                shape = shape,
                accentArgb = accentArgb,
                sizePx = IconPackVectorRenderer.DEFAULT_ICON_PX
            )
            val dlgRoot = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(20), dp(16), dp(20), dp(8))
            }
            dlgRoot.addView(ImageView(activity).apply {
                setImageBitmap(dialogBmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = item.labelTh
                layoutParams = LinearLayout.LayoutParams(dp(96), dp(96)).apply {
                    bottomMargin = dp(10)
                }
            })
            dlgRoot.addView(TextView(activity).apply {
                text = if (available) {
                    activity.getString(R.string.icon_pin_ready, item.labelTh, item.labelEn)
                } else {
                    activity.getString(R.string.icon_not_installed, item.labelTh)
                }
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(6))
            })
            dlgRoot.addView(TextView(activity).apply {
                text = HomeShortcutPinHelper.VIVO_PIN_GUARD_HINT_TH
                textSize = 10.5f
                gravity = Gravity.CENTER
            })

            val dlg = AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.icon_dialog_title, item.labelTh))
                .setView(dlgRoot)
                .setNegativeButton(activity.getString(R.string.common_close), null)
                .setNeutralButton(activity.getString(R.string.icon_btn_test_launch)) { _, _ ->
                    val res = HomeShortcutPinHelper.launchTargetAppSafely(activity, item)
                    Toast.makeText(activity, res.messageTh, Toast.LENGTH_SHORT).show()
                }
                .setPositiveButton(activity.getString(R.string.icon_btn_pin_1tap)) { _, _ ->
                    val res = HomeShortcutPinHelper.requestPinVectorShortcut(
                        context = activity,
                        item = item,
                        style = style,
                        shape = shape,
                        accentArgb = accentArgb
                    )
                    Toast.makeText(activity, res.messageTh, Toast.LENGTH_LONG).show()
                }
                .create()
            dlg.setOnDismissListener {
                try {
                    if (!dialogBmp.isRecycled) dialogBmp.recycle()
                } catch (_: Throwable) {
                }
            }
            dlg.show()
        }

        val refreshFn: (Int, Boolean) -> Unit = { batPct: Int, charging: Boolean ->
            if (!activity.isFinishing && !activity.isDestroyed) {
                lastBatteryPct = batPct
                lastCharging = charging

                val curStyle = WallpaperPrefs.getIconPackStyle(activity)
                val curShape = WallpaperPrefs.getIconPackShape(activity)
                val curAccentMode = WallpaperPrefs.getIconPackAccentMode(activity)
                val accentArgb = IconPackVectorRenderer.resolveAccentArgb(
                    context = activity,
                    accentMode = curAccentMode,
                    batteryPct = lastBatteryPct,
                    isCharging = lastCharging
                )

                // Sync active V3.4.5 icon style into SmartDockBitmapRenderer (zero touch to SmartDockStateManager!)
                SmartDockBitmapRenderer.syncIconStyleFromPrefs(activity, accentArgb)

                statusSummaryText.text = "Style=$curStyle | Shape=$curShape | Accent=$curAccentMode | 20 Vector Icons"

                // 1. Style Selector (2 Styles)
                styleRow.removeAllViews()
                val styleSpecs = listOf(
                    IconPackVectorRenderer.STYLE_CYBER_GLASS to "Cyber Glass Frost",
                    IconPackVectorRenderer.STYLE_OBSIDIAN_NEON to "Obsidian Neon"
                )
                for ((key, lbl) in styleSpecs) {
                    val sel = key == curStyle
                    styleRow.addView(Button(activity).apply {
                        text = lbl
                        isAllCaps = false
                        textSize = 11f
                        typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                        background = NiraUiTokens.makePill(
                            activity,
                            if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                            if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                            10
                        )
                        layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
                        setPadding(dp(4), 0, dp(4), 0)
                        setOnClickListener {
                            WallpaperPrefs.setIconPackStyle(activity, key)
                            onIconStyleChanged()
                        }
                    })
                }

                // 2. Shape Selector (4 Shapes)
                shapeRow.removeAllViews()
                val shapeSpecs = listOf(
                    IconPackVectorRenderer.SHAPE_SQUIRCLE to "Squircle",
                    IconPackVectorRenderer.SHAPE_ROUNDED_SQUARE to activity.getString(R.string.icon_shape_rounded),
                    IconPackVectorRenderer.SHAPE_CIRCLE to activity.getString(R.string.icon_shape_circle),
                    IconPackVectorRenderer.SHAPE_HEX_CYBER to activity.getString(R.string.icon_shape_hex)
                )
                for ((key, lbl) in shapeSpecs) {
                    val sel = key == curShape
                    shapeRow.addView(Button(activity).apply {
                        text = lbl
                        isAllCaps = false
                        textSize = 10f
                        typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                        background = NiraUiTokens.makePill(
                            activity,
                            if (sel) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                            if (sel) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                            9
                        )
                        layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                        setPadding(dp(2), 0, dp(2), 0)
                        setOnClickListener {
                            WallpaperPrefs.setIconPackShape(activity, key)
                            onIconStyleChanged()
                        }
                    })
                }

                // 3. Accent Sync Selector (4 Modes)
                accentRow.removeAllViews()
                val accentSpecs = listOf(
                    IconPackVectorRenderer.ACCENT_THEME to activity.getString(R.string.icon_accent_theme),
                    IconPackVectorRenderer.ACCENT_BATTERY to activity.getString(R.string.icon_accent_battery),
                    IconPackVectorRenderer.ACCENT_WEATHER to activity.getString(R.string.icon_accent_weather),
                    IconPackVectorRenderer.ACCENT_ROYAL_GOLD to activity.getString(R.string.icon_accent_gold)
                )
                for ((key, lbl) in accentSpecs) {
                    val sel = key == curAccentMode
                    accentRow.addView(Button(activity).apply {
                        text = lbl
                        isAllCaps = false
                        textSize = 10f
                        typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                        background = NiraUiTokens.makePill(
                            activity,
                            if (sel) NiraUiTokens.COLOR_ACCENT_ROYAL else 0xFF102038.toInt(),
                            if (sel) NiraUiTokens.COLOR_ACCENT_ROYAL else NiraUiTokens.COLOR_BORDER_SUBTLE,
                            9
                        )
                        layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                        setPadding(dp(2), 0, dp(2), 0)
                        setOnClickListener {
                            WallpaperPrefs.setIconPackAccentMode(activity, key)
                            onIconStyleChanged()
                        }
                    })
                }

                // Recycle previous previews before rebuilding all 4 Adaptive + 20 Vector Icon Bitmaps
                recycleAllPreviewBitmaps()

                // 4. Rebuild 4 Adaptive App Icon Previews
                adaptivePreviewRow.removeAllViews()
                for (maskType in IconPackVectorRenderer.AdaptiveMaskType.values()) {
                    val bmp = IconPackVectorRenderer.renderAdaptiveIconPreview(maskType, accentArgb, sizePx = 128)
                    previewBitmaps.add(bmp)
                    val col = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    col.addView(ImageView(activity).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = maskType.labelTh
                        layoutParams = LinearLayout.LayoutParams(dp(52), dp(52)).apply {
                            bottomMargin = dp(4)
                        }
                    })
                    col.addView(TextView(activity).apply {
                        text = maskType.labelTh
                        NiraUiTokens.applyCaptionStyle(this, sizeSp = 9.5f)
                        gravity = Gravity.CENTER
                        isSingleLine = true
                    })
                    adaptivePreviewRow.addView(col)
                }

                // 5. Rebuild 4x5 Live Preview Grid of 20 Curated Vector Apps
                iconGridContainer.removeAllViews()
                val apps = IconPackRegistry.CURATED_20_APPS
                val cols = 4
                var idx = 0
                while (idx < apps.size) {
                    val row = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(8) }
                    }
                    for (c in 0 until cols) {
                        val item = apps.getOrNull(idx + c)
                        val cell = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER_HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            setPadding(dp(2), dp(4), dp(2), dp(4))
                        }
                        if (item != null) {
                            val bmp = IconPackVectorRenderer.renderVectorIcon(
                                glyphType = item.glyphType,
                                style = curStyle,
                                shape = curShape,
                                accentArgb = accentArgb,
                                sizePx = 128
                            )
                            previewBitmaps.add(bmp)
                            cell.addView(ImageView(activity).apply {
                                setImageBitmap(bmp)
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                contentDescription = item.labelTh
                                layoutParams = LinearLayout.LayoutParams(dp(50), dp(50)).apply {
                                    bottomMargin = dp(3)
                                }
                            })
                            cell.addView(TextView(activity).apply {
                                text = item.labelTh
                                NiraUiTokens.applyCaptionStyle(this, sizeSp = 9.5f, color = NiraUiTokens.COLOR_TEXT_LABEL)
                                gravity = Gravity.CENTER
                                isSingleLine = true
                            })
                            cell.setOnClickListener {
                                openIconPinDialog(item, curStyle, curShape, accentArgb)
                            }
                        }
                        row.addView(cell)
                    }
                    iconGridContainer.addView(row)
                    idx += cols
                }
            }
        }

        return UiHandles(refreshFn, { recycleAllPreviewBitmaps() })
    }
}
// EOF_VERIFIED: IconPackUiBinder.kt
