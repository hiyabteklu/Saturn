package com.saturn.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import com.saturn.player.ui.theme.Motion
import com.saturn.player.ui.theme.SaturnTheme

/**
 * iOS-like crisp press interaction:
 * - Zero Material ripple
 * - Spring scale & gentle alpha press (0.96 / 0.88 normal, 0.92 / 0.94 big card)
 * - Soft 12% white highlight clipped to [shape] (80 ms in, 160 ms out)
 * - Fires [onClick] immediately on release with optional light haptic
 */
fun Modifier.saturnClickable(
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    bigCard: Boolean = false,
    haptic: Boolean = false,
    role: Role? = null,
    onClickLabel: String? = null,
    onClick: () -> Unit
): Modifier = composed {
    val reduceMotion = SaturnTheme.reduceMotion
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val targetScale = if (pressed && !reduceMotion) (if (bigCard) 0.96f else 0.94f) else 1f
    val targetAlpha = if (pressed) (if (bigCard) 0.94f else 0.88f) else 1f
    val targetOverlay = if (pressed) 0.12f else 0f

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (reduceMotion) tween(0) else if (pressed) Motion.PressSpring else Motion.ReleaseSpring,
        label = "saturn_press_scale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(if (reduceMotion) 0 else if (pressed) Motion.PRESS_IN_MS else Motion.PRESS_OUT_MS),
        label = "saturn_press_alpha"
    )
    val overlayAlpha by animateFloatAsState(
        targetValue = targetOverlay,
        animationSpec = tween(if (reduceMotion) 0 else if (pressed) Motion.PRESS_IN_MS else Motion.PRESS_OUT_MS),
        label = "saturn_press_overlay"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = pressAlpha
        }
        .drawWithContent {
            drawContent()
            if (overlayAlpha > 0.002f) {
                val color = Color.White.copy(alpha = overlayAlpha)
                when (val outline = shape.createOutline(size, layoutDirection, this)) {
                    is Outline.Rectangle -> drawRect(color = color)
                    is Outline.Rounded -> drawRoundRect(
                        color = color,
                        topLeft = androidx.compose.ui.geometry.Offset(outline.roundRect.left, outline.roundRect.top),
                        size = androidx.compose.ui.geometry.Size(outline.roundRect.width, outline.roundRect.height),
                        cornerRadius = CornerRadius(
                            outline.roundRect.topLeftCornerRadius.x,
                            outline.roundRect.topLeftCornerRadius.y
                        )
                    )
                    is Outline.Generic -> drawOutline(outline = outline, color = color)
                }
            }
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = {
                if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
        )
}

/** Combined tap + long-press variant with identical ripple-free spring press feel. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.saturnCombinedClickable(
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    bigCard: Boolean = false,
    haptic: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val reduceMotion = SaturnTheme.reduceMotion
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val targetScale = if (pressed && !reduceMotion) (if (bigCard) 0.96f else 0.94f) else 1f
    val targetAlpha = if (pressed) (if (bigCard) 0.94f else 0.88f) else 1f
    val targetOverlay = if (pressed) 0.12f else 0f

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (reduceMotion) tween(0) else if (pressed) Motion.PressSpring else Motion.ReleaseSpring,
        label = "saturn_cpress_scale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(if (reduceMotion) 0 else if (pressed) Motion.PRESS_IN_MS else Motion.PRESS_OUT_MS),
        label = "saturn_cpress_alpha"
    )
    val overlayAlpha by animateFloatAsState(
        targetValue = targetOverlay,
        animationSpec = tween(if (reduceMotion) 0 else if (pressed) Motion.PRESS_IN_MS else Motion.PRESS_OUT_MS),
        label = "saturn_cpress_overlay"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = pressAlpha
        }
        .drawWithContent {
            drawContent()
            if (overlayAlpha > 0.002f) {
                val color = Color.White.copy(alpha = overlayAlpha)
                when (val outline = shape.createOutline(size, layoutDirection, this)) {
                    is Outline.Rectangle -> drawRect(color = color)
                    is Outline.Rounded -> drawRoundRect(
                        color = color,
                        topLeft = androidx.compose.ui.geometry.Offset(outline.roundRect.left, outline.roundRect.top),
                        size = androidx.compose.ui.geometry.Size(outline.roundRect.width, outline.roundRect.height),
                        cornerRadius = CornerRadius(
                            outline.roundRect.topLeftCornerRadius.x,
                            outline.roundRect.topLeftCornerRadius.y
                        )
                    )
                    is Outline.Generic -> drawOutline(outline = outline, color = color)
                }
            }
        }
        .combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            onLongClick = onLongClick?.let { cb ->
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    cb()
                }
            }
        )
}
