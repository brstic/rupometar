package rs.rupometar.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rs.rupometar.core.Calibration
import rs.rupometar.core.Geo
import rs.rupometar.core.Hit
import rs.rupometar.core.HitKind
import rs.rupometar.core.KnownHole
import rs.rupometar.core.LatLon
import rs.rupometar.core.Mission
import rs.rupometar.core.Points
import rs.rupometar.core.Polyline
import rs.rupometar.core.Rarity
import rs.rupometar.core.RawRideWriter
import rs.rupometar.core.RideEngine
import rs.rupometar.core.RideSink
import rs.rupometar.core.RideStats
import rs.rupometar.core.RoadMemory
import rs.rupometar.core.Roughness
import rs.rupometar.core.Rupodex
import rs.rupometar.core.Segment
import rs.rupometar.core.SharedCell
import rs.rupometar.core.SharedHole
import rs.rupometar.core.SharedMap
import rs.rupometar.core.TrackPoint
import rs.rupometar.core.VehicleType
import rs.rupometar.core.WeekStats
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.sqrt

/** What a ride has measured since the last save, with the clock that turns the phone's running time into dates. */
class RideBuffer(private val bootMs: Long) : RideSink {
    private val pieces = ArrayList<Piece>()
    private val hits = ArrayList<HitRow>()
    private val track = ArrayList<Track>()

    private fun ms(tNs: Long) = bootMs + tNs / 1_000_000

    @Synchronized override fun onSegment(s: Segment) {
        pieces += Piece(0, 0, ms(s.startNs), Polyline.encode(s.path), s.mid.lat, s.mid.lon, s.bearing, s.lengthM, s.speed, s.roughness, s.cell)
    }
    @Synchronized override fun onHit(h: Hit) { hits += HitRow(0, 0, null, ms(h.tNs), h.pos.lat, h.pos.lon, h.bearing, h.kind, h.peakG, h.severity, h.speed) }
    @Synchronized override fun onTrackPoint(p: TrackPoint) { track += Track(0, 0, ms(p.tNs), p.lat, p.lon, p.altitude.takeIf { !it.isNaN() }, p.speed, p.lean) }

    class Batch(val pieces: List<Piece>, val hits: List<HitRow>, val track: List<Track>)
    @Synchronized fun take() = Batch(pieces.toList(), hits.toList(), track.toList()).also { pieces.clear(); hits.clear(); track.clear() }
    /** A batch that could not be saved waits for the next save. */
    @Synchronized fun back(b: Batch) { pieces.addAll(0, b.pieces); hits.addAll(0, b.hits); track.addAll(0, b.track) }
}

class WeekReport(val stats: WeekStats, val missions: List<Pair<Mission, Double>>, val done: Set<Mission>, val worst: StreetRow?, val potholes: Int)

class Repo(private val db: Db, private val prefs: Prefs, private val rawDir: File, private val namer: StreetNamer, private val scope: CoroutineScope, private val zone: ZoneId = ZoneId.systemDefault()) {
    val dao = db.rides()
    /** One ride is counted at a time: matching holes reads what the previous one wrote. */
    private val lock = Mutex()

    // --- Vehicles

    suspend fun addVehicle(name: String, type: VehicleType): Long {
        val id = dao.add(Vehicle(name = name.trim().take(30), type = type, gain = type.gain))
        prefs.set { it.copy(vehicle = id) }
        return id
    }

    suspend fun deleteVehicle(id: Long): Boolean {
        if (dao.ridesOf(id) > 0) return false
        dao.deleteVehicle(id)
        if (prefs.now.vehicle == id) { val other = dao.vehicleList().firstOrNull()?.id ?: 0; prefs.set { it.copy(vehicle = other) } }
        return true
    }

    // --- Recording

    suspend fun startRide(v: Vehicle, startMs: Long, raw: String?): Long =
        dao.add(Ride(vehicleId = v.id, type = v.type, startMs = startMs, endMs = startMs, status = RideStatus.RECORDING, raw = raw))

    fun rawFile(name: String) = File(rawDir.apply { mkdirs() }, name)

    /** Called every few seconds, so a dead battery costs seconds and not the ride. */
    suspend fun save(rideId: Long, batch: RideBuffer.Batch, stats: RideStats, nowMs: Long) = db.withTransaction {
        val ride = dao.ride(rideId) ?: return@withTransaction
        dao.addPieces(batch.pieces.map { it.copy(rideId = rideId) })
        dao.addHits(batch.hits.map { it.copy(rideId = rideId) })
        dao.addTrack(batch.track.map { it.copy(rideId = rideId) })
        dao.update(ride.copy(stats = stats.storable(), endMs = nowMs))
    }

