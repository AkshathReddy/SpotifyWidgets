package com.example.spotifywidgets

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

data class LyricLine(
    val timeMs: Long,
    val text: String
)

enum class LyricsFetchStatus {
    LOADING,
    FOUND_SYNCED,
    FOUND_PLAIN,
    NOT_FOUND
}

data class TrackLyrics(
    val trackKey: String,
    val status: LyricsFetchStatus,
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLines: List<String> = emptyList()
)

object LyricsRepository {

    private const val MAX_CACHE_ENTRIES = 40
    private val TIMESTAMP_REGEX = Regex("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?\\]")

    private val cache = ConcurrentHashMap<String, TrackLyrics>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    fun makeTrackKey(title: String, artist: String): String {
        return "${title.trim().lowercase()}|${artist.trim().lowercase()}"
    }

    fun getCached(title: String, artist: String): TrackLyrics? {
        if (title.isBlank() || title == LastPlaybackStore.DEFAULT_TITLE) return null
        return cache[makeTrackKey(title, artist)]
    }

    fun fetchIfNeeded(
        title: String,
        artist: String,
        durationMs: Long,
        onLoaded: (TrackLyrics) -> Unit
    ) {
        if (title.isBlank() || title == LastPlaybackStore.DEFAULT_TITLE) return
        val key = makeTrackKey(title, artist)
        val existing = cache[key]
        if (existing != null) {
            onLoaded(existing)
            return
        }
        if (!inFlight.add(key)) return

        executor.execute {
            val result = try {
                fetchFromLrcLib(key, title, artist, durationMs)
            } catch (_: Exception) {
                TrackLyrics(trackKey = key, status = LyricsFetchStatus.NOT_FOUND)
            }
            if (cache.size >= MAX_CACHE_ENTRIES) {
                val oldestKey = cache.keys.firstOrNull()
                if (oldestKey != null) cache.remove(oldestKey)
            }
            cache[key] = result
            inFlight.remove(key)
            mainHandler.post { onLoaded(result) }
        }
    }

    fun parseLrc(syncedLyrics: String): List<LyricLine> {
        if (syncedLyrics.isBlank()) return emptyList()
        val parsed = ArrayList<LyricLine>()
        syncedLyrics.lineSequence().forEach { rawLine ->
            val matches = TIMESTAMP_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) return@forEach
            val lastMatch = matches.last()
            val text = rawLine.substring(lastMatch.range.last + 1).trim()
            if (text.isBlank()) return@forEach

            for (match in matches) {
                val mins = match.groupValues[1].toLongOrNull() ?: 0L
                val secs = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = mins * 60_000L + secs * 1000L + millis
                parsed.add(LyricLine(timeMs = totalMs, text = text))
            }
        }
        parsed.sortBy { it.timeMs }
        return parsed
    }

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var ans = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }

    private fun fetchFromLrcLib(
        key: String,
        title: String,
        artist: String,
        durationMs: Long
    ): TrackLyrics {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val encodedTitle = URLEncoder.encode(cleanTitle, "UTF-8")
        val encodedArtist = URLEncoder.encode(cleanArtist, "UTF-8")

        val exactUrl = buildString {
            append("https://lrclib.net/api/get?track_name=")
            append(encodedTitle)
            if (cleanArtist.isNotBlank() && cleanArtist != LastPlaybackStore.DEFAULT_ARTIST) {
                append("&artist_name=")
                append(encodedArtist)
            }
            if (durationMs > 0L) {
                append("&duration=")
                append((durationMs / 1000L).coerceAtLeast(1L))
            }
        }

        val exactJson = httpGetJson(exactUrl)?.let {
            try {
                JSONObject(it)
            } catch (_: Exception) {
                null
            }
        }
        if (exactJson != null) {
            parseLyricsJsonObject(key, exactJson)?.let { return it }
        }

        val searchUrl = buildString {
            append("https://lrclib.net/api/search?track_name=")
            append(encodedTitle)
            if (cleanArtist.isNotBlank() && cleanArtist != LastPlaybackStore.DEFAULT_ARTIST) {
                append("&artist_name=")
                append(encodedArtist)
            }
        }
        val searchBody = httpGetJson(searchUrl)
        if (!searchBody.isNullOrBlank()) {
            try {
                val arr = JSONArray(searchBody)
                for (i in 0 until minOf(arr.length(), 5)) {
                    val item = arr.optJSONObject(i) ?: continue
                    parseLyricsJsonObject(key, item)?.let { return it }
                }
            } catch (_: Exception) {
            }
        }

        return TrackLyrics(trackKey = key, status = LyricsFetchStatus.NOT_FOUND)
    }

    private fun parseLyricsJsonObject(key: String, obj: JSONObject): TrackLyrics? {
        val syncedRaw = obj.optString("syncedLyrics", "").takeIf { it != "null" && it.isNotBlank() }
        if (syncedRaw != null) {
            val lines = parseLrc(syncedRaw)
            if (lines.isNotEmpty()) {
                return TrackLyrics(
                    trackKey = key,
                    status = LyricsFetchStatus.FOUND_SYNCED,
                    syncedLines = lines
                )
            }
        }
        val plainRaw = obj.optString("plainLyrics", "").takeIf { it != "null" && it.isNotBlank() }
        if (plainRaw != null) {
            val plainLines = plainRaw.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
            if (plainLines.isNotEmpty()) {
                return TrackLyrics(
                    trackKey = key,
                    status = LyricsFetchStatus.FOUND_PLAIN,
                    plainLines = plainLines
                )
            }
        }
        return null
    }

    private fun httpGetJson(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "SpotifyWidgets/2.0 (Android Widget)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                reader.readText()
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
