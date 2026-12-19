package com.saturn.player.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

/**
 * Shared motion tokens for Batch U (iOS-like press, crisp fast transitions, no overshoot on chrome).
 */
object Motion {
    val StandardEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    const val PRESS_IN_MS = 80
    const val PRESS_OUT_MS = 160
    const val NAV_TINT_MS = 160
    const val ENTER_MS = 220
    const val EXIT_MS = 160
    const val GUARD_FADE_MS = 200
    const val TOAST_MS = 3_000L

    val PressSpring = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = 1400f
    )

    val ReleaseSpring = spring<Float>(
        dampingRatio = 0.75f,
        stiffness = 900f
    )

    val PopSpring = spring<Float>(
        dampingRatio = 0.52f,
        stiffness = 750f
    )

    val NoOvershootDp = spring<Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 620f
    )

    val NoOvershootFloat = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 620f
    )

    val SwitchSpring = spring<Dp>(
        dampingRatio = 0.85f,
        stiffness = 950f
    )

    val SlideInSpec = tween<IntOffset>(
        durationMillis = ENTER_MS,
        easing = FastOutSlowInEasing
    )

    val SlideOutSpec = tween<IntOffset>(
        durationMillis = EXIT_MS,
        easing = FastOutSlowInEasing
    )

    val FadeInSpec = tween<Float>(
        durationMillis = ENTER_MS,
        easing = StandardEasing
    )

    val FadeOutSpec = tween<Float>(
        durationMillis = EXIT_MS,
        easing = FastOutSlowInEasing
    )
}
