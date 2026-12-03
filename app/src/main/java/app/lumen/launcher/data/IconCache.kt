package app.lumen.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** Ergebnis für Linien-Icons: das monochrome Icon-Layer der App (Android 13+) oder keins. */
sealed interface MonoIcon {
    class Ready(val bitmap: ImageBitmap) : MonoIcon
    data object None : MonoIcon
}

/**
 * Icons werden einmal off-main gerendert, in eine HARDWARE-Bitmap (liegt direkt im GPU-Speicher,
 * kein Upload beim Scrollen) kopiert und in einem LRU-Cache gehalten.
 * peek…() ist synchron → bereits geladene Icons erscheinen im allerersten Frame, ohne Flackern.
 */
class IconCache(context: Context) {

    private val densityDpi = context.resources.displayMetrics.densityDpi
    private val sizePx = (56 * context.resources.displayMetrics.density).roundToInt()

    private val color = object : LruCache<String, ImageBitmap>(maxBytes()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val mono = object : LruCache<String, ImageBitmap>(maxBytes() / 2) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val noMono: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // ---------- Farbige Original-Icons ----------

    fun peek(app: AppEntry): ImageBitmap? = color.get(app.key)

    suspend fun get(app: AppEntry): ImageBitmap? =
        color.get(app.key) ?: withContext(Dispatchers.IO) {
            color.get(app.key) ?: renderColor(app)?.also { color.put(app.key, it) }
        }

    // ---------- Linien-Icons (werden in der UI eingefärbt) ----------

    fun peekMono(app: AppEntry): MonoIcon? = when {
        app.key in noMono -> MonoIcon.None
        else -> mono.get(app.key)?.let(MonoIcon::Ready)
    }

    suspend fun getMono(app: AppEntry): MonoIcon =
        peekMono(app) ?: withContext(Dispatchers.IO) {
            val bitmap = renderMono(app)
            if (bitmap == null) {
                noMono += app.key
                MonoIcon.None
            } else {
                mono.put(app.key, bitmap)
                MonoIcon.Ready(bitmap)
            }
        }

    fun evictPackage(packageName: String) {
        val prefix = "$packageName/"
        color.snapshot().keys.filter { it.startsWith(prefix) }.forEach { color.remove(it) }
        mono.snapshot().keys.filter { it.startsWith(prefix) }.forEach { mono.remove(it) }
        noMono.removeAll { it.startsWith(prefix) }
    }

    private fun renderColor(app: AppEntry): ImageBitmap? = try {
        val drawable = app.info.getBadgedIcon(densityDpi)
        drawable.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).toGpu()
    } catch (t: Throwable) {
        null
    }

    private fun renderMono(app: AppEntry): ImageBitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            val layer = (app.info.getIcon(densityDpi) as? AdaptiveIconDrawable)?.monochrome ?: return null
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            // Adaptive Layer sind 108 Einheiten groß, sichtbar sind die inneren 72 → 25 % Überstand je Seite.
            val inset = (sizePx * 0.25f).roundToInt()
            layer.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
            layer.draw(Canvas(bitmap))
            bitmap.toGpu()
        } catch (t: Throwable) {
            null
        }
    }

    private fun Bitmap.toGpu(): ImageBitmap {
        val gpu = copy(Bitmap.Config.HARDWARE, false) ?: also { it.prepareToDraw() }
        return gpu.asImageBitmap()
    }

    private fun maxBytes(): Int =
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(48L * 1024 * 1024).toInt()
}
