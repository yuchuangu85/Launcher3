package com.android.launcher3.mx.widget

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Kotlin horological math utilities for mechanical clock animations and kinematics.
 * Kept Android-free so it can be directly verified by standalone JVM tests.
 */
object MxMechanicalClockMath {
    const val DEFAULT_BEATS_PER_SECOND = 8
    const val DEFAULT_BALANCE_FREQ_HZ = 4.0
    const val DEFAULT_BALANCE_AMPLITUDE_DEG = 135.0

    /**
     * Converts continuous wall-clock seconds + milliseconds into a crisp mechanical sweep
     * simulating a high-beat escapement (default 28,800 vph = 8 beats/sec) with subtle
     * pallet-fork micro-impulse settling.
     */
    @JvmStatic
    @JvmOverloads
    fun mechanicalBeatSeconds(
        second: Int,
        millis: Int,
        beatsPerSecond: Int = DEFAULT_BEATS_PER_SECOND,
    ): Float {
        val bps = beatsPerSecond.coerceAtLeast(1)
        val clampedSecond = ((second % 60) + 60) % 60
        val clampedMillis = millis.coerceIn(0, 999)
        val totalBeats = (clampedSecond + clampedMillis / 1000.0) * bps
        val beatIndex = totalBeats.toInt()
        val frac = totalBeats - beatIndex
        // Fast tick snap over the first ~38% of the beat interval with slight damped settle.
        val shaped = if (frac < 0.38) {
            val t = frac / 0.38
            val eased = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t)
            eased * 1.06
        } else {
            val t = (frac - 0.38) / 0.62
            1.06 - 0.06 * (t * t * (3.0 - 2.0 * t))
        }
        val value = (beatIndex + shaped) / bps
        return (value % 60.0).toFloat()
    }

    /** Computes continuous oscillating angle in degrees for a Swiss lever balance wheel. */
    @JvmStatic
    @JvmOverloads
    fun balanceWheelAngleDeg(
        timeMs: Long,
        freqHz: Double = DEFAULT_BALANCE_FREQ_HZ,
        amplitudeDeg: Double = DEFAULT_BALANCE_AMPLITUDE_DEG,
    ): Float {
        val omega = 2.0 * PI * freqHz
        return (sin(timeMs / 1000.0 * omega) * amplitudeDeg).toFloat()
    }

    /**
     * Computes radial breathing factor for the hairspring concentric spiral based on current
     * balance wheel displacement (returns ~0.84..1.16).
     */
    @JvmStatic
    @JvmOverloads
    fun hairspringBreathFactor(
        balanceAngleDeg: Float,
        amplitudeDeg: Double = DEFAULT_BALANCE_AMPLITUDE_DEG,
    ): Float {
        val normalized = if (amplitudeDeg == 0.0) 0.0 else (balanceAngleDeg / amplitudeDeg).coerceIn(-1.0, 1.0)
        return (1.0 + normalized * 0.16).toFloat()
    }

    /**
     * Computes the exact meshing angle in degrees of a driven gear coupled to a driver gear.
     * Rotation reverses direction and scales inversely by tooth count.
     */
    @JvmStatic
    @JvmOverloads
    fun gearAngleDeg(
        timeMs: Long,
        driverRpm: Double,
        driverTeeth: Int,
        drivenTeeth: Int,
        phaseOffsetDeg: Double = 0.0,
    ): Float {
        val safeDriven = drivenTeeth.coerceAtLeast(1)
        val driverDeg = (timeMs / 60000.0) * driverRpm * 360.0
        val ratio = -driverTeeth.toDouble() / safeDriven.toDouble()
        return ((driverDeg * ratio + phaseOffsetDeg) % 360.0).toFloat()
    }

    /** Continuous hour hand angle (0° = 12 o'clock, clockwise). */
    @JvmStatic
    fun hourHandAngleDeg(hour24: Int, minute: Int, second: Int): Float {
        val h12 = ((hour24 % 12) + 12) % 12
        val m = minute.coerceIn(0, 59)
        val s = second.coerceIn(0, 59)
        return ((h12 + m / 60.0 + s / 3600.0) * 30.0).toFloat()
    }

    /** Continuous minute hand angle (0° = 12 o'clock, clockwise). */
    @JvmStatic
    fun minuteHandAngleDeg(minute: Int, smoothSeconds: Float): Float {
        val m = minute.coerceIn(0, 59)
        return (((m + smoothSeconds / 60.0) * 6.0) % 360.0).toFloat()
    }

    /** Second hand angle (0° = 12 o'clock, clockwise). */
    @JvmStatic
    fun secondHandAngleDeg(smoothSeconds: Float): Float =
        ((smoothSeconds * 6.0f) % 360f + 360f) % 360f

    /**
     * Maps battery percentage (0..100) to a power-reserve indicator angle in degrees.
     * Default arc spans from [startDeg] (-110°, empty) to [endDeg] (+110°, full).
     */
    @JvmStatic
    @JvmOverloads
    fun powerReserveAngleDeg(
        batteryPercent: Int,
        startDeg: Float = -110f,
        endDeg: Float = 110f,
    ): Float {
        val clamped = batteryPercent.coerceIn(0, 100) / 100f
        return startDeg + (endDeg - startDeg) * clamped
    }

    /** Smoothly interpolates a 2D tilt component toward target. */
    @JvmStatic
    fun smoothTilt(current: Float, target: Float, alpha: Float = 0.14f): Float =
        current + (target - current) * alpha.coerceIn(0f, 1f)

    /** Helper for placing points along a watch dial circle (0° = 12 o'clock, clockwise). */
    @JvmStatic
    fun dialX(cx: Float, radius: Float, angleDeg: Float): Float =
        cx + radius * sin(Math.toRadians(angleDeg.toDouble())).toFloat()

    @JvmStatic
    fun dialY(cy: Float, radius: Float, angleDeg: Float): Float =
        cy - radius * cos(Math.toRadians(angleDeg.toDouble())).toFloat()

    /**
     * Returns normalized lunar phase in [0, 1): 0 = new moon, 0.25 = first quarter,
     * 0.5 = full moon, 0.75 = last quarter.
     * Reference new moon epoch: 2000-01-06T18:14:00Z (947182440000 ms).
     */
    @JvmStatic
    fun moonPhaseProgress(timeMs: Long): Float {
        val synodicPeriodMs = 29.53058867 * 86_400_000.0
        val knownNewMoonMs = 947_182_440_000.0
        val raw = ((timeMs - knownNewMoonMs) % synodicPeriodMs) / synodicPeriodMs
        val normalized = if (raw < 0.0) raw + 1.0 else raw
        return normalized.toFloat().coerceIn(0f, 0.999999f)
    }
}
