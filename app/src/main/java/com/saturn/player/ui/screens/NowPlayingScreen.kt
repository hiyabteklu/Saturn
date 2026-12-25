package com.saturn.player.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.saturn.player.NativeEngine.ParamId
import com.saturn.player.data.LrcParser
import com.saturn.player.data.LyricLine
import com.saturn.player.data.RepeatMode
import com.saturn.player.data.Track
import com.saturn.player.ui.DspParamSnapshot
import com.saturn.player.ui.EngineTelemetry
import com.saturn.player.ui.GuardHint
import com.saturn.player.ui.GuardHintState
import com.saturn.player.ui.components.AlbumArtThumb
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassIconButton
import com.saturn.player.ui.components.GlassPanel
import com.saturn.player.ui.components.GlassSlider
import com.saturn.player.ui.components.RotaryKnob
import com.saturn.player.ui.components.SaturnHero
import com.saturn.player.ui.components.SpectrumView
import com.saturn.player.ui.components.TrackRow
import com.saturn.player.ui.components.TransportButtons
import com.saturn.player.ui.components.formatSec
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.Motion
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import java.util.Locale

/**
 * Full-screen Now Playing view (docs/DESIGN.md §7):
 * Glass-framed square art (88% width) with faint reflection, format & Enhanced badges,
 * seek slider with Light tabular numerals, transport row, live spectrum, and expandable
 * glass drawer holding Queue, Lyrics, and 4 quick-sound knobs.
 */
