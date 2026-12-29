package rs.rupometar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rs.rupometar.core.sim.Feature
import rs.rupometar.core.sim.Handling
import rs.rupometar.core.sim.Surface
import kotlin.math.abs

/** The roads here are simulated, so these tests hold the engine to physics, not to real asphalt. */
class RideEngineTest {
    private fun index(d: Driven, type: VehicleType = VehicleType.CAR) = Roughness.index(d.stats.roughness, type.gain)
    private fun kmh(v: Double) = v / 3.6

    @Test fun `a worse road has a higher index`() {
        val i = listOf(16.0, 64.0, 256.0, 1024.0, 4096.0).map { index(drive(VehicleType.CAR, straight(1500.0), listOf(Surface(0.0, it, kmh(50.0))))) }
        for (k in 1 until i.size) assertTrue("$i", i[k] > i[k - 1] + 6)
        assertEquals(Grade.GLASS, Grade.of(i[0])); assertTrue("$i", Grade.of(i[4]) >= Grade.BAD)
    }

    @Test fun `speed hardly changes the index`() {
        val i = listOf(25.0, 40.0, 60.0, 90.0, 120.0).map { index(drive(VehicleType.CAR, straight(2500.0), listOf(Surface(0.0, 256.0, kmh(it))))) }
        assertTrue("$i", i.max() - i.min() <= 9)
    }

    @Test fun `the same road twice gives nearly the same index`() {
        val a = drive(VehicleType.CAR, straight(3000.0), listOf(Surface(0.0, 256.0, kmh(50.0))), seed = 1)
        val b = drive(VehicleType.CAR, straight(3000.0), listOf(Surface(0.0, 256.0, kmh(42.0))), seed = 99, tilt = Triple(-1.2, 0.3, 2.5))
        assertTrue("${index(a)} ${index(b)}", abs(index(a) - index(b)) <= 3)
    }

    @Test fun `the angle of the phone does not matter`() {
        val i = listOf(Triple(0.0, 0.0, 0.0), Triple(1.57, 0.0, 0.0), Triple(0.0, 1.5, 0.7), Triple(3.1, 0.2, -1.0))
            .map { index(drive(VehicleType.CAR, straight(1500.0), listOf(Surface(0.0, 512.0, kmh(50.0))), tilt = it)) }
        assertTrue("$i", i.max() - i.min() <= 1)
    }

    @Test fun `segments cover the road and change where the surface changes`() {
        val d = drive(VehicleType.CAR, straight(3000.0), listOf(Surface(0.0, 32.0, kmh(50.0)), Surface(1500.0, 2048.0, kmh(50.0))))
        assertTrue("graded ${d.stats.gradedM}", d.stats.gradedM > 2700)
        val (good, bad) = d.segments.filter { val m = Geo.distance(START, it.mid); m < 1400 || m > 1600 }.partition { Geo.distance(START, it.mid) < 1500 }
        assertTrue("${good.maxOf { it.roughness }} < ${bad.minOf { it.roughness }}", good.maxOf { it.roughness } < bad.minOf { it.roughness })
        assertTrue(d.segments.all { it.lengthM in 29.0..90.0 })
    }

    @Test fun `finds holes and places them on the map`() {
        val at = List(10) { 200.0 + 170 * it }
        for (v in listOf(25.0, 40.0, 60.0)) {
            val d = drive(VehicleType.CAR, straight(2000.0), listOf(Surface(0.0, 100.0, kmh(v))), at.map { Feature(it, HitKind.POTHOLE, 0.07, 0.8) })
            assertEquals("$v km/h", 10, d.stats.potholes)
            assertEquals(0, d.stats.speedBumps)
            d.hits.forEachIndexed { i, h -> assertEquals(at[i], Geo.distance(START, h.pos), 15.0) }
        }
    }

    @Test fun `every hole of a row counts, also on a bad street`() {
        val d = drive(VehicleType.CAR, straight(1200.0), listOf(Surface(0.0, 256.0, kmh(25.0))), List(12) { Feature(400.0 + 25 * it, HitKind.POTHOLE, 0.05, 0.8) })
        assertTrue("${d.stats}", d.hits.count { Geo.distance(START, it.pos) in 380.0..720.0 } >= 9)
    }

