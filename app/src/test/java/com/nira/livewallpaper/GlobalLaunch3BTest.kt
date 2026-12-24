package com.nira.livewallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 3B (V3.5.7 / VC 28):
 * - Gate A: 10-Theme Launch Catalog integrity (6 Mass Premium / 4 Core Fanbase, unique IDs,
 *   locked `cyber_ai_set_01` Sandbox invariants, valid `sharedTokens`, 1:1 EN/TH XML parity,
 *   and 4 new Local-Only prefs excluded from Cloud Firestore).
 * - Gate B: Hybrid Billing SKUs (Single Packs, NIRA Studio Pass, Lifetime Pro), PPP price resolution,
 *   `CloudflareReceiptVerifier` HTTPS-only guard, JSON contract parsing, and `evaluateNoBlackoutFallback()`.
 * - Gate C: `ThemeCloudDownloadManager` R2 catalog template parsing, per-file SHA-256 verification,
 *   Zip-Slip / Path-Traversal & `.dex/.jar/.so/.apk/.sh/.mp4` rejection, Atomic Staging-to-Swap,
 *   and Tier B User Vault isolation on uninstall.
 * - Gate D: Zero-secret Cloudflare templates & 100% offline `NiraWallpaperService` boundary.
 */
class GlobalLaunch3BTest {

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

