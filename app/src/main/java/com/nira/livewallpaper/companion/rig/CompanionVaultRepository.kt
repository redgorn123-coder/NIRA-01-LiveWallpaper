package com.nira.livewallpaper.companion.rig

import android.content.Context
import com.nira.livewallpaper.PatchAssetResolver
import com.nira.livewallpaper.WallpaperPrefs
import java.io.File
import java.util.Locale

/**
 * Metadata record describing an installed or built-in Mini Companion pack.
 */
data class CompanionPackInfo(
    val companionId: String,
    val displayName: String,
    val isBuiltIn: Boolean,
    val is60FpsRig: Boolean,
    val hasExternalAtlas: Boolean,
    val hasExternalPreview: Boolean,
    val hasBundledAtlas: Boolean = false,
    val hasBundledPreview: Boolean = false
)

/**
 * Local-Only Companion Vault Repository (Queue 5B • V3.6.1 / VC 32).
 *
 * Responsibilities:
 * - Discovers companion packs under `nira_vault/companions/<companionId>/` alongside built-in `nira_chibi_01`
 *   (bundled under `app/src/main/assets/companions/nira_chibi_01/`, with Vault override taking precedence).
 * - Enforces canonical path confinement and locks built-in companions against deletion.
 * - Coordinates Local-Only companion prefs via `WallpaperPrefs` (100% excluded from Cloud Firestore sync).
 * - Protected from Tier-2 LRU eviction via `SmartCacheCleaner.getProtectedRelativeKeys()`.
 */
object CompanionVaultRepository {
    const val VAULT_COMPANIONS_DIR = "companions"

    val PROTECTED_BUILTIN_IDS: Set<String> = setOf(RigAtlasLoader.BUILTIN_COMPANION_ID)

    fun isBuiltInProtected(companionId: String): Boolean {
        return companionId.trim().lowercase(Locale.US) in PROTECTED_BUILTIN_IDS
    }

    fun getCompanionsRootDir(context: Context): File {
        return File(PatchAssetResolver.getVaultRootDir(context), VAULT_COMPANIONS_DIR)
    }

    fun listCompanions(context: Context): List<CompanionPackInfo> {
        val vaultRoot = PatchAssetResolver.getVaultRootDir(context)
        val baseList = listCompanionsFromVault(vaultRoot)
        val lang = Locale.getDefault().language
        val result = ArrayList<CompanionPackInfo>(baseList.size)
        for (pack in baseList) {
            if (pack.companionId == RigAtlasLoader.BUILTIN_COMPANION_ID) {
                val manifest = RigAtlasLoader.loadManifest(context, pack.companionId)
                val bundledAtlas = RigAtlasLoader.hasBundledAsset(
                    context,
                    pack.companionId,
                    RigAtlasLoader.FILE_PARTS_ATLAS_WEBP
                ) || RigAtlasLoader.hasBundledAsset(
                    context,
                    pack.companionId,
                    RigAtlasLoader.FILE_PARTS_ATLAS_PNG
                )
                val bundledPreview = RigAtlasLoader.hasBundledAsset(
                    context,
                    pack.companionId,
                    RigAtlasLoader.FILE_PREVIEW_WEBP
                ) || RigAtlasLoader.hasBundledAsset(
                    context,
                    pack.companionId,
                    RigAtlasLoader.FILE_PREVIEW_PNG
                )
                result.add(
                    pack.copy(
                        displayName = manifest.resolveLocalizedDisplayName(lang),
                        hasBundledAtlas = bundledAtlas,
                        hasBundledPreview = bundledPreview
                    )
                )
            } else {
                result.add(pack)
            }
        }
        return result
    }

