package rs.rupometar.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/** Small settings. Reads are cheap, screens follow [state]. */
class Prefs(context: Context) {
    data class State(
        val welcomed: Boolean, val vehicle: Long, val keepRaw: Boolean, val autoStop: Boolean, val nick: String, val showCommunity: Boolean, val batteryTipSeen: Boolean,
    )

    private val p = context.getSharedPreferences("rupometar", Context.MODE_PRIVATE)
    private val flow = MutableStateFlow(read())
    val state: StateFlow<State> = flow
    val now get() = flow.value

    private fun read() = State(
        p.getBoolean("welcomed", false), p.getLong("vehicle", 0), p.getBoolean("keepRaw", true), p.getBoolean("autoStop", true),
        p.getString("nick", "").orEmpty(), p.getBoolean("showCommunity", true), p.getBoolean("batteryTipSeen", false),
    )

    fun set(change: (State) -> State) {
        val s = change(flow.value)
        p.edit().putBoolean("welcomed", s.welcomed).putLong("vehicle", s.vehicle).putBoolean("keepRaw", s.keepRaw).putBoolean("autoStop", s.autoStop)
            .putString("nick", s.nick).putBoolean("showCommunity", s.showCommunity).putBoolean("batteryTipSeen", s.batteryTipSeen).apply()
        flow.value = s
    }

    /** Which version of the measuring counted the rides that are here. */
    var measuredWith: Int
        get() = p.getInt("measuredWith", 1)
        set(v) = p.edit().putInt("measuredWith", v).apply()

    /** Back to a fresh install, the mark on the shared map included. */
    fun reset() { p.edit().clear().apply(); flow.value = read() }

    /** A random number that says "the same map as last time" to a friend's phone. It is nowhere else. */
    val mapId: String get() = p.getString("mapId", null) ?: UUID.randomUUID().toString().also { p.edit().putString("mapId", it).apply() }
}
