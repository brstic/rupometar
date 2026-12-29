package rs.rupometar.core

import rs.rupometar.core.sim.Feature
import rs.rupometar.core.sim.Handling
import rs.rupometar.core.sim.Simulator
import rs.rupometar.core.sim.Surface

val START = LatLon(44.8040, 20.4840)

fun straight(m: Double, bearing: Double = 70.0) = listOf(START, Geo.move(START, bearing, m))

class Driven(val stats: RideStats, val segments: List<Segment>, val hits: List<Hit>, val points: List<TrackPoint>)

class Collector : RideSink {
    val segments = ArrayList<Segment>(); val hits = ArrayList<Hit>(); val points = ArrayList<TrackPoint>()
    override fun onSegment(s: Segment) { segments += s }
    override fun onHit(h: Hit) { hits += h }
    override fun onTrackPoint(p: TrackPoint) { points += p }
}

fun drive(
    type: VehicleType, route: List<LatLon>, surfaces: List<Surface>, features: List<Feature> = emptyList(), stops: List<Double> = emptyList(),
    handling: List<Handling> = emptyList(), tilt: Triple<Double, Double, Double> = Triple(0.4, -0.7, 1.1), roadSeed: Long = 1, seed: Long = 1, hardness: Double = 1.0,
): Driven {
    val c = Collector()
    val e = RideEngine(type, c)
    Simulator(route, type, surfaces, features, stops, handling, tilt, roadSeed = roadSeed, seed = seed, hardness = hardness).run(e)
    return Driven(e.finish(), c.segments, c.hits, c.points)
}
