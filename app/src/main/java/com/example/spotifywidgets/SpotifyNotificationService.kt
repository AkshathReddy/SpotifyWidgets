package com.example.spotifywidgets

import android.app.Notification
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.palette.graphics.Palette
import androidx.core.graphics.ColorUtils
import kotlin.math.min
import kotlin.math.roundToInt

class SpotifyNotificationService : NotificationListenerService() {

    private var mediaController: MediaController? = null
    
    private var lastTitle: String = "Not Playing"
    private var lastArtist: String = "Open Spotify"
    private var lastAlbumArt: Bitmap? = null
    private var lastMediaId: String? = null
    
    private var lastColor1: Int = Color.parseColor("#111111")
    private var lastColor2: Int = Color.parseColor("#000000")
    private var lastTextColor: Int = Color.WHITE
    private var lastButtonColor: Int = Color.WHITE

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
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction("com.example.spotifywidgets.DIRECT_PLAY_PAUSE")
            addAction("com.example.spotifywidgets.DIRECT_NEXT")
            addAction("com.example.spotifywidgets.DIRECT_PREVIOUS")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(widgetActionReceiver, filter, 2) // 2 is Context.RECEIVER_EXPORTED
        } else {
            registerReceiver(widgetActionReceiver, filter)
        }
        findActiveMediaSession()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        findActiveMediaSession()
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(widgetActionReceiver)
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
        } catch (e: Exception) {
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
                        kotlin.math.max(1, drawable.intrinsicWidth), 
                        kotlin.math.max(1, drawable.intrinsicHeight), 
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
                
                // Fallback: check any active media notification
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
            if (controllers != null && controllers.isNotEmpty()) {
                val spotifyController = controllers.firstOrNull { it.packageName == "com.spotify.music" || it.packageName == "com.spotify.lite" }
                    ?: controllers.firstOrNull()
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
            // Update art even if it's just a state change on the same controller
            extractArtFromNotification(sbn)
            updateWidgetFromSession()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == "com.spotify.music") {
            mediaController?.unregisterCallback(callback)
            mediaController = null
            // Update widget immediately so the play/pause button flips to "Play",
            // while retaining the cached album art and text!
            updateWidgetFromSession()
        }
    }

    private fun getRoundedCornerBitmap(bitmap: Bitmap, pixels: Float): Bitmap {
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint()
        val rect = Rect(0, 0, bitmap.width, bitmap.height)
        val rectF = RectF(rect)

        paint.isAntiAlias = true
        canvas.drawARGB(0, 0, 0, 0)
        paint.color = Color.BLACK
        canvas.drawRoundRect(rectF, pixels, pixels, paint)

        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(bitmap, rect, rect, paint)

        return output
    }

    private fun isColorDark(color: Int): Boolean {
        val darkness = 1 - (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255
        return darkness >= 0.5
    }

    private fun manipulateColor(color: Int, factor: Float): Int {
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).roundToInt()
        val g = (Color.green(color) * factor).roundToInt()
        val b = (Color.blue(color) * factor).roundToInt()
        return Color.argb(
            a,
            min(r, 255),
            min(g, 255),
            min(b, 255)
        )
    }

    private fun updateWidgetFromSession() {
        val metadata = mediaController?.metadata
        val playbackState = mediaController?.playbackState
        
        if (metadata != null) {
            lastTitle = metadata.getString(MediaMetadata.METADATA_KEY_TITLE) ?: lastTitle
            lastArtist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: lastArtist
            lastAlbumArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: lastAlbumArt
            lastMediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) ?: lastMediaId
        }

        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING

        val appWidgetManager = AppWidgetManager.getInstance(this)
        val componentName = ComponentName(this, SpotifyWidgetProvider::class.java)
        val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)

        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(packageName, R.layout.widget_spotify)
            views.setTextViewText(R.id.track_name, lastTitle)
            views.setTextViewText(R.id.artist_name, lastArtist)
            
            var color1 = Color.parseColor("#443355")
            var color2 = Color.parseColor("#221133")
            var textColor = Color.WHITE
            var buttonColor = Color.WHITE
            
            val density = resources.displayMetrics.density
            
            if (lastAlbumArt != null) {
                // Resize art to 128dp so corner radius is proportionally accurate
                val artSizePx = (128 * density).toInt()
                val scaledArt = Bitmap.createScaledBitmap(lastAlbumArt!!, artSizePx, artSizePx, true)
                val cornerRadiusPx = 24f * density
                
                val roundedArt = getRoundedCornerBitmap(scaledArt, cornerRadiusPx)
                views.setImageViewBitmap(R.id.album_art, roundedArt)
                
                val palette = Palette.from(lastAlbumArt!!).generate()
                val dominant = palette.dominantSwatch ?: palette.mutedSwatch
                val secondary = palette.vibrantSwatch ?: palette.darkVibrantSwatch ?: palette.mutedSwatch

                if (dominant != null) {
                    color1 = dominant.rgb
                    color2 = if (secondary != null && secondary.rgb != dominant.rgb) {
                        secondary.rgb
                    } else {
                        manipulateColor(color1, 0.6f)
                    }
                    
                    textColor = if (isColorDark(color1)) Color.WHITE else Color.BLACK
                    
                    // Find the best contrasting theme color from the cover for the buttons
                    val candidates = listOfNotNull(
                        palette.vibrantSwatch,
                        palette.lightVibrantSwatch,
                        palette.darkVibrantSwatch,
                        palette.mutedSwatch,
                        palette.lightMutedSwatch,
                        palette.darkMutedSwatch
                    )
                    
                    var bestSwatch: Palette.Swatch? = null
                    var bestContrast = -1.0
                    
                    for (swatch in candidates) {
                        if (swatch.rgb == color1) continue // Skip the background color itself
                        val contrast = ColorUtils.calculateContrast(swatch.rgb, color1)
                        if (contrast > bestContrast) {
                            bestContrast = contrast
                            bestSwatch = swatch
                        }
                    }
                    
                    // If the best contrast is highly readable (>= 3.0), use it. Otherwise fallback to text color.
                    buttonColor = if (bestSwatch != null && bestContrast >= 3.0) {
                        bestSwatch.rgb
                    } else {
                        textColor
                    }
                }
            } else {
                color1 = Color.parseColor("#990011") // Neon red darkened
                color2 = Color.parseColor("#0a0000") // Very dark red/black
                textColor = Color.WHITE
                buttonColor = Color.WHITE
                
                val defaultArt = BitmapFactory.decodeResource(resources, R.drawable.ic_launcher_foreground)
                if (defaultArt != null) {
                    val artSizePx = (128 * density).toInt()
                    val scaledArt = Bitmap.createScaledBitmap(defaultArt, artSizePx, artSizePx, true)
                    val cornerRadiusPx = 24f * density
                    val roundedArt = getRoundedCornerBitmap(scaledArt, cornerRadiusPx)
                    views.setImageViewBitmap(R.id.album_art, roundedArt)
                } else {
                    views.setImageViewResource(R.id.album_art, android.R.color.transparent)
                }
            }

            // Generate Gradient Background Bitmap
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            var minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            var minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            if (minWidth <= 0) minWidth = 300
            if (minHeight <= 0) minHeight = 120

            val pxWidth = (minWidth * density).toInt()
            val pxHeight = (minHeight * density).toInt()

            val gradientBitmap = Bitmap.createBitmap(pxWidth, pxHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(gradientBitmap)
            val paint = Paint()
            paint.isAntiAlias = true
            
            val shader = LinearGradient(
                0f, 0f, pxWidth.toFloat(), pxHeight.toFloat(), 
                color1, color2, Shader.TileMode.CLAMP
            )
            paint.shader = shader
            val radius = 21f * density
            canvas.drawRoundRect(RectF(0f, 0f, pxWidth.toFloat(), pxHeight.toFloat()), radius, radius, paint)

            views.setImageViewBitmap(R.id.background_image, gradientBitmap)

            // Apply Text Colors
            views.setTextColor(R.id.track_name, textColor)
            val subColor = if (textColor == Color.WHITE) Color.parseColor("#DDDDDD") else Color.parseColor("#444444")
            views.setTextColor(R.id.artist_name, subColor)
            
            // Apply icon tints using the inverted button color
            views.setInt(R.id.btn_prev, "setColorFilter", buttonColor)
            views.setInt(R.id.btn_play_pause, "setColorFilter", buttonColor)
            views.setInt(R.id.btn_next, "setColorFilter", buttonColor)

            // Update Play/Pause Icon
            if (isPlaying) {
                views.setImageViewResource(R.id.btn_play_pause, R.drawable.ic_pause_solid)
            } else {
                views.setImageViewResource(R.id.btn_play_pause, R.drawable.ic_play_solid)
            }

            SpotifyWidgetProvider.setupIntents(this, views)
            
            // Handle album art click (open Now Playing screen explicitly)
            val nowPlayingIntent = Intent("com.spotify.mobile.android.ui.action.player.SHOW")
            nowPlayingIntent.component = android.content.ComponentName("com.spotify.music", "com.spotify.music.MainActivity")
            nowPlayingIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            
            val pendingIntent = android.app.PendingIntent.getActivity(
                this, 1, nowPlayingIntent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.album_art, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
