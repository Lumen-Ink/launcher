package app.lumen.launcher

import android.app.Application
import app.lumen.launcher.data.AppRepository
import app.lumen.launcher.data.LauncherSettings
import app.lumen.launcher.media.Downloads
import app.lumen.launcher.media.Playback
import app.lumen.launcher.podcast.PodcastRepository
import app.lumen.launcher.shizuku.PowerKey
import app.lumen.launcher.shizuku.ShizukuBridge
import app.lumen.launcher.system.Banners
import app.lumen.launcher.system.DebugLog
import app.lumen.launcher.system.Hotspot
import app.lumen.launcher.system.Notes
import app.lumen.launcher.routines.Routines
import app.lumen.launcher.system.SystemControls
import app.lumen.launcher.system.Timers
import app.lumen.launcher.system.WeatherRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class LumenApp : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    lateinit var repository: AppRepository
        private set
    lateinit var settings: LauncherSettings
        private set
    lateinit var weather: WeatherRepository
        private set
    lateinit var controls: SystemControls
        private set
    /** Erst beim ersten Zugriff lesen – der Startbildschirm braucht die Podcast-Daten nicht. */
    val podcasts: PodcastRepository by lazy { PodcastRepository(this) }

    override fun onCreate() {
        super.onCreate()
        // Der Mitteilungs-Prozess (":notes") braucht nichts davon und bleibt so klein.
        if (Application.getProcessName() != packageName) return
        settings = LauncherSettings(this)
        DebugLog.init(this, settings.devMode.value)
        scope.launch { settings.devMode.collectLatest(DebugLog::setEnabled) }
        ShizukuBridge.init(this)
        Banners.init(this, settings)
        PowerKey.init(this, settings)
        Routines.init(this, settings)
        Timers.init(this) // plant laufende Timer neu ein, z. B. nach einem Neustart
        Hotspot.init(this) // nur ein Empfänger für Zustandswechsel
        scope.launch { settings.notifications.collect { Notes.setEnabled(this@LumenApp, it) } }
        weather = WeatherRepository(this)
        controls = SystemControls(this)
        // Preferences/Downloadordner lesen darf den ersten Frame nicht blockieren.
        scope.launch(Dispatchers.IO) {
            Downloads.init(this@LumenApp)
        }
        // Fortschritt wird auch gespeichert, wenn im Hintergrund weitergehört wird.
        Playback.onProgress = { id, pos, dur -> podcasts.saveProgress(id, pos, dur) }
        // App-Liste & Icons laden, sobald der Prozess startet – noch bevor die Activity zeichnet.
        repository = AppRepository(this).also { it.start() }
    }
}
