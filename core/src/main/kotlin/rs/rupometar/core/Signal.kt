package rs.rupometar.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Second-order Butterworth filter, one value at a time. */
class Biquad private constructor(
    private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double,
) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun step(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun reset() { z1 = 0.0; z2 = 0.0 }

    companion object {
        private val Q = 1 / sqrt(2.0)

        fun lowPass(hz: Double, rate: Double): Biquad {
            val w = 2 * PI * hz / rate; val c = cos(w); val alpha = sin(w) / (2 * Q); val a0 = 1 + alpha
            return Biquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }

        fun highPass(hz: Double, rate: Double): Biquad {
            val w = 2 * PI * hz / rate; val c = cos(w); val alpha = sin(w) / (2 * Q); val a0 = 1 + alpha
            return Biquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }
    }
}

/** First-order low-pass with a time constant in seconds. The first value is taken as it is. */
class Smooth(private val tau: Double) {
    var value = Double.NaN
        private set

    fun step(x: Double, dt: Double): Double {
        value = if (value.isNaN()) x else value + (x - value) * (1 - exp(-dt / tau))
        return value
    }

    fun reset() { value = Double.NaN }
}

/** A mutable 3D vector, so the 100 Hz loop does not allocate. */
class Vec(@JvmField var x: Double = 0.0, @JvmField var y: Double = 0.0, @JvmField var z: Double = 0.0) {
    fun set(ax: Double, ay: Double, az: Double) { x = ax; y = ay; z = az }
    fun set(o: Vec) { x = o.x; y = o.y; z = o.z }
    fun dot(o: Vec) = x * o.x + y * o.y + z * o.z
    fun norm() = sqrt(dot(this))
    fun approach(ax: Double, ay: Double, az: Double, k: Double) { x += (ax - x) * k; y += (ay - y) * k; z += (az - z) * k }
}

/**
 * Where "up" is, in the phone's own axes. The gyroscope turns the estimate at once when the phone turns,
 * the accelerometer corrects it slowly, so neither braking nor a pothole moves it much.
 */
class GravityTracker(private val tau: Double = 3.0) {
    val g = Vec()
    val up = Vec(0.0, 0.0, 1.0)
    private var age = -1.0

    fun step(a: Vec, w: Vec, dt: Double) {
        if (age < 0) { g.set(a); age = 0.0 }
        // A vector that is fixed in the world turns by -w in the axes of the phone
        val gx = g.x - (w.y * g.z - w.z * g.y) * dt
        val gy = g.y - (w.z * g.x - w.x * g.z) * dt
        val gz = g.z - (w.x * g.y - w.y * g.x) * dt
        g.set(gx, gy, gz)
        age += dt
        g.approach(a.x, a.y, a.z, 1 - exp(-dt / minOf(tau, 0.3 + age)))
        val n = g.norm()
        if (n > 1) up.set(g.x / n, g.y / n, g.z / n)
    }

    fun reset() { age = -1.0 }
}
