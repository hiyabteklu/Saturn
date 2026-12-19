#pragma once
// PlayerCore: manages background decoding thread(s), dual SPSC ring buffers for
// gapless track switching and equal-power crossfades, resampling to device rate,
// ReplayGain calculation, and seeking. renderFrames() is lock-free & allocation-free.

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "../decode/IDecoder.h"
#include "../decode/ReplayGain.h"
#include "../decode/Resampler.h"
#include "../dsp/TimeStretch.h"
#include "SpscRingBuffer.h"
#include "Transport.h"

namespace saturn {

class PlayerCore {
public:
    static constexpr size_t kRingFloats = 1u << 17;  // ~1.4 s stereo @ 48 kHz

    PlayerCore();
    ~PlayerCore();

    void setOutputSampleRate(double sampleRate);
    double outputSampleRate() const { return mOutputRate.load(std::memory_order_relaxed); }

    // Open current track (auto-selects WavDecoder for .wav or MediaCodecDecoder on Android).
    bool loadTrackPath(const std::string& path);
    bool loadTrackFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                     const std::string& hintExt = "");

    // Preload next track for sample-accurate gapless / crossfade transition.
    bool preloadNextPath(const std::string& path);
    bool preloadNextFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                       const std::string& hintExt = "");
    void clearNextTrack();

    void play();
    void pause();
    void stop();
    void seekFrames(int64_t frameIndex);
    void seekSeconds(double seconds);

    void setReplayGainConfig(const ReplayGainConfig& cfg);
    float currentReplayGainLinear() const { return mCurrentRgGain.load(std::memory_order_relaxed); }

    // Real-time audio thread: pull stereo float32 frames (handles gapless, crossfade & time-stretch).
    // Returns number of frames produced (zero-pads remainder on underrun/pause/stop).
    int renderFrames(float* outStereo, int frames);

    Transport& transport() { return mTransport; }
    const Transport& transport() const { return mTransport; }

    TrackInfo currentTrackInfo() const;
    int32_t underruns() const { return mUnderruns.load(std::memory_order_relaxed); }
    float ringFillRatio() const;
    bool isEndOfTrackReached() const { return mEndedFlag.load(std::memory_order_relaxed); }

    // Utility: create appropriate decoder for a file path or extension hint.
    static std::unique_ptr<IDecoder> createDecoderForHint(const std::string& pathOrHint);

private:
    struct TrackSlot {
        std::unique_ptr<IDecoder> decoder;
        Resampler resampler;
        TrackInfo info;
        float replayGainLin = 1.0f;
        bool eof = false;
        int emptyReads = 0;
        int64_t totalOutFrames = 0;  // at device sample rate
    };

    void startDecoderThread();
    void stopDecoderThread();
    void decoderLoop();
    bool fillSlot(TrackSlot& slot, SpscRingBuffer<float>& ring,
                  std::vector<float>& decodeBuf, std::vector<float>& resBuf);
    void applySeekLocked(int64_t targetDeviceFrame);
    void clearNextLocked();
    int renderRawFrames(float* outStereo, int frames);

    double mConfiguredRate = 48000.0;
    std::atomic<double> mOutputRate{48000.0};

    Transport mTransport;
    ReplayGainConfig mRgConfig;
    std::atomic<float> mCurrentRgGain{1.0f};
    std::atomic<int32_t> mUnderruns{0};
    std::atomic<bool> mEndedFlag{false};

    // Dual SPSC ring buffers: primary = slot A (current), secondary = slot B (next)
    SpscRingBuffer<float> mRingA;
    SpscRingBuffer<float> mRingB;
    std::atomic<bool> mNextReady{false};
    std::atomic<bool> mPromoteRequested{false};
    std::atomic<int64_t> mPendingSeekFrame{-1};
    std::atomic<bool> mFlushRings{false};
    std::atomic<bool> mWaitingForDecoder{false};
    std::atomic<bool> mCurrentEof{false};

    // Audio-thread-only crossfade & WSOLA time-stretch state
    bool mCrossfading = false;
    int64_t mCrossfadePos = 0;
    int64_t mCrossfadeLen = 0;
    std::vector<float> mCrossfadeScratch;  // preallocated 8192 stereo floats
    TimeStretch mTimeStretch;
    std::vector<float> mStretchScratch;    // preallocated 8192 stereo floats

    // Audio-thread-only current/next track duration snapshot (avoids locking in callback)
    std::atomic<int64_t> mCurrentDurationOut{0};
    std::atomic<int64_t> mNextDurationOut{0};
    std::atomic<float> mNextRgGain{1.0f};

    // Decoder thread & protected track slots
    std::mutex mMutex;
    std::condition_variable mCv;
    std::thread mThread;
    std::atomic<bool> mThreadRun{false};

    TrackSlot mSlotA;
    TrackSlot mSlotB;
    TrackInfo mInfoSnapshot;
};

}  // namespace saturn
