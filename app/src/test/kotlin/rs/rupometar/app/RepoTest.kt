package rs.rupometar.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rs.rupometar.app.data.Db
import rs.rupometar.app.data.Hole
import rs.rupometar.app.data.Prefs
import rs.rupometar.app.data.Repo
import rs.rupometar.app.data.RideBuffer
import rs.rupometar.app.data.RideStatus
import rs.rupometar.app.data.StreetNamer
import rs.rupometar.app.data.index
import rs.rupometar.core.Geo
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.RawRideWriter
import rs.rupometar.core.RideEngine
import rs.rupometar.core.RideInput
import rs.rupometar.core.VehicleType
import rs.rupometar.core.sim.Feature
import rs.rupometar.core.sim.Simulator
import rs.rupometar.core.sim.Surface
import java.io.File
import java.io.OutputStream
import java.time.ZoneId

/** The path of a ride from the engine to the screens, with a real database and simulated roads. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RepoTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: Db
    private lateinit var prefs: Prefs
    private lateinit var repo: Repo
    private var online = true
    /** The answer with the streets of the holes comes when this is done. */
    private var holeNames = CompletableDeferred(Unit)
    private val background = SupervisorJob()
    private val raw = File(context.cacheDir, "raw-test")
    private val a = LatLon(44.80, 20.45)
    private val day = 86_400_000L
    /** A Wednesday at noon. */
    private val now = 1_798_628_400_000L - 0L

    private val namer = object : StreetNamer() {
        override suspend fun names(points: List<Pair<LatLon, Double>>) = if (!online) null else points.also { if (it.size < 10) holeNames.await() }.map { (p, _) -> (if (Geo.distance(a, p) < 1500) "Prva" else "Druga") to "Beograd" }
    }

    @Before fun open() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, Db::class.java).build()
        prefs = Prefs(context)
        repo = Repo(db, prefs, raw, namer, CoroutineScope(Dispatchers.Unconfined + background), ZoneId.of("Europe/Belgrade"))
        repo.addVehicle("Punto", VehicleType.CAR); Unit
    }

    /** Until the streets are named and the missions checked. */
    private suspend fun settle() { while (true) (background.children.firstOrNull() ?: return).join() }

    @After fun close() { background.cancel(); db.close(); raw.deleteRecursively() }

    private suspend fun ride(startMs: Long, m: Double = 3000.0, bearing: Double = 90.0, holes: List<Double> = listOf(800.0, 2000.0), seed: Long = 1, keepRaw: Boolean = false, finish: Boolean = true, from: LatLon = a, roughness: Double = 100.0): Long {
        val v = repo.dao.vehicle(prefs.now.vehicle)!!
        val name = if (keepRaw) "$startMs.rupo" else null
        val id = repo.startRide(v, startMs, name)
        val buffer = RideBuffer(startMs - 1000); val engine = RideEngine(v.type, buffer)
        val writer = RawRideWriter(if (name != null) repo.rawFile(name).outputStream() else OutputStream.nullOutputStream(), v.type)
        val both = object : RideInput by engine {
            override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) { engine.onAccel(tNs, x, y, z); writer.onAccel(tNs, x, y, z) }
            override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) { engine.onGyro(tNs, x, y, z); writer.onGyro(tNs, x, y, z) }
            override fun onFix(fix: rs.rupometar.core.Fix) { engine.onFix(fix); writer.onFix(fix) }
        }
        Simulator(listOf(from, Geo.move(from, bearing, m)), v.type, listOf(Surface(0.0, roughness, 13.0)), holes.map { Feature(it, HitKind.POTHOLE, 0.08, 0.8) }, seed = seed, gpsNoiseM = 2.0).run(both)
        writer.close()
        val stats = if (finish) engine.finish() else engine.stats
        repo.save(id, buffer.take(), stats, startMs + 300_000)
        if (finish) assertTrue(repo.finishRide(id))
        if (holeNames.isCompleted) settle()
        return id
    }

    @Test fun `a ride is counted`() = runBlocking {
        val id = ride(now)
        val r = repo.dao.ride(id)!!
        assertEquals(RideStatus.DONE, r.status); assertEquals(2, r.stats.potholes); assertTrue("${r.newPieces}", r.newPieces in 45..62)
        assertTrue(r.index(1.0)!! in 12..50); assertTrue(r.points.total > 100)
        assertEquals(2, repo.dao.holes().first().size)
        assertEquals(setOf("Prva", "Druga"), repo.streets.first().map { it.street }.toSet())
        assertEquals("Beograd", repo.dao.holes().first()[0].place)
        assertTrue(repo.dao.track(id).let { it.first().timeMs in now - 2000..now + 5000 })
    }

    @Test fun `the second time over the same road brings no new road and no new holes`() = runBlocking {
        ride(now - 7 * day); val second = ride(now, seed = 2)
        val r = repo.dao.ride(second)!!
        assertTrue("${r.newPieces}", r.newPieces <= 3)
        val holes = repo.dao.holes().first()
        assertEquals("$holes", 2, holes.size); assertTrue(holes.all { it.hits == 2 && it.firstMs < it.lastMs })
    }

    @Test fun `a hole that is no longer felt is probably patched`() = runBlocking {
        ride(now - 9 * day)
        for (i in 1..4) ride(now - 9 * day + i * day, holes = listOf(800.0), seed = i + 1L)
        val holes = repo.dao.holes().first()
        assertEquals("${holes.map { it.hits to it.misses }}", 1, holes.count { it.misses >= Repo.PATCHED_AFTER }); assertEquals(1, holes.count { it.misses == 0 && it.hits == 5 })
        assertEquals(1, repo.buildSharedMap()!!.holes.size)
    }

    @Test fun `a ride that was cut off is saved up to there`() = runBlocking {
        val id = ride(now, finish = false)
        assertEquals(0, repo.dao.rides().first().size)
        assertEquals(1, repo.recover(Long.MAX_VALUE))
        val r = repo.dao.ride(id)!!
        assertEquals(RideStatus.INTERRUPTED, r.status); assertTrue(r.points.total > 50); assertEquals(0, repo.recover(Long.MAX_VALUE))
    }

    @Test fun `a very short ride is not kept`() = runBlocking {
        val v = repo.dao.vehicle(prefs.now.vehicle)!!
        val id = repo.startRide(v, now, "x.rupo"); repo.rawFile("x.rupo").writeText("x")
        assertFalse(repo.finishRide(id)); assertNull(repo.dao.ride(id)); assertFalse(repo.rawFile("x.rupo").exists())
    }

    @Test fun `deleting a ride takes its holes with it`() = runBlocking {
        val first = ride(now - day); ride(now, bearing = 0.0)
        assertEquals(4, repo.dao.holes().first().size)
        repo.deleteRide(first)
        val holes = repo.dao.holes().first()
        assertEquals(2, holes.size); assertTrue(holes.all { it.lat > a.lat + 0.005 && it.street != null }); assertEquals(0, repo.dao.track(first).size)
    }

    @Test fun `holes get their street also when a ride is deleted while the map is asked`() = runBlocking {
        val first = ride(now - day); holeNames = CompletableDeferred(); ride(now, bearing = 0.0)
        withTimeout(10_000) { while (repo.dao.unnamedCount() > 0) delay(5) }
        repo.deleteRide(first); holeNames.complete(Unit); settle()
        assertEquals(listOf("Prva", "Druga"), repo.dao.holeList().sortedBy { it.lat }.map { it.street })
    }

    @Test fun `what somebody said about a hole stays`() = runBlocking {
        ride(now - day, keepRaw = true); val h = repo.dao.holes().first().first()
        repo.mark(h.id, HitKind.SPEED_BUMP); ride(now, seed = 2)
        prefs.measuredWith = 1; repo.catchUp(Long.MAX_VALUE)
        val marked = repo.dao.holes().first().filter { it.marked }
        assertEquals(1, marked.size); assertEquals(HitKind.SPEED_BUMP, marked[0].kind); assertEquals(2, marked[0].hits); assertTrue(Geo.distance(h.pos, marked[0].pos) < 15)
        assertEquals(rs.rupometar.core.RideEngine.VERSION, prefs.measuredWith)
    }

    @Test fun `an old database opens after the update`() = runBlocking {
        context.deleteDatabase("rupometar.db")
        val hole = Hole(0, 44.0, 20.9, 90.0, HitKind.POTHOLE, 1, 2, 1, 0.5, 0.3)
        Db.open(context).apply { rides().add(hole); close() }
        // Back to how version 1 made it
        android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("rupometar.db").path, null, 0).use { old ->
            val sql = old.rawQuery("SELECT sql FROM sqlite_master WHERE name = 'holes'", null).use { it.moveToFirst(); it.getString(0) }
            val then = sql.replace(Regex(", `marked` INTEGER NOT NULL DEFAULT 0"), ""); assertTrue(sql, then.length < sql.length)
            old.execSQL("DROP TABLE holes"); old.execSQL(then); old.version = 1
            old.execSQL("INSERT INTO holes (lat, lon, bearing, kind, firstMs, lastMs, hits, severity, peakG, misses) VALUES (44, 20.9, 90, 'SPEED_BUMP', 1, 2, 1, 0.5, 0.3, 0)")
        }
        Db.open(context).apply { val h = rides().holes().first(); assertEquals(1, h.size); assertFalse(h[0].marked); assertEquals(HitKind.SPEED_BUMP, h[0].kind); close() }
        context.deleteDatabase("rupometar.db"); Unit
    }

    @Test fun `a ride measured again from the raw file is the same`() = runBlocking {
        val id = ride(now, keepRaw = true)
        val before = repo.dao.ride(id)!!; val piecesBefore = repo.dao.pieces(id); val nameTime = repo.dao.holes().first().map { it.firstMs / 1000 }.sorted()
        assertTrue(repo.remeasure(id))
        val after = repo.dao.ride(id)!!
        assertEquals(before.stats.potholes, after.stats.potholes); assertEquals(before.stats.roughness, after.stats.roughness, 0.02); assertEquals(before.newPieces, after.newPieces)
        assertEquals(before.points, after.points); assertEquals(piecesBefore.size, repo.dao.pieces(id).size); assertEquals(nameTime, repo.dao.holes().first().map { it.firstMs / 1000 }.sorted())
        assertTrue(repo.dao.pieces(id)[0].timeMs - piecesBefore[0].timeMs in -20..20)
    }

    @Test fun `without a network the streets are named later`() = runBlocking {
        online = false; ride(now); assertEquals(0, repo.streets.first().size); assertTrue(repo.dao.unnamedCount() > 40)
        online = true; assertTrue(repo.nameNow()); assertEquals(0, repo.dao.unnamedCount()); assertTrue(repo.streets.first().isNotEmpty())
    }

    @Test fun `the shared map has no home in it and a friend can read it`() = runBlocking {
        ride(now, m = 4000.0)
        val text = repo.buildSharedMap()!!.toJson()
        for (word in listOf("timeMs", "speed", "Punto", "$now".take(6))) assertFalse(word, text.contains(word))
        assertNull("my own map", repo.importMap(text))
        val theirs = text.replace(prefs.mapId, "friend")
        val m = repo.importMap(theirs, now)!!
        assertTrue(m.cells.size in 50..75); assertTrue(m.cells.none { Geo.distance(rs.rupometar.core.Cells.center(it.cell), a) < 300 })
        repo.importMap(theirs, now); assertEquals(1, repo.dao.sharedMaps().first().size)
    }

    @Test fun `nothing to share after one short ride`() = runBlocking { ride(now, m = 500.0, holes = emptyList()); assertNull(repo.buildSharedMap()) }

    @Test fun `missions pay once a week`() = runBlocking {
        for (i in 0..3) ride(now + i * 1_000_000L, m = 6000.0, bearing = i * 60.0, holes = emptyList(), roughness = 60.0, seed = i + 1L)
        val w = repo.week(now)
        assertEquals(4, w.stats.rides); assertEquals(24.0, w.stats.km, 1.5); assertEquals(4, w.stats.fullCupRides); assertEquals(4, w.stats.handsOffRides); assertEquals(3, w.missions.size)
        repo.checkMissions(now); repo.checkMissions(now + 1000)
        val done = repo.dao.missions().first(); assertEquals(w.done.size, done.count { it.timeMs in now..now + 2000 || it.week == done[0].week }.coerceAtMost(w.done.size))
        val points = repo.points.first(); repo.checkMissions(now + 5000); assertEquals(points, repo.points.first())
        assertEquals(0, repo.week(now + 7 * day).stats.rides); assertNotNull(w.worst)
    }

    @Test fun `months of a street are compared`() = runBlocking {
        ride(now - 70 * day, roughness = 2000.0, holes = emptyList()); ride(now - 35 * day, roughness = 600.0, holes = emptyList()); ride(now, roughness = 50.0, holes = emptyList())
        val m = repo.months("Prva", "Beograd").first()
        assertEquals(3, m.size); assertTrue("$m", m[0].roughness > m[1].roughness && m[1].roughness > m[2].roughness)
    }

    @Test fun `a vehicle with rides stays, everything can be wiped`() = runBlocking {
        ride(now, keepRaw = true); assertFalse(repo.deleteVehicle(prefs.now.vehicle))
        val other = repo.addVehicle("Vespa", VehicleType.MOTORCYCLE); assertEquals(other, prefs.now.vehicle); assertTrue(repo.deleteVehicle(other)); assertTrue(prefs.now.vehicle != other)
        val mark = prefs.mapId; prefs.set { it.copy(nick = "Mika", welcomed = true) }
        repo.deleteEverything()
        assertEquals("", prefs.now.nick); assertFalse(prefs.now.welcomed); assertTrue(mark != prefs.mapId)
        assertEquals(0, repo.dao.rideList().size + repo.dao.vehicleList().size + repo.dao.holeList().size); assertEquals(0, raw.listFiles()!!.size)
    }

    @Test fun `a ride that starts together with the app is not taken for a cut off one`() = runBlocking {
        val v = repo.dao.vehicleList().first(); val opened = now
        val id = repo.startRide(v, opened + 5, null)
        assertEquals(0, repo.recover(opened)); assertEquals(RideStatus.RECORDING, repo.dao.ride(id)!!.status)
    }

    @Test fun `what could not be saved is saved next time, in order`() {
        val b = RideBuffer(0); fun p(t: Long) = b.onTrackPoint(rs.rupometar.core.TrackPoint(t * 1_000_000, 44.8, 20.4, 100.0, 10.0, 0.0))
        p(1); p(2); val lost = b.take(); p(3); b.back(lost)
        assertEquals(listOf(1L, 2L, 3L), b.take().track.map { it.timeMs }); assertEquals(0, b.take().track.size)
    }
}
