package com.nira.livewallpaper

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Pure Additive In-App Feedback Box Client (V3.6.2 / VC 33 — Zero-PII & Zero-Cost Cloudflare Worker Proxy).
 *
 * - Strictly invoked ONLY from MainActivity (NEVER from NiraWallpaperService, which stays 100% offline).
 * - Pure HttpURLConnection over HTTPS-only (8_000 ms connect/read timeout, redirects disabled, 0 new deps).
 * - Works identically in Guest Mode and Google Sign-In with zero embedded secrets, tokens, or webhooks.
 * - Optional internal satisfaction rating 0..5 (0 = skipped) is strictly internal analytics only (Zero Review Gating).
 * - Automatic Zero-PII context metadata ONLY: vc, versionName, appLang, activeMode, androidApi, companionEnabled.
 * - Client-side anti-spam cooldown: 5 minutes (300_000 ms) persisted in Local-Only WallpaperPrefs.
 */
enum class FeedbackCategory(val wireCode: String) {
    THEME_CHARACTER_REQUEST("theme_character_request"),
    FEATURE_IDEA("feature_idea"),
    UX_DESIGN("ux_design"),
    GENERAL_FEEDBACK("general_feedback");

    companion object {
        fun fromWireCode(raw: String?): FeedbackCategory? {
            val clean = raw?.trim()?.lowercase(Locale.US).orEmpty()
            return values().firstOrNull { item: FeedbackCategory -> item.wireCode == clean }
        }
    }
}

data class FeedbackContextMeta(
    val vc: Int,
    val versionName: String,
    val appLang: String,
    val activeMode: String,
    val androidApi: Int,
    val companionEnabled: Boolean
)

data class FeedbackPayload(
    val category: FeedbackCategory,
    val rating: Int,
    val message: String,
    val context: FeedbackContextMeta
)

enum class FeedbackSubmitStatus(val wireCode: String) {
    SENT("SENT"),
    COOLDOWN_ACTIVE("COOLDOWN_ACTIVE"),
    VALIDATION_ERROR("VALIDATION_ERROR"),
    UNCONFIGURED_PROXY("UNCONFIGURED_PROXY"),
    INVALID_PROXY("INVALID_PROXY"),
    OFFLINE("OFFLINE"),
    HTTP_ERROR("HTTP_ERROR"),
    NETWORK_ERROR("NETWORK_ERROR")
}

data class FeedbackSubmitResult(
    val status: FeedbackSubmitStatus,
    val httpCode: Int = 0,
    val cooldownRemainingSec: Long = 0L,
    val sanitizedMessage: String = "",
    val offlineCopyText: String = ""
)

object FeedbackSubmitClient {
    const val HTTP_TIMEOUT_MS = 8_000
    const val MAX_MESSAGE_CHARS = 500
    const val MIN_RATING = 0
    const val MAX_RATING = 5
    const val COOLDOWN_MS = 300_000L // 5 minutes anti-spam cooldown

    const val MODE_25D = "25d"
    const val MODE_VIDEO_FAST = "video_fast"
    const val MODE_HYBRID = "hybrid"
    const val MODE_CUSTOM_STUDIO = "custom_studio"
    const val MODE_PROCEDURAL_GLSL = "procedural_glsl"

    val ALLOWED_ACTIVE_MODES: Set<String> = setOf(
        MODE_25D,
        MODE_VIDEO_FAST,
        MODE_HYBRID,
        MODE_CUSTOM_STUDIO,
        MODE_PROCEDURAL_GLSL
    )

    val ALLOWED_CONTEXT_JSON_KEYS: Set<String> = setOf(
        "vc",
        "versionName",
        "appLang",
        "activeMode",
        "androidApi",
        "companionEnabled"
    )

    val ALLOWED_ROOT_JSON_KEYS: Set<String> = setOf(
        "schemaVersion",
        "category",
        "rating",
        "message",
        "vc",
        "versionName",
        "appLang",
        "activeMode",
        "androidApi",
        "companionEnabled"
    )

    private const val PAYLOAD_SCHEMA_VERSION = 1

