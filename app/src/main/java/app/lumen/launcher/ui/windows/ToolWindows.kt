package app.lumen.launcher.ui.windows

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.search.Calc
import app.lumen.launcher.ui.components.AppGlyph
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Ink = SlabColors.Cream

// ---------- Rechner ----------

/** Bleibt erhalten, solange Lumen läuft. Der Verlauf wird nicht gespeichert. */
@Stable
class CalculatorState {
    var input by mutableStateOf("")
    var history by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var failed by mutableStateOf(false)

    /** Nach "=" beginnt eine Ziffer eine neue Rechnung, ein Rechenzeichen rechnet weiter. */
    private var finished = false

    fun press(key: String) {
        failed = false
        when (key) {
            "C" -> input = ""
            "⌫" -> input = input.dropLast(1)
            "( )" -> {
                val open = input.count { it == '(' } - input.count { it == ')' }
                val last = input.lastOrNull()
                val close = open > 0 && last != null && (last.isDigit() || last == ')' || last == '%')
                input += if (close) ")" else "("
            }
            "=" -> {
                val result = Calc.evaluate(input)?.let(Calc::format)
                when {
                    input.isBlank() -> Unit
                    result == null -> failed = true
                    else -> {
                        if (result != input) history = (listOf(input to result) + history).take(20)
                        input = result
                    }
                }
                finished = !failed
                return
            }
            else -> {
                if (finished && (key[0].isDigit() || key == ",")) input = ""
                if (input.length < 100) input += key
            }
        }
        finished = false
    }

    fun reuse(result: String) {
        input = result
        failed = false
        finished = false
    }
}

private val Keys = listOf(
    listOf("C", "( )", "%", "÷"),
    listOf("7", "8", "9", "×"),
    listOf("4", "5", "6", "−"),
    listOf("1", "2", "3", "+"),
    listOf("0", ",", "⌫", "="),
)

@Composable
fun CalculatorWindow(state: CalculatorState, onClose: () -> Unit) {
    val accent = LocalAccent.current
    val ink = SlabColors.Black
    val preview = remember(state.input) { Calc.answer(state.input) }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(0.8f)
                .fillMaxWidth()
                .background(accent.bottom)
                .topBarPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 12.dp)
        ) {
            BackButton(ink, onClose)
            // Verlauf: Neues steht unten, ein Tipp übernimmt das Ergebnis.
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState(), reverseScrolling = true).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Bottom,
            ) {
                state.history.asReversed().forEach { (expression, result) ->
                    BasicText(
                        "$expression = $result",
                        style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f), textAlign = TextAlign.End),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.pressable(onClick = { state.reuse(result) }, pressedScale = 0.97f).padding(vertical = 5.dp),
                    )
                }
            }
            val size = when { state.input.length > 22 -> 24.sp; state.input.length > 11 -> 36.sp; else -> 56.sp }
            BasicText(
                state.input.ifEmpty { "0" },
                style = SlabType.Display.copy(color = ink, fontSize = size, lineHeight = size * 1.15f, letterSpacing = (-1).sp, textAlign = TextAlign.End),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            BasicText(
                if (state.failed) "Das lässt sich nicht berechnen" else preview?.let { "= $it" }.orEmpty(),
                style = SlabType.Body.copy(color = ink.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().height(24.dp),
            )
        }
        Column(
            Modifier.weight(1.2f).fillMaxWidth().padding(14.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Keys.forEach { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { key ->
                        val fill = when (key) {
                            "C", "( )", "%" -> SlabColors.Cream
                            "÷", "×", "−", "+" -> accent.middle
                            "=" -> accent.top
                            else -> Color.Transparent
                        }
                        val outlined = fill == Color.Transparent
                        val content = if (outlined) Ink else ink
                        val shape = RoundedCornerShape(22.dp)
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .pressable(onClick = { state.press(key) }, pressedScale = 0.92f)
                                .clip(shape)
                                .background(fill)
                                .border(1.6.dp, if (outlined) Ink.copy(alpha = 0.5f) else Color.Transparent, shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (key == "⌫") SlabIcon(Icons.AutoMirrored.Rounded.Backspace, content, size = 24.dp)
                            else BasicText(key, style = SlabType.Title.copy(color = content, fontSize = 24.sp))
                        }
                    }
                }
            }
        }
    }
}

// ---------- System-Monitor ----------

private class SystemStats(
    val ramUsed: Long, val ramTotal: Long, val lumen: Long, val diskUsed: Long, val diskTotal: Long,
    val temperature: Float?, val voltage: Float?, val uptime: Long, val exits: List<String>,
)

private suspend fun readStats(context: Context): SystemStats = withContext(Dispatchers.IO) {
    val manager = context.getSystemService(ActivityManager::class.java)
    val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
    val disk = StatFs(Environment.getDataDirectory().path)
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    SystemStats(
        ramUsed = memory.totalMem - memory.availMem,
        ramTotal = memory.totalMem,
        lumen = (Debug.getPss() + helperPss(manager)) * 1024L,
        diskUsed = disk.totalBytes - disk.availableBytes,
        diskTotal = disk.totalBytes,
        temperature = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it > 0 }?.let { it / 10f },
        voltage = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)?.takeIf { it > 0 }?.let { it / 1000f },
        uptime = SystemClock.elapsedRealtime(),
        exits = exitReasons(context, manager),
    )
}

