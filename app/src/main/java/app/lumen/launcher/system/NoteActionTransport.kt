package app.lumen.launcher.system

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.os.BundleCompat

/** Was zum Auslösen eines [NoteAction] nötig ist. Bleibt im Arbeitsspeicher. */
internal class ActionTarget(
    val action: NoteAction,
    private val intent: PendingIntent,
    private val inputs: List<RemoteInput>,
) {

    fun toBundle() = Bundle().apply {
        putString("title", action.title)
        putString("hint", action.hint)
        putBoolean("freeText", action.freeText)
        putStringArray("choices", action.choices.toTypedArray())
        putBoolean("opensApp", action.opensApp)
        putParcelable("intent", intent)
        putParcelableArrayList("inputs", ArrayList(inputs))
    }

    /**
     * Läuft im Lumen-Prozess: Nur Lumen ist sichtbar und darf der Ziel-App damit erlauben, eine Seite zu
     * öffnen (ab Android 14 muss der Absender das ausdrücklich freigeben). [text] wird nur weitergereicht.
     */
    fun send(context: Context, text: String?) {
        var fill: Intent? = null
        if (action.needsText && text != null) {
            val input = inputs.firstOrNull { it.allowFreeFormInput } ?: inputs.first { !it.choices.isNullOrEmpty() }
            val filled = Intent()
            RemoteInput.addResultsToIntent(arrayOf(input), filled, Bundle().apply { putCharSequence(input.resultKey, text) })
            RemoteInput.setResultsSource(
                filled,
                if (text in action.choices) RemoteInput.SOURCE_CHOICE else RemoteInput.SOURCE_FREE_FORM_INPUT,
            )
            fill = filled
        }
        val options = if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else {
            null
        }
        intent.send(context, 0, fill, null, null, null, options)
    }

    companion object {
        private const val MAX_ACTIONS = 5

        /** Im Prozess ":notes": die Knöpfe aus der Mitteilung lesen. */
        fun from(notification: Notification): List<ActionTarget> = notification.actions.orEmpty()
            .mapNotNull(::target)
            .take(MAX_ACTIONS)

        private fun target(source: Notification.Action): ActionTarget? {
            val intent = source.actionIntent ?: return null
            val title = source.title?.toString()?.trim()?.take(40)
            if (title.isNullOrEmpty()) return null
            val inputs = source.remoteInputs?.toList().orEmpty()
            val free = inputs.firstOrNull { it.allowFreeFormInput }
            val input = free ?: inputs.firstOrNull { !it.choices.isNullOrEmpty() }
            // Reine Daten-Eingaben (z. B. nur Bilder) kann Lumen nicht liefern.
            if (inputs.isNotEmpty() && input == null) return null
            val action = NoteAction(
                title = title,
                hint = input?.label?.toString()?.take(80),
                freeText = free != null,
                choices = input?.choices?.map { it.toString() }?.take(6).orEmpty(),
                opensApp = Build.VERSION.SDK_INT >= 31 && intent.isActivity,
            )
            return ActionTarget(action, intent, inputs)
        }

        fun fromBundle(b: Bundle): ActionTarget? {
            val action = NoteAction(
                title = b.getString("title") ?: return null,
                hint = b.getString("hint"),
                freeText = b.getBoolean("freeText"),
                choices = b.getStringArray("choices")?.toList().orEmpty(),
                opensApp = b.getBoolean("opensApp"),
            )
            val intent = BundleCompat.getParcelable(b, "intent", PendingIntent::class.java) ?: return null
            val inputs = BundleCompat.getParcelableArrayList(b, "inputs", RemoteInput::class.java).orEmpty()
            return ActionTarget(action, intent, inputs)
        }
    }
}
