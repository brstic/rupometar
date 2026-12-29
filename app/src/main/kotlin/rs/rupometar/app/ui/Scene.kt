package rs.rupometar.app.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import rs.rupometar.core.Rarity
import rs.rupometar.core.VehicleType
import java.time.LocalTime
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * Seconds for things that move. Read it only while drawing: then a frame costs a drawing and nothing else.
 * It stands still when animations are turned off on the phone.
 */
@Composable
fun rememberClock(running: Boolean = true): State<Float> {
    val moves = remember { ValueAnimator.areAnimatorsEnabled() } && running
    return produceState(3.2f, moves) {
        if (!moves) return@produceState
        val base = value; val from = withFrameNanos { it }
        // Sixty pictures a second are plenty, also on screens that could show twice as many
        while (true) withFrameNanos { val now = base + (it - from) / 1e9f; if (now - value > 0.0145f) value = now }
    }
}

/** The sky over the city follows the clock on the wall. */
enum class Daytime(val sky: List<Color>, val far: Color, val near: Color, val lamps: Boolean) {
    MORNING(listOf(Color(0xFF3C4C9A), Color(0xFFE9806E), Color(0xFFFFD08A)), Color(0xFFB4687C), Color(0xFF5A4478), false),
    DAY(listOf(Color(0xFF2486DC), Color(0xFF6CC1F5), Color(0xFFD5F0FF)), Color(0xFF93C0E0), Color(0xFF5A8AB8), false),
    EVENING(listOf(Color(0xFF1A2257), Color(0xFF8E3C70), Color(0xFFF46B3C), Color(0xFFFFC21A)), Color(0xFF8A3B5C), Color(0xFF2B2358), true),
    NIGHT(listOf(Color(0xFF0A1030), Color(0xFF1B2766), Color(0xFF4657A6)), Color(0xFF2A3677), Color(0xFF131A44), true);

    companion object {
        fun now(hour: Int = LocalTime.now().hour) = when (hour) { in 5..8 -> MORNING; in 9..15 -> DAY; in 16..20 -> EVENING; else -> NIGHT }
    }
}

/** A made-up Belgrade that goes round: Genex, the tower on Avala, the temple of Saint Sava and the bridge over Ada. One unit is the height of the sky. */
class City(val u: Float) {
    val length = 5.2f * u
    val far = Path(); val near = Path(); val windows = Path(); val wires = Path()

    private fun Path.box(x: Float, w: Float, top: Float, bottom: Float = 0f) = addRect(Rect(x * u, -top * u, (x + w) * u, -bottom * u))
    private fun Path.dome(x: Float, r: Float, y: Float) = addArc(Rect((x - r) * u, (-y - r) * u, (x + r) * u, (-y + r) * u), 180f, 180f)
    private fun Path.poly(vararg p: Float) { moveTo(p[0] * u, -p[1] * u); for (i in 2 until p.size step 2) lineTo(p[i] * u, -p[i + 1] * u); close() }

