package com.nira.livewallpaper

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.SetOptions

/**
 * Cloud Firestore Repository for NIRA 01 Live Wallpaper (Schema v1 — 10 Modular Slots).
 * - Strictly complies with published Firestore Security Rules on NIRA-Ecosystem (asia-southeast1):
 *   * Owner Read/Write: users/{uid}, users/{uid}/config/livewallpaper, users/{uid}/loadouts/{loadoutId}
 *   * Client Read-Only (NEVER written): users/{uid}/inventory/entitlements, users/{uid}/purchases/{orderId}, catalog/{docId}
 * - Offline-First: enables persistent local Firestore cache + mirrors state in WallpaperPrefs.
 * - Device-local settings (FPS, Gyro, Unlock Greeting, 3D Experimental, Dimmer, Quality) are strictly excluded from cloud sync.
 * - Strictly invoked from MainActivity (never inside NiraWallpaperService).
 */
object CloudVaultRepository {
    private const val COLLECTION_USERS = "users"
    private const val SUBCOLLECTION_CONFIG = "config"
    private const val DOC_LIVEWALLPAPER = "livewallpaper"
    private const val SUBCOLLECTION_LOADOUTS = "loadouts"
    private const val SUBCOLLECTION_INVENTORY = "inventory"
    private const val DOC_ENTITLEMENTS = "entitlements"
    private const val SUBCOLLECTION_PURCHASES = "purchases"
    private const val COLLECTION_CATALOG = "catalog"

    @Volatile
    private var cacheConfigured = false

    data class SyncSummary(
        val success: Boolean,
        val message: String,
        val slots: Modular10SlotsConfig,
        val entitlements: UserEntitlements,
        val loadoutsCount: Int,
        val syncedAtMs: Long
    )

    private fun getFirestoreOrNull(context: Context): FirebaseFirestore? {
        val appCtx = context.applicationContext
        if (FirebaseApp.getApps(appCtx).isEmpty()) {
            try {
                FirebaseApp.initializeApp(appCtx)
            } catch (_: Exception) {
            }
        }
        if (FirebaseApp.getApps(appCtx).isEmpty()) return null
        return try {
            val db = FirebaseFirestore.getInstance()
            if (!cacheConfigured) {
                synchronized(this) {
                    if (!cacheConfigured) {
                        val settings = FirebaseFirestoreSettings.Builder()
                            .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                            .build()
                        db.firestoreSettings = settings
                        cacheConfigured = true
                    }
                }
            }
            db
        } catch (_: Exception) {
            null
        }
    }

    fun isWriteAllowedCollection(collectionName: String): Boolean {
        return collectionName.trim().lowercase() !in Modular10SlotsConfig.READ_ONLY_COLLECTIONS
    }

