package app.lumen.launcher.shizuku

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.IBinder
import android.provider.Settings
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.LauncherSettings
import app.lumen.launcher.system.DebugLog
import app.lumen.launcher.ui.LumenMotion
import app.lumen.launcher.ui.PowerCurtain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class PowerKeyStep(val label: String) {
    HELPER("Helfer wird gestartet"),
    CHECK("Tasten und Rechte werden geprüft"),
    ARM("Absicherung wird aktiviert"),
}

sealed interface PowerKeyState {
    /** Normale Taste. */
    data object Off : PowerKeyState

    /** Eingeschaltet, aber Shizuku läuft nicht. Die Taste ist so lange normal. */
    data object Waiting : PowerKeyState
    data class Starting(val step: PowerKeyStep, val attempt: Int = 1) : PowerKeyState
    data object On : PowerKeyState
    data object Stopping : PowerKeyState

    /** Hat nicht geklappt. Die Taste ist normal. */
    data class Failed(val reason: String) : PowerKeyState
}

/**
 * Lumens Seite der Standby-Taste: Animation zeigen, dann den [PowerKeyService] sperren lassen.
 *
 * Der Schalter legt nur das Ziel fest. Eine einzige Schleife ([reach]) bringt den Helfer dorthin,
 * immer ein Schritt nach dem anderen. Ändert sich das Ziel währenddessen, bricht sie ab und
 * beginnt neu; das Ausschalten läuft dagegen immer zu Ende.
 *
 * Zweite Sicherung neben dem Wächter des Helfers: Lumen kann die normale Funktion der Taste
 * selbst wiederherstellen ([restore]), ohne Shizuku. Das passiert bei jedem Start (auch nach
 * einem Neustart des Handys) und sobald der Helfer ausfällt. Das Recht WRITE_SECURE_SETTINGS
 * wird nur dafür verwendet.
 */
object PowerKey {
    /**
     * Wartezeit auf die Verbindung je Startversuch. Ein Versuch umfasst den ganzen Start: Muss die
     * Shizuku-App selbst erst starten (beobachtet mit Shevery, "Rejecting duplicate attach"), beendet
     * sich der Helfer manchmal – vor dem Verbinden oder erst Sekundenbruchteile danach.
     */
    private val CONNECT_MS = longArrayOf(4_000, 6_000, 8_000, 8_000)
    private const val RETRY_PAUSE_MS = 800L

    /** So lange muss der Helfer nach dem Verbinden durchhalten, bevor es weitergeht. */
    private const val SETTLE_MS = 500L
    private const val RESTART_PAUSE_MS = 3_000L
    private const val LATER_MS = 20_000L
    private const val MAX_RESTARTS = 3

    private class Goal(val wanted: Boolean, val ready: Boolean, val restart: Int) {
        override fun equals(other: Any?) =
            other is Goal && wanted == other.wanted && ready == other.ready && restart == other.restart

        override fun hashCode() = (if (wanted) 1 else 0) + (if (ready) 2 else 0) + restart * 4
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: Context
    private lateinit var settings: LauncherSettings

    private val _state = MutableStateFlow<PowerKeyState>(PowerKeyState.Off)
    val state: StateFlow<PowerKeyState> = _state.asStateFlow()

    private val _announce = MutableStateFlow(false)

    /** true nach einem Tipp auf den Schalter, bis das Ergebnis gezeigt wurde. Automatische Starts bleiben still. */
    val announce: StateFlow<Boolean> = _announce.asStateFlow()

    /** Der letzte Tipp auf den Schalter. Jeder zählt neu, auch wenn die Karte vom letzten noch zu sehen ist. */
    class Request(val on: Boolean)

    private val _request = MutableStateFlow(Request(false))
    val request: StateFlow<Request> = _request.asStateFlow()

    // Nur im Main-Thread verwendet
    private var service: IPowerKeyService? = null
    private var waiting: CompletableDeferred<IPowerKeyService?>? = null
    private val restart = MutableStateFlow(0)
    private var restartsLeft = MAX_RESTARTS

    /** Sie war schon eingeschaltet, als man darauf getippt hat. Ohne Shizuku wird dann nur gewartet. */
    private var keepWaiting = false

    private val args by lazy {
        // Jede Installation zählt als neue Version. Sonst liefe nach einem Update der alte Helfer weiter.
        val installed = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        Shizuku.UserServiceArgs(ComponentName(app.packageName, PowerKeyService::class.java.name))
            .daemon(true) // muss weiterlaufen und sperren, auch wenn Lumen gerade nicht läuft
            .processNameSuffix("powerkey")
            .tag("powerkey")
            .debuggable(false)
            .version((installed / 1_000 % Int.MAX_VALUE).toInt())
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val next = binder?.takeIf { it.pingBinder() }?.let(IPowerKeyService.Stub::asInterface)
            service = next
            waiting?.complete(next)
        }

