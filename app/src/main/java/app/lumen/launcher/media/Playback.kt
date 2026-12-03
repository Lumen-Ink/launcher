@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.lumen.launcher.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import app.lumen.launcher.net.Http
import app.lumen.launcher.system.DebugLog
import app.lumen.launcher.system.NowPlaying
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.AccentSets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Was gerade im eigenen Player läuft – für Mini-Player, Steuerung und Fortschritt. */
enum class MediaKind { PODCAST }

/**
 * Zugang zum Player, der im [PlaybackService] lebt (gleicher Prozess).
 * Der Dienst hält die Wiedergabe im Hintergrund am Leben und zeigt die Medien-Benachrichtigung.
 */
object Playback {

    private const val TAG = "LumenPlayback"

    /** Aktives Theme für das System-Cover; wird vom ViewModel gesetzt. */
    @Volatile
    private var coverAccent: AccentSet = AccentSets.all.first()
    private var coverCache: Pair<String, ByteArray>? = null

    fun setCoverAccent(accent: AccentSet) {
        coverAccent = accent
    }

    /** Lumen-Cover einmal pro Theme erzeugen – lokal, ohne Netzwerk. */
    private suspend fun coverBytes(context: Context): ByteArray? {
        val accent = coverAccent
        val cached = coverCache
        if (cached?.first == accent.look) return cached.second
        return LumenCover.bytes(context, accent)?.also { coverCache = accent.look to it }
    }

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _now = MutableStateFlow<NowPlaying.Active?>(null)
    /** Eigene Wiedergabe als "Läuft gerade" – null, wenn nichts geladen ist. */
    val now: StateFlow<NowPlaying.Active?> = _now.asStateFlow()

    private val _kind = MutableStateFlow<MediaKind?>(null)
    val kind: StateFlow<MediaKind?> = _kind.asStateFlow()

    private val _artwork = MutableStateFlow<String?>(null)
    /** Cover der laufenden Podcast-Folge für den großen Player. */
    val artwork: StateFlow<String?> = _artwork.asStateFlow()

    private val _podcastSpeed = MutableStateFlow(1f)
    val podcastSpeed: StateFlow<Float> = _podcastSpeed.asStateFlow()

    fun setPodcastSpeed(speed: Float) {
        _podcastSpeed.value = speed
        if (_kind.value == MediaKind.PODCAST) player.value?.setPlaybackSpeed(speed)
    }

    private fun status(text: String) = DebugLog.log("PLAYER", text)

    /** Wird alle paar Sekunden mit (mediaId, Position) aufgerufen, solange ein Podcast läuft. */
    var onProgress: ((mediaId: String, positionMs: Long, durationMs: Long) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var progressJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)

        override fun onTracksChanged(tracks: Tracks) {
            _player.value?.let(::publish)
        }

