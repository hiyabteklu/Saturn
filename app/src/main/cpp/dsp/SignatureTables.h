#pragma once
// Single data-driven descriptor tables for Saturn Signature Sound & Effect Modes
// (docs/SIGNATURE_SOUND.md & docs/EFFECT_MODES.md). Drives DSP, presets, JNI, and UI.

#include <array>
#include <cstddef>
#include <string>
#include <vector>

namespace saturn {

enum class OutputClass : int {
    PhoneSpeaker = 0,
    WiredInEar = 1,
    WiredOverEar = 2,
    WirelessEarbuds = 3,
    BluetoothHeadphones = 4,
    BluetoothSpeaker = 5,
    UsbDac = 6,
    Count
};

enum class PowerMode : int {
    Normal = 0,
    WideNormal = 1,
    WideExpanded = 2,
    WideBass = 3,
    Vocal = 4,
    Punch = 5,
    Smooth = 6,
    Night = 7,
    Loud = 8,
    Count
};

enum class SurroundVariant : int {
    Narrow = 0,   // +-20 deg
    Normal = 1,   // +-30 deg
    Wide = 2,     // +-40 deg + larger room
    Count
};

enum class SurroundTarget : int {
    Headphone = 0, // full binaural cross paths + pinna + reflections
    Speaker = 1    // gentle widening only (skip cross paths to avoid comb filtering)
};

enum class CrystalMode : int {
    Crystal = 0,
    CrystalPlus = 1,
    Soft = 2,
    Vocal = 3,
    Count
};

enum class ReverbMode : int {
    Room = 0,
    Hall = 1,
    Stage = 2,
    Stadium = 3,
    Plate = 4,
    Cathedral = 5,
    Count
};

enum class SpatialPreset : int {
    Rock = 0,
    Pop = 1,
    Vocal = 2,
    Dance = 3,
    Classical = 4,
    Cinema = 5,
    Night = 6,
    Count
};

struct CorrectionBand {
    float freqHz;
    float gainDb;
    float q;
};

struct OutputClassProfile {
    OutputClass id;
    const char* name;
    bool speakerTarget;       // true => skip cross paths + HP true sub-bass
    float limiterCeilingDb;
    float correctionPreampDb;
    int numCorrectionBands;
    std::array<CorrectionBand, 6> correctionBands;
    // Default signature engine settings for one-tap "Saturn Signature"
    bool powerOn;
    PowerMode powerMode;
    float powerAmount;        // 0..100
    bool spatialOn;
    SurroundVariant surroundVariant;
    float zBass;              // 0..100
    float zTreble;            // 0..100
    float zSurround;          // 0..100
    float zBoost;             // 0..100
    bool crystalOn;
    CrystalMode crystalMode;
    float crystalAmount;      // 0..100
};

struct PowerModeDescriptor {
    PowerMode id;
    const char* name;
    float contour;    // 0..100
    float dynamics;   // 0..100
    float warmth;     // 0..100 (maps to 0..30% wet)
    float width;      // 0..100 (50 = unity)
    float presenceDb; // -6..+6
    float bassDb;     // -6..+6
};

struct CrystalModeDescriptor {
    CrystalMode id;
    const char* name;
    float attack;     // 0..100
    float sustain;    // 0..100 (50 = neutral)
    float air;        // 0..100
    float extension;  // 0..100 (Plus spectral cliff extension)
    bool enableExtension;
    float deHarsh;    // 0..100
};

struct ReverbModeDescriptor {
    ReverbMode id;
    const char* name;
    float rt60Sec;
    float dampingHz;
    float preDelayMs;
    float diffusion;  // 0..1
    float sizeScale;  // 0.5..2.0
};

struct SpatialPresetDescriptor {
    SpatialPreset id;
    const char* name;
    float zBass;
    float zTreble;
    float zSurround;
    float zBoost;
    SurroundVariant variant;
};

struct EqPreset10 {
    const char* name;
    std::array<float, 10> gainsDb; // mapped onto kDefaultEq10Freqs
};

// Default 10-band centers from SIGNATURE_SOUND.md §5
inline constexpr std::array<float, 10> kDefaultEq10Freqs = {
    60.0f, 100.0f, 240.0f, 500.0f, 1000.0f,
    1800.0f, 3400.0f, 5700.0f, 9000.0f, 13000.0f
};

// 20-band centers from EFFECT_MODES.md §1
inline constexpr std::array<float, 20> kDefaultEq20Freqs = {
    31.0f, 44.0f, 63.0f, 88.0f, 125.0f, 175.0f, 250.0f, 350.0f, 500.0f, 700.0f,
    1000.0f, 1400.0f, 2000.0f, 2800.0f, 4000.0f, 5600.0f, 8000.0f, 11000.0f, 14000.0f, 18000.0f
};

inline constexpr std::array<float, 5> kDefaultEq5Freqs = {
    60.0f, 240.0f, 1000.0f, 3400.0f, 10000.0f
};

inline constexpr std::array<float, 15> kDefaultEq15Freqs = {
    40.0f, 63.0f, 100.0f, 160.0f, 250.0f, 400.0f, 630.0f, 1000.0f,
    1600.0f, 2500.0f, 4000.0f, 6300.0f, 10000.0f, 13000.0f, 16000.0f
};

inline constexpr std::array<float, 31> kDefaultEq31Freqs = {
    20.0f, 25.0f, 31.5f, 40.0f, 50.0f, 63.0f, 80.0f, 100.0f, 125.0f, 160.0f,
    200.0f, 250.0f, 315.0f, 400.0f, 500.0f, 630.0f, 800.0f, 1000.0f, 1250.0f, 1600.0f,
    2000.0f, 2500.0f, 3150.0f, 4000.0f, 5000.0f, 6300.0f, 8000.0f, 10000.0f, 12500.0f, 16000.0f, 20000.0f
};

const OutputClassProfile& getOutputClassProfile(OutputClass cls);
const PowerModeDescriptor& getPowerModeDescriptor(PowerMode mode);
const CrystalModeDescriptor& getCrystalModeDescriptor(CrystalMode mode);
const ReverbModeDescriptor& getReverbModeDescriptor(ReverbMode mode);
const SpatialPresetDescriptor& getSpatialPresetDescriptor(SpatialPreset preset);
const std::vector<EqPreset10>& getAllEqPresets10();

// Smoothly resample a 10-band curve onto any band count (5/10/15/20/31) in log-frequency space.
std::vector<float> resampleEqCurve(const std::array<float, 10>& gains10, const float* targetFreqs, int targetCount);

}  // namespace saturn
