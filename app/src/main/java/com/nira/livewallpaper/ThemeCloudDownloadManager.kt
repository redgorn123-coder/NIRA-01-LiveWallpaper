package com.nira.livewallpaper

import android.content.Context
import com.nira.livewallpaper.companion.rig.CompanionVaultRepository
import com.nira.livewallpaper.security.AssetSecurityValidator
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * On-Demand Cloudflare R2 Theme Pack Delivery Manager (V3.5.7 / VC 28 — $0 Egress Contract).
 *
 * - Pure Android `HttpURLConnection`, HTTPS-only (max 3 HTTPS redirects, zero cleartext downgrade,
 *   8s connect / 20s read timeout, 0 hardcoded secrets/keys).
 * - Strict Security & Integrity Gates:
 *     * Theme Pack Safe Asset Whitelist: `.png`, `.webp`, `.json`, `.glsl` ONLY
 *       (100% rejects `.dex`, `.jar`, `.so`, `.apk`, `.dll`, `.exe`, `.sh`, `.bat`, `.mp4`, etc.).
 *     * Strict Zip-Slip / Path-Traversal guard & canonical path confinement under
 *       `nira_vault/themes/<themeId>/`.
 *     * Per-file SHA-256 digest verification before atomic swap.
 *     * Atomic Staging-to-Swap (`theme_dl_staging/<themeId>/` -> `nira_vault/themes/<themeId>/`)
 *       with rollback on failure.
 *     * Tier B User Vault Isolation: uninstalling a downloaded theme pack deletes ONLY
 *       `nira_vault/themes/<themeId>/` and NEVER touches `nira_vault/videos/`, user photos,
 *       or Smart Dock settings.
 * - Strictly invoked ONLY from MainActivity / background download threads (NEVER from NiraWallpaperService!).
 */
object ThemeCloudDownloadManager {

    const val STAGING_ROOT_NAME = "theme_dl_staging"
    const val PACK_RECEIPT_FILE = "pack_installed.json"
    const val MAX_SINGLE_ASSET_BYTES: Long = 15L * 1024L * 1024L
    const val MAX_PACK_TOTAL_BYTES: Long = 60L * 1024L * 1024L
    private const val MAX_CATALOG_BYTES: Long = 2L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 3
    private const val IO_BUFFER_BYTES = 16 * 1024

    val ALLOWED_THEME_PACK_EXTENSIONS: Set<String> = setOf("png", "webp", "json", "glsl")
    val BLOCKED_THEME_PACK_EXTENSIONS: Set<String> = setOf(
        "dex", "jar", "so", "apk", "dll", "exe", "sh", "bat", "class", "bin", "mp4", "webm", "js", "kt"
    )

    data class R2AssetFileSpec(
        val relativePath: String,
        val url: String,
        val sha256: String,
        val sizeBytes: Long
    )

    data class R2ThemePackSpec(
        val themeId: String,
        val packVersion: String,
        val totalSizeBytes: Long,
        val archiveUrl: String = "",
        val archiveSha256: String = "",
        val files: List<R2AssetFileSpec> = emptyList()
    )

    data class R2ThemeCatalog(
        val schemaVersion: Int,
        val catalogVersion: String,
        val r2BaseUrl: String,
        val packs: List<R2ThemePackSpec>
    )

    data class DownloadProgress(
        val themeId: String,
        val percent: Int,
        val stageLabel: String
    )

    data class PackOperationResult(
        val success: Boolean,
        val themeId: String,
        val filesInstalled: Int,
        val totalBytes: Long,
        val statusCode: String,
        val messageEn: String,
        val messageTh: String
    ) {
        fun localizedMessage(preferThai: Boolean): String = if (preferThai) messageTh else messageEn
    }

    data class InstalledPackStatus(
        val themeId: String,
        val isInstalledInVault: Boolean,
        val fileCount: Int,
        val totalBytes: Long,
        val packVersion: String
    )

    fun isValidThemePackId(themeId: String?): Boolean {
        val clean = themeId?.trim().orEmpty()
        if (clean.length !in 2..64) return false
        for (ch in clean) {
            val ok = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch == '_' || ch == '-'
            if (!ok) return false
        }
        return true
    }

