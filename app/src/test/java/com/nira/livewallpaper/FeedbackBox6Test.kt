package com.nira.livewallpaper

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 6 (V3.6.2 / VC 33 — In-App Feedback Box):
 *
 * - Gate A: Payload Schema & Validation (4 categories, rating 0..5, trimmed message <= 500 chars,
 *           strict Zero-PII JSON key allowlist, normalized activeMode mapping).
 * - Gate B: Zero-PII Sanitizer & Anti-Spam Cooldown (emails, phones, content:///file:// URIs,
 *           local paths, tokens, UIDs redacted; 5-minute 300_000 ms cooldown enforced).
 * - Gate C: HTTPS-Only, Zero Review Gating & 100% Offline Wallpaper Service Audit.
 * - Gate D: Local-Only Prefs Exclusion, 1:1 EN/TH XML Parity, 0 Hardcoded Thai, 0 DIY,
 *           Cloudflare Worker Template Hygiene & Version VC 33 / 3.6.2 Alignment.
 */
class FeedbackBox6Test {

    private fun resolveRepoFile(relativeFromRepo: String): File {
        val candidates = listOf(
            File(relativeFromRepo),
            File("../$relativeFromRepo")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromRepo from cwd=${File(".").absolutePath}")
    }

    private fun resolveAppFile(relativeFromApp: String): File {
        val candidates = listOf(
            File("app/$relativeFromApp"),
            File(relativeFromApp),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromApp from cwd=${File(".").absolutePath}")
    }

    private fun resolveAppDir(relativeFromApp: String): File {
        val candidates = listOf(
            File("app/$relativeFromApp"),
            File(relativeFromApp),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate dir $relativeFromApp from cwd=${File(".").absolutePath}")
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

    @Test
    fun gateA_payloadSchemaValidationAndAllowedZeroPiiContextOnly() {
        // 1. Exactly 4 quick categories with unique wire codes and round-trip lookup
        val allCats = FeedbackCategory.values()
        assertEquals(4, allCats.size)
        val wireCodes = allCats.map { it.wireCode }.toSet()
        assertEquals(
            setOf("theme_character_request", "feature_idea", "ux_design", "general_feedback"),
            wireCodes
        )
        for (cat in allCats) {
            assertEquals(cat, FeedbackCategory.fromWireCode(cat.wireCode))
        }
        assertNull(FeedbackCategory.fromWireCode("unknown_cat"))

        val sampleCtx = FeedbackContextMeta(
            vc = 33,
            versionName = "3.6.2",
            appLang = "th",
            activeMode = FeedbackSubmitClient.MODE_CUSTOM_STUDIO,
            androidApi = 35,
            companionEnabled = true
        )

        // 2. Rating bounds strictly 0..5 (0 = skipped)
        for (r in 0..5) {
            val built = FeedbackSubmitClient.validateAndBuildPayload(
                category = FeedbackCategory.FEATURE_IDEA,
                rating = r,
                rawMessage = "  Love the 60 fps mini companion rig!  ",
                contextMeta = sampleCtx
            )
            assertNotNull("Rating $r should be valid", built)
            assertEquals(r, built!!.rating)
            assertEquals("Love the 60 fps mini companion rig!", built.message)
        }
        assertNull("Rating -1 must be rejected", FeedbackSubmitClient.validateAndBuildPayload(FeedbackCategory.UX_DESIGN, -1, "Good", sampleCtx))
        assertNull("Rating 6 must be rejected", FeedbackSubmitClient.validateAndBuildPayload(FeedbackCategory.UX_DESIGN, 6, "Good", sampleCtx))

        // 3. Message trimming & <= 500 chars enforcement
        assertNull("Blank message must be rejected", FeedbackSubmitClient.validateAndBuildPayload(FeedbackCategory.GENERAL_FEEDBACK, 5, "   \n\t  ", sampleCtx))
        val exact500 = "a".repeat(500)
        val over500 = "a".repeat(501)
        val built500 = FeedbackSubmitClient.validateAndBuildPayload(FeedbackCategory.THEME_CHARACTER_REQUEST, 0, exact500, sampleCtx)
        assertNotNull("Exact 500-char message must pass", built500)
        assertEquals(500, built500!!.message.length)
        assertNull("501-char message must be rejected", FeedbackSubmitClient.validateAndBuildPayload(FeedbackCategory.THEME_CHARACTER_REQUEST, 0, over500, sampleCtx))

        // 4. JSON payload serialization contains ONLY allowlisted Zero-PII fields
        val jsonStr = FeedbackSubmitClient.buildPayloadJson(built500)
        val obj = JSONObject(jsonStr)
        val actualKeys = LinkedHashSet<String>()
        val keyIter = obj.keys()
        while (keyIter.hasNext()) {
            actualKeys.add(keyIter.next())
        }
        assertEquals(FeedbackSubmitClient.ALLOWED_ROOT_JSON_KEYS, actualKeys)
        assertEquals("theme_character_request", obj.getString("category"))
        assertEquals(0, obj.getInt("rating"))
        assertEquals(33, obj.getInt("vc"))
        assertEquals("3.6.2", obj.getString("versionName"))
        assertEquals("th", obj.getString("appLang"))
        assertEquals("custom_studio", obj.getString("activeMode"))
        assertEquals(35, obj.getInt("androidApi"))
        assertTrue(obj.getBoolean("companionEnabled"))

        val forbiddenPiiKeys = listOf("email", "phone", "uid", "userId", "displayName", "imei", "androidId", "gps", "lat", "lon", "filePath", "uri")
        for (badKey in forbiddenPiiKeys) {
            assertFalse("Payload must never include PII key $badKey", obj.has(badKey))
        }

        // 5. Normalized activeMode covers all 5 allowed modes deterministically
        assertEquals(FeedbackSubmitClient.MODE_25D, FeedbackSubmitClient.normalizeActiveMode(WallpaperPrefs.THEME_25D_CYBERLAB, "", false))
        assertEquals(FeedbackSubmitClient.MODE_VIDEO_FAST, FeedbackSubmitClient.normalizeActiveMode(WallpaperPrefs.THEME_USER_VIDEO, "", false))
        assertEquals(FeedbackSubmitClient.MODE_HYBRID, FeedbackSubmitClient.normalizeActiveMode(WallpaperPrefs.THEME_USER_VIDEO, "", true))
        assertEquals(FeedbackSubmitClient.MODE_CUSTOM_STUDIO, FeedbackSubmitClient.normalizeActiveMode(WallpaperPrefs.THEME_25D_CYBERLAB, "custom_studio_0001", false))
        assertEquals(FeedbackSubmitClient.MODE_PROCEDURAL_GLSL, FeedbackSubmitClient.normalizeActiveMode(WallpaperPrefs.THEME_LIVE_SHADER, "", false))
    }

    @Test
    fun gateB_zeroPiiSanitizerAndFiveMinuteAntiSpamCooldown() {
        val dirtyInput = "Contact me at alice.smith@example.com or +66 81-234-5678 / 0891234567 " +
            "video content://media/external/video/98765 file:///storage/emulated/0/DCIM/my_clip.mp4 " +
            "path /storage/emulated/0/Download/test.png uid=SecretUid998877 raw aBcDeFgHiJ1234567890kLmN " +
            "jwt eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3OCJ9.sig12345 — love 60 fps and 30 mm rig!"

        val sanitized = FeedbackSubmitClient.sanitizeZeroPiiFeedbackText(dirtyInput)
        assertFalse("Email must be redacted", sanitized.contains("alice.smith@example.com"))
        assertFalse("Intl phone must be redacted", sanitized.contains("81-234-5678"))
        assertFalse("Local phone must be redacted", sanitized.contains("0891234567"))
        assertFalse("content:// URI must be redacted", sanitized.contains("content://"))
        assertFalse("file:// URI must be redacted", sanitized.contains("file://"))
        assertFalse("Local path must be redacted", sanitized.contains("/storage/emulated/0"))
        assertFalse("Auth KV must be redacted", sanitized.contains("SecretUid998877"))
        assertFalse("Raw Firebase UID must be redacted", sanitized.contains("aBcDeFgHiJ1234567890kLmN"))
        assertFalse("JWT must be redacted", sanitized.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue("Safe technical numbers like 60 fps should remain readable", sanitized.contains("60 fps"))
        assertTrue("Safe technical numbers like 30 mm should remain readable", sanitized.contains("30 mm"))
        assertTrue("Sanitized text must remain <= 500 chars", sanitized.length <= FeedbackSubmitClient.MAX_MESSAGE_CHARS)

        // Offline summary must also remain Zero-PII
        val ctx = FeedbackContextMeta(33, "3.6.2", "en", FeedbackSubmitClient.MODE_25D, 35, false)
        val payload = FeedbackSubmitClient.validateAndBuildPayload(FeedbackCategory.GENERAL_FEEDBACK, 4, dirtyInput, ctx)
        assertNotNull(payload)
        val offlineSummary = FeedbackSubmitClient.buildOfflineCopySummary(payload!!)
        assertFalse(offlineSummary.contains("alice.smith@example.com"))
        assertFalse(offlineSummary.contains("content://"))
        assertTrue(offlineSummary.contains("vc=33"))
        assertTrue(offlineSummary.contains("mode=25d"))

        // Anti-spam 5-minute (300_000 ms) cooldown check
        assertEquals(300_000L, FeedbackSubmitClient.COOLDOWN_MS)
        val baseNow = 1_800_000_000_000L
        assertEquals(0L, FeedbackSubmitClient.remainingCooldownSec(0L, baseNow))
        assertEquals(300L, FeedbackSubmitClient.remainingCooldownSec(baseNow, baseNow + 1L))
        assertEquals(150L, FeedbackSubmitClient.remainingCooldownSec(baseNow, baseNow + 150_000L))
        assertEquals(1L, FeedbackSubmitClient.remainingCooldownSec(baseNow, baseNow + 299_001L))
        assertEquals(0L, FeedbackSubmitClient.remainingCooldownSec(baseNow, baseNow + 300_000L))
        assertEquals(0L, FeedbackSubmitClient.remainingCooldownSec(baseNow, baseNow + 600_000L))
        // Backward clock drift must never lock out user permanently
        assertEquals(0L, FeedbackSubmitClient.remainingCooldownSec(baseNow + 50_000L, baseNow))
    }

    @Test
    fun gateC_httpsOnlyZeroReviewGatingAndOfflineWallpaperServiceAudit() {
        // 1. HTTPS-only proxy validation (reject http://, blank, embedded userInfo, localhost)
        assertTrue(FeedbackSubmitClient.isValidFeedbackProxyUrl("https://feedback.nira.workers.dev/v1/submit"))
        assertFalse("Cleartext http:// must be rejected", FeedbackSubmitClient.isValidFeedbackProxyUrl("http://feedback.nira.workers.dev/v1/submit"))
        assertFalse("Blank URL must be rejected", FeedbackSubmitClient.isValidFeedbackProxyUrl(""))
        assertFalse("Whitespace URL must be rejected", FeedbackSubmitClient.isValidFeedbackProxyUrl("   "))
        assertFalse("Embedded credentials (userInfo) must be rejected", FeedbackSubmitClient.isValidFeedbackProxyUrl("https://user:pass@feedback.nira.workers.dev/submit"))
        assertFalse("Localhost must be rejected", FeedbackSubmitClient.isValidFeedbackProxyUrl("https://localhost/feedback"))
        assertFalse("Loopback IP must be rejected", FeedbackSubmitClient.isValidFeedbackProxyUrl("https://127.0.0.1/feedback"))
        assertFalse("Non-HTTP scheme must be rejected", FeedbackSubmitClient.isValidFeedbackProxyUrl("file:///etc/passwd"))

        assertEquals(FeedbackSubmitStatus.UNCONFIGURED_PROXY, FeedbackSubmitClient.evaluateProxyUrlStatus(""))
        assertEquals(FeedbackSubmitStatus.UNCONFIGURED_PROXY, FeedbackSubmitClient.evaluateProxyUrlStatus("   "))
        assertEquals(FeedbackSubmitStatus.INVALID_PROXY, FeedbackSubmitClient.evaluateProxyUrlStatus("http://insecure.example.com/feedback"))
        assertEquals(FeedbackSubmitStatus.INVALID_PROXY, FeedbackSubmitClient.evaluateProxyUrlStatus("https://user:secret@example.com/feedback"))
        assertNull(FeedbackSubmitClient.evaluateProxyUrlStatus("https://feedback.nira.workers.dev/feedback"))

        // 2. Zero Review Gating audit across FeedbackSubmitClient.kt & FeedbackUiBinder.kt
        val clientSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/FeedbackSubmitClient.kt").readText(Charsets.UTF_8)
        val binderSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/FeedbackUiBinder.kt").readText(Charsets.UTF_8)
        val forbiddenGatingTokens = listOf("market://", "play.google.com", "ReviewManager", "ReviewInfo")
        for (tok in forbiddenGatingTokens) {
            assertFalse("FeedbackSubmitClient.kt must never contain review gating token '$tok'", clientSrc.contains(tok, ignoreCase = true))
            assertFalse("FeedbackUiBinder.kt must never contain review gating token '$tok'", binderSrc.contains(tok, ignoreCase = true))
        }

        // 3. 100% Offline NiraWallpaperService.kt audit
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        val forbiddenOfflineTokens = listOf("java.net.", "HttpURLConnection", "FeedbackSubmitClient", "FeedbackUiBinder", "com.google.firebase")
        for (tok in forbiddenOfflineTokens) {
            assertFalse("NiraWallpaperService.kt must remain 100% offline (found '$tok')", serviceSrc.contains(tok))
        }
    }

    @Test
    fun gateD_localOnlyPrefsBilingualParityWorkerHygieneAndVersion362Alignment() {
        // 1. All 3 new feedback keys registered in FirestoreVaultSchema.LOCAL_ONLY_EXCLUDED_KEYS
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_FEEDBACK_LAST_SUBMIT_MS))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_FEEDBACK_PROXY_URL))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_FEEDBACK_LAST_STATUS))

