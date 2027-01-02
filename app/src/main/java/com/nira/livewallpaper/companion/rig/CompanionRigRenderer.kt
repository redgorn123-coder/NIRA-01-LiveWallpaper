package com.nira.livewallpaper.companion.rig

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * OpenGL ES 2.0 Single-Draw-Call Batched Renderer for NIRA 01 Mini Companion (Queue 5B • V3.6.1 / VC 32).
 *
 * Graphics & Memory Contract:
 * - Strictly 1 batched `glDrawElements` call per frame (`MAX_QUADS = 24`).
 * - Pre-allocated direct `FloatBuffer`, `ShortBuffer`, and 2D affine matrix stack (`FloatArray`) ->
 *   **Zero-GC inside `render()`**.
 * - Texture Unit Policy: Reuses `GL_TEXTURE0` inside its own dedicated shader pass (1 `sampler2D`),
 *   keeping global active samplers strictly <= 8 (units 0..7) and leaving External OES video unit 7 untouched.
 * - Explicitly unbinds `GL_TEXTURE_2D = 0` on `GL_TEXTURE0` after every draw.
 * - Master Toggle OFF -> `releaseAtlasTexture()` frees GPU memory immediately (`0 MB` GPU RAM overhead).
 * - Zero new native `.so` libraries (100% Kotlin + standard Android GLES20, 16 KB page-size safe).
 */
