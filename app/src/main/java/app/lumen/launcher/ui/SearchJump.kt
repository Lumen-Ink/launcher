package app.lumen.launcher.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lumen.launcher.system.openEventIntent
import app.lumen.launcher.ui.stack.SearchTarget
import app.lumen.launcher.ui.windows.WindowKind

/** Merkt sich, welcher Eintrag nach einem Suchtreffer gleich offen sein soll. Das Ziel holt ihn ab. */
@Stable
class SearchJump {
    var note by mutableStateOf<Long?>(null)
    var routine by mutableStateOf<Long?>(null)
    var settingsPage by mutableIntStateOf(0)

    fun open(
        target: SearchTarget,
        window: (WindowKind) -> Unit,
        settings: () -> Unit,
        start: (android.content.Intent) -> Unit,
        androidSettings: (String) -> Unit,
    ) {
        note = null
        routine = null
        when (target) {
            is SearchTarget.Note -> { note = target.id; window(WindowKind.NOTES) }
            is SearchTarget.Routine -> { routine = target.id; window(WindowKind.ROUTINES) }
            SearchTarget.Tasks -> window(WindowKind.TASKS)
            is SearchTarget.Window -> window(target.kind)
            is SearchTarget.Event -> start(openEventIntent(target.event))
            is SearchTarget.LumenSettings -> { settingsPage = target.page; settings() }
            is SearchTarget.AndroidSettings -> androidSettings(target.action)
        }
    }
}
