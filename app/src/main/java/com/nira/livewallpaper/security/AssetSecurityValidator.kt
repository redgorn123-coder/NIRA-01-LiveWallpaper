package com.nira.livewallpaper.security

import android.graphics.BitmapFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale

/**
 * Online Security Hardening Phase 1 — Asset & Media Security Validator (V3.7.0 / VC 36).
 *
 * Pure-additive security gate kept separate from untouched `PatchSecurityValidator` (`PatchManifest.kt`):
 * - Canonical path confinement (`isSafeDestination`) blocking `..`, Zip Slip, and symlinks.
 * - Strict magic-byte validation for PNG, WebP, MP4 (`ftyp` + allowed ISO BMFF brands), and GLB v2 (<= 5 MB).
 * - Image decompression-bomb guard (`isWithinImageBounds`, default <= 2048 px) using
 *   `BitmapFactory.Options.inJustDecodeBounds = true` on Android with a pure-JVM PNG/WebP header fallback.
 * - Constant-time SHA-256 verification via `MessageDigest.isEqual`.
 * - 7-Gate `DIRECT_VIDEO_MP4` validator strictly scoped to `wallpapers/<wallId>/media_vN.mp4`
 *   (HTTPS host allowlist, <= 15 MB, SHA-256, `ftyp`, anti-executable header check, atomic staging-to-swap),
 *   while keeping `.mp4` blocked inside `.zip` packs and `.dex/.jar/.so/.apk/.sh` blocked everywhere.
 */
object AssetSecurityValidator {

    const val DEFAULT_MAX_IMAGE_DIM = 2048
    const val MAX_IMAGE_FILE_BYTES: Long = 8L * 1024L * 1024L
    const val MAX_DIRECT_VIDEO_BYTES: Long = 15L * 1024L * 1024L
    const val MAX_GLB_V2_BYTES: Long = 5L * 1024L * 1024L
    const val GLB_CHUNK_TYPE_JSON: Long = 0x4E4F534AL // "JSON" (little-endian)
    private const val IO_BUFFER_BYTES = 16 * 1024

    val ZIP_PACK_ALLOWED_EXTENSIONS: Set<String> = setOf("png", "webp", "json", "glsl")
    val ALWAYS_BLOCKED_EXTENSIONS: Set<String> = setOf(
        "dex", "jar", "so", "apk", "dll", "exe", "sh", "bat", "class", "bin", "js", "kt"
    )
    val ZIP_PACK_BLOCKED_EXTENSIONS: Set<String> = ALWAYS_BLOCKED_EXTENSIONS + setOf("mp4", "webm", "mov", "mkv")
    val ALLOWED_MP4_BRANDS: Set<String> = setOf("isom", "mp41", "mp42", "avc1")

    val PUBLIC_WILDCARD_R2_SUFFIXES: Set<String> = setOf(
        ".r2.dev",
        ".workers.dev",
        ".r2.cloudflarestorage.com"
    )

    val STRICT_PRODUCTION_ALLOWED_HOSTS: Set<String> = setOf(
        ".nira-assets.app"
    )

    val DEFAULT_R2_ALLOWED_HOSTS: Set<String> = setOf(
        ".r2.dev",
        ".workers.dev",
        ".r2.cloudflarestorage.com",
        ".nira-assets.app"
    )

    private val WALL_ID_REGEX = Regex("^[a-zA-Z0-9_-]{2,64}$")
    private val DIRECT_MEDIA_NAME_REGEX = Regex("^media_v[1-9][0-9]{0,4}\\.mp4$")
    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private val GLB_MAGIC = byteArrayOf(0x67, 0x6C, 0x54, 0x46) // "glTF"
    private val ELF_MAGIC = byteArrayOf(0x7F, 0x45, 0x4C, 0x46)
    private val DEX_MAGIC = byteArrayOf(0x64, 0x65, 0x78, 0x0A)
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    data class DirectVideoValidationResult(
        val allowed: Boolean,
        val failedGate: Int,
        val code: String,
        val detail: String,
        val installedFile: File? = null
    )

