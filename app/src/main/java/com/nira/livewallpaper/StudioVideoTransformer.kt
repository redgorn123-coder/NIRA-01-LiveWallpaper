package com.nira.livewallpaper

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Queue 4B Local-Only Video Studio Engine powered strictly by AndroidX Media3 Transformer (V3.5.9 / VC 30).
 *
 * - Strictly ZERO FFmpeg, ZERO extra native `.so`, 100% 16 KB page-size safe.
 * - Runs strictly inside MainActivity / Studio UI (NEVER imported or invoked by NiraWallpaperService).
 * - Enforces all deterministic invariants:
 *   * Trim window clamped to `5–15 seconds` (or full clip if source `< 5s`).
 *   * 9:16 portrait center-crop & auto-downscale `<= 1080p` (`<= 720p` under constrained RAM) @ `<= 30fps`.
 *   * Audio unconditionally stripped (`setRemoveAudio(true)`).
 *   * Playback speed clamped to `0.5x–1.25x`.
 *   * Loop mode (`STANDARD` | `CROSSFADE` | `PING_PONG`) cleanly persisted for runtime single-codec playback.
 *   * Singleton MediaCodec coordination: releases preview/service ExoPlayer leases before transform starts,
 *     enforces deterministic timeout/cancellation + `StudioCanaryGuard` (`NIRA-STUDIO-CODEC` / `NIRA-STUDIO-OOM`)
 *     and staging directory cleanup on any hardware encoder failure.
 */
object StudioVideoTransformer {

    const val MIN_TRIM_MS = StudioLayerMixerSpec.MIN_TRIM_DURATION_MS // 5_000L
    const val MAX_TRIM_MS = StudioLayerMixerSpec.MAX_TRIM_DURATION_MS // 15_000L
    const val MIN_SPEED = StudioLayerMixerSpec.MIN_PLAYBACK_SPEED     // 0.50f
    const val MAX_SPEED = StudioLayerMixerSpec.MAX_PLAYBACK_SPEED     // 1.25f
    const val MAX_EXPORT_WIDTH = StudioLayerMixerSpec.MAX_VIDEO_WIDTH // 1080
    const val MAX_EXPORT_HEIGHT = StudioLayerMixerSpec.MAX_VIDEO_HEIGHT // 1920
    const val CONSTRAINED_EXPORT_WIDTH = 720
    const val CONSTRAINED_EXPORT_HEIGHT = 1280
    const val MAX_EXPORT_FPS = StudioLayerMixerSpec.MAX_VIDEO_FPS     // 30
    const val EXPORT_TIMEOUT_MS = 45_000L

    data class SourceVideoProbe(
        val width: Int = 1080,
        val height: Int = 1920,
        val rotationDegrees: Int = 0,
        val durationMs: Long = 10_000L,
        val fps: Float = 30f,
        val isValid: Boolean = false
    ) {
        val displayWidth: Int
            get() = if (VideoViewportTransform.normalizeRotation(rotationDegrees) % 180 == 90) height else width

        val displayHeight: Int
            get() = if (VideoViewportTransform.normalizeRotation(rotationDegrees) % 180 == 90) width else height
    }

    data class ExportDimensions(
        val width: Int,
        val height: Int
    ) {
        val aspectRatio: Float get() = width.toFloat() / height.coerceAtLeast(1).toFloat()
    }

    data class TransformSpec(
        val trimStartMs: Long,
        val trimEndMs: Long,
        val playbackSpeed: Float,
        val loopMode: String,
        val crossfadeMs: Int,
        val targetWidth: Int,
        val targetHeight: Int,
        val targetFps: Int,
        val removeAudio: Boolean = true
    ) {
        val trimmedDurationMs: Long
            get() = (trimEndMs - trimStartMs).coerceAtLeast(0L)

        fun toVideoLayerConfig(): StudioLayerMixerSpec.VideoLayerConfig {
            return StudioLayerMixerSpec.VideoLayerConfig(
                trimStartMs = trimStartMs,
                trimEndMs = trimEndMs,
                playbackSpeed = playbackSpeed,
                loopMode = loopMode,
                crossfadeMs = crossfadeMs,
                audioRemoved = true,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                targetFps = targetFps
            ).sanitized()
        }
    }

