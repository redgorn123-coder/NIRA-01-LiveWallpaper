package com.nira.livewallpaper

import com.nira.livewallpaper.companion.rig.CompanionPhysicsController
import com.nira.livewallpaper.companion.rig.CompanionRigAnimator
import com.nira.livewallpaper.companion.rig.CompanionRigParts
import com.nira.livewallpaper.companion.rig.CompanionRigRenderer
import com.nira.livewallpaper.companion.rig.CompanionState
import com.nira.livewallpaper.companion.rig.CompanionVaultRepository
import com.nira.livewallpaper.companion.rig.RigAtlasLoader
import com.nira.livewallpaper.companion.rig.SpringBone
import com.nira.livewallpaper.companion.rig.Track1ExpressionIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

/**
 * Pure-JVM Verification Suite for Queue 5B (V3.6.1 / VC 32 — Mini Companion 30 mm Cutout Rig & MVP Vault):
 * - Gate A: `SpringBone` & `RigPose` stability across 10,000 continuous frames + extreme `dt` spikes
 *           (`0.0f`, `0.5f`, `-0.1f`, `NaN`, `Infinity`) -> `0` NaN/Infinity, strictly bounded `±maxAngleDeg`,
 *           `180 ms` pose crossfade, landing squash (`1.13f/0.87f`), and asymmetric Z-order facing swap (no X-flip).
 * - Gate B: `CompanionPhysicsController` 7 Walk-First MVP states reachable, `posX` strictly within
 *           `marginX..viewportW-marginX`, throw ceiling below Depth Clock, 30 mm bounding-box hit-test
 *           early return, and `recommendedFps` (`60 / 24 / 12 / 0`).
 * - Gate C: `CompanionVaultRepository` & `RigAtlasLoader` canonical path confinement under `nira_vault/companions/`,
 *           `.webp`/`.png`/`.json` allowlist rejecting `.dex`/`.so`/`.apk`/`..`, built-in `nira_chibi_01`
 *           delete-protected, `SmartCacheCleaner` protects `companions/`, and all 5 new prefs in
 *           `LOCAL_ONLY_EXCLUDED_KEYS`.
 * - Gate D: Static GLSL sampler budget (`GL_TEXTURE0`, `0` `GL_TEXTURE8`, Line-1 `#extension`),
 *           `100%` offline `NiraWallpaperService`, `0` hardcoded Thai in new Kotlin UI files,
 *           `0` `DIY`, 1:1 EN/TH XML parity, R8 keep rules, `versionCode = 32` / `3.6.1`,
 *           and `0` disallowed permissions or bundled `.mp4`.
 */
