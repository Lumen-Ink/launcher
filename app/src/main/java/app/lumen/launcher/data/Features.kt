package app.lumen.launcher.data

enum class FeatureGroup(val title: String) {
    SEARCH("Suche"),
    APPS("Werkzeuge"),
    MEDIA("Medien & Teilen"),
    HOME("Startscreen & Gesten"),
    CONTROL("Steuerung"),
    MOTION("Animationen & Effekte"),
    SYSTEM("System & Schutz"),
}

/** Alles, was sich in den Einstellungen einzeln ein- und ausschalten lässt. Daten bleiben beim Ausschalten erhalten. */
enum class Feature(val group: FeatureGroup, val title: String, val hint: String, val default: Boolean = true) {
    CALC(FeatureGroup.SEARCH, "Rechnen", "z. B. 15 % von 80"),
    UNITS(FeatureGroup.SEARCH, "Einheiten umrechnen", "z. B. 5 km in Meilen"),
    CONTACTS(FeatureGroup.SEARCH, "Kontakte", "Anrufen und schreiben"),
    COMMANDS(FeatureGroup.SEARCH, "Schnellbefehle", "z. B. WLAN aus oder Timer 10 min"),

    NOTES(FeatureGroup.APPS, "Notizen", "Nur auf diesem Handy gespeichert"),
    TIMER(FeatureGroup.APPS, "Timer & Stoppuhr", "Meldet sich auch im Hintergrund"),
    CALENDAR(FeatureGroup.APPS, "Kalender", "Monat und Tagestermine"),
    CALCULATOR(FeatureGroup.APPS, "Rechner", "Mit Verlauf"),
    MONITOR(FeatureGroup.APPS, "System-Monitor", "RAM, Speicher, Akku"),
    TODAY(FeatureGroup.APPS, "Heute", "Termine, Aufgaben, Ziele und Wetter"),
    TASKS(FeatureGroup.APPS, "Aufgaben", "To-dos, getrennt von den Notizen"),
    QR(FeatureGroup.APPS, "QR-Scanner", "Liest Codes direkt auf dem Handy"),
    ACTIVITY(FeatureGroup.APPS, "Aktivität bei den Zielen", "Das letzte Jahr als Kästchen"),
    VOICE(FeatureGroup.APPS, "Sprachnotizen", "Nur auf diesem Handy gespeichert"),
    HABITS(FeatureGroup.APPS, "Gewohnheiten", "Tägliche Ziele abhaken"),
    PODCASTS(FeatureGroup.MEDIA, "Podcasts", "Eigener Podcast-Player"),
    LOCALSEND(FeatureGroup.MEDIA, "LocalSend", "Dateien im WLAN teilen"),

    LIVE_BAR(FeatureGroup.HOME, "Live-Leiste", "Musik, Timer und Übertragungen"),
    SPLIT_SWIPE(FeatureGroup.HOME, "Geteiltes Runterwischen", "Links Mitteilungen, rechts Steuerung"),
    GESTURES(FeatureGroup.HOME, "Eigene Gesten", "Auf der Uhr, auch zum Sperren"),
    OWN_MOTION(FeatureGroup.MOTION, "Lumen-Animationen", "Auch wenn sie in Android aus sind"),
    POWER_KEY(FeatureGroup.MOTION, "Sperr-Animation", "Braucht Shizuku, ein Helfer läuft dauerhaft", default = false),
    ARRIVAL(FeatureGroup.MOTION, "Animation beim Zurückkommen", "Die Flächen gleiten an ihren Platz"),
    TILES(FeatureGroup.CONTROL, "Kacheln anordnen", "In der Steuerung gedrückt halten und ziehen"),
    VOLUMES(FeatureGroup.CONTROL, "Alle Lautstärken", "In der erweiterten Steuerung"),
    CHARGE(FeatureGroup.MOTION, "Lade-Animation", "Beim Anstecken, wenn Lumen offen ist"),
    GLOW(FeatureGroup.MOTION, "Leuchtrand", "Bei neuen Mitteilungen, wenn Lumen offen ist"),
    HIDE_BANNER(FeatureGroup.MOTION, "Banner in Lumen ausblenden", "Anrufe und Wecker öffnen sich trotzdem. Braucht Mitteilungszugriff und einmal Shizuku"),
    NEXT_EVENT(FeatureGroup.HOME, "Nächster Termin", "Unten auf dem Startscreen"),
    BLUETOOTH_HOME(FeatureGroup.HOME, "Bluetooth-Geräte", "Höchstens zwei auf dem Startscreen"),

    HOTSPOT(FeatureGroup.CONTROL, "Hotspot", "Kachel in der Steuerung, braucht Shizuku", default = false),
    POWER_MENU(FeatureGroup.CONTROL, "Ein/Aus-Menü", "In der Steuerung, braucht Shizuku"),
    ROUTINES(FeatureGroup.SYSTEM, "Routinen", "Eigene Regeln, manche brauchen Shizuku"),
    APP_PRIVACY(FeatureGroup.SYSTEM, "Apps verstecken & sperren", "Gilt beim Öffnen über Lumen"),
}