    data class VideoExportResult(
        val success: Boolean,
        val record: CustomStudioThemeStore.CustomStudioPackRecord?,
        val statusCode: String,
        val messageEn: String,
        val messageTh: String
    ) {
        fun localizedMessage(preferThai: Boolean): String = if (preferThai) messageTh else messageEn
    }

    class ExportHandle(
        private val cancelAction: () -> Unit
    ) {
        fun cancel() {
            cancelAction()
        }
    }

    /**
     * Pure-JVM deterministic trim window clamping (`5–15s` when source >= 5s; safe clamp for shorter clips).
     */
    fun clampTrimWindowMs(
        requestedStartMs: Long,
        requestedEndMs: Long,
        sourceDurationMs: Long
    ): Pair<Long, Long> {
        val safeSource = sourceDurationMs.coerceAtLeast(1_000L)
        if (safeSource <= MIN_TRIM_MS) {
            return Pair(0L, safeSource)
        }
        val maxStart = (safeSource - MIN_TRIM_MS).coerceAtLeast(0L)
        val safeStart = requestedStartMs.coerceIn(0L, maxStart)
        val rawEnd = if (requestedEndMs > safeStart) requestedEndMs else (safeStart + MIN_TRIM_MS)
        val clampedDuration = (rawEnd - safeStart).coerceIn(MIN_TRIM_MS, MAX_TRIM_MS)
        val safeEnd = (safeStart + clampedDuration).coerceAtMost(safeSource)
        val finalStart = if ((safeEnd - safeStart) < MIN_TRIM_MS) {
            (safeEnd - MIN_TRIM_MS).coerceAtLeast(0L)
        } else {
            safeStart
        }
        return Pair(finalStart, safeEnd)
    }

    /**
     * Pure-JVM 9:16 portrait export dimension resolver capped strictly `<= 1080x1920` (even/8px aligned for H.264 HW encoders).
     */
    fun computeExportDimensions(
        srcWidth: Int,
        srcHeight: Int,
        constrainedRam: Boolean = false
    ): ExportDimensions {
        val capW = if (constrainedRam) CONSTRAINED_EXPORT_WIDTH else MAX_EXPORT_WIDTH
        val capH = if (constrainedRam) CONSTRAINED_EXPORT_HEIGHT else MAX_EXPORT_HEIGHT
        val minSrc = minOf(srcWidth.coerceAtLeast(360), srcHeight.coerceAtLeast(360))
        if (constrainedRam || minSrc <= CONSTRAINED_EXPORT_WIDTH) {
            return ExportDimensions(CONSTRAINED_EXPORT_WIDTH, CONSTRAINED_EXPORT_HEIGHT)
        }
        return ExportDimensions(capW, capH)
    }

    /**
     * Pure-JVM clamped TransformSpec builder enforcing all Queue 4B Video Studio invariants.
     */
    fun buildClampedSpec(
        sourceDurationMs: Long,
        requestedStartMs: Long,
        requestedEndMs: Long,
        requestedSpeed: Float,
        requestedLoopMode: String,
        requestedCrossfadeMs: Int = StudioLayerMixerSpec.DEFAULT_CROSSFADE_MS,
        srcWidth: Int = MAX_EXPORT_WIDTH,
        srcHeight: Int = MAX_EXPORT_HEIGHT,
        requestedFps: Int = MAX_EXPORT_FPS,
        constrainedRam: Boolean = false
    ): TransformSpec {
        val (startMs, endMs) = clampTrimWindowMs(requestedStartMs, requestedEndMs, sourceDurationMs)
        val dims = computeExportDimensions(srcWidth, srcHeight, constrainedRam)
        return TransformSpec(
            trimStartMs = startMs,
            trimEndMs = endMs,
            playbackSpeed = StudioLayerMixerSpec.clampPlaybackSpeed(requestedSpeed),
            loopMode = StudioLayerMixerSpec.normalizeLoopMode(requestedLoopMode),
            crossfadeMs = requestedCrossfadeMs.coerceIn(
                StudioLayerMixerSpec.MIN_CROSSFADE_MS,
                StudioLayerMixerSpec.MAX_CROSSFADE_MS
            ),
            targetWidth = dims.width,
            targetHeight = dims.height,
            targetFps = requestedFps.coerceIn(15, MAX_EXPORT_FPS),
            removeAudio = true
        )
    }

