package app.lumen.launcher.routines

/**
 * Übernimmt eine Regel im alten Format (bis Dezember 2026: ein Auslöser, eine Aktion, gespeichert als
 * Namen der früheren Enums RoutineTrigger/RoutineAction). Arbeitet bewusst nur mit den gespeicherten
 * Texten, damit die alten Enums später entfallen können.
 *
 * @return null, wenn Auslöser oder Aktion unbekannt sind – solche Einträge wurden auch bisher übergangen.
 */
fun legacyRoutine(id: Long, trigger: String, minutes: Int, action: String, enabled: Boolean): Routine? {
    val t = when (trigger) {
        "CHARGE_ON" -> Trigger.ChargeOn
        "CHARGE_OFF" -> Trigger.ChargeOff
        // Android meldete „Akku schwach“ bei etwa 15 %.
        "BATTERY_LOW" -> Trigger.BatteryBelow(LEGACY_LOW_BATTERY)
        "WIFI_ON" -> Trigger.WifiConnected()
        "WIFI_OFF" -> Trigger.WifiDisconnected()
        "TIME" -> Trigger.Time(minutes.coerceIn(0, 1_439))
        else -> return null
    }
    val a = when (action) {
        "MEDIA_OFF" -> Action.MediaVolume(0)
        "MEDIA_HALF" -> Action.MediaVolume(50)
        else -> {
            val on = when {
                action.endsWith("_ON") -> true
                action.endsWith("_OFF") -> false
                else -> return null
            }
            val name = action.substringBeforeLast('_')
            val what = RoutineSwitch.entries.firstOrNull { it.name == name } ?: return null
            Action.Switch(what, on)
        }
    }
    return Routine(id = id, trigger = t, actions = listOf(a), enabled = enabled)
}

const val LEGACY_LOW_BATTERY = 15
