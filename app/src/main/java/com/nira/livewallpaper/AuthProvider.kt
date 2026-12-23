package com.nira.livewallpaper

/**
 * Game-Style Lobby Authentication Provider Interface (Zero-PII 100%).
 * V2.3.0 -> V3.1.0: Supports seamless switching between offline GuestAuthProvider and
 * online FirebaseAuthProvider (Google Sign-In) while preserving local settings.
 */
enum class AuthMode {
    GUEST,
    ONLINE
}

data class AuthSession(
    val mode: AuthMode,
    val uid: String?,
    val localGuestId: String,
    val displayName: String,
    val accountBadge: String,
    val isSyncedToCloud: Boolean,
    val lastCloudSyncAtMs: Long = 0L
) {
    val uidShort: String
        get() = uid?.trim()?.takeIf { it.isNotEmpty() }?.take(8)?.uppercase() ?: localGuestId
}

interface AuthProvider {
    val providerId: String
    fun currentState(): AuthSession
    fun signInAsGuest(): AuthSession
    fun signOut(): AuthSession
}
// EOF_VERIFIED: AuthProvider.kt
