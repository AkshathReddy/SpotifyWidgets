package com.example.spotifywidgets

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRendererTest {

    @Test
    fun classifySize_coversAllGridBuckets() {
        assertEquals(WidgetSizeBucket.TINY, WidgetRenderer.classifySize(130f, 65f))
        assertEquals(WidgetSizeBucket.COMPACT_WIDE, WidgetRenderer.classifySize(280f, 70f))
        assertEquals(WidgetSizeBucket.MINI_TALL, WidgetRenderer.classifySize(150f, 140f))
        assertEquals(WidgetSizeBucket.STANDARD, WidgetRenderer.classifySize(300f, 140f))
        assertEquals(WidgetSizeBucket.LARGE_WIDE, WidgetRenderer.classifySize(380f, 220f))
        assertEquals(WidgetSizeBucket.LARGE_TALL, WidgetRenderer.classifySize(280f, 260f))
    }

    @Test
    fun selectLayoutRes_respectsDisplayModeAndSizeBucket() {
        assertEquals(
            R.layout.widget_spotify,
            WidgetRenderer.selectLayoutRes(WidgetSizeBucket.STANDARD, WidgetDisplayMode.SQUARE)
        )
        assertEquals(
            R.layout.widget_spotify_left_third,
            WidgetRenderer.selectLayoutRes(WidgetSizeBucket.STANDARD, WidgetDisplayMode.LEFT_THIRD)
        )
        assertEquals(
            R.layout.widget_spotify_compact,
            WidgetRenderer.selectLayoutRes(WidgetSizeBucket.COMPACT_WIDE, WidgetDisplayMode.SQUARE)
        )
        assertEquals(
            R.layout.widget_spotify_compact_left_third,
            WidgetRenderer.selectLayoutRes(WidgetSizeBucket.COMPACT_WIDE, WidgetDisplayMode.LEFT_THIRD)
        )
        assertEquals(
            R.layout.widget_spotify_large,
            WidgetRenderer.selectLayoutRes(WidgetSizeBucket.LARGE_TALL, WidgetDisplayMode.SQUARE)
        )
        assertEquals(
            R.layout.widget_spotify_large_left_third,
            WidgetRenderer.selectLayoutRes(WidgetSizeBucket.LARGE_TALL, WidgetDisplayMode.LEFT_THIRD)
        )
    }

    @Test
    fun formatDuration_formatsMinutesAndHours() {
        assertEquals("0:00", WidgetRenderer.formatDuration(0L))
        assertEquals("3:05", WidgetRenderer.formatDuration(185_000L))
        assertEquals("1:02:03", WidgetRenderer.formatDuration(3_723_000L))
    }

    @Test
    fun defaults_preserveOriginalWidgetAppearanceAndAlbumPatterns() {
        val current = GradientStyle.DIAGONAL_CLASSIC
        assertTrue(current.isCurrentDefault)
        assertTrue(current.title.contains("Current"))
        assertEquals(current, GradientStyle.fromId(null))
        assertEquals(current, GradientStyle.fromId("album_diagonal"))
        assertEquals(GradientStyle.HORIZONTAL, GradientStyle.fromId("album_horizontal"))
        assertEquals(GradientStyle.RADIAL_SPOTLIGHT, GradientStyle.fromId("album_radial"))

        val defaults = WidgetSettings()
        assertEquals(1.0f, defaults.buttonScale, 0.001f)
        assertEquals(1.0f, defaults.flowingGradientSpeed, 0.001f)
        assertFalse(defaults.enableLyrics)
        assertTrue(defaults.backgroundKeepAlive)
        assertEquals(0L, SpotifySessionController.computeArtSignature(null))
        assertEquals(LyricsControlsPosition.TOP_LEFT, defaults.lyricsControlsPosition)
        assertEquals(LyricsControlsPosition.TOP_RIGHT, LyricsControlsPosition.fromId("top_right"))
        assertEquals(LyricsControlsPosition.TOP_LEFT, LyricsControlsPosition.fromId("top_left"))
        assertEquals(LyricsControlsPosition.BOTTOM_LEFT, LyricsControlsPosition.fromId("bottom_left"))
        assertEquals(LyricsControlsPosition.TOP_LEFT, LyricsControlsPosition.fromId(null))
        assertEquals(3, LyricsControlsPosition.entries.size)
        assertEquals(25, defaults.tickRateFps)
        assertEquals(25, defaults.flowingGradientTickRateFps)
        val splitRates = defaults.copy(tickRateFps = 5, flowingGradientTickRateFps = 20)
        assertEquals(5, splitRates.tickRateFps)
        assertEquals(20, splitRates.flowingGradientTickRateFps)
        assertTrue(GradientStyle.FLOWING.isAnimated)
        assertFalse(GradientStyle.GLASSY_BLUR.isAnimated)
        assertFalse(GradientStyle.GLASSY_GAUSSIAN.isAnimated)
        assertFalse(GradientStyle.GLASSY_WALLPAPER.isAnimated)
        assertTrue(GradientStyle.GLASSY_BLUR.isGlassy)
        assertTrue(GradientStyle.GLASSY_GAUSSIAN.isGlassy)
        assertTrue(GradientStyle.GLASSY_WALLPAPER.isGlassy)
        assertFalse(GradientStyle.DIAGONAL_CLASSIC.isGlassy)
        assertEquals(0.5f, defaults.wallpaperOffsetX, 0.001f)
        assertEquals(0.35f, defaults.wallpaperOffsetY, 0.001f)
        assertEquals(1.0f, defaults.wallpaperBlurStrength, 0.001f)
        assertEquals(1.0f, defaults.configFor(ProgressStyle.WAVY).speed, 0.001f)
        assertEquals(1.0f, defaults.configFor(ProgressStyle.WAVY).heightScale, 0.001f)
        assertEquals(1.0f, defaults.configFor(ProgressStyle.WAVY).lengthScale, 0.001f)
        assertFalse(defaults.configFor(ProgressStyle.WAVY).reverseFlow)
        val customized = defaults.withConfigFor(
            ProgressStyle.EQUALIZER_BARS,
            ProgressAnimConfig(speed = 1.6f, heightScale = 1.8f, lengthScale = 0.5f, reverseFlow = true)
        )
        assertEquals(1.6f, customized.configFor(ProgressStyle.EQUALIZER_BARS).speed, 0.001f)
        assertEquals(1.0f, customized.configFor(ProgressStyle.WAVY).speed, 0.001f)
        assertTrue(customized.configFor(ProgressStyle.EQUALIZER_BARS).reverseFlow)
        assertFalse(customized.configFor(ProgressStyle.WAVY).reverseFlow)
        assertEquals(WidgetFont.GOOGLE_SANS, defaults.widgetFont)
        assertEquals(ButtonStyle.SOLID, defaults.buttonStyle)
        assertEquals(ProgressStyle.WAVY, defaults.progressStyle)
        assertTrue(ProgressStyle.EQUALIZER_BARS.isAnimated)
        assertFalse(ProgressStyle.STRAIGHT.isAnimated)
        assertTrue(ButtonStyle.entries.size >= 4)
        assertTrue(ProgressStyle.entries.size >= 5)
        assertEquals(2, WidgetFont.entries.size)
    }

    @Test
    fun spotifyFiltering_andBufferingAnimationAndLastTrackPersistenceHelpers() {
        assertTrue(SpotifySessionController.isSpotifyPackage("com.spotify.music"))
        assertTrue(SpotifySessionController.isSpotifyPackage("com.spotify.lite"))
        assertFalse(SpotifySessionController.isSpotifyPackage("com.android.chrome"))
        assertFalse(SpotifySessionController.isSpotifyPackage("com.google.android.youtube"))
        assertFalse(SpotifySessionController.isSpotifyPackage(null))

        assertTrue(
            SpotifySessionController.shouldAnimatePlayback(
                state = PlaybackState.STATE_PLAYING,
                lastPlayingElapsedMs = 0L,
                nowElapsedMs = 10_000L
            )
        )
        assertTrue(
            SpotifySessionController.shouldAnimatePlayback(
                state = PlaybackState.STATE_BUFFERING,
                lastPlayingElapsedMs = 8_500L,
                nowElapsedMs = 10_000L
            )
        )
        assertTrue(
            SpotifySessionController.shouldAnimatePlayback(
                state = PlaybackState.STATE_BUFFERING,
                lastPlayingElapsedMs = 5_000L,
                nowElapsedMs = 10_000L
            )
        )
        assertFalse(
            SpotifySessionController.shouldAnimatePlayback(
                state = PlaybackState.STATE_BUFFERING,
                lastPlayingElapsedMs = 5_000L,
                nowElapsedMs = 20_000L
            )
        )
        assertFalse(
            SpotifySessionController.shouldAnimatePlayback(
                state = PlaybackState.STATE_PAUSED,
                lastPlayingElapsedMs = 9_900L,
                nowElapsedMs = 10_000L
            )
        )

        assertFalse(LastPlaybackState().hasRealTrack)
        assertTrue(LastPlaybackState(title = "One Thing Right", artist = "Marshmello").hasRealTrack)
    }

    @Test
    fun lyricsRepository_parsesSyncedLrcAndFindsActiveLine() {
        val raw = """
            [00:12.34] First verse line
            [00:25.50][00:55.00] Repeated chorus line
            [00:40.00] Second verse line
        """.trimIndent()
        val lines = LyricsRepository.parseLrc(raw)
        assertEquals(4, lines.size)
        assertEquals(12_340L, lines[0].timeMs)
        assertEquals("First verse line", lines[0].text)
        assertEquals(25_500L, lines[1].timeMs)
        assertEquals("Repeated chorus line", lines[1].text)
        assertEquals(40_000L, lines[2].timeMs)
        assertEquals(55_000L, lines[3].timeMs)

        assertEquals(-1, LyricsRepository.findActiveLineIndex(lines, 5_000L))
        assertEquals(0, LyricsRepository.findActiveLineIndex(lines, 15_000L))
        assertEquals(2, LyricsRepository.findActiveLineIndex(lines, 42_000L))
        assertEquals(3, LyricsRepository.findActiveLineIndex(lines, 90_000L))
    }
}
