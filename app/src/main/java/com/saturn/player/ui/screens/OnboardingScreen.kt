package com.saturn.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saturn.player.ui.components.SaturnHero
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.theme.Motion
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class OnboardingSlide(
    val title: String,
    val body: String,
    val chips: List<String>
)

private val ONBOARDING_SLIDES = listOf(
    OnboardingSlide(
        title = "Meet Saturn",
        body = "We built this player because we wanted our own music to sound the way we hear it in our heads. It is a small engine, tuned by hand, and it is all yours.",
        chips = listOf("float32 stereo", "64-bit filters", "zero clipping path")
    ),
    OnboardingSlide(
        title = "Nothing gets rounded away",
        body = "Your music runs through the whole chain as 32-bit floating point, from the first sample to your headphones. Where other players lose a little detail at every step, Saturn keeps it.",
        chips = listOf("float32 pipeline", "double-precision biquads", "denormal guard")
    ),
    OnboardingSlide(
        title = "Saturn Power",
        body = "This is where the weight comes from. It shapes the low end with harmonic reinforcement, so bass is felt on small speakers too, not just heard on big ones.",
        chips = listOf("sub-harmonic synthesis", "psychoacoustic bass", "dynamic drive")
    ),
    OnboardingSlide(
        title = "Spatial Suite",
        body = "Stereo is only left and right. The Spatial Suite builds depth and width around you by working on the phase and timing between your ears, with the center kept solid.",
        chips = listOf("mid/side matrix", "inter-aural delay", "phase-coherent widening")
    ),
    OnboardingSlide(
        title = "Saturn Crystal",
        body = "Compressed music loses its sparkle. Crystal brings the missing top-end air back by regenerating high harmonics, gently, so voices open up without turning harsh.",
        chips = listOf("harmonic exciter", "band-limited regeneration", "air restoration")
    ),
    OnboardingSlide(
        title = "Four EQ slots, your own curve",
        body = "Four independent EQ slots, from 5 up to 31 bands each, with up to 20 dB of range and 28 starting presets. Stack them, switch them, compare them, nothing clicks while you move.",
        chips = listOf("5–31 band graphic EQ", "±20 dB", "smoothed 10–30 ms")
    ),
    OnboardingSlide(
        title = "Rooms, not echoes",
        body = "Room convolution places your music inside a real space, with early reflections and a natural tail. Small studio or open hall, you decide how much of it you want.",
        chips = listOf("convolution reverb", "early reflections", "wet/dry mix")
    ),
    OnboardingSlide(
        title = "Loud, but never harsh",
        body = "A lookahead limiter sits at the very end of the chain and sees peaks before they arrive. Automatic gain control and loudness matching keep every comparison honest, so louder never fools you into thinking it is better.",
        chips = listOf("lookahead limiter", "AGC", "loudness-matched A/B")
    ),
    OnboardingSlide(
        title = "Now, hear the difference",
        body = "Flip between Signature and the untouched original at the same volume. If you cannot tell why you like one more, that is the engine doing its job. Your music is waiting.",
        chips = listOf("Signature profile", "bit-perfect bypass", "tuned by ear")
    )
)

private data class StarDot(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val depth: Float,
    val phase: Float
)

