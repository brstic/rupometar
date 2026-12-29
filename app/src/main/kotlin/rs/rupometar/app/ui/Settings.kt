package rs.rupometar.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rs.rupometar.app.BuildConfig
import rs.rupometar.app.R
import rs.rupometar.app.app
import rs.rupometar.app.data.Vehicle
import rs.rupometar.core.SharedMap
import rs.rupometar.core.VehicleType
import java.io.IOException

/** First opening: what this is, and what you drive. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen() {
    val app = LocalContext.current.app; val scope = rememberCoroutineScope()
    var type by rememberSaveable { mutableStateOf(VehicleType.CAR) }
    var name by rememberSaveable { mutableStateOf("") }
    val fallback = stringResource(type.word)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Drives what is chosen below
            RoadScene(type, Modifier.fillMaxWidth().height(330.dp))
            Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Loud(stringResource(R.string.welcome_title), style = MaterialTheme.typography.displaySmall, align = androidx.compose.ui.text.style.TextAlign.Start)
                Text(stringResource(R.string.welcome_vehicle), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in VehicleType.entries) FilterChip(type == t, { type = t }, { Text(stringResource(t.word)) }) }
                if (type == VehicleType.MOTORCYCLE) Text(stringResource(R.string.tip_motorcycle), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.vehicle_name)) }, placeholder = { Text(fallback) }, singleLine = true)
                for (t in listOf(R.string.welcome_1, R.string.welcome_2, R.string.welcome_3)) Text(stringResource(t), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.welcome_private), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        GameButton(stringResource(R.string.continue_), { scope.launch { app.repo.addVehicle(name.ifBlank { fallback }, type); app.prefs.set { it.copy(welcomed = true) } } }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).navigationBarsPadding(), big = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(back: () -> Unit, openPrivacy: () -> Unit, say: (String) -> Unit) {
    val context = LocalContext.current; val app = context.app; val scope = rememberCoroutineScope()
    val prefs by app.prefs.state.collectAsStateWithLifecycle()
    val vehicles by app.repo.dao.vehicles().collectAsStateWithLifecycle(emptyList())
    val maps by app.repo.dao.sharedMaps().collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<Vehicle?>(null) }
    var wiping by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { say(context.importMap(uri)) } }

    Scaffold(topBar = { TopAppBar({ Text(stringResource(R.string.settings)) }, navigationIcon = { IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }) }) { inside ->
        Column(Modifier.padding(inside).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading(stringResource(R.string.vehicles))
            Panel {
                for (v in vehicles) Row(Modifier.fillMaxWidth().clickable { editing = v }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(v.name, style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(stringResource(v.type.word), v.bluetoothName?.let { stringResource(R.string.vehicle_linked, it) }).joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton({ editing = Vehicle(name = "", type = VehicleType.CAR, gain = 1.0) }) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Text(stringResource(R.string.vehicle_add), Modifier.padding(start = 6.dp)) }
            }

            Heading(stringResource(R.string.set_ride))
            Panel {
                Toggle(R.string.set_autostop, R.string.set_autostop_text, prefs.autoStop) { v -> app.prefs.set { it.copy(autoStop = v) } }
                Toggle(R.string.set_raw, R.string.set_raw_text, prefs.keepRaw) { v -> app.prefs.set { it.copy(keepRaw = v) } }
                Text(stringResource(R.string.set_battery), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.set_battery_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton({ context.openBattery() }) { Text(stringResource(R.string.battery_open)) }
            }

            Heading(stringResource(R.string.set_community))
            Panel {
                Text(stringResource(R.string.set_community_text), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(prefs.nick, { n -> app.prefs.set { it.copy(nick = n.take(30)) } }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text(stringResource(R.string.set_nick)) }, singleLine = true)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ scope.launch { if (!context.shareMap()) say(context.getString(R.string.set_nothing_to_share)) } }) { Text(stringResource(R.string.set_share_map)) }
                    OutlinedButton({ pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text(stringResource(R.string.set_import_map)) }
                }
                for (m in maps) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${m.name} • ${day(m.timeMs)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    IconButton({ scope.launch { app.repo.dao.deleteSharedMap(m.id) } }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                }
            }

            Heading(stringResource(R.string.set_privacy))
            Panel {
                Text(stringResource(R.string.privacy_text), style = MaterialTheme.typography.bodyMedium)
                TextButton(openPrivacy) { Text(stringResource(R.string.privacy_title)) }
                TextButton({ wiping = true }) { Text(stringResource(R.string.set_delete_all), color = MaterialTheme.colorScheme.error) }
            }
            Heading(stringResource(R.string.set_about))
            Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    editing?.let { VehicleDialog(it, { editing = null }, say) }
    if (wiping) AlertDialog({ wiping = false }, title = { Text(stringResource(R.string.set_delete_all)) }, text = { Text(stringResource(R.string.set_delete_all_ask)) },
        confirmButton = { TextButton({ wiping = false; app.scope.launch { app.eraseEverything() } }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ wiping = false }) { Text(stringResource(R.string.cancel)) } })
}

/** The same text that stands on the web page for Google Play, see docs/privacy.py. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(back: () -> Unit) {
    val context = LocalContext.current; val contact = stringResource(R.string.privacy_contact)
    val parts = remember { context.resources.openRawResource(R.raw.privacy).bufferedReader().use { it.readText() }.trim().split("\n\n", "\n") }
    Scaffold(topBar = { TopAppBar({ Text(stringResource(R.string.privacy_title)) }, navigationIcon = { IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }) }) { inside ->
        Column(Modifier.padding(inside).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (t in parts.filter { it.isNotBlank() }) if (t.startsWith("## ")) Heading(t.drop(3)) else Text(t, style = MaterialTheme.typography.bodyMedium)
            if (contact.isNotBlank()) { Heading(stringResource(R.string.privacy_questions)); Text(contact, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun Toggle(title: Int, text: Int, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, null)
}

@SuppressLint("MissingPermission") // Asked for before the list is opened
private fun Context.pairedDevices(): List<Pair<String, String>> = try {
    getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().map { it.address to (it.name ?: it.address) }.sortedBy { it.second }
} catch (_: SecurityException) { emptyList() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VehicleDialog(v: Vehicle, close: () -> Unit, say: (String) -> Unit) {
    val context = LocalContext.current; val repo = context.app.repo; val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(v.name) }; var type by remember { mutableStateOf(v.type) }
    var link by remember { mutableStateOf(v.bluetooth?.let { it to (v.bluetoothName ?: it) }) }
    var devices by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) devices = context.pairedDevices() }
    val fallback = stringResource(type.word); val hasRides = stringResource(R.string.vehicle_has_rides)
    AlertDialog(close, title = { Text(stringResource(if (v.id == 0L) R.string.vehicle_add else R.string.vehicle_edit)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.vehicle_name)) }, placeholder = { Text(fallback) }, singleLine = true)
            // The type decides how rides were measured, so it is chosen once
            if (v.id == 0L) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in VehicleType.entries) FilterChip(type == t, { type = t }, { Text(stringResource(t.word)) }) }
            if (type == VehicleType.MOTORCYCLE) Text(stringResource(R.string.tip_motorcycle), style = MaterialTheme.typography.bodySmall)
            Text(link?.let { stringResource(R.string.vehicle_linked, it.second) } ?: stringResource(R.string.vehicle_link_text), style = MaterialTheme.typography.bodySmall)
            val list = devices
            if (list == null) TextButton({
                if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
                else devices = context.pairedDevices()
            }) { Text(stringResource(R.string.vehicle_link)) }
            else {
                if (list.isEmpty()) Text(stringResource(R.string.vehicle_link_none), style = MaterialTheme.typography.bodySmall)
                for (d in list) FilterChip(link?.first == d.first, { link = d }, { Text(d.second) })
                if (link != null) FilterChip(false, { link = null }, { Text(stringResource(R.string.vehicle_link_off)) })
            }
        }
    }, confirmButton = {
        TextButton({ scope.launch {
            val id = if (v.id == 0L) repo.addVehicle(name.ifBlank { fallback }, type) else v.id
            repo.dao.vehicle(id)?.let { repo.dao.update(it.copy(name = name.trim().ifBlank { fallback }, bluetooth = link?.first, bluetoothName = link?.second)) }
            close()
        } }) { Text(stringResource(R.string.save)) }
    }, dismissButton = {
        Row {
            if (v.id != 0L) TextButton({ scope.launch { if (repo.deleteVehicle(v.id)) close() else say(hasRides) } }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.size(4.dp)); TextButton(close) { Text(stringResource(R.string.cancel)) }
        }
    })
}

/** Reads a friend's map from a file, says in words how it went. */
suspend fun Context.importMap(uri: Uri): String {
    val text = withContext(Dispatchers.IO) {
        try {
            contentResolver.openInputStream(uri)?.use { s ->
                val out = java.io.ByteArrayOutputStream(); val part = ByteArray(65536)
                while (true) { val n = s.read(part); if (n < 0) break; out.write(part, 0, n); if (out.size() > SharedMap.MAX_BYTES) return@withContext null }
                out.toString("UTF-8")
            }
        } catch (_: IOException) { null } catch (_: SecurityException) { null }
    }
    val map = text?.let { app.repo.importMap(it) } ?: return getString(R.string.import_failed)
    return getString(R.string.imported, map.name)
}

private suspend fun Context.shareMap(): Boolean {
    val map = app.repo.buildSharedMap() ?: return false
    withContext(Dispatchers.IO) { shareFile("rupometar-mapa.json", "application/json") { it.writeText(map.toJson()) } }
    return true
}
