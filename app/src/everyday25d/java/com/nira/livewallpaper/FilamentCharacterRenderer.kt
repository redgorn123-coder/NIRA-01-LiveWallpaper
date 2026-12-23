package com.nira.livewallpaper

import android.content.Context
import android.view.Surface

/**
 * Zero-Filament Production Stub for the default Play Store flavor `everyday25d` (V3.2.0 / VC 13).
 * - Ships 0 Filament JNI `.so` libraries -> 100% Android 15/16 16 KB Memory Page Size Compliant.
 * - Full Filament 1.56.0 + gltfio engine remains preserved intact in `src/lab3d/`.
 */
class FilamentCharacterRenderer(
    @Suppress("UNUSED_PARAMETER") private val context: Context
) : I3DCharacterEngine {

    companion object {
        const val IS_AVAILABLE_IN_BUILD: Boolean = false

        fun isGlEs30Supported(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false
    }

    override val isReady: Boolean = false
    override val lastStatusLabel: String = "2.5D Production (Zero-Filament 16KB Safe)"

    override fun initialize(
        surface: Surface,
        width: Int,
        height: Int,
        manifest: CharacterManifest,
        pedestalCenterY: Float
    ): Boolean = false

    override fun resize(surface: Surface, width: Int, height: Int, pedestalCenterY: Float): Boolean = false
    override fun setTargetParallaxDeg(yawDeg: Float) {}
    override fun triggerTapReaction(xNorm: Float, yNorm: Float) {}
    override fun triggerChargeEvent(isChargeIn: Boolean) {}

    override fun renderFrame(
        frameTimeNanos: Long,
        deltaSec: Float,
        elapsedSec: Float,
        auraR: Float,
        auraG: Float,
        auraB: Float,
        chargeBlend: Float
    ): Boolean = false

    override fun destroy() {}
}
// EOF_VERIFIED: FilamentCharacterRenderer.kt
