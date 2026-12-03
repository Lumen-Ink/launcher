package app.lumen.launcher.ui.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import app.lumen.launcher.R
import app.lumen.launcher.data.WallpaperStyle
import app.lumen.launcher.data.WallpaperTarget
import app.lumen.launcher.ui.effects.drawSeasonFrame
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.SlabColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Erzeugt Hintergrundbilder im Lumen-Stil aus dem aktiven Theme (inkl. Saison-Deko)
 * und setzt sie direkt als Sperrbildschirm- und/oder System-Hintergrund.
 *
 * Wichtig: Das Bild wird in der vom System erwarteten Größe gezeichnet und mit einem
 * expliziten Crop-Hinweis in Bildschirm-Seitenverhältnis gesetzt. So zoomt/schneidet
 * Android nichts weg, und alle Motive bleiben innerhalb einer sicheren Zone lesbar.
 */
object LumenWallpaper {

    fun render(
        context: Context,
        accent: AccentSet,
        style: WallpaperStyle,
        width: Int,
        height: Int,
        visible: RectF? = null,
    ): ImageBitmap {
        val image = ImageBitmap(width, height)
        val typeface = ResourcesCompat.getFont(context, R.font.archivo_black)
        val frame = visible ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
        // Partikelgrößen relativ zur sichtbaren Fläche (Vorschau = verkleinertes Vollbild).
        val density = Density(frame.width() / 412f)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
            translate(frame.left, frame.top) {
                val w = frame.width()
                val h = frame.height()
                when (style) {
                    WallpaperStyle.BANDS -> drawBands(accent, typeface, w, h)
                    WallpaperStyle.STACK -> drawStack(accent, typeface, w, h)
                    WallpaperStyle.LOGO -> drawLogo(accent, typeface, w, h)
                }
            }
            // Deko darf ruhig über den ganzen Bildschirm laufen.
            drawSeasonFrame(accent.effect, accent.effectAmount)
        }
        return image
    }

    /** Rendert in der vom WallpaperManager erwarteten Größe und setzt das Bild. Läuft im Hintergrund. */
    suspend fun apply(context: Context, accent: AccentSet, style: WallpaperStyle, target: WallpaperTarget): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching {
                val wm = WallpaperManager.getInstance(context)
                val (screenW, screenH) = screenSize(context)
                val rawW = wm.getDesiredMinimumWidth().takeIf { it > 0 } ?: screenW
                val rawH = wm.getDesiredMinimumHeight().takeIf { it > 0 } ?: screenH
                // Sehr große System-Wallpaper auf ein vernünftiges Maß begrenzen.
                val limit = 3840f
                val scale = minOf(1f, limit / rawW, limit / rawH)
                val bitmapW = (rawW * scale).roundToInt().coerceAtLeast(1)
                val bitmapH = (rawH * scale).roundToInt().coerceAtLeast(1)

                // Genau der Ausschnitt, den das System zeigen soll: zentriert im Screen-Format.
                val aspect = screenW.toFloat() / screenH
                val visibleW = minOf(bitmapW.toFloat(), bitmapH * aspect)
                val visibleH = visibleW / aspect
                val left = (bitmapW - visibleW) / 2f
                val top = (bitmapH - visibleH) / 2f
                val visible = RectF(left, top, left + visibleW, top + visibleH)
                val crop = Rect(
                    left.roundToInt(),
                    top.roundToInt(),
                    (left + visibleW).roundToInt(),
                    (top + visibleH).roundToInt(),
                )

                val bitmap = render(context, accent, style, bitmapW, bitmapH, visible).asAndroidBitmap()
                val which = when (target) {
                    WallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
                    WallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                    WallpaperTarget.BOTH -> WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM
                }
                wm.setBitmap(bitmap, crop, true, which)
                Unit
            }
        }

    private fun screenSize(context: Context): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            return minOf(bounds.width(), bounds.height()) to maxOf(bounds.width(), bounds.height())
        }
        val m = context.resources.displayMetrics
        return minOf(m.widthPixels, m.heightPixels) to maxOf(m.widthPixels, m.heightPixels)
    }

    // ---------- Motive ----------

    /** Wie der Startbildschirm: zwei Bänder + Tür-Platte, Wortlogo vollständig im mittleren Band. */
    private fun DrawScope.drawBands(accent: AccentSet, typeface: Typeface?, w: Float, h: Float) {
        drawRect(accent.top, size = Size(w, h * 0.40f))
        drawRect(accent.middle, topLeft = Offset(0f, h * 0.40f), size = Size(w, h * 0.34f))
        door(accent.bottom, top = h * 0.72f, w, h)

        val paint = heavy(typeface, SlabColors.Black)
        val word = accent.wordmark
        fitCapHeight(paint, word, h * 0.34f * 0.50f, maxWidth = w * 0.82f)
        val bounds = Rect()
        paint.getTextBounds(word, 0, word.length, bounds)
        val x = (w - bounds.width()) / 2f - bounds.left
        val y = h * 0.40f + h * 0.34f / 2f - (bounds.top + bounds.bottom) / 2f
        drawIntoCanvas { it.nativeCanvas.drawText(word, x, y, paint) }
    }

    /** Wie der App-Stapel: dunkler Grund, oben frei für die Uhr, unten die gestapelten Platten. */
    private fun DrawScope.drawStack(accent: AccentSet, typeface: Typeface?, w: Float, h: Float) {
        drawRect(SlabColors.Night)
        val p = accent.slabs
        val colors = listOf(
            p?.watch ?: SlabColors.Orange,
            p?.talk ?: SlabColors.Lavender,
            p?.make ?: SlabColors.Lime,
            p?.play ?: SlabColors.Sky,
            p?.system ?: SlabColors.Cream,
        )
        val strip = h * 0.072f
        val firstTop = h * 0.44f
        val radius = w * 0.07f
        colors.forEachIndexed { i, c ->
            val top = if (i == 0) firstTop else h - strip * (colors.size - i)
            drawRoundRect(c, topLeft = Offset(0f, top), size = Size(w, h - top + radius), cornerRadius = CornerRadius(radius, radius))
            if (i == 0) {
                val pad = w * 0.05f
                val gap = w * 0.025f
                val tile = (w - 2 * pad - 2 * gap) / 3f
                repeat(3) { k ->
                    drawRoundRect(
                        SlabColors.Black,
                        topLeft = Offset(pad + k * (tile + gap), top + strip * 1.1f),
                        size = Size(tile, tile * 0.94f),
                        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
                        style = Stroke(w * 0.004f),
                    )
                }
            }
        }
        val paint = heavy(typeface, SlabColors.Black)
        val word = accent.wordmark
        fitCapHeight(paint, word, w * 0.052f, maxWidth = w * 0.62f)
        val bounds = Rect()
        paint.getTextBounds(word, 0, word.length, bounds)
        drawIntoCanvas {
            it.nativeCanvas.drawText(word, w * 0.05f - bounds.left, firstTop + strip * 0.66f, paint)
        }
    }

    /** Vollflächig: oberes Theme-Band, großes Wortlogo groß und vollständig, unten die Tür. */
    private fun DrawScope.drawLogo(accent: AccentSet, typeface: Typeface?, w: Float, h: Float) {
        drawRect(accent.top)
        door(accent.bottom, top = h * 0.80f, w, h)
        val paint = heavy(typeface, SlabColors.Black)
        val word = accent.wordmark
        paint.textSize = 100f
        val measured = paint.measureText(word).coerceAtLeast(1f)
        paint.textSize = 100f * (w * 0.84f) / measured
        val bounds = Rect()
        paint.getTextBounds(word, 0, word.length, bounds)
        val x = (w - bounds.width()) / 2f - bounds.left
        val y = h * 0.52f - (bounds.top + bounds.bottom) / 2f
        drawIntoCanvas { it.nativeCanvas.drawText(word, x, y, paint) }
    }

    /** Tür-Platte mit runden oberen Ecken und Griff. */
    private fun DrawScope.door(color: Color, top: Float, w: Float, h: Float) {
        val r = w * 0.08f
        drawRoundRect(color, topLeft = Offset(0f, top), size = Size(w, h - top + r), cornerRadius = CornerRadius(r, r))
        val handleW = w * 0.1f
        val handleH = w * 0.011f
        drawRoundRect(
            SlabColors.Black,
            topLeft = Offset((w - handleW) / 2f, top + w * 0.035f),
            size = Size(handleW, handleH),
            cornerRadius = CornerRadius(handleH / 2, handleH / 2),
        )
    }

    private fun heavy(typeface: Typeface?, color: Color) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        this.color = color.toArgb()
        letterSpacing = -0.05f
    }

    /**
     * Schriftgröße so, dass die Oberlängen-Höhe [capHeight] ergibt – aber höchstens [maxWidth] breit,
     * damit auch lange Saison-Logos ("frohes fest") vollständig lesbar bleiben.
     */
    private fun fitCapHeight(paint: Paint, text: String, capHeight: Float, maxWidth: Float) {
        val b = Rect()
        paint.textSize = 100f
        paint.getTextBounds("l", 0, 1, b)
        paint.textSize = 100f * capHeight / b.height().coerceAtLeast(1)
        val width = paint.measureText(text)
        if (width > maxWidth) paint.textSize *= maxWidth / width
    }
}
