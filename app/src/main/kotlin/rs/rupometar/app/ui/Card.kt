package rs.rupometar.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint as Brush
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rs.rupometar.app.R
import rs.rupometar.app.data.Hole
import rs.rupometar.app.data.Piece
import rs.rupometar.app.data.Ride
import rs.rupometar.app.data.index
import rs.rupometar.core.Geo
import rs.rupometar.core.Grade
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.Polyline
import rs.rupometar.core.Rarity
import rs.rupometar.core.Roughness
import rs.rupometar.core.Stars
import kotlin.math.max

/**
 * The picture for friends, 1080 x 1350. The route is only a drawing without a map or street names,
 * and 300 m at both ends are left out, so it does not show where anybody lives.
 */
suspend fun Context.shareCard(r: Ride, gain: Double, pieces: List<Piece>, caught: List<Hole>) = withContext(Dispatchers.Default) {
    val card = drawCard(r, gain, pieces, caught)
    shareFile("rupometar.png", "image/png") { f -> f.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) } }
}

fun Context.drawCard(r: Ride, gain: Double, pieces: List<Piece>, caught: List<Hole>): Bitmap {
    val w = 1080; val h = 1350; val m = 64f; val sky = 660f
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bitmap)
    val font = ResourcesCompat.getFont(this, R.font.overpass) ?: Typeface.DEFAULT
    fun brush(size: Float, weight: Int, color: Int) = Brush(Brush.ANTI_ALIAS_FLAG).apply { typeface = font; fontVariationSettings = "'wght' $weight"; textSize = size; this.color = color }
    fun Brush.hard(d: Float) = apply { setShadowLayer(1f, 0f, d, Paint.pit.toArgb()) }
    val white = Color(0xFFF7F3E8).toArgb(); val grey = Color(0xFFB4BEE4).toArgb()
    fun compose(left: Float, top: Float, width: Float, height: Float, draw: DrawScope.() -> Unit) { c.save(); c.translate(left, top); c.clipRect(0f, 0f, width, height); CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c), Size(width, height), draw); c.restore() }
    c.drawColor(Paint.ink.toArgb())
    // The moment before a hole
    compose(0f, 0f, w.toFloat(), sky) { stillScene(9.42f, r.type, Daytime.EVENING, r.stats.coffee.toFloat()) }
    c.drawRect(0f, sky, w.toFloat(), sky + 10f, Brush().apply { color = Paint.yellow.toArgb() })

    val holes = r.stats.potholes; val stars = Stars.of(r.stats.coffee)
    val title = if (holes == 0) getString(R.string.ride_no_holes) else getString(R.string.ride_holes, resources.getQuantityString(R.plurals.holes, holes, holes))
    val head = brush(88f, 900, white).hard(9f)
    while (head.measureText(title) > w - 2 * m) head.textSize -= 2
    c.drawText(title, m, 128f, head)
    val line = listOfNotNull(getString(R.string.unit_km, km(r.stats.distanceM)), time(r.stats.movingS), if (holes > 0) getString(R.string.ride_strongest, decimal(r.stats.maxHitG)).lowercase() else null).joinToString(" • ")
    c.drawText(line, m, 186f, brush(40f, 700, white).hard(4f))

    c.drawText("${Math.round(r.stats.coffee * 100)}%", m - 4, 846f, brush(176f, 900, Paint.yellow.toArgb()).hard(10f))
    c.drawText(getString(R.string.card_coffee), m, 902f, brush(42f, 700, white))
    compose(600f, 690f, 440f, 150f) { for (i in 0..2) { val o = Offset(75f + 145f * i, 78f); star(o, 58f, if (i < stars) Paint.yellow else Color(0xFF343F73), if (i < stars) Color(0xFF8A5200) else Paint.pit); if (i < stars) star(o + Offset(-3f, -5f), 35f, Color(0xFFFFE27A)) } }
    r.index(gain)?.let { index ->
        val g = Grade.of(index); val text = "$index  ${getString(g.word)}"; val b = brush(42f, 900, Paint.on(g).toArgb()); val left = 616f; val right = left + b.measureText(text) + 48f
        c.drawRoundRect(left, 850f, right, 926f, 18f, 18f, Brush(Brush.ANTI_ALIAS_FLAG).apply { color = Paint.of(g).darker().toArgb() })
        c.drawRoundRect(left, 842f, right, 916f, 18f, 18f, Brush(Brush.ANTI_ALIAS_FLAG).apply { color = Paint.of(g).toArgb() })
        c.drawText(text, left + 24f, 894f, b)
    }

    val worst = caught.filter { it.kind != HitKind.SPEED_BUMP }.sortedByDescending { it.severity }.take(3)
    drawRoute(c, pieces, gain, m, 950f, if (worst.isEmpty()) w - m else 540f, 1250f)
    worst.forEachIndexed { i, hole ->
        val s = if (i == 0) 232f else 134f; val left = if (i == 0) 590f else 850f; val top = if (i <= 1) 966f else 1132f
        val rarity = Rarity.of(hole.severity); val color = Paint.of(rarity)
        c.drawRoundRect(left - 8, top - 8, left + s + 8, top + s + 16, 30f, 30f, Brush(Brush.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() })
        c.save(); c.clipPath(Path().apply { addRoundRect(left, top, left + s, top + s, 24f, 24f, Path.Direction.CW) }); compose(left, top, s, s) { monster(Face(hole.firstMs), rarity, 1f, bump = hole.kind == HitKind.BUMP) }; c.restore()
        if (i == 0) { val b = brush(30f, 800, white); val name = holeName(hole); while (b.measureText(name) > 250f) b.textSize -= 1; c.drawText(name, left - 6, top + s + 54, b) }
    }
    c.drawText(getString(R.string.card_footer), m, 1310f, brush(32f, 700, grey))
    return bitmap
}

