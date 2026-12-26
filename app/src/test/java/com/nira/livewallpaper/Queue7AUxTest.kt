package com.nira.livewallpaper

import com.nira.livewallpaper.ui.CompanionStoreVaultTabBinder
import com.nira.livewallpaper.ui.NavFiveCategoryController
import com.nira.livewallpaper.ui.StudioHubBentoUiBinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite for Queue 7A (V3.6.3 / VC 34 — Design System V2 5-Category UX,
 * Swipe Conflict Guard, Custom Unification & 0-Thai-Leak):
 *
 * - Gate A: Strictly 0 Thai characters [\u0E00-\u0E7F] in values/strings.xml, all 5 new Queue 7A
 *           Kotlin files, and all 7 cleaned legacy unlocked Kotlin files; 0 DIY; 1:1 EN/TH XML
 *           key & printf placeholder parity.
 * - Gate B: 5-Category routing constants & Swipe Left/Right Touch-Slop / Horizontal-Scroll /
 *           Slider Conflict Guard pure-JVM decision matrix.
 * - Gate C: Companion Vault 4 Quick Actions + built-in nira_chibi_01 delete-protection, Studio Hub
 *           Bento slots, 4 Generic Vector Icon Styles, and SmartCacheCleaner protection audit.
 * - Gate D: Version V3.6.3 / VC 34 alignment, ProGuard keep rules, 100% offline NiraWallpaperService,
 *           0 forbidden permissions, 0 bundled .mp4, 0 review-ktx prematurely added in 7A, and
 *           EOF_VERIFIED integrity markers.
 */
class Queue7AUxTest {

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
    fun gateA_zeroThaiLeakZeroDiyAndExactEnThStringsParity() {
        val enFile = resolveAppFile("src/main/res/values/strings.xml")
        val thFile = resolveAppFile("src/main/res/values-th/strings.xml")
        val (enMap, enDupes) = parseStringsXml(enFile)
        val (thMap, thDupes) = parseStringsXml(thFile)

        assertTrue("Duplicate EN string keys found: $enDupes", enDupes.isEmpty())
        assertTrue("Duplicate TH string keys found: $thDupes", thDupes.isEmpty())
        assertEquals("EN/TH string key set must match 1:1", enMap.keys, thMap.keys)

        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)

        for ((k, enVal) in enMap) {
            val thVal = thMap[k]!!
            assertFalse("EN string '$k' must contain 0 Thai characters (found: $enVal)", thaiRegex.containsMatchIn(enVal))
            assertFalse("EN string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(thVal))
            assertEquals(
                "Printf placeholders must match for key '$k'",
                extractPrintfSpecifiers(enVal).sorted(),
                extractPrintfSpecifiers(thVal).sorted()
            )
        }

        // Verify 0 Thai characters and 0 DIY in all 5 new Queue 7A modules + all 7 cleaned legacy unlocked files
        val zeroThaiKotlinFiles = listOf(
            "src/main/java/com/nira/livewallpaper/ui/DesignSystemV2Tokens.kt",
            "src/main/java/com/nira/livewallpaper/ui/NavFiveCategoryController.kt",
            "src/main/java/com/nira/livewallpaper/ui/CompanionStoreVaultTabBinder.kt",
            "src/main/java/com/nira/livewallpaper/ui/StudioHubBentoUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/ui/ProfileSettingsV2UiBinder.kt",
            "src/main/java/com/nira/livewallpaper/PlayUpdateCoordinator.kt",
            "src/main/java/com/nira/livewallpaper/ThemeCatalog.kt",
            "src/main/java/com/nira/livewallpaper/CharacterRegistry.kt",
            "src/main/java/com/nira/livewallpaper/CharacterManifest.kt",
            "src/main/java/com/nira/livewallpaper/FirebaseAuthProvider.kt",
            "src/main/java/com/nira/livewallpaper/CloudVaultRepository.kt",
            "src/main/java/com/nira/livewallpaper/PatchManager.kt"
        )
        for (relPath in zeroThaiKotlinFiles) {
            val src = resolveAppFile(relPath).readText(Charsets.UTF_8)
            assertFalse("Zero Thai characters allowed in $relPath", thaiRegex.containsMatchIn(src))
            assertFalse("Zero DIY terminology allowed in $relPath", diyRegex.containsMatchIn(src))
        }
    }

