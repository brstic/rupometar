package rs.rupometar.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** Plays real recordings (*.rupo in rides/ at the root of the project, never in git) through today's algorithm and says what it found. */
class ReplayTest {
    private class Watch(val to: RideInput) : RideInput {
        class Gaps { var n = 0; var first = 0L; var last = 0L; var longest = 0L; var long = 0
            fun at(t: Long, limitMs: Long) { if (n++ == 0) first = t else { val g = t - last; if (g > longest) longest = g; if (g > limitMs * 1_000_000) long++ }; last = t }
            fun say(name: String, limitMs: Long) = "%-6s %8d zapisa, %6.1f Hz, najduža pauza %d ms, dužih od %d ms: %d".format(Locale.ROOT, name, n, if (last > first) (n - 1) * 1e9 / (last - first) else 0.0, longest / 1_000_000, limitMs, long)
        }
        val accel = Gaps(); val gyro = Gaps(); val gps = Gaps()
        override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) { accel.at(tNs, 100); to.onAccel(tNs, x, y, z) }
        override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) { gyro.at(tNs, 100); to.onGyro(tNs, x, y, z) }
        override fun onFix(fix: Fix) { gps.at(fix.tNs, 3000); to.onFix(fix) }
        override fun onPressure(tNs: Long, hPa: Double) = to.onPressure(tNs, hPa)
        override fun onTouch(tNs: Long) = to.onTouch(tNs)
    }

    @Test fun `real recordings`() {
        val files = File("../rides").listFiles { f -> f.extension == "rupo" }.orEmpty().sorted()
        assumeTrue("No recordings in rides/", files.isNotEmpty())
        for (f in files) {
            val type = f.inputStream().use { RawRideWriter.vehicle(it) }
            val c = Collector(); val e = RideEngine(type, c); val w = Watch(e)
            f.inputStream().use { RawRideWriter.play(it, w) }
            val s = e.finish()
            println("\n== ${f.name} ($type, ${f.length() / 1024} KB)")
            println(w.accel.say("ubrz.", 100)); println(w.gyro.say("žiro", 100)); println(w.gps.say("GPS", 3000))
            println("%.1f km, %.0f min, indeks %d, ocenjeno %.0f%%, u ruci %.0f s, kafa %.0f%%, udaraca %d, od toga izbočina %d".format(Locale.ROOT, s.distanceM / 1000, s.durationS / 60,
                Roughness.index(s.roughness, 1.0), 100 * s.gradedM / maxOf(1.0, s.distanceM), s.handledS, s.coffee * 100, s.potholes, s.speedBumps))
            println("deonice: " + c.segments.joinToString(" ") { "${Roughness.index(it.roughness, 1.0)}" })
            for (h in c.hits) println("%6.0f s  %-10s %.2f g pri %.0f km/h  %.5f, %.5f".format(Locale.ROOT, (h.tNs - w.accel.first) / 1e9, h.kind, h.peakG, h.speed * 3.6, h.pos.lat, h.pos.lon))
        }
    }
}
