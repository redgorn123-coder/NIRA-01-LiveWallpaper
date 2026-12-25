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
import org.json.JSONObject
import java.io.File

/**
 * Per-part quad geometry and normalized atlas UV coordinates.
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
 * Parsed companion rig manifest (`rig_companion.json`) with 16 canonical parts and 4 eye expression UVs.
 */
class CompanionRigManifest(
    val companionId: String,
    val displayName: String,
    val isBuiltIn: Boolean,
    val parts: Array<RigPartQuadSpec>,
    val eyeUvOpen: FloatArray,
    val eyeUvBlink: FloatArray,
    val eyeUvWink: FloatArray,
    val eyeUvSleep: FloatArray
) {
    fun resolveEyeUv(eyeExpr: Int): FloatArray = when (eyeExpr) {
        CompanionEyeExpr.BLINK -> eyeUvBlink
        CompanionEyeExpr.WINK -> eyeUvWink
        CompanionEyeExpr.SLEEP -> eyeUvSleep
        else -> eyeUvOpen
    }
}

/**
 * Loaded manifest + ARGB_8888 atlas bitmap ready for immediate GL upload & recycle.
 */
data class LoadedCompanionBundle(
    val manifest: CompanionRigManifest,
    val atlasBitmap: Bitmap,
    val usedExternalAtlas: Boolean
)

/**
 * Secure Companion Rig Manifest & Atlas Loader (Queue 5B • V3.6.1 / VC 32).
 *
 * Security & Memory Contract:
 * - Strict canonical path confinement under `nira_vault/companions/<companionId>/`.
 * - Strict ID validation (`^[a-z0-9][a-z0-9_-]{0,47}$`) and extension allowlist
 *   (`.webp`, `.png`, `.json` ONLY — rejects `..`, `.dex`, `.so`, `.apk`, symlinks, oversized files).
 * - Built-in programmatic vector fallback atlas + default `nira_chibi_01` rig manifest so NIRA 01 Chibi
 *   renders cleanly right away before any external `parts_atlas.webp` is added.
 * - UI preview loader reads ONLY lightweight `preview.webp` (downsampled) or generates a lightweight
 *   160px portrait preview — never loads the full rig atlas into UI memory.
 */
object RigAtlasLoader {
    const val BUILTIN_COMPANION_ID = "nira_chibi_01"
    const val BUILTIN_DISPLAY_NAME = "NIRA 01 Chibi"
    const val FILE_RIG_MANIFEST = "rig_companion.json"
    const val FILE_PARTS_ATLAS_WEBP = "parts_atlas.webp"
    const val FILE_PARTS_ATLAS_PNG = "parts_atlas.png"
    const val FILE_PREVIEW_WEBP = "preview.webp"
    const val FILE_PREVIEW_PNG = "preview.png"

    const val MAX_MANIFEST_BYTES = 256L * 1024L
    const val MAX_ATLAS_BYTES = 8L * 1024L * 1024L
    private const val FALLBACK_ATLAS_SIZE = 512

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
        val lower = trimmed.lowercase()
        for (ext in ALLOWED_EXTENSIONS) {
            if (lower.endsWith(ext) && lower.length > ext.length) {
                return true
            }
        }
        return false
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
            val parsedId = root.optString("id", fallbackId).trim().takeIf { isValidCompanionId(it) } ?: fallbackId
            val displayName = root.optString("displayName", base.displayName).trim().ifEmpty { base.displayName }.take(40)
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
                displayName = displayName,
                isBuiltIn = isBuiltIn || parsedId == BUILTIN_COMPANION_ID,
                parts = partsCopy,
                eyeUvOpen = openUv,
                eyeUvBlink = blinkUv,
                eyeUvWink = winkUv,
                eyeUvSleep = sleepUv
            )
        } catch (_: Throwable) {
            base
        }
    }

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

    fun loadCompanionBundle(context: Context, companionId: String): LoadedCompanionBundle {
        val vaultRoot = PatchAssetResolver.getVaultRootDir(context)
        val safeId = if (isValidCompanionId(companionId)) companionId.trim() else BUILTIN_COMPANION_ID
        val manifest = loadManifestFromVault(vaultRoot, safeId)

        val atlasFile = resolveConfinedCompanionFile(vaultRoot, safeId, FILE_PARTS_ATLAS_WEBP, MAX_ATLAS_BYTES)
            ?: resolveConfinedCompanionFile(vaultRoot, safeId, FILE_PARTS_ATLAS_PNG, MAX_ATLAS_BYTES)
        if (atlasFile != null) {
            val decoded = decodeSafeBitmap(atlasFile, maxDimPx = 1024)
            if (decoded != null) {
                return LoadedCompanionBundle(
                    manifest = manifest,
                    atlasBitmap = decoded,
                    usedExternalAtlas = true
                )
            }
        }
        val fallbackBmp = createBuiltInNiraChibiAtlasBitmap()
        return LoadedCompanionBundle(
            manifest = defaultNiraChibiManifest(companionId = safeId, isBuiltIn = (safeId == BUILTIN_COMPANION_ID)),
            atlasBitmap = fallbackBmp,
            usedExternalAtlas = false
        )
    }

    /**
     * Loads ONLY a lightweight UI preview thumbnail (`preview.webp` / `preview.png` downsampled <= 200px,
     * or a crisp built-in 160px chibi portrait). NEVER decodes `parts_atlas.webp` in the UI thread.
     */
    fun loadPreviewBitmap(context: Context, companionId: String, targetSizePx: Int = 160): Bitmap {
        val safeDim = targetSizePx.coerceIn(72, 224)
        val vaultRoot = PatchAssetResolver.getVaultRootDir(context)
        if (isValidCompanionId(companionId)) {
            val previewFile = resolveConfinedCompanionFile(vaultRoot, companionId, FILE_PREVIEW_WEBP, 2L * 1024L * 1024L)
                ?: resolveConfinedCompanionFile(vaultRoot, companionId, FILE_PREVIEW_PNG, 2L * 1024L * 1024L)
            if (previewFile != null) {
                val decoded = decodeSafeBitmap(previewFile, maxDimPx = safeDim)
                if (decoded != null) return decoded
            }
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