    private fun parseStringsXml(file: File): Pair<Map<String, String>, List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        val duplicates = ArrayList<String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val nameAttr = node.attributes?.getNamedItem("name")?.nodeValue?.trim().orEmpty()
            val textVal = node.textContent ?: ""
            if (nameAttr.isNotEmpty()) {
                if (map.containsKey(nameAttr)) duplicates.add(nameAttr)
                map[nameAttr] = textVal
            }
        }
        return map to duplicates
    }

    private fun extractFormatSpecifiers(raw: String): List<String> {
        val cleaned = raw.replace("%%", "")
        val regex = Regex("%(\\d+\\$)?[+-]?\\d*(\\.\\d+)?[sdf]")
        return regex.findAll(cleaned).map { it.value }.sorted().toList()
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

    @Test
    fun gateA_tenThemeLaunchCatalog_sixtyFortySplitInvariantsAndXmlParity() {
        val descriptors = ThemeLaunchCatalogV357.LAUNCH_DESCRIPTORS
        assertEquals("Expected exactly 10 launch theme sets", 10, descriptors.size)
        assertEquals(
            "Expected 6 Mass Premium sets (60%)",
            6,
            ThemeLaunchCatalogV357.countBySegment(LaunchAudienceSegment.MASS_PREMIUM)
        )
        assertEquals(
            "Expected 4 Core Fanbase sets (40%)",
            4,
            ThemeLaunchCatalogV357.countBySegment(LaunchAudienceSegment.CORE_FANBASE)
        )

        val uniqueIds = HashSet<String>()
        val hexRegex = Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$")
        val rgbaRegex = Regex("^rgba\\(\\s*\\d{1,3}\\s*,\\s*\\d{1,3}\\s*,\\s*\\d{1,3}\\s*,\\s*(0(\\.\\d+)?|1(\\.0+)?)\\s*\\)$")

        for (desc in descriptors) {
            assertTrue("Duplicate themeId: ${desc.themeId}", uniqueIds.add(desc.themeId))
            assertTrue("Invalid themeId format: ${desc.themeId}", ThemeCloudDownloadManager.isValidThemePackId(desc.themeId))
            assertTrue("Empty EN tags for ${desc.themeId}", desc.tagsEn.isNotEmpty())
            assertTrue("Empty TH tags for ${desc.themeId}", desc.tagsTh.isNotEmpty())

            // Every launch theme MUST have a valid theme_set.json asset on disk
            val manifestFile = resolveAppFile("src/main/assets/themes/${desc.themeId}/theme_set.json")
            val parsed = ThemeSetManifest.parseJsonSafe(manifestFile.readText(Charsets.UTF_8), desc.defaultManifest)
            assertEquals(desc.themeId, parsed.themeId)
            assertTrue("Invalid primaryColorHex on ${desc.themeId}", hexRegex.matches(parsed.sharedTokens.primaryColorHex))
            assertTrue("Invalid accentColorHex on ${desc.themeId}", hexRegex.matches(parsed.sharedTokens.accentColorHex))
            assertTrue("Invalid textPrimaryHex on ${desc.themeId}", hexRegex.matches(parsed.sharedTokens.textPrimaryHex))
            assertTrue("Invalid surfaceGlassCss on ${desc.themeId}", rgbaRegex.matches(parsed.sharedTokens.surfaceGlassCss))
            assertTrue("Invalid borderStrokeCss on ${desc.themeId}", rgbaRegex.matches(parsed.sharedTokens.borderStrokeCss))
            assertEquals("Home transitionMs must be 350ms on ${desc.themeId}", 350, parsed.homeScreen.transitionMs)
            assertEquals("Home blurRadius must be 16 on ${desc.themeId}", 16, parsed.homeScreen.blurRadius)
            assertEquals("Home dimOverlayAlpha must be 0.0f on ${desc.themeId}", 0.0f, parsed.homeScreen.dimOverlayAlpha, 0.0001f)
            assertEquals("Home subjectScale must be 0.92f on ${desc.themeId}", 0.92f, parsed.homeScreen.subjectScale, 0.0001f)
        }

        // Verify locked flagship cyber_ai_set_01 Sandbox baseline invariants
        val flagshipFile = resolveAppFile("src/main/assets/themes/cyber_ai_set_01/theme_set.json")
        val flagship = ThemeSetManifest.parseJsonSafe(flagshipFile.readText(Charsets.UTF_8))
        assertEquals("cyber_ai_set_01", flagship.themeId)
        assertEquals("#00E5FF", flagship.sharedTokens.primaryColorHex)
        assertEquals("#F5D061", flagship.sharedTokens.accentColorHex)
        assertEquals(ThemeSetManifest.CLOCK_MODE_SMART_FIT, flagship.lockScreen.clockModeDefault)
        assertEquals(16, flagship.homeScreen.blurRadius)
        assertEquals(0.0f, flagship.homeScreen.dimOverlayAlpha, 0.0001f)
        assertEquals(350, flagship.homeScreen.transitionMs)
        assertEquals(0.92f, flagship.homeScreen.subjectScale, 0.0001f)

        // Verify 1:1 EN/TH strings.xml parity & format specifiers
        val (enStrings, enDups) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
        val (thStrings, thDups) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
        assertTrue("Duplicate EN keys: $enDups", enDups.isEmpty())
        assertTrue("Duplicate TH keys: $thDups", thDups.isEmpty())
        assertEquals("EN/TH key set mismatch", enStrings.keys, thStrings.keys)
        for ((k, enVal) in enStrings) {
            val thVal = thStrings[k]
            assertNotNull("Missing TH key $k", thVal)
            assertEquals("Format specifier mismatch on $k", extractFormatSpecifiers(enVal), extractFormatSpecifiers(thVal!!))
        }

        // Verify all 4 new V3.5.7 local-only preference keys are excluded from Cloud Firestore
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_BILLING_VERIFIER_URL))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_BILLING_LAST_VERIFIER_STATUS))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_R2_CATALOG_URL))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_R2_LAST_SYNC_STATUS))
    }

    @Test
    fun gateB_hybridBillingCatalog_cloudflareVerifierAndNoBlackoutRule() {
        // 1. Verify all 3 commercial tiers exist in BillingCatalog
        assertNotNull(BillingCatalog.findSku(BillingCatalog.SKU_PACK_SINGLE_TIER1))
        assertNotNull(BillingCatalog.findSku(BillingCatalog.SKU_PACK_SINGLE_TIER2))
        assertNotNull(BillingCatalog.findSku(BillingCatalog.SKU_PACK_CYBER_NEON_01))
        assertNotNull(BillingCatalog.findSku(BillingCatalog.SKU_PACK_RAIN_TOKYO_01))
        assertNotNull(BillingCatalog.findSku(BillingCatalog.SKU_NIRA_PASS_MONTHLY))
        assertNotNull(BillingCatalog.findSku(BillingCatalog.SKU_NIRA_PASS_YEARLY))
        val lifetimeSku = BillingCatalog.findSku(BillingCatalog.SKU_LIFETIME_PRO)
        assertNotNull(lifetimeSku)
        assertTrue("Lifetime Pro must grant full Pass access", lifetimeSku!!.grantsNiraPass)

        // 2. Verify mergeWithBillingSkus across Single Pack, Studio Pass & Lifetime Pro
        val baseFree = UserEntitlements.defaultFree()
        val staticSets = ThemeLaunchCatalogV357.listStaticLaunchManifests()
        val freeOwnedCount = staticSets.count { m: ThemeSetManifest -> ThemeLaunchCatalogV357.isThemeSetOwned(m, baseFree) }
        assertEquals("Expected 3 Free Core launch sets", 3, freeOwnedCount)

        val tier1Ent = BillingCatalog.mergeWithBillingSkus(baseFree, setOf(BillingCatalog.SKU_PACK_SINGLE_TIER1))
        val carbonSet = staticSets.first { it.themeId == ThemeLaunchCatalogV357.ID_OBSIDIAN_CARBON_GRID }
        val crimsonSet = staticSets.first { it.themeId == ThemeLaunchCatalogV357.ID_NIRA_CRIMSON_PROTOCOL }
        assertTrue(ThemeLaunchCatalogV357.isThemeSetOwned(carbonSet, tier1Ent))
        assertFalse(ThemeLaunchCatalogV357.isThemeSetOwned(crimsonSet, tier1Ent))

        val lifetimeEnt = BillingCatalog.mergeWithBillingSkus(baseFree, setOf(BillingCatalog.SKU_LIFETIME_PRO))
        assertTrue(lifetimeEnt.hasNiraPass)
        for (m in staticSets) {
            assertTrue("Lifetime Pro must unlock ${m.themeId}", ThemeLaunchCatalogV357.isThemeSetOwned(m, lifetimeEnt))
        }

        // 3. PPP localized formattedPrice priority + sideload fallback
        val pppLabel = ThemeLaunchCatalogV357.resolveUnlockPriceLabel(
            item = carbonSet,
            livePrices = mapOf(BillingCatalog.SKU_PACK_SINGLE_TIER1 to "¥220"),
            preferThai = false
        )
        assertEquals("¥220", pppLabel)
        assertEquals("$1.49", ThemeLaunchCatalogV357.resolveUnlockPriceLabel(carbonSet, emptyMap(), preferThai = false))
        assertEquals("฿39", ThemeLaunchCatalogV357.resolveUnlockPriceLabel(carbonSet, emptyMap(), preferThai = true))

        // 4. CloudflareReceiptVerifier HTTPS-only validation & JSON contract parsing
        assertTrue(CloudflareReceiptVerifier.isValidVerifierEndpoint("https://billing.nira.example.workers.dev/verify"))
        assertFalse(CloudflareReceiptVerifier.isValidVerifierEndpoint("http://billing.nira.example.workers.dev/verify"))
        assertFalse(CloudflareReceiptVerifier.isValidVerifierEndpoint(""))
        assertFalse(CloudflareReceiptVerifier.isValidVerifierEndpoint("ftp://billing.example.com/verify"))

        val reqJson = CloudflareReceiptVerifier.buildVerifyRequestJson(
            packageName = "com.nira.livewallpaper",
            productId = BillingCatalog.SKU_NIRA_PASS_MONTHLY,
            productType = "subs",
            purchaseToken = "synthetic-test-token-value",
            appVersionCode = 28
        )
        assertTrue(reqJson.contains("com.nira.livewallpaper"))
        assertTrue(reqJson.contains("nira_pass_monthly"))

        val activeResp = CloudflareReceiptVerifier.parseWorkerResponseJson(
            """{"valid":true,"acknowledged":true,"entitlementState":"ACTIVE","productId":"nira_pass_monthly","expiryTimeMillis":1899999999000,"grantsNiraPass":true,"grantsLifetimePro":false,"verifiedAtMillis":1766534400000}"""
        )
        assertNotNull(activeResp)
        assertTrue(activeResp!!.isEntitledActive)
        assertFalse(activeResp.isExpiredOrRevoked)

        val expiredResp = CloudflareReceiptVerifier.parseWorkerResponseJson(
            """{"valid":false,"acknowledged":true,"entitlementState":"EXPIRED","productId":"nira_pass_monthly","expiryTimeMillis":1700000000000,"grantsNiraPass":false,"grantsLifetimePro":false,"verifiedAtMillis":1766534400000}"""
        )
        assertNotNull(expiredResp)
        assertFalse(expiredResp!!.isEntitledActive)
        assertTrue(expiredResp.isExpiredOrRevoked)
        assertNull(CloudflareReceiptVerifier.parseWorkerResponseJson("{malformed"))
        assertNull(CloudflareReceiptVerifier.parseWorkerResponseJson(""))

        // 5. No-Blackout Subscription Expiry Guarantee
        // Case A: Expired subscription while paid character theme was active -> safe fallback to flagship cyber_ai_set_01
        val expiredCharFallback = CloudflareReceiptVerifier.evaluateNoBlackoutFallback(
            activeThemeSetId = ThemeLaunchCatalogV357.ID_NIRA_CRIMSON_PROTOCOL,
            entitlements = baseFree,
            catalogManifests = staticSets
        )
        assertTrue(expiredCharFallback.fallbackApplied)
        assertEquals(ThemeLaunchCatalogV357.ID_CYBER_AI_SET_01, expiredCharFallback.resolvedThemeSetId)
        assertTrue(expiredCharFallback.blackoutPrevented)
        assertTrue(expiredCharFallback.userVaultUntouched)

        // Case B: Expired subscription while paid Mass Premium theme was active -> safe fallback to minimal_obsidian_amoled
        val expiredMassFallback = CloudflareReceiptVerifier.evaluateNoBlackoutFallback(
            activeThemeSetId = ThemeLaunchCatalogV357.ID_OBSIDIAN_CARBON_GRID,
            entitlements = baseFree,
            catalogManifests = staticSets
        )
        assertTrue(expiredMassFallback.fallbackApplied)
        assertEquals(ThemeLaunchCatalogV357.ID_MINIMAL_OBSIDIAN, expiredMassFallback.resolvedThemeSetId)
        assertTrue(expiredMassFallback.blackoutPrevented)

        // Case C: Owned Single Pack theme stays intact without fallback
        val ownedSingleKeep = CloudflareReceiptVerifier.evaluateNoBlackoutFallback(
            activeThemeSetId = ThemeLaunchCatalogV357.ID_OBSIDIAN_CARBON_GRID,
            entitlements = tier1Ent,
            catalogManifests = staticSets
        )
        assertFalse(ownedSingleKeep.fallbackApplied)
        assertEquals(ThemeLaunchCatalogV357.ID_OBSIDIAN_CARBON_GRID, ownedSingleKeep.resolvedThemeSetId)
    }

    @Test
    fun gateC_r2DownloadManager_sha256ZipSlipWhitelistAndAtomicVaultIsolation() {
        // 1. Parse standalone R2 catalog template and verify all 10 packs & whitelisted extensions
        val r2TemplateFile = resolveRepoFile("docs/cloudflare/r2_theme_catalog.example.json")
        val parsedCatalog = ThemeCloudDownloadManager.parseR2CatalogJson(r2TemplateFile.readText(Charsets.UTF_8))
        assertNotNull("Failed to parse r2_theme_catalog.example.json", parsedCatalog)
        assertEquals(10, parsedCatalog!!.packs.size)
        for (pack in parsedCatalog.packs) {
            assertTrue("Pack ${pack.themeId} must list files", pack.files.isNotEmpty())
            for (f in pack.files) {
                assertNotNull("Disallowed path in R2 template: ${f.relativePath}", ThemeCloudDownloadManager.sanitizeThemePackEntryPath(f.relativePath))
                assertTrue("Invalid SHA-256 hex in template: ${f.sha256}", PatchSecurityValidator.isValidSha256Hex(f.sha256))
                val resolved = ThemeCloudDownloadManager.resolveHttpsPackUrl(parsedCatalog.r2BaseUrl, f.url)
                assertNotNull("Non-HTTPS URL in R2 template: ${f.url}", resolved)
            }
        }

        // 2. Strict HTTPS-only URL guard
        assertNull(ThemeCloudDownloadManager.resolveHttpsPackUrl("http://insecure.example.com/", "pack.json"))
        assertNull(ThemeCloudDownloadManager.resolveHttpsPackUrl("https://r2.example.com/", "http://downgrade.example.com/a.webp"))
        assertNotNull(ThemeCloudDownloadManager.resolveHttpsPackUrl("https://r2.example.com/nira/", "packs/a/bg.webp"))

        // 3. Strict Zip-Slip / Path-Traversal & Safe Asset Whitelist (.png/.webp/.json/.glsl ONLY)
        assertNotNull(ThemeCloudDownloadManager.sanitizeThemePackEntryPath("theme_set.json"))
        assertNotNull(ThemeCloudDownloadManager.sanitizeThemePackEntryPath("textures/bg.webp"))
        assertNotNull(ThemeCloudDownloadManager.sanitizeThemePackEntryPath("textures/overlay.png"))
        assertNotNull(ThemeCloudDownloadManager.sanitizeThemePackEntryPath("shaders/fx.glsl"))

        val rejectedPaths = listOf(
            "../evil.png",
            "../../etc/passwd.json",
            "/etc/passwd.json",
            "textures\\evil.png",
            "dir/sub/../../escape.webp",
            "C:/evil.json",
            "bad\u0000name.png",
            "classes.dex",
            "inject.jar",
            "libnative.so",
            "dropper.apk",
            "run.sh",
            "video.mp4",
            "clip.webm",
            "script.js"
        )
        for (bad in rejectedPaths) {
            assertNull("Expected rejection for unsafe/disallowed path: $bad", ThemeCloudDownloadManager.sanitizeThemePackEntryPath(bad))
        }

        // 4. Atomic Staging-to-Swap install + SHA-256 verification + Tier B Vault Isolation on Uninstall
        val tempRoot = Files.createTempDirectory("nira_r2_gate_c_").toFile()
        try {
            val vaultRoot = File(tempRoot, "nira_vault").apply { mkdirs() }
            val stagingRoot = File(tempRoot, "theme_dl_staging")

            // Plant Tier B user-imported local video in nira_vault/videos/user_local/custom_loop.mp4
            val userVideoDir = File(vaultRoot, "videos/user_local").apply { mkdirs() }
            val userVideoFile = File(userVideoDir, "custom_loop.mp4")
            userVideoFile.writeBytes("USER_LOCAL_VIDEO_PAYLOAD_DO_NOT_TOUCH".toByteArray(Charsets.UTF_8))

            val jsonPayload = """{"themeId":"liquid_glass_frost","name":"Liquid Glass Frost"}""".toByteArray(Charsets.UTF_8)
            val webpPayload = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x01, 0x02, 0x03, 0x04)
            val jsonSha = ThemeCloudDownloadManager.computeSha256Hex(jsonPayload)
            val webpSha = ThemeCloudDownloadManager.computeSha256Hex(webpPayload)

            // 4A. Corrupted SHA-256 MUST fail cleanly without writing to vault
            val badShaRes = ThemeCloudDownloadManager.installFilesAtomicToVault(
                vaultRootDir = vaultRoot,
                stagingRootDir = stagingRoot,
                themeId = "liquid_glass_frost",
                packVersion = "3.5.7",
                filePayloads = mapOf("theme_set.json" to jsonPayload),
                expectedSha256ByPath = mapOf("theme_set.json" to "f".repeat(64))
            )
            assertFalse("Corrupted SHA-256 must fail", badShaRes.success)
            assertFalse(ThemeCloudDownloadManager.inspectInstalledPackStatus(vaultRoot, "liquid_glass_frost").isInstalledInVault)

            // 4B. Valid SHA-256 installs atomically into nira_vault/themes/liquid_glass_frost/
            val okRes = ThemeCloudDownloadManager.installFilesAtomicToVault(
                vaultRootDir = vaultRoot,
                stagingRootDir = stagingRoot,
                themeId = "liquid_glass_frost",
                packVersion = "3.5.7",
                filePayloads = mapOf("theme_set.json" to jsonPayload, "bg.webp" to webpPayload),
                expectedSha256ByPath = mapOf("theme_set.json" to jsonSha, "bg.webp" to webpSha)
            )
            assertTrue("Valid R2 pack install must succeed: ${okRes.messageEn}", okRes.success)
            assertEquals(2, okRes.filesInstalled)
            val status = ThemeCloudDownloadManager.inspectInstalledPackStatus(vaultRoot, "liquid_glass_frost")
            assertTrue(status.isInstalledInVault)
            assertEquals("3.5.7", status.packVersion)

            // 4C. ZIP Slip & forbidden extension (.dex/.so/.apk) rejection inside ZIP stream
            val zipSlipBytes = buildZipBytes(mapOf("../escape.png" to webpPayload))
            val zipSlipRes = ThemeCloudDownloadManager.extractZipPackAtomicToVault(
                vaultRoot, stagingRoot, "obsidian_carbon_grid", "3.5.7", ByteArrayInputStream(zipSlipBytes)
            )
            assertFalse("Zip-Slip archive must be rejected", zipSlipRes.success)

            val evilDexZip = buildZipBytes(mapOf("theme_set.json" to jsonPayload, "classes.dex" to byteArrayOf(1, 2, 3)))
            val evilDexRes = ThemeCloudDownloadManager.extractZipPackAtomicToVault(
                vaultRoot, stagingRoot, "obsidian_carbon_grid", "3.5.7", ByteArrayInputStream(evilDexZip)
            )
            assertFalse(".dex inside ZIP must be rejected", evilDexRes.success)

            val evilSoZip = buildZipBytes(mapOf("libevil.so" to byteArrayOf(1, 2, 3)))
            assertFalse(
                ".so inside ZIP must be rejected",
                ThemeCloudDownloadManager.extractZipPackAtomicToVault(
                    vaultRoot, stagingRoot, "obsidian_carbon_grid", "3.5.7", ByteArrayInputStream(evilSoZip)
                ).success
            )

            val evilApkZip = buildZipBytes(mapOf("bad.apk" to byteArrayOf(1, 2, 3)))
            assertFalse(
                ".apk inside ZIP must be rejected",
                ThemeCloudDownloadManager.extractZipPackAtomicToVault(
                    vaultRoot, stagingRoot, "obsidian_carbon_grid", "3.5.7", ByteArrayInputStream(evilApkZip)
                ).success
            )

            // 4D. Valid ZIP installs cleanly
            val cleanZip = buildZipBytes(mapOf("theme_set.json" to jsonPayload, "fx.glsl" to "void main(){}".toByteArray()))
            val cleanZipRes = ThemeCloudDownloadManager.extractZipPackAtomicToVault(
                vaultRoot, stagingRoot, "obsidian_carbon_grid", "3.5.7",
                ByteArrayInputStream(cleanZip),
                mapOf("theme_set.json" to jsonSha)
            )
            assertTrue("Clean ZIP must install: ${cleanZipRes.messageEn}", cleanZipRes.success)

            // 4E. Tier B User Vault Isolation: uninstall removes ONLY themes/liquid_glass_frost, preserving user video & other packs!
            assertTrue(ThemeCloudDownloadManager.uninstallThemePackFromVault(vaultRoot, "liquid_glass_frost"))
            assertFalse(ThemeCloudDownloadManager.inspectInstalledPackStatus(vaultRoot, "liquid_glass_frost").isInstalledInVault)
            assertTrue("Other theme pack must remain intact", ThemeCloudDownloadManager.inspectInstalledPackStatus(vaultRoot, "obsidian_carbon_grid").isInstalledInVault)
            assertTrue("User-imported local video MUST remain 100% untouched!", userVideoFile.isFile && userVideoFile.length() > 0L)
            assertFalse("Traversal themeId must be rejected on uninstall", ThemeCloudDownloadManager.uninstallThemePackFromVault(vaultRoot, "../videos"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun gateD_zeroSecretTemplatesAndOfflineServiceBoundary() {
        val secretPatterns = listOf(
            Regex("-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----"),
            Regex("\\bghp_[A-Za-z0-9]{36}\\b"),
            Regex("\\bgithub_pat_[A-Za-z0-9_]{20,}\\b"),
            Regex("\\bAIza[0-9A-Za-z_-]{35}\\b"),
            Regex("\\bAKIA[0-9A-Z]{16}\\b")
        )
        val templates = listOf(
            resolveRepoFile("docs/cloudflare/billing_verifier_worker.example.js"),
            resolveRepoFile("docs/cloudflare/r2_theme_catalog.example.json")
        )
        for (tpl in templates) {
            val txt = tpl.readText(Charsets.UTF_8)
            assertTrue("Template must be non-empty: ${tpl.name}", txt.length > 100)
            for (pat in secretPatterns) {
                assertFalse("Secret pattern leaked in ${tpl.name}: ${pat.pattern}", pat.containsMatchIn(txt))
            }
        }

        // Verify 100% offline boundary on NiraWallpaperService & ThemeLaunchCatalogV357
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        val forbiddenInService = listOf("HttpURLConnection", "CloudflareReceiptVerifier", "ThemeCloudDownloadManager", "PlayBillingManager", "java.net.URL")
        for (sym in forbiddenInService) {
            assertFalse("NiraWallpaperService must remain 100% offline (found $sym)", serviceSrc.contains(sym))
        }

        val catalogSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ThemeLaunchCatalogV357.kt").readText(Charsets.UTF_8)
        assertFalse("ThemeLaunchCatalogV357 must stay 100% offline", catalogSrc.contains("HttpURLConnection"))
    }
}
// EOF_VERIFIED: GlobalLaunch3BTest.kt