    init {
        val r = Random(11)
        var x = 0f
        while (x < 5.1f) { val w = 0.12f + r.nextFloat() * 0.16f; far.box(x, w, 0.10f + r.nextFloat() * 0.13f); x += w * 0.94f }
        far.box(0.50f, 0.13f, 0.60f); far.box(0.70f, 0.11f, 0.49f); far.box(0.60f, 0.12f, 0.45f, 0.40f); far.box(0.545f, 0.04f, 0.68f); far.box(0.518f, 0.094f, 0.71f, 0.655f)
        far.poly(1.80f, 0f, 1.915f, 0.30f, 1.945f, 0.30f, 2.06f, 0f, 2.02f, 0f, 1.93f, 0.23f, 1.84f, 0f); far.box(1.917f, 0.026f, 0.66f, 0.28f); far.box(1.895f, 0.07f, 0.62f, 0.54f); far.box(1.926f, 0.008f, 0.84f)
        far.box(2.94f, 0.64f, 0.21f); far.box(3.09f, 0.34f, 0.31f); far.dome(3.26f, 0.155f, 0.31f); far.box(3.255f, 0.01f, 0.54f); far.box(3.235f, 0.05f, 0.512f, 0.500f)
        for (d in listOf(3.01f, 3.51f)) { far.box(d - 0.045f, 0.09f, 0.26f); far.dome(d, 0.05f, 0.26f) }
        far.poly(4.33f, 0f, 4.372f, 0.72f, 4.388f, 0.72f, 4.43f, 0f); far.box(3.86f, 1.04f, 0.115f, 0.09f)
        for (i in 1..7) for (side in listOf(-1, 1)) { wires.moveTo(4.38f * u, -(0.34f + 0.05f * i) * u); wires.lineTo((4.38f + side * 0.066f * i) * u, -0.10f * u) }

        x = 0.02f
        while (x < 5.0f) {
            val w = 0.16f + r.nextFloat() * 0.2f; val h = 0.10f + r.nextFloat() * 0.17f
            near.box(x, w, h)
            if (r.nextInt(3) == 0) near.box(x + w * 0.3f, 0.012f, h + 0.05f)
            var wy = h - 0.035f
            while (wy > 0.03f) { var wx = x + 0.022f; while (wx < x + w - 0.03f) { if (r.nextFloat() < 0.5f) windows.box(wx, 0.016f, wy, wy - 0.018f); wx += 0.036f }; wy -= 0.036f }
            x += w + (if (r.nextInt(4) == 0) 0.07f else 0.004f)
        }
    }
}

private const val GROUND = 0.70f // where the city stands
private const val GAP = 2.6f // between two holes, in heights of the sky
private const val SPEED = 0.62f

/** The body falls into the hole and rocks for a moment. [d] is seconds since the wheel met the edge. */
private fun rock(d: Float) = if (d <= 0f || d > 1.2f) 0f else (sin(d * PI * 4.2) * exp(-d * 4.6f)).toFloat()

