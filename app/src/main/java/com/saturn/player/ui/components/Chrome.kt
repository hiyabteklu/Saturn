package com.saturn.player.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.saturn.player.data.Track
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.Motion
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import kotlin.math.abs
import kotlin.math.sin

/** Measured bottom chrome clearance so lists and overlays never collide with floating bars. */
data class ChromeInsets(
    val navBarHeight: Dp = 0.dp,
    val miniPlayerHeight: Dp = 0.dp,
    val systemBottom: Dp = 0.dp,
    val bottomTotal: Dp = 0.dp
)

val LocalChromeInsets = staticCompositionLocalOf { ChromeInsets() }

data class ChainNode(
    val id: String,
    val label: String,
    val enabled: Boolean,
    val icon: ImageVector
)

/** Horizontal signal-order DSP strip (tap toggles, long-press opens module panel). */
@Composable
fun ChainStrip(
    nodes: List<ChainNode>,
    onToggleNode: (String) -> Unit,
    onOpenNode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val chipShape = remember { RoundedCornerShape(SaturnShape.ChipRadius) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        nodes.forEach { node ->
            Row(
                modifier = Modifier
                    .glass(
                        cornerRadius = SaturnShape.ChipRadius,
                        selected = node.enabled,
                        glowActive = node.enabled
                    )
                    .saturnCombinedClickable(
                        shape = chipShape,
                        haptic = true,
                        onClick = { onToggleNode(node.id) },
                        onLongClick = { onOpenNode(node.id) }
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .semantics { contentDescription = "${node.label}, ${if (node.enabled) "on" else "bypassed"}" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (node.enabled) palette.textPrimary else palette.textDisabled)
                )
                Icon(
                    imageVector = node.icon,
                    contentDescription = null,
                    tint = if (node.enabled) palette.textPrimary else palette.textTertiary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = node.label,
                    style = SaturnType.Caption,
                    color = if (node.enabled) palette.textPrimary else palette.textTertiary,
                    maxLines = 1
                )
            }
        }
    }
}

enum class SaturnTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", SaturnIcons.Home),
    LIBRARY("library", "Library", SaturnIcons.Library),
    NOW_PLAYING("now_playing", "Playing", SaturnIcons.SaturnDisc),
    SOUND("sound", "Sound", SaturnIcons.Sliders),
    MORE("more", "More", SaturnIcons.More)
}

/**
 * Floating glass navigation pill (Batch U5 + U6):
 * - 64 dp tall, 16 dp horizontal margin, RoundedCornerShape(50)
 * - Nearly opaque top-to-bottom navy gradient + crisp 1 px top edge so scrolled rows never bleed through
 * - Single sliding horizontal capsule pill (40 dp tall, min 56 dp wide, no overshoot spring)
 * - 24 dp icons, optional 10 sp label only on selected tab, bass pulse lambda read inside graphicsLayer only
 */
