package com.nira.livewallpaper

import org.json.JSONObject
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

/**
 * Pure-JVM Verification Suite for Queue 5 (V3.6.0 / VC 31 — Modular Independent Character & Per-Character Aura/FX):
 * - Gate A: `CharacterAuraFxSpec` & `CharacterRig9PartSpec` JSON parse/clamp/round-trip, backwards compatibility
 *           with legacy `character.json` lacking `auraFx`/`rig9Part`, bundled `nira_01/character.json` validation,
 *           and Zero-GC `CharacterRig9PartEvaluator` signal response.
 * - Gate B: 3 distinct built-in character profiles (`nira_01_tactical`, `nira_01_bodysuit`, `nira_01_casual`),
 *           strict path confinement & ID validation on external `nira_vault/characters/<charId>/character.json`,
 *           per-character Local-Only override isolation & reset, and Zero-GC color mode resolution.
 * - Gate C: Decoupled 4-layer background resolution (CyberLab `stage_uv` preserved vs Video/Custom Photo/GLSL
 *           using Per-Character Aura without pedestal clash) + static GLSL audit (0 extra samplers in
 *           `CHARACTER_AURA_FX_FRAG`, Line-1 `#extension` in `STAGE_VIDEO_OES_FRAG`, `0` `GL_TEXTURE8`).
 * - Gate D: Local-Only Firestore exclusion (`KEY_CHAR_AURA_FX_OVERRIDES_JSON`), 100% offline `NiraWallpaperService`,
 *           versionCode 31 / versionName 3.6.0, R8 ProGuard keep rules, 0 storage/location/package perms,
 *           0 bundled `.mp4`, 1:1 EN/TH `strings.xml` parity & `0` `DIY` in Queue 5 strings.
 */
