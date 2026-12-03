package app.lumen.launcher.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import app.lumen.launcher.R
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.SlabColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Cover für die System-Media-Benachrichtigung – und damit auch für das Media-Widget
 * auf dem Sperrbildschirm. Wird lokal aus dem aktiven Theme gezeichnet: kein Netzwerk,
 * keine fremde Optik.
 */
object LumenCover {
    private const val SIZE = 512

    suspend fun bytes(context: Context, accent: AccentSet): ByteArray? = withContext(Dispatchers.Default) {
        runCatching {
            val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            // Drei Bänder wie auf dem Startbildschirm: oben, Mitte, Tür.
            val midTop = SIZE * 0.43f
            val midBottom = SIZE * 0.78f
            canvas.drawColor(accent.top.toArgb())
            paint.color = accent.middle.toArgb()
            canvas.drawRect(0f, midTop, SIZE.toFloat(), midBottom, paint)

            val r = SIZE * 0.07f
            paint.color = accent.bottom.toArgb()
            canvas.drawPath(Path().apply {
                moveTo(0f, midBottom + r)
                quadTo(0f, midBottom, r, midBottom)
                lineTo(SIZE - r, midBottom)
                quadTo(SIZE.toFloat(), midBottom, SIZE.toFloat(), midBottom + r)
                lineTo(SIZE.toFloat(), SIZE.toFloat())
                lineTo(0f, SIZE.toFloat())
                close()
            }, paint)

            val word = accent.wordmark
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = ResourcesCompat.getFont(context, R.font.archivo_black)
                color = SlabColors.Black.toArgb()
                letterSpacing = -0.05f
            }
            val bounds = Rect()
            text.textSize = 100f
            text.getTextBounds("l", 0, 1, bounds)
            text.textSize = 100f * (midBottom - midTop) * 0.46f / bounds.height().coerceAtLeast(1)
            text.getTextBounds(word, 0, word.length, bounds)
            if (bounds.width() > SIZE * 0.84f) text.textSize *= SIZE * 0.84f / bounds.width()
            text.getTextBounds(word, 0, word.length, bounds)
            val x = (SIZE - bounds.width()) / 2f - bounds.left
            val y = midTop + (midBottom - midTop) / 2f - (bounds.top + bounds.bottom) / 2f
            canvas.drawText(word, x, y, text)

            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        }.getOrNull()
    }
}
