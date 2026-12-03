package app.lumen.launcher.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.launcher.LumenApp
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.data.AppRepository
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.Formats
import app.lumen.launcher.data.Gesture
import app.lumen.launcher.data.GestureTarget
import app.lumen.launcher.data.HolidayMode
import app.lumen.launcher.data.IconCache
import app.lumen.launcher.data.Slab
import app.lumen.launcher.data.SnowPage
import app.lumen.launcher.data.WallpaperPrefs
import app.lumen.launcher.media.Playback
import app.lumen.launcher.podcast.PodcastRepository
import app.lumen.launcher.system.SystemControls
import app.lumen.launcher.system.Weather
import app.lumen.launcher.system.WeatherResult
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.AccentSets
import app.lumen.launcher.ui.theme.ChristmasStage
import app.lumen.launcher.ui.theme.Season
import app.lumen.launcher.ui.theme.Seasons
import app.lumen.launcher.ui.theme.Winter
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeEvent {
    /** Home gedrückt. [animate] = Launcher war schon sichtbar (sonst ohne Animation zurücksetzen). */
    data class HomePressed(val animate: Boolean) : HomeEvent
    data object LeftHome : HomeEvent
    data object ReturnedHome : HomeEvent
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val lumen = application as LumenApp
    val repository: AppRepository = lumen.repository
    val controls: SystemControls = lumen.controls
    private val settings = lumen.settings
    private val weatherRepo = lumen.weather

    val icons: IconCache get() = repository.icons
    val features: StateFlow<Set<Feature>> = settings.features
    val gestures: StateFlow<Map<Gesture, GestureTarget>> = settings.gestures
    val skier: StateFlow<Boolean> = settings.skier
    fun setSkier(on: Boolean) = settings.setSkier(on)
    val snowPages: StateFlow<Set<SnowPage>> = settings.snowPages
    fun setSnowPage(page: SnowPage, on: Boolean) = settings.setSnowPage(page, on)
    val tiles: StateFlow<String?> = settings.tiles
    fun setTiles(layout: String?) = settings.setTiles(layout)
    val setupDone: StateFlow<Boolean> = settings.setupDone

    /** Wirksam nur, solange die Funktion an ist. Gemerkt bleibt die Auswahl trotzdem. */
    private fun protectedKeys(keys: StateFlow<Set<String>>): StateFlow<Set<String>> {
        fun effective(all: Set<String>, on: Set<Feature>) = if (Feature.APP_PRIVACY in on) all else emptySet()
        return combine(keys, settings.features) { all, on -> effective(all, on) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, effective(keys.value, settings.features.value))
    }
    val hiddenApps: StateFlow<Set<String>> = protectedKeys(settings.hiddenApps)
    val lockedApps: StateFlow<Set<String>> = protectedKeys(settings.lockedApps)

    /** Alle Apps einschließlich der versteckten – nur für die geschützte Liste und Mitteilungen. */
    val allApps: StateFlow<List<AppEntry>> = repository.apps

    /** Ohne versteckte Apps. Alles Sichtbare (Platten, Suche, Auswahl) baut darauf auf. */
    val apps: StateFlow<List<AppEntry>> = combine(repository.apps, hiddenApps) { all, hidden ->
        if (hidden.isEmpty()) all else all.filterNot { it.key in hidden }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Apps nach Platte gruppiert (Nutzer-Zuordnung vor Automatik), alphabetisch innerhalb. */
    val slabs: StateFlow<Map<Slab, List<AppEntry>>> =
        combine(apps, settings.overrides) { apps, overrides ->
            apps.groupBy { overrides[it.key] ?: it.defaultSlab }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Kommt von der sichtbaren Uhr ([onDateChanged]) – so tickt im Hintergrund nichts weiter. */
    private val today = MutableStateFlow(LocalDate.now())
    fun onDateChanged(date: LocalDate) { today.value = date }

    /** Vom Nutzer gewähltes Theme – auch dann, wenn Weihnachten es gerade überdeckt. */
    val chosenTheme: StateFlow<AccentSet> = settings.accent.map { AccentSets.byId(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AccentSets.byId(settings.accent.value))

    // Startwert = endgültiges Theme. Sonst kann beim Prozessstart kurz das normale Theme aufblitzen,
    // und "Hintergrund folgt dem Theme" hielte das für einen Wechsel und setzte das Bild neu.
    /** Das echte Theme ohne Vorschau. Nur daran richtet sich "Hintergrund folgt dem Theme". */
    val realAccent: StateFlow<AccentSet> =
        combine(settings.accent, settings.holidayMode, today, settings.snow) { id, mode, date, snow ->
            resolveAccent(id, mode, date).withSnow(snow)
        }.stateIn(
            viewModelScope, SharingStarted.Eagerly,
            resolveAccent(settings.accent.value, settings.holidayMode.value, today.value).withSnow(settings.snow.value),
        )

    private fun AccentSet.withSnow(enabled: Boolean) = if (enabled) this else withoutSnow()

    private fun resolveAccent(id: String?, mode: HolidayMode, date: LocalDate): AccentSet = Winter.resolve(mode, date, AccentSets.byId(id))

    /** Entwicklermodus: Stufe ansehen, ohne etwas zu speichern – endet spätestens mit dem Prozess. */
    private val _stagePreview = MutableStateFlow<ChristmasStage?>(null)
    val stagePreview: StateFlow<ChristmasStage?> = _stagePreview.asStateFlow()
    fun previewStage(stage: ChristmasStage?) { _stagePreview.value = stage }

    /** Das sichtbare Theme: die Vorschau, falls eine läuft, sonst das echte. */
    val accent: StateFlow<AccentSet> = combine(realAccent, _stagePreview, settings.snow) { real, preview, snow ->
        preview?.set?.withSnow(snow) ?: real
    }.stateIn(viewModelScope, SharingStarted.Eagerly, realAccent.value)

    val darkStack: StateFlow<Boolean> = settings.darkStack
    val lineIcons: StateFlow<Boolean> = settings.lineIcons
    val snow: StateFlow<Boolean> = settings.snow
    val ownStatusBar: StateFlow<Boolean> = settings.ownStatusBar
    val notifications: StateFlow<Boolean> = settings.notifications
    val bluetoothAsked: StateFlow<Boolean> = settings.bluetoothAsked
    val devMode: StateFlow<Boolean> = settings.devMode
    val holidayMode: StateFlow<HolidayMode> = settings.holidayMode
    val weather: StateFlow<Weather?> = weatherRepo.weather

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    // ---------- Saison-Themes ----------
    val unlockedThemes: StateFlow<Set<String>> = settings.unlockedThemes

    private val _newlyUnlocked = MutableSharedFlow<Season>(extraBufferCapacity = 4)
    /** Meldet Themes, die gerade durch ihr Datum freigeschaltet wurden (für einen Hinweis). */
    val newlyUnlocked: SharedFlow<Season> = _newlyUnlocked.asSharedFlow()

    /** Prüft das Datum – z. B. ab 27. Dezember wird Skiurlaub freigeschaltet. */
    fun checkSeasonUnlocks(today: LocalDate = LocalDate.now()) {
        Seasons.selectable.forEach { season ->
            if (season.reached(today) && settings.unlockTheme(season.set.id)) _newlyUnlocked.tryEmit(season)
        }
    }

    /** Vorab freischalten (Einstellungen) und gleich aktivieren. */
    fun unlockEarly(season: Season) {
        settings.unlockTheme(season.set.id)
        settings.setAccent(season.set.id)
    }

    // ---------- Formate & Hintergrundbild ----------
    val formats: StateFlow<Formats> = settings.formats
    val wallpaper: StateFlow<WallpaperPrefs> = settings.wallpaper
    fun setFormats(f: Formats) = settings.setFormats(f)
    fun setWallpaper(w: WallpaperPrefs) = settings.setWallpaper(w)

    /** Merkt sich das Theme dauerhaft. @return true, wenn es seit dem letzten Aufruf gewechselt hat. */
    fun wallpaperThemeChanged(look: String): Boolean {
        val last = settings.wallpaperTheme
        if (last == look) return false
        settings.wallpaperTheme = look
        return last != null
    }

    // ---------- Podcasts ----------
    val podcasts: PodcastRepository get() = lumen.podcasts

    // ---------- Start-Intro ----------
    val introDue: Boolean get() = settings.introDue
    fun onIntroShown() = settings.markIntroShown()
    fun requestIntro() = settings.requestIntro()

    init {
        // System-Cover (auch auf dem Sperrbildschirm) folgt dem aktiven Theme.
        viewModelScope.launch { accent.collect { Playback.setCoverAccent(it) } }
        // Schon beim ersten Start freischalten, ohne Hinweis (sonst käme beim Erststart eine Flut).
        Seasons.selectable.forEach { if (it.reached(LocalDate.now())) settings.unlockTheme(it.set.id) }
    }

    fun onHomePressed(animate: Boolean) { _events.tryEmit(HomeEvent.HomePressed(animate)) }
    fun onLeftHome() { _events.tryEmit(HomeEvent.LeftHome) }
    fun onReturnedHome() { _events.tryEmit(HomeEvent.ReturnedHome) }

    /** Nicht dringend, läuft erst nach der Rückkehr-Animation. */
    fun refreshAfterReturn() {
        refreshWeather()
        checkSeasonUnlocks()
    }

    val recents: StateFlow<Map<Slab, String>> = settings.recents

    fun recordLaunch(app: AppEntry) = settings.recordLaunch(slabOf(app), app.key)

    fun slabOf(app: AppEntry): Slab = settings.overrides.value[app.key] ?: app.defaultSlab
    fun moveTo(app: AppEntry, slab: Slab) = settings.setSlab(app.key, slab)
    /** Weihnachten und Skiurlaub sind keine normalen Themes, sondern ein Modus des Winters. */
    fun setAccent(set: AccentSet) = when (set.id) {
        Seasons.christmas.set.id -> settings.setHolidayMode(HolidayMode.ON)
        Seasons.ski.set.id -> settings.setHolidayMode(HolidayMode.SKI)
        else -> settings.setAccent(set.id)
    }
    fun setDarkStack(dark: Boolean) = settings.setDarkStack(dark)
    fun setLineIcons(line: Boolean) = settings.setLineIcons(line)
    fun setSnow(enabled: Boolean) = settings.setSnow(enabled)
    fun setFeature(feature: Feature, enabled: Boolean) = settings.setFeature(feature, enabled)
    fun setGesture(gesture: Gesture, target: GestureTarget) = settings.setGesture(gesture, target)
    fun setHidden(app: AppEntry, hidden: Boolean) = settings.setHidden(app.key, hidden)
    fun setLocked(app: AppEntry, locked: Boolean) = settings.setLocked(app.key, locked)
    fun setSetupDone(done: Boolean) = settings.setSetupDone(done)
    fun setOwnStatusBar(enabled: Boolean) = settings.setOwnStatusBar(enabled)
    fun setNotifications(enabled: Boolean) = settings.setNotifications(enabled)
    fun markBluetoothAsked() = settings.markBluetoothAsked()
    fun setHolidayMode(mode: HolidayMode) = settings.setHolidayMode(mode)
    fun setDevMode(enabled: Boolean) {
        settings.setDevMode(enabled)
        if (!enabled) previewStage(null)
    }

    fun weatherGranted(): Boolean = weatherRepo.hasPermission()
    /** Stilles Aktualisieren im Hintergrund (Start, Rückkehr zum Home). */
    fun refreshWeather(force: Boolean = false) {
        viewModelScope.launch { weatherRepo.refresh(force) }
    }

    /** Vom Nutzer ausgelöst: Ergebnis wird zurückgegeben, damit die UI Rückmeldung geben kann. */
    suspend fun loadWeather(): WeatherResult = weatherRepo.refresh(force = true)
}