    @Test fun `climbing is told from falling`() {
        val d = drive(VehicleType.CAR, straight(2000.0), listOf(Surface(0.0, 64.0, kmh(30.0))), List(10) { Feature(200.0 + 170 * it, HitKind.BUMP, 0.06, 0.9) })
        assertTrue("${d.stats}", d.stats.potholes in 10..11 && d.stats.speedBumps >= 9)
    }

    @Test fun `cobblestones are a bad road and not a thousand holes`() {
        val d = drive(VehicleType.CAR, straight(3000.0), listOf(Surface(0.0, 4096.0, kmh(40.0))))
        assertTrue("${d.stats}", index(d) > 85 && d.stats.potholes <= 20)
    }

    @Test fun `picking up the phone makes no holes and no bad road`() {
        val road = listOf(Surface(0.0, 64.0, kmh(50.0)))
        val calm = drive(VehicleType.CAR, straight(3000.0), road)
        val d = drive(VehicleType.CAR, straight(3000.0), road, handling = listOf(Handling(40.0, 8.0), Handling(90.0, 3.0), Handling(150.0, 15.0)))
        assertEquals("${d.stats}", 0, d.stats.potholes)
        assertTrue("${index(calm)} ${index(d)}", abs(index(calm) - index(d)) <= 2)
        assertTrue("${d.stats.handledS}", d.stats.handledS in 26.0..50.0)
        assertTrue("${d.stats.coffee}", d.stats.coffee > 0.93)
        assertEquals(0.0, calm.stats.handledS, 0.0)
    }

    @Test fun `standing still grades nothing`() {
        val c = Collector(); val e = RideEngine(VehicleType.CAR, c)
        for (i in 0 until 6000) {
            val t = 1_000_000_000L + i * 10_000_000L
            e.onAccel(t, 0.0, 0.0, 9.81 + if (i % 700 == 0) 12.0 else 0.0)
            if (i % 100 == 0) e.onFix(Fix(t, START.lat, START.lon, 0.1, 5.0))
        }
        val s = e.finish()
        assertEquals(0, c.segments.size + c.hits.size); assertEquals(0.0, s.distanceM, 0.0); assertEquals(1.0, s.coffee, 0.0)
    }

    @Test fun `an old position at the start adds no kilometres`() {
        val e = RideEngine(VehicleType.CAR); val far = Geo.move(START, 0.0, 480.0)
        for (i in 0..30) { val p = if (i == 0) far else Geo.move(START, 90.0, i * 14.0); e.onFix(Fix(1_000_000_000L * (if (i == 0) 1 else i + 9), p.lat, p.lon, if (i == 0) 0.0 else 14.0, 5.0)) }
        val s = e.finish(); assertEquals(29 * 14.0, s.distanceM, 5.0); assertEquals(14.0, s.averageSpeed, 0.5)
    }

