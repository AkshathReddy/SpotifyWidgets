package com.example.spotifywidgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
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
    private val KNOWN_SPOTIFY_MEDIA_BUTTON_RECEIVERS = listOf(
        "com.spotify.mediasession.mediasession.receiver.MediaButtonReceiver",
        "com.spotify.music.internal.receiver.MediaButtonReceiver"
    )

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
        bufferingGraceMs: Long = 12000L
    ): Boolean {
        return when (state) {
            PlaybackState.STATE_PLAYING -> true
            PlaybackState.STATE_BUFFERING ->
                lastPlayingElapsedMs > 0L && (nowElapsedMs - lastPlayingElapsedMs) in 0L..bufferingGraceMs
            else -> false
        }
    }

    /**
     * Computes a fast content signature across dimensions and a 5x5 pixel sample grid
     * so track artwork changes with identical dimensions (e.g. 640x640 -> 640x640)
     * are still detected reliably.
     */
    fun computeArtSignature(bitmap: Bitmap?): Long {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return 0L
        val w = bitmap.width
        val h = bitmap.height
        var hash = (w.toLong() shl 16) xor h.toLong()
        for (ry in 0 until 5) {
            val y = ((ry + 0.5f) * h / 5f).toInt().coerceIn(0, h - 1)
            for (rx in 0 until 5) {
                val x = ((rx + 0.5f) * w / 5f).toInt().coerceIn(0, w - 1)
                hash = hash * 31L + bitmap.getPixel(x, y).toLong()
            }
        }
        return if (hash == 0L) 1L else hash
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
        val controller = findActiveSpotifyController(context)
            ?: existingController?.takeIf { isSpotifyPackage(it.packageName) }

        if (controller != null) {
            val state = controller.playbackState?.state
            when (action) {
                ACTION_DIRECT_PLAY_PAUSE -> {
                    if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                        controller.transportControls.pause()
                    } else {
                        controller.transportControls.play()
                        if (state == null || state == PlaybackState.STATE_NONE || state == PlaybackState.STATE_STOPPED) {
                            sendMediaButtonToPackage(
                                context,
                                controller.packageName ?: SPOTIFY_MAIN_PACKAGE,
                                KeyEvent.KEYCODE_MEDIA_PLAY
                            )
                            return false
                        }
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

        val spotifyPkg = findInstalledSpotifyPackage(context) ?: SPOTIFY_MAIN_PACKAGE
        // Never fall back to global AudioManager.dispatchMediaKeyEvent: that hijacks
        // background apps like YouTube when Spotify has no active session.
        sendMediaButtonToPackage(context, spotifyPkg, keyCode)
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

    private fun resolveSpotifyMediaButtonComponents(context: Context, packageName: String): List<ComponentName> {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(packageName)
        val resolved = try {
            val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryBroadcastReceivers(probe, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryBroadcastReceivers(probe, 0)
            }
            matches.mapNotNull { info ->
                val actInfo = info.activityInfo ?: return@mapNotNull null
                if (!actInfo.exported) return@mapNotNull null
                ComponentName(actInfo.packageName, actInfo.name)
            }
        } catch (_: Exception) {
            emptyList()
        }
        if (resolved.isNotEmpty()) return resolved
        return if (packageName == SPOTIFY_MAIN_PACKAGE) {
            KNOWN_SPOTIFY_MEDIA_BUTTON_RECEIVERS.map { ComponentName(packageName, it) }
        } else {
            emptyList()
        }
    }

    private fun sendMediaButtonToPackage(context: Context, packageName: String, keyCode: Int) {
        val appCtx = context.applicationContext
        val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val upEvent = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        val components = resolveSpotifyMediaButtonComponents(appCtx, packageName)

        var sentExplicit = false
        for (component in components) {
            try {
                val explicitDown = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    this.component = component
                    `package` = packageName
                    putExtra(Intent.EXTRA_KEY_EVENT, downEvent)
                    addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
                }
                val explicitUp = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    this.component = component
                    `package` = packageName
                    putExtra(Intent.EXTRA_KEY_EVENT, upEvent)
                    addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
                }
                appCtx.sendOrderedBroadcast(explicitDown, null)
                appCtx.sendOrderedBroadcast(explicitUp, null)
                sentExplicit = true
            } catch (_: Exception) {
            }
        }

        if (!sentExplicit) {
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
}
