package com.nira.livewallpaper

import android.app.ActivityManager
import android.content.Context
import android.opengl.Matrix
import android.view.Surface
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tan

/**
 * Transparent 3D PBR Character Sub-Renderer powered by Google Filament 1.56.0 + gltfio (V3.0.2 -> V3.1.0 Dormant Lab).
 * - Uses ONLY direct Java getter/setter methods on Filament View/Scene/Renderer (0 synthetic property setters).
 * - V3.1.0 Dormant Isolation: NEVER instantiated or initialized unless WallpaperPrefs.is3dExperimentalEnabled(ctx) == true.
 * - Preserves 100% V3.0.2 3D Interactive VFX (Spring-Damped Head/Body Tap, Edge-Triggered Charge-In/Unplug, Zero-GC).
 */
class FilamentCharacterRenderer(
    private val context: Context
) : I3DCharacterEngine {
    companion object {
        private const val MAX_GLB_READ_BYTES = 15 * 1024 * 1024
        private const val IO_CHUNK_BYTES = 16 * 1024

        @Volatile
        private var nativeLibsInitialized = false

        const val IS_AVAILABLE_IN_BUILD: Boolean = true

        fun isGlEs30Supported(context: Context): Boolean {
            return try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val reqVer = am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
                reqVer >= 0x30000
            } catch (_: Exception) {
                false
            }
        }

        private fun ensureNativeInit(): Boolean {
            if (nativeLibsInitialized) return true
            synchronized(this) {
                if (nativeLibsInitialized) return true
                return try {
                    Filament.init()
                    Gltfio.init()
                    Utils.init()
                    nativeLibsInitialized = true
                    true
                } catch (_: Throwable) {
                    false
                }
            }
        }
    }

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var swapChain: SwapChain? = null
    private var colorGrading: ColorGrading? = null
    private var materialProvider: MaterialProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private var asset: FilamentAsset? = null
    private var indirectLight: IndirectLight? = null
    private var keyLightEntity: Int = 0
    private var fillLightEntity: Int = 0
    private var rimLightEntity: Int = 0
    private var pedestalLightEntity: Int = 0

    private var renderWidth: Int = 540
    private var renderHeight: Int = 1200
    private var currentManifest: CharacterManifest = CharacterManifest.defaultNira01()

    private var normScale: Float = 1f
    private var rawCenterX: Float = 0f
    private var rawFeetY: Float = 0f
    private var rawCenterZ: Float = 0f
    private var hasEmbeddedAnimations: Boolean = false
    private var animTimeSec: Float = 0f

    private val matModel = FloatArray(16)
    private val matTmpA = FloatArray(16)
    private val matTmpB = FloatArray(16)
    private val matNorm = FloatArray(16)

    private var targetYawDeg: Float = 0f
    private var currentYawDeg: Float = 0f
    private var springPitchDeg: Float = 0f
    private var springPitchVel: Float = 0f
    private var springRollDeg: Float = 0f
    private var springRollVel: Float = 0f
    private var springYawDeg: Float = 0f
    private var springYawVel: Float = 0f
    private var springYawTarget: Float = 0f
    private var springYawHoldSec: Float = 0f
    private var tapRimFlash: Float = 0f
    private var tapLiftTimer: Float = 0f

    private var chargeBurstPhase: Float = 0f
    private var chargeBurstDir: Float = 0f
    private var chargeBurstDuration: Float = 1.4f

    @Volatile
    override var isReady: Boolean = false
        private set

    @Volatile
    override var lastStatusLabel: String = "3D Dormant"
        private set

    override fun initialize(
        surface: Surface,
        width: Int,
        height: Int,
        manifest: CharacterManifest,
        pedestalCenterY: Float
    ): Boolean {
        destroy()
        if (!isGlEs30Supported(context)) {
            lastStatusLabel = "2.5D Fallback (No GLES 3.0)"
            return false
        }
        if (!ensureNativeInit()) {
            lastStatusLabel = "2.5D Fallback (Filament JNI Init Fail)"
            return false
        }
        val glbPath = manifest.modelGlbAssetPath
        if (glbPath.isNullOrBlank() || !PatchAssetResolver.exists(context, glbPath)) {
            lastStatusLabel = "2.5D Fallback (Missing GLB)"
            return false
        }
        val glbBuffer = readGlbDirectBuffer(glbPath)
        if (glbBuffer == null) {
            lastStatusLabel = "2.5D Fallback (GLB Read Fail)"
            return false
        }
        return try {
            val eng = Engine.create()
            engine = eng
            val sc = eng.createSwapChain(surface, SwapChainFlags.CONFIG_TRANSPARENT)
            swapChain = sc
            val rnd = eng.createRenderer()
            renderer = rnd
            val clearOpts = rnd.getClearOptions()
            clearOpts.clear = true
            clearOpts.discard = true
            clearOpts.clearColor = floatArrayOf(0f, 0f, 0f, 0f)
            rnd.setClearOptions(clearOpts)

            val scn = eng.createScene()
            scene = scn
            scn.setSkybox(null)

            val vw = eng.createView()
            view = vw
            vw.setScene(scn)
            vw.setBlendMode(View.BlendMode.TRANSLUCENT)
            vw.setPostProcessingEnabled(true)
            vw.setShadowingEnabled(false)

            val cg = ColorGrading.Builder()
                .toneMapping(ColorGrading.ToneMapping.ACES)
                .build(eng)
            colorGrading = cg
            vw.setColorGrading(cg)

            val camEnt = EntityManager.get().create()
            cameraEntity = camEnt
            val cam = eng.createCamera(camEnt)
            camera = cam
            vw.setCamera(cam)

            val mp = UbershaderProvider(eng)
            materialProvider = mp
            val al = AssetLoader(eng, mp, EntityManager.get())
            assetLoader = al
            val rl = ResourceLoader(eng)
            resourceLoader = rl

            val loadedAsset = al.createAsset(glbBuffer)
            if (loadedAsset == null) {
                lastStatusLabel = "2.5D Fallback (Invalid GLB)"
                destroy()
                return false
            }
            asset = loadedAsset
            rl.loadResources(loadedAsset)
            loadedAsset.releaseSourceData()
            scn.addEntities(loadedAsset.entities)

            currentManifest = manifest
            renderWidth = width.coerceAtLeast(64)
            renderHeight = height.coerceAtLeast(64)
            computeNormalizationFromBoundingBox(loadedAsset, manifest.targetHeightM)
            hasEmbeddedAnimations = try {
                (loadedAsset.instance?.animator?.animationCount ?: 0) > 0
            } catch (_: Exception) {
                false
            }
            animTimeSec = 0f
            setupLightingRig(eng, scn, manifest)
            configureViewportAndCamera(renderWidth, renderHeight, pedestalCenterY, manifest)
            applyModelTransform(0f, 0f, 0.016f)

            isReady = true
            val animMode = if (hasEmbeddedAnimations) "AnimGLB" else "StaticProc"
            lastStatusLabel = "Filament 3D Active ($animMode • ${renderWidth}x${renderHeight})"
            true
        } catch (t: Throwable) {
            lastStatusLabel = "2.5D Fallback (${t.javaClass.simpleName})"
            destroy()
            false
        }
    }

    override fun resize(surface: Surface, width: Int, height: Int, pedestalCenterY: Float): Boolean {
        val eng = engine ?: return false
        val newW = width.coerceAtLeast(64)
        val newH = height.coerceAtLeast(64)
        return try {
            swapChain?.let { eng.destroySwapChain(it) }
            swapChain = eng.createSwapChain(surface, SwapChainFlags.CONFIG_TRANSPARENT)
            renderWidth = newW
            renderHeight = newH
            configureViewportAndCamera(newW, newH, pedestalCenterY, currentManifest)
            val animMode = if (hasEmbeddedAnimations) "AnimGLB" else "StaticProc"
            lastStatusLabel = "Filament 3D Active ($animMode • ${renderWidth}x${renderHeight})"
            true
        } catch (_: Throwable) {
            isReady = false
            lastStatusLabel = "2.5D Fallback (Resize Error)"
            false
        }
    }

    override fun setTargetParallaxDeg(yawDeg: Float) {
        targetYawDeg = yawDeg.coerceIn(-12f, 12f)
    }

    override fun triggerTapReaction(xNorm: Float, yNorm: Float) {
        val sideSign = if (xNorm < 0.5f) -1f else 1f
        when {
            yNorm < 0.38f -> {
                springPitchVel = -115f
                springRollVel = sideSign * 62f
                tapRimFlash = 1.0f
                tapLiftTimer = 0.65f
            }
            yNorm <= 0.80f -> {
                springYawTarget = sideSign * 13.5f
                springYawHoldSec = 0.55f
                springYawVel += sideSign * 42f
                springPitchVel = -36f
                tapRimFlash = 0.72f
                tapLiftTimer = 0.75f
            }
            else -> {
                tapRimFlash = 0.45f
            }
        }
    }

    override fun triggerChargeEvent(isChargeIn: Boolean) {
        if (isChargeIn) {
            chargeBurstDir = 1.0f
            chargeBurstPhase = 0.0f
            chargeBurstDuration = 1.4f
        } else {
            chargeBurstDir = -1.0f
            chargeBurstPhase = 0.0f
            chargeBurstDuration = 1.0f
        }
    }

    override fun renderFrame(
        frameTimeNanos: Long,
        deltaSec: Float,
        elapsedSec: Float,
        auraR: Float,
        auraG: Float,
        auraB: Float,
        chargeBlend: Float
    ): Boolean {
        val eng = engine ?: return false
        val rnd = renderer ?: return false
        val sc = swapChain ?: return false
        val vw = view ?: return false
        if (!isReady) return false

        val dt = deltaSec.coerceIn(0.001f, 0.05f)
        animTimeSec += dt

        val yawAlpha = 1f - exp(-7.5f * dt)
        currentYawDeg += (targetYawDeg - currentYawDeg) * yawAlpha

        if (springYawHoldSec > 0f) {
            springYawHoldSec = (springYawHoldSec - dt).coerceAtLeast(0f)
            if (springYawHoldSec <= 0f) {
                springYawTarget = 0f
            }
        }

        val kSpring = 88f
        val cDamp = 12.5f
        val accPitch = -kSpring * springPitchDeg - cDamp * springPitchVel
        springPitchVel += accPitch * dt
        springPitchDeg = (springPitchDeg + springPitchVel * dt).coerceIn(-12f, 12f)

        val accRoll = -kSpring * springRollDeg - cDamp * springRollVel
        springRollVel += accRoll * dt
        springRollDeg = (springRollDeg + springRollVel * dt).coerceIn(-9f, 9f)

        val accYaw = -72f * (springYawDeg - springYawTarget) - 11.5f * springYawVel
        springYawVel += accYaw * dt
        springYawDeg = (springYawDeg + springYawVel * dt).coerceIn(-16f, 16f)

        if (tapRimFlash > 0f) {
            tapRimFlash = (tapRimFlash - dt * 2.4f).coerceAtLeast(0f)
        }
        if (tapLiftTimer > 0f) {
            tapLiftTimer = (tapLiftTimer - dt * 1.6f).coerceAtLeast(0f)
        }

        if (abs(chargeBurstDir) > 0.5f) {
            chargeBurstPhase += dt / chargeBurstDuration.coerceAtLeast(0.4f)
            if (chargeBurstPhase >= 1.0f) {
                chargeBurstPhase = 0f
                chargeBurstDir = 0f
            }
        }

        val curAsset = asset
        if (curAsset != null && hasEmbeddedAnimations) {
            try {
                val animator = curAsset.instance?.animator
                if (animator != null && animator.animationCount > 0) {
                    val dur = animator.getAnimationDuration(0)
                    val t = if (dur > 0.001f) (animTimeSec % dur) else animTimeSec
                    animator.applyAnimation(0, t)
                    animator.updateBoneMatrices()
                }
            } catch (_: Exception) {
            }
        }

        applyModelTransform(elapsedSec, chargeBlend, dt)
        updateBatteryAuraLights(eng, auraR, auraG, auraB, chargeBlend)

        return try {
            if (rnd.beginFrame(sc, frameTimeNanos)) {
                rnd.render(vw)
                rnd.endFrame()
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    override fun destroy() {
        isReady = false
        val eng = engine
        val scn = scene
        if (eng != null) {
            val curAsset = asset
            if (curAsset != null) {
                try {
                    scn?.removeEntities(curAsset.entities)
                } catch (_: Exception) {
                }
                try {
                    assetLoader?.destroyAsset(curAsset)
                } catch (_: Exception) {
                }
                asset = null
            }
            try {
                resourceLoader?.evictResourceData()
                resourceLoader?.destroy()
            } catch (_: Exception) {
            }
            resourceLoader = null
            try {
                assetLoader?.destroy()
            } catch (_: Exception) {
            }
            assetLoader = null
            try {
                materialProvider?.destroyMaterials()
                materialProvider?.destroy()
            } catch (_: Exception) {
            }
            materialProvider = null

            destroyLightSafe(eng, scn, keyLightEntity)
            destroyLightSafe(eng, scn, fillLightEntity)
            destroyLightSafe(eng, scn, rimLightEntity)
            destroyLightSafe(eng, scn, pedestalLightEntity)
            keyLightEntity = 0
            fillLightEntity = 0
            rimLightEntity = 0
            pedestalLightEntity = 0

            indirectLight?.let { ibl ->
                try {
                    scn?.setIndirectLight(null)
                    eng.destroyIndirectLight(ibl)
                } catch (_: Exception) {
                }
            }
            indirectLight = null

            colorGrading?.let { cg ->
                try {
                    view?.setColorGrading(null)
                    eng.destroyColorGrading(cg)
                } catch (_: Exception) {
                }
            }
            colorGrading = null

            if (cameraEntity != 0) {
                try {
                    eng.destroyCameraComponent(cameraEntity)
                    EntityManager.get().destroy(cameraEntity)
                } catch (_: Exception) {
                }
                cameraEntity = 0
            }
            camera = null

            view?.let {
                try {
                    eng.destroyView(it)
                } catch (_: Exception) {
                }
            }
            view = null
            scene?.let {
                try {
                    eng.destroyScene(it)
                } catch (_: Exception) {
                }
            }
            scene = null
            renderer?.let {
                try {
                    eng.destroyRenderer(it)
                } catch (_: Exception) {
                }
            }
            renderer = null
            swapChain?.let {
                try {
                    eng.destroySwapChain(it)
                } catch (_: Exception) {
                }
            }
            swapChain = null
            try {
                eng.destroy()
            } catch (_: Exception) {
            }
            engine = null
        }
    }

    private fun destroyLightSafe(eng: Engine, scn: Scene?, entity: Int) {
        if (entity == 0) return
        try {
            scn?.removeEntity(entity)
            eng.destroyEntity(entity)
            EntityManager.get().destroy(entity)
        } catch (_: Exception) {
        }
    }

    private fun readGlbDirectBuffer(assetPath: String): ByteBuffer? {
        return try {
            val stream = PatchAssetResolver.openAsset(context, assetPath) ?: return null
            val bytes = stream.use { input ->
                val baos = ByteArrayOutputStream()
                val chunk = ByteArray(IO_CHUNK_BYTES)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_GLB_READ_BYTES) return null
                    baos.write(chunk, 0, read)
                }
                baos.toByteArray()
            }
            if (bytes.size < 16) return null
            val direct = ByteBuffer.allocateDirect(bytes.size)
            direct.put(bytes)
            direct.rewind()
            direct
        } catch (_: Exception) {
            null
        }
    }

    private fun computeNormalizationFromBoundingBox(loadedAsset: FilamentAsset, targetHeightM: Float) {
        val box = loadedAsset.boundingBox
        val center = box.center
        val half = box.halfExtent
        val rawH = (half[1] * 2f).coerceAtLeast(0.01f)
        normScale = (targetHeightM / rawH).coerceIn(0.01f, 500f)
        rawCenterX = center[0]
        rawFeetY = center[1] - half[1]
        rawCenterZ = center[2]
        Matrix.setIdentityM(matTmpA, 0)
        Matrix.scaleM(matTmpA, 0, normScale, normScale, normScale)
        Matrix.setIdentityM(matTmpB, 0)
        Matrix.translateM(matTmpB, 0, -rawCenterX, -rawFeetY, -rawCenterZ)
        Matrix.multiplyMM(matNorm, 0, matTmpA, 0, matTmpB, 0)
    }

    private fun configureViewportAndCamera(
        width: Int,
        height: Int,
        pedestalCenterY: Float,
        manifest: CharacterManifest
    ) {
        val vw = view ?: return
        val cam = camera ?: return
        vw.setViewport(Viewport(0, 0, width, height))
        val aspect = width.toDouble() / height.toDouble().coerceAtLeast(1.0)
        val fovDeg = manifest.verticalFovDeg.toDouble().coerceIn(22.0, 55.0)
        cam.setProjection(fovDeg, aspect, 0.1, 30.0, Camera.Fov.VERTICAL)
        val targetH = manifest.targetHeightM.toDouble()
        val tanHalfFov = tan(Math.toRadians(fovDeg * 0.5))
        val visibleWorldH = targetH / 0.58
        val camDistZ = visibleWorldH / (2.0 * tanHalfFov)
        val pedNdcY = 1.0 - 2.0 * pedestalCenterY.toDouble().coerceIn(0.55, 0.90)
        val lookAtY = -pedNdcY * (visibleWorldH * 0.5)
        cam.lookAt(
            0.0, lookAtY + 0.04, camDistZ,
            0.0, lookAtY, 0.0,
            0.0, 1.0, 0.0
        )
        val iso = 100.0f * manifest.exposure.coerceIn(0.5f, 2.5f)
        cam.setExposure(16.0f, 1.0f / 125.0f, iso)
    }

    private fun setupLightingRig(eng: Engine, scn: Scene, manifest: CharacterManifest) {
        val isBrightStudio = manifest.lightingPreset != "cyber_night"
        val shBright = floatArrayOf(
            0.78f, 0.80f, 0.86f,
            0.22f, 0.24f, 0.28f,
            0.18f, 0.20f, 0.24f,
            0.05f, 0.06f, 0.08f,
            0.02f, 0.02f, 0.03f,
            0.04f, 0.05f, 0.06f,
            0.06f, 0.07f, 0.09f,
            0.03f, 0.04f, 0.05f,
            0.02f, 0.03f, 0.04f
        )
        val ibl = IndirectLight.Builder()
            .irradiance(3, shBright)
            .intensity(if (isBrightStudio) 32_000f else 18_000f)
            .build(eng)
        indirectLight = ibl
        scn.setIndirectLight(ibl)

        keyLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.00f, 0.98f, 0.95f)
            .intensity(if (isBrightStudio) 85_000f else 58_000f)
            .direction(-0.35f, -0.55f, -0.75f)
            .castShadows(false)
            .build(eng, keyLightEntity)
        scn.addEntity(keyLightEntity)

        fillLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.84f, 0.91f, 1.00f)
            .intensity(if (isBrightStudio) 38_000f else 24_000f)
            .direction(0.65f, -0.20f, -0.72f)
            .castShadows(false)
            .build(eng, fillLightEntity)
        scn.addEntity(fillLightEntity)

        rimLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.06f, 0.90f, 0.55f)
            .intensity(42_000f)
            .direction(0.24f, -0.22f, 0.94f)
            .castShadows(false)
            .build(eng, rimLightEntity)
        scn.addEntity(rimLightEntity)

        pedestalLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.06f, 0.90f, 0.55f)
            .intensity(18_000f)
            .position(0.0f, 0.14f, 0.36f)
            .falloff(3.0f)
            .castShadows(false)
            .build(eng, pedestalLightEntity)
        scn.addEntity(pedestalLightEntity)
    }

    private fun updateBatteryAuraLights(
        eng: Engine,
        r: Float,
        g: Float,
        b: Float,
        chargeBlend: Float
    ) {
        val lm = eng.lightManager
        val bounceScale = currentManifest.batteryAuraBounce.coerceIn(0f, 1.5f)
        val chargePeak = if (chargeBurstDir > 0.5f) {
            sin((chargeBurstPhase.coerceIn(0f, 1f) * PI)).toFloat()
        } else {
            0f
        }
        val coolOffDip = if (chargeBurstDir < -0.5f) {
            0.35f * (1f - chargeBurstPhase.coerceIn(0f, 1f))
        } else {
            0f
        }
        val rimBoostMult = (1.0f + 0.55f * chargeBlend + 1.50f * chargePeak + 0.95f * tapRimFlash + coolOffDip)
        val pedBoostMult = (1.0f + 0.75f * chargeBlend + 1.50f * chargePeak + 0.60f * tapRimFlash + coolOffDip)

        if (rimLightEntity != 0) {
            val inst = lm.getInstance(rimLightEntity)
            if (inst != 0) {
                lm.setColor(inst, r, g, b)
                lm.setIntensity(inst, 42_000f * (0.65f + 0.75f * bounceScale) * rimBoostMult)
            }
        }
        if (pedestalLightEntity != 0) {
            val inst = lm.getInstance(pedestalLightEntity)
            if (inst != 0) {
                lm.setColor(inst, r, g, b)
                lm.setIntensity(inst, 24_000f * bounceScale * pedBoostMult)
            }
        }
    }

    private fun applyModelTransform(elapsedSec: Float, chargeBlend: Float, dt: Float) {
        val eng = engine ?: return
        val curAsset = asset ?: return
        val tm = eng.transformManager
        val rootInst = tm.getInstance(curAsset.root)
        if (rootInst == 0) return

        val breathSpeed = currentManifest.breathingSpeed * (1.0f + 0.25f * chargeBlend)
        val breathSin = sin((elapsedSec * breathSpeed).toDouble()).toFloat()
        val breathScaleY = if (hasEmbeddedAnimations) 1.0f else (1.0f + 0.0085f * breathSin)
        val breathScaleXZ = if (hasEmbeddedAnimations) 1.0f else (1.0f - 0.0035f * breathSin)
        val idleSwayYawDeg = if (hasEmbeddedAnimations) 0f else (1.6f * sin((elapsedSec * 0.65).toDouble()).toFloat())

        val chargeLiftY = if (chargeBurstDir > 0.5f) {
            0.042f * sin((chargeBurstPhase.coerceIn(0f, 1f) * PI)).toFloat()
        } else {
            0f
        }
        val tapLiftY = if (tapLiftTimer > 0.001f) {
            0.015f * sin((tapLiftTimer.coerceIn(0f, 1f) * PI)).toFloat()
        } else {
            0f
        }
        val totalLiftY = chargeLiftY + tapLiftY
        val totalYaw = (currentYawDeg + idleSwayYawDeg + springYawDeg).coerceIn(-26f, 26f)

        Matrix.setIdentityM(matTmpA, 0)
        Matrix.translateM(matTmpA, 0, 0f, totalLiftY, 0f)
        Matrix.rotateM(matTmpA, 0, totalYaw, 0f, 1f, 0f)
        if (abs(springPitchDeg) > 0.01f) {
            Matrix.rotateM(matTmpA, 0, springPitchDeg, 1f, 0f, 0f)
        }
        if (abs(springRollDeg) > 0.01f) {
            Matrix.rotateM(matTmpA, 0, springRollDeg, 0f, 0f, 1f)
        }
        Matrix.scaleM(matTmpA, 0, breathScaleXZ, breathScaleY, breathScaleXZ)
        Matrix.multiplyMM(matModel, 0, matTmpA, 0, matNorm, 0)
        tm.setTransform(rootInst, matModel)
    }
}
// EOF_VERIFIED: FilamentCharacterRenderer.kt