class ModularCharacterFx5Test {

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
    fun gateA_auraFxAndRig9PartJsonRoundTripClampLegacyCompatAndZeroGcEvaluator() {
        // 1. CharacterAuraFxSpec round-trip & extreme/NaN clamping
        val extremeAura = CharacterAuraFxSpec(
            auraStyle = "orbit_halo",
            anchorOffsetX = 9.9f,
            anchorOffsetY = -5.5f,
            tilt = Float.NaN,
            radiusScale = 99.0f,
            fxIntensity = -2.0f,
            sparkDensity = 4.2f,
            colorMode = "follow_weather",
            signatureColorHex = "not-a-color",
            tapPulseGain = Float.POSITIVE_INFINITY,
            chargeBoostGain = 8.0f,
            unlockWaveGain = -1.0f
        ).sanitized()
        assertEquals(CharacterAuraFxSpec.STYLE_ORBIT_HALO, extremeAura.auraStyle)
        assertEquals(CharacterAuraFxSpec.MAX_ANCHOR_OFFSET_X, extremeAura.anchorOffsetX, 0.0001f)
        assertEquals(CharacterAuraFxSpec.MIN_ANCHOR_OFFSET_Y, extremeAura.anchorOffsetY, 0.0001f)
        assertEquals(CharacterAuraFxSpec.DEFAULT_TILT, extremeAura.tilt, 0.0001f)
        assertEquals(CharacterAuraFxSpec.MAX_RADIUS_SCALE, extremeAura.radiusScale, 0.0001f)
        assertEquals(CharacterAuraFxSpec.MIN_FX_INTENSITY, extremeAura.fxIntensity, 0.0001f)
        assertEquals(CharacterAuraFxSpec.MAX_SPARK_DENSITY, extremeAura.sparkDensity, 0.0001f)
        assertEquals(CharacterAuraFxSpec.COLOR_FOLLOW_WEATHER, extremeAura.colorMode)
        assertEquals(CharacterAuraFxSpec.DEFAULT_SIGNATURE_HEX, extremeAura.signatureColorHex)
        assertEquals(CharacterAuraFxSpec.DEFAULT_TAP_PULSE_GAIN, extremeAura.tapPulseGain, 0.0001f)
        assertEquals(CharacterAuraFxSpec.MAX_REACTION_GAIN, extremeAura.chargeBoostGain, 0.0001f)
        assertEquals(CharacterAuraFxSpec.MIN_REACTION_GAIN, extremeAura.unlockWaveGain, 0.0001f)

        val validAura = CharacterAuraFxSpec(
            auraStyle = CharacterAuraFxSpec.STYLE_PULSE_HEX,
            anchorOffsetX = -0.04f,
            anchorOffsetY = 0.06f,
            tilt = 0.42f,
            radiusScale = 1.22f,
            fxIntensity = 1.18f,
            sparkDensity = 0.90f,
            colorMode = CharacterAuraFxSpec.COLOR_FOLLOW_THEME,
            signatureColorHex = "#2DD4BF",
            tapPulseGain = 1.35f,
            chargeBoostGain = 1.40f,
            unlockWaveGain = 1.15f
        )
        val roundTrippedAura = CharacterAuraFxSpec.fromJsonObject(validAura.toJsonObject())
        assertEquals(validAura.sanitized(), roundTrippedAura)

        // 2. CharacterRig9PartSpec all 9 canonical parts + round-trip + clamping
        assertEquals(CharacterRig9PartSpec.PART_COUNT, CharacterRig9PartSpec.CANONICAL_PART_IDS.size)
        assertEquals(CharacterManifest.RIG_9PART_SLOTS, CharacterRig9PartSpec.CANONICAL_PART_IDS)
        val customRig = CharacterRig9PartSpec.defaultSpec().copy(
            globalMotionScale = 1.18f,
            hair = RigPartMotionConfig(CharacterRig9PartSpec.PART_HAIR, 0.022f, 0.006f, 0.95f, 1.35f, 46.0f, 7.5f)
        )
        val rtRig = CharacterRig9PartSpec.fromJsonObject(customRig.toJsonObject())
        assertEquals(customRig.sanitized(), rtRig)
        assertEquals(9, rtRig.allParts().size)

        val extremeRig = CharacterRig9PartSpec.defaultSpec().copy(
            rigStandard = "unknown_rig",
            globalMotionScale = 5.0f,
            torso = RigPartMotionConfig(CharacterRig9PartSpec.PART_TORSO, Float.NaN, 1.0f, -2.0f, 9.0f, 1.0f, 99.0f)
        ).sanitized()
        assertEquals(CharacterRig9PartSpec.RIG_STANDARD_9PART, extremeRig.rigStandard)
        assertEquals(1.50f, extremeRig.globalMotionScale, 0.0001f)
        assertEquals(RigPartMotionConfig.MAX_SWAY_AMP_Y, extremeRig.torso.swayAmpY, 0.0001f)
        assertEquals(0.0f, extremeRig.torso.breathWeight, 0.0001f)
        assertEquals(RigPartMotionConfig.MAX_WEIGHT, extremeRig.torso.gyroWeight, 0.0001f)
        assertEquals(RigPartMotionConfig.MIN_STIFFNESS, extremeRig.torso.springStiffness, 0.0001f)
        assertEquals(RigPartMotionConfig.MAX_DAMPING, extremeRig.torso.springDamping, 0.0001f)

        // 3. Backwards compatibility with legacy character.json lacking auraFx & rig9Part
        val legacyJson = JSONObject("""{"id":"nira_legacy","displayName":"Legacy NIRA","footAnchorY":0.94}""")
        val fallbackProfile = ModularCharacterRegistry.BUILT_IN_PROFILES[1] // bodysuit
        val parsedLegacyAura = CharacterAuraFxSpec.parseFromCharacterJson(legacyJson, fallbackProfile.defaultAuraFx)
        val parsedLegacyRig = CharacterRig9PartSpec.parseFromCharacterJson(legacyJson, fallbackProfile.rig9PartSpec)
        assertEquals(fallbackProfile.defaultAuraFx, parsedLegacyAura)
        assertEquals(fallbackProfile.rig9PartSpec, parsedLegacyRig)

        // 4. Bundled nira_01/character.json parses cleanly with Queue 5 auraFx & rig9Part blocks
        val bundledJsonRaw = resolveAppFile("src/main/assets/characters/nira_01/character.json").readText(Charsets.UTF_8)
        val bundledRoot = JSONObject(bundledJsonRaw)
        assertNotNull("Bundled nira_01/character.json must include auraFx block", bundledRoot.optJSONObject("auraFx"))
        assertNotNull("Bundled nira_01/character.json must include rig9Part block", bundledRoot.optJSONObject("rig9Part"))
        val bundledProfile = ModularCharacterRegistry.parseProfileFromJsonString(bundledJsonRaw)
        assertEquals(CharacterAuraFxSpec.STYLE_TRIPLE_RING_CYBER, bundledProfile.defaultAuraFx.auraStyle)
        assertEquals("#00E5FF", bundledProfile.defaultAuraFx.signatureColorHex)
        assertTrue(bundledProfile.rig9PartSpec.enabled)

        // 5. Zero-GC CharacterRig9PartEvaluator produces bounded finite motion driven by ActivityMotionBus signals
        val evaluator = CharacterRig9PartEvaluator()
        for (frame in 1..20) {
            evaluator.update(
                spec = customRig,
                elapsedSec = frame * 0.016f,
                dtSec = 0.016f,
                gyroX = 0.45f,
                gyroY = -0.25f,
                windSwayStrength = 1.65f,
                energyPulseGain = 1.85f,
                moodCalmFactor = 0.0f,
                chargingSurgeProgress = 0.75f,
                tapPulse = 0.60f,
                unlockWakePulse = 0.40f,
                audioPulse = 0.50f
            )
        }
        assertTrue(evaluator.effectiveBreathMult.isFinite() && evaluator.effectiveBreathMult in 0.50f..1.65f)
        assertTrue(evaluator.effectiveHairSwayMult.isFinite() && evaluator.effectiveHairSwayMult in 0.40f..1.85f)
        assertTrue(evaluator.effectiveClothSwayMult.isFinite() && evaluator.effectiveClothSwayMult in 0.40f..1.75f)
        for (i in 0 until CharacterRig9PartSpec.PART_COUNT) {
            assertTrue("partOffsetX[$i] must be finite", evaluator.partOffsetX[i].isFinite())
            assertTrue("partOffsetY[$i] must be finite", evaluator.partOffsetY[i].isFinite())
        }
        evaluator.reset()
        assertEquals(0.0f, evaluator.partOffsetX[0], 0.0001f)
        assertEquals(1.0f, evaluator.effectiveBreathMult, 0.0001f)
    }

