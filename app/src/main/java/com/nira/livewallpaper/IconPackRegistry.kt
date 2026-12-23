package com.nira.livewallpaper

import android.content.Intent
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings

/**
 * Curated Registry of 20 Core Home Screen Vector Icons (V3.4.5 / VC 21).
 * - Zero Heavy PNG Bloat: all 20 icons render procedurally via IconPackVectorRenderer.
 * - Zero QUERY_ALL_PACKAGES: resolves strictly via explicit <queries> packages & standard Android categories.
 */
enum class VectorGlyphType {
    PHONE,
    MESSAGES,
    CAMERA,
    GALLERY,
    BROWSER,
    YOUTUBE,
    LINE,
    SETTINGS,
    CLOCK,
    CALENDAR,
    CALCULATOR,
    MUSIC,
    MAPS,
    MAIL,
    FILES,
    NOTES,
    CONTACTS,
    WEATHER,
    STORE,
    NIRA_AI
}

enum class IconLaunchMode {
    PACKAGE_OR_CATEGORY,
    PACKAGE_ONLY,
    ACTION_INTENT,
    CATEGORY_APP,
    NIRA_WEATHER_TAB,
    EXTERNAL_URL
}

data class CuratedVectorAppItem(
    val id: String,
    val labelTh: String,
    val labelEn: String,
    val glyphType: VectorGlyphType,
    val launchMode: IconLaunchMode,
    val targetPackages: List<String> = emptyList(),
    val intentAction: String? = null,
    val intentCategory: String? = null,
    val externalUrl: String? = null
)

object IconPackRegistry {

    const val EXTRA_OPEN_NIRA_TAB = "nira_open_tab"
    const val TAB_WEATHER_TARGET = "weather"

