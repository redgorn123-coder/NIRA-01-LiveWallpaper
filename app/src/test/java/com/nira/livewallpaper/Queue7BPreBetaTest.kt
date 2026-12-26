package com.nira.livewallpaper

import com.nira.livewallpaper.onboarding.FirstTimeOnboardingUiBinder
import com.nira.livewallpaper.ranking.LocalRankTracker
import com.nira.livewallpaper.review.PlayInAppReviewHelper
import com.nira.livewallpaper.settings.OemDeviceSetupHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 7B (V3.6.4 / VC 35 — Directive NIRA-SPEC-2026-Q7-V363-UX5CAT-PREBETA
 * Pillars E-H: First-Time Onboarding 30s, OEM Device Setup Helper, Google Play In-App Review API,
 * and Local-Only Ranking Phase 0):
 *
 * - Gate A: Onboarding Local-Only pref keys, 3 starter directions, safe upgrade guard, and Re-open Setup Guide.
 * - Gate B: OEM manufacturer 6-bucket classifier (Samsung/Pixel/Xiaomi/OnePlus-OPPO/vivo/Generic) & try-catch intent guards.
 * - Gate C: Play In-App Review eligibility + 30-day cooldown + strict Zero Review Gating audit.
 * - Gate D: LocalRankTracker atomic JSON persistence, day-streak math, Early Supporter flag, SmartCacheCleaner
 *           "profile" protection, 1:1 EN/TH 0-Thai-Leak / 0-DIY parity, V3.6.4 (VC 35) alignment, & EOF markers.
 */
class Queue7BPreBetaTest {

