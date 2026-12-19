package com.saturn.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.saturn.player.data.AppSettings
import com.saturn.player.data.AudioOutputType
import com.saturn.player.data.ThemeMode
import com.saturn.player.prefs.PresetStore
import com.saturn.player.prefs.SoundPreset
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassPanel
import com.saturn.player.ui.components.GlassSlider
import com.saturn.player.ui.components.GlassSwitch
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import java.util.Locale

/** Grouped glass Settings screen (docs/DESIGN.md §7). Silver Mist light theme is last. */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    outputPresetMap: Map<AudioOutputType, String>,
    userPresets: List<SoundPreset>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSetOutputPreset: (AudioOutputType, String) -> Unit,
    onRescanLibrary: () -> Unit,
    onOpenDeveloperWorkbench: () -> Unit,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    val allPresets = PresetStore.BUILT_IN_PRESETS + userPresets

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                top = contentPadding.calculateTopPadding() + SaturnSpace.md,
                bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xxl,
                start = SaturnSpace.lg,
                end = SaturnSpace.lg
            ),
        verticalArrangement = Arrangement.spacedBy(SaturnSpace.lg)
    ) {
        Text("SETTINGS", style = SaturnType.TitleLarge, color = palette.textPrimary)

        // Appearance
        GlassPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("APPEARANCE", style = SaturnType.LabelCaps, color = palette.textTertiary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassChip(
                        text = "Navy",
                        selected = settings.themeMode == ThemeMode.NAVY,
                        onClick = { onUpdateSettings { it.copy(themeMode = ThemeMode.NAVY) } }
                    )
                    GlassChip(
                        text = "AMOLED Abyss",
                        selected = settings.themeMode == ThemeMode.AMOLED_ABYSS,
                        onClick = { onUpdateSettings { it.copy(themeMode = ThemeMode.AMOLED_ABYSS) } }
                    )
                    GlassChip(
                        text = "Silver Mist",
                        selected = settings.themeMode == ThemeMode.SILVER_MIST,
                        onClick = { onUpdateSettings { it.copy(themeMode = ThemeMode.SILVER_MIST) } }
                    )
                }
                ToggleSettingRow("Reduce transparency", "Solid panels for battery & clarity", settings.reduceTransparency) { v ->
                    onUpdateSettings { it.copy(reduceTransparency = v) }
                }
                ToggleSettingRow("Reduce motion", "Pause background drift & spring FX", settings.reduceMotion) { v ->
                    onUpdateSettings { it.copy(reduceMotion = v) }
                }
            }
        }

        // Playback
        GlassPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("PLAYBACK", style = SaturnType.LabelCaps, color = palette.textTertiary)
                Text("ReplayGain", style = SaturnType.BodyMedium, color = palette.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Off", "Track", "Album").forEachIndexed { idx, label ->
                        GlassChip(
                            text = label,
                            selected = settings.replayGainMode == idx,
                            onClick = { onUpdateSettings { it.copy(replayGainMode = idx) } }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Crossfade", style = SaturnType.BodyMedium, color = palette.textPrimary)
                    Text(
                        String.format(Locale.US, "%.1f s", settings.crossfadeSeconds),
                        style = SaturnType.NumeralSmall,
                        color = palette.textSecondary
                    )
                }
                GlassSlider(
                    value = settings.crossfadeSeconds,
                    valueRange = 0f..12f,
                    onValueChange = { s -> onUpdateSettings { it.copy(crossfadeSeconds = s) } },
                    contentDescription = "Crossfade duration"
                )
                ToggleSettingRow("Gapless playback", "Preload next track without silence", settings.gaplessEnabled) { v ->
                    onUpdateSettings { it.copy(gaplessEnabled = v) }
                }
                ToggleSettingRow("Bit-perfect mode", "Bypass enhancements when possible", settings.bitPerfectEnabled) { v ->
                    onUpdateSettings { it.copy(bitPerfectEnabled = v) }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Default sleep timer", style = SaturnType.BodyMedium, color = palette.textPrimary)
                    Text("${settings.defaultSleepMinutes} min", style = SaturnType.NumeralSmall, color = palette.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60).forEach { min ->
                        GlassChip(
                            text = "${min}m",
                            selected = settings.defaultSleepMinutes == min,
                            onClick = { onUpdateSettings { it.copy(defaultSleepMinutes = min) } }
                        )
                    }
                }
            }
        }

        // Per-output preset auto-switch
        GlassPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("OUTPUT PRESETS", style = SaturnType.LabelCaps, color = palette.textTertiary)
                ToggleSettingRow("Auto-switch on route change", "Swap preset for speaker / wired / BT", settings.autoOutputPreset) { v ->
                    onUpdateSettings { it.copy(autoOutputPreset = v) }
                }
                AudioOutputType.entries.forEach { route ->
                    val currentId = outputPresetMap[route] ?: allPresets.first().id
                    val currentIdx = allPresets.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
                    val currentName = allPresets[currentIdx].name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = allPresets[(currentIdx + 1) % allPresets.size]
                                onSetOutputPreset(route, next.id)
                            }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(route.name.lowercase().replaceFirstChar { it.uppercase() }, style = SaturnType.Body, color = palette.textPrimary)
                        GlassChip(text = currentName, selected = false, onClick = {
                            val next = allPresets[(currentIdx + 1) % allPresets.size]
                            onSetOutputPreset(route, next.id)
                        })
                    }
                }
            }
        }

        // Library & Developer & Licences
        GlassPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("LIBRARY & SYSTEM", style = SaturnType.LabelCaps, color = palette.textTertiary)
                GlassChip(text = "Rescan Device Music", selected = true, onClick = onRescanLibrary)
                ToggleSettingRow("Developer mode", "Expose raw DSP engine workbench", settings.developerMode) { v ->
                    onUpdateSettings { it.copy(developerMode = v) }
                }
                if (settings.developerMode) {
                    GlassChip(text = "Open Developer Workbench", selected = false, onClick = onOpenDeveloperWorkbench)
                }
                Text(
                    text = "Saturn Audio Engine · Native C++ float32 stereo DSP.\nUses Google Oboe (Apache 2.0), AndroidX Media3 (Apache 2.0), Room, DataStore, Coil. Optional FFmpeg build governed by LGPL v2.1+.",
                    style = SaturnType.Caption,
                    color = palette.textTertiary
                )
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = SaturnTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = SaturnType.BodyMedium, color = palette.textPrimary)
            Text(subtitle, style = SaturnType.Caption, color = palette.textTertiary)
        }
        GlassSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
    }
}
