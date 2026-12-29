package rs.rupometar.app.ui

import android.graphics.Bitmap
import android.graphics.RectF
import android.view.MotionEvent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import rs.rupometar.app.data.Hole
import rs.rupometar.app.data.RoadRow
import rs.rupometar.core.Cells
import rs.rupometar.core.Community
import rs.rupometar.core.Grade
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.Polyline
import rs.rupometar.core.Rarity
import rs.rupometar.core.Roughness
import java.util.Locale
import kotlin.math.sqrt

private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

/** Everything the map draws, as GeoJSON made away from the screen thread. */
class MapData(val roads: String = EMPTY, val holes: String = EMPTY, val friends: String = EMPTY, val friendHoles: String = EMPTY, val bounds: List<LatLon> = emptyList())

object MapDataMaker {
    /** Road pieces in the colour of their square, averaged over all rides, so that one bad day does not repaint a street. */
    fun roads(rows: List<RoadRow>): String {
        val sum = HashMap<Long, DoubleArray>()
        for (r in rows) { val s = sum.getOrPut(r.cell) { DoubleArray(2) }; s[0] += r.roughness * r.roughness; s[1] += 1.0 }
        return collection(rows) { r -> val s = sum.getValue(r.cell); line(Polyline.decode(r.path), Roughness.index(sqrt(s[0] / s[1]), 1.0)) }
    }
    fun holes(l: List<Hole>) = collection(l) { point(it.pos, "\"id\":${it.id},\"r\":${if (it.kind == HitKind.SPEED_BUMP) -1 else Rarity.of(it.severity).ordinal},\"p\":\"${if (it.kind == HitKind.SPEED_BUMP) "bump" else "${if (it.kind == HitKind.BUMP) "b" else "m"}${Rarity.of(it.severity).ordinal}-${Math.floorMod(it.firstMs, FACES)}"}\"") }
    fun friends(cells: Map<Long, Int>) = collection(cells.entries) { point(Cells.center(it.key), "\"i\":${it.value}") }
    fun friendHoles(l: List<Community.Hole>) = collection(l) { point(it.pos, "\"r\":${if (it.kind == HitKind.SPEED_BUMP) -1 else Rarity.of(it.severity).ordinal}") }

    private fun <T> collection(items: Collection<T>, f: (T) -> String) = items.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") { f(it) }
    private fun xy(p: LatLon) = String.format(Locale.ROOT, "[%.5f,%.5f]", p.lon, p.lat)
    private fun line(l: List<LatLon>, index: Int) = """{"type":"Feature","properties":{"i":$index},"geometry":{"type":"LineString","coordinates":[${l.joinToString(",") { xy(it) }}]}}"""
    private fun point(p: LatLon, properties: String) = """{"type":"Feature","properties":{$properties},"geometry":{"type":"Point","coordinates":${xy(p)}}}"""
}

/** Moves the map from outside: a new [at] with a new [n] is a new request. */
data class Jump(val at: LatLon, val n: Int)

