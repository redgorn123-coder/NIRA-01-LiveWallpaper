package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject
import kotlin.math.abs

/**
 * Multi-Stage Pedestal & Recess Manifest loaded from stages/<stageId>/stage.json (V3.1.2 / VC 12).
 *
 * Resolution Order (via PatchAssetResolver — Offline 100%, Zero-PII):
 *   1. filesDir/nira_vault/stages/<stageId>/stage.json
 *   2. filesDir/patches_active/stages/<stageId>/stage.json
 *   3. APK bundled assets/stages/<stageId>/stage.json
 *   4. Built-in Locked Real-Code Sandbox Baseline (defaultCyberLabCalm)
 *
 * Coordinate Space ("stage_uv" default):
 *   - All pedestal coordinates (anchorX, anchorY, radiusX, radiusY, tilt) live in Stage-Texture UV
 *     so recess, inner bevel AO shadow, back ring, and front Split-Depth Layer 3.5 are locked
 *     pixel-for-pixel to the stage background across Gyro tilt, Home swipe, and all screen aspects.
 *   - Safety Clamps: radiusX in 0.12f..0.60f (NEVER forces < 0.300f to 0.338f in stage_uv),
 *     tilt in 0.15f..0.70f, tickCount in 12..120.
 */
data class StageManifest(
    val schemaVersion: Int = 1,
    val stageId: String = DEFAULT_STAGE_ID,
    val displayName: String = "CyberLab Calm",
    val coordinateSpace: String = COORD_STAGE_UV,
    val stageAspectRef: Float = DEFAULT_STAGE_ASPECT_REF,
    val anchorX: Float = DEFAULT_ANCHOR_X,
    val anchorY: Float = DEFAULT_ANCHOR_Y,
    val radiusX: Float = DEFAULT_RADIUS_X,
    val radiusY: Float = DEFAULT_RADIUS_Y,
    val tilt: Float = DEFAULT_TILT,
    val ringOuterScale: Float = DEFAULT_RING_OUTER_SCALE,
    val tickCount: Int = DEFAULT_TICK_COUNT,
    val ringGain: Float = DEFAULT_RING_GAIN,
    val floorGlowCap: Float = DEFAULT_FLOOR_GLOW_CAP,
    val floorBounce: Float = DEFAULT_FLOOR_BOUNCE,
    val recessEnabled: Boolean = true,
    val recessInner: Float = DEFAULT_RECESS_INNER,
    val recessOuter: Float = DEFAULT_RECESS_OUTER,
    val recessDarkness: Float = DEFAULT_RECESS_DARKNESS,
    val recessDesat: Float = DEFAULT_RECESS_DESAT,
    val bevelShadowStrength: Float = DEFAULT_BEVEL_SHADOW_STRENGTH,
    val bevelShadowWidth: Float = DEFAULT_BEVEL_SHADOW_WIDTH,
    val defaultDimmer: Float = DEFAULT_DIMMER,
    val footAnchorY: Float = DEFAULT_FOOT_ANCHOR_Y
) {
    val isStageUv: Boolean
        get() = !coordinateSpace.equals(COORD_SCREEN_UV, ignoreCase = true)

    /**
     * Resolves ellipse vertical radius in Stage-Texture UV using actual texture aspect (H/W).
     * For cyberlab_calm (stageAspectRef=1.7778, radiusX=0.256, tilt=0.305):
     * returns exact locked 0.0439f (0.256 * 0.305 / 1.7778 = 0.043919).
     */
    fun resolveRadiusY(actualTexHeightOverWidth: Float): Float {
        val safeAspect = actualTexHeightOverWidth.coerceIn(0.40f, 3.50f)
        if (radiusY > 0.005f && abs(safeAspect - stageAspectRef) < 0.05f) {
            return radiusY.coerceIn(0.01f, 0.35f)
        }
        return ((radiusX * tilt) / safeAspect).coerceIn(0.01f, 0.35f)
    }

    companion object {
        const val COORD_STAGE_UV = "stage_uv"
        const val COORD_SCREEN_UV = "screen_uv"
        const val DEFAULT_STAGE_ID = "cyberlab_calm"

        // Locked Real-Code WebGL Sandbox Calibration (nira_v312_stage_pedestal_sandbox.html)
        const val DEFAULT_STAGE_ASPECT_REF = 1.7778f
        const val DEFAULT_ANCHOR_X = 0.499f
        const val DEFAULT_ANCHOR_Y = 0.795f
        const val DEFAULT_RADIUS_X = 0.256f
        const val DEFAULT_RADIUS_Y = 0.0439f
        const val DEFAULT_TILT = 0.305f
        const val DEFAULT_RING_OUTER_SCALE = 0.97f
        const val DEFAULT_TICK_COUNT = 60
        const val DEFAULT_RING_GAIN = 2.40f
        const val DEFAULT_FLOOR_GLOW_CAP = 0.33f
        const val DEFAULT_FLOOR_BOUNCE = 0.26f
        const val DEFAULT_RECESS_INNER = 0.88f
        const val DEFAULT_RECESS_OUTER = 1.07f
        const val DEFAULT_RECESS_DARKNESS = 0.92f
        const val DEFAULT_RECESS_DESAT = 0.00f
        const val DEFAULT_BEVEL_SHADOW_STRENGTH = 0.68f
        const val DEFAULT_BEVEL_SHADOW_WIDTH = 0.16f
        const val DEFAULT_DIMMER = 0.00f
        const val DEFAULT_FOOT_ANCHOR_Y = 0.94f

        fun defaultCyberLabCalm(): StageManifest = StageManifest()

        fun loadForStageAsset(context: Context, stageAssetPath: String): StageManifest {
            val stageId = WallpaperPrefs.stageAssetPathToId(stageAssetPath)
            return loadForStage(context, stageId)
        }

        fun loadForStage(context: Context, stageId: String): StageManifest {
            val safeId = stageId.trim().takeIf { PatchSecurityValidator.isValidSegmentName(it) }
                ?: DEFAULT_STAGE_ID
            val raw = PatchAssetResolver.readTextAsset(context, "stages/$safeId/stage.json")
                ?: PatchAssetResolver.readTextAsset(context, "stages/$DEFAULT_STAGE_ID/stage.json")
            return fromJsonSafe(raw, fallbackStageId = safeId)
        }

        fun fromJsonSafe(rawJson: String?, fallbackStageId: String = DEFAULT_STAGE_ID): StageManifest {
            if (rawJson.isNullOrBlank()) return defaultCyberLabCalm()
            return try {
                val root = JSONObject(rawJson)
                val pedObj = root.optJSONObject("pedestal")
                val recObj = root.optJSONObject("recess")
                val lightObj = root.optJSONObject("lighting")
                val charObj = root.optJSONObject("characterAnchor")

                val schemaVer = root.optInt("schemaVersion", 1).coerceAtLeast(1)
                val stageId = root.optString("stageId", fallbackStageId).trim().ifEmpty { fallbackStageId }
                val displayName = root.optString("displayName", "CyberLab Calm").trim().ifEmpty { "CyberLab Calm" }
                val rawSpace = root.optString("coordinateSpace", COORD_STAGE_UV).trim().lowercase()
                val coordSpace = if (rawSpace == COORD_SCREEN_UV) COORD_SCREEN_UV else COORD_STAGE_UV
                val aspectRef = root.optDouble("stageAspectRef", DEFAULT_STAGE_ASPECT_REF.toDouble())
                    .toFloat().coerceIn(0.40f, 3.50f)

                val anchorX = optDoubleNested(pedObj, root, "anchorX", DEFAULT_ANCHOR_X.toDouble())
                    .toFloat().coerceIn(0.05f, 0.95f)
                val anchorY = optDoubleNested(pedObj, root, "anchorY", DEFAULT_ANCHOR_Y.toDouble())
                    .toFloat().coerceIn(0.15f, 0.95f)

                val parsedRadiusX = when {
                    pedObj != null && pedObj.has("radiusX") && !pedObj.isNull("radiusX") ->
                        pedObj.optDouble("radiusX", DEFAULT_RADIUS_X.toDouble()).toFloat()
                    pedObj != null && pedObj.has("diameterX") && !pedObj.isNull("diameterX") ->
                        (pedObj.optDouble("diameterX", DEFAULT_RADIUS_X * 2.0) * 0.5).toFloat()
                    else -> DEFAULT_RADIUS_X
                }.coerceIn(0.12f, 0.60f)

                val tilt = optDoubleNested(pedObj, root, "tilt", DEFAULT_TILT.toDouble())
                    .toFloat().coerceIn(0.15f, 0.70f)

                val parsedRadiusY = when {
                    pedObj != null && pedObj.has("radiusY") && !pedObj.isNull("radiusY") ->
                        pedObj.optDouble("radiusY", DEFAULT_RADIUS_Y.toDouble()).toFloat()
                    pedObj != null && pedObj.has("diameterY") && !pedObj.isNull("diameterY") ->
                        (pedObj.optDouble("diameterY", DEFAULT_RADIUS_Y * 2.0) * 0.5).toFloat()
                    else -> (parsedRadiusX * tilt) / aspectRef
                }.coerceIn(0.01f, 0.35f)

                val ringOuterScale = optDoubleNested(pedObj, root, "ringOuterScale", DEFAULT_RING_OUTER_SCALE.toDouble())
                    .toFloat().coerceIn(0.60f, 1.20f)
                val tickCount = (pedObj?.optInt("tickCount", DEFAULT_TICK_COUNT)
                    ?: root.optInt("tickCount", DEFAULT_TICK_COUNT)).coerceIn(12, 120)
                val ringGain = optDoubleNested(pedObj, root, "ringGain", DEFAULT_RING_GAIN.toDouble())
                    .toFloat().coerceIn(0.50f, 4.00f)
                val floorGlowCap = optDoubleNested(pedObj, root, "floorGlowCap", DEFAULT_FLOOR_GLOW_CAP.toDouble())
                    .toFloat().coerceIn(0.05f, 0.65f)
                val floorBounce = optDoubleNested(pedObj, root, "floorBounce", DEFAULT_FLOOR_BOUNCE.toDouble())
                    .toFloat().coerceIn(0.0f, 0.60f)

                val recessEnabled = recObj?.optBoolean("enabled", true) ?: true
                val recessInner = (recObj?.optDouble("inner", DEFAULT_RECESS_INNER.toDouble())
                    ?: DEFAULT_RECESS_INNER.toDouble()).toFloat().coerceIn(0.40f, 1.05f)
                val recessOuter = (recObj?.optDouble("outer", DEFAULT_RECESS_OUTER.toDouble())
                    ?: DEFAULT_RECESS_OUTER.toDouble()).toFloat().coerceIn(recessInner + 0.02f, 1.45f)
                val recessDarkness = (recObj?.optDouble("darkness", DEFAULT_RECESS_DARKNESS.toDouble())
                    ?: DEFAULT_RECESS_DARKNESS.toDouble()).toFloat().coerceIn(0.0f, 1.0f)
                val recessDesat = (recObj?.optDouble("desat", DEFAULT_RECESS_DESAT.toDouble())
                    ?: DEFAULT_RECESS_DESAT.toDouble()).toFloat().coerceIn(0.0f, 1.0f)
                val bevelShadowStrength = (recObj?.optDouble("bevelShadowStrength", DEFAULT_BEVEL_SHADOW_STRENGTH.toDouble())
                    ?: DEFAULT_BEVEL_SHADOW_STRENGTH.toDouble()).toFloat().coerceIn(0.0f, 1.0f)
                val bevelShadowWidth = (recObj?.optDouble("bevelShadowWidth", DEFAULT_BEVEL_SHADOW_WIDTH.toDouble())
                    ?: DEFAULT_BEVEL_SHADOW_WIDTH.toDouble()).toFloat().coerceIn(0.02f, 0.40f)

                val defaultDimmer = (lightObj?.optDouble("defaultDimmer", DEFAULT_DIMMER.toDouble())
                    ?: DEFAULT_DIMMER.toDouble()).toFloat().coerceIn(0.0f, 1.0f)
                val footAnchorY = (charObj?.optDouble("footAnchorY", DEFAULT_FOOT_ANCHOR_Y.toDouble())
                    ?: DEFAULT_FOOT_ANCHOR_Y.toDouble()).toFloat().coerceIn(0.50f, 1.00f)

                StageManifest(
                    schemaVersion = schemaVer,
                    stageId = stageId,
                    displayName = displayName,
                    coordinateSpace = coordSpace,
                    stageAspectRef = aspectRef,
                    anchorX = anchorX,
                    anchorY = anchorY,
                    radiusX = parsedRadiusX,
                    radiusY = parsedRadiusY,
                    tilt = tilt,
                    ringOuterScale = ringOuterScale,
                    tickCount = tickCount,
                    ringGain = ringGain,
                    floorGlowCap = floorGlowCap,
                    floorBounce = floorBounce,
                    recessEnabled = recessEnabled,
                    recessInner = recessInner,
                    recessOuter = recessOuter,
                    recessDarkness = recessDarkness,
                    recessDesat = recessDesat,
                    bevelShadowStrength = bevelShadowStrength,
                    bevelShadowWidth = bevelShadowWidth,
                    defaultDimmer = defaultDimmer,
                    footAnchorY = footAnchorY
                )
            } catch (_: Exception) {
                defaultCyberLabCalm()
            }
        }

        private fun optDoubleNested(primary: JSONObject?, fallback: JSONObject, key: String, defaultVal: Double): Double {
            if (primary != null && primary.has(key) && !primary.isNull(key)) {
                return primary.optDouble(key, defaultVal)
            }
            if (fallback.has(key) && !fallback.isNull(key)) {
                return fallback.optDouble(key, defaultVal)
            }
            return defaultVal
        }
    }
}
// EOF_VERIFIED: StageManifest.kt
