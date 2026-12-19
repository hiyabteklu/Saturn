#pragma once
// SaturnCrystalDsp: Detail & transient restorer (docs/SIGNATURE_SOUND.md §4).
// Stages:
//   1. 3-band LR4 transient designer (1 ms fast vs 30 ms slow envelope followers)
//   2. Harmonic exciter (3.5-16 kHz asymmetric soft clip, HP @ 5 kHz, 5-25% mix)
//   3. Lossy-content extension (Crystal+): slow 512-pt FFT detects encoder LP cliff
//      (near 16/19 kHz); regenerates 12-20 kHz air from 6-12 kHz scaled by cliff depth
//      (strictly zero on full-bandwidth signals!)
//   4. De-harsh dynamic sibilance guard (5-9 kHz)
// Bypass is strictly bit-transparent.

#include <array>
#include <atomic>
#include <vector>

#include "Biquad.h"
#include "DspModule.h"
#include "Fft.h"
#include "LinkwitzRiley4.h"
#include "SignatureTables.h"
#include "Smoothed.h"

namespace saturn {

class SaturnCrystalDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "SaturnCrystalDsp"; }

    void setMode(CrystalMode mode, bool applyDefaults = true);
    void setAmount(float pct0to100);     // main big slider on Signature page
    void setAttack(float pct0to100);     // 0..100
    void setSustain(float pct0to100);    // 0..100 (50 = neutral)
    void setAir(float pct0to100);        // 0..100
    void setExtension(float pct0to100);  // 0..100 (Plus spectral-cliff regeneration)
    void setDeHarsh(float pct0to100);    // 0..100

    CrystalMode mode() const { return static_cast<CrystalMode>(mMode.load(std::memory_order_relaxed)); }
    float amount() const { return mAmount.load(std::memory_order_relaxed); }
    float detectedCliffFactor() const { return mCliffFactor.load(std::memory_order_relaxed); }

private:
    void processChunk(float* buf, int frames);
    void analyzeCliff();

    std::atomic<int> mMode{static_cast<int>(CrystalMode::Crystal)};
    std::atomic<float> mAmount{42.0f};
    std::atomic<float> mAttack{55.0f};
    std::atomic<float> mSustain{58.0f};
    std::atomic<float> mAir{52.0f};
    std::atomic<float> mExtension{0.0f};
    std::atomic<float> mDeHarsh{45.0f};
    std::atomic<float> mCliffFactor{0.0f};

    // 3-band transient designer
    LinkwitzRiley4 mXoverLo, mXoverHi;
    std::array<double, 3> mFastEnv{};
    std::array<double, 3> mSlowEnv{};
    double mFastCoeff = 0.02;
    double mSlowCoeff = 0.0007;

    // Harmonic exciter (3.5-16 kHz)
    Biquad mExcInBp, mExcOutHp;

    // Lossy extension (6-12 kHz -> 12-20 kHz) + 512-pt FFT cliff detector
    static constexpr int kFftSize = 512;
    Fft mFft;
    std::vector<float> mWindow;
    std::vector<float> mFftRing;
    std::vector<float> mFftIn;
    std::vector<float> mFftRe, mFftIm;
    int mFftWrite = 0;
    int mFftHopCtr = 0;
    Biquad mExtSrcBp, mExtOutHp, mExtOutLp;
    double mExtSrcEnv = 0.0;

    // De-harsh sibilance guard
    Biquad mSibBp, mSibNotch;
    double mSibEnv = 0.0;
    int mSibCtr = 0;

    LinearSmoothed mAmountSmooth;
    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
