package app.lumen.launcher.data

import android.content.Context
import android.provider.Settings
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Weihnachts-Theme: automatisch vom 1. Advent bis 26.12., immer an oder komplett aus. */
/** Winter: von selbst, immer Weihnachten, immer Skiurlaub oder aus. Der Name wird gespeichert. */
enum class HolidayMode { AUTO, ON, SKI, OFF }

class LauncherSettings(context: Context) {

    private val prefs = context.getSharedPreferences("lumen_settings", Context.MODE_PRIVATE)

    init {
        // Früher war Weihnachten zusätzlich als normales Theme wählbar. Heute entscheidet nur noch
        // der Modus – wer es so gewählt hatte, behält es mit "Immer".
        if (prefs.getString(KEY_ACCENT, null) == "christmas") {
            prefs.edit {
                remove(KEY_ACCENT)
                putString(KEY_HOLIDAY_MODE, HolidayMode.ON.name)
            }
        }
        // Ebenso der Skiurlaub, seit er mit Weihnachten zum Winter gehört.
        if (prefs.getString(KEY_ACCENT, null) == "ski") {
            prefs.edit {
                remove(KEY_ACCENT)
                putString(KEY_HOLIDAY_MODE, HolidayMode.SKI.name)
            }
        }
    }

    /** App-Key → vom Nutzer gewählte Platte. */
    private val _overrides = MutableStateFlow(readOverrides())
    val overrides: StateFlow<Map<String, Slab>> = _overrides.asStateFlow()

    private val _accent = MutableStateFlow(prefs.getString(KEY_ACCENT, null))
    val accent: StateFlow<String?> = _accent.asStateFlow()

    private val _darkStack = MutableStateFlow(prefs.getBoolean(KEY_DARK, true))
    val darkStack: StateFlow<Boolean> = _darkStack.asStateFlow()

    private val _lineIcons = MutableStateFlow(prefs.getBoolean(KEY_LINE_ICONS, true))
    val lineIcons: StateFlow<Boolean> = _lineIcons.asStateFlow()

    /** Gespeichert wird nur, was vom Standard abweicht. Neue Funktionen starten dadurch mit [Feature.default]. */
    private val _features = MutableStateFlow(
        run {
            val off = prefs.getStringSet(KEY_FEATURES_OFF, emptySet()).orEmpty()
            val on = prefs.getStringSet(KEY_FEATURES_ON, emptySet()).orEmpty()
            Feature.entries.filterTo(HashSet()) { if (it.default) it.name !in off else it.name in on } as Set<Feature>
        }
    )
    val features: StateFlow<Set<Feature>> = _features.asStateFlow()

    fun setFeature(feature: Feature, enabled: Boolean) {
        val next = if (enabled) _features.value + feature else _features.value - feature
        _features.value = next
        prefs.edit {
            putStringSet(KEY_FEATURES_OFF, Feature.entries.filter { it.default && it !in next }.mapTo(HashSet()) { it.name })
            putStringSet(KEY_FEATURES_ON, Feature.entries.filter { !it.default && it in next }.mapTo(HashSet()) { it.name })
        }
    }

    private val _gestures = MutableStateFlow(
        Gesture.entries.associateWith { GestureTarget.decode(prefs.getString(KEY_GESTURE + it.name, null), it.default) }
    )
    val gestures: StateFlow<Map<Gesture, GestureTarget>> = _gestures.asStateFlow()

    fun setGesture(gesture: Gesture, target: GestureTarget) {
        _gestures.value = _gestures.value + (gesture to target)
        prefs.edit { putString(KEY_GESTURE + gesture.name, target.encode()) }
    }

    /** Beim Ski-Theme fährt ab und zu jemand durchs Bild. Standard: aus. */
    private val _skier = MutableStateFlow(prefs.getBoolean(KEY_SKIER, false))
    val skier: StateFlow<Boolean> = _skier.asStateFlow()

    fun setSkier(on: Boolean) {
        _skier.value = on
        prefs.edit { putBoolean(KEY_SKIER, on) }
    }

