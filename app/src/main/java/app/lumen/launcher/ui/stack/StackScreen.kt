package app.lumen.launcher.ui.stack

import app.lumen.launcher.ui.components.WeatherCredit
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.launcher.R
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.SearchIndex
import app.lumen.launcher.data.Slab
import app.lumen.launcher.search.Calc
import app.lumen.launcher.search.Command
import app.lumen.launcher.search.LocalSearch
import app.lumen.launcher.search.Page
import app.lumen.launcher.search.Units
import app.lumen.launcher.system.BatteryState
import app.lumen.launcher.system.Contact
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.system.NetworkState
import app.lumen.launcher.system.NowPlaying
import app.lumen.launcher.system.dialIntent
import app.lumen.launcher.system.findContacts
import app.lumen.launcher.system.formatTime
import app.lumen.launcher.system.messageIntent
import app.lumen.launcher.ui.SheetState
import app.lumen.launcher.ui.components.AppGlyph
import app.lumen.launcher.ui.components.LayoutAnchor
import app.lumen.launcher.ui.components.NoteDot
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalFormats
import app.lumen.launcher.ui.theme.LocalPalette
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.theme.slabColor
import app.lumen.launcher.ui.theme.slabTitle
import app.lumen.launcher.ui.windows.WindowOrigin
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Sichtbare Höhe einer zugeklappten Platte. */
private val Collapsed = 58.dp
private val SlabCorner = 26.dp
private val TileGap = 8.dp
private const val COLUMNS = 3

/** Alles, was die Widgets unten in den Platten anzeigen. */
class StackInfo(
    val now: LocalDateTime,
    val battery: BatteryState,
    val network: NetworkState,
    val media: NowPlaying,
    val alarm: String?,
    val onAlarmClick: () -> Unit,
)

/**
 * Der App-Stapel füllt den Bildschirm (kein Scrollen als Ganzes):
 * Kopf + Suche oben, darunter die Platten. Genau eine ist offen; die davor liegen als
 * Kopfzeilen oben, die danach unten. Tippt man eine an, fährt sie federnd über die offene,
 * und die überdeckte Platte dunkelt dabei ab – wie gestapelter Karton.
 */
