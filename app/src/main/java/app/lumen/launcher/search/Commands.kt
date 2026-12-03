package app.lumen.launcher.search

import java.util.Locale

enum class Switch(val label: String, vararg val words: String) {
    WIFI("WLAN", "wlan", "wifi", "wi-fi"),
    BLUETOOTH("Bluetooth", "bluetooth"),
    DATA("Mobile Daten", "daten", "mobile daten", "mobilfunk"),
    AIRPLANE("Flugmodus", "flugmodus", "flugzeugmodus"),
    DARK("Dunkelmodus", "dunkelmodus", "dunkel", "dark mode", "darkmode"),
    DND("Ruhe", "ruhe", "nicht stören", "nicht stoeren"),
    TORCH("Licht", "licht", "taschenlampe"),
}

enum class Page(val label: String, vararg val words: String) {
    NOTES("Notizen", "notizen", "notiz"),
    TASKS("Aufgaben", "aufgaben", "aufgabe", "to-dos", "todos", "todo", "to-do"),
    TIMER("Timer & Stoppuhr", "timer", "stoppuhr"),
    CALENDAR("Kalender", "kalender", "termine"),
    TODAY("Heute", "heute", "mein tag"),
    QR("QR-Scanner", "qr", "qr-code", "qr-scanner", "scanner"),
    VOICE("Sprachnotizen", "sprachnotiz", "sprachnotizen", "aufnahme"),
    HABITS("Gewohnheiten", "gewohnheiten", "ziele"),
    ROUTINES("Routinen", "routinen"),
    LOCALSEND("LocalSend", "localsend"),
    CALCULATOR("Rechner", "rechner", "taschenrechner"),
    MONITOR("System-Monitor", "monitor", "system-monitor", "systemmonitor", "ram"),
    NOTIFICATIONS("Mitteilungen", "mitteilungen", "benachrichtigungen"),
    SETTINGS("Lumen-Einstellungen", "einstellungen", "lumen-einstellungen"),
}

/** Ein Vorschlag aus der Suche. Ausgeführt wird er erst durch Antippen oder Enter. */
sealed interface Command {
    val label: String

    /** Darf Enter ihn auslösen? Ein einzelnes Wort wie "WLAN" schaltet nichts aus Versehen um. */
    val onEnter: Boolean get() = true

    class Toggle(val what: Switch, val on: Boolean?) : Command {
        override val label = what.label + when (on) { true -> " einschalten"; false -> " ausschalten"; null -> " umschalten" }
        override val onEnter = on != null
    }

    class StartTimer(val millis: Long) : Command {
        override val label = "Timer starten: " + describe(millis)
    }

    class AddNote(val text: String) : Command {
        override val label = "Notiz speichern: „$text“"
    }

    class AddTodo(val text: String) : Command {
        override val label = "Neue Aufgabe: „$text“"
    }

    class Open(val page: Page) : Command {
        override val label = page.label + " öffnen"
    }

    data object Lock : Command {
        override val label = "Handy sperren"
    }

    companion object {
        private val on = setOf("an", "ein", "on", "einschalten", "anschalten", "anmachen", "aktivieren")
        private val off = setOf("aus", "off", "ausschalten", "ausmachen", "deaktivieren")
        private val lock = setOf("sperren", "handy sperren", "bildschirm sperren")
        private val content = Regex("""^(notiz|todo|to-do|aufgabe)[:\s]+(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val timer = Regex("""^timer\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val part = Regex("""(\d{1,5})\s*([a-zäöü]+)""")
        private const val MAX_TIMER = 24 * 3_600_000L

        fun parse(query: String): Command? {
            val text = query.trim().replace(Regex("\\s+"), " ")
            if (text.length !in 2..300) return null
            val lower = text.lowercase(Locale.GERMAN)

            content.find(text)?.let { m ->
                val value = m.groupValues[2].trim()
                return if (m.groupValues[1].equals("notiz", ignoreCase = true)) AddNote(value) else AddTodo(value)
            }
            timer.find(lower)?.let { m -> return duration(m.groupValues[1])?.let(::StartTimer) }
            if (lower in lock) return Lock

            val last = lower.substringAfterLast(' ', "")
            val state = when (last) { in on -> true; in off -> false; else -> null }
            val subject = if (state == null) lower else lower.substringBeforeLast(' ')
            Switch.entries.firstOrNull { subject in it.words }?.let { return Toggle(it, state) }
            return Page.entries.firstOrNull { lower in it.words }?.let(::Open)
        }

        /** "10" (Minuten), "90 s", "1 h 30 min", "1:30" (Minuten:Sekunden), "1:00:00" */
        internal fun duration(text: String): Long? {
            val t = text.trim().lowercase(Locale.GERMAN)
            val seconds: Long? = when {
                Regex("""\d{1,4}""").matches(t) -> t.toLong() * 60
                Regex("""\d{1,3}:[0-5]\d""").matches(t) -> t.split(':').let { it[0].toLong() * 60 + it[1].toLong() }
                Regex("""\d{1,2}:[0-5]\d:[0-5]\d""").matches(t) ->
                    t.split(':').let { it[0].toLong() * 3600 + it[1].toLong() * 60 + it[2].toLong() }
                else -> {
                    // Alles muss verstanden sein, sonst lieber kein Timer als ein falscher.
                    val rest = part.replace(t, "").replace("und", "").trim()
                    val values = part.findAll(t).toList().map { m ->
                        m.groupValues[1].toLong() * when (m.groupValues[2]) {
                            "s", "sek", "sekunde", "sekunden" -> 1L
                            "m", "min", "minute", "minuten" -> 60L
                            "h", "std", "stunde", "stunden" -> 3600L
                            else -> return null
                        }
                    }
                    if (rest.isEmpty() && values.isNotEmpty()) values.sum() else null
                }
            }
            return seconds?.times(1000)?.takeIf { it in 1_000..MAX_TIMER }
        }

        fun describe(millis: Long): String {
            val s = millis / 1000
            return listOfNotNull(
                (s / 3600).takeIf { it > 0 }?.let { "$it Std" },
                (s % 3600 / 60).takeIf { it > 0 }?.let { "$it Min" },
                (s % 60).takeIf { it > 0 }?.let { "$it Sek" },
            ).joinToString(" ")
        }
    }
}
