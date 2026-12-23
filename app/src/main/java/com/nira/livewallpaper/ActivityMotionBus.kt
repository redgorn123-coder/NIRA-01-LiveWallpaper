package com.nira.livewallpaper

import android.content.Context
import android.os.SystemClock
import java.util.Calendar
import java.util.Locale

/**
 * 4-Phase Time-of-Day Ambient Classification (V3.4.4 / VC 20 — Zero-Wakeup, Offline 100%).
 * Provides soft background ambient tint RGB (strictly applied to Layer 1 Stage ONLY — never tints character face!).
 */
enum class DayTimePhase(
    val shortCode: String,
    val labelTh: String,
    val tintR: Float,
    val tintG: Float,
    val tintB: Float,
    val tintStrength: Float
) {
    EARLY_MORNING("MORNING", "เช้าตรู่", 1.00f, 0.82f, 0.58f, 0.14f),
    DAYTIME("DAY", "กลางวัน", 0.72f, 0.90f, 1.00f, 0.08f),
    EVENING("EVENING", "ช่วงเย็น", 0.96f, 0.56f, 0.38f, 0.16f),
    NIGHT_AMOLED("NIGHT", "กลางคืน AMOLED", 0.04f, 0.10f, 0.22f, 0.20f);

    companion object {
        fun fromHourOfDay(hour24: Int): DayTimePhase {
            val h = hour24.coerceIn(0, 23)
            return when (h) {
                in 5..9 -> EARLY_MORNING
                in 10..16 -> DAYTIME
                in 17..21 -> EVENING
                else -> NIGHT_AMOLED
            }
        }
    }
}

/**
 * Zero-GC Reusable Activity Motion State Snapshot (V3.4.4 / VC 20).
 * Aggregates 5 real device/offline sources + forward-compatible V3.5.0 (`25d_rig_9part`) motion ports:
 *   - windSwayStrength : scales hair/cloth/rain energy with Rain / Storm / PM2.5
 *   - energyPulseGain  : amplifies ring/rim glow during 3.0s Charging Surge / Unlock / Tap / Audio
 *   - moodCalmFactor   : calms motion amplitude during Night AMOLED / Idle
 */
class ActivityMotionState {
    // 1. Real-Time Clock & 4-Phase Time-of-Day
    var hour24: Int = 12
    var minute: Int = 0
    var dayOfYear: Int = 1
    var dayTimePhase: DayTimePhase = DayTimePhase.DAYTIME
    var clockFormatted: String = "12:00"
    var dateShortFormatted: String = "MON, 1 JAN"

    // 2. Offline Weather & PM2.5 Cache (read strictly from WeatherStateStore — 0% Network)
    var weatherCondition: WeatherCondition = WeatherCondition.CLEAR
    var weatherTempC: Float = 30.0f
    var weatherPm25: Float = 18.0f
    var weatherFxActive: Boolean = false
    var weatherIntensityScale: Float = 0.0f

    // 3. Battery & 3.0s Charging Surge
    var batteryPercent: Int = 72
    var isCharging: Boolean = false
    var chargingSurgeProgress: Float = 0.0f // 0..1 active during 3.0s plug-in surge
    var lowBatteryGuard: Boolean = false

    // 4. Unlock, Tap & Audio Device Pulses
    var unlockWakePulse: Float = 0.0f
    var tapPulse: Float = 0.0f
    var audioPulse: Float = 0.0f
    var lastAudioLabel: String = ""

    // 5. Night AMOLED & Forward-Compatible V3.5.0 (`25d_rig_9part`) Motion Ports
    var isNightAmoledActive: Boolean = false
    var windSwayStrength: Float = 1.0f
    var energyPulseGain: Float = 1.0f
    var moodCalmFactor: Float = 0.0f
    var activeBurstActive: Boolean = false

    fun compactDiagBadge(): String {
        val surgeTag = if (chargingSurgeProgress > 0.01f) "+SURGE" else ""
        val burstTag = if (activeBurstActive) "/BURST" else "/IDLE"
        return "${dayTimePhase.shortCode}$surgeTag$burstTag(W=${String.format(Locale.US, "%.2f", windSwayStrength)})"
    }
}

/**
 * Central Zero-GC Activity Signal Bus (V3.4.4 / VC 20 — 100% Offline, 0% Screen-Off Wakeup).
 * Drives Layer 1.5 DepthClockRenderer, Layer 1 4-Phase Ambient Tint, Layer 2/3 Charging Surge,
 * Weather x Motion sync, and LTPO Active Burst (2.5-3.5s -> 20-30fps Idle -> 0fps Screen-Off).
 */
