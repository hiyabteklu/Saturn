package com.saturn.player.ui.screens

import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.saturn.player.R
import com.saturn.player.ui.components.OrbitLoader
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private data class StarSeed(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val phase: Float,
    val layer: Int // 0 = slow parallax, 1 = faster parallax
)

/**
 * Animated Saturn launch splash (docs/NAV_UI_SPLASH.md §2):
 * - 1.8 s minimum, 3.0 s maximum, tap-to-skip
 * - Two-layer parallax procedural twinkling starfield (76 stars)
 * - Planet fade/scale, breathing drift & rotation sway
 * - Diagonal SrcAtop ring light sweep
 * - Radial glow pulse behind planet
 * - SATURN wordmark tracking 0.6em -> 0.14em + AUDIO ENGINE sub-line
 * - OrbitLoader while initializing
 * - Respects Reduce Motion (static frame + 400 ms crossfade only)
 */
@Composable
fun SplashScreen(
    ready: Boolean,
    onFinished: () -> Unit
) {
    val reduceMotion = SaturnTheme.reduceMotion
    var skipped by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }

    val stars = remember {
        val rng = Random(2026)
        List(76) { i ->
            StarSeed(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                radiusDp = 0.6f + rng.nextFloat() * 1.15f,
                phase = rng.nextFloat() * (2.0 * PI).toFloat(),
                layer = if (i % 3 == 0) 1 else 0
            )
        }
    }

    // One-shot timeline animatables
    val planetAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val planetScale = remember { Animatable(if (reduceMotion) 1f else 0.86f) }
    val sweepProgress = remember { Animatable(if (reduceMotion) 1.6f else -0.6f) }
    val glowAlpha = remember { Animatable(if (reduceMotion) 0.06f else 0f) }
    val titleAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val titleTracking = remember { Animatable(if (reduceMotion) 0.14f else 0.60f) }
    val subAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val loaderAlpha = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    // Continuous subtle breath & star drift
    val driftPhase: Float
    val starTime: Float
    if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "splash_inf")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
            label = "splash_breath"
        )
        val st by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
            label = "splash_stars"
        )
        driftPhase = p
        starTime = st
    } else {
        driftPhase = 0f
        starTime = 0f
    }

    // Launch choreography
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            launch {
                planetAlpha.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
            }
            launch {
                planetScale.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
            }
            launch {
                glowAlpha.animateTo(0.14f, tween(600, easing = FastOutSlowInEasing))
                glowAlpha.animateTo(0.06f, tween(600, easing = FastOutSlowInEasing))
            }
            launch {
                delay(300L)
                sweepProgress.animateTo(1.6f, tween(1200, easing = FastOutSlowInEasing))
            }
            launch {
                delay(700L)
                launch { titleAlpha.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
                titleTracking.animateTo(0.14f, tween(700, easing = FastOutSlowInEasing))
            }
            launch {
                delay(900L)
                subAlpha.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
            }
            launch {
                delay(1400L)
                loaderAlpha.animateTo(1f, tween(350))
            }
        } else {
            delay(400L)
            exiting = true
            exitAlpha.animateTo(0f, tween(400))
            onFinished()
            return@LaunchedEffect
        }

        // Wait at least 1.8 s, up to 3.0 s max, unless user tapped to skip
        val startMs = System.currentTimeMillis()
        while (!skipped && !exiting) {
            val elapsed = System.currentTimeMillis() - startMs
            if ((elapsed >= 1800L && ready) || elapsed >= 3000L) {
                break
            }
            delay(50L)
        }
        if (!exiting) {
            exiting = true
            launch { exitScale.animateTo(1.06f, tween(320, easing = FastOutSlowInEasing)) }
            exitAlpha.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
            onFinished()
        }
    }

    LaunchedEffect(skipped) {
        if (skipped && !exiting) {
            exiting = true
            val dur = if (reduceMotion) 250 else 320
            launch { exitScale.animateTo(if (reduceMotion) 1f else 1.06f, tween(dur, easing = FastOutSlowInEasing)) }
            exitAlpha.animateTo(0f, tween(dur, easing = FastOutSlowInEasing))
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = exitAlpha.value
                scaleX = exitScale.value
                scaleY = exitScale.value
            }
            .background(
                Brush.verticalGradient(
                    colors = listOf(SaturnTokens.Navy700, SaturnTokens.Navy800, SaturnTokens.Navy900)
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { skipped = true }
            .semantics { contentDescription = "Saturn loading, tap to skip" },
        contentAlignment = Alignment.Center
    ) {
        // Two-layer parallax twinkling starfield
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val glowR = w * 0.52f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SaturnTokens.Silver100.copy(alpha = glowAlpha.value), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.44f),
                    radius = glowR
                ),
                radius = glowR,
                center = Offset(w * 0.5f, h * 0.44f)
            )
            stars.forEach { s ->
                val speed = if (s.layer == 1) 72.dp.toPx() else 26.dp.toPx()
                val dy = (starTime * speed) % h
                val y = (s.yFrac * h + dy) % h
                val x = s.xFrac * w
                val twinkle = if (reduceMotion) {
                    0.55f
                } else {
                    0.30f + 0.70f * ((sin(driftPhase * (if (s.layer == 1) 1.7f else 1.1f) + s.phase) + 1f) * 0.5f)
                }
                drawCircle(
                    color = SaturnTokens.Silver100.copy(alpha = twinkle * 0.72f),
                    radius = s.radiusDp.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .graphicsLayer { translationY = -12.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Planet mark with diagonal SrcAtop ring light sweep
            val breathY = if (reduceMotion) 0f else sin(driftPhase) * 2.dp.value
            val swayDeg = if (reduceMotion) 0f else sin(driftPhase * 0.9f) * 1.5f
            Image(
                painter = painterResource(id = R.drawable.saturn_planet),
                contentDescription = "Saturn",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .width(280.dp)
                    .aspectRatio(1400f / 627f)
                    .graphicsLayer {
                        alpha = planetAlpha.value
                        scaleX = planetScale.value
                        scaleY = planetScale.value
                        translationY = breathY.dp.toPx()
                        rotationZ = swayDeg
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        val sx = sweepProgress.value * size.width
                        val bandW = size.width * 0.28f
                        if (sx > -bandW && sx < size.width + bandW) {
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        SaturnTokens.Silver100.copy(alpha = 0.55f),
                                        Color.Transparent
                                    ),
                                    start = Offset(sx - bandW, 0f),
                                    end = Offset(sx + bandW * 0.4f, size.height)
                                ),
                                blendMode = BlendMode.SrcAtop
                            )
                        }
                    }
            )

            Spacer(Modifier.height(22.dp))

            // Wordmark SATURN
            Text(
                text = "SATURN",
                fontSize = 32.sp,
                fontWeight = FontWeight.Thin,
                color = SaturnTokens.Silver100,
                letterSpacing = titleTracking.value.em,
                modifier = Modifier.graphicsLayer { alpha = titleAlpha.value }
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "AUDIO ENGINE",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = SaturnTokens.Silver400,
                letterSpacing = 0.34.em,
                modifier = Modifier.graphicsLayer { alpha = subAlpha.value }
            )

            Spacer(Modifier.height(34.dp))

            Box(
                modifier = Modifier
                    .height(30.dp)
                    .graphicsLayer { alpha = loaderAlpha.value },
                contentAlignment = Alignment.Center
            ) {
                OrbitLoader(size = 56.dp)
            }
        }
    }
}
