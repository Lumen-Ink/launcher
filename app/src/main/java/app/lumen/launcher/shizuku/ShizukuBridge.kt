package app.lumen.launcher.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import app.lumen.launcher.system.DebugLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

object SystemAction {
    const val WIFI = 1
    const val BLUETOOTH = 2
    const val DATA = 3
    const val AIRPLANE = 4
    const val DARK = 5
    const val DND = 6
    const val HOTSPOT = 7

    const val LOCK = 1
    const val REBOOT = 2
    const val SHUTDOWN = 3
}

enum class ShizukuState { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }

/**
 * Verbindung zu Shizuku. Der Dienst mit Shell-Rechten startet erst bei der ersten Aktion und
 * wird nach kurzer Ruhe wieder beendet – im Alltag läuft dafür also nichts mit.
 */
object ShizukuBridge {
    private val MANAGERS = listOf("moe.shizuku.privileged.api", "com.hamondev.shevery")
    private const val REQUEST = 4711
    private const val IDLE_MS = 45_000L

    /** Bei Änderungen an [SystemActionsService] erhöhen, damit Shizuku keinen alten Stand weiterlaufen lässt. */
    private const val SERVICE_VERSION = 4

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val binding = Mutex()
    private lateinit var app: Context

    private val _state = MutableStateFlow(ShizukuState.NOT_RUNNING)
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    // Nur im Main-Thread verwendet
    private var service: ISystemActions? = null
    private var waiting: CompletableDeferred<ISystemActions?>? = null
    private var running = 0
    private var idle: Job? = null

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(app.packageName, SystemActionsService::class.java.name))
            .daemon(false) // endet spätestens mit Lumen
            .processNameSuffix("actions")
            .debuggable(false)
            .version(SERVICE_VERSION)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = binder?.takeIf { it.pingBinder() }?.let(ISystemActions.Stub::asInterface)
            waiting?.complete(service)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            waiting?.complete(null)
        }
    }

    fun init(context: Context) {
        app = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky { scope.launch { refresh() } }
        Shizuku.addBinderDeadListener {
            scope.launch {
                service = null
                waiting?.complete(null)
                refresh()
            }
        }
        Shizuku.addRequestPermissionResultListener { _, _ -> scope.launch { refresh() } }
        refresh()
    }

    fun refresh() {
        _state.value = runCatching {
            when {
                !Shizuku.pingBinder() -> if (installed()) ShizukuState.NOT_RUNNING else ShizukuState.NOT_INSTALLED
                Shizuku.isPreV11() -> ShizukuState.NOT_RUNNING // zu alt, muss aktualisiert werden
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuState.READY
                else -> ShizukuState.NO_PERMISSION
            }
        }.getOrDefault(ShizukuState.NOT_RUNNING)
    }

    /** Shizuku selbst oder ein kompatibler Ableger. null = nichts davon installiert. */
    private fun manager(): String? = MANAGERS.firstOrNull { runCatching { app.packageManager.getPackageInfo(it, 0) }.isSuccess }

    private fun installed() = manager() != null

    /** Der nächste sinnvolle Schritt: installieren, starten oder Zugriff erlauben. */
    fun connect(context: Context) {
        refresh()
        when (_state.value) {
            ShizukuState.NOT_INSTALLED -> open(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            ShizukuState.NO_PERMISSION -> runCatching {
                // Dauerhaft abgelehnt: Shizuku fragt nicht mehr, dort lässt es sich ändern.
                if (Shizuku.shouldShowRequestPermissionRationale()) openApp(context) else Shizuku.requestPermission(REQUEST)
            }.onFailure { openApp(context) }
            ShizukuState.NOT_RUNNING, ShizukuState.READY -> openApp(context)
        }
    }

    private fun openApp(context: Context) {
        manager()?.let(context.packageManager::getLaunchIntentForPackage)?.let { open(context, it) }
    }

    private fun open(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Führt eine Aktion aus. null = Shizuku ist nicht bereit oder die Verbindung ist abgebrochen. */
    suspend fun <T> call(block: (ISystemActions) -> T): T? = withContext(Dispatchers.Main.immediate) {
        if (_state.value != ShizukuState.READY) return@withContext null
        idle?.cancel()
        running++
        try {
            val actions = bind() ?: return@withContext null
            withContext(Dispatchers.IO) {
                runCatching { block(actions) }
                    .onFailure { DebugLog.log("SHIZUKU", "${it.javaClass.simpleName} ${it.message}") }
                    .getOrNull()
            }
        } finally {
            running--
            if (running == 0) idle = scope.launch {
                delay(IDLE_MS)
                service = null
                runCatching { Shizuku.unbindUserService(args, connection, true) }
            }
        }
    }

    private suspend fun bind(): ISystemActions? = binding.withLock {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        val result = CompletableDeferred<ISystemActions?>()
        waiting = result
        runCatching { Shizuku.bindUserService(args, connection) }.onFailure {
            DebugLog.log("SHIZUKU", "Start fehlgeschlagen: ${it.message}")
            result.complete(null)
        }
        withTimeoutOrNull(10_000) { result.await() }.also { waiting = null }
    }

    suspend fun toggle(what: Int, on: Boolean): Boolean = call { it.toggle(what, on) } == true
    suspend fun power(what: Int): Boolean = call { it.power(what) } == true
}
