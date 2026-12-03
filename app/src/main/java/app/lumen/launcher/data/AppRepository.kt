package app.lumen.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.widget.Toast
import app.lumen.launcher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

/**
 * Liest alle startbaren Apps über LauncherApps – die Launcher-API des PackageManagers.
 * Sie liefert auch Arbeitsprofil-Apps und meldet Installationen/Updates per Callback.
 */
class AppRepository(private val context: Context) {

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    val icons = IconCache(context)

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
    }

    fun start() {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        scope.launch {
            for (request in refreshRequests) {
                load()
                delay(250) // Installations-Bursts (mehrere Callbacks) zusammenfassen
            }
        }
        refresh()
    }

    fun refresh() {
        refreshRequests.trySend(Unit)
    }

    private fun changed(packageName: String) {
        icons.evictPackage(packageName)
        refresh()
    }

    private suspend fun load() = withContext(Dispatchers.IO) {
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val entries = userManager.userProfiles.flatMap { user ->
            val serial = userManager.getSerialNumberForUser(user)
            runCatching { launcherApps.getActivityList(null, user) }
                .getOrDefault(emptyList())
                .map { info ->
                    AppEntry(
                        key = "${info.componentName.flattenToShortString()}#$serial",
                        label = info.label.toString().trim(),
                        component = info.componentName,
                        user = user,
                        defaultSlab = SlabClassifier.classify(info.applicationInfo),
                        info = info,
                    )
                }
        }
            .filter { it.component.packageName != context.packageName }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }

        _apps.value = entries

        // Nur die Icons der ersten Seite vorwärmen – 40 parallele Decodes ruckeln beim Start.
        coroutineScope { entries.take(12).forEach { launch { icons.get(it) } } }
    }

    fun launch(app: AppEntry, sourceBounds: Rect?, options: Bundle?) {
        try {
            launcherApps.startMainActivity(app.component, app.user, sourceBounds, options)
        } catch (e: Exception) {
            Toast.makeText(context, R.string.launch_failed, Toast.LENGTH_SHORT).show()
            refresh()
        }
    }

    fun openDetails(app: AppEntry) {
        runCatching { launcherApps.startAppDetailsActivity(app.component, app.user, null, null) }
    }

    fun uninstall(app: AppEntry) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.component.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
