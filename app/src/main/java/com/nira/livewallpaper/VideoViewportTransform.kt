package com.nira.livewallpaper

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.File
import kotlin.math.abs

/**
 * Cached metadata probed locally from a user-imported video in `nira_vault` (100% Offline, Zero-PII).
 */
data class VideoMetadataSnapshot(
    val width: Int = 0,
    val height: Int = 0,
    val rotationDegrees: Int = 0,
    val fps: Float = 30f,
    val isValid: Boolean = false
) {
    fun normalizedRotation(): Int = VideoViewportTransform.normalizeRotation(rotationDegrees)

    fun displayWidth(): Int {
        if (!isValid || width <= 0 || height <= 0) return 0
        return if (normalizedRotation() % 180 == 90) height else width
    }

    fun displayHeight(): Int {
        if (!isValid || width <= 0 || height <= 0) return 0
        return if (normalizedRotation() % 180 == 90) width else height
    }
}

/**
 * Center-Crop (Aspect-Fill) UV scale factors applied to normalized `[0..1]` quad coordinates.
 */
data class CenterCropUv(
    val scaleX: Float,
    val scaleY: Float
)

/**
 * Data-driven Layer & Stage FX decoupling specification (V3.5.4 / VC 25).
 * - Decouples Character, Aura Pedestal FX, Stage Recess, and HUD/Energy Bar cleanly.
 * - On `THEME_USER_VIDEO`, the fixed-perspective Aura Pedestal & Recess are strictly bound to
 *   `characterVisible` (never rendered as a floating pedestal over standalone user videos).
 * - Preserves an extensible `fxProfileId` anchor for future Per-Character FX systems.
 */
data class CharacterStageFxSpec(
    val characterVisible: Boolean,
    val pedestalFxEnabled: Boolean,
    val stageRecessEnabled: Boolean,
    val hudAndBarEnabled: Boolean,
    val isVideoFastPassthrough: Boolean,
    val fxProfileId: String
)

/**
 * In-memory draft preview overrides passed from `MainActivity` to its preview renderer so
 * browsing/swiping theme cards never mutates live `WallpaperPrefs` or Home wallpaper before Apply.
 */
data class PreviewRenderOverrides(
    val themeMode: String,
    val showCharacter: Boolean,
    val videoHudOverlay: Boolean,
    val activeThemeId: String
)

/**
 * Universal User Video Viewport Transform, Rotation Normalization & Layer Decoupling Helper (V3.5.4 / VC 25).
 *
 * - 100% Offline, Zero-PII, Zero-GC in per-frame GL transform helpers.
 * - Guarantees mathematically accurate Center-Crop (Aspect-Fill) across all aspect ratios
 *   (9:16, 16:9, 4:3, 1:1, 21:9, 32:9), pixel aspect ratios (PAR), and rotation metadata
 *   (0/90/180/270 deg) for both `SurfaceTexture` OES video and `poster.webp` fallback.
 */
object VideoViewportTransform {

    private const val MIN_COVER_UV_SCALE = 0.05f
    private const val MAX_COVER_UV_SCALE = 1.00f
    private const val MIN_VALID_PAR = 0.25f
    private const val MAX_VALID_PAR = 4.00f

    fun normalizeRotation(degrees: Int): Int {
        val mod = ((degrees % 360) + 360) % 360
        return when {
            mod in 45..134 -> 90
            mod in 135..224 -> 180
            mod in 225..314 -> 270
            else -> 0
        }
    }

    fun isMatrixQuarterTurnRotated(texMatrix: FloatArray?): Boolean {
        if (texMatrix == null || texMatrix.size < 16) return false
        return abs(texMatrix[1]) > 0.5f || abs(texMatrix[4]) > 0.5f
    }

