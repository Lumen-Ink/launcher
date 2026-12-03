package app.lumen.launcher.ui

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat

/**
 * Derselbe Vorhang wie beim Sperren in Lumen, aber als Fenster über allen Apps (Standby-Taste).
 * Er bleibt nie hängen: Er verschwindet, sobald das Display aus ist, spätestens nach [MAX_MS].
 * Nur im Main-Thread verwenden.
 */
object PowerCurtain {
    private const val CLOSE_MS = 240f
    private const val MAX_MS = 1_500L

    /** Manche Apps (Android-Einstellungen, Banking) blenden fremde Fenster aus. Dann wird ohne Animation gesperrt. */
    private const val HIDDEN_MS = 450L

    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { hide() }
    private val hidden = Runnable { view?.close() }
    private var view: CurtainView? = null
    private var receiver: BroadcastReceiver? = null

    /** @return false, wenn sich das Fenster nicht anzeigen lässt. Dann wird [onClosed] nie aufgerufen. */
    fun show(context: Context, onClosed: () -> Unit): Boolean {
        hide()
        val app = context.applicationContext
        val windows = app.getSystemService(WindowManager::class.java) ?: return false
        val curtain = CurtainView(app, onClosed)
        if (runCatching { windows.addView(curtain, params(windows)) }.isFailure) return false
        view = curtain
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = hide()
        }
        receiver = screenOff
        ContextCompat.registerReceiver(app, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        handler.postDelayed(timeout, MAX_MS)
        handler.postDelayed(hidden, HIDDEN_MS)
        return true
    }

    fun hide() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(hidden)
        val old = view ?: return
        view = null
        runCatching { old.context.getSystemService(WindowManager::class.java).removeViewImmediate(old) }
        receiver?.let { runCatching { old.context.unregisterReceiver(it) } }
        receiver = null
    }

    private fun params(windows: WindowManager): WindowManager.LayoutParams {
        // Volle Displaygröße, damit auch die Ränder und die Navigationsleiste bedeckt sind.
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            windows.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            WindowManager.LayoutParams.MATCH_PARENT to WindowManager.LayoutParams.MATCH_PARENT
        }
        return WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            windowAnimations = 0
            title = "Lumen"
            if (Build.VERSION.SDK_INT >= 30) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
            }
        }
    }

    /** Läuft direkt über die Bildrate, weil Androids Animator-Einstellung hier nicht gelten soll. */
    @SuppressLint("ViewConstructor")
    private class CurtainView(context: Context, private val onClosed: () -> Unit) : View(context), Choreographer.FrameCallback {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        private val easing = PathInterpolator(0.4f, 0f, 0.2f, 1f)
        private val radius = 36f * resources.displayMetrics.density
        private var started = false
        private var closed = false
        private var start = 0L
        private var progress = 0f

        override fun onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this)
            super.onDetachedFromWindow()
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (start == 0L) start = frameTimeNanos
            val t = ((frameTimeNanos - start) / 1_000_000f / CLOSE_MS).coerceIn(0f, 1f)
            progress = easing.getInterpolation(t)
            invalidate()
            if (t < 1f) Choreographer.getInstance().postFrameCallback(this) else close()
        }

        /** Meldet genau einmal, dass gesperrt werden kann. */
        fun close() {
            if (closed) return
            closed = true
            onClosed()
        }

        override fun onDraw(canvas: Canvas) {
            // Erst ab dem ersten gezeichneten Bild zählen: Bis ein neues Fenster sichtbar ist, vergeht Zeit,
            // und die Animation wäre sonst teilweise schon vorbei.
            if (!started) {
                started = true
                Choreographer.getInstance().postFrameCallback(this)
            }
            val w = width.toFloat()
            val h = height.toFloat()
            val half = h / 2f + 1f
            val r = radius * (1f - progress)
            val edge = half * progress
            canvas.drawRoundRect(0f, edge - half - r, w, edge, r, r, paint)
            canvas.drawRoundRect(0f, h - edge, w, h - edge + half + r, r, r, paint)
        }
    }
}
