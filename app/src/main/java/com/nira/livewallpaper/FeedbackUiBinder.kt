package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Pure Additive In-App Feedback Box UI Binder (V3.6.2 / VC 33 — Profile Tab Card + 15-Second Dialog).
 *
 * - AMOLED dark design system (#000000 / #121216 / #1C1C24) with Electric Cyan (#4CE0FF) accent.
 * - Clearly decoupled from Dual-Blackbox V2 crash/bug reporting.
 * - Optional 1..5 star internal satisfaction rating is strictly internal analytics only (Zero Review Gating).
 * - 100% R.string.* bilingual EN/TH localization (0 hardcoded Thai strings, Custom-only terminology).
 * - Lifecycle-safe async callbacks (!activity.isFinishing && !activity.isDestroyed).
 */
object FeedbackUiBinder {
    private const val COLOR_BG_BLACK = 0xFF000000.toInt()
    private const val COLOR_SURFACE_CARD = 0xFF121216.toInt()
    private const val COLOR_SURFACE_ELEVATED = 0xFF1C1C24.toInt()
    private const val COLOR_BORDER_SUBTLE = 0xFF2B2E3B.toInt()
    private const val COLOR_ACCENT_CYAN = 0xFF4CE0FF.toInt()
    private const val COLOR_TEXT_PRIMARY = 0xFFF2F7FF.toInt()
    private const val COLOR_TEXT_SECONDARY = 0xFFA2B2C8.toInt()
    private const val COLOR_TEXT_DARK = 0xFF050A12.toInt()
    private const val COLOR_STAR_ACTIVE = 0xFFFFD166.toInt()
    private const val COLOR_STAR_INACTIVE = 0xFF475066.toInt()

    private val CATEGORY_OPTIONS: List<Pair<FeedbackCategory, Int>> = listOf(
        FeedbackCategory.THEME_CHARACTER_REQUEST to R.string.feedback_cat_theme_char,
        FeedbackCategory.FEATURE_IDEA to R.string.feedback_cat_feature,
        FeedbackCategory.UX_DESIGN to R.string.feedback_cat_ux,
        FeedbackCategory.GENERAL_FEEDBACK to R.string.feedback_cat_general
    )

    class UiHandles(
        private val refreshAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }
    }

    private fun dp(context: Context, valueDp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            valueDp.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }

    private fun makeRoundedBox(
        context: Context,
        bgColor: Int,
        borderColor: Int,
        radiusDp: Int
    ): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.setColor(bgColor)
        drawable.cornerRadius = dp(context, radiusDp).toFloat()
        drawable.setStroke(dp(context, 1), borderColor)
        return drawable
    }

    /**
     * Attaches the dedicated AMOLED "Send Feedback" card to the Profile tab alongside (and decoupled from)
     * Dual-Blackbox V2 crash/bug reporting.
     */
    fun attachFeedbackCard(
        activity: Activity,
        parent: LinearLayout,
        resolveHybrid3Layer: () -> Boolean
    ): UiHandles {
        val card = LinearLayout(activity)
        card.orientation = LinearLayout.VERTICAL
        card.background = makeRoundedBox(activity, COLOR_SURFACE_CARD, COLOR_BORDER_SUBTLE, 16)
        val pad14 = dp(activity, 14)
        card.setPadding(pad14, pad14, pad14, pad14)
        val cardLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        cardLp.bottomMargin = dp(activity, 12)
        card.layoutParams = cardLp

        val titleTv = TextView(activity)
        titleTv.text = activity.getString(R.string.feedback_card_title)
        titleTv.setTextColor(COLOR_TEXT_PRIMARY)
        titleTv.textSize = 14f
        titleTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        card.addView(titleTv)

        val subtitleTv = TextView(activity)
        subtitleTv.text = activity.getString(R.string.feedback_card_subtitle)
        subtitleTv.setTextColor(COLOR_TEXT_SECONDARY)
        subtitleTv.textSize = 11.5f
        subtitleTv.setPadding(0, dp(activity, 4), 0, dp(activity, 8))
        card.addView(subtitleTv)

        val statusTv = TextView(activity)
        statusTv.setTextColor(COLOR_ACCENT_CYAN)
        statusTv.textSize = 10.5f
        statusTv.typeface = Typeface.MONOSPACE
        statusTv.setPadding(0, 0, 0, dp(activity, 8))
        card.addView(statusTv)

        val actionRow = LinearLayout(activity)
        actionRow.orientation = LinearLayout.HORIZONTAL
        actionRow.gravity = Gravity.CENTER_VERTICAL
        val rowLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        actionRow.layoutParams = rowLp

        val openBtn = Button(activity)
        openBtn.text = activity.getString(R.string.feedback_btn_open)
        openBtn.isAllCaps = false
        openBtn.textSize = 12.5f
        openBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        openBtn.setTextColor(COLOR_TEXT_DARK)
        openBtn.background = makeRoundedBox(activity, COLOR_ACCENT_CYAN, COLOR_ACCENT_CYAN, 12)
        val openLp = LinearLayout.LayoutParams(0, dp(activity, 42), 1f)
        openLp.marginEnd = dp(activity, 8)
        openBtn.layoutParams = openLp
        actionRow.addView(openBtn)

        val endpointBtn = Button(activity)
        endpointBtn.text = activity.getString(R.string.feedback_btn_endpoint)
        endpointBtn.isAllCaps = false
        endpointBtn.textSize = 11f
        endpointBtn.setTextColor(COLOR_TEXT_PRIMARY)
        endpointBtn.background = makeRoundedBox(activity, COLOR_SURFACE_ELEVATED, COLOR_BORDER_SUBTLE, 12)
        val epLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 42))
        endpointBtn.layoutParams = epLp
        endpointBtn.setPadding(dp(activity, 12), 0, dp(activity, 12), 0)
        actionRow.addView(endpointBtn)

        card.addView(actionRow)

        val bugHintTv = TextView(activity)
        bugHintTv.text = activity.getString(R.string.feedback_decoupled_bug_hint)
        bugHintTv.setTextColor(COLOR_TEXT_SECONDARY)
        bugHintTv.textSize = 10.5f
        bugHintTv.setPadding(0, dp(activity, 8), 0, 0)
        card.addView(bugHintTv)

        parent.addView(card)

        fun updateCardStatus() {
            if (activity.isFinishing || activity.isDestroyed) return
            val cooldownSec = FeedbackSubmitClient.remainingCooldownSec(activity)
            val proxyUrl = FeedbackSubmitClient.resolveConfiguredProxyUrl(activity)
            val proxyReady = FeedbackSubmitClient.isValidFeedbackProxyUrl(proxyUrl)
            statusTv.text = when {
                cooldownSec > 0L -> activity.getString(R.string.feedback_status_cooldown_format, cooldownSec)
                proxyReady -> activity.getString(R.string.feedback_status_proxy_ready)
                else -> activity.getString(R.string.feedback_status_offline_ready)
            }
        }

        openBtn.setOnClickListener {
            showFeedbackDialog(
                activity = activity,
                isHybrid3Layer = resolveHybrid3Layer(),
                onStateUpdated = { updateCardStatus() }
            )
        }
        endpointBtn.setOnClickListener {
            showProxyEndpointConfigDialog(activity) { updateCardStatus() }
        }

        updateCardStatus()
        return UiHandles { updateCardStatus() }
    }

    /**
     * Opens the ~15-second Zero-PII Feedback dialog with 4 category chips, optional non-gating 1..5 rating,
     * 500-char counter, collapsible Zero-PII metadata summary, 5-min cooldown, and Offline Copy fallback.
     */
    fun showFeedbackDialog(
        activity: Activity,
        isHybrid3Layer: Boolean,
        initialCategory: FeedbackCategory = FeedbackCategory.THEME_CHARACTER_REQUEST,
        onStateUpdated: () -> Unit = {}
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val contextMeta = FeedbackSubmitClient.captureZeroPiiContext(activity, isHybrid3Layer)
        var selectedCategory = initialCategory
        var selectedRating = 0
        var isSubmitting = false

        val pad16 = dp(activity, 16)
        val pad12 = dp(activity, 12)
        val pad8 = dp(activity, 8)
        val pad6 = dp(activity, 6)

        val rootScroll = ScrollView(activity)
        rootScroll.setBackgroundColor(COLOR_BG_BLACK)

        val body = LinearLayout(activity)
        body.orientation = LinearLayout.VERTICAL
        body.setBackgroundColor(COLOR_SURFACE_CARD)
        body.setPadding(pad16, pad12, pad16, pad12)

        val titleTv = TextView(activity)
        titleTv.text = activity.getString(R.string.feedback_dialog_title)
        titleTv.setTextColor(COLOR_TEXT_PRIMARY)
        titleTv.textSize = 15.5f
        titleTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        body.addView(titleTv)

        val piiNoticeTv = TextView(activity)
        piiNoticeTv.text = activity.getString(R.string.feedback_zero_pii_notice)
        piiNoticeTv.setTextColor(COLOR_ACCENT_CYAN)
        piiNoticeTv.textSize = 11f
        piiNoticeTv.setPadding(0, dp(activity, 4), 0, pad12)
        body.addView(piiNoticeTv)

        // --- 1. Category Chips (2x2 Grid for single-tap mobile ergonomics) ---
        val catLabel = TextView(activity)
        catLabel.text = activity.getString(R.string.feedback_label_category)
        catLabel.setTextColor(COLOR_TEXT_PRIMARY)
        catLabel.textSize = 12f
        catLabel.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        catLabel.setPadding(0, 0, 0, pad6)
        body.addView(catLabel)

        val chipButtons = ArrayList<Pair<FeedbackCategory, Button>>(CATEGORY_OPTIONS.size)

        fun styleCategoryChips() {
            for (entry in chipButtons) {
                val active = entry.first == selectedCategory
                val chipBtn = entry.second
                chipBtn.setTextColor(if (active) COLOR_TEXT_DARK else COLOR_TEXT_PRIMARY)
                chipBtn.typeface = Typeface.create(
                    Typeface.SANS_SERIF,
                    if (active) Typeface.BOLD else Typeface.NORMAL
                )
                chipBtn.background = makeRoundedBox(
                    activity,
                    if (active) COLOR_ACCENT_CYAN else COLOR_SURFACE_ELEVATED,
                    if (active) COLOR_ACCENT_CYAN else COLOR_BORDER_SUBTLE,
                    12
                )
            }
        }

        for (rowIdx in 0..1) {
            val chipRow = LinearLayout(activity)
            chipRow.orientation = LinearLayout.HORIZONTAL
            val chipRowLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            chipRowLp.bottomMargin = pad6
            chipRow.layoutParams = chipRowLp

            for (colIdx in 0..1) {
                val optIdx = rowIdx * 2 + colIdx
                val opt = CATEGORY_OPTIONS[optIdx]
                val chipBtn = Button(activity)
                chipBtn.text = activity.getString(opt.second)
                chipBtn.isAllCaps = false
                chipBtn.textSize = 11.5f
                chipBtn.setPadding(pad8, pad6, pad8, pad6)
                val chipLp = LinearLayout.LayoutParams(0, dp(activity, 40), 1f)
                if (colIdx == 0) {
                    chipLp.marginEnd = pad6
                }
                chipBtn.layoutParams = chipLp
                chipBtn.setOnClickListener {
                    selectedCategory = opt.first
                    styleCategoryChips()
                }
                chipButtons.add(opt.first to chipBtn)
                chipRow.addView(chipBtn)
            }
            body.addView(chipRow)
        }
        styleCategoryChips()

        // --- 2. Optional 1..5 Star Internal Satisfaction Rating (Zero Review Gating) ---
        val ratingLabel = TextView(activity)
        ratingLabel.text = activity.getString(R.string.feedback_label_rating_optional)
        ratingLabel.setTextColor(COLOR_TEXT_PRIMARY)
        ratingLabel.textSize = 12f
        ratingLabel.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        ratingLabel.setPadding(0, pad8, 0, dp(activity, 2))
        body.addView(ratingLabel)

        val ratingSub = TextView(activity)
        ratingSub.text = activity.getString(R.string.feedback_rating_non_gating_note)
        ratingSub.setTextColor(COLOR_TEXT_SECONDARY)
        ratingSub.textSize = 10.5f
        ratingSub.setPadding(0, 0, 0, pad6)
        body.addView(ratingSub)

        val starRow = LinearLayout(activity)
        starRow.orientation = LinearLayout.HORIZONTAL
        starRow.gravity = Gravity.CENTER_VERTICAL
        val starRowLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        starRowLp.bottomMargin = pad8
        starRow.layoutParams = starRowLp

        val starButtons = ArrayList<Button>(FeedbackSubmitClient.MAX_RATING)
        val ratingValueTv = TextView(activity)
        ratingValueTv.setTextColor(COLOR_TEXT_SECONDARY)
        ratingValueTv.textSize = 11f
        ratingValueTv.setPadding(pad8, 0, 0, 0)

        fun styleStarRow() {
            for (i in starButtons.indices) {
                val starNum = i + 1
                val filled = starNum <= selectedRating
                val starBtn = starButtons[i]
                starBtn.text = if (filled) "★" else "☆"
                starBtn.setTextColor(if (filled) COLOR_STAR_ACTIVE else COLOR_STAR_INACTIVE)
                starBtn.background = makeRoundedBox(
                    activity,
                    COLOR_SURFACE_ELEVATED,
                    if (filled) COLOR_STAR_ACTIVE else COLOR_BORDER_SUBTLE,
                    10
                )
            }
            ratingValueTv.text = if (selectedRating == 0) {
                activity.getString(R.string.feedback_rating_skipped)
            } else {
                activity.getString(R.string.feedback_rating_selected_format, selectedRating)
            }
        }

        for (starVal in 1..FeedbackSubmitClient.MAX_RATING) {
            val starBtn = Button(activity)
            starBtn.textSize = 16f
            starBtn.setPadding(0, 0, 0, 0)
            val starLp = LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 38))
            starLp.marginEnd = dp(activity, 4)
            starBtn.layoutParams = starLp
            starBtn.setOnClickListener {
                selectedRating = if (selectedRating == starVal) 0 else starVal
                styleStarRow()
            }
            starButtons.add(starBtn)
            starRow.addView(starBtn)
        }
        starRow.addView(ratingValueTv)
        body.addView(starRow)
        styleStarRow()

        // --- 3. Multi-Line Message Input (<= 500 chars) + Live Counter ---
        val msgHeaderRow = LinearLayout(activity)
        msgHeaderRow.orientation = LinearLayout.HORIZONTAL
        msgHeaderRow.gravity = Gravity.CENTER_VERTICAL
        val msgHeaderLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        msgHeaderLp.bottomMargin = dp(activity, 4)
        msgHeaderRow.layoutParams = msgHeaderLp

        val msgLabel = TextView(activity)
        msgLabel.text = activity.getString(R.string.feedback_label_message)
        msgLabel.setTextColor(COLOR_TEXT_PRIMARY)
        msgLabel.textSize = 12f
        msgLabel.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        msgLabel.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        msgHeaderRow.addView(msgLabel)

        val charCounterTv = TextView(activity)
        charCounterTv.text = activity.getString(
            R.string.feedback_char_counter_format,
            0,
            FeedbackSubmitClient.MAX_MESSAGE_CHARS
        )
        charCounterTv.setTextColor(COLOR_TEXT_SECONDARY)
        charCounterTv.textSize = 11f
        charCounterTv.typeface = Typeface.MONOSPACE
        msgHeaderRow.addView(charCounterTv)
        body.addView(msgHeaderRow)

        val msgEdit = EditText(activity)
        msgEdit.hint = activity.getString(R.string.feedback_message_hint)
        msgEdit.setHintTextColor(0xFF6B778F.toInt())
        msgEdit.setTextColor(COLOR_TEXT_PRIMARY)
        msgEdit.textSize = 12.5f
        msgEdit.gravity = Gravity.TOP or Gravity.START
        msgEdit.minLines = 3
        msgEdit.maxLines = 5
        msgEdit.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        msgEdit.filters = arrayOf(InputFilter.LengthFilter(FeedbackSubmitClient.MAX_MESSAGE_CHARS))
        msgEdit.background = makeRoundedBox(activity, COLOR_SURFACE_ELEVATED, COLOR_BORDER_SUBTLE, 12)
        msgEdit.setPadding(pad12, pad8, pad12, pad8)
        val editLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        editLp.bottomMargin = pad8
        msgEdit.layoutParams = editLp
        msgEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val len = s?.length ?: 0
                charCounterTv.text = activity.getString(
                    R.string.feedback_char_counter_format,
                    len,
                    FeedbackSubmitClient.MAX_MESSAGE_CHARS
                )
            }
        })
        body.addView(msgEdit)

        // --- 4. Collapsible Zero-PII Metadata Summary ---
        val metaToggleBtn = Button(activity)
        metaToggleBtn.text = activity.getString(R.string.feedback_btn_meta_toggle)
        metaToggleBtn.isAllCaps = false
        metaToggleBtn.textSize = 11f
        metaToggleBtn.setTextColor(COLOR_ACCENT_CYAN)
        metaToggleBtn.background = makeRoundedBox(activity, COLOR_SURFACE_ELEVATED, COLOR_BORDER_SUBTLE, 10)
        val metaBtnLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(activity, 36)
        )
        metaBtnLp.bottomMargin = pad6
        metaToggleBtn.layoutParams = metaBtnLp
        body.addView(metaToggleBtn)

        val metaPreviewTv = TextView(activity)
        metaPreviewTv.text = activity.getString(
            R.string.feedback_meta_summary_format,
            contextMeta.vc,
            contextMeta.versionName,
            contextMeta.appLang,
            contextMeta.activeMode,
            contextMeta.androidApi,
            if (contextMeta.companionEnabled) "ON" else "OFF"
        )
        metaPreviewTv.setTextColor(COLOR_TEXT_SECONDARY)
        metaPreviewTv.textSize = 10.5f
        metaPreviewTv.typeface = Typeface.MONOSPACE
        metaPreviewTv.visibility = View.GONE
        metaPreviewTv.background = makeRoundedBox(activity, COLOR_BG_BLACK, COLOR_BORDER_SUBTLE, 10)
        metaPreviewTv.setPadding(pad8, pad8, pad8, pad8)
        val metaTvLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        metaTvLp.bottomMargin = pad8
        metaPreviewTv.layoutParams = metaTvLp
        body.addView(metaPreviewTv)

        metaToggleBtn.setOnClickListener {
            metaPreviewTv.visibility = if (metaPreviewTv.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        // --- 5. Status / Cooldown Feedback Line + Action Buttons ---
        val dialogStatusTv = TextView(activity)
        dialogStatusTv.setTextColor(COLOR_ACCENT_CYAN)
        dialogStatusTv.textSize = 11f
        dialogStatusTv.setPadding(0, 0, 0, pad8)
        body.addView(dialogStatusTv)

        val initialCooldown = FeedbackSubmitClient.remainingCooldownSec(activity)
        if (initialCooldown > 0L) {
            dialogStatusTv.text = activity.getString(R.string.feedback_toast_cooldown_format, initialCooldown)
        } else {
            val proxyUrl = FeedbackSubmitClient.resolveConfiguredProxyUrl(activity)
            if (!FeedbackSubmitClient.isValidFeedbackProxyUrl(proxyUrl)) {
                dialogStatusTv.text = activity.getString(R.string.feedback_status_unconfigured_hint)
            } else {
                dialogStatusTv.visibility = View.GONE
            }
        }

        val btnRow = LinearLayout(activity)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.gravity = Gravity.CENTER_VERTICAL
        val btnRowLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        btnRowLp.topMargin = dp(activity, 4)
        btnRow.layoutParams = btnRowLp

        val copyFallbackBtn = Button(activity)
        copyFallbackBtn.text = activity.getString(R.string.feedback_btn_copy_summary)
        copyFallbackBtn.isAllCaps = false
        copyFallbackBtn.textSize = 11.5f
        copyFallbackBtn.setTextColor(COLOR_TEXT_PRIMARY)
        copyFallbackBtn.background = makeRoundedBox(activity, COLOR_SURFACE_ELEVATED, COLOR_BORDER_SUBTLE, 12)
        val copyLp = LinearLayout.LayoutParams(0, dp(activity, 42), 1f)
        copyLp.marginEnd = pad6
        copyFallbackBtn.layoutParams = copyLp
        btnRow.addView(copyFallbackBtn)

        val submitBtn = Button(activity)
        submitBtn.text = activity.getString(R.string.feedback_btn_submit)
        submitBtn.isAllCaps = false
        submitBtn.textSize = 12f
        submitBtn.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        submitBtn.setTextColor(COLOR_TEXT_DARK)
        submitBtn.background = makeRoundedBox(activity, COLOR_ACCENT_CYAN, COLOR_ACCENT_CYAN, 12)
        val submitLp = LinearLayout.LayoutParams(0, dp(activity, 42), 1.15f)
        submitBtn.layoutParams = submitLp
        btnRow.addView(submitBtn)

        body.addView(btnRow)
        rootScroll.addView(body)

        val dialog = AlertDialog.Builder(activity)
            .setView(rootScroll)
            .setNegativeButton(activity.getString(R.string.common_close), null)
            .create()

        copyFallbackBtn.setOnClickListener {
            val rawText = msgEdit.text?.toString().orEmpty()
            val payload = FeedbackSubmitClient.validateAndBuildPayload(
                category = selectedCategory,
                rating = selectedRating,
                rawMessage = rawText,
                contextMeta = contextMeta
            )
            if (payload == null) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.feedback_toast_validation_empty),
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            val summaryText = FeedbackSubmitClient.buildOfflineCopySummary(payload)
            copyToClipboard(activity, summaryText)
            Toast.makeText(
                activity,
                activity.getString(R.string.feedback_toast_copied),
                Toast.LENGTH_SHORT
            ).show()
        }

        submitBtn.setOnClickListener {
            if (isSubmitting) return@setOnClickListener
            val remSec = FeedbackSubmitClient.remainingCooldownSec(activity)
            if (remSec > 0L) {
                val msg = activity.getString(R.string.feedback_toast_cooldown_format, remSec)
                dialogStatusTv.visibility = View.VISIBLE
                dialogStatusTv.text = msg
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val rawText = msgEdit.text?.toString().orEmpty()
            if (rawText.trim().isEmpty()) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.feedback_toast_validation_empty),
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            isSubmitting = true
            submitBtn.isEnabled = false
            submitBtn.text = activity.getString(R.string.feedback_btn_submitting)

            FeedbackSubmitClient.submitAsync(
                context = activity,
                category = selectedCategory,
                rating = selectedRating,
                rawMessage = rawText,
                contextMeta = contextMeta
            ) { result: FeedbackSubmitResult ->
                if (activity.isFinishing || activity.isDestroyed) return@submitAsync
                isSubmitting = false
                submitBtn.isEnabled = true
                submitBtn.text = activity.getString(R.string.feedback_btn_submit)
                onStateUpdated()

                when (result.status) {
                    FeedbackSubmitStatus.SENT -> {
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.feedback_toast_sent_ok),
                            Toast.LENGTH_LONG
                        ).show()
                        dialog.dismiss()
                    }
                    FeedbackSubmitStatus.COOLDOWN_ACTIVE -> {
                        val msg = activity.getString(
                            R.string.feedback_toast_cooldown_format,
                            result.cooldownRemainingSec
                        )
                        dialogStatusTv.visibility = View.VISIBLE
                        dialogStatusTv.text = msg
                        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                    }
                    FeedbackSubmitStatus.UNCONFIGURED_PROXY -> {
                        val msg = activity.getString(R.string.feedback_toast_unconfigured_proxy)
                        dialogStatusTv.visibility = View.VISIBLE
                        dialogStatusTv.text = msg
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                    }
                    FeedbackSubmitStatus.INVALID_PROXY -> {
                        val msg = activity.getString(R.string.feedback_toast_invalid_proxy)
                        dialogStatusTv.visibility = View.VISIBLE
                        dialogStatusTv.text = msg
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                    }
                    FeedbackSubmitStatus.OFFLINE -> {
                        val msg = activity.getString(R.string.feedback_toast_offline)
                        dialogStatusTv.visibility = View.VISIBLE
                        dialogStatusTv.text = msg
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                    }
                    FeedbackSubmitStatus.VALIDATION_ERROR -> {
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.feedback_toast_validation_empty),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    FeedbackSubmitStatus.HTTP_ERROR,
                    FeedbackSubmitStatus.NETWORK_ERROR -> {
                        val msg = activity.getString(R.string.feedback_toast_network_error)
                        dialogStatusTv.visibility = View.VISIBLE
                        dialogStatusTv.text = msg
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        dialog.show()
    }

    private fun showProxyEndpointConfigDialog(
        activity: Activity,
        onSaved: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val pad16 = dp(activity, 16)
        val pad8 = dp(activity, 8)
        val container = LinearLayout(activity)
        container.orientation = LinearLayout.VERTICAL
        container.setBackgroundColor(COLOR_SURFACE_CARD)
        container.setPadding(pad16, pad16, pad16, pad8)

        val descTv = TextView(activity)
        descTv.text = activity.getString(R.string.feedback_endpoint_desc)
        descTv.setTextColor(COLOR_TEXT_SECONDARY)
        descTv.textSize = 11.5f
        descTv.setPadding(0, 0, 0, pad8)
        container.addView(descTv)

        val urlInput = EditText(activity)
        urlInput.setText(WallpaperPrefs.getFeedbackProxyUrl(activity))
        urlInput.hint = activity.getString(R.string.feedback_endpoint_hint)
        urlInput.setHintTextColor(0xFF6B778F.toInt())
        urlInput.setTextColor(COLOR_TEXT_PRIMARY)
        urlInput.textSize = 12f
        urlInput.isSingleLine = true
        urlInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        urlInput.background = makeRoundedBox(activity, COLOR_SURFACE_ELEVATED, COLOR_BORDER_SUBTLE, 10)
        urlInput.setPadding(dp(activity, 10), pad8, dp(activity, 10), pad8)
        container.addView(urlInput)

        val dlg = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.feedback_endpoint_title))
            .setView(container)
            .setNeutralButton(activity.getString(R.string.feedback_endpoint_clear)) { _, _ ->
                WallpaperPrefs.setFeedbackProxyUrl(activity, "")
                onSaved()
                Toast.makeText(
                    activity,
                    activity.getString(R.string.feedback_endpoint_cleared_toast),
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton(activity.getString(R.string.common_close), null)
            .setPositiveButton(activity.getString(R.string.feedback_endpoint_save), null)
            .create()

        dlg.setOnShowListener {
            val saveBtn = dlg.getButton(AlertDialog.BUTTON_POSITIVE)
            saveBtn.setOnClickListener {
                val entered = urlInput.text?.toString()?.trim().orEmpty()
                if (entered.isEmpty()) {
                    WallpaperPrefs.setFeedbackProxyUrl(activity, "")
                    onSaved()
                    dlg.dismiss()
                    return@setOnClickListener
                }
                if (!FeedbackSubmitClient.isValidFeedbackProxyUrl(entered)) {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.feedback_toast_invalid_proxy),
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
                WallpaperPrefs.setFeedbackProxyUrl(activity, entered)
                onSaved()
                Toast.makeText(
                    activity,
                    activity.getString(R.string.feedback_endpoint_saved_toast),
                    Toast.LENGTH_SHORT
                ).show()
                dlg.dismiss()
            }
        }
        dlg.show()
    }

    private fun copyToClipboard(context: Context, text: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("NIRA Feedback Summary", text))
        } catch (_: Throwable) {
        }
    }
}
// EOF_VERIFIED: FeedbackUiBinder.kt