class MiniCompanion5BTest {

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
    fun gateA_springBoneRigPose10000FramesExtremeDtAndAsymmetricZOrderSwap() {
        // 1. Standalone SpringBone stress across 10,000 frames + extreme dt & impulse spikes
        val hairBack = SpringBone(
            CompanionRigAnimator.HAIR_BACK_STIFFNESS,
            CompanionRigAnimator.HAIR_BACK_DAMPING,
            CompanionRigAnimator.HAIR_BACK_MAX_DEG
        )
        val hairSide = SpringBone(
            CompanionRigAnimator.HAIR_SIDE_STIFFNESS,
            CompanionRigAnimator.HAIR_SIDE_DAMPING,
            CompanionRigAnimator.HAIR_SIDE_MAX_DEG
        )
        val spikeDts = floatArrayOf(0.0f, 0.5f, -0.1f, Float.NaN, Float.POSITIVE_INFINITY, 0.016f, 0.033f, 0.001f)
        for (spike in spikeDts) {
            val a1 = hairBack.update(spike, 18f, 99999f)
            val a2 = hairSide.update(spike, -24f, Float.NaN)
            assertTrue("Hair_Back angle must be finite on dt=$spike", a1.isFinite())
            assertTrue("Hair_Side angle must be finite on dt=$spike", a2.isFinite())
            assertTrue("Hair_Back angle out of bounds: $a1", abs(a1) <= CompanionRigAnimator.HAIR_BACK_MAX_DEG + 0.0001f)
            assertTrue("Hair_Side angle out of bounds: $a2", abs(a2) <= CompanionRigAnimator.HAIR_SIDE_MAX_DEG + 0.0001f)
        }

        // 2. Full CompanionRigAnimator 10,000 continuous frames across all 7 states + landing squash
        val animator = CompanionRigAnimator()
        animator.reset()
        animator.triggerLandingSquash()
        val states = CompanionState.values()
        for (frame in 0 until 10_000) {
            val st = states[(frame / 250) % states.size]
            val dt = when (frame % 997) {
                0 -> 0.0f
                1 -> 0.5f
                2 -> -0.1f
                else -> 0.016f
            }
            val facing = if ((frame / 500) % 2 == 0) 1f else -1f
            val vx = if (st == CompanionState.WALK) facing * 140f else 0f
            val vy = if (st == CompanionState.FALL) 520f else 0f
            val dragSwing = if (st == CompanionState.DRAG) 22f * facing else 0f
            val tapProg = if (st == CompanionState.TAP_REACT) (frame % 45) / 45f else 0f

            val pose = animator.update(
                dtSec = dt,
                state = st,
                facingSign = facing,
                velXPxPerSec = vx,
                velYPxPerSec = vy,
                strideLengthPx = 110f,
                dragSwingDeg = dragSwing,
                tapReactProgress = tapProg
            )
            assertTrue("Frame $frame produced non-finite pose", pose.hasAllFiniteValues())
            assertTrue("Hair_Back exceeded ±24°", abs(pose.hairBackDeg) <= CompanionRigAnimator.HAIR_BACK_MAX_DEG + 0.0001f)
            assertTrue("Hair_Side_L exceeded ±28°", abs(pose.hairSideLDeg) <= CompanionRigAnimator.HAIR_SIDE_MAX_DEG + 0.0001f)
            assertTrue("Hair_Side_R exceeded ±28°", abs(pose.hairSideRDeg) <= CompanionRigAnimator.HAIR_SIDE_MAX_DEG + 0.0001f)
            assertTrue("scaleX must remain strictly positive (zero horizontal X-flip)", pose.scaleX > 0f)
            assertTrue("scaleY must remain strictly positive", pose.scaleY > 0f)
        }

        // 3. Verify asymmetric Z-Order draw-order swap between facing +1f (right) and -1f (left)
        val rightOrder = animator.getDrawOrderForFacing(1f)
        val leftOrder = animator.getDrawOrderForFacing(-1f)
        assertEquals(CompanionRigParts.PART_COUNT, rightOrder.size)
        assertEquals(CompanionRigParts.PART_COUNT, leftOrder.size)
        assertEquals(rightOrder.toSet(), leftOrder.toSet())
        // Facing right: Left Cyborg Arm draws IN FRONT OF Torso, Right Arm draws BEHIND Torso
        assertTrue(rightOrder.indexOf(CompanionRigParts.PART_ARM_L_UPPER) > rightOrder.indexOf(CompanionRigParts.PART_TORSO))
        assertTrue(rightOrder.indexOf(CompanionRigParts.PART_ARM_R_UPPER) < rightOrder.indexOf(CompanionRigParts.PART_TORSO))
        // Facing left: Right Arm swaps IN FRONT OF Torso, Left Cyborg Arm swaps BEHIND Torso (zero X-flip!)
        assertTrue(leftOrder.indexOf(CompanionRigParts.PART_ARM_R_UPPER) > leftOrder.indexOf(CompanionRigParts.PART_TORSO))
        assertTrue(leftOrder.indexOf(CompanionRigParts.PART_ARM_L_UPPER) < leftOrder.indexOf(CompanionRigParts.PART_TORSO))
        assertNotEquals(
            rightOrder.indexOf(CompanionRigParts.PART_LEG_R_UPPER),
            leftOrder.indexOf(CompanionRigParts.PART_LEG_R_UPPER)
        )
    }

