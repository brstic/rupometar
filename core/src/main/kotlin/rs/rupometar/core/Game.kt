package rs.rupometar.core

import java.util.Random
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** How big a hole is, for the Rupodex. The limits are on the severity in g. */
enum class Rarity(val from: Double) { LITTLE(0.0), HOLE(0.42), BIG(0.65), ABYSS(1.0), CRATER(1.6);
    companion object { fun of(severity: Double): Rarity = entries.last { severity >= it.from } }
}

/** A hole we know. Everything the Rupodex needs to decide whether a new hit is the same one. */
data class KnownHole(val id: Long, val pos: LatLon, val bearing: Double, val kind: HitKind)

object Rupodex {
    /** GPS is off by a few metres each time, and holes come in groups: closer than this is one hole. */
    const val SAME_HOLE_M = 14.0

    /**
     * The known hole that was hit again, or null for a new one. The other direction of the road is another hole.
     * The kind does not matter: the same edge can look like a climb one day and like a fall the next.
     */
    fun match(hit: Hit, known: Iterable<KnownHole>): KnownHole? = known
        .filter { Geo.angle(it.bearing, hit.bearing) < 60 }
        .map { it to Geo.distance(it.pos, hit.pos) }
        .filter { it.second < SAME_HOLE_M }
        .minByOrNull { it.second }?.first

    /** Was [hole] driven past on this path without being hit? [path] is the track of the ride in order. */
    fun passed(hole: KnownHole, path: List<LatLon>): Boolean {
        for (i in 1 until path.size) {
            val a = path[i - 1]; val b = path[i]
            if (Geo.distance(a, b) > 80) continue
            if (Geo.distanceToLine(hole.pos, a, b) < 8 && Geo.angle(Geo.bearing(a, b), hole.bearing) < 45) return true
        }
        return false
    }

    /** The same hole always gets the same name. */
    fun name(seed: Long, first: List<String>, second: List<String>): String {
        val r = Random(seed * 7919 + 17)
        return "${first[r.nextInt(first.size)]} ${second[r.nextInt(second.size)]}"
    }

    fun seed(p: LatLon): Long = Cells.of(p) xor (p.lat * 1e5).toLong() * 31 xor (p.lon * 1e5).toLong()
}

/** Points come only from new road, calm driving and leaving the phone alone. Never from speed and never from hitting holes. */
data class Points(val newRoad: Int, val distance: Int, val coffee: Int, val handsOff: Int, val missions: Int = 0) {
    val total get() = newRoad + distance + coffee + handsOff + missions

    companion object {
        fun of(stats: RideStats, newCells: Int): Points {
            val km = stats.gradedM / 1000
            return Points(
                newRoad = newCells * 2,
                distance = (km * 3).roundToInt(),
                coffee = (km * 5 * stats.coffee).roundToInt(),
                handsOff = if (km >= 2 && stats.handledS < 3) 10 else 0,
            )
        }
    }
}

/** Stars for a ride are for the coffee that arrived, so calm driving wins and speed never does. */
object Stars { fun of(coffee: Double): Int = when { coffee >= 0.8 -> 3; coffee >= 0.5 -> 2; else -> 1 } }

object Levels {
    const val COUNT = 12
    /** Points needed for level n (1..): 0, 100, 459, 1121, 2111 ... 19533. The first comes with the first ride, the last after about half a year of driving to work. */
    fun need(level: Int): Int = (100 * (level - 1.0).pow(2.2)).roundToInt()
    fun of(points: Int): Int = (1..COUNT).last { points >= need(it) }
    /** How far to the next level, 0..1. */
    fun progress(points: Int): Float {
        val l = of(points)
        if (l == COUNT) return 1f
        return (points - need(l)).toFloat() / max(1, need(l + 1) - need(l))
    }
}

/** What the missions can count over a week. */
data class WeekStats(
    val rides: Int = 0, val km: Double = 0.0, val newCells: Int = 0, val newStreets: Int = 0, val oldCells: Int = 0,
    val fullCupRides: Int = 0, val handsOffRides: Int = 0, val calmRides: Int = 0,
)

enum class Mission(val target: Int, val reward: Int, val value: (WeekStats) -> Double) {
    NEW_ROAD(100, 80, { it.newCells.toDouble() }),
    KILOMETRES(40, 60, { it.km }),
    FULL_CUP(3, 80, { it.fullCupRides.toDouble() }),
    HANDS_OFF(5, 80, { it.handsOffRides.toDouble() }),
    CALM(4, 70, { it.calmRides.toDouble() }),
    NEW_STREETS(8, 70, { it.newStreets.toDouble() }),
    REMEASURE(40, 60, { it.oldCells.toDouble() });

    fun progress(w: WeekStats): Double = (value(w) / target).coerceIn(0.0, 1.0)
    fun done(w: WeekStats) = value(w) >= target

    companion object {
        /** Three missions for a week, the same for everybody. Re-measuring makes sense only when there is old road to measure. */
        fun ofWeek(week: Long, hasOldRoad: Boolean = false): List<Mission> =
            entries.shuffled(Random(week * 1009 + 5)).filter { hasOldRoad || it != REMEASURE }.take(3).sortedBy { it.ordinal }
    }
}

/** A ride as far as routes are concerned. */
class RouteRide(val id: Long, val from: LatLon, val to: LatLon, val cells: Set<Long>)

object Routes {
    /** Rides between the same two places, whichever way they went. Only pairs driven at least twice. */
    fun group(rides: List<RouteRide>, within: Double = 350.0): List<List<RouteRide>> {
        val groups = ArrayList<ArrayList<RouteRide>>()
        for (r in rides) {
            if (Geo.distance(r.from, r.to) < within) continue
            val g = groups.firstOrNull { Geo.distance(it[0].from, r.from) < within && Geo.distance(it[0].to, r.to) < within }
            if (g != null) g += r else groups += arrayListOf(r)
        }
        return groups.filter { it.size > 1 }
    }

    /** Splits the rides of one group by the road they took: at least 60% of the cells in common. */
    fun variants(group: List<RouteRide>): List<List<RouteRide>> {
        val out = ArrayList<ArrayList<RouteRide>>()
        for (r in group) {
            val v = out.firstOrNull { val a = it[0].cells; a.intersect(r.cells).size >= 0.6 * a.union(r.cells).size.coerceAtLeast(1) }
            if (v != null) v += r else out += arrayListOf(r)
        }
        return out
    }
}

/** Which road was driven already. The 50 m pieces of two rides never start at the same place, so it looks around and compares directions. */
class RoadMemory {
    private class Piece(val mid: LatLon, val bearing: Double)
    private val pieces = HashMap<Long, ArrayList<Piece>>()

    fun add(mid: LatLon, bearing: Double) { pieces.getOrPut(Cells.of(mid)) { ArrayList(2) } += Piece(mid, bearing) }

    fun knows(mid: LatLon, bearing: Double): Boolean = Cells.around(mid).any { c ->
        pieces[c].orEmpty().any { Geo.distance(it.mid, mid) < 45 && Geo.lineAngle(it.bearing, bearing) < 35 }
    }
}
