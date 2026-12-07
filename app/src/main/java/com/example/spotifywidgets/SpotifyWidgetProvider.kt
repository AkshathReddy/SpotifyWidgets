package com.example.spotifywidgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews

class SpotifyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SpotifySessionController.requestServiceRebindIfNeeded(context)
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
        SpotifySessionController.requestServiceRebindIfNeeded(context)
        if (SpotifyNotificationService.isServiceRunning) {
            requestServiceRefresh(context)
        } else {
            renderFallbackWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val normalizedAction = when (intent.action) {
            "ACTION_PLAY_PAUSE",
            SpotifySessionController.ACTION_DIRECT_PLAY_PAUSE -> SpotifySessionController.ACTION_DIRECT_PLAY_PAUSE
            "ACTION_NEXT",
            SpotifySessionController.ACTION_DIRECT_NEXT -> SpotifySessionController.ACTION_DIRECT_NEXT
            "ACTION_PREVIOUS",
            SpotifySessionController.ACTION_DIRECT_PREVIOUS -> SpotifySessionController.ACTION_DIRECT_PREVIOUS
            else -> null
        }

        if (normalizedAction != null) {
            val handledImmediately = SpotifySessionController.dispatchCommand(context, normalizedAction)
            if (!handledImmediately || !SpotifyNotificationService.isServiceRunning) {
                scheduleWakeRefresh(context)
            }
            return
        }

        if (intent.action == SpotifySessionController.ACTION_TOGGLE_LYRICS) {
            val settings = WidgetPrefs.load(context)
            if (!settings.enableLyrics) return
            val nextShowing = !WidgetPrefs.isShowingLyrics(context)
            WidgetPrefs.setShowingLyrics(context, nextShowing)
            if (SpotifyNotificationService.isServiceRunning) {
                requestServiceRefresh(context)
            } else {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, SpotifyWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    renderFallbackWidgets(context, manager, ids)
                }
                if (nextShowing) {
                    val last = LastPlaybackStore.load(context)
                    if (last.hasRealTrack && LyricsRepository.getCached(last.title, last.artist) == null) {
                        val pendingResult = goAsync()
                        LyricsRepository.fetchIfNeeded(last.title, last.artist, last.durationMs) {
                            try {
                                val mgr = AppWidgetManager.getInstance(context.applicationContext)
                                val wIds = mgr.getAppWidgetIds(
                                    ComponentName(context.applicationContext, SpotifyWidgetProvider::class.java)
                                )
                                if (wIds.isNotEmpty()) {
                                    renderFallbackWidgets(context.applicationContext, mgr, wIds)
                                }
                            } finally {
                                pendingResult.finish()
                            }
                        }
                    }
                }
            }
            return
        }

        if (intent.action == WidgetPrefs.ACTION_SETTINGS_UPDATED) {
            SpotifySessionController.requestServiceRebindIfNeeded(context)
            if (!SpotifyNotificationService.isServiceRunning) {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, SpotifyWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    renderFallbackWidgets(context, manager, ids)
                }
            }
        }
    }

    private fun scheduleWakeRefresh(context: Context) {
        val appCtx = context.applicationContext
        val pendingResult = goAsync()
        val handler = Handler(Looper.getMainLooper())

        handler.postDelayed({
            try {
                SpotifySessionController.requestServiceRebindIfNeeded(appCtx)
                if (SpotifyNotificationService.isServiceRunning) {
                    requestServiceRefresh(appCtx)
                } else {
                    val controller = SpotifySessionController.findActiveSpotifyController(appCtx)
                    if (controller != null) {
                        val metadata = controller.metadata
                        val playbackState = controller.playbackState
                        val last = LastPlaybackStore.load(appCtx)
                        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: last.title
                        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: last.artist
                        val art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: last.albumArt
                        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)
                            ?.takeIf { it > 0L } ?: last.durationMs
                        val pos = playbackState?.position?.coerceAtLeast(0L) ?: last.positionMs
                        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING ||
                            playbackState?.state == PlaybackState.STATE_BUFFERING

                        val manager = AppWidgetManager.getInstance(appCtx)
                        val ids = manager.getAppWidgetIds(ComponentName(appCtx, SpotifyWidgetProvider::class.java))
                        val settings = WidgetPrefs.load(appCtx)
                        for (appWidgetId in ids) {
                            WidgetRenderer.renderWidget(
                                context = appCtx,
                                appWidgetManager = manager,
                                appWidgetId = appWidgetId,
                                title = title,
                                artist = artist,
                                albumArt = art,
                                isPlaying = isPlaying,
                                positionMs = pos,
                                durationMs = duration,
                                wavePhase = 0f,
                                settings = settings
                            )
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }, 700L)
    }

    private fun renderFallbackWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val settings = WidgetPrefs.load(context)
        val last = LastPlaybackStore.load(context)
        val controller = SpotifySessionController.findActiveSpotifyController(context)
        val metadata = controller?.metadata
        val playbackState = controller?.playbackState

        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: last.title
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: last.artist
        val albumArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: last.albumArt
        val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)
            ?.takeIf { it > 0L } ?: last.durationMs
        val positionMs = playbackState?.position?.coerceAtLeast(0L) ?: last.positionMs
        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
        val showLyrics = settings.enableLyrics && WidgetPrefs.isShowingLyrics(context)
        val cachedLyrics = if (showLyrics) LyricsRepository.getCached(title, artist) else null

        for (appWidgetId in appWidgetIds) {
            WidgetRenderer.renderWidget(
                context = context,
                appWidgetManager = appWidgetManager,
                appWidgetId = appWidgetId,
                title = title,
                artist = artist,
                albumArt = albumArt,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                wavePhase = 0f,
                settings = settings,
                showLyrics = showLyrics,
                lyrics = cachedLyrics
            )
        }
    }

    private fun requestServiceRefresh(context: Context) {
        val refreshIntent = Intent(WidgetPrefs.ACTION_REFRESH_WIDGET).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(refreshIntent)
    }

    companion object {
        private fun widgetActionPendingIntent(context: Context, action: String): PendingIntent {
            val intent = Intent(context, SpotifyWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun setupIntents(
            context: Context,
            views: RemoteViews,
            enableLyrics: Boolean = false
        ) {
            val playPending = widgetActionPendingIntent(context, SpotifySessionController.ACTION_DIRECT_PLAY_PAUSE)
            val nextPending = widgetActionPendingIntent(context, SpotifySessionController.ACTION_DIRECT_NEXT)
            val prevPending = widgetActionPendingIntent(context, SpotifySessionController.ACTION_DIRECT_PREVIOUS)

            views.setOnClickPendingIntent(R.id.btn_play_pause, playPending)
            views.setOnClickPendingIntent(R.id.btn_next, nextPending)
            views.setOnClickPendingIntent(R.id.btn_prev, prevPending)

            views.setOnClickPendingIntent(R.id.btn_top_play_pause, playPending)
            views.setOnClickPendingIntent(R.id.btn_top_next, nextPending)
            views.setOnClickPendingIntent(R.id.btn_top_prev, prevPending)

            views.setOnClickPendingIntent(R.id.btn_top_left_play_pause, playPending)
            views.setOnClickPendingIntent(R.id.btn_top_left_next, nextPending)
            views.setOnClickPendingIntent(R.id.btn_top_left_prev, prevPending)

            views.setOnClickPendingIntent(R.id.btn_art_play_pause, playPending)
            views.setOnClickPendingIntent(R.id.btn_art_next, nextPending)
            views.setOnClickPendingIntent(R.id.btn_art_prev, prevPending)

            val launchIntent = context.packageManager.getLaunchIntentForPackage("com.spotify.music")
                ?: context.packageManager.getLaunchIntentForPackage("com.spotify.lite")
            if (launchIntent != null) {
                val pendingIntent = PendingIntent.getActivity(
                    context, 0, launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }

            val albumPendingIntent = if (enableLyrics) {
                widgetActionPendingIntent(context, SpotifySessionController.ACTION_TOGGLE_LYRICS)
            } else {
                val nowPlayingIntent = Intent("com.spotify.mobile.android.ui.action.player.SHOW").apply {
                    component = ComponentName("com.spotify.music", "com.spotify.music.MainActivity")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                PendingIntent.getActivity(
                    context, 1, nowPlayingIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            views.setOnClickPendingIntent(R.id.album_art, albumPendingIntent)
        }
    }
}
