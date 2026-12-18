#pragma once
// Playback transport state machine: position (latency-compensated), duration,
// gapless handoff, equal-power crossfade curve, A-B repeat, and playback speed.
// Pure C++ so it is fully unit-testable on host.

#include <atomic>
#include <cmath>
#include <cstdint>

namespace saturn {

enum class PlaybackState : int {
    Stopped = 0,
    Playing = 1,
    Paused = 2
};

class Transport {
public:
    void setSampleRate(double sr) { mSampleRate = sr > 1.0 ? sr : 48000.0; }
    double sampleRate() const { return mSampleRate; }

    void setState(PlaybackState s) { mState.store(static_cast<int>(s), std::memory_order_relaxed); }
    PlaybackState state() const { return static_cast<PlaybackState>(mState.load(std::memory_order_relaxed)); }

    void setPositionFrames(int64_t f) { mPositionFrames.store(f < 0 ? 0 : f, std::memory_order_relaxed); }
    void advanceFrames(int64_t delta) { mPositionFrames.fetch_add(delta, std::memory_order_relaxed); }
    int64_t rawPositionFrames() const { return mPositionFrames.load(std::memory_order_relaxed); }

    // Display position compensates for DSP pipeline latency (limiter + convolver).
    int64_t displayPositionFrames(int latencySamples) const {
        const int64_t pos = mPositionFrames.load(std::memory_order_relaxed);
        return pos > latencySamples ? (pos - latencySamples) : 0;
    }

    void setDurationFrames(int64_t d) { mDurationFrames.store(d < 0 ? 0 : d, std::memory_order_relaxed); }
    int64_t durationFrames() const { return mDurationFrames.load(std::memory_order_relaxed); }

    double positionSeconds(int latencySamples = 0) const {
        return mSampleRate > 0 ? static_cast<double>(displayPositionFrames(latencySamples)) / mSampleRate : 0.0;
    }

    double durationSeconds() const {
        return mSampleRate > 0 ? static_cast<double>(durationFrames()) / mSampleRate : 0.0;
    }

    // Equal-power crossfade duration in seconds (0..12 s).
    void setCrossfadeSeconds(float sec);
    float crossfadeSeconds() const { return mCrossfadeSec.load(std::memory_order_relaxed); }
    int64_t crossfadeFrames() const {
        return static_cast<int64_t>(std::llround(static_cast<double>(crossfadeSeconds()) * mSampleRate));
    }

    // Compute equal-power fade weights (outGain, inGain) for normalized progress t in [0, 1].
    static void equalPowerGains(float t, float& outGain, float& inGain);

    // A-B repeat loop points in frames (-1 = disabled).
    void setABLoop(int64_t aFrame, int64_t bFrame);
    void clearABLoop();
    bool hasABLoop() const;
    int64_t loopA() const { return mLoopA.load(std::memory_order_relaxed); }
    int64_t loopB() const { return mLoopB.load(std::memory_order_relaxed); }

    void setSpeed(float speed);
    float speed() const { return mSpeed.load(std::memory_order_relaxed); }

    // Monotonically incremented when current track finishes and advances to next track.
    uint32_t trackTransitionCount() const { return mTransitions.load(std::memory_order_relaxed); }
    void notifyTrackTransition() { mTransitions.fetch_add(1, std::memory_order_relaxed); }

private:
    double mSampleRate = 48000.0;
    std::atomic<int> mState{static_cast<int>(PlaybackState::Stopped)};
    std::atomic<int64_t> mPositionFrames{0};
    std::atomic<int64_t> mDurationFrames{0};
    std::atomic<float> mCrossfadeSec{0.0f};
    std::atomic<int64_t> mLoopA{-1};
    std::atomic<int64_t> mLoopB{-1};
    std::atomic<float> mSpeed{1.0f};
    std::atomic<uint32_t> mTransitions{0};
};

}  // namespace saturn
