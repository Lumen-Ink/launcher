package app.lumen.launcher.ui.windows

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.launcher.media.Playback
import app.lumen.launcher.system.DebugLog
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.components.LoadingMessage
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

private val Ink = SlabColors.Cream

// ---------- QR-Scanner ----------

/** Nur http und https gelten als Link. Alles andere (tel:, intent: …) wird nur als Text gezeigt. */
internal fun webLink(text: String): Uri? = runCatching { Uri.parse(text.trim()) }.getOrNull()
    ?.takeIf { (it.scheme.equals("https", true) || it.scheme.equals("http", true)) && !it.host.isNullOrBlank() }

@Composable
fun QrWindow(granted: Boolean, onGrant: () -> Unit, onOpen: (Intent) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val accent = LocalAccent.current
    var result by remember { mutableStateOf<String?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    val text = result

    Column(Modifier.fillMaxSize()) {
        SystemHeader(
            "QR-Code", "Wird nur auf dem Handy ausgelesen", accent.middle, onClose,
            action = {
                if (text == null && camera?.cameraInfo?.hasFlashUnit() == true) {
                    CircleButton(
                        Icons.Rounded.FlashlightOn,
                        { torch = !torch; camera?.cameraControl?.enableTorch(torch) },
                        SlabColors.Black,
                        filled = if (torch) SlabColors.Black else null,
                        iconTint = if (torch) accent.middle else SlabColors.Black,
                    )
                }
            },
        )
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            when {
                !granted -> SetupText("Lumen braucht die Kamera nur, solange diese Seite offen ist.", "Kamera erlauben", onGrant)
                text == null -> {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.82f).clip(RoundedCornerShape(30.dp)).background(SlabColors.Black)) {
                        if (camera == null) LoadingMessage("Kamera startet …", Ink, Modifier.align(Alignment.Center))
                        QrCamera(onCamera = { camera = it; if (it == null) torch = false }) { found ->
                            if (result == null) {
                                Haptics.threshold(view)
                                result = found
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    BasicText("Halte den Code in den Rahmen.", style = SlabType.Body.copy(color = Ink.copy(alpha = 0.7f)))
                }
                else -> {
                    val link = webLink(text)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(accent.bottom).padding(18.dp)) {
                        BasicText((if (link != null) "Link" else "Text").uppercase(), style = SlabType.Label.copy(color = SlabColors.Black))
                        Spacer(Modifier.height(8.dp))
                        // Bei Links groß die Seite, zu der es geht: Der Rest der Adresse kann täuschen.
                        if (link != null) BasicText(link.host.orEmpty(), style = SlabType.Title.copy(color = SlabColors.Black), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        BasicText(text, style = SlabType.Body.copy(color = SlabColors.Black), maxLines = 8, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (link != null) SlabButton("Öffnen", Ink, onClick = { onOpen(Intent(Intent.ACTION_VIEW, link).addCategory(Intent.CATEGORY_BROWSABLE)) })
                        SlabButton("Kopieren", Ink, onClick = {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("QR-Code", text))
                            if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Kopiert", Toast.LENGTH_SHORT).show()
                        })
                        SlabButton("Neu scannen", Ink, onClick = { result = null })
                    }
                }
            }
        }
    }
}

/** Kamera nur, solange dieses Element da und Lumen sichtbar ist (an den Lifecycle gebunden). */
@Composable
private fun QrCamera(onCamera: (Camera?) -> Unit, onFound: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember {
        // TextureView: Nur die lässt sich mit dem Fenster zusammen skalieren und abrunden.
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    AndroidView({ preview }, Modifier.fillMaxSize())
    DisposableEffect(owner) {
        val executor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var gone = false
        future.addListener({
            if (gone) return@addListener
            runCatching {
                val ready = future.get()
                provider = ready
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor) { image ->
                    val text = image.use(::decodeQr)
                    if (text != null) main.execute { if (!gone) onFound(text) }
                }
                ready.unbindAll()
                onCamera(
                    ready.bindToLifecycle(
                        owner, CameraSelector.DEFAULT_BACK_CAMERA,
                        Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider },
                        analysis,
                    )
                )
            }.onFailure {
                DebugLog.log("QR", "${it.javaClass.simpleName} ${it.message}")
                Toast.makeText(context, "Die Kamera lässt sich gerade nicht öffnen", Toast.LENGTH_LONG).show()
            }
        }, main)
        onDispose {
            gone = true
            runCatching { provider?.unbindAll() }
            executor.shutdown()
            onCamera(null)
        }
    }
}

