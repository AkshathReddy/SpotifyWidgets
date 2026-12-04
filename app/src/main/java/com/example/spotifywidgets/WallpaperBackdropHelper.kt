package com.example.spotifywidgets

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.core.graphics.ColorUtils
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class WallpaperAccessState {
    CUSTOM_IMAGE,
    SYSTEM_WALLPAPER,
    SYSTEM_BLOCKED_OR_UNAVAILABLE
}

data class WallpaperBitmapResult(
    val bitmap: Bitmap?,
    val accessState: WallpaperAccessState
)

object WallpaperBackdropHelper {

    private const val CUSTOM_WALLPAPER_FILENAME = "custom_widget_wallpaper.jpg"
    private const val MAX_STORED_DIM_PX = 1600

    @Volatile
    private var cachedCustomBitmap: Bitmap? = null

    @Volatile
    private var cachedCustomTimestamp: Long = -1L

    fun hasCustomWallpaper(context: Context): Boolean {
        val file = File(context.applicationContext.filesDir, CUSTOM_WALLPAPER_FILENAME)
        return file.exists() && file.length() > 0L
    }

    fun clearCustomWallpaper(context: Context) {
        val file = File(context.applicationContext.filesDir, CUSTOM_WALLPAPER_FILENAME)
        if (file.exists()) {
            file.delete()
        }
        cachedCustomBitmap = null
        cachedCustomTimestamp = -1L
    }

