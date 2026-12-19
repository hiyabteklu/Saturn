package com.saturn.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.theme.Motion
import com.saturn.player.ui.theme.SaturnTheme

/** Plain Kotlin thresholds for Tune Guard (easy to tune and unit-test without Android). */
object GuardThresholds {
    const val HOLD_MS = 1_500L
    const val LIMITER_HOLD_MS = 3_000L
    const val COOLDOWN_MS = 10L * 60L * 1_000L
    const val HEADROOM_PEAK_DB = -1.0f
    const val LIMITER_GR_DB = 6.0f
    const val BASS_STACK_DB = 9.0f
    const val SPATIAL_WIDTH_PCT = 85.0f
    const val CRYSTAL_PCT = 70.0f
    const val ROOM_MIX_PCT = 50.0f
    const val SPATIAL_ROOM_PCT = 80.0f
    const val USELESS_EQ_ABS_DB = 0.3f
    const val PARAM_RESET_DELTA_RATIO = 0.10f
}

enum class GuardRuleId {
    HEADROOM,
    LIMITER_OVERWORKED,
    BASS_STACKING,
    OVER_WIDENING,
    MONO_CLASH,
    ROOM_SPATIAL_OVERLOAD,
    USELESS_EQ
}

/** Pure input snapshot for Tune Guard evaluation (zero Android/Compose dependencies). */
data class GuardInput(
    val enhancementEnabled: Boolean = true,
    val isPlaying: Boolean = true,
    val eqEnabled: Boolean = false,
    val eqBandsDb: List<Float> = emptyList(),
    val eqBandFreqsHz: List<Float> = emptyList(),
    val powerEnabled: Boolean = false,
    val powerAmountPct: Float = 0f,
    val powerBassDb: Float = 0f,
    val crystalEnabled: Boolean = false,
    val crystalAmountPct: Float = 0f,
    val spatialEnabled: Boolean = false,
    val spatialWidthPct: Float = 0f,
    val monoOutput: Boolean = false,
    val roomMixPct: Float = 0f, // max(reverbLevel, convolverWet*100) when enabled
    val limiterGrDb: Float = 0f,
    val outputGain: Float = 0.2f
)

data class GuardHintState(
    val rule: GuardRuleId,
    val message: String,
    val fixLabel: String? = null
)

/**
 * Pure Kotlin Tune Guard evaluator:
 * - Debounces each rule for 1.5 s (3 s for limiter overworked) before firing
 * - Enforces a 10-minute cooldown per rule (cleared if the related parameter moves > 10%)
 * - Surfaces at most 1 quiet, friendly hint at a time
 */
class TuneGuardEngine {
    private val firstSeenMs = mutableMapOf<GuardRuleId, Long>()
    private val lastDismissedMs = mutableMapOf<GuardRuleId, Long>()
    private val lastSignature = mutableMapOf<GuardRuleId, Float>()
    private var activeRule: GuardRuleId? = null

    fun resetCooldowns() {
        firstSeenMs.clear()
        lastDismissedMs.clear()
        lastSignature.clear()
        activeRule = null
    }

    fun dismiss(rule: GuardRuleId, nowMs: Long) {
        lastDismissedMs[rule] = nowMs
        firstSeenMs.remove(rule)
        if (activeRule == rule) activeRule = null
    }

