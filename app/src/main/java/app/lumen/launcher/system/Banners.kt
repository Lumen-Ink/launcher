package app.lumen.launcher.system

import android.Manifest
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.LauncherSettings
import app.lumen.launcher.shizuku.ShizukuBridge
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Blendet Androids Mitteilungs-Banner aus, solange Lumen zu sehen ist (dort gibt es den Leuchtrand).
 *
 * Die Einstellung dafür gilt für alle Apps und auch für Anrufe. Ohne Banner würde ein Anruf auf
 * dem entsperrten Handy nur klingeln, ohne dass man ihn annehmen kann. Deshalb gilt:
 *  • Ausgeblendet wird nur, solange der Mitteilungsdienst verbunden ist und kein Anruf oder Wecker läuft.
 *  • Kommt einer, sind Banner sofort wieder an, und Lumen öffnet die Seite, die die App dafür vorsieht.
 *  • Beim Verlassen von Lumen und bei jedem Start wird zurückgestellt.
 *  • Stürzt Lumen ab, stellt der Mitteilungsdienst in seinem eigenen Prozess sofort zurück. Er meldet
 *    sich erst als verbunden, wenn er Lumens Ende mitbekommt (siehe NotesProcess.kt, [BannerSwitch]).
 *
 * Die Zustände hier gehören dem Hauptthread, umgestellt wird der Reihe nach in einem eigenen Thread.
 */
object Banners {
    private const val OLD_KEY = "banners_hidden"

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "banners") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: Context

    private var enabled = false
    private var visible = false
    private var connected = false
    private var urgent = false
    private var hide = false

    /** Sind die Banner gerade wirklich durch Lumen aus? [hide] ist nur der Wunsch. */
    @Volatile
    private var hidden = false

    private val _access = MutableStateFlow(false)

    /** Darf Lumen die Banner überhaupt umstellen? */
    val access: StateFlow<Boolean> = _access.asStateFlow()

    fun init(context: Context, settings: LauncherSettings) {
        app = context.applicationContext
        _access.value = granted()
        worker.execute {
            restoreOld()
            show()
        }
        scope.launch {
            settings.features.collect {
                enabled = Feature.HIDE_BANNER in it
                update()
            }
        }
    }

    fun granted() = app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Erteilt das nötige Recht über Shizuku. Nur nach einem Tipp auf den Schalter. @return false, wenn es fehlt */
    suspend fun requestAccess(): Boolean {
        val ok = granted() || (ShizukuBridge.call { it.grantSettings() } == true && granted())
        _access.value = ok
        if (ok && hide) worker.execute { hide() } // war schon gewünscht, ging bisher nur nicht
        return ok
    }

    /** Ist Lumen gerade im Vordergrund? */
    fun setVisible(on: Boolean) {
        visible = on
        if (on) _access.value = granted()
        update()
    }

    /**
     * Vom Mitteilungsdienst.
     * @param launch Seite eines gerade neu eingegangenen Anrufs oder Weckers
     */
    internal fun onState(connected: Boolean, urgent: Boolean, launch: PendingIntent?) {
        val wasHidden = hidden
        this.connected = connected
        this.urgent = urgent
        update()
        // Waren Banner an, hat Android selbst schon eins gezeigt.
        if (wasHidden && launch != null) open(launch)
    }

    private fun update() {
        val next = enabled && visible && connected && !urgent
        if (next == hide) return
        hide = next
        worker.execute { if (next) hide() else show() }
    }

    private fun open(intent: PendingIntent) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                intent.send(app, 0, null, null, null, null, options.toBundle())
            } else {
                intent.send()
            }
        }.onFailure { DebugLog.log("BANNER", "Öffnen: ${it.javaClass.simpleName}") }
    }

    // ---------- Nur im eigenen Thread ----------

    private fun hide() {
        if (granted() && BannerSwitch.hide(app)) hidden = true
    }

    private fun show() {
        if (BannerSwitch.restore(app)) hidden = false
    }

    /** Die erste Version hat es sich noch anders gemerkt. Beim Update können die Banner gerade aus sein. */
    private fun restoreOld() {
        val prefs = app.getSharedPreferences("lumen_banners", Context.MODE_PRIVATE)
        if (prefs.getBoolean(OLD_KEY, false) && BannerSwitch.write(app, "1")) prefs.edit(commit = true) { remove(OLD_KEY) }
    }
}
