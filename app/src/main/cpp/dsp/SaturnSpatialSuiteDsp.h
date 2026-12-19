#pragma once
// SaturnSpatialSuiteDsp: Z-Bass, Z-Treble, Z-Surround, Z-Boost (docs/SIGNATURE_SOUND.md §3).
// Creates the "big speakers in a room" externalized soundstage with full bass and clear highs:
//   - Bass management: LR4 split @ 150 Hz keeps low bass centered and phase-coherent
//   - Z-Bass: 2f-5f virtual bass harmonic synthesis (speaker protection HP on small speakers)
//   - Z-Surround: ITD cross paths (0.25-0.30 ms) + head shadow LP + pinna cue + 10 early reflections
//                 + compact 4-line damped FDN tail; Speaker target skips cross paths!
//   - Z-Treble: air high shelf + 4-16 kHz exciter + dynamic sibilance guard (5-9 kHz)
//   - Z-Boost: equal-loudness shaped boost (0-8 dB) feeding final limiter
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

class SaturnSpatialSuiteDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "SaturnSpatialSuiteDsp"; }

    void setTarget(SurroundTarget target);
    void setSurroundVariant(SurroundVariant variant);
    void setDistance(float pct0to100);     // 1.5 - 3.0 m
    void setRoomSize(float pct0to100);     // small room -> living room -> hall

    void setZBass(float pct0to100);
    void setZBassCutoffHz(float hz);       // 40..150 Hz
    void setZBassHarmonicBalance(float pct0to100); // 0 = sub emphasis, 100 = harmonics only

    void setZTreble(float pct0to100);
    void setZTrebleGuard(float pct0to100); // sibilance guard strength

    void setZSurround(float pct0to100);
    void setZBoost(float pct0to100);

    void applyPreset(SpatialPreset preset);

    SurroundTarget target() const { return static_cast<SurroundTarget>(mTarget.load(std::memory_order_relaxed)); }
    SurroundVariant variant() const { return static_cast<SurroundVariant>(mVariant.load(std::memory_order_relaxed)); }

private:
    void updateFilters(bool immediate);
    void processChunk(float* buf, int frames);
    float readDelay(const std::vector<float>& ring, int writePos, int delaySamples) const;
    float readDelayFrac(const std::vector<float>& ring, int writePos, double delaySamples) const;

    std::atomic<int> mTarget{static_cast<int>(SurroundTarget::Headphone)};
    std::atomic<int> mVariant{static_cast<int>(SurroundVariant::Normal)};
    std::atomic<float> mDistance{50.0f};
    std::atomic<float> mRoomSize{50.0f};

    std::atomic<float> mZBass{50.0f};
    std::atomic<float> mZBassCutoff{95.0f};
    std::atomic<float> mZBassHarmBal{70.0f};

    std::atomic<float> mZTreble{45.0f};
    std::atomic<float> mZTrebleGuard{55.0f};

    std::atomic<float> mZSurround{60.0f};
    std::atomic<float> mZBoost{20.0f};

    std::atomic<uint32_t> mConfigGen{1};
    uint32_t mLastAppliedGen = 0;

    // Bass management crossover (150 Hz) + phone speaker true-sub HP
    LinkwitzRiley4 mBassSplit;
    Biquad mSpeakerProtectHp;

    // Z-Bass virtual harmonics path
    Biquad mVBassInLp, mVBassOutLp, mVBassOutHp;
    Biquad mSubOctLp;
    bool mSubPrevPos = false;
    double mSubFlip = 1.0;
    double mSubEnv = 0.0;

    // Z-Surround binaural cross paths + pinna cues
    int mCrossCap = 128;
    int mCrossWrite = 0;
    std::vector<float> mCrossBufL, mCrossBufR;
    Biquad mShadowL, mShadowR;
    Biquad mPinnaPeak, mPinnaNotch;

    // Early reflections (10 taps, floor/walls/ceiling, 3-28 ms)
    int mErCap = 4096;
    int mErWrite = 0;
    std::vector<float> mErBufL, mErBufR;
    std::array<double, 10> mErTapMs{};
    std::array<float, 10> mErGain{};
    std::array<float, 10> mErPan{}; // -1 left .. +1 right
    Biquad mErAbsorbL, mErAbsorbR;

    // Compact 4-line Hadamard FDN diffuse tail (RT60 ~0.15-0.4 s)
    std::array<std::vector<float>, 4> mFdnBuf;
    std::array<int, 4> mFdnLen{};
    std::array<int, 4> mFdnPos{};
    std::array<double, 4> mFdnLpState{};
    double mFdnGain = 0.55;
    double mFdnDamp = 0.45;

    // Z-Treble (air shelf + exciter + dynamic sibilance guard)
    Biquad mAirShelf, mExciterHp, mExciterLp;
    Biquad mSibDetectBp, mSibNotch;
    double mSibEnv = 0.0;
    int mSibCtr = 0;

    // Z-Boost equal-loudness shelves
    Biquad mBoostLow, mBoostHigh;

    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