    private val REGEX_CONTROL_CHARS = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
    private val REGEX_CONTENT_URI = Regex("content://[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_FILE_URI = Regex("file://[^\\s\"'<>\\])]+", RegexOption.IGNORE_CASE)
    private val REGEX_LOCAL_PATH = Regex(
        "(?:/storage|/sdcard|/data/user|/data/data|/mnt|/emulated)/[^\\s\"'<>\\])]+",
        RegexOption.IGNORE_CASE
    )
    private val REGEX_EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val REGEX_JWT = Regex("\\beyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}(?:\\.[A-Za-z0-9_\\-]*)?\\b")
    private val REGEX_AUTH_KV = Regex(
        "\\b(?:uid|user_id|firebase_uid|token|bearer|apikey|api_key|secret|auth)[=:\\s]+[A-Za-z0-9_\\-.]{6,}\\b",
        RegexOption.IGNORE_CASE
    )
    private val REGEX_PHONE_CANDIDATE = Regex("(?:\\+?\\d[\\d\\s().-]{7,16}\\d)")
    private val REGEX_UID_TOKEN = Regex("\\b[A-Za-z0-9_-]{20,48}\\b")

    private val submitExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable: Runnable ->
            Thread(runnable, "NiraFeedbackSubmit").apply { isDaemon = true }
        }
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * Strips accidental PII (emails, phone numbers, raw UIDs, auth tokens, content:///file:// URIs,
     * local paths) and enforces strict character cap (<= 500 chars). Pure-JVM safe.
     */
    fun sanitizeZeroPiiFeedbackText(raw: String?, maxChars: Int = MAX_MESSAGE_CHARS): String {
        if (raw.isNullOrEmpty()) return ""
        val cap = maxChars.coerceIn(1, MAX_MESSAGE_CHARS)
        var text = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(REGEX_CONTROL_CHARS, "")
            .trim()
        if (text.isEmpty()) return ""

        text = REGEX_CONTENT_URI.replace(text, "[REDACTED_URI]")
        text = REGEX_FILE_URI.replace(text, "[REDACTED_URI]")
        text = REGEX_LOCAL_PATH.replace(text, "[REDACTED_PATH]")
        text = REGEX_EMAIL.replace(text, "[REDACTED_EMAIL]")
        text = REGEX_JWT.replace(text, "[REDACTED_TOKEN]")
        text = REGEX_AUTH_KV.replace(text, "[REDACTED_ID]")
        text = REGEX_PHONE_CANDIDATE.replace(text) { matchResult ->
            val candidate = matchResult.value
            val digitCount = candidate.count { ch: Char -> ch in '0'..'9' }
            if (digitCount >= 9) "[REDACTED_PHONE]" else candidate
        }
        text = REGEX_UID_TOKEN.replace(text) { matchResult ->
            val candidate = matchResult.value
            val hasLetter = candidate.any { ch: Char -> (ch in 'a'..'z') || (ch in 'A'..'Z') }
            val hasDigit = candidate.any { ch: Char -> ch in '0'..'9' }
            if (hasLetter && hasDigit) "[REDACTED_UID]" else candidate
        }

        val cleaned = text.trim()
        return if (cleaned.length > cap) cleaned.substring(0, cap).trimEnd() else cleaned
    }

