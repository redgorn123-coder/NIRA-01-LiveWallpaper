package com.nira.livewallpaper

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * Queue 4A 3-Tap Local-Only Photo Studio Wizard & My Studio Library Binder (V3.5.8 / VC 29).
 *
 * - Tap 1: Pick & 9:16 Safe-Zone Crop (Lock Clock / Status Bar / Bottom Dock dashed guides + pan/zoom).
 * - Tap 2: Zero-Cost AI Subject Cutout (ML Kit Thin Client) + 2-Button Edge Touch-Up (`Restore` / `Erase`)
 *          with graceful offline/unavailable fallback into clean full-bleed 9:16 + Pre-Blurred Home.
 * - Tap 3: Auto-Palette (`androidx.palette`) + Atomic Save into `nira_vault/custom_studio/<customId>/`
 *          (100% Local-Only — NEVER uploaded, NEVER shared, NEVER synced to Cloud Firestore).
 * - Strictly recycles every working Bitmap on dismiss/refresh (0 Memory Leak) & 0 K2 Paint/View shadowing.
 */
object PhotoStudioUiBinder {

    class LibraryHandles(
        private val refreshAction: () -> Unit,
        private val releaseAction: () -> Unit
    ) {
        fun refresh() {
            refreshAction()
        }

        fun release() {
            releaseAction()
        }
    }

    /**
     * Interactive 9:16 Safe-Zone Crop Canvas View (Tap 1).
     */
    private class StudioCropCanvasView(context: Context) : View(context) {
        private var sourceBitmap: Bitmap? = null
        var zoomFactor: Float = 1.0f
            private set
        var panNormX: Float = 0.0f
            private set
        var panNormY: Float = 0.0f
            private set

        private var lastTouchX = 0f
        private var lastTouchY = 0f
        private val safeZones = StudioPhotoPipeline.defaultLockScreenSafeZones()

        private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = NiraUiTokens.COLOR_ACCENT_CYAN
            this.style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xAAFFFFFF.toInt()
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        private val guideLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xDDEAF7FF.toInt()
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        private val clockPreviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0x99FFFFFF.toInt()
            textSize = 68f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        private val dstRectF = RectF()
        private val dstRect = Rect()
        private val srcRect = Rect()

        fun setBitmap(bmp: Bitmap?) {
            sourceBitmap = bmp
            zoomFactor = 1.0f
            panNormX = 0f
            panNormY = 0f
            invalidate()
        }

        fun setZoom(z: Float) {
            zoomFactor = z.coerceIn(1.0f, 3.0f)
            invalidate()
        }

        fun currentCropRect(): StudioPhotoPipeline.CropRectPx {
            val bmp = sourceBitmap ?: return StudioPhotoPipeline.CropRectPx(0, 0, 1, 1)
            return StudioPhotoPipeline.computeCropRect9x16(
                srcWidth = bmp.width,
                srcHeight = bmp.height,
                zoom = zoomFactor,
                panNormX = panNormX,
                panNormY = panNormY
            )
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    lastTouchX = event.x
                    lastTouchY = event.y
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    lastTouchX = event.x
                    lastTouchY = event.y
                    val frameW = dstRectF.width().coerceAtLeast(100f)
                    val frameH = dstRectF.height().coerceAtLeast(100f)
                    panNormX = (panNormX - (dx / frameW) * 2.2f).coerceIn(-1.0f, 1.0f)
                    panNormY = (panNormY - (dy / frameH) * 2.2f).coerceIn(-1.0f, 1.0f)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val vw = width.toFloat().coerceAtLeast(1f)
            val vh = height.toFloat().coerceAtLeast(1f)
            val targetAspect = StudioPhotoPipeline.TARGET_ASPECT_9_16
            val frameH = min(vh - 12f, (vw - 12f) / targetAspect).coerceAtLeast(64f)
            val frameW = frameH * targetAspect
            val left = (vw - frameW) * 0.5f
            val top = (vh - frameH) * 0.5f
            dstRectF.set(left, top, left + frameW, top + frameH)
            dstRect.set(left.toInt(), top.toInt(), (left + frameW).toInt(), (top + frameH).toInt())

            val bmp = sourceBitmap
            if (bmp != null && !bmp.isRecycled) {
                val crop = currentCropRect()
                srcRect.set(crop.left, crop.top, crop.right, crop.bottom)
                canvas.drawBitmap(bmp, srcRect, dstRect, bmpPaint)
            }

            // Outer 9:16 crop border
            canvas.drawRect(dstRectF, framePaint)

            // Status Bar Safe Zone
            val sb = safeZones.statusBar
            canvas.drawRect(
                left + frameW * sb.left,
                top + frameH * sb.top,
                left + frameW * sb.right,
                top + frameH * sb.bottom,
                guidePaint
            )

            // Lock Clock Safe Zone
            val clk = safeZones.lockClock
            val clkRect = RectF(
                left + frameW * clk.left,
                top + frameH * clk.top,
                left + frameW * clk.right,
                top + frameH * clk.bottom
            )
            canvas.drawRoundRect(clkRect, 14f, 14f, guidePaint)
            canvas.drawText("11:30", clkRect.centerX(), clkRect.centerY() + 20f, clockPreviewPaint)
            canvas.drawText("CLOCK SAFE ZONE", clkRect.centerX(), clkRect.top + 26f, guideLabelPaint)

            // Bottom Dock Safe Zone
            val dock = safeZones.bottomDock
            val dockRect = RectF(
                left + frameW * dock.left,
                top + frameH * dock.top,
                left + frameW * dock.right,
                top + frameH * dock.bottom
            )
            canvas.drawRoundRect(dockRect, 14f, 14f, guidePaint)
            canvas.drawText("DOCK SAFE ZONE", dockRect.centerX(), dockRect.centerY() + 8f, guideLabelPaint)
        }
    }

