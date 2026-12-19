package com.saturn.player.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Pre-generated 64x64 monochrome grain noise tile cached as a ShaderBrush (single draw call). */
object SaturnGrain {
    val tile: ImageBitmap by lazy {
        val size = 64
        val pixels = IntArray(size * size)
        val rng = Random(1337)
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val a = 5 // ~2% alpha to eliminate gradient banding without visual noise
            pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    val brush: ShaderBrush by lazy {
        ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    }
}

/**
 * Ambient Silver + Navy Glass backdrop with gentle drifting silver light pools
 * (disabled when Reduce Motion is on), cached repeated grain shader, and a fast
 * downsampled dimmed artwork wash for Now Playing (no heavy full-screen blur pass).
 */
@Composable
fun SaturnBackground(
    modifier: Modifier = Modifier,
    artworkUri: String? = null,
    showBlurredArt: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = SaturnTheme.palette
    val reduceMotion = SaturnTheme.reduceMotion
    val reduceTransparency = SaturnTheme.reduceTransparency
    val ctx = LocalContext.current

    val phase = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "bg_drift")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 72_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "bg_phase"
        )
        p
    } else {
        0.7f
    }

    val bgBrush = remember(palette) {
        Brush.verticalGradient(colors = listOf(palette.top, palette.mid, palette.base))
    }
    val grainBrush = remember { SaturnGrain.brush }

    Box(modifier = modifier.fillMaxSize()) {
        // Base vertical gradient + drifting silver radial light pools + single-pass grain shader
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = bgBrush)
            val w = size.width
            val h = size.height
            val poolR = w * 0.62f

            val c1 = Offset(
                x = w * (0.28f + 0.14f * cos(phase)),
                y = h * (0.20f + 0.08f * sin(phase))
            )
            val c2 = Offset(
                x = w * (0.76f + 0.12f * sin(phase * 0.8f)),
                y = h * (0.62f + 0.10f * cos(phase * 0.9f))
            )
            val poolColor = if (palette.isLight) Color.White else SaturnTokens.Silver200

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(poolColor.copy(alpha = palette.poolAlpha), Color.Transparent),
                    center = c1,
                    radius = poolR
                ),
                radius = poolR,
                center = c1
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(poolColor.copy(alpha = palette.poolAlpha * 0.78f), Color.Transparent),
                    center = c2,
                    radius = poolR * 0.95f
                ),
                radius = poolR * 0.95f,
                center = c2
            )
            if (!reduceTransparency) {
                drawRect(brush = grainBrush)
            }
        }

        // Optional Now Playing soft artwork wash: downsampled to 96px (naturally soft & cheap, zero blur pass)
        if (showBlurredArt && !reduceTransparency && !artworkUri.isNullOrBlank()) {
            Crossfade(
                targetState = artworkUri,
                animationSpec = tween(durationMillis = 360),
                label = "art_backdrop"
            ) { uri ->
                val req = remember(uri, ctx) {
                    ImageRequest.Builder(ctx)
                        .data(uri)
                        .size(96)
                        .crossfade(160)
                        .build()
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = req,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier.fillMaxSize(),
                        alpha = 0.24f
                    )
                    // Deep navy tint veil keeps contrast >= 4.5:1 across all covers
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        palette.base.copy(alpha = 0.62f),
                                        palette.base.copy(alpha = 0.78f),
                                        palette.base.copy(alpha = 0.92f)
                                    )
                                )
                            )
                    )
                }
            }
        }

        content()
    }
}

/**
 * Reusable glassmorphism modifier following docs/DESIGN.md §5:
 * layered outer Abyss shadow, top-lit gradient fill (or solid fallback),
 * inner top hairline highlight, and 1 dp GlassStroke diagonal border.
 */
fun Modifier.glass(
    cornerRadius: Dp = SaturnShape.PanelRadius,
    selected: Boolean = false,
    glowActive: Boolean = false
): Modifier = composed {
    val palette = SaturnTheme.palette
    val reduceTransparency = SaturnTheme.reduceTransparency
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    this.drawWithCache {
        val rPx = cornerRadius.toPx()
        val cr = CornerRadius(rPx, rPx)
        val strokePx = 1.dp.toPx()
        val fillBrush = if (reduceTransparency) {
            Brush.verticalGradient(listOf(palette.glassSolidFallback, palette.glassSolidFallback))
        } else if (selected) {
            Brush.verticalGradient(listOf(palette.glassStrong, palette.glassBottom))
        } else {
            Brush.verticalGradient(listOf(palette.glassTop, palette.glassBottom))
        }
        val borderBrush = Brush.linearGradient(
            colors = listOf(
                if (glowActive) palette.textPrimary.copy(alpha = 0.45f) else palette.strokeStart,
                palette.strokeEnd
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        val shadowColor = if (palette.isLight) Color.Black.copy(alpha = 0.08f) else SaturnTokens.Abyss.copy(alpha = 0.35f)

        onDrawBehind {
            if (!reduceTransparency) {
                drawRoundRect(
                    color = shadowColor,
                    topLeft = Offset(0f, 6.dp.toPx()),
                    size = Size(size.width, size.height),
                    cornerRadius = cr
                )
            }
            if (glowActive && !reduceTransparency) {
                drawRoundRect(
                    color = palette.glow.copy(alpha = 0.14f),
                    topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                    size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                    cornerRadius = CornerRadius(rPx + 3.dp.toPx(), rPx + 3.dp.toPx())
                )
            }
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = cr
            )
            drawLine(
                color = palette.innerHighlight,
                start = Offset(rPx * 0.7f, strokePx),
                end = Offset(size.width - rPx * 0.7f, strokePx),
                strokeWidth = strokePx
            )
            drawRoundRect(
                brush = borderBrush,
                topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = cr,
                style = Stroke(width = strokePx)
            )
        }
    }.clip(shape)
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = SaturnShape.PanelRadius,
    selected: Boolean = false,
    glowActive: Boolean = false,
    contentPadding: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .glass(cornerRadius = cornerRadius, selected = selected, glowActive = glowActive)
            .padding(contentPadding),
        content = content
    )
}
