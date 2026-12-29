package rs.rupometar.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import rs.rupometar.app.R
import rs.rupometar.core.Grade
import rs.rupometar.core.Rarity

/** A drive through the night: ink sky, the yellow of road works and coffee. The letters are those of road signs. */
object Paint {
    val ink = Color(0xFF141A3A)
    val pit = Color(0xFF0A0E22)
    val plate = Color(0xFF1D55B8)
    val green = Color(0xFF2BD07B)
    val asphalt = Color(0xFF1F2226)
    val yellow = Color(0xFFF6B800)
    val coffee = Color(0xFF6B4226)
    val crema = Color(0xFFC08A55)
    val paper = Color(0xFFF4F1EA)

    fun of(g: Grade): Color = when (g) {
        Grade.GLASS -> Color(0xFF2BD07B); Grade.FINE -> Color(0xFFA9DD3A); Grade.SHAKY -> Color(0xFFFFC21A); Grade.BAD -> Color(0xFFFF7A2F); Grade.MOON -> Color(0xFFF23A34)
    }
    /** Letters that can be read on the colour of the grade. */
    fun on(g: Grade): Color = if (g == Grade.MOON) Color.White else asphalt

    fun of(r: Rarity): Color = when (r) {
        Rarity.LITTLE -> Color(0xFFA6B4D8); Rarity.HOLE -> Color(0xFF2FD3AE); Rarity.BIG -> Color(0xFF4D94FF); Rarity.ABYSS -> Color(0xFFBE62FF); Rarity.CRATER -> Color(0xFFFF5530)
    }
}

@OptIn(ExperimentalTextApi::class)
private fun overpass(w: FontWeight) = Font(R.font.overpass, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))

private val Overpass = FontFamily(overpass(FontWeight.Normal), overpass(FontWeight.SemiBold), overpass(FontWeight.Bold), overpass(FontWeight.ExtraBold), overpass(FontWeight.Black))

private fun style(size: Int, line: Int, w: FontWeight) = TextStyle(fontFamily = Overpass, fontSize = size.sp, lineHeight = line.sp, fontWeight = w)

private val type = Typography(
    displayLarge = style(64, 66, FontWeight.Black), displayMedium = style(44, 48, FontWeight.Black), displaySmall = style(34, 38, FontWeight.ExtraBold),
    headlineLarge = style(30, 35, FontWeight.ExtraBold), headlineMedium = style(25, 30, FontWeight.ExtraBold), headlineSmall = style(21, 26, FontWeight.Bold),
    titleLarge = style(20, 25, FontWeight.Bold), titleMedium = style(17, 22, FontWeight.Bold), titleSmall = style(15, 20, FontWeight.Bold),
    bodyLarge = style(17, 25, FontWeight.Normal), bodyMedium = style(15, 22, FontWeight.Normal), bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(16, 20, FontWeight.Bold), labelMedium = style(13, 17, FontWeight.SemiBold), labelSmall = style(12, 15, FontWeight.SemiBold),
)

/** One look, day and night: a game has its own light, and in a car a dark screen blinds nobody. */
private val scheme = darkColorScheme(
    primary = Paint.yellow, onPrimary = Paint.asphalt, primaryContainer = Color(0xFF5A4300), onPrimaryContainer = Color(0xFFFFE08A),
    secondary = Paint.crema, onSecondary = Paint.asphalt, secondaryContainer = Paint.yellow, onSecondaryContainer = Paint.asphalt,
    background = Paint.ink, onBackground = Color(0xFFF7F3E8), surface = Paint.ink, onSurface = Color(0xFFF7F3E8), onSurfaceVariant = Color(0xFFB4BEE4),
    surfaceVariant = Color(0xFF2E3A70), surfaceContainerLowest = Paint.pit, surfaceContainerLow = Color(0xFF1B2349), surfaceContainer = Color(0xFF232D5C), surfaceContainerHigh = Color(0xFF2B366B), surfaceContainerHighest = Color(0xFF36427C),
    outline = Color(0xFF7480B4), outlineVariant = Color(0xFF3B4784), error = Color(0xFFFF8A73), onError = Paint.asphalt, inverseSurface = Color(0xFFF7F3E8), inverseOnSurface = Paint.asphalt, inversePrimary = Color(0xFF8A5200),
)

@Composable
fun RupometarTheme(content: @Composable () -> Unit) = MaterialTheme(scheme, typography = type, content = content)
