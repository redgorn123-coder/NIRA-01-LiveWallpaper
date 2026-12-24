package com.nira.livewallpaper

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * V3.5.7 (VC 28) 10-Theme Global Launch Store UI Binder (60% Mass Premium / 40% Core Fanbase).
 *
 * - Pure Additive upgrade wired in unlocked MainActivity.kt (leaving locked ThemeStoreUiBinder.kt
 *   and ThemeStoreCatalog.kt 100% untouched).
 * - Displays bilingual EN/TH titles, subtitles, tags, 60/40 Mass vs Fanbase badges, Play Billing
 *   PPP localized `formattedPrice` (with EN/TH sideload fallback), R2 vault installed indicator,
 *   and a 1-tap jump to the Downloads tab.
 * - Cleanly tracks and recycles all preview Bitmaps on refresh and release().
 */
object ThemeLaunchStoreUiBinder {

    class UiHandles(
        private val refreshAction: (entitlements: UserEntitlements, livePrices: Map<String, String>) -> Unit,
        private val releaseAction: () -> Unit
    ) {
        fun refresh(entitlements: UserEntitlements, livePrices: Map<String, String>) {
            refreshAction(entitlements, livePrices)
        }

        fun release() {
            releaseAction()
        }
    }

    fun attachStoreTab(
        activity: Activity,
        parent: LinearLayout,
        onProClick: () -> Unit,
        onDownloadsClick: () -> Unit,
        onThemeCardClick: (ThemeSetManifest) -> Unit,
        onCreateMyThemeClick: () -> Unit = {}
    ): UiHandles {
        val thumbBitmaps = ArrayList<Bitmap>(12)
        var selectedCategory = ThemeSetManifest.CAT_ALL
        var searchQuery = ""
        var latestEntitlements = UserEntitlements.defaultFree()
        var latestLivePrices: Map<String, String> = emptyMap()

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recycleThumbs() {
            for (bmp in thumbBitmaps) {
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Throwable) {
                }
            }
            thumbBitmaps.clear()
        }