    /**
     * Resolves the effective display width & height (post-rotation and post-PAR) for Center-Crop.
     * Writes `[displayW, displayH]` into [outSize] (Zero-GC safe for GL thread).
     */
    fun resolveEffectiveDisplaySize(
        codedWidth: Int,
        codedHeight: Int,
        pixelWidthHeightRatio: Float,
        unappliedRotationDegrees: Int,
        probed: VideoMetadataSnapshot?,
        surfaceTexMatrix: FloatArray?,
        outSize: FloatArray
    ) {
        var w = codedWidth.coerceAtLeast(0).toFloat()
        var h = codedHeight.coerceAtLeast(0).toFloat()

        if (w <= 0f || h <= 0f) {
            val pw = probed?.displayWidth() ?: 0
            val ph = probed?.displayHeight() ?: 0
            if (pw > 0 && ph > 0) {
                outSize[0] = pw.toFloat()
                outSize[1] = ph.toFloat()
                return
            }
            outSize[0] = 1080f
            outSize[1] = 1920f
            return
        }

        val unappliedNorm = normalizeRotation(unappliedRotationDegrees)
        if (unappliedNorm % 180 == 90) {
            val tmp = w
            w = h
            h = tmp
        } else if (probed != null && probed.isValid && probed.normalizedRotation() % 180 == 90) {
            // Some OEM decoders report raw coded W/H in onVideoSizeChanged while SurfaceTexture
            // applies the 90/270 deg container rotation in its transform matrix.
            val matchesRawCoded = (codedWidth == probed.width && codedHeight == probed.height && probed.width != probed.height)
            if (matchesRawCoded && (surfaceTexMatrix == null || isMatrixQuarterTurnRotated(surfaceTexMatrix))) {
                val tmp = w
                w = h
                h = tmp
            }
        }

        val safePar = if (pixelWidthHeightRatio in MIN_VALID_PAR..MAX_VALID_PAR) pixelWidthHeightRatio else 1.0f
        outSize[0] = (w * safePar).coerceAtLeast(1f)
        outSize[1] = h.coerceAtLeast(1f)
    }

    /**
     * Computes Center-Crop (Aspect-Fill) UV scales so circular elements never stretch into ovals
     * on any screen/video aspect combination (9:16, 16:9, 4:3, 1:1, 21:9, 9:20, etc.).
     */
    fun computeCenterCropUvScale(
        srcDisplayW: Float,
        srcDisplayH: Float,
        dstSurfaceW: Int,
        dstSurfaceH: Int,
        parallaxCropScale: Float
    ): CenterCropUv {
        val safeSrcAspect = srcDisplayW.coerceAtLeast(1f) / srcDisplayH.coerceAtLeast(1f)
        val safeDstAspect = dstSurfaceW.coerceAtLeast(1).toFloat() / dstSurfaceH.coerceAtLeast(1).toFloat()
        var coverX = 1.0f
        var coverY = 1.0f
        if (safeSrcAspect > safeDstAspect) {
            coverX = safeDstAspect / safeSrcAspect
        } else {
            coverY = safeSrcAspect / safeDstAspect
        }
        val cropFactor = parallaxCropScale.coerceIn(0.85f, 1.00f)
        return CenterCropUv(
            scaleX = (coverX * cropFactor).coerceIn(MIN_COVER_UV_SCALE, MAX_COVER_UV_SCALE),
            scaleY = (coverY * cropFactor).coerceIn(MIN_COVER_UV_SCALE, MAX_COVER_UV_SCALE)
        )
    }

    /**
     * Composes SurfaceTexture's 4x4 OES transform matrix with any unapplied clockwise rotation
     * around UV center `(0.5, 0.5)`. Strictly Zero-GC using caller-supplied buffers.
     */
    fun composeVideoUvMatrix(
        surfaceTexMatrix: FloatArray,
        unappliedRotationDegrees: Int,
        outMatrix: FloatArray,
        scratchRotMatrix: FloatArray
    ) {
        val rot = normalizeRotation(unappliedRotationDegrees)
        if (rot == 0) {
            System.arraycopy(surfaceTexMatrix, 0, outMatrix, 0, 16)
            return
        }
        android.opengl.Matrix.setIdentityM(scratchRotMatrix, 0)
        android.opengl.Matrix.translateM(scratchRotMatrix, 0, 0.5f, 0.5f, 0f)
        android.opengl.Matrix.rotateM(scratchRotMatrix, 0, rot.toFloat(), 0f, 0f, 1f)
        android.opengl.Matrix.translateM(scratchRotMatrix, 0, -0.5f, -0.5f, 0f)
        android.opengl.Matrix.multiplyMM(outMatrix, 0, surfaceTexMatrix, 0, scratchRotMatrix, 0)
    }

    /**
     * Resolves independent layer visibility for Character, Aura Pedestal FX, Stage Recess, and HUD.
     */
    fun resolveLayerFxSpec(
        themeMode: String,
        showCharacter: Boolean,
        videoHudOverlay: Boolean,
        characterId: String
    ): CharacterStageFxSpec {
        val isUserVideo = (themeMode == WallpaperPrefs.THEME_USER_VIDEO)
        val isLiveShader = (themeMode == WallpaperPrefs.THEME_LIVE_SHADER)
        val charVisible = showCharacter && !isLiveShader
        val pedestalEnabled = if (isUserVideo) charVisible else true
        val recessEnabled = if (isUserVideo) charVisible else true
        val hudEnabled = if (isUserVideo) videoHudOverlay else true
        val fastPassthrough = isUserVideo && !charVisible && !hudEnabled
        val fxProfile = when {
            charVisible -> "char_pedestal_v1:$characterId"
            !isUserVideo -> "stage_calibrated_v1"
            else -> "none"
        }
        return CharacterStageFxSpec(
            characterVisible = charVisible,
            pedestalFxEnabled = pedestalEnabled,
            stageRecessEnabled = recessEnabled,
            hudAndBarEnabled = hudEnabled,
            isVideoFastPassthrough = fastPassthrough,
            fxProfileId = fxProfile
        )
    }

