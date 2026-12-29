package rs.rupometar.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A cup of coffee on the dashboard. The surface swings like a damped pendulum pushed by braking, corners and shaking,
 * and spills when it climbs over the rim. The emptier the cup, the higher the rim, so the first sips go easily and the last ones hardly ever.
 */
class CoffeeCup {
    var level = 1.0
        private set
    /** How close the surface is to the rim, 0..1. */
    var slosh = 0.0
        private set

    private val x = Vec()
    private val v = Vec()

    fun still() { x.set(0.0, 0.0, 0.0); v.set(0.0, 0.0, 0.0); slosh = 0.0 }

    /** Horizontal acceleration as a vector and the vertical one, m/s2. Returns how much would spill; [spill] makes it real. */
    fun step(ax: Double, ay: Double, az: Double, vertical: Double, dt: Double): Double {
        v.set(v.x + (ax - DAMPING * v.x - STIFFNESS * x.x) * dt, v.y + (ay - DAMPING * v.y - STIFFNESS * x.y) * dt, v.z + (az - DAMPING * v.z - STIFFNESS * x.z) * dt)
        x.set(x.x + v.x * dt, x.y + v.y * dt, x.z + v.z * dt)
        // In g: a steady push of 0.3 g gives 0.3
        val tilt = x.norm() * STIFFNESS / RideEngine.G
        val rim = 0.28 + (1 - level) * 1.1
        val jump = abs(vertical) / RideEngine.G
        val jumpRim = 0.35 + (1 - level) * 1.6
        slosh = min(1.0, max(tilt / rim, jump / jumpRim * 0.8))
        return max(0.0, tilt - rim) * 0.35 * dt + max(0.0, jump - jumpRim) * 0.6 * dt
    }

    fun spill(amount: Double) { level = max(0.0, level - amount) }

    private companion object {
        const val STIFFNESS = (2 * PI * 2.2) * (2 * PI * 2.2)
        const val DAMPING = 2 * 0.12 * 2 * PI * 2.2
    }
}