        override fun onServiceDisconnected(name: ComponentName?) = helperLost()
    }

    fun init(context: Context, settings: LauncherSettings) {
        app = context.applicationContext
        this.settings = settings
        restore()
        scope.launch {
            combine(settings.features, ShizukuBridge.state, restart) { features, shizuku, round ->
                Goal(Feature.POWER_KEY in features, shizuku == ShizukuState.READY, round)
            }.distinctUntilChanged().collectLatest(::reach)
        }
    }

    /** Vom Schalter. Kehrt sofort zurück, der Fortschritt steht in [state]. */
    fun switch(on: Boolean) {
        restartsLeft = MAX_RESTARTS
        if (_state.value is PowerKeyState.Failed) _state.value = PowerKeyState.Off
        _request.value = Request(on)
        _announce.value = true
        val again = on && wanted()
        keepWaiting = again
        settings.setFeature(Feature.POWER_KEY, on)
        // Nach einem Fehlstart ist sie schon als "an" gespeichert, dann würde sich sonst nichts tun.
        if (again && _state.value !is PowerKeyState.Starting && (_state.value != PowerKeyState.On || helper() == null)) restart.value++
    }

    /** Läuft der Helfer wirklich noch? Falls nicht, zeigt [state] das danach an. */
    fun verify() {
        if (_state.value == PowerKeyState.On && helper() == null) helperLost()
    }

    /** Das Ergebnis wurde gezeigt. */
    fun announced() {
        _announce.value = false
        if (_state.value is PowerKeyState.Failed && !wanted()) _state.value = PowerKeyState.Off
    }

    private fun wanted() = Feature.POWER_KEY in settings.features.value

    // ---------- Ziel erreichen ----------

    private suspend fun reach(goal: Goal) {
        val running = helper() != null && _state.value == PowerKeyState.On
        when {
            !goal.wanted -> turnOff()
            running -> Unit // Der Helfer braucht Shizuku nicht, um weiterzulaufen.
            goal.ready -> turnOn(afterLoss = goal.restart > 0 && !_announce.value)
            _announce.value && !keepWaiting -> fail("Dafür muss Shizuku laufen und Lumen erlaubt sein")
            else -> _state.value = PowerKeyState.Waiting
        }
    }

    private sealed interface Attempt {
        data object Ready : Attempt

        /** Der Helfer ist weg. Ein neuer Versuch kann klappen. */
        data object Lost : Attempt

        /** Ein neuer Versuch würde nichts ändern. */
        class Problem(val reason: String) : Attempt
    }

    private suspend fun turnOn(afterLoss: Boolean) {
        _state.value = PowerKeyState.Starting(PowerKeyStep.HELPER)
        if (afterLoss) delay(RESTART_PAUSE_MS)
        CONNECT_MS.forEachIndexed { index, timeout ->
            val attempt = index + 1
            _state.value = PowerKeyState.Starting(PowerKeyStep.HELPER, attempt)
            if (index > 0) {
                service = null
                restore() // der letzte Helfer könnte die Taste gerade noch umgestellt haben
                removeHelper() // sonst wartet Shizuku weiter auf den abgebrochenen Start
                delay(RETRY_PAUSE_MS)
            }
            val helper = connect(timeout)
            when (val result = if (helper == null) Attempt.Lost else setUp(helper, attempt)) {
                Attempt.Ready -> {
                    _state.value = PowerKeyState.On
                    return
                }
                is Attempt.Problem -> return fail(result.reason)
                Attempt.Lost -> DebugLog.log("POWERKEY", "Versuch $attempt abgebrochen")
            }
        }
        fail("Der Helfer ließ sich nicht starten")
    }

    private suspend fun setUp(helper: IPowerKeyService, attempt: Int): Attempt {
        fun alive() = helper.asBinder().pingBinder()
        delay(SETTLE_MS)
        if (!alive()) return Attempt.Lost

        _state.value = PowerKeyState.Starting(PowerKeyStep.CHECK, attempt)
        val check = remote(null) { Result.success(helper.prepare()) }
        if (!alive()) return Attempt.Lost
        val problem = if (check == null) "Der Helfer antwortet nicht" else check.getOrNull()
        if (problem != null) return Attempt.Problem(problem)
        // Ohne eigene Rückfallebene wird nichts umgestellt.
        if (!restore()) return Attempt.Problem("Lumen kann die Taste nicht selbst zurückstellen")

        _state.value = PowerKeyState.Starting(PowerKeyStep.ARM, attempt)
        val armed = remote(false) { helper.arm(callback) }
        return when {
            !alive() -> Attempt.Lost
            armed -> Attempt.Ready
            else -> Attempt.Problem("Die Taste ließ sich nicht umstellen")
        }
    }

