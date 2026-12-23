package com.nira.livewallpaper

import android.app.Activity
import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallState
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Google Play In-App Updates API Coordinator (Flexible Mode + Graceful Sideload No-Op).
 * - Strictly invoked from MainActivity (NEVER inside NiraWallpaperService).
 * - Gracefully catches ERROR_APP_NOT_OWNED / sideloaded APKs without crashing or showing error noise.
 */
class PlayUpdateCoordinator(
    private val context: Context
) {
    companion object {
        const val REQ_CODE_FLEXIBLE_UPDATE = 2401
    }

    enum class UpdateUiState {
        IDLE,
        AVAILABLE,
        DOWNLOADING,
        READY_TO_INSTALL,
        SIDELOAD_NO_OP
    }

    private var appUpdateManager: AppUpdateManager? = null
    private var cachedUpdateInfo: AppUpdateInfo? = null
    private var listenerRegistered = false
    private var stateCallback: ((UpdateUiState, String) -> Unit)? = null

    private val installStateListener = InstallStateUpdatedListener { state: InstallState ->
        when (state.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                val total = state.totalBytesToDownload().coerceAtLeast(1L)
                val pct = ((state.bytesDownloaded() * 100L) / total).toInt().coerceIn(0, 100)
                WallpaperPrefs.setLastPlayUpdateStatus(context, "Downloading($pct%)")
                stateCallback?.invoke(UpdateUiState.DOWNLOADING, "กำลังดาวน์โหลดอัปเดต Play Store ($pct%)...")
            }
            InstallStatus.DOWNLOADED -> {
                WallpaperPrefs.setLastPlayUpdateStatus(context, "ReadyToInstall")
                stateCallback?.invoke(UpdateUiState.READY_TO_INSTALL, "ดาวน์โหลดอัปเดตเสร็จแล้ว — แตะเพื่อรีสตาร์ตติดตั้ง")
            }
            InstallStatus.INSTALLED -> {
                WallpaperPrefs.setLastPlayUpdateStatus(context, "Installed")
                stateCallback?.invoke(UpdateUiState.IDLE, "")
            }
            InstallStatus.FAILED, InstallStatus.CANCELED -> {
                WallpaperPrefs.setLastPlayUpdateStatus(context, "Idle")
                stateCallback?.invoke(UpdateUiState.IDLE, "")
            }
            else -> Unit
        }
    }

    fun checkForFlexibleUpdate(onStateChanged: (UpdateUiState, String) -> Unit) {
        stateCallback = onStateChanged
        try {
            val mgr = appUpdateManager ?: AppUpdateManagerFactory.create(context.applicationContext).also {
                appUpdateManager = it
            }
            if (!listenerRegistered) {
                mgr.registerListener(installStateListener)
                listenerRegistered = true
            }
            mgr.appUpdateInfo
                .addOnSuccessListener { info: AppUpdateInfo ->
                    cachedUpdateInfo = info
                    when {
                        info.installStatus() == InstallStatus.DOWNLOADED -> {
                            WallpaperPrefs.setLastPlayUpdateStatus(context, "ReadyToInstall")
                            onStateChanged(UpdateUiState.READY_TO_INSTALL, "โหลดอัปเดตเสร็จแล้ว — พร้อมรีสตาร์ตติดตั้ง")
                        }
                        info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> {
                            WallpaperPrefs.setLastPlayUpdateStatus(context, "Available(VC${info.availableVersionCode()})")
                            onStateChanged(UpdateUiState.AVAILABLE, "มีเวอร์ชันใหม่ (VC ${info.availableVersionCode()}) บน Google Play")
                        }
                        else -> {
                            WallpaperPrefs.setLastPlayUpdateStatus(context, "UpToDate")
                            onStateChanged(UpdateUiState.IDLE, "")
                        }
                    }
                }
                .addOnFailureListener { _: Exception ->
                    WallpaperPrefs.setLastPlayUpdateStatus(context, "SideloadNoOp")
                    onStateChanged(UpdateUiState.SIDELOAD_NO_OP, "")
                }
        } catch (_: Throwable) {
            WallpaperPrefs.setLastPlayUpdateStatus(context, "SideloadNoOp")
            onStateChanged(UpdateUiState.SIDELOAD_NO_OP, "")
        }
    }

    fun startFlexibleDownload(activity: Activity): Boolean {
        val mgr = appUpdateManager ?: return false
        val info = cachedUpdateInfo ?: return false
        return try {
            mgr.startUpdateFlowForResult(
                info,
                activity,
                AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build(),
                REQ_CODE_FLEXIBLE_UPDATE
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun completeFlexibleInstall(): Boolean {
        return try {
            appUpdateManager?.completeUpdate()
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun release() {
        try {
            if (listenerRegistered) {
                appUpdateManager?.unregisterListener(installStateListener)
                listenerRegistered = false
            }
        } catch (_: Throwable) {
        }
        stateCallback = null
        cachedUpdateInfo = null
    }
}
// EOF_VERIFIED: PlayUpdateCoordinator.kt
