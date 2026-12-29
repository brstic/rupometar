package rs.rupometar.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

/** The pieces that make it a game: things are thick, they can be pressed and they pop. */

fun Color.darker(k: Float = 0.32f) = lerp(this, Color.Black, k)

/** A thick plate with a darker edge below. */
fun Modifier.slab(color: Color, radius: Dp = 18.dp, depth: Dp = 4.dp, edge: Color = color.darker(), sunk: () -> Float = { 0f }) = drawBehind {
    val d = depth.toPx(); val r = CornerRadius(radius.toPx()); val down = d * sunk()
    drawRoundRect(edge, Offset(0f, d), Size(size.width, size.height - d), r)
    drawRoundRect(color, Offset(0f, down), Size(size.width, size.height - d), r)
    // Light from above
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), 0f, size.height * 0.5f), Offset(0f, down), Size(size.width, size.height - d), r)
}

@Composable
fun GameButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Paint.yellow, on: Color = Paint.asphalt, enabled: Boolean = true, icon: ImageVector? = null, big: Boolean = false) {
    val touch = remember { MutableInteractionSource() }; val pressed by touch.collectIsPressedAsState(); val haptic = LocalHapticFeedback.current
    val sunk by animateFloatAsState(if (pressed || !enabled) 1f else 0f, tween(70), label = "press")
    val depth = if (big) 9.dp else 6.dp
    Row(
        modifier.defaultMinSize(minHeight = if (big) 82.dp else 58.dp).slab(if (enabled) color else color.darker(0.4f), if (big) 26.dp else 18.dp, depth) { sunk }
            .clickable(touch, null, enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }
            .padding(start = 18.dp, end = 18.dp, bottom = depth).graphicsLayer { translationY = depth.toPx() * sunk },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(if (big) 34.dp else 22.dp), tint = on)
        Text(text, style = if (big) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium, color = on, textAlign = TextAlign.Center)
    }
}

/** Letters with a hard shadow, for the big words. */
@Composable
fun Loud(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.headlineLarge, color: Color = Color.White, align: TextAlign = TextAlign.Center, lines: Int = 3) =
    Text(text, modifier, color, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis, style = style.copy(shadow = Shadow(Paint.pit, Offset(0f, style.fontSize.value * 0.17f), 0.1f)))

/** The sign for a road with priority, with the level on it. */
@Composable
fun LevelSign(level: Int, modifier: Modifier = Modifier, label: String = "$level") = Box(modifier.semantics(true) { contentDescription = label }, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
        val s = size.minDimension * 0.70f; val o = Offset((size.width - s) / 2, (size.height - s) / 2); val r = CornerRadius(s * 0.16f)
        rotate(45f) {
            drawRoundRect(Paint.pit, o + Offset(s * 0.05f, s * 0.05f), Size(s, s), r); drawRoundRect(Color.White, o, Size(s, s), r)
            val i = s * 0.12f; drawRoundRect(Paint.yellow, o + Offset(i, i), Size(s - 2 * i, s - 2 * i), CornerRadius(s * 0.08f))
        }
    }
    Text("$level", style = MaterialTheme.typography.headlineSmall, color = Paint.asphalt)
}

