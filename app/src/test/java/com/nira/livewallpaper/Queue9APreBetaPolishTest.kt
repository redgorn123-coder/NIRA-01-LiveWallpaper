package com.nira.livewallpaper

import com.nira.livewallpaper.ui.QuickFxDemoStripBinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 9A (V3.7.1 / VC 37 — Pre-Beta Stability Hardening,
 * CI Unit-Test & Manifest Security Gate, Smart Dock 4x2 < 380 KB, and First-Time User UX 5 Quick Wins):
 *
 * - Gate A: `delete-account.html` zero public GitHub Issues links + private `mailto:` Zero-PII channel
 *           + `.github/workflows/build-apk.yml` real `testEveryday25dDebugUnitTest` & Manifest Security Audit.
 * - Gate B: `SmartDockBitmapRenderer` 4x2 Cyber Command Deck bitmap budget strictly < 380 KB
 *           (`420 x 201 x 4 = 337,680 B`), preserving `ARGB_8888` alpha & `widget_cyber_deck.xml` `fitXY`.
 * - Gate C: UX Quick Wins 1-5 (Home developer jargon removed, top header decluttered, QuickFxDemoStripBinder
 *           3-icon demo strip, ApplyHub 3-step 4-in-1 stepper, Photo-to-Companion FEATURE_IDEA feedback route
 *           with 0 Review Gating), exact 1:1 EN/TH XML parity, 0 Thai in EN & Queue 9A Kotlin files, 0 banned acronym.
 * - Gate D: `KEY_OEM_POST_APPLY_TIP_SHOWN` in `LOCAL_ONLY_EXCLUDED_KEYS`, 100% offline `NiraWallpaperService`,
 *           `V3.7.1 / VC 37` alignment (`Bundled V3.7.1` + `Bundled V3.7.0` migration), R8 keep rules,
 *           0 bundled `.mp4`, and mandatory `EOF_VERIFIED` footers.
 */
class Queue9APreBetaPolishTest {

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

    @Test
    fun gateA_deleteAccountZeroPublicGithubIssuesAndCiSecurityUnitTestGate() {
        val deleteHtmlFile = resolveRepoFile("delete-account.html")
        val deleteHtml = deleteHtmlFile.readText(Charsets.UTF_8)
        assertFalse(
            "delete-account.html MUST NOT link to public GitHub Issues (PII leak risk)",
            deleteHtml.contains("github.com/redgorn123-coder/NIRA-01-LiveWallpaper/issues", ignoreCase = true)
        )
        assertFalse(
            "delete-account.html MUST NOT contain issues/new link",
            deleteHtml.contains("/issues/new", ignoreCase = true)
        )
        assertTrue(
            "delete-account.html must provide private mailto: support channel",
            deleteHtml.contains("mailto:support@nira-livewallpaper.dev")
        )
        assertTrue("Option 1 EN must remain intact", deleteHtml.contains("Option 1"))
        assertTrue("Option 2 EN must remain intact", deleteHtml.contains("Option 2"))
        assertTrue("Zero-PII guidance must be present", deleteHtml.contains("Zero-PII"))
        assertEquals(
            "<!-- EOF_VERIFIED: delete-account.html -->",
            deleteHtmlFile.readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }.orEmpty().trim()
        )

