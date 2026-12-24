package com.nira.livewallpaper

import org.json.JSONObject
import java.util.Locale

/**
 * Queue 4B 6-Layer Mixer Specification & Strict Layer-1 Video Invariant Guard (V3.5.9 / VC 30).
 *
 * Enforces NIRA's 6-Layer Local-Only Studio Composition Contract:
 * - Layer 1   : Background (`STATIC_PHOTO` | `PROCEDURAL_GLSL` | `VIDEO_LOOP` — strictly MAX 1 video layer at Layer 1)
 * - Layer 1.5 : Depth Clock (on/off + mode `SMART_FIT` | `DEPTH_CLOCK` + Y offset)
 * - Layer 2   : Aura Pedestal (on/off + intensity `0.0..1.5`)
 * - Layer 3   : Subject (`NONE` | `CUSTOM_CUTOUT` | `CHARACTER_25D` + characterId)
 * - Layer 3.5 : Weather / Foreground FX (on/off)
 * - Layer 4   : HUD / Bottom Energy Bar (on/off)
 *
 * Pure-JVM testable JSON persistence inside `nira_vault/custom_studio/<customId>/theme_set.json`
 * (100% Local-Only, Tier B Protected, Zero Cloud Sync).
 */
object StudioLayerMixerSpec {

    const val SCHEMA_VERSION = 1
    const val MAX_VIDEO_LAYERS = 1

    // Layer 1 Background modes (Video is strictly restricted to Layer 1)
    const val BG_STATIC_PHOTO = "STATIC_PHOTO"
    const val BG_PROCEDURAL_GLSL = "PROCEDURAL_GLSL"
    const val BG_VIDEO_LOOP = "VIDEO_LOOP"

    // Layer 3 Subject modes
    const val SUBJECT_NONE = "NONE"
    const val SUBJECT_CUSTOM_CUTOUT = "CUSTOM_CUTOUT"
    const val SUBJECT_CHARACTER_25D = "CHARACTER_25D"

    // Video Loop modes
    const val LOOP_STANDARD = "STANDARD"
    const val LOOP_CROSSFADE = "CROSSFADE"
    const val LOOP_PING_PONG = "PING_PONG"

    const val MIN_PLAYBACK_SPEED = 0.50f
    const val MAX_PLAYBACK_SPEED = 1.25f
    const val MIN_PEDESTAL_INTENSITY = 0.0f
    const val MAX_PEDESTAL_INTENSITY = 1.50f
    const val MIN_CROSSFADE_MS = 250
    const val MAX_CROSSFADE_MS = 1000
    const val DEFAULT_CROSSFADE_MS = 500
    const val MIN_TRIM_DURATION_MS = 5_000L
    const val MAX_TRIM_DURATION_MS = 15_000L
    const val MAX_VIDEO_WIDTH = 1080
    const val MAX_VIDEO_HEIGHT = 1920
    const val MAX_VIDEO_FPS = 30

    data class VideoLayerConfig(
        val trimStartMs: Long = 0L,
        val trimEndMs: Long = 10_000L,
        val playbackSpeed: Float = 1.0f,
        val loopMode: String = LOOP_STANDARD,
        val crossfadeMs: Int = DEFAULT_CROSSFADE_MS,
        val audioRemoved: Boolean = true,
        val targetWidth: Int = MAX_VIDEO_WIDTH,
        val targetHeight: Int = MAX_VIDEO_HEIGHT,
        val targetFps: Int = MAX_VIDEO_FPS
    ) {
        fun sanitized(): VideoLayerConfig {
            val safeStart = trimStartMs.coerceAtLeast(0L)
            val rawDur = (trimEndMs - safeStart).coerceAtLeast(1_000L)
            val clampedDur = rawDur.coerceIn(1_000L, MAX_TRIM_DURATION_MS)
            val safeEnd = safeStart + clampedDur
            val safeW = targetWidth.coerceIn(360, MAX_VIDEO_WIDTH)
            val safeH = targetHeight.coerceIn(640, MAX_VIDEO_HEIGHT)
            return VideoLayerConfig(
                trimStartMs = safeStart,
                trimEndMs = safeEnd,
                playbackSpeed = clampPlaybackSpeed(playbackSpeed),
                loopMode = normalizeLoopMode(loopMode),
                crossfadeMs = crossfadeMs.coerceIn(MIN_CROSSFADE_MS, MAX_CROSSFADE_MS),
                audioRemoved = true,
                targetWidth = safeW,
                targetHeight = safeH,
                targetFps = targetFps.coerceIn(15, MAX_VIDEO_FPS)
            )
        }

        val durationMs: Long
            get() = (trimEndMs - trimStartMs).coerceAtLeast(0L)

        fun toJsonObject(): JSONObject {
            val clean = sanitized()
            val obj = JSONObject()
            obj.put("trimStartMs", clean.trimStartMs)
            obj.put("trimEndMs", clean.trimEndMs)
            obj.put("playbackSpeed", clean.playbackSpeed.toDouble())
            obj.put("loopMode", clean.loopMode)
            obj.put("crossfadeMs", clean.crossfadeMs)
            obj.put("audioRemoved", true)
            obj.put("targetWidth", clean.targetWidth)
            obj.put("targetHeight", clean.targetHeight)
            obj.put("targetFps", clean.targetFps)
            return obj
        }

        companion object {
            fun fromJsonObject(obj: JSONObject?): VideoLayerConfig? {
                if (obj == null) return null
                return VideoLayerConfig(
                    trimStartMs = obj.optLong("trimStartMs", 0L),
                    trimEndMs = obj.optLong("trimEndMs", 10_000L),
                    playbackSpeed = obj.optDouble("playbackSpeed", 1.0).toFloat(),
                    loopMode = obj.optString("loopMode", LOOP_STANDARD),
                    crossfadeMs = obj.optInt("crossfadeMs", DEFAULT_CROSSFADE_MS),
                    audioRemoved = true,
                    targetWidth = obj.optInt("targetWidth", MAX_VIDEO_WIDTH),
                    targetHeight = obj.optInt("targetHeight", MAX_VIDEO_HEIGHT),
                    targetFps = obj.optInt("targetFps", MAX_VIDEO_FPS)
                ).sanitized()
            }
        }
    }

