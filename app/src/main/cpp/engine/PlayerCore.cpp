#include "PlayerCore.h"

#include <algorithm>
#include <cctype>
#include <chrono>
#include <cmath>
#include <cstring>
#include <unistd.h>

#include "../decode/MediaCodecDecoder.h"
#include "../decode/WavDecoder.h"

namespace saturn {

namespace {
std::string toLower(std::string s) {
    for (char& c : s) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return s;
}

bool endsWith(const std::string& s, const std::string& suffix) {
    return s.size() >= suffix.size() &&
           s.compare(s.size() - suffix.size(), suffix.size(), suffix) == 0;
}
}  // namespace

PlayerCore::PlayerCore()
    : mRingA(kRingFloats),
      mRingB(kRingFloats),
      mCrossfadeScratch(8192, 0.0f),
      mStretchScratch(8192, 0.0f) {
    mTimeStretch.prepare(48000.0, 2048);
    startDecoderThread();
}

PlayerCore::~PlayerCore() {
    stopDecoderThread();
}

std::unique_ptr<IDecoder> PlayerCore::createDecoderForHint(const std::string& pathOrHint) {
    const std::string lower = toLower(pathOrHint);
    if (endsWith(lower, ".wav") || endsWith(lower, ".wave") || lower == "wav") {
        return std::make_unique<WavDecoder>();
    }
#ifdef __ANDROID__
    return std::make_unique<MediaCodecDecoder>();
#else
    // On non-Android hosts, WavDecoder is our universal built-in decoder.
    return std::make_unique<WavDecoder>();
#endif
}

void PlayerCore::setOutputSampleRate(double sampleRate) {
    const double sr = sampleRate > 1.0 ? sampleRate : 48000.0;
    std::lock_guard<std::mutex> lock(mMutex);
    if (std::fabs(sr - mConfiguredRate) < 1.0) return;
    mConfiguredRate = sr;
    mOutputRate.store(sr, std::memory_order_relaxed);
    mTransport.setSampleRate(sr);
    mTimeStretch.prepare(sr, 2048);

    auto reconfigure = [&](TrackSlot& slot) {
        if (slot.decoder && slot.decoder->isOpen() && slot.info.sampleRate > 0) {
            slot.resampler.prepare(static_cast<double>(slot.info.sampleRate), sr);
            slot.totalOutFrames = static_cast<int64_t>(
                std::llround(static_cast<double>(slot.info.trimmedDurationFrames()) *
                             sr / static_cast<double>(slot.info.sampleRate)));
        }
    };
    reconfigure(mSlotA);
    reconfigure(mSlotB);
    mCurrentDurationOut.store(mSlotA.totalOutFrames, std::memory_order_relaxed);
    mNextDurationOut.store(mSlotB.totalOutFrames, std::memory_order_relaxed);
    mTransport.setDurationFrames(mSlotA.totalOutFrames);
    mCv.notify_all();
}

void PlayerCore::startDecoderThread() {
    if (mThreadRun.load()) return;
    mThreadRun.store(true);
    mThread = std::thread(&PlayerCore::decoderLoop, this);
}

void PlayerCore::stopDecoderThread() {
    mThreadRun.store(false);
    mCv.notify_all();
    if (mThread.joinable()) mThread.join();
}

bool PlayerCore::loadTrackPath(const std::string& path) {
    auto dec = createDecoderForHint(path);
    if (!dec->openPath(path)) {
        // Fallback try WavDecoder if MediaCodec failed on a WAV file
        auto wav = std::make_unique<WavDecoder>();
        if (!wav->openPath(path)) return false;
        dec = std::move(wav);
    }

    mWaitingForDecoder.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(mMutex);
    clearNextLocked();
    const double outSr = mOutputRate.load(std::memory_order_relaxed);
    mSlotA.decoder = std::move(dec);
    mSlotA.info = mSlotA.decoder->info();
    mSlotA.eof = false;
    mSlotA.emptyReads = 0;
    mSlotA.resampler.prepare(static_cast<double>(mSlotA.info.sampleRate), outSr);
    mSlotA.totalOutFrames = mSlotA.info.sampleRate > 0
                                ? static_cast<int64_t>(std::llround(
                                      static_cast<double>(mSlotA.info.trimmedDurationFrames()) *
                                      outSr / static_cast<double>(mSlotA.info.sampleRate)))
                                : 0;
    mSlotA.replayGainLin = ReplayGain::computeLinearGain(mSlotA.info, mRgConfig);
    mInfoSnapshot = mSlotA.info;

    mCurrentRgGain.store(mSlotA.replayGainLin, std::memory_order_relaxed);
    mCurrentDurationOut.store(mSlotA.totalOutFrames, std::memory_order_relaxed);
    mTransport.setDurationFrames(mSlotA.totalOutFrames);
    mTransport.setPositionFrames(0);
    mTransport.clearABLoop();
    mPendingSeekFrame.store(-1, std::memory_order_release);
    mCurrentEof.store(false, std::memory_order_release);
    mEndedFlag.store(false, std::memory_order_relaxed);
    mFlushRings.store(true, std::memory_order_release);
    mRingA.reset();
    mCv.notify_all();
    return true;
}

bool PlayerCore::loadTrackFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                             const std::string& hintExt) {
    if (fd < 0) return false;
    // Always try WavDecoder first if hint is wav (handles 24/32/float64 WAV reliably).
    // Pass takeOwnership=false so failed attempts never close fd prematurely.
    std::unique_ptr<IDecoder> dec;
    const std::string lower = toLower(hintExt);
    if (endsWith(lower, ".wav") || endsWith(lower, ".wave") || lower == "wav") {
        auto wav = std::make_unique<WavDecoder>();
        if (wav->openFd(fd, offset, length, false)) {
            dec = std::move(wav);
        }
    }
#ifdef __ANDROID__
    if (!dec) {
        auto mc = std::make_unique<MediaCodecDecoder>();
        if (mc->openFd(fd, offset, length, false)) {
            dec = std::move(mc);
        }
    }
#endif
    if (!dec) {
        auto wav = std::make_unique<WavDecoder>();
        if (wav->openFd(fd, offset, length, false)) {
            dec = std::move(wav);
        }
    }
    if (takeOwnership) {
        ::close(fd);
    }
    if (!dec) return false;

    mWaitingForDecoder.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(mMutex);
    clearNextLocked();
    const double outSr = mOutputRate.load(std::memory_order_relaxed);
    mSlotA.decoder = std::move(dec);
    mSlotA.info = mSlotA.decoder->info();
    mSlotA.eof = false;
    mSlotA.emptyReads = 0;
    mSlotA.resampler.prepare(static_cast<double>(mSlotA.info.sampleRate), outSr);
    mSlotA.totalOutFrames = mSlotA.info.sampleRate > 0
                                ? static_cast<int64_t>(std::llround(
                                      static_cast<double>(mSlotA.info.trimmedDurationFrames()) *
                                      outSr / static_cast<double>(mSlotA.info.sampleRate)))
                                : 0;
    mSlotA.replayGainLin = ReplayGain::computeLinearGain(mSlotA.info, mRgConfig);
    mInfoSnapshot = mSlotA.info;

    mCurrentRgGain.store(mSlotA.replayGainLin, std::memory_order_relaxed);
    mCurrentDurationOut.store(mSlotA.totalOutFrames, std::memory_order_relaxed);
    mTransport.setDurationFrames(mSlotA.totalOutFrames);
    mTransport.setPositionFrames(0);
    mTransport.clearABLoop();
    mPendingSeekFrame.store(-1, std::memory_order_release);
    mCurrentEof.store(false, std::memory_order_release);
    mEndedFlag.store(false, std::memory_order_relaxed);
    mFlushRings.store(true, std::memory_order_release);
    mRingA.reset();
    mCv.notify_all();
    return true;
}

