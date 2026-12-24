package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Pure Additive On-Demand R2 Downloads UI Binder (V3.5.7 / VC 28).
 *
 * - Attached cleanly inside Tab 3 (`📚 Library`) alongside untouched `WidgetConfigUiBinder`.
 * - Lets users configure their Cloudflare R2 Catalog HTTPS URL (`$0` Egress), browse all 10
 *   downloadable launch theme packs, monitor SHA-256 download progress, see pack size &
 *   installed state, apply installed packs, or cleanly uninstall downloaded packs without
 *   ever touching user-imported videos or Smart Dock config.
 * - All network I/O runs strictly on a dedicated background thread (0 UI jank; 0 Service calls).
 */
object DownloadsTabUiBinder {

    class UiHandles(
        private val refreshAction: (entitlements: UserEntitlements) -> Unit,
        private val releaseAction: () -> Unit
    ) {
        fun refresh(entitlements: UserEntitlements) {
            refreshAction(entitlements)
        }

        fun release() {
            releaseAction()
        }
    }

    fun attachDownloadsSection(
        activity: Activity,
        parent: LinearLayout,
        onOpenThemePreview: (ThemeSetManifest) -> Unit,
        onVaultChanged: () -> Unit
    ): UiHandles {
        val mainHandler = Handler(Looper.getMainLooper())
        val ioExecutor = Executors.newSingleThreadExecutor { runnable: Runnable ->
            Thread(runnable, "NiraR2Downloads").apply { isDaemon = true }
        }
        var released = false
        var activeCatalog: ThemeCloudDownloadManager.R2ThemeCatalog =
            ThemeCloudDownloadManager.buildOfflineCatalogFallback()
        var latestEntitlements = UserEntitlements.defaultFree()
        var downloadingThemeId: String? = null
        var downloadingPercent = 0
        var downloadingStage = ""

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun formatBytesCompact(bytes: Long): String {
            return if (bytes >= 1024L * 1024L) {
                String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            } else {
                "${(bytes / 1024L).coerceAtLeast(1L)} KB"
            }
        }

        parent.addView(
            NiraUiTokens.makeSectionHeader(
                context = activity,
                glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
                title = activity.getString(R.string.downloads_header_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
            )
        )
        parent.addView(TextView(activity).apply {
            text = activity.getString(R.string.downloads_header_subtitle)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(10))
        })

        // R2 Endpoint & Vault Summary Card
        val r2Card = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.SPARK_ICON_PORT,
            title = activity.getString(R.string.downloads_r2_card_title),
            accentArgb = NiraUiTokens.COLOR_ACCENT_EMERALD
        )
        val r2StatusLabel = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(8))
        }
        r2Card.addView(r2StatusLabel)

        val r2BtnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val btnSyncCatalog = Button(activity).apply {
            text = activity.getString(R.string.downloads_btn_refresh_catalog)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(
                activity,
                NiraUiTokens.COLOR_ACCENT_CYAN,
                NiraUiTokens.COLOR_ACCENT_CYAN,
                10
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.3f).apply { marginEnd = dp(6) }
        }
        val btnConfigR2Url = Button(activity).apply {
            text = activity.getString(R.string.downloads_btn_config_r2)
            isAllCaps = false
            textSize = 11.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(
                activity,
                0xFF10243E.toInt(),
                NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.9f)
        }
        r2BtnRow.addView(btnSyncCatalog)
        r2BtnRow.addView(btnConfigR2Url)
        r2Card.addView(r2BtnRow)
        parent.addView(r2Card)

        val packListHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        parent.addView(packListHost)

        // Named local fun declared BEFORE callers (Kotlin 2.2.10 K2 safe)
        fun rebuildPackList() {
            if (released || activity.isFinishing || activity.isDestroyed) return
            val preferThai = LocalePrefHelper.isThaiEffective(activity)
            val configuredUrl = WallpaperPrefs.getR2CatalogUrl(activity)
            val hasR2Url = PatchSecurityValidator.isValidHttpsUrl(configuredUrl)
            val allSets = ThemeLaunchCatalogV357.listAllLaunchSets(activity)
            val activeSetId = WallpaperPrefs.getActiveThemeSetId(activity)

            var installedCount = 0
            var installedBytes = 0L
            for (desc in ThemeLaunchCatalogV357.LAUNCH_DESCRIPTORS) {
                val st = ThemeCloudDownloadManager.inspectInstalledPackStatus(activity, desc.themeId)
                if (st.isInstalledInVault) {
                    installedCount++
                    installedBytes += st.totalBytes
                }
            }

            r2StatusLabel.text = if (hasR2Url) {
                activity.getString(
                    R.string.downloads_r2_status_connected,
                    activeCatalog.catalogVersion,
                    installedCount,
                    formatBytesCompact(installedBytes)
                )
            } else {
                activity.getString(
                    R.string.downloads_r2_status_offline,
                    installedCount,
                    formatBytesCompact(installedBytes)
                )
            }

            packListHost.removeAllViews()
            val packById = activeCatalog.packs.associateBy { p: ThemeCloudDownloadManager.R2ThemePackSpec -> p.themeId }

            for (themeSet in allSets) {
                val desc = ThemeLaunchCatalogV357.findDescriptor(themeSet.themeId)
                val installed = ThemeCloudDownloadManager.inspectInstalledPackStatus(activity, themeSet.themeId)
                val remotePack = packById[themeSet.themeId] ?: ThemeCloudDownloadManager.R2ThemePackSpec(
                    themeId = themeSet.themeId,
                    packVersion = "3.5.7-bundled",
                    totalSizeBytes = (desc?.estimatedR2SizeKb ?: 1200).toLong() * 1024L
                )
                val owned = ThemeLaunchCatalogV357.isThemeSetOwned(themeSet, latestEntitlements)
                val isDownloadingThis = downloadingThemeId == themeSet.themeId
                val isActive = themeSet.themeId == activeSetId

                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = NiraUiTokens.makeGlassCard(
                        activity,
                        bgColor = if (installed.isInstalledInVault) 0xE60B2236.toInt() else NiraUiTokens.surfaceCardColor(activity),
                        borderColor = if (installed.isInstalledInVault) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                        radiusDp = 14
                    )
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }

                val titleRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                val segBadge = if (desc?.audienceSegment == LaunchAudienceSegment.CORE_FANBASE) {
                    activity.getString(R.string.store_badge_fanbase)
                } else {
                    activity.getString(R.string.store_badge_mass)
                }
                titleRow.addView(TextView(activity).apply {
                    text = (if (isActive) "● " else "") + ThemeLaunchCatalogV357.getLocalizedTitle(activity, themeSet)
                    NiraUiTokens.applyTitleStyle(this, sizeSp = 13f)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                titleRow.addView(TextView(activity).apply {
                    text = segBadge
                    setTextColor(themeSet.sharedTokens.accentArgb)
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                })
                card.addView(titleRow)

                val sizeText = if (installed.isInstalledInVault) {
                    activity.getString(
                        R.string.downloads_pack_installed_meta,
                        installed.fileCount,
                        formatBytesCompact(installed.totalBytes),
                        installed.packVersion.ifEmpty { remotePack.packVersion }
                    )
                } else {
                    activity.getString(
                        R.string.downloads_pack_remote_meta,
                        formatBytesCompact(remotePack.totalSizeBytes.coerceAtLeast(1024L)),
                        if (owned) activity.getString(R.string.downloads_state_ready_offline) else activity.getString(R.string.downloads_state_locked)
                    )
                }
                card.addView(TextView(activity).apply {
                    text = sizeText
                    NiraUiTokens.applyCaptionStyle(
                        this,
                        sizeSp = 10f,
                        color = if (installed.isInstalledInVault) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_TEXT_CAPTION
                    )
                    setPadding(0, dp(3), 0, dp(6))
                })

                if (isDownloadingThis) {
                    card.addView(ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                        max = 100
                        progress = downloadingPercent.coerceIn(0, 100)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(8)
                        ).apply { bottomMargin = dp(4) }
                    })
                    card.addView(TextView(activity).apply {
                        text = "$downloadingStage ($downloadingPercent%)"
                        NiraUiTokens.applyCaptionStyle(this, sizeSp = 9.5f, color = NiraUiTokens.COLOR_ACCENT_CYAN)
                        typeface = Typeface.MONOSPACE
                        setPadding(0, 0, 0, dp(6))
                    })
                }

                val btnRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }

                btnRow.addView(Button(activity).apply {
                    text = activity.getString(R.string.downloads_btn_preview)
                    isAllCaps = false
                    textSize = 10.5f
                    setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
                    background = NiraUiTokens.makePill(activity, 0xFF10243E.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 9)
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(6) }
                    setOnClickListener { onOpenThemePreview(themeSet) }
                })

                if (installed.isInstalledInVault) {
                    btnRow.addView(Button(activity).apply {
                        text = activity.getString(R.string.downloads_btn_uninstall)
                        isAllCaps = false
                        textSize = 10.5f
                        isEnabled = downloadingThemeId == null
                        setTextColor(0xFFFFB4C2.toInt())
                        background = NiraUiTokens.makePill(activity, 0xFF2B1018.toInt(), 0xFF7A2838.toInt(), 9)
                        layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f)
                        setOnClickListener {
                            val res = ThemeCloudDownloadManager.uninstallThemePack(activity, themeSet.themeId)
                            Toast.makeText(activity, res.localizedMessage(preferThai), Toast.LENGTH_SHORT).show()
                            onVaultChanged()
                            rebuildPackList()
                        }
                    })
                } else {
                    val canDownloadRemote = hasR2Url && (remotePack.files.isNotEmpty() || remotePack.archiveUrl.isNotBlank())
                    btnRow.addView(Button(activity).apply {
                        text = when {
                            isDownloadingThis -> activity.getString(R.string.downloads_btn_downloading, downloadingPercent)
                            canDownloadRemote -> activity.getString(R.string.downloads_btn_download_r2)
                            else -> activity.getString(R.string.downloads_btn_bundled_ok)
                        }
                        isAllCaps = false
                        textSize = 10.5f
                        isEnabled = downloadingThemeId == null
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        setTextColor(if (canDownloadRemote) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_ACCENT_EMERALD)
                        background = NiraUiTokens.makePill(
                            activity,
                            if (canDownloadRemote) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF0A2420.toInt(),
                            if (canDownloadRemote) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_ACCENT_EMERALD,
                            9
                        )
                        layoutParams = LinearLayout.LayoutParams(0, dp(34), 1.25f)
                        setOnClickListener {
                            if (!canDownloadRemote) {
                                Toast.makeText(
                                    activity,
                                    activity.getString(R.string.downloads_toast_bundled_ready),
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@setOnClickListener
                            }
                            downloadingThemeId = themeSet.themeId
                            downloadingPercent = 5
                            downloadingStage = "Connecting R2"
                            rebuildPackList()
                            ioExecutor.execute {
                                val res = ThemeCloudDownloadManager.downloadAndInstallPackFromR2(
                                    context = activity.applicationContext,
                                    pack = remotePack,
                                    r2BaseUrl = activeCatalog.r2BaseUrl.ifBlank { configuredUrl },
                                    onProgress = { prog: ThemeCloudDownloadManager.DownloadProgress ->
                                        mainHandler.post {
                                            if (released) return@post
                                            downloadingPercent = prog.percent
                                            downloadingStage = prog.stageLabel
                                            rebuildPackList()
                                        }
                                    }
                                )
                                mainHandler.post {
                                    if (released) return@post
                                    downloadingThemeId = null
                                    downloadingPercent = 0
                                    downloadingStage = ""
                                    Toast.makeText(activity, res.localizedMessage(preferThai), Toast.LENGTH_LONG).show()
                                    if (res.success) onVaultChanged()
                                    rebuildPackList()
                                }
                            }
                        }
                    })
                }

                card.addView(btnRow)
                packListHost.addView(card)
            }
        }

        btnSyncCatalog.setOnClickListener {
            val url = WallpaperPrefs.getR2CatalogUrl(activity)
            if (!PatchSecurityValidator.isValidHttpsUrl(url)) {
                Toast.makeText(activity, activity.getString(R.string.downloads_toast_set_r2_first), Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            btnSyncCatalog.isEnabled = false
            ioExecutor.execute {
                val (catalog, code) = ThemeCloudDownloadManager.fetchR2CatalogHttps(activity.applicationContext, url)
                mainHandler.post {
                    if (released) return@post
                    btnSyncCatalog.isEnabled = true
                    if (catalog != null) {
                        activeCatalog = catalog
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.downloads_toast_catalog_synced, catalog.packs.size),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.downloads_toast_catalog_failed, code),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    rebuildPackList()
                }
            }
        }

        btnConfigR2Url.setOnClickListener {
            val input = EditText(activity).apply {
                setText(WallpaperPrefs.getR2CatalogUrl(activity))
                hint = activity.getString(R.string.downloads_r2_url_hint)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                isSingleLine = true
            }
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.downloads_r2_dialog_title))
                .setMessage(activity.getString(R.string.downloads_r2_dialog_msg))
                .setView(input)
                .setPositiveButton(activity.getString(R.string.common_save)) { _, _ ->
                    val raw = input.text?.toString()?.trim().orEmpty()
                    if (raw.isEmpty()) {
                        WallpaperPrefs.setR2CatalogUrl(activity, "")
                        activeCatalog = ThemeCloudDownloadManager.buildOfflineCatalogFallback()
                        Toast.makeText(activity, activity.getString(R.string.downloads_r2_cleared_toast), Toast.LENGTH_SHORT).show()
                        rebuildPackList()
                    } else if (PatchSecurityValidator.isValidHttpsUrl(raw)) {
                        WallpaperPrefs.setR2CatalogUrl(activity, raw)
                        Toast.makeText(activity, activity.getString(R.string.downloads_r2_saved_toast), Toast.LENGTH_SHORT).show()
                        rebuildPackList()
                    } else {
                        Toast.makeText(activity, activity.getString(R.string.ota_error_https_only), Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton(activity.getString(R.string.common_cancel), null)
                .show()
        }

        rebuildPackList()

        return UiHandles(
            refreshAction = { ent: UserEntitlements ->
                latestEntitlements = ent
                rebuildPackList()
            },
            releaseAction = {
                released = true
                mainHandler.removeCallbacksAndMessages(null)
                ioExecutor.shutdownNow()
            }
        )
    }
}
// EOF_VERIFIED: DownloadsTabUiBinder.kt