    /** Gespeichert wird nur, was vom Standard abweicht. Neue Seiten starten dadurch mit [SnowPage.default]. */
    private val _snowPages = MutableStateFlow(
        prefs.getStringSet(KEY_SNOW_PAGES, emptySet()).orEmpty().let { changed ->
            SnowPage.entries.filterTo(HashSet()) { it.default != (it.name in changed) } as Set<SnowPage>
        }
    )
    val snowPages: StateFlow<Set<SnowPage>> = _snowPages.asStateFlow()

    fun setSnowPage(page: SnowPage, on: Boolean) {
        val next = if (on) _snowPages.value + page else _snowPages.value - page
        _snowPages.value = next
        prefs.edit { putStringSet(KEY_SNOW_PAGES, SnowPage.entries.filter { it.default != (it in next) }.mapTo(HashSet()) { it.name }) }
    }

    /** Anordnung der Steuerungs-Kacheln, siehe TileLayout. null = Standard. */
    private val _tiles = MutableStateFlow(prefs.getString(KEY_TILES, null))
    val tiles: StateFlow<String?> = _tiles.asStateFlow()

    fun setTiles(layout: String?) {
        _tiles.value = layout
        prefs.edit { putString(KEY_TILES, layout) }
    }

    private val _hiddenApps = MutableStateFlow(prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet())
    val hiddenApps: StateFlow<Set<String>> = _hiddenApps.asStateFlow()

    private val _lockedApps = MutableStateFlow(prefs.getStringSet(KEY_LOCKED, emptySet()).orEmpty().toSet())
    val lockedApps: StateFlow<Set<String>> = _lockedApps.asStateFlow()

    fun setHidden(key: String, hidden: Boolean) {
        _hiddenApps.value = if (hidden) _hiddenApps.value + key else _hiddenApps.value - key
        prefs.edit { putStringSet(KEY_HIDDEN, _hiddenApps.value) }
    }

    fun setLocked(key: String, locked: Boolean) {
        _lockedApps.value = if (locked) _lockedApps.value + key else _lockedApps.value - key
        prefs.edit { putStringSet(KEY_LOCKED, _lockedApps.value) }
    }

    private val _setupDone = MutableStateFlow(prefs.getBoolean(KEY_SETUP, false))
    val setupDone: StateFlow<Boolean> = _setupDone.asStateFlow()

    fun setSetupDone(done: Boolean) {
        _setupDone.value = done
        prefs.edit { putBoolean(KEY_SETUP, done) }
    }

    /** Lumens Statusleiste statt der von Android. Standard: an. */
    private val _ownStatusBar = MutableStateFlow(prefs.getBoolean(KEY_STATUS_BAR, true))
    val ownStatusBar: StateFlow<Boolean> = _ownStatusBar.asStateFlow()

    fun setOwnStatusBar(enabled: Boolean) {
        _ownStatusBar.value = enabled
        prefs.edit { putBoolean(KEY_STATUS_BAR, enabled) }
    }

    /** Mitteilungen in Lumen. Bewusst aus, bis der Nutzer sie einschaltet. */
    private val _notifications = MutableStateFlow(prefs.getBoolean(KEY_NOTIFICATIONS, false))
    val notifications: StateFlow<Boolean> = _notifications.asStateFlow()

    fun setNotifications(enabled: Boolean) {
        _notifications.value = enabled
        prefs.edit { putBoolean(KEY_NOTIFICATIONS, enabled) }
    }

    /** Der Bluetooth-Hinweis auf der Tür erscheint nur, bis einmal geantwortet wurde. */
    private val _bluetoothAsked = MutableStateFlow(prefs.getBoolean(KEY_BT_ASKED, false))
    val bluetoothAsked: StateFlow<Boolean> = _bluetoothAsked.asStateFlow()

    fun markBluetoothAsked() {
        _bluetoothAsked.value = true
        prefs.edit { putBoolean(KEY_BT_ASKED, true) }
    }

    /** Schneeflocken bei Weihnachten und Skiurlaub. Standard: an. */
    private val _snow = MutableStateFlow(prefs.getBoolean(KEY_SNOW, true))
    val snow: StateFlow<Boolean> = _snow.asStateFlow()

