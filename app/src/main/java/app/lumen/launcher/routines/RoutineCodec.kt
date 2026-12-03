package app.lumen.launcher.routines

import java.time.DayOfWeek

/**
 * Speicherformat der Routinen (routines.json, ein Eintrag je Routine). Neues Format mit "v": 2;
 * Einträge ohne "v" stammen aus der Zeit vor F1 und werden über [legacyRoutine] übernommen.
 *
 * Arbeitet auf einfachen Maps/Listen statt org.json, damit Hin- und Rückweg ohne Android testbar sind.
 * Die Umwandlung von und nach JSON macht die Ausführung ([Routines]).
 *
 * Wochentage als ISO-Nummern (1 = Montag … 7 = Sonntag), Uhrzeiten als Minuten seit Mitternacht.
 */
/**
 * Ein Eintrag in routines.json. Nicht lesbare Einträge (unbekannter Typ aus einer neueren Version,
 * kaputtes Feld, unbekannte alte Regel) werden roh mitgeführt und unverändert zurückgeschrieben –
 * sonst gingen sie beim nächsten Speichern verloren.
 */
sealed interface StoredRoutine {
    data class Known(val routine: Routine) : StoredRoutine
    /** [raw] = der Eintrag als JSON-Text, genau wie gelesen. */
    data class Unknown(val raw: String) : StoredRoutine
}

object RoutineCodec {
    const val VERSION = 2

    /** [raw] ist derselbe Eintrag als JSON-Text; er bleibt erhalten, falls [map] nicht lesbar ist. */
    fun read(map: Map<String, Any?>, raw: String): StoredRoutine =
        decode(map)?.let { StoredRoutine.Known(it) } ?: StoredRoutine.Unknown(raw)

    /** Die lesbaren Routinen in Dateireihenfolge. */
    fun known(entries: List<StoredRoutine>): List<Routine> =
        entries.mapNotNull { (it as? StoredRoutine.Known)?.routine }

    /** Ändert nur die lesbaren Routinen; nicht lesbare bleiben unverändert und stehen am Ende. */
    fun editKnown(entries: List<StoredRoutine>, change: (List<Routine>) -> List<Routine>): List<StoredRoutine> =
        change(known(entries)).map { StoredRoutine.Known(it) } + entries.filterIsInstance<StoredRoutine.Unknown>()

    /** null = unverändert [StoredRoutine.Unknown.raw] schreiben. */
    fun write(entry: StoredRoutine): Map<String, Any?>? = when (entry) {
        is StoredRoutine.Known -> encode(entry.routine)
        is StoredRoutine.Unknown -> null
    }

    fun encode(r: Routine): Map<String, Any?> = mapOf(
        "v" to VERSION,
        "id" to r.id,
        "name" to r.name,
        "enabled" to r.enabled,
        "trigger" to encode(r.trigger),
        "conditions" to r.conditions.map(::encode),
        "actions" to r.actions.map(::encode),
    )

    /** null = unlesbar oder unbekannter Auslöser. Unbekannte Bedingungen/Aktionen machen die ganze Routine ungültig. */
    fun decode(o: Map<String, Any?>): Routine? = runCatching {
        if (o["v"] == null) return decodeLegacy(o)
        Routine(
            id = o.long("id"),
            name = o["name"] as? String ?: "",
            trigger = decodeTrigger(o.map("trigger")) ?: return null,
            conditions = o.list("conditions").map { decodeCondition(it.asMap()) ?: return null },
            actions = o.list("actions").map { decodeAction(it.asMap()) ?: return null },
            enabled = o["enabled"] as? Boolean ?: true,
        )
    }.getOrNull()

    /** Alt (bis F1): {"id", "trigger", "minutes", "action", "enabled"} mit den Namen der früheren Enums. */
    private fun decodeLegacy(o: Map<String, Any?>): Routine? {
        val trigger = o["trigger"] as? String ?: return null
        val action = o["action"] as? String ?: return null
        return legacyRoutine(o.long("id"), trigger, o.int("minutes"), action, o["enabled"] as? Boolean ?: true)
    }

    fun isLegacy(o: Map<String, Any?>): Boolean = o["v"] == null

    // ---------- Auslöser ----------

