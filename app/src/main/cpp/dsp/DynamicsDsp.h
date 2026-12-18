#pragma once
// DynamicsDsp: 3-band LR4 real-time mastering compander (200 Hz and 3.5 kHz crossovers).
// Per-band RMS envelope follower (5 ms attack, adaptive 80-200 ms release),
// upward compression (below -30 dB) + downward compression (above -12 dB),
// makeup gain, band balance controls, speed, and solo mode for debugging.
// Bypass-transparent.

#include <array>
#include <atomic>
#include <vector>

#include "DspModule.h"
#include "LinkwitzRiley4.h"
#include "Smoothed.h"

namespace saturn {

class DynamicsDsp : public DspModule {
public:
    // Solo: 0 = All bands, 1 = Low, 2 = Mid, 3 = High
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "DynamicsDsp"; }

    void setAmount(float amount);       // 0.0 .. 1.0 (default 0.35)
    void setLowBalance(float db);       // -6.0 .. +6.0 dB
    void setMidBalance(float db);       // -6.0 .. +6.0 dB
    void setHighBalance(float db);      // -6.0 .. +6.0 dB
    void setSpeed(float speed);         // 0.0 (slow 200ms) .. 1.0 (fast 80ms)
    void setSoloBand(int band);         // 0=All, 1=Low, 2=Mid, 3=High

    float amount() const { return mAmount.load(std::memory_order_relaxed); }
    float lowBalance() const { return mLowBalDb.load(std::memory_order_relaxed); }
    float midBalance() const { return mMidBalDb.load(std::memory_order_relaxed); }
    float highBalance() const { return mHighBalDb.load(std::memory_order_relaxed); }
    float speed() const { return mSpeed.load(std::memory_order_relaxed); }
    int soloBand() const { return mSoloBand.load(std::memory_order_relaxed); }

private:
    struct BandState {
        double rmsSq = 0.0;
        double gain = 1.0;
    };

    double computeBandGain(int bandIdx, double inL, double inR, double amount, double speed);
    void processChunk(float* buf, int frames);

    std::atomic<float> mAmount{0.35f};
    std::atomic<float> mLowBalDb{0.0f};
    std::atomic<float> mMidBalDb{0.0f};
    std::atomic<float> mHighBalDb{0.0f};
    std::atomic<float> mSpeed{0.5f};
    std::atomic<int> mSoloBand{0};

    LinkwitzRiley4 mXoverLow;   // 200 Hz
    LinkwitzRiley4 mXoverHigh;  // 3.5 kHz
    std::array<BandState, 3> mBands;

    double mAttackCoeff = 0.004;
    double mRelFastCoeff = 0.00025;
    double mRelSlowCoeff = 0.00010;

    LinearSmoothed mAmountSmooth;
    LinearSmoothed mLowGainSmooth;
    LinearSmoothed mMidGainSmooth;
    LinearSmoothed mHighGainSmooth;
    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
