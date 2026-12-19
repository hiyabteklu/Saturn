package com.saturn.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.saturn.player.data.OutputClass
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import com.saturn.player.ui.theme.SaturnType

/** Glass top bar (64 dp) that turns into a frosted panel once content scrolls underneath. */
@Composable
fun GlassTopBar(
    title: String,
    scrolled: Boolean,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector = SaturnIcons.Menu,
    leadingContentDescription: String = "Open menu",
    onLeadingClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val palette = SaturnTheme.palette
    val containerMod = if (scrolled) {
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(
                Brush.verticalGradient(
                    listOf(palette.surfaceRaised.copy(alpha = 0.94f), palette.base.copy(alpha = 0.90f))
                )
            )
            .padding(horizontal = 12.dp)
    } else {
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(Color.Transparent)
            .padding(horizontal = 12.dp)
    }

    Row(
        modifier = containerMod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onLeadingClick != null) {
            GlassIconButton(
                size = 40.dp,
                onClick = onLeadingClick,
                contentDescription = leadingContentDescription
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = palette.textPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Text(
            text = title,
            style = SaturnType.Title,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** Tablet / width >= 840 dp glass navigation rail with 56x40 capsule pill indicator (U5). */
@Composable
fun GlassNavRail(
    currentRoute: String,
    signatureActive: Boolean,
    scanning: Boolean,
    onNavigate: (SaturnTab) -> Unit,
    onOpenMore: () -> Unit,
    onOpenDrawer: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val pillShape = RoundedCornerShape(50)
    Column(
        modifier = modifier
            .width(84.dp)
            .fillMaxHeight()
            .padding(
                top = contentPadding.calculateTopPadding() + 12.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
                start = 12.dp
            )
            .clip(RoundedCornerShape(SaturnShape.PanelRadius))
            .background(
                Brush.verticalGradient(
                    listOf(palette.surfaceRaised.copy(alpha = 0.96f), palette.base.copy(alpha = 0.99f))
                )
            )
            .border(1.dp, palette.strokeStart, RoundedCornerShape(SaturnShape.PanelRadius))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        GlassIconButton(size = 42.dp, onClick = onOpenDrawer, contentDescription = "Open drawer") {
            Icon(SaturnIcons.Menu, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SaturnTab.entries.forEach { tab ->
                val selected = tab.route == currentRoute
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(pillShape)
                        .saturnClickable(shape = pillShape, role = Role.Tab, onClickLabel = tab.label) {
                            if (tab == SaturnTab.MORE) onOpenMore() else onNavigate(tab)
                        }
                        .padding(vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 56.dp, height = 40.dp)
                            .clip(pillShape)
                            .background(if (selected) palette.glassStrong.copy(alpha = 0.92f) else Color.Transparent)
                            .then(
                                if (selected) Modifier.border(1.dp, palette.textPrimary.copy(alpha = 0.24f), pillShape)
                                else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) palette.textPrimary else palette.textTertiary,
                                modifier = Modifier.size(24.dp)
                            )
                            if (tab == SaturnTab.SOUND && signatureActive) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(palette.textPrimary)
                                )
                            }
                            if (tab == SaturnTab.LIBRARY && scanning) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(palette.warn)
                                )
                            }
                        }
                    }
                    if (selected) {
                        Text(
                            text = tab.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        SaturnMark(size = 38.dp, animated = false, contentDescription = null)
    }
}

enum class DrawerAction {
    SONGS, ALBUMS, ARTISTS, GENRES, FOLDERS, PLAYLISTS,
    FAVOURITES, RECENTLY_ADDED, RECENTLY_PLAYED, MOST_PLAYED,
    EQUALIZER, SIGNATURE, EFFECTS, OUTPUT_PROFILES,
    SLEEP_TIMER, WIFI_TRANSFER, SCAN_LIBRARY, BACKUP_RESTORE,
    SETTINGS, ABOUT, QUIT
}

/**
 * Left glass ModalNavigationDrawer panel (304 dp).
 * Accepts [bassPulse] lambda so reading pulse inside graphicsLayer never recomposes the drawer.
 */
@Composable
fun SaturnDrawerContent(
    selectedAction: DrawerAction?,
    trackCount: Int,
    totalDurationMs: Long,
    playlistCount: Int,
    favouriteCount: Int,
    wifiAddress: String?,
    bassPulse: () -> Float,
    contentPadding: PaddingValues,
    onSelect: (DrawerAction) -> Unit
) {
    val palette = SaturnTheme.palette
    val scroll = rememberScrollState()
    val tiltFromScroll = (scroll.value / 120f).coerceIn(0f, 8f)

    Column(
        modifier = Modifier
            .width(304.dp)
            .fillMaxHeight()
            .background(if (palette.isLight) palette.surfaceRaised.copy(alpha = 0.98f) else SaturnTokens.Navy900.copy(alpha = 0.97f))
            .verticalScroll(scroll)
            .padding(
                top = contentPadding.calculateTopPadding() + SaturnSpace.lg,
                bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xl,
                start = SaturnSpace.lg,
                end = SaturnSpace.lg
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = SaturnSpace.md),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    val s = 1f + bassPulse().coerceIn(0f, 1f) * 0.03f
                    scaleX = s
                    scaleY = s
                }
            ) {
                SaturnMark(
                    size = 112.dp,
                    animated = true,
                    tiltOffsetDeg = tiltFromScroll,
                    contentDescription = "Saturn"
                )
            }
            Text("SATURN", style = SaturnType.TitleLarge, color = palette.textPrimary)
            Text(
                "$trackCount tracks · ${formatDurationSummary(totalDurationMs)}",
                style = SaturnType.Caption,
                color = palette.textTertiary
            )
        }

        DrawerDivider("Library")
        DrawerItem("Songs", SaturnIcons.AudioFile, trackCount.toString(), selectedAction == DrawerAction.SONGS) { onSelect(DrawerAction.SONGS) }
        DrawerItem("Albums", SaturnIcons.Album, null, selectedAction == DrawerAction.ALBUMS) { onSelect(DrawerAction.ALBUMS) }
        DrawerItem("Artists", SaturnIcons.Artist, null, selectedAction == DrawerAction.ARTISTS) { onSelect(DrawerAction.ARTISTS) }
        DrawerItem("Genres", SaturnIcons.Genre, null, selectedAction == DrawerAction.GENRES) { onSelect(DrawerAction.GENRES) }
        DrawerItem("Folders", SaturnIcons.Folder, null, selectedAction == DrawerAction.FOLDERS) { onSelect(DrawerAction.FOLDERS) }
        DrawerItem("Playlists", SaturnIcons.Playlist, playlistCount.toString(), selectedAction == DrawerAction.PLAYLISTS) { onSelect(DrawerAction.PLAYLISTS) }
        DrawerItem("Favourites", SaturnIcons.Heart, favouriteCount.toString(), selectedAction == DrawerAction.FAVOURITES) { onSelect(DrawerAction.FAVOURITES) }
        DrawerItem("Recently added", SaturnIcons.Plus, null, selectedAction == DrawerAction.RECENTLY_ADDED) { onSelect(DrawerAction.RECENTLY_ADDED) }
        DrawerItem("Recently played", SaturnIcons.Timer, null, selectedAction == DrawerAction.RECENTLY_PLAYED) { onSelect(DrawerAction.RECENTLY_PLAYED) }
        DrawerItem("Most played", SaturnIcons.Star, null, selectedAction == DrawerAction.MOST_PLAYED) { onSelect(DrawerAction.MOST_PLAYED) }

        DrawerDivider("Sound")
        DrawerItem("Equalizer", SaturnIcons.Equalizer, null, selectedAction == DrawerAction.EQUALIZER) { onSelect(DrawerAction.EQUALIZER) }
        DrawerItem("Signature", SaturnIcons.Sparkles, null, selectedAction == DrawerAction.SIGNATURE) { onSelect(DrawerAction.SIGNATURE) }
        DrawerItem("Effects", SaturnIcons.Sliders, null, selectedAction == DrawerAction.EFFECTS) { onSelect(DrawerAction.EFFECTS) }
        DrawerItem("Output profiles", SaturnIcons.Headphones, null, selectedAction == DrawerAction.OUTPUT_PROFILES) { onSelect(DrawerAction.OUTPUT_PROFILES) }

        DrawerDivider("Tools")
        DrawerItem("Sleep timer", SaturnIcons.Timer, null, selectedAction == DrawerAction.SLEEP_TIMER) { onSelect(DrawerAction.SLEEP_TIMER) }
        DrawerItem("Wi-Fi transfer", SaturnIcons.Wifi, wifiAddress, selectedAction == DrawerAction.WIFI_TRANSFER) { onSelect(DrawerAction.WIFI_TRANSFER) }
        DrawerItem("Scan library", SaturnIcons.Scan, null, selectedAction == DrawerAction.SCAN_LIBRARY) { onSelect(DrawerAction.SCAN_LIBRARY) }
        DrawerItem("Backup / Restore", SaturnIcons.Backup, null, selectedAction == DrawerAction.BACKUP_RESTORE) { onSelect(DrawerAction.BACKUP_RESTORE) }

        DrawerDivider("App")
        DrawerItem("Settings", SaturnIcons.Settings, null, selectedAction == DrawerAction.SETTINGS) { onSelect(DrawerAction.SETTINGS) }
        DrawerItem("About", SaturnIcons.Info, null, selectedAction == DrawerAction.ABOUT) { onSelect(DrawerAction.ABOUT) }
        DrawerItem("Quit", SaturnIcons.Power, null, false) { onSelect(DrawerAction.QUIT) }
    }
}