    /**
     * Interactive 2-Button (`Restore` / `Erase`) Cutout Touch-Up View (Tap 2).
     */
    private class StudioMaskTouchUpView(context: Context) : View(context) {
        private var basePreviewBitmap: Bitmap? = null
        private var overlayBitmap: Bitmap? = null
        private var maskBuffer: StudioCutoutProcessor.CutoutMaskBuffer? = null
        var brushMode: StudioCutoutProcessor.BrushMode = StudioCutoutProcessor.BrushMode.RESTORE
        var brushRadiusMaskPx: Float = 22f

        private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = NiraUiTokens.COLOR_ACCENT_EMERALD
            this.style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val dstRectF = RectF()
        private val dstRect = Rect()

        fun bindPreview(croppedBg: Bitmap?, mask: StudioCutoutProcessor.CutoutMaskBuffer?) {
            basePreviewBitmap = croppedBg
            maskBuffer = mask
            rebuildOverlay()
        }

        fun rebuildOverlay() {
            val prev = overlayBitmap
            val bg = basePreviewBitmap
            val mask = maskBuffer
            overlayBitmap = if (bg != null && !bg.isRecycled && mask != null) {
                StudioCutoutProcessor.renderTouchUpOverlayPreview(bg, mask)
            } else {
                null
            }
            if (prev != null && prev !== overlayBitmap && !prev.isRecycled) {
                try { prev.recycle() } catch (_: Throwable) {}
            }
            invalidate()
        }

        fun releaseOverlay() {
            val prev = overlayBitmap
            overlayBitmap = null
            if (prev != null && !prev.isRecycled) {
                try { prev.recycle() } catch (_: Throwable) {}
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val mask = maskBuffer ?: return false
            if (dstRectF.width() < 10f || dstRectF.height() < 10f) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val nx = ((event.x - dstRectF.left) / dstRectF.width()).coerceIn(0f, 1f)
                    val ny = ((event.y - dstRectF.top) / dstRectF.height()).coerceIn(0f, 1f)
                    StudioCutoutProcessor.applyBrushStroke(
                        mask = mask,
                        centerX = nx * (mask.width - 1),
                        centerY = ny * (mask.height - 1),
                        radiusPx = brushRadiusMaskPx,
                        mode = brushMode
                    )
                    rebuildOverlay()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val vw = width.toFloat().coerceAtLeast(1f)
            val vh = height.toFloat().coerceAtLeast(1f)
            val targetAspect = StudioPhotoPipeline.TARGET_ASPECT_9_16
            val frameH = min(vh - 10f, (vw - 10f) / targetAspect).coerceAtLeast(64f)
            val frameW = frameH * targetAspect
            val left = (vw - frameW) * 0.5f
            val top = (vh - frameH) * 0.5f
            dstRectF.set(left, top, left + frameW, top + frameH)
            dstRect.set(left.toInt(), top.toInt(), (left + frameW).toInt(), (top + frameH).toInt())

            val drawBmp = overlayBitmap ?: basePreviewBitmap
            if (drawBmp != null && !drawBmp.isRecycled) {
                canvas.drawBitmap(drawBmp, null, dstRect, bmpPaint)
            }
            canvas.drawRect(dstRectF, borderPaint)
        }
    }

