#include "SignatureTables.h"

#include <algorithm>
#include <cmath>

namespace saturn {

namespace {

constexpr std::array<OutputClassProfile, static_cast<size_t>(OutputClass::Count)> kOutputProfiles = {{
    // Phone speaker: virtual-bass only (HP below ~150 Hz), Power Loud, gentle speaker-target spatial, ceiling -1.5 dBFS
    {
        OutputClass::PhoneSpeaker, "Phone Speaker", true, -1.5f, -1.0f, 4,
        {{{180.0f, -2.0f, 1.0f}, {900.0f, -1.5f, 1.4f}, {3200.0f, 2.0f, 1.1f}, {8000.0f, 1.5f, 1.0f}, {0, 0, 1}, {0, 0, 1}}},
        true, PowerMode::Loud, 75.0f,
        true, SurroundVariant::Normal, 70.0f, 55.0f, 35.0f, 40.0f,
        true, CrystalMode::Crystal, 45.0f
    },
    // Wired earphones (in-ear): full headphone Z-Surround Wide, moderate Z-Bass, medium Crystal, Power Wide Normal
    {
        OutputClass::WiredInEar, "Wired Earphones", false, -0.3f, -1.0f, 3,
        {{{90.0f, 1.0f, 0.8f}, {3000.0f, 1.0f, 1.2f}, {10000.0f, 1.5f, 0.9f}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}}},
        true, PowerMode::WideNormal, 65.0f,
        true, SurroundVariant::Wide, 52.0f, 48.0f, 68.0f, 25.0f,
        true, CrystalMode::Crystal, 42.0f
    },
    // Wired headphones (over-ear): Z-Surround Normal, stronger sub bass, Crystal soft
    {
        OutputClass::WiredOverEar, "Wired Headphones", false, -0.2f, -0.5f, 2,
        {{{55.0f, 1.5f, 0.7f}, {8500.0f, 1.0f, 0.9f}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}}},
        true, PowerMode::WideBass, 60.0f,
        true, SurroundVariant::Normal, 62.0f, 38.0f, 62.0f, 20.0f,
        true, CrystalMode::Soft, 30.0f
    },
    // Wireless earbuds: extra Z-Treble (codec roll-off compensation) and milder Crystal
    {
        OutputClass::WirelessEarbuds, "Wireless Earbuds", false, -0.5f, -1.0f, 3,
        {{{80.0f, 1.0f, 0.8f}, {4500.0f, 1.2f, 1.0f}, {12000.0f, 2.5f, 0.8f}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}}},
        true, PowerMode::WideNormal, 62.0f,
        true, SurroundVariant::Wide, 50.0f, 64.0f, 64.0f, 28.0f,
        true, CrystalMode::CrystalPlus, 32.0f
    },
    // Bluetooth headphones: like over-ear + mild Crystal+
    {
        OutputClass::BluetoothHeadphones, "Bluetooth Headphones", false, -0.4f, -0.8f, 3,
        {{{65.0f, 1.2f, 0.8f}, {3200.0f, 0.8f, 1.2f}, {11000.0f, 2.0f, 0.9f}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}}},
        true, PowerMode::WideExpanded, 64.0f,
        true, SurroundVariant::Normal, 58.0f, 52.0f, 65.0f, 24.0f,
        true, CrystalMode::CrystalPlus, 38.0f
    },
    // Bluetooth speaker / car: Speaker target (no cross paths), Power Loud, virtual bass
    {
        OutputClass::BluetoothSpeaker, "BT Speaker / Car", true, -1.0f, -1.0f, 3,
        {{{120.0f, -1.5f, 0.9f}, {2600.0f, 1.5f, 1.2f}, {9000.0f, 1.5f, 1.0f}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}}},
        true, PowerMode::Loud, 70.0f,
        true, SurroundVariant::Normal, 66.0f, 50.0f, 42.0f, 35.0f,
        true, CrystalMode::Crystal, 38.0f
    },
    // USB DAC / audiophile headphones: most transparent
    {
        OutputClass::UsbDac, "USB DAC", false, -0.1f, 0.0f, 0,
        {{{0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}}},
        false, PowerMode::Normal, 25.0f,
        false, SurroundVariant::Normal, 20.0f, 20.0f, 30.0f, 0.0f,
        false, CrystalMode::Soft, 0.0f
    }
}};

