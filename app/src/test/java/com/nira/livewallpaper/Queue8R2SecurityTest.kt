package com.nira.livewallpaper

import com.nira.livewallpaper.r2.R2CatalogClient
import com.nira.livewallpaper.r2.R2CatalogParser
import com.nira.livewallpaper.r2.R2CatalogShardType
import com.nira.livewallpaper.r2.R2DeliveryMode
import com.nira.livewallpaper.security.AssetSecurityValidator
import com.nira.livewallpaper.security.CatalogSignatureVerifier
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 8 (V3.7.0 / VC 36 — Cloudflare R2 Production Asset Storage
 * & On-Demand Catalog 500+ Items + Online Security Hardening Phase 1/1C):
 *
 * - Gate A: Multi-shard R2 catalog schema (`index_v1.json` + 4 shards including `companions_v1.json`),
 *           500+ unique items with EN/TH titles, pagination `24/page`, ETag 304 conditional skip,
 *           and `PUBLIC_CDN` vs `PROTECTED_WORKER_SIGNED` URL handling.
 * - Gate B: Phase 1 security XMLs (`network_security_config.xml`, `data_extraction_rules.xml`,
 *           `backup_rules.xml`, `AndroidManifest.xml`), PNG/WebP/GLB v2 magic bytes, `<= 2048px`
 *           decompression-bomb bounds check, canonical confinement / symlink block, and `ZIP_PACK`
 *           rejection of `.mp4/.dex/.jar/.so/.apk/.sh` & Zip Slip.
 * - Gate C: `DIRECT_VIDEO_MP4` 7-gate validator (accept valid `ftyp` + SHA-256 + <= 15 MB; reject
 *           spoofed text/ELF, bad SHA-256, > 15 MB, `http://`, invalid `wallId`) & pure-Kotlin
 *           API 26-36 RFC 8032 Ed25519 `.sig` verifier (RFC 8032 §7.1 vectors + live KeyPair).
 * - Gate D: Vault isolation across all 6 protected zones (`videos/user_local`, `custom_studio`,
 *           `companions`, `profile`, `entitlements`, active R2 wallpaper), preview cache `<= 40 MB`,
 *           No-Blackout fallback, 100% offline `NiraWallpaperService`, Local-Only Firestore exclusions,
 *           0 secrets, 1:1 EN/TH parity (`0` Thai in EN & new Kotlin files, zero legacy custom-acronym), & V3.7.0 alignment.
 */
class Queue8R2SecurityTest {

    private fun resolveRepoFile(relativeFromRepoRoot: String): File {
        val candidates = listOf(
            File(relativeFromRepoRoot),
            File("../$relativeFromRepoRoot"),
            File("../../$relativeFromRepoRoot")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromRepoRoot from cwd=${File(".").absolutePath}")
    }

    private fun resolveAppFile(relativeFromApp: String): File {
        val candidates = listOf(
            File(relativeFromApp),
            File("app/$relativeFromApp"),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromApp from cwd=${File(".").absolutePath}")
    }

    private fun resolveAppDir(relativeFromApp: String): File {
        val direct = File(relativeFromApp)
        if (direct.exists() && direct.isDirectory) return direct
        return File("app", relativeFromApp)
    }

    private fun parseStringsXml(file: File): Pair<Map<String, String>, List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        val dupes = ArrayList<String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes?.getNamedItem("name")?.nodeValue.orEmpty()
            if (name.isEmpty()) continue
            if (map.containsKey(name)) dupes.add(name)
            map[name] = node.textContent.orEmpty()
        }
        return map to dupes
    }

    private fun extractPrintfSpecifiers(raw: String): List<String> {
        val cleaned = raw.replace("%%", "")
        val pat = Regex("%(\\d+\\$)?[+-]?\\d*(\\.\\d+)?[sdf]")
        return pat.findAll(cleaned).map { it.value }.sorted().toList()
    }

    private fun buildMinimalPngBytes(width: Int, height: Int): ByteArray {
        val out = ByteArray(33)
        // PNG magic: 89 50 4E 47 0D 0A 1A 0A
        out[0] = 0x89.toByte()
        out[1] = 0x50
        out[2] = 0x4E
        out[3] = 0x47
        out[4] = 0x0D
        out[5] = 0x0A
        out[6] = 0x1A
        out[7] = 0x0A
        // IHDR length = 13
        out[11] = 13
        // "IHDR"
        out[12] = 0x49
        out[13] = 0x48
        out[14] = 0x44
        out[15] = 0x52
        // Width BE
        out[16] = ((width ushr 24) and 0xFF).toByte()
        out[17] = ((width ushr 16) and 0xFF).toByte()
        out[18] = ((width ushr 8) and 0xFF).toByte()
        out[19] = (width and 0xFF).toByte()
        // Height BE
        out[20] = ((height ushr 24) and 0xFF).toByte()
        out[21] = ((height ushr 16) and 0xFF).toByte()
        out[22] = ((height ushr 8) and 0xFF).toByte()
        out[23] = (height and 0xFF).toByte()
        return out
    }

    private fun buildMinimalWebpVp8xBytes(width: Int, height: Int): ByteArray {
        val out = ByteArray(30)
        // "RIFF"
        out[0] = 0x52; out[1] = 0x49; out[2] = 0x46; out[3] = 0x46
        // File size - 8 = 22
        out[4] = 22
        // "WEBP"
        out[8] = 0x57; out[9] = 0x45; out[10] = 0x42; out[11] = 0x50
        // "VP8X"
        out[12] = 0x56; out[13] = 0x50; out[14] = 0x38; out[15] = 0x58
        // Chunk size = 10
        out[16] = 10
        val wM1 = (width - 1).coerceAtLeast(0)
        val hM1 = (height - 1).coerceAtLeast(0)
        out[24] = (wM1 and 0xFF).toByte()
        out[25] = ((wM1 ushr 8) and 0xFF).toByte()
        out[26] = ((wM1 ushr 16) and 0xFF).toByte()
        out[27] = (hM1 and 0xFF).toByte()
        out[28] = ((hM1 ushr 8) and 0xFF).toByte()
        out[29] = ((hM1 ushr 16) and 0xFF).toByte()
        return out
    }