        // 2. 1:1 EN/TH XML parity, format-specifier parity, 0 duplicates, and 0 DIY
        val (enStrings, enDupes) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
        val (thStrings, thDupes) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
        assertTrue("Duplicate EN string keys: $enDupes", enDupes.isEmpty())
        assertTrue("Duplicate TH string keys: $thDupes", thDupes.isEmpty())
        assertEquals("EN/TH key set must match 1:1", enStrings.keys, thStrings.keys)

        val requiredFeedbackKeys = listOf(
            "feedback_card_title",
            "feedback_card_subtitle",
            "feedback_btn_open",
            "feedback_btn_endpoint",
            "feedback_decoupled_bug_hint",
            "feedback_status_cooldown_format",
            "feedback_status_proxy_ready",
            "feedback_status_offline_ready",
            "feedback_dialog_title",
            "feedback_zero_pii_notice",
            "feedback_label_category",
            "feedback_cat_theme_char",
            "feedback_cat_feature",
            "feedback_cat_ux",
            "feedback_cat_general",
            "feedback_label_rating_optional",
            "feedback_rating_non_gating_note",
            "feedback_rating_skipped",
            "feedback_rating_selected_format",
            "feedback_label_message",
            "feedback_char_counter_format",
            "feedback_message_hint",
            "feedback_btn_meta_toggle",
            "feedback_meta_summary_format",
            "feedback_status_unconfigured_hint",
            "feedback_btn_copy_summary",
            "feedback_btn_submit",
            "feedback_btn_submitting",
            "feedback_toast_validation_empty",
            "feedback_toast_copied",
            "feedback_toast_sent_ok",
            "feedback_toast_cooldown_format",
            "feedback_toast_unconfigured_proxy",
            "feedback_toast_invalid_proxy",
            "feedback_toast_offline",
            "feedback_toast_network_error",
            "feedback_endpoint_title",
            "feedback_endpoint_desc",
            "feedback_endpoint_hint",
            "feedback_endpoint_clear",
            "feedback_endpoint_cleared_toast",
            "feedback_endpoint_save",
            "feedback_endpoint_saved_toast"
        )
        for (reqKey in requiredFeedbackKeys) {
            assertTrue("Missing EN Queue 6 key: $reqKey", enStrings.containsKey(reqKey))
            assertTrue("Missing TH Queue 6 key: $reqKey", thStrings.containsKey(reqKey))
        }

