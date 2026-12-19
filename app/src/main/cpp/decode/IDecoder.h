#pragma once
// Decoder interface and metadata structure shared by WavDecoder, MediaCodecDecoder,
// and optional FfmpegDecoder. All decoders output interleaved float32 stereo.

#include <cstdint>
#include <string>

namespace saturn {

struct TrackInfo {
    int32_t sampleRate = 0;
    int32_t channels = 0;
    int32_t bitsPerSample = 0;
    int64_t durationFrames = 0;

    std::string codecName;
    std::string title;
    std::string artist;
    std::string album;
    int32_t trackNumber = 0;

    // ReplayGain tags (has* = false if absent in file).
    bool hasTrackGain = false;
    bool hasAlbumGain = false;
    float replayGainTrackDb = 0.0f;
    float replayGainAlbumDb = 0.0f;
    float replayGainTrackPeak = 1.0f;
    float replayGainAlbumPeak = 1.0f;

    // Gapless encoder trimming (LAME / iTunSMPB / Opus pre-skip).
    int32_t encoderDelayFrames = 0;
    int32_t encoderPaddingFrames = 0;

    int64_t trimmedDurationFrames() const {
        const int64_t trim = static_cast<int64_t>(encoderDelayFrames) +
                             static_cast<int64_t>(encoderPaddingFrames);
        return durationFrames > trim ? (durationFrames - trim) : durationFrames;
    }

    double durationSeconds() const {
        return sampleRate > 0 ? static_cast<double>(trimmedDurationFrames()) / sampleRate : 0.0;
    }
};

class IDecoder {
public:
    virtual ~IDecoder() = default;

    // Open a file by filesystem path. Returns true on success.
    virtual bool openPath(const std::string& path) = 0;

    // Open a file by POSIX file descriptor (decoder duplicates/owns its copy or closes dup).
    // If takeOwnership is true, the decoder closes fd in close().
    virtual bool openFd(int fd, int64_t offset, int64_t length, bool takeOwnership) = 0;

    // Decode up to maxFrames stereo float32 frames into outStereo.
    // Returns number of frames actually written (0 on EOF or error).
    virtual int read(float* outStereo, int maxFrames) = 0;

    // Seek to frame index (relative to trimmed start). Returns true on success.
    virtual bool seek(int64_t frameIndex) = 0;

    virtual const TrackInfo& info() const = 0;
    virtual bool isOpen() const = 0;
    virtual bool atEof() const { return true; }
    virtual void close() = 0;
};

}  // namespace saturn