    @Test
    fun gateB_physicsFsmAll7StatesBoundsHitTestEarlyReturnAndFps() {
        val physics = CompanionPhysicsController()
        val heightPx = CompanionPhysicsController.computePhysicalHeightPxFromDpi(30.0f, 440f)
        assertTrue("30 mm at 440 dpi must be ~519 px", heightPx > 400f && heightPx < 600f)

        physics.configureViewport(
            widthPx = 1080,
            heightPx = 2400,
            density = 3.0f,
            physicalHeightPx = 190f
        )
        physics.setInteractive(true)

        val minX = physics.horizontalMarginPx
        val maxX = physics.viewportWidth - physics.horizontalMarginPx
        assertTrue("Horizontal margin must be >= 48px (16dp @ 3x)", minX >= 48f)
        assertTrue("Ceiling must remain safely below Depth Clock", physics.ceilingY >= 2400f * 0.34f)
        assertTrue("Safe Floor must remain above Nav Bar / Smart Dock", physics.floorY < 2400f - 240f)

        // Verify all 7 states reachable & recommendedFps exact contract
        assertEquals(CompanionState.IDLE, physics.state)
        assertEquals(24, physics.recommendedFps(isVisible = true))
        assertEquals(0, physics.recommendedFps(isVisible = false))

        // Hit-test early return: outside 30 mm box MUST return false; inside returns true
        assertFalse("Top-left blank space must return false", physics.hitTest(20f, 40f))
        assertFalse("Far-left of companion must return false", physics.hitTest(physics.posX - 300f, physics.posY - 50f))
        assertTrue("Center of 30 mm companion box must return true", physics.hitTest(physics.posX, physics.posY - physics.companionHeightPx * 0.5f))

        // TAP_REACT (60 FPS)
        physics.onTapInsideBounds()
        assertEquals(CompanionState.TAP_REACT, physics.state)
        assertEquals(60, physics.recommendedFps(isVisible = true))
        for (i in 0 until 60) {
            physics.step(0.016f)
            assertTrue(physics.posX in minX..maxX)
        }
        assertEquals(CompanionState.IDLE, physics.state)

        // WALK (60 FPS) + strict margin clamping
        physics.forceStateForTest(CompanionState.WALK, targetX = 9999f)
        assertEquals(CompanionState.WALK, physics.state)
        assertEquals(60, physics.recommendedFps(isVisible = true))
        for (i in 0 until 400) {
            physics.step(0.016f)
            assertTrue("posX ${physics.posX} escaped [$minX, $maxX]", physics.posX in minX..maxX)
        }

        // DRAG (60 FPS, ±25° swing clamp) -> FALL (60 FPS, gravity + ceiling clamp + landing squash)
        physics.onDragStart(physics.posX, physics.posY - 80f)
        assertEquals(CompanionState.DRAG, physics.state)
        assertEquals(60, physics.recommendedFps(isVisible = true))
        physics.onDragMove(-500f, 10f) // Attempt to drag off left edge and above Depth Clock ceiling
        physics.step(0.016f)
        assertTrue("DRAG posX must stay inside horizontal margins", physics.posX in minX..maxX)
        assertTrue("DRAG posY must stay below ceilingY", physics.posY >= physics.ceilingY - 0.1f)
        assertTrue("DRAG swing must be bounded ±25°", abs(physics.dragSwingDeg) <= CompanionPhysicsController.MAX_DRAG_SWING_DEG + 0.001f)

        physics.onDragRelease(releaseVelXPxPerSec = 400f, releaseVelYPxPerSec = -600f)
        assertEquals(CompanionState.FALL, physics.state)
        assertEquals(60, physics.recommendedFps(isVisible = true))
        var sawLandingSquash = false
        for (i in 0 until 200) {
            physics.step(0.016f)
            assertTrue("FALL posX escaped margins", physics.posX in minX..maxX)
            assertTrue("FALL posY escaped ceiling", physics.posY >= physics.ceilingY - 0.1f)
            if (physics.consumeLandingSquashFlag()) {
                sawLandingSquash = true
                break
            }
        }
        assertTrue("FALL landing MUST trigger landing squash", sawLandingSquash)
        assertEquals(CompanionState.IDLE, physics.state)

        // SIT (24 FPS) & SLEEP (12 FPS)
        physics.forceStateForTest(CompanionState.SIT)
        assertEquals(CompanionState.SIT, physics.state)
        assertEquals(24, physics.recommendedFps(isVisible = true))

        physics.forceStateForTest(CompanionState.SLEEP)
        assertEquals(CompanionState.SLEEP, physics.state)
        assertEquals(12, physics.recommendedFps(isVisible = true))
        assertEquals(0, physics.recommendedFps(isVisible = false))

        // Disabled interactivity immediately returns false on hitTest
        physics.setInteractive(false)
        assertFalse(physics.hitTest(physics.posX, physics.posY - 40f))
    }

