package com.nira.livewallpaper.security

import java.math.BigInteger
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure-Kotlin RFC 8032 Ed25519 Catalog Signature Verifier (V3.7.0 / VC 36 — Phase 1C).
 *
 * - Deterministic across ALL Android versions (`minSdk = 26` to API 36+) AND Pure-JVM JDK 17.
 * - Uses `java.math.BigInteger` over GF(2^255 - 19) + standard `MessageDigest("SHA-512")`:
 *   ZERO `NoSuchAlgorithmException` on Android 8-12 (API 26-32), ZERO new dependencies,
 *   and ZERO native `.so` libraries (100% 16 KB ELF Page-Size safe).
 * - Supports Hex and Base64 (standard/URL-safe) encodings for 32-byte Ed25519 public keys
 *   and 64-byte `.sig` detached signatures.
 * - Safe unconfigured fallback: when the configured public key is blank (pre-production),
 *   soft mode returns `UNCONFIGURED_SKIP` while strict mode (`requireSignature = true`) rejects.
 */
object CatalogSignatureVerifier {

    const val PUBLIC_KEY_BYTES_LEN = 32
    const val SIGNATURE_BYTES_LEN = 64

    // Placeholder production key constant (empty until release signing key is provisioned)
    const val DEFAULT_PUBLIC_KEY_HEX = ""

    enum class VerifyStatus {
        VERIFIED_OK,
        UNCONFIGURED_SKIP,
        FAIL_KEY_UNCONFIGURED,
        FAIL_INVALID_PUBLIC_KEY,
        FAIL_MISSING_OR_MALFORMED_SIG,
        FAIL_SIGNATURE_MISMATCH
    }

    data class VerificationResult(
        val accepted: Boolean,
        val status: VerifyStatus,
        val engine: String
    )

    private val ZERO = BigInteger.ZERO
    private val ONE = BigInteger.ONE
    private val TWO = BigInteger.valueOf(2L)
    private val FOUR = BigInteger.valueOf(4L)
    private val FIVE = BigInteger.valueOf(5L)

    // Field prime p = 2^255 - 19
    private val P: BigInteger = ONE.shiftLeft(255).subtract(BigInteger.valueOf(19L))

    // Subgroup order L = 2^252 + 27742317777372353535851937790883648493
    private val L: BigInteger = ONE.shiftLeft(252).add(
        BigInteger("27742317777372353535851937790883648493")
    )

    // d = -121665 * inv(121666) mod p
    private val D: BigInteger = BigInteger.valueOf(-121665L)
        .multiply(BigInteger.valueOf(121666L).modInverse(P))
        .mod(P)

    private val TWO_D: BigInteger = D.multiply(TWO).mod(P)

    // Square root of -1 mod p: I = 2^((p - 1) / 4) mod p
    private val SQRT_M1: BigInteger = TWO.modPow(P.subtract(ONE).shiftRight(2), P)

    // Exponent (p - 5) / 8 for RFC 8032 point decompression
    private val EXP_P_M5_DIV8: BigInteger = P.subtract(FIVE).shiftRight(3)

    private data class ExtPoint(
        val x: BigInteger,
        val y: BigInteger,
        val z: BigInteger,
        val t: BigInteger
    )

    private val IDENTITY = ExtPoint(ZERO, ONE, ONE, ZERO)

    private val BASE_POINT: ExtPoint by lazy {
        val by = FOUR.multiply(FIVE.modInverse(P)).mod(P)
        val bx = recoverX(by, 0) ?: throw IllegalStateException("Ed25519 base point init failed")
        ExtPoint(bx, by, ONE, bx.multiply(by).mod(P))
    }

    /**
     * Verifies a catalog payload against an optional Ed25519 detached `.sig` string (hex or Base64).
     */
    fun verifyCatalogPayload(
        payloadBytes: ByteArray,
        signatureEncoded: String?,
        publicKeyEncoded: String? = DEFAULT_PUBLIC_KEY_HEX,
        requireSignature: Boolean = false
    ): VerificationResult {
        val cleanKey = publicKeyEncoded?.trim().orEmpty()
        if (cleanKey.isEmpty()) {
            return if (requireSignature) {
                VerificationResult(
                    accepted = false,
                    status = VerifyStatus.FAIL_KEY_UNCONFIGURED,
                    engine = "RFC8032_PURE_KOTLIN"
                )
            } else {
                VerificationResult(
                    accepted = true,
                    status = VerifyStatus.UNCONFIGURED_SKIP,
                    engine = "NONE"
                )
            }
        }

        val pubKeyBytes = decodeKeyOrSigBytes(cleanKey, PUBLIC_KEY_BYTES_LEN)
            ?: return VerificationResult(
                accepted = false,
                status = VerifyStatus.FAIL_INVALID_PUBLIC_KEY,
                engine = "RFC8032_PURE_KOTLIN"
            )

        val cleanSig = signatureEncoded?.trim().orEmpty()
        if (cleanSig.isEmpty()) {
            return VerificationResult(
                accepted = false,
                status = VerifyStatus.FAIL_MISSING_OR_MALFORMED_SIG,
                engine = "RFC8032_PURE_KOTLIN"
            )
        }

        val sigBytes = decodeKeyOrSigBytes(cleanSig, SIGNATURE_BYTES_LEN)
            ?: return VerificationResult(
                accepted = false,
                status = VerifyStatus.FAIL_MISSING_OR_MALFORMED_SIG,
                engine = "RFC8032_PURE_KOTLIN"
            )

        val ok = verifyEd25519PureKotlin(payloadBytes, sigBytes, pubKeyBytes)
        return if (ok) {
            VerificationResult(
                accepted = true,
                status = VerifyStatus.VERIFIED_OK,
                engine = "RFC8032_PURE_KOTLIN"
            )
        } else {
            VerificationResult(
                accepted = false,
                status = VerifyStatus.FAIL_SIGNATURE_MISMATCH,
                engine = "RFC8032_PURE_KOTLIN"
            )
        }
    }

