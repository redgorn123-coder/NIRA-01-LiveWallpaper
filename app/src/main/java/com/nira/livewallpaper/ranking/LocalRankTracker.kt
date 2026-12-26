package com.nira.livewallpaper.ranking

import android.content.Context
import com.nira.livewallpaper.PatchAssetResolver
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Ranking Phase 0 — 100% Offline Local-Only Progress & Early Supporter Tracker
 * (Queue 7B • V3.6.4 / VC 35).
 *
 * - Persists atomically (.tmp -> fsync -> rename) into `nira_vault/profile/rank_state_v1.json`.
 * - Protected unconditionally by `SmartCacheCleaner` via `VAULT_PROFILE_DIR = "profile"`.
 * - Zero network calls, Zero-PII, and strictly invoked from MainActivity / unlocked UI binders
 *   (NEVER written from `NiraWallpaperService`).
 */
object LocalRankTracker {

    const val SCHEMA_VERSION = 1
    const val VAULT_PROFILE_DIR = "profile"
    const val STATE_FILE_NAME = "rank_state_v1.json"
    const val MILLIS_PER_DAY = 86_400_000L

    private val lock = Any()

    enum class RankTier(val code: String, val minScore: Int) {
        D("D", 0),
        C("C", 30),
        B("B", 80),
        A("A", 160),
        S("S", 300)
    }

    data class RankState(
        val schemaVersion: Int = SCHEMA_VERSION,
        val activeDaysCount: Int = 0,
        val activeStreak: Int = 0,
        val lastActiveDayEpoch: Long = 0L,
        val customThemesCreated: Int = 0,
        val companionInteractions: Int = 0,
        val earlySupporter: Boolean = true
    ) {
        val score: Int
            get() = computeScore(
                activeDaysCount = activeDaysCount,
                activeStreak = activeStreak,
                customThemesCreated = customThemesCreated,
                companionInteractions = companionInteractions
            )

        val tier: RankTier
            get() = computeTier(score)
    }

    fun computeScore(
        activeDaysCount: Int,
        activeStreak: Int,
        customThemesCreated: Int,
        companionInteractions: Int
    ): Int {
        val safeDays = activeDaysCount.coerceAtLeast(0)
        val safeStreak = activeStreak.coerceAtLeast(0)
        val safeThemes = customThemesCreated.coerceAtLeast(0)
        val safeComp = companionInteractions.coerceAtLeast(0)
        return (safeDays * 10) + (safeStreak * 5) + (safeThemes * 25) + (safeComp * 2)
    }

    fun computeTier(score: Int): RankTier {
        val safeScore = score.coerceAtLeast(0)
        return when {
            safeScore >= RankTier.S.minScore -> RankTier.S
            safeScore >= RankTier.A.minScore -> RankTier.A
            safeScore >= RankTier.B.minScore -> RankTier.B
            safeScore >= RankTier.C.minScore -> RankTier.C
            else -> RankTier.D
        }
    }

    fun resolveStateFile(vaultRootDir: File): File {
        return File(File(vaultRootDir, VAULT_PROFILE_DIR), STATE_FILE_NAME)
    }

    fun resolveStateFile(context: Context): File {
        return resolveStateFile(PatchAssetResolver.getVaultRootDir(context))
    }

    fun readState(vaultRootDir: File): RankState {
        synchronized(lock) {
            return readStateLocked(resolveStateFile(vaultRootDir))
        }
    }

    fun readState(context: Context): RankState {
        return try {
            readState(PatchAssetResolver.getVaultRootDir(context))
        } catch (_: Throwable) {
            RankState()
        }
    }

    fun recordAppOpenDay(vaultRootDir: File, nowMs: Long = System.currentTimeMillis()): RankState {
        synchronized(lock) {
            val file = resolveStateFile(vaultRootDir)
            val current = readStateLocked(file)
            val todayEpoch = (nowMs.coerceAtLeast(0L)) / MILLIS_PER_DAY
            val updated = when {
                current.lastActiveDayEpoch <= 0L -> current.copy(
                    activeDaysCount = (current.activeDaysCount + 1).coerceAtLeast(1),
                    activeStreak = 1,
                    lastActiveDayEpoch = todayEpoch
                )
                todayEpoch == current.lastActiveDayEpoch -> current
                todayEpoch == current.lastActiveDayEpoch + 1L -> current.copy(
                    activeDaysCount = current.activeDaysCount + 1,
                    activeStreak = current.activeStreak.coerceAtLeast(1) + 1,
                    lastActiveDayEpoch = todayEpoch
                )
                todayEpoch > current.lastActiveDayEpoch + 1L -> current.copy(
                    activeDaysCount = current.activeDaysCount + 1,
                    activeStreak = 1,
                    lastActiveDayEpoch = todayEpoch
                )
                else -> current
            }
            if (updated != current || !file.exists()) {
                writeAtomicLocked(file, updated)
            }
            return updated
        }
    }

