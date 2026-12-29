package rs.rupometar.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import rs.rupometar.app.ride.RideService
import rs.rupometar.app.ui.DexScreen
import rs.rupometar.app.ui.HoleScreen
import rs.rupometar.app.ui.HomeScreen
import rs.rupometar.app.ui.LiveScreen
import rs.rupometar.app.ui.LogScreen
import rs.rupometar.app.ui.MapScreen
import rs.rupometar.app.ui.Paint
import rs.rupometar.app.ui.PrivacyScreen
import rs.rupometar.app.ui.RideScreen
import rs.rupometar.app.ui.RoadsScreen
import rs.rupometar.app.ui.RupometarTheme
import rs.rupometar.app.ui.SettingsScreen
import rs.rupometar.app.ui.StreetScreen
import rs.rupometar.app.ui.TabBar
import rs.rupometar.app.ui.TabItem
import rs.rupometar.app.ui.WelcomeScreen
import rs.rupometar.app.ui.importMap

class MainActivity : ComponentActivity() {
    /** What the intent asked for, until a screen takes it. */
    private val openRide = MutableStateFlow<Long?>(null)
    private val openMap = MutableStateFlow<Uri?>(null)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(serbian(base))

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // The look is dark whatever the phone says
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (state == null) read(intent)
        setContent { RupometarTheme { Surface(Modifier.fillMaxSize()) { Root(openRide, openMap) } } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }

    private fun read(i: Intent) {
        i.getLongExtra(RIDE, 0).takeIf { it > 0 }?.let { openRide.value = it }
        val file = when (i.action) { Intent.ACTION_VIEW -> i.data; Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java); else -> null }
        // Only what another app hands over, never a path of our own
        if (file?.scheme == "content" && file.authority != "$packageName.files") openMap.value = file
    }

    /** The phone is in somebody's hand: that shaking is not the road's. */
    override fun onUserInteraction() { super.onUserInteraction(); RideService.touched() }

    companion object { const val RIDE = "ride" }
}

private class Tab(val route: String, val title: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: Color)
private val tabs = listOf(
    Tab("home", R.string.tab_ride, Icons.Filled.DirectionsCar, Paint.yellow), Tab("map", R.string.tab_map, Icons.Filled.Map, Color(0xFF4D94FF)), Tab("dex", R.string.tab_holes, Icons.Filled.Pets, Color(0xFFFF7A2F)),
    Tab("log", R.string.tab_log, Icons.AutoMirrored.Filled.MenuBook, Color(0xFF2FD3AE)), Tab("roads", R.string.tab_roads, Icons.Filled.EmojiEvents, Color(0xFFBE62FF)),
)

@Composable
private fun Root(openRide: MutableStateFlow<Long?>, openMap: MutableStateFlow<Uri?>) {
    val context = androidx.compose.ui.platform.LocalContext.current; val app = context.app
    val prefs by app.prefs.state.collectAsStateWithLifecycle()
    if (!prefs.welcomed) { WelcomeScreen(); return }

    val nav = rememberNavController(); val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val say: (String) -> Unit = { scope.launch { snack.showSnackbar(it) } }
    val live by RideService.live.collectAsStateWithLifecycle()
    var stopping by remember { mutableStateOf(false) }
    val wanted by openRide.collectAsStateWithLifecycle(); val file by openMap.collectAsStateWithLifecycle()
    val short = stringResource(R.string.too_short); val noRoom = stringResource(R.string.no_room)

    LaunchedEffect(Unit) { RideService.ended.collect { e -> stopping = false; when (e) { is RideService.Ended.Kept -> openRide.value = e.rideId; RideService.Ended.TooShort -> say(short); RideService.Ended.NoRoom -> say(noRoom) } } }
    LaunchedEffect(wanted, live == null) { val id = wanted; if (id != null && live == null) { nav.navigate("ride/$id") { launchSingleTop = true }; openRide.value = null } }
    file?.let { uri ->
        AlertDialog({ openMap.value = null }, title = { Text(stringResource(R.string.import_ask_title)) }, text = { Text(stringResource(R.string.import_ask_text)) },
            confirmButton = { TextButton({ openMap.value = null; scope.launch { snack.showSnackbar(context.importMap(uri)) } }) { Text(stringResource(R.string.import_yes)) } },
            dismissButton = { TextButton({ openMap.value = null }) { Text(stringResource(R.string.cancel)) } })
    }

    live?.let { l -> LiveScreen(l, stopping) { stopping = true; RideService.stop(context) }; return }

    val at = nav.currentBackStackEntryAsState().value?.destination?.route
    val back: () -> Unit = { nav.popBackStack() }
    val hole: (Long) -> Unit = { nav.navigate("hole/$it") }
    Scaffold(snackbarHost = { SnackbarHost(snack) }, bottomBar = {
        if (at == null || tabs.any { it.route == at }) TabBar(tabs.map { TabItem(it.route, stringResource(it.title), it.icon, it.color) }, at) { to -> nav.navigate(to) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } }
    }) { inside ->
        val inTab = Modifier.padding(inside)
        NavHost(nav, "home") {
            // The sky goes up behind the clock of the phone
            composable("home") { Box(Modifier.padding(bottom = inside.calculateBottomPadding())) { HomeScreen { nav.navigate("settings") } } }
            composable("map") { Box(inTab) { MapScreen(hole) } }
            composable("dex") { Box(inTab) { DexScreen(hole) } }
            composable("log") { Box(inTab) { LogScreen { nav.navigate("ride/$it") } } }
            composable("roads") { Box(inTab) { RoadsScreen { s, p -> nav.navigate("street/${Uri.encode(s)}?place=${Uri.encode(p.orEmpty())}") } } }
            composable("settings") { SettingsScreen(back, { nav.navigate("privacy") }, say) }
            composable("privacy") { PrivacyScreen(back) }
            composable("ride/{id}", listOf(navArgument("id") { type = NavType.LongType })) { RideScreen(it.arguments!!.getLong("id"), back, hole, say) }
            composable("hole/{id}", listOf(navArgument("id") { type = NavType.LongType })) { HoleScreen(it.arguments!!.getLong("id"), back) }
            composable("street/{street}?place={place}", listOf(navArgument("street") { type = NavType.StringType }, navArgument("place") { defaultValue = "" })) {
                StreetScreen(it.arguments!!.getString("street")!!, it.arguments!!.getString("place")!!.ifEmpty { null }, back)
            }
        }
    }
}
