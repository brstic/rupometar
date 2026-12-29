package rs.rupometar.core

import java.time.Instant
import java.util.Locale

/** One row of the log, with wall-clock time. */
class LogPoint(val timeMs: Long, val lat: Double, val lon: Double, val altitude: Double, val speed: Double, val lean: Double)

object Export {
    fun gpx(name: String, points: List<LogPoint>, holes: List<Pair<LatLon, String>>, out: Appendable) {
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Rupometar\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        for ((p, label) in holes) out.append("<wpt lat=\"${num(p.lat, 6)}\" lon=\"${num(p.lon, 6)}\"><name>${xml(label)}</name></wpt>\n")
        out.append("<trk><name>${xml(name)}</name><trkseg>\n")
        for (p in points) {
            out.append("<trkpt lat=\"${num(p.lat, 6)}\" lon=\"${num(p.lon, 6)}\">")
            if (!p.altitude.isNaN()) out.append("<ele>${num(p.altitude, 1)}</ele>")
            out.append("<time>${Instant.ofEpochMilli(p.timeMs)}</time></trkpt>\n")
        }
        out.append("</trkseg></trk>\n</gpx>\n")
    }

    fun csv(points: List<LogPoint>, out: Appendable) {
        out.append("time,lat,lon,altitude_m,speed_kmh,lean_deg\n")
        for (p in points) {
            val altitude = if (p.altitude.isNaN()) "" else num(p.altitude, 1)
            out.append("${Instant.ofEpochMilli(p.timeMs)},${num(p.lat, 6)},${num(p.lon, 6)},$altitude,${num(p.speed * 3.6, 1)},${num(p.lean, 1)}\n")
        }
    }

    private fun num(v: Double, digits: Int) = String.format(Locale.ROOT, "%.${digits}f", v)

    private fun xml(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c < ' ' -> append(' ')
            else -> append(c)
        }
    }
}
