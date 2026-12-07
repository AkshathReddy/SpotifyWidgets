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
    val isCurrentDefault: Boolean = false,
    val isAnimated: Boolean = false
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
    ),
    FLOWING(
        id = "flowing",
        title = "Flowing Album",
        subtitle = "Ambient album-colored gradient slowly orbiting while playing",
        previewColor1 = 0xFF8C7310.toInt(),
        previewColor2 = 0xFF2B2818.toInt(),
        previewColor3 = 0xFFD9B618.toInt(),
        isAnimated = true
    ),
    GLASSY_BLUR(
        id = "glassy_blur",
        title = "Glassy Blur",
        subtitle = "Softly blurred album art backdrop with frosted glass sheen and rim",
        previewColor1 = 0xFF5A4E1A.toInt(),
        previewColor2 = 0xFF1E1B10.toInt(),
        previewColor3 = 0xFFC5A30E.toInt()
    ),
    GLASSY_GAUSSIAN(
        id = "glassy_gaussian",
        title = "Glassy Gaussian Blur",
        subtitle = "Smooth Gaussian-blurred album backdrop with frosted glass sheen and rim",
        previewColor1 = 0xFF5A4E1A.toInt(),
        previewColor2 = 0xFF1E1B10.toInt(),
        previewColor3 = 0xFFC5A30E.toInt()
    ),
    GLASSY_WALLPAPER(
        id = "glassy_wallpaper",
        title = "Wallpaper Gaussian Blur",
        subtitle = "Frosted Gaussian blur of the wallpaper directly behind your widget",
        previewColor1 = 0xFF284359.toInt(),
        previewColor2 = 0xFF10202E.toInt(),
        previewColor3 = 0xFF5C829E.toInt()
    );

    val isGlassy: Boolean
        get() = (this == GLASSY_BLUR || this == GLASSY_GAUSSIAN || this == GLASSY_WALLPAPER)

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

enum class LyricsControlsPosition(
    val id: String,
    val title: String,
    val subtitle: String
) {
    TOP_RIGHT(
        id = "top_right",
        title = "Top Right (Next to Title)",
        subtitle = "Playback controls beside the track title above the lyrics"
    ),
    TOP_LEFT(
        id = "top_left",
        title = "Top Left (Over Album Art)",
        subtitle = "Playback controls overlaid at the top of the album cover"
    ),
    BOTTOM_LEFT(
        id = "bottom_left",
        title = "Bottom Left (Over Album Art)",
        subtitle = "Playback controls overlaid at the bottom of the album cover"
    );

    companion object {
        fun fromId(id: String?): LyricsControlsPosition {
            return entries.firstOrNull { it.id == id } ?: TOP_LEFT
        }
    }
}

data class ProgressAnimConfig(
    val speed: Float = WidgetPrefs.DEFAULT_ANIMATION_SPEED,
    val heightScale: Float = WidgetPrefs.DEFAULT_WAVE_HEIGHT_SCALE,
    val lengthScale: Float = WidgetPrefs.DEFAULT_WAVE_LENGTH_SCALE,
    val reverseFlow: Boolean = false
)

data class WidgetSettings(
    val cornerRadiusDp: Float = WidgetPrefs.DEFAULT_CORNER_RADIUS_DP,
    val gradientStyle: GradientStyle = GradientStyle.DIAGONAL_CLASSIC,
    val flowingGradientSpeed: Float = WidgetPrefs.DEFAULT_FLOWING_GRADIENT_SPEED,
    val flowingGradientTickRateFps: Int = WidgetPrefs.DEFAULT_FLOWING_GRADIENT_TICK_RATE_FPS,
    val showProgressBar: Boolean = false,
    val progressStyle: ProgressStyle = ProgressStyle.WAVY,
    val tickRateFps: Int = WidgetPrefs.DEFAULT_TICK_RATE_FPS,
    val animConfigs: Map<ProgressStyle, ProgressAnimConfig> = emptyMap(),
    val widgetFont: WidgetFont = WidgetFont.GOOGLE_SANS,
    val displayMode: WidgetDisplayMode = WidgetDisplayMode.SQUARE,
    val buttonStyle: ButtonStyle = ButtonStyle.SOLID,
    val buttonScale: Float = WidgetPrefs.DEFAULT_BUTTON_SCALE,
    val enableLyrics: Boolean = false,
    val lyricsControlsPosition: LyricsControlsPosition = LyricsControlsPosition.TOP_LEFT,
    val wallpaperOffsetX: Float = WidgetPrefs.DEFAULT_WALLPAPER_OFFSET_X,
    val wallpaperOffsetY: Float = WidgetPrefs.DEFAULT_WALLPAPER_OFFSET_Y,
    val wallpaperBlurStrength: Float = WidgetPrefs.DEFAULT_WALLPAPER_BLUR,
    val wallpaperVersion: Long = 0L,
    val backgroundKeepAlive: Boolean = true
) {
    fun configFor(style: ProgressStyle = progressStyle): ProgressAnimConfig {
        return animConfigs[style] ?: ProgressAnimConfig()
    }

    fun withConfigFor(style: ProgressStyle, config: ProgressAnimConfig): WidgetSettings {
        return copy(animConfigs = animConfigs + (style to config))
    }
}

