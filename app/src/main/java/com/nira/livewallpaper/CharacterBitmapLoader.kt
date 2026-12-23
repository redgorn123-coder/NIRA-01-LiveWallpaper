package com.nira.livewallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap

/**
 * Modular Character & Stage Bitmap Loader (Phase 2.1 Approach A -> V3.1.0 2.5D Everyday).
 * - Preserves 100% of V3.0.2 True Alpha Cutout Auto-Detector (8x8 corners + 24x24 global grid),
 *   2-ring feathered BFS border flood-fill fallback, and V3.0.0 AlphaMode Probe Fix (premultiplied = true).
 * - Adds V3.1.0 loaders for shared 2.5D maps (depth.png / maps_packed.png R=depth G=emissive B=sway,
 *   normal.png, emissive.png, smile.png) via nira_01_shared/ with graceful fallback to nira_01/body.png.
 */
object CharacterBitmapLoader {
    // Compact 3-entry Bitmap LruCache (cyberlab_calm.png, body.png, poster.webp) eliminates +63 MB GC spikes on switch
    private const val BITMAP_CACHE_MAX_ENTRIES = 3
    private val bitmapLruCache = LruCache<String, Bitmap>(BITMAP_CACHE_MAX_ENTRIES)
    private val cachedBitmapIdentitySet = HashSet<Int>()
    private val approachStatusCache = ConcurrentHashMap<String, ApproachAAssetStatus>()

    fun clearBitmapCache() {
        synchronized(bitmapLruCache) {
            bitmapLruCache.evictAll()
            cachedBitmapIdentitySet.clear()
        }
        approachStatusCache.clear()
    }

    fun recycleIfUncached(bitmap: Bitmap?) {
        if (bitmap == null || bitmap.isRecycled) return
        val idHash = System.identityHashCode(bitmap)
        val isCached = synchronized(bitmapLruCache) { idHash in cachedBitmapIdentitySet }
        if (!isCached) {
            try { bitmap.recycle() } catch (_: Throwable) { }
        }
    }

    private fun getCachedBitmap(cacheKey: String): Bitmap? {
        synchronized(bitmapLruCache) {
            val bmp = bitmapLruCache.get(cacheKey)
            if (bmp != null && !bmp.isRecycled) return bmp
            if (bmp != null) bitmapLruCache.remove(cacheKey)
            return null
        }
    }

    private fun putCachedBitmap(cacheKey: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        synchronized(bitmapLruCache) {
            bitmapLruCache.put(cacheKey, bitmap)
            cachedBitmapIdentitySet.clear()
            for (v in bitmapLruCache.snapshot().values) {
                cachedBitmapIdentitySet.add(System.identityHashCode(v))
            }
        }
    }

    data class LoadedCharacterResult(
        val bitmap: Bitmap,
        val isTrueAlpha: Boolean,
        val isPlaceholder: Boolean,
        val statusLabel: String
    )

    data class LoadedDepthMapsResult(
        val bitmap: Bitmap?,
        val isPackedRgb: Boolean
    )

    data class ApproachAAssetStatus(
        val bodySourceLabel: String,
        val hasBlinkAsset: Boolean,
        val hasSwayMaskAsset: Boolean,
        val hasSmileAsset: Boolean,
        val hasDepthOrPackedAsset: Boolean,
        val isPackedRgbMaps: Boolean,
        val hasNormalAsset: Boolean,
        val hasEmissiveAsset: Boolean,
        val isTrueAlphaBody: Boolean
    )

    fun loadStageBitmap(context: Context, assetPath: String, maxDim: Int = 1600): Bitmap {
        val patchTs = WallpaperPrefs.getActivePatchUpdatedAt(context)
        val cacheKey = "stage|$assetPath|$maxDim|$patchTs"
        getCachedBitmap(cacheKey)?.let { return it }
        val decoded = decodeBoundedAsset(context, assetPath, maxDim, premultiplied = true)
            ?: decodeBoundedAsset(context, WallpaperPrefs.DEFAULT_STAGE_ASSET, maxDim, premultiplied = true)
        if (decoded != null) {
            putCachedBitmap(cacheKey, decoded)
            return decoded
        }
        return createFallbackStageBitmap(720, 1280)
    }

