package app.lumen.launcher.shizuku

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.net.wifi.SoftApConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiSsid
import android.os.Build
import app.lumen.launcher.system.WifiCredentials
import org.json.JSONObject
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Hotspot mit Internetfreigabe. Läuft im Shizuku-Prozess (Shell-Rechte), aufgerufen von [SystemActionsService].
 *
 * Belege (AOSP):
 * - Shell hat TETHER_PRIVILEGED, NETWORK_SETTINGS und OVERRIDE_WIFI_CONFIG (packages/Shell/AndroidManifest.xml).
 * - "cmd wifi start-softap" taugt nicht: laut Hilfetext "doesn't activate internet tethering".
 *   Deshalb TetheringManager.startTethering(TETHERING_WIFI) – derselbe Weg wie die Schnelleinstellung.
 * - TetheringService prüft, ob der Paketname zur UID passt (checkPackageNameMatchesUid), daher der
 *   Shell-Kontext als mContext.
 * - getSoftApConfiguration/setSoftApConfiguration verlangen OVERRIDE_WIFI_CONFIG oder NETWORK_SETTINGS.
 *
 * Das Passwort wird nur in [password] gelesen, nie protokolliert und nie gespeichert.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
internal class HotspotActions(private val shell: () -> ContextWrapper) {

    private val wifi: WifiManager by lazy {
        val ctx = shell()
        ctx.baseContext.getSystemService(WifiManager::class.java).also { useShell(it, ctx) }
    }

    private val tethering: Any by lazy {
        val ctx = shell()
        val manager = ctx.baseContext.getSystemService(TETHERING_SERVICE) ?: error("Tethering fehlt")
        useShell(manager, ctx)
        manager
    }

    /** Android liest den Paketnamen aus mContext und vergleicht ihn mit der UID (Shell). */
    private fun useShell(target: Any, ctx: Context) {
        runCatching { target.javaClass.getDeclaredField("mContext").apply { isAccessible = true }.set(target, ctx) }
    }

    private fun apState(): Int = WifiManager::class.java.getMethod("getWifiApState").invoke(wifi) as Int

    private fun config(): SoftApConfiguration =
        WifiManager::class.java.getMethod("getSoftApConfiguration").invoke(wifi) as SoftApConfiguration

    fun info(): String? = runCatching {
        val config = config()
        @Suppress("DEPRECATION")
        val ssid = config.ssid
        val band = runCatching { SoftApConfiguration::class.java.getMethod("getBand").invoke(config) as Int }.getOrDefault(0)
        JSONObject()
            .put("state", apState())
            .put("ssid", ssid ?: JSONObject.NULL)
            .put("security", security(config.securityType))
            .put("band", band)
            .put("hasPassword", !config.passphrase.isNullOrEmpty())
            .toString()
    }.getOrNull()

    fun password(): String? = runCatching { config().passphrase }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun setEnabled(on: Boolean): Int = runCatching {
        if (!on) {
            tethering.javaClass.getMethod("stopTethering", Int::class.javaPrimitiveType).invoke(tethering, TETHERING_WIFI)
            return 0
        }
        val callbackType = Class.forName("android.net.TetheringManager\$StartTetheringCallback")
        val done = CountDownLatch(1)
        var result = ERROR_CALL
        val callback = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { proxy, method, args ->
            when (method.name) {
                "onTetheringStarted" -> { result = 0; done.countDown(); null }
                "onTetheringFailed" -> { result = args?.firstOrNull() as? Int ?: ERROR_CALL; done.countDown(); null }
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                "toString" -> "LumenHotspot"
                else -> null
            }
        }
        tethering.javaClass
            .getMethod("startTethering", Int::class.javaPrimitiveType, Executor::class.java, callbackType)
            .invoke(tethering, TETHERING_WIFI, Executor { it.run() }, callback)
        if (!done.await(START_TIMEOUT_S, TimeUnit.SECONDS)) {
            // Keine Antwort: Läuft der Hotspot trotzdem an, gilt es als erledigt.
            result = if (apState() == AP_ENABLED || apState() == AP_ENABLING) 0 else ERROR_CALL
        }
        result
    }.getOrDefault(ERROR_CALL)

    fun configure(ssid: String?, password: String?): Boolean = runCatching {
        if (ssid == null && password == null) return true
        if (ssid != null && !WifiCredentials.validSsid(ssid)) return false
        if (password != null && !WifiCredentials.validPassword(password)) return false
        val current = config()
        val builderType = Class.forName("android.net.wifi.SoftApConfiguration\$Builder")
        val builder = builderType.getConstructor(SoftApConfiguration::class.java).newInstance(current)
        if (ssid != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                builderType.getMethod("setWifiSsid", WifiSsid::class.java)
                    .invoke(builder, WifiSsid.fromBytes(ssid.toByteArray(Charsets.UTF_8)))
            } else {
                builderType.getMethod("setSsid", String::class.java).invoke(builder, ssid)
            }
        }
        if (password != null) {
            // Ein offener oder OWE-Hotspot bekommt mit einem Passwort WPA2, sonst bleibt die Sicherheit.
            val security = when (current.securityType) {
                SECURITY_WPA2, SECURITY_WPA3_TRANSITION, SECURITY_WPA3 -> current.securityType
                else -> SECURITY_WPA2
            }
            builderType.getMethod("setPassphrase", String::class.java, Int::class.javaPrimitiveType)
                .invoke(builder, password, security)
        }
        val next = builderType.getMethod("build").invoke(builder) as SoftApConfiguration
        WifiManager::class.java.getMethod("setSoftApConfiguration", SoftApConfiguration::class.java).invoke(wifi, next) == true
    }.getOrDefault(false)

    private fun security(type: Int) = when (type) {
        SECURITY_OPEN -> "open"
        SECURITY_WPA2 -> "wpa2"
        SECURITY_WPA3_TRANSITION -> "wpa3_transition"
        SECURITY_WPA3 -> "wpa3"
        SECURITY_OWE_TRANSITION, SECURITY_OWE -> "owe"
        else -> "other"
    }

    private companion object {
        const val TETHERING_SERVICE = "tethering" // Context.TETHERING_SERVICE
        const val TETHERING_WIFI = 0 // TetheringManager.TETHERING_WIFI
        const val ERROR_CALL = -1
        const val START_TIMEOUT_S = 15L
        const val AP_ENABLING = 12 // WifiManager.WIFI_AP_STATE_ENABLING
        const val AP_ENABLED = 13

        // SoftApConfiguration.SECURITY_TYPE_*
        const val SECURITY_OPEN = 0
        const val SECURITY_WPA2 = 1
        const val SECURITY_WPA3_TRANSITION = 2
        const val SECURITY_WPA3 = 3
        const val SECURITY_OWE_TRANSITION = 4
        const val SECURITY_OWE = 5
    }
}
