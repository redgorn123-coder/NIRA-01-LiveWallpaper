package com.nira.livewallpaper

import com.nira.livewallpaper.theme.ColorMoodCatalog
import com.nira.livewallpaper.theme.VisualVarietyCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM Verification Suite 13/13 for Queue 9B-1 (V3.7.2 / VC 38 — Visual Variety Pack Part 1/2):
 *
 * - Gate A: 12 curated Color Mood Presets (WCAG 2.1 >= 4.5:1 on AMOLED), Dual-Tone Accent One-Sync,
 *           3 Battery Color Drive Palettes, Top/Bottom Readability Scrim clamping (0..40%), and 5 Color Grades.
 * - Gate B: GLSL Static Audit — 8 procedural Aura styles (uAuraStyle 0..7), 4 Tap FX, 3 Charging FX,
 *           Color Grade & Readability Scrim uniforms, 0 samplers / 0 texture2D in CHARACTER_AURA_FX_FRAG,
 *           max loop bound <= 16, #extension on Line 1 of STAGE_VIDEO_OES_FRAG, 0 GL_TEXTURE8 (<= 8 samplers globally).
 * - Gate C: 5 Depth Clock font styles + 12h/24h formatting + Zero-GC OLED micro-shift bounded [-2f, +2f] px,
 *           Gyro Depth Presets (OFF/SOFT/NORMAL/DEEP) + invertGyro + Android Reduce Motion (scale == 0f),
 *           FX thermal auto-throttle, and Trigger-Only Living Video FSM (0% idle MediaCodec lease).
 * - Gate D: All 16 new Local-Only prefs excluded in LOCAL_ONLY_EXCLUDED_KEYS, 100% offline NiraWallpaperService,
 *           0 VIBRATE/GPS/QUERY_ALL_PACKAGES in AndroidManifest.xml, R8 theme.** keep rule,
 *           exact 1:1 EN/TH strings parity (0 Thai in EN & Queue 9B-1 .kt files, 0 banned acronym),
 *           V3.7.2 (VC 38) alignment, 0 bundled .mp4, 0 TODO/FIXME, and EOF_VERIFIED footers.
 */