    fun loadCharacterBody(
        context: Context,
        manifest: CharacterManifest,
        maxDim: Int = 1600
    ): LoadedCharacterResult {
        val resolvedPath = PatchAssetResolver.resolveCharacterBodyPath(context, manifest.id, manifest.bodyImage)
        val patchTs = WallpaperPrefs.getActivePatchUpdatedAt(context)
        val cacheKey = "body|$resolvedPath|${manifest.trueAlpha}|$maxDim|$patchTs"
        getCachedBitmap(cacheKey)?.let { cachedBmp ->
            val trueA = manifest.trueAlpha && detectTrueAlpha(cachedBmp)
            return LoadedCharacterResult(
                bitmap = cachedBmp,
                isTrueAlpha = trueA,
                isPlaceholder = false,
                statusLabel = if (trueA) "True Alpha Active (Cached)" else "Legacy BFS Fallback (Cached)"
            )
        }
        val raw = decodeBoundedAsset(context, resolvedPath, maxDim, premultiplied = false)
            ?: decodeBoundedAsset(context, "characters/nira_01/body.png", maxDim, premultiplied = false)
        if (raw == null) {
            return LoadedCharacterResult(
                bitmap = createFallbackSilhouetteBitmap(512, 1024),
                isTrueAlpha = false,
                isPlaceholder = true,
                statusLabel = "Fallback Silhouette"
            )
        }
        val detectedTrueAlpha = manifest.trueAlpha && detectTrueAlpha(raw)
        return if (detectedTrueAlpha) {
            putCachedBitmap(cacheKey, raw)
            LoadedCharacterResult(
                bitmap = raw,
                isTrueAlpha = true,
                isPlaceholder = false,
                statusLabel = "True Alpha Active"
            )
        } else {
            val processed = applyLegacyBorderBlackKeyBfs(raw)
            if (processed !== raw && !raw.isRecycled) raw.recycle()
            putCachedBitmap(cacheKey, processed)
            LoadedCharacterResult(
                bitmap = processed,
                isTrueAlpha = false,
                isPlaceholder = false,
                statusLabel = "Legacy BFS Fallback"
            )
        }
    }

