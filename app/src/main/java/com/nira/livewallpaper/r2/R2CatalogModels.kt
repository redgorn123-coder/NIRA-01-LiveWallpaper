package com.nira.livewallpaper.r2

import com.nira.livewallpaper.security.AssetSecurityValidator
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Cloudflare R2 Multi-Shard Catalog Data Models & R8-Safe Manual JSON Parsers (V3.7.0 / VC 36).
 *
 * Supports 500+ items partitioned across 4 shards (`themes_v1.json`, `wallpapers_v1.json`,
 * `icons_v1.json`, `companions_v1.json`) with pagination (`pageSize = 24`), bilingual EN/TH
 * metadata, optional Ed25519 `.sig` references, and dual delivery modes (`PUBLIC_CDN` vs
 * `PROTECTED_WORKER_SIGNED`) ready for V4.1+ commercial packs without embedding any secrets.
 */
enum class R2CatalogShardType(val key: String, val defaultFileName: String) {
    THEMES("themes", "themes_v1.json"),
    WALLPAPERS("wallpapers", "wallpapers_v1.json"),
    ICONS("icons", "icons_v1.json"),
    COMPANIONS("companions", "companions_v1.json");

    companion object {
        val ALL_SHARDS: List<R2CatalogShardType> = listOf(THEMES, WALLPAPERS, ICONS, COMPANIONS)

        fun fromKey(raw: String?): R2CatalogShardType? {
            val clean = raw?.trim()?.lowercase(Locale.US).orEmpty()
            return ALL_SHARDS.firstOrNull { it.key == clean }
        }
    }
}

enum class R2DeliveryMode {
    PUBLIC_CDN,
    PROTECTED_WORKER_SIGNED;

    companion object {
        fun fromRaw(raw: String?): R2DeliveryMode {
            val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
            return if (clean == "PROTECTED_WORKER_SIGNED") PROTECTED_WORKER_SIGNED else PUBLIC_CDN
        }
    }
}

data class R2ShardRef(
    val shardType: R2CatalogShardType,
    val path: String,
    val sha256: String,
    val itemCount: Int,
    val sigUrl: String = ""
)

data class R2CatalogIndex(
    val schemaVersion: Int,
    val catalogVersion: String,
    val r2BaseUrl: String,
    val signedUrlWorkerEndpoint: String,
    val sigAlg: String,
    val sigUrl: String,
    val signature: String,
    val pageSize: Int,
    val totalItems: Int,
    val shards: Map<R2CatalogShardType, R2ShardRef>
)

data class R2CatalogItem(
    val id: String,
    val shardType: R2CatalogShardType,
    val titleEn: String,
    val titleTh: String,
    val previewUrl: String,
    val assetUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val packVersion: String,
    val deliveryMode: R2DeliveryMode,
    val skuId: String = "",
    val mediaType: String = "pack_zip",
    val mediaFileName: String = "",
    val tags: List<String> = emptyList()
) {
    fun localizedTitle(preferThai: Boolean): String {
        return if (preferThai && titleTh.isNotBlank()) titleTh else titleEn
    }
}

data class R2CatalogShard(
    val schemaVersion: Int,
    val shardType: R2CatalogShardType,
    val shardVersion: String,
    val items: List<R2CatalogItem>
)

data class R2CatalogPage(
    val shardType: R2CatalogShardType,
    val pageIndex: Int,
    val pageSize: Int,
    val totalItems: Int,
    val totalPages: Int,
    val hasNext: Boolean,
    val items: List<R2CatalogItem>
)

object R2CatalogParser {

    const val DEFAULT_PAGE_SIZE = 24
    const val MIN_PAGE_SIZE = 1
    const val MAX_PAGE_SIZE = 100

    fun parseIndexJson(rawJson: String?): R2CatalogIndex? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            val schemaVer = root.optInt("schemaVersion", 1).coerceAtLeast(1)
            val catalogVer = root.optString("catalogVersion", "1.0.0").trim().ifEmpty { "1.0.0" }
            val r2Base = root.optString("r2BaseUrl", "").trim()
            val workerEndpoint = root.optString("signedUrlWorkerEndpoint", "").trim()
            val sigAlg = root.optString("sigAlg", "ed25519").trim().lowercase(Locale.US)
            val sigUrl = root.optString("sigUrl", "").trim()
            val signature = root.optString("signature", "").trim()
            val pageSize = root.optInt("pageSize", DEFAULT_PAGE_SIZE).coerceIn(MIN_PAGE_SIZE, MAX_PAGE_SIZE)

