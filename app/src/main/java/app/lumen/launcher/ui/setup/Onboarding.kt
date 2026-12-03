package app.lumen.launcher.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.launcher.data.Feature
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.AccentSets
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.windows.CircleButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ein freiwilliger Schritt der Einrichtung, z. B. eine Berechtigung mit Begründung. */
class SetupStep(val title: String, val why: String, val done: Boolean, val onClick: () -> Unit)

/** @param stage Anteil der Höhe, den die Szene über der Textplatte bekommt */
private enum class Chapter(
    val title: String,
    val text: String,
    val stage: Float = 0.6f,
    val night: Boolean = false,
    val button: String = "Weiter",
) {
    WELCOME(
        "Hallo. Das ist Lumen.",
        "Ein Startbildschirm, der sich wie ein eigenes System anfühlt. Schau dich um und probier alles gleich aus.",
        stage = 0.64f, night = true, button = "Los geht’s",
    ),
    THEME("Deine Farben", "Tippe auf ein Theme, dann siehst du es direkt am Handy."),
    GESTURES("Ein Wisch genügt", "Hoch: Apps und Suche. Links runter: Mitteilungen. Rechts runter: Steuerung, dann noch einmal für Werkzeuge. Seiten, die von der Seite kommen, wischst du genauso wieder weg."),
    CONTROL(
        "Deine Steuerung",
        "Halte eine Kachel gedrückt und zieh sie an ihren Platz, oder blende sie aus. Auch alle Lautstärken sind hier. " +
            "Ein langer, sehr schneller Wisch nach oben schließt alles.",
    ),
    SEARCH("Frag einfach", "Die Suche findet Apps und Kontakte, rechnet, wandelt Einheiten um und führt Befehle aus."),
    TOOLS("Alles schon dabei", "Vom Tagesüberblick bis zum QR-Scanner. Tippe auf ein Werkzeug, um mehr zu erfahren."),
    EFFECTS(
        "Lumen lebt",
        "Tippe auf eine Animation. In Lumen kann der Leuchtrand die Banner ersetzen und verrät nie, was in einer Mitteilung steht. Anrufe und Wecker öffnen sich trotzdem.",
    ),
    ROUTINES("Läuft von allein", "Du legst die Regel fest, Lumen macht den Rest. Manche Aktionen brauchen Shizuku."),
    PRIVACY("Deins bleibt deins", "Kamera und Mikrofon sind nur an, solange du sie auf ihrer Seite benutzt.", night = true),
    ACCESS("Du entscheidest", "Alles ist freiwillig. Ohne eine Erlaubnis fehlt nur die jeweilige Funktion.", stage = 0.68f),
    SHIZUKU(
        "Volle Kontrolle",
        "Mit der App Shizuku schaltet Lumen das alles direkt. Ohne sie öffnen sich bei den Schaltern die Android-Menüs. " +
            "Die Sperr-Animation schaltest du auf der nächsten Seite ein.",
    ),
    CHOICES("So magst du es", "Das gilt sofort. In den Einstellungen unter Extras kannst du alles wieder ändern. Wo die sind, siehst du gleich.", stage = 0.71f),
    FIND(
        "So findest du die Einstellungen",
        "Wisch auf dem Startscreen nach oben. Tippe unten bei System auf das Regler-Symbol.",
        stage = 0.64f,
    ),
    DONE(
        "Alles bereit!",
        "Unter Einstellungen → Extras kannst du jede Funktion einzeln ein- und ausschalten.",
        stage = 0.64f, night = true, button = "Lumen starten",
    ),
}

/** Eine Platte der Bühne. Jede federt etwas anders, deshalb fächern sie sich beim Seitenwechsel auf. */
private class Sheet(val liftDp: Float, val stiffness: Float, val delayMs: Long) {
    val y = Animatable(-1f)
}

