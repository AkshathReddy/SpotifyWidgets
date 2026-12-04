package com.example.spotifywidgets

import android.content.Context
import android.content.Intent

enum class GradientStyle(
    val id: String,
    val title: String,
    val subtitle: String,
    val previewColor1: Int,
    val previewColor2: Int,
    val previewColor3: Int = previewColor2,
    val isCurrentDefault: Boolean = false
) {
    DIAGONAL_CLASSIC(
        id = "diagonal_classic",
        title = "Diagonal Classic (Current)",
        subtitle = "Current default top-left to bottom-right blend from album art",
        previewColor1 = 0xFF3E3A26.toInt(),
        previewColor2 = 0xFFC5A30E.toInt(),
        isCurrentDefault = true
    ),
    HORIZONTAL(
        id = "horizontal",
        title = "Horizontal Fade",
        subtitle = "Smooth left-to-right gradient extracted from album art",
        previewColor1 = 0xFFC5A30E.toInt(),
        previewColor2 = 0xFF2B2818.toInt()
    ),
    VERTICAL(
        id = "vertical",
        title = "Vertical Horizon",
        subtitle = "Top-to-bottom gradient from album tones",
        previewColor1 = 0xFF5A4E1A.toInt(),
        previewColor2 = 0xFF1A180D.toInt()
    ),
    DIAGONAL_REVERSE(
        id = "diagonal_reverse",
        title = "Reverse Diagonal",
        subtitle = "Bottom-left to top-right diagonal sweep from album colors",
        previewColor1 = 0xFF1E1B10.toInt(),
        previewColor2 = 0xFFC5A30E.toInt()
    ),
    RADIAL_SPOTLIGHT(
        id = "radial_spotlight",
        title = "Spotlight Glow",
        subtitle = "Radial glow behind the album art fading to deep cover edges",
        previewColor1 = 0xFFB89614.toInt(),
        previewColor2 = 0xFF1A180E.toInt()
    ),
    THREE_STOP_AURORA(
        id = "three_stop_aurora",
        title = "3-Stop Cover Blend",
        subtitle = "Multi-stop diagonal blend using 3 colors from the album art",
        previewColor1 = 0xFF2B2818.toInt(),
        previewColor2 = 0xFF8C7310.toInt(),
        previewColor3 = 0xFFD9B618.toInt()
    ),
    CENTER_VIGNETTE(
        id = "center_vignette",
        title = "Center Vignette",
        subtitle = "Warm album center fading smoothly toward darker outer borders",
        previewColor1 = 0xFF8C7310.toInt(),
        previewColor2 = 0xFF1B1910.toInt()
    );

    companion object {
        fun fromId(id: String?): GradientStyle {
            return when (id) {
                "album_diagonal" -> DIAGONAL_CLASSIC
                "album_horizontal" -> HORIZONTAL
                "album_radial" -> RADIAL_SPOTLIGHT
                else -> entries.firstOrNull { it.id == id } ?: DIAGONAL_CLASSIC
            }
        }
    }
}

enum class ProgressStyle(
    val id: String,
    val title: String,
    val subtitle: String,
    val isAnimated: Boolean
) {
    WAVY(
        id = "wavy",
        title = "Wavy Flow",
        subtitle = "Smooth flowing sine wave along elapsed playback",
        isAnimated = true
    ),
    EQUALIZER_BARS(
        id = "equalizer_bars",
        title = "Audio Waveform",
        subtitle = "High-res fluid waveform bars reacting smoothly during playback",
        isAnimated = true
    ),
    DUAL_WAVE(
        id = "dual_wave",
        title = "Dual Ripple",
        subtitle = "Layered dual sine waves gliding in opposing phases",
        isAnimated = true
    ),
    SHIMMER(
        id = "shimmer",
        title = "Shimmer Comet",
        subtitle = "Clean straight bar with a continuous luminous pulse sweep",
        isAnimated = true
    ),
    DOTS(
        id = "dots",
        title = "Pulse Beads",
        subtitle = "Minimal dotted progress track with a breathing active head",
        isAnimated = true
    ),
    STRAIGHT(
        id = "straight",
        title = "Classic Straight",
        subtitle = "Minimal solid rounded bar (lowest battery usage)",
        isAnimated = false
    );

    companion object {
        fun fromId(id: String?): ProgressStyle {
            return entries.firstOrNull { it.id == id } ?: WAVY
        }
    }
}

