package com.nira.livewallpaper

import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.service.wallpaper.WallpaperService
import java.util.concurrent.Executors

/**
 * Lock vs Home Dual-Scene Controller (V3.4.0 / VC 18).
 * - Supports Android 16+ (API 36+) WallpaperDescription role detection via reflection-safe API guard.
 * - Universal Fallback for Android 8-15 (API 26-35) & shared Home+Lock setups:
 *   1. Live Keyguard Transition via KeyguardManager.isKeyguardLocked + ACTION_USER_PRESENT (1-frame EGL Hot-Swap).
 *   2. 1-Tap Static Lock Companion via WallpaperManager.setBitmap(..., null, true, WallpaperManager.FLAG_LOCK)
 *      on a Background I/O thread (0% battery drain on Lock Screen).
 */
enum class LockScenePreset(
    val id: String,
    val labelTh: String,
    val shortCode: String
) {
    MATCH_HOME("match_home", "เหมือนหน้าโฮม", "MATCH"),
    LOCK_AMOLED_CALM("lock_amoled_calm", "AMOLED นิ่งสงบ + ชาร์จชัด", "AMOLED_CALM"),
    LOCK_OVERDRIVE_GLOW("lock_overdrive_glow", "ไซเบอร์โอเวอร์ไดรฟ์", "OVERDRIVE"),
    LOCK_MINIMAL_SILHOUETTE("lock_minimal_silhouette", "เงาเรียบหรู ประหยัดแบต", "SILHOUETTE");

    companion object {
        fun fromIdSafe(raw: String?): LockScenePreset {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return values().firstOrNull { p: LockScenePreset -> p.id == clean } ?: MATCH_HOME
        }
    }
}

object DualSceneController {
    const val ROLE_AUTO = "auto"
    const val ROLE_HOME = "home"
    const val ROLE_LOCK = "lock"

    private val lockBitmapExecutor = Executors.newSingleThreadExecutor { runnable: Runnable ->
        Thread(runnable, "NiraLockCompanionIO").apply { isDaemon = true }
    }

    data class DualSceneRenderParams(
        val isLockScreenActive: Boolean,
        val activePreset: LockScenePreset,
        val extraStageDim: Float,
        val auraBoost: Float,
        val forceAmoled: Boolean,
        val silhouetteFactor: Float,
        val suppressWeatherFx: Boolean,
        val modeSourceTag: String
    )