    fun syncFullVault(
        context: Context,
        session: AuthSession,
        onComplete: (SyncSummary) -> Unit
    ) {
        val appCtx = context.applicationContext
        val localSlots = WallpaperPrefs.getModularSlots(appCtx)
        val uid = session.uid?.trim().orEmpty()
        if (session.mode != AuthMode.ONLINE || uid.isEmpty()) {
            onComplete(
                SyncSummary(
                    success = false,
                    message = "โหมด Guest ออฟไลน์ — บันทึก 10 Slots ลงในเครื่องแล้ว",
                    slots = localSlots,
                    entitlements = UserEntitlements.defaultFree(),
                    loadoutsCount = 0,
                    syncedAtMs = WallpaperPrefs.getLastCloudSyncAt(appCtx)
                )
            )
            return
        }
        val db = getFirestoreOrNull(appCtx)
        if (db == null) {
            onComplete(
                SyncSummary(
                    success = false,
                    message = "Firebase Firestore ยังไม่พร้อมใช้งาน (ใช้งานค่าในเครื่องต่อไปได้ปกติ)",
                    slots = localSlots,
                    entitlements = UserEntitlements.defaultFree(),
                    loadoutsCount = 0,
                    syncedAtMs = WallpaperPrefs.getLastCloudSyncAt(appCtx)
                )
            )
            return
        }

        val userRef = db.collection(COLLECTION_USERS).document(uid)
        userRef.get()
            .addOnSuccessListener { userSnap ->
                val userPayload = hashMapOf<String, Any>(
                    "displayName" to session.displayName,
                    "lastLoginAt" to FieldValue.serverTimestamp(),
                    "linkedApps" to FieldValue.arrayUnion("livewallpaper"),
                    "schemaVersion" to Modular10SlotsConfig.SCHEMA_VERSION
                )
                if (!userSnap.exists()) {
                    userPayload["createdAt"] = FieldValue.serverTimestamp()
                }
                userRef.set(userPayload, SetOptions.merge())
                    .addOnSuccessListener {
                        syncConfigAndReadEntitlements(appCtx, db, uid, localSlots, onComplete)
                    }
                    .addOnFailureListener { e ->
                        onComplete(
                            SyncSummary(
                                success = false,
                                message = "อัปเดตโปรไฟล์ users/{uid} ไม่สำเร็จ: ${e.message ?: "Error"}",
                                slots = localSlots,
                                entitlements = UserEntitlements.defaultFree(),
                                loadoutsCount = 0,
                                syncedAtMs = WallpaperPrefs.getLastCloudSyncAt(appCtx)
                            )
                        )
                    }
            }
            .addOnFailureListener { e ->
                onComplete(
                    SyncSummary(
                        success = false,
                        message = "เชื่อมต่อ Cloud Firestore ไม่สำเร็จ (ใช้ค่าในเครื่องแทน): ${e.message ?: "Offline"}",
                        slots = localSlots,
                        entitlements = UserEntitlements.defaultFree(),
                        loadoutsCount = 0,
                        syncedAtMs = WallpaperPrefs.getLastCloudSyncAt(appCtx)
                    )
                )
            }
    }

