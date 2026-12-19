package com.saturn.player.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.saturn.player.NativeEngine
import com.saturn.player.NativeEngine.ParamId
import com.saturn.player.data.EqSlotState
import kotlinx.coroutines.flow.first
import org.json.JSONObject

private val Context.engineStateDataStore: DataStore<Preferences> by preferencesDataStore(name = "saturn_engine_state")

/**
 * Persists the live DSP engine state (every user-facing ParamId plus master gain) so the sound
 * survives app restarts, and owns the first-run "club heavy" default profile.
 *
 * Kept in its own DataStore so it never touches settings, presets or EQ slot storage.
 */
class EngineStateStore(private val context: Context) {

    data class State(val gain: Float, val params: Map<Int, Float>)

    companion object {
        private val K_STATE = stringPreferencesKey("engine_state_v1")

        /** First-run master gain. Engine limiter stays last in the chain and still protects the output. */
        const val HEAVY_GAIN = 1.0f

        /**
         * Params that are NOT saved here because something else owns them:
         * settings flow (bit-perfect, replay-gain mode, crossfade), route detection (output class),
         * EQ slots (max EQ range), session-only state (speed, A/B bypass) and the IR-dependent convolver.
         */
        private val SKIP = setOf(
            ParamId.BIT_PERFECT_MODE.id,
            ParamId.OUTPUT_GAIN.id,
            ParamId.REPLAY_GAIN_MODE.id,
            ParamId.CROSSFADE_SECONDS.id,
            ParamId.PLAYBACK_SPEED.id,
            ParamId.EQ_MAX_GAIN_DB.id,
            ParamId.CONVOLVER_ENABLED.id,
            ParamId.OUTPUT_CLASS.id,
            ParamId.AB_BYPASS_SIGNATURE.id
        )

        /** Heavy, controlled, club-style profile. Gain staging is handled by auto preamp, AGC and limiter. */
        fun heavyDefaults(): State = State(
            gain = HEAVY_GAIN,
            params = mapOf(
                // Power engine: "Wide Bass" voicing
                ParamId.POWER_ENABLED.id to 1f,
                ParamId.POWER_MODE.id to 3f,
                ParamId.POWER_AMOUNT.id to 70f,
                ParamId.POWER_CONTOUR.id to 55f,
                ParamId.POWER_DYNAMICS.id to 50f,
                ParamId.POWER_WARMTH.id to 40f,
                ParamId.POWER_WIDTH.id to 70f,
                ParamId.POWER_PRESENCE_DB.id to 1.0f,
                ParamId.POWER_BASS_DB.id to 2.0f,
                // Spatial suite: wide but not washy
                ParamId.SPATIAL_SUITE_ENABLED.id to 1f,
                ParamId.SURROUND_VARIANT.id to 1f,
                ParamId.SURROUND_DISTANCE.id to 50f,
                ParamId.SURROUND_ROOM.id to 45f,
                ParamId.Z_BASS.id to 65f,
                ParamId.Z_BASS_CUTOFF_HZ.id to 90f,
                ParamId.Z_BASS_HARM_BAL.id to 75f,
                ParamId.Z_TREBLE.id to 45f,
                ParamId.Z_TREBLE_GUARD.id to 60f,
                ParamId.Z_SURROUND.id to 60f,
                ParamId.Z_BOOST.id to 25f,
                // Crystalizer: clear top end with de-harsh so it never bites
                ParamId.CRYSTAL_ENABLED.id to 1f,
                ParamId.CRYSTAL_MODE.id to 0f,
                ParamId.CRYSTAL_AMOUNT.id to 45f,
                ParamId.CRYSTAL_ATTACK.id to 55f,
                ParamId.CRYSTAL_SUSTAIN.id to 58f,
                ParamId.CRYSTAL_AIR.id to 52f,
                ParamId.CRYSTAL_EXTENSION.id to 0f,
                ParamId.CRYSTAL_DEHARSH.id to 55f,
                // Sub bass synth: the "speaker stack" weight on small drivers
                ParamId.SUB_BASS_ENABLED.id to 1f,
                ParamId.SUB_BASS_MIX.id to 0.38f,
                ParamId.SUB_BASS_INPUT_HZ.id to 90f,
                ParamId.SUB_BASS_OUTPUT_HZ.id to 50f,
                ParamId.CLARITY_ENABLED.id to 1f,
                ParamId.CLARITY_PROCESS.id to 0.35f,
                ParamId.CLARITY_AMOUNT.id to 0.30f,
                ParamId.CLARITY_LOW_DELAY_MS.id to 1.5f,
                ParamId.SPATIAL_ENABLED.id to 0f,
                // EQ: auto preamp compensates the bass boost so it cannot clip
                ParamId.EQ_ENABLED.id to 1f,
                ParamId.EQ_AUTO_PREAMP.id to 1f,
                ParamId.EQ_PREAMP_DB.id to 0f,
                // Dynamics + AGC keep it tight and loud without pumping
                ParamId.DYNAMICS_ENABLED.id to 1f,
                ParamId.DYNAMICS_AMOUNT.id to 0.35f,
                ParamId.DYNAMICS_LOW_DB.id to 1.0f,
                ParamId.DYNAMICS_MID_DB.id to 0f,
                ParamId.DYNAMICS_HIGH_DB.id to 0f,
                ParamId.DYNAMICS_SPEED.id to 0.5f,
                ParamId.DYNAMICS_SOLO.id to 0f,
                ParamId.AGC_ENABLED.id to 1f,
                ParamId.AGC_DEPTH.id to 55f,
                ParamId.REVERB_ENABLED.id to 0f,
                ParamId.AB_LOUDNESS_MATCH.id to 1f,
                // Limiter is always last
                ParamId.LIMITER_ENABLED.id to 1f,
                ParamId.LIMITER_CEILING_DB.id to -0.3f,
                ParamId.LIMITER_RELEASE_MS.id to 120f,
                ParamId.BALANCE.id to 0f,
                ParamId.MONO_OUTPUT.id to 0f,
                // Master switch last (see apply())
                ParamId.ENHANCEMENT_ENABLED.id to 1f
            )
        )

        /** Slot 0 on a fresh install: authored "Bass Booster" curve. */
        fun heavyEqSlot0(): EqSlotState = EqSlotState(
            bandCount = 10,
            x2Range = false,
            presetIndex = 12,
            gainsDb = PresetStore.EQ_PRESETS_10[12].second
        )
    }

