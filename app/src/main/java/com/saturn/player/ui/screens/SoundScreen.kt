package com.saturn.player.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.saturn.player.data.EqSlotState
import com.saturn.player.data.OutputClass
import com.saturn.player.prefs.PresetStore
import com.saturn.player.prefs.SoundPreset
import com.saturn.player.ui.DspParamSnapshot
import com.saturn.player.ui.EngineTelemetry
import com.saturn.player.ui.GuardHint
import com.saturn.player.ui.GuardHintState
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
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import com.saturn.player.ui.components.GlassIconButton
import java.util.Locale
import kotlin.math.log10

/**
 * Clean single-page Sound screen (docs/SOUND_AND_NAV_PLAN.md N2).
 * Order: on/off switch, output name, 4 preset chips (+ More presets),
 * 10-band EQ, Bass / Treble / Space knobs (center = no change; Space 0 = off),
 * and Advanced link to [SoundAdvancedScreen].
 */
@Composable
fun SoundScreen(
    dsp: DspParamSnapshot,
    eqSlots: List<EqSlotState>,
    activeEqSlot: Int,
    eqVersion: Int,
    activeOutputClass: OutputClass,
    activePresetId: String,
    userPresets: List<SoundPreset>,
    guardHint: GuardHintState? = null,
    onDismissGuardHint: () -> Unit = {},
    onApplyGuardFix: () -> Unit = {},
    readSpectrum: (FloatArray) -> Int,
    sampleEqCurve: (FloatArray, FloatArray) -> Unit,
    onSetParam: (ParamId, Float) -> Unit,
    onSetEqLayout: (Int) -> Unit,
    onSetEqSlotBand: (Int, Float) -> Unit,
    onResetEqFlat: () -> Unit,
    onApplyPreset: (SoundPreset) -> Unit,
    onSavePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onOpenAdvanced: () -> Unit,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    var showMorePresets by remember { mutableStateOf(false) }
    var bassTrim by remember(activePresetId, activeEqSlot) { mutableFloatStateOf(0f) }
    var trebleTrim by remember(activePresetId, activeEqSlot) { mutableFloatStateOf(0f) }
    val allPresets = remember(userPresets) { PresetStore.BUILT_IN_PRESETS + userPresets }
    val topFour = remember { PresetStore.BUILT_IN_PRESETS.take(4) }
    val currentSlot = eqSlots.getOrElse(activeEqSlot.coerceIn(0, 3)) { EqSlotState() }
    val maxAbs = if (currentSlot.x2Range) 20f else 10f
    val is10Band = currentSlot.bandCount == 10
    val spaceValue = if (dsp.spatialSuiteEnabled) dsp.zSurround.coerceIn(0f, 100f) else 0f

    val outputIcon = when (activeOutputClass) {
        OutputClass.PHONE_SPEAKER -> SaturnIcons.Speaker
        OutputClass.BLUETOOTH_EARBUDS, OutputClass.BLUETOOTH_SPEAKER -> SaturnIcons.Bluetooth
        else -> SaturnIcons.Headphones
    }

    val curveBands = remember(eqVersion, currentSlot) {
        PresetStore.EQ_10_FREQS.mapIndexed { idx, f ->
            EqBandState(f, currentSlot.gainsDb.getOrElse(idx) { 0f }, 1.4f)
        }
    }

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
        // 1. Master on/off switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Sound", style = SaturnType.TitleLarge, color = palette.textPrimary)
                GlassSwitch(
                    checked = dsp.enhancementEnabled,
                    onCheckedChange = { onSetParam(ParamId.ENHANCEMENT_ENABLED, if (it) 1f else 0f) },
                    contentDescription = "Sound processing on or off"
                )
            }
            GlassChip(
                text = "Advanced",
                selected = false,
                onClick = onOpenAdvanced
            )
        }

        GuardHint(
            hint = guardHint,
            onDismiss = onDismissGuardHint,
            onFix = onApplyGuardFix
        )

        // 2. Output name
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glass(cornerRadius = 16.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(outputIcon, contentDescription = null, tint = palette.textTitle, modifier = Modifier.size(18.dp))
            Text(
                text = activeOutputClass.label,
                style = SaturnType.BodyMedium,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (dsp.enhancementEnabled) "ACTIVE" else "BYPASSED",
                style = SaturnType.LabelCaps,
                color = if (dsp.enhancementEnabled) palette.textSecondary else palette.textDisabled
            )
        }

        // 3. 4 preset chips + More presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            topFour.forEach { preset ->
                GlassChip(
                    text = preset.name,
                    selected = preset.id == activePresetId,
                    onClick = {
                        bassTrim = 0f
                        trebleTrim = 0f
                        onApplyPreset(preset)
                    }
                )
            }
            GlassChip(
                text = "More presets",
                selected = topFour.none { it.id == activePresetId },
                onClick = { showMorePresets = true }
            )
        }

        // 4. 10-band EQ
        GlassPanel(modifier = Modifier.fillMaxWidth(), glowActive = dsp.enhancementEnabled && dsp.eqEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("10-BAND EQ (±${maxAbs.toInt()} dB)", style = SaturnType.LabelCaps, color = palette.textTertiary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!is10Band) {
                            Text(
                                "USE 10-BAND",
                                style = SaturnType.LabelCaps,
                                color = palette.textPrimary,
                                modifier = Modifier
                                    .saturnClickable(shape = RoundedCornerShape(8.dp)) { onSetEqLayout(10) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            "RESET",
                            style = SaturnType.LabelCaps,
                            color = palette.textSecondary,
                            modifier = Modifier
                                .saturnClickable(shape = RoundedCornerShape(8.dp)) {
                                    bassTrim = 0f
                                    trebleTrim = 0f
                                    onResetEqFlat()
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }

                EqCurveView(
                    bands = curveBands,
                    selectedBand = 0,
                    eqVersion = eqVersion,
                    sampleCurve = sampleEqCurve,
                    readSpectrum = readSpectrum,
                    onSelectBand = {},
                    onBandChanged = { _, _, _, _ -> }
                )

                val displayFreqs = if (is10Band) PresetStore.EQ_10_FREQS else PresetStore.freqsForCount(currentSlot.bandCount)
                displayFreqs.forEachIndexed { idx, freqHz ->
                    val label = PresetStore.formatFreqLabel(freqHz)
                    val gain = currentSlot.gainsDb.getOrElse(idx) { 0f }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            label,
                            style = SaturnType.NumeralSmall,
                            color = palette.textTertiary,
                            modifier = Modifier.width(34.dp)
                        )
                        GlassSlider(
                            value = gain.coerceIn(-maxAbs, maxAbs),
                            valueRange = -maxAbs..maxAbs,
                            onValueChange = { db -> onSetEqSlotBand(idx, db) },
                            modifier = Modifier.weight(1f),
                            contentDescription = "$label Hz band"
                        )
                        Text(
                            String.format(Locale.US, "%+.1f", gain),
                            style = SaturnType.NumeralSmall,
                            color = palette.textSecondary,
                            modifier = Modifier.width(38.dp)
                        )
                    }
                }
            }
        }

        // 5. Bass, Treble, Space knobs (center = no change; Space: 0 = off)
        GlassPanel(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RotaryKnob(
                    label = "Bass",
                    value = bassTrim,
                    valueRange = -6f..6f,
                    defaultValue = 0f,
                    centerDetent = true,
                    valueText = if (kotlin.math.abs(bassTrim) < 0.05f) "0.0 dB" else String.format(Locale.US, "%+.1f dB", bassTrim),
                    enabled = dsp.enhancementEnabled,
                    onValueChange = { next ->
                        val delta = next - bassTrim
                        bassTrim = next
                        if (is10Band) {
                            listOf(0 to 1.0f, 1 to 0.85f, 2 to 0.5f).forEach { (band, w) ->
                                val cur = currentSlot.gainsDb.getOrElse(band) { 0f }
                                onSetEqSlotBand(band, (cur + delta * w).coerceIn(-maxAbs, maxAbs))
                            }
                        } else {
                            val cur = currentSlot.gainsDb.getOrElse(0) { 0f }
                            onSetEqSlotBand(0, (cur + delta).coerceIn(-maxAbs, maxAbs))
                        }
                    }
                )
                RotaryKnob(
                    label = "Treble",
                    value = trebleTrim,
                    valueRange = -6f..6f,
                    defaultValue = 0f,
                    centerDetent = true,
                    valueText = if (kotlin.math.abs(trebleTrim) < 0.05f) "0.0 dB" else String.format(Locale.US, "%+.1f dB", trebleTrim),
                    enabled = dsp.enhancementEnabled,
                    onValueChange = { next ->
                        val delta = next - trebleTrim
                        trebleTrim = next
                        if (is10Band) {
                            listOf(7 to 0.5f, 8 to 0.85f, 9 to 1.0f).forEach { (band, w) ->
                                val cur = currentSlot.gainsDb.getOrElse(band) { 0f }
                                onSetEqSlotBand(band, (cur + delta * w).coerceIn(-maxAbs, maxAbs))
                            }
                        } else {
                            val last = currentSlot.gainsDb.lastIndex.coerceAtLeast(0)
                            val cur = currentSlot.gainsDb.getOrElse(last) { 0f }
                            onSetEqSlotBand(last, (cur + delta).coerceIn(-maxAbs, maxAbs))
                        }
                    }
                )
                RotaryKnob(
                    label = "Space",
                    value = spaceValue,
                    valueRange = 0f..100f,
                    defaultValue = 0f,
                    centerDetent = false,
                    valueText = if (spaceValue < 0.5f) "Off" else "${spaceValue.toInt()}%",
                    enabled = dsp.enhancementEnabled,
                    onValueChange = { v ->
                        if (v < 0.5f) {
                            onSetParam(ParamId.SPATIAL_SUITE_ENABLED, 0f)
                            onSetParam(ParamId.Z_SURROUND, 0f)
                            onSetParam(ParamId.REVERB_ENABLED, 0f)
                            onSetParam(ParamId.REVERB_LEVEL, 0f)
                        } else {
                            onSetParam(ParamId.SPATIAL_SUITE_ENABLED, 1f)
                            onSetParam(ParamId.Z_SURROUND, v)
                            onSetParam(ParamId.REVERB_ENABLED, 1f)
                            onSetParam(ParamId.REVERB_LEVEL, (v * 0.625f).coerceIn(0f, 50f))
                        }
                    }
                )
            }
        }

        // Link to Advanced Sound controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glass(cornerRadius = 18.dp)
                .saturnClickable(shape = RoundedCornerShape(18.dp), onClick = onOpenAdvanced)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Advanced", style = SaturnType.BodyMedium, color = palette.textPrimary)
                Text(
                    "Signature engines, EQ slots, dynamics, reverb, convolver, limiter & AGC",
                    style = SaturnType.Caption,
                    color = palette.textTertiary
                )
            }
            Icon(SaturnIcons.ChevronRight, contentDescription = null, tint = palette.textTertiary, modifier = Modifier.size(18.dp))
        }
    }

    if (showMorePresets) {
        PresetsDialog(
            allPresets = allPresets,
            activePresetId = activePresetId,
            onDismiss = { showMorePresets = false },
            onApply = { p ->
                bassTrim = 0f
                trebleTrim = 0f
                onApplyPreset(p)
                showMorePresets = false
            },
            onSave = onSavePreset,
            onDelete = onDeletePreset
        )
    }
}

