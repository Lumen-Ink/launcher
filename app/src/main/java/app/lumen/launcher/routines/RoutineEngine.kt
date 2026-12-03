package app.lumen.launcher.routines

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.AlarmClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.lumen.launcher.LumenApp
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.JsonStore
import app.lumen.launcher.data.LauncherSettings
import app.lumen.launcher.data.MemoStore
import app.lumen.launcher.shizuku.ShizukuBridge
import app.lumen.launcher.shizuku.ShizukuState
import app.lumen.launcher.shizuku.SystemAction
import app.lumen.launcher.system.DebugLog
import app.lumen.launcher.system.hasBluetoothAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Führt die Routinen aus (Modell: RoutineModel.kt, Speicherformat: RoutineCodec.kt).
 *
 * Bewusst ohne Dienst: Ein laufender Dienst würde Lumens Priorität ändern, und Nothing OS würde es beim
 * Wischen einfrieren (siehe NotesProcess.kt). Angemeldet wird nur, was eine aktive Routine braucht.
 * Uhrzeiten laufen über den Wecker von Android und funktionieren deshalb auch, wenn Lumen gerade beendet
 * ist; alle anderen Auslöser nur, solange der Prozess läuft.
 */
object Routines {
    private const val EXTRA_AT = "at"
    /** Wackelt ein Kabel oder das WLAN, soll dieselbe Routine nicht ständig laufen. */
    private const val REPEAT_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: Context
    private lateinit var settings: LauncherSettings

    /** Beim Lesen gesehen: Einträge im alten Format → nach dem Laden einmal neu schreiben. */
    @Volatile
    private var sawLegacy = false

    private const val FILE = "routines"
    private const val BACKUP = "routines-v1-backup.json"

    private val store = JsonStore<StoredRoutine>(
        FILE,
        read = { o ->
            val map = o.toMap()
            if (RoutineCodec.isLegacy(map)) sawLegacy = true
            RoutineCodec.read(map, o.toString())
        },
        write = { e ->
            RoutineCodec.write(e)?.toJson() ?: JSONObject((e as StoredRoutine.Unknown).raw)
        },
    )

    /** null = noch nicht geladen. Nicht lesbare Einträge fehlen hier, bleiben aber in der Datei. */
    val routines: StateFlow<List<Routine>?> =
        store.items.map { it?.let(RoutineCodec::known) }.stateIn(scope, SharingStarted.Eagerly, null)

    private fun editRoutines(change: (List<Routine>) -> List<Routine>) =
        store.edit(app) { RoutineCodec.editKnown(it, change) }

    private val _results = MutableStateFlow<Map<Long, RunResult>>(emptyMap())

    /** Letzter Lauf je Routine. Nur im Arbeitsspeicher. */
    val results: StateFlow<Map<Long, RunResult>> = _results.asStateFlow()

    private var active: List<Routine> = emptyList()
    private val lastRun = HashMap<Long, Long>()
    private var receiver: BroadcastReceiver? = null
    private var bluetooth: BroadcastReceiver? = null
    private var network: ConnectivityManager.NetworkCallback? = null
    private var lastBattery: Int? = null
    private var lastSsid: String? = null

    fun init(context: Context, settings: LauncherSettings) {
        app = context.applicationContext
        this.settings = settings
        cancelOldAlarm()
        scope.launch {
            store.loaded(app)
            if (sawLegacy) {
                sawLegacy = false
                // Vor dem Umschreiben das alte Format unverändert sichern (nur beim ersten Mal).
                val saved = withContext(Dispatchers.IO) { backupLegacyFile() }
                DebugLog.log("ROUTINE", "Altes Format übernommen, Sicherung: $saved")
                if (saved) store.rewrite(app)
            }
        }
        scope.launch {
            combine(routines, settings.features) { list, features ->
                if (Feature.ROUTINES in features) list?.filter { it.enabled } else emptyList()
            }.distinctUntilChanged().collect { if (it != null) apply(it) }
        }
    }

    // ---------- Öffentliche API ----------

