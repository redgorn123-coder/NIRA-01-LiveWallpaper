package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Modular UI Binder for Global Weather FX, Night AMOLED & Dual-Scene Cards (V3.5.6 / VC 27):
 * 1) Global Weather Reactive FX Card:
 *    - Searchable 220+ Global Zero-GPS Cities grouped by 6 regions (`GlobalCityRegistry`)
 *    - Local-Only `°C / °F` Temperature Unit toggle synced to Widgets & Live Wallpaper Depth Clock
 *    - Commercial Weather Proxy Adapter (`CommercialWeatherProxyClient`, 0 API keys in APK, 0 Open-Meteo)
 *    - Graceful unconfigured-proxy notice, provider attribution banner & 5 1-Tap Simulation Presets
 * 2) Auto Day/Night AMOLED & Quick Settings Tile Card (Event-Driven Schedule + 3 QS Tile Modes)
 * 3) Lock vs Home Dual-Scene Card (4 Lock Presets + 1-Tap Static Lock Companion FLAG_LOCK)
 *
 * Uses strict `isBinding` guard so state updates never fire re-entrant callbacks during cold start.
 */
object WeatherFxUiBinder {
    private const val COLOR_CARD_BG = 0xCC0D182B.toInt()
    private const val COLOR_BORDER = 0xFF203856.toInt()
    private const val COLOR_CYBER = 0xFF00E5FF.toInt()
    private const val COLOR_EMERALD = 0xFF0DF5AD.toInt()
    private const val COLOR_ROYAL = 0xFFF5B82E.toInt()
    private const val COLOR_DANGER = 0xFFFF6B4A.toInt()

    private val weatherIoExecutor = Executors.newSingleThreadExecutor { runnable: Runnable ->
        Thread(runnable, "NiraLiveWeatherUI").apply { isDaemon = true }
    }

