package com.nira.livewallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

/**
 * Queue 4A Local-Only Custom Studio Theme Pack Store (V3.5.8 / VC 29 — Tier B Protected Vault).
 *
 * - Stores user-created 4-in-1 photo themes strictly on-device inside
 *   `filesDir/nira_vault/custom_studio/<customId>/` (NEVER uploaded, NEVER shared, NEVER synced
 *   to Cloud Firestore, NEVER evicted by `SmartCacheCleaner` or deleted by R2 pack uninstalls).
 * - Atomic staging-to-swap persistence via `filesDir/custom_studio_staging/<customId>/`.
 * - Self-contained canonical-path confinement (keeps external OTA `PatchSecurityValidator` closed
 *   to `custom_studio/` so remote patches can NEVER overwrite private user creations).
 * - Pure-JVM testable filesystem APIs taking explicit `vaultRoot` & `stagingRoot`.
 */
object CustomStudioThemeStore {

    const val VAULT_SLOT_DIR = "custom_studio"
    const val ID_PREFIX = "custom_studio_"
    const val SKU_FREE_CUSTOM_STUDIO = "free_custom_studio"

    const val FILE_MANIFEST = "theme_set.json"
    const val FILE_LOCK_BG = "lock_bg.png"
    const val FILE_HOME_BLUR = "home_bg_blur.png"
    const val FILE_CUTOUT_FG = "cutout_fg.png"
    const val FILE_THUMB_WEBP = "thumb.webp"
    const val FILE_VIDEO_BG = "video_bg.mp4"
    const val FILE_POSTER_WEBP = "poster.webp"

    val ALLOWED_STUDIO_FILES: Set<String> = setOf(
        FILE_MANIFEST,
        FILE_LOCK_BG,
        FILE_HOME_BLUR,
        FILE_CUTOUT_FG,
        FILE_THUMB_WEBP,
        FILE_VIDEO_BG,
        FILE_POSTER_WEBP
    )

    private val CUSTOM_ID_REGEX = Regex("^custom_studio_[a-z0-9_]{4,40}$")

    data class CustomStudioPackRecord(
        val customId: String,
        val manifest: ThemeSetManifest,
        val hasCutout: Boolean,
        val createdAtMs: Long,
        val totalBytes: Long = 0L,
        val mixerState: StudioLayerMixerSpec.MixerState = StudioLayerMixerSpec.defaultForPhotoPack(hasCutout)
    ) {
        val hasVideoBackground: Boolean
            get() = mixerState.hasVideoBackground()

        val hasProceduralBackground: Boolean
            get() = mixerState.hasProceduralBackground()
    }

    data class SavePackResult(
        val success: Boolean,
        val record: CustomStudioPackRecord?,
        val statusCode: String,
        val messageEn: String,
        val messageTh: String
    ) {
        fun localizedMessage(preferThai: Boolean): String = if (preferThai) messageTh else messageEn
    }

    fun isCustomStudioThemeId(themeId: String?): Boolean {
        val clean = themeId?.trim().orEmpty()
        if (clean.isEmpty()) return false
        return CUSTOM_ID_REGEX.matches(clean)
    }

    fun generateNewCustomId(nowMs: Long = System.currentTimeMillis()): String {
        val rand = UUID.randomUUID().toString().replace("-", "").take(6).lowercase(Locale.US)
        val ts = (nowMs / 1000L).coerceAtLeast(1L)
        return "${ID_PREFIX}${ts}_${rand}"
    }

    fun sanitizeDisplayName(rawName: String?, fallback: String = "My Custom Theme"): String {
        val cleaned = rawName.orEmpty()
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
            .take(36)
        return cleaned.ifEmpty { fallback }
    }

    fun resolveCustomStudioRoot(vaultRoot: File): File = File(vaultRoot, VAULT_SLOT_DIR)

    fun resolveConfinedPackDir(vaultRoot: File, customId: String): File? {
        if (!isCustomStudioThemeId(customId)) return null
        return try {
            val baseCanonical = resolveCustomStudioRoot(vaultRoot).canonicalFile
            val candidate = File(baseCanonical, customId).canonicalFile
            val prefix = baseCanonical.path + File.separator
            if (candidate.path.startsWith(prefix)) candidate else null
        } catch (_: Throwable) {
            null
        }
    }

    fun resolveConfinedAssetFile(vaultRoot: File, customId: String, fileName: String): File? {
        if (fileName !in ALLOWED_STUDIO_FILES) return null
        val packDir = resolveConfinedPackDir(vaultRoot, customId) ?: return null
        return try {
            val dirCanonical = packDir.canonicalFile
            val candidate = File(dirCanonical, fileName).canonicalFile
            val prefix = dirCanonical.path + File.separator
            if (candidate.path.startsWith(prefix)) candidate else null
        } catch (_: Throwable) {
            null
        }
    }