bool PlayerCore::preloadNextPath(const std::string& path) {
    auto dec = createDecoderForHint(path);
    if (!dec->openPath(path)) return false;

    std::lock_guard<std::mutex> lock(mMutex);
    const double outSr = mOutputRate.load(std::memory_order_relaxed);
    mSlotB.decoder = std::move(dec);
    mSlotB.info = mSlotB.decoder->info();
    mSlotB.eof = false;
    mSlotB.resampler.prepare(static_cast<double>(mSlotB.info.sampleRate), outSr);
    mSlotB.totalOutFrames = mSlotB.info.sampleRate > 0
                                ? static_cast<int64_t>(std::llround(
                                      static_cast<double>(mSlotB.info.trimmedDurationFrames()) *
                                      outSr / static_cast<double>(mSlotB.info.sampleRate)))
                                : 0;
    mSlotB.replayGainLin = ReplayGain::computeLinearGain(mSlotB.info, mRgConfig);
    mRingB.reset();
    mNextDurationOut.store(mSlotB.totalOutFrames, std::memory_order_relaxed);
    mNextRgGain.store(mSlotB.replayGainLin, std::memory_order_relaxed);
    mNextReady.store(true, std::memory_order_release);
    mCv.notify_all();
    return true;
}

bool PlayerCore::preloadNextFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                               const std::string& hintExt) {
    if (fd < 0) return false;
    auto dec = createDecoderForHint(hintExt);
    bool opened = dec->openFd(fd, offset, length, false);
    if (!opened) {
        auto wav = std::make_unique<WavDecoder>();
        if (wav->openFd(fd, offset, length, false)) {
            dec = std::move(wav);
            opened = true;
        }
    }
    if (takeOwnership) {
        ::close(fd);
    }
    if (!opened) return false;

    std::lock_guard<std::mutex> lock(mMutex);
    const double outSr = mOutputRate.load(std::memory_order_relaxed);
    mSlotB.decoder = std::move(dec);
    mSlotB.info = mSlotB.decoder->info();
    mSlotB.eof = false;
    mSlotB.resampler.prepare(static_cast<double>(mSlotB.info.sampleRate), outSr);
    mSlotB.totalOutFrames = mSlotB.info.sampleRate > 0
                                ? static_cast<int64_t>(std::llround(
                                      static_cast<double>(mSlotB.info.trimmedDurationFrames()) *
                                      outSr / static_cast<double>(mSlotB.info.sampleRate)))
                                : 0;
    mSlotB.replayGainLin = ReplayGain::computeLinearGain(mSlotB.info, mRgConfig);
    mRingB.reset();
    mNextDurationOut.store(mSlotB.totalOutFrames, std::memory_order_relaxed);
    mNextRgGain.store(mSlotB.replayGainLin, std::memory_order_relaxed);
    mNextReady.store(true, std::memory_order_release);
    mCv.notify_all();
    return true;
}

