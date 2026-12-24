package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Queue 5 (V3.6.0 / VC 31) Modular Independent Character Profile combining identity,
 * Per-Character Aura/FX ownership (`CharacterAuraFxSpec`), and `25d_rig_9part` motion config.
 */
data class ModularCharacterProfile(
    val characterId: String,
    val displayName: String,
    val subtitleEn: String,
    val subtitleTh: String,
    val isBuiltIn: Boolean,
    val defaultAuraFx: CharacterAuraFxSpec,
    val rig9PartSpec: CharacterRig9PartSpec
) {
    fun subtitle(preferThai: Boolean): String = if (preferThai) subtitleTh else subtitleEn
}

/**
 * Queue 5 (V3.6.0 / VC 31) Pure Additive Modular Character Registry.
 *
 * - Ships 3 distinct built-in character profiles mapped cleanly to canonical NIRA 01 skins:
 *     1. `nira_01_tactical`  -> TRIPLE_RING_CYBER | Cyber Cyan (#00E5FF)
 *     2. `nira_01_bodysuit`  -> ORBIT_HALO        | Neon Violet (#A855F7)
 *     3. `nira_01_casual`    -> PULSE_HEX         | Emerald Teal (#2DD4BF)
 * - Supports external `nira_vault/characters/<charId>/character.json` overlays with strict
 *   canonical path confinement, characterId allowlist validation, and file size cap (<= 256 KB).
 * - Isolates per-character Local-Only user overrides in a clean JSON map (excluded from Cloud Firestore).
 * - 100% Pure-JVM testable via `File`-based overloads; 0 network calls; 0 locked-module edits.
 */
object ModularCharacterRegistry {

    const val CHAR_TACTICAL = CharacterRegistry.SKIN_TACTICAL
    const val CHAR_BODYSUIT = CharacterRegistry.SKIN_BODYSUIT
    const val CHAR_CASUAL = CharacterRegistry.SKIN_CASUAL
    const val LEGACY_ALIAS_NIRA_01 = WallpaperPrefs.FALLBACK_CHARACTER_ID

    const val MAX_CHARACTER_JSON_BYTES = 262_144L
    private const val VAULT_DIR_NAME = "nira_vault"
    private const val CHARACTERS_SUBDIR = "characters"
    private const val CHARACTER_MANIFEST_FILE = "character.json"

    private val VALID_CHARACTER_ID_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$")

