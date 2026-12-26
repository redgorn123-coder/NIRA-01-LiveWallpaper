package com.nira.livewallpaper

import android.content.Context
import java.io.File

/**
 * Piggyback Smart Auto-Clean & LRU Vault Cap Manager (V3.2.0 / VC 13).
 *
 * Strictly Zero-Wakeup Architecture:
 * - Zero background timers or CPU wakeups while screen is off while screen is off.
 * - Piggybacks ONLY on natural lifecycle transitions (`onVisibilityChanged(false)` / `MainActivity.onStop()`).
 * - Tier 1 (Temp Cache): clears temporary files in `cacheDir` & stale staging/backup dirs when elapsed >= interval.
 * - Tier 2 (`nira_vault` Auto Size Cap): enforces 150 / 300 / 500 MB cap using LRU eviction
 *   (NEVER time-based deletion) and strictly locks active theme/character/stage/video/accessories 100%.
 */
object SmartCacheCleaner {

    const val INTERVAL_SCREEN_OFF = 0
    const val INTERVAL_10_MIN = 10
    const val INTERVAL_15_MIN = 15
    const val INTERVAL_20_MIN = 20

    const val CAP_150_MB = 150
    const val CAP_300_MB = 300
    const val CAP_500_MB = 500

    data class CleanupReport(
        val ran: Boolean,
        val tier1FreedBytes: Long,
        val tier2FreedBytes: Long,
        val evictedModulesCount: Int,
        val vaultBytesAfter: Long,
        val cacheBytesAfter: Long
    )

    fun runPiggybackCleanupIfDue(context: Context, forceNow: Boolean = false): CleanupReport {
        val appCtx = context.applicationContext
        if (!forceNow && !WallpaperPrefs.isAutoCleanEnabled(appCtx)) {
            return CleanupReport(
                ran = false,
                tier1FreedBytes = 0L,
                tier2FreedBytes = 0L,
                evictedModulesCount = 0,
                vaultBytesAfter = PatchAssetResolver.getTotalVaultBytes(appCtx),
                cacheBytesAfter = measureDirBytes(appCtx.cacheDir)
            )
        }
        val nowMs = System.currentTimeMillis()
        val intervalMin = WallpaperPrefs.getAutoCleanIntervalMinutes(appCtx)
        val lastCleanMs = WallpaperPrefs.getLastAutoCleanAtMs(appCtx)
        val intervalMs = intervalMin.coerceAtLeast(0).toLong() * 60_000L
        val isDue = forceNow || intervalMin == INTERVAL_SCREEN_OFF || (nowMs - lastCleanMs) >= intervalMs
        if (!isDue) {
            return CleanupReport(
                ran = false,
                tier1FreedBytes = 0L,
                tier2FreedBytes = 0L,
                evictedModulesCount = 0,
                vaultBytesAfter = PatchAssetResolver.getTotalVaultBytes(appCtx),
                cacheBytesAfter = measureDirBytes(appCtx.cacheDir)
            )
        }

        val tier1Freed = cleanTier1TempCaches(appCtx)
        val (tier2Freed, evictedCount) = enforceTier2VaultLruCap(appCtx)
        WallpaperPrefs.setLastAutoCleanAtMs(appCtx, nowMs)

        return CleanupReport(
            ran = true,
            tier1FreedBytes = tier1Freed,
            tier2FreedBytes = tier2Freed,
            evictedModulesCount = evictedCount,
            vaultBytesAfter = PatchAssetResolver.getTotalVaultBytes(appCtx),
            cacheBytesAfter = measureDirBytes(appCtx.cacheDir)
        )
    }

    const val VAULT_ENTITLEMENTS_DIR = "entitlements"
    const val VAULT_WALLPAPERS_DIR = "wallpapers"
    const val MAX_R2_PREVIEW_CACHE_BYTES: Long = com.nira.livewallpaper.r2.R2CatalogClient.MAX_PREVIEW_CACHE_BYTES