class ActivityMotionBus(private val context: Context) {
    companion object {
        const val CHARGING_SURGE_DURATION_SEC = 3.0f
        const val UNLOCK_WAKE_DURATION_SEC = 2.6f
        const val TAP_PULSE_DURATION_SEC = 2.5f
        const val AUDIO_PULSE_DURATION_SEC = 2.5f
        const val CLOCK_REFRESH_INTERVAL_MS = 1000L

        private val SHORT_DAYS = arrayOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
        private val SHORT_MONTHS = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
    }

    val state: ActivityMotionState = ActivityMotionState()

    private val calendar: Calendar = Calendar.getInstance()
    private var lastClockCheckUptimeMs: Long = 0L
    private var burstUntilUptimeMs: Long = 0L
    private var chargingSurgeElapsedSec: Float = -1.0f
    private var unlockWakeElapsedSec: Float = -1.0f
    private var tapPulseElapsedSec: Float = -1.0f
    private var audioPulseElapsedSec: Float = -1.0f

    fun triggerChargingSurge(isPluggedIn: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (isPluggedIn) {
            chargingSurgeElapsedSec = 0.0f
            extendBurstWindow(now, 3500L)
        } else {
            chargingSurgeElapsedSec = -1.0f
            extendBurstWindow(now, 2500L)
        }
    }

    fun triggerUnlockWake() {
        val now = SystemClock.uptimeMillis()
        unlockWakeElapsedSec = 0.0f
        extendBurstWindow(now, 3000L)
    }

    fun triggerTapPulse() {
        val now = SystemClock.uptimeMillis()
        tapPulseElapsedSec = 0.0f
        extendBurstWindow(now, 2500L)
    }

    fun triggerAudioPulse(label: String) {
        val now = SystemClock.uptimeMillis()
        audioPulseElapsedSec = 0.0f
        state.lastAudioLabel = label.take(36)
        extendBurstWindow(now, 2800L)
    }

    fun forceClockRefreshNow() {
        lastClockCheckUptimeMs = 0L
    }

    fun isBurstActive(nowUptimeMs: Long = SystemClock.uptimeMillis()): Boolean {
        return nowUptimeMs < burstUntilUptimeMs ||
            chargingSurgeElapsedSec >= 0.0f ||
            unlockWakeElapsedSec >= 0.0f ||
            tapPulseElapsedSec >= 0.0f ||
            audioPulseElapsedSec >= 0.0f
    }

