package app.lumen.launcher.ui

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.app.ActivityCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.lumen.launcher.MainActivity
import app.lumen.launcher.R
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.Gesture
import app.lumen.launcher.data.GestureAction
import app.lumen.launcher.data.HolidayMode
import app.lumen.launcher.data.MemoStore
import app.lumen.launcher.data.Slab
import app.lumen.launcher.data.SnowPage
import app.lumen.launcher.data.TaskStore
import app.lumen.launcher.localsend.LsServer
import app.lumen.launcher.localsend.Receive
import app.lumen.launcher.media.Playback
import app.lumen.launcher.search.Command
import app.lumen.launcher.search.Page
import app.lumen.launcher.search.Switch
import app.lumen.launcher.shizuku.PowerKey
import app.lumen.launcher.shizuku.ShizukuBridge
import app.lumen.launcher.shizuku.ShizukuState
import app.lumen.launcher.shizuku.SystemAction
import app.lumen.launcher.system.AppLock
import app.lumen.launcher.system.Banners
import app.lumen.launcher.system.BatteryState
import app.lumen.launcher.system.CalEvent
import app.lumen.launcher.system.ControlState
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.system.NetworkState
import app.lumen.launcher.system.Notes
import app.lumen.launcher.system.NowPlaying
import app.lumen.launcher.system.Timers
import app.lumen.launcher.system.WeatherResult
import app.lumen.launcher.system.batteryStates
import app.lumen.launcher.system.bluetoothDevices
import app.lumen.launcher.system.currentMinute
import app.lumen.launcher.system.formatTime
import app.lumen.launcher.system.granted
import app.lumen.launcher.system.hasBluetoothAccess
import app.lumen.launcher.system.hasMediaAccess
import app.lumen.launcher.system.minuteClock
import app.lumen.launcher.system.networkStates
import app.lumen.launcher.system.newEventIntent
import app.lumen.launcher.system.nextAlarm
import app.lumen.launcher.system.nextEvent
import app.lumen.launcher.system.nowPlaying
import app.lumen.launcher.system.openAlarms
import app.lumen.launcher.system.openEventIntent
import app.lumen.launcher.system.powerConnected
import app.lumen.launcher.ui.clock.ClockBands
import app.lumen.launcher.ui.clock.ClockIntro
import app.lumen.launcher.ui.clock.ClockMode
import app.lumen.launcher.ui.clock.DoorSlab
import app.lumen.launcher.ui.clock.weatherText
import app.lumen.launcher.ui.components.LocalIconCache
import app.lumen.launcher.ui.components.LocalLineIcons
import app.lumen.launcher.ui.components.LocalNotifiedApps
import app.lumen.launcher.ui.components.LocalOwnStatusBar
import app.lumen.launcher.ui.components.notifiedKey
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.control.ControlLayer
import app.lumen.launcher.ui.control.ControlPanel
import app.lumen.launcher.ui.control.ControlPull
import app.lumen.launcher.ui.control.ControlTile
import app.lumen.launcher.ui.control.TileEditor
import app.lumen.launcher.ui.control.TileLayout
import app.lumen.launcher.ui.effects.SeasonEffectLayer
import app.lumen.launcher.ui.settings.SettingsScreen
import app.lumen.launcher.ui.settings.SnowPopup
import app.lumen.launcher.ui.settings.ThemePopup
import app.lumen.launcher.ui.setup.Onboarding
import app.lumen.launcher.ui.setup.SetupStep
import app.lumen.launcher.ui.stack.BuiltInActions
import app.lumen.launcher.ui.stack.SearchActions
import app.lumen.launcher.ui.stack.openAndroidSettings
import app.lumen.launcher.ui.stack.StackInfo
import app.lumen.launcher.ui.stack.StackScreen
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.LocalFormats
import app.lumen.launcher.ui.theme.LocalPalette
import app.lumen.launcher.ui.theme.Palettes
import app.lumen.launcher.ui.theme.SeasonEffect
import app.lumen.launcher.ui.theme.Seasons
import app.lumen.launcher.ui.theme.Winter
import app.lumen.launcher.ui.wallpaper.LumenWallpaper
import app.lumen.launcher.ui.windows.ApkInstallPrompt
import app.lumen.launcher.ui.windows.BluetoothWindow
import app.lumen.launcher.ui.windows.CalculatorState
import app.lumen.launcher.ui.windows.CalculatorWindow
import app.lumen.launcher.ui.windows.CalendarWindow
import app.lumen.launcher.ui.windows.HabitsWindow
import app.lumen.launcher.ui.windows.HiddenAppsWindow
import app.lumen.launcher.ui.windows.HotspotWindow
import app.lumen.launcher.ui.windows.toggleHotspot
import app.lumen.launcher.ui.windows.LocalSendState
import app.lumen.launcher.ui.windows.LocalSendWindow
import app.lumen.launcher.ui.windows.MonitorWindow
import app.lumen.launcher.ui.windows.NotesWindow
import app.lumen.launcher.ui.windows.NotificationsWindow
import app.lumen.launcher.ui.windows.PodcastState
import app.lumen.launcher.ui.windows.PodcastWindow
import app.lumen.launcher.ui.windows.QrWindow
import app.lumen.launcher.ui.windows.RoutinesWindow
import app.lumen.launcher.routines.Routines
import app.lumen.launcher.ui.windows.TasksWindow
import app.lumen.launcher.ui.windows.TimerWindow
import app.lumen.launcher.ui.windows.TodayWindow
import app.lumen.launcher.ui.windows.Transfer
import app.lumen.launcher.ui.windows.VoiceWindow
import app.lumen.launcher.ui.windows.WifiWindow
import app.lumen.launcher.ui.windows.WindowEdge
import app.lumen.launcher.ui.windows.LocalWindowClose
import app.lumen.launcher.ui.windows.LocalWindowPanel
import app.lumen.launcher.ui.windows.WindowHost
import app.lumen.launcher.ui.windows.WindowKind
import app.lumen.launcher.ui.windows.WindowMotion
import app.lumen.launcher.ui.windows.WindowOrigin
import app.lumen.launcher.ui.windows.WindowPull
import java.time.LocalDateTime
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val PeekHeight = 236.dp
private val DoorRadius = 32.dp

/**
 * Räumliches Modell:
 *   Mitte  – Uhr-Bänder (Startbildschirm). Tippen wechselt Zeit/Datum/Akku.
 *   unten  – die Tür-Platte; hochschieben → sie wird zum App-Stapel.
 *   oben   – Steuerung; vom Uhr-Bildschirm nach unten ziehen.
 *   rechts – Einstellungen (Regler-Symbol auf der System-Platte).
 */