    @Test fun `works without a gyroscope`() {
        val c = Collector(); val e = RideEngine(VehicleType.CAR, c)
        val deaf = object : RideInput by e { override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) {} }
        rs.rupometar.core.sim.Simulator(straight(2000.0), VehicleType.CAR, listOf(Surface(0.0, 256.0, kmh(50.0))), listOf(Feature(1000.0, HitKind.POTHOLE, 0.08, 0.8))).run(deaf)
        val s = e.finish()
        assertEquals(50.0, Roughness.index(s.roughness, 1.0).toDouble(), 8.0); assertTrue("${s.potholes}", s.potholes in 1..4)
        assertEquals(1000.0, Geo.distance(START, c.hits.maxBy { it.severity }.pos), 15.0)
    }

    @Test fun `a tunnel without GPS is skipped`() {
        val c = Collector(); val e = RideEngine(VehicleType.CAR, c)
        val tunnel = object : RideInput by e { override fun onFix(fix: Fix) { val m = Geo.distance(START, fix.pos); if (m < 700 || m > 1300) e.onFix(fix) } }
        rs.rupometar.core.sim.Simulator(straight(2000.0), VehicleType.CAR, listOf(Surface(0.0, 256.0, kmh(50.0)))).run(tunnel)
        val s = e.finish()
        assertEquals(2000.0, s.distanceM, 80.0)
        assertTrue(c.segments.all { val m = Geo.distance(START, it.mid); m < 720 || m > 1280 }); assertTrue(s.gradedM > 1000)
    }

    @Test fun `corners, stops and climbing`() {
        val p1 = Geo.move(START, 90.0, 400.0); val p2 = Geo.move(p1, 0.0, 400.0); val p3 = Geo.move(p2, 90.0, 400.0)
        val d = drive(VehicleType.MOTORCYCLE, listOf(START, p1, p2, p3), listOf(Surface(0.0, 64.0, kmh(60.0))), stops = listOf(600.0))
        assertEquals(1200.0, d.stats.distanceM, 60.0)
        // Left at the first corner, right at the second, about atan(2.2 / 9.81)
        assertEquals("${d.stats}", 12.0, d.stats.maxLeanLeft, 4.0); assertEquals("${d.stats}", 12.0, d.stats.maxLeanRight, 4.0)
        assertTrue("${d.stats.ascentM}", d.stats.ascentM in 15.0..30.0)
        assertTrue(d.stats.durationS > d.stats.movingS + 5)
        assertEquals(60.0, d.stats.maxSpeed * 3.6, 3.0)
    }

    @Test fun `a lean in a long bend matches the physics`() {
        // 80 km/h in a bend of 120 m: atan(22.2^2 / 120 / 9.81) = 22.8 degrees; the simulator slows to 2.2 m/s2, so 12.6
        val bend = List(60) { Geo.offset(START, 120 * (1 - kotlin.math.cos(it * 0.05)), 120 * kotlin.math.sin(it * 0.05)) }
        val d = drive(VehicleType.MOTORCYCLE, bend, listOf(Surface(0.0, 64.0, kmh(80.0))))
        assertEquals("${d.stats}", 12.6, d.stats.maxLeanRight, 2.0); assertTrue(d.stats.maxLeanLeft < 2)
    }

    @Test fun `coffee survives good asphalt and not bad roads`() {
        fun cup(g: Double, holes: Int) = drive(VehicleType.CAR, straight(6000.0), listOf(Surface(0.0, g, kmh(50.0))), List(holes) { Feature(100.0 + 5800.0 / (holes + 1) * it, HitKind.POTHOLE, 0.08, 0.8) }, stops = listOf(2000.0, 4000.0)).stats.coffee
        val good = cup(64.0, 0); val worn = cup(400.0, 12); val bad = cup(2500.0, 30)
        assertTrue("$good $worn $bad", good > 0.93 && worn in 0.5..0.92 && bad in 0.05..0.6 && bad < worn)
    }

    @Test fun `a gap in the sensors does no harm`() {
        val c = Collector(); val e = RideEngine(VehicleType.CAR, c)
        val sleepy = object : RideInput by e {
            fun awake(t: Long) = (t / 1_000_000_000L) % 40 !in 20..25
            override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) { if (awake(tNs)) e.onAccel(tNs, x, y, z) }
            override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) { if (awake(tNs)) e.onGyro(tNs, x, y, z) }
        }
        rs.rupometar.core.sim.Simulator(straight(3000.0), VehicleType.CAR, listOf(Surface(0.0, 64.0, kmh(50.0)))).run(sleepy)
        val s = e.finish()
        assertEquals(0, s.potholes); assertTrue("${s.gradedM}", s.gradedM in 1800.0..2700.0); assertTrue(Roughness.index(s.roughness, 1.0) < 32)
    }

    @Test fun `calibration brings a hard car and a soft car together`() {
        fun map(d: Driven) = d.segments.groupBy { it.cell }.mapValues { e -> e.value.map { it.roughness }.average() }
        val road = List(6) { Surface(it * 700.0, listOf(64.0, 900.0, 200.0, 2000.0, 128.0, 500.0)[it], kmh(50.0)) }
        val soft = map(drive(VehicleType.CAR, straight(4200.0), road, hardness = 0.7)); val hard = map(drive(VehicleType.CAR, straight(4200.0), road, hardness = 1.8, seed = 5))
        fun mean(m: Map<Long, Double>, g: Double) = m.values.map { Roughness.index(it, g) }.average()
        assertTrue(mean(hard, 1.0) - mean(soft, 1.0) > 8)
        val g = Calibration.gain(VehicleType.CAR, hard, soft)
        assertEquals("gain $g", mean(soft, 1.0), mean(hard, g), 4.0)
    }

    @Test fun `without shared roads calibration stays close to the default`() {
        val own = (0 until 2000L).associateWith { 0.3 + it * 0.001 }
        assertTrue(Calibration.gain(VehicleType.CAR, own, emptyMap()) in 0.6..1.6)
        assertEquals(1.0, Calibration.gain(VehicleType.CAR, own.filterKeys { it < 50 }, emptyMap()), 0.0)
    }
}
