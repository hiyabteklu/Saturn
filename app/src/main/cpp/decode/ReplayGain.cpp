#include "ReplayGain.h"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdlib>
#include <cstring>

namespace saturn {

namespace {
std::string toUpper(std::string s) {
    for (char& c : s) {
        c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
    }
    return s;
}

std::string trim(const std::string& s) {
    size_t start = 0;
    while (start < s.size() && std::isspace(static_cast<unsigned char>(s[start]))) ++start;
    size_t end = s.size();
    while (end > start && std::isspace(static_cast<unsigned char>(s[end - 1]))) --end;
    return s.substr(start, end - start);
}

uint32_t readSyncSafe(const uint8_t* p) {
    return (static_cast<uint32_t>(p[0] & 0x7F) << 21) |
           (static_cast<uint32_t>(p[1] & 0x7F) << 14) |
           (static_cast<uint32_t>(p[2] & 0x7F) << 7) |
           static_cast<uint32_t>(p[3] & 0x7F);
}

uint32_t readBe32(const uint8_t* p) {
    return (static_cast<uint32_t>(p[0]) << 24) |
           (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8) |
           static_cast<uint32_t>(p[3]);
}

std::string decodeTextBytes(const uint8_t* data, size_t len, uint8_t encoding) {
    std::string out;
    if (!data || len == 0) return out;
    if (encoding == 1 || encoding == 2) {
        // Basic UTF-16 -> ASCII extraction (sufficient for numeric RG tags & ASCII titles)
        size_t i = 0;
        bool littleEndian = (encoding == 1);
        if (len >= 2) {
            if (data[0] == 0xFF && data[1] == 0xFE) { littleEndian = true; i = 2; }
            else if (data[0] == 0xFE && data[1] == 0xFF) { littleEndian = false; i = 2; }
        }
        for (; i + 1 < len; i += 2) {
            const uint16_t ch = littleEndian
                                    ? static_cast<uint16_t>(data[i] | (data[i + 1] << 8))
                                    : static_cast<uint16_t>((data[i] << 8) | data[i + 1]);
            if (ch == 0) break;
            out.push_back(ch < 128 ? static_cast<char>(ch) : '?');
        }
    } else {
        for (size_t i = 0; i < len; ++i) {
            if (data[i] == 0) break;
            out.push_back(static_cast<char>(data[i]));
        }
    }
    return out;
}
}  // namespace

bool ReplayGain::parseDbString(const std::string& text, float& outDb) {
    const std::string s = trim(text);
    if (s.empty()) return false;
    char* end = nullptr;
    const double val = std::strtod(s.c_str(), &end);
    if (end == s.c_str() || !std::isfinite(val)) return false;
    outDb = static_cast<float>(std::clamp(val, -40.0, 40.0));
    return true;
}

bool ReplayGain::parsePeakString(const std::string& text, float& outPeak) {
    const std::string s = trim(text);
    if (s.empty()) return false;
    char* end = nullptr;
    const double val = std::strtod(s.c_str(), &end);
    if (end == s.c_str() || !std::isfinite(val) || val <= 0.0) return false;
    outPeak = static_cast<float>(std::clamp(val, 1e-6, 10.0));
    return true;
}

void ReplayGain::parseTagPair(const std::string& key, const std::string& value, TrackInfo& info) {
    const std::string k = toUpper(trim(key));
    float parsed = 0.0f;
    if (k == "REPLAYGAIN_TRACK_GAIN") {
        if (parseDbString(value, parsed)) {
            info.replayGainTrackDb = parsed;
            info.hasTrackGain = true;
        }
    } else if (k == "REPLAYGAIN_ALBUM_GAIN") {
        if (parseDbString(value, parsed)) {
            info.replayGainAlbumDb = parsed;
            info.hasAlbumGain = true;
        }
    } else if (k == "REPLAYGAIN_TRACK_PEAK") {
        if (parsePeakString(value, parsed)) {
            info.replayGainTrackPeak = parsed;
        }
    } else if (k == "REPLAYGAIN_ALBUM_PEAK") {
        if (parsePeakString(value, parsed)) {
            info.replayGainAlbumPeak = parsed;
        }
    } else if (k == "TITLE" && info.title.empty()) {
        info.title = trim(value);
    } else if (k == "ARTIST" && info.artist.empty()) {
        info.artist = trim(value);
    } else if (k == "ALBUM" && info.album.empty()) {
        info.album = trim(value);
    }
}

void ReplayGain::parseId3v2Blob(const uint8_t* data, size_t size, TrackInfo& info) {
    if (!data || size < 10) return;
    if (std::memcmp(data, "ID3", 3) != 0) return;

    const uint8_t version = data[3];
    if (version != 3 && version != 4) return;
    const uint32_t tagSize = readSyncSafe(data + 6);
    const size_t limit = std::min(size, static_cast<size_t>(tagSize) + 10);

    size_t pos = 10;
    while (pos + 10 <= limit) {
        if (data[pos] == 0) break;  // padding
        const uint32_t frameSize = (version == 4) ? readSyncSafe(data + pos + 4) : readBe32(data + pos + 4);
        if (frameSize == 0 || pos + 10 + frameSize > limit) break;

        if (std::memcmp(data + pos, "TXXX", 4) == 0 && frameSize >= 2) {
            const uint8_t* f = data + pos + 10;
            const uint8_t enc = f[0];
            const size_t bodyLen = frameSize - 1;
            const uint8_t* body = f + 1;

            // Find null terminator between description and value
            size_t sep = bodyLen;
            size_t sepLen = 1;
            if (enc == 1 || enc == 2) {
                sepLen = 2;
                for (size_t i = 0; i + 1 < bodyLen; i += 2) {
                    if (body[i] == 0 && body[i + 1] == 0) { sep = i; break; }
                }
            } else {
                for (size_t i = 0; i < bodyLen; ++i) {
                    if (body[i] == 0) { sep = i; break; }
                }
            }

            if (sep < bodyLen) {
                const std::string key = decodeTextBytes(body, sep, enc);
                const size_t valOff = sep + sepLen;
                if (valOff < bodyLen) {
                    const std::string val = decodeTextBytes(body + valOff, bodyLen - valOff, enc);
                    parseTagPair(key, val, info);
                }
            }
        }
        pos += 10 + frameSize;
    }
}

float ReplayGain::computeLinearGain(const TrackInfo& info, const ReplayGainConfig& cfg) {
    if (cfg.mode == ReplayGainMode::Off) {
        return 1.0f;
    }

    bool hasTag = false;
    float gainDb = 0.0f;
    float peak = 1.0f;

    if (cfg.mode == ReplayGainMode::Album && info.hasAlbumGain) {
        hasTag = true;
        gainDb = info.replayGainAlbumDb;
        peak = info.replayGainAlbumPeak > 0.0f ? info.replayGainAlbumPeak : 1.0f;
    } else if (info.hasTrackGain) {
        hasTag = true;
        gainDb = info.replayGainTrackDb;
        peak = info.replayGainTrackPeak > 0.0f ? info.replayGainTrackPeak : 1.0f;
    } else if (info.hasAlbumGain) {
        hasTag = true;
        gainDb = info.replayGainAlbumDb;
        peak = info.replayGainAlbumPeak > 0.0f ? info.replayGainAlbumPeak : 1.0f;
    }

    const float totalDb = hasTag ? (gainDb + cfg.preampDb) : cfg.fallbackPreampDb;
    float lin = std::pow(10.0f, std::clamp(totalDb, -36.0f, 18.0f) * 0.05f);

    if (cfg.preventClipping && hasTag && peak > 1e-6f && (lin * peak) > 1.0f) {
        lin = 1.0f / peak;
    }
    return lin;
}

}  // namespace saturn
