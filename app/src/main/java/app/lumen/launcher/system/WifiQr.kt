package app.lumen.launcher.system

/** Sicherheit eines WLANs bzw. Hotspots, so wie Lumen sie anzeigt und weitergibt. */
enum class WifiSecurity { OPEN, WPA2, WPA3, WPA3_TRANSITION, OWE, OTHER }

/** Regeln für Name und Passwort eines Hotspots, wie Android sie prüft. Reine Logik, testbar. */
object WifiCredentials {
    /** 1–32 Byte in UTF-8. */
    fun validSsid(ssid: String): Boolean = ssid.isNotEmpty() && ssid.toByteArray(Charsets.UTF_8).size <= 32

    /** WPA2/WPA3: 8–63 druckbare ASCII-Zeichen (ein 64-stelliger Hex-Schlüssel wird hier bewusst nicht angeboten). */
    fun validPassword(password: String): Boolean = password.length in 8..63 && password.all { it.code in 0x20..0x7E }

    /** Braucht diese Sicherheit ein Passwort? */
    fun needsPassword(security: WifiSecurity): Boolean =
        security == WifiSecurity.WPA2 || security == WifiSecurity.WPA3 || security == WifiSecurity.WPA3_TRANSITION
}

/**
 * Text für einen WLAN-QR-Code ("WIFI:T:WPA;S:Name;P:Passwort;;"), den Kamera-Apps zum Verbinden lesen.
 * Sonderzeichen \ ; , : " werden mit \ maskiert. Offene Netze bekommen T:nopass und kein Passwort.
 * null = so nicht teilbar (z. B. Firmennetz oder fehlendes Passwort).
 */
fun wifiQrText(ssid: String, security: WifiSecurity, password: String?, hidden: Boolean = false): String? {
    if (ssid.isEmpty()) return null
    val type = when (security) {
        WifiSecurity.OPEN, WifiSecurity.OWE -> "nopass"
        // WPA3 heißt im QR-Format ebenfalls "WPA"; Telefone handeln die Version selbst aus.
        WifiSecurity.WPA2, WifiSecurity.WPA3, WifiSecurity.WPA3_TRANSITION -> "WPA"
        WifiSecurity.OTHER -> return null
    }
    return buildString {
        append("WIFI:T:").append(type)
        append(";S:").append(escapeQr(ssid))
        if (type != "nopass") {
            if (password.isNullOrEmpty()) return null
            append(";P:").append(escapeQr(password))
        }
        if (hidden) append(";H:true")
        append(";;")
    }
}

private fun escapeQr(value: String): String = buildString {
    value.forEach { c ->
        if (c == '\\' || c == ';' || c == ',' || c == ':' || c == '"') append('\\')
        append(c)
    }
}
