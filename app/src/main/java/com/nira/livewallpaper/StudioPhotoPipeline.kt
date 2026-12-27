package com.nira.livewallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Queue 4A Local-Only Photo Studio Pipeline (V3.5.8 / VC 29).
 *
 * - Pure-JVM testable 9:16 Safe-Zone crop math & OOM-safe power-of-two `inSampleSize` calculator.
 * - Zero storage permissions: reads strictly from Android Photo Picker / SAF `content://` URI.
 * - Built-in zero-dependency JPEG EXIF orientation reader so portrait camera photos orient properly.
 * - Pre-bakes crisp 9:16 Lock wallpaper (`1080x1920` max) + pre-blurred Home wallpaper
 *   (`blurRadius = 16`, `dimOverlayAlpha = 0`, 0% runtime blur GPU cost).
 */
object StudioPhotoPipeline {

    const val TARGET_ASPECT_9_16 = 9.0f / 16.0f
    const val EXPORT_WIDTH_PX = 1080
    const val EXPORT_HEIGHT_PX = 1920
    const val HOME_BLUR_WIDTH_PX = 540
    const val HOME_BLUR_HEIGHT_PX = 960
    const val THUMB_WIDTH_PX = 270
    const val THUMB_HEIGHT_PX = 480
    const val DEFAULT_HOME_BLUR_RADIUS = 16
    const val MAX_DECODE_PIXELS_NORMAL = 2_560_000L
    const val MAX_DECODE_PIXELS_CONSTRAINED = 1_200_000L

