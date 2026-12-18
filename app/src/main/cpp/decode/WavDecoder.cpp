#include "WavDecoder.h"

#include <algorithm>
#include <cstring>
#include <unistd.h>

#include "ReplayGain.h"

namespace saturn {

namespace {
uint16_t readLe16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0] | (static_cast<uint16_t>(p[1]) << 8));
}

uint32_t readLe32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

int32_t readLe24Signed(const uint8_t* p) {
    int32_t v = static_cast<int32_t>(p[0]) |
                (static_cast<int32_t>(p[1]) << 8) |
                (static_cast<int32_t>(p[2]) << 16);
    if (v & 0x00800000) v |= static_cast<int32_t>(0xFF000000);
    return v;
}

bool fseek64(FILE* f, int64_t off, int whence) {
#if defined(_WIN32)
    return _fseeki64(f, off, whence) == 0;
#else
    return fseeko(f, static_cast<off_t>(off), whence) == 0;
#endif
}

int64_t ftell64(FILE* f) {
#if defined(_WIN32)
    return _ftelli64(f);
#else
    return static_cast<int64_t>(ftello(f));
#endif
}
}  // namespace

WavDecoder::~WavDecoder() {
    close();
}

void WavDecoder::close() {
    if (mFile) {
        std::fclose(mFile);
        mFile = nullptr;
    }
    mBaseOffset = 0;
    mLimitLength = -1;
    mDataOffset = 0;
    mDataSize = 0;
    mCurrentFrame = 0;
    mAudioFormat = 0;
    mBytesPerSample = 0;
    mFrameBytes = 0;
    mInfo = TrackInfo{};
}

bool WavDecoder::openPath(const std::string& path) {
    close();
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    mFile = f;
    mBaseOffset = 0;
    mLimitLength = -1;
    if (!parseHeaders()) {
        close();
        return false;
    }
    return true;
}

bool WavDecoder::openFd(int fd, int64_t offset, int64_t length, bool takeOwnership) {
    close();
    if (fd < 0) return false;
    const int useFd = takeOwnership ? fd : ::dup(fd);
    if (useFd < 0) return false;

    FILE* f = ::fdopen(useFd, "rb");
    if (!f) {
        ::close(useFd);
        return false;
    }
    mFile = f;
    mBaseOffset = std::max<int64_t>(0, offset);
    mLimitLength = length > 0 ? length : -1;
    if (!fseek64(mFile, mBaseOffset, SEEK_SET)) {
        close();
        return false;
    }
    if (!parseHeaders()) {
        close();
        return false;
    }
    return true;
}

