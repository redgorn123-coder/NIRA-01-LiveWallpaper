package com.nira.livewallpaper

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.Purchase
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Production Cloudflare Worker Receipt Verification Adapter (V3.5.7 / VC 28).
 *
 * - Pure `HttpURLConnection`, HTTPS-only (`8_000 ms` connect/read timeout, no redirects, `0` hardcoded secrets).
 * - Implements locked `PurchaseVerifier` and registers via `PurchaseVerifierRegistry.registerVerifier()`
 *   so `PlayBillingManager.kt` and `PurchaseVerifier.kt` stay 100% untouched.
 * - Zero-PII & Zero-Token Leak: sends `purchaseToken` strictly over HTTPS POST body to the user/app-configured
 *   Cloudflare Worker endpoint and NEVER logs or persists `purchaseToken` or `orderId` to Blackbox or prefs.
 * - Graceful Fallback: when Worker URL is unconfigured (empty) or invalid, seamlessly delegates to
 *   `ClientAcknowledgePurchaseVerifier` (Option A / Sideload No-Op).
 * - Enforces the No-Blackout Subscription Guarantee (`evaluateNoBlackoutFallback` & `reconcileActiveThemeNoBlackout`):
 *   expired subscriptions NEVER black out or delete the user's active wallpaper or local video vault.
 * - Strictly invoked ONLY from MainActivity / PlayBillingManager (NEVER from NiraWallpaperService).
 */
object CloudflareReceiptVerifier : PurchaseVerifier {

    const val VERIFIER_TIMEOUT_MS = 8_000
    private const val MAX_RESPONSE_CHARS = 16_384

    const val STATE_ACTIVE = "ACTIVE"
    const val STATE_EXPIRED = "EXPIRED"
    const val STATE_CANCELED = "CANCELED"
    const val STATE_PENDING = "PENDING"
    const val STATE_REVOKED = "REVOKED"

    const val STATUS_UNCONFIGURED_FALLBACK = "UNCONFIGURED_OPTION_A"
    const val STATUS_INVALID_URL_FALLBACK = "INVALID_URL_OPTION_A"
    const val STATUS_WORKER_VERIFIED_ACK = "WORKER_VERIFIED_ACK"
    const val STATUS_WORKER_REJECTED = "WORKER_REJECTED"
    const val STATUS_WORKER_NETWORK_FALLBACK = "WORKER_NET_FALLBACK"

    data class WorkerVerifyResponse(
        val valid: Boolean,
        val acknowledged: Boolean,
        val entitlementState: String,
        val productId: String,
        val expiryTimeMillis: Long,
        val grantsNiraPass: Boolean,
        val grantsLifetimePro: Boolean,
        val verifiedAtMillis: Long
    ) {
        val isEntitledActive: Boolean
            get() = valid && entitlementState.equals(STATE_ACTIVE, ignoreCase = true)

        val isExpiredOrRevoked: Boolean
            get() = entitlementState.equals(STATE_EXPIRED, ignoreCase = true) ||
                entitlementState.equals(STATE_REVOKED, ignoreCase = true) ||
                entitlementState.equals(STATE_CANCELED, ignoreCase = true)
    }

    data class NoBlackoutDecision(
        val fallbackApplied: Boolean,
        val resolvedThemeSetId: String,
        val reasonCode: String,
        val userVaultUntouched: Boolean = true,
        val blackoutPrevented: Boolean = true
    )

