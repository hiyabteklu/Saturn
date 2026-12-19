#include "MediaCodecDecoder.h"

#ifdef __ANDROID__

#include <android/log.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaExtractor.h>
#include <media/NdkMediaFormat.h>
#include <unistd.h>

#include <algorithm>
#include <cstring>

#define SATURN_MC_TAG "SaturnMediaCodec"
#define SATURN_MC_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, SATURN_MC_TAG, __VA_ARGS__)

namespace saturn {

namespace {
// AudioFormat.ENCODING_PCM_FLOAT = 4, ENCODING_PCM_16BIT = 2
constexpr int32_t kEncodingPcm16Bit = 2;
constexpr int32_t kEncodingPcmFloat = 4;
constexpr const char* kKeyPcmEncoding = "pcm-encoding";
constexpr const char* kKeyEncoderDelay = "encoder-delay";
constexpr const char* kKeyEncoderPadding = "encoder-padding";
constexpr int64_t kDequeueTimeoutUs = 10000;
}  // namespace

MediaCodecDecoder::~MediaCodecDecoder() {
    close();
}

void MediaCodecDecoder::close() {
    if (mCodec) {
        AMediaCodec_stop(mCodec);
        AMediaCodec_delete(mCodec);
        mCodec = nullptr;
    }
    if (mExtractor) {
        AMediaExtractor_delete(mExtractor);
        mExtractor = nullptr;
    }
    if (mOwnedFd >= 0) {
        ::close(mOwnedFd);
        mOwnedFd = -1;
    }
    mPcmQueue.clear();
    mQueueReadPos = 0;
    mTrackIndex = -1;
    mInputEos = false;
    mOutputEos = false;
    mOutputIsFloat = false;
    mDiscardFrames = 0;
    mOpen = false;
    mInfo = TrackInfo{};
}

bool MediaCodecDecoder::openPath(const std::string& path) {
    close();
    mExtractor = AMediaExtractor_new();
    if (!mExtractor) return false;
    const media_status_t st = AMediaExtractor_setDataSource(mExtractor, path.c_str());
    if (st != AMEDIA_OK) {
        SATURN_MC_LOGE("setDataSource(path) failed: %d", static_cast<int>(st));
        close();
        return false;
    }
    return configureFromExtractor();
}

bool MediaCodecDecoder::openFd(int fd, int64_t offset, int64_t length, bool takeOwnership) {
    close();
    if (fd < 0) return false;

    const int useFd = takeOwnership ? fd : ::dup(fd);
    if (useFd < 0) return false;

    int64_t actualLen = length;
    if (actualLen <= 0) {
        const off_t endPos = ::lseek(useFd, 0, SEEK_END);
        if (endPos > offset) {
            actualLen = static_cast<int64_t>(endPos) - offset;
        }
        ::lseek(useFd, 0, SEEK_SET);
    }

    mExtractor = AMediaExtractor_new();
    if (!mExtractor) {
        ::close(useFd);
        return false;
    }
    const media_status_t st = AMediaExtractor_setDataSourceFd(
        mExtractor, useFd, static_cast<off64_t>(std::max<int64_t>(0, offset)),
        static_cast<off64_t>(actualLen));
    mOwnedFd = useFd;
    if (st != AMEDIA_OK) {
        SATURN_MC_LOGE("setDataSourceFd failed: %d", static_cast<int>(st));
        close();
        return false;
    }
    return configureFromExtractor();
}

bool MediaCodecDecoder::configureFromExtractor() {
    const size_t numTracks = AMediaExtractor_getTrackCount(mExtractor);
    const char* chosenMime = nullptr;
    AMediaFormat* format = nullptr;

    for (size_t i = 0; i < numTracks; ++i) {
        AMediaFormat* tf = AMediaExtractor_getTrackFormat(mExtractor, i);
        if (!tf) continue;
        const char* mime = nullptr;
        if (AMediaFormat_getString(tf, AMEDIAFORMAT_KEY_MIME, &mime) && mime &&
            std::strncmp(mime, "audio/", 6) == 0) {
            mTrackIndex = static_cast<int>(i);
            format = tf;
            chosenMime = mime;
            break;
        }
        AMediaFormat_delete(tf);
    }

    if (mTrackIndex < 0 || !format || !chosenMime) {
        if (format) AMediaFormat_delete(format);
        close();
        return false;
    }

    AMediaExtractor_selectTrack(mExtractor, static_cast<size_t>(mTrackIndex));

    int32_t sr = 48000;
    int32_t ch = 2;
    int64_t durUs = 0;
    AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_SAMPLE_RATE, &sr);
    AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &ch);
    AMediaFormat_getInt64(format, AMEDIAFORMAT_KEY_DURATION, &durUs);

    int32_t encDelay = 0;
    int32_t encPad = 0;
    AMediaFormat_getInt32(format, kKeyEncoderDelay, &encDelay);
    AMediaFormat_getInt32(format, kKeyEncoderPadding, &encPad);

    mInfo.sampleRate = sr > 0 ? sr : 48000;
    mInfo.channels = ch > 0 ? ch : 2;
    mInfo.bitsPerSample = 32;
    mInfo.durationFrames = durUs > 0 ? (durUs * mInfo.sampleRate) / 1000000LL : 0;
    mInfo.codecName = chosenMime;
    mInfo.encoderDelayFrames = std::max(0, encDelay);
    mInfo.encoderPaddingFrames = std::max(0, encPad);

    // Prefer float PCM output if the platform codec supports it.
    AMediaFormat_setInt32(format, kKeyPcmEncoding, kEncodingPcmFloat);
    mCodec = AMediaCodec_createDecoderByType(chosenMime);
    if (!mCodec) {
        AMediaFormat_delete(format);
        close();
        return false;
    }

    media_status_t st = AMediaCodec_configure(mCodec, format, nullptr, nullptr, 0);
    if (st != AMEDIA_OK) {
        // Fallback: retry without forcing float PCM encoding
        AMediaFormat_setInt32(format, kKeyPcmEncoding, kEncodingPcm16Bit);
        st = AMediaCodec_configure(mCodec, format, nullptr, nullptr, 0);
        if (st != AMEDIA_OK) {
            SATURN_MC_LOGE("AMediaCodec_configure failed: %d", static_cast<int>(st));
            AMediaFormat_delete(format);
            close();
            return false;
        }
    }
    AMediaFormat_delete(format);

    if (AMediaCodec_start(mCodec) != AMEDIA_OK) {
        SATURN_MC_LOGE("AMediaCodec_start failed");
        close();
        return false;
    }

    // Inspect initial output format once available (updated again on INFO_OUTPUT_FORMAT_CHANGED)
    AMediaFormat* outFmt = AMediaCodec_getOutputFormat(mCodec);
    if (outFmt) {
        int32_t enc = kEncodingPcm16Bit;
        if (AMediaFormat_getInt32(outFmt, kKeyPcmEncoding, &enc)) {
            mOutputIsFloat = (enc == kEncodingPcmFloat);
            mInfo.bitsPerSample = mOutputIsFloat ? 32 : 16;
        }
        int32_t outSr = mInfo.sampleRate;
        int32_t outCh = mInfo.channels;
        if (AMediaFormat_getInt32(outFmt, AMEDIAFORMAT_KEY_SAMPLE_RATE, &outSr) && outSr > 0) {
            mInfo.sampleRate = outSr;
        }
        if (AMediaFormat_getInt32(outFmt, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &outCh) && outCh > 0) {
            mInfo.channels = outCh;
        }
        AMediaFormat_delete(outFmt);
    }

    mDiscardFrames = mInfo.encoderDelayFrames;
    mOpen = true;
    return true;
}