    /**
     * Probes local SAF content:// URI metadata offline with zero storage permissions.
     */
    fun probeSourceVideoUri(context: Context, uri: Uri): SourceVideoProbe {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context.applicationContext, uri)
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = VideoViewportTransform.normalizeRotation(
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            )
            val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val fps = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull() ?: 30f
            SourceVideoProbe(
                width = w.coerceAtLeast(1),
                height = h.coerceAtLeast(1),
                rotationDegrees = rot,
                durationMs = durMs.coerceAtLeast(1_000L),
                fps = if (fps in 12f..120f) fps else 30f,
                isValid = (w > 0 && h > 0 && durMs > 0L)
            )
        } catch (_: Throwable) {
            SourceVideoProbe(isValid = false)
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }

    /**
     * Executes Media3 Transformer on Main Looper with Singleton MediaCodec lease release,
     * pre-flight Canary Guard, deterministic timeout, poster + blurred_home generation, and atomic Tier B save.
     */
    @UnstableApi
    fun exportCustomVideoPackAsync(
        context: Context,
        sourceUri: Uri,
        displayName: String,
        spec: TransformSpec,
        mixerBase: StudioLayerMixerSpec.MixerState,
        iconShape: String = "SQUIRCLE",
        onProgressText: (String) -> Unit,
        onComplete: (VideoExportResult) -> Unit
    ): ExportHandle {
        val appCtx = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        var activeTransformer: Transformer? = null
        var timeoutRunnable: Runnable? = null

        val preFlight = StudioCanaryGuard.evaluatePreFlight(appCtx, StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM)
        if (!preFlight.canProceed) {
            StudioCanaryGuard.cleanupStagingDir(appCtx)
            mainHandler.post {
                onComplete(
                    VideoExportResult(
                        success = false,
                        record = null,
                        statusCode = preFlight.reasonCode,
                        messageEn = "Device RAM/Thermal guard paused Video Studio (${preFlight.reasonCode}). Close background apps and retry.",
                        messageTh = "ระบบป้องกัน RAM/ความร้อนหยุดการแปลงวิดีโอชั่วคราว (${preFlight.reasonCode}) กรุณาปิดแอปอื่นแล้วลองใหม่"
                    )
                )
            }
            return ExportHandle {}
        }

        // Singleton MediaCodec Coordination: release ALL preview/active player leases BEFORE Transformer starts!
        val prevHolder = MediaCodecLeaseGuard.getActiveOwner()
        MediaCodecLeaseGuard.releasePreviewLeases("STUDIO_VIDEO_TRANSFORM")
        MediaCodecLeaseGuard.releasePlayer(null, "STUDIO_VIDEO_TRANSFORM")
        BlackboxV2Store.recordInfo(
            appCtx,
            "StudioVideo",
            "VIDEO_TRANSFORM_START",
            "prevLease=$prevHolder trim=${spec.trimStartMs}-${spec.trimEndMs}ms spd=${spec.playbackSpeed} loop=${spec.loopMode} ${spec.targetWidth}x${spec.targetHeight}@${spec.targetFps}"
        )

        val nowMs = System.currentTimeMillis()
        val customId = CustomStudioThemeStore.generateNewCustomId(nowMs)
        val stagingRoot = File(appCtx.filesDir, StudioCanaryGuard.STAGING_ROOT_NAME)
        val stagePackDir = File(stagingRoot, "${customId}_video_tx")
        val stagedVideoFile = File(stagePackDir, CustomStudioThemeStore.FILE_VIDEO_BG)

        fun finishOnce(result: VideoExportResult) {
            if (!finished.compareAndSet(false, true)) return
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            timeoutRunnable = null
            activeTransformer = null
            mainHandler.post { onComplete(result) }
        }

        val effectiveSpec = if (preFlight.verdict == StudioCanaryGuard.StudioPreflightVerdict.DOWNSCALE_SAFE) {
            spec.copy(
                targetWidth = CONSTRAINED_EXPORT_WIDTH,
                targetHeight = CONSTRAINED_EXPORT_HEIGHT,
                removeAudio = true
            )
        } else {
            spec.copy(removeAudio = true)
        }

        mainHandler.post {
            if (finished.get()) return@post
            try {
                if (stagePackDir.exists()) stagePackDir.deleteRecursively()
                if (!stagePackDir.mkdirs()) {
                    finishOnce(
                        VideoExportResult(
                            success = false,
                            record = null,
                            statusCode = "STAGE_MKDIR_FAILED",
                            messageEn = "Could not prepare video staging directory.",
                            messageTh = "ไม่สามารถเตรียมโฟลเดอร์ชั่วคราวสำหรับวิดีโอได้"
                        )
                    )
                    return@post
                }

                onProgressText("Media3 Transformer: ${effectiveSpec.targetWidth}x${effectiveSpec.targetHeight} @ ${effectiveSpec.targetFps}fps (Mute 9:16)…")

                val clippedItem = MediaItem.Builder()
                    .setUri(sourceUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(effectiveSpec.trimStartMs)
                            .setEndPositionMs(effectiveSpec.trimEndMs)
                            .build()
                    )
                    .build()

                val videoEffects = ArrayList<Effect>(3)
                videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(effectiveSpec.targetFps.toFloat()))
                videoEffects.add(
                    Presentation.createForWidthAndHeight(
                        effectiveSpec.targetWidth,
                        effectiveSpec.targetHeight,
                        Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                    )
                )
                if (abs(effectiveSpec.playbackSpeed - 1.0f) > 0.01f) {
                    videoEffects.add(SpeedChangeEffect(effectiveSpec.playbackSpeed))
                }

                val editedItem = EditedMediaItem.Builder(clippedItem)
                    .setRemoveAudio(true)
                    .setEffects(Effects(emptyList(), videoEffects))
                    .build()

                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (finished.get()) return
                        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                        onProgressText("Baking poster.webp + 16px Home Blur + 4-in-1 Palette…")
                        val bgThread = Thread(
                            {
                                val finalRes = finalizeExportedVideoPack(
                                    appCtx = appCtx,
                                    customId = customId,
                                    displayName = displayName,
                                    nowMs = nowMs,
                                    stagedVideoFile = stagedVideoFile,
                                    spec = effectiveSpec,
                                    mixerBase = mixerBase,
                                    iconShape = iconShape
                                )
                                finishOnce(finalRes)
                            },
                            "NiraVideoStudioFinalize"
                        )
                        bgThread.isDaemon = true
                        bgThread.start()
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        StudioCanaryGuard.handleStudioCodecFailure(
                            context = appCtx,
                            stage = StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM,
                            throwable = exportException,
                            codecHolder = MediaCodecLeaseGuard.getActiveOwner()
                        )
                        finishOnce(
                            VideoExportResult(
                                success = false,
                                record = null,
                                statusCode = EmergencyMedicV2.IncidentCode.STUDIO_CODEC.code,
                                messageEn = "Hardware video encoder could not process this clip (${exportException.errorCodeName}). Temporary files cleaned safely.",
                                messageTh = "ตัวเข้ารหัสวิดีโอของเครื่องไม่รองรับคลิปนี้ (${exportException.errorCodeName}) ล้างไฟล์ชั่วคราวอย่างปลอดภัยแล้ว"
                            )
                        )
                    }
                }

                val transformer = Transformer.Builder(appCtx)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .addListener(listener)
                    .build()
                activeTransformer = transformer

                val watchdog = Runnable {
                    if (finished.get()) return@Runnable
                    try { activeTransformer?.cancel() } catch (_: Throwable) {}
                    StudioCanaryGuard.handleStudioCodecFailure(
                        context = appCtx,
                        stage = StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM,
                        throwable = IllegalStateException("VIDEO_TRANSFORM_TIMEOUT_${EXPORT_TIMEOUT_MS}MS"),
                        codecHolder = "TransformerTimeout"
                    )
                    finishOnce(
                        VideoExportResult(
                            success = false,
                            record = null,
                            statusCode = "STUDIO_VIDEO_TIMEOUT",
                            messageEn = "Video processing timed out safely after 45s. Try a shorter trim (5–10s).",
                            messageTh = "การแปลงวิดีโอเกินเวลา 45 วินาทีและหยุดอย่างปลอดภัยแล้ว กรุณาลองตัดให้สั้นลง (5–10 วินาที)"
                        )
                    )
                }
                timeoutRunnable = watchdog
                mainHandler.postDelayed(watchdog, EXPORT_TIMEOUT_MS)

                transformer.start(editedItem, stagedVideoFile.absolutePath)
            } catch (t: Throwable) {
                val isOom = (t is OutOfMemoryError) || (t.cause is OutOfMemoryError)
                if (isOom) {
                    StudioCanaryGuard.handleStudioFailure(appCtx, StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM, t)
                } else {
                    StudioCanaryGuard.handleStudioCodecFailure(
                        context = appCtx,
                        stage = StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM,
                        throwable = t,
                        codecHolder = MediaCodecLeaseGuard.getActiveOwner()
                    )
                }
                finishOnce(
                    VideoExportResult(
                        success = false,
                        record = null,
                        statusCode = if (isOom) {
                            EmergencyMedicV2.IncidentCode.STUDIO_OOM.code
                        } else {
                            EmergencyMedicV2.IncidentCode.STUDIO_CODEC.code
                        },
                        messageEn = "Video Studio aborted safely (${t.javaClass.simpleName}). Temporary files cleaned.",
                        messageTh = "หยุดการสร้างวิดีโออย่างปลอดภัย (${t.javaClass.simpleName}) และล้างไฟล์ชั่วคราวแล้ว"
                    )
                )
            }
        }

        return ExportHandle {
            mainHandler.post {
                if (finished.compareAndSet(false, true)) {
                    timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    timeoutRunnable = null
                    try { activeTransformer?.cancel() } catch (_: Throwable) {}
                    activeTransformer = null
                    StudioCanaryGuard.cleanupStagingDir(appCtx)
                    onComplete(
                        VideoExportResult(
                            success = false,
                            record = null,
                            statusCode = "USER_CANCELED",
                            messageEn = "Video Studio export canceled. Temporary files cleaned.",
                            messageTh = "ยกเลิกการแปลงวิดีโอและล้างไฟล์ชั่วคราวแล้ว"
                        )
                    )
                }
            }
        }
    }

    private fun finalizeExportedVideoPack(
        appCtx: Context,
        customId: String,
        displayName: String,
        nowMs: Long,
        stagedVideoFile: File,
        spec: TransformSpec,
        mixerBase: StudioLayerMixerSpec.MixerState,
        iconShape: String
    ): VideoExportResult {
        var rawPoster: Bitmap? = null
        var croppedPoster: Bitmap? = null
        var blurredHome: Bitmap? = null
        var thumbBmp: Bitmap? = null
        return try {
            if (!stagedVideoFile.isFile || stagedVideoFile.length() <= 0L) {
                StudioCanaryGuard.cleanupStagingDir(appCtx)
                return VideoExportResult(
                    success = false,
                    record = null,
                    statusCode = "EMPTY_VIDEO_OUTPUT",
                    messageEn = "Encoded video output was empty.",
                    messageTh = "ไฟล์วิดีโอที่แปลงได้ว่างเปล่า"
                )
            }
            val meta = VideoViewportTransform.probeVideoMetadata(stagedVideoFile)
            rawPoster = VideoViewportTransform.extractSmartPosterBitmap(stagedVideoFile, meta)
            if (rawPoster == null) {
                rawPoster = StudioProceduralGlslGenerator.renderProceduralPreviewBitmap(
                    StudioProceduralGlslGenerator.computeSeedParams(
                        StudioProceduralGlslGenerator.PRESET_OBSIDIAN_PULSE,
                        StudioProceduralGlslGenerator.DEFAULT_SEED
                    ),
                    width = 540,
                    height = 960
                )
            }
            val cropRect = StudioPhotoPipeline.computeCropRect9x16(rawPoster.width, rawPoster.height)
            croppedPoster = StudioPhotoPipeline.cropAndScaleTo9x16(
                src = rawPoster,
                cropRect = cropRect,
                targetW = StudioPhotoPipeline.HOME_BLUR_WIDTH_PX * 2,
                targetH = StudioPhotoPipeline.HOME_BLUR_HEIGHT_PX * 2
            )
            blurredHome = StudioPhotoPipeline.buildPreBlurredHomeBitmap(
                lockBg = croppedPoster,
                blurRadius = StudioPhotoPipeline.DEFAULT_HOME_BLUR_RADIUS
            )
            thumbBmp = StudioPhotoPipeline.buildThumbnailBitmap(croppedPoster)

            val palette = StudioPaletteExtractor.extractFromBitmap(croppedPoster)
            val posterBytes = StudioPhotoPipeline.encodeWebpOrPngThumbBytes(croppedPoster)
            val lockBgBytes = StudioPhotoPipeline.encodePngBytes(croppedPoster)
            val homeBlurBytes = StudioPhotoPipeline.encodePngBytes(blurredHome)
            val thumbBytes = StudioPhotoPipeline.encodeWebpOrPngThumbBytes(thumbBmp)

            val finalMixer = mixerBase.copy(
                backgroundType = StudioLayerMixerSpec.BG_VIDEO_LOOP,
                videoConfig = spec.toVideoLayerConfig()
            ).sanitized()
            val manifest = CustomStudioThemeStore.buildCustomManifest(
                customId = customId,
                displayName = displayName,
                palette = palette,
                hasCutout = false,
                iconShape = iconShape,
                mixerState = finalMixer
            )

            val vaultRoot = PatchAssetResolver.getVaultRootDir(appCtx)
            val stagingRoot = File(appCtx.filesDir, StudioCanaryGuard.STAGING_ROOT_NAME)
            val saveRes = CustomStudioThemeStore.saveMixedPackAtomic(
                vaultRoot = vaultRoot,
                stagingRoot = stagingRoot,
                manifest = manifest,
                mixerState = finalMixer,
                hasCutout = false,
                createdAtMs = nowMs,
                lockBgBytes = lockBgBytes,
                homeBlurBytes = homeBlurBytes,
                cutoutFgBytes = null,
                thumbBytes = thumbBytes,
                posterWebpBytes = posterBytes,
                sourceVideoFile = stagedVideoFile
            )
            VideoExportResult(
                success = saveRes.success,
                record = saveRes.record,
                statusCode = saveRes.statusCode,
                messageEn = saveRes.messageEn,
                messageTh = saveRes.messageTh
            )
        } catch (t: Throwable) {
            val isOom = (t is OutOfMemoryError) || (t.cause is OutOfMemoryError)
            if (isOom) {
                StudioCanaryGuard.handleStudioFailure(
                    appCtx,
                    StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM,
                    t,
                    listOf(rawPoster, croppedPoster, blurredHome, thumbBmp)
                )
            } else {
                StudioCanaryGuard.handleStudioCodecFailure(
                    appCtx,
                    StudioCanaryGuard.StudioStage.VIDEO_TRANSFORM,
                    t,
                    MediaCodecLeaseGuard.getActiveOwner(),
                    listOf(rawPoster, croppedPoster, blurredHome, thumbBmp)
                )
            }
            VideoExportResult(
                success = false,
                record = null,
                statusCode = if (isOom) EmergencyMedicV2.IncidentCode.STUDIO_OOM.code else EmergencyMedicV2.IncidentCode.STUDIO_CODEC.code,
                messageEn = "Video pack finalization aborted safely (${t.javaClass.simpleName}).",
                messageTh = "หยุดการบันทึกชุดธีมวิดีโออย่างปลอดภัย (${t.javaClass.simpleName})"
            )
        } finally {
            StudioCanaryGuard.recycleBitmapsSafe(listOf(rawPoster, croppedPoster, blurredHome, thumbBmp))
            StudioCanaryGuard.cleanupStagingDir(appCtx)
        }
    }
}
// EOF_VERIFIED: StudioVideoTransformer.kt
