package rs.rupometar.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Signpost
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import rs.rupometar.app.R
import rs.rupometar.app.app
import rs.rupometar.app.data.WeekReport
import rs.rupometar.app.ride.RideService
import rs.rupometar.core.Levels
import rs.rupometar.core.Mission
import rs.rupometar.core.Rarity
import rs.rupometar.core.Roughness
import rs.rupometar.core.VehicleType

fun Context.mayLocate() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Asks for what a ride needs, then starts it. Notifications are asked for but not needed. */
@Composable
fun rememberStarter(): () -> Unit {
    val context = LocalContext.current
    var explain by remember { mutableStateOf(false) }
    var gps by remember { mutableStateOf(false) }
    fun go() {
        if (!context.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)) { gps = true; return }
        RideService.start(context, context.app.prefs.now.vehicle)
    }
    var asked by remember { mutableLongStateOf(0L) }
    var blocked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // Refused for good, Android answers at once without asking anybody. After a quick "no" by hand it would still want an explanation shown.
        val mayAskAgain = (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) == true
        blocked = !context.mayLocate() && !mayAskAgain && SystemClock.elapsedRealtime() - asked < 1200
        if (context.mayLocate()) go() else explain = true
    }
    if (explain) {
        AlertDialog({ explain = false }, title = { Text(stringResource(R.string.permission_title)) }, text = { Text(stringResource(R.string.permission_text)) },
            confirmButton = {
                TextButton({
                    explain = false
                    if (blocked) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    else {
                        asked = SystemClock.elapsedRealtime()
                        ask.launch(listOfNotNull(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 }).toTypedArray())
                    }
                }) { Text(stringResource(if (blocked) R.string.permission_settings else R.string.permission_allow)) }
            }, dismissButton = { TextButton({ explain = false }) { Text(stringResource(R.string.cancel)) } })
    }
    if (gps) AlertDialog({ gps = false }, title = { Text(stringResource(R.string.gps_off)) },
        confirmButton = { TextButton({ gps = false; context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text(stringResource(R.string.gps_on)) } },
        dismissButton = { TextButton({ gps = false }) { Text(stringResource(R.string.cancel)) } })
    return { if (context.mayLocate()) go() else explain = true }
}