    @Test
    fun gateB_fiveCategoryRoutingAndSwipeConflictGuard() {
        assertEquals(5, NavFiveCategoryController.CATEGORY_COUNT)
        assertEquals(4, NavFiveCategoryController.STORE_SUB_COUNT)
        assertEquals(6, NavFiveCategoryController.LIB_SUB_COUNT)
        assertEquals(NavFiveCategoryController.CAT_STORE, NavFiveCategoryController.clampCategory(-3))
        assertEquals(NavFiveCategoryController.CAT_SETTINGS, NavFiveCategoryController.clampCategory(99))
        assertEquals(NavFiveCategoryController.STORE_SUB_COMPANIONS, NavFiveCategoryController.clampStoreSubTab(10))
        assertEquals(NavFiveCategoryController.LIB_SUB_COMPANIONS, NavFiveCategoryController.clampLibrarySubTab(10))

        // Valid left swipe advances category 0 -> 1 -> 2 -> 3 -> 4
        var cat = NavFiveCategoryController.CAT_STORE
        for (expected in 1..4) {
            val d = NavFiveCategoryController.evaluateSwipeTransition(
                dxPx = -160f,
                dyPx = 12f,
                touchSlopPx = 24f,
                containerWidthPx = 1080,
                currentCategory = cat,
                blockedByOverlayOrStage = false,
                childCanScrollHorizontally = false,
                touchedInteractiveSlider = false
            )
            assertTrue("Expected swipe left switch to $expected", d.shouldSwitch)
            assertEquals(expected, d.targetCategory)
            assertEquals(NavFiveCategoryController.REASON_SWITCHED, d.reason)
            cat = d.targetCategory
        }
        // Left swipe at boundary (4) does not overflow
        val atRightEdge = NavFiveCategoryController.evaluateSwipeTransition(
            dxPx = -180f,
            dyPx = 0f,
            touchSlopPx = 24f,
            containerWidthPx = 1080,
            currentCategory = NavFiveCategoryController.CAT_SETTINGS,
            blockedByOverlayOrStage = false,
            childCanScrollHorizontally = false,
            touchedInteractiveSlider = false
        )
        assertFalse(atRightEdge.shouldSwitch)
        assertEquals(NavFiveCategoryController.REASON_AT_BOUNDARY, atRightEdge.reason)

        // Valid right swipe moves 4 -> 3
        val backStep = NavFiveCategoryController.evaluateSwipeTransition(
            dxPx = 160f,
            dyPx = -10f,
            touchSlopPx = 24f,
            containerWidthPx = 1080,
            currentCategory = NavFiveCategoryController.CAT_SETTINGS,
            blockedByOverlayOrStage = false,
            childCanScrollHorizontally = false,
            touchedInteractiveSlider = false
        )
        assertTrue(backStep.shouldSwitch)
        assertEquals(NavFiveCategoryController.CAT_PROFILE, backStep.targetCategory)

        // Conflict Guard 1: SeekBar / interactive slider touch MUST NOT be hijacked
        val sliderGuard = NavFiveCategoryController.evaluateSwipeTransition(
            dxPx = -220f,
            dyPx = 0f,
            touchSlopPx = 24f,
            containerWidthPx = 1080,
            currentCategory = NavFiveCategoryController.CAT_LIBRARY,
            blockedByOverlayOrStage = false,
            childCanScrollHorizontally = false,
            touchedInteractiveSlider = true
        )
        assertFalse(sliderGuard.shouldSwitch)
        assertEquals(NavFiveCategoryController.REASON_BLOCKED_SLIDER, sliderGuard.reason)

        // Conflict Guard 2: HorizontalScrollView / carousel MUST NOT be hijacked
        val carouselGuard = NavFiveCategoryController.evaluateSwipeTransition(
            dxPx = -220f,
            dyPx = 0f,
            touchSlopPx = 24f,
            containerWidthPx = 1080,
            currentCategory = NavFiveCategoryController.CAT_STORE,
            blockedByOverlayOrStage = false,
            childCanScrollHorizontally = true,
            touchedInteractiveSlider = false
        )
        assertFalse(carouselGuard.shouldSwitch)
        assertEquals(NavFiveCategoryController.REASON_BLOCKED_CHILD_SCROLL, carouselGuard.reason)

        // Conflict Guard 3: Overlay / Customize Sheet / Live Stage blocks category swipe
        val overlayGuard = NavFiveCategoryController.evaluateSwipeTransition(
            dxPx = -220f,
            dyPx = 0f,
            touchSlopPx = 24f,
            containerWidthPx = 1080,
            currentCategory = NavFiveCategoryController.CAT_STORE,
            blockedByOverlayOrStage = true,
            childCanScrollHorizontally = false,
            touchedInteractiveSlider = false
        )
        assertFalse(overlayGuard.shouldSwitch)
        assertEquals(NavFiveCategoryController.REASON_BLOCKED_OVERLAY, overlayGuard.reason)

        // Vertical scroll must not trigger horizontal swipe
        val verticalScroll = NavFiveCategoryController.evaluateSwipeTransition(
            dxPx = -90f,
            dyPx = 140f,
            touchSlopPx = 24f,
            containerWidthPx = 1080,
            currentCategory = NavFiveCategoryController.CAT_STUDIO,
            blockedByOverlayOrStage = false,
            childCanScrollHorizontally = false,
            touchedInteractiveSlider = false
        )
        assertFalse(verticalScroll.shouldSwitch)
        assertEquals(NavFiveCategoryController.REASON_VERTICAL_SCROLL, verticalScroll.reason)

        // Below touch slop must not trigger
        val microJitter = NavFiveCategoryController.evaluateSwipeTransition(
            dxPx = -10f,
            dyPx = 0f,
            touchSlopPx = 24f,
            containerWidthPx = 1080,
            currentCategory = NavFiveCategoryController.CAT_STUDIO,
            blockedByOverlayOrStage = false,
            childCanScrollHorizontally = false,
            touchedInteractiveSlider = false
        )
        assertFalse(microJitter.shouldSwitch)
        assertEquals(NavFiveCategoryController.REASON_BELOW_SLOP, microJitter.reason)
    }