    /** Neue id für eine neue Routine. */
    fun newId(): Long = MemoStore.newId()

    /** Neu oder ersetzen (per id). false = [Routine.problems] ist nicht leer, nichts gespeichert. */
    fun save(routine: Routine): Boolean {
        if (routine.problems().isNotEmpty()) return false
        editRoutines { list ->
            if (list.any { it.id == routine.id }) list.map { if (it.id == routine.id) routine else it } else list + routine
        }
        return true
    }

    fun setEnabled(id: Long, on: Boolean) = editRoutines { list -> list.map { if (it.id == id) it.copy(enabled = on) else it } }

    fun delete(id: Long) {
        editRoutines { list -> list.filterNot { it.id == id } }
        _results.value -= id
    }

    /**
     * Name des verbundenen WLANs, z. B. als Vorschlag im Editor. null = kein WLAN, unbekannt oder Shizuku
     * nicht bereit (Android nennt ihn Apps nur mit genauem Standort). Wird nicht protokolliert.
     */
    suspend fun currentWifiSsid(): String? {
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val onWifi = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        return if (onWifi) currentSsid() else null
    }

    /** "Jetzt testen": alle Aktionen sofort, ohne Auslöser und Bedingungen. Auch bei ausgeschalteter Funktion. */
    suspend fun runNow(id: Long): RunResult {
        val routine = loadedRoutines().firstOrNull { it.id == id }
        val outcome = if (routine == null) RunOutcome.FAILED else execute(routine)
        return record(id, outcome)
    }

    // ---------- Anmelden ----------

    private fun apply(next: List<Routine>) {
        active = next
        val triggers = next.map { it.trigger }

        receiver?.let { runCatching { app.unregisterReceiver(it) } }
        receiver = null
        val filter = IntentFilter().apply {
            if (Trigger.ChargeOn in triggers) addAction(Intent.ACTION_POWER_CONNECTED)
            if (Trigger.ChargeOff in triggers) addAction(Intent.ACTION_POWER_DISCONNECTED)
            if (triggers.any { it is Trigger.BatteryBelow }) addAction(Intent.ACTION_BATTERY_CHANGED)
            if (triggers.any { it is Trigger.Time }) {
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        }
        if (filter.countActions() > 0) {
            val next = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.action) {
                        Intent.ACTION_POWER_CONNECTED -> fire { it.trigger == Trigger.ChargeOn }
                        Intent.ACTION_POWER_DISCONNECTED -> fire { it.trigger == Trigger.ChargeOff }
                        Intent.ACTION_BATTERY_CHANGED -> onBattery(intent)
                        else -> schedule()
                    }
                }
            }
            receiver = next
            // Kommt von system_server; ACTION_BATTERY_CHANGED ist "sticky" und liefert sofort die Ausgangslage.
            ContextCompat.registerReceiver(app, next, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        val wantsBluetooth = triggers.any { it is Trigger.BluetoothConnected }
        if (wantsBluetooth && bluetooth == null) watchBluetooth() else if (!wantsBluetooth) unwatchBluetooth()

        val wantsWifi = triggers.any { it is Trigger.WifiConnected || it is Trigger.WifiDisconnected }
        if (wantsWifi && network == null) watchWifi() else if (!wantsWifi) unwatchWifi()
        schedule()
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val percent = level * 100 / scale
        val before = lastBattery
        lastBattery = percent
        if (before == percent) return
        fire { (it.trigger as? Trigger.BatteryBelow)?.let { t -> crossedBelow(before, percent, t.percent) } == true }
    }