    fun buildProtectedKeysPureJvm(
        activeThemeId: String = "",
        activeThemeSetId: String = "",
        activeR2WallpaperId: String = "",
        selectedCharacterId: String = WallpaperPrefs.DEFAULT_CHARACTER_ID,
        selectedStageId: String = "cyberlab_calm"
    ): Set<String> {
        val protected = HashSet<String>()
        protected.add("characters/$selectedCharacterId")
        protected.add("characters/nira_01")
        protected.add("characters/${PatchAssetResolver.SHARED_MAPS_FOLDER}")
        protected.add("stages/$selectedStageId")
        protected.add("stages")
        if (activeThemeId.isNotBlank()) {
            protected.add("themes/$activeThemeId")
        }
        if (activeThemeSetId.isNotBlank()) {
            protected.add("themes/$activeThemeSetId")
        }
        // Queue 7A/8 Unconditional Protected Zones (all 6 zones):
        // 1) videos/user_local  2) custom_studio  3) companions  4) profile  5) entitlements  6) active R2 wallpaper
        protected.add("videos/user_local")
        protected.add(CustomStudioThemeStore.VAULT_SLOT_DIR)
        protected.add(com.nira.livewallpaper.companion.rig.CompanionVaultRepository.VAULT_COMPANIONS_DIR)
        protected.add(com.nira.livewallpaper.ranking.LocalRankTracker.VAULT_PROFILE_DIR)
        protected.add(VAULT_ENTITLEMENTS_DIR)
        val cleanWallId = activeR2WallpaperId.trim()
        if (com.nira.livewallpaper.security.AssetSecurityValidator.isValidVaultId(cleanWallId)) {
            protected.add("$VAULT_WALLPAPERS_DIR/$cleanWallId")
        }
        protected.add("config")
        return protected
    }

    fun getProtectedRelativeKeys(context: Context): Set<String> {
        val charId = WallpaperPrefs.getSelectedCharacterId(context)
        val stageId = WallpaperPrefs.stageAssetPathToId(WallpaperPrefs.getSelectedStageAsset(context))
        val activeThemeId = WallpaperPrefs.getActiveThemeId(context)
        val activeThemeSetId = WallpaperPrefs.getActiveThemeSetId(context)
        val activeR2WallId = resolveActiveR2WallpaperId(context)

        val protected = HashSet<String>(
            buildProtectedKeysPureJvm(
                activeThemeId = activeThemeId,
                activeThemeSetId = activeThemeSetId,
                activeR2WallpaperId = activeR2WallId,
                selectedCharacterId = charId,
                selectedStageId = stageId
            )
        )
        val accMap = WallpaperPrefs.getEquippedAccessoriesMap(context)
        for ((_, accId) in accMap) {
            if (accId.isNotBlank()) {
                protected.add("accessories/$accId")
            }
        }
        return protected
    }

    private fun resolveActiveR2WallpaperId(context: Context): String {
        val prefId = WallpaperPrefs.getActiveR2WallpaperId(context)
        if (com.nira.livewallpaper.security.AssetSecurityValidator.isValidVaultId(prefId)) {
            return prefId
        }
        val videoPath = WallpaperPrefs.getLocalVideoPath(context).replace('\\', '/')
        val marker = "/nira_vault/$VAULT_WALLPAPERS_DIR/"
        val idx = videoPath.indexOf(marker)
        if (idx >= 0) {
            val rest = videoPath.substring(idx + marker.length)
            val candidate = rest.substringBefore('/').trim()
            if (com.nira.livewallpaper.security.AssetSecurityValidator.isValidVaultId(candidate)) {
                return candidate
            }
        }
        return ""
    }

