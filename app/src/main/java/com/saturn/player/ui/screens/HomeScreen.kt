package com.saturn.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saturn.player.data.PlaylistSummary
import com.saturn.player.data.Track
import com.saturn.player.ui.components.AlbumArtThumb
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassIconButton
import com.saturn.player.ui.components.GlassPanel
import androidx.compose.foundation.shape.RoundedCornerShape
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType

/**
 * Greeting-less Home screen (docs/DESIGN.md §7):
 * Continue listening card, Recently added row, Most played row, Playlists row (140 dp art cards).
 */
@Composable
fun HomeScreen(
    currentTrack: Track?,
    isPlaying: Boolean,
    recentlyAdded: List<Track>,
    mostPlayed: List<Track>,
    playlists: List<PlaylistSummary>,
    totalTracks: Int,
    scanning: Boolean,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenPlaylist: (PlaylistSummary) -> Unit,
    onOpenLibrary: () -> Unit,
    onRescan: () -> Unit,
    onOpenDrawer: () -> Unit = {},
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + SaturnSpace.lg,
            bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xxl,
            start = SaturnSpace.lg,
            end = SaturnSpace.lg
        ),
        verticalArrangement = Arrangement.spacedBy(SaturnSpace.xl)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassIconButton(size = 40.dp, onClick = onOpenDrawer, contentDescription = "Open menu") {
                        Icon(SaturnIcons.Menu, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(19.dp))
                    }
                    com.saturn.player.ui.components.SaturnMark(
                        size = 44.dp,
                        animated = true,
                        contentDescription = null
                    )
                    Text(
                        text = "SATURN",
                        style = SaturnType.Title,
                        color = palette.textPrimary
                    )
                }
                GlassChip(
                    text = if (scanning) "Scanning" else "$totalTracks tracks",
                    selected = scanning,
                    onClick = onRescan
                )
            }
        }

        // Continue listening card
        item {
            if (currentTrack != null) {
                GlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .saturnClickable(shape = RoundedCornerShape(SaturnShape.PanelRadius), bigCard = true, onClick = onOpenNowPlaying),
                    cornerRadius = SaturnShape.PanelRadius,
                    selected = true,
                    glowActive = isPlaying
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AlbumArtThumb(artUri = currentTrack.artUri, size = 76.dp, cornerRadius = 18.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("CONTINUE LISTENING", style = SaturnType.LabelCaps, color = palette.textTertiary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = currentTrack.title,
                                style = SaturnType.Title,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentTrack.displayArtist,
                                style = SaturnType.Caption,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        GlassIconButton(
                            size = 48.dp,
                            active = isPlaying,
                            onClick = onTogglePlayPause,
                            contentDescription = if (isPlaying) "Pause" else "Play"
                        ) {
                            Icon(
                                imageVector = if (isPlaying) SaturnIcons.Pause else SaturnIcons.Play,
                                contentDescription = null,
                                tint = palette.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                GlassPanel(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = SaturnShape.PanelRadius
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("LIBRARY READY", style = SaturnType.LabelCaps, color = palette.textTertiary)
                        Text(
                            text = if (totalTracks == 0) "Scan your device music to start listening." else "Pick a track from Library to begin.",
                            style = SaturnType.Body,
                            color = palette.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassChip(
                                text = if (scanning) "Scanning..." else "Scan Music",
                                selected = true,
                                onClick = onRescan
                            )
                            GlassChip(
                                text = "Open Library",
                                selected = false,
                                onClick = onOpenLibrary
                            )
                        }
                    }
                }
            }
        }

        // Recently added row
        if (recentlyAdded.isNotEmpty()) {
            item {
                SectionRowHeader("RECENTLY ADDED")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentlyAdded, key = { "recent_${it.id}" }) { track ->
                        ArtCaptionCard(
                            title = track.title,
                            subtitle = track.displayArtist,
                            artUri = track.artUri,
                            onClick = { onPlayTrack(track, recentlyAdded) }
                        )
                    }
                }
            }
        }

        // Most played row
        if (mostPlayed.isNotEmpty()) {
            item {
                SectionRowHeader("MOST PLAYED")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(mostPlayed, key = { "top_${it.id}" }) { track ->
                        ArtCaptionCard(
                            title = track.title,
                            subtitle = "${track.playCount} plays",
                            artUri = track.artUri,
                            onClick = { onPlayTrack(track, mostPlayed) }
                        )
                    }
                }
            }
        }

        // Playlists row
        item {
            SectionRowHeader("PLAYLISTS")
            Spacer(Modifier.height(10.dp))
            if (playlists.isEmpty()) {
                GlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .saturnClickable(shape = RoundedCornerShape(SaturnShape.PanelRadius), onClick = onOpenLibrary),
                    cornerRadius = SaturnShape.PanelRadius
                ) {
                    Text(
                        text = "No playlists yet. Create one or import M3U in Library.",
                        style = SaturnType.Caption,
                        color = palette.textTertiary
                    )
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(playlists, key = { "pl_${it.id}" }) { pl ->
                        GlassPanel(
                            modifier = Modifier
                                .width(152.dp)
                                .saturnClickable(shape = RoundedCornerShape(20.dp), bigCard = true) { onOpenPlaylist(pl) },
                            cornerRadius = 20.dp,
                            contentPadding = 12.dp
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier.size(36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = SaturnIcons.Playlist,
                                        contentDescription = null,
                                        tint = palette.textTitle,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Text(
                                    text = pl.name,
                                    style = SaturnType.BodyMedium,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${pl.trackCount} tracks",
                                    style = SaturnType.Caption,
                                    color = palette.textTertiary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionRowHeader(title: String) {
    val palette = SaturnTheme.palette
    Text(text = title, style = SaturnType.LabelCaps, color = palette.textTertiary)
}

@Composable
private fun ArtCaptionCard(
    title: String,
    subtitle: String,
    artUri: String?,
    onClick: () -> Unit
) {
    val palette = SaturnTheme.palette
    GlassPanel(
        modifier = Modifier
            .width(152.dp)
            .saturnClickable(shape = RoundedCornerShape(22.dp), bigCard = true, onClick = onClick),
        cornerRadius = 22.dp,
        contentPadding = 6.dp
    ) {
        Column {
            AlbumArtThumb(artUri = artUri, size = 140.dp, cornerRadius = 16.dp, title = title)
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                Text(
                    text = title,
                    style = SaturnType.BodyMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = SaturnType.Caption,
                    color = palette.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
