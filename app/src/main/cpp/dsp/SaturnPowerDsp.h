#pragma once
// SaturnPowerDsp: Device-aware mastering engine (docs/SIGNATURE_SOUND.md §2).
// Pipeline (float32 stereo, double-precision filters):
//   1. Output correction curve (preamp + up to 6 bands from active OutputClass)
//   2. Dynamic loudness contour (K-weighted 300 ms RMS -> equal-loudness low/high shelves)
//   3. 4-band LR4 dynamics (120 / 800 / 4000 Hz, upward+downward, program-dependent release)
//   4. Warmth (x2 oversampled even-harmonic tube saturation on 80 Hz-2 kHz, DC-blocked)
//   5. Mid/Side width with Side HP at 200 Hz (bass stays centered)
//   6. Presence + Bass tone shelves + gentle soft-clip makeup stage
// Bypass is strictly bit-transparent.

#include <array>
#include <atomic>
#include <vector>

#include "Biquad.h"
#include "DspModule.h"
#include "LinkwitzRiley4.h"
#include "SignatureTables.h"
#include "Smoothed.h"

namespace saturn {

class SaturnPowerDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "SaturnPowerDsp"; }

    void setOutputClass(OutputClass cls);
    void setMode(PowerMode mode, bool applyDefaults = true);
    void setAmount(float pct0to100);     // master wet/scale 0..100
    void setContour(float pct0to100);    // 0..100
    void setDynamics(float pct0to100);   // 0..100
    void setWarmth(float pct0to100);     // 0..100 (maps to 0..30% wet)
    void setWidth(float pct0to100);      // 0..100 (50 = natural 1.0)
    void setPresenceDb(float db);        // -6..+6 dB
    void setBassDb(float db);            // -6..+6 dB

    OutputClass outputClass() const { return static_cast<OutputClass>(mOutputClass.load(std::memory_order_relaxed)); }
    PowerMode mode() const { return static_cast<PowerMode>(mMode.load(std::memory_order_relaxed)); }
    float amount() const { return mAmount.load(std::memory_order_relaxed); }

    // Diagnostic readout for tests / profiler
    float lastContourLowDb() const { return mLastContourLowDb.load(std::memory_order_relaxed); }

private:
    void updateCorrectionFilters(bool immediate);
    void updateToneFilters(bool immediate);
    void processChunk(float* buf, int frames);
    static double tubeShape(double x);

    std::atomic<int> mOutputClass{static_cast<int>(OutputClass::WiredInEar)};
    std::atomic<int> mMode{static_cast<int>(PowerMode::WideNormal)};
    std::atomic<float> mAmount{65.0f};
    std::atomic<float> mContour{50.0f};
    std::atomic<float> mDynamics{45.0f};
    std::atomic<float> mWarmth{30.0f};
    std::atomic<float> mWidth{70.0f};
    std::atomic<float> mPresenceDb{1.2f};
    std::atomic<float> mBassDb{1.0f};
    std::atomic<float> mLastContourLowDb{0.0f};

    std::atomic<uint32_t> mConfigGen{1};
    uint32_t mLastAppliedGen = 0;

    // 1. Output correction
    float mCorrPreampLin = 1.0f;
    std::array<Biquad, 6> mCorrFilters;

    // 2. Dynamic loudness contour
    Biquad mKWeightShelf, mKWeightHp;
    Biquad mContourLow, mContourHigh;
    double mLoudAlpha = 0.0001;
    double mLoudMs = 0.01;
    int mContourUpdateCtr = 0;

    // 3. 4-band LR4 dynamics
    LinkwitzRiley4 mXover1, mXover2, mXover3;
    std::array<double, 4> mBandEnv{};
    double mDynAttack = 0.004;
    double mDynRelFast = 0.0005;
    double mDynRelSlow = 0.00015;

    // 4. Warmth (80-2000 Hz, x2 oversampled, DC-blocked)
    Biquad mWarmthHp, mWarmthLp, mWarmthDc;
    double mPrevWarmL = 0.0, mPrevWarmR = 0.0;

    // 5. M/S width with Side HP @ 200 Hz
    Biquad mSideHp, mSideLp;

    // 6. Tone shelves
    Biquad mBassShelf, mPresenceShelf;

    LinearSmoothed mAmountSmooth;
    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