private val QrHints = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true,
)

/** Nur das Helligkeitsbild. Die Drehung ist egal, QR-Codes lassen sich in jeder Lage lesen. */
private fun decodeQr(image: ImageProxy): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val bytes = ByteArray(plane.buffer.remaining()).also { plane.buffer.get(it) }
    if (bytes.size < plane.rowStride * (image.height - 1) + image.width) return null
    // Die letzte Zeile ist manchmal kürzer als rowStride. Lieber auf eine Zeile verzichten.
    val height = minOf(image.height, bytes.size / plane.rowStride)
    val source = PlanarYUVLuminanceSource(bytes, plane.rowStride, height, 0, 0, image.width, height, false)
    return runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), QrHints).text }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source.invert())), QrHints).text }.getOrNull()?.takeIf { it.isNotBlank() }
}

// ---------- Sprachnotizen ----------

private class VoiceNote(val file: File, val millis: Long)

private fun voiceDir(context: Context) = File(context.noBackupFilesDir, "voice")

private suspend fun loadVoiceNotes(context: Context): List<VoiceNote> = withContext(Dispatchers.IO) {
    voiceDir(context).listFiles { f -> f.extension == "m4a" }.orEmpty().sortedByDescending { it.lastModified() }.map { file ->
        val length = runCatching {
            MediaMetadataRetriever().run {
                try {
                    setDataSource(file.path)
                    extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong()
                } finally {
                    release()
                }
            }
        }.getOrNull()
        VoiceNote(file, length ?: 0L)
    }
}

/** Nimmt in eine Zwischendatei auf. Erst eine vollständige Aufnahme bekommt ihren richtigen Namen. */
private class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var temp: File? = null
    val running: Boolean get() = recorder != null

    fun start(): Boolean {
        if (running) return true
        val dir = voiceDir(context).apply { mkdirs() }
        val file = File(dir, "aufnahme.tmp")
        @Suppress("DEPRECATION")
        val next = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return runCatching {
            next.setAudioSource(MediaRecorder.AudioSource.MIC)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioSamplingRate(44_100)
            next.setAudioEncodingBitRate(96_000)
            next.setOutputFile(file)
            next.prepare()
            next.start()
            recorder = next
            temp = file
        }.onFailure {
            DebugLog.log("VOICE", "${it.javaClass.simpleName} ${it.message}")
            next.release()
            file.delete()
        }.isSuccess
    }

    fun level(): Float = runCatching { (recorder?.maxAmplitude ?: 0) / 32_767f }.getOrDefault(0f)

    /** @return true, wenn etwas gespeichert wurde. Viel zu kurze Aufnahmen kann Android nicht abschließen. */
    fun stop(): Boolean {
        val current = recorder ?: return false
        val file = temp
        recorder = null
        temp = null
        val ok = runCatching { current.stop() }.isSuccess
        current.release()
        if (file == null) return false
        return if (ok) file.renameTo(File(file.parentFile, "${System.currentTimeMillis()}.m4a")) else { file.delete(); false }
    }
}