        // Top Search Bar + Downloads Shortcut + Gold PRO Button
        val topSearchRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val searchInput = EditText(activity).apply {
            hint = activity.getString(R.string.store_search_hint)
            setHintTextColor(0xFF6B85A4.toInt())
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            textSize = 12f
            isSingleLine = true
            background = NiraUiTokens.makePill(activity, 0xFF0A1426.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 14)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) }
        }
        val btnDownloads = Button(activity).apply {
            text = "☁️ R2"
            isAllCaps = false
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF0E1F38.toInt(), NiraUiTokens.COLOR_ACCENT_CYAN, 14)
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(42)).apply { marginEnd = dp(6) }
            setPadding(dp(2), 0, dp(2), 0)
            setOnClickListener { onDownloadsClick() }
        }
        val btnPro = Button(activity).apply {
            text = "★ PRO"
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = NiraUiTokens.makePill(activity, 0xFFF5D061.toInt(), 0xFFFFE699.toInt(), 14)
            layoutParams = LinearLayout.LayoutParams(dp(68), dp(42))
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { onProClick() }
        }
        topSearchRow.addView(searchInput)
        topSearchRow.addView(btnDownloads)
        topSearchRow.addView(btnPro)
        parent.addView(topSearchRow)

        // Queue 4A Single Entry CTA: "+ Create My Theme" / "+ สร้างธีมของฉัน" (3-Tap Local-Only Photo Studio)
        parent.addView(Button(activity).apply {
            text = activity.getString(R.string.studio_cta_create_my_theme)
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(
                activity,
                NiraUiTokens.COLOR_ACCENT_EMERALD,
                NiraUiTokens.COLOR_ACCENT_EMERALD,
                14
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(42)
            ).apply { bottomMargin = dp(10) }
            setOnClickListener { onCreateMyThemeClick() }
        })

        // Category Filter Row (All | Mass | NIRA 2.5D | Minimal | Live)
        val catRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        parent.addView(catRow)

        // Featured 4-in-1 Hero Card Host
        val heroHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        parent.addView(heroHost)

        // Launch Themes 2-Column Grid Header + Host
        parent.addView(
            NiraUiTokens.makeSectionHeader(
                context = activity,
                glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
                title = activity.getString(R.string.store_launch_10_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
            )
        )
        val gridHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        parent.addView(gridHost)

        // Named local fun declared BEFORE callers (Kotlin 2.2.10 K2 safe)
        fun rebuildUi() {
            if (!activity.isFinishing && !activity.isDestroyed) {
                recycleThumbs()
                val preferThai = LocalePrefHelper.isThaiEffective(activity)
                val freeLabel = activity.getString(R.string.store_price_free)
                val ownedLabel = activity.getString(R.string.store_price_owned)

                // 1. Category Pills
                catRow.removeAllViews()
                val cats = listOf(
                    ThemeSetManifest.CAT_ALL to activity.getString(R.string.store_cat_all),
                    ThemeLaunchCatalogV357.CAT_MASS_PREMIUM to activity.getString(R.string.store_cat_mass),
                    ThemeSetManifest.CAT_CHARACTER to activity.getString(R.string.store_cat_character),
                    ThemeSetManifest.CAT_MINIMAL to activity.getString(R.string.store_cat_minimal),
                    ThemeSetManifest.CAT_LIVE to "Live"
                )
                for ((catKey, catLbl) in cats) {
                    val sel = catKey == selectedCategory
                    catRow.addView(Button(activity).apply {
                        text = catLbl
                        isAllCaps = false
                        textSize = 10f
                        isSingleLine = true
                        typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                        background = NiraUiTokens.makePill(
                            activity,
                            if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF0E1B30.toInt(),
                            if (sel) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                            12
                        )
                        layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                        setPadding(dp(2), 0, dp(2), 0)
                        setOnClickListener {
                            selectedCategory = catKey
                            rebuildUi()
                        }
                    })
                }

                // 2. Featured 4-in-1 Hero Card (Locked Sandbox Flagship)
                heroHost.removeAllViews()
                val flagship = ThemeStoreCatalog.loadFlagshipFromAsset(activity)
                val activeSetId = WallpaperPrefs.getActiveThemeSetId(activity)
                val heroBmp = ThemePreviewUiBinder.renderPreviewSceneBitmap(flagship, isHomeMode = false, widthPx = 220, heightPx = 300)
                thumbBitmaps.add(heroBmp)

                val heroCard = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = NiraUiTokens.makeGlassCard(
                        activity,
                        bgColor = 0xE60B182D.toInt(),
                        borderColor = flagship.sharedTokens.primaryArgb,
                        radiusDp = 18
                    )
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    setOnClickListener { onThemeCardClick(flagship) }
                }
                heroCard.addView(ImageView(activity).apply {
                    setImageBitmap(heroBmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = ThemeLaunchCatalogV357.getLocalizedTitle(activity, flagship)
                    layoutParams = LinearLayout.LayoutParams(dp(86), dp(116)).apply { marginEnd = dp(12) }
                })
                val heroInfo = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                heroInfo.addView(TextView(activity).apply {
                    text = "FEATURED 4-IN-1 • ★ ${flagship.rating}"
                    setTextColor(flagship.sharedTokens.accentArgb)
                    textSize = 10f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                })
                heroInfo.addView(TextView(activity).apply {
                    text = ThemeLaunchCatalogV357.getLocalizedTitle(activity, flagship)
                    NiraUiTokens.applyTitleStyle(this, sizeSp = 15.5f)
                    setPadding(0, dp(2), 0, dp(2))
                })
                heroInfo.addView(TextView(activity).apply {
                    text = ThemeLaunchCatalogV357.getLocalizedSubtitle(activity, flagship)
                    NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f)
                    setPadding(0, 0, 0, dp(6))
                })
                heroInfo.addView(TextView(activity).apply {
                    val activeTag = if (flagship.themeId == activeSetId) activity.getString(R.string.store_badge_active) else ""
                    val tagsLbl = ThemeLaunchCatalogV357.getLocalizedTags(flagship, preferThai).joinToString(" • ")
                    val priceLbl = ThemeLaunchCatalogV357.resolvePriceBadgeLabel(
                        flagship, latestEntitlements, latestLivePrices, preferThai, freeLabel, ownedLabel
                    )
                    text = "$tagsLbl | $priceLbl$activeTag"
                    setTextColor(flagship.sharedTokens.primaryArgb)
                    textSize = 10.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                })
                heroCard.addView(heroInfo)
                heroHost.addView(heroCard)

                // 3. 10-Theme Launch Grid (2 Columns)
                gridHost.removeAllViews()
                val filtered = ThemeLaunchCatalogV357.filterLaunchSets(activity, selectedCategory, searchQuery, preferThai)
                if (filtered.isEmpty()) {
                    gridHost.addView(TextView(activity).apply {
                        text = activity.getString(R.string.store_empty_search)
                        NiraUiTokens.applyCaptionStyle(this, sizeSp = 12f)
                        gravity = Gravity.CENTER
                        setPadding(0, dp(16), 0, dp(16))
                    })
                } else {
                    var i = 0
                    while (i < filtered.size) {
                        val row = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(10) }
                        }
                        for (c in 0 until 2) {
                            val item = filtered.getOrNull(i + c)
                            if (item == null) {
                                row.addView(LinearLayout(activity).apply {
                                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                                })
                                continue
                            }
                            val isActive = item.themeId == activeSetId
                            val desc = ThemeLaunchCatalogV357.findDescriptor(item.themeId)
                            val vaultInstalled = ThemeCloudDownloadManager.inspectInstalledPackStatus(activity, item.themeId).isInstalledInVault
                            val thumb = ThemePreviewUiBinder.renderPreviewSceneBitmap(item, isHomeMode = false, widthPx = 220, heightPx = 260)
                            thumbBitmaps.add(thumb)

                            val card = LinearLayout(activity).apply {
                                orientation = LinearLayout.VERTICAL
                                background = NiraUiTokens.makeGlassCard(
                                    activity,
                                    bgColor = if (isActive) 0xE60F243E.toInt() else NiraUiTokens.surfaceCardColor(activity),
                                    borderColor = if (isActive) item.sharedTokens.primaryArgb else NiraUiTokens.COLOR_BORDER_SUBTLE,
                                    radiusDp = 16
                                )
                                setPadding(dp(8), dp(8), dp(8), dp(8))
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                    if (c == 0) marginEnd = dp(8)
                                }
                                setOnClickListener { onThemeCardClick(item) }
                            }
                            card.addView(ImageView(activity).apply {
                                setImageBitmap(thumb)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                contentDescription = ThemeLaunchCatalogV357.getLocalizedTitle(activity, item)
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    dp(132)
                                ).apply { bottomMargin = dp(6) }
                            })
                            card.addView(TextView(activity).apply {
                                text = (if (isActive) "● " else "") + ThemeLaunchCatalogV357.getLocalizedTitle(activity, item)
                                NiraUiTokens.applyTitleStyle(this, sizeSp = 12.2f)
                                isSingleLine = true
                            })
                            val segTag = if (desc?.audienceSegment == LaunchAudienceSegment.CORE_FANBASE) {
                                activity.getString(R.string.store_badge_fanbase)
                            } else {
                                activity.getString(R.string.store_badge_mass)
                            }
                            val dlTag = if (vaultInstalled) " • R2✓" else ""
                            card.addView(TextView(activity).apply {
                                text = "$segTag$dlTag"
                                NiraUiTokens.applyCaptionStyle(this, sizeSp = 9.2f, color = 0xFF93B3D0.toInt())
                                isSingleLine = true
                            })
                            val badgeRow = LinearLayout(activity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { topMargin = dp(3) }
                            }
                            badgeRow.addView(TextView(activity).apply {
                                text = "★ ${item.rating}"
                                NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = item.sharedTokens.accentArgb)
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            })
                            val owned = ThemeLaunchCatalogV357.isThemeSetOwned(item, latestEntitlements)
                            badgeRow.addView(TextView(activity).apply {
                                text = ThemeLaunchCatalogV357.resolvePriceBadgeLabel(
                                    item, latestEntitlements, latestLivePrices, preferThai, freeLabel, ownedLabel
                                )
                                setTextColor(if (item.pricing.isFree || owned) NiraUiTokens.COLOR_ACCENT_EMERALD else item.sharedTokens.accentArgb)
                                textSize = 10.5f
                                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                            })
                            card.addView(badgeRow)
                            row.addView(card)
                        }
                        gridHost.addView(row)
                        i += 2
                    }
                }
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                rebuildUi()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        return UiHandles(
            refreshAction = { ent: UserEntitlements, prices: Map<String, String> ->
                latestEntitlements = ent
                latestLivePrices = prices
                rebuildUi()
            },
            releaseAction = { recycleThumbs() }
        )
    }
}
// EOF_VERIFIED: ThemeLaunchStoreUiBinder.kt
