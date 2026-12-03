package app.lumen.launcher.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import app.lumen.launcher.shizuku.ShizukuBridge
import app.lumen.launcher.shizuku.ShizukuState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class HotspotState { OFF, TURNING_ON, ON, TURNING_OFF, FAILED, UNKNOWN }

enum class HotspotBand(val label: String) { GHZ_2("2,4 GHz"), GHZ_5("5 GHz"), GHZ_6("6 GHz") }

/** Einstellungen des Hotspots – bewusst ohne Passwort, das gibt es nur über [Hotspot.password]. */
data class HotspotInfo(
    val ssid: String?,
    val security: WifiSecurity,
    /** Leer = unbekannt bzw. Android wählt selbst. */
    val bands: Set<HotspotBand>,
    val hasPassword: Boolean,
)

enum class HotspotResult {
    OK,
    /** Shizuku fehlt, läuft nicht oder hat keinen Zugriff → ShizukuBridge.connect() anbieten. */
    NEEDS_SHIZUKU,
    /** Gerät oder Mobilfunkvertrag erlaubt keinen Hotspot (TETHER_ERROR_UNSUPPORTED/PROVISIONING_FAILED/ENTITLEMENT_UNKNOWN). */
    NOT_ALLOWED,
    FAILED,
}

/**
 * Hotspot mit Internetfreigabe über Shizuku (Umsetzung im Shizuku-Prozess: shizuku/HotspotActions.kt).
 * Der Zustand kommt von Android selbst (WIFI_AP_STATE_CHANGED) und stimmt deshalb auch, wenn der
 * Hotspot über die Schnelleinstellungen geschaltet wird.
 *
 * Das Passwort wird nur auf ausdrücklichen Wunsch geholt, nie protokolliert und nie gespeichert.
 */
object Hotspot {
    private const val ACTION_AP_STATE = "android.net.wifi.WIFI_AP_STATE_CHANGED" // WifiManager, @SystemApi
    private const val EXTRA_AP_STATE = "wifi_state"

    private val _state = MutableStateFlow(HotspotState.UNKNOWN)
    val state: StateFlow<HotspotState> = _state.asStateFlow()

    private val _info = MutableStateFlow<HotspotInfo?>(null)
    /** null = noch nicht gelesen (Shizuku nötig, siehe [refresh]). */
    val info: StateFlow<HotspotInfo?> = _info.asStateFlow()

    private var registered = false

    /** Meldet sich für Zustandswechsel an. Kostet nichts, solange niemand den Hotspot schaltet. */
    fun init(context: Context) {
        if (registered) return
        registered = true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                _state.value = stateOf(intent.getIntExtra(EXTRA_AP_STATE, -1))
            }
        }
        // Kommt aus system_server (Wifi-Modul), das erreicht auch einen nicht exportierten Empfänger.
        // Ältere Android-Versionen senden ihn "sticky" – dann ist der Zustand sofort da.
        ContextCompat.registerReceiver(
            context.applicationContext, receiver, IntentFilter(ACTION_AP_STATE), ContextCompat.RECEIVER_NOT_EXPORTED,
        )?.let { _state.value = stateOf(it.getIntExtra(EXTRA_AP_STATE, -1)) }
    }

    /** Liest Zustand und Einstellungen über Shizuku. @return false = Shizuku nicht bereit oder Fehler. */
    suspend fun refresh(): Boolean {
        val json = ShizukuBridge.call { it.hotspotInfo() } ?: return false
        return runCatching {
            val o = JSONObject(json)
            _state.value = stateOf(o.getInt("state"))
            _info.value = HotspotInfo(
                ssid = if (o.isNull("ssid")) null else o.getString("ssid"),
                security = securityOf(o.getString("security")),
                bands = bandsOf(o.optInt("band", 0)),
                hasPassword = o.getBoolean("hasPassword"),
            )
        }.isSuccess
    }

    suspend fun setEnabled(on: Boolean): HotspotResult {
        if (ShizukuBridge.state.value != ShizukuState.READY) return HotspotResult.NEEDS_SHIZUKU
        val code = ShizukuBridge.call { it.setHotspot(on) } ?: return HotspotResult.NEEDS_SHIZUKU
        DebugLog.log("HOTSPOT", "${if (on) "an" else "aus"}: Ergebnis $code")
        return resultOf(code)
    }

    /** Nur auf ausdrückliche Aktion des Nutzers aufrufen (Anzeigen/Teilen). Nicht zwischenspeichern. */
    suspend fun password(): String? = ShizukuBridge.call { it.hotspotPassword() }

    /** null = unverändert. Ungültiges lehnt schon [WifiCredentials] ab. @return true = gespeichert. */
    suspend fun configure(ssid: String? = null, password: String? = null): Boolean {
        if (ssid != null && !WifiCredentials.validSsid(ssid)) return false
        if (password != null && !WifiCredentials.validPassword(password)) return false
        val ok = ShizukuBridge.call { it.setHotspotConfig(ssid, password) } == true
        DebugLog.log("HOTSPOT", "Einstellungen geändert: $ok") // ohne Inhalt
        if (ok) refresh()
        return ok
    }

    /** Text für den QR-Code; [password] vorher mit [password] holen. null = nicht teilbar. */
    fun qrText(info: HotspotInfo, password: String?): String? =
        info.ssid?.let { wifiQrText(it, info.security, password) }

    internal fun stateOf(apState: Int) = when (apState) {
        10 -> HotspotState.TURNING_OFF // WIFI_AP_STATE_DISABLING
        11 -> HotspotState.OFF
        12 -> HotspotState.TURNING_ON
        13 -> HotspotState.ON
        14 -> HotspotState.FAILED
        else -> HotspotState.UNKNOWN
    }

    internal fun resultOf(code: Int) = when (code) {
        0 -> HotspotResult.OK
        3, 11, 13, 14 -> HotspotResult.NOT_ALLOWED // UNSUPPORTED, PROVISIONING_FAILED, ENTITLEMENT_UNKNOWN, NO_CHANGE_PERMISSION
        else -> HotspotResult.FAILED
    }

    internal fun securityOf(name: String) = when (name) {
        "open" -> WifiSecurity.OPEN
        "wpa2" -> WifiSecurity.WPA2
        "wpa3" -> WifiSecurity.WPA3
        "wpa3_transition" -> WifiSecurity.WPA3_TRANSITION
        "owe" -> WifiSecurity.OWE
        else -> WifiSecurity.OTHER
    }

    /** SoftApConfiguration.BAND_*: 1 = 2,4 GHz, 2 = 5 GHz, 4 = 6 GHz. */
    internal fun bandsOf(mask: Int): Set<HotspotBand> = buildSet {
        if (mask and 1 != 0) add(HotspotBand.GHZ_2)
        if (mask and 2 != 0) add(HotspotBand.GHZ_5)
        if (mask and 4 != 0) add(HotspotBand.GHZ_6)
    }
}