    /**
     * Zero-GC per-frame update strictly called on GLThread while screen is visible.
     */
    fun updateFrame(
        dtSec: Float,
        nowUptimeMs: Long,
        batteryPercent: Int,
        isCharging: Boolean,
        weatherSnapshot: WeatherSnapshot,
        weatherFxEnabled: Boolean,
        nightActive: Boolean
    ): ActivityMotionState {
        val dt = dtSec.coerceIn(0.001f, 0.1f)

        // 1. Refresh wall-clock at <= 1 Hz while visible (zero allocation)
        if (lastClockCheckUptimeMs == 0L || (nowUptimeMs - lastClockCheckUptimeMs) >= CLOCK_REFRESH_INTERVAL_MS) {
            lastClockCheckUptimeMs = nowUptimeMs
            calendar.timeInMillis = System.currentTimeMillis()
            val h = calendar.get(Calendar.HOUR_OF_DAY)
            val m = calendar.get(Calendar.MINUTE)
            val doy = calendar.get(Calendar.DAY_OF_YEAR)
            if (h != state.hour24 || m != state.minute || doy != state.dayOfYear) {
                state.hour24 = h
                state.minute = m
                state.dayOfYear = doy
                state.dayTimePhase = DayTimePhase.fromHourOfDay(h)
                state.clockFormatted = formatClockHHmm(h, m)
                val dow = (calendar.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
                val dom = calendar.get(Calendar.DAY_OF_MONTH)
                val mon = calendar.get(Calendar.MONTH).coerceIn(0, 11)
                state.dateShortFormatted = "${SHORT_DAYS[dow]}, $dom ${SHORT_MONTHS[mon]}"
            }
        }

        // 2. Sync Offline Weather & PM2.5
        state.weatherCondition = weatherSnapshot.condition
        state.weatherTempC = weatherSnapshot.tempC
        state.weatherPm25 = weatherSnapshot.pm25Ugm3
        state.weatherFxActive = weatherFxEnabled && weatherSnapshot.fxIntensity != WeatherFxIntensity.OFF
        state.weatherIntensityScale = if (state.weatherFxActive) weatherSnapshot.fxIntensity.scale else 0.0f

        // 3. Sync Battery & 3.0s Charging Surge envelope
        state.batteryPercent = batteryPercent.coerceIn(0, 100)
        state.isCharging = isCharging
        state.lowBatteryGuard = state.batteryPercent < 20 && !isCharging
        if (chargingSurgeElapsedSec >= 0.0f) {
            chargingSurgeElapsedSec += dt
            if (chargingSurgeElapsedSec >= CHARGING_SURGE_DURATION_SEC) {
                chargingSurgeElapsedSec = -1.0f
                state.chargingSurgeProgress = 0.0f
            } else {
                val u = (chargingSurgeElapsedSec / CHARGING_SURGE_DURATION_SEC).coerceIn(0.0f, 1.0f)
                // Fast rise (0..0.15) then smooth decay (0.15..1.0)
                state.chargingSurgeProgress = if (u < 0.15f) (u / 0.15f) else (1.0f - ((u - 0.15f) / 0.85f))
            }
        } else {
            state.chargingSurgeProgress = 0.0f
        }

        // 4. Advance Unlock, Tap & Audio pulses
        state.unlockWakePulse = advancePulse(unlockWakeElapsedSec, UNLOCK_WAKE_DURATION_SEC, dt) { next: Float ->
            unlockWakeElapsedSec = next
        }
        state.tapPulse = advancePulse(tapPulseElapsedSec, TAP_PULSE_DURATION_SEC, dt) { next: Float ->
            tapPulseElapsedSec = next
        }
        state.audioPulse = advancePulse(audioPulseElapsedSec, AUDIO_PULSE_DURATION_SEC, dt) { next: Float ->
            audioPulseElapsedSec = next
        }

        // 5. Compute Forward-Compatible V3.5.0 (`25d_rig_9part`) Motion Ports
        state.isNightAmoledActive = nightActive
        val weatherWind = when {
            !state.weatherFxActive -> 1.0f
            state.weatherCondition == WeatherCondition.STORM -> 1.0f + 0.85f * state.weatherIntensityScale
            state.weatherCondition == WeatherCondition.RAIN -> 1.0f + 0.48f * state.weatherIntensityScale
            state.weatherCondition == WeatherCondition.HAZE_PM25 -> 1.0f + 0.20f * state.weatherIntensityScale
            else -> 1.0f + 0.12f * state.weatherIntensityScale
        }
        state.moodCalmFactor = when {
            nightActive -> 0.72f
            state.dayTimePhase == DayTimePhase.NIGHT_AMOLED -> 0.45f
            state.lowBatteryGuard -> 0.55f
            else -> 0.0f
        }
        val calmDamp = 1.0f - (state.moodCalmFactor * 0.35f)
        state.windSwayStrength = (weatherWind * calmDamp).coerceIn(0.55f, 2.0f)
        val surgeBoost = state.chargingSurgeProgress * 0.65f +
            state.unlockWakePulse * 0.35f +
            state.tapPulse * 0.28f +
            state.audioPulse * 0.32f
        state.energyPulseGain = (1.0f + surgeBoost).coerceIn(0.85f, 2.15f)
        state.activeBurstActive = isBurstActive(nowUptimeMs)
        return state
    }

    private inline fun advancePulse(
        currentElapsed: Float,
        durationSec: Float,
        dt: Float,
        setElapsed: (Float) -> Unit
    ): Float {
        if (currentElapsed < 0.0f) return 0.0f
        val next = currentElapsed + dt
        if (next >= durationSec) {
            setElapsed(-1.0f)
            return 0.0f
        }
        setElapsed(next)
        val u = (next / durationSec).coerceIn(0.0f, 1.0f)
        return (1.0f - u) * (1.0f - u)
    }

    private fun extendBurstWindow(nowMs: Long, durationMs: Long) {
        val candidate = nowMs + durationMs.coerceIn(2500L, 3500L)
        if (candidate > burstUntilUptimeMs) {
            burstUntilUptimeMs = candidate
        }
    }

    private fun formatClockHHmm(h: Int, m: Int): String {
        val h1 = ('0'.code + (h / 10)).toChar()
        val h2 = ('0'.code + (h % 10)).toChar()
        val m1 = ('0'.code + (m / 10)).toChar()
        val m2 = ('0'.code + (m % 10)).toChar()
        return "$h1$h2:$m1$m2"
    }
}
// EOF_VERIFIED: ActivityMotionBus.kt
