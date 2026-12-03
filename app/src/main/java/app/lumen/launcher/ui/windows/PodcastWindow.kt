package app.lumen.launcher.ui.windows

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.launcher.media.DownloadedMedia
import app.lumen.launcher.media.Downloads
import app.lumen.launcher.media.MediaKind
import app.lumen.launcher.media.Playback
import app.lumen.launcher.podcast.Episode
import app.lumen.launcher.podcast.Podcast
import app.lumen.launcher.podcast.PodcastRepository
import app.lumen.launcher.ui.components.LoadingMessage
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import coil3.compose.AsyncImage
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@Stable
class PodcastState {
    var input by mutableStateOf("")
    var results by mutableStateOf<List<Podcast>>(emptyList())
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    /** Gesetzt = Episodenliste dieses Podcasts offen. */
    var open by mutableStateOf<Podcast?>(null)
    var episodes by mutableStateOf<List<Episode>>(emptyList())
    var loadingFeed by mutableStateOf(false)
    /** Scrollposition der Übersicht – bleibt beim Zurückgehen erhalten. */
    val overviewList = LazyListState()
    /** Großer Player offen. */
    var playerOpen by mutableStateOf(false)
}

@Composable
fun PodcastWindow(state: PodcastState, repo: PodcastRepository, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val subscriptions by repo.subscriptions.collectAsState()
    val progress by repo.progress.collectAsState()
    val now by Playback.now.collectAsState()
    val kind by Playback.kind.collectAsState()
    val player by Playback.player.collectAsState()
    val downloads by Downloads.items.collectAsState()
    val dlProgress by Downloads.progress.collectAsState()
    val accent = LocalAccent.current.middle
    val ink = SlabColors.Cream
    val sectionEnter = fadeIn() + expandVertically()
    val sectionExit = fadeOut() + shrinkVertically()

    fun openFeed(p: Podcast) {
        state.open = p
        state.episodes = emptyList()
        scope.launch {
            state.loadingFeed = true
            runCatching { repo.fetch(p.feedUrl) }
                .onSuccess { (podcast, episodes) ->
                    // Inzwischen zurückgegangen oder einen anderen geöffnet → nicht wieder hineinspringen.
                    if (state.open?.feedUrl == p.feedUrl) {
                        state.open = podcast.copy(image = podcast.image ?: p.image)
                        state.episodes = episodes
                    }
                }
                .onFailure { if (state.open?.feedUrl == p.feedUrl) state.message = "Feed konnte nicht geladen werden." }
            if (state.open == null || state.open?.feedUrl == p.feedUrl) state.loadingFeed = false
        }
    }

    /** Suchbegriff → Podcast-Verzeichnis; URL → Feed direkt abonnieren. */
    fun submit() {
        val text = state.input.trim()
        if (text.isEmpty()) return
        keyboard?.hide()
        scope.launch {
            state.busy = true
            state.message = null
            if (text.startsWith("http://") || text.startsWith("https://")) {
                runCatching { repo.fetch(text) }
                    .onSuccess { (podcast, _) ->
                        repo.subscribe(podcast)
                        state.input = ""
                        Toast.makeText(context, "Abonniert: ${podcast.title}", Toast.LENGTH_SHORT).show()
                    }
                    .onFailure { state.message = "Unter dieser Adresse wurde kein RSS-Feed gefunden." }
            } else {
                runCatching { repo.search(text) }
                    .onSuccess { state.results = it; if (it.isEmpty()) state.message = "Nichts gefunden." }
                    .onFailure { state.message = "Suche fehlgeschlagen – Netz prüfen." }
            }
            state.busy = false
        }
    }

    /** X in der Suchleiste: Suchergebnisse weg, nur noch Abos und Downloads. */
    fun clearSearch() {
        state.input = ""
        state.results = emptyList()
        state.message = null
        keyboard?.hide()
    }

    fun play(podcast: Podcast, e: Episode) {
        scope.launch {
            // Gespeicherte Folgen kommen aus dem lokalen Ordner – offline und ohne Streaming.
            val file = Downloads.get(Downloads.podcastId(e.id))?.let { File(it.path).takeIf(File::exists) }
            Playback.playPodcast(
                context = context,
                id = e.id,
                title = e.title,
                show = podcast.title,
                artwork = e.image ?: podcast.image,
                audioUrl = file?.let { Uri.fromFile(it).toString() } ?: e.audioUrl,
                startMs = repo.resumePosition(e.id),
            )
        }
    }

    fun download(podcast: Podcast, e: Episode) {
        scope.launch {
            runCatching { Downloads.downloadPodcast(context, e, podcast.title, podcast.image) }
                .onSuccess { Toast.makeText(context, "Folge gespeichert – offline verfügbar", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, "Download fehlgeschlagen: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    BackHandler(enabled = state.open != null) { state.open = null }

    val lastOpen = rememberLast(state.open)

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = state.open != null,
            transitionSpec = { pageTransition(forward = targetState) },
            label = "podcast-screen",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { inFeed ->
            val openPodcast = lastOpen // behält den Podcast, während seine Seite hinausgleitet
            Column(Modifier.fillMaxSize().background(SlabColors.Night)) {
        if (!inFeed || openPodcast == null) {
            // ---------- Übersicht ----------
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(accent)
                    .topBarPadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 16.dp)
            ) {
                BackButton(SlabColors.Black, onClose)
                Spacer(Modifier.height(18.dp))
                BasicText("Podcasts", style = SlabType.Headline.copy(color = SlabColors.Black))
                BasicText("RSS-Feeds · eigener Player", style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.7f)))
                Spacer(Modifier.height(14.dp))
                WindowSearchField(
                    value = state.input,
                    onValueChange = { v -> state.input = v; if (v.isBlank()) clearSearch() },
                    hint = "Podcast suchen oder Feed-URL",
                    onGo = ::submit,
                    onClear = ::clearSearch,
                )
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = state.overviewList,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.busy) item { LoadingMessage("Lädt …", ink) }
                state.message?.let { m -> item { CenterMessage(m, ink) } }
                item(key = "search-results") {
                    AnimatedVisibility(visible = state.results.isNotEmpty(), enter = sectionEnter, exit = sectionExit) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            WindowLabel("Suchergebnisse", ink)
                            state.results.forEach { p ->
                                val subscribed = subscriptions.any { it.feedUrl == p.feedUrl }
                                PodcastRow(p, ink, onClick = { openFeed(p) }) {
                                    CircleButton(
                                        if (subscribed) Icons.Rounded.Check else Icons.Rounded.Add,
                                        { if (subscribed) repo.unsubscribe(p.feedUrl) else repo.subscribe(p) },
                                        ink, size = 38.dp,
                                        filled = if (subscribed) accent else null,
                                        iconTint = if (subscribed) SlabColors.Black else ink,
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "subscribed") {
                    AnimatedVisibility(visible = subscriptions.isNotEmpty(), enter = sectionEnter, exit = sectionExit) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            WindowLabel("Abonniert", ink, Modifier.padding(top = 8.dp))
                            subscriptions.forEach { p -> PodcastRow(p, ink, onClick = { openFeed(p) }) }
                        }
                    }
                }
                if (subscriptions.isEmpty()) {
                    item { CenterMessage("Noch keine Abos. Such oben nach einem Podcast oder füge eine RSS-Adresse ein.", ink) }
                }
                val audioDownloads = downloads.filter { it.kind == MediaKind.PODCAST }
                item(key = "podcast-downloads") {
                    AnimatedVisibility(visible = audioDownloads.isNotEmpty(), enter = sectionEnter, exit = sectionExit) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            WindowLabel("Downloads", ink, Modifier.padding(top = 8.dp))
                            audioDownloads.forEach { d ->
                                DownloadedPodcastRow(
                                    d = d,
                                    ink = ink,
                                    onPlay = {
                                        val episode = Episode(
                                            id = d.id.removePrefix("pod:"),
                                            title = d.title,
                                            audioUrl = Uri.fromFile(File(d.path)).toString(),
                                            publishedMs = null,
                                            durationSec = null,
                                            description = null,
                                            image = d.artwork,
                                        )
                                        play(Podcast("", d.subtitle ?: "Podcast", null, d.artwork), episode)
                                    },
                                    onDelete = { Downloads.delete(d.id) },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // ---------- Episoden ----------
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(accent)
                    .topBarPadding()
                    .padding(16.dp)
            ) {
                BackButton(SlabColors.Black) { state.open = null }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(openPodcast.image, 76)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        BasicText(openPodcast.title, style = SlabType.Title.copy(color = SlabColors.Black), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        openPodcast.author?.let { BasicText(it, style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.7f)), maxLines = 1) }
                        Spacer(Modifier.height(8.dp))
                        val subscribed = subscriptions.any { it.feedUrl == openPodcast.feedUrl }
                        AnimatedContent(
                            targetState = subscribed,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "podcast-sub",
                        ) { isSubscribed ->
                            val scale by animateFloatAsState(
                                targetValue = if (isSubscribed) 1.04f else 1f,
                                animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
                                label = "podcast-sub-scale",
                            )
                            BasicText(
                                if (isSubscribed) "Abo beenden" else "Abonnieren",
                                style = SlabType.SmallBold.copy(color = SlabColors.Black),
                                modifier = Modifier
                                    .graphicsLayer { scaleX = scale; scaleY = scale }
                                    .pressable(onClick = {
                                        if (isSubscribed) repo.unsubscribe(openPodcast.feedUrl) else repo.subscribe(openPodcast)
                                    }, pressedScale = 0.94f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.6.dp, SlabColors.Black, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.loadingFeed) item { CenterMessage("Episoden laden …", ink) }
                items(state.episodes, key = { it.id }) { e ->
                    val isCurrent = kind == MediaKind.PODCAST && player?.currentMediaItem?.mediaId == e.id
                    EpisodeRow(
                        episode = e,
                        progress = progress[e.id],
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && now?.playing == true,
                        accent = accent,
                        ink = ink,
                        onPlay = { if (isCurrent) Playback.togglePlay() else play(openPodcast, e) },
                        downloaded = Downloads.isDownloaded(Downloads.podcastId(e.id)),
                        downloadProgress = dlProgress[Downloads.podcastId(e.id)],
                        onDownload = { download(openPodcast, e) },
                    )
                }
            }
        }
            }
        }

        val playing = now
        if (kind == MediaKind.PODCAST && playing != null) {
            MiniPlayer(
                title = playing.title,
                subtitle = playing.artist,
                isPlaying = playing.playing,
                color = accent,
                onToggle = { Playback.togglePlay() },
                onOpen = { state.playerOpen = true },
                onStop = { Playback.stop() },
            )
        }
    }
    PodcastPlayer(
        open = state.playerOpen,
        episode = now.takeIf { kind == MediaKind.PODCAST },
        color = accent,
        onClose = { state.playerOpen = false },
    )
    }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            kotlinx.coroutines.delay(4_000)
            state.message = null
        }
    }
}