    /**
     * Opens the 3-Tap Local-Only Photo Studio Wizard for a user-picked photo URI.
     */
    fun showPhotoStudioWizardDialog(
        activity: Activity,
        photoUri: Uri,
        onThemeSaved: (CustomStudioThemeStore.CustomStudioPackRecord) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val mainHandler = Handler(Looper.getMainLooper())
        val worker = Executors.newSingleThreadExecutor { r: Runnable ->
            Thread(r, "NiraPhotoStudio").apply { isDaemon = true }
        }
        val preferThai = LocalePrefHelper.isThaiEffective(activity)

        var released = false
        var currentStep = 1 // 1 = Crop, 2 = AI Cutout + Touch-Up, 3 = Auto-Palette & Save
        var sourceBmp: Bitmap? = null
        var croppedLockBmp: Bitmap? = null
        var homeBlurBmp: Bitmap? = null
        var cutoutMask: StudioCutoutProcessor.CutoutMaskBuffer? = null
        var originalAiMask: StudioCutoutProcessor.CutoutMaskBuffer? = null
        var cutoutEnabled = false
        var extractedPalette: StudioPaletteExtractor.ExtractedStudioPalette =
            StudioPaletteExtractor.buildPaletteFromSwatches(null, null, null, null, null)
        var selectedIconShape = "SQUIRCLE"
        var isBusy = false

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

        // Top Bar
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val btnClose = Button(activity).apply {
            text = activity.getString(R.string.common_cancel)
            isAllCaps = false
            textSize = 11.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF102038.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(10)
            }
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { dialog.dismiss() }
        }
        val headerCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val stepTitleText = TextView(activity).apply {
            text = activity.getString(R.string.studio_step1_title)
            NiraUiTokens.applyTitleStyle(this, sizeSp = 15f)
        }
        val stepSubText = TextView(activity).apply {
            text = activity.getString(R.string.studio_local_only_badge)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = NiraUiTokens.COLOR_ACCENT_EMERALD)
        }
        headerCol.addView(stepTitleText)
        headerCol.addView(stepSubText)
        topRow.addView(btnClose)
        topRow.addView(headerCol)
        root.addView(topRow)