    /** Ab Android 12 nur mit der Bluetooth-Berechtigung; ohne sie bleibt der Auslöser stumm. */
    private fun watchBluetooth() {
        if (!app.hasBluetoothAccess()) {
            DebugLog.log("ROUTINE", "Bluetooth-Auslöser ohne Berechtigung")
            return
        }
        val next = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                // Zusätzlich beim Bluetooth-Dienst nachfragen, ob das Gerät wirklich verbunden ist.
                if (!device.reallyConnected()) return
                val address = device.address ?: return
                fire { r ->
                    val t = r.trigger as? Trigger.BluetoothConnected ?: return@fire false
                    t.address == null || t.address.equals(address, ignoreCase = true)
                }
            }
        }
        bluetooth = next
        // EXPORTED ist nötig: Die Meldung kommt vom Bluetooth-Dienst, nicht von der System-UID (wie in Bluetooth.kt).
        // Fälschen kann sie trotzdem nur, wer selbst die Bluetooth-Berechtigung hat (Sender-Berechtigung).
        val senderPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_CONNECT
        } else {
            @Suppress("DEPRECATION") Manifest.permission.BLUETOOTH
        }
        ContextCompat.registerReceiver(
            app, next, IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED), senderPermission, null, ContextCompat.RECEIVER_EXPORTED,
        )
    }

    /** isConnected() ist versteckt; geht die Abfrage nicht, gilt die Meldung (sie kam ja nur mit Berechtigung). */
    @SuppressLint("MissingPermission", "DiscouragedPrivateApi")
    private fun BluetoothDevice.reallyConnected(): Boolean =
        runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(this) as Boolean }.getOrDefault(true)

    private fun unwatchBluetooth() {
        bluetooth?.let { runCatching { app.unregisterReceiver(it) } }
        bluetooth = null
    }

    private fun watchWifi() {
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return
        // Der Zustand beim Anmelden ist kein Wechsel und löst deshalb nichts aus.
        var connected = manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        if (connected) scope.launch { lastSsid = currentSsid() }
        val networks = HashSet<Network>()
        fun update() {
            val now = networks.isNotEmpty()
            if (now == connected) return
            connected = now
            if (now) {
                scope.launch {
                    val ssid = if (active.any { (it.trigger as? Trigger.WifiConnected)?.ssid != null }) currentSsid() else null
                    lastSsid = ssid ?: lastSsid
                    fire { r ->
                        val t = r.trigger as? Trigger.WifiConnected ?: return@fire false
                        t.ssid == null || t.ssid == ssid
                    }
                }
            } else {
                val ssid = lastSsid
                fire { r ->
                    val t = r.trigger as? Trigger.WifiDisconnected ?: return@fire false
                    t.ssid == null || t.ssid == ssid
                }
            }
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) {
                scope.launch(Dispatchers.Main) { networks += n; update() }
            }

            override fun onLost(n: Network) {
                scope.launch(Dispatchers.Main) { networks -= n; update() }
            }
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        if (runCatching { manager.registerNetworkCallback(request, callback) }.isSuccess) network = callback
    }

    private fun unwatchWifi() {
        val callback = network ?: return
        network = null
        runCatching { app.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback) }
    }

    /**
     * Name des verbundenen WLANs. Android nennt ihn Apps nur mit genauem Standort (ACCESS_FINE_LOCATION),
     * den Lumen nicht hat – deshalb über Shizuku. null = unbekannt.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private suspend fun currentSsid(): String? {
        val direct = runCatching { app.getSystemService(WifiManager::class.java).connectionInfo.ssid }.getOrNull()
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
        if (direct != null) return direct
        if (!awaitShizuku()) return null
        val json = ShizukuBridge.call { it.scanWifi(false) } ?: return null
        return runCatching { JSONObject(json).optString("current").takeIf { it.isNotEmpty() && it != "null" } }.getOrNull()
    }

    // ---------- Uhrzeiten ----------

    /** [local] = geplante Ortszeit (Uhrzeit der Routine), nicht der Moment, in dem Android weckt. */
    private fun alarmIntent(local: LocalDateTime?) = PendingIntent.getBroadcast(
        app, 0,
        Intent(app, RoutineReceiver::class.java).apply { if (local != null) putExtra(EXTRA_AT, local.toString()) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Es ist immer nur die nächste Uhrzeit gestellt. */
    private fun schedule() {
        val alarms = app.getSystemService(AlarmManager::class.java) ?: return
        val next = nextRoutineTime(active.mapNotNull { it.trigger as? Trigger.Time }, LocalDateTime.now())
        if (next == null) {
            alarms.cancel(alarmIntent(null))
            return
        }
        // Zeitumstellung: siehe alarmInstant (Lücke → verschoben, doppelte Stunde → einmal).
        val at = alarmInstant(next, ZoneId.systemDefault()).toEpochMilli()
        val intent = alarmIntent(next)
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } catch (e: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent) // dann etwas ungenauer
        }
    }

    /**
     * Bis F1 hieß der Empfänger system.RoutineReceiver. Ein noch gestellter Alarm darauf ginge ins Leere –
     * einmal aufräumen. Android vergleicht nur Komponente usw., nicht die Extras.
     */
    private fun cancelOldAlarm() {
        val old = Intent().setComponent(ComponentName(app.packageName, "app.lumen.launcher.system.RoutineReceiver"))
        val pending = PendingIntent.getBroadcast(app, 0, old, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE) ?: return
        runCatching { app.getSystemService(AlarmManager::class.java)?.cancel(pending) }
        pending.cancel()
    }

    internal fun onAlarm(intent: Intent, done: () -> Unit) {
        // Die geplante Ortszeit zählt, nicht der Moment der Zustellung (verzögert oder wegen Zeitumstellung verschoben).
        val at = intent.getStringExtra(EXTRA_AT)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
            ?: LocalDateTime.now().withSecond(0).withNano(0)
        scope.launch {
            try {
                // Der Wecker kann Lumen gerade erst gestartet haben, dann ist noch nichts geladen.
                val list = withTimeoutOrNull(5_000) { loadedRoutines() }.orEmpty()
                if (Feature.ROUTINES in settings.features.value) {
                    list.filter { it.enabled && (it.trigger as? Trigger.Time)?.firesAt(at) == true }.forEach { run(it) }
                }
            } finally {
                schedule()
                done()
            }
        }
    }

    // ---------- Ausführen ----------

    private fun fire(matches: (Routine) -> Boolean) {
        val matching = active.filter(matches)
        if (matching.isNotEmpty()) scope.launch { matching.forEach { run(it) } }
    }

    private suspend fun run(routine: Routine) {
        val now = SystemClock.elapsedRealtime()
        if (now - (lastRun[routine.id] ?: -REPEAT_MS) < REPEAT_MS) return
        if (!routine.conditionsHold(snapshot())) {
            // Keine Sperre setzen: Ein nicht erfüllter Lauf darf einen erfüllten kurz danach nicht blockieren.
            record(routine.id, RunOutcome.CONDITIONS_NOT_MET)
            return
        }
        lastRun[routine.id] = now
        record(routine.id, execute(routine))
    }

    private suspend fun loadedRoutines(): List<Routine> = RoutineCodec.known(store.loaded(app))

    /** Sichert routines.json unverändert, bevor das alte Format ersetzt wird. @return false = Sichern ging nicht. */
    private fun backupLegacyFile(): Boolean = runCatching {
        val dir = app.noBackupFilesDir
        val backup = File(dir, BACKUP)
        val current = File(dir, "$FILE.json")
        if (!backup.exists() && current.exists()) current.copyTo(backup)
        true
    }.getOrDefault(false)

    /**
     * Start aus dem Hintergrund (App, Wecker) erlaubt Android nur der aktuellen Home-App
     * ("Always allow home application to start activities", BackgroundActivityStartController) –
     * sonst blockt es still. Im Vordergrund geht es immer.
     */
    private fun mayStartActivities(): Boolean = isDefaultLauncher() || inForeground()

    private fun isDefaultLauncher(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            app.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
        } else {
            false
        }
    }.getOrDefault(false) || runCatching {
        app.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == app.packageName
    }.getOrDefault(false)

    private fun inForeground(): Boolean {
        val state = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(state)
        return state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun record(id: Long, outcome: RunOutcome): RunResult {
        val result = RunResult(LocalDateTime.now(), outcome)
        _results.value += id to result
        DebugLog.log("ROUTINE", "$id: $outcome")
        return result
    }

    private fun snapshot(): DeviceSnapshot {
        val battery = app.getSystemService(BatteryManager::class.java)
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        return DeviceSnapshot(
            now = LocalDateTime.now(),
            batteryPercent = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: 100,
            charging = battery?.isCharging == true,
            wifiConnected = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
        )
    }

    /** Alle Aktionen nacheinander. Schlägt eine fehl, laufen die übrigen trotzdem; gemeldet wird der erste Fehler. */
    private suspend fun execute(routine: Routine): RunOutcome {
        var outcome = RunOutcome.OK
        routine.actions.forEach { action ->
            val result = runCatching { perform(action) }.getOrDefault(RunOutcome.FAILED)
            if (outcome == RunOutcome.OK) outcome = result
        }
        return outcome
    }

    private suspend fun perform(action: Action): RunOutcome = when (action) {
        is Action.Switch -> when {
            !awaitShizuku() -> RunOutcome.NO_SHIZUKU
            ShizukuBridge.toggle(systemAction(action.what), action.on) -> RunOutcome.OK
            else -> RunOutcome.FAILED
        }
        is Action.MediaVolume -> {
            val audio = app.getSystemService(AudioManager::class.java)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * action.percent / 100f).roundToInt(), 0)
            RunOutcome.OK
        }
        is Action.OpenApp -> openApp(action.appKey)
        is Action.SetAlarm -> if (!mayStartActivities()) RunOutcome.NOT_DEFAULT_LAUNCHER else {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, action.minutes / 60)
                .putExtra(AlarmClock.EXTRA_MINUTES, action.minutes % 60)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            action.label?.takeIf { it.isNotBlank() }?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            app.startActivity(intent)
            RunOutcome.OK
        }
    }

    /** Siehe [mayStartActivities]. */
    private suspend fun openApp(key: String): RunOutcome {
        val repository = (app as LumenApp).repository
        // Nach einem Kaltstart durch den Wecker lädt die App-Liste noch kurz.
        val apps = repository.apps.value.ifEmpty { withTimeoutOrNull(3_000) { repository.apps.first { it.isNotEmpty() } }.orEmpty() }
        val entry = apps.firstOrNull { it.key == key } ?: return RunOutcome.APP_MISSING
        if (!mayStartActivities()) return RunOutcome.NOT_DEFAULT_LAUNCHER
        repository.launch(entry, null, null)
        return RunOutcome.OK
    }

    private fun systemAction(what: RoutineSwitch) = when (what) {
        RoutineSwitch.WIFI -> SystemAction.WIFI
        RoutineSwitch.BLUETOOTH -> SystemAction.BLUETOOTH
        RoutineSwitch.DATA -> SystemAction.DATA
        RoutineSwitch.DARK -> SystemAction.DARK
        RoutineSwitch.DND -> SystemAction.DND
        RoutineSwitch.HOTSPOT -> SystemAction.HOTSPOT
    }

    private suspend fun awaitShizuku(): Boolean {
        ShizukuBridge.refresh()
        return withTimeoutOrNull(5_000) { ShizukuBridge.state.first { it == ShizukuState.READY } } != null
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Routines.onAlarm(intent) { pending.finish() }
    }
}

// ---------- JSON ↔ einfache Maps/Listen (für RoutineCodec) ----------

private fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().associateWith { unwrap(get(it)) }

private fun JSONArray.toList(): List<Any?> = (0 until length()).map { unwrap(get(it)) }

private fun unwrap(value: Any?): Any? = when (value) {
    JSONObject.NULL, null -> null
    is JSONObject -> value.toMap()
    is JSONArray -> value.toList()
    else -> value
}

private fun Map<String, Any?>.toJson(): JSONObject = JSONObject().also { o -> forEach { (k, v) -> o.put(k, wrap(v)) } }

private fun wrap(value: Any?): Any = when (value) {
    null -> JSONObject.NULL
    is Map<*, *> -> @Suppress("UNCHECKED_CAST") (value as Map<String, Any?>).toJson()
    is List<*> -> JSONArray().also { a -> value.forEach { a.put(wrap(it)) } }
    else -> value
}
