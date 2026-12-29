package rs.rupometar.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import rs.rupometar.core.Rarity
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Every hole is somebody. The face comes from its number, so the same hole always looks the same. */
class Face(seed: Long) {
    private val r = Random(seed * 31 + 7).also { it.nextInt() }
    val edge = FloatArray(14) { 0.84f + r.nextFloat() * 0.24f }
    val dots = FloatArray(12) { r.nextFloat() }
    val eyes = intArrayOf(2, 2, 1, 3, 2)[r.nextInt(5)]
    val mood = r.nextInt(4)
    val lopsided = 0.85f + r.nextFloat() * 0.3f
    val offset = r.nextFloat() * 5
    val cone = r.nextInt(3) == 0
}

private val pit = Color(0xFF0A0B14)
private val crust = Color(0xFF565D78)

private fun blob(edge: FloatArray, c: Offset, r: Float) = Path().apply {
    fun at(i: Int): Offset { val k = Math.floorMod(i, edge.size); val a = 2 * PI * k / edge.size; return c + Offset(cos(a).toFloat() * 1.12f, sin(a).toFloat() * 0.92f) * (r * edge[k]) }
    val start = (at(0) + at(edge.size - 1)) / 2f
    moveTo(start.x, start.y)
    for (i in edge.indices) { val m = (at(i) + at(i + 1)) / 2f; quadraticTo(at(i).x, at(i).y, m.x, m.y) }
    close()
}

/** Beams behind something worth looking at. */
fun DrawScope.rays(c: Offset, color: Color, t: Float, n: Int = 12) {
    val far = size.maxDimension * 1.2f
    rotate(t * 9f % 360f, c) {
        for (i in 0 until n) {
            val a = 2 * PI * i / n; val b = a + PI / n
            drawPath(Path().apply { moveTo(c.x, c.y); lineTo(c.x + cos(a).toFloat() * far, c.y + sin(a).toFloat() * far); lineTo(c.x + cos(b).toFloat() * far, c.y + sin(b).toFloat() * far); close() }, color)
        }
    }
}