    private fun encode(t: Trigger): Map<String, Any?> = when (t) {
        is Trigger.Time -> mapOf("type" to "time", "minutes" to t.minutes, "days" to days(t.days))
        Trigger.ChargeOn -> mapOf("type" to "charge_on")
        Trigger.ChargeOff -> mapOf("type" to "charge_off")
        is Trigger.BatteryBelow -> mapOf("type" to "battery_below", "percent" to t.percent)
        is Trigger.WifiConnected -> mapOf("type" to "wifi_connected", "ssid" to t.ssid)
        is Trigger.WifiDisconnected -> mapOf("type" to "wifi_disconnected", "ssid" to t.ssid)
        is Trigger.BluetoothConnected -> mapOf("type" to "bluetooth_connected", "address" to t.address, "name" to t.name)
    }

    private fun decodeTrigger(o: Map<String, Any?>): Trigger? = when (o["type"]) {
        "time" -> Trigger.Time(o.int("minutes"), days(o.list("days")))
        "charge_on" -> Trigger.ChargeOn
        "charge_off" -> Trigger.ChargeOff
        "battery_below" -> Trigger.BatteryBelow(o.int("percent"))
        "wifi_connected" -> Trigger.WifiConnected(o["ssid"] as? String)
        "wifi_disconnected" -> Trigger.WifiDisconnected(o["ssid"] as? String)
        "bluetooth_connected" -> Trigger.BluetoothConnected(o["address"] as? String, o["name"] as? String)
        else -> null
    }

    // ---------- Bedingungen ----------

    private fun encode(c: Condition): Map<String, Any?> = when (c) {
        is Condition.TimeWindow -> mapOf("type" to "time_window", "from" to c.from, "to" to c.to)
        is Condition.Weekdays -> mapOf("type" to "weekdays", "days" to days(c.days))
        is Condition.Battery -> mapOf("type" to "battery", "below" to c.below, "percent" to c.percent)
        is Condition.Charging -> mapOf("type" to "charging", "charging" to c.charging)
        is Condition.Wifi -> mapOf("type" to "wifi", "connected" to c.connected)
    }

    private fun decodeCondition(o: Map<String, Any?>): Condition? = when (o["type"]) {
        "time_window" -> Condition.TimeWindow(o.int("from"), o.int("to"))
        "weekdays" -> Condition.Weekdays(days(o.list("days")))
        "battery" -> Condition.Battery(o["below"] as Boolean, o.int("percent"))
        "charging" -> Condition.Charging(o["charging"] as Boolean)
        "wifi" -> Condition.Wifi(o["connected"] as Boolean)
        else -> null
    }

    // ---------- Aktionen ----------

    private fun encode(a: Action): Map<String, Any?> = when (a) {
        is Action.Switch -> mapOf("type" to "switch", "what" to a.what.name, "on" to a.on)
        is Action.MediaVolume -> mapOf("type" to "media_volume", "percent" to a.percent)
        is Action.OpenApp -> mapOf("type" to "open_app", "appKey" to a.appKey, "label" to a.label)
        is Action.SetAlarm -> mapOf("type" to "set_alarm", "minutes" to a.minutes, "label" to a.label)
    }

    private fun decodeAction(o: Map<String, Any?>): Action? = when (o["type"]) {
        "switch" -> RoutineSwitch.entries.firstOrNull { it.name == o["what"] }?.let { Action.Switch(it, o["on"] as Boolean) }
        "media_volume" -> Action.MediaVolume(o.int("percent"))
        "open_app" -> Action.OpenApp(o["appKey"] as String, o["label"] as? String ?: "")
        "set_alarm" -> Action.SetAlarm(o.int("minutes"), o["label"] as? String)
        else -> null
    }

    // ---------- Hilfen ----------

    private fun days(days: Set<DayOfWeek>): List<Int> = days.map { it.value }.sorted()

    private fun days(list: List<Any?>): Set<DayOfWeek> =
        list.mapNotNullTo(HashSet()) { n -> (n as? Number)?.toInt()?.takeIf { it in 1..7 }?.let(DayOfWeek::of) }

    // JSON liefert Zahlen je nach Größe als Int oder Long.
    private fun Map<String, Any?>.long(key: String) = (this[key] as Number).toLong()
    private fun Map<String, Any?>.int(key: String) = (this[key] as Number).toInt()

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.map(key: String) = this[key] as Map<String, Any?>
    private fun Map<String, Any?>.list(key: String) = this[key] as? List<Any?> ?: emptyList()

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asMap() = this as Map<String, Any?>
}