@Composable
fun RoadMap(data: MapData, modifier: Modifier = Modifier, jump: Jump? = null, still: Boolean = false, onFail: (Boolean) -> Unit = {}, onHole: (Long) -> Unit = {}) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val hole by rememberUpdatedState(onHole)
    val fail by rememberUpdatedState(onFail)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var framed by remember { mutableStateOf(false) }

    fun tapped(m: MapLibreMap, x: Float, y: Float): Boolean {
        val r = 20 * density.density
        val id = m.queryRenderedFeatures(RectF(x - r, y - r, x + r, y + r), "holes").firstOrNull()?.getNumberProperty("id") ?: return false
        hole(id.toLong()); return true
    }

    val view = remember {
        MapLibre.getInstance(context)
        // A texture can be scrolled and animated together with the rest of the screen. Until the map is drawn it is dark like the rest, by default it is almost white
        object : MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true).foregroundLoadColor(Paint.ink.toArgb()).camera(CameraPosition.Builder().target(LatLng(44.2, 20.8)).zoom(6.3).build())) {
            // A still map leaves the finger to the page it lies in
            override fun dispatchTouchEvent(e: MotionEvent) = !still && super.dispatchTouchEvent(e)
        }.apply { onCreate(null) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, view) {
        val watch = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart(); Lifecycle.Event.ON_RESUME -> view.onResume(); Lifecycle.Event.ON_PAUSE -> view.onPause(); Lifecycle.Event.ON_STOP -> view.onStop(); else -> {}
            }
        }
        lifecycle.addObserver(watch)
        onDispose {
            lifecycle.removeObserver(watch)
            // The observer is gone before the screen is, so the last steps are ours
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }
    LaunchedEffect(view) {
        view.addOnDidFailLoadingMapListener { fail(true) }
        view.addOnDidFinishLoadingStyleListener { fail(false) }
        view.getMapAsync { m ->
            map = m
            m.uiSettings.isRotateGesturesEnabled = false; m.uiSettings.isTiltGesturesEnabled = false; m.uiSettings.isLogoEnabled = false
            if (still) m.uiSettings.setAllGesturesEnabled(false)
            m.addOnMapClickListener { at -> m.projection.toScreenLocation(at).let { tapped(m, it.x, it.y) } }
        }
    }
    LaunchedEffect(map) {
        style = null
        map?.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/dark")) { s -> addLayers(s, density.density); style = s }
    }
    LaunchedEffect(style, data) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>("roads")?.setGeoJson(data.roads); s.getSourceAs<GeoJsonSource>("holes")?.setGeoJson(data.holes)
        s.getSourceAs<GeoJsonSource>("friends")?.setGeoJson(data.friends); s.getSourceAs<GeoJsonSource>("friendHoles")?.setGeoJson(data.friendHoles)
    }
    LaunchedEffect(map, data.bounds) {
        val m = map ?: return@LaunchedEffect
        if (framed || data.bounds.isEmpty()) return@LaunchedEffect
        framed = true
        val pad = (28 * density.density).toInt()
        view.post {
            val wide = data.bounds.maxOf { it.lat } - data.bounds.minOf { it.lat } > 1e-4 || data.bounds.maxOf { it.lon } - data.bounds.minOf { it.lon } > 1e-4
            if (wide && view.width > 2 * pad && view.height > 2 * pad) m.moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(data.bounds.map { LatLng(it.lat, it.lon) }).build(), pad))
            else m.moveCamera(CameraUpdateFactory.newLatLngZoom(data.bounds[0].let { LatLng(it.lat, it.lon) }, 14.0))
        }
    }
    LaunchedEffect(map, jump) { if (jump != null) map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(jump.at.lat, jump.at.lon), 15.0)) }
    AndroidView({ view }, if (still) modifier.pointerInput(map) { detectTapGestures { at -> map?.let { tapped(it, at.x, at.y) } } } else modifier)
}

private const val FACES = 4

/** Portraits for the map: a few faces of every class are enough. */
private fun portrait(px: Int, draw: DrawScope.() -> Unit): Bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b ->
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(android.graphics.Canvas(b)), Size(px.toFloat(), px.toFloat()), draw)
}

/** The city in the colours of the game: ink ground, blue water, streets that can be told apart. */
private fun paintCity(s: Style) {
    fun c(v: Long) = PropertyFactory.lineColor(v.toInt())
    for (l in s.layers) when (l) {
        is BackgroundLayer -> l.setProperties(PropertyFactory.backgroundColor(0xFF161D42.toInt()))
        is FillLayer -> l.setProperties(PropertyFactory.fillColor(when { "water" in l.id -> 0xFF1F4C9C; "park" in l.id || "wood" in l.id -> 0xFF1B3F4A; "building" in l.id -> 0xFF222B5A; else -> 0xFF1B234C }.toInt()))
        is LineLayer -> when { "water" in l.id -> l.setProperties(c(0xFF1F4C9C)); "casing" in l.id -> l.setProperties(c(0xFF10163A)); "motorway" in l.id || "major" in l.id -> l.setProperties(c(0xFF4A588F)); "highway" in l.id -> l.setProperties(c(0xFF313C74)) }
        is SymbolLayer -> l.setProperties(PropertyFactory.textColor(0xFFC3CCF0.toInt()), PropertyFactory.textHaloColor(0xFF10163A.toInt()), PropertyFactory.textHaloWidth(1.4f))
        else -> {}
    }
}