@Composable
fun XpBar(progress: Float, text: String, modifier: Modifier = Modifier) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(progress) { a.animateTo(progress.coerceIn(0f, 1f), tween(1100, easing = FastOutSlowInEasing)) }
    Box(modifier.height(20.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { thick(a.value, Paint.yellow) }
        Text(text, style = MaterialTheme.typography.labelSmall.copy(shadow = Shadow(Paint.pit, Offset(0f, 2f), 3f)), color = Color.White, maxLines = 1)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.thick(v: Float, color: Color) {
    val r = CornerRadius(size.height / 2); val b = size.height * 0.14f
    drawRoundRect(Paint.pit, cornerRadius = r)
    if (v > 0) {
        val w = maxOf(size.height, size.width * v) - 2 * b; val h = size.height - 2 * b
        drawRoundRect(color.darker(0.22f), Offset(b, b), Size(w, h), r); drawRoundRect(color, Offset(b, b), Size(w, h * 0.72f), r)
        if (w > h) drawRoundRect(Color.White.copy(alpha = 0.45f), Offset(b + h * 0.4f, b + h * 0.16f), Size(w - h * 0.8f, h * 0.16f), r)
    }
}

@Composable
fun ThickBar(progress: Float, modifier: Modifier = Modifier, color: Color = Paint.yellow, height: Dp = 16.dp) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(progress) { a.animateTo(progress.coerceIn(0f, 1f), tween(800, easing = FastOutSlowInEasing)) }
    Canvas(modifier.fillMaxWidth().height(height)) { thick(a.value, color) }
}

/** Three stars that land one after the other. The one in the middle is bigger. */
@Composable
fun Stars(n: Int, label: String, modifier: Modifier = Modifier, size: Dp = 64.dp, landing: Boolean = true) = Row(modifier.semantics(true) { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(size * 0.02f), verticalAlignment = Alignment.Bottom) {
    for (i in 0..2) {
        val pop = remember(n) { Animatable(if (landing) 0f else 1f) }
        LaunchedEffect(n) { if (landing) { delay(500L + 330L * i); pop.animateTo(1f, spring(0.38f, Spring.StiffnessMediumLow)) } }
        Canvas(Modifier.size(if (i == 1) size * 1.22f else size).padding(bottom = if (i == 1) size * 0.16f else 0.dp)) {
            val r = this.size.minDimension * 0.40f
            star(center, r, Color(0xFF343F73), Paint.pit)
            if (i < n) rotate((1 - pop.value) * -120f) { val k = pop.value.coerceAtLeast(0f); if (k > 0.02f) { star(center, r * k, Paint.yellow, Color(0xFF8A5200)); star(center + Offset(-r * 0.05f, -r * 0.09f), r * 0.60f * k, Color(0xFFFFE27A)) } }
        }
    }
}

/** Small stars for how rare a hole is, 1..5. */
@Composable
fun RarityStars(n: Int, color: Color, modifier: Modifier = Modifier, size: Dp = 12.dp) = Canvas(modifier.size(size * 5.4f, size)) {
    val r = this.size.height * 0.46f
    for (i in 0..4) star(Offset(r + i * this.size.height * 1.08f, center.y + r * 0.06f), r, if (i < n) color else Color.White.copy(alpha = 0.14f))
}

/** Falls once over everything below it. */
@Composable
fun Confetti(modifier: Modifier = Modifier) {
    val fall = remember { Animatable(0f) }
    val bits = remember { val r = Random(3); List(90) { FloatArray(6) { r.nextFloat() } } }
    LaunchedEffect(Unit) { delay(1300); fall.animateTo(1f, tween(3200)) }
    val colors = listOf(Paint.yellow, Color(0xFFFF5A36), Color(0xFF2FC6A0), Color(0xFF4D8DFF), Color(0xFFB65CFF), Color.White)
    Canvas(modifier) {
        val v = fall.value; if (v <= 0f || v >= 1f) return@Canvas
        bits.forEachIndexed { i, b ->
            val t = v * (1.1f + b[2] * 0.7f) - b[3] * 0.25f; if (t < 0) return@forEachIndexed
            val x = size.width * b[0] + sin(t * 9 + b[4] * 6) * 22.dp.toPx(); val y = size.height * (-0.06f + 1.15f * t)
            val w = (6 + 6 * b[1]).dp.toPx(); val flip = kotlin.math.abs(sin(t * 14 + b[5] * 6))
            rotate(t * 500 * (b[5] - 0.5f), Offset(x, y)) { drawRect(colors[i % colors.size].copy(alpha = (1f - v).coerceIn(0f, 0.35f) / 0.35f), Offset(x - w / 2, y - w * flip / 2), Size(w, w * 0.6f * flip + 1f)) }
        }
    }
}

/** Counts up to the number, because points should be felt. */
@Composable
fun CountUp(to: Int, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.displayMedium, color: Color = Paint.yellow, wait: Int = 1500) {
    val a = remember(to) { Animatable(0f) }
    LaunchedEffect(to) { delay(wait.toLong()); a.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    Loud("+${(to * a.value).toInt()}", modifier.semantics(true) { contentDescription = "+$to" }, style, color)
}

/** A street plate, blue with white letters like on the houses of Belgrade. */
@Composable
fun Plate(street: String, place: String?, modifier: Modifier = Modifier) = Column(
    modifier.slab(Paint.plate, 9.dp, 3.dp).padding(bottom = 3.dp).padding(3.dp).border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(7.dp)).padding(horizontal = 11.dp, vertical = 7.dp),
) {
    Text(street, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (place != null) Text(place, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
}

@Composable
fun Medal(rank: Int, modifier: Modifier = Modifier) {
    val c = when (rank) { 1 -> Color(0xFFFFC21A); 2 -> Color(0xFFC9D0E6); 3 -> Color(0xFFE08A4A); else -> null }
    Box(modifier.size(36.dp).then(if (c != null) Modifier.slab(c, 18.dp, 3.dp).padding(bottom = 3.dp) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)), contentAlignment = Alignment.Center) {
        Text("$rank", style = MaterialTheme.typography.titleSmall, color = if (c != null) Paint.asphalt else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A round badge with an icon. */
@Composable
fun Badge(icon: ImageVector, color: Color, modifier: Modifier = Modifier, on: Color = Paint.asphalt, size: Dp = 46.dp) =
    Box(modifier.size(size).slab(color, 14.dp, 4.dp).padding(bottom = 4.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.56f), tint = on) }

/** A number that matters with what it counts. */
@Composable
fun RowScope.Tile(icon: ImageVector, color: Color, value: String, label: String) = Column(
    Modifier.weight(1f).slab(MaterialTheme.colorScheme.surfaceContainer, 18.dp, 4.dp, Paint.pit).padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(26.dp), tint = color)
    Text(value, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

class TabItem(val route: String, val title: String, val icon: ImageVector, val color: Color)

/** The tab that is open jumps out of the bar. */
@Composable
fun TabBar(items: List<TabItem>, at: String?, go: (String) -> Unit) = Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
    Box(Modifier.fillMaxWidth().height(3.dp).background(Paint.pit))
    Row(Modifier.fillMaxWidth().navigationBarsPadding().height(74.dp).padding(horizontal = 6.dp)) {
        for (t in items) {
            val on = at == t.route
            val up by animateFloatAsState(if (on) 1f else 0f, spring(0.5f, Spring.StiffnessMedium), label = "tab")
            Column(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.Tab) { go(t.route) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.graphicsLayer { translationY = -5.dp.toPx() * up; val s = 1f + 0.10f * up; scaleX = s; scaleY = s }.size(44.dp, 36.dp).then(if (on) Modifier.slab(t.color, 13.dp, 4.dp).padding(bottom = 4.dp) else Modifier), contentAlignment = Alignment.Center) {
                    Icon(t.icon, null, Modifier.size(24.dp), tint = if (on) Paint.asphalt else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(t.title, style = MaterialTheme.typography.labelSmall, color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** A slow breath for the one thing to press. */
fun breathe(t: Float) = 1f + 0.018f * sin(t * 2 * PI / 1.6).toFloat()
