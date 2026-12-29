package rs.rupometar.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import rs.rupometar.core.Grade
import kotlin.math.PI
import kotlin.math.sin

/** The cup of coffee, the hero of the whole app. [level] is what is left, [slosh] how wild the surface is, 0..1. */
@Composable
fun Cup(level: Float, slosh: Float, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(level.coerceIn(0f, 1f), tween(900), label = "level")
    val wild by animateFloatAsState(slosh.coerceIn(0f, 1f), tween(250), label = "slosh")
    // A still cup needs no animation, and then nothing redraws
    val phase = if (wild > 0.01f) rememberInfiniteTransition(label = "wave").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "phase").value else 0f
    val glass = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) { cup(shown, wild, phase, glass) }
}

/** Also used by the card for sharing, so it is plain drawing. */
fun DrawScope.cup(level: Float, wild: Float, phase: Float, glass: Color, solid: Boolean = false) {
    val w = size.minDimension; val ox = (size.width - w) / 2; val oy = (size.height - w) / 2
    fun p(x: Float, y: Float) = Offset(ox + x * w, oy + y * w)
    val swing = sin(phase * 2 * PI).toFloat()
    rotate(swing * wild * 4f, p(0.45f, 0.9f)) {
        val body = Path().apply {
            moveTo(p(0.12f, 0.2f)); lineTo(p(0.78f, 0.2f)); lineTo(p(0.72f, 0.78f))
            quadraticTo(p(0.71f, 0.88f), p(0.6f, 0.88f)); lineTo(p(0.3f, 0.88f)); quadraticTo(p(0.19f, 0.88f), p(0.18f, 0.78f)); close()
        }
        drawPath(body, if (solid) Color(0xFF6E7BA8) else glass.copy(alpha = 0.12f))
        clipPath(body) {
            val top = 0.86f - level * 0.6f
            val tilt = swing * wild * 0.09f
            val ripple = 0.012f * wild
            val surface = Path().apply {
                moveTo(p(0.05f, top + tilt))
                for (i in 0..20) { val x = 0.05f + 0.8f * i / 20; lineTo(p(x, top + tilt * (1 - 2f * i / 20) + ripple * sin(i * 1.3 + phase * 4 * PI).toFloat())) }
                lineTo(p(0.85f, 1f)); lineTo(p(0.05f, 1f)); close()
            }
            if (level > 0.005f) {
                drawPath(surface, Paint.coffee)
                drawPath(surface, Paint.crema, style = Stroke(w * 0.035f))
            }
        }
        drawPath(body, glass, style = Stroke(w * 0.028f))
        val handle = Path().apply { moveTo(p(0.765f, 0.33f)); cubicTo(p(0.99f, 0.3f), p(0.97f, 0.68f), p(0.735f, 0.64f)) }
        drawPath(handle, glass, style = Stroke(w * 0.04f, cap = StrokeCap.Round))
    }
    if (wild > 0.35f && level > 0.02f) for (i in 0..2) {
        val t = (phase + i / 3f) % 1f
        drawCircle(Paint.coffee, w * 0.018f * (1.4f - t), p(0.1f + 0.34f * i + 0.06f * swing, 0.17f - 0.14f * sin(t * PI).toFloat()))
    }
}

private fun Path.moveTo(o: Offset) = moveTo(o.x, o.y)
private fun Path.lineTo(o: Offset) = lineTo(o.x, o.y)
private fun Path.quadraticTo(a: Offset, b: Offset) = quadraticTo(a.x, a.y, b.x, b.y)
private fun Path.cubicTo(a: Offset, b: Offset, c: Offset) = cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)

/** The index with its colour and word. Never the colour alone. */
@Composable
fun GradeChip(index: Int, modifier: Modifier = Modifier, word: Boolean = true) {
    val g = Grade.of(index); val name = stringResource(g.word)
    Row(modifier.slab(Paint.of(g), 9.dp, 3.dp).padding(start = 10.dp, end = 10.dp, top = 5.dp, bottom = 8.dp).semantics { contentDescription = "$index, $name" }, verticalAlignment = Alignment.CenterVertically) {
        Text("$index", style = MaterialTheme.typography.labelLarge, color = Paint.on(g))
        if (word) Text(name, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = Paint.on(g), maxLines = 1)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().slab(MaterialTheme.colorScheme.surfaceContainer, 18.dp, 4.dp, Paint.pit)
    Column((if (onClick != null) m.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick) else m).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 18.dp), content = content)
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.headlineSmall)

@Composable
fun Fact(label: String, value: String, modifier: Modifier = Modifier) = Column(modifier.padding(vertical = 6.dp)) {
    Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

@Composable
fun Facts(facts: List<Pair<String, String>>, columns: Int = 3) = Column {
    for (row in facts.chunked(columns)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((l, v) in row) Fact(l, v, Modifier.weight(1f))
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
fun Empty(title: String, text: String, modifier: Modifier = Modifier, art: @Composable () -> Unit) = Box(modifier, contentAlignment = Alignment.Center) {
    Column(Modifier.padding(32.dp).widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(180.dp)) { art() }
        Loud(title, style = MaterialTheme.typography.headlineMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Shaking along the ride, a column per piece of road. */
@Composable
fun ShakeStrip(indexes: List<Int>, modifier: Modifier = Modifier) {
    val base = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        if (indexes.isEmpty()) return@Canvas
        // Long rides have more pieces than the screen has pixels: join neighbours
        val slots = minOf(indexes.size, (size.width / 5.dp.toPx()).toInt().coerceAtLeast(1))
        val step = size.width / slots; val gap = if (step > 6) 1.5f else 0f
        for (i in 0 until slots) {
            val part = indexes.subList(i * indexes.size / slots, maxOf(i * indexes.size / slots + 1, (i + 1) * indexes.size / slots))
            val v = part.average().toInt(); val h = size.height * (0.06f + 0.94f * v / 100f)
            drawRoundRect(Paint.of(Grade.of(v)), Offset(i * step, size.height - h), Size(step - gap, h), CornerRadius((step - gap) * 0.3f))
        }
        drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    }
}
