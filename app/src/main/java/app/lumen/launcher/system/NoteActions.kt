package app.lumen.launcher.system

/*
 * Aktionsknöpfe und Antworten einer Mitteilung – reine Logik ohne Android, mit Unit-Tests.
 * Gesendet wird in [Notes.send].
 */

/** Ein Knopf einer Mitteilung, z. B. "Antworten" oder "Als gelesen markieren". */
data class NoteAction(
    val title: String,
    /** Platzhalter für das Eingabefeld, falls die App einen nennt. */
    val hint: String? = null,
    /** Freie Texteingabe erlaubt. */
    val freeText: Boolean = false,
    /** Vorgegebene Antworten der App. */
    val choices: List<String> = emptyList(),
    /** Öffnet eine Seite der App (erst ab Android 12 erkennbar). */
    val opensApp: Boolean = false,
) {
    /** true = vor dem Senden ist Text nötig (frei oder aus [choices]). */
    val needsText: Boolean get() = freeText || choices.isNotEmpty()
}

enum class NoteSendResult {
    /** An Android übergeben. Ob die App die Antwort verschickt, zeigt erst ihre aktualisierte Mitteilung. */
    OK,
    /** Die Mitteilung gibt es nicht mehr (weggewischt, ersetzt oder von der App zurückgezogen). */
    GONE,
    /** Die Mitteilung hat inzwischen andere Knöpfe – neu anzeigen, Eingabe behalten. */
    CHANGED,
    /** Text fehlt oder ist keine der vorgegebenen Antworten. */
    TEXT_REQUIRED,
    FAILED,
}

/**
 * Darf Knopf [index] gesendet werden? [actions] = die aktuellen Knöpfe, null = Mitteilung weg.
 * [expectedTitle] = Beschriftung, die der Nutzer gesehen hat. Ergebnis null = senden.
 */
fun checkNoteSend(actions: List<NoteAction>?, index: Int, text: String?, expectedTitle: String?): NoteSendResult? {
    if (actions == null) return NoteSendResult.GONE
    val action = actions.getOrNull(index) ?: return NoteSendResult.CHANGED
    if (expectedTitle != null && action.title != expectedTitle) return NoteSendResult.CHANGED
    if (action.needsText) {
        if (text.isNullOrBlank()) return NoteSendResult.TEXT_REQUIRED
        if (!action.freeText && text !in action.choices) return NoteSendResult.TEXT_REQUIRED
    }
    return null
}