private fun drawRoute(c: Canvas, pieces: List<Piece>, gain: Double, left: Float, top: Float, right: Float, bottom: Float) {
    if (pieces.isEmpty()) return
    val from = pieces.first().mid; val to = pieces.last().mid
    val shown = pieces.filter { Geo.distance(it.mid, from) > 300 && Geo.distance(it.mid, to) > 300 }.map { Polyline.decode(it.path) to Roughness.index(it.roughness, gain) }
    if (shown.isEmpty()) { drawBars(c, pieces.map { Roughness.index(it.roughness, gain) }, left, top + 60, right, bottom - 40); return }
    val all = shown.flatMap { it.first }; val o = all[0]
    fun x(p: LatLon) = Geo.east(o, p)
    fun y(p: LatLon) = -Geo.north(o, p)
    val x0 = all.minOf(::x); val x1 = all.maxOf(::x); val y0 = all.minOf(::y); val y1 = all.maxOf(::y)
    val k = minOf((right - left - 40) / max(1.0, x1 - x0), (bottom - top - 40) / max(1.0, y1 - y0))
    val dx = (left + right) / 2 - (x0 + x1) / 2 * k; val dy = (top + bottom) / 2 - (y0 + y1) / 2 * k
    val b = Brush(Brush.ANTI_ALIAS_FLAG).apply { style = Brush.Style.STROKE; strokeWidth = 18f; strokeCap = Brush.Cap.ROUND; strokeJoin = Brush.Join.ROUND }
    for ((line, index) in shown) {
        val path = Path(); line.forEachIndexed { i, p -> val px = (x(p) * k + dx).toFloat(); val py = (y(p) * k + dy).toFloat(); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
        b.color = Paint.of(Grade.of(index)).toArgb(); c.drawPath(path, b)
    }
}

/** For rides too short to show any of the route: the shaking, which says nothing about the place. */
private fun drawBars(c: Canvas, indexes: List<Int>, left: Float, top: Float, right: Float, bottom: Float) {
    val step = (right - left) / indexes.size; val b = Brush(Brush.ANTI_ALIAS_FLAG)
    indexes.forEachIndexed { i, v ->
        b.color = Paint.of(Grade.of(v)).toArgb()
        c.drawRect(left + i * step, bottom - (bottom - top) * (0.06f + 0.94f * v / 100f), left + (i + 1) * step - minOf(4f, step * 0.15f), bottom, b)
    }
}
