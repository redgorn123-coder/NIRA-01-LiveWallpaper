package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Modular UI Binder for V3.4.0 (VC 18) Features attached into MainActivity's Customize Sheet:
 * 1) Weather Reactive FX Card (Zero-GPS 77 Provinces + 5 International Cities, Intensity OFF/SUBTLE/VIVID,
 *    stormFlashEnabled switch, and 5 1-Tap Simulation Presets: Sun / Rain / Storm / PM2.5 / Normal).
 * 2) Auto Day/Night AMOLED & Quick Settings Tile Card (Event-Driven Schedule 22:00-06:00, Manual Override,
 *    and 3 Quick Tile Action Modes: NIGHT_TOGGLE / LOADOUT_CYCLE / ECO_TOGGLE).
 * 3) Lock vs Home Dual-Scene Card (4 Lock Presets + 1-Tap Static Lock Companion FLAG_LOCK on Background Thread).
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

        // =====================================================================
        // CARD 1: Weather Reactive FX (Zero-GPS 77 Provinces + 5 Sim Buttons)
        // =====================================================================
        val weatherCard = makeCard("🌦️ Weather Reactive FX (Zero-GPS • 77 จังหวัด + จำลอง 5 โหมด)")
        val weatherStatusText = TextView(activity).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        weatherCard.addView(weatherStatusText)

        val fxMasterPair = makeSwitchRow(
            "เปิดเอฟเฟกต์สภาพอากาศ GLSL (Layer 3.5 • 0 Samplers)",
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

        // V3.4.1 Mode Switch: Simulation <-> Live Weather API (Zero-GPS + WorkManager)
        weatherCard.addView(makeLabel("แหล่งข้อมูลสภาพอากาศ (สลับระหว่างจำลอง กับ Live API จริง):"))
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
        liveSyncControlsCol.addView(makeLabel("รอบอัปเดตอัตโนมัติ (WorkManager • ต่อเน็ต & แบตไม่ต่ำ):"))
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
            text = "🔄 อัปเดตสภาพอากาศตอนนี้"
            isAllCaps = false
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = glass(COLOR_EMERALD, 0xFF66FFD0.toInt(), 9)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.45f).apply { marginEnd = dp(4) }
            setOnClickListener {
                val waitSec = LiveWeatherDataSource.remainingManualCooldownSec(activity)
                if (waitSec > 0L) {
                    Toast.makeText(
                        activity,
                        "กรุณารออีก $waitSec วินาทีก่อนอัปเดตสดอีกครั้ง (Cooldown 5 นาที)",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                isEnabled = false
                text = "⏳ กำลังดึงสภาพอากาศสด (Zero-GPS)..."
                WallpaperPrefs.setWeatherLiveApiEnabled(activity, true)
                WallpaperPrefs.setWeatherFxEnabled(activity, true)
                WeatherSyncScheduler.reconcileSchedule(activity)
                weatherIoExecutor.execute {
                    val outcome = LiveWeatherDataSource.syncCurrentProvinceNow(activity, recordManualStamp = true)
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            isEnabled = true
                            text = "🔄 อัปเดตสภาพอากาศตอนนี้"
                            onStateChanged(false)
                            Toast.makeText(activity, outcome.messageTh, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        val btnProxyConfig = Button(activity).apply {
            text = "⚙️ Proxy"
            isAllCaps = false
            textSize = 10.5f
            setTextColor(0xFFDCEFFF.toInt())
            background = glass(0xFF10243E.toInt(), 0xFF285582.toInt(), 9)
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.75f)
            setOnClickListener {
                val input = EditText(activity).apply {
                    setText(WallpaperPrefs.getWeatherCustomProxyUrl(activity))
                    hint = "https://your-worker.workers.dev/weather (เว้นว่าง = Public Zero-GPS)"
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                    textSize = 12f
                }
                AlertDialog.Builder(activity)
                    .setTitle("ตั้งค่า Weather Proxy URL (HTTPS-Only)")
                    .setMessage("วางลิงก์ Cloudflare Worker Proxy สำหรับ TMD Open Data / Air4Thai หรือเว้นว่างเพื่อใช้ปลายทางสาธารณะแบบปลอดคีย์ลับ (Zero-GPS)")
                    .setView(input)
                    .setNegativeButton("ยกเลิก", null)
                    .setPositiveButton("บันทึก") { _, _ ->
                        val raw = input.text?.toString()?.trim().orEmpty()
                        if (raw.isNotEmpty() && !PatchSecurityValidator.isValidHttpsUrl(raw)) {
                            Toast.makeText(activity, "อนุญาตเฉพาะลิงก์ HTTPS เท่านั้น", Toast.LENGTH_SHORT).show()
                        } else {
                            WallpaperPrefs.setWeatherCustomProxyUrl(activity, raw)
                            onStateChanged(false)
                            Toast.makeText(
                                activity,
                                if (raw.isEmpty()) "สลับกลับใช้ปลายทางสาธารณะ Zero-GPS แล้ว" else "บันทึก HTTPS Proxy URL แล้ว",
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
            setOnClickListener {
                val locs = ThailandProvinceDirectory.ALL_LOCATIONS
                val labels = locs.map { loc: ProvinceLocation -> loc.displayLabel() }.toTypedArray()
                val curCode = WallpaperPrefs.getWeatherProvinceCode(activity)
                val checkedIdx = locs.indexOfFirst { loc: ProvinceLocation ->
                    loc.code.equals(curCode, ignoreCase = true)
                }.coerceAtLeast(0)
                AlertDialog.Builder(activity)
                    .setTitle("เลือกจังหวัด / เมือง (Zero-GPS • ไม่ขอสิทธิ์ตำแหน่ง)")
                    .setSingleChoiceItems(labels, checkedIdx) { dlg: android.content.DialogInterface, which: Int ->
                        val picked = locs[which]
                        WeatherStateStore.updateProvinceCode(activity, picked.code)
                        onStateChanged(false)
                        Toast.makeText(activity, "ตั้งพื้นที่ Zero-GPS: ${picked.nameTh}", Toast.LENGTH_SHORT).show()
                        dlg.dismiss()
                    }
                    .setNegativeButton("ปิด", null)
                    .show()
            }
        }
        weatherCard.addView(btnProvincePicker)

        weatherCard.addView(makeLabel("ความเข้มเอฟเฟกต์ (ปิดอัตโนมัติเมื่อ Thermal >= MODERATE / Eco):"))
        val intensityRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        weatherCard.addView(intensityRow)

        val stormFlashPair = makeSwitchRow(
            "แสงฟ้าแลบพายุขอบบน (stormFlashEnabled — นุ่มนวลไม่แสบตา)",
            WallpaperPrefs.isWeatherStormFlashEnabled(activity)
        ) { checked: Boolean ->
            WeatherStateStore.updateStormFlashEnabled(activity, checked)
            onStateChanged(false)
        }
        val stormFlashSwitch = stormFlashPair.second
        weatherCard.addView(stormFlashPair.first)

        weatherCard.addView(makeLabel("จำลองสภาพอากาศสด 1 แตะ (5 โหมด • EGL Hot-Swap):"))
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
        val nightTileCard = makeCard("🌙 Auto Day/Night AMOLED & Quick Settings Tile")
        val nightStatusText = TextView(activity).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        nightTileCard.addView(nightStatusText)

        val nightAutoPair = makeSwitchRow(
            "🌙 โหมดกลางคืน AMOLED อัตโนมัติ (Event-Driven • 0% Wakeup)",
            WallpaperPrefs.isAutoNightAmoledEnabled(activity)
        ) { checked: Boolean ->
            WallpaperPrefs.setAutoNightAmoledEnabled(activity, checked)
            onStateChanged(false)
        }
        val nightAutoSwitch = nightAutoPair.second
        nightTileCard.addView(nightAutoPair.first)

        nightTileCard.addView(makeLabel("ช่วงเวลากลางคืน (ดึงฉากดำสนิท #000000 + ออร่า -40% + FPS <= 30):"))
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
                    if (nowOn) "เปิดโหมดกลางคืน AMOLED ทันที (Manual Override)" else "ปิด Manual Override กลางคืนแล้ว",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        nightTileCard.addView(btnNightManualOverride)

        nightTileCard.addView(makeLabel("หน้าที่ปุ่ม Quick Settings Tile (NIRA 01 บนแถบแจ้งเตือน):"))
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
        val dualCard = makeCard("🔒 Lock vs Home Dual-Scene (Android 16+ & API 26-35 Fallback)")
        val dualStatusText = TextView(activity).apply {
            setTextColor(0xFF9AC5E8.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        dualCard.addView(dualStatusText)

        val dualPair = makeSwitchRow(
            "🔒 แยกฉากหน้าจอล็อก / หน้าโฮม (Dual-Scene EGL Hot-Swap)",
            WallpaperPrefs.isDualSceneEnabled(activity)
        ) { checked: Boolean ->
            WallpaperPrefs.setDualSceneEnabled(activity, checked)
            onStateChanged(false)
        }
        val dualSceneSwitch = dualPair.second
        dualCard.addView(dualPair.first)

        dualCard.addView(makeLabel("เลือกพรีเซตเฉพาะหน้าจอล็อก (Lock Scene Preset):"))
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
            text = "🖼️ ตั้งภาพนิ่งหน้าจอล็อก 1 แตะ (Static Lock • ประหยัดไฟ 0%)"
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(0xFF04101C.toInt())
            background = glass(COLOR_EMERALD, 0xFF66FFD0.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            setOnClickListener {
                isEnabled = false
                text = "⏳ กำลังสร้างและตั้งภาพนิ่งหน้าจอล็อก (FLAG_LOCK)..."
                DualSceneController.applyStaticLockCompanionAsync(activity) { _: Boolean, msg: String ->
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            isEnabled = true
                            text = "🖼️ ตั้งภาพนิ่งหน้าจอล็อก 1 แตะ (Static Lock • ประหยัดไฟ 0%)"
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
                    val prov = ThailandProvinceDirectory.findByCode(snap.provinceCode)

                    if (weatherFxSwitch.isChecked != fxOn) weatherFxSwitch.isChecked = fxOn
                    if (stormFlashSwitch.isChecked != snap.stormFlashEnabled) {
                        stormFlashSwitch.isChecked = snap.stormFlashEnabled
                    }
                    val liveOn = WallpaperPrefs.isWeatherLiveApiEnabled(activity)
                    val srcDiag = WeatherStateStore.getWeatherSourceDiagLabel(activity, snap)
                    val syncAge = if (snap.updatedAtEpochMs <= 0L) "ยังไม่ซิงก์" else WeatherStateStore.formatLastSyncAgeLabel(activity, snap)
                    btnProvincePicker.text = "📍 พื้นที่ Zero-GPS: ${prov.displayLabel()}"
                    weatherStatusText.text = "สถานะ: ${snap.shortDiagTag(fxOn)} | Src=$srcDiag | Sync=$syncAge"

                    sourceModeRow.removeAllViews()
                    val srcPairs = listOf(false to "🧪 โหมดจำลอง (Sim)", true to "🌐 อากาศจริง (Live API)")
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

                    liveSyncControlsCol.visibility = if (liveOn) android.view.View.VISIBLE else android.view.View.GONE
                    val curHours = WallpaperPrefs.getWeatherSyncIntervalHours(activity)
                    syncIntervalRow.removeAllViews()
                    for (hrs in listOf(1, 2, 3)) {
                        val sel = (hrs == curHours)
                        syncIntervalRow.addView(Button(activity).apply {
                            text = "ทุก $hrs ชม."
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
                    for (level in WeatherFxIntensity.values()) {
                        val sel = (level == snap.fxIntensity) || (!fxOn && level == WeatherFxIntensity.OFF)
                        intensityRow.addView(Button(activity).apply {
                            text = level.labelTh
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
                        Triple(SimulatedWeatherDataSource.PRESET_SUN, "☀️ แดดจ้า", WeatherCondition.CLEAR),
                        Triple(SimulatedWeatherDataSource.PRESET_RAIN, "🌧️ ฝนตก", WeatherCondition.RAIN),
                        Triple(SimulatedWeatherDataSource.PRESET_STORM, "⛈️ พายุ", WeatherCondition.STORM)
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
                                onStateChanged(false)
                            }
                        })
                    }
                    val row2Specs = listOf(
                        Triple(SimulatedWeatherDataSource.PRESET_PM25, "🌫️ PM2.5 สูง (95)", true),
                        Triple(SimulatedWeatherDataSource.PRESET_NORMAL_OFF, "✨ ปกติ / ปิดจำลอง", false)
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
                        "☀️ ปิดโหมดกลางคืนทันที (Manual Override: ON)"
                    } else {
                        "🌙 สลับโหมดกลางคืน AMOLED ทันที (Manual Override)"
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
                        WallpaperPrefs.QS_MODE_NIGHT_TOGGLE to "🌙 กลางคืน",
                        WallpaperPrefs.QS_MODE_LOADOUT_CYCLE to "🔄 วนธีม",
                        WallpaperPrefs.QS_MODE_ECO_TOGGLE to "🍃 Eco 20fps"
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
                                Toast.makeText(activity, "ตั้งปุ่ม Quick Settings Tile: $lbl", Toast.LENGTH_SHORT).show()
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
                            text = p.labelTh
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