    /**
     * Enforces HTTPS-only Worker proxy URL with non-blank host and strictly no embedded userInfo credentials.
     */
    fun isValidFeedbackProxyUrl(rawUrl: String?): Boolean {
        val clean = rawUrl?.trim().orEmpty()
        if (clean.isEmpty()) return false
        if (clean.any { ch: Char -> ch.isWhitespace() }) return false
        if (!PatchSecurityValidator.isValidHttpsUrl(clean)) return false
        return try {
            val uri = URI(clean)
            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
            val host = uri.host?.trim()?.lowercase(Locale.US).orEmpty()
            if (scheme != "https") return false
            if (uri.userInfo != null) return false
            if (host.isEmpty() || !host.contains('.')) return false
            if (host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0") return false
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Computes remaining anti-spam cooldown seconds (5-minute / 300_000 ms window). Pure-JVM safe.
     */
    fun remainingCooldownSec(lastSubmitMs: Long, nowMs: Long = System.currentTimeMillis()): Long {
        if (lastSubmitMs <= 0L) return 0L
        if (nowMs < lastSubmitMs) return 0L
        val elapsed = nowMs - lastSubmitMs
        if (elapsed >= COOLDOWN_MS) return 0L
        return ((COOLDOWN_MS - elapsed + 999L) / 1000L).coerceAtLeast(1L)
    }

    fun normalizeAppLang(rawLang: String?): String {
        val clean = rawLang?.trim()?.lowercase(Locale.US).orEmpty()
        return if (clean.startsWith("th")) "th" else "en"
    }

    fun normalizeActiveMode(
        themeMode: String,
        activeCustomStudioId: String = "",
        isHybrid3Layer: Boolean = false
    ): String {
        val hasCustomStudio = activeCustomStudioId.trim().isNotEmpty() &&
            CustomStudioThemeStore.isCustomStudioThemeId(activeCustomStudioId)
        if (themeMode == WallpaperPrefs.THEME_LIVE_SHADER) {
            return MODE_PROCEDURAL_GLSL
        }
        if (hasCustomStudio) {
            return MODE_CUSTOM_STUDIO
        }
        if (themeMode == WallpaperPrefs.THEME_USER_VIDEO) {
            return if (isHybrid3Layer) MODE_HYBRID else MODE_VIDEO_FAST
        }
        return MODE_25D
    }

    fun normalizeContextMeta(meta: FeedbackContextMeta): FeedbackContextMeta {
        val safeMode = if (ALLOWED_ACTIVE_MODES.contains(meta.activeMode)) meta.activeMode else MODE_25D
        val safeVerName = meta.versionName.trim().ifEmpty { "0.0.0" }.take(24)
        return FeedbackContextMeta(
            vc = meta.vc.coerceAtLeast(1),
            versionName = safeVerName,
            appLang = normalizeAppLang(meta.appLang),
            activeMode = safeMode,
            androidApi = meta.androidApi.coerceAtLeast(21),
            companionEnabled = meta.companionEnabled
        )
    }

    /**
     * Validates category, optional rating (0..5), and trimmed message (1..500 chars) and returns a sanitized
     * Zero-PII FeedbackPayload, or null when validation fails.
     */
    fun validateAndBuildPayload(
        category: FeedbackCategory,
        rating: Int,
        rawMessage: String,
        contextMeta: FeedbackContextMeta
    ): FeedbackPayload? {
        if (rating < MIN_RATING || rating > MAX_RATING) return null
        val trimmedRaw = rawMessage.trim()
        if (trimmedRaw.isEmpty() || trimmedRaw.length > MAX_MESSAGE_CHARS) return null
        val sanitized = sanitizeZeroPiiFeedbackText(trimmedRaw, MAX_MESSAGE_CHARS)
        if (sanitized.isEmpty() || sanitized.length > MAX_MESSAGE_CHARS) return null
        return FeedbackPayload(
            category = category,
            rating = rating,
            message = sanitized,
            context = normalizeContextMeta(contextMeta)
        )
    }

    /**
     * Serializes strictly allowlisted Zero-PII fields into compact JSON for the Cloudflare Worker proxy.
     */
    fun buildPayloadJson(payload: FeedbackPayload): String {
        val safeCtx = normalizeContextMeta(payload.context)
        val safeMsg = sanitizeZeroPiiFeedbackText(payload.message, MAX_MESSAGE_CHARS)
        val safeRating = payload.rating.coerceIn(MIN_RATING, MAX_RATING)
        val obj = JSONObject()
        obj.put("schemaVersion", PAYLOAD_SCHEMA_VERSION)
        obj.put("category", payload.category.wireCode)
        obj.put("rating", safeRating)
        obj.put("message", safeMsg)
        obj.put("vc", safeCtx.vc)
        obj.put("versionName", safeCtx.versionName)
        obj.put("appLang", safeCtx.appLang)
        obj.put("activeMode", safeCtx.activeMode)
        obj.put("androidApi", safeCtx.androidApi)
        obj.put("companionEnabled", safeCtx.companionEnabled)
        return obj.toString()
    }

    /**
     * Builds a clean, human-readable Zero-PII summary for the Offline Copy fallback.
     */
    fun buildOfflineCopySummary(payload: FeedbackPayload): String {
        val safeCtx = normalizeContextMeta(payload.context)
        val ratingLabel = if (payload.rating in 1..MAX_RATING) "${payload.rating}/5" else "skipped"
        val sb = StringBuilder(256)
        sb.append("[NIRA-01 Zero-PII Feedback]\n")
        sb.append("Category: ").append(payload.category.wireCode).append('\n')
        sb.append("Rating: ").append(ratingLabel).append('\n')
        sb.append("Context: vc=").append(safeCtx.vc)
            .append(" v=").append(safeCtx.versionName)
            .append(" lang=").append(safeCtx.appLang)
            .append(" mode=").append(safeCtx.activeMode)
            .append(" api=").append(safeCtx.androidApi)
            .append(" companion=").append(safeCtx.companionEnabled)
            .append('\n')
        sb.append("Message: ").append(sanitizeZeroPiiFeedbackText(payload.message, MAX_MESSAGE_CHARS))
        return sb.toString()
    }

    /**
     * Resolves optional proxy URL strictly from Local-Only pref override -> BuildConfig default (empty by default).
     */
    fun resolveConfiguredProxyUrl(context: Context): String {
        val prefUrl = WallpaperPrefs.getFeedbackProxyUrl(context).trim()
        if (prefUrl.isNotEmpty()) return prefUrl
        return BuildConfig.FEEDBACK_PROXY_URL.trim()
    }

    /**
     * Pure-JVM classification helper for proxy URL readiness.
     */
    fun evaluateProxyUrlStatus(rawProxyUrl: String?): FeedbackSubmitStatus? {
        val clean = rawProxyUrl?.trim().orEmpty()
        if (clean.isEmpty()) return FeedbackSubmitStatus.UNCONFIGURED_PROXY
        if (!isValidFeedbackProxyUrl(clean)) return FeedbackSubmitStatus.INVALID_PROXY
        return null
    }

    fun captureZeroPiiContext(context: Context, isHybrid3Layer: Boolean): FeedbackContextMeta {
        val appCtx = context.applicationContext
        val lang = if (LocalePrefHelper.isThaiEffective(appCtx)) "th" else "en"
        val themeMode = WallpaperPrefs.getActiveThemeMode(appCtx)
        val studioId = WallpaperPrefs.getActiveCustomStudioId(appCtx)
        val activeMode = normalizeActiveMode(
            themeMode = themeMode,
            activeCustomStudioId = studioId,
            isHybrid3Layer = isHybrid3Layer
        )
        return FeedbackContextMeta(
            vc = BuildConfig.VERSION_CODE,
            versionName = BuildConfig.VERSION_NAME,
            appLang = lang,
            activeMode = activeMode,
            androidApi = Build.VERSION.SDK_INT,
            companionEnabled = WallpaperPrefs.isCompanionEnabled(appCtx)
        )
    }

    fun remainingCooldownSec(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        return remainingCooldownSec(WallpaperPrefs.getFeedbackLastSubmitMs(context), nowMs)
    }

    /**
     * Executes Zero-PII feedback submission strictly on a background daemon thread (never on the UI thread)
     * and dispatches the outcome onto the Android main thread.
     */
    fun submitAsync(
        context: Context,
        category: FeedbackCategory,
        rating: Int,
        rawMessage: String,
        contextMeta: FeedbackContextMeta,
        onComplete: (FeedbackSubmitResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val nowMs = System.currentTimeMillis()
        val payload = validateAndBuildPayload(category, rating, rawMessage, contextMeta)
        if (payload == null) {
            dispatchResult(
                FeedbackSubmitResult(status = FeedbackSubmitStatus.VALIDATION_ERROR),
                onComplete
            )
            return
        }

        val offlineSummary = buildOfflineCopySummary(payload)
        val remSec = remainingCooldownSec(appCtx, nowMs)
        if (remSec > 0L) {
            dispatchResult(
                FeedbackSubmitResult(
                    status = FeedbackSubmitStatus.COOLDOWN_ACTIVE,
                    cooldownRemainingSec = remSec,
                    sanitizedMessage = payload.message,
                    offlineCopyText = offlineSummary
                ),
                onComplete
            )
            return
        }

        val proxyUrl = resolveConfiguredProxyUrl(appCtx)
        val proxyProblem = evaluateProxyUrlStatus(proxyUrl)
        if (proxyProblem != null) {
            WallpaperPrefs.setFeedbackLastStatus(appCtx, proxyProblem.wireCode)
            dispatchResult(
                FeedbackSubmitResult(
                    status = proxyProblem,
                    sanitizedMessage = payload.message,
                    offlineCopyText = offlineSummary
                ),
                onComplete
            )
            return
        }

        if (!isNetworkAvailable(appCtx)) {
            WallpaperPrefs.setFeedbackLastStatus(appCtx, FeedbackSubmitStatus.OFFLINE.wireCode)
            dispatchResult(
                FeedbackSubmitResult(
                    status = FeedbackSubmitStatus.OFFLINE,
                    sanitizedMessage = payload.message,
                    offlineCopyText = offlineSummary
                ),
                onComplete
            )
            return
        }

        val jsonBody = buildPayloadJson(payload)
        submitExecutor.execute {
            val result = postJsonOverHttps(proxyUrl, jsonBody, payload.message, offlineSummary)
            if (result.status == FeedbackSubmitStatus.SENT) {
                WallpaperPrefs.setFeedbackLastSubmitMs(appCtx, System.currentTimeMillis())
            }
            WallpaperPrefs.setFeedbackLastStatus(appCtx, result.status.wireCode)
            dispatchResult(result, onComplete)
        }
    }

    private fun postJsonOverHttps(
        endpointHttps: String,
        jsonBody: String,
        sanitizedMessage: String,
        offlineSummary: String
    ): FeedbackSubmitResult {
        if (!isValidFeedbackProxyUrl(endpointHttps)) {
            return FeedbackSubmitResult(
                status = FeedbackSubmitStatus.INVALID_PROXY,
                sanitizedMessage = sanitizedMessage,
                offlineCopyText = offlineSummary
            )
        }
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(endpointHttps)
            val httpConn = url.openConnection() as HttpURLConnection
            conn = httpConn
            httpConn.requestMethod = "POST"
            httpConn.connectTimeout = HTTP_TIMEOUT_MS
            httpConn.readTimeout = HTTP_TIMEOUT_MS
            httpConn.instanceFollowRedirects = false
            httpConn.doOutput = true
            httpConn.useCaches = false
            httpConn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            httpConn.setRequestProperty("Accept", "application/json")
            httpConn.setRequestProperty("User-Agent", "Nira01-Feedback/${BuildConfig.VERSION_NAME}")
            OutputStreamWriter(httpConn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            val code = httpConn.responseCode
            if (code in 200..299) {
                FeedbackSubmitResult(
                    status = FeedbackSubmitStatus.SENT,
                    httpCode = code,
                    sanitizedMessage = sanitizedMessage,
                    offlineCopyText = offlineSummary
                )
            } else {
                FeedbackSubmitResult(
                    status = FeedbackSubmitStatus.HTTP_ERROR,
                    httpCode = code,
                    sanitizedMessage = sanitizedMessage,
                    offlineCopyText = offlineSummary
                )
            }
        } catch (_: Throwable) {
            FeedbackSubmitResult(
                status = FeedbackSubmitStatus.NETWORK_ERROR,
                sanitizedMessage = sanitizedMessage,
                offlineCopyText = offlineSummary
            )
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }

    private fun dispatchResult(
        result: FeedbackSubmitResult,
        onComplete: (FeedbackSubmitResult) -> Unit
    ) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onComplete(result)
        } else {
            mainHandler.post { onComplete(result) }
        }
    }
}
// EOF_VERIFIED: FeedbackSubmitClient.kt
