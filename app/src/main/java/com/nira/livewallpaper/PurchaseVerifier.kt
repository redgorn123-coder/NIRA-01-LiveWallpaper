package com.nira.livewallpaper

import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.Purchase
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pluggable Purchase Verification & Acknowledgement Architecture (V3.4.1 / VC 19).
 *
 * - Option A (Default for Play Internal / Closed Testing 14 Days): ClientAcknowledgePurchaseVerifier
 *   * Validates PurchaseState.PURCHASED, acknowledges via BillingClient within 3 days, and
 *     persists ONLY SKU IDs + timestamps inside AtomicConfigStore (`billing_entitlements_v341.json`).
 *   * Zero-PII & Zero-Token Leak: NEVER logs or writes raw `purchaseToken` into BlackboxRecorder or Crashlytics!
 * - Future Public Production Upgrade: swap in a Cloudflare Worker / Cloud Functions implementation
 *   via PurchaseVerifierRegistry.registerVerifier() without modifying PlayBillingManager or Store UI.
 */
data class PurchaseVerificationResult(
    val verified: Boolean,
    val isPending: Boolean,
    val acknowledged: Boolean,
    val verifiedSkus: Set<String>,
    val statusCode: String,
    val messageTh: String
)

interface PurchaseVerifier {
    val verifierTag: String
    fun verifyAndAcknowledge(
        context: Context,
        billingClient: BillingClient,
        purchase: Purchase,
        onResult: (PurchaseVerificationResult) -> Unit
    )
}

object BillingEntitlementStore {
    private const val ENTITLEMENTS_STORE_FILE = "billing_entitlements_v341.json"

    @Volatile
    private var cachedSkus: Set<String>? = null

    fun loadVerifiedSkus(context: Context, forceReload: Boolean = false): Set<String> {
        val existing = cachedSkus
        if (!forceReload && existing != null) return existing
        val appCtx = context.applicationContext
        val res = AtomicConfigStore.readJsonVerified(appCtx, ENTITLEMENTS_STORE_FILE)
        val out = LinkedHashSet<String>()
        val arr = res.json?.optJSONArray("ownedSkus")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) out.add(s)
            }
        }
        cachedSkus = out
        return out
    }

    fun replaceVerifiedSkus(context: Context, activeSkus: Set<String>): Set<String> {
        val clean = LinkedHashSet<String>()
        for (s in activeSkus) {
            val t = s.trim()
            if (t.isNotEmpty()) clean.add(t)
        }
        cachedSkus = clean
        persistLocked(context.applicationContext, clean)
        return clean
    }

    fun addVerifiedSkus(context: Context, newSkus: Collection<String>): Set<String> {
        val merged = LinkedHashSet<String>(loadVerifiedSkus(context))
        for (s in newSkus) {
            val t = s.trim()
            if (t.isNotEmpty()) merged.add(t)
        }
        cachedSkus = merged
        persistLocked(context.applicationContext, merged)
        return merged
    }

    private fun persistLocked(appCtx: Context, skus: Set<String>) {
        val arr = JSONArray()
        for (s in skus) arr.put(s)
        val obj = JSONObject().apply {
            put("schema", 1)
            put("verifier", PurchaseVerifierRegistry.getActiveVerifier().verifierTag)
            put("ownedSkus", arr)
            put("updatedAtMs", System.currentTimeMillis())
        }
        AtomicConfigStore.writeJsonAtomic(appCtx, ENTITLEMENTS_STORE_FILE, obj)
    }
}

/**
 * Option A Verifier: Client-Acknowledged + Play License Testing Ready.
 */
