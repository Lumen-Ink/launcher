@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.lumen.launcher.media

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.lumen.launcher.MainActivity

/**
 * Hält den Player im Hintergrund am Leben. Media3 kümmert sich um die
 * Medien-Benachrichtigung (Sperrbildschirm, Kopfhörer-Tasten, Bluetooth).
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    /**
     * Ein gestarteter Dienst hebt Lumen auf Priorität 500, und Nothing OS friert bei jeder Home-Wischgeste
     * Apps mit 250–899 ein (600 = Home ist ausgenommen, siehe NotesProcess.kt). Läuft nichts, wird deshalb der
     * Startzustand beendet. Player und pausierte Folge bleiben, weil [Playback] den Dienst gebunden hält.
     * Beim Abspielen startet Media3 ihn wieder im Vordergrund (Priorität 200, ebenfalls ausgenommen).
     */
    private val handler = Handler(Looper.getMainLooper())
    private val endStart = Runnable { endStartIfIdle() }
    private var lastStartId = 0

    private val idleListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_TIMELINE_CHANGED)) checkLater()
        }
    }

    private fun checkLater() {
        handler.removeCallbacks(endStart)
        handler.postDelayed(endStart, IDLE_MS)
    }

    private fun endStartIfIdle() {
        if (lastStartId == 0) return
        val player = session?.player
        val active = player != null && player.playWhenReady && player.mediaItemCount > 0 &&
            (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY)
        if (active) return
        // Media3 beendet den Vordergrund beim Pausieren selbst. Noch nicht so weit? Dann später.
        if (isPlaybackOngoing) return checkLater()
        // Mit der Nummer: Kam inzwischen ein neuer Start dazu (Weiterhören), passiert nichts.
        if (stopSelfResult(lastStartId)) {
            lastStartId = 0
            Playback.refreshPriority(applicationContext)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        checkLater()
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(Playback.dataSourceFactory(this)))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // Kopfhörer raus → Pause
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(30_000)
            .build()

        val openLauncher = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val mediaSession = MediaSession.Builder(this, player).setSessionActivity(openLauncher).build()
        session = mediaSession
        addSession(mediaSession)
        player.addListener(idleListener)
        Playback.attach(player)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(endStart)
        Playback.detach()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private companion object {
        const val IDLE_MS = 1_500L
    }
}
