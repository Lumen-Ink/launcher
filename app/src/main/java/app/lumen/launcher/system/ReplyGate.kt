package app.lumen.launcher.system

/**
 * Wann das Antworten bei einer gesperrten App eine neue Entsperrung braucht. Eine Entsperrung gilt für
 * das Feld genau einer Mitteilung, bis es geschlossen oder Lumen verlassen wird. Reine Logik mit Test.
 */
class ReplyGate {
    private var unlocked: String? = null

    /** [key] wurde gerade entsperrt und sein Feld geöffnet. */
    fun grant(key: String) {
        unlocked = key
    }

    /** Feld zu, Fenster zu oder Lumen verlassen. */
    fun revoke() {
        unlocked = null
    }

    fun needsUnlock(locked: Boolean, key: String): Boolean = locked && unlocked != key

    companion object {
        /**
         * Welche Entwürfe das Verlassen überstehen: nur die von Mitteilungen, die sicher nicht gesperrt
         * sind. Im Zweifel (Mitteilung nicht mehr da) wird verworfen.
         */
        fun keptDrafts(drafts: Map<String, String>, unlockedApps: Set<String>): Map<String, String> =
            drafts.filterKeys { it in unlockedApps }
    }
}
