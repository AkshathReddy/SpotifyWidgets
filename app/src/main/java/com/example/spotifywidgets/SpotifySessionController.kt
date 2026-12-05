package com.example.spotifywidgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.service.notification.NotificationListenerService
import android.view.KeyEvent

object SpotifySessionController {

    const val ACTION_DIRECT_PLAY_PAUSE = "com.example.spotifywidgets.DIRECT_PLAY_PAUSE"
    const val ACTION_DIRECT_NEXT = "com.example.spotifywidgets.DIRECT_NEXT"
    const val ACTION_DIRECT_PREVIOUS = "com.example.spotifywidgets.DIRECT_PREVIOUS"
    const val ACTION_TOGGLE_LYRICS = "com.example.spotifywidgets.TOGGLE_LYRICS"

    private const val SPOTIFY_MAIN_PACKAGE = "com.spotify.music"
    private const val SPOTIFY_LITE_PACKAGE = "com.spotify.lite"
    private const val SPOTIFY_MEDIA_BUTTON_RECEIVER = "com.spotify.music.internal.receiver.MediaButtonReceiver"

    val SPOTIFY_PACKAGES: Set<String> = setOf(SPOTIFY_MAIN_PACKAGE, SPOTIFY_LITE_PACKAGE)

    fun isSpotifyPackage(packageName: String?): Boolean {
        return packageName != null && packageName in SPOTIFY_PACKAGES
    }

    /**
     * Keeps waveform and gradient animations running continuously across brief buffering transitions
     * instead of stopping and restarting the ticker mid-track or on transient buffer dips.
     */
    fun shouldAnimatePlayback(
        state: Int?,
        lastPlayingElapsedMs: Long,
        nowElapsedMs: Long,
        bufferingGraceMs: Long = 2500L
    ): Boolean {
        return when (state) {
            PlaybackState.STATE_PLAYING -> true
            PlaybackState.STATE_BUFFERING ->
                lastPlayingElapsedMs > 0L && (nowElapsedMs - lastPlayingElapsedMs) in 0L..bufferingGraceMs
            else -> false
        }
    }

    fun requestServiceRebindIfNeeded(context: Context) {
        if (SpotifyNotificationService.isServiceRunning) return
        try {
            NotificationListenerService.requestRebind(
                ComponentName(context.applicationContext, SpotifyNotificationService::class.java)
            )
        } catch (_: Exception) {
        }
    }

    fun findActiveSpotifyController(context: Context): MediaController? {
        return try {
            val mm = context.applicationContext.getSystemService(Context.MEDIA_SESSION_SERVICE)
                as? MediaSessionManager ?: return null
            val listener = ComponentName(context.applicationContext, SpotifyNotificationService::class.java)
            val controllers = mm.getActiveSessions(listener).filter { isSpotifyPackage(it.packageName) }
            controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_BUFFERING }
                ?: controllers.firstOrNull()
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Dispatches play/pause/skip strictly to Spotify.
     * Returns true if an active Spotify MediaController handled the command immediately,
     * or false if Spotify had to be woken in the background via ACTION_MEDIA_BUTTON.
     */
    fun dispatchCommand(
        context: Context,
        action: String,
        existingController: MediaController? = null
    ): Boolean {
        requestServiceRebindIfNeeded(context)
        val controller = existingController?.takeIf { isSpotifyPackage(it.packageName) }
            ?: findActiveSpotifyController(context)

        if (controller != null) {
            when (action) {
                ACTION_DIRECT_PLAY_PAUSE -> {
                    val state = controller.playbackState?.state
                    if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                        controller.transportControls.pause()
                    } else {
                        controller.transportControls.play()
                    }
                }
                ACTION_DIRECT_NEXT -> controller.transportControls.skipToNext()
                ACTION_DIRECT_PREVIOUS -> controller.transportControls.skipToPrevious()
            }
            return true
        }

        val keyCode = when (action) {
            ACTION_DIRECT_PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY
            ACTION_DIRECT_NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            ACTION_DIRECT_PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> return false
        }

        val spotifyPkg = findInstalledSpotifyPackage(context)
        if (spotifyPkg != null) {
            sendMediaButtonToPackage(context, spotifyPkg, keyCode)
        } else {
            val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
        return false
    }

    private fun findInstalledSpotifyPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in listOf(SPOTIFY_MAIN_PACKAGE, SPOTIFY_LITE_PACKAGE)) {
            val installed = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            } catch (_: Exception) {
                false
            }
            if (installed) return pkg
        }
        return null
    }

    private fun sendMediaButtonToPackage(context: Context, packageName: String, keyCode: Int) {
        val appCtx = context.applicationContext
        val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val upEvent = KeyEvent(KeyEvent.ACTION_UP, keyCode)

        if (packageName == SPOTIFY_MAIN_PACKAGE) {
            try {
                val explicitDown = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    component = ComponentName(SPOTIFY_MAIN_PACKAGE, SPOTIFY_MEDIA_BUTTON_RECEIVER)
                    putExtra(Intent.EXTRA_KEY_EVENT, downEvent)
                    addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
                }
                val explicitUp = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    component = ComponentName(SPOTIFY_MAIN_PACKAGE, SPOTIFY_MEDIA_BUTTON_RECEIVER)
                    putExtra(Intent.EXTRA_KEY_EVENT, upEvent)
                    addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
                }
                appCtx.sendOrderedBroadcast(explicitDown, null)
                appCtx.sendOrderedBroadcast(explicitUp, null)
            } catch (_: Exception) {
            }
        }

        // Also send package-scoped ACTION_MEDIA_BUTTON so Spotify's active media receiver handles it
        // regardless of internal receiver class variations across Spotify versions.
        try {
            val pkgDown = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage(packageName)
                putExtra(Intent.EXTRA_KEY_EVENT, downEvent)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
            }
            val pkgUp = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage(packageName)
                putExtra(Intent.EXTRA_KEY_EVENT, upEvent)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
            }
            appCtx.sendOrderedBroadcast(pkgDown, null)
            appCtx.sendOrderedBroadcast(pkgUp, null)
        } catch (_: Exception) {
        }
    }
}