object WidgetPrefs {
    private const val PREFS_NAME = "spotify_widget_prefs"
    private const val KEY_CORNER_RADIUS = "corner_radius_dp"
    private const val KEY_GRADIENT_STYLE = "gradient_style"
    private const val KEY_FLOWING_GRADIENT_SPEED = "flowing_gradient_speed"
    private const val KEY_FLOWING_GRADIENT_TICK_RATE_FPS = "flowing_gradient_tick_rate_fps"
    private const val KEY_SHOW_PROGRESS = "show_progress_bar"
    private const val KEY_PROGRESS_STYLE = "progress_style"
    private const val KEY_TICK_RATE_FPS = "tick_rate_fps"
    private const val KEY_ANIM_SPEED_PREFIX = "anim_speed_"
    private const val KEY_ANIM_HEIGHT_PREFIX = "anim_height_"
    private const val KEY_ANIM_LENGTH_PREFIX = "anim_length_"
    private const val KEY_ANIM_REVERSE_PREFIX = "anim_reverse_"
    private const val KEY_WIDGET_FONT = "widget_font"
    private const val KEY_DISPLAY_MODE = "display_mode"
    private const val KEY_BUTTON_STYLE = "button_style"
    private const val KEY_BUTTON_SCALE = "button_scale"
    private const val KEY_ENABLE_LYRICS = "enable_lyrics"
    private const val KEY_LYRICS_CONTROLS_POS = "lyrics_controls_position"
    private const val KEY_SHOWING_LYRICS = "showing_lyrics"
    private const val KEY_WALLPAPER_OFFSET_X = "wallpaper_offset_x"
    private const val KEY_WALLPAPER_OFFSET_Y = "wallpaper_offset_y"
    private const val KEY_WALLPAPER_BLUR = "wallpaper_blur_strength"
    private const val KEY_WALLPAPER_VERSION = "wallpaper_version"
    private const val KEY_BACKGROUND_KEEP_ALIVE = "background_keep_alive"

    const val DEFAULT_CORNER_RADIUS_DP = 21f
    const val MIN_CORNER_RADIUS_DP = 0f
    const val MAX_CORNER_RADIUS_DP = 36f

    const val DEFAULT_BUTTON_SCALE = 1.0f
    const val MIN_BUTTON_SCALE = 0.65f
    const val MAX_BUTTON_SCALE = 1.15f

    const val DEFAULT_TICK_RATE_FPS = 25
    const val DEFAULT_FLOWING_GRADIENT_TICK_RATE_FPS = 25
    const val MIN_TICK_RATE_FPS = 1
    const val MAX_TICK_RATE_FPS = 30

    const val DEFAULT_ANIMATION_SPEED = 1.0f
    const val MIN_ANIMATION_SPEED = 0.25f
    const val MAX_ANIMATION_SPEED = 2.5f

    const val DEFAULT_FLOWING_GRADIENT_SPEED = 1.0f
    const val MIN_FLOWING_GRADIENT_SPEED = 0.25f
    const val MAX_FLOWING_GRADIENT_SPEED = 3.0f

