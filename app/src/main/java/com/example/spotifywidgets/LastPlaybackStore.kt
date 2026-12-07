package com.example.spotifywidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream

data class LastPlaybackState(
    val title: String = LastPlaybackStore.DEFAULT_TITLE,
    val artist: String = LastPlaybackStore.DEFAULT_ARTIST,
    val mediaId: String? = null,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val albumArt: Bitmap? = null
) {
    val hasRealTrack: Boolean
        get() = title.isNotBlank() && title != LastPlaybackStore.DEFAULT_TITLE
}

object LastPlaybackStore {
    const val DEFAULT_TITLE = "Not Playing"
    const val DEFAULT_ARTIST = "Open Spotify"

    private const val PREFS_NAME = "spotify_last_playback_prefs"
    private const val KEY_TITLE = "last_title"
    private const val KEY_ARTIST = "last_artist"
    private const val KEY_MEDIA_ID = "last_media_id"
    private const val KEY_DURATION_MS = "last_duration_ms"
    private const val KEY_POSITION_MS = "last_position_ms"
    private const val KEY_ART_SIGNATURE = "last_art_signature"
    private const val ART_FILENAME = "last_spotify_art.jpg"

    @Volatile
    private var cachedArt: Bitmap? = null

    @Volatile
    private var cachedArtSignature: String? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(
        context: Context,
        title: String,
        artist: String,
        mediaId: String?,
        durationMs: Long,
        positionMs: Long,
        albumArt: Bitmap?
    ) {
        if (title.isBlank() || title == DEFAULT_TITLE) return

        val appCtx = context.applicationContext
        val p = prefs(appCtx)
        val pixelSig = SpotifySessionController.computeArtSignature(albumArt)
        val artSig = "$title|$artist|$pixelSig|${mediaId ?: ""}"

        p.edit()
            .putString(KEY_TITLE, title)
            .putString(KEY_ARTIST, artist)
            .putString(KEY_MEDIA_ID, mediaId)
            .putLong(KEY_DURATION_MS, durationMs.coerceAtLeast(0L))
            .putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
            .apply()

        if (albumArt != null && !albumArt.isRecycled && artSig != cachedArtSignature) {
            try {
                val target = File(appCtx.filesDir, ART_FILENAME)
                val tmp = File(appCtx.filesDir, "$ART_FILENAME.tmp")
                FileOutputStream(tmp).use { out ->
                    albumArt.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                if (target.exists()) {
                    target.delete()
                }
                if (tmp.renameTo(target)) {
                    cachedArt = albumArt
                    cachedArtSignature = artSig
                    p.edit().putString(KEY_ART_SIGNATURE, artSig).apply()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun updatePosition(context: Context, positionMs: Long) {
        prefs(context.applicationContext)
            .edit()
            .putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
            .apply()
    }

    fun load(context: Context): LastPlaybackState {
        val appCtx = context.applicationContext
        val p = prefs(appCtx)
        val title = p.getString(KEY_TITLE, DEFAULT_TITLE) ?: DEFAULT_TITLE
        if (title.isBlank() || title == DEFAULT_TITLE) {
            return LastPlaybackState()
        }

        val artist = p.getString(KEY_ARTIST, DEFAULT_ARTIST) ?: DEFAULT_ARTIST
        val mediaId = p.getString(KEY_MEDIA_ID, null)
        val durationMs = p.getLong(KEY_DURATION_MS, 0L).coerceAtLeast(0L)
        val positionMs = p.getLong(KEY_POSITION_MS, 0L).coerceIn(
            0L,
            if (durationMs > 0L) durationMs else Long.MAX_VALUE
        )

        val art = loadArtBitmap(appCtx)
        return LastPlaybackState(
            title = title,
            artist = artist,
            mediaId = mediaId,
            durationMs = durationMs,
            positionMs = positionMs,
            albumArt = art
        )
    }

    private fun loadArtBitmap(appCtx: Context): Bitmap? {
        val cached = cachedArt
        if (cached != null && !cached.isRecycled) return cached
        val file = File(appCtx.filesDir, ART_FILENAME)
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)?.also {
                cachedArt = it
                cachedArtSignature = prefs(appCtx).getString(KEY_ART_SIGNATURE, null)
            }
        } catch (_: Exception) {
            null
        }
    }
}
