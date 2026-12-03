package app.lumen.launcher.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.R
import app.lumen.launcher.data.DateOrder
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.FeatureGroup
import app.lumen.launcher.data.Formats
import app.lumen.launcher.data.Gesture
import app.lumen.launcher.data.HolidayMode
import app.lumen.launcher.data.TempUnit
import app.lumen.launcher.data.TimeFormat
import app.lumen.launcher.data.UnitSystem
import app.lumen.launcher.data.WallpaperPrefs
import app.lumen.launcher.data.WallpaperStyle
import app.lumen.launcher.data.WallpaperTarget
import app.lumen.launcher.shizuku.PowerKey
import app.lumen.launcher.shizuku.ShizukuState
import app.lumen.launcher.system.Banners
import app.lumen.launcher.system.ControlState
import app.lumen.launcher.ui.components.BusyBars
import app.lumen.launcher.ui.components.SegmentedToggle
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.SlabLoader
import app.lumen.launcher.ui.components.SlabSlider
import app.lumen.launcher.ui.components.busy
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.running
import app.lumen.launcher.ui.components.status
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.AccentSets
import app.lumen.launcher.ui.theme.ChristmasStage
import app.lumen.launcher.ui.theme.LocalPalette
import app.lumen.launcher.ui.theme.Season
import app.lumen.launcher.ui.theme.Seasons
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.theme.Winter
import app.lumen.launcher.ui.wallpaper.LumenWallpaper
import app.lumen.launcher.ui.windows.SlabButton
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Die Bereiche der Einstellungen – nebeneinander, per Kachel oder Wischen erreichbar. */
private enum class SettingsTab(val title: String, val icon: ImageVector) {
    THEMES("Themes", Icons.Rounded.Palette),
    WALLPAPER("Wallpaper", Icons.Rounded.Wallpaper),
    DISPLAY("Anzeige", Icons.Rounded.Tune),
    EXTRAS("Extras", Icons.Rounded.Extension),
    SYSTEM("System", Icons.Rounded.Settings),
}

