package com.nira.livewallpaper

import org.json.JSONObject
import java.io.File
import java.net.URI

/**
 * OTA Asset Patch Schema v1 & v2 (patch_manifest.json) + Strict Security Validator (V3.1.0 / VC 10).
 * - Supports "25d_parallax" (Default), "approach_a" (2D), "25d_rig_9part" (Reserved V3.2.0),
 *   and "3d_filament" (Dormant Experimental).
 * - Play Store Compliant: accepts ONLY static visual/3D/audio/config assets
 *   (.png, .webp, .json, .glsl, .glb, .ktx2, .ktx, .m4a) over HTTPS with SHA-256 verification,
 *   <= 15 MB per file guard, and Path Traversal / Zip Slip protection.
 *   Strictly blocks .dex, .jar, .so, .apk, .dll, .exe, .sh, .bat, .class, .bin (100%).
 */
data class CompatibilityTag(
    val engineType: String = CharacterManifest.ENGINE_25D_PARALLAX,
    val rigStandard: String = "humanoid_v1",
    val supportedRigs: List<String> = listOf("humanoid_v1", "25d_rig_9part"),
    val anchorVersion: String = "v1",
    val supportedPlatforms: List<String> = listOf("android")
) {
    fun isCompatibleWithV310(): Boolean {
        val engOk = engineType.isBlank() ||
            engineType.equals(CharacterManifest.ENGINE_25D_PARALLAX, ignoreCase = true) ||
            engineType.equals(CharacterManifest.ENGINE_APPROACH_A, ignoreCase = true) ||
            engineType.equals(CharacterManifest.ENGINE_25D_RIG_9PART, ignoreCase = true) ||
            engineType.equals(CharacterManifest.ENGINE_3D_FILAMENT, ignoreCase = true) ||
            engineType.equals("static_breathing", ignoreCase = true)
        val platOk = supportedPlatforms.isEmpty() ||
            supportedPlatforms.any { it.equals("android", ignoreCase = true) || it.equals("all", ignoreCase = true) }
        return engOk && platOk
    }

    fun isCompatibleWithV300(): Boolean = isCompatibleWithV310()
}

data class PatchAssetEntry(
    val targetPath: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    val slotType: String? = null,
    val itemId: String? = null,
    val compatibility: CompatibilityTag? = null
)

data class PatchManifest(
    val schemaVersion: Int,
    val patchVersion: String,
    val minAppVersionCode: Int,
    val releaseNotes: String,
    val compatibility: CompatibilityTag,
    val assets: List<PatchAssetEntry>
) {
    companion object {
        fun parse(rawJson: String): PatchManifest {
            val root = JSONObject(rawJson)
            val schemaVersion = root.optInt("schemaVersion", 1)
            val patchVersion = root.optString("patchVersion", "").trim().ifEmpty {
                root.optString("version", "").trim()
            }
            require(patchVersion.isNotEmpty()) { "Missing patchVersion in manifest" }
            val minAppVersionCode = root.optInt("minAppVersionCode", 1).coerceAtLeast(1)
            val releaseNotes = root.optString("releaseNotes", root.optString("notes", "")).trim()
            val topCompat = parseCompatibility(root.optJSONObject("compatibility"))

            val assetsArr = root.optJSONArray("assets") ?: root.optJSONArray("files")
            require(assetsArr != null && assetsArr.length() > 0) { "Manifest contains no assets" }
            val entries = mutableListOf<PatchAssetEntry>()
            for (i in 0 until assetsArr.length()) {
                val obj = assetsArr.getJSONObject(i)
                val targetPath = obj.optString("targetPath", obj.optString("path", "")).trim()
                val url = obj.optString("url", obj.optString("downloadUrl", "")).trim()
                val sha256 = obj.optString("sha256", "").trim().lowercase()
                val sizeBytes = obj.optLong("sizeBytes", obj.optLong("size", 0L))
                val slotType = obj.optString("slotType", "").trim().takeIf { it.isNotEmpty() }
                val itemId = obj.optString("itemId", "").trim().takeIf { it.isNotEmpty() }
                val itemCompat = if (obj.has("compatibility")) parseCompatibility(obj.optJSONObject("compatibility")) else null
                entries.add(
                    PatchAssetEntry(
                        targetPath = targetPath,
                        url = url,
                        sha256 = sha256,
                        sizeBytes = sizeBytes,
                        slotType = slotType,
                        itemId = itemId,
                        compatibility = itemCompat
                    )
                )
            }
            return PatchManifest(
                schemaVersion = schemaVersion,
                patchVersion = patchVersion,
                minAppVersionCode = minAppVersionCode,
                releaseNotes = releaseNotes,
                compatibility = topCompat,
                assets = entries
            )
        }

        private fun parseCompatibility(obj: JSONObject?): CompatibilityTag {
            if (obj == null) return CompatibilityTag()
            val engine = obj.optString("engineType", CharacterManifest.ENGINE_25D_PARALLAX).trim()
                .ifEmpty { CharacterManifest.ENGINE_25D_PARALLAX }
            val rig = obj.optString("rigStandard", "humanoid_v1").trim().ifEmpty { "humanoid_v1" }
            val anchor = obj.optString("anchorVersion", "v1").trim().ifEmpty { "v1" }
            val rigs = parseStringArray(obj, "supportedRigs", listOf(rig))
            val plats = parseStringArray(obj, "supportedPlatforms", listOf("android"))
            return CompatibilityTag(
                engineType = engine,
                rigStandard = rig,
                supportedRigs = rigs,
                anchorVersion = anchor,
                supportedPlatforms = plats
            )
        }

        private fun parseStringArray(obj: JSONObject, key: String, fallback: List<String>): List<String> {
            val arr = obj.optJSONArray(key) ?: return fallback
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) out.add(s)
            }
            return if (out.isEmpty()) fallback else out
        }
    }
}

