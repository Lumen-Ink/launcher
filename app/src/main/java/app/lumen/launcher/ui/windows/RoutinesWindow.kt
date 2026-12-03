package app.lumen.launcher.ui.windows

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumen.launcher.R
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.routines.Action
import app.lumen.launcher.routines.Routine
import app.lumen.launcher.routines.RoutineSwitch
import app.lumen.launcher.routines.Routines
import app.lumen.launcher.routines.RunResult
import app.lumen.launcher.routines.Trigger
import app.lumen.launcher.routines.needsShizuku
import app.lumen.launcher.system.BtDevice
import app.lumen.launcher.ui.components.LoadingMessage
import app.lumen.launcher.ui.components.SegmentedToggle
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import java.time.DayOfWeek

/** Was gerade bearbeitet wird. [isNew] = noch nicht gespeichert (neu oder Vorlage). */
private class Editing(val routine: Routine, val isNew: Boolean)

/**
 * Routinen: Liste mit „Routine hinzufügen“, Karten „Wenn … → …“ mit Schalter, letztem Ergebnis und
 * Löschen (zweiter Tipp bestätigt). Tippen öffnet den Editor als eigene Seite ([RoutineEditor]).
 * Ohne Routinen gibt es Vorlagen, die erst im Editor gespeichert werden.
 *
 * Daten und Aktionen kommen von außen (Routinen-Ausführung, siehe F1-Spezifikation):
 * @param routines null = lädt noch
 * @param onSave false = nicht gespeichert (z. B. Probleme)
 * @param onTest führt die gespeicherte Routine mit dieser id sofort aus
 * @param currentWifi aktuelles WLAN als Vorschlag im Editor, null = unbekannt
 * @param devices gekoppelte Bluetooth-Geräte für den Auslöser
 */
@Composable
fun RoutinesWindow(
    routines: List<Routine>?,
    results: Map<Long, RunResult>,
    shizukuReady: Boolean,
    apps: List<AppEntry>,
    devices: List<BtDevice>,
    currentWifi: String?,
    onSave: (Routine) -> Boolean,
    onToggle: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onTest: suspend (Long) -> RunResult,
    onShizuku: () -> Unit,
    onClose: () -> Unit,
    openId: Long? = null,
    onOpened: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    // Aus der Suche: die gefundene Routine gleich im Editor öffnen.
    LaunchedEffect(openId, routines) {
        val list = routines ?: return@LaunchedEffect
        if (openId == null) return@LaunchedEffect
        list.firstOrNull { it.id == openId }?.let { editing = Editing(it, isNew = false) }
        onOpened()
    }
    AnimatedContent(
        targetState = editing,
        transitionSpec = { pageTransition(forward = targetState != null) },
        label = "routines",
    ) { current ->
        // Jede Seite deckt ganz: Beim Schieben liegen beide übereinander (siehe [pageTransition]).
        Box(Modifier.fillMaxSize().background(SlabColors.Night)) {
            if (current == null) {
                RoutineList(
                    routines, results, shizukuReady, apps,
                    onEdit = { editing = Editing(it, isNew = false) },
                    onNew = { editing = Editing(it.copy(id = Routines.newId()), isNew = true) },
                    onToggle = onToggle,
                    onDelete = onDelete,
                    onShizuku = onShizuku,
                    onClose = onClose,
                )
            } else {
                RoutineEditor(
                    initial = current.routine,
                    isNew = current.isNew,
                    apps = apps,
                    devices = devices,
                    currentWifi = currentWifi,
                    shizukuReady = shizukuReady,
                    onSave = onSave,
                    onTest = onTest,
                    onShizuku = onShizuku,
                    onDone = { editing = null },
                )
            }
        }
    }
}