@Composable
fun HomeScreen(openSettings: () -> Unit) {
    val context = LocalContext.current; val app = context.app
    val prefs by app.prefs.state.collectAsStateWithLifecycle()
    val vehicles by app.repo.dao.vehicles().collectAsStateWithLifecycle(emptyList())
    val points by app.repo.points.collectAsStateWithLifecycle(0)
    val rides by app.repo.dao.rides().collectAsStateWithLifecycle(emptyList())
    val done by app.repo.dao.missions().collectAsStateWithLifecycle(emptyList())
    val recovered by app.recovered.collectAsStateWithLifecycle()
    // Counted again whenever a ride or a mission is added
    val week by produceState<WeekReport?>(null, rides.size, done.size, points) { value = app.repo.week() }
    val start = rememberStarter(); val clock = rememberClock(); val bar = WindowInsets.statusBars.getTop(LocalDensity.current)

    val scroll = rememberScrollState()
    // What goes under the clock of the phone fades away
    Column(Modifier.fillMaxSize().drawWithContent { drawContent(); drawRect(Paint.ink.copy(alpha = 0.92f * (scroll.value / 300f).coerceAtMost(1f)), size = Size(size.width, bar.toFloat())) }.verticalScroll(scroll)) {
        Box(Modifier.fillMaxWidth().height(480.dp)) {
            RoadScene(vehicles.find { it.id == prefs.vehicle }?.type ?: VehicleType.CAR, Modifier.fillMaxWidth().height(424.dp), clock)
            Hud(points, openSettings, Modifier.statusBarsPadding().padding(12.dp))
            GameButton(stringResource(R.string.start), start, Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp).fillMaxWidth().graphicsLayer { val k = breathe(clock.value); scaleX = k; scaleY = k }, big = true, icon = Icons.Filled.PlayArrow)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.start_hint), Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (vehicles.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (v in vehicles) FilterChip(v.id == prefs.vehicle, { app.prefs.set { it.copy(vehicle = v.id) } }, { Text(v.name) })
            }

            if (recovered > 0 && !prefs.batteryTipSeen) Panel {
                Text(stringResource(R.string.recovered_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.recovered_text), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 4.dp)) {
                    TextButton({ context.openBattery() }) { Text(stringResource(R.string.battery_open)) }
                    TextButton({ app.prefs.set { it.copy(batteryTipSeen = true) } }) { Text(stringResource(R.string.close)) }
                }
            }

            week?.let { w ->
                Heading(stringResource(R.string.missions))
                for ((m, p) in w.missions) MissionRow(m, p.toFloat())
                Heading(stringResource(R.string.week_report))
                if (w.stats.rides == 0) Panel { Text(stringResource(R.string.week_none), style = MaterialTheme.typography.bodyMedium) }
                else {
                    fun noun(s: String) = s.substringAfter(' ')
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Tile(Icons.Filled.Flag, Paint.yellow, "${w.stats.rides}", noun(pluralStringResource(R.plurals.rides, w.stats.rides, w.stats.rides)))
                        Tile(Icons.Filled.Route, Paint.green, decimal(w.stats.km), stringResource(R.string.unit_km_plain))
                        Tile(Icons.Filled.Warning, Paint.of(Rarity.CRATER), "${w.potholes}", noun(pluralStringResource(R.plurals.holes, w.potholes, w.potholes)))
                    }
                    w.worst?.let {
                        Panel {
                            Text(stringResource(R.string.worst_of_week), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Box(Modifier.weight(1f)) { Plate(it.street, it.place) }; GradeChip(Roughness.index(it.roughness, 1.0), word = false) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Level, name and points, over the sky. */
@Composable
private fun Hud(points: Int, openSettings: () -> Unit, modifier: Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val level = Levels.of(points)
    Row(Modifier.weight(1f).slab(Paint.ink.copy(alpha = 0.88f), 22.dp, 4.dp, Paint.pit).padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LevelSign(level, Modifier.size(58.dp), stringResource(R.string.level, level))
        Column(Modifier.weight(1f)) {
            Text(stringArrayResource(R.array.levels)[level - 1], style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            XpBar(Levels.progress(points), if (level < Levels.COUNT) stringResource(R.string.xp, Levels.need(level + 1) - points, level + 1) else stringResource(R.string.xp_max, points), Modifier.fillMaxWidth().padding(top = 3.dp))
        }
    }
    IconButton(openSettings, Modifier.size(52.dp).slab(Paint.ink.copy(alpha = 0.88f), 18.dp, 4.dp, Paint.pit).padding(bottom = 4.dp)) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
}

private val Mission.icon get() = when (this) {
    Mission.NEW_ROAD -> Icons.Filled.Explore; Mission.KILOMETRES -> Icons.Filled.Route; Mission.FULL_CUP -> Icons.Filled.LocalCafe; Mission.HANDS_OFF -> Icons.Filled.DoNotTouch
    Mission.CALM -> Icons.Filled.SelfImprovement; Mission.NEW_STREETS -> Icons.Filled.Signpost; Mission.REMEASURE -> Icons.Filled.Refresh
}
private val Mission.color get() = when (this) {
    Mission.NEW_ROAD, Mission.NEW_STREETS -> Color(0xFF4D94FF); Mission.KILOMETRES -> Color(0xFF2FD3AE); Mission.FULL_CUP -> Color(0xFFE0A56B); Mission.HANDS_OFF, Mission.REMEASURE -> Color(0xFFBE62FF); Mission.CALM -> Color(0xFFFF7A9C)
}

@Composable
private fun MissionRow(m: Mission, progress: Float) = Panel {
    val done = progress >= 1f
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Badge(if (done) Icons.Filled.Check else m.icon, if (done) Paint.green else m.color)
        Column(Modifier.weight(1f)) {
            Text(stringResource(m.word, m.target), style = MaterialTheme.typography.titleSmall)
            ThickBar(progress, Modifier.padding(top = 6.dp), if (done) Paint.green else m.color)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.mission_reward, m.reward), style = MaterialTheme.typography.titleMedium, color = if (done) Paint.green else Paint.yellow)
            Icon(Icons.Filled.Star, if (done) stringResource(R.string.mission_done) else null, Modifier.size(18.dp), tint = if (done) Paint.green else Paint.yellow)
        }
    }
}

fun Context.openBattery() {
    try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    catch (_: android.content.ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
}

/** During a ride. While moving there is nothing to read, nothing that moves but the coffee and nothing to press but the end: the city behind it stands still on purpose. */
@Composable
fun LiveScreen(live: RideService.Live, saving: Boolean, onStop: () -> Unit) {
    val s = live.state
    val driving = s.speed > 3
    Box(Modifier.fillMaxSize()) {
        RoadScene(null, Modifier.fillMaxSize(), rememberClock(running = false), holes = false)
        Box(Modifier.fillMaxSize().background(Paint.ink.copy(alpha = 0.80f)))
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            val (title, text) = when {
                saving -> R.string.live_saving to null
                !s.hasGps -> R.string.live_waiting to R.string.live_waiting_text
                driving -> R.string.live_drive to R.string.live_drive_text
                else -> R.string.live_standing to R.string.live_standing_text
            }
            Loud(stringResource(title), style = MaterialTheme.typography.displayMedium)
            if (text != null) Text(stringResource(text), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Cup(s.stats.coffee.toFloat(), if (saving) 0f else s.slosh.toFloat(), Modifier.padding(vertical = 18.dp).size(270.dp))
            Loud("${Math.round(s.stats.coffee * 100)}%", style = MaterialTheme.typography.displayLarge, color = Paint.yellow)
            Text(stringResource(R.string.coffee_left), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.heightIn(min = 64.dp).padding(top = 12.dp), contentAlignment = Alignment.Center) {
                if (s.handled && driving) Text(stringResource(R.string.live_handled), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                else if (!driving && s.stats.distanceM > 50) Text("${stringResource(R.string.unit_km, km(s.stats.distanceM))} • ${pluralStringResource(R.plurals.holes, s.stats.potholes, s.stats.potholes)}", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.weight(1f))
            GameButton(stringResource(R.string.finish), onStop, Modifier.fillMaxWidth(), Color(0xFFF7F3E8), enabled = !saving, big = true)
        }
    }
}
