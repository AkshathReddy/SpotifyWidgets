package com.example.spotifywidgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.spotifywidgets.theme.GoogleSansFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun WidgetSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var settings by remember { mutableStateOf(WidgetPrefs.load(context)) }
    var hasNotificationAccess by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var isBatteryUnrestricted by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var wallpaperError by remember { mutableStateOf<String?>(null) }
    var previewSnapshot by remember { mutableStateOf(loadLivePreviewSnapshot(context)) }

    var expandLayout by rememberSaveable { mutableStateOf(false) }
    var expandControls by rememberSaveable { mutableStateOf(false) }
    var expandProgress by rememberSaveable { mutableStateOf(false) }
    var expandBackground by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = isNotificationListenerEnabled(context)
                isBatteryUnrestricted = isIgnoringBatteryOptimizations(context)
                // One-shot refresh when entering the app; stops immediately afterwards to save power
                previewSnapshot = loadLivePreviewSnapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun applySettings(updated: WidgetSettings, pushToWidget: Boolean = true) {
        settings = updated
        WidgetPrefs.save(context, updated)
        if (pushToWidget) {
            WidgetPrefs.notifyWidgetUpdated(context)
        }
    }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (WallpaperBackdropHelper.saveCustomWallpaperFromUri(context, uri)) {
            wallpaperError = null
            val latest = WidgetPrefs.load(context)
            applySettings(
                latest.copy(
                    gradientStyle = GradientStyle.GLASSY_WALLPAPER,
                    wallpaperVersion = System.currentTimeMillis()
                )
            )
        } else {
            wallpaperError = "Could not load that image. Please try another screenshot or wallpaper file."
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Spotify Widgets",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        PermissionStatusCard(
            hasAccess = hasNotificationAccess,
            onOpenSettings = {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        )

        BatteryOptimizationCard(
            isUnrestricted = isBatteryUnrestricted,
            onRequestUnrestricted = {
                openBatteryOptimizationSettings(context)
            }
        )

        Text(
            text = "Live Preview",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        WidgetLivePreview(settings = settings, snapshot = previewSnapshot)
        if (settings.enableLyrics) {
            Text(
                text = "Tap the album cover above to preview lyrics & button placement",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        // 1. Collapsible Layout, Text & Corners
        val layoutSummary = buildString {
            append(settings.displayMode.title.removeSuffix(" (Default)"))
            append(" \u2022 ")
            append(settings.widgetFont.title.removeSuffix(" (Default)"))
            append(" \u2022 ")
            append("${settings.cornerRadiusDp.roundToInt()} dp")
        }
        CollapsibleSectionCard(
            title = "Layout, Text & Corners",
            summary = layoutSummary,
            expanded = expandLayout,
            onToggle = { expandLayout = !expandLayout }
        ) {
            SubSectionTitle("Album Display Layout")
            WidgetDisplayMode.entries.forEach { mode ->
                RadioOptionRow(
                    title = mode.title,
                    subtitle = mode.subtitle,
                    selected = settings.displayMode == mode,
                    onClick = { applySettings(settings.copy(displayMode = mode)) }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

            SubSectionTitle("Widget Font")
            WidgetFont.entries.forEach { font ->
                RadioOptionRow(
                    title = font.title,
                    subtitle = font.subtitle,
                    selected = settings.widgetFont == font,
                    onClick = { applySettings(settings.copy(widgetFont = font)) }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

            SliderHeaderWithReset(
                label = "Corner Radius",
                valueText = "${settings.cornerRadiusDp.roundToInt()} dp",
                showReset = settings.cornerRadiusDp.roundToInt() != WidgetPrefs.DEFAULT_CORNER_RADIUS_DP.roundToInt(),
                onReset = {
                    applySettings(settings.copy(cornerRadiusDp = WidgetPrefs.DEFAULT_CORNER_RADIUS_DP))
                }
            )
            Slider(
                value = settings.cornerRadiusDp,
                onValueChange = { value ->
                    applySettings(
                        settings.copy(cornerRadiusDp = value.roundToInt().toFloat()),
                        pushToWidget = false
                    )
                },
                onValueChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                valueRange = WidgetPrefs.MIN_CORNER_RADIUS_DP..WidgetPrefs.MAX_CORNER_RADIUS_DP
            )
            SliderBoundsRow("Sharp (0 dp)", null, "Pill (36 dp)")

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        val next = !settings.enableLyrics
                        if (!next) WidgetPrefs.setShowingLyrics(context, false)
                        applySettings(settings.copy(enableLyrics = next))
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tap Cover for Lyrics",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Tap the album art to show live lyrics in place of controls; tap again to return",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = settings.enableLyrics,
                    onCheckedChange = { checked ->
                        if (!checked) WidgetPrefs.setShowingLyrics(context, false)
                        applySettings(settings.copy(enableLyrics = checked))
                    }
                )
            }

            AnimatedVisibility(visible = settings.enableLyrics) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HorizontalDivider(modifier = Modifier.padding(bottom = 10.dp))
                    SubSectionTitle("Controls Position in Lyrics Mode")
                    LyricsControlsPosition.entries.forEach { pos ->
                        RadioOptionRow(
                            title = pos.title,
                            subtitle = pos.subtitle,
                            selected = settings.lyricsControlsPosition == pos,
                            onClick = { applySettings(settings.copy(lyricsControlsPosition = pos)) }
                        )
                    }
                }
            }
        }

        // 2. Collapsible Playback Controls
        val buttonPct = (settings.buttonScale * 100f).roundToInt()
        val controlsSummary = "${settings.buttonStyle.title.removeSuffix(" (Default)")} \u2022 $buttonPct%"
        CollapsibleSectionCard(
            title = "Playback Controls",
            summary = controlsSummary,
            expanded = expandControls,
            onToggle = { expandControls = !expandControls }
        ) {
            SubSectionTitle("Button Design")
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ButtonStyle.entries.forEach { style ->
                    ButtonStyleOptionRow(
                        style = style,
                        selected = settings.buttonStyle == style,
                        onSelect = { applySettings(settings.copy(buttonStyle = style)) }
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SliderHeaderWithReset(
                label = "Button Size",
                valueText = if (buttonPct == 100) "100% (Original)" else "$buttonPct%",
                showReset = buttonPct != 100,
                onReset = {
                    applySettings(settings.copy(buttonScale = WidgetPrefs.DEFAULT_BUTTON_SCALE))
                }
            )
            Slider(
                value = settings.buttonScale,
                onValueChange = { value ->
                    val snapped = (value * 20f).roundToInt() / 20f
                    applySettings(
                        settings.copy(buttonScale = snapped),
                        pushToWidget = false
                    )
                },
                onValueChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                valueRange = WidgetPrefs.MIN_BUTTON_SCALE..WidgetPrefs.MAX_BUTTON_SCALE
            )
            SliderBoundsRow("Compact (65%)", "Original (100%)", "Large (115%)")
        }

        // 3. Collapsible Progress Bar & Animations
        val progressSummary = if (!settings.showProgressBar) {
            "Off"
        } else {
            "${settings.progressStyle.title} \u2022 ${settings.tickRateFps} fps"
        }
        CollapsibleSectionCard(
            title = "Progress Bar & Animations",
            summary = progressSummary,
            expanded = expandProgress,
            onToggle = { expandProgress = !expandProgress }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        applySettings(settings.copy(showProgressBar = !settings.showProgressBar))
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Show Progress Bar",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Display live track progress bar and timestamps in the widget",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = settings.showProgressBar,
                    onCheckedChange = { checked ->
                        applySettings(settings.copy(showProgressBar = checked))
                    }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        applySettings(settings.copy(backgroundKeepAlive = !settings.backgroundKeepAlive))
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Background Keep-Alive",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Prevent the OS from freezing widget animations and track updates while Spotify plays",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = settings.backgroundKeepAlive,
                    onCheckedChange = { checked ->
                        applySettings(settings.copy(backgroundKeepAlive = checked))
                    }
                )
            }

            AnimatedVisibility(visible = settings.showProgressBar) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    SubSectionTitle("Progress Animation Style")
                    ProgressStyle.entries.forEach { pStyle ->
                        ProgressStyleOptionRow(
                            style = pStyle,
                            selected = settings.progressStyle == pStyle,
                            onSelect = { applySettings(settings.copy(progressStyle = pStyle)) }
                        )
                    }

                    AnimatedVisibility(visible = settings.progressStyle.isAnimated) {
                        val activeStyle = settings.progressStyle
                        val activeCfg = settings.configFor(activeStyle)

                        Column(modifier = Modifier.padding(top = 6.dp)) {
                            HorizontalDivider(modifier = Modifier.padding(bottom = 10.dp))
                            Text(
                                text = "${activeStyle.title} Settings",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            val speedFormatted = String.format("%.2gx", activeCfg.speed)
                            SliderHeaderWithReset(
                                label = "Animation Speed",
                                valueText = if ((activeCfg.speed * 100).roundToInt() == 100) "1x (Normal)" else speedFormatted,
                                showReset = (activeCfg.speed * 100).roundToInt() != 100,
                                onReset = {
                                    applySettings(
                                        settings.withConfigFor(
                                            activeStyle,
                                            activeCfg.copy(speed = WidgetPrefs.DEFAULT_ANIMATION_SPEED)
                                        )
                                    )
                                }
                            )
                            Slider(
                                value = activeCfg.speed,
                                onValueChange = { value ->
                                    val snapped = (value * 20f).roundToInt() / 20f
                                    applySettings(
                                        settings.withConfigFor(activeStyle, activeCfg.copy(speed = snapped)),
                                        pushToWidget = false
                                    )
                                },
                                onValueChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                                valueRange = WidgetPrefs.MIN_ANIMATION_SPEED..WidgetPrefs.MAX_ANIMATION_SPEED
                            )
                            SliderBoundsRow("Slow (0.25x)", "Normal (1x)", "Fast (2.5x)")

                            val hasWaveShapeControls = (activeStyle == ProgressStyle.EQUALIZER_BARS ||
                                activeStyle == ProgressStyle.WAVY ||
                                activeStyle == ProgressStyle.DUAL_WAVE)

                            if (hasWaveShapeControls) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                                val heightPct = (activeCfg.heightScale * 100f).roundToInt()
                                SliderHeaderWithReset(
                                    label = "Wave Height",
                                    valueText = if (heightPct == 100) "1x (Current)" else String.format("%.2gx", activeCfg.heightScale),
                                    showReset = heightPct != 100,
                                    onReset = {
                                        applySettings(
                                            settings.withConfigFor(
                                                activeStyle,
                                                activeCfg.copy(heightScale = WidgetPrefs.DEFAULT_WAVE_HEIGHT_SCALE)
                                            )
                                        )
                                    }
                                )
                                Slider(
                                    value = activeCfg.heightScale,
                                    onValueChange = { value ->
                                        val snapped = (value * 20f).roundToInt() / 20f
                                        applySettings(
                                            settings.withConfigFor(activeStyle, activeCfg.copy(heightScale = snapped)),
                                            pushToWidget = false
                                        )
                                    },
                                    onValueChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                                    valueRange = WidgetPrefs.MIN_WAVE_HEIGHT_SCALE..WidgetPrefs.MAX_WAVE_HEIGHT_SCALE
                                )
                                SliderBoundsRow("Low (0.6x)", "Current (1x)", "Tall (2.2x)")

                                Spacer(modifier = Modifier.height(10.dp))
                                val lengthPct = (activeCfg.lengthScale * 100f).roundToInt()
                                SliderHeaderWithReset(
                                    label = "Wave Length",
                                    valueText = if (lengthPct == 100) "1x (Current)" else String.format("%.2gx", activeCfg.lengthScale),
                                    showReset = lengthPct != 100,
                                    onReset = {
                                        applySettings(
                                            settings.withConfigFor(
                                                activeStyle,
                                                activeCfg.copy(lengthScale = WidgetPrefs.DEFAULT_WAVE_LENGTH_SCALE)
                                            )
                                        )
                                    }
                                )
                                Slider(
                                    value = activeCfg.lengthScale,
                                    onValueChange = { value ->
                                        val snapped = (value * 20f).roundToInt() / 20f
                                        applySettings(
                                            settings.withConfigFor(activeStyle, activeCfg.copy(lengthScale = snapped)),
                                            pushToWidget = false
                                        )
                                    },
                                    onValueChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                                    valueRange = WidgetPrefs.MIN_WAVE_LENGTH_SCALE..WidgetPrefs.MAX_WAVE_LENGTH_SCALE
                                )
                                SliderBoundsRow("Tight (0.35x)", "Current (1x)", "Wide (2x)")
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        applySettings(
                                            settings.withConfigFor(
                                                activeStyle,
                                                activeCfg.copy(reverseFlow = !activeCfg.reverseFlow)
                                            )
                                        )
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Reverse Pattern Flow",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Flip the animation direction for ${activeStyle.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = activeCfg.reverseFlow,
                                    onCheckedChange = { checked ->
                                        applySettings(
                                            settings.withConfigFor(
                                                activeStyle,
                                                activeCfg.copy(reverseFlow = checked)
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            TickRateSliderBlock(
                label = "Progress Animation Tick Rate",
                subtitle = "Controls smoothness vs battery usage for animated progress bar styles while playing with screen on",
                fps = settings.tickRateFps,
                defaultFps = WidgetPrefs.DEFAULT_TICK_RATE_FPS,
                onFpsChange = { fps, push ->
                    applySettings(settings.copy(tickRateFps = fps), pushToWidget = push)
                },
                onChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) }
            )
        }

        // 4. Collapsible Background & Blur Theme
        val bgSummary = if (settings.gradientStyle == GradientStyle.FLOWING) {
            "Flowing Album \u2022 ${settings.flowingGradientTickRateFps} fps"
        } else {
            settings.gradientStyle.title.removeSuffix(" (Current)")
        }
        CollapsibleSectionCard(
            title = "Background & Blur Theme",
            summary = bgSummary,
            expanded = expandBackground,
            onToggle = { expandBackground = !expandBackground }
        ) {
            Text(
                text = "Album gradients & blur dynamically use colors from the current cover, or blur your wallpaper behind the widget",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientStyle.entries.forEach { style ->
                    GradientOptionRow(
                        style = style,
                        selected = settings.gradientStyle == style,
                        onSelect = { applySettings(settings.copy(gradientStyle = style)) }
                    )
                }
            }

            AnimatedVisibility(visible = settings.gradientStyle == GradientStyle.FLOWING) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider(modifier = Modifier.padding(bottom = 12.dp))
                    val flowPct = (settings.flowingGradientSpeed * 100f).roundToInt()
                    SliderHeaderWithReset(
                        label = "Gradient Flow Speed",
                        valueText = if (flowPct == 100) "1x (Default)" else String.format("%.2gx", settings.flowingGradientSpeed),
                        showReset = flowPct != 100,
                        onReset = {
                            applySettings(settings.copy(flowingGradientSpeed = WidgetPrefs.DEFAULT_FLOWING_GRADIENT_SPEED))
                        }
                    )
                    Slider(
                        value = settings.flowingGradientSpeed,
                        onValueChange = { value ->
                            val snapped = (value * 20f).roundToInt() / 20f
                            applySettings(
                                settings.copy(flowingGradientSpeed = snapped),
                                pushToWidget = false
                            )
                        },
                        onValueChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                        valueRange = WidgetPrefs.MIN_FLOWING_GRADIENT_SPEED..WidgetPrefs.MAX_FLOWING_GRADIENT_SPEED
                    )
                    SliderBoundsRow("Slow (0.25x)", "Normal (1x)", "Fast (3x)")

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    TickRateSliderBlock(
                        label = "Flowing Gradient Tick Rate",
                        subtitle = "Controls update frame rate vs battery usage independently for the flowing gradient",
                        fps = settings.flowingGradientTickRateFps,
                        defaultFps = WidgetPrefs.DEFAULT_FLOWING_GRADIENT_TICK_RATE_FPS,
                        onFpsChange = { fps, push ->
                            applySettings(settings.copy(flowingGradientTickRateFps = fps), pushToWidget = push)
                        },
                        onChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) }
                    )
                }
            }

            AnimatedVisibility(visible = settings.gradientStyle == GradientStyle.GLASSY_WALLPAPER) {
                WallpaperGaussianSettingsPanel(
                    settings = settings,
                    errorMessage = wallpaperError,
                    onPickWallpaper = { wallpaperPickerLauncher.launch("image/*") },
                    onClearCustomWallpaper = {
                        wallpaperError = null
                        WallpaperBackdropHelper.clearCustomWallpaper(context)
                        applySettings(settings.copy(wallpaperVersion = System.currentTimeMillis()))
                    },
                    onOffsetChange = { x, y, push ->
                        applySettings(
                            settings.copy(wallpaperOffsetX = x, wallpaperOffsetY = y),
                            pushToWidget = push
                        )
                    },
                    onOffsetFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                    onBlurStrengthChange = { strength, push ->
                        applySettings(
                            settings.copy(wallpaperBlurStrength = strength),
                            pushToWidget = push
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "chevron"
    )
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                val chevronColor = MaterialTheme.colorScheme.onSurfaceVariant
                Canvas(
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronAngle)
                ) {
                    val path = Path().apply {
                        moveTo(size.width * 0.22f, size.height * 0.36f)
                        lineTo(size.width * 0.50f, size.height * 0.66f)
                        lineTo(size.width * 0.78f, size.height * 0.36f)
                    }
                    drawPath(
                        path = path,
                        color = chevronColor,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    HorizontalDivider(modifier = Modifier.padding(bottom = 12.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun WallpaperGaussianSettingsPanel(
    settings: WidgetSettings,
    errorMessage: String?,
    onPickWallpaper: () -> Unit,
    onClearCustomWallpaper: () -> Unit,
    onOffsetChange: (Float, Float, Boolean) -> Unit,
    onOffsetFinished: () -> Unit,
    onBlurStrengthChange: (Float, Boolean) -> Unit
) {
    val context = LocalContext.current
    val wallpaperResult = remember(settings.wallpaperVersion) {
        WallpaperBackdropHelper.loadWallpaperSource(context)
    }
    val hasCustom = remember(settings.wallpaperVersion) {
        WallpaperBackdropHelper.hasCustomWallpaper(context)
    }

    val currentOffsetX by rememberUpdatedState(settings.wallpaperOffsetX)
    val currentOffsetY by rememberUpdatedState(settings.wallpaperOffsetY)
    val latestOnOffsetChange by rememberUpdatedState(onOffsetChange)
    val latestOnOffsetFinished by rememberUpdatedState(onOffsetFinished)

    Column(modifier = Modifier.padding(top = 12.dp)) {
        HorizontalDivider(modifier = Modifier.padding(bottom = 12.dp))
        Text(
            text = "Wallpaper Source & Screen Alignment",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))

        val statusText = when (wallpaperResult.accessState) {
            WallpaperAccessState.CUSTOM_IMAGE ->
                "Using your selected wallpaper image. Drag or tap on the phone preview, or use the sliders below to match your home screen."
            WallpaperAccessState.SYSTEM_WALLPAPER ->
                "Read your system wallpaper automatically. Drag or tap on the phone preview, or use the sliders below to align behind your widget."
            WallpaperAccessState.SYSTEM_BLOCKED_OR_UNAVAILABLE ->
                "Android 13+ blocks apps from reading the live system wallpaper automatically. Choose your wallpaper screenshot or photo below, then align the box behind your widget."
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp)
            )
        }

        if (errorMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onPickWallpaper,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (hasCustom) "Change Wallpaper" else "Choose Wallpaper Image")
            }
            if (hasCustom) {
                OutlinedButton(onClick = onClearCustomWallpaper) {
                    Text("Reset")
                }
            }
        }

        val wallBitmap = wallpaperResult.bitmap
        if (wallBitmap != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Tap or drag inside the frame to align with your home screen",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            val dm = context.resources.displayMetrics
            val screenAspect = (dm.widthPixels.toFloat() / dm.heightPixels.coerceAtLeast(1).toFloat())
                .coerceIn(0.4f, 0.7f)
            var containerSize by remember { mutableStateOf(IntSize.Zero) }
            val imageBmp = remember(wallBitmap) { wallBitmap.asImageBitmap() }

            val boxW = (containerSize.width * 0.88f).roundToInt().coerceAtLeast(1)
            val boxH = (containerSize.height * 0.21f).roundToInt().coerceAtLeast(1)
            val slackX = (containerSize.width - boxW).coerceAtLeast(1)
            val slackY = (containerSize.height - boxH).coerceAtLeast(1)
            val posX = (slackX * settings.wallpaperOffsetX.coerceIn(0f, 1f)).roundToInt()
            val posY = (slackY * settings.wallpaperOffsetY.coerceIn(0f, 1f)).roundToInt()

            val currentSlackX by rememberUpdatedState(slackX)
            val currentSlackY by rememberUpdatedState(slackY)
            val currentBoxW by rememberUpdatedState(boxW)
            val currentBoxH by rememberUpdatedState(boxH)

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.56f)
                    .aspectRatio(screenAspect)
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .onSizeChanged { containerSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            val sx = currentSlackX.toFloat().coerceAtLeast(1f)
                            val sy = currentSlackY.toFloat().coerceAtLeast(1f)
                            val nextX = ((tapOffset.x - currentBoxW / 2f) / sx).coerceIn(0f, 1f)
                            val nextY = ((tapOffset.y - currentBoxH / 2f) / sy).coerceIn(0f, 1f)
                            latestOnOffsetChange(nextX, nextY, true)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { latestOnOffsetFinished() },
                            onDragCancel = { latestOnOffsetFinished() }
                        ) { change, dragAmount ->
                            change.consume()
                            val sx = currentSlackX.toFloat().coerceAtLeast(1f)
                            val sy = currentSlackY.toFloat().coerceAtLeast(1f)
                            val nextX = (currentOffsetX + dragAmount.x / sx).coerceIn(0f, 1f)
                            val nextY = (currentOffsetY + dragAmount.y / sy).coerceIn(0f, 1f)
                            latestOnOffsetChange(nextX, nextY, false)
                        }
                    }
            ) {
                Image(
                    bitmap = imageBmp,
                    contentDescription = "Wallpaper screen alignment map",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .offset { IntOffset(posX, posY) }
                        .width((boxW / dm.density).dp)
                        .height((boxH / dm.density).dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.22f))
                        .border(2.dp, Color.White, RoundedCornerShape(10.dp))
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            SliderHeaderWithReset(
                label = "Vertical Position",
                valueText = "${(settings.wallpaperOffsetY * 100f).roundToInt()}%",
                showReset = kotlin.math.abs(settings.wallpaperOffsetY - WidgetPrefs.DEFAULT_WALLPAPER_OFFSET_Y) > 0.02f,
                onReset = {
                    onOffsetChange(settings.wallpaperOffsetX, WidgetPrefs.DEFAULT_WALLPAPER_OFFSET_Y, true)
                }
            )
            Slider(
                value = settings.wallpaperOffsetY,
                onValueChange = { onOffsetChange(settings.wallpaperOffsetX, it, false) },
                onValueChangeFinished = onOffsetFinished,
                valueRange = 0f..1f
            )
            SliderBoundsRow("Top", "Middle", "Bottom")

            Spacer(modifier = Modifier.height(8.dp))
            SliderHeaderWithReset(
                label = "Horizontal Position",
                valueText = "${(settings.wallpaperOffsetX * 100f).roundToInt()}%",
                showReset = kotlin.math.abs(settings.wallpaperOffsetX - WidgetPrefs.DEFAULT_WALLPAPER_OFFSET_X) > 0.02f,
                onReset = {
                    onOffsetChange(WidgetPrefs.DEFAULT_WALLPAPER_OFFSET_X, settings.wallpaperOffsetY, true)
                }
            )
            Slider(
                value = settings.wallpaperOffsetX,
                onValueChange = { onOffsetChange(it, settings.wallpaperOffsetY, false) },
                onValueChangeFinished = onOffsetFinished,
                valueRange = 0f..1f
            )
            SliderBoundsRow("Left", "Center", "Right")

            Spacer(modifier = Modifier.height(8.dp))
            val blurPct = (settings.wallpaperBlurStrength * 100f).roundToInt()
            SliderHeaderWithReset(
                label = "Gaussian Blur Strength",
                valueText = if (blurPct == 100) "1x (Default)" else String.format("%.2gx", settings.wallpaperBlurStrength),
                showReset = blurPct != 100,
                onReset = { onBlurStrengthChange(WidgetPrefs.DEFAULT_WALLPAPER_BLUR, true) }
            )
            Slider(
                value = settings.wallpaperBlurStrength,
                onValueChange = {
                    val snapped = (it * 20f).roundToInt() / 20f
                    onBlurStrengthChange(snapped, false)
                },
                onValueChangeFinished = onOffsetFinished,
                valueRange = WidgetPrefs.MIN_WALLPAPER_BLUR..WidgetPrefs.MAX_WALLPAPER_BLUR
            )
            SliderBoundsRow("Soft (0.4x)", "Default (1x)", "Heavy (1.8x)")
        }
    }
}

@Composable
private fun SubSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun RadioOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SliderHeaderWithReset(
    label: String,
    valueText: String,
    showReset: Boolean,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            if (showReset) {
                TextButton(onClick = onReset) {
                    Text("Reset")
                }
            }
        }
    }
}

@Composable
private fun TickRateSliderBlock(
    label: String,
    subtitle: String,
    fps: Int,
    defaultFps: Int,
    onFpsChange: (Int, Boolean) -> Unit,
    onChangeFinished: () -> Unit
) {
    SliderHeaderWithReset(
        label = label,
        valueText = if (fps == defaultFps) "$fps fps (Default)" else "$fps fps",
        showReset = fps != defaultFps,
        onReset = { onFpsChange(defaultFps, true) }
    )
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(6.dp))
    Slider(
        value = fps.toFloat(),
        onValueChange = { value ->
            val clamped = value.roundToInt().coerceIn(
                WidgetPrefs.MIN_TICK_RATE_FPS,
                WidgetPrefs.MAX_TICK_RATE_FPS
            )
            onFpsChange(clamped, false)
        },
        onValueChangeFinished = onChangeFinished,
        valueRange = WidgetPrefs.MIN_TICK_RATE_FPS.toFloat()..WidgetPrefs.MAX_TICK_RATE_FPS.toFloat()
    )
    SliderBoundsRow("Battery Saver (1 fps)", "Default ($defaultFps fps)", "Max (30 fps)")
}

@Composable
private fun SliderBoundsRow(left: String, center: String?, right: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(left, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (center != null) {
            Text(center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(right, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PermissionStatusCard(
    hasAccess: Boolean,
    onOpenSettings: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (hasAccess) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (hasAccess) "Notification Access Connected" else "Notification Access Required",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (hasAccess) {
                        "Listening for Spotify playback updates"
                    } else {
                        "Grant Notification Access so the widget can read active songs"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(onClick = onOpenSettings) {
                Text(if (hasAccess) "Settings" else "Grant")
            }
        }
    }
}

@Composable
private fun ButtonStyleOptionRow(
    style: ButtonStyle,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val iconColor = MaterialTheme.colorScheme.onSurface
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(28.dp)) {
                drawPreviewButtonIcon(
                    style = style,
                    isPlayPause = true,
                    isPause = true,
                    isPrev = false,
                    accentColor = iconColor,
                    sizePx = size.minDimension
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = style.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = style.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RadioButton(selected = selected, onClick = onSelect)
    }
}

@Composable
private fun ProgressStyleOptionRow(
    style: ProgressStyle,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = style.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = style.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RadioButton(selected = selected, onClick = onSelect)
    }
}

@Composable
private fun GradientOptionRow(
    style: GradientStyle,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val c1 = Color(style.previewColor1)
    val c2 = Color(style.previewColor2)
    val c3 = Color(style.previewColor3)
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val glassModifier = if (style.isGlassy) {
            Modifier.border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
        } else {
            Modifier
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(gradientBrushForStyle(style, c1, c2, c3))
                .then(glassModifier)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = style.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (style.isCurrentDefault) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "CURRENT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = style.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RadioButton(selected = selected, onClick = onSelect)
    }
}

private data class PreviewTrackSnapshot(
    val title: String,
    val artist: String,
    val albumArt: Bitmap?,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val isSampleFallback: Boolean
)

private fun loadLivePreviewSnapshot(context: Context): PreviewTrackSnapshot {
    val stored = LastPlaybackStore.load(context)
    val controller = SpotifySessionController.findActiveSpotifyController(context)
    val metadata = controller?.metadata
    val playbackState = controller?.playbackState

    val liveTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
    val liveArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
    val liveArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    val liveDuration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L }
    val liveMediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)

    val title = liveTitle ?: stored.title
    val artist = liveArtist ?: stored.artist
    val art = liveArt ?: stored.albumArt
    val durationMs = liveDuration ?: stored.durationMs

    val stateCode = playbackState?.state
    val isPlaying = (stateCode == PlaybackState.STATE_PLAYING || stateCode == PlaybackState.STATE_BUFFERING)
    val positionMs = if (playbackState != null) {
        val basePos = playbackState.position.coerceAtLeast(0L)
        val elapsed = if (stateCode == PlaybackState.STATE_PLAYING && playbackState.lastPositionUpdateTime > 0L) {
            ((SystemClock.elapsedRealtime() - playbackState.lastPositionUpdateTime) *
                playbackState.playbackSpeed).toLong().coerceAtLeast(0L)
        } else {
            0L
        }
        val total = basePos + elapsed
        if (durationMs > 0L) total.coerceIn(0L, durationMs) else total
    } else {
        stored.positionMs
    }

    if (liveTitle != null) {
        LastPlaybackStore.save(
            context = context,
            title = title,
            artist = artist,
            mediaId = liveMediaId ?: stored.mediaId,
            durationMs = durationMs,
            positionMs = positionMs,
            albumArt = art
        )
    }

    val hasRealTrack = title.isNotBlank() && title != LastPlaybackStore.DEFAULT_TITLE
    return if (hasRealTrack) {
        PreviewTrackSnapshot(
            title = title,
            artist = artist,
            albumArt = art,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            isSampleFallback = false
        )
    } else {
        PreviewTrackSnapshot(
            title = "One Thing Right",
            artist = "Marshmello, Kane Brown",
            albumArt = null,
            isPlaying = true,
            positionMs = 101_000L,
            durationMs = 181_000L,
            isSampleFallback = true
        )
    }
}

@Composable
private fun WidgetLivePreview(
    settings: WidgetSettings,
    snapshot: PreviewTrackSnapshot
) {
    val context = LocalContext.current
    val radius = settings.cornerRadiusDp.dp
    var previewLyricsOpen by rememberSaveable { mutableStateOf(false) }
    val showLyricsInPreview = settings.enableLyrics && previewLyricsOpen

    val dynamicColors = remember(snapshot.albumArt, settings.gradientStyle, snapshot.isSampleFallback) {
        if (snapshot.albumArt != null) {
            WidgetRenderer.resolveColors(snapshot.albumArt, settings.gradientStyle)
        } else {
            null
        }
    }
    val c1 = dynamicColors?.let { Color(it.color1) } ?: Color(settings.gradientStyle.previewColor1)
    val c2 = dynamicColors?.let { Color(it.color2) } ?: Color(settings.gradientStyle.previewColor2)
    val c3 = dynamicColors?.let { Color(it.color3) } ?: Color(settings.gradientStyle.previewColor3)

    val wallpaperPreviewData: Triple<ImageBitmap, Boolean, Bitmap>? = remember(
        settings.gradientStyle,
        settings.wallpaperOffsetX,
        settings.wallpaperOffsetY,
        settings.wallpaperBlurStrength,
        settings.wallpaperVersion
    ) {
        if (settings.gradientStyle != GradientStyle.GLASSY_WALLPAPER) {
            null
        } else {
            val wall = WallpaperBackdropHelper.loadWallpaperSource(context).bitmap
            if (wall != null) {
                val dm = context.resources.displayMetrics
                val crop = WallpaperBackdropHelper.cropWallpaperSlice(
                    wallpaper = wall,
                    screenW = dm.widthPixels,
                    screenH = dm.heightPixels,
                    widgetWidthPx = dm.widthPixels * 0.90f,
                    widgetHeightPx = 166f * dm.density,
                    offsetX = settings.wallpaperOffsetX,
                    offsetY = settings.wallpaperOffsetY,
                    targetOutW = 128,
                    targetOutH = 64
                )
                val isDark = WallpaperBackdropHelper.isBitmapDark(crop)
                val r = (12f * settings.wallpaperBlurStrength).roundToInt().coerceIn(4, 24)
                val s = (6.0f * settings.wallpaperBlurStrength).coerceIn(2.0f, 12.0f)
                val blurred = WidgetRenderer.gaussianBlur(crop, radius = r, sigma = s)
                Triple(blurred.asImageBitmap(), isDark, crop)
            } else {
                null
            }
        }
    }

    val albumBlurBackdrop: ImageBitmap? = remember(snapshot.albumArt, settings.gradientStyle, wallpaperPreviewData) {
        val art = snapshot.albumArt
        val wantsAlbumBlur = (settings.gradientStyle == GradientStyle.GLASSY_BLUR ||
            settings.gradientStyle == GradientStyle.GLASSY_GAUSSIAN ||
            (settings.gradientStyle == GradientStyle.GLASSY_WALLPAPER && wallpaperPreviewData == null))
        if (!wantsAlbumBlur || art == null) {
            null
        } else if (settings.gradientStyle == GradientStyle.GLASSY_BLUR) {
            val cropped = WidgetRenderer.centerCropBitmap(art, 64, 32)
            WidgetRenderer.fastBoxBlur(cropped, radius = 6, passes = 3).asImageBitmap()
        } else {
            val cropped = WidgetRenderer.centerCropBitmap(art, 128, 64)
            WidgetRenderer.gaussianBlur(cropped, radius = 12, sigma = 6.0f).asImageBitmap()
        }
    }

    val sampleBaseColors = remember {
        WidgetColors(
            color1 = 0xFF5A4E1A.toInt(),
            color2 = 0xFFD9B618.toInt(),
            color3 = 0xFF1E1B10.toInt(),
            textColor = android.graphics.Color.WHITE,
            subTextColor = 0xFFDDDDDD.toInt(),
            buttonColor = 0xFFFFDE38.toInt(),
            progressFillColor = 0xFFFFDE38.toInt(),
            progressTrackColor = 0x45FFFFFF
        )
    }
    val effectivePreviewColors = remember(wallpaperPreviewData, dynamicColors, sampleBaseColors) {
        val wpCrop = wallpaperPreviewData?.third
        if (wpCrop != null) {
            WidgetRenderer.adaptColorsForBackdrop(dynamicColors ?: sampleBaseColors, wpCrop)
        } else {
            dynamicColors
        }
    }
    val isDarkPreview = wallpaperPreviewData?.second
        ?: effectivePreviewColors?.let { androidx.core.graphics.ColorUtils.calculateLuminance(it.textColor) > 0.5 }
        ?: true
    val titleColor = effectivePreviewColors?.let { Color(it.textColor) } ?: Color.White
    val subColor = effectivePreviewColors?.let { Color(it.subTextColor) } ?: Color(0xFFDDDDDD)
    val accentColor = effectivePreviewColors?.let { Color(it.buttonColor) } ?: Color(0xFFFFDE38)
    val overlayAccentColor = remember(snapshot.albumArt, effectivePreviewColors, settings.lyricsControlsPosition) {
        if (settings.lyricsControlsPosition == LyricsControlsPosition.TOP_LEFT ||
            settings.lyricsControlsPosition == LyricsControlsPosition.BOTTOM_LEFT
        ) {
            val isTop = settings.lyricsControlsPosition == LyricsControlsPosition.TOP_LEFT
            val (fg, _) = WidgetRenderer.resolveOverlayControlColors(
                snapshot.albumArt,
                effectivePreviewColors ?: sampleBaseColors,
                isTop
            )
            Color(fg)
        } else {
            accentColor
        }
    }
    val artImageBitmap = remember(snapshot.albumArt) { snapshot.albumArt?.asImageBitmap() }

    val activeAnim = settings.configFor(settings.progressStyle)
    val baseDuration = if (settings.progressStyle == ProgressStyle.WAVY) 2850f else 1400f
    val durationMs = (baseDuration / activeAnim.speed).roundToInt().coerceIn(350, 11400)
    val wavePhase = if (settings.showProgressBar && settings.progressStyle.isAnimated) {
        key(settings.progressStyle, activeAnim.speed) {
            val transition = rememberInfiniteTransition(label = "wave")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = durationMs, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "wavePhase"
            )
            phase
        }
    } else {
        0f
    }

    val bgPhase = if (settings.gradientStyle.isAnimated) {
        val bgDurationMs = (5500f / settings.flowingGradientSpeed).roundToInt().coerceIn(700, 22000)
        key(settings.flowingGradientSpeed) {
            val bgTransition = rememberInfiniteTransition(label = "bgFlow")
            val p by bgTransition.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = bgDurationMs, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "bgPhase"
            )
            p
        }
    } else {
        0f
    }

    val previewBorderModifier = if (settings.gradientStyle.isGlassy) {
        Modifier.border(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.14f))
            ),
            shape = RoundedCornerShape(radius)
        )
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(166.dp)
            .clip(RoundedCornerShape(radius))
            .background(gradientBrushForStyle(settings.gradientStyle, c1, c2, c3, bgPhase))
            .then(previewBorderModifier)
    ) {
        val backdropImage = wallpaperPreviewData?.first ?: albumBlurBackdrop
        if (backdropImage != null) {
            Image(
                bitmap = backdropImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val scrimColor = if (wallpaperPreviewData != null) {
                if (isDarkPreview) Color(0xFF0C1016).copy(alpha = 0.25f)
                else Color.White.copy(alpha = 0.33f)
            } else if (isDarkPreview) {
                c3.copy(alpha = 0.49f)
            } else {
                Color.White.copy(alpha = 0.37f)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimColor)
            )
        }
        if (settings.gradientStyle.isGlassy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.02f))
                        )
                    )
            )
        }
        if (settings.displayMode == WidgetDisplayMode.LEFT_THIRD) {
            Row(modifier = Modifier.fillMaxSize()) {
                val artClipShape = RoundedCornerShape(
                    topStart = radius,
                    bottomStart = radius,
                    topEnd = 0.dp,
                    bottomEnd = 0.dp
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(artClipShape)
                        .clickable(enabled = settings.enableLyrics) {
                            previewLyricsOpen = !previewLyricsOpen
                        }
                ) {
                    if (artImageBitmap != null) {
                        Image(
                            bitmap = artImageBitmap,
                            contentDescription = snapshot.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        SampleAlbumArt(modifier = Modifier.fillMaxSize())
                    }
                    if (showLyricsInPreview &&
                        (settings.lyricsControlsPosition == LyricsControlsPosition.TOP_LEFT ||
                            settings.lyricsControlsPosition == LyricsControlsPosition.BOTTOM_LEFT)
                    ) {
                        val align = if (settings.lyricsControlsPosition == LyricsControlsPosition.TOP_LEFT) {
                            Alignment.TopCenter
                        } else {
                            Alignment.BottomCenter
                        }
                        PreviewCompactButtonsRow(
                            settings = settings,
                            isPlaying = snapshot.isPlaying,
                            accentColor = overlayAccentColor,
                            sideDp = 20.dp,
                            centerDp = 26.dp,
                            gapDp = 4.dp,
                            modifier = Modifier
                                .align(align)
                                .padding(vertical = 8.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(2f)
                        .fillMaxHeight()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    PreviewInfoAndControls(
                        settings = settings,
                        snapshot = snapshot,
                        wavePhase = wavePhase,
                        titleColor = titleColor,
                        subTextColor = subColor,
                        accentColor = accentColor,
                        showLyrics = showLyricsInPreview
                    )
                }
            }
        } else {
            val artRadius = (settings.cornerRadiusDp * 0.75f).coerceAtMost(24f).dp
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(RoundedCornerShape(artRadius))
                        .clickable(enabled = settings.enableLyrics) {
                            previewLyricsOpen = !previewLyricsOpen
                        }
                ) {
                    if (artImageBitmap != null) {
                        Image(
                            bitmap = artImageBitmap,
                            contentDescription = snapshot.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        SampleAlbumArt(modifier = Modifier.fillMaxSize())
                    }
                    if (showLyricsInPreview &&
                        (settings.lyricsControlsPosition == LyricsControlsPosition.TOP_LEFT ||
                            settings.lyricsControlsPosition == LyricsControlsPosition.BOTTOM_LEFT)
                    ) {
                        val align = if (settings.lyricsControlsPosition == LyricsControlsPosition.TOP_LEFT) {
                            Alignment.TopCenter
                        } else {
                            Alignment.BottomCenter
                        }
                        PreviewCompactButtonsRow(
                            settings = settings,
                            isPlaying = snapshot.isPlaying,
                            accentColor = overlayAccentColor,
                            sideDp = 20.dp,
                            centerDp = 26.dp,
                            gapDp = 4.dp,
                            modifier = Modifier
                                .align(align)
                                .padding(vertical = 6.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center
                ) {
                    PreviewInfoAndControls(
                        settings = settings,
                        snapshot = snapshot,
                        wavePhase = wavePhase,
                        titleColor = titleColor,
                        subTextColor = subColor,
                        accentColor = accentColor,
                        showLyrics = showLyricsInPreview
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewCompactButtonsRow(
    settings: WidgetSettings,
    isPlaying: Boolean,
    accentColor: Color,
    sideDp: androidx.compose.ui.unit.Dp,
    centerDp: androidx.compose.ui.unit.Dp,
    gapDp: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(gapDp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(sideDp).aspectRatio(1f)) {
            drawPreviewButtonIcon(
                style = settings.buttonStyle,
                isPlayPause = false,
                isPause = false,
                isPrev = true,
                accentColor = accentColor,
                sizePx = size.minDimension
            )
        }
        Canvas(modifier = Modifier.size(centerDp).aspectRatio(1f)) {
            drawPreviewButtonIcon(
                style = settings.buttonStyle,
                isPlayPause = true,
                isPause = isPlaying,
                isPrev = false,
                accentColor = accentColor,
                sizePx = size.minDimension
            )
        }
        Canvas(modifier = Modifier.size(sideDp).aspectRatio(1f)) {
            drawPreviewButtonIcon(
                style = settings.buttonStyle,
                isPlayPause = false,
                isPause = false,
                isPrev = false,
                accentColor = accentColor,
                sizePx = size.minDimension
            )
        }
    }
}

@Composable
private fun PreviewInfoAndControls(
    settings: WidgetSettings,
    snapshot: PreviewTrackSnapshot,
    wavePhase: Float,
    titleColor: Color,
    subTextColor: Color,
    accentColor: Color,
    showLyrics: Boolean = false
) {
    val isGoogleSans = (settings.widgetFont == WidgetFont.GOOGLE_SANS)
    val activeFont = if (isGoogleSans) {
        GoogleSansFamily
    } else {
        FontFamily.Default
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = snapshot.title,
                color = titleColor,
                fontFamily = activeFont,
                fontSize = if (isGoogleSans) 18f.sp else 20.sp,
                fontWeight = if (isGoogleSans) FontWeight.Normal else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = snapshot.artist,
                color = subTextColor,
                fontFamily = activeFont,
                fontSize = if (isGoogleSans) 13.sp else 14.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showLyrics && settings.lyricsControlsPosition == LyricsControlsPosition.TOP_RIGHT) {
            Spacer(modifier = Modifier.width(6.dp))
            PreviewCompactButtonsRow(
                settings = settings,
                isPlaying = snapshot.isPlaying,
                accentColor = accentColor,
                sideDp = 21.dp,
                centerDp = 27.dp,
                gapDp = 4.dp
            )
        }
    }

    val fraction = if (snapshot.durationMs > 0L) {
        (snapshot.positionMs.toFloat() / snapshot.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0.55f
    }

    if (settings.showProgressBar) {
        val animCfg = settings.configFor(settings.progressStyle)
        Spacer(modifier = Modifier.height(10.dp))
        PreviewProgressCanvas(
            progressStyle = settings.progressStyle,
            fraction = fraction,
            wavePhase = wavePhase,
            waveHeightScale = animCfg.heightScale,
            waveLengthScale = animCfg.lengthScale,
            reverseFlow = animCfg.reverseFlow,
            trackColor = titleColor.copy(alpha = 0.28f),
            accentColor = accentColor
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = WidgetRenderer.formatDuration(snapshot.positionMs),
                color = subTextColor,
                fontFamily = activeFont,
                fontSize = 10.sp
            )
            Text(
                text = if (snapshot.durationMs > 0L) WidgetRenderer.formatDuration(snapshot.durationMs) else "--:--",
                color = subTextColor,
                fontFamily = activeFont,
                fontSize = 10.sp
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
    } else {
        Spacer(modifier = Modifier.height(26.dp))
    }

    if (showLyrics) {
        if (!settings.showProgressBar) {
            Spacer(modifier = Modifier.height(6.dp))
        }
        if (!settings.showProgressBar) {
            Text(
                text = "I said too many things that I can't take back",
                color = subTextColor.copy(alpha = 0.48f),
                fontFamily = activeFont,
                fontSize = if (isGoogleSans) 10.5.sp else 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "And I don't wanna leave with a broken heart",
            color = titleColor,
            fontFamily = activeFont,
            fontSize = if (isGoogleSans) 12.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Don't wanna make one wrong move",
            color = subTextColor.copy(alpha = 0.72f),
            fontFamily = activeFont,
            fontSize = if (isGoogleSans) 10.5.sp else 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        return
    }

    val maxSideBtn = if (settings.showProgressBar) 38f else 42f
    val maxCenterBtn = if (settings.showProgressBar) 48f else 54f
    val sideDp = (38f * settings.buttonScale).coerceIn(24f, maxSideBtn).dp
    val centerDp = (50f * settings.buttonScale).coerceIn(32f, maxCenterBtn).dp
    PreviewCompactButtonsRow(
        settings = settings,
        isPlaying = snapshot.isPlaying,
        accentColor = accentColor,
        sideDp = sideDp,
        centerDp = centerDp,
        gapDp = 12.dp,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun PreviewProgressCanvas(
    progressStyle: ProgressStyle,
    fraction: Float,
    wavePhase: Float,
    waveHeightScale: Float,
    waveLengthScale: Float,
    reverseFlow: Boolean,
    trackColor: Color,
    accentColor: Color
) {
    val signedPhase = if (reverseFlow) -wavePhase else wavePhase
    val scalesHeight = (progressStyle == ProgressStyle.EQUALIZER_BARS ||
        progressStyle == ProgressStyle.WAVY ||
        progressStyle == ProgressStyle.DUAL_WAVE)
    val barHeightDp = if (scalesHeight) (14f * waveHeightScale).coerceIn(8f, 30f).dp else 14.dp

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeightDp)
    ) {
        val centerY = size.height / 2f
        when (progressStyle) {
            ProgressStyle.WAVY,
            ProgressStyle.DUAL_WAVE -> {
                val isDual = (progressStyle == ProgressStyle.DUAL_WAVE)
                val strokeW = (if (isDual) 2.3f else 2.1f).dp.toPx()
                val pad = strokeW
                val progressX = pad + (size.width - pad * 2f) * fraction
                val thumbW = 2.8.dp.toPx()
                val thumbH = 10.4.dp.toPx().coerceAtMost(size.height * 0.88f)
                drawLine(
                    color = trackColor,
                    start = Offset(progressX + thumbW * 1.4f, centerY),
                    end = Offset(size.width - pad, centerY),
                    strokeWidth = strokeW * 0.9f,
                    cap = StrokeCap.Round
                )
                val amplitude = ((if (isDual) 2.8 else 2.0).dp.toPx() * waveHeightScale)
                    .coerceAtMost(size.height * 0.36f)
                val wavelength = ((if (isDual) 22.0 else 26.0).dp.toPx() * waveLengthScale)
                    .coerceAtLeast(8.dp.toPx())
                val taperWidth = 10.dp.toPx().coerceAtMost((progressX - pad) * 0.45f)

                if (isDual) {
                    val path2 = Path()
                    var x2 = pad
                    var first2 = true
                    while (x2 <= progressX) {
                        val distToEnd = progressX - x2
                        val taper = if (taperWidth > 0f && distToEnd < taperWidth) {
                            0.5f * (1f - cos(PI * (distToEnd / taperWidth)).toFloat())
                        } else {
                            1f
                        }
                        val angle = ((x2 - pad) / wavelength) * (2.0 * PI) + signedPhase + PI * 0.65
                        val y = centerY + (amplitude * 0.78f * taper * sin(angle)).toFloat()
                        if (first2) {
                            path2.moveTo(x2, y)
                            first2 = false
                        } else {
                            path2.lineTo(x2, y)
                        }
                        x2 += 2.5f
                    }
                    path2.lineTo(progressX, centerY)
                    drawPath(
                        path = path2,
                        color = accentColor.copy(alpha = 0.43f),
                        style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                val path = Path()
                var x = pad
                var first = true
                while (x <= progressX) {
                    val distToEnd = progressX - x
                    val taper = if (taperWidth > 0f && distToEnd < taperWidth) {
                        0.5f * (1f - cos(PI * (distToEnd / taperWidth)).toFloat())
                    } else {
                        1f
                    }
                    val angle = ((x - pad) / wavelength) * (2.0 * PI) - signedPhase
                    val y = centerY + (amplitude * taper * sin(angle)).toFloat()
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += 2.5f
                }
                path.lineTo(progressX, centerY)
                drawPath(
                    path = path,
                    color = accentColor,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(progressX - thumbW / 2f, centerY - thumbH / 2f),
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
                )
            }
            ProgressStyle.EQUALIZER_BARS -> {
                val barCount = 40
                val slotW = size.width / barCount
                val barW = slotW * 0.50f
                val maxH = size.height * 0.90f
                val minH = barW
                val freqScale = 1.0 / waveLengthScale.coerceIn(WidgetPrefs.MIN_WAVE_LENGTH_SCALE, WidgetPrefs.MAX_WAVE_LENGTH_SCALE)
                val exactHead = fraction * (barCount - 1)
                val activeIdx = floor(exactHead).toInt()
                val headFrac = exactHead - activeIdx

                for (i in 0 until barCount) {
                    val cx = (i + 0.5f) * slotW
                    val p1 = sin(signedPhase + i * 0.34 * freqScale)
                    val p2 = sin(2.0 * signedPhase + i * 0.21 * freqScale)
                    val p3 = cos(signedPhase + i * 0.52 * freqScale)
                    val smoothEnv = ((0.48 * p1 + 0.32 * p2 + 0.20 * p3 + 1.0) * 0.5)
                        .toFloat().coerceIn(0.08f, 1f)

                    if (i <= activeIdx) {
                        val edgeTaper = if (i == activeIdx) (0.65f + 0.35f * headFrac) else 1f
                        val barH = minH + (maxH - minH) * smoothEnv * edgeTaper
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset(cx - barW / 2f, centerY - barH / 2f),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    } else {
                        drawCircle(
                            color = trackColor,
                            radius = barW / 2f,
                            center = Offset(cx, centerY)
                        )
                    }
                }
            }
            ProgressStyle.SHIMMER -> {
                val barH = 4.2.dp.toPx()
                val top = centerY - barH / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, barH),
                    cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                )
                val fillW = size.width * fraction
                val baseSweep = (wavePhase / (2f * PI.toFloat())).coerceIn(0f, 1f)
                val sweep = if (reverseFlow) 1f - baseSweep else baseSweep
                val cx = (fillW + 24f) * sweep - 12f
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.78f), Color.White, accentColor.copy(alpha = 0.78f)),
                        startX = cx - 40f,
                        endX = cx + 40f
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(fillW, barH),
                    cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                )
                drawCircle(color = accentColor, radius = 3.6.dp.toPx(), center = Offset(fillW, centerY))
            }
            ProgressStyle.DOTS -> {
                val count = 24
                val slotW = size.width / count
                val baseR = 2.1.dp.toPx()
                val head = (fraction * (count - 1)).roundToInt()
                val pulse = 0.5f + 0.5f * sin(wavePhase.toDouble()).toFloat()
                for (i in 0 until count) {
                    val r = when {
                        i == head -> baseR * (1.25f + 0.55f * pulse)
                        i < head -> baseR * 1.05f
                        else -> baseR * 0.82f
                    }
                    drawCircle(
                        color = if (i <= head) accentColor else trackColor,
                        radius = r,
                        center = Offset((i + 0.5f) * slotW, centerY)
                    )
                }
            }
            ProgressStyle.STRAIGHT -> {
                val barH = 4.2.dp.toPx()
                val top = centerY - barH / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, barH),
                    cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                )
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(0f, top),
                    size = Size(size.width * fraction, barH),
                    cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                )
            }
        }
    }
}

private fun DrawScope.drawPreviewButtonIcon(
    style: ButtonStyle,
    isPlayPause: Boolean,
    isPause: Boolean,
    isPrev: Boolean,
    accentColor: Color,
    sizePx: Float
) {
    val rounded = style != ButtonStyle.SOLID
    val contrastColor = if ((accentColor.red + accentColor.green + accentColor.blue) / 3f > 0.5f) {
        Color.Black
    } else {
        Color.White
    }

    val circleCenter = Offset(size.width / 2f, size.height / 2f)
    val originX = (size.width - sizePx) / 2f
    val originY = (size.height - sizePx) / 2f

    var scaleInside = 1f
    var glyphColor = accentColor

    when (style) {
        ButtonStyle.SOLID -> scaleInside = 1f
        ButtonStyle.SPOTIFY_CIRCLE -> {
            if (isPlayPause) {
                drawCircle(color = accentColor, radius = sizePx * 0.46f, center = circleCenter)
                glyphColor = contrastColor
                scaleInside = 0.68f
            } else {
                scaleInside = 0.92f
            }
        }
        ButtonStyle.GLASS_PILL -> {
            drawCircle(
                color = accentColor.copy(alpha = if (isPlayPause) 0.23f else 0.14f),
                radius = sizePx * 0.46f,
                center = circleCenter
            )
            scaleInside = if (isPlayPause) 0.68f else 0.72f
        }
        ButtonStyle.OUTLINED_RING -> {
            if (isPlayPause) {
                drawCircle(
                    color = accentColor,
                    radius = sizePx * 0.44f,
                    center = circleCenter,
                    style = Stroke(width = (sizePx * 0.06f).coerceAtLeast(2f))
                )
                scaleInside = 0.64f
            } else {
                scaleInside = 0.90f
            }
        }
        ButtonStyle.MINIMAL_ROUNDED -> scaleInside = 0.95f
    }

    val offset = sizePx * (1f - scaleInside) / 2f
    val gx = originX + offset
    val gy = originY + offset
    val u = (sizePx * scaleInside) / 24f

    when {
        isPlayPause && isPause -> {
            val r = if (rounded) CornerRadius(u, u) else CornerRadius.Zero
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(gx + 6f * u, gy + 5f * u),
                size = Size(4f * u, 14f * u),
                cornerRadius = r
            )
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(gx + 14f * u, gy + 5f * u),
                size = Size(4f * u, 14f * u),
                cornerRadius = r
            )
        }
        isPlayPause && !isPause -> {
            val tri = Path().apply {
                moveTo(gx + 8f * u, gy + 5.14f * u)
                lineTo(gx + 8f * u, gy + 19.14f * u)
                lineTo(gx + 19f * u, gy + 12.14f * u)
                close()
            }
            drawPath(tri, color = glyphColor)
        }
        isPrev -> {
            val r = if (rounded) CornerRadius(u * 0.8f, u * 0.8f) else CornerRadius.Zero
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(gx + 6f * u, gy + 6f * u),
                size = Size(2f * u, 12f * u),
                cornerRadius = r
            )
            val tri = Path().apply {
                moveTo(gx + 9.5f * u, gy + 12f * u)
                lineTo(gx + 18f * u, gy + 18f * u)
                lineTo(gx + 18f * u, gy + 6f * u)
                close()
            }
            drawPath(tri, color = glyphColor)
        }
        else -> {
            val tri = Path().apply {
                moveTo(gx + 6f * u, gy + 18f * u)
                lineTo(gx + 14.5f * u, gy + 12f * u)
                lineTo(gx + 6f * u, gy + 6f * u)
                close()
            }
            drawPath(tri, color = glyphColor)
            val r = if (rounded) CornerRadius(u * 0.8f, u * 0.8f) else CornerRadius.Zero
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(gx + 16f * u, gy + 6f * u),
                size = Size(2f * u, 12f * u),
                cornerRadius = r
            )
        }
    }
}

@Composable
private fun SampleAlbumArt(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(Color(0xFF1B1910), Color(0xFFC5A30E), Color(0xFF2B2818))
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize(0.45f)) {
            drawCircle(color = Color.White.copy(alpha = 0.25f))
            drawCircle(color = Color.Black.copy(alpha = 0.4f), radius = size.minDimension * 0.18f)
        }
    }
}

