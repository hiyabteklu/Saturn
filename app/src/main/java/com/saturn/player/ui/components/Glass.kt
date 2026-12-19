package com.saturn.player.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Pre-generated 64x64 monochrome grain noise tile (3% alpha overlay prevents gradient banding). */
object SaturnGrain {
    val tile: ImageBitmap by lazy {
        val size = 64
        val pixels = IntArray(size * size)
        val rng = Random(1337)
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val a = 8 // ~3% alpha
            pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/**
 * Ambient Silver + Navy Glass backdrop with drifting silver light pools (disabled when Reduce Motion is on)
 * and optional cross-faded blurred album art layer for Now Playing.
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

    Box(modifier = modifier.fillMaxSize()) {
        // Base vertical gradient + drifting silver radial light pools
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(palette.top, palette.mid, palette.base)
                )
            )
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
        }

        // Optional Now Playing blurred artwork layer (at most one blurred layer on screen)
        if (showBlurredArt && !reduceTransparency && !artworkUri.isNullOrBlank()) {
            Crossfade(
                targetState = artworkUri,
                animationSpec = tween(durationMillis = 400),
                label = "art_backdrop"
            ) { uri ->
                val artMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.fillMaxSize().blur(48.dp)
                } else {
                    Modifier.fillMaxSize()
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = uri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            FilterQuality.Medium
                        } else {
                            FilterQuality.Low
                        },
                        modifier = artMod,
                        alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.55f else 0.22f
                    )
                    // Navy tint veil so text contrast always stays >= 4.5:1
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.base.copy(alpha = 0.55f))
                    )
                }
            }
        }

        // Subtle tiled grain to prevent gradient banding
        if (!reduceTransparency) {
            val grainTile = remember { SaturnGrain.tile }
            Image(
                bitmap = grainTile,
                contentDescription = null,
                contentScale = ContentScale.None,
                modifier = Modifier.fillMaxSize().drawWithCache {
                    onDrawWithContent {
                        val step = grainTile.width.toFloat()
                        var y = 0f
                        while (y < size.height) {
                            var x = 0f
                            while (x < size.width) {
                                drawImage(grainTile, topLeft = Offset(x, y), alpha = 0.55f)
                                x += step
                            }
                            y += step
                        }
                    }
                }
            )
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
    val shape = RoundedCornerShape(cornerRadius)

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
            // Cheap layered outer shadow (no elevation allocation)
            if (!reduceTransparency) {
                drawRoundRect(
                    color = shadowColor,
                    topLeft = Offset(0f, 6.dp.toPx()),
                    size = Size(size.width, size.height),
                    cornerRadius = cr
                )
            }
            // Optional active ice-white soft halo
            if (glowActive && !reduceTransparency) {
                drawRoundRect(
                    color = palette.glow.copy(alpha = 0.14f),
                    topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                    size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                    cornerRadius = CornerRadius(rPx + 3.dp.toPx(), rPx + 3.dp.toPx())
                )
            }
            // Frosted surface fill
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = cr
            )
            // Inner top highlight hairline (inset 1 dp)
            drawLine(
                color = palette.innerHighlight,
                start = Offset(rPx * 0.7f, strokePx),
                end = Offset(size.width - rPx * 0.7f, strokePx),
                strokeWidth = strokePx
            )
            // Diagonal glass border stroke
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