    data class MixerState(
        // Layer 1: Background (strictly max 1 video layer allowed, exclusively at Layer 1)
        val backgroundType: String = BG_STATIC_PHOTO,
        val proceduralPresetId: String = StudioProceduralGlslGenerator.PRESET_CYBER_GRID,
        val proceduralSeed: Long = StudioProceduralGlslGenerator.DEFAULT_SEED,
        val proceduralFilterId: String = StudioProceduralGlslGenerator.FILTER_NONE,
        val videoConfig: VideoLayerConfig? = null,
        // Layer 1.5: Depth Clock
        val depthClockEnabled: Boolean = true,
        val depthClockMode: String = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
        val depthClockYPct: Float = 0.16f,
        // Layer 2: Aura Pedestal
        val auraPedestalEnabled: Boolean = false,
        val auraPedestalIntensity: Float = 1.0f,
        // Layer 3: Subject (Custom Cutout or 2.5D Character)
        val subjectMode: String = SUBJECT_NONE,
        val characterId: String = WallpaperPrefs.DEFAULT_CHARACTER_ID,
        val characterAuraFxEnabled: Boolean = true,
        // Layer 3.5: Weather / Foreground FX
        val weatherFxEnabled: Boolean = false,
        // Layer 4: HUD / Bottom Energy Bar
        val hudEnergyBarEnabled: Boolean = true
    ) {
        fun videoLayerCount(): Int {
            return if (normalizeBackgroundType(backgroundType) == BG_VIDEO_LOOP) 1 else 0
        }

        fun hasVideoBackground(): Boolean = videoLayerCount() == 1

        fun hasProceduralBackground(): Boolean = normalizeBackgroundType(backgroundType) == BG_PROCEDURAL_GLSL

        fun sanitized(): MixerState {
            val safeBg = normalizeBackgroundType(backgroundType)
            val safeSubject = normalizeSubjectMode(subjectMode)
            val safeCharId = characterId.trim().ifEmpty { WallpaperPrefs.DEFAULT_CHARACTER_ID }
            val safeVideo = if (safeBg == BG_VIDEO_LOOP) {
                (videoConfig ?: VideoLayerConfig()).sanitized()
            } else {
                null
            }
            val safeClockYPct = if (depthClockYPct.isFinite()) {
                depthClockYPct.coerceIn(0.10f, 0.28f)
            } else {
                0.16f
            }
            return MixerState(
                backgroundType = safeBg,
                proceduralPresetId = StudioProceduralGlslGenerator.normalizePresetId(proceduralPresetId),
                proceduralSeed = proceduralSeed,
                proceduralFilterId = StudioProceduralGlslGenerator.normalizeFilterId(proceduralFilterId),
                videoConfig = safeVideo,
                depthClockEnabled = depthClockEnabled,
                depthClockMode = ThemeSetManifest.normalizeClockMode(depthClockMode),
                depthClockYPct = safeClockYPct,
                auraPedestalEnabled = auraPedestalEnabled,
                auraPedestalIntensity = clampPedestalIntensity(auraPedestalIntensity),
                subjectMode = safeSubject,
                characterId = safeCharId,
                characterAuraFxEnabled = characterAuraFxEnabled,
                weatherFxEnabled = weatherFxEnabled,
                hudEnergyBarEnabled = hudEnergyBarEnabled
            )
        }

        fun toJsonObject(): JSONObject {
            val clean = sanitized()
            val obj = JSONObject()
            obj.put("schemaVersion", SCHEMA_VERSION)
            obj.put("maxVideoLayers", MAX_VIDEO_LAYERS)
            obj.put("videoLayerCount", clean.videoLayerCount())
            obj.put("layer1BackgroundType", clean.backgroundType)
            obj.put("proceduralPresetId", clean.proceduralPresetId)
            obj.put("proceduralSeed", clean.proceduralSeed)
            obj.put("proceduralFilterId", clean.proceduralFilterId)
            if (clean.videoConfig != null) {
                obj.put("videoConfig", clean.videoConfig.toJsonObject())
            }
            obj.put("layer15DepthClockEnabled", clean.depthClockEnabled)
            obj.put("layer15DepthClockMode", clean.depthClockMode)
            obj.put("layer15DepthClockYPct", clean.depthClockYPct.toDouble())
            obj.put("layer2AuraPedestalEnabled", clean.auraPedestalEnabled)
            obj.put("layer2AuraPedestalIntensity", clean.auraPedestalIntensity.toDouble())
            obj.put("layer3SubjectMode", clean.subjectMode)
            obj.put("layer3CharacterId", clean.characterId)
            obj.put("layer3CharacterAuraFxEnabled", clean.characterAuraFxEnabled)
            obj.put("layer35WeatherFxEnabled", clean.weatherFxEnabled)
            obj.put("layer4HudEnergyBarEnabled", clean.hudEnergyBarEnabled)
            return obj
        }

        fun summaryBadge(preferThai: Boolean): String {
            val clean = sanitized()
            val bgTag = when (clean.backgroundType) {
                BG_VIDEO_LOOP -> if (preferThai) "วิดีโอ 9:16" else "Video 9:16"
                BG_PROCEDURAL_GLSL -> if (preferThai) "GLSL 0-Sampler" else "GLSL 0-Sampler"
                else -> if (preferThai) "ภาพ 9:16" else "Photo 9:16"
            }
            val activeCount = countActiveOverlayLayers(clean)
            return if (preferThai) {
                "$bgTag • มิกซ์ $activeCount/6 เลเยอร์"
            } else {
                "$bgTag • $activeCount/6 Layers"
            }
        }
    }

