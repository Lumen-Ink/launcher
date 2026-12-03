package app.lumen.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

@Immutable
data class BtDevice(
    val address: String,
    val name: String,
    val connected: Boolean,
    /** In Prozent, wenn das Gerät ihn meldet. */
    val battery: Int?,
    val audio: Boolean,
)

fun Context.hasBluetoothAccess(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

/**
 * Gekoppelte Geräte, verbundene zuerst. Reagiert auf Ereignisse und fragt nicht ständig ab.
 * Jede Abfrage sind viele Aufrufe an den Bluetooth-Dienst (gemessen: 51, rund 25 ms). Deshalb
 * läuft alles im Hintergrund und erst, wenn der Startscreen schon steht.
 */
@SuppressLint("MissingPermission")
fun Context.bluetoothDevices(): Flow<List<BtDevice>> = callbackFlow {
    delay(300)
    val manager = getSystemService(BluetoothManager::class.java)
    val adapter = manager?.adapter
    if (adapter == null || !hasBluetoothAccess()) {
        trySend(emptyList())
        awaitClose { }
        return@callbackFlow
    }
    val proxies = ConcurrentHashMap<Int, BluetoothProfile>()
    val closed = AtomicBoolean(false)

    fun read(): List<BtDevice> =
        runCatching {
            if (!adapter.isEnabled) return@runCatching emptyList()
            val viaProfiles = buildSet {
                proxies.values.forEach { p -> runCatching { p.connectedDevices.forEach { add(it.address) } } }
                runCatching { manager.getConnectedDevices(BluetoothProfile.GATT).forEach { add(it.address) } }
            }
            adapter.bondedDevices.orEmpty().map { d ->
                BtDevice(
                    address = d.address,
                    name = ((if (Build.VERSION.SDK_INT >= 30) d.alias else null) ?: d.name).orEmpty()
                        .filterNot(Char::isISOControl).trim().ifEmpty { "Unbekanntes Gerät" },
                    connected = d.address in viaProfiles || d.hidden<Boolean>("isConnected") == true,
                    battery = d.hidden<Int>("getBatteryLevel")?.takeIf { it in 0..100 },
                    audio = d.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO,
                )
            }.sortedWith(compareByDescending<BtDevice> { it.connected }.thenBy { it.name.lowercase() })
        }.getOrDefault(emptyList())

    // Rückrufe kommen auf dem Hauptthread an und stoßen nur an. Mehrere kurz hintereinander zählen als einer.
    val requests = Channel<Unit>(Channel.CONFLATED)
    fun publish() { requests.trySend(Unit) }
    launch { for (request in requests) send(read()) }

    val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (closed.get()) {
                runCatching { adapter.closeProfileProxy(profile, proxy) } // kam erst nach dem Verlassen an
                return
            }
            proxies[profile] = proxy
            publish()
        }

        override fun onServiceDisconnected(profile: Int) {
            proxies.remove(profile)
            publish()
        }
    }
    val profiles = buildList {
        add(BluetoothProfile.A2DP)
        add(BluetoothProfile.HEADSET)
        if (Build.VERSION.SDK_INT >= 33) add(BluetoothProfile.LE_AUDIO)
    }
    profiles.forEach { p -> runCatching { adapter.getProfileProxy(this@bluetoothDevices, listener, p) } }

    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            publish()
            // Audioprofile und Akkustand folgen oft erst kurz nach der eigentlichen Verbindung.
            launch { delay(2_000); publish() }
        }
    }
    // EXPORTED ist nötig: Diese geschützten Systemmeldungen kommen vom Bluetooth-Dienst, nicht von der
    // System-UID. Andere Apps können sie nicht fälschen, und der Inhalt wird ohnehin nicht verwendet.
    ContextCompat.registerReceiver(
        this@bluetoothDevices, receiver,
        IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
        },
        ContextCompat.RECEIVER_EXPORTED,
    )
    publish()
    awaitClose {
        closed.set(true)
        unregisterReceiver(receiver)
        proxies.forEach { (profile, proxy) -> runCatching { adapter.closeProfileProxy(profile, proxy) } }
    }
}.distinctUntilChanged().flowOn(Dispatchers.Default)

/** Nicht öffentliche, aber seit Jahren vorhandene Abfrage. Fehlt sie oder ist sie gesperrt: null. */
private inline fun <reified T> BluetoothDevice.hidden(method: String): T? =
    runCatching { BluetoothDevice::class.java.getMethod(method).invoke(this) as? T }.getOrNull()
