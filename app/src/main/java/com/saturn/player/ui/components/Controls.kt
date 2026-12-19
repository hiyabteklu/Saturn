package com.saturn.player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import com.saturn.player.ui.theme.SaturnType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Brushed-silver rotary hi-fi knob (docs/DESIGN.md §6):
 * 72 dp outer sweep ring with radial hairlines, navy glass disc, 270 deg track,
 * vertical drag + double-tap reset, center-detent & end haptic ticks, spring 220 ms no overshoot.
 */
@Composable
fun RotaryKnob(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    defaultValue: Float = valueRange.start,
    valueText: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    enabled: Boolean = true,
    centerDetent: Boolean = false
) {
    val palette = SaturnTheme.palette
    val haptics = LocalHapticFeedback.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val targetNorm = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val animNorm by animateFloatAsState(
        targetValue = targetNorm,
        animationSpec = if (SaturnTheme.reduceMotion) tween(0) else spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "knob_norm"
    )
    val currentVal by androidx.compose.runtime.rememberUpdatedState(value)
    val currentOnChange by androidx.compose.runtime.rememberUpdatedState(onValueChange)
    var fineMode by remember { mutableStateOf(false) }
    var lastDetentBucket by remember { mutableFloatStateOf(targetNorm) }

    Column(
        modifier = modifier.semantics { contentDescription = "$label, $valueText" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label.uppercase(),
            style = SaturnType.LabelCaps,
            color = if (enabled) palette.textTertiary else palette.textDisabled,
            maxLines = 1
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .size(size)
                .pointerInput(enabled, valueRange, defaultValue) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onDoubleTap = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnChange(defaultValue.coerceIn(valueRange))
                        },
                        onLongPress = {
                            fineMode = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    )
                }
                .pointerInput(enabled, valueRange) {
                    if (!enabled) return@pointerInput
                    var dragNorm = ((currentVal - valueRange.start) / span).coerceIn(0f, 1f)
                    detectDragGestures(
                        onDragStart = { dragNorm = ((currentVal - valueRange.start) / span).coerceIn(0f, 1f) },
                        onDragEnd = { fineMode = false },
                        onDragCancel = { fineMode = false },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val sens = if (fineMode) 0.0007f else 0.0045f
                            dragNorm = (dragNorm - dragAmount.y * sens).coerceIn(0f, 1f)
                            val snapped = if (centerDetent && abs(dragNorm - 0.5f) < 0.025f) 0.5f else dragNorm
                            val crossedCenter = centerDetent && (lastDetentBucket != 0.5f && snapped == 0.5f)
                            val hitEnd = (lastDetentBucket > 0.01f && snapped <= 0.001f) ||
                                (lastDetentBucket < 0.99f && snapped >= 0.999f)
                            if (crossedCenter || hitEnd) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            lastDetentBucket = snapped
                            currentOnChange((valueRange.start + snapped * span).coerceIn(valueRange))
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(size)) {
                val radius = this.size.minDimension * 0.5f
                val center = Offset(radius, radius)
                val arcStroke = 3.dp.toPx()
                val arcInset = arcStroke * 0.7f
                val arcSize = Size(this.size.width - arcInset * 2f, this.size.height - arcInset * 2f)

                // Outer 270 deg track
                drawArc(
                    color = palette.outline.copy(alpha = 0.75f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(arcInset, arcInset),
                    size = arcSize,
                    style = Stroke(width = arcStroke, cap = StrokeCap.Round)
                )
                // Active silver arc
                if (animNorm > 0.002f) {
                    drawArc(
                        color = if (enabled) palette.textPrimary else palette.textDisabled,
                        startAngle = 135f,
                        sweepAngle = 270f * animNorm,
                        useCenter = false,
                        topLeft = Offset(arcInset, arcInset),
                        size = arcSize,
                        style = Stroke(width = arcStroke, cap = StrokeCap.Round)
                    )
                }

                // Brushed silver ring
                val ringR = radius * 0.76f
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            SaturnTokens.Silver400,
                            SaturnTokens.Silver100,
                            SaturnTokens.Silver400,
                            SaturnTokens.Silver300,
                            SaturnTokens.Silver400
                        ),
                        center = center
                    ),
                    radius = ringR,
                    center = center,
                    alpha = if (enabled) 0.92f else 0.35f
                )

                // Fine radial brushed hairlines
                for (i in 0 until 24) {
                    val a = i * (2.0 * PI / 24.0)
                    val x0 = center.x + (ringR * 0.74f) * cos(a).toFloat()
                    val y0 = center.y + (ringR * 0.74f) * sin(a).toFloat()
                    val x1 = center.x + ringR * cos(a).toFloat()
                    val y1 = center.y + ringR * sin(a).toFloat()
                    drawLine(
                        color = Color.White.copy(alpha = if (enabled) 0.14f else 0.06f),
                        start = Offset(x0, y0),
                        end = Offset(x1, y1),
                        strokeWidth = 0.7.dp.toPx()
                    )
                }

                // Navy glass center disc
                val discR = radius * 0.62f
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(palette.surfaceRaised, palette.base),
                        startY = center.y - discR,
                        endY = center.y + discR
                    ),
                    radius = discR,
                    center = center
                )
                drawCircle(
                    color = palette.strokeStart,
                    radius = discR,
                    center = center,
                    style = Stroke(width = 0.8.dp.toPx())
                )

                // Small white indicator dot along knob rim
                val dotAngleRad = (135.0 + 270.0 * animNorm) * (PI / 180.0)
                val dotR = ringR * 0.60f
                val dotPos = Offset(
                    x = center.x + dotR * cos(dotAngleRad).toFloat(),
                    y = center.y + dotR * sin(dotAngleRad).toFloat()
                )
                drawCircle(
                    color = if (enabled) palette.textPrimary else palette.textDisabled,
                    radius = 2.6.dp.toPx(),
                    center = dotPos
                )
            }
            Text(
                text = if (fineMode) "FINE" else valueText,
                style = SaturnType.NumeralSmall,
                color = if (enabled) palette.textPrimary else palette.textDisabled,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

/** Custom 44x26 dp glass pill switch with sliding silver thumb and ice-white active glow. */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Toggle"
) {
    val palette = SaturnTheme.palette
    val haptics = LocalHapticFeedback.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 3.dp,
        animationSpec = if (SaturnTheme.reduceMotion) tween(0) else tween(180),
        label = "switch_thumb"
    )
    val trackTint by animateColorAsState(
        targetValue = if (checked) palette.glow.copy(alpha = 0.28f) else palette.glassBottom,
        animationSpec = tween(180),
        label = "switch_track"
    )

    Box(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
            .glass(cornerRadius = 13.dp, selected = checked, glowActive = checked)
            .background(trackTint, RoundedCornerShape(13.dp))
            .semantics {
                role = Role.Switch
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = if (checked) {
                            listOf(SaturnTokens.Silver100, SaturnTokens.Silver200)
                        } else {
                            listOf(SaturnTokens.Silver300, SaturnTokens.Silver400)
                        }
                    )
                )
        )
    }
}