/**
 * 9-slide animated onboarding tour (Batch U11):
 * - HorizontalPager(beyondBoundsPageCount = 1) for Compose Foundation 1.6
 * - Cheap 40-dot parallax Canvas starfield driven by page offset
 * - Custom Canvas visual per slide + single shared InfiniteTransition
 * - Haptic tick on page change, double-back exit on page 1
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    onGrantPermissions: () -> Unit,
    onContinueWithout: () -> Unit,
    isReplay: Boolean = false
) {
    val palette = SaturnTheme.palette
    val reduceMotion = SaturnTheme.reduceMotion
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { ONBOARDING_SLIDES.size })
    var lastBackMs by remember { mutableLongStateOf(0L) }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Single shared InfiniteTransition for ambient star drift & slide visuals
    val ambientPhase: Float = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "onboarding_ambient")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Restart),
            label = "onboarding_phase"
        )
        p
    } else {
        0.6f
    }

    val stars = remember {
        val rng = Random(4207)
        List(40) { i ->
            StarDot(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                radiusDp = 0.7f + rng.nextFloat() * 1.1f,
                depth = 0.35f + (i % 3) * 0.32f,
                phase = rng.nextFloat() * (2.0 * PI).toFloat()
            )
        }
    }

    // Light haptic tick on page change
    LaunchedEffect(pagerState) {
        var first = true
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect {
                if (first) first = false
                else haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
    }

    // On page 1, exit tour only after a second back press within 2 seconds; otherwise step back
    BackHandler {
        if (pagerState.currentPage > 0) {
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1, animationSpec = tween(300)) }
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackMs < 2000L) {
                onContinueWithout()
            } else {
                lastBackMs = now
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(SaturnTokens.Navy700, SaturnTokens.Navy800, SaturnTokens.Navy900)
                )
            )
    ) {
        // 40-dot parallax starfield in a single Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pageProgress = pagerState.currentPage + pagerState.currentPageOffsetFraction
            stars.forEach { star ->
                val shiftX = -pageProgress * w * 0.08f * star.depth
                val driftY = if (reduceMotion) 0f else sin(ambientPhase + star.phase) * 4.dp.toPx() * star.depth
                var x = (star.xFrac * w + shiftX) % w
                if (x < 0f) x += w
                var y = (star.yFrac * h + driftY) % h
                if (y < 0f) y += h
                val alpha = if (reduceMotion) 0.45f else 0.25f + 0.55f * ((sin(ambientPhase * 1.4f + star.phase) + 1f) * 0.5f)
                drawCircle(
                    color = SaturnTokens.Silver100.copy(alpha = alpha * star.depth),
                    radius = star.radiusDp.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusTop + 12.dp, bottom = navBottom + 20.dp)
        ) {
            // Top bar with Skip button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / ${ONBOARDING_SLIDES.size}",
                    fontSize = 12.sp,
                    color = palette.textTertiary,
                    fontWeight = FontWeight.Medium
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .saturnClickable(shape = RoundedCornerShape(50), haptic = true) {
                            onContinueWithout()
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Skip",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textSecondary
                    )
                }
            }

            // 9-slide HorizontalPager (Foundation 1.6 beyondBoundsPageCount)
            HorizontalPager(
                state = pagerState,
                beyondBoundsPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                val slide = ONBOARDING_SLIDES[page]
                val rawOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                val absOff = abs(rawOffset).coerceIn(0f, 1f)
                val visualScale = if (reduceMotion) 1f else 1f - absOff * 0.08f
                val contentAlpha = (1f - absOff * 0.9f).coerceIn(0f, 1f)
                val parallaxPx = if (reduceMotion) 0f else rawOffset * 24f

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                            .graphicsLayer {
                                scaleX = visualScale
                                scaleY = visualScale
                                alpha = contentAlpha
                                translationX = -parallaxPx.dp.toPx() * 0.6f
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        OnboardingVisual(
                            page = page,
                            phase = ambientPhase,
                            offsetFraction = absOff,
                            reduceMotion = reduceMotion
                        )
                    }

                    Spacer(Modifier.height(22.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = contentAlpha
                                translationX = -parallaxPx.dp.toPx()
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = slide.title,
                            fontSize = 24.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = slide.body,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            slide.chips.forEach { chip ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(palette.glassStrong.copy(alpha = 0.55f))
                                        .border(1.dp, palette.strokeStart.copy(alpha = 0.7f), RoundedCornerShape(50))
                                        .padding(horizontal = 11.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = chip.uppercase(),
                                        fontSize = 10.sp,
                                        letterSpacing = 0.6.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.textTitle
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pill page dots
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(ONBOARDING_SLIDES.size) { idx ->
                    val selected = idx == pagerState.currentPage
                    val dotW by animateDpAsState(
                        targetValue = if (selected) 22.dp else 7.dp,
                        animationSpec = if (reduceMotion) tween(0) else Motion.NoOvershootDp,
                        label = "dot_w_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .width(dotW)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (selected) palette.textPrimary
                                else palette.textTertiary.copy(alpha = 0.42f)
                            )
                    )
                }
            }

            // Primary Next / "Start listening" button
            val isLast = pagerState.currentPage == ONBOARDING_SLIDES.lastIndex
            val btnShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .height(54.dp)
                    .clip(btnShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFFDCE5F5), Color(0xFFBFCDE6))
                        )
                    )
                    .saturnClickable(shape = btnShape, haptic = true) {
                        if (!isLast) {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    pagerState.currentPage + 1,
                                    animationSpec = tween(320, easing = Motion.StandardEasing)
                                )
                            }
                        } else {
                            if (isReplay) onContinueWithout() else onGrantPermissions()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isLast) "Start listening" else "Next",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SaturnTokens.Navy900
                )
            }
        }
    }
}

@Composable
private fun OnboardingVisual(
    page: Int,
    phase: Float,
    offsetFraction: Float,
    reduceMotion: Boolean
) {
    val t = phase
    val settle = (1f - offsetFraction).coerceIn(0f, 1f)

    when (page) {
        0 -> {
            // 1. Meet Saturn: spinning SaturnHero
            SaturnHero(
                isPlaying = !reduceMotion,
                energy = { 0.3f },
                staticOnly = reduceMotion,
                modifier = Modifier.width(260.dp)
            )
        }

        1 -> {
            // 2. Nothing gets rounded away: stepped waveform refining into a clean curve
            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 20.dp)) {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f
                val amp = h * 0.32f
                val stepPath = Path()
                val smoothPath = Path()
                val steps = 14
                val dx = w / steps
                for (i in 0..steps) {
                    val x = i * dx
                    val y = midY - sin((i / steps.toFloat()) * 2.0 * PI + t).toFloat() * amp * settle
                    if (i == 0) {
                        stepPath.moveTo(x, y)
                    } else {
                        val prevY = midY - sin(((i - 1) / steps.toFloat()) * 2.0 * PI + t).toFloat() * amp * settle
                        stepPath.lineTo(x, prevY)
                        stepPath.lineTo(x, y)
                    }
                }
                val segs = 90
                for (i in 0..segs) {
                    val frac = i / segs.toFloat()
                    val x = frac * w
                    val y = midY - sin(frac * 2.0 * PI + t).toFloat() * amp * settle
                    if (i == 0) smoothPath.moveTo(x, y) else smoothPath.lineTo(x, y)
                }
                drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, midY), Offset(w, midY), 1.dp.toPx())
                drawPath(stepPath, color = SaturnTokens.Silver400.copy(alpha = 0.38f), style = Stroke(1.6.dp.toPx()))
                drawPath(smoothPath, color = SaturnTokens.Silver100, style = Stroke(2.8.dp.toPx(), cap = StrokeCap.Round))
            }
        }

        2 -> {
            // 3. Saturn Power: low-frequency waves pulsing a planet ring
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val pulse = if (reduceMotion) 0f else sin(t * 2f) * 0.5f + 0.5f
                val baseR = size.minDimension * 0.24f
                for (i in 1..3) {
                    val r = baseR + i * 20.dp.toPx() * (0.75f + 0.35f * pulse) * settle
                    drawOval(
                        color = Color(0xFFE7D4B1).copy(alpha = (0.45f - i * 0.11f).coerceAtLeast(0.08f)),
                        topLeft = Offset(cx - r * 1.45f, cy - r * 0.52f),
                        size = Size(r * 2.9f, r * 1.04f),
                        style = Stroke(width = (3.5f - i * 0.8f).dp.toPx())
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFFF3E2BF), Color(0xFF9F7A4D), Color(0xFF4D3B2B))),
                    radius = baseR * (1f + pulse * 0.05f),
                    center = Offset(cx, cy)
                )
            }
        }

        3 -> {
            // 4. Spatial Suite: two dots widening into a rotating 3D sound field
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val rx = size.width * 0.38f * settle
                val ry = size.height * 0.28f * settle
                rotate(degrees = sin(t) * 14f, pivot = Offset(cx, cy)) {
                    drawOval(
                        color = SaturnTokens.Silver200.copy(alpha = 0.26f),
                        topLeft = Offset(cx - rx, cy - ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(1.2.dp.toPx())
                    )
                    drawOval(
                        color = SaturnTokens.Silver200.copy(alpha = 0.16f),
                        topLeft = Offset(cx - rx * 0.65f, cy - ry * 0.65f),
                        size = Size(rx * 1.3f, ry * 1.3f),
                        style = Stroke(1.dp.toPx())
                    )
                    // Center anchor
                    drawCircle(Color(0xFFE7D4B1), radius = 5.dp.toPx(), center = Offset(cx, cy))
                    // Left & Right orbiting ears
                    val lx = cx + cos(t) * rx
                    val ly = cy + sin(t) * ry
                    val rxx = cx + cos(t + PI.toFloat()) * rx
                    val ryy = cy + sin(t + PI.toFloat()) * ry
                    drawLine(SaturnTokens.Silver100.copy(alpha = 0.3f), Offset(lx, ly), Offset(rxx, ryy), 1.dp.toPx())
                    drawCircle(SaturnTokens.Silver100, radius = 8.dp.toPx(), center = Offset(lx, ly))
                    drawCircle(SaturnTokens.Silver100, radius = 8.dp.toPx(), center = Offset(rxx, ryy))
                }
            }
        }

        4 -> {
            // 5. Saturn Crystal: flat spectrum sprouting bright harmonics at the top
            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 22.dp)) {
                val w = size.width
                val h = size.height
                val bars = 18
                val gap = 6.dp.toPx()
                val bw = (w - gap * (bars - 1)) / bars
                for (i in 0 until bars) {
                    val x = i * (bw + gap)
                    val baseFrac = 0.25f + 0.18f * ((sin(i * 0.7f + t) + 1f) * 0.5f)
                    val bh = h * baseFrac
                    drawRoundRect(
                        color = SaturnTokens.Silver400.copy(alpha = 0.45f),
                        topLeft = Offset(x, h - bh),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(bw * 0.5f, bw * 0.5f)
                    )
                    if (i >= bars / 2) {
                        val shimmer = ((sin(t * 2.2f + i * 0.9f) + 1f) * 0.5f) * settle
                        val extH = h * (0.12f + 0.34f * shimmer)
                        drawRoundRect(
                            color = Color(0xFFFFF4DC).copy(alpha = 0.55f + 0.4f * shimmer),
                            topLeft = Offset(x + bw * 0.2f, h - bh - extH - 4.dp.toPx()),
                            size = Size(bw * 0.6f, extH),
                            cornerRadius = CornerRadius(bw * 0.3f, bw * 0.3f)
                        )
                    }
                }
            }
        }

        5 -> {
            // 6. Four EQ slots, your own curve: stacked curves with bands appearing
            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp)) {
                val w = size.width
                val h = size.height
                val slots = 4
                val counts = listOf(5, 10, 15, 20)
                for (s in 0 until slots) {
                    val yOff = (s - 1.5f) * 20.dp.toPx()
                    val path = Path()
                    val pts = 40
                    for (i in 0..pts) {
                        val f = i / pts.toFloat()
                        val y = h * 0.5f + yOff + sin(f * PI * 2.0 + s * 0.9 + t * 0.7).toFloat() * 18.dp.toPx() * settle
                        if (i == 0) path.moveTo(f * w, y) else path.lineTo(f * w, y)
                    }
                    val alpha = if (s == 3) 0.95f else 0.25f + s * 0.16f
                    drawPath(path, color = SaturnTokens.Silver100.copy(alpha = alpha), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    if (s == 3) {
                        val dots = counts[s].coerceAtMost(10)
                        for (d in 0 until dots) {
                            val f = d / (dots - 1).toFloat()
                            val y = h * 0.5f + yOff + sin(f * PI * 2.0 + s * 0.9 + t * 0.7).toFloat() * 18.dp.toPx() * settle
                            drawCircle(Color(0xFFE7D4B1), radius = 3.5.dp.toPx(), center = Offset(f * w, y))
                        }
                    }
                }
            }
        }

        6 -> {
            // 7. Rooms, not echoes: ripples reflecting off a rectangle
            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp)) {
                val w = size.width
                val h = size.height
                drawRoundRect(
                    color = SaturnTokens.Silver200.copy(alpha = 0.45f),
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(1.6.dp.toPx())
                )
                val origin = Offset(w * 0.36f, h * 0.5f)
                val maxR = minOf(w, h) * 0.62f
                for (i in 0..3) {
                    val p = ((t / (2f * PI.toFloat())) + i * 0.25f) % 1f
                    drawCircle(
                        color = SaturnTokens.Silver100.copy(alpha = (1f - p) * 0.65f * settle),
                        radius = p * maxR,
                        center = origin,
                        style = Stroke(1.5.dp.toPx())
                    )
                }
                // Early reflection echo points on opposite wall
                val echoAlpha = (sin(t * 2f) * 0.3f + 0.55f) * settle
                drawCircle(Color(0xFFE7D4B1).copy(alpha = echoAlpha), radius = 4.dp.toPx(), center = Offset(w * 0.96f, h * 0.32f))
                drawCircle(Color(0xFFE7D4B1).copy(alpha = echoAlpha * 0.7f), radius = 3.5.dp.toPx(), center = Offset(w * 0.96f, h * 0.68f))
                drawCircle(SaturnTokens.Silver100, radius = 5.dp.toPx(), center = origin)
            }
        }

        7 -> {
            // 8. Loud, but never harsh: peak meter hitting a soft ceiling and bending under it
            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 22.dp)) {
                val w = size.width
                val h = size.height
                val ceilY = h * 0.26f
                drawLine(
                    color = Color(0xFFFFD68A).copy(alpha = 0.8f),
                    start = Offset(0f, ceilY),
                    end = Offset(w, ceilY),
                    strokeWidth = 2.dp.toPx()
                )
                val path = Path()
                val pts = 60
                for (i in 0..pts) {
                    val f = i / pts.toFloat()
                    val raw = sin(f * PI * 3.0 + t * 1.4).toFloat() * h * 0.42f * settle
                    val rawY = h * 0.56f - raw
                    val limitedY = if (rawY < ceilY) ceilY + (ceilY - rawY) * 0.14f else rawY
                    if (i == 0) path.moveTo(f * w, limitedY) else path.lineTo(f * w, limitedY)
                }
                drawPath(path, color = SaturnTokens.Silver100, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
            }
        }

        else -> {
            // 9. Hear it for yourself: Saturn rotating + A/B toggle pill below
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SaturnHero(
                    isPlaying = !reduceMotion,
                    energy = { 0.45f },
                    staticOnly = reduceMotion,
                    modifier = Modifier.width(220.dp)
                )
                val isA = sin(t * 1.2f) >= 0f
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF0E1D3C))
                        .border(1.dp, SaturnTokens.Silver200.copy(alpha = 0.3f), RoundedCornerShape(50))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("A: Signature", "B: Original").forEachIndexed { idx, lbl ->
                        val active = (idx == 0) == isA
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) SaturnTokens.Silver100.copy(alpha = 0.22f) else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(lbl, fontSize = 11.sp, color = if (active) Color.White else SaturnTokens.Silver400, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}
