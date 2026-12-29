package rs.rupometar.app.data

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import rs.rupometar.core.LatLon
import rs.rupometar.core.StreetFinder
import rs.rupometar.core.TileFeature
import rs.rupometar.core.TileId
import rs.rupometar.core.VectorTile
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Names streets from the same map tiles that the map on the screen is made of, so no other service learns where the phone was. */
open class StreetNamer {
    private var template: String? = null
    private val streets = LruCache<TileId, StreetFinder>(12)
    private val places = LruCache<TileId, List<TileFeature>>(4)

    /** Street and town for each point with its direction. Null when the map cannot be reached. */
    open suspend fun names(points: List<Pair<LatLon, Double>>): List<Pair<String?, String?>>? = withContext(Dispatchers.IO) {
        try {
            points.map { (p, bearing) ->
                val s = TileId.of(p, STREET_ZOOM); val t = TileId.of(p, PLACE_ZOOM)
                val finder = streets[s] ?: StreetFinder(layer(s, "transportation_name")).also { streets.put(s, it) }
                val towns = places[t] ?: layer(t, "place").also { places.put(t, it) }
                finder.find(p, bearing) to StreetFinder.place(p, towns)
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null } catch (_: JSONException) { null }
    }

    private fun layer(id: TileId, layer: String): List<TileFeature> {
        // The address of the tiles changes every week, the map says what it is now
        val t = template ?: JSONObject(String(get(SOURCE))).getJSONArray("tiles").getString(0).also { template = it }
        return VectorTile.read(get(t.replace("{z}", "${id.z}").replace("{x}", "${id.x}").replace("{y}", "${id.y}")), layer, id)
    }

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 20_000
        try {
            if (c.responseCode == 204 || c.responseCode == 404) return ByteArray(0)
            if (c.responseCode != 200) throw IOException("Map answered ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private companion object {
        const val SOURCE = "https://tiles.openfreemap.org/planet"
        const val STREET_ZOOM = 14
        const val PLACE_ZOOM = 8
    }
}