    @Test
    fun gateB_threeBuiltInProfilesVaultPathConfinementAndLocalOverrides() {
        // 1. All 3 built-in character profiles have unique IDs, distinct signature aura styles & colors, and safe bounds
        val builtIns = ModularCharacterRegistry.BUILT_IN_PROFILES
        assertEquals("Must ship exactly 3 canonical built-in profiles", 3, builtIns.size)
        val ids = builtIns.map { it.characterId }.toSet()
        assertEquals(setOf("nira_01_tactical", "nira_01_bodysuit", "nira_01_casual"), ids)
        val styles = builtIns.map { it.defaultAuraFx.auraStyle }.toSet()
        assertEquals("All 3 profiles must have distinct signature aura styles", 3, styles.size)
        val hexes = builtIns.map { it.defaultAuraFx.signatureColorHex }.toSet()
        assertEquals("All 3 profiles must have distinct signature colors", 3, hexes.size)

        for (prof in builtIns) {
            val a = prof.defaultAuraFx
            assertTrue(a.tilt in CharacterAuraFxSpec.MIN_TILT..CharacterAuraFxSpec.MAX_TILT)
            assertTrue(a.radiusScale in CharacterAuraFxSpec.MIN_RADIUS_SCALE..CharacterAuraFxSpec.MAX_RADIUS_SCALE)
            assertTrue(a.anchorOffsetX in CharacterAuraFxSpec.MIN_ANCHOR_OFFSET_X..CharacterAuraFxSpec.MAX_ANCHOR_OFFSET_X)
            assertTrue(a.anchorOffsetY in CharacterAuraFxSpec.MIN_ANCHOR_OFFSET_Y..CharacterAuraFxSpec.MAX_ANCHOR_OFFSET_Y)
            assertTrue(a.fxIntensity in CharacterAuraFxSpec.MIN_FX_INTENSITY..CharacterAuraFxSpec.MAX_FX_INTENSITY)
            assertTrue(a.sparkDensity in CharacterAuraFxSpec.MIN_SPARK_DENSITY..CharacterAuraFxSpec.MAX_SPARK_DENSITY)
            assertTrue(prof.rig9PartSpec.enabled)
        }

        // 2. Strict path confinement & ID validation on external nira_vault/characters/<charId>/character.json
        assertFalse(ModularCharacterRegistry.isValidCharacterId("../escape"))
        assertFalse(ModularCharacterRegistry.isValidCharacterId("sub/dir"))
        assertFalse(ModularCharacterRegistry.isValidCharacterId("sub\\dir"))
        assertFalse(ModularCharacterRegistry.isValidCharacterId(""))
        assertFalse(ModularCharacterRegistry.isValidCharacterId("bad\u0000id"))
        assertTrue(ModularCharacterRegistry.isValidCharacterId("cyber_valkyrie_02"))

        val tempVault = Files.createTempDirectory("nira_charfx5_vault_test").toFile()
        try {
            // Seed valid external character.json pack
            val customCharDir = File(tempVault, "characters/cyber_valkyrie_02").apply { mkdirs() }
            File(customCharDir, "character.json").writeText(
                """
                {
                  "id": "cyber_valkyrie_02",
                  "displayName": "Cyber Valkyrie 02",
                  "auraFx": {
                    "auraStyle": "ORBIT_HALO",
                    "tilt": 0.44,
                    "radiusScale": 1.16,
                    "signatureColorHex": "#FF38B8"
                  }
                }
                """.trimIndent(),
                Charsets.UTF_8
            )
            // Seed oversized character.json (> 256 KB) that MUST be rejected safely
            val hugeCharDir = File(tempVault, "characters/huge_malformed").apply { mkdirs() }
            File(hugeCharDir, "character.json").writeText(" ".repeat(300_000), Charsets.UTF_8)

            // Seed escape file outside characters/
            File(tempVault, "character.json").writeText("""{"displayName":"ESCAPED"}""", Charsets.UTF_8)

            assertNull(ModularCharacterRegistry.resolveConfinedCharacterJsonFile(tempVault, ".."))
            assertNull(ModularCharacterRegistry.resolveConfinedCharacterJsonFile(tempVault, "../nira_vault"))
            assertNull(ModularCharacterRegistry.resolveConfinedCharacterJsonFile(tempVault, "huge_malformed"))
            assertNotNull(ModularCharacterRegistry.resolveConfinedCharacterJsonFile(tempVault, "cyber_valkyrie_02"))

            val loadedExternal = ModularCharacterRegistry.loadProfileFromVault(tempVault, "cyber_valkyrie_02")
            assertEquals("Cyber Valkyrie 02", loadedExternal.displayName)
            assertEquals(CharacterAuraFxSpec.STYLE_ORBIT_HALO, loadedExternal.defaultAuraFx.auraStyle)
            assertEquals("#FF38B8", loadedExternal.defaultAuraFx.signatureColorHex)
            assertEquals(0.44f, loadedExternal.defaultAuraFx.tilt, 0.001f)

            // 3. Per-character Local-Only override isolation & 1-tap Reset
            val tactical = ModularCharacterRegistry.getBuiltInProfile("nira_01_tactical")!!
            val bodysuit = ModularCharacterRegistry.getBuiltInProfile("nira_01_bodysuit")!!
            val customBodysuitAura = bodysuit.defaultAuraFx.copy(
                auraStyle = CharacterAuraFxSpec.STYLE_PULSE_HEX,
                tilt = 0.52f,
                fxIntensity = 1.35f
            )
            var overridesJson = ModularCharacterRegistry.putOverrideInJson("", bodysuit.characterId, customBodysuitAura)
            assertTrue(ModularCharacterRegistry.hasOverrideInJson(overridesJson, bodysuit.characterId))
            assertFalse(ModularCharacterRegistry.hasOverrideInJson(overridesJson, tactical.characterId))

            val (effBodysuit, bodyHasOvr) = ModularCharacterRegistry.resolveEffectiveAuraSpec(bodysuit, overridesJson)
            val (effTactical, tactHasOvr) = ModularCharacterRegistry.resolveEffectiveAuraSpec(tactical, overridesJson)
            assertTrue(bodyHasOvr)
            assertEquals(CharacterAuraFxSpec.STYLE_PULSE_HEX, effBodysuit.auraStyle)
            assertEquals(0.52f, effBodysuit.tilt, 0.001f)
            assertFalse(tactHasOvr)
            assertEquals(CharacterAuraFxSpec.STYLE_TRIPLE_RING_CYBER, effTactical.auraStyle)

            // Reset bodysuit back to default
            overridesJson = ModularCharacterRegistry.removeOverrideInJson(overridesJson, bodysuit.characterId)
            val (resetBodysuit, bodyHasOvrAfter) = ModularCharacterRegistry.resolveEffectiveAuraSpec(bodysuit, overridesJson)
            assertFalse(bodyHasOvrAfter)
            assertEquals(bodysuit.defaultAuraFx, resetBodysuit)

            // 4. Zero-GC Effective RGB Color Mode Resolver
            val rgbBuf = FloatArray(3)
            CharacterAuraFxSpec.resolveEffectiveRgbZeroGc(
                spec = bodysuit.defaultAuraFx, // CHARACTER_SIGNATURE #A855F7
                batteryPercent = 75,
                isCharging = false,
                themeAccentRgb24 = 0x00E5FF,
                weatherAccentRgb24 = 0xFF9900,
                weatherStale = false,
                nightAuraScale = 1.0f,
                dualSceneAuraBoost = 1.0f,
                outRgb = rgbBuf
            )
            assertEquals(0xA8 / 255f, rgbBuf[0], 0.01f)
            assertEquals(0x55 / 255f, rgbBuf[1], 0.01f)
            assertEquals(0xF7 / 255f, rgbBuf[2], 0.01f)

            CharacterAuraFxSpec.resolveEffectiveRgbZeroGc(
                spec = bodysuit.defaultAuraFx.copy(colorMode = CharacterAuraFxSpec.COLOR_FOLLOW_THEME),
                batteryPercent = 75,
                isCharging = false,
                themeAccentRgb24 = 0xFFAA00,
                weatherAccentRgb24 = 0x112233,
                weatherStale = false,
                nightAuraScale = 1.0f,
                dualSceneAuraBoost = 1.0f,
                outRgb = rgbBuf
            )
            assertEquals(1.0f, rgbBuf[0], 0.01f)
            assertEquals(0xAA / 255f, rgbBuf[1], 0.01f)
            assertEquals(0.0f, rgbBuf[2], 0.01f)
        } finally {
            tempVault.deleteRecursively()
        }
    }

