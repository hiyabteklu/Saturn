package com.saturn.player.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.saturn.player.ui.theme.SaturnTheme
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------
// Crisp vector Saturn hero.
//
// Design: a physically-shaped planet and a fine multi-strand ring system, all drawn with
// anti-aliased hairline-class strokes (no flat fat bands, no cartoon outlines).
//  - Rings: ~45 thin concentric strands per half with Cassini and Encke gaps and subtle per-strand
//    brightness variation (C ring dim, B ring bright, A ring softer).
//  - Planet: sphere gradient + latitude bands drawn as curved parallels (they follow the sphere
//    like real cloud belts) with feathered edges, drifting cloud streaks that really rotate across
//    the disc, limb darkening, terminator shadow, ring shadow on the planet, tiny specular.
//  - Layers: back rings and front rings are static layers that Compose records once and replays;
//    only the planet and ring sheen redraw per frame, so it stays smooth.
// ---------------------------------------------------------------------------------------------

private const val TILT_DEG = -19.5f
private const val ELEV_SIN = 0.29f
private const val ELEV_COS = 0.9570f

private data class Strand(val rxM: Float, val wM: Float, val color: Color, val alpha: Float)
private data class LatBand(val s: Float, val wM: Float, val color: Color, val alpha: Float)
private data class Streak(val band: Int, val baseDeg: Float, val sweep: Float, val light: Boolean, val alpha: Float)

private fun hash01(i: Int): Float {
    var x = i * 374761393 + 668265263
    x = (x xor (x ushr 13)) * 1274126177.toInt()
    x = x xor (x ushr 16)
    return (x and 0xFFFF) / 65535f
}

private fun heroRadius(size: Size): Float = min(size.width * 0.222f, size.height * 0.38f)

private fun buildStrands(): List<Strand> {
    val out = ArrayList<Strand>()
    var seed = 7
    fun seg(
        inner: Float, outer: Float, color: Color, a: Float,
        rampFrom: Float, rampTo: Float, gaps: List<ClosedFloatingPointRange<Float>>
    ) {
        val n = ceil((outer - inner) / 0.02f).toInt().coerceAtLeast(1)
        val w = (outer - inner) / n
        for (i in 0 until n) {
            val rm = inner + w * (i + 0.5f)
            if (gaps.any { rm in it }) continue
            val t = if (n > 1) i / (n - 1f) else 0f
            val ramp = rampFrom + (rampTo - rampFrom) * t
            val noise = 0.70f + 0.30f * hash01(seed++)
            out.add(Strand(rm, w * 1.3f, color, a * ramp * noise))
        }
    }
    seg(1.24f, 1.50f, Color(0xFF9A8666), 0.40f, 0.60f, 1.00f, emptyList())                 // C ring
    seg(1.52f, 1.94f, Color(0xFFF1E0BC), 0.92f, 0.70f, 1.00f, emptyList())                 // B ring
    seg(1.94f, 2.01f, Color(0xFFB8A68A), 0.10f, 1.00f, 1.00f, emptyList())                 // Cassini division
    seg(2.01f, 2.26f, Color(0xFFDCC8A0), 0.74f, 1.00f, 0.75f, listOf(2.185f..2.205f))      // A ring + Encke gap
    return out
}

private val HERO_BANDS = listOf(
    LatBand(-0.78f, 0.15f, Color(0xFF7B5C3B), 0.50f),
    LatBand(-0.56f, 0.13f, Color(0xFFC99B62), 0.46f),
    LatBand(-0.34f, 0.11f, Color(0xFFF3E2BF), 0.52f),
    LatBand(-0.14f, 0.09f, Color(0xFFB58C59), 0.42f),
    LatBand(0.08f, 0.15f, Color(0xFFF5E6C8), 0.50f),
    LatBand(0.30f, 0.10f, Color(0xFFB88A55), 0.50f),
    LatBand(0.50f, 0.12f, Color(0xFFEBD7AE), 0.42f),
    LatBand(0.70f, 0.13f, Color(0xFF9F7A4D), 0.46f)
)

private val HERO_STREAKS: List<Streak> = buildList {
    var i = 100
    HERO_BANDS.forEachIndexed { idx, _ ->
        repeat(2) { k ->
            add(
                Streak(
                    band = idx,
                    baseDeg = hash01(i++) * 360f,
                    sweep = 22f + hash01(i++) * 30f,
                    light = k == 0,
                    alpha = 0.16f + hash01(i++) * 0.10f
                )
            )
        }
    }
}

