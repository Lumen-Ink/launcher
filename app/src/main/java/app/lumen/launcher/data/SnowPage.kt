package app.lumen.launcher.data

/** Seiten, auf denen es schneien kann. Der Name wird gespeichert, also nicht umbenennen. */
enum class SnowPage(val label: String, val default: Boolean = true) {
    HOME("Startscreen"),
    STACK("App-Stapel", default = false),
    CONTROL("Steuerung", default = false),
    SETTINGS("Einstellungen", default = false),
    PODCASTS("Podcasts"),
    NOTIFICATIONS("Mitteilungen"),
    CONNECTIONS("WLAN & Bluetooth"),
    LOCALSEND("LocalSend"),
    TODAY("Heute"),
    NOTES("Notizen"),
    TASKS("Aufgaben"),
    TIMER("Timer"),
    CALENDAR("Kalender"),
    CALCULATOR("Rechner"),
    QR("QR-Scanner", default = false),
    VOICE("Sprachnotizen"),
    HABITS("Ziele"),
    ROUTINES("Routinen"),
    OTHER("Monitor & Verstecktes"),
}