@Composable
private fun DrawerDivider(title: String) {
    val palette = SaturnTheme.palette
    Column(modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.outline.copy(alpha = 0.45f))
        )
        Spacer(Modifier.height(10.dp))
        Text(
            title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textTertiary,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = SaturnTheme.palette
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .then(
                if (selected) Modifier.glass(cornerRadius = 12.dp, selected = true, glowActive = false)
                else Modifier.clip(shape)
            )
            .saturnClickable(shape = shape, onClick = onClick)
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) palette.textPrimary else Color.Transparent)
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) palette.textPrimary else palette.textSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            color = if (selected) palette.textPrimary else palette.textTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                style = SaturnType.NumeralSmall,
                color = palette.textTertiary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SaturnModalScrimDialog(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .background(Color.Black.copy(alpha = 0.56f))
                .saturnClickable(onClick = onDismiss)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            // Stop backdrop dismissal clicks inside the card
            Box(modifier = Modifier.saturnClickable(onClick = {})) {
                content()
            }
        }
    }
}

/** Glass "More" sheet grid with guaranteed >= 50% dim scrim. */
@Composable
fun MoreSheetDialog(
    onDismiss: () -> Unit,
    onSelect: (DrawerAction) -> Unit
) {
    val palette = SaturnTheme.palette
    val items = listOf(
        DrawerAction.PLAYLISTS to Pair("Playlists", SaturnIcons.Playlist),
        DrawerAction.FAVOURITES to Pair("Favourites", SaturnIcons.Heart),
        DrawerAction.RECENTLY_ADDED to Pair("Recent", SaturnIcons.Plus),
        DrawerAction.MOST_PLAYED to Pair("Most Played", SaturnIcons.Star),
        DrawerAction.FOLDERS to Pair("Folders", SaturnIcons.Folder),
        DrawerAction.SLEEP_TIMER to Pair("Sleep Timer", SaturnIcons.Timer),
        DrawerAction.WIFI_TRANSFER to Pair("Wi-Fi", SaturnIcons.Wifi),
        DrawerAction.OUTPUT_PROFILES to Pair("Outputs", SaturnIcons.Headphones),
        DrawerAction.SETTINGS to Pair("Settings", SaturnIcons.Settings),
        DrawerAction.ABOUT to Pair("About", SaturnIcons.Info)
    )

    SaturnModalScrimDialog(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SaturnShape.PanelRadius))
                .background(
                    Brush.verticalGradient(
                        listOf(palette.surfaceRaised.copy(alpha = 0.97f), palette.base.copy(alpha = 0.99f))
                    )
                )
                .border(1.dp, palette.strokeStart, RoundedCornerShape(SaturnShape.PanelRadius))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("More", style = SaturnType.Title, color = palette.textPrimary)
                GlassIconButton(size = 34.dp, onClick = onDismiss, contentDescription = "Close more menu") {
                    Icon(SaturnIcons.Close, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                }
            }
            items.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (action, meta) ->
                        val cardShape = RoundedCornerShape(16.dp)
                        GlassPanel(
                            modifier = Modifier
                                .weight(1f)
                                .saturnClickable(shape = cardShape, haptic = true) {
                                    onDismiss()
                                    onSelect(action)
                                },
                            cornerRadius = 16.dp,
                            contentPadding = 13.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(meta.second, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = meta.first,
                                    style = SaturnType.BodyMedium,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Quick sound popover triggered by long-pressing the MiniPlayer. */
@Composable
fun MiniPlayerSoundPopover(
    outputClass: OutputClass,
    signatureActive: Boolean,
    abBypass: Boolean,
    onToggleAb: () -> Unit,
    onApplySignature: () -> Unit,
    onOpenSound: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = SaturnTheme.palette
    SaturnModalScrimDialog(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SaturnShape.PanelRadius))
                .background(
                    Brush.verticalGradient(
                        listOf(palette.surfaceRaised.copy(alpha = 0.97f), palette.base.copy(alpha = 0.99f))
                    )
                )
                .border(1.dp, palette.strokeStart, RoundedCornerShape(SaturnShape.PanelRadius))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Quick sound", style = SaturnType.Title, color = palette.textPrimary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Output", style = SaturnType.Body, color = palette.textSecondary)
                Text(outputClass.label, style = SaturnType.BodyMedium, color = palette.textPrimary)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    text = if (abBypass) "A/B: Bypass" else "A/B: Signature",
                    selected = !abBypass,
                    onClick = onToggleAb,
                    modifier = Modifier.weight(1f)
                )
                GlassChip(
                    text = if (signatureActive) "Re-apply" else "Apply Sig",
                    selected = signatureActive,
                    onClick = { onApplySignature(); onDismiss() },
                    modifier = Modifier.weight(1f)
                )
            }
            GlassChip(text = "Open Sound Studio", selected = false, onClick = { onDismiss(); onOpenSound() })
        }
    }
}