    fun recordAppOpenDay(context: Context, nowMs: Long = System.currentTimeMillis()): RankState {
        return try {
            recordAppOpenDay(PatchAssetResolver.getVaultRootDir(context), nowMs)
        } catch (_: Throwable) {
            RankState()
        }
    }

    fun recordCustomThemeCreated(vaultRootDir: File): RankState {
        synchronized(lock) {
            val file = resolveStateFile(vaultRootDir)
            val current = readStateLocked(file)
            val updated = current.copy(customThemesCreated = current.customThemesCreated + 1)
            writeAtomicLocked(file, updated)
            return updated
        }
    }

    fun recordCustomThemeCreated(context: Context): RankState {
        return try {
            recordCustomThemeCreated(PatchAssetResolver.getVaultRootDir(context))
        } catch (_: Throwable) {
            RankState()
        }
    }

    fun recordCompanionInteraction(vaultRootDir: File): RankState {
        synchronized(lock) {
            val file = resolveStateFile(vaultRootDir)
            val current = readStateLocked(file)
            val updated = current.copy(companionInteractions = current.companionInteractions + 1)
            writeAtomicLocked(file, updated)
            return updated
        }
    }

    fun recordCompanionInteraction(context: Context): RankState {
        return try {
            recordCompanionInteraction(PatchAssetResolver.getVaultRootDir(context))
        } catch (_: Throwable) {
            RankState()
        }
    }

    fun toJsonString(state: RankState): String {
        val obj = JSONObject()
        obj.put("schemaVersion", SCHEMA_VERSION)
        obj.put("activeDaysCount", state.activeDaysCount.coerceAtLeast(0))
        obj.put("activeStreak", state.activeStreak.coerceAtLeast(0))
        obj.put("lastActiveDayEpoch", state.lastActiveDayEpoch.coerceAtLeast(0L))
        obj.put("customThemesCreated", state.customThemesCreated.coerceAtLeast(0))
        obj.put("companionInteractions", state.companionInteractions.coerceAtLeast(0))
        obj.put("earlySupporter", state.earlySupporter)
        obj.put("rankTier", state.tier.code)
        return obj.toString()
    }

    fun parseJson(raw: String): RankState {
        return try {
            val obj = JSONObject(raw)
            RankState(
                schemaVersion = obj.optInt("schemaVersion", SCHEMA_VERSION).coerceAtLeast(1),
                activeDaysCount = obj.optInt("activeDaysCount", 0).coerceAtLeast(0),
                activeStreak = obj.optInt("activeStreak", 0).coerceAtLeast(0),
                lastActiveDayEpoch = obj.optLong("lastActiveDayEpoch", 0L).coerceAtLeast(0L),
                customThemesCreated = obj.optInt("customThemesCreated", 0).coerceAtLeast(0),
                companionInteractions = obj.optInt("companionInteractions", 0).coerceAtLeast(0),
                earlySupporter = obj.optBoolean("earlySupporter", true)
            )
        } catch (_: Throwable) {
            RankState()
        }
    }

    private fun readStateLocked(file: File): RankState {
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            return RankState()
        }
        return try {
            parseJson(file.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            RankState()
        }
    }

    private fun writeAtomicLocked(targetFile: File, state: RankState): Boolean {
        val parentDir = targetFile.parentFile ?: return false
        if (!parentDir.exists() && !parentDir.mkdirs()) {
            return false
        }
        val tmpFile = File(parentDir, "$STATE_FILE_NAME.tmp")
        return try {
            val payloadBytes = toJsonString(state).toByteArray(Charsets.UTF_8)
            FileOutputStream(tmpFile).use { fos ->
                fos.write(payloadBytes)
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Throwable) {
                }
            }
            if (tmpFile.renameTo(targetFile)) {
                true
            } else {
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                val renamed = tmpFile.renameTo(targetFile)
                if (!renamed) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                true
            }
        } catch (_: Throwable) {
            try {
                if (tmpFile.exists()) tmpFile.delete()
            } catch (_: Throwable) {
            }
            false
        }
    }
}
// EOF_VERIFIED: LocalRankTracker.kt
