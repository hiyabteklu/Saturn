#pragma once
// Saturn audio engine: Oboe float32 stereo output hosting PlayerCore, ParamStore,
// the full 8-stage DspChain, AnalyzerTap, and an async worker for Convolver IR loading.

#include <oboe/Oboe.h>

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>

#include "../dsp/DspChain.h"
#include "AnalyzerTap.h"
#include "ParamStore.h"
#include "PlayerCore.h"

namespace saturn {

struct OutputInfo {
    int32_t sampleRate = 0;
    int32_t framesPerBurst = 0;
    int32_t bufferSizeFrames = 0;
    int32_t sharingMode = 0;  // 0=Exclusive, 1=Shared
    int32_t xruns = -1;
    int32_t ringUnderruns = 0;
    int32_t latencyFrames = 0;
    float perfLoad = 0.0f;      // callback time / buffer duration budget (0..1+)
    float ringFillRatio = 0.0f; // 0..1 ring buffer occupancy
};

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    enum class Source : int { Sine = 0, Player = 1 };

    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();

    void setSource(Source s) { mSource.store(static_cast<int>(s), std::memory_order_relaxed); }
    Source source() const { return static_cast<Source>(mSource.load(std::memory_order_relaxed)); }
    void setSineFrequency(float hz) { mFreq.store(hz, std::memory_order_relaxed); }
    void setGain(float g);

    // Track loading & playback controls (delegate to PlayerCore)
    bool loadTrackPath(const std::string& path);
    bool loadTrackFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                     const std::string& hintExt = "");
    bool preloadNextFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                       const std::string& hintExt = "");
    void clearNextTrack();
    void playTrack();
    void pauseTrack();
    void stopTrack();
    void seekSeconds(double seconds);

    // Parameter & DSP access
    void setParam(int id, float value);
    float getParam(int id) const;
    ParamStore& params() { return mParams; }
    DspChain& chain() { return mChain; }
    PlayerCore& player() { return mPlayer; }
    AnalyzerTap& analyzer() { return mAnalyzer; }

    // Async Convolver IR loader (runs on a worker thread, never blocks UI or audio callback)
    void loadConvolverIrPathAsync(const std::string& path);
    void loadConvolverIrFdAsync(int fd, int64_t offset, int64_t length);
    void clearConvolverIr();

    // Telemetry / UI readouts
    int32_t sampleRate() const { return mSampleRate.load(std::memory_order_relaxed); }
    int32_t audioSessionId() const { return mAudioSessionId.load(std::memory_order_relaxed); }
    int32_t deviceXruns();
    int32_t ringUnderruns() const { return mPlayer.underruns(); }
    OutputInfo outputInfo();

    // Real-time thread. No allocation, locks, logging, JNI, or file I/O.
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    bool open(int32_t preferredSampleRate = 0);
    void applyReplayGainConfig();

    std::mutex mControlMutex;  // control threads only, never the audio callback
    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mWantPlaying{false};

    std::atomic<int> mSource{static_cast<int>(Source::Sine)};
    std::atomic<float> mFreq{440.0f};
    std::atomic<int32_t> mSampleRate{48000};
    std::atomic<int32_t> mFramesPerBurst{192};
    std::atomic<int32_t> mBufferSizeFrames{384};
    std::atomic<int32_t> mSharingMode{1};
    std::atomic<int32_t> mAudioSessionId{0};
    std::atomic<bool> mStreamIsBitPerfect{false};
    std::atomic<float> mPerfLoad{0.0f};
    std::atomic<bool> mFtZInitialized{false};

    ParamStore mParams;
    DspChain mChain;
    AnalyzerTap mAnalyzer;
    PlayerCore mPlayer;

    // Async IR loader worker handle
    std::mutex mIrThreadMutex;
    std::thread mIrThread;

    // Audio-thread-only state
    double mPhase = 0.0;
};

}  // namespace saturn
