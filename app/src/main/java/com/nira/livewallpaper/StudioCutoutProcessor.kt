package com.nira.livewallpaper

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Queue 4A Zero-Cost AI Subject Cutout Processor & 2-Button Edge Touch-Up Engine (V3.5.8 / VC 29).
 *
 * - Uses Google Play Services ML Kit Subject Segmentation Thin Client
 *   (`com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1` — 0 bundled
 *   `.so`, 0 bundled TFLite model bloat, 100% 16 KB page-size safe).
 * - Checks Play Services & `ModuleInstallClient` availability with a deterministic 15 s timeout and
 *   graceful offline fallback so users can ALWAYS save a clean 9:16 + Pre-Blurred Home theme even
 *   when Play Services / thin-client model is unavailable or still downloading.
 * - Pure-JVM testable alpha mask threshold & feathered `Restore` / `Erase` brush engine.
 */
object StudioCutoutProcessor {

    const val MASK_WORK_WIDTH = 360
    const val MASK_WORK_HEIGHT = 640

    const val STATUS_OK = "CUTOUT_OK"
    const val STATUS_PREFLIGHT_SKIPPED = "CUTOUT_PREFLIGHT_SKIPPED"
    const val STATUS_GMS_UNAVAILABLE = "CUTOUT_GMS_UNAVAILABLE"
    const val STATUS_MODULE_DOWNLOADING = "CUTOUT_MODULE_DOWNLOADING"
    const val STATUS_NO_SUBJECT = "CUTOUT_NO_SUBJECT"
    const val STATUS_TIMEOUT_FALLBACK = "CUTOUT_TIMEOUT_FALLBACK"
    const val STATUS_ERROR_FALLBACK = "CUTOUT_ERROR_FALLBACK"

    enum class BrushMode {
        RESTORE,
        ERASE
    }

    data class CutoutMaskBuffer(
        val width: Int,
        val height: Int,
        val alphaMask: ByteArray
    ) {
        fun copyOf(): CutoutMaskBuffer = CutoutMaskBuffer(width, height, alphaMask.copyOf())
    }

    data class CutoutProcessResult(
        val success: Boolean,
        val mask: CutoutMaskBuffer?,
        val coverageRatio: Float,
        val statusCode: String,
        val messageEn: String,
        val messageTh: String
    ) {
        fun localizedMessage(preferThai: Boolean): String = if (preferThai) messageTh else messageEn
    }

    /**
     * Pure-JVM smooth anti-aliased confidence-to-alpha conversion (eliminates jagged binary edges).
     */
    fun thresholdConfidenceMask(
        confidences: FloatArray,
        width: Int,
        height: Int,
        lowEdge: Float = 0.32f,
        highEdge: Float = 0.68f
    ): CutoutMaskBuffer {
        val count = (width.coerceAtLeast(1) * height.coerceAtLeast(1))
        val out = ByteArray(count)
        val span = (highEdge - lowEdge).coerceAtLeast(0.05f)
        val n = min(count, confidences.size)
        for (i in 0 until n) {
            val c = confidences[i]
            val t = ((c - lowEdge) / span).coerceIn(0.0f, 1.0f)
            val smooth = t * t * (3.0f - 2.0f * t)
            out[i] = (smooth * 255.0f).roundToInt().coerceIn(0, 255).toByte()
        }
        return CutoutMaskBuffer(width = width.coerceAtLeast(1), height = height.coerceAtLeast(1), alphaMask = out)
    }

