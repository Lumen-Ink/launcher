package app.lumen.launcher.data

/** Gesten auf der Uhr. */
enum class Gesture(val label: String, val default: GestureAction) {
    LONG_PRESS("Lange drücken", GestureAction.LOCK),
    DOUBLE_TAP("Doppeltippen", GestureAction.NONE),
    SWIPE_LEFT("Nach links wischen", GestureAction.NONE),
    SWIPE_RIGHT("Nach rechts wischen", GestureAction.NONE),
}

/** [feature] = die Aktion steht nur zur Wahl, wenn diese Funktion eingeschaltet ist. */
enum class GestureAction(val label: String, val feature: Feature? = null) {
    NONE("Nichts"),
    LOCK("Handy sperren (Shizuku)"),
    TORCH("Licht an/aus"),
    SEARCH("Suche öffnen"),
    CONTROL("Steuerung öffnen"),
    NOTIFICATIONS("Mitteilungen öffnen"),
    TODAY("Heute öffnen", Feature.TODAY),
    TASKS("Aufgaben öffnen", Feature.TASKS),
    LOCALSEND("LocalSend öffnen", Feature.LOCALSEND),
    HABITS("Ziele öffnen", Feature.HABITS),
    QR("QR-Scanner öffnen", Feature.QR),
    VOICE("Sprachnotizen öffnen", Feature.VOICE),
    PODCASTS("Podcasts öffnen", Feature.PODCASTS),
    ROUTINES("Routinen öffnen", Feature.ROUTINES),
    MONITOR("System-Monitor öffnen", Feature.MONITOR),
    NOTES("Notizen öffnen", Feature.NOTES),
    TIMER("Timer öffnen", Feature.TIMER),
    CALENDAR("Kalender öffnen", Feature.CALENDAR),
    CALCULATOR("Rechner öffnen", Feature.CALCULATOR),
}

/** Entweder eine Lumen-Aktion oder eine App ([appKey]). */
data class GestureTarget(val action: GestureAction, val appKey: String? = null) {
    fun encode() = if (appKey != null) "app:$appKey" else action.name

    companion object {
        fun decode(text: String?, default: GestureAction): GestureTarget = when {
            text == null -> GestureTarget(default)
            text.startsWith("app:") -> GestureTarget(GestureAction.NONE, text.removePrefix("app:"))
            else -> GestureTarget(GestureAction.entries.firstOrNull { it.name == text } ?: default)
        }
    }
}
