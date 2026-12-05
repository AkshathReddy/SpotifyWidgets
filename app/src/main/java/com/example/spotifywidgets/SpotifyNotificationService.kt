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
import kotlin.math.PI
import kotlin.math.max

class SpotifyNotificationService : NotificationListenerService() {

    companion object {
        @Volatile
        var isServiceRunning: Boolean = false
            private set

        private const val STRAIGHT_TICK_MS = 1000L
        private const val LYRICS_TICK_MS = 500L
        private const val WAVY_RAD_PER_SEC = 2.2f
        private const val BASE_RAD_PER_SEC = 4.5f
        private const val BG_FLOW_RAD_PER_SEC = 1.15f
    }

    private var mediaController: MediaController? = null
    private var sessionManager: MediaSessionManager? = null

    private var lastTitle: String = LastPlaybackStore.DEFAULT_TITLE
    private var lastArtist: String = LastPlaybackStore.DEFAULT_ARTIST
    private var lastAlbumArt: Bitmap? = null
    private var lastMediaId: String? = null
    private var lastDurationMs: Long = 0L
    private var lastPositionMs: Long = 0L
    private var lastNotificationArtTrack: String? = null
    private var lastRenderedSecond: Long = -1L
    private var lastRenderedTrackKey: String? = null
    private var lastRenderedPlaying: Boolean = false
    private var lastRenderedShowingLyrics: Boolean = false
    private var lastRenderedLyricStepKey: String? = null
    private var lastPlayingElapsedMs: Long = 0L
    private var lastTickElapsed: Long = 0L
    private var lastBgTickElapsed: Long = 0L
    private var wavePhase: Float = 0f
    private var bgPhase: Float = 0f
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