    val CURATED_20_APPS: List<CuratedVectorAppItem> = listOf(
        CuratedVectorAppItem(
            id = "phone",
            labelTh = "โทรศัพท์",
            labelEn = "Phone",
            glyphType = VectorGlyphType.PHONE,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = Intent.ACTION_DIAL
        ),
        CuratedVectorAppItem(
            id = "messages",
            labelTh = "ข้อความ",
            labelEn = "Messages",
            glyphType = VectorGlyphType.MESSAGES,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_MESSAGING
        ),
        CuratedVectorAppItem(
            id = "camera",
            labelTh = "กล้อง",
            labelEn = "Camera",
            glyphType = VectorGlyphType.CAMERA,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        ),
        CuratedVectorAppItem(
            id = "gallery",
            labelTh = "แกลเลอรี",
            labelEn = "Gallery",
            glyphType = VectorGlyphType.GALLERY,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_GALLERY
        ),
        CuratedVectorAppItem(
            id = "browser",
            labelTh = "เว็บ / Chrome",
            labelEn = "Browser",
            glyphType = VectorGlyphType.BROWSER,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.android.chrome"),
            intentCategory = Intent.CATEGORY_APP_BROWSER
        ),
        CuratedVectorAppItem(
            id = "youtube",
            labelTh = "YouTube",
            labelEn = "YouTube",
            glyphType = VectorGlyphType.YOUTUBE,
            launchMode = IconLaunchMode.PACKAGE_ONLY,
            targetPackages = listOf("com.google.android.youtube")
        ),
        CuratedVectorAppItem(
            id = "line",
            labelTh = "LINE",
            labelEn = "LINE",
            glyphType = VectorGlyphType.LINE,
            launchMode = IconLaunchMode.PACKAGE_ONLY,
            targetPackages = listOf("jp.naver.line.android")
        ),
        CuratedVectorAppItem(
            id = "settings",
            labelTh = "ตั้งค่า",
            labelEn = "Settings",
            glyphType = VectorGlyphType.SETTINGS,
            launchMode = IconLaunchMode.ACTION_INTENT,
            intentAction = Settings.ACTION_SETTINGS
        ),
        CuratedVectorAppItem(
            id = "clock",
            labelTh = "นาฬิกา",
            labelEn = "Clock",
            glyphType = VectorGlyphType.CLOCK,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.deskclock", "com.android.BBKClock", "com.android.deskclock"),
            intentAction = AlarmClock.ACTION_SHOW_ALARMS
        ),
        CuratedVectorAppItem(
            id = "calendar",
            labelTh = "ปฏิทิน",
            labelEn = "Calendar",
            glyphType = VectorGlyphType.CALENDAR,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_CALENDAR
        ),
        CuratedVectorAppItem(
            id = "calculator",
            labelTh = "เครื่องคิดเลข",
            labelEn = "Calculator",
            glyphType = VectorGlyphType.CALCULATOR,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_CALCULATOR
        ),
        CuratedVectorAppItem(
            id = "music",
            labelTh = "เพลง",
            labelEn = "Music",
            glyphType = VectorGlyphType.MUSIC,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_MUSIC
        ),
        CuratedVectorAppItem(
            id = "maps",
            labelTh = "แผนที่",
            labelEn = "Maps",
            glyphType = VectorGlyphType.MAPS,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.apps.maps"),
            intentCategory = Intent.CATEGORY_APP_MAPS
        ),
        CuratedVectorAppItem(
            id = "mail",
            labelTh = "อีเมล / Gmail",
            labelEn = "Mail",
            glyphType = VectorGlyphType.MAIL,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.gm"),
            intentCategory = Intent.CATEGORY_APP_EMAIL
        ),
        CuratedVectorAppItem(
            id = "files",
            labelTh = "ไฟล์",
            labelEn = "Files",
            glyphType = VectorGlyphType.FILES,
            launchMode = IconLaunchMode.PACKAGE_OR_CATEGORY,
            targetPackages = listOf("com.google.android.apps.nbu.files", "com.android.filemanager", "com.google.android.documentsui", "com.android.documentsui"),
            intentAction = Intent.ACTION_GET_CONTENT
        ),
        CuratedVectorAppItem(
            id = "notes",
            labelTh = "โน้ต",
            labelEn = "Notes",
            glyphType = VectorGlyphType.NOTES,
            launchMode = IconLaunchMode.PACKAGE_ONLY,
            targetPackages = listOf("com.google.android.keep", "com.vivo.notes", "com.android.notes")
        ),
        CuratedVectorAppItem(
            id = "contacts",
            labelTh = "รายชื่อ",
            labelEn = "Contacts",
            glyphType = VectorGlyphType.CONTACTS,
            launchMode = IconLaunchMode.CATEGORY_APP,
            intentCategory = Intent.CATEGORY_APP_CONTACTS
        ),
        CuratedVectorAppItem(
            id = "weather",
            labelTh = "สภาพอากาศ",
            labelEn = "Weather",
            glyphType = VectorGlyphType.WEATHER,
            launchMode = IconLaunchMode.NIRA_WEATHER_TAB
        ),
        CuratedVectorAppItem(
            id = "store",
            labelTh = "Play Store",
            labelEn = "Store",
            glyphType = VectorGlyphType.STORE,
            launchMode = IconLaunchMode.PACKAGE_ONLY,
            targetPackages = listOf("com.android.vending")
        ),
        CuratedVectorAppItem(
            id = "nira_ai",
            labelTh = "NIRA AI",
            labelEn = "NIRA AI",
            glyphType = VectorGlyphType.NIRA_AI,
            launchMode = IconLaunchMode.EXTERNAL_URL,
            externalUrl = SmartDockStateManager.NIRA_EXECUTIVE_AI_PWA_URL
        )
    )

    fun findById(id: String?): CuratedVectorAppItem? {
        val clean = id?.trim().orEmpty()
        return CURATED_20_APPS.firstOrNull { item: CuratedVectorAppItem ->
            item.id.equals(clean, ignoreCase = true)
        }
    }
}
// EOF_VERIFIED: IconPackRegistry.kt