    /**
     * Enforces canonical path confinement and rejects symlinks anywhere along the target ancestry
     * under [vaultRoot].
     */
    fun isSafeDestination(vaultRoot: File, target: File): Boolean {
        return try {
            val rootCanonical = vaultRoot.canonicalFile
            val targetCanonical = target.canonicalFile
            val rootPrefix = rootCanonical.path + File.separator
            if (!targetCanonical.path.startsWith(rootPrefix)) return false
            if (hasSymlinkBetween(vaultRoot, target)) return false
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun hasSymlinkBetween(rootDir: File, target: File): Boolean {
        return try {
            val rootAbs = rootDir.absoluteFile.toPath().normalize()
            var cur = target.absoluteFile.toPath().normalize()
            if (Files.isSymbolicLink(rootAbs)) return true
            var steps = 0
            while (steps < 64) {
                if (Files.isSymbolicLink(cur)) return true
                if (cur == rootAbs) break
                val parent = cur.parent ?: break
                if (parent == cur) break
                cur = parent
                steps++
            }
            false
        } catch (_: Throwable) {
            true
        }
    }

    fun isValidVaultId(id: String?): Boolean {
        val clean = id?.trim().orEmpty()
        return WALL_ID_REGEX.matches(clean)
    }

    fun isValidDirectVideoFileName(fileName: String?): Boolean {
        val clean = fileName?.trim().orEmpty()
        return DIRECT_MEDIA_NAME_REGEX.matches(clean)
    }

    /**
     * Sanitizes a relative entry path inside a `.zip` pack:
     * - Blocks Zip Slip (`..`), `.`, leading `/`, `\`, NUL bytes, colon drive prefixes.
     * - Strictly blocks `.mp4`, `.dex`, `.jar`, `.so`, `.apk`, `.sh`, etc.
     * - Allows `.png`, `.webp`, `.json`, `.glsl` ONLY.
     */
    fun sanitizeZipPackEntryPath(rawPath: String): String? {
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
        val lower = normalized.lowercase(Locale.US)
        val dotIdx = lower.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx == lower.length - 1) return null
        val ext = lower.substring(dotIdx + 1)
        if (ext in ZIP_PACK_BLOCKED_EXTENSIONS) return null
        if (ext !in ZIP_PACK_ALLOWED_EXTENSIONS) return null
        return normalized
    }

    fun isBlockedExecutableOrScriptExtension(path: String): Boolean {
        val lower = path.trim().lowercase(Locale.US)
        val dotIdx = lower.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx == lower.length - 1) return false
        return lower.substring(dotIdx + 1) in ALWAYS_BLOCKED_EXTENSIONS
    }

    fun isValidPngMagic(bytes: ByteArray): Boolean {
        if (bytes.size < PNG_MAGIC.size) return false
        for (i in PNG_MAGIC.indices) {
            if (bytes[i] != PNG_MAGIC[i]) return false
        }
        return true
    }

