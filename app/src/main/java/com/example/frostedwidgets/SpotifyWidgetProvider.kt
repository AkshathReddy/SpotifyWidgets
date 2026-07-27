package com.example.frostedwidgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.widget.RemoteViews

class SpotifyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_spotify)
            setupIntents(context, views)
            
            // Generate fallback background for default state
            val density = context.resources.displayMetrics.density
            val pxWidth = (300 * density).toInt()
            val pxHeight = (120 * density).toInt()
            val gradientBitmap = Bitmap.createBitmap(pxWidth, pxHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(gradientBitmap)
            val paint = Paint().apply { isAntiAlias = true }
            paint.shader = LinearGradient(0f, 0f, pxWidth.toFloat(), pxHeight.toFloat(), Color.parseColor("#990011"), Color.parseColor("#0a0000"), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(RectF(0f, 0f, pxWidth.toFloat(), pxHeight.toFloat()), 24f * density, 24f * density, paint)
            views.setImageViewBitmap(R.id.background_image, gradientBitmap)

            // Generate fallback logo with rounded corners
            val defaultArt = BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground)
            if (defaultArt != null) {
                val artSizePx = (128 * density).toInt()
                val scaledArt = Bitmap.createScaledBitmap(defaultArt, artSizePx, artSizePx, true)
                val roundedArt = Bitmap.createBitmap(scaledArt.width, scaledArt.height, Bitmap.Config.ARGB_8888)
                val roundedCanvas = Canvas(roundedArt)
                val roundedPaint = Paint().apply { isAntiAlias = true }
                roundedCanvas.drawRoundRect(RectF(0f, 0f, scaledArt.width.toFloat(), scaledArt.height.toFloat()), 16f * density, 16f * density, roundedPaint)
                roundedPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                roundedCanvas.drawBitmap(scaledArt, 0f, 0f, roundedPaint)
                views.setImageViewBitmap(R.id.album_art, roundedArt)
            }
            
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            "ACTION_PLAY_PAUSE" -> sendMediaCommand(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "ACTION_NEXT" -> sendMediaCommand(context, KeyEvent.KEYCODE_MEDIA_NEXT)
            "ACTION_PREVIOUS" -> sendMediaCommand(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    private fun sendMediaCommand(context: Context, keyCode: Int) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val eventDown = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        audioManager.dispatchMediaKeyEvent(eventDown)
        val eventUp = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        audioManager.dispatchMediaKeyEvent(eventUp)
    }

    companion object {
        fun setupIntents(context: Context, views: RemoteViews) {
            val playIntent = Intent("com.example.frostedwidgets.DIRECT_PLAY_PAUSE")
            playIntent.setPackage(context.packageName)
            val playPending = PendingIntent.getBroadcast(context, 0, playIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.btn_play_pause, playPending)

            val nextIntent = Intent("com.example.frostedwidgets.DIRECT_NEXT")
            nextIntent.setPackage(context.packageName)
            val nextPending = PendingIntent.getBroadcast(context, 0, nextIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.btn_next, nextPending)

            val prevIntent = Intent("com.example.frostedwidgets.DIRECT_PREVIOUS")
            prevIntent.setPackage(context.packageName)
            val prevPending = PendingIntent.getBroadcast(context, 0, prevIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.btn_prev, prevPending)

            // Intent to open Spotify on root click
            val launchIntent = context.packageManager.getLaunchIntentForPackage("com.spotify.music")
            if (launchIntent != null) {
                val pendingIntent = PendingIntent.getActivity(
                    context, 0, launchIntent, 
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
        }
    }
}