    fun measureDirBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (c in children) {
                if (c.isDirectory) stack.add(c) else if (c.isFile) total += c.length()
            }
        }
        return total
    }

    fun enforcePreviewCacheCap(
        cacheDir: File,
        maxBytes: Long = MAX_R2_PREVIEW_CACHE_BYTES
    ): com.nira.livewallpaper.r2.R2CatalogClient.PreviewCacheTrimReport {
        val previewDir = File(cacheDir, com.nira.livewallpaper.r2.R2CatalogClient.PREVIEW_CACHE_DIR_NAME)
        return com.nira.livewallpaper.r2.R2CatalogClient.enforcePreviewCacheCap(
            previewDir = previewDir,
            maxCacheBytes = maxBytes.coerceIn(1L, MAX_R2_PREVIEW_CACHE_BYTES)
        )
    }

    private data class LruEvictionCandidate(
        val relativeKey: String,
        val dir: File,
        val bytes: Long,
        val lastMod: Long
    )

    /**
     * Pure-JVM testable Tier-2 LRU vault eviction honoring all 6 unconditionally protected zones.
     */
    fun enforceVaultLruCapPureJvm(
        vaultRoot: File,
        capBytes: Long,
        protectedKeys: Set<String>
    ): Pair<Long, Int> {
        if (!vaultRoot.exists() || !vaultRoot.isDirectory) return 0L to 0
        var totalBytes = measureDirBytes(vaultRoot)
        if (totalBytes <= capBytes) return 0L to 0

        val candidates = ArrayList<LruEvictionCandidate>()
        val slotDirs = vaultRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }.orEmpty()
        for (slotDir in slotDirs) {
            if (slotDir.name in protectedKeys) continue
            val itemDirs = slotDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }.orEmpty()
            for (itemDir in itemDirs) {
                val relKey = "${slotDir.name}/${itemDir.name}"
                if (relKey in protectedKeys) continue
                val bytes = measureDirBytes(itemDir)
                if (bytes > 0L) {
                    candidates.add(LruEvictionCandidate(relKey, itemDir, bytes, latestModifiedRecursive(itemDir)))
                }
            }
        }
        candidates.sortBy { it.lastMod }

        var freed = 0L
        var evicted = 0
        for (cand in candidates) {
            if (totalBytes <= capBytes) break
            if (!com.nira.livewallpaper.security.AssetSecurityValidator.isSafeDestination(vaultRoot, cand.dir)) {
                continue
            }
            if (cand.dir.deleteRecursively()) {
                freed += cand.bytes
                totalBytes = (totalBytes - cand.bytes).coerceAtLeast(0L)
                evicted++
            }
        }
        return freed to evicted
    }

    private fun cleanTier1TempCaches(context: Context): Long {
        var freed = 0L
        val cacheDir = context.cacheDir
        if (cacheDir != null && cacheDir.exists() && cacheDir.isDirectory) {
            val previewCapMb = WallpaperPrefs.getR2PreviewCacheCapMb(context).coerceIn(10, 40)
            val previewCapBytes = previewCapMb.toLong() * 1024L * 1024L
            val children = cacheDir.listFiles() ?: emptyArray()
            for (child in children) {
                // Preserve SDK internal telemetry working dirs
                val lower = child.name.lowercase()
                if (lower.contains("firebase") || lower.contains("crashlytics") || lower.contains("gms")) {
                    continue
                }
                if (child.name == com.nira.livewallpaper.r2.R2CatalogClient.PREVIEW_CACHE_DIR_NAME) {
                    val report = com.nira.livewallpaper.r2.R2CatalogClient.enforcePreviewCacheCap(
                        previewDir = child,
                        maxCacheBytes = previewCapBytes
                    )
                    freed += (report.bytesBefore - report.bytesAfter).coerceAtLeast(0L)
                    continue
                }
                val bytes = measureDirBytes(child)
                try {
                    if (child.deleteRecursively()) {
                        freed += bytes
                    }
                } catch (_: Exception) {
                }
            }
        }
        val staleDirs = listOf(
            File(context.filesDir, "patches_staging"),
            File(context.filesDir, "patches_backup"),
            File(context.filesDir, ThemeCloudDownloadManager.STAGING_ROOT_NAME),
            File(context.filesDir, StudioCanaryGuard.STAGING_ROOT_NAME)
        )
        for (sd in staleDirs) {
            if (sd.exists()) {
                val bytes = measureDirBytes(sd)
                try {
                    if (sd.deleteRecursively()) freed += bytes
                } catch (_: Exception) {
                }
            }
        }
        return freed
    }

    private fun enforceTier2VaultLruCap(context: Context): Pair<Long, Int> {
        val capMb = WallpaperPrefs.getVaultCapMb(context).coerceIn(CAP_150_MB, CAP_500_MB)
        val capBytes = capMb.toLong() * 1024L * 1024L
        var totalVaultBytes = PatchAssetResolver.getTotalVaultBytes(context)
        if (totalVaultBytes <= capBytes) {
            return 0L to 0
        }

        val protectedKeys = getProtectedRelativeKeys(context)
        val vaultRoot = PatchAssetResolver.getVaultRootDir(context)
        val modules = PatchAssetResolver.listVaultModules(context)
            .filter { mod ->
                mod.relativeKey !in protectedKeys && mod.slotDir !in protectedKeys
            }
            .map { mod ->
                val modFile = if (mod.itemId == "(root)") {
                    File(vaultRoot, mod.slotDir)
                } else {
                    File(File(vaultRoot, mod.slotDir), mod.itemId)
                }
                mod to latestModifiedRecursive(modFile)
            }
            .sortedBy { it.second } // Oldest modified first (LRU)

        var freed = 0L
        var evicted = 0
        for ((mod, _) in modules) {
            if (totalVaultBytes <= capBytes) break
            if (PatchAssetResolver.deleteVaultModule(context, mod.slotDir, mod.itemId)) {
                freed += mod.totalBytes
                totalVaultBytes = (totalVaultBytes - mod.totalBytes).coerceAtLeast(0L)
                evicted++
            }
        }
        return freed to evicted
    }

    private fun latestModifiedRecursive(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.lastModified()
        var latest = file.lastModified()
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (c in children) {
                if (c.lastModified() > latest) latest = c.lastModified()
                if (c.isDirectory) stack.add(c)
            }
        }
        return latest
    }
}
// EOF_VERIFIED: SmartCacheCleaner.kt
