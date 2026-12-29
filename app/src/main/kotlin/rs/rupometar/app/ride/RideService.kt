package rs.rupometar.app.ride

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.sqlite.SQLiteException
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import rs.rupometar.app.MainActivity
import rs.rupometar.app.R
import rs.rupometar.app.app
import rs.rupometar.app.data.RideBuffer
import rs.rupometar.app.data.Vehicle
import rs.rupometar.core.Fix
import rs.rupometar.core.LiveState
import rs.rupometar.core.RawRideWriter
import rs.rupometar.core.RideEngine
import rs.rupometar.core.RideInput
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Measures while the phone is in a pocket. Exactly one ride at a time; screens follow [live]. */
class RideService : Service() {
    class Live(val rideId: Long, val vehicle: Vehicle, val startMs: Long, val state: LiveState)
    sealed interface Ended { class Kept(val rideId: Long) : Ended; data object TooShort : Ended; data object NoRoom : Ended }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val thread = HandlerThread("ride", android.os.Process.THREAD_PRIORITY_FOREGROUND)
    private lateinit var handler: Handler
    private var wake: PowerManager.WakeLock? = null
    private var ride: Recording? = null
    private var starting = false
    /** The last ride is still being counted. */
    @Volatile private var ending = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        thread.start()
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> start(intent.getLongExtra(VEHICLE, 0))
            STOP -> if (ride != null) finish() else if (!starting) stopSelf()
            CAR_LEFT -> ride?.leaveSoon() ?: run { if (!starting) stopSelf() }
            CAR_BACK -> ride?.stay() ?: run { if (!starting) stopSelf() }
            else -> if (ride == null && !starting) stopSelf()
        }
        // Started again by the system it could not use the location; the ride is saved and counted on the next opening of the app
        return START_NOT_STICKY
    }

    private fun start(vehicleId: Long) {
        // Android wants the notification at once, even when there is nothing to do
        if (!goForeground()) { stopSelf(); return }
        if (ride != null || starting || ending) return
        starting = true
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rupometar:ride").apply { acquire(MAX_RIDE_MS) }
        scope.launch {
            val v = app.repo.dao.vehicle(vehicleId) ?: app.repo.dao.vehicleList().firstOrNull()
            if (v == null) { stopEverything(); return@launch }
            val startMs = System.currentTimeMillis()
            val raw = if (app.prefs.now.keepRaw) "$startMs.rupo" else null
            val r = Recording(app.repo.startRide(v, startMs, raw), v, startMs, raw)
            ride = r; starting = false
            liveFlow.value = Live(r.rideId, v, startMs, LiveState())
            handler.post { r.begin() }
            r.watch()
        }
    }

    private fun goForeground(): Boolean = try {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) throw SecurityException("No location permission")
        ServiceCompat.startForeground(this, NOTE_RIDE, note(liveFlow.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        true
    } catch (e: SecurityException) {
        refuse(e); false
    }

    /**
     * Android would not let the measuring start from here, but from an open app it will. A service that was asked to be in the foreground
     * and never was is a crash, so it goes there for a moment as one that needs nothing.
     */
    private fun refuse(e: Exception) {
        Log.w(TAG, "Could not start in the background", e)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        ServiceCompat.startForeground(this, NOTE_RIDE, note(null), type)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notify(this, NOTE_OFFER, NotificationCompat.Builder(this, CHANNEL_OFFER).setSmallIcon(R.drawable.ic_cup).setAutoCancel(true)
            .setContentTitle(getString(R.string.note_open_title)).setContentText(getString(R.string.note_open_text)).setContentIntent(open(this, null)).build())
    }

    private inner class Recording(val rideId: Long, val vehicle: Vehicle, val startMs: Long, val raw: String?) {
        private val buffer = RideBuffer(System.currentTimeMillis() - SystemClock.elapsedRealtime())
        private val engine = RideEngine(vehicle.type, buffer)
        private val source = Source.of(this@RideService, vehicle.type)
        private var writer: RawRideWriter? = null
        private var watching: Job? = null
        private var leaving: Job? = null
        private var movedAt = SystemClock.elapsedRealtime()
        private var touched = 0L

        fun begin() {
            if (raw != null) try { writer = RawRideWriter(app.repo.rawFile(raw).outputStream(), vehicle.type) } catch (e: IOException) { Log.w(TAG, "No raw recording", e) }
            touchFlow = { SystemClock.elapsedRealtimeNanos().let { t -> handler.post { input.onTouch(t) } } }
            source.start(input, handler)
        }

        /** To the engine and to the file. A full disk stops the file, not the ride. */
        private val input = object : RideInput {
            private fun both(f: (RideInput) -> Unit) {
                f(engine)
                try { writer?.let(f) } catch (e: IOException) { Log.w(TAG, "Raw recording stopped", e); closeWriter() }
            }
            override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) = both { it.onAccel(tNs, x, y, z) }
            override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) = both { it.onGyro(tNs, x, y, z) }
            override fun onFix(fix: Fix) { both { it.onFix(fix) }; if (fix.speed > 1.5) movedAt = SystemClock.elapsedRealtime() }
            override fun onPressure(tNs: Long, hPa: Double) = both { it.onPressure(tNs, hPa) }
            override fun onTouch(tNs: Long) { if (tNs - touched > 400_000_000L) { touched = tNs; both { it.onTouch(tNs) } } }
        }

        private fun closeWriter() { try { writer?.close() } catch (_: IOException) {}; writer = null }

        fun watch() {
            watching = scope.launch {
                var n = 0
                while (isActive) {
                    delay(250); n++
                    handler.post { liveFlow.value = Live(rideId, vehicle, startMs, engine.live) }
                    if (n % 20 == 0) {
                        save()
                        notify(this@RideService, NOTE_RIDE, note(liveFlow.value))
                    }
                    if (app.prefs.now.autoStop && SystemClock.elapsedRealtime() - movedAt > STILL_MS) { finish(); return@launch }
                }
            }
        }

        private suspend fun save() {
            // The engine belongs to the sensor thread; flushing the file there too keeps it whole
            val stats = onThread { try { writer?.flush() } catch (_: IOException) {}; engine.stats }
            val batch = buffer.take()
            try { app.repo.save(rideId, batch, stats, System.currentTimeMillis()) } catch (e: SQLiteException) { Log.w(TAG, "Not saved, will try again", e); buffer.back(batch) }
        }

        private fun <T> onThread(f: () -> T): T {
            var result: Result<T>? = null; val done = CountDownLatch(1)
            handler.post { result = runCatching(f); done.countDown() }
            if (!done.await(20, TimeUnit.SECONDS)) throw IllegalStateException("Sensor thread is stuck")
            return result!!.getOrThrow()
        }

        fun leaveSoon() {
            if (leaving != null) return
            leaving = scope.launch { delay(CAR_LEFT_MS); finish() }
        }
        fun stay() { leaving?.cancel(); leaving = null }

        suspend fun end(): Boolean {
            // A state that arrives after the end would show a ride that does not exist
            watching?.cancelAndJoin()
            touchFlow = null
            val stats = onThread { source.stop(); val s = engine.finish(); closeWriter(); s }
            app.repo.save(rideId, buffer.take(), stats, System.currentTimeMillis())
            return app.repo.finishRide(rideId)
        }
    }

    @Synchronized private fun finish() {
        val r = ride ?: return
        ride = null; ending = true
        app.scope.launch {
            // Without room on the phone the ride stays as last saved and is counted on a later opening of the app
            val end = try { if (r.end()) Ended.Kept(r.rideId) else Ended.TooShort } catch (e: SQLiteException) { Log.w(TAG, "No room for the end of the ride", e); Ended.NoRoom }
            liveFlow.value = null
            endedFlow.emit(end)
            if (end is Ended.Kept && !onScreen()) doneNote(r.rideId)
            stopEverything()
        }
    }

    private fun stopEverything() {
        starting = false; ending = false
        wake?.let { if (it.isHeld) it.release() }; wake = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // Normally the ride is over by now. If the system insists, save what there is.
        ride?.let { r -> ride = null; try { runBlocking { r.end() } } catch (e: RuntimeException) { Log.w(TAG, "Ride not closed", e) }; liveFlow.value = null }
        wake?.let { if (it.isHeld) it.release() }
        scope.coroutineContext[Job]?.cancel()
        thread.quitSafely()
        super.onDestroy()
    }

    private fun note(l: Live?): Notification {
        val s = l?.state?.stats
        val text = if (s == null || s.gradedM < 50) getString(R.string.note_ride_waiting)
        else getString(R.string.note_ride_text, (s.coffee * 100).roundToInt(), resources.getQuantityString(R.plurals.holes, s.potholes, s.potholes))
        val stop = PendingIntent.getService(this, 2, Intent(this, RideService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_RIDE).setSmallIcon(R.drawable.ic_cup).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentTitle(getString(R.string.note_ride_title)).setContentText(text).setWhen(l?.startMs ?: System.currentTimeMillis()).setUsesChronometer(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open(this, null)).addAction(0, getString(R.string.finish), stop).build()
    }

    /** Whoever is looking at the app sees the result there. */
    private fun onScreen() = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private suspend fun doneNote(rideId: Long) {
        val r = app.repo.dao.ride(rideId) ?: return
        notify(this, NOTE_DONE, NotificationCompat.Builder(this, CHANNEL_OFFER).setSmallIcon(R.drawable.ic_cup).setAutoCancel(true)
            .setContentTitle(getString(R.string.note_done_title)).setContentIntent(open(this, rideId))
            .setContentText(getString(R.string.note_ride_text, (r.stats.coffee * 100).roundToInt(), resources.getQuantityString(R.plurals.holes, r.stats.potholes, r.stats.potholes))).build())
    }

    companion object {
        private const val TAG = "Rupometar"
        private const val START = "start"
        private const val STOP = "stop"
        private const val CAR_LEFT = "car_left"
        private const val CAR_BACK = "car_back"
        private const val VEHICLE = "vehicle"
        private const val CHANNEL_RIDE = "ride"
        private const val CHANNEL_OFFER = "offer"
        private const val NOTE_RIDE = 1
        private const val NOTE_OFFER = 2
        private const val NOTE_DONE = 3
        private const val STILL_MS = 10 * 60_000L
        private const val CAR_LEFT_MS = 60_000L
        private const val MAX_RIDE_MS = 14 * 3600_000L

        private val liveFlow = MutableStateFlow<Live?>(null)
        val live: StateFlow<Live?> = liveFlow
        private val endedFlow = MutableSharedFlow<Ended>(extraBufferCapacity = 2)
        val ended: SharedFlow<Ended> = endedFlow

        @Volatile private var touchFlow: (() -> Unit)? = null
        /** Somebody is using the app during a ride. */
        fun touched() { touchFlow?.invoke() }

        private fun intent(c: Context, action: String, vehicle: Long = 0) = Intent(c, RideService::class.java).setAction(action).putExtra(VEHICLE, vehicle)
        fun start(c: Context, vehicle: Long) = ContextCompat.startForegroundService(c, intent(c, START, vehicle))
        fun stop(c: Context) { if (live.value != null) c.startService(intent(c, STOP)) }
        fun carLeft(c: Context) { if (live.value != null) c.startService(intent(c, CAR_LEFT)) }
        fun carBack(c: Context) { if (live.value != null) c.startService(intent(c, CAR_BACK)) }

        /** "The car is on. Shall we?" Tapping a notification is one of the few ways Android lets a location service start without an open app. */
        fun offer(c: Context, v: Vehicle) {
            val go = PendingIntent.getForegroundService(c, 10, intent(c, START, v.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            notify(c, NOTE_OFFER, NotificationCompat.Builder(c, CHANNEL_OFFER).setSmallIcon(R.drawable.ic_cup).setAutoCancel(true).setTimeoutAfter(10 * 60_000)
                .setContentTitle(c.getString(R.string.note_offer_title, v.name)).setContentText(c.getString(R.string.note_offer_text)).setContentIntent(go)
                .setPriority(NotificationCompat.PRIORITY_HIGH).build())
        }

        private fun open(c: Context, ride: Long?) = PendingIntent.getActivity(
            c, if (ride == null) 0 else 1, Intent(c, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply { if (ride != null) putExtra(MainActivity.RIDE, ride) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun notify(c: Context, id: Int, n: Notification) {
            val m = c.getSystemService(NotificationManager::class.java)
            // Without the permission the system drops it; the ride goes on
            m.notify(id, n)
            if (id == NOTE_RIDE) m.cancel(NOTE_OFFER)
        }

        fun createChannels(c: Context) {
            val m = c.getSystemService(NotificationManager::class.java)
            m.createNotificationChannel(NotificationChannel(CHANNEL_RIDE, c.getString(R.string.channel_ride), NotificationManager.IMPORTANCE_LOW))
            m.createNotificationChannel(NotificationChannel(CHANNEL_OFFER, c.getString(R.string.channel_offer), NotificationManager.IMPORTANCE_HIGH))
        }
    }
}