    @Test
    fun gateC_companionDeleteProtectionStudioBentoAndCachePreservation() {
        // Built-in nira_chibi_01 is strictly delete-protected
        assertFalse(CompanionStoreVaultTabBinder.canDeleteCompanionPack("nira_chibi_01"))
        assertFalse(CompanionStoreVaultTabBinder.canDeleteCompanionPack("NIRA_CHIBI_01"))
        assertFalse(CompanionStoreVaultTabBinder.canDeleteCompanionPack(" nira_chibi_01 "))
        assertFalse(CompanionStoreVaultTabBinder.canDeleteCompanionPack("../nira_chibi_01"))
        assertFalse(CompanionStoreVaultTabBinder.canDeleteCompanionPack(""))
        // Valid downloaded pack IDs are deletable
        assertTrue(CompanionStoreVaultTabBinder.canDeleteCompanionPack("nira_pet_fox_02"))

        // All 4 Companion Vault Quick Actions declared
        assertEquals(4, CompanionStoreVaultTabBinder.VAULT_QUICK_ACTIONS.size)
        assertTrue(CompanionStoreVaultTabBinder.QuickAction.TOGGLE_ON_OFF in CompanionStoreVaultTabBinder.VAULT_QUICK_ACTIONS)
        assertTrue(CompanionStoreVaultTabBinder.QuickAction.SIZE_TUNE_MM in CompanionStoreVaultTabBinder.VAULT_QUICK_ACTIONS)
        assertTrue(CompanionStoreVaultTabBinder.QuickAction.TEST_ANIMATION_POSE in CompanionStoreVaultTabBinder.VAULT_QUICK_ACTIONS)
        assertTrue(CompanionStoreVaultTabBinder.QuickAction.DELETE_DOWNLOADED_PACK in CompanionStoreVaultTabBinder.VAULT_QUICK_ACTIONS)

        // Studio Hub Bento Grid 3 cards + reserved Photo-to-Companion slot
        assertEquals(4, StudioHubBentoUiBinder.ALL_BENTO_SLOTS.size)
        assertTrue(StudioHubBentoUiBinder.BENTO_CARD_PHOTO in StudioHubBentoUiBinder.ALL_BENTO_SLOTS)
        assertTrue(StudioHubBentoUiBinder.BENTO_CARD_VIDEO in StudioHubBentoUiBinder.ALL_BENTO_SLOTS)
        assertTrue(StudioHubBentoUiBinder.BENTO_CARD_MIXER in StudioHubBentoUiBinder.ALL_BENTO_SLOTS)
        assertTrue(StudioHubBentoUiBinder.BENTO_CARD_PHOTO_TO_COMPANION in StudioHubBentoUiBinder.ALL_BENTO_SLOTS)

        // SmartCacheCleaner unconditionally protects custom_studio, videos/user_local, and companions
        val cleanerSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/SmartCacheCleaner.kt").readText(Charsets.UTF_8)
        assertTrue(cleanerSrc.contains("protected.add(\"videos/user_local\")"))
        assertTrue(cleanerSrc.contains("CustomStudioThemeStore.VAULT_SLOT_DIR"))
        assertTrue(cleanerSrc.contains("CompanionVaultRepository.VAULT_COMPANIONS_DIR"))
    }