class CompanionRigRenderer {
    companion object {
        const val MAX_QUADS = 24
        const val ATLAS_TEX_UNIT_INDEX = 0 // Dedicated pass reuses GL_TEXTURE0; External OES video unit 7 untouched
        private const val FLOATS_PER_VERTEX = 5 // ndcX, ndcY, u, v, alpha
        private const val VERTICES_PER_QUAD = 4
        private const val INDICES_PER_QUAD = 6
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()

        const val COMPANION_VERT_SHADER = """attribute vec2 aPos;
attribute vec2 aUv;
attribute float aAlpha;
varying vec2 vUv;
varying float vAlpha;
void main() {
    vUv = aUv;
    vAlpha = aAlpha;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

        const val COMPANION_FRAG_SHADER = """precision mediump float;
varying vec2 vUv;
varying float vAlpha;
uniform sampler2D uAtlasTex;
uniform float uNightDim;
void main() {
    vec4 tex = texture2D(uAtlasTex, vUv);
    float outA = tex.a * vAlpha;
    if (outA < 0.01) discard;
    vec3 col = tex.rgb * (1.0 - clamp(uNightDim, 0.0, 0.70) * 0.28);
    gl_FragColor = vec4(col, outA);
}
"""

        /**
         * Preserves native aspect ratio for swappable `mouth` and `prop` slots (`bw = bh * uvW / uvH`)
         * using pre-computed Float ratios from `RigAtlasLoader` (strictly Zero-GC on render thread).
         */
        fun resolveTrack1QuadWidthPx(
            bone: RigBoneSpec,
            targetHeightPx: Float,
            swappedPartAspectRatio: Float,
            companionHeightPx: Float
        ): Float {
            if (
                (bone.slotType == Track1SlotType.SLOT_MOUTH || bone.slotType == Track1SlotType.SLOT_PROP) &&
                swappedPartAspectRatio.isFinite() &&
                swappedPartAspectRatio > 0f
            ) {
                return targetHeightPx * swappedPartAspectRatio
            }
            return bone.widthNorm * companionHeightPx
        }
    }

    private var programId: Int = 0
    private var locPos: Int = -1
    private var locUv: Int = -1
    private var locAlpha: Int = -1
    private var locAtlasTex: Int = -1
    private var locNightDim: Int = -1

    private var atlasTexId: Int = 0
    private var loadedCompanionId: String = ""
    private var activeRigManifest: CompanionRigManifest = RigAtlasLoader.defaultNiraChibiManifest()

    // Pre-allocated Zero-GC buffers for batched rendering (1 Draw Call, MAX_QUADS = 24)
    private val vertexData = FloatArray(MAX_QUADS * VERTICES_PER_QUAD * FLOATS_PER_VERTEX)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(MAX_QUADS * VERTICES_PER_QUAD * FLOATS_PER_VERTEX * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    private val indexBuffer: ShortBuffer = ByteBuffer
        .allocateDirect(MAX_QUADS * INDICES_PER_QUAD * 2)
        .order(ByteOrder.nativeOrder())
        .asShortBuffer().apply {
            val indices = ShortArray(MAX_QUADS * INDICES_PER_QUAD)
            var idx = 0
            for (q in 0 until MAX_QUADS) {
                val base = q * 4
                indices[idx++] = base.toShort()
                indices[idx++] = (base + 1).toShort()
                indices[idx++] = (base + 2).toShort()
                indices[idx++] = base.toShort()
                indices[idx++] = (base + 2).toShort()
                indices[idx++] = (base + 3).toShort()
            }
            put(indices)
            position(0)
        }

    // 2D Affine Matrix Stack (6 floats per matrix: a, b, c, d, tx, ty) — strictly Zero-GC
    private val partMatrices = FloatArray(CompanionRigParts.PART_COUNT * 6)
    private val track1BoneMatrices = FloatArray(RigAtlasLoader.MAX_TRACK1_BONES * 6)
    private val rootMatrix = FloatArray(6)
    private val scratchMat = FloatArray(6)
    private val deleteTexBuf = IntArray(1)

    fun isAtlasLoaded(): Boolean = atlasTexId != 0

    fun getLoadedCompanionId(): String = loadedCompanionId

    fun getActiveManifest(): CompanionRigManifest = activeRigManifest

    fun initGlProgram() {
        if (programId != 0) return
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, COMPANION_VERT_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, COMPANION_FRAG_SHADER)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return
        }
        programId = prog
        locPos = GLES20.glGetAttribLocation(prog, "aPos")
        locUv = GLES20.glGetAttribLocation(prog, "aUv")
        locAlpha = GLES20.glGetAttribLocation(prog, "aAlpha")
        locAtlasTex = GLES20.glGetUniformLocation(prog, "uAtlasTex")
        locNightDim = GLES20.glGetUniformLocation(prog, "uNightDim")
    }

    /**
     * Loads and uploads the companion atlas strictly when Master Toggle is ON.
     * Decoded Bitmap is recycled immediately after GL upload.
     */
    fun ensureAtlasLoaded(context: Context, companionId: String) {
        val cleanId = companionId.trim().ifEmpty { RigAtlasLoader.BUILTIN_COMPANION_ID }
        if (atlasTexId != 0 && loadedCompanionId.equals(cleanId, ignoreCase = true)) {
            return
        }
        if (programId == 0) {
            initGlProgram()
        }
        releaseAtlasTexture()
        val bundle = RigAtlasLoader.loadCompanionBundle(context, cleanId)
        activeRigManifest = bundle.manifest
        val bmp = bundle.atlasBitmap
        try {
            if (!bmp.isRecycled) {
                atlasTexId = uploadAtlasTexture(bmp)
                loadedCompanionId = bundle.manifest.companionId
            }
        } finally {
            if (!bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    /**
     * Immediately frees the companion GPU texture when Master Toggle is turned OFF (`0 MB` GPU RAM).
     */
    fun releaseAtlasTexture() {
        if (atlasTexId != 0) {
            deleteTexBuf[0] = atlasTexId
            GLES20.glDeleteTextures(1, deleteTexBuf, 0)
            atlasTexId = 0
        }
        loadedCompanionId = ""
    }

    /**
     * Complete GL teardown on surface destruction / EGL shutdown.
     */
    fun releaseGl() {
        releaseAtlasTexture()
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
        locPos = -1
        locUv = -1
        locAlpha = -1
        locAtlasTex = -1
        locNightDim = -1
    }

    /**
     * Renders the entire articulated Mini Companion rig in a single batched draw call (`Zero-GC`).
     */
    fun render(
        surfaceWidth: Int,
        surfaceHeight: Int,
        anchorXPx: Float,
        anchorYPx: Float,
        companionHeightPx: Float,
        pose: RigPose,
        drawOrder: IntArray,
        nightDimFactor: Float
    ) {
        if (programId == 0 || atlasTexId == 0) return
        if (surfaceWidth <= 0 || surfaceHeight <= 0 || companionHeightPx <= 1f) return
        if (locPos < 0 || locUv < 0 || locAlpha < 0) return

        val invHalfW = 2.0f / surfaceWidth.toFloat()
        val invHalfH = 2.0f / surfaceHeight.toFloat()
        var quadCount = 0
        var vPtr = 0

        val track1 = activeRigManifest.track1Rig
        if (track1 != null && track1.bones.isNotEmpty()) {
            buildTrack1BoneMatrices(track1, anchorXPx, anchorYPx, companionHeightPx, pose)
            val activeOrder = if (pose.facingSign >= 0f) {
                track1.drawOrderFacingRight
            } else {
                track1.drawOrderFacingLeft
            }
            val exprIdx = Track1ExpressionIndex.fromState(pose.activeState, pose.isBlinking)
            val orderLen = activeOrder.size
            for (i in 0 until orderLen) {
                if (quadCount >= MAX_QUADS) break
                val boneIdx = activeOrder[i]
                if (boneIdx < 0 || boneIdx >= track1.bones.size) continue
                val bone = track1.bones[boneIdx]
                if (bone.widthNorm <= 0f || bone.heightNorm <= 0f) continue

                var uvArr: FloatArray? = track1.boneDefaultUv[boneIdx]
                var partAlpha = 1.0f
                var swappedAspectRatio = 0f
                when (bone.slotType) {
                    Track1SlotType.SLOT_EYES -> {
                        val exprUv = track1.exprEyesUv[exprIdx]
                        if (exprUv != null) uvArr = exprUv
                    }
                    Track1SlotType.SLOT_MOUTH -> {
                        val exprUv = track1.exprMouthUv[exprIdx]
                        if (exprUv != null) {
                            uvArr = exprUv
                            swappedAspectRatio = track1.exprMouthAspectRatio[exprIdx]
                        } else {
                            swappedAspectRatio = track1.boneDefaultAspectRatio[boneIdx]
                        }
                    }
                    Track1SlotType.SLOT_PROP -> {
                        val exprUv = track1.exprPropUv[exprIdx]
                        if (exprUv == null) {
                            continue
                        }
                        uvArr = exprUv
                        swappedAspectRatio = track1.exprPropAspectRatio[exprIdx]
                        partAlpha = pose.propAlpha.coerceIn(0f, 1f)
                    }
                    else -> {
                        if (!bone.visibleByDefault) continue
                    }
                }
                if (uvArr == null || partAlpha < 0.01f) continue

                val u0 = uvArr[0]
                val v0 = uvArr[1]
                val u1 = uvArr[2]
                val v1 = uvArr[3]

                val mOff = boneIdx * 6
                val a = track1BoneMatrices[mOff]
                val b = track1BoneMatrices[mOff + 1]
                val c = track1BoneMatrices[mOff + 2]
                val d = track1BoneMatrices[mOff + 3]
                val tx = track1BoneMatrices[mOff + 4]
                val ty = track1BoneMatrices[mOff + 5]

                val bh = bone.heightNorm * companionHeightPx
                val bw = resolveTrack1QuadWidthPx(bone, bh, swappedAspectRatio, companionHeightPx)
                val xLeft = -bone.pivotX * bw
                val xRight = (1f - bone.pivotX) * bw
                val yTop = -bone.pivotY * bh
                val yBottom = (1f - bone.pivotY) * bh

                // Vertex 0: Top-Left
                val wx0 = a * xLeft + c * yTop + tx
                val wy0 = b * xLeft + d * yTop + ty
                vertexData[vPtr++] = wx0 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy0 * invHalfH
                vertexData[vPtr++] = u0
                vertexData[vPtr++] = v0
                vertexData[vPtr++] = partAlpha

                // Vertex 1: Top-Right
                val wx1 = a * xRight + c * yTop + tx
                val wy1 = b * xRight + d * yTop + ty
                vertexData[vPtr++] = wx1 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy1 * invHalfH
                vertexData[vPtr++] = u1
                vertexData[vPtr++] = v0
                vertexData[vPtr++] = partAlpha

                // Vertex 2: Bottom-Right
                val wx2 = a * xRight + c * yBottom + tx
                val wy2 = b * xRight + d * yBottom + ty
                vertexData[vPtr++] = wx2 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy2 * invHalfH
                vertexData[vPtr++] = u1
                vertexData[vPtr++] = v1
                vertexData[vPtr++] = partAlpha

                // Vertex 3: Bottom-Left
                val wx3 = a * xLeft + c * yBottom + tx
                val wy3 = b * xLeft + d * yBottom + ty
                vertexData[vPtr++] = wx3 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy3 * invHalfH
                vertexData[vPtr++] = u0
                vertexData[vPtr++] = v1
                vertexData[vPtr++] = partAlpha

                quadCount++
            }
        } else {
            buildBoneMatrices(anchorXPx, anchorYPx, companionHeightPx, pose)
            val specs = activeRigManifest.parts
            val orderLen = drawOrder.size
            for (i in 0 until orderLen) {
                if (quadCount >= MAX_QUADS) break
                val partIdx = drawOrder[i]
                if (partIdx < 0 || partIdx >= CompanionRigParts.PART_COUNT) continue

                val partAlpha = if (partIdx == CompanionRigParts.PART_ZZZ_PROP) {
                    pose.zzzAlpha.coerceIn(0f, 1f)
                } else {
                    1.0f
                }
                if (partAlpha < 0.01f) continue

                val spec = specs[partIdx]
                var u0 = spec.u0
                var v0 = spec.v0
                var u1 = spec.u1
                var v1 = spec.v1
                if (partIdx == CompanionRigParts.PART_FACE_EYES) {
                    val eyeUv = activeRigManifest.resolveEyeUv(pose.eyeExpr)
                    u0 = eyeUv[0]
                    v0 = eyeUv[1]
                    u1 = eyeUv[2]
                    v1 = eyeUv[3]
                }

                val mOff = partIdx * 6
                val a = partMatrices[mOff]
                val b = partMatrices[mOff + 1]
                val c = partMatrices[mOff + 2]
                val d = partMatrices[mOff + 3]
                val tx = partMatrices[mOff + 4]
                val ty = partMatrices[mOff + 5]

                val xLeft = -spec.pivotX * spec.widthNorm * companionHeightPx
                val xRight = (1f - spec.pivotX) * spec.widthNorm * companionHeightPx
                val yTop = -spec.pivotY * spec.heightNorm * companionHeightPx
                val yBottom = (1f - spec.pivotY) * spec.heightNorm * companionHeightPx

                // Vertex 0: Top-Left
                val wx0 = a * xLeft + c * yTop + tx
                val wy0 = b * xLeft + d * yTop + ty
                vertexData[vPtr++] = wx0 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy0 * invHalfH
                vertexData[vPtr++] = u0
                vertexData[vPtr++] = v0
                vertexData[vPtr++] = partAlpha

                // Vertex 1: Top-Right
                val wx1 = a * xRight + c * yTop + tx
                val wy1 = b * xRight + d * yTop + ty
                vertexData[vPtr++] = wx1 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy1 * invHalfH
                vertexData[vPtr++] = u1
                vertexData[vPtr++] = v0
                vertexData[vPtr++] = partAlpha

                // Vertex 2: Bottom-Right
                val wx2 = a * xRight + c * yBottom + tx
                val wy2 = b * xRight + d * yBottom + ty
                vertexData[vPtr++] = wx2 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy2 * invHalfH
                vertexData[vPtr++] = u1
                vertexData[vPtr++] = v1
                vertexData[vPtr++] = partAlpha

                // Vertex 3: Bottom-Left
                val wx3 = a * xLeft + c * yBottom + tx
                val wy3 = b * xLeft + d * yBottom + ty
                vertexData[vPtr++] = wx3 * invHalfW - 1f
                vertexData[vPtr++] = 1f - wy3 * invHalfH
                vertexData[vPtr++] = u0
                vertexData[vPtr++] = v1
                vertexData[vPtr++] = partAlpha

                quadCount++
            }
        }

        if (quadCount <= 0) return

        vertexBuffer.position(0)
        vertexBuffer.put(vertexData, 0, vPtr)
        vertexBuffer.position(0)
        indexBuffer.position(0)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFuncSeparate(
            GLES20.GL_SRC_ALPHA,
            GLES20.GL_ONE_MINUS_SRC_ALPHA,
            GLES20.GL_ONE,
            GLES20.GL_ONE_MINUS_SRC_ALPHA
        )
        GLES20.glUseProgram(programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + ATLAS_TEX_UNIT_INDEX)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, atlasTexId)
        GLES20.glUniform1i(locAtlasTex, ATLAS_TEX_UNIT_INDEX)
        GLES20.glUniform1f(locNightDim, nightDimFactor.coerceIn(0f, 0.85f))

        val strideBytes = FLOATS_PER_VERTEX * 4
        GLES20.glEnableVertexAttribArray(locPos)
        GLES20.glVertexAttribPointer(locPos, 2, GLES20.GL_FLOAT, false, strideBytes, vertexBuffer)

        vertexBuffer.position(2)
        GLES20.glEnableVertexAttribArray(locUv)
        GLES20.glVertexAttribPointer(locUv, 2, GLES20.GL_FLOAT, false, strideBytes, vertexBuffer)

        vertexBuffer.position(4)
        GLES20.glEnableVertexAttribArray(locAlpha)
        GLES20.glVertexAttribPointer(locAlpha, 1, GLES20.GL_FLOAT, false, strideBytes, vertexBuffer)

        GLES20.glDrawElements(GLES20.GL_TRIANGLES, quadCount * INDICES_PER_QUAD, GLES20.GL_UNSIGNED_SHORT, indexBuffer)

        GLES20.glDisableVertexAttribArray(locPos)
        GLES20.glDisableVertexAttribArray(locUv)
        GLES20.glDisableVertexAttribArray(locAlpha)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun buildTrack1BoneMatrices(
        track1: Track1RigSpec,
        anchorXPx: Float,
        anchorYPx: Float,
        h: Float,
        pose: RigPose
    ) {
        val rootX = anchorXPx + pose.rootOffsetX * h
        val rootY = anchorYPx + pose.rootOffsetY * h
        // Positive scaleX/scaleY only (never X-flip! Facing uses Z-order swap + subtle perspective shift)
        setAffine(rootMatrix, rootX, rootY, pose.rootRotDeg, pose.scaleX, pose.scaleY)

        val facingShiftX = pose.facingSign * 0.012f * h
        val propFloatY = -pose.zzzPhase * 0.14f * h
        val propFloatX = sin(pose.zzzPhase * 6.28318f) * 0.025f * h

        val bones = track1.bones
        val evalOrder = track1.evalOrder
        val count = evalOrder.size.coerceAtMost(RigAtlasLoader.MAX_TRACK1_BONES)
        for (i in 0 until count) {
            val boneIdx = evalOrder[i]
            if (boneIdx < 0 || boneIdx >= bones.size || boneIdx >= RigAtlasLoader.MAX_TRACK1_BONES) continue
            val bone = bones[boneIdx]
            val pIdx = bone.parentIndex
            val parentArr = if (pIdx >= 0 && pIdx < RigAtlasLoader.MAX_TRACK1_BONES) track1BoneMatrices else rootMatrix
            val parentOff = if (pIdx >= 0 && pIdx < RigAtlasLoader.MAX_TRACK1_BONES) pIdx * 6 else 0

            // Track-1 rig_companion.json uses Y-up localPos; screen coordinates are Y-down -> negate localPosY
            var localTx = bone.localPosX * h
            var localTy = -bone.localPosY * h
            var rotDeg = 0f

            when (bone.role) {
                Track1BoneRole.ROLE_ROOT -> {
                    val outOff = boneIdx * 6
                    track1BoneMatrices[outOff] = rootMatrix[0]
                    track1BoneMatrices[outOff + 1] = rootMatrix[1]
                    track1BoneMatrices[outOff + 2] = rootMatrix[2]
                    track1BoneMatrices[outOff + 3] = rootMatrix[3]
                    track1BoneMatrices[outOff + 4] = rootMatrix[4]
                    track1BoneMatrices[outOff + 5] = rootMatrix[5]
                    continue
                }
                Track1BoneRole.ROLE_PELVIS -> rotDeg = pose.torsoRotDeg * 0.25f
                Track1BoneRole.ROLE_TORSO -> rotDeg = pose.torsoRotDeg * 0.75f
                Track1BoneRole.ROLE_HEAD -> rotDeg = pose.headRotDeg
                Track1BoneRole.ROLE_HAIR_BACK -> rotDeg = pose.hairBackDeg
                Track1BoneRole.ROLE_HAIR_BANGS -> rotDeg = pose.hairBackDeg * 0.15f
                Track1BoneRole.ROLE_HAIR_SIDE_L -> rotDeg = pose.hairSideLDeg
                Track1BoneRole.ROLE_HAIR_SIDE_R -> rotDeg = pose.hairSideRDeg
                Track1BoneRole.ROLE_ARM_L -> rotDeg = pose.armLUpperDeg + pose.armLLowerDeg * 0.35f
                Track1BoneRole.ROLE_ARM_R -> rotDeg = pose.armRUpperDeg + pose.armRLowerDeg * 0.35f
                Track1BoneRole.ROLE_THIGH_L -> rotDeg = pose.legLUpperDeg
                Track1BoneRole.ROLE_CALF_L -> rotDeg = pose.legLLowerDeg
                Track1BoneRole.ROLE_SHOE_L -> rotDeg = -pose.legLLowerDeg * 0.35f
                Track1BoneRole.ROLE_THIGH_R -> rotDeg = pose.legRUpperDeg
                Track1BoneRole.ROLE_CALF_R -> rotDeg = pose.legRLowerDeg
                Track1BoneRole.ROLE_BOOT_R -> rotDeg = -pose.legRLowerDeg * 0.35f
                Track1BoneRole.ROLE_EYES,
                Track1BoneRole.ROLE_MOUTH,
                Track1BoneRole.ROLE_BLUSH -> {
                    localTx += facingShiftX
                }
                Track1BoneRole.ROLE_PROP_OVERLAY -> {
                    localTx += propFloatX
                    localTy += propFloatY
                    rotDeg = -pose.headRotDeg * 0.5f
                }
                else -> {}
            }

            computeTrack1ChildMatrix(
                parent = parentArr,
                parentOff = parentOff,
                boneIdx = boneIdx,
                localTx = localTx,
                localTy = localTy,
                rotDeg = rotDeg
            )
        }
    }

    private fun computeTrack1ChildMatrix(
        parent: FloatArray,
        parentOff: Int,
        boneIdx: Int,
        localTx: Float,
        localTy: Float,
        rotDeg: Float
    ) {
        val rad = rotDeg * DEG_TO_RAD
        val lc = cos(rad)
        val ls = sin(rad)
        scratchMat[0] = lc
        scratchMat[1] = ls
        scratchMat[2] = -ls
        scratchMat[3] = lc
        scratchMat[4] = localTx
        scratchMat[5] = localTy

        val pa = parent[parentOff]
        val pb = parent[parentOff + 1]
        val pc = parent[parentOff + 2]
        val pd = parent[parentOff + 3]
        val ptx = parent[parentOff + 4]
        val pty = parent[parentOff + 5]

        val outOff = boneIdx * 6
        track1BoneMatrices[outOff] = pa * scratchMat[0] + pc * scratchMat[1]
        track1BoneMatrices[outOff + 1] = pb * scratchMat[0] + pd * scratchMat[1]
        track1BoneMatrices[outOff + 2] = pa * scratchMat[2] + pc * scratchMat[3]
        track1BoneMatrices[outOff + 3] = pb * scratchMat[2] + pd * scratchMat[3]
        track1BoneMatrices[outOff + 4] = pa * scratchMat[4] + pc * scratchMat[5] + ptx
        track1BoneMatrices[outOff + 5] = pb * scratchMat[4] + pd * scratchMat[5] + pty
    }

    private fun buildBoneMatrices(
        anchorXPx: Float,
        anchorYPx: Float,
        h: Float,
        pose: RigPose
    ) {
        val specs = activeRigManifest.parts
        val rootX = anchorXPx + pose.rootOffsetX * h
        val rootY = anchorYPx + pose.rootOffsetY * h
        // Positive scaleX/scaleY only (never X-flip! Facing uses Z-order swap + subtle perspective shift)
        setAffine(rootMatrix, rootX, rootY, pose.rootRotDeg, pose.scaleX, pose.scaleY)

        // Torso (child of root)
        computeChildMatrix(
            parent = rootMatrix,
            parentOff = 0,
            partIdx = CompanionRigParts.PART_TORSO,
            localTx = specs[CompanionRigParts.PART_TORSO].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_TORSO].offsetYNorm * h,
            rotDeg = pose.torsoRotDeg
        )

        // Head (child of torso)
        val torsoOff = CompanionRigParts.PART_TORSO * 6
        computeChildMatrix(
            parent = partMatrices,
            parentOff = torsoOff,
            partIdx = CompanionRigParts.PART_HEAD,
            localTx = specs[CompanionRigParts.PART_HEAD].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_HEAD].offsetYNorm * h,
            rotDeg = pose.headRotDeg
        )

        val headOff = CompanionRigParts.PART_HEAD * 6
        val facingShiftX = pose.facingSign * 0.015f * h

        // Face eyes & Hair front (children of head)
        computeChildMatrix(
            parent = partMatrices,
            parentOff = headOff,
            partIdx = CompanionRigParts.PART_FACE_EYES,
            localTx = specs[CompanionRigParts.PART_FACE_EYES].offsetXNorm * h + facingShiftX,
            localTy = specs[CompanionRigParts.PART_FACE_EYES].offsetYNorm * h,
            rotDeg = 0f
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = headOff,
            partIdx = CompanionRigParts.PART_HAIR_FRONT,
            localTx = specs[CompanionRigParts.PART_HAIR_FRONT].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_HAIR_FRONT].offsetYNorm * h,
            rotDeg = pose.hairBackDeg * 0.15f
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = headOff,
            partIdx = CompanionRigParts.PART_HAIR_BACK,
            localTx = specs[CompanionRigParts.PART_HAIR_BACK].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_HAIR_BACK].offsetYNorm * h,
            rotDeg = pose.hairBackDeg
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = headOff,
            partIdx = CompanionRigParts.PART_HAIR_SIDE_L,
            localTx = specs[CompanionRigParts.PART_HAIR_SIDE_L].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_HAIR_SIDE_L].offsetYNorm * h,
            rotDeg = pose.hairSideLDeg
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = headOff,
            partIdx = CompanionRigParts.PART_HAIR_SIDE_R,
            localTx = specs[CompanionRigParts.PART_HAIR_SIDE_R].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_HAIR_SIDE_R].offsetYNorm * h,
            rotDeg = pose.hairSideRDeg
        )

        // Floating Zzz prop above head during SLEEP
        val zzzFloatY = -pose.zzzPhase * 0.16f * h
        val zzzFloatX = sin(pose.zzzPhase * 6.28318f) * 0.03f * h
        computeChildMatrix(
            parent = partMatrices,
            parentOff = headOff,
            partIdx = CompanionRigParts.PART_ZZZ_PROP,
            localTx = specs[CompanionRigParts.PART_ZZZ_PROP].offsetXNorm * h + zzzFloatX,
            localTy = specs[CompanionRigParts.PART_ZZZ_PROP].offsetYNorm * h + zzzFloatY,
            rotDeg = -pose.headRotDeg * 0.5f
        )

        // Left Cyborg Arm (upper -> lower)
        computeChildMatrix(
            parent = partMatrices,
            parentOff = torsoOff,
            partIdx = CompanionRigParts.PART_ARM_L_UPPER,
            localTx = specs[CompanionRigParts.PART_ARM_L_UPPER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_ARM_L_UPPER].offsetYNorm * h,
            rotDeg = pose.armLUpperDeg
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = CompanionRigParts.PART_ARM_L_UPPER * 6,
            partIdx = CompanionRigParts.PART_ARM_L_LOWER,
            localTx = specs[CompanionRigParts.PART_ARM_L_LOWER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_ARM_L_LOWER].offsetYNorm * h,
            rotDeg = pose.armLLowerDeg
        )

        // Right Arm (upper -> lower)
        computeChildMatrix(
            parent = partMatrices,
            parentOff = torsoOff,
            partIdx = CompanionRigParts.PART_ARM_R_UPPER,
            localTx = specs[CompanionRigParts.PART_ARM_R_UPPER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_ARM_R_UPPER].offsetYNorm * h,
            rotDeg = pose.armRUpperDeg
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = CompanionRigParts.PART_ARM_R_UPPER * 6,
            partIdx = CompanionRigParts.PART_ARM_R_LOWER,
            localTx = specs[CompanionRigParts.PART_ARM_R_LOWER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_ARM_R_LOWER].offsetYNorm * h,
            rotDeg = pose.armRLowerDeg
        )

        // Left Leg (upper -> lower, children of root hip)
        computeChildMatrix(
            parent = rootMatrix,
            parentOff = 0,
            partIdx = CompanionRigParts.PART_LEG_L_UPPER,
            localTx = specs[CompanionRigParts.PART_LEG_L_UPPER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_LEG_L_UPPER].offsetYNorm * h,
            rotDeg = pose.legLUpperDeg
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = CompanionRigParts.PART_LEG_L_UPPER * 6,
            partIdx = CompanionRigParts.PART_LEG_L_LOWER,
            localTx = specs[CompanionRigParts.PART_LEG_L_LOWER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_LEG_L_LOWER].offsetYNorm * h,
            rotDeg = pose.legLLowerDeg
        )

        // Right Cyborg Leg (upper -> lower, children of root hip)
        computeChildMatrix(
            parent = rootMatrix,
            parentOff = 0,
            partIdx = CompanionRigParts.PART_LEG_R_UPPER,
            localTx = specs[CompanionRigParts.PART_LEG_R_UPPER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_LEG_R_UPPER].offsetYNorm * h,
            rotDeg = pose.legRUpperDeg
        )
        computeChildMatrix(
            parent = partMatrices,
            parentOff = CompanionRigParts.PART_LEG_R_UPPER * 6,
            partIdx = CompanionRigParts.PART_LEG_R_LOWER,
            localTx = specs[CompanionRigParts.PART_LEG_R_LOWER].offsetXNorm * h,
            localTy = specs[CompanionRigParts.PART_LEG_R_LOWER].offsetYNorm * h,
            rotDeg = pose.legRLowerDeg
        )
    }

    private fun setAffine(out: FloatArray, tx: Float, ty: Float, rotDeg: Float, sx: Float, sy: Float) {
        val rad = rotDeg * DEG_TO_RAD
        val cs = cos(rad)
        val sn = sin(rad)
        out[0] = cs * sx
        out[1] = sn * sx
        out[2] = -sn * sy
        out[3] = cs * sy
        out[4] = tx
        out[5] = ty
    }

    private fun computeChildMatrix(
        parent: FloatArray,
        parentOff: Int,
        partIdx: Int,
        localTx: Float,
        localTy: Float,
        rotDeg: Float
    ) {
        val rad = rotDeg * DEG_TO_RAD
        val lc = cos(rad)
        val ls = sin(rad)
        scratchMat[0] = lc
        scratchMat[1] = ls
        scratchMat[2] = -ls
        scratchMat[3] = lc
        scratchMat[4] = localTx
        scratchMat[5] = localTy

        val pa = parent[parentOff]
        val pb = parent[parentOff + 1]
        val pc = parent[parentOff + 2]
        val pd = parent[parentOff + 3]
        val ptx = parent[parentOff + 4]
        val pty = parent[parentOff + 5]

        val outOff = partIdx * 6
        partMatrices[outOff] = pa * scratchMat[0] + pc * scratchMat[1]
        partMatrices[outOff + 1] = pb * scratchMat[0] + pd * scratchMat[1]
        partMatrices[outOff + 2] = pa * scratchMat[2] + pc * scratchMat[3]
        partMatrices[outOff + 3] = pb * scratchMat[2] + pd * scratchMat[3]
        partMatrices[outOff + 4] = pa * scratchMat[4] + pc * scratchMat[5] + ptx
        partMatrices[outOff + 5] = pb * scratchMat[4] + pd * scratchMat[5] + pty
    }

    private fun uploadAtlasTexture(bitmap: Bitmap): Int {
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        if (texId == 0) return 0
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + ATLAS_TEX_UNIT_INDEX)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        return texId
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
// EOF_VERIFIED: CompanionRigRenderer.kt