    /** Counts a finished ride. Returns false when it was too short to keep. */
    suspend fun finishRide(rideId: Long, status: RideStatus = RideStatus.DONE): Boolean = lock.withLock {
        val kept = db.withTransaction {
            val ride = dao.ride(rideId) ?: return@withTransaction false
            if (ride.stats.distanceM < MIN_RIDE_M || dao.track(rideId).size < 5) { drop(ride); return@withTransaction false }
            dao.update(ride.copy(status = status))
            count(rideId)
            true
        }
        if (kept) { trimRaw(); checkMissions(); nameStreets() }
        kept
    }

    /** New road, holes, points and the vehicle's gain, for a ride whose measurements are in the database. */
    private suspend fun count(rideId: Long) {
        val ride = dao.ride(rideId)!!
        val pieces = dao.pieces(rideId)
        val memory = RoadMemory()
        for (p in dao.piecesBefore(ride.startMs)) if (p.rideId != rideId) memory.add(p.mid, p.bearing)
        var new = 0
        for (p in pieces) if (!memory.knows(p.mid, p.bearing)) { new++; memory.add(p.mid, p.bearing) }
        val vehicle = dao.vehicle(ride.vehicleId)!!
        catchHoles(ride, vehicle.gain)
        dao.update(ride.copy(newPieces = new, points = Points.of(ride.stats, new)))
        calibrate(vehicle)
    }

    private suspend fun catchHoles(ride: Ride, gain: Double) {
        val holes = dao.holeList().associateBy { it.id }.toMutableMap()
        val hitNow = HashSet<Long>()
        for (h in dao.hits(ride.id)) {
            val hit = Hit(0, LatLon(h.lat, h.lon), h.bearing, h.kind, h.peakG, h.severity * gain, h.speed)
            val known = Rupodex.match(hit, holes.values.map { KnownHole(it.id, it.pos, it.bearing, it.kind) })?.let { holes[it.id] }
            val hole = if (known == null) {
                val new = Hole(0, h.lat, h.lon, h.bearing, h.kind, h.timeMs, h.timeMs, 1, hit.severity, h.peakG)
                new.copy(id = dao.add(new))
            } else {
                // Twice over the same hole in one ride is still one more ride over it, but the position gets better every time
                val n = known.hits + 1
                known.copy(
                    lat = known.lat + (h.lat - known.lat) / n, lon = known.lon + (h.lon - known.lon) / n, firstMs = minOf(known.firstMs, h.timeMs), lastMs = maxOf(known.lastMs, h.timeMs),
                    hits = n, severity = maxOf(known.severity, hit.severity), peakG = maxOf(known.peakG, h.peakG), misses = 0,
                ).also { dao.update(it) }
            }
            holes[hole.id] = hole; hitNow += hole.id
            dao.link(h.id, hole.id)
        }
        val path = dao.track(ride.id).map { LatLon(it.lat, it.lon) }
        // A small hole is easily missed by a wheel, so not feeling it says nothing about repairs
        for (h in holes.values) if (h.id !in hitNow && h.severity >= Rarity.HOLE.from && Rupodex.passed(KnownHole(h.id, h.pos, h.bearing, h.kind), path)) dao.update(h.copy(misses = h.misses + 1))
    }

    private suspend fun calibrate(v: Vehicle) {
        // The queries give the measurement with the gain already in it
        val own = dao.cellsOfSq(v.id).associate { it.cell to sqrt(it.roughness) / v.gain }
        val others = dao.cellsOfOthersSq(v.id).associate { it.cell to sqrt(it.roughness) }
        val gain = Calibration.gain(v.type, own, others)
        if (gain != v.gain) dao.update(v.copy(gain = gain))
    }

    /**
     * Rides that were cut off because the phone killed the app. Their measurements are already saved.
     * Only those from before [beforeMs]: a tapped notification can start both the app and a new ride at the same moment.
     */
    suspend fun recover(beforeMs: Long): Int {
        var n = 0
        for (r in dao.unfinished()) if (r.startMs < beforeMs) if (finishRide(r.id, RideStatus.INTERRUPTED)) n++
        return n
    }

    private suspend fun drop(ride: Ride) { ride.raw?.let { rawFile(it).delete() }; dao.deleteRide(ride.id) }