void PlayerCore::clearNextLocked() {
    mSlotB.decoder.reset();
    mSlotB.eof = false;
    mSlotB.emptyReads = 0;
    mSlotB.totalOutFrames = 0;
    mNextDurationOut.store(0, std::memory_order_relaxed);
    mNextRgGain.store(1.0f, std::memory_order_relaxed);
    mNextReady.store(false, std::memory_order_release);
    mPromoteRequested.store(false, std::memory_order_release);
    mRingB.reset();
}

void PlayerCore::clearNextTrack() {
    std::lock_guard<std::mutex> lock(mMutex);
    clearNextLocked();
}

void PlayerCore::play() {
    if (mEndedFlag.exchange(false, std::memory_order_acq_rel)) {
        mWaitingForDecoder.store(true, std::memory_order_release);
        mPendingSeekFrame.store(0, std::memory_order_release);
        mTransport.setPositionFrames(0);
        mFlushRings.store(true, std::memory_order_release);
    }
    mTransport.setState(PlaybackState::Playing);
    mCv.notify_all();
}

void PlayerCore::pause() {
    mTransport.setState(PlaybackState::Paused);
}

void PlayerCore::stop() {
    mTransport.setState(PlaybackState::Stopped);
    seekFrames(0);
}

void PlayerCore::seekFrames(int64_t frameIndex) {
    const int64_t dur = mCurrentDurationOut.load(std::memory_order_relaxed);
    const int64_t clamped = std::clamp<int64_t>(frameIndex, 0, dur > 0 ? dur : frameIndex);
    // Gate audio rendering until decoderLoop finishes seeking & pre-rolling ring A,
    // preventing stale ring data or premature jump/crossfade to slot B.
    mWaitingForDecoder.store(true, std::memory_order_release);
    mPromoteRequested.store(false, std::memory_order_release);
    mPendingSeekFrame.store(clamped, std::memory_order_release);
    mCurrentEof.store(false, std::memory_order_release);
    mTransport.setPositionFrames(clamped);
    mFlushRings.store(true, std::memory_order_release);
    mEndedFlag.store(false, std::memory_order_relaxed);
    mCv.notify_all();
}