@Composable
fun VoiceWindow(granted: Boolean, onGrant: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val accent = LocalAccent.current
    val recorder = remember { VoiceRecorder(context.applicationContext) }
    var recording by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    val levels = remember { mutableStateListOf<Float>() }
    var notes by remember { mutableStateOf<List<VoiceNote>?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }

    fun stopPlaying() {
        player[0]?.release()
        player[0] = null
        playing = null
        progress = 0f
    }

    fun stopRecording() {
        if (!recorder.running) return
        val saved = recorder.stop()
        recording = false
        round++
        if (!saved) Toast.makeText(context, "Die Aufnahme war zu kurz", Toast.LENGTH_SHORT).show()
    }

    fun play(note: VoiceNote) {
        val same = playing == note.file.name
        stopPlaying()
        if (same) return
        Playback.player.value?.pause() // nicht gleichzeitig mit einem Podcast
        val next = MediaPlayer()
        runCatching {
            next.setDataSource(note.file.path)
            next.setOnCompletionListener { stopPlaying() }
            next.prepare()
            next.start()
            player[0] = next
            playing = note.file.name
        }.onFailure {
            next.release()
            Toast.makeText(context, "Die Aufnahme lässt sich nicht abspielen", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(round) { notes = loadVoiceNotes(context) }
    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        levels.clear()
        while (true) {
            elapsed = SystemClock.elapsedRealtime() - startedAt
            levels += recorder.level()
            if (levels.size > 42) levels.removeAt(0)
            delay(70)
        }
    }
    LaunchedEffect(playing) {
        while (playing != null) {
            player[0]?.let { p -> progress = runCatching { p.currentPosition.toFloat() / p.duration.coerceAtLeast(1) }.getOrDefault(0f) }
            delay(100)
        }
    }
    // Wer Lumen oder diese Seite verlässt, beendet und speichert die Aufnahme. Nichts läuft im Hintergrund weiter.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        stopRecording()
        stopPlaying()
    }
    DisposableEffect(Unit) {
        onDispose {
            recorder.stop()
            player[0]?.release()
            player[0] = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        SystemHeader("Aufnahme", if (recording) "Läuft, bis du stoppst oder die Seite verlässt" else "Nur auf diesem Handy gespeichert", accent.top, onClose)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!granted) {
                item(key = "#grant") { SetupText("Lumen nutzt das Mikrofon nur, während du aufnimmst.", "Mikrofon erlauben", onGrant) }
            } else {
                item(key = "#record") {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(if (recording) accent.top else SlabColors.Cream).padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircleButton(
                            if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            {
                                Haptics.threshold(view)
                                if (recording) {
                                    stopRecording()
                                } else {
                                    stopPlaying()
                                    Playback.player.value?.pause()
                                    if (recorder.start()) {
                                        startedAt = SystemClock.elapsedRealtime()
                                        elapsed = 0
                                        recording = true
                                    } else {
                                        Toast.makeText(context, "Das Mikrofon wird gerade benutzt", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            SlabColors.Black, size = 64.dp, filled = SlabColors.Black, iconTint = SlabColors.Cream,
                        )
                        Spacer(Modifier.width(16.dp))
                        if (recording) {
                            Column(Modifier.weight(1f)) {
                                BasicText(clock(elapsed), style = SlabType.Title.copy(color = SlabColors.Black))
                                Spacer(Modifier.height(8.dp))
                                LevelBars(levels)
                            }
                        } else {
                            BasicText("Neue Aufnahme", style = SlabType.Title.copy(color = SlabColors.Black), modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            val list = notes
            when {
                list == null -> item(key = "#load") { LoadingMessage("Lädt …", Ink) }
                list.isEmpty() -> item(key = "#none") { CenterMessage("Noch keine Aufnahmen.", Ink) }
                else -> items(list, key = { it.file.name }) { note ->
                    val on = playing == note.file.name
                    val shown by animateFloatAsState(if (on) progress else 0f, spring(stiffness = 300f), label = "play")
                    Column(Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = 0.06f)).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircleButton(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, { if (!recording) play(note) }, Ink)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                BasicText(
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.file.lastModified())),
                                    style = SlabType.Body.copy(color = Ink, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                BasicText(clock(note.millis), style = SlabType.Small.copy(color = Ink.copy(alpha = 0.65f)))
                            }
                            DeleteIcon {
                                if (on) stopPlaying()
                                note.file.delete()
                                round++
                            }
                        }
                        if (on) {
                            Spacer(Modifier.height(10.dp))
                            Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                                val r = CornerRadius(size.height / 2)
                                drawRoundRect(Ink.copy(alpha = 0.15f), cornerRadius = r)
                                drawRoundRect(accent.top, size = Size(size.width * shown, size.height), cornerRadius = r)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun clock(millis: Long) = "%d:%02d".format(millis / 60_000, millis / 1_000 % 60)

/** Lautstärke der letzten Sekunden, neueste rechts. */
@Composable
private fun LevelBars(levels: List<Float>) {
    Canvas(Modifier.fillMaxWidth().height(34.dp)) {
        val count = 42
        val step = size.width / count
        val w = step * 0.6f
        levels.forEachIndexed { i, level ->
            // Wurzel, weil sonst nur sehr laute Stellen zu sehen wären
            val h = (size.height * kotlin.math.sqrt(level.coerceIn(0f, 1f))).coerceAtLeast(w)
            val x = size.width - (levels.size - i) * step
            drawRoundRect(SlabColors.Black, topLeft = Offset(x, (size.height - h) / 2), size = Size(w, h), cornerRadius = CornerRadius(w / 2))
        }
    }
}