    suspend fun deleteRide(id: Long) {
        lock.withLock { db.withTransaction { dao.ride(id)?.let { drop(it) }; rebuildHoles() } }
        // Names that were on their way were meant for the holes that are gone now
        nameStreets()
    }

    /** After a ride is deleted or measured again, the Rupodex is made from the start, so nothing of the old ride stays in it. */
    private suspend fun rebuildHoles() {
        val before = dao.holeList(); val marked = before.filter { it.marked }
        val names = before.filter { it.street != null }.map { Triple(it.pos, it.street, it.place) }
        dao.clearHoles()
        val gains = dao.vehicleList().associate { it.id to it.gain }
        for (r in dao.rideList()) catchHoles(r, gains[r.vehicleId] ?: 1.0)
        for (h in dao.holeList()) names.minByOrNull { Geo.distance(it.first, h.pos) }?.takeIf { Geo.distance(it.first, h.pos) < 25 }?.let { dao.nameHole(h.id, it.second, it.third) }
        for (m in marked) Rupodex.match(Hit(0, m.pos, m.bearing, m.kind, m.peakG, m.severity, 0.0), dao.holeList().map { KnownHole(it.id, it.pos, it.bearing, it.kind) })?.let { mark(it.id, m.kind) }
    }

    /** What somebody who was there says it is. */
    suspend fun mark(id: Long, kind: HitKind) { dao.holeList().find { it.id == id }?.let { dao.update(it.copy(kind = kind, marked = true)) } }

    /** After an update that measures better, everything there is a recording of is measured again. */
    suspend fun catchUp(beforeMs: Long) {
        if (prefs.measuredWith >= RideEngine.VERSION) return
        for (r in dao.rideList()) if (r.startMs < beforeMs) remeasure(r.id)
        prefs.measuredWith = RideEngine.VERSION
    }

    /** Measures a ride again from its raw recording, for when the algorithm gets better. */
    suspend fun remeasure(id: Long): Boolean = withContext(Dispatchers.Default) {
        val ride = dao.ride(id) ?: return@withContext false
        val file = ride.raw?.let { rawFile(it) }?.takeIf { it.exists() } ?: return@withContext false
        // The first point tells which running time belongs to which date
        val first = dao.track(id).firstOrNull() ?: return@withContext false
        var firstNs = -1L
        val probe = RideEngine(ride.type, object : RideSink { override fun onTrackPoint(p: TrackPoint) { if (firstNs < 0) firstNs = p.tNs } })
        file.inputStream().use { RawRideWriter.play(it, probe) }
        if (firstNs < 0) return@withContext false
        val buffer = RideBuffer(first.timeMs - firstNs / 1_000_000)
        val engine = RideEngine(ride.type, buffer)
        file.inputStream().use { RawRideWriter.play(it, engine) }
        val stats = engine.finish()
        lock.withLock {
            db.withTransaction {
                dao.clearTrack(id); dao.clearPieces(id); dao.clearHits(id)
                save(id, buffer.take(), stats, ride.endMs)
                count(id)
                rebuildHoles()
            }
        }
        nameStreets()
        true
    }

    /** Keeps the last raw recordings and deletes the older ones. */
    private suspend fun trimRaw() {
        for (r in dao.rideList().filter { it.raw != null }.dropLast(KEEP_RAW)) { rawFile(r.raw!!).delete(); dao.update(r.copy(raw = null)) }
    }

    suspend fun deleteEverything() = lock.withLock {
        withContext(Dispatchers.IO) { db.clearAllTables(); rawDir.listFiles()?.forEach { it.delete() } }
        prefs.reset()
    }

    // --- Street names

    /** Asks the map for the names of new road. Without a network it waits for the next time. */
    fun nameStreets() { scope.launch { if (nameNow()) checkMissions() } }

    private val naming = Mutex()

    suspend fun nameNow(): Boolean = naming.withLock {
        var any = false
        while (true) {
            val some = dao.unnamed(200)
            if (some.isEmpty()) break
            val names = namer.names(some.map { it.mid to it.bearing }) ?: return@withLock any
            db.withTransaction { some.forEachIndexed { i, p -> dao.name(p.id, names[i].first, names[i].second) } }
            any = true
        }
        val holes = dao.holeList().filter { it.street == null && it.place == null }
        if (holes.isNotEmpty()) namer.names(holes.map { it.pos to it.bearing })?.let { names ->
            db.withTransaction { holes.forEachIndexed { i, h -> if (names[i].first != null || names[i].second != null) dao.nameHole(h.id, names[i].first, names[i].second) } }
        }
        any
    }

    // --- The game

