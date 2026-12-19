#pragma once
// Android NDK AMediaExtractor + AMediaCodec audio decoder (MP3, AAC/M4A, FLAC, OGG, OPUS, WAV).
// Outputs float32 PCM when supported by device codec, else int16 converted to float32.

#include <cstdint>
#include <string>
#include <vector>

#include "IDecoder.h"

#ifdef __ANDROID__
struct AMediaExtractor;
struct AMediaCodec;
#endif

namespace saturn {

class MediaCodecDecoder : public IDecoder {
public:
    MediaCodecDecoder() = default;
    ~MediaCodecDecoder() override;

    bool openPath(const std::string& path) override;
    bool openFd(int fd, int64_t offset, int64_t length, bool takeOwnership) override;
    int read(float* outStereo, int maxFrames) override;
    bool seek(int64_t frameIndex) override;

    const TrackInfo& info() const override { return mInfo; }
    bool isOpen() const override { return mOpen; }
    bool atEof() const override {
#ifdef __ANDROID__
        return mOutputEos;
#else
        return true;
#endif
    }
    void close() override;

private:
#ifdef __ANDROID__
    bool configureFromExtractor();
    bool pumpCodec();
    void convertAndAppend(const uint8_t* data, size_t size);

    AMediaExtractor* mExtractor = nullptr;
    AMediaCodec* mCodec = nullptr;
    int mTrackIndex = -1;
    bool mInputEos = false;
    bool mOutputEos = false;
    bool mOutputIsFloat = false;
    int32_t mOwnedFd = -1;
    int64_t mDiscardFrames = 0;

    std::vector<float> mPcmQueue;  // interleaved stereo floats
    size_t mQueueReadPos = 0;      // in frames
#endif
    bool mOpen = false;
    TrackInfo mInfo;
};

}  // namespace saturn