    val BUILT_IN_PROFILES: List<ModularCharacterProfile> = listOf(
        ModularCharacterProfile(
            characterId = CHAR_TACTICAL,
            displayName = "Tactical Shorts",
            subtitleEn = "Triple Ring Cyber • Cyber Cyan Signature",
            subtitleTh = "วงแหวนไซเบอร์ 3 ชั้น • ซิกเนเจอร์สีฟ้าไซเบอร์",
            isBuiltIn = true,
            defaultAuraFx = CharacterAuraFxSpec(
                auraStyle = CharacterAuraFxSpec.STYLE_TRIPLE_RING_CYBER,
                anchorOffsetX = 0.00f,
                anchorOffsetY = 0.00f,
                tilt = 0.305f,
                radiusScale = 1.00f,
                fxIntensity = 1.00f,
                sparkDensity = 0.85f,
                colorMode = CharacterAuraFxSpec.COLOR_CHARACTER_SIGNATURE,
                signatureColorHex = "#00E5FF",
                tapPulseGain = 1.10f,
                chargeBoostGain = 1.25f,
                unlockWaveGain = 1.00f
            ).sanitized(),
            rig9PartSpec = CharacterRig9PartSpec.defaultSpec().copy(
                globalMotionScale = 1.00f,
                hair = RigPartMotionConfig(CharacterRig9PartSpec.PART_HAIR, 0.0110f, 0.0035f, 0.85f, 1.25f, 44.0f, 7.2f)
            ).sanitized()
        ),
        ModularCharacterProfile(
            characterId = CHAR_BODYSUIT,
            displayName = "Cyber Bodysuit",
            subtitleEn = "Orbit Halo • Neon Violet Signature",
            subtitleTh = "วงโคจรฮาโล • ซิกเนเจอร์สีม่วงนีออน",
            isBuiltIn = true,
            defaultAuraFx = CharacterAuraFxSpec(
                auraStyle = CharacterAuraFxSpec.STYLE_ORBIT_HALO,
                anchorOffsetX = 0.00f,
                anchorOffsetY = -0.01f,
                tilt = 0.360f,
                radiusScale = 1.08f,
                fxIntensity = 1.15f,
                sparkDensity = 0.95f,
                colorMode = CharacterAuraFxSpec.COLOR_CHARACTER_SIGNATURE,
                signatureColorHex = "#A855F7",
                tapPulseGain = 1.25f,
                chargeBoostGain = 1.35f,
                unlockWaveGain = 1.20f
            ).sanitized(),
            rig9PartSpec = CharacterRig9PartSpec.defaultSpec().copy(
                globalMotionScale = 1.12f,
                hair = RigPartMotionConfig(CharacterRig9PartSpec.PART_HAIR, 0.0135f, 0.0040f, 0.92f, 1.32f, 48.0f, 7.6f),
                torso = RigPartMotionConfig(CharacterRig9PartSpec.PART_TORSO, 0.0035f, 0.0050f, 1.08f, 0.82f, 62.0f, 10.4f)
            ).sanitized()
        ),
        ModularCharacterProfile(
            characterId = CHAR_CASUAL,
            displayName = "Casual Cyber",
            subtitleEn = "Pulse Hex • Emerald Teal Signature",
            subtitleTh = "พัลส์หกเหลี่ยม • ซิกเนเจอร์สีเขียวมรกต",
            isBuiltIn = true,
            defaultAuraFx = CharacterAuraFxSpec(
                auraStyle = CharacterAuraFxSpec.STYLE_PULSE_HEX,
                anchorOffsetX = 0.00f,
                anchorOffsetY = 0.01f,
                tilt = 0.280f,
                radiusScale = 0.96f,
                fxIntensity = 0.92f,
                sparkDensity = 0.70f,
                colorMode = CharacterAuraFxSpec.COLOR_CHARACTER_SIGNATURE,
                signatureColorHex = "#2DD4BF",
                tapPulseGain = 0.95f,
                chargeBoostGain = 1.10f,
                unlockWaveGain = 1.15f
            ).sanitized(),
            rig9PartSpec = CharacterRig9PartSpec.defaultSpec().copy(
                globalMotionScale = 0.92f,
                hair = RigPartMotionConfig(CharacterRig9PartSpec.PART_HAIR, 0.0095f, 0.0030f, 0.78f, 1.10f, 40.0f, 7.8f),
                leftArm = RigPartMotionConfig(CharacterRig9PartSpec.PART_LEFT_ARM, 0.0070f, 0.0030f, 0.80f, 0.88f, 46.0f, 8.2f),
                rightArm = RigPartMotionConfig(CharacterRig9PartSpec.PART_RIGHT_ARM, 0.0070f, 0.0030f, 0.80f, 0.88f, 46.0f, 8.2f)
            ).sanitized()
        )
    )

    fun isValidCharacterId(rawId: String?): Boolean {
        if (rawId.isNullOrBlank()) return false
        if (rawId.contains("..") || rawId.contains('/') || rawId.contains('\\') || rawId.indexOf('\u0000') >= 0) {
            return false
        }
        return VALID_CHARACTER_ID_REGEX.matches(rawId)
    }

    fun normalizeCharacterKey(rawId: String?): String {
        val trimmed = rawId?.trim().orEmpty()
        if (trimmed.equals(LEGACY_ALIAS_NIRA_01, ignoreCase = true)) return CHAR_TACTICAL
        return if (isValidCharacterId(trimmed)) trimmed.lowercase(Locale.US) else CHAR_TACTICAL
    }

    fun getBuiltInProfile(characterId: String?): ModularCharacterProfile? {
        val norm = normalizeCharacterKey(characterId)
        return BUILT_IN_PROFILES.firstOrNull { it.characterId.equals(norm, ignoreCase = true) }
    }