    private fun monday(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    private fun startOf(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    suspend fun week(nowMs: Long = System.currentTimeMillis()): WeekReport {
        val monday = monday(nowMs); val from = startOf(monday); val to = startOf(monday.plusWeeks(1)); val old = from - 30L * 86_400_000
        val rides = dao.ridesBetween(from, to)
        val stats = WeekStats(
            rides = rides.size, km = rides.sumOf { it.stats.distanceM } / 1000, newCells = rides.sumOf { it.newPieces }, newStreets = dao.newStreets(from, to), oldCells = dao.remeasured(from, to, old),
            fullCupRides = rides.count { it.stats.distanceM >= 5000 && it.stats.coffee >= 0.8 },
            handsOffRides = rides.count { it.stats.distanceM >= 2000 && it.stats.handledS < 3 },
            calmRides = rides.count { it.stats.distanceM >= 5000 && it.stats.brakes == 0 },
        )
        val number = ChronoUnit.WEEKS.between(LocalDate.of(1970, 1, 5), monday)
        val missions = Mission.ofWeek(number, hasOldRoad = dao.oldCells(old) >= Mission.REMEASURE.target)
        // The worst street of this week, from its own pieces only
        val gains = dao.vehicleList().associate { it.id to it.gain }
        val worst = rides.flatMap { r -> dao.pieces(r.id).filter { it.street != null }.map { it to (gains[r.vehicleId] ?: 1.0) } }
            .groupBy { it.first.street!! to it.first.place }
            .mapValues { (k, v) -> val m = v.sumOf { it.first.lengthM }; StreetRow(k.first, k.second, sqrt(v.sumOf { (p, g) -> p.roughness * p.roughness * g * g * p.lengthM } / m), m, 1, 0) }
            .values.filter { it.lengthM >= 150 }.maxByOrNull { it.roughness }
        return WeekReport(stats, missions.map { it to it.progress(stats) }, missions.filter { it.done(stats) }.toSet(), worst, rides.sumOf { it.stats.potholes })
    }

    /** Gives the reward for missions that were just completed. Each counts once a week. */
    suspend fun checkMissions(nowMs: Long = System.currentTimeMillis()) {
        val number = ChronoUnit.WEEKS.between(LocalDate.of(1970, 1, 5), monday(nowMs))
        for (m in week(nowMs).done) dao.add(MissionDone(number, m.name, m.reward, nowMs))
    }

    val points: Flow<Int> = combine(dao.totals(), dao.missions()) { t, m -> t.points + m.sumOf { it.reward } }

    /** Streets with the worst first. */
    val streets: Flow<List<StreetRow>> = dao.streetsSq().map { l -> l.map { it.copy(roughness = sqrt(it.roughness)) }.sortedByDescending { it.roughness } }
    fun months(street: String, place: String?): Flow<List<MonthRow>> = dao.monthsSq(street, place).map { l -> l.map { it.copy(roughness = sqrt(it.roughness)) } }

    // --- Sharing the map

    /** Null when there is nothing left to share after the ends of all rides are cut out. */
    suspend fun buildSharedMap(): SharedMap? {
        val cells = dao.sharedCellsSq().map { SharedCell(it.cell, Roughness.index(sqrt(it.roughness), 1.0), it.rides, it.street, it.place) }
        val holes = dao.holeList().filter { it.misses < PATCHED_AFTER }.map { SharedHole(it.lat, it.lon, it.bearing.toInt(), it.kind, it.severity, it.hits) }
        val map = SharedMap.build(prefs.mapId, prefs.now.nick, cells, holes, dao.ends().map { LatLon(it.lat, it.lon) })
        return map.takeIf { it.cells.isNotEmpty() }
    }

    suspend fun importMap(text: String, nowMs: Long = System.currentTimeMillis()): SharedMap? {
        val map = withContext(Dispatchers.Default) { SharedMap.parse(text) } ?: return null
        if (map.id == prefs.mapId) return null
        dao.add(ImportedMap(map.id, map.name, nowMs, map.toJson()))
        return map
    }

    companion object {
        const val MIN_RIDE_M = 300.0
        const val KEEP_RAW = 30
        /** Driven past this many times without a hit: somebody probably patched it. */
        const val PATCHED_AFTER = 4
    }
}

fun RideStats.storable() = copy(roughness = if (roughness.isNaN()) -1.0 else roughness)

/** Index 0..100 of a ride, null when it was too slow or too short to grade. */
fun Ride.index(gain: Double): Int? = if (stats.roughness < 0) null else Roughness.index(stats.roughness, gain)