enum class WidgetFont(
    val id: String,
    val title: String,
    val subtitle: String
) {
    GOOGLE_SANS(
        id = "google_sans",
        title = "Google Sans (Default)",
        subtitle = "Clean geometric Google Sans typography"
    ),
    DEVICE_FONT(
        id = "device_font",
        title = "Device Font",
        subtitle = "Uses your phone's active system font"
    );

    companion object {
        fun fromId(id: String?): WidgetFont {
            return entries.firstOrNull { it.id == id } ?: GOOGLE_SANS
        }
    }
}

enum class WidgetDisplayMode(
    val id: String,
    val title: String,
    val subtitle: String
) {
    SQUARE(
        id = "square",
        title = "Square Album (Default)",
        subtitle = "Rounded square album art beside track details"
    ),
    LEFT_THIRD(
        id = "left_third",
        title = "Left 1/3rd Cover",
        subtitle = "Full-height album cover filling the left third of the widget"
    );

    companion object {
        fun fromId(id: String?): WidgetDisplayMode {
            return entries.firstOrNull { it.id == id } ?: SQUARE
        }
    }
}

enum class ButtonStyle(
    val id: String,
    val title: String,
    val subtitle: String
) {
    SOLID(
        id = "solid",
        title = "Original Solid (Default)",
        subtitle = "Classic crisp play/pause and skip icons"
    ),
    SPOTIFY_CIRCLE(
        id = "spotify_circle",
        title = "Spotify Circle",
        subtitle = "Filled circular play/pause button with rounded skip glyphs"
    ),
    GLASS_PILL(
        id = "glass_pill",
        title = "Soft Glass",
        subtitle = "Translucent circular backdrops behind rounded controls"
    ),
    OUTLINED_RING(
        id = "outlined_ring",
        title = "Outlined Ring",
        subtitle = "Clean ring border around play/pause with minimal skip icons"
    ),
    MINIMAL_ROUNDED(
        id = "minimal_rounded",
        title = "Rounded Minimal",
        subtitle = "Smooth rounded edges without background shapes"
    );

    companion object {
        fun fromId(id: String?): ButtonStyle {
            return entries.firstOrNull { it.id == id } ?: SOLID
        }
    }
}

data class WidgetSettings(
    val cornerRadiusDp: Float = WidgetPrefs.DEFAULT_CORNER_RADIUS_DP,
    val gradientStyle: GradientStyle = GradientStyle.DIAGONAL_CLASSIC,
    val showProgressBar: Boolean = false,
    val progressStyle: ProgressStyle = ProgressStyle.WAVY,
    val animationSpeed: Float = WidgetPrefs.DEFAULT_ANIMATION_SPEED,
    val widgetFont: WidgetFont = WidgetFont.GOOGLE_SANS,
    val displayMode: WidgetDisplayMode = WidgetDisplayMode.SQUARE,
    val buttonStyle: ButtonStyle = ButtonStyle.SOLID,
    val buttonScale: Float = WidgetPrefs.DEFAULT_BUTTON_SCALE
)

object WidgetPrefs {
    private const val PREFS_NAME = "spotify_widget_prefs"
    private const val KEY_CORNER_RADIUS = "corner_radius_dp"
    private const val KEY_GRADIENT_STYLE = "gradient_style"
    private const val KEY_SHOW_PROGRESS = "show_progress_bar"
    private const val KEY_PROGRESS_STYLE = "progress_style"
    private const val KEY_ANIMATION_SPEED = "animation_speed"
    private const val KEY_WIDGET_FONT = "widget_font"
    private const val KEY_DISPLAY_MODE = "display_mode"
    private const val KEY_BUTTON_STYLE = "button_style"
    private const val KEY_BUTTON_SCALE = "button_scale"