@Composable
fun LauncherRoot(vm: LauncherViewModel) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }

    // ---------- Daten ----------
    val apps by vm.apps.collectAsStateWithLifecycle()
    val slabs by vm.slabs.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val accent by vm.accent.collectAsStateWithLifecycle()
    val realAccent by vm.realAccent.collectAsStateWithLifecycle()
    val chosenTheme by vm.chosenTheme.collectAsStateWithLifecycle()
    val stagePreview by vm.stagePreview.collectAsStateWithLifecycle()
    val darkStack by vm.darkStack.collectAsStateWithLifecycle()
    val lineIcons by vm.lineIcons.collectAsStateWithLifecycle()
    val snow by vm.snow.collectAsStateWithLifecycle()
    val ownStatusBar by vm.ownStatusBar.collectAsStateWithLifecycle()
    val notificationsOn by vm.notifications.collectAsStateWithLifecycle()
    val bluetoothAsked by vm.bluetoothAsked.collectAsStateWithLifecycle()
    val shizuku by ShizukuBridge.state.collectAsStateWithLifecycle()
    val shizukuReady = shizuku == ShizukuState.READY
    val features by vm.features.collectAsStateWithLifecycle()
    val gestures by vm.gestures.collectAsStateWithLifecycle()
    val setupDone by vm.setupDone.collectAsStateWithLifecycle()
    val allApps by vm.allApps.collectAsStateWithLifecycle()
    val hiddenApps by vm.hiddenApps.collectAsStateWithLifecycle()
    val lockedApps by vm.lockedApps.collectAsStateWithLifecycle()
    // Für Mitteilungen zählt die ganze App, egal über welches ihrer Symbole sie geschützt wurde.
    val hiddenPackages = remember(allApps, hiddenApps) {
        allApps.filter { it.key in hiddenApps }.mapTo(HashSet()) { notifiedKey(it.component.packageName, it.user) }
    }
    val lockedPackages = remember(allApps, lockedApps) {
        allApps.filter { it.key in lockedApps }.mapTo(HashSet()) { notifiedKey(it.component.packageName, it.user) }
    }
    val allNotes by Notes.items.collectAsStateWithLifecycle()
    val notes = remember(allNotes, hiddenPackages) { allNotes.filterNot { notifiedKey(it.packageName, it.user) in hiddenPackages } }
    var contactsGranted by remember { mutableStateOf(context.granted(Manifest.permission.READ_CONTACTS)) }
    var calendarGranted by remember { mutableStateOf(context.granted(Manifest.permission.READ_CALENDAR)) }
    var canNotify by remember { mutableStateOf(Timers.canNotify(context)) }
    var returns by remember { mutableIntStateOf(0) }
    val notified = remember(notes) { notes.mapTo(HashSet()) { notifiedKey(it.packageName, it.user) } as Set<String> }
    var mediaGranted by remember { mutableStateOf(context.hasMediaAccess()) }
    var bluetoothGranted by remember { mutableStateOf(context.hasBluetoothAccess()) }
    val devices by remember(bluetoothGranted) { context.bluetoothDevices() }.collectAsStateWithLifecycle(emptyList())
    val devMode by vm.devMode.collectAsStateWithLifecycle()
    val holidayMode by vm.holidayMode.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val battery by remember { context.batteryStates() }.collectAsStateWithLifecycle(BatteryState(1f, false))
    val now by remember { minuteClock() }.collectAsStateWithLifecycle(currentMinute())
    val network by remember { context.networkStates() }.collectAsStateWithLifecycle(NetworkState(false, false, null))
    val systemMedia by remember { context.nowPlaying() }.collectAsStateWithLifecycle(NowPlaying.Idle)
    // Eigener Player (Podcasts) hat Vorrang vor fremden Media-Sessions.
    val ownMedia by Playback.now.collectAsStateWithLifecycle()
    val media: NowPlaying = ownMedia ?: systemMedia
    val unlockedThemes by vm.unlockedThemes.collectAsStateWithLifecycle()

    // Formate aus den Einstellungen; "System" folgt der 24-h-Einstellung von Android.
    val formatPrefs by vm.formats.collectAsStateWithLifecycle()
    val formats = formatPrefs.copy(systemIs24h = DateFormat.is24HourFormat(context))
    val alarm = remember(now, formats.is24h, returns) { context.nextAlarm(formats.is24h) }
    val wallpaperPrefs by vm.wallpaper.collectAsStateWithLifecycle()
    val palette = if (darkStack) Palettes.Dark else Palettes.Light

    // ---------- Zustand ----------
    val appSheet = remember { SheetState(scope, fromTop = false) }
    val controlSheet = remember { SheetState(scope, fromTop = true) }
    val controlPull = remember(density) {
        with(density) {
            ControlPull(controlSheet, scope, dp = 1.dp.toPx()) { Haptics.threshold(view) }
        }
    }
    val controlScroll = rememberScrollState()
    val tileEditor = remember { TileEditor() }
    val skier by vm.skier.collectAsStateWithLifecycle()
    val snowPages by vm.snowPages.collectAsStateWithLifecycle()
    var snowOpen by remember { mutableStateOf(false) }
    // Nur zum Wiederholen aus dem Entwicklermodus. Die gespeicherte Einrichtung bleibt erledigt.
    var replaySetup by remember { mutableStateOf(false) }
    var setupNight by remember { mutableStateOf(true) }
    var themePreview by remember { mutableStateOf<AccentSet?>(null) }
    var cameraGranted by remember { mutableStateOf(context.granted(Manifest.permission.CAMERA)) }
    var micGranted by remember { mutableStateOf(context.granted(Manifest.permission.RECORD_AUDIO)) }
    var chargeCount by remember { mutableIntStateOf(0) }
    var glowCount by remember { mutableIntStateOf(0) }
    val chargeOn = Feature.CHARGE in features
    LaunchedEffect(chargeOn) {
        if (chargeOn) lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            context.powerConnected().collect { chargeCount++ }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) Banners.setVisible(true)
            if (event == Lifecycle.Event.ON_PAUSE) Banners.setVisible(false)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            Banners.setVisible(false)
        }
    }
    // Leuchtrand nur für gerade erst Angekommenes. Was beim Zurückkommen schon da ist, zählt nicht.
    val seenNotes = remember { HashMap<String, Long>() }
    LaunchedEffect(notes) {
        val now = System.currentTimeMillis()
        val fresh = notes.any { seenNotes[it.key] != it.time && now - it.time in 0..5_000 }
        seenNotes.clear()
        notes.forEach { seenNotes[it.key] = it.time }
        if (fresh && Feature.GLOW in features && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) glowCount++
    }
    val tileText by vm.tiles.collectAsStateWithLifecycle()
    val tileLayout = remember(tileText) { TileLayout.decode(tileText) }
    // Schalter, deren neuer Zustand noch nicht bestätigt ist
    var pendingTiles by remember { mutableStateOf<Set<ControlTile>>(emptySet()) }
    // Beim nächsten Öffnen beginnt die Steuerung wieder klein und oben.
    LaunchedEffect(Unit) {
        snapshotFlow { controlSheet.progress <= 0.001f && !controlSheet.isOpen }.filter { it }.collect {
            controlPull.reset()
            tileEditor.editing = false
            controlScroll.scrollTo(0)
        }
    }
    val arrival = remember { HomeArrival() }
    val returnJob = remember { arrayOfNulls<Job>(1) }
    LaunchedEffect(features) { LumenMotion.update(context, Feature.OWN_MOTION in features) }
    val settingsAnim = remember { Animatable(0f) }
    var settingsOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var menuTarget by remember { mutableStateOf<AppEntry?>(null) }
    var clockMode by remember { mutableStateOf(ClockMode.TIME) }
    var expandedName by rememberSaveable { mutableStateOf(Slab.MACHEN.name) }
    var controls by remember { mutableStateOf(ControlState()) }
    var weatherGranted by remember { mutableStateOf(vm.weatherGranted()) }
    val intro = remember { ClockIntro(playOnStart = vm.introDue) }
    // Ohne Intro zählt der erste Frame: Der noch unsichtbare Stapel wird erst direkt danach aufgebaut.
    // Mit Intro gleich zu Beginn, damit der Aufbau nicht in die Animation fällt.
    var stackReady by remember { mutableStateOf(intro.running) }

    // ---------- Launcher-Fenster (Podcasts) ----------
    var window by remember { mutableStateOf<WindowKind?>(null) }
    val windowMotion = remember { WindowMotion() }
    val jump = remember { SearchJump() }
    val topPull = remember(view, density) {
        TopEdgePull(controlSheet, windowMotion, scope, view, density.density, { window }, { window = it })
    }
    val podcastState = remember { PodcastState() }
    val localSendState = remember { LocalSendState() }
    val calculatorState = remember { CalculatorState() }
    var searchFocus by remember { mutableIntStateOf(0) }
    var gesturePick by remember { mutableStateOf<Gesture?>(null) }
    val builtIns = remember(features) {
        BuiltInActions(
            openPodcasts = { windowMotion.origin = it; windowMotion.edge = WindowEdge.BOTTOM; window = WindowKind.PODCASTS },
            features = features,
        )
    }

    val launch: (AppEntry, Rect?) -> Unit = remember(vm, view) {
        { app, bounds ->
            val start = {
                vm.recordLaunch(app)
                vm.repository.launchFrom(view, app, bounds)
            }
            if (app.key in vm.lockedApps.value) AppLock.check(activity, "${app.label} öffnen", start) else start()
        }
    }
    val startSystem: (Intent) -> Unit = { intent ->
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val bluetoothPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        bluetoothGranted = granted
        // Schon einmal abgelehnt und Android fragt nicht mehr → direkt zu den App-Einstellungen.
        val blocked = !granted && bluetoothAsked && activity?.let {
            !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.BLUETOOTH_CONNECT)
        } == true
        vm.markBluetoothAsked()
        if (blocked) {
            startSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
    }
    val askBluetooth: () -> Unit = {
        if (!bluetoothGranted) bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }
    // Eine gemeinsame Abfrage für Kontakte, Kalender und Benachrichtigungen.
    val pendingPermission = remember { arrayOfNulls<Pair<String, (Boolean) -> Unit>>(1) }
    val permissionAsked = remember { longArrayOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val (name, done) = pendingPermission[0] ?: return@rememberLauncherForActivityResult
        pendingPermission[0] = null
        // Kam die Antwort sofort, hat Android gar nicht gefragt ("nicht mehr fragen") → App-Einstellungen.
        val silent = SystemClock.elapsedRealtime() - permissionAsked[0] < 400
        if (!granted && silent && activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, name) } == false) {
            startSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
        done(granted)
    }
    val askPermission: (String, (Boolean) -> Unit) -> Unit = { name, done ->
        pendingPermission[0] = name to done
        permissionAsked[0] = SystemClock.elapsedRealtime()
        permissionLauncher.launch(name)
    }
    val askContacts: () -> Unit = { if (!contactsGranted) askPermission(Manifest.permission.READ_CONTACTS) { contactsGranted = it } }
    val askCalendar: () -> Unit = { if (!calendarGranted) askPermission(Manifest.permission.READ_CALENDAR) { calendarGranted = it } }
    val askNotify: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 && !context.granted(Manifest.permission.POST_NOTIFICATIONS)) {
            askPermission(Manifest.permission.POST_NOTIFICATIONS) { canNotify = Timers.canNotify(context) }
        } else {
            startSystem(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    val startTimer: (Long) -> Unit = { millis ->
        if (!Timers.start(millis)) Toast.makeText(context, "Es laufen schon 10 Timer", Toast.LENGTH_SHORT).show()
        else if (!Timers.canNotify(context)) askNotify()
    }
    val toast: (Int) -> Unit = { res -> Toast.makeText(context, res, Toast.LENGTH_LONG).show() }

    // ---------- Systemschalter: direkt über Shizuku, sonst über das passende Android-Menü ----------
    val switch: (Int, Boolean, Intent) -> Unit = { what, on, fallback ->
        if (!shizukuReady) {
            startSystem(fallback)
        } else {
            scope.launch {
                if (!ShizukuBridge.toggle(what, on)) startSystem(fallback)
                delay(400) // Android übernimmt den neuen Zustand leicht verzögert
                controls = vm.controls.read()
            }
        }
    }
    /** Wie [switch], mit Ladezeichen auf der Kachel, bis Android den neuen Zustand meldet. */
    val switchTile: (ControlTile, Int, Boolean, Intent) -> Unit = { tile, what, on, fallback ->
        if (!shizukuReady) {
            startSystem(fallback)
        } else if (tile !in pendingTiles) {
            pendingTiles = pendingTiles + tile
            scope.launch {
                try {
                    if (!ShizukuBridge.toggle(what, on)) startSystem(fallback)
                    else withTimeoutOrNull(5_000) {
                        while (tile.active(vm.controls.read()) != on) delay(200)
                    }
                    controls = vm.controls.read()
                } finally {
                    pendingTiles = pendingTiles - tile
                }
            }
        }
    }
    val curtain = remember { Animatable(0f) }
    val curtainJob = remember { arrayOfNulls<Job>(1) }
    val power: (Int) -> Unit = { action ->
        // Schließt sich der Vorhang schon, zählt ein weiterer Tipp nicht.
        if (curtainJob[0]?.isActive != true) curtainJob[0] = scope.launch {
            val animate = action == SystemAction.LOCK && Feature.POWER_KEY in features &&
                LumenMotion.scaleFactor > 0f && shizuku == ShizukuState.READY
            try {
                if (animate) curtain.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                val done = ShizukuBridge.power(action)
                if (!done) {
                    Toast.makeText(context, "Dafür muss Shizuku verbunden sein (Einstellungen → System)", Toast.LENGTH_LONG).show()
                } else if (animate) {
                    delay(1_200) // bleibt zu, bis das Display aus ist
                }
            } finally {
                // Auch wenn das Sperren nicht klappt: nie auf einem schwarzen Bild stehen bleiben.
                withContext(NonCancellable) { curtain.snapTo(0f) }
            }
        }
    }
    val restartLumen: () -> Unit = {
        val receiving = LsServer.state.value is Receive.Receiving
        val sending = localSendState.transfer.let { it is Transfer.Sending || it is Transfer.Waiting }
        if (receiving || sending) {
            Toast.makeText(context, "Es läuft noch eine LocalSend-Übertragung", Toast.LENGTH_LONG).show()
        } else if (curtainJob[0]?.isActive != true) {
            curtainJob[0] = scope.launch {
                Playback.stop() // merkt sich auch die Stelle
                vm.requestIntro()
                curtain.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                delay(500) // Einstellungen werden im Hintergrund gespeichert, das braucht einen Moment
                context.restartLumen()
            }
        }
    }
    var powerOpen by remember { mutableStateOf(false) }
    val openWindow: (WindowKind, WindowOrigin?) -> Unit = { kind, from ->
        // Aus der Steuerung über einem Fenster: Sie gleitet weg, das neue Fenster wächst aus der Kachel.
        if (topPull.controlOver) { topPull.controlOver = false; controlSheet.close() }
        windowMotion.origin = from
        windowMotion.edge = WindowEdge.BOTTOM
        windowMotion.pulling = false
        window = kind
    }

    val toggleTorch: () -> Unit = {
        if (!vm.controls.toggleTorch()) Toast.makeText(context, "Licht gerade nicht verfügbar", Toast.LENGTH_SHORT).show()
        controls = vm.controls.read()
    }

    // ---------- Befehle aus der Suche & Gesten ----------
    val runCommand: (Command) -> Unit = { command ->
        when (command) {
            is Command.Toggle -> {
                val state = vm.controls.read()
                fun set(what: Int, current: Boolean, fallback: Intent) = switch(what, command.on ?: !current, fallback)
                when (command.what) {
                    Switch.WIFI -> set(SystemAction.WIFI, state.wifi, vm.controls.wifiPanel())
                    Switch.BLUETOOTH -> set(SystemAction.BLUETOOTH, state.bluetooth, vm.controls.bluetoothSettings())
                    Switch.DATA -> set(SystemAction.DATA, state.data, vm.controls.dataPanel())
                    Switch.AIRPLANE -> set(SystemAction.AIRPLANE, state.airplane, vm.controls.airplaneSettings())
                    Switch.DARK -> set(SystemAction.DARK, state.dark, vm.controls.displaySettings())
                    Switch.DND -> set(SystemAction.DND, state.dnd, vm.controls.dndSettings())
                    Switch.TORCH -> if (command.on != state.torch) toggleTorch()
                }
            }
            is Command.StartTimer -> {
                startTimer(command.millis)
                openWindow(WindowKind.TIMER, null)
            }
            is Command.AddNote -> {
                MemoStore.addNote(context, command.text)
                Toast.makeText(context, "Notiz gespeichert", Toast.LENGTH_SHORT).show()
            }
            is Command.AddTodo -> {
                TaskStore.add(context, command.text)
                Toast.makeText(context, "Aufgabe gespeichert", Toast.LENGTH_SHORT).show()
            }
            is Command.Open -> when (command.page) {
                Page.NOTES -> openWindow(WindowKind.NOTES, null)
                Page.TASKS -> openWindow(WindowKind.TASKS, null)
                Page.TIMER -> openWindow(WindowKind.TIMER, null)
                Page.CALENDAR -> openWindow(WindowKind.CALENDAR, null)
                Page.CALCULATOR -> openWindow(WindowKind.CALCULATOR, null)
                Page.MONITOR -> openWindow(WindowKind.MONITOR, null)
                Page.TODAY -> openWindow(WindowKind.TODAY, null)
                Page.QR -> openWindow(WindowKind.QR, null)
                Page.VOICE -> openWindow(WindowKind.VOICE, null)
                Page.HABITS -> openWindow(WindowKind.HABITS, null)
                Page.ROUTINES -> openWindow(WindowKind.ROUTINES, null)
                Page.LOCALSEND -> openWindow(WindowKind.LOCALSEND, null)
                Page.NOTIFICATIONS -> openWindow(WindowKind.NOTIFICATIONS, null)
                Page.SETTINGS -> settingsOpen = true
            }
            Command.Lock -> power(SystemAction.LOCK)
        }
    }
    val performGesture: (Gesture) -> Unit = perform@{ gesture ->
        val target = gestures[gesture] ?: return@perform
        if (target.appKey != null) {
            // Versteckte und deinstallierte Apps stehen nicht in dieser Liste.
            apps.firstOrNull { it.key == target.appKey }?.let { launch(it, null) }
            return@perform
        }
        if (target.action.feature?.let { it in features } == false) return@perform
        when (target.action) {
            GestureAction.NONE -> Unit
            GestureAction.LOCK -> power(SystemAction.LOCK)
            GestureAction.TORCH -> toggleTorch()
            GestureAction.SEARCH -> { appSheet.open(); searchFocus++ }
            GestureAction.CONTROL -> controlSheet.open()
            else -> target.action.page?.let { openWindow(it, null) }
        }
    }

    // ---------- Funktionen ein- und ausschalten ----------
    val setFeature: (Feature, Boolean) -> Unit = { feature, on ->
        when {
            feature == Feature.POWER_KEY -> PowerKey.switch(on)
            feature == Feature.HIDE_BANNER && on -> {
                vm.setFeature(feature, true)
                scope.launch {
                    if (!Banners.requestAccess()) {
                        Toast.makeText(context, "Dafür muss Shizuku einmal laufen und Lumen erlaubt sein", Toast.LENGTH_LONG).show()
                        vm.setFeature(feature, false)
                    } else {
                        // Ohne Mitteilungen in Lumen wüsste es nichts von Anrufen und ließe die Banner an.
                        vm.setNotifications(true)
                        if (!mediaGranted) startSystem(vm.controls.notificationAccess())
                    }
                }
            }
            on -> vm.setFeature(feature, true)
            feature == Feature.TIMER && Timers.active ->
                Toast.makeText(context, "Beende zuerst laufende Timer und die Stoppuhr", Toast.LENGTH_LONG).show()
            // Sonst könnte jeder den Schutz einfach abschalten.
            feature == Feature.APP_PRIVACY && (hiddenApps.isNotEmpty() || lockedApps.isNotEmpty()) ->
                AppLock.check(activity, "App-Schutz ausschalten") { vm.setFeature(feature, false) }
            else -> vm.setFeature(feature, false)
        }
    }
    val protect: (() -> Unit) -> Unit = { action ->
        if (AppLock.available(context)) action()
        else Toast.makeText(context, "Richte dafür zuerst in Android eine Displaysperre ein", Toast.LENGTH_LONG).show()
    }

    // ---------- Nächster Termin: alle 5 Minuten und bei jeder Rückkehr ----------
    val showEvent = Feature.NEXT_EVENT in features && calendarGranted
    val nextEvent by produceState<CalEvent?>(null, showEvent, now.hour, now.minute / 5, returns) {
        value = if (showEvent) context.nextEvent() else null
    }

    // ---------- Wetter: jeder Ausgang gibt sichtbare Rückmeldung ----------
    var weatherLoading by remember { mutableStateOf(false) }
    val loadWeather: () -> Unit = {
        if (!weatherLoading) {
            scope.launch {
                weatherLoading = true
                val result = try { vm.loadWeather() } finally { weatherLoading = false }
                when (result) {
                    WeatherResult.OK -> Unit
                    WeatherResult.NO_PERMISSION -> weatherGranted = false
                    WeatherResult.LOCATION_OFF -> {
                        toast(R.string.weather_location_off)
                        startSystem(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                    WeatherResult.NO_LOCATION -> toast(R.string.weather_no_location)
                    WeatherResult.NETWORK_ERROR -> toast(R.string.weather_network)
                }
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        weatherGranted = granted
        if (granted) {
            loadWeather()
        } else {
            // Kein Dialog mehr möglich ("Nicht mehr fragen" / zweimal abgelehnt) → direkt in die App-Einstellungen.
            val canAskAgain = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_COARSE_LOCATION)
            } ?: false
            if (!canAskAgain) {
                toast(R.string.weather_permission_settings)
                startSystem(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            }
        }
    }
    val onWeatherClick: () -> Unit = {
        if (vm.weatherGranted()) {
            weatherGranted = true
            loadWeather()
        } else {
            permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }
    val shownWeather = weather?.takeIf { weatherGranted }
    val weatherLabel: String = when {
        shownWeather != null -> weatherText(shownWeather, formats = formats)
        weatherLoading -> stringResource(R.string.weather_loading)
        weatherGranted -> stringResource(R.string.weather_load)
        else -> stringResource(R.string.weather_enable)
    }
    // Im Stapel ist mehr Platz: dort zusätzlich der Wind (km/h bzw. mph)
    val stackWeatherLabel = shownWeather?.let { weatherText(it, withWind = true, formats = formats) } ?: weatherLabel

    // ---------- Hintergrundbild ----------
    var wallpaperBusy by remember { mutableStateOf(false) }
    val applyWallpaper: (set: AccentSet, quiet: Boolean) -> Unit = { set, quiet ->
        if (!wallpaperBusy) {
            scope.launch {
                wallpaperBusy = true
                val result = LumenWallpaper.apply(context, set, wallpaperPrefs.style, wallpaperPrefs.target)
                wallpaperBusy = false
                if (result.isSuccess && !quiet) {
                    Toast.makeText(context, "Hintergrund gesetzt", Toast.LENGTH_SHORT).show()
                } else if (result.isFailure) {
                    Toast.makeText(context, "Hintergrund konnte nicht gesetzt werden", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    // "Folgt dem Theme": bei jedem Theme-Wechsel (auch Saison-Freischaltung) neu setzen.
    // Bewusst realAccent: Die Stufen-Vorschau darf das echte Hintergrundbild nicht verändern.
    LaunchedEffect(realAccent.look) {
        if (vm.wallpaperThemeChanged(realAccent.look) && wallpaperPrefs.followTheme) applyWallpaper(realAccent, true)
    }

    // ---------- Wecker ----------
    val onAlarmClick: () -> Unit = {
        if (!context.openAlarms()) toast(R.string.alarms_unavailable)
    }

    // ---------- Effekte ----------
    // Erst den ersten Frame zeichnen, dann die Animation starten – sonst kollidiert sie mit dem Aufbau.
    LaunchedEffect(intro) {
        if (!intro.running) return@LaunchedEffect
        vm.onIntroShown()
        withFrameNanos { }
        intro.play()
    }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        stackReady = true
    }
    val date = now.toLocalDate()
    LaunchedEffect(date) { vm.onDateChanged(date) }
    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is HomeEvent.HomePressed -> {
                    menuTarget = null
                    gesturePick = null
                    snowOpen = false
                    themePreview = null
                    powerOpen = false
                    settingsOpen = false
                    // Der Stapel geht gleich mit zu, die Kachel wandert also → nach unten hinausgleiten.
                    if (window != null) windowMotion.origin = null
                    window = null // Wiedergabe läuft im Hintergrund weiter
                    query = ""
                    topPull.closeAll(event.animate)
                    if (event.animate) {
                        appSheet.close(); controlSheet.close()
                    } else {
                        appSheet.snapClosed(); controlSheet.snapClosed()
                        scope.launch { settingsAnim.snapTo(0f) }
                        scope.launch { windowMotion.progress.snapTo(0f) }
                    }
                    clockMode = ClockMode.TIME
                }
                HomeEvent.LeftHome -> {
                    menuTarget = null
                    curtain.snapTo(0f) // das Display ist jetzt aus
                    returnJob[0]?.cancel()
                    if (Feature.ARRIVAL in vm.features.value && LumenMotion.scaleFactor > 0f) arrival.prepare() else arrival.finish()
                    // Versteckte Apps beim Verlassen sofort schließen, beim nächsten Mal wird wieder geprüft.
                    if (window == WindowKind.HIDDEN) {
                        window = null
                        scope.launch { windowMotion.progress.snapTo(0f) }
                    }
                    // Mitten im Intro eine App geöffnet → bei der Rückkehr nicht weiterspielen.
                    if (intro.running) scope.launch { intro.skip() }
                }
                HomeEvent.ReturnedHome -> {
                    returnJob[0]?.cancel()
                    returnJob[0] = scope.launch {
                        // Der erste Frame zeigt die Ausgangslage, ab dem zweiten bewegt sie sich.
                        withFrameNanos { }
                        launch { arrival.play() }
                        // Diese Abfragen kosten Zeit und sind nicht dringend, also erst nach der Animation.
                        delay(500)
                        weatherGranted = vm.weatherGranted()
                        mediaGranted = context.hasMediaAccess()
                        Notes.refresh(context) // Zugriff kann sich in den Einstellungen geändert haben
                        bluetoothGranted = context.hasBluetoothAccess()
                        contactsGranted = context.granted(Manifest.permission.READ_CONTACTS)
                        calendarGranted = context.granted(Manifest.permission.READ_CALENDAR)
                        cameraGranted = context.granted(Manifest.permission.CAMERA)
                        micGranted = context.granted(Manifest.permission.RECORD_AUDIO)
                        canNotify = Timers.canNotify(context)
                        returns++
                        ShizukuBridge.refresh()
                        controls = vm.controls.read()
                        vm.refreshAfterReturn()
                    }
                }
            }
        }
    }
    // Theme beim Öffnen der Einstellungen merken; wurde es gewechselt, spielt beim Schließen
    // das Intro mit dem neuen Wortlogo ("frohes fest", "ab auf die piste" …).
    val themeAtOpen = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(settingsOpen) {
        if (settingsOpen) {
            themeAtOpen[0] = accent.look
        } else if (themeAtOpen[0] != null && themeAtOpen[0] != accent.look) {
            themeAtOpen[0] = null
            launch { intro.play() }
        }
        settingsAnim.animateTo(if (settingsOpen) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 420f))
    }
    // Stufen-Vorschau: alles schließen und das Intro mit dem Wortlogo der Stufe zeigen.
    val showPreview: () -> Unit = {
        themeAtOpen[0] = null // sonst startet der Effekt oben das Intro ein zweites Mal
        settingsOpen = false
        appSheet.snapClosed()
        controlSheet.snapClosed()
        if (!intro.running) scope.launch { intro.play() }
    }
    // Saison-Theme durch Datum freigeschaltet → Hinweis.
    LaunchedEffect(vm) {
        vm.checkSeasonUnlocks()
        vm.newlyUnlocked.collect { season ->
            Toast.makeText(
                context,
                "Neues Theme freigeschaltet: ${season.set.name} – in den Einstellungen aktivieren",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    // Systemwerte frisch halten, solange Steuerung oder Einstellungen sichtbar sind.
    val controlsVisible by remember {
        derivedStateOf { controlSheet.progress > 0f || settingsOpen || window == WindowKind.WIFI || window == WindowKind.BLUETOOTH }
    }
    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) return@LaunchedEffect
        // delay() läuft auch bei unsichtbarem Fenster weiter – deshalb an den Lifecycle binden.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                controls = vm.controls.read()
                delay(1_000)
            }
        }
    }
    // Ansicht nach 6 s zurück zur Uhrzeit.
    LaunchedEffect(clockMode) {
        if (clockMode != ClockMode.TIME) {
            delay(6_000)
            clockMode = ClockMode.TIME
        }
    }
    // Rastpunkt-Haptik in der Mitte jeder Platten-Bewegung.
    LaunchedEffect(Unit) {
        snapshotFlow { (appSheet.progress > 0.5f) to (controlSheet.progress > 0.5f) }
            .distinctUntilChanged().drop(1)
            .collect { if (appSheet.isDragging || controlSheet.isDragging) Haptics.threshold(view) }
    }
    // Suche leeren, sobald der Stapel wirklich zu ist.
    LaunchedEffect(Unit) {
        snapshotFlow { appSheet.progress <= 0.001f && !appSheet.isOpen }.filter { it }.collect { query = "" }
    }
    // Lumens Statusleiste ersetzt die von Android; die lässt sich weiter vom oberen Rand hereinwischen.
    LaunchedEffect(activity, ownStatusBar) {
        val win = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(win, win.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (ownStatusBar) hide(WindowInsetsCompat.Type.statusBars())
            else show(WindowInsetsCompat.Type.statusBars())
        }
    }
    var darkStatusIcons by remember { mutableStateOf(true) }
    // Statusleisten-Icons passend zur Fläche darunter (dunkel auf Farbe, hell auf Nacht).
    LaunchedEffect(activity) {
        val win = activity?.window ?: return@LaunchedEffect
        snapshotFlow {
            val stackDark = appSheet.progress > 0.5f && darkStack
            val inSetup = (!setupDone || replaySetup) && !intro.running
            val lightStatus = when {
                inSetup -> !setupNight
                window != null -> true
                settingsAnim.value > 0.5f -> true
                controlSheet.progress > 0.5f -> true
                else -> !stackDark
            }
            val lightNav = when {
                inSetup -> true // unten liegt immer die farbige Textplatte
                window != null -> false
                controlSheet.progress > 0.5f -> false // auch über den Einstellungen
                settingsAnim.value > 0.5f -> !darkStack
                else -> !stackDark
            }
            lightStatus to lightNav
        }.distinctUntilChanged().collect { (status, nav) ->
            darkStatusIcons = status
            WindowCompat.getInsetsController(win, win.decorView).apply {
                isAppearanceLightStatusBars = status
                isAppearanceLightNavigationBars = nav
            }
        }
    }

    // ---------- Zurück ----------
    BackHandler(enabled = !appSheet.isOpen && !controlSheet.isOpen && !settingsOpen && menuTarget == null) { }
    PredictiveBackHandler(enabled = appSheet.isOpen && !settingsOpen && menuTarget == null) { progress ->
        try {
            progress.collect { e -> appSheet.dragTo(1f - e.progress * 0.25f) }
            appSheet.close()
        } catch (e: CancellationException) {
            appSheet.open()
            throw e
        }
    }
    BackHandler(enabled = controlSheet.isOpen && !settingsOpen && menuTarget == null) { controlSheet.close() }
    BackHandler(enabled = settingsOpen && menuTarget == null) { settingsOpen = false }
    BackHandler(enabled = menuTarget != null) { menuTarget = null }

    ApkInstallPrompt() // auch, wenn das LocalSend-Fenster inzwischen geschlossen ist

    // ---------- Oberfläche ----------
    CompositionLocalProvider(
        LocalIconCache provides vm.icons,
        LocalLineIcons provides lineIcons,
        LocalPalette provides palette,
        LocalAccent provides accent,
        LocalFormats provides formats,
        LocalOwnStatusBar provides ownStatusBar,
        LocalNotifiedApps provides notified,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(if (intro.running) Color.Black else accent.top)
                .topEdgePull(
                    topPull,
                    split = Feature.SPLIT_SWIPE in features,
                    covered = { window != null || settingsAnim.value > 0.001f },
                    // Nicht in der Einführung und über Menüs oder Vorhang.
                    enabled = {
                        setupDone && !replaySetup && !intro.running && curtain.value == 0f &&
                            menuTarget == null && gesturePick == null && !powerOpen && themePreview == null && !snowOpen
                    },
                )
                .graphicsLayer {
                    // Zurück in den Stapel oder ein Fenster: Dort ist die Uhr verdeckt, also kurz heranzoomen.
                    val s = if (appSheet.progress > 0.5f || window != null) 0.97f + 0.03f * arrival.band.value else 1f
                    scaleX = s; scaleY = s
                }
        ) {
            val navBottom = WindowInsets.navigationBars.getBottom(density)
            val peekPx = with(density) { PeekHeight.toPx() } + navBottom

            // --- Uhr-Bänder
            val gestureTarget = remember { arrayOfNulls<SheetState>(1) }
            val splitSwipe = Feature.SPLIT_SWIPE in features
            val downX = remember { floatArrayOf(0f) }
            val bandsSize = remember { intArrayOf(1, 1) }
            val pulled = remember { floatArrayOf(-1f) } // gezogene Strecke in px, -1 = gerade nicht
            val resting = {
                window == null && windowMotion.progress.value < 0.01f && !intro.running &&
                    appSheet.progress < 0.01f && controlSheet.progress < 0.01f
            }
            val startPull: (WindowKind, WindowEdge) -> Unit = { kind, edge ->
                openWindow(kind, null)
                windowMotion.edge = edge
                windowMotion.hostSize = IntSize(view.width, view.height)
                windowMotion.pulling = true
                pulled[0] = 0f
            }
            /** [delta] positiv = weiter auf */
            val pullBy: (Float) -> Unit = { delta ->
                pulled[0] = (pulled[0] + delta).coerceAtLeast(0f)
                val value = (pulled[0] / windowMotion.travel).coerceIn(0f, 1f)
                scope.launch { if (windowMotion.pulling) windowMotion.progress.snapTo(value) }
            }
            /** [velocity] positiv = in Richtung auf */
            val endPull: (Float) -> Unit = { velocity ->
                val open = WindowPull.opens(velocity / density.density, pulled[0] / windowMotion.travel)
                pulled[0] = -1f
                if (windowMotion.pulling) {
                    if (open && window != null) Haptics.threshold(view)
                    if (!open) window = null
                    windowMotion.pulling = false
                }
            }
            val currentGesture by rememberUpdatedState(performGesture)
            val gesturesOn = Feature.GESTURES in features
            fun used(gesture: Gesture) = gesturesOn && gestures[gesture]?.let { it.appKey != null || it.action != GestureAction.NONE } == true
            // Eine Seite folgt dem Finger. Apps und Aktionen wie das Licht kommen erst beim Loslassen.
            val pageOf: (Gesture) -> WindowKind? = { gesture ->
                gestures[gesture]?.takeIf { used(gesture) && it.appKey == null }?.action
                    ?.takeIf { it.feature == null || it.feature in features }?.page
            }
            // Nur wenn belegt: Sonst müsste jeder einfache Tipp erst auf einen möglichen zweiten warten.
            val doubleTap = used(Gesture.DOUBLE_TAP)
            val longPress = used(Gesture.LONG_PRESS)
            val swipeX = remember { floatArrayOf(0f) }
            val swipeLimit = with(density) { 60.dp.toPx() }
            ClockBands(
                now = now,
                battery = battery,
                accent = accent,
                mode = clockMode,
                intro = intro,
                arrival = arrival,
                bleed = { peekPx.toFloat() },
                doorOverlap = { with(density) { DoorRadius.toPx() } },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = with(density) { (peekPx).toDp() } - DoorRadius)
                    .graphicsLayer {
                        // Die Bänder kleben an der Tür: schiebt man sie hoch, wandern sie mit nach oben.
                        val a = appSheet.progress.coerceAtMost(1f)
                        val c = controlSheet.progress.coerceIn(0f, 1f)
                        translationY = -a * appSheet.travelPx + c * 60.dp.toPx()
                    }
                    .draggable(
                        orientation = Orientation.Horizontal,
                        enabled = used(Gesture.SWIPE_LEFT) || used(Gesture.SWIPE_RIGHT),
                        state = rememberDraggableState { delta ->
                            if (pulled[0] < 0f && swipeX[0] == 0f && delta != 0f && resting()) {
                                // Nach links gewischt kommt die Seite von rechts herein und umgekehrt.
                                if (delta < 0f) pageOf(Gesture.SWIPE_LEFT)?.let { startPull(it, WindowEdge.RIGHT) }
                                else pageOf(Gesture.SWIPE_RIGHT)?.let { startPull(it, WindowEdge.LEFT) }
                            }
                            if (pulled[0] >= 0f) pullBy(if (windowMotion.edge == WindowEdge.RIGHT) -delta else delta)
                            else swipeX[0] += delta
                        },
                        onDragStopped = { velocity ->
                            val gesture = if (swipeX[0] < 0f) Gesture.SWIPE_LEFT else Gesture.SWIPE_RIGHT
                            val distance = abs(swipeX[0])
                            swipeX[0] = 0f
                            if (pulled[0] >= 0f) endPull(if (windowMotion.edge == WindowEdge.RIGHT) -velocity else velocity)
                            else if (distance > swipeLimit && used(gesture)) {
                                Haptics.tick(view)
                                currentGesture(gesture)
                            }
                        },
                    )
                    .onSizeChanged { bandsSize[0] = it.width; bandsSize[1] = it.height }
                    .pointerInput(Unit) {
                        // Nur merken, wo der Finger aufsetzt. Verbraucht nichts.
                        awaitEachGesture {
                            downX[0] = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position.x
                        }
                    }
                    .pointerInput(doubleTap, longPress) {
                        detectTapGestures(
                            onDoubleTap = if (!doubleTap) null else ({
                                if (!intro.running) {
                                    Haptics.tick(view)
                                    currentGesture(Gesture.DOUBLE_TAP)
                                }
                            }),
                            onLongPress = if (!longPress) null else ({
                                if (!intro.running) {
                                    Haptics.longPress(view)
                                    currentGesture(Gesture.LONG_PRESS)
                                }
                            }),
                            onTap = {
                                if (intro.running) {
                                    scope.launch { intro.skip() }
                                } else {
                                    clockMode = ClockMode.entries[(clockMode.ordinal + 1) % ClockMode.entries.size]
                                    Haptics.tick(view)
                                }
                            },
                        )
                    }
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            val left = splitSwipe && downX[0] < bandsSize[0] / 2f
                            if (!topPull.pullingNotes && gestureTarget[0] == null && delta > 0f && left && resting()) {
                                topPull.beginNotes(IntSize(view.width, view.height))
                            }
                            if (topPull.pullingNotes) {
                                topPull.dragNotes(delta)
                            } else {
                                val target = gestureTarget[0]
                                    ?: (if (delta < 0f) appSheet else controlSheet).also { gestureTarget[0] = it }
                                target.dragBy(delta)
                            }
                        },
                        onDragStopped = { velocity ->
                            if (topPull.pullingNotes) topPull.endNotes(velocity)
                            gestureTarget[0]?.let { if (it.isDragging) it.settle(velocity) }
                            gestureTarget[0] = null
                        },
                    ),
            )

            // --- Saison-Deko (Schnee, Fledermäuse, Konfetti …) – nur sichtbar, solange die Bänder es sind
            // Ganz offene Einstellungen verdecken alles – dann auch hier nicht weiterschneien.
            val bandsVisible by remember { derivedStateOf { appSheet.progress < 0.95f && window == null && settingsAnim.value < 0.999f } }
            // Während des Intros ist die Deko noch unsichtbar – trotzdem jeden Frame neu zeichnen wäre Verschwendung.
            val snowHere = SnowPage.HOME in snowPages || (accent.effect != SeasonEffect.SNOW && accent.effect != SeasonEffect.SKI)
            if (bandsVisible && snowHere && setupDone && !replaySetup && !intro.running && accent.effect != SeasonEffect.NONE) {
                SeasonEffectLayer(
                    effect = accent.effect,
                    amount = accent.effectAmount,
                    skier = skier,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = with(density) { (peekPx).toDp() } - DoorRadius)
                        .graphicsLayer {
                            val a = appSheet.progress.coerceAtMost(1f)
                            translationY = -a * appSheet.travelPx + controlSheet.progress.coerceIn(0f, 1f) * 60.dp.toPx()
                            alpha = if (intro.running) intro.doorContent.value else 1f
                        },
                )
            }

            // --- Tür → App-Stapel
            // Die Tür bleibt Lime, während sie wächst; erst kurz vor oben wird sie zum Stapel
            // (dunkler Kopf, Platten steigen von unten nach) – wie in der Vorlage.
            val stackReveal: () -> Float = { ((appSheet.progress - 0.8f) / 0.17f).coerceIn(0f, 1f) }
            val showDoor by remember { derivedStateOf { appSheet.progress < 0.85f } }
            Box(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { appSheet.travelPx = (it.height - peekPx).coerceAtLeast(1f) }
                    .graphicsLayer {
                        val p = appSheet.progress.coerceAtMost(1f)
                        translationY = (1f - p) * (size.height - peekPx) +
                            (1f - intro.door.value) * peekPx +
                            (1f - arrival.door.value) * (1f - p) * peekPx * 0.6f +
                            controlSheet.progress.coerceIn(0f, 1f) * 60.dp.toPx()
                    }
                    .drawBehind {
                        val r = DoorRadius.toPx() * (1f - stackReveal())
                        drawRoundRect(lerp(accent.bottom, palette.bg, stackReveal()), cornerRadius = CornerRadius(r, r))
                    }
            ) {
                if (stackReady) StackScreen(
                    slabs = slabs,
                    recents = recents,
                    allApps = apps,
                    query = query,
                    onQueryChange = { query = it },
                    expanded = runCatching { Slab.valueOf(expandedName) }.getOrDefault(Slab.MACHEN),
                    onExpand = { expandedName = it.name },
                    weatherLabel = stackWeatherLabel,
                    onWeatherClick = onWeatherClick,
                    info = StackInfo(
                        now = now, battery = battery, network = network, media = media, alarm = alarm,
                        onAlarmClick = onAlarmClick,
                    ),
                    sheet = appSheet,
                    reveal = stackReveal,
                    onLaunch = launch,
                    onMenu = { menuTarget = it },
                    onOpenSettings = { settingsOpen = true },
                    builtIns = builtIns,
                    search = SearchActions(
                        contactsGranted = contactsGranted,
                        onContactsHint = if (contactsGranted) null else askContacts,
                        run = runCommand,
                        start = startSystem,
                        focusRequest = searchFocus,
                        calendarGranted = calendarGranted,
                        open = { target ->
                            jump.open(target, { openWindow(it, null) }, { settingsOpen = true }, startSystem, context::openAndroidSettings)
                        },
                    ),
                    modifier = Modifier.graphicsLayer {
                        alpha = stackReveal()
                        // Tritt zurück, während sich ein Fenster öffnet, und kommt beim Schließen wieder vor.
                        compositingStrategy = windowMotion.compositing
                        val s = 1f - 0.06f * windowMotion.fraction
                        scaleX = s
                        scaleY = s
                        // Einstellungen kommen von rechts → der Stapel weicht etwas nach links aus.
                        translationX = -0.12f * settingsAnim.value * size.width
                    },
                )
                if (showDoor) {
                    DoorSlab(
                        now = now,
                        weatherLabel = weatherLabel,
                        weatherCode = weather?.takeIf { weatherGranted }?.code,
                        network = network,
                        devices = if (Feature.BLUETOOTH_HOME in features) devices else emptyList(),
                        onBluetoothHint = if (Feature.BLUETOOTH_HOME in features && !bluetoothGranted && !bluetoothAsked) askBluetooth else null,
                        event = nextEvent?.let { e ->
                            (if (e.firstDay == date) "" else "Morgen ") +
                                formatTime(e.time.hour * 60 + e.time.minute, formats.is24h) + " · " + e.title
                        },
                        onEvent = {
                            if (Feature.CALENDAR in features) openWindow(WindowKind.CALENDAR, null)
                            else nextEvent?.let { startSystem(openEventIntent(it)) }
                        },
                        onWeatherClick = onWeatherClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(with(density) { peekPx.toDp() })
                            .graphicsLayer {
                                val fade = ((appSheet.progress - 0.45f) / 0.3f).coerceIn(0f, 1f)
                                alpha = intro.doorContent.value * (1f - fade)
                            }
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { appSheet.dragBy(it) },
                                onDragStopped = { appSheet.settle(it) },
                            )
                            .pointerInput(Unit) { detectTapGestures { appSheet.nudge() } },
                    )
                }
            }

            // Steuerung, Einstellungen und Fenster. Die Steuerung (von oben) liegt per zIndex darunter oder,
            // von der Oberkante über Fenster/Einstellungen gezogen (topPull.controlOver), darüber.
            Box(Modifier.fillMaxSize()) {
                ControlLayer(controlSheet, controlPull, Modifier.zIndex(if (topPull.controlOver) 1f else 0f)) { panelModifier ->
                    ControlPanel(
                        state = controls,
                        layout = tileLayout,
                        onLayout = { vm.setTiles(it.encode()) },
                        visible = { it.feature == null || it.feature in features },
                        busy = pendingTiles,
                        canArrange = Feature.TILES in features,
                        allVolumes = Feature.VOLUMES in features,
                        pull = controlPull,
                        editor = tileEditor,
                        scroll = controlScroll,
                        media = media,
                        notes = notes.size,
                        canPower = shizukuReady && Feature.POWER_MENU in features,
                        onTile = { tile, origin ->
                            when (tile) {
                                ControlTile.WIFI -> switchTile(tile, SystemAction.WIFI, !controls.wifi, vm.controls.wifiPanel())
                                ControlTile.DATA -> switchTile(tile, SystemAction.DATA, !controls.data, vm.controls.dataPanel())
                                ControlTile.AIRPLANE -> switchTile(tile, SystemAction.AIRPLANE, !controls.airplane, vm.controls.airplaneSettings())
                                // Bewusst ohne Ladezeichen
                                ControlTile.BLUETOOTH -> switch(SystemAction.BLUETOOTH, !controls.bluetooth, vm.controls.bluetoothSettings())
                                ControlTile.DARK -> switch(SystemAction.DARK, !controls.dark, vm.controls.displaySettings())
                                ControlTile.DND -> switch(SystemAction.DND, !controls.dnd, vm.controls.dndSettings())
                                ControlTile.MUTE -> { vm.controls.toggleMute(); controls = vm.controls.read() }
                                ControlTile.TORCH -> toggleTorch()
                                ControlTile.HOTSPOT -> scope.toggleHotspot(context) { ShizukuBridge.connect(context) }
                                else -> tile.window?.let { openWindow(it, origin) }
                            }
                        },
                        onDetails = { tile, origin ->
                            if (tile == ControlTile.BLUETOOTH) openWindow(WindowKind.BLUETOOTH, origin)
                            else if (tile == ControlTile.HOTSPOT) openWindow(WindowKind.HOTSPOT, origin)
                            else if (shizukuReady) openWindow(WindowKind.WIFI, origin) else startSystem(vm.controls.wifiPanel())
                        },
                        onNotes = { openWindow(WindowKind.NOTIFICATIONS, it) },
                        onPower = { powerOpen = true },
                        onBrightness = { v -> if (vm.controls.setBrightness(v)) controls = controls.copy(brightness = v) },
                        onBrightnessLocked = { startSystem(vm.controls.writeSettingsPermission()) },
                        onVolume = { v -> vm.controls.setVolume(v); controls = controls.copy(volume = v) },
                        onVolumeKind = { kind, v ->
                            if (vm.controls.setVolume(kind, v)) controls = controls.copy(volumes = controls.volumes + (kind to v))
                        },
                        onMediaClick = {
                            when (val m = media) {
                                is NowPlaying.Active -> m.toggle()
                                NowPlaying.NoAccess -> startSystem(vm.controls.notificationAccess())
                                NowPlaying.Idle -> Unit
                            }
                        },
                        modifier = panelModifier,
                    )
                }

                // --- Einstellungen (von rechts)
                val settingsVisible by remember { derivedStateOf { settingsAnim.value > 0.001f } }
                if (settingsVisible) {
                    DisposableEffect(Unit) { onDispose { jump.settingsPage = 0 } }
                    SettingsScreen(
                        startPage = jump.settingsPage,
                        accent = accent,
                        chosenTheme = chosenTheme,
                        onAccent = vm::setAccent,
                        darkStack = darkStack,
                        onDarkStack = vm::setDarkStack,
                        lineIcons = lineIcons,
                        onLineIcons = vm::setLineIcons,
                        snow = snow,
                        onSnow = vm::setSnow,
                        skier = skier,
                        onSkier = vm::setSkier,
                        onSnowPages = { snowOpen = true },
                        onPreviewTheme = { themePreview = it },
                        features = features,
                        onFeature = setFeature,
                        gestureLabel = { g ->
                            val target = gestures[g]
                            val key = target?.appKey
                            if (key != null) apps.firstOrNull { it.key == key }?.label ?: "Nicht verfügbar" else target?.action?.label.orEmpty()
                        },
                        onGesture = { gesturePick = it },
                        onHiddenApps = { AppLock.check(activity, "Versteckte Apps anzeigen") { openWindow(WindowKind.HIDDEN, null) } },
                        contactsGranted = contactsGranted,
                        onContacts = askContacts,
                        calendarGranted = calendarGranted,
                        onCalendar = askCalendar,
                        onSetup = {
                            themeAtOpen[0] = null // sonst startet beim Schließen der Einstellungen das Intro
                            settingsOpen = false
                            appSheet.snapClosed()
                            controlSheet.snapClosed()
                            replaySetup = true
                        },
                        holidayMode = holidayMode,
                        onHolidayMode = vm::setHolidayMode,
                        devMode = devMode,
                        onDevMode = vm::setDevMode,
                        stagePreview = stagePreview,
                        onStagePreview = vm::previewStage,
                        onShowPreview = showPreview,
                        controls = controls,
                        onBrightness = { v -> if (vm.controls.setBrightness(v)) controls = controls.copy(brightness = v) },
                        onBrightnessLocked = { startSystem(vm.controls.writeSettingsPermission()) },
                        onVolume = { v -> vm.controls.setVolume(v); controls = controls.copy(volume = v) },
                        weatherGranted = weatherGranted,
                        onWeather = onWeatherClick,
                        mediaGranted = mediaGranted,
                        shizuku = shizuku,
                        onShizuku = { ShizukuBridge.connect(context) },
                        ownStatusBar = ownStatusBar,
                        onOwnStatusBar = vm::setOwnStatusBar,
                        notifications = notificationsOn,
                        onNotifications = { on ->
                            vm.setNotifications(on)
                            if (on && !mediaGranted) startSystem(vm.controls.notificationAccess())
                        },
                        bluetoothGranted = bluetoothGranted,
                        onBluetooth = askBluetooth,
                        onMedia = { startSystem(vm.controls.notificationAccess()) },
                        onDefaultLauncher = { startSystem(vm.controls.homeSettings()) },
                        unlockedThemes = unlockedThemes,
                        onUnlockEarly = vm::unlockEarly,
                        formats = formats,
                        onFormats = vm::setFormats,
                        wallpaper = wallpaperPrefs,
                        onWallpaper = vm::setWallpaper,
                        wallpaperBusy = wallpaperBusy,
                        onApplyWallpaper = { applyWallpaper(accent, false) },
                        onClose = { settingsOpen = false },
                        modifier = Modifier.graphicsLayer { translationX = (1f - settingsAnim.value) * size.width },
                    )
                }

                // --- Launcher-Fenster
                // --- Schnee auf Flächen, die sonst keinen haben (Stapel, Steuerung, Einstellungen)
                val surface by remember {
                    derivedStateOf {
                        when {
                            window != null -> null
                            settingsAnim.value > 0.9f -> SnowPage.SETTINGS
                            controlSheet.progress > 0.9f -> SnowPage.CONTROL
                            appSheet.progress > 0.95f -> SnowPage.STACK
                            else -> null
                        }
                    }
                }
                if (surface != null && surface in snowPages && Winter.includes(accent)) {
                    SeasonEffectLayer(accent.effect, Modifier.fillMaxSize(), accent.effectAmount)
                }

                // Auch für die Mitteilungen über einem Fenster (TopEdgeLayers).
                val windowContent: @Composable (WindowKind) -> Unit = { kind ->
                    when (kind) {
                        WindowKind.PODCASTS -> PodcastWindow(podcastState, vm.podcasts, onClose = { window = null })
                        WindowKind.WIFI -> WifiWindow(
                            enabled = controls.wifi,
                            onToggle = { switch(SystemAction.WIFI, it, vm.controls.wifiPanel()) },
                            onSystem = { startSystem(vm.controls.wifiSettings()) },
                            onClose = { window = null },
                        )
                        WindowKind.BLUETOOTH -> BluetoothWindow(
                            enabled = controls.bluetooth,
                            granted = bluetoothGranted,
                            canControl = shizukuReady,
                            devices = devices,
                            onToggle = { switch(SystemAction.BLUETOOTH, it, vm.controls.bluetoothSettings()) },
                            onGrant = askBluetooth,
                            onSystem = { startSystem(vm.controls.bluetoothSettings()) },
                            onClose = { window = null },
                        )
                        WindowKind.NOTIFICATIONS -> NotificationsWindow(
                            enabled = notificationsOn,
                            granted = mediaGranted,
                            apps = apps,
                            notes = notes,
                            panel = LocalWindowPanel.current,
                            isLocked = { notifiedKey(it.packageName, it.user) in lockedPackages },
                            onOpen = { note ->
                                if (notifiedKey(note.packageName, note.user) in lockedPackages) {
                                    AppLock.check(activity, "Mitteilung öffnen") { Notes.open(context, note) }
                                } else {
                                    Notes.open(context, note)
                                }
                            },
                            onEnable = { vm.setNotifications(true) },
                            onGrant = { startSystem(vm.controls.notificationAccess()) },
                            onClose = LocalWindowClose.current,
                            onUnlock = { then -> AppLock.check(activity, "Mitteilung beantworten", then) },
                        )
                        WindowKind.NOTES -> NotesWindow(onClose = { window = null }, openId = jump.note, onOpened = { jump.note = null })
                        WindowKind.TIMER -> TimerWindow(startTimer, canNotify, onAllowNotify = askNotify, onClose = { window = null })
                        WindowKind.CALENDAR -> CalendarWindow(
                            granted = calendarGranted,
                            today = date,
                            onGrant = askCalendar,
                            onOpen = { startSystem(openEventIntent(it)) },
                            onNew = { startSystem(newEventIntent(it)) },
                            onClose = { window = null },
                        )
                        WindowKind.CALCULATOR -> CalculatorWindow(calculatorState, onClose = { window = null })
                        WindowKind.MONITOR -> MonitorWindow(battery.percent, battery.charging, onClose = { window = null })
                        WindowKind.TODAY -> TodayWindow(
                            today = date,
                            weather = weather?.takeIf { weatherGranted }?.let { stackWeatherLabel },
                            alarm = alarm,
                            calendarGranted = calendarGranted,
                            showTasks = Feature.TASKS in features,
                            showHabits = Feature.HABITS in features,
                            onEvent = { startSystem(openEventIntent(it)) },
                            onGrant = askCalendar,
                            onClose = { window = null },
                        )
                        WindowKind.TASKS -> TasksWindow(onClose = { window = null })
                        WindowKind.HABITS -> HabitsWindow(date, showActivity = Feature.ACTIVITY in features, onClose = { window = null })
                        WindowKind.ROUTINES -> {
                            // Name des aktuellen WLANs als Vorschlag im Editor; braucht ggf. Shizuku, darum einmal beim Öffnen.
                            val currentWifi by produceState<String?>(null) { value = Routines.currentWifiSsid() }
                            RoutinesWindow(
                                routines = Routines.routines.collectAsStateWithLifecycle().value,
                                results = Routines.results.collectAsStateWithLifecycle().value,
                                shizukuReady = shizukuReady, apps = apps, devices = devices, currentWifi = currentWifi,
                                onSave = Routines::save, onToggle = Routines::setEnabled, onDelete = Routines::delete, onTest = Routines::runNow,
                                onShizuku = { ShizukuBridge.connect(context) }, onClose = { window = null },
                                openId = jump.routine, onOpened = { jump.routine = null },
                            )
                        }
                        WindowKind.QR -> QrWindow(
                            granted = cameraGranted,
                            onGrant = { askPermission(Manifest.permission.CAMERA) { cameraGranted = it } },
                            onOpen = startSystem,
                            onClose = { window = null },
                        )
                        WindowKind.VOICE -> VoiceWindow(
                            granted = micGranted,
                            onGrant = { askPermission(Manifest.permission.RECORD_AUDIO) { micGranted = it } },
                            onClose = { window = null },
                        )
                        WindowKind.HIDDEN -> HiddenAppsWindow(
                            apps = allApps.filter { it.key in hiddenApps },
                            onLaunch = { launch(it, null) },
                            onUnhide = { vm.setHidden(it, false) },
                            onClose = { window = null },
                        )
                        WindowKind.HOTSPOT -> HotspotWindow(shizukuReady, onShizuku = { ShizukuBridge.connect(context) }, onClose = { window = null })
                        WindowKind.LOCALSEND -> LocalSendWindow(
                            state = localSendState,
                            onClose = { window = null },
                        )
                    }
                }
                // In den Fenstern schneit es nur zu Weihnachten; andere Saison-Deko bleibt auf der Uhr.
                val windowEffect = { kind: WindowKind? -> if (Winter.includes(accent) && kind.snowPage() in snowPages) accent.effect else SeasonEffect.NONE }
                WindowHost(window, windowMotion, onClose = { window = null }, windowEffect(window), accent.effectAmount, windowContent)
                TopEdgeLayers(topPull, controlSheet, windowEffect(WindowKind.NOTIFICATIONS), accent.effectAmount, windowContent)
            }

            GesturePicker(
                gesture = gesturePick,
                current = gesturePick?.let { gestures[it] },
                apps = apps,
                enabled = { it in features },
                onPick = { gesture, target -> vm.setGesture(gesture, target); gesturePick = null },
                onDismiss = { gesturePick = null },
            )

            if ((!setupDone || replaySetup) && !intro.running) {
                Onboarding(
                    chosen = chosenTheme,
                    onTheme = vm::setAccent,
                    covered = accent.id != chosenTheme.id,
                    access = listOf(
                        SetupStep("Standard-Launcher", "Damit die Home-Taste Lumen öffnet", context.isDefaultLauncher()) { startSystem(vm.controls.homeSettings()) },
                        SetupStep("Wetter", "Nutzt deinen ungefähren Standort", weatherGranted, onWeatherClick),
                        SetupStep("Mitteilungen & Musik", "Für Mitteilungen, Leuchtrand und Musik", mediaGranted && notificationsOn) {
                            vm.setNotifications(true)
                            if (!mediaGranted) startSystem(vm.controls.notificationAccess())
                        },
                        SetupStep("Bluetooth-Geräte", "Zeigt verbundene Geräte an", bluetoothGranted, askBluetooth),
                        SetupStep("Kalender", "Termine lesen, nichts ändern", calendarGranted, askCalendar),
                        SetupStep("Kontakte", "Nur für die Suche, bleibt auf dem Handy", contactsGranted, askContacts),
                        SetupStep("Benachrichtigungen", "Damit Timer klingeln können", canNotify, askNotify),
                    ),
                    shizuku = SetupStep(
                        "Shizuku",
                        when (shizuku) {
                            ShizukuState.NOT_INSTALLED -> "Noch nicht installiert"
                            ShizukuState.NOT_RUNNING -> "Öffnen und starten, dann zurück zu Lumen"
                            ShizukuState.NO_PERMISSION -> "Zugriff für Lumen erlauben"
                            ShizukuState.READY -> "Verbunden"
                        },
                        shizukuReady,
                    ) { ShizukuBridge.connect(context) },
                    features = features,
                    notesReady = notificationsOn && mediaGranted,
                    onFeature = setFeature,
                    battery = battery.fraction,
                    screen = LocalConfiguration.current.let { DpSize(it.screenWidthDp.dp, it.screenHeightDp.dp) },
                    onNight = { setupNight = it },
                    onFinish = {
                        replaySetup = false
                        vm.setSetupDone(true)
                    },
                )
            }

            val onClock by remember {
                derivedStateOf {
                    appSheet.progress < 0.5f && controlSheet.progress < 0.5f && settingsAnim.value < 0.5f && window == null
                }
            }
            val liveBar: @Composable (Modifier) -> Unit = { modifier ->
                if (Feature.LIVE_BAR in features && setupDone && !replaySetup) {
                    LiveBar(
                        transfer = localSendState.transfer,
                        media = media,
                        showTimers = Feature.TIMER in features,
                        // Auf der Uhr ist Platz. Sonst stehen Uhrzeit und Glocke daneben, und mittig sitzt die Kamera.
                        maxText = if (onClock) 110.dp else 52.dp,
                        onClick = { kind ->
                            when (kind) {
                                LiveKind.TIMER -> openWindow(WindowKind.TIMER, null)
                                LiveKind.TRANSFER -> openWindow(WindowKind.LOCALSEND, null)
                                LiveKind.MEDIA -> {
                                    window = null
                                    settingsOpen = false
                                    appSheet.close()
                                    controlSheet.open()
                                }
                            }
                        },
                        modifier = modifier,
                    )
                }
            }
            // Ohne Lumens Statusleiste erscheint die Live-Leiste nur auf der Uhr, dort verdeckt sie nichts.
            if (!ownStatusBar && onClock && !intro.running) {
                liveBar(Modifier.align(Alignment.TopEnd).topBarPadding().padding(end = 18.dp, top = 4.dp))
            }
            if (ownStatusBar) {
                StatusStrip(
                    time = if (onClock) null else formatTime(now.hour * 60 + now.minute, formats.is24h),
                    notes = notes.size,
                    battery = battery,
                    network = network,
                    bluetooth = devices.any { it.connected },
                    airplane = controls.airplane,
                    dark = darkStatusIcons,
                    modifier = Modifier.graphicsLayer { alpha = if (intro.running) intro.doorContent.value else 1f },
                    live = { liveBar(Modifier) },
                )
            }

            PowerMenu(open = powerOpen, onDismiss = { powerOpen = false }) { action ->
                powerOpen = false
                if (action == RESTART_LUMEN) restartLumen() else power(action)
            }

            AppMenu(
                target = menuTarget,
                currentSlab = vm::slabOf,
                onDismiss = { menuTarget = null },
                onMove = { app, slab -> vm.moveTo(app, slab); menuTarget = null },
                onInfo = { app -> menuTarget = null; vm.repository.openDetails(app) },
                onUninstall = { app -> menuTarget = null; vm.repository.uninstall(app) },
                canProtect = Feature.APP_PRIVACY in features,
                isLocked = { it.key in lockedApps },
                onLock = { app ->
                    menuTarget = null
                    if (app.key in lockedApps) AppLock.check(activity, "Sperre entfernen") { vm.setLocked(app, false) }
                    else protect { vm.setLocked(app, true) }
                },
                onHide = { app ->
                    menuTarget = null
                    protect {
                        vm.setHidden(app, true)
                        Toast.makeText(context, "Zu finden unter Einstellungen → Extras → Versteckte Apps", Toast.LENGTH_LONG).show()
                    }
                },
            )

            SnowPopup(snowOpen, snowPages, vm::setSnowPage, onDismiss = { snowOpen = false })
            val screenSize = LocalConfiguration.current.let { DpSize(it.screenWidthDp.dp, it.screenHeightDp.dp) }
            ThemePopup(
                theme = themePreview,
                current = when (themePreview?.id) {
                    null -> false
                    Seasons.christmas.set.id -> holidayMode == HolidayMode.ON
                    Seasons.ski.set.id -> holidayMode == HolidayMode.SKI
                    else -> themePreview?.id == chosenTheme.id
                },
                // Der Winter überdeckt das gewählte Theme. Dann entscheidet man, ob es ihn ablöst.
                covered = Winter.includes(accent) && themePreview?.let(Winter::includes) == false,
                screen = screenSize,
                onApply = { set, now ->
                    themePreview = null
                    if (now && !Winter.includes(set) && Winter.includes(accent)) vm.setHolidayMode(HolidayMode.OFF)
                    vm.setAccent(set)
                    // Alles zu, sonst liefe das Intro unsichtbar hinter dem App-Stapel.
                    if (now) {
                        vm.previewStage(null) // eine Vorschau aus dem Entwicklermodus würde das Theme verdecken
                        showPreview()
                    }
                },
                onDismiss = { themePreview = null },
            )
            GlowBorder(glowCount)
            ChargeOverlay(chargeCount, battery.fraction)

            // In der Einführung von oben, unten läge die Karte über "Weiter".
            val inSetup = !setupDone || replaySetup
            PowerKeyBanner(inSetup, Modifier.align(if (inSetup) Alignment.TopCenter else Alignment.BottomCenter))

            Curtain { curtain.value }
        }
    }
}

