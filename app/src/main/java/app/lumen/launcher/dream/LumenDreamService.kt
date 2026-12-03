package app.lumen.launcher.dream

import android.service.dreams.DreamService
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.lumen.launcher.LumenApp
import app.lumen.launcher.ui.dream.DreamScreen

/**
 * Lumens Ruhebildschirm (Android-"Bildschirmschoner", der Nutzer wählt ihn dort aus). Hält selbst keinen
 * Wakelock; Android entscheidet, wann er läuft. Ein DreamService ist keine Activity, deshalb bringt er für
 * Compose eigene Lifecycle- und SavedState-Besitzer mit.
 */
class LumenDreamService : DreamService(), LifecycleOwner, SavedStateRegistryOwner {

    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true // für Play/Pause; ein Tipp daneben beendet den Ruhebildschirm
        isFullscreen = true
        isScreenBright = false
        // Der Recomposer von Compose sucht die Besitzer an der Wurzel des Fensters.
        window.decorView.setViewTreeLifecycleOwner(this)
        window.decorView.setViewTreeSavedStateRegistryOwner(this)
        val settings = (application as LumenApp).settings
        setContentView(
            ComposeView(this).apply {
                setContent {
                    DreamScreen(
                        settings = settings,
                        onBrightness = { value -> window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = value } } },
                        onExit = ::finish,
                    )
                }
            }
        )
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStopped() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}