        override fun onPlayerError(error: PlaybackException) {
            val art = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Netzwerk"
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "HTTP-Status"
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "Kein Zugriff"
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "Dekoder"
                else -> "Code ${error.errorCode}"
            }
            val detail = error.message ?: error.cause?.message ?: "unbekannt"
            status("Fehler ($art) – $detail")
            DebugLog.log("ERROR", "code=${error.errorCode} type=$art detail=$detail")
            Log.e(TAG, "Player-Fehler: $art / $detail", error)
            _player.value?.let(::publish)
        }
    }

    internal fun attach(player: ExoPlayer) {
        player.addListener(listener)
        _player.value = player
        publish(player)
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                delay(5_000)
                // Beim Pausieren speichert publish() schon – im Stillstand nicht alle 5 s weiterschreiben.
                if (player.isPlaying) saveProgress(player)
            }
        }
    }

    internal fun detach() {
        progressJob?.cancel()
        _player.value?.let { saveProgress(it); it.removeListener(listener) }
        _player.value = null
        _now.value = null
        _kind.value = null
        status("–")
    }

    /** Hält den Dienst am Leben, ohne ihn zu starten. Eine Bindung im eigenen Prozess ändert dessen Priorität nicht. */
    private var keepAlive: ServiceConnection? = null

    private fun bind(app: Context) {
        if (keepAlive != null) return
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) = Unit
            override fun onServiceDisconnected(name: ComponentName?) = Unit

            // Der Dienst gibt hier bewusst nichts zurück. Die Bindung gilt trotzdem, bis sie gelöst wird.
            override fun onNullBinding(name: ComponentName?) = Unit

            override fun onBindingDied(name: ComponentName?) {
                if (keepAlive === this) keepAlive = null
                runCatching { app.unbindService(this) }
            }
        }
        if (app.bindService(Intent(app, PlaybackService::class.java), connection, Context.BIND_AUTO_CREATE)) {
            keepAlive = connection
        } else {
            runCatching { app.unbindService(connection) }
        }
    }

    /**
     * Android berechnet die Priorität nicht neu, wenn ein gebundener Dienst nur seinen Startzustand verliert.
     * Nach dem Pausieren von außen (Kopfhörer, Mitteilung) bliebe Lumen deshalb auf 500, bis man es einmal
     * öffnet. Eine zusätzliche, sofort wieder gelöste Bindung stößt die Berechnung an.
     */
    internal fun refreshPriority(app: Context) {
        if (keepAlive == null) return // nicht gebunden: Der Dienst endet gerade ganz
        val nudge = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) = Unit
            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        runCatching { app.bindService(Intent(app, PlaybackService::class.java), nudge, Context.BIND_AUTO_CREATE) }
        runCatching { app.unbindService(nudge) }
    }

    /** Erstellt den Dienst (falls nötig) und liefert den Player, sobald er bereit ist. */
    suspend fun awaitPlayer(context: Context): ExoPlayer {
        player.value?.let { return it }
        bind(context.applicationContext)
        return player.filterNotNull().first()
    }

    fun dataSourceFactory(context: Context): DataSource.Factory =
        DefaultDataSource.Factory(context, OkHttpDataSource.Factory(Http.client).setUserAgent(Http.USER_AGENT))

    /** Spielt einen lokalen Download ab (eine Datei). */
    suspend fun playDownloaded(context: Context, item: DownloadedMedia, startMs: Long = 0L) {
        val player = awaitPlayer(context)
        saveProgress(player)
        val file = java.io.File(item.path)
        if (!file.exists()) {
            status("Download fehlt")
            DebugLog.log("DL", "Datei fehlt: ${item.path}")
            return
        }
        val cover = coverBytes(context)
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.subtitle)
            .apply {
                if (cover != null) setArtworkData(cover, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                else setArtworkUri(item.artwork?.let(Uri::parse))
            }
            .build()
        val mediaItem = MediaItem.Builder()
            .setMediaId(item.id)
            .setUri(Uri.fromFile(file))
            .setMediaMetadata(metadata)
            .build()
        val localFactory = DefaultDataSource.Factory(context)
        val source = ProgressiveMediaSource.Factory(localFactory).createMediaSource(mediaItem)
        _kind.value = item.kind
        player.setPlaybackSpeed(if (item.kind == MediaKind.PODCAST) _podcastSpeed.value else 1f)
        status("offline")
        player.setMediaSource(source, startMs)
        player.prepare()
        player.play()
    }

    suspend fun playPodcast(
        context: Context,
        id: String,
        title: String,
        show: String?,
        artwork: String?,
        audioUrl: String,
        startMs: Long,
    ) {
        val player = awaitPlayer(context)
        val cover = coverBytes(context)
        val details = MediaMetadata.Builder().setTitle(title).setArtist(show)
        if (cover != null) details.setArtworkData(cover, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        else details.setArtworkUri(artwork?.let(Uri::parse))
        val item = MediaItem.Builder()
            .setMediaId(id)
            .setUri(audioUrl)
            .setMediaMetadata(details.build())
            .build()
        _kind.value = MediaKind.PODCAST
        _artwork.value = artwork
        player.setPlaybackSpeed(_podcastSpeed.value)
        player.setMediaItem(item, startMs)
        player.prepare()
        player.play()
    }

    fun togglePlay() {
        val p = player.value ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun seekBy(deltaMs: Long) {
        val p = player.value ?: return
        p.seekTo((p.currentPosition + deltaMs).coerceAtLeast(0))
    }

    fun stop() {
        val p = player.value ?: return
        saveProgress(p)
        p.stop()
        p.clearMediaItems()
        _kind.value = null
    }

    private fun publish(player: Player) {
        if (player.mediaItemCount == 0) {
            _now.value = null
            return
        }
        val md = player.mediaMetadata
        _now.value = NowPlaying.Active(
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString(),
            playing = player.isPlaying,
            onToggle = { togglePlay() },
        )
        if (!player.isPlaying) saveProgress(player)
    }

    private fun saveProgress(player: Player) {
        val id = player.currentMediaItem?.mediaId ?: return
        val position = player.currentPosition
        val duration = player.duration.takeIf { it > 0 } ?: 0L
        when (_kind.value) {
            MediaKind.PODCAST -> onProgress?.invoke(id, position, duration)
            else -> Unit
        }
    }
}