    fun saveCustomWallpaperFromUri(context: Context, uri: Uri): Boolean {
        val appCtx = context.applicationContext
        val resolver = appCtx.contentResolver
        return try {
            val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width.coerceAtLeast(1)
                    val h = info.size.height.coerceAtLeast(1)
                    val maxDim = max(w, h)
                    if (maxDim > MAX_STORED_DIM_PX) {
                        val scale = MAX_STORED_DIM_PX.toFloat() / maxDim.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                decodeLegacyBitmap(resolver, uri)
            } ?: return false

            val target = File(appCtx.filesDir, CUSTOM_WALLPAPER_FILENAME)
            val tmp = File(appCtx.filesDir, "$CUSTOM_WALLPAPER_FILENAME.tmp")
            FileOutputStream(tmp).use { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (target.exists()) {
                target.delete()
            }
            if (!tmp.renameTo(target)) {
                decoded.recycle()
                return false
            }

            // Reload clean bitmap from saved file so cached copy matches disk bytes
            val persisted = BitmapFactory.decodeFile(target.absolutePath) ?: decoded
            if (persisted !== decoded) {
                decoded.recycle()
            }
            cachedCustomBitmap = persisted
            cachedCustomTimestamp = target.lastModified()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeLegacyBitmap(resolver: android.content.ContentResolver, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_STORED_DIM_PX)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = resolver.openInputStream(uri)?.use { stream ->
            try {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
        } ?: ExifInterface.ORIENTATION_NORMAL

        return applyExifOrientation(decoded, orientation)
    }

    fun loadWallpaperSource(context: Context): WallpaperBitmapResult {
        val appCtx = context.applicationContext
        val file = File(appCtx.filesDir, CUSTOM_WALLPAPER_FILENAME)
        if (file.exists() && file.length() > 0L) {
            val modified = file.lastModified()
            val cached = cachedCustomBitmap
            if (cached != null && !cached.isRecycled && cachedCustomTimestamp == modified) {
                return WallpaperBitmapResult(cached, WallpaperAccessState.CUSTOM_IMAGE)
            }
            val decoded = try {
                BitmapFactory.decodeFile(file.absolutePath)
            } catch (_: Exception) {
                null
            }
            if (decoded != null) {
                cachedCustomBitmap = decoded
                cachedCustomTimestamp = modified
                return WallpaperBitmapResult(decoded, WallpaperAccessState.CUSTOM_IMAGE)
            }
        }

        // On Android 13+, WallpaperManager.peekDrawable/getDrawable is privacy-blocked or returns
        // a generic OS default placeholder rather than the user's real wallpaper.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return WallpaperBitmapResult(null, WallpaperAccessState.SYSTEM_BLOCKED_OR_UNAVAILABLE)
        }

        return try {
            val wm = WallpaperManager.getInstance(appCtx)
            if (wm.wallpaperInfo != null) {
                return WallpaperBitmapResult(null, WallpaperAccessState.SYSTEM_BLOCKED_OR_UNAVAILABLE)
            }
            val drawable = wm.peekDrawable() ?: wm.drawable
            val bmp = drawableToScaledBitmap(drawable)
            if (bmp != null) {
                WallpaperBitmapResult(bmp, WallpaperAccessState.SYSTEM_WALLPAPER)
            } else {
                WallpaperBitmapResult(null, WallpaperAccessState.SYSTEM_BLOCKED_OR_UNAVAILABLE)
            }
        } catch (_: SecurityException) {
            WallpaperBitmapResult(null, WallpaperAccessState.SYSTEM_BLOCKED_OR_UNAVAILABLE)
        } catch (_: Exception) {
            WallpaperBitmapResult(null, WallpaperAccessState.SYSTEM_BLOCKED_OR_UNAVAILABLE)
        }
    }

    /**
     * Maps [wallpaper] onto the device's screen aspect ratio (matching launcher center-crop),
     * then extracts the slice behind a widget of size [widgetWidthPx] x [widgetHeightPx] positioned
     * at normalized ([offsetX], [offsetY]) within the screen, scaled to [targetOutW] x [targetOutH].
     */
    fun cropWallpaperSlice(
        wallpaper: Bitmap,
        screenW: Int,
        screenH: Int,
        widgetWidthPx: Float,
        widgetHeightPx: Float,
        offsetX: Float,
        offsetY: Float,
        targetOutW: Int,
        targetOutH: Int
    ): Bitmap {
        val imgW = wallpaper.width.coerceAtLeast(1).toFloat()
        val imgH = wallpaper.height.coerceAtLeast(1).toFloat()
        val safeScreenW = screenW.coerceAtLeast(1).toFloat()
        val safeScreenH = screenH.coerceAtLeast(1).toFloat()

        val screenAspect = safeScreenW / safeScreenH
        val imgAspect = imgW / imgH

        val mappedW: Float
        val mappedH: Float
        val mappedLeft: Float
        val mappedTop: Float
        if (imgAspect > screenAspect) {
            mappedH = imgH
            mappedW = imgH * screenAspect
            mappedLeft = (imgW - mappedW) * 0.5f
            mappedTop = 0f
        } else {
            mappedW = imgW
            mappedH = imgW / screenAspect
            mappedLeft = 0f
            mappedTop = (imgH - mappedH) * 0.5f
        }

        val fracW = (widgetWidthPx / safeScreenW).coerceIn(0.22f, 0.96f)
        val fracH = (widgetHeightPx / safeScreenH).coerceIn(0.06f, 0.72f)
        val cropW = (mappedW * fracW).coerceAtLeast(12f)
        val cropH = (mappedH * fracH).coerceAtLeast(12f)

        val slackX = (mappedW - cropW).coerceAtLeast(0f)
        val slackY = (mappedH - cropH).coerceAtLeast(0f)
        val left = (mappedLeft + slackX * offsetX.coerceIn(0f, 1f)).roundToInt().coerceIn(0, max(0, wallpaper.width - 1))
        val top = (mappedTop + slackY * offsetY.coerceIn(0f, 1f)).roundToInt().coerceIn(0, max(0, wallpaper.height - 1))
        val right = (left + cropW.roundToInt()).coerceIn(left + 1, wallpaper.width)
        val bottom = (top + cropH.roundToInt()).coerceIn(top + 1, wallpaper.height)

        val outW = targetOutW.coerceIn(24, 256)
        val outH = targetOutH.coerceIn(24, 256)
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(wallpaper, Rect(left, top, right, bottom), Rect(0, 0, outW, outH), paint)
        return out
    }

    fun isBitmapDark(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true
        val stepX = max(1, w / 8)
        val stepY = max(1, h / 8)
        var lumSum = 0.0
        var count = 0
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                lumSum += ColorUtils.calculateLuminance(bitmap.getPixel(x, y))
                count++
                x += stepX
            }
            y += stepY
        }
        val avgLum = if (count > 0) lumSum / count else 0.2
        return avgLum < 0.52
    }

    private fun drawableToScaledBitmap(drawable: Drawable?): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            val maxDim = max(src.width, src.height)
            if (maxDim <= MAX_STORED_DIM_PX) return src
            val scale = MAX_STORED_DIM_PX.toFloat() / maxDim.toFloat()
            return Bitmap.createScaledBitmap(
                src,
                (src.width * scale).roundToInt().coerceAtLeast(1),
                (src.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
        }
        val rawW = drawable.intrinsicWidth.takeIf { it > 0 } ?: 1080
        val rawH = drawable.intrinsicHeight.takeIf { it > 0 } ?: 1920
        val maxDim = max(rawW, rawH)
        val scale = if (maxDim > MAX_STORED_DIM_PX) MAX_STORED_DIM_PX.toFloat() / maxDim else 1f
        val outW = (rawW * scale).roundToInt().coerceAtLeast(1)
        val outH = (rawH * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, outW, outH)
        drawable.draw(canvas)
        return bitmap
    }

    private fun computeSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        var halfW = width / 2
        var halfH = height / 2
        while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (transformed != bitmap) bitmap.recycle()
            transformed
        } catch (_: Exception) {
            bitmap
        }
    }
}