    /**
     * Pure-Kotlin RFC 8032 Section 5.1.7 Ed25519 signature verification (API 26-36 + JVM 17).
     */
    fun verifyEd25519PureKotlin(
        message: ByteArray,
        signature: ByteArray,
        publicKey: ByteArray
    ): Boolean {
        if (publicKey.size != PUBLIC_KEY_BYTES_LEN || signature.size != SIGNATURE_BYTES_LEN) {
            return false
        }
        return try {
            val pointA = decodePoint(publicKey) ?: return false
            val rEncoded = signature.copyOfRange(0, 32)
            val pointR = decodePoint(rEncoded) ?: return false

            val sBytes = signature.copyOfRange(32, 64)
            val scalarS = decodeLittleEndianUnsigned(sBytes)
            if (scalarS >= L) return false

            val sha512 = MessageDigest.getInstance("SHA-512")
            sha512.update(rEncoded)
            sha512.update(publicKey)
            sha512.update(message)
            val hDigest = sha512.digest()
            val scalarH = decodeLittleEndianUnsigned(hDigest).mod(L)

            val lhs = scalarMultiply(BASE_POINT, scalarS)
            val rhs = addPoints(pointR, scalarMultiply(pointA, scalarH))
            pointsEqual(lhs, rhs)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Extracts raw 32-byte Ed25519 public key from either 32-byte raw or 44-byte X.509 SPKI DER
     * (RFC 8410 prefix `30 2A 30 05 06 03 2B 65 70 03 21 00`).
     */
    fun extractRawPublicKey32(encodedKeyBytes: ByteArray): ByteArray? {
        if (encodedKeyBytes.size == PUBLIC_KEY_BYTES_LEN) return encodedKeyBytes
        if (encodedKeyBytes.size == 44) {
            val expectedPrefix = byteArrayOf(
                0x30, 0x2A, 0x30, 0x05, 0x06, 0x03, 0x2B, 0x65, 0x70, 0x03, 0x21, 0x00
            )
            for (i in expectedPrefix.indices) {
                if (encodedKeyBytes[i] != expectedPrefix[i]) return null
            }
            return encodedKeyBytes.copyOfRange(12, 44)
        }
        return null
    }

    fun decodeKeyOrSigBytes(encoded: String, expectedLen: Int): ByteArray? {
        val compact = encoded.replace(Regex("\\s+"), "")
        if (compact.isEmpty()) return null

        // Hex format (64 hex chars for 32-byte key, 128 hex chars for 64-byte sig)
        if (compact.length == expectedLen * 2 && isHexString(compact)) {
            return AssetSecurityValidator.hexToBytes(compact)
        }
        // Standard or URL-safe Base64 (pure-Kotlin decoder: works identically on Android & Pure-JVM)
        val b64 = decodeBase64Pure(compact) ?: return null
        if (b64.size == expectedLen) return b64
        if (expectedLen == PUBLIC_KEY_BYTES_LEN) {
            return extractRawPublicKey32(b64)
        }
        return null
    }

    private fun decodePoint(encoded: ByteArray): ExtPoint? {
        if (encoded.size != 32) return null
        val xSign = (encoded[31].toInt() ushr 7) and 1
        val yBytes = encoded.copyOf()
        yBytes[31] = (yBytes[31].toInt() and 0x7F).toByte()
        val y = decodeLittleEndianUnsigned(yBytes)
        if (y >= P) return null
        val x = recoverX(y, xSign) ?: return null
        return ExtPoint(x, y, ONE, x.multiply(y).mod(P))
    }

    private fun recoverX(y: BigInteger, sign: Int): BigInteger? {
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(ONE).mod(P)
        val v = D.multiply(y2).add(ONE).mod(P)
        val v3 = v.multiply(v).mod(P).multiply(v).mod(P)
        val v7 = v3.multiply(v3).mod(P).multiply(v).mod(P)
        var x = u.multiply(v3).mod(P)
            .multiply(u.multiply(v7).mod(P).modPow(EXP_P_M5_DIV8, P))
            .mod(P)

        val check = v.multiply(x).mod(P).multiply(x).mod(P)
        if (check != u) {
            val negU = P.subtract(u).mod(P)
            if (check == negU) {
                x = x.multiply(SQRT_M1).mod(P)
            } else {
                return null
            }
        }
        if (x == ZERO && sign == 1) return null
        val xParity = if (x.testBit(0)) 1 else 0
        if (xParity != sign && x != ZERO) {
            x = P.subtract(x)
        }
        return x
    }

    private fun addPoints(p1: ExtPoint, p2: ExtPoint): ExtPoint {
        val a = p1.y.subtract(p1.x).mod(P).multiply(p2.y.subtract(p2.x).mod(P)).mod(P)
        val b = p1.y.add(p1.x).mod(P).multiply(p2.y.add(p2.x).mod(P)).mod(P)
        val c = p1.t.multiply(TWO_D).mod(P).multiply(p2.t).mod(P)
        val dTerm = p1.z.multiply(TWO).mod(P).multiply(p2.z).mod(P)
        val e = b.subtract(a).mod(P)
        val f = dTerm.subtract(c).mod(P)
        val g = dTerm.add(c).mod(P)
        val h = b.add(a).mod(P)
        val x3 = e.multiply(f).mod(P)
        val y3 = g.multiply(h).mod(P)
        val t3 = e.multiply(h).mod(P)
        val z3 = f.multiply(g).mod(P)
        return ExtPoint(x3, y3, z3, t3)
    }

    private fun scalarMultiply(point: ExtPoint, scalar: BigInteger): ExtPoint {
        var result = IDENTITY
        var addend = point
        var k = scalar
        while (k.signum() > 0) {
            if (k.testBit(0)) {
                result = addPoints(result, addend)
            }
            addend = addPoints(addend, addend)
            k = k.shiftRight(1)
        }
        return result
    }

    private fun pointsEqual(p1: ExtPoint, p2: ExtPoint): Boolean {
        val xEq = p1.x.multiply(p2.z).mod(P) == p2.x.multiply(p1.z).mod(P)
        val yEq = p1.y.multiply(p2.z).mod(P) == p2.y.multiply(p1.z).mod(P)
        return xEq && yEq
    }

    private fun decodeLittleEndianUnsigned(leBytes: ByteArray): BigInteger {
        val be = ByteArray(leBytes.size)
        for (i in leBytes.indices) {
            be[leBytes.size - 1 - i] = leBytes[i]
        }
        return BigInteger(1, be)
    }

    private fun isHexString(value: String): Boolean {
        val lower = value.lowercase(Locale.US)
        for (ch in lower) {
            val ok = (ch in '0'..'9') || (ch in 'a'..'f')
            if (!ok) return false
        }
        return true
    }

    private fun decodeBase64Pure(raw: String): ByteArray? {
        val normalized = raw.replace('-', '+').replace('_', '/')
        val padNeeded = (4 - (normalized.length % 4)) % 4
        val padded = if (padNeeded == 0) normalized else normalized + "=".repeat(padNeeded)
        if (padded.length % 4 != 0) return null

        val out = ByteArray((padded.length / 4) * 3)
        var outPos = 0
        var i = 0
        while (i < padded.length) {
            val c0 = base64CharVal(padded[i])
            val c1 = base64CharVal(padded[i + 1])
            val c2 = if (padded[i + 2] == '=') -2 else base64CharVal(padded[i + 2])
            val c3 = if (padded[i + 3] == '=') -2 else base64CharVal(padded[i + 3])
            if (c0 < 0 || c1 < 0 || c2 == -1 || c3 == -1) return null
            if (c2 == -2 && c3 != -2) return null

            val triple = (c0 shl 18) or (c1 shl 12) or
                ((if (c2 >= 0) c2 else 0) shl 6) or
                (if (c3 >= 0) c3 else 0)
            out[outPos++] = ((triple ushr 16) and 0xFF).toByte()
            if (c2 >= 0) out[outPos++] = ((triple ushr 8) and 0xFF).toByte()
            if (c3 >= 0) out[outPos++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out.copyOf(outPos)
    }

    private fun base64CharVal(ch: Char): Int {
        return when (ch) {
            in 'A'..'Z' -> ch.code - 'A'.code
            in 'a'..'z' -> ch.code - 'a'.code + 26
            in '0'..'9' -> ch.code - '0'.code + 52
            '+' -> 62
            '/' -> 63
            else -> -1
        }
    }
}
// EOF_VERIFIED: CatalogSignatureVerifier.kt