/**
 * Einführung: oben eine Szene zum Anschauen und Ausprobieren, unten eine Platte mit Text.
 * Beim Seitenwechsel verwandeln sich dieselben Platten, statt dass nur Seiten durchlaufen.
 * Jeder Schritt ist freiwillig. Ein Theme gilt erst nach "Übernehmen", die Auswahl unter "So magst du es" sofort.
 *
 * @param covered Weihnachten o. Ä. überdeckt gerade das gewählte Theme
 * @param onNight true = oben ist es dunkel, die Statusleiste braucht helle Symbole
 */
@Composable
fun Onboarding(
    chosen: AccentSet,
    onTheme: (AccentSet) -> Unit,
    covered: Boolean,
    access: List<SetupStep>,
    shizuku: SetupStep,
    features: Set<Feature>,
    notesReady: Boolean,
    onFeature: (Feature, Boolean) -> Unit,
    battery: Float,
    screen: DpSize,
    onNight: (Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var pickedId by rememberSaveable { mutableStateOf(chosen.id) }
    val picked = if (pickedId == chosen.id) chosen else AccentSets.byId(pickedId)
    val themes = remember(chosen) { (AccentSets.all + chosen).distinctBy { it.id } }
    val chapter = Chapter.entries[page]
    SideEffect { onNight(chapter.night) }

    val plays = remember(page) { EffectPlays() }
    val cover = remember { Animatable(0f) }
    val leave = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cover.animateTo(1f, spring(dampingRatio = 1f, stiffness = 260f)) }

    val finish: () -> Unit = {
        if (!leaving) {
            leaving = true
            Haptics.threshold(view)
            scope.launch {
                leave.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                onFinish()
            }
        }
    }
    fun go(to: Int) {
        if (leaving || to !in Chapter.entries.indices) return
        Haptics.tick(view)
        page = to
    }
    val next: () -> Unit = {
        if (chapter == Chapter.THEME && picked.id != chosen.id) onTheme(picked)
        if (chapter == Chapter.DONE) finish() else go(page + 1)
    }
    BackHandler { go(page - 1) }

    CompositionLocalProvider(LocalAccent provides picked) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = (1f - cover.value) * size.height - leave.value * size.height
                    // Beim Verlassen hebt sich alles wie ein Vorhang, darunter liegt schon der Startscreen.
                    if (leave.value > 0f) {
                        clip = true
                        shape = RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)
                    }
                }
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            val density = LocalDensity.current
            val full = maxHeight
            val fullPx = with(density) { full.toPx() }
            val panelTop = full * chapter.stage

            // ---------- Farben ----------
            val cols = listOf(picked.top, picked.middle, picked.bottom).let { c -> List(3) { c[(it + page) % 3] } }
            val colorSpec = spring<Color>(stiffness = 160f)
            val stageColor by animateColorAsState(if (chapter.night) SlabColors.Night else cols[0], colorSpec, label = "stage")
            val backColor by animateColorAsState(if (chapter.night) cols[0] else SlabColors.Black, colorSpec, label = "back")
            val midColor by animateColorAsState(cols[1], colorSpec, label = "mid")
            val panelColor by animateColorAsState(cols[2], colorSpec, label = "panel")
            val ink by animateColorAsState(if (chapter.night) SlabColors.Cream else SlabColors.Black, colorSpec, label = "ink")

            // ---------- Platten ----------
            val sheets = remember { listOf(Sheet(30f, 120f, 110), Sheet(15f, 165f, 55), Sheet(0f, 230f, 0)) }
            val targetPx = with(density) { panelTop.toPx() }
            LaunchedEffect(page, targetPx) {
                val first = sheets[0].y.value < 0f
                if (first) {
                    sheets.forEach { it.y.snapTo(fullPx * 1.05f) }
                    delay(260) // erst muss die Bühne da sein
                }
                sheets.forEach { sheet ->
                    launch {
                        delay(sheet.delayMs)
                        sheet.y.animateTo(
                            targetPx - with(density) { sheet.liftDp.dp.toPx() },
                            spring(dampingRatio = 0.62f, stiffness = sheet.stiffness),
                            // Kleiner Stoß nach oben, damit auch bei gleicher Höhe Bewegung hineinkommt.
                            initialVelocity = if (first) 0f else -fullPx * 0.55f,
                        )
                    }
                }
            }

            Canvas(Modifier.fillMaxSize()) { drawRect(stageColor) }

            // ---------- Szene ----------
            Column(Modifier.fillMaxWidth().height(panelTop).topBarPadding()) {
                Header(page, ink, showSkip = chapter != Chapter.DONE, onSkip = finish)
                AnimatedContent(
                    targetState = chapter,
                    transitionSpec = {
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        val move = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.86f, stiffness = 260f)
                        (slideInHorizontally(move) { dir * it / 2 } + fadeIn(tween(220, 60)) + scaleIn(spring(0.8f, 260f), 0.86f)) togetherWith
                            (slideOutHorizontally(move) { -dir * it / 2 } + fadeOut(tween(160)) + scaleOut(tween(220), 0.9f))
                    },
                    label = "scene",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) { current ->
                    // Die Platten ragen 30 dp in die Bühne. Nur bei der Begrüßung wächst die Szene dahinter hervor.
                    val inner = if (current == Chapter.WELCOME) Modifier.fillMaxSize().padding(horizontal = 20.dp)
                    else Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 46.dp)
                    val sceneInk = if (current.night) SlabColors.Cream else SlabColors.Black
                    Box(inner, contentAlignment = Alignment.Center) {
                        when (current) {
                            Chapter.WELCOME -> WelcomeScene()
                            Chapter.THEME -> ThemeScene(themes, picked, screen, sceneInk) { pickedId = it.id }
                            Chapter.GESTURES -> GestureScene(sceneInk)
                            Chapter.CONTROL -> ControlScene(sceneInk)
                            Chapter.SEARCH -> SearchScene(sceneInk)
                            Chapter.TOOLS -> ToolsScene(sceneInk)
                            Chapter.EFFECTS -> EffectsScene(sceneInk) { plays.play(it) }
                            Chapter.ROUTINES -> RoutinesScene()
                            Chapter.PRIVACY -> PrivacyScene(sceneInk)
                            Chapter.ACCESS -> AccessScene(access, sceneInk)
                            Chapter.SHIZUKU -> ShizukuScene(shizuku, sceneInk)
                            Chapter.CHOICES -> ChoicesScene(features, notesReady, onFeature, { plays.play(it) }, sceneInk)
                            Chapter.FIND -> FindSettingsScene(sceneInk)
                            Chapter.DONE -> DoneScene()
                        }
                    }
                }
            }

            Canvas(Modifier.fillMaxSize()) {
                val r = CornerRadius(34.dp.toPx())
                listOf(backColor, midColor, panelColor).forEachIndexed { i, color ->
                    val y = sheets[i].y.value
                    if (y >= 0f) drawRoundRect(color, Offset(0f, y), Size(size.width, size.height - y + r.y * 2), r)
                }
            }

            // ---------- Textplatte ----------
            val goNext by rememberUpdatedState(next)
            val goBack by rememberUpdatedState { go(page - 1) }
            val canSwipe by rememberUpdatedState(chapter != Chapter.DONE)
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(full - panelTop)
                    .graphicsLayer {
                        translationY = sheets[2].y.value
                        alpha = if (sheets[2].y.value < 0f) 0f else 1f
                    }
                    .pointerInput(Unit) {
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                if (total < -56.dp.toPx() && canSwipe) goNext() else if (total > 56.dp.toPx()) goBack()
                            },
                        ) { change, amount ->
                            change.consume()
                            total += amount
                        }
                    }
                    .navigationBarsPadding()
                    .padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 14.dp)
            ) {
                AnimatedContent(
                    targetState = chapter,
                    transitionSpec = { fadeIn(tween(1)) togetherWith fadeOut(tween(110)) },
                    label = "text",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) { current ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        RevealText(current.title, SlabType.Headline.copy(color = SlabColors.Black))
                        Spacer(Modifier.height(8.dp))
                        val extra = if (current == Chapter.THEME && covered) " Gerade überdeckt ein Saison-Theme deine Auswahl." else ""
                        BasicText(
                            current.text + extra,
                            style = SlabType.Body.copy(color = SlabColors.Black.copy(alpha = 0.8f), lineHeight = 22.sp),
                            modifier = Modifier.rise(rememberEntrance(260)),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (page > 0) {
                        CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, { go(page - 1) }, SlabColors.Black, size = 58.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    val label = if (chapter == Chapter.THEME && picked.id != chosen.id) "Übernehmen" else chapter.button
                    NextButton(label, page, panelColor, next, Modifier.weight(1f))
                }
            }

            // Je Seite neu, sonst liefe beim Wechsel der letzte Effekt noch einmal.
            if (chapter == Chapter.EFFECTS || chapter == Chapter.CHOICES) key(chapter) { EffectStage(plays, battery) }
        }
    }
}

