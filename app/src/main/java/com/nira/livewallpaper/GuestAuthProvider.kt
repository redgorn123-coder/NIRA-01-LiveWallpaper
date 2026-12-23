package com.nira.livewallpaper

import android.content.Context

/**
 * Default Offline Guest Mode AuthProvider (Zero-PII, Zero Network Calls).
 * Persists an anonymous local Guest ID inside private SharedPreferences.
 */
class GuestAuthProvider(
    private val context: Context
) : AuthProvider {

    override val providerId: String = "local_guest_offline"

    override fun currentState(): AuthSession {
        val guestId = WallpaperPrefs.getOrCreateLocalGuestId(context)
        return AuthSession(
            mode = AuthMode.GUEST,
            uid = null,
            localGuestId = guestId,
            displayName = "Guest Operator",
            accountBadge = "OFFLINE GUEST • LOCAL STORAGE",
            isSyncedToCloud = false,
            lastCloudSyncAtMs = WallpaperPrefs.getLastCloudSyncAt(context)
        )
    }

    override fun signInAsGuest(): AuthSession = currentState()

    override fun signOut(): AuthSession = currentState()
}
// EOF_VERIFIED: GuestAuthProvider.kt
