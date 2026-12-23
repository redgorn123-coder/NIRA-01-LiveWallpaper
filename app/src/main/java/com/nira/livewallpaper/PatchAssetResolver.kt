package com.nira.livewallpaper

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Modular 3-Tier Patch-First Asset Resolver (Offline 100%, Zero-PII, Zero-Crash).
 * V3.1.0 (VC 10 — 2.5D Everyday Edition):
 *   Tier 1: filesDir/nira_vault/{relativePath}    (Modular Asset Vault per slotType/itemId)
 *   Tier 2: filesDir/patches_active/{relativePath} (Legacy V2.1/V2.2 OTA active directory)
 *   Tier 3: APK bundled assets/{relativePath}      (Guaranteed immutable Factory Baseline)
 *   Shared 2.5D Maps: characters/nira_01_shared/{fileName} across all 3 tiers.
 */
object PatchAssetResolver {
    const val VAULT_ROOT_DIR_NAME = "nira_vault"
    const val ACTIVE_PATCH_DIR_NAME = "patches_active"
    const val SHARED_MAPS_FOLDER = "nira_01_shared"
    const val STAGE_TUNING_FILE = "stage_tuning.json"
    const val CONFIG_STAGE_TUNING_FILE = "config/stage_tuning.json"

    data class VaultModuleInfo(
        val slotDir: String,
        val itemId: String,
        val relativeKey: String,
        val fileCount: Int,
        val totalBytes: Long,
        val hasGlb: Boolean = false,
        val hasPackedMaps: Boolean = false
    )

    fun getVaultRootDir(context: Context): File {
        return File(context.applicationContext.filesDir, VAULT_ROOT_DIR_NAME)
    }

    fun getActivePatchDir(context: Context): File {
        return File(context.applicationContext.filesDir, ACTIVE_PATCH_DIR_NAME)
    }

    fun hasActivePatch(context: Context): Boolean {
        val vault = getVaultRootDir(context)
        if (vault.exists() && vault.isDirectory && hasAnyFileRecursive(vault)) return true
        val active = getActivePatchDir(context)
        return active.exists() && active.isDirectory && hasAnyFileRecursive(active)
    }

    fun resolveLocalFile(context: Context, relativePath: String): File? {
        val clean = PatchSecurityValidator.sanitizeRelativePath(relativePath) ?: return null
        val vaultDir = getVaultRootDir(context)
        if (vaultDir.exists() && vaultDir.isDirectory) {
            val vaultFile = PatchSecurityValidator.resolveSafeChild(vaultDir, clean)
            if (vaultFile != null && vaultFile.isFile && vaultFile.length() > 0L) {
                return vaultFile
            }
        }
        val activeDir = getActivePatchDir(context)
        if (activeDir.exists() && activeDir.isDirectory) {
            val activeFile = PatchSecurityValidator.resolveSafeChild(activeDir, clean)
            if (activeFile != null && activeFile.isFile && activeFile.length() > 0L) {
                return activeFile
            }
        }
        return null
    }

    fun exists(context: Context, relativePath: String): Boolean {
        if (resolveLocalFile(context, relativePath) != null) return true
        return try {
            context.assets.open(relativePath).use { true }
        } catch (_: Exception) {
            false
        }
    }

    fun hasSkinBodyInVault(context: Context, skinId: String): Boolean {
        if (!PatchSecurityValidator.isValidSegmentName(skinId)) return false
        val direct = resolveLocalFile(context, "characters/$skinId/body.png")
        if (direct != null && direct.isFile && direct.length() > 0L) return true
        if (skinId.equals(CharacterRegistry.SKIN_TACTICAL, ignoreCase = true)) {
            val alias = resolveLocalFile(context, "characters/nira_01/body.png")
            if (alias != null && alias.isFile && alias.length() > 0L) return true
        }
        return false
    }