    fun setSnow(enabled: Boolean) {
        _snow.value = enabled
        prefs.edit { putBoolean(KEY_SNOW, enabled) }
    }

    private val _holidayMode = MutableStateFlow(
        runCatching { HolidayMode.valueOf(prefs.getString(KEY_HOLIDAY_MODE, "AUTO") ?: "AUTO") }
            .getOrDefault(HolidayMode.AUTO)
    )
    val holidayMode: StateFlow<HolidayMode> = _holidayMode.asStateFlow()

    /** Entwicklermodus des Launchers: Debug-Anzeigen im Player + Debug-Log. Standard: aus. */
    private val _devMode = MutableStateFlow(prefs.getBoolean(KEY_DEV_MODE, false))
    val devMode: StateFlow<Boolean> = _devMode.asStateFlow()

    fun setDevMode(enabled: Boolean) {
        _devMode.value = enabled
        prefs.edit { putBoolean(KEY_DEV_MODE, enabled) }
    }

    // ---------- Start-Intro ----------
    /** Zählt Android bei jedem Neustart des Geräts hoch – bleibt gleich, wenn nur der Prozess neu startet. */
    private val bootCount = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    }.getOrDefault(0)

    /** Intro nur einmal pro Geräte-Neustart; holt Android den Prozess nur zurück, ist die Uhr sofort da. */
    val introDue: Boolean get() = prefs.getInt(KEY_INTRO_BOOT, -1) != bootCount

    /** Das Intro beim nächsten Start noch einmal zeigen. */
    fun requestIntro() = prefs.edit { remove(KEY_INTRO_BOOT) }

    fun markIntroShown() = prefs.edit { putInt(KEY_INTRO_BOOT, bootCount) }

    // ---------- Formate ----------
    private val _formats = MutableStateFlow(
        Formats(
            time = enumPref(KEY_TIME, TimeFormat.SYSTEM),
            temp = enumPref(KEY_TEMP, TempUnit.CELSIUS),
            units = enumPref(KEY_UNITS, UnitSystem.METRIC),
            dateOrder = enumPref(KEY_DATE, DateOrder.DAY_FIRST),
        )
    )
    val formats: StateFlow<Formats> = _formats.asStateFlow()

    fun setFormats(f: Formats) {
        _formats.value = f
        prefs.edit {
            putString(KEY_TIME, f.time.name)
            putString(KEY_TEMP, f.temp.name)
            putString(KEY_UNITS, f.units.name)
            putString(KEY_DATE, f.dateOrder.name)
        }
    }

    // ---------- Hintergrundbild ----------
    private val _wallpaper = MutableStateFlow(
        WallpaperPrefs(
            style = enumPref(KEY_WP_STYLE, WallpaperStyle.BANDS),
            target = enumPref(KEY_WP_TARGET, WallpaperTarget.LOCK),
            followTheme = prefs.getBoolean(KEY_WP_FOLLOW, false),
        )
    )
    val wallpaper: StateFlow<WallpaperPrefs> = _wallpaper.asStateFlow()

    fun setWallpaper(w: WallpaperPrefs) {
        _wallpaper.value = w
        prefs.edit {
            putString(KEY_WP_STYLE, w.style.name)
            putString(KEY_WP_TARGET, w.target.name)
            putBoolean(KEY_WP_FOLLOW, w.followTheme)
        }
    }

    /** Theme, das "Hintergrund folgt dem Theme" zuletzt gesehen hat – erkennt auch Wechsel, während Lumen beendet war. */
    var wallpaperTheme: String?
        get() = prefs.getString(KEY_WP_THEME, null)
        set(id) = prefs.edit { putString(KEY_WP_THEME, id) }

    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E): E =
        prefs.getString(key, null)?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    /** Freigeschaltete Saison-Themes (per Datum erreicht oder vorab freigeschaltet) – bleiben freigeschaltet. */
    private val _unlockedThemes = MutableStateFlow(prefs.getStringSet(KEY_UNLOCKED, emptySet()).orEmpty().toSet())
    val unlockedThemes: StateFlow<Set<String>> = _unlockedThemes.asStateFlow()

    /** @return true, wenn das Theme neu freigeschaltet wurde. */
    fun unlockTheme(id: String): Boolean {
        if (id in _unlockedThemes.value) return false
        val next = _unlockedThemes.value + id
        _unlockedThemes.value = next
        prefs.edit { putStringSet(KEY_UNLOCKED, next) }
        return true
    }

    /** Platte → zuletzt daraus gestartete App (wird zur breiten, schwarzen Kachel). */
    private val _recents = MutableStateFlow(readRecents())
    val recents: StateFlow<Map<Slab, String>> = _recents.asStateFlow()

    fun recordLaunch(slab: Slab, appKey: String) {
        if (_recents.value[slab] == appKey) return
        val next = _recents.value + (slab to appKey)
        _recents.value = next
        prefs.edit { putString(KEY_RECENTS, next.entries.joinToString("\n") { "${it.key.name}\t${it.value}" }) }
    }

    private fun readRecents(): Map<Slab, String> =
        prefs.getString(KEY_RECENTS, null).orEmpty()
            .lineSequence()
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size != 2) return@mapNotNull null
                val slab = runCatching { Slab.valueOf(parts[0]) }.getOrNull() ?: return@mapNotNull null
                slab to parts[1]
            }
            .toMap()

    fun setSlab(appKey: String, slab: Slab) {
        val next = _overrides.value + (appKey to slab)
        _overrides.value = next
        prefs.edit { putString(KEY_OVERRIDES, next.entries.joinToString("\n") { "${it.key}\t${it.value.name}" }) }
    }

    fun setAccent(id: String) {
        _accent.value = id
        prefs.edit { putString(KEY_ACCENT, id) }
    }

    fun setDarkStack(dark: Boolean) {
        _darkStack.value = dark
        prefs.edit { putBoolean(KEY_DARK, dark) }
    }

    fun setLineIcons(line: Boolean) {
        _lineIcons.value = line
        prefs.edit { putBoolean(KEY_LINE_ICONS, line) }
    }

    fun setHolidayMode(mode: HolidayMode) {
        _holidayMode.value = mode
        prefs.edit { putString(KEY_HOLIDAY_MODE, mode.name) }
    }

    private fun readOverrides(): Map<String, Slab> =
        prefs.getString(KEY_OVERRIDES, null).orEmpty()
            .lineSequence()
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size != 2) return@mapNotNull null
                val slab = runCatching { Slab.valueOf(parts[1]) }.getOrNull() ?: return@mapNotNull null
                parts[0] to slab
            }
            .toMap()

    private companion object {
        const val KEY_OVERRIDES = "slab_overrides"
        const val KEY_RECENTS = "slab_recents"
        const val KEY_UNLOCKED = "unlocked_themes"
        const val KEY_TIME = "fmt_time"
        const val KEY_TEMP = "fmt_temp"
        const val KEY_UNITS = "fmt_units"
        const val KEY_DATE = "fmt_date"
        const val KEY_WP_STYLE = "wp_style"
        const val KEY_WP_TARGET = "wp_target"
        const val KEY_WP_FOLLOW = "wp_follow"
        const val KEY_WP_THEME = "wp_theme"
        const val KEY_ACCENT = "accent"
        const val KEY_DARK = "dark_stack"
        const val KEY_LINE_ICONS = "line_icons"
        const val KEY_SNOW = "snow"
        const val KEY_FEATURES_OFF = "features_off"
        const val KEY_FEATURES_ON = "features_on"
        const val KEY_GESTURE = "gesture_"
        const val KEY_SKIER = "skier"
        const val KEY_SNOW_PAGES = "snow_pages"
        const val KEY_TILES = "control_tiles"
        const val KEY_HIDDEN = "hidden_apps"
        const val KEY_LOCKED = "locked_apps"
        const val KEY_SETUP = "setup_done"
        const val KEY_STATUS_BAR = "own_status_bar"
        const val KEY_NOTIFICATIONS = "notifications"
        const val KEY_BT_ASKED = "bluetooth_asked"
        const val KEY_HOLIDAY_MODE = "holiday_mode"
        const val KEY_DEV_MODE = "dev_mode"
        const val KEY_INTRO_BOOT = "intro_boot"
    }
}
