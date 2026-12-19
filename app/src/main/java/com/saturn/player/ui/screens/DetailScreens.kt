package com.saturn.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saturn.player.data.Track
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassIconButton
import androidx.compose.foundation.shape.RoundedCornerShape
import com.saturn.player.ui.components.TrackRow
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType

/** Reusable Album / Artist / Folder / Playlist detail screen with M3U export and reorder controls. */
@Composable
fun GroupDetailScreen(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    currentTrack: Track?,
    isPlaying: Boolean,
    isPlaylist: Boolean,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onShufflePlay: (List<Track>) -> Unit,
    onExportM3u: ((List<Track>) -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: ((Track) -> Unit)? = null,
    onMoveTrack: ((from: Int, to: Int) -> Unit)? = null,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding() + SaturnSpace.md,
                start = SaturnSpace.lg,
                end = SaturnSpace.lg
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassIconButton(onClick = onBack, contentDescription = "Back") {
                Icon(SaturnIcons.Back, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = SaturnType.TitleLarge, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = SaturnType.Caption, color = palette.textTertiary)
            }
            if (isPlaylist && onDeletePlaylist != null) {
                GlassIconButton(onClick = onDeletePlaylist, contentDescription = "Delete playlist") {
                    Icon(SaturnIcons.Trash, contentDescription = null, tint = palette.danger, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassChip("Play All", selected = true, onClick = {
                tracks.firstOrNull()?.let { onPlayTrack(it, tracks) }
            })
            GlassChip("Shuffle", selected = false, onClick = { onShufflePlay(tracks) })
            if (isPlaylist && onExportM3u != null && tracks.isNotEmpty()) {
                GlassChip("Export M3U", selected = false, onClick = { onExportM3u(tracks) })
            }
        }
        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xxl),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(tracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                TrackRow(
                    track = track,
                    isCurrent = currentTrack?.id == track.id,
                    isPlaying = isPlaying,
                    onClick = { onPlayTrack(track, tracks) },
                    trailing = if (isPlaylist) {
                        {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (onMoveTrack != null && idx > 0) {
                                    Text(
                                        "UP",
                                        style = SaturnType.LabelCaps,
                                        color = palette.textSecondary,
                                        modifier = Modifier.saturnClickable(shape = RoundedCornerShape(6.dp)) { onMoveTrack(idx, idx - 1) }.padding(6.dp)
                                    )
                                }
                                if (onRemoveFromPlaylist != null) {
                                    Icon(
                                        SaturnIcons.Close,
                                        contentDescription = "Remove ${track.title}",
                                        tint = palette.textTertiary,
                                        modifier = Modifier.size(20.dp).saturnClickable(shape = RoundedCornerShape(6.dp)) { onRemoveFromPlaylist(track) }
                                    )
                                }
                            }
                        }
                    } else null
                )
            }
        }
    }
}