bool WavDecoder::parseHeaders() {
    if (!mFile) return false;
    if (!fseek64(mFile, mBaseOffset, SEEK_SET)) return false;

    uint8_t riff[12];
    if (std::fread(riff, 1, 12, mFile) != 12) return false;
    if (std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) {
        return false;
    }

    int64_t fileEnd = -1;
    if (mLimitLength > 0) {
        fileEnd = mBaseOffset + mLimitLength;
    } else {
        const int64_t cur = ftell64(mFile);
        fseek64(mFile, 0, SEEK_END);
        fileEnd = ftell64(mFile);
        fseek64(mFile, cur, SEEK_SET);
    }

    bool gotFmt = false;
    bool gotData = false;

    while (ftell64(mFile) + 8 <= fileEnd) {
        uint8_t chunkHdr[8];
        if (std::fread(chunkHdr, 1, 8, mFile) != 8) break;
        const uint32_t chunkSize = readLe32(chunkHdr + 4);
        const int64_t payloadPos = ftell64(mFile);
        const int64_t nextPos = payloadPos + chunkSize + (chunkSize & 1u);

        if (std::memcmp(chunkHdr, "fmt ", 4) == 0 && chunkSize >= 16) {
            std::vector<uint8_t> fmt(chunkSize);
            if (std::fread(fmt.data(), 1, chunkSize, mFile) != chunkSize) return false;
            uint16_t formatTag = readLe16(fmt.data());
            const uint16_t channels = readLe16(fmt.data() + 2);
            const uint32_t sampleRate = readLe32(fmt.data() + 4);
            const uint16_t bitsPerSample = readLe16(fmt.data() + 14);

            if (formatTag == 0xFFFE && chunkSize >= 40) {
                // WAVE_FORMAT_EXTENSIBLE: inspect SubFormat GUID first 2 bytes
                formatTag = readLe16(fmt.data() + 24);
            }
            if (formatTag != 1 && formatTag != 3) return false;
            if (channels == 0 || sampleRate == 0) return false;
            if (formatTag == 1 && bitsPerSample != 16 && bitsPerSample != 24 && bitsPerSample != 32) {
                return false;
            }
            if (formatTag == 3 && bitsPerSample != 32 && bitsPerSample != 64) {
                return false;
            }

            mAudioFormat = formatTag;
            mBytesPerSample = bitsPerSample / 8;
            mFrameBytes = mBytesPerSample * channels;
            mInfo.sampleRate = static_cast<int32_t>(sampleRate);
            mInfo.channels = static_cast<int32_t>(channels);
            mInfo.bitsPerSample = static_cast<int32_t>(bitsPerSample);
            mInfo.codecName = (formatTag == 3)
                                  ? ("WAV Float" + std::to_string(bitsPerSample))
                                  : ("WAV PCM" + std::to_string(bitsPerSample));
            gotFmt = true;
        } else if (std::memcmp(chunkHdr, "data", 4) == 0) {
            mDataOffset = payloadPos;
            mDataSize = std::min<int64_t>(chunkSize, std::max<int64_t>(0, fileEnd - payloadPos));
            gotData = true;
        } else if ((std::memcmp(chunkHdr, "id3 ", 4) == 0 || std::memcmp(chunkHdr, "ID3 ", 4) == 0) &&
                   chunkSize >= 10 && chunkSize <= 4 * 1024 * 1024) {
            std::vector<uint8_t> id3(chunkSize);
            if (std::fread(id3.data(), 1, chunkSize, mFile) == chunkSize) {
                ReplayGain::parseId3v2Blob(id3.data(), id3.size(), mInfo);
            }
        } else if (std::memcmp(chunkHdr, "LIST", 4) == 0 && chunkSize >= 4 && chunkSize <= 256 * 1024) {
            std::vector<uint8_t> list(chunkSize);
            if (std::fread(list.data(), 1, chunkSize, mFile) == chunkSize &&
                std::memcmp(list.data(), "INFO", 4) == 0) {
                size_t p = 4;
                while (p + 8 <= list.size()) {
                    const uint32_t sz = readLe32(list.data() + p + 4);
                    if (p + 8 + sz > list.size()) break;
                    std::string val(reinterpret_cast<const char*>(list.data() + p + 8), sz);
                    while (!val.empty() && val.back() == '\0') val.pop_back();
                    if (std::memcmp(list.data() + p, "INAM", 4) == 0) mInfo.title = val;
                    else if (std::memcmp(list.data() + p, "IART", 4) == 0) mInfo.artist = val;
                    else if (std::memcmp(list.data() + p, "IPRD", 4) == 0) mInfo.album = val;
                    p += 8 + sz + (sz & 1u);
                }
            }
        }

        if (nextPos > fileEnd) break;
        if (!fseek64(mFile, nextPos, SEEK_SET)) break;
    }

    if (!gotFmt || !gotData || mFrameBytes <= 0) return false;
    mInfo.durationFrames = mDataSize / mFrameBytes;
    mCurrentFrame = 0;
    return fseek64(mFile, mDataOffset, SEEK_SET);
}

bool WavDecoder::readRawSamples(float* outInterleaved, int maxFrames, int& framesRead) {
    framesRead = 0;
    if (!mFile || !outInterleaved || maxFrames <= 0) return false;
    const int64_t remaining = mInfo.durationFrames - mCurrentFrame;
    if (remaining <= 0) return true;

    const int toRead = static_cast<int>(std::min<int64_t>(maxFrames, remaining));
    const size_t needBytes = static_cast<size_t>(toRead) * static_cast<size_t>(mFrameBytes);
    if (mRawBuf.size() < needBytes) mRawBuf.resize(needBytes);

    const size_t gotBytes = std::fread(mRawBuf.data(), 1, needBytes, mFile);
    const int gotFrames = static_cast<int>(gotBytes / static_cast<size_t>(mFrameBytes));
    const int totalSamples = gotFrames * mInfo.channels;

    const uint8_t* p = mRawBuf.data();
    if (mAudioFormat == 1) {
        if (mBytesPerSample == 2) {
            constexpr float kInv = 1.0f / 32768.0f;
            for (int i = 0; i < totalSamples; ++i) {
                const int16_t s = static_cast<int16_t>(readLe16(p + i * 2));
                outInterleaved[i] = static_cast<float>(s) * kInv;
            }
        } else if (mBytesPerSample == 3) {
            constexpr float kInv = 1.0f / 8388608.0f;
            for (int i = 0; i < totalSamples; ++i) {
                outInterleaved[i] = static_cast<float>(readLe24Signed(p + i * 3)) * kInv;
            }
        } else if (mBytesPerSample == 4) {
            constexpr double kInv = 1.0 / 2147483648.0;
            for (int i = 0; i < totalSamples; ++i) {
                const int32_t s = static_cast<int32_t>(readLe32(p + i * 4));
                outInterleaved[i] = static_cast<float>(static_cast<double>(s) * kInv);
            }
        }
    } else if (mAudioFormat == 3) {
        if (mBytesPerSample == 4) {
            std::memcpy(outInterleaved, p, static_cast<size_t>(totalSamples) * sizeof(float));
        } else if (mBytesPerSample == 8) {
            for (int i = 0; i < totalSamples; ++i) {
                double d = 0.0;
                std::memcpy(&d, p + i * 8, sizeof(double));
                outInterleaved[i] = static_cast<float>(d);
            }
        }
    }

    mCurrentFrame += gotFrames;
    framesRead = gotFrames;
    return true;
}