    const val DEFAULT_CORNER_RADIUS_DP = 21f
    const val MIN_CORNER_RADIUS_DP = 0f
    const val MAX_CORNER_RADIUS_DP = 36f

    const val DEFAULT_BUTTON_SCALE = 1.0f
    const val MIN_BUTTON_SCALE = 0.65f
    const val MAX_BUTTON_SCALE = 1.15f

    const val DEFAULT_ANIMATION_SPEED = 1.0f
    const val MIN_ANIMATION_SPEED = 0.25f
    const val MAX_ANIMATION_SPEED = 2.5f

    const val ACTION_SETTINGS_UPDATED = "com.example.spotifywidgets.SETTINGS_UPDATED"
    const val ACTION_REFRESH_WIDGET = "com.example.spotifywidgets.REFRESH_WIDGET"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): WidgetSettings {
        val p = prefs(context)
        return WidgetSettings(
            cornerRadiusDp = p.getFloat(KEY_CORNER_RADIUS, DEFAULT_CORNER_RADIUS_DP)
                .coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP),
            gradientStyle = GradientStyle.fromId(
                p.getString(KEY_GRADIENT_STYLE, GradientStyle.DIAGONAL_CLASSIC.id)
            ),
            showProgressBar = p.getBoolean(KEY_SHOW_PROGRESS, false),
            progressStyle = ProgressStyle.fromId(
                p.getString(KEY_PROGRESS_STYLE, ProgressStyle.WAVY.id)
            ),
            animationSpeed = p.getFloat(KEY_ANIMATION_SPEED, DEFAULT_ANIMATION_SPEED)
                .coerceIn(MIN_ANIMATION_SPEED, MAX_ANIMATION_SPEED),
            widgetFont = WidgetFont.fromId(
                p.getString(KEY_WIDGET_FONT, WidgetFont.GOOGLE_SANS.id)
            ),
            displayMode = WidgetDisplayMode.fromId(
                p.getString(KEY_DISPLAY_MODE, WidgetDisplayMode.SQUARE.id)
            ),
            buttonStyle = ButtonStyle.fromId(
                p.getString(KEY_BUTTON_STYLE, ButtonStyle.SOLID.id)
            ),
            buttonScale = p.getFloat(KEY_BUTTON_SCALE, DEFAULT_BUTTON_SCALE)
                .coerceIn(MIN_BUTTON_SCALE, MAX_BUTTON_SCALE)
        )
    }

    fun save(context: Context, settings: WidgetSettings) {
        prefs(context).edit()
            .putFloat(KEY_CORNER_RADIUS, settings.cornerRadiusDp.coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP))
            .putString(KEY_GRADIENT_STYLE, settings.gradientStyle.id)
            .putBoolean(KEY_SHOW_PROGRESS, settings.showProgressBar)
            .putString(KEY_PROGRESS_STYLE, settings.progressStyle.id)
            .putFloat(KEY_ANIMATION_SPEED, settings.animationSpeed.coerceIn(MIN_ANIMATION_SPEED, MAX_ANIMATION_SPEED))
            .putString(KEY_WIDGET_FONT, settings.widgetFont.id)
            .putString(KEY_DISPLAY_MODE, settings.displayMode.id)
            .putString(KEY_BUTTON_STYLE, settings.buttonStyle.id)
            .putFloat(KEY_BUTTON_SCALE, settings.buttonScale.coerceIn(MIN_BUTTON_SCALE, MAX_BUTTON_SCALE))
            .apply()
    }

    fun notifyWidgetUpdated(context: Context) {
        val serviceRefresh = Intent(ACTION_SETTINGS_UPDATED).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(serviceRefresh)

        val providerRefresh = Intent(context, SpotifyWidgetProvider::class.java).apply {
            action = ACTION_SETTINGS_UPDATED
        }
        context.sendBroadcast(providerRefresh)
    }
}
