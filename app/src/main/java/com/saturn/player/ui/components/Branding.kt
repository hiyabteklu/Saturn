package com.saturn.player.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saturn.player.R
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import com.saturn.player.ui.theme.SaturnType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Single reusable Saturn brand mark composable (docs/NAV_UI_SPLASH.md §1.4).
 * Uses `R.drawable.saturn_planet` (nodpi PNG when provided in repo root, vector fallback otherwise).
 */
@Composable
fun SaturnMark(
    size: Dp,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    tiltOffsetDeg: Float = 0f,
    bassPulse: Float = 0f,
    contentDescription: String? = "Saturn"
) {
    val reduceMotion = SaturnTheme.reduceMotion
    val animate = animated && !reduceMotion

    val swayDeg: Float
    val driftPx: Float
    if (animate) {
        val inf = rememberInfiniteTransition(label = "saturn_mark")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "saturn_mark_phase"
        )
        swayDeg = sin(p) * 1.5f
        driftPx = sin(p * 1.2f) * 3f
    } else {
        swayDeg = 0f
        driftPx = 0f
    }

    val pulseScale = if (!reduceMotion) 1f + bassPulse.coerceIn(0f, 1f) * 0.03f else 1f

    Image(
        painter = painterResource(id = R.drawable.saturn_planet),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .width(size)
            .aspectRatio(1400f / 627f)
            .graphicsLayer {
                rotationZ = swayDeg + tiltOffsetDeg
                translationY = driftPx
                scaleX = pulseScale
                scaleY = pulseScale
            }
    )
}

/** Three tiny silver dots orbiting a thin tilted ellipse (docs/NAV_UI_SPLASH.md §5). */
@Composable
fun OrbitLoader(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    val palette = SaturnTheme.palette
    val reduceMotion = SaturnTheme.reduceMotion
    val angle = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "orbit_loader")
        val a by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbit_angle"
        )
        a
    } else {
        0.5f
    }

    Canvas(modifier = modifier.size(width = size, height = size * 0.45f)) {
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val rx = this.size.width * 0.44f
        val ry = this.size.height * 0.34f

        rotate(degrees = -14f, pivot = Offset(cx, cy)) {
            drawOval(
                color = palette.outline.copy(alpha = 0.7f),
                topLeft = Offset(cx - rx, cy - ry),
                size = androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f),
                style = Stroke(width = 1.dp.toPx())
            )
            for (i in 0 until 3) {
                val theta = angle + i * (2.0 * PI / 3.0).toFloat()
                val x = cx + rx * cos(theta)
                val y = cy + ry * sin(theta)
                val depth = 0.45f + 0.55f * ((sin(theta) + 1f) * 0.5f)
                drawCircle(
                    color = palette.textPrimary.copy(alpha = depth),
                    radius = (1.6f + depth * 1.1f).dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }
    }
}

/** Deterministic navy/silver cover fallback derived from track ID (docs/NAV_UI_SPLASH.md §5). */
@Composable
fun TrackCoverFallback(
    trackId: Long,
    title: String,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier
) {
    val seed = remember(trackId) { abs(trackId xor (trackId ushr 16)).toInt() }
    val topTone = remember(seed) {
        when (seed % 4) {
            0 -> Color(0xFF162A56)
            1 -> Color(0xFF102247)
            2 -> Color(0xFF1D2F52)
            else -> Color(0xFF0E1D3C)
        }
    }
    val bottomTone = remember(seed) {
        when ((seed / 4) % 3) {
            0 -> SaturnTokens.Abyss
            1 -> SaturnTokens.Navy900
            else -> Color(0xFF071124)
        }
    }
    val initial = remember(title) {
        title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "S"
    }
    val tiltDeg = remember(seed) { -18f - (seed % 10) }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(listOf(topTone, bottomTone))),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension
            rotate(degrees = tiltDeg, pivot = Offset(this.size.width * 0.5f, this.size.height * 0.5f)) {
                drawArc(
                    color = SaturnTokens.Silver200.copy(alpha = 0.22f),
                    startAngle = 15f,
                    sweepAngle = 210f,
                    useCenter = false,
                    topLeft = Offset(-r * 0.14f, r * 0.34f),
                    size = androidx.compose.ui.geometry.Size(r * 1.28f, r * 0.32f),
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SaturnTokens.Silver100.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(r * 0.32f, r * 0.28f),
                    radius = r * 0.55f
                ),
                radius = r * 0.55f,
                center = Offset(r * 0.32f, r * 0.28f)
            )
        }
        if (size >= 36.dp) {
            Text(
                text = initial,
                fontSize = (size.value * 0.36f).sp,
                fontWeight = FontWeight.Light,
                color = SaturnTokens.Silver200.copy(alpha = 0.85f)
            )
        }
    }
}

/** Empty state block with small Saturn mark and caption (docs/NAV_UI_SPLASH.md §5). */
@Composable
fun SaturnEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    val palette = SaturnTheme.palette
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SaturnMark(size = 112.dp, animated = true, contentDescription = null)
        Spacer(Modifier.height(14.dp))
        Text(
            text = message,
            style = SaturnType.Body,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            action()
        }
    }
}

/** Convenience timing helper for splash/transition curves. */
val SaturnEase = FastOutSlowInEasing
