package com.example.spotifywidgets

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
        assertEquals(1.0f, defaults.animationSpeed, 0.001f)
        assertEquals(WidgetFont.GOOGLE_SANS, defaults.widgetFont)
        assertEquals(ButtonStyle.SOLID, defaults.buttonStyle)
        assertEquals(ProgressStyle.WAVY, defaults.progressStyle)
        assertTrue(ProgressStyle.EQUALIZER_BARS.isAnimated)
        assertFalse(ProgressStyle.STRAIGHT.isAnimated)
        assertTrue(ButtonStyle.entries.size >= 4)
        assertTrue(ProgressStyle.entries.size >= 5)
        assertEquals(2, WidgetFont.entries.size)
    }
}