void PlayerCore::seekSeconds(double seconds) {
    const double sr = mOutputRate.load(std::memory_order_relaxed);
    seekFrames(static_cast<int64_t>(std::llround(std::max(0.0, seconds) * sr)));
}

void PlayerCore::setReplayGainConfig(const ReplayGainConfig& cfg) {
    std::lock_guard<std::mutex> lock(mMutex);
    mRgConfig = cfg;
    if (mSlotA.decoder) {
        mSlotA.replayGainLin = ReplayGain::computeLinearGain(mSlotA.info, mRgConfig);
        mCurrentRgGain.store(mSlotA.replayGainLin, std::memory_order_relaxed);
    }
    if (mSlotB.decoder) {
        mSlotB.replayGainLin = ReplayGain::computeLinearGain(mSlotB.info, mRgConfig);
        mNextRgGain.store(mSlotB.replayGainLin, std::memory_order_relaxed);
    }
}

TrackInfo PlayerCore::currentTrackInfo() const {
    return mInfoSnapshot;
}

float PlayerCore::ringFillRatio() const {
    const size_t cap = mRingA.capacity();
    return cap > 0 ? static_cast<float>(mRingA.available()) / static_cast<float>(cap) : 0.0f;
}

void PlayerCore::applySeekLocked(int64_t targetDeviceFrame) {
    if (!mSlotA.decoder || mSlotA.info.sampleRate <= 0) return;
    const double outSr = mOutputRate.load(std::memory_order_relaxed);
    const int64_t fileFrame = static_cast<int64_t>(
        std::llround(static_cast<double>(targetDeviceFrame) *
                     static_cast<double>(mSlotA.info.sampleRate) / outSr));
    mSlotA.decoder->seek(fileFrame);
    mSlotA.resampler.reset();
    mSlotA.eof = false;
    mSlotA.emptyReads = 0;
    mCurrentEof.store(false, std::memory_order_release);
    mRingA.reset();
}

bool PlayerCore::fillSlot(TrackSlot& slot, SpscRingBuffer<float>& ring,
                          std::vector<float>& decodeBuf, std::vector<float>& resBuf) {
    if (!slot.decoder || !slot.decoder->isOpen() || slot.eof) return false;
    const size_t freeFloats = ring.space();
    if (freeFloats < 2048) return false;

    const int maxOutFrames = static_cast<int>(std::min<size_t>(freeFloats / 2, resBuf.size() / 2));
    const int maxInFrames = static_cast<int>(std::min<size_t>(
        decodeBuf.size() / 2,
        std::max<int>(64, static_cast<int>(std::floor(maxOutFrames * slot.resampler.ratio())))));

    const int gotIn = slot.decoder->read(decodeBuf.data(), maxInFrames);
    if (gotIn <= 0) {
        if (slot.decoder->atEof() || ++slot.emptyReads > 40) {
            slot.eof = true;
            return false;
        }
        return true;
    }
    slot.emptyReads = 0;

    if (slot.resampler.isBypassed()) {
        ring.push(decodeBuf.data(), static_cast<size_t>(gotIn) * 2);
    } else {
        int inOff = 0;
        while (inOff < gotIn) {
            int consumed = 0;
            const int wrote = slot.resampler.process(
                decodeBuf.data() + inOff * 2, gotIn - inOff, consumed,
                resBuf.data(), maxOutFrames);
            if (wrote > 0) {
                ring.push(resBuf.data(), static_cast<size_t>(wrote) * 2);
            }
            if (consumed == 0 && wrote == 0) break;
            inOff += consumed;
        }
    }
    return true;
}