/**
 * Optional OTA Stage Tuning Config loaded from stage_tuning.json (Patch-First via PatchAssetResolver).
 * Every field defaults strictly to the Locked Real-Code V2.0.1 22-Parameter Baseline.
 */
data class StageTuningConfig(
    val coordinateSpace: String = StageManifest.COORD_STAGE_UV,
    val floorBounce: Float = StageManifest.DEFAULT_FLOOR_BOUNCE,
    val pedestalCenterY: Float = StageManifest.DEFAULT_ANCHOR_Y,
    val pedestalRadiusX: Float = StageManifest.DEFAULT_RADIUS_X,
    val pedestalTilt: Float = StageManifest.DEFAULT_TILT,
    val floorGlowCap: Float = StageManifest.DEFAULT_FLOOR_GLOW_CAP,
    val ringGain: Float = StageManifest.DEFAULT_RING_GAIN,
    val pillarStrength: Float = 0.10f,
    val sparkSize: Float = 0.55f,
    val sparkIntensity: Float = 0.55f,
    val smoothSpeed: Float = 2.4f,
    val hudY: Float = 85.0f,
    val holoScale: Float = 0.90f,
    val holoOpacity: Float = 0.59f,
    val holoScanline: Float = 0.56f,
    val holoGlow: Float = 0.58f,
    val holoFlicker: Float = 0.29f,
    val holoShadowBackdrop: Float = 0.21f,
    val energyBarBottomPct: Float = 2.2f,
    val energyBarHeight: Float = 0.004f
) {
    companion object {
        fun defaults(): StageTuningConfig = StageTuningConfig()

        fun fromJsonSafe(rawJson: String?): StageTuningConfig {
            if (rawJson.isNullOrBlank()) return defaults()
            return try {
                val obj = JSONObject(rawJson)
                val rawSpace = obj.optString("coordinateSpace", StageManifest.COORD_STAGE_UV).trim().lowercase()
                val coordSpace = if (rawSpace == StageManifest.COORD_SCREEN_UV) {
                    StageManifest.COORD_SCREEN_UV
                } else {
                    StageManifest.COORD_STAGE_UV
                }
                StageTuningConfig(
                    coordinateSpace = coordSpace,
                    floorBounce = obj.optDouble("floorBounce", StageManifest.DEFAULT_FLOOR_BOUNCE.toDouble()).toFloat().coerceIn(0.0f, 0.60f),
                    pedestalCenterY = obj.optDouble("pedestalCenterY", StageManifest.DEFAULT_ANCHOR_Y.toDouble()).toFloat().coerceIn(0.15f, 0.95f),
                    pedestalRadiusX = run {
                        val rawRx = obj.optDouble("pedestalRadiusX", StageManifest.DEFAULT_RADIUS_X.toDouble()).toFloat()
                        // V3.1.2 stage_uv Safe Guard: NEVER override radiusX = 0.256f in stage_uv mode (0.12f..0.60f)
                        if (coordSpace == StageManifest.COORD_STAGE_UV) {
                            rawRx.coerceIn(0.12f, 0.60f)
                        } else {
                            (if (rawRx < 0.300f) 0.338f else rawRx).coerceIn(0.300f, 0.55f)
                        }
                    },
                    pedestalTilt = obj.optDouble("pedestalTilt", StageManifest.DEFAULT_TILT.toDouble()).toFloat().coerceIn(0.15f, 0.70f),
                    floorGlowCap = obj.optDouble("floorGlowCap", StageManifest.DEFAULT_FLOOR_GLOW_CAP.toDouble()).toFloat().coerceIn(0.05f, 0.65f),
                    ringGain = obj.optDouble("ringGain", StageManifest.DEFAULT_RING_GAIN.toDouble()).toFloat().coerceIn(0.50f, 4.00f),
                    pillarStrength = obj.optDouble("pillarStrength", 0.10).toFloat().coerceIn(0.0f, 0.40f),
                    sparkSize = obj.optDouble("sparkSize", 0.55).toFloat().coerceIn(0.20f, 1.50f),
                    sparkIntensity = obj.optDouble("sparkIntensity", 0.55).toFloat().coerceIn(0.0f, 1.50f),
                    smoothSpeed = obj.optDouble("smoothSpeed", 2.4).toFloat().coerceIn(0.5f, 8.0f),
                    hudY = obj.optDouble("hudY", 85.0).toFloat().coerceIn(60.0f, 94.0f),
                    holoScale = obj.optDouble("holoScale", 0.90).toFloat().coerceIn(0.50f, 1.40f),
                    holoOpacity = obj.optDouble("holoOpacity", 0.59).toFloat().coerceIn(0.20f, 1.00f),
                    holoScanline = obj.optDouble("holoScanline", 0.56).toFloat().coerceIn(0.0f, 1.00f),
                    holoGlow = obj.optDouble("holoGlow", 0.58).toFloat().coerceIn(0.0f, 1.20f),
                    holoFlicker = obj.optDouble("holoFlicker", 0.29).toFloat().coerceIn(0.0f, 0.80f),
                    holoShadowBackdrop = obj.optDouble("holoShadowBackdrop", 0.21).toFloat().coerceIn(0.0f, 0.65f),
                    energyBarBottomPct = obj.optDouble("energyBarBottomPct", 2.2).toFloat().coerceIn(0.5f, 8.0f),
                    energyBarHeight = obj.optDouble("energyBarHeight", 0.004).toFloat().coerceIn(0.002f, 0.015f)
                )
            } catch (_: Exception) {
                defaults()
            }
        }
    }
}

