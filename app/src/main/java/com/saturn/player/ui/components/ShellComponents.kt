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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.saturn.player.ui.theme.SaturnTheme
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

/** Tablet / width >= 840 dp glass navigation rail (Library, Sound, Settings). */
@Composable
fun GlassNavRail(
    currentRoute: String,
    signatureActive: Boolean,
    scanning: Boolean,
    onNavigate: (SaturnTab) -> Unit,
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
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        SaturnMark(size = 38.dp, animated = false, contentDescription = "Saturn")

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SaturnTab.entries.forEach { tab ->
                val selected = tab.route == currentRoute
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(pillShape)
                        .saturnClickable(shape = pillShape, role = Role.Tab, onClickLabel = tab.label) {
                            onNavigate(tab)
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
                                modifier = Modifier.size(22.dp)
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

        Spacer(Modifier.height(24.dp))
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