    /**
     * Pure-JVM testable vault discovery listing built-in `nira_chibi_01` first,
     * followed by any valid companion packs stored inside `<vaultRoot>/companions/<companionId>/`.
     */
    fun listCompanionsFromVault(vaultRoot: File): List<CompanionPackInfo> {
        val result = ArrayList<CompanionPackInfo>()
        val seenIds = LinkedHashSet<String>()

        val builtInAtlas = RigAtlasLoader.resolveConfinedCompanionFile(
            vaultRoot,
            RigAtlasLoader.BUILTIN_COMPANION_ID,
            RigAtlasLoader.FILE_PARTS_ATLAS_WEBP
        ) ?: RigAtlasLoader.resolveConfinedCompanionFile(
            vaultRoot,
            RigAtlasLoader.BUILTIN_COMPANION_ID,
            RigAtlasLoader.FILE_PARTS_ATLAS_PNG
        )
        val builtInPreview = RigAtlasLoader.resolveConfinedCompanionFile(
            vaultRoot,
            RigAtlasLoader.BUILTIN_COMPANION_ID,
            RigAtlasLoader.FILE_PREVIEW_WEBP
        ) ?: RigAtlasLoader.resolveConfinedCompanionFile(
            vaultRoot,
            RigAtlasLoader.BUILTIN_COMPANION_ID,
            RigAtlasLoader.FILE_PREVIEW_PNG
        )
        val builtInManifest = RigAtlasLoader.loadManifestFromVault(vaultRoot, RigAtlasLoader.BUILTIN_COMPANION_ID)
        result.add(
            CompanionPackInfo(
                companionId = RigAtlasLoader.BUILTIN_COMPANION_ID,
                displayName = builtInManifest.displayName,
                isBuiltIn = true,
                is60FpsRig = true,
                hasExternalAtlas = builtInAtlas != null,
                hasExternalPreview = builtInPreview != null
            )
        )
        seenIds.add(RigAtlasLoader.BUILTIN_COMPANION_ID)

        val companionsRoot = File(vaultRoot, VAULT_COMPANIONS_DIR)
        if (companionsRoot.exists() && companionsRoot.isDirectory) {
            val rootCanon = try {
                companionsRoot.canonicalPath
            } catch (_: Throwable) {
                ""
            }
            val subDirs = companionsRoot.listFiles()
                ?.filter { child: File -> child.isDirectory && !child.name.startsWith(".") }
                ?.sortedBy { child: File -> child.name }
                .orEmpty()

            for (dir in subDirs) {
                val id = dir.name.trim()
                if (!RigAtlasLoader.isValidCompanionId(id) || id in seenIds) continue
                val dirCanon = try {
                    dir.canonicalPath
                } catch (_: Throwable) {
                    continue
                }
                if (rootCanon.isEmpty() || !dirCanon.startsWith(rootCanon + File.separator)) continue

                val hasManifest = RigAtlasLoader.resolveConfinedCompanionFile(
                    vaultRoot,
                    id,
                    RigAtlasLoader.FILE_RIG_MANIFEST,
                    RigAtlasLoader.MAX_MANIFEST_BYTES
                ) != null
                val hasAtlas = (RigAtlasLoader.resolveConfinedCompanionFile(
                    vaultRoot,
                    id,
                    RigAtlasLoader.FILE_PARTS_ATLAS_WEBP
                ) ?: RigAtlasLoader.resolveConfinedCompanionFile(
                    vaultRoot,
                    id,
                    RigAtlasLoader.FILE_PARTS_ATLAS_PNG
                )) != null
                if (!hasManifest && !hasAtlas) continue

                val hasPreview = (RigAtlasLoader.resolveConfinedCompanionFile(
                    vaultRoot,
                    id,
                    RigAtlasLoader.FILE_PREVIEW_WEBP
                ) ?: RigAtlasLoader.resolveConfinedCompanionFile(
                    vaultRoot,
                    id,
                    RigAtlasLoader.FILE_PREVIEW_PNG
                )) != null
                val manifest = RigAtlasLoader.loadManifestFromVault(vaultRoot, id)
                result.add(
                    CompanionPackInfo(
                        companionId = id,
                        displayName = manifest.displayName,
                        isBuiltIn = false,
                        is60FpsRig = true,
                        hasExternalAtlas = hasAtlas,
                        hasExternalPreview = hasPreview
                    )
                )
                seenIds.add(id)
            }
        }
        return result
    }

    /**
     * Deletes an external companion pack strictly confined under `<vaultRoot>/companions/<companionId>/`.
     * Built-in `nira_chibi_01` and invalid/traversal IDs are strictly locked against deletion.
     */
    fun deleteCompanionPackFromVault(vaultRoot: File, companionId: String): Boolean {
        val cleanId = companionId.trim()
        if (!RigAtlasLoader.isValidCompanionId(cleanId)) return false
        if (isBuiltInProtected(cleanId)) return false
        return try {
            val companionsRoot = File(vaultRoot, VAULT_COMPANIONS_DIR)
            val rootCanon = companionsRoot.canonicalPath
            val targetDir = File(companionsRoot, cleanId)
            val targetCanon = targetDir.canonicalPath
            if (!targetCanon.startsWith(rootCanon + File.separator)) return false
            if (!targetDir.exists()) return false
            targetDir.deleteRecursively()
        } catch (_: Throwable) {
            false
        }
    }

    fun deleteCompanionPack(context: Context, companionId: String): Boolean {
        val deleted = deleteCompanionPackFromVault(PatchAssetResolver.getVaultRootDir(context), companionId)
        if (deleted && getActiveCompanionId(context).equals(companionId.trim(), ignoreCase = true)) {
            setActiveCompanionId(context, RigAtlasLoader.BUILTIN_COMPANION_ID)
        }
        return deleted
    }

    // --- Local-Only Companion Preferences Facade ---

    fun isEnabled(context: Context): Boolean = WallpaperPrefs.isCompanionEnabled(context)

    fun setEnabled(context: Context, enabled: Boolean) {
        WallpaperPrefs.setCompanionEnabled(context, enabled)
    }

    fun getActiveCompanionId(context: Context): String {
        val raw = WallpaperPrefs.getActiveCompanionId(context)
        return if (RigAtlasLoader.isValidCompanionId(raw)) raw else RigAtlasLoader.BUILTIN_COMPANION_ID
    }

    fun setActiveCompanionId(context: Context, companionId: String) {
        val safe = if (RigAtlasLoader.isValidCompanionId(companionId)) companionId.trim() else RigAtlasLoader.BUILTIN_COMPANION_ID
        WallpaperPrefs.setActiveCompanionId(context, safe)
    }

    fun getSizeMm(context: Context): Float = WallpaperPrefs.getCompanionSizeMm(context)

    fun setSizeMm(context: Context, heightMm: Float) {
        WallpaperPrefs.setCompanionSizeMm(context, CompanionPhysicsController.clampHeightMm(heightMm))
    }

    fun isHideOnLockScreen(context: Context): Boolean = WallpaperPrefs.isCompanionHideOnLockScreen(context)

    fun setHideOnLockScreen(context: Context, hide: Boolean) {
        WallpaperPrefs.setCompanionHideOnLockScreen(context, hide)
    }

    fun triggerResetPosition(context: Context): Long {
        val stamp = System.currentTimeMillis()
        WallpaperPrefs.setCompanionResetPositionStamp(context, stamp)
        return stamp
    }

    fun getResetPositionStamp(context: Context): Long = WallpaperPrefs.getCompanionResetPositionStamp(context)
}
// EOF_VERIFIED: CompanionVaultRepository.kt
