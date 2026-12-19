package com.saturn.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import com.saturn.player.ui.theme.SaturnType
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/**
 * 60 fps silver spectrum analyzer with peak-hold caps and mirrored 12% reflection below.
 * Reads FFT bins inside the draw scope via a frame counter so parent composables never recompose.
 */
@Composable
fun SpectrumView(
    readBins: (FloatArray) -> Int,
    modifier: Modifier = Modifier,
    barCount: Int = 48,
    alpha: Float = 1f,
    showReflection: Boolean = true
) {
    val palette = SaturnTheme.palette
    val reduceMotion = SaturnTheme.reduceMotion
    val raw = remember(barCount) { FloatArray(barCount) }
    val smooth = remember(barCount) { FloatArray(barCount) }
    val peaks = remember(barCount) { FloatArray(barCount) }
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(readBins, reduceMotion) {
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
                lastNs = ns
                readBins(raw)
                val attackCoeff = 1f - exp(-dt / 0.020f)
                val releaseCoeff = 1f - exp(-dt / 0.160f)
                val fallPerSec = 0.42f
                for (i in 0 until barCount) {
                    val norm = ((raw[i] + 84f) / 84f).coerceIn(0f, 1f)
                    val k = if (norm > smooth[i]) attackCoeff else releaseCoeff
                    smooth[i] = smooth[i] + (norm - smooth[i]) * k
                    if (smooth[i] >= peaks[i]) {
                        peaks[i] = smooth[i]
                    } else {
                        peaks[i] = (peaks[i] - fallPerSec * dt).coerceAtLeast(smooth[i])
                    }
                }
                if (!reduceMotion || frameTick == 0) {
                    frameTick++
                }
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Live frequency spectrum analyzer" }
    ) {
        // Subscribe inside draw scope only
        @Suppress("UNUSED_EXPRESSION")
        frameTick

        val w = size.width
        val h = size.height
        val mainH = if (showReflection) h * 0.78f else h
        val reflH = h - mainH
        val slot = w / barCount
        val gap = (slot * 0.24f).coerceAtLeast(1.5f)
        val barW = (slot - gap).coerceAtLeast(1.5f)
        val radius = CornerRadius(barW * 0.45f, barW * 0.45f)

        val barBrush = Brush.verticalGradient(
            colors = listOf(palette.textPrimary.copy(alpha = alpha), palette.textSecondary.copy(alpha = 0.75f * alpha)),
            startY = 0f,
            endY = mainH
        )

        for (i in 0 until barCount) {
            val left = i * slot + gap * 0.5f
            val valNorm = smooth[i]
            val barH = (valNorm * (mainH - 4.dp.toPx())).coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                brush = barBrush,
                topLeft = Offset(left, mainH - barH),
                size = Size(barW, barH),
                cornerRadius = radius
            )

            // Peak-hold cap
            val pk = peaks[i]
            if (pk > 0.03f) {
                val py = (mainH - pk * (mainH - 4.dp.toPx())).coerceIn(0f, mainH - 2.dp.toPx())
                drawRoundRect(
                    color = palette.textPrimary.copy(alpha = alpha * 0.92f),
                    topLeft = Offset(left, py),
                    size = Size(barW, 2.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )
            }

            // Soft mirrored reflection (12% alpha)
            if (showReflection && reflH > 4f) {
                val rH = (valNorm * reflH * 0.92f).coerceAtLeast(1f)
                drawRoundRect(
                    color = palette.textSecondary.copy(alpha = 0.12f * alpha),
                    topLeft = Offset(left, mainH + 2.dp.toPx()),
                    size = Size(barW, rH),
                    cornerRadius = radius
                )
            }
        }
    }
}