    fun countActiveOverlayLayers(state: MixerState): Int {
        var count = 1 // Layer 1 background is always active
        if (state.depthClockEnabled) count++
        if (state.auraPedestalEnabled) count++
        if (state.subjectMode != SUBJECT_NONE) count++
        if (state.weatherFxEnabled) count++
        if (state.hudEnergyBarEnabled) count++
        return count
    }

    fun normalizeBackgroundType(raw: String?): String {
        return when (raw?.trim()?.uppercase(Locale.US)) {
            BG_VIDEO_LOOP -> BG_VIDEO_LOOP
            BG_PROCEDURAL_GLSL -> BG_PROCEDURAL_GLSL
            else -> BG_STATIC_PHOTO
        }
    }

    fun normalizeSubjectMode(raw: String?): String {
        return when (raw?.trim()?.uppercase(Locale.US)) {
            SUBJECT_CUSTOM_CUTOUT -> SUBJECT_CUSTOM_CUTOUT
            SUBJECT_CHARACTER_25D -> SUBJECT_CHARACTER_25D
            else -> SUBJECT_NONE
        }
    }

    fun normalizeLoopMode(raw: String?): String {
        return when (raw?.trim()?.uppercase(Locale.US)) {
            LOOP_CROSSFADE -> LOOP_CROSSFADE
            LOOP_PING_PONG -> LOOP_PING_PONG
            else -> LOOP_STANDARD
        }
    }

    fun clampPlaybackSpeed(speed: Float): Float {
        if (!speed.isFinite()) return 1.0f
        return speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
    }

    fun clampPedestalIntensity(intensity: Float): Float {
        if (!intensity.isFinite()) return 1.0f
        return intensity.coerceIn(MIN_PEDESTAL_INTENSITY, MAX_PEDESTAL_INTENSITY)
    }

    fun defaultForPhotoPack(hasCutout: Boolean): MixerState {
        return MixerState(
            backgroundType = BG_STATIC_PHOTO,
            depthClockEnabled = true,
            depthClockMode = if (hasCutout) ThemeSetManifest.CLOCK_MODE_DEPTH_CLOCK else ThemeSetManifest.CLOCK_MODE_SMART_FIT,
            auraPedestalEnabled = false,
            auraPedestalIntensity = 0.85f,
            subjectMode = if (hasCutout) SUBJECT_CUSTOM_CUTOUT else SUBJECT_NONE,
            weatherFxEnabled = false,
            hudEnergyBarEnabled = true
        ).sanitized()
    }