    class UiHandles(
        private val refreshAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }
    }

    fun attachV340Cards(
        activity: Activity,
        parent: LinearLayout,
        onStateChanged: (hotReloadImmediate: Boolean) -> Unit
    ): UiHandles {
        var isBinding = true
        val preferThai = LocalePrefHelper.isThaiEffective(activity)

        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            activity.resources.displayMetrics
        ).toInt()

        fun glass(bg: Int, border: Int, radiusDp: Int = 10): GradientDrawable {
            return GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(radiusDp).toFloat()
                setStroke(dp(1), border)
            }
        }

        fun makeCard(title: String): LinearLayout {
            return LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = glass(COLOR_CARD_BG, COLOR_BORDER, 14)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                addView(TextView(activity).apply {
                    text = title
                    setTextColor(0xFFB9E5FF.toInt())
                    textSize = 12.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    setPadding(0, 0, 0, dp(6))
                })
            }
        }

        fun makeLabel(txt: String): TextView {
            return TextView(activity).apply {
                text = txt
                setTextColor(0xFF93B3D0.toInt())
                textSize = 11f
                setPadding(0, dp(2), 0, dp(4))
            }
        }

        fun makeSwitchRow(
            label: String,
            initial: Boolean,
            onToggle: (Boolean) -> Unit
        ): Pair<LinearLayout, Switch> {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            row.addView(TextView(activity).apply {
                text = label
                setTextColor(0xFFD6ECFF.toInt())
                textSize = 11.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            })
            val sw = Switch(activity).apply {
                isChecked = initial
                setOnCheckedChangeListener { _, checked: Boolean ->
                    if (!isBinding && !activity.isFinishing && !activity.isDestroyed) {
                        onToggle(checked)
                    }
                }
            }
            row.addView(sw)
            return row to sw
        }

        fun showGlobalCityPickerDialog() {
            if (activity.isFinishing || activity.isDestroyed) return
            var selectedRegion = CityRegion.ALL
            var currentMatches: List<GlobalCity> = GlobalCityRegistry.ALL_CITIES

            val container = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(8))
            }

            val searchBox = EditText(activity).apply {
                hint = activity.getString(R.string.weather_city_search_hint)
                isSingleLine = true
                textSize = 12.5f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            container.addView(searchBox)

            val regionScroll = HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val regionRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            regionScroll.addView(regionRow)
            container.addView(regionScroll)

            val emptyLabel = TextView(activity).apply {
                text = activity.getString(R.string.weather_city_no_match)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
                visibility = View.GONE
            }
            container.addView(emptyLabel)

            val listAdapter = ArrayAdapter<String>(
                activity,
                android.R.layout.simple_list_item_1,
                ArrayList<String>(GlobalCityRegistry.ALL_CITIES.size)
            )
            val listView = ListView(activity).apply {
                adapter = listAdapter
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(320)
                )
            }
            container.addView(listView)

            fun refreshFilteredCities() {
                val query = searchBox.text?.toString().orEmpty()
                currentMatches = GlobalCityRegistry.filterCities(query, selectedRegion)
                listAdapter.clear()
                for (city in currentMatches) {
                    listAdapter.add(city.displayLabel(preferThai))
                }
                listAdapter.notifyDataSetChanged()
                emptyLabel.visibility = if (currentMatches.isEmpty()) View.VISIBLE else View.GONE
                listView.visibility = if (currentMatches.isEmpty()) View.GONE else View.VISIBLE
            }

            fun rebuildRegionChips() {
                regionRow.removeAllViews()
                for (reg in CityRegion.values()) {
                    val isSel = reg == selectedRegion
                    val chipCount = GlobalCityRegistry.countByRegion(reg)
                    regionRow.addView(Button(activity).apply {
                        text = "${reg.label(preferThai)} ($chipCount)"
                        isAllCaps = false
                        textSize = 10.5f
                        typeface = Typeface.create(Typeface.SANS_SERIF, if (isSel) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (isSel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                        background = glass(
                            if (isSel) COLOR_CYBER else 0xFF102038.toInt(),
                            if (isSel) COLOR_CYBER else 0xFF285582.toInt(),
                            9
                        )
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            dp(32)
                        ).apply { marginEnd = dp(6) }
                        setPadding(dp(10), 0, dp(10), 0)
                        setOnClickListener {
                            selectedRegion = reg
                            rebuildRegionChips()
                            refreshFilteredCities()
                        }
                    })
                }
            }

            rebuildRegionChips()
            refreshFilteredCities()

            searchBox.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    refreshFilteredCities()
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            val pickerDialog = AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.weather_city_dialog_title, GlobalCityRegistry.ALL_CITIES.size))
                .setView(container)
                .setNegativeButton(activity.getString(R.string.common_close), null)
                .create()

            listView.setOnItemClickListener { _, _, position: Int, _ ->
                val picked = currentMatches.getOrNull(position) ?: return@setOnItemClickListener
                val curSnap = WeatherStateStore.getCachedSnapshot(activity)
                WeatherStateStore.saveSnapshot(
                    activity,
                    curSnap.copy(
                        provinceCode = picked.code,
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
                SmartDockStateManager.broadcastSync(activity)
                onStateChanged(false)
                Toast.makeText(
                    activity,
                    activity.getString(R.string.weather_city_selected_toast, picked.displayLabel(preferThai)),
                    Toast.LENGTH_SHORT
                ).show()
                pickerDialog.dismiss()
            }

            pickerDialog.show()
        }

        // =====================================================================
        // CARD 1: Global Weather Reactive FX (220+ Cities, °C/°F, Commercial Proxy)
        // =====================================================================
        val weatherCard = makeCard(activity.getString(R.string.weather_card_title))
        val weatherStatusText = TextView(activity).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(4))
        }
        weatherCard.addView(weatherStatusText)

        val attributionText = TextView(activity).apply {
            setTextColor(0xFF7FA6CC.toInt())
            textSize = 10f
            setPadding(0, 0, 0, dp(6))
            visibility = View.GONE
        }
        weatherCard.addView(attributionText)

        val fxMasterPair = makeSwitchRow(
            activity.getString(R.string.weather_switch_master),
            WallpaperPrefs.isWeatherFxEnabled(activity)
        ) { checked: Boolean ->
            WallpaperPrefs.setWeatherFxEnabled(activity, checked)
            if (checked) {
                val cur = WeatherStateStore.getCachedSnapshot(activity)
                if (cur.fxIntensity == WeatherFxIntensity.OFF) {
                    WeatherStateStore.updateFxIntensity(activity, WeatherFxIntensity.SUBTLE)
                }
            }
            WeatherSyncScheduler.reconcileSchedule(activity)
            onStateChanged(false)
        }
        val weatherFxSwitch = fxMasterPair.second
        weatherCard.addView(fxMasterPair.first)

        // °C / °F Temperature Unit Selector (Local-Only, synced to Widgets & Live Wallpaper Depth Clock)
        weatherCard.addView(makeLabel(activity.getString(R.string.weather_label_unit)))
        val tempUnitRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        weatherCard.addView(tempUnitRow)

        // Mode Switch: Simulation <-> Commercial Weather Proxy
        weatherCard.addView(makeLabel(activity.getString(R.string.weather_label_source_mode)))
        val sourceModeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        weatherCard.addView(sourceModeRow)

        val liveSyncControlsCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        val unconfiguredNoticeText = TextView(activity).apply {
            text = activity.getString(R.string.weather_proxy_unconfigured_banner)
            setTextColor(0xFFFFD685.toInt())
            textSize = 10.5f
            background = glass(0x662B1E08, 0x99F5B82E.toInt(), 9)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
            visibility = View.GONE
        }
        liveSyncControlsCol.addView(unconfiguredNoticeText)

        liveSyncControlsCol.addView(makeLabel(activity.getString(R.string.weather_label_sync_interval)))
        val syncIntervalRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        liveSyncControlsCol.addView(syncIntervalRow)

        val liveActionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        val btnSyncWeatherNow = Button(activity).apply {
            text = activity.getString(R.string.weather_btn_sync_now)
            isAllCaps = false
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = glass(COLOR_EMERALD, 0xFF66FFD0.toInt(), 9)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.45f).apply { marginEnd = dp(4) }
            setOnClickListener {
                val waitSec = CommercialWeatherProxyClient.remainingManualCooldownSec(activity)
                if (waitSec > 0L) {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.weather_toast_cooldown, waitSec),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                isEnabled = false
                text = activity.getString(R.string.weather_btn_syncing)
                WallpaperPrefs.setWeatherLiveApiEnabled(activity, true)
                WallpaperPrefs.setWeatherFxEnabled(activity, true)
                WeatherSyncScheduler.reconcileSchedule(activity)
                weatherIoExecutor.execute {
                    val outcome = CommercialWeatherProxyClient.syncCurrentCityNow(activity, recordManualStamp = true)
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            isEnabled = true
                            text = activity.getString(R.string.weather_btn_sync_now)
                            SmartDockStateManager.broadcastSync(activity)
                            onStateChanged(false)
                            Toast.makeText(
                                activity,
                                outcome.localizedMessage(LocalePrefHelper.isThaiEffective(activity)),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }
        val btnProxyConfig = Button(activity).apply {
            text = activity.getString(R.string.weather_btn_proxy)
            isAllCaps = false
            textSize = 10.5f
            setTextColor(0xFFDCEFFF.toInt())
            background = glass(0xFF10243E.toInt(), 0xFF285582.toInt(), 9)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.75f)
            setOnClickListener {
                val input = EditText(activity).apply {
                    setText(WallpaperPrefs.getWeatherCustomProxyUrl(activity))
                    hint = activity.getString(R.string.weather_proxy_hint)
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                    textSize = 12f
                }
                AlertDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.weather_proxy_dialog_title))
                    .setMessage(activity.getString(R.string.weather_proxy_dialog_msg))
                    .setView(input)
                    .setNegativeButton(activity.getString(R.string.common_cancel), null)
                    .setPositiveButton(activity.getString(R.string.common_save)) { _, _ ->
                        val raw = input.text?.toString()?.trim().orEmpty()
                        if (raw.isNotEmpty() && !CommercialWeatherProxyClient.isValidCommercialProxyUrl(raw)) {
                            Toast.makeText(
                                activity,
                                activity.getString(R.string.weather_proxy_invalid_toast),
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            WallpaperPrefs.setWeatherCustomProxyUrl(activity, raw)
                            onStateChanged(false)
                            Toast.makeText(
                                activity,
                                if (raw.isEmpty()) {
                                    activity.getString(R.string.weather_proxy_cleared_toast)
                                } else {
                                    activity.getString(R.string.weather_proxy_saved_toast)
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    .show()
            }
        }
        liveActionRow.addView(btnSyncWeatherNow)
        liveActionRow.addView(btnProxyConfig)
        liveSyncControlsCol.addView(liveActionRow)
        weatherCard.addView(liveSyncControlsCol)

        val btnProvincePicker = Button(activity).apply {
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFFEAF7FF.toInt())
            background = glass(0xFF10243E.toInt(), 0xFF285582.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(36)
            ).apply { bottomMargin = dp(8) }
            setOnClickListener { showGlobalCityPickerDialog() }
        }
        weatherCard.addView(btnProvincePicker)

        weatherCard.addView(makeLabel(activity.getString(R.string.weather_label_intensity)))
        val intensityRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        weatherCard.addView(intensityRow)

        val stormFlashPair = makeSwitchRow(
            activity.getString(R.string.weather_switch_storm_flash),
            WallpaperPrefs.isWeatherStormFlashEnabled(activity)
        ) { checked: Boolean ->
            WeatherStateStore.updateStormFlashEnabled(activity, checked)
            onStateChanged(false)
        }
        val stormFlashSwitch = stormFlashPair.second
        weatherCard.addView(stormFlashPair.first)

        weatherCard.addView(makeLabel(activity.getString(R.string.weather_label_sim_presets)))
        val simRow1 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        val simRow2 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        weatherCard.addView(simRow1)
        weatherCard.addView(simRow2)
        parent.addView(weatherCard)

        // =====================================================================
        // CARD 2: Auto Day/Night AMOLED & Quick Settings Tile (3 Modes)
        // =====================================================================
        val nightTileCard = makeCard(activity.getString(R.string.night_card_title))
        val nightStatusText = TextView(activity).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        nightTileCard.addView(nightStatusText)

        val nightAutoPair = makeSwitchRow(
            activity.getString(R.string.night_switch_auto),
            WallpaperPrefs.isAutoNightAmoledEnabled(activity)
        ) { checked: Boolean ->
            WallpaperPrefs.setAutoNightAmoledEnabled(activity, checked)
            onStateChanged(false)
        }
        val nightAutoSwitch = nightAutoPair.second
        nightTileCard.addView(nightAutoPair.first)

        nightTileCard.addView(makeLabel(activity.getString(R.string.night_label_schedule)))
        val nightScheduleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        nightTileCard.addView(nightScheduleRow)

        val btnNightManualOverride = Button(activity).apply {
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(36)
            ).apply { bottomMargin = dp(8) }
            setOnClickListener {
                val nowOn = NightModeScheduler.toggleManualOverride(activity)
                onStateChanged(false)
                Toast.makeText(
                    activity,
                    if (nowOn) {
                        activity.getString(R.string.night_toast_override_on)
                    } else {
                        activity.getString(R.string.night_toast_override_off)
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        nightTileCard.addView(btnNightManualOverride)

        nightTileCard.addView(makeLabel(activity.getString(R.string.night_label_qs_tile)))
        val qsTileRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        nightTileCard.addView(qsTileRow)
        parent.addView(nightTileCard)

        // =====================================================================
        // CARD 3: Lock vs Home Dual-Scene (API 36+ & Universal Fallback)
        // =====================================================================
        val dualCard = makeCard(activity.getString(R.string.dual_card_title))
        val dualStatusText = TextView(activity).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        dualCard.addView(dualStatusText)

        val dualPair = makeSwitchRow(
            activity.getString(R.string.dual_switch_enable),
            WallpaperPrefs.isDualSceneEnabled(activity)
        ) { checked: Boolean ->
            WallpaperPrefs.setDualSceneEnabled(activity, checked)
            onStateChanged(false)
        }
        val dualSceneSwitch = dualPair.second
        dualCard.addView(dualPair.first)

        dualCard.addView(makeLabel(activity.getString(R.string.dual_label_preset)))
        val lockPresetRow1 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        val lockPresetRow2 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        dualCard.addView(lockPresetRow1)
        dualCard.addView(lockPresetRow2)

        val btnStaticLockCompanion = Button(activity).apply {
            text = activity.getString(R.string.dual_btn_static_lock)
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = glass(COLOR_EMERALD, 0xFF66FFD0.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            setOnClickListener {
                isEnabled = false
                text = activity.getString(R.string.dual_btn_static_lock_working)
                DualSceneController.applyStaticLockCompanionAsync(activity) { _: Boolean, msg: String ->
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            isEnabled = true
                            text = activity.getString(R.string.dual_btn_static_lock)
                            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        dualCard.addView(btnStaticLockCompanion)
        parent.addView(dualCard)

        // =====================================================================
        // REFRESH CLOSURE (Safe against re-entrancy)
        // =====================================================================
        val refreshFn: () -> Unit = {
            if (!activity.isFinishing && !activity.isDestroyed) {
                isBinding = true
                try {
                    val fxOn = WallpaperPrefs.isWeatherFxEnabled(activity)
                    val snap = WeatherStateStore.getCachedSnapshot(activity)
                    val city = GlobalCityRegistry.findByCode(snap.provinceCode)
                    val useF = TemperatureUnitHelper.isFahrenheit(activity)
                    val formattedTemp = TemperatureUnitHelper.formatTemp(snap.tempC, useF)

                    if (weatherFxSwitch.isChecked != fxOn) weatherFxSwitch.isChecked = fxOn
                    if (stormFlashSwitch.isChecked != snap.stormFlashEnabled) {
                        stormFlashSwitch.isChecked = snap.stormFlashEnabled
                    }
                    val liveOn = WallpaperPrefs.isWeatherLiveApiEnabled(activity)
                    val proxyUrl = WallpaperPrefs.getWeatherCustomProxyUrl(activity)
                    val hasValidProxy = CommercialWeatherProxyClient.isValidCommercialProxyUrl(proxyUrl)
                    val srcDiag = if (liveOn && !hasValidProxy) {
                        CommercialWeatherProxyClient.STATUS_UNCONFIGURED_PROXY
                    } else {
                        WeatherStateStore.getWeatherSourceDiagLabel(activity, snap)
                    }
                    val syncAge = if (snap.updatedAtEpochMs <= 0L) {
                        activity.getString(R.string.common_not_synced)
                    } else {
                        WeatherStateStore.formatLastSyncAgeLabel(activity, snap)
                    }
                    btnProvincePicker.text = activity.getString(
                        R.string.weather_btn_city_picker,
                        city.displayLabel(preferThai)
                    )
                    val condTag = if (!fxOn || snap.fxIntensity == WeatherFxIntensity.OFF) {
                        "OFF(${city.code})"
                    } else {
                        "${snap.condition.shortCode}/${snap.fxIntensity.name}"
                    }
                    weatherStatusText.text = activity.getString(
                        R.string.weather_status_line,
                        condTag,
                        "$formattedTemp, PM2.5=${snap.pm25Ugm3.toInt()}",
                        srcDiag,
                        syncAge
                    )

                    val savedAttr = WallpaperPrefs.getWeatherProviderAttribution(activity)
                    if (savedAttr.isNotBlank()) {
                        attributionText.text = activity.getString(R.string.weather_attribution_format, savedAttr)
                        attributionText.visibility = View.VISIBLE
                    } else {
                        attributionText.visibility = View.GONE
                    }

                    // Temperature Unit Toggle (°C / °F)
                    tempUnitRow.removeAllViews()
                    val unitPairs = listOf(
                        TemperatureUnitHelper.UNIT_CELSIUS to activity.getString(R.string.weather_unit_c),
                        TemperatureUnitHelper.UNIT_FAHRENHEIT to activity.getString(R.string.weather_unit_f)
                    )
                    for ((unitKey, unitLbl) in unitPairs) {
                        val sel = (unitKey == TemperatureUnitHelper.UNIT_FAHRENHEIT) == useF
                        tempUnitRow.addView(Button(activity).apply {
                            text = unitLbl
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                            background = glass(
                                if (sel) COLOR_CYBER else 0xFF102038.toInt(),
                                if (sel) COLOR_CYBER else 0xFF23476F.toInt(),
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                TemperatureUnitHelper.setSelectedUnit(activity, unitKey)
                                SmartDockStateManager.broadcastSync(activity)
                                onStateChanged(false)
                            }
                        })
                    }

                    sourceModeRow.removeAllViews()
                    val srcPairs = listOf(
                        false to activity.getString(R.string.weather_mode_sim),
                        true to activity.getString(R.string.weather_mode_live)
                    )
                    for ((isLiveBtn, lbl) in srcPairs) {
                        val sel = (isLiveBtn == liveOn)
                        sourceModeRow.addView(Button(activity).apply {
                            text = lbl
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                            background = glass(
                                if (sel) (if (isLiveBtn) COLOR_EMERALD else COLOR_ROYAL) else 0xFF102038.toInt(),
                                if (sel) (if (isLiveBtn) COLOR_EMERALD else COLOR_ROYAL) else 0xFF23476F.toInt(),
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setWeatherLiveApiEnabled(activity, isLiveBtn)
                                if (isLiveBtn) {
                                    WallpaperPrefs.setWeatherFxEnabled(activity, true)
                                }
                                WeatherSyncScheduler.reconcileSchedule(activity)
                                onStateChanged(false)
                            }
                        })
                    }

                    liveSyncControlsCol.visibility = if (liveOn) View.VISIBLE else View.GONE
                    unconfiguredNoticeText.visibility = if (liveOn && !hasValidProxy) View.VISIBLE else View.GONE

                    val curHours = WallpaperPrefs.getWeatherSyncIntervalHours(activity)
                    syncIntervalRow.removeAllViews()
                    for (hrs in listOf(1, 2, 3)) {
                        val sel = (hrs == curHours)
                        syncIntervalRow.addView(Button(activity).apply {
                            text = activity.getString(R.string.weather_interval_hours, hrs)
                            isAllCaps = false
                            textSize = 10.5f
                            setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                            background = glass(
                                if (sel) COLOR_CYBER else 0xFF102038.toInt(),
                                if (sel) COLOR_CYBER else 0xFF23476F.toInt(),
                                8
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setWeatherSyncIntervalHours(activity, hrs)
                                WeatherSyncScheduler.reconcileSchedule(activity)
                                onStateChanged(false)
                            }
                        })
                    }

                    intensityRow.removeAllViews()
                    val intensityLabels = mapOf(
                        WeatherFxIntensity.OFF to activity.getString(R.string.weather_intensity_off),
                        WeatherFxIntensity.SUBTLE to activity.getString(R.string.weather_intensity_subtle),
                        WeatherFxIntensity.VIVID to activity.getString(R.string.weather_intensity_vivid)
                    )
                    for (level in WeatherFxIntensity.values()) {
                        val sel = (level == snap.fxIntensity) || (!fxOn && level == WeatherFxIntensity.OFF)
                        intensityRow.addView(Button(activity).apply {
                            text = intensityLabels[level] ?: level.name
                            isAllCaps = false
                            textSize = 11f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                            background = glass(
                                if (sel) COLOR_CYBER else 0xFF102038.toInt(),
                                if (sel) COLOR_CYBER else 0xFF23476F.toInt(),
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WeatherStateStore.updateFxIntensity(activity, level)
                                onStateChanged(false)
                            }
                        })
                    }

                    // 5 1-Tap Simulation Presets
                    simRow1.removeAllViews()
                    simRow2.removeAllViews()
                    val row1Specs = listOf(
                        Triple(SimulatedWeatherDataSource.PRESET_SUN, activity.getString(R.string.weather_sim_sun), WeatherCondition.CLEAR),
                        Triple(SimulatedWeatherDataSource.PRESET_RAIN, activity.getString(R.string.weather_sim_rain), WeatherCondition.RAIN),
                        Triple(SimulatedWeatherDataSource.PRESET_STORM, activity.getString(R.string.weather_sim_storm), WeatherCondition.STORM)
                    )
                    for ((key, lbl, cond) in row1Specs) {
                        val active = fxOn && snap.fxIntensity != WeatherFxIntensity.OFF && snap.condition == cond
                        simRow1.addView(Button(activity).apply {
                            text = lbl
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (active) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (active) 0xFF04101C.toInt() else 0xFFEAF7FF.toInt())
                            background = glass(
                                if (active) COLOR_ROYAL else 0xFF102038.toInt(),
                                if (active) COLOR_ROYAL else 0xFF285582.toInt(),
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setWeatherLiveApiEnabled(activity, false)
                                WeatherStateStore.applySimulationPreset(activity, key)
                                WeatherSyncScheduler.reconcileSchedule(activity)
                                SmartDockStateManager.broadcastSync(activity)
                                onStateChanged(false)
                            }
                        })
                    }
                    val row2Specs = listOf(
                        Triple(SimulatedWeatherDataSource.PRESET_PM25, activity.getString(R.string.weather_sim_pm25), true),
                        Triple(SimulatedWeatherDataSource.PRESET_NORMAL_OFF, activity.getString(R.string.weather_sim_off), false)
                    )
                    for ((key, lbl, isHaze) in row2Specs) {
                        val active = if (isHaze) {
                            fxOn && snap.fxIntensity != WeatherFxIntensity.OFF && snap.condition == WeatherCondition.HAZE_PM25
                        } else {
                            !fxOn || snap.fxIntensity == WeatherFxIntensity.OFF
                        }
                        simRow2.addView(Button(activity).apply {
                            text = lbl
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (active) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (active) 0xFF04101C.toInt() else 0xFFEAF7FF.toInt())
                            background = glass(
                                if (active) (if (isHaze) COLOR_DANGER else COLOR_EMERALD) else 0xFF102038.toInt(),
                                if (active) (if (isHaze) COLOR_DANGER else COLOR_EMERALD) else 0xFF285582.toInt(),
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setWeatherLiveApiEnabled(activity, false)
                                WeatherStateStore.applySimulationPreset(activity, key)
                                WeatherSyncScheduler.reconcileSchedule(activity)
                                SmartDockStateManager.broadcastSync(activity)
                                onStateChanged(false)
                            }
                        })
                    }

                    // Night AMOLED & Quick Settings Tile refresh
                    val night = NightModeScheduler.evaluateNightState(activity)
                    if (nightAutoSwitch.isChecked != night.isAutoScheduleEnabled) {
                        nightAutoSwitch.isChecked = night.isAutoScheduleEnabled
                    }
                    nightStatusText.text = "NightAMOLED: ${night.statusBadge} | Dim=${(night.dimFactor * 100).toInt()}% | Cap=${night.maxFpsCap}fps"
                    btnNightManualOverride.text = if (night.isManualOverride) {
                        activity.getString(R.string.night_btn_override_on)
                    } else {
                        activity.getString(R.string.night_btn_override_off)
                    }
                    btnNightManualOverride.setTextColor(if (night.isManualOverride) 0xFF04101C.toInt() else 0xFFEAF7FF.toInt())
                    btnNightManualOverride.background = glass(
                        if (night.isManualOverride) COLOR_ROYAL else 0xFF10243E.toInt(),
                        if (night.isManualOverride) COLOR_ROYAL else 0xFF285582.toInt(),
                        10
                    )

                    val curStart = WallpaperPrefs.getNightStartMinute(activity)
                    val curEnd = WallpaperPrefs.getNightEndMinute(activity)
                    nightScheduleRow.removeAllViews()
                    val scheds = listOf(
                        Triple(22 * 60, 6 * 60, "22-06"),
                        Triple(21 * 60, 5 * 60 + 30, "21-05:30"),
                        Triple(23 * 60, 6 * 60 + 30, "23-06:30"),
                        Triple(20 * 60, 6 * 60, "20-06")
                    )
                    for ((sMin, eMin, lbl) in scheds) {
                        val sel = (sMin == curStart && eMin == curEnd)
                        nightScheduleRow.addView(Button(activity).apply {
                            text = lbl
                            isAllCaps = false
                            textSize = 10f
                            setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                            background = glass(
                                if (sel) COLOR_CYBER else 0xFF102038.toInt(),
                                if (sel) COLOR_CYBER else 0xFF23476F.toInt(),
                                8
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setNightStartMinute(activity, sMin)
                                WallpaperPrefs.setNightEndMinute(activity, eMin)
                                WallpaperPrefs.setAutoNightAmoledEnabled(activity, true)
                                onStateChanged(false)
                            }
                        })
                    }

                    val curTileMode = WallpaperPrefs.getQuickTileMode(activity)
                    qsTileRow.removeAllViews()
                    val tileModes = listOf(
                        WallpaperPrefs.QS_MODE_NIGHT_TOGGLE to activity.getString(R.string.qs_mode_night),
                        WallpaperPrefs.QS_MODE_LOADOUT_CYCLE to activity.getString(R.string.qs_mode_loadout),
                        WallpaperPrefs.QS_MODE_ECO_TOGGLE to activity.getString(R.string.qs_mode_eco)
                    )
                    for ((modeKey, lbl) in tileModes) {
                        val sel = (modeKey == curTileMode)
                        qsTileRow.addView(Button(activity).apply {
                            text = lbl
                            isAllCaps = false
                            textSize = 10.5f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                            background = glass(
                                if (sel) COLOR_EMERALD else 0xFF102038.toInt(),
                                if (sel) COLOR_EMERALD else 0xFF23476F.toInt(),
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(2), 0, dp(2), 0)
                            setOnClickListener {
                                WallpaperPrefs.setQuickTileMode(activity, modeKey)
                                onStateChanged(false)
                                Toast.makeText(
                                    activity,
                                    activity.getString(R.string.qs_toast_set, lbl),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        })
                    }

                    // Dual-Scene refresh
                    val dualOn = WallpaperPrefs.isDualSceneEnabled(activity)
                    if (dualSceneSwitch.isChecked != dualOn) dualSceneSwitch.isChecked = dualOn
                    val curPreset = LockScenePreset.fromIdSafe(WallpaperPrefs.getLockScenePresetId(activity))
                    dualStatusText.text = "DualScene: ${DualSceneController.getDiagnosticsLabel(activity)}"

                    lockPresetRow1.removeAllViews()
                    lockPresetRow2.removeAllViews()
                    val pList = LockScenePreset.values()
                    for (idx in pList.indices) {
                        val p = pList[idx]
                        val sel = (p == curPreset)
                        val targetRow = if (idx < 2) lockPresetRow1 else lockPresetRow2
                        targetRow.addView(Button(activity).apply {
                            text = if (preferThai) p.labelTh else p.name.replace('_', ' ')
                            isAllCaps = false
                            textSize = 10f
                            typeface = Typeface.create(Typeface.SANS_SERIF, if (sel) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (sel) 0xFF04101C.toInt() else 0xFFDCEFFF.toInt())
                            background = glass(
                                if (sel) COLOR_CYBER else 0xFF102038.toInt(),
                                if (sel) COLOR_CYBER else 0xFF23476F.toInt(),
                                9
                            )
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                            setPadding(dp(3), 0, dp(3), 0)
                            setOnClickListener {
                                WallpaperPrefs.setLockScenePresetId(activity, p.id)
                                if (p != LockScenePreset.MATCH_HOME) {
                                    WallpaperPrefs.setDualSceneEnabled(activity, true)
                                }
                                onStateChanged(false)
                            }
                        })
                    }
                } finally {
                    isBinding = false
                }
            }
        }

        isBinding = false
        return UiHandles(refreshFn)
    }
}
// EOF_VERIFIED: WeatherFxUiBinder.kt