    private fun resolveAppFile(relativeFromApp: String): File {
        val direct = File(relativeFromApp)
        if (direct.exists()) return direct
        val fromRoot = File("app", relativeFromApp)
        if (fromRoot.exists()) return fromRoot
        return direct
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

    @Test
    fun gateA_onboardingLocalOnlyKeysAndStarterPresets() {
        // 1. All 3 Queue 7B Local-Only prefs MUST be excluded from Cloud Firestore sync
        assertTrue(
            "KEY_ONBOARDING_COMPLETED must be excluded from Firestore",
            Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_ONBOARDING_COMPLETED)
        )
        assertTrue(
            "KEY_ONBOARDING_STYLE must be excluded from Firestore",
            Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_ONBOARDING_STYLE)
        )
        assertTrue(
            "KEY_REVIEW_LAST_PROMPT_MS must be excluded from Firestore",
            Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_REVIEW_LAST_PROMPT_MS)
        )

        // 2. Starter directions (3 presets) + fallback normalization + launch visibility predicate
        assertEquals(3, FirstTimeOnboardingUiBinder.ALL_STARTER_DIRECTIONS.size)
        assertTrue(FirstTimeOnboardingUiBinder.StarterDirection.MINIMAL_AMOLED in FirstTimeOnboardingUiBinder.ALL_STARTER_DIRECTIONS)
        assertTrue(FirstTimeOnboardingUiBinder.StarterDirection.CHARACTER_25D in FirstTimeOnboardingUiBinder.ALL_STARTER_DIRECTIONS)
        assertTrue(FirstTimeOnboardingUiBinder.StarterDirection.MINI_COMPANION_30MM in FirstTimeOnboardingUiBinder.ALL_STARTER_DIRECTIONS)

        assertEquals(
            FirstTimeOnboardingUiBinder.StarterDirection.MINIMAL_AMOLED,
            FirstTimeOnboardingUiBinder.resolveDirectionByKey("minimal_amoled")
        )
        assertEquals(
            FirstTimeOnboardingUiBinder.StarterDirection.MINI_COMPANION_30MM,
            FirstTimeOnboardingUiBinder.resolveDirectionByKey("  MINI_COMPANION_30MM ")
        )
        assertEquals(
            FirstTimeOnboardingUiBinder.StarterDirection.CHARACTER_25D,
            FirstTimeOnboardingUiBinder.resolveDirectionByKey(null)
        )
        assertEquals(
            FirstTimeOnboardingUiBinder.StarterDirection.CHARACTER_25D,
            FirstTimeOnboardingUiBinder.resolveDirectionByKey("unknown_style")
        )

        assertTrue(FirstTimeOnboardingUiBinder.shouldShowOnLaunch(onboardingCompleted = false))
        assertFalse(FirstTimeOnboardingUiBinder.shouldShowOnLaunch(onboardingCompleted = true))

        // 3. Returning-user upgrade guard & System Settings Re-open Setup Guide action
        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(prefsSrc.contains("KEY_ONBOARDING_COMPLETED"))
        assertTrue(prefsSrc.contains("isUpgradingExistingUser"))

        val settingsBinderSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ui/ProfileSettingsV2UiBinder.kt").readText(Charsets.UTF_8)
        assertTrue(settingsBinderSrc.contains("q7b_settings_reopen_setup_btn"))
        assertTrue(settingsBinderSrc.contains("onReopenOnboardingGuide"))
    }

    @Test
    fun gateB_oemManufacturerSixBucketsAndSafeIntentGuards() {
        // 1. All 6 OEM manufacturer buckets (case-insensitive & sub-brand coverage)
        assertEquals(OemDeviceSetupHelper.OemBucket.SAMSUNG_ONE_UI, OemDeviceSetupHelper.classifyManufacturer("Samsung"))
        assertEquals(OemDeviceSetupHelper.OemBucket.SAMSUNG_ONE_UI, OemDeviceSetupHelper.classifyManufacturer("SAMSUNG Electronics"))
        assertEquals(OemDeviceSetupHelper.OemBucket.GOOGLE_PIXEL, OemDeviceSetupHelper.classifyManufacturer("Google"))
        assertEquals(OemDeviceSetupHelper.OemBucket.GOOGLE_PIXEL, OemDeviceSetupHelper.classifyManufacturer("google"))
        assertEquals(OemDeviceSetupHelper.OemBucket.XIAOMI_HYPEROS, OemDeviceSetupHelper.classifyManufacturer("Xiaomi"))
        assertEquals(OemDeviceSetupHelper.OemBucket.XIAOMI_HYPEROS, OemDeviceSetupHelper.classifyManufacturer("Redmi"))
        assertEquals(OemDeviceSetupHelper.OemBucket.XIAOMI_HYPEROS, OemDeviceSetupHelper.classifyManufacturer("POCO"))
        assertEquals(OemDeviceSetupHelper.OemBucket.ONEPLUS_OPPO, OemDeviceSetupHelper.classifyManufacturer("OnePlus"))
        assertEquals(OemDeviceSetupHelper.OemBucket.ONEPLUS_OPPO, OemDeviceSetupHelper.classifyManufacturer("OPPO"))
        assertEquals(OemDeviceSetupHelper.OemBucket.ONEPLUS_OPPO, OemDeviceSetupHelper.classifyManufacturer("realme"))
        assertEquals(OemDeviceSetupHelper.OemBucket.VIVO_ORIGIN_FUNTOUCH, OemDeviceSetupHelper.classifyManufacturer("vivo"))
        assertEquals(OemDeviceSetupHelper.OemBucket.VIVO_ORIGIN_FUNTOUCH, OemDeviceSetupHelper.classifyManufacturer("iQOO"))
        assertEquals(OemDeviceSetupHelper.OemBucket.GENERIC_ANDROID, OemDeviceSetupHelper.classifyManufacturer("Sony"))
        assertEquals(OemDeviceSetupHelper.OemBucket.GENERIC_ANDROID, OemDeviceSetupHelper.classifyManufacturer("motorola"))
        assertEquals(OemDeviceSetupHelper.OemBucket.GENERIC_ANDROID, OemDeviceSetupHelper.classifyManufacturer(""))
        assertEquals(OemDeviceSetupHelper.OemBucket.GENERIC_ANDROID, OemDeviceSetupHelper.classifyManufacturer(null))

        // 2. Every bucket resolves a complete guidance spec
        for (bucket in OemDeviceSetupHelper.OemBucket.values()) {
            val spec = OemDeviceSetupHelper.resolveGuidanceSpec(bucket)
            assertEquals(bucket, spec.bucket)
            assertTrue("displayNameResId must be set for $bucket", spec.displayNameResId != 0)
            assertTrue("batteryGuideResId must be set for $bucket", spec.batteryGuideResId != 0)
            assertTrue("lockClockGuideResId must be set for $bucket", spec.lockClockGuideResId != 0)
        }

        // 3. Try-catch intent guards & zero new battery/location/package permissions
        val oemSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/settings/OemDeviceSetupHelper.kt").readText(Charsets.UTF_8)
        assertTrue(oemSrc.contains("catch (_: ActivityNotFoundException)"))
        assertTrue(oemSrc.contains("catch (_: SecurityException)"))
        assertTrue(oemSrc.contains("ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS"))
        assertTrue(oemSrc.contains("ACTION_APPLICATION_DETAILS_SETTINGS"))
        assertEquals(
            "All activity.startActivity calls must route through launchIntentSafely",
            1,
            Regex("activity\\.startActivity\\(").findAll(oemSrc).count()
        )

        val manifestDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(resolveAppFile("src/main/AndroidManifest.xml"))
        val permNodes = manifestDoc.getElementsByTagName("uses-permission")
        val perms = ArrayList<String>()
        for (i in 0 until permNodes.length) {
            val n = permNodes.item(i).attributes?.getNamedItem("android:name")?.nodeValue.orEmpty()
            if (n.isNotEmpty()) perms.add(n)
        }
        val forbiddenPerms = listOf(
            "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "ACCESS_FINE_LOCATION",
            "ACCESS_COARSE_LOCATION",
            "ACCESS_BACKGROUND_LOCATION",
            "QUERY_ALL_PACKAGES"
        )
        for (bad in forbiddenPerms) {
            assertFalse("Forbidden permission $bad found in AndroidManifest.xml", perms.any { it.contains(bad) })
        }
    }

    @Test
    fun gateC_playInAppReviewEligibilityCooldownAndZeroReviewGating() {
        val baseNow = 1_760_000_000_000L
        val cooldown = PlayInAppReviewHelper.COOLDOWN_30_DAYS_MS
        assertEquals(30L * 24L * 60L * 60L * 1000L, cooldown)

        // 1. Milestone gate: requires activeDaysCount >= 3 OR customThemesCreated >= 1
        assertFalse(PlayInAppReviewHelper.isEligibleForReview(0, 0, 0L, baseNow))
        assertFalse(PlayInAppReviewHelper.isEligibleForReview(2, 0, 0L, baseNow))
        assertTrue(PlayInAppReviewHelper.isEligibleForReview(3, 0, 0L, baseNow))
        assertTrue(PlayInAppReviewHelper.isEligibleForReview(1, 1, 0L, baseNow))
        assertTrue(PlayInAppReviewHelper.isEligibleForReview(0, 1, 0L, baseNow))

        // 2. 30-day cooldown gate & clock-skew protection
        assertFalse(PlayInAppReviewHelper.isEligibleForReview(5, 2, baseNow, baseNow + cooldown - 1L))
        assertFalse(PlayInAppReviewHelper.isEligibleForReview(5, 2, baseNow, baseNow + (29L * 24L * 3600L * 1000L)))
        assertTrue(PlayInAppReviewHelper.isEligibleForReview(5, 2, baseNow, baseNow + cooldown))
        assertTrue(PlayInAppReviewHelper.isEligibleForReview(5, 2, baseNow, baseNow + cooldown + 60_000L))
        assertFalse(PlayInAppReviewHelper.isEligibleForReview(5, 2, baseNow, baseNow - 10_000L))
        assertFalse(PlayInAppReviewHelper.isEligibleForReview(5, 2, 0L, 0L))

        // 3. STRICT ZERO REVIEW GATING AUDIT
        val reviewSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/review/PlayInAppReviewHelper.kt").readText(Charsets.UTF_8)
        for (forbidden in listOf("FeedbackSubmitClient", "FeedbackUiBinder", "feedback", "rating", "stars", "KEY_FEEDBACK")) {
            assertFalse(
                "PlayInAppReviewHelper.kt must NEVER reference '$forbidden' (Strict Zero Review Gating)",
                reviewSrc.contains(forbidden, ignoreCase = true)
            )
        }
        assertTrue("PlayInAppReviewHelper.kt must catch Throwable for silent sideload No-Op", reviewSrc.contains("catch (_: Throwable)"))

        val feedbackClientSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/FeedbackSubmitClient.kt").readText(Charsets.UTF_8)
        val feedbackUiSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/FeedbackUiBinder.kt").readText(Charsets.UTF_8)
        for (tok in listOf("ReviewManager", "PlayInAppReviewHelper", "play.core.review", "requestReviewFlow", "launchReviewFlow")) {
            assertFalse("FeedbackSubmitClient.kt must have 0 '$tok' references", feedbackClientSrc.contains(tok, ignoreCase = true))
            assertFalse("FeedbackUiBinder.kt must have 0 '$tok' references", feedbackUiSrc.contains(tok, ignoreCase = true))
        }
    }

    @Test
    fun gateD_localRankTrackerAtomicJsonCacheProtectParityAndV364Alignment() {
        val tempVault = Files.createTempDirectory("nira_q7b_rank_test").toFile()
        try {
            // 1. Fresh state defaults (Early Supporter = true, Tier D)
            val initial = LocalRankTracker.readState(tempVault)
            assertEquals(LocalRankTracker.SCHEMA_VERSION, initial.schemaVersion)
            assertEquals(0, initial.activeDaysCount)
            assertEquals(0, initial.activeStreak)
            assertTrue(initial.earlySupporter)
            assertEquals(LocalRankTracker.RankTier.D, initial.tier)

            // 2. Atomic JSON persistence, same-day idempotency, consecutive streak, & missed-day reset
            val day100 = 100L * LocalRankTracker.MILLIS_PER_DAY + 3_600_000L
            val d1 = LocalRankTracker.recordAppOpenDay(tempVault, day100)
            assertEquals(1, d1.activeDaysCount)
            assertEquals(1, d1.activeStreak)
            assertEquals(100L, d1.lastActiveDayEpoch)
            assertTrue(d1.earlySupporter)

            val stateFile = LocalRankTracker.resolveStateFile(tempVault)
            assertTrue("rank_state_v1.json must exist under profile/", stateFile.exists() && stateFile.isFile)
            assertFalse("No leftover .tmp file after atomic rename", File(stateFile.parentFile, "${LocalRankTracker.STATE_FILE_NAME}.tmp").exists())

            val d1Again = LocalRankTracker.recordAppOpenDay(tempVault, day100 + 7_200_000L)
            assertEquals(1, d1Again.activeDaysCount)
            assertEquals(1, d1Again.activeStreak)

            val d2 = LocalRankTracker.recordAppOpenDay(tempVault, 101L * LocalRankTracker.MILLIS_PER_DAY + 1_000L)
            assertEquals(2, d2.activeDaysCount)
            assertEquals(2, d2.activeStreak)

            val d3Gap = LocalRankTracker.recordAppOpenDay(tempVault, 104L * LocalRankTracker.MILLIS_PER_DAY + 1_000L)
            assertEquals(3, d3Gap.activeDaysCount)
            assertEquals(1, d3Gap.activeStreak)

            // 3. Custom themes & companion interactions persistence
            val afterTheme = LocalRankTracker.recordCustomThemeCreated(tempVault)
            assertEquals(1, afterTheme.customThemesCreated)
            val afterComp = LocalRankTracker.recordCompanionInteraction(tempVault)
            assertEquals(1, afterComp.companionInteractions)

            val reloaded = LocalRankTracker.readState(tempVault)
            assertEquals(3, reloaded.activeDaysCount)
            assertEquals(1, reloaded.activeStreak)
            assertEquals(1, reloaded.customThemesCreated)
            assertEquals(1, reloaded.companionInteractions)
            assertTrue(reloaded.earlySupporter)

            // 4. Tier curve D -> C -> B -> A -> S
            assertEquals(LocalRankTracker.RankTier.D, LocalRankTracker.computeTier(0))
            assertEquals(LocalRankTracker.RankTier.C, LocalRankTracker.computeTier(30))
            assertEquals(LocalRankTracker.RankTier.B, LocalRankTracker.computeTier(80))
            assertEquals(LocalRankTracker.RankTier.A, LocalRankTracker.computeTier(160))
            assertEquals(LocalRankTracker.RankTier.S, LocalRankTracker.computeTier(300))

            // 5. Corruption recovery fallback
            stateFile.writeText("{corrupted_json", Charsets.UTF_8)
            val recovered = LocalRankTracker.readState(tempVault)
            assertEquals(0, recovered.activeDaysCount)
            assertTrue(recovered.earlySupporter)
        } finally {
            tempVault.deleteRecursively()
        }

        // 6. SmartCacheCleaner protects "profile" unconditionally
        val cleanerSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/SmartCacheCleaner.kt").readText(Charsets.UTF_8)
        assertTrue(
            "SmartCacheCleaner must protect LocalRankTracker.VAULT_PROFILE_DIR",
            cleanerSrc.contains("LocalRankTracker.VAULT_PROFILE_DIR")
        )
        assertEquals("profile", LocalRankTracker.VAULT_PROFILE_DIR)

        // 7. NiraWallpaperService stays 100% offline with 0 rank/review writes
        val svcSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        for (bad in listOf("LocalRankTracker", "PlayInAppReviewHelper", "ReviewManager", "HttpURLConnection", "com.google.firebase")) {
            assertFalse("NiraWallpaperService.kt must not contain $bad", svcSrc.contains(bad))
        }

        // 8. 1:1 EN/TH XML parity, 0 Thai in EN & Queue 7B Kotlin files, 0 DIY
        val enFile = resolveAppFile("src/main/res/values/strings.xml")
        val thFile = resolveAppFile("src/main/res/values-th/strings.xml")
        val (enMap, enDupes) = parseStringsXml(enFile)
        val (thMap, thDupes) = parseStringsXml(thFile)
        assertTrue("Duplicate EN keys: $enDupes", enDupes.isEmpty())
        assertTrue("Duplicate TH keys: $thDupes", thDupes.isEmpty())
        assertEquals("EN/TH string key set must match 1:1", enMap.keys, thMap.keys)

        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enMap) {
            val thVal = thMap[k]!!
            assertFalse("EN string '$k' must contain 0 Thai characters", thaiRegex.containsMatchIn(enVal))
            assertFalse("EN string '$k' must contain 0 DIY", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must contain 0 DIY", diyRegex.containsMatchIn(thVal))
            assertEquals("Printf placeholders must match for '$k'", extractPrintfSpecifiers(enVal), extractPrintfSpecifiers(thVal))
        }

        val queue7BProdKotlinFiles = listOf(
            "src/main/java/com/nira/livewallpaper/onboarding/FirstTimeOnboardingUiBinder.kt" to "FirstTimeOnboardingUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/settings/OemDeviceSetupHelper.kt" to "OemDeviceSetupHelper.kt",
            "src/main/java/com/nira/livewallpaper/review/PlayInAppReviewHelper.kt" to "PlayInAppReviewHelper.kt",
            "src/main/java/com/nira/livewallpaper/ranking/LocalRankTracker.kt" to "LocalRankTracker.kt",
            "src/main/java/com/nira/livewallpaper/ui/ProfileSettingsV2UiBinder.kt" to "ProfileSettingsV2UiBinder.kt"
        )
        for ((relPath, fname) in queue7BProdKotlinFiles) {
            val file = resolveAppFile(relPath)
            val src = file.readText(Charsets.UTF_8)
            assertFalse("0 Thai characters allowed in $relPath", thaiRegex.containsMatchIn(src))
            assertFalse("0 DIY allowed in $relPath", diyRegex.containsMatchIn(src))
            val lastLine = file.readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }.orEmpty().trim()
            assertEquals("EOF_VERIFIED footer required on $relPath", "// EOF_VERIFIED: $fname", lastLine)
        }
        val selfTestFile = resolveAppFile("src/test/java/com/nira/livewallpaper/Queue7BPreBetaTest.kt")
        assertFalse("0 Thai characters allowed in Queue7BPreBetaTest.kt", thaiRegex.containsMatchIn(selfTestFile.readText(Charsets.UTF_8)))
        assertEquals(
            "EOF_VERIFIED footer required on Queue7BPreBetaTest.kt",
            "// EOF_VERIFIED: Queue7BPreBetaTest.kt",
            selfTestFile.readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }.orEmpty().trim()
        )

        // 9. V3.6.4 (VC 35), review-ktx, Header 1-line polish, ProGuard rules, & 0 bundled .mp4
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        assertNotNull("versionCode must be declared", vcMatch)
        assertTrue("versionCode must be >= 35", vcMatch!!.groupValues[1].toInt() >= 35)
        assertTrue("versionName must be 3.6.4+", Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle))
        assertTrue("app/build.gradle.kts must include com.google.android.play:review-ktx", appGradle.contains("com.google.android.play:review-ktx:"))

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val dispMatch = Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC (\\d+)\\)\"").find(mainActSrc)
        assertNotNull("APP_VERSION_DISPLAY must declare V3.x.y (VC >= 35)", dispMatch)
        assertTrue("APP_VERSION_DISPLAY VC must be >= 35", dispMatch!!.groupValues[1].toInt() >= 35)
        assertTrue("Header subtitle must enforce maxLines = 1", mainActSrc.contains("maxLines = 1"))
        assertTrue("Header subtitle must enforce TextUtils.TruncateAt.END", mainActSrc.contains("TextUtils.TruncateAt.END"))

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "DEFAULT_PATCH_VERSION must declare Bundled V3.x.y",
            Regex("DEFAULT_PATCH_VERSION\\s*=\\s*\"Bundled V\\d+\\.\\d+\\.\\d+\"").containsMatchIn(prefsSrc)
        )
        assertTrue("Migration must include Bundled V3.6.3", prefsSrc.contains("\"Bundled V3.6.3\""))

        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        for (pkg in listOf("com.nira.livewallpaper.onboarding.**", "com.nira.livewallpaper.settings.**", "com.nira.livewallpaper.review.**", "com.nira.livewallpaper.ranking.**")) {
            assertTrue("ProGuard must keep $pkg", proguard.contains(pkg))
        }

        val mp4s = resolveAppDir("src/main/assets").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }
            .toList()
        assertTrue("Zero bundled .mp4 allowed", mp4s.isEmpty())
    }
}
// EOF_VERIFIED: Queue7BPreBetaTest.kt