private fun DrawScope.drawRingHalf(
    strands: List<Strand>, cx: Float, cy: Float, r: Float, front: Boolean, alphaMul: Float
) {
    rotate(degrees = TILT_DEG, pivot = Offset(cx, cy)) {
        for (s in strands) {
            val rx = r * s.rxM
            val ry = rx * ELEV_SIN
            drawArc(
                color = s.color.copy(alpha = (s.alpha * alphaMul).coerceIn(0f, 1f)),
                startAngle = if (front) 0f else 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = r * s.wM)
            )
        }
    }
}

/** Parallel of latitude (sin of latitude = s) as a curved arc on the sphere, in the tilted frame. */
private fun DrawScope.latArc(
    cx: Float, cy: Float, r: Float, s: Float, wM: Float,
    color: Color, alpha: Float, startDeg: Float, sweepDeg: Float
) {
    val c = sqrt(1f - s * s)
    val rx = r * c
    val ry = rx * ELEV_SIN
    val ccy = cy - r * s * ELEV_COS
    drawArc(
        color = color.copy(alpha = alpha.coerceIn(0f, 1f)),
        startAngle = startDeg,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = Offset(cx - rx, ccy - ry),
        size = Size(rx * 2f, ry * 2f),
        style = Stroke(width = r * wM)
    )
}