        val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enStrings) {
            val thVal = thStrings[k]
            assertNotNull("Missing TH key $k", thVal)
            assertEquals("Format specifier mismatch on $k", extractFormatSpecifiers(enVal), extractFormatSpecifiers(thVal!!))
            assertFalse("EN string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(thVal))
        }

        // 3. Zero hardcoded Thai strings in new Queue 6 Kotlin files
        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val newKtFiles = listOf(
            "src/main/java/com/nira/livewallpaper/FeedbackSubmitClient.kt",
            "src/main/java/com/nira/livewallpaper/FeedbackUiBinder.kt"
        )
        for (relPath in newKtFiles) {
            val src = resolveAppFile(relPath).readText(Charsets.UTF_8)
            assertFalse("Zero hardcoded Thai allowed in $relPath", thaiRegex.containsMatchIn(src))
            assertTrue("Missing EOF_VERIFIED footer in $relPath", src.trimEnd().endsWith("// EOF_VERIFIED: ${File(relPath).name}"))
        }

        // 4. Cloudflare Worker template hygiene (exists, validates schema, 0 real secrets)
        val workerFile = resolveRepoFile("docs/cloudflare/feedback_proxy_worker.example.js")
        val workerSrc = workerFile.readText(Charsets.UTF_8)
        assertTrue(workerSrc.contains("ALLOWED_CATEGORIES"))
        assertTrue(workerSrc.contains("MAX_MESSAGE_CHARS = 500"))
        assertTrue(workerSrc.contains("RATE_LIMIT_WINDOW_SEC = 300"))
        assertTrue(workerSrc.contains("sanitizeServerZeroPii"))
        assertTrue(workerSrc.trimEnd().endsWith("// EOF_VERIFIED: feedback_proxy_worker.example.js"))

        val forbiddenSecrets = listOf(
            Regex("-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----"),
            Regex("\\bghp_[A-Za-z0-9]{36}\\b"),
            Regex("\\bgithub_pat_[A-Za-z0-9_]{20,}\\b"),
            Regex("\\bAIza[0-9A-Za-z_-]{35}\\b"),
            Regex("\\bAKIA[0-9A-Z]{16}\\b"),
            Regex("hooks\\.slack\\.com/services/"),
            Regex("discord\\.com/api/webhooks/")
        )
        for (secretPat in forbiddenSecrets) {
            assertFalse("Worker template must never contain real secret/webhook matching ${secretPat.pattern}", secretPat.containsMatchIn(workerSrc))
        }

        // 5. Version VC >= 33 / SemVer alignment (forward-compatible), BuildConfig flag, ProGuard keep rules, 0 disallowed perms & 0 bundled .mp4
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        assertNotNull("versionCode must be declared in app/build.gradle.kts", vcMatch)
        val vcVal = vcMatch!!.groupValues[1].toInt()
        assertTrue("versionCode must be >= 33 (found $vcVal)", vcVal >= 33)
        assertTrue(
            "versionName must be valid SemVer",
            Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle)
        )
        assertTrue("buildConfig must be enabled", appGradle.contains("buildConfig = true"))
        assertTrue("FEEDBACK_PROXY_URL BuildConfig field must exist", appGradle.contains("FEEDBACK_PROXY_URL"))

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val dispMatch = Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC (\\d+)\\)\"").find(mainActSrc)
        assertNotNull("MainActivity APP_VERSION_DISPLAY must declare V3.x.y (VC >= 33)", dispMatch)
        assertTrue("MainActivity VC must be >= 33", dispMatch!!.groupValues[1].toInt() >= 33)

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "DEFAULT_PATCH_VERSION must declare Bundled V3.x.y",
            Regex("DEFAULT_PATCH_VERSION\\s*=\\s*\"Bundled V\\d+\\.\\d+\\.\\d+\"").containsMatchIn(prefsSrc)
        )

        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue(proguard.contains("com.nira.livewallpaper.FeedbackSubmitClient"))
        assertTrue(proguard.contains("com.nira.livewallpaper.FeedbackUiBinder"))

        val manifestDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(resolveAppFile("src/main/AndroidManifest.xml"))
        val permNodes = manifestDoc.getElementsByTagName("uses-permission")
        val declaredPerms = ArrayList<String>()
        for (i in 0 until permNodes.length) {
            val permName = permNodes.item(i).attributes?.getNamedItem("android:name")?.nodeValue.orEmpty()
            if (permName.isNotEmpty()) declaredPerms.add(permName)
        }
        val forbiddenPerms = listOf(
            "ACCESS_FINE_LOCATION",
            "ACCESS_COARSE_LOCATION",
            "ACCESS_BACKGROUND_LOCATION",
            "QUERY_ALL_PACKAGES",
            "SYSTEM_ALERT_WINDOW",
            "BIND_ACCESSIBILITY_SERVICE"
        )
        for (fp in forbiddenPerms) {
            assertFalse("Forbidden permission $fp detected", declaredPerms.any { it.contains(fp) })
        }

        val assetsDir = resolveAppDir("src/main/assets")
        val bundledMp4s = assetsDir.walkTopDown().filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }.toList()
        assertTrue("Zero bundled .mp4 assets allowed", bundledMp4s.isEmpty())
    }
}
// EOF_VERIFIED: FeedbackBox6Test.kt
