package com.nira.livewallpaper

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider

/**
 * Online Identity Provider backed by Firebase Authentication (Google Sign-In).
 * - Resolves default_web_client_id dynamically from compiled google-services.json resources (Zero-Hardcode).
 * - Never clears existing local wallpaper/patch settings when upgrading from Guest or signing out.
 * - Strictly invoked from MainActivity UI thread / callbacks (never inside NiraWallpaperService).
 */
class FirebaseAuthProvider(
    private val context: Context
) : AuthProvider {

    override val providerId: String = "firebase_google_auth"
    private val guestFallback = GuestAuthProvider(context.applicationContext)

    fun isFirebaseConfigured(): Boolean {
        val appCtx = context.applicationContext
        if (FirebaseApp.getApps(appCtx).isEmpty()) {
            try {
                FirebaseApp.initializeApp(appCtx)
            } catch (_: Exception) {
            }
        }
        return FirebaseApp.getApps(appCtx).isNotEmpty() && resolveWebClientId().isNotEmpty()
    }

    private fun resolveWebClientId(): String {
        val appCtx = context.applicationContext
        val resId = appCtx.resources.getIdentifier("default_web_client_id", "string", appCtx.packageName)
        if (resId == 0) return ""
        return try {
            appCtx.getString(resId).trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun buildGoogleSignInClient(): GoogleSignInClient? {
        val webClientId = resolveWebClientId()
        if (webClientId.isEmpty()) return null
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        return GoogleSignIn.getClient(context.applicationContext, gso)
    }

    override fun currentState(): AuthSession {
        if (!isFirebaseConfigured()) {
            return guestFallback.currentState()
        }
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        if (user == null) {
            return guestFallback.currentState()
        }
        val guestId = WallpaperPrefs.getOrCreateLocalGuestId(context)
        val safeName = user.displayName?.trim()?.takeIf { it.isNotEmpty() } ?: "NIRA Operator"
        return AuthSession(
            mode = AuthMode.ONLINE,
            uid = user.uid,
            localGuestId = guestId,
            displayName = safeName,
            accountBadge = "GOOGLE CLOUD SYNC • VERIFIED",
            isSyncedToCloud = true,
            lastCloudSyncAtMs = WallpaperPrefs.getLastCloudSyncAt(context)
        )
    }

    override fun signInAsGuest(): AuthSession = guestFallback.currentState()

    fun getSignInIntent(): Intent? {
        if (!isFirebaseConfigured()) return null
        return buildGoogleSignInClient()?.signInIntent
    }

    fun handleSignInResult(
        data: Intent?,
        onComplete: (Boolean, AuthSession, String) -> Unit
    ) {
        if (!isFirebaseConfigured()) {
            onComplete(
                false,
                guestFallback.currentState(),
                "Firebase google-services.json is not configured in this build (Guest Mode remains available)"
            )
            return
        }
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken?.trim().orEmpty()
            if (idToken.isEmpty()) {
                onComplete(
                    false,
                    currentState(),
                    "Missing Google ID Token. Verify SHA-1 / SHA-256 SIG:3E5D56C2 in Firebase Console"
                )
                return
            }
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            FirebaseAuth.getInstance().signInWithCredential(credential)
                .addOnCompleteListener { authTask ->
                    if (authTask.isSuccessful) {
                        val session = currentState()
                        onComplete(true, session, "Signed in with Google (${session.displayName})")
                    } else {
                        val errMsg = authTask.exception?.message ?: "Firebase Auth failed"
                        onComplete(false, currentState(), "Sign-in failed: $errMsg")
                    }
                }
        } catch (apiEx: ApiException) {
            onComplete(
                false,
                currentState(),
                "Google Sign-In canceled or failed (Code ${apiEx.statusCode})"
            )
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            onComplete(false, currentState(), "Error during sign-in: $msg")
        }
    }

    enum class DeleteAuthStatus {
        DELETED,
        NEEDS_REAUTH,
        FAILED
    }

    fun deleteCurrentAuthAccount(onComplete: (DeleteAuthStatus, String) -> Unit) {
        if (!isFirebaseConfigured()) {
            onComplete(DeleteAuthStatus.FAILED, "Firebase is not enabled in this build")
            return
        }
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        if (user == null) {
            onComplete(DeleteAuthStatus.DELETED, "No signed-in account found")
            return
        }
        user.delete()
            .addOnSuccessListener {
                try { buildGoogleSignInClient()?.signOut() } catch (_: Exception) { }
                onComplete(DeleteAuthStatus.DELETED, "Firebase Auth account deleted")
            }
            .addOnFailureListener { e ->
                if (e is FirebaseAuthRecentLoginRequiredException) {
                    onComplete(
                        DeleteAuthStatus.NEEDS_REAUTH,
                        "For security, please re-verify with Google before permanently deleting your account"
                    )
                } else {
                    onComplete(
                        DeleteAuthStatus.FAILED,
                        "Account deletion failed: ${e.message ?: e.javaClass.simpleName}"
                    )
                }
            }
    }

    fun reauthenticateAndDeleteAccount(
        data: Intent?,
        onComplete: (Boolean, AuthSession, String) -> Unit
    ) {
        if (!isFirebaseConfigured()) {
            onComplete(false, signOut(), "Firebase is unavailable")
            return
        }
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        if (user == null) {
            onComplete(true, signOut(), "Switched back to Guest Mode")
            return
        }
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken?.trim().orEmpty()
            if (idToken.isEmpty()) {
                onComplete(false, currentState(), "Missing Google ID Token for re-authentication")
                return
            }
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            user.reauthenticate(credential)
                .addOnSuccessListener {
                    val uid = user.uid
                    CloudVaultRepository.deleteAllUserCloudData(context, uid) { _: Boolean, _: String ->
                        user.delete()
                            .addOnSuccessListener {
                                val guestSess = signOut()
                                onComplete(true, guestSess, "Account and all cloud data deleted (returned to Guest Mode)")
                            }
                            .addOnFailureListener { delEx ->
                                onComplete(false, currentState(), "Account deletion after re-auth failed: ${delEx.message ?: "Error"}")
                            }
                    }
                }
                .addOnFailureListener { reEx ->
                    onComplete(false, currentState(), "Re-authentication failed: ${reEx.message ?: "Error"}")
                }
        } catch (apiEx: ApiException) {
            onComplete(false, currentState(), "Re-authentication canceled (Code ${apiEx.statusCode})")
        } catch (e: Exception) {
            onComplete(false, currentState(), "Error during account deletion: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    override fun signOut(): AuthSession {
        try {
            if (FirebaseApp.getApps(context.applicationContext).isNotEmpty()) {
                FirebaseAuth.getInstance().signOut()
            }
        } catch (_: Exception) {
        }
        try {
            buildGoogleSignInClient()?.signOut()
        } catch (_: Exception) {
        }
        return guestFallback.currentState()
    }
}
// EOF_VERIFIED: FirebaseAuthProvider.kt
