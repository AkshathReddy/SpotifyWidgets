package com.example.spotifywidgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = isNotificationListenerEnabled(context)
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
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

        Text(
            text = "Live Preview",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        WidgetLivePreview(settings = settings)

        // Display Mode (Square vs Left 1/3rd)
        SectionCard(title = "Album Display Layout") {
            WidgetDisplayMode.entries.forEach { mode ->
                val selected = settings.displayMode == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { applySettings(settings.copy(displayMode = mode)) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { applySettings(settings.copy(displayMode = mode)) }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = mode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Font Option (Google Sans vs Device Font)
        SectionCard(title = "Widget Font") {
            WidgetFont.entries.forEach { font ->
                val selected = settings.widgetFont == font
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { applySettings(settings.copy(widgetFont = font)) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { applySettings(settings.copy(widgetFont = font)) }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = font.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = font.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Corner Radius
        SectionCard(
            title = "Corner Radius",
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${settings.cornerRadiusDp.roundToInt()} dp",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (settings.cornerRadiusDp.roundToInt() != WidgetPrefs.DEFAULT_CORNER_RADIUS_DP.roundToInt()) {
                        TextButton(
                            onClick = {
                                applySettings(settings.copy(cornerRadiusDp = WidgetPrefs.DEFAULT_CORNER_RADIUS_DP))
                            }
                        ) {
                            Text("Reset")
                        }
                    }
                }
            }
        ) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Sharp (0 dp)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Pill (36 dp)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Button Size
        val buttonPct = (settings.buttonScale * 100f).roundToInt()
        SectionCard(
            title = "Button Size",
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (buttonPct == 100) "100% (Original)" else "$buttonPct%",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (buttonPct != 100) {
                        TextButton(
                            onClick = {
                                applySettings(settings.copy(buttonScale = WidgetPrefs.DEFAULT_BUTTON_SCALE))
                            }
                        ) {
                            Text("Reset")
                        }
                    }
                }
            }
        ) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Compact (65%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Original (100%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Large (115%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Button Design Options
        SectionCard(title = "Button Design") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ButtonStyle.entries.forEach { style ->
                    ButtonStyleOptionRow(
                        style = style,
                        selected = settings.buttonStyle == style,
                        onSelect = { applySettings(settings.copy(buttonStyle = style)) }
                    )
                }
            }
        }

        // Progress Bar + Animation Styles + Animation Speed
        SectionCard(title = "Playback Progress") {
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

            AnimatedVisibility(visible = settings.showProgressBar) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Text(
                        text = "Progress Animation Style",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    ProgressStyle.entries.forEach { pStyle ->
                        ProgressStyleOptionRow(
                            style = pStyle,
                            selected = settings.progressStyle == pStyle,
                            onSelect = { applySettings(settings.copy(progressStyle = pStyle)) }
                        )
                    }

                    AnimatedVisibility(visible = settings.progressStyle.isAnimated) {
                        Column(modifier = Modifier.padding(top = 6.dp)) {
                            HorizontalDivider(modifier = Modifier.padding(bottom = 10.dp))
                            val speedFormatted = String.format("%.2gx", settings.animationSpeed)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Animation Speed",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if ((settings.animationSpeed * 100).roundToInt() == 100) "1x (Normal)" else speedFormatted,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if ((settings.animationSpeed * 100).roundToInt() != 100) {
                                        TextButton(
                                            onClick = {
                                                applySettings(settings.copy(animationSpeed = WidgetPrefs.DEFAULT_ANIMATION_SPEED))
                                            }
                                        ) {
                                            Text("Reset")
                                        }
                                    }
                                }
                            }
                            Slider(
                                value = settings.animationSpeed,
                                onValueChange = { value ->
                                    val snapped = (value * 20f).roundToInt() / 20f
                                    applySettings(
                                        settings.copy(animationSpeed = snapped),
                                        pushToWidget = false
                                    )
                                },
                                onValueChangeFinished = { WidgetPrefs.notifyWidgetUpdated(context) },
                                valueRange = WidgetPrefs.MIN_ANIMATION_SPEED..WidgetPrefs.MAX_ANIMATION_SPEED
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Slow (0.25x)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Normal (1x)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Fast (2.5x)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Album-Themed Gradient Patterns
        SectionCard(title = "Album Gradient Pattern") {
            Text(
                text = "All patterns dynamically use colors extracted from the current album cover",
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
        }

        Spacer(modifier = Modifier.height(12.dp))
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
private fun SectionCard(
    title: String,
    trailingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (trailingContent != null) {
                    trailingContent()
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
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
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(gradientBrushForStyle(style, c1, c2, c3))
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

@Composable
private fun WidgetLivePreview(settings: WidgetSettings) {
    val radius = settings.cornerRadiusDp.dp
    val c1 = Color(settings.gradientStyle.previewColor1)
    val c2 = Color(settings.gradientStyle.previewColor2)
    val c3 = Color(settings.gradientStyle.previewColor3)
    val accentColor = Color(0xFFFFDE38)

    val durationMs = (1400f / settings.animationSpeed).roundToInt().coerceIn(350, 5600)
    val wavePhase = if (settings.showProgressBar && settings.progressStyle.isAnimated) {
        key(settings.animationSpeed) {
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

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(166.dp)
            .clip(RoundedCornerShape(radius))
            .background(gradientBrushForStyle(settings.gradientStyle, c1, c2, c3))
    ) {
        if (settings.displayMode == WidgetDisplayMode.LEFT_THIRD) {
            Row(modifier = Modifier.fillMaxSize()) {
                SampleAlbumArt(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(
                            RoundedCornerShape(
                                topStart = radius,
                                bottomStart = radius,
                                topEnd = 0.dp,
                                bottomEnd = 0.dp
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .weight(2f)
                        .fillMaxHeight()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    PreviewInfoAndControls(
                        settings = settings,
                        wavePhase = wavePhase,
                        accentColor = accentColor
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
                SampleAlbumArt(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(RoundedCornerShape(artRadius))
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    PreviewInfoAndControls(
                        settings = settings,
                        wavePhase = wavePhase,
                        accentColor = accentColor
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewInfoAndControls(
    settings: WidgetSettings,
    wavePhase: Float,
    accentColor: Color
) {
    val activeFont = if (settings.widgetFont == WidgetFont.GOOGLE_SANS) {
        GoogleSansFamily
    } else {
        FontFamily.Default
    }

    Text(
        text = "One Thing Right",
        color = Color.White,
        fontFamily = activeFont,
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    Text(
        text = "Marshmello, Kane Brown",
        color = Color(0xFFDDDDDD),
        fontFamily = activeFont,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )

    if (settings.showProgressBar) {
        Spacer(modifier = Modifier.height(8.dp))
        PreviewProgressCanvas(
            progressStyle = settings.progressStyle,
            wavePhase = wavePhase,
            accentColor = accentColor
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("1:41", color = Color(0xFFDDDDDD), fontFamily = activeFont, fontSize = 10.sp)
            Text("3:01", color = Color(0xFFDDDDDD), fontFamily = activeFont, fontSize = 10.sp)
        }
    }

    Spacer(modifier = Modifier.height(8.dp))
    val sideDp = (38f * settings.buttonScale).coerceIn(24f, 46f).dp
    val centerDp = (50f * settings.buttonScale).coerceIn(32f, 60f).dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(sideDp)) {
            drawPreviewButtonIcon(
                style = settings.buttonStyle,
                isPlayPause = false,
                isPause = false,
                isPrev = true,
                accentColor = accentColor,
                sizePx = size.minDimension
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Canvas(modifier = Modifier.size(centerDp)) {
            drawPreviewButtonIcon(
                style = settings.buttonStyle,
                isPlayPause = true,
                isPause = true,
                isPrev = false,
                accentColor = accentColor,
                sizePx = size.minDimension
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Canvas(modifier = Modifier.size(sideDp)) {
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
private fun PreviewProgressCanvas(
    progressStyle: ProgressStyle,
    wavePhase: Float,
    accentColor: Color
) {
    val fraction = 0.55f
    val trackColor = Color.White.copy(alpha = 0.28f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
    ) {
        val centerY = size.height / 2f
        when (progressStyle) {
            ProgressStyle.WAVY,
            ProgressStyle.DUAL_WAVE -> {
                val strokeW = 2.4.dp.toPx()
                val pad = strokeW
                val progressX = pad + (size.width - pad * 2f) * fraction
                drawLine(
                    color = trackColor,
                    start = Offset(progressX + strokeW * 1.4f, centerY),
                    end = Offset(size.width - pad, centerY),
                    strokeWidth = strokeW * 0.9f,
                    cap = StrokeCap.Round
                )
                val amplitude = 3.1.dp.toPx()
                val wavelength = 17.dp.toPx()
                val taperWidth = 4.5.dp.toPx()

                if (progressStyle == ProgressStyle.DUAL_WAVE) {
                    val path2 = Path()
                    var x2 = pad
                    var first2 = true
                    while (x2 <= progressX) {
                        val taper = ((progressX - x2) / taperWidth).coerceIn(0f, 1f)
                        val angle = ((x2 - pad) / wavelength) * (2.0 * PI) - wavePhase + PI * 0.65
                        val y = centerY + (amplitude * 0.78f * taper * sin(angle)).toFloat()
                        if (first2) {
                            path2.moveTo(x2, y)
                            first2 = false
                        } else {
                            path2.lineTo(x2, y)
                        }
                        x2 += 3f
                    }
                    path2.lineTo(progressX, centerY)
                    drawPath(
                        path = path2,
                        color = accentColor.copy(alpha = 0.43f),
                        style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                // +wavePhase scrolls crests smoothly right-to-left
                val path = Path()
                var x = pad
                var first = true
                while (x <= progressX) {
                    val taper = ((progressX - x) / taperWidth).coerceIn(0f, 1f)
                    val angle = ((x - pad) / wavelength) * (2.0 * PI) + wavePhase
                    val y = centerY + (amplitude * taper * sin(angle)).toFloat()
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += 3f
                }
                path.lineTo(progressX, centerY)
                drawPath(
                    path = path,
                    color = accentColor,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                val thumbW = 2.6.dp.toPx()
                val thumbH = 9.2.dp.toPx()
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
                val minH = 2.4.dp.toPx()
                val unplayedH = 3.0.dp.toPx()
                val exactHead = fraction * (barCount - 1)
                val activeIdx = floor(exactHead).toInt()
                val headFrac = exactHead - activeIdx

                for (i in 0 until barCount) {
                    val cx = (i + 0.5f) * slotW
                    val p1 = sin(wavePhase - i * 0.34)
                    val p2 = sin(2.0 * wavePhase + i * 0.21)
                    val p3 = cos(wavePhase + i * 0.52)
                    val smoothEnv = ((0.45 * p1 + 0.35 * p2 + 0.20 * p3 + 1.0) * 0.5)
                        .toFloat().coerceIn(0.08f, 1f)

                    val barH: Float
                    val barColor: Color
                    if (i <= activeIdx) {
                        val edgeTaper = if (i == activeIdx) (0.65f + 0.35f * headFrac) else 1f
                        barH = minH + (maxH - minH) * smoothEnv * edgeTaper
                        barColor = accentColor
                    } else {
                        val quiet = 0.72f + 0.28f * sin(i * 0.75).toFloat()
                        barH = unplayedH * quiet
                        barColor = trackColor
                    }
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(cx - barW / 2f, centerY - barH / 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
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
                val sweep = (wavePhase / (2f * PI.toFloat())).coerceIn(0f, 1f)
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

    var scaleInside = 1f
    var glyphColor = accentColor

    when (style) {
        ButtonStyle.SOLID -> scaleInside = 1f
        ButtonStyle.SPOTIFY_CIRCLE -> {
            if (isPlayPause) {
                drawCircle(color = accentColor, radius = sizePx * 0.46f)
                glyphColor = contrastColor
                scaleInside = 0.68f
            } else {
                scaleInside = 0.92f
            }
        }
        ButtonStyle.GLASS_PILL -> {
            drawCircle(
                color = accentColor.copy(alpha = if (isPlayPause) 0.23f else 0.14f),
                radius = sizePx * 0.46f
            )
            scaleInside = if (isPlayPause) 0.68f else 0.72f
        }
        ButtonStyle.OUTLINED_RING -> {
            if (isPlayPause) {
                drawCircle(
                    color = accentColor,
                    radius = sizePx * 0.44f,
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
    val u = (sizePx * scaleInside) / 24f

    when {
        isPlayPause && isPause -> {
            val r = if (rounded) CornerRadius(u, u) else CornerRadius.Zero
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(offset + 6f * u, offset + 5f * u),
                size = Size(4f * u, 14f * u),
                cornerRadius = r
            )
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(offset + 14f * u, offset + 5f * u),
                size = Size(4f * u, 14f * u),
                cornerRadius = r
            )
        }
        isPrev -> {
            val r = if (rounded) CornerRadius(u * 0.8f, u * 0.8f) else CornerRadius.Zero
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(offset + 6f * u, offset + 6f * u),
                size = Size(2f * u, 12f * u),
                cornerRadius = r
            )
            val tri = Path().apply {
                moveTo(offset + 9.5f * u, offset + 12f * u)
                lineTo(offset + 18f * u, offset + 18f * u)
                lineTo(offset + 18f * u, offset + 6f * u)
                close()
            }
            drawPath(tri, color = glyphColor)
        }
        else -> {
            val tri = Path().apply {
                moveTo(offset + 6f * u, offset + 18f * u)
                lineTo(offset + 14.5f * u, offset + 12f * u)
                lineTo(offset + 6f * u, offset + 6f * u)
                close()
            }
            drawPath(tri, color = glyphColor)
            val r = if (rounded) CornerRadius(u * 0.8f, u * 0.8f) else CornerRadius.Zero
            drawRoundRect(
                color = glyphColor,
                topLeft = Offset(offset + 16f * u, offset + 6f * u),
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
    c3: Color = c2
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
        GradientStyle.DIAGONAL_CLASSIC -> Brush.linearGradient(listOf(c1, c2))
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