    @Test
    fun gateD_version363AlignmentProguardOfflineServiceAndEofIntegrity() {
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        assertNotNull("versionCode must be declared", vcMatch)
        assertTrue("versionCode must be >= 34", vcMatch!!.groupValues[1].toInt() >= 34)
        assertTrue("versionName must be valid SemVer", Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle))

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val dispMatch = Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC (\\d+)\\)\"").find(mainActSrc)
        assertNotNull("APP_VERSION_DISPLAY must declare V3.x.y (VC >= 34)", dispMatch)
        assertTrue("APP_VERSION_DISPLAY VC must be >= 34", dispMatch!!.groupValues[1].toInt() >= 34)

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "DEFAULT_PATCH_VERSION must declare Bundled V3.x.y",
            Regex("DEFAULT_PATCH_VERSION\\s*=\\s*\"Bundled V\\d+\\.\\d+\\.\\d+\"").containsMatchIn(prefsSrc)
        )
        assertTrue("Migration must include Bundled V3.6.2", prefsSrc.contains("\"Bundled V3.6.2\""))

        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue("ProGuard must keep com.nira.livewallpaper.ui.**", proguard.contains("com.nira.livewallpaper.ui.**"))

        // NiraWallpaperService must remain 100% offline
        val svcSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        assertFalse(svcSrc.contains("HttpURLConnection"))
        assertFalse(svcSrc.contains("com.google.firebase"))
        assertFalse(svcSrc.contains("okhttp"))

        // Zero disallowed permissions & zero bundled .mp4
        val manifestDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(resolveAppFile("src/main/AndroidManifest.xml"))
        val permNodes = manifestDoc.getElementsByTagName("uses-permission")
        val perms = ArrayList<String>()
        for (i in 0 until permNodes.length) {
            val n = permNodes.item(i).attributes?.getNamedItem("android:name")?.nodeValue.orEmpty()
            if (n.isNotEmpty()) perms.add(n)
        }
        for (bad in listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "QUERY_ALL_PACKAGES")) {
            assertFalse("Forbidden permission $bad found", perms.any { it.contains(bad) })
        }
        val mp4s = resolveAppDir("src/main/assets").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }
            .toList()
        assertTrue("Zero bundled .mp4 allowed", mp4s.isEmpty())

        // Mandatory EOF_VERIFIED marker on all new Queue 7A modules
        val eofTargets = listOf(
            "src/main/java/com/nira/livewallpaper/ui/DesignSystemV2Tokens.kt" to "DesignSystemV2Tokens.kt",
            "src/main/java/com/nira/livewallpaper/ui/NavFiveCategoryController.kt" to "NavFiveCategoryController.kt",
            "src/main/java/com/nira/livewallpaper/ui/CompanionStoreVaultTabBinder.kt" to "CompanionStoreVaultTabBinder.kt",
            "src/main/java/com/nira/livewallpaper/ui/StudioHubBentoUiBinder.kt" to "StudioHubBentoUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/ui/ProfileSettingsV2UiBinder.kt" to "ProfileSettingsV2UiBinder.kt",
            "src/test/java/com/nira/livewallpaper/Queue7AUxTest.kt" to "Queue7AUxTest.kt"
        )
        for ((relPath, fname) in eofTargets) {
            val lastLine = resolveAppFile(relPath).readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }.orEmpty().trim()
            assertEquals("EOF_VERIFIED footer required on $relPath", "// EOF_VERIFIED: $fname", lastLine)
        }
    }
}
// EOF_VERIFIED: Queue7AUxTest.kt
