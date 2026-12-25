package com.nira.livewallpaper.companion.rig

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.nira.livewallpaper.PatchAssetResolver
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Per-part quad geometry and normalized atlas UV coordinates (legacy 16-part layout).
 */
data class RigPartQuadSpec(
    val partIndex: Int,
    val u0: Float,
    val v0: Float,
    val u1: Float,
    val v1: Float,
    val widthNorm: Float,
    val heightNorm: Float,
    val pivotX: Float,
    val pivotY: Float,
    val offsetXNorm: Float,
    val offsetYNorm: Float
)

/**
 * Pre-mapped Track-1 bone role constants for strictly Zero-GC render-thread matrix evaluation.
 */
object Track1BoneRole {
    const val ROLE_ROOT = 0
    const val ROLE_PELVIS = 1
    const val ROLE_TORSO = 2
    const val ROLE_HEAD = 3
    const val ROLE_HAIR_BACK = 4
    const val ROLE_HAIR_BANGS = 5
    const val ROLE_HAIR_SIDE_L = 6
    const val ROLE_HAIR_SIDE_R = 7
    const val ROLE_ARM_L = 8
    const val ROLE_ARM_R = 9
    const val ROLE_THIGH_L = 10
    const val ROLE_CALF_L = 11
    const val ROLE_SHOE_L = 12
    const val ROLE_THIGH_R = 13
    const val ROLE_CALF_R = 14
    const val ROLE_BOOT_R = 15
    const val ROLE_EYES = 16
    const val ROLE_MOUTH = 17
    const val ROLE_BLUSH = 18
    const val ROLE_CYBER_HORNS = 19
    const val ROLE_PROP_OVERLAY = 20
    const val ROLE_GENERIC = 21

    fun resolveRole(boneId: String): Int = when (boneId) {
        "Root" -> ROLE_ROOT
        "Pelvis" -> ROLE_PELVIS
        "Torso" -> ROLE_TORSO
        "Head" -> ROLE_HEAD
        "Hair_Back" -> ROLE_HAIR_BACK
        "Hair_Bangs" -> ROLE_HAIR_BANGS
        "Hair_Side_L" -> ROLE_HAIR_SIDE_L
        "Hair_Side_R" -> ROLE_HAIR_SIDE_R
        "Arm_L" -> ROLE_ARM_L
        "Arm_R" -> ROLE_ARM_R
        "Thigh_L" -> ROLE_THIGH_L
        "Calf_L" -> ROLE_CALF_L
        "Shoe_L" -> ROLE_SHOE_L
        "Thigh_R" -> ROLE_THIGH_R
        "Calf_R" -> ROLE_CALF_R
        "Boot_R" -> ROLE_BOOT_R
        "Eyes" -> ROLE_EYES
        "Mouth" -> ROLE_MOUTH
        "Blush" -> ROLE_BLUSH
        "Cyber_Horns" -> ROLE_CYBER_HORNS
        "Prop_Overlay" -> ROLE_PROP_OVERLAY
        else -> ROLE_GENERIC
    }
}

/**
 * Pre-mapped swappable slot types for Track-1 expression overrides (`eyes`, `mouth`, `prop`).
 */
object Track1SlotType {
    const val SLOT_NONE = 0
    const val SLOT_EYES = 1
    const val SLOT_MOUTH = 2
    const val SLOT_PROP = 3

    fun fromName(raw: String?): Int = when (raw?.trim()?.lowercase(Locale.US)) {
        "eyes" -> SLOT_EYES
        "mouth" -> SLOT_MOUTH
        "prop" -> SLOT_PROP
        else -> SLOT_NONE
    }
}

/**
 * Pre-mapped expression slot indices matching Track-1 `rig_companion.json` `expressions`.
 */
object Track1ExpressionIndex {
    const val EXPR_IDLE = 0
    const val EXPR_BLINK = 1
    const val EXPR_WALK = 2
    const val EXPR_SIT = 3
    const val EXPR_SLEEP = 4
    const val EXPR_DRAG = 5
    const val EXPR_FALL = 6
    const val EXPR_TAP_REACT = 7
    const val EXPR_COUNT = 8

    fun keyForIndex(idx: Int): String = when (idx) {
        EXPR_IDLE -> "IDLE"
        EXPR_BLINK -> "BLINK"
        EXPR_WALK -> "WALK"
        EXPR_SIT -> "SIT"
        EXPR_SLEEP -> "SLEEP"
        EXPR_DRAG -> "DRAG"
        EXPR_FALL -> "FALL"
        EXPR_TAP_REACT -> "TAP_REACT"
        else -> "IDLE"
    }

    fun fromState(state: CompanionState, isBlinking: Boolean): Int {
        if (isBlinking && state != CompanionState.SLEEP && state != CompanionState.TAP_REACT) {
            return EXPR_BLINK
        }
        return when (state) {
            CompanionState.IDLE -> EXPR_IDLE
            CompanionState.WALK -> EXPR_WALK
            CompanionState.SIT -> EXPR_SIT
            CompanionState.SLEEP -> EXPR_SLEEP
            CompanionState.DRAG -> EXPR_DRAG
            CompanionState.FALL -> EXPR_FALL
            CompanionState.TAP_REACT -> EXPR_TAP_REACT
        }
    }
}

/**
 * Single bone definition parsed from Track-1 `rig_companion.json` (`bones[]`).
 */
data class RigBoneSpec(
    val id: String,
    val index: Int,
    val parentId: String?,
    val parentIndex: Int,
    val localPosX: Float,
    val localPosY: Float,
    val pivotX: Float,
    val pivotY: Float,
    val widthNorm: Float,
    val heightNorm: Float,
    val partId: String?,
    val springBone: Boolean,
    val swappableSlot: String?,
    val slotType: Int,
    val visibleByDefault: Boolean,
    val role: Int
)

/**
 * Spring bone physics tuning parsed from Track-1 `rig_companion.json` (`springBones[]`).
 */
data class RigSpringBoneSpec(
    val boneId: String,
    val stiffness: Float,
    val damping: Float,
    val maxAngleDeg: Float,
    val gravityBias: Float
)

/**
 * Expression slot mapping parsed from Track-1 `rig_companion.json` (`expressions.*`).
 */
data class RigExpressionSpec(
    val eyesPartId: String?,
    val mouthPartId: String?,
    val propPartId: String?
)

/**
 * Complete parsed Track-1 hierarchical cutout rig manifest (bones, partsUv, springBones,
 * facing draw orders, and expression slot tables) with Zero-GC pre-indexed render arrays.
 */
class Track1RigSpec(
    val schemaVersion: String,
    val bones: Array<RigBoneSpec>,
    val evalOrder: IntArray,
    val boneIndexById: Map<String, Int>,
    val boneDefaultUv: Array<FloatArray?>,
    val partsUv: Map<String, FloatArray>,
    val springBones: Map<String, RigSpringBoneSpec>,
    val drawOrderFacingRight: IntArray,
    val drawOrderFacingLeft: IntArray,
    val expressions: Map<String, RigExpressionSpec>,
    val exprEyesUv: Array<FloatArray?>,
    val exprMouthUv: Array<FloatArray?>,
    val exprPropUv: Array<FloatArray?>,
    val parseWarnings: List<String>,
    val boneDefaultAspectRatio: FloatArray = FloatArray(bones.size) { idx ->
        RigAtlasLoader.computeUvAspectRatio(boneDefaultUv[idx])
    },
    val exprMouthAspectRatio: FloatArray = FloatArray(Track1ExpressionIndex.EXPR_COUNT) { idx ->
        RigAtlasLoader.computeUvAspectRatio(exprMouthUv.getOrNull(idx))
    },
    val exprPropAspectRatio: FloatArray = FloatArray(Track1ExpressionIndex.EXPR_COUNT) { idx ->
        RigAtlasLoader.computeUvAspectRatio(exprPropUv.getOrNull(idx))
    }
)

