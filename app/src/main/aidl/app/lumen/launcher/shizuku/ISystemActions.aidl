package app.lumen.launcher.shizuku;

/** Feste Aktionen, die Lumen mit Shizuku-Rechten ausführen darf. Bewusst keine freie Befehlszeile. */
interface ISystemActions {
    void destroy() = 16777114; // von Shizuku vorgegebene Nummer

    boolean toggle(int what, boolean on) = 1;
    boolean power(int what) = 2;
    /** JSON: {"current": "...", "networks": [{"ssid", "level", "security", "savedId"}]} */
    String scanWifi(boolean fresh) = 3;
    boolean connectSavedWifi(int networkId) = 4;
    boolean connectNewWifi(String ssid, String security, String password) = 5;
    boolean connectBluetooth(String address, boolean connect) = 6;
    /** Erlaubt Lumen, geschützte Einstellungen zu ändern (nur für die Banner). */
    boolean grantSettings() = 7;

    // ---------- Hotspot (Tethering mit Internetfreigabe) ----------
    /** JSON: {"state": WIFI_AP_STATE_*, "ssid", "security", "band", "hasPassword"}. Nie mit Passwort. null = Fehler. */
    String hotspotInfo() = 8;
    /** Nur auf ausdrücklichen Wunsch des Nutzers. null = kein Passwort oder Fehler. */
    String hotspotPassword() = 9;
    /** 0 = erledigt, sonst Fehlercode von TetheringManager (TETHER_ERROR_*), -1 = Aufruf nicht möglich. */
    int setHotspot(boolean on) = 10;
    /** null = unverändert lassen. Prüft Länge und Zeichen selbst. */
    boolean setHotspotConfig(String ssid, String password) = 11;
}