/**
 * Crisp vector Saturn used on the splash, Now Playing and onboarding.
 * Spins smoothly (28 s per turn) while playing, eases to a stop on pause, static for Reduce Motion.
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

    val spinAngle = remember { mutableFloatStateOf(-18f) }
    // Velocity survives effect restarts so pausing eases out instead of stopping dead.
    val velocity = remember { mutableFloatStateOf(0f) }
    val strands = remember { buildStrands() }

    LaunchedEffect(animate, isPlaying) {
        if (!animate) return@LaunchedEffect
        val baseDegPerSec = 360f / 28f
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

            smoothEnergy += (energy().coerceIn(0f, 1f) - smoothEnergy) * (dt * 6f).coerceIn(0f, 1f)
            val target = if (isPlaying) baseDegPerSec * (1f + smoothEnergy * 0.25f) else 0f
            val rate = if (isPlaying) 4.0f else 5.2f
            velocity.floatValue += (target - velocity.floatValue) * (dt * rate).coerceIn(0f, 1f)

            if (!isPlaying && velocity.floatValue < 0.08f) {
                velocity.floatValue = 0f
                break
            }
            spinAngle.floatValue = (spinAngle.floatValue + velocity.floatValue * dt) % 360f
        }
    }

    Box(modifier = modifier.aspectRatio(1.42f)) {

        // Layer 1 (static): brand-blue halo, back half of the rings, planet shadow cast on them.
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = heroRadius(size)
                    val glow = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF4A78D0).copy(alpha = 0.22f),
                            Color(0xFF284D96).copy(alpha = 0.09f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = r * 2.3f
                    )
                    onDrawBehind {
                        drawCircle(brush = glow, radius = r * 2.3f, center = Offset(cx, cy))
                        drawRingHalf(strands, cx, cy, r, front = false, alphaMul = 0.80f)
                        // Planet shadow on the back ring, feathered so it has no hard edge
                        rotate(degrees = TILT_DEG, pivot = Offset(cx, cy)) {
                            val rx = r * 1.75f
                            val ry = rx * ELEV_SIN
                            val shadow = Color(0xFF050A16)
                            listOf(72f to 0.09f, 58f to 0.11f, 44f to 0.13f, 30f to 0.15f).forEach { (sweep, a) ->
                                drawArc(
                                    color = shadow.copy(alpha = a),
                                    startAngle = 315f - sweep / 2f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = Offset(cx - rx, cy - ry),
                                    size = Size(rx * 2f, ry * 2f),
                                    style = Stroke(width = r * 1.08f)
                                )
                            }
                        }
                    }
                }
        )

        // Layer 2 (dynamic): the planet body with rotating cloud streaks.
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = heroRadius(size)
                    val c = Offset(cx, cy)

                    val sphereBase = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFF6E7C8),
                            Color(0xFFDAB67E),
                            Color(0xFF9F7A4D),
                            Color(0xFF4D3B2B)
                        ),
                        center = Offset(cx - r * 0.28f, cy - r * 0.30f),
                        radius = r * 1.38f
                    )
                    val limbShade = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            Color(0xFF0A1429).copy(alpha = 0.36f),
                            Color(0xFF050B18).copy(alpha = 0.74f)
                        ),
                        center = Offset(cx - r * 0.16f, cy - r * 0.18f),
                        radius = r * 1.06f
                    )
                    val terminator = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF081226).copy(alpha = 0.14f),
                            Color(0xFF050B18).copy(alpha = 0.62f)
                        ),
                        start = Offset(cx - r * 0.65f, cy - r * 0.45f),
                        end = Offset(cx + r * 0.95f, cy + r * 0.55f)
                    )
                    val spec = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFF8E8).copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(cx - r * 0.34f, cy - r * 0.36f),
                        radius = r * 0.55f
                    )
                    val spherePath = Path().apply {
                        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
                    }
                    val rimWidth = 1.1.dp.toPx()

                    onDrawBehind {
                        val spin = spinAngle.floatValue
                        clipPath(spherePath) {
                            drawCircle(brush = sphereBase, radius = r, center = c)

                            rotate(degrees = TILT_DEG, pivot = c) {
                                // Cloud belts: three feathered passes per band, curved like parallels
                                HERO_BANDS.forEach { b ->
                                    latArc(cx, cy, r, b.s, b.wM * 1.7f, b.color, b.alpha * 0.28f, -14f, 208f)
                                    latArc(cx, cy, r, b.s, b.wM * 1.15f, b.color, b.alpha * 0.50f, -14f, 208f)
                                    latArc(cx, cy, r, b.s, b.wM * 0.60f, b.color, b.alpha * 0.80f, -14f, 208f)
                                }

                                // Drifting streaks: equator turns slightly faster than the poles
                                HERO_STREAKS.forEach { st ->
                                    val b = HERO_BANDS[st.band]
                                    val k = 1f + (1f - kotlin.math.abs(b.s)) * 0.18f
                                    val th = (((st.baseDeg - spin * k) % 360f) + 360f) % 360f
                                    if (th < 176f) {
                                        val sweep = min(st.sweep, 176f - th)
                                        if (sweep > 4f) {
                                            val mid = (th + sweep * 0.5f) * (PI.toFloat() / 180f)
                                            val fade = sin(mid).coerceAtLeast(0f)
                                            val col = if (st.light) Color(0xFFFFF3D6) else Color(0xFF6B4E2F)
                                            latArc(cx, cy, r, b.s, b.wM * 0.42f, col, st.alpha * fade, th, sweep)
                                        }
                                    }
                                }

                                // Ring shadow falling on the southern hemisphere, feathered
                                val rs = Color(0xFF0A1426)
                                latArc(cx, cy, r, -0.20f, 0.26f, rs, 0.07f, -14f, 208f)
                                latArc(cx, cy, r, -0.20f, 0.17f, rs, 0.09f, -14f, 208f)
                                latArc(cx, cy, r, -0.20f, 0.09f, rs, 0.12f, -14f, 208f)
                            }

                            drawCircle(brush = terminator, radius = r, center = c)
                            drawCircle(brush = limbShade, radius = r, center = c)
                            drawCircle(brush = spec, radius = r * 0.55f, center = Offset(cx - r * 0.34f, cy - r * 0.36f))
                        }

                        // Fine sunlit rim
                        drawArc(
                            color = Color(0xFFFFF4DC).copy(alpha = 0.26f),
                            startAngle = 175f,
                            sweepAngle = 105f,
                            useCenter = false,
                            topLeft = Offset(cx - r, cy - r),
                            size = Size(r * 2f, r * 2f),
                            style = Stroke(width = rimWidth, cap = StrokeCap.Round)
                        )
                    }
                }
        )

        // Layer 3 (static): front half of the rings, passing over the planet.
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = heroRadius(size)
                    onDrawBehind {
                        drawRingHalf(strands, cx, cy, r, front = true, alphaMul = 1f)
                    }
                }
        )

        // Layer 4 (dynamic): soft light sheen travelling over the bright B ring, reacts to bass energy.
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = heroRadius(size)
                    val rx = r * 1.73f
                    val ry = rx * ELEV_SIN
                    onDrawBehind {
                        val spin = spinAngle.floatValue
                        val e = if (animate && isPlaying) energy().coerceIn(0f, 1f) else 0f
                        val a = if (animate && isPlaying) 0.10f + e * 0.14f else 0.07f
                        val start = (20f + sin(spin * (PI.toFloat() / 180f)) * 28f).coerceAtLeast(2f)
                        rotate(degrees = TILT_DEG, pivot = Offset(cx, cy)) {
                            listOf(0.40f to 0.35f, 0.24f to 0.65f, 0.12f to 1.0f).forEach { (wm, m) ->
                                drawArc(
                                    color = Color(0xFFFFFBF0).copy(alpha = (a * m).coerceIn(0f, 1f)),
                                    startAngle = start,
                                    sweepAngle = 46f,
                                    useCenter = false,
                                    topLeft = Offset(cx - rx, cy - ry),
                                    size = Size(rx * 2f, ry * 2f),
                                    style = Stroke(width = r * wm)
                                )
                            }
                        }
                    }
                }
        )
    }
}
