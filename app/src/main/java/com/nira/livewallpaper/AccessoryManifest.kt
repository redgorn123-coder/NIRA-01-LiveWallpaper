package com.nira.livewallpaper

/**
 * Modular Accessory & Stage Prop Manifest loaded from accessories/<id>/accessory.json.
 * Supports 4 anchor slots: headAnchor, backAnchor, floatPetAnchor, pedestalFx.
 */
object AccessorySlot {
    const val HEAD_ANCHOR = "headAnchor"
    const val BACK_ANCHOR = "backAnchor"
    const val FLOAT_PET_ANCHOR = "floatPetAnchor"
    const val PEDESTAL_FX = "pedestalFx"

    val ALL: Set<String> = setOf(HEAD_ANCHOR, BACK_ANCHOR, FLOAT_PET_ANCHOR, PEDESTAL_FX)
}

data class AccessoryManifest(
    val id: String,
    val displayName: String,
    val slot: String,
    val imageFile: String,
    val offsetX: Float,
    val offsetY: Float,
    val scale: Float,
    val tintWithBattery: Boolean
) {
    val assetDir: String get() = "accessories/$id"
    val imageAssetPath: String get() = "$assetDir/$imageFile"
}
// EOF_VERIFIED: AccessoryManifest.kt