/** The city goes by, holes lie in wait and the coffee pays for it. Everything follows from [t], so the same moment always looks the same. */
fun DrawScope.roadScene(city: City, t: Float, type: VehicleType?, time: Daytime, level: Float = 1f, holes: Boolean = true) {
    val u = city.u; val w = size.width; val h = size.height; val ground = h * GROUND
    drawRect(Brush.verticalGradient(time.sky, 0f, ground))
    if (time == Daytime.NIGHT || time == Daytime.EVENING) {
        val r = Random(5); val a = if (time == Daytime.NIGHT) 0.9f else 0.45f
        for (i in 0 until 46) { val tw = 0.55f + 0.45f * sin(t * (0.8f + r.nextFloat()) + i); drawCircle(Color.White.copy(alpha = a * tw * (1 - i % 5 * 0.15f)), u * (0.003f + 0.004f * r.nextFloat()), Offset(r.nextFloat() * w, r.nextFloat() * ground * 0.55f)) }
    }
    // Sun or moon
    val sun = Offset(w * 0.77f, ground * when (time) { Daytime.EVENING -> 0.70f; Daytime.MORNING -> 0.62f; else -> 0.30f })
    val disc = when (time) { Daytime.NIGHT -> Color(0xFFF3EFD9); Daytime.EVENING -> Color(0xFFFFE27A); else -> Color(0xFFFFF3B8) }
    drawCircle(Brush.radialGradient(listOf(disc.copy(alpha = 0.55f), disc.copy(alpha = 0f)), sun, u * 0.42f), u * 0.42f, sun)
    drawCircle(disc, u * if (time == Daytime.NIGHT) 0.075f else 0.12f, sun)
    if (time == Daytime.NIGHT) { drawCircle(Color(0xFFDAD5BC), u * 0.016f, sun + Offset(-u * 0.02f, u * 0.015f)); drawCircle(Color(0xFFDAD5BC), u * 0.011f, sun + Offset(u * 0.028f, -u * 0.02f)) }
    for (i in 0..2) {
        val cw = u * (0.30f + 0.08f * i); val x = ((w + 2 * cw) * (0.35f * i + 0.1f) - t * u * (0.012f + 0.006f * i)).mod(w + 2 * cw) - cw; val y = ground * (0.22f + 0.15f * i)
        val c = Color.White.copy(alpha = if (time == Daytime.DAY) 0.85f else 0.16f)
        drawRoundRect(c, Offset(x, y), Size(cw, cw * 0.16f), CornerRadius(cw)); drawRoundRect(c, Offset(x + cw * 0.22f, y - cw * 0.10f), Size(cw * 0.46f, cw * 0.2f), CornerRadius(cw))
    }

    fun loop(speed: Float, draw: DrawScope.() -> Unit) { var x = -((t * speed * u) % city.length); while (x < w) { translate(x, ground, draw); x += city.length } }
    loop(0.02f) { drawPath(city.far, time.far); drawPath(city.wires, time.far, style = Stroke(u * 0.004f)) }
    loop(0.07f) { drawPath(city.near, time.near); drawPath(city.windows, if (time.lamps) Color(0xFFFFD25E) else Color.White.copy(alpha = 0.35f)) }

    // Pavement, road, line in the middle
    drawRect(Color(0xFF3A4066), Offset(0f, ground), Size(w, h - ground)); drawRect(Color(0xFF6A7199), Offset(0f, ground), Size(w, u * 0.022f))
    val top = ground + (h - ground) * 0.24f; val s = t * SPEED * u
    drawRect(Color(0xFF23273A), Offset(0f, top), Size(w, h - top)); drawRect(Color(0xFF12152A), Offset(0f, top), Size(w, u * 0.014f))
    val dash = 0.42f * u; var dx = -(s % dash)
    while (dx < w) { drawRoundRect(Color(0xFFF7F3E8), Offset(dx, top + (h - top) * 0.80f), Size(dash * 0.5f, u * 0.024f), CornerRadius(u * 0.012f)); dx += dash }
    // Lamps along the pavement
    val post = 1.15f * u; var px = post * 0.6f - (s % post)
    while (px < w + u * 0.2f) {
        val foot = Offset(px, top); val head = Offset(px + u * 0.10f, top - u * 0.50f)
        drawLine(Color(0xFF12152A), foot, Offset(px, top - u * 0.48f), u * 0.014f, StrokeCap.Round); drawLine(Color(0xFF12152A), Offset(px, top - u * 0.48f), head, u * 0.014f, StrokeCap.Round)
        if (time.lamps) drawCircle(Brush.radialGradient(listOf(Color(0xAAFFE9A8), Color(0x00FFE9A8)), head, u * 0.16f), u * 0.16f, head)
        drawRoundRect(if (time.lamps) Color(0xFFFFF0B8) else Color(0xFF8D95B8), head - Offset(u * 0.035f, u * 0.008f), Size(u * 0.07f, u * 0.022f), CornerRadius(u * 0.01f))
        px += post
    }

    val y = top + (h - top) * 0.46f; val x = w * 0.42f; val width = u * 0.80f
    val gap = GAP * u; val front = x + width * 0.29f; val rear = x - width * 0.30f; val first = gap * 0.93f
    if (holes) {
        var k = floor((s - first) / gap).toInt()
        while (first + k * gap - s < w + u) {
            if (k >= 0 || true) lurker(first + k * gap - s, y + u * 0.02f, u, Rarity.entries[Math.floorMod(k * 3 + 2, 5)], t, abs(first + k * gap - s - x) < width * 0.62f)
            k++
        }
    }
    if (type == null) return
    fun since(wheel: Float): Float { val p = s + wheel - first; val k = floor(p / gap); return if (!holes) 9f else (p - k * gap) / (SPEED * u) }
    val f = since(front); val b = since(rear)
    val a = u * 0.075f; val hf = rock(f) * a; val hb = rock(b) * a
    val hum = sin(t * 23f) * u * 0.0022f
    vehicle(type, x, y, width, (hf + hb) / 2 + hum, ((hf - hb) / (width * 0.6f) * 180 / PI).toFloat(), minOf(f, b), t, time.lamps, level)
}

