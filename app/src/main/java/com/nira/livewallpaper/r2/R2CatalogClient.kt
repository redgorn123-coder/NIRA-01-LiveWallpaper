package com.nira.livewallpaper.r2

import com.nira.livewallpaper.security.AssetSecurityValidator
import com.nira.livewallpaper.security.CatalogSignatureVerifier
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Cloudflare R2 Multi-Catalog Client & Bounded Preview Cache (V3.7.0 / VC 36).
 *
 * - Strictly invoked ONLY from MainActivity / background I/O threads (NEVER from NiraWallpaperService).
 * - Pure Android `HttpURLConnection`, HTTPS-only, `8_000` ms connect/read timeout, max 3 HTTPS redirects
 *   with zero cleartext downgrade, `ETag` / `If-None-Match` HTTP 304 conditional skip, `0` new dependencies.
 * - Integrates optional Ed25519 `.sig` verification via [CatalogSignatureVerifier] (API 26-36 + JVM safe).
 * - Supports `PUBLIC_CDN` and `PROTECTED_WORKER_SIGNED` delivery modes with `0` embedded R2 keys/secrets.
 * - Enforces a bounded preview thumbnail cache (`<= 40 MB`, LRU eviction) with canonical confinement
 *   and image magic-byte / `<= 2048px` decompression-bomb checks.
 */
object R2CatalogClient {

    const val CONNECT_TIMEOUT_MS = 8_000
    const val READ_TIMEOUT_MS = 8_000
    const val MAX_REDIRECTS = 3
    const val MAX_INDEX_BYTES: Long = 256L * 1024L
    const val MAX_SHARD_BYTES: Long = 4L * 1024L * 1024L
    const val MAX_SIG_BYTES: Long = 4L * 1024L
    const val MAX_PREVIEW_ITEM_BYTES: Long = 2L * 1024L * 1024L
    const val MAX_PREVIEW_CACHE_BYTES: Long = 40L * 1024L * 1024L
    const val PREVIEW_CACHE_DIR_NAME = "r2_preview_cache"
    const val DEFAULT_PAGE_SIZE = R2CatalogParser.DEFAULT_PAGE_SIZE
    private const val IO_BUFFER_BYTES = 16 * 1024

    enum class FetchStatus {
        OK_200,
        NOT_MODIFIED_304,
        ERROR_INVALID_URL,
        ERROR_SIGNATURE_REJECTED,
        ERROR_SHA256_MISMATCH,
        ERROR_PARSE_FAILED,
        ERROR_HTTP_OR_IO
    }

    data class HttpResponseData(
        val code: Int,
        val body: ByteArray,
        val etag: String
    )

    interface HttpTransport {
        fun getHttps(url: String, ifNoneMatch: String?, maxBytes: Long): HttpResponseData
    }

    data class IndexFetchResult(
        val status: FetchStatus,
        val index: R2CatalogIndex?,
        val etag: String,
        val sigStatus: CatalogSignatureVerifier.VerifyStatus,
        val detail: String = ""
    )

    data class ShardFetchResult(
        val status: FetchStatus,
        val shard: R2CatalogShard?,
        val etag: String,
        val detail: String = ""
    )

    data class SignedDownloadTicket(
        val signedUrl: String,
        val expiresAtEpochSec: Long,
        val sha256: String
    )

    data class PreviewCacheTrimReport(
        val bytesBefore: Long,
        val bytesAfter: Long,
        val evictedCount: Int
    )

    val defaultHttpsTransport: HttpTransport = object : HttpTransport {
        override fun getHttps(url: String, ifNoneMatch: String?, maxBytes: Long): HttpResponseData {
            return executeHttpsGet(url, ifNoneMatch, maxBytes)
        }
    }

