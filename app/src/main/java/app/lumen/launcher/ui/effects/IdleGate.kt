package app.lumen.launcher.ui.effects

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ruhe-Erkennung für Daueranimationen: Nach [timeoutMs] ohne Berührung gelten sie als überflüssig.
 * Eine Berührung merkt sich nur die Zeit (kein Compose-Zustand, also keine Recomposition);
 * [wakeups] zählt nur beim Aufwachen aus der Ruhe. Zeiten in Millisekunden, nur Hauptthread.
 */
class IdleGate(private val timeoutMs: Long = 30_000) {
    private var lastActivity = 0L

    private val _wakeups = MutableStateFlow(0)
    val wakeups: StateFlow<Int> = _wakeups.asStateFlow()

    fun isIdle(now: Long): Boolean = now - lastActivity >= timeoutMs

    fun activity(now: Long) {
        val wasIdle = isIdle(now)
        lastActivity = now
        if (wasIdle) _wakeups.value++
    }
}

/** Für die Saison-Deko; gefüttert von MainActivity (Berührungen, Rückkehr zum Home). */
val EffectIdle = IdleGate()
