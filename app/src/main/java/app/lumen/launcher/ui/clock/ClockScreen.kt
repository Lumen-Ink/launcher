package app.lumen.launcher.ui.clock

import app.lumen.launcher.ui.components.WeatherCredit
import android.graphics.Paint
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.content.res.ResourcesCompat
import app.lumen.launcher.R
import app.lumen.launcher.data.DateOrder
import app.lumen.launcher.system.BatteryState
import app.lumen.launcher.system.BtDevice
import app.lumen.launcher.system.NetworkState
import app.lumen.launcher.system.Weather
import app.lumen.launcher.system.WeatherKind
import app.lumen.launcher.system.weatherKind
import app.lumen.launcher.ui.HomeArrival
import app.lumen.launcher.ui.components.Handle
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.LocalFormats
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ClockMode { TIME, DATE, BATTERY }

/**
 * Start-Intro wie in der Vorlage: Platten gleiten nacheinander herein, das Wortlogo wird
 * von links aufgedeckt und blendet aus, dann steigen die Ziffern federnd aus den Bändern.
 * Alle Werte stehen im Ruhezustand auf "fertig"; ein Tipp überspringt das Intro.
 *
 * @param playOnStart true = Startzustand "noch nichts sichtbar": Der erste Frame ist sauber schwarz,
 *   statt kurz die fertige Uhr zu zeigen und dann zurückzuspringen.
 *   false = die fertige Uhr steht schon im ersten Frame.
 */
@Stable
class ClockIntro(playOnStart: Boolean) {
    private val start = if (playOnStart) 0f else 1f

    val topSlide = Animatable(start)
    val midSlide = Animatable(start)
    val door = Animatable(start)
    val wordReveal = Animatable(start)
    val wordAlpha = Animatable(1f - start)
    val topDigits = Animatable(start)
    val midDigits = Animatable(start)
    val doorContent = Animatable(start)

    var running by mutableStateOf(playOnStart)
        private set

    suspend fun play() {
        running = true
        try {
            topSlide.snapTo(0f); midSlide.snapTo(0f); door.snapTo(0f)
            topDigits.snapTo(0f); midDigits.snapTo(0f); doorContent.snapTo(0f)
            wordReveal.snapTo(0f); wordAlpha.snapTo(1f)
            val slab = spring<Float>(dampingRatio = 0.9f, stiffness = 240f)
            val digits = spring<Float>(dampingRatio = 0.62f, stiffness = 210f)
            coroutineScope {
                launch { topSlide.animateTo(1f, slab) }
                delay(110)
                launch { midSlide.animateTo(1f, slab) }
                delay(110)
                launch { door.animateTo(1f, slab) }
                delay(260)
                wordReveal.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                delay(340)
                wordAlpha.animateTo(0f, tween(220))
                launch { topDigits.animateTo(1f, digits) }
                delay(90)
                launch { midDigits.animateTo(1f, digits) }
                delay(140)
                doorContent.animateTo(1f, tween(320))
            }
        } finally {
            running = false
        }
    }

    suspend fun skip() = coroutineScope {
        listOf(topSlide, midSlide, door, wordReveal, topDigits, midDigits, doorContent).forEach { launch { it.snapTo(1f) } }
        launch { wordAlpha.snapTo(0f) }
    }
}

/**
 * Zwei Farbbänder mit riesigen Ziffern.
 *  • Stunden: links, knapp über der Unterkante des oberen Bands.
 *  • Minuten: rechts, mittig im sichtbaren Teil des zweiten Bands.
 * Jede Ziffer hat einen gleich breiten Platz und Abstand zum Rand, es wird nichts angeschnitten.
 * Die Ziffern werden selbst gezeichnet und an ihren echten Glyphen-Kanten ausgerichtet –
 * keine Schriftränder, kein Versatz. Ändert sich eine Ziffer, rollt nur diese federnd heraus/herein.
 */