    private fun buildMinimalMp4Bytes(brand: String = "mp42", totalSize: Int = 64): ByteArray {
        val out = ByteArray(totalSize.coerceAtLeast(24))
        // ftyp box size = 24
        out[3] = 24
        out[4] = 0x66; out[5] = 0x74; out[6] = 0x79; out[7] = 0x70 // "ftyp"
        val brandBytes = brand.toByteArray(Charsets.US_ASCII)
        for (i in 0 until 4) {
            out[8 + i] = brandBytes[i]
        }
        // Compatible brand "isom"
        out[16] = 0x69; out[17] = 0x73; out[18] = 0x6F; out[19] = 0x6D
        return out
    }

    private fun buildMinimalGlbBytes(version: Int = 2, declaredLength: Int = 24): ByteArray {
        val out = ByteArray(24)
        out[0] = 0x67; out[1] = 0x6C; out[2] = 0x54; out[3] = 0x46 // "glTF"
        out[4] = (version and 0xFF).toByte()
        out[5] = ((version ushr 8) and 0xFF).toByte()
        out[6] = ((version ushr 16) and 0xFF).toByte()
        out[7] = ((version ushr 24) and 0xFF).toByte()
        out[8] = (declaredLength and 0xFF).toByte()
        out[9] = ((declaredLength ushr 8) and 0xFF).toByte()
        out[10] = ((declaredLength ushr 16) and 0xFF).toByte()
        out[11] = ((declaredLength ushr 24) and 0xFF).toByte()
        // First chunk header: length = 4 (4-byte aligned, >= 2), type = 0x4E4F534A ("JSON"), payload = "{}  "
        out[12] = 0x04; out[13] = 0x00; out[14] = 0x00; out[15] = 0x00
        out[16] = 0x4A; out[17] = 0x53; out[18] = 0x4F; out[19] = 0x4E
        out[20] = 0x7B; out[21] = 0x7D; out[22] = 0x20; out[23] = 0x20
        return out
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun buildSyntheticShardJson(
        shardType: R2CatalogShardType,
        count: Int
    ): String {
        val items = JSONArray()
        for (i in 1..count) {
            val id = "${shardType.key}_item_${i.toString().padStart(3, '0')}"
            val mode = if (i % 5 == 0) "PROTECTED_WORKER_SIGNED" else "PUBLIC_CDN"
            val item = JSONObject().apply {
                put("id", id)
                put("titleEn", "${shardType.key} Pack #$i")
                put("titleTh", "\u0E41\u0E1E\u0E47\u0E01 ${shardType.key} #$i")
                put("previewUrl", "previews/${shardType.key}/$id.webp")
                put("assetUrl", if (shardType == R2CatalogShardType.WALLPAPERS) "wallpapers/$id/media_v1.mp4" else "${shardType.key}/$id/pack_v1.zip")
                put("sha256", "a".repeat(64))
                put("sizeBytes", 1_500_000L)
                put("packVersion", "3.7.0")
                put("deliveryMode", mode)
                put("skuId", if (mode == "PROTECTED_WORKER_SIGNED") "pack_single_theme_t1" else "")
                put("mediaType", if (shardType == R2CatalogShardType.WALLPAPERS) "direct_video_mp4" else "pack_zip")
                put("mediaFileName", if (shardType == R2CatalogShardType.WALLPAPERS) "media_v1.mp4" else "")
            }
            items.put(item)
        }
        val root = JSONObject().apply {
            put("schemaVersion", 1)
            put("shard", shardType.key)
            put("shardVersion", "2026.12.v370")
            put("items", items)
        }
        return root.toString()
    }

    @Test
    fun gateA_multiShardCatalog500PlusItemsPaginationAndEtag304Skip() {
        // 1. Parse production template docs/cloudflare/r2_index_v1.example.json (4 shards including companions)
        val indexTemplateFile = resolveRepoFile("docs/cloudflare/r2_index_v1.example.json")
        val indexRaw = indexTemplateFile.readText(Charsets.UTF_8)
        val parsedIndex = R2CatalogParser.parseIndexJson(indexRaw)
        assertNotNull("r2_index_v1.example.json must parse cleanly", parsedIndex)
        assertEquals(4, parsedIndex!!.shards.size)
        assertTrue("totalItems must be >= 500", parsedIndex.totalItems >= 500)
        assertEquals(24, parsedIndex.pageSize)
        assertEquals("ed25519", parsedIndex.sigAlg)
        assertTrue("sigUrl must reference .sig file", parsedIndex.sigUrl.endsWith(".sig"))
        for (shardType in R2CatalogShardType.ALL_SHARDS) {
            val ref = parsedIndex.shards[shardType]
            assertNotNull("Missing shard ref for ${shardType.key}", ref)
            assertTrue("Shard path must end with ${shardType.defaultFileName}", ref!!.path.endsWith(shardType.defaultFileName))
            assertTrue("Shard SHA-256 must be valid 64-hex", AssetSecurityValidator.isValidSha256Hex(ref.sha256))
        }

        // 2. Build 520 items across all 4 shards (160 themes, 180 wallpapers, 100 icons, 80 companions)
        val counts = mapOf(
            R2CatalogShardType.THEMES to 160,
            R2CatalogShardType.WALLPAPERS to 180,
            R2CatalogShardType.ICONS to 100,
            R2CatalogShardType.COMPANIONS to 80
        )
        val shardJsonByPath = HashMap<String, String>()
        val globalIds = HashSet<String>()
        var totalParsed = 0
        for ((shardType, count) in counts) {
            val rawShard = buildSyntheticShardJson(shardType, count)
            val parsedShard = R2CatalogParser.parseShardJson(rawShard, shardType)
            assertNotNull("Shard ${shardType.key} must parse", parsedShard)
            assertEquals(count, parsedShard!!.items.size)
            for (item in parsedShard.items) {
                assertTrue("Unique global ID required: ${item.id}", globalIds.add(item.id))
                assertTrue("EN title must be non-empty", item.titleEn.isNotBlank())
                assertTrue("TH title must be non-empty", item.titleTh.isNotBlank())
                assertEquals(item.titleEn, item.localizedTitle(preferThai = false))
                assertEquals(item.titleTh, item.localizedTitle(preferThai = true))
            }
            totalParsed += parsedShard.items.size
            shardJsonByPath[parsedIndex.shards[shardType]!!.path] = rawShard

            // Verify pagination 24/page across all pages
            val page0 = R2CatalogParser.paginate(shardType, parsedShard.items, 0, R2CatalogParser.DEFAULT_PAGE_SIZE)
            assertEquals(24, page0.items.size)
            assertTrue(page0.hasNext)
            val lastIdx = page0.totalPages - 1
            val lastPage = R2CatalogParser.paginate(shardType, parsedShard.items, lastIdx, R2CatalogParser.DEFAULT_PAGE_SIZE)
            assertFalse(lastPage.hasNext)
            assertEquals(count - (lastIdx * 24), lastPage.items.size)
            val pastEnd = R2CatalogParser.paginate(shardType, parsedShard.items, lastIdx + 5, R2CatalogParser.DEFAULT_PAGE_SIZE)
            assertTrue(pastEnd.items.isEmpty())
            assertFalse(pastEnd.hasNext)
        }
        assertEquals(520, totalParsed)

        // 3. Verify ETag / If-None-Match HTTP 304 conditional skip via mock transport
        var seenIfNoneMatch: String? = null
        val etagValue = "\"v370-etag-abc123\""
        val transport = object : R2CatalogClient.HttpTransport {
            override fun getHttps(url: String, ifNoneMatch: String?, maxBytes: Long): R2CatalogClient.HttpResponseData {
                seenIfNoneMatch = ifNoneMatch
                if (ifNoneMatch == etagValue) {
                    return R2CatalogClient.HttpResponseData(HttpURLConnection.HTTP_NOT_MODIFIED, ByteArray(0), etagValue)
                }
                return R2CatalogClient.HttpResponseData(HttpURLConnection.HTTP_OK, indexRaw.toByteArray(Charsets.UTF_8), etagValue)
            }
        }
        val firstFetch = R2CatalogClient.fetchCatalogIndex(
            indexUrl = "https://cdn.example.com/nira-01/catalog/index_v1.json",
            cachedEtag = null,
            transport = transport
        )
        assertEquals(R2CatalogClient.FetchStatus.OK_200, firstFetch.status)
        assertEquals(etagValue, firstFetch.etag)
        assertNotNull(firstFetch.index)

        val secondFetch = R2CatalogClient.fetchCatalogIndex(
            indexUrl = "https://cdn.example.com/nira-01/catalog/index_v1.json",
            cachedEtag = etagValue,
            transport = transport
        )
        assertEquals(etagValue, seenIfNoneMatch)
        assertEquals(R2CatalogClient.FetchStatus.NOT_MODIFIED_304, secondFetch.status)
        assertNull(secondFetch.index)

        // 4. Verify PUBLIC_CDN vs PROTECTED_WORKER_SIGNED resolution (0 client secrets)
        val compShard = R2CatalogParser.parseShardJson(shardJsonByPath["catalog/companions_v1.json"], R2CatalogShardType.COMPANIONS)!!
        val publicItem = compShard.items.first { it.deliveryMode == R2DeliveryMode.PUBLIC_CDN }
        val protectedItem = compShard.items.first { it.deliveryMode == R2DeliveryMode.PROTECTED_WORKER_SIGNED }
        assertNotNull(R2CatalogClient.resolvePublicDownloadUrl(parsedIndex, publicItem))
        assertNull(R2CatalogClient.resolvePublicDownloadUrl(parsedIndex, protectedItem))

        val reqJson = R2CatalogClient.buildSignedUrlRequestJson(protectedItem, "com.nira.livewallpaper", 36, "synthetic-proof-token-123456")
        assertTrue(reqJson.contains("PROTECTED_WORKER_SIGNED"))
        assertTrue(reqJson.contains(protectedItem.id))
        assertNotNull(
            R2CatalogClient.parseSignedUrlResponseJson(
                """{"ok":true,"signedUrl":"https://r2-signer.example.workers.dev/dl/companions/test/pack.zip?exp=1900000000&sig=${"a".repeat(64)}","expiresAtEpochSec":1900000000,"sha256":"${"b".repeat(64)}"}"""
            )
        )
        assertNull(
            R2CatalogClient.parseSignedUrlResponseJson(
                """{"ok":true,"signedUrl":"http://insecure.example.com/pack.zip","expiresAtEpochSec":1900000000}"""
            )
        )
    }

    @Test
    fun gateB_phase1SecurityXmlsMagicBytesImageBoundsAndZipPackGuard() {
        val dbf = DocumentBuilderFactory.newInstance()

        // 1. Verify network_security_config.xml: cleartextTrafficPermitted="false", Release System CA only, user CA strictly inside debug-overrides
        val netSecFile = resolveAppFile("src/main/res/xml/network_security_config.xml")
        val netDoc = dbf.newDocumentBuilder().parse(netSecFile)
        val baseConfigs = netDoc.getElementsByTagName("base-config")
        assertEquals(1, baseConfigs.length)
        val baseCfg = baseConfigs.item(0)
        assertEquals("false", baseCfg.attributes?.getNamedItem("cleartextTrafficPermitted")?.nodeValue)

        val baseXml = netSecFile.readText(Charsets.UTF_8)
        assertTrue(baseXml.contains("<certificates src=\"system\" />"))
        val baseSection = baseXml.substringBefore("<debug-overrides>")
        assertFalse("Release base-config must NEVER trust user CAs", baseSection.contains("src=\"user\""))
        val debugSection = baseXml.substringAfter("<debug-overrides>")
        assertTrue("debug-overrides may allow user CA for local debugging", debugSection.contains("src=\"user\""))

        // 2. Verify AndroidManifest.xml security attributes & exported allowlist
        val manifestFile = resolveAppFile("src/main/AndroidManifest.xml")
        val manifestDoc = dbf.newDocumentBuilder().parse(manifestFile)
        val appNode = manifestDoc.getElementsByTagName("application").item(0)
        assertEquals("@xml/network_security_config", appNode.attributes?.getNamedItem("android:networkSecurityConfig")?.nodeValue)
        assertEquals("false", appNode.attributes?.getNamedItem("android:usesCleartextTraffic")?.nodeValue)
        assertEquals("@xml/data_extraction_rules", appNode.attributes?.getNamedItem("android:dataExtractionRules")?.nodeValue)
        assertEquals("@xml/backup_rules", appNode.attributes?.getNamedItem("android:fullBackupContent")?.nodeValue)

        val expectedExported = setOf(
            ".MainActivity",
            ".NiraWallpaperService",
            ".NiraQuickTileService",
            ".HaloCapsuleDockProvider",
            ".OrbitRingPodProvider",
            ".CyberCommandDeckProvider"
        )
        val actualExported = HashSet<String>()
        for (tag in listOf("activity", "service", "receiver", "provider")) {
            val nodes = manifestDoc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                val exp = n.attributes?.getNamedItem("android:exported")?.nodeValue
                if (exp == "true") {
                    actualExported.add(n.attributes?.getNamedItem("android:name")?.nodeValue.orEmpty())
                }
            }
        }
        assertEquals("Exported component allowlist must stay strictly locked", expectedExported, actualExported)

        // 3. Verify data_extraction_rules.xml & backup_rules.xml exclude profile/, entitlements/, nira_secure_prefs.xml + Blackbox V2 / Tier C
        val requiredExclusions = listOf(
            "nira_tier_c_render_state.xml",
            "nira_secure_prefs.xml",
            "nira_blackbox.jsonl",
            "nira_config_store",
            "nira_blackbox_v2",
            "nira_vault/profile/",
            "nira_vault/entitlements/"
        )
        val dataExtText = resolveAppFile("src/main/res/xml/data_extraction_rules.xml").readText(Charsets.UTF_8)
        val cloudPart = dataExtText.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transferPart = dataExtText.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
        val legacyBackupText = resolveAppFile("src/main/res/xml/backup_rules.xml").readText(Charsets.UTF_8)
        for (ex in requiredExclusions) {
            assertTrue("cloud-backup must exclude $ex", cloudPart.contains("path=\"$ex\""))
            assertTrue("device-transfer must exclude $ex", transferPart.contains("path=\"$ex\""))
            assertTrue("backup_rules.xml must exclude $ex", legacyBackupText.contains("path=\"$ex\""))
        }

        // 4. Verify PNG, WebP & GLB v2 magic-byte checks + <= 2048px decompression-bomb guard
        val validPng = buildMinimalPngBytes(1024, 2048)
        val bombPng = buildMinimalPngBytes(4096, 4096)
        val validWebp = buildMinimalWebpVp8xBytes(2048, 2048)
        val bombWebp = buildMinimalWebpVp8xBytes(3000, 2048)
        val validGlbV2 = buildMinimalGlbBytes(version = 2, declaredLength = 24)
        val invalidGlbV1 = buildMinimalGlbBytes(version = 1, declaredLength = 24)

        assertTrue(AssetSecurityValidator.isValidPngMagic(validPng))
        assertFalse(AssetSecurityValidator.isValidPngMagic("not-a-png".toByteArray()))
        assertTrue(AssetSecurityValidator.isValidWebpMagic(validWebp))
        assertFalse(AssetSecurityValidator.isValidWebpMagic(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0, 0, 0, 0, 0x57, 0x41, 0x56, 0x45)))
        assertTrue(AssetSecurityValidator.isValidGlbV2(validGlbV2, 24L))
        assertFalse(AssetSecurityValidator.isValidGlbV2(invalidGlbV1, 24L))
        assertFalse(AssetSecurityValidator.isValidGlbV2(validGlbV2, AssetSecurityValidator.MAX_GLB_V2_BYTES + 1L))