/** Slim horizontal L/R peak bars + downward Warn limiter GR meter (shown when GR > 0.5 dB). */
@Composable
fun MeterView(
    peakL: Float,
    peakR: Float,
    limiterGrDb: Float,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val normL = remember(peakL) {
        val db = if (peakL > 1e-5f) 20f * log10(peakL) else -60f
        ((db + 60f) / 60f).coerceIn(0f, 1f)
    }
    val normR = remember(peakR) {
        val db = if (peakR > 1e-5f) 20f * log10(peakR) else -60f
        ((db + 60f) / 60f).coerceIn(0f, 1f)
    }
    val absGr = abs(limiterGrDb)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Output level meters" },
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        MeterBar("L", normL, palette.textTitle, palette.outline)
        MeterBar("R", normR, palette.textTitle, palette.outline)
        if (absGr > 0.5f) {
            val grNorm = (absGr / 18f).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("GR", style = SaturnType.LabelCaps, color = palette.warn)
                Canvas(modifier = Modifier.weight(1f).height(5.dp)) {
                    drawRoundRect(palette.outline.copy(alpha = 0.5f), cornerRadius = CornerRadius(3f, 3f))
                    val w = size.width * grNorm
                    drawRoundRect(
                        color = palette.warn,
                        topLeft = Offset(size.width - w, 0f),
                        size = Size(w, size.height),
                        cornerRadius = CornerRadius(3f, 3f)
                    )
                }
                Text(
                    String.format(Locale.US, "-%.1f dB", absGr),
                    style = SaturnType.NumeralSmall,
                    color = palette.warn
                )
            }
        }
    }
}

@Composable
private fun MeterBar(label: String, norm: Float, fillColor: Color, trackColor: Color) {
    val palette = SaturnTheme.palette
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = SaturnType.LabelCaps, color = palette.textTertiary)
        Canvas(modifier = Modifier.weight(1f).height(4.dp)) {
            drawRoundRect(trackColor.copy(alpha = 0.6f), cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()))
            drawRoundRect(
                color = fillColor,
                size = Size(size.width * norm, size.height),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
            // Subtle dB tick marks at -24, -12, -6 dB
            val ticks = listOf(0.60f, 0.80f, 0.90f)
            ticks.forEach { t ->
                val x = size.width * t
                drawLine(palette.base.copy(alpha = 0.6f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            }
        }
    }
}

data class EqBandState(
    val freqHz: Float,
    val gainDb: Float,
    val q: Float
)

private fun freqToX(freqHz: Float, width: Float): Float {
    val minL = log10(20f)
    val maxL = log10(20_000f)
    return ((log10(freqHz.coerceIn(20f, 20_000f)) - minL) / (maxL - minL)) * width
}