    fun resolveHttpsRelativeUrl(baseUrl: String, relativeOrFull: String): String? {
        val raw = relativeOrFull.trim()
        if (raw.isEmpty()) return null
        return try {
            val resolved = if (raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)) {
                raw
            } else if (baseUrl.isNotBlank()) {
                URL(URL(baseUrl), raw).toString()
            } else {
                ""
            }
            if (isValidHttpsUrl(resolved)) resolved else null
        } catch (_: Throwable) {
            null
        }
    }

    fun isValidHttpsUrl(rawUrl: String?): Boolean {
        val clean = rawUrl?.trim().orEmpty()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        return try {
            val parsed = URL(clean)
            parsed.protocol.equals("https", ignoreCase = true) && !parsed.host.isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Fetches `catalog/index_v1.json` via HTTPS with conditional `If-None-Match` ETag skip
     * and optional Ed25519 `.sig` signature verification.
     */
    fun fetchCatalogIndex(
        indexUrl: String,
        cachedEtag: String? = null,
        publicKeyEncoded: String = CatalogSignatureVerifier.DEFAULT_PUBLIC_KEY_HEX,
        requireSignature: Boolean = false,
        transport: HttpTransport = defaultHttpsTransport
    ): IndexFetchResult {
        val cleanUrl = indexUrl.trim()
        if (!isValidHttpsUrl(cleanUrl)) {
            return IndexFetchResult(
                status = FetchStatus.ERROR_INVALID_URL,
                index = null,
                etag = cachedEtag.orEmpty(),
                sigStatus = CatalogSignatureVerifier.VerifyStatus.UNCONFIGURED_SKIP,
                detail = "Non-HTTPS index URL rejected"
            )
        }

        return try {
            val resp = transport.getHttps(cleanUrl, cachedEtag?.trim()?.takeIf { it.isNotEmpty() }, MAX_INDEX_BYTES)
            if (resp.code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return IndexFetchResult(
                    status = FetchStatus.NOT_MODIFIED_304,
                    index = null,
                    etag = resp.etag.ifEmpty { cachedEtag.orEmpty() },
                    sigStatus = CatalogSignatureVerifier.VerifyStatus.UNCONFIGURED_SKIP,
                    detail = "ETag matched (HTTP 304)"
                )
            }
            if (resp.code != HttpURLConnection.HTTP_OK) {
                return IndexFetchResult(
                    status = FetchStatus.ERROR_HTTP_OR_IO,
                    index = null,
                    etag = cachedEtag.orEmpty(),
                    sigStatus = CatalogSignatureVerifier.VerifyStatus.UNCONFIGURED_SKIP,
                    detail = "HTTP ${resp.code}"
                )
            }

            val parsed = R2CatalogParser.parseIndexJson(resp.body.toString(Charsets.UTF_8))
                ?: return IndexFetchResult(
                    status = FetchStatus.ERROR_PARSE_FAILED,
                    index = null,
                    etag = resp.etag,
                    sigStatus = CatalogSignatureVerifier.VerifyStatus.UNCONFIGURED_SKIP,
                    detail = "Malformed index_v1.json"
                )

            // Optional Ed25519 detached .sig or inline signature verification
            val cleanPubKey = publicKeyEncoded.trim()
            val sigEncoded = if (cleanPubKey.isNotEmpty() || requireSignature) {
                resolveIndexSignature(parsed, cleanUrl, transport)
            } else {
                parsed.signature
            }
            val sigResult = CatalogSignatureVerifier.verifyCatalogPayload(
                payloadBytes = resp.body,
                signatureEncoded = sigEncoded,
                publicKeyEncoded = cleanPubKey,
                requireSignature = requireSignature
            )
            if (!sigResult.accepted) {
                return IndexFetchResult(
                    status = FetchStatus.ERROR_SIGNATURE_REJECTED,
                    index = null,
                    etag = cachedEtag.orEmpty(),
                    sigStatus = sigResult.status,
                    detail = "Ed25519 verification failed: ${sigResult.status.name}"
                )
            }

            IndexFetchResult(
                status = FetchStatus.OK_200,
                index = parsed,
                etag = resp.etag,
                sigStatus = sigResult.status,
                detail = "Loaded ${parsed.shards.size} shards (${parsed.totalItems} items)"
            )
        } catch (t: Throwable) {
            IndexFetchResult(
                status = FetchStatus.ERROR_HTTP_OR_IO,
                index = null,
                etag = cachedEtag.orEmpty(),
                sigStatus = CatalogSignatureVerifier.VerifyStatus.UNCONFIGURED_SKIP,
                detail = (t.message ?: t.javaClass.simpleName).take(80)
            )
        }
    }

    /**
     * Fetches one of the 4 sharded catalogs (`themes_v1.json`, `wallpapers_v1.json`,
     * `icons_v1.json`, `companions_v1.json`) with ETag conditional skip and optional SHA-256 check.
     */
    fun fetchCatalogShard(
        index: R2CatalogIndex,
        shardType: R2CatalogShardType,
        cachedEtag: String? = null,
        transport: HttpTransport = defaultHttpsTransport
    ): ShardFetchResult {
        val shardRef = index.shards[shardType]
            ?: return ShardFetchResult(
                status = FetchStatus.ERROR_PARSE_FAILED,
                shard = null,
                etag = cachedEtag.orEmpty(),
                detail = "Missing shard reference for ${shardType.key}"
            )
        val shardUrl = resolveHttpsRelativeUrl(index.r2BaseUrl, shardRef.path)
            ?: return ShardFetchResult(
                status = FetchStatus.ERROR_INVALID_URL,
                shard = null,
                etag = cachedEtag.orEmpty(),
                detail = "Invalid shard HTTPS URL"
            )

        return try {
            val resp = transport.getHttps(shardUrl, cachedEtag?.trim()?.takeIf { it.isNotEmpty() }, MAX_SHARD_BYTES)
            if (resp.code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return ShardFetchResult(
                    status = FetchStatus.NOT_MODIFIED_304,
                    shard = null,
                    etag = resp.etag.ifEmpty { cachedEtag.orEmpty() },
                    detail = "Shard ETag matched (HTTP 304)"
                )
            }
            if (resp.code != HttpURLConnection.HTTP_OK) {
                return ShardFetchResult(
                    status = FetchStatus.ERROR_HTTP_OR_IO,
                    shard = null,
                    etag = cachedEtag.orEmpty(),
                    detail = "HTTP ${resp.code}"
                )
            }

            if (shardRef.sha256.isNotEmpty()) {
                val actualDigest = AssetSecurityValidator.computeSha256Bytes(resp.body)
                if (!AssetSecurityValidator.sha256MatchesConstantTime(actualDigest, shardRef.sha256)) {
                    return ShardFetchResult(
                        status = FetchStatus.ERROR_SHA256_MISMATCH,
                        shard = null,
                        etag = cachedEtag.orEmpty(),
                        detail = "Shard SHA-256 mismatch for ${shardType.key}"
                    )
                }
            }

            val parsed = R2CatalogParser.parseShardJson(resp.body.toString(Charsets.UTF_8), shardType)
                ?: return ShardFetchResult(
                    status = FetchStatus.ERROR_PARSE_FAILED,
                    shard = null,
                    etag = resp.etag,
                    detail = "Malformed shard JSON for ${shardType.key}"
                )

            ShardFetchResult(
                status = FetchStatus.OK_200,
                shard = parsed,
                etag = resp.etag,
                detail = "Loaded ${parsed.items.size} items"
            )
        } catch (t: Throwable) {
            ShardFetchResult(
                status = FetchStatus.ERROR_HTTP_OR_IO,
                shard = null,
                etag = cachedEtag.orEmpty(),
                detail = (t.message ?: t.javaClass.simpleName).take(80)
            )
        }
    }

    /**
     * Resolves an item's asset download URL for `PUBLIC_CDN`, or returns `null` when
     * `PROTECTED_WORKER_SIGNED` requires calling the signed-URL Worker first (zero client R2 secrets).
     */
    fun resolvePublicDownloadUrl(index: R2CatalogIndex, item: R2CatalogItem): String? {
        if (item.deliveryMode != R2DeliveryMode.PUBLIC_CDN) return null
        return resolveHttpsRelativeUrl(index.r2BaseUrl, item.assetUrl)
    }

    /**
     * Builds the Zero-Secret JSON request contract for `PROTECTED_WORKER_SIGNED` commercial packs.
     */
    fun buildSignedUrlRequestJson(
        item: R2CatalogItem,
        packageName: String,
        appVersionCode: Int,
        entitlementProof: String
    ): String {
        val obj = JSONObject()
        obj.put("schemaVersion", 1)
        obj.put("packageName", packageName.trim())
        obj.put("appVersionCode", appVersionCode)
        obj.put("shard", item.shardType.key)
        obj.put("itemId", item.id)
        obj.put("assetPath", item.assetUrl)
        obj.put("deliveryMode", item.deliveryMode.name)
        obj.put("skuId", item.skuId)
        obj.put("entitlementProof", entitlementProof.trim())
        return obj.toString()
    }

    fun parseSignedUrlResponseJson(rawJson: String?): SignedDownloadTicket? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(rawJson)
            if (!obj.optBoolean("ok", false)) return null
            val signedUrl = obj.optString("signedUrl", "").trim()
            if (!isValidHttpsUrl(signedUrl)) return null
            val exp = obj.optLong("expiresAtEpochSec", 0L)
            if (exp <= 0L) return null
            val sha = obj.optString("sha256", "").trim().lowercase(Locale.US)
            SignedDownloadTicket(signedUrl = signedUrl, expiresAtEpochSec = exp, sha256 = sha)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Stores a verified PNG/WebP preview thumbnail inside `<cacheRoot>/r2_preview_cache/`
     * and enforces the bounded `<= 40 MB` LRU cap.
     */
    fun putPreviewThumbnailBounded(
        cacheRootDir: File,
        itemId: String,
        extension: String,
        imageBytes: ByteArray,
        maxCacheBytes: Long = MAX_PREVIEW_CACHE_BYTES
    ): File? {
        if (!AssetSecurityValidator.isValidVaultId(itemId)) return null
        val cleanExt = extension.trim().lowercase(Locale.US)
        if (cleanExt != "png" && cleanExt != "webp") return null
        if (imageBytes.isEmpty() || imageBytes.size.toLong() > MAX_PREVIEW_ITEM_BYTES) return null
        val magicOk = if (cleanExt == "png") {
            AssetSecurityValidator.isValidPngMagic(imageBytes)
        } else {
            AssetSecurityValidator.isValidWebpMagic(imageBytes)
        }
        if (!magicOk) return null

        val previewDir = File(cacheRootDir, PREVIEW_CACHE_DIR_NAME)
        if (!previewDir.exists()) previewDir.mkdirs()

        val target = File(previewDir, "$itemId.$cleanExt")
        val tmp = File(previewDir, "$itemId.$cleanExt.tmp")
        if (!AssetSecurityValidator.isSafeDestination(previewDir, target)) return null

        return try {
            FileOutputStream(tmp).use { fos ->
                fos.write(imageBytes)
                fos.flush()
            }
            if (!AssetSecurityValidator.isWithinImageBounds(tmp, AssetSecurityValidator.DEFAULT_MAX_IMAGE_DIM)) {
                tmp.delete()
                return null
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return null
            }
            enforcePreviewCacheCap(previewDir, maxCacheBytes)
            if (target.isFile) target else null
        } catch (_: Throwable) {
            if (tmp.exists()) tmp.delete()
            null
        }
    }

    /**
     * Enforces bounded `<= 40 MB` LRU cap on `r2_preview_cache/` (evicts oldest modified files first).
     */
    fun enforcePreviewCacheCap(
        previewDir: File,
        maxCacheBytes: Long = MAX_PREVIEW_CACHE_BYTES
    ): PreviewCacheTrimReport {
        if (!previewDir.exists() || !previewDir.isDirectory) {
            return PreviewCacheTrimReport(0L, 0L, 0)
        }
        val files = previewDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
        val bytesBefore = files.sumOf { it.length() }
        if (bytesBefore <= maxCacheBytes) {
            return PreviewCacheTrimReport(bytesBefore, bytesBefore, 0)
        }
        var current = bytesBefore
        var evicted = 0
        for (f in files) {
            if (current <= maxCacheBytes) break
            val len = f.length()
            if (f.delete()) {
                current = (current - len).coerceAtLeast(0L)
                evicted++
            }
        }
        return PreviewCacheTrimReport(bytesBefore, current, evicted)
    }

    private fun resolveIndexSignature(
        index: R2CatalogIndex,
        indexUrl: String,
        transport: HttpTransport
    ): String {
        if (index.signature.isNotBlank()) return index.signature
        val sigUrl = resolveHttpsRelativeUrl(index.r2BaseUrl.ifBlank { indexUrl }, index.sigUrl) ?: return ""
        return try {
            val resp = transport.getHttps(sigUrl, null, MAX_SIG_BYTES)
            if (resp.code == HttpURLConnection.HTTP_OK) {
                resp.body.toString(Charsets.UTF_8).trim()
            } else {
                ""
            }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun executeHttpsGet(
        initialUrl: String,
        ifNoneMatch: String?,
        maxBytes: Long
    ): HttpResponseData {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (!isValidHttpsUrl(currentUrl)) {
                throw SecurityException("Blocked non-HTTPS URL during R2 catalog fetch")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json, text/plain")
                setRequestProperty("User-Agent", "NIRA-LiveWallpaper-R2/3.7.0")
                if (!ifNoneMatch.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", ifNoneMatch)
                }
            }
            try {
                val code = conn.responseCode
                if (code in 301..303 || code == 307 || code == 308) {
                    val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (loc.isEmpty() || hop == MAX_REDIRECTS) {
                        throw IllegalStateException("Invalid or excessive HTTPS redirects ($code)")
                    }
                    val nextUrl = URL(URL(currentUrl), loc).toString()
                    if (!isValidHttpsUrl(nextUrl)) {
                        throw SecurityException("Blocked HTTP downgrade redirect")
                    }
                    currentUrl = nextUrl
                    continue
                }
                val respEtag = conn.getHeaderField("ETag")?.trim().orEmpty()
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return HttpResponseData(code = code, body = ByteArray(0), etag = respEtag)
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    return HttpResponseData(code = code, body = ByteArray(0), etag = respEtag)
                }
                val contentLen = conn.contentLengthLong
                if (contentLen > maxBytes) {
                    throw SecurityException("Catalog response exceeds ceiling ($contentLen bytes)")
                }
                conn.inputStream.use { input ->
                    val baos = ByteArrayOutputStream()
                    val buf = ByteArray(IO_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        total += r.toLong()
                        if (total > maxBytes) {
                            throw SecurityException("Catalog stream exceeded byte limit")
                        }
                        baos.write(buf, 0, r)
                    }
                    return HttpResponseData(code = code, body = baos.toByteArray(), etag = respEtag)
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Exceeded HTTPS redirect limit")
    }
}
// EOF_VERIFIED: R2CatalogClient.kt