    private suspend fun turnOff() {
        val failed = _state.value as? PowerKeyState.Failed
        if (failed == null && _state.value != PowerKeyState.Off) _state.value = PowerKeyState.Stopping
        release()
        // Nach einem Fehlstart geht der Schalter von selbst aus, der Grund soll aber sichtbar bleiben.
        _state.value = failed ?: PowerKeyState.Off
    }

    private suspend fun fail(reason: String) {
        DebugLog.log("POWERKEY", reason)
        release()
        _state.value = PowerKeyState.Failed(reason)
        // Nach einem Tipp auf den Schalter darf er nicht auf "an" stehen bleiben.
        if (_announce.value && wanted()) {
            settings.setFeature(Feature.POWER_KEY, false)
        } else if (wanted() && restartsLeft > 0) {
            // Automatischer Start (Update, Neustart des Handys): später noch einmal, bis dahin ist die Taste normal.
            restartsLeft--
            scope.launch {
                delay(LATER_MS)
                if (wanted() && _state.value is PowerKeyState.Failed) restart.value++
            }
        }
    }

    /** Taste normal, Helfer beendet. Läuft immer vollständig durch. */
    private suspend fun release() = withContext(NonCancellable) {
        val helper = service
        service = null
        if (helper != null) remote(Unit) { helper.disarm() }
        restore()
        removeHelper()
        PowerCurtain.hide()
    }

    // ---------- Helfer ----------

    private fun helper() = service?.takeIf { it.asBinder().pingBinder() }

    private suspend fun connect(timeout: Long): IPowerKeyService? {
        helper()?.let { return it }
        val result = CompletableDeferred<IPowerKeyService?>()
        waiting = result
        return try {
            Shizuku.bindUserService(args, connection)
            withTimeoutOrNull(timeout) { result.await() }
        } catch (e: RuntimeException) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            DebugLog.log("POWERKEY", "Verbinden: ${e.message}")
            null
        } finally {
            if (waiting === result) waiting = null
        }
    }

    private fun removeHelper() {
        runCatching { Shizuku.unbindUserService(args, connection, true) }
    }

    /** Aufrufe an den Helfer blockieren kurz, deshalb nie auf dem Hauptthread. */
    private suspend fun <T> remote(fallback: T, block: () -> T): T =
        withContext(Dispatchers.IO) { runCatching(block).getOrDefault(fallback) }

    private fun helperLost() {
        service = null
        waiting?.complete(null)
        if (_state.value != PowerKeyState.On) return // beim Starten und Beenden erwartet
        restore()
        PowerCurtain.hide()
        _state.value = PowerKeyState.Waiting
        if (restartsLeft > 0) {
            restartsLeft--
            restart.value++
        } else {
            _state.value = PowerKeyState.Failed("Der Helfer wurde mehrmals beendet")
        }
    }

    /** Ohne Wert gilt Androids normales Verhalten: Display aus und sperren. @return false, wenn das Recht fehlt. */
    private fun restore(): Boolean {
        val allowed = app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        return allowed && runCatching {
            Settings.Global.putString(app.contentResolver, POWER_KEY_SETTING, null)
        }.getOrDefault(false)
    }

    // ---------- Tastendruck ----------

    private val callback = object : IPowerKeyCallback.Stub() {
        override fun onPress(id: Int) = onMain { handlePress(id) }
        override fun onCancel(id: Int) = onMain { PowerCurtain.hide() }
        override fun onStopped() = onMain { helperLost() }
    }

    private fun onMain(block: () -> Unit) {
        scope.launch(Dispatchers.Main) { block() }
    }

    private fun handlePress(id: Int) {
        val helper = service ?: return // der Helfer sperrt dann selbst
        // Es klingelt: Android hat beim Drücken schon stummgeschaltet, mehr soll nicht passieren.
        if (app.getSystemService(AudioManager::class.java)?.mode == AudioManager.MODE_RINGTONE) {
            runCatching { helper.skip(id) }
            return
        }
        val lock = { runCatching { helper.lock(id) }; Unit }
        // Über dem Sperrbildschirm darf Lumen nichts anzeigen.
        val animate = LumenMotion.scaleFactor > 0f &&
            Settings.canDrawOverlays(app) && app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true
        if (!animate || !PowerCurtain.show(app, lock)) lock()
    }
}

/**
 * Startet Lumen nach einem Neustart des Handys oder einem Update. Die eigentliche Arbeit macht
 * [PowerKey.init] beim Prozessstart: Es stellt die Taste vorsorglich zurück.
 */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