    fun buildCustomManifest(
        customId: String,
        displayName: String,
        palette: StudioPaletteExtractor.ExtractedStudioPalette,
        hasCutout: Boolean,
        iconShape: String = "SQUIRCLE",
        mixerState: StudioLayerMixerSpec.MixerState? = null
    ): ThemeSetManifest {
        val safeName = sanitizeDisplayName(displayName)
        val effectiveMixer = (mixerState ?: StudioLayerMixerSpec.defaultForPhotoPack(hasCutout)).sanitized()
        val effectiveHasCutout = hasCutout || (effectiveMixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CUSTOM_CUTOUT)
        val defaultClockMode = if (mixerState != null) {
            effectiveMixer.depthClockMode
        } else if (effectiveHasCutout) {
            ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK
        } else {
            ThemeSetManifest.CLOCK_MODE_SMART_FIT
        }
        val bgAssetName = if (effectiveMixer.hasVideoBackground()) FILE_POSTER_WEBP else FILE_LOCK_BG
        val liveFxTag = when (effectiveMixer.backgroundType) {
            StudioLayerMixerSpec.BG_VIDEO_LOOP -> "CUSTOM_VIDEO_LOOP"
            StudioLayerMixerSpec.BG_PROCEDURAL_GLSL -> "CUSTOM_PROCEDURAL_GLSL"
            else -> "CUSTOM_PHOTO_CLEAN"
        }
        val subtitleTh = when (effectiveMixer.backgroundType) {
            StudioLayerMixerSpec.BG_VIDEO_LOOP -> "ธีมวิดีโอสร้างเอง Local-Only • 9:16 + พรีเบลอ Home 16px (0% ดรอปแสง)"
            StudioLayerMixerSpec.BG_PROCEDURAL_GLSL -> "ธีม GLSL สร้างเอง Local-Only • 0 Samplers + มิกซ์ 6 เลเยอร์"
            else -> if (effectiveHasCutout) {
                "ธีมสร้างเอง Local-Only • ตัดพื้นหลัง AI + Depth Clock + พรีเบลอ 16px"
            } else {
                "ธีมสร้างเอง Local-Only • ภาพ 9:16 + พรีเบลอ Home 16px (ไม่ดรอปแสง)"
            }
        }
        val tags = when (effectiveMixer.backgroundType) {
            StudioLayerMixerSpec.BG_VIDEO_LOOP -> listOf("My Studio", "Custom Video", "4-in-1")
            StudioLayerMixerSpec.BG_PROCEDURAL_GLSL -> listOf("My Studio", "Custom GLSL", "4-in-1")
            else -> if (effectiveHasCutout) listOf("My Studio", "AI Cutout", "4-in-1") else listOf("My Studio", "9:16", "4-in-1")
        }
        val linkedMode = if (effectiveMixer.hasVideoBackground()) {
            WallpaperPrefs.THEME_USER_VIDEO
        } else {
            WallpaperPrefs.THEME_25D_CYBERLAB
        }
        val showChar = effectiveMixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
        return ThemeSetManifest(
            themeId = customId,
            name = safeName,
            subtitleTh = subtitleTh,
            sharedTokens = palette.sharedTokens,
            category = ThemeSetManifest.CAT_PACK_4IN1,
            tags = tags,
            rating = 5.0f,
            isFeatured = false,
            pricing = ThemePricingSpec(
                skuId = SKU_FREE_CUSTOM_STUDIO,
                isProIncluded = true,
                priceThb = 0
            ),
            lockScreen = ThemeLockScreenSpec(
                bgAsset = bgAssetName,
                fgCutoutAsset = if (effectiveHasCutout) FILE_CUTOUT_FG else "",
                liveFx = liveFxTag,
                clockModeDefault = defaultClockMode,
                chargingFx = "BOTTOM_ENERGY_RING"
            ),
            homeScreen = ThemeHomeScreenSpec(
                transitionMs = 350,
                blurRadius = StudioPhotoPipeline.DEFAULT_HOME_BLUR_RADIUS,
                dimOverlayAlpha = 0.0f,
                subjectScale = 0.92f,
                liveFxIntensity = 0.35f
            ),
            widgetSet = ThemeWidgetSetSpec(
                style = "GLASS_FROSTED",
                useSharedTokens = true,
                layouts = listOf("CLOCK_WEATHER_MUSIC_4x2", "MINIMAL_CLOCK_2x2")
            ),
            iconSet = ThemeIconSetSpec(
                shape = iconShape,
                useSharedTokens = true,
                glyphStyle = "OUTLINE_WHITE"
            ),
            linkedEngineMode = linkedMode,
            linkedThemeCatalogId = customId,
            proceduralBgTopArgb = palette.bgTopArgb,
            proceduralBgBottomArgb = palette.bgBottomArgb,
            showCharacterOnStage = showChar
        )
    }

