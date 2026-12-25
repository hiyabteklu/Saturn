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
import com.saturn.player.data.EqSlotState
import com.saturn.player.data.OutputClass
import com.saturn.player.data.ResumeState
import com.saturn.player.data.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.log10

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
        private val K_EQ_SLOTS_JSON = stringPreferencesKey("eq_slots_json")
        private val K_ACTIVE_EQ_SLOT = intPreferencesKey("active_eq_slot")
        private val K_OUTPUT_CLASS_OVERRIDE = intPreferencesKey("output_class_override")
        private val K_EXTENDED_SETTINGS_JSON = stringPreferencesKey("extended_settings_json")
        private val K_REACTED_TRACK_IDS = stringPreferencesKey("reacted_track_ids_json")
        private val K_EFFECTS_SEEDED = booleanPreferencesKey("effects_defaults_seeded")

        val TAG_CHARSETS = listOf(
            "UTF-8", "ISO-8859-1", "Windows-1252", "Windows-1251",
            "Windows-1250", "ISO-8859-2", "Windows-1256", "ISO-8859-7",
            "Windows-1254", "Windows-874", "Windows-1258",
            "Shift_JIS", "EUC-JP", "EUC-KR", "GBK", "Big5"
        )

        val POWER_MODE_NAMES = listOf(
            "Normal", "Wide Normal", "Wide Expanded", "Wide Bass",
            "Vocal", "Punch", "Smooth", "Night", "Loud"
        )
        val SURROUND_VARIANT_NAMES = listOf("Narrow", "Normal", "Wide")
        val CRYSTAL_MODE_NAMES = listOf("Crystal", "Crystal+", "Soft", "Vocal")
        val REVERB_MODE_NAMES = listOf("Room", "Hall", "Stage", "Stadium", "Plate", "Cathedral")
        val SPATIAL_PRESET_NAMES = listOf("Rock", "Pop", "Vocal", "Dance", "Classical", "Cinema", "Night")
        val EQ_LAYOUT_COUNTS = listOf(5, 10, 15, 20, 31)

        val EQ_5_FREQS = floatArrayOf(60f, 240f, 1000f, 3400f, 10000f)
        // Exact match to saturn::ParametricEq::kIsoFreqs in app/src/main/cpp/dsp/ParametricEq.h
        val EQ_10_FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        val SATURN_V_EARPHONES = listOf(5.5f, 3.5f, 0f, -3f, -6f, -6f, -1.5f, 2f, 6f, 8.5f)
        val SATURN_V_SPEAKER = listOf(0f, 0f, 2f, -1f, -2f, -1f, 0f, 2f, 3f, 2f)
        val EQ_15_FREQS = floatArrayOf(
            40f, 63f, 100f, 160f, 250f, 400f, 630f, 1000f,
            1600f, 2500f, 4000f, 6300f, 10000f, 13000f, 16000f
        )
        val EQ_20_FREQS = floatArrayOf(
            31f, 44f, 63f, 88f, 125f, 175f, 250f, 350f, 500f, 700f,
            1000f, 1400f, 2000f, 2800f, 4000f, 5600f, 8000f, 11000f, 14000f, 18000f
        )
        val EQ_31_FREQS = floatArrayOf(
            20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f,
            200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f,
            2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
        )

        fun freqsForCount(count: Int): FloatArray = when (count) {
            5 -> EQ_5_FREQS
            15 -> EQ_15_FREQS
            20 -> EQ_20_FREQS
            31 -> EQ_31_FREQS
            else -> EQ_10_FREQS
        }

        fun formatFreqLabel(hz: Float): String = when {
            hz >= 1000f -> {
                val k = hz / 1000f
                if (kotlin.math.abs(k - k.toInt()) < 0.05f) "${k.toInt()}k" else String.format(java.util.Locale.US, "%.1fk", k)
            }
            hz == 31.5f -> "31"
            else -> hz.toInt().toString()
        }

        fun resampleEqCurve(sourceFreqs: FloatArray, sourceGains: List<Float>, targetFreqs: FloatArray): List<Float> {
            if (sourceFreqs.isEmpty() || sourceGains.isEmpty()) return List(targetFreqs.size) { 0f }
            val srcLog = sourceFreqs.map { log10(it.coerceIn(15f, 22000f)) }
            return targetFreqs.map { tf ->
                val lf = log10(tf.coerceIn(15f, 22000f))
                when {
                    lf <= srcLog.first() -> sourceGains.first()
                    lf >= srcLog.last() -> sourceGains.last()
                    else -> {
                        var v = 0f
                        for (b in 0 until srcLog.lastIndex) {
                            if (lf >= srcLog[b] && lf <= srcLog[b + 1]) {
                                val t = (lf - srcLog[b]) / (srcLog[b + 1] - srcLog[b]).coerceAtLeast(1e-5f)
                                val s = t * t * (3f - 2f * t)
                                val g0 = sourceGains.getOrElse(b) { 0f }
                                val g1 = sourceGains.getOrElse(b + 1) { 0f }
                                v = g0 + (g1 - g0) * s
                                break
                            }
                        }
                        v
                    }
                }
            }
        }

        // All 28 authored EQ presets from SignatureTables.cpp / docs/EFFECT_MODES.md §1
        val EQ_PRESETS_10: List<Pair<String, List<Float>>> = listOf(
            "Flat"             to listOf( 0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f),
            "Classic"          to listOf( 1.5f,  1.2f,  0.6f,  0.0f,  0.0f,  0.8f,  1.2f,  0.8f,  0.4f,  0.2f),
            "Pop"              to listOf( 2.0f,  1.8f,  0.5f, -0.8f, -1.0f,  0.0f,  1.2f,  2.0f,  2.5f,  2.2f),
            "Pop 2"            to listOf( 3.5f,  3.0f,  1.0f, -1.5f, -1.8f,  0.2f,  2.2f,  3.4f,  4.0f,  3.8f),
            "Rock"             to listOf( 4.0f,  3.4f,  1.2f, -1.2f, -2.0f, -0.5f,  1.8f,  3.2f,  4.0f,  3.6f),
            "Rock 2"           to listOf( 6.0f,  5.0f,  1.8f, -2.0f, -3.2f, -0.8f,  2.8f,  4.8f,  5.8f,  5.2f),
            "Jazz"             to listOf( 2.2f,  1.8f,  0.8f,  0.0f,  0.5f,  1.5f,  1.8f,  1.2f,  1.8f,  2.2f),
            "Jazz 2"           to listOf( 3.6f,  3.0f,  1.4f, -0.2f,  0.8f,  2.5f,  2.8f,  2.0f,  3.0f,  3.5f),
            "Dance"            to listOf( 5.5f,  5.0f,  2.2f, -1.2f, -1.8f, -0.8f,  1.2f,  2.8f,  4.0f,  4.2f),
            "Dance 2"          to listOf( 7.5f,  6.8f,  3.0f, -2.0f, -3.0f, -1.0f,  2.0f,  4.2f,  5.5f,  5.8f),
            "Vocal"            to listOf(-1.5f, -1.2f, -0.6f,  0.8f,  2.4f,  3.2f,  3.0f,  1.5f, -0.4f, -1.0f),
            "Vocal 2"          to listOf(-2.8f, -2.2f, -1.0f,  1.2f,  4.0f,  5.2f,  4.8f,  2.2f, -0.8f, -1.6f),
            "Bass Booster"     to listOf( 5.5f,  4.2f,  1.8f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f),
            "Bass Booster 2"   to listOf( 8.5f,  6.8f,  3.0f,  0.4f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f),
            "Bass Reducer"     to listOf(-4.8f, -3.6f, -1.5f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f),
            "Bass Reducer 2"   to listOf(-8.5f, -6.5f, -3.0f, -0.5f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f),
            "Treble Booster"   to listOf( 0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.8f,  2.0f,  3.2f,  4.4f,  5.0f),
            "Treble Booster 2" to listOf( 0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  1.2f,  3.5f,  5.8f,  7.2f,  8.0f),
            "Treble Reducer"   to listOf( 0.0f,  0.0f,  0.0f,  0.0f,  0.0f, -0.8f, -2.0f, -3.4f, -4.5f, -5.0f),
            "Treble Reducer 2" to listOf( 0.0f,  0.0f,  0.0f,  0.0f,  0.0f, -1.5f, -3.8f, -6.0f, -7.2f, -8.0f),
            "Vocal Booster"    to listOf(-0.8f, -0.5f,  0.0f,  1.0f,  2.8f,  3.2f,  2.6f,  0.8f,  0.0f,  0.0f),
            "Vocal Booster 2"  to listOf(-1.5f, -1.0f,  0.0f,  1.8f,  4.6f,  5.2f,  4.2f,  1.4f,  0.0f,  0.0f),
            "Vocal Reducer"    to listOf( 0.4f,  0.2f,  0.0f, -1.0f, -3.0f, -3.4f, -2.8f, -0.8f,  0.2f,  0.4f),
            "Vocal Reducer 2"  to listOf( 0.8f,  0.4f,  0.0f, -2.0f, -6.0f, -6.4f, -5.2f, -1.5f,  0.4f,  0.8f),
            "Headphones"       to listOf( 3.0f,  2.2f,  0.8f,  0.0f,  0.0f,  0.6f,  1.4f,  2.2f,  3.0f,  3.2f),
            "Headphones 2"     to listOf( 4.5f,  3.0f,  0.4f, -0.6f,  0.2f,  1.0f,  2.2f,  2.8f,  3.6f,  4.0f),
            "Speakers"         to listOf(-3.5f, -1.0f,  0.8f,  1.2f,  1.8f,  2.4f,  2.2f,  1.6f,  1.0f,  0.6f),
            "Techno"           to listOf( 6.2f,  5.4f,  2.4f, -1.6f, -2.4f, -0.6f,  1.6f,  3.6f,  4.8f,  4.4f)
        )

        fun defaultEqSlots(): List<EqSlotState> = listOf(
            EqSlotState(bandCount = 10, x2Range = false, presetIndex = 0, gainsDb = List(10) { 0f }),
            EqSlotState(bandCount = 10, x2Range = false, presetIndex = 4, gainsDb = EQ_PRESETS_10[4].second),
            EqSlotState(bandCount = 10, x2Range = false, presetIndex = 12, gainsDb = EQ_PRESETS_10[12].second),
            EqSlotState(bandCount = 20, x2Range = false, presetIndex = 24, gainsDb = resampleEqCurve(EQ_10_FREQS, EQ_PRESETS_10[24].second, EQ_20_FREQS))
        )

        val BUILT_IN_PRESETS: List<SoundPreset> = listOf(
            SoundPreset(
                id = "builtin_saturn_v",
                name = "Saturn V",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "ab_loudness_match" to 0f,
                    "power_enabled" to 0f,
                    "crystal_enabled" to 0f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 0f,
                    "dynamics_enabled" to 0f,
                    "agc_enabled" to 0f,
                    "convolver_enabled" to 0f,
                    "spatial_suite_enabled" to 1f,
                    "z_surround" to 16f,
                    "z_bass" to 0f,
                    "z_treble" to 0f,
                    "z_boost" to 0f,
                    "reverb_enabled" to 1f,
                    "reverb_mode" to 0f,
                    "reverb_level" to 10f,
                    "reverb_depth" to 40f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "eq_preamp_db" to 0f,
                    "limiter_enabled" to 1f,
                    "limiter_ceiling_db" to -1.0f,
                    "limiter_release_ms" to 120f
                ),
                graphicEq10 = SATURN_V_EARPHONES
            ),
            SoundPreset(
                id = "builtin_flat",
                name = "Flat",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "ab_loudness_match" to 0f,
                    "power_enabled" to 0f,
                    "crystal_enabled" to 0f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 0f,
                    "spatial_suite_enabled" to 0f,
                    "reverb_enabled" to 0f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 0f,
                    "agc_enabled" to 0f,
                    "convolver_enabled" to 0f,
                    "limiter_enabled" to 1f,
                    "limiter_ceiling_db" to -1.0f
                ),
                graphicEq10 = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            ),
            SoundPreset(
                id = "builtin_vocal",
                name = "Vocal",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "ab_loudness_match" to 0f,
                    "power_enabled" to 0f,
                    "crystal_enabled" to 0f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 0f,
                    "spatial_suite_enabled" to 1f,
                    "z_surround" to 12f,
                    "z_bass" to 0f,
                    "z_treble" to 0f,
                    "z_boost" to 0f,
                    "reverb_enabled" to 0f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 0f,
                    "agc_enabled" to 0f,
                    "limiter_enabled" to 1f,
                    "limiter_ceiling_db" to -1.0f
                ),
                graphicEq10 = listOf(-1.5f, -1.0f, -0.5f, 1.0f, 2.5f, 3.5f, 3.0f, 1.5f, 0.5f, 0f)
            ),
            SoundPreset(
                id = "builtin_bass_boost",
                name = "Bass",
                builtIn = true,
                params = mapOf(
                    "enhancement_enabled" to 1f,
                    "ab_loudness_match" to 0f,
                    "power_enabled" to 0f,
                    "crystal_enabled" to 0f,
                    "clarity_enabled" to 0f,
                    "sub_bass_enabled" to 0f,
                    "spatial_enabled" to 0f,
                    "spatial_suite_enabled" to 1f,
                    "z_surround" to 16f,
                    "z_bass" to 25f,
                    "z_treble" to 0f,
                    "z_boost" to 0f,
                    "reverb_enabled" to 0f,
                    "eq_enabled" to 1f,
                    "eq_auto_preamp" to 1f,
                    "dynamics_enabled" to 0f,
                    "agc_enabled" to 0f,
                    "convolver_enabled" to 0f,
                    "limiter_enabled" to 1f,
                    "limiter_ceiling_db" to -1.0f
                ),
                graphicEq10 = listOf(6.0f, 5.0f, 2.5f, 0f, -1.5f, -1.5f, 0f, 1.5f, 2.5f, 2.0f)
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
        val ext = runCatching {
            val raw = p[K_EXTENDED_SETTINGS_JSON].orEmpty()
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }.getOrElse { JSONObject() }
        AppSettings(
            themeMode = theme,
            reduceTransparency = p[K_REDUCE_TRANSPARENCY] ?: false,
            reduceMotion = p[K_REDUCE_MOTION] ?: false,
            splashAnimationEnabled = ext.optBoolean("splash", true),
            nowPlayingBgStyle = ext.optInt("npBg", 0),
            spectrumStyle = ext.optInt("specStyle", 0),
            navBassPulseEnabled = ext.optBoolean("navPulse", true),
            fontScale = ext.optDouble("fontScale", 1.0).toFloat().coerceIn(0.85f, 1.25f),
            hapticsEnabled = ext.optBoolean("haptics", true),
            appLanguage = ext.optString("lang", "system"),
            fadeOnPauseResume = ext.optBoolean("fadePause", true),
            resumeThresholdMinutes = ext.optInt("resumeMin", 10),
            manualCrossfadeEnabled = ext.optBoolean("manualXf", false),
            crossfadeSeconds = p[K_CROSSFADE] ?: 0f,
            gaplessEnabled = p[K_GAPLESS] ?: true,
            gapSeconds = ext.optDouble("gapSec", 0.0).toFloat().coerceIn(0f, 10f),
            replayGainMode = p[K_RG_MODE] ?: 0,
            replayGainPreampDb = ext.optDouble("rgPreamp", 0.0).toFloat().coerceIn(-12f, 12f),
            pitchCorrectionEnabled = ext.optBoolean("pitchCorr", true),
            defaultFfRewSeconds = ext.optInt("ffRew", 10),
            stopAfterCurrent = ext.optBoolean("stopAfter", false),
            skipSilenceEnabled = ext.optBoolean("skipSil", false),
            defaultSleepMinutes = p[K_DEFAULT_SLEEP_MIN] ?: 30,
            openPlayerOnLaunch = ext.optBoolean("openPlayer", false),
            bitPerfectEnabled = p[K_BIT_PERFECT] ?: false,
            autoOutputPreset = p[K_AUTO_OUTPUT_PRESET] ?: false,
            nativeSampleRateEnabled = ext.optBoolean("nativeSr", true),
            dsdTargetRateHz = ext.optInt("dsdRate", 88200),
            safeStartVolume = ext.optDouble("safeVol", 0.2).toFloat().coerceIn(0.05f, 0.8f),
            tuneGuardEnabled = ext.optBoolean("tuneGuard", true),
            minTrackLengthSec = ext.optInt("minLenSec", 10),
            hideShortFiles = ext.optBoolean("hideShort", true),
            librarySortDefault = ext.optInt("libSort", 0),
            groupByAlbumArtist = ext.optBoolean("grpArtist", true),
            excludedFolders = ext.optString("exclFolders", ""),
            tagCharset = ext.optString("tagCharset", "UTF-8"),
            artFromTagEnabled = ext.optBoolean("artFromTag", true),
            lyricSourcesMode = ext.optInt("lyricSrc", 0),
            lyricFontSizeSp = ext.optInt("lyricSp", 16),
            keepScreenOnLyrics = ext.optBoolean("lyricKeepOn", false),
            autoStartHeadset = ext.optBoolean("autoHs", false),
            autoStartBluetooth = ext.optBoolean("autoBt", false),
            ignoreFirstBtPlay = ext.optBoolean("ignoreBtPlay", true),
            pauseOnUnplug = ext.optBoolean("pauseUnplug", true),
            resumeAfterCall = ext.optBoolean("resumeCall", true),
            headsetSinglePress = ext.optInt("hs1", 0),
            headsetDoublePress = ext.optInt("hs2", 1),
            headsetTriplePress = ext.optInt("hs3", 2),
            shakeGestureEnabled = ext.optBoolean("shakeOn", false),
            shakeSensitivity = ext.optDouble("shakeSens", 0.5).toFloat().coerceIn(0.1f, 1f),
            shakeAction = ext.optInt("shakeAct", 1),
            wifiTransferPort = ext.optInt("wifiPort", 8800),
            wifiTransferPin = ext.optString("wifiPin", ""),
            wifiAutoStopMin = ext.optInt("wifiStop", 10),
            playlistAutoBackupEnabled = ext.optBoolean("autoBk", true),
            playlistBackupKeepCount = ext.optInt("bkKeep", 5),
            notificationStyle = ext.optInt("notifStyle", 0),
            lockScreenControls = ext.optBoolean("lockCtrl", true),
            widgetStyle = ext.optInt("widgetStyle", 0),
            widgetOpacity = ext.optDouble("widgetAlpha", 0.92).toFloat().coerceIn(0.4f, 1f),
            bufferMultiplier = ext.optInt("bufMult", 2),
            debugLoggingEnabled = ext.optBoolean("dbgLog", false),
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
            AudioOutputType.SPEAKER to (p[K_PRESET_SPEAKER] ?: "builtin_saturn_v"),
            AudioOutputType.WIRED to (p[K_PRESET_WIRED] ?: "builtin_saturn_v"),
            AudioOutputType.BLUETOOTH to (p[K_PRESET_BT] ?: "builtin_saturn_v")
        )
    }

    val eqSlotsFlow: Flow<List<EqSlotState>> = context.saturnDataStore.data.map { p ->
        decodeEqSlots(p[K_EQ_SLOTS_JSON])
    }

    val activeEqSlotFlow: Flow<Int> = context.saturnDataStore.data.map { p ->
        (p[K_ACTIVE_EQ_SLOT] ?: 0).coerceIn(0, 3)
    }

    val outputClassOverrideFlow: Flow<Int> = context.saturnDataStore.data.map { p ->
        p[K_OUTPUT_CLASS_OVERRIDE] ?: -1 // -1 = auto
    }

    val reactedTrackIdsFlow: Flow<Set<Long>> = context.saturnDataStore.data.map { p ->
        val raw = p[K_REACTED_TRACK_IDS].orEmpty()
        if (raw.isBlank()) return@map emptySet()
        runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) add(arr.optLong(i))
            }
        }.getOrDefault(emptySet())
    }

    val effectsDefaultsSeededFlow: Flow<Boolean> = context.saturnDataStore.data.map { p ->
        p[K_EFFECTS_SEEDED] ?: false
    }

    suspend fun setReactedTrackIds(ids: Set<Long>) {
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        context.saturnDataStore.edit { p ->
            p[K_REACTED_TRACK_IDS] = arr.toString()
        }
    }

    suspend fun setEffectsDefaultsSeeded(seeded: Boolean) {
        context.saturnDataStore.edit { p ->
            p[K_EFFECTS_SEEDED] = seeded
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = settingsFlow.first()
        val next = transform(current)
        val ext = JSONObject().apply {
            put("splash", next.splashAnimationEnabled)
            put("npBg", next.nowPlayingBgStyle)
            put("specStyle", next.spectrumStyle)
            put("navPulse", next.navBassPulseEnabled)
            put("fontScale", next.fontScale.toDouble())
            put("haptics", next.hapticsEnabled)
            put("lang", next.appLanguage)
            put("fadePause", next.fadeOnPauseResume)
            put("resumeMin", next.resumeThresholdMinutes)
            put("manualXf", next.manualCrossfadeEnabled)
            put("gapSec", next.gapSeconds.toDouble())
            put("rgPreamp", next.replayGainPreampDb.toDouble())
            put("pitchCorr", next.pitchCorrectionEnabled)
            put("ffRew", next.defaultFfRewSeconds)
            put("stopAfter", next.stopAfterCurrent)
            put("skipSil", next.skipSilenceEnabled)
            put("openPlayer", next.openPlayerOnLaunch)
            put("nativeSr", next.nativeSampleRateEnabled)
            put("dsdRate", next.dsdTargetRateHz)
            put("safeVol", next.safeStartVolume.toDouble())
            put("tuneGuard", next.tuneGuardEnabled)
            put("minLenSec", next.minTrackLengthSec)
            put("hideShort", next.hideShortFiles)
            put("libSort", next.librarySortDefault)
            put("grpArtist", next.groupByAlbumArtist)
            put("exclFolders", next.excludedFolders)
            put("tagCharset", next.tagCharset)
            put("artFromTag", next.artFromTagEnabled)
            put("lyricSrc", next.lyricSourcesMode)
            put("lyricSp", next.lyricFontSizeSp)
            put("lyricKeepOn", next.keepScreenOnLyrics)
            put("autoHs", next.autoStartHeadset)
            put("autoBt", next.autoStartBluetooth)
            put("ignoreBtPlay", next.ignoreFirstBtPlay)
            put("pauseUnplug", next.pauseOnUnplug)
            put("resumeCall", next.resumeAfterCall)
            put("hs1", next.headsetSinglePress)
            put("hs2", next.headsetDoublePress)
            put("hs3", next.headsetTriplePress)
            put("shakeOn", next.shakeGestureEnabled)
            put("shakeSens", next.shakeSensitivity.toDouble())
            put("shakeAct", next.shakeAction)
            put("wifiPort", next.wifiTransferPort)
            put("wifiPin", next.wifiTransferPin)
            put("wifiStop", next.wifiAutoStopMin)
            put("autoBk", next.playlistAutoBackupEnabled)
            put("bkKeep", next.playlistBackupKeepCount)
            put("notifStyle", next.notificationStyle)
            put("lockCtrl", next.lockScreenControls)
            put("widgetStyle", next.widgetStyle)
            put("widgetAlpha", next.widgetOpacity.toDouble())
            put("bufMult", next.bufferMultiplier)
            put("dbgLog", next.debugLoggingEnabled)
        }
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
            p[K_EXTENDED_SETTINGS_JSON] = ext.toString()
        }
    }

    suspend fun resetAllSettingsKeepLibrary() {
        val current = settingsFlow.first()
        updateSettings { AppSettings(onboardingDone = current.onboardingDone) }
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

    suspend fun saveEqSlots(activeSlot: Int, slots: List<EqSlotState>) {
        context.saturnDataStore.edit { p ->
            p[K_ACTIVE_EQ_SLOT] = activeSlot.coerceIn(0, 3)
            val arr = JSONArray()
            slots.take(4).forEach { s ->
                val obj = JSONObject()
                obj.put("bandCount", s.bandCount)
                obj.put("x2", s.x2Range)
                obj.put("preset", s.presetIndex)
                val gArr = JSONArray()
                s.gainsDb.forEach { gArr.put(it.toDouble()) }
                obj.put("gains", gArr)
                arr.put(obj)
            }
            p[K_EQ_SLOTS_JSON] = arr.toString()
        }
    }

    suspend fun setOutputClassOverride(outputClass: OutputClass?) {
        context.saturnDataStore.edit { p ->
            p[K_OUTPUT_CLASS_OVERRIDE] = outputClass?.id ?: -1
        }
    }

    private fun decodeEqSlots(raw: String?): List<EqSlotState> {
        if (raw.isNullOrBlank()) return defaultEqSlots()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<EqSlotState>()
            for (i in 0 until minOf(4, arr.length())) {
                val obj = arr.optJSONObject(i) ?: continue
                val bc = obj.optInt("bandCount", 10).let { if (it in EQ_LAYOUT_COUNTS) it else 10 }
                val x2 = obj.optBoolean("x2", false)
                val pr = obj.optInt("preset", 0)
                val gList = mutableListOf<Float>()
                obj.optJSONArray("gains")?.let { ga ->
                    for (j in 0 until minOf(bc, ga.length())) gList.add(ga.optDouble(j, 0.0).toFloat())
                }
                while (gList.size < bc) gList.add(0f)
                out.add(EqSlotState(bandCount = bc, x2Range = x2, presetIndex = pr, gainsDb = gList))
            }
            if (out.size == 4) out else defaultEqSlots()
        }.getOrElse { defaultEqSlots() }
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
                val id = obj.optString("id")
                if (id.isBlank()) continue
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