    /** Reads every persistable param from the running engine. [userGain] is the user's gain, not the ducked one. */
    fun snapshot(userGain: Float): State {
        val out = LinkedHashMap<Int, Float>()
        val count = NativeEngine.paramCount()
        for (id in 0 until count) {
            if (id in SKIP) continue
            out[id] = NativeEngine.getParam(ParamId.values()[id])
        }
        return State(userGain, out)
    }

    /**
     * Pushes saved params into the engine. Effect params go first and the master enhancement switch last:
     * the native chain re-seeds its default profile if the master switch is touched before any effect param,
     * which would overwrite the restored values.
     */
    fun apply(state: State) {
        val master = ParamId.ENHANCEMENT_ENABLED.id
        val count = NativeEngine.paramCount()
        for ((id, v) in state.params) {
            if (id == master || id in SKIP || id !in 0 until count) continue
            NativeEngine.setParamRaw(id, v)
        }
        state.params[master]?.let { NativeEngine.setParamRaw(master, it) }
    }

    suspend fun save(state: State) {
        val root = JSONObject()
        root.put("gain", state.gain.toDouble())
        val p = JSONObject()
        state.params.forEach { (id, v) -> p.put(id.toString(), v.toDouble()) }
        root.put("params", p)
        context.engineStateDataStore.edit { it[K_STATE] = root.toString() }
    }

    /** Null on first run (or unreadable data), which means "use the heavy defaults". */
    suspend fun load(): State? {
        val raw = context.engineStateDataStore.data.first()[K_STATE] ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val p = root.getJSONObject("params")
            val map = HashMap<Int, Float>()
            val keys = p.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = k.toIntOrNull() ?: continue
                val v = p.optDouble(k, Double.NaN)
                if (!v.isNaN()) map[id] = v.toFloat()
            }
            if (map.isEmpty()) null
            else State(root.optDouble("gain", HEAVY_GAIN.toDouble()).toFloat().coerceIn(0f, 1f), map)
        }.getOrNull()
    }
}
