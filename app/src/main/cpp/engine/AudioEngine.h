#pragma once
// Saturn audio engine: Oboe float32 stereo output.
// Phase 1: test sine source + ring-buffer source (decoder feeds the ring later).

#include <oboe/Oboe.h>

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>

#include "SpscRingBuffer.h"

namespace saturn {

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    enum class Source : int { Sine = 0, RingBuffer = 1 };

    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();

    void setSource(Source s) { mSource.store(static_cast<int>(s), std::memory_order_relaxed); }
    void setSineFrequency(float hz) { mFreq.store(hz, std::memory_order_relaxed); }
    void setGain(float g) { mGain.store(g, std::memory_order_relaxed); }

    // Producer side (decoder thread) writes interleaved float32 stereo here.
    SpscRingBuffer<float>& ringBuffer() { return mRing; }

    int32_t sampleRate() const { return mSampleRate.load(std::memory_order_relaxed); }
    int32_t deviceXruns();                                 // Oboe/AAudio xrun count, -1 if unknown
    int32_t ringUnderruns() const { return mUnderruns.load(std::memory_order_relaxed); }

    // Real-time thread. No allocation, locks or logging in here.
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    bool open();

    std::mutex mControlMutex;  // control threads only, never the audio callback
    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mWantPlaying{false};

    std::atomic<int> mSource{static_cast<int>(Source::Sine)};
    std::atomic<float> mFreq{440.0f};
    std::atomic<float> mGain{0.2f};  // safe default volume
    std::atomic<int32_t> mSampleRate{48000};
    std::atomic<int32_t> mUnderruns{0};

    SpscRingBuffer<float> mRing;

    // Audio-thread-only state
    double mPhase = 0.0;
    float mGainSmooth = 0.0f;
};

}  // namespace saturn