    private fun syncConfigAndReadEntitlements(
        appCtx: Context,
        db: FirebaseFirestore,
        uid: String,
        localSlots: Modular10SlotsConfig,
        onComplete: (SyncSummary) -> Unit
    ) {
        if (!isWriteAllowedCollection(SUBCOLLECTION_CONFIG)) return
        val configRef = db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(SUBCOLLECTION_CONFIG)
            .document(DOC_LIVEWALLPAPER)

        configRef.get()
            .addOnSuccessListener { cfgSnap ->
                val mergedSlots = if (cfgSnap.exists() && cfgSnap.data != null) {
                    Modular10SlotsConfig.fromFirestoreMap(cfgSnap.data!!, fallback = localSlots)
                } else {
                    localSlots
                }
                WallpaperPrefs.setModularSlots(appCtx, mergedSlots)
                val configWrite = mergedSlots.toFirestoreSlotsMap()
                configWrite["activePatchVersion"] = WallpaperPrefs.getActivePatchVersion(appCtx)
                configWrite["schemaVersion"] = Modular10SlotsConfig.SCHEMA_VERSION
                configWrite["updatedAt"] = FieldValue.serverTimestamp()

                configRef.set(configWrite, SetOptions.merge())
                    .addOnSuccessListener {
                        val defaultLoadoutRef = db.collection(COLLECTION_USERS)
                            .document(uid)
                            .collection(SUBCOLLECTION_LOADOUTS)
                            .document("default")
                        val loadoutPayload = hashMapOf<String, Any>(
                            "loadoutId" to "default",
                            "name" to "NIRA 01 Default",
                            "slots" to mergedSlots.toFirestoreSlotsMap(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        defaultLoadoutRef.set(loadoutPayload, SetOptions.merge())

                        fetchEntitlementsReadOnly(appCtx, db, uid) { entitlements ->
                            val nowMs = System.currentTimeMillis()
                            WallpaperPrefs.setLastCloudSyncAt(appCtx, nowMs)
                            onComplete(
                                SyncSummary(
                                    success = true,
                                    message = "ซิงก์ Cloud Firestore 10 Modular Slots สำเร็จ",
                                    slots = mergedSlots,
                                    entitlements = entitlements,
                                    loadoutsCount = 1,
                                    syncedAtMs = nowMs
                                )
                            )
                        }
                    }
                    .addOnFailureListener { e ->
                        onComplete(
                            SyncSummary(
                                success = false,
                                message = "บันทึก config/livewallpaper ไม่สำเร็จ: ${e.message ?: "Error"}",
                                slots = mergedSlots,
                                entitlements = UserEntitlements.defaultFree(),
                                loadoutsCount = 0,
                                syncedAtMs = WallpaperPrefs.getLastCloudSyncAt(appCtx)
                            )
                        )
                    }
            }
            .addOnFailureListener { e ->
                onComplete(
                    SyncSummary(
                        success = false,
                        message = "อ่าน config/livewallpaper ไม่สำเร็จ: ${e.message ?: "Error"}",
                        slots = localSlots,
                        entitlements = UserEntitlements.defaultFree(),
                        loadoutsCount = 0,
                        syncedAtMs = WallpaperPrefs.getLastCloudSyncAt(appCtx)
                    )
                )
            }
    }

    fun pushCurrentSlotsIfSignedIn(context: Context, session: AuthSession) {
        val uid = session.uid?.trim().orEmpty()
        if (session.mode != AuthMode.ONLINE || uid.isEmpty()) return
        if (!isWriteAllowedCollection(SUBCOLLECTION_CONFIG)) return
        val appCtx = context.applicationContext
        val db = getFirestoreOrNull(appCtx) ?: return
        val slots = WallpaperPrefs.getModularSlots(appCtx)
        val payload = slots.toFirestoreSlotsMap()
        payload["activePatchVersion"] = WallpaperPrefs.getActivePatchVersion(appCtx)
        payload["schemaVersion"] = Modular10SlotsConfig.SCHEMA_VERSION
        payload["updatedAt"] = FieldValue.serverTimestamp()
        db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(SUBCOLLECTION_CONFIG)
            .document(DOC_LIVEWALLPAPER)
            .set(payload, SetOptions.merge())
            .addOnSuccessListener {
                WallpaperPrefs.setLastCloudSyncAt(appCtx, System.currentTimeMillis())
            }
    }

    fun saveLoadoutPreset(
        context: Context,
        session: AuthSession,
        loadoutId: String,
        name: String,
        slots: Modular10SlotsConfig,
        onComplete: (Boolean, String) -> Unit
    ) {
        val uid = session.uid?.trim().orEmpty()
        if (session.mode != AuthMode.ONLINE || uid.isEmpty()) {
            onComplete(false, "ต้องเข้าสู่ระบบ Google ก่อนบันทึก Loadout ขึ้นคลาวด์")
            return
        }
        val db = getFirestoreOrNull(context) ?: run {
            onComplete(false, "Firestore ไม่พร้อมใช้งาน")
            return
        }
        val cleanId = loadoutId.trim().ifEmpty { "default" }
        val payload = hashMapOf<String, Any>(
            "loadoutId" to cleanId,
            "name" to name.trim().ifEmpty { cleanId },
            "slots" to slots.toFirestoreSlotsMap(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(SUBCOLLECTION_LOADOUTS)
            .document(cleanId)
            .set(payload, SetOptions.merge())
            .addOnSuccessListener {
                onComplete(true, "บันทึก Loadout '$name' สำเร็จ")
            }
            .addOnFailureListener { e ->
                onComplete(false, "บันทึก Loadout ไม่สำเร็จ: ${e.message ?: "Error"}")
            }
    }

    fun fetchEntitlementsReadOnly(
        context: Context,
        dbOverride: FirebaseFirestore? = null,
        uid: String,
        onResult: (UserEntitlements) -> Unit
    ) {
        val db = dbOverride ?: getFirestoreOrNull(context)
        if (db == null || uid.isBlank()) {
            onResult(UserEntitlements.defaultFree())
            return
        }
        db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(SUBCOLLECTION_INVENTORY)
            .document(DOC_ENTITLEMENTS)
            .get()
            .addOnSuccessListener { snap ->
                if (!snap.exists() || snap.data == null) {
                    onResult(UserEntitlements.defaultFree())
                } else {
                    val data = snap.data!!
                    onResult(
                        UserEntitlements(
                            ownedCharacters = stringListFromAny(data["ownedCharacters"], listOf("nira_01", "nira_01_tactical", "nira_01_bodysuit", "nira_01_casual")),
                            ownedStages = stringListFromAny(data["ownedStages"], listOf("cyberlab_calm")),
                            ownedAccessories = stringListFromAny(data["ownedAccessories"], emptyList()),
                            ownedIconPacks = stringListFromAny(data["ownedIconPacks"], emptyList()),
                            ownedItems = stringListFromAny(data["ownedItems"], emptyList()),
                            ownedThemes = stringListFromAny(data["ownedThemes"], listOf(ThemeCatalog.THEME_CYBERLAB_25D, ThemeCatalog.THEME_OBSIDIAN_SHADER, ThemeCatalog.THEME_USER_LOCAL_VIDEO)),
                            hasNiraPass = (data["hasNiraPass"] as? Boolean) ?: false,
                            fromServerDoc = true
                        )
                    )
                }
            }
            .addOnFailureListener {
                onResult(UserEntitlements.defaultFree())
            }
    }

    fun fetchPurchasesReadOnly(
        context: Context,
        uid: String,
        onResult: (List<PurchaseRecord>) -> Unit
    ) {
        val db = getFirestoreOrNull(context)
        if (db == null || uid.isBlank()) {
            onResult(emptyList())
            return
        }
        db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(SUBCOLLECTION_PURCHASES)
            .get()
            .addOnSuccessListener { querySnap ->
                val list = querySnap.documents.map { doc ->
                    PurchaseRecord(
                        orderId = doc.id,
                        productId = doc.getString("productId").orEmpty(),
                        slotType = doc.getString("slotType").orEmpty(),
                        itemId = doc.getString("itemId").orEmpty(),
                        status = doc.getString("status").orEmpty()
                    )
                }
                onResult(list)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    fun fetchCatalogReadOnly(
        context: Context,
        onResult: (List<CatalogItem>) -> Unit
    ) {
        val db = getFirestoreOrNull(context)
        if (db == null) {
            onResult(emptyList())
            return
        }
        db.collection(COLLECTION_CATALOG)
            .get()
            .addOnSuccessListener { querySnap ->
                val list = querySnap.documents.map { doc ->
                    CatalogItem(
                        docId = doc.id,
                        slotType = doc.getString("slotType").orEmpty(),
                        itemId = doc.getString("itemId").orEmpty(),
                        displayName = doc.getString("displayName") ?: doc.id,
                        version = doc.getString("version") ?: "1.0.0",
                        isFree = doc.getBoolean("isFree") ?: true,
                        minAppVersionCode = (doc.getLong("minAppVersionCode") ?: 1L).toInt()
                    )
                }
                onResult(list)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    /**
     * Google Play Store Account Deletion Compliance (V3.2.0 / VC 13):
     * Deletes user-owned Cloud Firestore documents (users/{uid}/loadouts/{loadoutId}, users/{uid}/config/livewallpaper,
     * and root users/{uid}) before FirebaseAuth.currentUser.delete().
     */
    fun deleteAllUserCloudData(
        context: Context,
        uid: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) {
            onComplete(false, "ไม่พบรหัสบัญชีสำหรับการลบข้อมูลคลาวด์")
            return
        }
        val db = getFirestoreOrNull(context)
        if (db == null) {
            onComplete(true, "Firestore ไม่ได้เชื่อมต่อ — ข้ามการลบเอกสารคลาวด์")
            return
        }
        val userRef = db.collection(COLLECTION_USERS).document(cleanUid)
        userRef.collection(SUBCOLLECTION_LOADOUTS).get()
            .addOnCompleteListener { loadoutsTask ->
                val batch = db.batch()
                if (loadoutsTask.isSuccessful && loadoutsTask.result != null) {
                    for (doc in loadoutsTask.result!!.documents) {
                        batch.delete(doc.reference)
                    }
                }
                batch.delete(userRef.collection(SUBCOLLECTION_CONFIG).document(DOC_LIVEWALLPAPER))
                batch.delete(userRef)
                batch.commit()
                    .addOnSuccessListener {
                        onComplete(true, "ลบข้อมูล Cloud Firestore ของบัญชีเรียบร้อยแล้ว")
                    }
                    .addOnFailureListener { e ->
                        onComplete(false, "ลบข้อมูล Cloud Firestore ไม่สำเร็จ: ${e.message ?: "Error"}")
                    }
            }
    }

    private fun stringListFromAny(raw: Any?, fallback: List<String>): List<String> {
        val list = raw as? List<*> ?: return fallback
        val parsed = list.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
        return if (parsed.isEmpty()) fallback else parsed
    }
}
// EOF_VERIFIED: CloudVaultRepository.kt