private fun xToFreq(x: Float, width: Float): Float {
    val minL = log10(20f)
    val maxL = log10(20_000f)
    val t = (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    return 10f.pow(minL + t * (maxL - minL))
}

private fun dbToY(db: Float, height: Float): Float {
    val t = ((15f - db.coerceIn(-15f, 15f)) / 30f)
    return t * height
}

private fun yToDb(y: Float, height: Float): Float {
    val t = (y / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
    return 15f - t * 30f
}

/**
 * Interactive 20-band parametric EQ curve glass panel with log grid, soft silver fill,
 * optional live spectrum underlay (8% alpha), draggable handles, pinch-to-change-Q,
 * and floating freq/gain/Q tooltip for the selected band.
 */
@Composable
fun EqCurveView(
    bands: List<EqBandState>,
    selectedBand: Int,
    eqVersion: Int,
    sampleCurve: (FloatArray, FloatArray) -> Unit,
    readSpectrum: ((FloatArray) -> Int)? = null,
    onSelectBand: (Int) -> Unit,
    onBandChanged: (index: Int, freqHz: Float, gainDb: Float, q: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val sampleCount = 96
    val freqs = remember {
        val minL = log10(20f)
        val maxL = log10(20_000f)
        FloatArray(sampleCount) { i -> 10f.pow(minL + (i.toFloat() / (sampleCount - 1)) * (maxL - minL)) }
    }
    val outDb = remember { FloatArray(sampleCount) }
    val sel = bands.getOrNull(selectedBand)

    GlassPanel(modifier = modifier.fillMaxWidth(), cornerRadius = SaturnShape.PanelRadius, contentPadding = 12.dp) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(190.dp)) {
                if (readSpectrum != null) {
                    SpectrumView(
                        readBins = readSpectrum,
                        barCount = 48,
                        alpha = 0.08f,
                        showReflection = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(bands, selectedBand) {
                            detectTapGestures { pos ->
                                var bestIdx = selectedBand
                                var bestDist = Float.MAX_VALUE
                                bands.forEachIndexed { idx, b ->
                                    val bx = freqToX(b.freqHz, size.width.toFloat())
                                    val by = dbToY(b.gainDb, size.height.toFloat())
                                    val dx = pos.x - bx
                                    val dy = pos.y - by
                                    val d = dx * dx + dy * dy
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestIdx = idx
                                    }
                                }
                                onSelectBand(bestIdx)
                            }
                        }
                        .pointerInput(bands, selectedBand) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                val b = bands.getOrNull(selectedBand) ?: return@detectTransformGestures
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val newFreq = if (abs(zoom - 1f) < 0.02f) {
                                    xToFreq(freqToX(b.freqHz, w) + pan.x, w)
                                } else {
                                    b.freqHz
                                }
                                val newDb = if (abs(zoom - 1f) < 0.02f) {
                                    yToDb(dbToY(b.gainDb, h) + pan.y, h).coerceIn(-15f, 15f)
                                } else {
                                    b.gainDb
                                }
                                val newQ = (b.q * zoom).coerceIn(0.3f, 10f)
                                if (centroid.isSpecified) {
                                    onBandChanged(selectedBand, newFreq, newDb, newQ)
                                }
                            }
                        }
                ) {
                    @Suppress("UNUSED_EXPRESSION")
                    eqVersion
                    sampleCurve(freqs, outDb)

                    val w = size.width
                    val h = size.height

                    // Log frequency gridlines (100 Hz, 1 kHz, 10 kHz)
                    listOf(100f, 1000f, 10_000f).forEach { f ->
                        val x = freqToX(f, w)
                        drawLine(palette.outline.copy(alpha = 0.55f), Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
                    }
                    // Horizontal 0 dB center line and +-6 dB lines
                    listOf(-6f, 0f, 6f).forEach { db ->
                        val y = dbToY(db, h)
                        drawLine(
                            palette.outline.copy(alpha = if (db == 0f) 0.85f else 0.4f),
                            Offset(0f, y),
                            Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Build response curve path + fill path
                    val linePath = Path()
                    val fillPath = Path()
                    val zeroY = dbToY(0f, h)
                    for (i in 0 until sampleCount) {
                        val x = (i.toFloat() / (sampleCount - 1)) * w
                        val y = dbToY(outDb[i], h)
                        if (i == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, zeroY)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(w, zeroY)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(palette.textPrimary.copy(alpha = 0.14f), Color.Transparent),
                            startY = 0f,
                            endY = h
                        ),
                        style = Fill
                    )
                    drawPath(
                        path = linePath,
                        color = palette.textPrimary,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Draw handles (selected band gets ice-white glow)
                    bands.forEachIndexed { idx, band ->
                        val bx = freqToX(band.freqHz, w)
                        val by = dbToY(band.gainDb, h)
                        val isSel = idx == selectedBand
                        if (isSel) {
                            drawCircle(palette.glow.copy(alpha = 0.35f), radius = 13.dp.toPx(), center = Offset(bx, by))
                        }
                        drawCircle(
                            color = if (isSel) palette.textPrimary else SaturnTokens.Silver300.copy(alpha = 0.72f),
                            radius = if (isSel) 7.dp.toPx() else 4.5.dp.toPx(),
                            center = Offset(bx, by)
                        )
                        if (isSel) {
                            drawCircle(palette.base, radius = 2.5.dp.toPx(), center = Offset(bx, by))
                        }
                    }
                }

                // Selected band tooltip chip
                if (sel != null) {
                    val fStr = if (sel.freqHz >= 1000f) String.format(Locale.US, "%.1fk Hz", sel.freqHz / 1000f) else "${sel.freqHz.toInt()} Hz"
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .glass(cornerRadius = 10.dp, selected = true)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "B%d  %s  %+.1f dB  Q %.2f", selectedBand + 1, fStr, sel.gainDb, sel.q),
                            style = SaturnType.NumeralSmall,
                            color = palette.textPrimary
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("20", style = SaturnType.LabelCaps, color = palette.textTertiary)
                Text("100", style = SaturnType.LabelCaps, color = palette.textTertiary)
                Text("1K", style = SaturnType.LabelCaps, color = palette.textTertiary)
                Text("10K", style = SaturnType.LabelCaps, color = palette.textTertiary)
                Text("20K", style = SaturnType.LabelCaps, color = palette.textTertiary)
            }
        }
    }
}
