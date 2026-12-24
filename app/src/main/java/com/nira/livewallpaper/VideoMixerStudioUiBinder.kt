package com.nira.livewallpaper

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.util.UnstableApi
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Queue 4B Local-Only Video Studio & 6-Layer Procedural GLSL Mixer UI Binder (V3.5.9 / VC 30).
 *
 * - Pure Additive UI counterpart to `PhotoStudioUiBinder.kt` (0 edits to locked modules).
 * - Video Studio: Trim 5-15s, Speed 0.5x-1.25x, Loop Mode (Standard / Crossfade / Ping-Pong),
 *   Mute 9:16 <= 1080p 30fps via AndroidX Media3 Transformer (0 FFmpeg), Singleton MediaCodec
 *   lease release before transform & clean preview restore after cancel/completion.
 * - 6-Layer Mixer & Procedural GLSL Generator: 5 AMOLED-safe presets + 6 tint filters (0 samplers),
 *   deterministic seed randomization, strict max-1-video-at-Layer-1 invariant, atomic Tier B save.
 * - Strictly Kotlin 2.2.10 K2 safe (0 Paint/View shadowing, 0 forward-ref local funs, 0 Bitmap leaks).
 */
object VideoMixerStudioUiBinder {

    private class MixerToggleHandles(
        val getState: () -> StudioLayerMixerSpec.MixerState
    )

    private fun attachSixLayerControls(
        activity: Activity,
        parent: LinearLayout,
        initialMixer: StudioLayerMixerSpec.MixerState,
        accentArgb: Int
    ): MixerToggleHandles {
        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        var curClockOn = initialMixer.depthClockEnabled
        var curClockMode = initialMixer.depthClockMode
        var curPedOn = initialMixer.auraPedestalEnabled
        var curPedIntensity = initialMixer.auraPedestalIntensity
        var curSubject = initialMixer.subjectMode
        var curWeatherOn = initialMixer.weatherFxEnabled
        var curHudOn = initialMixer.hudEnergyBarEnabled

        val mixerCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
            title = activity.getString(R.string.studio_mixer_card_title),
            accentArgb = accentArgb
        )

        val cbClock = CheckBox(activity).apply {
            text = activity.getString(R.string.studio_mixer_l15_depth_clock)
            isChecked = curClockOn
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            textSize = 11.5f
            setOnCheckedChangeListener { _, checked ->
                curClockOn = checked
                curClockMode = if (checked) ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK else ThemeSetManifest.CLOCK_MODE_SMART_FIT
            }
        }
        mixerCard.addView(cbClock)

