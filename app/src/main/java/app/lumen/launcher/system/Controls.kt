package app.lumen.launcher.system

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationManagerCompat
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

@Immutable
data class ControlState(
    val wifi: Boolean = false,
    val bluetooth: Boolean = false,
    val data: Boolean = false,
    val dnd: Boolean = false,
    val torch: Boolean = false,
    val airplane: Boolean = false,
    val dark: Boolean = false,
    val muted: Boolean = false,
    val brightness: Float = 0.5f,
    val volume: Float = 0.5f,
    /** Je Lautstärke aus [VolumeKind]. */
    val volumes: Map<VolumeKind, Float> = emptyMap(),
    val canWriteSettings: Boolean = false,
)

/**
 * Was eine normale App seit Android 10 darf: Lautstärke & Klingelmodus direkt,
 * Helligkeit mit WRITE_SETTINGS, WLAN/Flugmodus/Dunkelmodus nur über System-Panels.
 */
enum class VolumeKind(val stream: Int, val label: String) {
    RING(AudioManager.STREAM_RING, "Klingelton"),
    NOTIFICATION(AudioManager.STREAM_NOTIFICATION, "Mitteilungen"),
    ALARM(AudioManager.STREAM_ALARM, "Wecker"),
}

class SystemControls(private val context: Context) {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val wifiManager = context.applicationContext.getSystemService(WifiManager::class.java)
    private val resolver = context.contentResolver

    private val camera = context.getSystemService(CameraManager::class.java)
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var torchOn = false
    private val torchCamera: String? by lazy {
        runCatching {
            camera?.cameraIdList?.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()?.also { id ->
            // Bleibt auch richtig, wenn die Taschenlampe woanders geschaltet wird.
            camera?.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == id) torchOn = enabled
                }
            }, Handler(Looper.getMainLooper()))
        }
    }

    /** @return false, wenn es kein Licht gibt oder die Kamera gerade benutzt wird. */
    fun toggleTorch(): Boolean {
        val id = torchCamera ?: return false
        return runCatching { camera?.setTorchMode(id, !torchOn); torchOn = !torchOn }.isSuccess
    }

    fun read(): ControlState {
        torchCamera // meldet sich beim ersten Mal für den Zustand an
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ControlState(
            wifi = wifiManager?.isWifiEnabled == true,
            bluetooth = Settings.Global.getInt(resolver, Settings.Global.BLUETOOTH_ON, 0) != 0,
            data = runCatching { telephony?.isDataEnabled == true }.getOrDefault(false),
            dnd = notifications?.currentInterruptionFilter?.let {
                it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            } == true,
            torch = torchOn,
            airplane = Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
            dark = (Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES,
            muted = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL,
            brightness = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f,
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume,
            volumes = VolumeKind.entries.associateWith { kind ->
                val min = audio.getStreamMinVolume(kind.stream)
                val span = (audio.getStreamMaxVolume(kind.stream) - min).coerceAtLeast(1)
                (audio.getStreamVolume(kind.stream) - min).toFloat() / span
            },
            canWriteSettings = Settings.System.canWrite(context),
        )
    }

    /** @return false, wenn Android es ablehnt, z. B. im Modus "Nicht stören". */
    fun setVolume(kind: VolumeKind, fraction: Float): Boolean = runCatching {
        val min = audio.getStreamMinVolume(kind.stream)
        val max = audio.getStreamMaxVolume(kind.stream)
        audio.setStreamVolume(kind.stream, (min + fraction * (max - min)).roundToInt(), 0)
    }.isSuccess

    fun setVolume(fraction: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (fraction * max).roundToInt(), 0)
    }

    fun setBrightness(fraction: Float): Boolean {
        if (!Settings.System.canWrite(context)) return false
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, (fraction * 255).roundToInt().coerceIn(1, 255))
        return true
    }

    /** Normal ↔ Vibration (Lautlos inkl. DND würde Zugriff auf "Nicht stören" erfordern). */
    fun toggleMute() {
        runCatching {
            audio.ringerMode =
                if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE
                else AudioManager.RINGER_MODE_NORMAL
        }
    }

    fun wifiPanel() = Intent(Settings.Panel.ACTION_WIFI)
    fun bluetoothSettings() = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    fun wifiSettings() = Intent(Settings.ACTION_WIFI_SETTINGS)
    fun dataPanel() = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
    fun dndSettings() = Intent("android.settings.ZEN_MODE_SETTINGS")
    fun airplaneSettings() = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
    fun displaySettings() = Intent(Settings.ACTION_DISPLAY_SETTINGS)
    fun homeSettings() = Intent(Settings.ACTION_HOME_SETTINGS)
    fun writeSettingsPermission() =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
    fun notificationAccess() = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
}