/**
 * Parsed companion rig manifest (`rig_companion.json`) supporting both Track-1 hierarchical rigs
 * and the 16-part programmatic fallback layout.
 */
class CompanionRigManifest(
    val companionId: String,
    val displayName: String,
    val isBuiltIn: Boolean,
    val parts: Array<RigPartQuadSpec>,
    val eyeUvOpen: FloatArray,
    val eyeUvBlink: FloatArray,
    val eyeUvWink: FloatArray,
    val eyeUvSleep: FloatArray,
    val displayNameTh: String = displayName,
    val track1Rig: Track1RigSpec? = null
) {
    fun resolveEyeUv(eyeExpr: Int): FloatArray = when (eyeExpr) {
        CompanionEyeExpr.BLINK -> eyeUvBlink
        CompanionEyeExpr.WINK -> eyeUvWink
        CompanionEyeExpr.SLEEP -> eyeUvSleep
        else -> eyeUvOpen
    }

    fun resolveLocalizedDisplayName(languageCode: String): String {
        return if (languageCode.equals("th", ignoreCase = true) && displayNameTh.isNotBlank()) {
            displayNameTh
        } else {
            displayName
        }
    }
}

/**
 * Loaded manifest + ARGB_8888 atlas bitmap ready for immediate GL upload & recycle.
 */
data class LoadedCompanionBundle(
    val manifest: CompanionRigManifest,
    val atlasBitmap: Bitmap,
    val usedExternalAtlas: Boolean,
    val usedBundledAtlas: Boolean = false
)

/**
 * Secure Companion Rig Manifest & Atlas Loader (Queue 5B • V3.6.1 / VC 32).
 *
 * Asset Precedence & Memory Contract:
 * 1. Vault Override (`nira_vault/companions/<companionId>/`) — highest priority, strictly confined.
 * 2. Bundled Production Assets (`app/src/main/assets/companions/<companionId>/`) — Track-1 True-Alpha WebP & JSON.
 * 3. Built-in programmatic vector fallback — guaranteed zero-crash safety net.
 *
 * Security Contract:
 * - Strict canonical path confinement under `nira_vault/companions/<companionId>/`.
 * - Strict ID validation (`^[a-z0-9][a-z0-9_-]{0,47}$`) and extension allowlist
 *   (`.webp`, `.png`, `.json` ONLY — rejects `..`, `.dex`, `.so`, `.apk`, symlinks, oversized files).
 * - UI preview loader reads ONLY lightweight `preview.webp` (downsampled) or generates a lightweight
 *   160px portrait preview — never loads the full rig atlas into UI memory.
 */
object RigAtlasLoader {
    const val BUILTIN_COMPANION_ID = "nira_chibi_01"
    const val BUILTIN_DISPLAY_NAME = "NIRA 01 Chibi"
    const val ASSETS_COMPANIONS_DIR = "companions"
    const val FILE_RIG_MANIFEST = "rig_companion.json"
    const val FILE_PARTS_ATLAS_WEBP = "parts_atlas.webp"
    const val FILE_PARTS_ATLAS_PNG = "parts_atlas.png"
    const val FILE_PREVIEW_WEBP = "preview.webp"
    const val FILE_PREVIEW_PNG = "preview.png"

    const val MAX_MANIFEST_BYTES = 256L * 1024L
    const val MAX_ATLAS_BYTES = 8L * 1024L * 1024L
    const val MAX_TRACK1_BONES = 32
    private const val FALLBACK_ATLAS_SIZE = 512
    private const val MAX_ATLAS_DECODE_DIM_PX = 2048

    private val COMPANION_ID_REGEX = Regex("^[a-z0-9][a-z0-9_-]{0,47}$")
    private val ALLOWED_EXTENSIONS = setOf(".webp", ".png", ".json")

    fun isValidCompanionId(companionId: String?): Boolean {
        if (companionId.isNullOrBlank()) return false
        val trimmed = companionId.trim()
        if (trimmed.contains("..") || trimmed.contains('/') || trimmed.contains('\\') || trimmed.indexOf('\u0000') >= 0) {
            return false
        }
        return COMPANION_ID_REGEX.matches(trimmed)
    }