private fun addLayers(s: Style, density: Float) {
    paintCity(s)
    val px = (46 * density).toInt()
    for (r in Rarity.entries) for (f in 0 until FACES) for (b in listOf(false, true)) s.addImage("${if (b) "b" else "m"}${r.ordinal}-$f", portrait(px) { monster(Face(r.ordinal * 10L + f), r, 1f, tile = false, bump = b) })
    s.addImage("bump", portrait(px) { bump(1f, tile = false) })
    val byIndex = Expression.step(
        Expression.get("i"), Expression.color(Paint.of(Grade.GLASS).toArgb()),
        *Grade.entries.drop(1).map { Expression.stop(it.from, Expression.color(Paint.of(it).toArgb())) }.toTypedArray(),
    )
    val byRarity = Expression.step(
        Expression.get("r"), Expression.color(Paint.yellow.toArgb()),
        *Rarity.entries.map { Expression.stop(it.ordinal, Expression.color(Paint.of(it).toArgb())) }.toTypedArray(),
    )
    val width = Expression.interpolate(Expression.exponential(1.4f), Expression.zoom(), Expression.stop(9, 2.5f), Expression.stop(14, 6f), Expression.stop(17, 13f))
    val glow = Expression.interpolate(Expression.exponential(1.4f), Expression.zoom(), Expression.stop(9, 9f), Expression.stop(14, 20f), Expression.stop(17, 40f))
    for (id in listOf("friends", "roads", "friendHoles", "holes")) s.addSource(GeoJsonSource(id, EMPTY))
    s.addLayer(CircleLayer("friends", "friends").withProperties(
        PropertyFactory.circleColor(byIndex), PropertyFactory.circleOpacity(0.55f),
        PropertyFactory.circleRadius(Expression.interpolate(Expression.exponential(1.6f), Expression.zoom(), Expression.stop(9, 1.2f), Expression.stop(14, 4f), Expression.stop(17, 16f))),
    ))
    s.addLayer(LineLayer("roadsGlow", "roads").withProperties(PropertyFactory.lineColor(byIndex), PropertyFactory.lineWidth(glow), PropertyFactory.lineBlur(glow), PropertyFactory.lineOpacity(0.55f), PropertyFactory.lineCap(Property.LINE_CAP_ROUND)))
    s.addLayer(LineLayer("roads", "roads").withProperties(PropertyFactory.lineColor(byIndex), PropertyFactory.lineWidth(width), PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
    s.addLayer(CircleLayer("friendHoles", "friendHoles").apply { minZoom = 11.5f }.withProperties(
        PropertyFactory.circleColor(android.graphics.Color.rgb(20, 21, 23)), PropertyFactory.circleOpacity(0.35f),
        PropertyFactory.circleRadius(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(12, 2.5f), Expression.stop(16, 8f))),
        PropertyFactory.circleStrokeColor(byRarity), PropertyFactory.circleStrokeWidth(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(12, 1.5f), Expression.stop(16, 4f))),
    ))
    // From far away only the worst fit; closer everybody comes out
    s.addLayer(SymbolLayer("holes", "holes").withProperties(
        PropertyFactory.iconImage(Expression.get("p")), PropertyFactory.iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(11, 0.5f), Expression.stop(14, 0.6f), Expression.stop(16, 0.85f), Expression.stop(18, 1.6f))),
        PropertyFactory.symbolSortKey(Expression.product(Expression.literal(-1), Expression.get("r"))), PropertyFactory.iconPadding(0f),
        PropertyFactory.iconAllowOverlap(Expression.step(Expression.zoom(), Expression.literal(false), Expression.stop(14, true))),
    ))
}
