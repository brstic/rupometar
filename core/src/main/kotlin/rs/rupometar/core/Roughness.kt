package rs.rupometar.core

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** How bad a stretch of road is, in words. The limits are on the 0..100 index. */
enum class Grade(val from: Int) { GLASS(0), FINE(20), SHAKY(40), BAD(60), MOON(80);
    companion object { fun of(index: Int): Grade = entries.last { index >= it.from } }
}

object Roughness {
    const val REFERENCE_SPEED = 50 / 3.6

    /** Set so that the first street that was called really bad by somebody in the car gets a bad grade. */
    private const val SCALE = 0.95

    /**
     * On a road whose height spectrum falls with the square of the frequency (the usual model, ISO 8608) the wheels feel
     * noise that grows with speed, and the body's acceleration grows with the square root of it.
     */
    fun speedFactor(speed: Double): Double = sqrt(REFERENCE_SPEED / max(speed, 2.0))

    /** 0 is glass, 100 is the surface of the Moon. Relative: comparable within this app, it is not the official IRI. */
    fun index(roughness: Double, gain: Double): Int {
        if (roughness.isNaN()) return 0
        val r = max(0.0, roughness * gain - 0.15)
        return (100 * (1 - exp(-r / SCALE))).toInt().coerceIn(0, 100)
    }

    /** The other way around, for data that arrives as an index. */
    fun fromIndex(index: Int): Double = 0.15 - SCALE * kotlin.math.ln(1 - min(index, 99) / 100.0)
}

/**
 * The same road shakes a soft car less than a hard one. The gain of a vehicle multiplies its measurements so that they fit the others.
 */
object Calibration {
    private const val SMOOTH_ROAD = 0.45

    /**
     * [own]: raw roughness by cell, driven in this vehicle. [others]: roughness by cell from the other vehicles, already multiplied by their gain.
     * With enough shared road the ratio is measured. Without it, the smoothest tenth of the driven road is taken to be decent asphalt;
     * that is only a guess, so it counts more as kilometres add up and may never change the result by much.
     */
    fun gain(type: VehicleType, own: Map<Long, Double>, others: Map<Long, Double>): Double {
        val shared = own.keys.filter { it in others && own.getValue(it) > 0.05 }
        if (shared.size >= 20) {
            val ratio = median(shared.map { others.getValue(it) / own.getValue(it) })
            return ratio.coerceIn(type.gain * 0.3, type.gain * 3)
        }
        if (own.size < 100) return type.gain
        val smooth = own.values.sorted()[own.size / 10]
        val km = own.size * 0.05
        val weight = km / (km + 30)
        val guess = (SMOOTH_ROAD / max(smooth * type.gain, 0.05)).coerceIn(0.6, 1.6)
        return type.gain * guess.pow(weight)
    }

    private fun median(v: List<Double>): Double = v.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
}
