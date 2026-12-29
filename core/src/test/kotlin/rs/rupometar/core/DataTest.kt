package rs.rupometar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import rs.rupometar.core.sim.Feature
import rs.rupometar.core.sim.Simulator
import rs.rupometar.core.sim.Surface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

class DataTest {
    private fun simulator() = Simulator(straight(1500.0), VehicleType.BUS, listOf(Surface(0.0, 64.0, 12.0)), listOf(Feature(700.0, HitKind.POTHOLE, 0.08, 0.8)))

    @Test fun `a recorded ride gives the same result when played again`() {
        val live = RideEngine(VehicleType.BUS); val file = ByteArrayOutputStream()
        RawRideWriter(file, VehicleType.BUS).use { w ->
            simulator().run(object : RideInput {
                override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) { live.onAccel(tNs, x, y, z); w.onAccel(tNs, x, y, z) }
                override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) { live.onGyro(tNs, x, y, z); w.onGyro(tNs, x, y, z) }
                override fun onFix(fix: Fix) { live.onFix(fix); w.onFix(fix) }
                override fun onPressure(tNs: Long, hPa: Double) { live.onPressure(tNs, hPa); w.onPressure(tNs, hPa) }
                override fun onTouch(tNs: Long) { live.onTouch(tNs); w.onTouch(tNs) }
            })
        }
        val a = live.finish(); val again = RideEngine(VehicleType.BUS)
        assertEquals(VehicleType.BUS, RawRideWriter.vehicle(ByteArrayInputStream(file.toByteArray())))
        RawRideWriter.play(ByteArrayInputStream(file.toByteArray()), again)
        val b = again.finish()
        assertEquals(a.potholes, b.potholes); assertEquals(1, b.potholes)
        assertEquals(a.roughness, b.roughness, 0.01); assertEquals(a.distanceM, b.distanceM, 1.0); assertEquals(a.coffee, b.coffee, 0.01)
        println("Raw file: %.1f MB per hour".format(file.size() / a.durationS * 3600 / 1e6))
    }

    @Test fun `a file cut in the middle still plays`() {
        val file = ByteArrayOutputStream()
        val w = RawRideWriter(file, VehicleType.CAR); simulator().run(w); w.flush()
        val half = file.toByteArray().copyOf(file.size() * 2 / 3)
        val n = RawRideWriter.play(ByteArrayInputStream(half), RideEngine(VehicleType.CAR))
        assertTrue("$n", n > 10_000)
    }

    @Test fun `gpx is valid xml`() {
        val out = StringBuilder()
        Export.gpx("Posao <& nazad>", listOf(LogPoint(0, 44.8, 20.4, 100.0, 10.0, 0.0), LogPoint(1000, 44.9, 20.5, Double.NaN, 10.0, 0.0)), listOf(LatLon(44.8, 20.4) to "Rupa \"A\""), out)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(org.xml.sax.InputSource(StringReader(out.toString())))
        assertEquals(2, doc.getElementsByTagName("trkpt").length); assertEquals(1, doc.getElementsByTagName("ele").length); assertEquals(1, doc.getElementsByTagName("wpt").length)
        assertEquals("Posao <& nazad>", doc.getElementsByTagName("name").item(1).textContent)
    }

    @Test fun `csv uses a dot whatever the phone's language`() {
        val old = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("sr-Latn-RS"))
            val out = StringBuilder(); Export.csv(listOf(LogPoint(0, 44.8, 20.4, 100.0, 10.0, -12.34)), out)
            assertEquals("1970-01-01T00:00:00Z,44.800000,20.400000,100.0,36.0,-12.3", out.lines()[1])
        } finally { java.util.Locale.setDefault(old) }
    }

    @Test fun `cells and polylines round trip`() {
        for (p in listOf(START, LatLon(-33.9, 151.2), LatLon(0.0001, -0.0001), LatLon(69.6, 18.9))) {
            val c = Cells.of(p); assertEquals(c, Cells.of(Cells.center(c))); assertTrue(Geo.distance(p, Cells.center(c)) < 40); assertTrue(Cells.isValid(c))
        }
        assertNotEquals(Cells.of(START), Cells.of(Geo.move(START, 90.0, 60.0)))
        val line = List(20) { Geo.move(START, it * 13.0, it * 70.0) }
        Polyline.decode(Polyline.encode(line)).forEachIndexed { i, p -> assertTrue(Geo.distance(p, line[i]) < 1.5) }
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", Polyline.encode(listOf(LatLon(38.5, -120.2), LatLon(40.7, -120.95), LatLon(43.252, -126.453))))
    }

    private fun tile(name: String) = javaClass.getResourceAsStream("/$name.pbf.gz")!!.readBytes()

    @Test fun `finds Belgrade streets in a real map tile`() {
        val id = TileId.of(START, 14); assertEquals(TileId(14, 9124, 5906), id)
        val names = VectorTile.read(tile("14_9124_5906"), "transportation_name", id)
        val finder = StreetFinder(names)
        // Bulevar kralja Aleksandra runs east-southeast through this tile
        val on = names.filter { it.text("name:sr-Latn")?.contains("ulevar kralja Aleksandra") == true }.flatMap { it.lines }.maxBy { it.size }
        val a = on[on.size / 2 - 1]; val b = on[on.size / 2]; val p = Geo.lerp(a, b, 0.5)
        println("Street: ${finder.find(p, Geo.bearing(a, b))} at $p, ${names.size} named lines")
        assertTrue(finder.find(p, Geo.bearing(a, b))!!.contains("Aleksandra"))
        assertTrue(finder.find(p, Geo.bearing(b, a))!!.contains("Aleksandra"))
        assertNull(finder.find(LatLon(44.0, 20.0), 0.0))
    }

    @Test fun `knows the town`() {
        val places = VectorTile.read(tile("8_142_92"), "place", TileId(8, 142, 92))
        fun at(lat: Double, lon: Double) = StreetFinder.place(LatLon(lat, lon), places)
        println("Places: " + listOf(at(44.804, 20.484), at(44.87, 20.64), at(45.255, 19.845), at(44.62, 21.18), at(44.66, 20.93)))
        assertEquals("Beograd", at(44.804, 20.484)); assertEquals("Pančevo", at(44.87, 20.64)); assertEquals("Novi Sad", at(45.255, 19.845))
    }

    @Test fun `cyrillic becomes proper latin`() {
        assertEquals("Njegoševa, Džordža Vašingtona, LJUBE ČUPE, Đušina 5", Names.toLatin("Његошева, Џорџа Вашингтона, ЉУБЕ ЧУПЕ, Ђушина 5"))
    }

    @Test fun `a broken tile is an error and not an endless loop`() {
        val t = java.util.zip.GZIPInputStream(ByteArrayInputStream(tile("14_9124_5906"))).readBytes()
        val id = TileId(14, 9124, 5906)
        for (n in listOf(1, 100, 5000, t.size - 3)) try { VectorTile.read(t.copyOf(n), "transportation_name", id) } catch (_: IllegalArgumentException) {}
        val r = java.util.Random(3); repeat(200) { try { VectorTile.read(ByteArray(500).also(r::nextBytes), "place", id) } catch (_: IllegalArgumentException) {} }
    }

    private fun cell(p: LatLon, i: Int = 50) = SharedCell(Cells.of(p), i, 3, "Ulica", "Grad")
    private fun hole(p: LatLon, hits: Int = 1, kind: HitKind = HitKind.POTHOLE, bearing: Int = 90) = SharedHole(p.lat, p.lon, bearing, kind, 1.2, hits)

    @Test fun `a shared map hides where rides start and end`() {
        val home = START; val work = Geo.move(START, 90.0, 3000.0)
        val cells = List(60) { cell(Geo.move(START, 90.0, it * 50.0)) }; val holes = List(30) { hole(Geo.move(START, 90.0, it * 100.0)) }
        val m = SharedMap.build("x", "Pera", cells, holes, listOf(home, work))
        for (c in m.cells) { assertTrue(Geo.distance(Cells.center(c.cell), home) >= 300); assertTrue(Geo.distance(Cells.center(c.cell), work) >= 300) }
        for (h in m.holes) assertTrue(Geo.distance(LatLon(h.lat, h.lon), home) >= 299)
        assertTrue(m.cells.size in 40..52)
        // Only these things may leave the phone
        assertEquals(setOf("id", "name", "cells", "holes"), Regex("\"([a-z]+)\":").findAll(m.toJson().replace(Regex("\\[.*?]"), "[]")).map { it.groupValues[1] }.toSet() - "format")
        assertEquals(m, SharedMap.parse(m.toJson()))
    }

    @Test fun `somebody else's file is not trusted`() {
        assertNull(SharedMap.parse("")); assertNull(SharedMap.parse("[]")); assertNull(SharedMap.parse("{\"a\":1}"))
        assertNull(SharedMap.parse(SharedMap(format = 9, id = "a", name = "b", cells = emptyList(), holes = emptyList()).toJson()))
        val bad = SharedMap(id = "a", name = "\n", cells = listOf(cell(START), cell(START), cell(START, 900), SharedCell(-5, 3, 1), SharedCell(Long.MAX_VALUE, 3, 1)), holes = listOf(hole(LatLon(99.0, 0.0)), hole(START, 5_000_000)))
        val m = SharedMap.parse(bad.toJson())!!
        assertEquals(1, m.cells.size); assertEquals(1, m.holes.size); assertEquals(1000, m.holes[0].hits); assertEquals("?", m.name)
    }

    @Test fun `community joins people and ignores single hits`() {
        val near = Geo.move(START, 0.0, 6.0); val alone = Geo.move(START, 0.0, 500.0)
        val h = Community.holes(listOf(listOf(hole(START), hole(alone)), listOf(hole(near)), listOf(hole(near, 4, HitKind.SPEED_BUMP), hole(START, 1, bearing = 270))))
        assertEquals(2, h.size); assertEquals(2, h.first { it.kind == HitKind.POTHOLE }.people); assertEquals(4, h.first { it.kind == HitKind.SPEED_BUMP }.hits)
        assertEquals(60, Community.cells(listOf(listOf(cell(START, 50)), listOf(cell(START, 70)))).values.single())
    }
}
