package app.lumen.launcher.system

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.UserHandle
import androidx.compose.runtime.Immutable
import androidx.core.os.BundleCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

@Immutable
class Note internal constructor(
    val key: String,
    val packageName: String,
    val user: UserHandle,
    val title: String,
    val text: String,
    val time: Long,
    internal val intent: PendingIntent?,
    internal val autoCancel: Boolean,
    private val targets: List<ActionTarget> = emptyList(),
) {
    /** Knöpfe der Mitteilung, Reihenfolge = Index für [Notes.send]. */
    val actions: List<NoteAction> = targets.map { it.action }

    internal fun target(index: Int): ActionTarget? = targets.getOrNull(index)

    internal fun toBundle() = Bundle().apply {
        putParcelableArrayList("actions", ArrayList(targets.map { it.toBundle() }))
        putString("key", key)
        putString("package", packageName)
        putParcelable("user", user)
        putString("title", title)
        putString("text", text)
        putLong("time", time)
        putParcelable("intent", intent)
        putBoolean("autoCancel", autoCancel)
    }

    internal companion object {
        fun from(bundle: Bundle): Note? {
            return Note(
                key = bundle.getString("key") ?: return null,
                packageName = bundle.getString("package") ?: return null,
                user = BundleCompat.getParcelable(bundle, "user", UserHandle::class.java) ?: return null,
                title = bundle.getString("title").orEmpty(),
                text = bundle.getString("text").orEmpty(),
                time = bundle.getLong("time"),
                intent = BundleCompat.getParcelable(bundle, "intent", PendingIntent::class.java),
                autoCancel = bundle.getBoolean("autoCancel"),
                targets = BundleCompat.getParcelableArrayList(bundle, "actions", Bundle::class.java).orEmpty()
                    .mapNotNull { runCatching { ActionTarget.fromBundle(it) }.getOrNull() },
            )
        }
    }
}

/**
 * Mitteilungen für Lumen. Nur aktiv, wenn der Nutzer sie ausdrücklich einschaltet – der
 * Medien-Zugriff allein reicht dafür nicht. Inhalte bleiben im Arbeitsspeicher: Sie werden
 * weder gespeichert noch protokolliert oder verschickt.
 *
 * Gelesen werden sie im Prozess ":notes" (siehe NotesProcess.kt). Hier ist nur die Lumen-Seite,
 * sie läuft auf dem Hauptthread und wartet nie auf den anderen Prozess.
 */
object Notes {
    private val handler = Handler(Looper.getMainLooper())

    private var enabled = false
    private var connection: Connection? = null

    private val _items = MutableStateFlow<List<Note>>(emptyList())
    val items: StateFlow<List<Note>> = _items.asStateFlow()

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        refresh(context)
    }

    /** Verbindet oder trennt passend zu Schalter und Zugriff. Ohne beides startet kein Dienstprozess. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        val wanted = enabled && app.hasMediaAccess()
        if (wanted && connection == null) connect(app) else if (!wanted) disconnect(app)
    }

    private fun connect(app: Context) {
        val next = Connection(app)
        connection = next
        val bound = runCatching {
            app.bindService(Intent(app, NotesService::class.java), next, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (!bound) disconnect(app)
    }

    private fun disconnect(app: Context) {
        connection?.let { old ->
            connection = null
            runCatching { app.unbindService(old) }
        }
        _items.value = emptyList()
        Banners.onState(connected = false, urgent = false, launch = null)
    }

    private class Connection(private val app: Context) : ServiceConnection {
        var remote: INotesService? = null

        private val callback = object : INotesCallback.Stub() {
            override fun onNotes(notes: List<Bundle>?) {
                val list = notes.orEmpty().mapNotNull { runCatching { Note.from(it) }.getOrNull() }
                // Verspätetes von einer alten Verbindung zählt nicht mehr.
                handler.post { if (connection === this@Connection) _items.value = list }
            }

            override fun onState(connected: Boolean, urgent: Boolean, launch: PendingIntent?) {
                handler.post { if (connection === this@Connection) Banners.onState(connected, urgent, launch) }
            }
        }

        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (connection !== this) return
            remote = INotesService.Stub.asInterface(service)
            runCatching { remote?.register(callback) }
        }

        /** Dienstprozess beendet: Android startet ihn neu und ruft dann wieder onServiceConnected auf. */
        override fun onServiceDisconnected(name: ComponentName?) {
            if (connection !== this) return
            remote = null
            _items.value = emptyList()
            Banners.onState(connected = false, urgent = false, launch = null)
        }

        /** Diese Verbindung kommt nicht wieder, also eine neue aufbauen. */
        override fun onBindingDied(name: ComponentName?) {
            if (connection !== this) return
            disconnect(app)
            refresh(app)
        }
    }

    fun open(context: Context, note: Note) {
        val sent = runCatching {
            val intent = note.intent ?: return@runCatching false
            if (Build.VERSION.SDK_INT >= 34) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                intent.send(context, 0, null, null, null, null, options.toBundle())
            } else {
                intent.send()
            }
            true
        }.getOrDefault(false)
        if (sent && note.autoCancel) dismiss(note)
    }

    /**
     * Löst Knopf [actionIndex] der Mitteilung [noteKey] aus, bei Antworten mit [text]. [expectedTitle] =
     * Beschriftung, die der Nutzer angetippt hat (schützt, falls sich die Mitteilung inzwischen geändert hat).
     * Der Text wird weder protokolliert noch gespeichert.
     */
    suspend fun send(
        context: Context,
        noteKey: String,
        actionIndex: Int,
        text: String? = null,
        expectedTitle: String? = null,
    ): NoteSendResult = withContext(Dispatchers.Main.immediate) {
        val note = _items.value.firstOrNull { it.key == noteKey }
        checkNoteSend(note?.actions, actionIndex, text, expectedTitle)?.let { return@withContext it }
        val target = note?.target(actionIndex) ?: return@withContext NoteSendResult.GONE
        try {
            target.send(context, text)
            NoteSendResult.OK
        } catch (e: PendingIntent.CanceledException) {
            NoteSendResult.GONE // die App hat den Knopf zurückgezogen
        } catch (e: Exception) {
            NoteSendResult.FAILED
        }
    }

    fun dismiss(note: Note) = dismissAll(listOf(note))

    /** Entfernt genau die angezeigten Mitteilungen, nichts Ausgeblendetes. */
    fun dismissAll(notes: List<Note>) {
        runCatching { connection?.remote?.cancel(notes.map { it.key }.toTypedArray()) }
    }
}
