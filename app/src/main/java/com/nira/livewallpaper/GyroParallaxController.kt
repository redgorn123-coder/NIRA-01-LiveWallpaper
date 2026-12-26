package com.nira.livewallpaper

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.abs

/**
 * Low-Power Gyroscope 2.5D Parallax Controller (V3.1.0 / VC 10 — Zero-GC).
 *
 * Sensor Fusion Priority:
 *   1. Sensor.TYPE_GAME_ROTATION_VECTOR at 33,333 us (~30Hz)
 *   2. Fallback: Sensor.TYPE_ACCELEROMETER via Low-Pass Filter
 *   3. Fallback: Disabled/Unavailable -> clean (0, 0) so home offsets drive parallax
 *
 * Features:
 *   - Soft Auto-Recenter (~7.0s time constant) so lying down/sitting up never sticks tilted
 *   - Clamped [-1.0f, +1.0f] relative Pitch/Roll output
 *   - Idle motion detection threshold (delta < 0.015f) for 20 FPS Idle Auto-Throttle
 *   - Strict start()/stop() lifecycle releasing hardware listener on screen off
 */
class GyroParallaxController(private val context: Context) : SensorEventListener {

    companion object {
        const val SAMPLING_PERIOD_US = 33_333 // ~30 Hz low-power sampling
        const val IDLE_DELTA_THRESHOLD = 0.015f
        const val AUTO_RECENTER_TAU_SEC = 7.0f
        const val MAX_TILT_RAD = 0.42f // ~24 deg full parallax range
        const val ACCEL_GRAVITY = 9.81f
    }

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val rotationSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    private val accelSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var registered = false
    private var usingRotationVector = false
    private var baselineInitialized = false

    // Pre-allocated Zero-GC math buffers
    private val rotMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var baselinePitch = 0f
    private var baselineRoll = 0f
    private var lastEventNanos = 0L

    @Volatile private var rawNormX = 0f
    @Volatile private var rawNormY = 0f
    private var smoothX = 0f
    private var smoothY = 0f

    private var lastSignificantX = 0f
    private var lastSignificantY = 0f
    @Volatile private var lastSignificantMoveMs = 0L

    var activeSensorLabel: String = "Off"
        private set

    fun isAvailable(): Boolean = (rotationSensor != null || accelSensor != null)

    fun start(enabled: Boolean) {
        if (!enabled) {
            stop()
            activeSensorLabel = "Disabled (Home Offset)"
            return
        }
        if (registered) return
        val sm = sensorManager ?: run {
            activeSensorLabel = "Unavailable (Home Offset)"
            return
        }
        baselineInitialized = false
        lastEventNanos = 0L
        try {
            when {
                rotationSensor != null -> {
                    usingRotationVector = true
                    registered = sm.registerListener(this, rotationSensor, SAMPLING_PERIOD_US)
                    activeSensorLabel = if (registered) "GAME_ROTATION_VECTOR (~30Hz)" else "Fallback (Home Offset)"
                }
                accelSensor != null -> {
                    usingRotationVector = false
                    registered = sm.registerListener(this, accelSensor, SAMPLING_PERIOD_US)
                    activeSensorLabel = if (registered) "ACCELEROMETER LPF (~30Hz)" else "Fallback (Home Offset)"
                }
                else -> {
                    registered = false
                    activeSensorLabel = "No Sensor (Home Offset)"
                }
            }
        } catch (_: Throwable) {
            registered = false
            activeSensorLabel = "Sensor Error (Home Offset)"
        }
        if (registered) {
            lastSignificantMoveMs = SystemClock.uptimeMillis()
        }
    }

    fun stop() {
        if (!registered) return
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Throwable) {
        }
        registered = false
        baselineInitialized = false
        rawNormX = 0f
        rawNormY = 0f
        activeSensorLabel = "Stopped (0Hz Screen-Off)"
    }

    fun isRegistered(): Boolean = registered

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        val nowNanos = event.timestamp
        val dtSec = if (lastEventNanos == 0L) {
            0.033f
        } else {
            ((nowNanos - lastEventNanos) / 1_000_000_000f).coerceIn(0.005f, 0.25f)
        }
        lastEventNanos = nowNanos

        var curPitch = 0f
        var curRoll = 0f

        if (usingRotationVector && event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
            SensorManager.getOrientation(rotMatrix, orientationAngles)
            curPitch = orientationAngles[1]
            curRoll = orientationAngles[2]
        } else if (event.sensor.type == Sensor.TYPE_ACCELEROMETER && event.values.size >= 3) {
            // Accelerometer fallback normalized angle estimate
            val ax = (event.values[0] / ACCEL_GRAVITY).coerceIn(-1f, 1f)
            val ay = (event.values[1] / ACCEL_GRAVITY).coerceIn(-1f, 1f)
            curRoll = -ax * 0.65f
            curPitch = ay * 0.65f
        } else {
            return
        }

        if (!baselineInitialized) {
            baselinePitch = curPitch
            baselineRoll = curRoll
            baselineInitialized = true
            rawNormX = 0f
            rawNormY = 0f
            return
        }

        // Soft Auto-Recenter (~7.0s time constant) prevents permanent tilt across postures
        val recenterAlpha = (dtSec / AUTO_RECENTER_TAU_SEC).coerceIn(0.001f, 0.08f)
        baselinePitch += (curPitch - baselinePitch) * recenterAlpha
        baselineRoll += (curRoll - baselineRoll) * recenterAlpha

        val relX = ((curRoll - baselineRoll) / MAX_TILT_RAD).coerceIn(-1f, 1f)
        val relY = ((curPitch - baselinePitch) / MAX_TILT_RAD).coerceIn(-1f, 1f)

        rawNormX = relX
        rawNormY = relY

        val delta = abs(relX - lastSignificantX) + abs(relY - lastSignificantY)
        if (delta >= IDLE_DELTA_THRESHOLD) {
            lastSignificantX = relX
            lastSignificantY = relY
            lastSignificantMoveMs = SystemClock.uptimeMillis()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op (Zero-GC)
    }

    /** Zero-GC smooth interpolation into caller-supplied float[2] buffer (supports invertGyro & Reduce Motion). */
    fun sampleSmooth(
        dtSec: Float,
        enabled: Boolean,
        strength: Float,
        outXy: FloatArray,
        invertGyro: Boolean = false,
        reduceMotion: Boolean = false
    ) {
        val active = enabled && registered && !reduceMotion && strength > 0.001f
        val sign = if (invertGyro) -1f else 1f
        val targetX = if (active) rawNormX * strength * sign else 0f
        val targetY = if (active) rawNormY * strength * sign else 0f
        val lerp = (dtSec * 8.0f).coerceIn(0f, 1f)
        smoothX += (targetX - smoothX) * lerp
        smoothY += (targetY - smoothY) * lerp
        outXy[0] = smoothX.coerceIn(-1f, 1f)
        outXy[1] = smoothY.coerceIn(-1f, 1f)
    }

    fun isRecentlyMoved(nowMs: Long, idleWindowMs: Long): Boolean {
        if (!registered) return false
        return (nowMs - lastSignificantMoveMs) < idleWindowMs
    }

    fun isReduceMotionActiveNow(): Boolean {
        return try {
            val scale = android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            com.nira.livewallpaper.theme.VisualVarietyCore.isReduceMotionScale(scale)
        } catch (_: Throwable) {
            false
        }
    }
}
// EOF_VERIFIED: GyroParallaxController.kt
