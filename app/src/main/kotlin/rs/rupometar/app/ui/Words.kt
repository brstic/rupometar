package rs.rupometar.app.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import rs.rupometar.app.R
import rs.rupometar.app.data.Hole
import rs.rupometar.core.Grade
import rs.rupometar.core.HitKind
import rs.rupometar.core.Mission
import rs.rupometar.core.Rarity
import rs.rupometar.core.Rupodex
import rs.rupometar.core.VehicleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Numbers, dates and names as the screens and the shared texts write them. */
@get:StringRes val Grade.word get() = when (this) {
    Grade.GLASS -> R.string.grade_glass; Grade.FINE -> R.string.grade_fine; Grade.SHAKY -> R.string.grade_shaky; Grade.BAD -> R.string.grade_bad; Grade.MOON -> R.string.grade_moon
}
@get:StringRes val Rarity.word get() = when (this) {
    Rarity.LITTLE -> R.string.rarity_little; Rarity.HOLE -> R.string.rarity_hole; Rarity.BIG -> R.string.rarity_big; Rarity.ABYSS -> R.string.rarity_abyss; Rarity.CRATER -> R.string.rarity_crater
}
@get:StringRes val VehicleType.word get() = when (this) {
    VehicleType.CAR -> R.string.type_car; VehicleType.MOTORCYCLE -> R.string.type_motorcycle; VehicleType.BICYCLE -> R.string.type_bicycle; VehicleType.BUS -> R.string.type_bus
}
@get:StringRes val Mission.word get() = when (this) {
    Mission.NEW_ROAD -> R.string.m_new_road; Mission.KILOMETRES -> R.string.m_kilometres; Mission.FULL_CUP -> R.string.m_full_cup; Mission.HANDS_OFF -> R.string.m_hands_off
    Mission.CALM -> R.string.m_calm; Mission.NEW_STREETS -> R.string.m_new_streets; Mission.REMEASURE -> R.string.m_remeasure
}

fun decimal(v: Double, digits: Int = 1): String = String.format(Locale.getDefault(), "%.${digits}f", v)
fun km(m: Double): String = decimal(m / 1000, if (m < 100_000) 1 else 0)
fun kmh(v: Double): String = (v * 3.6).roundToInt().toString()
fun Context.time(s: Double): String { val min = (s / 60).roundToInt(); return if (min < 60) getString(R.string.unit_minutes, min) else getString(R.string.unit_hours, min / 60, min % 60) }

private fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
fun day(ms: Long): String = at(ms).format(DateTimeFormatter.ofPattern("d. M. yyyy.", Locale.getDefault()))
fun dayTime(ms: Long): String = at(ms).format(DateTimeFormatter.ofPattern("EEE d. M. 'u' HH:mm", Locale.getDefault()))
fun Context.ago(ms: Long): String = DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString()
fun month(key: String): String = java.time.YearMonth.parse(key).format(DateTimeFormatter.ofPattern("LLL yy", Locale.getDefault()))

fun Context.holeName(h: Hole): String =
    if (h.kind == HitKind.SPEED_BUMP) getString(R.string.bump_name)
    else Rupodex.name(h.firstMs / 1000, resources.getStringArray(R.array.hole_first_words).toList(), resources.getStringArray(R.array.hole_second_words).toList())

fun Context.where(street: String?, place: String?): String = listOfNotNull(street, place).joinToString(", ").ifEmpty { getString(R.string.unknown_street) }

/** Puts a file where the chosen app may read it, and nothing else. */
fun Context.shareFile(name: String, mime: String, write: (File) -> Unit) {
    val dir = File(cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
    val file = File(dir, name).also(write)
    val uri: Uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(name, uri) }, null))
}

/** Into the phone's Downloads, where every file manager finds it. */
suspend fun Context.saveToDownloads(from: File): Boolean = withContext(Dispatchers.IO) {
    try {
        val to = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, from.name); put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream") }) ?: return@withContext false
        contentResolver.openOutputStream(to)?.use { out -> from.inputStream().use { it.copyTo(out) } } != null
    } catch (_: IOException) { false } catch (_: IllegalStateException) { false }
}

@Composable fun context(): Context = LocalContext.current