    @Test
    fun gateC_decoupled4LayerResolutionAndStaticGlslAudit() {
        val tacticalAura = ModularCharacterRegistry.getBuiltInProfile("nira_01_tactical")!!.defaultAuraFx
        val bodysuitAura = ModularCharacterRegistry.getBuiltInProfile("nira_01_bodysuit")!!.defaultAuraFx
        val noneAura = tacticalAura.copy(auraStyle = CharacterAuraFxSpec.STYLE_NONE)

        // 1. Default CyberLab 2.5D Stage preserves Stage-Locked Pedestal (stage_uv) 100% intact (zero regression)
        val cyberDefault = CharacterAuraFxSpec.resolveDecoupled4Layer(
            backgroundCategory = CharacterAuraFxSpec.BG_CYBERLAB_STAGE,
            characterVisible = true,
            auraSpec = tacticalAura,
            hasUserOverride = false
        )
        assertEquals(CharacterAuraFxSpec.RENDER_STAGE_LOCKED_PEDESTAL, cyberDefault.renderMode)
        assertTrue(cyberDefault.stageRecessEnabled)
        assertTrue(cyberDefault.stagePedestalRingEnabled)
        assertFalse(cyberDefault.perCharacterAuraEnabled)
        assertTrue(cyberDefault.useStageUvCharacterAnchor)

        // 2. Non-CyberLab backgrounds (User Video, Custom Photo, Procedural GLSL) NEVER force CyberLab stage_uv pedestal/recess
        for (nonStageBg in listOf(
            CharacterAuraFxSpec.BG_USER_VIDEO,
            CharacterAuraFxSpec.BG_CUSTOM_PHOTO,
            CharacterAuraFxSpec.BG_PROCEDURAL_GLSL
        )) {
            val res = CharacterAuraFxSpec.resolveDecoupled4Layer(
                backgroundCategory = nonStageBg,
                characterVisible = true,
                auraSpec = bodysuitAura,
                hasUserOverride = false
            )
            assertEquals("$nonStageBg must use PER_CHARACTER_AURA", CharacterAuraFxSpec.RENDER_PER_CHARACTER_AURA, res.renderMode)
            assertFalse("$nonStageBg must NOT force CyberLab stage recess", res.stageRecessEnabled)
            assertFalse("$nonStageBg must NOT force CyberLab stage_uv pedestal ring", res.stagePedestalRingEnabled)
            assertTrue("$nonStageBg must enable per-character aura", res.perCharacterAuraEnabled)
            assertFalse("$nonStageBg must decouple anchor from CyberLab stage_uv", res.useStageUvCharacterAnchor)
            assertEquals(CharacterAuraFxSpec.STYLE_ORBIT_HALO, res.effectiveAuraStyle)
        }

        // 3. STYLE_NONE or hidden character on Video cleanly disables both stage pedestal & per-character aura
        val videoNoAura = CharacterAuraFxSpec.resolveDecoupled4Layer(
            backgroundCategory = CharacterAuraFxSpec.BG_USER_VIDEO,
            characterVisible = true,
            auraSpec = noneAura,
            hasUserOverride = true
        )
        assertEquals(CharacterAuraFxSpec.RENDER_NONE, videoNoAura.renderMode)
        assertFalse(videoNoAura.stageRecessEnabled)
        assertFalse(videoNoAura.perCharacterAuraEnabled)

        val videoNoChar = CharacterAuraFxSpec.resolveDecoupled4Layer(
            backgroundCategory = CharacterAuraFxSpec.BG_USER_VIDEO,
            characterVisible = false,
            auraSpec = bodysuitAura,
            hasUserOverride = false
        )
        assertEquals(CharacterAuraFxSpec.RENDER_NONE, videoNoChar.renderMode)
        assertFalse(videoNoChar.perCharacterAuraEnabled)

        // 4. Static GLSL Sampler & Line-1 Extension Audit
        assertEquals(
            "CHARACTER_AURA_FX_FRAG MUST declare strictly 0 texture samplers",
            0,
            StudioProceduralGlslGenerator.auditShaderSamplerCount(GlShaderLib.CHARACTER_AURA_FX_FRAG)
        )
        assertFalse(
            "CHARACTER_AURA_FX_FRAG must not call texture2D",
            GlShaderLib.CHARACTER_AURA_FX_FRAG.contains("texture2D")
        )
        assertTrue(
            "STAGE_VIDEO_OES_FRAG MUST keep #extension GL_OES_EGL_image_external : require on Line 1",
            GlShaderLib.STAGE_VIDEO_OES_FRAG.startsWith("#extension GL_OES_EGL_image_external : require")
        )
        assertEquals(
            "STAGE_VIDEO_OES_FRAG must use exactly 1 external OES sampler",
            1,
            StudioProceduralGlslGenerator.auditShaderSamplerCount(GlShaderLib.STAGE_VIDEO_OES_FRAG)
        )
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        assertFalse("GL_TEXTURE8 is strictly prohibited (max 8 units 0..7)", rendererSrc.contains("GL_TEXTURE8"))
        assertTrue("ModularStageRenderer must compile CHARACTER_AURA_FX_FRAG", rendererSrc.contains("GlShaderLib.CHARACTER_AURA_FX_FRAG"))
    }

