package rs.rupometar.app

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.database.sqlite.SQLiteException
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.offline.OfflineManager
import rs.rupometar.app.data.Db
import rs.rupometar.app.data.Prefs
import rs.rupometar.app.data.Repo
import rs.rupometar.app.data.StreetNamer
import rs.rupometar.app.ride.RideService
import java.io.File
import java.util.Locale

class App : Application() {
    lateinit var prefs: Prefs
    lateinit var repo: Repo
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** How many rides were cut off since the last start, for the battery advice. */
    val recovered = MutableStateFlow(0)

    /** Everything the privacy policy promises: also the last shared file and the stored pieces of the map, which show where somebody looked and drove. */
    suspend fun eraseEverything() {
        repo.deleteEverything()
        withContext(Dispatchers.IO) { File(cacheDir, "share").deleteRecursively() }
        withContext(Dispatchers.Main) {
            MapLibre.getInstance(this@App)
            OfflineManager.getInstance(this@App).resetDatabase(object : OfflineManager.FileSourceCallback {
                override fun onSuccess() {}
                override fun onError(message: String) { Log.w("Rupometar", "Map cache not deleted: $message") }
            })
        }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(serbian(base))

    override fun onCreate() {
        super.onCreate()
        val openedMs = System.currentTimeMillis()
        prefs = Prefs(this)
        repo = Repo(Db.open(this), prefs, File(filesDir, "raw"), StreetNamer(), scope)
        RideService.createChannels(this)
        scope.launch {
            // Whatever was recording before this process began is over: the service lives in it
            try {
                recovered.value = repo.recover(openedMs)
                repo.catchUp(openedMs)
                repo.nameStreets()
                repo.checkMissions()
            } catch (e: SQLiteException) { Log.w("Rupometar", "No room to count the last ride, next time", e) }
        }
    }
}

val Context.app get() = applicationContext as App

/** The app speaks one language for now, and plurals and dates have to follow it and not the phone. */
fun serbian(base: Context): Context {
    val locale = Locale.forLanguageTag("sr-Latn-RS")
    Locale.setDefault(locale)
    return base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
}