/**
 * Advanced Sound Studio screen holding all detailed DSP engine controls:
 * Signature | EQ | Enhance | Room | Output.
 */
@Composable
fun SoundAdvancedScreen(
    dsp: DspParamSnapshot,
    outputGain: Float,
    eqSlots: List<EqSlotState>,
    activeEqSlot: Int,
    selectedEqBand: Int,
    eqVersion: Int,
    telemetry: EngineTelemetry,
    activeOutput: AudioOutputType,
    activeOutputClass: OutputClass,
    activePresetId: String,
    userPresets: List<SoundPreset>,
    irLoaded: Boolean,
    guardHint: GuardHintState? = null,
    onDismissGuardHint: () -> Unit = {},
    onApplyGuardFix: () -> Unit = {},
    readSpectrum: (FloatArray) -> Int,
    sampleEqCurve: (FloatArray, FloatArray) -> Unit,
    onSetParam: (ParamId, Float) -> Unit,
    onSetGain: (Float) -> Unit,
    onApplySignature: (OutputClass) -> Unit,
    onSelectOutputClass: (OutputClass) -> Unit,
    onToggleAbBypass: () -> Unit,
    onSelectEqSlot: (Int) -> Unit,
    onSetEqLayout: (Int) -> Unit,
    onSetEqX2: (Boolean) -> Unit,
    onApplyEqPreset: (Int) -> Unit,
    onSetEqSlotBand: (Int, Float) -> Unit,
    onSelectEqBand: (Int) -> Unit,
    onSetEqBand: (Int, Float, Float, Float) -> Unit,
    onResetEqFlat: () -> Unit,
    onApplyPreset: (SoundPreset) -> Unit,
    onSavePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onPickIr: () -> Unit,
    onClearIr: () -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    var tab by remember { mutableIntStateOf(0) } // 0=Signature, 1=EQ, 2=Enhance, 3=Room, 4=Output
    var showPresets by remember { mutableStateOf(false) }
    var showOutputPicker by remember { mutableStateOf(false) }
    var showEqPresetPicker by remember { mutableStateOf(false) }
    var expandPower by remember { mutableStateOf(false) }
    var expandSpatial by remember { mutableStateOf(false) }
    var expandCrystal by remember { mutableStateOf(false) }

    val allPresets = remember(userPresets) { PresetStore.BUILT_IN_PRESETS + userPresets }
    val activePresetName = allPresets.firstOrNull { it.id == activePresetId }?.name ?: "Custom"
    val currentSlot = eqSlots.getOrElse(activeEqSlot.coerceIn(0, 3)) { EqSlotState() }

    val paramBands = remember {
        mutableStateListOf<EqBandState>().apply {
            PresetStore.EQ_20_FREQS.forEach { add(EqBandState(it, 0f, 1.8f)) }
        }
    }

    val chainNodes = listOf(
        ChainNode("gain", "Gain", true, SaturnIcons.Speaker),
        ChainNode("crystal", "Crystal", dsp.crystalEnabled && !dsp.abBypassSignature, SaturnIcons.Equalizer),
        ChainNode("zspace", "Spatial", dsp.spatialSuiteEnabled && !dsp.abBypassSignature, SaturnIcons.Headphones),
        ChainNode("power", "Power", dsp.powerEnabled && !dsp.abBypassSignature, SaturnIcons.Speed),
        ChainNode("eq", "EQ", dsp.eqEnabled, SaturnIcons.Sliders),
        ChainNode("agc", "AGC", dsp.agcEnabled, SaturnIcons.Album),
        ChainNode("room", "Room", dsp.reverbEnabled || dsp.convolverEnabled, SaturnIcons.SaturnDisc),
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
        // Back + Master enhancement switch + preset chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassIconButton(size = 40.dp, onClick = onBack, contentDescription = "Back to Sound") {
                    Icon(SaturnIcons.Back, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                }
                Text("ADVANCED", style = SaturnType.Title, color = palette.textPrimary)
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

        GuardHint(
            hint = guardHint,
            onDismiss = onDismissGuardHint,
            onFix = onApplyGuardFix
        )

        // Signal-order ChainStrip
        ChainStrip(
            nodes = chainNodes,
            onToggleNode = { id ->
                when (id) {
                    "crystal" -> onSetParam(ParamId.CRYSTAL_ENABLED, if (dsp.crystalEnabled) 0f else 1f)
                    "zspace" -> onSetParam(ParamId.SPATIAL_SUITE_ENABLED, if (dsp.spatialSuiteEnabled) 0f else 1f)
                    "power" -> onSetParam(ParamId.POWER_ENABLED, if (dsp.powerEnabled) 0f else 1f)
                    "eq" -> onSetParam(ParamId.EQ_ENABLED, if (dsp.eqEnabled) 0f else 1f)
                    "agc" -> onSetParam(ParamId.AGC_ENABLED, if (dsp.agcEnabled) 0f else 1f)
                    "room" -> onSetParam(ParamId.REVERB_ENABLED, if (dsp.reverbEnabled) 0f else 1f)
                    "lim" -> onSetParam(ParamId.LIMITER_ENABLED, if (dsp.limiterEnabled) 0f else 1f)
                    "gain" -> tab = 4
                }
            },
            onOpenNode = { id ->
                tab = when (id) {
                    "crystal", "zspace", "power" -> 0
                    "eq" -> 1
                    "room" -> 3
                    "gain", "agc", "lim" -> 4
                    else -> 2
                }
            }
        )

        // Sub-tabs: Signature | EQ | Enhance | Room | Output
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Signature", "EQ", "Enhance", "Room", "Output").forEachIndexed { idx, label ->
                GlassChip(
                    text = label,
                    selected = tab == idx,
                    onClick = { tab = idx }
                )
            }
        }

        when (tab) {
            0 -> {
                // --- SIGNATURE PAGE ---
                GlassPanel(
                    modifier = Modifier.fillMaxWidth(),
                    glowActive = (dsp.powerEnabled || dsp.spatialSuiteEnabled || dsp.crystalEnabled) && !dsp.abBypassSignature
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("SATURN SIGNATURE", style = SaturnType.Title, color = palette.textPrimary)
                                Text("DEVICE-AWARE MASTERING + ROOM + CRYSTAL", style = SaturnType.LabelCaps, color = palette.textTertiary)
                            }
                            GlassChip(
                                text = activeOutputClass.label,
                                selected = false,
                                onClick = { showOutputPicker = true }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassChip(
                                text = "Apply Signature",
                                selected = true,
                                onClick = { onApplySignature(activeOutputClass) },
                                modifier = Modifier.weight(1f)
                            )
                            val abText = if (dsp.abBypassSignature) {
                                "B: Bypass"
                            } else {
                                String.format(Locale.US, "A: On %+.1f dB", telemetry.abCompDb)
                            }
                            GlassChip(
                                text = abText,
                                selected = !dsp.abBypassSignature,
                                onClick = onToggleAbBypass
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Loudness-Matched A/B", style = SaturnType.Caption, color = palette.textSecondary)
                            GlassSwitch(
                                checked = dsp.abLoudnessMatch,
                                onCheckedChange = { onSetParam(ParamId.AB_LOUDNESS_MATCH, if (it) 1f else 0f) },
                                contentDescription = "Loudness match A/B"
                            )
                        }
                    }
                }

                // 1. SATURN POWER
                SignatureEngineCard(
                    title = "SATURN POWER",
                    subtitle = "CONTOUR, 4-BAND DYNAMICS, WARMTH & WIDTH",
                    enabled = dsp.powerEnabled,
                    onToggle = { onSetParam(ParamId.POWER_ENABLED, if (it) 1f else 0f) },
                    expanded = expandPower,
                    onToggleExpand = { expandPower = !expandPower },
                    heroKnob = {
                        RotaryKnob(
                            label = "Amount",
                            value = dsp.powerAmount,
                            valueRange = 0f..100f,
                            defaultValue = 65f,
                            valueText = "${dsp.powerAmount.toInt()}%",
                            enabled = dsp.powerEnabled,
                            onValueChange = { onSetParam(ParamId.POWER_AMOUNT, it) }
                        )
                    },
                    modeRow = {
                        PresetStore.POWER_MODE_NAMES.forEachIndexed { idx, name ->
                            GlassChip(
                                text = name,
                                selected = dsp.powerMode == idx,
                                onClick = { onSetParam(ParamId.POWER_MODE, idx.toFloat()) }
                            )
                        }
                    },
                    details = {
                        FineSlider("Contour", dsp.powerContour, 0f..100f, "${dsp.powerContour.toInt()}%") {
                            onSetParam(ParamId.POWER_CONTOUR, it)
                        }
                        FineSlider("Dynamics", dsp.powerDynamics, 0f..100f, "${dsp.powerDynamics.toInt()}%") {
                            onSetParam(ParamId.POWER_DYNAMICS, it)
                        }
                        FineSlider("Warmth", dsp.powerWarmth, 0f..100f, "${dsp.powerWarmth.toInt()}%") {
                            onSetParam(ParamId.POWER_WARMTH, it)
                        }
                        FineSlider("Width", dsp.powerWidth, 0f..100f, "${dsp.powerWidth.toInt()}%") {
                            onSetParam(ParamId.POWER_WIDTH, it)
                        }
                        FineSlider("Bass", dsp.powerBassDb, -6f..6f, String.format(Locale.US, "%+.1f dB", dsp.powerBassDb)) {
                            onSetParam(ParamId.POWER_BASS_DB, it)
                        }
                        FineSlider("Presence", dsp.powerPresenceDb, -6f..6f, String.format(Locale.US, "%+.1f dB", dsp.powerPresenceDb)) {
                            onSetParam(ParamId.POWER_PRESENCE_DB, it)
                        }
                    }
                )

                // 2. SATURN SPATIAL SUITE
                SignatureEngineCard(
                    title = "SATURN SPATIAL SUITE",
                    subtitle = "Z-BASS, Z-SURROUND, Z-TREBLE & Z-BOOST",
                    enabled = dsp.spatialSuiteEnabled,
                    onToggle = { onSetParam(ParamId.SPATIAL_SUITE_ENABLED, if (it) 1f else 0f) },
                    expanded = expandSpatial,
                    onToggleExpand = { expandSpatial = !expandSpatial },
                    heroKnob = {
                        RotaryKnob(
                            label = "Z-Surround",
                            value = dsp.zSurround,
                            valueRange = 0f..100f,
                            defaultValue = 60f,
                            valueText = "${dsp.zSurround.toInt()}%",
                            enabled = dsp.spatialSuiteEnabled,
                            onValueChange = { onSetParam(ParamId.Z_SURROUND, it) }
                        )
                    },
                    modeRow = {
                        PresetStore.SURROUND_VARIANT_NAMES.forEachIndexed { idx, name ->
                            GlassChip(
                                text = name,
                                selected = dsp.surroundVariant == idx,
                                onClick = { onSetParam(ParamId.SURROUND_VARIANT, idx.toFloat()) }
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        PresetStore.SPATIAL_PRESET_NAMES.forEachIndexed { idx, name ->
                            GlassChip(
                                text = name,
                                selected = false,
                                onClick = {
                                    when (idx) {
                                        0 -> { onSetParam(ParamId.Z_BASS, 62f); onSetParam(ParamId.Z_TREBLE, 58f); onSetParam(ParamId.Z_SURROUND, 64f); onSetParam(ParamId.Z_BOOST, 32f); onSetParam(ParamId.SURROUND_VARIANT, 1f) }
                                        1 -> { onSetParam(ParamId.Z_BASS, 50f); onSetParam(ParamId.Z_TREBLE, 52f); onSetParam(ParamId.Z_SURROUND, 56f); onSetParam(ParamId.Z_BOOST, 28f); onSetParam(ParamId.SURROUND_VARIANT, 1f) }
                                        2 -> { onSetParam(ParamId.Z_BASS, 24f); onSetParam(ParamId.Z_TREBLE, 48f); onSetParam(ParamId.Z_SURROUND, 40f); onSetParam(ParamId.Z_BOOST, 18f); onSetParam(ParamId.SURROUND_VARIANT, 0f) }
                                        3 -> { onSetParam(ParamId.Z_BASS, 76f); onSetParam(ParamId.Z_TREBLE, 60f); onSetParam(ParamId.Z_SURROUND, 70f); onSetParam(ParamId.Z_BOOST, 42f); onSetParam(ParamId.SURROUND_VARIANT, 2f) }
                                        4 -> { onSetParam(ParamId.Z_BASS, 32f); onSetParam(ParamId.Z_TREBLE, 36f); onSetParam(ParamId.Z_SURROUND, 78f); onSetParam(ParamId.Z_BOOST, 10f); onSetParam(ParamId.SURROUND_VARIANT, 2f) }
                                        5 -> { onSetParam(ParamId.Z_BASS, 72f); onSetParam(ParamId.Z_TREBLE, 54f); onSetParam(ParamId.Z_SURROUND, 88f); onSetParam(ParamId.Z_BOOST, 36f); onSetParam(ParamId.SURROUND_VARIANT, 2f) }
                                        else -> { onSetParam(ParamId.Z_BASS, 30f); onSetParam(ParamId.Z_TREBLE, 28f); onSetParam(ParamId.Z_SURROUND, 42f); onSetParam(ParamId.Z_BOOST, 50f); onSetParam(ParamId.SURROUND_VARIANT, 0f) }
                                    }
                                }
                            )
                        }
                    },
                    details = {
                        FineSlider("Z-Bass", dsp.zBass, 0f..100f, "${dsp.zBass.toInt()}%") { onSetParam(ParamId.Z_BASS, it) }
                        FineSlider("Z-Treble", dsp.zTreble, 0f..100f, "${dsp.zTreble.toInt()}%") { onSetParam(ParamId.Z_TREBLE, it) }
                        FineSlider("Z-Boost", dsp.zBoost, 0f..100f, "${dsp.zBoost.toInt()}%") { onSetParam(ParamId.Z_BOOST, it) }
                        FineSlider("Bass Cutoff", dsp.zBassCutoffHz, 40f..150f, "${dsp.zBassCutoffHz.toInt()} Hz") { onSetParam(ParamId.Z_BASS_CUTOFF_HZ, it) }
                        FineSlider("Harmonic Bal", dsp.zBassHarmBal, 0f..100f, "${dsp.zBassHarmBal.toInt()}%") { onSetParam(ParamId.Z_BASS_HARM_BAL, it) }
                        FineSlider("Sibilance Guard", dsp.zTrebleGuard, 0f..100f, "${dsp.zTrebleGuard.toInt()}%") { onSetParam(ParamId.Z_TREBLE_GUARD, it) }
                        FineSlider("Room Size", dsp.surroundRoom, 0f..100f, "${dsp.surroundRoom.toInt()}%") { onSetParam(ParamId.SURROUND_ROOM, it) }
                    }
                )

                // 3. SATURN CRYSTAL
                SignatureEngineCard(
                    title = "SATURN CRYSTAL",
                    subtitle = if (telemetry.detectedCliff > 0.2f) {
                        "LOSSY CLIFF DETECTED (${(telemetry.detectedCliff * 100f).toInt()}%) — AIR ACTIVE"
                    } else {
                        "TRANSIENTS, HARMONIC EXCITER & CRYSTAL+"
                    },
                    enabled = dsp.crystalEnabled,
                    onToggle = { onSetParam(ParamId.CRYSTAL_ENABLED, if (it) 1f else 0f) },
                    expanded = expandCrystal,
                    onToggleExpand = { expandCrystal = !expandCrystal },
                    heroKnob = {
                        RotaryKnob(
                            label = "Amount",
                            value = dsp.crystalAmount,
                            valueRange = 0f..100f,
                            defaultValue = 42f,
                            valueText = "${dsp.crystalAmount.toInt()}%",
                            enabled = dsp.crystalEnabled,
                            onValueChange = { onSetParam(ParamId.CRYSTAL_AMOUNT, it) }
                        )
                    },
                    modeRow = {
                        PresetStore.CRYSTAL_MODE_NAMES.forEachIndexed { idx, name ->
                            GlassChip(
                                text = name,
                                selected = dsp.crystalMode == idx,
                                onClick = {
                                    onSetParam(ParamId.CRYSTAL_MODE, idx.toFloat())
                                    if (idx == 1) onSetParam(ParamId.CRYSTAL_EXTENSION, 75f)
                                    else if (idx == 3) onSetParam(ParamId.CRYSTAL_EXTENSION, 35f)
                                    else onSetParam(ParamId.CRYSTAL_EXTENSION, 0f)
                                }
                            )
                        }
                    },
                    details = {
                        FineSlider("Attack", dsp.crystalAttack, 0f..100f, "${dsp.crystalAttack.toInt()}%") { onSetParam(ParamId.CRYSTAL_ATTACK, it) }
                        FineSlider("Sustain", dsp.crystalSustain, 0f..100f, "${dsp.crystalSustain.toInt()}%") { onSetParam(ParamId.CRYSTAL_SUSTAIN, it) }
                        FineSlider("Air", dsp.crystalAir, 0f..100f, "${dsp.crystalAir.toInt()}%") { onSetParam(ParamId.CRYSTAL_AIR, it) }
                        FineSlider("Extension+", dsp.crystalExtension, 0f..100f, "${dsp.crystalExtension.toInt()}%") { onSetParam(ParamId.CRYSTAL_EXTENSION, it) }
                        FineSlider("De-Harsh", dsp.crystalDeharsh, 0f..100f, "${dsp.crystalDeharsh.toInt()}%") { onSetParam(ParamId.CRYSTAL_DEHARSH, it) }
                    }
                )
            }

            1 -> {
                // --- EQ TAB (4 slots, 5/10/15/20/31 bands, X2 +-20 dB, 28 authored presets) ---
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
                        // 4 EQ slots + X2 range switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (0..3).forEach { s ->
                                    GlassChip(
                                        text = "EQ ${s + 1}",
                                        selected = activeEqSlot == s,
                                        onClick = { onSelectEqSlot(s) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("X2", style = SaturnType.LabelCaps, color = if (currentSlot.x2Range) palette.textPrimary else palette.textTertiary)
                                GlassSwitch(
                                    checked = currentSlot.x2Range,
                                    onCheckedChange = onSetEqX2,
                                    contentDescription = "Double EQ range to +-20 dB"
                                )
                            }
                        }

                        // Layout selector (5/10/15/20/31 bands)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PresetStore.EQ_LAYOUT_COUNTS.forEach { count ->
                                GlassChip(
                                    text = "$count",
                                    selected = currentSlot.bandCount == count,
                                    onClick = { onSetEqLayout(count) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // 28 Authored EQ preset selector (< Preset >)
                        val eqPresetLabel = if (currentSlot.presetIndex in PresetStore.EQ_PRESETS_10.indices) {
                            PresetStore.EQ_PRESETS_10[currentSlot.presetIndex].first
                        } else "Custom"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassChip(text = "<", selected = false, onClick = {
                                val next = if (currentSlot.presetIndex <= 0) PresetStore.EQ_PRESETS_10.lastIndex else currentSlot.presetIndex - 1
                                onApplyEqPreset(next)
                            })
                            GlassChip(
                                text = eqPresetLabel,
                                selected = true,
                                onClick = { showEqPresetPicker = true },
                                modifier = Modifier.weight(1f)
                            )
                            GlassChip(text = ">", selected = false, onClick = {
                                val next = if (currentSlot.presetIndex >= PresetStore.EQ_PRESETS_10.lastIndex) 0 else currentSlot.presetIndex + 1
                                onApplyEqPreset(next)
                            })
                        }

                        // Preamp & Auto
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

                        // Band sliders
                        val freqs = PresetStore.freqsForCount(currentSlot.bandCount)
                        val maxAbs = if (currentSlot.x2Range) 20f else 10f
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${currentSlot.bandCount}-BAND EQ (±${maxAbs.toInt()} dB)", style = SaturnType.LabelCaps, color = palette.textTertiary)
                            Text(
                                "RESET FLAT",
                                style = SaturnType.LabelCaps,
                                color = palette.textPrimary,
                                modifier = Modifier.saturnClickable(shape = RoundedCornerShape(8.dp)) {
                                    for (i in paramBands.indices) paramBands[i] = paramBands[i].copy(gainDb = 0f)
                                    onResetEqFlat()
                                }.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                        freqs.forEachIndexed { i, f ->
                            val lbl = PresetStore.formatFreqLabel(f)
                            val v = currentSlot.gainsDb.getOrElse(i) { 0f }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(lbl, style = SaturnType.NumeralSmall, color = palette.textTertiary, modifier = Modifier.width(36.dp))
                                GlassSlider(
                                    value = v.coerceIn(-maxAbs, maxAbs),
                                    valueRange = -maxAbs..maxAbs,
                                    onValueChange = { db -> onSetEqSlotBand(i, db) },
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

            2 -> {
                // Enhance tab: Classic Clarity, Sub Bass, Spatial, Dynamics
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

            3 -> {
                // Room tab: Algorithmic Reverb (6 modes) + Partitioned FFT Convolver
                ModuleKnobCard(
                    title = "REVERB",
                    subtitle = "8-LINE HADAMARD FDN ROOM & HALL ENGINE",
                    enabled = dsp.reverbEnabled,
                    onToggle = { onSetParam(ParamId.REVERB_ENABLED, if (it) 1f else 0f) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PresetStore.REVERB_MODE_NAMES.forEachIndexed { idx, name ->
                            GlassChip(
                                text = name,
                                selected = dsp.reverbMode == idx,
                                onClick = { onSetParam(ParamId.REVERB_MODE, idx.toFloat()) }
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob(
                            "Level", dsp.reverbLevel, 0f..100f, defaultValue = 25f,
                            valueText = "${dsp.reverbLevel.toInt()}%", enabled = dsp.reverbEnabled,
                            onValueChange = { onSetParam(ParamId.REVERB_LEVEL, it) }
                        )
                        RotaryKnob(
                            "Depth", dsp.reverbDepth, 0f..100f, defaultValue = 50f,
                            valueText = "${dsp.reverbDepth.toInt()}%", enabled = dsp.reverbEnabled,
                            onValueChange = { onSetParam(ParamId.REVERB_DEPTH, it) }
                        )
                    }
                }

                ModuleKnobCard(
                    title = "CONVOLVER",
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
                // Output tab: Gain, Balance/Mono, AGC, Meters, Limiter, Bit-Perfect, Profiler readout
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
                        FineSlider(
                            label = "Balance (L / R)",
                            value = dsp.balance,
                            range = -100f..100f,
                            text = when {
                                dsp.balance < -1f -> "L ${(-dsp.balance).toInt()}"
                                dsp.balance > 1f -> "R ${dsp.balance.toInt()}"
                                else -> "Center"
                            },
                            onChange = { onSetParam(ParamId.BALANCE, it) }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Mono Output", style = SaturnType.Caption, color = palette.textSecondary)
                            GlassSwitch(
                                checked = dsp.monoOutput,
                                onCheckedChange = { onSetParam(ParamId.MONO_OUTPUT, if (it) 1f else 0f) },
                                contentDescription = "Mono output"
                            )
                        }
                        MeterView(
                            peakL = telemetry.peakL,
                            peakR = telemetry.peakR,
                            limiterGrDb = telemetry.limiterGrDb
                        )
                    }
                }

                ModuleKnobCard(
                    title = "AGC LEVELLER",
                    subtitle = "TRANSPARENT RMS LOUDNESS STABILIZER",
                    enabled = dsp.agcEnabled,
                    onToggle = { onSetParam(ParamId.AGC_ENABLED, if (it) 1f else 0f) }
                ) {
                    FineSlider("Depth", dsp.agcDepth, 0f..100f, "${dsp.agcDepth.toInt()}%") {
                        onSetParam(ParamId.AGC_DEPTH, it)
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
                            "Ceiling", dsp.limiterCeilingDb, -6f..0f, defaultValue = -1.0f,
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

    if (showOutputPicker) {
        Dialog(onDismissRequest = { showOutputPicker = false }) {
            GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = SaturnShape.PanelRadius) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OUTPUT PROFILE", style = SaturnType.LabelCaps, color = palette.textTertiary)
                    OutputClass.entries.forEach { cls ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glass(cornerRadius = 14.dp, selected = cls == activeOutputClass)
                                .saturnClickable(shape = RoundedCornerShape(14.dp)) {
                                    onSelectOutputClass(cls)
                                    showOutputPicker = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(cls.label, style = SaturnType.BodyMedium, color = palette.textPrimary)
                            if (cls == activeOutputClass) {
                                Icon(SaturnIcons.Check, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEqPresetPicker) {
        Dialog(onDismissRequest = { showEqPresetPicker = false }) {
            GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = SaturnShape.PanelRadius) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("EQ PRESETS (28)", style = SaturnType.LabelCaps, color = palette.textTertiary)
                    PresetStore.EQ_PRESETS_10.forEachIndexed { idx, (name, _) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glass(cornerRadius = 12.dp, selected = idx == currentSlot.presetIndex)
                                .saturnClickable(shape = RoundedCornerShape(12.dp)) {
                                    onApplyEqPreset(idx)
                                    showEqPresetPicker = false
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, style = SaturnType.BodyMedium, color = palette.textPrimary)
                            if (idx == currentSlot.presetIndex) {
                                Icon(SaturnIcons.Check, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPresets) {
        PresetsDialog(
            allPresets = allPresets,
            activePresetId = activePresetId,
            onDismiss = { showPresets = false },
            onApply = { p ->
                onApplyPreset(p)
                showPresets = false
            },
            onSave = onSavePreset,
            onDelete = onDeletePreset
        )
    }
}

@Composable
private fun PresetsDialog(
    allPresets: List<SoundPreset>,
    activePresetId: String,
    onDismiss: () -> Unit,
    onApply: (SoundPreset) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    val palette = SaturnTheme.palette
    var newName by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = SaturnShape.PanelRadius) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("PRESETS", style = SaturnType.LabelCaps, color = palette.textTertiary)
                allPresets.forEach { p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(cornerRadius = 14.dp, selected = p.id == activePresetId)
                            .saturnClickable(shape = RoundedCornerShape(14.dp)) { onApply(p) }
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
                                modifier = Modifier.size(18.dp).saturnClickable(shape = RoundedCornerShape(6.dp)) { onDelete(p.id) }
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
                            onSave(newName)
                            newName = ""
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun SignatureEngineCard(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    heroKnob: @Composable () -> Unit,
    modeRow: @Composable () -> Unit,
    details: @Composable () -> Unit
) {
    val palette = SaturnTheme.palette
    GlassPanel(modifier = Modifier.fillMaxWidth(), glowActive = enabled) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    heroKnob()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, style = SaturnType.Title, color = palette.textPrimary)
                        Text(subtitle, style = SaturnType.LabelCaps, color = palette.textTertiary)
                    }
                }
                GlassSwitch(checked = enabled, onCheckedChange = onToggle, contentDescription = "Toggle $title")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                modeRow()
            }
            Text(
                text = if (expanded) "Hide advanced" else "Advanced controls",
                style = SaturnType.Caption,
                color = palette.textSecondary,
                modifier = Modifier.saturnClickable(shape = RoundedCornerShape(8.dp)) { onToggleExpand() }.padding(vertical = 4.dp)
            )
            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    details()
                }
            }
        }
    }
}

@Composable
private fun FineSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    text: String,
    onChange: (Float) -> Unit
) {
    val palette = SaturnTheme.palette
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = SaturnType.Caption, color = palette.textSecondary)
            Text(text, style = SaturnType.NumeralSmall, color = palette.textPrimary)
        }
        GlassSlider(value = value, valueRange = range, onValueChange = onChange, contentDescription = label)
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
