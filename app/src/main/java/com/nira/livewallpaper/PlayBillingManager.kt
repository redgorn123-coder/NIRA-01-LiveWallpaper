package com.nira.livewallpaper

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsResult
import com.android.billingclient.api.QueryPurchasesParams
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Google Play Billing Library 8.3.0+ Manager (V3.4.1 / VC 19 — Option A • MainActivity Only).
 *
 * - Strictly 100% Billing v8.3.0+ API compliant:
 *   * PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
 *   * queryProductDetailsAsync(QueryProductDetailsParams) -> QueryProductDetailsResult.productDetailsList
 *   * queryPurchasesAsync(QueryPurchasesParams) for INAPP & SUBS (0 deprecated queryPurchaseHistoryAsync)
 * - Bounded reconnection backoff (max 3 attempts) — never loops infinitely.
 * - Graceful Sideload No-Op: cleanly enters STORE_REQUIRED_SIDELOAD on non-Play devices/APKs without crashing.
 * - Never invoked from NiraWallpaperService (Service remains 100% offline).
 */
class PlayBillingManager(
    private val context: Context,
    private val onStateUpdated: (snapshot: BillingUiSnapshot, toastMsg: String?) -> Unit
) {
    companion object {
        private const val MAX_RECONNECT_ATTEMPTS = 3
        private const val RESUME_RESTORE_DEBOUNCE_MS = 15_000L
    }

    enum class BillingState(val diagTag: String) {
        INITIALIZING("Init"),
        READY("Ready"),
        STORE_REQUIRED_SIDELOAD("StoreRequired(Sideload OK)"),
        PENDING_PURCHASE("Pending"),
        ERROR("Error")
    }

    data class BillingUiSnapshot(
        val state: BillingState,
        val ownedSkus: Set<String>,
        val livePrices: Map<String, String>,
        val hasPendingPurchase: Boolean,
        val statusSummaryTh: String,
        val verifierTag: String
    ) {
        fun diagnosticsBadge(): String {
            val entTag = when {
                ownedSkus.any { s: String -> BillingCatalog.findSku(s)?.grantsNiraPass == true } -> "Pass"
                ownedSkus.isNotEmpty() -> "${ownedSkus.size}Pack"
                else -> "Free"
            }
            return "${state.diagTag}/$entTag"
        }
    }

    private val appCtx: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val productDetailsMap = ConcurrentHashMap<String, ProductDetails>()
    private val livePriceMap = ConcurrentHashMap<String, String>()
    private val reconnectAttempts = AtomicInteger(0)

    private var billingClient: BillingClient? = null
    @Volatile private var currentState: BillingState = BillingState.INITIALIZING
    @Volatile private var hasPendingPurchase: Boolean = false
    @Volatile private var lastStatusSummaryTh: String = "กำลังเชื่อมต่อ Google Play Billing..."
    @Volatile private var lastRestoreUptimeMs: Long = 0L
    @Volatile private var released: Boolean = false

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult: BillingResult, purchases: List<Purchase>? ->
        if (released) return@PurchasesUpdatedListener
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    processIncomingPurchases(purchases, isRestore = false)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                dispatchSnapshot("ยกเลิกการทำรายการสั่งซื้อแล้ว")
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                restorePurchases(force = true, userInitiated = false)
                dispatchSnapshot("คุณมีสิทธิ์แพ็กเกจนี้อยู่แล้ว — กำลังกู้คืนสิทธิ์ให้ทันที")
            }
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
            BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> {
                enterSideloadNoOp("Sideload/PlayUnavailable(${billingResult.responseCode})")
            }
            else -> {
                BlackboxRecorder.recordEvent(
                    context = appCtx,
                    tag = "PlayBilling",
                    event = "PURCHASE_UPDATE_ERR",
                    detail = "code=${billingResult.responseCode}"
                )
                dispatchSnapshot("Google Play Billing แจ้งเตือน (Code ${billingResult.responseCode})")
            }
        }
    }

    fun startConnection() {
        if (released) return
        try {
            val client = billingClient ?: BillingClient.newBuilder(appCtx)
                .setListener(purchasesUpdatedListener)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build()
                )
                .build()
                .also { created: BillingClient -> billingClient = created }

            if (client.isReady) {
                onConnectedReady()
                return
            }

            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (released) return
                    when (billingResult.responseCode) {
                        BillingClient.BillingResponseCode.OK -> {
                            reconnectAttempts.set(0)
                            onConnectedReady()
                        }
                        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
                        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED,
                        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> {
                            enterSideloadNoOp("SetupCode=${billingResult.responseCode}")
                        }
                        else -> {
                            currentState = BillingState.ERROR
                            lastStatusSummaryTh = "เชื่อมต่อ Play Billing ไม่สำเร็จ (Code ${billingResult.responseCode}) — ใช้งาน Free Core ได้ปกติ"
                            dispatchSnapshot(null)
                        }
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (released) return
                    val attempt = reconnectAttempts.incrementAndGet()
                    if (attempt <= MAX_RECONNECT_ATTEMPTS) {
                        val backoffMs = 1500L * attempt
                        mainHandler.postDelayed({
                            if (!released) startConnection()
                        }, backoffMs)
                    } else {
                        enterSideloadNoOp("DisconnectedAfter${MAX_RECONNECT_ATTEMPTS}Retries")
                    }
                }
            })
        } catch (t: Throwable) {
            enterSideloadNoOp(t.javaClass.simpleName)
        }
    }

    fun onHostResume() {
        if (released) return
        val now = SystemClock.uptimeMillis()
        if (lastRestoreUptimeMs != 0L && (now - lastRestoreUptimeMs) < RESUME_RESTORE_DEBOUNCE_MS) {
            return
        }
        val client = billingClient
        if (client != null && client.isReady) {
            restorePurchases(force = false, userInitiated = false)
        }
    }

    fun launchPurchase(activity: Activity, skuId: String) {
        if (released) return
        val client = billingClient
        if (client == null || !client.isReady || currentState == BillingState.STORE_REQUIRED_SIDELOAD) {
            dispatchSnapshot("กำลังทดสอบแบบ Sideload นอก Google Play (Billing=StoreRequired) — กรุณาติดตั้งผ่าน Google Play Internal Testing เพื่อทดสอบการชำระเงิน")
            return
        }
        val details = productDetailsMap[skuId]
        if (details == null) {
            queryCatalogProducts()
            dispatchSnapshot("กำลังดึงข้อมูลสินค้า $skuId จาก Google Play (ตรวจสอบว่าสร้าง SKU ใน Play Console แล้ว)")
            return
        }
        try {
            val pdParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)

            if (details.productType == BillingClient.ProductType.SUBS) {
                val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken
                if (!offerToken.isNullOrBlank()) {
                    pdParamsBuilder.setOfferToken(offerToken)
                }
            }
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(pdParamsBuilder.build()))
                .build()
            val launchResult = client.launchBillingFlow(activity, flowParams)
            if (launchResult.responseCode != BillingClient.BillingResponseCode.OK) {
                dispatchSnapshot("ไม่สามารถเปิดหน้าชำระเงิน Play Store ได้ (Code ${launchResult.responseCode})")
            }
        } catch (t: Throwable) {
            BlackboxRecorder.recordEvent(appCtx, "PlayBilling", "LAUNCH_FLOW_ERR", throwable = t)
            dispatchSnapshot("เปิดหน้าชำระเงินไม่สำเร็จ: ${t.javaClass.simpleName}")
        }
    }

    fun restorePurchases(force: Boolean = true, userInitiated: Boolean = true) {
        if (released) return
        val now = SystemClock.uptimeMillis()
        if (!force && lastRestoreUptimeMs != 0L && (now - lastRestoreUptimeMs) < RESUME_RESTORE_DEBOUNCE_MS) {
            return
        }
        val client = billingClient
        if (client == null || !client.isReady) {
            if (userInitiated) {
                dispatchSnapshot("ไม่พบบริการ Google Play Billing บนเครื่องทดสอบนี้ (StoreRequired • Sideload OK)")
            }
            return
        }
        lastRestoreUptimeMs = now

        val collectedPurchases = ArrayList<Purchase>()
        val completedQueries = AtomicInteger(0)

        fun finishIfBothDone() {
            if (completedQueries.incrementAndGet() < 2) return
            if (collectedPurchases.isEmpty()) {
                val prev = BillingEntitlementStore.loadVerifiedSkus(appCtx)
                if (prev.isNotEmpty()) {
                    BillingEntitlementStore.replaceVerifiedSkus(appCtx, emptySet())
                }
                hasPendingPurchase = false
                if (userInitiated) {
                    dispatchSnapshot("ตรวจสอบกับ Google Play แล้ว: ไม่พบรายการซื้อที่ใช้งานอยู่ (Free Core)")
                } else {
                    dispatchSnapshot(null)
                }
            } else {
                processIncomingPurchases(collectedPurchases, isRestore = true, notifyOnComplete = userInitiated)
            }
        }

        val inappParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(inappParams) { res: BillingResult, list: List<Purchase> ->
            if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                synchronized(collectedPurchases) { collectedPurchases.addAll(list) }
            }
            finishIfBothDone()
        }

        val subsParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        client.queryPurchasesAsync(subsParams) { res: BillingResult, list: List<Purchase> ->
            if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                synchronized(collectedPurchases) { collectedPurchases.addAll(list) }
            }
            finishIfBothDone()
        }
    }

    fun getCurrentSnapshot(): BillingUiSnapshot {
        return BillingUiSnapshot(
            state = currentState,
            ownedSkus = BillingEntitlementStore.loadVerifiedSkus(appCtx),
            livePrices = HashMap(livePriceMap),
            hasPendingPurchase = hasPendingPurchase,
            statusSummaryTh = lastStatusSummaryTh,
            verifierTag = PurchaseVerifierRegistry.getActiveVerifier().verifierTag
        )
    }

    fun release() {
        released = true
        mainHandler.removeCallbacksAndMessages(null)
        try {
            billingClient?.endConnection()
        } catch (_: Throwable) {
        }
        billingClient = null
    }

    private fun onConnectedReady() {
        currentState = BillingState.READY
        lastStatusSummaryTh = "เชื่อมต่อ Google Play Billing 8.3.0+ พร้อมใช้งาน (Option A)"
        queryCatalogProducts()
        restorePurchases(force = true, userInitiated = false)
        dispatchSnapshot(null)
    }

    private fun enterSideloadNoOp(reasonTag: String) {
        currentState = BillingState.STORE_REQUIRED_SIDELOAD
        lastStatusSummaryTh = "โหมด Sideload / นอก Play Store — ใช้งาน Free Core และระบบจำลองได้ 100%"
        BlackboxRecorder.recordEvent(
            context = appCtx,
            tag = "PlayBilling",
            event = "BILLING_SIDELOAD_NO_OP",
            detail = reasonTag
        )
        dispatchSnapshot(null)
    }

    private fun queryCatalogProducts() {
        val client = billingClient ?: return
        if (!client.isReady) return

        // 1) Query INAPP Product Details (Billing v8 QueryProductDetailsResult)
        val inappProducts = BillingCatalog.INAPP_SKUS.map { item: BillingSkuItem ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(item.skuId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        if (inappProducts.isNotEmpty()) {
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(inappProducts)
                .build()
            client.queryProductDetailsAsync(params) { res: BillingResult, result: QueryProductDetailsResult ->
                if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                    for (pd in result.productDetailsList.orEmpty()) {
                        productDetailsMap[pd.productId] = pd
                        val price = pd.oneTimePurchaseOfferDetails?.formattedPrice
                        if (!price.isNullOrBlank()) {
                            livePriceMap[pd.productId] = price
                        }
                    }
                    dispatchSnapshot(null)
                }
            }
        }

        // 2) Query SUBS Product Details (Billing v8 QueryProductDetailsResult)
        val subsProducts = BillingCatalog.SUBS_SKUS.map { item: BillingSkuItem ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(item.skuId)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        if (subsProducts.isNotEmpty()) {
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(subsProducts)
                .build()
            client.queryProductDetailsAsync(params) { res: BillingResult, result: QueryProductDetailsResult ->
                if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                    for (pd in result.productDetailsList.orEmpty()) {
                        productDetailsMap[pd.productId] = pd
                        val price = pd.subscriptionOfferDetails
                            ?.firstOrNull()
                            ?.pricingPhases
                            ?.pricingPhaseList
                            ?.firstOrNull()
                            ?.formattedPrice
                        if (!price.isNullOrBlank()) {
                            livePriceMap[pd.productId] = price
                        }
                    }
                    dispatchSnapshot(null)
                }
            }
        }
    }

    private fun processIncomingPurchases(
        purchases: List<Purchase>,
        isRestore: Boolean,
        notifyOnComplete: Boolean = true
    ) {
        val client = billingClient ?: return
        val verifier = PurchaseVerifierRegistry.getActiveVerifier()
        val remaining = AtomicInteger(purchases.size)
        val verifiedUnion = LinkedHashSet<String>()
        var anyPending = false
        var lastMessage: String? = null

        for (purchase in purchases) {
            verifier.verifyAndAcknowledge(appCtx, client, purchase) { res: PurchaseVerificationResult ->
                synchronized(verifiedUnion) {
                    if (res.verified) {
                        verifiedUnion.addAll(res.verifiedSkus)
                    }
                    if (res.isPending) {
                        anyPending = true
                    }
                    if (!isRestore || notifyOnComplete) {
                        lastMessage = res.messageTh
                    }
                }
                if (remaining.decrementAndGet() == 0) {
                    hasPendingPurchase = anyPending
                    if (anyPending && verifiedUnion.isEmpty()) {
                        currentState = BillingState.PENDING_PURCHASE
                    } else if (currentState == BillingState.PENDING_PURCHASE && !anyPending) {
                        currentState = BillingState.READY
                    }
                    if (isRestore) {
                        BillingEntitlementStore.replaceVerifiedSkus(appCtx, verifiedUnion)
                    } else if (verifiedUnion.isNotEmpty()) {
                        BillingEntitlementStore.addVerifiedSkus(appCtx, verifiedUnion)
                    }
                    val toast = if (isRestore && notifyOnComplete) {
                        if (verifiedUnion.isNotEmpty()) {
                            "กู้คืนสิทธิ์จาก Google Play สำเร็จ (${verifiedUnion.size} รายการ)"
                        } else if (anyPending) {
                            "พบคำสั่งซื้อที่กำลังรอการยืนยันชำระเงิน (PENDING)"
                        } else {
                            "ไม่พบรายการซื้อที่ใช้งานอยู่บนบัญชี Google Play นี้"
                        }
                    } else {
                        lastMessage
                    }
                    dispatchSnapshot(toast)
                }
            }
        }
    }

    private fun dispatchSnapshot(toastMsg: String?) {
        if (released) return
        val snap = getCurrentSnapshot()
        mainHandler.post {
            if (!released) {
                onStateUpdated(snap, toastMsg)
            }
        }
    }
}
// EOF_VERIFIED: PlayBillingManager.kt