    fun isAllowedThemePackExtension(path: String): Boolean {
        val lower = path.trim().lowercase(Locale.US)
        val dotIdx = lower.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx == lower.length - 1) return false
        val ext = lower.substring(dotIdx + 1)
        if (ext in BLOCKED_THEME_PACK_EXTENSIONS) return false
        return ext in ALLOWED_THEME_PACK_EXTENSIONS
    }

    /**
     * Sanitizes a relative asset path inside a theme pack:
     * - Blocks absolute paths, backslashes, NUL bytes, colon drive prefixes, `.` and `..` traversal.
     * - Enforces strict `.png`, `.webp`, `.json`, `.glsl` extension whitelist ONLY.
     */
    fun sanitizeThemePackEntryPath(rawPath: String): String? {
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
        if (!isAllowedThemePackExtension(normalized)) return null
        return normalized
    }

    fun resolveConfinedChild(baseDir: File, relativePath: String): File? {
        val clean = sanitizeThemePackEntryPath(relativePath) ?: return null
        return try {
            val baseCanonical = baseDir.canonicalFile
            val candidate = File(baseCanonical, clean).canonicalFile
            val prefix = baseCanonical.path + File.separator
            if (candidate.path.startsWith(prefix)) candidate else null
        } catch (_: Throwable) {
            null
        }
    }

    fun computeSha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return bytesToHex(md.digest(bytes))
    }

    fun computeFileSha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(IO_BUFFER_BYTES)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return bytesToHex(md.digest())
    }

    fun resolveHttpsPackUrl(baseUrl: String, entryUrl: String): String? {
        val raw = entryUrl.trim()
        if (raw.isEmpty()) return null
        return try {
            val resolved = if (raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)) {
                raw
            } else if (baseUrl.isNotBlank()) {
                URL(URL(baseUrl), raw).toString()
            } else {
                ""
            }
            if (PatchSecurityValidator.isValidHttpsUrl(resolved)) resolved else null
        } catch (_: Throwable) {
            null
        }
    }

    fun parseR2CatalogJson(rawJson: String?): R2ThemeCatalog? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            val schemaVer = root.optInt("schemaVersion", 1)
            val catalogVer = root.optString("catalogVersion", "1.0.0").trim().ifEmpty { "1.0.0" }
            val r2Base = root.optString("r2BaseUrl", "").trim()
            val arr = root.optJSONArray("packs") ?: return null
            val packs = ArrayList<R2ThemePackSpec>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val themeId = obj.optString("themeId", "").trim()
                if (!isValidThemePackId(themeId)) continue
                val packVer = obj.optString("packVersion", "1.0.0").trim().ifEmpty { "1.0.0" }
                val totalBytes = obj.optLong("totalSizeBytes", 0L).coerceAtLeast(0L)
                val archiveUrl = obj.optString("archiveUrl", "").trim()
                val archiveSha = obj.optString("archiveSha256", "").trim().lowercase(Locale.US)
                val filesArr = obj.optJSONArray("files")
                val files = ArrayList<R2AssetFileSpec>()
                if (filesArr != null) {
                    for (j in 0 until filesArr.length()) {
                        val fObj = filesArr.optJSONObject(j) ?: continue
                        val rel = fObj.optString("relativePath", "").trim()
                        val url = fObj.optString("url", "").trim()
                        val sha = fObj.optString("sha256", "").trim().lowercase(Locale.US)
                        val size = fObj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
                        if (rel.isNotEmpty() && url.isNotEmpty()) {
                            files.add(R2AssetFileSpec(rel, url, sha, size))
                        }
                    }
                }
                packs.add(
                    R2ThemePackSpec(
                        themeId = themeId,
                        packVersion = packVer,
                        totalSizeBytes = totalBytes,
                        archiveUrl = archiveUrl,
                        archiveSha256 = archiveSha,
                        files = files
                    )
                )
            }
            R2ThemeCatalog(
                schemaVersion = schemaVer,
                catalogVersion = catalogVer,
                r2BaseUrl = r2Base,
                packs = packs
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun buildOfflineCatalogFallback(): R2ThemeCatalog {
        val packs = ThemeLaunchCatalogV357.LAUNCH_DESCRIPTORS.map { desc: LaunchThemeDescriptor ->
            R2ThemePackSpec(
                themeId = desc.themeId,
                packVersion = "3.5.7-bundled",
                totalSizeBytes = desc.estimatedR2SizeKb.toLong() * 1024L,
                archiveUrl = "",
                archiveSha256 = "",
                files = emptyList()
            )
        }
        return R2ThemeCatalog(
            schemaVersion = 1,
            catalogVersion = "offline-v357",
            r2BaseUrl = "",
            packs = packs
        )
    }

    fun fetchR2CatalogHttps(context: Context, catalogUrl: String): Pair<R2ThemeCatalog?, String> {
        val clean = catalogUrl.trim()
        if (!PatchSecurityValidator.isValidHttpsUrl(clean)) {
            WallpaperPrefs.setR2LastSyncStatus(context, "INVALID_HTTPS_URL")
            return null to "INVALID_HTTPS_URL"
        }
        return try {
            val bytes = downloadBytesHttpsOnly(clean, MAX_CATALOG_BYTES, null)
            val parsed = parseR2CatalogJson(bytes.toString(Charsets.UTF_8))
            if (parsed != null) {
                WallpaperPrefs.setR2LastSyncStatus(context, "CATALOG_OK_${parsed.packs.size}")
                parsed to "OK"
            } else {
                WallpaperPrefs.setR2LastSyncStatus(context, "CATALOG_PARSE_ERR")
                null to "PARSE_ERR"
            }
        } catch (t: Throwable) {
            val tag = t.javaClass.simpleName.take(28)
            WallpaperPrefs.setR2LastSyncStatus(context, "CATALOG_ERR_$tag")
            null to tag
        }
    }

    /**
     * Downloads a remote R2 Theme Pack via HTTPS-only, verifies per-file SHA-256 & strict
     * `.png`/`.webp`/`.json`/`.glsl` whitelist, and installs atomically into `nira_vault/themes/<themeId>/`.
     */
    fun downloadAndInstallPackFromR2(
        context: Context,
        pack: R2ThemePackSpec,
        r2BaseUrl: String,
        onProgress: ((DownloadProgress) -> Unit)? = null
    ): PackOperationResult {
        val appCtx = context.applicationContext
        if (!isValidThemePackId(pack.themeId)) {
            return PackOperationResult(
                success = false,
                themeId = pack.themeId,
                filesInstalled = 0,
                totalBytes = 0L,
                statusCode = "INVALID_THEME_ID",
                messageEn = "Blocked invalid theme pack ID.",
                messageTh = "รหัสแพ็กธีมไม่ถูกต้อง ถูกบล็อกเพื่อความปลอดภัย"
            )
        }

        val vaultRoot = PatchAssetResolver.getVaultRootDir(appCtx)
        val stagingRoot = File(appCtx.filesDir, STAGING_ROOT_NAME)

        return try {
            if (pack.files.isEmpty() && pack.archiveUrl.isBlank()) {
                return PackOperationResult(
                    success = false,
                    themeId = pack.themeId,
                    filesInstalled = 0,
                    totalBytes = 0L,
                    statusCode = "R2_UNCONFIGURED",
                    messageEn = "R2 pack URL is not configured yet — bundled procedural theme is already ready offline.",
                    messageTh = "ยังไม่ได้เชื่อมต่อ Cloudflare R2 URL — ธีมนี้พร้อมใช้งานแบบออฟไลน์ด้วยค่าเริ่มต้นแล้ว"
                )
            }

            if (pack.files.isNotEmpty()) {
                val stagedBytes = LinkedHashMap<String, ByteArray>(pack.files.size)
                val expectedShas = LinkedHashMap<String, String>(pack.files.size)
                val fileCount = pack.files.size

                for ((index, asset) in pack.files.withIndex()) {
                    val cleanRel = sanitizeThemePackEntryPath(asset.relativePath)
                        ?: throw SecurityException("Blocked disallowed asset path: ${asset.relativePath}")
                    if (!PatchSecurityValidator.isValidSha256Hex(asset.sha256)) {
                        throw SecurityException("Invalid SHA-256 format for $cleanRel")
                    }
                    if (asset.sizeBytes > MAX_SINGLE_ASSET_BYTES) {
                        throw SecurityException("Asset exceeds 15 MB limit: $cleanRel")
                    }
                    val resolvedUrl = resolveHttpsPackUrl(r2BaseUrl, asset.url)
                        ?: throw SecurityException("Blocked non-HTTPS asset URL for $cleanRel")

                    val basePct = (index * 85) / fileCount.coerceAtLeast(1)
                    onProgress?.invoke(DownloadProgress(pack.themeId, basePct, "Downloading ${index + 1}/$fileCount"))

                    val bytes = downloadBytesHttpsOnly(resolvedUrl, MAX_SINGLE_ASSET_BYTES) { fileFrac: Float ->
                        val stepPct = basePct + ((fileFrac * (85f / fileCount.coerceAtLeast(1))).toInt())
                        onProgress?.invoke(DownloadProgress(pack.themeId, stepPct.coerceIn(0, 88), "Downloading ${index + 1}/$fileCount"))
                    }
                    stagedBytes[cleanRel] = bytes
                    expectedShas[cleanRel] = asset.sha256
                }

                onProgress?.invoke(DownloadProgress(pack.themeId, 92, "Verifying SHA-256 & Swapping"))
                val res = installFilesAtomicToVault(
                    vaultRootDir = vaultRoot,
                    stagingRootDir = stagingRoot,
                    themeId = pack.themeId,
                    packVersion = pack.packVersion,
                    filePayloads = stagedBytes,
                    expectedSha256ByPath = expectedShas
                )
                if (res.success) {
                    CharacterBitmapLoader.clearBitmapCache()
                    PatchManager.broadcastPatchUpdated(appCtx, "R2-${pack.themeId}-${pack.packVersion}")
                    WallpaperPrefs.setR2LastSyncStatus(appCtx, "INSTALLED_${pack.themeId}")
                    onProgress?.invoke(DownloadProgress(pack.themeId, 100, "Installed"))
                }
                res
            } else {
                val resolvedZipUrl = resolveHttpsPackUrl(r2BaseUrl, pack.archiveUrl)
                    ?: throw SecurityException("Blocked non-HTTPS archive URL")
                if (!PatchSecurityValidator.isValidSha256Hex(pack.archiveSha256)) {
                    throw SecurityException("Missing or invalid archive SHA-256")
                }
                onProgress?.invoke(DownloadProgress(pack.themeId, 15, "Downloading R2 Pack"))
                val zipBytes = downloadBytesHttpsOnly(resolvedZipUrl, MAX_PACK_TOTAL_BYTES) { frac: Float ->
                    onProgress?.invoke(DownloadProgress(pack.themeId, (15 + (frac * 65f).toInt()).coerceIn(15, 82), "Downloading R2 Pack"))
                }
                val actualZipSha = computeSha256Hex(zipBytes)
                if (!actualZipSha.equals(pack.archiveSha256, ignoreCase = true)) {
                    throw SecurityException("Archive SHA-256 mismatch")
                }
                onProgress?.invoke(DownloadProgress(pack.themeId, 90, "Extracting & Verifying"))
                val res = extractZipPackAtomicToVault(
                    vaultRootDir = vaultRoot,
                    stagingRootDir = stagingRoot,
                    themeId = pack.themeId,
                    packVersion = pack.packVersion,
                    zipStream = zipBytes.inputStream(),
                    expectedSha256ByPath = emptyMap()
                )
                if (res.success) {
                    CharacterBitmapLoader.clearBitmapCache()
                    PatchManager.broadcastPatchUpdated(appCtx, "R2-${pack.themeId}-${pack.packVersion}")
                    WallpaperPrefs.setR2LastSyncStatus(appCtx, "INSTALLED_${pack.themeId}")
                    onProgress?.invoke(DownloadProgress(pack.themeId, 100, "Installed"))
                }
                res
            }
        } catch (t: Throwable) {
            deleteQuietly(File(stagingRoot, pack.themeId))
            val safeErr = (t.message ?: t.javaClass.simpleName).take(96)
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "R2Download",
                event = "PACK_INSTALL_FAIL",
                detail = "theme=${pack.themeId} err=${BlackboxRecorder.sanitizeZeroPii(safeErr)}"
            )
            PackOperationResult(
                success = false,
                themeId = pack.themeId,
                filesInstalled = 0,
                totalBytes = 0L,
                statusCode = "INSTALL_FAILED",
                messageEn = "Pack install blocked/failed (rolled back safely): $safeErr",
                messageTh = "ติดตั้งแพ็กธีมไม่สำเร็จ (กู้คืนสถานะเดิมปลอดภัย): $safeErr"
            )
        }
    }

    /**
     * Pure-JVM testable atomic file pack installer into `<vaultRootDir>/themes/<themeId>/`.
     * Verifies per-file SHA-256, strict `.png`/`.webp`/`.json`/`.glsl` whitelist, Zip-Slip confinement,
     * and performs Atomic Staging-to-Swap with rollback on error.
     */
    fun installFilesAtomicToVault(
        vaultRootDir: File,
        stagingRootDir: File,
        themeId: String,
        packVersion: String,
        filePayloads: Map<String, ByteArray>,
        expectedSha256ByPath: Map<String, String>
    ): PackOperationResult {
        if (!isValidThemePackId(themeId)) {
            return PackOperationResult(false, themeId, 0, 0L, "INVALID_THEME_ID", "Invalid themeId", "รหัสธีมไม่ถูกต้อง")
        }
        if (filePayloads.isEmpty()) {
            return PackOperationResult(false, themeId, 0, 0L, "EMPTY_PACK", "Empty theme pack", "ไม่พบไฟล์ในแพ็กธีม")
        }

        val packStageDir = File(stagingRootDir, themeId)
        deleteQuietly(packStageDir)
        if (!packStageDir.mkdirs() && !packStageDir.isDirectory) {
            return PackOperationResult(false, themeId, 0, 0L, "STAGING_IO_ERR", "Cannot create staging dir", "สร้างโฟลเดอร์ชั่วคราวไม่สำเร็จ")
        }

        return try {
            var totalBytes = 0L
            var installedCount = 0

            for ((rawPath, payload) in filePayloads) {
                val cleanRel = sanitizeThemePackEntryPath(rawPath)
                    ?: throw SecurityException("Blocked unsafe/disallowed entry: $rawPath")
                val expectedSha = expectedSha256ByPath[rawPath] ?: expectedSha256ByPath[cleanRel]
                if (expectedSha == null || !PatchSecurityValidator.isValidSha256Hex(expectedSha)) {
                    throw SecurityException("Missing or invalid expected SHA-256 for $cleanRel")
                }
                if (payload.size.toLong() > MAX_SINGLE_ASSET_BYTES) {
                    throw SecurityException("File exceeds 15 MB ceiling: $cleanRel")
                }
                totalBytes += payload.size.toLong()
                if (totalBytes > MAX_PACK_TOTAL_BYTES) {
                    throw SecurityException("Pack exceeds 60 MB ceiling")
                }
                val actualSha = computeSha256Hex(payload)
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    throw SecurityException("SHA-256 mismatch for $cleanRel")
                }
                val stagedFile = resolveConfinedChild(packStageDir, cleanRel)
                    ?: throw SecurityException("Path traversal blocked: $rawPath")
                stagedFile.parentFile?.mkdirs()
                FileOutputStream(stagedFile).use { fos ->
                    fos.write(payload)
                    fos.flush()
                }
                installedCount++
            }

            writePackReceiptFile(packStageDir, themeId, packVersion, installedCount, totalBytes)
            swapStagedPackIntoVaultAtomic(vaultRootDir, themeId, packStageDir)

            PackOperationResult(
                success = true,
                themeId = themeId,
                filesInstalled = installedCount,
                totalBytes = totalBytes,
                statusCode = "INSTALLED_OK",
                messageEn = "Installed $themeId ($installedCount verified files) into nira_vault.",
                messageTh = "ติดตั้งแพ็ก $themeId ลง nira_vault สำเร็จ ($installedCount ไฟล์ ยืนยัน SHA-256 แล้ว)"
            )
        } catch (t: Throwable) {
            deleteQuietly(packStageDir)
            val err = (t.message ?: t.javaClass.simpleName).take(96)
            PackOperationResult(
                success = false,
                themeId = themeId,
                filesInstalled = 0,
                totalBytes = 0L,
                statusCode = "SECURITY_OR_HASH_REJECTED",
                messageEn = "Rejected theme pack: $err",
                messageTh = "ปฏิเสธแพ็กธีมเพื่อความปลอดภัย: $err"
            )
        }
    }

    /**
     * Pure-JVM testable ZIP extractor with strict Zip-Slip guard, strict `.png`/`.webp`/`.json`/`.glsl`
     * asset whitelist, optional per-file SHA-256 checks, and Atomic Staging-to-Swap into `nira_vault/themes/<themeId>/`.
     */
    fun extractZipPackAtomicToVault(
        vaultRootDir: File,
        stagingRootDir: File,
        themeId: String,
        packVersion: String,
        zipStream: InputStream,
        expectedSha256ByPath: Map<String, String> = emptyMap()
    ): PackOperationResult {
        if (!isValidThemePackId(themeId)) {
            return PackOperationResult(false, themeId, 0, 0L, "INVALID_THEME_ID", "Invalid themeId", "รหัสธีมไม่ถูกต้อง")
        }

        val packStageDir = File(stagingRootDir, themeId)
        deleteQuietly(packStageDir)
        if (!packStageDir.mkdirs() && !packStageDir.isDirectory) {
            return PackOperationResult(false, themeId, 0, 0L, "STAGING_IO_ERR", "Cannot create staging dir", "สร้างโฟลเดอร์ชั่วคราวไม่สำเร็จ")
        }

        return try {
            var totalBytes = 0L
            var extractedCount = 0
            val buffer = ByteArray(IO_BUFFER_BYTES)

            ZipInputStream(BufferedInputStream(zipStream)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val rawName = entry.name ?: ""
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    if (rawName.startsWith("__MACOSX/") || rawName.endsWith(".DS_Store")) {
                        zis.closeEntry()
                        continue
                    }
                    val cleanRel = sanitizeThemePackEntryPath(rawName)
                        ?: throw SecurityException("Blocked unsafe or disallowed ZIP entry: $rawName")
                    val outFile = resolveConfinedChild(packStageDir, cleanRel)
                        ?: throw SecurityException("Blocked Zip Slip traversal: $rawName")
                    outFile.parentFile?.mkdirs()

                    var entryBytes = 0L
                    val md = MessageDigest.getInstance("SHA-256")
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            entryBytes += read.toLong()
                            totalBytes += read.toLong()
                            if (entryBytes > MAX_SINGLE_ASSET_BYTES) {
                                throw SecurityException("ZIP entry exceeds 15 MB limit: $cleanRel")
                            }
                            if (totalBytes > MAX_PACK_TOTAL_BYTES) {
                                throw SecurityException("Total ZIP pack exceeds 60 MB limit")
                            }
                            md.update(buffer, 0, read)
                            fos.write(buffer, 0, read)
                        }
                        fos.flush()
                    }
                    zis.closeEntry()

                    val expectedSha = expectedSha256ByPath[cleanRel] ?: expectedSha256ByPath[rawName]
                    if (expectedSha != null) {
                        val actualSha = bytesToHex(md.digest())
                        if (!PatchSecurityValidator.isValidSha256Hex(expectedSha) ||
                            !actualSha.equals(expectedSha, ignoreCase = true)
                        ) {
                            throw SecurityException("SHA-256 mismatch inside ZIP for $cleanRel")
                        }
                    }
                    extractedCount++
                }
            }

            if (extractedCount == 0) {
                throw IllegalArgumentException("No valid whitelisted assets inside ZIP")
            }

            writePackReceiptFile(packStageDir, themeId, packVersion, extractedCount, totalBytes)
            swapStagedPackIntoVaultAtomic(vaultRootDir, themeId, packStageDir)

            PackOperationResult(
                success = true,
                themeId = themeId,
                filesInstalled = extractedCount,
                totalBytes = totalBytes,
                statusCode = "INSTALLED_OK",
                messageEn = "Extracted $themeId ($extractedCount verified files) into nira_vault.",
                messageTh = "แตกไฟล์และติดตั้งแพ็ก $themeId สำเร็จ ($extractedCount ไฟล์)"
            )
        } catch (t: Throwable) {
            deleteQuietly(packStageDir)
            val err = (t.message ?: t.javaClass.simpleName).take(96)
            PackOperationResult(
                success = false,
                themeId = themeId,
                filesInstalled = 0,
                totalBytes = 0L,
                statusCode = "ZIP_REJECTED",
                messageEn = "Blocked unsafe ZIP pack: $err",
                messageTh = "บล็อกแพ็ก ZIP เพื่อความปลอดภัย: $err"
            )
        }
    }

    /**
     * Pure-JVM testable Tier-B-isolated uninstall: deletes ONLY `<vaultRootDir>/themes/<themeId>/`.
     * Strictly guarantees user-imported local videos (`videos/user_local/`) and other vault folders
     * remain 100% untouched.
     */
    fun uninstallThemePackFromVault(vaultRootDir: File, themeId: String): Boolean {
        if (!isValidThemePackId(themeId)) return false
        return try {
            val themesRoot = File(vaultRootDir, "themes").canonicalFile
            val targetDir = File(themesRoot, themeId).canonicalFile
            val expectedPrefix = themesRoot.path + File.separator
            if (!targetDir.path.startsWith(expectedPrefix)) return false
            if (!targetDir.exists()) return false
            targetDir.deleteRecursively()
        } catch (_: Throwable) {
            false
        }
    }

    fun uninstallThemePack(context: Context, themeId: String): PackOperationResult {
        val appCtx = context.applicationContext
        val vaultRoot = PatchAssetResolver.getVaultRootDir(appCtx)
        val deleted = uninstallThemePackFromVault(vaultRoot, themeId)
        if (!deleted) {
            return PackOperationResult(
                success = false,
                themeId = themeId,
                filesInstalled = 0,
                totalBytes = 0L,
                statusCode = "NOT_INSTALLED",
                messageEn = "Pack $themeId is not installed in nira_vault.",
                messageTh = "ไม่พบแพ็ก $themeId ที่ติดตั้งใน nira_vault"
            )
        }
        CharacterBitmapLoader.clearBitmapCache()
        // No-blackout guarantee: if uninstalled pack is active, bundled/procedural fallback keeps rendering cleanly
        PatchManager.broadcastPatchUpdated(appCtx, WallpaperPrefs.getActivePatchVersion(appCtx))
        return PackOperationResult(
            success = true,
            themeId = themeId,
            filesInstalled = 0,
            totalBytes = 0L,
            statusCode = "UNINSTALLED_OK",
            messageEn = "Removed downloaded pack $themeId (bundled fallback & user videos untouched).",
            messageTh = "ลบแพ็ก $themeId เรียบร้อยแล้ว (คงธีมพื้นฐานและวิดีโอส่วนตัวไว้อย่างปลอดภัย)"
        )
    }

    fun inspectInstalledPackStatus(vaultRootDir: File, themeId: String): InstalledPackStatus {
        if (!isValidThemePackId(themeId)) {
            return InstalledPackStatus(themeId, false, 0, 0L, "")
        }
        val packDir = File(File(vaultRootDir, "themes"), themeId)
        if (!packDir.exists() || !packDir.isDirectory) {
            return InstalledPackStatus(themeId, false, 0, 0L, "")
        }
        var count = 0
        var bytes = 0L
        val stack = ArrayDeque<File>()
        stack.add(packDir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (c in children) {
                if (c.isDirectory) {
                    stack.add(c)
                } else if (c.isFile) {
                    count++
                    bytes += c.length()
                }
            }
        }
        var version = ""
        val receipt = File(packDir, PACK_RECEIPT_FILE)
        if (receipt.isFile) {
            try {
                version = JSONObject(receipt.readText(Charsets.UTF_8)).optString("packVersion", "")
            } catch (_: Throwable) {
            }
        }
        return InstalledPackStatus(
            themeId = themeId,
            isInstalledInVault = count > 0,
            fileCount = count,
            totalBytes = bytes,
            packVersion = version
        )
    }

    fun inspectInstalledPackStatus(context: Context, themeId: String): InstalledPackStatus {
        return inspectInstalledPackStatus(PatchAssetResolver.getVaultRootDir(context), themeId)
    }

    // --- Queue 8 (V3.7.0 / VC 36): R2 Wallpapers & Companions Vault Isolation ---

    const val VAULT_WALLPAPERS_DIR = "wallpapers"
    const val VAULT_COMPANIONS_DIR = "companions"

    data class VaultInstallOutcome(
        val success: Boolean,
        val itemId: String,
        val slotDir: String,
        val filesInstalled: Int,
        val totalBytes: Long,
        val statusCode: String,
        val detail: String
    )

    /**
     * Installs a `DIRECT_VIDEO_MP4` wallpaper strictly into `<vaultRoot>/wallpapers/<wallId>/<media_vN.mp4>`
     * via all 7 gates of [AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic].
     */
    fun installDirectVideoWallpaperAtomicToVault(
        vaultRootDir: File,
        stagingRootDir: File,
        wallId: String,
        mediaFileName: String,
        sourceUrl: String,
        mp4Bytes: ByteArray,
        expectedSha256Hex: String,
        allowedHosts: Set<String> = AssetSecurityValidator.DEFAULT_R2_ALLOWED_HOSTS
    ): VaultInstallOutcome {
        val res = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
            vaultRootDir = vaultRootDir,
            stagingRootDir = stagingRootDir,
            wallId = wallId,
            mediaFileName = mediaFileName,
            sourceUrl = sourceUrl,
            mp4Bytes = mp4Bytes,
            expectedSha256Hex = expectedSha256Hex,
            allowedHosts = allowedHosts
        )
        return if (res.allowed) {
            VaultInstallOutcome(
                success = true,
                itemId = wallId.trim(),
                slotDir = VAULT_WALLPAPERS_DIR,
                filesInstalled = 1,
                totalBytes = mp4Bytes.size.toLong(),
                statusCode = res.code,
                detail = res.detail
            )
        } else {
            VaultInstallOutcome(
                success = false,
                itemId = wallId.trim(),
                slotDir = VAULT_WALLPAPERS_DIR,
                filesInstalled = 0,
                totalBytes = 0L,
                statusCode = res.code,
                detail = res.detail
            )
        }
    }

    /**
     * Installs an R2 Companion Pack strictly into `<vaultRoot>/companions/<companionId>/`
     * with magic-byte checks, <= 2048px decompression-bomb guard, constant-time SHA-256,
     * canonical confinement, and built-in `nira_chibi_01` overwrite protection.
     */
    fun installCompanionPackAtomicToVault(
        vaultRootDir: File,
        stagingRootDir: File,
        companionId: String,
        packVersion: String,
        filePayloads: Map<String, ByteArray>,
        expectedSha256ByPath: Map<String, String>
    ): VaultInstallOutcome {
        val cleanId = companionId.trim()
        if (!AssetSecurityValidator.isValidVaultId(cleanId)) {
            return VaultInstallOutcome(false, cleanId, VAULT_COMPANIONS_DIR, 0, 0L, "INVALID_COMPANION_ID", "Invalid companionId")
        }
        if (CompanionVaultRepository.isBuiltInProtected(cleanId)) {
            return VaultInstallOutcome(false, cleanId, VAULT_COMPANIONS_DIR, 0, 0L, "BUILTIN_PROTECTED", "Built-in companion cannot be overwritten")
        }
        if (filePayloads.isEmpty()) {
            return VaultInstallOutcome(false, cleanId, VAULT_COMPANIONS_DIR, 0, 0L, "EMPTY_COMPANION_PACK", "Empty companion pack")
        }

        val stageDir = File(File(stagingRootDir, VAULT_COMPANIONS_DIR), cleanId)
        deleteQuietly(stageDir)
        if (!stageDir.mkdirs() && !stageDir.isDirectory) {
            return VaultInstallOutcome(false, cleanId, VAULT_COMPANIONS_DIR, 0, 0L, "STAGING_IO_ERR", "Cannot create companion staging dir")
        }

        return try {
            var totalBytes = 0L
            var installedCount = 0
            for ((rawPath, payload) in filePayloads) {
                val cleanRel = AssetSecurityValidator.sanitizeZipPackEntryPath(rawPath)
                    ?: throw SecurityException("Blocked companion asset path: $rawPath")
                val expectedSha = expectedSha256ByPath[rawPath] ?: expectedSha256ByPath[cleanRel]
                if (expectedSha == null || !AssetSecurityValidator.isValidSha256Hex(expectedSha)) {
                    throw SecurityException("Missing or invalid SHA-256 for $cleanRel")
                }
                if (payload.size.toLong() > MAX_SINGLE_ASSET_BYTES) {
                    throw SecurityException("Companion asset exceeds ceiling: $cleanRel")
                }
                totalBytes += payload.size.toLong()
                if (totalBytes > MAX_PACK_TOTAL_BYTES) {
                    throw SecurityException("Companion pack exceeds total ceiling")
                }
                val actualDigest = AssetSecurityValidator.computeSha256Bytes(payload)
                if (!AssetSecurityValidator.sha256MatchesConstantTime(actualDigest, expectedSha)) {
                    throw SecurityException("SHA-256 mismatch for $cleanRel")
                }
                if (!AssetSecurityValidator.validateMagicBytesForExtension(cleanRel, payload)) {
                    throw SecurityException("Magic-byte validation failed for $cleanRel")
                }
                val outFile = File(stageDir, cleanRel)
                if (!AssetSecurityValidator.isSafeDestination(stageDir, outFile)) {
                    throw SecurityException("Path escape blocked: $rawPath")
                }
                outFile.parentFile?.mkdirs()
                FileOutputStream(outFile).use { fos ->
                    fos.write(payload)
                    fos.flush()
                }
                val lower = cleanRel.lowercase(Locale.US)
                if ((lower.endsWith(".png") || lower.endsWith(".webp")) &&
                    !AssetSecurityValidator.isWithinImageBounds(outFile, AssetSecurityValidator.DEFAULT_MAX_IMAGE_DIM)
                ) {
                    throw SecurityException("Image exceeds 2048px bounds: $cleanRel")
                }
                installedCount++
            }

            writePackReceiptFile(stageDir, cleanId, packVersion, installedCount, totalBytes)
            swapStagedSlotPackIntoVaultAtomic(vaultRootDir, VAULT_COMPANIONS_DIR, cleanId, stageDir)

            VaultInstallOutcome(
                success = true,
                itemId = cleanId,
                slotDir = VAULT_COMPANIONS_DIR,
                filesInstalled = installedCount,
                totalBytes = totalBytes,
                statusCode = "COMPANION_INSTALLED_OK",
                detail = "Installed $cleanId ($installedCount verified files)"
            )
        } catch (t: Throwable) {
            deleteQuietly(stageDir)
            VaultInstallOutcome(
                success = false,
                itemId = cleanId,
                slotDir = VAULT_COMPANIONS_DIR,
                filesInstalled = 0,
                totalBytes = 0L,
                statusCode = "COMPANION_REJECTED",
                detail = (t.message ?: t.javaClass.simpleName).take(96)
            )
        }
    }

    /**
     * Deletes ONLY `<vaultRoot>/wallpapers/<wallId>/` with canonical confinement,
     * unconditionally preserving `videos/user_local/`, `custom_studio/`, `companions/`, `profile/`, and `entitlements/`.
     */
    fun uninstallWallpaperPackFromVault(vaultRootDir: File, wallId: String): Boolean {
        val cleanId = wallId.trim()
        if (!AssetSecurityValidator.isValidVaultId(cleanId)) return false
        return try {
            val wallRoot = File(vaultRootDir, VAULT_WALLPAPERS_DIR)
            val targetDir = File(wallRoot, cleanId)
            if (!AssetSecurityValidator.isSafeDestination(wallRoot, targetDir)) return false
            if (!targetDir.exists()) return false
            targetDir.deleteRecursively()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Deletes ONLY an external downloaded companion under `<vaultRoot>/companions/<companionId>/`.
     * Built-in `nira_chibi_01` is strictly locked against deletion.
     */
    fun uninstallCompanionPackFromVault(vaultRootDir: File, companionId: String): Boolean {
        val cleanId = companionId.trim()
        if (!AssetSecurityValidator.isValidVaultId(cleanId)) return false
        if (CompanionVaultRepository.isBuiltInProtected(cleanId)) return false
        return try {
            val compRoot = File(vaultRootDir, VAULT_COMPANIONS_DIR)
            val targetDir = File(compRoot, cleanId)
            if (!AssetSecurityValidator.isSafeDestination(compRoot, targetDir)) return false
            if (!targetDir.exists()) return false
            targetDir.deleteRecursively()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * No-Blackout guarantee when a downloaded R2 wallpaper is uninstalled while active:
     * falls back to the guaranteed offline bundled baseline (`THEME_25D_CYBERLAB`).
     */
    fun resolveNoBlackoutFallbackMode(
        currentThemeMode: String,
        activeR2WallpaperId: String,
        removedWallpaperId: String
    ): String {
        val activeClean = activeR2WallpaperId.trim()
        val removedClean = removedWallpaperId.trim()
        return if (activeClean.isNotEmpty() && activeClean.equals(removedClean, ignoreCase = true)) {
            WallpaperPrefs.DEFAULT_THEME_MODE
        } else {
            currentThemeMode.ifBlank { WallpaperPrefs.DEFAULT_THEME_MODE }
        }
    }

    private fun swapStagedSlotPackIntoVaultAtomic(
        vaultRootDir: File,
        slotDirName: String,
        itemId: String,
        packStageDir: File
    ) {
        val slotRoot = File(vaultRootDir, slotDirName)
        if (!slotRoot.exists()) slotRoot.mkdirs()
        val finalDir = File(slotRoot, itemId)
        if (!AssetSecurityValidator.isSafeDestination(slotRoot, finalDir)) {
            throw SecurityException("Destination escaped vault confinement")
        }
        val swapTmpDir = File(slotRoot, "$itemId.swap_tmp")
        val backupDir = File(slotRoot, "$itemId.swap_bak")

        deleteQuietly(swapTmpDir)
        deleteQuietly(backupDir)

        copyDirRecursive(packStageDir, swapTmpDir)
        var backedUp = false
        try {
            if (finalDir.exists()) {
                if (!finalDir.renameTo(backupDir)) {
                    throw IllegalStateException("Unable to back up existing slot pack")
                }
                backedUp = true
            }
            if (!swapTmpDir.renameTo(finalDir)) {
                copyDirRecursive(swapTmpDir, finalDir)
                deleteQuietly(swapTmpDir)
            }
            if (backedUp) deleteQuietly(backupDir)
            deleteQuietly(packStageDir)
        } catch (t: Throwable) {
            deleteQuietly(finalDir)
            if (backedUp && backupDir.exists()) {
                backupDir.renameTo(finalDir)
            }
            deleteQuietly(swapTmpDir)
            throw t
        }
    }

    private fun writePackReceiptFile(
        packStageDir: File,
        themeId: String,
        packVersion: String,
        filesCount: Int,
        totalBytes: Long
    ) {
        val obj = JSONObject().apply {
            put("schema", 1)
            put("themeId", themeId)
            put("packVersion", packVersion)
            put("filesInstalled", filesCount)
            put("totalBytes", totalBytes)
            put("installedAtMs", System.currentTimeMillis())
        }
        val receiptFile = File(packStageDir, PACK_RECEIPT_FILE)
        FileOutputStream(receiptFile).use { fos ->
            fos.write(obj.toString().toByteArray(Charsets.UTF_8))
            fos.flush()
        }
    }

    private fun swapStagedPackIntoVaultAtomic(
        vaultRootDir: File,
        themeId: String,
        packStageDir: File
    ) {
        val themesRoot = File(vaultRootDir, "themes")
        if (!themesRoot.exists()) themesRoot.mkdirs()
        val finalDir = File(themesRoot, themeId)
        val swapTmpDir = File(themesRoot, "${themeId}.swap_tmp")
        val backupDir = File(themesRoot, "${themeId}.swap_bak")

        deleteQuietly(swapTmpDir)
        deleteQuietly(backupDir)

        copyDirRecursive(packStageDir, swapTmpDir)
        var backedUp = false
        try {
            if (finalDir.exists()) {
                if (!finalDir.renameTo(backupDir)) {
                    throw IllegalStateException("Unable to move existing pack to backup")
                }
                backedUp = true
            }
            if (!swapTmpDir.renameTo(finalDir)) {
                copyDirRecursive(swapTmpDir, finalDir)
                deleteQuietly(swapTmpDir)
            }
            if (backedUp) deleteQuietly(backupDir)
            deleteQuietly(packStageDir)
        } catch (t: Throwable) {
            deleteQuietly(finalDir)
            if (backedUp && backupDir.exists()) {
                backupDir.renameTo(finalDir)
            }
            deleteQuietly(swapTmpDir)
            throw t
        }
    }

    private fun downloadBytesHttpsOnly(
        initialUrl: String,
        maxBytes: Long,
        onFraction: ((Float) -> Unit)?
    ): ByteArray {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (!PatchSecurityValidator.isValidHttpsUrl(currentUrl)) {
                throw SecurityException("Blocked non-HTTPS URL during R2 download")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("Accept", "*/*")
                setRequestProperty("User-Agent", "NIRA-LiveWallpaper-R2/3.5.7")
            }
            try {
                val code = conn.responseCode
                if (code in 301..303 || code == 307 || code == 308) {
                    val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (loc.isEmpty() || hop == MAX_REDIRECTS) {
                        throw IllegalStateException("Invalid or excessive HTTPS redirects ($code)")
                    }
                    val nextUrl = URL(URL(currentUrl), loc).toString()
                    if (!PatchSecurityValidator.isValidHttpsUrl(nextUrl)) {
                        throw SecurityException("Blocked downgrade redirect to HTTP")
                    }
                    currentUrl = nextUrl
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("HTTP $code from R2 server")
                }
                val contentLen = conn.contentLengthLong
                if (contentLen > maxBytes) {
                    throw SecurityException("Remote file exceeds limit ($contentLen bytes)")
                }
                conn.inputStream.use { input ->
                    val baos = ByteArrayOutputStream()
                    val buf = ByteArray(IO_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read.toLong()
                        if (total > maxBytes) {
                            throw SecurityException("Downloaded stream exceeded size limit")
                        }
                        baos.write(buf, 0, read)
                        if (contentLen > 0L) {
                            onFraction?.invoke((total.toFloat() / contentLen.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    return baos.toByteArray()
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Exceeded HTTPS redirect limit")
    }

    private fun copyDirRecursive(srcDir: File, dstDir: File) {
        if (!dstDir.exists()) dstDir.mkdirs()
        val children = srcDir.listFiles() ?: return
        for (child in children) {
            val target = File(dstDir, child.name)
            if (child.isDirectory) {
                copyDirRecursive(child, target)
            } else if (child.isFile) {
                target.parentFile?.mkdirs()
                FileInputStream(child).use { input ->
                    FileOutputStream(target).use { output ->
                        val buf = ByteArray(IO_BUFFER_BYTES)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                        }
                        output.flush()
                    }
                }
            }
        }
    }

    private fun bytesToHex(digest: ByteArray): String {
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(v.toString(16))
        }
        return sb.toString()
    }

    private fun deleteQuietly(file: File) {
        try {
            if (file.exists()) file.deleteRecursively()
        } catch (_: Throwable) {
        }
    }
}
// EOF_VERIFIED: ThemeCloudDownloadManager.kt
