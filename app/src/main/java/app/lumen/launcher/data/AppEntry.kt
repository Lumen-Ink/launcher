package app.lumen.launcher.data

import android.content.ComponentName
import android.content.pm.LauncherActivityInfo
import android.os.UserHandle
import androidx.compose.runtime.Immutable

/**
 * Eine startbare Activity. Suchschlüssel werden einmal beim Laden berechnet,
 * damit die Echtzeit-Suche pro Tastendruck nur noch String-Vergleiche macht.
 */
@Immutable
class AppEntry(
    val key: String,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val defaultSlab: Slab,
    internal val info: LauncherActivityInfo,
) {
    val searchKey: String = SearchIndex.normalize(label)
    val words: List<String> = SearchIndex.words(searchKey)
    val compact: String = words.joinToString("")
    val initials: String = words.joinToString("") { it.take(1) }

    override fun equals(other: Any?): Boolean =
        other is AppEntry && other.key == key && other.label == label

    override fun hashCode(): Int = 31 * key.hashCode() + label.hashCode()
}