            val shardsObj = root.optJSONObject("shards") ?: return null
            val shardsMap = LinkedHashMap<R2CatalogShardType, R2ShardRef>()
            var summedCount = 0
            for (shardType in R2CatalogShardType.ALL_SHARDS) {
                val sObj = shardsObj.optJSONObject(shardType.key) ?: continue
                val path = sObj.optString("path", "").trim()
                if (path.isEmpty()) continue
                val sha = sObj.optString("sha256", "").trim().lowercase(Locale.US)
                val count = sObj.optInt("itemCount", 0).coerceAtLeast(0)
                val shardSigUrl = sObj.optString("sigUrl", "").trim()
                shardsMap[shardType] = R2ShardRef(
                    shardType = shardType,
                    path = path,
                    sha256 = sha,
                    itemCount = count,
                    sigUrl = shardSigUrl
                )
                summedCount += count
            }
            if (shardsMap.isEmpty()) return null
            val declaredTotal = root.optInt("totalItems", summedCount).coerceAtLeast(summedCount)

            R2CatalogIndex(
                schemaVersion = schemaVer,
                catalogVersion = catalogVer,
                r2BaseUrl = r2Base,
                signedUrlWorkerEndpoint = workerEndpoint,
                sigAlg = sigAlg,
                sigUrl = sigUrl,
                signature = signature,
                pageSize = pageSize,
                totalItems = declaredTotal,
                shards = shardsMap
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun parseShardJson(rawJson: String?, expectedType: R2CatalogShardType? = null): R2CatalogShard? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            val schemaVer = root.optInt("schemaVersion", 1).coerceAtLeast(1)
            val parsedType = R2CatalogShardType.fromKey(root.optString("shard", "")) ?: expectedType ?: return null
            if (expectedType != null && parsedType != expectedType) return null
            val shardVer = root.optString("shardVersion", "1.0.0").trim().ifEmpty { "1.0.0" }
            val itemsArr = root.optJSONArray("items") ?: JSONArray()

            val items = ArrayList<R2CatalogItem>(itemsArr.length())
            val seenIds = HashSet<String>(itemsArr.length())
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (!AssetSecurityValidator.isValidVaultId(id)) continue
                if (!seenIds.add(id)) continue

                val titleEn = obj.optString("titleEn", "").trim()
                val titleTh = obj.optString("titleTh", "").trim()
                if (titleEn.isEmpty()) continue

                val previewUrl = obj.optString("previewUrl", "").trim()
                val assetUrl = obj.optString("assetUrl", "").trim()
                val sha256 = obj.optString("sha256", "").trim().lowercase(Locale.US)
                val sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
                val packVersion = obj.optString("packVersion", "1.0.0").trim().ifEmpty { "1.0.0" }
                val deliveryMode = R2DeliveryMode.fromRaw(obj.optString("deliveryMode", "PUBLIC_CDN"))
                val skuId = obj.optString("skuId", "").trim()
                val mediaType = obj.optString("mediaType", "pack_zip").trim().lowercase(Locale.US)
                val mediaFileName = obj.optString("mediaFileName", "").trim()

                val tagsArr = obj.optJSONArray("tags")
                val tags = ArrayList<String>()
                if (tagsArr != null) {
                    for (t in 0 until tagsArr.length()) {
                        val tag = tagsArr.optString(t, "").trim()
                        if (tag.isNotEmpty()) tags.add(tag)
                    }
                }

                items.add(
                    R2CatalogItem(
                        id = id,
                        shardType = parsedType,
                        titleEn = titleEn,
                        titleTh = titleTh,
                        previewUrl = previewUrl,
                        assetUrl = assetUrl,
                        sha256 = sha256,
                        sizeBytes = sizeBytes,
                        packVersion = packVersion,
                        deliveryMode = deliveryMode,
                        skuId = skuId,
                        mediaType = mediaType,
                        mediaFileName = mediaFileName,
                        tags = tags
                    )
                )
            }

            R2CatalogShard(
                schemaVersion = schemaVer,
                shardType = parsedType,
                shardVersion = shardVer,
                items = items
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun paginate(
        shardType: R2CatalogShardType,
        allItems: List<R2CatalogItem>,
        pageIndex: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): R2CatalogPage {
        val safeSize = pageSize.coerceIn(MIN_PAGE_SIZE, MAX_PAGE_SIZE)
        val total = allItems.size
        val totalPages = if (total == 0) 0 else ((total + safeSize - 1) / safeSize)
        val safePage = pageIndex.coerceAtLeast(0)
        val fromIdx = (safePage * safeSize).coerceAtMost(total)
        val toIdx = (fromIdx + safeSize).coerceAtMost(total)
        val slice = if (fromIdx < toIdx) allItems.subList(fromIdx, toIdx).toList() else emptyList()
        val hasNext = (safePage + 1) < totalPages
        return R2CatalogPage(
            shardType = shardType,
            pageIndex = safePage,
            pageSize = safeSize,
            totalItems = total,
            totalPages = totalPages,
            hasNext = hasNext,
            items = slice
        )
    }
}
// EOF_VERIFIED: R2CatalogModels.kt
