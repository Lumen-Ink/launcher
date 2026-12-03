package app.lumen.launcher.shizuku

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Process
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Läuft in einem eigenen Prozess, den Shizuku mit Shell-Rechten startet, und ist nur für Lumen
 * erreichbar. Argumente gehen einzeln an feste Programme, nie durch eine Shell: Ein WLAN-Name
 * kann also keinen Befehl einschleusen.
 */
@Keep
class SystemActionsService @Keep constructor(private val context: Context) : ISystemActions.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun toggle(what: Int, on: Boolean): Boolean {
        val enable = if (on) "enable" else "disable"
        return when (what) {
            SystemAction.WIFI -> run("cmd", "wifi", "set-wifi-enabled", "${enable}d").ok
            // Ältere Android-Versionen kennen nur den zweiten Befehl.
            SystemAction.BLUETOOTH -> run("cmd", "bluetooth_manager", enable).ok || run("svc", "bluetooth", enable).ok
            SystemAction.DATA -> run("svc", "data", enable).ok
            SystemAction.AIRPLANE -> run("cmd", "connectivity", "airplane-mode", enable).ok
            SystemAction.DARK -> run("cmd", "uimode", "night", if (on) "yes" else "no").ok
            SystemAction.DND -> run("cmd", "notification", "set_dnd", if (on) "priority" else "off").ok
            SystemAction.HOTSPOT -> hotspot.setEnabled(on) == 0
            else -> false
        }
    }

    // ---------- Hotspot (siehe HotspotActions) ----------

    private val hotspot by lazy { HotspotActions { shell } }

    override fun hotspotInfo(): String? = hotspot.info()
    override fun hotspotPassword(): String? = hotspot.password()
    override fun setHotspot(on: Boolean): Int = hotspot.setEnabled(on)
    override fun setHotspotConfig(ssid: String?, password: String?): Boolean = hotspot.configure(ssid, password)

    override fun power(what: Int): Boolean = when (what) {
        SystemAction.LOCK -> run("input", "keyevent", "223").ok // KEYCODE_SLEEP: nur aus, nie wieder an
        SystemAction.REBOOT -> run("svc", "power", "reboot").ok
        SystemAction.SHUTDOWN -> run("svc", "power", "shutdown").ok
        else -> false
    }

    override fun grantSettings(): Boolean =
        run("pm", "grant", context.packageName, "android.permission.WRITE_SECURE_SETTINGS").ok

    // ---------- WLAN ----------

    private class Saved(val id: Int, val ssid: String)

    private fun currentSsid(): String? =
        Regex("Wifi is connected to \"(.*)\"").find(run("cmd", "wifi", "status").out)?.groupValues?.get(1)

    private fun savedNetworks(): List<Saved> = run("cmd", "wifi", "list-networks").out.lineSequence()
        .mapNotNull { SAVED_LINE.find(it) }
        .mapNotNull { m -> m.groupValues[1].toIntOrNull()?.let { Saved(it, m.groupValues[2]) } }
        .toList()

    /** @param fresh false = sofort die letzten Ergebnisse von Android, ohne neue Suche. */
    override fun scanWifi(fresh: Boolean): String {
        if (fresh) {
            run("cmd", "wifi", "start-scan")
            Thread.sleep(2_500)
        }
        val saved = savedNetworks()
        val best = LinkedHashMap<String, JSONObject>()
        run("cmd", "wifi", "list-scan-results").out.lineSequence().mapNotNull { SCAN_LINE.find(it) }.forEach { m ->
            val ssid = m.groupValues[2].trim()
            val level = m.groupValues[1].toIntOrNull() ?: return@forEach
            if (ssid.isEmpty() || (best[ssid]?.getInt("level") ?: Int.MIN_VALUE) >= level) return@forEach
            best[ssid] = JSONObject()
                .put("ssid", ssid)
                .put("level", level)
                .put("security", security(m.groupValues[3]))
                .put("savedId", saved.firstOrNull { it.ssid == ssid }?.id ?: -1)
        }
        return JSONObject().put("current", currentSsid() ?: JSONObject.NULL).put("networks", JSONArray(best.values)).toString()
    }

    /** "other" = geht nur über Android, z. B. Firmennetze mit Benutzerkonto. */
    private fun security(flags: String) = when {
        "EAP" in flags || "WEP" in flags || "WAPI" in flags -> "other"
        "PSK" in flags -> "wpa2"
        "SAE" in flags -> "wpa3"
        "OWE" in flags -> "owe"
        else -> "open"
    }

    private fun waitForWifi(ssid: String): Boolean {
        repeat(45) {
            Thread.sleep(300) // kurz, damit Lumen die fertige Verbindung sofort bemerkt
            if (currentSsid() == ssid) return true
        }
        return false
    }

    /** Über WifiManager statt Befehlszeile: So braucht ein gespeichertes Netz kein Passwort. */
    @SuppressLint("DiscouragedPrivateApi")
    @Suppress("DEPRECATION")
    override fun connectSavedWifi(networkId: Int): Boolean {
        val target = savedNetworks().firstOrNull { it.id == networkId } ?: return false
        val started = runCatching {
            val shell = shellContext()
            val wifi = shell.baseContext.getSystemService(WifiManager::class.java)
            WifiManager::class.java.getDeclaredField("mContext").apply { isAccessible = true }.set(wifi, shell)
            wifi.enableNetwork(networkId, true)
        }.getOrDefault(false)
        return started && waitForWifi(target.ssid)
    }

    override fun connectNewWifi(ssid: String, security: String, password: String?): Boolean {
        if (ssid.isEmpty() || ssid.toByteArray().size > 32) return false
        val before = savedNetworks()
        if (before.any { it.ssid == ssid }) return false // Gespeichertes nie überschreiben
        val command = when (security) {
            "open", "owe" -> arrayOf("cmd", "wifi", "connect-network", ssid, security)
            "wpa2", "wpa3" -> {
                if (password == null || password.length !in 8..63) return false
                arrayOf("cmd", "wifi", "connect-network", ssid, security, password)
            }
            else -> return false
        }
        if (run(*command).ok && waitForWifi(ssid)) return true
        // Android merkt sich das Netz auch mit falschem Passwort. Nur den eben angelegten Eintrag entfernen.
        val known = before.map { it.id }.toSet()
        savedNetworks().filter { it.ssid == ssid && it.id !in known }.map { it.id }.distinct()
            .forEach { run("cmd", "wifi", "forget-network", it.toString()) }
        return false
    }

    // ---------- Bluetooth ----------

    /** connect()/disconnect() sind versteckt, stehen Prozessen mit Shell-Rechten aber offen. */
    @SuppressLint("MissingPermission")
    override fun connectBluetooth(address: String, connect: Boolean): Boolean = runCatching {
        val manager = BluetoothManager::class.java.getDeclaredConstructor(Context::class.java)
            .apply { isAccessible = true }
            .newInstance(shellContext())
        val device = manager.adapter.bondedDevices.firstOrNull { it.address == address } ?: return false
        val result = BluetoothDevice::class.java.getMethod(if (connect) "connect" else "disconnect").invoke(device)
        result == 0 // BluetoothStatusCodes.SUCCESS
    }.getOrDefault(false)

    // ---------- Hilfen ----------

    /** Android prüft, ob Paketname und Benutzer zusammenpassen. Shell-Rechte gehören zu com.android.shell. */
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = SHELL
        override fun getOpPackageName() = SHELL
        override fun getApplicationContext(): Context = this

        @RequiresApi(Build.VERSION_CODES.S)
        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(Process.myUid()).setPackageName(SHELL).build()
    }

    private val shell by lazy {
        initMainline()
        ShellContext(context.createPackageContext(SHELL, 0))
    }

    /**
     * Macht u. a. Bluetooth im Prozess verfügbar. Die Sperre, vor der Lint warnt, gilt für App-Prozesse.
     * Dieser wird von Shizuku über app_process gestartet. Wirft, wenn es schon erledigt ist – das ist egal.
     */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
    private fun initMainline() {
        runCatching {
            Class.forName("android.app.ActivityThread").getDeclaredMethod("initializeMainlineModules")
                .apply { isAccessible = true }.invoke(null)
        }
    }

    private fun shellContext() = shell

    private class Result(val ok: Boolean, val out: String)

    private fun run(vararg command: String): Result = runCatching {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        process.outputStream.close()
        val out = StringBuffer()
        val reader = thread(isDaemon = true) { runCatching { process.inputStream.bufferedReader().use { out.append(it.readText()) } } }
        if (!process.waitFor(10, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return Result(false, "")
        }
        reader.join(1_000)
        Result(process.exitValue() == 0, out.toString())
    }.getOrElse { Result(false, "") }

    private companion object {
        const val SHELL = "com.android.shell"

        /** BSSID, Frequenz, RSSI (teils mit Zusatz), Alter, SSID (auch mit Leerzeichen), [Flags] */
        val SCAN_LINE = Regex("""^\s*[0-9a-fA-F:]{17}\s+\d+\s+(-?\d+)\S*\s+\S+\s+(.*?)\s*((?:\[[^\]]*])+)\s*$""")

        /** ID, SSID (auch mit Leerzeichen), Sicherheit */
        val SAVED_LINE = Regex("""^(\d+)\s+(.+?)\s+(\S+)\s*$""")
    }
}