    fun isAllowedAssetFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val trimmed = fileName.trim()
        if (trimmed.contains("..") || trimmed.contains('/') || trimmed.contains('\\') || trimmed.indexOf('\u0000') >= 0) {
            return false
        }
        val lower = trimmed.lowercase(Locale.US)
        for (ext in ALLOWED_EXTENSIONS) {
            if (lower.endsWith(ext) && lower.length > ext.length) {
                return true
            }
        }
        return false
    }

    fun buildBundledAssetPath(companionId: String, fileName: String): String? {
        if (!isValidCompanionId(companionId) || !isAllowedAssetFileName(fileName)) return null
        return "$ASSETS_COMPANIONS_DIR/${companionId.trim()}/${fileName.trim()}"
    }

    fun hasBundledAsset(context: Context, companionId: String, fileName: String): Boolean {
        val assetPath = buildBundledAssetPath(companionId, fileName) ?: return false
        return try {
            context.assets.open(assetPath).use { true }
        } catch (_: Throwable) {
            false
        }
    }

    fun readBundledManifestJson(context: Context, companionId: String): String? {
        val assetPath = buildBundledAssetPath(companionId, FILE_RIG_MANIFEST) ?: return null
        return try {
            context.assets.open(assetPath).use { input ->
                val bytes = input.readBytes()
                if (bytes.isEmpty() || bytes.size.toLong() > MAX_MANIFEST_BYTES) {
                    null
                } else {
                    String(bytes, Charsets.UTF_8)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Resolves a file strictly confined inside `<vaultRoot>/companions/<companionId>/<fileName>`.
     * Rejects path traversal, disallowed extensions (`.dex`, `.so`, `.apk`, etc.), and oversized payloads.
     */
    fun resolveConfinedCompanionFile(
        vaultRoot: File,
        companionId: String,
        fileName: String,
        maxBytes: Long = MAX_ATLAS_BYTES
    ): File? {
        if (!isValidCompanionId(companionId) || !isAllowedAssetFileName(fileName)) return null
        return try {
            val companionsRoot = File(vaultRoot, CompanionVaultRepository.VAULT_COMPANIONS_DIR)
            val rootCanon = companionsRoot.canonicalPath
            val packDir = File(companionsRoot, companionId.trim())
            val packCanon = packDir.canonicalPath
            if (!packCanon.startsWith(rootCanon + File.separator)) return null

            val candidate = File(packDir, fileName.trim())
            val candCanon = candidate.canonicalPath
            if (!candCanon.startsWith(packCanon + File.separator)) return null
            if (!candidate.isFile) return null
            val len = candidate.length()
            if (len <= 0L || len > maxBytes) return null
            candidate
        } catch (_: Throwable) {
            null
        }
    }

    fun parseManifestFromJsonString(
        rawJson: String?,
        fallbackId: String = BUILTIN_COMPANION_ID,
        isBuiltIn: Boolean = fallbackId == BUILTIN_COMPANION_ID
    ): CompanionRigManifest {
        val base = defaultNiraChibiManifest(companionId = fallbackId, isBuiltIn = isBuiltIn)
        if (rawJson.isNullOrBlank()) return base
        return try {
            val root = JSONObject(rawJson)
            val rawCompId = root.optString("companionId", "").trim()
                .ifEmpty { root.optString("id", fallbackId).trim() }
            val parsedId = rawCompId.takeIf { isValidCompanionId(it) } ?: fallbackId

            val displayPair = parseLocalizedDisplayName(root, base.displayName)
            val displayEn = displayPair.first
            val displayTh = displayPair.second
            val resolvedBuiltIn = isBuiltIn || parsedId == BUILTIN_COMPANION_ID || root.optBoolean("builtIn", false)

            // Track-1 hierarchical schema (`bones` + `partsUv`)
            if (root.has("bones") && root.has("partsUv")) {
                val track1 = parseTrack1RigSpec(root)
                val openUv = track1.partsUv["eyes_open"] ?: base.eyeUvOpen
                val closedUv = track1.partsUv["eyes_closed"] ?: base.eyeUvBlink
                val winkUv = track1.partsUv["eyes_wink"] ?: base.eyeUvWink
                return CompanionRigManifest(
                    companionId = parsedId,
                    displayName = displayEn,
                    isBuiltIn = resolvedBuiltIn,
                    parts = base.parts,
                    eyeUvOpen = openUv,
                    eyeUvBlink = closedUv,
                    eyeUvWink = winkUv,
                    eyeUvSleep = closedUv,
                    displayNameTh = displayTh,
                    track1Rig = track1
                )
            }

            // Legacy 16-part flat schema (`parts` + `eyes`)
            val partsCopy = Array(CompanionRigParts.PART_COUNT) { idx -> base.parts[idx] }
            val partsObj = root.optJSONObject("parts")
            if (partsObj != null) {
                for (i in 0 until CompanionRigParts.PART_COUNT) {
                    val key = CompanionRigParts.partName(i)
                    val pObj = partsObj.optJSONObject(key) ?: continue
                    val def = partsCopy[i]
                    partsCopy[i] = RigPartQuadSpec(
                        partIndex = i,
                        u0 = readClampedFloat(pObj, "u0", def.u0, 0f, 1f),
                        v0 = readClampedFloat(pObj, "v0", def.v0, 0f, 1f),
                        u1 = readClampedFloat(pObj, "u1", def.u1, 0f, 1f),
                        v1 = readClampedFloat(pObj, "v1", def.v1, 0f, 1f),
                        widthNorm = readClampedFloat(pObj, "widthNorm", def.widthNorm, 0.04f, 1.2f),
                        heightNorm = readClampedFloat(pObj, "heightNorm", def.heightNorm, 0.04f, 1.2f),
                        pivotX = readClampedFloat(pObj, "pivotX", def.pivotX, 0f, 1f),
                        pivotY = readClampedFloat(pObj, "pivotY", def.pivotY, 0f, 1f),
                        offsetXNorm = readClampedFloat(pObj, "offsetXNorm", def.offsetXNorm, -0.8f, 0.8f),
                        offsetYNorm = readClampedFloat(pObj, "offsetYNorm", def.offsetYNorm, -1.2f, 0.8f)
                    )
                }
            }
            val eyesObj = root.optJSONObject("eyes")
            val openUv = readUvQuad(eyesObj?.optJSONObject("open"), base.eyeUvOpen)
            val blinkUv = readUvQuad(eyesObj?.optJSONObject("blink"), base.eyeUvBlink)
            val winkUv = readUvQuad(eyesObj?.optJSONObject("wink"), base.eyeUvWink)
            val sleepUv = readUvQuad(eyesObj?.optJSONObject("sleep"), base.eyeUvSleep)

            CompanionRigManifest(
                companionId = parsedId,
                displayName = displayEn,
                isBuiltIn = resolvedBuiltIn,
                parts = partsCopy,
                eyeUvOpen = openUv,
                eyeUvBlink = blinkUv,
                eyeUvWink = winkUv,
                eyeUvSleep = sleepUv,
                displayNameTh = displayTh,
                track1Rig = null
            )
        } catch (_: Throwable) {
            base
        }
    }

    /**
     * Loads a companion manifest from Vault only (pure-JVM testable).
     */
    fun loadManifestFromVault(vaultRoot: File, companionId: String): CompanionRigManifest {
        val safeId = if (isValidCompanionId(companionId)) companionId.trim() else BUILTIN_COMPANION_ID
        val isBuiltIn = safeId == BUILTIN_COMPANION_ID
        val manifestFile = resolveConfinedCompanionFile(vaultRoot, safeId, FILE_RIG_MANIFEST, MAX_MANIFEST_BYTES)
        if (manifestFile != null) {
            val raw = try {
                manifestFile.readText(Charsets.UTF_8)
            } catch (_: Throwable) {
                null
            }
            if (!raw.isNullOrBlank()) {
                return parseManifestFromJsonString(raw, safeId, isBuiltIn)
            }
        }
        return defaultNiraChibiManifest(companionId = safeId, isBuiltIn = isBuiltIn)
    }

    /**
     * Loads a companion manifest with strict precedence:
     * 1. Vault override (`nira_vault/companions/<id>/rig_companion.json`)
     * 2. Bundled asset (`assets/companions/<id>/rig_companion.json`)
     * 3. Programmatic default fallback
     */
    fun loadManifest(context: Context, companionId: String): CompanionRigManifest {
        val vaultRoot = PatchAssetResolver.getVaultRootDir(context)
        val safeId = if (isValidCompanionId(companionId)) companionId.trim() else BUILTIN_COMPANION_ID
        val isBuiltIn = safeId == BUILTIN_COMPANION_ID

        val vaultManifestFile = resolveConfinedCompanionFile(vaultRoot, safeId, FILE_RIG_MANIFEST, MAX_MANIFEST_BYTES)
        if (vaultManifestFile != null) {
            val rawVault = try {
                vaultManifestFile.readText(Charsets.UTF_8)
            } catch (_: Throwable) {
                null
            }
            if (!rawVault.isNullOrBlank()) {
                return parseManifestFromJsonString(rawVault, safeId, isBuiltIn)
            }
        }

        val bundledRaw = readBundledManifestJson(context, safeId)
        if (!bundledRaw.isNullOrBlank()) {
            return parseManifestFromJsonString(bundledRaw, safeId, isBuiltIn)
        }

        return defaultNiraChibiManifest(companionId = safeId, isBuiltIn = isBuiltIn)
    }

    fun loadCompanionBundle(context: Context, companionId: String): LoadedCompanionBundle {
        val vaultRoot = PatchAssetResolver.getVaultRootDir(context)
        val safeId = if (isValidCompanionId(companionId)) companionId.trim() else BUILTIN_COMPANION_ID
        val manifest = loadManifest(context, safeId)

        // Tier 1: Vault Override (`nira_vault/companions/<id>/parts_atlas.webp|.png`)
        val vaultAtlasFile = resolveConfinedCompanionFile(vaultRoot, safeId, FILE_PARTS_ATLAS_WEBP, MAX_ATLAS_BYTES)
            ?: resolveConfinedCompanionFile(vaultRoot, safeId, FILE_PARTS_ATLAS_PNG, MAX_ATLAS_BYTES)
        if (vaultAtlasFile != null) {
            val decoded = decodeSafeBitmap(vaultAtlasFile, maxDimPx = MAX_ATLAS_DECODE_DIM_PX)
            if (decoded != null) {
                return LoadedCompanionBundle(
                    manifest = manifest,
                    atlasBitmap = decoded,
                    usedExternalAtlas = true,
                    usedBundledAtlas = false
                )
            }
        }

        // Tier 2: Bundled Production Assets (`app/src/main/assets/companions/<id>/parts_atlas.webp|.png`)
        val bundledWebp = buildBundledAssetPath(safeId, FILE_PARTS_ATLAS_WEBP)
        val bundledPng = buildBundledAssetPath(safeId, FILE_PARTS_ATLAS_PNG)
        val bundledDecoded = (if (bundledWebp != null) decodeSafeAssetBitmap(context, bundledWebp, MAX_ATLAS_DECODE_DIM_PX) else null)
            ?: (if (bundledPng != null) decodeSafeAssetBitmap(context, bundledPng, MAX_ATLAS_DECODE_DIM_PX) else null)
        if (bundledDecoded != null) {
            return LoadedCompanionBundle(
                manifest = manifest,
                atlasBitmap = bundledDecoded,
                usedExternalAtlas = false,
                usedBundledAtlas = true
            )
        }

        // Tier 3: Programmatic Vector Fallback
        val fallbackBmp = createBuiltInNiraChibiAtlasBitmap()
        return LoadedCompanionBundle(
            manifest = defaultNiraChibiManifest(companionId = safeId, isBuiltIn = (safeId == BUILTIN_COMPANION_ID)),
            atlasBitmap = fallbackBmp,
            usedExternalAtlas = false,
            usedBundledAtlas = false
        )
    }

    /**
     * Loads ONLY a lightweight UI preview thumbnail (`preview.webp` / `preview.png` downsampled <= 224px,
     * prioritizing Vault override -> Bundled asset -> built-in 160px chibi portrait).
     * NEVER decodes `parts_atlas.webp` on the UI thread.
     */
    fun loadPreviewBitmap(context: Context, companionId: String, targetSizePx: Int = 160): Bitmap {
        val safeDim = targetSizePx.coerceIn(72, 224)
        val vaultRoot = PatchAssetResolver.getVaultRootDir(context)
        if (isValidCompanionId(companionId)) {
            val safeId = companionId.trim()
            // Tier 1: Vault Override
            val previewFile = resolveConfinedCompanionFile(vaultRoot, safeId, FILE_PREVIEW_WEBP, 2L * 1024L * 1024L)
                ?: resolveConfinedCompanionFile(vaultRoot, safeId, FILE_PREVIEW_PNG, 2L * 1024L * 1024L)
            if (previewFile != null) {
                val decoded = decodeSafeBitmap(previewFile, maxDimPx = safeDim)
                if (decoded != null) return decoded
            }
            // Tier 2: Bundled Production Preview
            val bundledWebp = buildBundledAssetPath(safeId, FILE_PREVIEW_WEBP)
            val bundledPng = buildBundledAssetPath(safeId, FILE_PREVIEW_PNG)
            val bundledDecoded = (if (bundledWebp != null) decodeSafeAssetBitmap(context, bundledWebp, safeDim) else null)
                ?: (if (bundledPng != null) decodeSafeAssetBitmap(context, bundledPng, safeDim) else null)
            if (bundledDecoded != null) return bundledDecoded
        }
        return createBuiltInPreviewBitmap(safeDim)
    }

    /**
     * Default 4x4 grid atlas layout (`512x512`, each tile `128x128` = `0.25 x 0.25` UV) for built-in `nira_chibi_01`.
     * Row 0: (0,0) Hair_Back, (1,0) Head, (2,0) Hair_Front, (3,0) Torso
     * Row 1: (0,1) Eyes_Open, (1,1) Eyes_Blink, (2,1) Eyes_Wink, (3,1) Eyes_Sleep
     * Row 2: (0,2) Hair_Side_L, (1,2) Hair_Side_R, (2,2) Arm_L_Upper (Cyborg), (3,2) Arm_L_Lower (Cyborg)
     * Row 3: (0,3) Arm_R_Upper, (1,3) Arm_R_Lower, (2,3) Leg_L (Suit) / Leg_R (Cyborg split), (3,3) Zzz_Prop
     */
    fun defaultNiraChibiManifest(
        companionId: String = BUILTIN_COMPANION_ID,
        isBuiltIn: Boolean = true
    ): CompanionRigManifest {
        val p = Array(CompanionRigParts.PART_COUNT) { idx ->
            when (idx) {
                CompanionRigParts.PART_HAIR_BACK -> RigPartQuadSpec(
                    idx, 0.01f, 0.01f, 0.24f, 0.24f,
                    widthNorm = 0.48f, heightNorm = 0.46f, pivotX = 0.50f, pivotY = 0.22f,
                    offsetXNorm = 0.00f, offsetYNorm = -0.10f
                )
                CompanionRigParts.PART_HEAD -> RigPartQuadSpec(
                    idx, 0.26f, 0.01f, 0.49f, 0.24f,
                    widthNorm = 0.42f, heightNorm = 0.40f, pivotX = 0.50f, pivotY = 0.84f,
                    offsetXNorm = 0.00f, offsetYNorm = -0.24f
                )
                CompanionRigParts.PART_HAIR_FRONT -> RigPartQuadSpec(
                    idx, 0.51f, 0.01f, 0.74f, 0.24f,
                    widthNorm = 0.44f, heightNorm = 0.30f, pivotX = 0.50f, pivotY = 0.18f,
                    offsetXNorm = 0.00f, offsetYNorm = -0.34f
                )
                CompanionRigParts.PART_TORSO -> RigPartQuadSpec(
                    idx, 0.76f, 0.01f, 0.99f, 0.24f,
                    widthNorm = 0.28f, heightNorm = 0.30f, pivotX = 0.50f, pivotY = 0.88f,
                    offsetXNorm = 0.00f, offsetYNorm = -0.26f
                )
                CompanionRigParts.PART_FACE_EYES -> RigPartQuadSpec(
                    idx, 0.01f, 0.26f, 0.24f, 0.49f,
                    widthNorm = 0.28f, heightNorm = 0.14f, pivotX = 0.50f, pivotY = 0.50f,
                    offsetXNorm = 0.00f, offsetYNorm = -0.15f
                )
                CompanionRigParts.PART_HAIR_SIDE_L -> RigPartQuadSpec(
                    idx, 0.01f, 0.51f, 0.24f, 0.74f,
                    widthNorm = 0.16f, heightNorm = 0.34f, pivotX = 0.65f, pivotY = 0.12f,
                    offsetXNorm = -0.14f, offsetYNorm = -0.25f
                )
                CompanionRigParts.PART_HAIR_SIDE_R -> RigPartQuadSpec(
                    idx, 0.26f, 0.51f, 0.49f, 0.74f,
                    widthNorm = 0.16f, heightNorm = 0.34f, pivotX = 0.35f, pivotY = 0.12f,
                    offsetXNorm = 0.14f, offsetYNorm = -0.25f
                )
                // Left Cyborg Arm (Anatomically on left shoulder)
                CompanionRigParts.PART_ARM_L_UPPER -> RigPartQuadSpec(
                    idx, 0.51f, 0.51f, 0.74f, 0.74f,
                    widthNorm = 0.13f, heightNorm = 0.16f, pivotX = 0.55f, pivotY = 0.16f,
                    offsetXNorm = -0.11f, offsetYNorm = -0.21f
                )
                CompanionRigParts.PART_ARM_L_LOWER -> RigPartQuadSpec(
                    idx, 0.76f, 0.51f, 0.99f, 0.74f,
                    widthNorm = 0.12f, heightNorm = 0.16f, pivotX = 0.50f, pivotY = 0.14f,
                    offsetXNorm = -0.01f, offsetYNorm = 0.12f
                )
                // Right Arm
                CompanionRigParts.PART_ARM_R_UPPER -> RigPartQuadSpec(
                    idx, 0.01f, 0.76f, 0.24f, 0.99f,
                    widthNorm = 0.12f, heightNorm = 0.16f, pivotX = 0.45f, pivotY = 0.16f,
                    offsetXNorm = 0.11f, offsetYNorm = -0.21f
                )
                CompanionRigParts.PART_ARM_R_LOWER -> RigPartQuadSpec(
                    idx, 0.26f, 0.76f, 0.49f, 0.99f,
                    widthNorm = 0.11f, heightNorm = 0.15f, pivotX = 0.50f, pivotY = 0.14f,
                    offsetXNorm = 0.01f, offsetYNorm = 0.12f
                )
                // Left Organic/Suit Leg
                CompanionRigParts.PART_LEG_L_UPPER -> RigPartQuadSpec(
                    idx, 0.51f, 0.76f, 0.62f, 0.87f,
                    widthNorm = 0.13f, heightNorm = 0.17f, pivotX = 0.50f, pivotY = 0.15f,
                    offsetXNorm = -0.065f, offsetYNorm = -0.27f
                )
                CompanionRigParts.PART_LEG_L_LOWER -> RigPartQuadSpec(
                    idx, 0.51f, 0.88f, 0.62f, 0.99f,
                    widthNorm = 0.13f, heightNorm = 0.17f, pivotX = 0.50f, pivotY = 0.14f,
                    offsetXNorm = 0.00f, offsetYNorm = 0.13f
                )
                // Right Cyborg Leg (Anatomically on right hip)
                CompanionRigParts.PART_LEG_R_UPPER -> RigPartQuadSpec(
                    idx, 0.63f, 0.76f, 0.74f, 0.87f,
                    widthNorm = 0.13f, heightNorm = 0.17f, pivotX = 0.50f, pivotY = 0.15f,
                    offsetXNorm = 0.065f, offsetYNorm = -0.27f
                )
                CompanionRigParts.PART_LEG_R_LOWER -> RigPartQuadSpec(
                    idx, 0.63f, 0.88f, 0.74f, 0.99f,
                    widthNorm = 0.13f, heightNorm = 0.17f, pivotX = 0.50f, pivotY = 0.14f,
                    offsetXNorm = 0.00f, offsetYNorm = 0.13f
                )
                // Floating SLEEP Zzz Prop
                else -> RigPartQuadSpec(
                    CompanionRigParts.PART_ZZZ_PROP, 0.76f, 0.76f, 0.99f, 0.99f,
                    widthNorm = 0.24f, heightNorm = 0.20f, pivotX = 0.50f, pivotY = 0.50f,
                    offsetXNorm = 0.20f, offsetYNorm = -0.40f
                )
            }
        }
        return CompanionRigManifest(
            companionId = companionId,
            displayName = if (companionId == BUILTIN_COMPANION_ID) BUILTIN_DISPLAY_NAME else companionId,
            isBuiltIn = isBuiltIn,
            parts = p,
            eyeUvOpen = floatArrayOf(0.01f, 0.26f, 0.24f, 0.49f),
            eyeUvBlink = floatArrayOf(0.26f, 0.26f, 0.49f, 0.49f),
            eyeUvWink = floatArrayOf(0.51f, 0.26f, 0.74f, 0.49f),
            eyeUvSleep = floatArrayOf(0.76f, 0.26f, 0.99f, 0.49f)
        )
    }

    /**
     * Generates a clean, crisp 512x512 programmatic NIRA 01 Chibi 4x4 cutout atlas.
     * Caller uploads to GL and recycles immediately.
     */
    fun createBuiltInNiraChibiAtlasBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(FALLBACK_ATLAS_SIZE, FALLBACK_ATLAS_SIZE, Bitmap.Config.ARGB_8888)
        val drawCanvas = Canvas(bmp)
        drawCanvas.drawColor(Color.TRANSPARENT)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokeP = Paint(Paint.ANTI_ALIAS_FLAG)
        strokeP.style = Paint.Style.STROKE

        val colHairDark = 0xFF141C30.toInt()
        val colHairMid = 0xFF213152.toInt()
        val colCyan = 0xFF4CE0FF.toInt()
        val colSkin = 0xFFFFE4D6.toInt()
        val colBlush = 0x66FF8CA8
        val colSuitDark = 0xFF161A26.toInt()
        val colSuitTrim = 0xFF2B354C.toInt()
        val colCyberMetal = 0xFFB8C7DC.toInt()
        val colCyberDark = 0xFF495A74.toInt()
        val colOutline = 0xFF0B101C.toInt()

        // Tile (0,0): Hair_Back
        p.style = Paint.Style.FILL
        p.color = colHairDark
        drawCanvas.drawRoundRect(RectF(14f, 14f, 114f, 118f), 42f, 42f, p)
        p.color = colHairMid
        drawCanvas.drawRoundRect(RectF(24f, 22f, 104f, 106f), 34f, 34f, p)
        strokeP.color = colCyan
        strokeP.strokeWidth = 3f
        drawCanvas.drawArc(RectF(22f, 20f, 106f, 108f), 205f, 130f, false, strokeP)

        // Tile (1,0): Head (Chibi face)
        p.color = colSkin
        drawCanvas.drawOval(RectF(146f, 22f, 238f, 114f), p)
        p.color = colBlush
        drawCanvas.drawOval(RectF(156f, 76f, 174f, 86f), p)
        drawCanvas.drawOval(RectF(210f, 76f, 228f, 86f), p)
        strokeP.color = 0xFF9C5F5B.toInt()
        strokeP.strokeWidth = 3f
        drawCanvas.drawArc(RectF(183f, 82f, 201f, 95f), 20f, 140f, false, strokeP)
        strokeP.color = colOutline
        strokeP.strokeWidth = 3f
        drawCanvas.drawOval(RectF(146f, 22f, 238f, 114f), strokeP)

        // Tile (2,0): Hair_Front (Bangs + Cyber hairclip)
        p.color = colHairDark
        val bangs = Path()
        bangs.moveTo(270f, 72f)
        bangs.quadTo(320f, 10f, 370f, 72f)
        bangs.lineTo(356f, 84f)
        bangs.lineTo(340f, 54f)
        bangs.lineTo(324f, 88f)
        bangs.lineTo(306f, 56f)
        bangs.lineTo(286f, 84f)
        bangs.close()
        drawCanvas.drawPath(bangs, p)
        p.color = colCyan
        drawCanvas.drawRoundRect(RectF(342f, 34f, 360f, 44f), 4f, 4f, p)

        // Tile (3,0): Torso (Tactical jacket + Cyan core emblem)
        p.color = colSuitDark
        drawCanvas.drawRoundRect(RectF(412f, 22f, 484f, 114f), 20f, 20f, p)
        p.color = colSuitTrim
        drawCanvas.drawRoundRect(RectF(424f, 34f, 472f, 86f), 12f, 12f, p)
        p.color = colCyan
        drawCanvas.drawCircle(448f, 58f, 10f, p)
        p.color = Color.WHITE
        drawCanvas.drawCircle(448f, 58f, 4f, p)
        strokeP.color = colCyan
        strokeP.strokeWidth = 3f
        drawCanvas.drawLine(418f, 96f, 478f, 96f, strokeP)

        // Row 1: Eyes (Open, Blink, Wink, Sleep)
        drawEyePair(drawCanvas, 64f, 192f, CompanionEyeExpr.OPEN, colCyan, colOutline)
        drawEyePair(drawCanvas, 192f, 192f, CompanionEyeExpr.BLINK, colCyan, colOutline)
        drawEyePair(drawCanvas, 320f, 192f, CompanionEyeExpr.WINK, colCyan, colOutline)
        drawEyePair(drawCanvas, 448f, 192f, CompanionEyeExpr.SLEEP, colCyan, colOutline)

        // Tile (0,2): Hair_Side_L
        p.color = colHairDark
        drawCanvas.drawRoundRect(RectF(36f, 272f, 92f, 368f), 22f, 22f, p)
        strokeP.color = colCyan
        strokeP.strokeWidth = 3f
        drawCanvas.drawLine(52f, 286f, 48f, 354f, strokeP)

        // Tile (1,2): Hair_Side_R
        p.color = colHairDark
        drawCanvas.drawRoundRect(RectF(164f, 272f, 220f, 368f), 22f, 22f, p)
        strokeP.color = colCyan
        strokeP.strokeWidth = 3f
        drawCanvas.drawLine(204f, 286f, 208f, 354f, strokeP)

        // Tile (2,2): Arm_L_Upper (Left Cyborg Arm — Silver Titanium + Electric Cyan Core)
        p.color = colCyberMetal
        drawCanvas.drawRoundRect(RectF(296f, 276f, 344f, 362f), 16f, 16f, p)
        p.color = colCyberDark
        drawCanvas.drawRoundRect(RectF(302f, 304f, 338f, 332f), 8f, 8f, p)
        p.color = colCyan
        drawCanvas.drawCircle(320f, 318f, 7f, p)
        strokeP.color = colOutline
        strokeP.strokeWidth = 3f
        drawCanvas.drawRoundRect(RectF(296f, 276f, 344f, 362f), 16f, 16f, strokeP)

        // Tile (3,2): Arm_L_Lower (Left Cyborg Forearm + Glowing Hand)
        p.color = colCyberMetal
        drawCanvas.drawRoundRect(RectF(426f, 276f, 470f, 360f), 14f, 14f, p)
        p.color = colCyan
        drawCanvas.drawRoundRect(RectF(434f, 326f, 462f, 342f), 6f, 6f, p)
        strokeP.color = colOutline
        strokeP.strokeWidth = 3f
        drawCanvas.drawRoundRect(RectF(426f, 276f, 470f, 360f), 14f, 14f, strokeP)

        // Tile (0,3): Arm_R_Upper (Organic/Suit Sleeve)
        p.color = colSuitDark
        drawCanvas.drawRoundRect(RectF(42f, 404f, 86f, 490f), 16f, 16f, p)
        strokeP.color = colSuitTrim
        strokeP.strokeWidth = 3f
        drawCanvas.drawRoundRect(RectF(42f, 404f, 86f, 490f), 16f, 16f, strokeP)

        // Tile (1,3): Arm_R_Lower (Skin forearm + dark glove)
        p.color = colSkin
        drawCanvas.drawRoundRect(RectF(172f, 404f, 212f, 486f), 14f, 14f, p)
        p.color = colSuitDark
        drawCanvas.drawRoundRect(RectF(172f, 456f, 212f, 488f), 12f, 12f, p)

        // Tile (2,3) Quad-Split:
        // Left half = Leg_L (Suit/Organic), Right half = Leg_R (Cyborg Titanium + Cyan!)
        p.color = colSuitDark
        drawCanvas.drawRoundRect(RectF(266f, 394f, 310f, 442f), 12f, 12f, p) // Leg_L_Upper
        p.color = colSuitTrim
        drawCanvas.drawRoundRect(RectF(266f, 454f, 310f, 502f), 12f, 12f, p) // Leg_L_Lower + boot

        p.color = colCyberMetal
        drawCanvas.drawRoundRect(RectF(328f, 394f, 372f, 442f), 12f, 12f, p) // Leg_R_Upper (Cyborg)
        p.color = colCyan
        drawCanvas.drawCircle(350f, 418f, 6f, p)
        p.color = colCyberMetal
        drawCanvas.drawRoundRect(RectF(328f, 454f, 372f, 502f), 12f, 12f, p) // Leg_R_Lower (Cyborg)
        p.color = colCyan
        drawCanvas.drawRect(334f, 482f, 366f, 490f, p)

        // Tile (3,3): Zzz_Prop
        val textP = Paint(Paint.ANTI_ALIAS_FLAG)
        textP.color = colCyan
        textP.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textP.textSize = 44f
        drawCanvas.drawText("Z", 412f, 486f, textP)
        textP.textSize = 32f
        drawCanvas.drawText("z", 446f, 458f, textP)
        textP.textSize = 24f
        drawCanvas.drawText("z", 470f, 434f, textP)

        return bmp
    }

    /**
     * Generates a lightweight portrait preview bitmap for the Companion Vault 2-column grid.
     */
    fun createBuiltInPreviewBitmap(sizePx: Int = 160): Bitmap {
        val dim = sizePx.coerceIn(72, 224)
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        val drawCanvas = Canvas(bmp)
        val s = dim / 160f

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.FILL
        p.color = 0xFF121216.toInt()
        drawCanvas.drawRect(0f, 0f, dim.toFloat(), dim.toFloat(), p)

        // Subtle cyan radial floor halo
        p.color = 0x264CE0FF
        drawCanvas.drawOval(RectF(26f * s, 118f * s, 134f * s, 146f * s), p)

        // Hair back
        p.color = 0xFF141C30.toInt()
        drawCanvas.drawRoundRect(RectF(42f * s, 20f * s, 118f * s, 102f * s), 34f * s, 34f * s, p)

        // Torso + Asymmetric Left Cyborg Arm + Right Cyborg Leg silhouette
        p.color = 0xFF1A2233.toInt()
        drawCanvas.drawRoundRect(RectF(58f * s, 88f * s, 102f * s, 126f * s), 12f * s, 12f * s, p)
        p.color = 0xFFB8C7DC.toInt()
        drawCanvas.drawRoundRect(RectF(44f * s, 90f * s, 58f * s, 122f * s), 6f * s, 6f * s, p) // Left cyborg arm
        drawCanvas.drawRoundRect(RectF(82f * s, 122f * s, 98f * s, 142f * s), 6f * s, 6f * s, p) // Right cyborg leg
        p.color = 0xFF2B354C.toInt()
        drawCanvas.drawRoundRect(RectF(102f * s, 90f * s, 114f * s, 120f * s), 6f * s, 6f * s, p) // Right arm
        drawCanvas.drawRoundRect(RectF(62f * s, 122f * s, 78f * s, 142f * s), 6f * s, 6f * s, p) // Left leg

        // Head
        p.color = 0xFFFFE4D6.toInt()
        drawCanvas.drawOval(RectF(48f * s, 28f * s, 112f * s, 90f * s), p)

        // Eyes
        p.color = 0xFF4CE0FF.toInt()
        drawCanvas.drawCircle(68f * s, 60f * s, 6.5f * s, p)
        drawCanvas.drawCircle(92f * s, 60f * s, 6.5f * s, p)
        p.color = Color.WHITE
        drawCanvas.drawCircle(66f * s, 58f * s, 2.2f * s, p)
        drawCanvas.drawCircle(90f * s, 58f * s, 2.2f * s, p)

        // Bangs + Cyan core dot
        p.color = 0xFF141C30.toInt()
        drawCanvas.drawArc(RectF(44f * s, 20f * s, 116f * s, 74f * s), 180f, 180f, true, p)
        p.color = 0xFF4CE0FF.toInt()
        drawCanvas.drawCircle(80f * s, 106f * s, 4.5f * s, p)
        drawCanvas.drawCircle(51f * s, 106f * s, 3.0f * s, p)

        return bmp
    }

    private fun drawEyePair(drawCanvas: Canvas, cx: Float, cy: Float, expr: Int, cyan: Int, dark: Int) {
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
        fillP.style = Paint.Style.FILL
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG)
        lineP.style = Paint.Style.STROKE
        lineP.strokeWidth = 5f
        lineP.strokeCap = Paint.Cap.ROUND

        val leftX = cx - 22f
        val rightX = cx + 22f

        when (expr) {
            CompanionEyeExpr.OPEN -> {
                drawOpenEye(drawCanvas, leftX, cy, cyan, dark, fillP)
                drawOpenEye(drawCanvas, rightX, cy, cyan, dark, fillP)
            }
            CompanionEyeExpr.BLINK -> {
                lineP.color = dark
                drawCanvas.drawArc(RectF(leftX - 13f, cy - 6f, leftX + 13f, cy + 10f), 10f, 160f, false, lineP)
                drawCanvas.drawArc(RectF(rightX - 13f, cy - 6f, rightX + 13f, cy + 10f), 10f, 160f, false, lineP)
            }
            CompanionEyeExpr.WINK -> {
                drawOpenEye(drawCanvas, leftX, cy, cyan, dark, fillP)
                lineP.color = dark
                drawCanvas.drawArc(RectF(rightX - 13f, cy - 8f, rightX + 13f, cy + 10f), 195f, 150f, false, lineP)
            }
            else -> {
                lineP.color = dark
                drawCanvas.drawLine(leftX - 12f, cy + 2f, leftX + 12f, cy + 2f, lineP)
                drawCanvas.drawLine(rightX - 12f, cy + 2f, rightX + 12f, cy + 2f, lineP)
            }
        }
    }

    private fun drawOpenEye(drawCanvas: Canvas, ex: Float, ey: Float, cyan: Int, dark: Int, fillP: Paint) {
        fillP.color = dark
        drawCanvas.drawOval(RectF(ex - 13f, ey - 15f, ex + 13f, ey + 15f), fillP)
        fillP.color = cyan
        drawCanvas.drawOval(RectF(ex - 9f, ey - 10f, ex + 9f, ey + 11f), fillP)
        fillP.color = Color.WHITE
        drawCanvas.drawCircle(ex - 4f, ey - 5f, 4f, fillP)
        drawCanvas.drawCircle(ex + 4f, ey + 4f, 2f, fillP)
    }

    private fun parseLocalizedDisplayName(root: JSONObject, fallbackName: String): Pair<String, String> {
        val nameObj = root.optJSONObject("displayName")
        if (nameObj != null) {
            val en = nameObj.optString("en", fallbackName).trim().ifEmpty { fallbackName }.take(40)
            val th = nameObj.optString("th", en).trim().ifEmpty { en }.take(40)
            return en to th
        }
        val plain = root.optString("displayName", fallbackName).trim().ifEmpty { fallbackName }.take(40)
        return plain to plain
    }

    private fun parseTrack1RigSpec(root: JSONObject): Track1RigSpec {
        val warnings = ArrayList<String>()
        val schemaVersion = root.optString("schemaVersion", "1.0.0").trim().ifEmpty { "1.0.0" }

        // 1. Parse partsUv (normalized [u0, v0, u1, v1]; skip metadata keys starting with '_')
        val partsUvMap = LinkedHashMap<String, FloatArray>()
        val partsUvObj = root.optJSONObject("partsUv")
        if (partsUvObj == null) {
            warnings.add("Missing partsUv object")
        } else {
            val keysIter = partsUvObj.keys()
            while (keysIter.hasNext()) {
                val partKey = keysIter.next()
                if (partKey.startsWith("_")) continue
                val entryObj = partsUvObj.optJSONObject(partKey)
                if (entryObj == null) {
                    warnings.add("partsUv.$partKey is not an object")
                    continue
                }
                val uvArr = entryObj.optJSONArray("uv")
                val parsedUv = readUvArray4(uvArr)
                if (parsedUv == null) {
                    warnings.add("partsUv.$partKey has invalid uv quad")
                    continue
                }
                partsUvMap[partKey] = parsedUv
            }
        }

        // 2. Parse bones[] (up to MAX_TRACK1_BONES)
        val bonesArr = root.optJSONArray("bones")
        val rawBones = ArrayList<RigBoneSpec>()
        val boneIndexById = LinkedHashMap<String, Int>()
        if (bonesArr == null || bonesArr.length() == 0) {
            warnings.add("Missing or empty bones array")
        } else {
            val count = bonesArr.length().coerceAtMost(MAX_TRACK1_BONES)
            if (bonesArr.length() > MAX_TRACK1_BONES) {
                warnings.add("bones array exceeded MAX_TRACK1_BONES=$MAX_TRACK1_BONES")
            }
            for (i in 0 until count) {
                val bObj = bonesArr.optJSONObject(i)
                if (bObj == null) {
                    warnings.add("bones[$i] is not an object")
                    continue
                }
                val bId = bObj.optString("id", "").trim()
                if (bId.isEmpty()) {
                    warnings.add("bones[$i] missing id")
                    continue
                }
                if (boneIndexById.containsKey(bId)) {
                    warnings.add("Duplicate bone id: $bId")
                    continue
                }
                val parentId = if (bObj.isNull("parent")) {
                    null
                } else {
                    bObj.optString("parent", "").trim().ifEmpty { null }
                }
                val partId = if (bObj.isNull("partId")) {
                    null
                } else {
                    bObj.optString("partId", "").trim().ifEmpty { null }
                }
                val swappableSlot = if (bObj.isNull("swappableSlot")) {
                    null
                } else {
                    bObj.optString("swappableSlot", "").trim().ifEmpty { null }
                }
                val localPos = readVec2(bObj.optJSONArray("localPos"), 0f, 0f)
                val pivot = readVec2(bObj.optJSONArray("pivot"), 0.5f, 0.5f)
                val boneSize = readVec2(bObj.optJSONArray("size"), 0f, 0f)
                val idx = rawBones.size
                boneIndexById[bId] = idx
                rawBones.add(
                    RigBoneSpec(
                        id = bId,
                        index = idx,
                        parentId = parentId,
                        parentIndex = -1,
                        localPosX = localPos[0].coerceIn(-2f, 2f),
                        localPosY = localPos[1].coerceIn(-2f, 2f),
                        pivotX = pivot[0].coerceIn(0f, 1f),
                        pivotY = pivot[1].coerceIn(0f, 1f),
                        widthNorm = boneSize[0].coerceIn(0f, 2f),
                        heightNorm = boneSize[1].coerceIn(0f, 2f),
                        partId = partId,
                        springBone = bObj.optBoolean("springBone", false),
                        swappableSlot = swappableSlot,
                        slotType = Track1SlotType.fromName(swappableSlot),
                        visibleByDefault = bObj.optBoolean("visibleByDefault", true),
                        role = Track1BoneRole.resolveRole(bId)
                    )
                )
            }
        }

        // Resolve parentIndex & validate partId references
        val bones = Array(rawBones.size) { idx ->
            val b = rawBones[idx]
            val pIdx = if (b.parentId == null) {
                -1
            } else {
                val found = boneIndexById[b.parentId]
                if (found == null) {
                    warnings.add("Bone '${b.id}' references unknown parent '${b.parentId}'")
                    -1
                } else {
                    found
                }
            }
            if (b.partId != null && !partsUvMap.containsKey(b.partId)) {
                warnings.add("Bone '${b.id}' references missing partsUv '${b.partId}'")
            }
            b.copy(parentIndex = pIdx)
        }

        val boneDefaultUv = Array<FloatArray?>(bones.size) { idx ->
            val pid = bones[idx].partId
            if (pid != null) partsUvMap[pid] else null
        }

        // Compute topological evalOrder so parents always evaluate before children
        val evalOrder = IntArray(bones.size)
        val placed = BooleanArray(bones.size)
        var evalCount = 0
        var progress = true
        while (evalCount < bones.size && progress) {
            progress = false
            for (i in bones.indices) {
                if (placed[i]) continue
                val pIdx = bones[i].parentIndex
                if (pIdx < 0 || placed[pIdx]) {
                    evalOrder[evalCount++] = i
                    placed[i] = true
                    progress = true
                }
            }
        }
        if (evalCount < bones.size) {
            warnings.add("Cyclic or unresolved parent chain detected in bones")
            for (i in bones.indices) {
                if (!placed[i]) {
                    evalOrder[evalCount++] = i
                }
            }
        }

        // 3. Parse springBones[]
        val springMap = LinkedHashMap<String, RigSpringBoneSpec>()
        val springArr = root.optJSONArray("springBones")
        if (springArr != null) {
            for (i in 0 until springArr.length()) {
                val sObj = springArr.optJSONObject(i) ?: continue
                val boneId = sObj.optString("boneId", "").trim()
                if (boneId.isEmpty() || !boneIndexById.containsKey(boneId)) {
                    warnings.add("springBones[$i] references unknown boneId '$boneId'")
                    continue
                }
                springMap[boneId] = RigSpringBoneSpec(
                    boneId = boneId,
                    stiffness = readClampedFloat(sObj, "stiffness", 120f, 10f, 600f),
                    damping = readClampedFloat(sObj, "damping", 12f, 0f, 100f),
                    maxAngleDeg = readClampedFloat(sObj, "maxAngleDeg", 24f, 1f, 75f),
                    gravityBias = readClampedFloat(sObj, "gravityBias", 0.12f, -1f, 1f)
                )
            }
        }

        // 4. Parse drawOrder.{facingRight, facingLeft}
        val drawOrderObj = root.optJSONObject("drawOrder")
        val rightOrder = parseDrawOrderArray(
            drawOrderObj?.optJSONArray("facingRight"),
            boneIndexById,
            "drawOrder.facingRight",
            warnings
        )
        val leftOrder = parseDrawOrderArray(
            drawOrderObj?.optJSONArray("facingLeft"),
            boneIndexById,
            "drawOrder.facingLeft",
            warnings
        )

        // 5. Parse expressions.{IDLE, BLINK, WALK, SIT, SLEEP, DRAG, FALL, TAP_REACT}
        val exprMap = LinkedHashMap<String, RigExpressionSpec>()
        val exprEyesUv = arrayOfNulls<FloatArray>(Track1ExpressionIndex.EXPR_COUNT)
        val exprMouthUv = arrayOfNulls<FloatArray>(Track1ExpressionIndex.EXPR_COUNT)
        val exprPropUv = arrayOfNulls<FloatArray>(Track1ExpressionIndex.EXPR_COUNT)
        val exprRoot = root.optJSONObject("expressions")
        if (exprRoot != null) {
            for (eIdx in 0 until Track1ExpressionIndex.EXPR_COUNT) {
                val exprKey = Track1ExpressionIndex.keyForIndex(eIdx)
                val eObj = exprRoot.optJSONObject(exprKey) ?: continue
                val eyesPart = if (eObj.isNull("eyes")) null else eObj.optString("eyes", "").trim().ifEmpty { null }
                val mouthPart = if (eObj.isNull("mouth")) null else eObj.optString("mouth", "").trim().ifEmpty { null }
                val propPart = if (eObj.isNull("prop")) null else eObj.optString("prop", "").trim().ifEmpty { null }

                if (eyesPart != null && !partsUvMap.containsKey(eyesPart)) {
                    warnings.add("expressions.$exprKey.eyes references missing partsUv '$eyesPart'")
                }
                if (mouthPart != null && !partsUvMap.containsKey(mouthPart)) {
                    warnings.add("expressions.$exprKey.mouth references missing partsUv '$mouthPart'")
                }
                if (propPart != null && !partsUvMap.containsKey(propPart)) {
                    warnings.add("expressions.$exprKey.prop references missing partsUv '$propPart'")
                }

                exprMap[exprKey] = RigExpressionSpec(eyesPart, mouthPart, propPart)
                exprEyesUv[eIdx] = if (eyesPart != null) partsUvMap[eyesPart] else null
                exprMouthUv[eIdx] = if (mouthPart != null) partsUvMap[mouthPart] else null
                exprPropUv[eIdx] = if (propPart != null) partsUvMap[propPart] else null
            }
        }

        val boneDefaultAspectRatio = FloatArray(bones.size) { idx ->
            computeUvAspectRatio(boneDefaultUv[idx])
        }
        val exprMouthAspectRatio = FloatArray(Track1ExpressionIndex.EXPR_COUNT) { idx ->
            computeUvAspectRatio(exprMouthUv[idx])
        }
        val exprPropAspectRatio = FloatArray(Track1ExpressionIndex.EXPR_COUNT) { idx ->
            computeUvAspectRatio(exprPropUv[idx])
        }

        return Track1RigSpec(
            schemaVersion = schemaVersion,
            bones = bones,
            evalOrder = evalOrder,
            boneIndexById = boneIndexById,
            boneDefaultUv = boneDefaultUv,
            partsUv = partsUvMap,
            springBones = springMap,
            drawOrderFacingRight = rightOrder,
            drawOrderFacingLeft = leftOrder,
            expressions = exprMap,
            exprEyesUv = exprEyesUv,
            exprMouthUv = exprMouthUv,
            exprPropUv = exprPropUv,
            parseWarnings = warnings,
            boneDefaultAspectRatio = boneDefaultAspectRatio,
            exprMouthAspectRatio = exprMouthAspectRatio,
            exprPropAspectRatio = exprPropAspectRatio
        )
    }

    /**
     * Computes `uvWidth / uvHeight` once during manifest parse so the render thread stays Zero-GC.
     */
    fun computeUvAspectRatio(uv: FloatArray?): Float {
        if (uv == null || uv.size < 4) return 0f
        val uvW = uv[2] - uv[0]
        val uvH = uv[3] - uv[1]
        if (!uvW.isFinite() || !uvH.isFinite() || uvW <= 0f || uvH <= 0f) return 0f
        val ratio = uvW / uvH
        return if (ratio.isFinite() && ratio > 0f) ratio else 0f
    }

    private fun parseDrawOrderArray(
        arr: JSONArray?,
        boneIndexById: Map<String, Int>,
        label: String,
        warnings: MutableList<String>
    ): IntArray {
        if (arr == null || arr.length() == 0) {
            warnings.add("Missing or empty $label")
            return IntArray(0)
        }
        val resolved = ArrayList<Int>(arr.length())
        for (i in 0 until arr.length()) {
            val boneId = arr.optString(i, "").trim()
            val idx = boneIndexById[boneId]
            if (idx == null) {
                warnings.add("$label[$i] references unknown bone '$boneId'")
            } else {
                resolved.add(idx)
            }
        }
        return IntArray(resolved.size) { k -> resolved[k] }
    }

    private fun readVec2(arr: JSONArray?, defX: Float, defY: Float): FloatArray {
        if (arr == null || arr.length() < 2) return floatArrayOf(defX, defY)
        val x = arr.optDouble(0, defX.toDouble()).toFloat()
        val y = arr.optDouble(1, defY.toDouble()).toFloat()
        return floatArrayOf(
            if (x.isFinite()) x else defX,
            if (y.isFinite()) y else defY
        )
    }

    private fun readUvArray4(arr: JSONArray?): FloatArray? {
        if (arr == null || arr.length() < 4) return null
        val u0 = arr.optDouble(0, Double.NaN).toFloat()
        val v0 = arr.optDouble(1, Double.NaN).toFloat()
        val u1 = arr.optDouble(2, Double.NaN).toFloat()
        val v1 = arr.optDouble(3, Double.NaN).toFloat()
        if (!u0.isFinite() || !v0.isFinite() || !u1.isFinite() || !v1.isFinite()) return null
        if (u0 < 0f || v0 < 0f || u1 > 1f || v1 > 1f || u1 <= u0 || v1 <= v0) return null
        return floatArrayOf(u0, v0, u1, v1)
    }

    private fun decodeSafeBitmap(file: File, maxDimPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return null
            var sample = 1
            while ((srcW / sample) > maxDimPx || (srcH / sample) > maxDimPx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSafeAssetBitmap(context: Context, assetPath: String, maxDimPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            context.assets.open(assetPath).use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return null
            var sample = 1
            while ((srcW / sample) > maxDimPx || (srcH / sample) > maxDimPx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888
            context.assets.open(assetPath).use { input ->
                BitmapFactory.decodeStream(input, null, opts)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readClampedFloat(obj: JSONObject, key: String, fallback: Float, minVal: Float, maxVal: Float): Float {
        if (!obj.has(key)) return fallback
        val raw = obj.optDouble(key, fallback.toDouble()).toFloat()
        return if (raw.isFinite()) raw.coerceIn(minVal, maxVal) else fallback
    }

    private fun readUvQuad(obj: JSONObject?, fallback: FloatArray): FloatArray {
        if (obj == null) return fallback
        return floatArrayOf(
            readClampedFloat(obj, "u0", fallback[0], 0f, 1f),
            readClampedFloat(obj, "v0", fallback[1], 0f, 1f),
            readClampedFloat(obj, "u1", fallback[2], 0f, 1f),
            readClampedFloat(obj, "v1", fallback[3], 0f, 1f)
        )
    }
}
// EOF_VERIFIED: RigAtlasLoader.kt