    /**
     * Pure-JVM feathered circular brush stroke for 2-button edge touch-up (`RESTORE` / `ERASE`).
     */
    fun applyBrushStroke(
        mask: CutoutMaskBuffer,
        centerX: Float,
        centerY: Float,
        radiusPx: Float,
        mode: BrushMode
    ) {
        val r = radiusPx.coerceIn(2.0f, 120.0f)
        val minX = max(0, floor(centerX - r).toInt())
        val maxX = min(mask.width - 1, ceil(centerX + r).toInt())
        val minY = max(0, floor(centerY - r).toInt())
        val maxY = min(mask.height - 1, ceil(centerY + r).toInt())
        val targetVal = if (mode == BrushMode.RESTORE) 255 else 0
        val innerR = r * 0.62f

        for (y in minY..maxY) {
            val dy = y - centerY
            val rowOff = y * mask.width
            for (x in minX..maxX) {
                val dx = x - centerX
                val dist = sqrt(dx * dx + dy * dy)
                if (dist > r) continue
                val idx = rowOff + x
                val cur = mask.alphaMask[idx].toInt() and 0xFF
                val next = if (dist <= innerR) {
                    targetVal
                } else {
                    val feather = ((r - dist) / (r - innerR).coerceAtLeast(0.001f)).coerceIn(0.0f, 1.0f)
                    if (mode == BrushMode.RESTORE) {
                        max(cur, (feather * 255f).roundToInt().coerceIn(0, 255))
                    } else {
                        min(cur, ((1f - feather) * 255f).roundToInt().coerceIn(0, 255))
                    }
                }
                mask.alphaMask[idx] = next.coerceIn(0, 255).toByte()
            }
        }
    }

    fun computeForegroundCoverageRatio(mask: CutoutMaskBuffer): Float {
        if (mask.alphaMask.isEmpty()) return 0f
        var fgPixels = 0
        for (b in mask.alphaMask) {
            if ((b.toInt() and 0xFF) >= 128) fgPixels++
        }
        return fgPixels.toFloat() / mask.alphaMask.size.toFloat()
    }

    /**
     * Runs ML Kit Subject Segmentation asynchronously on a downscaled copy of `cropped9x16`
     * with deterministic timeout, StudioCanaryGuard RAM/OOM checks, and graceful offline fallback.
     * Strictly invoked ONLY from MainActivity / PhotoStudioUiBinder (NEVER NiraWallpaperService!).
     */
    fun runAutoCutoutAsync(
        context: Context,
        cropped9x16: Bitmap,
        onResult: (CutoutProcessResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())
        val delivered = AtomicBoolean(false)

        fun deliverOnce(res: CutoutProcessResult) {
            if (delivered.compareAndSet(false, true)) {
                mainHandler.post { onResult(res) }
            }
        }

        val preFlight = StudioCanaryGuard.evaluatePreFlight(appCtx, StudioCanaryGuard.StudioStage.AI_CUTOUT)
        if (!preFlight.canProceed || !preFlight.allowAiCutout) {
            deliverOnce(
                CutoutProcessResult(
                    success = false,
                    mask = null,
                    coverageRatio = 0f,
                    statusCode = STATUS_PREFLIGHT_SKIPPED,
                    messageEn = "Low RAM/Thermal guard active — continuing with clean full-bleed 9:16 theme.",
                    messageTh = "ระบบป้องกัน RAM/ความร้อนทำงาน — ข้ามการตัดพื้นหลังเพื่อบันทึกธีม 9:16 ได้ทันที"
                )
            )
            return
        }

        val gmsStatus = try {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appCtx)
        } catch (_: Throwable) {
            ConnectionResult.SERVICE_MISSING
        }
        if (gmsStatus != ConnectionResult.SUCCESS) {
            deliverOnce(
                CutoutProcessResult(
                    success = false,
                    mask = null,
                    coverageRatio = 0f,
                    statusCode = STATUS_GMS_UNAVAILABLE,
                    messageEn = "Google Play Services unavailable — continuing with clean full-bleed 9:16 theme.",
                    messageTh = "ไม่พบ Google Play Services — ข้ามการตัดพื้นหลังและใช้ธีม 9:16 เต็มจอได้ทันที"
                )
            )
            return
        }

