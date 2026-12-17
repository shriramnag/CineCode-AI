package ai.antigem.data.service

import ai.antigem.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.app.NotificationCompat

/**
 * Shared notification branding helper for CineCode-AI.
 *
 * Keeps `smallIcon` monochrome (`R.drawable.ic_notif_antigem` updated to CineCode-AI's
 * cinema-lens emblem) while attaching a compact cached full-color app badge as
 * `largeIcon` and applying CineCode-AI's cyan notification accent color.
 */
object CineCodeNotificationBrand {
    const val BRAND_COLOR: Int = 0xFF00C2FF.toInt()
    private const val LARGE_ICON_PX = 128

    @Volatile
    private var cachedLargeIcon: Bitmap? = null

    fun apply(
        builder: NotificationCompat.Builder,
        context: Context,
        includeLargeIcon: Boolean = true,
    ): NotificationCompat.Builder {
        runCatching { builder.setColor(BRAND_COLOR) }
        if (includeLargeIcon) {
            runCatching {
                largeIcon(context)?.let { bmp -> builder.setLargeIcon(bmp) }
            }
        }
        return builder
    }

    fun largeIcon(context: Context): Bitmap? {
        cachedLargeIcon?.takeIf { !it.isRecycled }?.let { return it }
        return synchronized(this) {
            cachedLargeIcon?.takeIf { !it.isRecycled }?.let { return@synchronized it }
            runCatching {
                decodeCineCodeBadge(context)?.also { cachedLargeIcon = it }
            }.getOrNull()
        }
    }

    private fun decodeCineCodeBadge(context: Context): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground, opts)
            ?: BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground_cinecode, opts)
            ?: return null
        return try {
            val w = raw.width
            val h = raw.height
            if (w <= 0 || h <= 0) return null
            // Crop adaptive outer padding (observed opaque squircle sits at ~16%..84%) so logo fills the notification badge cleanly.
            val insetX = (w * 0.165f).toInt().coerceIn(0, w / 3)
            val insetY = (h * 0.165f).toInt().coerceIn(0, h / 3)
            val src = Rect(insetX, insetY, w - insetX, h - insetY)
            val out = Bitmap.createBitmap(LARGE_ICON_PX, LARGE_ICON_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val bounds = RectF(0f, 0f, LARGE_ICON_PX.toFloat(), LARGE_ICON_PX.toFloat())
            val radius = LARGE_ICON_PX * 0.24f
            val clip = Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawColor(0xFF0A0E17.toInt())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(raw, src, bounds, paint)
            canvas.restore()
            out
        } finally {
            raw.recycle()
        }
    }
}
