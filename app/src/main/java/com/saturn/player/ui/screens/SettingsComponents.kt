package com.saturn.player.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassIconButton
import com.saturn.player.ui.components.GlassPanel
import com.saturn.player.ui.components.GlassSlider
import com.saturn.player.ui.components.GlassSwitch
import com.saturn.player.ui.components.glass
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.components.saturnCombinedClickable
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType

@Composable
fun SettingSectionHeader(title: String) {
    val palette = SaturnTheme.palette
    val friendly = remember(title) {
        val lower = title.lowercase()
        lower.replaceFirstChar { it.uppercase() }
    }
    Text(
        text = friendly,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.textTertiary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp)
    )
}

@Composable
private fun SettingRowFrame(
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val mod = if (highlighted) {
        modifier
            .fillMaxWidth()
            .glass(cornerRadius = 14.dp, selected = true, glowActive = true)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    } else {
        modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    }
    Box(modifier = mod) { content() }
}

@Composable
fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    highlighted: Boolean = false
) {
    val palette = SaturnTheme.palette
    val shape = RoundedCornerShape(14.dp)
    SettingRowFrame(highlighted = highlighted) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .saturnClickable(shape = shape, role = Role.Switch, onClickLabel = title) {
                    onCheckedChange(!checked)
                }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .semantics { contentDescription = "$title. $subtitle" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = palette.textTertiary)
            }
            GlassSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingSlider(
    title: String,
    subtitle: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    highlighted: Boolean = false,
    formatLabel: ((Float) -> String)? = null,
    onValueCommit: ((Float) -> Unit)? = null
) {
    val palette = SaturnTheme.palette
    val shape = RoundedCornerShape(14.dp)
    var dragging by androidx.compose.runtime.remember { mutableStateOf(false) }
    var draftValue by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(value) }
    val displayValue = if (dragging) draftValue else value
    val displayLabel = if (dragging && formatLabel != null) formatLabel(draftValue) else valueLabel

    SettingRowFrame(highlighted = highlighted) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .semantics { contentDescription = "$title, $displayLabel. Long press title to reset." },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .saturnCombinedClickable(
                        shape = shape,
                        onClick = {},
                        onLongClick = {
                            draftValue = defaultValue
                            onValueChange(defaultValue)
                            onValueCommit?.invoke(defaultValue)
                        }
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                    Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = palette.textTertiary)
                }
                Text(displayLabel, style = SaturnType.NumeralSmall, color = palette.textSecondary)
            }
            GlassSlider(
                value = displayValue,
                valueRange = valueRange,
                onValueChange = { v ->
                    dragging = true
                    draftValue = v
                    onValueChange(v)
                },
                onValueChangeFinished = {
                    val committed = draftValue
                    dragging = false
                    onValueCommit?.invoke(committed)
                },
                contentDescription = title
            )
        }
    }
}

/** Opens a custom glass radio bottom-sheet dialog (never a stock dropdown). */
@Composable
fun SettingChoice(
    title: String,
    subtitle: String,
    options: List<String>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    previewText: ((String) -> String)? = null,
    highlighted: Boolean = false
) {
    val palette = SaturnTheme.palette
    var open by remember { mutableStateOf(false) }
    val currentLabel = options.getOrElse(selectedIndex) { options.firstOrNull().orEmpty() }

    val rowShape = RoundedCornerShape(14.dp)
    SettingRowFrame(highlighted = highlighted) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(rowShape)
                .saturnClickable(shape = rowShape) { open = true }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .semantics { contentDescription = "$title: $currentLabel. Tap to choose." },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = palette.textTertiary)
            }
            GlassChip(text = currentLabel, selected = false, onClick = { open = true })
        }
    }

    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { open = false }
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
                    cornerRadius = SaturnShape.PanelRadius,
                    contentPadding = 18.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                            GlassIconButton(size = 40.dp, onClick = { open = false }, contentDescription = "Close choices") {
                                Icon(SaturnIcons.Close, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            options.forEachIndexed { idx, opt ->
                                val selected = idx == selectedIndex
                                val optShape = RoundedCornerShape(12.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .then(
                                            if (selected) Modifier.glass(cornerRadius = 12.dp, selected = true, glowActive = false)
                                            else Modifier.clip(optShape)
                                        )
                                        .saturnClickable(shape = optShape) {
                                            onSelectIndex(idx)
                                            open = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) palette.textPrimary else palette.outline.copy(alpha = 0.55f))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(opt, fontSize = 15.sp, color = if (selected) palette.textPrimary else palette.textTitle)
                                        previewText?.invoke(opt)?.let { prev ->
                                            Text(prev, fontSize = 12.sp, color = palette.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    if (selected) {
                                        Icon(SaturnIcons.Check, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingStepper(
    title: String,
    subtitle: String,
    value: Int,
    valueRange: IntRange,
    step: Int = 1,
    unit: String = "",
    onValueChange: (Int) -> Unit,
    highlighted: Boolean = false
) {
    val palette = SaturnTheme.palette
    SettingRowFrame(highlighted = highlighted) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp)
                .semantics { contentDescription = "$title, $value $unit" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = palette.textTertiary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GlassIconButton(
                    size = 40.dp,
                    onClick = { onValueChange((value - step).coerceIn(valueRange)) },
                    contentDescription = "Decrease $title"
                ) {
                    Icon(SaturnIcons.Minus, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = if (unit.isNotEmpty()) "$value $unit" else value.toString(),
                    style = SaturnType.NumeralSmall,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                GlassIconButton(
                    size = 40.dp,
                    onClick = { onValueChange((value + step).coerceIn(valueRange)) },
                    contentDescription = "Increase $title"
                ) {
                    Icon(SaturnIcons.Plus, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
fun SettingAction(
    title: String,
    subtitle: String,
    buttonText: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    highlighted: Boolean = false
) {
    val palette = SaturnTheme.palette
    val shape = RoundedCornerShape(14.dp)
    SettingRowFrame(highlighted = highlighted) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .saturnClickable(shape = shape, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .semantics { contentDescription = "$title. $subtitle" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = palette.textTertiary)
            }
            GlassChip(text = buttonText, selected = accent, onClick = onClick)
        }
    }
}

@Composable
fun SettingInfo(
    title: String,
    value: String,
    subtitle: String? = null,
    highlighted: Boolean = false
) {
    val palette = SaturnTheme.palette
    SettingRowFrame(highlighted = highlighted) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = palette.textTertiary)
                }
            }
            Text(value, style = SaturnType.NumeralSmall, color = palette.textSecondary)
        }
    }
}
