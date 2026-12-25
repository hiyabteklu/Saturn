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
 * Persists the live DSP engine state (every user-facing ParamId plus master gain and whether
 * the user has manually edited the EQ) so the sound survives app restarts, and owns the
 * "Saturn V" default profile (S2 in docs/SOUND_AND_NAV_PLAN.md).
 *
 * Stored under `engine_state_v2` so existing installs automatically migrate once away from
 * the old heavy v1 defaults while keeping user presets and EQ slots 2–4 intact.
 */
class EngineStateStore(private val context: Context) {

    data class State(
        val gain: Float,
        val params: Map<Int, Float>,
        val userEditedEq: Boolean = false
    )

    companion object {
        private val K_STATE = stringPreferencesKey("engine_state_v2")

        /** Default master gain (owner's choice). Safety limiter stays last at -1.0 dBFS. */
        const val DEFAULT_GAIN = 1.0f
        const val HEAVY_GAIN = DEFAULT_GAIN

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

        /**
         * Saturn V default profile (S1 + S2):
         * - AGC, Dynamics, Power, Crystal, Clarity, Sub Bass, A/B loudness match all OFF
         * - Space: Spatial Suite Z-Surround 16 (others 0) + Room Reverb level 10 / depth 40 on earphones/headphones/BT/DAC
         * - Both Spatial Suite and Reverb OFF on phone speaker
         * - Limiter always last at -1.0 dBFS, 120 ms release; master gain 1.0
         */
        fun saturnVDefaults(isPhoneSpeaker: Boolean = false): State = State(
            gain = DEFAULT_GAIN,
            userEditedEq = false,
            params = mapOf(
                // Heavy engines & levellers OFF
                ParamId.POWER_ENABLED.id to 0f,
                ParamId.POWER_MODE.id to 1f,
                ParamId.POWER_AMOUNT.id to 65f,
                ParamId.POWER_CONTOUR.id to 50f,
                ParamId.POWER_DYNAMICS.id to 45f,
                ParamId.POWER_WARMTH.id to 30f,
                ParamId.POWER_WIDTH.id to 70f,
                ParamId.POWER_PRESENCE_DB.id to 1.2f,
                ParamId.POWER_BASS_DB.id to 1.0f,
                ParamId.CRYSTAL_ENABLED.id to 0f,
                ParamId.CRYSTAL_MODE.id to 0f,
                ParamId.CRYSTAL_AMOUNT.id to 42f,
                ParamId.CRYSTAL_ATTACK.id to 55f,
                ParamId.CRYSTAL_SUSTAIN.id to 58f,
                ParamId.CRYSTAL_AIR.id to 52f,
                ParamId.CRYSTAL_EXTENSION.id to 0f,
                ParamId.CRYSTAL_DEHARSH.id to 45f,
                ParamId.CLARITY_ENABLED.id to 0f,
                ParamId.CLARITY_PROCESS.id to 0.35f,
                ParamId.CLARITY_AMOUNT.id to 0.30f,
                ParamId.CLARITY_LOW_DELAY_MS.id to 1.5f,
                ParamId.SUB_BASS_ENABLED.id to 0f,
                ParamId.SUB_BASS_MIX.id to 0.30f,
                ParamId.SUB_BASS_INPUT_HZ.id to 90f,
                ParamId.SUB_BASS_OUTPUT_HZ.id to 55f,
                ParamId.SPATIAL_ENABLED.id to 0f,
                ParamId.DYNAMICS_ENABLED.id to 0f,
                ParamId.DYNAMICS_AMOUNT.id to 0.35f,
                ParamId.DYNAMICS_LOW_DB.id to 0f,
                ParamId.DYNAMICS_MID_DB.id to 0f,
                ParamId.DYNAMICS_HIGH_DB.id to 0f,
                ParamId.DYNAMICS_SPEED.id to 0.5f,
                ParamId.DYNAMICS_SOLO.id to 0f,
                ParamId.AGC_ENABLED.id to 0f,
                ParamId.AGC_DEPTH.id to 60f,
                ParamId.AB_LOUDNESS_MATCH.id to 0f,
                // Space: subtle on earphones/headphones; strictly OFF on phone speaker
                ParamId.SPATIAL_SUITE_ENABLED.id to if (isPhoneSpeaker) 0f else 1f,
                ParamId.SURROUND_VARIANT.id to 1f,
                ParamId.SURROUND_DISTANCE.id to 50f,
                ParamId.SURROUND_ROOM.id to 45f,
                ParamId.Z_BASS.id to 0f,
                ParamId.Z_BASS_CUTOFF_HZ.id to 95f,
                ParamId.Z_BASS_HARM_BAL.id to 70f,
                ParamId.Z_TREBLE.id to 0f,
                ParamId.Z_TREBLE_GUARD.id to 55f,
                ParamId.Z_SURROUND.id to if (isPhoneSpeaker) 0f else 16f,
                ParamId.Z_BOOST.id to 0f,
                ParamId.REVERB_ENABLED.id to if (isPhoneSpeaker) 0f else 1f,
                ParamId.REVERB_MODE.id to 0f, // Room
                ParamId.REVERB_LEVEL.id to if (isPhoneSpeaker) 0f else 10f,
                ParamId.REVERB_DEPTH.id to 40f,
                // EQ: soft auto-preamp capped at 4 dB in C++
                ParamId.EQ_ENABLED.id to 1f,
                ParamId.EQ_AUTO_PREAMP.id to 1f,
                ParamId.EQ_PREAMP_DB.id to 0f,
                // Limiter always last at -1.0 dBFS, 120 ms release
                ParamId.LIMITER_ENABLED.id to 1f,
                ParamId.LIMITER_CEILING_DB.id to -1.0f,
                ParamId.LIMITER_RELEASE_MS.id to 120f,
                ParamId.BALANCE.id to 0f,
                ParamId.MONO_OUTPUT.id to 0f,
                // Master switch last (see apply())
                ParamId.ENHANCEMENT_ENABLED.id to 1f
            )
        )

        fun heavyDefaults(): State = saturnVDefaults(isPhoneSpeaker = false)

        /** Slot 0 curve for Saturn V matching the detected output class. */
        fun saturnVEqSlot0(isPhoneSpeaker: Boolean): EqSlotState = EqSlotState(
            bandCount = 10,
            x2Range = false,
            presetIndex = -1,
            gainsDb = if (isPhoneSpeaker) PresetStore.SATURN_V_SPEAKER else PresetStore.SATURN_V_EARPHONES
        )

        fun heavyEqSlot0(): EqSlotState = saturnVEqSlot0(isPhoneSpeaker = false)
    }

    /** Reads every persistable param from the running engine. [userGain] is the user's gain, not the ducked one. */
    fun snapshot(userGain: Float, userEditedEq: Boolean): State {
        val out = LinkedHashMap<Int, Float>()
        val count = NativeEngine.paramCount()
        for (id in 0 until count) {
            if (id in SKIP) continue
            out[id] = NativeEngine.getParam(ParamId.values()[id])
        }
        return State(userGain, out, userEditedEq)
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
        root.put("userEditedEq", state.userEditedEq)
        val p = JSONObject()
        state.params.forEach { (id, v) -> p.put(id.toString(), v.toDouble()) }
        root.put("params", p)
        context.engineStateDataStore.edit { it[K_STATE] = root.toString() }
    }

    /** Null on first run / v1->v2 migration (or unreadable data), which means "apply Saturn V defaults once". */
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
            else State(
                gain = root.optDouble("gain", DEFAULT_GAIN.toDouble()).toFloat().coerceIn(0f, 1f),
                params = map,
                userEditedEq = root.optBoolean("userEditedEq", false)
            )
        }.getOrNull()
    }
}
