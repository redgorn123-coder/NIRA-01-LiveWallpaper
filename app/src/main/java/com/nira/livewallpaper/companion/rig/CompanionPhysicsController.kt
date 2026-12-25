package com.nira.livewallpaper.companion.rig

import android.util.DisplayMetrics
import android.util.TypedValue
import kotlin.math.abs

/**
 * Walk-First MVP Physics & 7-State Finite State Machine Controller for NIRA 01 Mini Companion.
 *
 * Key Invariants:
 * - Exact physical height computed via `TypedValue.applyDimension(COMPLEX_UNIT_MM, physicalHeightMm, dm)`
 *   (default `30.0f` mm; user slider `2.0-4.5 cm` = `20.0f..45.0f` mm).
 * - Safe Floor Zone positioned `8-12 dp` (`10 dp` default) above Navigation Bar / Smart Dock,
 *   with `16 dp` horizontal margins and throw ceiling clamped safely below Depth Clock.
 * - Strictly Walk-First MVP 7 states (`IDLE`, `WALK`, `SIT`, `SLEEP`, `DRAG`, `FALL`, `TAP_REACT`) —
 *   zero parked-backlog behaviors.
 * - Lock-free `@Volatile` 30 mm bounding box snapshot enables O(1) synchronous hit-test early return
 *   on the Main Thread (`WallpaperService.Engine.onTouchEvent`) without interfering with blank Home space.
 * - State-driven LTPO FPS recommendations (`60` active, `24` IDLE/SIT, `12` SLEEP, `0` invisible).
 */
class CompanionPhysicsController {
    companion object {
        const val DEFAULT_HEIGHT_MM = 30.0f
        const val MIN_HEIGHT_MM = 20.0f
        const val MAX_HEIGHT_MM = 45.0f

        const val HORIZONTAL_MARGIN_DP = 16.0f
        const val SAFE_FLOOR_GAP_DP = 10.0f // Strictly within 8-12 dp above Nav Bar / Smart Dock
        const val NAV_BAR_DOCK_RESERVE_DP = 88.0f
        const val DEPTH_CLOCK_CEILING_FRACTION = 0.36f
        const val BOUNDING_BOX_WIDTH_RATIO = 0.72f

        const val FPS_ACTIVE = 60
        const val FPS_CALM = 24
        const val FPS_SLEEP = 12
        const val FPS_HIDDEN = 0

        const val MAX_DRAG_SWING_DEG = 25.0f
        private const val GRAVITY_PX_PER_SEC2 = 2400.0f
        private const val TAP_REACT_DURATION_SEC = 0.78f
        private const val WALK_MAX_SPEED_HEIGHTS_PER_SEC = 0.88f
        private const val WALK_ACCEL_HEIGHTS_PER_SEC2 = 2.60f
        private const val WALK_EASE_OUT_DIST_HEIGHTS = 0.55f

        fun clampHeightMm(heightMm: Float): Float {
            return if (heightMm.isFinite()) heightMm.coerceIn(MIN_HEIGHT_MM, MAX_HEIGHT_MM) else DEFAULT_HEIGHT_MM
        }

        /**
         * Computes exact physical height in pixels using Android's `TypedValue.applyDimension(COMPLEX_UNIT_MM, ...)`.
         */
        fun computePhysicalHeightPx(physicalHeightMm: Float, displayMetrics: DisplayMetrics): Float {
            val clampedMm = clampHeightMm(physicalHeightMm)
            val rawPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_MM, clampedMm, displayMetrics)
            return if (rawPx.isFinite() && rawPx > 24f) rawPx else 160f
        }

