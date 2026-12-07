package com.example.spotifywidgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class WidgetColors(
    val color1: Int,
    val color2: Int,
    val color3: Int,
    val textColor: Int,
    val subTextColor: Int,
    val buttonColor: Int,
    val progressFillColor: Int,
    val progressTrackColor: Int
)

enum class WidgetSizeBucket {
    TINY,
    COMPACT_WIDE,
    MINI_TALL,
    STANDARD,
    LARGE_WIDE,
    LARGE_TALL
}

private enum class ControlIconType {
    PREV,
    PLAY,
    PAUSE,
    NEXT
}

object WidgetRenderer {

    // High resolution caps so widget corners and animations stay razor sharp on QHD+ screens
    private const val MAX_BG_PIXELS = 2_400_000
    private const val MAX_ART_DIM_PX = 768
    private const val MAX_TEXT_WIDTH_PX = 960
    private const val MAX_PROGRESS_WIDTH_PX = 1080

    @Volatile
    private var cachedGoogleSansRegular: Typeface? = null

    @Volatile
    private var cachedGoogleSansMedium: Typeface? = null

    private fun getGoogleSansRegular(context: Context): Typeface {
        cachedGoogleSansRegular?.let { return it }
        val loaded = try {
            ResourcesCompat.getFont(context, R.font.google_sans_regular)
        } catch (_: Exception) {
            null
        } ?: Typeface.SANS_SERIF
        cachedGoogleSansRegular = loaded
        return loaded
    }

    private fun getGoogleSansMedium(context: Context): Typeface {
        cachedGoogleSansMedium?.let { return it }
        val loaded = try {
            ResourcesCompat.getFont(context, R.font.google_sans_medium)
        } catch (_: Exception) {
            null
        } ?: Typeface.create(getGoogleSansRegular(context), Typeface.BOLD)
        cachedGoogleSansMedium = loaded
        return loaded
    }