    const val DEFAULT_WAVE_HEIGHT_SCALE = 1.0f
    const val MIN_WAVE_HEIGHT_SCALE = 0.6f
    const val MAX_WAVE_HEIGHT_SCALE = 2.2f

    const val DEFAULT_WAVE_LENGTH_SCALE = 1.0f
    const val MIN_WAVE_LENGTH_SCALE = 0.35f
    const val MAX_WAVE_LENGTH_SCALE = 2.0f

    const val DEFAULT_WALLPAPER_OFFSET_X = 0.5f
    const val DEFAULT_WALLPAPER_OFFSET_Y = 0.35f
    const val DEFAULT_WALLPAPER_BLUR = 1.0f
    const val MIN_WALLPAPER_BLUR = 0.4f
    const val MAX_WALLPAPER_BLUR = 1.8f

    const val ACTION_SETTINGS_UPDATED = "com.example.spotifywidgets.SETTINGS_UPDATED"
    const val ACTION_REFRESH_WIDGET = "com.example.spotifywidgets.REFRESH_WIDGET"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): WidgetSettings {
        val p = prefs(context)
        val configs = ProgressStyle.entries.associateWith { style ->
            ProgressAnimConfig(
                speed = p.getFloat("$KEY_ANIM_SPEED_PREFIX${style.id}", DEFAULT_ANIMATION_SPEED)
                    .coerceIn(MIN_ANIMATION_SPEED, MAX_ANIMATION_SPEED),
                heightScale = p.getFloat("$KEY_ANIM_HEIGHT_PREFIX${style.id}", DEFAULT_WAVE_HEIGHT_SCALE)
                    .coerceIn(MIN_WAVE_HEIGHT_SCALE, MAX_WAVE_HEIGHT_SCALE),
                lengthScale = p.getFloat("$KEY_ANIM_LENGTH_PREFIX${style.id}", DEFAULT_WAVE_LENGTH_SCALE)
                    .coerceIn(MIN_WAVE_LENGTH_SCALE, MAX_WAVE_LENGTH_SCALE),
                reverseFlow = p.getBoolean("$KEY_ANIM_REVERSE_PREFIX${style.id}", false)
            )
        }
        return WidgetSettings(
            cornerRadiusDp = p.getFloat(KEY_CORNER_RADIUS, DEFAULT_CORNER_RADIUS_DP)
                .coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP),
            gradientStyle = GradientStyle.fromId(
                p.getString(KEY_GRADIENT_STYLE, GradientStyle.DIAGONAL_CLASSIC.id)
            ),
            flowingGradientSpeed = p.getFloat(KEY_FLOWING_GRADIENT_SPEED, DEFAULT_FLOWING_GRADIENT_SPEED)
                .coerceIn(MIN_FLOWING_GRADIENT_SPEED, MAX_FLOWING_GRADIENT_SPEED),
            flowingGradientTickRateFps = p.getInt(
                KEY_FLOWING_GRADIENT_TICK_RATE_FPS,
                p.getInt(KEY_TICK_RATE_FPS, DEFAULT_FLOWING_GRADIENT_TICK_RATE_FPS)
            ).coerceIn(MIN_TICK_RATE_FPS, MAX_TICK_RATE_FPS),
            showProgressBar = p.getBoolean(KEY_SHOW_PROGRESS, false),
            progressStyle = ProgressStyle.fromId(
                p.getString(KEY_PROGRESS_STYLE, ProgressStyle.WAVY.id)
            ),
            tickRateFps = p.getInt(KEY_TICK_RATE_FPS, DEFAULT_TICK_RATE_FPS)
                .coerceIn(MIN_TICK_RATE_FPS, MAX_TICK_RATE_FPS),
            animConfigs = configs,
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
                .coerceIn(MIN_BUTTON_SCALE, MAX_BUTTON_SCALE),
            enableLyrics = p.getBoolean(KEY_ENABLE_LYRICS, false),
            lyricsControlsPosition = LyricsControlsPosition.fromId(
                p.getString(KEY_LYRICS_CONTROLS_POS, LyricsControlsPosition.TOP_LEFT.id)
            ),
            wallpaperOffsetX = p.getFloat(KEY_WALLPAPER_OFFSET_X, DEFAULT_WALLPAPER_OFFSET_X)
                .coerceIn(0f, 1f),
            wallpaperOffsetY = p.getFloat(KEY_WALLPAPER_OFFSET_Y, DEFAULT_WALLPAPER_OFFSET_Y)
                .coerceIn(0f, 1f),
            wallpaperBlurStrength = p.getFloat(KEY_WALLPAPER_BLUR, DEFAULT_WALLPAPER_BLUR)
                .coerceIn(MIN_WALLPAPER_BLUR, MAX_WALLPAPER_BLUR),
            wallpaperVersion = p.getLong(KEY_WALLPAPER_VERSION, 0L),
            backgroundKeepAlive = p.getBoolean(KEY_BACKGROUND_KEEP_ALIVE, true)
        )
    }

    fun save(context: Context, settings: WidgetSettings) {
        val editor = prefs(context).edit()
            .putFloat(KEY_CORNER_RADIUS, settings.cornerRadiusDp.coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP))
            .putString(KEY_GRADIENT_STYLE, settings.gradientStyle.id)
            .putFloat(
                KEY_FLOWING_GRADIENT_SPEED,
                settings.flowingGradientSpeed.coerceIn(MIN_FLOWING_GRADIENT_SPEED, MAX_FLOWING_GRADIENT_SPEED)
            )
            .putInt(
                KEY_FLOWING_GRADIENT_TICK_RATE_FPS,
                settings.flowingGradientTickRateFps.coerceIn(MIN_TICK_RATE_FPS, MAX_TICK_RATE_FPS)
            )
            .putBoolean(KEY_SHOW_PROGRESS, settings.showProgressBar)
            .putString(KEY_PROGRESS_STYLE, settings.progressStyle.id)
            .putInt(KEY_TICK_RATE_FPS, settings.tickRateFps.coerceIn(MIN_TICK_RATE_FPS, MAX_TICK_RATE_FPS))
            .putString(KEY_WIDGET_FONT, settings.widgetFont.id)
            .putString(KEY_DISPLAY_MODE, settings.displayMode.id)
            .putString(KEY_BUTTON_STYLE, settings.buttonStyle.id)
            .putFloat(KEY_BUTTON_SCALE, settings.buttonScale.coerceIn(MIN_BUTTON_SCALE, MAX_BUTTON_SCALE))
            .putBoolean(KEY_ENABLE_LYRICS, settings.enableLyrics)
            .putString(KEY_LYRICS_CONTROLS_POS, settings.lyricsControlsPosition.id)
            .putFloat(KEY_WALLPAPER_OFFSET_X, settings.wallpaperOffsetX.coerceIn(0f, 1f))
            .putFloat(KEY_WALLPAPER_OFFSET_Y, settings.wallpaperOffsetY.coerceIn(0f, 1f))
            .putFloat(KEY_WALLPAPER_BLUR, settings.wallpaperBlurStrength.coerceIn(MIN_WALLPAPER_BLUR, MAX_WALLPAPER_BLUR))
            .putLong(KEY_WALLPAPER_VERSION, settings.wallpaperVersion)
            .putBoolean(KEY_BACKGROUND_KEEP_ALIVE, settings.backgroundKeepAlive)

        ProgressStyle.entries.forEach { style ->
            val cfg = settings.configFor(style)
            editor.putFloat("$KEY_ANIM_SPEED_PREFIX${style.id}", cfg.speed.coerceIn(MIN_ANIMATION_SPEED, MAX_ANIMATION_SPEED))
            editor.putFloat("$KEY_ANIM_HEIGHT_PREFIX${style.id}", cfg.heightScale.coerceIn(MIN_WAVE_HEIGHT_SCALE, MAX_WAVE_HEIGHT_SCALE))
            editor.putFloat("$KEY_ANIM_LENGTH_PREFIX${style.id}", cfg.lengthScale.coerceIn(MIN_WAVE_LENGTH_SCALE, MAX_WAVE_LENGTH_SCALE))
            editor.putBoolean("$KEY_ANIM_REVERSE_PREFIX${style.id}", cfg.reverseFlow)
        }
        editor.apply()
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

    fun isShowingLyrics(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOWING_LYRICS, false)
    }

    fun setShowingLyrics(context: Context, showing: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOWING_LYRICS, showing).apply()
    }
}