object ClientAcknowledgePurchaseVerifier : PurchaseVerifier {
    override val verifierTag: String = "OptionA_ClientAck"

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
                detail = "skus=${skus.joinToString(",")}"
            )
            onResult(
                PurchaseVerificationResult(
                    verified = false,
                    isPending = true,
                    acknowledged = false,
                    verifiedSkus = emptySet(),
                    statusCode = "PENDING",
                    messageTh = "คำสั่งซื้ออยู่ระหว่างรอการยืนยันชำระเงินจาก Google Play (ยังไม่ปลดล็อกจนกว่าจะชำระเสร็จ)"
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

        if (purchase.isAcknowledged) {
            BillingEntitlementStore.addVerifiedSkus(appCtx, skus)
            onResult(
                PurchaseVerificationResult(
                    verified = true,
                    isPending = false,
                    acknowledged = true,
                    verifiedSkus = skus,
                    statusCode = "ALREADY_ACK",
                    messageTh = "ยืนยันสิทธิ์สำเร็จ (${skus.joinToString(", ")})"
                )
            )
            return
        }

        val ackParams = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.acknowledgePurchase(ackParams) { ackResult: BillingResult ->
            if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                BillingEntitlementStore.addVerifiedSkus(appCtx, skus)
                // Strictly log ONLY SKU names & responseCode — NEVER log raw purchaseToken!
                BlackboxRecorder.recordEvent(
                    context = appCtx,
                    tag = "PlayBilling",
                    event = "PURCHASE_VERIFIED_ACK",
                    detail = "verifier=$verifierTag skus=${skus.joinToString(",")}"
                )
                onResult(
                    PurchaseVerificationResult(
                        verified = true,
                        isPending = false,
                        acknowledged = true,
                        verifiedSkus = skus,
                        statusCode = "OK_ACK",
                        messageTh = "ปลดล็อกและยืนยันการซื้อสำเร็จแล้ว (${skus.joinToString(", ")})"
                    )
                )
            } else {
                BlackboxRecorder.recordEvent(
                    context = appCtx,
                    tag = "PlayBilling",
                    event = "PURCHASE_ACK_FAIL",
                    detail = "code=${ackResult.responseCode} skus=${skus.joinToString(",")}"
                )
                onResult(
                    PurchaseVerificationResult(
                        verified = false,
                        isPending = false,
                        acknowledged = false,
                        verifiedSkus = emptySet(),
                        statusCode = "ACK_ERR_${ackResult.responseCode}",
                        messageTh = "ยืนยันการรับสินค้ากับ Google Play ไม่สำเร็จ (Code ${ackResult.responseCode}) — ระบบจะลองซ้ำเมื่อเปิดแอปอีกครั้ง"
                    )
                )
            }
        }
    }
}

/**
 * Pluggable Remote Server Verifier Stub (Ready for Cloudflare Worker / Firebase Cloud Functions RTDN).
 * Swap in via PurchaseVerifierRegistry.registerVerifier() before public commercial launch.
 */
class RemoteServerPurchaseVerifierStub(
    private val verifyEndpointHttps: String
) : PurchaseVerifier {
    override val verifierTag: String = "ServerStub"

    override fun verifyAndAcknowledge(
        context: Context,
        billingClient: BillingClient,
        purchase: Purchase,
        onResult: (PurchaseVerificationResult) -> Unit
    ) {
        if (!PatchSecurityValidator.isValidHttpsUrl(verifyEndpointHttps)) {
            ClientAcknowledgePurchaseVerifier.verifyAndAcknowledge(context, billingClient, purchase, onResult)
            return
        }
        // Fallback to Option A until backend server verification endpoint is deployed
        ClientAcknowledgePurchaseVerifier.verifyAndAcknowledge(context, billingClient, purchase, onResult)
    }
}

object PurchaseVerifierRegistry {
    @Volatile
    private var activeVerifier: PurchaseVerifier = ClientAcknowledgePurchaseVerifier

    fun getActiveVerifier(): PurchaseVerifier = activeVerifier

    fun registerVerifier(verifier: PurchaseVerifier) {
        activeVerifier = verifier
    }
}
// EOF_VERIFIED: PurchaseVerifier.kt