/** Quit confirmation dialog stopping playback and the service cleanly. */
@Composable
fun QuitConfirmDialog(
    onCancel: () -> Unit,
    onConfirmQuit: () -> Unit
) {
    val palette = SaturnTheme.palette
    SaturnModalScrimDialog(onDismiss = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SaturnShape.PanelRadius))
                .background(
                    Brush.verticalGradient(
                        listOf(palette.surfaceRaised.copy(alpha = 0.97f), palette.base.copy(alpha = 0.99f))
                    )
                )
                .border(1.dp, palette.strokeStart, RoundedCornerShape(SaturnShape.PanelRadius))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Quit Saturn", style = SaturnType.Title, color = palette.textPrimary)
            Text(
                "Stop playback and shut down the audio service?",
                style = SaturnType.Body,
                color = palette.textSecondary
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                GlassChip("Cancel", selected = false, onClick = onCancel)
                Spacer(Modifier.width(10.dp))
                GlassChip("Quit", selected = true, onClick = onConfirmQuit)
            }
        }
    }
}

/** Simple glass info dialog with >= 50% dim scrim. */
@Composable
fun GlassInfoDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val palette = SaturnTheme.palette
    SaturnModalScrimDialog(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SaturnShape.PanelRadius))
                .background(
                    Brush.verticalGradient(
                        listOf(palette.surfaceRaised.copy(alpha = 0.97f), palette.base.copy(alpha = 0.99f))
                    )
                )
                .border(1.dp, palette.strokeStart, RoundedCornerShape(SaturnShape.PanelRadius))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SaturnMark(size = 84.dp, animated = true, contentDescription = null)
            Text(title, style = SaturnType.Title, color = palette.textPrimary)
            Text(body, style = SaturnType.Body, color = palette.textSecondary, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassChip("Close", selected = false, onClick = onDismiss)
                if (actionLabel != null && onAction != null) {
                    GlassChip(actionLabel, selected = true, onClick = { onAction(); onDismiss() })
                }
            }
        }
    }
}