        val workBmp = try {
            Bitmap.createScaledBitmap(cropped9x16, MASK_WORK_WIDTH, MASK_WORK_HEIGHT, true)
        } catch (t: Throwable) {
            StudioCanaryGuard.handleStudioFailure(appCtx, StudioCanaryGuard.StudioStage.AI_CUTOUT, t)
            deliverOnce(
                CutoutProcessResult(
                    success = false,
                    mask = null,
                    coverageRatio = 0f,
                    statusCode = STATUS_ERROR_FALLBACK,
                    messageEn = "Memory guard triggered — continuing with clean full-bleed 9:16 theme.",
                    messageTh = "ป้องกันหน่วยความจำเต็ม — ข้ามการตัดพื้นหลังเพื่อบันทึกธีม 9:16 ได้อย่างปลอดภัย"
                )
            )
            return
        }

        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        val segmenter = try {
            SubjectSegmentation.getClient(options)
        } catch (t: Throwable) {
            StudioCanaryGuard.recycleBitmapsSafe(listOf(workBmp))
            deliverOnce(
                CutoutProcessResult(
                    success = false,
                    mask = null,
                    coverageRatio = 0f,
                    statusCode = STATUS_GMS_UNAVAILABLE,
                    messageEn = "ML Kit thin client unavailable — continuing with clean full-bleed 9:16 theme.",
                    messageTh = "โมดูล ML Kit ยังไม่พร้อมใช้งาน — ใช้ธีม 9:16 เต็มจอและพรีเบลอ Home ได้ทันที"
                )
            )
            return
        }

        fun closeResources() {
            try { segmenter.close() } catch (_: Throwable) {}
            if (workBmp !== cropped9x16) {
                StudioCanaryGuard.recycleBitmapsSafe(listOf(workBmp))
            }
        }

        val timeoutRunnable = Runnable {
            if (!delivered.get()) {
                closeResources()
                deliverOnce(
                    CutoutProcessResult(
                        success = false,
                        mask = null,
                        coverageRatio = 0f,
                        statusCode = STATUS_TIMEOUT_FALLBACK,
                        messageEn = "AI cutout timed out (offline/first download) — save full-bleed 9:16 theme now or retry later.",
                        messageTh = "โมดูล AI กำลังดาวน์โหลดหรือออฟไลน์ — บันทึกธีม 9:16 เต็มจอได้ทันทีโดยไม่ต้องรอ"
                    )
                )
            }
        }
        mainHandler.postDelayed(timeoutRunnable, StudioCanaryGuard.MAX_CUTOUT_TIMEOUT_MS)