    @Test
    fun gateC_vaultPathConfinementAllowlistBuiltInProtectionAndLocalOnlyPrefs() {
        // 1. Strict ID & extension allowlist checks
        assertTrue(RigAtlasLoader.isValidCompanionId("nira_chibi_01"))
        assertTrue(RigAtlasLoader.isValidCompanionId("cyber_cat_02"))
        assertFalse(RigAtlasLoader.isValidCompanionId("../escape"))
        assertFalse(RigAtlasLoader.isValidCompanionId("a/b"))
        assertFalse(RigAtlasLoader.isValidCompanionId("a\\b"))
        assertFalse(RigAtlasLoader.isValidCompanionId("bad\u0000id"))
        assertFalse(RigAtlasLoader.isValidCompanionId(""))

        assertTrue(RigAtlasLoader.isAllowedAssetFileName("parts_atlas.webp"))
        assertTrue(RigAtlasLoader.isAllowedAssetFileName("preview.png"))
        assertTrue(RigAtlasLoader.isAllowedAssetFileName("rig_companion.json"))
        assertFalse(RigAtlasLoader.isAllowedAssetFileName("payload.dex"))
        assertFalse(RigAtlasLoader.isAllowedAssetFileName("libevil.so"))
        assertFalse(RigAtlasLoader.isAllowedAssetFileName("dropper.apk"))
        assertFalse(RigAtlasLoader.isAllowedAssetFileName("../rig_companion.json"))

        // 2. Canonical path confinement & built-in delete protection on real temp vault
        val tempVault = Files.createTempDirectory("nira_companion5b_vault_test").toFile()
        try {
            val builtInDir = File(tempVault, "companions/nira_chibi_01").apply { mkdirs() }
            File(builtInDir, "rig_companion.json").writeText("""{"id":"nira_chibi_01","displayName":"NIRA 01 Chibi"}""")

            val customDir = File(tempVault, "companions/pixel_fox_02").apply { mkdirs() }
            File(customDir, "rig_companion.json").writeText("""{"id":"pixel_fox_02","displayName":"Pixel Fox 02"}""")
            File(customDir, "payload.dex").writeText("evil")
            File(customDir, "libhack.so").writeText("evil")
            File(customDir, "evil.apk").writeText("evil")

            val oversizedDir = File(tempVault, "companions/huge_pack").apply { mkdirs() }
            File(oversizedDir, "rig_companion.json").writeText(" ".repeat(300_000))

            File(tempVault, "rig_companion.json").writeText("""{"id":"escaped"}""")

            assertNull(RigAtlasLoader.resolveConfinedCompanionFile(tempVault, "..", "rig_companion.json"))
            assertNull(RigAtlasLoader.resolveConfinedCompanionFile(tempVault, "pixel_fox_02", "../rig_companion.json"))
            assertNull(RigAtlasLoader.resolveConfinedCompanionFile(tempVault, "pixel_fox_02", "payload.dex"))
            assertNull(RigAtlasLoader.resolveConfinedCompanionFile(tempVault, "pixel_fox_02", "libhack.so"))
            assertNull(RigAtlasLoader.resolveConfinedCompanionFile(tempVault, "pixel_fox_02", "evil.apk"))
            assertNull(
                RigAtlasLoader.resolveConfinedCompanionFile(
                    tempVault,
                    "huge_pack",
                    "rig_companion.json",
                    RigAtlasLoader.MAX_MANIFEST_BYTES
                )
            )
            assertNotNull(RigAtlasLoader.resolveConfinedCompanionFile(tempVault, "pixel_fox_02", "rig_companion.json"))

            val listed = CompanionVaultRepository.listCompanionsFromVault(tempVault)
            assertEquals(2, listed.size)
            assertEquals("nira_chibi_01", listed[0].companionId)
            assertTrue(listed[0].isBuiltIn)
            assertEquals("pixel_fox_02", listed[1].companionId)
            assertFalse(listed[1].isBuiltIn)

            // Built-in nira_chibi_01 is strictly locked against deletion
            assertFalse(CompanionVaultRepository.deleteCompanionPackFromVault(tempVault, "nira_chibi_01"))
            assertTrue(builtInDir.exists())
            // Traversal deletion rejected
            assertFalse(CompanionVaultRepository.deleteCompanionPackFromVault(tempVault, "../companions"))
            // External pack can be deleted safely
            assertTrue(CompanionVaultRepository.deleteCompanionPackFromVault(tempVault, "pixel_fox_02"))
            assertFalse(customDir.exists())
        } finally {
            tempVault.deleteRecursively()
        }

        // 3. SmartCacheCleaner protects nira_vault/companions/
        val cleanerSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/SmartCacheCleaner.kt").readText(Charsets.UTF_8)
        assertTrue(
            "SmartCacheCleaner must protect CompanionVaultRepository.VAULT_COMPANIONS_DIR",
            cleanerSrc.contains("VAULT_COMPANIONS_DIR")
        )

        // 4. All 5 new companion preference keys excluded in FirestoreVaultSchema.LOCAL_ONLY_EXCLUDED_KEYS
        val requiredLocalOnlyKeys = listOf(
            WallpaperPrefs.KEY_COMPANION_ENABLED,
            WallpaperPrefs.KEY_COMPANION_ACTIVE_ID,
            WallpaperPrefs.KEY_COMPANION_SIZE_MM,
            WallpaperPrefs.KEY_COMPANION_HIDE_LOCKSCREEN,
            WallpaperPrefs.KEY_COMPANION_RESET_STAMP
        )
        for (k in requiredLocalOnlyKeys) {
            assertTrue("Missing Local-Only exclusion for $k", Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(k))
        }
    }