@Composable
private fun RoutineList(
    routines: List<Routine>?,
    results: Map<Long, RunResult>,
    shizukuReady: Boolean,
    apps: List<AppEntry>,
    onEdit: (Routine) -> Unit,
    onNew: (Routine) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onShizuku: () -> Unit,
    onClose: () -> Unit,
) {
    val accent = LocalAccent.current
    val templates = templates()
    Column(Modifier.fillMaxSize()) {
        SystemHeader(stringResource(R.string.routines), stringResource(R.string.routines_subtitle), accent.middle, onClose)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "#add") {
                RoutineButton(stringResource(R.string.routine_add), filled = true) { onNew(BlankRoutine) }
            }
            val list = routines
            if (list != null && !shizukuReady && list.any { it.enabled && it.needsShizuku }) {
                item(key = "#shizuku") {
                    RoutineCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            BasicText(stringResource(R.string.routines_need_shizuku), style = SlabType.Small.copy(color = RoutineInk))
                            RoutineButton(stringResource(R.string.routine_shizuku_setup), onClick = onShizuku)
                        }
                    }
                }
            }
            when {
                list == null -> item(key = "#load") { LoadingMessage(stringResource(R.string.routines_loading), RoutineInk) }
                list.isEmpty() -> {
                    item(key = "#templates") { WindowLabel(stringResource(R.string.routines_templates), RoutineInk, Modifier.padding(top = 10.dp)) }
                    items(templates, key = { "tpl:" + it.name }) { template ->
                        RoutineCard(Modifier.animateItem(), onClick = { onNew(template) }) {
                            Column {
                                BasicText(template.name, style = SlabType.Body.copy(color = RoutineInk, fontWeight = FontWeight.Bold))
                                BasicText(summary(template, apps), style = SlabType.Small.copy(color = RoutineInk.copy(alpha = 0.65f)))
                            }
                        }
                    }
                }
                else -> items(list, key = { it.id }) { routine ->
                    RoutineCard(Modifier.animateItem(), onClick = { onEdit(routine) }) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    BasicText(
                                        routine.name.ifBlank { triggerText(routine.trigger) },
                                        style = SlabType.Body.copy(color = RoutineInk, fontWeight = FontWeight.Bold),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    BasicText(
                                        summary(routine, apps, withTrigger = routine.name.isNotBlank()),
                                        style = SlabType.Small.copy(color = RoutineInk.copy(alpha = 0.65f)),
                                    )
                                    results[routine.id]?.let {
                                        BasicText(resultText(it), style = SlabType.Small.copy(color = RoutineInk.copy(alpha = 0.5f)))
                                    }
                                }
                                DeleteIcon { onDelete(routine.id) }
                            }
                            Spacer(Modifier.height(10.dp))
                            SegmentedToggle(
                                listOf(stringResource(R.string.routine_on), stringResource(R.string.routine_off)),
                                if (routine.enabled) 0 else 1,
                                { onToggle(routine.id, it == 0) },
                                RoutineInk,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** „nur …“-Teil und „→ …“-Aktionen in einer Zeile; mit [withTrigger] auch der Auslöser davor. */
@Composable
private fun summary(routine: Routine, apps: List<AppEntry>, withTrigger: Boolean = true): String {
    val parts = buildList {
        if (withTrigger) add(triggerText(routine.trigger))
        if (routine.conditions.isNotEmpty()) {
            add(stringResource(R.string.routine_only, routine.conditions.map { conditionText(it) }.joinToString(", ")))
        }
    }
    val actions = routine.actions.map { actionText(it, apps) }.joinToString(", ")
    return (parts + "→ $actions").joinToString(" ")
}

private val BlankRoutine = Routine(id = 0, trigger = Trigger.Time(7 * 60), actions = emptyList())

/** Vorlagen für den Anfang. Die Namen sind nur Startwerte und lassen sich im Editor ändern. */
@Composable
private fun templates() = listOf(
    Routine(0, stringResource(R.string.routine_tpl_night), Trigger.Time(22 * 60), actions = listOf(Action.Switch(RoutineSwitch.DND, true))),
    // Gegenstück: Sonst bliebe Nicht stören nach „Nachts Ruhe“ an.
    Routine(0, stringResource(R.string.routine_tpl_morning), Trigger.Time(7 * 60), actions = listOf(Action.Switch(RoutineSwitch.DND, false))),
    Routine(0, stringResource(R.string.routine_tpl_charge), Trigger.ChargeOn, actions = listOf(Action.Switch(RoutineSwitch.DARK, true))),
    Routine(
        0, stringResource(R.string.routine_tpl_alarm),
        // Abends an Tagen vor einem Werktag den Wecker für morgen stellen.
        Trigger.Time(21 * 60, setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY)),
        actions = listOf(Action.SetAlarm(6 * 60 + 30)),
    ),
)
