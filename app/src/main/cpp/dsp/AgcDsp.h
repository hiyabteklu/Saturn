#pragma once
// AgcDsp: Slow, transparent RMS-based automatic gain control / leveller (docs/PARITY_PLAN.md §3.4).
// Target -18 dBFS RMS, 400 ms window, attack 600 ms / release 1.8 s, range +-12 dB, -55 dB noise gate.

#include <atomic>

#include "DspModule.h"
#include "Smoothed.h"

namespace saturn {

class AgcDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "AgcDsp"; }

    void setDepth(float pct0to100);  // 0..100 strength
    float currentGainDb() const { return mGainDb.load(std::memory_order_relaxed); }

private:
    std::atomic<float> mDepth{60.0f};
    std::atomic<float> mGainDb{0.0f};

    double mRmsMs = 0.0;
    double mWinAlpha = 0.0001;
    double mAtkAlpha = 0.0001;
    double mRelAlpha = 0.00003;
    double mCurGainLin = 1.0;

    BypassFader mBypassFader;
};

}  // namespace saturn