@Composable
private fun Header(page: Int, ink: Color, showSkip: Boolean, onSkip: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).padding(start = 22.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Chapter.entries.forEach { c ->
                val fill by animateFloatAsState(if (c.ordinal <= page) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 200f), label = "bar")
                Canvas(Modifier.weight(1f).height(6.dp).clip(CircleShape)) {
                    drawRect(ink.copy(alpha = 0.2f))
                    drawRect(ink, size = Size(size.width * fill, size.height))
                }
            }
        }
        if (showSkip) {
            BasicText(
                "Überspringen",
                style = SlabType.SmallBold.copy(color = ink),
                modifier = Modifier.pressable(onClick = onSkip, pressedScale = 0.94f).padding(horizontal = 10.dp, vertical = 12.dp),
            )
        } else {
            Spacer(Modifier.width(10.dp))
        }
    }
}

/** Großer Knopf. Auf jeder neuen Seite gleitet der Pfeil einmal neu hinein. */
@Composable
private fun NextButton(label: String, page: Int, color: Color, onClick: () -> Unit, modifier: Modifier) {
    val arrow = remember { Animatable(1f) }
    LaunchedEffect(page) {
        arrow.snapTo(0f)
        delay(420)
        arrow.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
    }
    Row(
        modifier
            .height(58.dp)
            .pressable(onClick = onClick, pressedScale = 0.96f)
            .clip(RoundedCornerShape(29.dp))
            .background(SlabColors.Black)
            .padding(start = 24.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = SlabType.Title.copy(color = SlabColors.Cream), maxLines = 1, modifier = Modifier.weight(1f))
        Box(Modifier.height(42.dp).width(58.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            SlabIcon(
                Icons.AutoMirrored.Rounded.ArrowForward, SlabColors.Black,
                Modifier.graphicsLayer { translationX = (arrow.value - 1f) * 46.dp.toPx() }, size = 24.dp,
            )
        }
    }
}

/** Die Wörter steigen nacheinander aus einer unsichtbaren Kante auf. Vorgelesen wird der Satz am Stück. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RevealText(value: String, style: TextStyle) {
    FlowRow(
        Modifier.clearAndSetSemantics {
            text = AnnotatedString(value)
            heading()
        },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        value.split(' ').forEachIndexed { i, word ->
            val p = rememberEntrance(90 + i * 70, damping = 0.72f, stiffness = 240f)
            Box(Modifier.clipToBounds()) {
                // Rechts etwas Luft: Der enge Buchstabenabstand würde sonst den letzten Buchstaben anschneiden.
                BasicText(
                    word, style = style,
                    modifier = Modifier
                        .graphicsLayer { translationY = (1f - p.value) * size.height * 1.1f }
                        .padding(end = 2.dp, bottom = 2.dp),
                )
            }
        }
    }
}
