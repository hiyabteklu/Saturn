package com.saturn.player.ui.screens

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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saturn.player.NativeEngine.ParamId
import com.saturn.player.data.Track
import com.saturn.player.ui.DspParamSnapshot
import com.saturn.player.ui.EngineTelemetry
import com.saturn.player.ui.components.AlbumArtThumb
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassIconButton
import com.saturn.player.ui.components.GlassPanel
import com.saturn.player.ui.components.GlassSlider
import com.saturn.player.ui.components.MeterView
import com.saturn.player.ui.components.SpectrumView
import com.saturn.player.ui.components.TransportButtons
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import java.util.Locale

/** First-run permission onboarding screen in Silver + Navy Glass. */
@Composable
fun OnboardingScreen(
    onGrantPermissions: () -> Unit,
    onContinueWithout: () -> Unit
) {
    val palette = SaturnTheme.palette
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(SaturnSpace.xl),
        contentAlignment = Alignment.Center
    ) {
        GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = SaturnShape.PanelRadius, contentPadding = 24.dp) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    SaturnIcons.SaturnDisc,
                    contentDescription = null,
                    tint = palette.textPrimary,
                    modifier = Modifier.size(64.dp)
                )
                Text("SATURN", style = SaturnType.TitleLarge, color = palette.textPrimary)
                Text(
                    "High-precision float32 stereo audio engine with 20-band EQ, Clarity, Sub Bass, Spatial, Dynamics, and Room convolution.",
                    style = SaturnType.Body,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Grant audio library access so Saturn can index your local music files, plus notification access for media controls.",
                    style = SaturnType.Caption,
                    color = palette.textTertiary,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassChip("Skip", selected = false, onClick = onContinueWithout)
                    GlassChip("Allow & Scan", selected = true, onClick = onGrantPermissions)
                }
            }
        }
    }
}

/** Distraction-free Car Mode: huge glass transport buttons, art, title only (docs/DESIGN.md §7). */
@Composable
fun CarModeScreen(
    track: Track?,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExit: () -> Unit,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding() + SaturnSpace.lg,
                bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xxl,
                start = SaturnSpace.xl,
                end = SaturnSpace.xl
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            GlassIconButton(size = 48.dp, onClick = onExit, contentDescription = "Exit car mode") {
                Icon(SaturnIcons.Close, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(22.dp))
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            GlassPanel(cornerRadius = SaturnShape.ArtRadius + 4.dp, contentPadding = 8.dp) {
                AlbumArtThumb(artUri = track?.artUri, size = 210.dp, cornerRadius = SaturnShape.ArtRadius)
            }
            Text(
                text = track?.title ?: "Ready",
                style = SaturnType.TitleLarge,
                color = palette.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        TransportButtons(
            isPlaying = isPlaying,
            onPlayPause = onTogglePlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            playButtonSize = 104.dp,
            sideButtonSize = 72.dp
        )
    }
}

/** Developer DSP workbench (migrated from legacy MainActivity, hidden behind Settings -> Developer mode). */
@Composable
fun DeveloperScreen(
    telemetry: EngineTelemetry,
    dsp: DspParamSnapshot,
    outputGain: Float,
    readSpectrum: (FloatArray) -> Int,
    onSetTone: (Boolean, Float) -> Unit,
    onPickDebugAudio: () -> Unit,
    onSetParam: (ParamId, Float) -> Unit,
    onSetGain: (Float) -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    var toneOn by remember { mutableStateOf(false) }
    var toneHz by remember { mutableStateOf(440f) }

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
        verticalArrangement = Arrangement.spacedBy(SaturnSpace.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassIconButton(onClick = onBack, contentDescription = "Back") {
                Icon(SaturnIcons.Back, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
            }
            Text("DEVELOPER WORKBENCH", style = SaturnType.Title, color = palette.textPrimary)
        }

        val oi = telemetry.outputInfo
        val latMs = if (oi.sampleRate > 0) oi.latencyFrames * 1000f / oi.sampleRate else 0f
        GlassPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    String.format(
                        Locale.US,
                        "%d Hz · Burst %d · Buf %d · %s\nXruns %d · Underruns %d · Lat %.1f ms · CPU %.1f%% · Ring %.0f%%",
                        oi.sampleRate, oi.framesPerBurst, oi.bufferSizeFrames,
                        if (oi.exclusive) "Excl" else "Shared",
                        oi.xruns, oi.ringUnderruns, latMs, oi.perfLoad * 100f, oi.ringFillRatio * 100f
                    ),
                    style = SaturnType.NumeralSmall,
                    color = palette.textSecondary
                )
                SpectrumView(readBins = readSpectrum, barCount = 32, modifier = Modifier.height(64.dp))
                MeterView(telemetry.peakL, telemetry.peakR, telemetry.limiterGrDb)
            }
        }

        GlassPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassChip(text = if (toneOn) "Stop Tone" else "Start Sine", selected = toneOn, onClick = {
                        toneOn = !toneOn
                        onSetTone(toneOn, toneHz)
                    })
                    GlassChip(text = "Open SAF Audio", selected = false, onClick = {
                        toneOn = false
                        onPickDebugAudio()
                    })
                }
                Text("Tone: ${toneHz.toInt()} Hz", style = SaturnType.NumeralSmall, color = palette.textSecondary)
                GlassSlider(
                    value = toneHz,
                    valueRange = 80f..8000f,
                    onValueChange = {
                        toneHz = it
                        if (toneOn) onSetTone(true, it)
                    },
                    contentDescription = "Test tone frequency"
                )
                Text("Safe Output Gain: ${String.format(Locale.US, "%.2f", outputGain)}", style = SaturnType.NumeralSmall, color = palette.textSecondary)
                GlassSlider(value = outputGain, onValueChange = onSetGain, contentDescription = "Output gain")
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassChip("DSP ${if (dsp.enhancementEnabled) "ON" else "OFF"}", dsp.enhancementEnabled, {
                        onSetParam(ParamId.ENHANCEMENT_ENABLED, if (dsp.enhancementEnabled) 0f else 1f)
                    })
                    GlassChip("Lim ${if (dsp.limiterEnabled) "ON" else "OFF"}", dsp.limiterEnabled, {
                        onSetParam(ParamId.LIMITER_ENABLED, if (dsp.limiterEnabled) 0f else 1f)
                    })
                }
            }
        }
    }
}
