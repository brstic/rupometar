package rs.rupometar.app.ride

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import androidx.core.content.ContextCompat
import rs.rupometar.core.Fix
import rs.rupometar.core.RideInput
import rs.rupometar.core.VehicleType
import kotlin.math.abs

/** Where the measurements come from. Everything is delivered on the thread of the handler. */
interface Source {
    fun start(out: RideInput, handler: Handler)
    fun stop()

    companion object {
        /** The debug build may put a simulated ride here. */
        var replacement: ((Context, VehicleType) -> Source?)? = null

        fun of(context: Context, type: VehicleType): Source = replacement?.invoke(context, type) ?: PhoneSource(context)
    }
}

/** The real sensors and the GPS receiver. */
class PhoneSource(private val context: Context) : Source, SensorEventListener, LocationListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val locations = context.getSystemService(LocationManager::class.java)
    private lateinit var out: RideInput

    /** Some phones stamp sensor events with a clock that stops during sleep. GPS never does. */
    private val shift = HashMap<Int, Long>()

    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = out.onTouch(SystemClock.elapsedRealtimeNanos())
    }

    @SuppressLint("MissingPermission") // The service checks it before it starts
    override fun start(out: RideInput, handler: Handler) {
        this.out = out
        for ((type, period) in listOf(Sensor.TYPE_ACCELEROMETER to 10_000, Sensor.TYPE_GYROSCOPE to 10_000, Sensor.TYPE_PRESSURE to 1_000_000))
            sensors.getDefaultSensor(type)?.let { sensors.registerListener(this, it, period, 200_000, handler) }
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, handler.looper)
        ContextCompat.registerReceiver(context, unlock, IntentFilter(Intent.ACTION_USER_PRESENT), null, handler, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun stop() {
        sensors.unregisterListener(this)
        locations.removeUpdates(this)
        context.unregisterReceiver(unlock)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val offset = shift.getOrPut(e.sensor.type) {
            val d = SystemClock.elapsedRealtimeNanos() - e.timestamp
            if (abs(d) < 3_000_000_000L) 0L else d
        }
        val t = e.timestamp + offset
        val v = e.values
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> out.onAccel(t, v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
            Sensor.TYPE_GYROSCOPE -> out.onGyro(t, v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
            Sensor.TYPE_PRESSURE -> out.onPressure(t, v[0].toDouble())
        }
    }

    override fun onAccuracyChanged(s: Sensor, accuracy: Int) {}

    override fun onLocationChanged(l: Location) = out.onFix(
        Fix(
            l.elapsedRealtimeNanos, l.latitude, l.longitude, if (l.hasSpeed()) l.speed.toDouble() else Double.NaN,
            if (l.hasAccuracy()) l.accuracy.toDouble() else 100.0, if (l.hasAltitude()) l.altitude else Double.NaN,
        ),
    )

    override fun onProviderDisabled(provider: String) {}
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Only for old Android") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
}
