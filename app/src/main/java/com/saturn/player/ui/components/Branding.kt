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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.StrokeCap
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
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-vector Compose Canvas Saturn hero centerpiece (Batch U7):
 * - Warm cream / gold / amber planet bands with limb darkening, terminator shadow & specular highlight
 * - 4 concentric tilted (~20 deg) elliptical rings drawn in 2 passes (back half behind planet, front half in front)
 * - Soft planet shadow cast across the back ring arc & subtle brand-blue outer glow
 * - Smooth 28 s full rotation when playing, energy boost up to +25%, ease-out pause over ~600 ms keeping angle
 * - Uses drawWithCache for static brushes/geometry; static when Reduce Motion is active or [staticOnly] = true
 */
@Composable
fun SaturnHero(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    energy: () -> Float = { 0f },
    staticOnly: Boolean = false
) {
    val reduceMotion = SaturnTheme.reduceMotion
    val animate = !reduceMotion && !staticOnly

    // Angle in degrees & band drift phase (0..1); read strictly inside Draw scope (no recomposition!)
    val spinAngle = remember { mutableFloatStateOf(-18f) }
    val bandDrift = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animate, isPlaying) {
        if (!animate) return@LaunchedEffect
        val baseDegPerSec = 360f / 28f
        var velDegPerSec = if (isPlaying) baseDegPerSec else spinAngle.floatValue.let { 0f }
        var lastNs = 0L
        var smoothEnergy = 0f

        while (true) {
            val frameNs = withFrameNanos { it }
            if (lastNs == 0L) {
                lastNs = frameNs
                continue
            }
            val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNs = frameNs

            val rawE = energy().coerceIn(0f, 1f)
            smoothEnergy += (rawE - smoothEnergy) * (dt * 6f).coerceIn(0f, 1f)

            val targetVel = if (isPlaying) baseDegPerSec * (1f + smoothEnergy * 0.25f) else 0f
            // Ease in/out smoothly (~600 ms time constant)
            val rate = if (isPlaying) 4.0f else 5.2f
            velDegPerSec += (targetVel - velDegPerSec) * (dt * rate).coerceIn(0f, 1f)

            if (!isPlaying && velDegPerSec < 0.08f) {
                break
            }

            spinAngle.floatValue = (spinAngle.floatValue + velDegPerSec * dt) % 360f
            bandDrift.floatValue = (bandDrift.floatValue + (velDegPerSec / 360f) * dt * 1.45f) % 1f
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1.42f)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.5f
                val planetR = min(w * 0.29f, h * 0.39f)

                val glowBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF4A78D0).copy(alpha = 0.26f),
                        Color(0xFF284D96).copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = planetR * 2.1f
                )

                val sphereBase = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFF6E7C8),
                        Color(0xFFDAB67E),
                        Color(0xFF9F7A4D),
                        Color(0xFF4D3B2B)
                    ),
                    center = Offset(cx - planetR * 0.28f, cy - planetR * 0.30f),
                    radius = planetR * 1.38f
                )

                val limbShade = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        Color(0xFF0A1429).copy(alpha = 0.36f),
                        Color(0xFF050B18).copy(alpha = 0.72f)
                    ),
                    center = Offset(cx - planetR * 0.16f, cy - planetR * 0.18f),
                    radius = planetR * 1.06f
                )

                val terminatorBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF081226).copy(alpha = 0.14f),
                        Color(0xFF050B18).copy(alpha = 0.62f)
                    ),
                    start = Offset(cx - planetR * 0.65f, cy - planetR * 0.45f),
                    end = Offset(cx + planetR * 0.95f, cy + planetR * 0.55f)
                )

                val specBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFF8E8).copy(alpha = 0.34f),
                        Color.Transparent
                    ),
                    center = Offset(cx - planetR * 0.34f, cy - planetR * 0.36f),
                    radius = planetR * 0.58f
                )

                val spherePath = Path().apply {
                    addOval(
                        androidx.compose.ui.geometry.Rect(
                            left = cx - planetR,
                            top = cy - planetR,
                            right = cx + planetR,
                            bottom = cy + planetR
                        )
                    )
                }

                // 6 warm cream/gold/amber latitude bands (yOffsetFrac, thicknessFrac, color, alpha)
                data class Band(val yFrac: Float, val hFrac: Float, val color: Color, val alpha: Float)
                val bands = listOf(
                    Band(-0.72f, 0.14f, Color(0xFFB58C59), 0.38f),
                    Band(-0.46f, 0.18f, Color(0xFFF3E2BF), 0.44f),
                    Band(-0.20f, 0.14f, Color(0xFFC99B62), 0.42f),
                    Band(0.06f, 0.22f, Color(0xFFF5E6C8), 0.38f),
                    Band(0.36f, 0.16f, Color(0xFFAD824F), 0.45f),
                    Band(0.62f, 0.16f, Color(0xFF7B5C3B), 0.48f)
                )

                // 4 concentric ring specs (rxMult, ryMult, strokeMult, color, alpha)
                data class RingSpec(val rxM: Float, val ryM: Float, val wM: Float, val color: Color, val alpha: Float)
                val rings = listOf(
                    RingSpec(1.36f, 0.34f, 0.085f, Color(0xFFA9977C), 0.32f),
                    RingSpec(1.56f, 0.40f, 0.145f, Color(0xFFE7D4B1), 0.72f),
                    RingSpec(1.78f, 0.46f, 0.095f, Color(0xFFC7B293), 0.56f),
                    RingSpec(1.96f, 0.51f, 0.048f, Color(0xFFDCE4F4), 0.36f)
                )

                val tiltDeg = -19.5f

                onDrawBehind {
                    val angleDeg = spinAngle.floatValue
                    val subtleTilt = tiltDeg + sin(angleDeg * (PI / 180.0)).toFloat() * 1.8f
                    val driftPx = (bandDrift.floatValue - 0.5f) * planetR * 0.26f
                    val ringGlowAlpha = if (isPlaying && !staticOnly) 0.18f + energy().coerceIn(0f, 1f) * 0.16f else 0.12f

                    // Ambient brand-blue halo
                    drawCircle(brush = glowBrush, radius = planetR * 2.1f, center = Offset(cx, cy))

                    // PASS 1: Back halves of the 4 tilted elliptical rings (180..360 deg)
                    rotate(degrees = subtleTilt, pivot = Offset(cx, cy)) {
                        rings.forEach { ring ->
                            val rx = planetR * ring.rxM
                            val ry = planetR * ring.ryM
                            val sw = planetR * ring.wM
                            drawArc(
                                color = ring.color.copy(alpha = ring.alpha * 0.85f),
                                startAngle = 180f,
                                sweepAngle = 180f,
                                useCenter = false,
                                topLeft = Offset(cx - rx, cy - ry),
                                size = Size(rx * 2f, ry * 2f),
                                style = Stroke(width = sw)
                            )
                        }
                        // Soft planet shadow cast on the upper-right back ring arc
                        drawArc(
                            color = Color(0xFF040916).copy(alpha = 0.52f),
                            startAngle = 248f,
                            sweepAngle = 56f,
                            useCenter = false,
                            topLeft = Offset(cx - planetR * 1.98f, cy - planetR * 0.52f),
                            size = Size(planetR * 3.96f, planetR * 1.04f),
                            style = Stroke(width = planetR * 0.62f)
                        )
                    }

                    // PLANET BODY
                    clipPath(spherePath) {
                        drawCircle(brush = sphereBase, radius = planetR, center = Offset(cx, cy))

                        // Rotating latitude bands tilted softly with the planet
                        rotate(degrees = subtleTilt * 0.45f, pivot = Offset(cx, cy)) {
                            bands.forEachIndexed { idx, band ->
                                val by = cy + planetR * band.yFrac
                                val bh = planetR * band.hFrac
                                val wave = sin((angleDeg + idx * 55f) * (PI / 180.0)).toFloat() * planetR * 0.04f
                                drawRect(
                                    color = band.color.copy(alpha = band.alpha),
                                    topLeft = Offset(cx - planetR * 1.4f + driftPx * 0.35f, by - bh * 0.5f + wave),
                                    size = Size(planetR * 2.8f, bh)
                                )
                            }
                        }

                        // Subtle ring shadow band across planet equator
                        rotate(degrees = subtleTilt, pivot = Offset(cx, cy)) {
                            drawArc(
                                color = Color(0xFF0A1426).copy(alpha = 0.24f),
                                startAngle = 0f,
                                sweepAngle = 180f,
                                useCenter = false,
                                topLeft = Offset(cx - planetR * 1.25f, cy - planetR * 0.24f),
                                size = Size(planetR * 2.5f, planetR * 0.48f),
                                style = Stroke(width = planetR * 0.14f)
                            )
                        }

                        drawCircle(brush = terminatorBrush, radius = planetR, center = Offset(cx, cy))
                        drawCircle(brush = limbShade, radius = planetR, center = Offset(cx, cy))
                        drawCircle(brush = specBrush, radius = planetR * 0.58f, center = Offset(cx - planetR * 0.34f, cy - planetR * 0.36f))
                    }

                    // Crisp silver rim arc along sunlit edge
                    drawArc(
                        color = Color(0xFFFFF4DC).copy(alpha = 0.28f),
                        startAngle = 175f,
                        sweepAngle = 105f,
                        useCenter = false,
                        topLeft = Offset(cx - planetR, cy - planetR),
                        size = Size(planetR * 2f, planetR * 2f),
                        style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // PASS 2: Front halves of the 4 tilted elliptical rings (0..180 deg)
                    rotate(degrees = subtleTilt, pivot = Offset(cx, cy)) {
                        rings.forEachIndexed { idx, ring ->
                            val rx = planetR * ring.rxM
                            val ry = planetR * ring.ryM
                            val sw = planetR * ring.wM
                            drawArc(
                                color = ring.color.copy(alpha = ring.alpha),
                                startAngle = 0f,
                                sweepAngle = 180f,
                                useCenter = false,
                                topLeft = Offset(cx - rx, cy - ry),
                                size = Size(rx * 2f, ry * 2f),
                                style = Stroke(width = sw)
                            )
                            if (idx == 1) {
                                // Subtle ice-silver sheen sweeping across main front ring
                                val sheenStart = 20f + (sin(angleDeg * (PI / 180.0)).toFloat() * 28f)
                                drawArc(
                                    color = Color(0xFFFFFBF0).copy(alpha = ringGlowAlpha),
                                    startAngle = sheenStart,
                                    sweepAngle = 46f,
                                    useCenter = false,
                                    topLeft = Offset(cx - rx, cy - ry),
                                    size = Size(rx * 2f, ry * 2f),
                                    style = Stroke(width = sw * 0.45f, cap = StrokeCap.Round)
                                )
                            }
                        }
                    }
                }
            }
    )
}

/**
 * Compact Saturn brand mark composable (used in drawer, empty states, dialogs).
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

/** Three tiny silver dots orbiting a thin tilted ellipse. */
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
                size = Size(rx * 2f, ry * 2f),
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

/** Deterministic navy/silver cover fallback derived from track ID. */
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
                    size = Size(r * 1.28f, r * 0.32f),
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

/** Empty state block with small Saturn mark and caption. */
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
