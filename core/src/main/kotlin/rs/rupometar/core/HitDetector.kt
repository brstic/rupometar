package rs.rupometar.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Finds short hard pushes in the vertical acceleration and tells falling from climbing. Works at a fixed 100 Hz.
 * The limits come from the first real rides: at 25 km/h a hole that everybody in the car feels is a push of 0.2 to 0.4 g.
 */
internal class HitDetector(private val type: VehicleType) {
    class Candidate(val peakNs: Long, val kind: HitKind, val peak: Double)

    /** The usual shaking of this road (squared), so that cobblestones are not thousands of holes. */
    private var usual = QUIET

    private var open = false
    private var startNs = 0L
    private var lastLoudNs = 0L
    private var limit = 0.0
    private var peak = 0.0
    private var peakNs = 0L

    /** The last 0.3 s, because a wheel starts to climb or fall before the push is hard. */
    private val before = DoubleArray(30)
    private var at = 0
    private val wave = DoubleArray(before.size + 20)
    private var waveSize = 0

    fun reset() { usual = QUIET; open = false; before.fill(0.0) }

    /** [learn] is false while the car stands or somebody holds the phone: that says nothing about the road. */
    fun step(tNs: Long, v: Double, speed: Double, learn: Boolean = true): Candidate? {
        val rms = sqrt(usual)
        val clipped = min(abs(v), 3 * rms)
        if (learn) usual += (clipped * clipped - usual) * (DT / 10.0)

        var result: Candidate? = null
        if (!open) {
            val threshold = max(MIN_PUSH / type.gain * sqrt(max(speed, 5.5) / MIN_PUSH_SPEED), ABOVE_USUAL * rms)
            if (abs(v) > threshold) {
                open = true; startNs = tNs; lastLoudNs = tNs; limit = threshold; peak = v; peakNs = tNs
                for (i in before.indices) wave[i] = before[(at + i) % before.size]
                waveSize = before.size
                wave[waveSize++] = v
            }
        } else {
            if (waveSize < wave.size) wave[waveSize++] = v
            if (abs(v) > abs(peak)) { peak = v; peakNs = tNs }
            // The second axle hits about as hard as the first. The road's own noise must not keep the event open.
            if (abs(v) > max(limit * 0.7, abs(peak) * 0.4)) lastLoudNs = tNs
            val otherAxle = (type.wheelbase / max(speed, 2.0) + 0.12).coerceIn(0.2, 0.9)
            val quiet = (tNs - lastLoudNs) / 1e9
            val length = (tNs - startNs) / 1e9
            // On a really bad road one hole follows another without a break: each stretch as long as this counts as one
            if (quiet > otherAxle || length > 1.2) { open = false; result = Candidate(peakNs, kind(), abs(peak)) }
        }
        before[at] = v; at = (at + 1) % before.size
        return result
    }

    /** A wheel falls into a hole before it hits the far edge, and climbs a bump before it drops. */
    private fun kind(): HitKind {
        var biggest = 0.0
        for (i in 0 until waveSize) biggest = max(biggest, abs(wave[i]))
        val first = (0 until waveSize).firstOrNull { abs(wave[it]) > 0.3 * biggest } ?: return HitKind.POTHOLE
        return if (wave[first] > 0) HitKind.BUMP else HitKind.POTHOLE
    }

    private companion object {
        /** Lower finds holes that are only noise of a rough road, higher finds nothing on a really bad street. */
        const val ABOVE_USUAL = 3.6
        const val DT = 1 / RideEngine.RATE
        /** At [MIN_PUSH_SPEED]; the same hole pushes harder when it is driven over faster. */
        const val MIN_PUSH = 2.0
        const val MIN_PUSH_SPEED = 25 / 3.6
        const val QUIET = 0.16
    }
}
