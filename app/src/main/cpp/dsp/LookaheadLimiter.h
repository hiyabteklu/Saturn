#pragma once
// 5 ms lookahead true-peak brickwall limiter with 4x oversampled peak detection
// and program-dependent smooth release (50-300 ms).

#include <atomic>
#include <vector>

#include "DspModule.h"
#include "Smoothed.h"

namespace saturn {

class LookaheadLimiter : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    int latencySamples() const override { return isBypassed() ? 0 : mLookahead; }
    const char* name() const override { return "LookaheadLimiter"; }

    // Ceiling in dBFS (default -0.1 dBFS, range -6.0 .. 0.0 dBFS).
    void setCeilingDb(float db);
    float ceilingDb() const { return mCeilingDb.load(std::memory_order_relaxed); }

    // Base release time in ms (50..300 ms, default 120 ms).
    void setReleaseMs(float ms);
    float releaseMs() const { return mReleaseMs.load(std::memory_order_relaxed); }

    // Current gain reduction in dB (<= 0.0, e.g. -6.2 means 6.2 dB reduction).
    float gainReductionDb() const { return mGainReductionDb.load(std::memory_order_relaxed); }

private:
    float estimateTruePeak4x(float x0, float x1, float x2, float x3) const;

    std::atomic<float> mCeilingDb{-0.1f};
    std::atomic<float> mReleaseMs{120.0f};
    std::atomic<float> mGainReductionDb{0.0f};

    int mLookahead = 240;  // 5 ms @ 48 kHz
    int mWritePos = 0;
    std::vector<float> mDelayL;
    std::vector<float> mDelayR;
    std::vector<float> mPeakHistory;

    // 4-sample window for 4x cubic Hermite inter-sample peak estimation
    float mHistL[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    float mHistR[4] = {0.0f, 0.0f, 0.0f, 0.0f};

    double mEnvelope = 1.0;        // smoothed applied gain (<= 1.0)
    double mHoldEnv = 1.0;         // sliding/adaptive release tracker
    int mHoldCounter = 0;
    LinearSmoothed mCeilingSmooth;
};

}  // namespace saturn
