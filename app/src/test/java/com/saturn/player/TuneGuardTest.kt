package com.saturn.player

import com.saturn.player.ui.GuardInput
import com.saturn.player.ui.GuardRuleId
import com.saturn.player.ui.GuardThresholds
import com.saturn.player.ui.TuneGuardEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TuneGuardTest {

    @Test
    fun rule1_headroom_firesAfterHold() {
        val engine = TuneGuardEngine()
        val input = GuardInput(
            enhancementEnabled = true,
            eqEnabled = true,
            eqBandsDb = listOf(4f, 5f, 3f),
            eqBandFreqsHz = listOf(60f, 1000f, 8000f),
            powerEnabled = true,
            powerAmountPct = 80f,
            powerBassDb = 3f,
            crystalEnabled = true,
            crystalAmountPct = 60f
        )

        assertNull(engine.evaluate(input, nowMs = 0L))
        assertNull(engine.evaluate(input, nowMs = GuardThresholds.HOLD_MS - 1L))
        val hint = engine.evaluate(input, nowMs = GuardThresholds.HOLD_MS)
        assertNotNull(hint)
        assertEquals(GuardRuleId.HEADROOM, hint?.rule)
        assertEquals("Ease", hint?.fixLabel)
    }

    @Test
    fun rule3_bassStacking_firesWhenLowEqPlusPowerExceeds9Db() {
        val engine = TuneGuardEngine()
        val input = GuardInput(
            enhancementEnabled = true,
            eqEnabled = true,
            eqBandsDb = listOf(6.0f, 0f, 0f),
            eqBandFreqsHz = listOf(80f, 1000f, 8000f),
            powerEnabled = true,
            powerAmountPct = 50f,
            powerBassDb = 3.0f
        )

        assertNull(engine.evaluate(input, nowMs = 1000L))
        val hint = engine.evaluate(input, nowMs = 1000L + GuardThresholds.HOLD_MS)
        assertNotNull(hint)
        assertEquals(GuardRuleId.BASS_STACKING, hint?.rule)
    }

    @Test
    fun rule5_monoClash_firesWhenMonoAndSpatialBothOn() {
        val engine = TuneGuardEngine()
        val input = GuardInput(
            enhancementEnabled = true,
            monoOutput = true,
            spatialEnabled = true,
            spatialWidthPct = 50f
        )

        assertNull(engine.evaluate(input, nowMs = 0L))
        val hint = engine.evaluate(input, nowMs = GuardThresholds.HOLD_MS)
        assertNotNull(hint)
        assertEquals(GuardRuleId.MONO_CLASH, hint?.rule)
        assertEquals("Bypass", hint?.fixLabel)
    }

    @Test
    fun rule7_uselessEq_firesWhenAllBandsWithin03Db() {
        val engine = TuneGuardEngine()
        val input = GuardInput(
            enhancementEnabled = true,
            eqEnabled = true,
            eqBandsDb = listOf(0.0f, 0.2f, -0.3f, 0.1f),
            eqBandFreqsHz = listOf(60f, 250f, 1000f, 8000f)
        )

        assertNull(engine.evaluate(input, nowMs = 0L))
        val hint = engine.evaluate(input, nowMs = GuardThresholds.HOLD_MS)
        assertNotNull(hint)
        assertEquals(GuardRuleId.USELESS_EQ, hint?.rule)
        assertNull(hint?.fixLabel)
    }

    @Test
    fun dismissEnforcesCooldownUntilParameterMovesOver10Pct() {
        val engine = TuneGuardEngine()
        val heavy = GuardInput(
            enhancementEnabled = true,
            eqEnabled = true,
            eqBandsDb = listOf(6.0f),
            eqBandFreqsHz = listOf(60f),
            powerEnabled = true,
            powerAmountPct = 50f,
            powerBassDb = 3.0f
        )

        assertNull(engine.evaluate(heavy, nowMs = 0L))
        assertNotNull(engine.evaluate(heavy, nowMs = 2_000L))
        engine.dismiss(GuardRuleId.BASS_STACKING, nowMs = 2_000L)

        // Still inside 10-minute cooldown with unchanged parameters
        assertNull(engine.evaluate(heavy, nowMs = 10_000L))
        assertNull(engine.evaluate(heavy, nowMs = 15_000L))

        // Move parameter by > 10%: cooldown clears and hint re-arms after hold
        val heavier = heavy.copy(powerBassDb = 6.0f)
        assertNull(engine.evaluate(heavier, nowMs = 20_000L))
        val hint = engine.evaluate(heavier, nowMs = 20_000L + GuardThresholds.HOLD_MS)
        assertNotNull(hint)
        assertEquals(GuardRuleId.BASS_STACKING, hint?.rule)
    }
}