@Composable
private fun Cover(url: String?, sizeDp: Int) {
    Box(Modifier.size(sizeDp.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A2A))) {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun PodcastRow(p: Podcast, ink: Color, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).pressable(onClick = onClick, pressedScale = 0.98f), verticalAlignment = Alignment.CenterVertically) {
            Cover(p.image, 56)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(p.title, style = SlabType.Body.copy(color = ink, fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                p.author?.let { BasicText(it, style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f)), maxLines = 1) }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    progress: Pair<Long, Long>?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    accent: Color,
    ink: Color,
    onPlay: () -> Unit,
    downloaded: Boolean,
    downloadProgress: Float?,
    onDownload: () -> Unit,
) {
    val formats = app.lumen.launcher.ui.theme.LocalFormats.current
    val date = episode.publishedMs?.let {
        formats.longDate(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate())
    }
    val duration = episode.durationSec?.let { s -> if (s >= 60) "${s / 60} min" else formatDuration(s) }
    Row(Modifier.fillMaxWidth().pressable(onClick = onPlay, pressedScale = 0.98f), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            BasicText(
                episode.title,
                style = SlabType.Body.copy(color = if (isCurrent) accent else ink, fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            BasicText(listOfNotNull(date, duration).joinToString(" · "), style = SlabType.Small.copy(color = ink.copy(alpha = 0.55f), fontSize = 11.sp))
            val fraction = progress?.let { (pos, dur) -> if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f } ?: 0f
            if (fraction > 0.01f) {
                Spacer(Modifier.height(6.dp))
                Canvas(Modifier.fillMaxWidth(0.6f).height(4.dp)) {
                    val y = size.height / 2
                    drawLine(ink.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
                    drawLine(accent, Offset(0f, y), Offset(size.width * fraction, y), size.height, StrokeCap.Round)
                }
            }
            if (downloadProgress != null && downloadProgress >= 0f && downloadProgress < 1f) {
                Spacer(Modifier.height(6.dp))
                BasicText(
                    "Download ${(downloadProgress * 100).toInt()} %",
                    style = SlabType.Small.copy(color = ink.copy(alpha = 0.55f), fontSize = 11.sp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        CircleButton(
            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            onPlay, ink, size = 44.dp,
            filled = if (isCurrent) accent else null,
            iconTint = if (isCurrent) SlabColors.Black else ink,
        )
        Spacer(Modifier.width(8.dp))
        CircleButton(
            if (downloaded) Icons.Rounded.Check else Icons.Rounded.Download,
            onDownload, ink, size = 38.dp,
            filled = if (downloaded) accent else null,
            iconTint = if (downloaded) SlabColors.Black else ink,
        )
    }
}

@Composable
private fun DownloadedPodcastRow(
    d: DownloadedMedia,
    ink: Color,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().pressable(onClick = onPlay, pressedScale = 0.98f), verticalAlignment = Alignment.CenterVertically) {
        Cover(d.artwork, 48)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(d.title, style = SlabType.Body.copy(color = ink, fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            d.subtitle?.let { BasicText(it, style = SlabType.Small.copy(color = ink.copy(alpha = 0.55f)), maxLines = 1) }
        }
        Spacer(Modifier.width(8.dp))
        CircleButton(Icons.Rounded.Delete, onDelete, ink, size = 38.dp)
    }
}