        /**
         * Pure-JVM equivalent physical-mm conversion (`mm * dpi / 25.4f`) for unit testing.
         */
        fun computePhysicalHeightPxFromDpi(physicalHeightMm: Float, dpi: Float): Float {
            val clampedMm = clampHeightMm(physicalHeightMm)
            val safeDpi = if (dpi.isFinite() && dpi > 40f) dpi else 440f
            return (clampedMm * safeDpi) / 25.4f
        }
    }

    var state: CompanionState = CompanionState.IDLE
        private set
    var posX: Float = 540f
        private set
    var posY: Float = 2000f
        private set
    var velX: Float = 0f
        private set
    var velY: Float = 0f
        private set
    var facingSign: Float = 1f
        private set
    var dragSwingDeg: Float = 0f
        private set
    var tapReactProgress: Float = 0f
        private set
    var landingSquashPending: Boolean = false
        private set

    var viewportWidth: Float = 1080f
        private set
    var viewportHeight: Float = 2400f
        private set
    var companionHeightPx: Float = 180f
        private set
    var horizontalMarginPx: Float = 48f
        private set
    var floorY: Float = 2100f
        private set
    var ceilingY: Float = 864f
        private set

    // Lock-free Main-Thread Hit-Test Snapshot (published on GL thread every tick)
    @Volatile private var hitInteractive: Boolean = false
    @Volatile private var hitMinX: Float = 0f
    @Volatile private var hitMinY: Float = 0f
    @Volatile private var hitMaxX: Float = 0f
    @Volatile private var hitMaxY: Float = 0f

    private var stateTimerSec: Float = 0f
    private var nextDecisionSec: Float = 2.8f
    private var walkTargetX: Float = 540f
    private var idleCycleCount: Int = 0
    private var dragTargetX: Float = 540f
    private var dragTargetY: Float = 2000f
    private var lastDragX: Float = 540f
    private var prngState: Int = 0x31415927
    private var initializedPosition: Boolean = false

    fun configureViewport(
        widthPx: Int,
        heightPx: Int,
        density: Float,
        physicalHeightPx: Float,
        bottomInsetPx: Float = 0f
    ) {
        val w = widthPx.coerceAtLeast(120).toFloat()
        val h = heightPx.coerceAtLeast(240).toFloat()
        val safeDensity = if (density.isFinite() && density > 0.5f) density else 3.0f
        val safeCompH = if (physicalHeightPx.isFinite()) {
            physicalHeightPx.coerceIn(48f, h * 0.34f)
        } else {
            (h * 0.085f).coerceIn(64f, 320f)
        }

        viewportWidth = w
        viewportHeight = h
        companionHeightPx = safeCompH

        // Horizontal 16 dp margins plus half-width safety clamp so body never clips off-screen
        val baseMargin = HORIZONTAL_MARGIN_DP * safeDensity
        val maxMargin = (w * 0.35f).coerceAtLeast(baseMargin)
        horizontalMarginPx = baseMargin.coerceAtMost(maxMargin)

        // Safe Floor Zone positioned 10 dp (within 8-12 dp) above Navigation Bar / Smart Dock
        val reserveBottom = (NAV_BAR_DOCK_RESERVE_DP + SAFE_FLOOR_GAP_DP) * safeDensity + bottomInsetPx.coerceAtLeast(0f)
        floorY = (h - reserveBottom).coerceIn(safeCompH + 24f, h - 16f)

        // Throw ceiling safely below Depth Clock zone
        val rawCeiling = h * DEPTH_CLOCK_CEILING_FRACTION
        ceilingY = rawCeiling.coerceIn(safeCompH, (floorY - safeCompH * 0.5f).coerceAtLeast(safeCompH))

        if (!initializedPosition) {
            posX = w * 0.5f
            posY = floorY
            walkTargetX = posX
            initializedPosition = true
        } else {
            posX = clampX(posX)
            if (state != CompanionState.DRAG && state != CompanionState.FALL) {
                posY = floorY
            } else {
                posY = posY.coerceIn(ceilingY, floorY)
            }
            walkTargetX = clampX(walkTargetX)
        }
        publishHitBounds(hitInteractive)
    }

    fun setInteractive(enabled: Boolean) {
        hitInteractive = enabled
        publishHitBounds(enabled)
    }

    fun resetPositionToSafeFloorCenter() {
        posX = clampX(viewportWidth * 0.5f)
        posY = floorY
        velX = 0f
        velY = 0f
        dragSwingDeg = 0f
        tapReactProgress = 0f
        state = CompanionState.IDLE
        stateTimerSec = 0f
        nextDecisionSec = 2.6f
        idleCycleCount = 0
        walkTargetX = posX
        landingSquashPending = false
        publishHitBounds(hitInteractive)
    }

    /**
     * Thread-safe O(1) hit test against the 30 mm physical bounding box.
     * Returns `false` immediately when companion is OFF, hidden, or touch is outside bounds.
     */
    fun hitTest(xPx: Float, yPx: Float): Boolean {
        if (!hitInteractive) return false
        if (!xPx.isFinite() || !yPx.isFinite()) return false
        return xPx >= hitMinX && xPx <= hitMaxX && yPx >= hitMinY && yPx <= hitMaxY
    }

    fun getStrideLengthPx(): Float = (companionHeightPx * 0.62f).coerceAtLeast(24f)

    /**
     * LTPO adaptive FPS recommendation strictly per Walk-First MVP specification:
     * - `0` when `!isVisible`
     * - `60` during `WALK`, `DRAG`, `FALL`, `TAP_REACT`
     * - `24` during `IDLE`, `SIT`
     * - `12` during `SLEEP`
     */
    fun recommendedFps(isVisible: Boolean): Int {
        if (!isVisible) return FPS_HIDDEN
        return when (state) {
            CompanionState.WALK,
            CompanionState.DRAG,
            CompanionState.FALL,
            CompanionState.TAP_REACT -> FPS_ACTIVE
            CompanionState.IDLE,
            CompanionState.SIT -> FPS_CALM
            CompanionState.SLEEP -> FPS_SLEEP
        }
    }

    fun consumeLandingSquashFlag(): Boolean {
        val pending = landingSquashPending
        landingSquashPending = false
        return pending
    }

    fun onTapInsideBounds() {
        if (state == CompanionState.DRAG || state == CompanionState.FALL) return
        state = CompanionState.TAP_REACT
        stateTimerSec = 0f
        tapReactProgress = 0f
        velX = 0f
        velY = 0f
        posY = floorY
        idleCycleCount = 0
        publishHitBounds(hitInteractive)
    }

    fun onDragStart(pointerX: Float, pointerY: Float) {
        state = CompanionState.DRAG
        stateTimerSec = 0f
        velX = 0f
        velY = 0f
        dragSwingDeg = 0f
        idleCycleCount = 0
        dragTargetX = clampX(pointerX)
        dragTargetY = (pointerY + companionHeightPx * 0.45f).coerceIn(ceilingY, floorY)
        lastDragX = dragTargetX
        posX = dragTargetX
        posY = dragTargetY
        publishHitBounds(hitInteractive)
    }

    fun onDragMove(pointerX: Float, pointerY: Float) {
        if (state != CompanionState.DRAG) {
            onDragStart(pointerX, pointerY)
            return
        }
        val nextX = clampX(pointerX)
        val nextY = (pointerY + companionHeightPx * 0.45f).coerceIn(ceilingY, floorY)
        val dx = nextX - lastDragX
        lastDragX = nextX
        dragTargetX = nextX
        dragTargetY = nextY
        if (abs(dx) > 1.0f) {
            facingSign = if (dx >= 0f) 1f else -1f
        }
        val rawSwing = (-dx * 1.15f).coerceIn(-MAX_DRAG_SWING_DEG, MAX_DRAG_SWING_DEG)
        dragSwingDeg = (dragSwingDeg * 0.65f + rawSwing * 0.35f).coerceIn(-MAX_DRAG_SWING_DEG, MAX_DRAG_SWING_DEG)
    }

    fun onDragRelease(releaseVelXPxPerSec: Float = 0f, releaseVelYPxPerSec: Float = 0f) {
        if (state != CompanionState.DRAG) return
        val safeVx = if (releaseVelXPxPerSec.isFinite()) releaseVelXPxPerSec.coerceIn(-900f, 900f) else 0f
        val safeVy = if (releaseVelYPxPerSec.isFinite()) releaseVelYPxPerSec.coerceIn(-700f, 900f) else 0f
        if (posY < floorY - 2f || safeVy < -60f) {
            state = CompanionState.FALL
            stateTimerSec = 0f
            velX = safeVx
            velY = safeVy
            dragSwingDeg = 0f
        } else {
            posY = floorY
            velX = 0f
            velY = 0f
            dragSwingDeg = 0f
            state = CompanionState.IDLE
            stateTimerSec = 0f
            nextDecisionSec = 2.5f
        }
        publishHitBounds(hitInteractive)
    }

    fun onDragCancel() {
        onDragRelease(0f, 0f)
    }

    /**
     * Deterministic state setter for unit testing and preview transitions.
     */
    fun forceStateForTest(newState: CompanionState, targetX: Float = walkTargetX) {
        state = newState
        stateTimerSec = 0f
        tapReactProgress = 0f
        when (newState) {
            CompanionState.WALK -> {
                walkTargetX = clampX(targetX)
                facingSign = if (walkTargetX >= posX) 1f else -1f
                posY = floorY
            }
            CompanionState.FALL -> {
                posY = (floorY - companionHeightPx * 0.9f).coerceAtLeast(ceilingY)
                velY = 0f
            }
            CompanionState.DRAG -> {
                dragTargetX = posX
                dragTargetY = (floorY - companionHeightPx * 0.5f).coerceAtLeast(ceilingY)
                posY = dragTargetY
            }
            else -> {
                posY = floorY
                velX = 0f
                velY = 0f
            }
        }
        publishHitBounds(hitInteractive)
    }

    fun step(dtSec: Float) {
        val dt = if (dtSec.isFinite()) dtSec.coerceIn(SpringBone.MIN_DT_SEC, SpringBone.MAX_DT_SEC) else SpringBone.MIN_DT_SEC
        stateTimerSec += dt

        when (state) {
            CompanionState.IDLE -> {
                velX = 0f
                velY = 0f
                posY = floorY
                dragSwingDeg *= (1f - (dt * 8f).coerceAtMost(1f))
                if (stateTimerSec >= nextDecisionSec) {
                    chooseNextIdleTransition()
                }
            }

            CompanionState.WALK -> {
                posY = floorY
                velY = 0f
                val dx = walkTargetX - posX
                val dist = abs(dx)
                val maxSpeed = companionHeightPx * WALK_MAX_SPEED_HEIGHTS_PER_SEC
                val accel = companionHeightPx * WALK_ACCEL_HEIGHTS_PER_SEC2
                val easeOutDist = (companionHeightPx * WALK_EASE_OUT_DIST_HEIGHTS).coerceAtLeast(18f)

                if (dist <= 3.0f) {
                    posX = clampX(walkTargetX)
                    velX = 0f
                    state = CompanionState.IDLE
                    stateTimerSec = 0f
                    nextDecisionSec = 2.4f + nextUnitFloat() * 3.2f
                } else {
                    val dir = if (dx >= 0f) 1f else -1f
                    facingSign = dir
                    val desiredSpeed = if (dist < easeOutDist) {
                        maxSpeed * (dist / easeOutDist).coerceIn(0.18f, 1.0f)
                    } else {
                        maxSpeed
                    }
                    val targetVel = dir * desiredSpeed
                    val deltaV = targetVel - velX
                    val maxStepV = accel * dt
                    velX += deltaV.coerceIn(-maxStepV, maxStepV)
                    val nextX = posX + velX * dt
                    if (nextX <= horizontalMarginPx || nextX >= viewportWidth - horizontalMarginPx) {
                        posX = clampX(nextX)
                        velX = 0f
                        state = CompanionState.IDLE
                        stateTimerSec = 0f
                        nextDecisionSec = 2.0f + nextUnitFloat() * 2.5f
                    } else {
                        posX = nextX
                    }
                }
            }

            CompanionState.SIT -> {
                velX = 0f
                velY = 0f
                posY = floorY
                if (stateTimerSec >= nextDecisionSec) {
                    if (nextUnitFloat() < 0.65f) {
                        state = CompanionState.SLEEP
                        stateTimerSec = 0f
                        nextDecisionSec = 10.0f + nextUnitFloat() * 8.0f
                    } else {
                        state = CompanionState.IDLE
                        stateTimerSec = 0f
                        nextDecisionSec = 2.5f + nextUnitFloat() * 2.5f
                    }
                }
            }

            CompanionState.SLEEP -> {
                velX = 0f
                velY = 0f
                posY = floorY
                if (stateTimerSec >= nextDecisionSec) {
                    state = CompanionState.IDLE
                    stateTimerSec = 0f
                    nextDecisionSec = 3.0f + nextUnitFloat() * 3.0f
                    idleCycleCount = 0
                }
            }

            CompanionState.DRAG -> {
                val followAlpha = (dt * 24f).coerceIn(0.15f, 1.0f)
                val prevX = posX
                posX = clampX(posX + (dragTargetX - posX) * followAlpha)
                posY = (posY + (dragTargetY - posY) * followAlpha).coerceIn(ceilingY, floorY)
                velX = (posX - prevX) / dt
                velY = 0f
                dragSwingDeg *= (1f - (dt * 6f).coerceAtMost(0.5f))
                dragSwingDeg = dragSwingDeg.coerceIn(-MAX_DRAG_SWING_DEG, MAX_DRAG_SWING_DEG)
            }

            CompanionState.FALL -> {
                velY += GRAVITY_PX_PER_SEC2 * dt
                var nextX = posX + velX * dt
                if (nextX < horizontalMarginPx) {
                    nextX = horizontalMarginPx
                    velX = abs(velX) * 0.35f
                    facingSign = 1f
                } else if (nextX > viewportWidth - horizontalMarginPx) {
                    nextX = viewportWidth - horizontalMarginPx
                    velX = -abs(velX) * 0.35f
                    facingSign = -1f
                }
                posX = nextX
                velX *= (1f - (dt * 1.4f).coerceAtMost(0.4f))

                var nextY = posY + velY * dt
                if (nextY < ceilingY) {
                    nextY = ceilingY
                    if (velY < 0f) velY = -velY * 0.25f
                }
                if (nextY >= floorY) {
                    posY = floorY
                    velX = 0f
                    velY = 0f
                    dragSwingDeg = 0f
                    landingSquashPending = true
                    state = CompanionState.IDLE
                    stateTimerSec = 0f
                    nextDecisionSec = 2.4f + nextUnitFloat() * 2.5f
                } else {
                    posY = nextY
                }
            }

            CompanionState.TAP_REACT -> {
                velX = 0f
                velY = 0f
                posY = floorY
                tapReactProgress = (stateTimerSec / TAP_REACT_DURATION_SEC).coerceIn(0f, 1f)
                if (stateTimerSec >= TAP_REACT_DURATION_SEC) {
                    tapReactProgress = 0f
                    state = CompanionState.IDLE
                    stateTimerSec = 0f
                    nextDecisionSec = 2.5f + nextUnitFloat() * 2.5f
                }
            }
        }

        posX = clampX(posX)
        publishHitBounds(hitInteractive)
    }

    private fun chooseNextIdleTransition() {
        idleCycleCount++
        val roll = nextUnitFloat()
        if (idleCycleCount >= 3 && roll < 0.35f) {
            state = CompanionState.SIT
            stateTimerSec = 0f
            nextDecisionSec = 5.5f + nextUnitFloat() * 4.5f
            return
        }
        // Walk-First MVP default: pick a clear horizontal walk destination within safe margins
        val minX = horizontalMarginPx
        val maxX = (viewportWidth - horizontalMarginPx).coerceAtLeast(minX + 1f)
        val span = maxX - minX
        var candidate = minX + nextUnitFloat() * span
        val minStep = (companionHeightPx * 0.65f).coerceAtMost(span * 0.45f)
        if (abs(candidate - posX) < minStep) {
            candidate = if (posX > (minX + maxX) * 0.5f) {
                (posX - minStep * 1.4f).coerceIn(minX, maxX)
            } else {
                (posX + minStep * 1.4f).coerceIn(minX, maxX)
            }
        }
        walkTargetX = clampX(candidate)
        facingSign = if (walkTargetX >= posX) 1f else -1f
        state = CompanionState.WALK
        stateTimerSec = 0f
    }

    private fun clampX(x: Float): Float {
        val minX = horizontalMarginPx
        val maxX = (viewportWidth - horizontalMarginPx).coerceAtLeast(minX)
        return if (x.isFinite()) x.coerceIn(minX, maxX) else (minX + maxX) * 0.5f
    }

    private fun publishHitBounds(interactive: Boolean) {
        if (!interactive) {
            hitMinX = 0f
            hitMinY = 0f
            hitMaxX = 0f
            hitMaxY = 0f
            return
        }
        val halfW = companionHeightPx * BOUNDING_BOX_WIDTH_RATIO * 0.5f
        hitMinX = posX - halfW
        hitMaxX = posX + halfW
        hitMinY = posY - companionHeightPx
        hitMaxY = posY
    }

    private fun nextUnitFloat(): Float {
        var x = prngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        prngState = if (x == 0) 0x31415927 else x
        return ((prngState ushr 1) % 10000) / 10000.0f
    }
}
// EOF_VERIFIED: CompanionPhysicsController.kt