constexpr std::array<PowerModeDescriptor, static_cast<size_t>(PowerMode::Count)> kPowerModes = {{
    {PowerMode::Normal,       "Normal",        40.0f, 40.0f, 25.0f, 52.0f,  0.5f,  0.5f},
    {PowerMode::WideNormal,   "Wide Normal",   50.0f, 45.0f, 30.0f, 70.0f,  1.2f,  1.0f},
    {PowerMode::WideExpanded, "Wide Expanded", 58.0f, 52.0f, 35.0f, 84.0f,  1.8f,  1.5f},
    {PowerMode::WideBass,     "Wide Bass",     62.0f, 50.0f, 45.0f, 72.0f,  0.8f,  3.2f},
    {PowerMode::Vocal,        "Vocal",         35.0f, 55.0f, 20.0f, 48.0f,  3.0f, -1.0f},
    {PowerMode::Punch,        "Punch",         48.0f, 70.0f, 38.0f, 60.0f,  1.8f,  2.4f},
    {PowerMode::Smooth,       "Smooth",        45.0f, 35.0f, 52.0f, 58.0f, -0.8f,  1.2f},
    {PowerMode::Night,        "Night",         65.0f, 88.0f, 25.0f, 46.0f,  0.5f, -2.2f},
    {PowerMode::Loud,         "Loud",          78.0f, 78.0f, 42.0f, 66.0f,  2.6f,  2.0f}
}};

constexpr std::array<CrystalModeDescriptor, static_cast<size_t>(CrystalMode::Count)> kCrystalModes = {{
    {CrystalMode::Crystal,     "Crystal",  55.0f, 58.0f, 52.0f,  0.0f, false, 45.0f},
    {CrystalMode::CrystalPlus, "Crystal+", 62.0f, 60.0f, 64.0f, 75.0f, true,  55.0f},
    {CrystalMode::Soft,        "Soft",     32.0f, 48.0f, 34.0f,  0.0f, false, 65.0f},
    {CrystalMode::Vocal,       "Vocal",    40.0f, 52.0f, 48.0f, 35.0f, true,  72.0f}
}};

constexpr std::array<ReverbModeDescriptor, static_cast<size_t>(ReverbMode::Count)> kReverbModes = {{
    {ReverbMode::Room,      "Room",      0.40f, 4200.0f,  6.0f, 0.65f, 0.75f},
    {ReverbMode::Hall,      "Hall",      1.80f, 3600.0f, 18.0f, 0.78f, 1.25f},
    {ReverbMode::Stage,     "Stage",     1.10f, 4800.0f, 12.0f, 0.72f, 1.00f},
    {ReverbMode::Stadium,   "Stadium",   3.20f, 2800.0f, 32.0f, 0.85f, 1.75f},
    {ReverbMode::Plate,     "Plate",     1.40f, 6500.0f,  4.0f, 0.90f, 0.90f},
    {ReverbMode::Cathedral, "Cathedral", 4.50f, 2400.0f, 40.0f, 0.88f, 2.00f}
}};

constexpr std::array<SpatialPresetDescriptor, static_cast<size_t>(SpatialPreset::Count)> kSpatialPresets = {{
    {SpatialPreset::Rock,      "Rock",      62.0f, 58.0f, 64.0f, 32.0f, SurroundVariant::Normal},
    {SpatialPreset::Pop,       "Pop",       50.0f, 52.0f, 56.0f, 28.0f, SurroundVariant::Normal},
    {SpatialPreset::Vocal,     "Vocal",     24.0f, 48.0f, 40.0f, 18.0f, SurroundVariant::Narrow},
    {SpatialPreset::Dance,     "Dance",     76.0f, 60.0f, 70.0f, 42.0f, SurroundVariant::Wide},
    {SpatialPreset::Classical, "Classical", 32.0f, 36.0f, 78.0f, 10.0f, SurroundVariant::Wide},
    {SpatialPreset::Cinema,    "Cinema",    72.0f, 54.0f, 88.0f, 36.0f, SurroundVariant::Wide},
    {SpatialPreset::Night,     "Night",     30.0f, 28.0f, 42.0f, 50.0f, SurroundVariant::Narrow}
}};