void MediaCodecDecoder::convertAndAppend(const uint8_t* data, size_t size) {
    if (!data || size == 0 || mInfo.channels <= 0) return;

    const int ch = mInfo.channels;
    const size_t bytesPerSample = mOutputIsFloat ? sizeof(float) : sizeof(int16_t);
    const size_t frameBytes = bytesPerSample * static_cast<size_t>(ch);
    const size_t numFrames = size / frameBytes;
    if (numFrames == 0) return;

    // Compact consumed prefix before appending to keep memory bounded.
    if (mQueueReadPos > 0) {
        const size_t totalQueued = mPcmQueue.size() / 2;
        if (mQueueReadPos >= totalQueued) {
            mPcmQueue.clear();
            mQueueReadPos = 0;
        } else if (mQueueReadPos > 8192) {
            const size_t remain = totalQueued - mQueueReadPos;
            std::memmove(mPcmQueue.data(), mPcmQueue.data() + mQueueReadPos * 2,
                         remain * 2 * sizeof(float));
            mPcmQueue.resize(remain * 2);
            mQueueReadPos = 0;
        }
    }

    const size_t oldSize = mPcmQueue.size();
    mPcmQueue.resize(oldSize + numFrames * 2);
    float* dst = mPcmQueue.data() + oldSize;

    if (mOutputIsFloat) {
        const float* src = reinterpret_cast<const float*>(data);
        if (ch == 2) {
            std::memcpy(dst, src, numFrames * 2 * sizeof(float));
        } else if (ch == 1) {
            for (size_t i = 0; i < numFrames; ++i) {
                dst[2 * i] = src[i];
                dst[2 * i + 1] = src[i];
            }
        } else {
            for (size_t i = 0; i < numFrames; ++i) {
                dst[2 * i] = src[i * ch];
                dst[2 * i + 1] = src[i * ch + 1];
            }
        }
    } else {
        const int16_t* src = reinterpret_cast<const int16_t*>(data);
        constexpr float kInv = 1.0f / 32768.0f;
        if (ch == 2) {
            for (size_t i = 0; i < numFrames * 2; ++i) {
                dst[i] = static_cast<float>(src[i]) * kInv;
            }
        } else if (ch == 1) {
            for (size_t i = 0; i < numFrames; ++i) {
                const float s = static_cast<float>(src[i]) * kInv;
                dst[2 * i] = s;
                dst[2 * i + 1] = s;
            }
        } else {
            for (size_t i = 0; i < numFrames; ++i) {
                dst[2 * i] = static_cast<float>(src[i * ch]) * kInv;
                dst[2 * i + 1] = static_cast<float>(src[i * ch + 1]) * kInv;
            }
        }
    }
}