/** [t] makes it blink and look around, [tile] paints the ground behind it, a [boss] wears a crown and a [bump] sticks out of the road instead of lying in it. */
fun DrawScope.monster(f: Face, rarity: Rarity, t: Float, tile: Boolean = true, boss: Boolean = false, bump: Boolean = false) {
    val m = size.minDimension; val color = Paint.of(rarity); val rank = rarity.ordinal
    val c = Offset(size.width / 2, size.height * 0.57f); val r = m * (0.265f + 0.022f * rank)
    if (tile) {
        drawRect(Brush.radialGradient(listOf(lerp(color, Paint.ink, 0.35f), lerp(color, Paint.ink, 0.80f)), c, size.maxDimension * 0.75f))
        if (rank >= 3) rays(c, color.copy(alpha = 0.22f), t)
        for (i in 0 until 6) drawCircle(Color.White.copy(alpha = 0.16f), m * 0.012f, Offset(size.width * (0.06f + 0.88f * f.dots[i]), size.height * (0.06f + 0.88f * f.dots[i + 6])))
    }
    fun at(x: Float, y: Float) = Offset(c.x + x * r, c.y + y * r)

    if (rank == 4 && !boss) for (s in listOf(-1f, 1f)) {
        val horn = Path().apply { val a = at(s * 0.42f, -0.78f); val b = at(s * 0.86f, -0.52f); val tip = at(s * 1.02f, -1.38f); val k = at(s * 1.10f, -0.86f); val q = at(s * 0.62f, -1.02f); moveTo(a.x, a.y); quadraticTo(q.x, q.y, tip.x, tip.y); quadraticTo(k.x, k.y, b.x, b.y); close() }
        drawPath(horn, Color(0xFFF7F3E8)); drawPath(horn, pit, style = Stroke(r * 0.05f, join = StrokeJoin.Round))
    }
    // Broken asphalt, a rim in the colour of the class, and the way down
    drawPath(blob(f.edge, c + Offset(0f, r * 0.10f), r * 1.24f), pit.copy(alpha = 0.45f))
    drawPath(blob(f.edge, c, r * 1.20f), crust)
    for (i in 0 until 4 + rank) { val a = f.dots[i % 12] * 2 * PI; drawLine(pit, at(cos(a).toFloat() * 1.0f, sin(a).toFloat() * 0.85f), at(cos(a + 0.2).toFloat() * (1.30f + 0.2f * f.dots[(i + 4) % 12]), sin(a + 0.2).toFloat() * 1.12f), r * 0.045f, StrokeCap.Round) }
    drawPath(blob(f.edge, c, r * 1.06f), color)
    val mouthful = blob(f.edge, c, r * 0.95f)
    val skin = if (bump) Color(0xFF454E72) else pit
    drawPath(mouthful, skin)
    clipPath(mouthful) { if (bump) { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), at(-0.25f, -0.75f), r * 1.1f), r * 1.1f, at(-0.25f, -0.75f)); for (i in 0..5) drawCircle(pit.copy(alpha = 0.35f), r * 0.035f, at(f.dots[i] * 1.6f - 0.8f, f.dots[i + 6] * 1.4f - 0.7f)) } else drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f)), at(0f, 1.0f), r * 1.25f), r * 1.25f, at(0f, 1.0f)) }

    // Mouth
    val calm = rank == 0; val mw = if (calm) 0.26f else 0.50f + 0.03f * rank; val my = 0.30f; val open = (if (calm) 0.16f else 0.30f + 0.03f * rank) * (1 + 0.10f * sin(t * 2.1f + f.offset))
    val lips = Path().apply { val a = at(-mw, my); val b = at(mw, my); val low = at(0f, my + open * 2.1f); val up = at(0f, my + open * 0.35f); moveTo(a.x, a.y); quadraticTo(up.x, up.y, b.x, b.y); quadraticTo(low.x, low.y, a.x, a.y); close() }
    drawPath(lips, Color(0xFF7A1226)); clipPath(lips) {
        drawCircle(Color(0xFFFF6F7D), r * 0.24f, at(0.04f, my + open * 1.35f))
        val n = 3 + rank
        for (i in 0 until n) { val x0 = -mw + 2 * mw * i / n; val x1 = -mw + 2 * mw * (i + 1) / n; val dip = open * 0.35f * (1 - ((x0 + x1) / 2 / mw).let { it * it }) * 0.5f
            drawPath(Path().apply { val a = at(x0, my - 0.02f); val b = at(x1, my - 0.02f); val tip = at((x0 + x1) / 2, my + dip + open * (if (i % 2 == 0) 0.75f else 0.55f)); moveTo(a.x, a.y); lineTo(tip.x, tip.y); lineTo(b.x, b.y); close() }, Color.White) }
        if (rank >= 3) for (i in 0 until n - 1) { val x = -mw * 0.7f + 1.4f * mw * i / (n - 2); drawPath(Path().apply { val a = at(x - 0.07f, my + open * 1.35f); val b = at(x + 0.07f, my + open * 1.35f); val tip = at(x, my + open * 0.72f); moveTo(a.x, a.y); lineTo(tip.x, tip.y); lineTo(b.x, b.y); close() }, Color.White) }
    }

    // Eyes
    val spots = when (f.eyes) { 1 -> listOf(Triple(0f, -0.22f, 0.33f)); 3 -> listOf(Triple(-0.52f, -0.12f, 0.19f), Triple(0f, -0.38f, 0.23f), Triple(0.52f, -0.12f, 0.19f)); else -> listOf(Triple(-0.36f, -0.20f, 0.25f * f.lopsided), Triple(0.36f, -0.20f, 0.25f / f.lopsided)) }
    val shut = (t + f.offset) % 3.9f < 0.13f; val angry = rank >= 3 || f.mood == 2; val sleepy = !angry && f.mood == 1
    val gaze = Offset(sin(t * 0.9f + f.offset), 0.35f * sin(t * 0.6f + f.offset * 2)) * (r * 0.07f)
    for ((x, y, e) in spots) {
        val o = at(x, y); val er = e * r
        if (shut) { drawLine(color, o - Offset(er, 0f), o + Offset(er, 0f), r * 0.06f, StrokeCap.Round); continue }
        drawCircle(Color.White, er, o); drawCircle(color, er * 0.60f, o + gaze); drawCircle(pit, er * (if (f.mood == 3 && !angry) 0.22f else 0.36f), o + gaze); drawCircle(Color.White, er * 0.15f, o + gaze + Offset(-er * 0.2f, -er * 0.22f))
        if (sleepy) drawArc(lerp(color, pit, 0.35f), 180f, 180f, true, o - Offset(er * 1.06f, er * 1.06f), Size(er * 2.12f, er * 2.12f))
        if (angry) { val s = if (x < -0.01f) 1f else if (x > 0.01f) -1f else 0f
            // The lid stays inside the hole
            clipPath(mouthful) { drawPath(Path().apply { val a = o + Offset(-er * 1.25f, er * (-0.85f - 0.42f * s)); val b = o + Offset(er * 1.25f, er * (-0.85f + 0.42f * s)); moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(b.x, b.y - er * 0.95f); lineTo(a.x, a.y - er * 0.95f); close() }, skin) }
            drawLine(color, o + Offset(-er * 1.2f, er * (-0.80f - 0.42f * s)), o + Offset(er * 1.2f, er * (-0.80f + 0.42f * s)), r * 0.085f, StrokeCap.Round) }
    }
    // Holding on to the edge
    if (rank >= 1) for (s in listOf(-1f, 1f)) for (i in 0..2) { val x = s * (0.80f + 0.14f * i); val y = 0.62f - 0.19f * i; drawLine(pit, at(x, y), at(x + s * 0.05f, y + 0.24f), r * 0.19f, StrokeCap.Round); drawLine(lerp(color, Color.White, 0.18f), at(x, y), at(x + s * 0.05f, y + 0.24f), r * 0.13f, StrokeCap.Round) }

    if (boss) {
        val bob = 0.03f * sin(t * 2.4f)
        val crown = Path().apply { val y = -0.86f + bob; listOf(-0.52f to y, -0.62f to y - 0.58f, -0.28f to y - 0.30f, 0f to y - 0.70f, 0.28f to y - 0.30f, 0.62f to y - 0.58f, 0.52f to y).forEachIndexed { i, (x, yy) -> val o = at(x, yy); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
        drawPath(crown, pit, style = Stroke(r * 0.14f, join = StrokeJoin.Round)); drawPath(crown, Paint.yellow); for ((x, y) in listOf(-0.62f to -1.44f, 0f to -1.56f, 0.62f to -1.44f)) drawCircle(Color(0xFFFF5A36), r * 0.08f, at(x, y + bob))
    } else if (rank <= 1 && f.cone) rotate(-14f, at(0f, -0.8f)) {
        val cone = Path().apply { for ((i, q) in listOf(-0.26f to -0.82f, -0.05f to -1.42f, 0.05f to -1.42f, 0.26f to -0.82f).withIndex()) { val o = at(q.first, q.second); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
        drawPath(cone, Color(0xFFFF7A2F)); clipPath(cone) { drawRect(Color.White, at(-0.4f, -1.18f), Size(r * 0.8f, r * 0.15f)) }; drawLine(Color(0xFFE05A14), at(-0.36f, -0.80f), at(0.36f, -0.80f), r * 0.11f, StrokeCap.Round)
    }
}

/** The one that lies across the road in a police cap. */
fun DrawScope.bump(t: Float, tile: Boolean = true) {
    val w = size.width; val h = size.height; val m = size.minDimension
    if (tile) drawRect(Brush.radialGradient(listOf(Color(0xFF3B6FD6), Color(0xFF1B2766)), Offset(w / 2, h * 0.6f), size.maxDimension * 0.75f))
    val breath = h * 0.012f * sin(t * 1.8f)
    val hump = Path().apply { moveTo(w * 0.06f, h * 0.80f); cubicTo(w * 0.28f, h * 0.80f, w * 0.24f, h * 0.42f - breath, w * 0.5f, h * 0.42f - breath); cubicTo(w * 0.76f, h * 0.42f - breath, w * 0.72f, h * 0.80f, w * 0.94f, h * 0.80f); close() }
    drawPath(hump, pit, style = Stroke(m * 0.05f, join = StrokeJoin.Round))
    clipPath(hump) { drawRect(pit); for (i in 0..7) drawLine(Paint.yellow, Offset(w * (-0.05f + 0.16f * i), h * 0.86f), Offset(w * (0.09f + 0.16f * i), h * 0.36f), w * 0.07f) }
    val shut = t % 4.3f < 0.14f
    for (s in listOf(-1, 1)) { val o = Offset(w * (0.5f + 0.10f * s), h * 0.55f - breath); if (shut) { drawCircle(pit, m * 0.07f, o); drawLine(Color.White, o - Offset(m * 0.05f, 0f), o + Offset(m * 0.05f, 0f), m * 0.02f, StrokeCap.Round) } else { drawCircle(pit, m * 0.085f, o); drawCircle(Color.White, m * 0.07f, o); drawCircle(pit, m * 0.032f, o + Offset(m * 0.018f * sin(t * 0.8f), m * 0.012f)) } }
    val y = h * 0.42f - breath; val cap = Color(0xFF23407F)
    drawRoundRect(pit, Offset(w * 0.32f, y - m * 0.035f), Size(w * 0.36f, m * 0.075f), CornerRadius(m * 0.03f))
    val top = Path().apply { moveTo(w * 0.33f, y - m * 0.02f); cubicTo(w * 0.22f, y - m * 0.22f, w * 0.40f, y - m * 0.24f, w * 0.5f, y - m * 0.24f); cubicTo(w * 0.60f, y - m * 0.24f, w * 0.78f, y - m * 0.22f, w * 0.67f, y - m * 0.02f); close() }
    drawPath(top, cap); drawPath(top, pit, style = Stroke(m * 0.022f, join = StrokeJoin.Round)); star(Offset(w * 0.5f, y - m * 0.12f), m * 0.055f, Paint.yellow)
}

fun DrawScope.star(c: Offset, r: Float, color: Color, edge: Color? = null) {
    val p = Path().apply { for (i in 0 until 10) { val a = -PI / 2 + PI * i / 5; val k = if (i % 2 == 0) r else r * 0.50f; val o = Offset(c.x + (cos(a) * k).toFloat(), c.y + (sin(a) * k).toFloat()); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
    if (edge != null) drawPath(p, edge, style = Stroke(r * 0.42f, join = StrokeJoin.Round))
    drawPath(p, color); drawPath(p, color, style = Stroke(r * 0.12f, join = StrokeJoin.Round))
}

/** A portrait. With a [clock] it is alive. */
@Composable
fun Monster(seed: Long, rarity: Rarity, modifier: Modifier = Modifier, clock: State<Float>? = null, boss: Boolean = false, bump: Boolean = false) {
    val face = remember(seed) { Face(seed) }
    Canvas(modifier.clip(RoundedCornerShape(18))) { monster(face, rarity, clock?.value ?: 1f, boss = boss, bump = bump) }
}

@Composable
fun BumpSign(modifier: Modifier = Modifier, clock: State<Float>? = null) = Canvas(modifier.clip(RoundedCornerShape(18))) { bump(clock?.value ?: 1f) }
