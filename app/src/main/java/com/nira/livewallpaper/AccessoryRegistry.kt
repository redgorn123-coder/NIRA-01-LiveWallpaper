package com.nira.livewallpaper

import android.content.Context
import org.json.JSONObject

/**
 * Auto-discovers modular accessory packs across both active OTA patches and bundled APK assets
 * via PatchAssetResolver (accessories/<id>/accessory.json).
 */
object AccessoryRegistry {
    private const val ACCESSORIES_ROOT = "accessories"

    fun listAccessories(context: Context): List<AccessoryManifest> {
        val result = mutableListOf<AccessoryManifest>()
        val dirs = PatchAssetResolver.listMergedSubdirs(context, ACCESSORIES_ROOT)
        for (dirName in dirs) {
            val manifestPath = "$ACCESSORIES_ROOT/$dirName/accessory.json"
            val parsed = parseManifestSafe(context, dirName, manifestPath)
            if (parsed != null) {
                result.add(parsed)
            }
        }
        return result
    }

    fun getEquippedAccessories(context: Context): Map<String, String> {
        return WallpaperPrefs.getEquippedAccessoriesMap(context)
    }

    fun equipAccessory(context: Context, slot: String, accessoryId: String?) {
        if (slot !in AccessorySlot.ALL) return
        WallpaperPrefs.setEquippedAccessory(context, slot, accessoryId)
    }

    private fun parseManifestSafe(
        context: Context,
        folderId: String,
        manifestPath: String
    ): AccessoryManifest? {
        return try {
            val raw = PatchAssetResolver.readTextAsset(context, manifestPath) ?: return null
            val obj = JSONObject(raw)
            val id = obj.optString("id", folderId).trim().ifEmpty { folderId }
            val displayName = obj.optString("displayName", id).trim().ifEmpty { id }
            val rawSlot = obj.optString("slot", AccessorySlot.HEAD_ANCHOR).trim()
            val slot = if (rawSlot in AccessorySlot.ALL) rawSlot else AccessorySlot.HEAD_ANCHOR
            val imageFile = obj.optString("imageFile", "prop.png").trim().ifEmpty { "prop.png" }
            val offsetX = obj.optDouble("offsetX", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
            val offsetY = obj.optDouble("offsetY", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
            val scale = obj.optDouble("scale", 0.25).toFloat().coerceIn(0.05f, 1.25f)
            val tintWithBattery = obj.optBoolean("tintWithBattery", true)
            AccessoryManifest(
                id = id,
                displayName = displayName,
                slot = slot,
                imageFile = imageFile,
                offsetX = offsetX,
                offsetY = offsetY,
                scale = scale,
                tintWithBattery = tintWithBattery
            )
        } catch (_: Exception) {
            null
        }
    }
}
// EOF_VERIFIED: AccessoryRegistry.kt