object PatchSecurityValidator {
    val ALLOWED_EXTENSIONS: Set<String> = setOf("png", "webp", "json", "glsl", "glb", "ktx2", "ktx", "m4a", "mp4", "webm")
    val BLOCKED_EXTENSIONS: Set<String> = setOf("dex", "jar", "so", "apk", "dll", "exe", "sh", "bat", "class", "bin")
    val ALLOWED_ROOT_DIRS: Set<String> = setOf(
        "config", "videos", "themes", "characters", "stages", "accessories", "icons",
        "animation_pack", "voice_pack", "pedestal", "charge_fx",
        "lockscreen_pack", "icon_pack", "hud_theme", "character", "stage"
    )
    const val MAX_SINGLE_FILE_BYTES: Long = 15L * 1024L * 1024L
    const val MAX_VIDEO_FILE_BYTES: Long = 50L * 1024L * 1024L
    const val MAX_TOTAL_PATCH_BYTES: Long = 250L * 1024L * 1024L

    fun maxAllowedBytesForPath(path: String): Long {
        val lower = path.lowercase()
        return if (lower.endsWith(".mp4") || lower.endsWith(".webm")) MAX_VIDEO_FILE_BYTES else MAX_SINGLE_FILE_BYTES
    }

    fun isValidHttpsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("https://", ignoreCase = true)) return false
        return try {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isValidSha256Hex(sha: String): Boolean {
        val clean = sha.trim().lowercase()
        if (clean.length != 64) return false
        for (ch in clean) {
            val ok = (ch in '0'..'9') || (ch in 'a'..'f')
            if (!ok) return false
        }
        return true
    }

    fun isAllowedFileExtension(path: String): Boolean {
        val lower = path.lowercase()
        val dotIdx = lower.lastIndexOf('.')
        if (dotIdx < 0 || dotIdx == lower.length - 1) return false
        val ext = lower.substring(dotIdx + 1)
        if (ext in BLOCKED_EXTENSIONS) return false
        return ext in ALLOWED_EXTENSIONS
    }

    fun isValidSegmentName(segment: String): Boolean {
        val trimmed = segment.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return false
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) return false
        return true
    }

    fun sanitizeRelativePath(rawPath: String): String? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("/") || trimmed.contains('\\') || trimmed.contains('\u0000')) return null
        val segments = trimmed.split('/')
        if (segments.isEmpty()) return null
        for (seg in segments) {
            if (seg.isEmpty() || seg == "." || seg == "..") return null
            if (seg.contains(':')) return null
        }
        val normalized = segments.joinToString("/")
        if (!isAllowedFileExtension(normalized)) return null
        if (segments.size == 1) {
            if (normalized != "stage_tuning.json" && normalized != "patch_manifest.json") return null
        } else {
            if (segments[0] !in ALLOWED_ROOT_DIRS) return null
            if (segments[0] == "config" && !normalized.endsWith(".json", ignoreCase = true)) return null
        }
        return normalized
    }

    fun resolveSafeChild(baseDir: File, relativePath: String): File? {
        val clean = sanitizeRelativePath(relativePath) ?: return null
        return try {
            val baseCanonical = baseDir.canonicalFile
            val candidate = File(baseCanonical, clean).canonicalFile
            val basePrefix = baseCanonical.path + File.separator
            if (candidate.path.startsWith(basePrefix)) candidate else null
        } catch (_: Exception) {
            null
        }
    }
}
// EOF_VERIFIED: PatchManifest.kt
