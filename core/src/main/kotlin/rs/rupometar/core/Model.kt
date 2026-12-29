package rs.rupometar.core

/** What the phone rides in. Decides the limits of the measurement, before the vehicle is calibrated. */
enum class VehicleType(
    /** Below this speed (m/s) the road is not graded. */
    val minSpeed: Double,
    /** Multiplies the vibration so that vehicle types are roughly comparable. */
    val gain: Double,
    /** Distance between the axles, m: the second wheel's hit belongs to the same hole. */
    val wheelbase: Double,
    val leans: Boolean,
    /** Tilting faster than this (rad/s) is a hand and not the vehicle. */
    val handTilt: Double,
) {
    CAR(15 / 3.6, 1.0, 2.6, false, 1.0),
    MOTORCYCLE(15 / 3.6, 0.85, 1.45, true, 2.2),
    BICYCLE(8 / 3.6, 0.5, 1.05, true, 2.2),
    BUS(15 / 3.6, 1.1, 5.5, false, 1.0),
}

class Fix(
    val tNs: Long,
    val lat: Double,
    val lon: Double,
    /** m/s, NaN if the receiver did not give it. */
    val speed: Double,
    val accuracy: Double,
    val altitude: Double = Double.NaN,
) {
    val pos get() = LatLon(lat, lon)
}

/** About 50 m of road with its vibration, already corrected for speed but not for the vehicle. */
data class Segment(
    val startNs: Long,
    val path: List<LatLon>,
    val lengthM: Double,
    val speed: Double,
    /** Vertical vibration in m/s2 as it would be at 50 km/h. */
    val roughness: Double,
) {
    val mid: LatLon get() = path[path.size / 2]
    val cell: Long get() = Cells.of(mid)
    val bearing: Double get() = Geo.bearing(path.first(), path.last())
}

/**
 * The phone can tell falling from climbing, but not what was climbed. The first real rides had bumps and no speed bump at all
 * where every climb was called one, so [SPEED_BUMP] is only what a person says.
 */
enum class HitKind { POTHOLE, BUMP, SPEED_BUMP }

/** One hole or one speed bump, driven over once. */
data class Hit(
    val tNs: Long,
    val pos: LatLon,
    val bearing: Double,
    val kind: HitKind,
    /** The strongest push, in g, as measured. */
    val peakG: Double,
    /** The same corrected to 50 km/h, for comparing holes. */
    val severity: Double,
    val speed: Double,
)

data class TrackPoint(
    val tNs: Long,
    val lat: Double,
    val lon: Double,
    val altitude: Double,
    val speed: Double,
    /** Degrees, negative to the left. Zero for vehicles that do not lean. */
    val lean: Double,
)

enum class Maneuver { BRAKE, ACCELERATION, CORNER }

data class RideStats(
    val distanceM: Double = 0.0,
    val durationS: Double = 0.0,
    val movingS: Double = 0.0,
    val maxSpeed: Double = 0.0,
    val ascentM: Double = 0.0,
    /** Mean of the graded road, weighted by length. NaN when nothing was graded. */
    val roughness: Double = Double.NaN,
    val gradedM: Double = 0.0,
    val potholes: Int = 0,
    /** How many of the [potholes] began with a climb. */
    val speedBumps: Int = 0,
    val maxHitG: Double = 0.0,
    val maxHorizontalG: Double = 0.0,
    val brakes: Int = 0,
    val accelerations: Int = 0,
    val corners: Int = 0,
    val maxLeanLeft: Double = 0.0,
    val maxLeanRight: Double = 0.0,
    /** What is left in the cup, 0..1. */
    val coffee: Double = 1.0,
    /** Seconds in which the phone was in somebody's hand while moving. */
    val handledS: Double = 0.0,
) {
    val averageSpeed: Double get() = if (movingS > 0) distanceM / movingS else 0.0
}

/** What the screen shows during a ride. */
data class LiveState(
    val stats: RideStats = RideStats(),
    val speed: Double = 0.0,
    /** Vibration right now, m/s2, not corrected. */
    val shake: Double = 0.0,
    val lean: Double = 0.0,
    val hasGps: Boolean = false,
    val handled: Boolean = false,
    /** How far the coffee is leaning to the rim, 0..1. */
    val slosh: Double = 0.0,
)