    /**
     * V3.1.1 True Alpha Vault Alias Resolution Order:
     * 1. Local Vault/Patch: characters/<characterId>/<bodyImage>
     * 2. Local Vault/Patch Legacy Alias (for nira_01_tactical): characters/nira_01/<bodyImage>
     * 3. Bundled APK Asset: characters/<characterId>/<bodyImage>
     * 4. Bundled APK Baseline: characters/nira_01/<bodyImage>
     */
    fun resolveCharacterBodyPath(
        context: Context,
        characterId: String,
        bodyImage: String = "body.png"
    ): String {
        val safeFile = bodyImage.trim().ifEmpty { "body.png" }
        val directPath = "characters/$characterId/$safeFile"
        if (resolveLocalFile(context, directPath) != null) return directPath
        if (characterId.equals(CharacterRegistry.SKIN_TACTICAL, ignoreCase = true)) {
            val aliasPath = "characters/nira_01/$safeFile"
            if (resolveLocalFile(context, aliasPath) != null) return aliasPath
        }
        if (exists(context, directPath)) return directPath
        return "characters/nira_01/$safeFile"
    }

    fun openAsset(context: Context, relativePath: String): InputStream? {
        val localFile = resolveLocalFile(context, relativePath)
        if (localFile != null) {
            return try {
                FileInputStream(localFile)
            } catch (_: Exception) {
                openBundledFallback(context, relativePath)
            }
        }
        return openBundledFallback(context, relativePath)
    }

    /**
     * Resolves optional character map files (depth.png, normal.png, emissive.png, maps_packed.png,
     * smile.png, blink.png, sway_mask.png) from the skin folder first, then falls back to the shared
     * folder characters/nira_01_shared/<fileName> across all 3 tiers.
     */
    fun resolveCharacterOrSharedPath(
        context: Context,
        characterId: String,
        fileName: String
    ): String? {
        if (!PatchSecurityValidator.isValidSegmentName(characterId) ||
            !PatchSecurityValidator.isValidSegmentName(fileName)
        ) {
            return null
        }
        val direct = "characters/$characterId/$fileName"
        if (exists(context, direct)) return direct
        if (!characterId.equals(SHARED_MAPS_FOLDER, ignoreCase = true)) {
            val shared = "characters/$SHARED_MAPS_FOLDER/$fileName"
            if (exists(context, shared)) return shared
        }
        return null
    }

    fun openCharacterOrSharedAsset(
        context: Context,
        characterId: String,
        fileName: String
    ): InputStream? {
        val resolved = resolveCharacterOrSharedPath(context, characterId, fileName) ?: return null
        return openAsset(context, resolved)
    }

    private fun openBundledFallback(context: Context, relativePath: String): InputStream? {
        return try {
            context.assets.open(relativePath)
        } catch (_: Exception) {
            null
        }
    }

