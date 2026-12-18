#pragma once
// ReplayGain tag parsing (ID3 TXXX / Vorbis comments / MP4 text) and linear gain computation.

#include <cstddef>
#include <cstdint>
#include <string>

#include "IDecoder.h"

namespace saturn {

enum class ReplayGainMode : int {
    Off = 0,
    Track = 1,
    Album = 2
};

struct ReplayGainConfig {
    ReplayGainMode mode = ReplayGainMode::Off;
    float preampDb = 0.0f;          // applied when RG tags are present
    float fallbackPreampDb = 0.0f;  // applied when RG tags are absent
    bool preventClipping = true;
};

class ReplayGain {
public:
    // Parse a dB string such as "-6.42 dB", "+1.2", or "-3.5dB".
    static bool parseDbString(const std::string& text, float& outDb);

    // Parse a peak string such as "0.98412".
    static bool parsePeakString(const std::string& text, float& outPeak);

    // Scan an ID3v2 tag blob for TXXX ReplayGain frames and populate info.
    static void parseId3v2Blob(const uint8_t* data, size_t size, TrackInfo& info);

    // Scan key=value Vorbis-style comment text (case-insensitive) and populate info.
    static void parseTagPair(const std::string& key, const std::string& value, TrackInfo& info);

    // Compute final linear gain multiplier for a track under the given config.
    static float computeLinearGain(const TrackInfo& info, const ReplayGainConfig& cfg);
};

}  // namespace saturn