bool MediaCodecDecoder::pumpCodec() {
    if (!mCodec || !mExtractor) return false;

    // 1. Feed one input buffer if not yet at EOS.
    if (!mInputEos) {
        const ssize_t inIdx = AMediaCodec_dequeueInputBuffer(mCodec, 0);
        if (inIdx >= 0) {
            size_t bufSize = 0;
            uint8_t* buf = AMediaCodec_getInputBuffer(mCodec, static_cast<size_t>(inIdx), &bufSize);
            if (buf && bufSize > 0) {
                const ssize_t sampleSize = AMediaExtractor_readSampleData(mExtractor, buf, bufSize);
                if (sampleSize < 0) {
                    AMediaCodec_queueInputBuffer(mCodec, static_cast<size_t>(inIdx), 0, 0, 0,
                                                 AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
                    mInputEos = true;
                } else {
                    const int64_t pts = AMediaExtractor_getSampleTime(mExtractor);
                    AMediaCodec_queueInputBuffer(mCodec, static_cast<size_t>(inIdx), 0,
                                                 static_cast<size_t>(sampleSize),
                                                 static_cast<uint64_t>(std::max<int64_t>(0, pts)), 0);
                    AMediaExtractor_advance(mExtractor);
                }
            }
        }
    }

    // 2. Drain one output buffer.
    if (!mOutputEos) {
        AMediaCodecBufferInfo info{};
        const ssize_t outIdx = AMediaCodec_dequeueOutputBuffer(mCodec, &info, kDequeueTimeoutUs);
        if (outIdx >= 0) {
            if (info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) {
                mOutputEos = true;
            }
            if (info.size > 0) {
                size_t bufSize = 0;
                uint8_t* buf = AMediaCodec_getOutputBuffer(mCodec, static_cast<size_t>(outIdx), &bufSize);
                if (buf && static_cast<size_t>(info.offset + info.size) <= bufSize) {
                    convertAndAppend(buf + info.offset, static_cast<size_t>(info.size));
                }
            }
            AMediaCodec_releaseOutputBuffer(mCodec, static_cast<size_t>(outIdx), false);
            return true;
        } else if (outIdx == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED) {
            AMediaFormat* fmt = AMediaCodec_getOutputFormat(mCodec);
            if (fmt) {
                int32_t enc = kEncodingPcm16Bit;
                if (AMediaFormat_getInt32(fmt, kKeyPcmEncoding, &enc)) {
                    mOutputIsFloat = (enc == kEncodingPcmFloat);
                    mInfo.bitsPerSample = mOutputIsFloat ? 32 : 16;
                }
                int32_t outSr = mInfo.sampleRate;
                int32_t outCh = mInfo.channels;
                if (AMediaFormat_getInt32(fmt, AMEDIAFORMAT_KEY_SAMPLE_RATE, &outSr) && outSr > 0) {
                    mInfo.sampleRate = outSr;
                }
                if (AMediaFormat_getInt32(fmt, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &outCh) && outCh > 0) {
                    mInfo.channels = outCh;
                }
                AMediaFormat_delete(fmt);
            }
            return true;
        } else if (outIdx == AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED) {
            return true;
        }
    }

    return false;
}

int MediaCodecDecoder::read(float* outStereo, int maxFrames) {
    if (!mOpen || !outStereo || maxFrames <= 0) return 0;

    int written = 0;
    int emptySpins = 0;

    while (written < maxFrames) {
        const size_t totalQueued = mPcmQueue.size() / 2;
        if (mQueueReadPos < totalQueued) {
            const size_t avail = totalQueued - mQueueReadPos;
            if (mDiscardFrames > 0) {
                const size_t drop = static_cast<size_t>(std::min<int64_t>(mDiscardFrames, static_cast<int64_t>(avail)));
                mQueueReadPos += drop;
                mDiscardFrames -= static_cast<int64_t>(drop);
                continue;
            }
            const int take = static_cast<int>(std::min<size_t>(avail, static_cast<size_t>(maxFrames - written)));
            std::memcpy(outStereo + written * 2, mPcmQueue.data() + mQueueReadPos * 2,
                        static_cast<size_t>(take) * 2 * sizeof(float));
            mQueueReadPos += static_cast<size_t>(take);
            written += take;
            emptySpins = 0;
            continue;
        }

        if (mOutputEos) break;
        if (!pumpCodec()) {
            if (++emptySpins > 64) break;
        } else {
            emptySpins = 0;
        }
    }

    return written;
}

bool MediaCodecDecoder::seek(int64_t frameIndex) {
    if (!mOpen || !mExtractor || !mCodec || mInfo.sampleRate <= 0) return false;

    const int64_t targetFrame = std::max<int64_t>(0, frameIndex) + mInfo.encoderDelayFrames;
    const int64_t targetUs = (targetFrame * 1000000LL) / mInfo.sampleRate;

    AMediaCodec_flush(mCodec);
    AMediaExtractor_seekTo(mExtractor, targetUs, AMEDIAEXTRACTOR_SEEK_PREVIOUS_SYNC);
    const int64_t landedUs = AMediaExtractor_getSampleTime(mExtractor);
    const int64_t landedFrame = (landedUs >= 0) ? (landedUs * mInfo.sampleRate) / 1000000LL : 0;

    mPcmQueue.clear();
    mQueueReadPos = 0;
    mInputEos = false;
    mOutputEos = false;
    mDiscardFrames = std::max<int64_t>(0, targetFrame - landedFrame);
    return true;
}

}  // namespace saturn

#else  // Non-Android host stub

namespace saturn {
MediaCodecDecoder::~MediaCodecDecoder() { close(); }
void MediaCodecDecoder::close() { mOpen = false; mInfo = TrackInfo{}; }
bool MediaCodecDecoder::openPath(const std::string&) { return false; }
bool MediaCodecDecoder::openFd(int, int64_t, int64_t, bool) { return false; }
int MediaCodecDecoder::read(float*, int) { return 0; }
bool MediaCodecDecoder::seek(int64_t) { return false; }
}  // namespace saturn

#endif  // __ANDROID__