    fun loadOptionalBlinkBitmap(
        context: Context,
        manifest: CharacterManifest,
        targetWidth: Int,
        targetHeight: Int,
        bodyIsTrueAlpha: Boolean
    ): Bitmap? {
        val fileName = manifest.blinkImage?.takeIf { it.isNotBlank() } ?: return null
        val path = PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, fileName) ?: return null
        val raw = decodeBoundedAsset(context, path, maxOf(targetWidth, targetHeight), premultiplied = false)
            ?: return null
        val prepared = if (bodyIsTrueAlpha && detectTrueAlpha(raw)) {
            raw
        } else {
            val bfs = applyLegacyBorderBlackKeyBfs(raw)
            if (bfs !== raw && !raw.isRecycled) raw.recycle()
            bfs
        }
        return matchDimensionsSafe(prepared, targetWidth, targetHeight, premultiplied = false)
    }

    fun loadOptionalSmileBitmap(
        context: Context,
        manifest: CharacterManifest,
        targetWidth: Int,
        targetHeight: Int,
        bodyIsTrueAlpha: Boolean
    ): Bitmap? {
        val fileName = manifest.smileImage?.takeIf { it.isNotBlank() } ?: return null
        val path = PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, fileName) ?: return null
        val raw = decodeBoundedAsset(context, path, maxOf(targetWidth, targetHeight), premultiplied = false)
            ?: return null
        val prepared = if (bodyIsTrueAlpha && detectTrueAlpha(raw)) {
            raw
        } else {
            val bfs = applyLegacyBorderBlackKeyBfs(raw)
            if (bfs !== raw && !raw.isRecycled) raw.recycle()
            bfs
        }
        return matchDimensionsSafe(prepared, targetWidth, targetHeight, premultiplied = false)
    }

    fun loadOptionalSwayMaskBitmap(
        context: Context,
        manifest: CharacterManifest,
        maxDim: Int = 512
    ): Bitmap? {
        val fileName = manifest.swayMask?.takeIf { it.isNotBlank() } ?: return null
        val path = PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, fileName) ?: return null
        return decodeBoundedAsset(context, path, maxDim, premultiplied = true)
    }

    /**
     * Loads maps_packed.png (R=depth, G=emissive, B=sway) if present in skin or nira_01_shared/,
     * otherwise loads standalone depth.png. Keeps GLES 2.0 Texture Units <= 7.
     */
    fun loadOptionalDepthOrPackedBitmap(
        context: Context,
        manifest: CharacterManifest,
        maxDim: Int = 512
    ): LoadedDepthMapsResult {
        val packedName = manifest.packedMaps?.takeIf { it.isNotBlank() }
        if (packedName != null) {
            val packedPath = PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, packedName)
            if (packedPath != null) {
                val bmp = decodeBoundedAsset(context, packedPath, maxDim, premultiplied = true)
                if (bmp != null) return LoadedDepthMapsResult(bmp, isPackedRgb = true)
            }
        }
        val depthName = manifest.depthMap?.takeIf { it.isNotBlank() }
        if (depthName != null) {
            val depthPath = PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, depthName)
            if (depthPath != null) {
                val bmp = decodeBoundedAsset(context, depthPath, maxDim, premultiplied = true)
                if (bmp != null) return LoadedDepthMapsResult(bmp, isPackedRgb = false)
            }
        }
        return LoadedDepthMapsResult(null, isPackedRgb = false)
    }

    fun loadOptionalNormalBitmap(
        context: Context,
        manifest: CharacterManifest,
        maxDim: Int = 512
    ): Bitmap? {
        val fileName = manifest.normalMap?.takeIf { it.isNotBlank() } ?: return null
        val path = PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, fileName) ?: return null
        return decodeBoundedAsset(context, path, maxDim, premultiplied = true)
    }

    fun loadOptionalEmissiveBitmap(
        context: Context,
        manifest: CharacterManifest,
        maxDim: Int = 512
    ): Bitmap? {
        val fileName = manifest.emissiveMap?.takeIf { it.isNotBlank() } ?: return null
        val path = PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, fileName) ?: return null
        return decodeBoundedAsset(context, path, maxDim, premultiplied = true)
    }

    /**
     * Lightweight inspector for MainActivity Diagnostics (V3.0.0 AlphaMode Probe Fix preserved 100%).
     */
    fun inspectApproachAAssetStatus(context: Context, manifest: CharacterManifest): ApproachAAssetStatus {
        val patchTs = WallpaperPrefs.getActivePatchUpdatedAt(context)
        val statusKey = "${manifest.id}|$patchTs"
        approachStatusCache[statusKey]?.let { return it }
        val hasBlink = manifest.blinkImage?.let {
            PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, it) != null
        } ?: false
        val hasSway = manifest.swayMask?.let {
            PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, it) != null
        } ?: false
        val hasSmile = manifest.smileImage?.let {
            PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, it) != null
        } ?: false
        val hasPacked = manifest.packedMaps?.let {
            PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, it) != null
        } ?: false
        val hasDepth = hasPacked || (manifest.depthMap?.let {
            PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, it) != null
        } ?: false)
        val hasNormal = manifest.normalMap?.let {
            PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, it) != null
        } ?: false
        val hasEmissive = hasPacked || (manifest.emissiveMap?.let {
            PatchAssetResolver.resolveCharacterOrSharedPath(context, manifest.id, it) != null
        } ?: false)

        val resolvedPath = PatchAssetResolver.resolveCharacterBodyPath(context, manifest.id, manifest.bodyImage)
        val probe = decodeBoundedAsset(context, resolvedPath, maxDim = 256, premultiplied = true)
            ?: decodeBoundedAsset(context, "characters/nira_01/body.png", maxDim = 256, premultiplied = true)
        if (probe == null) {
            return ApproachAAssetStatus(
                bodySourceLabel = "Fallback Silhouette",
                hasBlinkAsset = hasBlink,
                hasSwayMaskAsset = hasSway,
                hasSmileAsset = hasSmile,
                hasDepthOrPackedAsset = hasDepth,
                isPackedRgbMaps = hasPacked,
                hasNormalAsset = hasNormal,
                hasEmissiveAsset = hasEmissive,
                isTrueAlphaBody = false
            )
        }
        val isTrueAlpha = manifest.trueAlpha && detectTrueAlpha(probe)
        if (!probe.isRecycled) probe.recycle()
        val status = ApproachAAssetStatus(
            bodySourceLabel = if (isTrueAlpha) "True Alpha Active" else "Legacy BFS Fallback",
            hasBlinkAsset = hasBlink,
            hasSwayMaskAsset = hasSway,
            hasSmileAsset = hasSmile,
            hasDepthOrPackedAsset = hasDepth,
            isPackedRgbMaps = hasPacked,
            hasNormalAsset = hasNormal,
            hasEmissiveAsset = hasEmissive,
            isTrueAlphaBody = isTrueAlpha
        )
        approachStatusCache[statusKey] = status
        return status
    }

    /**
     * True Alpha Cutout Auto-Detector (Exact V3.0.2 8x8 Corner Blocks + 24x24 Global Grid).
     */
    fun detectTrueAlpha(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return false

        val cornerPatch = 8.coerceAtMost(minOf(w, h) / 4).coerceAtLeast(2)
        val corners = arrayOf(
            intArrayOf(0, 0),
            intArrayOf(w - cornerPatch, 0),
            intArrayOf(0, h - cornerPatch),
            intArrayOf(w - cornerPatch, h - cornerPatch)
        )
        var transparentCorners = 0
        for (c in corners) {
            var cTransparent = 0
            var cTotal = 0
            for (dy in 0 until cornerPatch step 2) {
                for (dx in 0 until cornerPatch step 2) {
                    val a = (bitmap.getPixel(c[0] + dx, c[1] + dy) ushr 24) and 0xFF
                    if (a < 32) cTransparent++
                    cTotal++
                }
            }
            if (cTotal > 0 && cTransparent * 100 >= cTotal * 70) {
                transparentCorners++
            }
        }
        if (transparentCorners < 2) return false

        val gridSteps = 24
        var transparentSamples = 0
        var opaqueSamples = 0
        var totalSamples = 0
        for (gy in 0 until gridSteps) {
            val y = ((gy + 0.5f) * h / gridSteps).toInt().coerceIn(0, h - 1)
            for (gx in 0 until gridSteps) {
                val x = ((gx + 0.5f) * w / gridSteps).toInt().coerceIn(0, w - 1)
                val a = (bitmap.getPixel(x, y) ushr 24) and 0xFF
                if (a < 24) transparentSamples++ else if (a > 200) opaqueSamples++
                totalSamples++
            }
        }
        val transparentRatio = if (totalSamples > 0) transparentSamples.toFloat() / totalSamples else 0f
        return transparentRatio >= 0.08f && opaqueSamples >= 12
    }

    private fun decodeBoundedAsset(
        context: Context,
        assetPath: String,
        maxDim: Int,
        premultiplied: Boolean
    ): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val probeStream = PatchAssetResolver.openAsset(context, assetPath) ?: return null
            probeStream.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var inSample = 1
            while ((srcW / inSample) > maxDim * 2 || (srcH / inSample) > maxDim * 2) {
                inSample *= 2
            }
            if (!premultiplied) {
                while ((srcW / inSample) > maxDim || (srcH / inSample) > maxDim) {
                    inSample *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = inSample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
                inPremultiplied = premultiplied
            }
            val dataStream = PatchAssetResolver.openAsset(context, assetPath) ?: return null
            val decoded = dataStream.use { BitmapFactory.decodeStream(it, null, decodeOpts) } ?: return null

            if (premultiplied && (decoded.width > maxDim || decoded.height > maxDim)) {
                val ratio = maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
                val dstW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val dstH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, dstW, dstH, true)
                if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
                scaled
            } else {
                decoded
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun matchDimensionsSafe(
        src: Bitmap,
        targetW: Int,
        targetH: Int,
        premultiplied: Boolean
    ): Bitmap {
        if (src.width == targetW && src.height == targetH) return src
        if (!premultiplied && !src.isPremultiplied) {
            return src
        }
        return try {
            val scaled = Bitmap.createScaledBitmap(src, targetW, targetH, true)
            if (scaled !== src && !src.isRecycled) src.recycle()
            scaled
        } catch (_: Exception) {
            src
        }
    }

    /**
     * Safe Legacy Border-Connected Dark-Background Removal (BFS Flood-Fill + 2-Ring Feather).
     */
    private fun applyLegacyBorderBlackKeyBfs(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val bgMask = ByteArray(total)
        val queue = IntArray(total)
        var qHead = 0
        var qTail = 0

        fun isOuterDarkBg(idx: Int): Boolean {
            val px = pixels[idx]
            val a = (px ushr 24) and 0xFF
            if (a < 24) return true
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val maxC = maxOf(r, maxOf(g, b))
            val minC = minOf(r, minOf(g, b))
            val luma = (r * 77 + g * 150 + b * 29) ushr 8
            val chroma = maxC - minC
            return (luma <= 18 && maxC <= 26) || (luma <= 25 && chroma <= 8 && maxC <= 32)
        }

        fun trySeed(x: Int, y: Int) {
            val idx = y * w + x
            if (bgMask[idx].toInt() == 0 && isOuterDarkBg(idx)) {
                bgMask[idx] = 1
                queue[qTail++] = idx
            }
        }

        for (x in 0 until w) {
            trySeed(x, 0)
            trySeed(x, h - 1)
        }
        for (y in 0 until h) {
            trySeed(0, y)
            trySeed(w - 1, y)
        }

        while (qHead < qTail) {
            val idx = queue[qHead++]
            val x = idx % w
            val y = idx / w
            if (x > 0) {
                val n = idx - 1
                if (bgMask[n].toInt() == 0 && isOuterDarkBg(n)) {
                    bgMask[n] = 1
                    queue[qTail++] = n
                }
            }
            if (x + 1 < w) {
                val n = idx + 1
                if (bgMask[n].toInt() == 0 && isOuterDarkBg(n)) {
                    bgMask[n] = 1
                    queue[qTail++] = n
                }
            }
            if (y > 0) {
                val n = idx - w
                if (bgMask[n].toInt() == 0 && isOuterDarkBg(n)) {
                    bgMask[n] = 1
                    queue[qTail++] = n
                }
            }
            if (y + 1 < h) {
                val n = idx + w
                if (bgMask[n].toInt() == 0 && isOuterDarkBg(n)) {
                    bgMask[n] = 1
                    queue[qTail++] = n
                }
            }
        }

        // Suppress isolated bottom-right AI sparkle watermark if surrounded by background (legacy fallback)
        val starMinX = (w * 0.86f).toInt().coerceIn(1, w - 1)
        val starMinY = (h * 0.86f).toInt().coerceIn(1, h - 1)
        var cornerBgCount = 0
        var cornerTotal = 0
        for (y in starMinY until h) {
            val rowOff = y * w
            for (x in starMinX until w) {
                cornerTotal++
                if (bgMask[rowOff + x].toInt() == 1) cornerBgCount++
            }
        }
        if (cornerTotal > 0 && cornerBgCount * 100 >= cornerTotal * 65) {
            for (y in starMinY until h) {
                val rowOff = y * w
                for (x in starMinX until w) {
                    bgMask[rowOff + x] = 1
                }
            }
        }

        val edgeRing = ByteArray(total)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                if (bgMask[idx].toInt() != 0) continue
                if (bgMask[idx - 1].toInt() == 1 || bgMask[idx + 1].toInt() == 1 ||
                    bgMask[idx - w].toInt() == 1 || bgMask[idx + w].toInt() == 1
                ) {
                    edgeRing[idx] = 1
                }
            }
        }

        val edgeRing2 = ByteArray(total)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                if (bgMask[idx].toInt() != 0 || edgeRing[idx].toInt() != 0) continue
                if (edgeRing[idx - 1].toInt() == 1 || edgeRing[idx + 1].toInt() == 1 ||
                    edgeRing[idx - w].toInt() == 1 || edgeRing[idx + w].toInt() == 1
                ) {
                    edgeRing2[idx] = 1
                }
            }
        }

        for (i in 0 until total) {
            val px = pixels[i]
            if (bgMask[i].toInt() == 1) {
                pixels[i] = 0x00000000
                continue
            }
            val origA = (px ushr 24) and 0xFF
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val luma = (r * 77 + g * 150 + b * 29) ushr 8
            if (edgeRing[i].toInt() == 1) {
                val edgeAlpha = when {
                    luma <= 24 -> (origA * 22) / 255
                    luma <= 48 -> (origA * (60 + (luma - 24) * 6)) / 255
                    else -> (origA * 220) / 255
                }.coerceIn(0, origA)
                pixels[i] = (edgeAlpha shl 24) or (r shl 16) or (g shl 8) or b
            } else if (edgeRing2[i].toInt() == 1 && luma <= 32) {
                val edgeAlpha = ((origA * (155 + luma * 3)) / 255).coerceIn(0, origA)
                pixels[i] = (edgeAlpha shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.isPremultiplied = false
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun createFallbackStageBitmap(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    Color.rgb(6, 11, 20),
                    Color.rgb(9, 16, 28),
                    Color.rgb(5, 8, 15)
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(26, 0, 229, 255)
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }
        val floorY = h * 0.794f
        c.drawLine(0f, floorY, w.toFloat(), floorY, gridPaint)
        return bmp
    }

    private fun createFallbackSilhouetteBitmap(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.12f, 0f, h * 0.94f,
                Color.argb(235, 22, 36, 56),
                Color.argb(235, 10, 18, 30),
                Shader.TileMode.CLAMP
            )
        }
        val cx = w * 0.5f
        c.drawCircle(cx, h * 0.22f, w * 0.13f, paint)
        val body = Path().apply {
            moveTo(cx - w * 0.16f, h * 0.34f)
            lineTo(cx + w * 0.16f, h * 0.34f)
            lineTo(cx + w * 0.22f, h * 0.94f)
            lineTo(cx - w * 0.22f, h * 0.94f)
            close()
        }
        c.drawPath(body, paint)
        return bmp
    }
}
// EOF_VERIFIED: CharacterBitmapLoader.kt
