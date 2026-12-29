package rs.rupometar.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

data class LatLon(val lat: Double, val lon: Double)

/** Flat-earth geometry: every distance in this app is a few metres to a few kilometres. */
object Geo {
    private const val M_PER_DEG = 111_320.0

    fun mPerDegLon(lat: Double) = M_PER_DEG * cos(lat * PI / 180)

    /** Vector from [a] to [b] in metres: east, north. */
    fun east(a: LatLon, b: LatLon) = (b.lon - a.lon) * mPerDegLon((a.lat + b.lat) / 2)
    fun north(a: LatLon, b: LatLon) = (b.lat - a.lat) * M_PER_DEG

    fun distance(a: LatLon, b: LatLon) = hypot(east(a, b), north(a, b))

    /** Degrees clockwise from north, 0..360. */
    fun bearing(a: LatLon, b: LatLon): Double = (atan2(east(a, b), north(a, b)) * 180 / PI + 360) % 360

    fun offset(p: LatLon, eastM: Double, northM: Double) =
        LatLon(p.lat + northM / M_PER_DEG, p.lon + eastM / mPerDegLon(p.lat))

    fun move(p: LatLon, bearingDeg: Double, m: Double) =
        offset(p, m * sin(bearingDeg * PI / 180), m * cos(bearingDeg * PI / 180))

    fun lerp(a: LatLon, b: LatLon, t: Double) = LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)

    /** Smallest angle between two bearings, 0..180. */
    fun angle(a: Double, b: Double): Double = abs(((a - b) % 360 + 540) % 360 - 180)

    /** The same for lines without a direction, 0..90. */
    fun lineAngle(a: Double, b: Double): Double = angle(a, b).let { min(it, 180 - it) }

    /** Distance of [p] from the line a-b in metres. */
    fun distanceToLine(p: LatLon, a: LatLon, b: LatLon): Double {
        val dx = east(a, b); val dy = north(a, b)
        val px = east(a, p); val py = north(a, p)
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else max(0.0, min(1.0, (px * dx + py * dy) / len2))
        return hypot(px - t * dx, py - t * dy)
    }
}

/** The world cut into squares of about 50 m. A square's id never changes, so the same place can be compared between rides. */
object Cells {
    private const val LAT_STEP = 0.00045
    private const val OFFSET = 1L shl 24

    private fun lonStep(row: Long) = LAT_STEP / max(0.05, cos((row + 0.5) * LAT_STEP * PI / 180))

    fun of(p: LatLon): Long {
        val row = floor(p.lat / LAT_STEP).toLong()
        val col = floor(p.lon / lonStep(row)).toLong()
        return ((row + OFFSET) shl 32) or (col + OFFSET)
    }

    fun center(cell: Long): LatLon {
        val row = (cell shr 32) - OFFSET
        val col = (cell and 0xffffffffL) - OFFSET
        return LatLon((row + 0.5) * LAT_STEP, (col + 0.5) * lonStep(row))
    }

    /** The square of [p] and its eight neighbours. */
    fun around(p: LatLon): Set<Long> = buildSet { for (e in -1..1) for (n in -1..1) add(of(Geo.offset(p, e * 50.0, n * 50.0))) }

    fun isValid(cell: Long): Boolean = cell > 0 && center(cell).let { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }
}

/** Google's encoded polyline format, 5 decimals. */
object Polyline {
    fun encode(points: List<LatLon>): String = buildString {
        var lat = 0L; var lon = 0L
        for (p in points) {
            val la = (p.lat * 1e5).roundToLong(); val lo = (p.lon * 1e5).roundToLong()
            put(la - lat); put(lo - lon)
            lat = la; lon = lo
        }
    }

    private fun StringBuilder.put(value: Long) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) { append(((0x20L or (v and 0x1f)) + 63).toInt().toChar()); v = v shr 5 }
        append((v + 63).toInt().toChar())
    }

    fun decode(text: String): List<LatLon> {
        val out = ArrayList<LatLon>()
        var i = 0; var lat = 0L; var lon = 0L
        fun next(): Long {
            var shift = 0; var result = 0L
            while (i < text.length) {
                val b = text[i++].code - 63
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        }
        while (i < text.length) { lat += next(); lon += next(); out += LatLon(lat / 1e5, lon / 1e5) }
        return out
    }
}