@Composable
fun ClockBands(
    now: LocalDateTime,
    battery: BatteryState,
    accent: AccentSet,
    mode: ClockMode,
    intro: ClockIntro,
    arrival: HomeArrival,
    /** Wie weit das untere Band unter die Tür reicht, damit beim Aufsteigen keine Lücke entsteht. */
    bleed: () -> Float,
    /** So weit ragt die Tür im Ruhezustand über das untere Band. */
    doorOverlap: () -> Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val is24h = LocalFormats.current.is24h
    val (top, bottom) = when (mode) {
        ClockMode.TIME -> {
            val h = if (is24h) "%02d".format(now.hour) else ((now.hour % 12).let { if (it == 0) 12 else it }).toString()
            h to "%02d".format(now.minute)
        }
        ClockMode.DATE ->
            if (LocalFormats.current.dateOrder == DateOrder.MONTH_FIRST) "%02d".format(now.monthValue) to "%02d".format(now.dayOfMonth)
            else "%02d".format(now.dayOfMonth) to "%02d".format(now.monthValue)
        ClockMode.BATTERY -> battery.percent.toString() to "%"
    }
    val label = stringResource(
        when (mode) {
            ClockMode.TIME -> R.string.mode_time
            ClockMode.DATE -> R.string.mode_date
            ClockMode.BATTERY -> R.string.mode_battery
        }
    )
    val typeface = remember { ResourcesCompat.getFont(context, R.font.archivo_black) }
    val wordPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            color = SlabColors.Black.toArgb()
            letterSpacing = -0.06f
        }
    }

    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            DigitBand(
                text = top,
                color = accent.top,
                bottomLeft = true,
                slideFrom = -1f,
                doorOverlap = doorOverlap,
                slide = { intro.topSlide.value },
                enter = { intro.topDigits.value * (0.55f + 0.45f * arrival.digits.value) },
                typeface = typeface,
                modifier = Modifier.fillMaxSize(),
            )
            BasicText(
                label,
                style = SlabType.SmallBold.copy(color = SlabColors.Black),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .topBarPadding()
                    .padding(start = 20.dp, top = 6.dp)
                    .graphicsLayer { alpha = intro.doorContent.value },
            )
        }
        DigitBand(
            text = bottom,
            color = accent.middle,
            bottomLeft = false,
            slideFrom = 1f,
            covered = doorOverlap,
            doorOverlap = doorOverlap,
            slide = { intro.midSlide.value * (0.6f + 0.4f * arrival.band.value) },
            enter = { intro.midDigits.value * (0.45f + 0.55f * arrival.digits.value) },
            bleed = { if (intro.running) 0f else bleed() },
            typeface = typeface,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            overlay = {
                val a = intro.wordAlpha.value
                if (a > 0.001f) {
                    val word = accent.wordmark
                    wordPaint.textSize = size.height * 0.2f
                    // Lange Saison-Logos ("ab auf die piste") passend verkleinern
                    val natural = wordPaint.measureText(word)
                    if (natural > size.width * 0.86f) wordPaint.textSize *= size.width * 0.86f / natural
                    wordPaint.alpha = (a * 255).toInt()
                    val tw = wordPaint.measureText(word)
                    val x = (size.width - tw) / 2f
                    val y = size.height / 2f + wordPaint.textSize * 0.36f
                    clipRect(right = x + tw * intro.wordReveal.value) {
                        drawIntoCanvas { it.nativeCanvas.drawText(word, x, y, wordPaint) }
                    }
                }
            },
        )
    }
}