    /**
     * Probes coded width, height, rotation metadata, and native FPS from a local video file.
     * Safe to run on I/O or initialization thread; 100% offline.
     */
    fun probeVideoMetadata(videoFile: File): VideoMetadataSnapshot {
        if (!videoFile.isFile || videoFile.length() <= 0L) return VideoMetadataSnapshot()
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(videoFile.absolutePath)
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = normalizeRotation(
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            )
            var fps = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull() ?: 0f
            if (fps !in 12f..120f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val frameCount = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull() ?: 0L
                if (durMs > 200L && frameCount > 5L) {
                    val est = (frameCount * 1000f) / durMs.toFloat()
                    if (est in 12f..120f) fps = est
                }
            }
            val safeFps = if (fps in 12f..120f) fps else 30f
            VideoMetadataSnapshot(
                width = w,
                height = h,
                rotationDegrees = rot,
                fps = safeFps,
                isValid = (w > 0 && h > 0)
            )
        } catch (_: Throwable) {
            VideoMetadataSnapshot()
        } finally {
            try { mmr.release() } catch (_: Throwable) { }
        }
    }

    /**
     * Extracts an upright, non-black poster frame for `poster.webp` fallback.
     * Guards against black fade-in frame 0 and OEMs that omit rotation on `getFrameAtTime()`.
     */
    fun extractSmartPosterBitmap(videoFile: File, probed: VideoMetadataSnapshot? = null): Bitmap? {
        if (!videoFile.isFile || videoFile.length() <= 0L) return null
        val meta = if (probed != null && probed.isValid) probed else probeVideoMetadata(videoFile)
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(videoFile.absolutePath)
            val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            var candidate = mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (candidate == null || isMostlyBlackFrame(candidate)) {
                val probeUs = when {
                    durMs >= 1500L -> 500_000L
                    durMs >= 400L -> (durMs * 1000L) / 3L
                    else -> 250_000L
                }
                val alt = mmr.getFrameAtTime(probeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: mmr.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (alt != null) {
                    if (candidate != null && candidate !== alt && !candidate.isRecycled) {
                        candidate.recycle()
                    }
                    candidate = alt
                }
            }
            if (candidate == null) return null
            ensurePosterOrientation(candidate, meta)
        } catch (_: Throwable) {
            null
        } finally {
            try { mmr.release() } catch (_: Throwable) { }
        }
    }

    private fun ensurePosterOrientation(bmp: Bitmap, meta: VideoMetadataSnapshot): Bitmap {
        val rot = meta.normalizedRotation()
        if (!meta.isValid || rot == 0) return bmp
        // On API 26+, MediaMetadataRetriever usually rotates the frame automatically.
        // Only apply rotation if dimensions still match raw unrotated orientation for 90/270 deg videos.
        if (rot % 180 == 90 && meta.width != meta.height) {
            val bmpLandscape = bmp.width > bmp.height
            val rawLandscape = meta.width > meta.height
            if (bmpLandscape == rawLandscape) {
                return try {
                    val rotMat = Matrix()
                    rotMat.postRotate(rot.toFloat())
                    val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, rotMat, true)
                    if (rotated !== bmp && !bmp.isRecycled) bmp.recycle()
                    rotated
                } catch (_: Throwable) {
                    bmp
                }
            }
        }
        return bmp
    }

    private fun isMostlyBlackFrame(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= 4 || h <= 4) return false
        var lumaSum = 0L
        var samples = 0
        for (gy in 1..4) {
            val py = ((h * gy) / 5).coerceIn(0, h - 1)
            for (gx in 1..4) {
                val px = ((w * gx) / 5).coerceIn(0, w - 1)
                val pxArgb = bmp.getPixel(px, py)
                val r = (pxArgb ushr 16) and 0xFF
                val g = (pxArgb ushr 8) and 0xFF
                val b = pxArgb and 0xFF
                lumaSum += (r * 30L + g * 59L + b * 11L) / 100L
                samples++
            }
        }
        return samples > 0 && (lumaSum / samples) < 12L
    }
}
// EOF_VERIFIED: VideoViewportTransform.kt
