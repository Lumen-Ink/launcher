package app.lumen.launcher.ui.components

import app.lumen.launcher.shizuku.PowerKeyState

/** Nur dann steht der Schalter der Sperr-Animation auf "an". Die gespeicherte Einstellung allein zählt nicht. */
val PowerKeyState.running: Boolean get() = this == PowerKeyState.On || this is PowerKeyState.Starting

/** Es wird gerade gestartet oder ausgeschaltet. */
val PowerKeyState.busy: Boolean get() = this is PowerKeyState.Starting || this == PowerKeyState.Stopping

/** Text unter dem Schalter. */
fun PowerKeyState.status(): String = when (this) {
    PowerKeyState.Off -> "Deaktiviert. Für Standby-Taste und Sperren über Lumen, braucht Shizuku"
    PowerKeyState.Waiting -> "Deaktiviert. Startet, sobald Shizuku läuft"
    is PowerKeyState.Starting -> "Wird gestartet …"
    PowerKeyState.On -> "Aktiv. Ein Helfer läuft dauerhaft"
    PowerKeyState.Stopping -> "Wird ausgeschaltet …"
    is PowerKeyState.Failed -> "Deaktiviert. $reason. Zum Einschalten antippen"
}