@Composable
fun GlassNavBar(
    currentRoute: String,
    onNavigate: (SaturnTab) -> Unit,
    onOpenMore: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    bassPulse: () -> Float = { 0f },
    bassPulseEnabled: Boolean = true,
    signatureActive: Boolean = false,
    scanning: Boolean = false
) {
    val palette = SaturnTheme.palette
    val haptics = LocalHapticFeedback.current
    val tabs = SaturnTab.entries
    val activeIdx = tabs.indexOfFirst { it.route == currentRoute }.takeIf { it >= 0 } ?: 0
    val reduceMotion = SaturnTheme.reduceMotion

    val barShape = RoundedCornerShape(50)
    val barBg = remember(palette) {
        Brush.verticalGradient(
            colors = listOf(
                palette.surfaceRaised.copy(alpha = 0.96f),
                palette.base.copy(alpha = 0.99f)
            )
        )
    }

    val spinDeg = if (isPlaying && !reduceMotion) {
        val inf = rememberInfiniteTransition(label = "nav_saturn_spin")
        val deg by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Restart),
            label = "nav_spin_deg"
        )
        deg
    } else {
        0f
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(64.dp)
            .clip(barShape)
            .background(barBg)
            .border(1.dp, palette.strokeStart, barShape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val tabW = maxWidth / tabs.size
        val pillWidth = (tabW - 8.dp).coerceAtLeast(56.dp)
        val puckOffset by animateDpAsState(
            targetValue = tabW * activeIdx + (tabW - pillWidth) * 0.5f,
            animationSpec = if (reduceMotion) tween(0) else Motion.NoOvershootDp,
            label = "nav_capsule_pill"
        )

        // Single sliding horizontal capsule indicator (40 dp tall, RoundedCornerShape(50))
        Box(
            modifier = Modifier
                .offset(x = puckOffset)
                .width(pillWidth)
                .height(40.dp)
                .clip(RoundedCornerShape(50))
                .background(palette.glassStrong.copy(alpha = 0.92f))
                .border(1.dp, palette.textPrimary.copy(alpha = 0.24f), RoundedCornerShape(50))
        )

        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = tab.route == currentRoute
                val isCenter = tab == SaturnTab.NOW_PLAYING
                val iconTint by animateColorAsState(
                    targetValue = if (selected) palette.textPrimary else palette.textTertiary,
                    animationSpec = tween(Motion.NAV_TINT_MS),
                    label = "nav_tint_${tab.name}"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .saturnClickable(
                            shape = RoundedCornerShape(50),
                            role = Role.Tab,
                            onClickLabel = tab.label
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (tab == SaturnTab.MORE) onOpenMore() else onNavigate(tab)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(24.dp)
                                    .then(
                                        if (isCenter) {
                                            Modifier.graphicsLayer {
                                                val p = if (bassPulseEnabled && !reduceMotion && isPlaying) {
                                                    1f + bassPulse().coerceIn(0f, 1f) * 0.08f
                                                } else {
                                                    1f
                                                }
                                                rotationZ = spinDeg
                                                scaleX = p
                                                scaleY = p
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                            if (tab == SaturnTab.SOUND && signatureActive) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(palette.textPrimary)
                                )
                            }
                            if (tab == SaturnTab.LIBRARY && scanning) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(palette.warn)
                                )
                            }
                        }
                        if (selected) {
                            Text(
                                text = tab.label,
                                fontSize = 10.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating 58 dp MiniPlayer bar (Batch U6):
 * Nearly opaque navy gradient + crisp 1 px border, clipToBounds on title/artist column,
 * swipe up opens Now Playing, swipe left/right skips next/prev, long-press opens quick sound popover.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onLongPressSound: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val shape = remember { RoundedCornerShape(SaturnShape.MiniPlayerRadius) }
    val bgBrush = remember(palette) {
        Brush.verticalGradient(
            colors = listOf(
                palette.surfaceRaised.copy(alpha = 0.96f),
                palette.base.copy(alpha = 0.99f)
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(58.dp)
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, palette.strokeStart, shape)
            .pointerInput(Unit) {
                var accumY = 0f
                detectVerticalDragGestures(
                    onDragStart = { accumY = 0f },
                    onVerticalDrag = { _, dy ->
                        accumY += dy
                        if (accumY < -36f) {
                            accumY = 0f
                            onOpenNowPlaying()
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                var accumX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { accumX = 0f },
                    onDragEnd = {
                        if (accumX < -64f) onNext()
                        else if (accumX > 64f) onPrevious()
                        accumX = 0f
                    },
                    onDragCancel = { accumX = 0f },
                    onHorizontalDrag = { _, dx -> accumX += dx }
                )
            }
            .saturnCombinedClickable(
                shape = shape,
                onClick = onOpenNowPlaying,
                onLongClick = onLongPressSound
            )
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 9.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AlbumArtThumb(
                artUri = track.artUri,
                trackId = track.id,
                title = track.title,
                size = 40.dp,
                cornerRadius = 13.dp
            )
            Column(modifier = Modifier.weight(1f).clipToBounds()) {
                Text(
                    text = track.title,
                    style = SaturnType.BodyMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.displayArtist,
                    style = SaturnType.Caption,
                    color = palette.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .saturnClickable(
                        shape = CircleShape,
                        haptic = true,
                        role = Role.Button,
                        onClickLabel = if (isPlaying) "Pause" else "Play",
                        onClick = onTogglePlay
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) SaturnIcons.Pause else SaturnIcons.Play,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        // Thin silver progress line along bottom edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(2.dp)
                .background(palette.outline.copy(alpha = 0.45f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(palette.textPrimary)
            )
        }
    }
}

@Composable
fun AlbumArtThumb(
    artUri: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    cornerRadius: Dp = 12.dp,
    trackId: Long = 0L,
    title: String = "S"
) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(48) }
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        TrackCoverFallback(
            trackId = trackId,
            title = title,
            size = size,
            cornerRadius = cornerRadius
        )
        if (!artUri.isNullOrBlank()) {
            val req = remember(artUri, px, ctx) {
                ImageRequest.Builder(ctx)
                    .data(artUri)
                    .size(px)
                    .crossfade(120)
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(shape)
            )
        }
    }
}

/** 64 dp divider-free track row with animated 3-bar eq glyph when playing. */
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val palette = SaturnTheme.palette
    val rowShape = remember { RoundedCornerShape(16.dp) }
    val rowMod = if (isCurrent) {
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .glass(cornerRadius = 16.dp, selected = true, glowActive = isPlaying)
            .saturnClickable(shape = rowShape, onClick = onClick)
            .padding(horizontal = 12.dp)
    } else {
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(rowShape)
            .saturnClickable(shape = rowShape, onClick = onClick)
            .padding(horizontal = 12.dp)
    }

    Row(
        modifier = rowMod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            AlbumArtThumb(
                artUri = track.artUri,
                trackId = track.id,
                title = track.title,
                size = 44.dp,
                cornerRadius = 12.dp
            )
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.base.copy(alpha = 0.52f)),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingEqGlyph(animated = isPlaying)
                }
            }
        }
        Column(modifier = Modifier.weight(1f).clipToBounds()) {
            Text(
                text = track.title,
                style = SaturnType.BodyMedium,
                color = if (isCurrent) palette.textPrimary else palette.textTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.displayArtist,
                style = SaturnType.Caption,
                color = palette.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailing != null) {
            trailing()
        } else if (track.durationMs > 0L) {
            Text(
                text = formatMs(track.durationMs),
                style = SaturnType.NumeralSmall,
                color = palette.textTertiary
            )
        }
    }
}

@Composable
fun PlayingEqGlyph(animated: Boolean, modifier: Modifier = Modifier) {
    val palette = SaturnTheme.palette
    val phase = if (animated && !SaturnTheme.reduceMotion) {
        val inf = rememberInfiniteTransition(label = "eq_glyph")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = 6.283185f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "eq_glyph_p"
        )
        p
    } else {
        1.1f
    }
    Canvas(modifier = modifier.size(16.dp)) {
        val barW = 2.6.dp.toPx()
        val gap = (size.width - barW * 3f) / 2f
        val heights = listOf(
            0.35f + 0.6f * abs(sin(phase)),
            0.35f + 0.6f * abs(sin(phase + 1.8f)),
            0.35f + 0.6f * abs(sin(phase + 3.4f))
        )
        heights.forEachIndexed { idx, frac ->
            val bh = size.height * frac
            val x = idx * (barW + gap)
            drawRoundRect(
                color = palette.textPrimary,
                topLeft = Offset(x, size.height - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}

fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(java.util.Locale.US, "%d:%02d", min, sec)
}

fun formatSec(sec: Double): String = formatMs((sec.coerceAtLeast(0.0) * 1000.0).toLong())

fun formatDurationSummary(totalMs: Long): String {
    val totalMin = (totalMs / 60_000L).coerceAtLeast(0L)
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return if (hours > 0) "${hours} h ${mins} min" else "${mins} min"
}
