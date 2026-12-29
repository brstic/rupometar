package rs.rupometar.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import rs.rupometar.app.ui.Daytime
import rs.rupometar.app.ui.stillScene
import java.io.File
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rs.rupometar.app.data.RideBuffer
import rs.rupometar.app.ride.RideService
import rs.rupometar.app.ride.Source
import rs.rupometar.core.Fix
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.RawRideWriter
import rs.rupometar.core.RideEngine
import rs.rupometar.core.RideInput
import rs.rupometar.core.VehicleType
import rs.rupometar.core.sim.Feature
import rs.rupometar.core.sim.Simulator
import rs.rupometar.core.sim.Surface
import java.util.Random

/**
 * Only in the debug build. Fills the app without driving:
 *   adb shell am start -n rs.rupometar.app.dev/rs.rupometar.app.DemoActivity --es do history   (a few weeks of simulated rides)
 *   ... --es do live       (the next ride that is started is simulated)
 *   ... --es do real       (back to the sensors)
 *   ... --es do offer      (the notification that comes when the car's Bluetooth connects, 15 seconds later)
 *   ... --es do soak       (a real recording with the phone lying still, also over the lock screen: no auto-stop)
 *   ... --es do stop       (ends the ride and turns the auto-stop on again)
 */
class DemoActivity : ComponentActivity() {
    private var soak = false