    @Test
    fun gateD_firestoreLocalOnlyOfflineServiceVersionProguardAndEnThStrings() {
        // 1. Local-Only Firestore Exclusion
        assertTrue(
            "KEY_CHAR_AURA_FX_OVERRIDES_JSON MUST be excluded from Cloud Firestore sync",
            Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_CHAR_AURA_FX_OVERRIDES_JSON)
        )

        // 2. Version Bump V3.6.0+ / VC >= 31 (forward-compatible matching StudioVideoMixer4BTest)
        val appGradle = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(appGradle)
        assertNotNull("versionCode must be declared in app/build.gradle.kts", vcMatch)
        val vcVal = vcMatch!!.groupValues[1].toInt()
        assertTrue("versionCode must be >= 31 (found $vcVal)", vcVal >= 31)
        assertTrue(
            "versionName must be valid SemVer",
            Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(appGradle)
        )
        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        assertTrue(
            "MainActivity APP_VERSION_DISPLAY must declare V3.x.y (VC >= 31)",
            Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC \\d+\\)\"").containsMatchIn(mainActSrc)
        )

        // 3. R8 ProGuard keep rules for all Queue 5 classes
        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue(proguard.contains("com.nira.livewallpaper.CharacterAuraFxSpec"))
        assertTrue(proguard.contains("com.nira.livewallpaper.CharacterRig9PartSpec"))
        assertTrue(proguard.contains("com.nira.livewallpaper.ModularCharacterRegistry"))
        assertTrue(proguard.contains("com.nira.livewallpaper.CharacterAuraFxUiBinder"))

        // 4. 100% Offline NiraWallpaperService & ModularStageRenderer
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        for (src in listOf(serviceSrc, rendererSrc)) {
            assertFalse("Service/Renderer must never use HttpURLConnection", src.contains("HttpURLConnection"))
            assertFalse("Service/Renderer must never import com.google.firebase", src.contains("com.google.firebase"))
            assertFalse("Service/Renderer must never import okhttp", src.contains("okhttp"))
        }

        // 5. Zero storage/location/package perms & 0 bundled .mp4
        val manifestDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(resolveAppFile("src/main/AndroidManifest.xml"))
        val permNodes = manifestDoc.getElementsByTagName("uses-permission")
        val declaredPerms = ArrayList<String>()
        for (i in 0 until permNodes.length) {
            val permName = permNodes.item(i).attributes?.getNamedItem("android:name")?.nodeValue.orEmpty()
            if (permName.isNotEmpty()) declaredPerms.add(permName)
        }
        assertFalse(declaredPerms.any { it.contains("ACCESS_FINE_LOCATION") })
        assertFalse(declaredPerms.any { it.contains("ACCESS_COARSE_LOCATION") })
        assertFalse(declaredPerms.any { it.contains("QUERY_ALL_PACKAGES") })
        assertFalse(declaredPerms.any { it.contains("READ_MEDIA_VIDEO") })
        assertFalse(declaredPerms.any { it.contains("READ_EXTERNAL_STORAGE") })

        val assetsDir = resolveAppDir("src/main/assets")
        val bundledMp4s = assetsDir.walkTopDown().filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }.toList()
        assertTrue("Zero bundled .mp4 assets allowed", bundledMp4s.isEmpty())

        // 6. 1:1 EN/TH strings.xml parity & 0 occurrences of DIY
        val (enStrings, enDups) = parseStringsXml(resolveAppFile("src/main/res/values/strings.xml"))
        val (thStrings, thDups) = parseStringsXml(resolveAppFile("src/main/res/values-th/strings.xml"))
        assertTrue("Duplicate EN keys: $enDups", enDups.isEmpty())
        assertTrue("Duplicate TH keys: $thDups", thDups.isEmpty())
        assertEquals("EN/TH key set mismatch", enStrings.keys, thStrings.keys)

        val requiredQueue5Keys = listOf(
            "char_aura_card_title",
            "char_aura_profile_label",
            "char_aura_style_label",
            "char_aura_style_triple_ring",
            "char_aura_style_orbit_halo",
            "char_aura_style_pulse_hex",
            "char_aura_style_none",
            "char_aura_color_label",
            "char_aura_color_signature",
            "char_aura_color_theme",
            "char_aura_color_battery",
            "char_aura_color_weather",
            "char_aura_tilt_format",
            "char_aura_scale_format",
            "char_aura_offset_y_format",
            "char_aura_intensity_format",
            "char_aura_btn_reset_default",
            "char_aura_badge_default",
            "char_aura_badge_custom",
            "char_aura_toast_reset",
            "char_aura_preview_badge_format"
        )
        for (reqKey in requiredQueue5Keys) {
            assertTrue("Missing EN Queue 5 key $reqKey", enStrings.containsKey(reqKey))
            assertTrue("Missing TH Queue 5 key $reqKey", thStrings.containsKey(reqKey))
        }

        val diyRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enStrings) {
            val thVal = thStrings[k]
            assertNotNull("Missing TH key $k", thVal)
            assertEquals("Format specifier mismatch on $k", extractFormatSpecifiers(enVal), extractFormatSpecifiers(thVal!!))
            assertFalse("EN string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(enVal))
            assertFalse("TH string '$k' must never contain 'DIY'", diyRegex.containsMatchIn(thVal))
        }
    }
}
// EOF_VERIFIED: ModularCharacterFx5Test.kt