        val pedIntensityLabel = TextView(activity).apply {
            text = activity.getString(R.string.studio_mixer_l2_intensity_format, (curPedIntensity * 100f).roundToInt())
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
            setPadding(dp(26), 0, 0, dp(2))
        }
        val pedIntensitySeek = SeekBar(activity).apply {
            max = 150
            progress = (curPedIntensity * 100f).roundToInt().coerceIn(0, 150)
            visibility = if (curPedOn) View.VISIBLE else View.GONE
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    curPedIntensity = StudioLayerMixerSpec.clampPedestalIntensity(progress / 100f)
                    pedIntensityLabel.text = activity.getString(R.string.studio_mixer_l2_intensity_format, progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        pedIntensityLabel.visibility = if (curPedOn) View.VISIBLE else View.GONE

        val cbPedestal = CheckBox(activity).apply {
            text = activity.getString(R.string.studio_mixer_l2_pedestal)
            isChecked = curPedOn
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            textSize = 11.5f
            setOnCheckedChangeListener { _, checked ->
                curPedOn = checked
                pedIntensityLabel.visibility = if (checked) View.VISIBLE else View.GONE
                pedIntensitySeek.visibility = if (checked) View.VISIBLE else View.GONE
            }
        }
        mixerCard.addView(cbPedestal)
        mixerCard.addView(pedIntensityLabel)
        mixerCard.addView(pedIntensitySeek)

        mixerCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_mixer_l3_subject)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
            setPadding(dp(4), dp(6), 0, dp(4))
        })

        val subRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        val btnSubNone = Button(activity).apply {
            text = activity.getString(R.string.studio_mixer_subject_none)
            isAllCaps = false
            textSize = 10.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(6) }
        }
        val btnSubChar = Button(activity).apply {
            text = activity.getString(R.string.studio_mixer_subject_char25d)
            isAllCaps = false
            textSize = 10.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f)
        }
        fun styleSubjectButtons() {
            val isNone = curSubject != StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
            btnSubNone.setTextColor(if (isNone) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSubNone.background = NiraUiTokens.makePill(
                activity,
                if (isNone) accentArgb else 0xFF102038.toInt(),
                if (isNone) accentArgb else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
            btnSubChar.setTextColor(if (!isNone) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnSubChar.background = NiraUiTokens.makePill(
                activity,
                if (!isNone) accentArgb else 0xFF102038.toInt(),
                if (!isNone) accentArgb else NiraUiTokens.COLOR_BORDER_SUBTLE,
                10
            )
        }
        btnSubNone.setOnClickListener {
            curSubject = StudioLayerMixerSpec.SUBJECT_NONE
            styleSubjectButtons()
        }
        btnSubChar.setOnClickListener {
            curSubject = StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
            styleSubjectButtons()
        }
        styleSubjectButtons()
        subRow.addView(btnSubNone)
        subRow.addView(btnSubChar)
        mixerCard.addView(subRow)

        val cbWeather = CheckBox(activity).apply {
            text = activity.getString(R.string.studio_mixer_l35_weather)
            isChecked = curWeatherOn
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            textSize = 11.5f
            setOnCheckedChangeListener { _, checked -> curWeatherOn = checked }
        }
        mixerCard.addView(cbWeather)

        val cbHud = CheckBox(activity).apply {
            text = activity.getString(R.string.studio_mixer_l4_hud)
            isChecked = curHudOn
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            textSize = 11.5f
            setOnCheckedChangeListener { _, checked -> curHudOn = checked }
        }
        mixerCard.addView(cbHud)

        parent.addView(mixerCard)

        return MixerToggleHandles {
            initialMixer.copy(
                depthClockEnabled = curClockOn,
                depthClockMode = curClockMode,
                auraPedestalEnabled = curPedOn,
                auraPedestalIntensity = curPedIntensity,
                subjectMode = curSubject,
                characterId = WallpaperPrefs.getSelectedCharacterId(activity),
                weatherFxEnabled = curWeatherOn,
                hudEnergyBarEnabled = curHudOn
            ).sanitized()
        }
    }

    /**
     * Queue 4B Local-Only Video Studio Dialog (AndroidX Media3 Transformer, 0 FFmpeg, 0 Storage Perms).
     */
    @UnstableApi
    fun showVideoStudioDialog(
        activity: Activity,
        videoUri: Uri,
        onBeforeExportReleaseLease: () -> Unit,
        onAfterExportRestorePreview: () -> Unit,
        onThemeSaved: (CustomStudioThemeStore.CustomStudioPackRecord) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val preferThai = LocalePrefHelper.isThaiEffective(activity)
        val worker = Executors.newSingleThreadExecutor { r: Runnable ->
            Thread(r, "NiraVideoStudioUi").apply { isDaemon = true }
        }
        var activeExportHandle: StudioVideoTransformer.ExportHandle? = null
        var exportRunning = false
        var leaseWasReleasedForExport = false

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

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

        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        topRow.addView(Button(activity).apply {
            text = activity.getString(R.string.common_back)
            isAllCaps = false
            textSize = 11.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF102038.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(10)
            }
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener {
                activeExportHandle?.cancel()
                dialog.dismiss()
            }
        })
        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_video_dialog_title)
            NiraUiTokens.applyTitleStyle(this, sizeSp = 15f)
        })
        titleCol.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_local_only_badge)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = NiraUiTokens.COLOR_ACCENT_EMERALD)
        })
        topRow.addView(titleCol)
        root.addView(topRow)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        root.addView(scroll)

        val metaText = TextView(activity).apply {
            text = "Probing local SAF video…"
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_ACCENT_CYAN)
            setPadding(0, dp(2), 0, dp(8))
        }
        body.addView(metaText)

        var probed = StudioVideoTransformer.SourceVideoProbe()
        var trimStartMs = 0L
        var trimLengthMs = 10_000L
        var selectedSpeed = 1.0f
        var selectedLoopMode = StudioLayerMixerSpec.LOOP_STANDARD
        var selectedFilterId = StudioProceduralGlslGenerator.FILTER_NONE

        // Video Settings Card
        val videoCard = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.THEME_LAYERS,
            title = "Layer 1 • Custom Video Loop (Media3 • Mute Audio)",
            accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
        )

        val trimStartLabel = TextView(activity).apply {
            text = activity.getString(R.string.studio_video_trim_start_format, 0.0f)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
        }
        val trimStartSeek = SeekBar(activity).apply {
            max = 100
            progress = 0
        }
        val trimLenLabel = TextView(activity).apply {
            text = activity.getString(R.string.studio_video_trim_len_format, 10.0f)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
        }
        val trimLenSeek = SeekBar(activity).apply {
            max = 100 // 5.0s .. 15.0s (0.1s steps)
            progress = 50
        }
        val speedLabel = TextView(activity).apply {
            text = activity.getString(R.string.studio_video_speed_format, 1.0f)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
        }
        val speedSeek = SeekBar(activity).apply {
            max = 75 // 0.50x .. 1.25x (0.01x steps)
            progress = 50
        }

        trimStartSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val maxStart = (probed.durationMs - StudioVideoTransformer.MIN_TRIM_MS).coerceAtLeast(0L)
                trimStartMs = ((progress / 100f) * maxStart).toLong()
                trimStartLabel.text = activity.getString(R.string.studio_video_trim_start_format, trimStartMs / 1000f)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        trimLenSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                trimLengthMs = (5_000L + progress * 100L).coerceIn(StudioVideoTransformer.MIN_TRIM_MS, StudioVideoTransformer.MAX_TRIM_MS)
                trimLenLabel.text = activity.getString(R.string.studio_video_trim_len_format, trimLengthMs / 1000f)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        speedSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                selectedSpeed = StudioLayerMixerSpec.clampPlaybackSpeed(0.50f + progress / 100f)
                speedLabel.text = activity.getString(R.string.studio_video_speed_format, selectedSpeed)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        videoCard.addView(trimStartLabel)
        videoCard.addView(trimStartSeek)
        videoCard.addView(trimLenLabel)
        videoCard.addView(trimLenSeek)
        videoCard.addView(speedLabel)
        videoCard.addView(speedSeek)

        // Loop Mode Row (STANDARD / CROSSFADE / PING_PONG)
        videoCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_video_loop_label)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_TEXT_TITLE)
            setPadding(0, dp(6), 0, dp(4))
        })
        val loopRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        val loopSpecs = listOf(
            Pair(StudioLayerMixerSpec.LOOP_STANDARD, activity.getString(R.string.studio_video_loop_standard)),
            Pair(StudioLayerMixerSpec.LOOP_CROSSFADE, activity.getString(R.string.studio_video_loop_crossfade)),
            Pair(StudioLayerMixerSpec.LOOP_PING_PONG, activity.getString(R.string.studio_video_loop_pingpong))
        )
        val loopButtons = ArrayList<Pair<String, Button>>(3)
        fun styleLoopButtons() {
            for ((code, btn) in loopButtons) {
                val active = (code == selectedLoopMode)
                btn.setTextColor(if (active) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                btn.background = NiraUiTokens.makePill(
                    activity,
                    if (active) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                    if (active) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                    10
                )
            }
        }
        for ((idx, pair) in loopSpecs.withIndex()) {
            val btn = Button(activity).apply {
                text = pair.second
                isAllCaps = false
                textSize = 10.5f
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    if (idx < loopSpecs.lastIndex) marginEnd = dp(6)
                }
                setOnClickListener {
                    selectedLoopMode = pair.first
                    styleLoopButtons()
                }
            }
            loopButtons.add(Pair(pair.first, btn))
            loopRow.addView(btn)
        }
        styleLoopButtons()
        videoCard.addView(loopRow)

        // Optional Filter Row (0 extra samplers)
        val filterRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val filterBtns = ArrayList<Pair<String, Button>>(StudioProceduralGlslGenerator.FILTERS.size)
        fun styleFilterButtons() {
            for ((fid, btn) in filterBtns) {
                val active = (fid == selectedFilterId)
                btn.setTextColor(if (active) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                btn.background = NiraUiTokens.makePill(
                    activity,
                    if (active) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                    if (active) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                    9
                )
            }
        }
        for ((idx, fDesc) in StudioProceduralGlslGenerator.FILTERS.take(4).withIndex()) {
            val btn = Button(activity).apply {
                text = if (preferThai) fDesc.labelTh else fDesc.labelEn
                isAllCaps = false
                textSize = 9.5f
                setPadding(dp(4), 0, dp(4), 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(30), 1f).apply {
                    if (idx < 3) marginEnd = dp(4)
                }
                setOnClickListener {
                    selectedFilterId = fDesc.filterId
                    styleFilterButtons()
                }
            }
            filterBtns.add(Pair(fDesc.filterId, btn))
            filterRow.addView(btn)
        }
        styleFilterButtons()
        videoCard.addView(filterRow)
        body.addView(videoCard)

        val mixerHandles = attachSixLayerControls(
            activity = activity,
            parent = body,
            initialMixer = StudioLayerMixerSpec.defaultForVideoPack(StudioLayerMixerSpec.VideoLayerConfig()),
            accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
        )

        val nameInput = EditText(activity).apply {
            hint = activity.getString(R.string.studio_video_name_hint)
            setText(activity.getString(R.string.studio_video_default_name))
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            setHintTextColor(0xFF728CA8.toInt())
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT
            background = NiraUiTokens.makeGlassCard(activity, 0xFF0A1628.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        }
        body.addView(nameInput)

        val statusBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        statusBox.addView(ProgressBar(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) }
        })
        val statusLabel = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f, color = NiraUiTokens.COLOR_ACCENT_EMERALD)
        }
        statusBox.addView(statusLabel)
        body.addView(statusBox)

        val actionBtn = Button(activity).apply {
            text = activity.getString(R.string.studio_video_btn_export)
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(activity, NiraUiTokens.COLOR_ACCENT_EMERALD, NiraUiTokens.COLOR_ACCENT_EMERALD, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        }
        root.addView(actionBtn)

        actionBtn.setOnClickListener {
            if (exportRunning) {
                activeExportHandle?.cancel()
                return@setOnClickListener
            }
            exportRunning = true
            leaseWasReleasedForExport = true
            onBeforeExportReleaseLease()
            statusBox.visibility = View.VISIBLE
            statusLabel.text = "Preparing Media3 Transformer (0 FFmpeg)…"
            actionBtn.text = activity.getString(R.string.studio_video_btn_cancel_export)
            actionBtn.background = NiraUiTokens.makePill(activity, 0xFF5A1D2B.toInt(), 0xFFFF4D6D.toInt(), 14)
            actionBtn.setTextColor(Color.WHITE)

            val chosenName = CustomStudioThemeStore.sanitizeDisplayName(
                nameInput.text?.toString(),
                fallback = activity.getString(R.string.studio_video_default_name)
            )
            val clampedSpec = StudioVideoTransformer.buildClampedSpec(
                sourceDurationMs = probed.durationMs,
                requestedStartMs = trimStartMs,
                requestedEndMs = trimStartMs + trimLengthMs,
                requestedSpeed = selectedSpeed,
                requestedLoopMode = selectedLoopMode,
                srcWidth = probed.displayWidth,
                srcHeight = probed.displayHeight
            )
            val chosenMixer = mixerHandles.getState().copy(
                backgroundType = StudioLayerMixerSpec.BG_VIDEO_LOOP,
                proceduralFilterId = selectedFilterId,
                videoConfig = clampedSpec.toVideoLayerConfig()
            ).sanitized()

            activeExportHandle = StudioVideoTransformer.exportCustomVideoPackAsync(
                context = activity,
                sourceUri = videoUri,
                displayName = chosenName,
                spec = clampedSpec,
                mixerBase = chosenMixer,
                onProgressText = { msg: String ->
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        activity.runOnUiThread { statusLabel.text = msg }
                    }
                },
                onComplete = { res: StudioVideoTransformer.VideoExportResult ->
                    exportRunning = false
                    activeExportHandle = null
                    if (leaseWasReleasedForExport) {
                        leaseWasReleasedForExport = false
                        onAfterExportRestorePreview()
                    }
                    if (activity.isFinishing || activity.isDestroyed) return@exportCustomVideoPackAsync
                    statusBox.visibility = View.GONE
                    actionBtn.text = activity.getString(R.string.studio_video_btn_export)
                    actionBtn.background = NiraUiTokens.makePill(activity, NiraUiTokens.COLOR_ACCENT_EMERALD, NiraUiTokens.COLOR_ACCENT_EMERALD, 14)
                    actionBtn.setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
                    Toast.makeText(activity, res.localizedMessage(preferThai), Toast.LENGTH_LONG).show()
                    if (res.success && res.record != null) {
                        dialog.dismiss()
                        onThemeSaved(res.record)
                    }
                }
            )
        }

        dialog.setContentView(root)
        dialog.setOnDismissListener {
            activeExportHandle?.cancel()
            activeExportHandle = null
            if (leaseWasReleasedForExport) {
                leaseWasReleasedForExport = false
                onAfterExportRestorePreview()
            }
            worker.shutdownNow()
        }
        dialog.show()

        worker.execute {
            val probedResult = StudioVideoTransformer.probeSourceVideoUri(activity, videoUri)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed || !dialog.isShowing) return@runOnUiThread
                probed = probedResult
                if (!probedResult.isValid) {
                    Toast.makeText(activity, activity.getString(R.string.studio_toast_video_probe_failed), Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                    return@runOnUiThread
                }
                val (initStart, initEnd) = StudioVideoTransformer.clampTrimWindowMs(0L, 10_000L, probedResult.durationMs)
                trimStartMs = initStart
                trimLengthMs = (initEnd - initStart).coerceAtLeast(1_000L)
                trimLenSeek.progress = ((trimLengthMs - 5_000L) / 100L).toInt().coerceIn(0, 100)
                trimLenLabel.text = activity.getString(R.string.studio_video_trim_len_format, trimLengthMs / 1000f)
                metaText.text = activity.getString(
                    R.string.studio_video_meta_format,
                    probedResult.displayWidth,
                    probedResult.displayHeight,
                    probedResult.durationMs / 1000f
                )
            }
        }
    }

    /**
     * Queue 4B 6-Layer Custom Mixer & Procedural GLSL Generator Studio Dialog (0 Texture Samplers, Local-Only).
     */
    fun showProceduralMixerStudioDialog(
        activity: Activity,
        onThemeSaved: (CustomStudioThemeStore.CustomStudioPackRecord) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val preferThai = LocalePrefHelper.isThaiEffective(activity)
        val worker = Executors.newSingleThreadExecutor { r: Runnable ->
            Thread(r, "NiraGlslMixerUi").apply { isDaemon = true }
        }
        var currentPreviewBmp: Bitmap? = null

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recyclePreview() {
            StudioCanaryGuard.recycleBitmapsSafe(listOf(currentPreviewBmp))
            currentPreviewBmp = null
        }

        var selectedPresetId = WallpaperPrefs.getStudioProceduralPreset(activity)
        var currentSeed = WallpaperPrefs.getStudioProceduralSeed(activity)
        var selectedFilterId = StudioProceduralGlslGenerator.FILTER_NONE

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

        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        topRow.addView(Button(activity).apply {
            text = activity.getString(R.string.common_back)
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
        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_mixer_dialog_title)
            NiraUiTokens.applyTitleStyle(this, sizeSp = 15f)
        })
        titleCol.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_local_only_badge)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = NiraUiTokens.COLOR_ACCENT_EMERALD)
        })
        topRow.addView(titleCol)
        root.addView(topRow)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        root.addView(scroll)

        val previewImg = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = NiraUiTokens.makeGlassCard(activity, 0xFF060C18.toInt(), NiraUiTokens.COLOR_ACCENT_CYAN, 16)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(230)
            ).apply { bottomMargin = dp(8) }
        }
        body.addView(previewImg)

        val seedInfoText = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = NiraUiTokens.COLOR_ACCENT_CYAN)
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(8))
        }
        body.addView(seedInfoText)

        // Layer 1 Procedural GLSL Presets & Filters Card
        val l1Card = NiraUiTokens.makeFrostCardContainer(
            context = activity,
            glyph = NiraGlyphView.GlyphType.SPARK_ICON_PORT,
            title = activity.getString(R.string.studio_mixer_l1_label),
            accentArgb = NiraUiTokens.COLOR_ACCENT_CYAN
        )

        val presetBtns = ArrayList<Pair<String, Button>>(StudioProceduralGlslGenerator.PRESETS.size)
        val filterBtns = ArrayList<Pair<String, Button>>(StudioProceduralGlslGenerator.FILTERS.size)

        fun refreshPreviewAndChips() {
            val params = StudioProceduralGlslGenerator.computeSeedParams(selectedPresetId, currentSeed, selectedFilterId)
            val prevBmp = currentPreviewBmp
            val nextBmp = StudioProceduralGlslGenerator.renderProceduralPreviewBitmap(params, 360, 640)
            currentPreviewBmp = nextBmp
            previewImg.setImageBitmap(nextBmp)
            StudioCanaryGuard.recycleBitmapsSafe(listOf(prevBmp))

            val pDesc = StudioProceduralGlslGenerator.findPreset(selectedPresetId)
            val pLabel = if (preferThai) pDesc.labelTh else pDesc.labelEn
            seedInfoText.text = activity.getString(R.string.studio_mixer_seed_format, currentSeed, pLabel)

            for ((pid, btn) in presetBtns) {
                val active = (pid == selectedPresetId)
                btn.setTextColor(if (active) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                btn.background = NiraUiTokens.makePill(
                    activity,
                    if (active) NiraUiTokens.COLOR_ACCENT_CYAN else 0xFF102038.toInt(),
                    if (active) NiraUiTokens.COLOR_ACCENT_CYAN else NiraUiTokens.COLOR_BORDER_SUBTLE,
                    9
                )
            }
            for ((fid, btn) in filterBtns) {
                val active = (fid == selectedFilterId)
                btn.setTextColor(if (active) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                btn.background = NiraUiTokens.makePill(
                    activity,
                    if (active) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                    if (active) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                    9
                )
            }
        }

        // Preset buttons (2 rows)
        val presetRow1 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        val presetRow2 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        for ((idx, desc) in StudioProceduralGlslGenerator.PRESETS.withIndex()) {
            val targetRow = if (idx < 3) presetRow1 else presetRow2
            val btn = Button(activity).apply {
                text = if (preferThai) desc.labelTh else desc.labelEn
                isAllCaps = false
                textSize = 10f
                setPadding(dp(4), 0, dp(4), 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
                setOnClickListener {
                    selectedPresetId = desc.presetId
                    refreshPreviewAndChips()
                }
            }
            presetBtns.add(Pair(desc.presetId, btn))
            targetRow.addView(btn)
        }
        presetRow2.addView(Button(activity).apply {
            text = activity.getString(R.string.studio_mixer_btn_randomize)
            isAllCaps = false
            textSize = 10f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF1C2942.toInt(), NiraUiTokens.COLOR_ACCENT_ROYAL, 9)
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
            setOnClickListener {
                currentSeed = StudioProceduralGlslGenerator.nextDeterministicSeed(currentSeed)
                refreshPreviewAndChips()
            }
        })
        l1Card.addView(presetRow1)
        l1Card.addView(presetRow2)

        // Filter row (2 compact rows of 3)
        val fRow1 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(4)
            }
        }
        val fRow2 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        for ((idx, fDesc) in StudioProceduralGlslGenerator.FILTERS.withIndex()) {
            val targetRow = if (idx < 3) fRow1 else fRow2
            val btn = Button(activity).apply {
                text = if (preferThai) fDesc.labelTh else fDesc.labelEn
                isAllCaps = false
                textSize = 9.5f
                setPadding(dp(4), 0, dp(4), 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(28), 1f).apply {
                    if (idx % 3 < 2) marginEnd = dp(4)
                }
                setOnClickListener {
                    selectedFilterId = fDesc.filterId
                    refreshPreviewAndChips()
                }
            }
            filterBtns.add(Pair(fDesc.filterId, btn))
            targetRow.addView(btn)
        }
        l1Card.addView(fRow1)
        l1Card.addView(fRow2)
        body.addView(l1Card)

        val mixerHandles = attachSixLayerControls(
            activity = activity,
            parent = body,
            initialMixer = StudioLayerMixerSpec.defaultForProceduralPack(selectedPresetId, currentSeed, selectedFilterId),
            accentArgb = NiraUiTokens.COLOR_ACCENT_EMERALD
        )

        val nameInput = EditText(activity).apply {
            hint = activity.getString(R.string.studio_mixer_name_hint)
            setText(activity.getString(R.string.studio_mixer_default_name))
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            setHintTextColor(0xFF728CA8.toInt())
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT
            background = NiraUiTokens.makeGlassCard(activity, 0xFF0A1628.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        }
        body.addView(nameInput)

        val saveBtn = Button(activity).apply {
            text = activity.getString(R.string.studio_mixer_btn_save)
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(activity, NiraUiTokens.COLOR_ACCENT_EMERALD, NiraUiTokens.COLOR_ACCENT_EMERALD, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        }
        root.addView(saveBtn)

        saveBtn.setOnClickListener {
            saveBtn.isEnabled = false
            val chosenName = CustomStudioThemeStore.sanitizeDisplayName(
                nameInput.text?.toString(),
                fallback = activity.getString(R.string.studio_mixer_default_name)
            )
            val finalMixer = mixerHandles.getState().copy(
                backgroundType = StudioLayerMixerSpec.BG_PROCEDURAL_GLSL,
                proceduralPresetId = selectedPresetId,
                proceduralSeed = currentSeed,
                proceduralFilterId = selectedFilterId,
                videoConfig = null
            ).sanitized()
            worker.execute {
                val res = CustomStudioThemeStore.saveProceduralMixerPack(
                    context = activity,
                    displayName = chosenName,
                    mixerState = finalMixer
                )
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    saveBtn.isEnabled = true
                    Toast.makeText(activity, res.localizedMessage(preferThai), Toast.LENGTH_LONG).show()
                    if (res.success && res.record != null) {
                        dialog.dismiss()
                        onThemeSaved(res.record)
                    }
                }
            }
        }

        refreshPreviewAndChips()
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            recyclePreview()
            worker.shutdownNow()
        }
        dialog.show()
    }
}
// EOF_VERIFIED: VideoMixerStudioUiBinder.kt