    /** Android lets the service use the location only when it is started from something on the screen. */
    override fun onResume() {
        super.onResume()
        if (!soak) return
        soak = false
        app.scope.launch {
            if (app.prefs.now.vehicle == 0L) app.repo.addVehicle("Proba", VehicleType.CAR)
            app.prefs.set { it.copy(welcomed = true, autoStop = false) }
            RideService.start(this@DemoActivity, app.prefs.now.vehicle)
            delay(4000); finish()
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        when (intent.getStringExtra("do")) {
            "history" -> app.scope.launch { Demo.history(app); Log.i("Rupometar", "Demo history is ready") }
            "live" -> Source.replacement = { _, type -> Demo.Live(type) }
            "real" -> Source.replacement = null
            "cover" -> { File(filesDir, "cover.png").outputStream().use { Demo.cover(this).compress(Bitmap.CompressFormat.PNG, 100, it) }; finish(); return }
            "soak" -> { soak = true; setShowWhenLocked(true); setTurnScreenOn(true); return }
            "stop" -> { app.prefs.set { it.copy(autoStop = true) }; RideService.stop(this); finish(); return }
            "offer" -> {
                app.scope.launch { delay(15_000); app.repo.dao.vehicleList().firstOrNull()?.let { RideService.offer(app, it) } }
                finish(); return
            }
        }
        startActivity(Intent(this, MainActivity::class.java)); finish()
    }
}

object Demo {
    /** The wide picture on top of the store page. */
    fun cover(c: Context): Bitmap {
        val b = Bitmap.createBitmap(1024, 500, Bitmap.Config.ARGB_8888); val canvas = Canvas(b)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(1024f, 500f)) { stillScene(9.75f, VehicleType.CAR, Daytime.EVENING, 0.85f) }
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ResourcesCompat.getFont(c, R.font.overpass); fontVariationSettings = "'wght' 900"; textSize = 104f; color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; setShadowLayer(1f, 0f, 10f, 0xFF0A0E22.toInt()) }
        canvas.drawText(c.getString(R.string.app_name).removeSuffix(" dev"), 512f, 116f, brush)
        return b
    }

    // Along real streets of Belgrade, roughly
    private val home = LatLon(44.8053, 20.4781)
    private val boulevard = listOf(home, LatLon(44.80437, 20.48056), LatLon(44.80246, 20.48425), LatLon(44.79935, 20.48980), LatLon(44.79757, 20.49420), LatLon(44.79581, 20.49872), LatLon(44.79305, 20.50543), LatLon(44.79046, 20.51170), LatLon(44.78770, 20.51790))
    private val south = listOf(home, LatLon(44.80258, 20.47800), LatLon(44.79960, 20.47730), LatLon(44.79640, 20.47590), LatLon(44.79300, 20.47600), LatLon(44.78990, 20.47990), LatLon(44.78800, 20.48800), LatLon(44.78650, 20.49800), LatLon(44.78700, 20.50900), LatLon(44.78770, 20.51790))

    private fun simulator(route: Int, type: VehicleType, seed: Long, startNs: Long): Simulator {
        val line = when (route) { 0 -> boulevard; 1 -> south; else -> boulevard.reversed() }
        val r = Random(route * 100L + 3)
        val speed = if (type == VehicleType.BICYCLE) 5.5 else 13.0
        val surfaces = List(9) { Surface(it * 420.0, listOf(64.0, 180.0, 1400.0, 500.0, 90.0, 2600.0, 300.0, 800.0, 120.0)[(it + route * 2) % 9], speed) }
        val features = List(9) { Feature(330.0 + it * 370 + r.nextInt(120), if (it % 5 == 3) HitKind.BUMP else HitKind.POTHOLE, 0.045 + 0.055 * r.nextDouble(), 0.6 + 0.4 * r.nextDouble()) }
        return Simulator(line, type, surfaces, features, stopsM = listOf(900.0, 2300.0), roadSeed = route + 1L, seed = seed, startNs = startNs)
    }

    /** Nine rides over the last five weeks, counted by the same code as real ones. */
    suspend fun history(app: App) {
        val repo = app.repo
        if (app.prefs.now.vehicle == 0L) repo.addVehicle("Punto", VehicleType.CAR)
        val car = repo.dao.vehicle(app.prefs.now.vehicle)!!
        val now = System.currentTimeMillis()
        listOf(38 to 0, 33 to 1, 26 to 2, 20 to 0, 13 to 0, 9 to 1, 5 to 0, 2 to 2, 0 to 0).forEachIndexed { i, (daysAgo, route) ->
            val start = now - daysAgo * 86_400_000L - (9 - i) * 1_200_000L - 1_800_000
            val raw = "$start.rupo"; val id = repo.startRide(car, start, raw)
            val buffer = RideBuffer(start - 1000); val engine = RideEngine(car.type, buffer)
            RawRideWriter(repo.rawFile(raw).outputStream(), car.type).use { w ->
                simulator(route, car.type, i + 10L, 1_000_000_000L).run(object : RideInput {
                    override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) { engine.onAccel(tNs, x, y, z); w.onAccel(tNs, x, y, z) }
                    override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) { engine.onGyro(tNs, x, y, z); w.onGyro(tNs, x, y, z) }
                    override fun onFix(fix: Fix) { engine.onFix(fix); w.onFix(fix) }
                    override fun onPressure(tNs: Long, hPa: Double) { engine.onPressure(tNs, hPa); w.onPressure(tNs, hPa) }
                    override fun onTouch(tNs: Long) { engine.onTouch(tNs); w.onTouch(tNs) }
                })
            }
            val stats = engine.finish()
            repo.save(id, buffer.take(), stats, start + (stats.durationS * 1000).toLong())
            repo.finishRide(id)
        }
    }

    /** A simulated ride in real time. */
    class Live(private val type: VehicleType) : Source {
        @Volatile private var running = false
        override fun start(out: RideInput, handler: Handler) {
            running = true
            val begin = SystemClock.elapsedRealtimeNanos()
            Thread {
                fun pass(f: () -> Unit) { if (running) handler.post(f) }
                try {
                    simulator(0, type, 77, begin).run(object : RideInput {
                        override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) = pass { out.onAccel(tNs, x, y, z) }
                        override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) = pass { out.onGyro(tNs, x, y, z) }
                        override fun onFix(fix: Fix) = pass { out.onFix(fix) }
                        override fun onPressure(tNs: Long, hPa: Double) = pass { out.onPressure(tNs, hPa) }
                        override fun onTouch(tNs: Long) {}
                    }) { t ->
                        if (!running) throw InterruptedException()
                        Thread.sleep(maxOf(0L, (begin / 1_000_000 + (t * 1000).toLong()) - SystemClock.elapsedRealtime()))
                    }
                } catch (_: InterruptedException) {}
            }.start()
        }
        override fun stop() { running = false }
    }
}
