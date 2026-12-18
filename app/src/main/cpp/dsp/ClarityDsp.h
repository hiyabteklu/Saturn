#pragma once
// ClarityDsp: 3-band phase alignment (LR4 @ 150 Hz & 2.5 kHz) with smoothed
// fractional micro-delays + parallel asymmetric harmonic exciter (HP 3.5 kHz ->
// asymmetric soft clipper -> HP 5 kHz -> wet blend 0-20%).
// Bypass-transparent. Zero allocations after prepare().

#include <atomic>
#include <vector>

#include "Biquad.h"
#include "DspModule.h"
#include "LinkwitzRiley4.h"
#include "Smoothed.h"

namespace saturn {

class ClarityDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "ClarityDsp"; }

    // Phase-alignment process depth (0.0 .. 1.0, default 0.35).
    void setProcess(float amount);
    float processAmount() const { return mProcessAmount.load(std::memory_order_relaxed); }

    // Harmonic exciter clarity amount (0.0 .. 1.0 -> 0..20% wet blend, default 0.30).
    void setClarity(float amount);
    float clarityAmount() const { return mClarityAmount.load(std::memory_order_relaxed); }

    // Low-band delay trim in milliseconds (0.0 .. 2.5 ms, default 1.5 ms).
    void setLowDelayMs(float ms);
    float lowDelayMs() const { return mLowDelayMs.load(std::memory_order_relaxed); }

private:
    void processChunk(float* buf, int frames);
    float readDelayFrac(const std::vector<float>& ring, int writePos, double delaySamples) const;

    std::atomic<float> mProcessAmount{0.35f};
    std::atomic<float> mClarityAmount{0.30f};
    std::atomic<float> mLowDelayMs{1.5f};

    LinkwitzRiley4 mXoverLow;   // 150 Hz
    LinkwitzRiley4 mXoverHigh;  // 2.5 kHz
    Biquad mExciterHpIn;        // 3.5 kHz
    Biquad mExciterHpOut;       // 5.0 kHz

    int mDelayCap = 256;
    int mWritePos = 0;
    std::vector<float> mDelayLowL, mDelayLowR;
    std::vector<float> mDelayMidL, mDelayMidR;

    LinearSmoothed mProcessSmooth;
    LinearSmoothed mClaritySmooth;
    LinearSmoothed mLowDelaySamplesSmooth;
    LinearSmoothed mMidDelaySamplesSmooth;
    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