    private val workerExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable: Runnable ->
            Thread(runnable, "NiraBillingVerifier").apply { isDaemon = true }
        }
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    override val verifierTag: String = "CloudflareWorker_v357"

    fun registerAsActiveVerifier() {
        PurchaseVerifierRegistry.registerVerifier(this)
    }

    /**
     * Enforces HTTPS-only Worker endpoint URL with non-empty host (0 cleartext HTTP allowed).
     */
    fun isValidVerifierEndpoint(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (!PatchSecurityValidator.isValidHttpsUrl(clean)) return false
        return try {
            val uri = URI(clean)
            val host = uri.host?.trim()?.lowercase(Locale.US).orEmpty()
            host.isNotEmpty() && !host.contains(" ")
        } catch (_: Throwable) {
            false
        }
    }

    fun buildVerifyRequestJson(
        packageName: String,
        productId: String,
        productType: String,
        purchaseToken: String,
        appVersionCode: Int
    ): String {
        val root = JSONObject()
        root.put("packageName", packageName.trim())
        root.put("productId", productId.trim())
        root.put("productType", productType.trim().lowercase(Locale.US))
        root.put("purchaseToken", purchaseToken)
        root.put("appVersionCode", appVersionCode)
        return root.toString()
    }

    fun parseWorkerResponseJson(rawJson: String?): WorkerVerifyResponse? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            if (!root.has("valid") && !root.has("entitlementState")) return null
            val valid = root.optBoolean("valid", false)
            val acknowledged = root.optBoolean("acknowledged", false)
            val rawState = root.optString("entitlementState", if (valid) STATE_ACTIVE else STATE_EXPIRED)
                .trim().uppercase(Locale.US)
            val state = when (rawState) {
                STATE_ACTIVE, STATE_EXPIRED, STATE_CANCELED, STATE_PENDING, STATE_REVOKED -> rawState
                else -> if (valid) STATE_ACTIVE else STATE_EXPIRED
            }
            val productId = root.optString("productId", "").trim()
            val expiryMs = root.optLong("expiryTimeMillis", 0L).coerceAtLeast(0L)
            val grantsPass = root.optBoolean("grantsNiraPass", false)
            val grantsLifetime = root.optBoolean("grantsLifetimePro", false)
            val verifiedAt = root.optLong("verifiedAtMillis", 0L).coerceAtLeast(0L)
            WorkerVerifyResponse(
                valid = valid,
                acknowledged = acknowledged,
                entitlementState = state,
                productId = productId,
                expiryTimeMillis = expiryMs,
                grantsNiraPass = grantsPass,
                grantsLifetimePro = grantsLifetime,
                verifiedAtMillis = verifiedAt
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Pure-JVM No-Blackout Subscription Guarantee evaluator.
     * - When a user's active theme is free or still owned (Single Pack / active Pass / Lifetime Pro),
     *   keeps it untouched (`fallbackApplied = false`).
     * - When a subscription expires and the active theme is no longer owned, cleanly falls back to
     *   Free Core (`cyber_ai_set_01` for character themes or `minimal_obsidian_amoled` for non-character
     *   themes) so the live wallpaper NEVER goes black and local user media/vault stay 100% intact.
     */
    fun evaluateNoBlackoutFallback(
        activeThemeSetId: String,
        entitlements: UserEntitlements,
        catalogManifests: List<ThemeSetManifest> = ThemeLaunchCatalogV357.listStaticLaunchManifests()
    ): NoBlackoutDecision {
        val cleanId = activeThemeSetId.trim().ifEmpty { ThemeLaunchCatalogV357.ID_CYBER_AI_SET_01 }
        if (CustomStudioThemeStore.isCustomStudioThemeId(cleanId)) {
            return NoBlackoutDecision(
                fallbackApplied = false,
                resolvedThemeSetId = cleanId,
                reasonCode = "USER_CUSTOM_STUDIO_PRESERVED"
            )
        }
        val activeManifest = catalogManifests.firstOrNull { m: ThemeSetManifest ->
            m.themeId.equals(cleanId, ignoreCase = true)
        }
        if (activeManifest == null) {
            return NoBlackoutDecision(
                fallbackApplied = true,
                resolvedThemeSetId = ThemeLaunchCatalogV357.ID_CYBER_AI_SET_01,
                reasonCode = "UNKNOWN_THEME_SAFE_FREE_CORE"
            )
        }
        if (ThemeLaunchCatalogV357.isThemeSetOwned(activeManifest, entitlements)) {
            return NoBlackoutDecision(
                fallbackApplied = false,
                resolvedThemeSetId = activeManifest.themeId,
                reasonCode = "ACTIVE_THEME_OWNED_INTACT"
            )
        }
        val safeFreeTarget = if (activeManifest.showCharacterOnStage) {
            ThemeLaunchCatalogV357.ID_CYBER_AI_SET_01
        } else {
            ThemeLaunchCatalogV357.ID_MINIMAL_OBSIDIAN
        }
        return NoBlackoutDecision(
            fallbackApplied = true,
            resolvedThemeSetId = safeFreeTarget,
            reasonCode = "SUBSCRIPTION_EXPIRED_FREE_CORE_KEEP"
        )
    }

    /**
     * Reconciles live local prefs after an entitlement refresh or subscription expiry so the
     * wallpaper engine never enters a black-screen state and never deletes local user videos or studio packs.
     */
    fun reconcileActiveThemeNoBlackout(
        context: Context,
        entitlements: UserEntitlements
    ): NoBlackoutDecision {
        val appCtx = context.applicationContext
        val currentMode = WallpaperPrefs.getActiveThemeMode(appCtx)
        // Never touch user's local SAF video wallpaper on subscription expiry!
        if (currentMode == WallpaperPrefs.THEME_USER_VIDEO) {
            return NoBlackoutDecision(
                fallbackApplied = false,
                resolvedThemeSetId = WallpaperPrefs.getActiveThemeSetId(appCtx),
                reasonCode = "USER_LOCAL_VIDEO_PRESERVED"
            )
        }
        val activeId = WallpaperPrefs.getActiveThemeSetId(appCtx)
        if (CustomStudioThemeStore.isCustomStudioThemeId(activeId) &&
            CustomStudioThemeStore.loadCustomPack(appCtx, activeId) != null
        ) {
            return NoBlackoutDecision(
                fallbackApplied = false,
                resolvedThemeSetId = activeId,
                reasonCode = "USER_CUSTOM_STUDIO_PRESERVED"
            )
        }
        val allSets = ThemeLaunchCatalogV357.listAllLaunchSets(appCtx)
        val decision = evaluateNoBlackoutFallback(activeId, entitlements, allSets)
        if (decision.fallbackApplied) {
            val targetManifest = allSets.firstOrNull { m: ThemeSetManifest ->
                m.themeId.equals(decision.resolvedThemeSetId, ignoreCase = true)
            } ?: ThemeSetManifest.flagshipCyberAiSet01()
            ThemeLaunchCatalogV357.applyLaunchThemeToLocalPrefs(appCtx, targetManifest)
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "PlayBilling",
                event = "NO_BLACKOUT_FALLBACK",
                detail = "reason=${decision.reasonCode} target=${targetManifest.themeId}"
            )
        }
        return decision
    }

    override fun verifyAndAcknowledge(
        context: Context,
        billingClient: BillingClient,
        purchase: Purchase,
        onResult: (PurchaseVerificationResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val skus = purchase.products.map { s: String -> s.trim() }.filter { s: String -> s.isNotEmpty() }.toSet()

        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "PlayBilling",
                event = "PURCHASE_PENDING",
                detail = "verifier=$verifierTag skus=${skus.joinToString(",")}"
            )
            onResult(
                PurchaseVerificationResult(
                    verified = false,
                    isPending = true,
                    acknowledged = false,
                    verifiedSkus = emptySet(),
                    statusCode = STATE_PENDING,
                    messageTh = "คำสั่งซื้ออยู่ระหว่างรอการยืนยันชำระเงินจาก Google Play"
                )
            )
            return
        }

        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
            onResult(
                PurchaseVerificationResult(
                    verified = false,
                    isPending = false,
                    acknowledged = false,
                    verifiedSkus = emptySet(),
                    statusCode = "UNSPECIFIED_STATE",
                    messageTh = "ยังไม่พบสถานะการชำระเงินที่สมบูรณ์"
                )
            )
            return
        }

        val endpointUrl = WallpaperPrefs.getBillingVerifierUrl(appCtx).trim()
        if (endpointUrl.isEmpty()) {
            WallpaperPrefs.setBillingLastVerifierStatus(appCtx, STATUS_UNCONFIGURED_FALLBACK)
            ClientAcknowledgePurchaseVerifier.verifyAndAcknowledge(appCtx, billingClient, purchase, onResult)
            return
        }

        if (!isValidVerifierEndpoint(endpointUrl)) {
            WallpaperPrefs.setBillingLastVerifierStatus(appCtx, STATUS_INVALID_URL_FALLBACK)
            BlackboxRecorder.recordEvent(
                context = appCtx,
                tag = "PlayBilling",
                event = "INVALID_VERIFIER_URL",
                detail = "fallback=OptionA"
            )
            ClientAcknowledgePurchaseVerifier.verifyAndAcknowledge(appCtx, billingClient, purchase, onResult)
            return
        }

        val primarySku = skus.firstOrNull().orEmpty()
        val skuSpec = BillingCatalog.findSku(primarySku)
        val productType = if (skuSpec?.productType == BillingClient.ProductType.SUBS) "subs" else "inapp"
        val appVc = PatchManager.getInstalledAppVersionCode(appCtx)
        val payloadJson = buildVerifyRequestJson(
            packageName = appCtx.packageName,
            productId = primarySku,
            productType = productType,
            purchaseToken = purchase.purchaseToken,
            appVersionCode = appVc
        )

        workerExecutor.execute {
            val workerResp = postReceiptHttpsOnly(endpointUrl, payloadJson)
            mainHandler.post {
                if (workerResp == null) {
                    WallpaperPrefs.setBillingLastVerifierStatus(appCtx, STATUS_WORKER_NETWORK_FALLBACK)
                    BlackboxRecorder.recordEvent(
                        context = appCtx,
                        tag = "PlayBilling",
                        event = "WORKER_UNREACHABLE_FALLBACK",
                        detail = "skus=${skus.joinToString(",")}"
                    )
                    ClientAcknowledgePurchaseVerifier.verifyAndAcknowledge(appCtx, billingClient, purchase, onResult)
                    return@post
                }

                if (workerResp.isEntitledActive) {
                    if (workerResp.acknowledged || purchase.isAcknowledged) {
                        BillingEntitlementStore.addVerifiedSkus(appCtx, skus)
                        WallpaperPrefs.setBillingLastVerifierStatus(appCtx, STATUS_WORKER_VERIFIED_ACK)
                        BlackboxRecorder.recordEvent(
                            context = appCtx,
                            tag = "PlayBilling",
                            event = "WORKER_VERIFIED_ACK",
                            detail = "skus=${skus.joinToString(",")} state=${workerResp.entitlementState}"
                        )
                        onResult(
                            PurchaseVerificationResult(
                                verified = true,
                                isPending = false,
                                acknowledged = true,
                                verifiedSkus = skus,
                                statusCode = STATUS_WORKER_VERIFIED_ACK,
                                messageTh = "ยืนยันใบเสร็จกับเซิร์ฟเวอร์สำเร็จ (${skus.joinToString(", ")})"
                            )
                        )
                    } else {
                        val ackParams = AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken)
                            .build()
                        billingClient.acknowledgePurchase(ackParams) { ackResult: BillingResult ->
                            if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                                BillingEntitlementStore.addVerifiedSkus(appCtx, skus)
                                WallpaperPrefs.setBillingLastVerifierStatus(appCtx, STATUS_WORKER_VERIFIED_ACK)
                                onResult(
                                    PurchaseVerificationResult(
                                        verified = true,
                                        isPending = false,
                                        acknowledged = true,
                                        verifiedSkus = skus,
                                        statusCode = STATUS_WORKER_VERIFIED_ACK,
                                        messageTh = "ยืนยันใบเสร็จและปลดล็อกสำเร็จ (${skus.joinToString(", ")})"
                                    )
                                )
                            } else {
                                onResult(
                                    PurchaseVerificationResult(
                                        verified = false,
                                        isPending = false,
                                        acknowledged = false,
                                        verifiedSkus = emptySet(),
                                        statusCode = "ACK_ERR_${ackResult.responseCode}",
                                        messageTh = "ยืนยันการรับสินค้ากับ Google Play ไม่สำเร็จ (Code ${ackResult.responseCode})"
                                    )
                                )
                            }
                        }
                    }
                } else {
                    WallpaperPrefs.setBillingLastVerifierStatus(appCtx, "${STATUS_WORKER_REJECTED}:${workerResp.entitlementState}")
                    BlackboxRecorder.recordEvent(
                        context = appCtx,
                        tag = "PlayBilling",
                        event = "WORKER_ENTITLEMENT_INACTIVE",
                        detail = "skus=${skus.joinToString(",")} state=${workerResp.entitlementState}"
                    )
                    onResult(
                        PurchaseVerificationResult(
                            verified = false,
                            isPending = workerResp.entitlementState == STATE_PENDING,
                            acknowledged = false,
                            verifiedSkus = emptySet(),
                            statusCode = "WORKER_${workerResp.entitlementState}",
                            messageTh = "สถานะสิทธิ์จากเซิร์ฟเวอร์: ${workerResp.entitlementState} (คงวอลเปเปอร์ Free Core ไว้ปลอดภัยไร้จอดำ)"
                        )
                    )
                }
            }
        }
    }

    private fun postReceiptHttpsOnly(endpointUrl: String, requestJson: String): WorkerVerifyResponse? {
        if (!isValidVerifierEndpoint(endpointUrl)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = VERIFIER_TIMEOUT_MS
                readTimeout = VERIFIER_TIMEOUT_MS
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "NIRA-LiveWallpaper/3.5.7")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer: OutputStreamWriter ->
                writer.write(requestJson)
                writer.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) return null
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader: BufferedReader ->
                val buf = CharArray(1024)
                while (sb.length < MAX_RESPONSE_CHARS) {
                    val read = reader.read(buf)
                    if (read <= 0) break
                    val allowed = (MAX_RESPONSE_CHARS - sb.length).coerceAtMost(read)
                    sb.append(buf, 0, allowed)
                }
            }
            parseWorkerResponseJson(sb.toString())
        } catch (_: Throwable) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
// EOF_VERIFIED: CloudflareReceiptVerifier.kt