@Composable
private fun DigitBand(
    text: String,
    color: Color,
    bottomLeft: Boolean,
    slideFrom: Float,
    slide: () -> Float,
    enter: () -> Float,
    typeface: android.graphics.Typeface?,
    modifier: Modifier = Modifier,
    /** So viel Höhe verdeckt die Tür unten in diesem Band … */
    covered: () -> Float = { 0f },
    /** … und so viel im unteren Band. Danach richtet sich die gemeinsame Größe. */
    doorOverlap: () -> Float,
    bleed: () -> Float = { 0f },
    overlay: (DrawScope.() -> Unit)? = null,
) {
    val paint = remember(typeface) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            this.color = SlabColors.Black.toArgb()
            fontFeatureSettings = "pnum" // schmale "1" wie in der Vorlage, sie steht mittig auf ihrem festen Platz
        }
    }
    var from by remember { mutableStateOf(text) }
    var to by remember { mutableStateOf(text) }
    val roll = remember { Animatable(1f) }
    LaunchedEffect(text) {
        if (text != to) {
            from = to
            to = text
            roll.snapTo(0f)
            roll.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 230f))
        }
    }

    Spacer(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val bounds = android.graphics.Rect()

            // Alle Ziffern einmal vermessen. Der breiteste und höchste Umriss bestimmt Platz und Größe,
            // damit keine Uhrzeit anstößt und jede Ziffer immer an derselben Stelle steht.
            val probe = 100f
            paint.textSize = probe
            var digitW = 1f
            var inkTop = 0f
            var inkBottom = 0f
            for (d in '0'..'9') {
                paint.getTextBounds(d.toString(), 0, 1, bounds)
                digitW = max(digitW, bounds.width().toFloat())
                inkTop = min(inkTop, bounds.top.toFloat())
                inkBottom = max(inkBottom, bounds.bottom.toFloat())
            }
            val gap = digitW * 0.06f
            val side = w * 0.05f
            val visibleH = (h - covered()).coerceAtLeast(1f)
            // Beide Bänder sind gleich hoch. Mit dem knapperen gerechnet sind die Ziffern oben und unten gleich groß.
            val roomH = min(h * 0.64f, (h - doorOverlap()) * 0.78f).coerceAtLeast(1f)
            val roomW = (w - 2f * side).coerceAtLeast(1f)
            val fullScale = min(roomH / (inkBottom - inkTop).coerceAtLeast(1f), w * PAIR_WIDTH / (2f * digitW + gap))

            val cache = HashMap<String, TextSlots>()
            fun layout(s: String): TextSlots = cache.getOrPut(s) {
                paint.textSize = probe
                val left = FloatArray(s.length)
                val ink = FloatArray(s.length)
                val slot = FloatArray(s.length) { i ->
                    paint.getTextBounds(s, i, i + 1, bounds)
                    left[i] = bounds.left.toFloat()
                    ink[i] = bounds.width().toFloat()
                    if (s[i] in '0'..'9') digitW else ink[i]
                }
                val total = slot.sum() + gap * (s.length - 1).coerceAtLeast(0)
                // Längeres wie "100" wird so weit verkleinert, bis es passt.
                val scale = min(fullScale, roomW / total.coerceAtLeast(1f))
                var x = if (bottomLeft) side else w - side - total * scale
                val xs = FloatArray(s.length) { i ->
                    val start = x + ((slot[i] - ink[i]) / 2f - left[i]) * scale
                    x += (slot[i] + gap) * scale
                    start
                }
                val baseline =
                    if (bottomLeft) visibleH - h * 0.05f - inkBottom * scale
                    else visibleH / 2f - (inkTop + inkBottom) / 2f * scale
                TextSlots(probe * scale, xs, baseline)
            }

            onDrawBehind {
                val f = from
                val t = to
                val p = roll.value
                val dy = (1f - enter()) * h
                val dx = (1f - slide()) * w * slideFrom
                translate(left = dx) {
                    // Rechts etwas breiter: Beim Federn über das Ziel hinaus entsteht dort sonst ein Spalt.
                    drawRect(color, size = Size(w * 1.1f, h + bleed()))
                    clipRect {
                        drawIntoCanvas { canvas ->
                            val nc = canvas.nativeCanvas
                            val old = layout(f)
                            val new = layout(t)
                            val fx = old.x
                            val tx = new.x
                            paint.textSize = new.textSize
                            val sameLength = f.length == t.length
                            var k = 0
                            for (i in t.indices) {
                                if (sameLength && f[i] == t[i]) {
                                    nc.drawText(t, i, i + 1, lerp(fx[i], tx[i], p.coerceIn(0f, 1f)), new.baseline + dy, paint)
                                } else {
                                    val q = stagger(p, k++)
                                    nc.drawText(t, i, i + 1, tx[i], new.baseline + dy + (1f - q) * h, paint)
                                }
                            }
                            if (p < 1f) {
                                paint.textSize = old.textSize
                                k = 0
                                for (i in f.indices) {
                                    if (sameLength && f[i] == t[i]) continue
                                    val q = stagger(p, k++).coerceIn(0f, 1f)
                                    nc.drawText(f, i, i + 1, fx[i], old.baseline + dy - q * h, paint)
                                }
                            }
                        }
                        overlay?.invoke(this)
                    }
                }
            }
        }
    )
}

/** So viel der Breite nehmen zwei Ziffern ein. Der Rest ist der Versatz zwischen Stunden und Minuten. */
private const val PAIR_WIDTH = 0.72f

/** Fertig berechnete Schriftgröße, Position je Zeichen und Grundlinie für einen Text. */
private class TextSlots(val textSize: Float, val x: FloatArray, val baseline: Float)

/** Versetzt mehrere rollende Ziffern um je 12 % – die zweite folgt der ersten. */
private fun stagger(p: Float, index: Int): Float {
    val d = 0.12f * index
    return ((p - d) / (1f - d)).coerceAtLeast(0f)
}