void PlayerCore::decoderLoop() {
    std::vector<float> decodeBuf(4096 * 2, 0.0f);
    std::vector<float> resBuf(4096 * 2, 0.0f);

    while (mThreadRun.load()) {
        bool didWork = false;
        {
            std::unique_lock<std::mutex> lock(mMutex);

            if (!mWaitingForDecoder.load(std::memory_order_acquire) &&
                mPromoteRequested.exchange(false, std::memory_order_acq_rel)) {
                mSlotA = std::move(mSlotB);
                mSlotB = TrackSlot{};
                mInfoSnapshot = mSlotA.info;
                mCurrentDurationOut.store(mSlotA.totalOutFrames, std::memory_order_relaxed);
                mCurrentRgGain.store(mSlotA.replayGainLin, std::memory_order_relaxed);
                mNextDurationOut.store(0, std::memory_order_relaxed);
                mNextReady.store(false, std::memory_order_release);
                mTransport.setDurationFrames(mSlotA.totalOutFrames);
                mTransport.notifyTrackTransition();
                didWork = true;
            }

            const int64_t seekTarget = mPendingSeekFrame.exchange(-1, std::memory_order_acq_rel);
            if (seekTarget >= 0) {
                applySeekLocked(seekTarget);
                didWork = true;
            }

            if (fillSlot(mSlotA, mRingA, decodeBuf, resBuf)) didWork = true;
            mCurrentEof.store(mSlotA.eof, std::memory_order_release);
            if (fillSlot(mSlotB, mRingB, decodeBuf, resBuf)) didWork = true;

            if (mWaitingForDecoder.load(std::memory_order_acquire) &&
                mPendingSeekFrame.load(std::memory_order_acquire) < 0 &&
                (!mSlotA.decoder || mSlotA.eof || mRingA.available() >= 1024)) {
                mWaitingForDecoder.store(false, std::memory_order_release);
            }

            if (!didWork) {
                mCv.wait_for(lock, std::chrono::milliseconds(5));
            }
        }
    }
}

int PlayerCore::renderFrames(float* outStereo, int frames) {
    if (!outStereo || frames <= 0) return 0;

    if (mTransport.state() != PlaybackState::Playing) {
        std::memset(outStereo, 0, static_cast<size_t>(frames) * 2 * sizeof(float));
        return frames;
    }

    // Flush crossfade/time-stretch state after load or seek
    if (mFlushRings.exchange(false, std::memory_order_acq_rel)) {
        mCrossfading = false;
        mCrossfadePos = 0;
        mTimeStretch.reset();
    }

    // Never output stale audio, crossfade, promote next track, or trip EOF during load/seek pre-roll.
    if (mWaitingForDecoder.load(std::memory_order_acquire)) {
        std::memset(outStereo, 0, static_cast<size_t>(frames) * 2 * sizeof(float));
        return frames;
    }

    mTimeStretch.setSpeed(mTransport.speed());
    if (mTimeStretch.isBypassed()) {
        return renderRawFrames(outStereo, frames);
    }

    // Pitch-preserving WSOLA time-stretch path (0.5x .. 2.0x)
    int written = 0;
    int guard = 0;
    while (written < frames && guard++ < 8) {
        const int pulled = mTimeStretch.pullOutput(outStereo + static_cast<size_t>(written) * 2,
                                                   frames - written);
        written += pulled;
        if (written >= frames) break;
        const int needIn = std::min(static_cast<int>(mStretchScratch.size() / 2),
                                    std::min(mTimeStretch.inputFree(), 2048));
        if (needIn <= 0) break;
        const int gotRaw = renderRawFrames(mStretchScratch.data(), needIn);
        if (gotRaw <= 0) break;
        mTimeStretch.pushInput(mStretchScratch.data(), gotRaw);
    }
    if (written < frames) {
        std::memset(outStereo + static_cast<size_t>(written) * 2, 0,
                    static_cast<size_t>(frames - written) * 2 * sizeof(float));
    }
    return frames;
}

