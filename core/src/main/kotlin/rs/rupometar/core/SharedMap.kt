package rs.rupometar.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A square of road with its index 0..100 and in how many rides it was measured. */
@Serializable
data class SharedCell(@SerialName("c") val cell: Long, @SerialName("i") val index: Int, @SerialName("n") val rides: Int, @SerialName("s") val street: String? = null, @SerialName("p") val place: String? = null)

@Serializable
data class SharedHole(@SerialName("lat") val lat: Double, @SerialName("lon") val lon: Double, @SerialName("b") val bearing: Int, @SerialName("k") val kind: HitKind, @SerialName("g") val severity: Double, @SerialName("n") val hits: Int)

/** The map that friends give each other as a file. No times, no rides, no speeds, nothing about who and when. */
@Serializable
data class SharedMap(val format: Int = FORMAT, val id: String, val name: String, val cells: List<SharedCell>, val holes: List<SharedHole>) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val FORMAT = 1
        const val MAX_BYTES = 30_000_000
        private const val HIDE_M = 300.0
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Leaves out everything within 300 m of any place where a ride started or ended: that is where people live and work.
         * [ends] must hold the ends of all rides, not only the last one.
         */
        fun build(id: String, name: String, cells: List<SharedCell>, holes: List<SharedHole>, ends: List<LatLon>): SharedMap {
            fun hidden(p: LatLon) = ends.any { Geo.distance(it, p) < HIDE_M }
            return SharedMap(
                id = id, name = name.trim().take(30),
                cells = cells.filter { !hidden(Cells.center(it.cell)) },
                holes = holes.filter { !hidden(LatLon(it.lat, it.lon)) }.map { it.copy(lat = round5(it.lat), lon = round5(it.lon), severity = Math.round(it.severity * 100) / 100.0) },
            )
        }

        private fun round5(v: Double) = Math.round(v * 1e5) / 1e5

        /** Reads somebody else's file. It comes from outside, so anything impossible is dropped. Null if it is not a map. */
        fun parse(text: String): SharedMap? {
            val m = try { json.decodeFromString(serializer(), text) } catch (_: IllegalArgumentException) { return null }
            if (m.format != FORMAT || m.id.isBlank() || m.id.length > 64) return null
            return m.copy(
                name = m.name.filter { !it.isISOControl() }.trim().take(30).ifBlank { "?" },
                cells = m.cells.asSequence().filter { Cells.isValid(it.cell) && it.index in 0..100 && it.rides > 0 }.distinctBy { it.cell }.take(500_000)
                    .map { it.copy(rides = it.rides.coerceAtMost(1000), street = it.street?.take(80), place = it.place?.take(60)) }.toList(),
                holes = m.holes.asSequence().filter { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 && it.severity in 0.0..20.0 && it.hits > 0 }.take(100_000)
                    .map { it.copy(hits = it.hits.coerceAtMost(1000), bearing = ((it.bearing % 360) + 360) % 360) }.toList(),
            )
        }
    }
}

/** Several people's measurements of the same places put together. */
object Community {
    class Hole(val pos: LatLon, val kind: HitKind, val severity: Double, val hits: Int, val people: Int)

    /** Index per cell, everybody weighted by the number of rides but nobody by more than ten. */
    fun cells(maps: List<List<SharedCell>>): Map<Long, Int> {
        val sum = HashMap<Long, DoubleArray>()
        for (m in maps) for (c in m) {
            val w = minOf(c.rides, 10).toDouble()
            val s = sum.getOrPut(c.cell) { DoubleArray(2) }
            s[0] += c.index * w; s[1] += w
        }
        return sum.mapValues { (it.value[0] / it.value[1]).roundToInt() }
    }

    /** A hole counts when it was hit at least twice, by one person or by two. One hit may be a slammed door. */
    fun holes(maps: List<List<SharedHole>>): List<Hole> {
        class Group(val first: SharedHole) { val all = ArrayList<Pair<Int, SharedHole>>() }
        val groups = ArrayList<Group>()
        val grid = HashMap<Long, ArrayList<Group>>()
        maps.forEachIndexed { who, holes ->
            for (h in holes) {
                val p = LatLon(h.lat, h.lon)
                val g = Cells.around(p).flatMap { grid[it].orEmpty() }.firstOrNull {
                    it.first.kind == h.kind && Geo.distance(LatLon(it.first.lat, it.first.lon), p) < Rupodex.SAME_HOLE_M && Geo.angle(it.first.bearing.toDouble(), h.bearing.toDouble()) < 60
                } ?: Group(h).also { groups += it; grid.getOrPut(Cells.of(p)) { ArrayList() } += it }
                g.all += who to h
            }
        }
        return groups.map { g ->
            val hits = g.all.sumOf { it.second.hits }
            Hole(LatLon(g.all.sumOf { it.second.lat } / g.all.size, g.all.sumOf { it.second.lon } / g.all.size), g.first.kind, g.all.maxOf { it.second.severity }, hits, g.all.distinctBy { it.first }.size)
        }.filter { it.hits >= 2 }
    }

    private fun Double.roundToInt() = Math.round(this).toInt()
}
