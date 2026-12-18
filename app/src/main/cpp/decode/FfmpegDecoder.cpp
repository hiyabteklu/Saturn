#include "FfmpegDecoder.h"

namespace saturn {

FfmpegDecoder::~FfmpegDecoder() { close(); }

bool FfmpegDecoder::isAvailable() {
#ifdef SATURN_FFMPEG
    return true;
#else
    return false;
#endif
}

void FfmpegDecoder::close() {
    mOpen = false;
    mInfo = TrackInfo{};
}

bool FfmpegDecoder::openPath(const std::string& /*path*/) {
    // Enabled when prebuilt FFmpeg arm64 static libraries are linked with -DSATURN_FFMPEG=ON.
    return false;
}

bool FfmpegDecoder::openFd(int /*fd*/, int64_t /*offset*/, int64_t /*length*/, bool /*takeOwnership*/) {
    return false;
}

int FfmpegDecoder::read(float* /*outStereo*/, int /*maxFrames*/) {
    return 0;
}

bool FfmpegDecoder::seek(int64_t /*frameIndex*/) {
    return false;
}

}  // namespace saturn
