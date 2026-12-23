package com.nira.livewallpaper

import android.content.Context
import androidx.core.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32

/**
 * Atomic Shadow Persistence Store with CRC32 + SHA-256 verification (V3.3.1 / VC 15).
 * - Uses AndroidX AtomicFile (.tmp -> fsync -> atomic rename) + shadow .bak copy.
 * - Automatically recovers from .bak if the primary file is missing, 0 bytes, or fails CRC32/SHA-256.
 * - Stored in filesDir/nira_config_store/ (excluded from Android Auto Backup via data_extraction_rules.xml).
 */
object AtomicConfigStore {
    private const val STORE_DIR_NAME = "nira_config_store"

    data class ReadResult(
        val json: JSONObject?,
        val recoveredFromBackup: Boolean,
        val statusLabel: String
    )

    private fun getStoreDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, STORE_DIR_NAME)
        if (!dir.exists()) {
            try { dir.mkdirs() } catch (_: Throwable) { }
        }
        return dir
    }

    @Synchronized
    fun writeJsonAtomic(context: Context, fileName: String, payload: JSONObject): Boolean {
        return try {
            val safeName = sanitizeStoreFileName(fileName)
            val dir = getStoreDir(context)
            val primaryFile = File(dir, safeName)
            val backupFile = File(dir, "$safeName.bak")

            val payloadStr = payload.toString()
            val payloadBytes = payloadStr.toByteArray(Charsets.UTF_8)
            val envelope = JSONObject().apply {
                put("schema", 1)
                put("crc32", computeCrc32(payloadBytes))
                put("sha256", computeSha256Hex(payloadBytes))
                put("payload", payloadStr)
            }
            val finalBytes = envelope.toString().toByteArray(Charsets.UTF_8)

            // Snapshot previous valid primary into .bak before replacing
            if (primaryFile.isFile && primaryFile.length() > 0L) {
                try {
                    val prevBytes = primaryFile.readBytes()
                    if (decodeVerifiedEnvelope(prevBytes) != null) {
                        val bakAtomic = AtomicFile(backupFile)
                        val bakOut: FileOutputStream = bakAtomic.startWrite()
                        try {
                            bakOut.write(prevBytes)
                            bakOut.flush()
                            bakAtomic.finishWrite(bakOut)
                        } catch (t: Throwable) {
                            bakAtomic.failWrite(bakOut)
                            throw t
                        }
                    }
                } catch (_: Throwable) { }
            }

            // Write primary via AtomicFile (.tmp -> sync -> atomic rename)
            val primaryAtomic = AtomicFile(primaryFile)
            val out: FileOutputStream = primaryAtomic.startWrite()
            try {
                out.write(finalBytes)
                out.flush()
                primaryAtomic.finishWrite(out)
            } catch (t: Throwable) {
                primaryAtomic.failWrite(out)
                throw t
            }

            // Ensure .bak exists on first write too
            if (!backupFile.exists() || backupFile.length() == 0L) {
                try {
                    val bakAtomic = AtomicFile(backupFile)
                    val bakOut: FileOutputStream = bakAtomic.startWrite()
                    try {
                        bakOut.write(finalBytes)
                        bakOut.flush()
                        bakAtomic.finishWrite(bakOut)
                    } catch (t: Throwable) {
                        bakAtomic.failWrite(bakOut)
                    }
                } catch (_: Throwable) { }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    @Synchronized
    fun readJsonVerified(context: Context, fileName: String): ReadResult {
        val safeName = sanitizeStoreFileName(fileName)
        val dir = getStoreDir(context)
        val primaryFile = File(dir, safeName)
        val backupFile = File(dir, "$safeName.bak")

        // 1. Try primary AtomicFile
        try {
            if (primaryFile.isFile && primaryFile.length() > 0L) {
                val raw = AtomicFile(primaryFile).readFully()
                val parsed = decodeVerifiedEnvelope(raw)
                if (parsed != null) {
                    return ReadResult(parsed, recoveredFromBackup = false, statusLabel = "PRIMARY_OK")
                }
            }
        } catch (_: Throwable) { }

        // 2. Fallback & self-heal from verified .bak
        try {
            if (backupFile.isFile && backupFile.length() > 0L) {
                val bakRaw = AtomicFile(backupFile).readFully()
                val parsed = decodeVerifiedEnvelope(bakRaw)
                if (parsed != null) {
                    writeJsonAtomic(context, safeName, parsed)
                    return ReadResult(parsed, recoveredFromBackup = true, statusLabel = "RECOVERED_FROM_BAK")
                }
            }
        } catch (_: Throwable) { }

        return ReadResult(null, recoveredFromBackup = false, statusLabel = "EMPTY_OR_CORRUPT")
    }

    private fun decodeVerifiedEnvelope(rawBytes: ByteArray): JSONObject? {
        if (rawBytes.isEmpty()) return null
        return try {
            val env = JSONObject(String(rawBytes, Charsets.UTF_8))
            val payloadStr = env.optString("payload", "")
            if (payloadStr.isEmpty()) return null
            val expectedCrc = env.optLong("crc32", -1L)
            val expectedSha = env.optString("sha256", "").trim().lowercase()
            val payloadBytes = payloadStr.toByteArray(Charsets.UTF_8)
            val actualCrc = computeCrc32(payloadBytes)
            val actualSha = computeSha256Hex(payloadBytes)
            if (expectedCrc != actualCrc) return null
            if (expectedSha.length == 64 && expectedSha != actualSha) return null
            JSONObject(payloadStr)
        } catch (_: Throwable) {
            null
        }
    }

    private fun sanitizeStoreFileName(raw: String): String {
        val clean = raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return clean.ifEmpty { "config.json" }
    }

    private fun computeCrc32(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value
    }

    private fun computeSha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(v.toString(16))
        }
        return sb.toString()
    }
}
// EOF_VERIFIED: AtomicConfigStore.kt
