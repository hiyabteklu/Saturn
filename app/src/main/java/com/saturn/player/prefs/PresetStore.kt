package com.saturn.player.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.saturn.player.data.AppSettings
import com.saturn.player.data.AudioOutputType
import com.saturn.player.data.ResumeState
import com.saturn.player.data.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.saturnDataStore: DataStore<Preferences> by preferencesDataStore(name = "saturn_prefs")

data class SoundPreset(
    val id: String,
    val name: String,
    val builtIn: Boolean,
    val params: Map<String, Float>,
    val graphicEq10: List<Float> = List(10) { 0f },
    val rawEngineJson: String? = null
)

/**
 * DataStore-backed preferences, built-in and user DSP presets, per-output auto-preset mapping,
 * and crash-safe playback resume state.
 */
class PresetStore(private val context: Context) {

    companion object {
        private val K_THEME = stringPreferencesKey("theme_mode")
        private val K_REDUCE_TRANSPARENCY = booleanPreferencesKey("reduce_transparency")
        private val K_REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        private val K_RG_MODE = intPreferencesKey("replay_gain_mode")
        private val K_CROSSFADE = floatPreferencesKey("crossfade_seconds")
        private val K_GAPLESS = booleanPreferencesKey("gapless_enabled")
        private val K_BIT_PERFECT = booleanPreferencesKey("bit_perfect_enabled")
        private val K_AUTO_OUTPUT_PRESET = booleanPreferencesKey("auto_output_preset")
        private val K_DEFAULT_SLEEP_MIN = intPreferencesKey("default_sleep_minutes")
        private val K_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val K_DEV_MODE = booleanPreferencesKey("developer_mode")

        private val K_USER_PRESETS = stringPreferencesKey("user_presets_json")
        private val K_ACTIVE_PRESET_ID = stringPreferencesKey("active_preset_id")
        private val K_PRESET_SPEAKER = stringPreferencesKey("preset_for_speaker")
        private val K_PRESET_WIRED = stringPreferencesKey("preset_for_wired")
        private val K_PRESET_BT = stringPreferencesKey("preset_for_bluetooth")

        private val K_RESUME_URIS = stringPreferencesKey("resume_queue_uris")
        private val K_RESUME_INDEX = intPreferencesKey("resume_index")
        private val K_RESUME_POS_MS = longPreferencesKey("resume_pos_ms")

        val BUILT_IN_PRESETS: List<SoundPreset> = listOf(
            SoundPreset(
                id = "builtin_flat",
                name = "Flat",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 0f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 0f,
                    "convolver_enabled" to 0f,
                    "limiter_enabled" to 1f
                ),
                graphicEq10 = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            ),
            SoundPreset(
                id = "builtin_bass_boost",
                name = "Bass Boost",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 1f,
                    "sub_bass_mix" to 0.48f,
                    "sub_bass_input_hz" to 95f,
                    "sub_bass_output_hz" to 52f,
                    "spatial_enabled" to 0f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 0f,
                    "convolver_enabled" to 0f
                ),
                graphicEq10 = listOf(5.5f, 4.5f, 2.5f, 0.5f, 0f, 0f, 0.5f, 1.0f, 1.0f, 0.5f)
            ),
            SoundPreset(
                id = "builtin_vocal",
                name = "Vocal",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "clarity_enabled" to 1f,
                    "clarity_process" to 0.30f,
                    "clarity_amount" to 0.25f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 0f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 1f,
                    "dynamics_amount" to 0.25f,
                    "dynamics_mid_db" to 1.5f
                ),
                graphicEq10 = listOf(-1.5f, -1.0f, -0.5f, 1.0f, 2.5f, 3.5f, 3.0f, 1.5f, 0.5f, 0f)
            ),
            SoundPreset(
                id = "builtin_rock",
                name = "Rock",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "clarity_enabled" to 1f,
                    "clarity_process" to 0.40f,
                    "clarity_amount" to 0.35f,
                    "sub_bass_enabled" to 1f,
                    "sub_bass_mix" to 0.25f,
                    "spatial_enabled" to 0f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 1f,
                    "dynamics_amount" to 0.30f
                ),
                graphicEq10 = listOf(4.0f, 3.0f, 1.0f, -1.0f, -1.5f, 0.5f, 2.0f, 3.5f, 4.0f, 3.5f)
            ),
            SoundPreset(
                id = "builtin_classical",
                name = "Classical",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 1f,
                    "spatial_width" to 1.15f,
                    "spatial_crossfeed" to 0.20f,
                    "spatial_distance" to 0.35f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 0f
                ),
                graphicEq10 = listOf(1.5f, 1.0f, 0f, 0f, 0f, 0f, 0.5f, 1.5f, 2.0f, 2.0f)
            ),
            SoundPreset(
                id = "builtin_headphone_crystal",
                name = "Headphone Crystal",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "clarity_enabled" to 1f,
                    "clarity_process" to 0.42f,
                    "clarity_amount" to 0.38f,
                    "clarity_low_delay_ms" to 1.5f,
                    "sub_bass_enabled" to 1f,
                    "sub_bass_mix" to 0.28f,
                    "spatial_enabled" to 1f,
                    "spatial_width" to 1.25f,
                    "spatial_crossfeed" to 0.30f,
                    "spatial_distance" to 0.25f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 0f
                ),
                graphicEq10 = listOf(2.0f, 1.5f, 0.5f, 0f, 0f, 1.0f, 2.0f, 2.5f, 3.0f, 2.0f)
            ),
            SoundPreset(
                id = "builtin_night",
                name = "Night",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 1f,
                    "spatial_width" to 1.0f,
                    "spatial_crossfeed" to 0.35f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 1f,
                    "dynamics_amount" to 0.70f,
                    "dynamics_speed" to 0.65f,
                    "limiter_enabled" to 1f,
                    "limiter_ceiling_db" to -1.0f
                ),
                graphicEq10 = listOf(-2.0f, -1.0f, 0f, 1.0f, 1.5f, 1.0f, 0f, -1.0f, -2.0f, -3.0f)
            )
        )
    }

    val settingsFlow: Flow<AppSettings> = context.saturnDataStore.data.map { p ->
        val theme = runCatching { ThemeMode.valueOf(p[K_THEME] ?: ThemeMode.NAVY.name) }
            .getOrDefault(ThemeMode.NAVY)
        AppSettings(
            themeMode = theme,
            reduceTransparency = p[K_REDUCE_TRANSPARENCY] ?: false,
            reduceMotion = p[K_REDUCE_MOTION] ?: false,
            replayGainMode = p[K_RG_MODE] ?: 0,
            crossfadeSeconds = p[K_CROSSFADE] ?: 0f,
            gaplessEnabled = p[K_GAPLESS] ?: true,
            bitPerfectEnabled = p[K_BIT_PERFECT] ?: false,
            autoOutputPreset = p[K_AUTO_OUTPUT_PRESET] ?: true,
            defaultSleepMinutes = p[K_DEFAULT_SLEEP_MIN] ?: 30,
            onboardingDone = p[K_ONBOARDING_DONE] ?: false,
            developerMode = p[K_DEV_MODE] ?: false
        )
    }

    val userPresetsFlow: Flow<List<SoundPreset>> = context.saturnDataStore.data.map { p ->
        decodePresets(p[K_USER_PRESETS])
    }

    val activePresetIdFlow: Flow<String> = context.saturnDataStore.data.map { p ->
        p[K_ACTIVE_PRESET_ID] ?: BUILT_IN_PRESETS.first().id
    }

    val outputPresetMapFlow: Flow<Map<AudioOutputType, String>> = context.saturnDataStore.data.map { p ->
        mapOf(
            AudioOutputType.SPEAKER to (p[K_PRESET_SPEAKER] ?: "builtin_flat"),
            AudioOutputType.WIRED to (p[K_PRESET_WIRED] ?: "builtin_headphone_crystal"),
            AudioOutputType.BLUETOOTH to (p[K_PRESET_BT] ?: "builtin_bass_boost")
        )
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = settingsFlow.first()
        val next = transform(current)
        context.saturnDataStore.edit { p ->
            p[K_THEME] = next.themeMode.name
            p[K_REDUCE_TRANSPARENCY] = next.reduceTransparency
            p[K_REDUCE_MOTION] = next.reduceMotion
            p[K_RG_MODE] = next.replayGainMode.coerceIn(0, 2)
            p[K_CROSSFADE] = next.crossfadeSeconds.coerceIn(0f, 12f)
            p[K_GAPLESS] = next.gaplessEnabled
            p[K_BIT_PERFECT] = next.bitPerfectEnabled
            p[K_AUTO_OUTPUT_PRESET] = next.autoOutputPreset
            p[K_DEFAULT_SLEEP_MIN] = next.defaultSleepMinutes.coerceIn(5, 180)
            p[K_ONBOARDING_DONE] = next.onboardingDone
            p[K_DEV_MODE] = next.developerMode
        }
    }

    suspend fun setActivePresetId(id: String) {
        context.saturnDataStore.edit { p ->
            p[K_ACTIVE_PRESET_ID] = id
        }
    }

    suspend fun setPresetForOutput(output: AudioOutputType, presetId: String) {
        val key = when (output) {
            AudioOutputType.SPEAKER -> K_PRESET_SPEAKER
            AudioOutputType.WIRED -> K_PRESET_WIRED
            AudioOutputType.BLUETOOTH -> K_PRESET_BT
        }
        context.saturnDataStore.edit { p -> p[key] = presetId }
    }

    suspend fun saveUserPreset(name: String, engineJson: String, graphicEq10: List<Float>): SoundPreset {
        val trimmed = name.trim().ifEmpty { "Custom" }
        val id = "user_${System.currentTimeMillis()}"
        val params = extractParamsFromEngineJson(engineJson)
        val preset = SoundPreset(
            id = id,
            name = trimmed,
            builtIn = false,
            params = params,
            graphicEq10 = graphicEq10.take(10).let { list ->
                if (list.size == 10) list else list + List(10 - list.size) { 0f }
            },
            rawEngineJson = engineJson
        )
        val existing = userPresetsFlow.first().toMutableList()
        existing.add(preset)
        context.saturnDataStore.edit { p ->
            p[K_USER_PRESETS] = encodePresets(existing)
            p[K_ACTIVE_PRESET_ID] = id
        }
        return preset
    }

    suspend fun deleteUserPreset(id: String) {
        val filtered = userPresetsFlow.first().filterNot { it.id == id }
        context.saturnDataStore.edit { p ->
            p[K_USER_PRESETS] = encodePresets(filtered)
            if (p[K_ACTIVE_PRESET_ID] == id) {
                p[K_ACTIVE_PRESET_ID] = BUILT_IN_PRESETS.first().id
            }
        }
    }

    suspend fun saveResumeState(state: ResumeState) {
        context.saturnDataStore.edit { p ->
            val arr = JSONArray()
            state.queueUris.take(500).forEach { arr.put(it) }
            p[K_RESUME_URIS] = arr.toString()
            p[K_RESUME_INDEX] = state.currentIndex
            p[K_RESUME_POS_MS] = state.positionMs
        }
    }

    suspend fun loadResumeState(): ResumeState {
        val p = context.saturnDataStore.data.first()
        val raw = p[K_RESUME_URIS].orEmpty()
        val uris = mutableListOf<String>()
        if (raw.isNotBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { uris.add(it) }
                }
            }
        }
        return ResumeState(
            queueUris = uris,
            currentIndex = p[K_RESUME_INDEX] ?: 0,
            positionMs = p[K_RESUME_POS_MS] ?: 0L
        )
    }

    private fun extractParamsFromEngineJson(json: String): Map<String, Float> {
        val out = mutableMapOf<String, Float>()
        runCatching {
            val root = JSONObject(json)
            val paramsObj = root.optJSONObject("params") ?: root
            val keys = paramsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = paramsObj.optDouble(k, Double.NaN)
                if (!v.isNaN()) out[k] = v.toFloat()
            }
        }
        return out
    }

    private fun encodePresets(presets: List<SoundPreset>): String {
        val root = JSONArray()
        for (preset in presets) {
            val obj = JSONObject()
            obj.put("id", preset.id)
            obj.put("name", preset.name)
            obj.put("version", 1)
            val paramsObj = JSONObject()
            preset.params.forEach { (k, v) -> paramsObj.put(k, v.toDouble()) }
            obj.put("params", paramsObj)
            val eqArr = JSONArray()
            preset.graphicEq10.forEach { eqArr.put(it.toDouble()) }
            obj.put("eq10", eqArr)
            if (!preset.rawEngineJson.isNullOrBlank()) {
                obj.put("engineJson", preset.rawEngineJson)
            }
            root.put(obj)
        }
        return root.toString()
    }

    private fun decodePresets(raw: String?): List<SoundPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        val list = mutableListOf<SoundPreset>()
        runCatching {
            val root = JSONArray(raw)
            for (i in 0 until root.length()) {
                val obj = root.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                val name = obj.optString("name").ifBlank { "Custom" }
                val params = mutableMapOf<String, Float>()
                obj.optJSONObject("params")?.let { po ->
                    val keys = po.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = po.optDouble(k, Double.NaN)
                        if (!v.isNaN()) params[k] = v.toFloat()
                    }
                }
                val eq = mutableListOf<Float>()
                obj.optJSONArray("eq10")?.let { arr ->
                    for (j in 0 until minOf(10, arr.length())) {
                        eq.add(arr.optDouble(j, 0.0).toFloat())
                    }
                }
                while (eq.size < 10) eq.add(0f)
                val engineJson = obj.optString("engineJson").ifBlank { null }
                list.add(
                    SoundPreset(
                        id = id,
                        name = name,
                        builtIn = false,
                        params = params,
                        graphicEq10 = eq,
                        rawEngineJson = engineJson
                    )
                )
            }
        }
        return list
    }
}
