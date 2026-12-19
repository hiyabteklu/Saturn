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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.saturn.player.NativeEngine.ParamId
import com.saturn.player.data.AudioOutputType
import com.saturn.player.prefs.PresetStore
import com.saturn.player.prefs.SoundPreset
import com.saturn.player.ui.DspParamSnapshot
import com.saturn.player.ui.EngineTelemetry
import com.saturn.player.ui.components.ChainNode
import com.saturn.player.ui.components.ChainStrip
import com.saturn.player.ui.components.EqBandState
import com.saturn.player.ui.components.EqCurveView
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassPanel
import com.saturn.player.ui.components.GlassSlider
import com.saturn.player.ui.components.GlassSwitch
import com.saturn.player.ui.components.MeterView
import com.saturn.player.ui.components.RotaryKnob
import com.saturn.player.ui.components.glass
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import java.util.Locale
import kotlin.math.log10

private val ISO_10_FREQS = floatArrayOf(31.25f, 62.5f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
private val ISO_10_LABELS = arrayOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

/**
 * Sound Studio screen (docs/DESIGN.md §7):
 * Master switch + preset selector, signal-order ChainStrip, and EQ | Enhance | Room | Output tabs.
 */
@Composable
fun SoundScreen(
    dsp: DspParamSnapshot,
    outputGain: Float,
    graphicEq10: List<Float>,
    selectedEqBand: Int,
    eqVersion: Int,
    telemetry: EngineTelemetry,
    activeOutput: AudioOutputType,
    activePresetId: String,
    userPresets: List<SoundPreset>,
    irLoaded: Boolean,
    readSpectrum: (FloatArray) -> Int,
    sampleEqCurve: (FloatArray, FloatArray) -> Unit,
    onSetParam: (ParamId, Float) -> Unit,
    onSetGain: (Float) -> Unit,
    onSelectEqBand: (Int) -> Unit,
    onSetEqBand: (Int, Float, Float, Float) -> Unit,
    onSetGraphicBand: (Int, Float) -> Unit,
    onResetEqFlat: () -> Unit,
    onApplyPreset: (SoundPreset) -> Unit,
    onSavePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onPickIr: () -> Unit,
    onClearIr: () -> Unit,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    var tab by remember { mutableIntStateOf(0) } // 0=EQ, 1=Enhance, 2=Room, 3=Output
    var showPresets by remember { mutableStateOf(false) }

    val allPresets = remember(userPresets) { PresetStore.BUILT_IN_PRESETS + userPresets }
    val activePresetName = allPresets.firstOrNull { it.id == activePresetId }?.name ?: "Custom"

    // Maintain 20 editable parametric band mirrors for smooth dragging & pinch-Q
    val paramBands = remember {
        mutableStateListOf<EqBandState>().apply {
            val base = listOf(
                20f, 31.5f, 45f, 63f, 90f, 125f, 180f, 250f, 360f, 500f,
                710f, 1000f, 1400f, 2000f, 2800f, 4000f, 5600f, 8000f, 11300f, 16000f
            )
            base.forEach { add(EqBandState(it, 0f, 1.4f)) }
        }
    }

    val chainNodes = listOf(
        ChainNode("gain", "Gain", true, SaturnIcons.Speaker),
        ChainNode("clarity", "Clarity", dsp.clarityEnabled, SaturnIcons.Equalizer),
        ChainNode("sub", "Sub Bass", dsp.subBassEnabled, SaturnIcons.Album),
        ChainNode("spatial", "Spatial", dsp.spatialEnabled, SaturnIcons.Headphones),
        ChainNode("eq", "EQ", dsp.eqEnabled, SaturnIcons.Sliders),
        ChainNode("dyn", "Dynamics", dsp.dynamicsEnabled, SaturnIcons.Speed),
        ChainNode("room", "Room", dsp.convolverEnabled, SaturnIcons.SaturnDisc),
        ChainNode("lim", "Limiter", dsp.limiterEnabled, SaturnIcons.Check)
    )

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
        // Master enhancement switch + preset chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SOUND", style = SaturnType.TitleLarge, color = palette.textPrimary)
                GlassSwitch(
                    checked = dsp.enhancementEnabled,
                    onCheckedChange = { onSetParam(ParamId.ENHANCEMENT_ENABLED, if (it) 1f else 0f) },
                    contentDescription = "Master DSP enhancement switch"
                )
            }
            GlassChip(
                text = activePresetName,
                selected = true,
                onClick = { showPresets = true }
            )
        }

        // Signal-order ChainStrip
        ChainStrip(
            nodes = chainNodes,
            onToggleNode = { id ->
                when (id) {
                    "clarity" -> onSetParam(ParamId.CLARITY_ENABLED, if (dsp.clarityEnabled) 0f else 1f)
                    "sub" -> onSetParam(ParamId.SUB_BASS_ENABLED, if (dsp.subBassEnabled) 0f else 1f)
                    "spatial" -> onSetParam(ParamId.SPATIAL_ENABLED, if (dsp.spatialEnabled) 0f else 1f)
                    "eq" -> onSetParam(ParamId.EQ_ENABLED, if (dsp.eqEnabled) 0f else 1f)
                    "dyn" -> onSetParam(ParamId.DYNAMICS_ENABLED, if (dsp.dynamicsEnabled) 0f else 1f)
                    "room" -> onSetParam(ParamId.CONVOLVER_ENABLED, if (dsp.convolverEnabled) 0f else 1f)
                    "lim" -> onSetParam(ParamId.LIMITER_ENABLED, if (dsp.limiterEnabled) 0f else 1f)
                    "gain" -> tab = 3
                }
            },
            onOpenNode = { id ->
                tab = when (id) {
                    "eq" -> 0
                    "clarity", "sub", "spatial", "dyn" -> 1
                    "room" -> 2
                    else -> 3
                }
            }
        )

        // Sub-tabs: EQ | Enhance | Room | Output
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("EQ", "Enhance", "Room", "Output").forEachIndexed { idx, label ->
                GlassChip(
                    text = label,
                    selected = tab == idx,
                    onClick = { tab = idx },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (tab) {
            0 -> {
                // EQ Curve + live spectrum underlay
                EqCurveView(
                    bands = paramBands,
                    selectedBand = selectedEqBand,
                    eqVersion = eqVersion,
                    sampleCurve = sampleEqCurve,
                    readSpectrum = readSpectrum,
                    onSelectBand = onSelectEqBand,
                    onBandChanged = { idx, f, db, q ->
                        paramBands[idx] = EqBandState(f, db, q)
                        onSetEqBand(idx, f, db, q)
                    }
                )

                GlassPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("PARAMETRIC PREAMP", style = SaturnType.LabelCaps, color = palette.textTertiary)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("AUTO", style = SaturnType.LabelCaps, color = palette.textSecondary)
                                GlassSwitch(
                                    checked = dsp.eqAutoPreamp,
                                    onCheckedChange = { onSetParam(ParamId.EQ_AUTO_PREAMP, if (it) 1f else 0f) },
                                    contentDescription = "Auto preamp"
                                )
                            }
                        }
                        GlassSlider(
                            value = dsp.eqPreampDb,
                            valueRange = -18f..12f,
                            onValueChange = { onSetParam(ParamId.EQ_PREAMP_DB, it) },
                            bubbleText = { String.format(Locale.US, "%+.1f dB", it) },
                            contentDescription = "EQ preamp gain"
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("10-BAND QUICK EQ", style = SaturnType.LabelCaps, color = palette.textTertiary)
                            Text(
                                "RESET FLAT",
                                style = SaturnType.LabelCaps,
                                color = palette.textPrimary,
                                modifier = Modifier.clickable {
                                    for (i in paramBands.indices) paramBands[i] = paramBands[i].copy(gainDb = 0f)
                                    onResetEqFlat()
                                }
                            )
                        }
                        ISO_10_LABELS.forEachIndexed { i, lbl ->
                            val v = graphicEq10.getOrElse(i) { 0f }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(lbl, style = SaturnType.NumeralSmall, color = palette.textTertiary, modifier = Modifier.width(34.dp))
                                GlassSlider(
                                    value = v,
                                    valueRange = -15f..15f,
                                    onValueChange = { db ->
                                        onSetGraphicBand(i, db)
                                        // Mirror into closest parametric slot for handle display
                                        val idx20 = (i * 2 + 1).coerceIn(0, 19)
                                        paramBands[idx20] = paramBands[idx20].copy(freqHz = ISO_10_FREQS[i], gainDb = db)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentDescription = "$lbl Hz band"
                                )
                                Text(
                                    String.format(Locale.US, "%+.1f", v),
                                    style = SaturnType.NumeralSmall,
                                    color = palette.textSecondary,
                                    modifier = Modifier.width(38.dp)
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                // Enhance tab: 2x2 knob grids per module
                ModuleKnobCard(
                    title = "CLARITY",
                    subtitle = "HARMONIC EXCITER & PHASE ALIGN",
                    enabled = dsp.clarityEnabled,
                    onToggle = { onSetParam(ParamId.CLARITY_ENABLED, if (it) 1f else 0f) }
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Process", dsp.clarityProcess, defaultValue = 0.35f,
                            valueText = pct(dsp.clarityProcess), enabled = dsp.clarityEnabled,
                            onValueChange = { onSetParam(ParamId.CLARITY_PROCESS, it) }
                        )
                        RotaryKnob(
                            "Amount", dsp.clarityAmount, defaultValue = 0.30f,
                            valueText = pct(dsp.clarityAmount), enabled = dsp.clarityEnabled,
                            onValueChange = { onSetParam(ParamId.CLARITY_AMOUNT, it) }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Low Delay", dsp.clarityLowDelayMs, 0f..2.5f, defaultValue = 1.5f,
                            valueText = String.format(Locale.US, "%.1f ms", dsp.clarityLowDelayMs),
                            enabled = dsp.clarityEnabled,
                            onValueChange = { onSetParam(ParamId.CLARITY_LOW_DELAY_MS, it) }
                        )
                        Box(modifier = Modifier.width(72.dp))
                    }
                }

                ModuleKnobCard(
                    title = "SUB BASS",
                    subtitle = "PSYCHOACOUSTIC LOW HARMONIC SYNTHESIS",
                    enabled = dsp.subBassEnabled,
                    onToggle = { onSetParam(ParamId.SUB_BASS_ENABLED, if (it) 1f else 0f) }
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Mix", dsp.subBassMix, defaultValue = 0.30f,
                            valueText = pct(dsp.subBassMix), enabled = dsp.subBassEnabled,
                            onValueChange = { onSetParam(ParamId.SUB_BASS_MIX, it) }
                        )
                        RotaryKnob(
                            "In LP", dsp.subBassInputHz, 40f..150f, defaultValue = 90f,
                            valueText = "${dsp.subBassInputHz.toInt()} Hz", enabled = dsp.subBassEnabled,
                            onValueChange = { onSetParam(ParamId.SUB_BASS_INPUT_HZ, it) }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Out LP", dsp.subBassOutputHz, 25f..70f, defaultValue = 55f,
                            valueText = "${dsp.subBassOutputHz.toInt()} Hz", enabled = dsp.subBassEnabled,
                            onValueChange = { onSetParam(ParamId.SUB_BASS_OUTPUT_HZ, it) }
                        )
                        Box(modifier = Modifier.width(72.dp))
                    }
                }

                ModuleKnobCard(
                    title = "SPATIAL",
                    subtitle = "MID-SIDE WIDTH & HEADPHONE CROSSFEED",
                    enabled = dsp.spatialEnabled,
                    onToggle = { onSetParam(ParamId.SPATIAL_ENABLED, if (it) 1f else 0f) }
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Width", dsp.spatialWidth, 0f..2f, defaultValue = 1f, centerDetent = true,
                            valueText = pct(dsp.spatialWidth), enabled = dsp.spatialEnabled,
                            onValueChange = { onSetParam(ParamId.SPATIAL_WIDTH, it) }
                        )
                        RotaryKnob(
                            "Crossfeed", dsp.spatialCrossfeed, defaultValue = 0f,
                            valueText = pct(dsp.spatialCrossfeed), enabled = dsp.spatialEnabled,
                            onValueChange = { onSetParam(ParamId.SPATIAL_CROSSFEED, it) }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Distance", dsp.spatialDistance, defaultValue = 0.3f,
                            valueText = pct(dsp.spatialDistance), enabled = dsp.spatialEnabled,
                            onValueChange = { onSetParam(ParamId.SPATIAL_DISTANCE, it) }
                        )
                        Box(modifier = Modifier.width(72.dp))
                    }
                }

                ModuleKnobCard(
                    title = "DYNAMICS",
                    subtitle = "3-BAND LR4 COMPANDER & TONE BALANCE",
                    enabled = dsp.dynamicsEnabled,
                    onToggle = { onSetParam(ParamId.DYNAMICS_ENABLED, if (it) 1f else 0f) }
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Amount", dsp.dynamicsAmount, defaultValue = 0.35f,
                            valueText = pct(dsp.dynamicsAmount), enabled = dsp.dynamicsEnabled,
                            onValueChange = { onSetParam(ParamId.DYNAMICS_AMOUNT, it) }
                        )
                        RotaryKnob(
                            "Speed", dsp.dynamicsSpeed, defaultValue = 0.5f,
                            valueText = pct(dsp.dynamicsSpeed), enabled = dsp.dynamicsEnabled,
                            onValueChange = { onSetParam(ParamId.DYNAMICS_SPEED, it) }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Low", dsp.dynamicsLowDb, -6f..6f, defaultValue = 0f, centerDetent = true,
                            valueText = String.format(Locale.US, "%+.1f", dsp.dynamicsLowDb),
                            enabled = dsp.dynamicsEnabled,
                            onValueChange = { onSetParam(ParamId.DYNAMICS_LOW_DB, it) }
                        )
                        RotaryKnob(
                            "High", dsp.dynamicsHighDb, -6f..6f, defaultValue = 0f, centerDetent = true,
                            valueText = String.format(Locale.US, "%+.1f", dsp.dynamicsHighDb),
                            enabled = dsp.dynamicsEnabled,
                            onValueChange = { onSetParam(ParamId.DYNAMICS_HIGH_DB, it) }
                        )
                    }
                }
            }

            2 -> {
                // Room / Convolver tab
                ModuleKnobCard(
                    title = "ROOM / CONVOLVER",
                    subtitle = "PARTITIONED FFT IMPULSE RESPONSE ENGINE",
                    enabled = dsp.convolverEnabled,
                    onToggle = { onSetParam(ParamId.CONVOLVER_ENABLED, if (it) 1f else 0f) }
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassChip(text = if (irLoaded) "Replace WAV IR" else "Load WAV IR", selected = true, onClick = onPickIr)
                        if (irLoaded) {
                            GlassChip(text = "Clear IR", selected = false, onClick = onClearIr)
                        }
                    }
                    Text(
                        text = if (irLoaded) "Impulse response loaded in lock-free worker slot." else "No impulse response loaded. Load any mono/stereo WAV IR.",
                        style = SaturnType.Caption,
                        color = palette.textSecondary
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Wet Mix", dsp.convolverWet, defaultValue = 0.25f,
                            valueText = pct(dsp.convolverWet), enabled = dsp.convolverEnabled,
                            onValueChange = { onSetParam(ParamId.CONVOLVER_WET, it) }
                        )
                        RotaryKnob(
                            "Pre-Delay", dsp.convolverPreDelayMs, 0f..200f, defaultValue = 0f,
                            valueText = "${dsp.convolverPreDelayMs.toInt()} ms", enabled = dsp.convolverEnabled,
                            onValueChange = { onSetParam(ParamId.CONVOLVER_PRE_DELAY_MS, it) }
                        )
                    }
                }
            }

            else -> {
                // Output tab: Gain, Meters, Limiter, Bit-Perfect, Profiler readout
                GlassPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val db = if (outputGain > 1e-4f) 20f * log10(outputGain) else -80f
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("OUTPUT GAIN", style = SaturnType.LabelCaps, color = palette.textTertiary)
                            Text(String.format(Locale.US, "%.1f dB", db), style = SaturnType.NumeralSmall, color = palette.textPrimary)
                        }
                        GlassSlider(
                            value = outputGain,
                            onValueChange = onSetGain,
                            contentDescription = "Output gain"
                        )
                        MeterView(
                            peakL = telemetry.peakL,
                            peakR = telemetry.peakR,
                            limiterGrDb = telemetry.limiterGrDb
                        )
                    }
                }

                ModuleKnobCard(
                    title = "LOOKAHEAD LIMITER",
                    subtitle = "ALWAYS LAST IN SIGNAL CHAIN",
                    enabled = dsp.limiterEnabled,
                    onToggle = { onSetParam(ParamId.LIMITER_ENABLED, if (it) 1f else 0f) }
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Ceiling", dsp.limiterCeilingDb, -6f..0f, defaultValue = -0.1f,
                            valueText = String.format(Locale.US, "%.1f dB", dsp.limiterCeilingDb),
                            enabled = dsp.limiterEnabled,
                            onValueChange = { onSetParam(ParamId.LIMITER_CEILING_DB, it) }
                        )
                        RotaryKnob(
                            "Release", dsp.limiterReleaseMs, 50f..300f, defaultValue = 120f,
                            valueText = "${dsp.limiterReleaseMs.toInt()} ms",
                            enabled = dsp.limiterEnabled,
                            onValueChange = { onSetParam(ParamId.LIMITER_RELEASE_MS, it) }
                        )
                    }
                }

                val oi = telemetry.outputInfo
                val latMs = if (oi.sampleRate > 0) oi.latencyFrames * 1000f / oi.sampleRate else 0f
                GlassPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("OUTPUT PROFILER", style = SaturnType.LabelCaps, color = palette.textTertiary)
                            Text(activeOutput.name, style = SaturnType.LabelCaps, color = palette.textSecondary)
                        }
                        ProfilerRow("Sample Rate", "${oi.sampleRate} Hz")
                        ProfilerRow("Burst / Buffer", "${oi.framesPerBurst} / ${oi.bufferSizeFrames} frames")
                        ProfilerRow("Sharing Mode", if (oi.exclusive) "Exclusive" else "Shared")
                        ProfilerRow("Latency", String.format(Locale.US, "%.1f ms", latMs))
                        ProfilerRow("CPU Load", String.format(Locale.US, "%.1f%%", oi.perfLoad * 100f))
                        ProfilerRow("Ring Fill", String.format(Locale.US, "%.0f%%", oi.ringFillRatio * 100f))
                        ProfilerRow("Xruns / Underruns", "${oi.xruns} / ${oi.ringUnderruns}")
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Bit-Perfect (bypass enhancements)", style = SaturnType.Caption, color = palette.textSecondary)
                            GlassSwitch(
                                checked = dsp.bitPerfect,
                                onCheckedChange = { onSetParam(ParamId.BIT_PERFECT_MODE, if (it) 1f else 0f) },
                                contentDescription = "Bit-perfect mode"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPresets) {
        var newName by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showPresets = false }) {
            GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = SaturnShape.PanelRadius) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PRESETS", style = SaturnType.LabelCaps, color = palette.textTertiary)
                    allPresets.forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glass(cornerRadius = 14.dp, selected = p.id == activePresetId)
                                .clickable {
                                    onApplyPreset(p)
                                    showPresets = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.name, style = SaturnType.BodyMedium, color = palette.textPrimary)
                            if (!p.builtIn) {
                                Icon(
                                    SaturnIcons.Trash,
                                    contentDescription = "Delete ${p.name}",
                                    tint = palette.danger,
                                    modifier = Modifier.size(16.dp).clickable { onDeletePreset(p.id) }
                                )
                            } else if (p.id == activePresetId) {
                                Icon(SaturnIcons.Check, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .glass(cornerRadius = 12.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (newName.isEmpty()) Text("Save current as...", style = SaturnType.Caption, color = palette.textTertiary)
                            BasicTextField(
                                value = newName,
                                onValueChange = { newName = it },
                                singleLine = true,
                                textStyle = SaturnType.Caption.copy(color = palette.textPrimary),
                                cursorBrush = SolidColor(palette.textPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        GlassChip("Save", selected = true, onClick = {
                            if (newName.isNotBlank()) {
                                onSavePreset(newName)
                                newName = ""
                            }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleKnobCard(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    val palette = SaturnTheme.palette
    GlassPanel(modifier = Modifier.fillMaxWidth(), glowActive = enabled) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(title, style = SaturnType.Title, color = palette.textPrimary)
                    Text(subtitle, style = SaturnType.LabelCaps, color = palette.textTertiary)
                }
                GlassSwitch(checked = enabled, onCheckedChange = onToggle, contentDescription = "Toggle $title")
            }
            content()
        }
    }
}

@Composable
private fun ProfilerRow(label: String, value: String) {
    val palette = SaturnTheme.palette
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = SaturnType.Caption, color = palette.textSecondary)
        Text(value, style = SaturnType.NumeralSmall, color = palette.textPrimary)
    }
}

private fun pct(v: Float): String = "${(v * 100f).toInt()}%"