    @Test
    fun gateD_staticGlslOfflineServiceZeroThaiLeakEnThParityProguardAndVersion() {
        // 1. GL Sampler Budget & Line-1 Extension Audit
        assertEquals("CompanionRigRenderer must reuse GL_TEXTURE0", 0, CompanionRigRenderer.ATLAS_TEX_UNIT_INDEX)
        assertEquals("CompanionRigRenderer MAX_QUADS must be 24", 24, CompanionRigRenderer.MAX_QUADS)
        assertEquals(
            "COMPANION_FRAG_SHADER must declare strictly 1 sampler2D",
            1,
            StudioProceduralGlslGenerator.auditShaderSamplerCount(CompanionRigRenderer.COMPANION_FRAG_SHADER)
        )
        assertTrue(
            "STAGE_VIDEO_OES_FRAG MUST keep #extension GL_OES_EGL_image_external : require on Line 1",
            GlShaderLib.STAGE_VIDEO_OES_FRAG.startsWith("#extension GL_OES_EGL_image_external : require")
        )
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        val compRendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/companion/rig/CompanionRigRenderer.kt").readText(Charsets.UTF_8)
        assertFalse("GL_TEXTURE8 prohibited in ModularStageRenderer", rendererSrc.contains("GL_TEXTURE8"))
        assertFalse("GL_TEXTURE8 prohibited in CompanionRigRenderer", compRendererSrc.contains("GL_TEXTURE8"))
        assertFalse("CompanionRigRenderer must NEVER touch GL_TEXTURE7 OES", compRendererSrc.contains("GL_TEXTURE7"))

        // 2. 100% Offline NiraWallpaperService & Companion Engine
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        for (src in listOf(serviceSrc, rendererSrc, compRendererSrc)) {
            assertFalse("Must never use HttpURLConnection", src.contains("HttpURLConnection"))
            assertFalse("Must never import com.google.firebase", src.contains("com.google.firebase"))
            assertFalse("Must never import okhttp", src.contains("okhttp"))
        }

        // 3. Zero hardcoded Thai characters in all new Queue 5B Kotlin files
        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val rigDir = resolveAppDir("src/main/java/com/nira/livewallpaper/companion/rig")
        val rigFiles = rigDir.listFiles()?.filter { it.isFile && it.name.endsWith(".kt") }.orEmpty()
        assertEquals("Expected exactly 6 Kotlin modules in companion.rig", 6, rigFiles.size)
        for (kt in rigFiles) {
            val content = kt.readText(Charsets.UTF_8)
            assertFalse("Hardcoded Thai found in ${kt.name}", thaiRegex.containsMatchIn(content))
            assertTrue("Missing EOF_VERIFIED footer in ${kt.name}", content.trimEnd().endsWith("// EOF_VERIFIED: ${kt.name}"))
        }

        // 4. 1:1 EN/TH strings.xml parity & 0 DIY
        val (enStrings, enDups) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
        val (thStrings, thDups) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
        assertTrue("Duplicate EN keys: $enDups", enDups.isEmpty())
        assertTrue("Duplicate TH keys: $thDups", thDups.isEmpty())
        assertEquals("EN/TH key set mismatch", enStrings.keys, thStrings.keys)

        val required5BKeys = listOf(
            "companion_tab_title",
            "companion_toggle_title",
            "companion_size_label",
            "companion_badge_active",
            "companion_badge_builtin",
            "companion_badge_custom",
            "companion_badge_60fps",
            "companion_action_equip",
            "companion_action_tune",
            "companion_hide_lockscreen",
            "companion_drawer_title",
            "companion_action_reset_pos",
            "companion_toast_reset_pos",
            "companion_status_on_format",
            "companion_status_off",
            "companion_empty_slot_title",
            "companion_empty_slot_sub",
            "companion_empty_slot_toast"
        )
        for (reqKey in required5BKeys) {
            assertTrue("Missing EN Queue 5B key: $reqKey", enStrings.containsKey(reqKey))
            assertTrue("Missing TH Queue 5B key: $reqKey", thStrings.containsKey(reqKey))
        }

        val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enStrings) {
            val thVal = thStrings[k]
            assertNotNull("Missing TH key $k", thVal)
            assertEquals("Format specifier mismatch on $k", extractFormatSpecifiers(enVal), extractFormatSpecifiers(thVal!!))
            assertFalse("EN string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(thVal))
        }

        // 5. Version Bump V3.6.1+ / VC >= 32 (forward-compatible matching ModularCharacterFx5Test), ProGuard keep rules, Zero disallowed permissions & 0 bundled .mp4
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        assertNotNull("versionCode must be declared in app/build.gradle.kts", vcMatch)
        val vcVal = vcMatch!!.groupValues[1].toInt()
        assertTrue("versionCode must be >= 32 (found $vcVal)", vcVal >= 32)
        assertTrue(
            "versionName must be valid SemVer",
            Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle)
        )

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val dispMatch = Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC (\\d+)\\)\"").find(mainActSrc)
        assertNotNull("MainActivity APP_VERSION_DISPLAY must declare V3.x.y (VC >= 32)", dispMatch)
        assertTrue("MainActivity VC must be >= 32", dispMatch!!.groupValues[1].toInt() >= 32)

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "DEFAULT_PATCH_VERSION must declare Bundled V3.x.y",
            Regex("DEFAULT_PATCH_VERSION\\s*=\\s*\"Bundled V\\d+\\.\\d+\\.\\d+\"").containsMatchIn(prefsSrc)
        )

        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue(
            "ProGuard must keep com.nira.livewallpaper.companion.rig.**",
            proguard.contains("com.nira.livewallpaper.companion.rig.**")
        )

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
            "QUERY_ALL_PACKAGES",
            "SYSTEM_ALERT_WINDOW",
            "BIND_ACCESSIBILITY_SERVICE",
            "READ_MEDIA_VIDEO",
            "READ_EXTERNAL_STORAGE"
        )
        for (fp in forbiddenPerms) {
            assertFalse("Forbidden permission $fp detected", declaredPerms.any { it.contains(fp) })
        }

        val assetsDir = resolveAppDir("src/main/assets")
        val bundledMp4s = assetsDir.walkTopDown().filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }.toList()
        assertTrue("Zero bundled .mp4 assets allowed", bundledMp4s.isEmpty())
    }

    @Test
    fun gateE_bundledTrack1NiraChibiAssetsAndZeroWarningManifestParse() {
        // 1. Exactly 3 finalized Track-1 files under app/src/main/assets/companions/nira_chibi_01/
        val bundledDir = resolveAppDir("src/main/assets/companions/nira_chibi_01")
        val bundledFiles = bundledDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
        assertEquals(
            "Expected ONLY parts_atlas.webp, preview.webp, rig_companion.json in bundled companion dir",
            listOf("parts_atlas.webp", "preview.webp", "rig_companion.json"),
            bundledFiles
        )

        val atlasFile = File(bundledDir, RigAtlasLoader.FILE_PARTS_ATLAS_WEBP)
        val previewFile = File(bundledDir, RigAtlasLoader.FILE_PREVIEW_WEBP)
        val manifestFile = File(bundledDir, RigAtlasLoader.FILE_RIG_MANIFEST)

        assertTrue("parts_atlas.webp must be non-empty and <= MAX_ATLAS_BYTES", atlasFile.length() in 1L..RigAtlasLoader.MAX_ATLAS_BYTES)
        assertTrue("preview.webp must be non-empty", previewFile.length() in 1L..(2L * 1024L * 1024L))
        assertTrue("rig_companion.json must be non-empty and <= MAX_MANIFEST_BYTES", manifestFile.length() in 1L..RigAtlasLoader.MAX_MANIFEST_BYTES)

        // Verify valid WebP RIFF container signatures on both bundled True-Alpha WebP assets
        for (webpFile in listOf(atlasFile, previewFile)) {
            val header = ByteArray(12)
            webpFile.inputStream().use { it.read(header) }
            val riff = String(header, 0, 4, Charsets.US_ASCII)
            val webp = String(header, 8, 4, Charsets.US_ASCII)
            assertEquals("${webpFile.name} must start with RIFF", "RIFF", riff)
            assertEquals("${webpFile.name} must have WEBP FourCC", "WEBP", webp)
        }

        // Verify bundled asset path helper matches exact bundled path
        assertEquals(
            "companions/nira_chibi_01/parts_atlas.webp",
            RigAtlasLoader.buildBundledAssetPath("nira_chibi_01", "parts_atlas.webp")
        )
        assertNull(RigAtlasLoader.buildBundledAssetPath("../escape", "parts_atlas.webp"))
        assertNull(RigAtlasLoader.buildBundledAssetPath("nira_chibi_01", "evil.so"))

        // 2. Parse real bundled rig_companion.json -> ZERO fallback/parse warnings!
        val rawJson = manifestFile.readText(Charsets.UTF_8)
        val manifest = RigAtlasLoader.parseManifestFromJsonString(rawJson)
        assertEquals("nira_chibi_01", manifest.companionId)
        assertEquals("NIRA 01 Chibi", manifest.displayName)
        assertTrue("Thai displayName must be present", manifest.displayNameTh.isNotBlank() && manifest.displayNameTh != manifest.displayName)
        assertTrue(manifest.isBuiltIn)

        val track1 = manifest.track1Rig
        assertNotNull("Track-1 rig spec must parse cleanly", track1)
        assertEquals("Expected V2 schemaVersion 1.1.0", "1.1.0", track1!!.schemaVersion)
        assertTrue("Expected 0 parse warnings, got: ${track1.parseWarnings}", track1.parseWarnings.isEmpty())

        // 3. All 21 bones, topological evalOrder, and all 27 calibrated partsUv with 0 overlaps
        assertEquals("Expected 21 bones (Root + 20 drawable)", 21, track1.bones.size)
        assertEquals(21, track1.evalOrder.size)
        val seenEval = HashSet<Int>()
        for (boneIdx in track1.evalOrder) {
            val pIdx = track1.bones[boneIdx].parentIndex
            assertTrue("Parent must precede child in evalOrder for ${track1.bones[boneIdx].id}", pIdx < 0 || pIdx in seenEval)
            seenEval.add(boneIdx)
        }
        assertEquals("Expected 27 calibrated partsUv entries", 27, track1.partsUv.size)
        val uvEntries = track1.partsUv.entries.toList()
        for ((partKey, uv) in uvEntries) {
            assertEquals("UV for $partKey must have 4 floats", 4, uv.size)
            assertTrue("Invalid UV range for $partKey", uv[0] >= 0f && uv[1] >= 0f && uv[2] <= 1f && uv[3] <= 1f && uv[2] > uv[0] && uv[3] > uv[1])
        }
        for (i in uvEntries.indices) {
            val (k1, a) = uvEntries[i]
            for (j in i + 1 until uvEntries.size) {
                val (k2, b) = uvEntries[j]
                val overlaps = a[0] < b[2] && a[2] > b[0] && a[1] < b[3] && a[3] > b[1]
                assertFalse("partsUv overlap detected between $k1 and $k2", overlaps)
            }
        }

        // 4. All 3 springBones parsed & wired cleanly to CompanionRigAnimator
        assertEquals(3, track1.springBones.size)
        val hairBackSpec = track1.springBones["Hair_Back"]
        val hairSideLSpec = track1.springBones["Hair_Side_L"]
        val hairSideRSpec = track1.springBones["Hair_Side_R"]
        assertNotNull(hairBackSpec)
        assertNotNull(hairSideLSpec)
        assertNotNull(hairSideRSpec)
        assertEquals(115.0f, hairBackSpec!!.stiffness, 0.001f)
        assertEquals(11.5f, hairBackSpec.damping, 0.001f)
        assertEquals(24.0f, hairBackSpec.maxAngleDeg, 0.001f)
        assertEquals(165.0f, hairSideLSpec!!.stiffness, 0.001f)
        assertEquals(13.0f, hairSideLSpec.damping, 0.001f)
        assertEquals(28.0f, hairSideLSpec.maxAngleDeg, 0.001f)

        val animator = CompanionRigAnimator()
        animator.configureFromManifest(manifest)
        assertEquals(115.0f, animator.hairBackSpring.stiffness, 0.001f)
        assertEquals(165.0f, animator.hairSideLSpring.stiffness, 0.001f)
        assertEquals(165.0f, animator.hairSideRSpring.stiffness, 0.001f)

        // 5. Both drawOrder lists (20 bones <= MAX_QUADS = 24), BOTH legs before Pelvis & front arm before Head
        assertEquals(20, track1.drawOrderFacingRight.size)
        assertEquals(20, track1.drawOrderFacingLeft.size)
        assertTrue(track1.drawOrderFacingRight.size <= CompanionRigRenderer.MAX_QUADS)
        assertEquals(track1.drawOrderFacingRight.toSet(), track1.drawOrderFacingLeft.toSet())
        val pelvisIdx = track1.boneIndexById["Pelvis"]!!
        val headIdx = track1.boneIndexById["Head"]!!
        val armLIdx = track1.boneIndexById["Arm_L"]!!
        val armRIdx = track1.boneIndexById["Arm_R"]!!
        val legBoneIds = listOf("Thigh_L", "Calf_L", "Shoe_L", "Thigh_R", "Calf_R", "Boot_R")
        for (order in listOf(track1.drawOrderFacingRight, track1.drawOrderFacingLeft)) {
            val pelvisPos = order.indexOf(pelvisIdx)
            val headPos = order.indexOf(headIdx)
            for (legId in legBoneIds) {
                val legIdx = track1.boneIndexById[legId]!!
                assertTrue("Leg bone $legId must draw before Pelvis", order.indexOf(legIdx) < pelvisPos)
            }
            assertTrue("Arm_L must draw before Head", order.indexOf(armLIdx) < headPos)
            assertTrue("Arm_R must draw before Head", order.indexOf(armRIdx) < headPos)
        }
        assertNotEquals(
            track1.drawOrderFacingRight.indexOf(armLIdx),
            track1.drawOrderFacingLeft.indexOf(armLIdx)
        )
        assertNotEquals(
            track1.drawOrderFacingRight.indexOf(armRIdx),
            track1.drawOrderFacingLeft.indexOf(armRIdx)
        )

        // 6. All 8 expressions parsed & pre-indexed cleanly + native aspect ratios for swappable mouth/prop slots
        assertEquals(8, track1.expressions.size)
        for (eIdx in 0 until Track1ExpressionIndex.EXPR_COUNT) {
            assertNotNull("Missing eyes UV for expr $eIdx", track1.exprEyesUv[eIdx])
            assertNotNull("Missing mouth UV for expr $eIdx", track1.exprMouthUv[eIdx])
            assertTrue("Mouth aspect ratio must be positive for expr $eIdx", track1.exprMouthAspectRatio[eIdx] > 0f)
        }
        assertNotNull("SLEEP must resolve prop_zzz UV", track1.exprPropUv[Track1ExpressionIndex.EXPR_SLEEP])
        assertNotNull("TAP_REACT must resolve prop_sparkles UV", track1.exprPropUv[Track1ExpressionIndex.EXPR_TAP_REACT])
        assertTrue(track1.exprPropAspectRatio[Track1ExpressionIndex.EXPR_SLEEP] > 0f)
        assertTrue(track1.exprPropAspectRatio[Track1ExpressionIndex.EXPR_TAP_REACT] > 0f)

        val mouthBone = track1.bones[track1.boneIndexById["Mouth"]!!]
        val compH = 200f
        val mouthBh = mouthBone.heightNorm * compH
        val smileBw = CompanionRigRenderer.resolveTrack1QuadWidthPx(
            mouthBone,
            mouthBh,
            track1.exprMouthAspectRatio[Track1ExpressionIndex.EXPR_IDLE],
            compH
        )
        val happyBw = CompanionRigRenderer.resolveTrack1QuadWidthPx(
            mouthBone,
            mouthBh,
            track1.exprMouthAspectRatio[Track1ExpressionIndex.EXPR_TAP_REACT],
            compH
        )
        val surprisedBw = CompanionRigRenderer.resolveTrack1QuadWidthPx(
            mouthBone,
            mouthBh,
            track1.exprMouthAspectRatio[Track1ExpressionIndex.EXPR_DRAG],
            compH
        )
        assertEquals(2.44f, smileBw / mouthBh, 0.03f)
        assertEquals(1.33f, happyBw / mouthBh, 0.03f)
        assertEquals(0.85f, surprisedBw / mouthBh, 0.03f)
        assertTrue("mouth_surprised must render narrower than mouth_smile (no wide stretch)", surprisedBw < happyBw && happyBw < smileBw)

        // 7. V2 joint angle calibration verification (IDLE, WALK, SIT, TAP_REACT, DRAG)
        val v2Anim = CompanionRigAnimator()
        v2Anim.reset()
        // IDLE rest pose: outward-hanging arms centered at 0° (±3° breathing sway)
        for (i in 0 until 120) {
            val p = v2Anim.update(0.016f, CompanionState.IDLE, 1f, 0f, 0f, 110f, 0f, 0f)
            assertTrue("IDLE Arm_L must stay within ±3°", abs(p.armLUpperDeg) <= 3.01f)
            assertTrue("IDLE Arm_R must stay within ±3°", abs(p.armRUpperDeg) <= 3.01f)
            assertEquals(0f, p.armLLowerDeg, 0.001f)
            assertEquals(0f, p.armRLowerDeg, 0.001f)
        }
        // WALK: Thigh ±22°, Calf 0°..+20° (never negative), Arm ±16°..18°
        for (facing in floatArrayOf(1f, -1f)) {
            var maxArm = 0f
            var maxThigh = 0f
            var maxCalf = 0f
            for (i in 0 until 120) {
                val p = v2Anim.update(0.016f, CompanionState.WALK, facing, facing * 140f, 0f, 110f, 0f, 0f)
                if (i >= 20) { // After 180 ms crossfade completes
                    assertTrue("WALK Calf_L must never be negative: ${p.legLLowerDeg}", p.legLLowerDeg >= -0.001f)
                    assertTrue("WALK Calf_R must never be negative: ${p.legRLowerDeg}", p.legRLowerDeg >= -0.001f)
                    assertTrue("WALK Calf_L exceeded +20°: ${p.legLLowerDeg}", p.legLLowerDeg <= 20.01f)
                    assertTrue("WALK Calf_R exceeded +20°: ${p.legRLowerDeg}", p.legRLowerDeg <= 20.01f)
                    assertTrue("WALK Thigh_L exceeded ±22°: ${p.legLUpperDeg}", abs(p.legLUpperDeg) <= 22.01f)
                    assertTrue("WALK Arm_L exceeded ±18°: ${p.armLUpperDeg}", abs(p.armLUpperDeg) <= 18.01f)
                    maxArm = maxOf(maxArm, abs(p.armLUpperDeg))
                    maxThigh = maxOf(maxThigh, abs(p.legLUpperDeg))
                    maxCalf = maxOf(maxCalf, p.legLLowerDeg)
                }
            }
            assertTrue("WALK arm swing should reach ~16..18° (got $maxArm)", maxArm in 15.5f..18.01f)
            assertTrue("WALK thigh stride should reach ~22° (got $maxThigh)", maxThigh in 20.0f..22.01f)
            assertTrue("WALK calf bend should reach ~20° (got $maxCalf)", maxCalf in 18.0f..20.01f)
        }
        // SIT: Thigh -45°..-48°, Calf +52°..+55°
        for (i in 0 until 25) {
            v2Anim.update(0.016f, CompanionState.SIT, 1f, 0f, 0f, 110f, 0f, 0f)
        }
        val sitPose = v2Anim.outputPose
        assertTrue("SIT Thigh_L must be in -48°..-45° (got ${sitPose.legLUpperDeg})", sitPose.legLUpperDeg in -48.01f..-45.0f)
        assertTrue("SIT Thigh_R must be in -48°..-45° (got ${sitPose.legRUpperDeg})", sitPose.legRUpperDeg in -48.01f..-45.0f)
        assertTrue("SIT Calf_L must be in +52°..+55° (got ${sitPose.legLLowerDeg})", sitPose.legLLowerDeg in 52.0f..55.01f)
        assertTrue("SIT Calf_R must be in +52°..+55° (got ${sitPose.legRLowerDeg})", sitPose.legRLowerDeg in 52.0f..55.01f)

        // TAP_REACT: Arm_L waves cleanly upward in -115°..-105°
        for (i in 0 until 45) {
            val tapProg = i / 44f
            val p = v2Anim.update(0.016f, CompanionState.TAP_REACT, 1f, 0f, 0f, 110f, 0f, tapProg)
            if (i >= 15) { // After 180 ms crossfade
                assertTrue("TAP_REACT Arm_L must wave in -115°..-105° (got ${p.armLUpperDeg})", p.armLUpperDeg in -115.01f..-104.99f)
            }
        }
        // DRAG: rootRotDeg strictly clamped within ±20° even with extreme input
        for (i in 0 until 25) {
            v2Anim.update(0.016f, CompanionState.DRAG, 1f, 0f, 0f, 110f, 35f, 0f)
        }
        assertEquals(20f, v2Anim.outputPose.rootRotDeg, 0.001f)
        for (i in 0 until 25) {
            v2Anim.update(0.016f, CompanionState.DRAG, -1f, 0f, 0f, 110f, -35f, 0f)
        }
        assertEquals(-20f, v2Anim.outputPose.rootRotDeg, 0.001f)

        // 8. Vault override precedence (`nira_vault/companions/nira_chibi_01/` overrides bundled manifest)
        val tempVault = Files.createTempDirectory("nira_companion5b_override_test").toFile()
        try {
            val overrideDir = File(tempVault, "companions/nira_chibi_01").apply { mkdirs() }
            val overrideJson = rawJson.replace("NIRA 01 Chibi", "NIRA 01 Vault Override")
            File(overrideDir, RigAtlasLoader.FILE_RIG_MANIFEST).writeText(overrideJson, Charsets.UTF_8)
            val vaultLoaded = RigAtlasLoader.loadManifestFromVault(tempVault, "nira_chibi_01")
            assertEquals("NIRA 01 Vault Override", vaultLoaded.displayName)
            assertNotNull(vaultLoaded.track1Rig)
            assertTrue(vaultLoaded.track1Rig!!.parseWarnings.isEmpty())
            assertFalse("Built-in nira_chibi_01 must remain delete-protected", CompanionVaultRepository.deleteCompanionPackFromVault(tempVault, "nira_chibi_01"))
        } finally {
            tempVault.deleteRecursively()
        }
    }
}
// EOF_VERIFIED: MiniCompanion5BTest.kt