/** A hole waiting in the road. It ducks when somebody drives over it. */
private fun DrawScope.lurker(x: Float, y: Float, u: Float, r: Rarity, t: Float, hidden: Boolean) {
    val c = Paint.of(r); val rx = u * 0.17f; val ry = u * 0.045f
    if (x < -rx * 2 || x > size.width + rx * 2) return
    fun oval(k: Float, color: Color, dy: Float = 0f) = drawOval(color, Offset(x - rx * k, y - ry * k + dy), Size(2 * rx * k, 2 * ry * k))
    oval(1.22f, c.copy(alpha = 0.35f)); oval(1.08f, c); oval(0.94f, Color(0xFF0B0D18))
    if (hidden) return
    val up = u * (0.030f + 0.012f * sin(t * 3f + x * 0.001f))
    for (e in listOf(-1, 1)) {
        val eye = Offset(x + e * rx * 0.33f, y - up)
        drawCircle(Color.White, u * 0.034f, eye); drawCircle(Color(0xFF0B0D18), u * 0.016f, eye + Offset(-u * 0.012f, u * 0.004f))
        drawLine(c, eye + Offset(-u * 0.036f, -u * (0.030f - 0.012f * e)), eye + Offset(u * 0.036f, -u * (0.030f + 0.012f * e)), u * 0.014f, StrokeCap.Round)
    }
}

private val red = Color(0xFFF0442E); private val deep = Color(0xFFB62A1D); private val glass = Color(0xFFA9E2F7); private val rubber = Color(0xFF10121C); private val steel = Color(0xFFC9D0E6)