// Authored 10-band curves on [60, 100, 240, 500, 1k, 1.8k, 3.4k, 5.7k, 9k, 13k] Hz
const std::vector<EqPreset10> kEqPresets10 = {
    {"Flat",            { 0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f}},
    {"Classic",         { 1.5f,  1.2f,  0.6f,  0.0f,  0.0f,  0.8f,  1.2f,  0.8f,  0.4f,  0.2f}},
    {"Pop",             { 2.0f,  1.8f,  0.5f, -0.8f, -1.0f,  0.0f,  1.2f,  2.0f,  2.5f,  2.2f}},
    {"Pop 2",           { 3.5f,  3.0f,  1.0f, -1.5f, -1.8f,  0.2f,  2.2f,  3.4f,  4.0f,  3.8f}},
    {"Rock",            { 4.0f,  3.4f,  1.2f, -1.2f, -2.0f, -0.5f,  1.8f,  3.2f,  4.0f,  3.6f}},
    {"Rock 2",          { 6.0f,  5.0f,  1.8f, -2.0f, -3.2f, -0.8f,  2.8f,  4.8f,  5.8f,  5.2f}},
    {"Jazz",            { 2.2f,  1.8f,  0.8f,  0.0f,  0.5f,  1.5f,  1.8f,  1.2f,  1.8f,  2.2f}},
    {"Jazz 2",          { 3.6f,  3.0f,  1.4f, -0.2f,  0.8f,  2.5f,  2.8f,  2.0f,  3.0f,  3.5f}},
    {"Dance",           { 5.5f,  5.0f,  2.2f, -1.2f, -1.8f, -0.8f,  1.2f,  2.8f,  4.0f,  4.2f}},
    {"Dance 2",         { 7.5f,  6.8f,  3.0f, -2.0f, -3.0f, -1.0f,  2.0f,  4.2f,  5.5f,  5.8f}},
    {"Vocal",           {-1.5f, -1.2f, -0.6f,  0.8f,  2.4f,  3.2f,  3.0f,  1.5f, -0.4f, -1.0f}},
    {"Vocal 2",         {-2.8f, -2.2f, -1.0f,  1.2f,  4.0f,  5.2f,  4.8f,  2.2f, -0.8f, -1.6f}},
    {"Bass Booster",    { 5.5f,  4.2f,  1.8f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f}},
    {"Bass Booster 2",  { 8.5f,  6.8f,  3.0f,  0.4f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f}},
    {"Bass Reducer",    {-4.8f, -3.6f, -1.5f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f}},
    {"Bass Reducer 2",  {-8.5f, -6.5f, -3.0f, -0.5f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f}},
    {"Treble Booster",  { 0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.8f,  2.0f,  3.2f,  4.4f,  5.0f}},
    {"Treble Booster 2",{ 0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  1.2f,  3.5f,  5.8f,  7.2f,  8.0f}},
    {"Treble Reducer",  { 0.0f,  0.0f,  0.0f,  0.0f,  0.0f, -0.8f, -2.0f, -3.4f, -4.5f, -5.0f}},
    {"Treble Reducer 2",{ 0.0f,  0.0f,  0.0f,  0.0f,  0.0f, -1.5f, -3.8f, -6.0f, -7.2f, -8.0f}},
    {"Vocal Booster",   {-0.8f, -0.5f,  0.0f,  1.0f,  2.8f,  3.2f,  2.6f,  0.8f,  0.0f,  0.0f}},
    {"Vocal Booster 2", {-1.5f, -1.0f,  0.0f,  1.8f,  4.6f,  5.2f,  4.2f,  1.4f,  0.0f,  0.0f}},
    {"Vocal Reducer",   { 0.4f,  0.2f,  0.0f, -1.0f, -3.0f, -3.4f, -2.8f, -0.8f,  0.2f,  0.4f}},
    {"Vocal Reducer 2", { 0.8f,  0.4f,  0.0f, -2.0f, -6.0f, -6.4f, -5.2f, -1.5f,  0.4f,  0.8f}},
    {"Headphones",      { 3.0f,  2.2f,  0.8f,  0.0f,  0.0f,  0.6f,  1.4f,  2.2f,  3.0f,  3.2f}},
    {"Headphones 2",    { 4.5f,  3.0f,  0.4f, -0.6f,  0.2f,  1.0f,  2.2f,  2.8f,  3.6f,  4.0f}},
    {"Speakers",        {-3.5f, -1.0f,  0.8f,  1.2f,  1.8f,  2.4f,  2.2f,  1.6f,  1.0f,  0.6f}},
    {"Techno",          { 6.2f,  5.4f,  2.4f, -1.6f, -2.4f, -0.6f,  1.6f,  3.6f,  4.8f,  4.4f}}
};

}  // namespace

