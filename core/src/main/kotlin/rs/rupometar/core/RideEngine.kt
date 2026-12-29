package rs.rupometar.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Everything the phone measures. The engine, the raw recorder and the player all speak this. Times are nanoseconds since boot. */
interface RideInput {
    fun onAccel(tNs: Long, x: Double, y: Double, z: Double)
    fun onGyro(tNs: Long, x: Double, y: Double, z: Double)
    fun onFix(fix: Fix)
    fun onPressure(tNs: Long, hPa: Double)
    /** Somebody unlocked or used the phone. */
    fun onTouch(tNs: Long)
}

interface RideSink {
    fun onSegment(s: Segment) {}
    fun onHit(h: Hit) {}
    fun onTrackPoint(p: TrackPoint) {}
}

/**
 * Turns raw measurements into graded road, holes and statistics. No Android in here: a recorded ride gives the same result on a computer.
 *
 * Vibration is collected in half-second bins that wait three seconds before they count. By then it is known where they were
 * (the next GPS fix has come) and whether somebody was just about to pick up the phone.
 * Not thread-safe: call it from one thread.
 */
class RideEngine(private val type: VehicleType, private val sink: RideSink = object : RideSink {}) : RideInput {

    private class Bin(val index: Long) {
        var n = 0
        var sumSq = 0.0
        var spill = 0.0
        var maxHorizontal = 0.0
        val startNs get() = index * BIN_NS
        val endNs get() = startNs + BIN_NS
    }

    private class Maneuvering(val startNs: Long, val endNs: Long)
    private class Place(val pos: LatLon, val speed: Double, val bearing: Double)

    private val gravity = GravityTracker()
    private val a = Vec()
    private val w = Vec()
    private var gyroNs = Long.MIN_VALUE
    private val slowTurn = Vec()
    private val fastTurn = Vec()
    private val horizontal = Vec()
    private val high = Biquad.highPass(0.7, RATE)
    private val low = Biquad.lowPass(25.0, RATE)
    private val hits = HitDetector(type)
    private val cup = CoffeeCup()

    private var lastNs = 0L
    private var lastX = 0.0
    private var lastY = 0.0
    private var lastZ = 0.0
    private var gridNs = 0L
    private var settledNs = 0L
    private var weightless = 0.0
    private val rest = Vec()
    private val jitter = Smooth(0.6)
    private val usualJitter = Smooth(20.0)
    private var inHandUntil = 0L
    private var grabbedNs = 0L
    private var nowNs = 0L

    private var bin: Bin? = null
    private val bins = ArrayDeque<Bin>()
    private val candidates = ArrayDeque<HitDetector.Candidate>()
    private val maneuvers = ArrayDeque<Maneuvering>()
    private val handled = ArrayDeque<Long>()
    private val fixes = ArrayDeque<Fix>()
    private var maneuverStart = 0L

    private var firstNs = 0L
    private var lastPoint: LatLon? = null
    private var shake = Smooth(0.5)
    private var pressureNs = Long.MIN_VALUE / 2
    private val height = Smooth(4.0)
    private val gpsHeight = Smooth(15.0)
    private var climbFrom = Double.NaN

    private val path = ArrayList<LatLon>()
    private var segStart = 0L
    private var segM = 0.0
    private var segSum = 0.0
    private var segTime = 0.0
    private var allSum = 0.0

    var stats = RideStats()
        private set

    val live: LiveState
        get() {
            val fix = fixes.lastOrNull()
            val fresh = fix != null && nowNs - fix.tNs < 5_000_000_000L
            return LiveState(
                stats, if (fresh) fix!!.speed else 0.0, shake.value.takeIf { !it.isNaN() } ?: 0.0, if (fresh) lean(fix!!.speed) else 0.0,
                fresh, isHandled(nowNs / BIN_NS), cup.slosh,
            )
        }

