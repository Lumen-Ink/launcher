package app.lumen.launcher.system

import android.content.Context
import android.content.Intent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kleiner dauerhafter Log zur Fehlersuche. Liegt als Datei im App-Datenverzeichnis
 * und kann in den Einstellungen (Entwickler) geteilt werden – ganz ohne ADB.
 */
object DebugLog {

    private const val FILE_NAME = "lumen_debug.log"
    private val lock = Any()
    private var directory: File? = null

    /** Wird vom Entwicklermodus in den Einstellungen gesteuert. */
    @Volatile
    var enabled: Boolean = true
        private set

    fun init(context: Context, enabled: Boolean) {
        directory = context.applicationContext.filesDir
        this.enabled = enabled
        if (enabled) log("APP", "=== Lumen gestartet ===")
    }

    fun setEnabled(enabled: Boolean) {
        if (this.enabled == enabled) return
        log("APP", if (enabled) "=== Entwicklermodus AN ===" else "=== Entwicklermodus AUS ===")
        this.enabled = enabled
    }

    fun log(where: String, message: String) {
        if (!enabled) return
        val dir = directory ?: return
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        synchronized(lock) {
            runCatching {
                val file = File(dir, FILE_NAME)
                if (file.exists() && file.length() > 1_000_000L) file.writeText("") // Log begrenzen
                file.appendText("$stamp [$where] $message\n")
            }
        }
    }

    fun read(): String {
        val dir = directory ?: return "Kein Log-Verzeichnis initialisiert."
        return synchronized(lock) {
            runCatching { File(dir, FILE_NAME).readText() }.getOrDefault("Log konnte nicht gelesen werden.")
        }
    }

    fun file(): File? = directory?.let { File(it, FILE_NAME) }

    fun clear() {
        val dir = directory ?: return
        synchronized(lock) {
            runCatching { File(dir, FILE_NAME).writeText("") }
        }
    }

    fun share(context: Context) {
        val text = read().ifBlank { "Noch keine Log-Einträge." }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Lumen Debug-Log")
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(intent, "Lumen-Debug-Log teilen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
