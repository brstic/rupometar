package rs.rupometar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private val stats = RideStats(gradedM = 8000.0, distanceM = 9000.0, coffee = 0.8)

    @Test fun `speed and holes never bring points`() {
        val p = Points.of(stats, 30)
        assertEquals(p, Points.of(stats.copy(maxSpeed = 70.0, movingS = 60.0, potholes = 99, maxHitG = 5.0, brakes = 20, maxLeanLeft = 60.0, maxHorizontalG = 1.0), 30))
        assertEquals(60 + 24 + 32 + 10, p.total)
        assertEquals(0, Points.of(stats.copy(handledS = 20.0), 30).handsOff)
        assertTrue(Points.of(stats.copy(coffee = 0.2), 30).total < p.total)
    }

    @Test fun `no mission rewards speed or holes`() {
        assertEquals(setOf("rides", "km", "newCells", "newStreets", "oldCells", "fullCupRides", "handsOffRides", "calmRides"), WeekStats::class.java.declaredFields.map { it.name }.filter { !it.startsWith("$") }.toSet())
    }

    @Test fun `levels grow`() {
        assertEquals(1, Levels.of(0)); assertEquals(1, Levels.of(99)); assertEquals(2, Levels.of(100)); assertEquals(Levels.COUNT, Levels.of(1_000_000))
        for (l in 2..Levels.COUNT) assertTrue(Levels.need(l) - Levels.need(l - 1) >= 100)
        assertEquals(0.5f, Levels.progress(50), 0.01f); assertEquals(1f, Levels.progress(1_000_000), 0f)
    }

    @Test fun `stars are for the coffee that arrived`() {
        assertEquals(listOf(1, 1, 2, 2, 3, 3), listOf(0.0, 0.49, 0.5, 0.79, 0.8, 1.0).map { Stars.of(it) })
    }

    @Test fun `three missions a week, the same all week`() {
        for (w in 2900L..2960L) { val m = Mission.ofWeek(w); assertEquals(3, m.toSet().size); assertEquals(m, Mission.ofWeek(w)) }
        assertTrue((2900L..2960L).map { Mission.ofWeek(it) }.toSet().size > 10)
        assertTrue(Mission.NEW_ROAD.done(WeekStats(newCells = 100))); assertEquals(0.25, Mission.NEW_ROAD.progress(WeekStats(newCells = 25)), 1e-9)
    }

    @Test fun `driving the same road again is not new road`() {
        val m = RoadMemory(); for (i in 0 until 40) m.add(Geo.move(START, 90.0, i * 52.0), 90.0)
        for (i in 0 until 39) assertTrue("$i", m.knows(Geo.move(Geo.move(START, 90.0, i * 52.0 + 23), 0.0, 6.0), 272.0))
        assertFalse("a side street", m.knows(Geo.move(Geo.move(START, 90.0, 500.0), 0.0, 30.0), 0.0)); assertFalse("the next street", m.knows(Geo.move(START, 0.0, 70.0), 90.0))
    }

    private fun hit(p: LatLon, bearing: Double = 90.0, kind: HitKind = HitKind.POTHOLE) = Hit(1, p, bearing, kind, 1.0, 1.0, 10.0)

    @Test fun `the same hole is recognised, its neighbours are not`() {
        val known = listOf(KnownHole(1, START, 90.0, HitKind.POTHOLE), KnownHole(2, Geo.move(START, 90.0, 40.0), 90.0, HitKind.POTHOLE))
        assertEquals(1L, Rupodex.match(hit(Geo.move(START, 45.0, 9.0)), known)?.id)
        assertEquals(2L, Rupodex.match(hit(Geo.move(START, 90.0, 33.0)), known)?.id)
        assertNull(Rupodex.match(hit(Geo.move(START, 90.0, 20.0)), known))
        assertNull(Rupodex.match(hit(START, 270.0), known)); assertEquals(1L, Rupodex.match(hit(START, kind = HitKind.BUMP), known)?.id)
    }

    @Test fun `driving past a hole`() {
        val hole = KnownHole(1, START, 90.0, HitKind.POTHOLE)
        val west = Geo.move(START, 270.0, 30.0); val east = Geo.move(START, 90.0, 30.0)
        assertTrue(Rupodex.passed(hole, listOf(west, east))); assertFalse(Rupodex.passed(hole, listOf(east, west)))
        assertFalse(Rupodex.passed(hole, listOf(Geo.move(west, 0.0, 40.0), Geo.move(east, 0.0, 40.0))))
    }

    @Test fun `names stay the same and differ between holes`() {
        val a = List(20) { "A$it" }; val b = List(20) { "B$it" }
        assertEquals(Rupodex.name(5, a, b), Rupodex.name(5, a, b))
        val names = List(100) { Rupodex.name(Rupodex.seed(Geo.move(START, 90.0, it * 60.0)), a, b) }
        assertTrue("${names.toSet().size}", names.toSet().size > 70); assertNotEquals(names[0], names[1])
    }

    @Test fun `rarity and grades cover the whole scale`() {
        assertEquals(Rarity.LITTLE, Rarity.of(0.0)); assertEquals(Rarity.CRATER, Rarity.of(9.0)); assertEquals(Rarity.BIG, Rarity.of(0.85))
        assertEquals(Grade.GLASS, Grade.of(0)); assertEquals(Grade.MOON, Grade.of(100))
        for (i in 1..98) assertEquals(i.toDouble(), Roughness.index(Roughness.fromIndex(i) + 1e-9, 1.0).toDouble(), 1.0)
    }

    @Test fun `routes are grouped by their ends and split by the way`() {
        val work = Geo.move(START, 90.0, 4000.0); val north = (0L until 100).toSet(); val south = (50L until 150).toSet()
        val rides = listOf(
            RouteRide(1, START, work, north), RouteRide(2, Geo.move(START, 0.0, 100.0), work, south), RouteRide(3, START, work, north - 5L),
            RouteRide(4, work, START, north), RouteRide(5, START, START, north),
        )
        val g = Routes.group(rides); assertEquals(1, g.size); assertEquals(listOf(1L, 2L, 3L), g[0].map { it.id })
        assertEquals(listOf(listOf(1L, 3L), listOf(2L)), Routes.variants(g[0]).map { v -> v.map { it.id } })
    }
}