    fun getWidgetSizeDp(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ): Pair<Float, Float> {
        val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
        val isPortrait =
            context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes: ArrayList<SizeF>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            } else {
                @Suppress("DEPRECATION")
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            }
            if (!sizes.isNullOrEmpty()) {
                val chosen = if (sizes.size == 1) {
                    sizes[0]
                } else if (isPortrait) {
                    sizes.minByOrNull { it.width } ?: sizes[0]
                } else {
                    sizes.maxByOrNull { it.width } ?: sizes[0]
                }
                if (chosen.width > 0f && chosen.height > 0f) {
                    return chosen.width.coerceAtLeast(90f) to chosen.height.coerceAtLeast(48f)
                }
            }
        }

        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)

        val widthDp = if (isPortrait) {
            if (minW > 0) minW.toFloat() else 300f
        } else {
            if (maxW > 0) maxW.toFloat() else if (minW > 0) minW.toFloat() else 300f
        }
        val heightDp = if (isPortrait) {
            if (maxH > 0) maxH.toFloat() else if (minH > 0) minH.toFloat() else 140f
        } else {
            if (minH > 0) minH.toFloat() else 120f
        }

        return widthDp.coerceAtLeast(90f) to heightDp.coerceAtLeast(48f)
    }

    fun classifySize(widthDp: Float, heightDp: Float): WidgetSizeBucket {
        return when {
            widthDp < 185f && heightDp < 95f -> WidgetSizeBucket.TINY
            widthDp >= 185f && heightDp < 95f -> WidgetSizeBucket.COMPACT_WIDE
            widthDp < 185f && heightDp >= 95f -> WidgetSizeBucket.MINI_TALL
            heightDp < 190f -> WidgetSizeBucket.STANDARD
            widthDp > heightDp * 1.35f -> WidgetSizeBucket.LARGE_WIDE
            else -> WidgetSizeBucket.LARGE_TALL
        }
    }

    fun selectLayoutRes(bucket: WidgetSizeBucket, displayMode: WidgetDisplayMode): Int {
        return when (displayMode) {
            WidgetDisplayMode.SQUARE -> when (bucket) {
                WidgetSizeBucket.TINY -> R.layout.widget_spotify_tiny
                WidgetSizeBucket.COMPACT_WIDE -> R.layout.widget_spotify_compact
                WidgetSizeBucket.MINI_TALL -> R.layout.widget_spotify_mini
                WidgetSizeBucket.STANDARD -> R.layout.widget_spotify
                WidgetSizeBucket.LARGE_WIDE -> R.layout.widget_spotify_large_wide
                WidgetSizeBucket.LARGE_TALL -> R.layout.widget_spotify_large
            }
            WidgetDisplayMode.LEFT_THIRD -> when (bucket) {
                WidgetSizeBucket.TINY -> R.layout.widget_spotify_tiny_left_third
                WidgetSizeBucket.COMPACT_WIDE -> R.layout.widget_spotify_compact_left_third
                WidgetSizeBucket.MINI_TALL -> R.layout.widget_spotify_mini_left_third
                WidgetSizeBucket.STANDARD -> R.layout.widget_spotify_left_third
                WidgetSizeBucket.LARGE_WIDE,
                WidgetSizeBucket.LARGE_TALL -> R.layout.widget_spotify_large_left_third
            }
        }
    }

    fun resolveColors(albumArt: Bitmap?, style: GradientStyle): WidgetColors {
        var color1 = Color.parseColor("#990011")
        var color2 = Color.parseColor("#0A0000")
        var color3 = Color.parseColor("#2A0005")
        var textColor = Color.WHITE
        var buttonColor = Color.WHITE

        if (albumArt != null) {
            val palette = Palette.from(albumArt).generate()
            val dominant = palette.dominantSwatch ?: palette.mutedSwatch
            val secondary = palette.vibrantSwatch ?: palette.darkVibrantSwatch ?: palette.mutedSwatch
            val darkSwatch = palette.darkMutedSwatch ?: palette.darkVibrantSwatch

            if (dominant != null) {
                color1 = dominant.rgb
                color2 = if (secondary != null && secondary.rgb != dominant.rgb) {
                    secondary.rgb
                } else {
                    manipulateColor(color1, 0.6f)
                }
                color3 = darkSwatch?.rgb ?: manipulateColor(color1, 0.42f)

                val representativeBg = when (style) {
                    GradientStyle.HORIZONTAL,
                    GradientStyle.RADIAL_SPOTLIGHT -> ColorUtils.blendARGB(color1, color2, 0.45f)
                    GradientStyle.VERTICAL,
                    GradientStyle.DIAGONAL_REVERSE,
                    GradientStyle.CENTER_VIGNETTE -> ColorUtils.blendARGB(color3, color2, 0.45f)
                    else -> color1
                }
                textColor = if (isColorDark(representativeBg)) Color.WHITE else Color.BLACK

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
                    if (swatch.rgb == representativeBg) continue
                    val contrast = ColorUtils.calculateContrast(swatch.rgb, representativeBg)
                    if (contrast > bestContrast) {
                        bestContrast = contrast
                        bestSwatch = swatch
                    }
                }

                buttonColor = if (bestSwatch != null && bestContrast >= 3.0) {
                    bestSwatch.rgb
                } else {
                    textColor
                }
            }
        }

        val subTextColor = if (textColor == Color.WHITE) {
            Color.parseColor("#DDDDDD")
        } else {
            Color.parseColor("#444444")
        }

        val progressFillColor = buttonColor
        val progressTrackColor = ColorUtils.setAlphaComponent(textColor, 65)

        return WidgetColors(
            color1 = color1,
            color2 = color2,
            color3 = color3,
            textColor = textColor,
            subTextColor = subTextColor,
            buttonColor = buttonColor,
            progressFillColor = progressFillColor,
            progressTrackColor = progressTrackColor
        )
    }

    fun renderWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        title: String,
        artist: String,
        albumArt: Bitmap?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        wavePhase: Float,
        bgPhase: Float = 0f,
        settings: WidgetSettings,
        showLyrics: Boolean = settings.enableLyrics && WidgetPrefs.isShowingLyrics(context),
        lyrics: TrackLyrics? = null
    ): WidgetColors {
        val (widthDp, heightDp) = getWidgetSizeDp(context, appWidgetManager, appWidgetId)
        val bucket = classifySize(widthDp, heightDp)
        val layoutRes = selectLayoutRes(bucket, settings.displayMode)
        val views = RemoteViews(context.packageName, layoutRes)

        val colors = resolveColors(albumArt, settings.gradientStyle)
        val density = context.resources.displayMetrics.density
        val densityDpi = context.resources.displayMetrics.densityDpi

        val wallpaperSource = if (settings.gradientStyle == GradientStyle.GLASSY_WALLPAPER) {
            WallpaperBackdropHelper.loadWallpaperSource(context).bitmap
        } else {
            null
        }
        val wallpaperCrop = if (wallpaperSource != null) {
            val dm = context.resources.displayMetrics
            val blurW = 128
            val aspectH = (128f * (heightDp / widthDp.coerceAtLeast(1f))).roundToInt().coerceIn(48, 256)
            WallpaperBackdropHelper.cropWallpaperSlice(
                wallpaper = wallpaperSource,
                screenW = dm.widthPixels,
                screenH = dm.heightPixels,
                widgetWidthPx = widthDp * density,
                widgetHeightPx = heightDp * density,
                offsetX = settings.wallpaperOffsetX,
                offsetY = settings.wallpaperOffsetY,
                targetOutW = blurW,
                targetOutH = aspectH
            )
        } else {
            null
        }

        val effectiveColors = if (wallpaperCrop != null) {
            adaptColorsForBackdrop(colors, wallpaperCrop)
        } else {
            colors
        }

        val bgBitmap = createBackgroundBitmap(
            widthDp = widthDp,
            heightDp = heightDp,
            density = density,
            densityDpi = densityDpi,
            cornerRadiusDp = settings.cornerRadiusDp,
            colors = effectiveColors,
            style = settings.gradientStyle,
            albumArt = albumArt,
            bgPhase = bgPhase,
            wallpaperCrop = wallpaperCrop,
            wallpaperBlurStrength = settings.wallpaperBlurStrength
        )
        views.setImageViewBitmap(R.id.background_image, bgBitmap)

        val artSizeDp = squareArtSizeDp(bucket, widthDp, heightDp)
        val sourceArt = albumArt ?: BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground)
        val (sideBtnDp, centerBtnDp) = computeButtonSizesDp(
            bucket = bucket,
            displayMode = settings.displayMode,
            widthDp = widthDp,
            heightDp = heightDp,
            artSizeDp = artSizeDp,
            requestedScale = settings.buttonScale,
            showProgressBar = settings.showProgressBar
        )

        if (sourceArt != null) {
            val artBitmap = if (settings.displayMode == WidgetDisplayMode.LEFT_THIRD) {
                createLeftThirdArtBitmap(
                    source = sourceArt,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    density = density,
                    densityDpi = densityDpi,
                    cornerRadiusDp = settings.cornerRadiusDp
                )
            } else {
                createSquareArtBitmap(
                    source = sourceArt,
                    targetSizeDp = artSizeDp,
                    density = density,
                    densityDpi = densityDpi,
                    cornerRadiusDp = settings.cornerRadiusDp
                )
            }
            views.setImageViewBitmap(R.id.album_art, artBitmap)
        } else {
            views.setImageViewResource(R.id.album_art, android.R.color.transparent)
        }

        views.setImageViewBitmap(
            R.id.btn_play_pause,
            createButtonBitmap(
                type = if (isPlaying) ControlIconType.PAUSE else ControlIconType.PLAY,
                sizeDp = centerBtnDp,
                density = density,
                densityDpi = densityDpi,
                buttonColor = effectiveColors.buttonColor,
                style = settings.buttonStyle
            )
        )

        if (bucket != WidgetSizeBucket.TINY) {
            views.setImageViewBitmap(
                R.id.btn_prev,
                createButtonBitmap(
                    type = ControlIconType.PREV,
                    sizeDp = sideBtnDp,
                    density = density,
                    densityDpi = densityDpi,
                    buttonColor = effectiveColors.buttonColor,
                    style = settings.buttonStyle
                )
            )
            views.setImageViewBitmap(
                R.id.btn_next,
                createButtonBitmap(
                    type = ControlIconType.NEXT,
                    sizeDp = sideBtnDp,
                    density = density,
                    densityDpi = densityDpi,
                    buttonColor = effectiveColors.buttonColor,
                    style = settings.buttonStyle
                )
            )
        }

        val lyricsActive = settings.enableLyrics && showLyrics
        val lyricsPos = settings.lyricsControlsPosition
        val topRightReservedWidthDp = if (lyricsActive && lyricsPos == LyricsControlsPosition.TOP_RIGHT &&
            bucket != WidgetSizeBucket.TINY &&
            bucket != WidgetSizeBucket.COMPACT_WIDE &&
            !(bucket == WidgetSizeBucket.MINI_TALL && settings.displayMode == WidgetDisplayMode.SQUARE)
        ) {
            val (topSideDp, topCenterDp) = computeTopRightLyricsButtonSizesDp(
                bucket = bucket,
                displayMode = settings.displayMode,
                widthDp = widthDp,
                artSizeDp = artSizeDp,
                requestedScale = settings.buttonScale
            )
            topSideDp * 2f + topCenterDp + 26f
        } else {
            0f
        }

        // Font switching: Google Sans rendered via crisp bitmap vs native Device/System Font via TextView
        if (settings.widgetFont == WidgetFont.GOOGLE_SANS) {
            views.setViewVisibility(R.id.text_image, View.VISIBLE)
            views.setViewVisibility(R.id.text_container, View.GONE)
            val textBitmap = createTextBitmap(
                context = context,
                bucket = bucket,
                displayMode = settings.displayMode,
                widthDp = widthDp,
                artSizeDp = artSizeDp,
                sideBtnDp = sideBtnDp,
                centerBtnDp = centerBtnDp,
                density = density,
                densityDpi = densityDpi,
                title = title,
                artist = artist,
                titleColor = effectiveColors.textColor,
                artistColor = effectiveColors.subTextColor,
                topRightReservedWidthDp = topRightReservedWidthDp
            )
            views.setImageViewBitmap(R.id.text_image, textBitmap)
            views.setContentDescription(R.id.text_image, "$title, $artist")
        } else {
            views.setViewVisibility(R.id.text_image, View.GONE)
            views.setViewVisibility(R.id.text_container, View.VISIBLE)
            views.setTextViewText(R.id.track_name, title)
            views.setTextColor(R.id.track_name, effectiveColors.textColor)
            if (bucket != WidgetSizeBucket.TINY) {
                views.setTextViewText(R.id.artist_name, artist)
                views.setTextColor(R.id.artist_name, effectiveColors.subTextColor)
            }
        }

        val animConfig = settings.configFor(settings.progressStyle)
        applyProgressToViews(
            context = context,
            views = views,
            bucket = bucket,
            displayMode = settings.displayMode,
            widthDp = widthDp,
            heightDp = heightDp,
            artSizeDp = artSizeDp,
            centerBtnDp = centerBtnDp,
            density = density,
            densityDpi = densityDpi,
            showProgress = settings.showProgressBar,
            progressStyle = settings.progressStyle,
            widgetFont = settings.widgetFont,
            wavePhase = wavePhase,
            waveHeightScale = animConfig.heightScale,
            waveLengthScale = animConfig.lengthScale,
            reverseFlow = animConfig.reverseFlow,
            positionMs = positionMs,
            durationMs = durationMs,
            colors = effectiveColors,
            includeTimestamps = true
        )

        applyLyricsOrControls(
            context = context,
            views = views,
            bucket = bucket,
            displayMode = settings.displayMode,
            widthDp = widthDp,
            heightDp = heightDp,
            artSizeDp = artSizeDp,
            sideBtnDp = sideBtnDp,
            centerBtnDp = centerBtnDp,
            density = density,
            densityDpi = densityDpi,
            showProgress = settings.showProgressBar,
            widgetFont = settings.widgetFont,
            buttonStyle = settings.buttonStyle,
            buttonScale = settings.buttonScale,
            isPlaying = isPlaying,
            showLyrics = lyricsActive,
            lyricsControlsPosition = lyricsPos,
            lyrics = lyrics,
            title = title,
            artist = artist,
            positionMs = positionMs,
            durationMs = durationMs,
            colors = effectiveColors,
            albumArt = sourceArt
        )

        SpotifyWidgetProvider.setupIntents(
            context = context,
            views = views,
            enableLyrics = settings.enableLyrics
        )
        appWidgetManager.updateAppWidget(appWidgetId, views)
        return effectiveColors
    }

    fun updateTickOnly(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        positionMs: Long,
        durationMs: Long,
        wavePhase: Float,
        bgPhase: Float,
        colors: WidgetColors,
        albumArt: Bitmap?,
        settings: WidgetSettings,
        updateProgress: Boolean,
        updateBackground: Boolean,
        updateTimestamps: Boolean,
        updateLyrics: Boolean = false,
        title: String = "",
        artist: String = "",
        lyrics: TrackLyrics? = null
    ) {
        if (!updateProgress && !updateBackground && !updateLyrics) return
        val (widthDp, heightDp) = getWidgetSizeDp(context, appWidgetManager, appWidgetId)
        val bucket = classifySize(widthDp, heightDp)
        val layoutRes = selectLayoutRes(bucket, settings.displayMode)
        val views = RemoteViews(context.packageName, layoutRes)
        val density = context.resources.displayMetrics.density
        val densityDpi = context.resources.displayMetrics.densityDpi

        if (updateBackground && settings.gradientStyle.isAnimated) {
            val bgBitmap = createBackgroundBitmap(
                widthDp = widthDp,
                heightDp = heightDp,
                density = density,
                densityDpi = densityDpi,
                cornerRadiusDp = settings.cornerRadiusDp,
                colors = colors,
                style = settings.gradientStyle,
                albumArt = albumArt,
                bgPhase = bgPhase
            )
            views.setImageViewBitmap(R.id.background_image, bgBitmap)
        }

        val artSizeDp = squareArtSizeDp(bucket, widthDp, heightDp)
        val (sideBtnDp, centerBtnDp) = computeButtonSizesDp(
            bucket = bucket,
            displayMode = settings.displayMode,
            widthDp = widthDp,
            heightDp = heightDp,
            artSizeDp = artSizeDp,
            requestedScale = settings.buttonScale,
            showProgressBar = settings.showProgressBar
        )
        if (updateProgress && settings.showProgressBar) {
            val animConfig = settings.configFor(settings.progressStyle)
            applyProgressToViews(
                context = context,
                views = views,
                bucket = bucket,
                displayMode = settings.displayMode,
                widthDp = widthDp,
                heightDp = heightDp,
                artSizeDp = artSizeDp,
                centerBtnDp = centerBtnDp,
                density = density,
                densityDpi = densityDpi,
                showProgress = true,
                progressStyle = settings.progressStyle,
                widgetFont = settings.widgetFont,
                wavePhase = wavePhase,
                waveHeightScale = animConfig.heightScale,
                waveLengthScale = animConfig.lengthScale,
                reverseFlow = animConfig.reverseFlow,
                positionMs = positionMs,
                durationMs = durationMs,
                colors = colors,
                includeTimestamps = updateTimestamps
            )
        }

        if (updateLyrics && settings.enableLyrics) {
            updateLyricsBitmapOnly(
                context = context,
                views = views,
                bucket = bucket,
                displayMode = settings.displayMode,
                widthDp = widthDp,
                heightDp = heightDp,
                artSizeDp = artSizeDp,
                sideBtnDp = sideBtnDp,
                centerBtnDp = centerBtnDp,
                density = density,
                densityDpi = densityDpi,
                showProgress = settings.showProgressBar,
                widgetFont = settings.widgetFont,
                lyricsControlsPosition = settings.lyricsControlsPosition,
                lyrics = lyrics,
                title = title,
                artist = artist,
                positionMs = positionMs,
                durationMs = durationMs,
                colors = colors
            )
        }

        appWidgetManager.partiallyUpdateAppWidget(appWidgetId, views)
    }

    private fun computeButtonSizesDp(
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        heightDp: Float,
        artSizeDp: Float,
        requestedScale: Float,
        showProgressBar: Boolean
    ): Pair<Float, Float> {
        val scale = requestedScale.coerceIn(WidgetPrefs.MIN_BUTTON_SCALE, WidgetPrefs.MAX_BUTTON_SCALE)
        val (baseSide, baseCenter) = when (bucket) {
            WidgetSizeBucket.TINY -> 24f to 30f
            WidgetSizeBucket.COMPACT_WIDE -> 24f to 32f
            WidgetSizeBucket.MINI_TALL -> 26f to 34f
            WidgetSizeBucket.STANDARD -> 48f to 64f
            WidgetSizeBucket.LARGE_WIDE,
            WidgetSizeBucket.LARGE_TALL -> 50f to 66f
        }

        var side = baseSide * scale
        var center = baseCenter * scale

        val availWidthDp = when {
            bucket == WidgetSizeBucket.TINY -> 42f
            bucket == WidgetSizeBucket.COMPACT_WIDE -> (widthDp * 0.36f).coerceIn(84f, 150f)
            bucket == WidgetSizeBucket.LARGE_TALL && displayMode == WidgetDisplayMode.SQUARE -> widthDp - 40f
            displayMode == WidgetDisplayMode.LEFT_THIRD -> (widthDp * 2f / 3f) - 28f
            else -> widthDp - 36f - artSizeDp - 16f
        }.coerceAtLeast(40f)

        val totalControlsPadding = when (bucket) {
            WidgetSizeBucket.TINY -> 8f
            WidgetSizeBucket.COMPACT_WIDE -> 24f
            WidgetSizeBucket.MINI_TALL -> 28f
            else -> 36f
        }
        val neededWidth = if (bucket == WidgetSizeBucket.TINY) center + 8f else (side * 2f + center + totalControlsPadding)
        if (neededWidth > availWidthDp) {
            val fitFactor = (availWidthDp - totalControlsPadding).coerceAtLeast(32f) /
                (if (bucket == WidgetSizeBucket.TINY) center else (side * 2f + center)).coerceAtLeast(1f)
            side *= fitFactor
            center *= fitFactor
        }

        val maxCenterHeight = when (bucket) {
            WidgetSizeBucket.TINY -> heightDp - 16f
            WidgetSizeBucket.COMPACT_WIDE -> heightDp - 16f
            WidgetSizeBucket.MINI_TALL -> heightDp * 0.34f
            WidgetSizeBucket.STANDARD -> if (showProgressBar) {
                min(heightDp * 0.36f, (heightDp - 96f).coerceAtLeast(30f))
            } else {
                min(heightDp * 0.42f, (heightDp - 96f).coerceAtLeast(34f))
            }
            WidgetSizeBucket.LARGE_WIDE,
            WidgetSizeBucket.LARGE_TALL -> 76f
        }.coerceAtLeast(24f)

        if (center > maxCenterHeight) {
            val hFactor = maxCenterHeight / center
            center *= hFactor
            side *= hFactor
        }

        return side.coerceAtLeast(18f) to center.coerceAtLeast(24f)
    }

    private fun createTextBitmap(
        context: Context,
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        artSizeDp: Float,
        sideBtnDp: Float,
        centerBtnDp: Float,
        density: Float,
        densityDpi: Int,
        title: String,
        artist: String,
        titleColor: Int,
        artistColor: Int,
        topRightReservedWidthDp: Float = 0f
    ): Bitmap {
        val baseAvailWidthDp = when {
            displayMode == WidgetDisplayMode.LEFT_THIRD && bucket == WidgetSizeBucket.TINY ->
                (widthDp * 2f / 3f) - 20f - centerBtnDp - 8f
            displayMode == WidgetDisplayMode.LEFT_THIRD && bucket == WidgetSizeBucket.COMPACT_WIDE ->
                (widthDp * 2f / 3f) - 22f - (sideBtnDp * 2f + centerBtnDp + 20f)
            displayMode == WidgetDisplayMode.LEFT_THIRD ->
                (widthDp * 2f / 3f) - 28f
            bucket == WidgetSizeBucket.TINY ->
                widthDp - 20f - artSizeDp - 8f - centerBtnDp - 8f
            bucket == WidgetSizeBucket.COMPACT_WIDE ->
                widthDp - 22f - artSizeDp - 10f - (sideBtnDp * 2f + centerBtnDp + 24f)
            bucket == WidgetSizeBucket.MINI_TALL ->
                widthDp - 24f - artSizeDp - 10f
            bucket == WidgetSizeBucket.LARGE_TALL ->
                widthDp - 36f
            else ->
                widthDp - 32f - artSizeDp - 14f
        }
        val availWidthDp = (baseAvailWidthDp - topRightReservedWidthDp).coerceIn(56f, 440f)

        val rawPxW = (availWidthDp * density).roundToInt().coerceAtLeast(48)
        val scale = if (rawPxW > MAX_TEXT_WIDTH_PX) MAX_TEXT_WIDTH_PX.toFloat() / rawPxW else 1f
        val pxW = (rawPxW * scale).roundToInt().coerceAtLeast(48)

        val fontScale = context.resources.configuration.fontScale.coerceIn(0.8f, 1.3f)
        val (titleSp, artistSp, showArtist) = when (bucket) {
            WidgetSizeBucket.TINY -> Triple(14.5f, 11f, false)
            WidgetSizeBucket.COMPACT_WIDE -> Triple(15.5f, 11.5f, true)
            WidgetSizeBucket.MINI_TALL -> Triple(15f, 11.5f, true)
            WidgetSizeBucket.STANDARD -> Triple(20f, 14f, true)
            WidgetSizeBucket.LARGE_WIDE,
            WidgetSizeBucket.LARGE_TALL -> Triple(21.5f, 15f, true)
        }

        // Google Sans glyphs are slightly wider/heavier than the stock device font at equal sp,
        // so scale gently by ~0.90x and use regular weight to match thickness & visual footprint.
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = getGoogleSansRegular(context)
            textSize = titleSp * 0.90f * density * fontScale * scale
            color = titleColor
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = getGoogleSansRegular(context)
            textSize = artistSp * 0.92f * density * fontScale * scale
            color = artistColor
        }

        val titleFm = titlePaint.fontMetrics
        val titleHeight = (titleFm.descent - titleFm.ascent)
        val artistFm = artistPaint.fontMetrics
        val artistHeight = if (showArtist) (artistFm.descent - artistFm.ascent) else 0f
        val gapPx = if (showArtist) 2f * density * scale else 0f
        val pxH = (titleHeight + gapPx + artistHeight + 2f).roundToInt().coerceAtLeast(16)

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        bitmap.density = (densityDpi * scale).roundToInt().coerceAtLeast(120)
        val canvas = Canvas(bitmap)

        val centered = (bucket == WidgetSizeBucket.LARGE_TALL &&
            displayMode == WidgetDisplayMode.SQUARE &&
            topRightReservedWidthDp <= 0f)
        val ellipsizedTitle = TextUtils.ellipsize(title, titlePaint, pxW.toFloat(), TextUtils.TruncateAt.END).toString()
        val titleX = if (centered) {
            ((pxW - titlePaint.measureText(ellipsizedTitle)) / 2f).coerceAtLeast(0f)
        } else {
            0f
        }
        canvas.drawText(ellipsizedTitle, titleX, -titleFm.ascent, titlePaint)

        if (showArtist) {
            val ellipsizedArtist = TextUtils.ellipsize(artist, artistPaint, pxW.toFloat(), TextUtils.TruncateAt.END).toString()
            val artistX = if (centered) {
                ((pxW - artistPaint.measureText(ellipsizedArtist)) / 2f).coerceAtLeast(0f)
            } else {
                0f
            }
            val artistY = titleHeight + gapPx - artistFm.ascent
            canvas.drawText(ellipsizedArtist, artistX, artistY, artistPaint)
        }

        return bitmap
    }

    private fun createTimestampBitmap(
        context: Context,
        text: String,
        density: Float,
        densityDpi: Int,
        color: Int
    ): Bitmap {
        val fontScale = context.resources.configuration.fontScale.coerceIn(0.8f, 1.3f)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = getGoogleSansRegular(context)
            textSize = 10.5f * 0.92f * density * fontScale
            this.color = color
        }
        val fm = paint.fontMetrics
        val pxW = (paint.measureText(text) + 2f).roundToInt().coerceAtLeast(8)
        val pxH = (fm.descent - fm.ascent + 2f).roundToInt().coerceAtLeast(8)

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        bitmap.density = densityDpi
        val canvas = Canvas(bitmap)
        canvas.drawText(text, 0f, -fm.ascent, paint)
        return bitmap
    }

    private fun createButtonBitmap(
        type: ControlIconType,
        sizeDp: Float,
        density: Float,
        densityDpi: Int,
        buttonColor: Int,
        style: ButtonStyle,
        shadowColor: Int = 0
    ): Bitmap {
        val pxSize = (sizeDp * density).roundToInt().coerceIn(24, 380)
        val bitmap = Bitmap.createBitmap(pxSize, pxSize, Bitmap.Config.ARGB_8888)
        bitmap.density = densityDpi
        val canvas = Canvas(bitmap)
        val hasShadow = shadowColor != 0
        val shadowPad = if (hasShadow) pxSize * 0.05f else 0f
        val s = pxSize.toFloat() - shadowPad * 2f
        val shadowRadius = if (hasShadow) (pxSize * 0.075f).coerceIn(1.5f, 3.8f) else 0f
        val shadowDy = if (hasShadow) (pxSize * 0.025f).coerceIn(0.5f, 1.5f) else 0f

        canvas.save()
        if (hasShadow) {
            canvas.translate(shadowPad, shadowPad)
        }

        val isPlayPause = (type == ControlIconType.PLAY || type == ControlIconType.PAUSE)
        val contrastingGlyphColor = if (ColorUtils.calculateContrast(Color.BLACK, buttonColor) >=
            ColorUtils.calculateContrast(Color.WHITE, buttonColor)
        ) {
            Color.BLACK
        } else {
            Color.WHITE
        }

        when (style) {
            ButtonStyle.SOLID -> {
                drawVectorGlyph24(
                    canvas, s, type, buttonColor, rounded = false, scaleInside = 1f,
                    shadowRadius = shadowRadius, shadowDy = shadowDy, shadowColor = shadowColor
                )
            }
            ButtonStyle.SPOTIFY_CIRCLE -> {
                if (isPlayPause) {
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = buttonColor
                        if (hasShadow) setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor)
                    }
                    canvas.drawCircle(s / 2f, s / 2f, s * 0.46f, bgPaint)
                    drawVectorGlyph24(canvas, s, type, contrastingGlyphColor, rounded = true, scaleInside = 0.68f)
                } else {
                    drawVectorGlyph24(
                        canvas, s, type, buttonColor, rounded = true, scaleInside = 0.92f,
                        shadowRadius = shadowRadius, shadowDy = shadowDy, shadowColor = shadowColor
                    )
                }
            }
            ButtonStyle.GLASS_PILL -> {
                val backdropAlpha = if (isPlayPause) 58 else 36
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(buttonColor, backdropAlpha)
                    if (hasShadow) setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor)
                }
                canvas.drawCircle(s / 2f, s / 2f, s * 0.46f, bgPaint)
                drawVectorGlyph24(
                    canvas, s, type, buttonColor, rounded = true,
                    scaleInside = if (isPlayPause) 0.68f else 0.72f,
                    shadowRadius = shadowRadius, shadowDy = shadowDy, shadowColor = shadowColor
                )
            }
            ButtonStyle.OUTLINED_RING -> {
                if (isPlayPause) {
                    val strokeW = (s * 0.06f).coerceAtLeast(2f)
                    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = buttonColor
                        this.style = Paint.Style.STROKE
                        strokeWidth = strokeW
                        if (hasShadow) setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor)
                    }
                    canvas.drawCircle(s / 2f, s / 2f, s * 0.44f, ringPaint)
                    drawVectorGlyph24(
                        canvas, s, type, buttonColor, rounded = true, scaleInside = 0.64f,
                        shadowRadius = shadowRadius, shadowDy = shadowDy, shadowColor = shadowColor
                    )
                } else {
                    drawVectorGlyph24(
                        canvas, s, type, buttonColor, rounded = true, scaleInside = 0.90f,
                        shadowRadius = shadowRadius, shadowDy = shadowDy, shadowColor = shadowColor
                    )
                }
            }
            ButtonStyle.MINIMAL_ROUNDED -> {
                drawVectorGlyph24(
                    canvas, s, type, buttonColor, rounded = true, scaleInside = 0.95f,
                    shadowRadius = shadowRadius, shadowDy = shadowDy, shadowColor = shadowColor
                )
            }
        }

        canvas.restore()
        return bitmap
    }

    private fun drawVectorGlyph24(
        canvas: Canvas,
        canvasSizePx: Float,
        type: ControlIconType,
        color: Int,
        rounded: Boolean,
        scaleInside: Float,
        shadowRadius: Float = 0f,
        shadowDy: Float = 0f,
        shadowColor: Int = 0
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = if (rounded) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
            if (rounded) {
                strokeWidth = (canvasSizePx / 24f) * 1.4f * scaleInside
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            if (shadowColor != 0 && shadowRadius > 0f) {
                setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor)
            }
        }

        canvas.save()
        val offset = canvasSizePx * (1f - scaleInside) / 2f
        canvas.translate(offset, offset)
        val unit = (canvasSizePx * scaleInside) / 24f

        when (type) {
            ControlIconType.PREV -> {
                val bar = RectF(6f * unit, 6f * unit, 8f * unit, 18f * unit)
                if (rounded) {
                    canvas.drawRoundRect(bar, unit * 0.8f, unit * 0.8f, paint)
                } else {
                    canvas.drawRect(bar, paint)
                }
                val tri = Path().apply {
                    moveTo(9.5f * unit, 12f * unit)
                    lineTo(18f * unit, 18f * unit)
                    lineTo(18f * unit, 6f * unit)
                    close()
                }
                canvas.drawPath(tri, paint)
            }
            ControlIconType.NEXT -> {
                val tri = Path().apply {
                    moveTo(6f * unit, 18f * unit)
                    lineTo(14.5f * unit, 12f * unit)
                    lineTo(6f * unit, 6f * unit)
                    close()
                }
                canvas.drawPath(tri, paint)
                val bar = RectF(16f * unit, 6f * unit, 18f * unit, 18f * unit)
                if (rounded) {
                    canvas.drawRoundRect(bar, unit * 0.8f, unit * 0.8f, paint)
                } else {
                    canvas.drawRect(bar, paint)
                }
            }
            ControlIconType.PLAY -> {
                val tri = Path().apply {
                    moveTo(8f * unit, 5.14f * unit)
                    lineTo(8f * unit, 19.14f * unit)
                    lineTo(19f * unit, 12.14f * unit)
                    close()
                }
                canvas.drawPath(tri, paint)
            }
            ControlIconType.PAUSE -> {
                val leftBar = RectF(6f * unit, 5f * unit, 10f * unit, 19f * unit)
                val rightBar = RectF(14f * unit, 5f * unit, 18f * unit, 19f * unit)
                if (rounded) {
                    canvas.drawRoundRect(leftBar, unit, unit, paint)
                    canvas.drawRoundRect(rightBar, unit, unit, paint)
                } else {
                    canvas.drawRect(leftBar, paint)
                    canvas.drawRect(rightBar, paint)
                }
            }
        }
        canvas.restore()
    }

    private fun applyProgressToViews(
        context: Context,
        views: RemoteViews,
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        heightDp: Float,
        artSizeDp: Float,
        centerBtnDp: Float,
        density: Float,
        densityDpi: Int,
        showProgress: Boolean,
        progressStyle: ProgressStyle,
        widgetFont: WidgetFont,
        wavePhase: Float,
        waveHeightScale: Float,
        waveLengthScale: Float,
        reverseFlow: Boolean,
        positionMs: Long,
        durationMs: Long,
        colors: WidgetColors,
        includeTimestamps: Boolean
    ) {
        val visibility = if (showProgress) View.VISIBLE else View.GONE
        views.setViewVisibility(R.id.progress_container, visibility)

        // When progress is hidden, give song details and controls wider symmetric separation
        // inside their vertically-centered column using RemoteViews-safe LinearLayout padding.
        val controlsTopPadDp = if (showProgress) {
            0f
        } else {
            when (bucket) {
                WidgetSizeBucket.STANDARD -> {
                    val slack = (heightDp - 32f - 42f - centerBtnDp - 4f).coerceAtLeast(16f)
                    val targetGap = (slack * 0.70f).coerceIn(22f, 36f)
                    (targetGap - 2f).coerceAtLeast(18f)
                }
                WidgetSizeBucket.LARGE_WIDE -> {
                    val slack = (heightDp - 40f - 44f - centerBtnDp - 4f).coerceAtLeast(16f)
                    val targetGap = (slack * 0.56f).coerceIn(24f, 40f)
                    (targetGap - 4f).coerceAtLeast(18f)
                }
                WidgetSizeBucket.LARGE_TALL -> {
                    val slack = (heightDp - 36f - artSizeDp - 12f - 44f - centerBtnDp - 4f).coerceAtLeast(10f)
                    val targetGap = (slack * 0.45f).coerceIn(18f, 32f)
                    (targetGap - 4f).coerceAtLeast(12f)
                }
                WidgetSizeBucket.MINI_TALL -> 6f
                else -> 0f
            }
        }
        views.setViewPadding(
            R.id.controls_container,
            0,
            (controlsTopPadDp * density).roundToInt(),
            0,
            0
        )

        if (!showProgress) return

        val fraction = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        val barWidthDp = when {
            displayMode == WidgetDisplayMode.LEFT_THIRD -> (widthDp * 2f / 3f) - 28f
            bucket == WidgetSizeBucket.LARGE_TALL -> widthDp - 36f
            bucket == WidgetSizeBucket.TINY -> (widthDp - 30f - artSizeDp - 44f).coerceAtLeast(60f)
            bucket == WidgetSizeBucket.COMPACT_WIDE -> (widthDp - 30f - artSizeDp - 110f).coerceAtLeast(70f)
            bucket == WidgetSizeBucket.MINI_TALL -> widthDp - 24f
            else -> widthDp - 32f - artSizeDp - 14f
        }.coerceIn(60f, 400f)

        val isCompactBucket = (bucket == WidgetSizeBucket.TINY ||
            bucket == WidgetSizeBucket.COMPACT_WIDE ||
            bucket == WidgetSizeBucket.MINI_TALL)
        val baseBarAreaDp = if (isCompactBucket) 11f else 14f
        val scalesHeight = (progressStyle == ProgressStyle.EQUALIZER_BARS ||
            progressStyle == ProgressStyle.WAVY ||
            progressStyle == ProgressStyle.DUAL_WAVE)
        val maxSafeHeight = if (isCompactBucket) 17f else 30f
        val barAreaDp = if (scalesHeight) {
            (baseBarAreaDp * waveHeightScale).coerceIn(8f, maxSafeHeight)
        } else {
            baseBarAreaDp
        }

        val barBitmap = createProgressBarBitmap(
            widthDp = barWidthDp,
            heightDp = barAreaDp,
            density = density,
            densityDpi = densityDpi,
            progressFraction = fraction,
            progressStyle = progressStyle,
            wavePhase = wavePhase,
            waveHeightScale = waveHeightScale,
            waveLengthScale = waveLengthScale,
            reverseFlow = reverseFlow,
            trackColor = colors.progressTrackColor,
            fillColor = colors.progressFillColor
        )
        views.setImageViewBitmap(R.id.progress_bar_image, barBitmap)

        val supportsTimestamps = (bucket == WidgetSizeBucket.STANDARD ||
            bucket == WidgetSizeBucket.LARGE_WIDE ||
            bucket == WidgetSizeBucket.LARGE_TALL)

        if (supportsTimestamps && includeTimestamps) {
            if (durationMs > 0L) {
                views.setViewVisibility(R.id.timestamps_container, View.VISIBLE)
                val elapsedStr = formatDuration(positionMs)
                val totalStr = formatDuration(durationMs)
                if (widgetFont == WidgetFont.GOOGLE_SANS) {
                    views.setViewVisibility(R.id.time_elapsed_image, View.VISIBLE)
                    views.setViewVisibility(R.id.time_total_image, View.VISIBLE)
                    views.setViewVisibility(R.id.time_elapsed, View.GONE)
                    views.setViewVisibility(R.id.time_total, View.GONE)
                    views.setImageViewBitmap(
                        R.id.time_elapsed_image,
                        createTimestampBitmap(context, elapsedStr, density, densityDpi, colors.subTextColor)
                    )
                    views.setImageViewBitmap(
                        R.id.time_total_image,
                        createTimestampBitmap(context, totalStr, density, densityDpi, colors.subTextColor)
                    )
                } else {
                    views.setViewVisibility(R.id.time_elapsed_image, View.GONE)
                    views.setViewVisibility(R.id.time_total_image, View.GONE)
                    views.setViewVisibility(R.id.time_elapsed, View.VISIBLE)
                    views.setViewVisibility(R.id.time_total, View.VISIBLE)
                    views.setTextViewText(R.id.time_elapsed, elapsedStr)
                    views.setTextViewText(R.id.time_total, totalStr)
                    views.setTextColor(R.id.time_elapsed, colors.subTextColor)
                    views.setTextColor(R.id.time_total, colors.subTextColor)
                }
            } else {
                views.setViewVisibility(R.id.timestamps_container, View.GONE)
            }
        }
    }

    private fun computeTopRightLyricsButtonSizesDp(
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        artSizeDp: Float,
        requestedScale: Float
    ): Pair<Float, Float> {
        val scale = requestedScale.coerceIn(WidgetPrefs.MIN_BUTTON_SCALE, WidgetPrefs.MAX_BUTTON_SCALE)
        if (bucket == WidgetSizeBucket.TINY) {
            return 0f to (20f * scale).coerceIn(16f, 24f)
        }
        if (bucket == WidgetSizeBucket.COMPACT_WIDE) {
            return (16f * scale).coerceIn(14f, 20f) to (20f * scale).coerceIn(17f, 24f)
        }
        var center = when (bucket) {
            WidgetSizeBucket.TINY,
            WidgetSizeBucket.COMPACT_WIDE,
            WidgetSizeBucket.MINI_TALL -> 22f
            WidgetSizeBucket.STANDARD -> 29f
            WidgetSizeBucket.LARGE_WIDE,
            WidgetSizeBucket.LARGE_TALL -> 32f
        } * scale
        var side = (center * 0.78f).coerceAtLeast(16f)

        if (!(bucket == WidgetSizeBucket.MINI_TALL && displayMode == WidgetDisplayMode.SQUARE)) {
            val infoColWidthDp = when {
                displayMode == WidgetDisplayMode.LEFT_THIRD -> (widthDp * 2f / 3f) - 28f
                bucket == WidgetSizeBucket.LARGE_TALL -> widthDp - 36f
                else -> widthDp - 32f - artSizeDp - 14f
            }.coerceAtLeast(72f)
            val maxControlsWidth = (infoColWidthDp * 0.45f).coerceAtLeast(52f)
            val padTotal = 20f
            val needed = side * 2f + center + padTotal
            if (needed > maxControlsWidth) {
                val f = (maxControlsWidth - padTotal).coerceAtLeast(32f) / (side * 2f + center).coerceAtLeast(1f)
                side *= f
                center *= f
            }
        }
        return side.coerceAtLeast(14f) to center.coerceAtLeast(18f)
    }

    private fun computeAlbumOverlayButtonSizesDp(
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        heightDp: Float,
        artSizeDp: Float,
        requestedScale: Float
    ): Triple<Float, Float, Boolean> {
        val scale = requestedScale.coerceIn(WidgetPrefs.MIN_BUTTON_SCALE, WidgetPrefs.MAX_BUTTON_SCALE)
        val coverWidthDp = if (displayMode == WidgetDisplayMode.LEFT_THIRD) widthDp / 3f else artSizeDp
        val coverHeightDp = if (displayMode == WidgetDisplayMode.LEFT_THIRD) heightDp else artSizeDp

        if (bucket == WidgetSizeBucket.TINY || coverWidthDp < 54f) {
            val center = (min(coverWidthDp, coverHeightDp) * 0.48f * scale).coerceIn(18f, 28f)
            return Triple(0f, center, false)
        }

        var center = (coverWidthDp * 0.28f * scale).coerceIn(20f, 36f)
        var side = (center * 0.78f).coerceIn(16f, 28f)
        val padTotal = 16f
        val maxW = (coverWidthDp - 8f).coerceAtLeast(36f)
        if (side * 2f + center + padTotal > maxW) {
            val f = (maxW - padTotal).coerceAtLeast(24f) / (side * 2f + center).coerceAtLeast(1f)
            side *= f
            center *= f
        }
        val maxH = (coverHeightDp * 0.42f).coerceAtLeast(18f)
        if (center > maxH) {
            val f = maxH / center
            center *= f
            side *= f
        }
        return Triple(side.coerceAtLeast(13f), center.coerceAtLeast(18f), true)
    }

    private fun bindLyricsControlGroup(
        views: RemoteViews,
        prevId: Int?,
        playPauseId: Int,
        nextId: Int?,
        showSkip: Boolean,
        sideDp: Float,
        centerDp: Float,
        isPlaying: Boolean,
        density: Float,
        densityDpi: Int,
        buttonColor: Int,
        buttonStyle: ButtonStyle,
        shadowColor: Int = 0
    ) {
        views.setImageViewBitmap(
            playPauseId,
            createButtonBitmap(
                type = if (isPlaying) ControlIconType.PAUSE else ControlIconType.PLAY,
                sizeDp = centerDp,
                density = density,
                densityDpi = densityDpi,
                buttonColor = buttonColor,
                style = buttonStyle,
                shadowColor = shadowColor
            )
        )
        if (prevId != null && nextId != null) {
            if (showSkip) {
                views.setViewVisibility(prevId, View.VISIBLE)
                views.setViewVisibility(nextId, View.VISIBLE)
                views.setImageViewBitmap(
                    prevId,
                    createButtonBitmap(
                        type = ControlIconType.PREV,
                        sizeDp = sideDp,
                        density = density,
                        densityDpi = densityDpi,
                        buttonColor = buttonColor,
                        style = buttonStyle,
                        shadowColor = shadowColor
                    )
                )
                views.setImageViewBitmap(
                    nextId,
                    createButtonBitmap(
                        type = ControlIconType.NEXT,
                        sizeDp = sideDp,
                        density = density,
                        densityDpi = densityDpi,
                        buttonColor = buttonColor,
                        style = buttonStyle,
                        shadowColor = shadowColor
                    )
                )
            } else {
                views.setViewVisibility(prevId, View.GONE)
                views.setViewVisibility(nextId, View.GONE)
            }
        }
    }

    private fun applyLyricsOrControls(
        context: Context,
        views: RemoteViews,
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        heightDp: Float,
        artSizeDp: Float,
        sideBtnDp: Float,
        centerBtnDp: Float,
        density: Float,
        densityDpi: Int,
        showProgress: Boolean,
        widgetFont: WidgetFont,
        buttonStyle: ButtonStyle,
        buttonScale: Float,
        isPlaying: Boolean,
        showLyrics: Boolean,
        lyricsControlsPosition: LyricsControlsPosition,
        lyrics: TrackLyrics?,
        title: String,
        artist: String,
        positionMs: Long,
        durationMs: Long,
        colors: WidgetColors,
        albumArt: Bitmap? = null
    ) {
        if (!showLyrics) {
            if (bucket == WidgetSizeBucket.TINY) {
                views.setViewVisibility(R.id.btn_play_pause, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.controls_container, View.VISIBLE)
            }
            views.setViewVisibility(R.id.lyrics_image, View.GONE)
            views.setViewVisibility(R.id.lyrics_top_right_controls, View.GONE)
            views.setViewVisibility(R.id.lyrics_top_left_controls, View.GONE)
            views.setViewVisibility(R.id.lyrics_bottom_left_controls, View.GONE)
            return
        }

        if (bucket == WidgetSizeBucket.TINY) {
            views.setViewVisibility(R.id.btn_play_pause, View.GONE)
        } else {
            views.setViewVisibility(R.id.controls_container, View.GONE)
        }
        views.setViewVisibility(R.id.lyrics_image, View.VISIBLE)

        when (lyricsControlsPosition) {
            LyricsControlsPosition.TOP_RIGHT -> {
                views.setViewVisibility(R.id.lyrics_top_right_controls, View.VISIBLE)
                views.setViewVisibility(R.id.lyrics_top_left_controls, View.GONE)
                views.setViewVisibility(R.id.lyrics_bottom_left_controls, View.GONE)
                val (topSideDp, topCenterDp) = computeTopRightLyricsButtonSizesDp(
                    bucket = bucket,
                    displayMode = displayMode,
                    widthDp = widthDp,
                    artSizeDp = artSizeDp,
                    requestedScale = buttonScale
                )
                bindLyricsControlGroup(
                    views = views,
                    prevId = if (bucket == WidgetSizeBucket.TINY) null else R.id.btn_top_prev,
                    playPauseId = R.id.btn_top_play_pause,
                    nextId = if (bucket == WidgetSizeBucket.TINY) null else R.id.btn_top_next,
                    showSkip = bucket != WidgetSizeBucket.TINY,
                    sideDp = topSideDp,
                    centerDp = topCenterDp,
                    isPlaying = isPlaying,
                    density = density,
                    densityDpi = densityDpi,
                    buttonColor = colors.buttonColor,
                    buttonStyle = buttonStyle
                )
            }
            LyricsControlsPosition.TOP_LEFT -> {
                views.setViewVisibility(R.id.lyrics_top_right_controls, View.GONE)
                views.setViewVisibility(R.id.lyrics_top_left_controls, View.VISIBLE)
                views.setViewVisibility(R.id.lyrics_bottom_left_controls, View.GONE)
                val (artSideDp, artCenterDp, showSkip) = computeAlbumOverlayButtonSizesDp(
                    bucket = bucket,
                    displayMode = displayMode,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    artSizeDp = artSizeDp,
                    requestedScale = buttonScale
                )
                val (overlayColor, overlayShadow) = resolveOverlayControlColors(
                    albumArt = albumArt,
                    paletteColors = colors,
                    isTopRegion = true
                )
                bindLyricsControlGroup(
                    views = views,
                    prevId = if (bucket == WidgetSizeBucket.TINY) null else R.id.btn_top_left_prev,
                    playPauseId = R.id.btn_top_left_play_pause,
                    nextId = if (bucket == WidgetSizeBucket.TINY) null else R.id.btn_top_left_next,
                    showSkip = showSkip,
                    sideDp = artSideDp,
                    centerDp = artCenterDp,
                    isPlaying = isPlaying,
                    density = density,
                    densityDpi = densityDpi,
                    buttonColor = overlayColor,
                    buttonStyle = buttonStyle,
                    shadowColor = overlayShadow
                )
            }
            LyricsControlsPosition.BOTTOM_LEFT -> {
                views.setViewVisibility(R.id.lyrics_top_right_controls, View.GONE)
                views.setViewVisibility(R.id.lyrics_top_left_controls, View.GONE)
                views.setViewVisibility(R.id.lyrics_bottom_left_controls, View.VISIBLE)
                val (artSideDp, artCenterDp, showSkip) = computeAlbumOverlayButtonSizesDp(
                    bucket = bucket,
                    displayMode = displayMode,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    artSizeDp = artSizeDp,
                    requestedScale = buttonScale
                )
                val (overlayColor, overlayShadow) = resolveOverlayControlColors(
                    albumArt = albumArt,
                    paletteColors = colors,
                    isTopRegion = false
                )
                bindLyricsControlGroup(
                    views = views,
                    prevId = if (bucket == WidgetSizeBucket.TINY) null else R.id.btn_art_prev,
                    playPauseId = R.id.btn_art_play_pause,
                    nextId = if (bucket == WidgetSizeBucket.TINY) null else R.id.btn_art_next,
                    showSkip = showSkip,
                    sideDp = artSideDp,
                    centerDp = artCenterDp,
                    isPlaying = isPlaying,
                    density = density,
                    densityDpi = densityDpi,
                    buttonColor = overlayColor,
                    buttonStyle = buttonStyle,
                    shadowColor = overlayShadow
                )
            }
        }

        updateLyricsBitmapOnly(
            context = context,
            views = views,
            bucket = bucket,
            displayMode = displayMode,
            widthDp = widthDp,
            heightDp = heightDp,
            artSizeDp = artSizeDp,
            sideBtnDp = sideBtnDp,
            centerBtnDp = centerBtnDp,
            density = density,
            densityDpi = densityDpi,
            showProgress = showProgress,
            widgetFont = widgetFont,
            lyricsControlsPosition = lyricsControlsPosition,
            lyrics = lyrics,
            title = title,
            artist = artist,
            positionMs = positionMs,
            durationMs = durationMs,
            colors = colors
        )
    }

    private fun updateLyricsBitmapOnly(
        context: Context,
        views: RemoteViews,
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        heightDp: Float,
        artSizeDp: Float,
        sideBtnDp: Float,
        centerBtnDp: Float,
        density: Float,
        densityDpi: Int,
        showProgress: Boolean,
        widgetFont: WidgetFont,
        lyricsControlsPosition: LyricsControlsPosition,
        lyrics: TrackLyrics?,
        title: String,
        artist: String,
        positionMs: Long,
        durationMs: Long,
        colors: WidgetColors
    ) {
        val effectiveLyrics = lyrics ?: LyricsRepository.getCached(title, artist)
        val bmp = createLyricsBitmap(
            context = context,
            bucket = bucket,
            displayMode = displayMode,
            widthDp = widthDp,
            heightDp = heightDp,
            artSizeDp = artSizeDp,
            sideBtnDp = sideBtnDp,
            centerBtnDp = centerBtnDp,
            density = density,
            densityDpi = densityDpi,
            showProgress = showProgress,
            widgetFont = widgetFont,
            lyricsControlsPosition = lyricsControlsPosition,
            lyrics = effectiveLyrics,
            positionMs = positionMs,
            durationMs = durationMs,
            colors = colors
        )
        views.setImageViewBitmap(R.id.lyrics_image, bmp)
    }

    private fun createLyricsBitmap(
        context: Context,
        bucket: WidgetSizeBucket,
        displayMode: WidgetDisplayMode,
        widthDp: Float,
        heightDp: Float,
        artSizeDp: Float,
        sideBtnDp: Float,
        centerBtnDp: Float,
        density: Float,
        densityDpi: Int,
        showProgress: Boolean,
        widgetFont: WidgetFont,
        lyricsControlsPosition: LyricsControlsPosition,
        lyrics: TrackLyrics?,
        positionMs: Long,
        durationMs: Long,
        colors: WidgetColors
    ): Bitmap {
        val availWidthDp = when {
            displayMode == WidgetDisplayMode.LEFT_THIRD && bucket == WidgetSizeBucket.TINY ->
                (widthDp * 2f / 3f) * 0.42f
            displayMode == WidgetDisplayMode.LEFT_THIRD && bucket == WidgetSizeBucket.COMPACT_WIDE ->
                (sideBtnDp * 2f + centerBtnDp + 20f).coerceAtLeast(88f)
            displayMode == WidgetDisplayMode.LEFT_THIRD ->
                (widthDp * 2f / 3f) - 28f
            bucket == WidgetSizeBucket.TINY ->
                max(56f, centerBtnDp + 16f)
            bucket == WidgetSizeBucket.COMPACT_WIDE ->
                (sideBtnDp * 2f + centerBtnDp + 24f).coerceAtLeast(96f)
            bucket == WidgetSizeBucket.MINI_TALL ->
                widthDp - 24f
            bucket == WidgetSizeBucket.LARGE_TALL ->
                widthDp - 36f
            else ->
                widthDp - 32f - artSizeDp - 14f
        }.coerceIn(56f, 440f)

        val topStackedCompact = (lyricsControlsPosition == LyricsControlsPosition.TOP_RIGHT &&
            (bucket == WidgetSizeBucket.COMPACT_WIDE ||
                bucket == WidgetSizeBucket.TINY ||
                (bucket == WidgetSizeBucket.MINI_TALL && displayMode == WidgetDisplayMode.SQUARE)))
        val availHeightDp = when (bucket) {
            WidgetSizeBucket.TINY ->
                if (topStackedCompact) (heightDp - 36f).coerceIn(18f, 34f) else (heightDp - 14f).coerceIn(28f, 52f)
            WidgetSizeBucket.COMPACT_WIDE ->
                if (topStackedCompact) (heightDp - 42f).coerceIn(20f, 40f) else (heightDp - 16f).coerceIn(32f, 64f)
            WidgetSizeBucket.MINI_TALL ->
                if (topStackedCompact) (if (showProgress) 22f else 30f) else (if (showProgress) 34f else 48f)
            WidgetSizeBucket.STANDARD -> if (showProgress) 46f else (heightDp - 86f).coerceIn(52f, 82f)
            WidgetSizeBucket.LARGE_WIDE -> if (showProgress) 64f else (heightDp - 96f).coerceIn(66f, 112f)
            WidgetSizeBucket.LARGE_TALL -> if (showProgress) 62f else (heightDp - artSizeDp - 96f).coerceIn(58f, 108f)
        }

        val rawPxW = (availWidthDp * density).roundToInt().coerceAtLeast(48)
        val scale = if (rawPxW > MAX_TEXT_WIDTH_PX) MAX_TEXT_WIDTH_PX.toFloat() / rawPxW else 1f
        val pxW = (rawPxW * scale).roundToInt().coerceAtLeast(48)
        val pxH = (availHeightDp * density * scale).roundToInt().coerceAtLeast(24)

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        bitmap.density = (densityDpi * scale).roundToInt().coerceAtLeast(120)
        val canvas = Canvas(bitmap)

        val fontScale = context.resources.configuration.fontScale.coerceIn(0.8f, 1.3f)
        val isCompact = (bucket == WidgetSizeBucket.TINY ||
            bucket == WidgetSizeBucket.COMPACT_WIDE ||
            bucket == WidgetSizeBucket.MINI_TALL)
        val activeSp = if (isCompact) 11f else 13f
        val dimSp = if (isCompact) 9.5f else 11.5f
        val effDensity = density * fontScale * scale

        val activeTypeface = if (widgetFont == WidgetFont.GOOGLE_SANS) {
            getGoogleSansRegular(context)
        } else {
            Typeface.DEFAULT
        }
        val activePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.create(activeTypeface, Typeface.BOLD)
            textSize = activeSp * effDensity * if (widgetFont == WidgetFont.GOOGLE_SANS) 0.91f else 1f
            color = colors.textColor
        }
        val dimPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = activeTypeface
            textSize = dimSp * effDensity * if (widgetFont == WidgetFont.GOOGLE_SANS) 0.91f else 1f
            color = ColorUtils.setAlphaComponent(colors.subTextColor, 185)
        }
        val fadedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = activeTypeface
            textSize = dimSp * effDensity * if (widgetFont == WidgetFont.GOOGLE_SANS) 0.91f else 1f
            color = ColorUtils.setAlphaComponent(colors.subTextColor, 120)
        }

        val centered = (bucket == WidgetSizeBucket.LARGE_TALL && displayMode == WidgetDisplayMode.SQUARE)
        val alignment = if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL

        data class StyledLine(val text: String, val paint: TextPaint, val maxLines: Int)

        val linesToDraw: List<StyledLine> = when (lyrics?.status) {
            LyricsFetchStatus.FOUND_SYNCED -> {
                val synced = lyrics.syncedLines
                if (synced.isEmpty()) {
                    listOf(StyledLine("No lyrics found", dimPaint, 1))
                } else {
                    val activeIdx = LyricsRepository.findActiveLineIndex(synced, positionMs)
                    val list = ArrayList<StyledLine>()
                    if (activeIdx < 0) {
                        list.add(StyledLine("♪", dimPaint, 1))
                        list.add(StyledLine(synced[0].text, dimPaint, 2))
                    } else {
                        if (!showProgress && !isCompact && activeIdx > 0) {
                            list.add(StyledLine(synced[activeIdx - 1].text, fadedPaint, 1))
                        }
                        list.add(StyledLine(synced[activeIdx].text, activePaint, 2))
                        if (activeIdx + 1 < synced.size) {
                            list.add(StyledLine(synced[activeIdx + 1].text, dimPaint, if (showProgress) 1 else 2))
                        }
                    }
                    list
                }
            }
            LyricsFetchStatus.FOUND_PLAIN -> {
                val plain = lyrics.plainLines
                if (plain.isEmpty()) {
                    listOf(StyledLine("No lyrics found", dimPaint, 1))
                } else {
                    val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    val idx = (frac * (plain.size - 1)).roundToInt().coerceIn(0, plain.lastIndex)
                    val list = ArrayList<StyledLine>()
                    list.add(StyledLine(plain[idx], activePaint, 2))
                    if (idx + 1 < plain.size) {
                        list.add(StyledLine(plain[idx + 1], dimPaint, 1))
                    }
                    list
                }
            }
            LyricsFetchStatus.NOT_FOUND -> listOf(StyledLine("No lyrics available", dimPaint, 1))
            LyricsFetchStatus.LOADING,
            null -> listOf(StyledLine("Loading lyrics…", dimPaint, 1))
        }

        val lineGap = 3f * density * scale
        val layouts = ArrayList<StaticLayout>()
        var totalH = 0f
        for (entry in linesToDraw) {
            val layout = StaticLayout.Builder.obtain(entry.text, 0, entry.text.length, entry.paint, pxW)
                .setAlignment(alignment)
                .setMaxLines(entry.maxLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(false)
                .build()
            val candidateH = totalH + layout.height + if (layouts.isNotEmpty()) lineGap else 0f
            if (candidateH <= pxH + 2f || layouts.isEmpty()) {
                layouts.add(layout)
                totalH = candidateH
            } else {
                break
            }
        }

        var drawY = ((pxH - totalH) / 2f).coerceAtLeast(0f)
        for (layout in layouts) {
            canvas.save()
            canvas.translate(0f, drawY)
            layout.draw(canvas)
            canvas.restore()
            drawY += layout.height + lineGap
        }

        return bitmap
    }

    private fun squareArtSizeDp(bucket: WidgetSizeBucket, widthDp: Float, heightDp: Float): Float {
        return when (bucket) {
            WidgetSizeBucket.TINY -> (heightDp - 14f).coerceIn(32f, 48f)
            WidgetSizeBucket.COMPACT_WIDE -> (heightDp - 16f).coerceIn(38f, 64f)
            WidgetSizeBucket.MINI_TALL -> min(widthDp * 0.34f, heightDp * 0.34f).coerceIn(40f, 56f)
            WidgetSizeBucket.STANDARD -> min(heightDp - 32f, widthDp * 0.33f).coerceIn(68f, 124f)
            WidgetSizeBucket.LARGE_WIDE -> min(heightDp - 36f, widthDp * 0.33f).coerceIn(96f, 160f)
            WidgetSizeBucket.LARGE_TALL -> min(widthDp - 48f, heightDp * 0.38f).coerceIn(88f, 172f)
        }
    }

    private fun sampleAverageColor(
        bitmap: Bitmap,
        startXFrac: Float = 0f,
        endXFrac: Float = 1f,
        startYFrac: Float = 0f,
        endYFrac: Float = 1f
    ): Int {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return Color.BLACK
        val x0 = (w * startXFrac).toInt().coerceIn(0, w - 1)
        val x1 = (w * endXFrac).toInt().coerceIn(x0, w - 1)
        val y0 = (h * startYFrac).toInt().coerceIn(0, h - 1)
        val y1 = (h * endYFrac).toInt().coerceIn(y0, h - 1)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val cols = 8
        val rows = 4
        for (ry in 0 until rows) {
            val y = y0 + ((y1 - y0) * (ry + 0.5f) / rows).toInt().coerceIn(0, max(0, y1 - y0))
            for (rx in 0 until cols) {
                val x = x0 + ((x1 - x0) * (rx + 0.5f) / cols).toInt().coerceIn(0, max(0, x1 - x0))
                val c = bitmap.getPixel(x, y)
                rSum += Color.red(c)
                gSum += Color.green(c)
                bSum += Color.blue(c)
                count++
            }
        }
        return if (count == 0L) Color.BLACK else Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
    }

    private fun colorChroma(color: Int): Int {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return max(r, max(g, b)) - min(r, min(g, b))
    }

    private fun ensureContrast(fgColor: Int, bgColor: Int, minContrast: Double, preferLight: Boolean): Int {
        val opaqueBg = Color.rgb(Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor))
        if (ColorUtils.calculateContrast(fgColor, opaqueBg) >= minContrast) return fgColor
        val target = if (preferLight) Color.WHITE else Color.parseColor("#0D0D0D")
        for (step in 1..10) {
            val blended = ColorUtils.blendARGB(fgColor, target, step / 10f)
            if (ColorUtils.calculateContrast(blended, opaqueBg) >= minContrast) {
                return blended
            }
        }
        return target
    }

    /**
     * Picks an album-derived button color and soft contrasting shadow for buttons overlaid on the
     * top or bottom strip of the album art so they stay crisp without any box backdrop.
     */
    fun resolveOverlayControlColors(
        albumArt: Bitmap?,
        paletteColors: WidgetColors,
        isTopRegion: Boolean
    ): Pair<Int, Int> {
        if (albumArt == null || albumArt.isRecycled || albumArt.width <= 0 || albumArt.height <= 0) {
            val shadow = if (ColorUtils.calculateLuminance(paletteColors.buttonColor) > 0.45) {
                Color.argb(170, 0, 0, 0)
            } else {
                Color.argb(160, 255, 255, 255)
            }
            return paletteColors.buttonColor to shadow
        }

        val regionColor = if (isTopRegion) {
            sampleAverageColor(albumArt, 0.16f, 0.84f, 0.02f, 0.26f)
        } else {
            sampleAverageColor(albumArt, 0.16f, 0.84f, 0.74f, 0.98f)
        }
        val regionIsDark = ColorUtils.calculateLuminance(regionColor) < 0.42
        val palette = Palette.from(albumArt).generate()

        val rawCandidates = listOfNotNull(
            palette.vibrantSwatch?.rgb,
            palette.lightVibrantSwatch?.rgb,
            palette.darkVibrantSwatch?.rgb,
            palette.dominantSwatch?.rgb,
            palette.mutedSwatch?.rgb,
            palette.lightMutedSwatch?.rgb,
            palette.darkMutedSwatch?.rgb,
            paletteColors.buttonColor,
            paletteColors.color2,
            paletteColors.color1,
            paletteColors.color3
        ).distinct()

        // Prefer an unmodified album swatch that already hits strong contrast (>= 4.5:1)
        // with vibrant/colorful swatches beating neutral white/gray when both pass.
        var bestRaw: Int? = null
        var bestScore = -1.0
        for (c in rawCandidates) {
            val contrast = ColorUtils.calculateContrast(c, regionColor)
            val chromaBonus = (colorChroma(c) / 255.0) * 1.4
            val score = if (contrast >= 4.5) contrast + chromaBonus else contrast * 0.5
            if (score > bestScore) {
                bestScore = score
                bestRaw = c
            }
        }

        val chosenButtonColor = if (bestRaw != null && ColorUtils.calculateContrast(bestRaw, regionColor) >= 4.5) {
            bestRaw
        } else {
            val seedHue = palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: paletteColors.buttonColor
            ensureContrast(seedHue, regionColor, minContrast = 5.5, preferLight = regionIsDark)
        }

        val shadowColor = if (ColorUtils.calculateLuminance(chosenButtonColor) > 0.45) {
            ColorUtils.setAlphaComponent(ColorUtils.blendARGB(chosenButtonColor, Color.BLACK, 0.85f), 185)
        } else {
            ColorUtils.setAlphaComponent(ColorUtils.blendARGB(chosenButtonColor, Color.WHITE, 0.90f), 175)
        }
        return chosenButtonColor to shadowColor
    }

    fun adaptColorsForBackdrop(colors: WidgetColors, wallpaperCrop: Bitmap): WidgetColors {
        val isBackdropDark = WallpaperBackdropHelper.isBitmapDark(wallpaperCrop)
        val rawAvgCrop = sampleAverageColor(wallpaperCrop)
        val scrimColor = if (isBackdropDark) {
            Color.argb(64, 12, 16, 22)
        } else {
            Color.argb(84, 255, 255, 255)
        }
        val effectiveBackdrop = ColorUtils.compositeColors(scrimColor, rawAvgCrop)

        val candidates = listOf(colors.buttonColor, colors.color2, colors.color1, colors.color3).distinct()
        var bestAccent = ensureContrast(colors.buttonColor, effectiveBackdrop, 4.2, preferLight = isBackdropDark)
        var bestScore = -1.0
        for (candidate in candidates) {
            val contrastOk = ColorUtils.calculateContrast(candidate, effectiveBackdrop) >= 3.4
            val adapted = if (contrastOk) {
                candidate
            } else {
                ensureContrast(candidate, effectiveBackdrop, 4.2, preferLight = isBackdropDark)
            }
            val score = (colorChroma(adapted) / 255.0) * 3.0 +
                ColorUtils.calculateContrast(adapted, effectiveBackdrop).coerceAtMost(8.0) * 0.25
            if (score > bestScore) {
                bestScore = score
                bestAccent = adapted
            }
        }

        val baseText = if (isBackdropDark) Color.WHITE else Color.parseColor("#141414")
        val textColor = ensureContrast(
            ColorUtils.blendARGB(baseText, bestAccent, 0.16f),
            effectiveBackdrop,
            minContrast = 7.0,
            preferLight = isBackdropDark
        )
        val baseSub = if (isBackdropDark) Color.parseColor("#E0E0E0") else Color.parseColor("#3E3E3E")
        val subTextColor = ensureContrast(
            ColorUtils.blendARGB(baseSub, bestAccent, 0.30f),
            effectiveBackdrop,
            minContrast = 4.5,
            preferLight = isBackdropDark
        )

        return colors.copy(
            textColor = textColor,
            subTextColor = subTextColor,
            buttonColor = bestAccent,
            progressFillColor = bestAccent,
            progressTrackColor = ColorUtils.setAlphaComponent(textColor, 72)
        )
    }

    private fun createBackgroundBitmap(
        widthDp: Float,
        heightDp: Float,
        density: Float,
        densityDpi: Int,
        cornerRadiusDp: Float,
        colors: WidgetColors,
        style: GradientStyle,
        albumArt: Bitmap?,
        bgPhase: Float,
        wallpaperCrop: Bitmap? = null,
        wallpaperBlurStrength: Float = WidgetPrefs.DEFAULT_WALLPAPER_BLUR
    ): Bitmap {
        var pxW = (widthDp * density).roundToInt().coerceAtLeast(1)
        var pxH = (heightDp * density).roundToInt().coerceAtLeast(1)
        // Keep animated flowing gradients comfortably under 1 MB uncompressed so high-FPS
        // RemoteViews updates never saturate Binder IPC or trigger OS background throttling.
        val maxCap = if (style == GradientStyle.FLOWING) 260_000 else MAX_BG_PIXELS
        val totalPixels = pxW.toLong() * pxH.toLong()
        val scale = if (totalPixels > maxCap) {
            sqrt(maxCap.toDouble() / totalPixels.toDouble()).toFloat()
        } else {
            1f
        }
        pxW = (pxW * scale).roundToInt().coerceAtLeast(1)
        pxH = (pxH * scale).roundToInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        bitmap.density = (densityDpi * scale).roundToInt().coerceAtLeast(120)
        val canvas = Canvas(bitmap)
        val w = pxW.toFloat()
        val h = pxH.toFloat()
        val rawRadiusPx = cornerRadiusDp * density * scale
        val clampedRadius = rawRadiusPx.coerceIn(0f, min(w, h) / 2f)
        val roundRect = RectF(0f, 0f, w, h)

        if (style.isGlassy) {
            drawGlassyBlurBackground(
                canvas = canvas,
                w = w,
                h = h,
                density = density,
                scale = scale,
                clampedRadius = clampedRadius,
                roundRect = roundRect,
                colors = colors,
                albumArt = albumArt,
                style = style,
                wallpaperCrop = wallpaperCrop,
                wallpaperBlurStrength = wallpaperBlurStrength
            )
            return bitmap
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = when (style) {
            GradientStyle.DIAGONAL_CLASSIC -> LinearGradient(
                0f, 0f, w, h,
                colors.color1, colors.color2, Shader.TileMode.CLAMP
            )
            GradientStyle.HORIZONTAL -> LinearGradient(
                0f, 0f, w, 0f,
                colors.color1, manipulateColor(colors.color2, 0.72f), Shader.TileMode.CLAMP
            )
            GradientStyle.VERTICAL -> LinearGradient(
                0f, 0f, 0f, h,
                colors.color2, manipulateColor(colors.color1, 0.65f), Shader.TileMode.CLAMP
            )
            GradientStyle.DIAGONAL_REVERSE -> LinearGradient(
                0f, h, w, 0f,
                colors.color3, colors.color2, Shader.TileMode.CLAMP
            )
            GradientStyle.RADIAL_SPOTLIGHT -> RadialGradient(
                w * 0.25f, h * 0.5f, max(w, h) * 0.9f,
                colors.color2, manipulateColor(colors.color1, 0.45f), Shader.TileMode.CLAMP
            )
            GradientStyle.THREE_STOP_AURORA -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(colors.color3, colors.color1, colors.color2),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            GradientStyle.CENTER_VIGNETTE -> RadialGradient(
                w * 0.5f, h * 0.5f, max(w, h) * 0.72f,
                colors.color2, manipulateColor(colors.color3, 0.45f), Shader.TileMode.CLAMP
            )
            GradientStyle.FLOWING -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                val span = max(w, h) * 0.65f
                val dx = cos(bgPhase) * span
                val dy = sin(bgPhase) * span
                LinearGradient(
                    cx - dx, cy - dy, cx + dx, cy + dy,
                    intArrayOf(colors.color3, colors.color1, colors.color2),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            GradientStyle.GLASSY_BLUR,
            GradientStyle.GLASSY_GAUSSIAN,
            GradientStyle.GLASSY_WALLPAPER -> LinearGradient(
                0f, 0f, w, h, colors.color1, colors.color2, Shader.TileMode.CLAMP
            )
        }

        canvas.drawRoundRect(roundRect, clampedRadius, clampedRadius, paint)

        if (style == GradientStyle.FLOWING) {
            val orbX = w * (0.5f + 0.30f * cos(bgPhase * 1.0 + 0.8).toFloat())
            val orbY = h * (0.5f + 0.26f * sin(bgPhase * 2.0).toFloat())
            val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    orbX, orbY, max(w, h) * 0.58f,
                    ColorUtils.setAlphaComponent(colors.color2, 115),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            val clipPath = Path().apply {
                addRoundRect(roundRect, clampedRadius, clampedRadius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(roundRect, orbPaint)
            canvas.restore()
        }

        return bitmap
    }

    private fun drawGlassyBlurBackground(
        canvas: Canvas,
        w: Float,
        h: Float,
        density: Float,
        scale: Float,
        clampedRadius: Float,
        roundRect: RectF,
        colors: WidgetColors,
        albumArt: Bitmap?,
        style: GradientStyle,
        wallpaperCrop: Bitmap?,
        wallpaperBlurStrength: Float
    ) {
        val clipPath = Path().apply {
            addRoundRect(roundRect, clampedRadius, clampedRadius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        val isWallpaperReady = (style == GradientStyle.GLASSY_WALLPAPER && wallpaperCrop != null)
        val blurredBitmap: Bitmap? = when {
            isWallpaperReady -> {
                val r = (12f * wallpaperBlurStrength).roundToInt().coerceIn(4, 24)
                val s = (6.0f * wallpaperBlurStrength).coerceIn(2.0f, 12.0f)
                gaussianBlur(wallpaperCrop, radius = r, sigma = s)
            }
            albumArt != null -> {
                if (style == GradientStyle.GLASSY_GAUSSIAN || style == GradientStyle.GLASSY_WALLPAPER) {
                    val blurW = 128
                    val blurH = (128f * (h / w)).roundToInt().coerceIn(48, 256)
                    val smallCropped = centerCropBitmap(albumArt, blurW, blurH)
                    gaussianBlur(smallCropped, radius = 12, sigma = 6.0f)
                } else {
                    val blurW = 64
                    val blurH = (64f * (h / w)).roundToInt().coerceIn(24, 128)
                    val smallCropped = centerCropBitmap(albumArt, blurW, blurH)
                    fastBoxBlur(smallCropped, radius = 6, passes = 3)
                }
            }
            else -> null
        }

        if (blurredBitmap != null) {
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            canvas.drawBitmap(blurredBitmap, null, roundRect, bmpPaint)
        } else {
            val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                shader = LinearGradient(0f, 0f, w, h, colors.color1, colors.color2, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(roundRect, fallbackPaint)
        }

        val scrimColor = if (isWallpaperReady) {
            if (ColorUtils.calculateLuminance(colors.textColor) > 0.5) {
                Color.argb(64, 12, 16, 22)
            } else {
                Color.argb(84, 255, 255, 255)
            }
        } else if (ColorUtils.calculateLuminance(colors.textColor) > 0.5) {
            ColorUtils.setAlphaComponent(colors.color3, 125)
        } else {
            ColorUtils.setAlphaComponent(Color.WHITE, 95)
        }
        canvas.drawColor(scrimColor)

        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w * 0.85f, h * 0.85f,
                Color.argb(48, 255, 255, 255),
                Color.argb(6, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(roundRect, sheenPaint)
        canvas.restore()

        val borderStroke = (1.25f * density * scale).coerceAtLeast(1.5f)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = borderStroke
            shader = LinearGradient(
                0f, 0f, w, h,
                Color.argb(120, 255, 255, 255),
                Color.argb(42, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
        }
        val inset = borderStroke / 2f
        canvas.drawRoundRect(
            RectF(inset, inset, w - inset, h - inset),
            (clampedRadius - inset).coerceAtLeast(0f),
            (clampedRadius - inset).coerceAtLeast(0f),
            borderPaint
        )
    }

    internal fun fastBoxBlur(source: Bitmap, radius: Int, passes: Int): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)
        val div = radius * 2 + 1

        repeat(passes) {
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    for (k in -radius..radius) {
                        val sx = (x + k).coerceIn(0, w - 1)
                        val c = pixels[rowOff + sx]
                        rSum += (c shr 16) and 0xFF
                        gSum += (c shr 8) and 0xFF
                        bSum += c and 0xFF
                    }
                    temp[rowOff + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                }
            }
            for (x in 0 until w) {
                for (y in 0 until h) {
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    for (k in -radius..radius) {
                        val sy = (y + k).coerceIn(0, h - 1)
                        val c = temp[sy * w + x]
                        rSum += (c shr 16) and 0xFF
                        gSum += (c shr 8) and 0xFF
                        bSum += c and 0xFF
                    }
                    pixels[y * w + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    internal fun gaussianBlur(source: Bitmap, radius: Int, sigma: Float): Bitmap {
        val w = source.width
        val h = source.height
        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val kernelSize = radius * 2 + 1
        val kernel = FloatArray(kernelSize)
        var kernelSum = 0f
        val twoSigmaSq = 2f * sigma * sigma
        for (i in -radius..radius) {
            val weight = exp(-(i * i) / twoSigmaSq)
            kernel[i + radius] = weight
            kernelSum += weight
        }
        for (i in 0 until kernelSize) {
            kernel[i] /= kernelSum
        }

        val tempR = FloatArray(w * h)
        val tempG = FloatArray(w * h)
        val tempB = FloatArray(w * h)

        // Horizontal separable Gaussian pass in float space
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                var rAcc = 0f
                var gAcc = 0f
                var bAcc = 0f
                for (k in -radius..radius) {
                    val sx = (x + k).coerceIn(0, w - 1)
                    val c = srcPixels[rowOff + sx]
                    val wt = kernel[k + radius]
                    rAcc += ((c shr 16) and 0xFF) * wt
                    gAcc += ((c shr 8) and 0xFF) * wt
                    bAcc += (c and 0xFF) * wt
                }
                tempR[rowOff + x] = rAcc
                tempG[rowOff + x] = gAcc
                tempB[rowOff + x] = bAcc
            }
        }

        // Vertical separable Gaussian pass
        val outPixels = IntArray(w * h)
        for (x in 0 until w) {
            for (y in 0 until h) {
                var rAcc = 0f
                var gAcc = 0f
                var bAcc = 0f
                for (k in -radius..radius) {
                    val sy = (y + k).coerceIn(0, h - 1)
                    val idx = sy * w + x
                    val wt = kernel[k + radius]
                    rAcc += tempR[idx] * wt
                    gAcc += tempG[idx] * wt
                    bAcc += tempB[idx] * wt
                }
                val ri = rAcc.roundToInt().coerceIn(0, 255)
                val gi = gAcc.roundToInt().coerceIn(0, 255)
                val bi = bAcc.roundToInt().coerceIn(0, 255)
                outPixels[y * w + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun createSquareArtBitmap(
        source: Bitmap,
        targetSizeDp: Float,
        density: Float,
        densityDpi: Int,
        cornerRadiusDp: Float
    ): Bitmap {
        val targetPx = (targetSizeDp * density).roundToInt().coerceIn(24, MAX_ART_DIM_PX)
        val cropped = centerCropBitmap(source, targetPx, targetPx)

        val output = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        output.density = densityDpi
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, targetPx, targetPx)
        val rectF = RectF(rect)

        val proportionalScale = (targetSizeDp / 128f).coerceIn(0.45f, 1.15f)
        val radiusPx = (cornerRadiusDp * proportionalScale * (targetPx / targetSizeDp))
            .coerceIn(0f, targetPx * 0.38f)

        canvas.drawARGB(0, 0, 0, 0)
        paint.color = Color.BLACK
        canvas.drawRoundRect(rectF, radiusPx, radiusPx, paint)

        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(cropped, rect, rect, paint)
        return output
    }

    private fun createLeftThirdArtBitmap(
        source: Bitmap,
        widthDp: Float,
        heightDp: Float,
        density: Float,
        densityDpi: Int,
        cornerRadiusDp: Float
    ): Bitmap {
        var artPxW = ((widthDp / 3f) * density).roundToInt().coerceAtLeast(1)
        var artPxH = (heightDp * density).roundToInt().coerceAtLeast(1)
        val maxDim = max(artPxW, artPxH)
        val scale = if (maxDim > MAX_ART_DIM_PX) MAX_ART_DIM_PX.toFloat() / maxDim else 1f
        artPxW = (artPxW * scale).roundToInt().coerceAtLeast(1)
        artPxH = (artPxH * scale).roundToInt().coerceAtLeast(1)

        val cropped = centerCropBitmap(source, artPxW, artPxH)
        val output = Bitmap.createBitmap(artPxW, artPxH, Bitmap.Config.ARGB_8888)
        output.density = densityDpi
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val w = artPxW.toFloat()
        val h = artPxH.toFloat()
        val fullWidgetPxW = widthDp * density * scale
        val maxWidgetRadius = min(fullWidgetPxW, h) / 2f
        val requestedRadius = (cornerRadiusDp * density * scale).coerceIn(0f, maxWidgetRadius)
        val r = requestedRadius.coerceAtMost(min(w, h / 2f))

        val path = Path().apply {
            addRoundRect(
                RectF(0f, 0f, w, h),
                floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r),
                Path.Direction.CW
            )
        }

        canvas.drawARGB(0, 0, 0, 0)
        paint.color = Color.BLACK
        canvas.drawPath(path, paint)

        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(cropped, 0f, 0f, paint)
        return output
    }

    internal fun centerCropBitmap(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)
        val targetAspect = targetW.toFloat() / targetH.toFloat()
        val srcAspect = srcW.toFloat() / srcH.toFloat()

        val cropRect = if (srcAspect > targetAspect) {
            val newSrcW = (srcH * targetAspect).roundToInt().coerceIn(1, srcW)
            val left = (srcW - newSrcW) / 2
            Rect(left, 0, left + newSrcW, srcH)
        } else {
            val newSrcH = (srcW / targetAspect).roundToInt().coerceIn(1, srcH)
            val top = (srcH - newSrcH) / 2
            Rect(0, top, srcW, top + newSrcH)
        }

        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, cropRect, Rect(0, 0, targetW, targetH), paint)
        return out
    }

    private fun createProgressBarBitmap(
        widthDp: Float,
        heightDp: Float,
        density: Float,
        densityDpi: Int,
        progressFraction: Float,
        progressStyle: ProgressStyle,
        wavePhase: Float,
        waveHeightScale: Float,
        waveLengthScale: Float,
        reverseFlow: Boolean,
        trackColor: Int,
        fillColor: Int
    ): Bitmap {
        val rawPxW = (widthDp * density).roundToInt().coerceAtLeast(80)
        val scale = if (rawPxW > MAX_PROGRESS_WIDTH_PX) MAX_PROGRESS_WIDTH_PX.toFloat() / rawPxW else 1f
        val pxW = (rawPxW * scale).roundToInt().coerceAtLeast(80)
        val effDensity = density * scale
        val pxH = (heightDp * effDensity).roundToInt().coerceAtLeast(16)

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        bitmap.density = (densityDpi * scale).roundToInt().coerceAtLeast(120)
        val canvas = Canvas(bitmap)
        val clampedFraction = progressFraction.coerceIn(0f, 1f)
        val centerY = pxH / 2f
        val signedPhase = if (reverseFlow) -wavePhase else wavePhase

        when (progressStyle) {
            ProgressStyle.WAVY -> {
                drawSineWaveBar(
                    canvas, pxW, pxH, centerY, effDensity, clampedFraction,
                    signedPhase, waveHeightScale, waveLengthScale, trackColor, fillColor, dual = false
                )
            }
            ProgressStyle.DUAL_WAVE -> {
                drawSineWaveBar(
                    canvas, pxW, pxH, centerY, effDensity, clampedFraction,
                    signedPhase, waveHeightScale, waveLengthScale, trackColor, fillColor, dual = true
                )
            }
            ProgressStyle.EQUALIZER_BARS -> {
                drawSmoothWaveformBars(
                    canvas, pxW, pxH, centerY, effDensity, clampedFraction,
                    signedPhase, waveLengthScale, trackColor, fillColor
                )
            }
            ProgressStyle.SHIMMER -> {
                val barH = (4.2f * effDensity).coerceAtLeast(3f)
                val top = centerY - barH / 2f
                val radius = barH / 2f
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
                canvas.drawRoundRect(RectF(0f, top, pxW.toFloat(), top + barH), radius, radius, paint)

                if (clampedFraction > 0.005f) {
                    val fillW = (pxW * clampedFraction).coerceAtLeast(barH)
                    val baseFill = ColorUtils.setAlphaComponent(fillColor, 200)
                    val highlight = ColorUtils.blendARGB(fillColor, Color.WHITE, 0.72f)
                    val baseSweep = (wavePhase / (2f * PI.toFloat())).coerceIn(0f, 1f)
                    val sweepNorm = if (reverseFlow) 1f - baseSweep else baseSweep
                    val cometCenter = (fillW + 24f * effDensity) * sweepNorm - 12f * effDensity
                    val cometSpan = (fillW * 0.35f).coerceIn(18f * effDensity, 54f * effDensity)
                    paint.shader = LinearGradient(
                        cometCenter - cometSpan, centerY,
                        cometCenter + cometSpan, centerY,
                        intArrayOf(baseFill, highlight, baseFill),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRoundRect(RectF(0f, top, fillW, top + barH), radius, radius, paint)
                    paint.shader = null

                    val thumbR = (3.6f * effDensity).coerceAtMost(pxH * 0.42f)
                    paint.color = fillColor
                    canvas.drawCircle(fillW.coerceIn(thumbR, pxW - thumbR), centerY, thumbR, paint)
                }
            }
            ProgressStyle.DOTS -> {
                val dotCount = 26
                val slotW = pxW.toFloat() / dotCount
                val baseR = (2.1f * effDensity).coerceAtLeast(2f)
                val headIdx = (clampedFraction * (dotCount - 1)).roundToInt()
                val pulse = 0.5f + 0.5f * sin(wavePhase.toDouble()).toFloat()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)

                for (i in 0 until dotCount) {
                    val cx = (i + 0.5f) * slotW
                    val r = when {
                        i == headIdx -> baseR * (1.25f + 0.55f * pulse)
                        i < headIdx -> baseR * 1.05f
                        else -> baseR * 0.82f
                    }
                    paint.color = if (i <= headIdx) fillColor else trackColor
                    canvas.drawCircle(cx, centerY, r.coerceAtMost(pxH * 0.45f), paint)
                }
            }
            ProgressStyle.STRAIGHT -> {
                val barH = (4.2f * effDensity).coerceAtLeast(3f)
                val top = centerY - barH / 2f
                val radius = barH / 2f
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
                canvas.drawRoundRect(RectF(0f, top, pxW.toFloat(), top + barH), radius, radius, paint)

                if (clampedFraction > 0f) {
                    val fillW = (pxW * clampedFraction).coerceAtLeast(barH)
                    paint.color = fillColor
                    canvas.drawRoundRect(RectF(0f, top, fillW, top + barH), radius, radius, paint)
                }
            }
        }

        return bitmap
    }

    private fun drawSmoothWaveformBars(
        canvas: Canvas,
        pxW: Int,
        pxH: Int,
        centerY: Float,
        effDensity: Float,
        clampedFraction: Float,
        signedPhase: Float,
        waveLengthScale: Float,
        trackColor: Int,
        fillColor: Int
    ) {
        val barCount = if (pxW > 320) 44 else 28
        val slotW = pxW.toFloat() / barCount
        val barW = (slotW * 0.50f).coerceAtLeast(2.2f)
        val maxBarH = pxH * 0.90f
        val minBarH = barW
        val uniformDotH = barW
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val freqScale = 1.0 / waveLengthScale.coerceIn(WidgetPrefs.MIN_WAVE_LENGTH_SCALE, WidgetPrefs.MAX_WAVE_LENGTH_SCALE)

        val exactPlayhead = clampedFraction * (barCount - 1)
        val activeIdx = floor(exactPlayhead).toInt()
        val headFrac = exactPlayhead - activeIdx

        for (i in 0 until barCount) {
            val cx = (i + 0.5f) * slotW
            val r = barW / 2f

            // Coherent traveling harmonics: +signedPhase scrolls right-to-left, -signedPhase reverses left-to-right
            val p1 = sin(signedPhase + i * 0.34 * freqScale)
            val p2 = sin(2.0 * signedPhase + i * 0.21 * freqScale)
            val p3 = cos(signedPhase + i * 0.52 * freqScale)
            val smoothEnvelope = ((0.48 * p1 + 0.32 * p2 + 0.20 * p3 + 1.0) * 0.5)
                .toFloat()
                .coerceIn(0.08f, 1f)

            if (i <= activeIdx) {
                val edgeTaper = if (i == activeIdx) (0.65f + 0.35f * headFrac) else 1f
                val barH = minBarH + (maxBarH - minBarH) * smoothEnvelope * edgeTaper
                paint.color = fillColor
                canvas.drawRoundRect(
                    RectF(cx - r, centerY - barH / 2f, cx + r, centerY + barH / 2f),
                    r, r, paint
                )
            } else if (i == activeIdx + 1 && headFrac > 0.1f) {
                val barH = uniformDotH + (maxBarH * smoothEnvelope - uniformDotH) * headFrac * 0.45f
                paint.color = ColorUtils.blendARGB(trackColor, fillColor, headFrac * 0.5f)
                canvas.drawRoundRect(
                    RectF(cx - r, centerY - barH / 2f, cx + r, centerY + barH / 2f),
                    r, r, paint
                )
            } else {
                // Crisp true circles for unplayed dots
                paint.color = trackColor
                canvas.drawCircle(cx, centerY, r, paint)
            }
        }
    }

    private fun drawSineWaveBar(
        canvas: Canvas,
        pxW: Int,
        pxH: Int,
        centerY: Float,
        effDensity: Float,
        clampedFraction: Float,
        wavePhase: Float,
        waveHeightScale: Float,
        waveLengthScale: Float,
        trackColor: Int,
        fillColor: Int,
        dual: Boolean
    ) {
        val strokeW = (if (dual) 2.3f else 2.1f) * effDensity.coerceAtLeast(0.8f)
        val pad = strokeW
        val usableW = (pxW - pad * 2f).coerceAtLeast(1f)
        val progressX = pad + usableW * clampedFraction
        val thumbW = (2.8f * effDensity).coerceAtLeast(2.4f)
        val thumbH = (10.4f * effDensity).coerceAtMost(pxH * 0.88f)

        if (progressX < pxW - pad) {
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = trackColor
                style = Paint.Style.STROKE
                strokeWidth = strokeW * 0.9f
                strokeCap = Paint.Cap.ROUND
            }
            val startTrackX = (progressX + thumbW * 1.4f).coerceAtMost(pxW - pad)
            if (startTrackX < pxW - pad) {
                canvas.drawLine(startTrackX, centerY, pxW - pad, centerY, trackPaint)
            }
        }

        if (clampedFraction > 0.005f) {
            // Stock Android SquigglyProgress proportions: wide gentle wavelength & subtle amplitude
            // with cosine ease-out taper right into the vertical pill scrubber.
            val amplitude = ((if (dual) 2.8f else 2.0f) * effDensity * waveHeightScale).coerceAtMost(pxH * 0.36f)
            val wavelength = ((if (dual) 22f else 26f) * effDensity * waveLengthScale).coerceAtLeast(8f * effDensity)
            val taperWidth = (10f * effDensity).coerceAtMost((progressX - pad) * 0.45f)
            val step = max(0.8f, effDensity * 0.45f)

            if (dual) {
                val secondaryPath = Path()
                var x = pad
                var started = false
                while (x <= progressX) {
                    val distToEnd = progressX - x
                    val taper = if (taperWidth > 0f && distToEnd < taperWidth) {
                        0.5f * (1f - cos(PI * (distToEnd / taperWidth)).toFloat())
                    } else {
                        1f
                    }
                    val angle = ((x - pad) / wavelength) * (2.0 * PI) + wavePhase + PI * 0.65
                    val y = centerY + (amplitude * 0.78f * taper * sin(angle)).toFloat()
                    if (!started) {
                        secondaryPath.moveTo(x, y)
                        started = true
                    } else {
                        secondaryPath.lineTo(x, y)
                    }
                    x += step
                }
                secondaryPath.lineTo(progressX, centerY)
                val secondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(fillColor, 110)
                    style = Paint.Style.STROKE
                    strokeWidth = strokeW * 0.85f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                canvas.drawPath(secondaryPath, secondaryPaint)
            }

            // -wavePhase glides waves gently left-to-right like stock Android's SquigglyProgress
            val wavePath = Path()
            var x = pad
            var started = false
            while (x <= progressX) {
                val distToEnd = progressX - x
                val taper = if (taperWidth > 0f && distToEnd < taperWidth) {
                    0.5f * (1f - cos(PI * (distToEnd / taperWidth)).toFloat())
                } else {
                    1f
                }
                val angle = ((x - pad) / wavelength) * (2.0 * PI) - wavePhase
                val y = centerY + (amplitude * taper * sin(angle)).toFloat()
                if (!started) {
                    wavePath.moveTo(x, y)
                    started = true
                } else {
                    wavePath.lineTo(x, y)
                }
                x += step
            }
            wavePath.lineTo(progressX, centerY)

            val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.STROKE
                strokeWidth = strokeW
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(wavePath, wavePaint)
        }

        val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
        val thumbRect = RectF(
            (progressX - thumbW / 2f).coerceAtLeast(0f),
            centerY - thumbH / 2f,
            (progressX + thumbW / 2f).coerceAtMost(pxW.toFloat()),
            centerY + thumbH / 2f
        )
        canvas.drawRoundRect(thumbRect, thumbW / 2f, thumbW / 2f, thumbPaint)
    }

    fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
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
        return Color.argb(a, min(r, 255), min(g, 255), min(b, 255))
    }
}
