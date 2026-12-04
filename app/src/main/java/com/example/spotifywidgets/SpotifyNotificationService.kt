package com.example.spotifywidgets

import android.app.Notification
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import kotlin.math.PI
import kotlin.math.max

class SpotifyNotificationService : NotificationListenerService() {

    companion object {
        @Volatile
        var isServiceRunning: Boolean = false
            private set

        private const val STRAIGHT_TICK_MS = 1000L
        private const val ANIMATED_TICK_MS = 40L // 25 fps max practical IPC rate
        private const val PHASE_STEP_RAD = 0.18f
    }

    private var mediaController: MediaController? = null

    private var lastTitle: String = "Not Playing"
    private var lastArtist: String = "Open Spotify"
    private var lastAlbumArt: Bitmap? = null
    private var lastMediaId: String? = null
    private var lastDurationMs: Long = 0L
    private var lastRenderedSecond: Long = -1L
    private var lastFullUpdateElapsed: Long = 0L
    private var wavePhase: Float = 0f
    private var lastColors: WidgetColors = WidgetColors(
        color1 = Color.parseColor("#990011"),
        color2 = Color.parseColor("#0A0000"),
        color3 = Color.parseColor("#2A0005"),
        textColor = Color.WHITE,
        subTextColor = Color.parseColor("#DDDDDD"),
        buttonColor = Color.WHITE,
        progressFillColor = Color.WHITE,
        progressTrackColor = Color.argb(65, 255, 255, 255)
    )

    private val progressHandler = Handler(Looper.getMainLooper())
    private var isTickerActive = false
    private var isScreenInteractive = true

    private val progressRunnable = object : Runnable {
        override fun run() {
            if (!isTickerActive || !isScreenInteractive) return
            val settings = WidgetPrefs.load(this@SpotifyNotificationService)
            val playbackState = mediaController?.playbackState
            val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
            if (!settings.showProgressBar || !isPlaying) {
                isTickerActive = false
                return
            }

            // Yield briefly right after a full widget update so button presses stay snappy
            val nowElapsed = SystemClock.elapsedRealtime()
            if (nowElapsed - lastFullUpdateElapsed >= ANIMATED_TICK_MS) {
                if (settings.progressStyle.isAnimated) {
                    wavePhase = (wavePhase + PHASE_STEP_RAD * settings.animationSpeed) % (2f * PI.toFloat())
                }

                val positionMs = computeCurrentPositionMs(playbackState, lastDurationMs)
                val currentSecond = positionMs / 1000L
                val updateTimestamps = currentSecond != lastRenderedSecond
                if (updateTimestamps) {
                    lastRenderedSecond = currentSecond
                }

                val appWidgetManager = AppWidgetManager.getInstance(this@SpotifyNotificationService)
                val componentName = ComponentName(this@SpotifyNotificationService, SpotifyWidgetProvider::class.java)
                val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
                if (appWidgetIds.isEmpty()) {
                    isTickerActive = false
                    return
                }

                for (appWidgetId in appWidgetIds) {
                    WidgetRenderer.updateProgressOnly(
                        context = this@SpotifyNotificationService,
                        appWidgetManager = appWidgetManager,
                        appWidgetId = appWidgetId,
                        positionMs = positionMs,
                        durationMs = lastDurationMs,
                        wavePhase = wavePhase,
                        colors = lastColors,
                        settings = settings,
                        updateTimestamps = updateTimestamps
                    )
                }
            }

            val tickInterval = if (settings.progressStyle.isAnimated) ANIMATED_TICK_MS else STRAIGHT_TICK_MS
            progressHandler.postDelayed(this, tickInterval)
        }
    }