int PlayerCore::renderRawFrames(float* outStereo, int frames) {
    if (!outStereo || frames <= 0) return 0;

    const int64_t dur = mCurrentDurationOut.load(std::memory_order_relaxed);
    const int64_t pos = mTransport.rawPositionFrames();
    const int64_t xfadeLen = mTransport.crossfadeFrames();
    const bool nextReady = mNextReady.load(std::memory_order_acquire);

    // Check A-B loop wrap before consuming
    if (mTransport.hasABLoop() && pos >= mTransport.loopB()) {
        seekFrames(mTransport.loopA());
    }

    // Trigger equal-power crossfade when nearing track end and next track is preloaded
    if (!mCrossfading && nextReady && xfadeLen > 0 && dur > xfadeLen &&
        pos >= (dur - xfadeLen)) {
        mCrossfading = true;
        mCrossfadeLen = xfadeLen;
        mCrossfadePos = std::max<int64_t>(0, pos - (dur - xfadeLen));
    }

    const size_t needFloats = static_cast<size_t>(frames) * 2;
    size_t gotA = mRingA.pop(outStereo, needFloats);

    if (mCrossfading) {
        const size_t scratchCap = mCrossfadeScratch.size();
        const size_t nFloats = std::min(needFloats, scratchCap);
        const size_t gotB = mRingB.pop(mCrossfadeScratch.data(), nFloats);
        if (gotB < nFloats) {
            std::memset(mCrossfadeScratch.data() + gotB, 0, (nFloats - gotB) * sizeof(float));
        }
        if (gotA < nFloats) {
            std::memset(outStereo + gotA, 0, (nFloats - gotA) * sizeof(float));
        }

        const int fCount = static_cast<int>(nFloats / 2);
        for (int i = 0; i < fCount; ++i) {
            const float t = static_cast<float>(mCrossfadePos) / static_cast<float>(std::max<int64_t>(1, mCrossfadeLen));
            float gA = 1.0f, gB = 0.0f;
            Transport::equalPowerGains(t, gA, gB);
            outStereo[2 * i] = outStereo[2 * i] * gA + mCrossfadeScratch[2 * i] * gB;
            outStereo[2 * i + 1] = outStereo[2 * i + 1] * gA + mCrossfadeScratch[2 * i + 1] * gB;
            if (++mCrossfadePos >= mCrossfadeLen) {
                // Promote next track cleanly (drain remaining B into A on next call)
                mCrossfading = false;
                mTransport.setPositionFrames(i + 1);
                mPromoteRequested.store(true, std::memory_order_release);
                break;
            }
        }
        mTransport.advanceFrames(fCount);
        return fCount;
    }

    // Gapless end-of-track switch when ring A empties AT real track end (never mid-song/seek).
    if (gotA < needFloats) {
        const bool atTrackEnd = mCurrentEof.load(std::memory_order_acquire) ||
                                (dur > 0 && pos >= dur - frames);
        if (atTrackEnd && nextReady && mRingB.available() > 0) {
            const size_t rem = needFloats - gotA;
            const size_t gotB = mRingB.pop(outStereo + gotA, rem);
            if (gotB < rem) {
                std::memset(outStereo + gotA + gotB, 0, (rem - gotB) * sizeof(float));
            }
            mTransport.setPositionFrames(static_cast<int64_t>(gotB / 2));
            mCurrentEof.store(false, std::memory_order_release);
            mPromoteRequested.store(true, std::memory_order_release);
            return frames;
        }
        std::memset(outStereo + gotA, 0, (needFloats - gotA) * sizeof(float));
        if (atTrackEnd && (mCurrentEof.load(std::memory_order_acquire) || (dur > 0 && pos >= dur - frames))) {
            mEndedFlag.store(true, std::memory_order_relaxed);
            mTransport.setState(PlaybackState::Stopped);
        } else {
            mUnderruns.fetch_add(1, std::memory_order_relaxed);
        }
    }

    mTransport.advanceFrames(frames);
    return frames;
}

}  // namespace saturn