class Queue9B1VisualVarietyTest {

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
            File("app/$relativeFromApp"),
            File(relativeFromApp),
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
    fun gateA_colorMoodCatalogBatteryPalettesOneSyncAndScrim() {
        // 1. Exactly 12 curated Color Mood Presets, unique IDs, valid hex, AMOLED WCAG >= 4.5:1
        assertEquals("Must provide exactly 12 curated Color Mood Presets", 12, ColorMoodCatalog.PRESETS.size)
        val ids = ColorMoodCatalog.PRESETS.map { it.id }.toSet()
        assertEquals("All 12 Color Mood preset IDs must be unique", 12, ids.size)

        val hexPattern = Regex("^#[0-9A-F]{6}$")
        for (preset in ColorMoodCatalog.PRESETS) {
            assertTrue("Preset ${preset.id} primaryHex invalid: ${preset.primaryHex}", hexPattern.matches(preset.primaryHex))
            assertTrue("Preset ${preset.id} secondaryHex invalid: ${preset.secondaryHex}", hexPattern.matches(preset.secondaryHex))
            val primaryRatio = ColorMoodCatalog.contrastRatio(preset.primaryRgb24, ColorMoodCatalog.AMOLED_SURFACE_RGB24)
            val secondaryRatio = ColorMoodCatalog.contrastRatio(preset.secondaryRgb24, ColorMoodCatalog.AMOLED_SURFACE_RGB24)
            assertTrue(
                "Preset ${preset.id} primary contrast on AMOLED must be >= 4.5:1 (was $primaryRatio)",
                ColorMoodCatalog.meetsAmoledContrastSafety(preset.primaryRgb24)
            )
            assertTrue(
                "Preset ${preset.id} secondary contrast on AMOLED must be >= 4.5:1 (was $secondaryRatio)",
                ColorMoodCatalog.meetsAmoledContrastSafety(preset.secondaryRgb24)
            )
        }

        // 2. Dual-Tone Accent One-Sync preserves theme_default (cyber_ai_set_01), overrides on preset or custom hex
        val defaultSync = ColorMoodCatalog.resolveDualToneSync(
            moodPresetId = ColorMoodCatalog.MOOD_THEME_DEFAULT,
            customPrimaryHex = "",
            customSecondaryHex = "",
            fallbackPrimaryHex = "#00E5FF",
            fallbackSecondaryHex = "#0DF5AD"
        )
        assertFalse("theme_default must not activate mood override", defaultSync.isOverrideActive)
        assertEquals("#00E5FF", defaultSync.primaryHex)
        assertEquals("#0DF5AD", defaultSync.secondaryHex)

        val sakuraSync = ColorMoodCatalog.resolveDualToneSync(
            moodPresetId = ColorMoodCatalog.MOOD_SAKURA_PASTEL,
            customPrimaryHex = "",
            customSecondaryHex = ""
        )
        assertTrue("Curated preset must activate Dual-Tone One-Sync override", sakuraSync.isOverrideActive)
        assertEquals("#FF85C0", sakuraSync.primaryHex)
        assertEquals("#FFD6E7", sakuraSync.secondaryHex)

        val customSync = ColorMoodCatalog.resolveDualToneSync(
            moodPresetId = ColorMoodCatalog.MOOD_SAKURA_PASTEL,
            customPrimaryHex = "#7dd3fc",
            customSecondaryHex = "#f5c542"
        )
        assertTrue("Custom dual-tone hex pair must activate override", customSync.isOverrideActive)
        assertEquals("#7DD3FC", customSync.primaryHex)
        assertEquals("#F5C542", customSync.secondaryHex)

        // 3. Three Battery Color Drive Palettes (Zero-GC RGB math)
        assertEquals(3, ColorMoodCatalog.ALL_BATTERY_PALETTES.size)
        val rgb = FloatArray(3)

        // STEALTH_MONOCHROME: >= 20% white/slate, turns crimson strictly < 20%
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_STEALTH_MONOCHROME, 80, false, rgb)
        assertTrue("Stealth monochrome at 80% should be balanced slate/white (r=${rgb[0]}, g=${rgb[1]}, b=${rgb[2]})", rgb[0] > 0.75f && rgb[1] > 0.80f && rgb[2] > 0.85f)
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_STEALTH_MONOCHROME, 20, false, rgb)
        assertTrue("Stealth monochrome at 20% must still stay slate (not crimson)", rgb[2] >= rgb[0])
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_STEALTH_MONOCHROME, 19, false, rgb)
        assertTrue("Stealth monochrome < 20% must turn crimson alert", rgb[0] > 0.90f && rgb[1] < 0.35f && rgb[2] < 0.45f)

        // NEON_PLASMA: pink (0%) -> violet (50%) -> cyan (100%)
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_NEON_PLASMA, 0, false, rgb)
        assertTrue("Neon plasma at 0% should be neon pink", rgb[0] > 0.95f && rgb[2] > 0.60f)
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_NEON_PLASMA, 50, false, rgb)
        assertTrue("Neon plasma at 50% should be electric violet", rgb[0] in 0.45f..0.65f && rgb[2] > 0.90f)
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_NEON_PLASMA, 100, false, rgb)
        assertTrue("Neon plasma at 100% should be plasma cyan", rgb[0] < 0.05f && rgb[1] > 0.90f && rgb[2] > 0.95f)

        // CLASSIC_CYBER_CYAN: <= 20% ruby alert, 45% amber, 100% cyber cyan
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_CLASSIC_CYBER_CYAN, 15, false, rgb)
        assertTrue("Classic cyber cyan at 15% should be ruby alert", rgb[0] > 0.90f && rgb[1] < 0.25f)
        ColorMoodCatalog.evaluateBatteryPaletteRgbZeroGc(ColorMoodCatalog.BATTERY_PALETTE_CLASSIC_CYBER_CYAN, 100, false, rgb)
        assertTrue("Classic cyber cyan at 100% should be cyber cyan", rgb[0] < 0.05f && rgb[1] > 0.85f && rgb[2] > 0.95f)

        // 4. Top/Bottom Readability Scrim clamping (0%..40%)
        assertEquals(0.0f, ColorMoodCatalog.clampReadabilityScrim(-0.5f), 0.0001f)
        assertEquals(0.22f, ColorMoodCatalog.clampReadabilityScrim(0.22f), 0.0001f)
        assertEquals(0.40f, ColorMoodCatalog.clampReadabilityScrim(0.95f), 0.0001f)
        assertEquals(0.0f, ColorMoodCatalog.clampReadabilityScrim(Float.NaN), 0.0001f)
        assertEquals(0.0f, ColorMoodCatalog.clampReadabilityScrim(Float.POSITIVE_INFINITY), 0.0001f)

        // 5. Five Color Grades -> shader indices 0..4
        assertEquals(5, ColorMoodCatalog.ALL_COLOR_GRADES.size)
        val gradeIndices = ColorMoodCatalog.ALL_COLOR_GRADES.map { ColorMoodCatalog.colorGradeToShaderIndex(it) }
        assertEquals(listOf(0, 1, 2, 3, 4), gradeIndices)
    }

    @Test
    fun gateB_glslStaticAuditEightAurasTapChargeGradeAndSamplerBudget() {
        // 1. CharacterAuraFxSpec supports 8 active styles (0..7) + NONE
        assertEquals("CharacterAuraFxSpec must expose 8 active styles + NONE (9 total)", 9, CharacterAuraFxSpec.ALL_STYLES.size)
        val activeStyles = CharacterAuraFxSpec.ALL_STYLES.filter { it != CharacterAuraFxSpec.STYLE_NONE }
        assertEquals(8, activeStyles.size)
        val shaderIndices = activeStyles.map { style ->
            CharacterAuraFxSpec(auraStyle = style).shaderStyleIndex()
        }
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7), shaderIndices)
        assertEquals(-1, CharacterAuraFxSpec(auraStyle = CharacterAuraFxSpec.STYLE_NONE).shaderStyleIndex())

        // 2. CHARACTER_AURA_FX_FRAG: 0 samplers, 0 texture2D, 8 styles, dual-tone, Tap/Charge FX, loop <= 16
        val auraFrag = GlShaderLib.CHARACTER_AURA_FX_FRAG
        val samplerRegex = Regex("""uniform\s+sampler(2D|ExternalOES)\b""")
        assertEquals("CHARACTER_AURA_FX_FRAG must use 0 texture samplers", 0, samplerRegex.findAll(auraFrag).count())
        assertFalse("CHARACTER_AURA_FX_FRAG must contain 0 texture2D calls", auraFrag.contains("texture2D("))
        assertTrue("CHARACTER_AURA_FX_FRAG must declare uAuraStyle", auraFrag.contains("uniform float uAuraStyle;"))
        assertTrue("CHARACTER_AURA_FX_FRAG must declare uAuraSecondaryColor", auraFrag.contains("uniform vec3 uAuraSecondaryColor;"))
        assertTrue("CHARACTER_AURA_FX_FRAG must declare uTapFxStyle", auraFrag.contains("uniform float uTapFxStyle;"))
        assertTrue("CHARACTER_AURA_FX_FRAG must declare uChargeFxStyle", auraFrag.contains("uniform float uChargeFxStyle;"))
        for (threshold in listOf("0.5", "1.5", "2.5", "3.5", "4.5", "5.5", "6.5")) {
            assertTrue("CHARACTER_AURA_FX_FRAG must branch for uAuraStyle < $threshold", auraFrag.contains("uAuraStyle < $threshold"))
        }

        // Verify ALL for-loops across Queue 9B-1 shaders strictly <= 16 iterations
        val loopBoundRegex = Regex("""for\s*\([^;]*;[^;]*<\s*(\d+)""")
        val checkedShaders = listOf(
            "CHARACTER_AURA_FX_FRAG" to GlShaderLib.CHARACTER_AURA_FX_FRAG,
            "STAGE_VIDEO_OES_FRAG" to GlShaderLib.STAGE_VIDEO_OES_FRAG,
            "STAGE_FRAG" to GlShaderLib.STAGE_FRAG,
            "STUDIO_PROCEDURAL_BG_FRAG" to GlShaderLib.STUDIO_PROCEDURAL_BG_FRAG,
            "CHARACTER_FRAG" to GlShaderLib.CHARACTER_FRAG
        )
        for ((shaderName, src) in checkedShaders) {
            for (match in loopBoundRegex.findAll(src)) {
                val bound = match.groupValues[1].toInt()
                assertTrue("$shaderName loop bound $bound exceeds GLSL budget <= 16", bound <= 16)
            }
        }

        // 3. STAGE_VIDEO_OES_FRAG keeps #extension on Line 1 + 1 sampler + scrim/grade uniforms
        val videoFirstLine = GlShaderLib.STAGE_VIDEO_OES_FRAG.trimStart().lineSequence().first().trim()
        assertEquals(
            "#extension GL_OES_EGL_image_external : require MUST stay Line 1 of STAGE_VIDEO_OES_FRAG",
            "#extension GL_OES_EGL_image_external : require",
            videoFirstLine
        )
        assertEquals("STAGE_VIDEO_OES_FRAG must have exactly 1 sampler", 1, samplerRegex.findAll(GlShaderLib.STAGE_VIDEO_OES_FRAG).count())
        assertTrue(GlShaderLib.STAGE_VIDEO_OES_FRAG.contains("uniform float uReadabilityScrim;"))
        assertTrue(GlShaderLib.STAGE_VIDEO_OES_FRAG.contains("uniform float uColorGradeMode;"))

        // 4. STAGE_FRAG (2 samplers), STUDIO_PROCEDURAL_BG_FRAG (0 samplers), CHARACTER_FRAG (1 sampler)
        assertEquals("STAGE_FRAG must stay at 2 samplers", 2, samplerRegex.findAll(GlShaderLib.STAGE_FRAG).count())
        assertTrue(GlShaderLib.STAGE_FRAG.contains("uniform float uReadabilityScrim;"))
        assertTrue(GlShaderLib.STAGE_FRAG.contains("uniform float uColorGradeMode;"))
        assertEquals("STUDIO_PROCEDURAL_BG_FRAG must stay at 0 samplers", 0, samplerRegex.findAll(GlShaderLib.STUDIO_PROCEDURAL_BG_FRAG).count())
        assertTrue(GlShaderLib.STUDIO_PROCEDURAL_BG_FRAG.contains("uniform float uReadabilityScrim;"))
        assertTrue(GlShaderLib.STUDIO_PROCEDURAL_BG_FRAG.contains("uniform float uColorGradeMode;"))
        assertTrue("CHARACTER_FRAG must stay <= 7 samplers", samplerRegex.findAll(GlShaderLib.CHARACTER_FRAG).count() <= 7)
        assertTrue(GlShaderLib.CHARACTER_FRAG.contains("uniform float uTapFxStyle;"))
        assertTrue(GlShaderLib.CHARACTER_FRAG.contains("uniform float uChargeFxStyle;"))

        // 5. ModularStageRenderer global sampler budget <= 8 (0 GL_TEXTURE8) + Queue 9B-1 wiring
        val rendererSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/ModularStageRenderer.kt").readText(Charsets.UTF_8)
        assertFalse("ModularStageRenderer MUST NOT use GL_TEXTURE8 (global <= 8 samplers)", rendererSrc.contains("GL_TEXTURE8"))
        assertTrue("ModularStageRenderer must wire DepthClockTypographyRenderer", rendererSrc.contains("DepthClockTypographyRenderer"))
        assertTrue("ModularStageRenderer must wire TriggerOnlyVideoStateMachine", rendererSrc.contains("TriggerOnlyVideoStateMachine"))
        assertTrue("ModularStageRenderer must compute OLED micro-shift", rendererSrc.contains("computeOledMicroShiftPx"))
    }

    @Test
    fun gateC_depthClockFontsOledShiftGyroReduceMotionThermalAndTriggerVideoFsm() {
        // 1. Five Depth Clock font styles + 12h/24h formatting
        assertEquals(5, VisualVarietyCore.ALL_CLOCK_FONT_STYLES.size)
        assertEquals(VisualVarietyCore.CLOCK_FONT_TECH_MONO, VisualVarietyCore.normalizeClockFontStyle("unknown"))
        assertEquals(VisualVarietyCore.CLOCK_FONT_VERTICAL_SIDE, VisualVarietyCore.normalizeClockFontStyle("VERTICAL_SIDE"))

        assertEquals("00:05", VisualVarietyCore.formatClockDigits(0, 5, is24Hour = true))
        assertEquals("", VisualVarietyCore.formatClockAmPmSuffix(0, is24Hour = true))
        assertEquals("12:05", VisualVarietyCore.formatClockDigits(0, 5, is24Hour = false))
        assertEquals("AM", VisualVarietyCore.formatClockAmPmSuffix(0, is24Hour = false))
        assertEquals("12:30", VisualVarietyCore.formatClockDigits(12, 30, is24Hour = false))
        assertEquals("PM", VisualVarietyCore.formatClockAmPmSuffix(12, is24Hour = false))
        assertEquals("13:05", VisualVarietyCore.formatClockDigits(13, 5, is24Hour = true))
        assertEquals("1:05", VisualVarietyCore.formatClockDigits(13, 5, is24Hour = false))
        assertEquals("PM", VisualVarietyCore.formatClockAmPmSuffix(13, is24Hour = false))

        // 2. OLED Burn-In Micro-Shift strictly bounded [-2f, +2f] px over 24 hours
        val shift = FloatArray(2)
        val seenPositions = HashSet<String>()
        for (min in 0..1440 step 6) {
            VisualVarietyCore.computeOledMicroShiftPx(min * 60_000L, shift)
            assertTrue("OLED shift X out of [-2, +2]: ${shift[0]}", shift[0] in -2f..2f)
            assertTrue("OLED shift Y out of [-2, +2]: ${shift[1]}", shift[1] in -2f..2f)
            seenPositions.add("${shift[0]},${shift[1]}")
        }
        assertTrue("OLED shift must cycle through multiple pixel positions over time", seenPositions.size >= 8)

        // 3. Gyro Depth Presets + invertGyro + Android Reduce Motion (scale == 0f)
        assertEquals(4, VisualVarietyCore.ALL_GYRO_PRESETS.size)
        val gyroOut = FloatArray(2)
        VisualVarietyCore.resolveEffectiveGyroZeroGc(0.8f, -0.5f, VisualVarietyCore.GYRO_PRESET_OFF, false, 1f, gyroOut)
        assertEquals(0f, gyroOut[0], 0.0001f)
        assertEquals(0f, gyroOut[1], 0.0001f)

        VisualVarietyCore.resolveEffectiveGyroZeroGc(0.8f, -0.5f, VisualVarietyCore.GYRO_PRESET_SOFT, false, 1f, gyroOut)
        val softX = gyroOut[0]
        VisualVarietyCore.resolveEffectiveGyroZeroGc(0.8f, -0.5f, VisualVarietyCore.GYRO_PRESET_NORMAL, false, 1f, gyroOut)
        val normalX = gyroOut[0]
        VisualVarietyCore.resolveEffectiveGyroZeroGc(0.8f, -0.5f, VisualVarietyCore.GYRO_PRESET_DEEP, false, 1f, gyroOut)
        val deepX = gyroOut[0]
        assertTrue("Gyro depth must increase monotonically: soft=$softX < normal=$normalX < deep=$deepX", softX < normalX && normalX < deepX)

        // Invert sign
        VisualVarietyCore.resolveEffectiveGyroZeroGc(0.8f, -0.5f, VisualVarietyCore.GYRO_PRESET_NORMAL, true, 1f, gyroOut)
        assertEquals(-normalX, gyroOut[0], 0.0001f)

        // Reduce Motion (ANIMATOR_DURATION_SCALE == 0f) must force (0, 0) even on DEEP
        VisualVarietyCore.resolveEffectiveGyroZeroGc(0.8f, -0.5f, VisualVarietyCore.GYRO_PRESET_DEEP, false, 0f, gyroOut)
        assertEquals(0f, gyroOut[0], 0.0001f)
        assertEquals(0f, gyroOut[1], 0.0001f)

        // 4. FX Speed/Density Thermal Auto-Throttle (Thermal >= MODERATE -> LOW)
        assertEquals(3, VisualVarietyCore.ALL_FX_LEVELS.size)
        assertEquals(4, VisualVarietyCore.ALL_TAP_FX_STYLES.size)
        assertEquals(3, VisualVarietyCore.ALL_CHARGE_FX_STYLES.size)
        val vividNormal = VisualVarietyCore.resolveEffectiveFxParams(VisualVarietyCore.FX_LEVEL_VIVID, thermalThrottled = false)
        assertEquals(VisualVarietyCore.FX_LEVEL_VIVID, vividNormal.effectiveLevel)
        assertFalse(vividNormal.wasThermalThrottled)
        assertEquals(12, vividNormal.maxActiveSparks)

        val vividHot = VisualVarietyCore.resolveEffectiveFxParams(VisualVarietyCore.FX_LEVEL_VIVID, thermalThrottled = true)
        assertEquals(VisualVarietyCore.FX_LEVEL_LOW, vividHot.effectiveLevel)
        assertTrue(vividHot.wasThermalThrottled)
        assertEquals(4, vividHot.maxActiveSparks)

        // 5. Trigger-Only Living Video FSM (0% idle MediaCodec lease)
        val fsm = VisualVarietyCore.TriggerOnlyVideoStateMachine()
        fsm.configure(enabled = false)
        assertEquals(VisualVarietyCore.TriggerOnlyVideoStateMachine.State.DISABLED, fsm.state)
        assertTrue(fsm.shouldHoldDecoderLease())
        assertFalse(fsm.shouldDrawPosterStage())

        fsm.configure(enabled = true, startSettled = false)
        assertTrue(fsm.onTrigger("unlock", 1_000L))
        assertEquals(VisualVarietyCore.TriggerOnlyVideoStateMachine.State.PLAYING_CYCLE, fsm.state)
        assertTrue(fsm.shouldHoldDecoderLease())

        // Video finishes 1 cycle -> signals MediaCodec release and settles onto poster frame
        assertTrue("onVideoCycleEnded must request MediaCodec release", fsm.onVideoCycleEnded())
        assertEquals(VisualVarietyCore.TriggerOnlyVideoStateMachine.State.SETTLING_TO_POSTER, fsm.state)
        assertFalse("SETTLING_TO_POSTER must NOT hold MediaCodec lease", fsm.shouldHoldDecoderLease())
        assertTrue(fsm.shouldDrawPosterStage())

        repeat(5) { idx -> fsm.step(0.1f, 2_000L + idx * 100L) }
        assertEquals(VisualVarietyCore.TriggerOnlyVideoStateMachine.State.IDLE_SETTLED, fsm.state)
        assertEquals(1f, fsm.settleProgress, 0.001f)
        assertFalse("IDLE_SETTLED must guarantee 0% MediaCodec decode lease", fsm.shouldHoldDecoderLease())
        assertTrue(fsm.shouldDrawPosterStage())

        // Charger connect wakes cleanly for 1 fresh cycle
        assertTrue(fsm.onTrigger("charger_connected", 10_000L))
        assertEquals(VisualVarietyCore.TriggerOnlyVideoStateMachine.State.PLAYING_CYCLE, fsm.state)
        assertTrue(fsm.shouldHoldDecoderLease())

        // Safety timeout protects against looping/long clips exceeding MAX_CYCLE_SAFETY_MS
        val timedOutRelease = fsm.step(0.05f, 10_000L + VisualVarietyCore.TriggerOnlyVideoStateMachine.MAX_CYCLE_SAFETY_MS + 100L)
        assertTrue("Safety cycle timeout must release MediaCodec lease", timedOutRelease)
        assertEquals(VisualVarietyCore.TriggerOnlyVideoStateMachine.State.SETTLING_TO_POSTER, fsm.state)

        // Hidden wallpaper immediately settles
        fsm.onTrigger("unlock", 40_000L)
        fsm.onHidden()
        assertEquals(VisualVarietyCore.TriggerOnlyVideoStateMachine.State.IDLE_SETTLED, fsm.state)
        assertFalse(fsm.shouldHoldDecoderLease())
    }

    @Test
    fun gateD_localOnlyPrivacyOfflineManifestEnThParityR8AndVersionV372() {
        // 1. All 16 new Queue 9B-1 Local-Only prefs MUST be excluded in FirestoreVaultSchema
        val expectedLocalKeys = listOf(
            WallpaperPrefs.KEY_COLOR_MOOD_PRESET_ID,
            WallpaperPrefs.KEY_CUSTOM_ACCENT_PRIMARY_HEX,
            WallpaperPrefs.KEY_CUSTOM_ACCENT_SECONDARY_HEX,
            WallpaperPrefs.KEY_BATTERY_PALETTE_ID,
            WallpaperPrefs.KEY_READABILITY_SCRIM_ALPHA,
            WallpaperPrefs.KEY_COLOR_GRADE_MODE,
            WallpaperPrefs.KEY_TAP_FX_STYLE,
            WallpaperPrefs.KEY_CHARGE_FX_STYLE,
            WallpaperPrefs.KEY_FX_DENSITY_LEVEL,
            WallpaperPrefs.KEY_GYRO_DEPTH_PRESET,
            WallpaperPrefs.KEY_GYRO_INVERT,
            WallpaperPrefs.KEY_DEPTH_CLOCK_FONT_STYLE,
            WallpaperPrefs.KEY_DEPTH_CLOCK_24H,
            WallpaperPrefs.KEY_DEPTH_CLOCK_SHOW_DATE,
            WallpaperPrefs.KEY_TRIGGER_ONLY_VIDEO_ENABLED,
            WallpaperPrefs.KEY_HAPTIC_FEEDBACK_ENABLED
        )
        assertEquals(16, expectedLocalKeys.size)
        for (key in expectedLocalKeys) {
            assertTrue(
                "Local-Only key $key MUST be registered in Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS",
                Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(key)
            )
        }

        // 2. NiraWallpaperService remains 100% offline (0 network/Firebase imports)
        val serviceSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/NiraWallpaperService.kt").readText(Charsets.UTF_8)
        for (forbidden in listOf("import java.net.", "import okhttp3.", "import retrofit2.", "import com.google.firebase.", "HttpURLConnection")) {
            assertFalse("NiraWallpaperService must remain 100% offline (found $forbidden)", serviceSrc.contains(forbidden))
        }

        // 3. AndroidManifest.xml has 0 VIBRATE, 0 GPS, 0 QUERY_ALL_PACKAGES (strip XML comments first)
        val manifestNoComments = resolveAppFile("src/main/AndroidManifest.xml")
            .readText(Charsets.UTF_8)
            .replace(Regex("<!--[\\s\\S]*?-->"), "")
        for (perm in listOf("android.permission.VIBRATE", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "QUERY_ALL_PACKAGES")) {
            assertFalse("AndroidManifest.xml MUST NOT declare $perm", manifestNoComments.contains(perm))
        }

        // 4. R8 proguard-rules.pro keeps com.nira.livewallpaper.theme.**
        val proguardSrc = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue(
            "app/proguard-rules.pro must keep com.nira.livewallpaper.theme.**",
            proguardSrc.contains("-keep class com.nira.livewallpaper.theme.** { *; }")
        )

        // 5. Exact 1:1 EN/TH strings.xml parity, 0 Thai in EN & Queue 9B-1 .kt files, 0 banned acronym
        val enFile = resolveAppFile("src/main/res/values/strings.xml")
        val thFile = resolveAppFile("src/main/res/values-th/strings.xml")
        val (enMap, enDupes) = parseStringsXml(enFile)
        val (thMap, thDupes) = parseStringsXml(thFile)
        assertTrue("EN strings.xml has duplicate keys: $enDupes", enDupes.isEmpty())
        assertTrue("TH strings.xml has duplicate keys: $thDupes", thDupes.isEmpty())
        assertEquals("EN/TH strings.xml key sets must match 1:1", enMap.keys, thMap.keys)

        val thaiRegex = Regex("[\\u0E00-\\u0E7F]")
        val bannedWordRegex = Regex("\\bDIY\\b", RegexOption.IGNORE_CASE)
        for ((k, enVal) in enMap) {
            val thVal = thMap[k]
            assertNotNull("Missing TH translation for $k", thVal)
            assertFalse("EN string $k leaked Thai characters", thaiRegex.containsMatchIn(enVal))
            assertEquals("Printf mismatch EN vs TH for $k", extractPrintfSpecifiers(enVal), extractPrintfSpecifiers(thVal!!))
            if (k.startsWith("q9b1_")) {
                assertFalse("Queue 9B-1 EN string $k must not use banned acronym", bannedWordRegex.containsMatchIn(enVal))
                assertFalse("Queue 9B-1 TH string $k must not use banned acronym", bannedWordRegex.containsMatchIn(thVal))
            }
        }
        val q9b1Keys = enMap.keys.filter { it.startsWith("q9b1_") }
        assertTrue("Expected at least 50 Queue 9B-1 string resources (found ${q9b1Keys.size})", q9b1Keys.size >= 50)

        // 6. Version Alignment (forward-compatible >= V3.7.2 / VC 38 + Bundled V3.7.1 migration preserved)
        val gradleSrc = resolveAppFile("build.gradle.kts").readText(Charsets.UTF_8)
        val vcMatch = Regex("versionCode\\s*=\\s*(\\d+)").find(gradleSrc)
        assertNotNull("app/build.gradle.kts must declare versionCode", vcMatch)
        assertTrue("app/build.gradle.kts versionCode must be >= 38", vcMatch!!.groupValues[1].toInt() >= 38)
        assertTrue("app/build.gradle.kts must declare valid SemVer versionName", Regex("versionName\\s*=\\s*\"\\d+\\.\\d+\\.\\d+\"").containsMatchIn(gradleSrc))

        val mainActSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/MainActivity.kt").readText(Charsets.UTF_8)
        val dispMatch = Regex("APP_VERSION_DISPLAY\\s*=\\s*\"V\\d+\\.\\d+\\.\\d+ \\(VC (\\d+)\\)\"").find(mainActSrc)
        assertNotNull("MainActivity must declare APP_VERSION_DISPLAY", dispMatch)
        assertTrue("MainActivity APP_VERSION_DISPLAY VC must be >= 38", dispMatch!!.groupValues[1].toInt() >= 38)

        val prefsSrc = resolveAppFile("src/main/java/com/nira/livewallpaper/WallpaperPrefs.kt").readText(Charsets.UTF_8)
        assertTrue(
            "WallpaperPrefs must declare DEFAULT_PATCH_VERSION Bundled V3.x.y",
            Regex("DEFAULT_PATCH_VERSION\\s*=\\s*\"Bundled V\\d+\\.\\d+\\.\\d+\"").containsMatchIn(prefsSrc)
        )
        assertTrue("WallpaperPrefs must migrate Bundled V3.7.1", prefsSrc.contains("\"Bundled V3.7.1\""))

        // 7. Zero bundled .mp4 under app/src/main/assets/
        val assetsDir = resolveAppDir("src/main/assets")
        val bundledMp4s = if (assetsDir.exists()) {
            assetsDir.walkTopDown().filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }.toList()
        } else {
            emptyList()
        }
        assertTrue("Must ship 0 bundled .mp4 under app/src/main/assets/ (found $bundledMp4s)", bundledMp4s.isEmpty())

        // 8. Queue 9B-1 Kotlin files: 0 Thai chars, 0 TODO/FIXME, mandatory EOF_VERIFIED footers
        val q9b1KotlinFiles = listOf(
            "src/main/java/com/nira/livewallpaper/theme/ColorMoodCatalog.kt",
            "src/main/java/com/nira/livewallpaper/theme/VisualVarietyCore.kt",
            "src/main/java/com/nira/livewallpaper/theme/DepthClockTypographyRenderer.kt",
            "src/main/java/com/nira/livewallpaper/ui/NiraHapticHelper.kt",
            "src/main/java/com/nira/livewallpaper/ui/VisualVarietyUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/CharacterAuraFxUiBinder.kt",
            "src/main/java/com/nira/livewallpaper/ui/ProfileSettingsV2UiBinder.kt"
        )
        val todoRegex = Regex("\\b(TODO|FIXME)\\b")
        for (rel in q9b1KotlinFiles) {
            val f = resolveAppFile(rel)
            val txt = f.readText(Charsets.UTF_8)
            assertFalse("$rel must contain 0 Thai characters", thaiRegex.containsMatchIn(txt))
            assertFalse("$rel must contain 0 TODO/FIXME markers", todoRegex.containsMatchIn(txt))
            assertFalse("$rel must not contain banned acronym", bannedWordRegex.containsMatchIn(txt))
            val lastNonEmptyLine = txt.lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
            assertEquals("Missing EOF_VERIFIED marker in $rel", "// EOF_VERIFIED: ${f.name}", lastNonEmptyLine)
        }
    }
}
// EOF_VERIFIED: Queue9B1VisualVarietyTest.kt