    override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) { w.set(x, y, z); gyroNs = tNs }

    override fun onTouch(tNs: Long) { markHandled(tNs) }

    override fun onPressure(tNs: Long, hPa: Double) {
        if (hPa !in 300.0..1100.0) return
        val dt = if (pressureNs > 0) (tNs - pressureNs) / 1e9 else 1.0
        pressureNs = tNs
        climb(height.step(44330 * (1 - (hPa / 1013.25).pow(0.1903)), dt.coerceIn(0.0, 10.0)), 3.0)
    }

    override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) {
        begin(tNs)
        val gap = tNs - lastNs
        if (lastNs == 0L || gap > 150_000_000L) {
            // First sample, or the phone slept: nothing before this can be joined with what follows
            resetFilters(tNs)
        } else {
            if (gap <= 0) return
            while (gridNs <= tNs) {
                val k = (gridNs - lastNs).toDouble() / gap
                a.set(lastX + (x - lastX) * k, lastY + (y - lastY) * k, lastZ + (z - lastZ) * k)
                step(gridNs)
                gridNs += STEP_NS
            }
        }
        lastNs = tNs; lastX = x; lastY = y; lastZ = z
    }

    private fun begin(tNs: Long) {
        if (firstNs == 0L) firstNs = tNs
        nowNs = max(nowNs, tNs)
        stats = stats.copy(durationS = (nowNs - firstNs) / 1e9)
    }

    private fun resetFilters(tNs: Long) {
        gridNs = tNs; settledNs = tNs + 2_000_000_000L
        gravity.reset(); high.reset(); low.reset(); hits.reset(); cup.still(); shake.reset()
        horizontal.set(0.0, 0.0, 0.0); slowTurn.set(0.0, 0.0, 0.0); fastTurn.set(0.0, 0.0, 0.0)
        rest.set(0.0, 0.0, 0.0); jitter.reset(); weightless = 0.0
        maneuverStart = 0L
        bin?.let { bins += it }; bin = null
    }

    private fun step(t: Long) {
        // An old gyroscope value is worse than none
        if (t - gyroNs > 200_000_000L) w.set(0.0, 0.0, 0.0)
        gravity.step(a, w, DT)
        val up = gravity.up
        val along = a.dot(up)
        val v = low.step(high.step(along - G))
        fastTurn.approach(w.x, w.y, w.z, DT / 0.25)
        slowTurn.approach(w.x, w.y, w.z, DT / 0.5)
        val hx = a.x - along * up.x; val hy = a.y - along * up.y; val hz = a.z - along * up.z
        horizontal.approach(hx, hy, hz, DT / 0.4)
        if (t < settledNs) return

        val index = t / BIN_NS
        val b = bin?.takeIf { it.index == index } ?: Bin(index).also { next -> bin?.let { bins += it }; bin = next; settle(false) }
        b.n++
        b.sumSq += v * v
        shake.step(v * v, DT)
        b.spill += cup.step(hx, hy, hz, v, DT)
        val push = horizontal.norm() / G
        b.maxHorizontal = max(b.maxHorizontal, push)

        watchHands(t, hx, hy, hz)

        val speed = fixes.lastOrNull()?.speed ?: 0.0
        hits.step(t, v, speed, speed > type.minSpeed * 0.6 && t >= inHandUntil)?.let { candidates += it }

        if (push > 0.35) { if (maneuverStart == 0L) maneuverStart = t }
        else if (push < 0.22 && maneuverStart != 0L) {
            if (t - maneuverStart > 500_000_000L) maneuvers += Maneuvering(maneuverStart, t)
            maneuverStart = 0L
        }
    }

    /**
     * A hand turns the phone against gravity faster than any car leans, and a hand trembles. So a fast tilt starts it,
     * and it lasts until the phone has been as quiet as before for two seconds.
     */
    private fun watchHands(t: Long, hx: Double, hy: Double, hz: Double) {
        val up = gravity.up
        val turnUp = fastTurn.dot(up)
        val tilt = sqrt(max(0.0, fastTurn.dot(fastTurn) - turnUp * turnUp))
        weightless = if (a.norm() < 2.5) weightless + DT else 0.0
        // For phones without a gyroscope: nothing on wheels pushes sideways with 0.8 g for this long
        rest.approach(hx, hy, hz, DT / 0.3)
        val grabbed = tilt > type.handTilt || abs(turnUp) > type.handTilt * 1.6 || weightless > 0.12 || rest.norm() > 0.8 * G

        val wUp = w.dot(up)
        val tremble = jitter.step(max(0.0, w.dot(w) - wUp * wUp), DT)
        if (grabbed) { grabbedNs = t; inHandUntil = t + CALM_NS }
        else if (t < inHandUntil && t - grabbedNs < 60_000_000_000L && tremble > max(0.06, 4 * (usualJitter.value.takeIf { !it.isNaN() } ?: 0.0))) inHandUntil = t + CALM_NS
        if (t < inHandUntil) markHandled(t) else usualJitter.step(tremble, DT)
    }

    private fun markHandled(tNs: Long) {
        val i = tNs / BIN_NS
        if (handled.lastOrNull() != i) handled += i
        while (handled.size > 400) handled.removeFirst()
    }

    private fun isHandled(index: Long) = handled.any { abs(it - index) <= GUARD_BINS }

    override fun onFix(fix: Fix) {
        if (fix.accuracy > 35 || fix.lat !in -90.0..90.0 || fix.lon !in -180.0..180.0) return
        val prev = fixes.lastOrNull()
        if (prev != null && fix.tNs <= prev.tNs) return
        begin(fix.tNs)
        val dt = if (prev == null) 0.0 else (fix.tNs - prev.tNs) / 1e9
        val moved = if (prev == null) 0.0 else Geo.distance(prev.pos, fix.pos)
        // Nothing on the road does 100 m/s: a jump is a wrong fix
        if (prev != null && moved > 60 + 100 * dt) return
        val speed = if (!fix.speed.isNaN()) fix.speed else if (dt in 0.1..5.0) moved / dt else 0.0
        val f = Fix(fix.tNs, fix.lat, fix.lon, speed, fix.accuracy, fix.altitude)
        fixes += f
        while (fixes.size > 60) fixes.removeFirst()

        var s = stats
        if (prev != null) {
            val mean = (prev.speed + speed) / 2
            // After a gap (a tunnel) the straight line is the best guess, unless it was a jump from an old position
            if (dt > 5) { if (moved / dt > MOVING && moved / dt < max(prev.speed, speed) * 1.5 + 5) s = s.copy(distanceM = s.distanceM + moved, movingS = s.movingS + dt) }
            else if (mean > MOVING) s = s.copy(distanceM = s.distanceM + mean * dt, movingS = s.movingS + dt)
        }
        s = s.copy(maxSpeed = max(s.maxSpeed, speed))
        val lean = lean(speed)
        if (!isHandled(fix.tNs / BIN_NS)) s = s.copy(maxLeanLeft = max(s.maxLeanLeft, -lean), maxLeanRight = max(s.maxLeanRight, lean))
        stats = s
        if (fix.tNs - pressureNs > 10_000_000_000L && !fix.altitude.isNaN()) climb(gpsHeight.step(fix.altitude, dt.coerceIn(0.0, 10.0)), 8.0)

        val last = lastPoint
        if (last == null || speed > MOVING || Geo.distance(last, f.pos) > 15) {
            lastPoint = f.pos
            val altitude = if (fix.tNs - pressureNs <= 10_000_000_000L) height.value else fix.altitude
            sink.onTrackPoint(TrackPoint(fix.tNs, fix.lat, fix.lon, altitude, speed, lean))
        }
        settle(false)
    }

    /**
     * In a steady turn everything on the vehicle turns around the vertical of the world at the same rate, however the phone lies,
     * so the size of the rotation and the speed give the lean. Bumps average out.
     */
    private fun lean(speed: Double): Double {
        if (!type.leans || speed < 4) return 0.0
        val angle = atan(speed * slowTurn.norm() / G) * 180 / PI
        return if (slowTurn.dot(gravity.up) > 0) -min(angle, 65.0) else min(angle, 65.0)
    }

    private fun climb(h: Double, step: Double) {
        if (climbFrom.isNaN()) climbFrom = h
        if (h > climbFrom + step) { stats = stats.copy(ascentM = stats.ascentM + h - climbFrom); climbFrom = h }
        else if (h < climbFrom - step) climbFrom = h
    }

    private fun placeAt(t: Long): Place? {
        for (i in fixes.size - 1 downTo 1) {
            val a = fixes[i - 1]; val b = fixes[i]
            if (t < a.tNs) continue
            if (t > b.tNs || b.tNs - a.tNs > 4_000_000_000L) return null
            val k = (t - a.tNs).toDouble() / (b.tNs - a.tNs)
            return Place(Geo.lerp(a.pos, b.pos, k), a.speed + (b.speed - a.speed) * k, Geo.bearing(a.pos, b.pos))
        }
        return null
    }

    /** Can something that happened at [t] be decided now? */
    private fun ripe(t: Long, all: Boolean): Boolean {
        if (all) return true
        val age = nowNs - t
        return age > WAIT_NS && ((fixes.lastOrNull()?.tNs ?: 0) >= t || age > 8_000_000_000L)
    }

    private fun settle(all: Boolean) {
        while (bins.isNotEmpty() && ripe(bins.first().endNs, all)) settleBin(bins.removeFirst())
        while (candidates.isNotEmpty() && ripe(candidates.first().peakNs, all)) settleHit(candidates.removeFirst())
        while (maneuvers.isNotEmpty() && ripe(maneuvers.first().endNs + 1_000_000_000L, all)) settleManeuver(maneuvers.removeFirst())
    }

    private fun settleBin(b: Bin) {
        val from = placeAt(b.startNs); val to = placeAt(b.endNs)
        if (from == null || to == null || b.n < BIN_SAMPLES * 0.8) { closeSegment(); return }
        val speed = (from.speed + to.speed) / 2
        if (isHandled(b.index)) {
            if (speed > MOVING) stats = stats.copy(handledS = stats.handledS + BIN_S)
            closeSegment(); return
        }
        if (speed > 1.5) {
            cup.spill(b.spill)
            stats = stats.copy(coffee = cup.level, maxHorizontalG = max(stats.maxHorizontalG, b.maxHorizontal))
        }
        if (speed < type.minSpeed) { closeSegment(); return }

        val length = speed * BIN_S
        val k = Roughness.speedFactor(speed)
        val square = b.sumSq / b.n * k * k
        if (path.isEmpty()) { path += from.pos; segStart = b.startNs }
        path += to.pos
        segM += length; segSum += square * length; segTime += BIN_S
        if (segM >= SEGMENT_M) closeSegment()
    }

    private fun closeSegment() {
        if (segM >= SEGMENT_M * 0.6) {
            sink.onSegment(Segment(segStart, path.toList(), segM, segM / segTime, sqrt(segSum / segM)))
            allSum += segSum
            val graded = stats.gradedM + segM
            stats = stats.copy(gradedM = graded, roughness = sqrt(allSum / graded))
        }
        path.clear(); segM = 0.0; segSum = 0.0; segTime = 0.0
    }

    private fun settleHit(c: HitDetector.Candidate) {
        if (isHandled(c.peakNs / BIN_NS)) return
        val p = placeAt(c.peakNs) ?: return
        if (p.speed < type.minSpeed * 0.6) return
        val g = c.peak / G
        val hit = Hit(c.peakNs, p.pos, p.bearing, c.kind, g, g * Roughness.speedFactor(max(p.speed, 20 / 3.6)), p.speed)
        stats = stats.copy(potholes = stats.potholes + 1, speedBumps = stats.speedBumps + if (c.kind == HitKind.BUMP) 1 else 0, maxHitG = max(stats.maxHitG, g))
        sink.onHit(hit)
    }

    private fun settleManeuver(m: Maneuvering) {
        if (isHandled(m.startNs / BIN_NS) || isHandled(m.endNs / BIN_NS)) return
        val from = placeAt(m.startNs) ?: return
        val to = placeAt(m.endNs) ?: return
        if (max(from.speed, to.speed) < 3) return
        val change = (to.speed - from.speed) / ((m.endNs - m.startNs) / 1e9)
        stats = when {
            change < -1.5 -> stats.copy(brakes = stats.brakes + 1)
            change > 1.5 -> stats.copy(accelerations = stats.accelerations + 1)
            else -> stats.copy(corners = stats.corners + 1)
        }
    }

    /** The ride is over: decide everything that was waiting. */
    fun finish(): RideStats {
        bin?.let { bins += it }; bin = null
        settle(true)
        closeSegment()
        return stats
    }

    companion object {
        /** Goes up when the same recording would give another result. Then the app measures the rides it has recordings of again. */
        const val VERSION = 2
        const val RATE = 100.0
        const val G = 9.81
        const val SEGMENT_M = 50.0
        private const val DT = 1 / RATE
        private const val STEP_NS = 10_000_000L
        private const val BIN_NS = 500_000_000L
        private const val BIN_S = 0.5
        private const val BIN_SAMPLES = 50
        /** Two seconds before and after a hand count as the hand's too. */
        private const val GUARD_BINS = 4
        private const val CALM_NS = 500_000_000L
        private const val WAIT_NS = 3_000_000_000L
        private const val MOVING = 0.7
    }
}
