package com.nira.livewallpaper

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Direct Fast Path Hardware Video Wallpaper Renderer (V3.3.1 / VC 15 Hardened).
 *
 * - 100% OpenGL-Free: decodes via Hardware MediaCodec (Media3 ExoPlayer Core) directly into SurfaceHolder.surface.
 * - Singleton MediaCodec Lease (MediaCodecLeaseGuard): guarantees at most 1 ExoPlayer instance across the entire app
 *   and ALWAYS executes stop() -> clearVideoSurface() -> release() in a finally block on Main Looper.
 * - Feeds 2-Layer Circuit Breaker & Local BlackboxRecorder on codec error so 3-Tier Auto-Fallback activates cleanly.
 */
class DirectVideoWallpaperRenderer(
    private val context: Context,
    private val ownerTag: String = "DirectVideo"
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var exoPlayer: ExoPlayer? = null
    private var boundHolder: SurfaceHolder? = null
    private var isVisible = false
    private var detectedClipFps: Float = 30f
    private var hwMaxHz: Int = 60
    private var thermalThrottled: Boolean = false
    private var lowBatteryUnplugged: Boolean = false

    @Volatile
    var isActive: Boolean = false
        private set

    @Volatile
    var lastStatusLabel: String = "DirectVideo Idle"
        private set

    fun setDisplayMaxRefreshRate(hz: Float) {
        hwMaxHz = hz.toInt().coerceIn(30, 120)
    }

    fun updatePowerGuardState(thermalThrottledNow: Boolean, lowBatteryNow: Boolean) {
        thermalThrottled = thermalThrottledNow
        lowBatteryUnplugged = lowBatteryNow
        mainHandler.post { applySurfaceFrameRateInternal() }
    }

    fun start(
        holder: SurfaceHolder,
        videoFile: File,
        onFallbackRequired: (String) -> Unit
    ) {
        if (!videoFile.exists() || !videoFile.isFile || videoFile.length() <= 0L) {
            onFallbackRequired("Missing local video file")
            return
        }
        start(holder, Uri.fromFile(videoFile), onFallbackRequired)
    }

    fun start(
        holder: SurfaceHolder,
        videoUri: Uri,
        onFallbackRequired: (String) -> Unit
    ) {
        stopSynchronously()
        if (MediaCodecLeaseGuard.isCircuitTripped()) {
            onFallbackRequired("CircuitBreakerTripped")
            return
        }
        runOnMainSync {
            try {
                val surface = holder.surface
                if (surface == null || !surface.isValid) {
                    onFallbackRequired("Invalid SurfaceHolder surface")
                    return@runOnMainSync
                }
                val player = MediaCodecLeaseGuard.acquirePlayerOnMain(ownerTag) {
                    val loadControl = DefaultLoadControl.Builder()
                        .setBufferDurationsMs(1500, 3500, 500, 1000)
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .build()
                    ExoPlayer.Builder(context.applicationContext)
                        .setLoadControl(loadControl)
                        .build()
                }
                if (player == null) {
                    onFallbackRequired("MediaCodecLeaseUnavailable")
                    return@runOnMainSync
                }

                player.repeatMode = Player.REPEAT_MODE_ONE
                player.volume = 0f
                player.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING

                player.addListener(object : Player.Listener {
                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        val fmtFps = player.videoFormat?.frameRate ?: -1f
                        if (fmtFps in 12f..120f) {
                            detectedClipFps = fmtFps
                        }
                        applySurfaceFrameRateInternal()
                        lastStatusLabel = "DirectFastPath (${videoSize.width}x${videoSize.height} @ ${detectedClipFps.toInt()}fps)"
                    }

                    override fun onRenderedFirstFrame() {
                        if (isActive) {
                            SafeModeStateGuard.promotePendingToLkg(context)
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val reason = "VideoDecoderError(${error.errorCodeName})"
                        lastStatusLabel = "Fallback: $reason"
                        MediaCodecLeaseGuard.recordEngineFailure(context, ownerTag, reason)
                        releasePlayerInternal()
                        onFallbackRequired(reason)
                    }
                })

                boundHolder = holder
                exoPlayer = player
                player.setVideoSurface(surface)
                player.setMediaItem(MediaItem.fromUri(videoUri))
                player.prepare()
                player.playWhenReady = isVisible
                isActive = true
                lastStatusLabel = "DirectFastPath (HW Decode • 0% GL)"
                applySurfaceFrameRateInternal()
            } catch (t: Throwable) {
                val reason = t.javaClass.simpleName
                lastStatusLabel = "Fallback: $reason"
                MediaCodecLeaseGuard.recordEngineFailure(context, ownerTag, reason)
                releasePlayerInternal()
                onFallbackRequired(reason)
            }
        }
    }

    fun setVisible(visible: Boolean) {
        isVisible = visible
        mainHandler.post {
            val player = exoPlayer ?: return@post
            try {
                if (visible) {
                    val surf = boundHolder?.surface
                    if (surf != null && surf.isValid) {
                        player.setVideoSurface(surf)
                    }
                    if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                        player.prepare()
                    }
                    player.playWhenReady = true
                    player.play()
                    applySurfaceFrameRateInternal()
                } else {
                    player.playWhenReady = false
                    player.pause()
                }
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Lightweight Playback Heartbeat called on NiraWallpaperService.onVisibilityChanged(true)
     * and when Preview releases its MediaCodec lease: ensures holder.surface is bound and playing.
     */
    fun ensurePlaybackHeartbeat(
        holder: SurfaceHolder?,
        videoFile: File?,
        onFallbackRequired: (String) -> Unit
    ) {
        if (holder == null || videoFile == null || !videoFile.isFile || videoFile.length() <= 0L) return
        mainHandler.post {
            val surf = holder.surface
            if (surf == null || !surf.isValid) return@post
            val player = exoPlayer
            val ownsLease = (MediaCodecLeaseGuard.getActiveOwner() == ownerTag)
            if (player == null || !isActive || !ownsLease) {
                isVisible = true
                start(holder, videoFile, onFallbackRequired)
                return@post
            }
            try {
                boundHolder = holder
                player.setVideoSurface(surf)
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    player.prepare()
                }
                player.playWhenReady = true
                player.play()
                applySurfaceFrameRateInternal()
            } catch (_: Throwable) {
                start(holder, videoFile, onFallbackRequired)
            }
        }
    }

    fun stopSynchronously() {
        runOnMainSync {
            releasePlayerInternal()
        }
    }

    private fun releasePlayerInternal() {
        isActive = false
        val player = exoPlayer
        exoPlayer = null
        val holder = boundHolder
        boundHolder = null
        try {
            if (player != null) {
                val surf = holder?.surface
                try { player.playWhenReady = false } catch (_: Throwable) { }
                try { player.stop() } catch (_: Throwable) { }
                try {
                    if (surf != null) player.clearVideoSurface(surf) else player.clearVideoSurface()
                } catch (_: Throwable) {
                }
            }
        } finally {
            MediaCodecLeaseGuard.releasePlayer(ownerTag, "DIRECT_VIDEO_STOP")
        }
    }

    private fun applySurfaceFrameRateInternal() {
        val surface = boundHolder?.surface ?: return
        val fpsProfile = WallpaperPrefs.getLocalFpsProfile(context)
        val rate = LtpoFrameRateController.resolveVideoSurfaceFrameRate(
            fpsProfile = fpsProfile,
            clipFps = detectedClipFps,
            hwMaxHz = hwMaxHz,
            thermalThrottled = thermalThrottled,
            lowBatteryUnplugged = lowBatteryUnplugged
        )
        LtpoFrameRateController.applySurfaceFrameRate(surface, rate)
    }

    private fun runOnMainSync(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(1500, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
    }
}
// EOF_VERIFIED: DirectVideoWallpaperRenderer.kt