        fun executeSegmentationInference() {
            try {
                val inputImage = InputImage.fromBitmap(workBmp, 0)
                segmenter.process(inputImage)
                    .addOnSuccessListener { segResult ->
                        mainHandler.removeCallbacks(timeoutRunnable)
                        try {
                            val confBuf: FloatBuffer? = segResult.foregroundConfidenceMask
                            if (confBuf == null) {
                                closeResources()
                                deliverOnce(
                                    CutoutProcessResult(
                                        success = false,
                                        mask = null,
                                        coverageRatio = 0f,
                                        statusCode = STATUS_NO_SUBJECT,
                                        messageEn = "No foreground subject detected — continuing as full-bleed 9:16 theme.",
                                        messageTh = "ไม่พบวัตถุหลักชัดเจน — ใช้เป็นธีม 9:16 เต็มจอพร้อมพรีเบลอ Home ได้เลย"
                                    )
                                )
                                return@addOnSuccessListener
                            }
                            confBuf.rewind()
                            val count = MASK_WORK_WIDTH * MASK_WORK_HEIGHT
                            val floats = FloatArray(min(count, confBuf.remaining()))
                            confBuf.get(floats)
                            val mask = thresholdConfidenceMask(floats, MASK_WORK_WIDTH, MASK_WORK_HEIGHT)
                            val coverage = computeForegroundCoverageRatio(mask)
                            closeResources()
                            if (coverage < 0.02f || coverage > 0.97f) {
                                deliverOnce(
                                    CutoutProcessResult(
                                        success = false,
                                        mask = null,
                                        coverageRatio = coverage,
                                        statusCode = STATUS_NO_SUBJECT,
                                        messageEn = "Subject blends with background — continuing as clean full-bleed 9:16 theme.",
                                        messageTh = "ภาพพื้นหลังกลืนกับวัตถุหลัก — ใช้เป็นธีม 9:16 เต็มจอได้อย่างสวยงาม"
                                    )
                                )
                            } else {
                                deliverOnce(
                                    CutoutProcessResult(
                                        success = true,
                                        mask = mask,
                                        coverageRatio = coverage,
                                        statusCode = STATUS_OK,
                                        messageEn = "AI Cutout ready — refine hair/edges with Restore or Erase.",
                                        messageTh = "ตัดพื้นหลัง AI สำเร็จ — แต่งขอบเพิ่มเติมด้วย Restore / Erase ได้เลย"
                                    )
                                )
                            }
                        } catch (t: Throwable) {
                            StudioCanaryGuard.handleStudioFailure(appCtx, StudioCanaryGuard.StudioStage.AI_CUTOUT, t)
                            closeResources()
                            deliverOnce(
                                CutoutProcessResult(
                                    success = false,
                                    mask = null,
                                    coverageRatio = 0f,
                                    statusCode = STATUS_ERROR_FALLBACK,
                                    messageEn = "Cutout fallback activated — continuing as full-bleed 9:16 theme.",
                                    messageTh = "ระบบสำรองทำงานอัตโนมัติ — บันทึกธีม 9:16 เต็มจอได้ทันที"
                                )
                            )
                        }
                    }
                    .addOnFailureListener {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        closeResources()
                        deliverOnce(
                            CutoutProcessResult(
                                success = false,
                                mask = null,
                                coverageRatio = 0f,
                                statusCode = STATUS_MODULE_DOWNLOADING,
                                messageEn = "AI model not downloaded yet (offline?) — you can still save a crisp 9:16 + pre-blurred Home theme.",
                                messageTh = "โมดูล AI ยังไม่ได้ดาวน์โหลด (หรือออฟไลน์) — ยังสามารถบันทึกธีม 9:16 + พรีเบลอ Home ได้ทันที"
                            )
                        )
                    }
            } catch (t: Throwable) {
                mainHandler.removeCallbacks(timeoutRunnable)
                StudioCanaryGuard.handleStudioFailure(appCtx, StudioCanaryGuard.StudioStage.AI_CUTOUT, t)
                closeResources()
                deliverOnce(
                    CutoutProcessResult(
                        success = false,
                        mask = null,
                        coverageRatio = 0f,
                        statusCode = STATUS_ERROR_FALLBACK,
                        messageEn = "Cutout skipped safely — continuing as full-bleed 9:16 theme.",
                        messageTh = "ข้ามการตัดพื้นหลังอย่างปลอดภัย — บันทึกธีม 9:16 เต็มจอได้ทันที"
                    )
                )
            }
        }

