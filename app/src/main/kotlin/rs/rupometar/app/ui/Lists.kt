package rs.rupometar.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import rs.rupometar.app.R
import rs.rupometar.app.app
import rs.rupometar.app.data.Hole
import rs.rupometar.app.data.ImportedMap
import rs.rupometar.app.data.Repo
import rs.rupometar.app.data.Ride
import rs.rupometar.app.data.StreetRow
import rs.rupometar.app.data.index
import rs.rupometar.core.Community
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.Polyline
import rs.rupometar.core.Rarity
import rs.rupometar.core.Roughness
import rs.rupometar.core.RouteRide
import rs.rupometar.core.Routes
import rs.rupometar.core.SharedMap
import rs.rupometar.core.Stars
import java.util.Locale

private suspend fun parse(maps: List<ImportedMap>) = withContext(Dispatchers.Default) { maps.mapNotNull { SharedMap.parse(it.json) } }

@SuppressLint("MissingPermission")
private fun Context.lastPlace(): LatLon? = if (!mayLocate()) null else getSystemService(LocationManager::class.java).let { m ->
    m.getProviders(true).mapNotNull { m.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let { LatLon(it.latitude, it.longitude) }
}

@Composable
fun MapScreen(openHole: (Long) -> Unit) {
    val context = LocalContext.current; val app = context.app; val dao = app.repo.dao
    val prefs by app.prefs.state.collectAsStateWithLifecycle()
    val maps by dao.sharedMaps().collectAsStateWithLifecycle(emptyList())
    val roads by dao.roads().collectAsStateWithLifecycle(null)
    val holes by dao.holes().collectAsStateWithLifecycle(emptyList())
    var jump by remember { mutableStateOf<Jump?>(null) }
    var offline by remember { mutableStateOf(false) }
    val data by produceState(MapData(), roads, holes, maps, prefs.showCommunity) {
        val r = roads ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val friends = if (prefs.showCommunity) maps.mapNotNull { SharedMap.parse(it.json) } else emptyList()
            val cells = Community.cells(friends.map { it.cells })
            val bounds = r.takeLast(400).mapNotNull { Polyline.decode(it.path).firstOrNull() }.ifEmpty { cells.keys.take(400).map { rs.rupometar.core.Cells.center(it) } }
            MapData(MapDataMaker.roads(r), MapDataMaker.holes(holes), MapDataMaker.friends(cells), MapDataMaker.friendHoles(Community.holes(friends.map { it.holes })), bounds)
        }
    }
    Box(Modifier.fillMaxSize()) {
        RoadMap(data, Modifier.fillMaxSize(), jump, onFail = { offline = it }, onHole = openHole)
        Column(Modifier.align(Alignment.TopStart).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (roads?.isEmpty() == true) Note(stringResource(R.string.map_empty))
            if (offline) Note(stringResource(R.string.map_offline))
            if (maps.isNotEmpty()) FilterChip(prefs.showCommunity, { app.prefs.set { it.copy(showCommunity = !it.showCommunity) } }, { Text(stringResource(R.string.map_community)) },
                colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer))
        }
        if (context.mayLocate()) SmallFloatingActionButton({ context.lastPlace()?.let { jump = Jump(it, (jump?.n ?: 0) + 1) } }, Modifier.align(Alignment.BottomEnd).padding(16.dp).padding(bottom = 24.dp), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            Icon(Icons.Default.MyLocation, stringResource(R.string.map_mine))
        }
    }
}

@Composable
private fun Note(text: String) = Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 2.dp) { Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium) }