private fun gradientBrushForStyle(
    style: GradientStyle,
    c1: Color,
    c2: Color,
    c3: Color = c2,
    bgPhase: Float = 0f
): Brush {
    return when (style) {
        GradientStyle.HORIZONTAL -> Brush.horizontalGradient(listOf(c1, c2))
        GradientStyle.VERTICAL -> Brush.verticalGradient(listOf(c1, c2))
        GradientStyle.DIAGONAL_REVERSE -> Brush.linearGradient(
            colors = listOf(c1, c2),
            start = Offset(0f, Float.POSITIVE_INFINITY),
            end = Offset(Float.POSITIVE_INFINITY, 0f)
        )
        GradientStyle.RADIAL_SPOTLIGHT -> Brush.radialGradient(
            colors = listOf(c1, c2),
            center = Offset(120f, 120f),
            radius = 520f
        )
        GradientStyle.THREE_STOP_AURORA -> Brush.linearGradient(listOf(c1, c2, c3))
        GradientStyle.CENTER_VIGNETTE -> Brush.radialGradient(listOf(c1, c2))
        GradientStyle.FLOWING -> {
            val dx = 320f * cos(bgPhase)
            val dy = 200f * sin(bgPhase)
            Brush.linearGradient(
                colors = listOf(c3, c1, c2),
                start = Offset(300f - dx, 180f - dy),
                end = Offset(300f + dx, 180f + dy)
            )
        }
        GradientStyle.GLASSY_BLUR,
        GradientStyle.GLASSY_GAUSSIAN,
        GradientStyle.GLASSY_WALLPAPER -> Brush.radialGradient(
            colors = listOf(c3.copy(alpha = 0.85f), c1.copy(alpha = 0.90f), c2),
            center = Offset(220f, 160f),
            radius = 600f
        )
        GradientStyle.DIAGONAL_CLASSIC -> Brush.linearGradient(listOf(c1, c2))
    }
}

@Composable
private fun BatteryOptimizationCard(
    isUnrestricted: Boolean,
    onRequestUnrestricted: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isUnrestricted) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isUnrestricted) "Unrestricted Battery Active" else "Allow Unrestricted Battery",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (isUnrestricted) {
                        "OS won't freeze live animations or album updates"
                    } else {
                        "Required on many phones so animations and new songs don't pause in the background"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(onClick = onRequestUnrestricted) {
                Text(if (isUnrestricted) "Settings" else "Allow")
            }
        }
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openBatteryOptimizationSettings(context: Context) {
    val directIntent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    )
    try {
        context.startActivity(directIntent)
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
        }
    }
}

private fun isNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        ?: return false
    val target = ComponentName(context, SpotifyNotificationService::class.java).flattenToString()
    return flat.split(":").any {
        it.equals(target, ignoreCase = true) || it.contains(context.packageName)
    }
}