// ---------- Läuft gerade ----------

sealed interface NowPlaying {
    data object NoAccess : NowPlaying
    data object Idle : NowPlaying
    /** Funktioniert für fremde Media-Sessions und für Lumens eigenen Player. */
    class Active(
        val title: String,
        val artist: String?,
        val playing: Boolean,
        private val onToggle: () -> Unit,
        private val onNext: (() -> Unit)? = null,
    ) : NowPlaying {
        fun toggle() = onToggle()

        /** true, wenn der Player zum nächsten Titel springen kann. */
        val canSkip: Boolean get() = onNext != null
        fun next() = onNext?.invoke() ?: Unit
    }
}

fun Context.hasMediaAccess(): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

fun Context.nowPlaying(): Flow<NowPlaying> = callbackFlow {
    if (!hasMediaAccess()) {
        trySend(NowPlaying.NoAccess)
        awaitClose { }
        return@callbackFlow
    }
    val manager = getSystemService(MediaSessionManager::class.java)
    val component = ComponentName(this@nowPlaying, MediaListener::class.java)
    val handler = Handler(Looper.getMainLooper())
    val watcher = MediaWatcher(handler) { trySend(it) }
    val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { watcher.pick(it) }

    runCatching {
        watcher.pick(manager.getActiveSessions(component))
        manager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
    }.onFailure { trySend(NowPlaying.NoAccess) }

    awaitClose {
        runCatching { manager.removeOnActiveSessionsChangedListener(sessionsListener) }
        watcher.release()
    }
}

/** Vorlese-Dienst von Nothings News-Widget. Er ist ständig angemeldet, auch wenn nichts läuft. */
private val IGNORED_PLAYERS = setOf("com.nothing.hearthstone")

/** Beobachtet alle Player: Ob einer wirklich läuft, kann sich ändern, ohne dass sich die Liste ändert. */
private class MediaWatcher(
    private val handler: Handler,
    private val emit: (NowPlaying) -> Unit,
) {
    private var watched = emptyList<Pair<MediaController, MediaController.Callback>>()

    fun pick(sessions: List<MediaController>?) {
        release()
        watched = sessions.orEmpty().filter { it.packageName !in IGNORED_PLAYERS }.map { controller ->
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = push()
                override fun onPlaybackStateChanged(state: PlaybackState?) = push()
                override fun onSessionDestroyed() {
                    watched = watched.filterNot { it.first === controller }
                    push()
                }
            }
            controller.registerCallback(callback, handler)
            controller to callback
        }
        push()
    }

    fun release() {
        watched.forEach { (controller, callback) -> controller.unregisterCallback(callback) }
        watched = emptyList()
    }

    private fun push() {
        // Angemeldet heißt noch nicht, dass etwas läuft oder pausiert ist.
        val c = watched.map { it.first }
            .filter { it.playbackState?.state in SHOWN_STATES && !it.title().isNullOrBlank() }
            .let { list -> list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull() }
        val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
        emit(
            if (c == null) NowPlaying.Idle
            else NowPlaying.Active(
                title = c.title().orEmpty(),
                artist = c.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
                playing = playing,
                onToggle = { if (playing) c.transportControls.pause() else c.transportControls.play() },
                onNext = if ((c.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) {
                    { c.transportControls.skipToNext() }
                } else {
                    null
                },
            )
        )
    }

    private fun MediaController.title() = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)

    private companion object {
        val SHOWN_STATES = setOf(
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_PAUSED, PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_CONNECTING, PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
        )
    }
}