        try {
            val moduleInstall = ModuleInstall.getClient(appCtx)
            moduleInstall.areModulesAvailable(segmenter)
                .addOnSuccessListener { resp ->
                    if (delivered.get()) return@addOnSuccessListener
                    if (resp.areModulesAvailable()) {
                        executeSegmentationInference()
                    } else {
                        val installReq = ModuleInstallRequest.newBuilder().addApi(segmenter).build()
                        moduleInstall.installModules(installReq)
                            .addOnSuccessListener {
                                if (!delivered.get()) executeSegmentationInference()
                            }
                            .addOnFailureListener {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                closeResources()
                                deliverOnce(
                                    CutoutProcessResult(
                                        success = false,
                                        mask = null,
                                        coverageRatio = 0f,
                                        statusCode = STATUS_MODULE_DOWNLOADING,
                                        messageEn = "Offline / Play Services AI module pending — continuing with clean full-bleed 9:16 theme.",
                                        messageTh = "ออฟไลน์หรือกำลังรอโมดูล AI — บันทึกธีม 9:16 เต็มจอพร้อมพรีเบลอ Home ได้ทันที"
                                    )
                                )
                            }
                    }
                }
                .addOnFailureListener {
                    if (!delivered.get()) executeSegmentationInference()
                }
        } catch (_: Throwable) {
            if (!delivered.get()) executeSegmentationInference()
        }
    }

    /**
     * Composites `mask` onto `croppedLockBg` to produce a True Alpha foreground PNG Bitmap
     * for Lock/Home Depth Clock layering (`cutout_fg.png`).
     */
    fun renderCutoutBitmap(croppedLockBg: Bitmap, mask: CutoutMaskBuffer): Bitmap {
        val outW = croppedLockBg.width
        val outH = croppedLockBg.height
        val srcPixels = IntArray(outW * outH)
        croppedLockBg.getPixels(srcPixels, 0, outW, 0, 0, outW, outH)

        val mw = mask.width
        val mh = mask.height
        val mBytes = mask.alphaMask
        val scaleX = mw.toFloat() / outW.coerceAtLeast(1).toFloat()
        val scaleY = mh.toFloat() / outH.coerceAtLeast(1).toFloat()

        for (y in 0 until outH) {
            val fy = (y * scaleY).coerceIn(0f, (mh - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, mh - 1)
            val wy = fy - y0
            val rowOut = y * outW
            val mRow0 = y0 * mw
            val mRow1 = y1 * mw
            for (x in 0 until outW) {
                val fx = (x * scaleX).coerceIn(0f, (mw - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, mw - 1)
                val wx = fx - x0
                val a00 = mBytes[mRow0 + x0].toInt() and 0xFF
                val a10 = mBytes[mRow0 + x1].toInt() and 0xFF
                val a01 = mBytes[mRow1 + x0].toInt() and 0xFF
                val a11 = mBytes[mRow1 + x1].toInt() and 0xFF
                val top = a00 + (a10 - a00) * wx
                val bot = a01 + (a11 - a01) * wx
                val alpha = (top + (bot - top) * wy).roundToInt().coerceIn(0, 255)
                val rgb = srcPixels[rowOut + x] and 0x00FFFFFF
                srcPixels[rowOut + x] = if (alpha == 0) 0 else ((alpha shl 24) or rgb)
            }
        }
        val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(srcPixels, 0, outW, 0, 0, outW, outH)
        return outBmp
    }

    /**
     * Renders a compact live touch-up preview bitmap highlighting kept subject at full vibrancy
     * and masked-out background dimmed with a subtle cyber magenta/obsidian tint.
     */
    fun renderTouchUpOverlayPreview(previewBg: Bitmap, mask: CutoutMaskBuffer): Bitmap {
        val w = mask.width
        val h = mask.height
        val scaledBg = if (previewBg.width == w && previewBg.height == h) {
            previewBg
        } else {
            Bitmap.createScaledBitmap(previewBg, w, h, true)
        }
        val pixels = IntArray(w * h)
        scaledBg.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaledBg !== previewBg && !scaledBg.isRecycled) {
            scaledBg.recycle()
        }
        val mBytes = mask.alphaMask
        for (i in pixels.indices) {
            val a = mBytes[i].toInt() and 0xFF
            if (a < 250) {
                val c = pixels[i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val keep = a / 255f
                val bgMix = 1f - keep
                val nr = (r * (keep + bgMix * 0.24f) + 18f * bgMix).roundToInt().coerceIn(0, 255)
                val ng = (g * (keep + bgMix * 0.20f) + 8f * bgMix).roundToInt().coerceIn(0, 255)
                val nb = (b * (keep + bgMix * 0.28f) + 28f * bgMix).roundToInt().coerceIn(0, 255)
                pixels[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
// EOF_VERIFIED: StudioCutoutProcessor.kt
