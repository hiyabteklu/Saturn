#pragma once
// Single-source-of-truth parameter store backed by std::atomic<float>.
// X-macro defines ParamId enum, JSON preset key name, default, min, max.
// UI/JNI writes atomically; audio thread reads once per block and smooths per sample.

#include <array>
#include <atomic>
#include <cstddef>
#include <string>

namespace saturn {

// X(EnumName, "json_key", defaultVal, minVal, maxVal)
#define SATURN_PARAM_LIST(X)                                        \
    X(EnhancementEnabled, "enhancement_enabled", 1.0f, 0.0f, 1.0f)  \
    X(BitPerfectMode,     "bit_perfect_mode",    0.0f, 0.0f, 1.0f)  \
    X(OutputGain,         "output_gain",         1.0f, 0.0f, 1.0f)  \
    X(ReplayGainMode,     "replay_gain_mode",    0.0f, 0.0f, 2.0f)  \
    X(ReplayGainPreampDb, "rg_preamp_db",        0.0f, -12.0f, 12.0f)\
    X(ReplayGainFallbackDb,"rg_fallback_db",     0.0f, -12.0f, 12.0f)\
    X(ReplayGainPreventClip,"rg_prevent_clip",   1.0f, 0.0f, 1.0f)  \
    X(CrossfadeSeconds,   "crossfade_seconds",   0.0f, 0.0f, 12.0f) \
    X(PlaybackSpeed,      "playback_speed",      1.0f, 0.5f, 2.0f)  \
    X(ClarityEnabled,     "clarity_enabled",     0.0f, 0.0f, 1.0f)  \
    X(ClarityProcess,     "clarity_process",     0.35f, 0.0f, 1.0f) \
    X(ClarityAmount,      "clarity_amount",      0.30f, 0.0f, 1.0f) \
    X(ClarityLowDelayMs,  "clarity_low_delay_ms",1.5f, 0.0f, 2.5f)  \
    X(SubBassEnabled,     "sub_bass_enabled",    0.0f, 0.0f, 1.0f)  \
    X(SubBassMix,         "sub_bass_mix",        0.30f, 0.0f, 1.0f) \
    X(SubBassInputHz,     "sub_bass_input_hz",   90.0f, 40.0f, 150.0f)\
    X(SubBassOutputHz,    "sub_bass_output_hz",  55.0f, 25.0f, 70.0f) \
    X(SpatialEnabled,     "spatial_enabled",     0.0f, 0.0f, 1.0f)  \
    X(SpatialWidth,       "spatial_width",       1.0f, 0.0f, 2.0f)  \
    X(SpatialCrossfeed,   "spatial_crossfeed",   0.0f, 0.0f, 1.0f)  \
    X(SpatialDistance,    "spatial_distance",    0.3f, 0.0f, 1.0f)  \
    X(EqEnabled,          "eq_enabled",          1.0f, 0.0f, 1.0f)  \
    X(EqPreampDb,         "eq_preamp_db",        0.0f, -24.0f, 12.0f)\
    X(EqAutoPreamp,       "eq_auto_preamp",      1.0f, 0.0f, 1.0f)  \
    X(EqMaxGainDb,        "eq_max_gain_db",      15.0f, 15.0f, 24.0f)\
    X(DynamicsEnabled,    "dynamics_enabled",    0.0f, 0.0f, 1.0f)  \
    X(DynamicsAmount,     "dynamics_amount",     0.35f, 0.0f, 1.0f) \
    X(DynamicsLowDb,      "dynamics_low_db",     0.0f, -6.0f, 6.0f) \
    X(DynamicsMidDb,      "dynamics_mid_db",     0.0f, -6.0f, 6.0f) \
    X(DynamicsHighDb,     "dynamics_high_db",    0.0f, -6.0f, 6.0f) \
    X(DynamicsSpeed,      "dynamics_speed",      0.5f, 0.0f, 1.0f)  \
    X(DynamicsSolo,       "dynamics_solo",       0.0f, 0.0f, 3.0f)  \
    X(ConvolverEnabled,   "convolver_enabled",   0.0f, 0.0f, 1.0f)  \
    X(ConvolverWet,       "convolver_wet",       0.25f, 0.0f, 1.0f) \
    X(ConvolverPreDelayMs,"convolver_predelay_ms",0.0f, 0.0f, 200.0f)\
    X(LimiterEnabled,     "limiter_enabled",     1.0f, 0.0f, 1.0f)  \
    X(LimiterCeilingDb,   "limiter_ceiling_db",  -1.0f, -6.0f, 0.0f)\
    X(LimiterReleaseMs,   "limiter_release_ms",  120.0f, 50.0f, 300.0f)\
    X(OutputClass,        "output_class",        1.0f, 0.0f, 6.0f)  \
    X(AbBypassSignature,  "ab_bypass_signature", 0.0f, 0.0f, 1.0f)  \
    X(AbLoudnessMatch,    "ab_loudness_match",   0.0f, 0.0f, 1.0f)  \
    X(PowerEnabled,       "power_enabled",       0.0f, 0.0f, 1.0f)  \
    X(PowerMode,          "power_mode",          1.0f, 0.0f, 8.0f)  \
    X(PowerAmount,        "power_amount",        65.0f, 0.0f, 100.0f)\
    X(PowerContour,       "power_contour",       50.0f, 0.0f, 100.0f)\
    X(PowerDynamics,      "power_dynamics",      45.0f, 0.0f, 100.0f)\
    X(PowerWarmth,        "power_warmth",        30.0f, 0.0f, 100.0f)\
    X(PowerWidth,         "power_width",         70.0f, 0.0f, 100.0f)\
    X(PowerPresenceDb,    "power_presence_db",   1.2f, -6.0f, 6.0f) \
    X(PowerBassDb,        "power_bass_db",       1.0f, -6.0f, 6.0f) \
    X(SpatialSuiteEnabled,"spatial_suite_enabled",0.0f, 0.0f, 1.0f) \
    X(SurroundVariant,    "surround_variant",    1.0f, 0.0f, 2.0f)  \
    X(SurroundDistance,   "surround_distance",   50.0f, 0.0f, 100.0f)\
    X(SurroundRoom,       "surround_room",       50.0f, 0.0f, 100.0f)\
    X(ZBass,              "z_bass",              50.0f, 0.0f, 100.0f)\
    X(ZBassCutoffHz,      "z_bass_cutoff_hz",    95.0f, 40.0f, 150.0f)\
    X(ZBassHarmBal,       "z_bass_harm_bal",     70.0f, 0.0f, 100.0f)\
    X(ZTreble,            "z_treble",            45.0f, 0.0f, 100.0f)\
    X(ZTrebleGuard,       "z_treble_guard",      55.0f, 0.0f, 100.0f)\
    X(ZSurround,          "z_surround",          60.0f, 0.0f, 100.0f)\
    X(ZBoost,             "z_boost",             20.0f, 0.0f, 100.0f)\
    X(CrystalEnabled,     "crystal_enabled",     0.0f, 0.0f, 1.0f)  \
    X(CrystalMode,        "crystal_mode",        0.0f, 0.0f, 3.0f)  \
    X(CrystalAmount,      "crystal_amount",      42.0f, 0.0f, 100.0f)\
    X(CrystalAttack,      "crystal_attack",      55.0f, 0.0f, 100.0f)\
    X(CrystalSustain,     "crystal_sustain",     58.0f, 0.0f, 100.0f)\
    X(CrystalAir,         "crystal_air",         52.0f, 0.0f, 100.0f)\
    X(CrystalExtension,   "crystal_extension",   0.0f, 0.0f, 100.0f)\
    X(CrystalDeharsh,     "crystal_deharsh",     45.0f, 0.0f, 100.0f)\
    X(ReverbEnabled,      "reverb_enabled",      0.0f, 0.0f, 1.0f)  \
    X(ReverbMode,         "reverb_mode",         0.0f, 0.0f, 5.0f)  \
    X(ReverbLevel,        "reverb_level",        25.0f, 0.0f, 100.0f)\
    X(ReverbDepth,        "reverb_depth",        50.0f, 0.0f, 100.0f)\
    X(AgcEnabled,         "agc_enabled",         0.0f, 0.0f, 1.0f)  \
    X(AgcDepth,           "agc_depth",           60.0f, 0.0f, 100.0f)\
    X(Balance,            "balance",             0.0f, -100.0f, 100.0f)\
    X(MonoOutput,         "mono_output",         0.0f, 0.0f, 1.0f)

enum class ParamId : int {
#define SATURN_ENUM(name, key, def, minv, maxv) name,
    SATURN_PARAM_LIST(SATURN_ENUM)
#undef SATURN_ENUM
    Count
};

struct ParamMeta {
    ParamId id;
    const char* key;
    float defaultVal;
    float minVal;
    float maxVal;
};

class ParamStore {
public:
    static constexpr int kCount = static_cast<int>(ParamId::Count);

    ParamStore();

    void resetToDefaults();

    void set(ParamId id, float value);
    void setByIndex(int index, float value);

    float get(ParamId id) const;
    float getByIndex(int index) const;
    bool getBool(ParamId id) const { return get(id) >= 0.5f; }

    static const ParamMeta& meta(ParamId id);
    static const ParamMeta& metaByIndex(int index);
    static int findByKey(const std::string& key);

    // Serialize/parse version-1 JSON preset format: { "version":1, "params": { "<key>": value } }
    std::string exportJson() const;
    bool importJson(const std::string& json);

private:
    std::array<std::atomic<float>, kCount> mValues;
};

}  // namespace saturn