/** A card to collect: the rarer the hole, the louder the frame. */
@Composable
fun HoleCard(h: Hole, boss: Boolean, clock: State<Float>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val context = LocalContext.current; val pothole = h.kind != HitKind.SPEED_BUMP; val rarity = Rarity.of(h.severity)
    val color = if (pothole) Paint.of(rarity) else Paint.yellow; val face = remember(h.firstMs) { Face(h.firstMs) }
    Column(modifier.slab(color, 18.dp, 5.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(4.dp).padding(bottom = 5.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).drawBehind {
            if (pothole) monster(face, rarity, clock.value, boss = boss, bump = h.kind == HitKind.BUMP) else bump(clock.value)
            // Light runs over the rare ones
            if (pothole && rarity.ordinal >= 3) { val x = size.width * (((clock.value + face.offset) % 3.4f) * 1.4f - 0.6f); drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.34f), Color.Transparent), Offset(x, 0f), Offset(x + size.width * 0.32f, size.height * 0.22f))) }
        }) {
            Text("#${h.id}", Modifier.padding(8.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
            if (boss) Text(stringResource(R.string.boss_plain).uppercase(), Modifier.align(Alignment.TopEnd).padding(6.dp).slab(Paint.yellow, 7.dp, 2.dp).padding(start = 7.dp, end = 7.dp, top = 2.dp, bottom = 4.dp), style = MaterialTheme.typography.labelSmall, color = Paint.asphalt)
        }
        Column(Modifier.fillMaxWidth().padding(top = 4.dp).background(Paint.ink, RoundedCornerShape(13.dp)).padding(horizontal = 9.dp, vertical = 8.dp)) {
            val name = context.holeName(h); val line = MaterialTheme.typography.titleSmall
            // The longest names shrink a little instead of losing their end
            Text(name, style = line.copy(fontSize = line.fontSize * (16f / name.length).coerceIn(0.7f, 1f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                if (pothole) RarityStars(rarity.ordinal + 1, color, size = 11.dp) else Text(stringResource(R.string.dex_bumps), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
                Text(stringResource(R.string.unit_g, decimal(h.peakG)), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
            Text(context.where(h.street, null), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun DexScreen(openHole: (Long) -> Unit) {
    val context = LocalContext.current; val clock = rememberClock()
    val all by context.app.repo.dao.holes().collectAsStateWithLifecycle(null)
    var show by rememberSaveable { mutableStateOf("all") }
    val list = all ?: return
    if (list.isEmpty()) { Empty(stringResource(R.string.dex_empty_title), stringResource(R.string.dex_empty_text), Modifier.fillMaxSize()) { Monster(4, Rarity.BIG, Modifier.fillMaxSize(), clock) }; return }
    val holes = list.filter { it.kind != HitKind.SPEED_BUMP }
    // The worst one of every town
    val bosses = remember(list) { holes.groupBy { it.place }.filter { it.value.size > 1 }.map { it.value.first().id }.toSet() }
    val shown = when (show) { "all" -> holes; "bumps" -> list - holes.toSet(); else -> holes.filter { Rarity.of(it.severity).name == show } }
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Loud(stringResource(R.string.dex_caught, holes.size), align = TextAlign.Start)
                // One of each kind: who is still missing stays in the dark
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in Rarity.entries.reversed()) {
                        val n = holes.count { Rarity.of(it.severity) == r }; val on = show == r.name; val name = stringResource(r.word)
                        Column(
                            Modifier.weight(1f).slab(if (on) Paint.of(r) else MaterialTheme.colorScheme.surfaceContainer, 14.dp, 4.dp, if (on) Paint.of(r).darker() else Paint.pit).clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = n > 0, onClickLabel = name) { show = if (on) "all" else r.name }.padding(start = 3.dp, end = 3.dp, top = 5.dp, bottom = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Monster(r.ordinal * 7L + 2, r, Modifier.fillMaxWidth().padding(horizontal = 4.dp).aspectRatio(1f).alpha(if (n > 0) 1f else 0.25f))
                            Text("$n", style = MaterialTheme.typography.titleMedium, color = if (on) Paint.asphalt else Color.White)
                            Text(name, style = MaterialTheme.typography.labelSmall, color = if (on) Paint.asphalt else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
                if (list.size > holes.size) FilterChip(show == "bumps", { show = if (show == "bumps") "all" else "bumps" }, { Text("${stringResource(R.string.dex_bumps)} ${list.size - holes.size}") })
            }
        }
        items(shown, key = { it.id }) { h -> HoleCard(h, h.id in bosses, clock) { openHole(h.id) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HoleScreen(id: Long, back: () -> Unit) {
    val context = LocalContext.current; val dao = context.app.repo.dao; val clock = rememberClock(); val scope = rememberCoroutineScope()
    val hole by dao.hole(id).collectAsStateWithLifecycle(null)
    val holes by dao.holes().collectAsStateWithLifecycle(emptyList())
    val h = hole ?: return
    val hits by dao.hitsOfHole(id).collectAsStateWithLifecycle(emptyList())
    val pothole = h.kind != HitKind.SPEED_BUMP; val rarity = Rarity.of(h.severity); val color = if (pothole) Paint.of(rarity) else Paint.yellow
    val here = holes.filter { it.kind != HitKind.SPEED_BUMP && it.place == h.place }; val boss = pothole && here.size > 1 && here.first().id == h.id
    val face = remember(h.firstMs) { Face(h.firstMs) }
    Scaffold(topBar = { TopAppBar({}, navigationIcon = { IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }) }) { inside ->
        Column(Modifier.padding(inside).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.slab(color, 26.dp, 7.dp).padding(6.dp).padding(bottom = 7.dp)) {
                Spacer(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(20.dp)).drawBehind { if (pothole) monster(face, rarity, clock.value, boss = boss, bump = h.kind == HitKind.BUMP) else bump(clock.value) })
                Column(Modifier.fillMaxWidth().padding(top = 6.dp).background(Paint.ink, RoundedCornerShape(20.dp)).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Loud(context.holeName(h))
                    if (pothole) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { RarityStars(rarity.ordinal + 1, color, size = 18.dp); Text(stringResource(rarity.word), style = MaterialTheme.typography.titleMedium, color = color) }
                    if (boss) Text(h.place?.let { stringResource(R.string.boss, it) } ?: stringResource(R.string.boss_plain), style = MaterialTheme.typography.titleSmall, color = Paint.yellow)
                }
            }
            Plate(h.street ?: stringResource(R.string.unknown_street), h.place)
            if (h.misses >= Repo.PATCHED_AFTER && pothole) Panel {
                Text(stringResource(R.string.hole_patched), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.hole_patched_text, h.misses), style = MaterialTheme.typography.bodyMedium)
            }
            Panel {
                Facts(listOf(stringResource(R.string.hole_strength) to stringResource(R.string.unit_g, decimal(h.peakG)), stringResource(R.string.hole_hits) to "${h.hits}"), 2)
                Facts(listOf(stringResource(R.string.hole_first) to day(h.firstMs), stringResource(R.string.hole_last) to day(h.lastMs)), 2)
            }
            val data = remember(h) { MapData(holes = MapDataMaker.holes(listOf(h)), bounds = listOf(h.pos)) }
            RoadMap(data, Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(18.dp)), still = true)
            // Only a person knows for sure
            Panel {
                Text(stringResource(R.string.hole_what), style = MaterialTheme.typography.titleMedium)
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((k, w) in listOf(HitKind.POTHOLE to R.string.kind_hole, HitKind.BUMP to R.string.kind_bump, HitKind.SPEED_BUMP to R.string.bump_name))
                        FilterChip(h.kind == k, { scope.launch { context.app.repo.mark(h.id, k) } }, { Text(stringResource(w)) })
                }
            }
            if (pothole) GameButton(stringResource(R.string.hole_report), { context.report(h, hits.size) }, Modifier.fillMaxWidth())
        }
    }
}

/** A letter to whoever looks after the road; the person picks the address. */
private fun Context.report(h: Hole, hits: Int) {
    val at = String.format(Locale.ROOT, "%.5f, %.5f", h.lat, h.lon)
    val map = String.format(Locale.ROOT, "https://www.openstreetmap.org/?mlat=%.5f&mlon=%.5f#map=19/%.5f/%.5f", h.lat, h.lon, h.lat, h.lon)
    val place = where(h.street, h.place)
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, getString(R.string.hole_report_subject, place))
        .putExtra(Intent.EXTRA_TEXT, getString(R.string.hole_report_text, place, at, map, day(h.firstMs), day(h.lastMs), maxOf(hits, h.hits), decimal(h.peakG))), null))
}

private class Way(val name: String, val rides: List<Ride>, val index: Int?, val movingS: Double, val coffee: Double)
private class RouteGroup(val title: String, val ways: List<Way>)

@Composable
fun LogScreen(openRide: (Long) -> Unit) {
    val context = LocalContext.current; val repo = context.app.repo
    val rides by repo.dao.rides().collectAsStateWithLifecycle(null)
    val vehicles by repo.dao.vehicles().collectAsStateWithLifecycle(emptyList())
    val totals by repo.dao.totals().collectAsStateWithLifecycle(null)
    val gains = vehicles.associate { it.id to it.gain }
    val list = rides ?: return
    val routes by produceState(emptyList<RouteGroup>(), list, vehicles) {
        value = withContext(Dispatchers.Default) {
            val byId = list.associateBy { it.id }
            val shapes = list.take(150).mapNotNull { r -> val p = repo.dao.pieces(r.id); if (p.size < 5) null else RouteRide(r.id, p.first().mid, p.last().mid, p.map { it.cell }.toSet()) to p }
            val pieces = shapes.associate { it.first.id to it.second }
            Routes.group(shapes.map { it.first }).take(6).map { g ->
                val ends = pieces.getValue(g[0].id)
                val title = listOf(ends.first(), ends.last()).joinToString(" → ") { it.street ?: context.getString(R.string.unknown_street) }
                RouteGroup(title, Routes.variants(g).map { v ->
                    val rs = v.map { byId.getValue(it.id) }
                    // A way is called after its longest street
                    val street = pieces.getValue(v[0].id).filter { it.street != null }.groupBy { it.street }.maxByOrNull { e -> e.value.sumOf { it.lengthM } }?.key
                    Way(street ?: context.getString(R.string.unknown_street), rs, rs.mapNotNull { it.index(gains[it.vehicleId] ?: 1.0) }.takeIf { it.isNotEmpty() }?.average()?.toInt(), rs.map { it.stats.movingS }.average(), rs.map { it.stats.coffee }.average())
                }.sortedBy { it.index ?: 101 })
            }
        }
    }
    if (list.isEmpty()) { Empty(stringResource(R.string.log_empty_title), stringResource(R.string.log_empty_text), Modifier.fillMaxSize()) { Cup(0.7f, 0.5f, Modifier.fillMaxSize()) }; return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        totals?.let { t -> item {
            fun noun(s: String) = s.substringAfter(' ')
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(Icons.Default.Flag, Paint.yellow, "${t.rides}", noun(pluralStringResource(R.plurals.rides, t.rides, t.rides))); Tile(Icons.Default.Route, Paint.green, km(t.distanceM), stringResource(R.string.unit_km_plain)); Tile(Icons.Default.Warning, Paint.of(Rarity.CRATER), "${t.potholes}", noun(pluralStringResource(R.plurals.holes, t.potholes, t.potholes)))
            }
        } }
        if (routes.isNotEmpty()) {
            item { Heading(stringResource(R.string.routes)); Text(stringResource(R.string.routes_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(routes) { g ->
                Panel {
                    Text(g.title, style = MaterialTheme.typography.titleMedium)
                    g.ways.forEach { w ->
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(w.name, style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(R.string.route_line, pluralStringResource(R.plurals.rides, w.rides.size, w.rides.size), context.time(w.movingS), Math.round(w.coffee * 100).toInt()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            w.index?.let { GradeChip(it, word = false) }
                        }
                    }
                }
            }
            item { Heading(stringResource(R.string.tab_log)) }
        }
        items(list, key = { it.id }) { r ->
            Panel(onClick = { openRide(r.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Cup(r.stats.coffee.toFloat(), 0f, Modifier.size(54.dp))
                    Column(Modifier.weight(1f)) {
                        Text(dayTime(r.startMs), style = MaterialTheme.typography.titleSmall)
                        Text("${stringResource(R.string.unit_km, km(r.stats.distanceM))} • ${context.time(r.stats.movingS)} • ${pluralStringResource(R.plurals.holes, r.stats.potholes, r.stats.potholes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        val n = Stars.of(r.stats.coffee); Stars(n, stringResource(R.string.stars, n), size = 18.dp, landing = false)
                        r.index(gains[r.vehicleId] ?: 1.0)?.let { GradeChip(it, word = false) }
                    }
                }
            }
        }
    }
}

@Composable
fun RoadsScreen(openStreet: (String, String?) -> Unit) {
    val context = LocalContext.current; val repo = context.app.repo
    var tab by rememberSaveable { mutableStateOf(0) }
    var friends by rememberSaveable { mutableStateOf(true) }
    val maps by repo.dao.sharedMaps().collectAsStateWithLifecycle(emptyList())
    val mine by repo.streets.collectAsStateWithLifecycle(null)
    val merged by produceState<List<StreetRow>?>(null, mine, maps, friends) { value = mine?.let { m -> if (friends && maps.isNotEmpty()) merge(m, parse(maps)) else m } }
    val streets = merged ?: return
    if (streets.isEmpty()) { Empty(stringResource(R.string.roads_empty_title), stringResource(R.string.roads_empty_text), Modifier.fillMaxSize()) { BumpSign(Modifier.fillMaxSize(), rememberClock()) }; return }
    val rows = when (tab) { 0 -> streets; 1 -> streets.reversed(); else -> places(streets) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.roads_worst, R.string.roads_best, R.string.roads_places).forEachIndexed { i, t -> FilterChip(tab == i, { tab = i }, { Text(stringResource(t)) }) }
                if (maps.isNotEmpty()) FilterChip(friends, { friends = !friends }, { Text(stringResource(R.string.with_community)) })
            }
            Text(stringResource(R.string.index_help), Modifier.padding(top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        itemsIndexed(rows) { i, s ->
            val v = Roughness.index(s.roughness, 1.0)
            Panel(onClick = if (tab < 2) { { openStreet(s.street, s.place) } } else null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Medal(i + 1)
                    Column(Modifier.weight(1f)) {
                        Plate(s.street, if (tab == 2) null else s.place)
                        Text(stringResource(R.string.roads_line, km(s.lengthM), pluralStringResource(R.plurals.rides, s.rides, s.rides)), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    GradeChip(v, word = false)
                }
            }
        }
    }
}

/** Mean of squares by length, like everywhere. */
private fun join(rows: List<StreetRow>, street: String, place: String?): StreetRow {
    val m = rows.sumOf { it.lengthM }
    return StreetRow(street, place, kotlin.math.sqrt(rows.sumOf { it.roughness * it.roughness * it.lengthM } / m), m, rows.maxOf { it.rides }, rows.maxOf { it.lastMs })
}

private fun places(streets: List<StreetRow>) = streets.filter { it.place != null }.groupBy { it.place!! }.map { (p, l) -> join(l, p, null) }.sortedByDescending { it.roughness }

/** Friends' squares count as 50 m of their street for each ride, but at most ten. */
private suspend fun merge(mine: List<StreetRow>, maps: List<SharedMap>) = withContext(Dispatchers.Default) {
    val theirs = maps.flatMap { m -> m.cells.filter { it.street != null }.groupBy { it.street!! to it.place }.map { (k, c) ->
        val w = c.sumOf { minOf(it.rides, 10) * 50.0 }
        StreetRow(k.first, k.second, kotlin.math.sqrt(c.sumOf { val r = Roughness.fromIndex(it.index); r * r * minOf(it.rides, 10) * 50.0 } / w), w, c.maxOf { it.rides }, 0)
    } }
    (mine + theirs).groupBy { it.street to it.place }.map { (k, l) -> join(l, k.first, k.second) }.filter { it.lengthM >= 100 }.sortedByDescending { it.roughness }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreetScreen(street: String, place: String?, back: () -> Unit) {
    val repo = LocalContext.current.app.repo
    val months by remember { repo.months(street, place) }.collectAsStateWithLifecycle(emptyList())
    val data by remember { repo.dao.roadsOfStreet(street, place).map { r -> MapData(MapDataMaker.roads(r), bounds = r.flatMap { Polyline.decode(it.path) }) } }.collectAsStateWithLifecycle(MapData())
    Scaffold(topBar = { TopAppBar({ Column { Text(street, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); place?.let { Text(it, style = MaterialTheme.typography.bodySmall) } } },
        navigationIcon = { IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }) }) { inside ->
        Column(Modifier.padding(inside).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (data.bounds.isNotEmpty()) RoadMap(data, Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(18.dp)), still = true)
            if (months.isNotEmpty()) Panel {
                val values = months.map { month(it.month) to Roughness.index(it.roughness, 1.0) }
                Text(stringResource(R.string.street_months), style = MaterialTheme.typography.titleMedium)
                val first = values.first().second; val last = values.last().second
                Text(when { values.size < 2 -> stringResource(R.string.street_one_month); last <= first - 4 -> stringResource(R.string.street_better, last, first); last >= first + 4 -> stringResource(R.string.street_worse, last, first); else -> stringResource(R.string.street_same) },
                    Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for ((m, v) in values.takeLast(12)) Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(m, Modifier.size(width = 64.dp, height = 20.dp), style = MaterialTheme.typography.labelMedium)
                    ThickBar(v / 100f, Modifier.weight(1f), Paint.of(rs.rupometar.core.Grade.of(v)), 18.dp)
                    Text("$v", Modifier.size(width = 26.dp, height = 20.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}