    fun serializeThemeSetJson(
        manifest: ThemeSetManifest,
        hasCutout: Boolean,
        createdAtMs: Long,
        mixerState: StudioLayerMixerSpec.MixerState? = null
    ): String {
        val effectiveMixer = (mixerState ?: StudioLayerMixerSpec.defaultForPhotoPack(hasCutout)).sanitized()
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("themeId", manifest.themeId)
        root.put("name", manifest.name)
        root.put("category", manifest.category)

        val stObj = JSONObject()
        stObj.put("fontFamily", manifest.sharedTokens.fontFamily)
        stObj.put("primaryColor", manifest.sharedTokens.primaryColorHex)
        stObj.put("accentColor", manifest.sharedTokens.accentColorHex)
        stObj.put("surfaceGlass", manifest.sharedTokens.surfaceGlassCss)
        stObj.put("borderStroke", manifest.sharedTokens.borderStrokeCss)
        stObj.put("textPrimary", manifest.sharedTokens.textPrimaryHex)
        root.put("sharedTokens", stObj)

        val prObj = JSONObject()
        prObj.put("skuId", SKU_FREE_CUSTOM_STUDIO)
        prObj.put("isProIncluded", true)
        prObj.put("priceThb", 0)
        root.put("pricing", prObj)

        val lsObj = JSONObject()
        lsObj.put("bgAsset", manifest.lockScreen.bgAsset)
        lsObj.put("fgCutoutAsset", if (hasCutout) FILE_CUTOUT_FG else "")
        lsObj.put("liveFx", manifest.lockScreen.liveFx)
        lsObj.put("clockModeDefault", manifest.lockScreen.clockModeDefault)
        lsObj.put("chargingFx", manifest.lockScreen.chargingFx)
        root.put("lockScreen", lsObj)

        val hsObj = JSONObject()
        hsObj.put("transitionMs", manifest.homeScreen.transitionMs)
        hsObj.put("blurRadius", manifest.homeScreen.blurRadius)
        hsObj.put("dimOverlayAlpha", manifest.homeScreen.dimOverlayAlpha.toDouble())
        hsObj.put("subjectScale", manifest.homeScreen.subjectScale.toDouble())
        hsObj.put("liveFxIntensity", manifest.homeScreen.liveFxIntensity.toDouble())
        root.put("homeScreen", hsObj)

        val wsObj = JSONObject()
        wsObj.put("style", manifest.widgetSet.style)
        wsObj.put("useSharedTokens", manifest.widgetSet.useSharedTokens)
        val layoutsArr = JSONArray()
        for (l in manifest.widgetSet.layouts) layoutsArr.put(l)
        wsObj.put("layouts", layoutsArr)
        root.put("widgetSet", wsObj)

        val isObj = JSONObject()
        isObj.put("shape", manifest.iconSet.shape)
        isObj.put("useSharedTokens", manifest.iconSet.useSharedTokens)
        isObj.put("glyphStyle", manifest.iconSet.glyphStyle)
        root.put("iconSet", isObj)

        val metaObj = JSONObject()
        metaObj.put("localOnly", true)
        metaObj.put("hasCutout", hasCutout)
        metaObj.put("createdAtMs", createdAtMs)
        metaObj.put("bgTopHex", StudioPaletteExtractor.formatHex6(manifest.proceduralBgTopArgb))
        metaObj.put("bgBottomHex", StudioPaletteExtractor.formatHex6(manifest.proceduralBgBottomArgb))
        metaObj.put("backgroundType", effectiveMixer.backgroundType)
        root.put("studioMeta", metaObj)

        root.put("studioMixer", effectiveMixer.toJsonObject())

        return root.toString(2)
    }

