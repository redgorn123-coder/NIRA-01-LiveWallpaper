package com.nira.livewallpaper.review

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory
import com.nira.livewallpaper.WallpaperPrefs
import com.nira.livewallpaper.ranking.LocalRankTracker

/**
 * Polite Google Play In-App Review Coordinator (Queue 7B • V3.6.4 / VC 35).
 *
 * - Strictly 100% milestone + cooldown driven (Zero sentiment filtering).
 * - Eligible ONLY when `(activeDaysCount >= 3 || customThemesCreated >= 1)`
 *   AND `nowMs - lastPromptMs >= 30 days`.
 * - Strictly decoupled from in-app issue/suggestion boxes and invoked ONLY from `MainActivity`
 *   (NEVER inside `NiraWallpaperService`).
 * - Sideload & non-Play-Services safe: catches all exceptions and fails as a silent No-Op.
 */
object PlayInAppReviewHelper {

    const val MIN_ACTIVE_DAYS = 3
    const val MIN_CUSTOM_THEMES = 1
    const val COOLDOWN_30_DAYS_MS = 30L * 24L * 60L * 60L * 1000L

    /**
     * Pure-JVM deterministic eligibility check.
     */
    fun isEligibleForReview(
        activeDaysCount: Int,
        customThemesCreated: Int,
        lastPromptMs: Long,
        nowMs: Long
    ): Boolean {
        if (nowMs <= 0L) return false
        val milestoneReached = (activeDaysCount >= MIN_ACTIVE_DAYS) ||
            (customThemesCreated >= MIN_CUSTOM_THEMES)
        if (!milestoneReached) return false
        if (lastPromptMs <= 0L) return true
        if (nowMs < lastPromptMs) return false
        return (nowMs - lastPromptMs) >= COOLDOWN_30_DAYS_MS
    }

    /**
     * Politely requests the Google Play In-App Review sheet when milestone & 30-day cooldown are met.
     * Always fails silently on sideloaded APKs or devices without Play Store.
     */
    fun maybeRequestReviewIfEligible(
        activity: Activity,
        rankState: LocalRankTracker.RankState = LocalRankTracker.readState(activity.applicationContext),
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val appCtx = activity.applicationContext
        val lastPromptMs = WallpaperPrefs.getReviewLastPromptMs(appCtx)
        if (!isEligibleForReview(
                activeDaysCount = rankState.activeDaysCount,
                customThemesCreated = rankState.customThemesCreated,
                lastPromptMs = lastPromptMs,
                nowMs = nowMs
            )
        ) {
            return false
        }
        return try {
            val reviewManager = ReviewManagerFactory.create(appCtx)
            val requestTask = reviewManager.requestReviewFlow()
            requestTask.addOnCompleteListener { task ->
                try {
                    if (task.isSuccessful && !activity.isFinishing && !activity.isDestroyed) {
                        val reviewInfo = task.result
                        if (reviewInfo != null) {
                            WallpaperPrefs.setReviewLastPromptMs(appCtx, nowMs)
                            reviewManager.launchReviewFlow(activity, reviewInfo)
                        }
                    }
                } catch (_: Throwable) {
                    // Silent No-Op on sideloaded APKs or Play Store unavailability
                }
            }
            true
        } catch (_: Throwable) {
            // Silent No-Op on sideloaded APKs or missing Play Services
            false
        }
    }
}
// EOF_VERIFIED: PlayInAppReviewHelper.kt