void WavDecoder::downmixToStereo(const float* src, int srcCh, float* dstStereo, int frames) {
    if (srcCh == 2) {
        std::memcpy(dstStereo, src, static_cast<size_t>(frames) * 2 * sizeof(float));
    } else if (srcCh == 1) {
        for (int i = 0; i < frames; ++i) {
            dstStereo[2 * i] = src[i];
            dstStereo[2 * i + 1] = src[i];
        }
    } else if (srcCh >= 3) {
        // Basic ITU-style fold-down: L + 0.707*C + 0.707*Ls, R + 0.707*C + 0.707*Rs
        constexpr float kSq = 0.70710678f;
        for (int i = 0; i < frames; ++i) {
            const float* f = src + i * srcCh;
            float l = f[0];
            float r = f[1];
            if (srcCh >= 3) { l += kSq * f[2]; r += kSq * f[2]; }
            if (srcCh >= 6) {
                // FL, FR, FC, LFE, BL, BR
                l += kSq * f[4];
                r += kSq * f[5];
            } else if (srcCh == 4) {
                l += kSq * f[2];
                r += kSq * f[3];
            }
            dstStereo[2 * i] = l;
            dstStereo[2 * i + 1] = r;
        }
    }
}

int WavDecoder::read(float* outStereo, int maxFrames) {
    if (!isOpen() || !outStereo || maxFrames <= 0) return 0;
    if (mInfo.channels == 2) {
        int got = 0;
        readRawSamples(outStereo, maxFrames, got);
        return got;
    }

    const size_t need = static_cast<size_t>(maxFrames) * static_cast<size_t>(mInfo.channels);
    if (mChBuf.size() < need) mChBuf.resize(need);
    int got = 0;
    if (!readRawSamples(mChBuf.data(), maxFrames, got) || got <= 0) return 0;
    downmixToStereo(mChBuf.data(), mInfo.channels, outStereo, got);
    return got;
}

bool WavDecoder::seek(int64_t frameIndex) {
    if (!isOpen()) return false;
    const int64_t clamped = std::clamp<int64_t>(frameIndex, 0, mInfo.durationFrames);
    if (!fseek64(mFile, mDataOffset + clamped * mFrameBytes, SEEK_SET)) return false;
    mCurrentFrame = clamped;
    return true;
}

bool WavDecoder::loadWavFile(const std::string& path, WavBufferData& out) {
    WavDecoder dec;
    if (!dec.openPath(path)) return false;
    out.sampleRate = dec.mInfo.sampleRate;
    out.channels = dec.mInfo.channels;
    out.frames = dec.mInfo.durationFrames;
    out.interleaved.assign(static_cast<size_t>(out.frames) * static_cast<size_t>(out.channels), 0.0f);
    int got = 0;
    if (!dec.readRawSamples(out.interleaved.data(), static_cast<int>(out.frames), got)) return false;
    out.frames = got;
    return got > 0;
}

bool WavDecoder::loadWavFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                           WavBufferData& out) {
    WavDecoder dec;
    if (!dec.openFd(fd, offset, length, takeOwnership)) return false;
    out.sampleRate = dec.mInfo.sampleRate;
    out.channels = dec.mInfo.channels;
    out.frames = dec.mInfo.durationFrames;
    out.interleaved.assign(static_cast<size_t>(out.frames) * static_cast<size_t>(out.channels), 0.0f);
    int got = 0;
    if (!dec.readRawSamples(out.interleaved.data(), static_cast<int>(out.frames), got)) return false;
    out.frames = got;
    return got > 0;
}

}  // namespace saturn