    fun isApi36DescriptionAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return try {
            Class.forName("android.app.wallpaper.WallpaperDescription")
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Reflection-safe Android 16+ (API 36+) WallpaperDescription inspection on WallpaperService.Engine.
     * Falls back cleanly to ROLE_AUTO on Android 8-15 or when system provides no explicit description.
     */
    fun detectEngineRole(engine: WallpaperService.Engine): String {
        if (Build.VERSION.SDK_INT < 36) return ROLE_AUTO
        return try {
            val getDesc = engine.javaClass.getMethod("getWallpaperDescription")
            val descObj = getDesc.invoke(engine) ?: return ROLE_AUTO
            val getId = descObj.javaClass.getMethod("getId")
            val descId = (getId.invoke(descObj) as? String)?.trim()?.lowercase().orEmpty()
            when {
                descId.contains("lock") -> ROLE_LOCK
                descId.contains("home") -> ROLE_HOME
                else -> ROLE_AUTO
            }
        } catch (_: Throwable) {
            ROLE_AUTO
        }
    }

    fun isDeviceLockedNow(context: Context): Boolean {
        return try {
            val km = context.applicationContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isKeyguardLocked == true
        } catch (_: Throwable) {
            false
        }
    }

    fun resolveRenderParams(
        context: Context,
        keyguardLocked: Boolean,
        engineRoleHint: String = ROLE_AUTO
    ): DualSceneRenderParams {
        val enabled = WallpaperPrefs.isDualSceneEnabled(context)
        val preset = LockScenePreset.fromIdSafe(WallpaperPrefs.getLockScenePresetId(context))
        val apiTag = if (isApi36DescriptionAvailable()) "API36_Desc" else "KeyguardFallback"

        val isLockActive = enabled && preset != LockScenePreset.MATCH_HOME && when (engineRoleHint) {
            ROLE_LOCK -> true
            ROLE_HOME -> false
            else -> keyguardLocked
        }

        if (!isLockActive) {
            return DualSceneRenderParams(
                isLockScreenActive = false,
                activePreset = preset,
                extraStageDim = 0.0f,
                auraBoost = 1.0f,
                forceAmoled = false,
                silhouetteFactor = 0.0f,
                suppressWeatherFx = false,
                modeSourceTag = if (enabled) "$apiTag(${preset.shortCode}:HOME)" else "OFF"
            )
        }

        return when (preset) {
            LockScenePreset.LOCK_AMOLED_CALM -> DualSceneRenderParams(
                isLockScreenActive = true,
                activePreset = preset,
                extraStageDim = 0.78f,
                auraBoost = 1.12f,
                forceAmoled = true,
                silhouetteFactor = 0.0f,
                suppressWeatherFx = false,
                modeSourceTag = "$apiTag(LOCK:AMOLED_CALM)"
            )
            LockScenePreset.LOCK_OVERDRIVE_GLOW -> DualSceneRenderParams(
                isLockScreenActive = true,
                activePreset = preset,
                extraStageDim = 0.42f,
                auraBoost = 1.38f,
                forceAmoled = false,
                silhouetteFactor = 0.0f,
                suppressWeatherFx = false,
                modeSourceTag = "$apiTag(LOCK:OVERDRIVE)"
            )
            LockScenePreset.LOCK_MINIMAL_SILHOUETTE -> DualSceneRenderParams(
                isLockScreenActive = true,
                activePreset = preset,
                extraStageDim = 0.84f,
                auraBoost = 0.85f,
                forceAmoled = true,
                silhouetteFactor = 0.88f,
                suppressWeatherFx = true,
                modeSourceTag = "$apiTag(LOCK:SILHOUETTE)"
            )
            LockScenePreset.MATCH_HOME -> DualSceneRenderParams(
                isLockScreenActive = false,
                activePreset = preset,
                extraStageDim = 0.0f,
                auraBoost = 1.0f,
                forceAmoled = false,
                silhouetteFactor = 0.0f,
                suppressWeatherFx = false,
                modeSourceTag = "$apiTag(MATCH_HOME)"
            )
        }
    }

    fun getDiagnosticsLabel(context: Context): String {
        val enabled = WallpaperPrefs.isDualSceneEnabled(context)
        if (!enabled) return "OFF"
        val apiTag = if (isApi36DescriptionAvailable()) "API36_Desc" else "KeyguardFallback"
        val preset = LockScenePreset.fromIdSafe(WallpaperPrefs.getLockScenePresetId(context))
        return "$apiTag(${preset.shortCode})"
    }

    /**
     * 1-Tap Static Lock Companion (Background Thread, Zero UI stall, 0% Lock Screen battery drain).
     * Composites a clean Lock Screen companion bitmap according to the selected LockScenePreset
     * and applies strictly to WallpaperManager.FLAG_LOCK without disturbing the Live Home Wallpaper!
     */
    fun applyStaticLockCompanionAsync(
        context: Context,
        onComplete: (Boolean, String) -> Unit
    ) {
        val appCtx = context.applicationContext
        lockBitmapExecutor.execute {
            var composed: Bitmap? = null
            try {
                val preset = LockScenePreset.fromIdSafe(WallpaperPrefs.getLockScenePresetId(appCtx))
                val effectivePreset = if (preset == LockScenePreset.MATCH_HOME) {
                    LockScenePreset.LOCK_AMOLED_CALM
                } else {
                    preset
                }
                val dm = appCtx.resources.displayMetrics
                val targetW = dm.widthPixels.coerceIn(720, 1080)
                val targetH = dm.heightPixels.coerceIn(1280, 2400)
                composed = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(composed)
                canvas.drawColor(Color.BLACK)

                // Draw dimmed stage background
                val stagePath = WallpaperPrefs.getSelectedStageAsset(appCtx)
                val stageBmp = CharacterBitmapLoader.loadStageBitmap(appCtx, stagePath, maxDim = 1280)
                val stagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val stageAlpha = when (effectivePreset) {
                    LockScenePreset.LOCK_AMOLED_CALM -> 68
                    LockScenePreset.LOCK_OVERDRIVE_GLOW -> 148
                    LockScenePreset.LOCK_MINIMAL_SILHOUETTE -> 36
                    LockScenePreset.MATCH_HOME -> 180
                }
                stagePaint.alpha = stageAlpha
                drawCenterCropBitmap(canvas, stageBmp, targetW, targetH, stagePaint)
                CharacterBitmapLoader.recycleIfUncached(stageBmp)

                // Draw pedestal aura glow
                val (accentArgb, _) = SmartDockStateManager.resolveEffectiveColors(appCtx, 80, false)
                val glowCx = targetW * 0.5f
                val glowCy = targetH * 0.79f
                val glowRadius = targetW * 0.48f
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        glowCx, glowCy, glowRadius,
                        intArrayOf(
                            Color.argb(if (effectivePreset == LockScenePreset.LOCK_OVERDRIVE_GLOW) 180 else 115,
                                Color.red(accentArgb), Color.green(accentArgb), Color.blue(accentArgb)),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0.0f, 1.0f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawCircle(glowCx, glowCy, glowRadius, glowPaint)

                // Draw character body respecting preset
                val charManifest = CharacterRegistry.getCharacter(appCtx, WallpaperPrefs.getSelectedCharacterId(appCtx))
                val bodyRes = CharacterBitmapLoader.loadCharacterBody(appCtx, charManifest, maxDim = 1280)
                val charH = (targetH * 0.66f).toInt().coerceAtLeast(1)
                val charAspect = bodyRes.bitmap.width.toFloat() / bodyRes.bitmap.height.toFloat().coerceAtLeast(1f)
                val charW = (charH * charAspect).toInt().coerceAtLeast(1)
                val left = (targetW - charW) / 2
                val top = (targetH * 0.795f - charH * 0.94f).toInt()
                val charPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    if (effectivePreset == LockScenePreset.LOCK_MINIMAL_SILHOUETTE) {
                        alpha = 110
                    }
                }
                val (premulCharBmp, shouldRecycleCharTemp) = ensurePremultipliedForCanvas(bodyRes.bitmap)
                try {
                    canvas.drawBitmap(premulCharBmp, null, Rect(left, top, left + charW, top + charH), charPaint)
                } finally {
                    if (shouldRecycleCharTemp && !premulCharBmp.isRecycled) {
                        premulCharBmp.recycle()
                    }
                }
                CharacterBitmapLoader.recycleIfUncached(bodyRes.bitmap)

                val wm = WallpaperManager.getInstance(appCtx)
                wm.setBitmap(composed, null, true, WallpaperManager.FLAG_LOCK)
                BlackboxRecorder.recordEvent(
                    context = appCtx,
                    tag = "DualScene",
                    event = "STATIC_LOCK_COMPANION_APPLIED",
                    detail = "preset=${effectivePreset.shortCode}"
                )
                onComplete(true, "ตั้งภาพนิ่งหน้าจอล็อก (${effectivePreset.labelTh}) สำเร็จแล้ว (ประหยัดไฟ 0% ตอนล็อกจอ)")
            } catch (t: Throwable) {
                BlackboxRecorder.recordEvent(appCtx, "DualScene", "STATIC_LOCK_ERR", throwable = t)
                onComplete(false, "ตั้งภาพหน้าจอล็อกไม่สำเร็จ: ${t.javaClass.simpleName}")
            } finally {
                try {
                    val bmpToRecycle = composed
                    if (bmpToRecycle != null && !bmpToRecycle.isRecycled) bmpToRecycle.recycle()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun ensurePremultipliedForCanvas(src: Bitmap): Pair<Bitmap, Boolean> {
        if (src.isPremultiplied || !src.hasAlpha()) {
            return Pair(src, false)
        }
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) {
            return Pair(src, false)
        }
        val premul = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        premul.setPixels(pixels, 0, w, 0, 0, w, h)
        return Pair(premul, true)
    }

    private fun drawCenterCropBitmap(canvas: Canvas, bmp: Bitmap, dstW: Int, dstH: Int, paint: Paint) {
        val (premulBmp, shouldRecycleTemp) = ensurePremultipliedForCanvas(bmp)
        try {
            val srcW = premulBmp.width.toFloat().coerceAtLeast(1f)
            val srcH = premulBmp.height.toFloat().coerceAtLeast(1f)
            val scale = maxOf(dstW / srcW, dstH / srcH)
            val scaledW = srcW * scale
            val scaledH = srcH * scale
            val dx = (dstW - scaledW) * 0.5f
            val dy = (dstH - scaledH) * 0.5f
            canvas.drawBitmap(premulBmp, null, RectF(dx, dy, dx + scaledW, dy + scaledH), paint)
        } finally {
            if (shouldRecycleTemp && !premulBmp.isRecycled) {
                premulBmp.recycle()
            }
        }
    }
}
// EOF_VERIFIED: DualSceneController.kt