    fun readTextAsset(context: Context, relativePath: String): String? {
        return try {
            val stream = openAsset(context, relativePath) ?: return null
            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }

    fun listMergedSubdirs(context: Context, rootDirName: String): List<String> {
        val names = LinkedHashSet<String>()
        val vaultSub = File(getVaultRootDir(context), rootDirName)
        if (vaultSub.exists() && vaultSub.isDirectory) {
            vaultSub.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name }
                ?.forEach { names.add(it.name) }
        }
        val activeSub = File(getActivePatchDir(context), rootDirName)
        if (activeSub.exists() && activeSub.isDirectory) {
            activeSub.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name }
                ?.forEach { names.add(it.name) }
        }
        try {
            val bundled = context.assets.list(rootDirName)
            if (bundled != null) {
                bundled.sorted().forEach { entry ->
                    if (!entry.startsWith(".") && !entry.contains('.')) {
                        names.add(entry)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return names.toList()
    }

    fun resolveTuningOverrides(context: Context): StageTuningConfig {
        val raw = readTextAsset(context, CONFIG_STAGE_TUNING_FILE)
            ?: readTextAsset(context, STAGE_TUNING_FILE)
        return StageTuningConfig.fromJsonSafe(raw)
    }

    fun getActivePatchSummary(context: Context): String {
        val ver = WallpaperPrefs.getActivePatchVersion(context)
        val vaultFiles = countFilesRecursive(getVaultRootDir(context))
        val legacyFiles = countFilesRecursive(getActivePatchDir(context))
        val total = vaultFiles + legacyFiles
        return if (total > 0) "$ver ($total files • Vault:$vaultFiles)" else ver
    }

    fun listVaultModules(context: Context): List<VaultModuleInfo> {
        val result = mutableListOf<VaultModuleInfo>()
        val vaultRoot = getVaultRootDir(context)
        if (!vaultRoot.exists() || !vaultRoot.isDirectory) return result
        val slotDirs = vaultRoot.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name }
            ?: return result

        for (slotDir in slotDirs) {
            val itemDirs = slotDir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name }
                .orEmpty()
            for (itemDir in itemDirs) {
                val stats = measureDirectoryDetailed(itemDir)
                if (stats.fileCount > 0) {
                    result.add(
                        VaultModuleInfo(
                            slotDir = slotDir.name,
                            itemId = itemDir.name,
                            relativeKey = "${slotDir.name}/${itemDir.name}",
                            fileCount = stats.fileCount,
                            totalBytes = stats.totalBytes,
                            hasGlb = stats.hasGlb,
                            hasPackedMaps = stats.hasPackedMaps
                        )
                    )
                }
            }
            val directFiles = slotDir.listFiles()?.filter { it.isFile }.orEmpty()
            if (directFiles.isNotEmpty()) {
                val bytes = directFiles.sumOf { it.length() }
                result.add(
                    VaultModuleInfo(
                        slotDir = slotDir.name,
                        itemId = "(root)",
                        relativeKey = slotDir.name,
                        fileCount = directFiles.size,
                        totalBytes = bytes
                    )
                )
            }
        }
        return result
    }

    fun deleteVaultModule(context: Context, slotDirName: String, itemId: String): Boolean {
        if (!PatchSecurityValidator.isValidSegmentName(slotDirName)) return false
        val vaultRoot = getVaultRootDir(context)
        val target = if (itemId == "(root)") {
            File(vaultRoot, slotDirName)
        } else {
            if (!PatchSecurityValidator.isValidSegmentName(itemId)) return false
            File(File(vaultRoot, slotDirName), itemId)
        }
        return try {
            val baseCanonical = vaultRoot.canonicalFile
            val targetCanonical = target.canonicalFile
            val prefix = baseCanonical.path + File.separator
            if (!targetCanonical.path.startsWith(prefix)) return false
            if (!targetCanonical.exists()) return false
            targetCanonical.deleteRecursively()
        } catch (_: Exception) {
            false
        }
    }

    fun getTotalVaultBytes(context: Context): Long {
        return measureDirectoryDetailed(getVaultRootDir(context)).totalBytes +
            measureDirectoryDetailed(getActivePatchDir(context)).totalBytes
    }

    private data class DirStats(
        val fileCount: Int,
        val totalBytes: Long,
        val hasGlb: Boolean,
        val hasPackedMaps: Boolean
    )

    private fun measureDirectoryDetailed(dir: File): DirStats {
        if (!dir.exists() || !dir.isDirectory) return DirStats(0, 0L, false, false)
        var count = 0
        var bytes = 0L
        var hasGlb = false
        var hasPacked = false
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.add(child)
                } else if (child.isFile) {
                    count++
                    bytes += child.length()
                    if (child.name.endsWith(".glb", ignoreCase = true)) hasGlb = true
                    if (child.name.equals("maps_packed.png", ignoreCase = true) ||
                        child.name.equals("depth.png", ignoreCase = true)
                    ) {
                        hasPacked = true
                    }
                }
            }
        }
        return DirStats(count, bytes, hasGlb, hasPacked)
    }

    private fun hasAnyFileRecursive(dir: File): Boolean = countFilesRecursive(dir) > 0

    private fun countFilesRecursive(dir: File): Int {
        if (!dir.exists() || !dir.isDirectory) return 0
        var count = 0
        val children = dir.listFiles() ?: return 0
        for (child in children) {
            count += if (child.isDirectory) countFilesRecursive(child) else 1
        }
        return count
    }
}
// EOF_VERIFIED: PatchAssetResolver.kt