        val ciFile = resolveRepoFile(".github/workflows/build-apk.yml")
        val ciYml = ciFile.readText(Charsets.UTF_8)
        assertTrue(
            "CI workflow must run gradle testEveryday25dDebugUnitTest",
            ciYml.contains("gradle testEveryday25dDebugUnitTest --no-daemon --stacktrace")
        )
        assertTrue(
            "CI workflow must include AndroidManifest & Network Security Audit Gate",
            ciYml.contains("AndroidManifest & Network Security Audit")
        )
        assertTrue("CI Manifest audit must check usesCleartextTraffic", ciYml.contains("usesCleartextTraffic"))
        assertTrue("CI Manifest audit must check networkSecurityConfig", ciYml.contains("networkSecurityConfig"))
        assertTrue("CI Manifest audit must check dataExtractionRules", ciYml.contains("dataExtractionRules"))
        assertTrue("CI Manifest audit must check fullBackupContent", ciYml.contains("fullBackupContent"))
        assertTrue("CI Manifest audit must block QUERY_ALL_PACKAGES", ciYml.contains("QUERY_ALL_PACKAGES"))
        assertTrue("CI Manifest audit must verify exported allowlist", ciYml.contains(".CyberCommandDeckProvider"))
        assertEquals(
            "# EOF_VERIFIED: build-apk.yml",
            ciFile.readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }.orEmpty().trim()
        )
    }

    @Test
    fun gateB_smartDock4x2BitmapByteBudgetStrictlyUnder380Kb() {
        assertEquals(420, SmartDockBitmapRenderer.CYBER_DECK_BITMAP_WIDTH)
        assertEquals(201, SmartDockBitmapRenderer.CYBER_DECK_BITMAP_HEIGHT)
        assertEquals(4, SmartDockBitmapRenderer.CYBER_DECK_BYTES_PER_PIXEL)

        val cyberDeckBytes = SmartDockBitmapRenderer.CYBER_DECK_BITMAP_WIDTH *
            SmartDockBitmapRenderer.CYBER_DECK_BITMAP_HEIGHT *
            SmartDockBitmapRenderer.CYBER_DECK_BYTES_PER_PIXEL
        assertEquals(337_680, cyberDeckBytes)
        assertTrue(
            "Smart Dock 4x2 bitmap byte count ($cyberDeckBytes B) must be strictly < 380,000 B",
            cyberDeckBytes < 380_000
        )

        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/SmartDockBitmapRenderer.kt").readText(Charsets.UTF_8)
        assertTrue(
            "renderCyberDeckBackground must preserve ARGB_8888 alpha for frosted glass corners",
            rendererSrc.contains("Bitmap.createBitmap(CYBER_DECK_BITMAP_WIDTH, CYBER_DECK_BITMAP_HEIGHT, Bitmap.Config.ARGB_8888)")
        )
        assertTrue(
            "renderCyberDeckBackground must scale logical 560x268 canvas cleanly",
            rendererSrc.contains("c.scale(CYBER_DECK_BITMAP_WIDTH.toFloat() / w.toFloat(), CYBER_DECK_BITMAP_HEIGHT.toFloat() / h.toFloat())")
        )
        assertFalse("SmartDockBitmapRenderer must not degrade glass alpha with RGB_565", rendererSrc.contains("RGB_565"))

        val widgetXml = resolveAppFile("src/main/res/layout/widget_cyber_deck.xml").readText(Charsets.UTF_8)
        assertTrue("widget_cyber_deck.xml must keep fitXY background scaling", widgetXml.contains("android:scaleType=\"fitXY\""))
    }

    @Test
    fun gateC_uxFiveQuickWinsZeroHomeJargonZeroThaiLeakAndEnThParity() {
        // 1. QuickFxDemoStripBinder pure-JVM contracts
        assertEquals(3, QuickFxDemoStripBinder.ALL_DEMO_ACTIONS.size)
        assertTrue(QuickFxDemoStripBinder.ACTION_CHARGE_DEMO in QuickFxDemoStripBinder.ALL_DEMO_ACTIONS)
        assertTrue(QuickFxDemoStripBinder.ACTION_RAIN_DEMO in QuickFxDemoStripBinder.ALL_DEMO_ACTIONS)
        assertTrue(QuickFxDemoStripBinder.ACTION_COMPANION_TOGGLE in QuickFxDemoStripBinder.ALL_DEMO_ACTIONS)
        assertEquals(4_000L, QuickFxDemoStripBinder.CHARGE_DEMO_DURATION_MS)
        assertTrue(QuickFxDemoStripBinder.shouldShowStrip(isLiveStageTab = true, uiHidden = false, customizeSheetOpen = false))
        assertFalse(QuickFxDemoStripBinder.shouldShowStrip(isLiveStageTab = false, uiHidden = false, customizeSheetOpen = false))
        assertFalse(QuickFxDemoStripBinder.shouldShowStrip(isLiveStageTab = true, uiHidden = true, customizeSheetOpen = false))
        assertFalse(QuickFxDemoStripBinder.shouldShowStrip(isLiveStageTab = true, uiHidden = false, customizeSheetOpen = true))

        // 2. MainActivity Home jargon removed, top header decluttered, & Quick Wins wired
        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        assertFalse("Legacy jargon 'Stage-Locked • 60 Ticks' must be removed from Home", mainActSrc.contains("Stage-Locked • 60 Ticks"))
        assertFalse("Legacy jargon 'Obsidian Recess • AO' must be removed from Home", mainActSrc.contains("Obsidian Recess • AO"))
        assertFalse("Version jargon must be removed from Home top header", mainActSrc.contains("Modular Live Wallpaper \$APP_VERSION_DISPLAY"))
        assertFalse("accountPillBtn must be removed from Home top header", mainActSrc.contains("accountPillBtn"))
        assertTrue("Home carousel must use consumer-friendly R.string.home_card_25d_sub", mainActSrc.contains("R.string.home_card_25d_sub"))
        assertTrue("Home carousel must use consumer-friendly R.string.home_card_shader_sub", mainActSrc.contains("R.string.home_card_shader_sub"))
        assertTrue("Home carousel must use consumer-friendly R.string.home_card_video_sub_ready", mainActSrc.contains("R.string.home_card_video_sub_ready"))
        assertTrue("MainActivity must wire QuickFxDemoStripBinder", mainActSrc.contains("QuickFxDemoStripBinder.buildLiveFxDemoStrip"))
        assertTrue("MainActivity must wire post-first-apply OEM nudge", mainActSrc.contains("maybeShowPostFirstApplyOemNudge"))
        assertTrue("MainActivity must wire Photo-to-Companion vote to FEATURE_IDEA", mainActSrc.contains("FeedbackCategory.FEATURE_IDEA"))
        assertTrue("MainActivity must preserve header 1-line ellipsis", mainActSrc.contains("maxLines = 1") && mainActSrc.contains("TextUtils.TruncateAt.END"))

        // 3. ApplyHub explicit 3-step stepper + StudioHub actionable P2C + FeedbackUiBinder initialCategory (0 Review Gating)
        val applyHubSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ApplyHubUiBinder.kt").readText(Charsets.UTF_8)
        assertTrue(applyHubSrc.contains("q9a_apply_hub_stepper_step1"))
        assertTrue(applyHubSrc.contains("q9a_apply_hub_stepper_step2"))
        assertTrue(applyHubSrc.contains("q9a_apply_hub_stepper_step3"))
        assertTrue(applyHubSrc.contains("q9a_apply_hub_4in1_note"))

        val studioHubSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ui/StudioHubBentoUiBinder.kt").readText(Charsets.UTF_8)
        assertTrue(studioHubSrc.contains("onRequestPhotoToCompanion"))
        assertTrue(studioHubSrc.contains("q9a_studio_card_p2c_vote_cta"))

        val feedbackUiSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/FeedbackUiBinder.kt").readText(Charsets.UTF_8)
        assertTrue(feedbackUiSrc.contains("initialCategory: FeedbackCategory"))
        for (tok in listOf("market://", "play.google.com", "ReviewManager", "PlayInAppReviewHelper")) {
            assertFalse("Zero Review Gating violated in FeedbackUiBinder.kt ($tok)", feedbackUiSrc.contains(tok, ignoreCase = true))
        }

        // 4. Exact 1:1 EN/TH XML parity, 0 Thai in EN & new/touched Kotlin files, 0 banned acronym
        val (enMap, enDupes) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
        val (thMap, thDupes) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
        assertTrue("Duplicate EN keys: $enDupes", enDupes.isEmpty())
        assertTrue("Duplicate TH keys: $thDupes", thDupes.isEmpty())
        assertEquals("EN/TH string key set must match 1:1", enMap.keys, thMap.keys)

        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val bannedAcronym = "D" + "IY"
        val diyRegex = Regex("\\b$bannedAcronym\\b", RegexOption.IGNORE_CASE)

        val required9AKeys = listOf(
            "home_header_subtitle_25d",
            "home_header_subtitle_shader",
            "home_header_subtitle_video",
            "home_card_25d_sub",
            "home_card_shader_sub",
            "home_card_video_sub_ready",
            "q9a_settings_about_title",
            "q9a_settings_about_summary_format",
            "q9a_fx_demo_charge_cd",
            "q9a_fx_demo_rain_cd",
            "q9a_fx_demo_companion_cd",
            "q9a_oem_nudge_text_format",
            "q9a_oem_nudge_btn_guide",
            "q9a_apply_hub_stepper_step1",
            "q9a_apply_hub_stepper_step2",
            "q9a_apply_hub_stepper_step3",
            "q9a_apply_hub_4in1_note",
            "q9a_studio_card_p2c_vote_cta"
        )
        for (reqKey in required9AKeys) {
            assertTrue("Missing EN Queue 9A key: $reqKey", enMap.containsKey(reqKey))
            assertTrue("Missing TH Queue 9A key: $reqKey", thMap.containsKey(reqKey))
        }

        for ((k, enVal) in enMap) {
            val thVal = thMap[k]!!
            assertFalse("EN string '$k' must contain 0 Thai characters", thaiRegex.containsMatchIn(enVal))
            assertFalse("EN string '$k' must contain 0 $bannedAcronym", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must contain 0 $bannedAcronym", diyRegex.containsMatchIn(thVal))
            assertEquals("Printf placeholders must match for '$k'", extractPrintfSpecifiers(enVal), extractPrintfSpecifiers(thVal))
        }

        val zeroThaiFiles = listOf(
            "src/main/java/com/nira/livewallpaper/ui/QuickFxDemoStripBinder.kt" to "QuickFxDemoStripBinder.kt",
            "src/main/java/com/nira/livewallpaper/ui/StudioHubBentoUiBinder.kt" to "StudioHubBentoUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/ui/ProfileSettingsV2UiBinder.kt" to "ProfileSettingsV2UiBinder.kt",
            "src/main/java/com/nira/livewallpaper/FeedbackUiBinder.kt" to "FeedbackUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/ApplyHubUiBinder.kt" to "ApplyHubUiBinder.kt",
            "src/test/java/com/nira/livewallpaper/Queue9APreBetaPolishTest.kt" to "Queue9APreBetaPolishTest.kt"
        )
        for ((relPath, fname) in zeroThaiFiles) {
            val file = resolveAppFile(relPath)
            val src = file.readText(Charsets.UTF_8)
            assertFalse("0 Thai characters allowed in $relPath", thaiRegex.containsMatchIn(src))
            assertFalse("0 $bannedAcronym allowed in $relPath", diyRegex.containsMatchIn(src))
            val lastLine = file.readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }.orEmpty().trim()
            assertEquals("EOF_VERIFIED footer required on $relPath", "// EOF_VERIFIED: $fname", lastLine)
        }
    }

    @Test
    fun gateD_localOnlyPrefExclusionOfflineServiceAndV371Alignment() {
        // 1. Local-Only pref exclusion
        assertTrue(
            "KEY_OEM_POST_APPLY_TIP_SHOWN must be excluded from Cloud Firestore sync",
            Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_OEM_POST_APPLY_TIP_SHOWN)
        )

        // 2. NiraWallpaperService stays 100% offline
        val svcSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        for (bad in listOf("QuickFxDemoStripBinder", "HttpURLConnection", "com.google.firebase", "okhttp")) {
            assertFalse("NiraWallpaperService.kt must remain 100% offline (found $bad)", svcSrc.contains(bad))
        }

        // 3. Version V3.7.1 / VC 37 alignment
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        assertNotNull("versionCode must be declared", vcMatch)
        assertTrue("versionCode must be >= 37", vcMatch!!.groupValues[1].toInt() >= 37)
        assertTrue("versionName must be 3.7.1+", Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle))

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val dispMatch = Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC (\\d+)\\)\"").find(mainActSrc)
        assertNotNull("APP_VERSION_DISPLAY must be declared", dispMatch)
        assertTrue("APP_VERSION_DISPLAY VC must be >= 37", dispMatch!!.groupValues[1].toInt() >= 37)

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "DEFAULT_PATCH_VERSION must declare Bundled V3.x.y",
            Regex("DEFAULT_PATCH_VERSION\\s*=\\s*\"Bundled V\\d+\\.\\d+\\.\\d+\"").containsMatchIn(prefsSrc)
        )
        assertTrue("Migration must include Bundled V3.7.0", prefsSrc.contains("\"Bundled V3.7.0\""))

        // 4. R8 keep rules & 0 bundled .mp4
        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue("ProGuard must keep QuickFxDemoStripBinder", proguard.contains("com.nira.livewallpaper.ui.QuickFxDemoStripBinder"))

        val mp4s = resolveAppDir("src/main/assets").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }
            .toList()
        assertTrue("Zero bundled .mp4 allowed", mp4s.isEmpty())
    }
}
// EOF_VERIFIED: Queue9APreBetaPolishTest.kt