/**
 * Custom 3 dp glass slider with 14 dp silver disc thumb and optional floating glass tooltip bubble
 * shown while dragging (ideal for seek & gain controls).
 */
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    bubbleText: ((Float) -> String)? = null,
    contentDescription: String = "Slider"
) {
    val palette = SaturnTheme.palette
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val norm = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    var dragging by remember { mutableStateOf(false) }

    Column(modifier = modifier.semantics { this.contentDescription = contentDescription }) {
        if (dragging && bubbleText != null) {
            Box(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .glass(cornerRadius = 10.dp, selected = true)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = bubbleText(value),
                    style = SaturnType.NumeralSmall,
                    color = palette.textPrimary
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(valueRange) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + frac * span)
                        onValueChangeFinished?.invoke()
                    }
                }
                .pointerInput(valueRange) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            onValueChangeFinished?.invoke()
                        },
                        onDragCancel = { dragging = false },
                        onDrag = { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            onValueChange(valueRange.start + frac * span)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(28.dp)) {
                val trackY = size.height * 0.5f
                val trackH = 3.dp.toPx()
                val thumbX = size.width * norm

                // Track background
                drawLine(
                    color = palette.outline,
                    start = Offset(0f, trackY),
                    end = Offset(size.width, trackY),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )
                // Played silver portion
                drawLine(
                    color = palette.textTitle,
                    start = Offset(0f, trackY),
                    end = Offset(thumbX, trackY),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )
                // Glow while dragging
                if (dragging) {
                    drawCircle(
                        color = palette.glow.copy(alpha = 0.35f),
                        radius = 12.dp.toPx(),
                        center = Offset(thumbX, trackY)
                    )
                }
                // 14 dp silver thumb disc
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(SaturnTokens.Silver100, SaturnTokens.Silver300),
                        startY = trackY - 7.dp.toPx(),
                        endY = trackY + 7.dp.toPx()
                    ),
                    radius = 7.dp.toPx(),
                    center = Offset(thumbX, trackY)
                )
            }
        }
    }
}

/** 72 dp circular glass Play/Pause button + 48 dp ghost glass prev/next buttons (scale 0.96 press). */
@Composable
fun TransportButtons(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    playButtonSize: Dp = 72.dp,
    sideButtonSize: Dp = 48.dp
) {
    val palette = SaturnTheme.palette

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassIconButton(
            size = sideButtonSize,
            onClick = onPrevious,
            contentDescription = "Previous track"
        ) {
            Icon(
                imageVector = SaturnIcons.Previous,
                contentDescription = null,
                tint = palette.textTitle,
                modifier = Modifier.size(sideButtonSize * 0.46f)
            )
        }

        val playInteraction = remember { MutableInteractionSource() }
        val pressed by playInteraction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.96f else 1f,
            animationSpec = tween(120),
            label = "play_scale"
        )
        Box(
            modifier = Modifier
                .size(playButtonSize)
                .scale(scale)
                .glass(
                    cornerRadius = playButtonSize * 0.5f,
                    selected = pressed || isPlaying,
                    glowActive = isPlaying
                )
                .clickable(
                    interactionSource = playInteraction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = if (isPlaying) "Pause" else "Play",
                    onClick = onPlayPause
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) SaturnIcons.Pause else SaturnIcons.Play,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = palette.textPrimary,
                modifier = Modifier.size(playButtonSize * 0.40f)
            )
        }

        GlassIconButton(
            size = sideButtonSize,
            onClick = onNext,
            contentDescription = "Next track"
        ) {
            Icon(
                imageVector = SaturnIcons.Next,
                contentDescription = null,
                tint = palette.textTitle,
                modifier = Modifier.size(sideButtonSize * 0.46f)
            )
        }
    }
}

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    active: Boolean = false,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(120),
        label = "icon_btn_scale"
    )
    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .glass(cornerRadius = size * 0.5f, selected = pressed || active, glowActive = active)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun GlassChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingContent: (@Composable () -> Unit)? = null
) {
    val palette = SaturnTheme.palette
    Row(
        modifier = modifier
            .glass(
                cornerRadius = SaturnShape.ChipRadius,
                selected = selected,
                glowActive = selected
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        leadingContent?.invoke()
        Text(
            text = text,
            style = SaturnType.Caption,
            color = if (selected) palette.textPrimary else palette.textSecondary,
            maxLines = 1
        )
    }
}