@Composable
fun StackScreen(
    slabs: Map<Slab, List<AppEntry>>,
    recents: Map<Slab, String>,
    allApps: List<AppEntry>,
    query: String,
    onQueryChange: (String) -> Unit,
    expanded: Slab,
    onExpand: (Slab) -> Unit,
    weatherLabel: String,
    onWeatherClick: () -> Unit,
    info: StackInfo,
    sheet: SheetState,
    reveal: () -> Float,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onOpenSettings: () -> Unit,
    builtIns: BuiltInActions,
    search: SearchActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val searching = query.isNotBlank()
    val results = remember(allApps, query) { if (searching) SearchIndex.search(allApps, query) else emptyList() }
    val features = builtIns.features
    val answer = remember(query, features) {
        if (!searching) null
        else (if (Feature.CALC in features) Calc.answer(query) else null) ?: if (Feature.UNITS in features) Units.answer(query) else null
    }
    val command = remember(query, features) {
        if (searching && Feature.COMMANDS in features) Command.parse(query)?.takeIf { it.available(features) } else null
    }
    val contacts by produceState(emptyList<Contact>(), query, search.contactsGranted, features) {
        value = emptyList()
        if (search.contactsGranted && Feature.CONTACTS in features && query.trim().length >= 2) {
            delay(150) // nicht bei jedem Buchstaben im Adressbuch suchen
            value = context.findContacts(query.trim())
        }
    }
    val found = rememberUniversalHits(query, features, search.calendarGranted)
    val hits = found.hitsFor(query)
    val openHit: (SearchTarget) -> Unit = {
        keyboard?.hide()
        focusManager.clearFocus()
        search.open(it)
    }
    val copyAnswer: () -> Unit = {
        if (answer != null) {
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Ergebnis", answer))
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Kopiert", Toast.LENGTH_SHORT).show() // danach zeigt es Android selbst
        }
    }
    val runCommand: (Command) -> Unit = {
        keyboard?.hide()
        focusManager.clearFocus()
        onQueryChange("")
        search.run(it)
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(search.focusRequest) {
        if (search.focusRequest > 0) {
            delay(250) // erst aufziehen, dann die Tastatur
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }
    // Platten mit eingebauten Fenstern bleiben auch ohne Apps da. "System" immer: Dort geht es zu den Einstellungen.
    val visible = remember(slabs, features) {
        Slab.entries.filter {
            !slabs[it].isNullOrEmpty() || it == Slab.SYSTEM ||
                (it == Slab.SEHEN && Feature.PODCASTS in features)
        }
    }
    val current = if (expanded in visible) expanded else visible.firstOrNull() ?: Slab.MACHEN

    val webSearch: () -> Unit = {
        val intent = Intent(Intent.ACTION_WEB_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    LaunchedEffect(sheet.isOpen) {
        if (!sheet.isOpen) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    // Inhalt oben + weiter nach unten ziehen → Stapel folgt dem Finger und lässt sich zurückwerfen.
    val closeConnection = remember(sheet, keyboard) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0f && sheet.isDragging) {
                    sheet.dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    keyboard?.hide()
                    sheet.dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (sheet.isDragging) {
                    sheet.settle(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        // Kopf: zum Zuziehen greifbar.
        Column(
            Modifier.draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { sheet.dragBy(it) },
                onDragStopped = { sheet.settle(it) },
            )
        ) {
            Header(info.now, weatherLabel, info.alarm, palette.onBg, onWeatherClick, info.onAlarmClick)
            SearchPill(
                query = query,
                onQueryChange = onQueryChange,
                onGo = {
                    val exactApp = results.firstOrNull()?.takeIf { it.searchKey == SearchIndex.normalize(query) }
                    val exactHit = LocalSearch.enterHit(hits, query)
                    when {
                        answer != null -> copyAnswer()
                        exactApp != null -> onLaunch(exactApp, null)
                        command?.onEnter == true -> runCommand(command)
                        results.isNotEmpty() -> onLaunch(results.first(), null)
                        exactHit != null -> openHit(exactHit.payload.target)
                        command == null -> webSearch()
                    }
                },
                modifier = Modifier.focusRequester(focusRequester).padding(horizontal = 14.dp).padding(top = 16.dp, bottom = 14.dp),
            )
        }

        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .graphicsLayer {
                    val r = reveal()
                    translationY = (1f - r) * 140.dp.toPx()
                }
        ) {
            val region = maxHeight
            val navInset = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
            if (searching) {
                ResultsSlab(
                    results, query, region, navInset, closeConnection, onLaunch, onMenu, webSearch,
                    answer = answer,
                    onCopy = copyAnswer,
                    command = command,
                    onCommand = runCommand,
                    contacts = contacts,
                    more = { UniversalHitList(found.shownFor(query), openHit) },
                    onIntent = search.start,
                    onContactsHint = search.onContactsHint.takeIf { Feature.CONTACTS in features && query.trim().length >= 2 && answer == null },
                )
            } else {
                Accordion(
                    visible = visible,
                    slabs = slabs,
                    recents = recents,
                    expanded = current,
                    onExpand = onExpand,
                    region = region,
                    navInset = navInset,
                    info = info,
                    connection = closeConnection,
                    onLaunch = onLaunch,
                    onMenu = onMenu,
                    onOpenSettings = onOpenSettings,
                    builtIns = builtIns,
                )
            }
        }
    }
}

/** Eingebaute Launcher-Fenster: Podcasts in "Sehen", LocalSend in "Machen". */
class BuiltInActions(
    val openPodcasts: (from: WindowOrigin?) -> Unit,
    val features: Set<Feature>,
)

/** Was die Suche außer Apps kann. [focusRequest] erhöhen = Suchfeld öffnen. */
class SearchActions(
    val contactsGranted: Boolean,
    val onContactsHint: (() -> Unit)?,
    val run: (Command) -> Unit,
    val start: (Intent) -> Unit,
    val focusRequest: Int,
    val calendarGranted: Boolean,
    val open: (SearchTarget) -> Unit,
)

/** Nur vorschlagen, wenn die Funktion dahinter eingeschaltet ist. */
private fun Command.available(features: Set<Feature>): Boolean {
    val needed = when (this) {
        is Command.AddNote -> Feature.NOTES
        is Command.AddTodo -> Feature.TASKS
        is Command.StartTimer -> Feature.TIMER
        is Command.Open -> when (page) {
            Page.NOTES -> Feature.NOTES
            Page.TASKS -> Feature.TASKS
            Page.TIMER -> Feature.TIMER
            Page.CALENDAR -> Feature.CALENDAR
            Page.CALCULATOR -> Feature.CALCULATOR
            Page.MONITOR -> Feature.MONITOR
            Page.TODAY -> Feature.TODAY
            Page.QR -> Feature.QR
            Page.VOICE -> Feature.VOICE
            Page.HABITS -> Feature.HABITS
            Page.ROUTINES -> Feature.ROUTINES
            Page.LOCALSEND -> Feature.LOCALSEND
            Page.NOTIFICATIONS, Page.SETTINGS -> null
        }
        is Command.Toggle, Command.Lock -> null
    }
    return needed == null || needed in features
}

@Composable
private fun Accordion(
    visible: List<Slab>,
    slabs: Map<Slab, List<AppEntry>>,
    recents: Map<Slab, String>,
    expanded: Slab,
    onExpand: (Slab) -> Unit,
    region: Dp,
    navInset: Dp,
    info: StackInfo,
    connection: NestedScrollConnection,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onOpenSettings: () -> Unit,
    builtIns: BuiltInActions,
) {
    val view = LocalView.current
    val n = visible.size
    val e = visible.indexOf(expanded).coerceAtLeast(0)
    // Höhe der offenen Platte (gleich für alle): Region minus die Kopfzeilen der anderen.
    val openHeight = region - navInset - Collapsed * (n - 1)
    val tops: List<State<Dp>> = visible.mapIndexed { i, slab ->
        key(slab) {
            animateDpAsState(
                targetValue = if (i <= e) Collapsed * i else region - navInset - Collapsed * (n - i),
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 340f),
                label = "slabTop",
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        visible.forEachIndexed { i, slab ->
            key(slab) {
                val top = tops[i]
                val next = tops.getOrNull(i + 1)
                val isOpen = i == e
                // Inhalt nur komponieren, solange etwas davon zu sehen ist.
                val contentVisible = isOpen || ((next?.value ?: region) - top.value) > Collapsed + 2.dp
                val color = slabColor(slab)
                val apps = slabs[slab].orEmpty()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(region - Collapsed * i)
                        .offset { IntOffset(0, top.value.roundToPx()) }
                        .clip(RoundedCornerShape(topStart = SlabCorner, topEnd = SlabCorner))
                        .background(color)
                ) {
                    SlabHeader(
                        slab = slab,
                        apps = apps,
                        info = info,
                        onClick = {
                            if (!isOpen) {
                                Haptics.tick(view)
                                onExpand(slab)
                            }
                        },
                        onOpenSettings = onOpenSettings,
                    )
                    if (contentVisible) {
                        Box(Modifier.fillMaxWidth().height(openHeight - Collapsed)) {
                            SlabContent(
                                slab = slab,
                                apps = apps,
                                featuredKey = recents[slab],
                                color = color,
                                info = info,
                                connection = connection,
                                onLaunch = onLaunch,
                                onMenu = onMenu,
                                builtIns = builtIns,
                            )
                            // Abdunkeln, während die nächste Platte darüberfährt.
                            if (next != null) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val shown = ((next.value - top.value - Collapsed) / (openHeight - Collapsed)).coerceIn(0f, 1f)
                                            alpha = (1f - shown) * 0.6f
                                        }
                                        .background(Color.Black)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlabHeader(
    slab: Slab,
    apps: List<AppEntry>,
    info: StackInfo,
    onClick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ink = SlabColors.Black
    Row(
        Modifier
            .fillMaxWidth()
            .height(Collapsed)
            .pressable(onClick = onClick, pressedScale = 0.985f)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(slabTitle(slab), style = SlabType.Title.copy(color = ink, fontSize = 17.sp))
        Spacer(Modifier.weight(1f))
        if (slab == Slab.SYSTEM) {
            info.network.ip?.let { MetaText(it); Spacer(Modifier.width(10.dp)) }
            SlabIcon(
                Icons.Rounded.Tune, ink,
                Modifier
                    .layout { measurable, constraints ->
                        val extra = 13.dp.roundToPx()
                        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        // Bei sehr wenig Platz (Querformat) bekommt die Kopfzeile Höhe 0 – negative Größen bringen Compose zum Absturz.
                        layout(
                            (placeable.width - 2 * extra).coerceAtLeast(0),
                            (placeable.height - 2 * extra).coerceAtLeast(0),
                        ) { placeable.place(-extra, -extra) }
                    }
                    .semantics { contentDescription = "Lumen-Einstellungen" }
                    .pressable(onClick = onOpenSettings, pressedScale = 0.85f)
                    .padding(13.dp),
                size = 18.dp,
            )
        } else {
            MetaText(stringResource(R.string.apps_count, apps.size))
            Spacer(Modifier.width(10.dp))
            apps.take(3).forEach {
                AppGlyph(it, 15.dp, ink)
                Spacer(Modifier.width(5.dp))
            }
        }
    }
}

/** Kacheln oben, Widget unten (wie LOCAL TIME in der Vorlage). Scrollt, wenn es viele Apps sind. */
@Composable
private fun SlabContent(
    slab: Slab,
    apps: List<AppEntry>,
    featuredKey: String?,
    color: Color,
    info: StackInfo,
    connection: NestedScrollConnection,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    builtIns: BuiltInActions,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight
        val width = maxWidth - 28.dp
        Column(
            Modifier
                .fillMaxSize()
                .nestedScroll(connection)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
        ) {
            Column(
                Modifier.heightIn(min = viewport).padding(bottom = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
                    if (slab == Slab.SEHEN) {
                        BuiltInRow(color, width, builtIns)
                        TileGrid(apps, null, color, width, onLaunch, onMenu)
                    } else {
                        TileGrid(apps, featuredKey, color, width, onLaunch, onMenu)
                    }
                }
                SlabWidget(slab, info, Modifier.padding(top = 24.dp))
            }
        }
    }
}

/** Startpunkt der Fenster-Animation. Vor pressable() platziert, also ohne Druck-Skalierung. */
private fun LayoutAnchor.origin(color: Color): WindowOrigin? =
    bounds()?.takeUnless { it.isEmpty }?.let { WindowOrigin(it, color) }

@Composable
private fun BuiltInRow(slabColor: Color, width: Dp, builtIns: BuiltInActions) {
    if (Feature.PODCASTS !in builtIns.features) return
    val tileW = (width - TileGap * (COLUMNS - 1)) / COLUMNS
    val podcasts = remember { LayoutAnchor() }
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .width(width)
            .height(tileW * 0.94f)
            .onPlaced { podcasts.coordinates = it }
            .pressable(onClick = { builtIns.openPodcasts(podcasts.origin(slabColor)) })
            .clip(shape)
            .border(1.5.dp, SlabColors.Black, shape)
            .padding(11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        SlabIcon(Icons.Rounded.Podcasts, SlabColors.Black)
        BasicText("Podcasts", style = SlabType.SmallBold.copy(color = SlabColors.Black), maxLines = 1)
    }
}

@Composable
private fun ResultsSlab(
    results: List<AppEntry>,
    query: String,
    region: Dp,
    navInset: Dp,
    connection: NestedScrollConnection,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onWebSearch: () -> Unit,
    answer: String?,
    onCopy: () -> Unit,
    command: Command?,
    onCommand: (Command) -> Unit,
    contacts: List<Contact>,
    more: @Composable () -> Unit,
    onIntent: (Intent) -> Unit,
    onContactsHint: (() -> Unit)?,
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(topStart = SlabCorner, topEnd = SlabCorner))
            .background(SlabColors.Cream)
    ) {
        val gridWidth = maxWidth - 28.dp
        Column(
            Modifier
                .fillMaxSize()
                .nestedScroll(connection)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
        ) {
            Row(Modifier.height(Collapsed).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(stringResource(R.string.results), style = SlabType.Title.copy(color = SlabColors.Black, fontSize = 17.sp))
                Spacer(Modifier.weight(1f))
                MetaText(stringResource(R.string.apps_count, results.size))
            }
            if (answer != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .pressable(onClick = onCopy, pressedScale = 0.98f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(SlabColors.Black)
                        .padding(16.dp)
                ) {
                    BasicText(
                        answer,
                        style = SlabType.Headline.copy(color = SlabColors.Cream, fontSize = if (answer.length > 16) 22.sp else 34.sp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    BasicText("Antippen oder Enter zum Kopieren", style = SlabType.Small.copy(color = SlabColors.Cream.copy(alpha = 0.6f)))
                }
                Spacer(Modifier.height(TileGap))
            }
            if (command != null) {
                WebSearchRow(query, { onCommand(command) }, label = command.label, icon = Icons.Rounded.Bolt)
                Spacer(Modifier.height(TileGap))
            }
            contacts.forEach { contact ->
                ContactRow(contact, onIntent)
                Spacer(Modifier.height(TileGap))
            }
            if (results.isNotEmpty()) {
                TileGrid(results.take(15), null, SlabColors.Cream, gridWidth, onLaunch, onMenu)
                Spacer(Modifier.height(TileGap))
            }
            more()
            WebSearchRow(query, onWebSearch)
            if (onContactsHint != null) {
                Spacer(Modifier.height(TileGap))
                WebSearchRow(query, onContactsHint, label = "Auch Kontakte durchsuchen (Zugriff erlauben)", icon = Icons.Rounded.Person)
            }
            Spacer(Modifier.height(TileGap))
            Spacer(Modifier.height(navInset + 24.dp))
        }
    }
}

// ---------- Kacheln ----------

/** Zuletzt geöffnete App der Platte = breite schwarze Kachel (wie in der Vorlage), Rest Outline. */
@Composable
private fun TileGrid(
    apps: List<AppEntry>,
    featuredKey: String?,
    slabColor: Color,
    width: Dp,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
) {
    val tileW = (width - TileGap * (COLUMNS - 1)) / COLUMNS
    val tileH = tileW * 0.94f
    val featured = apps.firstOrNull { it.key == featuredKey }
    val ordered = if (featured != null) listOf(featured) + (apps - featured) else apps

    // Zeilen packen: die hervorgehobene Kachel belegt 2 Spalten.
    val rows = remember(ordered, featured) {
        val out = mutableListOf<MutableList<AppEntry>>()
        var used = COLUMNS
        for (app in ordered) {
            val span = if (app == featured) 2 else 1
            if (used + span > COLUMNS) { out += mutableListOf<AppEntry>(); used = 0 }
            out.last() += app
            used += span
        }
        out
    }

    Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                row.forEach { app ->
                    key(app.key) {
                        if (app == featured) {
                            FeaturedTile(app, slabColor, Modifier.width(tileW * 2 + TileGap).height(tileH), onLaunch, onMenu)
                        } else {
                            AppTile(app, slabColor, Modifier.width(tileW).height(tileH), onLaunch, onMenu)
                        }
                    }
                }
            }
        }
    }
}

/** Outline-Kachel. Beim Drücken füllt sie sich mit Tinte, Glyph & Name nehmen die Plattenfarbe an. */
@Composable
private fun AppTile(
    app: AppEntry,
    slabColor: Color,
    modifier: Modifier,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val anchor = remember { LayoutAnchor() }
    val view = LocalView.current
    val shape = RoundedCornerShape(16.dp)
    val fill by animateColorAsState(if (pressed) SlabColors.Black else Color.Transparent, spring(stiffness = 1400f), label = "tile")
    val content = if (pressed) slabColor else SlabColors.Black

    Column(
        modifier
            .onPlaced { anchor.coordinates = it }
            .pressable(
                onClick = { onLaunch(app, anchor.bounds()) },
                onLongClick = { Haptics.longPress(view); onMenu(app) },
                interactionSource = interaction,
            )
            .clip(shape)
            .background(fill)
            .border(1.5.dp, SlabColors.Black, shape)
            .padding(11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AppGlyph(app, 20.dp, content)
            NoteDot(app, content)
        }
        BasicText(app.label, style = SlabType.SmallBold.copy(color = content), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FeaturedTile(
    app: AppEntry,
    slabColor: Color,
    modifier: Modifier,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
) {
    val anchor = remember { LayoutAnchor() }
    val view = LocalView.current
    Column(
        modifier
            .onPlaced { anchor.coordinates = it }
            .pressable(
                onClick = { onLaunch(app, anchor.bounds()) },
                onLongClick = { Haptics.longPress(view); onMenu(app) },
            )
            .clip(RoundedCornerShape(16.dp))
            .background(SlabColors.Black)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(slabColor), contentAlignment = Alignment.Center) {
                AppGlyph(app, 17.dp, SlabColors.Black)
            }
            NoteDot(app, slabColor)
        }
        Column {
            BasicText(app.label, style = SlabType.Body.copy(color = SlabColors.Cream, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(stringResource(R.string.recently_opened), style = SlabType.Small.copy(color = SlabColors.Cream.copy(alpha = 0.55f), fontSize = 10.sp))
        }
    }
}

// ---------- Widgets unten in den Platten ----------

@Composable
private fun SlabWidget(slab: Slab, info: StackInfo, modifier: Modifier = Modifier) {
    val is24h = LocalFormats.current.is24h
    val ink = SlabColors.Black
    val label: String?
    val value: String?
    when (slab) {
        Slab.MACHEN -> {
            label = stringResource(R.string.local_time)
            value = formatTime(info.now.hour * 60 + info.now.minute, is24h)
        }
        Slab.SPIELEN -> {
            label = stringResource(R.string.battery_label)
            value = "${info.battery.percent}%"
        }
        Slab.REDEN -> {
            // Tippbar: öffnet die Wecker der Uhr-App.
            Column(modifier.pressable(onClick = info.onAlarmClick, pressedScale = 0.97f)) {
                BasicText(stringResource(R.string.next_alarm).uppercase(), style = SlabType.Label.copy(color = ink, fontSize = 10.sp))
                Spacer(Modifier.height(2.dp))
                BasicText(info.alarm ?: "—", style = SlabType.Display.copy(color = ink, fontSize = 72.sp, lineHeight = 72.sp))
            }
            return
        }
        Slab.SEHEN -> {
            val m = info.media as? NowPlaying.Active
            label = if (m != null) stringResource(R.string.now_playing) else null
            value = null
            if (m != null) {
                Column(modifier) {
                    BasicText(label!!.uppercase(), style = SlabType.Label.copy(color = ink))
                    Spacer(Modifier.height(4.dp))
                    BasicText(m.title, style = SlabType.Title.copy(color = ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            return
        }
        Slab.SYSTEM -> {
            Column(modifier) {
                BasicText("Lumen", style = SlabType.Headline.copy(color = ink, fontSize = 44.sp))
                BasicText(
                    if (info.network.connected) "Online" + (info.network.ip?.let { " · $it" } ?: "") else stringResource(R.string.offline),
                    style = SlabType.Small.copy(color = ink.copy(alpha = 0.7f)),
                )
            }
            return
        }
    }
    if (label == null || value == null) return
    Column(modifier) {
        BasicText(label.uppercase(), style = SlabType.Label.copy(color = ink, fontSize = 10.sp))
        Spacer(Modifier.height(2.dp))
        BasicText(value, style = SlabType.Display.copy(color = ink, fontSize = 72.sp, lineHeight = 72.sp))
    }
}

// ---------- Kopf & Suche ----------

@Composable
private fun Header(
    now: LocalDateTime,
    weatherLabel: String,
    alarm: String?,
    ink: Color,
    onWeatherClick: () -> Unit,
    onAlarmClick: () -> Unit,
) {
    val formats = LocalFormats.current
    val day = remember(now.toLocalDate(), formats) { formats.dayLabel(now.toLocalDate()) }
    val style = SlabType.SmallBold.copy(color = ink, fontSize = 11.sp)
    Row(
        Modifier.fillMaxWidth().topBarPadding().padding(horizontal = 16.dp).padding(top = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(day, style = SlabType.Headline.copy(color = ink))
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            // Beide Zeilen sind Tippziele (mit großzügiger Fläche): Wetter laden, Wecker öffnen.
            BasicText(
                weatherLabel,
                style = style,
                modifier = Modifier.pressable(onClick = onWeatherClick, pressedScale = 0.92f).padding(vertical = 4.dp, horizontal = 4.dp),
            )
            WeatherCredit(ink, Modifier.padding(horizontal = 4.dp))
            BasicText(
                alarm?.let { stringResource(R.string.alarm_at, it) } ?: stringResource(R.string.no_alarm),
                style = style,
                modifier = Modifier.pressable(onClick = onAlarmClick, pressedScale = 0.92f).padding(vertical = 4.dp, horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun SearchPill(query: String, onQueryChange: (String) -> Unit, onGo: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val ink = SlabColors.Black
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = SlabType.Body.copy(color = ink),
        cursorBrush = SolidColor(SlabColors.Orange),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                Modifier.clip(shape).background(SlabColors.Cream).height(48.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(Icons.Rounded.Search, ink, size = 18.dp)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        BasicText(stringResource(R.string.search_hint), style = SlabType.Body.copy(color = ink.copy(alpha = 0.45f)))
                    }
                    inner()
                }
                if (query.isNotEmpty()) {
                    SlabIcon(Icons.Rounded.Close, ink, Modifier.pressable(onClick = { onQueryChange("") }), size = 18.dp)
                }
            }
        },
    )
}

@Composable
private fun MetaText(text: String) {
    BasicText(text, style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.75f), fontSize = 11.sp))
}

/** Öffnet nur die Telefon- oder Nachrichten-App. Nichts wird von selbst angerufen oder verschickt. */
@Composable
private fun ContactRow(contact: Contact, onIntent: (Intent) -> Unit) {
    val ink = SlabColors.Black
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).border(1.5.dp, ink, shape).padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlabIcon(Icons.Rounded.Person, ink)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            BasicText(contact.name, style = SlabType.SmallBold.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(contact.number, style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SlabIcon(Icons.Rounded.Call, ink, Modifier.pressable(onClick = { onIntent(dialIntent(contact.number)) }, pressedScale = 0.85f).padding(10.dp))
        SlabIcon(Icons.AutoMirrored.Rounded.Message, ink, Modifier.pressable(onClick = { onIntent(messageIntent(contact.number)) }, pressedScale = 0.85f).padding(10.dp))
    }
}

@Composable
private fun WebSearchRow(
    query: String,
    onClick: () -> Unit,
    label: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Public,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.98f)
            .clip(shape)
            .border(1.5.dp, SlabColors.Black, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlabIcon(icon, SlabColors.Black)
        Spacer(Modifier.width(12.dp))
        BasicText(
            label ?: stringResource(R.string.web_search, query),
            style = SlabType.SmallBold.copy(color = SlabColors.Black),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
