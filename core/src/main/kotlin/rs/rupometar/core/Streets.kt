package rs.rupometar.core

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.sinh
import kotlin.math.tan

/** One line or point of a vector tile with the attributes we asked for. */
class TileFeature(val attributes: Map<String, Any>, val lines: List<List<LatLon>>) {
    fun text(key: String): String? = (attributes[key] as? String)?.takeIf(String::isNotBlank)
}

data class TileId(val z: Int, val x: Int, val y: Int) {
    companion object {
        fun of(p: LatLon, z: Int): TileId {
            val n = (1 shl z).toDouble()
            val x = (p.lon + 180) / 360 * n
            val y = (1 - asinh(tan(p.lat * PI / 180)) / PI) / 2 * n
            val max = (1 shl z) - 1
            return TileId(z, floor(x).toInt().coerceIn(0, max), floor(y).toInt().coerceIn(0, max))
        }
    }
}

/** Reads one layer out of a Mapbox Vector Tile. Only what street names need: points and lines. */
object VectorTile {
    private class Reader(val b: ByteArray, var at: Int, val end: Int) {
        val more get() = at < end
        fun varint(): Long {
            var shift = 0; var r = 0L
            while (shift < 64) {
                if (at >= end) throw IllegalArgumentException("Tile is cut off")
                val x = b[at++].toInt()
                r = r or ((x and 0x7f).toLong() shl shift)
                if (x and 0x80 == 0) return r
                shift += 7
            }
            throw IllegalArgumentException("Bad number in tile")
        }
        fun part(): Reader {
            val n = varint()
            if (n < 0 || n > end - at) throw IllegalArgumentException("Tile is cut off")
            return Reader(b, at, at + n.toInt()).also { at += n.toInt() }
        }
        fun text() = part().let { String(b, it.at, it.end - it.at, Charsets.UTF_8) }
        fun fixed(n: Int): Long {
            if (n > end - at) throw IllegalArgumentException("Tile is cut off")
            var r = 0L; for (i in 0 until n) r = r or ((b[at + i].toLong() and 0xff) shl (8 * i)); at += n; return r
        }
        fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> fixed(8); 2 -> part(); 5 -> fixed(4); else -> throw IllegalArgumentException("Bad tile") } }
        fun numbers(): LongArray { val out = ArrayList<Long>(); while (more) out += varint(); return out.toLongArray() }
    }

    fun read(bytes: ByteArray, layer: String, id: TileId): List<TileFeature> {
        val plain = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) GZIPInputStream(ByteArrayInputStream(bytes)).readBytes() else bytes
        val r = Reader(plain, 0, plain.size)
        val out = ArrayList<TileFeature>()
        while (r.more) {
            val tag = r.varint().toInt()
            if (tag == (3 shl 3 or 2)) out += layer(r.part(), layer, id) else r.skip(tag and 7)
        }
        return out
    }

    private fun layer(r: Reader, wanted: String, id: TileId): List<TileFeature> {
        var name = ""; var extent = 4096L
        val features = ArrayList<Reader>(); val keys = ArrayList<String>(); val values = ArrayList<Any>()
        while (r.more) {
            val tag = r.varint().toInt()
            when (tag shr 3) {
                1 -> name = r.text()
                2 -> features += r.part()
                3 -> keys += r.text()
                4 -> values += value(r.part())
                5 -> extent = r.varint()
                else -> r.skip(tag and 7)
            }
        }
        if (name != wanted || extent <= 0) return emptyList()
        return features.mapNotNull { feature(it, keys, values, extent.toDouble(), id) }
    }

    private fun value(r: Reader): Any {
        var v: Any = ""
        while (r.more) {
            val tag = r.varint().toInt()
            when (tag shr 3) {
                1 -> v = r.text()
                2 -> v = Float.fromBits(r.fixed(4).toInt()).toDouble()
                3 -> v = Double.fromBits(r.fixed(8))
                4, 5, 7 -> v = r.varint()
                6 -> v = zigzag(r.varint())
                else -> r.skip(tag and 7)
            }
        }
        return v
    }

    private fun zigzag(n: Long) = (n ushr 1) xor -(n and 1)

    private fun feature(r: Reader, keys: List<String>, values: List<Any>, extent: Double, id: TileId): TileFeature? {
        var tags = LongArray(0); var geometry = LongArray(0)
        while (r.more) {
            val tag = r.varint().toInt()
            when (tag shr 3) { 2 -> tags = r.part().numbers(); 4 -> geometry = r.part().numbers(); else -> r.skip(tag and 7) }
        }
        val attributes = HashMap<String, Any>()
        for (i in 0 until tags.size - 1 step 2) {
            val k = keys.getOrNull(tags[i].toInt()) ?: continue
            attributes[k] = values.getOrNull(tags[i + 1].toInt()) ?: continue
        }
        val n = (1 shl id.z).toDouble()
        val lines = ArrayList<List<LatLon>>(); var line = ArrayList<LatLon>()
        var x = 0L; var y = 0L; var i = 0
        while (i < geometry.size) {
            val command = (geometry[i] and 7).toInt(); val count = (geometry[i] ushr 3).toInt(); i++
            if (command == 7) continue
            repeat(count) {
                if (i + 1 >= geometry.size) return@repeat
                x += zigzag(geometry[i]); y += zigzag(geometry[i + 1]); i += 2
                if (command == 1 && line.isNotEmpty()) { lines += line; line = ArrayList() }
                val lon = (id.x + x / extent) / n * 360 - 180
                val lat = atan(sinh(PI * (1 - 2 * (id.y + y / extent) / n))) * 180 / PI
                line += LatLon(lat, lon)
            }
        }
        if (line.isNotEmpty()) lines += line
        return if (lines.isEmpty()) null else TileFeature(attributes, lines)
    }
}