    fun evaluate(input: GuardInput, nowMs: Long): GuardHintState? {
        if (!input.enhancementEnabled) {
            firstSeenMs.clear()
            activeRule = null
            return null
        }

        val candidates = mutableListOf<Triple<GuardRuleId, Float, GuardHintState>>()

        // 1. Headroom: strongest positive EQ + Power drive + Crystal -> projected pre-limiter peak > -1 dBFS
        val maxEqBoost = if (input.eqEnabled) input.eqBandsDb.maxOrNull()?.coerceAtLeast(0f) ?: 0f else 0f
        val powerBoostDb = if (input.powerEnabled) (input.powerAmountPct / 100f) * 4.5f + input.powerBassDb.coerceAtLeast(0f) * 0.45f else 0f
        val crystalBoostDb = if (input.crystalEnabled) (input.crystalAmountPct / 100f) * 3.0f else 0f
        val estPeakDb = -6.0f + maxEqBoost + powerBoostDb + crystalBoostDb
        if (estPeakDb > GuardThresholds.HEADROOM_PEAK_DB) {
            candidates.add(
                Triple(
                    GuardRuleId.HEADROOM,
                    estPeakDb,
                    GuardHintState(
                        rule = GuardRuleId.HEADROOM,
                        message = "High boosts are eating headroom before the limiter.",
                        fixLabel = "Ease"
                    )
                )
            )
        }

        // 2. Limiter overworked (> 6 dB GR for > 3 s of playback)
        if (input.isPlaying && input.limiterGrDb > GuardThresholds.LIMITER_GR_DB) {
            candidates.add(
                Triple(
                    GuardRuleId.LIMITER_OVERWORKED,
                    input.limiterGrDb,
                    GuardHintState(
                        rule = GuardRuleId.LIMITER_OVERWORKED,
                        message = "The limiter is working hard. Lowering boosts opens up dynamics.",
                        fixLabel = "Ease"
                    )
                )
            )
        }

        // 3. Bass stacking: Power low-end boost + EQ <= 120 Hz > +9 dB
        val eqLowBoost = if (input.eqEnabled) {
            input.eqBandsDb.indices
                .filter { i -> input.eqBandFreqsHz.getOrElse(i) { 999f } <= 120f }
                .maxOfOrNull { input.eqBandsDb[it] }
                ?.coerceAtLeast(0f) ?: 0f
        } else 0f
        val powerLowDb = if (input.powerEnabled) input.powerBassDb.coerceAtLeast(0f) + (input.powerAmountPct / 100f) * 4.5f else 0f
        val totalBassDb = eqLowBoost + powerLowDb
        if (totalBassDb > GuardThresholds.BASS_STACK_DB) {
            candidates.add(
                Triple(
                    GuardRuleId.BASS_STACKING,
                    totalBassDb,
                    GuardHintState(
                        rule = GuardRuleId.BASS_STACKING,
                        message = "Power bass and low EQ are stacking high — try easing one back.",
                        fixLabel = "Ease"
                    )
                )
            )
        }

        // 4. Over-widening: Spatial width > 85% + Crystal > 70%
        if (input.spatialEnabled && input.crystalEnabled &&
            input.spatialWidthPct > GuardThresholds.SPATIAL_WIDTH_PCT &&
            input.crystalAmountPct > GuardThresholds.CRYSTAL_PCT
        ) {
            candidates.add(
                Triple(
                    GuardRuleId.OVER_WIDENING,
                    input.spatialWidthPct + input.crystalAmountPct,
                    GuardHintState(
                        rule = GuardRuleId.OVER_WIDENING,
                        message = "Wide stage plus high Crystal can sound thin on bright tracks.",
                        fixLabel = "Ease"
                    )
                )
            )
        }

        // 5. Mono clash: Mono downmix ON while any Spatial module is active
        if (input.monoOutput && input.spatialEnabled) {
            candidates.add(
                Triple(
                    GuardRuleId.MONO_CLASH,
                    1f,
                    GuardHintState(
                        rule = GuardRuleId.MONO_CLASH,
                        message = "Mono is on, so Spatial width is cancelling itself out.",
                        fixLabel = "Bypass"
                    )
                )
            )
        }

        // 6. Room + Spatial overload: room/convolver mix > 50% + Spatial > 80%
        if (input.spatialEnabled &&
            input.roomMixPct > GuardThresholds.ROOM_MIX_PCT &&
            input.spatialWidthPct > GuardThresholds.SPATIAL_ROOM_PCT
        ) {
            candidates.add(
                Triple(
                    GuardRuleId.ROOM_SPATIAL_OVERLOAD,
                    input.roomMixPct + input.spatialWidthPct,
                    GuardHintState(
                        rule = GuardRuleId.ROOM_SPATIAL_OVERLOAD,
                        message = "Heavy room mix with wide Spatial can blur detail.",
                        fixLabel = "Ease"
                    )
                )
            )
        }

        // 7. Useless EQ: EQ is ON but all bands are within +-0.3 dB
        if (input.eqEnabled && input.eqBandsDb.isNotEmpty() &&
            input.eqBandsDb.all { kotlin.math.abs(it) <= GuardThresholds.USELESS_EQ_ABS_DB }
        ) {
            candidates.add(
                Triple(
                    GuardRuleId.USELESS_EQ,
                    input.eqBandsDb.maxOfOrNull { kotlin.math.abs(it) } ?: 0f,
                    GuardHintState(
                        rule = GuardRuleId.USELESS_EQ,
                        message = "EQ is on, though every band is still flat.",
                        fixLabel = null
                    )
                )
            )
        }

        val triggeredIds = candidates.map { it.first }.toSet()
        // Clear hold timers for rules that are no longer triggered
        firstSeenMs.keys.retainAll(triggeredIds)
        if (activeRule != null && activeRule !in triggeredIds) {
            activeRule = null
        }

        for ((rule, sig, state) in candidates) {
            // Reset cooldown if the related parameter moved by > 10%
            val prevSig = lastSignature[rule]
            if (prevSig != null && kotlin.math.abs(prevSig) > 1e-4f) {
                val delta = kotlin.math.abs(sig - prevSig) / kotlin.math.abs(prevSig)
                if (delta > GuardThresholds.PARAM_RESET_DELTA_RATIO) {
                    lastDismissedMs.remove(rule)
                }
            }
            lastSignature[rule] = sig

            val dismissedAt = lastDismissedMs[rule]
            if (dismissedAt != null && nowMs - dismissedAt < GuardThresholds.COOLDOWN_MS) {
                continue
            }

            val start = firstSeenMs.getOrPut(rule) { nowMs }
            val requiredHold = if (rule == GuardRuleId.LIMITER_OVERWORKED) {
                GuardThresholds.LIMITER_HOLD_MS
            } else {
                GuardThresholds.HOLD_MS
            }
            if (nowMs - start >= requiredHold) {
                activeRule = rule
                return state
            }
        }

        return null
    }
}

val GuardAmber = Color(0xFFFFD68A)

/** Quiet soft-amber glass pill shown near the top of Now Playing / Sound Studio. */
@Composable
fun GuardHint(
    hint: GuardHintState?,
    onDismiss: () -> Unit,
    onFix: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val pillShape = RoundedCornerShape(18.dp)

    AnimatedVisibility(
        visible = hint != null,
        enter = fadeIn(tween(Motion.GUARD_FADE_MS)),
        exit = fadeOut(tween(Motion.GUARD_FADE_MS)),
        modifier = modifier
    ) {
        if (hint != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(pillShape)
                    .background(palette.surfaceRaised.copy(alpha = 0.92f))
                    .border(1.dp, GuardAmber.copy(alpha = 0.40f), pillShape)
                    .saturnClickable(shape = pillShape, onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(GuardAmber)
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = hint.message,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = GuardAmber,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (hint.fixLabel != null && onFix != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(GuardAmber.copy(alpha = 0.16f))
                            .border(1.dp, GuardAmber.copy(alpha = 0.42f), RoundedCornerShape(50))
                            .saturnClickable(
                                shape = RoundedCornerShape(50),
                                haptic = true,
                                onClick = onFix
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = hint.fixLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GuardAmber
                        )
                    }
                }
            }
        }
    }
}
