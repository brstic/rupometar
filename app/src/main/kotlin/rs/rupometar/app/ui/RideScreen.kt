package rs.rupometar.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rs.rupometar.app.R
import rs.rupometar.app.app
import rs.rupometar.app.data.Hole
import rs.rupometar.app.data.Ride
import rs.rupometar.app.data.RideStatus
import rs.rupometar.app.data.RoadRow
import rs.rupometar.app.data.index
import rs.rupometar.core.Export
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.Levels
import rs.rupometar.core.LogPoint
import rs.rupometar.core.Roughness
import rs.rupometar.core.Stars

/** The rewards of a ride: how much coffee arrived, what the road was like and which holes were caught. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RideScreen(id: Long, back: () -> Unit, openHole: (Long) -> Unit, say: (String) -> Unit) {
    val context = LocalContext.current; val repo = context.app.repo
    val ride by repo.dao.rideFlow(id).collectAsStateWithLifecycle(null)
    val pieces by repo.dao.piecesFlow(id).collectAsStateWithLifecycle(emptyList())
    val vehicles by repo.dao.vehicles().collectAsStateWithLifecycle(emptyList())
    val holes by repo.dao.holes().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val r = ride
    val vehicle = vehicles.find { it.id == r?.vehicleId }
    val gain = vehicle?.gain ?: 1.0
    val hits by produceState(emptyList<Long>(), pieces, holes) { value = repo.dao.hits(id).mapNotNull { it.holeId } }
    val caught = remember(hits, holes) { val set = hits.toSet(); holes.filter { it.id in set } }

    Scaffold(topBar = {
        TopAppBar({ Column { Text(r?.let { dayTime(it.startMs) } ?: "", style = MaterialTheme.typography.titleMedium); Text(vehicle?.name ?: "", style = MaterialTheme.typography.bodySmall) } },
            navigationIcon = { IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            actions = {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(menu, { menu = false }) {
                    fun item(f: suspend () -> Unit): () -> Unit = { menu = false; scope.launch { busy = true; try { f() } finally { busy = false } } }
                    DropdownMenuItem({ Text(stringResource(R.string.export_gpx)) }, item { context.export(r!!, true, caught) }, enabled = r != null)
                    DropdownMenuItem({ Text(stringResource(R.string.export_csv)) }, item { context.export(r!!, false, caught) }, enabled = r != null)
                    if (r?.raw != null) {
                        DropdownMenuItem({ Text(stringResource(R.string.export_raw)) }, item { say(if (context.saveToDownloads(repo.rawFile(r.raw))) context.getString(R.string.raw_saved, r.raw) else context.getString(R.string.raw_not_saved)) })
                        DropdownMenuItem({ Text(stringResource(R.string.remeasure)) }, item { say(context.getString(if (repo.remeasure(id)) R.string.remeasured else R.string.remeasure_failed)) }, enabled = !busy)
                    }
                    DropdownMenuItem({ Text(stringResource(R.string.ride_delete), color = MaterialTheme.colorScheme.error) }, { menu = false; deleting = true })
                }
            })
    }) { inside ->
        if (r == null) return@Scaffold
        val index = r.index(gain)
        val clock = rememberClock(); val stars = Stars.of(r.stats.coffee)
        val total by repo.points.collectAsStateWithLifecycle(null); val latest by repo.dao.rides().collectAsStateWithLifecycle(emptyList())
        Box(Modifier.padding(inside).fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (r.status == RideStatus.INTERRUPTED) Text(stringResource(R.string.ride_interrupted), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            // The coffee, the stars and the points, one after the other
            Column(
                Modifier.fillMaxWidth().slab(Color(0xFF2B3A86), 26.dp, 6.dp, Paint.pit).clip(RoundedCornerShape(26.dp)).drawBehind { rays(Offset(size.width / 2, size.height * 0.42f), Color.White.copy(alpha = if (stars == 3) 0.10f else 0.05f), clock.value) }.padding(16.dp).padding(bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Stars(stars, stringResource(R.string.stars, stars))
                // Poured full and spilled in front of your eyes
                var level by remember { mutableFloatStateOf(1f) }; var slosh by remember { mutableFloatStateOf(0f) }
                LaunchedEffect(r.id) { slosh = 0.8f; kotlinx.coroutines.delay(500); level = r.stats.coffee.toFloat(); kotlinx.coroutines.delay(1200); slosh = 0f }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Cup(level, slosh, Modifier.size(150.dp))
                    Column {
                        Loud("${Math.round(r.stats.coffee * 100)}%", style = MaterialTheme.typography.displayLarge, color = Paint.yellow)
                        Text(stringResource(R.string.coffee_left), style = MaterialTheme.typography.titleSmall)
                        if (index != null) GradeChip(index, Modifier.padding(top = 8.dp))
                    }
                }
                Loud(stringResource(when (stars) { 3 -> R.string.result_3; 2 -> R.string.result_2; else -> R.string.result_1 }), Modifier.padding(top = 4.dp))
                CountUp(r.points.total)
                Text(stringResource(R.string.ride_points), style = MaterialTheme.typography.labelMedium)
            }

            // Only the newest ride can say it: the older ones are long past their level
            val now = total
            if (now != null && latest.firstOrNull()?.id == r.id && Levels.of(now) > Levels.of(now - r.points.total)) Row(
                Modifier.fillMaxWidth().slab(Paint.yellow, 20.dp, 5.dp).padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LevelSign(Levels.of(now), Modifier.size(66.dp))
                Column { Text(stringResource(R.string.level_up), style = MaterialTheme.typography.titleSmall, color = Paint.asphalt); Text(stringArrayResource(R.array.levels)[Levels.of(now) - 1], style = MaterialTheme.typography.headlineMedium, color = Paint.asphalt) }
            }

            Column(Modifier.padding(top = 4.dp)) {
                val n = r.stats.potholes
                Loud(if (n == 0) stringResource(R.string.ride_no_holes) else stringResource(R.string.ride_holes, pluralStringResource(R.plurals.holes, n, n)), align = TextAlign.Start)
                if (n > 0) Text(stringResource(R.string.ride_strongest, decimal(r.stats.maxHitG)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (index == null) Text(stringResource(R.string.ride_no_grade), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (caught.isNotEmpty()) LazyRow(Modifier.layout { m, c -> val out = 32.dp.roundToPx(); val p = m.measure(c.copy(maxWidth = c.maxWidth + out)); layout(c.maxWidth, p.height) { p.place(-out / 2, 0) } }, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(caught.sortedWith(compareBy<Hole> { it.kind == HitKind.SPEED_BUMP }.thenByDescending { it.severity }), key = { it.id }) { h -> HoleCard(h, false, clock, Modifier.width(158.dp)) { openHole(h.id) } }
            }
            GameButton(stringResource(R.string.share_card), { scope.launch { context.shareCard(r, gain, pieces, caught) } }, Modifier.fillMaxWidth(), icon = Icons.Default.Share)

            if (pieces.isNotEmpty()) {
                val data by produceState(MapData(), pieces, caught, gain) {
                    value = withContext(Dispatchers.Default) {
                        MapData(MapDataMaker.roads(pieces.map { RoadRow(it.path, it.id, it.roughness * gain) }), MapDataMaker.holes(caught), bounds = pieces.map { it.mid })
                    }
                }
                RoadMap(data, Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp)), still = true, onHole = openHole)
                Panel {
                    Text(stringResource(R.string.ride_shake), style = MaterialTheme.typography.titleMedium)
                    ShakeStrip(pieces.map { Roughness.index(it.roughness, gain) }, Modifier.fillMaxWidth().padding(top = 10.dp).height(72.dp))
                }
            }

            Panel { Facts(context.facts(r)) }

            Panel {
                val p = r.points
                Row { Text(stringResource(R.string.ride_points), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text("+${p.total}", style = MaterialTheme.typography.titleLarge, color = Paint.yellow) }
                for ((l, v) in listOf(R.string.points_new to p.newRoad, R.string.points_km to p.distance, R.string.points_coffee to p.coffee, R.string.points_hands to p.handsOff)) if (v > 0)
                    Row(Modifier.padding(top = 6.dp)) { Text(stringResource(l), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text("+$v", style = MaterialTheme.typography.titleSmall) }
            }
            Box(Modifier.height(24.dp))
        }
        if (stars == 3) Confetti(Modifier.fillMaxSize())
        }
    }
    if (deleting) AlertDialog({ deleting = false }, title = { Text(stringResource(R.string.ride_delete)) }, text = { Text(stringResource(R.string.ride_delete_ask)) },
        confirmButton = { TextButton({ deleting = false; context.app.scope.launch { repo.deleteRide(id) }; back() }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.cancel)) } })
}

private fun Context.facts(r: Ride): List<Pair<String, String>> = buildList {
    val s = r.stats
    add(getString(R.string.distance) to getString(R.string.unit_km, km(s.distanceM)))
    add(getString(R.string.moving) to time(s.movingS))
    add(getString(R.string.average) to getString(R.string.unit_kmh, kmh(s.averageSpeed)))
    add(getString(R.string.fastest) to getString(R.string.unit_kmh, kmh(s.maxSpeed)))
    add(getString(R.string.ascent) to getString(R.string.unit_m, Math.round(s.ascentM).toString()))
    add(getString(R.string.side_force) to getString(R.string.unit_g, decimal(s.maxHorizontalG, 2)))
    if (r.type.leans) add(getString(R.string.lean) to getString(R.string.unit_deg, Math.round(s.maxLeanLeft).toInt(), Math.round(s.maxLeanRight).toInt()))
    add(getString(R.string.brakes) to "${s.brakes}")
    add(getString(R.string.corners) to "${s.corners}")
    add(getString(R.string.speed_bumps) to "${s.speedBumps}")
}

private suspend fun Context.export(r: Ride, gpx: Boolean, holes: List<Hole>) = withContext(Dispatchers.IO) {
    val points = app.repo.dao.track(r.id).map { LogPoint(it.timeMs, it.lat, it.lon, it.altitude ?: Double.NaN, it.speed, it.lean) }
    val name = "rupometar-" + java.time.Instant.ofEpochMilli(r.startMs).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))
    if (gpx) shareFile("$name.gpx", "application/gpx+xml") { f -> f.bufferedWriter().use { Export.gpx("Rupometar ${dayTime(r.startMs)}", points, holes.map { h -> LatLon(h.lat, h.lon) to holeName(h) }, it) } }
    else shareFile("$name.csv", "text/csv") { f -> f.bufferedWriter().use { Export.csv(points, it) } }
}