/** Names from the map in Serbian Latin, with proper letters: the map's own "name:latin" says Cvijiceva and Belgrade. */
internal object Names {
    private const val CYRILLIC = "абвгдђежзијклљмнњопрстћуфхцчџш"
    private val LATIN = listOf("a", "b", "v", "g", "d", "đ", "e", "ž", "z", "i", "j", "k", "l", "lj", "m", "n", "nj", "o", "p", "r", "s", "t", "ć", "u", "f", "h", "c", "č", "dž", "š")

    fun of(f: TileFeature): String? {
        f.text("name:sr-Latn")?.let { return it }
        val name = f.text("name") ?: return f.text("ref")
        if (name.none { it in 'Ѐ'..'ӿ' }) return name
        val latin = toLatin(name)
        return if (latin.none { it in 'Ѐ'..'ӿ' }) latin else f.text("name:latin") ?: name
    }

    fun toLatin(s: String): String = buildString {
        for ((i, c) in s.withIndex()) {
            val k = CYRILLIC.indexOf(c.lowercaseChar())
            if (k < 0) { append(c); continue }
            val l = LATIN[k]
            append(if (c.isLowerCase()) l else if (s.getOrNull(i + 1)?.isUpperCase() == true) l.uppercase() else l.replaceFirstChar(Char::uppercaseChar))
        }
    }
}

/** Which street a piece of road belongs to, from the named lines of the map. */
class StreetFinder(features: List<TileFeature>) {
    private class Line(val name: String, val points: List<LatLon>)

    private val lines = features.flatMap { f ->
        val name = Names.of(f) ?: return@flatMap emptyList()
        f.lines.filter { it.size > 1 }.map { Line(name, it) }
    }

    /** The nearest named line within [within] metres that runs the same way. */
    fun find(p: LatLon, bearing: Double, within: Double = 22.0): String? {
        var best: String? = null; var bestD = within
        for (l in lines) for (i in 1 until l.points.size) {
            val a = l.points[i - 1]; val b = l.points[i]
            // Cheap check first: 0.01 degrees is several hundred metres
            if (minOf(a.lat, b.lat) - 0.01 > p.lat || maxOf(a.lat, b.lat) + 0.01 < p.lat) continue
            val d = Geo.distanceToLine(p, a, b)
            if (d < bestD && Geo.lineAngle(Geo.bearing(a, b), bearing) < 35) { bestD = d; best = l.name }
        }
        return best
    }

    companion object {
        /** The town that [p] most likely belongs to. A city reaches further than a village. */
        fun place(p: LatLon, places: List<TileFeature>): String? = places.mapNotNull { f ->
            val reach = when (f.text("class")) { "city" -> 14_000.0; "town" -> 6_000.0; "village" -> 2_500.0; else -> return@mapNotNull null }
            val name = Names.of(f) ?: return@mapNotNull null
            name to Geo.distance(p, f.lines[0][0]) / reach
        }.filter { it.second < 2.5 }.minByOrNull { it.second }?.first
    }
}
