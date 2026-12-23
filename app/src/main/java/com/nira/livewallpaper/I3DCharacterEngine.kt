package com.nira.livewallpaper

import android.view.Surface

/**
 * Flavor-agnostic 3D PBR Character Engine Contract (V3.2.0 / VC 13).
 * - everyday25d (Default Play Store Production): Zero-Filament 0-byte Stub (100% 16 KB Page Size compliant).
 * - lab3d (R&D Flavor): Full Google Filament 1.56.0 + gltfio with 16 Direct Java Setters.
 */
interface I3DCharacterEngine {
    val isReady: Boolean
    val lastStatusLabel: String

    fun initialize(
        surface: Surface,
        width: Int,
        height: Int,
        manifest: CharacterManifest,
        pedestalCenterY: Float
    ): Boolean

    fun resize(surface: Surface, width: Int, height: Int, pedestalCenterY: Float): Boolean
    fun setTargetParallaxDeg(yawDeg: Float)
    fun triggerTapReaction(xNorm: Float, yNorm: Float)
    fun triggerChargeEvent(isChargeIn: Boolean)

    fun renderFrame(
        frameTimeNanos: Long,
        deltaSec: Float,
        elapsedSec: Float,
        auraR: Float,
        auraG: Float,
        auraB: Float,
        chargeBlend: Float
    ): Boolean

    fun destroy()
}
// EOF_VERIFIED: I3DCharacterEngine.kt
