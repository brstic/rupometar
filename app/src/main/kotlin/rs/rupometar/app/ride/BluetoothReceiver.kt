package rs.rupometar.app.ride

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import kotlinx.coroutines.launch
import rs.rupometar.app.app

/** The car's Bluetooth connects when the engine starts and leaves when it stops. */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED && intent.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val app = context.app
        val pending = goAsync()
        app.scope.launch {
            try {
                val v = app.repo.dao.vehicleByBluetooth(device.address) ?: return@launch
                val live = RideService.live.value
                if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED) { if (live == null) RideService.offer(context, v) else if (live.vehicle.id == v.id) RideService.carBack(context) }
                else if (live?.vehicle?.id == v.id) RideService.carLeft(context)
            } finally { pending.finish() }
        }
    }
}