    private fun refreshInteractiveState(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null) {
            isScreenInteractive = pm.isInteractive
        }
        return isScreenInteractive
    }

    private fun computeTickIntervalMs(settings: WidgetSettings, showingLyrics: Boolean): Long {
        val isAnimated = (settings.showProgressBar && settings.progressStyle.isAnimated) ||
            settings.gradientStyle.isAnimated
        return when {
            isAnimated ->
                (1000L / settings.tickRateFps.coerceIn(WidgetPrefs.MIN_TICK_RATE_FPS, WidgetPrefs.MAX_TICK_RATE_FPS))
                    .coerceAtLeast(33L)
            showingLyrics -> LYRICS_TICK_MS
            else -> STRAIGHT_TICK_MS
        }
    }

    private fun computeLyricStepKey(lyrics: TrackLyrics?, positionMs: Long, durationMs: Long): String {
        return when (lyrics?.status) {
            LyricsFetchStatus.FOUND_SYNCED ->
                "S:${lyrics.trackKey}:${LyricsRepository.findActiveLineIndex(lyrics.syncedLines, positionMs)}"
            LyricsFetchStatus.FOUND_PLAIN -> {
                val count = lyrics.plainLines.size.coerceAtLeast(1)
                val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                "P:${lyrics.trackKey}:${(frac * (count - 1)).toInt()}"
            }
            LyricsFetchStatus.NOT_FOUND -> "N:${lyrics.trackKey}"
            LyricsFetchStatus.LOADING, null -> "L"
        }
    }

    private val progressRunnable = object : Runnable {
        override fun run() {
            if (!isTickerActive) return
            if (!refreshInteractiveState()) {
                isTickerActive = false
                return
            }

            val settings = WidgetPrefs.load(this@SpotifyNotificationService)
            val showingLyrics = settings.enableLyrics && WidgetPrefs.isShowingLyrics(this@SpotifyNotificationService)
            val playbackState = mediaController?.playbackState
            val nowElapsed = SystemClock.elapsedRealtime()
            if (playbackState?.state == PlaybackState.STATE_PLAYING) {
                lastPlayingElapsedMs = nowElapsed
            }

            val shouldAnimate = SpotifySessionController.shouldAnimatePlayback(
                state = playbackState?.state,
                lastPlayingElapsedMs = lastPlayingElapsedMs,
                nowElapsedMs = nowElapsed
            )
            val needsTick = settings.showProgressBar || settings.gradientStyle.isAnimated || showingLyrics
            if (!needsTick || !shouldAnimate) {
                isTickerActive = false
                if (!shouldAnimate && lastRenderedPlaying) {
                    // Transitioned out of playing cleanly; update Play/Pause icon once
                    updateWidgetFromSession()
                }
                return
            }

            val tickInterval = computeTickIntervalMs(settings, showingLyrics)
            val dtSec = if (lastTickElapsed > 0L) {
                ((nowElapsed - lastTickElapsed) / 1000f).coerceIn(0.005f, 0.25f)
            } else {
                tickInterval / 1000f
            }
            lastTickElapsed = nowElapsed

            val appWidgetManager = AppWidgetManager.getInstance(this@SpotifyNotificationService)
            val componentName = ComponentName(this@SpotifyNotificationService, SpotifyWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (appWidgetIds.isEmpty()) {
                isTickerActive = false
                return
            }

            var positionMs = lastPositionMs
            var updateTimestamps = false
            if (settings.showProgressBar || showingLyrics) {
                positionMs = computeCurrentPositionMs(playbackState, lastDurationMs)
                lastPositionMs = positionMs
            }
            if (settings.showProgressBar) {
                if (settings.progressStyle.isAnimated) {
                    val speed = settings.configFor(settings.progressStyle).speed
                    val baseRate = if (settings.progressStyle == ProgressStyle.WAVY) {
                        WAVY_RAD_PER_SEC
                    } else {
                        BASE_RAD_PER_SEC
                    }
                    wavePhase = (wavePhase + baseRate * dtSec * speed) % (2f * PI.toFloat())
                }
                val currentSecond = positionMs / 1000L
                updateTimestamps = currentSecond != lastRenderedSecond
                if (updateTimestamps) {
                    lastRenderedSecond = currentSecond
                }
            }

            var cachedLyrics: TrackLyrics? = null
            var updateLyrics = false
            if (showingLyrics) {
                cachedLyrics = LyricsRepository.getCached(lastTitle, lastArtist)
                val stepKey = computeLyricStepKey(cachedLyrics, positionMs, lastDurationMs)
                if (stepKey != lastRenderedLyricStepKey) {
                    lastRenderedLyricStepKey = stepKey
                    updateLyrics = true
                }
            }

            val updateBackground = settings.gradientStyle.isAnimated
            if (updateBackground) {
                val bgDtSec = if (lastBgTickElapsed > 0L) {
                    ((nowElapsed - lastBgTickElapsed) / 1000f).coerceIn(0.005f, 0.25f)
                } else {
                    tickInterval / 1000f
                }
                lastBgTickElapsed = nowElapsed
                bgPhase = (bgPhase + BG_FLOW_RAD_PER_SEC * settings.flowingGradientSpeed * bgDtSec) %
                    (2f * PI.toFloat())
            }

            for (appWidgetId in appWidgetIds) {
                try {
                    WidgetRenderer.updateTickOnly(
                        context = this@SpotifyNotificationService,
                        appWidgetManager = appWidgetManager,
                        appWidgetId = appWidgetId,
                        positionMs = positionMs,
                        durationMs = lastDurationMs,
                        wavePhase = wavePhase,
                        bgPhase = bgPhase,
                        colors = lastColors,
                        albumArt = lastAlbumArt,
                        settings = settings,
                        updateProgress = settings.showProgressBar,
                        updateBackground = updateBackground,
                        updateTimestamps = updateTimestamps,
                        updateLyrics = updateLyrics,
                        title = lastTitle,
                        artist = lastArtist,
                        lyrics = cachedLyrics
                    )
                } catch (_: Exception) {
                }
            }

            val renderCostMs = (SystemClock.elapsedRealtime() - nowElapsed).coerceAtLeast(0L)
            val nextDelay = (tickInterval - renderCostMs).coerceIn(10L, tickInterval)
            progressHandler.postDelayed(this, nextDelay)
        }
    }

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        val spotify = controllers
            ?.filter { SpotifySessionController.isSpotifyPackage(it.packageName) }
            ?.let { list ->
                list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                    ?: list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_BUFFERING }
                    ?: list.firstOrNull()
            }
        if (spotify != null) {
            attachController(spotify)
        } else if (mediaController != null) {
            mediaController?.unregisterCallback(callback)
            mediaController = null
            updateWidgetFromSession()
        }
    }

    private val widgetActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                SpotifySessionController.ACTION_DIRECT_PLAY_PAUSE,
                SpotifySessionController.ACTION_DIRECT_NEXT,
                SpotifySessionController.ACTION_DIRECT_PREVIOUS -> {
                    SpotifySessionController.dispatchCommand(
                        context = this@SpotifyNotificationService,
                        action = intent.action!!,
                        existingController = mediaController
                    )
                }
                WidgetPrefs.ACTION_SETTINGS_UPDATED,
                WidgetPrefs.ACTION_REFRESH_WIDGET -> {
                    if (mediaController == null) {
                        findActiveMediaSession()
                    }
                    updateWidgetFromSession(forceFullRender = true)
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
        refreshInteractiveState()

        val restored = LastPlaybackStore.load(this)
        lastTitle = restored.title
        lastArtist = restored.artist
        lastMediaId = restored.mediaId
        lastDurationMs = restored.durationMs
        lastPositionMs = restored.positionMs
        lastAlbumArt = restored.albumArt

        val filter = IntentFilter().apply {
            addAction(SpotifySessionController.ACTION_DIRECT_PLAY_PAUSE)
            addAction(SpotifySessionController.ACTION_DIRECT_NEXT)
            addAction(SpotifySessionController.ACTION_DIRECT_PREVIOUS)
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

        registerActiveSessionsListener()
        findActiveMediaSession()
        updateWidgetFromSession(forceFullRender = true)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isServiceRunning = true
        registerActiveSessionsListener()
        findActiveMediaSession()
        updateWidgetFromSession(forceFullRender = true)
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning = false
        stopProgressTicker()
        LastPlaybackStore.save(
            context = this,
            title = lastTitle,
            artist = lastArtist,
            mediaId = lastMediaId,
            durationMs = lastDurationMs,
            positionMs = lastPositionMs,
            albumArt = lastAlbumArt
        )
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        } catch (_: Exception) {
        }
        mediaController?.unregisterCallback(callback)
        try {
            unregisterReceiver(widgetActionReceiver)
        } catch (_: Exception) {
        }
    }

    private fun registerActiveSessionsListener() {
        try {
            val mm = sessionManager
                ?: (getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager)
                    ?.also { sessionManager = it }
                ?: return
            val component = ComponentName(this, SpotifyNotificationService::class.java)
            mm.removeOnActiveSessionsChangedListener(activeSessionsListener)
            mm.addOnActiveSessionsChangedListener(activeSessionsListener, component, progressHandler)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            updateWidgetFromSession()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val stateCode = state?.state
            if (stateCode == PlaybackState.STATE_PLAYING) {
                lastPlayingElapsedMs = nowElapsed
            }

            val shouldAnimate = SpotifySessionController.shouldAnimatePlayback(
                state = stateCode,
                lastPlayingElapsedMs = lastPlayingElapsedMs,
                nowElapsedMs = nowElapsed
            )

            // Position heartbeat updates happen frequently during continuous playback.
            // Do NOT tear down and re-render the full widget or reset the ticker when
            // Spotify is still playing the exact same track.
            if (shouldAnimate && lastRenderedPlaying && mediaController != null) {
                val pos = computeCurrentPositionMs(state, lastDurationMs)
                lastPositionMs = pos
                LastPlaybackStore.updatePosition(this@SpotifyNotificationService, pos)
                val settings = WidgetPrefs.load(this@SpotifyNotificationService)
                val showingLyrics = settings.enableLyrics && WidgetPrefs.isShowingLyrics(this@SpotifyNotificationService)
                if (!isTickerActive && (settings.showProgressBar || settings.gradientStyle.isAnimated || showingLyrics)) {
                    syncProgressTicker(true, settings, hasWidgets(), showingLyrics)
                }
                return
            }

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
            val largeIcon = sbn.notification.getLargeIcon() ?: return
            val drawable = largeIcon.loadDrawable(this) ?: return
            val bitmap = Bitmap.createBitmap(
                max(1, drawable.intrinsicWidth),
                max(1, drawable.intrinsicHeight),
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            lastAlbumArt = bitmap
        } catch (_: Exception) {
        }
    }

    private fun findActiveMediaSession() {
        try {
            val notifications = activeNotifications
            if (notifications != null) {
                for (sbn in notifications) {
                    if (SpotifySessionController.isSpotifyPackage(sbn.packageName)) {
                        extractArtFromNotification(sbn)
                        val token = getMediaToken(sbn)
                        if (token != null) {
                            attachToken(token)
                            return
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        val spotifyController = SpotifySessionController.findActiveSpotifyController(this)
        if (spotifyController != null) {
            attachController(spotifyController)
        }
    }

    private fun attachToken(token: MediaSession.Token) {
        if (mediaController?.sessionToken == token) return
        val candidate = try {
            MediaController(this, token)
        } catch (_: Exception) {
            null
        } ?: return

        if (!SpotifySessionController.isSpotifyPackage(candidate.packageName)) {
            return
        }
        mediaController?.unregisterCallback(callback)
        mediaController = candidate
        mediaController?.registerCallback(callback)
        updateWidgetFromSession()
    }

    private fun attachController(controller: MediaController) {
        if (!SpotifySessionController.isSpotifyPackage(controller.packageName)) {
            return
        }
        if (mediaController?.sessionToken != controller.sessionToken) {
            mediaController?.unregisterCallback(callback)
            mediaController = controller
            mediaController?.registerCallback(callback)
            updateWidgetFromSession()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Strictly ignore Chrome, YouTube, and all other non-Spotify media apps
        if (!SpotifySessionController.isSpotifyPackage(sbn.packageName)) return

        val token = getMediaToken(sbn)
        val extraTitle = sbn.notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val extraText = sbn.notification.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val notifTrackKey = if (!extraTitle.isNullOrBlank()) "$extraTitle|${extraText ?: ""}" else null
        val tokenChanged = token != null && mediaController?.sessionToken != token
        val trackChanged = !extraTitle.isNullOrBlank() &&
            (extraTitle != lastTitle || (!extraText.isNullOrBlank() && extraText != lastArtist))
        val artMissingForTrack = notifTrackKey != null && notifTrackKey != lastNotificationArtTrack

        if (tokenChanged || trackChanged || artMissingForTrack || lastAlbumArt == null) {
            extractArtFromNotification(sbn)
            if (notifTrackKey != null && lastAlbumArt != null) {
                lastNotificationArtTrack = notifTrackKey
            }
            if (token != null) {
                if (tokenChanged) {
                    attachToken(token)
                } else if (trackChanged || artMissingForTrack) {
                    updateWidgetFromSession()
                }
            } else if (trackChanged || artMissingForTrack) {
                updateWidgetFromSession()
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!SpotifySessionController.isSpotifyPackage(sbn.packageName)) return

        // Spotify or SystemUI may recreate/dismiss the notification while a session stays alive.
        val liveSpotify = SpotifySessionController.findActiveSpotifyController(this)
        if (liveSpotify != null) {
            attachController(liveSpotify)
            return
        }

        mediaController?.unregisterCallback(callback)
        mediaController = null
        // Preserve last song metadata & artwork in memory + disk instead of reverting to red fallback
        updateWidgetFromSession(forceFullRender = true)
    }

    private fun hasWidgets(): Boolean {
        val appWidgetManager = AppWidgetManager.getInstance(this)
        val componentName = ComponentName(this, SpotifyWidgetProvider::class.java)
        return appWidgetManager.getAppWidgetIds(componentName).isNotEmpty()
    }

    private fun computeCurrentPositionMs(playbackState: PlaybackState?, durationMs: Long): Long {
        if (playbackState == null) return lastPositionMs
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

    private fun syncProgressTicker(
        shouldAnimate: Boolean,
        settings: WidgetSettings,
        hasWidgets: Boolean,
        showingLyrics: Boolean
    ) {
        val needsTick = settings.showProgressBar || settings.gradientStyle.isAnimated || showingLyrics
        val interactive = refreshInteractiveState()
        if (needsTick && shouldAnimate && interactive && hasWidgets) {
            if (!isTickerActive) {
                val tickInterval = computeTickIntervalMs(settings, showingLyrics)
                val now = SystemClock.elapsedRealtime()
                lastTickElapsed = now
                lastBgTickElapsed = now
                progressHandler.removeCallbacks(progressRunnable)
                isTickerActive = true
                progressHandler.postDelayed(progressRunnable, tickInterval)
            }
        } else {
            stopProgressTicker()
        }
    }

    private fun stopProgressTicker() {
        isTickerActive = false
        progressHandler.removeCallbacks(progressRunnable)
    }

    private fun updateWidgetFromSession(forceFullRender: Boolean = false) {
        val controller = mediaController?.takeIf {
            SpotifySessionController.isSpotifyPackage(it.packageName)
        }
        val metadata = controller?.metadata
        val playbackState = controller?.playbackState
        val nowElapsed = SystemClock.elapsedRealtime()

        if (metadata != null) {
            val newTitle = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            val newArtist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            val newArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            val newMediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
            val newDuration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)

            if (!newTitle.isNullOrBlank()) lastTitle = newTitle
            if (!newArtist.isNullOrBlank()) lastArtist = newArtist
            if (newArt != null) lastAlbumArt = newArt
            if (!newMediaId.isNullOrBlank()) lastMediaId = newMediaId
            if (newDuration > 0L) lastDurationMs = newDuration
        }

        if (playbackState?.state == PlaybackState.STATE_PLAYING) {
            lastPlayingElapsedMs = nowElapsed
        }
        val shouldAnimate = SpotifySessionController.shouldAnimatePlayback(
            state = playbackState?.state,
            lastPlayingElapsedMs = lastPlayingElapsedMs,
            nowElapsedMs = nowElapsed
        )
        val positionMs = if (playbackState != null) {
            computeCurrentPositionMs(playbackState, lastDurationMs)
        } else {
            lastPositionMs
        }
        lastPositionMs = positionMs
        lastRenderedSecond = positionMs / 1000L

        if (lastTitle.isNotBlank() && lastTitle != LastPlaybackStore.DEFAULT_TITLE) {
            LastPlaybackStore.save(
                context = this,
                title = lastTitle,
                artist = lastArtist,
                mediaId = lastMediaId,
                durationMs = lastDurationMs,
                positionMs = positionMs,
                albumArt = lastAlbumArt
            )
        }

        val settings = WidgetPrefs.load(this)
        val showingLyrics = settings.enableLyrics && WidgetPrefs.isShowingLyrics(this)
        val cachedLyrics = if (showingLyrics) {
            LyricsRepository.getCached(lastTitle, lastArtist) ?: run {
                LyricsRepository.fetchIfNeeded(lastTitle, lastArtist, lastDurationMs) {
                    updateWidgetFromSession(forceFullRender = true)
                }
                null
            }
        } else {
            null
        }
        val lyricStepKey = if (showingLyrics) computeLyricStepKey(cachedLyrics, positionMs, lastDurationMs) else null

        val trackKey = "$lastTitle|$lastArtist|$lastDurationMs|${lastAlbumArt?.width ?: 0}"
        val stateChanged = forceFullRender ||
            (trackKey != lastRenderedTrackKey) ||
            (shouldAnimate != lastRenderedPlaying) ||
            (showingLyrics != lastRenderedShowingLyrics) ||
            (lyricStepKey != lastRenderedLyricStepKey)

        val appWidgetManager = AppWidgetManager.getInstance(this)
        val componentName = ComponentName(this, SpotifyWidgetProvider::class.java)
        val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)

        if (stateChanged) {
            lastRenderedTrackKey = trackKey
            lastRenderedPlaying = shouldAnimate
            lastRenderedShowingLyrics = showingLyrics
            lastRenderedLyricStepKey = lyricStepKey
            for (appWidgetId in appWidgetIds) {
                lastColors = WidgetRenderer.renderWidget(
                    context = this,
                    appWidgetManager = appWidgetManager,
                    appWidgetId = appWidgetId,
                    title = lastTitle,
                    artist = lastArtist,
                    albumArt = lastAlbumArt,
                    isPlaying = shouldAnimate,
                    positionMs = positionMs,
                    durationMs = lastDurationMs,
                    wavePhase = wavePhase,
                    bgPhase = bgPhase,
                    settings = settings,
                    showLyrics = showingLyrics,
                    lyrics = cachedLyrics
                )
            }
        }

        syncProgressTicker(shouldAnimate, settings, appWidgetIds.isNotEmpty(), showingLyrics)
    }
}