    fun parseCustomThemeSetJson(
        rawJson: String?,
        expectedCustomId: String,
        totalBytes: Long = 0L
    ): CustomStudioPackRecord? {
        if (rawJson.isNullOrBlank() || !isCustomStudioThemeId(expectedCustomId)) return null
        return try {
            val root = JSONObject(rawJson)
            val meta = root.optJSONObject("studioMeta")
            val hasCutout = meta?.optBoolean("hasCutout", false)
                ?: root.optJSONObject("lockScreen")?.optString("fgCutoutAsset", "")?.isNotBlank()
                ?: false
            val createdAtMs = meta?.optLong("createdAtMs", 0L) ?: 0L
            val bgTopHex = meta?.optString("bgTopHex", "#0A192F").orEmpty().ifBlank { "#0A192F" }
            val bgBottomHex = meta?.optString("bgBottomHex", "#040812").orEmpty().ifBlank { "#040812" }
            val bgTopRgb = parseHexRgbSafe(bgTopHex, 0x0A192F)
            val bgBottomRgb = parseHexRgbSafe(bgBottomHex, 0x040812)

            val mixerFallback = StudioLayerMixerSpec.defaultForPhotoPack(hasCutout)
            val parsedMixer = StudioLayerMixerSpec.fromJsonObject(root.optJSONObject("studioMixer"), mixerFallback)
            val linkedMode = if (parsedMixer.hasVideoBackground()) {
                WallpaperPrefs.THEME_USER_VIDEO
            } else {
                WallpaperPrefs.THEME_25D_CYBERLAB
            }
            val showChar = parsedMixer.subjectMode == StudioLayerMixerSpec.SUBJECT_CHARACTER_25D
            val tags = when (parsedMixer.backgroundType) {
                StudioLayerMixerSpec.BG_VIDEO_LOOP -> listOf("My Studio", "Custom Video", "4-in-1")
                StudioLayerMixerSpec.BG_PROCEDURAL_GLSL -> listOf("My Studio", "Custom GLSL", "4-in-1")
                else -> if (hasCutout) listOf("My Studio", "AI Cutout", "4-in-1") else listOf("My Studio", "9:16", "4-in-1")
            }

            val defaultBase = ThemeSetManifest.flagshipCyberAiSet01().copy(
                themeId = expectedCustomId,
                name = "My Custom Theme",
                pricing = ThemePricingSpec(skuId = SKU_FREE_CUSTOM_STUDIO, isProIncluded = true, priceThb = 0),
                linkedEngineMode = linkedMode,
                linkedThemeCatalogId = expectedCustomId,
                proceduralBgTopArgb = (0xFF shl 24) or bgTopRgb,
                proceduralBgBottomArgb = (0xFF shl 24) or bgBottomRgb,
                showCharacterOnStage = showChar
            )
            val parsed = ThemeSetManifest.parseJsonSafe(rawJson, defaultBase).copy(
                themeId = expectedCustomId,
                pricing = ThemePricingSpec(skuId = SKU_FREE_CUSTOM_STUDIO, isProIncluded = true, priceThb = 0),
                linkedEngineMode = linkedMode,
                linkedThemeCatalogId = expectedCustomId,
                proceduralBgTopArgb = (0xFF shl 24) or bgTopRgb,
                proceduralBgBottomArgb = (0xFF shl 24) or bgBottomRgb,
                showCharacterOnStage = showChar,
                tags = tags
            )
            CustomStudioPackRecord(
                customId = expectedCustomId,
                manifest = parsed,
                hasCutout = hasCutout,
                createdAtMs = createdAtMs,
                totalBytes = totalBytes,
                mixerState = parsedMixer
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Pure-JVM atomic staging-to-swap pack writer (Queue 4A compatible overload).
     */
    fun savePackAtomic(
        vaultRoot: File,
        stagingRoot: File,
        manifest: ThemeSetManifest,
        hasCutout: Boolean,
        createdAtMs: Long,
        lockBgBytes: ByteArray,
        homeBlurBytes: ByteArray,
        cutoutFgBytes: ByteArray?,
        thumbBytes: ByteArray?
    ): SavePackResult {
        return saveMixedPackAtomic(
            vaultRoot = vaultRoot,
            stagingRoot = stagingRoot,
            manifest = manifest,
            mixerState = StudioLayerMixerSpec.defaultForPhotoPack(hasCutout),
            hasCutout = hasCutout,
            createdAtMs = createdAtMs,
            lockBgBytes = lockBgBytes,
            homeBlurBytes = homeBlurBytes,
            cutoutFgBytes = cutoutFgBytes,
            thumbBytes = thumbBytes,
            posterWebpBytes = null,
            sourceVideoFile = null,
            videoBytes = null
        )
    }

    /**
     * Queue 4B Unified Atomic Staging-to-Swap Writer for Photo, Procedural GLSL, and Video 6-Layer Mixer packs:
     * 1. Validates ID, path confinement, and strict max-1-video-at-Layer-1 invariant.
     * 2. Stages files into `stagingRoot/<customId>/` and validates `theme_set.json` parses cleanly.
     * 3. Swaps atomically into `vaultRoot/custom_studio/<customId>/` with backup rollback on failure.
     * 4. Cleans staging unconditionally in `finally`.
     */
    fun saveMixedPackAtomic(
        vaultRoot: File,
        stagingRoot: File,
        manifest: ThemeSetManifest,
        mixerState: StudioLayerMixerSpec.MixerState,
        hasCutout: Boolean,
        createdAtMs: Long,
        lockBgBytes: ByteArray,
        homeBlurBytes: ByteArray,
        cutoutFgBytes: ByteArray? = null,
        thumbBytes: ByteArray? = null,
        posterWebpBytes: ByteArray? = null,
        sourceVideoFile: File? = null,
        videoBytes: ByteArray? = null
    ): SavePackResult {
        val customId = manifest.themeId.trim()
        if (!isCustomStudioThemeId(customId)) {
            return SavePackResult(
                success = false,
                record = null,
                statusCode = "INVALID_CUSTOM_ID",
                messageEn = "Invalid Studio pack ID.",
                messageTh = "รหัสธีม Studio ไม่ถูกต้อง"
            )
        }
        val cleanMixer = mixerState.sanitized()
        if (!StudioLayerMixerSpec.validateLayer1OnlyVideoInvariant(cleanMixer)) {
            return SavePackResult(
                success = false,
                record = null,
                statusCode = "MIXER_VIDEO_INVARIANT_VIOLATION",
                messageEn = "Only 1 video layer is permitted at Layer 1.",
                messageTh = "อนุญาตให้มีเลเยอร์วิดีโอได้สูงสุด 1 ชั้นที่ Layer 1 เท่านั้น"
            )
        }
        if (lockBgBytes.isEmpty() || homeBlurBytes.isEmpty()) {
            return SavePackResult(
                success = false,
                record = null,
                statusCode = "EMPTY_IMAGE_BYTES",
                messageEn = "Missing processed wallpaper image.",
                messageTh = "ไม่พบไฟล์ภาพวอลเปเปอร์ที่ประมวลผลแล้ว"
            )
        }
        if (cleanMixer.hasVideoBackground()) {
            val hasVideoFile = sourceVideoFile != null && sourceVideoFile.isFile && sourceVideoFile.length() > 0L
            val hasVideoBytes = videoBytes != null && videoBytes.isNotEmpty()
            if (!hasVideoFile && !hasVideoBytes) {
                return SavePackResult(
                    success = false,
                    record = null,
                    statusCode = "EMPTY_VIDEO_BYTES",
                    messageEn = "Missing processed custom video clip.",
                    messageTh = "ไม่พบไฟล์วิดีโอที่แปลงเสร็จแล้ว"
                )
            }
        }

        val targetDir = resolveConfinedPackDir(vaultRoot, customId)
            ?: return SavePackResult(false, null, "PATH_CONFINEMENT_DENIED", "Unsafe pack path.", "เส้นทางบันทึกไม่ปลอดภัย")
        val stageDir = File(stagingRoot, customId)
        val backupDir = File(stagingRoot, "${customId}_bak")
        val effectiveHasCutout = hasCutout && cutoutFgBytes != null && cutoutFgBytes.isNotEmpty()

        try {
            if (stageDir.exists()) stageDir.deleteRecursively()
            if (backupDir.exists()) backupDir.deleteRecursively()
            if (!stageDir.mkdirs()) {
                return SavePackResult(false, null, "STAGE_MKDIR_FAILED", "Could not create staging directory.", "ไม่สามารถสร้างโฟลเดอร์ชั่วคราวได้")
            }

            val jsonText = serializeThemeSetJson(manifest, effectiveHasCutout, createdAtMs, cleanMixer)
            val verifiedRecord = parseCustomThemeSetJson(jsonText, customId)
                ?: return SavePackResult(false, null, "JSON_VERIFY_FAILED", "Manifest verification failed.", "ตรวจสอบไฟล์ theme_set.json ไม่ผ่าน")

            writeBytesSync(File(stageDir, FILE_MANIFEST), jsonText.toByteArray(Charsets.UTF_8))
            writeBytesSync(File(stageDir, FILE_LOCK_BG), lockBgBytes)
            writeBytesSync(File(stageDir, FILE_HOME_BLUR), homeBlurBytes)
            if (effectiveHasCutout && cutoutFgBytes != null) {
                writeBytesSync(File(stageDir, FILE_CUTOUT_FG), cutoutFgBytes)
            }
            if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                writeBytesSync(File(stageDir, FILE_THUMB_WEBP), thumbBytes)
            }
            if (posterWebpBytes != null && posterWebpBytes.isNotEmpty()) {
                writeBytesSync(File(stageDir, FILE_POSTER_WEBP), posterWebpBytes)
            }
            if (cleanMixer.hasVideoBackground()) {
                val stagedVideoDst = File(stageDir, FILE_VIDEO_BG)
                if (sourceVideoFile != null && sourceVideoFile.isFile && sourceVideoFile.length() > 0L) {
                    copyFileSync(sourceVideoFile, stagedVideoDst)
                } else if (videoBytes != null && videoBytes.isNotEmpty()) {
                    writeBytesSync(stagedVideoDst, videoBytes)
                }
            }

            val studioRoot = resolveCustomStudioRoot(vaultRoot)
            if (!studioRoot.exists()) studioRoot.mkdirs()

            var movedExistingToBackup = false
            if (targetDir.exists()) {
                if (targetDir.renameTo(backupDir)) {
                    movedExistingToBackup = true
                } else {
                    targetDir.deleteRecursively()
                }
            }

            val swapped = stageDir.renameTo(targetDir) || copyDirFallback(stageDir, targetDir)
            if (!swapped) {
                if (movedExistingToBackup && backupDir.exists() && !targetDir.exists()) {
                    backupDir.renameTo(targetDir)
                }
                return SavePackResult(false, null, "ATOMIC_SWAP_FAILED", "Failed to save Studio theme pack.", "ไม่สามารถบันทึกชุดธีม Studio ได้")
            }

            if (backupDir.exists()) backupDir.deleteRecursively()
            val totalBytes = measureDirBytes(targetDir)
            return SavePackResult(
                success = true,
                record = verifiedRecord.copy(totalBytes = totalBytes),
                statusCode = "SAVED_OK",
                messageEn = "Saved '${verifiedRecord.manifest.name}' to My Library (100% Local-Only).",
                messageTh = "บันทึกธีม '${verifiedRecord.manifest.name}' ลงคลังของฉันแล้ว (เก็บในเครื่อง 100%)"
            )
        } catch (t: Throwable) {
            if (backupDir.exists() && !targetDir.exists()) {
                try { backupDir.renameTo(targetDir) } catch (_: Throwable) {}
            }
            return SavePackResult(
                success = false,
                record = null,
                statusCode = "SAVE_ERROR_${t.javaClass.simpleName}",
                messageEn = "Failed to save Studio theme: ${t.javaClass.simpleName}",
                messageTh = "บันทึกธีมไม่สำเร็จ: ${t.javaClass.simpleName}"
            )
        } finally {
            try { if (stageDir.exists()) stageDir.deleteRecursively() } catch (_: Throwable) {}
            try { if (backupDir.exists()) backupDir.deleteRecursively() } catch (_: Throwable) {}
        }
    }

    fun listCustomPacks(vaultRoot: File): List<CustomStudioPackRecord> {
        val studioRoot = resolveCustomStudioRoot(vaultRoot)
        if (!studioRoot.exists() || !studioRoot.isDirectory) return emptyList()
        val dirs = studioRoot.listFiles()
            ?.filter { it.isDirectory && isCustomStudioThemeId(it.name) }
            .orEmpty()
        val out = ArrayList<CustomStudioPackRecord>(dirs.size)
        for (dir in dirs) {
            val rec = loadCustomPack(vaultRoot, dir.name)
            if (rec != null) out.add(rec)
        }
        return out.sortedByDescending { r: CustomStudioPackRecord -> r.createdAtMs }
    }

    fun loadCustomPack(vaultRoot: File, customId: String): CustomStudioPackRecord? {
        val manifestFile = resolveConfinedAssetFile(vaultRoot, customId, FILE_MANIFEST) ?: return null
        if (!manifestFile.isFile || manifestFile.length() <= 0L) return null
        val packDir = manifestFile.parentFile ?: return null
        return try {
            val raw = manifestFile.readText(Charsets.UTF_8)
            val bytes = measureDirBytes(packDir)
            parseCustomThemeSetJson(raw, customId, totalBytes = bytes)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Deletes strictly `vaultRoot/custom_studio/<customId>/`.
     * Guaranteed NEVER to touch `nira_vault/videos/user_local/` or `nira_vault/themes/`.
     */
    fun deleteCustomPack(vaultRoot: File, customId: String): Boolean {
        val targetDir = resolveConfinedPackDir(vaultRoot, customId) ?: return false
        if (!targetDir.exists()) return false
        return try {
            targetDir.deleteRecursively()
        } catch (_: Throwable) {
            false
        }
    }

    // --- Context Convenience Wrappers ---

    fun listCustomPacks(context: Context): List<CustomStudioPackRecord> {
        return listCustomPacks(PatchAssetResolver.getVaultRootDir(context))
    }

    fun loadCustomPack(context: Context, customId: String): CustomStudioPackRecord? {
        return loadCustomPack(PatchAssetResolver.getVaultRootDir(context), customId)
    }

    fun deleteCustomPack(context: Context, customId: String): Boolean {
        val appCtx = context.applicationContext
        val deleted = deleteCustomPack(PatchAssetResolver.getVaultRootDir(appCtx), customId)
        if (deleted && WallpaperPrefs.getActiveCustomStudioId(appCtx).equals(customId, ignoreCase = true)) {
            WallpaperPrefs.setActiveCustomStudioId(appCtx, "")
            WallpaperPrefs.setActiveThemeSetId(appCtx, ThemeLaunchCatalogV357.ID_CYBER_AI_SET_01)
            WallpaperPrefs.setActiveThemeId(appCtx, ThemeCatalog.THEME_CYBERLAB_25D)
        }
        return deleted
    }

    fun resolveLockBgFile(context: Context, customId: String): File? {
        val f = resolveConfinedAssetFile(PatchAssetResolver.getVaultRootDir(context), customId, FILE_LOCK_BG)
        return if (f != null && f.isFile && f.length() > 0L) f else null
    }

    fun resolveHomeBlurFile(context: Context, customId: String): File? {
        val f = resolveConfinedAssetFile(PatchAssetResolver.getVaultRootDir(context), customId, FILE_HOME_BLUR)
        return if (f != null && f.isFile && f.length() > 0L) f else null
    }

    fun resolveCutoutFgFile(context: Context, customId: String): File? {
        val f = resolveConfinedAssetFile(PatchAssetResolver.getVaultRootDir(context), customId, FILE_CUTOUT_FG)
        return if (f != null && f.isFile && f.length() > 0L) f else null
    }

    fun resolveVideoBgFile(context: Context, customId: String): File? {
        val f = resolveConfinedAssetFile(PatchAssetResolver.getVaultRootDir(context), customId, FILE_VIDEO_BG)
        return if (f != null && f.isFile && f.length() > 0L) f else null
    }

    fun resolvePosterWebpFile(context: Context, customId: String): File? {
        val f = resolveConfinedAssetFile(PatchAssetResolver.getVaultRootDir(context), customId, FILE_POSTER_WEBP)
        return if (f != null && f.isFile && f.length() > 0L) f else resolveLockBgFile(context, customId)
    }

    fun resolveThumbFile(context: Context, customId: String): File? {
        val f = resolveConfinedAssetFile(PatchAssetResolver.getVaultRootDir(context), customId, FILE_THUMB_WEBP)
        return if (f != null && f.isFile && f.length() > 0L) f else resolvePosterWebpFile(context, customId)
    }

    fun decodeBoundedFileBitmap(file: File?, maxDim: Int = 1600): Bitmap? {
        if (file == null || !file.isFile || file.length() <= 0L) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sample = StudioPhotoPipeline.computeSafeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    fun savePackFromBitmaps(
        context: Context,
        displayName: String,
        lockBg: Bitmap,
        homeBlur: Bitmap,
        cutoutFg: Bitmap?,
        palette: StudioPaletteExtractor.ExtractedStudioPalette,
        iconShape: String = "SQUIRCLE",
        mixerState: StudioLayerMixerSpec.MixerState? = null
    ): SavePackResult {
        val appCtx = context.applicationContext
        val preFlight = StudioCanaryGuard.evaluatePreFlight(appCtx, StudioCanaryGuard.StudioStage.BLUR_EXPORT)
        if (!preFlight.canProceed) {
            return SavePackResult(
                success = false,
                record = null,
                statusCode = preFlight.reasonCode,
                messageEn = "Device RAM/Thermal guard prevented save (${preFlight.reasonCode}). Close background apps and retry.",
                messageTh = "ระบบป้องกัน RAM/ความร้อนหยุดการบันทึกชั่วคราว (${preFlight.reasonCode}) กรุณาปิดแอปอื่นแล้วลองใหม่"
            )
        }
        var thumbBmp: Bitmap? = null
        return try {
            val nowMs = System.currentTimeMillis()
            val customId = generateNewCustomId(nowMs)
            val hasCutout = cutoutFg != null && !cutoutFg.isRecycled
            val effectiveMixer = (mixerState ?: StudioLayerMixerSpec.defaultForPhotoPack(hasCutout)).sanitized()
            val manifest = buildCustomManifest(customId, displayName, palette, hasCutout, iconShape, effectiveMixer)
            val lockBytes = StudioPhotoPipeline.encodePngBytes(lockBg)
            val blurBytes = StudioPhotoPipeline.encodePngBytes(homeBlur)
            val cutoutBytes = if (hasCutout && cutoutFg != null) StudioPhotoPipeline.encodePngBytes(cutoutFg) else null
            thumbBmp = StudioPhotoPipeline.buildThumbnailBitmap(lockBg)
            val thumbBytes = StudioPhotoPipeline.encodeWebpOrPngThumbBytes(thumbBmp)
            val vaultRoot = PatchAssetResolver.getVaultRootDir(appCtx)
            val stagingRoot = File(appCtx.filesDir, StudioCanaryGuard.STAGING_ROOT_NAME)
            saveMixedPackAtomic(
                vaultRoot = vaultRoot,
                stagingRoot = stagingRoot,
                manifest = manifest,
                mixerState = effectiveMixer,
                hasCutout = hasCutout,
                createdAtMs = nowMs,
                lockBgBytes = lockBytes,
                homeBlurBytes = blurBytes,
                cutoutFgBytes = cutoutBytes,
                thumbBytes = thumbBytes
            )
        } catch (t: Throwable) {
            StudioCanaryGuard.handleStudioFailure(appCtx, StudioCanaryGuard.StudioStage.BLUR_EXPORT, t, listOf(thumbBmp))
            SavePackResult(
                success = false,
                record = null,
                statusCode = "STUDIO_OOM_ABORTED",
                messageEn = "Memory guard stopped export safely. Temporary files cleaned.",
                messageTh = "ป้องกันหน่วยความจำเต็มและล้างไฟล์ชั่วคราวอย่างปลอดภัยแล้ว"
            )
        } finally {
            StudioCanaryGuard.recycleBitmapsSafe(listOf(thumbBmp))
        }
    }

    /**
     * Queue 4B Procedural GLSL + 6-Layer Mixer Pack Creator (0 Texture Samplers, 100% Offline & Local-Only).
     */
    fun saveProceduralMixerPack(
        context: Context,
        displayName: String,
        mixerState: StudioLayerMixerSpec.MixerState,
        iconShape: String = "SQUIRCLE"
    ): SavePackResult {
        val appCtx = context.applicationContext
        val preFlight = StudioCanaryGuard.evaluatePreFlight(appCtx, StudioCanaryGuard.StudioStage.BLUR_EXPORT)
        if (!preFlight.canProceed) {
            return SavePackResult(
                success = false,
                record = null,
                statusCode = preFlight.reasonCode,
                messageEn = "Device RAM/Thermal guard prevented save (${preFlight.reasonCode}). Close background apps and retry.",
                messageTh = "ระบบป้องกัน RAM/ความร้อนหยุดการบันทึกชั่วคราว (${preFlight.reasonCode}) กรุณาปิดแอปอื่นแล้วลองใหม่"
            )
        }
        val cleanMixer = mixerState.copy(
            backgroundType = StudioLayerMixerSpec.BG_PROCEDURAL_GLSL,
            videoConfig = null
        ).sanitized()
        val seedParams = StudioProceduralGlslGenerator.computeSeedParams(
            presetId = cleanMixer.proceduralPresetId,
            seed = cleanMixer.proceduralSeed,
            filterId = cleanMixer.proceduralFilterId
        )
        val palette = StudioProceduralGlslGenerator.buildExtractedPalette(seedParams)
        var previewBmp: Bitmap? = null
        var blurBmp: Bitmap? = null
        return try {
            previewBmp = StudioProceduralGlslGenerator.renderProceduralPreviewBitmap(seedParams, 540, 960)
            blurBmp = StudioPhotoPipeline.buildPreBlurredHomeBitmap(previewBmp, StudioPhotoPipeline.DEFAULT_HOME_BLUR_RADIUS)
            savePackFromBitmaps(
                context = appCtx,
                displayName = displayName,
                lockBg = previewBmp,
                homeBlur = blurBmp,
                cutoutFg = null,
                palette = palette,
                iconShape = iconShape,
                mixerState = cleanMixer
            )
        } catch (t: Throwable) {
            StudioCanaryGuard.handleStudioFailure(appCtx, StudioCanaryGuard.StudioStage.BLUR_EXPORT, t, listOf(previewBmp, blurBmp))
            SavePackResult(
                success = false,
                record = null,
                statusCode = "STUDIO_OOM_ABORTED",
                messageEn = "Memory guard stopped procedural pack save safely.",
                messageTh = "หยุดการบันทึกธีม GLSL อย่างปลอดภัยและล้างไฟล์ชั่วคราวแล้ว"
            )
        } finally {
            StudioCanaryGuard.recycleBitmapsSafe(listOf(previewBmp, blurBmp))
        }
    }

    fun toThemeBundleManifest(record: CustomStudioPackRecord): ThemeBundleManifest {
        return ThemeBundleManifest(
            themeId = record.customId,
            displayName = record.manifest.name,
            tier = ThemeBundleManifest.TIER_FREE,
            priceHintThb = 0,
            engineMode = if (record.hasVideoBackground) ThemeBundleManifest.MODE_DIRECT_VIDEO else ThemeBundleManifest.MODE_STAGE_25D,
            colorDriveDefault = WallpaperPrefs.COLOR_DRIVE_THEME,
            accentHex = record.manifest.sharedTokens.primaryColorHex,
            secondaryHex = record.manifest.sharedTokens.accentColorHex,
            stageId = "cyberlab_calm",
            characterId = record.mixerState.characterId,
            defaultDockForm = SmartDockStateManager.DOCK_CYBER_DECK,
            description = record.manifest.subtitleTh
        )
    }

    private fun writeBytesSync(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { fos ->
            fos.write(bytes)
            fos.flush()
            try { fos.fd.sync() } catch (_: Throwable) {}
        }
    }

    private fun copyFileSync(src: File, dst: File) {
        src.inputStream().use { input ->
            FileOutputStream(dst).use { fos ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    fos.write(buf, 0, read)
                }
                fos.flush()
                try { fos.fd.sync() } catch (_: Throwable) {}
            }
        }
    }

    private fun copyDirFallback(src: File, dst: File): Boolean {
        return try {
            if (!dst.exists() && !dst.mkdirs()) return false
            val files = src.listFiles() ?: return false
            for (f in files) {
                if (f.isFile) {
                    copyFileSync(f, File(dst, f.name))
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun measureDirBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        val files = dir.listFiles() ?: return 0L
        for (f in files) {
            if (f.isFile) total += f.length()
        }
        return total
    }

    private fun parseHexRgbSafe(raw: String, fallbackRgb24: Int): Int {
        val clean = raw.trim().removePrefix("#")
        if (clean.length != 6) return fallbackRgb24
        return try {
            clean.toInt(16) and 0xFFFFFF
        } catch (_: Throwable) {
            fallbackRgb24
        }
    }
}
// EOF_VERIFIED: CustomStudioThemeStore.kt