        val tmpDir = Files.createTempDirectory("nira_q8_gate_b_").toFile()
        try {
            val fValidPng = File(tmpDir, "ok.png").apply { writeBytes(validPng) }
            val fBombPng = File(tmpDir, "bomb.png").apply { writeBytes(bombPng) }
            val fValidWebp = File(tmpDir, "ok.webp").apply { writeBytes(validWebp) }
            val fBombWebp = File(tmpDir, "bomb.webp").apply { writeBytes(bombWebp) }

            assertTrue("1024x2048 PNG must pass <= 2048px guard", AssetSecurityValidator.isWithinImageBounds(fValidPng, 2048))
            assertFalse("4096x4096 PNG decompression bomb must be rejected", AssetSecurityValidator.isWithinImageBounds(fBombPng, 2048))
            assertTrue("2048x2048 WebP must pass <= 2048px guard", AssetSecurityValidator.isWithinImageBounds(fValidWebp, 2048))
            assertFalse("3000x2048 WebP decompression bomb must be rejected", AssetSecurityValidator.isWithinImageBounds(fBombWebp, 2048))

            // Canonical confinement & symlink escape rejection
            val vaultRoot = File(tmpDir, "nira_vault").apply { mkdirs() }
            val insideTarget = File(vaultRoot, "themes/safe/bg.webp")
            val escapeTarget = File(vaultRoot, "../outside.webp")
            assertTrue(AssetSecurityValidator.isSafeDestination(vaultRoot, insideTarget))
            assertFalse(AssetSecurityValidator.isSafeDestination(vaultRoot, escapeTarget))

            val outsideDir = File(tmpDir, "outside_secret").apply { mkdirs() }
            val symlinkDir = File(vaultRoot, "symlink_escape").toPath()
            Files.createSymbolicLink(symlinkDir, outsideDir.toPath())
            assertFalse(
                "Symlink escape inside vault must be blocked",
                AssetSecurityValidator.isSafeDestination(vaultRoot, File(symlinkDir.toFile(), "steal.json"))
            )

            // 5. ZIP_PACK still strictly blocks .mp4/.dex/.jar/.so/.apk/.sh and Zip Slip
            val blockedEntries = listOf(
                "clip.mp4", "classes.dex", "evil.jar", "libbad.so", "drop.apk", "run.sh", "../escape.png"
            )
            val stageRoot = File(tmpDir, "staging")
            for (bad in blockedEntries) {
                assertNull("ZIP_PACK must reject $bad", AssetSecurityValidator.sanitizeZipPackEntryPath(bad))
                val zBytes = buildZipBytes(mapOf(bad to validPng))
                val res = ThemeCloudDownloadManager.extractZipPackAtomicToVault(
                    vaultRootDir = vaultRoot,
                    stagingRootDir = stageRoot,
                    themeId = "test_zip_sec",
                    packVersion = "3.7.0",
                    zipStream = ByteArrayInputStream(zBytes)
                )
                assertFalse("ZIP archive containing $bad must fail", res.success)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun gateC_directVideoMp4SevenGatesAndPureKotlinEd25519Verifier() {
        val tmpDir = Files.createTempDirectory("nira_q8_gate_c_").toFile()
        try {
            val vaultRoot = File(tmpDir, "nira_vault").apply { mkdirs() }
            val stagingRoot = File(tmpDir, "staging")

            val validMp4 = buildMinimalMp4Bytes(brand = "mp42", totalSize = 128)
            val validSha = AssetSecurityValidator.bytesToHexLower(AssetSecurityValidator.computeSha256Bytes(validMp4))
            val validUrl = "https://cdn.example.com/nira-01/wallpapers/cyber_rain_01/media_v1.mp4"
            val testAllowedHosts = AssetSecurityValidator.DEFAULT_R2_ALLOWED_HOSTS + setOf("cdn.example.com")

            // 1. Valid MP4 passes all 7 gates & swaps atomically into nira_vault/wallpapers/cyber_rain_01/media_v1.mp4
            val okRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRootDir = vaultRoot,
                stagingRootDir = stagingRoot,
                wallId = "cyber_rain_01",
                mediaFileName = "media_v1.mp4",
                sourceUrl = validUrl,
                mp4Bytes = validMp4,
                expectedSha256Hex = validSha,
                allowedHosts = testAllowedHosts
            )
            assertTrue("Valid DIRECT_VIDEO_MP4 must pass all 7 gates: ${okRes.detail}", okRes.allowed)
            assertEquals(0, okRes.failedGate)
            assertNotNull(okRes.installedFile)
            assertTrue(okRes.installedFile!!.isFile)
            assertTrue(okRes.installedFile!!.path.replace('\\', '/').endsWith("wallpapers/cyber_rain_01/media_v1.mp4"))

            // 2. Reject invalid wallId traversal (Gate 1)
            val badWall = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "../videos", "media_v1.mp4", validUrl, validMp4, validSha, testAllowedHosts
            )
            assertFalse(badWall.allowed)
            assertEquals(1, badWall.failedGate)

            // 3. Reject non-media_vN.mp4 filename (Gate 1)
            val badName = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "cyber_rain_01", "evil.sh", validUrl, validMp4, validSha, testAllowedHosts
            )
            assertFalse(badName.allowed)
            assertEquals(1, badName.failedGate)

            // 4. Reject http:// and non-allowlisted host (Gate 2)
            val httpRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "cyber_rain_02", "media_v1.mp4",
                "http://cdn.example.com/media_v1.mp4", validMp4, validSha, testAllowedHosts
            )
            assertFalse(httpRes.allowed)
            assertEquals(2, httpRes.failedGate)