/** [y] is the road under the wheels, [drop] how far the body has sunk, [since] seconds since the last hole. */
private fun DrawScope.vehicle(type: VehicleType, x: Float, y: Float, w: Float, drop: Float, tilt: Float, since: Float, t: Float, lamps: Boolean, level: Float) {
    fun p(px: Float, py: Float) = Offset(x + px * w, y + py * w)
    fun shape(vararg v: Float) = Path().apply { moveTo(x + v[0] * w, y + v[1] * w); for (i in 2 until v.size step 2) lineTo(x + v[i] * w, y + v[i + 1] * w); close() }
    fun soft(path: Path, c: Color, r: Float) { drawPath(path, c); drawPath(path, c, style = Stroke(w * r, join = StrokeJoin.Round)) }
    fun wheel(px: Float, r: Float, thin: Boolean = false) {
        val dip = if (since < 0.16f) sin(since / 0.16f * PI).toFloat() * 0.025f else 0f
        val c = p(px, -r + dip)
        rotate(t * 520f % 360f, c) {
            if (thin) { drawCircle(rubber, w * r, c, style = Stroke(w * 0.03f)); for (i in 0..2) rotate(60f * i, c) { drawLine(steel, c - Offset(w * r, 0f), c + Offset(w * r, 0f), w * 0.006f) } }
            else { drawCircle(rubber, w * r, c); drawCircle(steel, w * r * 0.56f, c); for (i in 0..1) rotate(90f * i, c) { drawLine(rubber, c - Offset(w * r * 0.5f, 0f), c + Offset(w * r * 0.5f, 0f), w * r * 0.16f) }; drawCircle(rubber, w * r * 0.16f, c) }
        }
    }
    drawOval(Color(0x66000000), Offset(x - w * 0.54f, y - w * 0.035f), Size(w * 1.08f, w * 0.08f))
    // Smoke from the exhaust
    if (type != VehicleType.BICYCLE) for (i in 0..3) { val a = (t * 1.1f + i * 0.25f) % 1f; drawCircle(Color.White.copy(alpha = 0.30f * (1 - a)), w * (0.02f + 0.05f * a), p(-0.56f - 0.30f * a, -0.10f - 0.10f * a)) }
    if (lamps && type != VehicleType.BICYCLE) {
        val from = p(0.49f, -0.24f)
        val beam = Path().apply { moveTo(from.x, from.y); lineTo(x + w * 1.5f, y - w * 0.34f); lineTo(x + w * 1.5f, y + w * 0.06f); close() }
        drawPath(beam, Brush.horizontalGradient(listOf(Color(0x88FFF0B0), Color(0x00FFF0B0)), from.x, x + w * 1.5f))
    }

    var seat = p(0f, -0.60f) // where the cup stands
    translate(0f, drop) {
        rotate(tilt, p(0f, -0.2f)) {
            when (type) {
                VehicleType.CAR -> {
                    soft(shape(-0.48f, -0.13f, -0.49f, -0.33f, -0.42f, -0.36f, -0.36f, -0.55f, 0.10f, -0.56f, 0.24f, -0.36f, 0.45f, -0.31f, 0.49f, -0.13f), red, 0.03f)
                    drawRect(deep, p(-0.49f, -0.16f), Size(w * 0.98f, w * 0.05f))
                    soft(shape(-0.36f, -0.36f, -0.31f, -0.51f, -0.12f, -0.51f, -0.12f, -0.36f), glass, 0.012f); soft(shape(-0.07f, -0.36f, -0.07f, -0.51f, 0.075f, -0.51f, 0.18f, -0.36f), glass, 0.012f)
                    drawCircle(Color(0xFF3A2A4A), w * 0.05f, p(0.02f, -0.415f)); drawArc(Color(0xFF3A2A4A), 180f, 180f, true, p(-0.055f, -0.40f), Size(w * 0.15f, w * 0.09f))
                    drawLine(deep, p(-0.095f, -0.34f), p(-0.095f, -0.16f), w * 0.008f); drawLine(deep, p(-0.20f, -0.29f), p(-0.13f, -0.29f), w * 0.016f, StrokeCap.Round)
                    drawRoundRect(Color(0xFFFFF0B0), p(0.43f, -0.285f), Size(w * 0.065f, w * 0.06f), CornerRadius(w * 0.02f)); drawRoundRect(Color(0xFFFF9C2B), p(-0.505f, -0.31f), Size(w * 0.035f, w * 0.08f), CornerRadius(w * 0.012f))
                    drawRoundRect(steel, p(0.42f, -0.17f), Size(w * 0.10f, w * 0.045f), CornerRadius(w * 0.02f)); drawRoundRect(steel, p(-0.52f, -0.17f), Size(w * 0.10f, w * 0.045f), CornerRadius(w * 0.02f))
                    drawArc(rubber, 180f, 180f, true, p(0.165f, -0.26f), Size(w * 0.25f, w * 0.25f)); drawArc(rubber, 180f, 180f, true, p(-0.425f, -0.26f), Size(w * 0.25f, w * 0.25f))
                    seat = p(-0.13f, -0.575f)
                }
                VehicleType.BUS -> {
                    val top = 0.72f
                    drawRoundRect(red, p(-0.62f, -top), Size(w * 1.24f, w * (top - 0.11f)), CornerRadius(w * 0.06f)); drawRect(Color(0xFFF7F3E8), p(-0.62f, -0.33f), Size(w * 1.24f, w * 0.05f)); drawRect(deep, p(-0.62f, -0.16f), Size(w * 1.24f, w * 0.05f))
                    for (i in 0..4) drawRoundRect(glass, p(-0.57f + 0.205f * i, -0.63f), Size(w * 0.175f, w * 0.20f), CornerRadius(w * 0.02f))
                    for (i in listOf(0, 1, 3)) { drawCircle(Color(0xFF3A2A4A), w * 0.042f, p(-0.48f + 0.205f * i, -0.505f)); drawArc(Color(0xFF3A2A4A), 180f, 180f, true, p(-0.545f + 0.205f * i, -0.485f), Size(w * 0.13f, w * 0.11f)) }
                    drawRoundRect(glass, p(0.47f, -0.63f), Size(w * 0.13f, w * 0.26f), CornerRadius(w * 0.02f)); drawRoundRect(Color(0xFFFFF0B0), p(0.56f, -0.27f), Size(w * 0.06f, w * 0.06f), CornerRadius(w * 0.02f))
                    drawRoundRect(rubber, p(0.20f, -0.705f), Size(w * 0.36f, w * 0.055f), CornerRadius(w * 0.01f)); for (i in 0..6) drawCircle(Paint.yellow, w * 0.009f, p(0.235f + 0.045f * i, -0.678f))
                    seat = p(-0.10f, -top)
                }
                VehicleType.MOTORCYCLE -> {
                    drawLine(steel, p(0.36f, -0.16f), p(0.24f, -0.46f), w * 0.028f, StrokeCap.Round); drawLine(steel, p(-0.34f, -0.16f), p(-0.05f, -0.20f), w * 0.028f, StrokeCap.Round)
                    soft(shape(-0.40f, -0.40f, -0.12f, -0.36f, 0.02f, -0.45f, 0.22f, -0.43f, 0.24f, -0.34f, 0.10f, -0.20f, -0.14f, -0.20f, -0.22f, -0.32f), red, 0.03f); drawCircle(steel, w * 0.075f, p(0.02f, -0.215f)); drawLine(steel, p(0.02f, -0.15f), p(-0.40f, -0.12f), w * 0.03f, StrokeCap.Round)
                    drawLine(rubber, p(0.24f, -0.48f), p(0.15f, -0.53f), w * 0.022f, StrokeCap.Round); drawCircle(Color(0xFFFFF0B0), w * 0.04f, p(0.29f, -0.42f))
                    rider(p(-0.14f, -0.42f), p(-0.02f, -0.68f), p(0.17f, -0.52f), p(0.04f, -0.24f), w)
                    seat = p(0.005f, -0.86f)
                }
                VehicleType.BICYCLE -> {
                    for ((a, b) in listOf(p(-0.30f, -0.17f) to p(-0.05f, -0.17f), p(-0.05f, -0.17f) to p(-0.13f, -0.42f), p(-0.13f, -0.40f) to p(-0.30f, -0.17f), p(-0.12f, -0.38f) to p(0.20f, -0.40f), p(-0.05f, -0.17f) to p(0.20f, -0.40f), p(0.30f, -0.17f) to p(0.18f, -0.48f))) drawLine(red, a, b, w * 0.03f, StrokeCap.Round)
                    drawLine(rubber, p(-0.19f, -0.44f), p(-0.07f, -0.44f), w * 0.035f, StrokeCap.Round); drawLine(rubber, p(0.18f, -0.48f), p(0.25f, -0.50f), w * 0.022f, StrokeCap.Round)
                    val turn = t * 5f; rider(p(-0.13f, -0.46f), p(-0.01f, -0.73f), p(0.20f, -0.50f), p(-0.05f + 0.07f * sin(turn + 1.57f), -0.17f + 0.07f * sin(turn)), w)
                    seat = p(0.015f, -0.91f)
                }
            }
            // The hero of the app
            val s = w * 0.36f; val wild = 0.18f + 0.82f * exp(-since * 2.6f)
            inset(seat.x - s * 0.46f, seat.y - s * 0.88f, size.width - (seat.x + s * 0.54f), size.height - (seat.y + s * 0.12f)) { cup(level, wild, (t * 1.15f) % 1f, Color(0xFFF7F3E8), solid = true) }
            for (i in 0..1) {
                val sx = seat.x - s * 0.12f + i * s * 0.2f; val steam = Path()
                for (j in 0..10) { val q = j / 10f; val ox = sx + sin(q * 5f + t * 2.4f + i) * s * 0.05f; val oy = seat.y - s * (0.78f + 0.42f * q); if (j == 0) steam.moveTo(ox, oy) else steam.lineTo(ox, oy) }
                drawPath(steam, Color.White.copy(alpha = 0.35f), style = Stroke(s * 0.035f, cap = StrokeCap.Round))
            }
        }
    }
    when (type) { VehicleType.CAR -> { wheel(0.29f, 0.105f); wheel(-0.30f, 0.105f) }; VehicleType.BUS -> { wheel(0.36f, 0.105f); wheel(-0.36f, 0.105f) }; VehicleType.MOTORCYCLE -> { wheel(0.36f, 0.16f); wheel(-0.34f, 0.16f) }; VehicleType.BICYCLE -> { wheel(0.30f, 0.17f, true); wheel(-0.30f, 0.17f, true) } }
    // What the hole cost
    if (since < 0.9f && level > 0.02f) for (i in 0..8) {
        val vx = (-0.55f + 0.14f * i) * w; val vy = (0.9f + 0.25f * ((i * 5) % 4)) * w
        val o = Offset(seat.x + vx * since, seat.y - w * 0.30f - vy * since + 2.1f * w * since * since)
        if (o.y < y) drawCircle(if (i % 3 == 0) Paint.crema else Paint.coffee, w * (0.012f + 0.006f * (i % 3)), o)
    }
}