/** Seite in Lumen, die zu dieser Aktion gehört. null = keine Seite, z. B. Licht oder Sperren. */
private val GestureAction.page: WindowKind?
    get() = when (this) {
        GestureAction.NONE, GestureAction.LOCK, GestureAction.TORCH, GestureAction.SEARCH, GestureAction.CONTROL -> null
        GestureAction.NOTIFICATIONS -> WindowKind.NOTIFICATIONS
        GestureAction.TODAY -> WindowKind.TODAY
        GestureAction.TASKS -> WindowKind.TASKS
        GestureAction.LOCALSEND -> WindowKind.LOCALSEND
        GestureAction.HABITS -> WindowKind.HABITS
        GestureAction.QR -> WindowKind.QR
        GestureAction.VOICE -> WindowKind.VOICE
        GestureAction.PODCASTS -> WindowKind.PODCASTS
        GestureAction.ROUTINES -> WindowKind.ROUTINES
        GestureAction.MONITOR -> WindowKind.MONITOR
        GestureAction.NOTES -> WindowKind.NOTES
        GestureAction.TIMER -> WindowKind.TIMER
        GestureAction.CALENDAR -> WindowKind.CALENDAR
        GestureAction.CALCULATOR -> WindowKind.CALCULATOR
    }

private fun WindowKind?.snowPage(): SnowPage? = when (this) {
    null -> null
    WindowKind.PODCASTS -> SnowPage.PODCASTS
    WindowKind.LOCALSEND -> SnowPage.LOCALSEND
    WindowKind.WIFI, WindowKind.BLUETOOTH, WindowKind.HOTSPOT -> SnowPage.CONNECTIONS
    WindowKind.NOTIFICATIONS -> SnowPage.NOTIFICATIONS
    WindowKind.NOTES -> SnowPage.NOTES
    WindowKind.TASKS -> SnowPage.TASKS
    WindowKind.TIMER -> SnowPage.TIMER
    WindowKind.CALENDAR -> SnowPage.CALENDAR
    WindowKind.CALCULATOR -> SnowPage.CALCULATOR
    WindowKind.TODAY -> SnowPage.TODAY
    WindowKind.QR -> SnowPage.QR
    WindowKind.VOICE -> SnowPage.VOICE
    WindowKind.HABITS -> SnowPage.HABITS
    WindowKind.ROUTINES -> SnowPage.ROUTINES
    WindowKind.MONITOR, WindowKind.HIDDEN -> SnowPage.OTHER
}

/** Neue Oberfläche anfordern und den alten Prozess beenden: Android startet Lumen dafür frisch. */
private fun Context.restartLumen() {
    startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
    Runtime.getRuntime().exit(0)
}

private fun Context.isDefaultLauncher(): Boolean =
    packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName == packageName

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
