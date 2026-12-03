package app.lumen.launcher.system

import android.app.ActivityOptions
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

// ---------- Akku ----------

data class BatteryState(val fraction: Float, val charging: Boolean) {
    val percent: Int get() = (fraction * 100f).roundToInt()
}

fun Context.batteryStates(): Flow<BatteryState> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(intent.toBatteryState())
        }
    }
    val sticky = ContextCompat.registerReceiver(
        this@batteryStates, receiver,
        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    sticky?.let { trySend(it.toBatteryState()) }
    awaitClose { unregisterReceiver(receiver) }
}.distinctUntilChanged().flowOn(Dispatchers.Default)

private fun Intent.toBatteryState(): BatteryState {
    val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    val status = getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    return BatteryState(
        fraction = if (level >= 0 && scale > 0) level.toFloat() / scale else 1f,
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL,
    )
}

/** Nur das Einstecken selbst. Lädt das Handy schon, kommt nichts. */
fun Context.powerConnected(): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    ContextCompat.registerReceiver(this@powerConnected, receiver, IntentFilter(Intent.ACTION_POWER_CONNECTED), ContextCompat.RECEIVER_NOT_EXPORTED)
    awaitClose { unregisterReceiver(receiver) }
}

// ---------- Zeit ----------

/** Ohne Sekunden: Bei der Rückkehr in derselben Minute muss dann nichts neu aufgebaut werden. */
fun currentMinute(): LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)

/** Tickt exakt auf jede Minutengrenze. Cold Flow → pausiert automatisch mit dem Lifecycle. */
fun minuteClock(): Flow<LocalDateTime> = flow {
    while (true) {
        emit(currentMinute())
        delay(60_000L - System.currentTimeMillis() % 60_000L + 15L)
    }
}

fun formatTime(minutesOfDay: Int, is24h: Boolean): String {
    val h = minutesOfDay / 60
    val m = minutesOfDay % 60
    return if (is24h) "%02d:%02d".format(h, m)
    else "%d:%02d".format(if (h % 12 == 0) 12 else h % 12, m)
}

/** Nächster Wecker, falls innerhalb der nächsten 24 Stunden. */
fun Context.nextAlarm(is24h: Boolean): String? {
    val info = getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return null
    val time = Instant.ofEpochMilli(info.triggerTime).atZone(ZoneId.systemDefault()).toLocalDateTime()
    if (Duration.between(LocalDateTime.now(), time).toHours() >= 24) return null
    return formatTime(time.hour * 60 + time.minute, is24h)
}

/**
 * Öffnet die Wecker: zuerst direkt den nächsten Wecker (Link der Uhr-App),
 * sonst die Weckerliste. @return false, wenn keine Uhr-App reagiert.
 */
fun Context.openAlarms(): Boolean {
    val show = getSystemService(AlarmManager::class.java)?.nextAlarmClock?.showIntent
    if (show != null) {
        val sent = runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                // Ab Android 14 muss der (sichtbare) Absender den Activity-Start ausdrücklich erlauben.
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                show.send(this, 0, null, null, null, null, options.toBundle())
            } else {
                show.send()
            }
        }.isSuccess
        if (sent) return true
    }
    return runCatching {
        startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

// ---------- Netzwerk ----------

data class NetworkState(val connected: Boolean, val wifi: Boolean, val ip: String?)

fun Context.networkStates(): Flow<NetworkState> = callbackFlow {
    val cm = getSystemService(ConnectivityManager::class.java)
    fun emitFrom(network: Network?) {
        val caps = network?.let { runCatching { cm.getNetworkCapabilities(it) }.getOrNull() }
        val links = network?.let { runCatching { cm.getLinkProperties(it) }.getOrNull() }
        trySend(
            NetworkState(
                connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
                wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
                ip = links?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress,
            )
        )
    }
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = emitFrom(network)
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = emitFrom(network)
        override fun onLost(network: Network) = emitFrom(null)
    }
    emitFrom(cm.activeNetwork)
    cm.registerDefaultNetworkCallback(callback)
    awaitClose { cm.unregisterNetworkCallback(callback) }
}.distinctUntilChanged().flowOn(Dispatchers.Default)

// ---------- Haptik ----------

object Haptics {
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun threshold(view: View) {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            else HapticFeedbackConstants.VIRTUAL_KEY
        )
    }

    fun longPress(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}