    private val widgetActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                "com.example.spotifywidgets.DIRECT_PLAY_PAUSE" -> {
                    if (mediaController != null && mediaController?.playbackState != null) {
                        if (mediaController?.playbackState?.state == PlaybackState.STATE_PLAYING) {
                            mediaController?.transportControls?.pause()
                        } else {
                            mediaController?.transportControls?.play()
                        }
                    } else {
                        val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
                        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
                    }
                }
                "com.example.spotifywidgets.DIRECT_NEXT" -> {
                    if (mediaController != null) {
                        mediaController?.transportControls?.skipToNext()
                    } else {
                        val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT))
                        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT))
                    }
                }
                "com.example.spotifywidgets.DIRECT_PREVIOUS" -> {
                    if (mediaController != null) {
                        mediaController?.transportControls?.skipToPrevious()
                    } else {
                        val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                    }
                }
                WidgetPrefs.ACTION_SETTINGS_UPDATED,
                WidgetPrefs.ACTION_REFRESH_WIDGET -> {
                    updateWidgetFromSession()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    updateWidgetFromSession()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    stopProgressTicker()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = pm?.isInteractive ?: true

        val filter = IntentFilter().apply {
            addAction("com.example.spotifywidgets.DIRECT_PLAY_PAUSE")
            addAction("com.example.spotifywidgets.DIRECT_NEXT")
            addAction("com.example.spotifywidgets.DIRECT_PREVIOUS")
            addAction(WidgetPrefs.ACTION_SETTINGS_UPDATED)
            addAction(WidgetPrefs.ACTION_REFRESH_WIDGET)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(widgetActionReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(widgetActionReceiver, filter)
        }
        findActiveMediaSession()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isServiceRunning = true
        findActiveMediaSession()
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning = false
        stopProgressTicker()
        mediaController?.unregisterCallback(callback)
        try {
            unregisterReceiver(widgetActionReceiver)
        } catch (_: Exception) {
        }
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            updateWidgetFromSession()
        }
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            updateWidgetFromSession()
        }
    }

    private fun getMediaToken(sbn: StatusBarNotification): MediaSession.Token? {
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                sbn.notification.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
            } else {
                @Suppress("DEPRECATION")
                sbn.notification.extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractArtFromNotification(sbn: StatusBarNotification) {
        try {
            val largeIcon = sbn.notification.getLargeIcon()
            if (largeIcon != null) {
                val drawable = largeIcon.loadDrawable(this)
                if (drawable != null) {
                    val bitmap = Bitmap.createBitmap(
                        max(1, drawable.intrinsicWidth),
                        max(1, drawable.intrinsicHeight),
                        Bitmap.Config.ARGB_8888
                    )
                    val canvas = Canvas(bitmap)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    lastAlbumArt = bitmap
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun findActiveMediaSession() {
        try {
            val notifications = activeNotifications
            if (notifications != null) {
                for (sbn in notifications) {
                    if (sbn.packageName == "com.spotify.music" || sbn.packageName == "com.spotify.lite") {
                        extractArtFromNotification(sbn)
                        val token = getMediaToken(sbn)
                        if (token != null) {
                            attachToken(token)
                            return
                        }
                    }
                }

                for (sbn in notifications) {
                    val token = getMediaToken(sbn)
                    if (token != null) {
                        extractArtFromNotification(sbn)
                        attachToken(token)
                        return
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            val mm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val component = ComponentName(this, SpotifyNotificationService::class.java)
            val controllers = mm?.getActiveSessions(component)
            if (!controllers.isNullOrEmpty()) {
                val spotifyController = controllers.firstOrNull {
                    it.packageName == "com.spotify.music" || it.packageName == "com.spotify.lite"
                } ?: controllers.firstOrNull()
                if (spotifyController != null) {
                    attachController(spotifyController)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun attachToken(token: MediaSession.Token) {
        if (mediaController?.sessionToken != token) {
            mediaController?.unregisterCallback(callback)
            mediaController = MediaController(this, token)
            mediaController?.registerCallback(callback)
            updateWidgetFromSession()
        } else {
            updateWidgetFromSession()
        }
    }

    private fun attachController(controller: MediaController) {
        if (mediaController?.sessionToken != controller.sessionToken) {
            mediaController?.unregisterCallback(callback)
            mediaController = controller
            mediaController?.registerCallback(callback)
            updateWidgetFromSession()
        } else {
            updateWidgetFromSession()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == "com.spotify.music" || sbn.packageName == "com.spotify.lite") {
            extractArtFromNotification(sbn)
            val token = getMediaToken(sbn)
            if (token != null) {
                attachToken(token)
            }
        } else if (mediaController == null) {
            val token = getMediaToken(sbn)
            if (token != null) {
                extractArtFromNotification(sbn)
                attachToken(token)
            }
        } else if (mediaController?.sessionToken == getMediaToken(sbn)) {
            extractArtFromNotification(sbn)
            updateWidgetFromSession()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == "com.spotify.music") {
            mediaController?.unregisterCallback(callback)
            mediaController = null
            updateWidgetFromSession()
        }
    }

    private fun computeCurrentPositionMs(playbackState: PlaybackState?, durationMs: Long): Long {
        if (playbackState == null) return 0L
        val basePos = playbackState.position.coerceAtLeast(0L)
        val elapsed = if (playbackState.state == PlaybackState.STATE_PLAYING &&
            playbackState.lastPositionUpdateTime > 0L
        ) {
            ((SystemClock.elapsedRealtime() - playbackState.lastPositionUpdateTime) *
                playbackState.playbackSpeed).toLong().coerceAtLeast(0L)
        } else {
            0L
        }
        val total = basePos + elapsed
        return if (durationMs > 0L) total.coerceIn(0L, durationMs) else total
    }

    private fun syncProgressTicker(isPlaying: Boolean, settings: WidgetSettings, hasWidgets: Boolean) {
        if (settings.showProgressBar && isPlaying && isScreenInteractive && hasWidgets) {
            val tickInterval = if (settings.progressStyle.isAnimated) ANIMATED_TICK_MS else STRAIGHT_TICK_MS
            progressHandler.removeCallbacks(progressRunnable)
            isTickerActive = true
            progressHandler.postDelayed(progressRunnable, tickInterval)
        } else {
            stopProgressTicker()
        }
    }

    private fun stopProgressTicker() {
        isTickerActive = false
        progressHandler.removeCallbacks(progressRunnable)
    }

    private fun updateWidgetFromSession() {
        lastFullUpdateElapsed = SystemClock.elapsedRealtime()
        val metadata = mediaController?.metadata
        val playbackState = mediaController?.playbackState

        if (metadata != null) {
            lastTitle = metadata.getString(MediaMetadata.METADATA_KEY_TITLE) ?: lastTitle
            lastArtist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: lastArtist
            lastAlbumArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: lastAlbumArt
            lastMediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) ?: lastMediaId
            val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
            if (duration > 0L) {
                lastDurationMs = duration
            }
        }

        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
        val positionMs = computeCurrentPositionMs(playbackState, lastDurationMs)
        lastRenderedSecond = positionMs / 1000L
        val settings = WidgetPrefs.load(this)

        val appWidgetManager = AppWidgetManager.getInstance(this)
        val componentName = ComponentName(this, SpotifyWidgetProvider::class.java)
        val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)

        for (appWidgetId in appWidgetIds) {
            lastColors = WidgetRenderer.renderWidget(
                context = this,
                appWidgetManager = appWidgetManager,
                appWidgetId = appWidgetId,
                title = lastTitle,
                artist = lastArtist,
                albumArt = lastAlbumArt,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = lastDurationMs,
                wavePhase = wavePhase,
                settings = settings
            )
        }

        syncProgressTicker(isPlaying, settings, appWidgetIds.isNotEmpty())
    }
}