        val busyBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.VISIBLE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(6)
            ).apply { bottomMargin = dp(8) }
        }
        root.addView(busyBar)

        val contentScroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        val contentHost = FrameLayout(activity).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // --- STEP 1 CONTAINER: 9:16 Safe-Zone Crop ---
        val step1Box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val cropView = StudioCropCanvasView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(390)
            ).apply { bottomMargin = dp(10) }
        }
        val zoomLabel = TextView(activity).apply {
            text = activity.getString(R.string.studio_crop_zoom_label, 100)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
            typeface = Typeface.MONOSPACE
        }
        val zoomSeek = SeekBar(activity).apply {
            max = 200 // 1.00x .. 3.00x
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val pct = 100 + progress
                    zoomLabel.text = activity.getString(R.string.studio_crop_zoom_label, pct)
                    cropView.setZoom(pct / 100f)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        step1Box.addView(cropView)
        step1Box.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_step1_hint)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f)
            setPadding(0, 0, 0, dp(6))
        })
        step1Box.addView(zoomLabel)
        step1Box.addView(zoomSeek)

        // --- STEP 2 CONTAINER: Zero-Cost AI Cutout + 2-Button Edge Touch-Up ---
        val step2Box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val touchUpView = StudioMaskTouchUpView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(360)
            ).apply { bottomMargin = dp(8) }
        }
        val cutoutStatusText = TextView(activity).apply {
            text = activity.getString(R.string.studio_cutout_running)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = NiraUiTokens.COLOR_ACCENT_CYAN)
            setPadding(0, 0, 0, dp(8))
        }
        val brushRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val btnBrushRestore = Button(activity).apply {
            text = activity.getString(R.string.studio_btn_restore)
            isAllCaps = false
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
        }
        val btnBrushErase = Button(activity).apply {
            text = activity.getString(R.string.studio_btn_erase)
            isAllCaps = false
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
        }
        brushRow.addView(btnBrushRestore)
        brushRow.addView(btnBrushErase)

        val cutoutUtilRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val btnResetMask = Button(activity).apply {
            text = activity.getString(R.string.studio_btn_reset_mask)
            isAllCaps = false
            textSize = 10.5f
            setTextColor(NiraUiTokens.COLOR_TEXT_LABEL)
            background = NiraUiTokens.makePill(activity, 0xFF102038.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(6) }
        }
        val btnSkipCutout = Button(activity).apply {
            text = activity.getString(R.string.studio_btn_skip_cutout)
            isAllCaps = false
            textSize = 10.5f
            setTextColor(0xFFF5D061.toInt())
            background = NiraUiTokens.makePill(activity, 0xFF1A1C2C.toInt(), 0x88F5D061.toInt(), 10)
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1.3f)
        }
        cutoutUtilRow.addView(btnResetMask)
        cutoutUtilRow.addView(btnSkipCutout)

        step2Box.addView(touchUpView)
        step2Box.addView(cutoutStatusText)
        step2Box.addView(brushRow)
        step2Box.addView(cutoutUtilRow)

        // --- STEP 3 CONTAINER: Auto-Palette & Save 4-in-1 Pack ---
        val step3Box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val dualPreviewRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(210)
            ).apply { bottomMargin = dp(10) }
        }
        val step3LockImg = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(6) }
        }
        val step3HomeImg = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        dualPreviewRow.addView(step3LockImg)
        dualPreviewRow.addView(step3HomeImg)

        val paletteRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val themeNameInput = EditText(activity).apply {
            hint = activity.getString(R.string.studio_name_hint)
            setText(activity.getString(R.string.studio_default_theme_name))
            setHintTextColor(0xFF6B85A4.toInt())
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            textSize = 13f
            isSingleLine = true
            background = NiraUiTokens.makePill(activity, 0xFF0A1426.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { bottomMargin = dp(10) }
        }
        val shapeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val step3SummaryText = TextView(activity).apply {
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10.5f, color = 0xFFB9E5FF.toInt())
        }

        step3Box.addView(dualPreviewRow)
        step3Box.addView(paletteRow)
        step3Box.addView(themeNameInput)
        step3Box.addView(shapeRow)
        step3Box.addView(step3SummaryText)

        contentHost.addView(step1Box)
        contentHost.addView(step2Box)
        contentHost.addView(step3Box)
        contentScroll.addView(contentHost)
        root.addView(contentScroll)

        // Bottom Navigation Row
        val bottomBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        val btnPrev = Button(activity).apply {
            text = activity.getString(R.string.common_back)
            isAllCaps = false
            textSize = 12f
            visibility = View.GONE
            setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
            background = NiraUiTokens.makePill(activity, 0xFF10243E.toInt(), NiraUiTokens.COLOR_BORDER_SUBTLE, 14)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 0.7f).apply { marginEnd = dp(8) }
        }
        val btnPrimary = Button(activity).apply {
            text = activity.getString(R.string.studio_btn_next_cutout)
            isAllCaps = false
            textSize = 13f
            isEnabled = false
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
            background = NiraUiTokens.makePill(activity, NiraUiTokens.COLOR_ACCENT_CYAN, NiraUiTokens.COLOR_ACCENT_CYAN, 14)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.4f)
        }
        bottomBar.addView(btnPrev)
        bottomBar.addView(btnPrimary)
        root.addView(bottomBar)

        // Named local functions declared BEFORE callers (Kotlin 2.2.10 K2 safe)
        fun refreshBrushButtons() {
            val isRestore = touchUpView.brushMode == StudioCutoutProcessor.BrushMode.RESTORE
            btnBrushRestore.setTextColor(if (isRestore) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnBrushRestore.typeface = Typeface.create(Typeface.SANS_SERIF, if (isRestore) Typeface.BOLD else Typeface.NORMAL)
            btnBrushRestore.background = NiraUiTokens.makePill(
                activity,
                if (isRestore) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFF102038.toInt(),
                if (isRestore) NiraUiTokens.COLOR_ACCENT_EMERALD else NiraUiTokens.COLOR_BORDER_SUBTLE,
                12
            )
            btnBrushErase.setTextColor(if (!isRestore) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
            btnBrushErase.typeface = Typeface.create(Typeface.SANS_SERIF, if (!isRestore) Typeface.BOLD else Typeface.NORMAL)
            btnBrushErase.background = NiraUiTokens.makePill(
                activity,
                if (!isRestore) 0xFFFF4D6D.toInt() else 0xFF102038.toInt(),
                if (!isRestore) 0xFFFF4D6D.toInt() else NiraUiTokens.COLOR_BORDER_SUBTLE,
                12
            )
            val hasMask = cutoutMask != null && cutoutEnabled
            btnBrushRestore.isEnabled = hasMask
            btnBrushErase.isEnabled = hasMask
            btnResetMask.isEnabled = originalAiMask != null
        }

        fun rebuildShapeSelector() {
            shapeRow.removeAllViews()
            val shapes = listOf("SQUIRCLE" to "Squircle", "CIRCLE" to "Circle", "ROUNDED_SQUARE" to "Rounded", "HEX_CYBER" to "Hex")
            for ((code, lbl) in shapes) {
                val sel = code == selectedIconShape
                shapeRow.addView(Button(activity).apply {
                    text = lbl
                    isAllCaps = false
                    textSize = 10.5f
                    setTextColor(if (sel) NiraUiTokens.COLOR_TEXT_ON_ACCENT else NiraUiTokens.COLOR_TEXT_LABEL)
                    background = NiraUiTokens.makePill(
                        activity,
                        if (sel) extractedPalette.sharedTokens.primaryArgb else 0xFF102038.toInt(),
                        if (sel) extractedPalette.sharedTokens.primaryArgb else NiraUiTokens.COLOR_BORDER_SUBTLE,
                        10
                    )
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
                    setPadding(dp(2), 0, dp(2), 0)
                    setOnClickListener {
                        selectedIconShape = code
                        rebuildShapeSelector()
                    }
                })
            }
        }

        fun rebuildPaletteChips() {
            paletteRow.removeAllViews()
            val tokens = extractedPalette.sharedTokens
            val chips = listOf(
                "Primary" to tokens.primaryColorHex,
                "Accent" to tokens.accentColorHex,
                "Blur 16px" to "Dim 0%"
            )
            for ((idx, pair) in chips.withIndex()) {
                val chipColor = when (idx) {
                    0 -> tokens.primaryArgb
                    1 -> tokens.accentArgb
                    else -> NiraUiTokens.COLOR_ACCENT_EMERALD
                }
                paletteRow.addView(TextView(activity).apply {
                    text = "${pair.first}\n${pair.second}"
                    gravity = Gravity.CENTER
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setTextColor(0xFF04101C.toInt())
                    background = NiraUiTokens.makePill(activity, chipColor, chipColor, 10)
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx < 2) marginEnd = dp(6)
                    }
                })
            }
        }

        fun updateStepChrome() {
            step1Box.visibility = if (currentStep == 1) View.VISIBLE else View.GONE
            step2Box.visibility = if (currentStep == 2) View.VISIBLE else View.GONE
            step3Box.visibility = if (currentStep == 3) View.VISIBLE else View.GONE
            btnPrev.visibility = if (currentStep > 1) View.VISIBLE else View.GONE
            busyBar.visibility = if (isBusy) View.VISIBLE else View.GONE
            btnPrimary.isEnabled = !isBusy && sourceBmp != null
            btnPrev.isEnabled = !isBusy
            when (currentStep) {
                1 -> {
                    stepTitleText.text = activity.getString(R.string.studio_step1_title)
                    btnPrimary.text = activity.getString(R.string.studio_btn_next_cutout)
                }
                2 -> {
                    stepTitleText.text = activity.getString(R.string.studio_step2_title)
                    btnPrimary.text = activity.getString(R.string.studio_btn_next_palette)
                    refreshBrushButtons()
                }
                else -> {
                    stepTitleText.text = activity.getString(R.string.studio_step3_title)
                    btnPrimary.text = activity.getString(R.string.studio_btn_save_pack)
                    rebuildPaletteChips()
                    rebuildShapeSelector()
                    val modeTag = if (cutoutEnabled && cutoutMask != null) {
                        activity.getString(R.string.studio_badge_cutout_ready)
                    } else {
                        activity.getString(R.string.studio_badge_fullbleed)
                    }
                    step3SummaryText.text = activity.getString(R.string.studio_step3_summary, modeTag)
                }
            }
        }

        fun enterStep2WithCroppedPhoto() {
            val src = sourceBmp ?: return
            val cropRect = cropView.currentCropRect()
            isBusy = true
            currentStep = 2
            cutoutStatusText.text = activity.getString(R.string.studio_cutout_running)
            updateStepChrome()

            worker.execute {
                val cropped = try {
                    StudioPhotoPipeline.cropAndScaleTo9x16(src, cropRect)
                } catch (t: Throwable) {
                    StudioCanaryGuard.handleStudioFailure(activity, StudioCanaryGuard.StudioStage.PICK_DECODE, t)
                    null
                }
                mainHandler.post {
                    if (released) {
                        StudioCanaryGuard.recycleBitmapsSafe(listOf(cropped))
                        return@post
                    }
                    if (cropped == null) {
                        isBusy = false
                        currentStep = 1
                        updateStepChrome()
                        Toast.makeText(activity, activity.getString(R.string.studio_toast_oom_abort), Toast.LENGTH_LONG).show()
                        return@post
                    }
                    val oldCropped = croppedLockBmp
                    croppedLockBmp = cropped
                    StudioCanaryGuard.recycleBitmapsSafe(listOf(oldCropped))
                    touchUpView.bindPreview(cropped, null)

                    StudioCutoutProcessor.runAutoCutoutAsync(activity, cropped) { res: StudioCutoutProcessor.CutoutProcessResult ->
                        if (released) return@runAutoCutoutAsync
                        isBusy = false
                        cutoutMask = res.mask
                        originalAiMask = res.mask?.copyOf()
                        cutoutEnabled = res.success && res.mask != null
                        cutoutStatusText.text = res.localizedMessage(preferThai)
                        cutoutStatusText.setTextColor(
                            if (cutoutEnabled) NiraUiTokens.COLOR_ACCENT_EMERALD else 0xFFF5D061.toInt()
                        )
                        touchUpView.bindPreview(croppedLockBmp, if (cutoutEnabled) cutoutMask else null)
                        updateStepChrome()
                    }
                }
            }
        }

        fun enterStep3BuildPaletteAndBlur() {
            val lockBmp = croppedLockBmp ?: return
            isBusy = true
            currentStep = 3
            updateStepChrome()
            worker.execute {
                val blurPair = try {
                    val blur = StudioPhotoPipeline.buildPreBlurredHomeBitmap(lockBmp, StudioPhotoPipeline.DEFAULT_HOME_BLUR_RADIUS)
                    val pal = StudioPaletteExtractor.extractFromBitmap(lockBmp)
                    blur to pal
                } catch (t: Throwable) {
                    StudioCanaryGuard.handleStudioFailure(activity, StudioCanaryGuard.StudioStage.BLUR_EXPORT, t)
                    null
                }
                mainHandler.post {
                    if (released) {
                        StudioCanaryGuard.recycleBitmapsSafe(listOf(blurPair?.first))
                        return@post
                    }
                    isBusy = false
                    if (blurPair == null) {
                        currentStep = 2
                        updateStepChrome()
                        Toast.makeText(activity, activity.getString(R.string.studio_toast_oom_abort), Toast.LENGTH_LONG).show()
                        return@post
                    }
                    val oldBlur = homeBlurBmp
                    homeBlurBmp = blurPair.first
                    StudioCanaryGuard.recycleBitmapsSafe(listOf(oldBlur))
                    extractedPalette = blurPair.second
                    step3LockImg.setImageBitmap(lockBmp)
                    step3HomeImg.setImageBitmap(homeBlurBmp)
                    updateStepChrome()
                }
            }
        }

        fun executeFinalSave() {
            val lockBmp = croppedLockBmp ?: return
            val blurBmp = homeBlurBmp ?: return
            val activeMask = if (cutoutEnabled) cutoutMask else null
            val chosenName = CustomStudioThemeStore.sanitizeDisplayName(
                themeNameInput.text?.toString(),
                activity.getString(R.string.studio_default_theme_name)
            )
            isBusy = true
            updateStepChrome()
            worker.execute {
                var cutoutBmp: Bitmap? = null
                val saveRes = try {
                    if (activeMask != null) {
                        cutoutBmp = StudioCutoutProcessor.renderCutoutBitmap(lockBmp, activeMask)
                    }
                    CustomStudioThemeStore.savePackFromBitmaps(
                        context = activity.applicationContext,
                        displayName = chosenName,
                        lockBg = lockBmp,
                        homeBlur = blurBmp,
                        cutoutFg = cutoutBmp,
                        palette = extractedPalette,
                        iconShape = selectedIconShape
                    )
                } catch (t: Throwable) {
                    StudioCanaryGuard.handleStudioFailure(
                        activity.applicationContext,
                        StudioCanaryGuard.StudioStage.BLUR_EXPORT,
                        t,
                        listOf(cutoutBmp)
                    )
                    CustomStudioThemeStore.SavePackResult(
                        success = false,
                        record = null,
                        statusCode = "STUDIO_OOM_ABORTED",
                        messageEn = "Memory guard stopped save safely.",
                        messageTh = "ระบบป้องกันหน่วยความจำหยุดการบันทึกอย่างปลอดภัยแล้ว"
                    )
                } finally {
                    StudioCanaryGuard.recycleBitmapsSafe(listOf(cutoutBmp))
                }
                mainHandler.post {
                    if (released) return@post
                    isBusy = false
                    Toast.makeText(activity, saveRes.localizedMessage(preferThai), Toast.LENGTH_LONG).show()
                    val rec = saveRes.record
                    if (saveRes.success && rec != null) {
                        dialog.dismiss()
                        onThemeSaved(rec)
                    } else {
                        updateStepChrome()
                    }
                }
            }
        }

        btnBrushRestore.setOnClickListener {
            touchUpView.brushMode = StudioCutoutProcessor.BrushMode.RESTORE
            refreshBrushButtons()
        }
        btnBrushErase.setOnClickListener {
            touchUpView.brushMode = StudioCutoutProcessor.BrushMode.ERASE
            refreshBrushButtons()
        }
        btnResetMask.setOnClickListener {
            val orig = originalAiMask
            if (orig != null) {
                cutoutMask = orig.copyOf()
                cutoutEnabled = true
                touchUpView.bindPreview(croppedLockBmp, cutoutMask)
                refreshBrushButtons()
            }
        }
        btnSkipCutout.setOnClickListener {
            cutoutEnabled = false
            touchUpView.bindPreview(croppedLockBmp, null)
            enterStep3BuildPaletteAndBlur()
        }
        btnPrev.setOnClickListener {
            if (isBusy) return@setOnClickListener
            currentStep = (currentStep - 1).coerceAtLeast(1)
            updateStepChrome()
        }
        btnPrimary.setOnClickListener {
            if (isBusy) return@setOnClickListener
            when (currentStep) {
                1 -> enterStep2WithCroppedPhoto()
                2 -> enterStep3BuildPaletteAndBlur()
                else -> executeFinalSave()
            }
        }

        dialog.setContentView(root)
        dialog.setOnDismissListener {
            released = true
            mainHandler.removeCallbacksAndMessages(null)
            worker.shutdownNow()
            touchUpView.releaseOverlay()
            StudioCanaryGuard.recycleBitmapsSafe(listOf(sourceBmp, croppedLockBmp, homeBlurBmp))
            sourceBmp = null
            croppedLockBmp = null
            homeBlurBmp = null
            StudioCanaryGuard.cleanupStagingDir(activity.applicationContext)
        }
        dialog.show()

        // Async OOM-safe photo decode for Tap 1
        isBusy = true
        updateStepChrome()
        worker.execute {
            val decoded = StudioPhotoPipeline.decodeSafPhotoBounded(activity.applicationContext, photoUri)
            mainHandler.post {
                if (released) {
                    StudioCanaryGuard.recycleBitmapsSafe(listOf(decoded))
                    return@post
                }
                isBusy = false
                if (decoded == null) {
                    Toast.makeText(activity, activity.getString(R.string.studio_toast_decode_failed), Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                    return@post
                }
                sourceBmp = decoded
                cropView.setBitmap(decoded)
                updateStepChrome()
            }
        }
    }

    /**
     * Attaches the `My Studio` Local-Only Custom Theme Library section (CTA + selectable/deletable cards).
     */
    fun attachMyStudioSection(
        activity: Activity,
        parent: LinearLayout,
        onCreateNewThemeClick: () -> Unit,
        onOpenCustomPreview: (CustomStudioThemeStore.CustomStudioPackRecord) -> Unit,
        onPacksChanged: () -> Unit,
        onOpenVideoStudioClick: (() -> Unit)? = null,
        onOpenMixerGlslClick: (() -> Unit)? = null
    ): LibraryHandles {
        val thumbBitmaps = ArrayList<Bitmap>(12)

        fun dp(v: Int): Int = NiraUiTokens.dp(activity, v)

        fun recycleThumbs() {
            StudioCanaryGuard.recycleBitmapsSafe(thumbBitmaps)
            thumbBitmaps.clear()
        }

        fun formatBytes(bytes: Long): String {
            return if (bytes >= 1024L * 1024L) {
                String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            } else {
                "${(bytes / 1024L).coerceAtLeast(1L)} KB"
            }
        }

        parent.addView(
            NiraUiTokens.makeSectionHeader(
                context = activity,
                glyph = NiraGlyphView.GlyphType.SPARK_ICON_PORT,
                title = activity.getString(R.string.studio_library_header_title),
                accentArgb = NiraUiTokens.COLOR_ACCENT_EMERALD
            )
        )
        parent.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_library_header_subtitle)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 11f)
            setPadding(0, 0, 0, dp(10))
        })

        // Primary 3-Tap Photo Studio + Queue 4B Video Studio & 6-Layer Mixer/GLSL CTA Card
        val ctaCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = NiraUiTokens.makeGlassCard(
                activity,
                bgColor = 0xE60A1E34.toInt(),
                borderColor = NiraUiTokens.COLOR_ACCENT_EMERALD,
                radiusDp = 16
            )
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        ctaCard.addView(Button(activity).apply {
            text = activity.getString(R.string.studio_cta_create_my_theme)
            isAllCaps = false
            textSize = 13f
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
                dp(44)
            ).apply { bottomMargin = dp(8) }
            setOnClickListener { onCreateNewThemeClick() }
        })
        if (onOpenVideoStudioClick != null) {
            ctaCard.addView(Button(activity).apply {
                text = activity.getString(R.string.studio_cta_video_studio)
                isAllCaps = false
                textSize = 12.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
                background = NiraUiTokens.makePill(
                    activity,
                    NiraUiTokens.COLOR_ACCENT_CYAN,
                    NiraUiTokens.COLOR_ACCENT_CYAN,
                    14
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(42)
                ).apply { bottomMargin = dp(8) }
                setOnClickListener { onOpenVideoStudioClick() }
            })
        }
        if (onOpenMixerGlslClick != null) {
            ctaCard.addView(Button(activity).apply {
                text = activity.getString(R.string.studio_cta_mixer_glsl)
                isAllCaps = false
                textSize = 12f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setTextColor(NiraUiTokens.COLOR_TEXT_TITLE)
                background = NiraUiTokens.makePill(
                    activity,
                    0xFF10243E.toInt(),
                    NiraUiTokens.COLOR_ACCENT_CYAN,
                    14
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(40)
                ).apply { bottomMargin = dp(6) }
                setOnClickListener { onOpenMixerGlslClick() }
            })
        }
        ctaCard.addView(TextView(activity).apply {
            text = activity.getString(R.string.studio_cta_privacy_note)
            NiraUiTokens.applyCaptionStyle(this, sizeSp = 10f, color = 0xFFB9E5FF.toInt())
        })
        parent.addView(ctaCard)

        val gridHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        parent.addView(gridHost)

        // Named local fun declared BEFORE callers (Kotlin 2.2.10 K2 safe)
        fun rebuildGrid() {
            if (activity.isFinishing || activity.isDestroyed) return
            recycleThumbs()
            gridHost.removeAllViews()
            val packs = CustomStudioThemeStore.listCustomPacks(activity)
            val activeSetId = WallpaperPrefs.getActiveThemeSetId(activity)

            if (packs.isEmpty()) {
                gridHost.addView(TextView(activity).apply {
                    text = activity.getString(R.string.studio_library_empty)
                    NiraUiTokens.applyCaptionStyle(this, sizeSp = 11.5f)
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(18), dp(8), dp(18))
                })
                return
            }

            var i = 0
            while (i < packs.size) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(10) }
                }
                for (c in 0 until 2) {
                    val rec = packs.getOrNull(i + c)
                    if (rec == null) {
                        row.addView(LinearLayout(activity).apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        continue
                    }
                    val isActive = rec.customId.equals(activeSetId, ignoreCase = true)
                    val thumbBmp = CustomStudioThemeStore.decodeBoundedFileBitmap(
                        CustomStudioThemeStore.resolveThumbFile(activity, rec.customId),
                        maxDim = 360
                    )
                    if (thumbBmp != null) thumbBitmaps.add(thumbBmp)

                    val card = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = NiraUiTokens.makeGlassCard(
                            activity,
                            bgColor = if (isActive) 0xE60F243E.toInt() else NiraUiTokens.surfaceCardColor(activity),
                            borderColor = if (isActive) rec.manifest.sharedTokens.primaryArgb else NiraUiTokens.COLOR_BORDER_SUBTLE,
                            radiusDp = 16
                        )
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (c == 0) marginEnd = dp(8)
                        }
                        setOnClickListener { onOpenCustomPreview(rec) }
                    }
                    card.addView(ImageView(activity).apply {
                        if (thumbBmp != null) setImageBitmap(thumbBmp) else setBackgroundColor(rec.manifest.proceduralBgTopArgb)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        contentDescription = rec.manifest.name
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(140)
                        ).apply { bottomMargin = dp(6) }
                    })
                    card.addView(TextView(activity).apply {
                        text = (if (isActive) "● " else "") + rec.manifest.name
                        NiraUiTokens.applyTitleStyle(this, sizeSp = 12f)
                        isSingleLine = true
                    })
                    val modeBadge = when {
                        rec.hasVideoBackground -> activity.getString(R.string.studio_badge_custom_video)
                        rec.hasProceduralBackground -> activity.getString(R.string.studio_badge_custom_glsl)
                        rec.hasCutout -> activity.getString(R.string.studio_badge_cutout_ready)
                        else -> activity.getString(R.string.studio_badge_fullbleed)
                    }
                    card.addView(TextView(activity).apply {
                        text = "$modeBadge • ${formatBytes(rec.totalBytes)}"
                        NiraUiTokens.applyCaptionStyle(this, sizeSp = 9.5f, color = rec.manifest.sharedTokens.primaryArgb)
                        isSingleLine = true
                        setPadding(0, dp(2), 0, dp(6))
                    })

                    val actionRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    }
                    actionRow.addView(Button(activity).apply {
                        text = activity.getString(R.string.downloads_btn_preview)
                        isAllCaps = false
                        textSize = 10f
                        setTextColor(NiraUiTokens.COLOR_TEXT_ON_ACCENT)
                        background = NiraUiTokens.makePill(
                            activity,
                            rec.manifest.sharedTokens.primaryArgb,
                            rec.manifest.sharedTokens.primaryArgb,
                            9
                        )
                        layoutParams = LinearLayout.LayoutParams(0, dp(30), 1.3f).apply { marginEnd = dp(4) }
                        setPadding(dp(2), 0, dp(2), 0)
                        setOnClickListener { onOpenCustomPreview(rec) }
                    })
                    actionRow.addView(Button(activity).apply {
                        text = "🗑️"
                        isAllCaps = false
                        textSize = 10.5f
                        setTextColor(0xFFFFB4C2.toInt())
                        background = NiraUiTokens.makePill(activity, 0xFF2B1018.toInt(), 0xFF7A2838.toInt(), 9)
                        layoutParams = LinearLayout.LayoutParams(dp(34), dp(30))
                        setPadding(0, 0, 0, 0)
                        setOnClickListener {
                            AlertDialog.Builder(activity)
                                .setTitle(activity.getString(R.string.studio_delete_dialog_title))
                                .setMessage(activity.getString(R.string.studio_delete_dialog_msg, rec.manifest.name))
                                .setPositiveButton(activity.getString(R.string.studio_btn_delete_confirm)) { _, _ ->
                                    CustomStudioThemeStore.deleteCustomPack(activity, rec.customId)
                                    Toast.makeText(
                                        activity,
                                        activity.getString(R.string.studio_toast_deleted, rec.manifest.name),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onPacksChanged()
                                    rebuildGrid()
                                }
                                .setNegativeButton(activity.getString(R.string.common_cancel), null)
                                .show()
                        }
                    })
                    card.addView(actionRow)
                    row.addView(card)
                }
                gridHost.addView(row)
                i += 2
            }
        }

        rebuildGrid()

        return LibraryHandles(
            refreshAction = { rebuildGrid() },
            releaseAction = { recycleThumbs() }
        )
    }
}
// EOF_VERIFIED: PhotoStudioUiBinder.kt