@Composable
fun NowPlayingScreen(
    track: Track?,
    isPlaying: Boolean,
    telemetry: EngineTelemetry,
    queue: List<Track>,
    queueIndex: Int,
    lyrics: List<LyricLine>,
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
    playbackSpeed: Float,
    sleepRemainingSec: Int,
    abLoop: Pair<Double, Double>,
    dsp: DspParamSnapshot,
    defaultSleepMinutes: Int,
    reactedTrackIds: Set<Long> = emptySet(),
    guardHint: GuardHintState? = null,
    energy: () -> Float = { 0f },
    readSpectrum: (FloatArray) -> Int,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavourite: (Track) -> Unit,
    onToggleReaction: (Long) -> Unit = {},
    onDismissGuardHint: () -> Unit = {},
    onApplyGuardFix: () -> Unit = {},
    onJumpQueue: (Int) -> Unit,
    onRemoveQueue: (Int) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleSleep: (Int) -> Unit,
    onToggleABLoop: () -> Unit,
    onSetParam: (ParamId, Float) -> Unit,
    onOpenCarMode: () -> Unit,
    onBack: (() -> Unit)? = null,
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    var sheetExpanded by remember { mutableStateOf(false) }
    var sheetTab by remember { mutableIntStateOf(0) } // 0=Queue, 1=Lyrics, 2=Quick Sound
    var showOverflowMenu by remember { mutableStateOf(false) }
    var seeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }
    var pendingSeekSec by remember { mutableStateOf<Double?>(null) }

    val durSec = telemetry.durationSec.coerceAtLeast(0.0)
    val posSec = telemetry.positionSec.coerceIn(0.0, if (durSec > 0.0) durSec else telemetry.positionSec.coerceAtLeast(0.0))
    LaunchedEffect(posSec, pendingSeekSec) {
        val target = pendingSeekSec ?: return@LaunchedEffect
        if (kotlin.math.abs(posSec - target) < 0.75) pendingSeekSec = null
    }
    LaunchedEffect(track?.id) {
        seeking = false
        pendingSeekSec = null
    }
    val effectivePosSec = pendingSeekSec ?: posSec
    val displayFrac = if (seeking) seekFraction else if (durSec > 0.01) (effectivePosSec / durSec).toFloat().coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                top = contentPadding.calculateTopPadding() + SaturnSpace.sm,
                bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xl,
                start = SaturnSpace.lg,
                end = SaturnSpace.lg
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top bar: Back, Speed (and active sleep indicator), Overflow menu (Sleep timer & Car mode)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                GlassIconButton(size = 40.dp, onClick = onBack, contentDescription = "Back") {
                    Icon(SaturnIcons.Back, contentDescription = null, tint = palette.textTitle, modifier = Modifier.size(18.dp))
                }
            } else {
                Spacer(Modifier.size(40.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (sleepRemainingSec > 0) {
                    GlassChip(
                        text = "${(sleepRemainingSec + 59) / 60}m",
                        selected = true,
                        onClick = { showOverflowMenu = true },
                        leadingContent = {
                            Icon(SaturnIcons.Timer, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(14.dp))
                        }
                    )
                }
                GlassChip(
                    text = String.format(Locale.US, "%.2gx", playbackSpeed),
                    selected = playbackSpeed != 1f,
                    onClick = {
                        val steps = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                        val idx = steps.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.06f }
                        onSetSpeed(steps[(idx + 1) % steps.size])
                    },
                    leadingContent = {
                        Icon(SaturnIcons.Speed, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                    }
                )
                GlassIconButton(size = 40.dp, onClick = { showOverflowMenu = true }, contentDescription = "More options") {
                    Icon(SaturnIcons.More, contentDescription = null, tint = palette.textTitle, modifier = Modifier.size(18.dp))
                }
            }
        }

        GuardHint(
            hint = guardHint,
            onDismiss = onDismissGuardHint,
            onFix = onApplyGuardFix,
            modifier = Modifier.padding(top = 8.dp)
        )

        Spacer(Modifier.height(SaturnSpace.sm))

        // Rotating pure-vector SaturnHero centerpiece (U7)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            SaturnHero(
                isPlaying = isPlaying,
                energy = energy,
                modifier = Modifier.fillMaxWidth(0.76f)
            )
        }

        Spacer(Modifier.height(SaturnSpace.md))

        // Crisp 48 dp album thumbnail + Title/Artist + separate Favourite Star & Reaction Heart
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AlbumArtThumb(
                artUri = track?.artUri,
                trackId = track?.id ?: 0L,
                title = track?.title ?: "Saturn",
                size = 48.dp,
                cornerRadius = 12.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.title ?: "Nothing Playing",
                    style = SaturnType.TitleLarge,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track?.displayArtist ?: "Choose a track from Library",
                    style = SaturnType.Body,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (track != null) {
                val reacted = track.id in reactedTrackIds
                val heartPop = remember { Animatable(1f) }
                LaunchedEffect(reacted) {
                    if (reacted) {
                        heartPop.snapTo(1f)
                        heartPop.animateTo(1.25f, tween(90))
                        heartPop.animateTo(1f, Motion.PopSpring)
                    } else {
                        heartPop.snapTo(1f)
                    }
                }
                GlassIconButton(
                    size = 48.dp,
                    active = track.isFavourite,
                    onClick = { onToggleFavourite(track) },
                    contentDescription = if (track.isFavourite) "Remove favourite" else "Add favourite"
                ) {
                    Icon(
                        imageVector = if (track.isFavourite) SaturnIcons.StarFilled else SaturnIcons.Star,
                        contentDescription = null,
                        tint = if (track.isFavourite) palette.textPrimary else palette.textTertiary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                GlassIconButton(
                    size = 48.dp,
                    active = reacted,
                    onClick = { onToggleReaction(track.id) },
                    contentDescription = if (reacted) "Remove heart reaction" else "Heart track"
                ) {
                    Icon(
                        imageVector = if (reacted) SaturnIcons.HeartFilled else SaturnIcons.Heart,
                        contentDescription = null,
                        tint = if (reacted) palette.textPrimary else palette.textTertiary,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer {
                                scaleX = heartPop.value
                                scaleY = heartPop.value
                            }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Format badge chip + Enhanced badge + A-B loop chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (track != null) {
                GlassChip(text = track.formatLabel, selected = false, onClick = {})
            }
            val anyDsp = dsp.enhancementEnabled && (
                dsp.powerEnabled || dsp.spatialSuiteEnabled || dsp.crystalEnabled ||
                    dsp.reverbEnabled || dsp.agcEnabled || dsp.clarityEnabled ||
                    dsp.subBassEnabled || dsp.spatialEnabled || dsp.dynamicsEnabled ||
                    dsp.convolverEnabled || dsp.eqEnabled
                )
            GlassChip(text = if (anyDsp) "Enhanced" else "Direct", selected = anyDsp, onClick = {
                onSetParam(ParamId.ENHANCEMENT_ENABLED, if (dsp.enhancementEnabled) 0f else 1f)
            })
            val abLabel = when {
                abLoop.first >= 0.0 && abLoop.second > abLoop.first -> "A-B ON"
                abLoop.first >= 0.0 -> "SET B"
                else -> "A-B"
            }
            GlassChip(
                text = abLabel,
                selected = abLoop.first >= 0.0,
                onClick = onToggleABLoop
            )
        }

        Spacer(Modifier.height(14.dp))

        // Seek slider with Light tabular numerals
        GlassSlider(
            value = displayFrac,
            onValueChange = {
                seeking = true
                seekFraction = it
            },
            onValueChangeFinished = {
                if (durSec > 0.01) {
                    val targetSec = (seekFraction * durSec).coerceIn(0.0, if (durSec > 1.5) durSec - 0.5 else durSec)
                    pendingSeekSec = targetSec
                    onSeekMs((targetSec * 1000.0).toLong())
                }
                seeking = false
            },
            bubbleText = { f -> formatSec(f * durSec) },
            contentDescription = "Playback seek bar"
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = formatSec(if (seeking) seekFraction * durSec else effectivePosSec),
                style = SaturnType.NumeralSmall,
                color = palette.textSecondary
            )
            Text(
                text = formatSec(durSec),
                style = SaturnType.NumeralSmall,
                color = palette.textTertiary
            )
        }

        Spacer(Modifier.height(12.dp))

        // Shuffle · Transport · Repeat row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(
                size = 42.dp,
                active = shuffleEnabled,
                onClick = onToggleShuffle,
                contentDescription = if (shuffleEnabled) "Shuffle on" else "Shuffle off"
            ) {
                Icon(
                    SaturnIcons.Shuffle,
                    contentDescription = null,
                    tint = if (shuffleEnabled) palette.textPrimary else palette.textTertiary,
                    modifier = Modifier.size(19.dp)
                )
            }

            TransportButtons(
                isPlaying = isPlaying,
                onPlayPause = onTogglePlayPause,
                onPrevious = onPrevious,
                onNext = onNext
            )

            GlassIconButton(
                size = 42.dp,
                active = repeatMode != RepeatMode.OFF,
                onClick = onCycleRepeat,
                contentDescription = "Repeat mode ${repeatMode.name}"
            ) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) SaturnIcons.RepeatOne else SaturnIcons.Repeat,
                    contentDescription = null,
                    tint = if (repeatMode != RepeatMode.OFF) palette.textPrimary else palette.textTertiary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Live 60 fps Spectrum Analyzer
        SpectrumView(
            readBins = readSpectrum,
            barCount = 52,
            showReflection = true,
            modifier = Modifier.height(68.dp)
        )

        Spacer(Modifier.height(14.dp))

        // Expandable bottom glass sheet: Queue / Lyrics / Quick Sound
        GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = SaturnShape.PanelRadius, contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Queue", "Lyrics", "Quick").forEachIndexed { idx, label ->
                            GlassChip(
                                text = label,
                                selected = sheetExpanded && sheetTab == idx,
                                onClick = {
                                    if (sheetExpanded && sheetTab == idx) sheetExpanded = false
                                    else { sheetTab = idx; sheetExpanded = true }
                                }
                            )
                        }
                    }
                    Text(
                        text = if (sheetExpanded) "HIDE" else "OPEN",
                        style = SaturnType.LabelCaps,
                        color = palette.textTertiary,
                        modifier = Modifier.saturnClickable(shape = CircleShape) { sheetExpanded = !sheetExpanded }.padding(6.dp)
                    )
                }

                AnimatedVisibility(visible = sheetExpanded) {
                    when (sheetTab) {
                        0 -> {
                            if (queue.isEmpty()) {
                                Text("Queue is empty.", style = SaturnType.Caption, color = palette.textTertiary)
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    queue.take(25).forEachIndexed { idx, item ->
                                        TrackRow(
                                            track = item,
                                            isCurrent = idx == queueIndex,
                                            isPlaying = isPlaying,
                                            onClick = { onJumpQueue(idx) },
                                            trailing = {
                                                Icon(
                                                    SaturnIcons.Close,
                                                    contentDescription = "Remove ${item.title}",
                                                    tint = palette.textTertiary,
                                                    modifier = Modifier.size(20.dp).saturnClickable(shape = CircleShape) { onRemoveQueue(idx) }
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (lyrics.isEmpty()) {
                                Text(
                                    "No synced .lrc lyrics found beside this track.",
                                    style = SaturnType.Caption,
                                    color = palette.textTertiary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                                )
                            } else {
                                val activeLine = LrcParser.activeLineIndex(lyrics, (posSec * 1000.0).toLong())
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val start = (activeLine - 2).coerceAtLeast(0)
                                    val end = (start + 7).coerceAtMost(lyrics.size)
                                    for (i in start until end) {
                                        val isCur = i == activeLine
                                        Text(
                                            text = lyrics[i].text.ifBlank { "…" },
                                            style = if (isCur) SaturnType.Title else SaturnType.Body,
                                            color = if (isCur) palette.textPrimary else palette.textTertiary,
                                            modifier = Modifier.fillMaxWidth().saturnClickable { onSeekMs(lyrics[i].timeMs) }
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                RotaryKnob(
                                    label = "Clarity",
                                    value = dsp.clarityAmount,
                                    valueText = "${(dsp.clarityAmount * 100).toInt()}%",
                                    defaultValue = 0.3f,
                                    size = 64.dp,
                                    enabled = dsp.clarityEnabled,
                                    onValueChange = {
                                        onSetParam(ParamId.CLARITY_ENABLED, 1f)
                                        onSetParam(ParamId.CLARITY_AMOUNT, it)
                                    }
                                )
                                RotaryKnob(
                                    label = "Sub",
                                    value = dsp.subBassMix,
                                    valueText = "${(dsp.subBassMix * 100).toInt()}%",
                                    defaultValue = 0.3f,
                                    size = 64.dp,
                                    enabled = dsp.subBassEnabled,
                                    onValueChange = {
                                        onSetParam(ParamId.SUB_BASS_ENABLED, 1f)
                                        onSetParam(ParamId.SUB_BASS_MIX, it)
                                    }
                                )
                                RotaryKnob(
                                    label = "Space",
                                    value = dsp.spatialWidth,
                                    valueRange = 0f..2f,
                                    defaultValue = 1f,
                                    centerDetent = true,
                                    valueText = "${(dsp.spatialWidth * 100).toInt()}%",
                                    size = 64.dp,
                                    enabled = dsp.spatialEnabled,
                                    onValueChange = {
                                        onSetParam(ParamId.SPATIAL_ENABLED, 1f)
                                        onSetParam(ParamId.SPATIAL_WIDTH, it)
                                    }
                                )
                                RotaryKnob(
                                    label = "Dyn",
                                    value = dsp.dynamicsAmount,
                                    valueText = "${(dsp.dynamicsAmount * 100).toInt()}%",
                                    defaultValue = 0.35f,
                                    size = 64.dp,
                                    enabled = dsp.dynamicsEnabled,
                                    onValueChange = {
                                        onSetParam(ParamId.DYNAMICS_ENABLED, 1f)
                                        onSetParam(ParamId.DYNAMICS_AMOUNT, it)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOverflowMenu) {
        Dialog(
            onDismissRequest = { showOverflowMenu = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showOverflowMenu = false }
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
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Now Playing", style = SaturnType.Title, color = palette.textPrimary)
                            GlassIconButton(size = 34.dp, onClick = { showOverflowMenu = false }, contentDescription = "Close") {
                                Icon(SaturnIcons.Close, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(
                            text = if (sleepRemainingSec > 0) "SLEEP TIMER (${(sleepRemainingSec + 59) / 60} MIN LEFT)" else "SLEEP TIMER",
                            style = SaturnType.LabelCaps,
                            color = palette.textTertiary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val opts = listOf(0 to "Off", 15 to "15m", defaultSleepMinutes to "${defaultSleepMinutes}m", 60 to "60m")
                                .distinctBy { it.first }
                            opts.forEach { (mins, lbl) ->
                                val sel = (mins == 0 && sleepRemainingSec <= 0) ||
                                    (mins > 0 && sleepRemainingSec > 0 && ((sleepRemainingSec + 59) / 60) in (mins - 2)..mins)
                                GlassChip(
                                    text = lbl,
                                    selected = sel,
                                    onClick = {
                                        onToggleSleep(mins)
                                        showOverflowMenu = false
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .saturnClickable(shape = RoundedCornerShape(14.dp)) {
                                    showOverflowMenu = false
                                    onOpenCarMode()
                                }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(SaturnIcons.Car, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Car mode", style = SaturnType.BodyMedium, color = palette.textPrimary)
                                Text("Large high-contrast playback controls", style = SaturnType.Caption, color = palette.textTertiary)
                            }
                            Icon(SaturnIcons.ChevronRight, contentDescription = null, tint = palette.textTertiary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