    fun getDefaultProfile(): ModularCharacterProfile = BUILT_IN_PROFILES.first()

    /**
     * Strictly resolves `vaultRoot/characters/<charId>/character.json` with canonical path confinement
     * and file size validation (<= 256 KB). Rejects traversal (`..`), path separators, or symlinks escaping root.
     */
    fun resolveConfinedCharacterJsonFile(vaultRoot: File, characterId: String): File? {
        if (!isValidCharacterId(characterId)) return null
        return try {
            val charsDir = File(vaultRoot, CHARACTERS_SUBDIR)
            val rootCanonical = charsDir.canonicalPath
            val candidate = File(File(charsDir, characterId), CHARACTER_MANIFEST_FILE)
            val candCanonical = candidate.canonicalPath
            val expectedPrefix = if (rootCanonical.endsWith(File.separator)) rootCanonical else rootCanonical + File.separator
            if (!candCanonical.startsWith(expectedPrefix)) return null
            if (!candidate.isFile) return null
            val len = candidate.length()
            if (len <= 0L || len > MAX_CHARACTER_JSON_BYTES) return null
            candidate
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Pure-JVM profile loader that overlays external `nira_vault/characters/<charId>/character.json`
     * on top of built-in defaults while maintaining 100% backwards compatibility with legacy JSONs
     * lacking `auraFx` or `rig9Part` blocks.
     */
    fun loadProfileFromVault(vaultRoot: File, characterId: String): ModularCharacterProfile {
        val safeId = if (isValidCharacterId(characterId)) characterId.trim() else CHAR_TACTICAL
        val builtIn = getBuiltInProfile(safeId)
        val fallbackBase = builtIn ?: ModularCharacterProfile(
            characterId = safeId,
            displayName = safeId,
            subtitleEn = "Custom Vault Character Pack",
            subtitleTh = "แพ็กตัวละครใน Vault",
            isBuiltIn = false,
            defaultAuraFx = getDefaultProfile().defaultAuraFx,
            rig9PartSpec = CharacterRig9PartSpec.defaultSpec()
        )
        val jsonFile = resolveConfinedCharacterJsonFile(vaultRoot, safeId)
            ?: if (safeId.equals(CHAR_TACTICAL, ignoreCase = true)) {
                resolveConfinedCharacterJsonFile(vaultRoot, LEGACY_ALIAS_NIRA_01)
            } else {
                null
            }
        if (jsonFile == null) return fallbackBase
        return try {
            val raw = jsonFile.readText(Charsets.UTF_8)
            parseProfileFromJsonString(raw, fallbackBase)
        } catch (_: Throwable) {
            fallbackBase
        }
    }

    fun parseProfileFromJsonString(
        rawJson: String?,
        fallback: ModularCharacterProfile = getDefaultProfile()
    ): ModularCharacterProfile {
        if (rawJson.isNullOrBlank()) return fallback
        return try {
            val root = JSONObject(rawJson)
            val parsedName = root.optString("displayName", fallback.displayName).trim().ifEmpty { fallback.displayName }
            val parsedAura = CharacterAuraFxSpec.parseFromCharacterJson(root, fallback.defaultAuraFx)
            val parsedRig = CharacterRig9PartSpec.parseFromCharacterJson(root, fallback.rig9PartSpec)
            fallback.copy(
                displayName = if (fallback.isBuiltIn) fallback.displayName else parsedName,
                defaultAuraFx = parsedAura,
                rig9PartSpec = parsedRig
            )
        } catch (_: Throwable) {
            fallback
        }
    }

    /**
     * Pure-JVM per-character override map helpers (stored in Local-Only `WallpaperPrefs`).
     */
    fun resolveEffectiveAuraSpec(
        baseProfile: ModularCharacterProfile,
        overridesMapJson: String?
    ): Pair<CharacterAuraFxSpec, Boolean> {
        val baseSpec = baseProfile.defaultAuraFx.sanitized()
        if (overridesMapJson.isNullOrBlank()) return baseSpec to false
        return try {
            val root = JSONObject(overridesMapJson)
            val key = normalizeCharacterKey(baseProfile.characterId)
            val entry = root.optJSONObject(key) ?: return baseSpec to false
            CharacterAuraFxSpec.fromJsonObject(entry, baseSpec) to true
        } catch (_: Throwable) {
            baseSpec to false
        }
    }

    fun putOverrideInJson(
        existingOverridesMapJson: String?,
        characterId: String,
        overrideSpec: CharacterAuraFxSpec
    ): String {
        val key = normalizeCharacterKey(characterId)
        val root = try {
            if (existingOverridesMapJson.isNullOrBlank()) JSONObject() else JSONObject(existingOverridesMapJson)
        } catch (_: Throwable) {
            JSONObject()
        }
        root.put(key, overrideSpec.sanitized().toJsonObject())
        return root.toString()
    }

    fun removeOverrideInJson(
        existingOverridesMapJson: String?,
        characterId: String
    ): String {
        val key = normalizeCharacterKey(characterId)
        val root = try {
            if (existingOverridesMapJson.isNullOrBlank()) JSONObject() else JSONObject(existingOverridesMapJson)
        } catch (_: Throwable) {
            JSONObject()
        }
        root.remove(key)
        return root.toString()
    }

    fun hasOverrideInJson(existingOverridesMapJson: String?, characterId: String): Boolean {
        if (existingOverridesMapJson.isNullOrBlank()) return false
        return try {
            val root = JSONObject(existingOverridesMapJson)
            root.optJSONObject(normalizeCharacterKey(characterId)) != null
        } catch (_: Throwable) {
            false
        }
    }

    // --- Android Context Convenience Helpers (100% Offline, Local-Only) ---

    fun loadProfile(context: Context, characterId: String): ModularCharacterProfile {
        val vaultRoot = File(context.filesDir, VAULT_DIR_NAME)
        val fromVault = loadProfileFromVault(vaultRoot, characterId)
        // If vault did not have an override file, also honor bundled assets/characters/<id>/character.json
        val safeId = if (isValidCharacterId(characterId)) characterId.trim() else CHAR_TACTICAL
        val vaultFile = resolveConfinedCharacterJsonFile(vaultRoot, safeId)
        if (vaultFile != null) return fromVault
        val assetText = PatchAssetResolver.readTextAsset(context, "$CHARACTERS_SUBDIR/$safeId/$CHARACTER_MANIFEST_FILE")
            ?: if (safeId.equals(CHAR_TACTICAL, ignoreCase = true)) {
                PatchAssetResolver.readTextAsset(context, "$CHARACTERS_SUBDIR/$LEGACY_ALIAS_NIRA_01/$CHARACTER_MANIFEST_FILE")
            } else {
                null
            }
        return if (assetText != null) parseProfileFromJsonString(assetText, fromVault) else fromVault
    }

    fun resolveEffectiveAuraSpec(context: Context, characterId: String): Pair<CharacterAuraFxSpec, Boolean> {
        val profile = loadProfile(context, characterId)
        val rawMap = WallpaperPrefs.getCharAuraFxOverridesJson(context)
        return resolveEffectiveAuraSpec(profile, rawMap)
    }

    fun listProfiles(context: Context): List<ModularCharacterProfile> {
        val byId = LinkedHashMap<String, ModularCharacterProfile>()
        for (builtIn in BUILT_IN_PROFILES) {
            byId[builtIn.characterId] = loadProfile(context, builtIn.characterId)
        }
        val chars = CharacterRegistry.listCharacters(context)
        for (cm in chars) {
            val id = cm.id
            if (id.equals(LEGACY_ALIAS_NIRA_01, ignoreCase = true)) continue
            if (!byId.containsKey(id) && isValidCharacterId(id)) {
                byId[id] = loadProfile(context, id).copy(displayName = cm.displayName)
            }
        }
        return byId.values.toList()
    }
}
// EOF_VERIFIED: ModularCharacterRegistry.kt
