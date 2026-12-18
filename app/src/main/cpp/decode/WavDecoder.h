#pragma once
// Pure C++ RIFF/WAVE decoder supporting 16/24/32-bit int PCM and 32/64-bit IEEE float.
// Handles WAVE_FORMAT_EXTENSIBLE, LIST/INFO tags, ID3v2 ReplayGain chunks,
// arbitrary channel counts (mono/stereo/surround ITU downmix), path and fd sources.

#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>

#include "IDecoder.h"

namespace saturn {

struct WavBufferData {
    int32_t sampleRate = 0;
    int32_t channels = 0;
    int64_t frames = 0;
    std::vector<float> interleaved;  // channels * frames
};

class WavDecoder : public IDecoder {
public:
    WavDecoder() = default;
    ~WavDecoder() override;

    bool openPath(const std::string& path) override;
    bool openFd(int fd, int64_t offset, int64_t length, bool takeOwnership) override;
    int read(float* outStereo, int maxFrames) override;
    bool seek(int64_t frameIndex) override;

    const TrackInfo& info() const override { return mInfo; }
    bool isOpen() const override { return mFile != nullptr; }
    void close() override;

    // Static helpers for loading full WAV files into memory (used by Convolver IR loader).
    static bool loadWavFile(const std::string& path, WavBufferData& out);
    static bool loadWavFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                          WavBufferData& out);

private:
    bool parseHeaders();
    bool readRawSamples(float* outInterleaved, int maxFrames, int& framesRead);
    static void downmixToStereo(const float* src, int srcCh, float* dstStereo, int frames);

    FILE* mFile = nullptr;
    int64_t mBaseOffset = 0;
    int64_t mLimitLength = -1;
    int64_t mDataOffset = 0;
    int64_t mDataSize = 0;
    int64_t mCurrentFrame = 0;

    uint16_t mAudioFormat = 0;  // 1 = PCM, 3 = IEEE float
    int32_t mBytesPerSample = 0;
    int32_t mFrameBytes = 0;
    TrackInfo mInfo;
    std::vector<uint8_t> mRawBuf;
    std::vector<float> mChBuf;
};

}  // namespace saturn
