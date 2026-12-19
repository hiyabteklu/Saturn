package com.saturn.player.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.saturn.player.data.Track
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import kotlin.math.abs
import kotlin.math.sin

data class ChainNode(
    val id: String,
    val label: String,
    val enabled: Boolean,
    val icon: ImageVector
)

/** Horizontal signal-order DSP strip (tap toggles, long-press opens module panel). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChainStrip(
    nodes: List<ChainNode>,
    onToggleNode: (String) -> Unit,
    onOpenNode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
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
                    .combinedClickable(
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
    NOW_PLAYING("now_playing", "Now Playing", SaturnIcons.SaturnDisc),
    SOUND("sound", "Sound", SaturnIcons.Sliders),
    SETTINGS("settings", "Settings", SaturnIcons.Settings)
}

/** Floating glass navigation pill (64 dp tall, 20 dp side margins, sliding glass puck). */
@Composable
fun GlassNavBar(
    currentRoute: String,
    onNavigate: (SaturnTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val tabs = SaturnTab.entries
    val activeIdx = tabs.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(64.dp)
            .glass(cornerRadius = SaturnShape.NavBarRadius)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val tabW = maxWidth / tabs.size
        val puckOffset by animateDpAsState(
            targetValue = tabW * activeIdx,
            animationSpec = if (SaturnTheme.reduceMotion) tween(0) else tween(200),
            label = "nav_puck"
        )

        // Sliding glass puck behind selected tab
        Box(
            modifier = Modifier
                .offset(x = puckOffset + 4.dp)
                .width(tabW - 8.dp)
                .height(48.dp)
                .glass(cornerRadius = 24.dp, selected = true, glowActive = true)
        )

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { tab ->
                val selected = tab.route == currentRoute
                val iconSize = if (tab == SaturnTab.NOW_PLAYING) 26.dp else 21.dp
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clickable(
                            role = Role.Tab,
                            onClickLabel = tab.label
                        ) { onNavigate(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) palette.textPrimary else palette.textTertiary,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }
    }
}

/** Floating 56 dp MiniPlayer bar with thin bottom progress line and swipe-up to open Now Playing. */
@Composable
fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(56.dp)
            .glass(cornerRadius = SaturnShape.MiniPlayerRadius, selected = true)
            .pointerInput(Unit) {
                var accum = 0f
                detectVerticalDragGestures(
                    onDragStart = { accum = 0f },
                    onVerticalDrag = { _, dy ->
                        accum += dy
                        if (accum < -36f) {
                            accum = 0f
                            onOpenNowPlaying()
                        }
                    }
                )
            }
            .clickable(onClick = onOpenNowPlaying)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AlbumArtThumb(artUri = track.artUri, size = 40.dp, cornerRadius = 14.dp)
            Column(modifier = Modifier.weight(1f)) {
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
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = if (isPlaying) "Pause" else "Play") { onTogglePlay() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) SaturnIcons.Pause else SaturnIcons.Play,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        // Thin silver progress line along bottom edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(2.dp)
                .background(palette.outline.copy(alpha = 0.5f))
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
    size: androidx.compose.ui.unit.Dp = 44.dp,
    cornerRadius: androidx.compose.ui.unit.Dp = 12.dp
) {
    val palette = SaturnTheme.palette
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(palette.surfaceRaised),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = SaturnIcons.SaturnDisc,
            contentDescription = null,
            tint = palette.textTertiary.copy(alpha = 0.6f),
            modifier = Modifier.size(size * 0.48f)
        )
        if (!artUri.isNullOrBlank()) {
            AsyncImage(
                model = artUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(RoundedCornerShape(cornerRadius))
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
    val rowMod = if (isCurrent) {
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .glass(cornerRadius = 16.dp, selected = true, glowActive = isPlaying)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    } else {
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    }

    Row(
        modifier = rowMod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            AlbumArtThumb(artUri = track.artUri, size = 44.dp, cornerRadius = 12.dp)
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
        Column(modifier = Modifier.weight(1f)) {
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