            val badHostRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "cyber_rain_02", "media_v1.mp4",
                "https://untrusted-host.invalid/media_v1.mp4", validMp4, validSha, testAllowedHosts
            )
            assertFalse(badHostRes.allowed)
            assertEquals(2, badHostRes.failedGate)

            // 5. Reject > 15 MB payload (Gate 3)
            val oversized = ByteArray((AssetSecurityValidator.MAX_DIRECT_VIDEO_BYTES + 1L).toInt())
            val oversizeSha = AssetSecurityValidator.bytesToHexLower(AssetSecurityValidator.computeSha256Bytes(oversized))
            val oversizeRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "cyber_rain_03", "media_v1.mp4", validUrl, oversized, oversizeSha, testAllowedHosts
            )
            assertFalse(oversizeRes.allowed)
            assertEquals(3, oversizeRes.failedGate)

            // 6. Reject bad SHA-256 (Gate 4)
            val badShaRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "cyber_rain_04", "media_v1.mp4", validUrl, validMp4, "f".repeat(64), testAllowedHosts
            )
            assertFalse(badShaRes.allowed)
            assertEquals(4, badShaRes.failedGate)

            // 7. Reject spoofed text .mp4 & spoofed ELF .mp4 (Gate 5)
            val spoofText = "THIS IS PLAIN TEXT DISGUISED AS MP4".toByteArray(Charsets.UTF_8)
            val spoofTextSha = AssetSecurityValidator.bytesToHexLower(AssetSecurityValidator.computeSha256Bytes(spoofText))
            val spoofTextRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "cyber_rain_05", "media_v1.mp4", validUrl, spoofText, spoofTextSha, testAllowedHosts
            )
            assertFalse(spoofTextRes.allowed)
            assertEquals(5, spoofTextRes.failedGate)

            val spoofElf = byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x66, 0x74, 0x79, 0x70, 0x69, 0x73, 0x6F, 0x6D, 0, 0, 0, 0)
            val spoofElfSha = AssetSecurityValidator.bytesToHexLower(AssetSecurityValidator.computeSha256Bytes(spoofElf))
            val spoofElfRes = AssetSecurityValidator.validateAndInstallDirectVideoMp4Atomic(
                vaultRoot, stagingRoot, "cyber_rain_06", "media_v1.mp4", validUrl, spoofElf, spoofElfSha, testAllowedHosts
            )
            assertFalse(spoofElfRes.allowed)
            assertEquals(5, spoofElfRes.failedGate)
        } finally {
            tmpDir.deleteRecursively()
        }

        // 8. Pure-Kotlin RFC 8032 Section 7.1 Ed25519 Test Vectors (works deterministically on API 26-36 + JVM)
        // Test Vector 1 (empty message)
        val tv1Pub = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        val tv1Sig = "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
            "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
        val tv1Res = CatalogSignatureVerifier.verifyCatalogPayload(
            payloadBytes = ByteArray(0),
            signatureEncoded = tv1Sig,
            publicKeyEncoded = tv1Pub,
            requireSignature = true
        )
        assertTrue("RFC 8032 TV1 must verify", tv1Res.accepted)
        assertEquals(CatalogSignatureVerifier.VerifyStatus.VERIFIED_OK, tv1Res.status)

        // Test Vector 2 (1-byte message 0x72)
        val tv2Pub = "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c"
        val tv2Sig = "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da" +
            "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00"
        val tv2Ok = CatalogSignatureVerifier.verifyCatalogPayload(
            payloadBytes = byteArrayOf(0x72),
            signatureEncoded = tv2Sig,
            publicKeyEncoded = tv2Pub,
            requireSignature = true
        )
        assertTrue("RFC 8032 TV2 must verify", tv2Ok.accepted)

        // Tampered payload MUST fail
        val tv2Tampered = CatalogSignatureVerifier.verifyCatalogPayload(
            payloadBytes = byteArrayOf(0x73),
            signatureEncoded = tv2Sig,
            publicKeyEncoded = tv2Pub,
            requireSignature = true
        )
        assertFalse("Tampered payload must fail Ed25519", tv2Tampered.accepted)
        assertEquals(CatalogSignatureVerifier.VerifyStatus.FAIL_SIGNATURE_MISMATCH, tv2Tampered.status)

        // Unconfigured key behavior: soft mode skips, strict mode rejects
        val softSkip = CatalogSignatureVerifier.verifyCatalogPayload(
            payloadBytes = "{}".toByteArray(),
            signatureEncoded = "",
            publicKeyEncoded = "",
            requireSignature = false
        )
        assertTrue(softSkip.accepted)
        assertEquals(CatalogSignatureVerifier.VerifyStatus.UNCONFIGURED_SKIP, softSkip.status)

        val strictReject = CatalogSignatureVerifier.verifyCatalogPayload(
            payloadBytes = "{}".toByteArray(),
            signatureEncoded = "",
            publicKeyEncoded = "",
            requireSignature = true
        )
        assertFalse(strictReject.accepted)
        assertEquals(CatalogSignatureVerifier.VerifyStatus.FAIL_KEY_UNCONFIGURED, strictReject.status)

        // 9. Cross-verify runtime JDK 17 Ed25519 keypair + R2CatalogClient detached .sig verification
        val kpg = KeyPairGenerator.getInstance("Ed25519")
        val kp = kpg.generateKeyPair()
        val rawPub32 = CatalogSignatureVerifier.extractRawPublicKey32(kp.public.encoded)
        assertNotNull("SPKI Ed25519 key extraction must yield 32 bytes", rawPub32)
        val pubB64 = Base64.getEncoder().encodeToString(rawPub32!!)

        val indexJsonBytes = resolveRepoFile("docs/cloudflare/r2_index_v1.example.json").readBytes()
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(kp.private)
        signer.update(indexJsonBytes)
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign())

        val signedTransport = object : R2CatalogClient.HttpTransport {
            override fun getHttps(url: String, ifNoneMatch: String?, maxBytes: Long): R2CatalogClient.HttpResponseData {
                return if (url.endsWith(".sig")) {
                    R2CatalogClient.HttpResponseData(HttpURLConnection.HTTP_OK, sigB64.toByteArray(Charsets.UTF_8), "\"sig-1\"")
                } else {
                    R2CatalogClient.HttpResponseData(HttpURLConnection.HTTP_OK, indexJsonBytes, "\"idx-1\"")
                }
            }
        }
        val verifiedIndex = R2CatalogClient.fetchCatalogIndex(
            indexUrl = "https://cdn.example.com/nira-01/catalog/index_v1.json",
            publicKeyEncoded = pubB64,
            requireSignature = true,
            transport = signedTransport
        )
        assertEquals(R2CatalogClient.FetchStatus.OK_200, verifiedIndex.status)
        assertEquals(CatalogSignatureVerifier.VerifyStatus.VERIFIED_OK, verifiedIndex.sigStatus)

        // Tampered detached signature must reject index fetch
        val badSigTransport = object : R2CatalogClient.HttpTransport {
            override fun getHttps(url: String, ifNoneMatch: String?, maxBytes: Long): R2CatalogClient.HttpResponseData {
                return if (url.endsWith(".sig")) {
                    R2CatalogClient.HttpResponseData(HttpURLConnection.HTTP_OK, ("0".repeat(128)).toByteArray(Charsets.UTF_8), "\"sig-bad\"")
                } else {
                    R2CatalogClient.HttpResponseData(HttpURLConnection.HTTP_OK, indexJsonBytes, "\"idx-1\"")
                }
            }
        }
        val rejectedIndex = R2CatalogClient.fetchCatalogIndex(
            indexUrl = "https://cdn.example.com/nira-01/catalog/index_v1.json",
            publicKeyEncoded = pubB64,
            requireSignature = true,
            transport = badSigTransport
        )
        assertEquals(R2CatalogClient.FetchStatus.ERROR_SIGNATURE_REJECTED, rejectedIndex.status)
        assertNull(rejectedIndex.index)
    }

    @Test
    fun gateD_vaultIsolationSixZonesPreviewCacheOfflineServiceParityAndV370Alignment() {
        val tmpDir = Files.createTempDirectory("nira_q8_gate_d_").toFile()
        try {
            val vaultRoot = File(tmpDir, "nira_vault").apply { mkdirs() }
            val stagingRoot = File(tmpDir, "staging")
            val cacheRoot = File(tmpDir, "cache").apply { mkdirs() }

            // 1. Seed ALL 6 protected zones + built-in nira_chibi_01
            val userLocalVideo = File(vaultRoot, "videos/user_local/my_video.mp4").apply {
                parentFile.mkdirs()
                writeBytes(ByteArray(2048) { 1 })
            }
            val customStudioFile = File(vaultRoot, "custom_studio/custom_01/meta.json").apply {
                parentFile.mkdirs()
                writeText("{\"id\":\"custom_01\"}", Charsets.UTF_8)
            }
            val builtInCompFile = File(vaultRoot, "companions/nira_chibi_01/rig_companion.json").apply {
                parentFile.mkdirs()
                writeText("{\"id\":\"nira_chibi_01\"}", Charsets.UTF_8)
            }
            val profileRankFile = File(vaultRoot, "profile/rank_state_v1.json").apply {
                parentFile.mkdirs()
                writeText("{\"activeDaysCount\":7}", Charsets.UTF_8)
            }
            val entitlementsFile = File(vaultRoot, "entitlements/entitlements_v1.json").apply {
                parentFile.mkdirs()
                writeText("{\"hasNiraPass\":true}", Charsets.UTF_8)
            }
            val activeR2WallFile = File(vaultRoot, "wallpapers/active_wall_01/media_v1.mp4").apply {
                parentFile.mkdirs()
                writeBytes(buildMinimalMp4Bytes("isom", 4096))
            }

            // 2. Seed evictable R2 wallpaper & theme packs
            val oldWallFile = File(vaultRoot, "wallpapers/old_wall_02/media_v1.mp4").apply {
                parentFile.mkdirs()
                writeBytes(buildMinimalMp4Bytes("mp42", 8192))
                setLastModified(1_000_000L)
            }
            val oldThemeFile = File(vaultRoot, "themes/old_theme_01/bg.webp").apply {
                parentFile.mkdirs()
                writeBytes(buildMinimalWebpVp8xBytes(512, 512))
                setLastModified(2_000_000L)
            }

            // 3. Verify SmartCacheCleaner protects ALL 6 zones while evicting unpinned R2 packs
            val protectedKeys = SmartCacheCleaner.buildProtectedKeysPureJvm(
                activeR2WallpaperId = "active_wall_01"
            )
            assertTrue(protectedKeys.contains("videos/user_local"))
            assertTrue(protectedKeys.contains("custom_studio"))
            assertTrue(protectedKeys.contains("companions"))
            assertTrue(protectedKeys.contains("profile"))
            assertTrue(protectedKeys.contains("entitlements"))
            assertTrue(protectedKeys.contains("wallpapers/active_wall_01"))

            val (freed, evictedCount) = SmartCacheCleaner.enforceVaultLruCapPureJvm(
                vaultRoot = vaultRoot,
                capBytes = 1024L,
                protectedKeys = protectedKeys
            )
            assertTrue("Evictable R2 packs must be freed", freed > 0L && evictedCount >= 2)
            assertFalse("Evictable old R2 wallpaper must be evicted", oldWallFile.exists())
            assertFalse("Evictable old R2 theme must be evicted", oldThemeFile.exists())

            // ALL 6 protected zones MUST remain 100% intact
            assertTrue("videos/user_local must survive", userLocalVideo.isFile)
            assertTrue("custom_studio must survive", customStudioFile.isFile)
            assertTrue("companions/nira_chibi_01 must survive", builtInCompFile.isFile)
            assertTrue("profile must survive", profileRankFile.isFile)
            assertTrue("entitlements must survive", entitlementsFile.isFile)
            assertTrue("active R2 wallpaper must survive", activeR2WallFile.isFile)

            // 4. R2 Companion install/uninstall + nira_chibi_01 overwrite/delete lock + No-Blackout fallback
            val compPng = buildMinimalPngBytes(512, 512)
            val compJson = "{\"companionId\":\"kuro_cat_02\"}".toByteArray(Charsets.UTF_8)
            val compPngSha = AssetSecurityValidator.bytesToHexLower(AssetSecurityValidator.computeSha256Bytes(compPng))
            val compJsonSha = AssetSecurityValidator.bytesToHexLower(AssetSecurityValidator.computeSha256Bytes(compJson))

            val overwriteBuiltIn = ThemeCloudDownloadManager.installCompanionPackAtomicToVault(
                vaultRoot, stagingRoot, "nira_chibi_01", "3.7.0",
                mapOf("rig_companion.json" to compJson), mapOf("rig_companion.json" to compJsonSha)
            )
            assertFalse("Built-in nira_chibi_01 must never be overwritten", overwriteBuiltIn.success)
            assertFalse("Built-in nira_chibi_01 must never be deleted", ThemeCloudDownloadManager.uninstallCompanionPackFromVault(vaultRoot, "nira_chibi_01"))

            val extCompInstall = ThemeCloudDownloadManager.installCompanionPackAtomicToVault(
                vaultRoot, stagingRoot, "kuro_cat_02", "3.7.0",
                mapOf("parts_atlas.png" to compPng, "rig_companion.json" to compJson),
                mapOf("parts_atlas.png" to compPngSha, "rig_companion.json" to compJsonSha)
            )
            assertTrue("External R2 companion must install cleanly: ${extCompInstall.detail}", extCompInstall.success)
            assertTrue(ThemeCloudDownloadManager.uninstallCompanionPackFromVault(vaultRoot, "kuro_cat_02"))
            assertTrue("nira_chibi_01 must stay intact after external companion delete", builtInCompFile.isFile)

            // Wallpaper uninstall & No-Blackout fallback
            assertTrue(ThemeCloudDownloadManager.uninstallWallpaperPackFromVault(vaultRoot, "active_wall_01"))
            assertTrue("User local video untouched after R2 wallpaper delete", userLocalVideo.isFile)
            assertEquals(
                WallpaperPrefs.DEFAULT_THEME_MODE,
                ThemeCloudDownloadManager.resolveNoBlackoutFallbackMode(
                    currentThemeMode = WallpaperPrefs.THEME_USER_VIDEO,
                    activeR2WallpaperId = "active_wall_01",
                    removedWallpaperId = "active_wall_01"
                )
            )

            // 5. Bounded preview cache (<= 40 MB default; test LRU cap enforcement deterministically)
            val thumb = buildMinimalPngBytes(256, 256)
            val f1 = R2CatalogClient.putPreviewThumbnailBounded(cacheRoot, "item_01", "png", thumb, maxCacheBytes = 80L)
            assertNotNull(f1)
            f1!!.setLastModified(1_000L)
            val f2 = R2CatalogClient.putPreviewThumbnailBounded(cacheRoot, "item_02", "png", thumb, maxCacheBytes = 80L)
            assertNotNull(f2)
            f2!!.setLastModified(2_000L)
            val f3 = R2CatalogClient.putPreviewThumbnailBounded(cacheRoot, "item_03", "png", thumb, maxCacheBytes = 80L)
            assertNotNull(f3)
            val previewDir = File(cacheRoot, R2CatalogClient.PREVIEW_CACHE_DIR_NAME)
            assertTrue("Preview cache must stay <= configured cap", SmartCacheCleaner.measureDirBytes(previewDir) <= 80L)
            assertFalse("Oldest thumbnail must be LRU evicted", f1.exists())
            assertEquals(40L * 1024L * 1024L, SmartCacheCleaner.MAX_R2_PREVIEW_CACHE_BYTES)
        } finally {
            tmpDir.deleteRecursively()
        }

        // 6. All 5 new Queue 8 Local-Only prefs MUST be excluded from Cloud Firestore
        val q8Keys = listOf(
            WallpaperPrefs.KEY_R2_INDEX_ETAG,
            WallpaperPrefs.KEY_R2_SHARD_ETAGS_JSON,
            WallpaperPrefs.KEY_R2_CATALOG_SIG_REQUIRED,
            WallpaperPrefs.KEY_ACTIVE_R2_WALLPAPER_ID,
            WallpaperPrefs.KEY_R2_PREVIEW_CACHE_CAP_MB
        )
        for (k in q8Keys) {
            assertTrue("Local-Only key '$k' must be in LOCAL_ONLY_EXCLUDED_KEYS", Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(k))
        }

        // 7. NiraWallpaperService.kt stays 100% offline
        val svcSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        for (bad in listOf("R2CatalogClient", "AssetSecurityValidator", "CatalogSignatureVerifier", "HttpURLConnection", "com.google.firebase")) {
            assertFalse("NiraWallpaperService.kt must remain 100% offline (found $bad)", svcSrc.contains(bad))
        }

        // 8. Zero secrets in Cloudflare templates
        val secretPatterns = listOf(
            Regex("-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----"),
            Regex("\\bghp_[A-Za-z0-9]{36}\\b"),
            Regex("\\bgithub_pat_[A-Za-z0-9_]{20,}\\b"),
            Regex("\\bAIza[0-9A-Za-z_-]{35}\\b"),
            Regex("\\bAKIA[0-9A-Z]{16}\\b")
        )
        for (tplPath in listOf("docs/cloudflare/r2_index_v1.example.json", "docs/cloudflare/r2_signed_url_worker.example.js")) {
            val tpl = resolveRepoFile(tplPath)
            val txt = tpl.readText(Charsets.UTF_8)
            assertTrue("Template must be non-empty: $tplPath", txt.length > 200)
            for (pat in secretPatterns) {
                assertFalse("Secret pattern leaked in $tplPath", pat.containsMatchIn(txt))
            }
        }

        // 9. Exact 1:1 EN/TH XML parity, 0 Thai in EN + new Kotlin files, 0 banned acronym, EOF markers
        val (enMap, enDupes) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
        val (thMap, thDupes) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
        assertTrue("Duplicate EN keys: $enDupes", enDupes.isEmpty())
        assertTrue("Duplicate TH keys: $thDupes", thDupes.isEmpty())
        assertEquals("EN/TH string key set must match 1:1", enMap.keys, thMap.keys)

        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val bannedAcronym = "D" + "IY"
        val diyRegex = Regex("\\b$bannedAcronym\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enMap) {
            val thVal = thMap[k]!!
            assertFalse("EN string '$k' must contain 0 Thai characters", thaiRegex.containsMatchIn(enVal))
            assertFalse("EN string '$k' must contain 0 $bannedAcronym", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must contain 0 $bannedAcronym", diyRegex.containsMatchIn(thVal))
            assertEquals("Printf placeholders must match for '$k'", extractPrintfSpecifiers(enVal), extractPrintfSpecifiers(thVal))
        }

        val newKotlinFiles = listOf(
            "src/main/java/com/nira/livewallpaper/security/AssetSecurityValidator.kt" to "AssetSecurityValidator.kt",
            "src/main/java/com/nira/livewallpaper/security/CatalogSignatureVerifier.kt" to "CatalogSignatureVerifier.kt",
            "src/main/java/com/nira/livewallpaper/r2/R2CatalogModels.kt" to "R2CatalogModels.kt",
            "src/main/java/com/nira/livewallpaper/r2/R2CatalogClient.kt" to "R2CatalogClient.kt",
            "src/test/java/com/nira/livewallpaper/Queue8R2SecurityTest.kt" to "Queue8R2SecurityTest.kt"
        )
        for ((relPath, fname) in newKotlinFiles) {
            val file = resolveAppFile(relPath)
            val src = file.readText(Charsets.UTF_8)
            assertFalse("0 Thai characters allowed in $relPath", thaiRegex.containsMatchIn(src))
            assertFalse("0 $bannedAcronym allowed in $relPath", diyRegex.containsMatchIn(src))
            val lastLine = file.readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }.orEmpty().trim()
            assertEquals("EOF_VERIFIED footer required on $relPath", "// EOF_VERIFIED: $fname", lastLine)
        }

        // 10. V3.7.0+ (VC >= 36) alignment (forward-compatible), ProGuard rules, & 0 bundled .mp4
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        assertNotNull("versionCode must be declared", vcMatch)
        assertTrue("versionCode must be >= 36", vcMatch!!.groupValues[1].toInt() >= 36)
        assertTrue("versionName must be valid SemVer", Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle))

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val dispMatch = Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC (\\d+)\\)\"").find(mainActSrc)
        assertNotNull("APP_VERSION_DISPLAY must declare V3.x.y (VC >= 36)", dispMatch)
        assertTrue("APP_VERSION_DISPLAY VC must be >= 36", dispMatch!!.groupValues[1].toInt() >= 36)

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "DEFAULT_PATCH_VERSION must declare Bundled V3.x.y",
            Regex("DEFAULT_PATCH_VERSION\\s*=\\s*\"Bundled V\\d+\\.\\d+\\.\\d+\"").containsMatchIn(prefsSrc)
        )
        assertTrue("Migration must include Bundled V3.6.4", prefsSrc.contains("\"Bundled V3.6.4\""))

        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue("ProGuard must keep com.nira.livewallpaper.security.**", proguard.contains("com.nira.livewallpaper.security.**"))
        assertTrue("ProGuard must keep com.nira.livewallpaper.r2.**", proguard.contains("com.nira.livewallpaper.r2.**"))

        val mp4s = resolveAppDir("src/main/assets").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }
            .toList()
        assertTrue("Zero bundled .mp4 allowed", mp4s.isEmpty())
    }
}
// EOF_VERIFIED: Queue8R2SecurityTest.kt