private fun DrawScope.rider(hip: Offset, neck: Offset, hand: Offset, foot: Offset, w: Float) {
    val coat = Color(0xFF3E7BFA); val jeans = Color(0xFF39406B)
    val knee = Offset((hip.x + foot.x) / 2 + w * 0.12f, (hip.y + foot.y) / 2 - w * 0.03f)
    drawLine(jeans, hip, knee, w * 0.085f, StrokeCap.Round); drawLine(jeans, knee, foot, w * 0.07f, StrokeCap.Round); drawLine(rubber, foot, foot + Offset(w * 0.06f, w * 0.01f), w * 0.05f, StrokeCap.Round)
    drawLine(coat, hip, neck, w * 0.15f, StrokeCap.Round)
    val elbow = Offset((neck.x + hand.x) / 2 - w * 0.01f, (neck.y + hand.y) / 2 + w * 0.05f)
    drawLine(Color(0xFF2B5FD0), neck, elbow, w * 0.06f, StrokeCap.Round); drawLine(Color(0xFF2B5FD0), elbow, hand, w * 0.055f, StrokeCap.Round)
    val head = neck + Offset(w * 0.035f, -w * 0.10f)
    drawCircle(Paint.yellow, w * 0.095f, head); drawRoundRect(Paint.yellow, head + Offset(-w * 0.02f, w * 0.01f), Size(w * 0.115f, w * 0.075f), CornerRadius(w * 0.03f))
    drawRoundRect(rubber, head + Offset(w * 0.012f, -w * 0.045f), Size(w * 0.09f, w * 0.062f), CornerRadius(w * 0.022f)); drawLine(glass, head + Offset(w * 0.035f, -w * 0.028f), head + Offset(w * 0.08f, -w * 0.028f), w * 0.010f, StrokeCap.Round)
}

@Composable
fun RoadScene(type: VehicleType?, modifier: Modifier = Modifier, clock: State<Float> = rememberClock(), time: Daytime = remember { Daytime.now() }, level: Float = 1f, holes: Boolean = true) =
    Spacer(modifier.clipToBounds().drawWithCache { val city = City(size.height * GROUND); onDrawBehind { roadScene(city, clock.value, type, time, level, holes) } })

/** For pictures that do not move. */
fun DrawScope.stillScene(t: Float, type: VehicleType, time: Daytime, level: Float) = roadScene(City(size.height * GROUND), t, type, time, level)
