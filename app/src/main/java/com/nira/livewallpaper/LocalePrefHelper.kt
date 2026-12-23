package com.nira.livewallpaper

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

/**
 * Pure-Additive Bilingual Locale Helper (V3.5.6 / VC 27 — Zero AppCompat, Zero Manifest Changes).
 * - Supports Local-Only language modes: "system" (default), "en" (English), "th" (Thai).
 * - English is the default resource table (`res/values/strings.xml`), Thai is `res/values-th/strings.xml`.
 * - Works deterministically across API 26–37 via `attachBaseContext()` + `createConfigurationContext()`.
 * - Strictly Local-Only: excluded from Cloud Firestore sync via `FirestoreVaultSchema.LOCAL_ONLY_EXCLUDED_KEYS`.
 */
object LocalePrefHelper {
    const val LANG_SYSTEM = "system"
    const val LANG_EN = "en"
    const val LANG_TH = "th"

    val ALL_MODES: List<String> = listOf(LANG_SYSTEM, LANG_EN, LANG_TH)

    fun normalizeLanguageMode(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US).orEmpty()) {
            LANG_EN, "en-us", "en_us", "english" -> LANG_EN
            LANG_TH, "th-th", "th_th", "thai" -> LANG_TH
            else -> LANG_SYSTEM
        }
    }

    fun getSelectedLanguage(context: Context): String {
        return try {
            normalizeLanguageMode(WallpaperPrefs.getAppLanguage(context))
        } catch (_: Throwable) {
            LANG_SYSTEM
        }
    }

    fun setSelectedLanguage(context: Context, mode: String): String {
        val safe = normalizeLanguageMode(mode)
        WallpaperPrefs.setAppLanguage(context, safe)
        return safe
    }

    fun resolveLocaleForMode(mode: String, systemLocale: Locale = Locale.getDefault()): Locale {
        return when (normalizeLanguageMode(mode)) {
            LANG_EN -> Locale.ENGLISH
            LANG_TH -> Locale("th", "TH")
            else -> systemLocale
        }
    }

    fun isThaiEffective(context: Context): Boolean {
        return try {
            val mode = getSelectedLanguage(context)
            when (mode) {
                LANG_TH -> true
                LANG_EN -> false
                else -> {
                    val cfg = context.resources.configuration
                    val activeLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !cfg.locales.isEmpty) {
                        cfg.locales[0]
                    } else {
                        @Suppress("DEPRECATION")
                        cfg.locale ?: Locale.getDefault()
                    }
                    activeLocale.language.equals("th", ignoreCase = true)
                }
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Wraps an Activity base context (in `attachBaseContext`) or any service/widget context
     * so `getString(R.string.*)` honors the user's Local-Only language choice across API 26–37.
     */
    fun wrapContext(base: Context): Context {
        return try {
            val mode = getSelectedLanguage(base)
            if (mode == LANG_SYSTEM) {
                return base
            }
            val targetLocale = resolveLocaleForMode(mode)
            val config = Configuration(base.resources.configuration)
            config.setLocale(targetLocale)
            config.setLayoutDirection(targetLocale)
            base.createConfigurationContext(config)
        } catch (_: Throwable) {
            base
        }
    }

    fun localizedContext(context: Context): Context = wrapContext(context)
}
// EOF_VERIFIED: LocalePrefHelper.kt