/** RAM des Mitteilungs-Prozesses in KB. Android liefert diesen Wert nur alle paar Minuten neu. */
private fun helperPss(manager: ActivityManager): Long = runCatching {
    val pids = manager.runningAppProcesses.orEmpty().filter { it.processName.endsWith(":notes") }.map { it.pid }
    if (pids.isEmpty()) 0L else manager.getProcessMemoryInfo(pids.toIntArray()).sumOf { it.totalPss.toLong() }
}.getOrDefault(0L)

/** Warum Android Lumen zuletzt beendet hat – hilft bei "Der Launcher startet neu". */
private fun exitReasons(context: Context, manager: ActivityManager): List<String> {
    if (Build.VERSION.SDK_INT < 30) return emptyList()
    return runCatching {
        manager.getHistoricalProcessExitReasons(context.packageName, 0, 12)
            .filter { it.processName == context.packageName } // ohne den Shizuku-Hilfsdienst
            .take(4)
            .map { info ->
                val reason = when (info.reason) {
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "Zu wenig RAM"
                    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "Absturz"
                    ApplicationExitInfo.REASON_ANR -> "Keine Reaktion"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "Von dir oder durch ein Update"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Zu hoher Verbrauch"
                    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "Berechtigung geändert"
                    ApplicationExitInfo.REASON_EXIT_SELF -> "Selbst beendet"
                    ApplicationExitInfo.REASON_SIGNALED -> "Vom System beendet (Signal ${info.status})"
                    else -> "Vom System beendet (Grund ${info.reason})"
                }
                "$reason · " + DateUtils.getRelativeTimeSpanString(info.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            }
    }.getOrDefault(emptyList())
}

@Composable
fun MonitorWindow(batteryPercent: Int, charging: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = LocalAccent.current
    var stats by remember { mutableStateOf<SystemStats?>(null) }
    LaunchedEffect(Unit) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                stats = readStats(context)
                delay(3_000)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        SystemHeader("Monitor", "Aktualisiert sich nur, solange er offen ist", accent.middle, onClose)
        val s = stats ?: return@Column
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                StatCard("RAM", accent.bottom, s.ramUsed, s.ramTotal, "${formatBytes(s.ramUsed)} von ${formatBytes(s.ramTotal)} · Lumen ${formatBytes(s.lumen)}")
            }
            item { StatCard("Speicher", accent.top, s.diskUsed, s.diskTotal, "${formatBytes(s.diskTotal - s.diskUsed)} frei von ${formatBytes(s.diskTotal)}") }
            item {
                StatCard(
                    "Akku", accent.middle, batteryPercent.toLong(), 100,
                    listOfNotNull(
                        if (charging) "Lädt" else "Lädt nicht",
                        s.temperature?.let { "%.1f °C".format(it) },
                        s.voltage?.let { "%.2f V".format(it) },
                    ).joinToString(" · "),
                )
            }
            item {
                val minutes = s.uptime / 60_000
                InfoBlock("Laufzeit seit dem Neustart", listOf("${minutes / 1440} Tage, ${minutes / 60 % 24} Std, ${minutes % 60} Min"))
            }
            if (Build.VERSION.SDK_INT >= 30) {
                item { InfoBlock("Lumen wurde zuletzt beendet", s.exits.ifEmpty { listOf("Noch nichts aufgezeichnet") }) }
            }
        }
    }
}

@Composable
private fun StatCard(title: String, color: Color, value: Long, total: Long, detail: String) {
    val ink = SlabColors.Black
    val fraction = (value.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(color).padding(18.dp)) {
        WindowLabel(title, ink)
        BasicText("${(fraction * 100).roundToInt()} %", style = SlabType.Display.copy(color = ink, fontSize = 48.sp, lineHeight = 56.sp))
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val y = size.height / 2
            val r = size.height / 2
            drawLine(ink.copy(alpha = 0.2f), Offset(r, y), Offset(size.width - r, y), size.height, StrokeCap.Round)
            drawLine(ink, Offset(r, y), Offset(r + (size.width - 2 * r) * fraction, y), size.height, StrokeCap.Round)
        }
        Spacer(Modifier.height(8.dp))
        BasicText(detail, style = SlabType.SmallBold.copy(color = ink.copy(alpha = 0.75f)))
    }
}

@Composable
private fun InfoBlock(title: String, lines: List<String>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = 0.06f)).padding(16.dp)) {
        WindowLabel(title, Ink)
        Spacer(Modifier.height(6.dp))
        lines.forEach { BasicText(it, style = SlabType.Body.copy(color = Ink)) }
    }
}

// ---------- Versteckte Apps (öffnet sich erst nach der Prüfung) ----------

@Composable
fun HiddenAppsWindow(apps: List<AppEntry>, onLaunch: (AppEntry) -> Unit, onUnhide: (AppEntry) -> Unit, onClose: () -> Unit) {
    val accent = LocalAccent.current
    Column(Modifier.fillMaxSize()) {
        SystemHeader("Versteckt", "Schließt sich, wenn du Lumen verlässt", accent.top, onClose)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (apps.isEmpty()) {
                item { CenterMessage("Keine versteckten Apps. Halte eine App gedrückt und wähle „Verstecken“.", Ink) }
            }
            items(apps, key = { it.key }) { app ->
                Row(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Ink.copy(alpha = 0.06f))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f).pressable(onClick = { onLaunch(app) }, pressedScale = 0.97f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppGlyph(app, 26.dp, Ink)
                        Spacer(Modifier.width(14.dp))
                        BasicText(app.label, style = SlabType.Body.copy(color = Ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(10.dp))
                    SlabButton("Einblenden", Ink) { onUnhide(app) }
                }
            }
        }
    }
}