/** Die Tür: unterste Platte. Schiebt man sie hoch, wird sie zum App-Stapel. */
@Composable
fun DoorSlab(
    now: LocalDateTime,
    weatherLabel: String,
    weatherCode: Int?,
    network: NetworkState,
    devices: List<BtDevice>,
    onBluetoothHint: (() -> Unit)?,
    event: String?,
    onEvent: () -> Unit,
    onWeatherClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = SlabColors.Black
    val formats = LocalFormats.current
    val dateText = remember(now.toLocalDate(), formats) { formats.shortDate(now.toLocalDate()) }
    val networkText = when {
        !network.connected -> stringResource(R.string.offline)
        network.ip != null -> stringResource(R.string.connected_ip, network.ip)
        else -> stringResource(R.string.connected)
    }

    Column(modifier.navigationBarsPadding().padding(horizontal = 22.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) { Handle(ink) }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(dateText, style = SlabType.Title.copy(color = ink, fontSize = SlabType.Title.fontSize * 1.1f))
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .pressable(onClick = onWeatherClick, pressedScale = 0.92f)
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(if (weatherCode != null) weatherIcon(weatherCode) else Icons.Rounded.LocationOn, ink, size = 18.dp)
                Spacer(Modifier.width(6.dp))
                Column(horizontalAlignment = Alignment.End) {
                    BasicText(weatherLabel, style = SlabType.SmallBold.copy(color = ink))
                    if (weatherCode != null) WeatherCredit(ink)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.22f)))
        Spacer(Modifier.height(16.dp))
        StatusLine(stringResource(R.string.network), networkText)
        // Höchstens zwei Zeilen: Die Tür hat eine feste Höhe und soll nie scrollen müssen.
        val connected = devices.filter { it.connected }
        connected.take(MAX_DEVICES).forEachIndexed { i, d ->
            val more = if (i == MAX_DEVICES - 1) connected.size - MAX_DEVICES else 0
            Spacer(Modifier.height(5.dp))
            StatusLine(
                label = if (i == 0) "Bluetooth" else "",
                text = d.name,
                suffix = (d.battery?.let { " · $it %" } ?: "") + if (more > 0) "  +$more" else "",
            )
        }
        if (onBluetoothHint != null) {
            Spacer(Modifier.height(5.dp))
            StatusLine("Bluetooth", "Geräte anzeigen", Modifier.pressable(onClick = onBluetoothHint, pressedScale = 0.97f))
        }
        Spacer(Modifier.weight(1f))
        // Der Termin ersetzt den Hinweis, statt eine weitere Zeile zu brauchen.
        if (event != null) {
            Row(Modifier.pressable(onClick = onEvent, pressedScale = 0.97f), verticalAlignment = Alignment.CenterVertically) {
                SlabIcon(Icons.Rounded.Event, ink, size = 16.dp)
                Spacer(Modifier.width(10.dp))
                BasicText(event, style = SlabType.SmallBold.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SlabIcon(Icons.Rounded.ArrowUpward, ink, size = 16.dp)
                Spacer(Modifier.width(10.dp))
                BasicText(stringResource(R.string.push_up).uppercase(), style = SlabType.Label.copy(color = ink))
            }
        }
        Spacer(Modifier.height(22.dp))
    }
}

private const val MAX_DEVICES = 2

/** Eine Zeile auf der Tür. Lange Namen werden gekürzt, Akkustand und "+1" bleiben sichtbar. */
@Composable
private fun StatusLine(label: String, text: String, modifier: Modifier = Modifier, suffix: String = "") {
    val soft = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.75f))
    Row(modifier) {
        BasicText(label, style = SlabType.SmallBold.copy(color = SlabColors.Black), maxLines = 1, modifier = Modifier.width(74.dp))
        BasicText(text, style = soft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (suffix.isNotEmpty()) BasicText(suffix, style = soft, maxLines = 1)
    }
}

/** "12° Bewölkt" bzw. "54°F Bewölkt"; mit [withWind] zusätzlich " · 9 km/h" / " · 6 mph". */
@Composable
fun weatherText(
    weather: Weather,
    withWind: Boolean = false,
    formats: app.lumen.launcher.data.Formats = LocalFormats.current,
): String {
    val kind = stringResource(
        when (weatherKind(weather.code)) {
            WeatherKind.CLEAR -> R.string.w_clear
            WeatherKind.PARTLY -> R.string.w_partly
            WeatherKind.CLOUDY -> R.string.w_cloudy
            WeatherKind.FOG -> R.string.w_fog
            WeatherKind.DRIZZLE -> R.string.w_drizzle
            WeatherKind.RAIN -> R.string.w_rain
            WeatherKind.SNOW -> R.string.w_snow
            WeatherKind.SHOWERS -> R.string.w_showers
            WeatherKind.STORM -> R.string.w_storm
        }
    )
    val wind = weather.windKmh?.takeIf { withWind }?.let { " · " + formats.wind(it) }.orEmpty()
    return "${formats.temperature(weather.temperature)} $kind$wind"
}

fun weatherIcon(code: Int): ImageVector = when (weatherKind(code)) {
    WeatherKind.CLEAR -> Icons.Rounded.WbSunny
    WeatherKind.PARTLY -> Icons.Rounded.WbCloudy
    WeatherKind.CLOUDY, WeatherKind.FOG -> Icons.Rounded.Cloud
    WeatherKind.DRIZZLE, WeatherKind.RAIN, WeatherKind.SHOWERS -> Icons.Rounded.WaterDrop
    WeatherKind.SNOW -> Icons.Rounded.AcUnit
    WeatherKind.STORM -> Icons.Rounded.Thunderstorm
}
