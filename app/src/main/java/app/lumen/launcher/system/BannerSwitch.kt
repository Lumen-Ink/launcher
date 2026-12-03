package app.lumen.launcher.system

import android.content.Context
import android.provider.Settings
import java.io.File
import java.io.FileOutputStream

/**
 * Stellt Androids Banner aus und wieder an. Wird von zwei Prozessen benutzt: von Lumen (siehe
 * [Banners]) und als Absicherung vom Mitteilungsdienst (":notes"), falls Lumen abstürzt.
 * Android startet Lumen nach einem Absturz nicht immer neu, dann blieben Banner sonst in allen
 * Apps aus, auch bei Anrufen.
 *
 * Gemerkt wird es in einer Datei statt in SharedPreferences: Die liest jeder Prozess nur einmal
 * ein und sähe Änderungen des anderen nicht.
 */
internal object BannerSwitch {
    private const val SETTING = "heads_up_notifications_enabled"

    private fun marker(context: Context) = File(context.noBackupFilesDir, "banners_hidden")

    /** @return true, wenn die Banner jetzt durch Lumen aus sind */
    fun hide(context: Context): Boolean {
        val current = runCatching { Settings.Global.getString(context.contentResolver, SETTING) }.getOrNull()
        // Wer Banner selbst ausgeschaltet hat, bei dem ändert Lumen nichts.
        if (current != "1") return false
        // Erst merken und wirklich auf den Speicher schreiben, dann umstellen.
        val marked = runCatching {
            FileOutputStream(marker(context)).use {
                it.write(1)
                it.fd.sync()
            }
        }.isSuccess
        if (!marked) return false
        if (write(context, "0")) return true
        marker(context).delete()
        return false
    }

    /** Ändert nur etwas, wenn Lumen die Banner ausgeschaltet hat. @return true, wenn sie danach sicher nicht durch Lumen aus sind */
    fun restore(context: Context): Boolean {
        val marker = marker(context)
        if (!marker.exists()) return true
        if (!write(context, "1")) return false // bleibt gemerkt, der nächste Versuch holt es nach
        marker.delete()
        return true
    }

    fun write(context: Context, value: String): Boolean =
        runCatching { Settings.Global.putString(context.contentResolver, SETTING, value) }.getOrDefault(false)
}