@Composable
fun SettingsScreen(
    accent: AccentSet,
    chosenTheme: AccentSet,
    onAccent: (AccentSet) -> Unit,
    darkStack: Boolean,
    onDarkStack: (Boolean) -> Unit,
    lineIcons: Boolean,
    onLineIcons: (Boolean) -> Unit,
    snow: Boolean,
    onSnow: (Boolean) -> Unit,
    skier: Boolean,
    onSkier: (Boolean) -> Unit,
    onSnowPages: () -> Unit,
    onPreviewTheme: (AccentSet) -> Unit,
    features: Set<Feature>,
    onFeature: (Feature, Boolean) -> Unit,
    gestureLabel: (Gesture) -> String,
    onGesture: (Gesture) -> Unit,
    onHiddenApps: () -> Unit,
    contactsGranted: Boolean,
    onContacts: () -> Unit,
    calendarGranted: Boolean,
    onCalendar: () -> Unit,
    onSetup: () -> Unit,
    shizuku: ShizukuState,
    onShizuku: () -> Unit,
    ownStatusBar: Boolean,
    onOwnStatusBar: (Boolean) -> Unit,
    notifications: Boolean,
    onNotifications: (Boolean) -> Unit,
    bluetoothGranted: Boolean,
    onBluetooth: () -> Unit,
    holidayMode: HolidayMode,
    onHolidayMode: (HolidayMode) -> Unit,
    devMode: Boolean,
    onDevMode: (Boolean) -> Unit,
    stagePreview: ChristmasStage?,
    onStagePreview: (ChristmasStage?) -> Unit,
    onShowPreview: () -> Unit,
    controls: ControlState,
    onBrightness: (Float) -> Unit,
    onBrightnessLocked: () -> Unit,
    onVolume: (Float) -> Unit,
    weatherGranted: Boolean,
    onWeather: () -> Unit,
    mediaGranted: Boolean,
    onMedia: () -> Unit,
    onDefaultLauncher: () -> Unit,
    unlockedThemes: Set<String>,
    onUnlockEarly: (Season) -> Unit,
    formats: Formats,
    onFormats: (Formats) -> Unit,
    wallpaper: WallpaperPrefs,
    onWallpaper: (WallpaperPrefs) -> Unit,
    wallpaperBusy: Boolean,
    onApplyWallpaper: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Bereich, mit dem die Einstellungen aufgehen (Treffer aus der Suche). */
    startPage: Int = 0,
) {
    val palette = LocalPalette.current
    val ink = palette.onBg
    val soft = palette.onBgSoft
    val today = remember { LocalDate.now() }
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = startPage) { SettingsTab.entries.size }

    Column(modifier.fillMaxSize().background(palette.bg)) {
        // Creme-Kopf mit den Bereichen – bleibt beim Scrollen stehen.
        Column(
            Modifier
                .fillMaxWidth()
                .background(SlabColors.Cream)
                .topBarPadding()
                .padding(horizontal = 18.dp)
                .padding(top = 14.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .pressable(onClick = onClose, pressedScale = 0.9f)
                        .clip(CircleShape)
                        .border(2.dp, SlabColors.Black, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { SlabIcon(Icons.AutoMirrored.Rounded.ArrowBack, SlabColors.Black) }
                Spacer(Modifier.width(14.dp))
                BasicText(
                    stringResource(R.string.settings),
                    style = SlabType.Headline.copy(color = SlabColors.Black, fontSize = 30.sp, lineHeight = 34.sp),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsTab.entries.forEachIndexed { i, tab ->
                    TabTile(
                        tab = tab,
                        active = pager.targetPage == i,
                        activeColor = accent.bottom,
                        onClick = { scope.launch { pager.animateScrollToPage(i) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) { page ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
            ) {
                when (SettingsTab.entries[page]) {
                    SettingsTab.THEMES -> {
                        SectionLabel("Dein Theme", ink)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccentPreview(accent, Modifier.width(132.dp).height(190.dp))
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                BasicText(accent.name, style = SlabType.Title.copy(color = ink), maxLines = 1)
                                Spacer(Modifier.height(12.dp))
                                AccentSets.all.chunked(3).forEach { row ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(bottom = 8.dp),
                                    ) {
                                        row.forEach { set ->
                                            AccentSwatch(
                                                set, selected = set.id == chosenTheme.id, ring = ink,
                                                onClick = { onPreviewTheme(set) }, modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (accent.id != chosenTheme.id) {
                            BasicText(
                                "Solange der Winter aktiv ist, pausiert dein Theme „${chosenTheme.name}“.",
                                style = SlabType.Small.copy(color = soft),
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }

                        SectionLabel("Saison", ink)
                        WinterCard(holidayMode, onHolidayMode, accent, snow, onSnow, skier, onSkier, onSnowPages, onPreviewTheme, today, ink, soft)
                        Spacer(Modifier.height(14.dp))
                        Seasons.selectable.chunked(2).forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 10.dp),
                            ) {
                                row.forEach { season ->
                                    SeasonTile(
                                        season = season,
                                        unlocked = season.set.id in unlockedThemes,
                                        selected = season.set.id == chosenTheme.id,
                                        today = today,
                                        ink = ink,
                                        soft = soft,
                                        onSelect = { onPreviewTheme(season.set) },
                                        onUnlockEarly = { onUnlockEarly(season) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    SettingsTab.WALLPAPER -> {
                        SectionLabel("Motiv", ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            WallpaperStyle.entries.forEach { style ->
                                WallpaperPreview(
                                    accent = accent,
                                    style = style,
                                    selected = wallpaper.style == style,
                                    ring = ink,
                                    onClick = { onWallpaper(wallpaper.copy(style = style)) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        SectionLabel("Verwenden für", ink)
                        SegmentedToggle(
                            options = listOf("Sperre", "Beide", "Start"),
                            selected = wallpaper.target.ordinal,
                            onSelect = { onWallpaper(wallpaper.copy(target = WallpaperTarget.entries[it])) },
                            ink = ink,
                        )
                        Spacer(Modifier.height(10.dp))
                        SegmentedToggle(
                            options = listOf("Folgt dem Theme", "Manuell"),
                            selected = if (wallpaper.followTheme) 0 else 1,
                            onSelect = { onWallpaper(wallpaper.copy(followTheme = it == 0)) },
                            ink = ink,
                        )
                        Spacer(Modifier.height(14.dp))
                        if (wallpaperBusy) {
                            Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), contentAlignment = Alignment.Center) { SlabLoader() }
                        }
                        ActionButton(
                            text = if (wallpaperBusy) "Wird gesetzt …" else "Als Hintergrund setzen",
                            fill = accent.top,
                            ink = ink,
                            onClick = { if (!wallpaperBusy) onApplyWallpaper() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    SettingsTab.DISPLAY -> {
                        SectionLabel(stringResource(R.string.appearance), ink)
                        SideBySide(
                            left = {
                                LabeledRow("App-Stapel", ink) {
                                    SegmentedToggle(
                                        options = listOf(stringResource(R.string.dark_mode), stringResource(R.string.light_mode)),
                                        selected = if (darkStack) 0 else 1,
                                        onSelect = { onDarkStack(it == 0) },
                                        ink = ink,
                                    )
                                }
                            },
                            right = {
                                LabeledRow(stringResource(R.string.icons), ink) {
                                    SegmentedToggle(
                                        options = listOf(stringResource(R.string.icons_line), stringResource(R.string.icons_color)),
                                        selected = if (lineIcons) 0 else 1,
                                        onSelect = { onLineIcons(it == 0) },
                                        ink = ink,
                                    )
                                }
                            },
                        )
                        SlabSlider(
                            icon = Icons.Rounded.LightMode,
                            label = stringResource(R.string.brightness),
                            value = controls.brightness,
                            onValueChange = onBrightness,
                            ink = ink, onInk = palette.bg,
                            enabled = controls.canWriteSettings,
                            onDisabledClick = onBrightnessLocked,
                            trailing = if (controls.canWriteSettings) "${(controls.brightness * 100).toInt()}%" else stringResource(R.string.tap_to_allow),
                        )
                        Spacer(Modifier.height(10.dp))
                        SlabSlider(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            label = stringResource(R.string.volume),
                            value = controls.volume,
                            onValueChange = onVolume,
                            ink = ink, onInk = palette.bg,
                        )

                        SectionLabel("Formate", ink)
                        LabeledRow("Uhrzeit", ink) {
                            SegmentedToggle(
                                options = listOf("System", "24 h", "12 h"),
                                selected = formats.time.ordinal,
                                onSelect = { onFormats(formats.copy(time = TimeFormat.entries[it])) },
                                ink = ink,
                            )
                        }
                        LabeledRow("Datum", ink) {
                            SegmentedToggle(
                                options = listOf(
                                    formats.copy(dateOrder = DateOrder.DAY_FIRST).shortDate(today),
                                    formats.copy(dateOrder = DateOrder.MONTH_FIRST).shortDate(today),
                                ),
                                selected = formats.dateOrder.ordinal,
                                onSelect = { onFormats(formats.copy(dateOrder = DateOrder.entries[it])) },
                                ink = ink,
                            )
                        }
                        SideBySide(
                            left = {
                                LabeledRow("Temperatur", ink) {
                                    SegmentedToggle(
                                        options = listOf("°C", "°F"),
                                        selected = formats.temp.ordinal,
                                        onSelect = { onFormats(formats.copy(temp = TempUnit.entries[it])) },
                                        ink = ink,
                                    )
                                }
                            },
                            right = {
                                LabeledRow("Wind", ink) {
                                    SegmentedToggle(
                                        options = listOf("km/h", "mph"),
                                        selected = formats.units.ordinal,
                                        onSelect = { onFormats(formats.copy(units = UnitSystem.entries[it])) },
                                        ink = ink,
                                    )
                                }
                            },
                        )
                    }

                    SettingsTab.EXTRAS -> {
                        val powerKey by PowerKey.state.collectAsStateWithLifecycle()
                        LifecycleResumeEffect(Unit) {
                            PowerKey.verify()
                            onPauseOrDispose { }
                        }
                        val bannerAccess by Banners.access.collectAsStateWithLifecycle()
                        // Angezeigt wird, was wirklich gilt, nicht nur die gespeicherte Einstellung.
                        val isOn = { feature: Feature ->
                            when (feature) {
                                Feature.POWER_KEY -> powerKey.running
                                Feature.HIDE_BANNER -> feature in features && bannerAccess && notifications && mediaGranted
                                else -> feature in features
                            }
                        }
                        var open by rememberSaveable { mutableStateOf<FeatureGroup?>(null) }
                        Spacer(Modifier.height(20.dp))
                        FeatureGroup.entries.forEach { group ->
                            val list = Feature.entries.filter { it.group == group }
                            Fold(
                                group.icon, group.title, "${list.count(isOn)} von ${list.size} an",
                                open == group, { open = if (open == group) null else group }, accent.bottom, ink, soft,
                            ) {
                                list.forEach { feature ->
                                    val isKey = feature == Feature.POWER_KEY
                                    FeatureRow(
                                        feature, isOn(feature), accent.bottom, ink, soft,
                                        hint = if (isKey) powerKey.status() else feature.hint,
                                        busy = isKey && powerKey.busy,
                                    ) { onFeature(feature, it) }
                                    // Was man dort einstellen kann, steht direkt darunter.
                                    if (feature in features && feature == Feature.GESTURES) {
                                        Gesture.entries.forEach { LinkRow(it.label, gestureLabel(it), ink) { onGesture(it) } }
                                    }
                                    if (feature in features && feature == Feature.APP_PRIVACY) {
                                        LinkRow("Versteckte Apps", null, ink, onHiddenApps)
                                    }
                                }
                            }
                        }
                        DreamSettingsLink(ink, soft)
                        BasicText(
                            "Ausgeschaltete Funktionen verschwinden aus Lumen. Notizen und Einstellungen bleiben gespeichert.",
                            style = SlabType.Small.copy(color = soft),
                            modifier = Modifier.padding(top = 10.dp, start = 4.dp),
                        )
                    }

                    SettingsTab.SYSTEM -> {
                        var open by rememberSaveable { mutableStateOf<SystemSection?>(null) }
                        val toggle = { section: SystemSection -> open = if (open == section) null else section }
                        val granted = stringResource(R.string.granted)
                        val access = listOf(
                            Triple(stringResource(R.string.location_access), weatherGranted, onWeather),
                            Triple(stringResource(R.string.media_access), mediaGranted, onMedia),
                            Triple("Bluetooth-Geräte", bluetoothGranted, onBluetooth),
                            Triple("Kontakte für die Suche", contactsGranted, onContacts),
                            Triple("Kalender", calendarGranted, onCalendar),
                        )
                        Spacer(Modifier.height(20.dp))
                        LinkRow(stringResource(R.string.default_launcher), null, ink, onDefaultLauncher)

                        LicensesLink(ink)
                        Fold(
                            Icons.Rounded.Key, "Zugriffe", "${access.count { it.second }} von ${access.size} erlaubt",
                            open == SystemSection.ACCESS, { toggle(SystemSection.ACCESS) }, accent.bottom, ink, soft,
                        ) {
                            access.forEach { (title, ok, onClick) -> LinkRow(title, if (ok) granted else null, ink, onClick) }
                        }

                        Fold(
                            Icons.Rounded.Bolt, "Shizuku",
                            when (shizuku) {
                                ShizukuState.NOT_INSTALLED -> "Nicht installiert"
                                ShizukuState.NOT_RUNNING -> "Läuft nicht"
                                ShizukuState.NO_PERMISSION -> "Zugriff fehlt"
                                ShizukuState.READY -> "Verbunden"
                            },
                            open == SystemSection.SHIZUKU, { toggle(SystemSection.SHIZUKU) }, accent.bottom, ink, soft,
                        ) {
                            LinkRow(
                                when (shizuku) {
                                    ShizukuState.NOT_INSTALLED -> "Shizuku installieren"
                                    ShizukuState.NOT_RUNNING -> "Shizuku öffnen und starten"
                                    ShizukuState.NO_PERMISSION -> "Zugriff erlauben"
                                    ShizukuState.READY -> "Shizuku öffnen"
                                },
                                null, ink, onShizuku,
                            )
                            BasicText(
                                "Schaltet WLAN, Bluetooth, Daten, Dunkelmodus und mehr direkt in Lumen. Nach einem Neustart " +
                                    "musst du Shizuku meist neu starten. Ohne Shizuku öffnet Lumen die Android-Menüs.",
                                style = SlabType.Small.copy(color = soft),
                                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                            )
                        }

                        Fold(
                            Icons.Rounded.Layers, "Oberfläche", "Statusleiste und Mitteilungen",
                            open == SystemSection.SURFACE, { toggle(SystemSection.SURFACE) }, accent.bottom, ink, soft,
                        ) {
                            SideBySide(
                                left = {
                                    LabeledRow("Lumen-Statusleiste", ink) {
                                        SegmentedToggle(listOf("An", "Aus"), if (ownStatusBar) 0 else 1, { onOwnStatusBar(it == 0) }, ink)
                                    }
                                },
                                right = {
                                    LabeledRow("Mitteilungen", ink) {
                                        SegmentedToggle(listOf("An", "Aus"), if (notifications) 0 else 1, { onNotifications(it == 0) }, ink)
                                    }
                                },
                            )
                            Spacer(Modifier.height(12.dp))
                        }

                        Fold(
                            Icons.Rounded.Code, "Entwickler", if (devMode) "An" else "Aus",
                            open == SystemSection.DEVELOPER, { toggle(SystemSection.DEVELOPER) }, accent.bottom, ink, soft,
                        ) {
                            SegmentedToggle(
                                options = listOf("Aus", "An"),
                                selected = if (devMode) 1 else 0,
                                onSelect = { onDevMode(it == 1) },
                                ink = ink,
                            )
                            BasicText(
                                "Einführung wiederholen, Weihnachtsstufen ansehen und das Debug-Log teilen.",
                                style = SlabType.Small.copy(color = soft),
                                modifier = Modifier.padding(top = 10.dp, bottom = 12.dp, start = 4.dp),
                            )
                            if (devMode) {
                                LinkRow("Einführung wiederholen", null, ink, onSetup)
                                DebugLogLink(ink)
                                StagePreview(
                                    selected = stagePreview,
                                    onSelect = onStagePreview,
                                    onShow = onShowPreview,
                                    accent = accent,
                                    today = today,
                                    ink = ink,
                                    soft = soft,
                                )
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(32.dp))
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

/** Bereichs-Kachel wie in der Steuerung: aktiv = Tinte gefüllt, sonst Outline. */
@Composable
private fun TabTile(
    tab: SettingsTab,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val fill by animateColorAsState(
        if (active) SlabColors.Black else Color.Transparent, spring(stiffness = 900f), label = "tab",
    )
    val content = if (active) activeColor else SlabColors.Black
    Column(
        modifier
            .height(68.dp)
            .pressable(onClick = onClick)
            .clip(shape)
            .background(fill)
            .border(1.6.dp, SlabColors.Black, shape)
            .padding(horizontal = 7.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        SlabIcon(tab.icon, content, size = 22.dp)
        BasicText(
            tab.title,
            style = SlabType.SmallBold.copy(color = content, fontSize = 10.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Weihnachten, Skiurlaub und Schneefall in einem. Antippen zeigt erst die Vorschau. */
@Composable
private fun WinterCard(
    mode: HolidayMode,
    onMode: (HolidayMode) -> Unit,
    accent: AccentSet,
    snow: Boolean,
    onSnow: (Boolean) -> Unit,
    skier: Boolean,
    onSkier: (Boolean) -> Unit,
    onSnowPages: () -> Unit,
    onPreview: (AccentSet) -> Unit,
    today: LocalDate,
    ink: Color,
    soft: Color,
) {
    val stage = ChristmasStage.on(today)
    val active = Winter.includes(accent)
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(if (active) 2.5.dp else 1.2.dp, if (active) ink else ink.copy(alpha = 0.25f), shape)
            .padding(14.dp)
    ) {
        BasicText("Winter", style = SlabType.Title.copy(color = ink, fontSize = 19.sp))
        BasicText(
            when (mode) {
                HolidayMode.AUTO -> when {
                    stage != null -> "Heute: ${stage.label}. Ab dem 27. Dezember geht es auf die Piste, bis Ende Februar."
                    Winter.isSkiTime(today) -> "Skiurlaub bis Ende Februar, wenn du kein anderes Saison-Theme gewählt hast."
                    else -> "Startet am 1. Advent (${Seasons.christmas.unlockLabel(today)}), danach Skiurlaub bis Ende Februar."
                }
                HolidayMode.ON -> "Immer Weihnachten, in der Weihnachtszeit mit Stufen."
                HolidayMode.SKI -> "Immer Skiurlaub."
                HolidayMode.OFF -> "Ausgeschaltet. Dein eigenes Theme gilt."
            },
            style = SlabType.Small.copy(color = soft),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(stage?.set ?: Seasons.christmas.set, Seasons.ski.set).forEach { set ->
                val shown = accent.id == set.id
                val tile = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .weight(1f)
                        .pressable(onClick = { onPreview(set) }, pressedScale = 0.96f)
                        .clip(tile)
                        .border(if (shown) 2.5.dp else 1.2.dp, if (shown) ink else ink.copy(alpha = 0.25f), tile)
                        .padding(9.dp)
                ) {
                    MiniBands(set, Modifier.fillMaxWidth().height(58.dp))
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        if (set.id == Seasons.ski.set.id) set.name else Seasons.christmas.set.name,
                        style = SlabType.SmallBold.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SegmentedToggle(
            options = listOf("Auto", "Fest", "Ski", "Aus"),
            selected = mode.ordinal,
            onSelect = { onMode(HolidayMode.entries[it]) },
            ink = ink,
        )
        Spacer(Modifier.height(16.dp))
        LabeledRow("Schneefall", ink) {
            SegmentedToggle(listOf("An", "Aus"), if (snow) 0 else 1, { onSnow(it == 0) }, ink)
        }
        // Ohne Schneeflocken gibt es nichts einzustellen.
        if (snow) {
            SlabButton("Wo soll es schneien?", ink, onClick = onSnowPages)
            Spacer(Modifier.height(16.dp))
            // Nur auf dem Startscreen und nur beim Ski-Theme
            LabeledRow("Skifahrer beim Ski-Theme", ink) {
                SegmentedToggle(listOf("An", "Aus"), if (skier) 0 else 1, { onSkier(it == 0) }, ink)
            }
        }
    }
}

/** Nur im Entwicklermodus: jede Weihnachtsstufe sofort ansehen, ohne etwas zu speichern. */
@Composable
private fun StagePreview(
    selected: ChristmasStage?,
    onSelect: (ChristmasStage?) -> Unit,
    onShow: () -> Unit,
    accent: AccentSet,
    today: LocalDate,
    ink: Color,
    soft: Color,
) {
    val dateFormat = remember { DateTimeFormatter.ofPattern("d. MMM", Locale.GERMAN) }
    SectionLabel("Weihnachtsstufen", ink)
    ChristmasStage.entries.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 12.dp)) {
            row.forEach { stage ->
                Column(Modifier.weight(1f)) {
                    AccentSwatch(
                        stage.set, selected = stage == selected, ring = ink,
                        onClick = { onSelect(stage) }, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(stage.label, style = SlabType.SmallBold.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText("ab " + stage.start(today.year).format(dateFormat), style = SlabType.Small.copy(color = soft), maxLines = 1)
                }
            }
        }
    }
    if (selected == null) {
        BasicText(
            "Tippe auf eine Stufe. Deine Theme-Auswahl bleibt dabei unverändert.",
            style = SlabType.Small.copy(color = soft),
            modifier = Modifier.padding(start = 4.dp),
        )
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton("Ansehen", fill = accent.top, ink = ink, onClick = onShow, modifier = Modifier.weight(1f))
            ActionButton("Beenden", fill = null, ink = ink, onClick = { onSelect(null) }, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * Kachel eines Saison-Themes. Gesperrt: Schloss, "ab 27. Dez." und "Vorab freischalten".
 * Freigeschaltet: antippen zum Auswählen, Ring = ausgewählt.
 */
@Composable
private fun SeasonTile(
    season: Season,
    unlocked: Boolean,
    selected: Boolean,
    today: LocalDate,
    ink: Color,
    soft: Color,
    onSelect: () -> Unit,
    onUnlockEarly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val set = season.set
    Column(
        modifier
            .pressable(onClick = { if (unlocked) onSelect() }, pressedScale = if (unlocked) 0.97f else 1f)
            .clip(shape)
            .border(if (selected) 2.5.dp else 1.2.dp, if (selected) ink else ink.copy(alpha = 0.25f), shape)
            .padding(12.dp),
    ) {
        // Gesperrt = ausgegraut
        MiniBands(set, Modifier.fillMaxWidth().height(60.dp).graphicsLayer { alpha = if (unlocked) 1f else 0.35f })
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                set.name,
                style = SlabType.Title.copy(color = ink, fontSize = 16.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!unlocked) SlabIcon(Icons.Rounded.Lock, ink.copy(alpha = 0.6f), size = 15.dp)
            else if (selected) SlabIcon(Icons.Rounded.Check, ink, size = 18.dp)
        }
        Spacer(Modifier.height(2.dp))
        // Feste Zeilenzahl, damit Kacheln nebeneinander gleich hoch sind.
        BasicText(
            if (unlocked) season.tagline else season.unlockLabel(today),
            style = SlabType.Small.copy(color = soft),
            minLines = if (unlocked) 3 else 1,
            maxLines = if (unlocked) 3 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!unlocked) {
            BasicText(
                "Vorab freischalten",
                style = SlabType.SmallBold.copy(color = SlabColors.Black, fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .height(28.dp)
                    .pressable(onClick = onUnlockEarly, pressedScale = 0.92f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(set.top)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun MiniBands(set: AccentSet, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp))) {
        Box(Modifier.weight(1f).fillMaxWidth().background(set.top))
        Box(Modifier.weight(1f).fillMaxWidth().background(set.middle))
        Box(Modifier.weight(1f).fillMaxWidth().background(set.bottom))
    }
}

/** [fill] = null → nur Outline. */
@Composable
private fun ActionButton(text: String, fill: Color?, ink: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .pressable(onClick = onClick, pressedScale = 0.97f)
            .clip(shape)
            .background(fill ?: Color.Transparent)
            .border(1.6.dp, if (fill == null) ink else Color.Transparent, shape)
            .padding(vertical = 16.dp, horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = SlabType.Body.copy(color = if (fill == null) ink else SlabColors.Black, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun SideBySide(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { left() }
        Box(Modifier.weight(1f)) { right() }
    }
}

@Composable
private fun LabeledRow(title: String, ink: Color, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 12.dp)) {
        BasicText(title, style = SlabType.SmallBold.copy(color = ink.copy(alpha = 0.7f)), modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
        content()
    }
}

/** Kleine Vorschau eines Hintergrund-Motivs, gerendert wie das echte Bild (nur kleiner). */
@Composable
private fun WallpaperPreview(
    accent: AccentSet,
    style: WallpaperStyle,
    selected: Boolean,
    ring: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, accent, style) {
        value = withContext(Dispatchers.Default) { LumenWallpaper.render(context, accent, style, 240, 520) }
    }
    val shape = RoundedCornerShape(16.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(240f / 520f)
                .pressable(onClick = onClick, pressedScale = 0.95f)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) ring else ring.copy(alpha = 0.2f), shape)
                .padding(if (selected) 4.dp else 0.dp)
                .clip(RoundedCornerShape(if (selected) 12.dp else 16.dp))
                .background(SlabColors.Night)
        ) {
            image?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            when (style) {
                WallpaperStyle.BANDS -> "Bänder"
                WallpaperStyle.STACK -> "Stapel"
                WallpaperStyle.LOGO -> "Logo"
            },
            style = SlabType.SmallBold.copy(color = ring),
        )
    }
}

@Composable
private fun SectionLabel(text: String, ink: Color) {
    BasicText(
        text.uppercase(),
        style = SlabType.Label.copy(color = ink),
        modifier = Modifier.padding(top = 30.dp, bottom = 12.dp),
    )
}

/** Mini-Startbildschirm mit den drei Bändern des Sets. */
@Composable
private fun AccentPreview(set: AccentSet, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp))) {
        PreviewBand("13", set.top, Alignment.BottomStart, Modifier.weight(1f))
        PreviewBand("20", set.middle, Alignment.CenterEnd, Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(34.dp).background(set.bottom))
    }
}

@Composable
private fun PreviewBand(text: String, color: Color, align: Alignment, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().background(color).clipToBounds()) {
        val fontSize = with(LocalDensity.current) { (maxWidth * 0.46f).toSp() }
        val side = maxWidth * 0.06f
        BasicText(
            text,
            softWrap = false,
            style = SlabType.Giant.copy(
                fontSize = fontSize,
                lineHeight = fontSize * 0.78f,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            ),
            modifier = Modifier
                .align(align)
                .padding(horizontal = side, vertical = side),
        )
    }
}

@Composable
private fun AccentSwatch(set: AccentSet, selected: Boolean, ring: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .height(70.dp)
            .pressable(onClick = onClick, pressedScale = 0.94f)
            .border(if (selected) 2.5.dp else 0.dp, if (selected) ring else Color.Transparent, shape)
            .padding(if (selected) 4.dp else 0.dp)
            .clip(RoundedCornerShape(if (selected) 10.dp else 14.dp))
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().background(set.top))
        Box(Modifier.weight(1f).fillMaxWidth().background(set.middle))
        Box(Modifier.weight(1f).fillMaxWidth().background(set.bottom))
    }
}

private enum class SystemSection { ACCESS, SHIZUKU, SURFACE, DEVELOPER }

private val FeatureGroup.icon: ImageVector
    get() = when (this) {
        FeatureGroup.SEARCH -> Icons.Rounded.Search
        FeatureGroup.APPS -> Icons.Rounded.Widgets
        FeatureGroup.MEDIA -> Icons.Rounded.PlayArrow
        FeatureGroup.HOME -> Icons.Rounded.Home
        FeatureGroup.CONTROL -> Icons.Rounded.Tune
        FeatureGroup.MOTION -> Icons.Rounded.AutoAwesome
        FeatureGroup.SYSTEM -> Icons.Rounded.Shield
    }

/** Bereich zum Auf- und Zuklappen. [status] verrät schon im zugeklappten Zustand das Wichtigste. */
@Composable
private fun Fold(
    icon: ImageVector,
    title: String,
    status: String,
    open: Boolean,
    onToggle: () -> Unit,
    accent: Color,
    ink: Color,
    soft: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.65f, stiffness = 420f), label = "fold")
    val badge by animateColorAsState(if (open) accent else ink.copy(alpha = 0.1f), spring(stiffness = 500f), label = "badge")
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.padding(bottom = 10.dp).fillMaxWidth().clip(shape).border(1.6.dp, ink.copy(alpha = if (open) 1f else 0.35f), shape)) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressable(onClick = onToggle, pressedScale = 0.98f)
                .semantics { stateDescription = if (open) "Aufgeklappt" else "Zugeklappt" }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(badge), contentAlignment = Alignment.Center) {
                SlabIcon(icon, if (open) SlabColors.Black else ink, size = 24.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                BasicText(title, style = SlabType.Title.copy(color = ink, fontSize = 17.sp))
                BasicText(status, style = SlabType.Small.copy(color = soft))
            }
            SlabIcon(Icons.Rounded.KeyboardArrowDown, ink, Modifier.graphicsLayer { rotationZ = turn }, size = 26.dp)
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 380f)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = 500f)) + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp), content = content)
        }
    }
}

/** Ein Schalter je Funktion. Die ganze Zeile lässt sich antippen. */
@Composable
private fun FeatureRow(
    feature: Feature,
    on: Boolean,
    accent: Color,
    ink: Color,
    soft: Color,
    hint: String,
    busy: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val knob by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 700f), label = "switch")
    val track by animateColorAsState(if (on) accent else Color.Transparent, spring(stiffness = 700f), label = "track")
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = { onChange(!on) }, pressedScale = 0.98f)
            .semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off }
            .padding(start = 4.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(feature.title, style = SlabType.Body.copy(color = ink, fontWeight = FontWeight.Bold))
            BasicText(hint, style = SlabType.Small.copy(color = soft))
        }
        Spacer(Modifier.width(14.dp))
        // Nur solange etwas läuft, sonst gäbe es hier eine Daueranimation.
        if (busy) {
            BusyBars(ink)
            Spacer(Modifier.width(10.dp))
        }
        Box(
            Modifier
                .size(width = 50.dp, height = 30.dp)
                .clip(CircleShape)
                .background(track)
                .border(1.6.dp, ink, CircleShape)
                .padding(6.dp),
        ) {
            Box(
                Modifier
                    .size(18.dp)
                    .graphicsLayer { translationX = knob * 20.dp.toPx() }
                    .clip(CircleShape)
                    .background(if (on) SlabColors.Black else ink)
            )
        }
    }
}

@Composable
internal fun LinkRow(title: String, status: String?, ink: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.6.dp, ink, RoundedCornerShape(18.dp))
            .pressable(onClick = onClick, pressedScale = 0.98f)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(title, style = SlabType.Body.copy(color = ink), modifier = Modifier.weight(1f))
        if (status != null) {
            BasicText(status, style = SlabType.SmallBold.copy(color = ink.copy(alpha = 0.6f)))
        } else {
            SlabIcon(Icons.AutoMirrored.Rounded.ArrowForward, ink)
        }
    }
}
