package app.lumen.launcher.system

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/*
 * Alles in dieser Datei läuft im Prozess ":notes", nicht in Lumen selbst.
 *
 * Grund: Android bindet den Mitteilungsdienst und hebt seinen Prozess damit auf Priorität 250.
 * Nothing OS ("Dragonite") friert bei jeder Home-Wischgeste Apps mit 250–899 ein, nimmt aber
 * Home-Apps (600) aus. Lief der Dienst in Lumen, hing der Startbildschirm deshalb rund 360 ms.
 *
 * Wichtig: Nur Lumen bindet sich an diesen Prozess, nie umgekehrt. Sonst stiege Lumen wieder auf 250.
 */

/**
 * Liest Mitteilungen nur, solange Lumen angemeldet ist – also nur, wenn sie dort eingeschaltet sind.
 * Nichts wird gespeichert, protokolliert oder verschickt. Läuft vollständig auf dem Hauptthread.
 */
private object NotesSource {
    private const val MAX = 40
    private val handler = Handler(Looper.getMainLooper())
    private val update = Runnable { push() }

    private var listener: NotificationListenerService? = null
    @Volatile
    private var callback: INotesCallback? = null
    private val urgent = HashSet<String>()

    fun attach(service: NotificationListenerService) {
        listener = service
        urgent.clear()
        runCatching { service.activeNotifications }.getOrNull().orEmpty().filter(::isUrgent).forEach { urgent += it.key }
        sendState(null)
        changed()
    }

    fun posted(sbn: StatusBarNotification?) {
        if (sbn != null) {
            if (!isUrgent(sbn)) {
                if (urgent.remove(sbn.key)) sendState(null)
            } else if (urgent.add(sbn.key)) {
                // Sofort, nicht erst nach der üblichen Pause. Jede Aktualisierung zählt nur einmal.
                sendState(sbn.notification.fullScreenIntent ?: sbn.notification.contentIntent)
            }
        }
        changed()
    }

    fun removed(sbn: StatusBarNotification?) {
        if (sbn != null && urgent.remove(sbn.key)) sendState(null)
        changed()
    }

    /** Anruf, klingelnder Wecker oder etwas, das sich selbst bildschirmfüllend zeigen will. */
    private fun isUrgent(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (n.fullScreenIntent != null || n.category == Notification.CATEGORY_CALL) return true
        if (n.category != Notification.CATEGORY_ALARM) return false
        // "Nächster Wecker um 7:00" ist auch ein Wecker, aber leise.
        val ranking = NotificationListenerService.Ranking()
        val known = runCatching { listener?.currentRanking?.getRanking(sbn.key, ranking) }.getOrNull() == true
        return !known || ranking.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    private fun sendState(launch: PendingIntent?) {
        runCatching { callback?.onState(listener != null, urgent.isNotEmpty(), launch) }
    }

    fun detach(service: NotificationListenerService) {
        if (listener !== service) return
        listener = null
        urgent.clear()
        sendState(null)
        changed()
    }

    fun register(context: Context, target: INotesCallback?) {
        val app = context.applicationContext
        handler.post {
            // Endet Lumen, kann es die Banner nicht mehr selbst zurückstellen. Das läuft direkt im
            // Binder-Thread, damit nichts davor in der Warteschlange steht. Hat sich inzwischen ein
            // neues Lumen angemeldet, hat es das bei seinem Start schon erledigt.
            val watching = target != null && runCatching {
                target.asBinder().linkToDeath({
                    val current = callback
                    if (current == null || current.asBinder() == target.asBinder()) BannerSwitch.restore(app)
                    handler.post { if (callback?.asBinder() == target.asBinder()) unregister() }
                }, 0)
            }.isSuccess
            // Ohne diese Absicherung keine Verbindung, und damit bleiben die Banner an.
            callback = target.takeIf { watching }
            handler.removeCallbacks(update)
            sendState(null)
            push()
        }
    }

    fun unregister() {
        callback = null
        handler.removeCallbacks(update)
    }

    /** Viele Änderungen kurz hintereinander werden zusammengefasst. */
    fun changed() {
        if (callback == null) return
        handler.removeCallbacks(update)
        handler.postDelayed(update, 150)
    }

    fun cancel(keys: Array<String>?) {
        if (keys.isNullOrEmpty()) return
        handler.post { runCatching { listener?.cancelNotifications(keys) } }
    }

    private fun push() {
        val target = callback ?: return
        runCatching { target.onNotes(read()) }
    }

    private fun read(): List<Bundle> {
        val service = listener ?: return emptyList()
        val active = runCatching { service.activeNotifications }.getOrNull().orEmpty()
        return active
            // Gruppen-Überschriften und Dauerhaftes (Musik, Downloads, Dienste) sind keine Neuigkeiten.
            .filter { it.isClearable && it.packageName != service.packageName }
            .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .sortedByDescending { it.postTime }
            .take(MAX)
            .mapNotNull { sbn -> runCatching { sbn.toNote()?.toBundle() }.getOrNull() }
    }

    private fun StatusBarNotification.toNote(): Note? {
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty().take(120)
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.trim().orEmpty().take(400)
        if (title.isEmpty() && text.isEmpty()) return null
        return Note(
            key, packageName, user, title, text, postTime, notification.contentIntent,
            autoCancel = notification.flags and Notification.FLAG_AUTO_CANCEL != 0,
            targets = ActionTarget.from(notification),
        )
    }
}

/**
 * Gibt dem Nutzer die Möglichkeit, Zugriff auf Media-Sessions zu erteilen ("Läuft gerade").
 * Mitteilungen liest er nur, wenn sie in Lumen eingeschaltet sind – siehe [NotesSource].
 */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() = NotesSource.attach(this)
    override fun onListenerDisconnected() = NotesSource.detach(this)
    override fun onNotificationPosted(sbn: StatusBarNotification?) = NotesSource.posted(sbn)
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = NotesSource.removed(sbn)

    override fun onDestroy() {
        NotesSource.detach(this)
        super.onDestroy()
    }
}

/** Verbindung zu Lumen. Nicht exportiert: Andere Apps kommen nicht daran. */
class NotesService : Service() {
    private val binder = object : INotesService.Stub() {
        override fun register(callback: INotesCallback?) = NotesSource.register(this@NotesService, callback)
        override fun cancel(keys: Array<String>?) = NotesSource.cancel(keys)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    /** Lumen hat die Mitteilungen ausgeschaltet oder wurde beendet. */
    override fun onDestroy() {
        BannerSwitch.restore(applicationContext) // zweite Absicherung, falls Lumen nicht mehr dazu kam
        NotesSource.unregister()
        super.onDestroy()
    }
}