    data class SafeZoneRectNorm(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)
    }

    data class LockScreenSafeZones(
        val statusBar: SafeZoneRectNorm,
        val lockClock: SafeZoneRectNorm,
        val bottomDock: SafeZoneRectNorm
    )

    data class CropRectPx(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int
    ) {
        val right: Int get() = left + width
        val bottom: Int get() = top + height
        val aspectRatio: Float get() = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1).toFloat()
    }

    fun defaultLockScreenSafeZones(): LockScreenSafeZones = LockScreenSafeZones(
        statusBar = SafeZoneRectNorm(0.0f, 0.0f, 1.0f, 0.055f),
        lockClock = SafeZoneRectNorm(0.10f, 0.11f, 0.90f, 0.31f),
        bottomDock = SafeZoneRectNorm(0.06f, 0.84f, 0.94f, 0.97f)
    )

    /**
     * Pure-JVM OOM-safe power-of-two `inSampleSize` calculator capping both longest edge
     * (`maxDim`) and total decoded pixel budget (`maxPixels`) across extreme aspect ratios.
     */
    fun computeSafeInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        maxDim: Int = StudioCanaryGuard.MAX_DIM_NORMAL,
        maxPixels: Long = MAX_DECODE_PIXELS_NORMAL
    ): Int {
        if (srcWidth <= 0 || srcHeight <= 0) return 1
        val safeMaxDim = maxDim.coerceIn(256, 2048)
        val safeMaxPixels = maxPixels.coerceAtLeast(262_144L)
        var sample = 1
        while (sample < 64) {
            val outW = (srcWidth / sample).coerceAtLeast(1)
            val outH = (srcHeight / sample).coerceAtLeast(1)
            val totalPixels = outW.toLong() * outH.toLong()
            if (outW <= safeMaxDim && outH <= safeMaxDim && totalPixels <= safeMaxPixels) {
                break
            }
            sample *= 2
        }
        return sample
    }

    /**
     * Pure-JVM 9:16 Safe-Zone crop rectangle math clamped strictly inside `[0..srcWidth] x [0..srcHeight]`.
     * - `zoom` in `[1.0f..4.0f]` (`1.0f` = maximal 9:16 fit inside source)
     * - `panNormX`, `panNormY` in `[-1.0f..1.0f]` (`0f` = centered)
     */
    fun computeCropRect9x16(
        srcWidth: Int,
        srcHeight: Int,
        zoom: Float = 1.0f,
        panNormX: Float = 0.0f,
        panNormY: Float = 0.0f
    ): CropRectPx {
        if (srcWidth <= 0 || srcHeight <= 0) {
            return CropRectPx(0, 0, 1, 1)
        }
        val safeZoom = if (zoom.isFinite()) zoom.coerceIn(1.0f, 4.0f) else 1.0f
        val safePanX = if (panNormX.isFinite()) panNormX.coerceIn(-1.0f, 1.0f) else 0.0f
        val safePanY = if (panNormY.isFinite()) panNormY.coerceIn(-1.0f, 1.0f) else 0.0f

        val srcAspect = srcWidth.toFloat() / srcHeight.toFloat()
        val baseW: Float
        val baseH: Float
        if (srcAspect > TARGET_ASPECT_9_16) {
            baseH = srcHeight.toFloat()
            baseW = baseH * TARGET_ASPECT_9_16
        } else {
            baseW = srcWidth.toFloat()
            baseH = baseW / TARGET_ASPECT_9_16
        }

        val cropW = (baseW / safeZoom).roundToInt().coerceIn(1, srcWidth)
        val cropH = (baseH / safeZoom).roundToInt().coerceIn(1, srcHeight)

        val maxLeft = (srcWidth - cropW).coerceAtLeast(0)
        val maxTop = (srcHeight - cropH).coerceAtLeast(0)
        val centerLeft = maxLeft * 0.5f
        val centerTop = maxTop * 0.5f

        val left = (centerLeft + safePanX * centerLeft).roundToInt().coerceIn(0, maxLeft)
        val top = (centerTop + safePanY * centerTop).roundToInt().coerceIn(0, maxTop)
        return CropRectPx(left = left, top = top, width = cropW, height = cropH)
    }

    /**
     * Decodes a local user-picked photo URI safely with OOM-guarded downsampling & EXIF rotation.
     */
    fun decodeSafPhotoBounded(
        context: Context,
        uri: Uri,
        maxDimOverride: Int? = null
    ): Bitmap? {
        val appCtx = context.applicationContext
        val preFlight = StudioCanaryGuard.evaluatePreFlight(appCtx, StudioCanaryGuard.StudioStage.PICK_DECODE)
        if (!preFlight.canProceed) return null

        val effMaxDim = (maxDimOverride ?: preFlight.recommendedMaxDim).coerceIn(512, StudioCanaryGuard.MAX_DIM_NORMAL)
        val effMaxPixels = if (effMaxDim <= StudioCanaryGuard.MAX_DIM_CONSTRAINED) {
            MAX_DECODE_PIXELS_CONSTRAINED
        } else {
            MAX_DECODE_PIXELS_NORMAL
        }

        return try {
            val boundsOpts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            appCtx.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: return null

            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return null

            val rotationDeg = readJpegExifRotationSafe(appCtx, uri)
            val sampleSize = computeSafeInSampleSize(rawW, rawH, effMaxDim, effMaxPixels)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
            }
            val decoded = appCtx.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            if (rotationDeg == 0) {
                decoded
            } else {
                val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (rotated !== decoded && !decoded.isRecycled) {
                    decoded.recycle()
                }
                rotated
            }
        } catch (t: Throwable) {
            StudioCanaryGuard.handleStudioFailure(appCtx, StudioCanaryGuard.StudioStage.PICK_DECODE, t)
            null
        }
    }

    /**
     * Crops and scales the source Bitmap cleanly to 9:16 Lock Wallpaper dimensions.
     */
    fun cropAndScaleTo9x16(
        src: Bitmap,
        cropRect: CropRectPx,
        targetW: Int = EXPORT_WIDTH_PX,
        targetH: Int = EXPORT_HEIGHT_PX
    ): Bitmap {
        val safeW = targetW.coerceIn(360, EXPORT_WIDTH_PX)
        val safeH = targetH.coerceIn(640, EXPORT_HEIGHT_PX)
        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvasRef = Canvas(out)
        val clampedLeft = cropRect.left.coerceIn(0, (src.width - 1).coerceAtLeast(0))
        val clampedTop = cropRect.top.coerceIn(0, (src.height - 1).coerceAtLeast(0))
        val clampedRight = (clampedLeft + cropRect.width).coerceIn(clampedLeft + 1, src.width)
        val clampedBottom = (clampedTop + cropRect.height).coerceIn(clampedTop + 1, src.height)
        val srcRect = Rect(clampedLeft, clampedTop, clampedRight, clampedBottom)
        val dstRect = Rect(0, 0, safeW, safeH)
        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvasRef.drawBitmap(src, srcRect, dstRect, drawPaint)
        return out
    }

    /**
     * Pure-JVM bounded Home pre-blur box pass radius for 540x960 (1/2 of 1080p) 2-pass blur.
     * Prevents 1/4-scale 3-pass over-blur (~64px smudge on 1080p+) while delivering a soft ~12-16px glass blur.
     */
    fun computeBoundedHomeBlurPassRadius(blurRadius: Int): Int {
        val safeRadius = blurRadius.coerceIn(0, 25)
        if (safeRadius <= 0) return 0
        return (safeRadius / 5).coerceIn(1, 3)
    }

    /**
     * Generates a smooth pre-blurred Home wallpaper (`blurRadius = 16`, `dimOverlayAlpha = 0`)
     * using a 2-pass separable box blur at 540x960 (0% darkening, soft ~12-16px effective blur on 1080p+).
     */
    fun buildPreBlurredHomeBitmap(
        lockBg: Bitmap,
        blurRadius: Int = DEFAULT_HOME_BLUR_RADIUS
    ): Bitmap {
        val passRadius = computeBoundedHomeBlurPassRadius(blurRadius)
        if (passRadius <= 0) {
            return Bitmap.createScaledBitmap(lockBg, HOME_BLUR_WIDTH_PX, HOME_BLUR_HEIGHT_PX, true)
        }
        val workW = HOME_BLUR_WIDTH_PX
        val workH = HOME_BLUR_HEIGHT_PX
        val scaled = Bitmap.createScaledBitmap(lockBg, workW, workH, true)
        val out = if (scaled.isMutable && scaled.config == Bitmap.Config.ARGB_8888) {
            scaled
        } else {
            val copy = scaled.copy(Bitmap.Config.ARGB_8888, true)
            if (scaled !== lockBg && !scaled.isRecycled) {
                scaled.recycle()
            }
            copy
        }
        val pixels = IntArray(workW * workH)
        out.getPixels(pixels, 0, workW, 0, 0, workW, workH)
        val temp = IntArray(workW * workH)
        repeat(2) {
            boxBlurHorizontal(pixels, temp, workW, workH, passRadius)
            boxBlurVertical(temp, pixels, workW, workH, passRadius)
        }
        out.setPixels(pixels, 0, workW, 0, 0, workW, workH)
        return out
    }

    fun buildThumbnailBitmap(lockBg: Bitmap): Bitmap {
        return Bitmap.createScaledBitmap(lockBg, THUMB_WIDTH_PX, THUMB_HEIGHT_PX, true)
    }

    fun encodePngBytes(bitmap: Bitmap): ByteArray {
        val baos = ByteArrayOutputStream(64 * 1024)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return baos.toByteArray()
    }

    @Suppress("DEPRECATION")
    fun encodeWebpOrPngThumbBytes(bitmap: Bitmap): ByteArray {
        val baos = ByteArrayOutputStream(24 * 1024)
        val ok = try {
            bitmap.compress(Bitmap.CompressFormat.WEBP, 82, baos)
        } catch (_: Throwable) {
            false
        }
        if (!ok || baos.size() == 0) {
            baos.reset()
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, baos)
        }
        return baos.toByteArray()
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (y in 0 until h) {
            val rowOff = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val c = src[rowOff + i.coerceIn(0, w - 1)]
                rSum += (c ushr 16) and 0xFF
                gSum += (c ushr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (x in 0 until w) {
                dst[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val addIdx = rowOff + min(x + r + 1, w - 1)
                val subIdx = rowOff + max(x - r, 0)
                val cAdd = src[addIdx]
                val cSub = src[subIdx]
                rSum += ((cAdd ushr 16) and 0xFF) - ((cSub ushr 16) and 0xFF)
                gSum += ((cAdd ushr 8) and 0xFF) - ((cSub ushr 8) and 0xFF)
                bSum += (cAdd and 0xFF) - (cSub and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val c = src[i.coerceIn(0, h - 1) * w + x]
                rSum += (c ushr 16) and 0xFF
                gSum += (c ushr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val addY = min(y + r + 1, h - 1)
                val subY = max(y - r, 0)
                val cAdd = src[addY * w + x]
                val cSub = src[subY * w + x]
                rSum += ((cAdd ushr 16) and 0xFF) - ((cSub ushr 16) and 0xFF)
                gSum += ((cAdd ushr 8) and 0xFF) - ((cSub ushr 8) and 0xFF)
                bSum += (cAdd and 0xFF) - (cSub and 0xFF)
            }
        }
    }

    /**
     * Lightweight zero-dependency JPEG EXIF orientation parser (reads only APP1 header <= 64 KB).
     */
    private fun readJpegExifRotationSafe(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { raw ->
                val bis = BufferedInputStream(raw, 8192)
                parseJpegOrientationFromStream(bis)
            } ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    private fun parseJpegOrientationFromStream(input: InputStream): Int {
        val header = ByteArray(65536)
        var total = 0
        while (total < header.size) {
            val n = input.read(header, total, header.size - total)
            if (n <= 0) break
            total += n
        }
        if (total < 12) return 0
        if ((header[0].toInt() and 0xFF) != 0xFF || (header[1].toInt() and 0xFF) != 0xD8) return 0

        var pos = 2
        while (pos + 4 < total) {
            if ((header[pos].toInt() and 0xFF) != 0xFF) break
            val marker = header[pos + 1].toInt() and 0xFF
            pos += 2
            if (marker == 0xD9 || marker == 0xDA) break
            val segLen = ((header[pos].toInt() and 0xFF) shl 8) or (header[pos + 1].toInt() and 0xFF)
            if (segLen < 2 || pos + segLen > total) break
            if (marker == 0xE1 && segLen >= 16) {
                val exifStart = pos + 2
                if (header[exifStart] == 'E'.code.toByte() &&
                    header[exifStart + 1] == 'x'.code.toByte() &&
                    header[exifStart + 2] == 'i'.code.toByte() &&
                    header[exifStart + 3] == 'f'.code.toByte()
                ) {
                    val tiffStart = exifStart + 6
                    if (tiffStart + 8 < pos + segLen) {
                        val littleEndian = (header[tiffStart] == 'I'.code.toByte() && header[tiffStart + 1] == 'I'.code.toByte())
                        val ifdOffset = readInt32(header, tiffStart + 4, littleEndian)
                        val ifdStart = tiffStart + ifdOffset
                        if (ifdStart >= tiffStart && ifdStart + 2 < pos + segLen) {
                            val entries = readUInt16(header, ifdStart, littleEndian)
                            for (i in 0 until entries) {
                                val entryPos = ifdStart + 2 + i * 12
                                if (entryPos + 12 > pos + segLen) break
                                val tag = readUInt16(header, entryPos, littleEndian)
                                if (tag == 0x0112) {
                                    val orient = readUInt16(header, entryPos + 8, littleEndian)
                                    return when (orient) {
                                        3 -> 180
                                        6 -> 90
                                        8 -> 270
                                        else -> 0
                                    }
                                }
                            }
                        }
                    }
                }
            }
            pos += segLen
        }
        return 0
    }

    private fun readUInt16(buf: ByteArray, off: Int, littleEndian: Boolean): Int {
        val b0 = buf[off].toInt() and 0xFF
        val b1 = buf[off + 1].toInt() and 0xFF
        return if (littleEndian) (b1 shl 8) or b0 else (b0 shl 8) or b1
    }

    private fun readInt32(buf: ByteArray, off: Int, littleEndian: Boolean): Int {
        val b0 = buf[off].toInt() and 0xFF
        val b1 = buf[off + 1].toInt() and 0xFF
        val b2 = buf[off + 2].toInt() and 0xFF
        val b3 = buf[off + 3].toInt() and 0xFF
        return if (littleEndian) {
            (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
        } else {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
    }

    fun isAspectWithinTolerance(actualAspect: Float, targetAspect: Float = TARGET_ASPECT_9_16, tol: Float = 0.03f): Boolean {
        return abs(actualAspect - targetAspect) <= tol
    }
}
// EOF_VERIFIED: StudioPhotoPipeline.kt