const OutputClassProfile& getOutputClassProfile(OutputClass cls) {
    const int idx = std::clamp(static_cast<int>(cls), 0, static_cast<int>(OutputClass::Count) - 1);
    return kOutputProfiles[static_cast<size_t>(idx)];
}

const PowerModeDescriptor& getPowerModeDescriptor(PowerMode mode) {
    const int idx = std::clamp(static_cast<int>(mode), 0, static_cast<int>(PowerMode::Count) - 1);
    return kPowerModes[static_cast<size_t>(idx)];
}

const CrystalModeDescriptor& getCrystalModeDescriptor(CrystalMode mode) {
    const int idx = std::clamp(static_cast<int>(mode), 0, static_cast<int>(CrystalMode::Count) - 1);
    return kCrystalModes[static_cast<size_t>(idx)];
}

const ReverbModeDescriptor& getReverbModeDescriptor(ReverbMode mode) {
    const int idx = std::clamp(static_cast<int>(mode), 0, static_cast<int>(ReverbMode::Count) - 1);
    return kReverbModes[static_cast<size_t>(idx)];
}

const SpatialPresetDescriptor& getSpatialPresetDescriptor(SpatialPreset preset) {
    const int idx = std::clamp(static_cast<int>(preset), 0, static_cast<int>(SpatialPreset::Count) - 1);
    return kSpatialPresets[static_cast<size_t>(idx)];
}

const std::vector<EqPreset10>& getAllEqPresets10() {
    return kEqPresets10;
}

std::vector<float> resampleEqCurve(const std::array<float, 10>& gains10, const float* targetFreqs, int targetCount) {
    std::vector<float> out;
    if (!targetFreqs || targetCount <= 0) return out;
    out.resize(static_cast<size_t>(targetCount), 0.0f);

    std::array<float, 10> logCenters{};
    for (size_t i = 0; i < 10; ++i) {
        logCenters[i] = std::log10(kDefaultEq10Freqs[i]);
    }

    for (int i = 0; i < targetCount; ++i) {
        const float lf = std::log10(std::clamp(targetFreqs[i], 15.0f, 22000.0f));
        if (lf <= logCenters.front()) {
            out[static_cast<size_t>(i)] = gains10.front();
        } else if (lf >= logCenters.back()) {
            out[static_cast<size_t>(i)] = gains10.back();
        } else {
            for (size_t b = 0; b + 1 < 10; ++b) {
                if (lf >= logCenters[b] && lf <= logCenters[b + 1]) {
                    const float t = (lf - logCenters[b]) / (logCenters[b + 1] - logCenters[b]);
                    // Smoothstep interpolation keeps resampled curve musical
                    const float s = t * t * (3.0f - 2.0f * t);
                    out[static_cast<size_t>(i)] = gains10[b] + (gains10[b + 1] - gains10[b]) * s;
                    break;
                }
            }
        }
    }
    return out;
}

}  // namespace saturn