    fun isValidWebpMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val isRiff = bytes[0] == 0x52.toByte() &&
            bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x46.toByte()
        val isWebp = bytes[8] == 0x57.toByte() &&
            bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() &&
            bytes[11] == 0x50.toByte()
        return isRiff && isWebp
    }

    /**
     * Validates an ISO BMFF MP4 header:
     * - Rejects ELF/DEX/ZIP/shebang headers.
     * - Requires `ftyp` box at offset 4..7 with valid box size >= 12.
     * - Requires major brand or one of the compatible brands to be in [ALLOWED_MP4_BRANDS]
     *   (`isom`, `mp41`, `mp42`, `avc1`).
     */
    fun isValidMp4Magic(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        if (startsWithForbiddenExecutableHeader(bytes)) return false
        val isFtyp = bytes[4] == 0x66.toByte() &&
            bytes[5] == 0x74.toByte() &&
            bytes[6] == 0x79.toByte() &&
            bytes[7] == 0x70.toByte()
        if (!isFtyp) return false

        val boxSize = readUInt32BE(bytes, 0)
        if (boxSize < 12L || boxSize > 1024L) return false

        val majorBrand = extractAsciiFourCc(bytes, 8) ?: return false
        if (majorBrand in ALLOWED_MP4_BRANDS) return true

        val scanLimit = minOf(boxSize.toInt(), bytes.size)
        var offset = 16
        while (offset + 4 <= scanLimit) {
            val compat = extractAsciiFourCc(bytes, offset)
            if (compat != null && compat in ALLOWED_MP4_BRANDS) return true
            offset += 4
        }
        return false
    }

    /**
     * Validates a binary glTF 2.0 (`.glb`) container header + first JSON chunk header:
     * - Reads >= 20 bytes, enforces `totalSizeBytes in 22L..MAX_GLB_V2_BYTES`
     * - Enforces `declaredLen == totalSizeBytes`
     * - Enforces first chunk type == `0x4E4F534AL` ("JSON"), `firstChunkLen >= 2L`,
     *   4-byte alignment (`firstChunkLen % 4L == 0L`), and `20L + firstChunkLen <= totalSizeBytes`.
     */
    fun isValidGlbV2(bytes: ByteArray, totalSizeBytes: Long = bytes.size.toLong()): Boolean {
        if (bytes.size < 20) return false
        if (totalSizeBytes < 22L || totalSizeBytes > MAX_GLB_V2_BYTES) return false
        for (i in GLB_MAGIC.indices) {
            if (bytes[i] != GLB_MAGIC[i]) return false
        }
        val version = readUInt32LE(bytes, 4)
        if (version != 2L) return false
        val declaredLen = readUInt32LE(bytes, 8)
        if (declaredLen != totalSizeBytes) return false
        val firstChunkLen = readUInt32LE(bytes, 12)
        val firstChunkType = readUInt32LE(bytes, 16)
        if (firstChunkType != GLB_CHUNK_TYPE_JSON) return false
        if (firstChunkLen < 2L || (firstChunkLen % 4L) != 0L) return false
        if (20L + firstChunkLen > totalSizeBytes) return false
        return true
    }

    fun isValidPngFile(file: File): Boolean = readHeaderBytes(file, 16)?.let { bytes: ByteArray -> isValidPngMagic(bytes) } == true

    fun isValidWebpFile(file: File): Boolean = readHeaderBytes(file, 16)?.let { bytes: ByteArray -> isValidWebpMagic(bytes) } == true

    fun isValidMp4File(file: File): Boolean = readHeaderBytes(file, 64)?.let { bytes: ByteArray -> isValidMp4Magic(bytes) } == true

    fun isValidGlbV2File(file: File): Boolean {
        if (!file.isFile) return false
        val len = file.length()
        if (len < 22L || len > MAX_GLB_V2_BYTES) return false
        val header = readHeaderBytes(file, 24) ?: return false
        return isValidGlbV2(header, len)
    }

    fun validateMagicBytesForExtension(relativePath: String, payload: ByteArray): Boolean {
        val lower = relativePath.trim().lowercase(Locale.US)
        return when {
            lower.endsWith(".png") -> isValidPngMagic(payload)
            lower.endsWith(".webp") -> isValidWebpMagic(payload)
            lower.endsWith(".glb") -> isValidGlbV2(payload, payload.size.toLong())
            lower.endsWith(".mp4") -> isValidMp4Magic(payload)
            lower.endsWith(".json") || lower.endsWith(".glsl") -> {
                payload.isNotEmpty() && !startsWithForbiddenExecutableHeader(payload)
            }
            else -> false
        }
    }

    /**
     * Guards against decompression bombs by probing image dimensions without decoding full pixels,
     * and enforces a hard <= 8 MB compressed file ceiling.
     * Uses `BitmapFactory.Options.inJustDecodeBounds = true` on Android and falls back to strict
     * PNG (`IHDR`) / WebP (`VP8`/`VP8L`/`VP8X`) header parsing when running on pure JVM stubs.
     */
    fun isWithinImageBounds(file: File, maxDim: Int = DEFAULT_MAX_IMAGE_DIM): Boolean {
        if (maxDim <= 0 || !file.isFile) return false
        val len = file.length()
        if (len <= 0L || len > MAX_IMAGE_FILE_BYTES) return false
        val header = readHeaderBytes(file, 64) ?: return false
        if (!isValidPngMagic(header) && !isValidWebpMagic(header)) return false

        try {
            val opts = BitmapFactory.Options()
            opts.inJustDecodeBounds = true
            BitmapFactory.decodeFile(file.absolutePath, opts)
            return opts.outWidth in 1..maxDim && opts.outHeight in 1..maxDim
        } catch (_: RuntimeException) {
            // Pure-JVM android.jar stub throws RuntimeException("Method ... not mocked")
        } catch (_: UnsatisfiedLinkError) {
            // Pure-JVM fallback when native libandroid_runtime is absent
        }

        val dims = parseImageDimensionsFromHeader(header) ?: return false
        return dims.first in 1..maxDim && dims.second in 1..maxDim
    }

    /**
     * Pure-Kotlin PNG (`IHDR`) & WebP (`VP8 `, `VP8L`, `VP8X`) dimension probe.
     */
    fun parseImageDimensionsFromHeader(bytes: ByteArray): Pair<Int, Int>? {
        if (isValidPngMagic(bytes)) {
            if (bytes.size < 24) return null
            val isIhdr = bytes[12] == 0x49.toByte() &&
                bytes[13] == 0x48.toByte() &&
                bytes[14] == 0x44.toByte() &&
                bytes[15] == 0x52.toByte()
            if (!isIhdr) return null
            val w = readUInt32BE(bytes, 16)
            val h = readUInt32BE(bytes, 20)
            if (w <= 0L || h <= 0L || w > Int.MAX_VALUE || h > Int.MAX_VALUE) return null
            return w.toInt() to h.toInt()
        }
        if (isValidWebpMagic(bytes)) {
            if (bytes.size < 30) return null
            val chunkTag = extractAsciiFourCc(bytes, 12) ?: return null
            return when (chunkTag) {
                "VP8X" -> {
                    if (bytes.size < 30) return null
                    val wMinus1 = readUInt24LE(bytes, 24)
                    val hMinus1 = readUInt24LE(bytes, 27)
                    (wMinus1 + 1) to (hMinus1 + 1)
                }
                "VP8L" -> {
                    if (bytes.size < 25 || bytes[20] != 0x2F.toByte()) return null
                    val b0 = bytes[21].toInt() and 0xFF
                    val b1 = bytes[22].toInt() and 0xFF
                    val b2 = bytes[23].toInt() and 0xFF
                    val b3 = bytes[24].toInt() and 0xFF
                    val bits = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                    val w = (bits and 0x3FFF) + 1
                    val h = ((bits ushr 14) and 0x3FFF) + 1
                    w to h
                }
                "VP8 " -> {
                    if (bytes.size < 30) return null
                    val startOk = bytes[23] == 0x9D.toByte() &&
                        bytes[24] == 0x01.toByte() &&
                        bytes[25] == 0x2A.toByte()
                    if (!startOk) return null
                    val w = ((bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0xFF) shl 8)) and 0x3FFF
                    val h = ((bytes[28].toInt() and 0xFF) or ((bytes[29].toInt() and 0xFF) shl 8)) and 0x3FFF
                    if (w <= 0 || h <= 0) null else (w to h)
                }
                else -> null
            }
        }
        return null
    }

    fun isValidSha256Hex(expectedHex: String?): Boolean {
        val clean = expectedHex?.trim()?.lowercase(Locale.US).orEmpty()
        if (clean.length != 64) return false
        for (ch in clean) {
            val ok = (ch in '0'..'9') || (ch in 'a'..'f')
            if (!ok) return false
        }
        return true
    }

    fun computeSha256Bytes(payload: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(payload)
    }

    fun computeFileSha256Bytes(file: File): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input: FileInputStream ->
            val buf = ByteArray(IO_BUFFER_BYTES)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest()
    }

    fun bytesToHexLower(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(v.toString(16))
        }
        return sb.toString()
    }

    fun hexToBytes(hex: String): ByteArray? {
        val clean = hex.trim().lowercase(Locale.US)
        if (clean.length % 2 != 0 || clean.isEmpty()) return null
        val out = ByteArray(clean.length / 2)
        var i = 0
        while (i < clean.length) {
            val hi = Character.digit(clean[i], 16)
            val lo = Character.digit(clean[i + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i / 2] = ((hi shl 4) or lo).toByte()
            i += 2
        }
        return out
    }

    /**
     * Constant-time SHA-256 digest comparison via `MessageDigest.isEqual`.
     */
    fun sha256MatchesConstantTime(actualDigest: ByteArray, expectedHex: String): Boolean {
        if (!isValidSha256Hex(expectedHex)) return false
        val expectedBytes = hexToBytes(expectedHex) ?: return false
        if (actualDigest.size != 32 || expectedBytes.size != 32) return false
        return MessageDigest.isEqual(actualDigest, expectedBytes)
    }

    fun verifyFileSha256ConstantTime(file: File, expectedHex: String): Boolean {
        if (!file.isFile) return false
        return try {
            val actual = computeFileSha256Bytes(file)
            sha256MatchesConstantTime(actual, expectedHex)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Resolves allowed R2 hosts. When [productionStrictHostLock] is true (Queue 9C production rollout),
     * public shared wildcards (`.r2.dev`, `.workers.dev`, `.r2.cloudflarestorage.com`) and example domains
     * are strictly stripped so only pinned production domains (e.g. `cdn.nira-assets.app` / `.nira-assets.app`) pass.
     */
    fun resolveAllowedR2Hosts(
        productionStrictHostLock: Boolean,
        pinnedProductionHosts: Set<String> = STRICT_PRODUCTION_ALLOWED_HOSTS
    ): Set<String> {
        if (!productionStrictHostLock) return DEFAULT_R2_ALLOWED_HOSTS
        val locked = LinkedHashSet<String>()
        for (raw in pinnedProductionHosts) {
            val norm = raw.trim().lowercase(Locale.US)
            if (norm.isEmpty()) continue
            if (norm in PUBLIC_WILDCARD_R2_SUFFIXES) continue
            if (norm == "example.com" || norm.endsWith(".example.com")) continue
            locked.add(norm)
        }
        return locked
    }

    /**
     * Queue 9C Production Host Lock: verifies [rawUrl] is HTTPS and matches only pinned production
     * hostnames (strictly rejecting `.r2.dev`, `.workers.dev`, `.r2.cloudflarestorage.com`, and `*.example.com`).
     */
    fun isAllowedProductionHttpsHost(
        rawUrl: String?,
        pinnedProductionHosts: Set<String> = STRICT_PRODUCTION_ALLOWED_HOSTS
    ): Boolean {
        val strictHosts = resolveAllowedR2Hosts(
            productionStrictHostLock = true,
            pinnedProductionHosts = pinnedProductionHosts
        )
        return strictHosts.isNotEmpty() && isAllowedHttpsHost(rawUrl, strictHosts)
    }

    /**
     * Enforces HTTPS-only URL + strict host allowlist matching (exact host or `.suffix` match).
     */
    fun isAllowedHttpsHost(
        rawUrl: String?,
        allowedHosts: Set<String> = DEFAULT_R2_ALLOWED_HOSTS
    ): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        return try {
            val uri = URI(trimmed)
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            if (!uri.userInfo.isNullOrEmpty()) return false
            val host = uri.host?.trim()?.lowercase(Locale.US).orEmpty()
            if (host.isEmpty() || host == "localhost") return false
            for (rule in allowedHosts) {
                val normRule = rule.trim().lowercase(Locale.US)
                if (normRule.isEmpty()) continue
                if (normRule.startsWith(".")) {
                    if (host.endsWith(normRule) && host.length > normRule.length) return true
                } else {
                    if (host == normRule) return true
                }
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Streaming 7-Gate `DIRECT_VIDEO_MP4` validator & atomic installer (V3.7.5 — Zero 15 MB heap copy).
     * Strictly targets `<vaultRootDir>/wallpapers/<wallId>/<media_vN.mp4>`, runs `fd.sync()` before `renameTo()`,
     * and never buffers the entire MP4 in RAM.
     */
    fun validateAndInstallDirectVideoMp4Atomic(
        vaultRootDir: File,
        stagingRootDir: File,
        wallId: String,
        mediaFileName: String,
        sourceUrl: String,
        stagedFile: File,
        expectedSha256Hex: String,
        allowedHosts: Set<String> = DEFAULT_R2_ALLOWED_HOSTS
    ): DirectVideoValidationResult {
        // Gate 1: Strict wallId & media_vN.mp4 filename
        val cleanWallId = wallId.trim()
        val cleanMediaName = mediaFileName.trim()
        if (!isValidVaultId(cleanWallId)) {
            return DirectVideoValidationResult(false, 1, "GATE1_INVALID_WALL_ID", "Invalid wallId")
        }
        if (!isValidDirectVideoFileName(cleanMediaName)) {
            return DirectVideoValidationResult(false, 1, "GATE1_INVALID_MEDIA_NAME", "Expected media_vN.mp4")
        }

        // Gate 2: HTTPS-only URL + strict host allowlist
        if (!isAllowedHttpsHost(sourceUrl, allowedHosts)) {
            return DirectVideoValidationResult(false, 2, "GATE2_HOST_BLOCKED", "Blocked non-HTTPS or disallowed host")
        }

        // Gate 3: Strict <= 15 MB size ceiling
        if (!stagedFile.isFile) {
            return DirectVideoValidationResult(false, 3, "GATE3_STAGED_MISSING", "Staged MP4 file missing")
        }
        val sizeBytes = stagedFile.length()
        if (sizeBytes < 12L || sizeBytes > MAX_DIRECT_VIDEO_BYTES) {
            return DirectVideoValidationResult(false, 3, "GATE3_SIZE_OUT_OF_BOUNDS", "MP4 size exceeds 15 MB or empty")
        }

        // Gate 4: Constant-time streaming SHA-256 verification via MessageDigest.isEqual
        if (!verifyFileSha256ConstantTime(stagedFile, expectedSha256Hex)) {
            return DirectVideoValidationResult(false, 4, "GATE4_SHA256_MISMATCH", "SHA-256 mismatch")
        }

        // Gate 5: Strict ISO BMFF `ftyp` magic bytes + allowed brands (isom/mp41/mp42/avc1)
        val header = readHeaderBytes(stagedFile, 64)
        if (header == null || !isValidMp4Magic(header)) {
            return DirectVideoValidationResult(false, 5, "GATE5_INVALID_MP4_MAGIC", "Invalid MP4 ftyp magic or brand")
        }

        // Gate 6: Anti-executable header & canonical vault destination confinement
        if (startsWithForbiddenExecutableHeader(header)) {
            return DirectVideoValidationResult(false, 6, "GATE6_FORBIDDEN_EXECUTABLE", "Executable header blocked")
        }
        val wallDir = File(File(vaultRootDir, "wallpapers"), cleanWallId)
        val finalFile = File(wallDir, cleanMediaName)
        if (!isSafeDestination(vaultRootDir, finalFile)) {
            return DirectVideoValidationResult(false, 6, "GATE6_PATH_ESCAPE", "Destination escaped vault confinement")
        }

        // Gate 7: Streaming copy to swapTmp + fd.sync() + atomic rename into nira_vault/wallpapers/<wallId>/
        val swapTmp = File(wallDir, "$cleanMediaName.swap_tmp")
        val swapBak = File(wallDir, "$cleanMediaName.swap_bak")
        return try {
            if (!stagingRootDir.exists()) stagingRootDir.mkdirs()
            wallDir.mkdirs()
            if (!isSafeDestination(vaultRootDir, finalFile)) {
                return DirectVideoValidationResult(false, 7, "GATE7_CONFINEMENT_FAIL", "Post-mkdir confinement failed")
            }
            if (swapTmp.exists()) swapTmp.delete()
            if (swapBak.exists()) swapBak.delete()

            FileInputStream(stagedFile).use { input: FileInputStream ->
                FileOutputStream(swapTmp).use { output: FileOutputStream ->
                    val buf = ByteArray(IO_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                    output.flush()
                    try {
                        output.fd.sync()
                    } catch (_: Throwable) {
                    }
                }
            }

            if (!isValidMp4File(swapTmp) || !verifyFileSha256ConstantTime(swapTmp, expectedSha256Hex)) {
                swapTmp.delete()
                return DirectVideoValidationResult(false, 7, "GATE7_SWAP_VERIFY_FAIL", "Swapped temp verification failed")
            }

            var backedUp = false
            try {
                if (finalFile.exists()) {
                    if (!finalFile.renameTo(swapBak)) {
                        throw IllegalStateException("Cannot back up existing wallpaper media")
                    }
                    backedUp = true
                }
                if (!swapTmp.renameTo(finalFile)) {
                    throw IllegalStateException("Atomic rename to final wallpaper failed")
                }
                if (backedUp && swapBak.exists()) swapBak.delete()
            } catch (swapErr: Throwable) {
                if (finalFile.exists()) finalFile.delete()
                if (backedUp && swapBak.exists()) swapBak.renameTo(finalFile)
                if (swapTmp.exists()) swapTmp.delete()
                throw swapErr
            }

            DirectVideoValidationResult(
                allowed = true,
                failedGate = 0,
                code = "DIRECT_MP4_OK",
                detail = "Verified all 7 gates (streaming + fsync) and swapped atomically",
                installedFile = finalFile
            )
        } catch (t: Throwable) {
            if (swapTmp.exists()) swapTmp.delete()
            DirectVideoValidationResult(
                allowed = false,
                failedGate = 7,
                code = "GATE7_ATOMIC_SWAP_FAIL",
                detail = (t.message ?: t.javaClass.simpleName).take(80)
            )
        }
    }

    /**
     * Executes all 7 security gates for `DIRECT_VIDEO_MP4` strictly targeting
     * `<vaultRoot>/wallpapers/<wallId>/<media_vN.mp4>` and swaps atomically on success.
     */
    fun validateAndInstallDirectVideoMp4Atomic(
        vaultRootDir: File,
        stagingRootDir: File,
        wallId: String,
        mediaFileName: String,
        sourceUrl: String,
        mp4Bytes: ByteArray,
        expectedSha256Hex: String,
        allowedHosts: Set<String> = DEFAULT_R2_ALLOWED_HOSTS
    ): DirectVideoValidationResult {
        // Gate 1: Strict wallId & media_vN.mp4 filename & canonical target path confinement
        val cleanWallId = wallId.trim()
        val cleanMediaName = mediaFileName.trim()
        if (!isValidVaultId(cleanWallId)) {
            return DirectVideoValidationResult(false, 1, "GATE1_INVALID_WALL_ID", "Invalid wallId")
        }
        if (!isValidDirectVideoFileName(cleanMediaName)) {
            return DirectVideoValidationResult(false, 1, "GATE1_INVALID_MEDIA_NAME", "Expected media_vN.mp4")
        }

        // Gate 2: HTTPS-only URL + strict host allowlist
        if (!isAllowedHttpsHost(sourceUrl, allowedHosts)) {
            return DirectVideoValidationResult(false, 2, "GATE2_HOST_BLOCKED", "Blocked non-HTTPS or disallowed host")
        }

        // Gate 3: Strict <= 15 MB size ceiling
        val sizeBytes = mp4Bytes.size.toLong()
        if (sizeBytes < 12L || sizeBytes > MAX_DIRECT_VIDEO_BYTES) {
            return DirectVideoValidationResult(false, 3, "GATE3_SIZE_OUT_OF_BOUNDS", "MP4 size exceeds 15 MB or empty")
        }

        // Gate 4: Constant-time SHA-256 verification via MessageDigest.isEqual
        val actualDigest = computeSha256Bytes(mp4Bytes)
        if (!sha256MatchesConstantTime(actualDigest, expectedSha256Hex)) {
            return DirectVideoValidationResult(false, 4, "GATE4_SHA256_MISMATCH", "SHA-256 mismatch")
        }

        // Gate 5: Strict ISO BMFF `ftyp` magic bytes + allowed brands (isom/mp41/mp42/avc1)
        if (!isValidMp4Magic(mp4Bytes)) {
            return DirectVideoValidationResult(false, 5, "GATE5_INVALID_MP4_MAGIC", "Invalid MP4 ftyp magic or brand")
        }

        // Gate 6: Anti-executable header & canonical vault destination confinement
        if (startsWithForbiddenExecutableHeader(mp4Bytes)) {
            return DirectVideoValidationResult(false, 6, "GATE6_FORBIDDEN_EXECUTABLE", "Executable header blocked")
        }
        val wallDir = File(File(vaultRootDir, "wallpapers"), cleanWallId)
        val finalFile = File(wallDir, cleanMediaName)
        if (!isSafeDestination(vaultRootDir, finalFile)) {
            return DirectVideoValidationResult(false, 6, "GATE6_PATH_ESCAPE", "Destination escaped vault confinement")
        }

        // Gate 7: Atomic staging-to-swap into nira_vault/wallpapers/<wallId>/
        val stageDir = File(File(stagingRootDir, "wallpapers"), cleanWallId)
        val stageFile = File(stageDir, "$cleanMediaName.stage")
        val swapTmp = File(wallDir, "$cleanMediaName.swap_tmp")
        val swapBak = File(wallDir, "$cleanMediaName.swap_bak")
        return try {
            stageDir.mkdirs()
            FileOutputStream(stageFile).use { fos: FileOutputStream ->
                fos.write(mp4Bytes)
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Throwable) {
                }
            }
            if (!isValidMp4File(stageFile) || !verifyFileSha256ConstantTime(stageFile, expectedSha256Hex)) {
                stageFile.delete()
                return DirectVideoValidationResult(false, 7, "GATE7_STAGE_VERIFY_FAIL", "Staged verification failed")
            }

            wallDir.mkdirs()
            if (!isSafeDestination(vaultRootDir, finalFile)) {
                stageFile.delete()
                return DirectVideoValidationResult(false, 7, "GATE7_CONFINEMENT_FAIL", "Post-mkdir confinement failed")
            }
            if (swapTmp.exists()) swapTmp.delete()
            if (swapBak.exists()) swapBak.delete()

            FileInputStream(stageFile).use { input: FileInputStream ->
                FileOutputStream(swapTmp).use { output: FileOutputStream ->
                    val buf = ByteArray(IO_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                    output.flush()
                    try {
                        output.fd.sync()
                    } catch (_: Throwable) {
                    }
                }
            }

            var backedUp = false
            try {
                if (finalFile.exists()) {
                    if (!finalFile.renameTo(swapBak)) {
                        throw IllegalStateException("Cannot back up existing wallpaper media")
                    }
                    backedUp = true
                }
                if (!swapTmp.renameTo(finalFile)) {
                    throw IllegalStateException("Atomic rename to final wallpaper failed")
                }
                if (backedUp && swapBak.exists()) swapBak.delete()
                stageFile.delete()
            } catch (swapErr: Throwable) {
                if (finalFile.exists()) finalFile.delete()
                if (backedUp && swapBak.exists()) swapBak.renameTo(finalFile)
                if (swapTmp.exists()) swapTmp.delete()
                if (stageFile.exists()) stageFile.delete()
                throw swapErr
            }

            DirectVideoValidationResult(
                allowed = true,
                failedGate = 0,
                code = "DIRECT_MP4_OK",
                detail = "Verified all 7 gates and swapped atomically",
                installedFile = finalFile
            )
        } catch (t: Throwable) {
            if (stageFile.exists()) stageFile.delete()
            if (swapTmp.exists()) swapTmp.delete()
            DirectVideoValidationResult(
                allowed = false,
                failedGate = 7,
                code = "GATE7_ATOMIC_SWAP_FAIL",
                detail = (t.message ?: t.javaClass.simpleName).take(80)
            )
        }
    }

    private fun startsWithForbiddenExecutableHeader(bytes: ByteArray): Boolean {
        if (bytes.size >= 4) {
            if (matchesPrefix(bytes, ELF_MAGIC)) return true
            if (matchesPrefix(bytes, DEX_MAGIC)) return true
            if (matchesPrefix(bytes, ZIP_MAGIC)) return true
        }
        if (bytes.size >= 2 && bytes[0] == 0x23.toByte() && bytes[1] == 0x21.toByte()) {
            return true // "#!" shell script
        }
        return false
    }

    private fun matchesPrefix(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) {
            if (bytes[i] != prefix[i]) return false
        }
        return true
    }

    private fun readHeaderBytes(file: File, maxBytes: Int): ByteArray? {
        if (!file.isFile || file.length() <= 0L) return null
        return try {
            val toRead = minOf(file.length(), maxBytes.toLong()).toInt()
            val buf = ByteArray(toRead)
            FileInputStream(file).use { input: FileInputStream ->
                var offset = 0
                while (offset < toRead) {
                    val r = input.read(buf, offset, toRead - offset)
                    if (r <= 0) break
                    offset += r
                }
                if (offset == toRead) buf else buf.copyOf(offset)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readUInt32BE(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
    }

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Long {
        return (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
    }

    private fun readUInt24LE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16)
    }

    private fun extractAsciiFourCc(bytes: ByteArray, offset: Int): String? {
        if (offset + 4 > bytes.size) return null
        val chars = CharArray(4)
        for (i in 0 until 4) {
            val v = bytes[offset + i].toInt() and 0xFF
            if (v !in 0x20..0x7E) return null
            chars[i] = v.toChar()
        }
        return String(chars)
    }
}
// EOF_VERIFIED: AssetSecurityValidator.kt
