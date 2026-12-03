package app.lumen.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import app.lumen.launcher.data.Feature
import app.lumen.launcher.ui.LauncherRoot
import app.lumen.launcher.ui.LauncherViewModel
import app.lumen.launcher.ui.LumenMotion
import app.lumen.launcher.ui.effects.EffectIdle
import app.lumen.launcher.ui.setLumenContent

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()
    private var wasStopped = false

    /** true zwischen onStart und onResume, wenn man gerade aus einer anderen App zurückkommt. */
    private var returning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate()
        updateMotion()
        setLumenContent { LauncherRoot(viewModel) }
        viewModel.refreshWeather()
    }

    /** Nur beobachten (nichts verbrauchen): Berührungen halten die Saison-Deko wach, siehe IdleGate. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        EffectIdle.activity(SystemClock.uptimeMillis())
        return super.dispatchTouchEvent(event)
    }

    /** Home-Taste/-Geste. Kommt auch, wenn man aus einer App heraus Home drückt. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            EffectIdle.activity(SystemClock.uptimeMillis())
            // Android pausiert die Activity kurz vor onNewIntent – auf RESUMED zu prüfen, wäre nie wahr.
            // War Lumen schon sichtbar, wird animiert; aus einer anderen App heraus ist die Uhr sofort da.
            val visible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            viewModel.onHomePressed(animate = visible && !returning)
        }
    }

    override fun onStart() {
        super.onStart()
        updateMotion() // kann sich in den Android-Einstellungen geändert haben
        if (wasStopped) viewModel.onReturnedHome()
        returning = wasStopped
        wasStopped = false
    }

    private fun updateMotion() = LumenMotion.update(this, Feature.OWN_MOTION in viewModel.features.value)

    override fun onResume() {
        super.onResume()
        returning = false
        EffectIdle.activity(SystemClock.uptimeMillis())
    }

    override fun onStop() {
        super.onStop()
        wasStopped = true
        viewModel.onLeftHome()
    }

    /** Wählt den Display-Modus mit der höchsten Bildrate bis 120 Hz bei gleicher Auflösung (144 Hz kostet nur Akku). */
    private fun requestHighestRefreshRate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val display = display ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .filter { it.refreshRate <= 121f }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }
}
