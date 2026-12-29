package rs.rupometar.core.sim

import rs.rupometar.core.Fix
import rs.rupometar.core.Geo
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.RideInput
import rs.rupometar.core.Vec
import rs.rupometar.core.VehicleType
import java.util.Random
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A stretch of road with one surface, from [fromM] to the next one. [roughness] is Gd(n0) of ISO 8608 in 1e-6 m3:
 * 16 is a new motorway, 64 good asphalt, 256 worn, 1024 bad, 4096 hardly a road.
 */
class Surface(val fromM: Double, val roughness: Double, val speed: Double)

/** Something on the road: a hole is [height] below it, a speed bump above. */
class Feature(val atM: Double, val kind: HitKind, val height: Double, val length: Double)

/** The phone in a hand, from [fromS] seconds into the ride. */
class Handling(val fromS: Double, val lengthS: Double)

/**
 * Drives a made-up vehicle over a made-up road and gives what a phone in it would measure: both axles with springs and dampers, corners,
 * traffic stops, engine vibration, a phone lying at any angle and GPS that wanders. For tests and for showing the app without driving.
 */
class Simulator(
    route: List<LatLon>,
    private val type: VehicleType,
    private val surfaces: List<Surface>,
    private val features: List<Feature> = emptyList(),
    private val stopsM: List<Double> = emptyList(),
    private val handling: List<Handling> = emptyList(),
    private val phoneTilt: Triple<Double, Double, Double> = Triple(0.4, -0.7, 1.1),
    private val gpsNoiseM: Double = 3.0,
    /** The road is the same for the same number, the rest of the randomness comes from [seed]. */
    private val roadSeed: Long = 1,
    seed: Long = 1,
    private val startNs: Long = 1_000_000_000L,
    /** Body response compared with an ordinary car. */
    private val hardness: Double = 1.0,
) {
    private val random = Random(seed)
    private val path = smoothPath(route)
    val lengthM = (path.size - 1).toDouble()
    private val bearing = DoubleArray(path.size) { i -> Geo.bearing(path[max(0, i - 1)], path[min(path.size - 1, i + 1)]) }
    /** Radians per metre, positive to the right. */
    private val curvature = DoubleArray(path.size) { i ->
        val a = bearing[max(0, i - 4)]; val b = bearing[min(path.size - 1, i + 4)]
        (((b - a) % 360 + 540) % 360 - 180) * PI / 180 / (min(path.size - 1, i + 4) - max(0, i - 4))
    }
    private val speedLimit = speedProfile()
    private val road = roadProfile()

    fun at(m: Double): LatLon {
        val i = m.toInt().coerceIn(0, path.size - 2)
        return Geo.lerp(path[i], path[i + 1], (m - i).coerceIn(0.0, 1.0))
    }

    private fun surface(m: Double) = surfaces.last { m >= it.fromM || it === surfaces.first() }

    private fun smoothPath(route: List<LatLon>): List<LatLon> {
        val even = ArrayList<LatLon>()
        var carry = 0.0
        for (i in 1 until route.size) {
            val d = Geo.distance(route[i - 1], route[i])
            var s = carry
            while (s < d) { even += Geo.lerp(route[i - 1], route[i], s / d); s += 1.0 }
            carry = s - d
        }
        val r = 9
        return List(even.size) { i ->
            val k = min(r, min(i, even.size - 1 - i))
            var lat = 0.0; var lon = 0.0
            for (j in i - k..i + k) { lat += even[j].lat; lon += even[j].lon }
            LatLon(lat / (2 * k + 1), lon / (2 * k + 1))
        }
    }

    private fun speedProfile(): DoubleArray {
        val v = DoubleArray(path.size) { i ->
            val corner = sqrt(2.2 / max(1e-4, kotlin.math.abs(curvature[i])))
            min(surface(i.toDouble()).speed, corner)
        }
        for (s in stopsM) v[s.toInt().coerceIn(0, v.size - 1)] = 0.0
        v[0] = 0.0; v[v.size - 1] = 0.0
        for (i in 1 until v.size) v[i] = min(v[i], sqrt(v[i - 1] * v[i - 1] + 2 * 1.3))
        for (i in v.size - 2 downTo 0) v[i] = min(v[i], sqrt(v[i + 1] * v[i + 1] + 2 * 1.7))
        return v
    }

    private fun roadProfile(): DoubleArray {
        val r = Random(roadSeed)
        val n = ((lengthM + 20) / DS).toInt()
        val z = DoubleArray(n)
        for (i in 1 until n) {
            val g = surface(i * DS).roughness * 1e-6
            z[i] = z[i - 1] * (1 - 2 * PI * 0.011 * DS) + 2 * PI * 0.1 * sqrt(g / 2 * DS) * r.nextGaussian()
        }
        for (f in features) {
            val from = (f.atM / DS).toInt(); val count = (f.length / DS).toInt()
            for (j in 0..count) if (from + j in z.indices) {
                val x = j.toDouble() / count
                // A hole has steep sides, a bump is round
                z[from + j] += if (f.kind == HitKind.POTHOLE) -f.height * min(1.0, min(x, 1 - x) * 6) else f.height * sin(PI * x)
            }
        }
        // A tyre does not follow anything shorter than its footprint
        val half = 2
        return DoubleArray(n) { i -> var s = 0.0; var c = 0; for (j in max(0, i - half)..min(n - 1, i + half)) { s += z[j]; c++ }; s / c }
    }

    private fun height(m: Double): Double {
        val x = (m / DS).coerceIn(0.0, road.size - 2.0); val i = x.toInt()
        return road[i] + (road[i + 1] - road[i]) * (x - i)
    }

    /** One corner of the car, the "golden car" of road measurement. */
    private inner class Corner {
        private var zs = 0.0; private var vs = 0.0; private var zu = 0.0; private var vu = 0.0
        fun step(road: Double, dt: Double): Double {
            val spring = 63.3 * hardness * (zu - zs) + 6.0 * hardness * (vu - vs)
            val tyre = 653.0 * (road - zu)
            vs += spring * dt; vu += (tyre - spring) / 0.15 * dt
            zs += vs * dt; zu += vu * dt
            return spring
        }
    }

    fun run(out: RideInput, onSecond: (Double) -> Unit = {}) {
        val front = Corner(); val rear = Corner()
        val rate = 1000; val dt = 1.0 / rate
        val phone = Rotation(phoneTilt.first, phoneTilt.second, phoneTilt.third)
        var m = 0.0; var v = 0.0; var waiting = 0.0
        var gpsE = 0.0; var gpsN = 0.0
        var lean = 0.0
        var step = 0L
        var vertical = 0.0
        val stops = ArrayDeque(stopsM.sorted())
        val f = Vec(); val r = Vec(); val inPhone = Vec()
        val standAtEnd = 4.0
        var ended = 0.0
        while (ended < standAtEnd) {
            val t = step * dt
            val i = m.toInt().coerceIn(0, path.size - 1)
            var accel = 0.0
            if (m >= lengthM - 1) { ended += dt; accel = 0.0; v = 0.0 }
            else if (stops.isNotEmpty() && m >= stops.first() - 0.5 && waiting < 5) { waiting += dt; v = 0.0 }
            else {
                if (stops.isNotEmpty() && waiting >= 5) { stops.removeFirst(); waiting = 0.0 }
                val target = max(0.8, speedLimit[min(path.size - 1, i + 1)])
                accel = ((target - v) / 0.3).coerceIn(-3.0, 1.6)
                v = max(0.0, v + accel * dt)
                m += v * dt
            }
            val zf = front.step(height(m + type.wheelbase), dt); val zr = rear.step(height(m), dt)
            // Averaged over 5 ms, as a sensor does
            vertical += (0.55 * zf + 0.45 * zr - vertical) * 0.2

            if (step % 10 == 0L) {
                val tNs = startNs + step * 1_000_000L + (random.nextDouble() * 1_500_000).toLong()
                val turn = v * curvature[i]
                val side = v * turn
                val engine = 0.12 * sin(2 * PI * (13 + v) * t) * if (type == VehicleType.MOTORCYCLE) 4.0 else 1.0
                val up = 9.81 + vertical + engine
                if (type.leans) {
                    val newLean = lean + (atan(side / 9.81) - lean) * 0.03
                    val roll = (newLean - lean) / 0.01; lean = newLean
                    f.set(0.0, accel, sqrt(9.81 * 9.81 + side * side) + vertical + engine)
                    r.set(turn * sin(lean), roll, -turn * cos(lean))
                } else {
                    f.set(side, accel, up)
                    r.set(0.02 * vertical * 0.1, 0.0, -turn)
                }
                val h = handling.firstOrNull { t >= it.fromS && t < it.fromS + it.lengthS }
                var rot = phone
                if (h != null) {
                    // Picked up, turned to the face, put back
                    val x = (t - h.fromS) / h.lengthS
                    val angle = 1.3 * min(1.0, min(x, 1 - x) * h.lengthS / 0.6)
                    val rate1 = if (x * h.lengthS < 0.6) 1.3 / 0.6 else if ((1 - x) * h.lengthS < 0.6) -1.3 / 0.6 else 0.0
                    rot = Rotation(phoneTilt.first + angle, phoneTilt.second, phoneTilt.third)
                    f.set(f.x + 2 * random.nextGaussian(), f.y + 2 * random.nextGaussian(), f.z + 3 * random.nextGaussian())
                    r.set(r.x + rate1 + 0.4 * random.nextGaussian(), r.y + 0.4 * random.nextGaussian(), r.z + 0.4 * random.nextGaussian())
                }
                rot.apply(r, inPhone)
                out.onGyro(tNs, inPhone.x + 0.003 * random.nextGaussian(), inPhone.y + 0.003 * random.nextGaussian(), inPhone.z + 0.003 * random.nextGaussian())
                rot.apply(f, inPhone)
                out.onAccel(tNs, inPhone.x + 0.03 * random.nextGaussian(), inPhone.y + 0.03 * random.nextGaussian(), inPhone.z + 0.03 * random.nextGaussian())
            }
            if (step % 1000 == 0L) {
                val keep = exp(-1.0 / 30)
                val kick = gpsNoiseM * sqrt(1 - keep * keep)
                gpsE = gpsE * keep + kick * random.nextGaussian(); gpsN = gpsN * keep + kick * random.nextGaussian()
                val p = Geo.offset(at(m), gpsE, gpsN)
                val altitude = 120 + 25 * sin(m / 900)
                out.onFix(Fix(startNs + step * 1_000_000L, p.lat, p.lon, max(0.0, v + 0.1 * random.nextGaussian()), 5.0, altitude + 4 * random.nextGaussian()))
                out.onPressure(startNs + step * 1_000_000L, 1013.25 * Math.pow(1 - altitude / 44330, 1 / 0.1903) + 0.02 * random.nextGaussian())
                onSecond(t)
            }
            step++
        }
    }

    /** From the axes of the vehicle (right, forward, up) to the axes of the phone. */
    private class Rotation(a: Double, b: Double, c: Double) {
        private val m = DoubleArray(9)
        init {
            val ca = cos(a); val sa = sin(a); val cb = cos(b); val sb = sin(b); val cc = cos(c); val sc = sin(c)
            m[0] = cb * cc; m[1] = sa * sb * cc - ca * sc; m[2] = ca * sb * cc + sa * sc
            m[3] = cb * sc; m[4] = sa * sb * sc + ca * cc; m[5] = ca * sb * sc - sa * cc
            m[6] = -sb; m[7] = sa * cb; m[8] = ca * cb
        }
        fun apply(v: Vec, out: Vec) = out.set(
            m[0] * v.x + m[1] * v.y + m[2] * v.z, m[3] * v.x + m[4] * v.y + m[5] * v.z, m[6] * v.x + m[7] * v.y + m[8] * v.z,
        )
    }

    private companion object { const val DS = 0.05 }
}
