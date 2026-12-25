package com.saturn.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.saturn.player.data.PlaylistSummary
import com.saturn.player.data.Track
import com.saturn.player.ui.components.AlbumArtThumb
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassIconButton
import com.saturn.player.ui.components.GlassPanel
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.DialogProperties
import com.saturn.player.ui.components.TrackRow
import com.saturn.player.ui.components.glass
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    TRACKS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders"),
    PLAYLISTS("Playlists")
}

/**
 * Library screen (docs/DESIGN.md §7):
 * Large glass search field, segmented glass tabs, alphabet fast-scroller rail,
 * and automatic two-pane layout on wide/tablet screens (>= 840 dp).
 */
@Composable
fun LibraryScreen(
    tracks: List<Track>,
    playlists: List<PlaylistSummary>,
    currentTrack: Track?,
    isPlaying: Boolean,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onEnqueue: (Track) -> Unit,
    onOpenGroup: (type: String, key: String, title: String) -> Unit,
    onOpenPlaylist: (PlaylistSummary) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRequestImportM3u: () -> Unit,
    onRescan: () -> Unit,
    recentlyAddedCount: Int = 0,
    onOpenFavourites: () -> Unit = {},
    onOpenRecentlyAdded: () -> Unit = {},
    initialTab: Int = 0,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, LibraryFilter.entries.lastIndex)) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var selectedTwoPaneGroup by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }

    val filteredTracks = remember(tracks, query) {
        if (query.isBlank()) tracks
        else tracks.filter {
            it.title.contains(query, true) ||
                it.displayArtist.contains(query, true) ||
                it.displayAlbum.contains(query, true)
        }
    }
    val listState = rememberLazyListState()
    val alphaBuckets = remember(filteredTracks) {
        val map = mutableMapOf<Char, Int>()
        filteredTracks.forEachIndexed { idx, t ->
            val ch = t.title.firstOrNull()?.uppercaseChar() ?: '#'
            val key = if (ch in 'A'..'Z') ch else '#'
            if (key !in map) map[key] = idx
        }
        map
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTablet = maxWidth >= 840.dp

        val mainColumn: @Composable (Modifier) -> Unit = { mod ->
            Column(
                modifier = mod
                    .padding(
                        top = contentPadding.calculateTopPadding() + SaturnSpace.md,
                        start = SaturnSpace.lg,
                        end = SaturnSpace.lg
                    )
            ) {
                // Large glass search field in top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(cornerRadius = 18.dp)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = SaturnIcons.Search,
                        contentDescription = "Search library",
                        tint = palette.textTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Search songs, albums, artists", style = SaturnType.Body, color = palette.textTertiary)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = SaturnType.Body.copy(color = palette.textPrimary),
                            cursorBrush = SolidColor(palette.textPrimary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            imageVector = SaturnIcons.Close,
                            contentDescription = "Clear search",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(20.dp).saturnClickable(shape = RoundedCornerShape(8.dp)) { query = "" }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Segmented glass tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryFilter.entries.forEachIndexed { idx, tab ->
                        GlassChip(
                            text = tab.label,
                            selected = activeTab == idx,
                            onClick = { activeTab = idx }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                val tab = LibraryFilter.entries[activeTab]
                val bottomPad = contentPadding.calculateBottomPadding() + SaturnSpace.xxl

                when (tab) {
                    LibraryFilter.TRACKS -> {
                        if (filteredTracks.isEmpty()) {
                            EmptyLibraryCard("No matching tracks found.", onRescan)
                        } else {
                            Box(modifier = Modifier.weight(1f)) {
                                LazyColumn(
                                    state = listState,
                                    contentPadding = PaddingValues(bottom = bottomPad, end = 18.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(filteredTracks, key = { it.id }) { track ->
                                        TrackRow(
                                            track = track,
                                            isCurrent = currentTrack?.id == track.id,
                                            isPlaying = isPlaying,
                                            onClick = { onPlayTrack(track, filteredTracks) },
                                            trailing = {
                                                Icon(
                                                    imageVector = SaturnIcons.Plus,
                                                    contentDescription = "Add ${track.title} to queue",
                                                    tint = palette.textTertiary,
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .saturnClickable(shape = RoundedCornerShape(8.dp)) { onEnqueue(track) }
                                                )
                                            }
                                        )
                                    }
                                }

                                // Alphabet fast-scroller thin glass rail
                                if (alphaBuckets.size > 4) {
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(bottom = bottomPad.coerceAtMost(120.dp))
                                            .glass(cornerRadius = 10.dp)
                                            .padding(vertical = 4.dp, horizontal = 3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        alphaBuckets.keys.sorted().take(18).forEach { letter ->
                                            Text(
                                                text = letter.toString(),
                                                style = SaturnType.LabelCaps,
                                                color = palette.textTertiary,
                                                modifier = Modifier
                                                    .saturnClickable(shape = RoundedCornerShape(6.dp)) {
                                                        alphaBuckets[letter]?.let { idx ->
                                                            scope.launch { listState.scrollToItem(idx) }
                                                        }
                                                    }
                                                    .padding(vertical = 1.dp, horizontal = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LibraryFilter.ALBUMS -> {
                        val groups = remember(filteredTracks) {
                            filteredTracks.groupBy { it.displayAlbum }.entries.sortedBy { it.key.lowercase() }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = bottomPad),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(groups, key = { it.key }) { (album, list) ->
                                GroupRow(
                                    title = album,
                                    subtitle = "${list.firstOrNull()?.displayArtist ?: ""} · ${list.size} tracks",
                                    artUri = list.firstOrNull()?.artUri,
                                    icon = SaturnIcons.Album,
                                    onClick = {
                                        if (isTablet) selectedTwoPaneGroup = album to list
                                        else onOpenGroup("album", album, album)
                                    }
                                )
                            }
                        }
                    }

                    LibraryFilter.ARTISTS -> {
                        val groups = remember(filteredTracks) {
                            filteredTracks.groupBy { it.displayArtist }.entries.sortedBy { it.key.lowercase() }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = bottomPad),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(groups, key = { it.key }) { (artist, list) ->
                                GroupRow(
                                    title = artist,
                                    subtitle = "${list.size} tracks",
                                    artUri = list.firstOrNull()?.artUri,
                                    icon = SaturnIcons.Artist,
                                    onClick = {
                                        if (isTablet) selectedTwoPaneGroup = artist to list
                                        else onOpenGroup("artist", artist, artist)
                                    }
                                )
                            }
                        }
                    }

                    LibraryFilter.FOLDERS -> {
                        val groups = remember(filteredTracks) {
                            filteredTracks.groupBy { it.folderPath.ifBlank { "Device" } }
                                .entries.sortedBy { it.key.lowercase() }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = bottomPad),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(groups, key = { it.key }) { (path, list) ->
                                val name = path.substringAfterLast('/').ifBlank { path }
                                GroupRow(
                                    title = name,
                                    subtitle = "${list.size} tracks",
                                    artUri = null,
                                    icon = SaturnIcons.Folder,
                                    onClick = {
                                        if (isTablet) selectedTwoPaneGroup = name to list
                                        else onOpenGroup("folder", path, name)
                                    }
                                )
                            }
                        }
                    }

                    LibraryFilter.PLAYLISTS -> {
                        val favTracks = remember(tracks) { tracks.filter { it.isFavourite } }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassChip("New Playlist", selected = true, onClick = { showCreatePlaylist = true })
                            GlassChip("Import M3U", selected = false, onClick = onRequestImportM3u)
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = bottomPad),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "virtual_favourites") {
                                GroupRow(
                                    title = "Favourites",
                                    subtitle = "${favTracks.size} tracks",
                                    artUri = null,
                                    icon = SaturnIcons.HeartFilled,
                                    onClick = {
                                        if (isTablet) selectedTwoPaneGroup = "Favourites" to favTracks
                                        else onOpenFavourites()
                                    }
                                )
                            }
                            item(key = "virtual_recently_added") {
                                val recentList = remember(tracks) { tracks.sortedByDescending { it.id }.take(50) }
                                GroupRow(
                                    title = "Recently added",
                                    subtitle = "${recentlyAddedCount.takeIf { it > 0 } ?: recentList.size} tracks",
                                    artUri = null,
                                    icon = SaturnIcons.Timer,
                                    onClick = {
                                        if (isTablet) selectedTwoPaneGroup = "Recently added" to recentList
                                        else onOpenRecentlyAdded()
                                    }
                                )
                            }
                            items(playlists, key = { it.id }) { pl ->
                                GroupRow(
                                    title = pl.name,
                                    subtitle = "${pl.trackCount} tracks",
                                    artUri = null,
                                    icon = SaturnIcons.Playlist,
                                    onClick = { onOpenPlaylist(pl) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isTablet) {
            Row(modifier = Modifier.fillMaxSize()) {
                mainColumn(Modifier.weight(0.55f).fillMaxHeight())
                Box(
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxHeight()
                        .padding(
                            top = contentPadding.calculateTopPadding() + SaturnSpace.md,
                            bottom = contentPadding.calculateBottomPadding() + SaturnSpace.lg,
                            end = SaturnSpace.lg
                        )
                ) {
                    val grp = selectedTwoPaneGroup
                    GlassPanel(modifier = Modifier.fillMaxSize()) {
                        if (grp == null) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Select an album, artist, or folder", style = SaturnType.Body, color = palette.textTertiary)
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Text(grp.first, style = SaturnType.Title, color = palette.textPrimary)
                                Spacer(Modifier.height(10.dp))
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    items(grp.second, key = { "tp_${it.id}" }) { t ->
                                        TrackRow(
                                            track = t,
                                            isCurrent = currentTrack?.id == t.id,
                                            isPlaying = isPlaying,
                                            onClick = { onPlayTrack(t, grp.second) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            mainColumn(Modifier.fillMaxSize())
        }
    }

    if (showCreatePlaylist) {
        var name by remember { mutableStateOf("") }
        Dialog(
            onDismissRequest = { showCreatePlaylist = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showCreatePlaylist = false }
                    )
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    cornerRadius = SaturnShape.PanelRadius
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("New playlist", style = SaturnType.Title, color = palette.textPrimary)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glass(cornerRadius = 14.dp)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            if (name.isEmpty()) Text("Playlist name", style = SaturnType.Body, color = palette.textTertiary)
                            BasicTextField(
                                value = name,
                                onValueChange = { name = it },
                                singleLine = true,
                                textStyle = SaturnType.Body.copy(color = palette.textPrimary),
                                cursorBrush = SolidColor(palette.textPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            GlassChip("Cancel", selected = false, onClick = { showCreatePlaylist = false })
                            Spacer(Modifier.width(8.dp))
                            GlassChip("Create", selected = true, onClick = {
                                if (name.isNotBlank()) onCreatePlaylist(name)
                                showCreatePlaylist = false
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupRow(
    title: String,
    subtitle: String,
    artUri: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val palette = SaturnTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(cornerRadius = 18.dp)
            .saturnClickable(shape = RoundedCornerShape(18.dp), onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (artUri != null) {
            AlbumArtThumb(artUri = artUri, size = 46.dp, cornerRadius = 12.dp)
        } else {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(palette.surfaceRaised, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = palette.textTitle, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = SaturnType.BodyMedium, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = SaturnType.Caption, color = palette.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(SaturnIcons.ChevronRight, contentDescription = null, tint = palette.textTertiary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun EmptyLibraryCard(message: String, onRescan: () -> Unit) {
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            com.saturn.player.ui.components.SaturnEmptyState(
                message = message,
                action = { GlassChip("Scan Device Music", selected = true, onClick = onRescan) }
            )
        }
    }
}
