package com.example.spotifywidgets

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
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
import androidx.core.app.NotificationCompat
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
        private const val SESSION_AUDIT_INTERVAL_MS = 3500L
        private const val KEEP_ALIVE_CHANNEL_ID = "spotify_widget_keep_alive"
        private const val KEEP_ALIVE_NOTIFICATION_ID = 4107
    }

    private var mediaController: MediaController? = null
    private var sessionManager: MediaSessionManager? = null

    private var lastTitle: String = LastPlaybackStore.DEFAULT_TITLE
    private var lastArtist: String = LastPlaybackStore.DEFAULT_ARTIST
    private var lastAlbumArt: Bitmap? = null
    private var lastAlbumArtSig: Long = 0L
    private var lastMediaId: String? = null
    private var lastDurationMs: Long = 0L
    private var lastPositionMs: Long = 0L
    private var lastMetadataArtSig: Long = 0L
    private var lastMetadataArtTrack: String? = null
    private var lastNotificationArtTrack: String? = null
    private var lastNotificationArtSig: Long = 0L
    private var lastRenderedSecond: Long = -1L
    private var lastRenderedTrackKey: String? = null
    private var lastRenderedPlaying: Boolean = false
    private var lastRenderedShowingLyrics: Boolean = false
    private var lastRenderedLyricStepKey: String? = null
    private var lastPlayingElapsedMs: Long = 0L
    private var lastTickElapsed: Long = 0L
    private var lastBgTickElapsed: Long = 0L
    private var lastLyricsTickElapsed: Long = 0L
    private var lastSessionAuditElapsed: Long = 0L
    private var isForegroundKeepAliveActive: Boolean = false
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

    private fun intervalForFps(fps: Int): Long {
        return (1000L / fps.coerceIn(WidgetPrefs.MIN_TICK_RATE_FPS, WidgetPrefs.MAX_TICK_RATE_FPS))
            .coerceAtLeast(33L)
    }

    private fun computeProgressIntervalMs(settings: WidgetSettings): Long {
        if (!settings.showProgressBar) return Long.MAX_VALUE
        return if (settings.progressStyle.isAnimated) {
            intervalForFps(settings.tickRateFps)
        } else {
            STRAIGHT_TICK_MS
        }
    }

    private fun computeBgIntervalMs(settings: WidgetSettings): Long {
        return if (settings.gradientStyle.isAnimated) {
            intervalForFps(settings.flowingGradientTickRateFps)
        } else {
            Long.MAX_VALUE
        }
    }

    private fun computeBaseTickIntervalMs(settings: WidgetSettings, showingLyrics: Boolean): Long {
        val progressMs = computeProgressIntervalMs(settings)
        val bgMs = computeBgIntervalMs(settings)
        val lyricsMs = if (showingLyrics) LYRICS_TICK_MS else Long.MAX_VALUE
        return minOf(progressMs, bgMs, lyricsMs).coerceAtMost(STRAIGHT_TICK_MS)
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

    private val artCatchupRunnable = Runnable {
        if (!refreshInteractiveState()) return@Runnable
        val live = SpotifySessionController.findActiveSpotifyController(this)
        if (live != null && mediaController?.sessionToken != live.sessionToken) {
            attachController(live)
            return@Runnable
        }
        val currentTitle = "$lastTitle|$lastArtist"
        if (lastMetadataArtTrack != currentTitle || lastAlbumArtSig == 0L) {
            extractArtFromActiveNotificationsForCurrentTrack()
            updateWidgetFromSession()
        }
    }

    private fun scheduleArtCatchupIfMissing(trackId: String) {
        progressHandler.removeCallbacks(artCatchupRunnable)
        if (lastMetadataArtTrack != trackId || lastAlbumArtSig == 0L) {
            progressHandler.postDelayed(artCatchupRunnable, 450L)
            progressHandler.postDelayed(artCatchupRunnable, 1400L)
        }
    }

    private val progressRunnable = object : Runnable {
        override fun run() {
            if (!isTickerActive) return
            if (!refreshInteractiveState()) {
                isTickerActive = false
                syncForegroundKeepAlive(false)
                return
            }

            val nowElapsed = SystemClock.elapsedRealtime()
            val settings = WidgetPrefs.load(this@SpotifyNotificationService)
            val showingLyrics = settings.enableLyrics && WidgetPrefs.isShowingLyrics(this@SpotifyNotificationService)

            // Periodically verify our attached Spotify session & metadata haven't silently swapped
            // or updated artwork without firing a Binder callback.
            if (mediaController == null || (nowElapsed - lastSessionAuditElapsed) >= SESSION_AUDIT_INTERVAL_MS) {
                lastSessionAuditElapsed = nowElapsed
                val live = SpotifySessionController.findActiveSpotifyController(this@SpotifyNotificationService)
                if (live != null && live.sessionToken != mediaController?.sessionToken) {
                    attachController(live)
                    return
                }
                val liveMeta = (live ?: mediaController)?.metadata
                if (liveMeta != null) {
                    val mTitle = liveMeta.getString(MediaMetadata.METADATA_KEY_TITLE)
                    val mArtist = liveMeta.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    val mArt = extractArtFromMetadata(liveMeta)
                    val mArtSig = SpotifySessionController.computeArtSignature(mArt)
                    if ((!mTitle.isNullOrBlank() && mTitle != lastTitle) ||
                        (!mArtist.isNullOrBlank() && mArtist != lastArtist) ||
                        (mArtSig != 0L && mArtSig != lastAlbumArtSig)
                    ) {
                        updateWidgetFromSession()
                        return
                    }
                }
            }

            val playbackState = mediaController?.playbackState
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
                syncForegroundKeepAlive(false)
                if (!shouldAnimate && lastRenderedPlaying) {
                    // Transitioned out of playing cleanly; update Play/Pause icon once
                    updateWidgetFromSession()
                }
                return
            }

            val progressIntervalMs = computeProgressIntervalMs(settings)
            val bgIntervalMs = computeBgIntervalMs(settings)
            val lyricsIntervalMs = if (showingLyrics) LYRICS_TICK_MS else Long.MAX_VALUE
            val baseIntervalMs = computeBaseTickIntervalMs(settings, showingLyrics)
            val jitterToleranceMs = 4L

            val doProgress = settings.showProgressBar &&
                (lastTickElapsed <= 0L || (nowElapsed - lastTickElapsed + jitterToleranceMs) >= progressIntervalMs)
            val doBg = settings.gradientStyle.isAnimated &&
                (lastBgTickElapsed <= 0L || (nowElapsed - lastBgTickElapsed + jitterToleranceMs) >= bgIntervalMs)
            val doLyricsCheck = showingLyrics &&
                (lastLyricsTickElapsed <= 0L || (nowElapsed - lastLyricsTickElapsed + jitterToleranceMs) >= lyricsIntervalMs)

            val appWidgetManager = AppWidgetManager.getInstance(this@SpotifyNotificationService)
            val componentName = ComponentName(this@SpotifyNotificationService, SpotifyWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (appWidgetIds.isEmpty()) {
                isTickerActive = false
                syncForegroundKeepAlive(false)
                return
            }

            var positionMs = lastPositionMs
            var updateTimestamps = false
            if (doProgress || doLyricsCheck) {
                positionMs = computeCurrentPositionMs(playbackState, lastDurationMs)
                lastPositionMs = positionMs
            }

            if (doProgress) {
                val maxDtSec = (progressIntervalMs / 1000f * 2.5f).coerceAtLeast(0.5f)
                val dtSec = if (lastTickElapsed > 0L) {
                    ((nowElapsed - lastTickElapsed) / 1000f).coerceIn(0.005f, maxDtSec)
                } else {
                    progressIntervalMs / 1000f
                }
                lastTickElapsed = nowElapsed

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
            if (doLyricsCheck) {
                lastLyricsTickElapsed = nowElapsed
                cachedLyrics = LyricsRepository.getCached(lastTitle, lastArtist)
                val stepKey = computeLyricStepKey(cachedLyrics, positionMs, lastDurationMs)
                if (stepKey != lastRenderedLyricStepKey) {
                    lastRenderedLyricStepKey = stepKey
                    updateLyrics = true
                }
            }

            if (doBg) {
                val maxBgDtSec = (bgIntervalMs / 1000f * 2.5f).coerceAtLeast(0.5f)
                val bgDtSec = if (lastBgTickElapsed > 0L) {
                    ((nowElapsed - lastBgTickElapsed) / 1000f).coerceIn(0.005f, maxBgDtSec)
                } else {
                    bgIntervalMs / 1000f
                }
                lastBgTickElapsed = nowElapsed
                bgPhase = (bgPhase + BG_FLOW_RAD_PER_SEC * settings.flowingGradientSpeed * bgDtSec) %
                    (2f * PI.toFloat())
            }

            if (doProgress || doBg || updateLyrics) {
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
                            updateProgress = doProgress,
                            updateBackground = doBg,
                            updateTimestamps = updateTimestamps,
                            updateLyrics = updateLyrics,
                            title = lastTitle,
                            artist = lastArtist,
                            lyrics = cachedLyrics
                        )
                    } catch (_: Exception) {
                    }
                }
            }

            val nowAfter = SystemClock.elapsedRealtime()
            var nextDueInMs = Long.MAX_VALUE
            if (settings.showProgressBar) {
                nextDueInMs = minOf(nextDueInMs, (lastTickElapsed + progressIntervalMs) - nowAfter)
            }
            if (settings.gradientStyle.isAnimated) {
                nextDueInMs = minOf(nextDueInMs, (lastBgTickElapsed + bgIntervalMs) - nowAfter)
            }
            if (showingLyrics) {
                nextDueInMs = minOf(nextDueInMs, (lastLyricsTickElapsed + lyricsIntervalMs) - nowAfter)
            }
            val nextDelay = nextDueInMs.coerceIn(10L, baseIntervalMs)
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
                    findActiveMediaSession()
                    updateWidgetFromSession(forceFullRender = true)
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    findActiveMediaSession()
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
        lastAlbumArtSig = SpotifySessionController.computeArtSignature(restored.albumArt)

        val filter = IntentFilter().apply {
            addAction(SpotifySessionController.ACTION_DIRECT_PLAY_PAUSE)
            addAction(SpotifySessionController.ACTION_DIRECT_NEXT)
            addAction(SpotifySessionController.ACTION_DIRECT_PREVIOUS)
            addAction(WidgetPrefs.ACTION_SETTINGS_UPDATED)
            addAction(WidgetPrefs.ACTION_REFRESH_WIDGET)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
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
        progressHandler.removeCallbacks(artCatchupRunnable)
        syncForegroundKeepAlive(false)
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

    private fun extractArtFromMetadata(metadata: MediaMetadata?): Bitmap? {
        if (metadata == null) return null
        return metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    }

    private fun decodeArtFromNotification(sbn: StatusBarNotification): Bitmap? {
        return try {
            val largeIcon = sbn.notification.getLargeIcon() ?: return null
            val drawable = largeIcon.loadDrawable(this) ?: return null
            val bitmap = Bitmap.createBitmap(
                max(1, drawable.intrinsicWidth),
                max(1, drawable.intrinsicHeight),
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun extractArtFromActiveNotificationsForCurrentTrack() {
        try {
            val notifications = activeNotifications ?: return
            for (sbn in notifications) {
                if (!SpotifySessionController.isSpotifyPackage(sbn.packageName)) continue
                val extraTitle = sbn.notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                if (!extraTitle.isNullOrBlank() && lastTitle != LastPlaybackStore.DEFAULT_TITLE &&
                    !extraTitle.equals(lastTitle, ignoreCase = true)
                ) {
                    continue
                }
                val bmp = decodeArtFromNotification(sbn) ?: continue
                val sig = SpotifySessionController.computeArtSignature(bmp)
                if (sig != 0L && sig != lastAlbumArtSig) {
                    lastAlbumArt = bmp
                    lastAlbumArtSig = sig
                    lastNotificationArtSig = sig
                    if (!extraTitle.isNullOrBlank()) {
                        val extraText = sbn.notification.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                        lastNotificationArtTrack = "$extraTitle|${extraText ?: ""}"
                    }
                    return
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun findActiveMediaSession() {
        try {
            val notifications = activeNotifications
            if (notifications != null) {
                for (sbn in notifications) {
                    if (SpotifySessionController.isSpotifyPackage(sbn.packageName)) {
                        val bmp = decodeArtFromNotification(sbn)
                        if (bmp != null) {
                            val sig = SpotifySessionController.computeArtSignature(bmp)
                            if (sig != 0L && lastAlbumArtSig == 0L) {
                                lastAlbumArt = bmp
                                lastAlbumArtSig = sig
                            }
                        }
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

        val candidateArt = decodeArtFromNotification(sbn)
        val candidateSig = SpotifySessionController.computeArtSignature(candidateArt)
        val newNotifIconArrived = candidateSig != 0L && candidateSig != lastNotificationArtSig
        val metadataAlreadyHasArtForTrack = notifTrackKey != null &&
            notifTrackKey == lastMetadataArtTrack &&
            lastMetadataArtSig != 0L
        val shouldApplyNotifArt = candidateArt != null && candidateSig != 0L &&
            (newNotifIconArrived || trackChanged || lastAlbumArtSig == 0L) &&
            (!metadataAlreadyHasArtForTrack || lastAlbumArtSig == 0L)

        var artChanged = false
        if (shouldApplyNotifArt && candidateSig != lastAlbumArtSig) {
            lastAlbumArt = candidateArt
            lastAlbumArtSig = candidateSig
            artChanged = true
        }
        if (candidateSig != 0L) {
            lastNotificationArtSig = candidateSig
        }
        if (notifTrackKey != null && candidateArt != null) {
            lastNotificationArtTrack = notifTrackKey
        }

        if (tokenChanged || trackChanged || artChanged || lastAlbumArt == null) {
            if (token != null && tokenChanged) {
                attachToken(token)
            } else {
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

    private fun syncForegroundKeepAlive(shouldKeepAlive: Boolean) {
        if (shouldKeepAlive == isForegroundKeepAliveActive) return
        if (shouldKeepAlive) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    if (nm != null && nm.getNotificationChannel(KEEP_ALIVE_CHANNEL_ID) == null) {
                        val channel = NotificationChannel(
                            KEEP_ALIVE_CHANNEL_ID,
                            "Widget Animation Keep-Alive",
                            NotificationManager.IMPORTANCE_MIN
                        ).apply {
                            description = "Keeps widget progress and gradient animations active while Spotify plays"
                            setShowBadge(false)
                            setSound(null, null)
                            enableLights(false)
                            enableVibration(false)
                        }
                        nm.createNotificationChannel(channel)
                    }
                }
                val openAppIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val contentIntent = PendingIntent.getActivity(
                    this,
                    12,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(this, KEEP_ALIVE_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Spotify Widgets active")
                    .setContentText("Syncing live widget animations & artwork")
                    .setPriority(NotificationCompat.PRIORITY_MIN)
                    .setCategory(NotificationCompat.CATEGORY_SERVICE)
                    .setOngoing(true)
                    .setSilent(true)
                    .setContentIntent(contentIntent)
                    .build()

                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(
                        KEEP_ALIVE_NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(KEEP_ALIVE_NOTIFICATION_ID, notification)
                }
                isForegroundKeepAliveActive = true
            } catch (_: Exception) {
                isForegroundKeepAliveActive = false
            }
        } else {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
            } catch (_: Exception) {
            }
            isForegroundKeepAliveActive = false
        }
    }

    private fun syncProgressTicker(
        shouldAnimate: Boolean,
        settings: WidgetSettings,
        hasWidgets: Boolean,
        showingLyrics: Boolean,
        rescheduleIfActive: Boolean = false
    ) {
        val needsTick = settings.showProgressBar || settings.gradientStyle.isAnimated || showingLyrics
        val interactive = refreshInteractiveState()
        val activeTick = needsTick && shouldAnimate && interactive && hasWidgets
        syncForegroundKeepAlive(activeTick && settings.backgroundKeepAlive)

        if (activeTick) {
            if (!isTickerActive || rescheduleIfActive) {
                val tickInterval = computeBaseTickIntervalMs(settings, showingLyrics)
                val now = SystemClock.elapsedRealtime()
                lastTickElapsed = now
                lastBgTickElapsed = now
                lastLyricsTickElapsed = now
                lastSessionAuditElapsed = now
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
        syncForegroundKeepAlive(false)
    }

    private fun updateWidgetFromSession(forceFullRender: Boolean = false) {
        val controller = mediaController?.takeIf {
            SpotifySessionController.isSpotifyPackage(it.packageName)
        } ?: SpotifySessionController.findActiveSpotifyController(this)?.also {
            mediaController?.unregisterCallback(callback)
            mediaController = it
            it.registerCallback(callback)
        }
        val metadata = controller?.metadata
        val playbackState = controller?.playbackState
        val nowElapsed = SystemClock.elapsedRealtime()

        if (metadata != null) {
            val newTitle = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            val newArtist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            val newArt = extractArtFromMetadata(metadata)
            val newMediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
            val newDuration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)

            val trackMetaChanged = (!newTitle.isNullOrBlank() && newTitle != lastTitle) ||
                (!newArtist.isNullOrBlank() && newArtist != lastArtist)

            if (!newTitle.isNullOrBlank()) lastTitle = newTitle
            if (!newArtist.isNullOrBlank()) lastArtist = newArtist
            if (!newMediaId.isNullOrBlank()) lastMediaId = newMediaId
            if (newDuration > 0L) lastDurationMs = newDuration

            val currentTrackId = "$lastTitle|$lastArtist"
            if (newArt != null) {
                val sig = SpotifySessionController.computeArtSignature(newArt)
                if (sig != 0L) {
                    lastAlbumArt = newArt
                    lastAlbumArtSig = sig
                    lastMetadataArtSig = sig
                    lastMetadataArtTrack = currentTrackId
                    progressHandler.removeCallbacks(artCatchupRunnable)
                }
            } else if (trackMetaChanged) {
                lastMetadataArtSig = 0L
                lastMetadataArtTrack = null
                extractArtFromActiveNotificationsForCurrentTrack()
                scheduleArtCatchupIfMissing(currentTrackId)
            }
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

        val trackKey = "$lastTitle|$lastArtist|$lastDurationMs|$lastAlbumArtSig"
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

        syncProgressTicker(
            shouldAnimate = shouldAnimate,
            settings = settings,
            hasWidgets = appWidgetIds.isNotEmpty(),
            showingLyrics = showingLyrics,
            rescheduleIfActive = forceFullRender
        )
    }
}
