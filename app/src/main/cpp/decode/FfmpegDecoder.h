#pragma once
// Optional FFmpeg decoder for ALAC, APE, WavPack, DSD, WMA, etc.
// Compiled only when -DSATURN_FFMPEG=ON in CMake. Default build uses MediaCodec + WavDecoder.

#include <cstdint>
#include <string>

#include "IDecoder.h"

namespace saturn {

class FfmpegDecoder : public IDecoder {
public:
    FfmpegDecoder() = default;
    ~FfmpegDecoder() override;

    static bool isAvailable();

    bool openPath(const std::string& path) override;
    bool openFd(int fd, int64_t offset, int64_t length, bool takeOwnership) override;
    int read(float* outStereo, int maxFrames) override;
    bool seek(int64_t frameIndex) override;

    const TrackInfo& info() const override { return mInfo; }
    bool isOpen() const override { return mOpen; }
    void close() override;

private:
    bool mOpen = false;
    TrackInfo mInfo;
#ifdef SATURN_FFMPEG
    void* mFormatCtx = nullptr;
    void* mCodecCtx = nullptr;
    void* mSwrCtx = nullptr;
    int mStreamIndex = -1;
#endif
};

}  // namespace saturn
