package com.example.spotifywidgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.view.KeyEvent
import android.widget.RemoteViews

class SpotifyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (SpotifyNotificationService.isServiceRunning) {
            requestServiceRefresh(context)
            return
        }
        renderFallbackWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        if (SpotifyNotificationService.isServiceRunning) {
            requestServiceRefresh(context)
        } else {
            renderFallbackWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            "ACTION_PLAY_PAUSE" -> sendMediaCommand(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "ACTION_NEXT" -> sendMediaCommand(context, KeyEvent.KEYCODE_MEDIA_NEXT)
            "ACTION_PREVIOUS" -> sendMediaCommand(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            WidgetPrefs.ACTION_SETTINGS_UPDATED -> {
                if (!SpotifyNotificationService.isServiceRunning) {
                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(ComponentName(context, SpotifyWidgetProvider::class.java))
                    if (ids.isNotEmpty()) {
                        renderFallbackWidgets(context, manager, ids)
                    }
                }
            }
        }
    }

    private fun renderFallbackWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val settings = WidgetPrefs.load(context)
        for (appWidgetId in appWidgetIds) {
            WidgetRenderer.renderWidget(
                context = context,
                appWidgetManager = appWidgetManager,
                appWidgetId = appWidgetId,
                title = "Not Playing",
                artist = "Open Spotify",
                albumArt = null,
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L,
                wavePhase = 0f,
                settings = settings
            )
        }
    }

    private fun requestServiceRefresh(context: Context) {
        val refreshIntent = Intent(WidgetPrefs.ACTION_REFRESH_WIDGET).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(refreshIntent)
    }

    private fun sendMediaCommand(context: Context, keyCode: Int) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    companion object {
        fun setupIntents(context: Context, views: RemoteViews) {
            val playIntent = Intent("com.example.spotifywidgets.DIRECT_PLAY_PAUSE").apply {
                setPackage(context.packageName)
            }
            val playPending = PendingIntent.getBroadcast(
                context, 0, playIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_play_pause, playPending)

            val nextIntent = Intent("com.example.spotifywidgets.DIRECT_NEXT").apply {
                setPackage(context.packageName)
            }
            val nextPending = PendingIntent.getBroadcast(
                context, 0, nextIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_next, nextPending)

            val prevIntent = Intent("com.example.spotifywidgets.DIRECT_PREVIOUS").apply {
                setPackage(context.packageName)
            }
            val prevPending = PendingIntent.getBroadcast(
                context, 0, prevIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_prev, prevPending)

            val launchIntent = context.packageManager.getLaunchIntentForPackage("com.spotify.music")
            if (launchIntent != null) {
                val pendingIntent = PendingIntent.getActivity(
                    context, 0, launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }

            val nowPlayingIntent = Intent("com.spotify.mobile.android.ui.action.player.SHOW").apply {
                component = ComponentName("com.spotify.music", "com.spotify.music.MainActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val albumPendingIntent = PendingIntent.getActivity(
                context, 1, nowPlayingIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.album_art, albumPendingIntent)
        }
    }
}