    fun defaultForVideoPack(videoConfig: VideoLayerConfig): MixerState {
        return MixerState(
            backgroundType = BG_VIDEO_LOOP,
            videoConfig = videoConfig.sanitized(),
            depthClockEnabled = true,
            depthClockMode = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
            auraPedestalEnabled = false,
            auraPedestalIntensity = 0.85f,
            subjectMode = SUBJECT_NONE,
            weatherFxEnabled = false,
            hudEnergyBarEnabled = true
        ).sanitized()
    }

    fun defaultForProceduralPack(
        presetId: String = StudioProceduralGlslGenerator.PRESET_CYBER_GRID,
        seed: Long = StudioProceduralGlslGenerator.DEFAULT_SEED,
        filterId: String = StudioProceduralGlslGenerator.FILTER_NONE
    ): MixerState {
        return MixerState(
            backgroundType = BG_PROCEDURAL_GLSL,
            proceduralPresetId = StudioProceduralGlslGenerator.normalizePresetId(presetId),
            proceduralSeed = seed,
            proceduralFilterId = StudioProceduralGlslGenerator.normalizeFilterId(filterId),
            depthClockEnabled = true,
            depthClockMode = ThemeSetManifest.CLOCK_MODE_SMART_FIT,
            auraPedestalEnabled = true,
            auraPedestalIntensity = 0.85f,
            subjectMode = SUBJECT_NONE,
            weatherFxEnabled = false,
            hudEnergyBarEnabled = true
        ).sanitized()
    }

    fun fromJsonObject(obj: JSONObject?, fallback: MixerState): MixerState {
        if (obj == null) return fallback.sanitized()
        val rawBg = obj.optString("layer1BackgroundType", fallback.backgroundType)
        val rawSubject = obj.optString("layer3SubjectMode", fallback.subjectMode)
        val rawVideoObj = obj.optJSONObject("videoConfig")
        return MixerState(
            backgroundType = rawBg,
            proceduralPresetId = obj.optString("proceduralPresetId", fallback.proceduralPresetId),
            proceduralSeed = obj.optLong("proceduralSeed", fallback.proceduralSeed),
            proceduralFilterId = obj.optString("proceduralFilterId", fallback.proceduralFilterId),
            videoConfig = VideoLayerConfig.fromJsonObject(rawVideoObj) ?: fallback.videoConfig,
            depthClockEnabled = obj.optBoolean("layer15DepthClockEnabled", fallback.depthClockEnabled),
            depthClockMode = obj.optString("layer15DepthClockMode", fallback.depthClockMode),
            depthClockYPct = obj.optDouble("layer15DepthClockYPct", fallback.depthClockYPct.toDouble()).toFloat(),
            auraPedestalEnabled = obj.optBoolean("layer2AuraPedestalEnabled", fallback.auraPedestalEnabled),
            auraPedestalIntensity = obj.optDouble("layer2AuraPedestalIntensity", fallback.auraPedestalIntensity.toDouble()).toFloat(),
            subjectMode = rawSubject,
            characterId = obj.optString("layer3CharacterId", fallback.characterId),
            characterAuraFxEnabled = obj.optBoolean("layer3CharacterAuraFxEnabled", fallback.characterAuraFxEnabled),
            weatherFxEnabled = obj.optBoolean("layer35WeatherFxEnabled", fallback.weatherFxEnabled),
            hudEnergyBarEnabled = obj.optBoolean("layer4HudEnergyBarEnabled", fallback.hudEnergyBarEnabled)
        ).sanitized()
    }

    /**
     * Validates that a mixer JSON payload strictly respects the max-1-video-at-Layer-1 invariant
     * (never permits video layers on Layers 1.5, 2, 3, 3.5, or 4).
     */
    fun validateLayer1OnlyVideoInvariant(state: MixerState): Boolean {
        val clean = state.sanitized()
        if (clean.videoLayerCount() > MAX_VIDEO_LAYERS) return false
        if (clean.backgroundType != BG_VIDEO_LOOP && clean.videoConfig != null) return false
        if (clean.backgroundType == BG_VIDEO_LOOP && clean.videoConfig?.audioRemoved != true) return false
        val sub = clean.subjectMode
        return sub == SUBJECT_NONE || sub == SUBJECT_CUSTOM_CUTOUT || sub == SUBJECT_CHARACTER_25D
    }
}
// EOF_VERIFIED: StudioLayerMixerSpec.kt
